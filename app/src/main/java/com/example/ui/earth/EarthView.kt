package com.example.ui.earth

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import com.example.gltf.GltfModel
import com.example.gltf.GltfPrimitive
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Real 3D earth globe loaded from a GLB model, with physical motion:
 *  - inertial globe spin (drag imparts angular velocity, friction decays it,
 *    a slow idle rotation restores the day/night cycle), fixed 23.4° axis tilt
 *  - satellites on Keplerian orbits (period ∝ r^1.5) + slow tumble
 *  - pinch zoom, drag-to-spin with momentum, double-tap to reset
 */
class EarthView(context: Context) : GLSurfaceView(context) {

    private val earthRenderer = EarthRenderer()

    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        preserveEGLContextOnPause = true
        setRenderer(earthRenderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    fun setModel(model: GltfModel) {
        earthRenderer.pendingModel = model
    }

    /** Parse the GLB on a background thread, then hand it to the renderer. */
    fun loadModel(file: java.io.File) {
        Thread {
            try {
                val model = com.example.gltf.GltfLoader.load(file)
                post { setModel(model) }
            } catch (_: Throwable) {
            }
        }.start()
    }

    fun hasModel(): Boolean = earthRenderer.currentModel != null

    private var lastX = 0f
    private var lastY = 0f
    private var downTime = 0L
    private var moved = 0f
    private var lastTapAt = 0L

    private val scaleDetector = ScaleGestureDetector(context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                earthRenderer.cameraDistance =
                    (earthRenderer.cameraDistance / d.scaleFactor).coerceIn(2.4f, 8f)
                return true
            }
        })

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x; lastY = event.y
                moved = 0f; downTime = SystemClock.elapsedRealtime()
                earthRenderer.dragging = true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!scaleDetector.isInProgress && event.pointerCount == 1) {
                    val dx = event.x - lastX
                    val dy = event.y - lastY
                    lastX = event.x; lastY = event.y
                    moved += kotlin.math.abs(dx) + kotlin.math.abs(dy)
                    earthRenderer.onDrag(dx, dy)
                }
            }
            MotionEvent.ACTION_UP -> {
                earthRenderer.dragging = false
                val now = SystemClock.elapsedRealtime()
                if (moved < 40 && now - downTime < 250) {
                    if (now - lastTapAt < 320) {
                        earthRenderer.resetView()
                        lastTapAt = 0
                    } else {
                        lastTapAt = now
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> earthRenderer.dragging = false
        }
        return true
    }
}

internal class EarthRenderer : GLSurfaceView.Renderer {

    // ---- physics state (written from UI thread, read on GL thread) ----
    @Volatile var dragging = false
    @Volatile var cameraDistance = 3.8f
    @Volatile private var spinVel = IDLE_SPIN
    @Volatile private var elevationDeg = 14f

    private var spinAngle = 0f
    private var lastFrame = 0L

    private var texProgram = 0
    private var starProgram = 0
    private var aTexPos = 0; private var aTexNormal = 0; private var aTexUv = 0
    private var uMvp = 0; private var uModel = 0; private var uNormalMat = 0
    private var uLightDir = 0; private var uBaseColor = 0; private var uTex = 0; private var uUseTex = 0
    private var aStarPos = 0; private var uStarMvp = 0; private var uStarColor = 0

    @Volatile var pendingModel: GltfModel? = null
    var currentModel: GltfModel? = null
        private set

    private class DrawItem(
        val vbo: Int, val ibo: Int, val count: Int,
        val textureId: Int, val color: FloatArray, val doubleSided: Boolean, val alphaBlend: Boolean
    )

    private val drawItems = HashMap<Int, MutableList<DrawItem>>()
    private val madeTextures = HashMap<Int, Int>()
    private var starBuffer: FloatBuffer? = null

    // satellites: radius, inclination (rad), RAAN (rad), phase (rad), Keplerian speed
    private class Sat(val radius: Float, val incl: Float, val raan: Float, var theta: Float, val omega: Float, val tumble: Float, var tumbleAngle: Float = 0f)
    private val sats = listOf(
        Sat(1.42f, 0.35f, 0.4f, 0.0f, kepler(1.42f), 0.45f),
        Sat(1.72f, -0.55f, 1.9f, 2.1f, kepler(1.72f), -0.32f),
        Sat(2.05f, 0.22f, 3.6f, 4.2f, kepler(2.05f), 0.28f)
    )

    fun onDrag(dx: Float, dy: Float) {
        spinVel = (spinVel * 0.35f + -dx * 0.11f).coerceIn(-11f, 11f)
        elevationDeg = (elevationDeg + dy * 0.18f).coerceIn(-28f, 58f)
    }

