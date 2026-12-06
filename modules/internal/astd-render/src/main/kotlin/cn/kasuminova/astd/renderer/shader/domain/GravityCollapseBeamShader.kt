package cn.kasuminova.astd.renderer.shader.domain

import cn.kasuminova.astd.impl.render.ShaderCompatibility
import cn.kasuminova.astd.renderer.shader.base.ShaderBlendMode
import cn.kasuminova.astd.renderer.shader.base.ShaderEffectKey
import cn.kasuminova.astd.renderer.shader.base.ShaderEffectLayer
import cn.kasuminova.astd.renderer.shader.base.ShaderEffectSpec
import cn.kasuminova.astd.renderer.shader.base.ShaderGeometrySpec
import cn.kasuminova.astd.renderer.shader.base.ShaderHandle
import cn.kasuminova.astd.renderer.shader.base.ShaderMaterialSpec
import cn.kasuminova.astd.renderer.shader.base.ShaderProgramSpec
import cn.kasuminova.astd.renderer.shader.base.ShaderUniformDefinition
import cn.kasuminova.astd.renderer.shader.base.ShaderUniformSchema
import cn.kasuminova.astd.renderer.shader.base.ShaderUniformSet
import cn.kasuminova.astd.renderer.shader.base.ShaderUniformType
import cn.kasuminova.astd.renderer.shader.base.ShaderUniformValue
import cn.kasuminova.astd.renderer.shader.runtime.CombatShaderRuntime
import com.fs.starfarer.api.combat.CombatEngineAPI
import org.lwjgl.util.vector.Vector2f
import kotlin.math.hypot

object GravityCollapseBeamShader {

    const val DEFAULT_SPEED = 1.35f
    const val DEFAULT_INTENSITY = 0.95f
    const val DEFAULT_RENDER_ORDER = 110

    val DEFAULT_CORE_COLOR = ShaderUniformValue.Vec3(1.0f, 0.97f, 0.96f)
    val DEFAULT_MID_COLOR = ShaderUniformValue.Vec3(1.0f, 0.26f, 0.24f)
    val DEFAULT_DEEP_COLOR = ShaderUniformValue.Vec3(0.82f, 0.11f, 0.13f)

    private const val EFFECT_ID = "astd_gravity_collapse_beam"
    private const val PROGRAM_ID = "astd_gravity_collapse_beam_program"
    private const val STALE_AFTER_SECONDS = 0.18f

    private val UNIFORMS = ShaderUniformSchema(
        listOf(
            ShaderUniformDefinition("aspect", ShaderUniformType.Float),
            ShaderUniformDefinition("beamWidth", ShaderUniformType.Float),
            ShaderUniformDefinition("speed", ShaderUniformType.Float),
            ShaderUniformDefinition("intensity", ShaderUniformType.Float),
            ShaderUniformDefinition("coreColor", ShaderUniformType.Vec3),
            ShaderUniformDefinition("midColor", ShaderUniformType.Vec3),
            ShaderUniformDefinition("deepColor", ShaderUniformType.Vec3),
        ),
    )

    private val BASE_SPEC = ShaderEffectSpec(
        id = ShaderEffectKey(EFFECT_ID),
        program = ShaderProgramSpec(
            id = PROGRAM_ID,
            vertexSource = ShaderCompatibility.VERTEX_SHADER_SOURCE,
            fragmentSource = FRAGMENT_SHADER_SOURCE,
        ),
        geometry = ShaderGeometrySpec.OrientedQuad(halfWidthWorld = 256f, halfHeightWorld = 64f),
        material = ShaderMaterialSpec(ShaderBlendMode.Additive),
        uniformSchema = UNIFORMS,
        layer = ShaderEffectLayer.ScreenSpace,
        lifetimeSeconds = 1f,
        staleAfterSeconds = STALE_AFTER_SECONDS,
        renderRadius = 264f,
    )

