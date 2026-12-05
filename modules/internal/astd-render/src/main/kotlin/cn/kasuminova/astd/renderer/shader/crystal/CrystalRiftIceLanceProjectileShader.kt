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

object CrystalRiftIceLanceProjectileShader {

    const val DEFAULT_INTENSITY = 0.98f
    const val DEFAULT_RENDER_ORDER = 122

    val DEFAULT_CORE_COLOR = ShaderUniformValue.Vec3(0.94f, 0.99f, 1.0f)
    val DEFAULT_MAIN_COLOR = ShaderUniformValue.Vec3(0.42f, 0.89f, 1.0f)
    val DEFAULT_DEEP_COLOR = ShaderUniformValue.Vec3(0.14f, 0.56f, 0.94f)

    private const val EFFECT_ID = "astd_hy_rift_ice_lance_warhead"
    private const val PROGRAM_ID = "astd_hy_rift_ice_lance_warhead_program"
    private const val STALE_AFTER_SECONDS = 0.14f

    private val UNIFORMS = ShaderUniformSchema(
        listOf(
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
        geometry = ShaderGeometrySpec.OrientedQuad(halfWidthWorld = 120f, halfHeightWorld = 45f),
        material = ShaderMaterialSpec(ShaderBlendMode.Additive),
        uniformSchema = UNIFORMS,
        layer = ShaderEffectLayer.ScreenSpace,
        lifetimeSeconds = 1f,
        staleAfterSeconds = STALE_AFTER_SECONDS,
        renderRadius = 129f,
    )

    fun upsert(
        engine: CombatEngineAPI,
        instanceId: String,
        center: Vector2f,
        facing: Float,
        halfWidthWorld: Float = 120f,
        halfHeightWorld: Float = 45f,
        intensity: Float = DEFAULT_INTENSITY,
        coreColor: ShaderUniformValue.Vec3 = DEFAULT_CORE_COLOR,
        mainColor: ShaderUniformValue.Vec3 = DEFAULT_MAIN_COLOR,
        deepColor: ShaderUniformValue.Vec3 = DEFAULT_DEEP_COLOR,
        renderOrder: Int = DEFAULT_RENDER_ORDER,
    ): ShaderHandle {
        require(facing.isFinite()) { "Rift ice lance warhead facing must be finite: $facing" }
        require(halfWidthWorld.isFinite()) { "Rift ice lance warhead halfWidthWorld must be finite: $halfWidthWorld" }
        require(halfHeightWorld.isFinite()) { "Rift ice lance warhead halfHeightWorld must be finite: $halfHeightWorld" }
        require(intensity.isFinite()) { "Rift ice lance warhead intensity must be finite: $intensity" }

        val safeHalfWidth = halfWidthWorld.coerceAtLeast(16f)
        val safeHalfHeight = halfHeightWorld.coerceAtLeast(12f)
        val safeAspect = (safeHalfWidth / safeHalfHeight).coerceAtLeast(1f)
        val safeIntensity = intensity.coerceAtLeast(0f)
        val radius = hypot(safeHalfWidth, safeHalfHeight).coerceAtLeast(16f)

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
        uniform float u_intensity;
        uniform vec3 u_coreColor;
        uniform vec3 u_mainColor;
        uniform vec3 u_deepColor;

        varying vec2 v_uv;

        float ril_sq(float v) {
          return v * v;
        }

        float ril_hash(vec2 p) {
          p = fract(p * vec2(127.1, 311.7));
          p += dot(p, p + 34.23);
          return fract(p.x * p.y);
        }

        float ril_vnoise(vec2 p) {
          vec2 i = floor(p);
          vec2 f = fract(p);
          vec2 u = f * f * (3.0 - 2.0 * f);
          float a = ril_hash(i);
          float b = ril_hash(i + vec2(1.0, 0.0));
          float c = ril_hash(i + vec2(0.0, 1.0));
          float d = ril_hash(i + vec2(1.0, 1.0));
          return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        float ril_hexEdgeDist(vec2 p) {
          vec2 r = vec2(1.0, 1.7320508);
          vec2 h = r * 0.5;
          vec2 a = mod(p, r) - h;
          vec2 b = mod(p - h, r) - h;
          vec2 gv = (dot(a, a) < dot(b, b)) ? a : b;
          vec2 q = abs(vec2(gv.y, gv.x));
          float hd = max(q.y, q.x * 0.8660254 + q.y * 0.5);
          return abs(0.5 - hd);
        }

        float ril_hexProj(float dx, float y, float tiltX, float r, float rot) {
          vec2 q = vec2(dx / max(tiltX, 0.001), y / max(r, 0.001));
          float c = cos(rot);
          float s = sin(rot);
          vec2 rq = vec2(q.x * c - q.y * s, q.x * s + q.y * c);
          vec2 a = abs(rq);
          return max(a.y, a.x * 0.8660254 + a.y * 0.5);
        }

        float ril_splinterTri(vec2 q, float lenSz, float widSz) {
          float ay = abs(q.y);
          float dBack = -lenSz * 0.72 - q.x;
          vec2 n = normalize(vec2(widSz, 1.72 * lenSz));
          float dSlope = dot(vec2(q.x - lenSz, ay), n);
          return max(dBack, dSlope);
        }

        vec3 evalLanceBody(vec2 uv, float time, float asp, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          float x = uv.x;
          float y = (uv.y - 0.5) * 2.0;
          float ay = abs(y);
          float wx = (x - 0.90) * asp * 2.0;

          // Linear faceted spearhead + twin swept crystal barbs + stabilizer fins
          float shaftBase = mix(0.052, 0.115, smoothstep(-3.90, -1.20, wx));
          float bodyW = (wx > -1.20) ? clamp(-wx * 0.118, 0.0, 0.142) : shaftBase;

          // Front swept crystal barb wing (-1.95 .. -0.78)
          float barb1T = clamp((-wx - 0.78) / 1.12, 0.0, 1.0);
          float barb1W = (wx < -0.78 && wx > -1.96)
                       ? mix(0.06, 0.27, smoothstep(0.0, 0.68, barb1T)) * (1.0 - smoothstep(0.76, 1.0, barb1T))
                       : 0.0;

          // Mid swept crystal barb wing (-2.85 .. -1.62)
          float barb2T = clamp((-wx - 1.62) / 1.20, 0.0, 1.0);
          float barb2W = (wx < -1.62 && wx > -2.86)
                       ? mix(0.05, 0.22, smoothstep(0.0, 0.65, barb2T)) * (1.0 - smoothstep(0.74, 1.0, barb2T))
                       : 0.0;

          // Rear stabilizer fin (-3.78 .. -2.92)
          float finT = clamp((-wx - 2.92) / 0.84, 0.0, 1.0);
          float finW = (wx < -2.92 && wx > -3.78)
                     ? mix(0.04, 0.15, smoothstep(0.0, 0.60, finT)) * (1.0 - smoothstep(0.75, 1.0, finT))
                     : 0.0;

          float spearHalfW = max(bodyW, max(barb1W, max(barb2W, finW)));
          float spearSpan = smoothstep(-4.15, -3.35, wx) * (1.0 - smoothstep(-0.02, 0.05, wx));
          float sdSpear = ay - spearHalfW;
          float bodyMask = (1.0 - smoothstep(-0.012, 0.016, sdSpear)) * spearSpan;
          float facetEdge = exp(-ril_sq(sdSpear / 0.018)) * spearSpan;

          // Internal flowing true hex honeycomb monocrystal lattice refraction
          float hexEdge = ril_hexEdgeDist(vec2(wx * 4.2 + time * 5.2, y * 5.2));
          float lattice = exp(-ril_sq(hexEdge / 0.055)) * bodyMask * 0.72;

          // 3D two-sided facet lighting
          float facetShade = mix(0.68, 1.24, smoothstep(-0.06, 0.06, y)) * mix(1.18, 0.72, clamp(ay / max(spearHalfW, 0.02), 0.0, 1.0));

          // Barb corner prism glints
          float g1 = exp(-(ril_sq((wx + 1.56) / 0.07) + ril_sq((ay - 0.25) / 0.045))) * 0.92;
          float g2 = exp(-(ril_sq((wx + 2.40) / 0.07) + ril_sq((ay - 0.20) / 0.042))) * 0.78;
          float barbGlint = (g1 + g2) * (0.78 + 0.22 * sin(time * 16.0));

          // High-pressure Mach node spine + spear tip plasma needle + rear trail splice core
          float machWave = pow(max(0.5 + 0.5 * sin(wx * 6.5 + time * 26.0), 0.0001), 3.0);
          float spine = exp(-ril_sq(ay / 0.026)) * spearSpan * (1.05 + 0.45 * machWave);
          float tipPlasma = exp(-(ril_sq((wx - 0.04) / 0.16) + ril_sq(ay / 0.028))) * 1.45
                          + exp(-(ril_sq((wx - 0.02) / 0.055) + ril_sq(ay / 0.16))) * 0.52;
          float rearSplice = exp(-ril_sq(ay / mix(0.11, 0.055, smoothstep(-4.6, -2.6, wx))))
                           * (1.0 - smoothstep(-2.5, -1.6, wx)) * smoothstep(-4.9, -3.5, wx) * 0.65;

          vec3 col = deepColor * (bodyMask * 0.55 * facetShade + rearSplice * 0.75)
                   + mainColor * (bodyMask * 0.72 * facetShade + facetEdge * 0.92 + lattice * 0.85 + spine * 0.68 + rearSplice * 0.65)
                   + coreColor * (facetEdge * 0.58 + lattice * 0.34 + spine * 1.12 + tipPlasma + barbGlint);
          return col;
        }

        vec3 evalLanceShock(vec2 uv, float time, float asp, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          float x = uv.x;
          float y = (uv.y - 0.5) * 2.0;
          float ay = abs(y);
          float wx = (x - 0.90) * asp * 2.0;
          float edgeY = 1.0 - smoothstep(0.80, 0.99, ay);
          float edgeX = smoothstep(0.0, 0.06, x) * (1.0 - smoothstep(0.95, 1.0, x));

          // Ultra-narrow Mach sonic boom cone (coneSlope1 = 0.185)
          float coneSlope1 = 0.185;
          float behindTip = max(0.08 - wx, 0.0);
          float coneY1 = behindTip * coneSlope1 + 0.028;
          float coneDist1 = abs(ay - coneY1) / sqrt(1.0 + coneSlope1 * coneSlope1);
          float coneSpan = smoothstep(-4.8, -3.4, wx) * (1.0 - smoothstep(0.02, 0.14, wx));
          float coneLine1 = exp(-ril_sq(coneDist1 / 0.016)) * coneSpan;
          float coneGlow1 = exp(-ril_sq(coneDist1 / 0.052)) * coneSpan * 0.48;

          // 2 periodic peeling Mach shock ripples
          float pulseLine = 0.0;
          float pulseGlow = 0.0;
          for (int j = 0; j < 2; j++) {
            float ph = fract(time * 1.85 + float(j) * 0.5);
            float apexX = mix(0.06, -0.78, ph);
            float slope = mix(0.185, 0.255, ph);
            float bDist = max(apexX - wx, 0.0);
            float cy = bDist * slope + 0.030;
            float cd = abs(ay - cy) / sqrt(1.0 + slope * slope);
            float pEnv = smoothstep(0.0, 0.14, ph) * (1.0 - smoothstep(0.65, 1.0, ph))
                       * smoothstep(-4.7, -3.3, wx) * (1.0 - smoothstep(apexX - 0.04, apexX + 0.08, wx));
            pulseLine += exp(-ril_sq(cd / 0.014)) * pEnv * 0.72;
            pulseGlow += exp(-ril_sq(cd / 0.045)) * pEnv * 0.34;
          }

          // Twin intertwined jagged high-voltage ice lightning arcs whipping backward
          float arcSpan = smoothstep(-4.7, -3.4, wx) * (1.0 - smoothstep(-0.35, 0.02, wx));
          float arcAmp = mix(0.07, 0.26, clamp(-wx / 3.8, 0.0, 1.0));
          float arcY1 = (sin(wx * 5.8 + time * 28.0) * 0.58 + sin(wx * 14.2 + time * 42.0 + 1.3) * 0.42) * arcAmp;
          float arcY2 = (-sin(wx * 6.2 + time * 30.0 + 0.8) * 0.55 + cos(wx * 13.5 + time * 39.0) * 0.45) * arcAmp;
          float arcGate1 = smoothstep(0.28, 0.78, 0.5 + 0.5 * sin(wx * 2.9 + time * 14.0));
          float arcGate2 = smoothstep(0.32, 0.82, 0.5 + 0.5 * sin(wx * 3.4 + time * 16.5 + 2.2));
          float arc1 = exp(-ril_sq((y - arcY1) / 0.012)) * arcSpan * arcGate1 * 0.88;
          float arc2 = exp(-ril_sq((y - arcY2) / 0.011)) * arcSpan * arcGate2 * 0.78;

          // Dual 3D perspective hex acceleration crystal rings (center-difference equal width)
          vec3 ringAcc = vec3(0.0);
          float rSpacing = 1.95;
          float rTravel = -time * 5.6;
          float baseCell = floor((wx - rTravel) / rSpacing);
          float eps = 0.003;
          for (int k = -1; k <= 1; k++) {
            float idx = baseCell + float(k);
            float cx = (idx + 0.5) * rSpacing + rTravel;
            if (cx > -0.35 || cx < -4.2) continue;
            float rLife = smoothstep(-4.2, -3.4, cx) * (1.0 - smoothstep(-0.65, -0.35, cx));
            float ringR = mix(0.22, 0.44, clamp(-cx / 3.6, 0.0, 1.0));
            float tiltX = ringR * 0.30;
            float dx = wx - cx;
            if (abs(dx) > ringR * 1.45) continue;

            float rot = idx * 0.55 + time * 1.1;
            float d0 = ril_hexProj(dx, y, tiltX, ringR, rot) - 1.0;
            float gx = (ril_hexProj(dx + eps, y, tiltX, ringR, rot) - ril_hexProj(dx - eps, y, tiltX, ringR, rot)) / (2.0 * eps);
            float gy = (ril_hexProj(dx, y + eps, tiltX, ringR, rot) - ril_hexProj(dx, y - eps, tiltX, ringR, rot)) / (2.0 * eps);
            float safeGrad = max(length(vec2(gx, gy)), 0.5);
            float distW = abs(d0) / safeGrad;
            float stroke = exp(-ril_sq(distW / 0.0145));
            float glow = exp(-ril_sq(distW / 0.040)) * 0.42;

            float dEcho = ril_hexProj(dx + tiltX * 0.52, y, tiltX * 0.80, ringR * 0.80, rot + 0.5236) - 1.0;
            float echo = exp(-ril_sq(abs(dEcho) / (safeGrad * 1.24) / 0.0115)) * 0.42;
            float depthSide = mix(0.46, 1.18, smoothstep(-tiltX * 0.72, tiltX * 0.72, dx));

            ringAcc += (deepColor * glow * 0.65 + mainColor * (stroke * 0.90 + glow * 0.55 + echo * 0.85) + coreColor * (stroke * 0.45 + echo * 0.25)) * depthSide * rLife;
          }

          // Streamlined cryogenic mist sheath tucked inside Mach cone
          float insideCone = 1.0 - smoothstep(-0.04, 0.10, ay - coneY1);
          float m1 = ril_vnoise(vec2(wx * 2.4 + time * 10.5, y * 4.2));
          float m2 = ril_vnoise(vec2(wx * 4.5 + time * 16.0 + m1 * 0.8, y * 6.8 - m1 * 0.6 + 2.4));
          float mistField = smoothstep(0.26, 0.82, m1 * 0.56 + m2 * 0.44);
          float mistDensity = insideCone * coneSpan * mistField * 0.46;

          // Dual-lane streaming translucent elongated ice splinters
          vec3 shardAcc = vec3(0.0);
          float sScale = 3.2;
          float sx = wx * sScale + time * 18.0;
          float baseIx = floor(sx);
          float fx = fract(sx);
          for (int dx = -1; dx <= 1; dx++) {
            float ix = baseIx + float(dx);
            float h0 = ril_hash(vec2(ix, 2.71));
            if (h0 < 0.20) continue;
            float h1 = ril_hash(vec2(ix, 11.13));
            float h2 = ril_hash(vec2(ix, 23.47));
            float side = (h1 > 0.5) ? 1.0 : -1.0;
            float py = side * mix(0.10, max(coneY1 * 1.06, 0.16), fract(h1 * 2.0));
            float px = float(dx) + 0.18 + h2 * 0.64;
            vec2 q = vec2((fx - px) / sScale, y - py);
            float lenSz = mix(0.036, 0.068, h0);
            float widSz = lenSz * 0.30;
            float sd = ril_splinterTri(q, lenSz, widSz);
            float fill = (1.0 - smoothstep(-0.002, 0.0035, sd)) * 0.56;
            float rim = exp(-ril_sq(sd / 0.0034));
            shardAcc += (deepColor * fill * 0.60 + mainColor * (fill * 0.80 + rim * 0.90) + coreColor * rim * 0.65) * coneSpan * mix(0.55, 1.0, h0);
          }

          vec3 col = deepColor * (coneGlow1 * 0.82 + pulseGlow * 0.78 + mistDensity * 0.92)
                   + mainColor * (coneLine1 * 0.94 + coneGlow1 * 0.54 + pulseLine * 0.86 + (arc1 + arc2) * 0.88 + mistDensity * 0.64)
                   + coreColor * (coneLine1 * 0.60 + pulseLine * 0.42 + (arc1 + arc2) * 0.55 + mistDensity * m2 * 0.22);
          return (col + ringAcc * 0.62 + shardAcc * 0.85) * edgeX * edgeY;
        }

        void main() {
          float asp = max(u_aspect, 1.0);

          vec3 hdr = evalLanceBody(v_uv, u_time, asp, u_coreColor, u_mainColor, u_deepColor)
                   + evalLanceShock(v_uv, u_time, asp, u_coreColor, u_mainColor, u_deepColor);

          float ex = smoothstep(0.0, 0.030, v_uv.x) * (1.0 - smoothstep(0.965, 1.0, v_uv.x));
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
