package com.edith.laqatat

/**
 * One face reading, already converted into preview coordinates (0..1 across the
 * visible preview), so drawing code never has to think about rotation or mirroring.
 */
class FaceFrame(
    val hasFace: Boolean,
    val pts: FloatArray,
    val blends: Map<String, Float>,
    val roll: Float,
    val yaw: Float,
    val pitch: Float,
    val cx: Float,
    val cy: Float,
    val rx: Float,
    val ry: Float,
    val eyeLx: Float,
    val eyeLy: Float,
    val eyeRx: Float,
    val eyeRy: Float,
    val version: Long
) {
    fun x(i: Int): Float = if (i * 2 + 1 < pts.size) pts[i * 2] else 0.5f
    fun y(i: Int): Float = if (i * 2 + 1 < pts.size) pts[i * 2 + 1] else 0.5f
    fun blend(name: String): Float = blends[name] ?: 0f

    companion object {
        val EMPTY = FaceFrame(
            hasFace = false,
            pts = FloatArray(478 * 2),
            blends = emptyMap(),
            roll = 0f, yaw = 0f, pitch = 0f,
            cx = 0.5f, cy = 0.5f, rx = 0.2f, ry = 0.25f,
            eyeLx = 0.42f, eyeLy = 0.45f, eyeRx = 0.58f, eyeRy = 0.45f,
            version = 0L
        )
    }
}
