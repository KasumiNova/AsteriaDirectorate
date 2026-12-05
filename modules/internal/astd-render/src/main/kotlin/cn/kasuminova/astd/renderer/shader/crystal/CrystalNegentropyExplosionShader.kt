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

object CrystalNegentropyExplosionShader {

    const val DEFAULT_DURATION_SECONDS = 1.40f
    const val DEFAULT_INTENSITY = 0.98f
    const val DEFAULT_RENDER_ORDER = 225

    val DEFAULT_CORE_COLOR = ShaderUniformValue.Vec3(0.92f, 0.89f, 1.0f)
    val DEFAULT_MAIN_COLOR = ShaderUniformValue.Vec3(0.64f, 0.42f, 1.0f)
    val DEFAULT_DEEP_COLOR = ShaderUniformValue.Vec3(0.30f, 0.14f, 0.82f)

    private const val EFFECT_ID = "astd_hy_negentropy_explosion"
    private const val PROGRAM_ID = "astd_hy_negentropy_explosion_program"

    private val UNIFORMS = ShaderUniformSchema(
        listOf(
            ShaderUniformDefinition("duration", ShaderUniformType.Float),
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
        geometry = ShaderGeometrySpec.WorldQuad(300f),
        material = ShaderMaterialSpec(ShaderBlendMode.Additive),
        uniformSchema = UNIFORMS,
        layer = ShaderEffectLayer.AboveParticles,
        lifetimeSeconds = DEFAULT_DURATION_SECONDS,
        staleAfterSeconds = DEFAULT_DURATION_SECONDS,
        renderRadius = 300f,
    )

    fun emit(
        engine: CombatEngineAPI,
        center: Vector2f,
        radius: Float,
        durationSeconds: Float = DEFAULT_DURATION_SECONDS,
        intensity: Float = DEFAULT_INTENSITY,
        coreColor: ShaderUniformValue.Vec3 = DEFAULT_CORE_COLOR,
        mainColor: ShaderUniformValue.Vec3 = DEFAULT_MAIN_COLOR,
        deepColor: ShaderUniformValue.Vec3 = DEFAULT_DEEP_COLOR,
        renderOrder: Int = DEFAULT_RENDER_ORDER,
    ) {
        require(radius.isFinite()) { "Negentropy explosion radius must be finite: $radius" }
        require(durationSeconds.isFinite()) { "Negentropy explosion durationSeconds must be finite: $durationSeconds" }
        require(intensity.isFinite()) { "Negentropy explosion intensity must be finite: $intensity" }

        val safeRadius = radius.coerceAtLeast(32f)
        val safeDuration = durationSeconds.coerceAtLeast(0.20f)
        val safeIntensity = intensity.coerceAtLeast(0f)

        val runtime = CombatShaderRuntime.ensure(engine)
        runtime.sink.emit(
            spec = BASE_SPEC.copy(
                geometry = ShaderGeometrySpec.WorldQuad(safeRadius),
                lifetimeSeconds = safeDuration,
                staleAfterSeconds = safeDuration,
                renderRadius = safeRadius,
            ),
            center = Vector2f(center),
            facing = 0f,
            uniforms = ShaderUniformSet(
                UNIFORMS,
                mapOf(
                    "duration" to ShaderUniformValue.FloatValue(safeDuration),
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
        uniform float u_intensity;
        uniform vec3 u_coreColor;
        uniform vec3 u_mainColor;
        uniform vec3 u_deepColor;

        varying vec2 v_uv;

        float nbe_sq(float v) {
          return v * v;
        }

        vec2 nbe_rot2(vec2 p, float a) {
          float c = cos(a);
          float s = sin(a);
          return vec2(p.x * c - p.y * s, p.x * s + p.y * c);
        }

        float nbe_hexDist(vec2 p) {
          vec2 q = abs(p);
          return max(q.y, q.x * 0.8660254 + q.y * 0.5);
        }

        float nbe_hash(vec2 p) {
          p = fract(p * vec2(127.1, 311.7));
          p += dot(p, p + 34.23);
          return fract(p.x * p.y);
        }

        float nbe_vnoise(vec2 p) {
          vec2 i = floor(p);
          vec2 f = fract(p);
          vec2 u = f * f * (3.0 - 2.0 * f);
          float a = nbe_hash(i);
          float b = nbe_hash(i + vec2(1.0, 0.0));
          float c = nbe_hash(i + vec2(0.0, 1.0));
          float d = nbe_hash(i + vec2(1.0, 1.0));
          return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        float nbe_hexEdgeDist(vec2 p) {
          vec2 r = vec2(1.0, 1.7320508);
          vec2 h = r * 0.5;
          vec2 a = mod(p, r) - h;
          vec2 b = mod(p - h, r) - h;
          vec2 gv = (dot(a, a) < dot(b, b)) ? a : b;
          vec2 q = abs(vec2(gv.y, gv.x));
          float hd = max(q.y, q.x * 0.8660254 + q.y * 0.5);
          return abs(0.5 - hd);
        }

        vec3 evalBlastCore(vec2 p, float prog, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          float r = length(p);
          float ang = (r > 0.0001) ? atan(p.y, p.x) : 0.0;

          // Stage 1 (0.00..0.16): cryogenic implosion ring + 6 centripetal needles + detonation flash
          float tIn = clamp(prog / 0.16, 0.0, 1.0);
          float inEnv = smoothstep(0.0, 0.03, prog) * (1.0 - smoothstep(0.13, 0.21, prog));
          float inR = mix(0.56, 0.04, pow(max(tIn, 0.0001), 1.45));
          float inRing = exp(-nbe_sq((r - inR) / 0.015)) * inEnv * 1.10;
          float inGlow = exp(-nbe_sq((r - inR) / 0.046)) * inEnv * 0.48;
          float inNeedles = pow(max(0.5 + 0.5 * cos(ang * 6.0), 0.0001), 22.0)
                          * smoothstep(0.02, 0.14, r) * (1.0 - smoothstep(inR * 0.85, inR + 0.18, r)) * inEnv * 1.05;
          float coreFlash = exp(-nbe_sq(r / mix(0.06, 0.26, clamp((prog - 0.10) / 0.14, 0.0, 1.0))))
                          * smoothstep(0.09, 0.15, prog) * (1.0 - smoothstep(0.16, 0.30, prog)) * 1.65;

          // Stage 2/3 (0.12..1.00): cold-front dual event horizon + decelerating hex time-dial rings
          float tField = clamp((prog - 0.12) / 0.88, 0.0, 1.0);
          float fieldEnv = smoothstep(0.10, 0.20, prog) * (1.0 - smoothstep(0.76, 1.0, prog));

          float hTarget = mix(0.10, 0.34, pow(max(tField, 0.0001), 0.42))
                        * mix(1.0, 0.86, smoothstep(0.60, 1.0, prog));
          float hDist = r - hTarget;
          float horizonMain = exp(-nbe_sq(hDist / 0.0095)) * fieldEnv * 1.20;
          float horizonGlow = exp(-nbe_sq(hDist / 0.036)) * fieldEnv * 0.45;
          float horizonInner = exp(-nbe_sq((hDist + 0.026) / 0.0065)) * fieldEnv * 0.82;
          float centerStar = exp(-nbe_sq(r / 0.024)) * fieldEnv * 0.92;

          float dialDecel = 1.0 - pow(max(1.0 - tField, 0.0001), 2.4);
          vec2 dp1 = nbe_rot2(p, dialDecel * 0.62);
          float dh1 = nbe_hexDist(dp1);
          float dr1 = hTarget * 1.24;
          float angD1 = (length(dp1) > 0.0001) ? atan(dp1.y, dp1.x) : 0.0;
          float tickMask1 = 0.38 + 0.62 * smoothstep(0.22, 0.48, 0.5 + 0.5 * cos(angD1 * 12.0));
          float dial1 = exp(-nbe_sq((dh1 - dr1) / 0.0095)) * tickMask1 * fieldEnv * 0.88;

          vec2 dp2 = nbe_rot2(p, -dialDecel * 0.48 + 0.5236);
          float dh2 = nbe_hexDist(dp2);
          float dr2 = hTarget * 0.78;
          float angD2 = (length(dp2) > 0.0001) ? atan(dp2.y, dp2.x) : 0.0;
          float cornerD2 = pow(max(0.5 + 0.5 * cos(angD2 * 6.0), 0.0001), 7.0);
          float dial2 = exp(-nbe_sq((dh2 - dr2) / 0.0085)) * fieldEnv * 0.78;

          // 6 burst star rays
          float rayEnv = smoothstep(0.11, 0.17, prog) * (1.0 - smoothstep(0.28, 0.54, prog));
          float rayLen = mix(0.16, 0.72, clamp((prog - 0.11) / 0.28, 0.0, 1.0));
          float starRays = pow(max(0.5 + 0.5 * cos(ang * 6.0), 0.0001), 28.0)
                         * exp(-nbe_sq(r / max(rayLen, 0.08))) * rayEnv * 1.15;

          return deepColor * (inGlow * 0.80 + horizonGlow * 0.75)
               + mainColor * (inRing * 0.90 + inNeedles * 0.82 + horizonMain * 0.85 + horizonGlow * 0.55 + dial1 * 0.92 + dial2 * 0.84 + starRays * 0.78)
               + coreColor * (inRing * 0.55 + inNeedles * 0.52 + coreFlash + horizonMain * 0.65 + horizonInner * 0.85 + centerStar + dial2 * cornerD2 * 0.72 + starRays * 0.68);
        }

        vec3 evalBlastWave(vec2 p, float prog, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          float r = length(p);
          float tWave = clamp((prog - 0.10) / 0.56, 0.0, 1.0);
          float waveEnv = smoothstep(0.10, 0.16, prog) * (1.0 - smoothstep(0.50, 0.74, prog));
          float waveR = mix(0.08, 0.90, pow(max(tWave, 0.0001), 0.52));

          // Kinetic shock ring
          float shockLine = exp(-nbe_sq((r - waveR) / 0.016)) * waveEnv * 1.18;
          float shockGlow = exp(-nbe_sq((r - waveR) / 0.058)) * waveEnv * 0.52;

          // Dual 30-deg offset hex prism blast rings (12 corner glints)
          float hexSpin = 0.18 * (1.0 - pow(max(1.0 - tWave, 0.0001), 2.0));
          vec2 hpA = nbe_rot2(p, hexSpin);
          vec2 hpB = nbe_rot2(p, hexSpin + 0.5236);
          float hdA = nbe_hexDist(hpA);
          float hdB = nbe_hexDist(hpB);
          float hrA = waveR * 0.93;
          float hrB = waveR * 0.84;

          float angA = (length(hpA) > 0.0001) ? atan(hpA.y, hpA.x) : 0.0;
          float angB = (length(hpB) > 0.0001) ? atan(hpB.y, hpB.x) : 0.0;
          float glintA = pow(max(0.5 + 0.5 * cos(angA * 6.0), 0.0001), 8.0);
          float glintB = pow(max(0.5 + 0.5 * cos(angB * 6.0), 0.0001), 8.0);

          float hexRingA = exp(-nbe_sq((hdA - hrA) / 0.0125)) * waveEnv * 0.92;
          float hexRingB = exp(-nbe_sq((hdB - hrB) / 0.0115)) * waveEnv * 0.78;
          float cornerSpark = (hexRingA * glintA + hexRingB * glintB) * 1.05;

          // True hex honeycomb spherical dome mesh (transposed gv, zero checkerboard artifact)
          float domeZ = sqrt(max(1.0 - r * r * 0.82, 0.08));
          vec2 domeUv = (p / (domeZ * 0.55 + 0.45)) * 5.2;
          float hexEdge = nbe_hexEdgeDist(domeUv);
          float domeBand = smoothstep(waveR * 0.36, waveR * 0.92, r) * (1.0 - smoothstep(waveR * 0.94, waveR * 1.06, r));
          float domeGrid = exp(-nbe_sq(hexEdge / 0.026)) * domeBand * waveEnv * 0.68;

          // Secondary harmonic rebound ring
          float tEcho = clamp((prog - 0.24) / 0.56, 0.0, 1.0);
          float echoEnv = smoothstep(0.24, 0.34, prog) * (1.0 - smoothstep(0.62, 0.88, prog));
          float echoR = mix(0.14, 0.78, pow(max(tEcho, 0.0001), 0.58));
          float echoLine = exp(-nbe_sq((r - echoR) / 0.014)) * echoEnv * 0.72;
          float echoGlow = exp(-nbe_sq((r - echoR) / 0.044)) * echoEnv * 0.34;

          return deepColor * (shockGlow * 0.82 + echoGlow * 0.80 + domeGrid * 0.45)
               + mainColor * (shockLine * 0.92 + shockGlow * 0.54 + (hexRingA + hexRingB) * 0.88 + domeGrid * 0.90 + echoLine * 0.85)
               + coreColor * (shockLine * 0.68 + (hexRingA + hexRingB) * 0.42 + cornerSpark + domeGrid * 0.34 + echoLine * 0.40);
        }

        vec3 evalBlastShards(vec2 p, float prog, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          float r = length(p);

          // Progressive decelerating swirling indigo-purple cryo mist (no abrupt flash)
          float mistGrow = smoothstep(0.10, 0.44, prog);
          float mistEnv = smoothstep(0.12, 0.36, prog) * (1.0 - smoothstep(0.66, 1.0, prog));
          float mistRadius = mix(0.16, 0.78, mistGrow);
          float swirl = (1.0 - pow(max(1.0 - prog, 0.0001), 2.1)) * 0.85;
          vec2 mp = nbe_rot2(p, swirl);

          float n1 = nbe_vnoise(mp * 3.8 + vec2(prog * 1.2, -prog * 0.9));
          float n2 = nbe_vnoise(mp * 7.2 + vec2(n1 * 1.1, -n1 * 0.85) + 2.7);
          float mistField = smoothstep(0.24, 0.82, n1 * 0.55 + n2 * 0.45);
          float mistRadial = exp(-pow(max(r / max(mistRadius, 0.10), 0.0001), 1.80));
          float mistDensity = mistRadial * mistField * mistEnv * 0.56;

          vec3 mistCol = deepColor * (mistDensity * 0.96)
                       + mainColor * (mistDensity * 0.62)
                       + coreColor * (mistDensity * n2 * 0.22);

          // 18 elongated purple crystal splinters bursting outward then decelerating into stasis
          vec3 shardAcc = vec3(0.0);
          float tSh = clamp((prog - 0.11) / 0.78, 0.0, 1.0);
          float shEnv = smoothstep(0.11, 0.18, prog) * (1.0 - smoothstep(0.66, 0.96, prog));
          float decel = 1.0 - pow(max(1.0 - tSh, 0.0001), 3.2);

          for (int i = 0; i < 18; i++) {
            float fi = float(i);
            float h1 = nbe_hash(vec2(fi, 3.17));
            float h2 = nbe_hash(vec2(fi, 11.41));
            float h3 = nbe_hash(vec2(fi, 23.79));

            float ang = (fi / 18.0) * 6.283185 + (h1 - 0.5) * 0.28;
            float dist = mix(0.06, mix(0.46, 0.84, h2), decel);
            vec2 uDir = vec2(cos(ang), sin(ang));
            vec2 vDir = vec2(-uDir.y, uDir.x);
            vec2 rel = p - uDir * dist;
            float dl = dot(rel, uDir);
            float dt = dot(rel, vDir);

            float lenSz = mix(0.032, 0.062, h3);
            float widSz = lenSz * 0.28;
            float dDia = abs(dl) / lenSz + abs(dt) / widSz - 1.0;
            float fill = (1.0 - smoothstep(-0.08, 0.12, dDia)) * 0.54;
            float rim = exp(-nbe_sq(dDia / 0.20));
            float streak = exp(-nbe_sq((dl + lenSz * 1.1) / max(lenSz * 1.4, 0.015))) * exp(-nbe_sq(dt / max(widSz * 0.55, 0.004))) * (1.0 - smoothstep(0.45, 0.85, decel)) * 0.45;

            shardAcc += (deepColor * fill * 0.60 + mainColor * (fill * 0.78 + rim * 0.90 + streak * 0.75) + coreColor * (rim * 0.68 + streak * 0.40)) * shEnv * mix(0.58, 1.0, h2);
          }

          return mistCol + shardAcc * 0.88;
        }

        void main() {
          vec2 p = v_uv * 2.0 - 1.0;
          float prog = clamp(u_time / max(u_duration, 0.05), 0.0, 1.0);

          vec3 hdr = evalBlastCore(p, prog, u_coreColor, u_mainColor, u_deepColor)
                   + evalBlastWave(p, prog, u_coreColor, u_mainColor, u_deepColor)
                   + evalBlastShards(p, prog, u_coreColor, u_mainColor, u_deepColor);

          float boundMask = 1.0 - smoothstep(0.84, 0.99, length(p));
          vec3 c = max(hdr, vec3(0.0)) * max(u_intensity, 0.0) * boundMask;
          vec3 shoulder = c / (1.0 + 0.16 * max(c - vec3(1.0), vec3(0.0)));
          vec3 target = clamp(mix(c, shoulder, step(vec3(1.0), c)), 0.0, 1.0);

          float alpha = max(target.r, max(target.g, target.b));
          vec3 outRgb = (alpha > 0.0005) ? clamp(target / alpha, 0.0, 1.0) : vec3(0.0);
          gl_FragColor = vec4(outRgb, alpha);
        }
    """
}
