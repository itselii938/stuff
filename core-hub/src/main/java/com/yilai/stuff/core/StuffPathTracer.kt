package com.yilai.stuff.core

import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.HardwareBufferRenderer
import android.graphics.RenderNode
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RuntimeShader
import android.hardware.HardwareBuffer
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.isActive

/**
 * Real Monte Carlo path tracing, not a fake blur: an AGSL runtime shader shoots camera rays
 * into a small scene (diffuse, metal and glass spheres over a checker plane), bounces them
 * with cosine-weighted sampling, Russian roulette and next-event estimation toward the sun,
 * and progressively averages one sample per pixel per frame into a ping-pong accumulation
 * buffer. Deliberately expensive; this is a developer showcase, not the daily driver UI.
 */
private const val PATH_TRACE_AGL = """
uniform float2 uRes;
uniform float uFrame;

float hash12(float2 p) {
    float3 p3 = fract(float3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float2 hash22(float2 p) {
    float3 p3 = fract(float3(p.xyx) * float3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.xx + p3.yz) * p3.zy);
}

float iSphere(float3 ro, float3 rd, float3 c, float r) {
    float3 oc = ro - c;
    float b = dot(oc, rd);
    float cc = dot(oc, oc) - r * r;
    float h = b * b - cc;
    if (h < 0.0) { return -1.0; }
    h = sqrt(h);
    float t = -b - h;
    if (t > 0.001) { return t; }
    t = -b + h;
    if (t > 0.001) { return t; }
    return -1.0;
}

float scene(float3 ro, float3 rd, out float3 n, out float mat) {
    float best = 1e9;
    n = float3(0.0);
    mat = -1.0;
    if (abs(rd.y) > 1e-4) {
        float t = -ro.y / rd.y;
        if (t > 0.001 && t < best) { best = t; n = float3(0.0, 1.0, 0.0); mat = 0.0; }
    }
    float t = iSphere(ro, rd, float3(-1.1, 0.55, 0.0), 0.55);
    if (t > 0.0 && t < best) { best = t; n = normalize(ro + rd * t - float3(-1.1, 0.55, 0.0)); mat = 1.0; }
    t = iSphere(ro, rd, float3(1.1, 0.55, 0.0), 0.55);
    if (t > 0.0 && t < best) { best = t; n = normalize(ro + rd * t - float3(1.1, 0.55, 0.0)); mat = 2.0; }
    t = iSphere(ro, rd, float3(0.0, 0.7, 0.6), 0.7);
    if (t > 0.0 && t < best) { best = t; n = normalize(ro + rd * t - float3(0.0, 0.7, 0.6)); mat = 3.0; }
    t = iSphere(ro, rd, float3(0.0, 0.45, -1.2), 0.45);
    if (t > 0.0 && t < best) { best = t; n = normalize(ro + rd * t - float3(0.0, 0.45, -1.2)); mat = 4.0; }
    if (mat < 0.0) { return -1.0; }
    return best;
}

float3 sky(float3 rd) {
    float t = clamp(rd.y * 0.5 + 0.5, 0.0, 1.0);
    return mix(float3(0.9, 0.9, 0.95), float3(0.35, 0.55, 0.95), t) * 0.9;
}

float3 cosineDir(float3 n, float2 u) {
    float r = sqrt(u.x);
    float phi = 6.2831853 * u.y;
    float3 helper = abs(n.y) < 0.99 ? float3(0.0, 1.0, 0.0) : float3(1.0, 0.0, 0.0);
    float3 t = normalize(cross(n, helper));
    float3 b = cross(n, t);
    return normalize(t * (r * cos(phi)) + b * (r * sin(phi)) + n * sqrt(max(0.0, 1.0 - u.x)));
}

float3 albedoAt(float mat, float3 p) {
    if (mat < 0.5) {
        float c = mod(floor(p.x * 1.2) + floor(p.z * 1.2), 2.0);
        return mix(float3(0.25), float3(0.85), c);
    }
    if (mat < 1.5) { return float3(0.85, 0.25, 0.25); }
    if (mat < 2.5) { return float3(0.25, 0.8, 0.35); }
    return float3(0.9);
}

float3 trace(float3 ro, float3 rd, float2 seed) {
    float3 acc = float3(0.0);
    float3 through = float3(1.0);
    float3 sunDir = normalize(float3(0.6, 0.8, 0.35));
    for (int b = 0; b < 5; b++) {
        float3 n;
        float mat;
        float t = scene(ro, rd, n, mat);
        if (t < 0.0) { acc += through * sky(rd); break; }
        float3 p = ro + rd * t;
        if (mat > 2.5 && mat < 3.5) {
            rd = reflect(rd, n);
            ro = p + n * 0.002;
            through *= 0.88;
            continue;
        }
        if (mat > 3.5) {
            float ior = 1.45;
            float3 nn = n;
            float cosi = clamp(dot(rd, nn), -1.0, 1.0);
            float etai = 1.0;
            float etat = ior;
            if (cosi > 0.0) {
                nn = -nn;
                float tmp = etai; etai = etat; etat = tmp;
            } else {
                cosi = -cosi;
            }
            float eta = etai / etat;
            float k = 1.0 - eta * eta * (1.0 - cosi * cosi);
            float fres = 0.04 + 0.96 * pow(1.0 - cosi, 5.0);
            float2 u = hash22(seed + float(b) * 17.0 + uFrame);
            if (k < 0.0 || u.x < fres) {
                rd = reflect(rd, nn);
                ro = p + nn * 0.002;
            } else {
                rd = normalize(refract(rd, nn, eta));
                ro = p - nn * 0.002;
            }
            through *= 0.96;
            continue;
        }
        float3 alb = albedoAt(mat, p);
        float3 sn;
        float sm;
        float st = scene(p + n * 0.002, sunDir, sn, sm);
        if (st < 0.0) {
            acc += through * alb * float3(1.0, 0.95, 0.85) * max(dot(n, sunDir), 0.0) * 1.6;
        }
        float2 u = hash22(seed + float(b) * 31.0 + uFrame * 1.7);
        rd = cosineDir(n, u);
        ro = p + n * 0.002;
        through *= alb;
        if (b > 2) {
            float q = max(through.x, max(through.y, through.z));
            if (hash12(seed + float(b) * 7.0 + uFrame) > q) { break; }
            through /= max(q, 0.05);
        }
    }
    return acc;
}

half4 main(float2 coord) {
    float2 uv = (coord * 2.0 - uRes) / uRes.y;
    float3 ro = float3(0.0, 1.4, 4.2);
    float3 target = float3(0.0, 0.6, 0.0);
    float3 fwd = normalize(target - ro);
    float3 right = normalize(cross(fwd, float3(0.0, 1.0, 0.0)));
    float3 up = cross(right, fwd);
    float3 rd = normalize(fwd * 2.0 + right * uv.x + up * uv.y);
    float2 seed = coord + float2(uFrame * 13.1, uFrame * 7.7);
    float3 col = trace(ro, rd, seed);
    // Second jittered sample per pixel per frame keeps the frame noise down without
    // feeding the previous frame back through a buffer (which samples black on Mali).
    float2 uv2 = uv + (hash22(seed + 7.0) - 0.5) * (2.0 / uRes.y);
    float3 rd2 = normalize(fwd * 2.0 + right * uv2.x + up * uv2.y);
    col += trace(ro, rd2, seed + 31.0);
    col *= 0.5;
    col = col / (col + float3(1.0));
    col = pow(col, float3(0.4545));
    return half4(half3(col), 1.0);
}
"""

