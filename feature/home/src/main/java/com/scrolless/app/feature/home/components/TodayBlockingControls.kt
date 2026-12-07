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

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import com.scrolless.app.core.model.BlockOption
import com.scrolless.app.core.model.BlockingSettings
import com.scrolless.app.designsystem.component.AutoResizingText
import com.scrolless.app.designsystem.theme.ScrollessTheme
import com.scrolless.app.designsystem.tooling.DevicePreviews
import com.scrolless.app.designsystem.util.rememberHapticHelper
import com.scrolless.app.designsystem.util.toCountdownLabel
import com.scrolless.app.designsystem.util.toIntervalLabel
import com.scrolless.app.feature.home.HomeUiState
import com.scrolless.app.feature.home.R
import kotlin.math.min
import kotlin.math.roundToInt
import timber.log.Timber

// A selected feature button's corner radius. The Daily Limit tab, flares included, stays on the flat part
// of its button's bottom edge, off the curved corners
private val FEATURE_BUTTON_SELECTED_CORNER = 24.dp
private val CONFIG_TAB_HEIGHT = 40.dp
private val CONFIG_TAB_FLARE_RADIUS = 8.dp
private val CONFIG_TAB_CORNER_RADIUS = 16.dp
private val CONFIG_TAB_OVERLAP = 2.dp
private val INTERVAL_POINTER_WIDTH = 28.dp
private val INTERVAL_POINTER_HEIGHT = 14.dp

// How much later each item in the Interval card starts settling in, as a share of the card's entrance
private const val ENTRANCE_STAGGER = 0.15f
private val ENTRANCE_LIFT = 12.dp

// How far the Interval card's surface leans towards the selected button's colour, from 0 (neutral) to 1
private const val INTERVAL_CARD_TINT = 0.35f

