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
package com.scrolless.app.feature.home.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.scrolless.app.core.model.BlockedHours
import com.scrolless.app.designsystem.theme.ScrollessTheme
import com.scrolless.app.designsystem.tooling.DevicePreviews
import com.scrolless.app.designsystem.util.rememberHapticHelper
import com.scrolless.app.feature.home.R
import com.scrolless.app.feature.home.components.weekDays
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.TextStyle

/** Edits the hours that block shorts, whatever the mode: the days they apply on, and rows of "from … to …". */
@Composable
fun BlockedHoursDialog(initialBlockedHours: BlockedHours, onConfirm: (BlockedHours) -> Unit, onDismiss: () -> Unit) {
    val hapticHelper = rememberHapticHelper()
    // Kept as the rows the user edits; overlapping rows only merge when saved
    var ranges by rememberSaveable(stateSaver = TimeRangesSaver) {
        mutableStateOf(initialBlockedHours.ranges().map { (start, end) -> TimeRange(start, end) })
    }
    var days by rememberSaveable(stateSaver = DaysSaver) { mutableStateOf(initialBlockedHours.days) }
    // With no times there's nothing to apply on any day, so only times need a day
    val canSave = days.isNotEmpty() || ranges.isEmpty()

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.blocked_hours_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.blocked_hours_dialog_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                DayToggles(days = days, onDaysChange = { days = it })
                if (!canSave) {
                    Text(
                        text = stringResource(R.string.blocked_hours_days_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.height(8.dp))

                ranges.forEachIndexed { index, range ->
                    BlockedRangeRow(
                        range = range,
                        onRangeChange = { changed -> ranges = ranges.toMutableList().also { it[index] = changed } },
                        onRemove = { ranges = ranges.filterIndexed { other, _ -> other != index } },
                    )
                }
                TextButton(onClick = { ranges = ranges + suggestedRange(ranges) }) {
                    Icon(imageVector = Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(text = stringResource(R.string.blocked_hours_add))
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(text = stringResource(R.string.blocked_hours_dialog_cancel))
                    }
                    Button(
                        onClick = {
                            hapticHelper.playConfirm()
                            onConfirm(blockedHoursOf(ranges, days))
                        },
                        enabled = canSave,
                    ) {
                        Text(text = stringResource(R.string.blocked_hours_dialog_save))
                    }
                }
            }
        }
    }
}

/** One "from … to …" row of blocked times. [end] is exclusive and never equals [start]. */
internal data class TimeRange(val start: LocalTime, val end: LocalTime)

/**
 * What the dialog saves: the rows joined together, on [days]. Rows that overlap or meet merge, even
 * at midnight. With no rows nothing is blocked on any day, so no days falls back to every day.
 */
internal fun blockedHoursOf(ranges: List<TimeRange>, days: Set<DayOfWeek>): BlockedHours =
    ranges.toBlockedHours().onDays(days.ifEmpty { DayOfWeek.entries.toSet() })

private fun List<TimeRange>.toBlockedHours(): BlockedHours =
    fold(BlockedHours.NONE) { hours, range -> hours + BlockedHours.range(range.start, range.end) }

private val TimeRangesSaver = listSaver<List<TimeRange>, Int>(
    save = { ranges -> ranges.flatMap { listOf(it.start.toSecondOfDay(), it.end.toSecondOfDay()) } },
    restore = { flat ->
        flat.chunked(2).map { (start, end) -> TimeRange(LocalTime.ofSecondOfDay(start.toLong()), LocalTime.ofSecondOfDay(end.toLong())) }
    },
)

private val DaysSaver = listSaver<Set<DayOfWeek>, Int>(
    save = { days -> days.map { it.value } },
    restore = { values -> values.mapTo(mutableSetOf()) { DayOfWeek.of(it) } },
)

/**
 * One toggle a day, in the locale's week order, joined into a connected button group. Each shows the
 * day's initial and is read out by its full name, since "T" alone could be Tuesday or Thursday.
 */
