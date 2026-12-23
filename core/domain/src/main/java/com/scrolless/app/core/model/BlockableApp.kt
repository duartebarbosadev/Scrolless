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
package com.scrolless.app.core.model

import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
import androidx.compose.runtime.Immutable
import kotlin.math.abs

/**
 * DetectionMethod holds the information to find out if blocked content is visible.
 * Most of the apps work by just checking if the view id is present,
 * but facebook (thanks) needs to be different and only works via content descriptions which is a nice hammer.
 */
sealed class DetectionMethod {
    /**
     * Matches a known view ID, using Android's direct lookup when available.
     */
    data class ViewId(val viewId: String) : DetectionMethod()

    /**
     * Matches known accessibility labels when a stable view ID is not available.
     */
    data class ContentDescriptions(val contentDescriptions: Set<String>) : DetectionMethod()

    /**
     * Matches the start of a label when the rest can change, such as an unread count.
     * Can also require selection to avoid matching an inactive tab.
     */
    data class ContentDescriptionPrefix(val prefixes: Set<String>, val requireSelected: Boolean = false) : DetectionMethod()

    /**
     * Recognizes a video layout by view types, size, and related views inside it.
     * Requiring the pieces to be nested avoids combining unrelated parts of the screen.
     *
     * @property classNames View types that match; empty accepts any type.
     * @property viewIds View IDs (without the package prefix) that match; empty accepts any ID. Only the innermost
     * part can name IDs: the scanner finds that view by ID and reads its parents instead of the whole screen.
     * @property requireAtTopOf View ID (without the package prefix) of a container this view must start at the top
     * of, so no header sits above it. This separates full-screen viewers from lists below a header. Only checked
     * when the rule's innermost part names view IDs, because the scanner looks the container up on that path.
     * @property requireNotClickable Rejects clickable views, such as the post around a feed video.
     * @property requireDirectChild Requires the view matched above this one to be its nearest parent among the views
     * the rule names by type or ID. Wrappers the rule doesn't name are still skipped.
     * @property requireFillsParent Requires the view to be the same size as the view matched above it, such as a
     * player filling its container rather than sitting in a post with a header and buttons.
     * @property notInsideClassNames View types this view must not be inside, such as a scrolling list for a viewer
     * that shows one item at a time.
     * @property notInsideViewIds View IDs (without the package prefix) this view must not be inside, such as another
     * player that uses the same video view. Only checked when the rule's innermost part names view IDs, like
     * [requireAtTopOf].
     */
    data class NodeStructure(
        val classNames: Set<String> = emptySet(),
        val viewIds: Set<String> = emptySet(),
        val minScreenWidthFraction: Float = 0f,
        val minScreenHeightFraction: Float = 0f,
        val requireScrollable: Boolean = false,
        val requireLongClickable: Boolean = false,
        val requireAtTopOf: String? = null,
        val requireNotClickable: Boolean = false,
        val requireDirectChild: Boolean = false,
        val requireFillsParent: Boolean = false,
        val notInsideClassNames: Set<String> = emptySet(),
        val notInsideViewIds: Set<String> = emptySet(),
        val descendant: NodeStructure? = null,
    ) : DetectionMethod() {
        init {
            require(classNames.isNotEmpty() || viewIds.isNotEmpty()) { "NodeStructure needs a class name or view ID" }
            require(viewIds.isEmpty() || descendant == null) { "Only the innermost NodeStructure can name view IDs" }
            require(minScreenWidthFraction in 0f..1f)
            require(minScreenHeightFraction in 0f..1f)
        }
    }

    /**
     * Matches a visible view by ID during a tree walk, for Jetpack Compose screens where Android's
     * indexed view-ID lookup finds nothing. IDs can be package-qualified resource IDs or bare
     * Compose test tags. Size limits skip small views that reuse the same ID.
     */
    data class ViewNode(
        val viewIds: Set<String>,
        val minScreenWidthFraction: Float = 0f,
        val minScreenHeightFraction: Float = 0f,
        val requireSelected: Boolean = false,
    ) : DetectionMethod() {
        init {
            require(viewIds.isNotEmpty()) { "ViewNode needs a view ID" }
            require(minScreenWidthFraction in 0f..1f)
            require(minScreenHeightFraction in 0f..1f)
        }
    }

