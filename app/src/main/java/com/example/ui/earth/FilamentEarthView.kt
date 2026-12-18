package com.example.ui.earth

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.Matrix
import android.os.SystemClock
import android.view.Choreographer
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.Surface
import android.view.SurfaceView
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.Skybox
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import java.io.File
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * The earth globe rendered by Google Filament — a real PBR 3D engine — with
 * a real multi-layer GLB model (surface + night lights + clouds + atmosphere).
 *
 * Physical motion (kept from the original prototype, now engine-grade):
 *  - inertial globe spin: drag imparts angular velocity, friction decays it,
 *    a slow idle day-rotation returns; fixed 23.4° axial tilt; the cloud
 *    shell drifts at a slightly different rate (real weather behaviour)
 *  - satellites on Keplerian orbits (omega = sqrt(GM / r^3)) with tumble
 *  - pinch zoom, drag momentum, double-tap reset
 */
class FilamentEarthView(context: Context) : SurfaceView(context) {

    /** Status messages for the screen overlay. */
    var onStatus: ((String) -> Unit)? = null

    /** False when the engine failed to initialize (e.g. no GLES3 support). */
    var engineOk = false
        private set

    /** Technical detail of the initialization failure (stage + exception). */
    var lastError: String? = null
        private set

    private var engine: Engine? = null
    private var renderer: Renderer? = null
    private var scene: Scene? = null
    private var view: View? = null
    private var camera: Camera? = null
    private var swapChain: SwapChain? = null
    private var uiHelper: UiHelper? = null
    private var assetLoader: AssetLoader? = null
    private var materialProvider: UbershaderProvider? = null
    private var resourceLoader: ResourceLoader? = null
    private var asset: FilamentAsset? = null
    private var sunEntity = 0
    private var fillEntity = 0
    private var cameraEntity = 0
    private var destroyed = false

    // named model parts
    private var eEarth = 0
    private var eClouds = 0
    private var eAtmosphere = 0
    private val eSats = IntArray(3)

    // ---- physics state (UI thread writes, GL/choreographer thread reads) ----
    @Volatile private var dragging = false
    @Volatile private var cameraDistance = 3.9f
    @Volatile private var spinVel = IDLE_SPIN
    @Volatile private var elevationDeg = 14f
    private var spinAngle = 0f
    private var lastFrame = 0L

    private class Sat(val radius: Float, val incl: Float, val raan: Float, var theta: Float, val omega: Float, val tumble: Float, var tumbleAngle: Float = 0f)

    private val sats = listOf(
        Sat(1.42f, 0.35f, 0.4f, 0.0f, kepler(1.42f), 0.45f),
        Sat(1.72f, -0.55f, 1.9f, 2.1f, kepler(1.72f), -0.32f),
        Sat(2.05f, 0.22f, 3.6f, 4.2f, kepler(2.05f), 0.28f)
    )

