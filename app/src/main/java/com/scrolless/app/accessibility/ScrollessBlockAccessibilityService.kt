/*
 * Copyright (C) 2026 Scrolless
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.scrolless.app.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.content.ComponentName
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import com.scrolless.app.BuildConfig
import com.scrolless.app.core.accessibility.AccessibilityServiceConnection
import com.scrolless.app.core.blocking.BlockingManager
import com.scrolless.app.core.model.BlockOption
import com.scrolless.app.core.model.BlockableApp
import com.scrolless.app.core.model.BlockingConfig
import com.scrolless.app.core.model.BlockingResult
import com.scrolless.app.core.model.ContentBlockAction
import com.scrolless.app.core.model.ResolvedBlockableApp
import com.scrolless.app.core.repository.BlockingConfigRepository
import com.scrolless.app.core.repository.SessionTracker
import com.scrolless.app.core.repository.UserSettingsStore
import com.scrolless.app.debug.DebugOverlayConfig
import com.scrolless.app.ui.overlay.BlockedContentOverlayManager
import com.scrolless.app.ui.overlay.TimerOverlayManager
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.migration.OptionalInject
import dagger.hilt.android.migration.OptionalInjectCheck
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/**
 * Accessibility service that monitors and blocks access to distracting short-form video content
 * based on user-configured limits.
 *
 * Using Android's Accessibility framework, this service detects when the user enters specific apps
 * or screens (such as YouTube Shorts, Instagram Reels, or TikTok) and enforces blocking policies
 * according to the active [BlockOption]:
 * - [BlockOption.BlockAll]: Immediately blocks all detected content.
 * - [BlockOption.DailyLimit]: Allows usage up to a configured daily time limit.
 * - [BlockOption.IntervalTimer]: Allows usage within scheduled intervals.
 * - [BlockOption.NothingSelected]: No blocking is performed.
 *
 * Depending on the app, blocking is enforced either by:
 * - Performing automatic Back navigation to exit full-screen content, or
 * - Displaying a cover overlay over the video player (e.g. TikTok) while keeping
 *   the rest of the app (like Inbox and Profile) usable.
 *
 * The service tracks active viewing time, displays an optional timer overlay, and saves completed
 * sessions to the user's usage history.
 *
 * Permissions Required:
 * - Accessibility service permission must be granted by the user.
 *
 * @see BlockingManager for blocking logic and evaluation
 * @see BlockOption for available blocking strategies
 * @see BlockableApp for supported apps
 * @see ContentScanner for screen and window scanning
 * @see BlockedContentOverlayManager for overlay presentation
 */
@SuppressLint("AccessibilityPolicy") // Accessibility APIs are required to enforce user-configured blocking policies.
@OptionalInject
@AndroidEntryPoint
class ScrollessBlockAccessibilityService : AccessibilityService() {

    override fun onCreate() {
        super.onCreate()
        isBackupProcess = !OptionalInjectCheck.wasInjectedByHilt(this)
        if (isBackupProcess) {
            // Some phones can leave this process running after the backup, and then blocking would stay off.
            mainHandler.postDelayed({ Process.killProcess(Process.myPid()) }, BACKUP_TIME_LIMIT.inWholeMilliseconds)
            return
        }
        timerOverlayManager.attachServiceContext(this)
        blockedContentOverlayManager.attachServiceContext(this)

        if (BuildConfig.DEBUG) {
            serviceScope.launch {
                DebugOverlayConfig.forceLegacyOverlay.drop(1).collect {
                    if (contentSession?.content?.cover != null) {
                        onBlockedContentExited()
                    }
                    blockedContentOverlayManager.hide()
                }
            }
        }
    }

    /**
     * While Android backs up or restores Scrolless, it can start the app without our Application class, and then
     * nothing gets injected. The service has to do nothing there. Android closes that process after the backup and
     * starts the service again in a normal one.
     */
    private var isBackupProcess = false

    /** Main thread handler for running UI-related actions like overlays and navigation. */
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Coroutine scope for service operations. Uses SupervisorJob so child failures don't cancel the service. */
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Tracks daily and session usage time across monitored apps. */
    @Inject
    lateinit var sessionTracker: SessionTracker

    /** Evaluates blocking rules and decides when to block or allow content. */
    @Inject
    lateinit var blockingManager: BlockingManager

    /** Repository for active blocking configurations and rules. */
    @Inject
    lateinit var blockingConfigRepository: BlockingConfigRepository