    fun upsert(
        engine: CombatEngineAPI,
        instanceId: String,
        center: Vector2f,
        facing: Float,
        halfWidthWorld: Float,
        halfHeightWorld: Float,
        aspect: Float,
        beamWidth: Float = 1.0f,
        intensity: Float = DEFAULT_INTENSITY,
        speed: Float = DEFAULT_SPEED,
        coreColor: ShaderUniformValue.Vec3 = DEFAULT_CORE_COLOR,
        midColor: ShaderUniformValue.Vec3 = DEFAULT_MID_COLOR,
        deepColor: ShaderUniformValue.Vec3 = DEFAULT_DEEP_COLOR,
        renderOrder: Int = DEFAULT_RENDER_ORDER,
    ): ShaderHandle {
        require(aspect.isFinite()) { "Gravity collapse beam aspect must be finite: $aspect" }
        require(beamWidth.isFinite()) { "Gravity collapse beam beamWidth must be finite: $beamWidth" }
        require(speed.isFinite()) { "Gravity collapse beam speed must be finite: $speed" }
        require(intensity.isFinite()) { "Gravity collapse beam intensity must be finite: $intensity" }

        val safeHalfWidth = halfWidthWorld.coerceAtLeast(1f)
        val safeHalfHeight = halfHeightWorld.coerceAtLeast(1f)
        val safeAspect = aspect.coerceAtLeast(1f)
        val safeBeamWidth = beamWidth.coerceIn(0.08f, 2.5f)
        val safeIntensity = intensity.coerceAtLeast(0f)
        val radius = hypot(safeHalfWidth, safeHalfHeight).coerceAtLeast(1f)

        val runtime = CombatShaderRuntime.ensure(engine)
        return runtime.sink.upsert(
            spec = BASE_SPEC.copy(
                geometry = ShaderGeometrySpec.OrientedQuad(safeHalfWidth, safeHalfHeight),
                renderRadius = radius,
            ),
            instanceId = instanceId,
            center = Vector2f(center),
            facing = facing,
            uniforms = ShaderUniformSet(
                UNIFORMS,
                mapOf(
                    "aspect" to ShaderUniformValue.FloatValue(safeAspect),
                    "beamWidth" to ShaderUniformValue.FloatValue(safeBeamWidth),
                    "speed" to ShaderUniformValue.FloatValue(speed),
                    "intensity" to ShaderUniformValue.FloatValue(safeIntensity),
                    "coreColor" to coreColor,
                    "midColor" to midColor,
                    "deepColor" to deepColor,
                ),
            ),
            renderOrder = renderOrder,
        )
    }

    fun remove(engine: CombatEngineAPI, handle: ShaderHandle) {
        val runtime = engine.customData[CombatShaderRuntime.ENGINE_KEY] as? CombatShaderRuntime
        if (runtime != null && !runtime.isExpired) {
            runtime.sink.remove(handle)
        }
    }

