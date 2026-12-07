package com.example.geocam

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class Tool { ARROW, PEN }

/** Показывает фото и даёт рисовать поверх него стрелки и линии от руки. */
class DrawView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private class Shape(val tool: Tool, val color: Int, val points: MutableList<PointF>)

    private var bitmap: Bitmap? = null
    private val shapes = mutableListOf<Shape>()
    private var current: Shape? = null

    private val toView = Matrix()
    private val toImage = Matrix()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    var tool: Tool = Tool.ARROW
    var color: Int = Color.RED

    fun setBitmap(b: Bitmap) {
        bitmap = b
        shapes.clear()
        current = null
        updateMatrix()
        invalidate()
    }

    fun undo() {
        if (shapes.isNotEmpty()) {
            shapes.removeAt(shapes.lastIndex)
            invalidate()
        }
    }

    /** Фото вместе с нарисованным, в исходном разрешении. */
    fun render(): Bitmap {
        val source = bitmap ?: throw IllegalStateException("Нет изображения")
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        shapes.forEach { drawShape(canvas, it) }
        return out
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateMatrix()
    }

    private fun updateMatrix() {
        val b = bitmap ?: return
        if (width == 0 || height == 0) return
        val scale = min(width.toFloat() / b.width, height.toFloat() / b.height)
        val dx = (width - b.width * scale) / 2f
        val dy = (height - b.height * scale) / 2f
        toView.reset()
        toView.postScale(scale, scale)
        toView.postTranslate(dx, dy)
        toView.invert(toImage)
    }

    private fun strokeWidth(): Float {
        val b = bitmap ?: return 4f
        return max(b.width, b.height) / 160f
    }

    override fun onDraw(canvas: Canvas) {
        val b = bitmap ?: return
        canvas.save()
        canvas.concat(toView)
        canvas.drawBitmap(b, 0f, 0f, null)
        shapes.forEach { drawShape(canvas, it) }
        current?.let { drawShape(canvas, it) }
        canvas.restore()
    }

    private fun drawShape(canvas: Canvas, shape: Shape) {
        val width = strokeWidth()
        paint.color = shape.color
        paint.strokeWidth = width
        paint.style = Paint.Style.STROKE

        when (shape.tool) {
            Tool.PEN -> {
                val first = shape.points.first()
                if (shape.points.size == 1) {
                    paint.style = Paint.Style.FILL
                    canvas.drawCircle(first.x, first.y, width / 2f, paint)
                } else {
                    val path = Path().apply {
                        moveTo(first.x, first.y)
                        shape.points.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    canvas.drawPath(path, paint)
                }
            }

            Tool.ARROW -> {
                if (shape.points.size < 2) return
                val a = shape.points.first()
                val b = shape.points.last()
                if (hypot(b.x - a.x, b.y - a.y) < width * 2) return
                canvas.drawLine(a.x, a.y, b.x, b.y, paint)

                val angle = atan2(b.y - a.y, b.x - a.x)
                val headLength = width * 5f
                val spread = 0.5f
                val head = Path().apply {
                    moveTo(b.x, b.y)
                    lineTo(b.x - headLength * cos(angle - spread), b.y - headLength * sin(angle - spread))
                    lineTo(b.x - headLength * cos(angle + spread), b.y - headLength * sin(angle + spread))
                    close()
                }
                paint.style = Paint.Style.FILL_AND_STROKE
                canvas.drawPath(head, paint)
                paint.style = Paint.Style.STROKE
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (bitmap == null) return false
        val p = floatArrayOf(event.x, event.y)
        toImage.mapPoints(p)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val points = mutableListOf(PointF(p[0], p[1]))
                if (tool == Tool.ARROW) points.add(PointF(p[0], p[1]))
                current = Shape(tool, color, points)
            }

            MotionEvent.ACTION_MOVE -> current?.let {
                if (it.tool == Tool.ARROW) it.points[1].set(p[0], p[1]) else it.points.add(PointF(p[0], p[1]))
                invalidate()
            }

            MotionEvent.ACTION_UP -> {
                current?.let {
                    if (it.tool == Tool.ARROW) it.points[1].set(p[0], p[1])
                    shapes.add(it)
                }
                current = null
                invalidate()
            }

            MotionEvent.ACTION_CANCEL -> {
                current = null
                invalidate()
            }
        }
        return true
    }
}
