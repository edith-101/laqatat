package com.edith.laqatat

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * The camera preview surface. Every pixel of the preview is produced here by one
 * fragment shader: colour grade, skin smoothing, eye and face warp, background
 * blur, comic and neon looks all happen on the GPU, in a single pass.
 */
class GlCameraView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : GLSurfaceView(context, attrs) {

    private val renderer = CameraRenderer()

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 0, 0)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
        preserveEGLContextOnPause = true
    }

    /** Reports the measured render frame rate roughly once a second. */
    var fpsListener: ((Int) -> Unit)?
        get() = renderer.fpsListener
        set(value) { renderer.fpsListener = value }

    fun uploadFrame(buf: ByteBuffer, w: Int, h: Int) = renderer.uploadFrame(buf, w, h)

    fun updateMapping(mapping: ViewMapping) {
        renderer.mapping = mapping
    }

    fun setFilter(spec: FilterSpec) {
        renderer.filter = spec
    }

    fun setFace(face: FaceFrame) {
        renderer.face = face
    }

    fun setSegmentation(bitmap: Bitmap) {
        renderer.segBitmap = bitmap
    }

    fun capture(callback: (Bitmap?) -> Unit) {
        renderer.requestCapture(callback)
    }

    private inner class CameraRenderer : Renderer {

        private val lock = Any()
        private val handler = Handler(Looper.getMainLooper())

        private var uploadBuffer: ByteBuffer? = null
        private var pendingW = 0
        private var pendingH = 0
        private var hasPending = false

        private var program = 0
        private var quad: FloatBuffer? = null
        private var camTex = 0
        private var texW = 0
        private var texH = 0
        private var segTex = 0
        private var whiteTex = 0
        private var segUploaded = false
        private var segW = 0
        private var segH = 0

        private var captureCallback: ((Bitmap?) -> Unit)? = null
        private var captureRequested = false

        @Volatile
        var fpsListener: ((Int) -> Unit)? = null
        private var frames = 0
        private var fpsWindowStart = 0L

        @Volatile
        var filter: FilterSpec = Filters.all[0]

        @Volatile
        var face: FaceFrame = FaceFrame.EMPTY

        @Volatile
        var mapping: ViewMapping? = null

        @Volatile
        var segBitmap: Bitmap? = null

        private var u: IntArray = IntArray(0)

        // uniform indices
        private var uCam = -1
        private var uSeg = -1
        private var uUpScale = -1
        private var uUpOffset = -1
        private var uMirror = -1
        private var uRot = -1
        private var uAspect = -1
        private var uTime = -1
        private var uTint = -1
        private var uSat = -1
        private var uContrast = -1
        private var uBright = -1
        private var uMono = -1
        private var uVignette = -1
        private var uGrain = -1
        private var uSmooth = -1
        private var uBlurBg = -1
        private var uToon = -1
        private var uEdge = -1
        private var uThermal = -1
        private var uNeon = -1
        private var uEyeL = -1
        private var uEyeR = -1
        private var uEyeStr = -1
        private var uFaceC = -1
        private var uFaceR = -1
        private var uSlim = -1
        private var uHasFace = -1
        private var uHasSeg = -1

        fun uploadFrame(buf: ByteBuffer, w: Int, h: Int) {
            synchronized(lock) {
                val needed = w * h * 4
                val existing = uploadBuffer
                val target: ByteBuffer = if (existing != null && existing.capacity() >= needed) {
                    existing
                } else {
                    ByteBuffer.allocateDirect(needed).order(ByteOrder.nativeOrder()).also {
                        uploadBuffer = it
                    }
                }
                target.clear()
                buf.rewind()
                val slice = buf.duplicate()
                slice.limit(minOf(buf.remaining(), target.capacity()))
                target.put(slice)
                target.rewind()
                pendingW = w
                pendingH = h
                hasPending = true
            }
        }

        fun requestCapture(callback: (Bitmap?) -> Unit) {
            synchronized(lock) {
                captureCallback = callback
                captureRequested = true
            }
        }

        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            GLES20.glDisable(GLES20.GL_DEPTH_TEST)
            GLES20.glDisable(GLES20.GL_CULL_FACE)
            program = buildProgram()
            uCam = GLES20.glGetUniformLocation(program, "uCam")
            uSeg = GLES20.glGetUniformLocation(program, "uSeg")
            uUpScale = GLES20.glGetUniformLocation(program, "uUpScale")
            uUpOffset = GLES20.glGetUniformLocation(program, "uUpOffset")
            uMirror = GLES20.glGetUniformLocation(program, "uMirror")
            uRot = GLES20.glGetUniformLocation(program, "uRot")
            uAspect = GLES20.glGetUniformLocation(program, "uAspect")
            uTime = GLES20.glGetUniformLocation(program, "uTime")
            uTint = GLES20.glGetUniformLocation(program, "uTint")
            uSat = GLES20.glGetUniformLocation(program, "uSat")
            uContrast = GLES20.glGetUniformLocation(program, "uContrast")
            uBright = GLES20.glGetUniformLocation(program, "uBright")
            uMono = GLES20.glGetUniformLocation(program, "uMono")
            uVignette = GLES20.glGetUniformLocation(program, "uVignette")
            uGrain = GLES20.glGetUniformLocation(program, "uGrain")
            uSmooth = GLES20.glGetUniformLocation(program, "uSmooth")
            uBlurBg = GLES20.glGetUniformLocation(program, "uBlurBg")
            uToon = GLES20.glGetUniformLocation(program, "uToon")
            uEdge = GLES20.glGetUniformLocation(program, "uEdge")
            uThermal = GLES20.glGetUniformLocation(program, "uThermal")
            uNeon = GLES20.glGetUniformLocation(program, "uNeon")
            uEyeL = GLES20.glGetUniformLocation(program, "uEyeL")
            uEyeR = GLES20.glGetUniformLocation(program, "uEyeR")
            uEyeStr = GLES20.glGetUniformLocation(program, "uEyeStr")
            uFaceC = GLES20.glGetUniformLocation(program, "uFaceC")
            uFaceR = GLES20.glGetUniformLocation(program, "uFaceR")
            uSlim = GLES20.glGetUniformLocation(program, "uSlim")
            uHasFace = GLES20.glGetUniformLocation(program, "uHasFace")
            uHasSeg = GLES20.glGetUniformLocation(program, "uHasSeg")

            quad = ByteBuffer.allocateDirect(4 * 2 * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply {
                    put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
                    position(0)
                }

            val t = IntArray(1)
            GLES20.glGenTextures(1, t, 0)
            whiteTex = t[0]
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, whiteTex)
            GLES20.glTexImage2D(
                GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, 1, 1, 0,
                GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE,
                ByteBuffer.allocateDirect(4).put(byteArrayOf(-1, -1, -1, -1))
            )
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
            camTex = 0
            segTex = 0
            segUploaded = false
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
            GLES20.glViewport(0, 0, width, height)
        }

        override fun onDrawFrame(gl: GL10?) {
            frames++
            val nowMs = android.os.SystemClock.uptimeMillis()
            if (fpsWindowStart == 0L) fpsWindowStart = nowMs
            if (nowMs - fpsWindowStart >= 1000L) {
                val fps = (frames * 1000L / (nowMs - fpsWindowStart)).toInt()
                frames = 0
                fpsWindowStart = nowMs
                val l = fpsListener
                if (l != null) handler.post { l.invoke(fps) }
            }
            val m = mapping
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            if (program == 0 || m == null) return

            uploadPendingCamera(m)
            uploadPendingSeg()

            if (camTex == 0) {
                maybeCapture()
                return
            }

            val spec = filter
            val f = face
            val aspect = if (height > 0) width.toFloat() / height.toFloat() else 1f

            GLES20.glUseProgram(program)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, camTex)
            GLES20.glUniform1i(uCam, 0)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (segTex != 0) segTex else whiteTex)
            GLES20.glUniform1i(uSeg, 1)

            GLES20.glUniform2f(uUpScale, m.upScaleX, m.upScaleY)
            GLES20.glUniform2f(uUpOffset, m.upOffX, m.upOffY)
            GLES20.glUniform1f(uMirror, if (m.mirror) 1f else 0f)
            GLES20.glUniform1i(uRot, m.rotation)
            GLES20.glUniform1f(uAspect, aspect)
            GLES20.glUniform1f(uTime, System.currentTimeMillis().toFloat() / 1000f)
            GLES20.glUniform3f(uTint, spec.tintR, spec.tintG, spec.tintB)
            GLES20.glUniform1f(uSat, spec.sat)
            GLES20.glUniform1f(uContrast, spec.contrast)
            GLES20.glUniform1f(uBright, spec.bright)
            GLES20.glUniform1f(uMono, spec.mono)
            GLES20.glUniform1f(uVignette, spec.vignette)
            GLES20.glUniform1f(uGrain, spec.grain)
            GLES20.glUniform1f(uSmooth, spec.smooth)
            GLES20.glUniform1f(uBlurBg, spec.blurBg)
            GLES20.glUniform1f(uToon, spec.toon)
            GLES20.glUniform1f(uEdge, spec.edge)
            GLES20.glUniform1f(uThermal, spec.thermal)
            GLES20.glUniform1f(uNeon, spec.neon)
            GLES20.glUniform2f(uEyeL, f.eyeLx, f.eyeLy)
            GLES20.glUniform2f(uEyeR, f.eyeRx, f.eyeRy)
            GLES20.glUniform1f(uEyeStr, if (f.hasFace) spec.eye else 0f)
            GLES20.glUniform2f(uFaceC, f.cx, f.cy)
            GLES20.glUniform2f(uFaceR, f.rx, f.ry)
            GLES20.glUniform1f(uSlim, if (f.hasFace) spec.slim else 0f)
            GLES20.glUniform1f(uHasFace, if (f.hasFace) 1f else 0f)
            GLES20.glUniform1f(uHasSeg, if (segTex != 0) 1f else 0f)

            val pos = GLES20.glGetAttribLocation(program, "aPos")
            val q = quad
            if (q != null) {
                q.position(0)
                GLES20.glEnableVertexAttribArray(pos)
                GLES20.glVertexAttribPointer(pos, 2, GLES20.GL_FLOAT, false, 8, q)
            }
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GLES20.glDisableVertexAttribArray(pos)

            maybeCapture()
        }

        private fun uploadPendingCamera(m: ViewMapping) {
            var buf: ByteBuffer? = null
            var w = 0
            var h = 0
            synchronized(lock) {
                if (hasPending) {
                    buf = uploadBuffer
                    w = pendingW
                    h = pendingH
                    hasPending = false
                }
            }
            val b = buf ?: return
            if (camTex == 0) {
                val t = IntArray(1)
                GLES20.glGenTextures(1, t, 0)
                camTex = t[0]
                texW = w
                texH = h
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, camTex)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexImage2D(
                    GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0,
                    GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, b
                )
            } else if (w == texW && h == texH) {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, camTex)
                GLES20.glTexSubImage2D(
                    GLES20.GL_TEXTURE_2D, 0, 0, 0, w, h,
                    GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, b
                )
            } else {
                texW = w
                texH = h
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, camTex)
                GLES20.glTexImage2D(
                    GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0,
                    GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, b
                )
            }
        }

        private fun uploadPendingSeg() {
            val bmp = segBitmap ?: return
            if (segUploaded) return
            segUploaded = true
            val w = bmp.width
            val h = bmp.height
            val px = IntArray(w * h)
            bmp.getPixels(px, 0, w, 0, 0, w, h)
            val bb = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
            for (p in px) {
                bb.put(((p shr 16) and 0xFF).toByte())
                bb.put(((p shr 8) and 0xFF).toByte())
                bb.put((p and 0xFF).toByte())
                bb.put(((p shr 24) and 0xFF).toByte())
            }
            bb.rewind()
            if (segTex == 0) {
                val t = IntArray(1)
                GLES20.glGenTextures(1, t, 0)
                segTex = t[0]
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, segTex)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            }
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, segTex)
            GLES20.glTexImage2D(
                GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0,
                GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, bb
            )
            segW = w
            segH = h
        }

        private fun maybeCapture() {
            val cb: ((Bitmap?) -> Unit)?
            synchronized(lock) {
                if (!captureRequested) return
                captureRequested = false
                cb = captureCallback
                captureCallback = null
            }
            if (cb == null) return
            val w = width
            val h = height
            if (w <= 0 || h <= 0 || program == 0) {
                handler.post { cb.invoke(null) }
                return
            }
            val raw = ByteBuffer.allocateDirect(w * h * 4)
            GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, raw)
            raw.rewind()
            val px = IntArray(w * h)
            raw.asIntBuffer().get(px)
            val out = IntArray(w * h)
            for (y in 0 until h) {
                val srcRow = (h - 1 - y) * w
                val dstRow = y * w
                for (x in 0 until w) {
                    val c = px[srcRow + x]
                    val r = c and 0xFF
                    val g = (c ushr 8) and 0xFF
                    val b = (c ushr 16) and 0xFF
                    val a = (c ushr 24) and 0xFF
                    out[dstRow + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            val bmp = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
            handler.post { cb.invoke(bmp) }
        }

        private fun buildProgram(): Int {
            val vs = loadShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
            val fs = loadShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
            if (vs == 0 || fs == 0) return 0
            val p = GLES20.glCreateProgram()
            GLES20.glAttachShader(p, vs)
            GLES20.glAttachShader(p, fs)
            GLES20.glLinkProgram(p)
            val ok = IntArray(1)
            GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
            if (ok[0] == 0) {
                Log.e(TAG, "link: " + GLES20.glGetProgramInfoLog(p))
                return 0
            }
            return p
        }

        private fun loadShader(type: Int, src: String): Int {
            val s = GLES20.glCreateShader(type)
            GLES20.glShaderSource(s, src)
            GLES20.glCompileShader(s)
            val ok = IntArray(1)
            GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) {
                Log.e(TAG, "compile: " + GLES20.glGetShaderInfoLog(s))
                GLES20.glDeleteShader(s)
                return 0
            }
            return s
        }

    }
}

    private const val TAG = "LaqatatGl"

    private const val VERTEX_SHADER = """
attribute vec2 aPos;
varying vec2 vUV;
void main() {
    vUV = aPos * 0.5 + 0.5;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

    private const val FRAGMENT_SHADER = """
