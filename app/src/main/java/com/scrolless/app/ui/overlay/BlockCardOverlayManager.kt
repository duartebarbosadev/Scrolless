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
package com.scrolless.app.ui.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.toArgb
import com.scrolless.app.designsystem.theme.timerOverlayBackgroundColor
import javax.inject.Inject
import timber.log.Timber

/**
 * A message in the middle of the screen with optional buttons. It dims and blocks the rest of the
 * screen, and stays until a button is tapped or [hide] is called. Each injected instance shows its
 * own card.
 */
class BlockCardOverlayManager @Inject constructor() {

    /** A button on the card. Tapping it closes the card, then runs [onClick]. */
    class Button(@StringRes val textId: Int, val onClick: () -> Unit = {})

    private lateinit var serviceContext: Context

    /** The card while it is on screen. */
    internal var card: View? = null
        private set

    fun attachServiceContext(context: Context) {
        serviceContext = context
    }

    fun show(message: CharSequence, vararg buttons: Button) {
        if (!::serviceContext.isInitialized) {
            Timber.w("Block card requested before service context was attached")
            return
        }
        hide()

        val panel = LinearLayout(serviceContext).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(32), dp(24), dp(24))
            background = rounded(timerOverlayBackgroundColor.toArgb() or OPAQUE, 28)
            addView(text(message, 28f).apply { setPadding(0, 0, 0, dp(12)) })
            buttons.forEach { button ->
                addView(
                    text(serviceContext.getText(button.textId), 20f).apply {
                        typeface = Typeface.DEFAULT_BOLD
                        minHeight = dp(56)
                        background = rounded(BUTTON_COLOR, 28)
                        setOnClickListener {
                            hide()
                            button.onClick()
                        }
                    },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                        .apply { topMargin = dp(12) },
                )
            }
        }

        val screen = FrameLayout(serviceContext).apply {
            setBackgroundColor(DIM_COLOR)
            // Touches around the panel stop here instead of reaching the app behind.
            isClickable = true
            addView(
                panel,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
                    .apply { setMargins(dp(32), 0, dp(32), 0) },
            )
        }

        val layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )

        try {
            windowManager().addView(screen, layoutParams)
            card = screen
        } catch (e: Exception) {
            Timber.e(e, "Failed to show block card")
        }
    }

    fun hide() {
        val view = card ?: return
        card = null
        try {
            windowManager().removeView(view)
        } catch (e: Exception) {
            Timber.e(e, "Failed to remove block card")
        }
    }

    private fun windowManager() = serviceContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private fun text(value: CharSequence, sizeSp: Float) = TextView(serviceContext).apply {
        text = value
        textSize = sizeSp
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
    }

    private fun rounded(color: Int, radiusDp: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
    }

    private fun dp(value: Int): Int = (value * serviceContext.resources.displayMetrics.density).toInt()

    private companion object {
        const val OPAQUE = 0xFF000000.toInt()
        const val DIM_COLOR = 0xD9000000.toInt()
        const val BUTTON_COLOR = 0x33FFFFFF
    }
}