    /**
     * Accepts any one of several known detection rules.
     * This supports apps that expose different screens for the same kind of video.
     */
    data class AnyOf(val detectionMethods: List<DetectionMethod>) : DetectionMethod()

    /**
     * Matches a blocked screen by checking if [activityName] is contained within the window title
     * or activity class name (used for features that run in a dedicated viewer, such as Facebook Stories).
     */
    data class ActivityName(val activityName: String) : DetectionMethod()
}

/**
 * A plain copy of the screen details used by detection.
 */
@Immutable
data class DetectionNode(
    val nodeId: Int,
    val parentNodeId: Int? = null,
    val viewId: String? = null,
    val contentDescription: String? = null,
    val className: String? = null,
    val screenWidthFraction: Float = 0f,
    val screenHeightFraction: Float = 0f,
    val isVisible: Boolean = true,
    val isSelected: Boolean = false,
    val isScrollable: Boolean = false,
    val isLongClickable: Boolean = false,
    val isClickable: Boolean = false,
    val isAtContainerTop: Boolean = false,
)

/**
 * Describes how to block detected content: navigate away or cover its video region.
 * Detection chooses the action; the service carries it out when the user's limit is reached.
 */
sealed interface ContentBlockAction {
    /**
     * Uses an Android navigation action, such as Back or Home, to leave the video.
     * Used to leave the current screen the user is on
     *  (example if the user is on Reels it will press back so that he moves into the main Instagram feed)
     */
    data class PerformGlobalAction(val action: Int) : ContentBlockAction

    /**
     * Hides only the detected video rectangle so the rest of the app remains usable.
     */
    data object CoverVideoRegion : ContentBlockAction
}

/**
 * Rules to identify when an app is showing a video received in a direct message (DM),
 * so blocking can be suppressed if the user allows DM videos.
 *
 * @property requiredViewIds All of these view IDs must be visible.
 * @property anyOfViewIds At least one of these view IDs must be visible (if non-empty).
 * @property forbiddenViewIds None of these view IDs may be visible.
 * @property replyLabelsBelowPlayer App-provided labels for a visible, enabled, non-editable reply button
 * directly below the detected player. Requires a content cover; combines with the ID rules above.
 * @property typingFieldViewIds Text fields that hide other DM views while their keyboard opens or closes. While one
 * of them has input focus, missing DM views don't rule a DM out.
 */
@Immutable
data class DmExemptionRule(
    val requiredViewIds: Set<String> = emptySet(),
    val anyOfViewIds: Set<String> = emptySet(),
    val forbiddenViewIds: Set<String> = emptySet(),
    val replyLabelsBelowPlayer: ReplyLabels? = null,
    val typingFieldViewIds: Set<String> = emptySet(),
)

/**
 * Tells a wide video the user opened themselves, such as a trailer from search, from a Reel, for apps that play both in
 * the same viewer. All of these must hold, so a wide video in the Reels tab or reached by swiping still counts as a Reel:
 * - the player's list starts at the top of a container, while the Reels tab keeps its tab bar above the list. This is only
 *   checked while the screen is straight, not while it turns in or out of full screen;
 * - the list can't scroll back, so this is the video the user opened and not one they swiped to;
 * - a full-screen button sits below the middle of the player, which the app only shows for wide videos.
 *
 * @property listClassName View type of the list that holds the player.
 * @property atTopOf View ID (without the package prefix) of the container the list must start at the top of.
 * @property fullscreenButtonClassName View type of the full-screen button. It has no ID and its label is translated.
 */
@Immutable
data class OpenedWideVideoRule(val listClassName: String, val atTopOf: String, val fullscreenButtonClassName: String)

