package com.yilai.minios.recovery

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The look of the two screens that have to work when nothing else does.
 *
 * Every value is written here and in no resource file the shell also reads, every view is a
 * framework view, and no image is decoded. A drawable that fails to inflate or a theme attribute
 * that only exists in the newest Compose runtime would put a blank screen in front of a user who
 * is already having a bad day.
 */
internal class RecoverySkin(private val activity: Activity) {

    val night: Boolean =
        activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES

    val background: Int = if (night) 0xFF0B0B0C.toInt() else 0xFFF7F7F5.toInt()
    val cardFill: Int = if (night) 0xFF16171A.toInt() else 0xFFFFFFFF.toInt()
    val hairline: Int = if (night) 0xFF26272B.toInt() else 0xFFE2E2DE.toInt()
    val primaryText: Int = if (night) 0xFFF5F5F3.toInt() else 0xFF17181A.toInt()
    val secondaryText: Int = if (night) 0xFF9A9CA3.toInt() else 0xFF6C6E74.toInt()
    val fadedText: Int = if (night) 0xFF5E6067.toInt() else 0xFFA8A9AE.toInt()
    val accent: Int = if (night) 0xFFF5F5F3.toInt() else 0xFF17181A.toInt()
    val onAccent: Int = if (night) 0xFF111214.toInt() else 0xFFFFFFFF.toInt()

    fun dp(value: Int): Int = (value * activity.resources.displayMetrics.density).toInt()

    /** Status bar and cutout, so nothing this screen owns can end up under the clock. */
    fun topInset(): Int = runCatching {
        val root = activity.window.decorView
        val insets = root.rootWindowInsets
        insets?.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())?.top ?: 0
    }.getOrDefault(0)

    fun bottomInset(): Int = runCatching {
        val root = activity.window.decorView
        root.rootWindowInsets?.getInsets(android.view.WindowInsets.Type.systemBars())?.bottom ?: 0
    }.getOrDefault(0)

    fun heading(value: String): TextView = text(value, 30f, weight = Typeface.BOLD).apply {
        setLineSpacing(dp(2).toFloat(), 1f)
    }

    fun body(value: String): TextView = text(value, 15f).apply {
        setLineSpacing(dp(5).toFloat(), 1f)
    }

    fun caption(value: String): TextView = text(value, 12.5f, color = secondaryText).apply {
        setLineSpacing(dp(3).toFloat(), 1f)
    }

    fun overline(value: String): TextView = text(value, 11f, color = secondaryText, weight = Typeface.BOLD).apply {
        letterSpacing = 0.14f
        text = value.uppercase()
    }

    fun label(value: String): TextView = text(value, 13f, weight = Typeface.BOLD)

    fun mono(value: String): TextView = text(value, 12.5f, color = secondaryText).apply {
        typeface = Typeface.MONOSPACE
        setLineSpacing(dp(3).toFloat(), 1f)
    }

    fun text(
        value: String,
        sizeSp: Float,
        color: Int = primaryText,
        weight: Int = Typeface.NORMAL,
    ): TextView = TextView(activity).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(color)
        setTypeface(Typeface.create(Typeface.DEFAULT, weight))
        includeFontPadding = false
    }

    /** A filled button: the one action the screen actually recommends. */
    fun primaryButton(label: String, onClick: () -> Unit): TextView =
        button(label, filled = true, onClick = onClick)

    /** An outlined button: real, but not the recommendation. */
    fun secondaryButton(label: String, onClick: () -> Unit): TextView =
        button(label, filled = false, onClick = onClick)

    fun textButton(label: String, onClick: () -> Unit): TextView = text(label, 13.5f, color = secondaryText, weight = Typeface.BOLD).apply {
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(14), dp(12), dp(14))
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    private fun button(label: String, filled: Boolean, onClick: () -> Unit): TextView =
        text(label, 15f, color = if (filled) onAccent else primaryText, weight = Typeface.BOLD).apply {
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(17), dp(18), dp(17))
            background = rounded(
                fill = if (filled) accent else Color.TRANSPARENT,
                stroke = if (filled) 0 else hairline,
            )
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    /** A section that groups the crash text, so the screen reads as a report instead of a dump. */
    fun card(content: View, padding: Int = 16): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(fill = cardFill, stroke = hairline, radius = 18)
        setPadding(dp(padding), dp(padding), dp(padding), dp(padding))
        addView(content)
    }

    fun row(vararg children: View, weight: Boolean = false): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        children.forEach { child ->
            addView(
                child,
                LinearLayout.LayoutParams(
                    if (weight) 0 else ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { if (weight) this.weight = 1f }
            )
        }
    }

    /** A one pixel rule, drawn rather than inflated. */
    fun rule(): View = View(activity).apply {
        setBackgroundColor(hairline)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
    }

    fun spacer(heightDp: Int): View = View(activity).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp))
    }

    fun rounded(fill: Int, stroke: Int = 0, radius: Int = 26, width: Int = 1): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radius).toFloat()
            setColor(fill)
            if (stroke != 0) setStroke(dp(width).coerceAtLeast(1), stroke)
        }

    /** Margins for a child of the column. */
    fun margin(view: View, top: Int = 0, bottom: Int = 0, left: Int = 0, right: Int = 0): View {
        // Keep a height the view already asked for. A bare View with WRAP_CONTENT inside a
        // LinearLayout measures to the whole remaining space (View.getDefaultSize answers AT_MOST
        // with the full size), so overwriting the divider's 1dp turned it into a full-screen block
        // that pushed every section of the recovery environment off the bottom.
        val height = (view.layoutParams as? LinearLayout.LayoutParams)?.height
            ?: ViewGroup.LayoutParams.WRAP_CONTENT
        view.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            height
        ).apply {
            topMargin = dp(top)
            bottomMargin = dp(bottom)
            marginStart = dp(left)
            marginEnd = dp(right)
        }
        return view
    }
}