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

object CrystalColdRayBeamShader {

    const val DEFAULT_SPEED = 1.45f
    const val DEFAULT_INTENSITY = 0.95f
    const val DEFAULT_RENDER_ORDER = 110

    val DEFAULT_CORE_COLOR = ShaderUniformValue.Vec3(0.92f, 0.98f, 1.0f)
    val DEFAULT_MAIN_COLOR = ShaderUniformValue.Vec3(0.45f, 0.89f, 1.0f)
    val DEFAULT_MIST_COLOR = ShaderUniformValue.Vec3(0.18f, 0.62f, 0.95f)

    private const val EFFECT_ID = "astd_hy_cold_ray_beam"
    private const val PROGRAM_ID = "astd_hy_cold_ray_beam_program"
    private const val STALE_AFTER_SECONDS = 0.16f

    private val UNIFORMS = ShaderUniformSchema(
        listOf(
            ShaderUniformDefinition("aspect", ShaderUniformType.Float),
            ShaderUniformDefinition("beamWidth", ShaderUniformType.Float),
            ShaderUniformDefinition("speed", ShaderUniformType.Float),
            ShaderUniformDefinition("intensity", ShaderUniformType.Float),
            ShaderUniformDefinition("coreColor", ShaderUniformType.Vec3),
            ShaderUniformDefinition("mainColor", ShaderUniformType.Vec3),
            ShaderUniformDefinition("mistColor", ShaderUniformType.Vec3),
        ),
    )