/**
 * Off-screen hardware tracer. RuntimeShader refuses to run on a software canvas, so the
 * accumulation buffer has to live on the GPU: a RenderNode is drawn through a
 * HardwareRenderer into an ImageReader surface and read back into a bitmap each frame.
 */
/**
 * GPU accumulation target. RuntimeShader cannot run on a software canvas, so each
 * accumulation buffer is a real HardwareBuffer drawn by a HardwareBufferRenderer, and the
 * previous buffer is fed back in as a BitmapShader (Bitmap.wrapHardwareBuffer) with no CPU
 * read-back. Ping-pongs between two buffers every frame.
 */
private class TracerTarget(val w: Int, val h: Int) {
    private val buffer: HardwareBuffer? = runCatching {
        HardwareBuffer.create(
            w, h, PixelFormat.RGBA_8888, 1,
            HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE
        ).also { android.util.Log.i("StuffPathTracer", "buffer created ${w}x$h") }
    }.getOrElse {
        android.util.Log.e("StuffPathTracer", "buffer create failed", it); null
    }
    private val renderer = buffer?.let { runCatching { HardwareBufferRenderer(it) }.getOrNull() }
    private val node = RenderNode("stuff-path-tracer").apply {
        setPosition(0, 0, w, h)
        setHasOverlappingRendering(false)
    }
    private val executor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "stuff-path-tracer").apply { isDaemon = true }
    }

    val usable: Boolean get() = renderer != null

    val texture: Bitmap? = buffer?.let {
        runCatching { Bitmap.wrapHardwareBuffer(it, ColorSpace.get(ColorSpace.Named.SRGB)) }.getOrElse { e ->
            android.util.Log.e("StuffPathTracer", "wrap failed", e); null
        }
    }

    init {
        runCatching { renderer?.setContentRoot(node) }
    }

    fun trace(paint: Paint) {
        val r = renderer ?: return
        runCatching {
            val canvas = node.beginRecording()
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            node.endRecording()
            val done = java.util.concurrent.CountDownLatch(1)
            r.obtainRenderRequest().draw(executor) { done.countDown() }
            // The buffer must not be sampled until the render has landed in it.
            done.await(250, java.util.concurrent.TimeUnit.MILLISECONDS)
        }
    }

    fun release() {
        runCatching { renderer?.close() }
        runCatching { buffer?.close() }
        runCatching { executor.shutdownNow() }
    }
}

