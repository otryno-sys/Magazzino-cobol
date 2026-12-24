package com.janus.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Shared dark precision laboratory design tokens and view helpers for JANUS UI.
 */
object UiKit {
    val BG = Color.parseColor("#0B0F14")
    val SURFACE = Color.parseColor("#111821")
    val SURFACE_ALT = Color.parseColor("#17212E")
    val BORDER = Color.parseColor("#243242")
    val TEAL = Color.parseColor("#2DD4BF")
    val CYAN = Color.parseColor("#38BDF8")
    val OK = Color.parseColor("#22C55E")
    val WARN = Color.parseColor("#F59E0B")
    val DANGER = Color.parseColor("#EF4444")
    val TEXT = Color.parseColor("#E2E8F0")
    val MUTED = Color.parseColor("#8FA1B3")

    fun dp(ctx: Context, value: Int): Int =
        Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), ctx.resources.displayMetrics))

    fun box(ctx: Context, fill: Int, stroke: Int = BORDER, radiusDp: Int = 8, strokeDp: Int = 1): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(ctx, radiusDp).toFloat()
            setStroke(dp(ctx, strokeDp), stroke)
        }

    fun card(ctx: Context, stroke: Int = BORDER): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = box(ctx, SURFACE, stroke, 10, 1)
            setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(ctx, 10) }
        }

    fun label(ctx: Context, text: String, sizeSp: Float = 13f, color: Int = TEXT, bold: Boolean = false): TextView =
        TextView(ctx).apply {
            this.text = text
            setTextColor(color)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    fun sectionTitle(ctx: Context, text: String, topMarginDp: Int = 10): TextView =
        label(ctx, text.uppercase(), 11.5f, TEAL, true).apply {
            letterSpacing = 0.08f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(ctx, topMarginDp)
                bottomMargin = dp(ctx, 6)
            }
        }

    fun button(ctx: Context, text: String, bgColor: Int = SURFACE_ALT, textColor: Int = TEXT): Button =
        Button(ctx).apply {
            this.text = text
            isAllCaps = false
            setTextColor(textColor)
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            background = box(ctx, bgColor, if (bgColor == SURFACE_ALT) BORDER else bgColor, 8, 1)
            setPadding(dp(ctx, 12), dp(ctx, 8), dp(ctx, 12), dp(ctx, 8))
        }

    fun input(ctx: Context, hint: String, value: String = ""): EditText =
        EditText(ctx).apply {
            this.hint = hint
            setText(value)
            setHintTextColor(MUTED)
            setTextColor(TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            background = box(ctx, SURFACE_ALT, BORDER, 8, 1)
            setPadding(dp(ctx, 10), dp(ctx, 9), dp(ctx, 10), dp(ctx, 9))
        }

    fun divider(ctx: Context): View = View(ctx).apply {
        setBackgroundColor(BORDER)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 1))
    }

    fun badge(ctx: Context, text: String, color: Int): TextView =
        TextView(ctx).apply {
            this.text = text
            setTextColor(color)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            background = box(ctx, Color.argb(35, Color.red(color), Color.green(color), Color.blue(color)), color, 6, 1)
            setPadding(dp(ctx, 7), dp(ctx, 3), dp(ctx, 7), dp(ctx, 3))
        }
}