    // ---- render loop (declared before init so the first frame is queued) ----
    private val choreographer = Choreographer.getInstance()
    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (destroyed) return
            choreographer.postFrameCallback(this)
            renderFrame(frameTimeNanos)
        }
    }

    init {
        var stage = "init"
        try {
            Filament.init()
            stage = "engine"
            // explicit OpenGL backend — auto-picking Vulkan breaks on some
            // Android 12 GPU drivers (e.g. Exynos/Mali)
            val eng = Engine.create(Engine.Backend.OPENGL)
            engine = eng
            stage = "renderer"
            renderer = eng.createRenderer()
            scene = eng.createScene()
            view = eng.createView()
            cameraEntity = EntityManager.get().create()
            camera = eng.createCamera(cameraEntity)

            view?.apply {
                blendMode = View.BlendMode.OPAQUE
                antiAliasing = View.AntiAliasing.FXAA
                isPostProcessingEnabled = true
            }
            camera?.let { cam -> view?.camera = cam }
            // dark space background
            scene?.skybox = Skybox.Builder().color(0.012f, 0.018f, 0.045f, 1f).build(eng)

            // sun + soft fill (physical lighting, tone mapping handles the rest)
            sunEntity = EntityManager.get().create()
            LightManager.Builder(LightManager.Type.SUN)
                .intensity(55_000f)
                .color(1.0f, 0.97f, 0.92f)
                .direction(0.55f, -0.32f, -0.72f)
                .build(eng, sunEntity)
            fillEntity = EntityManager.get().create()
            LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .intensity(3_500f)
                .color(0.5f, 0.62f, 0.85f)
                .direction(-0.5f, 0.25f, 0.65f)
                .build(eng, fillEntity)
            scene?.addEntity(sunEntity)
            scene?.addEntity(fillEntity)

            stage = "ui-helper"
            val helper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
            uiHelper = helper
            helper.renderCallback = object : UiHelper.RendererCallback {
                override fun onNativeWindowChanged(surface: Surface) {
                    if (destroyed) return
                    swapChain?.let { eng.destroySwapChain(it) }
                    swapChain = eng.createSwapChain(surface)
                }

                override fun onDetachedFromSurface() {
                    swapChain?.let { eng.destroySwapChain(it); swapChain = null }
                }

                override fun onResized(width: Int, height: Int) {
                    if (destroyed || width == 0 || height == 0) return
                    view?.viewport = Viewport(0, 0, width, height)
                    camera?.setProjection(
                        45.0,
                        width.toDouble() / height.toDouble(),
                        0.1,
                        200.0,
                        Camera.Fov.VERTICAL
                    )
                }
            }
            helper.attachTo(this)

            stage = "gltfio"
            val provider = UbershaderProvider(eng)
            materialProvider = provider
            assetLoader = AssetLoader(eng, provider, EntityManager.get())
            resourceLoader = ResourceLoader(eng)
            engineOk = true
        } catch (t: Throwable) {
            // e.g. emulator without a working GLES3 driver — report instead of crash
            lastError = "$stage: ${t.javaClass.simpleName}: ${t.message}"
            onStatus?.invoke("engine-error")
        }

        choreographer.postFrameCallback(frameCallback)
    }

    /** Parse + add the GLB model (main thread; ~100ms for a few MB). */
    fun loadModel(file: File) {
        if (engine == null || destroyed || asset != null) return
        try {
            val bytes = file.readBytes()
            val buf = java.nio.ByteBuffer.allocateDirect(bytes.size).put(bytes)
            buf.rewind()
            val a = assetLoader?.createAsset(buf) ?: return
            asset = a
            a.releaseSourceData()
            resourceLoader?.loadResources(a)   // uploads textures
            for (e in a.entities) scene?.addEntity(e)
            eEarth = entityByName("earth")
            eClouds = entityByName("clouds")
            eAtmosphere = entityByName("atmosphere")
            for (i in eSats.indices) eSats[i] = entityByName("sat${i + 1}")
            onStatus?.invoke("ready")
        } catch (t: Throwable) {
            onStatus?.invoke("model-error")
        }
    }

    private fun entityByName(name: String): Int {
        val a = asset ?: return 0
        for (e in a.entities) if (a.getName(e) == name) return e
        return 0
    }

    private fun setTransform(entity: Int, m: FloatArray) {
        if (entity == 0) return
        val eng = engine ?: return
        val inst = eng.transformManager.getInstance(entity)
        if (inst != 0) eng.transformManager.setTransform(inst, m)
    }

    // ---- interaction ----
    fun onDrag(dx: Float, dy: Float) {
        spinVel = (spinVel * 0.35f + -dx * 0.11f).coerceIn(-11f, 11f)
        elevationDeg = (elevationDeg + dy * 0.18f).coerceIn(-28f, 58f)
    }

    fun resetView() {
        cameraDistance = 3.9f
        elevationDeg = 14f
    }

    private var lastX = 0f
    private var lastY = 0f
    private var downTime = 0L
    private var moved = 0f
    private var lastTapAt = 0L

    private val scaleDetector = ScaleGestureDetector(context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                cameraDistance = (cameraDistance / d.scaleFactor).coerceIn(2.5f, 8f)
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
                dragging = true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!scaleDetector.isInProgress && event.pointerCount == 1) {
                    val dx = event.x - lastX
                    val dy = event.y - lastY
                    lastX = event.x; lastY = event.y
                    moved += kotlin.math.abs(dx) + kotlin.math.abs(dy)
                    onDrag(dx, dy)
                }
            }
            MotionEvent.ACTION_UP -> {
                dragging = false
                val now = SystemClock.elapsedRealtime()
                if (moved < 40 && now - downTime < 250) {
                    if (now - lastTapAt < 320) {
                        resetView()
                        lastTapAt = 0
                    } else {
                        lastTapAt = now
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return true
    }

    private fun renderFrame(frameTimeNanos: Long) {
        val eng = engine ?: return
        val sc = swapChain ?: return
        val v = view ?: return
        val r = renderer ?: return

        // ---- integrate physics ----
        val now = SystemClock.elapsedRealtime()
        val dt = if (lastFrame == 0L) 0.016f else ((now - lastFrame) / 1000f).coerceAtMost(0.05f)
        lastFrame = now
        if (!dragging) {
            val k = 1f - exp(-dt * 0.45f)
            spinVel += (IDLE_SPIN - spinVel) * k
        }
        spinAngle += spinVel * dt
        for (s in sats) {
            s.theta += s.omega * dt
            s.tumbleAngle += s.tumble * dt
        }

        // ---- camera ----
        val elev = Math.toRadians(elevationDeg.toDouble())
        val cy = sin(elev) * cameraDistance.toDouble()
        val cz = cos(elev) * cameraDistance.toDouble()
        camera?.lookAt(0.0, cy, cz, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0)

        // ---- transforms: tilt 23.4°, spin about the tilted axis ----
        val m = FloatArray(16)
        Matrix.setIdentityM(m, 0)
        Matrix.rotateM(m, 0, -TILT_DEG, 1f, 0f, 0f)
        Matrix.rotateM(m, 0, Math.toDegrees(spinAngle.toDouble()).toFloat() % 360f, 0f, 1f, 0f)
        setTransform(eEarth, m)

        Matrix.setIdentityM(m, 0)
        Matrix.rotateM(m, 0, -TILT_DEG, 1f, 0f, 0f)
        Matrix.rotateM(m, 0, Math.toDegrees((spinAngle * 0.93f).toDouble()).toFloat() % 360f, 0f, 1f, 0f)
        setTransform(eClouds, m)

        Matrix.setIdentityM(m, 0)
        Matrix.rotateM(m, 0, -TILT_DEG, 1f, 0f, 0f)
        setTransform(eAtmosphere, m)

        for (i in sats.indices) {
            val s = sats[i]
            Matrix.setIdentityM(m, 0)
            Matrix.rotateM(m, 0, Math.toDegrees(s.raan.toDouble()).toFloat(), 0f, 1f, 0f)
            Matrix.rotateM(m, 0, Math.toDegrees(s.incl.toDouble()).toFloat(), 1f, 0f, 0f)
            Matrix.translateM(m, 0, cos(s.theta) * s.radius, 0f, sin(s.theta) * s.radius)
            Matrix.rotateM(m, 0, -Math.toDegrees(s.theta.toDouble()).toFloat() + 90f, 0f, 1f, 0f)
            Matrix.rotateM(m, 0, Math.toDegrees(s.tumbleAngle.toDouble()).toFloat(), 1f, 0f, 0f)
            setTransform(eSats[i], m)
        }

        if (r.beginFrame(sc, frameTimeNanos)) {
            r.render(v)
            r.endFrame()
        }
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        choreographer.removeFrameCallback(frameCallback)
        try {
            val eng = engine ?: return
            uiHelper?.detach()
            asset?.let { assetLoader?.destroyAsset(it) }
            asset = null
            resourceLoader?.destroy()
            resourceLoader = null
            materialProvider?.destroy()
            assetLoader = null
            if (sunEntity != 0) { eng.destroyEntity(sunEntity); EntityManager.get().destroy(sunEntity) }
            if (fillEntity != 0) { eng.destroyEntity(fillEntity); EntityManager.get().destroy(fillEntity) }
            if (cameraEntity != 0) {
                eng.destroyCameraComponent(cameraEntity)
                EntityManager.get().destroy(cameraEntity)
            }
            swapChain?.let { eng.destroySwapChain(it) }
            swapChain = null
            renderer?.let { eng.destroyRenderer(it) }
            view?.let { eng.destroyView(it) }
            scene?.let { eng.destroyScene(it) }
            eng.destroy()
        } catch (_: Throwable) {
        } finally {
            engine = null
        }
    }

    override fun onDetachedFromWindow() {
        destroy()
        super.onDetachedFromWindow()
    }

    companion object {
        private const val IDLE_SPIN = 0.22f          // rad/s — slow visible day-rotation
        private const val TILT_DEG = 23.4f

        private fun kepler(radius: Float): Float {
            // circular orbit from gravity: omega = sqrt(GM / r^3)
            val gm = 0.243f
            return kotlin.math.sqrt(gm / (radius * radius * radius))
        }
    }
}
