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
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.layout.fillMaxSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * Path-traced UI: the launcher's real interface becomes the traced scene. Every home element
 * registers a slab through [StuffUiScene]; an AGSL Monte Carlo renderer floats those slabs over
 * a matte backdrop, casts real soft shadows from a movable area light, refracts the light
 * through Liquid Glass slabs (IOR 1.45, fresnel glints, edge caustics) and bounces colour off
 * card faces onto the backdrop. Deliberately expensive: full resolution, light-disk-sampled
 * penumbra, two GI bounces, stable stratified sampling. A developer showcase, not the daily
 * driver UI.
 */
private const val PATH_TRACE_AGL = """
uniform float2 uRes;
uniform float uSpp;
uniform float uBounce;
uniform float3 uLight;
uniform float uCount;
uniform float uSRect[80];
uniform float uSParam[60];
uniform float uSColor[60];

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

float3 lightColor() { return float3(1.0, 0.93, 0.80); }
float3 skyAmbient() { return float3(0.105, 0.118, 0.165); }
float3 planeAlb(float2 p) {
    float3 top = float3(0.090, 0.100, 0.142);
    float3 bot = float3(0.044, 0.050, 0.080);
    float3 c = mix(top, bot, clamp(p.y, 0.0, 1.0));
    c += (hash12(p * 733.13) - 0.5) * 0.010;
    return c;
}

float2 slabMin(int i) { return float2(uSRect[i * 4 + 0], uSRect[i * 4 + 1]); }
float2 slabMax(int i) { return float2(uSRect[i * 4 + 2], uSRect[i * 4 + 3]); }
float slabH(int i) { return uSParam[i * 3 + 0]; }
float slabCorner(int i) { return uSParam[i * 3 + 1]; }
float slabGlass(int i) { return uSParam[i * 3 + 2]; }
float3 slabColor(int i) {
    return float3(uSColor[i * 3 + 0], uSColor[i * 3 + 1], uSColor[i * 3 + 2]);
}

float sdRoundRect(float2 p, float2 halfSize, float r) {
    float2 q = abs(p) - halfSize + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

// 2D segment a->b against axis-aligned rect, parameter window [tMin, tMax].
bool segRect(float2 a, float2 b, float2 mn, float2 mx, float tMin, float tMax) {
    float2 d = b - a;
    float lo = tMin;
    float hi = tMax;
    if (abs(d.x) < 1e-6) {
        if (a.x < mn.x || a.x > mx.x) { return false; }
    } else {
        float t1 = (mn.x - a.x) / d.x;
        float t2 = (mx.x - a.x) / d.x;
        if (t1 > t2) { float tmp = t1; t1 = t2; t2 = tmp; }
        lo = max(lo, t1);
        hi = min(hi, t2);
    }
    if (abs(d.y) < 1e-6) {
        if (a.y < mn.y || a.y > mx.y) { return false; }
    } else {
        float t1 = (mn.y - a.y) / d.y;
        float t2 = (mx.y - a.y) / d.y;
        if (t1 > t2) { float tmp = t1; t1 = t2; t2 = tmp; }
        lo = max(lo, t1);
        hi = min(hi, t2);
    }
    return lo <= hi;
}

// Occlusion from P toward the light. Returns rgb transmittance and a glass caustic term in a.
float4 shadowRay(float3 P, float3 Lpos, float2 seed) {
    float3 trans = float3(1.0);
    float caustic = 0.0;
    float dz = Lpos.z - P.z;
    for (int i = 0; i < 20; i++) {
        if (float(i) >= uCount) { break; }
        float h = slabH(i);
        float s0 = (0.0 - P.z) / dz;
        float s1 = (h - P.z) / dz;
        float tMin = max(min(s0, s1), 0.0);
        float tMax = min(max(s0, s1), 1.0);
        if (tMax < tMin) { continue; }
        if (!segRect(P.xy, Lpos.xy, slabMin(i), slabMax(i), tMin, tMax)) { continue; }
        if (slabGlass(i) > 0.5) {
            trans *= float3(0.62, 0.645, 0.72);
            float2 mid = mix(P.xy, Lpos.xy, clamp((tMin + tMax) * 0.5, 0.0, 1.0));
            float2 c = (slabMin(i) + slabMax(i)) * 0.5;
            float2 hw = max((slabMax(i) - slabMin(i)) * 0.5, float2(1e-4));
            float2 q = (mid - c) / hw;
            caustic += 0.42 * exp(-2.2 * dot(q, q));
        } else {
            return float4(0.0, 0.0, 0.0, 0.0);
        }
    }
    return float4(trans, caustic);
}

bool hitBox(float3 ro, float3 rd, int i, out float t, out float3 n) {
    float2 mn = slabMin(i);
    float2 mx = slabMax(i);
    float h = slabH(i);
    float3 bmin = float3(mn.x, mn.y, 0.0);
    float3 bmax = float3(mx.x, mx.y, h);
    float3 inv = 1.0 / rd;
    float3 t0 = (bmin - ro) * inv;
    float3 t1 = (bmax - ro) * inv;
    float3 tsm = min(t0, t1);
    float3 tbg = max(t0, t1);
    float lo = max(max(tsm.x, tsm.y), max(tsm.z, 1e-4));
    float hi = min(min(tbg.x, tbg.y), tbg.z);
    if (lo > hi) { return false; }
    t = lo;
    float3 p = ro + rd * t;
    float3 c = (bmin + bmax) * 0.5;
    float3 d = (p - c) / max(bmax - bmin, float3(1e-5));
    float3 ad = abs(d);
    if (ad.x > ad.y && ad.x > ad.z) { n = float3(sign(d.x), 0.0, 0.0); }
    else if (ad.y > ad.z) { n = float3(0.0, sign(d.y), 0.0); }
    else { n = float3(0.0, 0.0, sign(d.z)); }
    return true;
}

float3 cosineDir(float3 n, float2 u) {
    float r = sqrt(u.x);
    float phi = 6.2831853 * u.y;
    float3 helper = abs(n.y) < 0.99 ? float3(0.0, 1.0, 0.0) : float3(1.0, 0.0, 0.0);
    float3 t = normalize(cross(n, helper));
    float3 b = cross(n, t);
    return normalize(t * (r * cos(phi)) + b * (r * sin(phi)) + n * sqrt(max(0.0, 1.0 - u.x)));
}

float3 directLight(float3 P, float3 n, float2 seed) {
    float2 disk = (hash22(seed) - 0.5) * 2.0;
    disk *= sqrt(hash12(seed + 3.1));
    float3 Lp = float3(uLight.xy + disk * 0.065, uLight.z);
    float3 ld = Lp - P;
    float dist = length(ld);
    float3 ldir = ld / max(dist, 1e-4);
    float4 sh = shadowRay(P, Lp, seed);
    float falloff = 1.0 / (0.32 + dist * dist * 2.6);
    float3 col = sh.rgb * lightColor() * max(dot(n, ldir), 0.0) * falloff * 2.6;
    col += lightColor() * sh.a * falloff * 1.4;
    return col;
}

// Diffuse surface shading: direct + optional two GI bounces of colour bleed.
float3 surfaceShade(float3 P, float3 alb, float2 seed, bool gi) {
    float3 n = float3(0.0, 0.0, 1.0);
    float3 col = alb * (directLight(P, n, seed) + skyAmbient());
    if (!gi || uBounce < 0.5) { return col; }
    float3 thr = alb;
    float3 hp = P;
    float3 hn = n;
    for (int depth = 0; depth < 2; depth++) {
        float3 bdir = cosineDir(hn, hash22(seed + 11.7 + float(depth) * 71.3));
        float best = 1e9;
        int bi = -1;
        float3 bn = float3(0.0);
        for (int i = 0; i < 20; i++) {
            if (float(i) >= uCount) { break; }
            float t;
            float3 nn;
            if (hitBox(hp + hn * 0.002, bdir, i, t, nn) && t < best) {
                best = t;
                bi = i;
                bn = nn;
            }
        }
        if (bi < 0) {
            col += thr * skyAmbient() * 0.85;
            break;
        }
        if (dot(bn, bdir) > 0.0) { bn = -bn; }
        float3 bp = hp + bdir * best;
        float3 bAlb = slabColor(bi);
        col += thr * bAlb * (directLight(bp + bn * 0.002, bn, seed + 19.1 + float(depth) * 13.7) + skyAmbient() * 0.4);
        thr *= bAlb * 0.72;
        hp = bp + bn * 0.002;
        hn = bn;
    }
    return col;
}

// Camera looks straight down through a slab top face (visible through translucent glass).
float3 topShade(int i, float2 uv, float2 seed) {
    float3 alb = slabColor(i);
    float3 P = float3(uv, slabH(i));
    float3 col = alb * (directLight(P, float3(0.0, 0.0, 1.0), seed) + skyAmbient() * 0.7);
    return col;
}

// Liquid Glass slab: curved-edge lensing of the backdrop underneath, fresnel glint toward the
// light and a rim caustic where the edge gathers it. Seen through the real translucent UI.
float3 glassShade(int i, float2 uv, float2 seed) {
    float2 mn = slabMin(i);
    float2 mx = slabMax(i);
    float2 c = (mn + mx) * 0.5;
    float2 hw = max((mx - mn) * 0.5, float2(1e-4));
    float corner = max(slabCorner(i), 0.001);
    float2 lp = uv - c;
    float2 q = abs(lp) - (hw - corner);
    float edgeSd = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0);
    float inner = max(-edgeSd - corner, 0.0);
    float edgeK = exp(-inner / 0.016);
    float2 g2 = float2(sign(lp.x), sign(lp.y));
    if (length(max(q, 0.0)) > 1e-5) {
        g2 = sign(lp) * normalize(max(q, 0.0));
    }
    float3 n = normalize(float3(-g2 * edgeK * 1.30, 1.0));
    float3 rd = float3(0.0, 0.0, -1.0);
    float3 refr = refract(rd, n, 1.0 / 1.45);
    float2 p2 = uv + refr.xy * (slabH(i) / max(-refr.z, 0.25));
    float3 through = surfaceShade(float3(p2, 0.0), planeAlb(p2), seed, false);
    float3 col = through * float3(0.94, 0.96, 1.02) * 1.10;
    float3 toL = normalize(float3(uLight.xy, uLight.z) - float3(uv, slabH(i)));
    float fres = 0.04 + 0.96 * pow(1.0 - max(-dot(rd, n), 0.0), 5.0);
    float glint = pow(max(dot(reflect(rd, n), toL), 0.0), 64.0);
    col += lightColor() * glint * (0.30 + 2.8 * edgeK) * (0.35 + fres);
    col += lightColor() * edgeK * edgeK * 0.24 * max(toL.z, 0.0);
    return col;
}

half4 main(float2 coord) {
    float2 uv = coord / uRes;
    float3 col = float3(0.0);
    int spp = int(uSpp);
    for (int s = 0; s < 16; s++) {
        if (s >= spp) { break; }
        float2 jit = hash22(uv * 913.7 + float(s) * 17.13);
        float2 p = uv + (jit - 0.5) / uRes;
        float2 seed = hash22(uv * 771.3 + float(s) * 31.7);
        int glass = -1;
        int opaque = -1;
        float opaqueH = -1.0;
        for (int i = 0; i < 20; i++) {
            if (float(i) >= uCount) { break; }
            float2 mn = slabMin(i);
            float2 mx = slabMax(i);
            if (p.x < mn.x || p.x > mx.x || p.y < mn.y || p.y > mx.y) { continue; }
            float corner = max(slabCorner(i), 0.001);
            if (sdRoundRect(p - (mn + mx) * 0.5, (mx - mn) * 0.5, corner) > 0.0) { continue; }
            if (slabGlass(i) > 0.5) {
                if (glass < 0) { glass = i; }
            } else if (slabH(i) > opaqueH) {
                opaqueH = slabH(i);
                opaque = i;
            }
        }
        if (glass >= 0) {
            col += glassShade(glass, p, seed);
        } else if (opaque >= 0) {
            col += topShade(opaque, p, seed);
        } else {
            col += surfaceShade(float3(p, 0.0), planeAlb(p), seed, true);
        }
    }
    col /= float(max(spp, 1));
    col = col / (col + float3(1.0));
    col = pow(col, float3(0.4545));
    return half4(half3(col), 1.0);
}
"""

