package com.swayink.studio.desktop

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.swayink.studio.templates.DrawingTemplate
import com.swayink.studio.templates.TemplateOp
import java.awt.BasicStroke
import java.awt.Color
import java.awt.RenderingHints
import java.awt.geom.Arc2D
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.geom.QuadCurve2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

object DesktopTemplateRenderer {
    fun renderToBufferedImage(
        ops: List<TemplateOp>,
        sourceWidth: Int = 1024,
        sourceHeight: Int = 1024,
        targetWidth: Int = 1024,
        targetHeight: Int = 1024,
        whiteBackground: Boolean = false
    ): BufferedImage {
        val w = targetWidth.coerceAtLeast(16)
        val h = targetHeight.coerceAtLeast(16)
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
            if (whiteBackground) {
                g.color = Color.WHITE
                g.fillRect(0, 0, w, h)
            }
            val sx = w.toDouble() / sourceWidth.toDouble().coerceAtLeast(1.0)
            val sy = h.toDouble() / sourceHeight.toDouble().coerceAtLeast(1.0)
            g.scale(sx, sy)

            val dashPattern = floatArrayOf(14f, 10f)
            for (op in ops) {
                val sw = op.strokeWidth.coerceAtLeast(1f)
                g.stroke = if (op.dashed) {
                    BasicStroke(sw, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10f, dashPattern, 0f)
                } else {
                    BasicStroke(sw, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                }
                val strokeColor = Color(op.colorArgb, true)
                val fillColor = op.fillArgb?.let { Color(it, true) }

                when (op) {
                    is TemplateOp.Line -> {
                        g.color = strokeColor
                        g.drawLine(op.x1.toInt(), op.y1.toInt(), op.x2.toInt(), op.y2.toInt())
                    }
                    is TemplateOp.Circle -> {
                        val shape = Ellipse2D.Float(op.cx - op.r, op.cy - op.r, op.r * 2f, op.r * 2f)
                        if (fillColor != null) {
                            g.color = fillColor
                            g.fill(shape)
                        }
                        g.color = strokeColor
                        g.draw(shape)
                    }
                    is TemplateOp.Ellipse -> {
                        val shape = Ellipse2D.Float(op.cx - op.rx, op.cy - op.ry, op.rx * 2f, op.ry * 2f)
                        if (fillColor != null) {
                            g.color = fillColor
                            g.fill(shape)
                        }
                        g.color = strokeColor
                        g.draw(shape)
                    }
                    is TemplateOp.Rect -> {
                        val shape = RoundRectangle2D.Float(op.x, op.y, op.w, op.h, op.cornerRadius * 2f, op.cornerRadius * 2f)
                        if (fillColor != null) {
                            g.color = fillColor
                            g.fill(shape)
                        }
                        g.color = strokeColor
                        g.draw(shape)
                    }
                    is TemplateOp.Arc -> {
                        // AWT Arc2D uses CCW degrees starting at 3 o'clock, inverted vs Android/Canvas CW degrees
                        val shape = Arc2D.Float(
                            op.cx - op.rx,
                            op.cy - op.ry,
                            op.rx * 2f,
                            op.ry * 2f,
                            -op.startAngleDeg,
                            -op.sweepAngleDeg,
                            Arc2D.OPEN
                        )
                        g.color = strokeColor
                        g.draw(shape)
                    }
                    is TemplateOp.Polyline -> {
                        if (op.points.size >= 2) {
                            val path = Path2D.Float()
                            path.moveTo(op.points[0].first, op.points[0].second)
                            for (i in 1 until op.points.size) {
                                path.lineTo(op.points[i].first, op.points[i].second)
                            }
                            if (op.closed) path.closePath()
                            if (fillColor != null && op.closed) {
                                g.color = fillColor
                                g.fill(path)
                            }
                            g.color = strokeColor
                            g.draw(path)
                        }
                    }
                    is TemplateOp.Quad -> {
                        val shape = QuadCurve2D.Float(op.x1, op.y1, op.cx, op.cy, op.x2, op.y2)
                        g.color = strokeColor
                        g.draw(shape)
                    }
                }
            }
        } finally {
            g.dispose()
        }
        return img
    }

    fun renderThumbnail(template: DrawingTemplate, size: Int = 220): ImageBitmap {
        return renderToBufferedImage(
            ops = template.buildOps(),
            sourceWidth = template.canvasWidth,
            sourceHeight = template.canvasHeight,
            targetWidth = size,
            targetHeight = size,
            whiteBackground = true
        ).toComposeImageBitmap()
    }

    fun renderTemplatePngBytes(template: DrawingTemplate, width: Int = 1024, height: Int = 1024): ByteArray {
        val img = renderToBufferedImage(
            ops = template.buildOps(),
            sourceWidth = template.canvasWidth,
            sourceHeight = template.canvasHeight,
            targetWidth = width,
            targetHeight = height,
            whiteBackground = false
        )
        return ByteArrayOutputStream().use { bos ->
            ImageIO.write(img, "png", bos)
            bos.toByteArray()
        }
    }
}
