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

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.scrolless.app.designsystem.theme.ScrollessTheme
import com.scrolless.app.designsystem.tooling.DevicePreviews
import com.scrolless.app.feature.home.BackgroundRestrictionOem
import com.scrolless.app.feature.home.R
import com.scrolless.app.feature.home.hasPendingBackgroundSteps
import com.scrolless.app.feature.home.openActivityAccessibilitySettings
import timber.log.Timber

/**
 * Shown when the accessibility service is enabled in settings but the system is no longer bound to
 * it, which typically means an OEM battery manager killed the app process. [wasForceStopped] is the
 * variant for a force-stop, which turns the service off instead. Once [isServiceEnabled] again, it
 * needs the same off and on toggle as any stopped service.
 */
@Composable
fun ServiceNotRunningBottomSheet(wasForceStopped: Boolean, isServiceEnabled: Boolean, onRestartClick: () -> Unit, onDismiss: () -> Unit) {
    ExpandedModalBottomSheet(
        onDismissRequest = {
            Timber.d("ServiceNotRunning: dismiss")
            onDismiss()
        },
    ) {
        ServiceNotRunningContent(
            oem = remember { BackgroundRestrictionOem.current() },
            // Kept while the user restarts the service, when the sheet type moves on.
            wasForceStopped = rememberSaveable { wasForceStopped } && !isServiceEnabled,
            onRestartClick = onRestartClick,
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun ServiceNotRunningContent(
    oem: BackgroundRestrictionOem?,
    wasForceStopped: Boolean,
    onRestartClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val isIgnoringBatteryOptimizations = rememberIsIgnoringBatteryOptimizations()
    val isAutostartAllowed = rememberIsAutostartAllowed(oem)
    // Skip the background steps when all they would show is a checkmark.
    val showGuidance = oem.hasPendingBackgroundSteps(isIgnoringBatteryOptimizations, isAutostartAllowed)

    GuidanceSheetContent(
        title = stringResource(R.string.service_not_running_title),
        description = stringResource(
            if (wasForceStopped) R.string.service_force_stopped_description else R.string.service_not_running_description,
        ),
    ) {
        BackgroundGuidanceCard {
            GuidanceAction(
                label = stringResource(
                    if (wasForceStopped) R.string.service_force_stopped_step_restart else R.string.service_not_running_step_restart,
                ),
                actionLabel = stringResource(R.string.background_open_button),
                primary = true,
                onClick = {
                    Timber.i("ServiceNotRunning: open accessibility settings")
                    onRestartClick()
                    context.openActivityAccessibilitySettings()
                },
            )
            if (showGuidance) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                BackgroundGuidanceSteps(
                    oem = oem,
                    isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
                    isAutostartAllowed = isAutostartAllowed,
                )
            }
        }
        // Only Xiaomi is known to force-stop apps when recent apps are cleared, and the steps are Xiaomi's own.
        // The lock can't be read, so it is a tip rather than a step with a checkmark.
        if (wasForceStopped && oem == BackgroundRestrictionOem.Xiaomi) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.service_force_stopped_lock_tip),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        TextButton(onClick = onDismiss) {
            Text(text = stringResource(R.string.close))
        }
    }
}

@DevicePreviews
@Composable
private fun ServiceNotRunningContentPreview() {
    ScrollessTheme(darkTheme = true) {
        ServiceNotRunningContent(oem = BackgroundRestrictionOem.Xiaomi, wasForceStopped = false, onRestartClick = {}, onDismiss = {})
    }
}

@DevicePreviews
@Composable
private fun ServiceForceStoppedContentPreview() {
    ScrollessTheme(darkTheme = true) {
        ServiceNotRunningContent(oem = BackgroundRestrictionOem.Xiaomi, wasForceStopped = true, onRestartClick = {}, onDismiss = {})
    }
}