/**
 * Lists supported apps, their package variants, and their default detection and blocking action.
 * A screen-specific cover detector can override the default action for a detected video region.
 */
@Immutable
enum class BlockableApp(
    private val packageIds: List<String>,
    private val detectionMethod: DetectionMethod,
    private val blockAction: ContentBlockAction,
    private val dmExemptionRule: DmExemptionRule? = null,
    private val storiesDetectionMethod: DetectionMethod? = null,
    private val openedWideVideoRule: OpenedWideVideoRule? = null,
) {
    REELS(
        packageIds = listOf("com.instagram.android"),
        detectionMethod = DetectionMethod.ViewId("clips_viewer_view_pager"),
        storiesDetectionMethod = DetectionMethod.ViewId("reel_viewer_root"),
        blockAction = ContentBlockAction.PerformGlobalAction(GLOBAL_ACTION_BACK),
        // Instagram DM Reels display sender info and a reply bar, while algorithmic suggestion
        // carousels introduce a "suggested_title" which must forbid the exemption.
        dmExemptionRule = DmExemptionRule(
            requiredViewIds = setOf(
                "sender_username_or_fullname",
                "sender_timestamp",
                "reply_bar_edittext",
            ),
            forbiddenViewIds = setOf("suggested_title"),
            // Opening or closing the comment box's keyboard hides the DM views for a moment.
            typingFieldViewIds = setOf("layout_comment_thread_edittext_multiline"),
        ),
    ),
    INSTAGRAM_LITE(
        packageIds = listOf("com.instagram.lite"),
        // Lite plays Reels, home feed videos, Explore tiles and Stories through the same "video_view", so the ID
        // alone would also block the home feed. The Reels viewer (from the Reels tab, the feed, or Explore) is the
        // only scrolling list that starts at the top of the app's content; every other list sits below a header.
        // Stories have no list around their player, so they are not detected by this rule.
        detectionMethod = DetectionMethod.NodeStructure(
            classNames = setOf("androidx.recyclerview.widget.RecyclerView"),
            requireScrollable = true,
            // Lite's own container rather than "android:id/content": on Android 15+ Lite draws edge-to-edge and
            // pads for the status bar inside its layout, so the window's content view starts behind the status bar.
            requireAtTopOf = "main_layout",
            descendant = DetectionMethod.NodeStructure(viewIds = setOf("video_view")),
        ),
        blockAction = ContentBlockAction.PerformGlobalAction(GLOBAL_ACTION_BACK),
    ),
    SHORTS(
        packageIds = listOf(
            "com.google.android.youtube",
            "com.google.android.apps.youtube.kids",
            "app.revanced.android.youtube",
            "app.morphe.android.youtube",
        ),
        detectionMethod = DetectionMethod.ViewId("reel_player_page_container"),
        blockAction = ContentBlockAction.PerformGlobalAction(GLOBAL_ACTION_BACK),
    ),
    TIKTOK(
        packageIds = listOf(
            "com.zhiliaoapp.musically",
            "com.ss.android.ugc.trill",
            "com.ss.android.ugc.aweme",
        ),
        detectionMethod = DetectionMethod.ViewId("player_view"),
        // TikTok Stories play through the same player_view as regular feed videos, so no need to add extra detection
        blockAction = ContentBlockAction.CoverVideoRegion,
        // Translated recipient labels survive resource-ID renaming across TikTok builds.
        dmExemptionRule = DmExemptionRule(
            replyLabelsBelowPlayer = TikTokDmReplyLabels,
        ),
    ),
    // TikTok Lite Stories share the same video player view as the feed, so they are already covered by this detection.
    TIKTOK_LITE(
        packageIds = listOf("com.zhiliaoapp.musically.go"),
        detectionMethod = DetectionMethod.ViewId("simplayer_api_player_view"),
        blockAction = ContentBlockAction.CoverVideoRegion,
    ),
    FACEBOOK(
        packageIds = listOf("com.facebook.katana"),
        // Facebook exposes different accessibility trees depending on how a Reel is opened and changes
        // its user-facing labels with the app language.
        // 1. Legacy Reel viewers expose internal composer attachment labels.
        // 2. "Reels" text content seems to remain stable in many locales. A selected navigation
        //    label beginning with "Reels," is a useful fast path, but is not required for other languages.
        // 3. The fallback requires one real viewer subtree: a large scrolling viewer that
        //    contains a large, long-clickable item, which itself contains the large video surface.
        detectionMethod = DetectionMethod.AnyOf(
            listOf(
                DetectionMethod.ContentDescriptions(
                    setOf(
                        "FbShortsComposerAttachmentComponentSpec_STICKER",
                        "FbShortsComposerAttachmentComponentSpec_GIF",
                    ),
                ),
                DetectionMethod.ContentDescriptionPrefix(
                    prefixes = setOf("Reels,"),
                    requireSelected = true,
                ),
                DetectionMethod.NodeStructure(
                    classNames = setOf("androidx.recyclerview.widget.RecyclerView"),
                    minScreenWidthFraction = 0.9f,
                    minScreenHeightFraction = 0.75f,
                    requireScrollable = true,
                    descendant = DetectionMethod.NodeStructure(
                        classNames = setOf("android.widget.Button"),
                        minScreenWidthFraction = 0.9f,
                        minScreenHeightFraction = 0.75f,
                        requireLongClickable = true,
                        descendant = DetectionMethod.NodeStructure(
                            classNames = setOf("android.view.SurfaceView"),
                            minScreenWidthFraction = 0.9f,
                            minScreenHeightFraction = 0.75f,
                        ),
                    ),
                ),
            ),
        ),
        storiesDetectionMethod = DetectionMethod.ActivityName("StoryViewerActivity"),
        blockAction = ContentBlockAction.PerformGlobalAction(GLOBAL_ACTION_BACK),
    ),
    FACEBOOK_LITE(
        packageIds = listOf("com.facebook.lite"),
        // Facebook Lite plays Reels and home feed videos through the same "video_view", so the ID alone would also
        // block the feed. In the feed, the nearest view group above video_view is clickable (the post's video and
        // reactions bar); in a reel it is a container that can't be clicked. The size limits only skip small
        // carousels: position can't help because the Reels tab keeps the tab bar above the list, and on short or
        // wide screens a feed video can fill the whole feed list.
        // Tapping a landscape video opens a "More videos" list whose posts can't be clicked either, but a reel's player
        // fills its container while a post also holds a header and buttons. A reel's player also fills most of the
        // screen, which skips a profile video whose post briefly can't be clicked after a tap.
        detectionMethod = DetectionMethod.NodeStructure(
            classNames = setOf("androidx.recyclerview.widget.RecyclerView"),
            minScreenWidthFraction = 0.9f,
            minScreenHeightFraction = 0.6f,
            requireScrollable = true,
            descendant = DetectionMethod.NodeStructure(
                classNames = setOf("android.view.ViewGroup"),
                requireNotClickable = true,
                descendant = DetectionMethod.NodeStructure(
                    viewIds = setOf("video_view"),
                    minScreenHeightFraction = 0.6f,
                    requireDirectChild = true,
                    requireFillsParent = true,
                ),
            ),
        ),
        // The story viewer plays through the same "video_view", filling the app's content area from the top, and it isn't
        // inside a scrolling list: feed videos, Reels and the "More videos" list all scroll, and a video passing under the
        // top of a list can look like it starts at the top of the content. The full-screen player of a wide video has no
        // list either, but wraps the video in its own "videoview".
        storiesDetectionMethod = DetectionMethod.NodeStructure(
            viewIds = setOf("video_view"),
            minScreenHeightFraction = 0.6f,
            requireAtTopOf = "main_layout",
            notInsideClassNames = setOf("androidx.recyclerview.widget.RecyclerView"),
            notInsideViewIds = setOf("videoview"),
        ),
        // A wide video opened from search or a post plays in the Reels viewer, inside a player as tall as a reel's. The
        // picture's own size isn't exposed to accessibility, so the button under it is what shows that it's wide.
        openedWideVideoRule = OpenedWideVideoRule(
            listClassName = "androidx.recyclerview.widget.RecyclerView",
            atTopOf = "main_layout",
            fullscreenButtonClassName = "android.view.ViewGroup",
        ),
        blockAction = ContentBlockAction.PerformGlobalAction(GLOBAL_ACTION_BACK),
    ),
    SNAPCHAT(
        packageIds = listOf("com.snapchat.android"),
        detectionMethod = DetectionMethod.ViewId("spotlight_container"),
        storiesDetectionMethod = DetectionMethod.ViewId("opera_viewer"),
        blockAction = ContentBlockAction.PerformGlobalAction(GLOBAL_ACTION_BACK),
    ),
    X(
        packageIds = listOf("com.twitter.android"),
        // X 12.x is built with Jetpack Compose, so its view IDs have to be read by a tree walk.
        // The immersive viewer is the fullscreen swipe-up player opened from a timeline video or
        // the Videos tab; the height check keeps any smaller inline player from matching.
        // X 12.52 exposes Compose test tags without a package prefix (ImmersiveVideo / VideoTab);
        // package-qualified IDs from other X builds are kept as fallbacks, plus a selected old
        // video_tab for the Videos tab.
        detectionMethod = DetectionMethod.AnyOf(
            listOf(
                DetectionMethod.ViewNode(
                    viewIds = setOf(
                        "ImmersiveVideo",
                        "VideoTab",
                        "immersive_video_player",
                        "immersive_media_player_view",
                        "immersive_viewer_pager",
                    ),
                    minScreenHeightFraction = 0.6f,
                ),
                DetectionMethod.ViewNode(
                    viewIds = setOf("video_tab"),
                    requireSelected = true,
                ),
            ),
        ),
        blockAction = ContentBlockAction.PerformGlobalAction(GLOBAL_ACTION_BACK),
    ),
    ;

    fun getBlockAction(): ContentBlockAction = blockAction

    fun getDetectionMethod(includeStories: Boolean = false): DetectionMethod = if (includeStories && storiesDetectionMethod != null) {
        DetectionMethod.AnyOf(listOf(detectionMethod, storiesDetectionMethod))
    } else {
        detectionMethod
    }

    fun getDmExemptionRule(): DmExemptionRule? = dmExemptionRule

    fun getOpenedWideVideoRule(): OpenedWideVideoRule? = openedWideVideoRule

    fun getPackageIds(): List<String> = packageIds

    fun resolvePackage(packageName: String): String? = packageName.takeIf { it in packageIds }
}

