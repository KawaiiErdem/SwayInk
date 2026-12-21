package com.swayink.studio.ui.templates

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.swayink.studio.templates.DrawingTemplate
import com.swayink.studio.templates.TemplateOp
import java.io.ByteArrayOutputStream

object TemplateVectorRenderer {
    private val dashEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)

    fun renderToBitmap(
        ops: List<TemplateOp>,
        sourceWidth: Int = 1024,
        sourceHeight: Int = 1024,
        targetWidth: Int = 1024,
        targetHeight: Int = 1024,
        backgroundColor: Int = Color.TRANSPARENT
    ): Bitmap {
        val w = targetWidth.coerceAtLeast(16)
        val h = targetHeight.coerceAtLeast(16)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        if (backgroundColor != Color.TRANSPARENT) {
            canvas.drawColor(backgroundColor)
        }
        val sx = w.toFloat() / sourceWidth.toFloat().coerceAtLeast(1f)
        val sy = h.toFloat() / sourceHeight.toFloat().coerceAtLeast(1f)
        canvas.save()
        canvas.scale(sx, sy)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        val path = Path()
        val rect = RectF()

        for (op in ops) {
            strokePaint.color = op.colorArgb
            strokePaint.strokeWidth = op.strokeWidth.coerceAtLeast(1f)
            strokePaint.pathEffect = if (op.dashed) dashEffect else null
            val fill = op.fillArgb
            if (fill != null) {
                fillPaint.color = fill
            }

            when (op) {
                is TemplateOp.Line -> {
                    canvas.drawLine(op.x1, op.y1, op.x2, op.y2, strokePaint)
                }
                is TemplateOp.Circle -> {
                    if (fill != null) canvas.drawCircle(op.cx, op.cy, op.r, fillPaint)
                    canvas.drawCircle(op.cx, op.cy, op.r, strokePaint)
                }
                is TemplateOp.Ellipse -> {
                    rect.set(op.cx - op.rx, op.cy - op.ry, op.cx + op.rx, op.cy + op.ry)
                    if (fill != null) canvas.drawOval(rect, fillPaint)
                    canvas.drawOval(rect, strokePaint)
                }
                is TemplateOp.Rect -> {
                    rect.set(op.x, op.y, op.x + op.w, op.y + op.h)
                    if (op.cornerRadius > 0f) {
                        if (fill != null) canvas.drawRoundRect(rect, op.cornerRadius, op.cornerRadius, fillPaint)
                        canvas.drawRoundRect(rect, op.cornerRadius, op.cornerRadius, strokePaint)
                    } else {
                        if (fill != null) canvas.drawRect(rect, fillPaint)
                        canvas.drawRect(rect, strokePaint)
                    }
                }
                is TemplateOp.Arc -> {
                    rect.set(op.cx - op.rx, op.cy - op.ry, op.cx + op.rx, op.cy + op.ry)
                    canvas.drawArc(rect, op.startAngleDeg, op.sweepAngleDeg, false, strokePaint)
                }
                is TemplateOp.Polyline -> {
                    if (op.points.size >= 2) {
                        path.reset()
                        path.moveTo(op.points[0].first, op.points[0].second)
                        for (i in 1 until op.points.size) {
                            path.lineTo(op.points[i].first, op.points[i].second)
                        }
                        if (op.closed) path.close()
                        if (fill != null && op.closed) canvas.drawPath(path, fillPaint)
                        canvas.drawPath(path, strokePaint)
                    }
                }
                is TemplateOp.Quad -> {
                    path.reset()
                    path.moveTo(op.x1, op.y1)
                    path.quadTo(op.cx, op.cy, op.x2, op.y2)
                    canvas.drawPath(path, strokePaint)
                }
            }
        }
        canvas.restore()
        return bmp
    }

    fun renderTemplatePngBytes(template: DrawingTemplate, width: Int = 1024, height: Int = 1024): ByteArray {
        val bmp = renderToBitmap(
            ops = template.buildOps(),
            sourceWidth = template.canvasWidth,
            sourceHeight = template.canvasHeight,
            targetWidth = width,
            targetHeight = height,
            backgroundColor = Color.TRANSPARENT
        )
        return try {
            ByteArrayOutputStream().use { bos ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, bos)
                bos.toByteArray()
            }
        } finally {
            bmp.recycle()
        }
    }
}
