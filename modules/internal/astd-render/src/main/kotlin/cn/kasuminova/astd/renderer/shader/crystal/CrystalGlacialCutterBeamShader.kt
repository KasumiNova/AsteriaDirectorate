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

object CrystalGlacialCutterBeamShader {

    const val DEFAULT_SPEED = 1.50f
    const val DEFAULT_INTENSITY = 0.96f
    const val DEFAULT_RENDER_ORDER = 112

    val DEFAULT_CORE_COLOR = ShaderUniformValue.Vec3(0.94f, 0.99f, 1.0f)
    val DEFAULT_MAIN_COLOR = ShaderUniformValue.Vec3(0.42f, 0.89f, 1.0f)
    val DEFAULT_MIST_COLOR = ShaderUniformValue.Vec3(0.14f, 0.58f, 0.94f)

    private const val EFFECT_ID = "astd_hy_glacial_cutter_beam"
    private const val PROGRAM_ID = "astd_hy_glacial_cutter_beam_program"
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
        geometry = ShaderGeometrySpec.OrientedQuad(halfWidthWorld = 320f, halfHeightWorld = 60f),
        material = ShaderMaterialSpec(ShaderBlendMode.Additive),
        uniformSchema = UNIFORMS,
        layer = ShaderEffectLayer.ScreenSpace,
        lifetimeSeconds = 1f,
        staleAfterSeconds = STALE_AFTER_SECONDS,
        renderRadius = 326f,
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
        require(aspect.isFinite()) { "Crystal glacial cutter beam aspect must be finite: $aspect" }
        require(beamWidth.isFinite()) { "Crystal glacial cutter beam beamWidth must be finite: $beamWidth" }
        require(speed.isFinite()) { "Crystal glacial cutter beam speed must be finite: $speed" }
        require(intensity.isFinite()) { "Crystal glacial cutter beam intensity must be finite: $intensity" }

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

        float gcc_sq(float v) {
          return v * v;
        }

        float gcr_sq(float v) {
          return v * v;
        }

        float gcc_hash(vec2 p) {
          p = fract(p * vec2(127.1, 311.7));
          p += dot(p, p + 34.23);
          return fract(p.x * p.y);
        }

        float gcm_hash(vec2 p) {
          p = fract(p * vec2(123.34, 456.21));
          p += dot(p, p + 45.32);
          return fract(p.x * p.y);
        }