    // NOTE: GLSL comments must be ASCII only for Starsector OpenGL lexer compatibility.
    private const val FRAGMENT_SHADER_SOURCE = """
        uniform float u_time;
        uniform float u_aspect;
        uniform float u_beamWidth;
        uniform float u_speed;
        uniform float u_intensity;
        uniform vec3 u_coreColor;
        uniform vec3 u_midColor;
        uniform vec3 u_deepColor;

        varying vec2 v_uv;

        float gcp_sq(float v) {
          return v * v;
        }

        float gcpr_hash(float n) {
          return fract(sin(n * 127.1 + 311.7) * 43758.5453);
        }

        float gcpt_hash(vec2 p) {
          p = fract(p * vec2(123.34, 456.21));
          p += dot(p, p + 45.32);
          return fract(p.x * p.y);
        }

        vec3 gcpr_evalRing(
          float wx,
          float y,
          float cx,
          float rx,
          float ry,
          float lineWidth,
          float bright,
          float seed,
          vec3 coreColor,
          vec3 midColor,
          vec3 deepColor
        ) {
          float dx = wx - cx;
          if (abs(dx) > rx * 2.8) return vec3(0.0);
          float srx = max(rx, 0.02);
          float sry = max(ry, 0.04);
          vec2 ep = vec2(dx / srx, y / sry);
          float er = length(ep);

          float gradLen = length(vec2(ep.x / srx, ep.y / sry)) / max(er, 0.0001);
          float safeGradLen = max(gradLen, 0.5);
          float trueDist = abs(er - 1.0) / safeGradLen;

          float frontMask = smoothstep(-0.22, 0.22, ep.x);
          float depthMul = mix(0.56, 1.15, frontMask);

          float sharpLine = exp(-gcp_sq(trueDist / max(lineWidth, 0.004)));
          float innerRim = exp(-gcp_sq((er - 0.97) / (max(lineWidth, 0.004) * safeGradLen * 0.52))) * frontMask;
          float outerHalo = exp(-pow(max(trueDist / max(lineWidth * 3.4, 0.015), 0.0001), 1.65)) * 0.40;

          float ang = (er > 0.0001) ? atan(ep.y, ep.x) : 0.0;
          float glint = 0.78 + 0.30 * pow(max(0.5 + 0.5 * cos(ang * 2.0 + seed * 6.28318), 0.0001), 3.0);
          float microNode = 0.88 + 0.20 * sin(ang * 6.0 - seed * 12.0);

          vec3 col = deepColor * (outerHalo * 0.90)
                   + midColor * (sharpLine * 0.96 * glint * microNode + outerHalo * 0.52)
                   + coreColor * (innerRim * 0.72 * glint + sharpLine * 0.30 * frontMask);
          return col * depthMul * bright;
        }

        vec3 evalCoreSpindle(vec2 uv, float time, float asp, float bw, float speed, vec3 coreColor, vec3 midColor, vec3 deepColor) {
          float x = uv.x;
          float y = (uv.y - 0.5) * 2.0;

          float muzzleIn = smoothstep(0.014, 0.052, x);
          float endOut = 1.0 - smoothstep(0.952, 0.994, x);
          float axialEnv = muzzleIn * endOut;
          float edgeY = 1.0 - smoothstep(0.76, 0.98, abs(y));

          float wx = (x - 0.035) * asp;
          float flow = wx * 3.1 - time * speed * 9.0;

          float jitter = (sin(wx * 5.2 - time * speed * 11.4) * 0.60
                        + sin(wx * 12.1 - time * speed * 18.2 + 1.4) * 0.40)
                        * 0.008 * bw * smoothstep(0.03, 0.12, x) * (1.0 - 0.35 * smoothstep(0.84, 0.97, x));
          float dy = y - jitter;
          float ay = abs(dy);

          float taper = mix(1.14, 0.88, smoothstep(0.04, 0.94, x));

          float pulsePhase = fract(time * 2.0);
          float pulsePos = mix(0.04, 0.96, pow(max(pulsePhase, 0.0001), 0.85));
          float pulseDist = x - pulsePos;
          float pulseFront = exp(-gcp_sq(pulseDist / ((pulseDist < 0.0) ? 0.095 : 0.038))) * (1.0 - 0.20 * pulsePhase);

          float coreW = (0.040 + 0.016 * pulseFront) * bw * taper;
          float coreLine = exp(-gcp_sq(ay / max(coreW, 0.0028)));
          float coreHot = exp(-gcp_sq(ay / max(coreW * 0.54, 0.0018)));

          float mach = max(0.5 + 0.5 * cos(wx * 5.6 - time * speed * 12.5), 0.0001);
          float machNode = pow(mach, 2.8) * exp(-gcp_sq(ay / max(0.074 * bw * taper, 0.0045)));

          float innerPlasma = exp(-pow(max(ay / max((0.108 + 0.028 * pulseFront) * bw * taper, 0.0065), 0.0001), 1.90));
          float streak1 = 0.5 + 0.5 * sin(flow + dy * 18.0 + sin(wx * 1.9 - time * speed * 3.1) * 1.3);
          float streak2 = 0.5 + 0.5 * sin(wx * 5.3 - time * speed * 15.0 - dy * 24.0 + 1.9);
          float plasmaTex = 0.62 + 0.38 * (streak1 * 0.55 + streak2 * 0.45);

          float vein = exp(-gcp_sq((ay - 0.062 * bw * taper) / max(0.020 * bw, 0.0024)))
                     * pow(max(0.5 + 0.5 * sin(wx * 3.8 - time * speed * 11.2 + sign(dy) * 1.5), 0.0001), 2.4);

          float mistSpan = mix(0.45, 1.0, clamp(bw, 0.0, 1.0)) * max(bw, 1.0);
          float sheathW = (0.25 + 0.05 * pulseFront) * bw * mix(1.06, 0.92, x);
          float sheath = exp(-pow(max(ay / max(sheathW, 0.015), 0.0001), 1.70));
          float sheathWave = 0.72 + 0.28 * sin(wx * 2.1 - time * speed * 5.8 + ay * 6.0);
          float outerMist = exp(-pow(max(ay / max(0.46 * mistSpan, 0.04), 0.0001), 1.60)) * 0.16 * (0.78 + 0.22 * streak1);

          vec3 col = deepColor * (outerMist + sheath * sheathWave * 0.36)
                   + midColor * (innerPlasma * plasmaTex * (0.68 + 0.36 * pulseFront) + machNode * 0.44 + vein * 0.45 + coreLine * 0.48)
                   + coreColor * (coreHot * (1.75 + 0.65 * pulseFront) + coreLine * 0.72 + machNode * 0.34 + vein * 0.24);
          return col * axialEnv * edgeY;
        }

        vec3 evalGravityRings(vec2 uv, float time, float asp, float bw, float speed, vec3 coreColor, vec3 midColor, vec3 deepColor) {
          float x = uv.x;
          float y = (uv.y - 0.5) * 2.0;

          float wx = (x - 0.035) * asp;
          float maxWx = asp * 0.935;
          float edgeY = 1.0 - smoothstep(0.80, 0.99, abs(y));

          float spacing = 1.015;
          float travel = time * speed * 1.18;
          float u = wx - travel;
          float baseCell = floor(u / spacing);
          float ringScale = mix(0.35, 1.0, clamp(bw, 0.0, 1.0)) * max(bw, 1.0);

          vec3 acc = vec3(0.0);

          for (int k = -1; k <= 1; k++) {
            float cid = baseCell + float(k);
            float h1 = gcpr_hash(cid);
            float h2 = gcpr_hash(cid + 53.7);

            float cx = (cid + 0.5 + (h1 - 0.5) * 0.22) * spacing + travel;
            if (cx < -0.15 || cx > maxWx + 0.15) continue;

            float prog = clamp(cx / max(maxWx, 0.5), 0.0, 1.0);
            float spawnFade = smoothstep(0.0, 0.075, prog);
            float endFade = 1.0 - smoothstep(0.85, 0.99, prog);
            float lifeEnv = spawnFade * endFade;
            if (lifeEnv <= 0.001) continue;

            float growScale = mix(0.58, 1.0, smoothstep(0.0, 0.10, prog));
            float shrinkScale = mix(1.0, 0.80, smoothstep(0.65, 1.0, prog));
            float randScale = mix(0.86, 1.14, h2);
            float sc = growScale * shrinkScale * randScale * ringScale;

            float ry = 0.31 * sc;
            float rx = 0.102 * sc * mix(0.92, 1.10, h1);
            float bright = lifeEnv * mix(0.66, 0.96, h1);

            acc += gcpr_evalRing(wx, y, cx, rx, ry, 0.0155, bright, h2, coreColor, midColor, deepColor);

            float subCx = cx - 0.11 * sc;
            acc += gcpr_evalRing(wx, y, subCx, rx * 0.68, ry * 0.72, 0.0135, bright * 0.56, h1 + 0.37, coreColor, midColor, deepColor);
          }

          float pPhase = fract(time * 2.0);
          float pPos = mix(0.08, maxWx * 0.985, pow(max(pPhase, 0.0001), 0.85));
          float pEnv = smoothstep(0.0, 0.055, pPhase) * (1.0 - smoothstep(0.87, 1.0, pPhase));
          float pScale = mix(0.76, 1.12, smoothstep(0.0, 0.22, pPhase)) * mix(1.0, 0.84, smoothstep(0.74, 1.0, pPhase)) * ringScale;
          float pRy = 0.38 * pScale;
          float pRx = 0.145 * pScale;
          acc += gcpr_evalRing(wx, y, pPos, pRx, pRy, 0.0175, pEnv * 1.12, pPhase * 2.0, coreColor, midColor, deepColor);
          acc += gcpr_evalRing(wx, y, pPos - 0.085 * pScale, pRx * 0.78, pRy * 0.82, 0.012, pEnv * 0.68, pPhase * 2.0 + 0.4, coreColor, midColor, deepColor);

          float trailDx = pPos - wx;
          float trailMask = smoothstep(-0.01, 0.06, trailDx) * exp(-max(trailDx, 0.0) / 0.42);
          float tNorm = clamp(trailDx / 0.48, 0.0, 1.0);
          float coneR = mix(pRy * 0.96, 0.075 * bw, pow(max(tNorm, 0.0001), 0.78));
          float coneWall = exp(-gcp_sq((abs(y) - coneR) / 0.028)) * trailMask * pEnv;
          float coneFill = (1.0 - smoothstep(coneR * 0.35, coneR + 0.04, abs(y))) * trailMask * pEnv * 0.22;
          acc += (deepColor * (coneFill + coneWall * 0.45) + midColor * coneWall * 0.95 + coreColor * coneWall * 0.28);

          return acc * 0.67 * edgeY;
        }

        vec3 evalTidalFilaments(vec2 uv, float time, float asp, float bw, float speed, vec3 coreColor, vec3 midColor, vec3 deepColor) {
          float x = uv.x;
          float y = (uv.y - 0.5) * 2.0;

          float wx = (x - 0.035) * asp;
          float muzzleIn = smoothstep(0.022, 0.10, x);
          float endOut = 1.0 - smoothstep(0.92, 0.985, x);
          float axialEnv = muzzleIn * endOut;
          float edgeY = 1.0 - smoothstep(0.78, 0.98, abs(y));

          float ringScale = mix(0.35, 1.0, clamp(bw, 0.0, 1.0)) * max(bw, 1.0);
          float shardSpan = mix(0.45, 1.0, clamp(bw, 0.0, 1.0)) * max(bw, 1.0);
          float ampBase = mix(0.205, 0.132, smoothstep(0.05, 0.92, x)) * ringScale;
          float ph1 = wx * 4.5 - time * speed * 9.6;
          float ph2 = wx * 4.5 - time * speed * 9.6 + 3.14159265;
          float ph3 = wx * 8.2 - time * speed * 15.2 + 1.1;

          float warp1 = 0.18 * sin(ph1 * 2.15 + 0.65) + 0.09 * sin(wx * 9.3 - time * speed * 14.0);
          float warp2 = 0.18 * sin(ph2 * 2.05 - 0.85) + 0.09 * cos(wx * 8.7 - time * speed * 13.4);

          float y1 = (sin(ph1) + warp1) * ampBase * 0.88;
          float z1 = cos(ph1);
          float depth1 = mix(0.36, 1.12, smoothstep(-0.5, 0.6, z1));
          float break1 = smoothstep(0.14, 0.66, 0.5 + 0.5 * sin(wx * 2.3 - time * speed * 5.0 + 0.4));
          float d1 = abs(y - y1);
          float f1Core = exp(-gcp_sq(d1 / max(0.0135 * bw, 0.0024))) * depth1 * break1;
          float f1Glow = exp(-pow(max(d1 / max(0.044 * bw, 0.008), 0.0001), 1.8)) * depth1 * break1 * 0.45;

          float y2 = (sin(ph2) + warp2) * ampBase * 0.80;
          float z2 = cos(ph2);
          float depth2 = mix(0.36, 1.12, smoothstep(-0.5, 0.6, z2));
          float break2 = smoothstep(0.18, 0.70, 0.5 + 0.5 * sin(wx * 2.6 - time * speed * 5.7 + 2.6));
          float d2 = abs(y - y2);
          float f2Core = exp(-gcp_sq(d2 / max(0.0125 * bw, 0.0022))) * depth2 * break2;
          float f2Glow = exp(-pow(max(d2 / max(0.040 * bw, 0.0075), 0.0001), 1.8)) * depth2 * break2 * 0.42;

          float y3 = sin(ph3) * ampBase * 0.42;
          float break3 = smoothstep(0.42, 0.86, 0.5 + 0.5 * sin(wx * 5.4 - time * speed * 11.8));
          float d3 = abs(y - y3);
          float f3 = exp(-gcp_sq(d3 / max(0.010 * bw, 0.0020))) * break3 * 0.78;

          float crossGate = exp(-gcp_sq(y / max(0.055 * bw, 0.010))) * pow(max(abs(cos(ph1)), 0.0001), 8.0) * 0.50;

          vec3 filCol = deepColor * ((f1Glow + f2Glow) * 0.78)
                      + midColor * ((f1Core + f2Core) * 0.82 + (f1Glow + f2Glow) * 0.52 + f3 * 0.82)
                      + coreColor * ((f1Core * smoothstep(0.1, 0.9, z1) + f2Core * smoothstep(0.1, 0.9, z2)) * 0.58 + crossGate * 0.42);

          vec3 sparkAcc = vec3(0.0);
          float cellScaleX = 3.4;
          float sx = wx * cellScaleX - time * speed * 6.2;
          float baseIx = floor(sx);
          float fx = fract(sx);

          for (int dx = -1; dx <= 1; dx++) {
            float ix = baseIx + float(dx);
            float hA = gcpt_hash(vec2(ix, 1.37));
            float hB = gcpt_hash(vec2(ix, 7.91));
            float hC = gcpt_hash(vec2(ix, 19.43));
            if (hA < 0.36) continue;

            float side = (hB > 0.5) ? 1.0 : -1.0;
            float py = side * mix(0.075, 0.36, fract(hB * 2.0)) * shardSpan;
            float px = float(dx) + 0.25 + hC * 0.5;
            float ddx = fx - px;
            float ddy = y - py;

            float tailStretch = (ddx < 0.0) ? 0.36 : 0.055;
            float streak = exp(-gcp_sq(ddx / tailStretch)) * exp(-gcp_sq(ddy / 0.012));
            float head = exp(-gcp_sq(ddx / 0.042)) * exp(-gcp_sq(ddy / 0.010));
            float twinkle = 0.58 + 0.42 * sin(time * 16.0 + ix * 4.3);

            sparkAcc += (midColor * streak * 0.88 + coreColor * head * 1.18) * twinkle * mix(0.55, 1.0, hA);
          }

          return (filCol + sparkAcc * 0.78) * axialEnv * edgeY;
        }

        vec3 evalMuzzleTerminal(vec2 uv, float time, float asp, float bw, float speed, vec3 coreColor, vec3 midColor, vec3 deepColor) {
          float x = uv.x;
          float y = (uv.y - 0.5) * 2.0;

          float wx = (x - 0.042) * asp;
          float endWx = (x - 0.966) * asp;
          float edgeY = 1.0 - smoothstep(0.80, 0.99, abs(y));
          float edgeX = smoothstep(0.0, 0.020, x) * (1.0 - smoothstep(0.980, 1.0, x));

          float beat = fract(time * 2.0);
          float beatKick = exp(-beat * 6.5);

          vec2 mp = vec2(wx, y);
          float mr = length(mp);
          float muzzleCore = exp(-gcp_sq(mr / (0.095 * mix(0.85, 1.15, bw * 0.5)))) * (1.35 + 0.55 * beatKick);
          float muzzleHalo = exp(-pow(max(mr / 0.28, 0.0001), 1.60)) * (0.72 + 0.26 * beatKick);

          float hFlare = exp(-gcp_sq(y / 0.028)) * exp(-pow(max(wx / 0.55, 0.0001), 1.4)) * smoothstep(-0.14, 0.02, wx);
          float vFlare = exp(-gcp_sq(wx / 0.026)) * exp(-gcp_sq(y / 0.30)) * (0.68 + 0.42 * beatKick);

          vec2 cEp = vec2((wx - 0.085) / 0.078, y / 0.24);
          float cEr = length(cEp);
          float cGrad = length(vec2(cEp.x / 0.078, cEp.y / 0.24)) / max(cEr, 0.0001);
          float cDist = abs(cEr - 1.0) / max(cGrad, 0.5);
          float collarRing = exp(-gcp_sq(cDist / 0.015)) * 0.95;
          float collarFront = smoothstep(-0.04, 0.06, wx - 0.085);

          float pulseR = mix(0.18, 0.54, pow(max(beat, 0.0001), 0.44));
          float pulseRx = pulseR * 0.34;
          float pulseAlpha = smoothstep(0.0, 0.07, beat) * pow(max(1.0 - beat, 0.0001), 1.55);
          vec2 pEp = vec2((wx - 0.145) / max(pulseRx, 0.04), y / max(pulseR, 0.08));
          float pEr = length(pEp);
          float pGrad = length(vec2(pEp.x / max(pulseRx, 0.04), pEp.y / max(pulseR, 0.08))) / max(pEr, 0.0001);
          float pDist = abs(pEr - 1.0) / max(pGrad, 0.5);
          float mPulseRing = exp(-gcp_sq(pDist / 0.016)) * pulseAlpha * 1.15;

          float fwdMask = smoothstep(-0.01, 0.055, wx) * exp(-max(wx, 0.0) / 0.62);
          float coneAngle = abs(y) / max(wx + 0.13, 0.08);
          float plume1 = exp(-gcp_sq((coneAngle - 0.36) / 0.12)) * fwdMask * (0.58 + 0.32 * sin(wx * 15.0 - time * speed * 23.0));
          float plume2 = exp(-gcp_sq((coneAngle - 0.17) / 0.09)) * fwdMask * 0.70;

          vec2 ep = vec2(endWx, y);
          float er = length(ep);
          float endCore = exp(-gcp_sq(er / 0.082)) * (1.20 + 0.48 * exp(-fract(time * 2.0 + 0.06) * 7.0));
          float endHalo = exp(-pow(max(er / 0.25, 0.0001), 1.60)) * 0.68;

          vec2 eEp = vec2((endWx + 0.06) / 0.095, y / 0.28);
          float eEr = length(eEp);
          float eGrad = length(vec2(eEp.x / 0.095, eEp.y / 0.28)) / max(eEr, 0.0001);
          float eDist = abs(eEr - 1.0) / max(eGrad, 0.5);
          float endArc = exp(-gcp_sq(eDist / 0.016)) * smoothstep(-0.03, 0.07, -(endWx + 0.06)) * 0.78;

          vec3 col = deepColor * (muzzleHalo * 0.85 + endHalo * 0.90 + plume1 * 0.45)
                   + midColor * (muzzleHalo * 0.58 + collarRing * mix(0.55, 1.12, collarFront) + mPulseRing * 0.95 + plume1 * 0.68 + plume2 * 0.58 + hFlare * 0.78 + vFlare * 0.62 + endHalo * 0.58 + endArc * 0.85)
                   + coreColor * (muzzleCore * 1.18 + hFlare * 0.48 + vFlare * 0.42 + collarRing * collarFront * 0.48 + mPulseRing * 0.46 + endCore * 1.12);
          return col * edgeY * edgeX;
        }

        void main() {
          float asp = max(u_aspect, 1.0);
          float bw = clamp(u_beamWidth, 0.08, 2.5);

          vec3 hdr = evalCoreSpindle(v_uv, u_time, asp, bw, u_speed, u_coreColor, u_midColor, u_deepColor)
                   + evalGravityRings(v_uv, u_time, asp, bw, u_speed, u_coreColor, u_midColor, u_deepColor)
                   + evalTidalFilaments(v_uv, u_time, asp, bw, u_speed, u_coreColor, u_midColor, u_deepColor)
                   + evalMuzzleTerminal(v_uv, u_time, asp, bw, u_speed, u_coreColor, u_midColor, u_deepColor);

          float ex = smoothstep(0.0, 0.024, v_uv.x) * (1.0 - smoothstep(0.976, 1.0, v_uv.x));
          float ey = 1.0 - smoothstep(0.78, 0.99, abs(v_uv.y * 2.0 - 1.0));
          float edgeMask = ex * ey;

          vec3 c = max(hdr, vec3(0.0)) * max(u_intensity, 0.0) * edgeMask;
          vec3 shoulder = c / (1.0 + 0.16 * max(c - vec3(1.0), vec3(0.0)));
          vec3 target = clamp(mix(c, shoulder, step(vec3(1.0), c)), 0.0, 1.0);

          float alpha = max(target.r, max(target.g, target.b));
          vec3 outRgb = (alpha > 0.0005) ? clamp(target / alpha, 0.0, 1.0) : vec3(0.0);

          gl_FragColor = vec4(outRgb, alpha);
        }
    """
}
