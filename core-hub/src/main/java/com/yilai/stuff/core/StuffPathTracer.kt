package com.yilai.stuff.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.ColorSpace
import android.graphics.HardwareBufferRenderer
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.hardware.HardwareBuffer
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.sin

private const val PATH_TRACE_AGL = """
uniform float2 uRes;
uniform float uSpp;
uniform float uBounce;
uniform float uFrameSeed;
uniform float uLightCount;
uniform float uLightX[3];
uniform float uLightY[3];
uniform float uLightZ[3];
uniform float uLightR[3];
uniform float uLightG[3];
uniform float uLightB[3];
uniform float uLightRad[3];
uniform float uCount;
uniform float uSx0[32];
uniform float uSy0[32];
uniform float uSx1[32];
uniform float uSy1[32];
uniform float uShh[32];
uniform float uScr[32];
uniform float uSgl[32];
uniform float uScR[32];
uniform float uScG[32];
uniform float uScB[32];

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

float aspectRatio() {
    return uRes.x / max(uRes.y, 1.0);
}

float3 aspectScale(float3 v) {
    return float3(v.x * aspectRatio(), v.y, v.z);
}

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

float4 shadowRay(float3 P, float3 Lpos) {
    float3 trans = float3(1.0);
    float caustic = 0.0;
    float dz = Lpos.z - P.z;
    if (abs(dz) < 1e-6) { return float4(trans, caustic); }
    for (int i = 0; i < 32; i++) {
        if (float(i) >= uCount) { break; }
        float h = uShh[i];
        float s0 = (0.0 - P.z) / dz;
        float s1 = (h - P.z) / dz;
        float tMin = max(min(s0, s1), 0.0);
        float tMax = min(max(s0, s1), 1.0);
        if (tMax <= tMin) { continue; }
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
    float hi = uIn >= 0.0 ? uIn : -1.0;
    if (hi < 0.0) {
        float bestSd = 1e9;
        for (int s = 1; s <= 4; s++) {
            float cand = float(s) * 0.25;
            float sd = sdRoundRect(mix(a, b, cand) - c, hs, r);
            if (sd <= 0.0) { hi = cand; break; }
            if (sd < bestSd) { bestSd = sd; hi = cand; }
        }
        if (sdRoundRect(mix(a, b, hi) - c, hs, r) > 0.0) { return false; }
    }
    float lo = 0.0;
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

float2 sampleDisk(float2 u) {
    float r = sqrt(max(u.x, 0.0));
    float phi = 6.2831853 * u.y;
    return float2(r * cos(phi), r * sin(phi));
}

float3 directLight(float3 P, float3 n, float2 seed) {
    float3 total = float3(0.0);
    float invAsp = 1.0 / max(aspectRatio(), 0.25);
    for (int li = 0; li < 3; li++) {
        if (float(li) >= uLightCount) { break; }
        float2 disk = sampleDisk(hash22(seed + float(li) * 29.3));
        float rad = uLightRad[li];
        float3 Lp = float3(uLightX[li] + disk.x * rad * invAsp, uLightY[li] + disk.y * rad, uLightZ[li]);
        float3 ld = aspectScale(Lp - P);
        float dist = length(ld);
        float3 ldir = ld / max(dist, 1e-4);
        float4 sh = shadowRay(P, Lp);
        float falloff = 1.0 / (0.055 + dist * dist * 7.0);
        float3 lcol = float3(uLightR[li], uLightG[li], uLightB[li]);
        total += sh.rgb * lcol * max(dot(n, ldir), 0.0) * falloff * 1.45;
        total += lcol * sh.a * falloff * 0.85;
    }
    return total;
}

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
        for (int i = 0; i < 32; i++) {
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
        // Check floor bounce at z = 0 when bouncing downward off a vertical slab wall.
        if (bdir.z < -1e-4 && hp.z > 1e-4) {
            float tf = -hp.z / bdir.z;
            if (tf > 1e-4 && tf < best) {
                best = tf;
                hit = true;
                bn = float3(0.0, 0.0, 1.0);
                float2 fp = hp.xy + bdir.xy * tf;
                bc = planeAlb(fp);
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

float3 topShade(float2 uv, float h, float3 alb, float2 seed) {
    float3 P = float3(uv, h + 1e-4);
    float3 n = float3(0.0, 0.0, 1.0);
    float3 col = alb * (directLight(P, n, seed) + skyAmbient() * 0.7);
    float3 keyL = float3(uLightX[0], uLightY[0], uLightZ[0]);
    float3 toL = normalize(aspectScale(keyL - P));
    float3 hv = normalize(toL + float3(0.0, 0.0, 1.0));
    float3 lcol = float3(uLightR[0], uLightG[0], uLightB[0]);
    col += lcol * pow(max(hv.z, 0.0), 16.0) * 0.045;
    return col;
}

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
    float invAsp = 1.0 / max(aspectRatio(), 0.25);
    float2 p2 = uv + float2(refr.x * invAsp, refr.y) * (h / max(-refr.z, 0.25));
    float3 through = surfaceShade(float3(p2, 0.0), planeAlb(p2), seed, false);
    float3 col = through * float3(0.92, 0.95, 1.04) * 1.24;
    float3 keyL = float3(uLightX[0], uLightY[0], uLightZ[0]);
    float3 toL = normalize(aspectScale(keyL - float3(uv, h)));
    float fres = 0.04 + 0.96 * pow(1.0 - max(-dot(rd, n), 0.0), 5.0);
    float glint = pow(max(dot(reflect(rd, n), toL), 0.0), 56.0);
    float3 lcol = float3(uLightR[0], uLightG[0], uLightB[0]);
    col += lcol * glint * (0.42 + 3.4 * edgeK) * (0.40 + fres);
    col += lcol * edgeK * edgeK * 0.34 * max(toL.z, 0.0);
    return col;
}

half4 main(float2 coord) {
    float2 uv = coord / uRes;
    bool isGlass = false;
    bool isOpaque = false;
    float gmnx = 0.0;
    float gmny = 0.0;
    float gmxx = 0.0;
    float gmxy = 0.0;
    float gh = -1.0;
    float gc = 0.0;
    float omn = 0.0;
    float omny = 0.0;
    float omxx = 0.0;
    float omxy = 0.0;
    float oh = -1.0;
    float3 oc = float3(0.0);
    for (int i = 0; i < 32; i++) {
        if (float(i) >= uCount) { break; }
        if (uv.x < uSx0[i] || uv.x > uSx1[i] || uv.y < uSy0[i] || uv.y > uSy1[i]) { continue; }
        float corner = max(uScr[i], 0.001);
        float2 halfSize = float2((uSx1[i] - uSx0[i]) * 0.5, (uSy1[i] - uSy0[i]) * 0.5);
        float2 center = float2((uSx0[i] + uSx1[i]) * 0.5, (uSy0[i] + uSy1[i]) * 0.5);
        if (sdRoundRect(uv - center, halfSize, corner) > 0.0) { continue; }
        if (uSgl[i] > 0.5) {
            if (!isGlass || uShh[i] > gh) {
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
        float2 jit = hash22(uv * 913.7 + float(s) * 17.13 + uFrameSeed * 7.31);
        float2 p = uv + (jit - 0.5) / uRes;
        float2 seed = hash22(uv * 771.3 + float(s) * 31.7 + uFrameSeed * 13.7);
        if (isGlass) {
            col += glassShade(p, float2(gmnx, gmny), float2(gmxx, gmxy), gh, gc, seed);
        } else if (isOpaque) {
            col += topShade(p, oh, oc, seed);
        } else {
            col += surfaceShade(float3(p, 0.0), planeAlb(p), seed, true);
        }
    }
    col /= max(uSpp, 1.0);
    col *= 1.15;
    col = (col * (float3(2.51) * col + float3(0.03))) /
          (col * (float3(2.43) * col + float3(0.59)) + float3(0.14));
    col = clamp(col, 0.0, 1.0);
    col = pow(col, float3(0.4545));
    return half4(half3(col), 1.0);
}
"""