    fun resetView() {
        cameraDistance = 3.8f
        elevationDeg = 14f
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
      try {
        GLES20.glClearColor(0.012f, 0.018f, 0.045f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)

        texProgram = makeProgram(TEX_VERT, TEX_FRAG)
        aTexPos = GLES20.glGetAttribLocation(texProgram, "aPos")
        aTexNormal = GLES20.glGetAttribLocation(texProgram, "aNormal")
        aTexUv = GLES20.glGetAttribLocation(texProgram, "aUv")
        uMvp = GLES20.glGetUniformLocation(texProgram, "uMvp")
        uModel = GLES20.glGetUniformLocation(texProgram, "uModel")
        uNormalMat = GLES20.glGetUniformLocation(texProgram, "uNormalMat")
        uLightDir = GLES20.glGetUniformLocation(texProgram, "uLightDir")
        uBaseColor = GLES20.glGetUniformLocation(texProgram, "uBaseColor")
        uTex = GLES20.glGetUniformLocation(texProgram, "uTex")
        uUseTex = GLES20.glGetUniformLocation(texProgram, "uUseTex")

        starProgram = makeProgram(STAR_VERT, STAR_FRAG)
        aStarPos = GLES20.glGetAttribLocation(starProgram, "aPos")
        uStarMvp = GLES20.glGetUniformLocation(starProgram, "uMvp")
        uStarColor = GLES20.glGetUniformLocation(starProgram, "uColor")

        starBuffer = buildStars()
        drawItems.clear()
        madeTextures.clear()
        // re-upload after context loss
        currentModel?.let { uploadModel(it) }
        lastFrame = 0L
      } catch (t: Throwable) {
        android.util.Log.e("EarthView", "onSurfaceCreated failed", t)
      }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportW = width
        viewportH = height
        GLES20.glViewport(0, 0, width, height)
    }

    private var viewportW = 1
    private var viewportH = 1

    override fun onDrawFrame(gl: GL10?) {
      try {
        pendingModel?.let {
            uploadModel(it)
            currentModel = it
            pendingModel = null
        }

        // ---- integrate physics ----
        val now = SystemClock.elapsedRealtime()
        val dt = if (lastFrame == 0L) 0.016f else ((now - lastFrame) / 1000f).coerceAtMost(0.05f)
        lastFrame = now

        if (!dragging) {
            // friction: spin velocity decays toward the idle day-rotation
            val k = 1f - exp(-dt * 0.45f)
            spinVel = spinVel + (IDLE_SPIN - spinVel) * k
        }
        spinAngle += spinVel * dt
        for (s in sats) {
            s.theta += s.omega * dt
            s.tumbleAngle += s.tumble * dt
        }

        // ---- camera ----
        val proj = FloatArray(16)
        val view = FloatArray(16)
        val vp = FloatArray(16)
        val aspect = viewportW.toFloat() / viewportH.coerceAtLeast(1)
        Matrix.perspectiveM(proj, 0, 42f, aspect, 0.1f, 120f)
        val elev = Math.toRadians(elevationDeg.toDouble()).toFloat()
        val cy = sin(elev) * cameraDistance
        val cz = cos(elev) * cameraDistance
        Matrix.setLookAtM(view, 0, 0f, cy, cz, 0f, 0f, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0)

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        // stars first (far away)
        drawStars(vp)

        // earth: fixed 23.4° axial tilt, spin about the tilted axis
        val model = FloatArray(16)
        Matrix.setIdentityM(model, 0)
        Matrix.rotateM(model, 0, -TILT_DEG, 1f, 0f, 0f)
        Matrix.rotateM(model, 0, Math.toDegrees(spinAngle.toDouble()).toFloat() % 360f, 0f, 1f, 0f)
        drawNode("earth", model, vp)

        // satellites on Keplerian orbits
        for (i in sats.indices) {
            val s = sats[i]
            val m = FloatArray(16)
            Matrix.setIdentityM(m, 0)
            Matrix.rotateM(m, 0, Math.toDegrees(s.raan.toDouble()).toFloat(), 0f, 1f, 0f)
            Matrix.rotateM(m, 0, Math.toDegrees(s.incl.toDouble()).toFloat(), 1f, 0f, 0f)
            val px = cos(s.theta) * s.radius
            val pz = sin(s.theta) * s.radius
            Matrix.translateM(m, 0, px, 0f, pz)
            // face along the direction of travel + gentle tumble
            Matrix.rotateM(m, 0, -Math.toDegrees(s.theta.toDouble()).toFloat() + 90f, 0f, 1f, 0f)
            Matrix.rotateM(m, 0, Math.toDegrees(s.tumbleAngle.toDouble()).toFloat(), 1f, 0f, 0f)
            drawNode("sat${i + 1}", m, vp)
        }
      } catch (t: Throwable) {
        android.util.Log.e("EarthView", "render failed", t)
      }
    }

