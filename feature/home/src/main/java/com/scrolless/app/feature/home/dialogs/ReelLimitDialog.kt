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

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import com.scrolless.app.designsystem.util.rememberHapticHelper
import com.scrolless.app.feature.home.R

private const val MAX_REEL_LIMIT = 9999
private const val MAX_REEL_LIMIT_DIGITS = 4

internal fun parseReelLimit(input: String): Int? = input.trim().toIntOrNull()?.takeIf { it in 1..MAX_REEL_LIMIT }

@Composable
internal fun ReelLimitDialog(initialReels: Int, onConfirm: (Int) -> Unit, onDismiss: () -> Unit) {
    val hapticHelper = rememberHapticHelper()
    var input by rememberSaveable { mutableStateOf(if (initialReels > 0) initialReels.toString() else "") }
    val reels = parseReelLimit(input)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.reel_limit_dialog_title)) },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { typed -> input = typed.filter(Char::isDigit).take(MAX_REEL_LIMIT_DIGITS) },
                label = { Text(stringResource(R.string.reel_limit_dialog_field_label)) },
                supportingText = { Text(stringResource(R.string.reel_limit_dialog_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        },
        confirmButton = {
            TextButton(
                enabled = reels != null,
                onClick = {
                    reels?.let {
                        hapticHelper.playConfirm()
                        onConfirm(it)
                    }
                },
            ) {
                Text(stringResource(R.string.reel_limit_dialog_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.reel_limit_dialog_cancel))
            }
        },
    )
}

@Preview
@Composable
private fun PreviewReelLimitDialog() {
    ReelLimitDialog(initialReels = 30, onConfirm = {}, onDismiss = {})
}
