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

object CrystalEternalCollapseChargeShader {

    const val DEFAULT_HALF_WIDTH = 160f
    const val DEFAULT_HALF_HEIGHT = 80f
    const val DEFAULT_INTENSITY = 0.98f
    const val DEFAULT_RENDER_ORDER = 232

    val DEFAULT_CORE_COLOR = ShaderUniformValue.Vec3(0.92f, 0.89f, 1.0f)
    val DEFAULT_MAIN_COLOR = ShaderUniformValue.Vec3(0.64f, 0.42f, 1.0f)
    val DEFAULT_DEEP_COLOR = ShaderUniformValue.Vec3(0.30f, 0.14f, 0.82f)

    private const val EFFECT_ID = "astd_hy_eternal_collapse_charge"
    private const val PROGRAM_ID = "astd_hy_eternal_collapse_charge_program"
    private const val STALE_AFTER_SECONDS = 0.16f

    /** 炮口锚点位于 uv.x = 0.34，中心沿朝向偏移 (0.5 - 0.34) * 2 = 0.32 倍半宽。 */
    private const val MUZZLE_CENTER_OFFSET_MULT = 0.32f

    private val UNIFORMS = ShaderUniformSchema(
        listOf(
            ShaderUniformDefinition("charge", ShaderUniformType.Float),
            ShaderUniformDefinition("aspect", ShaderUniformType.Float),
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
        renderRadius = 179f,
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
        require(facingDeg.isFinite()) { "Eternal collapse charge facingDeg must be finite: $facingDeg" }
        require(chargeLevel.isFinite()) { "Eternal collapse charge chargeLevel must be finite: $chargeLevel" }
        require(halfWidthWorld.isFinite()) { "Eternal collapse charge halfWidthWorld must be finite: $halfWidthWorld" }
        require(halfHeightWorld.isFinite()) { "Eternal collapse charge halfHeightWorld must be finite: $halfHeightWorld" }
        require(intensity.isFinite()) { "Eternal collapse charge intensity must be finite: $intensity" }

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
                    "charge" to ShaderUniformValue.FloatValue(safeCharge),
                    "aspect" to ShaderUniformValue.FloatValue(safeAspect),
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
        uniform float u_charge;
        uniform float u_aspect;
        uniform float u_intensity;
        uniform vec3 u_coreColor;
        uniform vec3 u_mainColor;
        uniform vec3 u_deepColor;

        varying vec2 v_uv;

        float ecc_sq(float v) {
          return v * v;
        }

        float ecc_hash1(float n) {
          return fract(sin(n * 127.1 + 311.7) * 43758.5453);
        }

        float ecc_hash2(vec2 p) {
          p = fract(p * vec2(127.1, 311.7));
          p += dot(p, p + 34.23);
          return fract(p.x * p.y);
        }

        float ecc_vnoise(vec2 p) {
          vec2 i = floor(p);
          vec2 f = fract(p);
          vec2 u = f * f * (3.0 - 2.0 * f);
          float a = ecc_hash2(i);
          float b = ecc_hash2(i + vec2(1.0, 0.0));
          float c = ecc_hash2(i + vec2(0.0, 1.0));
          float d = ecc_hash2(i + vec2(1.0, 1.0));
          return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        float ecc_jagged1D(float x, float seed) {
          float i = floor(x);
          float f = fract(x);
          float a = ecc_hash1(i + seed * 19.7) * 2.0 - 1.0;
          float b = ecc_hash1(i + 1.0 + seed * 19.7) * 2.0 - 1.0;
          return mix(a, b, f);
        }

        vec2 ecc_rot2(vec2 p, float a) {
          float c = cos(a);
          float s = sin(a);
          return vec2(p.x * c - p.y * s, p.x * s + p.y * c);
        }

        float ecc_hexDist(vec2 p) {
          vec2 q = abs(p);
          return max(q.y, q.x * 0.8660254 + q.y * 0.5);
        }

        float ecc_hexProj(float dx, float y, float tiltX, float r, float rot) {
          vec2 q = vec2(dx / max(tiltX, 0.001), y / max(r, 0.001));
          vec2 rq = ecc_rot2(q, rot);
          vec2 a = abs(rq);
          return max(a.y, a.x * 0.8660254 + a.y * 0.5);
        }

        float ecc_hexAngle(float dx, float y, float tiltX, float r, float rot) {
          vec2 q = vec2(dx / max(tiltX, 0.001), y / max(r, 0.001));
          vec2 rq = ecc_rot2(q, rot);
          return (length(rq) > 0.0001) ? atan(rq.y, rq.x) : 0.0;
        }

        vec3 evalSingularityAndDial(vec2 p, float ch, float ease, float crit, float time, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          float r = length(p);
          float ang = (r > 0.0001) ? atan(p.y, p.x) : 0.0;

          // Dark-eye singularity event horizon with 3 spiral accretion arms
          float eyeR = mix(0.24, 0.145, ease);
          float eyeCarve = smoothstep(eyeR * 0.45, eyeR * 1.04, r);
          float horizonRing = exp(-ecc_sq((r - eyeR) / 0.016)) * (0.85 + 0.65 * ch);
          float horizonGlow = exp(-ecc_sq((r - eyeR) / 0.056)) * (0.48 + 0.42 * ch);
          float innerWell = exp(-ecc_sq(r / max(eyeR * 0.82, 0.06))) * (0.28 + 0.40 * crit);

          float spiralPhase = ang * 3.0 - log(max(r, 0.04)) * 5.2 + time * (3.6 + 2.8 * ch);
          float armWave = pow(max(0.5 + 0.5 * cos(spiralPhase), 0.0001), 5.5);
          float armRadial = smoothstep(eyeR * 0.85, eyeR * 1.40, r) * (1.0 - smoothstep(0.54, 0.92, r));
          float spiralArms = armWave * armRadial * (0.55 + 0.65 * ch);

          // 12-tick negentropy time dial contracting around singularity
          float dialR = mix(0.62, 0.44, ease);
          vec2 dp1 = ecc_rot2(p, -time * 0.72 - ease * 0.85);
          float ang1 = (length(dp1) > 0.0001) ? atan(dp1.y, dp1.x) : 0.0;
          float tickWave = smoothstep(0.56, 0.90, 0.5 + 0.5 * cos(ang1 * 12.0));
          float dialRing = exp(-ecc_sq((r - dialR) / 0.013)) * (0.36 + 0.64 * tickWave) * (0.58 + 0.54 * ch);
          float dialTicks = exp(-ecc_sq((r - dialR) / 0.048)) * tickWave * 0.54 * (0.45 + 0.65 * ch);

          // Counter-rotating inner hex ring
          float hexR = mix(0.42, 0.28, ease);
          vec2 hp = ecc_rot2(p, time * 1.15 + ease * 1.2 + 0.5236);
          float hd = ecc_hexDist(hp);
          float hang = (length(hp) > 0.0001) ? atan(hp.y, hp.x) : 0.0;
          float hCorner = pow(max(0.5 + 0.5 * cos(hang * 6.0), 0.0001), 7.5);
          float innerHex = exp(-ecc_sq((hd - hexR) / 0.013)) * (0.65 + 0.55 * ch);
          float innerHexGlow = exp(-ecc_sq((hd - hexR) / 0.038)) * 0.34;

          // Critical overload star flare at muzzle origin
          float starCross = (exp(-ecc_sq(p.y / 0.018)) * exp(-ecc_sq(p.x / mix(0.24, 0.72, crit)))
                           + exp(-ecc_sq(p.x / 0.018)) * exp(-ecc_sq(p.y / mix(0.24, 0.78, crit)))) * crit * 1.18;
          float starSix = pow(max(0.5 + 0.5 * cos(ang * 6.0), 0.0001), 22.0)
                        * exp(-ecc_sq(r / mix(0.18, 0.56, crit))) * crit * 0.96;

          vec3 ringCol = deepColor * (horizonGlow * 0.88 + innerHexGlow * 0.76 + spiralArms * 0.48)
                       + mainColor * (horizonRing * 0.94 + horizonGlow * 0.54 + spiralArms * 0.92 + dialRing * 0.92 + dialTicks * 0.82 + innerHex * 0.90 + starCross * 0.72 + starSix * 0.76)
                       + coreColor * (horizonRing * 0.76 + innerWell * 0.52 + spiralArms * 0.34 + dialTicks * 0.42 + innerHex * (0.45 + 0.75 * hCorner) + starCross * 0.92 + starSix * 0.84);

          return ringCol * mix(0.18, 1.0, eyeCarve) + coreColor * (starCross * 0.65 + innerWell * 0.38);
        }

        vec3 evalPrismFocusAndFunnel(vec2 p, float ch, float ease, float crit, float time, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          float wx = p.x;
          float y = p.y;
          float ay = abs(y);
          float eps = 0.003;

          // Three depth-staggered 3D prism focus rings ahead of muzzle
          vec3 ringAcc = vec3(0.0);
          for (int i = 0; i < 3; i++) {
            float fi = float(i);
            float stageGate = smoothstep(fi * 0.16, fi * 0.16 + 0.28, ch);
            if (stageGate <= 0.001) continue;

            float xPos = (i == 0) ? mix(0.76, 0.58, ease)
                       : ((i == 1) ? mix(1.32, 1.08, ease) : mix(1.84, 1.56, ease));
            float ringR = (i == 0) ? mix(0.54, 0.34, ease)
                        : ((i == 1) ? mix(0.64, 0.42, ease) : mix(0.74, 0.50, ease));
            float tiltX = ringR * 0.30;
            float dx = wx - xPos;
            if (abs(dx) > ringR * 1.45) continue;

            float dirSign = (i == 1) ? -1.0 : 1.0;
            float rot = dirSign * (time * (0.85 + fi * 0.22) + (1.0 - ease) * 0.9);

            float d0 = ecc_hexProj(dx, y, tiltX, ringR, rot) - 1.0;
            float gx = (ecc_hexProj(dx + eps, y, tiltX, ringR, rot) - ecc_hexProj(dx - eps, y, tiltX, ringR, rot)) / (2.0 * eps);
            float gy = (ecc_hexProj(dx, y + eps, tiltX, ringR, rot) - ecc_hexProj(dx, y - eps, tiltX, ringR, rot)) / (2.0 * eps);
            float safeGrad = max(length(vec2(gx, gy)), 0.5);
            float distW = abs(d0) / safeGrad;

            float ang = ecc_hexAngle(dx, y, tiltX, ringR, rot);
            float corner = pow(max(0.5 + 0.5 * cos(ang * 6.0), 0.0001), 7.0);
            float depthSide = mix(0.48, 1.18, smoothstep(-tiltX * 0.72, tiltX * 0.72, dx));

            float stroke = exp(-ecc_sq(distW / 0.016));
            float glow = exp(-ecc_sq(distW / 0.044)) * 0.44;
            ringAcc += (deepColor * (glow * 0.78)
                      + mainColor * (stroke * 0.92 + glow * 0.56)
                      + coreColor * (stroke * (0.42 + 0.72 * corner))) * depthSide * stageGate;
          }

          // Reverse siphon guide filament pulling inward into muzzle
          float guideSpan = smoothstep(0.06, 0.20, wx) * (1.0 - smoothstep(1.90, 2.55, wx));
          float siphonPulse = 0.68 + 0.32 * sin(wx * 9.5 + time * 24.0);
          float guideLine = exp(-ecc_sq(ay / mix(0.018, 0.012, ease))) * guideSpan * siphonPulse * (0.42 + 0.72 * ch);
          float guideHalo = exp(-ecc_sq(ay / 0.055)) * guideSpan * 0.30 * ch;

          // Twin funnel rails converging toward singularity
          float funnelSpan = smoothstep(0.14, 0.34, wx) * (1.0 - smoothstep(1.65, 2.15, wx));
          float funnelY = mix(0.20, 0.62, clamp((wx - 0.14) / 1.85, 0.0, 1.0)) * mix(1.06, 0.72, ease);
          float funnelLine = exp(-ecc_sq((ay - funnelY) / 0.016)) * funnelSpan * (0.45 + 0.65 * ch);
          float funnelGlow = exp(-ecc_sq((ay - funnelY) / 0.048)) * funnelSpan * 0.34 * ch;

          // Two centripetal jagged purple lightning arcs snapping into singularity
          float arcSpan = smoothstep(0.08, 0.24, wx) * (1.0 - smoothstep(1.55, 1.98, wx));
          float arcPin = smoothstep(0.06, 0.42, wx) * (1.0 - smoothstep(1.42, 1.92, wx));
          float tStep = floor(time * 18.0);
          float jag1 = ecc_jagged1D(wx * 5.2 + time * 14.0, tStep * 0.37 + 1.3) * 0.24 * arcPin;
          float jag2 = ecc_jagged1D(wx * 5.8 + time * 16.0 + 4.1, tStep * 0.51 + 7.9) * 0.24 * arcPin;
          float arcY1 = funnelY * 0.62 + jag1;
          float arcY2 = -funnelY * 0.62 + jag2;
          float arc1 = exp(-ecc_sq((y - arcY1) / 0.013)) * arcSpan * smoothstep(0.18, 0.62, ch) * 0.90;
          float arc2 = exp(-ecc_sq((y - arcY2) / 0.013)) * arcSpan * smoothstep(0.30, 0.76, ch) * 0.84;

          // 20 accreting purple crystal shards spiraling inward
          vec3 shardAcc = vec3(0.0);
          for (int i = 0; i < 20; i++) {
            float fi = float(i);
            float h1 = ecc_hash2(vec2(fi, 2.31));
            float h2 = ecc_hash2(vec2(fi, 9.73));
            float h3 = ecc_hash2(vec2(fi, 17.59));

            float spd = mix(0.75, 1.45, h2) * (0.75 + 0.70 * ch);
            float life = fract(time * spd + h3);
            float inward = pow(max(life, 0.0001), 0.72);
            float baseAng = h1 * 6.283185 + inward * 1.45 * ((h2 > 0.5) ? 1.0 : -1.0);
            float startR = mix(0.68, 1.25, h2);
            float curR = mix(startR, 0.08, inward);
            vec2 sp = vec2(cos(baseAng) * curR * mix(1.25, 1.0, inward) + mix(0.28, 0.0, inward), sin(baseAng) * curR);
            vec2 rel = p - sp;
            vec2 uDir = normalize(sp + vec2(0.0001, 0.0));
            vec2 vDir = vec2(-uDir.y, uDir.x);
            float dl = dot(rel, uDir);
            float dt = dot(rel, vDir);

            float spark = exp(-(ecc_sq(dl / 0.044) + ecc_sq(dt / 0.014)));
            float env = smoothstep(0.0, 0.16, life) * (1.0 - smoothstep(0.84, 1.0, life));
            shardAcc += (mainColor * 0.80 + coreColor * 1.12) * spark * env * mix(0.55, 1.0, h1);
          }

          vec3 col = deepColor * (guideHalo * 0.78 + funnelGlow * 0.80)
                   + mainColor * (guideLine * 0.88 + funnelLine * 0.90 + funnelGlow * 0.54 + (arc1 + arc2) * 0.90)
                   + coreColor * (guideLine * 0.62 + funnelLine * 0.44 + (arc1 + arc2) * 0.66)
                   + ringAcc * 0.86
                   + shardAcc * (0.42 + 0.68 * ch + 0.25 * crit);
          return col;
        }

        vec3 evalSwirlingCryoMist(vec2 p, float ch, float time, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          float r = length(p);
          float ang = (r > 0.0001) ? atan(p.y, p.x) : 0.0;

          // Progressive inward swirling deep-purple cryo mist (no abrupt flash)
          float mistGrow = smoothstep(0.0, 0.36, ch) * smoothstep(0.0, 0.28, time);
          float n1 = ecc_vnoise(vec2(r * 3.8 + time * 2.15, ang * 2.6 + r * 2.4 - time * 1.25));
          float n2 = ecc_vnoise(vec2(r * 6.4 + time * 3.20 + n1 * 0.95, ang * 4.0 - r * 1.8 + 2.7));
          float mistField = smoothstep(0.24, 0.82, n1 * 0.55 + n2 * 0.45);

          float spread = mix(0.42, 0.96, mistGrow);
          float radial = exp(-pow(max(r / max(spread, 0.12), 0.0001), 1.82));
          float density = radial * mistField * (0.30 + 0.44 * ch) * mistGrow;

          return deepColor * (density * 0.98)
               + mainColor * (density * 0.58)
               + coreColor * (density * n2 * 0.20);
        }

        void main() {
          float asp = max(u_aspect, 1.0);
          vec2 p = vec2((v_uv.x - 0.34) * asp * 2.0, (v_uv.y - 0.5) * 2.0);
          float ch = clamp(u_charge, 0.0, 1.0);
          float ease = smoothstep(0.0, 0.94, ch);
          float appear = smoothstep(0.0, 0.14, ch);
          float crit = smoothstep(0.76, 1.0, ch);

          vec3 hdr = evalSingularityAndDial(p, ch, ease, crit, u_time, u_coreColor, u_mainColor, u_deepColor)
                   + evalPrismFocusAndFunnel(p, ch, ease, crit, u_time, u_coreColor, u_mainColor, u_deepColor)
                   + evalSwirlingCryoMist(p, ch, u_time, u_coreColor, u_mainColor, u_deepColor);

          float ex = smoothstep(0.0, 0.035, v_uv.x) * (1.0 - smoothstep(0.965, 1.0, v_uv.x));
          float ey = smoothstep(0.0, 0.045, v_uv.y) * (1.0 - smoothstep(0.955, 1.0, v_uv.y));
          float edgeMask = ex * ey;

          vec3 c = max(hdr, vec3(0.0)) * appear * max(u_intensity, 0.0) * edgeMask;
          vec3 shoulder = c / (1.0 + 0.18 * max(c - vec3(1.0), vec3(0.0)));
          vec3 target = clamp(mix(c, shoulder, step(vec3(1.0), c)), 0.0, 1.0);

          float alpha = max(target.r, max(target.g, target.b));
          vec3 outRgb = (alpha > 0.0005) ? clamp(target / alpha, 0.0, 1.0) : vec3(0.0);
          gl_FragColor = vec4(outRgb, alpha);
        }
    """
}
