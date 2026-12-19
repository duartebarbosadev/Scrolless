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
package com.scrolless.app.feature.home.components

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrolless.app.core.model.BlockOption
import com.scrolless.app.core.model.BlockableApp
import com.scrolless.app.core.model.IntervalUsage
import com.scrolless.app.core.model.SessionSegment
import com.scrolless.app.designsystem.component.AppUsageLegend
import com.scrolless.app.designsystem.component.AutoResizingText
import com.scrolless.app.designsystem.component.LegendItem
import com.scrolless.app.designsystem.component.ProgressBarSegment
import com.scrolless.app.designsystem.component.SegmentedCircularProgressIndicator
import com.scrolless.app.designsystem.theme.LocalIsLightTheme
import com.scrolless.app.designsystem.theme.ScrollessTheme
import com.scrolless.app.designsystem.theme.progressbar_red_use
import com.scrolless.app.designsystem.tooling.DevicePreviews
import com.scrolless.app.designsystem.util.formatTime
import com.scrolless.app.designsystem.util.hapticClickable
import com.scrolless.app.feature.home.R
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun ProgressCard(
    blockOption: BlockOption,
    progress: Int,
    currentUsage: Long,
    limitMillis: Long,
    intervalLengthMillis: Long,
    intervalUsage: IntervalUsage,
    modifier: Modifier = Modifier,
    reelCount: Int = 0,
    reelLimit: Int = 0,
    listSessionSegments: List<SessionSegment> = emptyList(),
    onClick: () -> Unit = {},
) {
    val clampedProgress = progress.coerceIn(0, 100)

    val isIntervalMode = blockOption == BlockOption.IntervalTimer
    val isIntervalRunning = isIntervalMode && limitMillis > 0L && intervalLengthMillis > 0L && intervalUsage.isStarted
    val intervalRemainingMillis = rememberIntervalRemainingTime(
        isRunning = isIntervalRunning,
        startMillis = intervalUsage.startMillis,
        lengthMillis = intervalLengthMillis,
    )

    val isReelLimitMode = blockOption == BlockOption.ReelLimit

    val primaryText = when {
        isReelLimitMode -> reelCount.toString()
        isIntervalMode -> intervalUsage.usageMillis.formatTime()
        else -> currentUsage.formatTime()
    }
    val limitChipText = when {
        isReelLimitMode && reelLimit > 0 -> stringResource(R.string.reel_limit_chip, reelLimit)

        limitMillis > 0L && (isIntervalMode || blockOption == BlockOption.DailyLimit) ->
            stringResource(R.string.limit_chip, limitMillis.formatTime())

        else -> null
    }

    val resetText = if (isIntervalRunning) {
        stringResource(R.string.interval_timer_next_reset_in, intervalRemainingMillis.formatTime())
    } else {
        null
    }

    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val lightTheme = LocalIsLightTheme.current
    // Per-app usage data for the segmented progress indicator
    val progressBarSegments =
        remember(listSessionSegments, currentUsage, context, configuration, lightTheme) {
            buildProgressBarSegments(
                sessionSegments = listSessionSegments,
                currentUsage = currentUsage,
                context = context,
                lightTheme = lightTheme,
            )
        }
    val legendItems = remember(progressBarSegments) { buildLegendItems(progressBarSegments) }
    val ringColor = MaterialTheme.colorScheme.primary
    val ringSegments = if (isReelLimitMode && reelLimit > 0) reelRingSegments(reelCount, ringColor) else progressBarSegments

    val segmentProgressFraction = when {
        isReelLimitMode && reelLimit > 0 -> clampedProgress / 100f
        blockOption == BlockOption.DailyLimit && limitMillis > 0L -> clampedProgress / 100f
        blockOption == BlockOption.IntervalTimer && limitMillis > 0L -> clampedProgress / 100f
        progressBarSegments.isNotEmpty() -> 1f
        else -> 0f
    }

    val isLimitReached = when (blockOption) {
        BlockOption.DailyLimit -> limitMillis in 1..currentUsage
        BlockOption.IntervalTimer -> limitMillis in 1..intervalUsage.usageMillis
        BlockOption.ReelLimit -> reelLimit in 1..reelCount
        else -> false
    }

    // Card Exceeded Bounce animation
    val cardScale = remember { Animatable(1f) }
    LaunchedEffect(isLimitReached) {
        if (isLimitReached) {
            // Quick overshoot bounce
            cardScale.animateTo(
                targetValue = 1.08f,
                animationSpec = spring(
                    stiffness = Spring.StiffnessMedium,
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                ),
            )
            cardScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    stiffness = Spring.StiffnessLow,
                    dampingRatio = Spring.DampingRatioNoBouncy,
                ),
            )
        } else if (cardScale.value != 1f) {
            cardScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    stiffness = Spring.StiffnessLow,
                ),
            )
        }
    }

    val limitChipBackground by animateColorAsState(
        targetValue = if (isLimitReached) {
            progressbar_red_use.copy(alpha = 0.16f)
        } else {
            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.08f)
        },
        animationSpec = tween(durationMillis = 600),
        label = "limitChipBackground",
    )
    val limitChipBorderColor by animateColorAsState(
        targetValue = if (isLimitReached) {
            progressbar_red_use.copy(alpha = 0.7f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(durationMillis = 600),
        label = "limitChipBorderColor",
    )
    val limitChipTextColor by animateColorAsState(
        targetValue = if (isLimitReached) {
            progressbar_red_use
        } else {
            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
        },
        animationSpec = tween(durationMillis = 600),
        label = "limitChipTextColor",
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Card(
            modifier = Modifier
                .graphicsLayer(
                    scaleX = cardScale.value,
                    scaleY = cardScale.value,
                )
                .size(220.dp)
                .padding(16.dp)
                .hapticClickable(onClick = onClick),
            shape = RoundedCornerShape(96.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {

                SegmentedCircularProgressIndicator(
                    modifier = Modifier.size(180.dp),
                    segments = ringSegments,
                    progressFraction = segmentProgressFraction,
                    strokeWidth = 8.dp,
                    // Shows how much of the limit is left
                    trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.12f),
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(16.dp),
                ) {
                    AutoResizingText(
                        text = primaryText,
                        modifier = Modifier
                            .padding(top = 16.dp)
                            .fillMaxWidth(),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        minFontSize = 16.sp,
                    )
                    if (limitChipText != null) {
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.medium)
                                .background(limitChipBackground)
                                .border(1.dp, limitChipBorderColor, MaterialTheme.shapes.medium)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            AutoResizingText(
                                text = limitChipText,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = limitChipTextColor,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                minFontSize = 9.sp,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))

                    if (resetText != null) {
                        Spacer(Modifier.height(6.dp))
                        AutoResizingText(
                            text = resetText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            minFontSize = 10.sp,
                        )
                    }
                }
            }
        }

        // Legend showing per-app usage
        AppUsageLegend(
            items = legendItems,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 16.dp),
        )
    }
}

