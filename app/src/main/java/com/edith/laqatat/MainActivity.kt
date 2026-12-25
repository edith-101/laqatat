package com.edith.laqatat

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Size
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var glView: GlCameraView
    private lateinit var overlayLayer: FrameLayout
    private lateinit var maskView: MaskView
    private lateinit var filterRow: LinearLayout
    private lateinit var shutter: View
    private lateinit var hint: TextView
    private lateinit var timerBtn: TextView
    private lateinit var flipBtn: TextView
    private lateinit var textBtn: TextView
    private lateinit var stickerBtn: TextView
    private lateinit var galleryBtn: TextView
    private lateinit var permissionBox: LinearLayout
    private lateinit var fpsView: TextView
    private lateinit var permissionBtn: android.widget.Button

    @Volatile
    private var filter: FilterSpec = Filters.all[0]

    private var lensFacing = CameraSelector.LENS_FACING_FRONT
    private var timerSeconds = 0
    private var pipeline: FacePipeline? = null
    private var provider: ProcessCameraProvider? = null
    private var capturing = false
    private var stickerCount = 0
    private val cameraExecutor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera() else showPermissionUi()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        glView = findViewById(R.id.glView)
        overlayLayer = findViewById(R.id.overlayLayer)
        maskView = findViewById(R.id.maskView)
        filterRow = findViewById(R.id.filterRow)
        shutter = findViewById(R.id.shutter)
        hint = findViewById(R.id.hint)
        timerBtn = findViewById(R.id.timerBtn)
        flipBtn = findViewById(R.id.flipBtn)
        textBtn = findViewById(R.id.textBtn)
        stickerBtn = findViewById(R.id.stickerBtn)
        galleryBtn = findViewById(R.id.galleryBtn)
        permissionBox = findViewById(R.id.permissionBox)
        fpsView = findViewById(R.id.fpsView)
        permissionBtn = findViewById(R.id.permissionBtn)

        buildChips()
        glView.setFilter(filter)

        shutter.setOnClickListener { takePhoto() }
        flipBtn.setOnClickListener { switchCamera() }
        timerBtn.setOnClickListener { cycleTimer() }
        timerBtn.setOnLongClickListener {
            val show = fpsView.visibility != View.VISIBLE
            fpsView.visibility = if (show) View.VISIBLE else View.GONE
            true
        }
        glView.fpsListener = { fps -> runOnUiThread { fpsView.text = "$fps fps" } }
        textBtn.setOnClickListener { askForText() }
        stickerBtn.setOnClickListener { addSticker() }
        galleryBtn.setOnClickListener { startActivity(Intent(this, GalleryActivity::class.java)) }
        permissionBtn.setOnClickListener { requestCamera() }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            showPermissionUi()
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private fun showPermissionUi() {
        permissionBox.visibility = View.VISIBLE
    }

    private fun requestCamera() {
        permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    private fun buildChips() {
        filterRow.removeAllViews()
        for (spec in Filters.all) {
            val tv = TextView(this)
            tv.text = spec.label
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            tv.setPadding(dp(14), dp(8), dp(14), dp(8))
            tv.background = ContextCompat.getDrawable(this, R.drawable.chip_bg)
            tv.setTextColor(ContextCompat.getColor(this, R.color.on_chip))
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            lp.marginEnd = dp(8)
            tv.layoutParams = lp
            tv.tag = spec.id
            tv.setOnClickListener { selectFilter(spec) }
            filterRow.addView(tv)
        }
        refreshChips()
    }

    private fun refreshChips() {
        for (i in 0 until filterRow.childCount) {
            val v = filterRow.getChildAt(i) as TextView
            val selected = v.tag == filter.id
            v.background = ContextCompat.getDrawable(
                this,
                if (selected) R.drawable.chip_bg_selected else R.drawable.chip_bg
            )
            v.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (selected) R.color.on_chip_selected else R.color.on_chip
                )
            )
        }
    }

    private fun selectFilter(spec: FilterSpec) {
        filter = spec
        glView.setFilter(spec)
        maskView.publish(maskView.face, spec.mask)
        refreshChips()
        if (spec.blurBg > 0f && pipeline?.segmentationReady == false) {
            hint.text = getString(R.string.segmentation_off)
            handler.postDelayed({ if (hint.text == getString(R.string.segmentation_off)) hint.text = "" }, 4000)
        }
    }

    private fun cycleTimer() {
        timerSeconds = when (timerSeconds) {
            0 -> 3
            3 -> 5
            5 -> 10
            else -> 0
        }
        timerBtn.text = if (timerSeconds == 0) getString(R.string.timer) else "مؤقت ${timerSeconds}"
    }

    private fun askForText() {
        val input = EditText(this)
        input.hint = getString(R.string.caption_hint)
        input.setTextColor(Color.WHITE)
        val container = FrameLayout(this)
        container.setPadding(dp(20), dp(8), dp(20), dp(8))
        container.addView(input)
        AlertDialog.Builder(this)
            .setTitle(R.string.text_tool)
            .setView(container)
            .setPositiveButton(R.string.ok) { _, _ ->
                val text = input.text.toString()
                if (text.isNotBlank()) addTextOverlay(text)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun addTextOverlay(text: String) {
        val tv = TextView(this)
        tv.text = text
        tv.setTextColor(Color.WHITE)
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
        tv.setShadowLayer(6f, 0f, 2f, Color.BLACK)
        val lp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
        lp.bottomMargin = dp(180)
        tv.layoutParams = lp
        makeDraggable(tv)
        overlayLayer.addView(tv)
    }

    private fun addSticker() {
        val stickers = listOf("😎", "🔥", "💛", "✨", "🌙", "🎈", "😹", "🫶")
        val tv = TextView(this)
        tv.text = stickers[stickerCount % stickers.size]
        stickerCount++
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 56f)
        val lp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        lp.topMargin = dp(90 + (stickerCount % 4) * 30)
        lp.marginStart = dp(30 + (stickerCount % 3) * 60)
        tv.layoutParams = lp
        makeDraggable(tv)
        overlayLayer.addView(tv)
    }

    private fun makeDraggable(view: View) {
        var startX = 0f
        var startY = 0f
        var downRawX = 0f
        var downRawY = 0f
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = v.x
                    startY = v.y
                    downRawX = event.rawX
                    downRawY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    v.x = startX + (event.rawX - downRawX)
                    v.y = startY + (event.rawY - downRawY)
                    true
                }
                else -> false
            }
        }
    }

    private fun switchCamera() {
        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
            CameraSelector.LENS_FACING_BACK
        } else {
            CameraSelector.LENS_FACING_FRONT
        }
        bindCamera()
    }

    private fun startCamera() {
        permissionBox.visibility = View.GONE
        if (pipeline == null) {
            val p = FacePipeline(
                this,
                onFace = { face ->
                    glView.setFace(face)
                    maskView.publish(face, filter.mask)
                },
                onSegmentation = { bmp -> glView.setSegmentation(bmp) }
            )
            p.start()
            pipeline = p
        }
        bindCamera()
    }

    private fun bindCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val prov = future.get()
                provider = prov
                val pipe = pipeline ?: return@addListener

                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setResolutionStrategy(
                                ResolutionStrategy(
                                    Size(1280, 720),
                                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                                )
                            )
                            .build()
                    )
                    .build()

                val analyzer = CameraAnalyzer(
                    pipe,
                    viewSize = { intArrayOf(glView.width, glView.height) },
                    mappingSink = { m -> glView.updateMapping(m) },
                    frameSink = { buf, w, h -> glView.uploadFrame(buf, w, h) }
                )
                analysis.setAnalyzer(cameraExecutor, analyzer)

                val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
                prov.unbindAll()
                prov.bindToLifecycle(this, selector, analysis)
            } catch (t: Throwable) {
                toast("مقدرتش أفتح الكاميرا: ${t.message}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun takePhoto() {
        if (capturing) return
        capturing = true
        if (timerSeconds > 0) {
            countdown(timerSeconds)
        } else {
            captureNow()
        }
    }

    private fun countdown(seconds: Int) {
        if (seconds <= 0) {
            captureNow()
            return
        }
        hint.text = seconds.toString()
        handler.postDelayed({ countdown(seconds - 1) }, 1000)
    }

    private fun captureNow() {
        hint.text = getString(R.string.capturing)
        glView.capture { bitmap ->
            runOnUiThread {
                if (bitmap == null) {
                    capturing = false
                    hint.text = ""
                    toast(getString(R.string.save_failed))
                } else {
                    composeAndSave(bitmap)
                }
            }
        }
    }

    private fun composeAndSave(bitmap: Bitmap) {
        try {
            val out = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            // The live preview of the front camera is mirrored (a selfie mirror).
            // The saved photo is un-mirrored: flip the frame back and mirror the
            // positions of the overlays, so the file matches what the world sees.
            val front = lensFacing == CameraSelector.LENS_FACING_FRONT
            if (front) {
                val m = android.graphics.Matrix()
                m.setScale(-1f, 1f, bitmap.width / 2f, bitmap.height / 2f)
                canvas.drawBitmap(bitmap, m, null)
            } else {
                canvas.drawBitmap(bitmap, 0f, 0f, null)
            }
            drawOverlays(canvas, front)
            val file = CaptureStore.save(this, out)
            hint.text = ""
            if (file != null) {
                toast(getString(R.string.saved))
            } else {
                toast(getString(R.string.save_failed))
            }
        } catch (t: Throwable) {
            toast(getString(R.string.save_failed))
        } finally {
            capturing = false
        }
    }

    /**
     * Draws the mask, the captions and the stickers into the captured frame.
     * When [mirror] is true each child keeps its own upright pixels but moves to the
     * mirrored position, and the AR mask is drawn mirrored so it still sits on the face.
     */
    private fun drawOverlays(canvas: Canvas, mirror: Boolean) {
        val layerWidth = overlayLayer.width.toFloat()
        for (i in 0 until overlayLayer.childCount) {
            val child = overlayLayer.getChildAt(i)
            if (child.visibility != View.VISIBLE) continue
            canvas.save()
            if (mirror) {
                canvas.translate(layerWidth - 2f * child.x - child.width, 0f)
            }
            if (mirror && child === maskView) {
                canvas.save()
                canvas.translate(child.width.toFloat(), 0f)
                canvas.scale(-1f, 1f)
                child.draw(canvas)
                canvas.restore()
            } else {
                child.draw(canvas)
            }
            canvas.restore()
        }
    }

    override fun onPause() {
        super.onPause()
        glView.onPause()
    }

    override fun onResume() {
        super.onResume()
        glView.onResume()
    }

    override fun onDestroy() {
        super.onDestroy()
        pipeline?.close()
        cameraExecutor.shutdown()
        handler.removeCallbacksAndMessages(null)
    }
}
