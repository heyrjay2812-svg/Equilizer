package com.example.memc

/**
 * OpenGL ES 3.0 shaders for real-time GPU Motion Estimation (ME) and Motion Compensation (MC)
 * frame interpolation up to 120 FPS, plus a live 24fps/30fps procedural calibration shader.
 */
object MemcShaders {

    const val FULLSCREEN_VERTEX = """#version 300 es
layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aTexCoord;
uniform mat4 uTexMatrix;
out vec2 vUv;
void main() {
    gl_Position = vec4(aPos, 0.0, 1.0);
    vec4 t = uTexMatrix * vec4(aTexCoord, 0.0, 1.0);
    vUv = t.xy;
}
"""

    const val OES_TO_RGBA_FRAGMENT = """#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision highp float;
in vec2 vUv;
uniform samplerExternalOES uOesTex;
out vec4 fragColor;
void main() {
    fragColor = texture(uOesTex, vUv);
}
"""

    const val OES_TO_RGBA_VERTEX_100 = """#version 100
attribute vec2 aPos;
attribute vec2 aTexCoord;
uniform mat4 uTexMatrix;
varying vec2 vUv;
void main() {
    gl_Position = vec4(aPos, 0.0, 1.0);
    vec4 t = uTexMatrix * vec4(aTexCoord, 0.0, 1.0);
    vUv = t.xy;
}
"""

    const val OES_TO_RGBA_FRAGMENT_100 = """#version 100
#extension GL_OES_EGL_image_external : require
precision highp float;
varying vec2 vUv;
uniform samplerExternalOES uOesTex;
void main() {
    gl_FragColor = texture2D(uOesTex, vUv);
}
"""

    /**
     * Renders a sharp, high-contrast 24fps or 30fps procedural motion scene into the source frame buffer
     * so users can visually compare raw source judder against real-time 120 FPS MEMC interpolation
     * immediately without requiring external video files.
     */
    const val CALIBRATION_SOURCE_FRAGMENT = """#version 300 es
precision highp float;
in vec2 vUv;
uniform float uTimeSec;
uniform float uAspect;
out vec4 fragColor;

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

void main() {
    vec2 uv = vUv;
    vec2 p = vec2((uv.x - 0.5) * uAspect, uv.y - 0.5);

    // Deep obsidian cinema gradient sky
    vec3 col = mix(vec3(0.03, 0.04, 0.08), vec3(0.08, 0.11, 0.22), smoothstep(0.0, 1.0, uv.y));

    // Subtle stars / distant depth parallax
    float panSlow = uTimeSec * 0.14;
    vec2 starGrid = fract(vec2(uv.x * 16.0 + panSlow * 2.5, uv.y * 9.0));
    vec2 starId = floor(vec2(uv.x * 16.0 + panSlow * 2.5, uv.y * 9.0));
    float star = smoothstep(0.08, 0.01, length(starGrid - 0.5)) * step(0.75, hash21(starId));
    col += vec3(0.35, 0.78, 1.0) * star * 0.7;

    // Layer 1: High-contrast vertical cinema judder test pillars panning smoothly horizontally
    float pillarScroll = fract(uv.x * 4.5 + uTimeSec * 0.42);
    float pillar = smoothstep(0.09, 0.085, abs(pillarScroll - 0.5));
    float pillarEdge = smoothstep(0.095, 0.088, abs(pillarScroll - 0.5)) - pillar;
    if (uv.y > 0.18 && uv.y < 0.78) {
        col = mix(col, vec3(0.16, 0.22, 0.36), pillar * 0.75);
        col += vec3(0.0, 0.85, 1.0) * pillarEdge * 0.9;
    }

    // Layer 2: Crisp diagonal architectural truss sweeping opposite direction
    float diag = fract((uv.x * 2.4 - uv.y * 0.9) - uTimeSec * 0.28);
    float beam = smoothstep(0.035, 0.028, abs(diag - 0.5));
    col += vec3(0.55, 0.35, 1.0) * beam * 0.45;

    // Layer 3: Orbiting high-contrast glowing cinema sphere (tests curved non-linear optical flow)
    vec2 orbPos = vec2(sin(uTimeSec * 1.45) * 0.52, cos(uTimeSec * 0.95) * 0.18);
    float orbDist = length(p - orbPos);
    float orbCore = smoothstep(0.085, 0.078, orbDist);
    float orbRing = smoothstep(0.115, 0.108, orbDist) - smoothstep(0.098, 0.091, orbDist);
    col = mix(col, vec3(0.95, 0.98, 1.0), orbCore);
    col += vec3(0.0, 0.90, 1.0) * (orbRing + exp(-orbDist * 9.0) * 0.45);

    // Layer 4: Fast bottom horizontal ticker blocks (extreme panning judder torture test)
    if (uv.y < 0.16 && uv.y > 0.05) {
        col = vec3(0.05, 0.06, 0.11);
        float tickX = fract(uv.x * 8.0 + uTimeSec * 0.85);
        float block = step(0.15, tickX) * step(tickX, 0.55);
        vec3 blockCol = mix(vec3(0.0, 0.85, 1.0), vec3(0.65, 0.33, 0.97), step(0.5, fract(uv.x * 4.0 + uTimeSec * 0.425)));
        col = mix(col, blockCol, block);
    }

    // Layer 5: Rotating precision clock sweep on right
    vec2 clockCenter = vec2(0.52, 0.06);
    float clockD = length(p - clockCenter);
    float clockRing = smoothstep(0.13, 0.124, clockD) - smoothstep(0.116, 0.11, clockD);
    col += vec3(0.85, 0.92, 1.0) * clockRing;
    vec2 rel = p - clockCenter;
    float ang = uTimeSec * 2.2;
    vec2 dir = vec2(cos(ang), sin(ang));
    float proj = clamp(dot(rel, dir), 0.0, 0.11);
    float handDist = length(rel - dir * proj);
    col += vec3(1.0, 0.65, 0.15) * smoothstep(0.009, 0.004, handDist);

    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
"""

