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

import android.icu.text.DateFormatSymbols
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.text.TextAutoSize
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
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.scrolless.app.core.model.BlockedHours
import com.scrolless.app.core.model.BlockedWindow
import com.scrolless.app.designsystem.theme.ScrollessTheme
import com.scrolless.app.designsystem.tooling.DevicePreviews
import com.scrolless.app.designsystem.util.rememberHapticHelper
import com.scrolless.app.feature.home.R
import com.scrolless.app.feature.home.components.weekDays
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.TextStyle

/**
 * Edits the hours that block shorts, whatever the mode, as rows of "from … to …", each with its own
 * days, like alarms in a clock app.
 */
@Composable
fun BlockedHoursDialog(initialBlockedHours: BlockedHours, onConfirm: (BlockedHours) -> Unit, onDismiss: () -> Unit) {
    val hapticHelper = rememberHapticHelper()
    var rows by rememberSaveable(stateSaver = RowsSaver) { mutableStateOf(initialBlockedHours.windows) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 20.dp),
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
                Spacer(Modifier.height(4.dp))

                rows.forEachIndexed { index, row ->
                    BlockedWindowRow(
                        window = row,
                        onWindowChange = { changed -> rows = rows.toMutableList().also { it[index] = changed } },
                        onDayToggle = { day ->
                            val toggled = rows.withDayToggled(index, day)
                            // The last day stays on, so a row always blocks some day
                            if (toggled == rows) hapticHelper.playTick() else hapticHelper.playToggle(day in toggled[index].days)
                            rows = toggled
                        },
                        onRemove = { rows = rows.filterIndexed { other, _ -> other != index } },
                    )
                }
                TextButton(onClick = { rows = rows.withNewRow() }) {
                    Icon(imageVector = Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(text = stringResource(R.string.blocked_hours_add))
                }

                Spacer(Modifier.height(4.dp))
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
                            onConfirm(BlockedHours(rows))
                        },
                    ) {
                        Text(text = stringResource(R.string.blocked_hours_dialog_save))
                    }
                }
            }
        }
    }
}

/** The rows with [day] of row [index] turned on or off, unless it's that row's last day. */
internal fun List<BlockedWindow>.withDayToggled(index: Int, day: DayOfWeek): List<BlockedWindow> {
    val row = this[index]
    val days = if (day in row.days) row.days - day else row.days + day
    if (days.isEmpty()) return this
    return toMutableList().also { it[index] = row.copy(days = days) }
}

/**
 * The rows with a new one at the end, on every day: the first suggestion whose times no row has yet,
 * then the first free hour of the day (or half hour, if that's all that's free).
 */
internal fun List<BlockedWindow>.withNewRow(): List<BlockedWindow> {
    fun isTaken(time: LocalTime) = any { it.covers(time) }
    fun isFree(start: LocalTime, end: LocalTime): Boolean {
        val candidate = window(start, end)
        return TIMES.none { candidate.covers(it) && isTaken(it) }
    }

    val suggested = SUGGESTED_TIMES.firstOrNull { (start, end) -> isFree(start, end) }
        ?: TIMES.firstOrNull { !isTaken(it) }?.let { start ->
            val next = start.plusMinutes(STEP_MINUTES)
            start to if (isTaken(next)) next else next.plusMinutes(STEP_MINUTES)
        }
        ?: SUGGESTED_TIMES.first()
    return this + window(suggested.first, suggested.second)
}

private fun window(start: LocalTime, end: LocalTime) = BlockedWindow(start, end, DayOfWeek.entries.toSet())

/** Whether [time] is within this row's times, whatever its days. */
private fun BlockedWindow.covers(time: LocalTime): Boolean = if (start < end) time >= start && time < end else time >= start || time < end

/** Each row as its start, its end, and its days as bits from Monday. */
private val RowsSaver = listSaver<List<BlockedWindow>, Int>(
    save = { rows ->
        rows.flatMap { row ->
            listOf(row.start.toSecondOfDay(), row.end.toSecondOfDay(), row.days.sumOf { 1 shl it.ordinal })
        }
    },
    restore = { flat ->
        flat.chunked(3).map { (start, end, days) ->
            BlockedWindow(
                start = LocalTime.ofSecondOfDay(start.toLong()),
                end = LocalTime.ofSecondOfDay(end.toLong()),
                days = DayOfWeek.entries.filterTo(mutableSetOf()) { days and (1 shl it.ordinal) != 0 },
            )
        }
    },
)

/** Every time a row can start or end at, from midnight in half-hour steps. */
private val TIMES = List(24 * 60 / BlockedWindow.STEP_MINUTES) { LocalTime.MIDNIGHT.plusMinutes(it * STEP_MINUTES) }

/** Work hours first, then nights. */
private val SUGGESTED_TIMES = listOf(
    LocalTime.of(9, 0) to LocalTime.of(17, 0),
    LocalTime.of(22, 0) to LocalTime.of(8, 0),
)

/** One row: its times and a button to remove it, then its days. */
@Composable
private fun BlockedWindowRow(
    window: BlockedWindow,
    onWindowChange: (BlockedWindow) -> Unit,
    onDayToggle: (DayOfWeek) -> Unit,
    onRemove: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TimesRow(
                    window = window,
                    onWindowChange = onWindowChange,
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 8.dp),
                )
                IconButton(onClick = onRemove) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.blocked_hours_remove),
                    )
                }
            }
            DayToggles(days = window.days, onDayToggle = onDayToggle, modifier = Modifier.padding(end = 8.dp))
        }
    }
}

/**
 * "From … to …" side by side, or at large font sizes, where both times don't fit on one line, with
 * the end on a line of its own.
 */
