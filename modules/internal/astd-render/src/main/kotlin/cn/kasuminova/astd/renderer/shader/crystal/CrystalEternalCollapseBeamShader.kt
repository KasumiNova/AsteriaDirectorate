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

object CrystalEternalCollapseBeamShader {

    const val DEFAULT_WIDTH_SCALE = 1.0f
    const val DEFAULT_ALPHA = 1.0f
    const val DEFAULT_INTENSITY = 1.0f
    const val DEFAULT_RENDER_ORDER = 116

    val DEFAULT_CORE_COLOR = ShaderUniformValue.Vec3(0.92f, 0.89f, 1.0f)
    val DEFAULT_MAIN_COLOR = ShaderUniformValue.Vec3(0.64f, 0.42f, 1.0f)
    val DEFAULT_DEEP_COLOR = ShaderUniformValue.Vec3(0.30f, 0.14f, 0.82f)

    private const val EFFECT_ID = "astd_hy_eternal_collapse_beam"
    private const val PROGRAM_ID = "astd_hy_eternal_collapse_beam_program"
    private const val STALE_AFTER_SECONDS = 0.16f

    private val UNIFORMS = ShaderUniformSchema(
        listOf(
            ShaderUniformDefinition("aspect", ShaderUniformType.Float),
            ShaderUniformDefinition("widthScale", ShaderUniformType.Float),
            ShaderUniformDefinition("alpha", ShaderUniformType.Float),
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
        geometry = ShaderGeometrySpec.OrientedQuad(halfWidthWorld = 600f, halfHeightWorld = 64f),
        material = ShaderMaterialSpec(ShaderBlendMode.Additive),
        uniformSchema = UNIFORMS,
        layer = ShaderEffectLayer.AboveParticles,
        lifetimeSeconds = 1f,
        staleAfterSeconds = STALE_AFTER_SECONDS,
        renderRadius = 604f,
    )

    fun upsert(
        engine: CombatEngineAPI,
        instanceId: String,
        center: Vector2f,
        facing: Float,
        halfWidthWorld: Float,
        halfHeightWorld: Float,
        aspect: Float,
        widthScale: Float = DEFAULT_WIDTH_SCALE,
        alpha: Float = DEFAULT_ALPHA,
        intensity: Float = DEFAULT_INTENSITY,
        coreColor: ShaderUniformValue.Vec3 = DEFAULT_CORE_COLOR,
        mainColor: ShaderUniformValue.Vec3 = DEFAULT_MAIN_COLOR,
        deepColor: ShaderUniformValue.Vec3 = DEFAULT_DEEP_COLOR,
        renderOrder: Int = DEFAULT_RENDER_ORDER,
    ): ShaderHandle {
        require(facing.isFinite()) { "Eternal collapse beam facing must be finite: $facing" }
        require(halfWidthWorld.isFinite()) { "Eternal collapse beam halfWidthWorld must be finite: $halfWidthWorld" }
        require(halfHeightWorld.isFinite()) { "Eternal collapse beam halfHeightWorld must be finite: $halfHeightWorld" }
        require(aspect.isFinite()) { "Eternal collapse beam aspect must be finite: $aspect" }
        require(widthScale.isFinite()) { "Eternal collapse beam widthScale must be finite: $widthScale" }
        require(alpha.isFinite()) { "Eternal collapse beam alpha must be finite: $alpha" }
        require(intensity.isFinite()) { "Eternal collapse beam intensity must be finite: $intensity" }

        val safeHalfWidth = halfWidthWorld.coerceAtLeast(1f)
        val safeHalfHeight = halfHeightWorld.coerceAtLeast(1f)
        val safeAspect = aspect.coerceAtLeast(1f)
        val safeWidthScale = widthScale.coerceIn(0.08f, 2.5f)
        val safeAlpha = alpha.coerceIn(0f, 1f)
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
                    "widthScale" to ShaderUniformValue.FloatValue(safeWidthScale),
                    "alpha" to ShaderUniformValue.FloatValue(safeAlpha),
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
        uniform float u_widthScale;
        uniform float u_alpha;
        uniform float u_intensity;
        uniform vec3 u_coreColor;
        uniform vec3 u_mainColor;
        uniform vec3 u_deepColor;

        varying vec2 v_uv;

        float ecb_sq(float v) {
          return v * v;
        }

        float ecb_hash(vec2 p) {
          p = fract(p * vec2(127.1, 311.7));
          p += dot(p, p + 34.23);
          return fract(p.x * p.y);
        }

        float ecb_vnoise(vec2 p) {
          vec2 i = floor(p);
          vec2 f = fract(p);
          vec2 u = f * f * (3.0 - 2.0 * f);
          float a = ecb_hash(i);
          float b = ecb_hash(i + vec2(1.0, 0.0));
          float c = ecb_hash(i + vec2(0.0, 1.0));
          float d = ecb_hash(i + vec2(1.0, 1.0));
          return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        float ecb_hexProj(float dx, float y, float tiltX, float r, float rot) {
          vec2 q = vec2(dx / max(tiltX, 0.001), y / max(r, 0.001));
          float c = cos(rot);
          float s = sin(rot);
          vec2 rq = vec2(q.x * c - q.y * s, q.x * s + q.y * c);
          vec2 a = abs(rq);
          return max(a.y, a.x * 0.8660254 + a.y * 0.5);
        }

        vec3 evalCollapseCore(vec2 uv, float time, float asp, float ws, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          float x = uv.x;
          float y = (uv.y - 0.5) * 2.0;
          float ay = abs(y);
          float wx = (x - 0.032) * asp * 2.0;
          float ringScale = mix(0.35, 1.0, clamp(ws, 0.0, 1.0)) * max(ws, 1.0);

          // Smooth axial envelope: crisp muzzle start, clean soft right-end feather (no end ring)
          float muzzleIn = smoothstep(0.008, 0.036, x);
          float endOut = 1.0 - smoothstep(0.90, 0.994, x);
          float axialEnv = muzzleIn * endOut;
          float edgeY = 1.0 - smoothstep(0.84, 0.99, ay);

          // Reverse-flowing dark-purple entropy crack veins carved through the dense beam core
          float veinN1 = ecb_vnoise(vec2(wx * 2.4 + time * 14.0, (y / max(ws, 0.08)) * 7.2));
          float veinN2 = ecb_vnoise(vec2(wx * 5.6 + time * 24.0 + veinN1 * 1.4, (y / max(ws, 0.08)) * 13.5 - veinN1 * 0.9));
          float crackRidge = abs(veinN1 * 0.58 + veinN2 * 0.42 - 0.50);
          float darkCrack = 1.0 - 0.48 * (1.0 - smoothstep(0.015, 0.095, crackRidge));

          // Dense cold-white / electric-purple twin containment walls flowing backward toward muzzle
          float pulse = 0.86 + 0.14 * sin(wx * 3.8 + time * 18.0)
                      + 0.09 * sin(wx * 9.2 + time * 31.0 + 1.1);
          float coreHot = exp(-ecb_sq(ay / max(0.044 * ws, 0.0020))) * pulse * darkCrack;
          float coreBody = exp(-ecb_sq(ay / max(0.125 * ws, 0.0055))) * pulse;

          float wallOffset = (0.118 + 0.014 * sin(wx * 2.8 + time * 12.5)) * ws;
          float twinWall = exp(-ecb_sq((ay - wallOffset) / max(0.022 * ws, 0.0025))) * (0.76 + 0.24 * sin(wx * 6.4 + time * 22.0));
          float outerSheath = exp(-pow(max(ay / max(0.26 * ws, 0.012), 0.0001), 1.85)) * (0.58 + 0.42 * veinN1);

          // Double-helix reverse siphon filaments spiraling back into muzzle
          float hPhase1 = wx * 1.55 + time * 11.5;
          float hPhase2 = hPhase1 + 3.1415926;
          float hAmp = 0.215 * ws * mix(0.84, 1.10, smoothstep(0.05, 0.85, x));
          float hy1 = sin(hPhase1) * hAmp;
          float hy2 = sin(hPhase2) * hAmp;
          float hz1 = mix(0.45, 1.15, 0.5 + 0.5 * cos(hPhase1));
          float hz2 = mix(0.45, 1.15, 0.5 + 0.5 * cos(hPhase2));
          float hLineW = max(0.018 * ws, 0.0026);
          float hGlowW = max(0.054 * ws, 0.008);
          float helix1 = exp(-ecb_sq((y - hy1) / hLineW)) * hz1 * 0.84;
          float helix2 = exp(-ecb_sq((y - hy2) / hLineW)) * hz2 * 0.84;
          float helixGlow = (exp(-ecb_sq((y - hy1) / hGlowW)) * hz1 + exp(-ecb_sq((y - hy2) / hGlowW)) * hz2) * 0.26;

          // Left-end muzzle six-ray focus flare ONLY (zero right-end glow ring)
          vec2 mp = vec2(wx, y);
          float mr = length(mp);
          float mang = (mr > 0.0001) ? atan(mp.y, mp.x) : 0.0;
          float muzzleSpot = exp(-ecb_sq(mr / max(0.145 * ringScale, 0.026))) * 1.32;
          float muzzleRays = pow(max(0.5 + 0.5 * cos(mang * 6.0), 0.0001), 16.0)
                           * exp(-ecb_sq(mr / max(0.44 * ringScale, 0.08))) * smoothstep(-0.28, 0.02, wx) * 1.05;
          float muzzleThroat = exp(-ecb_sq(y / max((0.08 + max(wx, 0.0) * 0.16) * ringScale, 0.012)))
                             * smoothstep(-0.08, 0.04, wx) * exp(-max(wx, 0.0) / 0.78) * 0.58;

          vec3 col = deepColor * (outerSheath * 0.76 + helixGlow * 0.78 + muzzleThroat * 0.55)
                   + mainColor * (coreBody * 0.90 + twinWall * 0.98 + outerSheath * 0.56 + (helix1 + helix2) * 0.92 + muzzleRays * 0.84 + muzzleThroat * 0.52)
                   + coreColor * (coreHot * 1.56 + twinWall * 0.56 + (helix1 + helix2) * 0.54 + muzzleSpot + muzzleRays * 0.72);
          return col * axialEnv * edgeY;
        }

        vec3 evalCollapseRingsAndNeedles(vec2 uv, float time, float asp, float ws, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          float x = uv.x;
          float y = (uv.y - 0.5) * 2.0;
          float wx = (x - 0.032) * asp * 2.0;
          float ringScale = mix(0.35, 1.0, clamp(ws, 0.0, 1.0)) * max(ws, 1.0);
          float shardSpan = mix(0.45, 1.0, clamp(ws, 0.0, 1.0)) * max(ws, 1.0);

          float axialEnv = smoothstep(0.014, 0.064, x) * (1.0 - smoothstep(0.88, 0.985, x));
          float edgeY = 1.0 - smoothstep(0.84, 0.99, abs(y));

          // Reverse-flowing 3D hex / dodecagonal prism rings (density -33%: spacing = 2.52)
          vec3 ringAcc = vec3(0.0);
          float spacing = 2.52;
          float travel = time * 6.8;
          float uRing = wx + travel;
          float baseCell = floor(uRing / spacing);
          float eps = 0.0025;

          for (int k = -1; k <= 1; k++) {
            float idx = baseCell + float(k);
            float cx = (idx + 0.5) * spacing - travel;
            float nx = cx / max(asp * 2.0, 2.0) + 0.032;
            if (nx < 0.02 || nx > 0.94) continue;

            float life = smoothstep(0.03, 0.10, nx) * (1.0 - smoothstep(0.82, 0.94, nx));
            if (life <= 0.001) continue;

            float ringR = mix(0.28, 0.44, smoothstep(0.04, 0.88, nx)) * ringScale;
            float tiltX = ringR * 0.30;
            float dx = wx - cx;
            if (abs(dx) > ringR * 1.55) continue;

            float rot = idx * 0.52 - time * 0.95;
            float d0 = ecb_hexProj(dx, y, tiltX, ringR, rot) - 1.0;
            float gx = (ecb_hexProj(dx + eps, y, tiltX, ringR, rot) - ecb_hexProj(dx - eps, y, tiltX, ringR, rot)) / (2.0 * eps);
            float gy = (ecb_hexProj(dx, y + eps, tiltX, ringR, rot) - ecb_hexProj(dx, y - eps, tiltX, ringR, rot)) / (2.0 * eps);
            float safeGrad = max(length(vec2(gx, gy)), 0.5);
            float distW = abs(d0) / safeGrad;

            vec2 q = vec2(dx / max(tiltX, 0.001), y / max(ringR, 0.001));
            float cRot = cos(rot);
            float sRot = sin(rot);
            vec2 rq = vec2(q.x * cRot - q.y * sRot, q.x * sRot + q.y * cRot);
            float ang = (length(rq) > 0.0001) ? atan(rq.y, rq.x) : 0.0;
            float corner = pow(max(0.5 + 0.5 * cos(ang * 6.0), 0.0001), 7.0);
            float depthSide = mix(0.46, 1.18, smoothstep(-tiltX * 0.72, tiltX * 0.72, dx));

            float stroke = exp(-ecb_sq(distW / 0.0175));
            float glow = exp(-ecb_sq(distW / 0.048)) * 0.45;

            // Odd rings carry a 30-degree offset inner dodecagonal prism ring
            float isOdd = step(0.5, mod(abs(idx), 2.0));
            float innerStroke = 0.0;
            if (isOdd > 0.5) {
              float dIn = ecb_hexProj(dx, y, tiltX * 0.80, ringR * 0.80, rot + 0.5236) - 1.0;
              innerStroke = exp(-ecb_sq(abs(dIn) / max(safeGrad * 1.25, 0.5) / 0.013)) * 0.68;
            }

            vec3 rCol = deepColor * (glow * 0.78)
                      + mainColor * (stroke * 0.94 + glow * 0.58 + innerStroke * 0.86)
                      + coreColor * (stroke * (0.44 + 0.78 * corner) + innerStroke * 0.42);
            ringAcc += rCol * depthSide * life;
          }

          // Unclipped neighbor-cell reverse-flowing micro crystal needles
          vec3 needleAcc = vec3(0.0);
          float laneScale = 4.2;
          float sx = wx * laneScale + time * 19.5;
          float baseIx = floor(sx);
          float fx = fract(sx);

          for (int dCell = -1; dCell <= 1; dCell++) {
            float ix = baseIx + float(dCell);
            float h0 = ecb_hash(vec2(ix, 3.17));
            if (h0 < 0.24) continue;
            float h1 = ecb_hash(vec2(ix, 11.41));
            float h2 = ecb_hash(vec2(ix, 23.79));

            float side = (h1 > 0.5) ? 1.0 : -1.0;
            float py = side * mix(0.10, 0.50, fract(h1 * 2.0)) * shardSpan;
            float px = float(dCell) + 0.18 + h2 * 0.64;
            float ddx = fx - px;
            float ddy = y - py;

            // Reverse-streaming tail points toward +x as needle races toward muzzle (-x)
            float tailW = (ddx > 0.0) ? 0.34 : 0.055;
            float needle = exp(-(ecb_sq(ddx / tailW) + ecb_sq(ddy / 0.0085)));
            float glint = exp(-(abs(ddx) / 0.036 + abs(ddy) / 0.016));
            float twinkle = 0.58 + 0.42 * sin(time * 21.0 + ix * 5.7);

            needleAcc += (mainColor * needle * 0.82 + coreColor * glint * 1.08) * twinkle * mix(0.48, 1.0, h0);
          }

          return (ringAcc * 0.72 + needleAcc * 0.74) * axialEnv * edgeY;
        }

        vec3 evalCollapseMist(vec2 uv, float time, float asp, float ws, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          float x = uv.x;
          float y = (uv.y - 0.5) * 2.0;
          float ay = abs(y);
          float wx = (x - 0.032) * asp * 2.0;
          float mistSpan = mix(0.45, 1.0, clamp(ws, 0.0, 1.0)) * max(ws, 1.0);

          float axialEnv = smoothstep(0.012, 0.072, x) * (1.0 - smoothstep(0.86, 0.99, x));
          float edgeY = 1.0 - smoothstep(0.76, 0.99, ay);

          // Progressive mist expansion envelope (prevents sudden flash on ignition)
          float mistGrow = smoothstep(0.0, 0.38, time);
          float mistWave = smoothstep(0.0, 0.26, time - x * 0.14);
          float mistAlphaIn = smoothstep(0.0, 0.30, time) * mix(0.20, 1.0, mistWave);

          float spread = mix(0.44, 0.68, smoothstep(0.04, 0.88, x)) * mistSpan * mix(0.26, 1.0, mistGrow);
          float ny = y / max(spread, 0.06);
          float sideSign = (y >= 0.0) ? 1.0 : -1.0;

          vec2 p1 = vec2(wx * 1.15 + time * 6.4, ny * 2.15 + sideSign * wx * 0.14);
          float n1 = ecb_vnoise(p1);
          float n1Detail = ecb_vnoise(p1 * 2.25 + vec2(time * 3.1, 3.3 + n1 * 0.72));
          float wispField = n1 * 0.56 + n1Detail * 0.44;

          vec2 p2 = vec2(wx * 0.62 + time * 3.2 + 4.7, ny * 1.38 + sideSign * (time * 0.65 + wx * 0.10));
          float n2 = ecb_vnoise(p2);
          float n2Curl = ecb_vnoise(p2 * 2.0 + vec2(n1 * 1.1, -n1 * 0.9));
          float cloudField = n2 * 0.48 + n2Curl * 0.52;

          float mistBillow = smoothstep(0.22, 0.80, wispField * 0.48 + cloudField * 0.52);
          float coreCarve = mix(0.40, 1.0, smoothstep(0.05 * ws, 0.22 * ws + 0.01, ay));
          float radialSoft = exp(-pow(max(ay / max(spread * 0.96, 0.06), 0.0001), 1.65));
          float density = radialSoft * mistBillow * coreCarve * 0.58;

          vec3 col = deepColor * (density * 1.02)
                   + mainColor * (density * 0.56)
                   + coreColor * (density * n2Curl * 0.18);
          return col * axialEnv * edgeY * mistAlphaIn;
        }

        void main() {
          float asp = max(u_aspect, 1.0);
          float ws = clamp(u_widthScale, 0.08, 2.5);
          float beamAlpha = clamp(u_alpha, 0.0, 1.0);

          vec3 hdr = evalCollapseCore(v_uv, u_time, asp, ws, u_coreColor, u_mainColor, u_deepColor)
                   + evalCollapseRingsAndNeedles(v_uv, u_time, asp, ws, u_coreColor, u_mainColor, u_deepColor)
                   + evalCollapseMist(v_uv, u_time, asp, ws, u_coreColor, u_mainColor, u_deepColor);

          float ex = smoothstep(0.0, 0.022, v_uv.x) * (1.0 - smoothstep(0.978, 1.0, v_uv.x));
          float ey = 1.0 - smoothstep(0.78, 0.99, abs(v_uv.y * 2.0 - 1.0));
          float edgeMask = ex * ey;

          vec3 c = max(hdr, vec3(0.0)) * max(u_intensity, 0.0) * beamAlpha * edgeMask;
          vec3 shoulder = c / (1.0 + 0.18 * max(c - vec3(1.0), vec3(0.0)));
          vec3 target = clamp(mix(c, shoulder, step(vec3(1.0), c)), 0.0, 1.0);

          float outAlpha = max(target.r, max(target.g, target.b));
          vec3 outRgb = (outAlpha > 0.0005) ? clamp(target / outAlpha, 0.0, 1.0) : vec3(0.0);
          gl_FragColor = vec4(outRgb, outAlpha);
        }
    """
}