precision mediump float;

varying vec2 vUV;

uniform sampler2D uCam;
uniform sampler2D uSeg;
uniform vec2 uUpScale;
uniform vec2 uUpOffset;
uniform float uMirror;
uniform int uRot;
uniform float uAspect;
uniform float uTime;
uniform vec3 uTint;
uniform float uSat;
uniform float uContrast;
uniform float uBright;
uniform float uMono;
uniform float uVignette;
uniform float uGrain;
uniform float uSmooth;
uniform float uBlurBg;
uniform float uToon;
uniform float uEdge;
uniform float uThermal;
uniform float uNeon;
uniform vec2 uEyeL;
uniform vec2 uEyeR;
uniform float uEyeStr;
uniform vec2 uFaceC;
uniform vec2 uFaceR;
uniform float uSlim;
uniform float uHasFace;
uniform float uHasSeg;

vec2 dispToUp(vec2 p) {
    float x = mix(p.x, 1.0 - p.x, uMirror);
    float y = 1.0 - p.y;
    return vec2(x * uUpScale.x + uUpOffset.x, y * uUpScale.y + uUpOffset.y);
}

vec2 upToRaw(vec2 u) {
    if (uRot == 90) return vec2(u.y, 1.0 - u.x);
    if (uRot == 270) return vec2(1.0 - u.y, u.x);
    if (uRot == 180) return vec2(1.0 - u.x, 1.0 - u.y);
    return u;
}

