package cn.kasuminova.astd.renderer.shader.crystal

object CrystalShipShaders {

    // NOTE: GLSL comments must be ASCII only for Starsector OpenGL lexer compatibility.
    const val FRAGMENT_CRYSTAL_VEINS = """
        uniform sampler2D u_texture;
        uniform sampler2D u_auxTex;
        uniform float u_time;
        uniform vec2 u_uvScale;
        uniform vec2 u_hullSize;
        uniform vec4 u_stance;
        uniform vec4 u_energy;

        varying vec2 v_uv;

        float sampleVeinMask(vec2 uv) {
          vec4 s = texture2D(u_texture, clamp(uv, vec2(0.0), u_uvScale));
          return s.a * max(s.r, max(s.g, s.b));
        }

        void main() {
          vec2 hullSize = max(u_hullSize, vec2(16.0));
          float veinMask = sampleVeinMask(v_uv);
          vec2 haloStep = (u_uvScale / hullSize) * 1.8;
          float vHalo = 0.25 * (
            sampleVeinMask(v_uv + vec2(haloStep.x, haloStep.y)) +
            sampleVeinMask(v_uv + vec2(-haloStep.x, haloStep.y)) +
            sampleVeinMask(v_uv + vec2(haloStep.x, -haloStep.y)) +
            sampleVeinMask(v_uv + vec2(-haloStep.x, -haloStep.y))
          );
          if (veinMask < 0.003 && vHalo < 0.003) {
            gl_FragColor = vec4(0.0);
            return;
          }

          vec2 normUv = v_uv / max(u_uvScale, vec2(0.001));
          vec2 aspect = hullSize / max(hullSize.x, hullSize.y);
          float stance = clamp(u_stance.x, 0.0, 1.0);
          float sweepP = clamp(u_stance.y, 0.0, 1.0);
          float sweepDir = u_stance.z;
          float vent = clamp(u_stance.w, 0.0, 1.0);
          float flux = clamp(u_energy.x, 0.0, 1.0);
          float weaponPulse = clamp(u_energy.y, 0.0, 1.5);
          float sysLevel = clamp(u_energy.z, 0.0, 1.0);
          float alphaMult = clamp(u_energy.w, 0.0, 1.5);

          // Core nexus in GL bottom-up UV (upper-center spine where crystal veins branch out)
          vec2 fromCore = (normUv - vec2(0.49, 0.72)) * aspect;
          float radDist = length(fromCore);

          // Ultra-low-frequency smooth mist bend (noise_066/099) + analytic curve, zero grain
          vec2 isoUv = normUv * aspect;
          float silkBend = (texture2D(u_auxTex, isoUv * 1.15).r - 0.5) * 0.085;
          float analyticBend = 0.025 * sin(isoUv.x * 11.0 + (1.0 - isoUv.y) * 7.5)
                             + 0.018 * cos(isoUv.x * 8.0 - (1.0 - isoUv.y) * 12.5);
          float pathCoord = radDist + silkBend + analyticBend;

          float sweepAxis = sweepDir >= 0.0 ? (1.0 - normUv.y) : normUv.y;
          float sweepActive = step(0.001, sweepP) * step(sweepP, 0.999);
          float sweepBand = sweepActive * exp(-pow((sweepAxis - sweepP) / 0.085, 2.0));
          float postSweep = smoothstep(sweepP - 0.06, sweepP + 0.06, sweepAxis);
          float localStance = sweepActive > 0.5
            ? (sweepDir >= 0.0 ? (1.0 - postSweep) : postSweep)
            : stance;

          // Silky dual-harmonic traveling wave: ~3.6s condensed, ~1.8s precipitate, inward when venting
          float rate = mix(0.278, 0.556, localStance) + flux * 0.08 + sysLevel * 0.14;
          rate = mix(rate, 0.278, vent);
          float phaseRaw = fract(u_time * rate);
          float phaseU = mix(phaseRaw, 1.0 - phaseRaw, vent);

          float span = 0.58;
          float d1 = abs(fract((pathCoord / span) - phaseU + 0.5) - 0.5);
          float d2 = abs(fract((pathCoord / span) - (phaseU + 0.5) + 0.5) - 0.5);
          float waveMain = exp(-pow(d1 / 0.145, 2.0));
          float waveSub = exp(-pow(d2 / 0.185, 2.0)) * 0.42;
          float ribbon = clamp(waveMain + waveSub, 0.0, 1.15);

          float driftAng = u_time * 1.7453;
          vec4 softMist = texture2D(u_auxTex, isoUv * 1.05 + vec2(0.10 * cos(driftAng), 0.10 * sin(driftAng)));
          float softShimmer = 0.5 + 0.5 * sin(6.28318 * (softMist.r * 0.65 + softMist.g * 0.35) + driftAng);
          float tFlow = clamp(ribbon * 0.78 + softShimmer * 0.22, 0.0, 1.0);

          // Condensed: deep ocean cobalt -> silky glacial cyan
          // Precipitate: steady rich electric violet network
          // Venting: gentle inward frost-white current
          vec3 colCond = mix(vec3(0.11, 0.40, 0.86), vec3(0.48, 0.90, 1.00), tFlow);
          vec3 colPrec = mix(vec3(0.36, 0.14, 0.78), vec3(0.74, 0.36, 1.00), tFlow);
          vec3 colVent = mix(vec3(0.64, 0.84, 0.96), vec3(0.90, 0.97, 1.00), tFlow);

          vec3 veinCol = mix(colCond, colPrec, localStance);
          veinCol = mix(veinCol, colVent, vent * 0.86);

          vec3 coreCol = mix(vec3(0.92, 0.99, 1.00), vec3(0.92, 0.82, 1.00), localStance);
          coreCol = mix(coreCol, vec3(0.94, 0.99, 1.00), vent);

          float spine = pow(clamp(veinMask, 0.0, 1.0), 1.65);
          float bodyGain = 0.52 + 0.56 * ribbon + 0.12 * softShimmer + 0.24 * weaponPulse + 0.22 * sysLevel;
          float coreGain = 0.12 + 0.42 * waveMain + 0.16 * localStance * ribbon + 0.28 * weaponPulse + 0.24 * sysLevel;
          vec3 sweepCol = vec3(0.76, 0.97, 1.00) * (veinMask * sweepBand * 0.95);

          vec3 finalCol = veinCol * (veinMask * bodyGain)
                        + coreCol * (spine * coreGain)
                        + veinCol * (vHalo * (0.24 + 0.22 * waveMain + 0.15 * sysLevel))
                        + sweepCol;
          gl_FragColor = vec4(finalCol, clamp(alphaMult, 0.0, 1.0));
        }
    """