@Composable
fun TodayBlockingControls(
    uiState: HomeUiState,
    isBlockingActive: Boolean,
    isPauseActive: Boolean,
    pauseRemainingMillis: Long,
    onBlockOptionSelected: (BlockOption) -> Unit,
    onConfigureDailyLimit: () -> Unit,
    onIntervalTimerClick: () -> Unit,
    onIntervalTimerEdit: () -> Unit,
    onBlockedHoursClick: () -> Unit,
    onPauseToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onConfigureReelLimit: () -> Unit = {},
) {
    val hapticFeedback = rememberHapticHelper()

    // Each feature button grows while pressed, squeezing its neighbours
    val blockAllInteractionSource = remember { MutableInteractionSource() }
    val dailyLimitInteractionSource = remember { MutableInteractionSource() }
    val intervalInteractionSource = remember { MutableInteractionSource() }
    val reelLimitInteractionSource = remember { MutableInteractionSource() }

    // Where the Daily Limit and Interval buttons currently sit, so what hangs below them can follow the
    // button group's press-to-expand animation. Only read during layout, so updates don't recompose.
    var dailyLimitBounds by remember { mutableStateOf(Rect.Zero) }
    var intervalBounds by remember { mutableStateOf(Rect.Zero) }
    var reelLimitBounds by remember { mutableStateOf(Rect.Zero) }

    val motionScheme = MaterialTheme.motionScheme
    val expandIn = expandVertically(expandFrom = Alignment.Top, animationSpec = motionScheme.defaultSpatialSpec()) +
        fadeIn(animationSpec = motionScheme.defaultEffectsSpec())
    val shrinkOut = shrinkVertically(shrinkTowards = Alignment.Top, animationSpec = motionScheme.defaultSpatialSpec()) +
        fadeOut(animationSpec = motionScheme.defaultEffectsSpec())

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = motionScheme.defaultSpatialSpec()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FeatureButtonsRow(
            selectedOption = uiState.blockOption,
            onBlockAllClick = {
                val isSelected = uiState.blockOption == BlockOption.BlockAll
                hapticFeedback.playToggle(!isSelected)
                val newOption = if (isSelected) {
                    BlockOption.NothingSelected
                } else {
                    BlockOption.BlockAll
                }
                Timber.i("BlockAll clicked -> newOption=%s (prev=%s)", newOption, uiState.blockOption)
                onBlockOptionSelected(newOption)
            },
            onDailyLimitClick = {
                val isSelected = uiState.blockOption == BlockOption.DailyLimit
                hapticFeedback.playToggle(!isSelected)
                if (uiState.settings.dailyLimitMillis == 0L && !isSelected) {
                    Timber.d("DailyLimit clicked -> open TimeLimitDialog (no limit set)")
                    onConfigureDailyLimit()
                } else {
                    val newOption = if (isSelected) {
                        BlockOption.NothingSelected
                    } else {
                        BlockOption.DailyLimit
                    }
                    Timber.i("DailyLimit clicked -> newOption=%s (prev=%s)", newOption, uiState.blockOption)
                    onBlockOptionSelected(newOption)
                }
            },
            onIntervalTimerClick = {
                val isSelected = uiState.blockOption == BlockOption.IntervalTimer
                hapticFeedback.playToggle(!isSelected)
                Timber.i("IntervalTimer clicked from feature row")
                onIntervalTimerClick()
            },
            onReelLimitClick = {
                val isSelected = uiState.blockOption == BlockOption.ReelLimit
                hapticFeedback.playToggle(!isSelected)
                if (uiState.settings.reelLimit == 0 && !isSelected) {
                    Timber.d("ReelLimit clicked -> open ReelLimitDialog (no limit set)")
                    onConfigureReelLimit()
                } else {
                    val newOption = if (isSelected) {
                        BlockOption.NothingSelected
                    } else {
                        BlockOption.ReelLimit
                    }
                    Timber.i("ReelLimit clicked -> newOption=%s (prev=%s)", newOption, uiState.blockOption)
                    onBlockOptionSelected(newOption)
                }
            },
            blockAllInteractionSource = blockAllInteractionSource,
            dailyLimitInteractionSource = dailyLimitInteractionSource,
            intervalInteractionSource = intervalInteractionSource,
            reelLimitInteractionSource = reelLimitInteractionSource,
            onDailyLimitPlaced = { dailyLimitBounds = it },
            onIntervalPlaced = { intervalBounds = it },
            onReelLimitPlaced = { reelLimitBounds = it },
        )

        AnimatedVisibility(
            visible = uiState.blockOption == BlockOption.DailyLimit,
            enter = expandIn,
            // Gone at once, space included, since the button loses its colour at once. Shrinking
            // instead would hold the Interval pointer and card below it and slide them up into place.
            exit = fadeOut(animationSpec = snap()),
        ) {
            // Scales with the button, spanning only the flat part of its bottom edge
            HangingBelowButton(
                buttonBounds = { dailyLimitBounds },
                widthFor = { buttonWidth ->
                    (buttonWidth - FEATURE_BUTTON_SELECTED_CORNER.toPx() * 2).roundToInt()
                        .coerceAtLeast((CONFIG_TAB_FLARE_RADIUS * 4).roundToPx())
                },
            ) { hangingModifier ->
                ConfigButton(
                    onClick = {
                        Timber.d("Open DailyLimit config button clicked")
                        onConfigureDailyLimit()
                    },
                    modifier = hangingModifier,
                )
            }
        }

        AnimatedVisibility(
            visible = uiState.blockOption == BlockOption.ReelLimit,
            enter = expandIn,
            exit = fadeOut(animationSpec = snap()),
        ) {
            HangingBelowButton(
                buttonBounds = { reelLimitBounds },
                widthFor = { buttonWidth ->
                    (buttonWidth - FEATURE_BUTTON_SELECTED_CORNER.toPx() * 2).roundToInt()
                        .coerceAtLeast((CONFIG_TAB_FLARE_RADIUS * 4).roundToPx())
                },
            ) { hangingModifier ->
                ConfigButton(
                    onClick = {
                        Timber.d("Open ReelLimit config button clicked")
                        onConfigureReelLimit()
                    },
                    contentDescription = stringResource(id = R.string.reel_limit_configure_content_description),
                    modifier = hangingModifier,
                )
            }
        }

        // Makes room for the pointer and card; they reveal themselves inside it, growing out of the
        // corner of the button the pointer hangs from
        AnimatedVisibility(
            visible = uiState.blockOption == BlockOption.IntervalTimer,
            enter = expandVertically(expandFrom = Alignment.Top, animationSpec = motionScheme.defaultSpatialSpec()),
            exit = shrinkOut,
        ) {
            val revealOrigin = TransformOrigin(
                pivotFractionX = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else 0f,
                pivotFractionY = 0f,
            )
            // Drives the card's contents settling in one after another. Only moves while the card opens,
            // so it doesn't replay when the screen comes back with Interval already selected.
            val contentEntrance by transition.animateFloat(
                transitionSpec = { motionScheme.slowSpatialSpec() },
                label = "intervalCardContentEntrance",
            ) { state -> if (state == EnterExitState.PreEnter) 0f else 1f }
            Column {
                HangingBelowButton(
                    buttonBounds = { intervalBounds },
                    widthFor = { INTERVAL_POINTER_WIDTH.roundToPx() },
                    // Flush with the button's end, where the selected button squares off its corner
                    endInset = 0.dp,
                ) { hangingModifier ->
                    IntervalTimerPointer(
                        color = MaterialTheme.colorScheme.primary,
                        // Pops out of the button's corner with a little overshoot. On the way out it vanishes
                        // at once, because the button loses its colour at once, so it never hangs blue below a
                        // grey button
                        modifier = hangingModifier.animateEnterExit(
                            enter = scaleIn(
                                initialScale = 0f,
                                transformOrigin = revealOrigin,
                                animationSpec = motionScheme.fastSpatialSpec(),
                            ),
                            exit = fadeOut(animationSpec = snap()),
                        ),
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                IntervalTimerSettingsCard(
                    intervalLengthMillis = uiState.settings.intervalLengthMillis,
                    allowanceMillis = uiState.settings.intervalAllowanceMillis,
                    onEditClick = onIntervalTimerEdit,
                    contentEntrance = { contentEntrance },
                    // Unfolds from the corner the pointer points from; leaving is handled by the room
                    // collapsing around it
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateEnterExit(
                            enter = fadeIn(animationSpec = motionScheme.defaultEffectsSpec()) +
                                scaleIn(
                                    initialScale = 0.9f,
                                    transformOrigin = revealOrigin,
                                    animationSpec = motionScheme.defaultSpatialSpec(),
                                ),
                            exit = ExitTransition.None,
                        ),
                )
            }
        }

        AnimatedVisibility(
            visible = isBlockingActive || isPauseActive,
            enter = expandIn,
            exit = shrinkOut,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(modifier = Modifier.height(16.dp))

                PauseButton(
                    onTogglePause = onPauseToggle,
                    isPaused = isPauseActive,
                    remainingMillis = pauseRemainingMillis,
                    pauseDurationMinutes = (uiState.pauseDurationMillis / 60_000L).toInt().coerceAtLeast(1),
                )
                // A little more room before the blocked hours card than above the button
                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        // Applies whatever the mode, even with none selected, so it sits below the mode and its Pause button
        BlockedHoursCard(
            blockedHours = uiState.settings.blockedHours,
            isPaused = isPauseActive,
            onClick = onBlockedHoursClick,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
        )

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
fun ConfigButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = stringResource(id = R.string.daily_limit_configure_time_content_description),
) {
    val density = LocalDensity.current
    val shape = remember(density) {
        with(density) {
            ConfigTabShape(
                flareRadius = CONFIG_TAB_FLARE_RADIUS.toPx(),
                bottomCornerRadius = CONFIG_TAB_CORNER_RADIUS.toPx(),
                overlap = CONFIG_TAB_OVERLAP.toPx(),
            )
        }
    }

    // Same color as the selected feature button, so the tab reads as part of it
    Button(
        onClick = onClick,
        modifier = modifier.height(CONFIG_TAB_HEIGHT + CONFIG_TAB_OVERLAP),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
        shape = shape,
        contentPadding = PaddingValues(top = CONFIG_TAB_OVERLAP),
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_tune),
            contentDescription = contentDescription,
            modifier = Modifier.size(22.dp),
        )
    }
}

/**
 * A tab hanging from the button above it: the top corners curve outwards into the button and the
 * bottom corners are rounded. The top [overlap] tucks under the button's rounded bottom edge so no
 * gap shows where that edge starts to curve.
 */
private class ConfigTabShape(private val flareRadius: Float, private val bottomCornerRadius: Float, private val overlap: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val width = size.width
        val height = size.height
        val flare = flareRadius.coerceAtMost(width / 4f)
        val corner = bottomCornerRadius.coerceAtMost(min(width / 2f - flare, height - overlap - flare))
        val path = Path().apply {
            moveTo(0f, 0f)
            lineTo(width, 0f)
            lineTo(width, overlap)
            arcTo(Rect(Offset(width, overlap + flare), flare), -90f, -90f, false)
            lineTo(width - flare, height - corner)
            arcTo(Rect(Offset(width - flare - corner, height - corner), corner), 0f, 90f, false)
            lineTo(flare + corner, height)
            arcTo(Rect(Offset(flare + corner, height - corner), corner), 90f, 90f, false)
            lineTo(flare, overlap + flare)
            arcTo(Rect(Offset(0f, overlap + flare), flare), 0f, -90f, false)
            close()
        }
        return Outline.Generic(path)
    }
}