/**
 * Pairs a supported app with the actual package that is open.
 * Keeping that package name lets view-ID lookups work with regional and modified app variants.
 */
@Immutable
data class ResolvedBlockableApp(val app: BlockableApp, val packageId: String) {
    val dmExemptionRule: DmExemptionRule? get() = app.getDmExemptionRule()

    val openedWideVideoRule: OpenedWideVideoRule? get() = app.getOpenedWideVideoRule()

    fun getDetectionMethod(includeStories: Boolean = false): DetectionMethod = app.getDetectionMethod(includeStories)

    fun getBlockAction(): ContentBlockAction = app.getBlockAction()

    fun getViewId(viewId: String): String = "$packageId:id/$viewId"

    fun getViewId(detectionMethod: DetectionMethod.ViewId): String = getViewId(detectionMethod.viewId)

    fun matchesDetectionNodes(nodes: Collection<DetectionNode>, detectionMethod: DetectionMethod = getDetectionMethod()): Boolean {
        return detectionMethod.matches(nodes, NodeTree(nodes))
    }

    /** Indexes the nodes once so nested-layout checks can find children and parents without rescanning the list. */
    private class NodeTree(nodes: Collection<DetectionNode>) {
        private val nodesById = nodes.associateBy(DetectionNode::nodeId)
        private val childrenByParentId = nodes.groupBy(DetectionNode::parentNodeId)