    // NOTE: GLSL comments must be ASCII only for Starsector OpenGL lexer compatibility.
    const val FRAGMENT_CRYSTAL_TIPS = """
        uniform sampler2D u_texture;
        uniform float u_time;
        uniform vec2 u_uvScale;
        uniform vec2 u_hullSize;
        uniform vec4 u_stance;
        uniform vec4 u_energy;

        varying vec2 v_uv;

        float sampleTipAlpha(vec2 uv) {
          return texture2D(u_texture, clamp(uv, vec2(0.0), u_uvScale)).a;
        }

        void main() {
          vec4 baseSample = texture2D(u_texture, v_uv);
          float tipMask = baseSample.a;
          float lum = max(baseSample.r, max(baseSample.g, baseSample.b));

          vec2 normUv = v_uv / max(u_uvScale, vec2(0.001));
          float stance = clamp(u_stance.x, 0.0, 1.0);
          float sweepP = clamp(u_stance.y, 0.0, 1.0);
          float sweepDir = u_stance.z;
          float vent = clamp(u_stance.w, 0.0, 1.0);
          float passMode = u_energy.y;
          float sysLevel = clamp(u_energy.z, 0.0, 1.0);
          float alphaMult = clamp(u_energy.w, 0.0, 1.5);

          float sweepAxis = sweepDir >= 0.0 ? (1.0 - normUv.y) : normUv.y;
          float sweepActive = step(0.001, sweepP) * step(sweepP, 0.999);
          float sweepBand = sweepActive * exp(-pow((sweepAxis - sweepP) / 0.09, 2.0));
          float postSweep = smoothstep(sweepP - 0.06, sweepP + 0.06, sweepAxis);
          float localStance = sweepActive > 0.5
            ? (sweepDir >= 0.0 ? (1.0 - postSweep) : postSweep)
            : stance;

          // Pass 0 (Alpha): translucent crystal body tint, lighter in precipitate so core stays incandescent
          if (passMode < 0.5) {
            if (tipMask < 0.004) {
              gl_FragColor = vec4(0.0);
              return;
            }
            vec3 matCond = vec3(0.30, 0.78, 0.96);
            vec3 matPrec = vec3(0.62, 0.44, 0.98);
            vec3 matVent = vec3(0.76, 0.92, 0.98);
            vec3 matCol = mix(matCond, matPrec, localStance);
            matCol = mix(matCol, matVent, vent * 0.78);
            float shade = 0.45 + 0.65 * lum;
            float alpha = clamp(tipMask * mix(0.82, 0.68, localStance) * alphaMult, 0.0, 0.92);
            gl_FragColor = vec4(matCol * shade, alpha);
            return;
          }

          // Pass 1 (Additive): three-channel directional prism dispersion + soft multi-tap bloom
          vec2 px = u_uvScale / max(u_hullSize, vec2(16.0));
          float dispScale = mix(0.35, 1.0, localStance) + sysLevel * 0.18;
          float cR1 = sampleTipAlpha(v_uv + vec2(2.4, -0.4) * px * dispScale);
          float cR2 = sampleTipAlpha(v_uv + vec2(4.5, -0.9) * px * dispScale);
          float cB1 = sampleTipAlpha(v_uv + vec2(-2.4, 0.4) * px * dispScale);
          float cB2 = sampleTipAlpha(v_uv + vec2(-4.5, 0.9) * px * dispScale);
          float cHalo = 0.25 * (
            sampleTipAlpha(v_uv + vec2(2.2, 2.2) * px) +
            sampleTipAlpha(v_uv + vec2(-2.2, 2.2) * px) +
            sampleTipAlpha(v_uv + vec2(2.2, -2.2) * px) +
            sampleTipAlpha(v_uv + vec2(-2.2, -2.2) * px)
          );
          float cHaloR = 0.5 * (
            sampleTipAlpha(v_uv + vec2(3.6, -1.8) * px * dispScale) +
            sampleTipAlpha(v_uv + vec2(3.6, 1.2) * px * dispScale)
          );
          float cHaloB = 0.5 * (
            sampleTipAlpha(v_uv + vec2(-3.6, -1.2) * px * dispScale) +
            sampleTipAlpha(v_uv + vec2(-3.6, 1.8) * px * dispScale)
          );

          float combinedMask = max(max(tipMask, cHalo), max(max(cR1, cR2), max(cB1, cB2)));
          if (combinedMask < 0.004) {
            gl_FragColor = vec4(0.0);
            return;
          }

          // Sync terminal resonance pulse gently with vein wave arriving at crystal tips
          float rate = mix(0.278, 0.556, localStance) + sysLevel * 0.14;
          rate = mix(rate, 0.278, vent);
          float phaseU = mix(fract(u_time * rate), 1.0 - fract(u_time * rate), vent);
          float dTip = abs(fract((0.40 / 0.58) - phaseU + 0.5) - 0.5);
          float tipPulse = exp(-pow(dTip / 0.18, 2.0));
          float tipBreath = 0.5 + 0.5 * sin(6.28318 * u_time * rate - 1.0);

          vec3 colWhite = vec3(0.92, 0.99, 1.00);
          vec3 glowCond = vec3(0.45, 0.90, 1.00) * (tipMask * (0.55 + 0.25 * tipBreath + 0.30 * tipPulse) + cHalo * 0.34)
                        + colWhite * (tipMask * lum * (0.34 + 0.28 * tipPulse));

          float dispR = clamp(cR1 * 0.95 + cR2 * 0.48 + cHaloR * 0.55, 0.0, 1.35);
          float dispG = clamp(tipMask * 0.85 + cHalo * 0.32, 0.0, 1.20);
          float dispB = clamp(cB1 * 1.05 + cB2 * 0.52 + cHaloB * 0.60, 0.0, 1.40);
          float rFringe = clamp(dispR - tipMask * 0.85, 0.0, 1.0);
          float bFringe = clamp(dispB - tipMask * 0.85, 0.0, 1.0);
          vec3 prismRgb = vec3(
            dispR + rFringe * 0.45 + bFringe * 0.18,
            dispG + rFringe * 0.05 + bFringe * 0.12,
            dispB + bFringe * 0.48 + rFringe * 0.12
          );
          float coreHot = tipMask * (0.55 + 0.45 * lum) * (0.76 + 0.22 * tipBreath + 0.24 * tipPulse + 0.25 * sysLevel);
          vec3 glowPrec = prismRgb * ((0.52 + 0.48 * lum) * (0.72 + 0.20 * tipBreath + 0.24 * tipPulse + 0.22 * sysLevel))
                        + colWhite * (coreHot * 0.50);

          vec3 glowVent = vec3(0.80, 0.95, 1.00) * (tipMask * (0.48 + 0.18 * tipBreath) + cHalo * 0.26);

          vec3 finalGlow = mix(glowCond, glowPrec, localStance);
          finalGlow = mix(finalGlow, glowVent, vent * 0.80);
          finalGlow += colWhite * (tipMask * sweepBand * 0.65);

          gl_FragColor = vec4(finalGlow, clamp(alphaMult, 0.0, 1.0));
        }
    """

