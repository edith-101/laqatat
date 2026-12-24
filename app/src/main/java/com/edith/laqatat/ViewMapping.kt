package com.edith.laqatat

import kotlin.math.max

/**
 * Maps between the camera image, the upright (rotated) image that MediaPipe sees,
 * and the on-screen preview, which is centre-cropped to fill the view and mirrored
 * for the front camera.
 *
 * The same numbers go to the shader as uniforms, so landmarks drawn by [MaskView]
 * line up exactly with the pixels the shader samples.
 */
class ViewMapping(
    val viewW: Int,
    val viewH: Int,
    val imgW: Int,
    val imgH: Int,
    val rotation: Int,
    val mirror: Boolean
) {
    val uprightW: Int = if (rotation % 180 == 0) imgW else imgH
    val uprightH: Int = if (rotation % 180 == 0) imgH else imgW

    private val scale: Float = max(
        viewW.toFloat() / uprightW.toFloat(),
        viewH.toFloat() / uprightH.toFloat()
    )
    private val dispW: Float = uprightW * scale
    private val dispH: Float = uprightH * scale
    private val offX: Float = (viewW - dispW) / 2f
    private val offY: Float = (viewH - dispH) / 2f

    // display uv -> upright uv (inverse of the crop/mirror above)
    val upScaleX: Float = viewW / dispW
    val upScaleY: Float = viewH / dispH
    val upOffX: Float = -offX / dispW
    val upOffY: Float = -offY / dispH

    /** Landmark in upright-image uv -> preview uv. */
    fun upToDisp(u: Float, v: Float, out: FloatArray) {
        var x = (u * dispW + offX) / viewW
        // screen uv has y = 0 at the bottom, the upright image has v = 0 at the top
        val y = 1f - (v * dispH + offY) / viewH
        if (mirror) x = 1f - x
        out[0] = x
        out[1] = y
    }
}
