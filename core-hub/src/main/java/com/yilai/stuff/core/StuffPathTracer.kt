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
 *
 * AGSL hard rules honoured here (the beta78 crash came from breaking one): uniform arrays are
 * indexed ONLY by constants or raw loop variables, never by expressions like `i * 4` or by
 * function parameters, and every slab field lives in its own uniform array.
 */
private const val PATH_TRACE_AGL = """
uniform float2 uRes;
uniform float uSpp;
uniform float uBounce;
uniform float3 uLight;
uniform float uCount;
uniform float uSx0[12];
uniform float uSy0[12];
uniform float uSx1[12];
uniform float uSy1[12];
uniform float uShh[12];
uniform float uScr[12];
uniform float uSgl[12];
uniform float uScR[12];
uniform float uScG[12];
uniform float uScB[12];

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

// High-contrast key light against a much darker ambient, so shadows read as shadows.
float3 lightColor() { return float3(1.55, 1.34, 1.05); }
float3 skyAmbient() { return float3(0.030, 0.034, 0.052); }
float3 planeAlb(float2 p) {
    float3 top = float3(0.052, 0.056, 0.076);
    float3 bot = float3(0.016, 0.018, 0.030);
    float3 c = mix(top, bot, clamp(p.y, 0.0, 1.0));
    c += (hash12(p * 733.13) - 0.5) * 0.010;
    return c;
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

// Entry parameter (0..1) of segment a->b into an axis-aligned rect, or -1 on a miss.
float segRectEntry(float2 a, float2 b, float2 mn, float2 mx) {
    float2 d = b - a;
    float lo = 0.0;
    float hi = 1.0;
    if (abs(d.x) < 1e-6) {
        if (a.x < mn.x || a.x > mx.x) { return -1.0; }
    } else {
        float t1 = (mn.x - a.x) / d.x;
        float t2 = (mx.x - a.x) / d.x;
        if (t1 > t2) { float tmp = t1; t1 = t2; t2 = tmp; }
        lo = max(lo, t1);
        hi = min(hi, t2);
    }
    if (abs(d.y) < 1e-6) {
        if (a.y < mn.y || a.y > mx.y) { return -1.0; }
    } else {
        float t1 = (mn.y - a.y) / d.y;
        float t2 = (mx.y - a.y) / d.y;
        if (t1 > t2) { float tmp = t1; t1 = t2; t2 = tmp; }
        lo = max(lo, t1);
        hi = min(hi, t2);
    }
    if (lo > hi) { return -1.0; }
    return lo;
}

float distPointSeg(float2 p, float2 a, float2 b) {
    float2 ab = b - a;
    float2 ap = p - a;
    float u = clamp(dot(ap, ab) / max(dot(ab, ab), 1e-9), 0.0, 1.0);
    return length(ap - ab * u);
}

float distPointRect(float2 p, float2 mn, float2 mx) {
    float2 d = max(max(mn - p, p - mx), float2(0.0));
    return length(d);
}

// Segment against a rounded rect. A rounded rect is the inner rect grown by r, and the
// closest approach between a segment and a convex shape is always at one of their vertices,
// so this is exact and needs no marching.
bool segHitsRoundRect(float2 a, float2 b, float2 mn, float2 mx, float r) {
    float2 imn = mn + float2(r);
    float2 imx = mx - float2(r);
    if (segRect(a, b, imn, imx, 0.0, 1.0)) { return true; }
    float d = min(distPointRect(a, imn, imx), distPointRect(b, imn, imx));
    d = min(d, distPointSeg(imn, a, b));
    d = min(d, distPointSeg(float2(imx.x, imn.y), a, b));
    d = min(d, distPointSeg(float2(imn.x, imx.y), a, b));
    d = min(d, distPointSeg(imx, a, b));
    return d <= r;
}

// Occlusion from P toward the light. rgb is transmittance, a is the glass caustic term.
float4 shadowRay(float3 P, float3 Lpos) {
    float3 trans = float3(1.0);
    float caustic = 0.0;
    float dz = Lpos.z - P.z;
    for (int i = 0; i < 12; i++) {
        if (float(i) >= uCount) { break; }
        float h = uShh[i];
        float s0 = (0.0 - P.z) / dz;
        float s1 = (h - P.z) / dz;
        float tMin = max(min(s0, s1), 0.0);
        float tMax = min(max(s0, s1), 1.0);
        if (tMax < tMin) { continue; }
        float2 mn = float2(uSx0[i], uSy0[i]);
        float2 mx = float2(uSx1[i], uSy1[i]);
        float2 sa = mix(P.xy, Lpos.xy, tMin);
        float2 sb = mix(P.xy, Lpos.xy, tMax);
        if (!segHitsRoundRect(sa, sb, mn, mx, max(uScr[i], 0.001))) { continue; }
        if (uSgl[i] > 0.5) {
            trans *= float3(0.52, 0.55, 0.64);
            float2 mid = mix(P.xy, Lpos.xy, clamp((tMin + tMax) * 0.5, 0.0, 1.0));
            float2 c = (mn + mx) * 0.5;
            float2 hw = max((mx - mn) * 0.5, float2(1e-4));
            float2 q = (mid - c) / hw;
            caustic += 0.42 * exp(-2.2 * dot(q, q));
        } else {
            return float4(0.0, 0.0, 0.0, 0.0);
        }
    }
    return float4(trans, caustic);
}

// Ray against a slab with rounded corners (an extruded rounded rect). The z window comes from
// the slab thickness; inside that window the ray's footprint is a 2D segment, tested against
// the rounded rect, so shadows and bounces follow the real corner radius instead of a box.
bool hitRoundBox(float3 ro, float3 rd, float2 mn, float2 mx, float h, float r, out float t, out float3 n) {
    t = 0.0;
    n = float3(0.0, 0.0, 1.0);
    float invz = 1.0 / (abs(rd.z) < 1e-6 ? 1e-6 : rd.z);
    float tz0 = (0.0 - ro.z) * invz;
    float tz1 = (h - ro.z) * invz;
    float tMin = max(min(tz0, tz1), 1e-4);
    float tMax = max(tz0, tz1);
    if (tMax < tMin) { return false; }
    float2 a = ro.xy + rd.xy * tMin;
    float2 b = ro.xy + rd.xy * tMax;
    float2 c = (mn + mx) * 0.5;
    float2 hs = max((mx - mn) * 0.5, float2(1e-5));
    if (sdRoundRect(a - c, hs, r) <= 0.0) {
        t = tMin;
        n = float3(0.0, 0.0, rd.z > 0.0 ? -1.0 : 1.0);
        return true;
    }
    if (!segHitsRoundRect(a, b, mn, mx, r)) { return false; }
    float2 imn = mn + float2(r);
    float2 imx = mx - float2(r);
    float uIn = segRectEntry(a, b, imn, imx);
    float lo = 0.0;
    float hi = uIn > 0.0 ? uIn : 1.0;
    for (int k = 0; k < 8; k++) {
        float mid = (lo + hi) * 0.5;
        if (sdRoundRect(mix(a, b, mid) - c, hs, r) > 0.0) { lo = mid; } else { hi = mid; }
    }
    t = mix(tMin, tMax, hi);
    float2 hp = mix(a, b, hi) - c;
    float2 g = float2(
        sdRoundRect(hp + float2(1e-4, 0.0), hs, r) - sdRoundRect(hp - float2(1e-4, 0.0), hs, r),
        sdRoundRect(hp + float2(0.0, 1e-4), hs, r) - sdRoundRect(hp - float2(0.0, 1e-4), hs, r));
    float gl = length(g);
    n = gl > 1e-9 ? float3(g / gl, 0.0) : float3(0.0, 0.0, 1.0);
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
    float4 sh = shadowRay(P, Lp);
    // Tight inverse-square-ish falloff: a hot pool under the light that dies off fast, so
    // distance reads as depth instead of washing the whole backdrop flat.
    float falloff = 1.0 / (0.055 + dist * dist * 7.0);
    float3 col = sh.rgb * lightColor() * max(dot(n, ldir), 0.0) * falloff * 1.45;
    col += lightColor() * sh.a * falloff * 0.85;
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
        bool hit = false;
        float3 bn = float3(0.0);
        float3 bc = float3(0.0);
        for (int i = 0; i < 12; i++) {
            if (float(i) >= uCount) { break; }
            float t;
            float3 nn;
            float2 mn = float2(uSx0[i], uSy0[i]);
            float2 mx = float2(uSx1[i], uSy1[i]);
            if (hitRoundBox(hp + hn * 0.002, bdir, mn, mx, uShh[i], max(uScr[i], 0.001), t, nn) && t < best) {
                best = t;
                hit = true;
                bn = nn;
                bc = float3(uScR[i], uScG[i], uScB[i]);
            }
        }
        if (!hit) {
            col += thr * skyAmbient() * 0.85;
            break;
        }
        if (dot(bn, bdir) > 0.0) { bn = -bn; }
        float3 bp = hp + bdir * best;
        col += thr * bc * (directLight(bp + bn * 0.002, bn, seed + 19.1 + float(depth) * 13.7) + skyAmbient() * 0.4);
        thr *= bc * 0.72;
        hp = bp + bn * 0.002;
        hn = bn;
    }
    return col;
}

// Camera looks straight down through a slab top face (visible through translucent glass).
float3 topShade(float2 uv, float h, float3 alb, float2 seed) {
    float3 P = float3(uv, h);
    float3 n = float3(0.0, 0.0, 1.0);
    float3 col = alb * (directLight(P, n, seed) + skyAmbient() * 0.7);
    // Soft sheen so a flat card top still reads as a lit surface, not a painted rectangle.
    float3 toL = normalize(float3(uLight.xy, uLight.z) - P);
    float3 hv = normalize(toL + float3(0.0, 0.0, 1.0));
    col += lightColor() * pow(max(hv.z, 0.0), 16.0) * 0.045;
    return col;
}

// Liquid Glass slab: curved-edge lensing of the backdrop underneath, fresnel glint toward the
// light and a rim caustic where the edge gathers it. Seen through the real translucent UI.
float3 glassShade(float2 uv, float2 mn, float2 mx, float h, float corner, float2 seed) {
    float2 c = (mn + mx) * 0.5;
    float2 hw = max((mx - mn) * 0.5, float2(1e-4));
    float r = max(corner, 0.001);
    float2 lp = uv - c;
    float2 q = abs(lp) - (hw - r);
    float edgeSd = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0);
    float inner = max(-edgeSd - r, 0.0);
    float edgeK = exp(-inner / 0.016);
    float2 g2 = float2(sign(lp.x), sign(lp.y));
    if (length(max(q, 0.0)) > 1e-5) {
        g2 = sign(lp) * normalize(max(q, 0.0));
    }
    float3 n = normalize(float3(-g2 * edgeK * 1.30, 1.0));
    float3 rd = float3(0.0, 0.0, -1.0);
    float3 refr = refract(rd, n, 1.0 / 1.45);
    float2 p2 = uv + refr.xy * (h / max(-refr.z, 0.25));
    float3 through = surfaceShade(float3(p2, 0.0), planeAlb(p2), seed, false);
    float3 col = through * float3(0.92, 0.95, 1.04) * 1.24;
    float3 toL = normalize(float3(uLight.xy, uLight.z) - float3(uv, h));
    float fres = 0.04 + 0.96 * pow(1.0 - max(-dot(rd, n), 0.0), 5.0);
    float glint = pow(max(dot(reflect(rd, n), toL), 0.0), 56.0);
    col += lightColor() * glint * (0.42 + 3.4 * edgeK) * (0.40 + fres);
    col += lightColor() * edgeK * edgeK * 0.34 * max(toL.z, 0.0);
    return col;
}

half4 main(float2 coord) {
    float2 uv = coord / uRes;
    // One slab scan per pixel. Every array read below uses the loop variable itself;
    // AGSL forbids indexing uniform arrays with anything else.
    bool isGlass = false;
    bool isOpaque = false;
    float gmnx = 0.0;
    float gmny = 0.0;
    float gmxx = 0.0;
    float gmxy = 0.0;
    float gh = 0.0;
    float gc = 0.0;
    float omn = 0.0;
    float omny = 0.0;
    float omxx = 0.0;
    float omxy = 0.0;
    float oh = -1.0;
    float3 oc = float3(0.0);
    for (int i = 0; i < 12; i++) {
        if (float(i) >= uCount) { break; }
        if (uv.x < uSx0[i] || uv.x > uSx1[i] || uv.y < uSy0[i] || uv.y > uSy1[i]) { continue; }
        float corner = max(uScr[i], 0.001);
        float2 halfSize = float2((uSx1[i] - uSx0[i]) * 0.5, (uSy1[i] - uSy0[i]) * 0.5);
        float2 center = float2((uSx0[i] + uSx1[i]) * 0.5, (uSy0[i] + uSy1[i]) * 0.5);
        if (sdRoundRect(uv - center, halfSize, corner) > 0.0) { continue; }
        if (uSgl[i] > 0.5) {
            if (!isGlass) {
                isGlass = true;
                gmnx = uSx0[i];
                gmny = uSy0[i];
                gmxx = uSx1[i];
                gmxy = uSy1[i];
                gh = uShh[i];
                gc = uScr[i];
            }
        } else if (uShh[i] > oh) {
            isOpaque = true;
            oh = uShh[i];
            omn = uSx0[i];
            omny = uSy0[i];
            omxx = uSx1[i];
            omxy = uSy1[i];
            oc = float3(uScR[i], uScG[i], uScB[i]);
        }
    }
    float3 col = float3(0.0);
    int spp = int(uSpp);
    for (int s = 0; s < 16; s++) {
        if (s >= spp) { break; }
        float2 jit = hash22(uv * 913.7 + float(s) * 17.13);
        float2 p = uv + (jit - 0.5) / uRes;
        float2 seed = hash22(uv * 771.3 + float(s) * 31.7);
        if (isGlass) {
            col += glassShade(p, float2(gmnx, gmny), float2(gmxx, gmxy), gh, gc, seed);
        } else if (isOpaque) {
            col += topShade(p, oh, oc, seed);
        } else {
            col += surfaceShade(float3(p, 0.0), planeAlb(p), seed, true);
        }
    }
    col /= max(uSpp, 1.0);
    // Filmic curve (ACES approximation): keeps highlights from flattening to grey and lets the
    // shadows sit deep, which plain Reinhard can't do.
    col *= 1.15;
    col = (col * (float3(2.51) * col + float3(0.03))) /
          (col * (float3(2.43) * col + float3(0.59)) + float3(0.14));
    col = clamp(col, 0.0, 1.0);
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
    val n = StuffUiScene.MAX_SLABS
    val sx0 = FloatArray(n)
    val sy0 = FloatArray(n)
    val sx1 = FloatArray(n)
    val sy1 = FloatArray(n)
    val shh = FloatArray(n)
    val scr = FloatArray(n)
    val sgl = FloatArray(n)
    val scR = FloatArray(n)
    val scG = FloatArray(n)
    val scB = FloatArray(n)
    val count: Int
    if (slabs != null) {
        count = minOf(slabs.size, n)
        for (i in 0 until count) {
            val s = slabs[i]
            sx0[i] = s.x0
            sy0[i] = s.y0
            sx1[i] = s.x1
            sy1[i] = s.y1
            shh[i] = s.height
            scr[i] = s.corner
            sgl[i] = if (s.glass) 1f else 0f
            scR[i] = ((s.color ushr 16) and 0xFF) / 255f
            scG[i] = ((s.color ushr 8) and 0xFF) / 255f
            scB[i] = (s.color and 0xFF) / 255f
        }
    } else {
        val rects = FloatArray(n * 4)
        val params = FloatArray(n * 3)
        val colors = FloatArray(n * 3)
        count = StuffUiScene.copyInto(rects, params, colors)
        for (i in 0 until count) {
            sx0[i] = rects[i * 4]
            sy0[i] = rects[i * 4 + 1]
            sx1[i] = rects[i * 4 + 2]
            sy1[i] = rects[i * 4 + 3]
            shh[i] = params[i * 3]
            scr[i] = params[i * 3 + 1]
            sgl[i] = params[i * 3 + 2]
            scR[i] = colors[i * 3]
            scG[i] = colors[i * 3 + 1]
            scB[i] = colors[i * 3 + 2]
        }
    }
    shader.setFloatUniform("uSx0", sx0)
    shader.setFloatUniform("uSy0", sy0)
    shader.setFloatUniform("uSx1", sx1)
    shader.setFloatUniform("uSy1", sy1)
    shader.setFloatUniform("uShh", shh)
    shader.setFloatUniform("uScr", scr)
    shader.setFloatUniform("uSgl", sgl)
    shader.setFloatUniform("uScR", scR)
    shader.setFloatUniform("uScG", scG)
    shader.setFloatUniform("uScB", scB)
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
 * Interactive changes render fast (3 spp, no GI) and a quiet moment refines to full quality
 * (16 spp, two GI bounces) without ever animating: the sampling is stable, so a finished frame
 * simply stays put until something moves. Any failure disables the feature instead of taking
 * the launcher down.
 */
@Composable
fun StuffPathTracedBackground(
    modifier: Modifier = Modifier,
    lightOverride: FloatArray? = null,
    slabOverrides: List<StuffSlabSpec>? = null,
    refineDelayMs: Long = 350L
) {
    // HardwareBufferRenderer's render request and the buffer usage flags this needs are API 34.
    // On 33 the calls fail quietly and leave a black background, which reads as a bug, so the
    // feature does not run below 14 and Settings does not offer it there either.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text("Path-traced UI needs Android 14 or newer")
        }
        return
    }
    val hub by StuffHubPrefs.stateFlow.collectAsState()
    val homeLight = floatArrayOf(hub.pathLightX, hub.pathLightY, hub.pathLightZ)
    val light = lightOverride ?: homeLight
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    BoxWithConstraints(modifier = modifier) {
        val w = constraints.maxWidth.coerceAtLeast(2)
        val h = constraints.maxHeight.coerceAtLeast(2)
        val shader = remember(w, h) {
            runCatching {
                RuntimeShader(PATH_TRACE_AGL).apply { setFloatUniform("uRes", w.toFloat(), h.toFloat()) }
            }.getOrElse {
                android.util.Log.e("StuffPathTracer", "shader compile failed", it)
                null
            }
        }
        // A broken shader must never take the launcher down with it: turn the feature off.
        LaunchedEffect(shader) {
            if (shader == null && slabOverrides == null) {
                runCatching { StuffHubPrefs.setPathTracedUi(appContext, false) }
            }
        }
        val target = remember(w, h) { TracerTarget(w, h) }
        DisposableEffect(target) { onDispose { target.release() } }
        val paint = remember { Paint() }
        var shown by remember { mutableStateOf<Bitmap?>(null) }
        val latestLight by rememberUpdatedState(light)
        val latestSlabs by rememberUpdatedState(slabOverrides)
        LaunchedEffect(w, h, shader) {
            if (shader == null) return@LaunchedEffect
            var tracedVersion = -1
            var tracedLightX = Float.NaN
            var tracedLightY = Float.NaN
            var tracedLightZ = Float.NaN
            var quietSince = SystemClock.uptimeMillis()
            var refined = false
            var failures = 0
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
                        runCatching {
                            drawFrame(shader, target, paint, l, latestSlabs, spp = 3, giBounces = false)
                        }.getOrElse {
                            android.util.Log.e("StuffPathTracer", "frame failed", it); null
                        }
                    }
                    if (bmp != null) {
                        shown = bmp
                        failures = 0
                    } else if (target.usable && ++failures >= 4) {
                        if (latestSlabs == null) {
                            runCatching { StuffHubPrefs.setPathTracedUi(appContext, false) }
                        }
                    }
                    tracedVersion = version
                    tracedLightX = l[0]
                    tracedLightY = l[1]
                    tracedLightZ = l[2]
                } else if (!refined && now - quietSince >= refineDelayMs) {
                    refined = true
                    val bmp = withContext(Dispatchers.Default) {
                        runCatching {
                            drawFrame(shader, target, paint, l, latestSlabs, spp = 16, giBounces = true)
                        }.getOrElse {
                            android.util.Log.e("StuffPathTracer", "refine failed", it); null
                        }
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
            } else if (shader != null && !target.usable) {
                // No GPU target available: trace straight onto the screen at reduced
                // resolution. Software canvases refuse RuntimeShader, so never let that
                // throw out of the draw pass.
                runCatching {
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
}