    // NOTE: GLSL comments must be ASCII only for Starsector OpenGL lexer compatibility.
    const val FRAGMENT_CRYSTAL_HEX_PLATING = """
        uniform sampler2D u_texture;
        uniform sampler2D u_auxTex;
        uniform vec2 u_uvScale;
        uniform vec2 u_hullSize;
        uniform vec4 u_stance;
        uniform vec4 u_plating;
        uniform vec4 u_hit0;
        uniform vec4 u_hit1;
        uniform vec4 u_hit2;
        uniform vec4 u_hit3;
        uniform vec4 u_hit4;
        uniform vec4 u_hit5;

        varying vec2 v_uv;

        vec2 hitRippleSample(vec2 normUv, vec4 hit, vec2 aspect) {
          float strength = hit.w;
          if (strength <= 0.01) return vec2(0.0);
          float prog = clamp(hit.z, 0.0, 1.0);
          float dist = length((normUv - hit.xy) * aspect);
          float easeOut = 1.0 - pow(max(1.0 - prog, 0.0001), 2.4);
          float waveR = 0.015 + 0.24 * easeOut;
          float ring = exp(-pow((dist - waveR) / 0.038, 2.0));
          float inner = (1.0 - smoothstep(waveR - 0.04, waveR + 0.015, dist))
                      * exp(-dist / 0.14) * (1.0 - prog);
          float env = smoothstep(0.0, 0.08, prog) * (1.0 - smoothstep(0.32, 1.0, prog)) * strength;
          return vec2(ring * env, inner * env);
        }

        vec2 hexGridMetric(vec2 p) {
          vec2 r = vec2(1.0, 1.7320508);
          vec2 h = r * 0.5;
          vec2 a = mod(p, r) - h;
          vec2 b = mod(p - h, r) - h;
          vec2 g = dot(a, a) < dot(b, b) ? a : b;
          vec2 cellCenter = p - g;
          float cellHash = fract(sin(dot(cellCenter, vec2(127.1, 311.7))) * 43758.5453);
          vec2 ap = abs(g);
          float hexD = max(ap.x, ap.x * 0.5 + ap.y * 0.8660254);
          float edgeDist = max(0.5 - hexD, 0.0);
          return vec2(edgeDist, cellHash);
        }

        void main() {
          vec4 sdfSample = texture2D(u_texture, v_uv);
          float maxDistPx = max(u_plating.y, 4.0);
          float dPx = (sdfSample.r - 0.5) * 2.0 * maxDistPx;
          // Strictly clip inside hull surface; no outer outline stroke
          if (dPx > 0.8) {
            gl_FragColor = vec4(0.0);
            return;
          }

          float ratio = clamp(u_stance.y, 0.0, 1.0);
          if (ratio <= 0.002) {
            gl_FragColor = vec4(0.0);
            return;
          }

          vec2 normUv = v_uv / max(u_uvScale, vec2(0.001));
          vec2 hullSize = max(u_hullSize, vec2(16.0));
          vec2 aspect = hullSize / max(hullSize.x, hullSize.y);
          float reforge = clamp(u_plating.x, 0.0, 1.0);

          vec2 h0 = hitRippleSample(normUv, u_hit0, aspect);
          vec2 h1 = hitRippleSample(normUv, u_hit1, aspect);
          vec2 h2 = hitRippleSample(normUv, u_hit2, aspect);
          vec2 h3 = hitRippleSample(normUv, u_hit3, aspect);
          vec2 h4 = hitRippleSample(normUv, u_hit4, aspect);
          vec2 h5 = hitRippleSample(normUv, u_hit5, aspect);
          vec2 hitSum = h0 + h1 + h2 + h3 + h4 + h5;

          // Soft saturation prevents blowout/strobing under high-RPM or beam hits
          float ringSat = 1.0 - exp(-hitSum.x * 1.10);
          float fillSat = 1.0 - exp(-hitSum.y * 0.85);

          vec4 staticPack = texture2D(u_auxTex, normUv * aspect * 2.4);
          float iceCrack = pow(clamp((staticPack.b - 0.24) / 0.76, 0.0, 1.0), 1.40);
          float facetMask = staticPack.a;

          // Reforge expansion wave radiating from core nexus across hull facets
          float reforgeRing = 0.0;
          float reforgeFill = 0.0;
          if (reforge > 0.001 && reforge < 0.999) {
            float rfEase = 1.0 - pow(max(1.0 - reforge, 0.0001), 1.8);
            float rfR = -0.02 + 0.56 * rfEase;
            float rfDist = length((normUv - vec2(0.49, 0.70)) * aspect);
            float rfField = rfDist + (facetMask - 0.5) * 0.065;
            float rfEnv = smoothstep(0.0, 0.10, reforge) * (1.0 - smoothstep(0.68, 1.0, reforge));
            reforgeRing = exp(-pow((rfField - rfR) / 0.045, 2.0)) * rfEnv;
            reforgeFill = (1.0 - smoothstep(rfR - 0.06, rfR + 0.01, rfField))
                        * exp(-max(rfR - rfField, 0.0) / 0.16) * rfEnv * 0.65;
          }

          if (ringSat < 0.002 && fillSat < 0.002 && reforgeRing < 0.002 && reforgeFill < 0.002) {
            gl_FragColor = vec4(0.0);
            return;
          }

          float hullClip = 1.0 - smoothstep(-1.8, 0.4, dPx);
          float stance = clamp(u_stance.x, 0.0, 1.0);
          float alphaMult = clamp(u_plating.w, 0.0, 1.5);

          // Uniform physical hex cell pitch (~13.8px) across arbitrary hull aspect ratios and sizes
          vec2 hexData = hexGridMetric((normUv - vec2(0.5)) * (hullSize / 13.8));
          float hexWire = 1.0 - smoothstep(0.025, 0.082, hexData.x);
          float cellHash = hexData.y;

          float wear = 1.0 - smoothstep(0.15, 0.55, ratio);
          float critical = pow(clamp(1.0 - smoothstep(0.0, 0.17, ratio), 0.0, 1.0), 0.70);

          vec3 colIce = vec3(0.40, 0.88, 1.00);
          vec3 colPrec = vec3(0.74, 0.38, 1.00);
          vec3 colCrit = vec3(0.90, 0.34, 1.00);
          vec3 colCore = vec3(0.92, 0.99, 1.00);

          vec3 baseCol = mix(colIce, colPrec, stance * 0.65);
          baseCol = mix(baseCol, colCrit, critical * 0.82);

          float combRing = clamp(ringSat + reforgeRing * 0.90, 0.0, 1.15);
          float combFill = clamp(fillSat + reforgeFill * 0.80, 0.0, 1.0);

          float cellLit = (combRing * (0.14 + 0.22 * cellHash) + combFill * (0.10 + 0.14 * cellHash)) * hullClip;
          float wireLit = (combRing * 0.50 + combFill * 0.22) * hexWire * hullClip;
          float localCrack = (ringSat + fillSat) * iceCrack * hullClip * (wear * 0.42 + critical * 0.62);

          // Premultiplied alpha (GL_ONE, GL_ONE_MINUS_SRC_ALPHA), restrained half opacity
          vec3 emitRgb = baseCol * (cellLit * 0.44 + wireLit * 0.60)
                       + colCore * (wireLit * 0.40 + reforgeRing * hexWire * hullClip * 0.36 + localCrack * 0.26)
                       + colCrit * (localCrack * critical * 0.62);
          float outAlpha = clamp(cellLit * 0.26 + wireLit * 0.36 + localCrack * 0.30, 0.0, 0.46);
          gl_FragColor = vec4(emitRgb * alphaMult, outAlpha * alphaMult);
        }
    """