    /** Store for user settings, pause durations, and app preferences. */
    @Inject
    lateinit var userSettingsStore: UserSettingsStore

    /** Manages the floating timer overlay that shows remaining or elapsed time. */
    @Inject
    lateinit var timerOverlayManager: TimerOverlayManager

    /** Manages the blocker overlay placed directly over distracting video players. */
    @Inject
    lateinit var blockedContentOverlayManager: BlockedContentOverlayManager

    private val powerManager by lazy { getSystemService(POWER_SERVICE) as PowerManager }

    /** Currently active content session, including viewing state and any attached cover. */
    private var contentSession: ContentSession? = null

    /** Scans the window tree to find target apps, videos, and compute cover coordinates. */
    private val contentScanner by lazy {
        ContentScanner(
            service = this,
            windowAttachedCover = { isWindowAttachedCoverAllowed },
            allowVideosSentByDm = { currentAllowVideosSentByDm },
            includeStories = { currentIncludeStories },
            currentActivity = { currentActivity },
        )
    }

    /**
     * Whether covers should attach directly to app windows (Android 14+), or use screen overlays (debug fallback).
     */
    private val isWindowAttachedCoverAllowed: Boolean
        get() = !(BuildConfig.DEBUG && DebugOverlayConfig.forceLegacyOverlay.value)

    /** Active viewing session where usage time is currently running (not yet covered). */
    private val viewingSession: ContentSession?
        get() = contentSession?.takeUnless { it.isCovered }

    /** Whether the user enabled the floating timer overlay in settings. */
    private var currentTimerOverlayEnabled: Boolean = false

    /** Whether Stories participate in usage tracking and blocking. */
    private var currentIncludeStories: Boolean = false

    /** Whether videos received in direct messages are exempt from blocking. */
    private var currentAllowVideosSentByDm: Boolean = false

    /** Timestamp until which blocking is temporarily paused. */
    @Volatile
    private var pauseUntilMillis: Long = 0L

    private fun isPauseActive(now: Long = System.currentTimeMillis()): Boolean = pauseUntilMillis > now

    /** True if blocking is currently skipped due to an active pause or DM exemption. */
    private val isBlockingSuppressed: Boolean
        get() = isPauseActive() || contentSession?.blockingSuppressed == true

    /** Currently tracked target app in the foreground, or null if unrelated. */
    private var currentForegroundBrainRotApp: ResolvedBlockableApp? = null

    /** Last activity reported by a screen-change event; ordinary view events leave it unchanged. */
    private var currentActivity: ComponentName? = null

    /** Block decisions still waiting for their answer. While there are any, events don't read the screen. */
    private var pendingBlockDecisions = 0

    /** Whether events arrived during a block decision or too soon after a read, so the screen must be read again. */
    private var isScreenReadHeld = false

    /** When the last screen read for an event ended. */
    private var lastScreenReadEndedAt = 0L

    /** Reads the screen once for all the content changes that came too soon after the last read. */
    private val delayedScreenRead = Runnable {
        // A block decision reads the screen itself once it's done.
        if (pendingBlockDecisions == 0) readHeldScreen()
    }

    /** Periodically checks if the user exceeded their usage limit while watching blocked content. */
    private val videoCheckRunnable: Runnable = Runnable {

        if (!validateTrackedAppState("Periodic check")) {
            return@Runnable
        }

        if (contentSession == null) {
            Timber.v("Periodic check runnable executed but no longer processing content")
            return@Runnable
        }

        val session = viewingSession ?: return@Runnable
        val elapsed = System.currentTimeMillis() - session.startedAtMillis

        if (isBlockingSuppressed) {
            // While paused or suppressed, continue scheduling so usage and timer overlay stay current.
            Timber.v(
                "Periodic check skipped: elapsed=%d ms, paused=%b, suppressed=%b",
                elapsed,
                isPauseActive(),
                session.blockingSuppressed,
            )
            mainHandler.postDelayed(videoCheckRunnable, 1000)
        } else {
            Timber.v("Periodic check running: elapsed=%d ms", elapsed)
            serviceScope.launch {
                val action = awaitBlockDecision { blockingManager.onPeriodicCheck(elapsed) }
                if (viewingSession !== session) return@launch
                when (action) {
                    is BlockingResult.BlockNow -> {
                        Timber.i("Periodic check: limit reached (elapsed=%d). Blocking now.", elapsed)
                        enforceBlocking(session)
                    }

                    is BlockingResult.CheckLater -> {
                        Timber.v("Periodic check: limit not reached, will check again later in %d ms", action.delayMillis)
                        mainHandler.postDelayed(videoCheckRunnable, action.delayMillis)
                    }

                    is BlockingResult.Continue -> {
                        Timber.v("Periodic check: limit not reached, scheduling next check")
                        mainHandler.postDelayed(videoCheckRunnable, 10000)
                    }
                }
            }
        }
    }