    /**
     * Motion Estimation (ME) fragment shader running on a quarter-res FBO.
     * Uses coarse-to-fine multi-tap block matching with luma SAD to estimate per-tile motion vectors
     * from texPrev -> texCurr, outputting:
     *   R: normalized mvX (-maxDisp..+maxDisp mapped to 0..1)
     *   G: normalized mvY (-maxDisp..+maxDisp mapped to 0..1)
     *   B: confidence (high when texture gradient is rich and best SAD beats zero-motion cleanly)
     *   A: normalized min SAD (used by MC pass for scene-cut & occlusion protection)
     */
    const val MOTION_ESTIMATION_FRAGMENT = """#version 300 es
precision highp float;
in vec2 vUv;
uniform sampler2D uPrevTex;
uniform sampler2D uCurrTex;
uniform vec2 uTexelSize;     // 1.0 / sourceTexWidth, 1.0 / sourceTexHeight
uniform float uSearchRadius; // grid pixels in source space (scaled down for step search)
out vec4 fragColor;

float luma(vec3 c) {
    return dot(c, vec3(0.299, 0.587, 0.114));
}

float blockSad(vec2 uv, vec2 dispUv) {
    vec2 s = uTexelSize * 2.0;
    float err = 0.0;
    // 5-point cross patch for fast, cache-friendly luma SAD
    err += abs(luma(texture(uPrevTex, uv).rgb) - luma(texture(uCurrTex, uv + dispUv).rgb));
    err += abs(luma(texture(uPrevTex, uv + vec2(s.x, 0.0)).rgb) - luma(texture(uCurrTex, uv + dispUv + vec2(s.x, 0.0)).rgb));
    err += abs(luma(texture(uPrevTex, uv - vec2(s.x, 0.0)).rgb) - luma(texture(uCurrTex, uv + dispUv - vec2(s.x, 0.0)).rgb));
    err += abs(luma(texture(uPrevTex, uv + vec2(0.0, s.y)).rgb) - luma(texture(uCurrTex, uv + dispUv + vec2(0.0, s.y)).rgb));
    err += abs(luma(texture(uPrevTex, uv - vec2(0.0, s.y)).rgb) - luma(texture(uCurrTex, uv + dispUv - vec2(0.0, s.y)).rgb));
    return err * 0.2;
}

void main() {
    float maxPx = clamp(uSearchRadius * 2.5, 8.0, 56.0);
    vec2 bestDisp = vec2(0.0);
    float zeroSad = blockSad(vUv, vec2(0.0));
    float bestSad = zeroSad;

    // Coarse 5x5 search across +-maxPx
    float coarseStep = maxPx * 0.5;
    for (int iy = -2; iy <= 2; iy++) {
        for (int ix = -2; ix <= 2; ix++) {
            if (ix == 0 && iy == 0) continue;
            vec2 candPx = vec2(float(ix), float(iy)) * coarseStep;
            vec2 candUv = candPx * uTexelSize;
            float sad = blockSad(vUv, candUv) + length(candPx) * 0.0004;
            if (sad < bestSad) {
                bestSad = sad;
                bestDisp = candUv;
            }
        }
    }

    // Fine 3x3 diamond refinement around best coarse candidate
    float fineStep = coarseStep * 0.42;
    vec2 coarseBase = bestDisp;
    for (int iy = -1; iy <= 1; iy++) {
        for (int ix = -1; ix <= 1; ix++) {
            if (ix == 0 && iy == 0) continue;
            vec2 candUv = coarseBase + vec2(float(ix), float(iy)) * fineStep * uTexelSize;
            float sad = blockSad(vUv, candUv);
            if (sad < bestSad) {
                bestSad = sad;
                bestDisp = candUv;
            }
        }
    }

    // Sub-pixel parabolic/half-step micro refinement
    float microStep = fineStep * 0.45;
    vec2 fineBase = bestDisp;
    for (int k = 0; k < 4; k++) {
        vec2 dir = (k == 0) ? vec2(1.0, 0.0) : (k == 1) ? vec2(-1.0, 0.0) : (k == 2) ? vec2(0.0, 1.0) : vec2(0.0, -1.0);
        vec2 candUv = fineBase + dir * microStep * uTexelSize;
        float sad = blockSad(vUv, candUv);
        if (sad < bestSad) {
            bestSad = sad;
            bestDisp = candUv;
        }
    }

    vec2 maxUv = vec2(maxPx) * uTexelSize;
    vec2 normMv = clamp(bestDisp / max(maxUv, vec2(1e-5)), -1.0, 1.0);
    float gain = clamp((zeroSad - bestSad) * 8.0 + (1.0 - bestSad * 3.0) * 0.4, 0.0, 1.0);

    fragColor = vec4(
        normMv.x * 0.5 + 0.5,
        normMv.y * 0.5 + 0.5,
        gain,
        clamp(bestSad, 0.0, 1.0)
    );
}
"""