@Composable
fun IntervalTimerSettingsCard(
    intervalLengthMillis: Long,
    allowanceMillis: Long,
    onEditClick: () -> Unit,
    modifier: Modifier = Modifier,
    // From 0 to 1 as the card opens; the title, chips and button settle in one after another along it
    contentEntrance: () -> Float = { 1f },
) {
    val hasSchedule = intervalLengthMillis > 0 && allowanceMillis > 0
    val allowanceLabel = if (hasSchedule) allowanceMillis.toIntervalLabel() else "--"
    val breakLabel = if (hasSchedule) intervalLengthMillis.toIntervalLabel() else "--"
    val actionLabel = if (hasSchedule) {
        stringResource(R.string.interval_timer_card_edit)
    } else {
        stringResource(R.string.interval_timer_card_set_schedule)
    }

    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
        // A neutral raised surface tinted towards the selected button's colour: related to the button
        // without being as loud as it
        colors = CardDefaults.cardColors(
            containerColor = lerp(
                MaterialTheme.colorScheme.surfaceContainerHigh,
                MaterialTheme.colorScheme.primaryContainer,
                INTERVAL_CARD_TINT,
            ),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = if (hasSchedule) {
                    stringResource(
                        R.string.interval_timer_card_summary,
                        allowanceLabel,
                        breakLabel,
                    )
                } else {
                    stringResource(R.string.interval_timer_card_summary_empty)
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.staggeredEntrance(contentEntrance, index = 0),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .staggeredEntrance(contentEntrance, index = 1),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IntervalValueChip(
                    label = stringResource(R.string.interval_timer_card_allowance_chip),
                    value = allowanceLabel,
                    modifier = Modifier.weight(1f),
                )
                IntervalValueChip(
                    label = stringResource(R.string.interval_timer_card_break_chip),
                    value = breakLabel,
                    modifier = Modifier.weight(1f),
                )
            }

            Button(
                onClick = onEditClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .staggeredEntrance(contentEntrance, index = 2),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text(text = actionLabel)
            }
        }
    }
}