    /** The session whose next press waits for [blockRetryCheck]. Other blocks of it wait too, so presses stay apart. */
    private var blockRetrySession: ContentSession? = null

    /** Whether the user was in another app when last checked, such as in the other half of a split screen. */
    private var wasInOtherApp = false

    /**
     * Blocks if the video is still on screen a moment after a Back, or after it stopped looking like one sent in a DM.
     * Events that arrive after a Back without a screen to read can't end the session, so read the screen first
     * rather than pressing again on a screen the user already left.
     * Presses go to the app the user is in. In split screen that can be another app, so wait until they're back.
     * While that app changes pages, Android can briefly say the video's app is in front, so they're only back once two
     * checks in a row say so.
     */
    private val blockRetryCheck: Runnable = Runnable {
        val session = viewingSession ?: return@Runnable
        val wasSuppressed = session.blockingSuppressed
        refreshDetectedContent()
        // Reading the screen may have ended this session, or replaced it with one that handles its own blocking.
        if (viewingSession !== session) return@Runnable
        // It may also have just stopped looking like a DM video, which starts this wait again.
        if (wasSuppressed && !session.blockingSuppressed) return@Runnable
        val isInOtherApp = !contentScanner.isAppInFront(session.app)
        if (isInOtherApp || wasInOtherApp) {
            wasInOtherApp = isInOtherApp
            mainHandler.postDelayed(blockRetryCheck, BLOCK_RETRY_DELAY_MILLIS)
            return@Runnable
        }
        Timber.d("Block retry: video still on screen, blocking")
        blockRetrySession = null
        videoCheckRunnable.run()
    }

    /**
     * Called when the accessibility service connects and is ready to monitor apps.
     * Sets up package listeners and begins observing settings and blocking preferences.
     */
    override fun onServiceConnected() {
        super.onServiceConnected()
        if (isBackupProcess) return
        Timber.i("Accessibility service connected")
        AccessibilityServiceConnection.onConnected()
        AccessibilityServiceConnection.setRunning(this, running = true)

        // Start with restricted configuration to save battery
        refreshServiceConfig()

        // The user may have just enabled accessibility in Android Settings; bring them back once.
        // Only honored right after connecting (the window covers a cold start loading the flag
        // from the database), so setting the flag while already running doesn't consume it early.
        serviceScope.launch {
            val waiting = withTimeoutOrNull(WAITING_FOR_ACCESSIBILITY_WINDOW) {
                userSettingsStore.getWaitingForAccessibility().first { it }
            }
            if (waiting == true) {
                Timber.i("Bringing app to foreground")
                bringAppToForeground()
                userSettingsStore.setWaitingForAccessibility(false)
            } else {
                Timber.i("Skipping bringing app to foreground")
            }
        }

        serviceScope.launch {
            // Usage changes constantly; only the mode and its settings need a new handler.
            blockingConfigRepository.observeConfig()
                .map { it.activeOption to it.settings }
                .distinctUntilChanged()
                .collect { (option, settings) ->
                    Timber.d("Blocking option changed: %s", option)
                    blockingManager.init(option, settings)
                    reconsiderVisibleContent()
                }
        }

        serviceScope.launch {
            userSettingsStore.getTimerOverlayEnabled().collect { currentTimerOverlayEnabled = it }
        }

        // Re-detect an open video when the DM preference changes, then apply the new decision.
        serviceScope.launch {
            userSettingsStore.getAllowVideosSentByDm().collect {
                currentAllowVideosSentByDm = it
                refreshDetectedContent()
                reconsiderVisibleContent()
            }
        }

        serviceScope.launch {
            userSettingsStore.getIncludeStories().collect {
                currentIncludeStories = it
                refreshDetectedContent()
                reconsiderVisibleContent()
            }
        }

        // Apply a pause immediately, even if the app has not sent a new screen event.
        serviceScope.launch {
            userSettingsStore.getPauseUntil().collect { newPauseUntil ->
                pauseUntilMillis = newPauseUntil
                reconsiderVisibleContent()
            }
        }
    }