/**
 * GPU render target. RuntimeShader refuses to run on a software canvas, so the traced frame is
 * drawn by a HardwareBufferRenderer into a HardwareBuffer and sampled as a bitmap.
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
            // Full quality frames are slow on purpose; never sample a half-written buffer.
            done.await(5, java.util.concurrent.TimeUnit.SECONDS)
        }
    }

    fun release() {
        runCatching { renderer?.close() }
        runCatching { buffer?.close() }
        runCatching { executor.shutdownNow() }
    }
}

private fun drawFrame(
    shader: RuntimeShader,
    target: TracerTarget,
    paint: Paint,
    light: FloatArray,
    slabs: List<StuffSlabSpec>?,
    spp: Int,
    giBounces: Boolean
): Bitmap? {
    if (!target.usable) return null
    val rects = FloatArray(StuffUiScene.MAX_SLABS * 4)
    val params = FloatArray(StuffUiScene.MAX_SLABS * 3)
    val colors = FloatArray(StuffUiScene.MAX_SLABS * 3)
    val count = if (slabs != null) {
        val n = minOf(slabs.size, StuffUiScene.MAX_SLABS)
        for (i in 0 until n) {
            val s = slabs[i]
            rects[i * 4] = s.x0
            rects[i * 4 + 1] = s.y0
            rects[i * 4 + 2] = s.x1
            rects[i * 4 + 3] = s.y1
            params[i * 3] = s.height
            params[i * 3 + 1] = s.corner
            params[i * 3 + 2] = if (s.glass) 1f else 0f
            colors[i * 3] = ((s.color ushr 16) and 0xFF) / 255f
            colors[i * 3 + 1] = ((s.color ushr 8) and 0xFF) / 255f
            colors[i * 3 + 2] = (s.color and 0xFF) / 255f
        }
        n
    } else {
        StuffUiScene.copyInto(rects, params, colors)
    }
    shader.setFloatUniform("uSRect", rects)
    shader.setFloatUniform("uSParam", params)
    shader.setFloatUniform("uSColor", colors)
    shader.setFloatUniform("uCount", count.toFloat())
    shader.setFloatUniform("uLight", light[0], light[1], light[2])
    shader.setFloatUniform("uSpp", spp.toFloat())
    shader.setFloatUniform("uBounce", if (giBounces) 1f else 0f)
    paint.shader = shader
    target.trace(paint)
    return target.texture
}

/**
 * Renders the path-traced background. [lightOverride] and [slabOverrides] drive the dev-options
 * preview pad; by default the home scene ([StuffUiScene]) and the saved light position are used.
 * Interactive changes render fast (2 spp, no GI) and a quiet moment refines to full quality
 * (10 spp, two GI bounces) without ever animating: the sampling is stable, so a finished frame
 * simply stays put until something moves.
 */