    private val BASE_SPEC = ShaderEffectSpec(
        id = ShaderEffectKey(EFFECT_ID),
        program = ShaderProgramSpec(
            id = PROGRAM_ID,
            vertexSource = ShaderCompatibility.VERTEX_SHADER_SOURCE,
            fragmentSource = FRAGMENT_SHADER_SOURCE,
        ),
        geometry = ShaderGeometrySpec.OrientedQuad(halfWidthWorld = 256f, halfHeightWorld = 32f),
        material = ShaderMaterialSpec(ShaderBlendMode.Additive),
        uniformSchema = UNIFORMS,
        layer = ShaderEffectLayer.ScreenSpace,
        lifetimeSeconds = 1f,
        staleAfterSeconds = STALE_AFTER_SECONDS,
        renderRadius = 258f,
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
        mainColor: ShaderUniformValue.Vec3 = DEFAULT_MAIN_COLOR,
        mistColor: ShaderUniformValue.Vec3 = DEFAULT_MIST_COLOR,
        renderOrder: Int = DEFAULT_RENDER_ORDER,
    ): ShaderHandle {
        require(aspect.isFinite()) { "Crystal cold ray beam aspect must be finite: $aspect" }
        require(beamWidth.isFinite()) { "Crystal cold ray beam beamWidth must be finite: $beamWidth" }
        require(speed.isFinite()) { "Crystal cold ray beam speed must be finite: $speed" }
        require(intensity.isFinite()) { "Crystal cold ray beam intensity must be finite: $intensity" }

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
                    "mainColor" to mainColor,
                    "mistColor" to mistColor,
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
        uniform vec3 u_mainColor;
        uniform vec3 u_mistColor;

        varying vec2 v_uv;

        float cryo_sq(float v) {
          return v * v;
        }

        float cryoj_hash(vec2 p) {
          p = fract(p * vec2(127.1, 311.7));
          p += dot(p, p + 34.23);
          return fract(p.x * p.y);
        }

        float cryom_hash(vec2 p) {
          p = fract(p * vec2(123.34, 456.21));
          p += dot(p, p + 45.32);
          return fract(p.x * p.y);
        }

        float cryom_vnoise(vec2 p) {
          vec2 i = floor(p);
          vec2 f = fract(p);
          vec2 u = f * f * (3.0 - 2.0 * f);
          float a = cryom_hash(i);
          float b = cryom_hash(i + vec2(1.0, 0.0));
          float c = cryom_hash(i + vec2(0.0, 1.0));
          float d = cryom_hash(i + vec2(1.0, 1.0));
          return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        vec3 evalCryoJetStream(vec2 uv, float time, float asp, float bw, float speed, vec3 coreColor, vec3 mainColor, vec3 mistColor) {
          float x = uv.x;
          float y = (uv.y - 0.5) * 2.0;

          float wx = (x - 0.032) * asp;
          float muzzleIn = smoothstep(0.012, 0.042, x);
          float endOut = 1.0 - smoothstep(0.952, 0.992, x);
          float axialEnv = muzzleIn * endOut;
          float edgeY = 1.0 - smoothstep(0.80, 0.99, abs(y));

          float jetSpread = mix(0.84, 1.20, smoothstep(0.04, 0.92, x));

          float tremor = (sin(wx * 7.5 - time * speed * 19.0) * 0.65
                        + sin(wx * 15.0 - time * speed * 29.0 + 1.3) * 0.35)
                        * 0.0040 * bw * smoothstep(0.05, 0.25, x);
          float dy = y - tremor;
          float ay = abs(dy);

          float coreW = 0.021 * bw * mix(0.92, 1.05, x);
          float flowPulse = 0.85 + 0.15 * sin(wx * 7.2 - time * speed * 23.0)
                          + 0.09 * sin(wx * 15.4 - time * speed * 36.0 + 0.9);
          float coreHot = exp(-cryo_sq(ay / max(coreW * 0.50, 0.0016))) * flowPulse;
          float coreBody = exp(-cryo_sq(ay / max(coreW * 1.32, 0.0032))) * flowPulse;

          float chevron1 = wx * 2.9 - time * speed * 13.5 - ay * 6.5;
          float chevron2 = wx * 5.2 - time * speed * 19.5 - ay * 9.0 + 2.1;
          float stream1 = pow(max(0.5 + 0.5 * sin(chevron1), 0.0001), 3.2);
          float stream2 = pow(max(0.5 + 0.5 * sin(chevron2), 0.0001), 4.0);

          float innerSheathW = 0.078 * bw * jetSpread;
          float innerSheath = exp(-pow(max(ay / max(innerSheathW, 0.005), 0.0001), 1.85));

          float slipStream1 = exp(-cryo_sq((ay - 0.058 * bw * jetSpread) / max(0.015 * bw, 0.0022)))
                            * (0.35 + 0.65 * stream1) * (0.72 + 0.28 * sin(wx * 3.1 - time * speed * 11.0 + sign(dy) * 1.6));
          float slipStream2 = exp(-cryo_sq((ay - 0.125 * bw * jetSpread) / max(0.020 * bw, 0.0028)))
                            * stream2 * 0.65 * smoothstep(0.06, 0.26, x);

          float ringScale = mix(0.35, 1.0, clamp(bw, 0.0, 1.0)) * max(bw, 1.0);
          float shardSpan = mix(0.45, 1.0, clamp(bw, 0.0, 1.0)) * max(bw, 1.0);
          float mr = length(vec2(wx, y));
          float nozzleSpot = exp(-cryo_sq(mr / max(0.080 * ringScale, 0.018))) * 0.92;
          float nozzleCone = exp(-cryo_sq(y / max((0.042 + max(wx, 0.0) * 0.14) * ringScale, 0.008)))
                           * smoothstep(-0.04, 0.04, wx) * exp(-max(wx, 0.0) / 0.58) * 0.48;

          vec3 glintAcc = vec3(0.0);
          float sx = wx * 3.8 - time * speed * 10.2;
          float baseIx = floor(sx);
          float fx = fract(sx);
          for (int dx = -1; dx <= 1; dx++) {
            float ix = baseIx + float(dx);
            float hA = cryoj_hash(vec2(ix, 2.17));
            float hB = cryoj_hash(vec2(ix, 9.43));
            float hC = cryoj_hash(vec2(ix, 17.81));
            if (hA < 0.36) continue;

            float side = (hB > 0.5) ? 1.0 : -1.0;
            float py = side * mix(0.050, 0.28, fract(hB * 2.0)) * jetSpread * shardSpan;
            float px = float(dx) + 0.20 + hC * 0.60;
            float ddx = fx - px;
            float ddy = y - py;

            float tailW = (ddx < 0.0) ? 0.30 : 0.042;
            float needle = exp(-(cryo_sq(ddx / tailW) + cryo_sq(ddy / 0.0085)));
            float diamond = exp(-(abs(ddx) / 0.028 + abs(ddy) / 0.017));
            float sparkle = 0.52 + 0.48 * sin(time * 18.0 + ix * 5.7);

            glintAcc += (mainColor * needle * 0.78 + coreColor * diamond * 1.12) * sparkle * mix(0.45, 1.0, hA);
          }

          vec3 col = mistColor * (innerSheath * 0.34 + nozzleCone * 0.52)
                   + mainColor * (coreBody * 0.76 + innerSheath * (0.44 + 0.36 * stream1) + (slipStream1 + slipStream2) * 0.76 + nozzleCone * 0.45)
                   + coreColor * (coreHot * 1.50 + coreBody * 0.56 + slipStream1 * 0.30 + nozzleSpot);
          return (col + glintAcc * 0.80) * axialEnv * edgeY;
        }

        vec3 evalCryoFrostMist(vec2 uv, float time, float asp, float bw, float speed, vec3 coreColor, vec3 mainColor, vec3 mistColor) {
          float x = uv.x;
          float y = (uv.y - 0.5) * 2.0;
          float ay = abs(y);

          float wx = (x - 0.032) * asp;
          float muzzleIn = smoothstep(0.015, 0.080, x);
          float endOut = 1.0 - smoothstep(0.92, 0.992, x);
          float axialEnv = muzzleIn * endOut;
          float edgeY = 1.0 - smoothstep(0.76, 0.99, ay);

          float mistGrow = smoothstep(0.0, 0.38, time);
          float mistWave = smoothstep(0.0, 0.26, time - x * 0.14);
          float mistAlphaIn = smoothstep(0.0, 0.30, time) * mix(0.20, 1.0, mistWave);

          float mistSpan = mix(0.45, 1.0, clamp(bw, 0.0, 1.0)) * max(bw, 1.0);
          float plumeSpread = mix(0.26, 0.60, pow(max(smoothstep(0.02, 0.92, x), 0.0001), 0.76))
                            * mistSpan
                            * mix(0.24, 1.0, mistGrow);
          float ny = y / max(plumeSpread, 0.06);
          float sideSign = (y >= 0.0) ? 1.0 : -1.0;

          vec2 p1 = vec2(wx * 1.75 - time * speed * 5.8, ny * 2.15 - sideSign * wx * 0.28);
          float n1 = cryom_vnoise(p1);
          float n1Detail = cryom_vnoise(p1 * 2.25 + vec2(-time * speed * 2.6, 3.7 + n1 * 0.65));
          float wispField = n1 * 0.60 + n1Detail * 0.40;

          vec2 p2 = vec2(wx * 1.05 - time * speed * 3.0 + 4.1, ny * 1.45 - sideSign * (time * speed * 0.65 + wx * 0.18));
          float n2 = cryom_vnoise(p2);
          float n2Curl = cryom_vnoise(p2 * 1.95 + vec2(n1 * 1.05, -n1 * 0.85));
          float cloudField = n2 * 0.52 + n2Curl * 0.48;

          float mistRaw = wispField * 0.52 + cloudField * 0.48;
          float mistBillow = smoothstep(0.24, 0.80, mistRaw);
          float mistFineWisp = smoothstep(0.36, 0.84, wispField);
          float curlCrest = smoothstep(0.56, 0.88, cloudField) * mistBillow;

          float radialSoft = exp(-pow(max(ay / max(plumeSpread * 0.96, 0.10), 0.0001), 1.70));
          float radialInner = exp(-pow(max(ay / max(plumeSpread * 0.50, 0.06), 0.0001), 1.85));
          float axialDensity = mix(0.75, 1.10, smoothstep(0.05, 0.42, x));

          float cloudLayer = radialSoft * mistBillow * axialDensity * 0.52;
          float wispLayer = radialInner * mistFineWisp * axialDensity * 0.46;
          float crestLayer = radialSoft * curlCrest * axialDensity * 0.26;

          vec3 col = mistColor * (cloudLayer * 0.92 + wispLayer * 0.38)
                   + mainColor * (cloudLayer * 0.56 + wispLayer * 0.78 + crestLayer * 0.55)
                   + coreColor * (wispLayer * 0.38 + crestLayer * 0.62 + cloudLayer * radialInner * 0.26);
          return col * axialEnv * edgeY * mistAlphaIn;
        }

        void main() {
          float asp = max(u_aspect, 1.0);
          float bw = clamp(u_beamWidth, 0.08, 2.5);

          vec3 hdr = evalCryoJetStream(v_uv, u_time, asp, bw, u_speed, u_coreColor, u_mainColor, u_mistColor)
                   + evalCryoFrostMist(v_uv, u_time, asp, bw, u_speed, u_coreColor, u_mainColor, u_mistColor);

          float ex = smoothstep(0.0, 0.022, v_uv.x) * (1.0 - smoothstep(0.978, 1.0, v_uv.x));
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