/**
 * Counts down to the end of the running interval, rolling over on its own when one ends.
 *
 * Keyed on the window schedule only, so recording usage does not restart the countdown.
 */
@Composable
private fun rememberIntervalRemainingTime(isRunning: Boolean, startMillis: Long, lengthMillis: Long): Long {
    val isInspectionMode = LocalInspectionMode.current
    val schedule = remember(startMillis) { IntervalUsage(startMillis = startMillis, usageMillis = 0L) }

    var remaining by remember(isRunning, startMillis, lengthMillis) {
        mutableLongStateOf(schedule.remainingMillisAt(System.currentTimeMillis(), lengthMillis))
    }

    LaunchedEffect(isRunning, schedule, lengthMillis, isInspectionMode) {
        if (!isRunning || isInspectionMode) return@LaunchedEffect

        while (isActive) {
            remaining = schedule.remainingMillisAt(System.currentTimeMillis(), lengthMillis)
            delay(1_000L.milliseconds)
        }
    }

    return remaining
}

internal fun buildProgressBarSegments(
    sessionSegments: List<SessionSegment>,
    currentUsage: Long,
    context: Context,
    lightTheme: Boolean = false,
): List<ProgressBarSegment> {
    val totalSegmentMillis = sessionSegments.sumOf { it.durationMillis.coerceAtLeast(0L) }
    val cappedTotalUsage = currentUsage.coerceAtLeast(0L)
    val scale = if (totalSegmentMillis > 0L && cappedTotalUsage in 1..<totalSegmentMillis) {
        cappedTotalUsage.toDouble() / totalSegmentMillis.toDouble()
    } else {
        1.0
    }

    return sessionSegments.mapNotNull { segment ->
        val rawUsageMillis = segment.durationMillis
        if (rawUsageMillis < 1_000L) {
            return@mapNotNull null
        }
        val usageMillis = (rawUsageMillis * scale).toLong().coerceAtLeast(1L)

        ProgressBarSegment(
            segmentName = segment.app.displayName(context),
            usageMillis = usageMillis,
            color = segment.app.analyticsColor(lightTheme),
        )
    }
}

internal fun reelRingSegments(reelCount: Int, color: Color): List<ProgressBarSegment> =
    if (reelCount > 0) listOf(ProgressBarSegment(segmentName = "", usageMillis = reelCount.toLong(), color = color)) else emptyList()

internal fun buildLegendItems(progressBarSegments: List<ProgressBarSegment>): List<LegendItem> =
    progressBarSegments.groupBy { it.segmentName }.mapNotNull { (segmentName, segments) ->
        val totalMillis = segments.sumOf { it.usageMillis.coerceAtLeast(0L) }
        if (totalMillis < 1_000L) {
            return@mapNotNull null
        }
        totalMillis to LegendItem(
            legendName = segmentName,
            formattedTime = totalMillis.formatTime(),
            color = segments.first().color,
        )
    }.sortedByDescending { it.first }
        .map { it.second }

@DevicePreviews
@Composable
fun ProgressCardPreview() {
    ScrollessTheme(darkTheme = true) {
        Surface {
            ProgressCard(
                blockOption = BlockOption.NothingSelected,
                progress = 0,
                currentUsage = 3600000L,
                limitMillis = 0L,
                intervalLengthMillis = 0L,
                intervalUsage = IntervalUsage.NOT_STARTED,
                listSessionSegments = listOf(
                    SessionSegment(BlockableApp.TIKTOK, 1800000L, java.time.LocalDateTime.now()),
                    SessionSegment(BlockableApp.REELS, 1200000L, java.time.LocalDateTime.now()),
                    SessionSegment(BlockableApp.FACEBOOK, 600000L, java.time.LocalDateTime.now()),
                ),
            )
        }
    }
}