private const val ACCUM_AGL = """
uniform shader uPrev;
uniform shader uCurr;
uniform float uWeight;

half4 main(float2 coord) {
    half4 prev = uPrev.eval(coord);
    half4 curr = uCurr.eval(coord);
    return mix(prev, curr, half(uWeight));
}
"""

data class PathTracerBenchmarkResult(
    val width: Int,
    val height: Int,
    val ms2Spp: Long,
    val ms4Spp: Long,
    val ms8Spp: Long
)

private class TracerTarget(val w: Int, val h: Int) {
    private val buffer: HardwareBuffer? = runCatching {
        HardwareBuffer.create(
            w, h, PixelFormat.RGBA_8888, 1,
            HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE
        )
    }.getOrNull()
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
        runCatching { Bitmap.wrapHardwareBuffer(it, ColorSpace.get(ColorSpace.Named.SRGB)) }.getOrNull()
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
            r.obtainRenderRequest().draw(executor) { result ->
                runCatching { result.fence.awaitForever() }
                done.countDown()
            }
            done.await(5, java.util.concurrent.TimeUnit.SECONDS)
        }
    }

    fun release() {
        runCatching { renderer?.close() }
        runCatching { buffer?.close() }
        runCatching { executor.shutdownNow() }
    }
}

private fun uploadUniforms(
    shader: RuntimeShader,
    lights: List<StuffLightSpec>,
    slabs: List<StuffSlabSpec>?,
    spp: Int,
    giBounces: Boolean,
    frameSeed: Float
) {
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
            sx0[i] = s.x0; sy0[i] = s.y0; sx1[i] = s.x1; sy1[i] = s.y1
            shh[i] = s.height; scr[i] = s.corner; sgl[i] = if (s.glass) 1f else 0f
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
            sx0[i] = rects[i * 4]; sy0[i] = rects[i * 4 + 1]
            sx1[i] = rects[i * 4 + 2]; sy1[i] = rects[i * 4 + 3]
            shh[i] = params[i * 3]; scr[i] = params[i * 3 + 1]; sgl[i] = params[i * 3 + 2]
            scR[i] = colors[i * 3]; scG[i] = colors[i * 3 + 1]; scB[i] = colors[i * 3 + 2]
        }
    }
    val lx = FloatArray(StuffUiScene.MAX_LIGHTS)
    val ly = FloatArray(StuffUiScene.MAX_LIGHTS)
    val lz = FloatArray(StuffUiScene.MAX_LIGHTS)
    val lr = FloatArray(StuffUiScene.MAX_LIGHTS)
    val lg = FloatArray(StuffUiScene.MAX_LIGHTS)
    val lb = FloatArray(StuffUiScene.MAX_LIGHTS)
    val lrad = FloatArray(StuffUiScene.MAX_LIGHTS)
    val lc = minOf(lights.size, StuffUiScene.MAX_LIGHTS).coerceAtLeast(1)
    for (i in 0 until lc) {
        val l = lights.getOrNull(i) ?: StuffLightSpec()
        lx[i] = l.x; ly[i] = l.y; lz[i] = l.z
        lr[i] = l.r; lg[i] = l.g; lb[i] = l.b; lrad[i] = l.radius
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
    shader.setFloatUniform("uLightCount", lc.toFloat())
    shader.setFloatUniform("uLightX", lx)
    shader.setFloatUniform("uLightY", ly)
    shader.setFloatUniform("uLightZ", lz)
    shader.setFloatUniform("uLightR", lr)
    shader.setFloatUniform("uLightG", lg)
    shader.setFloatUniform("uLightB", lb)
    shader.setFloatUniform("uLightRad", lrad)
    shader.setFloatUniform("uSpp", spp.toFloat())
    shader.setFloatUniform("uBounce", if (giBounces) 1f else 0f)
    shader.setFloatUniform("uFrameSeed", frameSeed)
}

