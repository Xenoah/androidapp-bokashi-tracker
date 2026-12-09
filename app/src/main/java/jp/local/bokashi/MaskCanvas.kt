package jp.local.bokashi

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

class MaskCanvas(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private val viewport = RectF()
    private val outlineRect = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    var source: Bitmap? = null
        set(value) {
            field = value
            refresh()
        }

    var strength = 5
        set(value) {
            field = value
            refresh()
        }

    var boxes = listOf<Box>()
        set(value) {
            field = value
            refresh()
        }

    var selected = -1
        set(value) {
            field = value
            invalidate()
        }

    var showOriginal = false
        set(value) {
            field = value
            invalidate()
        }

    var newBoxOnly = false
    var editable = true
    var onEdit: (List<Box>, Int) -> Unit = { _, _ -> }
    private var rendered: Bitmap? = null
    private var draft: Box? = null
    private var startX = 0f
    private var startY = 0f
    private var gesture = -1
    private var touched = emptyList<Int>()
    private var resize = false
    private var moved = false

    private fun refresh() {
        val previous = rendered
        rendered =
            source?.let { if (boxes.isEmpty()) null else Pictures.render(it, boxes, strength) }
        previous?.recycle()
        invalidate()
    }

    fun dispose() {
        source = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.rgb(34, 45, 44))
        val b = source ?: return
        val scale = min(width.toFloat() / b.width, height.toFloat() / b.height)
        val left = (width - b.width * scale) / 2
        val top = (height - b.height * scale) / 2
        viewport.set(left, top, width - left, height - top)
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        paint.isFilterBitmap = true
        canvas.drawBitmap(if (showOriginal) b else rendered ?: b, null, viewport, paint)
        if (!editable) return
        fun outline(box: Box, active: Boolean) {
            val r = outlineRect
            r.set(
                viewport.left + box.left * viewport.width(),
                viewport.top + box.top * viewport.height(),
                viewport.left + box.right * viewport.width(),
                viewport.top + box.bottom * viewport.height(),
            )
            paint.style = Paint.Style.STROKE
            paint.color = Color.rgb(27, 40, 39)
            paint.strokeWidth = 4 * d
            canvas.drawRect(r, paint)
            paint.color = if (active) Color.rgb(255, 200, 132) else Color.WHITE
            paint.strokeWidth = 2 * d
            canvas.drawRect(r, paint)
            paint.style = Paint.Style.FILL
            if (active) canvas.drawCircle(r.right, r.bottom, 5 * d, paint)
        }
        for ((i, box) in boxes.withIndex()) {
            if (i != selected && (draft == null || i != gesture)) outline(box, false)
        }
        if (draft == null || selected != gesture)
            boxes.getOrNull(selected)?.let { outline(it, true) }
        draft?.let { outline(it, true) }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!editable || source == null || viewport.isEmpty) return false
        val x = ((event.x - viewport.left) / viewport.width()).coerceIn(0f, 1f)
        val y = ((event.y - viewport.top) / viewport.height()).coerceIn(0f, 1f)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!viewport.contains(event.x, event.y)) return false
                parent.requestDisallowInterceptTouchEvent(true)
                startX = x
                startY = y
                moved = false
                val current = boxes.getOrNull(selected)
                resize =
                    current != null &&
                        abs(x - current.right) * viewport.width() < 22 * d &&
                        abs(y - current.bottom) * viewport.height() < 22 * d &&
                        x >= current.right - current.width / 3 &&
                        y >= current.bottom - current.height / 3
                touched =
                    boxes.indices
                        .filter { boxes[it].contains(x, y) }
                        .sortedWith(
                            compareBy<Int> { boxes[it].width * boxes[it].height }
                                .thenByDescending { it }
                        )
                // Drag the active box. A tap can cycle to a face nested inside the person's mask.
                gesture =
                    if (newBoxOnly) -1 else if (resize || selected in touched) selected else touched.firstOrNull() ?: -1
                return true
            }
            MotionEvent.ACTION_MOVE,
            MotionEvent.ACTION_UP -> {
                if (
                    hypot((x - startX) * viewport.width(), (y - startY) * viewport.height()) > 4 * d
                )
                    moved = true
                val existing = boxes.getOrNull(gesture)
                draft =
                    when {
                        !moved -> null
                        existing == null -> Box.between(startX, startY, x, y)
                        resize ->
                            Box.between(
                                existing.left,
                                existing.top,
                                max(x, existing.left + 0.006f),
                                max(y, existing.top + 0.006f),
                            )
                        else -> existing.move(x - startX, y - startY)
                    }
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    val next = boxes.toMutableList()
                    var index =
                        if (!newBoxOnly && !moved && touched.isNotEmpty()) {
                            val current = touched.indexOf(selected)
                            touched[(current + 1) % touched.size]
                        } else gesture
                    val finalBox =
                        draft
                            ?: if (!moved && existing == null)
                                Box.between(x - .065f, y - .065f, x + .065f, y + .065f)
                            else null
                    if (finalBox != null) {
                        if (existing == null) {
                            next.add(finalBox)
                            index = next.lastIndex
                        } else next[gesture] = finalBox
                    }
                    draft = null
                    gesture = -1
                    parent.requestDisallowInterceptTouchEvent(false)
                    if (!moved) performClick()
                    onEdit(next, index)
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                draft = null
                gesture = -1
                parent.requestDisallowInterceptTouchEvent(false)
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
