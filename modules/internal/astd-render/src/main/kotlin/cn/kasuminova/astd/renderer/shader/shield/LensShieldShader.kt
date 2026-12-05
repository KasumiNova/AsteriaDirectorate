package cn.kasuminova.astd.renderer.shader.shield

import cn.kasuminova.astd.impl.render.ShaderCompatibility

internal object LensShieldShader {

    private const val PROGRAM_ID = "astd_lens_shield"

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

        float lens_sq(float v) {
          return v * v;
        }

        float lens_hash(float n) {
          return fract(sin(n) * 43758.5453);
        }

        float lens_hitWarp(vec4 h, float theta) {
          if (h.w <= 0.5 || h.y >= 1.0) return 0.0;
          float dAng = abs(atan(sin(theta - h.x), cos(theta - h.x)));
          float wEnv = smoothstep(0.0, 0.08, h.y) * exp(-h.y * 4.2);
          float wWidth = mix(0.11, 0.28, h.z);
          float u = dAng / wWidth;
          float curvWave = (1.0 - 0.85 * u * u) * exp(-0.5 * u * u);
          float wAmp = smoothstep(0.36, 1.0, h.z) * 6.5;
          return -wAmp * wEnv * curvWave;
        }

        vec3 lens_evalHit(
          vec4 h,
          float theta,
          float r,
          float radiusPx,
          float radPxDist,
          vec3 lensPearl,
          vec3 lensSoft,
          vec3 prismCool,
          vec3 prismWarm
        ) {
          if (h.w <= 0.5 || h.y >= 1.0) return vec3(0.0);

          float hitTheta = h.x;
          float hitAge = clamp(h.y, 0.0, 1.0);
          float s = clamp(h.z, 0.15, 1.0);
          float hitAngDelta = abs(atan(sin(theta - hitTheta), cos(theta - hitTheta)));

          float hEnvFast = exp(-hitAge * (5.4 - 1.7 * s)) * smoothstep(0.0, 0.035, hitAge);
          float hEnvWave = (1.0 - smoothstep(0.55, 1.0, hitAge)) * smoothstep(0.0, 0.045, hitAge);
          float hitArcPx = hitAngDelta * r * radiusPx;
          float hitRadPx = radPxDist;

          float patchArcW = mix(19.0, 50.0, s);
          float patchRadW = mix(4.6, 14.0, s);
          float patchCore = exp(-lens_sq(hitArcPx / (patchArcW * 0.36))) * exp(-lens_sq(hitRadPx / (patchRadW * 0.42)));
          float patchCool = exp(-lens_sq(hitArcPx / patchArcW)) * exp(-lens_sq((hitRadPx - 2.6) / patchRadW));
          float patchWarm = exp(-lens_sq(hitArcPx / patchArcW)) * exp(-lens_sq((hitRadPx + 2.6) / patchRadW));

          vec3 acc = lensPearl * patchCore * (0.74 + 0.60 * s) * hEnvFast
                   + prismCool * patchCool * (0.40 + 0.42 * s) * hEnvFast
                   + prismWarm * patchWarm * (0.40 + 0.42 * s) * hEnvFast;

          float waveWeight = smoothstep(0.30, 0.54, s);
          if (waveWeight > 0.01) {
            float maxTravelPx = mix(125.0, 255.0, clamp((s - 0.32) / 0.68, 0.0, 1.0));
            float travelPx = maxTravelPx * (1.0 - pow(max(1.0 - hitAge, 0.0001), 1.75));
            float waveSig = mix(19.0, 32.0, s);
            float wFront = exp(-lens_sq((hitArcPx - travelPx) / waveSig));
            float wCool = exp(-lens_sq((hitRadPx - 2.8) / 3.6));
            float wWarm = exp(-lens_sq((hitRadPx + 2.8) / 3.8));
            float wCore = exp(-lens_sq(hitRadPx / 2.4));

            acc += (lensPearl * wCore * 0.84 + prismCool * wCool * 0.62 + prismWarm * wWarm * 0.60) * wFront * waveWeight * hEnvWave * (0.78 + 0.42 * s);

            float hitDistPx = length(vec2(hitArcPx, (1.0 - r) * radiusPx));
            float rippleMaxPx = mix(56.0, 114.0, clamp((s - 0.32) / 0.68, 0.0, 1.0));
            float ripR = rippleMaxPx * (1.0 - pow(max(1.0 - hitAge, 0.0001), 1.65));
            float radialGuard = smoothstep(mix(0.80, 0.72, s), 0.94, r) * (1.0 - smoothstep(1.0, 1.025, r));

            float ringCool = exp(-lens_sq((hitDistPx - (ripR + 3.0)) / 4.0));
            float ringWarm = exp(-lens_sq((hitDistPx - (ripR - 3.0)) / 4.4));
            acc += (prismCool * ringCool * 0.58 + prismWarm * ringWarm * 0.54) * radialGuard * waveWeight * hEnvWave;
          }

          float heavyWeight = smoothstep(0.62, 0.92, s);
          if (heavyWeight > 0.01) {
            float hs = 21.0 + 8.0 * (1.0 - hitAge);
            float hax = hitArcPx / hs;
            float hay = hitRadPx / hs;
            float pTan = exp(-abs(hay) * 5.0) * exp(-abs(hax) * 0.78);
            float pDiagA = exp(-abs(hay - hax * 0.68) * 5.8) * exp(-abs(hax) * 1.20) * 0.58;
            float pDiagB = exp(-abs(hay + hax * 0.68) * 5.8) * exp(-abs(hax) * 1.20) * 0.58;
            acc += (lensPearl * pTan + prismCool * pDiagA + prismWarm * pDiagB) * heavyWeight * hEnvFast * 1.05;

            float hitDistPx = length(vec2(hitArcPx, (1.0 - r) * radiusPx));
            float ripR2 = 70.0 * (1.0 - pow(max(1.0 - hitAge, 0.0001), 1.55));
            float radialGuard2 = smoothstep(0.72, 0.92, r) * (1.0 - smoothstep(1.0, 1.025, r));
            float ring2 = exp(-lens_sq((hitDistPx - ripR2) / 5.0)) * radialGuard2;
            acc += mix(lensSoft, prismCool, 0.45) * ring2 * 0.50 * heavyWeight * hEnvWave;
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
          float endAngleMargin = max(0.004, 3.0 / max(r * radiusPx, 12.0));
          float sectorMask = mix(1.0 - smoothstep(halfArc - endAngleMargin, halfArc + endAngleMargin, absTheta), 1.0, fullClose);

          vec3 ringInput = clamp(u_ringColor, vec3(0.0), vec3(1.0));
          vec3 lensSoft = mix(vec3(0.84, 0.72, 1.00), ringInput, 0.58);
          vec3 lensViolet = lensSoft * vec3(0.86, 0.64, 1.00);
          vec3 lensPearl = mix(vec3(0.96, 0.92, 1.00), lensSoft, 0.20);
          vec3 prismCool = vec3(0.46, 0.80, 1.00);
          vec3 prismWarm = mix(vec3(0.88, 0.36, 0.98), lensViolet, 0.30);

          vec3 col = vec3(0.0);
          float alphaOut = 0.0;

          if (overloadT >= 0.0) {
            if (overloadT <= 1.0 && r >= 0.68) {
              float ov = overloadT;
              float flashEnv = exp(-ov * 16.0) * smoothstep(0.0, 0.02, ov);

              float splitOutPx = pow(max(ov, 0.0001), 0.85) * 28.0 + sin(theta * 7.0 + ov * 14.0) * 4.5 * ov;
              float splitInPx = -pow(max(ov, 0.0001), 0.90) * 22.0 + cos(theta * 9.0 - ov * 16.0) * 4.2 * ov;

              float tearWaveA = sin(theta * 11.0 + 1.4) * 0.5 + sin(theta * 19.0 - 2.1) * 0.35 + sin(theta * 29.0 + 0.7) * 0.15;
              float tearWaveB = sin(theta * 13.0 - 0.8) * 0.5 + sin(theta * 23.0 + 1.9) * 0.35 + cos(theta * 31.0 - 1.1) * 0.15;
              float tearThresh = mix(-0.95, 0.88, pow(max(ov, 0.0001), 0.82));
              float arcAliveOut = smoothstep(tearThresh, tearThresh + 0.34, tearWaveA) * (1.0 - smoothstep(0.62, 1.0, ov));
              float arcAliveIn = smoothstep(tearThresh - 0.08, tearThresh + 0.28, tearWaveB) * (1.0 - smoothstep(0.55, 0.96, ov));

              float distOut = (r - 1.0) * radiusPx - splitOutPx;
              float distIn = (r - 1.0) * radiusPx - splitInPx;

              float ribbonOut = exp(-lens_sq(distOut / (1.8 + 2.8 * ov))) * arcAliveOut;
              float haloOut = exp(-lens_sq(distOut / (7.5 + 6.0 * ov))) * arcAliveOut * 0.38;
              float ribbonIn = exp(-lens_sq(distIn / (1.8 + 2.6 * ov))) * arcAliveIn;
              float haloIn = exp(-lens_sq(distIn / (7.5 + 5.5 * ov))) * arcAliveIn * 0.36;

              float dustCount = clamp(floor(TWO_PI * radiusPx / 24.0), 14.0, 56.0);
              float dCoord = (theta + PI) * dustCount / TWO_PI;
              float dIdx = floor(dCoord);
              float dFrac = fract(dCoord) - 0.5;
              float dh1 = lens_hash(dIdx * 157.3 + 31.7);
              float dh2 = lens_hash(dIdx * 283.1 + 97.4);
              float dustRad = (dh1 - 0.42) * 34.0 * pow(max(ov, 0.0001), 0.85);
              float dustDistR = (r - 1.0) * radiusPx - dustRad;
              float dustDistA = dFrac * 24.0;
              float dustLife = smoothstep(0.06, 0.22, ov) * (1.0 - smoothstep(0.42 + dh2 * 0.46, 0.96, ov));
              float dustSpark = exp(-(dustDistR * dustDistR / 6.5 + dustDistA * dustDistA / 8.5)) * dustLife * (0.55 + 0.45 * sin(ov * 34.0 + dh1 * 20.0));

              float flashBand = exp(-lens_sq(((r - 1.0) * radiusPx) / 3.6)) * flashEnv;
              float flashHalo = exp(-lens_sq(((r - 1.0) * radiusPx) / 15.0)) * flashEnv * 0.52;

              vec3 ovCol = prismCool * (ribbonOut * 0.85 + haloOut)
                         + prismWarm * (ribbonIn * 0.82 + haloIn)
                         + lensPearl * (flashBand * 0.92 + dustSpark * 0.82)
                         + lensViolet * (flashHalo + dustSpark * 0.45);
              col += ovCol * sectorMask;
              alphaOut += (ribbonOut * 0.72 + ribbonIn * 0.68 + haloOut * 0.5 + haloIn * 0.5 + flashBand * 0.8 + dustSpark * 0.65) * sectorMask;

              if (openEndWeight > 0.01) {
                float dAng = absTheta - halfArc;
                float tipArcPx = dAng * r * radiusPx;
                float tipRadPx = (r - 1.0) * radiusPx;
                float cuspFade = exp(-ov * 6.0);
                float spread = 1.0 + ov * 2.4;
                float cOut = exp(-lens_sq(tipArcPx / (7.0 * spread))) * exp(-lens_sq((tipRadPx - ov * 14.0) / 3.5));
                float cIn = exp(-lens_sq(tipArcPx / (7.0 * spread))) * exp(-lens_sq((tipRadPx + ov * 12.0) / 3.5));
                col += (prismCool * cOut + prismWarm * cIn) * 0.75 * cuspFade * openEndWeight;
                alphaOut += (cOut + cIn) * 0.55 * cuspFade * openEndWeight;
              }
            }
            gl_FragColor = vec4(col * alphaScale, clamp(alphaOut * alphaScale, 0.0, 1.0));
            return;
          }

          float activeMask = smoothstep(0.5, 4.0, activeArcDeg);

          float lensWarpPx = lens_hitWarp(u_hit0, theta)
                           + lens_hitWarp(u_hit1, theta)
                           + lens_hitWarp(u_hit2, theta)
                           + lens_hitWarp(u_hit3, theta);
          lensWarpPx = clamp(lensWarpPx, -9.5, 6.0);

          float highFlux = smoothstep(0.58, 1.0, fx);
          float phaseRipplePx = highFlux * (sin(theta * 8.0 - u_time * 7.5) * 0.9 + sin(theta * 13.0 + u_time * 9.5) * 0.55);
          float radPxDist = (r - 1.0) * radiusPx - lensWarpPx;
          float rimDistPx = radPxDist - phaseRipplePx;

          // Rim-only thin-film optical interference skin (strictly empty inside r < 0.78)
          float rimBase = smoothstep(0.78, 1.0, r);
          float rimFresnel = pow(max(rimBase, 0.0001), 2.5) * step(0.78, r) * (1.0 - smoothstep(1.0, 1.045, r));
          float waveA = sin(theta * 5.0 - flowPhase * 0.95 + (1.0 - r) * 26.0);
          float waveB = sin(theta * 7.0 + flowPhase * 0.74 - (1.0 - r) * 19.0 + 1.3);
          float causticBand = pow(max(0.5 + 0.5 * (waveA * 0.55 + waveB * 0.45), 0.0001), 2.4);
          vec3 filmTint = mix(prismCool, prismWarm, 0.5 + 0.35 * sin(theta * 3.0 - flowPhase * 0.55 + (1.0 - r) * 18.0));
          vec3 skinCol = mix(lensViolet, filmTint, 0.38) * rimFresnel * (0.095 + 0.068 * causticBand + 0.05 * fx);
          col += skinCol * sectorMask * activeMask;
          alphaOut += rimFresnel * (0.10 + 0.06 * causticBand + 0.04 * fx) * sectorMask * activeMask;

          // Einstein-ring chromatic prism rim
          float dispPx = 2.2 + 1.8 * fx;
          float mainSpine = exp(-lens_sq(rimDistPx / 1.35));
          float outerCool = exp(-lens_sq((rimDistPx - dispPx) / 2.2));
          float innerWarm = exp(-lens_sq((rimDistPx + dispPx) / 2.5));
          float outerAir = exp(-lens_sq(max(rimDistPx, 0.0) / 11.5)) * smoothstep(-2.0, 0.5, rimDistPx) * (0.10 + 0.07 * fx);

          float lobeA = 0.5 + 0.5 * cos(theta * 2.0 - flowPhase * 0.85);
          float lobeB = 0.5 + 0.5 * cos(theta * 3.0 + flowPhase * 0.62 + 1.2);
          float causticGlide = 0.76 + 0.24 * max(lobeA, lobeB * 0.85);

          float innerRingOffsetPx = clamp(radiusPx * 0.058, 7.0, 15.0);
          float innerRingDist = (r - (1.0 - innerRingOffsetPx / radiusPx)) * radiusPx - lensWarpPx * 0.65;
          float innerHaloMod = 0.42 + 0.58 * pow(max(0.5 + 0.5 * cos(theta * 4.0 - flowPhase * 0.75 + sin(theta * 2.0)), 0.0001), 1.6);
          float innerCont = exp(-lens_sq(innerRingDist / 1.35)) * innerHaloMod * (0.17 + 0.08 * fx);
          float innerContSoft = exp(-lens_sq(innerRingDist / 4.2)) * innerHaloMod * (0.075 + 0.04 * fx);

          vec3 prismRimCol = lensPearl * mainSpine * (0.48 + 0.24 * fx) * causticGlide
                           + prismCool * outerCool * (0.24 + 0.14 * fx) * causticGlide
                           + prismWarm * innerWarm * (0.25 + 0.14 * fx)
                           + mix(lensViolet, prismCool, 0.35) * outerAir
                           + mix(lensSoft, prismCool, 0.35 * lobeA) * (innerCont + innerContSoft);
          col += prismRimCol * sectorMask * activeMask;
          alphaOut += (mainSpine * 0.54 + (outerCool + innerWarm) * 0.22 + outerAir * 0.5 + innerCont * 0.65) * sectorMask * activeMask;

          // Refractive lens cusps (non-360 open sector shields)
          if (openEndWeight > 0.001) {
            float dAng = absTheta - halfArc;
            float tipCurve = pow(max(0.0001, 1.0 - r), 1.4) * step(r, 1.0) * 14.0;
            float tipArcPx = dAng * r * radiusPx - tipCurve * 0.35;
            float tipRadPx = (r - 1.0) * radiusPx;

            float radSpanMask = smoothstep(0.74, 0.97, r) * (1.0 - smoothstep(0.998, 1.022, r));
            float cuspEdge = exp(-lens_sq(tipArcPx / 1.45)) * radSpanMask;
            float cuspEdgeCool = exp(-lens_sq((tipArcPx - 2.0) / 2.8)) * radSpanMask * 0.22;
            float cuspEdgeWarm = exp(-lens_sq((tipArcPx + 2.0) / 2.8)) * radSpanMask * 0.22;

            float cs = clamp(radiusPx * 0.036, 6.0, 10.5);
            float cx = tipArcPx / cs;
            float cy = tipRadPx / cs;
            float cuspCore = exp(-(cx * cx * 2.2 + cy * cy * 7.5));
            float cuspWingTan = exp(-abs(cy) * 5.8) * exp(-abs(cx) * 0.85);
            float cuspWingDiag = exp(-abs(cy - cx * 0.55) * 6.5) * exp(-abs(cx) * 1.45) * 0.35
                               + exp(-abs(cy + cx * 0.55) * 6.5) * exp(-abs(cx) * 1.45) * 0.35;

            float cuspInt = (0.56 + 0.20 * fx) * openEndWeight * activeMask;
            vec3 cuspCol = lensSoft * cuspEdge * 0.42 + prismCool * cuspEdgeCool + prismWarm * cuspEdgeWarm
                         + lensPearl * (cuspCore * 0.85 + cuspWingTan * 0.58)
                         + mix(prismCool, prismWarm, 0.5) * cuspWingDiag * 0.72;
            col += cuspCol * cuspInt;
            alphaOut += (cuspEdge * 0.42 + cuspCore * 0.65 + cuspWingTan * 0.45) * cuspInt;
          }

          // Independent short optical focus pulse (~0.40s)
          if (sinceOpen >= 0.0 && sinceOpen < 0.42) {
            float ignT = clamp(sinceOpen / 0.40, 0.0, 1.0);
            float ignEnv = sin(ignT * PI) * (1.0 - smoothstep(0.84, 1.0, ignT));
            float focusR = mix(0.64, 1.01, 1.0 - lens_sq(1.0 - ignT));
            float dCool = (r - focusR) * radiusPx - 2.4;
            float dWarm = (r - focusR) * radiusPx + 2.4;
            float fCool = exp(-lens_sq(dCool / 3.0)) * 0.36;
            float fWarm = exp(-lens_sq(dWarm / 3.4)) * 0.34;
            vec3 ignCol = prismCool * fCool + prismWarm * fWarm + lensPearl * exp(-lens_sq((r - focusR) * radiusPx / 1.8)) * 0.32;
            col += ignCol * ignEnv * sectorMask * activeMask;
            alphaOut += (fCool + fWarm) * 0.65 * ignEnv * sectorMask * activeMask;
          }

          // Slow-unfurl angular caustic wake
          if (openingRate > 0.002 && openEndWeight > 0.01) {
            float dAng = absTheta - halfArc;
            float behindAng = max(0.0, halfArc - absTheta);
            float tipArcPx = dAng * r * radiusPx;
            float tipRadPx = (r - 1.0) * radiusPx;

            float sweepLenPx = clamp(radiusPx * 0.13, 18.0, 38.0);
            float sweepTail = smoothstep(-sweepLenPx, 0.0, tipArcPx) * (1.0 - smoothstep(0.0, 3.0, tipArcPx));
            float sweepCore = exp(-lens_sq(tipRadPx / 2.2));
            float sweepCool = exp(-lens_sq((tipRadPx - 3.2) / 3.2));
            float sweepWarm = exp(-lens_sq((tipRadPx + 3.2) / 3.2));
            float cuspGlint = exp(-lens_sq(tipArcPx / 15.0)) * exp(-lens_sq(tipRadPx / 1.4));

            vec3 focusCol = lensPearl * (sweepTail * sweepCore * 0.56 + cuspGlint * 0.78)
                          + prismCool * sweepTail * sweepCool * 0.36
                          + prismWarm * sweepTail * sweepWarm * 0.34;

            float wakeSpanRad = clamp(68.0 / radiusPx, 0.20, 0.52);
            float wakeAng = exp(-behindAng / (wakeSpanRad * 0.45)) * sectorMask;
            float wakeBand = smoothstep(0.72, 0.96, r) * (1.0 - smoothstep(1.0, 1.03, r));

            float ripPhase = behindAng * radiusPx * 0.24 - flowPhase * 4.5 + (1.0 - r) * 18.0;
            float ripCool = pow(max(0.5 + 0.5 * cos(ripPhase), 0.0001), 4.0);
            float ripWarm = pow(max(0.5 + 0.5 * cos(ripPhase + 1.15), 0.0001), 4.0);
            vec3 wakeRipCol = (prismCool * ripCool * 0.28 + prismWarm * ripWarm * 0.26) * wakeAng * wakeBand;

            float crease = exp(-lens_sq(tipArcPx / 4.2)) * smoothstep(0.70, 0.98, r) * (1.0 - smoothstep(1.0, 1.025, r)) * 0.32;

            float wakeStr = openingRate * openEndWeight * activeMask;
            col += (focusCol + wakeRipCol + lensSoft * crease) * wakeStr;
            alphaOut += (sweepTail * sweepCore * 0.55 + (ripCool + ripWarm) * 0.22 * wakeAng * wakeBand + crease * 0.55) * wakeStr;
          }

          // 360-degree full-shield closure optical focus flash
          if (lockFlash > 0.002) {
            float seamAng = abs(PI - absTheta);
            float seamArcPx = seamAng * r * radiusPx;
            float seamRadPx = (r - 1.0) * radiusPx;
            float seamFlare = exp(-lens_sq(seamArcPx / 18.0)) * exp(-lens_sq(seamRadPx / 2.2))
                            + exp(-lens_sq(seamArcPx / 3.5)) * exp(-lens_sq(seamRadPx / 12.0)) * 0.68;
            float echoCool = exp(-lens_sq((seamRadPx - 3.0) / 4.0)) * exp(-seamAng * 1.4) * 0.36;
            float echoWarm = exp(-lens_sq((seamRadPx + 3.0) / 4.0)) * exp(-seamAng * 1.4) * 0.34;
            col += (lensPearl * seamFlare * 0.95 + prismCool * echoCool + prismWarm * echoWarm) * lockFlash;
            alphaOut += (seamFlare * 0.72 + (echoCool + echoWarm) * 0.5) * lockFlash;
          }

          // 3-Tier Optical Lensing Impact Ripples across 4 concurrent slots
          vec3 impAccum = lens_evalHit(u_hit0, theta, r, radiusPx, radPxDist, lensPearl, lensSoft, prismCool, prismWarm)
                        + lens_evalHit(u_hit1, theta, r, radiusPx, radPxDist, lensPearl, lensSoft, prismCool, prismWarm)
                        + lens_evalHit(u_hit2, theta, r, radiusPx, radPxDist, lensPearl, lensSoft, prismCool, prismWarm)
                        + lens_evalHit(u_hit3, theta, r, radiusPx, radPxDist, lensPearl, lensSoft, prismCool, prismWarm);

          vec3 softImp = impAccum / (vec3(1.0) + 0.40 * impAccum);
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