suspend fun runPathTracerBenchmark(width: Int = 540, height: Int = 960): PathTracerBenchmarkResult? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
    return withContext(Dispatchers.Default) {
        val shader = runCatching {
            RuntimeShader(PATH_TRACE_AGL).apply { setFloatUniform("uRes", width.toFloat(), height.toFloat()) }
        }.getOrNull() ?: return@withContext null
        val target = TracerTarget(width, height)
        if (!target.usable) {
            target.release()
            return@withContext null
        }
        val paint = Paint()
        val lights = listOf(StuffLightSpec())
        val slabs = listOf(
            StuffSlabSpec(0.12f, 0.16f, 0.88f, 0.36f, height = 0.018f, corner = 0.04f, glass = true),
            StuffSlabSpec(0.10f, 0.44f, 0.46f, 0.62f, height = 0.014f, corner = 0.03f, glass = false, color = 0xFF3949AB.toInt()),
            StuffSlabSpec(0.54f, 0.44f, 0.90f, 0.62f, height = 0.014f, corner = 0.03f, glass = false, color = 0xFF00897B.toInt())
        )
        fun timeSpp(spp: Int): Long {
            val t0 = SystemClock.elapsedRealtime()
            uploadUniforms(shader, lights, slabs, spp = spp, giBounces = true, frameSeed = spp.toFloat())
            paint.shader = shader
            target.trace(paint)
            return SystemClock.elapsedRealtime() - t0
        }
        val ms2 = timeSpp(2)
        val ms4 = timeSpp(4)
        val ms8 = timeSpp(8)
        target.release()
        PathTracerBenchmarkResult(width, height, ms2, ms4, ms8)
    }
}

