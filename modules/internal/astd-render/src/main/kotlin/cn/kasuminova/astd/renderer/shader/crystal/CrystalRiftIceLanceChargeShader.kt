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

object CrystalRiftIceLanceChargeShader {

    const val DEFAULT_HALF_WIDTH = 185f
    const val DEFAULT_HALF_HEIGHT = 92.5f
    const val DEFAULT_INTENSITY = 0.98f
    const val DEFAULT_RENDER_ORDER = 230

    val DEFAULT_CORE_COLOR = ShaderUniformValue.Vec3(0.94f, 0.99f, 1.0f)
    val DEFAULT_MAIN_COLOR = ShaderUniformValue.Vec3(0.42f, 0.89f, 1.0f)
    val DEFAULT_DEEP_COLOR = ShaderUniformValue.Vec3(0.14f, 0.56f, 0.94f)

    private const val EFFECT_ID = "astd_hy_rift_ice_lance_charge"
    private const val PROGRAM_ID = "astd_hy_rift_ice_lance_charge_program"
    private const val STALE_AFTER_SECONDS = 0.16f
    private const val MUZZLE_CENTER_OFFSET_MULT = 0.52f

    private val UNIFORMS = ShaderUniformSchema(
        listOf(
            ShaderUniformDefinition("aspect", ShaderUniformType.Float),
            ShaderUniformDefinition("charge", ShaderUniformType.Float),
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
        geometry = ShaderGeometrySpec.OrientedQuad(DEFAULT_HALF_WIDTH, DEFAULT_HALF_HEIGHT),
        material = ShaderMaterialSpec(ShaderBlendMode.Additive),
        uniformSchema = UNIFORMS,
        layer = ShaderEffectLayer.AboveParticles,
        lifetimeSeconds = 1f,
        staleAfterSeconds = STALE_AFTER_SECONDS,
        renderRadius = 207f,
    )

    fun upsert(
        engine: CombatEngineAPI,
        instanceId: String,
        muzzle: Vector2f,
        facingDeg: Float,
        chargeLevel: Float,
        halfWidthWorld: Float = DEFAULT_HALF_WIDTH,
        halfHeightWorld: Float = DEFAULT_HALF_HEIGHT,
        intensity: Float = DEFAULT_INTENSITY,
        coreColor: ShaderUniformValue.Vec3 = DEFAULT_CORE_COLOR,
        mainColor: ShaderUniformValue.Vec3 = DEFAULT_MAIN_COLOR,
        deepColor: ShaderUniformValue.Vec3 = DEFAULT_DEEP_COLOR,
        renderOrder: Int = DEFAULT_RENDER_ORDER,
    ): ShaderHandle {
        require(facingDeg.isFinite()) { "Rift ice lance charge facingDeg must be finite: $facingDeg" }
        require(chargeLevel.isFinite()) { "Rift ice lance charge chargeLevel must be finite: $chargeLevel" }
        require(halfWidthWorld.isFinite()) { "Rift ice lance charge halfWidthWorld must be finite: $halfWidthWorld" }
        require(halfHeightWorld.isFinite()) { "Rift ice lance charge halfHeightWorld must be finite: $halfHeightWorld" }
        require(intensity.isFinite()) { "Rift ice lance charge intensity must be finite: $intensity" }

        val safeHalfWidth = halfWidthWorld.coerceAtLeast(32f)
        val safeHalfHeight = halfHeightWorld.coerceAtLeast(24f)
        val safeAspect = (safeHalfWidth / safeHalfHeight).coerceAtLeast(1f)
        val safeCharge = chargeLevel.coerceIn(0f, 1f)
        val safeIntensity = intensity.coerceAtLeast(0f)

        val rad = Math.toRadians(facingDeg.toDouble())
        val center = Vector2f(
            muzzle.x + cos(rad).toFloat() * safeHalfWidth * MUZZLE_CENTER_OFFSET_MULT,
            muzzle.y + sin(rad).toFloat() * safeHalfWidth * MUZZLE_CENTER_OFFSET_MULT,
        )
        val radius = hypot(safeHalfWidth, safeHalfHeight).coerceAtLeast(32f)

        val runtime = CombatShaderRuntime.ensure(engine)
        return runtime.sink.upsert(
            spec = BASE_SPEC.copy(
                geometry = ShaderGeometrySpec.OrientedQuad(safeHalfWidth, safeHalfHeight),
                renderRadius = radius,
            ),
            instanceId = instanceId,
            center = center,
            facing = facingDeg,
            uniforms = ShaderUniformSet(
                UNIFORMS,
                mapOf(
                    "aspect" to ShaderUniformValue.FloatValue(safeAspect),
                    "charge" to ShaderUniformValue.FloatValue(safeCharge),
                    "intensity" to ShaderUniformValue.FloatValue(safeIntensity),
                    "coreColor" to coreColor,
                    "mainColor" to mainColor,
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
        uniform float u_charge;
        uniform float u_intensity;
        uniform vec3 u_coreColor;
        uniform vec3 u_mainColor;
        uniform vec3 u_deepColor;

        varying vec2 v_uv;

        float rlc_sq(float v) {
          return v * v;
        }

        float rlc_hash(vec2 p) {
          p = fract(p * vec2(127.1, 311.7));
          p += dot(p, p + 34.23);
          return fract(p.x * p.y);
        }

        float rlc_vnoise(vec2 p) {
          vec2 i = floor(p);
          vec2 f = fract(p);
          vec2 u = f * f * (3.0 - 2.0 * f);
          float a = rlc_hash(i);
          float b = rlc_hash(i + vec2(1.0, 0.0));
          float c = rlc_hash(i + vec2(0.0, 1.0));
          float d = rlc_hash(i + vec2(1.0, 1.0));
          return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        float rlc_hexProj(float dx, float y, float tiltX, float r, float rot) {
          vec2 q = vec2(dx / max(tiltX, 0.001), y / max(r, 0.001));
          float c = cos(rot);
          float s = sin(rot);
          vec2 rq = vec2(q.x * c - q.y * s, q.x * s + q.y * c);
          vec2 a = abs(rq);
          return max(a.y, a.x * 0.8660254 + a.y * 0.5);
        }

        float rlc_hexAngle(float dx, float y, float tiltX, float r, float rot) {
          vec2 q = vec2(dx / max(tiltX, 0.001), y / max(r, 0.001));
          float c = cos(rot);
          float s = sin(rot);
          vec2 rq = vec2(q.x * c - q.y * s, q.x * s + q.y * c);
          return (length(rq) > 0.0001) ? atan(rq.y, rq.x) : 0.0;
        }

        vec3 evalChargeRails(vec2 uv, float t, float ease, float time, float asp, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          float wx = (uv.x - 0.24) * asp * 2.0;
          float y = (uv.y - 0.5) * 2.0;
          float ay = abs(y);
          float eps = 0.003;

          float lockStage = smoothstep(0.76, 1.0, t);
          float jitter = sin(time * 38.0) * 0.007 * lockStage;

          // Five-stage depth-staggered 3D hex crystal acceleration rail rings (pure ease rotation)
          vec3 ringAcc = vec3(0.0);
          float surgeX = mix(-0.15, 2.35, fract(time * 2.2));
          float surgeActive = smoothstep(0.55, 0.95, t);

          for (int i = 0; i < 5; i++) {
            float fi = float(i);
            float stageGate = smoothstep(fi * 0.13, fi * 0.13 + 0.24, t);
            if (stageGate <= 0.001) continue;

            float baseX = mix(0.14 + fi * 0.54, 0.08 + fi * 0.42, ease);
            float ringR = mix(0.66 - fi * 0.055, 0.36 - fi * 0.032, ease) + jitter * ((i == 0 || i == 2 || i == 4) ? 0.5 : -0.5);
            float tiltX = ringR * 0.30;
            float dx = wx - baseX;
            if (abs(dx) > ringR * 1.45) continue;

            float dirSign = (i == 0 || i == 2 || i == 4) ? 1.0 : -1.0;
            float rot = dirSign * (1.0 - ease) * (0.95 + fi * 0.14);

            float d0 = rlc_hexProj(dx, y, tiltX, ringR, rot) - 1.0;
            float gx = (rlc_hexProj(dx + eps, y, tiltX, ringR, rot) - rlc_hexProj(dx - eps, y, tiltX, ringR, rot)) / (2.0 * eps);
            float gy = (rlc_hexProj(dx, y + eps, tiltX, ringR, rot) - rlc_hexProj(dx, y - eps, tiltX, ringR, rot)) / (2.0 * eps);
            float safeGrad = max(length(vec2(gx, gy)), 0.5);
            float distW = abs(d0) / safeGrad;

            float ang = rlc_hexAngle(dx, y, tiltX, ringR, rot);
            float corner = pow(max(0.5 + 0.5 * cos(ang * 6.0), 0.0001), 7.5);
            float depthSide = mix(0.46, 1.18, smoothstep(-tiltX * 0.72, tiltX * 0.72, dx));
            float surgeBoost = 1.0 + 0.65 * surgeActive * exp(-rlc_sq((baseX - surgeX) / 0.28));

            float stroke = exp(-rlc_sq(distW / 0.015));
            float glow = exp(-rlc_sq(distW / 0.042)) * 0.42;

            vec3 rCol = deepColor * (glow * 0.72)
                      + mainColor * (stroke * 0.90 + glow * 0.58)
                      + coreColor * (stroke * (0.38 + 0.72 * corner));
            ringAcc += rCol * depthSide * stageGate * surgeBoost;
          }

          // Twin parallel magnetic acceleration rail beams
          float railY = mix(0.42, 0.25, ease);
          float railLen = mix(0.45, 2.05, ease);
          float railSpan = smoothstep(-0.08, 0.12, wx) * (1.0 - smoothstep(railLen * 0.78, railLen + 0.14, wx));
          float railLine = exp(-rlc_sq((ay - railY) / 0.015)) * railSpan * (0.45 + 0.75 * t);
          float railGlow = exp(-rlc_sq((ay - railY) / 0.048)) * railSpan * 0.34;
          float railPulse = 0.78 + 0.22 * sin(wx * 8.0 - time * 18.0);

          vec3 railCol = deepColor * (railGlow * 0.75)
                       + mainColor * (railLine * 0.88 * railPulse + railGlow * 0.55)
                       + coreColor * (railLine * 0.52 * railPulse);

          return ringAcc * 0.78 + railCol;
        }

        vec3 evalChargeMaterialize(vec2 uv, float t, float ease, float time, float asp, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          float wx = (uv.x - 0.24) * asp * 2.0;
          float y = (uv.y - 0.5) * 2.0;
          float ay = abs(y);

          // Monocrystal giant lance phantom materializing section by section (wireframe -> incandescent solid)
          float spearLen = mix(0.28, 2.18, ease);
          float localX = wx;
          float tipDist = spearLen - localX;
          float halfW = (tipDist < 0.78)
                      ? clamp(tipDist * 0.145, 0.0, 0.115)
                      : mix(0.115, 0.065, clamp((spearLen - 0.78 - localX) / 1.4, 0.0, 1.0));
          float barbT = clamp((spearLen - 0.55 - localX) / 0.65, 0.0, 1.0);
          float barbW = (localX < spearLen - 0.55 && localX > spearLen - 1.22)
                      ? mix(0.05, 0.20, smoothstep(0.0, 0.65, barbT)) * (1.0 - smoothstep(0.76, 1.0, barbT))
                      : 0.0;
          float spearW = max(halfW, barbW);
          float spearSpan = smoothstep(-0.04, 0.08, localX) * (1.0 - smoothstep(spearLen - 0.02, spearLen + 0.04, localX));

          float sd = ay - spearW;
          float wireEdge = exp(-rlc_sq(sd / 0.014)) * spearSpan * smoothstep(0.08, 0.35, t);
          float solidFill = (1.0 - smoothstep(-0.010, 0.014, sd)) * spearSpan * smoothstep(0.32, 0.92, t);
          float coreRidge = exp(-rlc_sq(ay / 0.022)) * spearSpan * smoothstep(0.45, 1.0, t) * 1.15;

          // Twin high-voltage jagged ice lightning arcs coiling along materializing lance
          float arcSpan = smoothstep(-0.06, 0.10, wx) * (1.0 - smoothstep(spearLen * 0.85, spearLen + 0.10, wx));
          float arcAmp = mix(0.16, 0.08, ease);
          float arcY1 = (sin(wx * 7.2 - time * 24.0) * 0.60 + sin(wx * 15.8 - time * 38.0 + 1.1) * 0.40) * arcAmp;
          float arcY2 = (-sin(wx * 7.8 - time * 26.0 + 0.9) * 0.58 + cos(wx * 14.5 - time * 35.0) * 0.42) * arcAmp;
          float arc1 = exp(-rlc_sq((y - arcY1) / 0.012)) * arcSpan * smoothstep(0.20, 0.60, t) * 0.82;
          float arc2 = exp(-rlc_sq((y - arcY2) / 0.011)) * arcSpan * smoothstep(0.35, 0.78, t) * 0.72;

          // 20 accelerating centripetal crystal motes pulled into muzzle & rails
          vec3 moteAcc = vec3(0.0);
          for (int i = 0; i < 20; i++) {
            float fi = float(i);
            float h1 = rlc_hash(vec2(fi, 1.73));
            float h2 = rlc_hash(vec2(fi, 9.17));
            float h3 = rlc_hash(vec2(fi, 21.41));

            float spd = mix(0.95, 1.75, h2) * (0.75 + 0.65 * t);
            float life = fract(time * spd + h3);
            float side = (h1 > 0.5) ? 1.0 : -1.0;
            float targetX = mix(0.0, spearLen * 0.78, fract(h1 * 2.0));
            float startY = side * mix(0.48, 0.86, h2);
            float curY = mix(startY, side * 0.04, pow(max(life, 0.0001), 0.75));
            float curX = mix(targetX + 0.35, targetX, pow(max(life, 0.0001), 0.80));
            vec2 rel = vec2(wx - curX, y - curY);

            float spark = exp(-(rlc_sq(rel.x / 0.036) + rlc_sq(rel.y / 0.012)));
            float env = smoothstep(0.0, 0.14, life) * (1.0 - smoothstep(0.82, 1.0, life));
            moteAcc += (mainColor * 0.78 + coreColor * 1.15) * spark * env * mix(0.55, 1.0, h2);
          }

          // Fine forward aiming filament
          float aimLine = exp(-rlc_sq(ay / 0.010)) * smoothstep(-0.04, 0.08, wx) * (1.0 - smoothstep(2.20, 2.95, wx)) * (0.30 + 0.55 * t);

          // Muzzle singularity + critical full-charge transverse prism overload flare
          float mr = length(vec2(wx, y));
          float muzzleCore = exp(-rlc_sq(mr / mix(0.11, 0.075, t))) * (0.55 + 1.05 * t * t);
          float crit = smoothstep(0.78, 1.0, t);
          float critFlare = exp(-rlc_sq(wx / 0.030)) * exp(-rlc_sq(y / mix(0.24, 0.68, crit))) * crit * 1.15;

          return deepColor * (solidFill * 0.42)
               + mainColor * (wireEdge * 0.92 + solidFill * 0.76 + (arc1 + arc2) * 0.88 + aimLine * 0.80 + critFlare * 0.78)
               + coreColor * (wireEdge * 0.55 + coreRidge + (arc1 + arc2) * 0.54 + aimLine * 0.45 + muzzleCore + critFlare * 0.92)
               + moteAcc * (0.40 + 0.68 * t);
        }

        vec3 evalChargeMist(vec2 uv, float t, float ease, float time, float asp, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          float wx = (uv.x - 0.24) * asp * 2.0;
          float y = (uv.y - 0.5) * 2.0;
          vec2 mp = vec2(wx - 0.36, y);
          float mr = length(mp);
          float mang = (mr > 0.0001) ? atan(mp.y, mp.x) : 0.0;

          float mistGrow = smoothstep(0.0, 0.35, t);
          float n1 = rlc_vnoise(vec2(mr * 3.4 + time * 1.85, mang * 2.4 + mr * 1.4));
          float n2 = rlc_vnoise(vec2(mr * 5.8 + time * 2.90 + n1 * 0.85, mang * 3.8 - mr * 1.1 + 2.3));
          float mistField = smoothstep(0.26, 0.82, n1 * 0.55 + n2 * 0.45);

          float spreadX = mix(0.45, 1.25, mistGrow);
          float spreadY = mix(0.32, 0.68, mistGrow);
          float ellR = length(vec2(mp.x / max(spreadX, 0.15), mp.y / max(spreadY, 0.12)));
          float radial = exp(-pow(max(ellR, 0.0001), 1.85));
          float density = radial * mistField * (0.28 + 0.40 * t) * mistGrow;

          return deepColor * (density * 0.92)
               + mainColor * (density * 0.64)
               + coreColor * (density * n2 * 0.22);
        }

        void main() {
          float asp = max(u_aspect, 1.0);
          float t = clamp(u_charge, 0.0, 1.0);
          float ease = 1.0 - pow(max(1.0 - t, 0.0001), 2.35);
          float appear = smoothstep(0.0, 0.12, t);

          vec3 hdr = evalChargeRails(v_uv, t, ease, u_time, asp, u_coreColor, u_mainColor, u_deepColor)
                   + evalChargeMaterialize(v_uv, t, ease, u_time, asp, u_coreColor, u_mainColor, u_deepColor)
                   + evalChargeMist(v_uv, t, ease, u_time, asp, u_coreColor, u_mainColor, u_deepColor);

          float ex = smoothstep(0.0, 0.030, v_uv.x) * (1.0 - smoothstep(0.965, 1.0, v_uv.x));
          float ey = smoothstep(0.0, 0.035, v_uv.y) * (1.0 - smoothstep(0.965, 1.0, v_uv.y));
          float edgeMask = ex * ey;

          vec3 c = max(hdr, vec3(0.0)) * appear * max(u_intensity, 0.0) * edgeMask;
          vec3 shoulder = c / (1.0 + 0.16 * max(c - vec3(1.0), vec3(0.0)));
          vec3 target = clamp(mix(c, shoulder, step(vec3(1.0), c)), 0.0, 1.0);

          float alpha = max(target.r, max(target.g, target.b));
          vec3 outRgb = (alpha > 0.0005) ? clamp(target / alpha, 0.0, 1.0) : vec3(0.0);
          gl_FragColor = vec4(outRgb, alpha);
        }
    """
}
