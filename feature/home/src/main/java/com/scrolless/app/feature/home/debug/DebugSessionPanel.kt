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
package com.scrolless.app.feature.home.debug

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scrolless.app.core.accessibility.AccessibilityServiceConnection
import com.scrolless.app.core.model.BlockableApp
import com.scrolless.app.core.model.SessionSegment
import com.scrolless.app.designsystem.theme.LocalIsLightTheme
import com.scrolless.app.designsystem.theme.ScrollessTheme
import com.scrolless.app.designsystem.util.formatMinutes
import com.scrolless.app.feature.home.BackgroundRestrictionOem
import com.scrolless.app.feature.home.components.ANALYTICS_DATE_FORMATTER
import com.scrolless.app.feature.home.components.analyticsColor
import com.scrolless.app.feature.home.components.analyticsDisplayName
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private const val DAY_TOTAL_MINUTES = 24 * 60
private const val DEFAULT_NEW_SESSION_MINUTES = 10
private val DURATION_OPTIONS = listOf(5, 10, 15, 30, 45, 60)
private val DEBUG_PANEL_MAX_WIDTH = 320.dp
private val TIMELINE_HOUR_WIDTH = 56.dp
private val TIMELINE_LABEL_ROW_HEIGHT = 18.dp
private val TIMELINE_TRACK_WIDTH = TIMELINE_HOUR_WIDTH * 24
private val TIMELINE_TRACK_HEIGHT = 64.dp
private val TIMELINE_VIEWPORT_HEIGHT = 116.dp
private val TIMELINE_SEGMENT_HEIGHT = 34.dp
private val MIN_TIMELINE_SEGMENT_WIDTH = 12.dp
private val TIMELINE_TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm")