@Composable
fun StuffPathTracedBackground(
    modifier: Modifier = Modifier,
    lightOverride: FloatArray? = null,
    slabOverrides: List<StuffSlabSpec>? = null,
    refineDelayMs: Long = 220L
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text("Path-traced UI needs Android 14 or newer")
        }
        return
    }
    val hub by StuffHubPrefs.stateFlow.collectAsState()
    val motionMode by StuffUiScene.motionMode.collectAsState()
    val sceneLights by StuffUiScene.lights.collectAsState()
    val touchTarget by StuffUiScene.touchTarget.collectAsState()
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext

    var tiltOffset by remember { mutableStateOf(0f to 0f) }
    DisposableEffect(motionMode) {
        if (motionMode != StuffLightMotionMode.TILT_GYRO) {
            onDispose { }
        } else {
            val sm = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            val sensor = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY)
                ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val nx = (-event.values[0] / 9.81f).coerceIn(-0.4f, 0.4f)
                    val ny = (event.values[1] / 9.81f).coerceIn(-0.4f, 0.4f)
                    tiltOffset = nx to ny
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
            }
            if (sm != null && sensor != null) {
                sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
            }
            onDispose { sm?.unregisterListener(listener) }
        }
    }

    BoxWithConstraints(modifier = modifier) {
        val w = constraints.maxWidth.coerceAtLeast(2)
        val h = constraints.maxHeight.coerceAtLeast(2)
        val shader = remember(w, h) {
            runCatching {
                RuntimeShader(PATH_TRACE_AGL).apply { setFloatUniform("uRes", w.toFloat(), h.toFloat()) }
            }.getOrNull()
        }
        val accumShader = remember(w, h) {
            runCatching { RuntimeShader(ACCUM_AGL) }.getOrNull()
        }
        LaunchedEffect(shader) {
            if (shader == null && slabOverrides == null) {
                runCatching { StuffHubPrefs.setPathTracedUi(appContext, false) }
            }
        }
        val targets = remember(w, h) {
            arrayOf(TracerTarget(w, h), TracerTarget(w, h), TracerTarget(w, h))
        }
        DisposableEffect(targets) {
            onDispose { targets.forEach { it.release() } }
        }
        val paint = remember { Paint() }
        var shown by remember { mutableStateOf<Bitmap?>(null) }
        var frameGeneration by remember { mutableIntStateOf(0) }

        val effectiveLights = if (lightOverride != null) {
            listOf(StuffLightSpec(lightOverride[0], lightOverride[1], lightOverride[2]))
        } else {
            val base = sceneLights.firstOrNull() ?: StuffLightSpec(hub.pathLightX, hub.pathLightY, hub.pathLightZ)
            val movedPrimary = when (motionMode) {
                StuffLightMotionMode.STATIC -> base.copy(x = hub.pathLightX, y = hub.pathLightY, z = hub.pathLightZ)
                StuffLightMotionMode.TOUCH_FOLLOW -> {
                    val t = touchTarget
                    if (t != null) base.copy(x = t.first, y = t.second, z = hub.pathLightZ)
                    else base.copy(x = hub.pathLightX, y = hub.pathLightY, z = hub.pathLightZ)
                }
                StuffLightMotionMode.TILT_GYRO -> base.copy(
                    x = (hub.pathLightX + tiltOffset.first).coerceIn(0.08f, 0.92f),
                    y = (hub.pathLightY + tiltOffset.second).coerceIn(0.08f, 0.92f),
                    z = hub.pathLightZ
                )
                StuffLightMotionMode.ORBIT -> base
            }
            listOf(movedPrimary) + sceneLights.drop(1)
        }

        val latestLights by rememberUpdatedState(effectiveLights)
        val latestSlabs by rememberUpdatedState(slabOverrides)
        val latestMotion by rememberUpdatedState(motionMode)

        LaunchedEffect(w, h, shader) {
            if (shader == null) return@LaunchedEffect
            var tracedVersion = -1
            var tracedSig = ""
            var quietSince = SystemClock.uptimeMillis()
            var accumIndex = 0
            var ping = 0
            var failures = 0
            while (isActive) {
                withFrameMillis { }
                val now = SystemClock.uptimeMillis()
                val lightsNow = if (latestMotion == StuffLightMotionMode.ORBIT && lightOverride == null) {
                    val angle = (now % 10000L) / 10000f * (Math.PI.toFloat() * 2f)
                    val first = latestLights.firstOrNull() ?: StuffLightSpec()
                    listOf(
                        first.copy(
                            x = 0.5f + 0.28f * cos(angle),
                            y = 0.36f + 0.20f * sin(angle)
                        )
                    ) + latestLights.drop(1)
                } else {
                    latestLights
                }
                val version = if (latestSlabs == null) StuffUiScene.version else -2
                val sig = lightsNow.joinToString("|") { "${it.x},${it.y},${it.z},${it.r},${it.g},${it.b},${it.radius}" }
                val changed = version != tracedVersion || sig != tracedSig
                if (changed) {
                    quietSince = now
                    accumIndex = 0
                    val sampleTarget = targets[ping]
                    val ok = withContext(Dispatchers.Default) {
                        runCatching {
                            uploadUniforms(shader, lightsNow, latestSlabs, spp = 3, giBounces = false, frameSeed = 1f)
                            paint.shader = shader
                            sampleTarget.trace(paint)
                            sampleTarget.texture != null
                        }.getOrDefault(false)
                    }
                    if (ok) {
                        shown = sampleTarget.texture
                        frameGeneration++
                        failures = 0
                    } else if (sampleTarget.usable && ++failures >= 4 && latestSlabs == null) {
                        runCatching { StuffHubPrefs.setPathTracedUi(appContext, false) }
                    }
                    tracedVersion = version
                    tracedSig = sig
                } else if (accumIndex < 6 && now - quietSince >= refineDelayMs && accumShader != null) {
                    val sampleTarget = targets[2]
                    val prevTarget = targets[ping]
                    val nextTarget = targets[1 - ping]
                    val nextAccum = accumIndex + 1
                    val ok = withContext(Dispatchers.Default) {
                        runCatching {
                            uploadUniforms(
                                shader,
                                lightsNow,
                                latestSlabs,
                                spp = 4,
                                giBounces = true,
                                frameSeed = nextAccum.toFloat() * 17.3f
                            )
                            paint.shader = shader
                            sampleTarget.trace(paint)
                            if (nextAccum == 1 || prevTarget.texture == null || sampleTarget.texture == null) {
                                false
                            } else {
                                accumShader.setInputShader(
                                    "uPrev",
                                    BitmapShader(prevTarget.texture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                                )
                                accumShader.setInputShader(
                                    "uCurr",
                                    BitmapShader(sampleTarget.texture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                                )
                                accumShader.setFloatUniform("uWeight", 1f / nextAccum.toFloat())
                                paint.shader = accumShader
                                nextTarget.trace(paint)
                                true
                            }
                        }.getOrDefault(false)
                    }
                    if (ok) {
                        ping = 1 - ping
                        shown = nextTarget.texture
                        frameGeneration++
                        accumIndex = nextAccum
                    } else if (nextAccum == 1 && sampleTarget.texture != null) {
                        // First refined sample seeds ping target directly.
                        withContext(Dispatchers.Default) {
                            paint.shader = BitmapShader(sampleTarget.texture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                            nextTarget.trace(paint)
                        }
                        ping = 1 - ping
                        shown = nextTarget.texture
                        frameGeneration++
                        accumIndex = 1
                    }
                }
            }
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            val gen = frameGeneration
            val img = shown
            if (img != null && gen >= 0) {
                drawImage(
                    image = img.asImageBitmap(),
                    dstSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1)),
                    filterQuality = FilterQuality.Low
                )
            } else if (shader != null && !targets[0].usable) {
                runCatching {
                    uploadUniforms(shader, effectiveLights, slabOverrides, spp = 2, giBounces = false, frameSeed = 1f)
                    drawIntoCanvas { canvas ->
                        val k = (size.width / w.toFloat()).coerceAtLeast(0.05f)
                        canvas.nativeCanvas.save()
                        canvas.nativeCanvas.scale(k, k)
                        paint.shader = shader
                        canvas.nativeCanvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
                        canvas.nativeCanvas.restore()
                    }
                }
            }
        }
    }
}
