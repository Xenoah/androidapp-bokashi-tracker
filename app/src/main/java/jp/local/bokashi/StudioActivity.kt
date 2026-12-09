package jp.local.bokashi

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import kotlin.math.roundToInt

open class StudioActivity : Activity() {
    protected val paper = Color.rgb(247, 244, 237)
    protected val ink = Color.rgb(36, 49, 47)
    protected val muted = Color.rgb(82, 96, 90)
    protected val rust = Color.rgb(162, 65, 34)
    protected lateinit var column: LinearLayout

    protected fun dp(x: Int) = (resources.displayMetrics.density * x).roundToInt()

    protected fun backdrop(color: Int, radius: Int) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    protected fun text(value: String, size: Int, color: Int = ink, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(color)
            if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            includeFontPadding = false
        }

    protected fun button(label: String, primary: Boolean = false, action: () -> Unit) =
        Button(this).apply {
            text = label
            textSize = 15f
            isAllCaps = false
            minHeight = dp(48)
            minimumHeight = dp(48)
            setTextColor(if (primary) Color.WHITE else ink)
            background = backdrop(if (primary) rust else Color.rgb(228, 231, 220), 14)
            setOnClickListener { action() }
        }

    protected fun row() =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

    protected fun add(view: View, height: Int = -2, top: Int = 0) {
        column.addView(
            view,
            LinearLayout.LayoutParams(-1, if (height < 0) height else dp(height)).apply {
                topMargin = dp(top)
            },
        )
    }

    protected fun page(title: String) {
        val scroll =
            ScrollView(this).apply {
                setBackgroundColor(paper)
                isFillViewport = true
            }
        scroll.setOnApplyWindowInsetsListener { v, insets ->
            @Suppress("DEPRECATION")
            if (android.os.Build.VERSION.SDK_INT >= 35)
                v.setPadding(
                    insets.systemWindowInsetLeft,
                    insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight,
                    insets.systemWindowInsetBottom,
                )
            insets
        }
        column =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(14), dp(20), dp(28))
            }
        scroll.addView(column)
        setContentView(scroll)
        val bar = row()
        bar.addView(
            ImageView(this).apply { setImageResource(jp.local.bokashi.R.mipmap.ic_launcher) },
            dp(29),
            dp(29),
        )
        bar.addView(
            text("ぼかし手帖", 19, ink, true).apply { setPadding(dp(10), 0, 0, 0) },
            LinearLayout.LayoutParams(0, -2, 1f),
        )
        bar.addView(text(title, 13, muted))
        add(bar, 42)
    }
}