    // NOTE: GLSL comments must be ASCII only for Starsector OpenGL lexer compatibility.
    const val FRAGMENT_CRYSTAL_PLATING_BAR = """
        uniform float u_time;
        uniform vec2 u_resolution;
        uniform vec4 u_barState;
        uniform vec4 u_barFx;

        varying vec2 v_uv;

        float chamferBox(vec2 p, vec2 halfSize, float bevel) {
          vec2 q = abs(p) - halfSize;
          float boxD = max(q.x, q.y);
          float diagD = (q.x + q.y + bevel) * 0.70710678;
          return max(boxD, diagD);
        }

        void main() {
          vec2 size = max(u_resolution, vec2(12.0, 6.0));
          vec2 px = (v_uv - vec2(0.5)) * size;
          vec2 halfSize = size * 0.5 - vec2(1.0);
          float bevel = min(halfSize.y * 0.85, 5.0);

          float dOuter = chamferBox(px, halfSize, bevel);
          if (dOuter > 1.1) {
            gl_FragColor = vec4(0.0);
            return;
          }

          float ratio = clamp(u_barState.x, 0.0, 1.0);
          float trail = max(ratio, clamp(u_barState.y, 0.0, 1.0));
          float stance = clamp(u_barState.z, 0.0, 1.0);
          float vent = clamp(u_barState.w, 0.0, 1.0);

          float regen = clamp(u_barFx.x, 0.0, 1.0);
          float reforgeFlash = clamp(u_barFx.y, 0.0, 1.0);
          float breakFlash = clamp(u_barFx.z, 0.0, 1.0);
          float alphaMult = clamp(u_barFx.w, 0.0, 1.2);

          float outerMask = 1.0 - smoothstep(-0.6, 0.75, dOuter);
          float innerMask = 1.0 - smoothstep(-1.65, -0.75, dOuter);
          float borderMask = clamp(outerMask - innerMask, 0.0, 1.0);

          float u = clamp((v_uv.x - 0.03) / 0.94, 0.0, 1.0);
          float fillMask = innerMask * (1.0 - smoothstep(ratio - 0.008, ratio + 0.008, u)) * step(0.002, ratio);
          float trailMask = innerMask * smoothstep(ratio - 0.006, ratio + 0.006, u)
                          * (1.0 - smoothstep(trail - 0.008, trail + 0.008, u))
                          * step(0.004, trail - ratio);

          float critical = 1.0 - smoothstep(0.0, 0.16, ratio);
          float critFlicker = 0.65 + 0.35 * sin(u_time * 24.0 + u * 18.0);

          // Diagonal crystalline facets inside thickened bar
          float diagA = 0.5 + 0.5 * sin(px.x * 0.38 + px.y * 0.68 - u_time * mix(2.0, 4.4, stance) * (1.0 - 0.85 * vent));
          float diagB = 0.5 + 0.5 * sin(px.x * 0.38 - px.y * 0.68 - u_time * 1.2 * (1.0 - 0.85 * vent));
          float lattice = smoothstep(0.45, 0.92, diagA * diagB);
          float topGloss = smoothstep(0.45, 0.85, v_uv.y) * 0.22;

          // Venting frost-lock diagonal hatch
          float lockHatch = vent * smoothstep(0.52, 0.88, 0.5 + 0.5 * sin((px.x - px.y) * 1.05));

          vec3 bgCol = vec3(0.03, 0.08, 0.15);
          vec3 colCond = mix(vec3(0.22, 0.72, 0.98), vec3(0.66, 0.95, 1.00), 0.35 + 0.65 * lattice);
          vec3 colPrec = mix(vec3(0.46, 0.78, 1.00), vec3(0.76, 0.40, 1.00), 0.42 + 0.58 * lattice);
          vec3 fillCol = mix(colCond, colPrec, stance * 0.75);
          fillCol = mix(fillCol, vec3(0.86, 0.38, 1.00) * critFlicker, critical * 0.82);
          fillCol = mix(fillCol, vec3(0.86, 0.96, 1.00), lockHatch * 0.55);
          fillCol += vec3(0.85, 0.97, 1.00) * topGloss;

          // Bright crystalline growth tip while regenerating
          float growthTip = regen * innerMask * exp(-pow((u - ratio) / 0.045, 2.0)) * step(0.01, ratio);
          fillCol += vec3(0.92, 0.99, 1.00) * (growthTip * 0.80);

          // 15% bleed-through threshold tick mark
          float tickX = abs(u - 0.15);
          float tickMark = innerMask * (1.0 - smoothstep(0.005, 0.016, tickX));

          // Reforge sweep flash across entire bar when plating resumes from 0
          float sweepPos = 1.0 - reforgeFlash;
          float reforgeWave = reforgeFlash * innerMask * exp(-pow((u - sweepPos) / 0.12, 2.0));

          // Trailing damage shatter band
          vec3 trailCol = mix(vec3(0.94, 0.98, 1.00), vec3(0.88, 0.44, 1.00), 0.45 + 0.35 * sin(u_time * 28.0 + u * 22.0));

          // Frame border color responds to stance, vent lock, and break flash
          vec3 borderCol = mix(vec3(0.46, 0.88, 1.00), vec3(0.74, 0.44, 1.00), stance * 0.75);
          borderCol = mix(borderCol, vec3(0.90, 0.97, 1.00), max(vent * 0.65, breakFlash));

          vec3 innerCol = bgCol;
          innerCol = mix(innerCol, trailCol, trailMask);
          innerCol = mix(innerCol, fillCol, fillMask);
          innerCol = mix(innerCol, vec3(0.96, 0.99, 1.00), tickMark * 0.85);
          innerCol += vec3(0.80, 0.97, 1.00) * (reforgeWave * 0.95 + breakFlash * innerMask * 0.55);

          vec3 finalCol = mix(innerCol, borderCol, borderMask);
          float emptyBgAlpha = mix(0.66, 0.38, step(ratio, 0.002) * step(trail, 0.002));
          float fillAlpha = max(emptyBgAlpha, max(fillMask * 0.96, max(trailMask * 0.92, borderMask * 0.95)));
          float outAlpha = clamp(outerMask * fillAlpha * alphaMult, 0.0, 0.98);
          gl_FragColor = vec4(finalCol, outAlpha);
        }
    """
}