    /**
     * Cleans up tracking and overlays when the user leaves a monitored app or turns off the screen.
     *
     * @param reason Diagnostic message for logs explaining why the session ended.
     */
    private fun handleTrackedAppExit(reason: String) {
        // A window cover can outlive tracking while its parent animates away. Screen-off clears it.
        if (!powerManager.isInteractive) blockedContentOverlayManager.hide()
        if (contentSession == null && currentForegroundBrainRotApp == null) {
            return
        }

        Timber.i("Handling tracked app exit: %s", reason)
        if (contentSession != null) {
            onBlockedContentExited(appLeft = true)
        }

        if (currentForegroundBrainRotApp != null) {
            updateForegroundAppState(null)
        }
    }

    /** Ends tracking when the screen turns off or the tracked app is no longer visible. */
    private fun validateTrackedAppState(source: String): Boolean {
        if (!powerManager.isInteractive) {
            handleTrackedAppExit("$source - screen is off")
            return false
        }

        val trackedForegroundApp = currentForegroundBrainRotApp ?: return true
        if (contentScanner.isAppVisible(trackedForegroundApp)) {
            return true
        }

        handleTrackedAppExit("$source - tracked app package is not visible")
        return false
    }

    /**
     * Updates package filtering so we listen broadly while an app is open to detect exits,
     * or narrowly when idle to save battery.
     */
    private fun refreshServiceConfig() {
        updateServiceConfig(contentSession != null || currentForegroundBrainRotApp != null)
    }

    /**
     * Processes incoming accessibility events to detect when the user enters or exits blocked content.
     *
     * @param event The accessibility event emitted by Android.
     */
    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (isBackupProcess) return
        if (!powerManager.isInteractive) {
            handleTrackedAppExit("screen is off while receiving accessibility event")
            return
        }

