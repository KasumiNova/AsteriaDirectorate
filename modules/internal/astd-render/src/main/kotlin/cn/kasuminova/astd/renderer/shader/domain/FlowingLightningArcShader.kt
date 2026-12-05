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

object FlowingLightningArcShader {

    const val DEFAULT_DURATION_SECONDS = 0.42f
    const val DEFAULT_ARC_AMP = 0.34f
    const val DEFAULT_TAIL_CHASE = 1.0f
    const val DEFAULT_BRANCH_INTENSITY = 0.85f
    const val DEFAULT_INTENSITY = 1.0f
    const val DEFAULT_RENDER_ORDER = 215

    val DEFAULT_CORE_COLOR = ShaderUniformValue.Vec3(0.94f, 0.92f, 1.0f)
    val DEFAULT_MAIN_COLOR = ShaderUniformValue.Vec3(0.64f, 0.42f, 1.0f)
    val DEFAULT_DEEP_COLOR = ShaderUniformValue.Vec3(0.30f, 0.14f, 0.82f)

    private const val EFFECT_ID = "astd_generic_flowing_lightning_arc"
    private const val PROGRAM_ID = "astd_generic_flowing_lightning_arc_program"
    private const val STALE_AFTER_SECONDS = 0.16f

    private val UNIFORMS = ShaderUniformSchema(
        listOf(
            ShaderUniformDefinition("duration", ShaderUniformType.Float),
            ShaderUniformDefinition("aspect", ShaderUniformType.Float),
            ShaderUniformDefinition("seed", ShaderUniformType.Float),
            ShaderUniformDefinition("arcAmp", ShaderUniformType.Float),
            ShaderUniformDefinition("tailChase", ShaderUniformType.Float),
            ShaderUniformDefinition("branchIntensity", ShaderUniformType.Float),
            ShaderUniformDefinition("intensity", ShaderUniformType.Float),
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
        geometry = ShaderGeometrySpec.OrientedQuad(halfWidthWorld = 240f, halfHeightWorld = 64f),
        material = ShaderMaterialSpec(ShaderBlendMode.Additive),
        uniformSchema = UNIFORMS,
        layer = ShaderEffectLayer.AboveParticles,
        lifetimeSeconds = DEFAULT_DURATION_SECONDS,
        staleAfterSeconds = STALE_AFTER_SECONDS,
        renderRadius = 249f,
    )

    fun emit(
        engine: CombatEngineAPI,
        center: Vector2f,
        facing: Float,
        halfWidthWorld: Float,
        halfHeightWorld: Float,
        aspect: Float,
        durationSeconds: Float = DEFAULT_DURATION_SECONDS,
        seed: Float = 1.0f,
        arcAmp: Float = DEFAULT_ARC_AMP,
        tailChase: Float = DEFAULT_TAIL_CHASE,
        branchIntensity: Float = DEFAULT_BRANCH_INTENSITY,
        intensity: Float = DEFAULT_INTENSITY,
        coreColor: ShaderUniformValue.Vec3 = DEFAULT_CORE_COLOR,
        mainColor: ShaderUniformValue.Vec3 = DEFAULT_MAIN_COLOR,
        deepColor: ShaderUniformValue.Vec3 = DEFAULT_DEEP_COLOR,
        layer: ShaderEffectLayer = ShaderEffectLayer.AboveParticles,
        renderOrder: Int = DEFAULT_RENDER_ORDER,
    ) {
        validateParams(
            facing, halfWidthWorld, halfHeightWorld, aspect,
            durationSeconds, seed, arcAmp, tailChase, branchIntensity, intensity,
        )

        val safeHalfWidth = halfWidthWorld.coerceAtLeast(4f)
        val safeHalfHeight = halfHeightWorld.coerceAtLeast(4f)
        val safeAspect = aspect.coerceAtLeast(1f)
        val safeDuration = durationSeconds.coerceAtLeast(0.05f)
        val safeArcAmp = arcAmp.coerceIn(0f, 0.9f)
        val safeTailChase = tailChase.coerceIn(0f, 1f)
        val safeBranch = branchIntensity.coerceAtLeast(0f)
        val safeIntensity = intensity.coerceAtLeast(0f)
        val radius = hypot(safeHalfWidth, safeHalfHeight).coerceAtLeast(4f)

        val runtime = CombatShaderRuntime.ensure(engine)
        runtime.sink.emit(
            spec = BASE_SPEC.copy(
                geometry = ShaderGeometrySpec.OrientedQuad(safeHalfWidth, safeHalfHeight),
                layer = layer,
                lifetimeSeconds = safeDuration,
                staleAfterSeconds = safeDuration,
                renderRadius = radius,
            ),
            center = Vector2f(center),
            facing = facing,
            uniforms = buildUniforms(
                safeDuration, safeAspect, seed, safeArcAmp, safeTailChase,
                safeBranch, safeIntensity, coreColor, mainColor, deepColor,
            ),
            renderOrder = renderOrder,
        )
    }

    fun upsert(
        engine: CombatEngineAPI,
        instanceId: String,
        center: Vector2f,
        facing: Float,
        halfWidthWorld: Float,
        halfHeightWorld: Float,
        aspect: Float,
        durationSeconds: Float = DEFAULT_DURATION_SECONDS,
        seed: Float = 1.0f,
        arcAmp: Float = DEFAULT_ARC_AMP,
        tailChase: Float = DEFAULT_TAIL_CHASE,
        branchIntensity: Float = DEFAULT_BRANCH_INTENSITY,
        intensity: Float = DEFAULT_INTENSITY,
        coreColor: ShaderUniformValue.Vec3 = DEFAULT_CORE_COLOR,
        mainColor: ShaderUniformValue.Vec3 = DEFAULT_MAIN_COLOR,
        deepColor: ShaderUniformValue.Vec3 = DEFAULT_DEEP_COLOR,
        layer: ShaderEffectLayer = ShaderEffectLayer.AboveParticles,
        renderOrder: Int = DEFAULT_RENDER_ORDER,
    ): ShaderHandle {
        validateParams(
            facing, halfWidthWorld, halfHeightWorld, aspect,
            durationSeconds, seed, arcAmp, tailChase, branchIntensity, intensity,
        )

        val safeHalfWidth = halfWidthWorld.coerceAtLeast(4f)
        val safeHalfHeight = halfHeightWorld.coerceAtLeast(4f)
        val safeAspect = aspect.coerceAtLeast(1f)
        val safeDuration = durationSeconds.coerceAtLeast(0.05f)
        val safeArcAmp = arcAmp.coerceIn(0f, 0.9f)
        val safeTailChase = tailChase.coerceIn(0f, 1f)
        val safeBranch = branchIntensity.coerceAtLeast(0f)
        val safeIntensity = intensity.coerceAtLeast(0f)
        val radius = hypot(safeHalfWidth, safeHalfHeight).coerceAtLeast(4f)

        val runtime = CombatShaderRuntime.ensure(engine)
        return runtime.sink.upsert(
            spec = BASE_SPEC.copy(
                geometry = ShaderGeometrySpec.OrientedQuad(safeHalfWidth, safeHalfHeight),
                layer = layer,
                lifetimeSeconds = safeDuration,
                staleAfterSeconds = STALE_AFTER_SECONDS,
                renderRadius = radius,
            ),
            instanceId = instanceId,
            center = Vector2f(center),
            facing = facing,
            uniforms = buildUniforms(
                safeDuration, safeAspect, seed, safeArcAmp, safeTailChase,
                safeBranch, safeIntensity, coreColor, mainColor, deepColor,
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

    private fun validateParams(
        facing: Float,
        halfWidthWorld: Float,
        halfHeightWorld: Float,
        aspect: Float,
        durationSeconds: Float,
        seed: Float,
        arcAmp: Float,
        tailChase: Float,
        branchIntensity: Float,
        intensity: Float,
    ) {
        require(facing.isFinite()) { "Flowing lightning arc facing must be finite: $facing" }
        require(halfWidthWorld.isFinite()) { "Flowing lightning arc halfWidthWorld must be finite: $halfWidthWorld" }
        require(halfHeightWorld.isFinite()) { "Flowing lightning arc halfHeightWorld must be finite: $halfHeightWorld" }
        require(aspect.isFinite()) { "Flowing lightning arc aspect must be finite: $aspect" }
        require(durationSeconds.isFinite()) { "Flowing lightning arc durationSeconds must be finite: $durationSeconds" }
        require(seed.isFinite()) { "Flowing lightning arc seed must be finite: $seed" }
        require(arcAmp.isFinite()) { "Flowing lightning arc arcAmp must be finite: $arcAmp" }
        require(tailChase.isFinite()) { "Flowing lightning arc tailChase must be finite: $tailChase" }
        require(branchIntensity.isFinite()) { "Flowing lightning arc branchIntensity must be finite: $branchIntensity" }
        require(intensity.isFinite()) { "Flowing lightning arc intensity must be finite: $intensity" }
    }

    private fun buildUniforms(
        duration: Float,
        aspect: Float,
        seed: Float,
        arcAmp: Float,
        tailChase: Float,
        branchIntensity: Float,
        intensity: Float,
        coreColor: ShaderUniformValue.Vec3,
        mainColor: ShaderUniformValue.Vec3,
        deepColor: ShaderUniformValue.Vec3,
    ): ShaderUniformSet = ShaderUniformSet(
        UNIFORMS,
        mapOf(
            "duration" to ShaderUniformValue.FloatValue(duration),
            "aspect" to ShaderUniformValue.FloatValue(aspect),
            "seed" to ShaderUniformValue.FloatValue(seed),
            "arcAmp" to ShaderUniformValue.FloatValue(arcAmp),
            "tailChase" to ShaderUniformValue.FloatValue(tailChase),
            "branchIntensity" to ShaderUniformValue.FloatValue(branchIntensity),
            "intensity" to ShaderUniformValue.FloatValue(intensity),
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
        uniform float u_seed;
        uniform float u_arcAmp;
        uniform float u_tailChase;
        uniform float u_branchIntensity;
        uniform float u_intensity;
        uniform vec3 u_coreColor;
        uniform vec3 u_mainColor;
        uniform vec3 u_deepColor;

        varying vec2 v_uv;

        float flam_sq(float v) {
          return v * v;
        }

        float flam_hash1(float n) {
          return fract(sin(n * 127.1 + 311.7) * 43758.5453);
        }

        float flam_hash2(vec2 p) {
          p = fract(p * vec2(127.1, 311.7));
          p += dot(p, p + 34.23);
          return fract(p.x * p.y);
        }

        float flam_vnoise(vec2 p) {
          vec2 i = floor(p);
          vec2 f = fract(p);
          vec2 u = f * f * (3.0 - 2.0 * f);
          float a = flam_hash2(i);
          float b = flam_hash2(i + vec2(1.0, 0.0));
          float c = flam_hash2(i + vec2(0.0, 1.0));
          float d = flam_hash2(i + vec2(1.0, 1.0));
          return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        float flam_jagged1D(float x, float seed) {
          float i = floor(x);
          float f = fract(x);
          float a = flam_hash1(i + seed * 17.3) * 2.0 - 1.0;
          float b = flam_hash1(i + 1.0 + seed * 17.3) * 2.0 - 1.0;
          return mix(a, b, f);
        }

        float flam_pathOffset(float s, float seed, float arcAmp) {
          float sc = clamp(s, 0.0, 1.0);
          float pin = pow(max(sin(sc * 3.1415926), 0.0001), 0.85);
          float bow = flam_jagged1D(sc * 3.4 + seed * 1.13, seed + 1.1) * 0.48;
          float mid = flam_jagged1D(sc * 10.5 + seed * 2.71, seed + 5.7) * 0.36;
          float fine = flam_jagged1D(sc * 26.0 + seed * 4.37, seed + 13.3) * 0.18;
          return (bow + mid + fine) * arcAmp * pin;
        }

        float flam_sparkStar(vec2 d, float radius, float asp) {
          vec2 q = vec2(d.x * asp, d.y);
          float r = length(q);
          float safeR = max(radius, 0.01);
          float core = exp(-flam_sq(r / (safeR * 0.36))) * 1.25;
          float halo = exp(-flam_sq(r / (safeR * 1.15))) * 0.46;
          float crossA = exp(-flam_sq(q.y / (safeR * 0.14))) * exp(-flam_sq(q.x / (safeR * 1.45)));
          float crossB = exp(-flam_sq(q.x / (safeR * 0.14))) * exp(-flam_sq(q.y / (safeR * 1.45)));
          vec2 qr = vec2(q.x * 0.7071 - q.y * 0.7071, q.x * 0.7071 + q.y * 0.7071);
          float diagA = exp(-flam_sq(qr.y / (safeR * 0.12))) * exp(-flam_sq(qr.x / (safeR * 1.05)));
          float diagB = exp(-flam_sq(qr.x / (safeR * 0.12))) * exp(-flam_sq(qr.y / (safeR * 1.05)));
          return core + halo + (crossA + crossB) * 0.72 + (diagA + diagB) * 0.44;
        }

        void main() {
          float asp = max(u_aspect, 1.0);
          float s = (v_uv.x - 0.045) / 0.91;
          float y = (v_uv.y - 0.5) * 2.0;
          float p = clamp(u_time / max(u_duration, 0.05), 0.0, 1.0);

          float chase = clamp(u_tailChase, 0.0, 1.0);
          float arriveP = mix(0.28, 0.54, chase);
          float headS = smoothstep(0.0, arriveP, p);
          float tailS = mix(-0.20, smoothstep(0.14, 0.96, p) * 1.08, chase);
          float headMask = 1.0 - smoothstep(headS - 0.025, headS + 0.035, s);
          float tailMask = (chase > 0.001) ? smoothstep(tailS - 0.14, tailS + 0.05, s) : 1.0;
          float tailTaper = (chase > 0.001) ? mix(0.32, 1.0, smoothstep(tailS - 0.04, tailS + 0.22, s)) : 1.0;
          float spanMask = smoothstep(-0.025, 0.015, s) * (1.0 - smoothstep(0.985, 1.025, s));
          float endFade = (chase > 0.001) ? (1.0 - smoothstep(0.90, 1.0, p)) : (1.0 - smoothstep(0.56, 1.0, p));
          float activeMask = spanMask * headMask * tailMask * endFade;

          float amp = clamp(u_arcAmp, 0.0, 0.9);
          float eps = 0.004;
          float scaleX = max(asp * 0.91, 0.5);

          // Main deterministic lightning path with normal-width correction
          float y0 = flam_pathOffset(s, u_seed, amp);
          float yP = flam_pathOffset(s + eps, u_seed, amp);
          float yM = flam_pathOffset(s - eps, u_seed, amp);
          float dyDx = (yP - yM) / (2.0 * eps * scaleX);
          float normFix = inversesqrt(1.0 + dyDx * dyDx);
          float dMain = abs(y - y0) * normFix;

          float flicker = 0.85 + 0.15 * sin(u_time * 52.0 + u_seed * 6.3 + s * 14.0);
          float headBoost = 1.0 + 0.55 * exp(-flam_sq((s - headS) / 0.09)) * (1.0 - smoothstep(arriveP * 0.85, arriveP + 0.12, p));
          float wMain = (0.024 + 0.010 * flicker) * tailTaper;

          float mainCore = exp(-flam_sq(dMain / max(wMain * 0.54, 0.005))) * 1.58 * headBoost;
          float mainBody = exp(-flam_sq(dMain / max(wMain * 1.65, 0.013))) * 0.96 * headBoost;
          float mainHalo = exp(-flam_sq(dMain / max(wMain * 5.2, 0.045))) * 0.42;

          // Intertwined secondary arc
          float ySec = flam_pathOffset(s, u_seed + 31.7, amp * 1.18);
          float ySecP = flam_pathOffset(s + eps, u_seed + 31.7, amp * 1.18);
          float ySecM = flam_pathOffset(s - eps, u_seed + 31.7, amp * 1.18);
          float dySecDx = (ySecP - ySecM) / (2.0 * eps * scaleX);
          float dSec = abs(y - ySec) * inversesqrt(1.0 + dySecDx * dySecDx);
          float wSec = 0.017 * tailTaper;
          float secCore = exp(-flam_sq(dSec / max(wSec * 0.55, 0.004))) * 0.72;
          float secBody = exp(-flam_sq(dSec / max(wSec * 1.85, 0.012))) * 0.56;

          // Directional charge packets racing along main arc
          float pktS1 = fract(p * 1.65 + 0.08);
          float pktS2 = fract(p * 1.65 + 0.58);
          float dPkt1 = length(vec2((s - pktS1) * asp * 0.45, (y - y0) * 1.6));
          float dPkt2 = length(vec2((s - pktS2) * asp * 0.45, (y - y0) * 1.6));
          float pktVis1 = smoothstep(tailS - 0.04, tailS + 0.06, pktS1) * (1.0 - smoothstep(headS - 0.04, headS + 0.04, pktS1));
          float pktVis2 = smoothstep(tailS - 0.04, tailS + 0.06, pktS2) * (1.0 - smoothstep(headS - 0.04, headS + 0.04, pktS2));
          float packetGlow = (exp(-flam_sq(dPkt1 / 0.14)) * pktVis1 + exp(-flam_sq(dPkt2 / 0.12)) * pktVis2) * 0.85 * endFade;

          // Four deterministic fork branches ignited as leader passes and extinguished by tail chase
          vec3 branchCol = vec3(0.0);
          float bGain = max(u_branchIntensity, 0.0);
          if (bGain > 0.001) {
            for (int i = 0; i < 4; i++) {
              float fi = float(i);
              float hA = flam_hash1(u_seed * 13.7 + fi * 19.3 + 1.9);
              float hB = flam_hash1(u_seed * 29.1 + fi * 37.7 + 4.3);
              float hC = flam_hash1(u_seed * 41.3 + fi * 53.1 + 8.7);

              float sAnchor = 0.16 + fi * 0.19 + (hA - 0.5) * 0.09;
              float bLen = mix(0.15, 0.28, hB);
              float bProg = (s - sAnchor) / max(bLen, 0.05);
              if (bProg >= -0.02 && bProg <= 1.04) {
                float dirSign = (mod(fi + floor(hC * 2.0), 2.0) < 0.5) ? 1.0 : -1.0;
                float bSlope = dirSign * mix(0.24, 0.46, hC);
                float baseAnchorY = flam_pathOffset(sAnchor, u_seed, amp);
                float bJagged = flam_jagged1D(bProg * 7.5 + fi * 4.1 + u_seed * 2.3, u_seed + 61.0 + fi * 9.7) * 0.11 * smoothstep(0.0, 0.35, bProg);
                float bY = baseAnchorY + bSlope * bProg + bJagged;

                float bSlopeWorld = bSlope / max(bLen * scaleX, 0.15);
                float dBranch = abs(y - bY) * inversesqrt(1.0 + bSlopeWorld * bSlopeWorld);
                float tipTaper = 1.0 - smoothstep(0.25, 1.0, bProg);
                float bHead = 1.0 - smoothstep(headS - 0.015, headS + 0.03, s);
                float bTail = (chase > 0.001) ? smoothstep(tailS - 0.10, tailS + 0.07, s) : 1.0;
                float bSpan = smoothstep(0.0, 0.06, bProg) * (1.0 - smoothstep(0.86, 1.0, bProg));
                float bEnv = bSpan * bHead * bTail * endFade * mix(0.65, 1.0, hA);
                float wB = mix(0.006, 0.016, tipTaper) * tailTaper;

                float bCore = exp(-flam_sq(dBranch / max(wB * 0.56, 0.004))) * 0.92;
                float bHalo = exp(-flam_sq(dBranch / max(wB * 2.1, 0.012))) * 0.48;
                branchCol += (u_mainColor * (bHalo + bCore * 0.55) + u_coreColor * (bCore * 0.85)) * bEnv;
              }
            }
          }

          // Ionized cold mist softly wrapping the arc channel
          float mistNoise1 = flam_vnoise(vec2(s * 6.5 - u_time * 3.8 + u_seed * 3.1, y * 2.6 + u_seed * 1.7));
          float mistNoise2 = flam_vnoise(vec2(s * 12.0 - u_time * 5.6 + mistNoise1 * 1.1, y * 4.8 - mistNoise1 * 0.8));
          float mistField = smoothstep(0.28, 0.84, mistNoise1 * 0.56 + mistNoise2 * 0.44);
          float mistBand = exp(-flam_sq(dMain / 0.24)) * mistField * activeMask * 0.44;

          // Sharp breakdown sparks at muzzle origin, leader tip, and target impact
          float muzzleVis = (chase > 0.001) ? (smoothstep(0.0, 0.06, p) * (1.0 - smoothstep(0.18, 0.44, p))) : (smoothstep(0.0, 0.05, p) * endFade);
          float muzzleSpark = flam_sparkStar(vec2(s, y), 0.14, scaleX) * muzzleVis * 0.85;

          float leaderVis = smoothstep(0.0, 0.05, p) * (1.0 - smoothstep(arriveP * 0.88, arriveP + 0.08, p));
          float leaderY = flam_pathOffset(headS, u_seed, amp);
          float leaderSpark = flam_sparkStar(vec2(s - headS, y - leaderY), 0.16, scaleX) * leaderVis * 1.18;

          float impactVis = smoothstep(arriveP * 0.88, arriveP + 0.03, p) * (1.0 - smoothstep(arriveP + 0.22, 1.0, p));
          float impactSpark = flam_sparkStar(vec2(s - 1.0, y), 0.21, scaleX) * impactVis * 1.28;

          vec3 arcCol = (u_deepColor * (mainHalo * 0.82 + secBody * 0.45)
                       + u_mainColor * (mainBody * 0.94 + mainHalo * 0.52 + secBody * 0.86 + packetGlow * 0.72)
                       + u_coreColor * (mainCore + secCore * 0.82 + packetGlow * 0.95)) * activeMask;

          vec3 mistCol = u_deepColor * (mistBand * 0.92) + u_mainColor * (mistBand * 0.56);

          vec3 sparkCol = u_mainColor * ((muzzleSpark + leaderSpark + impactSpark) * 0.72)
                        + u_coreColor * ((muzzleSpark + leaderSpark + impactSpark) * 0.96);

          vec3 hdr = arcCol + branchCol * bGain + mistCol + sparkCol;

          float ex = smoothstep(0.0, 0.025, v_uv.x) * (1.0 - smoothstep(0.975, 1.0, v_uv.x));
          float ey = smoothstep(0.0, 0.07, v_uv.y) * (1.0 - smoothstep(0.93, 1.0, v_uv.y));
          vec3 c = max(hdr, vec3(0.0)) * max(u_intensity, 0.0) * ex * ey;
          vec3 target = clamp(c / (vec3(1.0) + c * 0.26), 0.0, 1.0);

          float alpha = max(target.r, max(target.g, target.b));
          vec3 outRgb = (alpha > 0.0005) ? clamp(target / alpha, 0.0, 1.0) : vec3(0.0);
          gl_FragColor = vec4(outRgb, alpha);
        }
    """
}