    /**
     * Motion Compensation (MC) fragment shader executed at up to 120 FPS VSync.
     * Performs spatially smoothed bidirectional warping, occlusion/scene-cut protection,
     * directional de-blur crispness, clear-motion persistence scaling, and optional A/B split view.
     */
    const val MOTION_COMPENSATION_FRAGMENT = """#version 300 es
precision highp float;
in vec2 vUv;
uniform sampler2D uPrevTex;
uniform sampler2D uCurrTex;
uniform sampler2D uMotionTex;
uniform vec2 uTexelSize;
uniform vec2 uMotionTexelSize;
uniform float uSearchRadius;
uniform float uAlpha;             // 0.0 = texPrev, 1.0 = texCurr
uniform float uDeBlur;            // 0.0..1.0
uniform float uSceneCutThreshold; // 0.05..0.80
uniform float uClearMotionBfi;    // 0.0..0.35
uniform float uMemcEnabled;       // 1.0 or 0.0
uniform float uSplitCompare;      // 1.0 or 0.0
uniform float uSplitPos;          // 0.5
out vec4 fragColor;

void main() {
    vec4 rawCurr = texture(uCurrTex, vUv);
    if (uMemcEnabled < 0.5) {
        fragColor = rawCurr;
        return;
    }

    // Split-Screen comparison: Left shows raw un-interpolated source frames, Right shows MEMC 120fps
    if (uSplitCompare > 0.5) {
        if (abs(vUv.x - uSplitPos) < 0.0022) {
            fragColor = vec4(0.0, 0.88, 1.0, 1.0);
            return;
        }
        if (vUv.x < uSplitPos) {
            fragColor = rawCurr;
            return;
        }
    }

    // 5-tap spatial smoothing on motion field to suppress block boundaries & haloing
    vec4 mC = texture(uMotionTex, vUv);
    vec4 mL = texture(uMotionTex, vUv - vec2(uMotionTexelSize.x, 0.0));
    vec4 mR = texture(uMotionTex, vUv + vec2(uMotionTexelSize.x, 0.0));
    vec4 mU = texture(uMotionTex, vUv + vec2(0.0, uMotionTexelSize.y));
    vec4 mD = texture(uMotionTex, vUv - vec2(0.0, uMotionTexelSize.y));
    vec4 mAvg = (mC * 2.0 + mL + mR + mU + mD) / 6.0;

    float maxPx = clamp(uSearchRadius * 2.5, 8.0, 56.0);
    vec2 mvUv = (mAvg.xy * 2.0 - 1.0) * (maxPx * uTexelSize);
    float confidence = mAvg.z;
    float sadErr = mAvg.w;

    // Scene-cut / severe occlusion protection: snap cleanly to curr frame instead of smearing
    float cutMask = smoothstep(uSceneCutThreshold, uSceneCutThreshold + 0.14, sadErr);
    if (cutMask > 0.92) {
        fragColor = rawCurr;
        return;
    }

    // Bidirectional motion-compensated frame synthesis
    vec2 uvPrev = clamp(vUv + mvUv * uAlpha, vec2(0.001), vec2(0.999));
    vec2 uvCurr = clamp(vUv - mvUv * (1.0 - uAlpha), vec2(0.001), vec2(0.999));

    vec3 colPrev = texture(uPrevTex, uvPrev).rgb;
    vec3 colCurr = texture(uCurrTex, uvCurr).rgb;

    // Halo guard: if warped samples disagree wildly, trust the closer temporal anchor
    float warpDiff = length(colPrev - colCurr);
    float haloGuard = smoothstep(0.32, 0.68, warpDiff);
    vec3 warpedBlend = mix(colPrev, colCurr, uAlpha);
    vec3 nearestAnchor = (uAlpha < 0.5) ? texture(uPrevTex, vUv).rgb : rawCurr.rgb;

    vec3 outCol = mix(warpedBlend, nearestAnchor, max(cutMask, haloGuard * (1.0 - confidence * 0.5)));

    // De-Blur directional crispness enhancement
    if (uDeBlur > 0.02) {
        vec3 n1 = texture(uCurrTex, clamp(uvCurr + vec2(uTexelSize.x, 0.0), vec2(0.001), vec2(0.999))).rgb;
        vec3 n2 = texture(uCurrTex, clamp(uvCurr - vec2(uTexelSize.x, 0.0), vec2(0.001), vec2(0.999))).rgb;
        vec3 n3 = texture(uCurrTex, clamp(uvCurr + vec2(0.0, uTexelSize.y), vec2(0.001), vec2(0.999))).rgb;
        vec3 n4 = texture(uCurrTex, clamp(uvCurr - vec2(0.0, uTexelSize.y), vec2(0.001), vec2(0.999))).rgb;
        vec3 blurAvg = (n1 + n2 + n3 + n4) * 0.25;
        vec3 detail = clamp(outCol - blurAvg, vec3(-0.18), vec3(0.18));
        outCol = clamp(outCol + detail * (uDeBlur * 0.85), 0.0, 1.0);
    }

    // Optional Clear-Motion BFI duty modulation on intermediate frames
    if (uClearMotionBfi > 0.01 && uAlpha > 0.08 && uAlpha < 0.92) {
        outCol *= (1.0 - uClearMotionBfi);
    }

    fragColor = vec4(outCol, 1.0);
}
"""
}