        // TYPE_WINDOW_STATE_CHANGED also triggers for dialogs, popups, and keyboards.
        // Only record components ending in "Activity" so transient UI does not overwrite the active screen.
        val className = event.className?.toString()
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && className?.endsWith("Activity") == true) {
            currentActivity = event.packageName?.let { ComponentName(it.toString(), className) }
        }

        if (pendingBlockDecisions > 0) {
            isScreenReadHeld = true
            return
        }

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && delayScreenRead()) return

        updateFromScreen(event.packageName?.toString(), event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED)
    }

    /**
     * Leaves a content change to [delayedScreenRead] if the screen was read a moment ago.
     *
     * X can send changes faster than its screen can be read. Reading for each one keeps the main thread busy, and the
     * timer then stays on screen for seconds after the video closed.
     *
     * @return False if enough time has passed to read the screen now.
     */
    private fun delayScreenRead(): Boolean {
        // A cover has to follow its video right away.
        if (contentSession?.isCovered == true) return false
        val nextReadAt = lastScreenReadEndedAt + SCREEN_READ_GAP_MILLIS
        if (SystemClock.uptimeMillis() >= nextReadAt) return false
        isScreenReadHeld = true
        mainHandler.removeCallbacks(delayedScreenRead)
        mainHandler.postAtTime(delayedScreenRead, nextReadAt)
        return true
    }

    /** Reads the screen for the events that were held back, unless another read already covered them. */
    private fun readHeldScreen() {
        if (!isScreenReadHeld) return
        if (powerManager.isInteractive) {
            // The events may come from several apps, so go by the windows instead of one event's package.
            updateFromScreen(eventPackage = null, windowsChanged = true)
        } else {
            isScreenReadHeld = false
            handleTrackedAppExit("screen is off at a held screen read")
        }
    }

    /**
     * Reads the current screen, then starts, updates or ends the content session to match it.
     *
     * @param eventPackage Package name reported by the accessibility event, if any.
     * @param windowsChanged True to find the foreground app from the current windows instead of [eventPackage].
     */
    private fun updateFromScreen(eventPackage: String?, windowsChanged: Boolean) {
        // Going by one event's package can miss what the held events were about, so those still need their own read.
        if (windowsChanged) {
            isScreenReadHeld = false
            mainHandler.removeCallbacks(delayedScreenRead)
        }
        val scan = contentScanner.scan(
            eventPackage,
            windowsChanged,
            contentSession?.app,
            currentForegroundBrainRotApp,
            contentSession?.takeIf { it.isCovered }?.content?.cover,
        )
        lastScreenReadEndedAt = SystemClock.uptimeMillis()
        if (scan.trackedAppExited) handleTrackedAppExit("covered app lost foreground")
        val userActiveApp = scan.foregroundApp
        updateForegroundAppState(userActiveApp)
        if (userActiveApp == null && contentSession == null) return
        if (!scan.rootAvailable) {
            validateTrackedAppState("Root node missing")
            return
        }
        val detectedContent = scan.content

        // No match means the user left the video, even if they stayed inside the same app.
        if (detectedContent != null) {
            onBlockedContentDetected(detectedContent)
        } else {
            if (contentSession != null) {
                Timber.v("Brain rot content no longer detected, triggering exit")
                onBlockedContentExited()
            }
            // Returning directly to an allowed screen must also clear a retained window cover.
            if (userActiveApp?.coverDetector != null) {
                blockedContentOverlayManager.hide()
            }
        }
    }

    /**
     * Waits for a block [decision] without reading the screen for every event that arrives in the meantime.
     *
     * The answer comes back through the main thread's queue. On a busy device many events are already waiting there,
     * and reading the screen for each of them would hold up the block for a second or more. They would all read the
     * same current screen, so a single read after the decision replaces them. That read can end or replace the
     * session, so check it again before blocking.
     */
    private suspend fun <T> awaitBlockDecision(decision: suspend () -> T): T {
        pendingBlockDecisions++
        val answer = try {
            decision()
        } finally {
            pendingBlockDecisions--
        }
        readHeldScreen()
        return answer
    }

    /** Records when the user opens or leaves a monitored app and adjusts tracking accordingly. */
    private fun updateForegroundAppState(nextApp: ResolvedBlockableApp?) {
        val previousApp = currentForegroundBrainRotApp
        if (previousApp == nextApp) return

        if (previousApp != null) {
            Timber.v("*** User appears to have left a brain rot app: %s (%s)", previousApp.app.name, previousApp.packageId)
            sessionTracker.onAppClose()
            // When exiting to an unmonitored screen (e.g. launcher or home), reset the saved activity
            if (nextApp == null && currentActivity?.packageName == previousApp.packageId) {
                currentActivity = null
            }
        }

        if (nextApp != null) {
            Timber.v("**** User appears to have entered a brain rot app: %s (%s)", nextApp.app.name, nextApp.packageId)
            sessionTracker.onAppOpen(nextApp.app)
        }

        currentForegroundBrainRotApp = nextApp
        refreshServiceConfig()
    }

    /** Called when the accessibility service is interrupted by the system. */
    override fun onInterrupt() = Unit

    /** Cleans up overlays, cancels handlers, and stops all background jobs when the service is destroyed. */
    override fun onDestroy() {
        AccessibilityServiceConnection.onDisconnected()
        AccessibilityServiceConnection.setRunning(this, running = false)
        super.onDestroy()
        if (isBackupProcess) return
        Timber.d(
            "Service state at destroy: hasContentSession=%b, viewingApp=%s",
            contentSession != null, viewingSession?.app,
        )
        stopPeriodicCheck()
        mainHandler.removeCallbacks(coveredContentCheck)
        mainHandler.removeCallbacks(delayedScreenRead)
        blockedContentOverlayManager.hide()
        timerOverlayManager.cleanup()
        serviceScope.cancel()
    }

    /** Handles detected blocked content by updating the active session or starting a new one. */
    private fun onBlockedContentDetected(detectedContent: DetectedBlockedContent) {
        val activeSession = contentSession
        if (activeSession != null) {
            // A cover and a Back action need separate sessions, even inside the same app.
            if (!activeSession.content.canContinueWith(detectedContent)) {
                onBlockedContentExited()
            } else {
                val content = detectedContent.keepingDmExemptionOf(activeSession.content)
                val suppressionChanged = activeSession.blockingSuppressed != content.blockingSuppressed
                activeSession.content = content
                if (activeSession.isCovered && content.cover?.let { blockedContentOverlayManager.show(it) } != true) {
                    // The failed update removed the cover. Start a new viewing period below.
                    onBlockedContentExited()
                } else {
                    if (suppressionChanged) onDmExemptionChanged(activeSession)
                    return
                }
            }
        }

        contentSession = ContentSession(detectedContent, System.currentTimeMillis())
        onBlockedContentEntered()
    }

    /**
     * Applies a DM answer that changed while [session]'s video is on screen.
     * A DM video hides its sender and reply bar while it closes, just like when the user swipes on to another video.
     * Pressing Back right away would land on the chat behind it and leave that too, so look again after a moment.
     */
    private fun onDmExemptionChanged(session: ContentSession) {
        if (session.blockingSuppressed || session.content.blockAction == ContentBlockAction.CoverVideoRegion) {
            reconsiderVisibleContent()
            return
        }
        Timber.d("Video no longer looks like one sent in a DM, checking again in %d ms", DM_ENDED_DELAY_MILLIS)
        mainHandler.removeCallbacks(videoCheckRunnable)
        mainHandler.removeCallbacks(blockRetryCheck)
        blockRetrySession = session
        wasInOtherApp = contentScanner.lastForegroundPackage != session.app.packageId
        mainHandler.postDelayed(blockRetryCheck, DM_ENDED_DELAY_MILLIS)
    }

    /**
     * Called when the user starts viewing blocked content.
     * Starts periodic limit checks and displays the timer overlay if enabled.
     */
    private fun onBlockedContentEntered() {
        val session = viewingSession ?: return
        Timber.d("Entered blocked content at %d (app=%s, paused=%b)", session.startedAtMillis, session.app, isPauseActive())

        // Expand service scope to detect when user leaves the app (e.g. to launcher)
        refreshServiceConfig()

        startPeriodicCheck()

        serviceScope.launch {
            // Load timer settings alongside usage so displaying the timer does not add another wait.
            val timerConfig = if (currentTimerOverlayEnabled) async { loadTimerConfig() } else null
            val (dailyUsageMillis, shouldBlock) = awaitBlockDecision {
                // Share this usage reading with the timer, including during a pause or DM exemption.
                val usage = sessionTracker.getDailyUsage()
                usage to blockingManager.onEnterBlockedContent(usage)
            }
            // Reading the limit may take time. Ignore the answer if the user has already left.
            if (viewingSession !== session) return@launch
            if (!isBlockingSuppressed && shouldBlock) {
                Timber.i("Blocking on enter")
                enforceBlocking(session)
                return@launch
            }

            // Viewing is allowed now, so remove any cover kept from an earlier visit.
            if (session.app.coverDetector != null) {
                blockedContentOverlayManager.hide()
            }

            if (currentTimerOverlayEnabled) {
                // The saved timer preference may have finished loading during the blocking check.
                val config = if (timerConfig != null) timerConfig.await() else loadTimerConfig()
                if (config != null) {
                    showTimerOverlayIfEnabled(session, config, dailyUsageMillis)
                }
            }

            if (isBlockingSuppressed) {
                Timber.d(
                    "Skipping blocking check on enter, but tracking usage (paused=%b, suppressed=%b)",
                    isPauseActive(),
                    session.blockingSuppressed,
                )
            } else {
                Timber.d("Content allowed on enter, will monitor usage")
            }
        }
    }

    /** A timer settings failure should skip the timer without interrupting blocking. */
    private suspend fun loadTimerConfig(): BlockingConfig? = try {
        blockingConfigRepository.getConfig()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.w(e, "Could not load timer settings; skipping the timer overlay")
        null
    }

    /** Shows the timer using the settings and usage already loaded for this viewing session. */
    private fun showTimerOverlayIfEnabled(session: ContentSession, config: BlockingConfig, dailyUsageMillis: Long) {
        // Reads can finish after navigation. Only show the timer for the same viewing session.
        if (!currentTimerOverlayEnabled || viewingSession !== session) return

        Timber.v("Showing timer overlay")
        // This coroutine already runs on the main thread, so no Handler post is needed.
        if (config.activeOption == BlockOption.IntervalTimer) {
            timerOverlayManager.showInterval(
                sessionStartAt = session.startedAtMillis,
                intervalUsage = config.intervalUsage,
                intervalLengthMillis = config.settings.intervalLengthMillis,
            )
        } else {
            timerOverlayManager.showDaily(
                sessionStartAt = session.startedAtMillis,
                dailyUsageMillis = dailyUsageMillis,
            )
        }
    }

    /**
     * Called when the user leaves blocked content.
     * Stops usage checks, hides overlays, and records the completed viewing session.
     *
     * @param appLeft True if the user switched away from the host app entirely.
     */
    private fun onBlockedContentExited(appLeft: Boolean = false) {
        val session = contentSession
        contentSession = null
        val hadCover = session?.content?.cover != null
        val finished = session?.finish(System.currentTimeMillis())
        stopPeriodicCheck()
        mainHandler.removeCallbacks(coveredContentCheck)
        // Keep an attached cover during app switching, but remove it when changing screens in the app.
        if (hadCover) {
            if (appLeft) {
                blockedContentOverlayManager.onAppExit(powerManager.isInteractive)
            } else {
                blockedContentOverlayManager.hide()
            }
        }
        refreshServiceConfig()
        if (finished == null) return // A covered player already finished its viewing session.
        timerOverlayManager.hide(finished.startedAtMillis, finished.endedAtMillis)
        serviceScope.launch { saveViewing(finished) }
    }

    /** Records viewing time in the session tracker and closes the session with the blocking manager. */
    private suspend fun saveViewing(finished: FinishedViewing) {
        if (finished.durationMillis >= MIN_TRACKED_DURATION_MILLIS) {
            sessionTracker.addToDailyUsage(finished.durationMillis, finished.app.app)
            blockingManager.onExitBlockedContent(finished.startedAtMillis, finished.endedAtMillis)
        } else {
            // Sub-second duration (such as content immediately blocked on enter) does not count as viewed content.
            blockingManager.onExitBlockedContent(finished.startedAtMillis, finished.startedAtMillis)
        }
    }

    /** Starts periodic checks to monitor usage limits while content is visible. */
    private fun startPeriodicCheck() {
        Timber.d("Starting periodic usage checks (every 1 second)")
        mainHandler.removeCallbacks(videoCheckRunnable)
        mainHandler.postDelayed(videoCheckRunnable, 1000)
    }

    /** Stops periodic usage checks when the user exits blocked content. */
    private fun stopPeriodicCheck() {
        mainHandler.removeCallbacks(videoCheckRunnable)
        mainHandler.removeCallbacks(blockRetryCheck)
        blockRetrySession = null
        wasInOtherApp = false
        Timber.d("Stopped periodic usage checks")
    }

    /** Enforces the active blocking policy by attaching a cover overlay or performing Back navigation. */
    private suspend fun enforceBlocking(session: ContentSession) {
        if (viewingSession !== session || isBlockingSuppressed) return
        when (val action = session.content.blockAction) {
            is ContentBlockAction.PerformGlobalAction -> {
                if (blockRetrySession === session) return
                val globalAction = session.nextGlobalAction(action)
                // Reading the windows again would hold up the press on a busy phone.
                wasInOtherApp = contentScanner.lastForegroundPackage != session.app.packageId
                performGlobalAction(globalAction)
                mainHandler.removeCallbacks(videoCheckRunnable)
                mainHandler.removeCallbacks(blockRetryCheck)
                // Leaving the video ends the session, which cancels this check. If the user is still on it, try again.
                // Home is the last try: a video still visible after it is in a window the user isn't in.
                if (globalAction != GLOBAL_ACTION_HOME) {
                    blockRetrySession = session
                    mainHandler.postDelayed(blockRetryCheck, BLOCK_RETRY_DELAY_MILLIS)
                }
            }

            ContentBlockAction.CoverVideoRegion -> {
                // The user may have switched apps while we were waiting for the blocking decision.
                if (!contentScanner.isAppVisible(session.app)) {
                    handleTrackedAppExit("app lost foreground before covering")
                    return
                }
                val cover = session.content.cover ?: return
                // Returning from Recents can replace the app's drawing surface without resizing it.
                // Reattach now; normal screen updates can keep using that attachment.
                if (!blockedContentOverlayManager.show(cover, refreshAttachment = true)) {
                    startPeriodicCheck()
                    return
                }
                // Stop counting only after the cover was shown successfully.
                val finished = session.cover(System.currentTimeMillis()) ?: return
                stopPeriodicCheck()
                timerOverlayManager.dismissImmediately()
                refreshServiceConfig()
                saveViewing(finished)
                scheduleCoveredContentCheck()
            }
        }
    }

    /** Periodically checks whether a covered video is still on screen or if new allowance is available. */
    private val coveredContentCheck = Runnable {
        refreshDetectedContent()
        reconsiderVisibleContent()
    }

    private fun scheduleCoveredContentCheck() {
        mainHandler.removeCallbacks(coveredContentCheck)
        if (contentSession?.isCovered == true) {
            mainHandler.postDelayed(coveredContentCheck, 1000)
        }
    }

    /** Re-scans visible windows to update the current content session. */
    private fun refreshDetectedContent() {
        if (!validateTrackedAppState("Content refresh")) return
        val session = contentSession
        val app = session?.app ?: currentForegroundBrainRotApp
        if (app == null) {
            // Preferences can load before the first app event; discover what is already open.
            val scan = contentScanner.scan(eventPackage = null, windowsChanged = true, trackedApp = null, foregroundApp = null)
            updateForegroundAppState(scan.foregroundApp)
            scan.content?.let(::onBlockedContentDetected)
            return
        }
        val activeCover = session?.takeIf { it.isCovered }?.content?.cover
        val content = contentScanner.findVisibleBlockedContent(app, activeCover)
        if (content != null) {
            onBlockedContentDetected(content)
        } else if (session != null) {
            onBlockedContentExited()
        }
    }

    /** Checks if the user's latest settings or allowances should block or unblock the current screen. */
    private fun reconsiderVisibleContent() {
        val current = contentSession ?: return
        if (current.app.coverDetector != null && !contentScanner.isAppVisible(current.app)) {
            handleTrackedAppExit("app lost foreground before reconsidering content")
            return
        }
        serviceScope.launch {
            if (!current.isCovered) {
                if (!isBlockingSuppressed &&
                    awaitBlockDecision {
                        blockingManager.onPeriodicCheck(System.currentTimeMillis() - current.startedAtMillis)
                    } == BlockingResult.BlockNow
                ) {
                    enforceBlocking(current)
                }
            } else {
                // Query blocking policy without starting a viewing session or recording usage prematurely.
                val shouldBlock = blockingManager.shouldBlockContent()
                if (contentSession !== current || (shouldBlock && !isBlockingSuppressed)) {
                    scheduleCoveredContentCheck()
                    return@launch
                }
                // Transition the covered session into an active viewing session and start counting usage from now.
                val viewing = ContentSession(current.content, System.currentTimeMillis())
                contentSession = viewing
                mainHandler.removeCallbacks(coveredContentCheck)
                onBlockedContentEntered()
            }
        }
    }

    /**
     * Updates accessibility event filtering.
     *
     * @param listenToAll If true, listens to all packages to detect exits; if false, filters to target apps to save battery.
     */
    private fun updateServiceConfig(listenToAll: Boolean) {
        val info = serviceInfo ?: return

        // Do not delay Home/app-switching events while covered, or the old screen cover can linger.
        info.notificationTimeout = if (contentSession?.isCovered == true) 0L else DEFAULT_NOTIFICATION_TIMEOUT_MS

        if (listenToAll) {
            info.packageNames = null // Listen to all
            Timber.d("Expanded service configuration to listen to all packages")

            // Ensure windows are available for visibility-based exit checks.
            info.flags = info.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        } else {
            info.packageNames = BlockableApp.entries.flatMap { it.getPackageIds() }.toTypedArray()
            Timber.d("Restricted service configuration to target packages only")
        }
        serviceInfo = info
    }

    /** Reopens Scrolless after the user grants accessibility permissions in system settings. */
    private fun bringAppToForeground() {
        try {
            val intent = packageManager.getLaunchIntentForPackage(packageName)
            intent?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            intent?.addFlags(android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            startActivity(intent)
            Timber.i("Successfully launched app to foreground")
        } catch (e: Exception) {
            Timber.e(e, "Failed to bring app to foreground")
        }
    }

    private companion object {
        /** Default event debounce timeout in ms (matches android:notificationTimeout in accessibility_service_config.xml). */
        const val DEFAULT_NOTIFICATION_TIMEOUT_MS = 250L

        /**
         * How long to wait for the screen to change after a Back before trying again.
         * Longer than the 1.2 s in which Block All ignores repeated blocks, so the retry isn't skipped.
         */
        const val BLOCK_RETRY_DELAY_MILLIS = 1_500L

        /** How long a DM video gets to close. The slowest one seen on a busy emulator took about 0.4 s. */
        const val DM_ENDED_DELAY_MILLIS = 700L

        /** Minimum viewing duration required to record usage. Sub-second visits (like immediate blocks) are ignored. */
        const val MIN_TRACKED_DURATION_MILLIS = 1_000L

        /** Rest after a screen read before a content change may start another. */
        const val SCREEN_READ_GAP_MILLIS = 200L

        /** How long after connecting the service will bring the app back if it was waiting. */
        val WAITING_FOR_ACCESSIBILITY_WINDOW = 5.seconds

        /** A backup of Scrolless takes a second or two. After this long, Android isn't going to close the process anymore. */
        val BACKUP_TIME_LIMIT = 5.minutes
    }
}
