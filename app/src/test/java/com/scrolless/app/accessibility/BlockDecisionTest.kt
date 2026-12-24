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

import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.scrolless.app.core.blocking.BlockingManager
import com.scrolless.app.core.model.BlockOption
import com.scrolless.app.core.model.BlockableApp
import com.scrolless.app.core.model.BlockingResult
import com.scrolless.app.core.model.BlockingSettings
import com.scrolless.app.core.repository.SessionTracker
import com.scrolless.app.core.repository.UserSettingsStore
import com.scrolless.app.ui.overlay.BlockedContentOverlayManager
import com.scrolless.app.ui.overlay.TimerOverlayManager
import java.lang.reflect.Proxy
import java.time.Duration
import kotlin.concurrent.thread
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAccessibilityService
import org.robolectric.util.ReflectionHelpers

/** Runs the real service with events queued on the main thread, as they are while a busy device opens a reel. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28, 35, 37], shadows = [IndexedTestNode::class, RecordingAccessibilityService::class])
class BlockDecisionTest {
    private val mainLooper = shadowOf(Looper.getMainLooper())
    private val mainHandler = Handler(Looper.getMainLooper())
    private val sessionTracker = FakeSessionTracker()
    private val blockingManager = FakeBlockingManager()

    // The service is never created, since that needs Hilt; the test sets the injected fields itself.
    private val service = Robolectric.buildService(ScrollessBlockAccessibilityService::class.java).get().also {
        it.sessionTracker = sessionTracker
        it.blockingManager = blockingManager
        it.blockedContentOverlayManager = BlockedContentOverlayManager()
        it.timerOverlayManager = TimerOverlayManager(unusedSettings())
    }

    /** What the service did, in order: "read" for each look at the screen and "back" for each Back press. */
    private val actions = Shadow.extract<RecordingAccessibilityService>(service).actions

    @Test
    fun `a block runs after a single screen read however many events are queued`() {
        openReel()
        repeat(20) { queueEvent() }
        answerDecision()

        mainLooper.idle()

        assertEquals(listOf("read", "back"), actions)
    }

    @Test
    fun `a block with no events queued runs without reading the screen again`() {
        openReel()
        answerDecision()

        mainLooper.idle()

        assertEquals(listOf("back"), actions)
    }

    @Test
    fun `a limit reached while watching is enforced after a single screen read`() {
        blockingManager.blocksOnEnter = false
        openReel()
        answerDecision()
        mainLooper.idle()
        actions.clear()

        sessionTracker.usage = CompletableDeferred()
        mainLooper.idleFor(Duration.ofSeconds(1))
        assertEquals("the periodic check reads the screen before asking", listOf("read"), actions)
        actions.clear()
        repeat(20) { queueEvent() }
        answerDecision()
        mainLooper.idle()

        assertEquals(listOf("read", "back"), actions)
    }

    @Test
    fun `leaving the app while the block is decided does not press Back there`() {
        openReel()
        service.showTestWindow("com.example.launcher")
        queueEvent(packageName = "com.example.launcher")
        answerDecision()

        mainLooper.idle()

        assertFalse("back" in actions)
        assertTrue(sessionTracker.appClosed)
    }

    @Test
    fun `leaving the reel inside the app while the block is decided does not press Back there`() {
        openReel()
        service.showTestWindow(INSTAGRAM, viewId = "feed_tab")
        queueEvent()
        answerDecision()

        mainLooper.idle()

        assertFalse("back" in actions)
        assertFalse(sessionTracker.appClosed)
    }

    @Test
    fun `leaving a story known only by its activity does not press Back on the next one`() {
        ReflectionHelpers.setField(service, "currentIncludeStories", true)
        service.showTestWindow(FACEBOOK, windowTitle = "Facebook")
        service.onAccessibilityEvent(event(FACEBOOK, "com.facebook.stories.viewer.activity.StoryViewerActivity"))
        assertTrue("the story was detected", sessionTracker.usageRequested)

        // Both activities have the same window title, so only this event tells them apart.
        queueEvent(FACEBOOK, "com.facebook.katana.activity.FbMainTabActivity")
        answerDecision()
        mainLooper.idle()

        assertFalse("back" in actions)
    }

    @Test
    fun `events held during a decision that allows viewing still end the session`() {
        blockingManager.blocksOnEnter = false
        openReel()
        service.showTestWindow(INSTAGRAM, viewId = "feed_tab")
        queueEvent()
        answerDecision()

        mainLooper.idle()

        assertEquals(1, blockingManager.exits)
    }

    @Test
    fun `leaving a reel sent in a chat does not press Back when its chat views hide first`() {
        openChatReel()
        // The periodic check comes while the reel is closing, and must not block either.
        mainLooper.idleFor(Duration.ofMillis(900))
        showReel()
        service.onAccessibilityEvent(event(INSTAGRAM))
        mainLooper.idleFor(Duration.ofMillis(300))

        // The chat shows without an event, so only a look at the screen can tell.
        service.showTestWindow(INSTAGRAM, viewId = "message_list")
        mainLooper.idleFor(Duration.ofSeconds(5))

        assertFalse("back" in actions)
        assertEquals(1, blockingManager.exits)
    }

    @Test
    fun `swiping from a reel sent in a chat to another reel is blocked within a second`() {
        openChatReel()
        showReel()
        service.onAccessibilityEvent(event(INSTAGRAM))

        mainLooper.idleFor(Duration.ofSeconds(1))

        assertEquals(1, actions.count { it == "back" })
    }

    @Test
    fun `a reel that shows its chat views again keeps playing and is still checked`() {
        openChatReel()
        showReel()
        service.onAccessibilityEvent(event(INSTAGRAM))
        showReel(CHAT_VIEWS)
        mainLooper.idleFor(Duration.ofSeconds(5))
        assertFalse("back" in actions)

        // The periodic check goes on, so a pause or setting that ends later still blocks the reel.
        actions.clear()
        mainLooper.idleFor(Duration.ofSeconds(1))
        assertTrue("read" in actions)
    }

    @Test
    fun `chat views that hide again just before the check start a new wait`() {
        openChatReel()
        showReel()
        service.onAccessibilityEvent(event(INSTAGRAM))
        showReel(CHAT_VIEWS)
        service.onAccessibilityEvent(event(INSTAGRAM))

        // The check itself is the first to see them hidden again, while the reel closes.
        showReel()
        mainLooper.idleFor(Duration.ofMillis(900))
        service.showTestWindow(INSTAGRAM, viewId = "message_list")
        mainLooper.idleFor(Duration.ofSeconds(5))

        assertFalse("back" in actions)
    }

    @Test
    fun `a chat reel that ends while the user is in the other split screen app does not press Back there`() {
        openChatReel()
        val reel = "clips_viewer_view_pager"
        val browserInFront = arrayOf(
            service.testWindow(INSTAGRAM, viewId = reel, focused = false),
            service.testWindow("com.android.chrome", windowId = 2),
        )
        service.showTestWindows(*browserInFront)
        service.onAccessibilityEvent(event(INSTAGRAM))

        // While the browser changes pages, Android says Instagram is in front.
        service.showTestWindow(INSTAGRAM, viewId = reel)
        mainLooper.idleFor(Duration.ofMillis(800))
        service.showTestWindows(*browserInFront)
        mainLooper.idleFor(Duration.ofSeconds(5))

        assertFalse("back" in actions)
    }

    @Test
    fun `leaving a reel sent in a chat before the first check is done does not press Back`() {
        allowVideosSentInChats()
        showReel(CHAT_VIEWS)
        service.onAccessibilityEvent(event(INSTAGRAM))

        showReel()
        queueEvent()
        answerDecision()
        mainLooper.idleFor(Duration.ofMillis(300))
        service.showTestWindow(INSTAGRAM, viewId = "message_list")
        mainLooper.idleFor(Duration.ofSeconds(5))

        assertFalse("back" in actions)
    }

    @Test
    fun `swiping from a TikTok sent in a chat to another one is checked right away`() {
        allowVideosSentInChats()
        showTikTok(sentInChat = true)
        service.onAccessibilityEvent(event(TIKTOK))
        answerDecision()
        mainLooper.idle()

        sessionTracker.usage = CompletableDeferred()
        sessionTracker.usageRequested = false
        showTikTok(sentInChat = false)
        service.onAccessibilityEvent(event(TIKTOK))
        mainLooper.idle()

        // TikTok gets a cover instead of a Back press, which can't close the chat, so there's nothing to wait for.
        assertTrue(sessionTracker.usageRequested)
    }

    @Test
    fun `many content changes at once are read twice, not once each`() {
        watchReel()

        repeat(20) { queueEvent(type = CONTENT_CHANGED) }
        mainLooper.idleFor(Duration.ofMillis(500))

        assertEquals(listOf("read", "read"), actions)
    }

    @Test
    fun `leaving the reel just after a screen read ends the session without another event`() {
        watchReel()
        service.onAccessibilityEvent(event(INSTAGRAM, type = CONTENT_CHANGED))

        service.showTestWindow(INSTAGRAM, viewId = "feed_tab")
        service.onAccessibilityEvent(event(INSTAGRAM, type = CONTENT_CHANGED))
        assertEquals("too soon to read again", 0, blockingManager.exits)
        mainLooper.idleFor(Duration.ofMillis(250))

        assertEquals(1, blockingManager.exits)
    }

    @Test
    fun `a new window is read right away, even just after another read`() {
        watchReel()
        service.onAccessibilityEvent(event(INSTAGRAM, type = CONTENT_CHANGED))

        service.showTestWindow(INSTAGRAM, viewId = "feed_tab")
        service.onAccessibilityEvent(event(INSTAGRAM))
        mainLooper.idle()

        assertEquals(1, blockingManager.exits)
    }

    @Test
    fun `a delayed screen read waits for a block decision`() {
        service.showTestWindow(INSTAGRAM, viewId = "feed_tab")
        service.onAccessibilityEvent(event(INSTAGRAM))
        service.onAccessibilityEvent(event(INSTAGRAM, type = CONTENT_CHANGED))
        // A setting that loads finds the reel first, so the read above is still due while the block is decided.
        showReel()
        ReflectionHelpers.callInstanceMethod<Unit>(service, "refreshDetectedContent")
        assertTrue("the reel was detected", sessionTracker.usageRequested)
        actions.clear()

        mainLooper.idleFor(Duration.ofMillis(500))
        assertEquals(emptyList<String>(), actions)

        answerDecision()
        mainLooper.idle()
        assertEquals(listOf("read", "back"), actions)
    }

    @Test
    fun `a reel is found when a system change follows its own right after switching apps`() {
        service.showTestWindow(FACEBOOK, viewId = "feed_tab")
        service.onAccessibilityEvent(event(FACEBOOK))

        showReel()
        service.onAccessibilityEvent(event(INSTAGRAM, type = CONTENT_CHANGED))
        service.onAccessibilityEvent(event(SYSTEM_UI, type = CONTENT_CHANGED))
        mainLooper.idleFor(Duration.ofMillis(250))

        assertTrue(sessionTracker.usageRequested)
    }

    @Test
    fun `a system window right after switching apps does not hide the reel that opened`() {
        service.showTestWindow(FACEBOOK, viewId = "feed_tab")
        service.onAccessibilityEvent(event(FACEBOOK))

        showReel()
        service.onAccessibilityEvent(event(INSTAGRAM, type = CONTENT_CHANGED))
        service.onAccessibilityEvent(event(SYSTEM_UI))
        mainLooper.idleFor(Duration.ofMillis(250))

        assertTrue(sessionTracker.usageRequested)
    }

    @Test
    fun `a window in the other split screen app does not hide the reel that opened`() {
        fun showInstagram(viewId: String) = service.showTestWindows(
            service.testWindow(INSTAGRAM, viewId = viewId),
            service.testWindow(YOUTUBE, windowId = 2, focused = false),
        )
        showInstagram("feed_tab")
        service.onAccessibilityEvent(event(INSTAGRAM))

        showInstagram("clips_viewer_view_pager")
        service.onAccessibilityEvent(event(INSTAGRAM, type = CONTENT_CHANGED))
        service.onAccessibilityEvent(event(YOUTUBE))
        mainLooper.idleFor(Duration.ofMillis(250))

        assertTrue(sessionTracker.usageRequested)
    }

    @Test
    fun `a limit reached just after leaving the reel does not press Back`() {
        blockingManager.blocksOnEnter = false
        openReel()
        answerDecision()
        mainLooper.idleFor(Duration.ofMillis(900))
        service.onAccessibilityEvent(event(INSTAGRAM, type = CONTENT_CHANGED))

        // Too soon to read the screen again, and the periodic check comes before the delayed read.
        service.showTestWindow(INSTAGRAM, viewId = "feed_tab")
        service.onAccessibilityEvent(event(INSTAGRAM, type = CONTENT_CHANGED))
        mainLooper.idleFor(Duration.ofMillis(500))

        assertFalse("back" in actions)
        assertEquals(1, blockingManager.exits)
    }

    @Test
    fun `leaving a covered TikTok for the inbox is noticed right away`() {
        blockingManager.blocksOnEnter = false
        showTikTok(sentInChat = false)
        service.onAccessibilityEvent(event(TIKTOK))
        answerDecision()
        mainLooper.idle()
        // A cover can't be drawn in this test, so mark the session as covered instead.
        ReflectionHelpers.getField<ContentSession>(service, "contentSession").cover(System.currentTimeMillis())

        service.showTestWindow(TIKTOK, viewId = "inbox")
        service.onAccessibilityEvent(event(TIKTOK, type = CONTENT_CHANGED))

        assertNull(ReflectionHelpers.getField<ContentSession?>(service, "contentSession"))
    }

    /** Opens a reel the user may watch, long enough ago that the next content change is read right away. */
    private fun watchReel() {
        blockingManager.blocksOnEnter = false
        openReel()
        answerDecision()
        mainLooper.idleFor(Duration.ofMillis(300))
        actions.clear()
    }

    private fun allowVideosSentInChats() = ReflectionHelpers.setField(service, "currentAllowVideosSentByDm", true)

    /** Shows a TikTok, with the reply button under it when it was sent in a chat. */
    private fun showTikTok(sentInChat: Boolean) {
        val window = service.testWindow(TIKTOK)
        val root = window.root // A copy, so it's put back once it has its views.
        fun add(bounds: Rect, change: AccessibilityNodeInfo.() -> Unit) {
            val node = testNode().apply {
                setSource(View(service))
                packageName = TIKTOK
                isVisibleToUser = true
                setBoundsInScreen(bounds)
                if (Build.VERSION.SDK_INT >= 34) setBoundsInWindow(bounds)
                change()
            }
            shadowOf(root).addChild(node)
        }
        add(Rect(0, 97, 1080, 2100)) { viewIdResourceName = "$TIKTOK:id/player_view" }
        if (sentInChat) {
            add(Rect(100, 2110, 700, 2210)) {
                className = "android.widget.Button"
                text = "Message Someone..."
                isEnabled = true
                isClickable = true
            }
        }
        shadowOf(window).setRoot(root)
        service.showTestWindows(window)
    }

    /** Opens a reel sent in a chat, which the user allows. */
    private fun openChatReel() {
        allowVideosSentInChats()
        showReel(CHAT_VIEWS)
        service.onAccessibilityEvent(event(INSTAGRAM))
        answerDecision()
        mainLooper.idle()
        actions.clear()
    }

    private fun showReel(childViewIds: List<String> = emptyList()) =
        service.showTestWindow(INSTAGRAM, viewId = "clips_viewer_view_pager", childViewIds = childViewIds)

    /** Detects a reel and leaves its block waiting for today's usage. */
    private fun openReel() {
        showReel()
        service.onAccessibilityEvent(event(INSTAGRAM))
        assertTrue("the reel was detected", sessionTracker.usageRequested)
        actions.clear()
    }

    private fun queueEvent(
        packageName: String = INSTAGRAM,
        className: String? = null,
        type: Int = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
    ) {
        val event = event(packageName, className, type)
        mainHandler.post { service.onAccessibilityEvent(event) }
    }

    @Suppress("DEPRECATION")
    private fun event(
        packageName: String,
        className: String? = null,
        type: Int = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
    ): AccessibilityEvent = AccessibilityEvent.obtain(type).apply {
        this.packageName = packageName
        this.className = className
    }

    /** Answers from another thread, like the database, so the service resumes behind the events already queued. */
    private fun answerDecision() = thread { sessionTracker.usage.complete(0L) }.join()

    /** Settings the timer needs only once it is on screen, which these tests never do. */
    private fun unusedSettings() = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(UserSettingsStore::class.java)) { _, method, _ ->
        error("Unexpected call to ${method.name}")
    } as UserSettingsStore

    private inner class FakeSessionTracker : SessionTracker {
        var usage = CompletableDeferred<Long>()
        var usageRequested = false
        var appClosed = false

        override suspend fun getDailyUsage(): Long {
            usageRequested = true
            return usage.await()
        }

        override suspend fun addToDailyUsage(sessionTime: Long, app: BlockableApp) = Unit
        override fun onAppOpen(app: BlockableApp) = Unit
        override fun onAppClose() {
            appClosed = true
        }
    }

    private inner class FakeBlockingManager : BlockingManager {
        var blocksOnEnter = true
        var exits = 0

        override suspend fun init(option: BlockOption, settings: BlockingSettings) = Unit
        override suspend fun onEnterBlockedContent(dailyUsageMillis: Long): Boolean = blocksOnEnter
        override suspend fun shouldBlockContent(): Boolean = true
        override suspend fun onPeriodicCheck(elapsedTime: Long): BlockingResult {
            sessionTracker.getDailyUsage()
            return BlockingResult.BlockNow
        }

        override suspend fun onExitBlockedContent(sessionStartMillis: Long, sessionEndMillis: Long) {
            exits++
        }
    }

    private companion object {
        const val CONTENT_CHANGED = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        const val INSTAGRAM = "com.instagram.android"
        const val FACEBOOK = "com.facebook.katana"
        const val TIKTOK = "com.zhiliaoapp.musically"
        const val YOUTUBE = "com.google.android.youtube"
        const val SYSTEM_UI = "com.android.systemui"
        val CHAT_VIEWS = listOf("sender_username_or_fullname", "sender_timestamp", "reply_bar_edittext")
    }
}

/** Records the service's looks at the screen and Back presses in the order they happened. */
@Implements(android.accessibilityservice.AccessibilityService::class)
class RecordingAccessibilityService : ShadowAccessibilityService() {
    val actions = mutableListOf<String>()

    @Implementation
    override fun getWindows(): List<AccessibilityWindowInfo> {
        actions += "read"
        return super.getWindows()
    }

    @Implementation
    override fun performGlobalAction(action: Int): Boolean {
        if (action == GLOBAL_ACTION_BACK) actions += "back"
        return super.performGlobalAction(action)
    }
}