@Composable
fun StuffPathTracedBackground(
    modifier: Modifier = Modifier,
    lightOverride: FloatArray? = null,
    slabOverrides: List<StuffSlabSpec>? = null,
    refineDelayMs: Long = 350L
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text("Path-traced UI needs Android 13 or newer")
        }
        return
    }
    val hub by StuffHubPrefs.stateFlow.collectAsState()
    val homeLight = floatArrayOf(hub.pathLightX, hub.pathLightY, hub.pathLightZ)
    val light = lightOverride ?: homeLight
    BoxWithConstraints(modifier = modifier) {
        val w = constraints.maxWidth.coerceAtLeast(2)
        val h = constraints.maxHeight.coerceAtLeast(2)
        val shader = remember(w, h) {
            RuntimeShader(PATH_TRACE_AGL).apply { setFloatUniform("uRes", w.toFloat(), h.toFloat()) }
        }
        val target = remember(w, h) { TracerTarget(w, h) }
        DisposableEffect(target) { onDispose { target.release() } }
        val paint = remember { Paint() }
        var shown by remember { mutableStateOf<Bitmap?>(null) }
        val latestLight by rememberUpdatedState(light)
        val latestSlabs by rememberUpdatedState(slabOverrides)
        LaunchedEffect(w, h) {
            var tracedVersion = -1
            var tracedLightX = Float.NaN
            var tracedLightY = Float.NaN
            var tracedLightZ = Float.NaN
            var quietSince = SystemClock.uptimeMillis()
            var refined = false
            while (isActive) {
                withFrameMillis { }
                val l = latestLight
                val version = if (latestSlabs == null) StuffUiScene.version else -2
                val sceneChanged = version != tracedVersion
                val lightChanged =
                    l[0] != tracedLightX || l[1] != tracedLightY || l[2] != tracedLightZ
                val now = SystemClock.uptimeMillis()
                if (sceneChanged || lightChanged) {
                    quietSince = now
                    refined = false
                    val bmp = withContext(Dispatchers.Default) {
                        drawFrame(shader, target, paint, l, latestSlabs, spp = 2, giBounces = false)
                    }
                    if (bmp != null) shown = bmp
                    tracedVersion = version
                    tracedLightX = l[0]
                    tracedLightY = l[1]
                    tracedLightZ = l[2]
                } else if (!refined && now - quietSince >= refineDelayMs) {
                    refined = true
                    val bmp = withContext(Dispatchers.Default) {
                        drawFrame(shader, target, paint, l, latestSlabs, spp = 10, giBounces = true)
                    }
                    if (bmp != null) shown = bmp
                }
            }
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            val img = shown
            if (img != null) {
                drawImage(
                    image = img.asImageBitmap(),
                    dstSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1)),
                    filterQuality = FilterQuality.Low
                )
            } else if (!target.usable) {
                // No GPU target available: trace straight onto the screen at reduced
                // resolution. Noisier, still real ray tracing.
                drawIntoCanvas { canvas ->
                    val k = (size.width / w.toFloat()).coerceAtLeast(0.05f)
                    canvas.nativeCanvas.save()
                    canvas.nativeCanvas.scale(k, k)
                    paint.shader = shader
                    shader.setFloatUniform("uSpp", 2f)
                    shader.setFloatUniform("uBounce", 0f)
                    canvas.nativeCanvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
                    canvas.nativeCanvas.restore()
                }
            }
        }
    }
}