        float gcm_vnoise(vec2 p) {
          vec2 i = floor(p);
          vec2 f = fract(p);
          vec2 u = f * f * (3.0 - 2.0 * f);
          float a = gcm_hash(i);
          float b = gcm_hash(i + vec2(1.0, 0.0));
          float c = gcm_hash(i + vec2(0.0, 1.0));
          float d = gcm_hash(i + vec2(1.0, 1.0));
          return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        float gcr_hexProj(float dx, float y, float tiltX, float r, float rot) {
          vec2 q = vec2(dx / max(tiltX, 0.001), y / max(r, 0.001));
          float c = cos(rot);
          float s = sin(rot);
          vec2 rq = vec2(q.x * c - q.y * s, q.x * s + q.y * c);
          vec2 a = abs(rq);
          return max(a.y, a.x * 0.8660254 + a.y * 0.5);
        }

        vec3 evalGlacialCutterCore(vec2 uv, float time, float asp, float bw, float speed, vec3 coreColor, vec3 mainColor, vec3 mistColor) {
          float x = uv.x;
          float y = (uv.y - 0.5) * 2.0;

          float wx = (x - 0.032) * asp;
          float muzzleIn = smoothstep(0.010, 0.040, x);
          float endOut = 1.0 - smoothstep(0.945, 0.992, x);
          float axialEnv = muzzleIn * endOut;
          float edgeY = 1.0 - smoothstep(0.82, 0.99, abs(y));

          float jetSpread = mix(0.82, 1.24, smoothstep(0.04, 0.92, x));

          float tremor = (sin(wx * 6.8 - time * speed * 21.0) * 0.62
                        + sin(wx * 14.2 - time * speed * 33.0 + 1.1) * 0.38)
                        * 0.0052 * bw * smoothstep(0.04, 0.22, x);
          float dy = y - tremor;
          float ay = abs(dy);

          float machWave = 0.5 + 0.5 * sin(wx * 5.8 - time * speed * 24.0);
          float machSharp = pow(max(machWave, 0.0001), 2.8);

          float coreW = 0.032 * bw * mix(0.92, 1.08, x) * (0.90 + 0.20 * machSharp);
          float flowPulse = 0.86 + 0.14 * sin(wx * 6.4 - time * speed * 22.0)
                          + 0.10 * sin(wx * 13.8 - time * speed * 35.0 + 0.7);
          float coreHot = exp(-gcc_sq(ay / max(coreW * 0.46, 0.0018))) * flowPulse;
          float coreBody = exp(-gcc_sq(ay / max(coreW * 1.28, 0.0038))) * flowPulse;
          float machNode = exp(-gcc_sq(ay / max(coreW * 0.82, 0.0028))) * machSharp * 0.55;

          float chevronA = wx * 2.6 - time * speed * 15.0 - ay * 5.8;
          float chevronB = wx * 4.9 - time * speed * 22.5 - ay * 8.2 + 1.9;
          float chevronC = wx * 8.4 - time * speed * 31.0 - ay * 11.5 + 0.6;
          float streamA = pow(max(0.5 + 0.5 * sin(chevronA), 0.0001), 2.8);
          float streamB = pow(max(0.5 + 0.5 * sin(chevronB), 0.0001), 3.6);
          float streamC = pow(max(0.5 + 0.5 * sin(chevronC), 0.0001), 4.5);

          float innerSheathW = 0.112 * bw * jetSpread;
          float innerSheath = exp(-pow(max(ay / max(innerSheathW, 0.006), 0.0001), 1.85));

          float railOffset1 = 0.078 * bw * jetSpread * (0.94 + 0.08 * sin(wx * 3.2 - time * speed * 13.0));
          float bladeRail1 = exp(-gcc_sq((ay - railOffset1) / max(0.017 * bw, 0.0022)))
                           * (0.42 + 0.58 * streamA) * (0.76 + 0.24 * sin(wx * 2.8 - time * speed * 12.0 + sign(dy) * 1.57));

          float railOffset2 = 0.165 * bw * jetSpread * (0.95 + 0.08 * cos(wx * 2.3 - time * speed * 9.5));
          float bladeRail2 = exp(-gcc_sq((ay - railOffset2) / max(0.022 * bw, 0.0028)))
                           * (0.28 + 0.72 * streamB) * 0.72 * smoothstep(0.05, 0.24, x);

          float serration = exp(-gcc_sq((ay - 0.118 * bw * jetSpread) / max(0.028 * bw, 0.0036)))
                          * streamC * 0.58 * smoothstep(0.06, 0.20, x);

          float ringScale = mix(0.35, 1.0, clamp(bw, 0.0, 1.0)) * max(bw, 1.0);
          float shardSpan = mix(0.45, 1.0, clamp(bw, 0.0, 1.0)) * max(bw, 1.0);
          float mr = length(vec2(wx, y));
          float nozzleSpot = exp(-gcc_sq(mr / max(0.105 * ringScale, 0.022))) * 1.08;
          float nozzleFlare = exp(-gcc_sq(wx / max(0.055 * ringScale, 0.015))) * exp(-gcc_sq(y / max(0.22 * ringScale, 0.04))) * 0.52;
          float nozzleCone = exp(-gcc_sq(y / max((0.058 + max(wx, 0.0) * 0.15) * ringScale, 0.010)))
                           * smoothstep(-0.04, 0.045, wx) * exp(-max(wx, 0.0) / 0.72) * 0.56;

          vec3 glintAcc = vec3(0.0);
          float sx = wx * 4.4 - time * speed * 12.0;
          float baseIx = floor(sx);
          float fx = fract(sx);
          for (int dx = -1; dx <= 1; dx++) {
            float ix = baseIx + float(dx);
            float hA = gcc_hash(vec2(ix, 2.17));
            if (hA < 0.24) continue;
            float hB = gcc_hash(vec2(ix, 9.43));
            float hC = gcc_hash(vec2(ix, 17.81));
            float hD = gcc_hash(vec2(ix, 29.53));

            float side = (hB > 0.5) ? 1.0 : -1.0;
            float py = side * mix(0.065, 0.36, fract(hB * 2.0)) * jetSpread * shardSpan;
            float px = float(dx) + 0.18 + hC * 0.64;
            float ddx = fx - px;
            float ddy = y - py;

            float tailW = (ddx < 0.0) ? mix(0.24, 0.42, hD) : 0.046;
            float needle = exp(-(gcc_sq(ddx / tailW) + gcc_sq(ddy / 0.0085)));
            float diamond = exp(-(abs(ddx) / 0.030 + abs(ddy) / 0.018));
            float sparkle = 0.52 + 0.48 * sin(time * 20.0 + ix * 5.7);

            glintAcc += (mainColor * needle * 0.82 + coreColor * diamond * 1.15) * sparkle * mix(0.48, 1.0, hA);
          }

          vec3 col = mistColor * (innerSheath * 0.38 + nozzleCone * 0.55 + bladeRail2 * 0.28)
                   + mainColor * (coreBody * 0.82 + innerSheath * (0.48 + 0.38 * streamA) + (bladeRail1 + bladeRail2) * 0.84 + serration * 0.65 + nozzleCone * 0.48 + nozzleFlare * 0.72)
                   + coreColor * (coreHot * 1.58 + coreBody * 0.58 + machNode + bladeRail1 * 0.38 + serration * 0.30 + nozzleSpot + nozzleFlare * 0.45);
          return (col + glintAcc * 0.88) * axialEnv * edgeY;
        }

        vec3 evalGlacialCutterRings(vec2 uv, float time, float asp, float bw, float speed, vec3 coreColor, vec3 mainColor, vec3 mistColor) {
          float x = uv.x;
          float y = (uv.y - 0.5) * 2.0;

          float axialEnv = smoothstep(0.015, 0.065, x) * (1.0 - smoothstep(0.92, 0.99, x));
          float edgeY = 1.0 - smoothstep(0.82, 0.99, abs(y));

          float wx = (x - 0.032) * asp * 2.0;
          float spacing = 2.25;
          float travel = time * speed * 5.80;
          float u = wx - travel;
          float baseCell = floor(u / spacing);

          vec3 acc = vec3(0.0);
          float eps = 0.0025;

          for (int k = -1; k <= 1; k++) {
            float idx = baseCell + float(k);
            float cx = (idx + 0.5) * spacing + travel;
            float nx = cx / max(asp * 2.0, 2.0) + 0.032;
            if (nx < 0.02 || nx > 0.98) continue;

            float life = smoothstep(0.03, 0.11, nx) * (1.0 - smoothstep(0.86, 0.97, nx));
            if (life <= 0.001) continue;

            float ringScale = mix(0.35, 1.0, clamp(bw, 0.0, 1.0)) * max(bw, 1.0);
            float ringR = mix(0.22, 0.36, smoothstep(0.04, 0.92, nx)) * ringScale;
            float tiltX = ringR * 0.28;
            float dx = wx - cx;
            if (abs(dx) > ringR * 1.5) continue;

            float rot = idx * 0.58 + time * speed * 0.65;
            float d0 = gcr_hexProj(dx, y, tiltX, ringR, rot) - 1.0;
            float gx = (gcr_hexProj(dx + eps, y, tiltX, ringR, rot) - gcr_hexProj(dx - eps, y, tiltX, ringR, rot)) / (2.0 * eps);
            float gy = (gcr_hexProj(dx, y + eps, tiltX, ringR, rot) - gcr_hexProj(dx, y - eps, tiltX, ringR, rot)) / (2.0 * eps);
            float safeGrad = max(length(vec2(gx, gy)), 0.5);
            float distWorld = abs(d0) / safeGrad;

            float strokeCore = exp(-gcr_sq(distWorld / 0.0175));
            float strokeGlow = exp(-gcr_sq(distWorld / 0.048)) * 0.48;

            float dx2 = dx + tiltX * 0.55;
            float dEcho = gcr_hexProj(dx2, y, tiltX * 0.80, ringR * 0.80, rot + 0.5236) - 1.0;
            float echoStroke = exp(-gcr_sq(abs(dEcho) / (safeGrad * 1.24) / 0.0130)) * 0.42;

            float depthSide = mix(0.45, 1.18, smoothstep(-tiltX * 0.72, tiltX * 0.72, dx));

            vec2 q = vec2(dx / max(tiltX, 0.001), y / max(ringR, 0.001));
            float cRot = cos(rot);
            float sRot = sin(rot);
            vec2 rq = vec2(q.x * cRot - q.y * sRot, q.x * sRot + q.y * cRot);
            float ang = (length(rq) > 0.0001) ? atan(rq.y, rq.x) : 0.0;
            float cornerWave = pow(max(0.5 + 0.5 * cos(ang * 6.0), 0.0001), 6.5);
            float cornerGlint = strokeCore * cornerWave * 0.90;

            vec3 ringCol = mistColor * (strokeGlow * 0.65)
                         + mainColor * (strokeCore * 0.92 + strokeGlow * 0.68 + echoStroke * 0.85)
                         + coreColor * (strokeCore * 0.48 + cornerGlint + echoStroke * 0.25);
            acc += ringCol * depthSide * life;
          }

          return acc * 0.64 * axialEnv * edgeY;
        }

        vec3 evalGlacialCutterMist(vec2 uv, float time, float asp, float bw, float speed, vec3 coreColor, vec3 mainColor, vec3 mistColor) {
          float x = uv.x;
          float y = (uv.y - 0.5) * 2.0;
          float ay = abs(y);

          float wx = (x - 0.032) * asp;
          float muzzleIn = smoothstep(0.012, 0.075, x);
          float endOut = 1.0 - smoothstep(0.91, 0.992, x);
          float axialEnv = muzzleIn * endOut;
          float edgeY = 1.0 - smoothstep(0.76, 0.99, ay);

          float mistGrow = smoothstep(0.0, 0.38, time);
          float mistWave = smoothstep(0.0, 0.26, time - x * 0.14);
          float mistAlphaIn = smoothstep(0.0, 0.30, time) * mix(0.20, 1.0, mistWave);

          float mistSpan = mix(0.45, 1.0, clamp(bw, 0.0, 1.0)) * max(bw, 1.0);
          float plumeSpread = mix(0.32, 0.68, pow(max(smoothstep(0.02, 0.92, x), 0.0001), 0.72))
                            * mistSpan
                            * mix(0.24, 1.0, mistGrow);
          float ny = y / max(plumeSpread, 0.06);
          float sideSign = (y >= 0.0) ? 1.0 : -1.0;

          vec2 p1 = vec2(wx * 1.85 - time * speed * 6.4, ny * 2.25 - sideSign * wx * 0.30);
          float n1 = gcm_vnoise(p1);
          float n1Detail = gcm_vnoise(p1 * 2.25 + vec2(-time * speed * 2.8, 3.7 + n1 * 0.65));
          float wispField = n1 * 0.58 + n1Detail * 0.42;

          vec2 p2 = vec2(wx * 1.02 - time * speed * 3.1 + 4.1, ny * 1.40 - sideSign * (time * speed * 0.72 + wx * 0.20));
          float n2 = gcm_vnoise(p2);
          float n2Curl = gcm_vnoise(p2 * 1.95 + vec2(n1 * 1.10, -n1 * 0.90));
          float cloudField = n2 * 0.50 + n2Curl * 0.50;

          vec2 p3 = vec2(wx * 0.68 - time * speed * 1.9 + 9.3, ny * 0.95 - sideSign * (time * speed * 0.45 + wx * 0.12));
          float veilNoise = gcm_vnoise(p3);

          float mistRaw = wispField * 0.48 + cloudField * 0.52;
          float mistBillow = smoothstep(0.22, 0.78, mistRaw);
          float mistFineWisp = smoothstep(0.34, 0.82, wispField);
          float curlCrest = smoothstep(0.54, 0.86, cloudField) * mistBillow;
          float veilMask = smoothstep(0.28, 0.82, veilNoise);

          float coreCarve = mix(0.45, 1.0, smoothstep(0.03, 0.17, ay));
          float radialSoft = exp(-pow(max(ay / max(plumeSpread * 0.96, 0.10), 0.0001), 1.65));
          float radialInner = exp(-pow(max(ay / max(plumeSpread * 0.52, 0.06), 0.0001), 1.85));
          float radialOuter = exp(-pow(max(ay / max(plumeSpread * 1.18, 0.14), 0.0001), 1.50));
          float axialDensity = mix(0.78, 1.14, smoothstep(0.04, 0.40, x));

          float cloudLayer = radialSoft * mistBillow * axialDensity * 0.56 * coreCarve;
          float wispLayer = radialInner * mistFineWisp * axialDensity * 0.48 * coreCarve;
          float crestLayer = radialSoft * curlCrest * axialDensity * 0.28 * coreCarve;
          float veilLayer = radialOuter * veilMask * axialDensity * 0.24 * coreCarve;

          vec3 col = mistColor * (cloudLayer * 0.95 + wispLayer * 0.38 + veilLayer * 0.88)
                   + mainColor * (cloudLayer * 0.58 + wispLayer * 0.80 + crestLayer * 0.58 + veilLayer * 0.42)
                   + coreColor * (wispLayer * 0.36 + crestLayer * 0.62 + cloudLayer * radialInner * 0.24);
          return col * axialEnv * edgeY * mistAlphaIn;
        }

        void main() {
          float asp = max(u_aspect, 1.0);
          float bw = clamp(u_beamWidth, 0.08, 2.5);

          vec3 hdr = evalGlacialCutterCore(v_uv, u_time, asp, bw, u_speed, u_coreColor, u_mainColor, u_mistColor)
                   + evalGlacialCutterRings(v_uv, u_time, asp, bw, u_speed, u_coreColor, u_mainColor, u_mistColor)
                   + evalGlacialCutterMist(v_uv, u_time, asp, bw, u_speed, u_coreColor, u_mainColor, u_mistColor);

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
