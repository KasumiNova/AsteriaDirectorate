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
import kotlin.math.hypot

object CrystalNegentropyProjectileShader {

    const val DEFAULT_INTENSITY = 0.98f
    const val DEFAULT_RENDER_ORDER = 120

    val DEFAULT_CORE_COLOR = ShaderUniformValue.Vec3(0.92f, 0.89f, 1.0f)
    val DEFAULT_MAIN_COLOR = ShaderUniformValue.Vec3(0.64f, 0.42f, 1.0f)
    val DEFAULT_DEEP_COLOR = ShaderUniformValue.Vec3(0.30f, 0.14f, 0.82f)

    private const val EFFECT_ID = "astd_hy_negentropy_warhead"
    private const val PROGRAM_ID = "astd_hy_negentropy_warhead_program"
    private const val STALE_AFTER_SECONDS = 0.14f

    private val UNIFORMS = ShaderUniformSchema(
        listOf(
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
        geometry = ShaderGeometrySpec.OrientedQuad(halfWidthWorld = 64f, halfHeightWorld = 64f),
        material = ShaderMaterialSpec(ShaderBlendMode.Additive),
        uniformSchema = UNIFORMS,
        layer = ShaderEffectLayer.ScreenSpace,
        lifetimeSeconds = 1f,
        staleAfterSeconds = STALE_AFTER_SECONDS,
        renderRadius = 92f,
    )

    fun upsert(
        engine: CombatEngineAPI,
        instanceId: String,
        center: Vector2f,
        facing: Float,
        halfWidthWorld: Float = 64f,
        halfHeightWorld: Float = 64f,
        intensity: Float = DEFAULT_INTENSITY,
        coreColor: ShaderUniformValue.Vec3 = DEFAULT_CORE_COLOR,
        mainColor: ShaderUniformValue.Vec3 = DEFAULT_MAIN_COLOR,
        deepColor: ShaderUniformValue.Vec3 = DEFAULT_DEEP_COLOR,
        renderOrder: Int = DEFAULT_RENDER_ORDER,
    ): ShaderHandle {
        require(facing.isFinite()) { "Negentropy warhead facing must be finite: $facing" }
        require(halfWidthWorld.isFinite()) { "Negentropy warhead halfWidthWorld must be finite: $halfWidthWorld" }
        require(halfHeightWorld.isFinite()) { "Negentropy warhead halfHeightWorld must be finite: $halfHeightWorld" }
        require(intensity.isFinite()) { "Negentropy warhead intensity must be finite: $intensity" }

        val safeHalfWidth = halfWidthWorld.coerceAtLeast(8f)
        val safeHalfHeight = halfHeightWorld.coerceAtLeast(8f)
        val safeIntensity = intensity.coerceAtLeast(0f)
        val radius = hypot(safeHalfWidth, safeHalfHeight).coerceAtLeast(8f)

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
        uniform float u_intensity;
        uniform vec3 u_coreColor;
        uniform vec3 u_mainColor;
        uniform vec3 u_deepColor;

        varying vec2 v_uv;

        float nwc_sq(float v) {
          return v * v;
        }

        float nwb_sq(float v) {
          return v * v;
        }

        vec2 nwc_rot2(vec2 p, float a) {
          float c = cos(a);
          float s = sin(a);
          return vec2(p.x * c - p.y * s, p.x * s + p.y * c);
        }

        float nwb_hash(vec2 p) {
          p = fract(p * vec2(127.1, 311.7));
          p += dot(p, p + 34.23);
          return fract(p.x * p.y);
        }

        float nwm_hash(vec2 p) {
          p = fract(p * vec2(123.34, 456.21));
          p += dot(p, p + 45.32);
          return fract(p.x * p.y);
        }

        float nwm_vnoise(vec2 p) {
          vec2 i = floor(p);
          vec2 f = fract(p);
          vec2 u = f * f * (3.0 - 2.0 * f);
          float a = nwm_hash(i);
          float b = nwm_hash(i + vec2(1.0, 0.0));
          float c = nwm_hash(i + vec2(0.0, 1.0));
          float d = nwm_hash(i + vec2(1.0, 1.0));
          return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        float nwc_hexProj(vec2 q, float tiltX, float rot) {
          vec2 sq = vec2(q.x * tiltX, q.y);
          vec2 rq = nwc_rot2(sq, rot);
          vec2 a = abs(rq);
          return max(a.y, a.x * 0.8660254 + a.y * 0.5);
        }

        vec3 nwc_evalCageRing(
          vec2 q,
          float rRing,
          float tiltX,
          float rot,
          float lineW,
          float glowW,
          vec3 coreColor,
          vec3 mainColor,
          vec3 deepColor
        ) {
          float eps = 0.003;
          float h0 = nwc_hexProj(q, tiltX, rot);
          float gx = (nwc_hexProj(q + vec2(eps, 0.0), tiltX, rot) - nwc_hexProj(q - vec2(eps, 0.0), tiltX, rot)) / (2.0 * eps);
          float gy = (nwc_hexProj(q + vec2(0.0, eps), tiltX, rot) - nwc_hexProj(q - vec2(0.0, eps), tiltX, rot)) / (2.0 * eps);
          float safeGrad = max(length(vec2(gx, gy)), 0.5);
          float distWorld = abs(h0 - rRing) / safeGrad;

          float stroke = exp(-nwc_sq(distWorld / lineW));
          float glow = exp(-nwc_sq(distWorld / glowW)) * 0.44;

          vec2 rq = nwc_rot2(vec2(q.x * tiltX, q.y), rot);
          float ang = (length(rq) > 0.0001) ? atan(rq.y, rq.x) : 0.0;
          float corner = pow(max(0.5 + 0.5 * cos(ang * 6.0), 0.0001), 7.5);
          float glint = stroke * corner * 0.92;

          float halfSpan = rRing / max(tiltX, 0.5);
          float depthSide = mix(0.48, 1.18, smoothstep(-halfSpan * 0.85, halfSpan * 0.85, q.x));

          vec3 col = deepColor * (glow * 0.72)
                   + mainColor * (stroke * 0.92 + glow * 0.58)
                   + coreColor * (stroke * 0.45 + glint);
          return col * depthSide;
        }

        vec3 evalWarheadCore(vec2 p, float time, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          vec2 cp = p - vec2(0.11, 0.0);
          float r = length(cp);
          float ang = (r > 0.0001) ? atan(cp.y, cp.x) : 0.0;

          float eyeR = 0.115 + 0.010 * sin(time * 14.0);
          float voidCarve = mix(0.26, 1.0, smoothstep(0.02, eyeR * 0.95, r));

          float horizon = exp(-nwc_sq((r - eyeR) / 0.017)) * 1.28
                        + exp(-nwc_sq((r - eyeR) / 0.048)) * 0.52;
          float centerPin = exp(-nwc_sq(r / 0.024)) * (0.95 + 0.25 * sin(time * 22.0));

          float spiralPhase = ang * 3.0 + r * 14.0 - time * 9.5;
          float spiralArm = pow(max(0.5 + 0.5 * cos(spiralPhase), 0.0001), 4.0)
                          * smoothstep(eyeR * 0.65, eyeR * 1.35, r)
                          * (1.0 - smoothstep(0.32, 0.56, r)) * 0.74;

          // 3D dual-axis precessing gyroscopic hex cage + forward focusing ring
          float tiltA = 1.05 + 0.95 * abs(sin(time * 1.65));
          float rotA = time * 2.1;
          vec2 pA = nwc_rot2(cp, 0.42);
          vec3 ringA = nwc_evalCageRing(pA, 0.28, tiltA, rotA, 0.014, 0.038, coreColor, mainColor, deepColor);

          float tiltB = 1.05 + 0.95 * abs(cos(time * 1.40 + 0.5));
          float rotB = -time * 1.75 + 0.5236;
          vec2 pB = nwc_rot2(cp, -0.58);
          vec3 ringB = nwc_evalCageRing(pB, 0.36, tiltB, rotB, 0.013, 0.036, coreColor, mainColor, deepColor) * 0.88;

          vec2 pC = cp - vec2(0.16, 0.0);
          vec3 ringC = nwc_evalCageRing(pC, 0.24, 2.35, time * 1.2, 0.013, 0.034, coreColor, mainColor, deepColor) * 0.92;

          // Compact hex star flare + forward piercing spear flare
          float star0 = exp(-nwc_sq(cp.y / 0.015)) * exp(-nwc_sq(cp.x / 0.24));
          vec2 s60 = nwc_rot2(cp, 1.0472);
          vec2 s120 = nwc_rot2(cp, 2.0944);
          float star60 = exp(-nwc_sq(s60.y / 0.014)) * exp(-nwc_sq(s60.x / 0.21));
          float star120 = exp(-nwc_sq(s120.y / 0.014)) * exp(-nwc_sq(s120.x / 0.21));
          float hexFlare = (star0 + star60 + star120) * 0.52;

          float spearFwd = exp(-nwc_sq(cp.y / max(0.022 * (1.0 - clamp(cp.x / 0.52, 0.0, 0.85)), 0.006)))
                         * smoothstep(-0.04, 0.06, cp.x)
                         * (1.0 - smoothstep(0.32, 0.52, cp.x)) * 0.96;

          vec3 body = (deepColor * (spiralArm * 0.45)
                    + mainColor * (spiralArm * 0.92 + hexFlare * 0.82 + spearFwd * 0.72)
                    + coreColor * (hexFlare * 0.48 + spearFwd * 0.95)
                    + ringA + ringB + ringC) * voidCarve;

          vec3 coreAccent = deepColor * (horizon * 0.35)
                          + mainColor * (horizon * 0.78)
                          + coreColor * (horizon * 0.65 + centerPin);

          return body + coreAccent;
        }

        vec3 evalBowShock(vec2 p, float time, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          vec2 cp = p - vec2(0.11, 0.0);
          float ay = abs(cp.y);

          // Main bow shock parabola (20% tighter opening angle)
          float bowX1 = 0.44 - cp.y * cp.y * 2.15;
          float bowDist1 = abs(cp.x - bowX1) / sqrt(1.0 + nwb_sq(4.30 * cp.y));
          float bowSpan1 = smoothstep(-0.84, 0.28, cp.x) * (1.0 - smoothstep(0.50, 0.76, ay));
          float bowLine1 = exp(-nwb_sq(bowDist1 / 0.016)) * bowSpan1;
          float bowGlow1 = exp(-nwb_sq(bowDist1 / 0.056)) * bowSpan1 * 0.52;

          // 2 periodic peeling shock ripples
          float pulseLine = 0.0;
          float pulseGlow = 0.0;
          for (int j = 0; j < 2; j++) {
            float ph = fract(time * 1.45 + float(j) * 0.5);
            float apex = mix(0.44, 0.16, ph);
            float curve = mix(2.15, 2.85, ph);
            float bx = apex - cp.y * cp.y * curve;
            float bd = abs(cp.x - bx) / sqrt(1.0 + nwb_sq(2.0 * curve * cp.y));
            float bEnv = smoothstep(0.0, 0.14, ph)
                       * (1.0 - smoothstep(0.62, 1.0, ph))
                       * smoothstep(-0.86, 0.18, cp.x)
                       * (1.0 - smoothstep(0.46, 0.72, ay));
            pulseLine += exp(-nwb_sq(bd / 0.015)) * bEnv * 0.78;
            pulseGlow += exp(-nwb_sq(bd / 0.048)) * bEnv * 0.36;
          }

          // Twin intertwined purple lightning arcs sweeping backward
          float backMask = (1.0 - smoothstep(-0.04, 0.18, cp.x)) * smoothstep(-0.94, -0.44, cp.x);
          float arcRadius = mix(0.04, 0.21, smoothstep(-0.85, 0.10, cp.x));
          float arcY1 = (sin(cp.x * 9.2 + time * 24.0) * 0.65 + sin(cp.x * 19.5 + time * 37.0 + 1.1) * 0.35) * arcRadius;
          float arcY2 = (-sin(cp.x * 9.2 + time * 24.0 + 0.7) * 0.62 + cos(cp.x * 17.8 + time * 33.0) * 0.38) * arcRadius;
          float arcGate1 = smoothstep(0.24, 0.76, 0.5 + 0.5 * sin(cp.x * 4.5 + time * 11.0));
          float arcGate2 = smoothstep(0.28, 0.80, 0.5 + 0.5 * sin(cp.x * 5.2 + time * 13.5 + 2.3));
          float arc1 = exp(-nwb_sq((cp.y - arcY1) / 0.013)) * backMask * arcGate1 * 0.92;
          float arc2 = exp(-nwb_sq((cp.y - arcY2) / 0.012)) * backMask * arcGate2 * 0.82;

          // Trailing stream feathering smoothly into vanilla trail behind projectile
          float wakePlume = exp(-nwb_sq(cp.y / mix(0.11, 0.24, clamp((0.12 - cp.x) / 0.95, 0.0, 1.0))))
                          * (1.0 - smoothstep(-0.02, 0.18, cp.x))
                          * smoothstep(-0.96, -0.35, cp.x) * 0.52;

          // 16 elongated translucent purple crystal splinters swept along outer shock
          vec3 shardAcc = vec3(0.0);
          for (int i = 0; i < 16; i++) {
            float fi = float(i);
            float h1 = nwb_hash(vec2(fi, 2.31));
            float h2 = nwb_hash(vec2(fi, 9.73));
            float h3 = nwb_hash(vec2(fi, 19.17));

            float cyc = fract(time * mix(1.05, 1.75, h2) + h3);
            float side = (h1 > 0.5) ? 1.0 : -1.0;
            float spread = fract(h1 * 2.0);
            float sy = side * mix(0.12, 0.50, spread) * mix(0.50, 1.16, cyc);
            float sx = mix(0.32, -0.82, cyc) - spread * 0.12;
            vec2 rel = cp - vec2(sx, sy);

            float tilt = side * mix(0.14, 0.34, spread);
            vec2 q = nwc_rot2(rel, tilt);
            float lenSz = mix(0.036, 0.068, h2);
            float widSz = lenSz * 0.30;
            float dDia = abs(q.x) / lenSz + abs(q.y) / widSz - 1.0;
            float fill = (1.0 - smoothstep(-0.08, 0.12, dDia)) * 0.52;
            float rim = exp(-nwb_sq(dDia / 0.18));
            float env = smoothstep(0.0, 0.14, cyc) * (1.0 - smoothstep(0.72, 1.0, cyc));

            shardAcc += (deepColor * fill * 0.65 + mainColor * (fill * 0.80 + rim * 0.92) + coreColor * rim * 0.65) * env;
          }

          vec3 col = deepColor * (bowGlow1 * 0.85 + pulseGlow * 0.80 + wakePlume * 0.72)
                   + mainColor * (bowLine1 * 0.96 + bowGlow1 * 0.55 + pulseLine * 0.88 + (arc1 + arc2) * 0.88 + wakePlume * 0.65)
                   + coreColor * (bowLine1 * 0.62 + pulseLine * 0.42 + (arc1 + arc2) * 0.56);
          return col + shardAcc * 0.82;
        }

        vec3 evalWarheadMist(vec2 p, float time, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          vec2 cp = p - vec2(0.11, 0.0);
          float bowLimitX = 0.44 - cp.y * cp.y * 2.15;
          float insideBow = 1.0 - smoothstep(-0.06, 0.08, cp.x - bowLimitX);
          float backT = clamp((0.36 - cp.x) / 1.20, 0.0, 1.0);
          float tailFade = smoothstep(-0.96, -0.40, cp.x);
          float sideWidth = mix(0.24, 0.42, backT);
          float sideEnv = exp(-pow(max(abs(cp.y) / max(sideWidth, 0.08), 0.0001), 1.85));

          vec2 n1Coord = vec2(cp.x * 3.8 + time * 6.8, cp.y * 4.6 + sin(cp.x * 3.2 + time * 3.5) * 0.45);
          float n1 = nwm_vnoise(n1Coord);
          vec2 n2Coord = vec2(cp.x * 6.4 + time * 10.2 + n1 * 0.9, cp.y * 7.2 - n1 * 0.7 + 3.1);
          float n2 = nwm_vnoise(n2Coord);
          float mistField = smoothstep(0.24, 0.82, n1 * 0.55 + n2 * 0.45);

          float density = insideBow * tailFade * sideEnv * mistField * 0.56;
          return deepColor * (density * 0.95)
               + mainColor * (density * 0.68)
               + coreColor * (density * n2 * 0.24);
        }

        void main() {
          vec2 p = v_uv * 2.0 - 1.0;

          vec3 hdr = evalWarheadCore(p, u_time, u_coreColor, u_mainColor, u_deepColor)
                   + evalBowShock(p, u_time, u_coreColor, u_mainColor, u_deepColor)
                   + evalWarheadMist(p, u_time, u_coreColor, u_mainColor, u_deepColor);

          float boundMask = 1.0 - smoothstep(0.80, 0.98, length(p));
          vec3 c = max(hdr, vec3(0.0)) * max(u_intensity, 0.0) * boundMask;
          vec3 shoulder = c / (1.0 + 0.16 * max(c - vec3(1.0), vec3(0.0)));
          vec3 target = clamp(mix(c, shoulder, step(vec3(1.0), c)), 0.0, 1.0);

          float alpha = max(target.r, max(target.g, target.b));
          vec3 outRgb = (alpha > 0.0005) ? clamp(target / alpha, 0.0, 1.0) : vec3(0.0);
          gl_FragColor = vec4(outRgb, alpha);
        }
    """
}
