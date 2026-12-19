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

import com.scrolless.app.R
import com.scrolless.app.core.model.BlockableApp
import com.scrolless.app.core.model.DetectionMethod

/**
 * Covers the configured player in either TikTok variant while keeping navigation accessible.
 * Reads the player's ID from the app rule so detection and cover placement use the same target.
 */
internal class TikTokScreenDetector(override val app: BlockableApp) : ContentCoverDetector {
    private val playerViewId = (app.getDetectionMethod() as DetectionMethod.ViewId).viewId
    private val liveLabelViewIds = if (app == BlockableApp.TIKTOK) setOf("tv_live_nickname", "tv_live_tips") else emptySet()
    override val viewIds = buildSet {
        add(playerViewId)
        if (liveLabelViewIds.isNotEmpty()) {
            addAll(liveLabelViewIds)
            add(FEED_PAGER_VIEW_ID)
        }
    }
    override val titleRes = R.string.tiktok_blocked_title
    override val descriptionRes = R.string.tiktok_blocked_description

    /**
     * Returns the TikTok player bounds that should be covered.
     * When a cover is already active over the player, Android reports the player as not visible
     * to the user because our opaque cover occludes it. In that case, keep it covered as long
     * as the player view remains at the covered bounds.
     */
    override fun coverBounds(nodes: List<ContentCoverNode>, activeCoverBounds: ContentBounds?): ContentBounds? {
        val shown = nodes.filter { it.bounds.isVisible && (it.isVisible || it.bounds == activeCoverBounds) }
        return shown.firstOrNull { it.viewId == playerViewId }?.bounds ?: liveBounds(nodes, shown, activeCoverBounds)
    }

    /** A LIVE in the feed has no ordinary player, so its labels mark the feed pager to cover. */
    private fun liveBounds(
        nodes: List<ContentCoverNode>,
        shown: List<ContentCoverNode>,
        activeCoverBounds: ContentBounds?,
    ): ContentBounds? {
        val feed = shown.filter { it.viewId == FEED_PAGER_VIEW_ID }.minByOrNull { it.bounds.height }?.bounds ?: return null
        val hasLabel = nodes.any {
            it.viewId in liveLabelViewIds && it.bounds.isVisible && it.bounds in feed && (it.isVisible || feed == activeCoverBounds)
        }
        return feed.takeIf { hasLabel }
    }

    private companion object {
        const val FEED_PAGER_VIEW_ID = "viewpager"
    }
}