        fun children(nodeId: Int): List<DetectionNode> = childrenByParentId[nodeId].orEmpty()

        fun ancestors(node: DetectionNode): Sequence<DetectionNode> =
            generateSequence(nodesById[node.parentNodeId]) { nodesById[it.parentNodeId] }
    }

    /** Try rules that need only one node. Layout rules still need the full set of related nodes. */
    fun matchesFastDetectionNode(node: DetectionNode, detectionMethod: DetectionMethod = getDetectionMethod()): Boolean {
        return detectionMethod.matchesSimpleNode(node)
    }

    // Tell the screen scanner which view types matter, so it can skip unrelated layout details.
    fun getStructuralClassNames(detectionMethod: DetectionMethod = getDetectionMethod()): Set<String> {
        return buildSet { detectionMethod.collectStructuralClassNames(this) }
    }

    /**
     * Returns the full view IDs named by the innermost part of a layout rule, or null for other rules.
     * The scanner finds those views by ID and reads only their parents instead of walking the whole screen.
     */
    fun getAnchorViewIds(detectionMethod: DetectionMethod = getDetectionMethod()): Set<String>? =
        (detectionMethod as? DetectionMethod.NodeStructure)
            ?.let { generateSequence(it) { part -> part.descendant }.last().viewIds }
            ?.takeIf { it.isNotEmpty() }
            ?.mapTo(mutableSetOf(), ::getViewId)

