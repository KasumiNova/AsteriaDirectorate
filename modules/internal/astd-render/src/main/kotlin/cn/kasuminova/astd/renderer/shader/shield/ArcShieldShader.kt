package cn.kasuminova.astd.renderer.shader.shield

import cn.kasuminova.astd.impl.render.ShaderCompatibility

internal object ArcShieldShader {

    private const val PROGRAM_ID = "astd_arc_shield"

    const val VERTEX_SOURCE = ShieldShaderCompiler.SHARED_VERTEX_SOURCE

    // NOTE: GLSL sources and comments must be ASCII only for Starsector OpenGL lexer compatibility.
    const val FRAGMENT_SOURCE = """
        uniform float u_time;
        uniform vec4 u_params0;
        uniform vec4 u_params1;
        uniform vec4 u_params2;
        uniform vec3 u_ringColor;
        uniform vec4 u_hit0;
        uniform vec4 u_hit1;
        uniform vec4 u_hit2;
        uniform vec4 u_hit3;

        varying vec2 v_local;

        const float PI = 3.14159265359;
        const float TWO_PI = 6.28318530718;

        float arc_sq(float v) {
          return v * v;
        }

        float arc_hash(float n) {
          return fract(sin(n) * 43758.5453);
        }

        float arc_hitDent(vec4 h, float theta) {
          if (h.w <= 0.5 || h.y >= 1.0) return 0.0;
          float dAng = abs(atan(sin(theta - h.x), cos(theta - h.x)));
          float dentEnv = smoothstep(0.0, 0.08, h.y) * exp(-h.y * 4.5);
          float dentWidth = mix(0.09, 0.25, h.z);
          float dentDepth = smoothstep(0.38, 1.0, h.z) * 7.2;
          return -dentDepth * dentEnv * exp(-arc_sq(dAng / dentWidth));
        }

        vec3 arc_evalHit(
          vec4 h,
          float theta,
          float absTheta,
          float r,
          float radiusPx,
          float radPxDist,
          float innerLine,
          float innerSoft,
          float tickDot,
          float segCount,
          vec3 coreIce,
          vec3 ringTint
        ) {
          if (h.w <= 0.5 || h.y >= 1.0) return vec3(0.0);

          float hitTheta = h.x;
          float hitAge = clamp(h.y, 0.0, 1.0);
          float s = clamp(h.z, 0.15, 1.0);
          float hitAngDelta = abs(atan(sin(theta - hitTheta), cos(theta - hitTheta)));

          float hEnvFast = exp(-hitAge * (5.6 - 1.8 * s)) * smoothstep(0.0, 0.035, hitAge);
          float hEnvWave = (1.0 - smoothstep(0.55, 1.0, hitAge)) * smoothstep(0.0, 0.045, hitAge);
          float hitArcPx = hitAngDelta * r * radiusPx;
          float hitRadPx = radPxDist;

          float patchArcW = mix(20.0, 52.0, s);
          float patchRadW = mix(4.6, 14.0, s);
          float patchCore = exp(-arc_sq(hitArcPx / (patchArcW * 0.38))) * exp(-arc_sq(hitRadPx / (patchRadW * 0.42)));
          float patchGlow = exp(-arc_sq(hitArcPx / patchArcW)) * exp(-arc_sq(hitRadPx / patchRadW));
          float tapFlare = exp(-abs(hitRadPx) * 0.52) * exp(-hitArcPx / mix(14.0, 32.0, s));

          vec3 acc = coreIce * (patchCore * (0.72 + 0.62 * s) + tapFlare * (0.42 + 0.30 * s)) * hEnvFast
                   + ringTint * patchGlow * (0.44 + 0.46 * s) * hEnvFast;

          float waveWeight = smoothstep(0.30, 0.54, s);
          if (waveWeight > 0.01) {
            float maxTravelPx = mix(125.0, 260.0, clamp((s - 0.32) / 0.68, 0.0, 1.0));
            float travelPx = maxTravelPx * (1.0 - pow(max(1.0 - hitAge, 0.0001), 1.8));
            float waveSigma = mix(18.0, 30.0, s);
            float waveFront = exp(-arc_sq((hitArcPx - travelPx) / waveSigma));
            float waveTrail = exp(-max(0.0, travelPx - hitArcPx) / (waveSigma * 2.4)) * step(hitArcPx, travelPx + waveSigma);

            float onOuter = exp(-arc_sq(hitRadPx / 2.8));
            float onOuterHalo = exp(-arc_sq(hitRadPx / 8.5)) * 0.46;
            float onInner = (innerLine + tickDot) * 1.55 + innerSoft * 0.9;
            float railWave = (waveFront * (onOuter * 1.05 + onOuterHalo + onInner * 0.85)
                            + waveTrail * (onOuter * 0.32 + onInner * 0.42)) * waveWeight * hEnvWave;

            float medArc = exp(-arc_sq(hitAngDelta / mix(0.15, 0.32, hitAge)))
                         * smoothstep(0.84, 0.98, r) * (1.0 - smoothstep(1.0, 1.025, r));
            acc += mix(ringTint, coreIce, 0.58) * railWave * (0.78 + 0.46 * s)
                 + ringTint * medArc * 0.32 * waveWeight * hEnvFast;
          }

          float heavyWeight = smoothstep(0.62, 0.92, s);
          if (heavyWeight > 0.01) {
            float hs = 20.0 + 8.0 * (1.0 - hitAge);
            float hax = hitArcPx / hs;
            float hay = hitRadPx / hs;
            float hStar = exp(-abs(hay) * 5.0) * exp(-abs(hax) * 0.78) * 1.15
                        + exp(-abs(hax) * 5.4) * exp(-abs(hay) * 1.55) * 0.66;
            acc += coreIce * hStar * heavyWeight * hEnvFast * 1.05;

            float stressSpreadAng = mix(0.14, 0.48, hitAge);
            float stressMask = exp(-arc_sq(hitAngDelta / max(stressSpreadAng, 0.05)))
                             * smoothstep(0.74, 0.94, r) * (1.0 - smoothstep(1.0, 1.025, r));
            float shockR = mix(0.99, 0.77, 1.0 - pow(max(1.0 - hitAge, 0.0001), 1.6));
            float shockFront = exp(-arc_sq((r - shockR) * radiusPx / 4.4)) * stressMask;
            float stressRipple = pow(max(0.5 + 0.5 * cos((1.0 - r) * radiusPx * 0.34 - hitAge * 9.0), 0.0001), 5.0);
            float stressRadLines = pow(max(0.5 + 0.5 * cos(absTheta * segCount), 0.0001), 10.0);
            acc += coreIce * shockFront * 0.55 * heavyWeight * hEnvWave
                 + ringTint * stressMask * (stressRipple * 0.42 + stressRadLines * 0.20) * heavyWeight * hEnvWave;

            float hFilWave = sin(theta * 16.0 - u_time * 28.0) * 1.9 + sin(theta * 29.0 + u_time * 22.0) * 1.1;
            float hFil = exp(-arc_sq((hitRadPx - hFilWave) / 1.15)) * exp(-arc_sq(hitArcPx / (82.0 * (0.3 + hitAge))));
            acc += mix(ringTint, coreIce, 0.6) * hFil * heavyWeight * hEnvFast * 0.80;
          }

          return acc;
        }

        void main() {
          float radiusPx = max(u_params0.x, 40.0);
          float activeArcDeg = clamp(u_params0.y, 0.0, 360.0);
          float openingRate = clamp(u_params0.z, 0.0, 1.0);
          float sinceOpen = u_params0.w;

          float fx = clamp(u_params1.x, 0.0, 1.0);
          float lockFlash = clamp(u_params1.y, 0.0, 1.0);
          float overloadT = u_params1.z;
          float flowPhase = u_params1.w;

          float alphaScale = clamp(u_params2.x, 0.0, 1.5);
          if (alphaScale <= 0.001) {
            gl_FragColor = vec4(0.0);
            return;
          }

          vec2 pn = v_local * 1.15;
          float r = length(pn);
          if (r < 0.58 || r > 1.145) {
            gl_FragColor = vec4(0.0);
            return;
          }

          float theta = atan(pn.x, pn.y);
          float absTheta = abs(theta);
          float halfArc = radians(activeArcDeg) * 0.5;

          float fullClose = smoothstep(352.0, 359.5, activeArcDeg);
          float openEndWeight = 1.0 - fullClose;
          float endAngleMargin = max(0.004, 2.8 / max(r * radiusPx, 12.0));
          float sectorMask = mix(1.0 - smoothstep(halfArc - endAngleMargin, halfArc + endAngleMargin, absTheta), 1.0, fullClose);

          vec3 ringTint = mix(vec3(0.70, 0.89, 1.00), clamp(u_ringColor, vec3(0.0), vec3(1.0)), 0.72);
          vec3 baseBlue = ringTint * vec3(0.52, 0.76, 0.98);
          vec3 coreIce = mix(vec3(0.92, 0.98, 1.00), ringTint, 0.22);
          vec3 overloadFringe = vec3(0.56, 0.62, 1.00);
          vec3 stressTint = mix(ringTint, coreIce, fx * 0.45);

          vec3 col = vec3(0.0);
          float alphaOut = 0.0;

          if (overloadT >= 0.0) {
            if (overloadT <= 1.0 && r >= 0.72) {
              float ov = overloadT;
              float segCount = clamp(floor(TWO_PI * radiusPx / 44.0), 10.0, 44.0);
              float segCoordOuter = (theta + PI) * segCount / TWO_PI;
              float segIdx = floor(segCoordOuter);
              float segFrac = fract(segCoordOuter);
              float h1 = arc_hash(segIdx * 127.1 + 19.3);
              float h2 = arc_hash(segIdx * 269.5 + 73.1);
              float h3 = arc_hash(segIdx * 419.2 + 11.7);

              float segCoordInner = segCoordOuter + 0.45;
              float segIdxIn = floor(segCoordInner);
              float segFracIn = fract(segCoordInner);
              float hi1 = arc_hash(segIdxIn * 193.7 + 41.9);
              float hi2 = arc_hash(segIdxIn * 317.3 + 89.2);

              float flashEnv = exp(-ov * 18.0) * smoothstep(0.0, 0.018, ov);
              float jitterOv = (sin(theta * 22.0 + ov * 48.0) * 0.6 + sin(theta * 37.0 - ov * 65.0) * 0.4) * (1.0 - ov) * 2.8;

              float segStart = 0.03 + h1 * 0.13;
              float segLife = clamp((ov - segStart) / (0.46 + h2 * 0.40), 0.0, 1.0);
              float segAlive = 1.0 - smoothstep(0.55, 1.0, segLife);
              float stutter = 0.65 + 0.35 * sin(ov * (55.0 + h3 * 45.0) + h1 * 12.0);
              segAlive *= mix(1.0, stutter, smoothstep(0.25, 0.85, segLife));

              float driftBase = max(0.0001, ov - 0.04);
              float driftPx = pow(driftBase, 1.22) * (12.0 + h2 * 40.0) * step(0.04, ov);
              float gapHalf = 0.065 + 0.25 * pow(max(ov, 0.0001), 1.1) + h3 * 0.07 * ov;
              float segEdge = 0.045;
              float segArcMask = smoothstep(gapHalf - segEdge, gapHalf + segEdge, segFrac)
                               * (1.0 - smoothstep(1.0 - gapHalf - segEdge, 1.0 - gapHalf + segEdge, segFrac));

              float ovOuterDist = (r - 1.0) * radiusPx - driftPx - jitterOv * 0.65;
              float ovOuterSpine = exp(-arc_sq(ovOuterDist / (1.45 - 0.4 * ov))) * segArcMask * segAlive;
              float ovOuterGlow = exp(-arc_sq(ovOuterDist / 5.5)) * segArcMask * segAlive * 0.38;

              float railOffsetPx = clamp(radiusPx * 0.056, 7.5, 16.5);
              float inLife = clamp((ov - (0.04 + hi1 * 0.12)) / (0.42 + hi2 * 0.36), 0.0, 1.0);
              float inAlive = 1.0 - smoothstep(0.50, 1.0, inLife);
              float gapHalfIn = 0.08 + 0.26 * pow(max(ov, 0.0001), 1.08);
              float segArcMaskIn = smoothstep(gapHalfIn - segEdge, gapHalfIn + segEdge, segFracIn)
                                 * (1.0 - smoothstep(1.0 - gapHalfIn - segEdge, 1.0 - gapHalfIn + segEdge, segFracIn));
              float inDriftBase = max(0.0001, ov - 0.05);
              float innerDrift = pow(inDriftBase, 1.2) * (4.0 + hi2 * 22.0) * step(0.05, ov) - 5.0 * ov;
              float ovInnerDist = (r - (1.0 - railOffsetPx / radiusPx)) * radiusPx - innerDrift;
              float ovInnerLine = exp(-arc_sq(ovInnerDist / 1.25)) * segArcMaskIn * inAlive * 0.56;

              float breakDist = min(abs(segFrac - gapHalf), abs(segFrac - (1.0 - gapHalf)));
              float breakSpark = exp(-arc_sq(breakDist / 0.025)) * exp(-arc_sq(ovOuterDist / 3.2)) * segAlive * smoothstep(0.05, 0.22, ov);

              float flashRim = exp(-arc_sq(((r - 1.0) * radiusPx - jitterOv) / 3.2)) * flashEnv;
              float flashHalo = exp(-arc_sq(((r - 1.0) * radiusPx) / 14.0)) * flashEnv * 0.55;

              float filEnv = smoothstep(0.02, 0.10, ov) * (1.0 - smoothstep(0.28, 0.62, ov));
              float filW = sin(theta * 15.0 + ov * 42.0) * 3.8 + sin(theta * 29.0 - ov * 58.0) * 2.1;
              float filPack = pow(max(0.5 + 0.5 * sin(theta * 5.0 - ov * 18.0 + 1.2), 0.0001), 5.0);
              float filArc = exp(-arc_sq(((r - 1.0) * radiusPx - driftPx * 0.45 - filW) / 1.25)) * filPack * filEnv;

              vec3 ovRailCol = mix(coreIce, overloadFringe, smoothstep(0.10, 0.72, ov) * 0.55);
              col += (ovRailCol * (ovOuterSpine * 0.75 + ovInnerLine)
                   + mix(ringTint, overloadFringe, 0.45) * (ovOuterGlow + filArc * 0.68)
                   + coreIce * (breakSpark * 0.62 + flashRim * 0.95)
                   + mix(ringTint, overloadFringe, 0.35) * flashHalo) * sectorMask;

              alphaOut += (ovOuterSpine * 0.7 + ovOuterGlow * 0.6 + ovInnerLine * 0.5 + breakSpark * 0.55 + flashRim * 0.85 + flashHalo * 0.5 + filArc * 0.5) * sectorMask;

              if (openEndWeight > 0.01) {
                float dAng = absTheta - halfArc;
                float tipArcPx = dAng * r * radiusPx;
                float tipRadPx = (r - 1.0) * radiusPx - ov * 10.0;
                float fuseEnv = exp(-ov * 6.5);
                float starScale = clamp(radiusPx * 0.032, 5.5, 9.2) * (1.25 - 0.65 * ov);
                float ax = tipArcPx / starScale;
                float ay = tipRadPx / starScale;
                float fuseStar = exp(-(ax * ax + ay * ay) * 4.5) * 0.9
                               + exp(-abs(ay) * 6.0) * exp(-abs(ax) * 1.4) * 0.7;
                col += mix(coreIce, overloadFringe, 0.35) * fuseStar * fuseEnv * openEndWeight;
                alphaOut += fuseStar * fuseEnv * 0.75 * openEndWeight;
              }
            }
            gl_FragColor = vec4(col * alphaScale, clamp(alphaOut * alphaScale, 0.0, 1.0));
            return;
          }

          float activeMask = smoothstep(0.5, 4.0, activeArcDeg);

          float dentPx = arc_hitDent(u_hit0, theta)
                       + arc_hitDent(u_hit1, theta)
                       + arc_hitDent(u_hit2, theta)
                       + arc_hitDent(u_hit3, theta);
          dentPx = max(dentPx, -9.5);

          float highFlux = smoothstep(0.62, 1.0, fx);
          float tremorWave = sin(theta * 14.0 - u_time * 16.0) * 0.55 + sin(theta * 23.0 + u_time * 21.0) * 0.45;
          float rJitterPx = highFlux * tremorWave * 1.15;
          float radPxDist = (r - 1.0) * radiusPx - dentPx;
          float outerDistPx = radPxDist - rJitterPx;

          // Rim-only glass energy skin (strictly empty inside r < 0.78)
          float rimBase = smoothstep(0.78, 1.0, r);
          float rimFresnel = pow(max(rimBase, 0.0001), 2.7) * step(0.78, r) * (1.0 - smoothstep(1.0, 1.04, r));
          float microSheen = 0.5 + 0.5 * sin(theta * 6.0 - flowPhase * 1.4 + r * 14.0);
          float skinVal = rimFresnel * (0.10 + 0.028 * microSheen + 0.045 * fx);
          col += mix(baseBlue, ringTint, 0.45) * skinVal * sectorMask * activeMask;
          alphaOut += skinVal * 0.85 * sectorMask * activeMask;

          // Primary outer rail
          float outerSpine = exp(-arc_sq(outerDistPx / 1.32));
          float outerGlow = exp(-arc_sq(outerDistPx / 5.2)) * (0.22 + 0.11 * fx);
          float outerOuterHalo = exp(-arc_sq(max(outerDistPx, 0.0) / 10.5)) * smoothstep(-2.0, 0.5, outerDistPx) * (0.095 + 0.075 * fx);
          float rimOrbit = 0.87 + 0.13 * (0.5 + 0.5 * cos(theta * 3.0 - flowPhase * 1.15));
          vec3 primaryRailCol = coreIce * outerSpine * (0.50 + 0.24 * fx) * rimOrbit
                              + stressTint * (outerGlow + outerOuterHalo);
          col += primaryRailCol * sectorMask * activeMask;
          alphaOut += (outerSpine * 0.55 + outerGlow * 0.7 + outerOuterHalo * 0.5) * sectorMask * activeMask;

          // Secondary segmented inner rail
          float railOffsetPx = clamp(radiusPx * 0.056, 7.5, 16.5);
          float innerRailR = 1.0 - railOffsetPx / radiusPx;
          float innerDistPx = (r - innerRailR) * radiusPx - dentPx * 0.65;

          float segCount = clamp(floor(TWO_PI * radiusPx / 46.0), 8.0, 44.0);
          float segCoord = absTheta * segCount / TWO_PI;
          float segFrac = fract(segCoord);
          float dashEdge = 0.055;
          float dashMask = smoothstep(0.13 - dashEdge, 0.13 + dashEdge, segFrac)
                         * (1.0 - smoothstep(0.87 - dashEdge, 0.87 + dashEdge, segFrac));
          float tickDist = min(segFrac, 1.0 - segFrac);
          float tickDot = exp(-arc_sq(tickDist / 0.032)) * exp(-arc_sq(innerDistPx / 1.75));

          float innerLine = exp(-arc_sq(innerDistPx / 1.12)) * dashMask;
          float innerSoft = exp(-arc_sq(innerDistPx / 3.4)) * dashMask * 0.26;

          float patA = 0.5 + 0.5 * cos(theta * 2.0 - flowPhase * 0.92);
          float patB = 0.5 + 0.5 * cos(theta * 2.0 + flowPhase * 0.68 + 1.4);
          float patrol = 0.68 + 0.32 * max(patA, patB * 0.85);

          float endClear = mix(smoothstep(0.0, 9.0 / radiusPx, max(0.0, halfArc - absTheta)), 1.0, fullClose);
          float innerRailStrength = (0.185 + 0.075 * fx) * patrol * endClear;
          vec3 innerRailCol = mix(baseBlue, coreIce, 0.55) * (innerLine + innerSoft + tickDot * 0.75) * innerRailStrength;
          col += innerRailCol * sectorMask * activeMask;
          alphaOut += (innerLine + tickDot * 0.6) * innerRailStrength * sectorMask * activeMask;

          // Arc boundary anchors (non-360 open sector shields)
          if (openEndWeight > 0.001) {
            float dAng = absTheta - halfArc;
            float tipArcPx = dAng * r * radiusPx;
            float tipRadPx = (r - 1.0) * radiusPx;

            float radSpanMask = smoothstep(0.74, 0.96, r) * (1.0 - smoothstep(0.998, 1.018, r));
            float boundLine = exp(-arc_sq(tipArcPx / 1.35)) * radSpanMask;
            float boundGlow = exp(-arc_sq(tipArcPx / 4.6)) * radSpanMask * 0.28;

            float clampLenPx = clamp(radiusPx * 0.065, 10.0, 22.0);
            float clampAlong = smoothstep(-clampLenPx, -2.0, tipArcPx) * (1.0 - smoothstep(0.0, 2.5, tipArcPx));
            float clampBand = exp(-arc_sq((r - (1.0 - railOffsetPx * 0.5 / radiusPx)) * radiusPx / (railOffsetPx * 0.40)));
            float clampBracket = clampAlong * clampBand * 0.14;

            float starScale = clamp(radiusPx * 0.031, 5.5, 9.2);
            float ax = tipArcPx / starScale;
            float ay = tipRadPx / starScale;
            float starCore = exp(-(ax * ax + ay * ay) * 5.4);
            float starArmTan = exp(-abs(ay) * 7.0) * exp(-abs(ax) * 1.28);
            float starArmRad = exp(-abs(ax) * 7.0) * exp(-abs(ay) * 1.75);
            float starShape = starCore * 0.80 + (starArmTan * 0.68 + starArmRad * 0.44);

            float anchorIntensity = (0.56 + 0.20 * fx) * openEndWeight * activeMask;
            vec3 anchorCol = mix(ringTint, coreIce, 0.55) * (boundLine * 0.40 + boundGlow + clampBracket)
                           + coreIce * starShape * 0.70
                           + ringTint * starShape * 0.34;
            col += anchorCol * anchorIntensity;
            alphaOut += (boundLine * 0.45 + starShape * 0.62) * anchorIntensity;
          }

          // Independent short ignition pulse (~0.38s)
          if (sinceOpen >= 0.0 && sinceOpen < 0.40) {
            float ignT = clamp(sinceOpen / 0.38, 0.0, 1.0);
            float ignEnv = sin(ignT * PI) * (1.0 - smoothstep(0.85, 1.0, ignT));
            float sweepR = mix(0.62, 1.01, 1.0 - arc_sq(1.0 - ignT));
            float sweepDistPx = (r - sweepR) * radiusPx;
            float sweepThin = exp(-arc_sq(sweepDistPx / 2.4)) * 0.34;
            float sweepHalo = exp(-arc_sq(sweepDistPx / 10.5)) * 0.24;
            vec3 ignCol = coreIce * sweepThin + ringTint * sweepHalo;
            col += ignCol * ignEnv * sectorMask * activeMask;
            alphaOut += (sweepThin * 0.7 + sweepHalo * 0.5) * ignEnv * sectorMask * activeMask;
          }

          // Slow-unfold angular construction wake
          if (openingRate > 0.002 && openEndWeight > 0.01) {
            float dAng = absTheta - halfArc;
            float behindAng = max(0.0, halfArc - absTheta);
            float tipArcPx = dAng * r * radiusPx;
            float tipRadPx = (r - 1.0) * radiusPx;

            float wedgeLenPx = clamp(radiusPx * 0.115, 16.0, 36.0);
            float wedgeTail = smoothstep(-wedgeLenPx, 0.0, tipArcPx) * (1.0 - smoothstep(0.0, 2.8, tipArcPx));
            float wedgeRim = exp(-arc_sq(tipRadPx / 2.1));
            float wedgeFlare = exp(-arc_sq(tipArcPx / 13.0)) * exp(-arc_sq(tipRadPx / 1.35));
            vec3 wedgeCol = coreIce * (wedgeTail * wedgeRim * 0.56 + wedgeFlare * 0.70)
                          + ringTint * wedgeTail * exp(-arc_sq(tipRadPx / 7.2)) * 0.34;

            float wakeSpanRad = clamp(62.0 / radiusPx, 0.18, 0.50);
            float wakeAngular = exp(-behindAng / (wakeSpanRad * 0.42)) * sectorMask;
            float wakeRadialBand = smoothstep(0.72, 0.96, r) * (1.0 - smoothstep(1.0, 1.03, r));

            float calibRings = pow(max(0.5 + 0.5 * cos(r * radiusPx * 0.30), 0.0001), 7.0);
            float calibRadials = pow(max(0.5 + 0.5 * cos(absTheta * segCount), 0.0001), 10.0);
            float wakeGrid = wakeAngular * wakeRadialBand * (calibRings * 0.22 + calibRadials * 0.14);
            float wakeRailBoost = wakeAngular * (innerLine + tickDot * 0.9) * 0.36;

            float advancingEdge = exp(-arc_sq(tipArcPx / 3.6)) * smoothstep(0.70, 0.98, r) * (1.0 - smoothstep(1.0, 1.025, r)) * 0.32;

            float filWave = sin(theta * 10.0 - u_time * 14.0) * 1.3 + sin(theta * 18.0 + u_time * 11.0) * 0.8;
            float filLocal = exp(-arc_sq((radPxDist - filWave) / 1.05)) * exp(-behindAng / (wakeSpanRad * 0.28)) * sectorMask;

            vec3 wakeCol = wedgeCol
                         + ringTint * (wakeGrid + advancingEdge)
                         + mix(ringTint, coreIce, 0.55) * (wakeRailBoost + filLocal * 0.28);

            float wakeStrength = openingRate * openEndWeight * activeMask;
            col += wakeCol * wakeStrength;
            alphaOut += (wedgeTail * wedgeRim * 0.55 + wakeGrid + wakeRailBoost * 0.65 + advancingEdge * 0.55 + filLocal * 0.25) * wakeStrength;
          }

          // 360-degree full-shield closure lock-in pulse
          if (lockFlash > 0.002) {
            float seamAng = abs(PI - absTheta);
            float seamArcPx = seamAng * r * radiusPx;
            float seamRadPx = (r - 1.0) * radiusPx;
            float seamStar = exp(-arc_sq(seamArcPx / 16.0)) * exp(-arc_sq(seamRadPx / 2.2))
                           + exp(-arc_sq(seamArcPx / 3.0)) * exp(-arc_sq(seamRadPx / 11.0)) * 0.75;
            float seamRingEcho = exp(-arc_sq(seamRadPx / 3.5)) * exp(-seamAng * 1.4) * 0.35;
            col += (coreIce * seamStar * 1.0 + ringTint * seamRingEcho) * lockFlash;
            alphaOut += (seamStar * 0.75 + seamRingEcho * 0.5) * lockFlash;
          }

          // 3-Tier Directional Impact Response across 4 concurrent slots
          vec3 impAccum = arc_evalHit(u_hit0, theta, absTheta, r, radiusPx, radPxDist, innerLine, innerSoft, tickDot, segCount, coreIce, ringTint)
                        + arc_evalHit(u_hit1, theta, absTheta, r, radiusPx, radPxDist, innerLine, innerSoft, tickDot, segCount, coreIce, ringTint)
                        + arc_evalHit(u_hit2, theta, absTheta, r, radiusPx, radPxDist, innerLine, innerSoft, tickDot, segCount, coreIce, ringTint)
                        + arc_evalHit(u_hit3, theta, absTheta, r, radiusPx, radPxDist, innerLine, innerSoft, tickDot, segCount, coreIce, ringTint);

          vec3 softImp = impAccum / (vec3(1.0) + 0.42 * impAccum);
          col += softImp * sectorMask * activeMask;
          alphaOut += length(softImp) * 0.54 * sectorMask * activeMask;

          gl_FragColor = vec4(col * alphaScale, clamp(alphaOut * alphaScale, 0.0, 1.0));
        }
    """

    private var cachedProgram: Int = 0
    private var compileAttempted: Boolean = false

    fun getProgram(): Int {
        if (cachedProgram > 0) return cachedProgram
        if (compileAttempted) return 0
        compileAttempted = true
        cachedProgram = ShieldShaderCompiler.compileProgram(PROGRAM_ID, VERTEX_SOURCE, FRAGMENT_SOURCE)
        return cachedProgram
    }

    fun releaseProgram() {
        if (cachedProgram > 0) {
            ShaderCompatibility.deleteProgram(cachedProgram)
            cachedProgram = 0
        }
        compileAttempted = false
    }
}
