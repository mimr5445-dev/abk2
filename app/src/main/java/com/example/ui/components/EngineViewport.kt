package com.example.ui.components

import android.opengl.GLSurfaceView
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.engine.gl.EngineRenderer
import com.example.engine.model.RenderStats
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RadarCyan
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.TelemetryEmerald
import com.example.ui.theme.ThermalCrimson
import java.util.Locale
import kotlin.math.hypot

@Composable
fun EngineViewport(
    renderer: EngineRenderer,
    activeRendering: Boolean,
    interactive: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val glSurfaceView = remember(context, renderer) {
        val view = GLSurfaceView(context).apply {
            setEGLContextClientVersion(2)
            setEGLConfigChooser(8, 8, 8, 8, 16, 0)
            preserveEGLContextOnPause = true
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }

        val scaleDetector = ScaleGestureDetector(
            context,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    renderer.onZoom(detector.scaleFactor)
                    return true
                }
            }
        )

        var downX = 0f
        var downY = 0f
        var lastX = 0f
        var lastY = 0f
        var moved = false
        var multiTouchUsed = false

        view.setOnTouchListener { v, event ->
            if (v.tag != true) return@setOnTouchListener false
            scaleDetector.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    lastX = event.x
                    lastY = event.y
                    moved = false
                    multiTouchUsed = false
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    multiTouchUsed = true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!scaleDetector.isInProgress && event.pointerCount == 1 && !multiTouchUsed) {
                        val dx = event.x - lastX
                        val dy = event.y - lastY
                        if (hypot((event.x - downX).toDouble(), (event.y - downY).toDouble()) > 16.0) {
                            moved = true
                        }
                        if (moved) {
                            renderer.onDrag(dx, dy)
                        }
                        lastX = event.x
                        lastY = event.y
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved && !multiTouchUsed) {
                        renderer.onTap(event.x, event.y)
                        v.performClick()
                    }
                }
            }
            true
        }
        view
    }

    DisposableEffect(lifecycleOwner, glSurfaceView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glSurfaceView.onResume()
                Lifecycle.Event.ON_PAUSE -> glSurfaceView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    AndroidView(
        factory = { glSurfaceView },
        update = { view ->
            view.tag = interactive
            val targetMode = if (activeRendering) {
                GLSurfaceView.RENDERMODE_CONTINUOUSLY
            } else {
                GLSurfaceView.RENDERMODE_WHEN_DIRTY
            }
            if (view.renderMode != targetMode) {
                view.renderMode = targetMode
            }
        },
        modifier = modifier.testTag("engine_gl_viewport")
    )
}

@Composable
fun TelemetryHudPill(
    stats: RenderStats,
    gpuBadge: String,
    historyMs: List<Float>,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val toggleDesc = stringResource(R.string.hud_toggle_stats)
    val fpsColor = when {
        stats.fps >= 48f -> TelemetryEmerald
        stats.fps >= 28f -> SignalAmber
        stats.fps > 0.5f -> ThermalCrimson
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.84f))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.85f), RoundedCornerShape(14.dp))
            .semantics { contentDescription = toggleDesc }
            .clickable(onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("telemetry_hud_pill")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(fpsColor)
            )
            Text(
                text = "${"%.0f".format(Locale.US, stats.fps)} FPS",
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = fpsColor
            )
            Text(
                text = "${"%.1f".format(Locale.US, stats.frameTimeMs)} ms",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.9f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = gpuBadge,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }

        if (expanded) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${stats.triangleCount} ${stringResource(R.string.hud_triangles_label)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${stats.drawCalls} ${stringResource(R.string.hud_draws_label)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (stats.activeParticles > 0) {
                    Text(
                        text = "${stats.activeParticles} ${stringResource(R.string.hud_particles_label)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = SignalAmber
                    )
                }
            }
            if (historyMs.size >= 2) {
                Spacer(modifier = Modifier.height(5.dp))
                FrameTimeSparkline(
                    samplesMs = historyMs,
                    showGuides = false,
                    modifier = Modifier
                        .width(178.dp)
                        .height(28.dp)
                )
            }
        }
    }
}

@Composable
fun FrameTimeSparkline(
    samplesMs: List<Float>,
    showGuides: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val maxVal = maxOf(42f, (samplesMs.maxOrNull() ?: 33f) * 1.15f)

        if (showGuides) {
            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
            val y60 = h * (1f - 16.6f / maxVal)
            val y30 = h * (1f - 33.3f / maxVal)
            drawLine(
                color = TelemetryEmerald.copy(alpha = 0.45f),
                start = Offset(0f, y60),
                end = Offset(w, y60),
                strokeWidth = 1.5f,
                pathEffect = dash
            )
            drawLine(
                color = SignalAmber.copy(alpha = 0.45f),
                start = Offset(0f, y30),
                end = Offset(w, y30),
                strokeWidth = 1.5f,
                pathEffect = dash
            )
        }

        if (samplesMs.size < 2) return@Canvas
        val strokePath = Path()
        val fillPath = Path()
        val stepX = w / (samplesMs.size - 1).coerceAtLeast(1)

        samplesMs.forEachIndexed { idx, ms ->
            val x = idx * stepX
            val y = (h * (1f - (ms / maxVal).coerceIn(0f, 1f))).coerceIn(2f, h - 2f)
            if (idx == 0) {
                strokePath.moveTo(x, y)
                fillPath.moveTo(x, h)
                fillPath.lineTo(x, y)
            } else {
                strokePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(w, h)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(RadarCyan.copy(alpha = 0.32f), Color.Transparent)
            )
        )
        drawPath(
            path = strokePath,
            color = RadarCyan,
            style = Stroke(width = if (showGuides) 3f else 2f, cap = StrokeCap.Round)
        )
    }
}
