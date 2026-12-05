package cn.kasuminova.astd.renderer.shader.crystal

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
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

object CrystalMuzzleFireShader {

    const val ASPECT = 1.5f
    const val DEFAULT_BURST_HALF_WIDTH = 96f
    const val DEFAULT_SUSTAIN_HALF_WIDTH = 84f
    const val DEFAULT_BURST_DURATION = 0.42f
    const val DEFAULT_BURST_INTENSITY = 1.0f
    const val DEFAULT_SUSTAIN_INTENSITY = 0.95f
    const val DEFAULT_RENDER_ORDER = 236

    val CHILL_CORE = ShaderUniformValue.Vec3(0.94f, 0.99f, 1.0f)
    val CHILL_MAIN = ShaderUniformValue.Vec3(0.42f, 0.89f, 1.0f)
    val CHILL_DEEP = ShaderUniformValue.Vec3(0.14f, 0.56f, 0.94f)

    val ENTROPY_CORE = ShaderUniformValue.Vec3(0.92f, 0.89f, 1.0f)
    val ENTROPY_MAIN = ShaderUniformValue.Vec3(0.64f, 0.42f, 1.0f)
    val ENTROPY_DEEP = ShaderUniformValue.Vec3(0.30f, 0.14f, 0.82f)

    private const val EFFECT_ID = "astd_crystal_muzzle_fire"
    private const val PROGRAM_ID = "astd_crystal_muzzle_fire_program"
    private const val STALE_AFTER_SECONDS = 0.16f

    /** 炮口锚点位于 uv.x = 0.28，世界中心沿朝向偏移 (0.5 - 0.28) * 2 = 0.44 倍半宽。 */
    private const val MUZZLE_CENTER_OFFSET_MULT = 0.44f