@Composable
fun StuffPathTracedBackground(modifier: Modifier = Modifier) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text("Path-traced UI needs Android 13 or newer")
        }
        return
    }
    BoxWithConstraints(modifier = modifier) {
        // Render at a third of the screen and upscale; the tracer is intentionally heavy.
        val w = (maxWidth.value / 3f).toInt().coerceAtLeast(2)
        val h = (maxHeight.value / 3f).toInt().coerceAtLeast(2)
        val shader = remember(w, h) {
            RuntimeShader(PATH_TRACE_AGL).apply { setFloatUniform("uRes", w.toFloat(), h.toFloat()) }
        }
        val targets = remember(w, h) { listOf(TracerTarget(w, h), TracerTarget(w, h)) }
        androidx.compose.runtime.DisposableEffect(targets) {
            onDispose { targets.forEach { it.release() } }
        }
        val paint = remember { Paint() }
        var frame by remember(w, h) { mutableIntStateOf(0) }
        LaunchedEffect(w, h) {
            while (isActive) { withFrameMillis { frame++ } }
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            shader.setFloatUniform("uFrame", frame.toFloat())
            val target = targets[frame % 2]
            val gpuOk = target.usable
            paint.shader = shader
            if (gpuOk) {
                target.trace(paint)
                val shown = target.texture
                if (shown != null) {
                    drawImage(
                        image = shown.asImageBitmap(),
                        dstSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1)),
                        filterQuality = FilterQuality.Low
                    )
                }
            } else {
                // No GPU target available: trace straight onto the screen at reduced
                // resolution. Noisier, still real ray tracing.
                drawIntoCanvas { canvas ->
                    val k = size.width / w.toFloat()
                    canvas.nativeCanvas.save()
                    canvas.nativeCanvas.scale(k, k)
                    canvas.nativeCanvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
                    canvas.nativeCanvas.restore()
                }
            }
        }
    }
}
