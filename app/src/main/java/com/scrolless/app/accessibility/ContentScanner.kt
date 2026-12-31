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
import android.content.ComponentName
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.annotation.ChecksSdkIntAtLeast
import com.scrolless.app.core.model.BlockableApp
import com.scrolless.app.core.model.ContentBlockAction
import com.scrolless.app.core.model.DetectionMethod
import com.scrolless.app.core.model.DetectionNode
import com.scrolless.app.core.model.DmExemptionRule
import com.scrolless.app.core.model.OpenedWideVideoRule
import com.scrolless.app.core.model.ResolvedBlockableApp
import com.scrolless.app.ui.overlay.ContentCover
import com.scrolless.app.ui.overlay.ContentCoverTarget
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * Inspects visible windows to detect blocked content and compute cover bounds.
 *
 * Cover bounds let Scrolless block only the video player (e.g. TikTok feed)
 * while keeping the rest of the app (like Inbox and Profile) usable.
 */
internal class ContentScanner(
    private val service: AccessibilityService,
    private val windowAttachedCover: () -> Boolean,
    private val allowVideosSentByDm: () -> Boolean,
    private val includeStories: () -> Boolean,
    private val currentActivity: () -> ComponentName? = { null },
) {
    @get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private val useWindowAttachedCover
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && windowAttachedCover()

    /**
     * Scan results for the current screen.
     *
     * @property foregroundApp The app currently on screen, or null if the user is elsewhere.
     * @property trackedAppExited True if the user left the app we were tracking.
     * @property rootAvailable True if the window layout could be inspected.
     * @property content Details of any blocked video or screen found, or null if nothing matched.
     */
    data class Result(
        val foregroundApp: ResolvedBlockableApp?,
        val trackedAppExited: Boolean,
        val rootAvailable: Boolean,
        val content: DetectedBlockedContent?,
    )

    /**
     * Checks visible windows for apps and content that should be blocked.
     *
     * @param eventPackage Package name reported by the incoming accessibility event.
     * @param windowsChanged True to resolve the foreground package from the current windows, including scans without an event.
     * @param trackedApp Currently active tracked session app, if any.
     * @param foregroundApp Last known foreground target app.
     * @param activeCover Currently displayed cover, allowing detectors to keep an occluded player covered.
     */
    fun scan(
        eventPackage: String?,
        windowsChanged: Boolean,
        trackedApp: ResolvedBlockableApp?,
        foregroundApp: ResolvedBlockableApp?,
        activeCover: ContentCover? = null,
    ): Result {
        val appWindows = readWindows()
        val trackedAppExited = trackedApp?.coverDetector != null && !appWindows.isVisible(trackedApp)

        // Window-change events often omit package info, and synthetic rescans have no event.
        // In both cases, resolve the package directly from the active foreground window.
        val packageId = if (windowsChanged) {
            appWindows.foregroundPackage.orEmpty()
        } else {
            eventPackage.orEmpty()
        }

        val currentForegroundApp = if (trackedAppExited) null else foregroundApp
        val activeApp = resolveForegroundBrainRotApp(packageId, appWindows, currentForegroundApp)
        val remainingTrackedApp = if (trackedAppExited) null else trackedApp

        // Neither an active app nor an ongoing tracked session is on screen.
        if (activeApp == null && remainingTrackedApp == null) {
            return Result(null, trackedAppExited, true, null)
        }

        val root = findRootNode(appWindows, activeApp)

        // Prioritize activeApp.packageId so events from system UI or keyboards don't skip detection.
        val targetPackageId = activeApp?.packageId ?: packageId
        val content = root?.let {
            detectBlockedContent(targetPackageId, it, appWindows, remainingTrackedApp, activeCover)
        }
        return Result(activeApp, trackedAppExited, root != null, content)
    }

    private fun findRootNode(appWindows: AppWindows, activeApp: ResolvedBlockableApp?): AccessibilityNodeInfo? {
        // A window-attached cover may be the active root; read its parent application instead.
        if (useWindowAttachedCover && activeApp?.coverDetector != null) {
            return appWindows.roots.values.firstOrNull { it?.packageName?.toString() == activeApp.packageId }
        }
        return service.rootInActiveWindow
    }

    private fun resolveForegroundBrainRotApp(
        packageId: String,
        appWindows: AppWindows,
        currentForegroundBrainRotApp: ResolvedBlockableApp?,
    ): ResolvedBlockableApp? {

        val eventApp = BlockableApp.entries.firstNotNullOfOrNull { app ->
            app.resolvePackage(packageId)?.let { ResolvedBlockableApp(app, it) }
        }
        // Keyboard/system events may arrive while the tracked app remains visible.
        return eventApp?.takeIf(appWindows::isVisible)
            ?: currentForegroundBrainRotApp?.takeIf(appWindows::isVisible)
    }

    private fun detectBlockedContent(
        packageId: String,
        rootNode: AccessibilityNodeInfo,
        appWindows: AppWindows,
        trackedApp: ResolvedBlockableApp?,
        activeCover: ContentCover? = null,
    ): DetectedBlockedContent? {
        // Check each app/root pair once, including variants that share a package.
        val apps = buildList {
            trackedApp?.let(::add)
            BlockableApp.entries.forEach { app -> app.resolvePackage(packageId)?.let { add(ResolvedBlockableApp(app, it)) } }
        }.distinct()
        val roots = (listOf(rootNode) + appWindows.roots.values.filterNotNull()).distinct()
        return apps.firstNotNullOfOrNull { app ->
            // Only an existing session may fall back behind a keyboard or another active window.
            val candidates = if (app == trackedApp) roots else listOf(rootNode)
            candidates.firstNotNullOfOrNull { it.detectContent(app, appWindows, activeCover) }
        }
    }

    /**
     * Checks whether this node belongs to content we should track in [blockableApp].
     * Looks for a video area to cover, or a screen the app's normal blocking rule matches.
     * This only detects content; the service decides whether the user's limits require blocking it.
     *
     * @param appWindows Current app windows, used to check focus and locate the video window.
     * @param activeCover Existing cover, so we can still recognize a player hidden behind it.
     * @return The detected content and any DM exemption, or null if no content matches.
     */
    private fun AccessibilityNodeInfo.detectContent(
        blockableApp: ResolvedBlockableApp,
        appWindows: AppWindows,
        activeCover: ContentCover? = null,
    ): DetectedBlockedContent? {

        // We inspect several windows, so first make sure this node belongs to the app we want.
        if (packageName?.toString() != blockableApp.packageId) return null

        // Covers need foreground focus so they don't appear over another app after switching away.
        if (blockableApp.coverDetector != null && !appWindows.isVisible(blockableApp)) return null

        // If we can locate the video, we can cover just that area and leave the app's controls usable.
        val cover = detectContentCover(blockableApp, appWindows, activeCover)

        if (cover == null) {
            // Cover-only apps need a known video area. Without one, there is nowhere safe to put a cover.
            if (blockableApp.getBlockAction() == ContentBlockAction.CoverVideoRegion) return null

            // Other apps can use Back to leave content, but only if this screen matches their detection rule.
            if (!matchesBlockedContent(blockableApp, appWindows)) return null
        }

        // Keep tracking detected content even when the user's DM setting allows it through.
        return DetectedBlockedContent(
            app = blockableApp,
            dmExemption = dmExemption(blockableApp, cover),
            cover = cover,
        )
    }

    private fun AccessibilityNodeInfo.detectContentCover(
        app: ResolvedBlockableApp,
        appWindows: AppWindows,
        activeCover: ContentCover? = null,
    ): ContentCover? {
        val detector = app.coverDetector ?: return null
        val activeBounds = activeCover?.target?.takeIf { target ->
            when (target) {
                is ContentCoverTarget.Window -> target.windowId == windowId
                is ContentCoverTarget.Screen -> !useWindowAttachedCover
            }
        }?.bounds
        val bounds = detector.coverBounds(coverNodes(app, detector.viewIds), activeBounds) ?: return null
        // Older Android positions covers on the screen. Android 14+ attaches them to an app window.
        val target = if (useWindowAttachedCover) {
            val targetWindow = appWindows.roots.keys.firstOrNull { it.id == windowId } ?: return null
            ContentCoverTarget.Window(windowId, targetWindow.displayId, bounds)
        } else {
            ContentCoverTarget.Screen(bounds)
        }
        return ContentCover(target, detector.titleRes, detector.descriptionRes)
    }

    /** Looks for blocked content across all visible windows of [blockableApp]. */
    fun findVisibleBlockedContent(blockableApp: ResolvedBlockableApp, activeCover: ContentCover? = null): DetectedBlockedContent? {
        val appWindows = readWindows()
        return appWindows.roots.values.firstNotNullOfOrNull { it?.detectContent(blockableApp, appWindows, activeCover) }
    }

    /** Checks for an app window; cover-based apps must also have foreground focus. */
    fun isAppVisible(app: ResolvedBlockableApp): Boolean = readWindows().isVisible(app)

    /** The app that was in front when the windows were last read. Asking for it doesn't read them again. */
    var lastForegroundPackage: String? = null
        private set

    private fun readWindows() = AppWindows(service.windows).also { lastForegroundPackage = it.foregroundPackage }

    /** Checks if the user is in [app], so Back and Home go to it. Its own dialogs and sheets count; the keyboard isn't an app. */
    fun isAppInFront(app: ResolvedBlockableApp): Boolean = readWindows().foregroundPackage == app.packageId

    /**
     * Captures a synchronous snapshot of application windows.
     * Never retain this across suspension or between events.
     */
    private inner class AppWindows(windows: List<AccessibilityWindowInfo>) {
        // Map application windows to their root accessibility nodes; ignores system bars and overlays.
        val roots = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.associateWith { it.root }

        /** Matches the window title or the last activity reported for the same package. */
        fun matchesActivity(targetWindowId: Int, activityName: String): Boolean {
            val (window, root) = roots.entries.firstOrNull { it.key.id == targetWindowId } ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                window.title?.toString()?.contains(activityName, ignoreCase = true) == true
            ) {
                return true
            }
            val activity = currentActivity() ?: return false
            return activity.packageName == root?.packageName?.toString() &&
                activity.className.contains(activityName, ignoreCase = true)
        }

        // Determine which package currently has user focus or active interaction.
        val foregroundPackage = foregroundAppPackage(
            roots.map { (window, root) ->
                InteractiveWindowState(
                    packageName = root?.packageName?.toString(),
                    isApplication = true,
                    isActive = window.isActive,
                    isFocused = window.isFocused,
                )
            },
        )

        // Covers require foreground focus; other apps only need a visible window.
        fun isVisible(app: ResolvedBlockableApp): Boolean = if (app.coverDetector != null) {
            foregroundPackage == app.packageId
        } else {
            roots.values.any { it?.packageName?.toString() == app.packageId }
        }
    }

    // Read only the IDs requested by this app's detector; do not walk the whole screen tree.
    private fun AccessibilityNodeInfo.coverNodes(app: ResolvedBlockableApp, viewIds: Set<String>): List<ContentCoverNode> =
        viewIds.flatMap { id ->
            findAccessibilityNodeInfosByViewId("${app.packageId}:id/$id").map { node ->
                ContentCoverNode(id, node.coverBounds(), node.isVisibleToUser)
            }
        }

    // The rectangle must use the same origin as the overlay that will draw it.
    private fun AccessibilityNodeInfo.coverBounds(): ContentBounds {
        val bounds = android.graphics.Rect()
        if (useWindowAttachedCover) {
            getBoundsInWindow(bounds)
        } else {
            getBoundsInScreen(bounds)
        }
        return ContentBounds(bounds.left, bounds.top, bounds.right, bounds.bottom)
    }

    /** Checks if the screen matches a known video layout or view ID for [blockableApp]. */
    private fun AccessibilityNodeInfo.matchesBlockedContent(blockableApp: ResolvedBlockableApp, appWindows: AppWindows): Boolean {
        return matchesDetectionMethod(blockableApp, blockableApp.getDetectionMethod(includeStories()), appWindows)
    }

    private fun AccessibilityNodeInfo.matchesDetectionMethod(
        blockableApp: ResolvedBlockableApp,
        detectionMethod: DetectionMethod,
        appWindows: AppWindows,
    ): Boolean {
        if (detectionMethod is DetectionMethod.ActivityName) {
            return appWindows.matchesActivity(windowId, detectionMethod.activityName)
        }

        if (detectionMethod is DetectionMethod.AnyOf) {
            if (detectionMethod.detectionMethods.any {
                    it is DetectionMethod.ActivityName && appWindows.matchesActivity(windowId, it.activityName)
                }
            ) {
                return true
            }

            // Rules found by view ID use Android's indexed lookup, which also reaches views the tree walk can't see,
            // so each one is checked on its own. The other rules share a single tree walk.
            val (indexed, walked) = detectionMethod.detectionMethods.partition {
                it is DetectionMethod.ViewId || blockableApp.getAnchorViewIds(it) != null
            }
            if (indexed.isNotEmpty()) {
                if (indexed.any { matchesDetectionMethod(blockableApp, it, appWindows) }) return true
                val remaining = walked.filterNot { it is DetectionMethod.ActivityName }
                return remaining.isNotEmpty() && matchesComplexBlockedContent(blockableApp, DetectionMethod.AnyOf(remaining))
            }
        }

        // View IDs are indexed by Android, so use the platform lookup instead of walking the tree.
        if (detectionMethod is DetectionMethod.ViewId) {
            return hasVisibleViewId(blockableApp.getViewId(detectionMethod))
        }

        return matchesComplexBlockedContent(blockableApp, detectionMethod)
    }

    /**
     * Checks whether the user's DM allowance applies to this screen.
     * Skips layout checks when that setting is off or the app has no DM rule, so ordinary blocking
     * remains unchanged. [cover] supplies player bounds only for rules that check a reply's position.
     */
    private fun AccessibilityNodeInfo.dmExemption(blockableApp: ResolvedBlockableApp, cover: ContentCover?): DmExemption {
        // Only check layout rules if the user explicitly enabled DM video allowance in settings.
        if (!allowVideosSentByDm()) return DmExemption.DoesNotApply
        val rule = blockableApp.dmExemptionRule ?: return DmExemption.DoesNotApply
        return checkVideoSentInDm(blockableApp, rule, cover)
    }

    /**
     * Checks the screen against all conditions in the app's DM rule before exempting a video.
     * Required IDs must be visible, forbidden IDs must be absent, and an any-of group needs a match.
     * If reply labels are configured, a matching button must also sit below the player in [cover].
     *
     * When only some DM view IDs are missing, the answer is [DmExemption.Unclear] rather than a no, because apps
     * hide some of them while the user holds a video to speed it up. With none of them visible, nothing on screen
     * points to a DM, so the answer is a clear no, unless the user is typing in one of the rule's typing fields,
     * such as Instagram's comment box, whose keyboard briefly hides them. A forbidden ID or a missing reply button
     * is always a clear no.
     */
    private fun AccessibilityNodeInfo.checkVideoSentInDm(
        app: ResolvedBlockableApp,
        rule: DmExemptionRule,
        cover: ContentCover?,
    ): DmExemption {
        // If an app defines no DM rules, we cannot determine DM state; fail closed (do not exempt).
        if (rule.requiredViewIds.isEmpty() && rule.anyOfViewIds.isEmpty() && rule.replyLabelsBelowPlayer == null) {
            return DmExemption.DoesNotApply
        }

        // If any feed-only or non-DM indicator is on screen (e.g. "suggested reels" title),
        // reject exemption immediately to prevent accidental unblocking of the feed.
        if (rule.forbiddenViewIds.any { hasVisibleViewId(app.getViewId(it)) }) return DmExemption.DoesNotApply

        rule.replyLabelsBelowPlayer?.let { labels ->
            if (cover == null || !hasReplyBelowPlayer(labels, cover.target.bounds) { it.coverBounds() }) {
                return DmExemption.DoesNotApply
            }
        }

        // All required DM elements (e.g. sender username, reply input) must be simultaneously visible,
        // and if any-of elements are specified, at least one must be present on screen.
        val requiredVisible = rule.requiredViewIds.count { hasVisibleViewId(app.getViewId(it)) }
        val anyOfVisible = rule.anyOfViewIds.any { hasVisibleViewId(app.getViewId(it)) }
        return when {
            requiredVisible == rule.requiredViewIds.size && (rule.anyOfViewIds.isEmpty() || anyOfVisible) -> DmExemption.Applies

            // Some DM element is still on screen, such as Instagram's reply bar while a reel plays at 2x.
            requiredVisible > 0 || anyOfVisible || isTyping(app, rule) -> DmExemption.Unclear

            else -> DmExemption.DoesNotApply
        }
    }

    /**
     * True while one of [rule]'s typing fields has input focus. The field gets focus on the tap, before the keyboard
     * opens, and keeps it until its keyboard has closed, even while it slides off screen with the keyboard.
     */
    private fun isTyping(app: ResolvedBlockableApp, rule: DmExemptionRule): Boolean {
        if (rule.typingFieldViewIds.isEmpty()) return false
        val focused = service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        return focused.viewIdResourceName in rule.typingFieldViewIds.map(app::getViewId)
    }

    /**
     * Finds nodes with the given fully-qualified [viewId] and verifies at least one is visible
     * to the user with positive screen dimensions.
     */
    private fun AccessibilityNodeInfo.hasVisibleViewId(viewId: String): Boolean {
        return findAccessibilityNodeInfosByViewId(viewId).any(::isNodeVisibleToTheUser)
    }

    /**
     * Scans the view hierarchy for complex layout patterns, and stops as soon as the rule matches.
     * Skips web pages and views too small to hold what the rule looks for, and gives up after [MAX_NODES_READ] nodes.
     */
    private fun AccessibilityNodeInfo.matchesComplexBlockedContent(
        blockableApp: ResolvedBlockableApp,
        detectionMethod: DetectionMethod,
    ): Boolean {
        blockableApp.getAnchorViewIds(detectionMethod)?.let { anchorViewIds ->
            return matchesFromAnchors(blockableApp, detectionMethod, anchorViewIds)
        }

        val structuralNodes = mutableListOf<DetectionNode>()
        val structuralClassNames = blockableApp.getStructuralClassNames(detectionMethod)
        val nodesToVisit = ArrayDeque<Pair<AccessibilityNodeInfo, Int?>>()
        // Read last. Facebook keeps the feed loaded while the Reels tab is open, and a Reel is found long before we need that.
        val hiddenNodesToVisit = ArrayDeque<Pair<AccessibilityNodeInfo, Int?>>()
        val rootBounds = android.graphics.Rect().also(::getBoundsInScreen)
        var nextStructuralNodeId = 0
        var nodesRead = 0
        nodesToVisit.add(this to null)

        while (true) {
            val (node, parentStructuralNodeId) =
                nodesToVisit.removeFirstOrNull() ?: hiddenNodesToVisit.removeFirstOrNull() ?: break
            val isVisible = isNodeVisibleToTheUser(node)
            var structuralNodeId: Int? = null

            // Invisible nodes cannot match any rule. But still visit their children because Android can
            // expose visible descendants below an invisible accessibility wrapper.
            if (isVisible) {
                val nodeBounds = android.graphics.Rect().also(node::getBoundsInScreen)
                val widthFraction = nodeBounds.width().fractionOf(rootBounds.width())
                val heightFraction = nodeBounds.height().fractionOf(rootBounds.height())
                val fastNode = DetectionNode(nodeId = -1, viewId = node.viewIdResourceName, screenHeightFraction = heightFraction)

                if (blockableApp.matchesFastDetectionNode(fastNode, detectionMethod)) {
                    return true
                }

                // The view we look for isn't inside a smaller one, so skip everything in it (most of a feed).
                if (!blockableApp.canHoldMatch(widthFraction, heightFraction, detectionMethod)) continue

                val className = node.className?.toString()
                if (className in structuralClassNames) {
                    val nodeId = nextStructuralNodeId++
                    structuralNodeId = nodeId
                    structuralNodes += DetectionNode(
                        nodeId = nodeId,
                        parentNodeId = parentStructuralNodeId,
                        className = className,
                        screenWidthFraction = widthFraction,
                        screenHeightFraction = heightFraction,
                        isScrollable = node.isScrollable,
                        isLongClickable = node.isLongClickable,
                        isClickable = node.isClickable,
                    )
                    if (blockableApp.matchesDetectionNodes(structuralNodes, detectionMethod)) return true
                }
            }

            // No rule looks for a video inside a web page, and a long one has enough nodes to fill the memory.
            if (node.className?.toString() == WEB_VIEW_CLASS_NAME) continue

            // Skip irrelevant wrappers while keeping useful nodes linked to their nearest useful parent.
            val childStructuralParentId = structuralNodeId ?: parentStructuralNodeId
            for (index in 0 until node.childCount) {
                if (nodesRead++ >= MAX_NODES_READ) break
                val child = node.getChild(index) ?: continue
                val queue = if (child.isVisibleToUser) nodesToVisit else hiddenNodesToVisit
                queue.addLast(child to childStructuralParentId)
            }
        }

        return false
    }

    /**
     * Matches a layout rule by finding its innermost view by ID and reading only that view's parents.
     * This skips the full tree walk, which is costly in apps that redraw often (e.g. while a feed scrolls),
     * and also reaches views marked "not important for accessibility" that the tree walk never sees.
     */
    private fun AccessibilityNodeInfo.matchesFromAnchors(
        blockableApp: ResolvedBlockableApp,
        detectionMethod: DetectionMethod,
        anchorViewIds: Set<String>,
    ): Boolean {
        val structuralClassNames = blockableApp.getStructuralClassNames(detectionMethod)
        val rootBounds = android.graphics.Rect().also(::getBoundsInScreen)
        val containerTop by lazy {
            blockableApp.getTopContainerViewId(detectionMethod)
                ?.let { id -> findAccessibilityNodeInfosByViewId(id).firstOrNull(::isNodeVisibleToTheUser) }
                ?.let { android.graphics.Rect().also(it::getBoundsInScreen).top }
        }

        // Each anchor and the collected views above it are matched on their own, so the first match ends the scan.
        val excludedParentViewIds = blockableApp.getExcludedParentViewIds(detectionMethod)
        return anchorViewIds.flatMap(::findAccessibilityNodeInfosByViewId).any { anchor ->
            if (!isNodeVisibleToTheUser(anchor)) return@any false
            // Android prefetches the parents above the first one read, so climbing costs one request.
            val chain = generateSequence(anchor.parent) { it.parent }
                .filter { it.className?.toString() in structuralClassNames || it.viewIdResourceName in excludedParentViewIds }
                .filter(::isNodeVisibleToTheUser)
                .toList()
                .asReversed() + anchor
            val nodes = chain.mapIndexed { index, node ->
                val nodeBounds = android.graphics.Rect().also(node::getBoundsInScreen)
                DetectionNode(
                    nodeId = index,
                    parentNodeId = (index - 1).takeIf { it >= 0 },
                    viewId = node.viewIdResourceName,
                    className = node.className?.toString(),
                    screenWidthFraction = nodeBounds.width().fractionOf(rootBounds.width()),
                    screenHeightFraction = nodeBounds.height().fractionOf(rootBounds.height()),
                    isScrollable = node.isScrollable,
                    isLongClickable = node.isLongClickable,
                    isClickable = node.isClickable,
                    isAtContainerTop = containerTop?.let { nodeBounds.top <= it } == true,
                )
            }
            blockableApp.matchesDetectionNodes(nodes, detectionMethod) &&
                // Checked last, so only a screen that already looks like a reel pays for these lookups.
                blockableApp.openedWideVideoRule?.let { rule ->
                    val list = chain.lastOrNull { it.className?.toString() == rule.listClassName }
                    // Going full screen takes the list away. If that happened while it was read, this Reel isn't on screen anymore.
                    list != null && (isOpenedWideVideo(blockableApp, rule, list, anchor) || !list.refresh())
                } != true
        }
    }

    /** Checks whether [player], inside [list], plays a wide video the user opened themselves, which [rule] tells from a Reel. */
    private fun AccessibilityNodeInfo.isOpenedWideVideo(
        app: ResolvedBlockableApp,
        rule: OpenedWideVideoRule,
        list: AccessibilityNodeInfo,
        player: AccessibilityNodeInfo,
    ): Boolean {
        if (AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD in list.actionList) return false
        val container = findAccessibilityNodeInfosByViewId(app.getViewId(rule.atTopOf)).firstOrNull(::isNodeVisibleToTheUser)
            ?: return false
        val listBounds = list.screenBounds()
        val containerBounds = container.screenBounds()
        // Going in or out of the full-screen player turns the window. Until that ends its views are slanted and stick out of the
        // screen. They are read one after the other, each at its own angle, so their tops can't be compared.
        val isTurning = listBounds.left < 0 || containerBounds.left < 0
        if (!isTurning && listBounds.top > containerBounds.top) return false

        val playerBounds = player.screenBounds()
        val nodesToVisit = ArrayDeque(listOf(list))
        while (nodesToVisit.isNotEmpty()) {
            val node = nodesToVisit.removeFirst()
            if (node.className?.toString() == rule.fullscreenButtonClassName &&
                node.isClickable &&
                isNodeVisibleToTheUser(node) &&
                node.screenBounds().isFullscreenButtonOf(playerBounds, isTurning)
            ) {
                return true
            }
            for (index in 0 until node.childCount) node.getChild(index)?.let(nodesToVisit::addLast)
        }
        return false
    }

    /** Small and centered in the lower half of [player], unlike the round buttons at its side and the full-width rows under it. */
    private fun Rect.isFullscreenButtonOf(player: Rect, isTurning: Boolean): Boolean {
        if (!player.contains(this) || width() >= player.width() / 2) return false
        val fromCenterX = abs(centerX() - player.centerX())
        // The button can then be on any side of the player's center. Only the distance between them stays the same.
        if (isTurning) {
            val distance = hypot(fromCenterX.toFloat(), (centerY() - player.centerY()).toFloat())
            return distance <= max(player.width(), player.height()) * TURNING_BUTTON_DISTANCE
        }
        return top > player.centerY() && fromCenterX <= player.width() * CENTERED_TOLERANCE
    }

    private fun AccessibilityNodeInfo.screenBounds() = Rect().also(::getBoundsInScreen)

    private fun Int.fractionOf(total: Int): Float {
        return if (total > 0) (toFloat() / total).coerceIn(0f, 1f) else 0f
    }

    /** Checks if a view node is actually visible on screen with non-zero dimensions. */
    private fun isNodeVisibleToTheUser(node: AccessibilityNodeInfo): Boolean {
        val rect = android.graphics.Rect()
        node.getBoundsInScreen(rect)
        return node.isVisibleToUser && rect.width() > 0 && rect.height() > 0
    }

    private companion object {
        const val WEB_VIEW_CLASS_NAME = "android.webkit.WebView"

        /**
         * How many nodes one walk may read. The other app decides how many there are, and reading them all could freeze
         * Scrolless or fill its memory. The busiest Facebook screen we saw needs about 80.
         */
        const val MAX_NODES_READ = 500

        /** How far from the player's center a button may sit, as a part of the player's width, and still count as centered. */
        const val CENTERED_TOLERANCE = 0.02f

        /**
         * How far the full-screen button may be from the player's center while the window turns, as a part of the player's longer
         * side. In Facebook Lite it's at 0.17 to 0.19, and the nearest button at the side is never closer than 0.32.
         */
        const val TURNING_BUTTON_DISTANCE = 0.25f
    }
}