vec3 camAt(vec2 disp) {
    vec2 up = dispToUp(disp);
    return texture2D(uCam, upToRaw(up)).rgb;
}

vec2 warp(vec2 p) {
    vec2 q = p;
    if (uEyeStr > 0.001) {
for (int i = 0; i < 2; i++) {
    vec2 c = (i == 0) ? uEyeL : uEyeR;
    vec2 d = q - c;
    d.x *= uAspect;
    float dist = length(d);
    float w = 1.0 - smoothstep(0.0, 0.085, dist);
    q = q - (q - c) * (w * uEyeStr * 0.55);
}
    }
    if (uSlim > 0.001) {
vec2 d = q - uFaceC;
float nx = d.x / max(uFaceR.x, 0.0001);
float f = 1.0 - smoothstep(0.35, 1.05, abs(nx));
q.x = q.x - d.x * (f * uSlim * 0.30);
    }
    return q;
}

vec3 blurAt(vec2 d, float r) {
    vec3 c = camAt(d);
    c += camAt(d + vec2(r, 0.0));
    c += camAt(d + vec2(-r, 0.0));
    c += camAt(d + vec2(0.0, r));
    c += camAt(d + vec2(0.0, -r));
    c += camAt(d + vec2(r, r) * 0.7);
    c += camAt(d + vec2(-r, r) * 0.7);
    c += camAt(d + vec2(r, -r) * 0.7);
    c += camAt(d + vec2(-r, -r) * 0.7);
    return c / 9.0;
}