@Composable
private fun DayToggles(days: Set<DayOfWeek>, onDaysChange: (Set<DayOfWeek>) -> Unit) {
    val hapticHelper = rememberHapticHelper()
    val locale = LocalConfiguration.current.locales[0]
    val week = remember(locale) { weekDays(locale) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        week.forEachIndexed { index, day ->
            val name = day.getDisplayName(TextStyle.FULL_STANDALONE, locale)
            ToggleButton(
                checked = day in days,
                onCheckedChange = { checked ->
                    hapticHelper.playToggle(checked)
                    onDaysChange(if (checked) days + day else days - day)
                },
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = name },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    week.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                // Seven buttons share the dialog's width, so the default side padding would squeeze the letter out
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(
                    // Some locales, like pt-PT, give lowercase initials
                    text = day.getDisplayName(TextStyle.NARROW_STANDALONE, locale).uppercase(locale),
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
        }
    }
}

/** Every time a range can start or end at, from midnight in half-hour steps. */
private val TIMES = List(BlockedHours.SLOTS_PER_DAY) { LocalTime.MIDNIGHT.plusMinutes(it * STEP_MINUTES) }

/** Work hours first, then nights. */
private val SUGGESTED_RANGES = listOf(
    TimeRange(LocalTime.of(9, 0), LocalTime.of(17, 0)),
    TimeRange(LocalTime.of(22, 0), LocalTime.of(8, 0)),
)

/**
 * The first suggestion that doesn't overlap a row already there; once both are taken, the first free
 * hour of the day (or half hour, if that's all that's free).
 */
private fun suggestedRange(ranges: List<TimeRange>): TimeRange {
    val taken = ranges.toBlockedHours()
    fun isFree(start: LocalTime) = !BlockedHours.range(start, start.plusMinutes(STEP_MINUTES)).overlaps(taken)
    SUGGESTED_RANGES.firstOrNull { !BlockedHours.range(it.start, it.end).overlaps(taken) }?.let { return it }
    val start = TIMES.firstOrNull { isFree(it) } ?: return SUGGESTED_RANGES.first()
    val next = start.plusMinutes(STEP_MINUTES)
    return TimeRange(start, if (isFree(next)) next.plusMinutes(STEP_MINUTES) else next)
}

@Composable
private fun BlockedRangeRow(range: TimeRange, onRangeChange: (TimeRange) -> Unit, onRemove: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TimeMenuButton(
            time = range.start,
            onTimePick = { start ->
                // A range can't end where it starts, so push the end on by a step if they'd meet
                onRangeChange(TimeRange(start, if (start == range.end) start.plusMinutes(STEP_MINUTES) else range.end))
            },
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(R.string.blocked_hours_to),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TimeMenuButton(
            time = range.end,
            excludedTime = range.start,
            onTimePick = { end -> onRangeChange(range.copy(end = end)) },
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onRemove) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.blocked_hours_remove),
            )
        }
    }
}

/** Shows [time] as "22:00" and opens a list of the day's times, in half-hour steps, to pick another. */
@Composable
private fun TimeMenuButton(
    time: LocalTime,
    onTimePick: (LocalTime) -> Unit,
    modifier: Modifier = Modifier,
    excludedTime: LocalTime? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    val menuScroll = rememberScrollState()
    val menuItemHeight = with(LocalDensity.current) { MENU_ITEM_HEIGHT.roundToPx() }
    LaunchedEffect(expanded) {
        // Open the list with the picked time in view instead of at midnight
        if (expanded) menuScroll.scrollTo((TIMES.indexOf(time) - 2).coerceAtLeast(0) * menuItemHeight)
    }
    Box(modifier = modifier) {
        FilledTonalButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
            // The default padding leaves no room for the arrow on narrow phones
            contentPadding = PaddingValues(start = 16.dp, end = 8.dp),
        ) {
            Text(text = time.toLabel())
            Icon(imageVector = Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 280.dp),
            scrollState = menuScroll,
        ) {
            TIMES.filter { it != excludedTime }.forEach { option ->
                val picked = option == time
                DropdownMenuItem(
                    text = {
                        Text(
                            text = option.toLabel(),
                            color = if (picked) MaterialTheme.colorScheme.primary else Color.Unspecified,
                            fontWeight = if (picked) FontWeight.SemiBold else null,
                        )
                    },
                    onClick = {
                        expanded = false
                        onTimePick(option)
                    },
                )
            }
        }
    }
}

private fun LocalTime.toLabel(): String = "%02d:%02d".format(hour, minute)

private const val STEP_MINUTES = BlockedHours.SLOT_MINUTES.toLong()

/** The height Material 3 gives each [DropdownMenuItem]. */
private val MENU_ITEM_HEIGHT = 48.dp

@DevicePreviews
@Composable
fun BlockedHoursDialogPreview() {
    ScrollessTheme(darkTheme = true) {
        BlockedHoursDialog(
            initialBlockedHours = (
                BlockedHours.range(LocalTime.of(9, 0), LocalTime.of(15, 30)) +
                    BlockedHours.range(LocalTime.of(16, 0), LocalTime.of(17, 0))
                ).onDays(DayOfWeek.entries.toSet() - DayOfWeek.SATURDAY - DayOfWeek.SUNDAY),
            onConfirm = { },
            onDismiss = { },
        )
    }
}
