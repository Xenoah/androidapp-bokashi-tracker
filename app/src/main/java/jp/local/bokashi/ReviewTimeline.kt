package jp.local.bokashi

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.max

/** Gaps occupy their actual presentation time, including variable-rate and trimmed videos. */
internal class ReviewTimeline(
    ctx: Context,
    private val clip: ClipInfo,
    private val ranges: List<IntRange>,
    private val selectedFrame: Int,
    private val jump: (Int) -> Unit,
) : View(ctx) {
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val density = resources.displayMetrics.density
    private val origin = clip.times.first()
    private val end = max(clip.durationUs, clip.times.last() + 1)

    private fun x(time: Long) = (width * ((time - origin).toDouble() / (end - origin))).toFloat()

    private fun endOf(range: IntRange) = clip.times.getOrNull(range.last + 1) ?: end

    private var down = 0f
    private var tapped: Int? = null

    init {
        isClickable = true
        isFocusable = true
        contentDescription = "要確認のタイムライン　${ranges.size}区間。区間の一覧からも選べます"
    }

    override fun onDraw(c: Canvas) {
        val y = height / 2f
        pen.color = Color.rgb(208, 215, 206)
        c.drawRoundRect(
            0f,
            y - 4 * density,
            width.toFloat(),
            y + 4 * density,
            4 * density,
            4 * density,
            pen,
        )
        pen.color = Color.rgb(162, 65, 34)
        for (r in ranges) {
            val left = x(clip.times[r.first])
            c.drawRect(
                left,
                y - 6 * density,
                max(left + 2 * density, x(endOf(r))),
                y + 6 * density,
                pen,
            )
        }
        pen.color = Color.rgb(36, 49, 47)
        val here = x(clip.times[selectedFrame])
        c.drawRect(
            here - 1.5f * density,
            y - 10 * density,
            here + 1.5f * density,
            y + 10 * density,
            pen,
        )
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                down = event.x
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (abs(event.x - down) < 12 * density) {
                    val pos = event.x.coerceIn(0f, width.toFloat())
                    val range =
                        ranges.firstOrNull { pos >= x(clip.times[it.first]) && pos <= x(endOf(it)) }
                            ?: ranges
                                .minByOrNull { abs(x(clip.times[it.first]) - pos) }
                                ?.takeIf { abs(x(clip.times[it.first]) - pos) < 8 * density }
                    val time = origin + ((end - origin) * (pos / width).toDouble()).toLong()
                    val found = clip.times.binarySearch(time)
                    tapped =
                        range?.first
                            ?: (if (found >= 0) found else -found - 2).coerceIn(clip.times.indices)
                    performClick()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        jump(tapped ?: (ranges.firstOrNull { it.first > selectedFrame } ?: ranges.first()).first)
        tapped = null
        return true
    }
}