    /** Returns the full view IDs a layout rule's views must not be inside, so the scanner can keep those parents. */
    fun getExcludedParentViewIds(detectionMethod: DetectionMethod = getDetectionMethod()): Set<String> =
        (detectionMethod as? DetectionMethod.NodeStructure)
            ?.let { generateSequence(it) { part -> part.descendant }.flatMap { part -> part.notInsideViewIds } }
            .orEmpty()
            .mapTo(mutableSetOf(), ::getViewId)

    /** Returns the full view ID of the container a layout rule must start at the top of, or null if it has none. */
    fun getTopContainerViewId(detectionMethod: DetectionMethod = getDetectionMethod()): String? =
        (detectionMethod as? DetectionMethod.NodeStructure)
            ?.let { generateSequence(it) { part -> part.descendant }.firstNotNullOfOrNull { part -> part.requireAtTopOf } }
            ?.let(::getViewId)

    private fun DetectionMethod.matchesSimpleNode(node: DetectionNode): Boolean {
        if (!node.isVisible) return false
        return when (this) {
            is DetectionMethod.ViewId -> node.viewId == getViewId(this)

            is DetectionMethod.ContentDescriptions -> {
                val description = node.contentDescription ?: return false
                contentDescriptions.any { expected -> description.equals(expected, ignoreCase = true) }
            }

            is DetectionMethod.ContentDescriptionPrefix -> {
                val description = node.contentDescription ?: return false
                val prefixMatches = prefixes.any { prefix -> description.startsWith(prefix, ignoreCase = true) }
                prefixMatches && (!requireSelected || node.isSelected)
            }

            is DetectionMethod.ViewNode -> {
                val viewId = node.viewId ?: return false
                viewIds.any { viewId == getViewId(it) || viewId == it } &&
                    node.screenWidthFraction >= minScreenWidthFraction &&
                    node.screenHeightFraction >= minScreenHeightFraction &&
                    (!requireSelected || node.isSelected)
            }

            is DetectionMethod.NodeStructure -> false

            // Activity names are resolved at the window/component level, not within individual view nodes.
            is DetectionMethod.ActivityName -> false

            is DetectionMethod.AnyOf -> detectionMethods.any { method -> method.matchesSimpleNode(node) }
        }
    }