/**
 * Fades this in and lifts it into place as [progress] goes from 0 to 1, starting a little later for each
 * [index] so siblings settle one after another. A springy [progress] that overshoots 1 lets the item
 * bounce just past its place before settling.
 */
private fun Modifier.staggeredEntrance(progress: () -> Float, index: Int): Modifier = graphicsLayer {
    val start = index * ENTRANCE_STAGGER
    val itemProgress = (progress() - start) / (1f - start)
    alpha = itemProgress.coerceIn(0f, 1f)
    translationY = (1f - itemProgress.coerceAtLeast(0f)) * ENTRANCE_LIFT.toPx()
}

@Composable
private fun IntervalValueChip(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.largeIncreased,
        // A tint of the selected button's colour, so the chips stay part of the card instead of
        // punching dark holes in it
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
fun PauseButton(
    modifier: Modifier = Modifier,
    onTogglePause: (Boolean) -> Unit,
    isPaused: Boolean,
    remainingMillis: Long,
    pauseDurationMinutes: Int = 5,
) {

    val hapticHelper = rememberHapticHelper()

    val iconRes = if (isPaused) R.drawable.ic_play else R.drawable.ic_pause
    val buttonLabel = if (isPaused) {
        stringResource(id = R.string.resume)
    } else {
        stringResource(id = R.string.pause)
    }

    Column(
        modifier = modifier.wrapContentWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Touch and accessibility clicks share this, so both play the haptic
        val togglePause = {
            hapticHelper.playToggle(isPaused)
            onTogglePause(!isPaused)
        }
        // Checked means paused, which morphs the button's shape and colours
        ToggleButton(
            checked = isPaused,
            onCheckedChange = { togglePause() },
            // The label already names the action (Pause or Resume), so announce a plain button, not "Resume, on"
            modifier = Modifier.clearAndSetSemantics {
                role = Role.Button
                contentDescription = buttonLabel
                onClick(label = buttonLabel) {
                    togglePause()
                    true
                }
            },
            colors = ToggleButtonDefaults.colors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                checkedContainerColor = MaterialTheme.colorScheme.errorContainer,
                checkedContentColor = MaterialTheme.colorScheme.onErrorContainer,
            ),
            // The button's own icon slot spaces the icon from the label
            icon = {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
        ) {
            Text(text = buttonLabel)
        }

        AnimatedContent(
            targetState = isPaused,
            modifier = Modifier.padding(top = 8.dp),
            label = "pauseButtonSupportingText",
        ) { paused ->
            val text = if (paused) {
                stringResource(id = R.string.pause_resumes_in, remainingMillis.toCountdownLabel())
            } else {
                stringResource(id = R.string.pause_duration_hint, pauseDurationMinutes)
            }
            Text(
                text = text,
                color = if (paused) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.9f)
                },
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun FeatureButtonsRow(
    selectedOption: BlockOption,
    onBlockAllClick: () -> Unit,
    onDailyLimitClick: () -> Unit,
    onIntervalTimerClick: () -> Unit,
    blockAllInteractionSource: MutableInteractionSource,
    dailyLimitInteractionSource: MutableInteractionSource,
    intervalInteractionSource: MutableInteractionSource,
    modifier: Modifier = Modifier,
    onDailyLimitPlaced: (Rect) -> Unit = {},
    onIntervalPlaced: (Rect) -> Unit = {},
    onReelLimitClick: () -> Unit = {},
    reelLimitInteractionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    onReelLimitPlaced: (Rect) -> Unit = {},
) {
    ButtonGroup(
        overflowIndicator = {},
        modifier = modifier
            .fillMaxWidth()
            .height(128.dp),
    ) {
        customItem(
            buttonGroupContent = {
                FeatureButton(
                    onClick = onBlockAllClick,
                    icon = R.drawable.icons8_block_120,
                    text = stringResource(id = R.string.block_all),
                    isSelected = selectedOption == BlockOption.BlockAll,
                    interactionSource = blockAllInteractionSource,
                    modifier = Modifier
                        .weight(1f)
                        .animateWidth(blockAllInteractionSource),
                )
            },
            menuContent = {},
        )

        customItem(
            buttonGroupContent = {
                FeatureButton(
                    onClick = onDailyLimitClick,
                    icon = R.drawable.icons8_timer_no_shadow_64,
                    text = stringResource(id = R.string.daily_limit),
                    isSelected = selectedOption == BlockOption.DailyLimit,
                    interactionSource = dailyLimitInteractionSource,
                    modifier = Modifier
                        .weight(1f)
                        .animateWidth(dailyLimitInteractionSource)
                        .onPlaced { onDailyLimitPlaced(it.unclippedBoundsInRoot()) },
                )
            },
            menuContent = {},
        )

        customItem(
            buttonGroupContent = {
                FeatureButton(
                    onClick = onIntervalTimerClick,
                    icon = R.drawable.icons8_stopwatch_no_shadow_64,
                    text = stringResource(id = R.string.time_interval),
                    isSelected = selectedOption == BlockOption.IntervalTimer,
                    interactionSource = intervalInteractionSource,
                    // Squares off the bottom-end corner so the pointer can hang flush from the button's
                    // edge, like a speech bubble's tail; the corner morphs with the button's shape
                    checkedShape = RoundedCornerShape(
                        topStart = FEATURE_BUTTON_SELECTED_CORNER,
                        topEnd = FEATURE_BUTTON_SELECTED_CORNER,
                        bottomEnd = 0.dp,
                        bottomStart = FEATURE_BUTTON_SELECTED_CORNER,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .animateWidth(intervalInteractionSource)
                        .onPlaced { onIntervalPlaced(it.unclippedBoundsInRoot()) },
                )
            },
            menuContent = {},
        )

        customItem(
            buttonGroupContent = {
                FeatureButton(
                    onClick = onReelLimitClick,
                    icon = R.drawable.ic_reel_limit,
                    text = stringResource(id = R.string.reel_limit),
                    isSelected = selectedOption == BlockOption.ReelLimit,
                    interactionSource = reelLimitInteractionSource,
                    tintIcon = true,
                    modifier = Modifier
                        .weight(1f)
                        .animateWidth(reelLimitInteractionSource)
                        .onPlaced { onReelLimitPlaced(it.unclippedBoundsInRoot()) },
                )
            },
            menuContent = {},
        )
    }
}

@Composable
fun FeatureButton(
    onClick: () -> Unit,
    icon: Int,
    text: String,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    isEnabled: Boolean = true,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    checkedShape: Shape = MaterialTheme.shapes.extraLarge,
    tintIcon: Boolean = false,
) {
    val finalModifier = if (!isEnabled) modifier.alpha(0.7f) else modifier

    val iconRotation = remember { Animatable(0f) }
    val iconScale = remember { Animatable(1f) }

    LaunchedEffect(isSelected) {
        if (isSelected) {
            when (icon) {
                R.drawable.icons8_timer_no_shadow_64 -> {
                    iconRotation.snapTo(0f)
                    iconRotation.animateTo(
                        targetValue = 45f,
                        animationSpec = spring(stiffness = Spring.StiffnessMedium, dampingRatio = Spring.DampingRatioMediumBouncy),
                    )
                }

                R.drawable.icons8_stopwatch_no_shadow_64 -> {
                    iconRotation.snapTo(0f)
                    iconRotation.animateTo(15f, spring(stiffness = Spring.StiffnessHigh))
                    iconRotation.animateTo(-15f, spring(stiffness = Spring.StiffnessHigh))
                    iconRotation.animateTo(8f, spring(stiffness = Spring.StiffnessMedium))
                    iconRotation.animateTo(-8f, spring(stiffness = Spring.StiffnessMedium))
                    iconRotation.animateTo(0f, spring(stiffness = Spring.StiffnessLow))
                }

                R.drawable.icons8_block_120 -> {
                    iconScale.snapTo(1f)
                    iconScale.animateTo(1.25f, spring(stiffness = Spring.StiffnessMedium, dampingRatio = Spring.DampingRatioMediumBouncy))
                    iconScale.animateTo(1.0f, spring(stiffness = Spring.StiffnessLow))
                }
            }
        } else {
            iconRotation.snapTo(0f)
            iconScale.snapTo(1f)
        }
    }

    ToggleButton(
        checked = isSelected,
        onCheckedChange = { onClick() },
        modifier = finalModifier.fillMaxSize(),
        enabled = isEnabled,
        colors = ToggleButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.38f),
            disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            checkedContainerColor = MaterialTheme.colorScheme.primary,
            checkedContentColor = MaterialTheme.colorScheme.onPrimary,
        ),
        shapes = ToggleButtonShapes(
            shape = MaterialTheme.shapes.large,
            // Pressing a selected button keeps its selected shape, so nothing attached to it detaches
            pressedShape = if (isSelected) checkedShape else MaterialTheme.shapes.extraLarge,
            checkedShape = checkedShape,
        ),
        interactionSource = interactionSource,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Image(
                painter = painterResource(id = icon),
                // The text below already labels the button
                contentDescription = null,
                colorFilter = if (tintIcon) ColorFilter.tint(LocalContentColor.current) else null,
                modifier = Modifier
                    .size(32.dp)
                    .graphicsLayer(
                        scaleX = iconScale.value,
                        scaleY = iconScale.value,
                        rotationZ = iconRotation.value,
                    ),
            )
            AutoResizingText(
                text = text,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/**
 * The selected Interval button's tail, pointing down to its settings card like a speech bubble's. Its
 * outer side carries the button's end edge straight down and curls into a rounded tip; its inner side
 * sweeps back into the button's flat bottom edge.
 */
@Composable
private fun IntervalTimerPointer(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.height(INTERVAL_POINTER_HEIGHT + CONFIG_TAB_OVERLAP)) {
        val width = size.width
        val height = size.height
        val overlap = CONFIG_TAB_OVERLAP.toPx()
        val tailHeight = height - overlap
        // Drawn for left-to-right, with the button's end on the right, then mirrored for right-to-left
        val ltr = layoutDirection == LayoutDirection.Ltr
        fun x(fromStart: Float) = if (ltr) fromStart else width - fromStart
        val tipX = width - 3.dp.toPx()
        val path = Path().apply {
            moveTo(x(width), 0f)
            lineTo(x(width), overlap + tailHeight * 0.35f)
            cubicTo(x(width), overlap + tailHeight * 0.8f, x(width - 1.dp.toPx()), height, x(tipX), height)
            cubicTo(x(tipX - 6.dp.toPx()), height, x(10.dp.toPx()), overlap, x(0f), overlap)
            lineTo(x(0f), 0f)
            close()
        }
        drawPath(path = path, color = color)
    }
}

/**
 * Lays out what hangs below a feature button (the Daily Limit tab, the Interval pointer) under
 * [buttonBounds], so it follows the button group's press-to-expand animation. The top tucks
 * [CONFIG_TAB_OVERLAP] under the button so no gap shows where the button's edge starts to curve.
 *
 * It's centred under the button, or with [endInset] sits that far in from the button's end.
 * [content] gets the modifier to apply; [widthFor] sizes it from the button's width.
 */
@Composable
private fun HangingBelowButton(
    buttonBounds: () -> Rect,
    widthFor: Density.(buttonWidth: Float) -> Int,
    endInset: Dp? = null,
    content: @Composable (Modifier) -> Unit,
) {
    var rowLeft by remember { mutableFloatStateOf(0f) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onPlaced { rowLeft = it.positionInRoot().x },
    ) {
        content(
            Modifier.layout { measurable, constraints ->
                val bounds = buttonBounds()
                val placed = bounds.width > 0f
                // Until the button has been placed, assume a third of the row, centred
                val buttonWidth = if (placed) bounds.width else constraints.maxWidth / 3f
                val width = widthFor(buttonWidth).coerceIn(0, constraints.maxWidth)
                val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                val overlap = CONFIG_TAB_OVERLAP.roundToPx()
                layout(constraints.maxWidth, (placeable.height - overlap).coerceAtLeast(0)) {
                    // Read again while placing: the button row is placed first in the same pass, so this sees
                    // where the button is this frame rather than where it was last frame
                    val currentBounds = buttonBounds()
                    val currentWidth = if (currentBounds.width > 0f) currentBounds.width else buttonWidth
                    val buttonLeft = if (currentBounds.width > 0f) {
                        currentBounds.left - rowLeft
                    } else {
                        (constraints.maxWidth - currentWidth) / 2f
                    }
                    // Bounds are absolute, so the end side flips by hand for right-to-left layouts
                    val x = when {
                        endInset == null -> buttonLeft + (currentWidth - placeable.width) / 2f
                        layoutDirection == LayoutDirection.Ltr -> buttonLeft + currentWidth - endInset.toPx() - placeable.width
                        else -> buttonLeft + endInset.toPx()
                    }
                    placeable.place(x.roundToInt(), -overlap)
                }
            },
        )
    }
}

@DevicePreviews
@Composable
fun TodayBlockingControlsPreview() {
    ScrollessTheme(darkTheme = true) {
        Surface {
            TodayBlockingControls(
                uiState = HomeUiState(
                    blockOption = BlockOption.DailyLimit,
                    settings = BlockingSettings(dailyLimitMillis = 60 * 60 * 1000L),
                ),
                isBlockingActive = false,
                isPauseActive = false,
                pauseRemainingMillis = 0L,
                onBlockOptionSelected = {},
                onConfigureDailyLimit = {},
                onIntervalTimerClick = {},
                onIntervalTimerEdit = {},
                onBlockedHoursClick = {},
                onPauseToggle = { _ -> },
            )
        }
    }
}

@DevicePreviews
@Composable
fun TodayBlockingIntervalTimerControlsPreview() {
    ScrollessTheme(darkTheme = true) {
        Surface {
            TodayBlockingControls(
                uiState = HomeUiState(
                    blockOption = BlockOption.IntervalTimer,
                    settings = BlockingSettings(
                        intervalAllowanceMillis = 5 * 60 * 1000L,
                        intervalLengthMillis = 60 * 60 * 1000L,
                    ),
                ),
                isBlockingActive = false,
                isPauseActive = true,
                pauseRemainingMillis = 0L,
                onBlockOptionSelected = {},
                onConfigureDailyLimit = {},
                onIntervalTimerClick = {},
                onIntervalTimerEdit = {},
                onBlockedHoursClick = {},
                onPauseToggle = { _ -> },
            )
        }
    }
}

/**
 * Where this sits in the root, at its full size. Unlike `boundsInRoot()`, it isn't clipped by a scrolling
 * parent, so it doesn't collapse to nothing once the button scrolls off screen.
 */
private fun LayoutCoordinates.unclippedBoundsInRoot(): Rect = Rect(positionInRoot(), size.toSize())