float luma(vec3 c) {
    return dot(c, vec3(0.299, 0.587, 0.114));
}

float edgeAt(vec2 d, float e) {
    float l0 = luma(camAt(d));
    float lx = luma(camAt(d + vec2(e, 0.0)));
    float ly = luma(camAt(d + vec2(0.0, e)));
    return clamp(length(vec2(lx - l0, ly - l0)) * 7.0, 0.0, 1.0);
}

vec3 thermalMap(vec3 c) {
    float l = luma(c);
    vec3 a = vec3(0.02, 0.0, 0.35);
    vec3 b = vec3(0.0, 0.55, 0.95);
    vec3 d = vec3(1.0, 0.85, 0.10);
    vec3 e = vec3(0.98, 0.15, 0.05);
    vec3 col = mix(a, b, smoothstep(0.0, 0.45, l));
    col = mix(col, d, smoothstep(0.40, 0.75, l));
    col = mix(col, e, smoothstep(0.70, 1.0, l));
    return col;
}

void main() {
    vec2 disp = vUV;
    if (uHasFace > 0.5) {
disp = warp(disp);
    }

    vec3 col = camAt(disp);

    if (uSmooth > 0.001 && uHasFace > 0.5) {
vec2 e = disp - uFaceC;
e.x *= uAspect;
float rr = length(vec2(e.x / max(uFaceR.x * uAspect, 0.0001), e.y / max(uFaceR.y, 0.0001)));
float m = 1.0 - smoothstep(0.55, 1.0, rr);
vec3 soft = blurAt(disp, 0.004);
col = mix(col, soft, clamp(m, 0.0, 1.0) * uSmooth);
    }

    if (uBlurBg > 0.001) {
float person = 1.0;
if (uHasSeg > 0.5) {
    person = texture2D(uSeg, dispToUp(disp)).r;
}
vec3 far = blurAt(disp, 0.016);
col = mix(far, col, smoothstep(0.35, 0.65, person));
    }

    if (uToon > 0.001) {
vec3 q = floor(col * 4.0 + 0.5) / 4.0;
float e = edgeAt(disp, 0.0015);
q = mix(q, vec3(0.02), e * 0.85);
col = mix(col, q, uToon);
    }

    if (uEdge > 0.001) {
float e = edgeAt(disp, 0.0015);
vec3 ink = mix(vec3(luma(col)), vec3(0.0), e);
col = mix(col, ink, uEdge);
    }

    if (uNeon > 0.001) {
float e = edgeAt(disp, 0.0012);
vec3 glow = vec3(0.15, 0.95, 1.0) * e * 1.8;
col = col * 0.35 + glow;
    }

    if (uThermal > 0.001) {
col = mix(col, thermalMap(col), uThermal);
    }

    float grey = luma(col);
    col = mix(col, vec3(grey), uMono);
    col = mix(vec3(grey), col, uSat);
    col = (col - 0.5) * uContrast + 0.5 + uBright;
    col *= uTint;

    if (uVignette > 0.001) {
float v = distance(vUV, vec2(0.5, 0.5));
col *= 1.0 - uVignette * smoothstep(0.30, 0.85, v);
    }

    if (uGrain > 0.001) {
float n = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453);
col += (n - 0.5) * uGrain * 0.16;
    }

    gl_FragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
"""