    private val UNIFORMS = ShaderUniformSchema(
        listOf(
            ShaderUniformDefinition("duration", ShaderUniformType.Float),
            ShaderUniformDefinition("aspect", ShaderUniformType.Float),
            ShaderUniformDefinition("sustain", ShaderUniformType.Float),
            ShaderUniformDefinition("intensity", ShaderUniformType.Float),
            ShaderUniformDefinition("alpha", ShaderUniformType.Float),
            ShaderUniformDefinition("coreColor", ShaderUniformType.Vec3),
            ShaderUniformDefinition("mainColor", ShaderUniformType.Vec3),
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
        geometry = ShaderGeometrySpec.OrientedQuad(DEFAULT_BURST_HALF_WIDTH, DEFAULT_BURST_HALF_WIDTH / ASPECT),
        material = ShaderMaterialSpec(ShaderBlendMode.Additive),
        uniformSchema = UNIFORMS,
        layer = ShaderEffectLayer.AboveParticles,
        lifetimeSeconds = DEFAULT_BURST_DURATION,
        staleAfterSeconds = STALE_AFTER_SECONDS,
        renderRadius = 116f,
    )

    fun emitBurst(
        engine: CombatEngineAPI,
        muzzle: Vector2f,
        facingDeg: Float,
        halfWidthWorld: Float = DEFAULT_BURST_HALF_WIDTH,
        durationSeconds: Float = DEFAULT_BURST_DURATION,
        intensity: Float = DEFAULT_BURST_INTENSITY,
        alpha: Float = 1.0f,
        coreColor: ShaderUniformValue.Vec3 = CHILL_CORE,
        mainColor: ShaderUniformValue.Vec3 = CHILL_MAIN,
        deepColor: ShaderUniformValue.Vec3 = CHILL_DEEP,
        renderOrder: Int = DEFAULT_RENDER_ORDER,
    ) {
        require(facingDeg.isFinite()) { "Crystal muzzle fire burst facingDeg must be finite: $facingDeg" }
        require(halfWidthWorld.isFinite()) { "Crystal muzzle fire burst halfWidthWorld must be finite: $halfWidthWorld" }
        require(durationSeconds.isFinite()) { "Crystal muzzle fire burst durationSeconds must be finite: $durationSeconds" }
        require(intensity.isFinite()) { "Crystal muzzle fire burst intensity must be finite: $intensity" }
        require(alpha.isFinite()) { "Crystal muzzle fire burst alpha must be finite: $alpha" }

        val safeHalfWidth = halfWidthWorld.coerceAtLeast(18f)
        val safeHalfHeight = (safeHalfWidth / ASPECT).coerceAtLeast(12f)
        val safeDuration = durationSeconds.coerceAtLeast(0.08f)
        val safeIntensity = intensity.coerceAtLeast(0f)
        val safeAlpha = alpha.coerceIn(0f, 1f)
        val center = computeCenter(muzzle, facingDeg, safeHalfWidth)
        val radius = hypot(safeHalfWidth, safeHalfHeight).coerceAtLeast(18f)

        val runtime = CombatShaderRuntime.ensure(engine)
        runtime.sink.emit(
            spec = BASE_SPEC.copy(
                geometry = ShaderGeometrySpec.OrientedQuad(safeHalfWidth, safeHalfHeight),
                lifetimeSeconds = safeDuration,
                staleAfterSeconds = safeDuration,
                renderRadius = radius,
            ),
            center = center,
            facing = facingDeg,
            uniforms = buildUniforms(
                duration = safeDuration,
                sustain = 0.0f,
                intensity = safeIntensity,
                alpha = safeAlpha,
                coreColor = coreColor,
                mainColor = mainColor,
                deepColor = deepColor,
            ),
            renderOrder = renderOrder,
        )
    }

    fun upsertSustain(
        engine: CombatEngineAPI,
        instanceId: String,
        muzzle: Vector2f,
        facingDeg: Float,
        halfWidthWorld: Float = DEFAULT_SUSTAIN_HALF_WIDTH,
        alpha: Float = 1.0f,
        intensity: Float = DEFAULT_SUSTAIN_INTENSITY,
        coreColor: ShaderUniformValue.Vec3 = CHILL_CORE,
        mainColor: ShaderUniformValue.Vec3 = CHILL_MAIN,
        deepColor: ShaderUniformValue.Vec3 = CHILL_DEEP,
        renderOrder: Int = DEFAULT_RENDER_ORDER,
    ): ShaderHandle {
        require(facingDeg.isFinite()) { "Crystal muzzle fire sustain facingDeg must be finite: $facingDeg" }
        require(halfWidthWorld.isFinite()) { "Crystal muzzle fire sustain halfWidthWorld must be finite: $halfWidthWorld" }
        require(alpha.isFinite()) { "Crystal muzzle fire sustain alpha must be finite: $alpha" }
        require(intensity.isFinite()) { "Crystal muzzle fire sustain intensity must be finite: $intensity" }

        val safeHalfWidth = halfWidthWorld.coerceAtLeast(18f)
        val safeHalfHeight = (safeHalfWidth / ASPECT).coerceAtLeast(12f)
        val safeAlpha = alpha.coerceIn(0f, 1f)
        val safeIntensity = intensity.coerceAtLeast(0f)
        val center = computeCenter(muzzle, facingDeg, safeHalfWidth)
        val radius = hypot(safeHalfWidth, safeHalfHeight).coerceAtLeast(18f)

        val runtime = CombatShaderRuntime.ensure(engine)
        return runtime.sink.upsert(
            spec = BASE_SPEC.copy(
                geometry = ShaderGeometrySpec.OrientedQuad(safeHalfWidth, safeHalfHeight),
                lifetimeSeconds = 1.0f,
                staleAfterSeconds = STALE_AFTER_SECONDS,
                renderRadius = radius,
            ),
            instanceId = instanceId,
            center = center,
            facing = facingDeg,
            uniforms = buildUniforms(
                duration = 1.0f,
                sustain = 1.0f,
                intensity = safeIntensity,
                alpha = safeAlpha,
                coreColor = coreColor,
                mainColor = mainColor,
                deepColor = deepColor,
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

    private fun computeCenter(muzzle: Vector2f, facingDeg: Float, halfWidth: Float): Vector2f {
        val rad = Math.toRadians(facingDeg.toDouble())
        return Vector2f(
            muzzle.x + cos(rad).toFloat() * halfWidth * MUZZLE_CENTER_OFFSET_MULT,
            muzzle.y + sin(rad).toFloat() * halfWidth * MUZZLE_CENTER_OFFSET_MULT,
        )
    }

    private fun buildUniforms(
        duration: Float,
        sustain: Float,
        intensity: Float,
        alpha: Float,
        coreColor: ShaderUniformValue.Vec3,
        mainColor: ShaderUniformValue.Vec3,
        deepColor: ShaderUniformValue.Vec3,
    ): ShaderUniformSet = ShaderUniformSet(
        UNIFORMS,
        mapOf(
            "duration" to ShaderUniformValue.FloatValue(duration),
            "aspect" to ShaderUniformValue.FloatValue(ASPECT),
            "sustain" to ShaderUniformValue.FloatValue(sustain),
            "intensity" to ShaderUniformValue.FloatValue(intensity),
            "alpha" to ShaderUniformValue.FloatValue(alpha),
            "coreColor" to coreColor,
            "mainColor" to mainColor,
            "deepColor" to deepColor,
        ),
    )

    // NOTE: GLSL comments must be ASCII only for Starsector OpenGL lexer compatibility.
    private const val FRAGMENT_SHADER_SOURCE = """
        uniform float u_time;
        uniform float u_duration;
        uniform float u_aspect;
        uniform float u_sustain;
        uniform float u_intensity;
        uniform float u_alpha;
        uniform vec3 u_coreColor;
        uniform vec3 u_mainColor;
        uniform vec3 u_deepColor;

        varying vec2 v_uv;

        float cmf_sq(float v) {
          return v * v;
        }

        float cmf_hash2(vec2 p) {
          p = fract(p * vec2(127.1, 311.7));
          p += dot(p, p + 34.23);
          return fract(p.x * p.y);
        }

        float cmf_vnoise(vec2 p) {
          vec2 i = floor(p);
          vec2 f = fract(p);
          vec2 u = f * f * (3.0 - 2.0 * f);
          float a = cmf_hash2(i);
          float b = cmf_hash2(i + vec2(1.0, 0.0));
          float c = cmf_hash2(i + vec2(0.0, 1.0));
          float d = cmf_hash2(i + vec2(1.0, 1.0));
          return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        vec2 cmf_rot2(vec2 p, float a) {
          float c = cos(a);
          float s = sin(a);
          return vec2(p.x * c - p.y * s, p.x * s + p.y * c);
        }

        float cmf_hexDist(vec2 p) {
          vec2 q = abs(p);
          return max(q.y, q.x * 0.8660254 + q.y * 0.5);
        }

        float cmf_hexProj(float dx, float y, float tiltX, float r, float rot) {
          vec2 q = vec2(dx / max(tiltX, 0.001), y / max(r, 0.001));
          vec2 rq = cmf_rot2(q, rot);
          vec2 a = abs(rq);
          return max(a.y, a.x * 0.8660254 + a.y * 0.5);
        }

        float cmf_hexAngle(float dx, float y, float tiltX, float r, float rot) {
          vec2 q = vec2(dx / max(tiltX, 0.001), y / max(r, 0.001));
          vec2 rq = cmf_rot2(q, rot);
          return (length(rq) > 0.0001) ? atan(rq.y, rq.x) : 0.0;
        }

        vec3 cmf_eval3DRing(vec2 p, float cx, float ringR, float rot, float lineW, float gain, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          float dx = p.x - cx;
          float tiltX = ringR * 0.30;
          if (abs(dx) > ringR * 1.55) return vec3(0.0);
          float eps = 0.0028;
          float d0 = cmf_hexProj(dx, p.y, tiltX, ringR, rot) - 1.0;
          float gx = (cmf_hexProj(dx + eps, p.y, tiltX, ringR, rot) - cmf_hexProj(dx - eps, p.y, tiltX, ringR, rot)) / (2.0 * eps);
          float gy = (cmf_hexProj(dx, p.y + eps, tiltX, ringR, rot) - cmf_hexProj(dx, p.y - eps, tiltX, ringR, rot)) / (2.0 * eps);
          float safeGrad = max(length(vec2(gx, gy)), 0.5);
          float distW = abs(d0) / safeGrad;

          float ang = cmf_hexAngle(dx, p.y, tiltX, ringR, rot);
          float corner = pow(max(0.5 + 0.5 * cos(ang * 6.0), 0.0001), 7.5);
          float depthSide = mix(0.46, 1.18, smoothstep(-tiltX * 0.72, tiltX * 0.72, dx));

          float stroke = exp(-cmf_sq(distW / max(lineW, 0.004)));
          float glow = exp(-cmf_sq(distW / max(lineW * 2.8, 0.014))) * 0.42;
          return (deepColor * (glow * 0.76)
                + mainColor * (stroke * 0.92 + glow * 0.56)
                + coreColor * (stroke * (0.44 + 0.76 * corner))) * depthSide * gain;
        }

        vec3 evalSustainMuzzle(vec2 p, float time, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          float r = length(p);
          float ang = (r > 0.0001) ? atan(p.y, p.x) : 0.0;

          // Dense six-ray prism focal spot at muzzle origin
          float pulse = 0.88 + 0.12 * sin(time * 16.0);
          float focalCore = exp(-cmf_sq(r / 0.105)) * 1.42 * pulse;
          float focalHalo = exp(-cmf_sq(r / 0.28)) * 0.44;
          float sixRays = pow(max(0.5 + 0.5 * cos(ang * 6.0), 0.0001), 18.0)
                        * exp(-cmf_sq(r / 0.48)) * 1.05 * pulse;

          // Dual counter-rotating frontal hex stabilization lock rings
          vec2 hpIn = cmf_rot2(p, -time * 0.75);
          float hdIn = cmf_hexDist(hpIn);
          float angIn = (length(hpIn) > 0.0001) ? atan(hpIn.y, hpIn.x) : 0.0;
          float cornerIn = pow(max(0.5 + 0.5 * cos(angIn * 6.0), 0.0001), 7.5);
          float innerHex = exp(-cmf_sq((hdIn - 0.24) / 0.014)) * 0.92;
          float innerGlow = exp(-cmf_sq((hdIn - 0.24) / 0.040)) * 0.34;

          vec2 hpOut = cmf_rot2(p, time * 0.52 + 0.5236);
          float hdOut = cmf_hexDist(hpOut);
          float angOut = (length(hpOut) > 0.0001) ? atan(hpOut.y, hpOut.x) : 0.0;
          float cornerOut = pow(max(0.5 + 0.5 * cos(angOut * 6.0), 0.0001), 7.5);
          float outerHex = exp(-cmf_sq((hdOut - 0.35) / 0.013)) * 0.76;
          float outerGlow = exp(-cmf_sq((hdOut - 0.35) / 0.038)) * 0.28;

          // Two steady hovering 3D hex focus rings + smooth periodic release pulse ring
          vec3 rings = cmf_eval3DRing(p, 0.28, 0.34, time * 0.85, 0.015, 0.82, coreColor, mainColor, deepColor)
                     + cmf_eval3DRing(p, 0.66, 0.44, -time * 0.68 + 0.5236, 0.014, 0.68, coreColor, mainColor, deepColor);

          float pulseP = fract(time * 1.45);
          float pulseEnv = smoothstep(0.0, 0.14, pulseP) * (1.0 - smoothstep(0.62, 1.0, pulseP));
          float pulseX = mix(0.24, 1.46, pulseP);
          float pulseR = mix(0.32, 0.58, pulseP);
          rings += cmf_eval3DRing(p, pulseX, pulseR, time * 1.15 + 0.3, 0.012, pulseEnv * 0.62, coreColor, mainColor, deepColor);

          // 7 continuous forward-streaming filaments
          vec3 filAcc = vec3(0.0);
          for (int i = 0; i < 7; i++) {
            float fi = float(i);
            float hA = cmf_hash2(vec2(fi, 2.71));
            float hB = cmf_hash2(vec2(fi, 9.13));
            float spreadAng = ((fi - 3.0) / 3.0) * 0.44 + (hA - 0.5) * 0.08;
            vec2 uDir = vec2(cos(spreadAng), sin(spreadAng));
            vec2 vDir = vec2(-uDir.y, uDir.x);
            float dl = dot(p, uDir);
            float dt = dot(p, vDir);
            float maxL = mix(0.85, 1.48, hB);
            float span = smoothstep(0.02, 0.14, dl) * (1.0 - smoothstep(maxL * 0.68, maxL, dl));
            float wave = 0.52 + 0.48 * sin(dl * 11.0 - time * (15.0 + hA * 8.0) + fi * 1.7);
            float line = exp(-cmf_sq(dt / mix(0.016, 0.008, clamp(dl / maxL, 0.0, 1.0)))) * span * wave;
            filAcc += (mainColor * 0.85 + coreColor * 0.48) * line * mix(0.55, 1.0, hB);
          }

          // 16 continuously ejected micro crystal motes
          vec3 moteAcc = vec3(0.0);
          for (int i = 0; i < 16; i++) {
            float fi = float(i);
            float h1 = cmf_hash2(vec2(fi, 4.19));
            float h2 = cmf_hash2(vec2(fi, 13.71));
            float h3 = cmf_hash2(vec2(fi, 27.31));
            float life = fract(time * mix(1.05, 1.95, h2) + h3);
            float coneAng = (h1 * 2.0 - 1.0) * 0.54;
            vec2 uDir = vec2(cos(coneAng), sin(coneAng));
            vec2 vDir = vec2(-uDir.y, uDir.x);
            float dist = mix(0.08, mix(0.92, 1.68, h2), pow(max(life, 0.0001), 0.78));
            vec2 rel = p - uDir * dist;
            float dl = dot(rel, uDir);
            float dt = dot(rel, vDir);
            float needle = exp(-(cmf_sq(dl / 0.048) + cmf_sq(dt / 0.012)));
            float env = smoothstep(0.0, 0.12, life) * (1.0 - smoothstep(0.72, 1.0, life));
            moteAcc += (mainColor * 0.78 + coreColor * 1.05) * needle * env * mix(0.50, 1.0, h1);
          }

          // Progressive expanding forward cryo mist plume
          float mistGrow = smoothstep(0.0, 0.32, time);
          float plumeLen = mix(0.45, 1.35, mistGrow);
          float plumeWid = mix(0.24, 0.56, mistGrow) * (0.65 + 0.55 * clamp(p.x / max(plumeLen, 0.2), 0.0, 1.0));
          float mn1 = cmf_vnoise(vec2(p.x * 2.8 - time * 5.2, p.y * 3.4));
          float mn2 = cmf_vnoise(vec2(p.x * 5.2 - time * 8.4 + mn1 * 0.9, p.y * 6.0 - mn1 * 0.7));
          float mistField = smoothstep(0.26, 0.82, mn1 * 0.56 + mn2 * 0.44);
          float mistMask = smoothstep(-0.18, 0.14, p.x) * (1.0 - smoothstep(plumeLen * 0.60, plumeLen + 0.25, p.x))
                         * exp(-cmf_sq(p.y / max(plumeWid, 0.10)));
          float mistDensity = mistField * mistMask * mistGrow * 0.46;

          vec3 baseCol = deepColor * (focalHalo * 0.80 + innerGlow * 0.76 + outerGlow * 0.74 + mistDensity * 0.96)
                       + mainColor * (focalHalo * 0.56 + sixRays * 0.80 + innerHex * 0.90 + outerHex * 0.84 + mistDensity * 0.58)
                       + coreColor * (focalCore + sixRays * 0.72 + innerHex * (0.45 + 0.75 * cornerIn) + outerHex * (0.32 + 0.65 * cornerOut));

          return baseCol + rings + filAcc * 0.72 + moteAcc * 0.76;
        }

        vec3 evalBurstMuzzle(vec2 p, float cyc, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          float r = length(p);
          float ang = (r > 0.0001) ? atan(p.y, p.x) : 0.0;

          float ease = 1.0 - pow(max(1.0 - cyc, 0.0001), 2.35);
          float flashEnv = smoothstep(0.0, 0.06, cyc) * (1.0 - smoothstep(0.22, 0.72, cyc));
          float frameEnv = smoothstep(0.0, 0.07, cyc) * (1.0 - smoothstep(0.45, 0.96, cyc));
          float tailEnv = smoothstep(0.0, 0.08, cyc) * (1.0 - smoothstep(0.55, 1.0, cyc));

          // Muzzle flash core + six-ray flash + expanding frontal hex frame (0.14 -> 0.54)
          float coreFlash = exp(-cmf_sq(r / mix(0.08, 0.20, ease))) * flashEnv * 1.65;
          float sixRays = pow(max(0.5 + 0.5 * cos(ang * 6.0), 0.0001), 18.0)
                        * exp(-cmf_sq(r / mix(0.22, 0.66, ease))) * flashEnv * 1.18;

          vec2 hp = cmf_rot2(p, ease * 0.42);
          float hd = cmf_hexDist(hp);
          float hAng = (length(hp) > 0.0001) ? atan(hp.y, hp.x) : 0.0;
          float hCorner = pow(max(0.5 + 0.5 * cos(hAng * 6.0), 0.0001), 7.5);
          float hexR = mix(0.14, 0.54, pow(max(cyc, 0.0001), 0.55));
          float hexLine = exp(-cmf_sq((hd - hexR) / 0.016)) * frameEnv * 1.08;
          float hexGlow = exp(-cmf_sq((hd - hexR) / 0.048)) * frameEnv * 0.42;

          // Dual 3D hex launch rings surging forward and expanding
          float x1 = mix(0.16, 0.98, ease);
          float r1 = mix(0.24, 0.52, ease);
          float x2 = mix(0.30, 1.48, ease);
          float r2 = mix(0.28, 0.62, ease);
          vec3 rings = cmf_eval3DRing(p, x1, r1, ease * 0.65, 0.016, frameEnv * 0.96, coreColor, mainColor, deepColor)
                     + cmf_eval3DRing(p, x2, r2, -ease * 0.55 + 0.5236, 0.014, tailEnv * 0.78, coreColor, mainColor, deepColor);

          // 7 irregular forward kinetic spear spikes
          vec3 spikeAcc = vec3(0.0);
          for (int i = 0; i < 7; i++) {
            float fi = float(i);
            float hA = cmf_hash2(vec2(fi, 5.17));
            float hB = cmf_hash2(vec2(fi, 14.83));
            float spAng = ((fi - 3.0) / 3.0) * 0.50 + (hA - 0.5) * 0.12;
            vec2 uDir = vec2(cos(spAng), sin(spAng));
            vec2 vDir = vec2(-uDir.y, uDir.x);
            float dl = dot(p, uDir);
            float dt = dot(p, vDir);
            float spLen = mix(0.35, mix(1.05, 1.72, hB), ease);
            float spSpan = smoothstep(0.0, 0.08, dl) * (1.0 - smoothstep(spLen * 0.62, spLen + 0.08, dl));
            float spW = mix(0.024, 0.005, clamp(dl / max(spLen, 0.1), 0.0, 1.0));
            float spike = exp(-cmf_sq(dt / spW)) * spSpan * flashEnv * mix(0.65, 1.0, hB);
            spikeAcc += (mainColor * 0.86 + coreColor * 0.78) * spike;
          }

          // 16 outward-spraying micro crystal needles
          vec3 shardAcc = vec3(0.0);
          for (int i = 0; i < 16; i++) {
            float fi = float(i);
            float h1 = cmf_hash2(vec2(fi, 3.37));
            float h2 = cmf_hash2(vec2(fi, 11.93));
            float h3 = cmf_hash2(vec2(fi, 23.47));
            float coneAng = (h1 * 2.0 - 1.0) * 0.64;
            vec2 uDir = vec2(cos(coneAng), sin(coneAng));
            vec2 vDir = vec2(-uDir.y, uDir.x);
            float dist = mix(0.06, mix(0.85, 1.76, h2), ease);
            vec2 rel = p - uDir * dist;
            float dl = dot(rel, uDir);
            float dt = dot(rel, vDir);
            float lenSz = mix(0.036, 0.072, h3);
            float needle = exp(-(cmf_sq(dl / lenSz) + cmf_sq(dt / (lenSz * 0.24))));
            shardAcc += (mainColor * 0.82 + coreColor * 1.12) * needle * tailEnv * mix(0.55, 1.0, h2);
          }

          // Progressive cryo jet mist puff
          float mistEnv = smoothstep(0.0, 0.22, cyc) * (1.0 - smoothstep(0.48, 1.0, cyc));
          float plumeLen = mix(0.38, 1.45, ease);
          float plumeWid = mix(0.22, 0.62, ease) * (0.65 + 0.55 * clamp(p.x / max(plumeLen, 0.2), 0.0, 1.0));
          float mn1 = cmf_vnoise(vec2(p.x * 3.0 - cyc * 3.2, p.y * 3.6));
          float mn2 = cmf_vnoise(vec2(p.x * 5.6 - cyc * 4.8 + mn1 * 0.9, p.y * 6.2 - mn1 * 0.7));
          float mistField = smoothstep(0.24, 0.82, mn1 * 0.55 + mn2 * 0.45);
          float mistMask = smoothstep(-0.18, 0.14, p.x) * (1.0 - smoothstep(plumeLen * 0.58, plumeLen + 0.26, p.x))
                         * exp(-cmf_sq(p.y / max(plumeWid, 0.10)));
          float mistDensity = mistField * mistMask * mistEnv * 0.52;

          vec3 baseCol = deepColor * (hexGlow * 0.82 + mistDensity * 0.98)
                       + mainColor * (sixRays * 0.82 + hexLine * 0.92 + hexGlow * 0.54 + mistDensity * 0.58)
                       + coreColor * (coreFlash + sixRays * 0.74 + hexLine * (0.48 + 0.76 * hCorner));

          return baseCol + rings + spikeAcc * 0.82 + shardAcc * 0.84;
        }

        void main() {
          float asp = max(u_aspect, 1.0);
          vec2 p = vec2((v_uv.x - 0.28) * asp * 2.0, (v_uv.y - 0.5) * 2.0);
          float sus = clamp(u_sustain, 0.0, 1.0);
          float cyc = clamp(u_time / max(u_duration, 0.05), 0.0, 1.0);

          vec3 hdr = vec3(0.0);
          if (sus > 0.001) {
            hdr += evalSustainMuzzle(p, u_time, u_coreColor, u_mainColor, u_deepColor) * sus;
          }
          if (1.0 - sus > 0.001) {
            hdr += evalBurstMuzzle(p, cyc, u_coreColor, u_mainColor, u_deepColor) * (1.0 - sus);
          }

          float ex = smoothstep(0.0, 0.035, v_uv.x) * (1.0 - smoothstep(0.965, 1.0, v_uv.x));
          float ey = smoothstep(0.0, 0.045, v_uv.y) * (1.0 - smoothstep(0.955, 1.0, v_uv.y));
          float edgeMask = ex * ey;

          vec3 c = max(hdr, vec3(0.0)) * max(u_intensity, 0.0) * clamp(u_alpha, 0.0, 1.0) * edgeMask;
          vec3 target = clamp(c / (vec3(1.0) + c * 0.28), 0.0, 1.0);

          float outAlpha = max(target.r, max(target.g, target.b));
          vec3 outRgb = (outAlpha > 0.0005) ? clamp(target / outAlpha, 0.0, 1.0) : vec3(0.0);
          gl_FragColor = vec4(outRgb, outAlpha);
        }
    """
}