@Composable
internal fun FloatingDebugUsagePanel(
    modifier: Modifier = Modifier,
    sessionSegments: List<SessionSegment>,
    selectedDate: LocalDate,
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    onUsageChanged: (List<SessionSegment>) -> Unit,
    onReset: () -> Unit,
    forceLegacyOverlay: Boolean = false,
    onForceLegacyOverlayChanged: (Boolean) -> Unit = {},
) {
    val density = LocalDensity.current
    val paddingPx = with(density) { 16.dp.roundToPx() }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var panelSize by remember { mutableStateOf(IntSize.Zero) }
    var offsetPx by remember(paddingPx) { mutableStateOf(IntOffset(-paddingPx, -paddingPx)) }

    Box(
        modifier = modifier
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .onSizeChanged { newSize ->
                containerSize = newSize
            },
    ) {
        val maxWidthPx = containerSize.width
        val maxHeightPx = containerSize.height

        fun clampOffset(candidate: IntOffset): IntOffset {
            if (panelSize == IntSize.Zero || maxWidthPx == 0 || maxHeightPx == 0) {
                return candidate
            }
            val minX = panelSize.width + paddingPx - maxWidthPx
            val maxX = -paddingPx
            val minY = panelSize.height + paddingPx - maxHeightPx
            val maxY = -paddingPx
            val clampedX = if (minX <= maxX) candidate.x.coerceIn(minX, maxX) else maxX
            val clampedY = if (minY <= maxY) candidate.y.coerceIn(minY, maxY) else maxY
            return IntOffset(clampedX, clampedY)
        }

        LaunchedEffect(containerSize) {
            offsetPx = clampOffset(offsetPx)
        }

        Column(
            modifier = Modifier
                .onGloballyPositioned { coordinates ->
                    val newSize = coordinates.size
                    if (panelSize != newSize) {
                        panelSize = newSize
                        offsetPx = clampOffset(offsetPx)
                    }
                }
                .align(Alignment.BottomEnd)
                .offset { offsetPx }
                .pointerInput(panelSize, maxWidthPx, maxHeightPx) {
                    detectDragGestures { _, dragAmount ->
                        val nextOffset = IntOffset(
                            x = offsetPx.x + dragAmount.x.roundToInt(),
                            y = offsetPx.y + dragAmount.y.roundToInt(),
                        )
                        offsetPx = clampOffset(nextOffset)
                    }
                }
                .widthIn(max = DEBUG_PANEL_MAX_WIDTH),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically(
                    expandFrom = Alignment.Bottom,
                    animationSpec = tween(220),
                ) + fadeIn(animationSpec = tween(160)),
                exit = shrinkVertically(
                    shrinkTowards = Alignment.Bottom,
                    animationSpec = tween(220),
                ) + fadeOut(animationSpec = tween(160)),
            ) {
                DebugDayTimelinePanel(
                    sessionSegments = sessionSegments,
                    selectedDate = selectedDate,
                    onUsageChanged = onUsageChanged,
                    onReset = onReset,
                    forceLegacyOverlay = forceLegacyOverlay,
                    onForceLegacyOverlayChanged = onForceLegacyOverlayChanged,
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(0.98f),
                )
            }

            Surface(
                modifier = Modifier
                    .clip(MaterialTheme.shapes.largeIncreased)
                    .clickable(onClick = onToggleExpanded),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = MaterialTheme.shapes.largeIncreased,
                tonalElevation = 6.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(RoundedCornerShape(percent = 50))
                            .background(MaterialTheme.colorScheme.primary),
                    )
                    Text(
                        text = if (isExpanded) "Hide" else "Debug Window",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun DebugDayTimelinePanel(
    sessionSegments: List<SessionSegment>,
    selectedDate: LocalDate,
    onUsageChanged: (List<SessionSegment>) -> Unit,
    onReset: () -> Unit,
    forceLegacyOverlay: Boolean,
    onForceLegacyOverlayChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val nowMinutes = LocalTime.now().hour * 60 + LocalTime.now().minute
    var newSessionDurationMinutes by remember { mutableIntStateOf(DEFAULT_NEW_SESSION_MINUTES) }
    var selectedApp by remember { mutableStateOf(BlockableApp.REELS) }
    var selectedStartMinutes by remember { mutableIntStateOf(nowMinutes) }
    var requestedCenterMinutes by remember { mutableIntStateOf(nowMinutes) }
    var centerRequestToken by remember { mutableIntStateOf(1) }
    val todaySegments = remember(sessionSegments, selectedDate) {
        sessionSegments
            .filter { it.startDateTime.toLocalDate() == selectedDate }
            .sortedBy { it.startDateTime }
    }
    val totalMinutes = todaySegments.sumOf { it.durationMillis.toWholeMinutes().coerceAtLeast(0) }

    fun requestCenteredSelection(minutes: Int) {
        val normalizedMinutes = minutes.addMinutesOfDay(0)
        selectedStartMinutes = normalizedMinutes
        requestedCenterMinutes = normalizedMinutes
        centerRequestToken++
    }

    fun addSession() {
        val maxDurationMinutes = (DAY_TOTAL_MINUTES - selectedStartMinutes).coerceAtLeast(0)
        val newSegment = SessionSegment(
            app = selectedApp,
            durationMillis = TimeUnit.MINUTES.toMillis(minOf(newSessionDurationMinutes, maxDurationMinutes).toLong()),
            startDateTime = selectedDate.atStartOfDay().plusMinutes(selectedStartMinutes.toLong()),
        )
        onUsageChanged((todaySegments + newSegment).sortedBy { it.startDateTime })
    }

    fun addRandomStuff() {
        val apps = BlockableApp.entries
        val newSegments = mutableListOf<SessionSegment>()
        val numSegments = Random.nextInt(3, 7)
        var currentMinute = Random.nextInt(0, 120)

        repeat(numSegments) {
            if (currentMinute >= DAY_TOTAL_MINUTES - 45) return@repeat

            val gap = Random.nextInt(60, 240)
            currentMinute += gap
            if (currentMinute >= DAY_TOTAL_MINUTES - 15) return@repeat

            val remainingMinutes = DAY_TOTAL_MINUTES - currentMinute
            val maxDuration = minOf(60, remainingMinutes)
            if (maxDuration <= 5) return@repeat
            val durationMinutes = Random.nextInt(5, maxDuration)

            val app = apps[Random.nextInt(apps.size)]
            val segment = SessionSegment(
                app = app,
                durationMillis = TimeUnit.MINUTES.toMillis(durationMinutes.toLong()),
                startDateTime = selectedDate.atStartOfDay().plusMinutes(currentMinute.toLong()),
            )
            newSegments.add(segment)
            currentMinute += durationMinutes
        }

        onUsageChanged((todaySegments + newSegments).sortedBy { it.startDateTime })
    }

    Card(
        modifier = modifier.heightIn(max = 460.dp),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        val scrollState = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DebugOverlaySelector(
                forceLegacyOverlay = forceLegacyOverlay,
                onForceLegacyOverlayChanged = onForceLegacyOverlayChanged,
            )

            DebugPhoneBrandSelector()

            DebugServiceConnectionToggle()

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Timeline — ${selectedDate.format(ANALYTICS_DATE_FORMATTER)}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = totalMinutes.formatMinutes(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DURATION_OPTIONS.forEach { option ->
                    DurationOptionChip(
                        minutes = option,
                        selected = option == newSessionDurationMinutes,
                        onClick = { newSessionDurationMinutes = option },
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "App",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                BlockableApp.entries.forEach { app ->
                    DurationOptionChip(
                        label = app.analyticsDisplayName(),
                        selected = app == selectedApp,
                        selectedColor = app.analyticsColor(LocalIsLightTheme.current),
                        useSoftSelection = true,
                        onClick = { selectedApp = app },
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Start ${selectedStartMinutes.toTimeLabel()}",
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.width(96.dp),
                    maxLines = 1,
                )
                DurationOptionChip(
                    label = "-1h",
                    selected = false,
                    onClick = { requestCenteredSelection(selectedStartMinutes.addMinutesOfDay(-60)) },
                )
                DurationOptionChip(
                    label = "-15m",
                    selected = false,
                    onClick = { requestCenteredSelection(selectedStartMinutes.addMinutesOfDay(-15)) },
                )
                DurationOptionChip(
                    label = "Now",
                    selected = false,
                    onClick = { requestCenteredSelection(LocalTime.now().hour * 60 + LocalTime.now().minute) },
                )
                DurationOptionChip(
                    label = "+15m",
                    selected = false,
                    onClick = { requestCenteredSelection(selectedStartMinutes.addMinutesOfDay(15)) },
                )
                DurationOptionChip(
                    label = "+1h",
                    selected = false,
                    onClick = { requestCenteredSelection(selectedStartMinutes.addMinutesOfDay(60)) },
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TextButton(
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    colors = ButtonDefaults.textButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                    onClick = { addSession() },
                ) {
                    Text(text = "Add Session", style = MaterialTheme.typography.labelLarge)
                }

                TextButton(
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    colors = ButtonDefaults.textButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                    onClick = { addRandomStuff() },
                ) {
                    Text(text = "Add Random", style = MaterialTheme.typography.labelMedium)
                }

                TextButton(
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    onClick = { onReset() },
                ) {
                    Text(text = "Reset", style = MaterialTheme.typography.labelLarge)
                }
            }

            DayTimeline(
                sessionSegments = todaySegments,
                selectedDate = selectedDate,
                selectedStartMinutes = selectedStartMinutes,
                requestedCenterMinutes = requestedCenterMinutes,
                centerRequestToken = centerRequestToken,
                onSelectedStartMinutesChange = { updatedMinutes ->
                    selectedStartMinutes = updatedMinutes
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun DebugOverlaySelector(forceLegacyOverlay: Boolean, onForceLegacyOverlayChanged: (Boolean) -> Unit) {
    val supportsWindowAttachment = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    Text(
        text = "Video region block overlay",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(
            selected = !forceLegacyOverlay,
            onClick = { onForceLegacyOverlayChanged(false) },
            label = { Text("Auto") },
        )
        FilterChip(
            selected = forceLegacyOverlay,
            onClick = { onForceLegacyOverlayChanged(true) },
            enabled = supportsWindowAttachment,
            label = { Text("Force legacy") },
        )
    }
    val activeMode = if (supportsWindowAttachment && !forceLegacyOverlay) "Attached (API 34+)" else "Legacy"
    Text(
        text = "Device API ${Build.VERSION.SDK_INT} · $activeMode\n",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * Debug builds only: pretend to be another phone brand so each OEM flow can be tried on any device.
 * OEM settings screens that don't exist on this phone fall back to the app details page.
 */
internal object DebugPhoneBrand {
    /** Manufacturer to pretend to be, or null to use this phone's real one. */
    var simulated by mutableStateOf<String?>(null)
}

private val debugPhoneBrands = listOf(
    null to "This phone",
    "google" to "Pixel",
    "xiaomi" to "Xiaomi / POCO / Redmi",
    "huawei" to "Huawei",
    "honor" to "Honor",
    "oppo" to "Oppo / Realme",
    "oneplus" to "OnePlus",
    "vivo" to "Vivo / iQOO",
    "samsung" to "Samsung",
)

@Composable
private fun DebugPhoneBrandSelector() {
    Text(
        text = "Phone brand (background setup)",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        debugPhoneBrands.forEach { (brand, label) ->
            FilterChip(
                selected = DebugPhoneBrand.simulated == brand,
                onClick = { DebugPhoneBrand.simulated = brand },
                label = { Text(label) },
            )
        }
    }
    Text(
        text = "Device ${Build.MANUFACTURER} / ${Build.BRAND} · using ${BackgroundRestrictionOem.current()?.name ?: "none"}\n",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * Marks the service as disconnected, like an OEM battery manager killing it. Android restarts a
 * really killed service on its own, so this is the reliable way to see the stopped sheet. Turning
 * the service off and on in settings reconnects it as on a real phone.
 */
@Composable
private fun DebugServiceConnectionToggle() {
    val connected by AccessibilityServiceConnection.isConnectedFlow.collectAsStateWithLifecycle()
    OutlinedButton(
        onClick = {
            if (connected) AccessibilityServiceConnection.onDisconnected() else AccessibilityServiceConnection.onConnected()
        },
    ) {
        Text(if (connected) "Simulate stopped service" else "Mark service as running")
    }
}

@Composable
private fun DurationOptionChip(minutes: Int, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    DurationOptionChip(
        label = minutes.formatMinutes(),
        selected = selected,
        onClick = onClick,
        modifier = modifier,
    )
}

@Composable
private fun DurationOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedColor: Color = MaterialTheme.colorScheme.primary,
    useSoftSelection: Boolean = false,
) {
    val shape = RoundedCornerShape(14.dp)
    val backgroundColor = if (selected) {
        if (useSoftSelection) selectedColor.copy(alpha = 0.20f) else selectedColor
    } else {
        MaterialTheme.colorScheme.surface
    }
    val contentColor = if (selected) {
        if (useSoftSelection) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val borderColor = if (selected) {
        selectedColor.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    }

    Surface(
        modifier = modifier
            .border(1.dp, borderColor, shape)
            .clickable(onClick = onClick),
        color = backgroundColor,
        contentColor = contentColor,
        shape = shape,
        tonalElevation = if (selected) 2.dp else 0.dp,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun DayTimeline(
    sessionSegments: List<SessionSegment>,
    selectedDate: LocalDate,
    selectedStartMinutes: Int,
    requestedCenterMinutes: Int,
    centerRequestToken: Int,
    onSelectedStartMinutesChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    var viewportWidthPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val timelineWidthPx = with(density) { TIMELINE_TRACK_WIDTH.roundToPx() }
    val dayStart = selectedDate.atStartOfDay()
    var nowMinutes by remember(dayStart) { mutableIntStateOf(LocalDateTime.now().minutesSince(dayStart).coerceIn(0, DAY_TOTAL_MINUTES)) }

    LaunchedEffect(dayStart) {
        while (true) {
            nowMinutes = LocalDateTime.now().minutesSince(dayStart).coerceIn(0, DAY_TOTAL_MINUTES)
            delay(30_000.milliseconds)
        }
    }

    LaunchedEffect(centerRequestToken, viewportWidthPx, timelineWidthPx, scrollState.maxValue) {
        if (viewportWidthPx <= 0) return@LaunchedEffect
        val selectedMinutes = requestedCenterMinutes.coerceIn(0, DAY_TOTAL_MINUTES - 1)
        val selectedX = (timelineWidthPx * (selectedMinutes / DAY_TOTAL_MINUTES.toFloat())).roundToInt()
        val centeredTarget = (selectedX - (viewportWidthPx / 2)).coerceIn(0, scrollState.maxValue)
        scrollState.animateScrollTo(centeredTarget)
    }

    LaunchedEffect(scrollState, viewportWidthPx, timelineWidthPx) {
        if (viewportWidthPx <= 0 || timelineWidthPx <= 0) return@LaunchedEffect
        snapshotFlow { scrollState.value }
            .map { scrollValue ->
                val centerX = (scrollValue + (viewportWidthPx / 2f)).coerceIn(0f, timelineWidthPx.toFloat())
                ((centerX / timelineWidthPx.toFloat()) * DAY_TOTAL_MINUTES)
                    .roundToInt()
                    .coerceIn(0, DAY_TOTAL_MINUTES - 1)
            }
            .distinctUntilChanged()
            .collect { centeredMinutes ->
                onSelectedStartMinutesChange(centeredMinutes)
            }
    }

    Column(
        modifier = modifier
            .height(TIMELINE_VIEWPORT_HEIGHT)
            .onSizeChanged { viewportWidthPx = it.width }
            .clip(MaterialTheme.shapes.large)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f))
            .padding(8.dp)
            .horizontalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(modifier = Modifier.width(TIMELINE_TRACK_WIDTH)) {
            repeat(24) { hour ->
                Box(
                    modifier = Modifier
                        .width(TIMELINE_HOUR_WIDTH)
                        .height(TIMELINE_LABEL_ROW_HEIGHT),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = hour.toHourLabel(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .width(TIMELINE_TRACK_WIDTH)
                .height(TIMELINE_TRACK_HEIGHT)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surface),
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                repeat(24) { hour ->
                    if (hour > 0) {
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)),
                        )
                    }
                    Spacer(
                        modifier = Modifier
                            .width(TIMELINE_HOUR_WIDTH - if (hour > 0) 1.dp else 0.dp)
                            .fillMaxHeight(),
                    )
                }
            }

            if (selectedDate == LocalDate.now()) {
                val nowOffset = TIMELINE_TRACK_WIDTH * (nowMinutes / DAY_TOTAL_MINUTES.toFloat())
                Box(
                    modifier = Modifier
                        .offset(x = nowOffset)
                        .fillMaxHeight()
                        .width(1.dp)
                        .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.75f)),
                )
            }

            val selectedOffset =
                TIMELINE_TRACK_WIDTH * (selectedStartMinutes.coerceIn(0, DAY_TOTAL_MINUTES - 1) / DAY_TOTAL_MINUTES.toFloat())
            Box(
                modifier = Modifier
                    .offset(x = selectedOffset)
                    .fillMaxHeight()
                    .width(2.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)),
            )

            sessionSegments.forEachIndexed { index, segment ->
                TimelineSessionBlock(
                    segment = segment,
                    index = index,
                    dayStart = dayStart,
                )
            }
        }
    }
}

@Composable
private fun TimelineSessionBlock(segment: SessionSegment, index: Int, dayStart: LocalDateTime) {
    val startMinutes = segment.startDateTime.minutesSince(dayStart).coerceIn(0, DAY_TOTAL_MINUTES - 1)
    val durationMinutes = segment.durationMillis.toWholeMinutes().coerceAtLeast(1)
    val endMinutes = (startMinutes + durationMinutes).coerceAtMost(DAY_TOTAL_MINUTES)
    val leftOffset = TIMELINE_TRACK_WIDTH * (startMinutes / DAY_TOTAL_MINUTES.toFloat())
    val rawWidth = TIMELINE_TRACK_WIDTH * ((endMinutes - startMinutes) / DAY_TOTAL_MINUTES.toFloat())
    val blockWidth = rawWidth.coerceAtLeast(MIN_TIMELINE_SEGMENT_WIDTH)
    val appColor = segment.app.analyticsColor(LocalIsLightTheme.current)
    val backgroundColor = appColor.copy(alpha = 0.22f + ((index % 2) * 0.08f))

    Box(
        modifier = Modifier
            .offset(
                x = leftOffset,
                y = (TIMELINE_TRACK_HEIGHT - TIMELINE_SEGMENT_HEIGHT) / 2,
            )
            .width(blockWidth)
            .height(TIMELINE_SEGMENT_HEIGHT)
            .clip(RoundedCornerShape(10.dp))
            .background(backgroundColor)
            .border(1.dp, appColor.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = "${segment.app.analyticsDisplayName()} • ${segment.timelineLabel(durationMinutes)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

private fun Int.toHourLabel(): String = LocalTime.of(this, 0).format(TIMELINE_TIME_FORMATTER)

private fun LocalDateTime.minutesSince(start: LocalDateTime): Int = java.time.Duration.between(start, this).toMinutes().toInt()

private fun SessionSegment.timelineLabel(durationMinutes: Int): String {
    val start = startDateTime
    val end = start.plusMinutes(durationMinutes.toLong())
    return "${start.toLocalTime().format(TIMELINE_TIME_FORMATTER)}-${
        end.toLocalTime().format(TIMELINE_TIME_FORMATTER)
    } • ${durationMinutes.formatMinutes()}"
}

private fun Int.toTimeLabel(): String {
    val safe = coerceIn(0, DAY_TOTAL_MINUTES - 1)
    return LocalTime.of(safe / 60, safe % 60).format(TIMELINE_TIME_FORMATTER)
}

private fun Int.addMinutesOfDay(delta: Int): Int {
    val total = (this + delta) % DAY_TOTAL_MINUTES
    return if (total < 0) total + DAY_TOTAL_MINUTES else total
}

private fun Long.toWholeMinutes(): Int = TimeUnit.MILLISECONDS.toMinutes(this).toInt()

@Preview(name = "Debug Usage Timeline")
@Composable
private fun PreviewDebugUsagePanel() {
    val today = LocalDate.now()
    ScrollessTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            FloatingDebugUsagePanel(
                sessionSegments = listOf(
                    SessionSegment(BlockableApp.FACEBOOK, TimeUnit.MINUTES.toMillis(12), today.atTime(8, 5)),
                    SessionSegment(BlockableApp.FACEBOOK_LITE, TimeUnit.MINUTES.toMillis(10), today.atTime(8, 30)),
                    SessionSegment(BlockableApp.REELS, TimeUnit.MINUTES.toMillis(18), today.atTime(9, 20)),
                    SessionSegment(BlockableApp.REELS, TimeUnit.MINUTES.toMillis(35), today.atTime(12, 10)),
                    SessionSegment(BlockableApp.REELS, TimeUnit.MINUTES.toMillis(22), today.atTime(20, 5)),
                ),
                selectedDate = today,
                isExpanded = true,
                onToggleExpanded = {},
                onUsageChanged = {},
                onReset = {},
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
