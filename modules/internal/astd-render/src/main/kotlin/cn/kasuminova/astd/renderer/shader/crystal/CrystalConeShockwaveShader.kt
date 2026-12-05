package cn.kasuminova.astd.renderer.shader.crystal

import cn.kasuminova.astd.impl.render.ShaderCompatibility
import cn.kasuminova.astd.renderer.shader.base.ShaderBlendMode
import cn.kasuminova.astd.renderer.shader.base.ShaderEffectKey
import cn.kasuminova.astd.renderer.shader.base.ShaderEffectLayer
import cn.kasuminova.astd.renderer.shader.base.ShaderEffectSpec
import cn.kasuminova.astd.renderer.shader.base.ShaderGeometrySpec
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

object CrystalConeShockwaveShader {

    const val DEFAULT_DURATION_SECONDS = 0.65f
    const val DEFAULT_INTENSITY = 0.98f
    const val DEFAULT_RENDER_ORDER = 228

    val DEFAULT_CORE_COLOR = ShaderUniformValue.Vec3(0.94f, 0.99f, 1.0f)
    val DEFAULT_MAIN_COLOR = ShaderUniformValue.Vec3(0.42f, 0.89f, 1.0f)
    val DEFAULT_DEEP_COLOR = ShaderUniformValue.Vec3(0.14f, 0.56f, 0.94f)

    private const val EFFECT_ID = "astd_hy_cone_shockwave"
    private const val PROGRAM_ID = "astd_hy_cone_shockwave_program"
    private const val ORIGIN_UV_OFFSET = 0.68f
    private const val MAX_UV_REACH = 1.52f