@Composable
private fun TimesRow(window: BlockedWindow, onWindowChange: (BlockedWindow) -> Unit, modifier: Modifier = Modifier) {
    val to = stringResource(R.string.blocked_hours_to)
    val toStyle = MaterialTheme.typography.bodyMedium
    val timeStyle = MaterialTheme.typography.labelLarge
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier = modifier) {
        val density = LocalDensity.current
        val timeWidth = with(density) { measurer.measure(TIME_PLACEHOLDER, timeStyle).size.width.toDp() } + TIME_BUTTON_EXTRA_WIDTH
        val toWidth = with(density) { measurer.measure(to, toStyle).size.width.toDp() }
        val fitsOnOneLine = timeWidth * 2 + toWidth + TIMES_SPACING * 2 <= maxWidth

        val start = @Composable { buttonModifier: Modifier ->
            TimeMenuButton(
                time = window.start,
                // Ending where it starts makes the row a whole day, 00:00 to 00:00 being all of each day
                onTimePick = { start -> onWindowChange(window.copy(start = start)) },
                modifier = buttonModifier,
            )
        }
        val end = @Composable { buttonModifier: Modifier ->
            TimeMenuButton(
                time = window.end,
                onTimePick = { end -> onWindowChange(window.copy(end = end)) },
                modifier = buttonModifier,
            )
        }
        val toText = @Composable { Text(text = to, style = toStyle, color = MaterialTheme.colorScheme.onSurfaceVariant) }

        if (fitsOnOneLine) {
            Row(horizontalArrangement = Arrangement.spacedBy(TIMES_SPACING), verticalAlignment = Alignment.CenterVertically) {
                start(Modifier.weight(1f))
                toText()
                end(Modifier.weight(1f))
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(TIMES_SPACING)) {
                Row(horizontalArrangement = Arrangement.spacedBy(TIMES_SPACING), verticalAlignment = Alignment.CenterVertically) {
                    start(Modifier.weight(1f))
                    toText()
                }
                // Lines up with the start above
                end(Modifier.fillMaxWidth().padding(end = toWidth + TIMES_SPACING))
            }
        }
    }
}

/**
 * One toggle a day, in the locale's week order, joined into a connected button group. Each shows the
 * day's initial and is read out by its full name, since "T" alone could be Tuesday or Thursday.
 */
@Composable
private fun DayToggles(days: Set<DayOfWeek>, onDayToggle: (DayOfWeek) -> Unit, modifier: Modifier = Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    val week = remember(locale) { weekDays(locale) }
    // From ICU because the java.time copy the app ships takes the first letter of the full name, which in Chinese is 星 for every day
    val initials = remember(locale) { DateFormatSymbols(locale).getWeekdays(DateFormatSymbols.STANDALONE, DateFormatSymbols.NARROW) }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        week.forEachIndexed { index, day ->
            val name = day.getDisplayName(TextStyle.FULL_STANDALONE, locale)
            ToggleButton(
                checked = day in days,
                onCheckedChange = { onDayToggle(day) },
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = name },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    week.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                // Seven buttons share the row, so the default side padding would squeeze the letter out
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(
                    // Some locales, like Catalan, give lowercase initials
                    text = initials[day.toCalendarDay()].uppercase(locale),
                    maxLines = 1,
                    // Some languages need up to three letters, like "LUN" in Filipino, too wide for a button at large font sizes
                    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = LocalTextStyle.current.fontSize),
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
        }
    }
}

/** The [java.util.Calendar] number of this day, which starts at 1 on Sunday. */
internal fun DayOfWeek.toCalendarDay(): Int = value % DayOfWeek.entries.size + 1

/** Shows [time] as "22:00" and opens a list of the day's times, in half-hour steps, to pick another. */
@Composable
private fun TimeMenuButton(time: LocalTime, onTimePick: (LocalTime) -> Unit, modifier: Modifier = Modifier) {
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
            contentPadding = PaddingValues(start = 12.dp, end = 4.dp),
        ) {
            Text(text = time.toLabel(), maxLines = 1, softWrap = false)
            Icon(imageVector = Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(TIME_ARROW_SIZE))
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 280.dp),
            scrollState = menuScroll,
        ) {
            TIMES.forEach { option ->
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

private const val STEP_MINUTES = BlockedWindow.STEP_MINUTES.toLong()

private val TIME_ARROW_SIZE = 20.dp

/** The widest a time gets, to measure whether two fit on a line. */
private const val TIME_PLACEHOLDER = "00:00"

/** What a [TimeMenuButton] adds around its time: the arrow and the padding either side. */
private val TIME_BUTTON_EXTRA_WIDTH = TIME_ARROW_SIZE + 12.dp + 4.dp

private val TIMES_SPACING = 6.dp

/** The height Material 3 gives each [DropdownMenuItem]. */
private val MENU_ITEM_HEIGHT = 48.dp

@DevicePreviews
@Composable
fun BlockedHoursDialogPreview() {
    ScrollessTheme(darkTheme = true) {
        BlockedHoursDialog(
            initialBlockedHours = BlockedHours(
                listOf(
                    BlockedWindow(LocalTime.of(9, 0), LocalTime.of(18, 0), setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY)),
                    BlockedWindow(LocalTime.of(23, 0), LocalTime.of(7, 0), DayOfWeek.entries.toSet()),
                    BlockedWindow(LocalTime.of(10, 0), LocalTime.of(12, 0), setOf(DayOfWeek.SATURDAY)),
                ),
            ),
            onConfirm = { },
            onDismiss = { },
        )
    }
}