    private fun DetectionMethod.collectStructuralClassNames(destination: MutableSet<String>) {
        when (this) {
            is DetectionMethod.NodeStructure -> {
                destination += classNames
                destination += notInsideClassNames
                descendant?.collectStructuralClassNames(destination)
            }

            is DetectionMethod.AnyOf -> detectionMethods.forEach { method -> method.collectStructuralClassNames(destination) }

            is DetectionMethod.ViewId,
            is DetectionMethod.ViewNode,
            is DetectionMethod.ContentDescriptions,
            is DetectionMethod.ContentDescriptionPrefix,
            is DetectionMethod.ActivityName,
            -> Unit
        }
    }

    private fun DetectionMethod.matches(nodes: Collection<DetectionNode>, tree: NodeTree): Boolean {
        return when (this) {
            is DetectionMethod.ViewId,
            is DetectionMethod.ContentDescriptions,
            is DetectionMethod.ContentDescriptionPrefix,
            -> nodes.any { node -> matchesSimpleNode(node) }

            is DetectionMethod.ViewNode -> nodes.any { node ->
                node.isVisible &&
                    viewIds.any { node.viewId == getViewId(it) || node.viewId == it } &&
                    node.screenWidthFraction >= minScreenWidthFraction &&
                    node.screenHeightFraction >= minScreenHeightFraction &&
                    (!requireSelected || node.isSelected)
            }

            is DetectionMethod.NodeStructure -> nodes.any { node ->
                matchesStructure(node, matchedParent = null, tree)
            }

            // Activity names are resolved at the window/component level, not within the node hierarchy.
            is DetectionMethod.ActivityName -> false

            is DetectionMethod.AnyOf -> detectionMethods.any { method -> method.matches(nodes, tree) }
        }
    }

    /** [matchedParent] is the node the part above this one matched, or null for the rule's outermost part. */
    private fun DetectionMethod.NodeStructure.matchesStructure(
        node: DetectionNode,
        matchedParent: DetectionNode?,
        tree: NodeTree,
    ): Boolean {
        val matchesThisNode = node.isVisible &&
            (classNames.isEmpty() || node.className in classNames) &&
            (viewIds.isEmpty() || viewIds.any { node.viewId == getViewId(it) }) &&
            node.screenWidthFraction >= minScreenWidthFraction &&
            node.screenHeightFraction >= minScreenHeightFraction &&
            (!requireScrollable || node.isScrollable) &&
            (!requireLongClickable || node.isLongClickable) &&
            (!requireNotClickable || !node.isClickable) &&
            (requireAtTopOf == null || node.isAtContainerTop) &&
            (!requireFillsParent || matchedParent?.let { node.hasSameSizeAs(it) } == true) &&
            (notInsideClassNames.isEmpty() || tree.ancestors(node).none { it.className in notInsideClassNames }) &&
            (notInsideViewIds.isEmpty() || tree.ancestors(node).none { parent -> notInsideViewIds.any { parent.viewId == getViewId(it) } })

        if (!matchesThisNode) return false
        // Related pieces must be inside this matching node, not somewhere else on the screen.
        val requiredDescendant = descendant ?: return true
        return requiredDescendant.hasMatchingDescendant(node, node.nodeId, tree)
    }

    private fun DetectionMethod.NodeStructure.hasMatchingDescendant(
        matchedParent: DetectionNode,
        parentNodeId: Int,
        tree: NodeTree,
    ): Boolean {
        // Allow extra wrapper views between the required parts of the video layout, unless this part must be a direct child.
        return tree.children(parentNodeId).any { child ->
            matchesStructure(child, matchedParent, tree) ||
                (!requireDirectChild && hasMatchingDescendant(matchedParent, child.nodeId, tree))
        }
    }

    private fun DetectionNode.hasSameSizeAs(other: DetectionNode): Boolean =
        abs(screenWidthFraction - other.screenWidthFraction) <= SAME_SIZE_TOLERANCE &&
            abs(screenHeightFraction - other.screenHeightFraction) <= SAME_SIZE_TOLERANCE

    private companion object {
        // About 15 pixels on a phone, so a player a few pixels off its container still counts as filling it.
        const val SAME_SIZE_TOLERANCE = 0.005f
    }
}