    private val UNIFORMS = ShaderUniformSchema(
        listOf(
            ShaderUniformDefinition("duration", ShaderUniformType.Float),
            ShaderUniformDefinition("halfAngleRad", ShaderUniformType.Float),
            ShaderUniformDefinition("shardBoost", ShaderUniformType.Float),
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
        geometry = ShaderGeometrySpec.OrientedQuad(halfWidthWorld = 240f, halfHeightWorld = 240f),
        material = ShaderMaterialSpec(ShaderBlendMode.Additive),
        uniformSchema = UNIFORMS,
        layer = ShaderEffectLayer.AboveParticles,
        lifetimeSeconds = DEFAULT_DURATION_SECONDS,
        staleAfterSeconds = DEFAULT_DURATION_SECONDS,
        renderRadius = 340f,
    )

    fun emit(
        engine: CombatEngineAPI,
        origin: Vector2f,
        facingDeg: Float,
        length: Float,
        coneHalfAngleDeg: Float = 35f,
        durationSeconds: Float = DEFAULT_DURATION_SECONDS,
        shardBoost: Float = 1.0f,
        intensity: Float = DEFAULT_INTENSITY,
        coreColor: ShaderUniformValue.Vec3 = DEFAULT_CORE_COLOR,
        mainColor: ShaderUniformValue.Vec3 = DEFAULT_MAIN_COLOR,
        deepColor: ShaderUniformValue.Vec3 = DEFAULT_DEEP_COLOR,
        renderOrder: Int = DEFAULT_RENDER_ORDER,
    ) {
        require(facingDeg.isFinite()) { "Cone shockwave facingDeg must be finite: $facingDeg" }
        require(length.isFinite()) { "Cone shockwave length must be finite: $length" }
        require(coneHalfAngleDeg.isFinite()) { "Cone shockwave coneHalfAngleDeg must be finite: $coneHalfAngleDeg" }
        require(durationSeconds.isFinite()) { "Cone shockwave durationSeconds must be finite: $durationSeconds" }
        require(shardBoost.isFinite()) { "Cone shockwave shardBoost must be finite: $shardBoost" }
        require(intensity.isFinite()) { "Cone shockwave intensity must be finite: $intensity" }

        val safeLength = length.coerceAtLeast(32f)
        val safeDuration = durationSeconds.coerceAtLeast(0.15f)
        val safeHalfAngleRad = Math.toRadians(coneHalfAngleDeg.coerceIn(10f, 75f).toDouble()).toFloat()
        val safeShardBoost = shardBoost.coerceAtLeast(0f)
        val safeIntensity = intensity.coerceAtLeast(0f)

        val halfExtent = safeLength / MAX_UV_REACH
        val rad = Math.toRadians(facingDeg.toDouble())
        val center = Vector2f(
            origin.x + cos(rad).toFloat() * halfExtent * ORIGIN_UV_OFFSET,
            origin.y + sin(rad).toFloat() * halfExtent * ORIGIN_UV_OFFSET,
        )
        val radius = hypot(halfExtent, halfExtent).coerceAtLeast(32f)

        val runtime = CombatShaderRuntime.ensure(engine)
        runtime.sink.emit(
            spec = BASE_SPEC.copy(
                geometry = ShaderGeometrySpec.OrientedQuad(halfExtent, halfExtent),
                lifetimeSeconds = safeDuration,
                staleAfterSeconds = safeDuration,
                renderRadius = radius,
            ),
            center = center,
            facing = facingDeg,
            uniforms = ShaderUniformSet(
                UNIFORMS,
                mapOf(
                    "duration" to ShaderUniformValue.FloatValue(safeDuration),
                    "halfAngleRad" to ShaderUniformValue.FloatValue(safeHalfAngleRad),
                    "shardBoost" to ShaderUniformValue.FloatValue(safeShardBoost),
                    "intensity" to ShaderUniformValue.FloatValue(safeIntensity),
                    "coreColor" to coreColor,
                    "mainColor" to mainColor,
                    "deepColor" to deepColor,
                ),
            ),
            renderOrder = renderOrder,
        )
    }

    // NOTE: GLSL comments must be ASCII only for Starsector OpenGL lexer compatibility.
    private const val FRAGMENT_SHADER_SOURCE = """
        uniform float u_time;
        uniform float u_duration;
        uniform float u_halfAngleRad;
        uniform float u_shardBoost;
        uniform float u_intensity;
        uniform vec3 u_coreColor;
        uniform vec3 u_mainColor;
        uniform vec3 u_deepColor;

        varying vec2 v_uv;

        float csw_sq(float v) {
          return v * v;
        }

        vec2 csw_rot2(vec2 p, float a) {
          float c = cos(a);
          float s = sin(a);
          return vec2(p.x * c - p.y * s, p.x * s + p.y * c);
        }

        float csw_hash(vec2 p) {
          p = fract(p * vec2(127.1, 311.7));
          p += dot(p, p + 34.23);
          return fract(p.x * p.y);
        }

        float csw_vnoise(vec2 p) {
          vec2 i = floor(p);
          vec2 f = fract(p);
          vec2 u = f * f * (3.0 - 2.0 * f);
          float a = csw_hash(i);
          float b = csw_hash(i + vec2(1.0, 0.0));
          float c = csw_hash(i + vec2(0.0, 1.0));
          float d = csw_hash(i + vec2(1.0, 1.0));
          return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        float csw_triDist(vec2 q, float lenSz, float widSz) {
          float ay = abs(q.y);
          float dBack = -lenSz * 0.70 - q.x;
          vec2 n = normalize(vec2(widSz, 1.70 * lenSz));
          float dSlope = dot(vec2(q.x - lenSz, ay), n);
          return max(dBack, dSlope);
        }

        float csw_diamondDist(vec2 q, float lenSz, float widSz) {
          vec2 n = normalize(vec2(widSz, lenSz));
          return dot(abs(q) - vec2(lenSz, 0.0), n);
        }

        vec3 evalConeKineticBase(vec2 lp, float prog, float halfAng, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          float r = length(lp);
          float ang = (r > 0.0001) ? atan(lp.y, lp.x) : 0.0;
          float maxReach = 1.52;

          // 11 irregular staggered high-speed kinetic piercing spikes (no hard cone outline)
          vec3 spikeAcc = vec3(0.0);
          for (int i = 0; i < 11; i++) {
            float fi = float(i);
            float h1 = csw_hash(vec2(fi, 1.37));
            float h2 = csw_hash(vec2(fi, 7.91));
            float h3 = csw_hash(vec2(fi, 19.43));

            float fracIdx = (fi + 0.5) / 11.0 * 2.0 - 1.0;
            float rayAng = (fracIdx + (h1 - 0.5) * 0.16) * halfAng * 0.96;
            float centerWeight = 1.0 - 0.34 * abs(fracIdx);
            float targetLen = maxReach * mix(0.46, 0.96, h2) * centerWeight;
            float rayProg = clamp(prog / mix(0.32, 0.56, h3), 0.0, 1.0);
            float curLen = targetLen * (1.0 - pow(max(1.0 - rayProg, 0.0001), 2.8));

            vec2 uDir = vec2(cos(rayAng), sin(rayAng));
            vec2 vDir = vec2(-uDir.y, uDir.x);
            float along = dot(lp, uDir);
            float across = dot(lp, vDir);

            float tAlong = clamp(along / max(curLen, 0.05), 0.0, 1.0);
            float width = mix(0.012, 0.026, h3) * mix(1.25, 0.18, tAlong);
            float line = exp(-csw_sq(across / max(width, 0.004)))
                       * smoothstep(-0.02, 0.04, along)
                       * (1.0 - smoothstep(curLen * 0.65, curLen + 0.04, along));
            float env = smoothstep(0.0, 0.06, prog) * (1.0 - smoothstep(0.30 + h2 * 0.25, 0.74 + h3 * 0.20, prog));

            spikeAcc += (deepColor * line * 0.35 + mainColor * line * 0.85 + coreColor * line * (0.48 + 0.45 * (1.0 - tAlong))) * env * mix(0.58, 1.0, h1);
          }

          // 3 delicate air-compression pressure arcs with soft angular feathering & subtle perturbation
          vec3 waveAcc = vec3(0.0);
          for (int j = 0; j < 3; j++) {
            float fj = float(j);
            float delay = fj * 0.075;
            float wProg = clamp((prog - delay) / (0.72 - delay * 0.4), 0.0, 1.0);
            float wEnv = smoothstep(delay, delay + 0.08, prog) * (1.0 - smoothstep(0.46 + fj * 0.10, 0.86 + fj * 0.05, prog));
            float waveR = mix(0.08, maxReach * (0.94 - fj * 0.14), pow(max(wProg, 0.0001), 0.56));
            float perturb = (sin(ang * 7.0 + fj * 2.1) * 0.016 + cos(ang * 13.0 - fj * 1.4) * 0.009) * smoothstep(0.1, 0.5, wProg);
            float dist = r - (waveR + perturb);

            float angSoft = exp(-pow(max(abs(ang) / max(halfAng * 0.92, 0.12), 0.0001), 2.4))
                          * (1.0 - smoothstep(halfAng * 0.72, halfAng * 1.24, abs(ang)));
            float arcLine = exp(-csw_sq(dist / (0.014 + fj * 0.004))) * angSoft * wEnv * (0.72 - fj * 0.14);
            float arcGlow = exp(-csw_sq(dist / (0.054 + fj * 0.010))) * angSoft * wEnv * (0.30 - fj * 0.06);

            waveAcc += deepColor * (arcGlow * 0.75) + mainColor * (arcLine * 0.86 + arcGlow * 0.55) + coreColor * (arcLine * 0.48);
          }

          // White-hot piercing apex core at impact origin
          float coreEnv = smoothstep(0.0, 0.04, prog) * (1.0 - smoothstep(0.24, 0.62, prog));
          float apexCore = exp(-csw_sq(r / mix(0.05, 0.11, clamp(prog * 2.2, 0.0, 1.0)))) * coreEnv * 1.45;
          float apexHalo = exp(-csw_sq(r / 0.22)) * coreEnv * 0.55;
          float apexCross = (exp(-csw_sq(lp.y / 0.015)) * exp(-csw_sq(lp.x / 0.24))
                          + exp(-csw_sq(lp.x / 0.014)) * exp(-csw_sq(lp.y / 0.18))) * coreEnv * 0.72;

          vec3 apexCol = deepColor * (apexHalo * 0.70)
                       + mainColor * (apexHalo * 0.62 + apexCross * 0.78)
                       + coreColor * (apexCore + apexCross * 0.68);

          return spikeAcc + waveAcc + apexCol;
        }

        vec3 evalConeShatter(vec2 lp, float prog, float halfAng, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          float r = length(lp);
          float ang = (r > 0.0001) ? atan(lp.y, lp.x) : 0.0;
          float maxReach = 1.52;

          // Progressive expanding cryo frost mist cloud at origin + forward mist plume
          float cloudGrow = smoothstep(0.0, 0.36, prog);
          float cloudEnv = smoothstep(0.02, 0.26, prog) * (1.0 - smoothstep(0.58, 1.0, prog));
          float cloudR = mix(0.10, 0.25, cloudGrow);
          float n1 = csw_vnoise(lp * 5.2 - vec2(prog * 2.4, 0.0));
          float n2 = csw_vnoise(lp * 9.5 - vec2(prog * 3.8, n1 * 1.1) + 3.2);
          float mistField = smoothstep(0.24, 0.82, n1 * 0.56 + n2 * 0.44);

          float originCloud = exp(-pow(max(r / max(cloudR, 0.06), 0.0001), 1.80)) * mistField * cloudEnv * 0.68;
          float plumeAng = exp(-pow(max(abs(ang) / max(halfAng * 0.90, 0.12), 0.0001), 2.2));
          float plumeGrow = mix(0.18, maxReach * 0.76, smoothstep(0.0, 0.42, prog));
          float forwardPlume = smoothstep(-0.02, 0.14, lp.x)
                             * exp(-pow(max(r / max(plumeGrow, 0.12), 0.0001), 1.75))
                             * plumeAng * mistField * cloudEnv * 0.56;

          vec3 mistCol = deepColor * ((originCloud + forwardPlume) * 0.92)
                       + mainColor * ((originCloud + forwardPlume) * 0.62)
                       + coreColor * ((originCloud + forwardPlume) * n2 * 0.24);

          // 28 high-contrast tumbling sharp tri/diamond ice shards spraying past pressure arcs
          vec3 shardAcc = vec3(0.0);
          for (int i = 0; i < 28; i++) {
            float fi = float(i);
            float h1 = csw_hash(vec2(fi, 2.31));
            float h2 = csw_hash(vec2(fi, 8.77));
            float h3 = csw_hash(vec2(fi, 17.53));
            float h4 = csw_hash(vec2(fi, 31.19));

            float shAng = (h1 * 2.0 - 1.0) * halfAng * 1.04;
            float shReach = maxReach * mix(0.32, 1.04, pow(max(h2, 0.0001), 0.75));
            float shProg = clamp(prog / mix(0.55, 0.96, h3), 0.0, 1.0);
            float dist = mix(0.04, shReach, 1.0 - pow(max(1.0 - shProg, 0.0001), 2.3));
            vec2 pos = vec2(cos(shAng), sin(shAng)) * dist;
            vec2 rel = lp - pos;

            float spin = shAng + (h4 - 0.5) * 2.0 * (1.2 + prog * 6.5);
            vec2 q = csw_rot2(rel, -spin);
            float lenSz = mix(0.016, 0.056, pow(max(h4, 0.0001), 1.4));
            float widSz = lenSz * mix(0.30, 0.48, h3);
            float sd = (h1 > 0.45) ? csw_triDist(q, lenSz, widSz) : csw_diamondDist(q, lenSz, widSz);

            float fill = (1.0 - smoothstep(-0.002, 0.0035, sd)) * 0.62;
            float rim = exp(-csw_sq(sd / 0.0035));
            float env = smoothstep(0.0, 0.07, prog) * (1.0 - smoothstep(0.56 + h3 * 0.20, 0.96, prog));

            shardAcc += (deepColor * fill * 0.55 + mainColor * (fill * 0.80 + rim * 0.94) + coreColor * rim * 0.75) * env * mix(0.55, 1.0, h2);
          }

          // 18 scattered fine ice-dust glints
          vec3 dustAcc = vec3(0.0);
          for (int k = 0; k < 18; k++) {
            float fk = float(k);
            float h1 = csw_hash(vec2(fk, 5.13));
            float h2 = csw_hash(vec2(fk, 13.71));
            float h3 = csw_hash(vec2(fk, 29.03));

            float dAng = (h1 * 2.0 - 1.0) * halfAng * 1.12;
            float dDist = mix(0.08, maxReach * mix(0.40, 1.02, h2), 1.0 - pow(max(1.0 - prog, 0.0001), 1.9));
            vec2 rel = lp - vec2(cos(dAng), sin(dAng)) * dDist;
            float spark = exp(-(abs(rel.x) / 0.014 + abs(rel.y) / 0.014));
            float env = smoothstep(0.03, 0.14, prog) * (1.0 - smoothstep(0.60, 0.98, prog));
            float twinkle = 0.58 + 0.42 * sin(prog * 24.0 + fk * 4.1);
            dustAcc += (mainColor * 0.70 + coreColor * 1.10) * spark * env * twinkle * mix(0.48, 1.0, h3);
          }

          return mistCol + shardAcc * 0.96 + dustAcc * 0.72;
        }

        void main() {
          vec2 p = v_uv * 2.0 - 1.0;
          vec2 lp = p - vec2(-0.68, 0.0);
          float prog = clamp(u_time / max(u_duration, 0.05), 0.0, 1.0);
          float halfAng = clamp(u_halfAngleRad, 0.18, 1.32);

          vec3 hdr = evalConeKineticBase(lp, prog, halfAng, u_coreColor, u_mainColor, u_deepColor)
                   + evalConeShatter(lp, prog, halfAng, u_coreColor, u_mainColor, u_deepColor) * max(u_shardBoost, 0.0);

          float ex = smoothstep(0.0, 0.035, v_uv.x) * (1.0 - smoothstep(0.960, 1.0, v_uv.x));
          float ey = smoothstep(0.0, 0.035, v_uv.y) * (1.0 - smoothstep(0.965, 1.0, v_uv.y));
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
