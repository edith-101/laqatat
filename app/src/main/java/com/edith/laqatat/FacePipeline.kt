package com.edith.laqatat

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapExtractor
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.ImageProcessingOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.google.mediapipe.tasks.vision.imagesegmenter.ImageSegmenter
import java.nio.ByteBuffer
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Runs MediaPipe Face Landmarker (and the selfie segmenter) on camera frames.
 *
 * Everything happens on the phone: the two model files live in assets and are
 * loaded from there, there is no download and no network call anywhere.
 */
class FacePipeline(
    private val context: Context,
    private val onFace: (FaceFrame) -> Unit,
    private val onSegmentation: (Bitmap) -> Unit
) {

    private var landmarker: FaceLandmarker? = null
    private var segmenter: ImageSegmenter? = null
    private var faceBusy = false
    private var segBusy = false
    private var lastTimestamp = 0L
    private var version = 0L
    private var frameIndex = 0
    private val tmp = FloatArray(2)

    @Volatile
    var segmentationReady = false
        private set

    fun start() {
        landmarker = createLandmarker()
        segmenter = createSegmenter()
        segmentationReady = segmenter != null
    }

    private fun createLandmarker(): FaceLandmarker? {
        for (delegate in listOf(Delegate.GPU, Delegate.CPU)) {
            try {
                val base = BaseOptions.builder()
                    .setModelAssetPath("face_landmarker.task")
                    .setDelegate(delegate)
                    .build()
                val options = FaceLandmarker.FaceLandmarkerOptions.builder()
                    .setBaseOptions(base)
                    .setRunningMode(RunningMode.LIVE_STREAM)
                    .setNumFaces(1)
                    .setMinFaceDetectionConfidence(0.5f)
                    .setMinFacePresenceConfidence(0.5f)
                    .setMinTrackingConfidence(0.5f)
                    .setOutputFaceBlendshapes(true)
                    .setOutputFacialTransformationMatrixes(false)
                    .setResultListener { result, _ -> handleFace(result) }
                    .setErrorListener { e -> Log.w(TAG, "face error", e) }
                    .build()
                val l = FaceLandmarker.createFromOptions(context, options)
                Log.i(TAG, "FaceLandmarker ready on $delegate")
                return l
            } catch (t: Throwable) {
                Log.w(TAG, "FaceLandmarker failed on $delegate", t)
            }
        }
        return null
    }

    private fun createSegmenter(): ImageSegmenter? {
        for (delegate in listOf(Delegate.GPU, Delegate.CPU)) {
            try {
                val base = BaseOptions.builder()
                    .setModelAssetPath("selfie_multiclass_256x256.tflite")
                    .setDelegate(delegate)
                    .build()
                val options = ImageSegmenter.ImageSegmenterOptions.builder()
                    .setBaseOptions(base)
                    .setRunningMode(RunningMode.LIVE_STREAM)
                    // the multiclass model returns hair / body-skin / face-skin /
                    // clothes / accessories separately; the category mask is enough
                    // for the cutout and much cheaper than six confidence masks
                    .setOutputConfidenceMasks(false)
                    .setOutputCategoryMask(true)
                    .setResultListener { result, _ -> handleSegmentation(result) }
                    .setErrorListener { e -> Log.w(TAG, "seg error", e) }
                    .build()
                val s = ImageSegmenter.createFromOptions(context, options)
                Log.i(TAG, "ImageSegmenter ready on $delegate")
                return s
            } catch (t: Throwable) {
                Log.w(TAG, "ImageSegmenter failed on $delegate", t)
            }
        }
        return null
    }

    /** True when the landmarker is idle and can take another frame. */
    fun faceIdle(): Boolean = landmarker != null && !faceBusy

    fun detectFace(bitmap: Bitmap, rotation: Int, mapping: ViewMapping) {
        val l = landmarker ?: return
        if (faceBusy) return
        faceBusy = true
        val ts = nextTimestamp()
        try {
            val opts = ImageProcessingOptions.builder().setRotationDegrees(rotation).build()
            l.detectAsync(BitmapImageBuilder(bitmap).build(), opts, ts)
        } catch (t: Throwable) {
            faceBusy = false
            Log.w(TAG, "detectAsync failed", t)
        }
    }

    fun detectSegmentation(bitmap: Bitmap, rotation: Int) {
        val s = segmenter ?: return
        if (segBusy) return
        segBusy = true
        try {
            val opts = ImageProcessingOptions.builder().setRotationDegrees(rotation).build()
            s.segmentAsync(BitmapImageBuilder(bitmap).build(), opts, nextTimestamp())
        } catch (t: Throwable) {
            segBusy = false
            Log.w(TAG, "segmentAsync failed", t)
        }
    }

    private fun nextTimestamp(): Long {
        var ts = SystemClock.uptimeMillis()
        if (ts <= lastTimestamp) ts = lastTimestamp + 1
        lastTimestamp = ts
        return ts
    }

    private fun handleFace(result: com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult) {
        faceBusy = false
        try {
            val faces = result.faceLandmarks()
            if (faces.isEmpty()) {
                onFace(FaceFrame.EMPTY)
                return
            }
            val lm = faces[0]
            val mapping = currentMapping ?: return
            val count = lm.size
            val pts = FloatArray(count * 2)
            var minX = 1f
            var maxX = 0f
            var minY = 1f
            var maxY = 0f
            for (i in 0 until count) {
                val p = lm[i]
                mapping.upToDisp(p.x(), p.y(), tmp)
                pts[i * 2] = tmp[0]
                pts[i * 2 + 1] = tmp[1]
                if (tmp[0] < minX) minX = tmp[0]
                if (tmp[0] > maxX) maxX = tmp[0]
                if (tmp[1] < minY) minY = tmp[1]
                if (tmp[1] > maxY) maxY = tmp[1]
            }

            val blends = HashMap<String, Float>(16)
            val bs = result.faceBlendshapes().orElse(null)
            if (bs != null && bs.isNotEmpty()) {
                for (c in bs[0]) blends[c.categoryName()] = c.score()
            }

            val eyeLi = if (count > 473) 468 else 33
            val eyeRi = if (count > 473) 473 else 263
            val eyeLx = pts[eyeLi * 2]
            val eyeLy = pts[eyeLi * 2 + 1]
            val eyeRx = pts[eyeRi * 2]
            val eyeRy = pts[eyeRi * 2 + 1]

            val roll = atan2(eyeRy - eyeLy, eyeRx - eyeLx)
            val noseX = pts[1 * 2]
            val noseY = pts[1 * 2 + 1]
            val faceW = (maxX - minX).coerceAtLeast(0.02f)
            val faceH = (maxY - minY).coerceAtLeast(0.02f)
            val yaw = ((noseX - (minX + maxX) / 2f) / faceW).coerceIn(-1f, 1f)
            val pitch = ((noseY - (minY + maxY) / 2f) / faceH).coerceIn(-1f, 1f)

            version += 1
            onFace(
                FaceFrame(
                    hasFace = true,
                    pts = pts,
                    blends = blends,
                    roll = roll,
                    yaw = yaw,
                    pitch = pitch,
                    cx = (minX + maxX) / 2f,
                    cy = (minY + maxY) / 2f,
                    rx = faceW * 0.58f,
                    ry = faceH * 0.62f,
                    eyeLx = eyeLx, eyeLy = eyeLy,
                    eyeRx = eyeRx, eyeRy = eyeRy,
                    version = version
                )
            )
        } catch (t: Throwable) {
            Log.w(TAG, "handleFace failed", t)
        }
    }

    private fun handleSegmentation(result: com.google.mediapipe.tasks.vision.imagesegmenter.ImageSegmenterResult) {
        segBusy = false
        try {
            val category = result.categoryMask().orElse(null) ?: return
            val bmp = BitmapExtractor.extract(category) ?: return
            val w = bmp.width
            val h = bmp.height
            if (w <= 0 || h <= 0) return
            val px = IntArray(w * h)
            bmp.getPixels(px, 0, w, 0, 0, w, h)
            val useAlpha = bmp.config == Bitmap.Config.ALPHA_8
            val src = ByteArray(w * h)
            var person = 0
            for (i in px.indices) {
                val c = px[i]
                val cls = if (useAlpha) (c ushr 24) and 0xFF else (c shr 16) and 0xFF
                if (cls != 0) {
                    src[i] = 255.toByte()
                    person++
                }
            }
            val ratio = person.toFloat() / (w * h).toFloat()
            if (ratio < 0.02f || ratio > 0.98f) return

            val out = ByteArray(w * h)
            for (y in 0 until h) {
                for (x in 0 until w) {
                    var sum = 0
                    var n = 0
                    for (dy in -1..1) {
                        val yy = y + dy
                        if (yy < 0 || yy >= h) continue
                        for (dx in -1..1) {
                            val xx = x + dx
                            if (xx < 0 || xx >= w) continue
                            sum += src[yy * w + xx].toInt() and 0xFF
                            n++
                        }
                    }
                    out[y * w + x] = (sum / n).toByte()
                }
            }

            val maskBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val dst = IntArray(w * h)
            for (i in out.indices) {
                val v = out[i].toInt() and 0xFF
                dst[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
            maskBmp.setPixels(dst, 0, w, 0, 0, w, h)
            onSegmentation(maskBmp)
        } catch (t: Throwable) {
            Log.w(TAG, "handleSegmentation failed", t)
        }
    }

    /** The mapping for the frame that is currently being processed. */
    @Volatile
    var currentMapping: ViewMapping? = null

    fun close() {
        try {
            landmarker?.close()
        } catch (t: Throwable) {
            Log.w(TAG, "close landmarker", t)
        }
        try {
            segmenter?.close()
        } catch (t: Throwable) {
            Log.w(TAG, "close segmenter", t)
        }
        landmarker = null
        segmenter = null
    }

    companion object {
        private const val TAG = "LaqatatPipeline"
    }
}

/**
 * CameraX analyser: copies each RGBA frame once into a reusable direct buffer for
 * the GL preview, and feeds MediaPipe from a small rotating pool of bitmaps.
 */
class CameraAnalyzer(
    private val pipeline: FacePipeline,
    private val viewSize: () -> IntArray,
    private val mappingSink: (ViewMapping) -> Unit,
    private val frameSink: (ByteBuffer, Int, Int) -> Unit
) : ImageAnalysis.Analyzer {

    private var bufA: ByteBuffer? = null
    private var bufB: ByteBuffer? = null
    private var writeBuf: ByteBuffer? = null
    private var width = 0
    private var height = 0
    private var frameCounter = 0
    private var bmpA: Bitmap? = null
    private var bmpB: Bitmap? = null
    private var useA = true
    private var mapping: ViewMapping? = null

    override fun analyze(image: ImageProxy) {
        try {
            val w = image.width
            val h = image.height
            if (w <= 0 || h <= 0) return
            val size = viewSize()
            if (size[0] <= 0 || size[1] <= 0) return

            if (w != width || h != height) {
                width = w
                height = h
                bufA = ByteBuffer.allocateDirect(w * h * 4)
                bufB = ByteBuffer.allocateDirect(w * h * 4)
                writeBuf = bufA
                bmpA = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                bmpB = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            }

            val rotation = image.imageInfo.rotationDegrees
            val m = ViewMapping(size[0], size[1], w, h, rotation, mirror = true)
            mapping = m
            mappingSink(m)
            pipeline.currentMapping = m

            val plane = image.planes[0]
            val src = plane.buffer
            src.rewind()
            val dst = writeBuf ?: return
            dst.clear()
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride
            if (rowStride == w * 4 && pixelStride == 4) {
                dst.put(src)
            } else {
                val row = ByteArray(rowStride)
                var y = 0
                while (y < h) {
                    src.position(y * rowStride)
                    val len = minOf(rowStride, src.remaining())
                    src.get(row, 0, len)
                    dst.put(row, 0, w * 4)
                    y++
                }
            }
            dst.rewind()
            frameSink(dst, w, h)

            // swap so the GL thread keeps a buffer nobody is writing to
            writeBuf = if (writeBuf === bufA) bufB else bufA

            frameCounter++
            val wantSeg = pipeline.segmentationReady && frameCounter % 4 == 0
            if (pipeline.faceIdle() || wantSeg) {
                val bmp = if (useA) bmpA else bmpB
                if (bmp != null) {
                    dst.rewind()
                    bmp.copyPixelsFromBuffer(dst)
                    if (pipeline.faceIdle()) {
                        pipeline.detectFace(bmp, rotation, m)
                    }
                    if (wantSeg) {
                        val segBmp = if (useA) bmpB else bmpA
                        if (segBmp != null) {
                            dst.rewind()
                            segBmp.copyPixelsFromBuffer(dst)
                            pipeline.detectSegmentation(segBmp, rotation)
                        }
                    }
                    useA = !useA
                }
            }
        } catch (t: Throwable) {
            Log.w("LaqatatAnalyzer", "analyze failed", t)
        } finally {
            image.close()
        }
    }
}