    private fun drawNode(nodeName: String, model: FloatArray, vp: FloatArray) {
        val model0 = currentModel ?: return
        val node = model0.nodes.find { it.name == nodeName } ?: return
        if (node.meshIndex < 0 || node.meshIndex >= model0.meshes.size) return
        val mvp = FloatArray(16)
        Matrix.multiplyMM(mvp, 0, vp, 0, model, 0)

        GLES20.glUseProgram(texProgram)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
        GLES20.glUniformMatrix4fv(uNormalMat, 1, false, model, 0)
        GLES20.glUniform3f(uLightDir, 0.62f, 0.30f, 0.72f)
        GLES20.glUniform1i(uTex, 0)

        for (item in drawItems[node.meshIndex].orEmpty()) {
            if (item.alphaBlend) {
                GLES20.glEnable(GLES20.GL_BLEND)
                GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            } else {
                GLES20.glDisable(GLES20.GL_BLEND)
            }
            if (item.doubleSided) GLES20.glDisable(GLES20.GL_CULL_FACE)
            else GLES20.glEnable(GLES20.GL_CULL_FACE)

            GLES20.glUniform4fv(uBaseColor, 1, item.color, 0)
            if (item.textureId != 0) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, item.textureId)
                GLES20.glUniform1f(uUseTex, 1f)
            } else {
                GLES20.glUniform1f(uUseTex, 0f)
            }

            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, item.vbo)
            GLES20.glEnableVertexAttribArray(aTexPos)
            GLES20.glVertexAttribPointer(aTexPos, 3, GLES20.GL_FLOAT, false, 32, 0)
            GLES20.glEnableVertexAttribArray(aTexNormal)
            GLES20.glVertexAttribPointer(aTexNormal, 3, GLES20.GL_FLOAT, false, 32, 12)
            GLES20.glEnableVertexAttribArray(aTexUv)
            GLES20.glVertexAttribPointer(aTexUv, 2, GLES20.GL_FLOAT, false, 32, 24)
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, item.ibo)
            GLES20.glDrawElements(GLES20.GL_TRIANGLES, item.count, GLES20.GL_UNSIGNED_SHORT, 0)
            GLES20.glDisableVertexAttribArray(aTexPos)
            GLES20.glDisableVertexAttribArray(aTexNormal)
            GLES20.glDisableVertexAttribArray(aTexUv)
        }
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
    }

    private fun drawStars(vp: FloatArray) {
        val sb = starBuffer ?: return
        GLES20.glUseProgram(starProgram)
        GLES20.glUniformMatrix4fv(uStarMvp, 1, false, vp, 0)
        GLES20.glUniform4f(uStarColor, 1f, 1f, 1f, 0.85f)
        sb.position(0)
        GLES20.glEnableVertexAttribArray(aStarPos)
        GLES20.glVertexAttribPointer(aStarPos, 3, GLES20.GL_FLOAT, false, 12, sb)
        GLES20.glDrawArrays(GLES20.GL_POINTS, 0, STAR_COUNT)
        GLES20.glDisableVertexAttribArray(aStarPos)
    }

    private fun uploadModel(model: GltfModel) {
        drawItems.clear()
        for ((id, texId) in madeTextures) GLES20.glDeleteTextures(1, intArrayOf(texId), 0)
        madeTextures.clear()

        for (meshIndex in model.meshes.indices) {
            val items = mutableListOf<DrawItem>()
            for (p in model.meshes[meshIndex]) {
                val n = p.positions.size / 3
                val vb = ByteBuffer.allocateDirect(n * 32).order(ByteOrder.nativeOrder()).asFloatBuffer()
                for (i in 0 until n) {
                    vb.put(p.positions, i * 3, 3)
                    vb.put(p.normals, i * 3, 3)
                    vb.put(p.uvs, i * 2, 2)
                }
                vb.position(0)
                val ib = ByteBuffer.allocateDirect(p.indices.size * 2)
                    .order(ByteOrder.nativeOrder()).asShortBuffer()
                ib.put(p.indices)
                ib.position(0)
                // GPU buffers (VBO/IBO): client-side arrays get corrupted during
                // motion on some drivers — this is the "shape wobble" fix.
                val vboIds = IntArray(1)
                GLES20.glGenBuffers(1, vboIds, 0)
                GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboIds[0])
                GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, n * 32, vb, GLES20.GL_STATIC_DRAW)
                val iboIds = IntArray(1)
                GLES20.glGenBuffers(1, iboIds, 0)
                GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, iboIds[0])
                GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, p.indices.size * 2, ib, GLES20.GL_STATIC_DRAW)
                items.add(DrawItem(vboIds[0], iboIds[0], p.indices.size, textureFor(p), p.baseColor, p.doubleSided, p.alphaBlend))
            }
            drawItems[meshIndex] = items
        }
    }

    private fun textureFor(p: GltfPrimitive): Int {
        val bmp = p.texture ?: return 0
        val key = System.identityHashCode(p.texture)
        madeTextures[key]?.let { return it }
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ids[0])
        // power-of-two scale keeps REPEAT + mipmaps valid on GLES2
        val isPot = bmp.width > 0 && (bmp.width and (bmp.width - 1)) == 0 &&
            bmp.height > 0 && (bmp.height and (bmp.height - 1)) == 0
        // cap at 2048x1024: 4K textures can exhaust GPU memory on weak drivers
        val scaled = if (isPot && bmp.width <= 2048) bmp
            else android.graphics.Bitmap.createScaledBitmap(bmp, 2048, 1024, true)
        android.opengl.GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, scaled, 0)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT)
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
        madeTextures[key] = ids[0]
        return ids[0]
    }

    private fun buildStars(): FloatBuffer {
        val fb = ByteBuffer.allocateDirect(STAR_COUNT * 12).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val rnd = java.util.Random(20260614)
        for (i in 0 until STAR_COUNT) {
            var x: Float; var y: Float; var z: Float; var l: Float
            do {
                x = rnd.nextFloat() * 2f - 1f
                y = rnd.nextFloat() * 2f - 1f
                z = rnd.nextFloat() * 2f - 1f
                l = x * x + y * y + z * z
            } while (l > 1f || l < 0.05f)
            val inv = 38f / kotlin.math.sqrt(l)
            fb.put(x * inv); fb.put(y * inv); fb.put(z * inv)
        }
        fb.position(0)
        return fb
    }

    companion object {
        private const val IDLE_SPIN = 0.22f          // rad/s — slow visible day-rotation
        private const val TILT_DEG = 23.4f
        private const val STAR_COUNT = 420

        private fun kepler(radius: Float): Float {
            // circular orbit speed from gravity: omega = sqrt(GM / r^3)
            val gm = 0.243f
            return kotlin.math.sqrt(gm / (radius * radius * radius))
        }

        private fun makeProgram(vert: String, frag: String): Int {
            fun compile(type: Int, src: String): Int {
                val id = GLES20.glCreateShader(type)
                GLES20.glShaderSource(id, src)
                GLES20.glCompileShader(id)
                return id
            }
            val vs = compile(GLES20.GL_VERTEX_SHADER, vert)
            val fs = compile(GLES20.GL_FRAGMENT_SHADER, frag)
            val prog = GLES20.glCreateProgram()
            GLES20.glAttachShader(prog, vs)
            GLES20.glAttachShader(prog, fs)
            GLES20.glLinkProgram(prog)
            return prog
        }

        private const val TEX_VERT = """
            attribute vec3 aPos;
            attribute vec3 aNormal;
            attribute vec2 aUv;
            uniform mat4 uMvp;
            uniform mat4 uModel;
            uniform mat4 uNormalMat;
            varying vec3 vNormal;
            varying vec2 vUv;
            void main() {
                vNormal = normalize(mat3(uNormalMat) * aNormal);
                vUv = aUv;
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """

        private const val TEX_FRAG = """
            precision mediump float;
            varying vec3 vNormal;
            varying vec2 vUv;
            uniform vec3 uLightDir;
            uniform vec4 uBaseColor;
            uniform sampler2D uTex;
            uniform float uUseTex;
            void main() {
                vec3 n = normalize(vNormal);
                vec3 l = normalize(uLightDir);
                float diff = max(dot(n, l), 0.0);
                vec3 viewDir = vec3(0.0, 0.0, 1.0);
                vec3 h = normalize(l + viewDir);
                float spec = pow(max(dot(n, h), 0.0), 26.0) * 0.30;
                float rim = pow(1.0 - max(dot(n, viewDir), 0.0), 2.2) * 0.22;
                vec4 base = uBaseColor;
                if (uUseTex > 0.5) base *= texture2D(uTex, vUv);
                vec3 col = base.rgb * (0.20 + diff * 0.95) + vec3(spec + rim * 0.5);
                gl_FragColor = vec4(col, base.a);
            }
        """

        private const val STAR_VERT = """
            attribute vec3 aPos;
            uniform mat4 uMvp;
            void main() {
                gl_Position = uMvp * vec4(aPos, 1.0);
                gl_PointSize = 2.2;
            }
        """

        private const val STAR_FRAG = """
            precision mediump float;
            uniform vec4 uColor;
            void main() {
                gl_FragColor = uColor;
            }
        """
    }
}
