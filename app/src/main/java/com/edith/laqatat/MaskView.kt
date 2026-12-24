package com.edith.laqatat

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/**
 * Draws the AR masks with the plain Android canvas. The landmarks are already in
 * preview coordinates, so a mask is just shapes placed on the face, rotated with
 * the head and scaled with its distance from the camera.
 */
class MaskView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    @Volatile
    var face: FaceFrame = FaceFrame.EMPTY

    @Volatile
    var maskKind: MaskKind = MaskKind.NONE

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }
    private val path = Path()
    private val rect = RectF()

    fun publish(frame: FaceFrame, kind: MaskKind) {
        face = frame
        maskKind = kind
        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val f = face
        val kind = maskKind
        if (!f.hasFace || kind == MaskKind.NONE) return

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val faceW = f.rx * 2f * w
        val faceH = f.ry * 2f * h
        val cx = f.cx * w
        val cy = f.cy * h
        val rollDeg = Math.toDegrees(f.roll.toDouble()).toFloat()

        canvas.save()
        canvas.rotate(rollDeg, cx, cy)
        when (kind) {
            MaskKind.DOG -> drawDog(canvas, f, cx, cy, faceW, faceH, w, h)
            MaskKind.GLASSES -> drawGlasses(canvas, f, faceW, w, h)
            MaskKind.CROWN -> drawCrown(canvas, cx, cy, faceW, faceH)
            MaskKind.HEARTS -> drawHearts(canvas, f, cx, cy, faceW, faceH)
            MaskKind.FIRE -> drawFire(canvas, f, cx, cy, faceW, faceH)
            MaskKind.NONE -> Unit
        }
        canvas.restore()
    }

    private fun drawDog(
        canvas: Canvas, f: FaceFrame, cx: Float, cy: Float,
        faceW: Float, faceH: Float, w: Float, h: Float
    ) {
        val earW = faceW * 0.46f
        val earH = faceH * 0.62f
        val topY = cy - faceH * 0.52f
        fill.color = Color.parseColor("#8B5A2B")
        rect.set(cx - faceW * 0.62f - earW / 2f, topY - earH, cx - faceW * 0.62f + earW / 2f, topY)
        canvas.drawOval(rect, fill)
        rect.set(cx + faceW * 0.62f - earW / 2f, topY - earH, cx + faceW * 0.62f + earW / 2f, topY)
        canvas.drawOval(rect, fill)

        fill.color = Color.parseColor("#F7C7A3")
        rect.set(cx - faceW * 0.60f - earW * 0.28f, topY - earH * 0.72f, cx - faceW * 0.60f + earW * 0.28f, topY - earH * 0.10f)
        canvas.drawOval(rect, fill)
        rect.set(cx + faceW * 0.60f - earW * 0.28f, topY - earH * 0.72f, cx + faceW * 0.60f + earW * 0.28f, topY - earH * 0.10f)
        canvas.drawOval(rect, fill)

        val noseX = f.x(1) * w
        val noseY = f.y(1) * h
        val nr = faceW * 0.13f
        fill.color = Color.parseColor("#1A1A1A")
        rect.set(noseX - nr, noseY - nr * 0.8f, noseX + nr, noseY + nr * 0.8f)
        canvas.drawOval(rect, fill)

        fill.color = Color.parseColor("#FF7BA9")
        val tongueTop = f.y(13) * h + faceH * 0.02f
        rect.set(noseX - nr * 0.5f, tongueTop, noseX + nr * 0.5f, tongueTop + faceH * 0.18f)
        canvas.drawRoundRect(rect, nr * 0.5f, nr * 0.5f, fill)
    }

    private fun drawGlasses(canvas: Canvas, f: FaceFrame, faceW: Float, w: Float, h: Float) {
        val ex1 = f.eyeLx * w
        val ey1 = f.eyeLy * h
        val ex2 = f.eyeRx * w
        val ey2 = f.eyeRy * h
        val lens = faceW * 0.26f
        fill.color = Color.parseColor("#22000000")
        stroke.color = Color.parseColor("#111111")
        stroke.strokeWidth = faceW * 0.055f
        rect.set(ex1 - lens, ey1 - lens * 0.75f, ex1 + lens, ey1 + lens * 0.75f)
        canvas.drawRoundRect(rect, lens * 0.35f, lens * 0.35f, fill)
        canvas.drawRoundRect(rect, lens * 0.35f, lens * 0.35f, stroke)
        rect.set(ex2 - lens, ey2 - lens * 0.75f, ex2 + lens, ey2 + lens * 0.75f)
        canvas.drawRoundRect(rect, lens * 0.35f, lens * 0.35f, fill)
        canvas.drawRoundRect(rect, lens * 0.35f, lens * 0.35f, stroke)
        canvas.drawLine(ex1 + lens, ey1, ex2 - lens, ey2, stroke)
    }

    private fun drawCrown(canvas: Canvas, cx: Float, cy: Float, faceW: Float, faceH: Float) {
        val halfW = faceW * 0.55f
        val baseY = cy - faceH * 0.55f
        val tipH = faceH * 0.38f
        val spikes = 4
        path.reset()
        path.moveTo(cx - halfW, baseY)
        for (i in 0 until spikes) {
            val x0 = cx - halfW + (2f * halfW / spikes) * i
            val x1 = x0 + halfW / spikes
            path.lineTo(x1, baseY - tipH)
            path.lineTo(x0 + 2f * halfW / spikes, baseY)
        }
        path.lineTo(cx + halfW, baseY)
        path.lineTo(cx + halfW, baseY + faceH * 0.10f)
        path.lineTo(cx - halfW, baseY + faceH * 0.10f)
        path.close()
        fill.color = Color.parseColor("#FFD400")
        canvas.drawPath(path, fill)
        fill.color = Color.parseColor("#FF3B30")
        canvas.drawCircle(cx, baseY + faceH * 0.02f, faceW * 0.06f, fill)
    }

    private fun drawHearts(
        canvas: Canvas, f: FaceFrame, cx: Float, cy: Float, faceW: Float, faceH: Float
    ) {
        val smile = (f.blend("mouthSmileLeft") + f.blend("mouthSmileRight")) / 2f
        val base = faceW * (0.10f + 0.10f * smile)
        val topY = cy - faceH * 0.62f
        val colors = intArrayOf(
            Color.parseColor("#FF4D6D"),
            Color.parseColor("#FF8FA3"),
            Color.parseColor("#FF2D55")
        )
        for (i in 0 until 5) {
            val t = i / 4f
            val x = cx - faceW * 0.5f + faceW * t
            val y = topY - (faceH * 0.12f) * sin((t * 3.14f)).toFloat()
            val s = base * (0.7f + 0.5f * sin((t * 6.28f + 1f)).toFloat())
            fill.color = colors[i % colors.size]
            drawHeart(canvas, x, y, s)
        }
    }

    private fun drawHeart(canvas: Canvas, x: Float, y: Float, s: Float) {
        path.reset()
        path.moveTo(x, y + s * 0.75f)
        path.cubicTo(x - s * 1.4f, y - s * 0.35f, x - s * 0.35f, y - s * 1.15f, x, y - s * 0.35f)
        path.cubicTo(x + s * 0.35f, y - s * 1.15f, x + s * 1.4f, y - s * 0.35f, x, y + s * 0.75f)
        path.close()
        canvas.drawPath(path, fill)
    }

    private fun drawFire(
        canvas: Canvas, f: FaceFrame, cx: Float, cy: Float, faceW: Float, faceH: Float
    ) {
        val open = f.blend("jawOpen")
        val strength = 0.5f + open * 1.5f
        val baseY = cy - faceH * 0.58f
        val colors = intArrayOf(
            Color.parseColor("#FF3B30"),
            Color.parseColor("#FF9500"),
            Color.parseColor("#FFD60A")
        )
        for (i in 0 until 5) {
            val t = (i - 2) / 2f
            val x = cx + t * faceW * 0.45f
            val hgt = faceH * (0.35f + 0.25f * cos(t * 1.6f)) * strength
            fill.color = colors[i % colors.size]
            path.reset()
            path.moveTo(x - faceW * 0.10f, baseY)
            path.quadTo(x - faceW * 0.05f, baseY - hgt * 0.6f, x, baseY - hgt)
            path.quadTo(x + faceW * 0.05f, baseY - hgt * 0.6f, x + faceW * 0.10f, baseY)
            path.close()
            canvas.drawPath(path, fill)
        }
    }
}
