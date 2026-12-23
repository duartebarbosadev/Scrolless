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
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowAccessibilityNodeInfo

/**
 * Replaces the service's windows with one synthetic app window for scanner tests.
 * The window is active and focused, with a single root node and fixed, non-empty screen bounds.
 *
 * [viewId] is the resource name without the package prefix, such as `reel_viewer_root`.
 * [visible] controls the root node's visibility; the window remains present in the service's window list.
 * [childViewIds] adds a visible child under the root for each ID, for rules that need several views at once.
 * [content] adds the views inside the root node.
 */
internal fun AccessibilityService.showTestWindow(
    packageId: String,
    viewId: String? = null,
    contentDescription: String? = null,
    windowTitle: String? = null,
    visible: Boolean = true,
    windowId: Int = 1,
    childViewIds: List<String> = emptyList(),
    content: AccessibilityNodeInfo.() -> Unit = {},
) = showTestWindows(
    testWindow(packageId, viewId, contentDescription, windowTitle, visible, windowId, childViewIds = childViewIds, content = content),
)

/**
 * Builds one synthetic app window, as [showTestWindow] describes.
 * With [focused] false the window stays on screen but isn't the one the user is in, like the other half of a split screen.
 */
internal fun AccessibilityService.testWindow(
    packageId: String,
    viewId: String? = null,
    contentDescription: String? = null,
    windowTitle: String? = null,
    visible: Boolean = true,
    windowId: Int = 1,
    focused: Boolean = true,
    childViewIds: List<String> = emptyList(),
    content: AccessibilityNodeInfo.() -> Unit = {},
): AccessibilityWindowInfo {
    val root = testNode().apply {
        setSource(android.view.View(this@testWindow))
        packageName = packageId
        viewIdResourceName = viewId?.let { "$packageId:id/$it" }
        this.contentDescription = contentDescription
        isVisibleToUser = visible
        setBoundsInScreen(Rect(0, 97, 1080, 2298))
    }
    childViewIds.forEach { childId ->
        val child = testNode().apply {
            setSource(android.view.View(this@testWindow))
            packageName = packageId
            viewIdResourceName = "$packageId:id/$childId"
            isVisibleToUser = true
            setBoundsInScreen(Rect(0, 97, 1080, 300))
        }
        shadowOf(root).addChild(child)
    }
    val window = AccessibilityWindowInfo.obtain()
    shadowOf(window).apply {
        setId(windowId)
        setRoot(root)
        setType(AccessibilityWindowInfo.TYPE_APPLICATION)
        setActive(focused)
        setFocused(focused)
        if (windowTitle != null) setTitle(windowTitle)
    }
    shadowOf(root).setAccessibilityWindowInfo(window)
    root.content()
    return window
}

/** Replaces the service's windows with [windows], all on screen at once. The focused one is the active window. */
internal fun AccessibilityService.showTestWindows(vararg windows: AccessibilityWindowInfo) {
    val active = windows.firstOrNull { it.isFocused } ?: windows.first()
    shadowOf(this).apply {
        setRootInActiveWindow(active.root)
        setWindows(windows.toList())
    }
}

internal fun testNode(): AccessibilityNodeInfo = if (Build.VERSION.SDK_INT >= 33) {
    AccessibilityNodeInfo()
} else {
    @Suppress("DEPRECATION")
    AccessibilityNodeInfo.obtain()
}

class TestAccessibilityService : AccessibilityService() {
    /** The node returned as the input focus, which Robolectric can't look up on its own. */
    var inputFocus: AccessibilityNodeInfo? = null

    override fun onAccessibilityEvent(event: AccessibilityEvent) = Unit
    override fun onInterrupt() = Unit
    override fun findFocus(focus: Int): AccessibilityNodeInfo? = inputFocus.takeIf { focus == AccessibilityNodeInfo.FOCUS_INPUT }
}

/**
 * Shadow that emulates platform indexed view-ID lookup for Robolectric unit tests,
 * which does not otherwise index nodes by resource ID.
 */
@Implements(AccessibilityNodeInfo::class)
class IndexedTestNode : ShadowAccessibilityNodeInfo() {
    @RealObject private lateinit var node: AccessibilityNodeInfo

    @Suppress("unused")
    @Implementation
    fun findAccessibilityNodeInfosByViewId(viewId: String): List<AccessibilityNodeInfo> = buildList {
        if (node.viewIdResourceName == viewId) add(node)
        for (index in 0 until node.childCount) {
            node.getChild(index)?.let { addAll(it.findAccessibilityNodeInfosByViewId(viewId)) }
        }
    }
}
