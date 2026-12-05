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
import java.awt.Color
import kotlin.math.cos
import kotlin.math.sin

object CrystalFractureWaveShader {

    private const val EFFECT_ID = "astd_crystal_fracture_wave"
    private const val PROGRAM_ID = "astd_crystal_fracture_wave_program"
    private const val MARGIN_MULT = 1.12f

    private val UNIFORMS = ShaderUniformSchema(
        listOf(
            ShaderUniformDefinition("alphaMult", ShaderUniformType.Float),
            ShaderUniformDefinition("speed", ShaderUniformType.Float),
            ShaderUniformDefinition("ringCount", ShaderUniformType.Float),
            ShaderUniformDefinition("thickness", ShaderUniformType.Float),
            ShaderUniformDefinition("color", ShaderUniformType.Vec4),
            ShaderUniformDefinition("accentColor", ShaderUniformType.Vec4),
        ),
    )

    private val BASE_SPEC = ShaderEffectSpec(
        id = ShaderEffectKey(EFFECT_ID),
        program = ShaderProgramSpec(
            id = PROGRAM_ID,
            vertexSource = ShaderCompatibility.VERTEX_SHADER_SOURCE,
            fragmentSource = FRAGMENT_FRACTURE_WAVE,
        ),
        geometry = ShaderGeometrySpec.WorldQuad(120f),
        material = ShaderMaterialSpec(ShaderBlendMode.Additive),
        uniformSchema = UNIFORMS,
        layer = ShaderEffectLayer.AboveParticles,
        lifetimeSeconds = 0.65f,
        staleAfterSeconds = 0.65f,
        renderRadius = 120f,
    )

    fun emit(
        engine: CombatEngineAPI,
        center: Vector2f,
        radius: Float,
        durationSeconds: Float = 0.55f,
        coreColor: Color = Color(230, 248, 255, 255),
        accentColor: Color = Color(115, 228, 255, 255),
        alphaMult: Float = 0.92f,
        ringCount: Float = 2f,
        thickness: Float = 0.16f,
        renderOrder: Int = 220,
    ) {
        val safeRadius = radius.coerceAtLeast(24f)
        val safeDuration = durationSeconds.coerceAtLeast(0.12f)
        val extent = safeRadius * MARGIN_MULT
        val runtime = CombatShaderRuntime.ensure(engine)
        runtime.sink.emit(
            spec = BASE_SPEC.copy(
                geometry = ShaderGeometrySpec.WorldQuad(extent),
                lifetimeSeconds = safeDuration,
                staleAfterSeconds = safeDuration,
                renderRadius = extent,
            ),
            center = Vector2f(center),
            facing = 0f,
            uniforms = ShaderUniformSet(
                UNIFORMS,
                mapOf(
                    "alphaMult" to ShaderUniformValue.FloatValue(alphaMult.coerceIn(0f, 1.5f)),
                    "speed" to ShaderUniformValue.FloatValue(1f / safeDuration),
                    "ringCount" to ShaderUniformValue.FloatValue(ringCount.coerceIn(1f, 3f)),
                    "thickness" to ShaderUniformValue.FloatValue(thickness.coerceIn(0.06f, 0.45f)),
                    "color" to toVec4(coreColor),
                    "accentColor" to toVec4(accentColor),
                ),
            ),
            renderOrder = renderOrder,
        )
    }

    // NOTE: GLSL comments must be ASCII only for Starsector OpenGL lexer compatibility.
    private const val FRAGMENT_FRACTURE_WAVE = """
        uniform float u_time;
        uniform float u_alphaMult;
        uniform float u_speed;
        uniform float u_ringCount;
        uniform float u_thickness;
        uniform vec4 u_color;
        uniform vec4 u_accentColor;

        varying vec2 v_uv;

        float hexDist(vec2 p) {
          vec2 q = abs(p);
          return max(q.y, q.x * 0.8660254 + q.y * 0.5);
        }

        float cleavageGrid(vec2 p, float scale) {
          vec2 sp = p * scale;
          float d1 = abs(fract(sp.x) - 0.5);
          float d2 = abs(fract(sp.x * 0.5 + sp.y * 0.8660254) - 0.5);
          float d3 = abs(fract(sp.x * 0.5 - sp.y * 0.8660254) - 0.5);
          float edge = min(d1, min(d2, d3));
          return 1.0 - smoothstep(0.015, 0.085, edge);
        }

        void main() {
          vec2 p = (v_uv * 2.0 - 1.0) * 1.12;
          float t = clamp(u_time * u_speed, 0.0, 1.0);
          float ease = 1.0 - pow(1.0 - t, 2.8);
          float fade = smoothstep(0.0, 0.08, t) * (1.0 - smoothstep(0.42, 1.0, t));

          float rEuclid = length(p);
          float rHex = mix(rEuclid, hexDist(p) * 1.08, 0.42);

          float wavePos = mix(0.10, 0.96, ease);
          float bandW = max(u_thickness * (1.15 - 0.45 * t), 0.045);
          float mainRing = exp(-pow((rHex - wavePos) / bandW, 2.0));
          float frontEdge = exp(-pow((rHex - (wavePos + bandW * 0.35)) / (bandW * 0.28), 2.0));

          float subWavePos = max(0.05, wavePos - 0.20);
          float subRing = step(1.5, u_ringCount) * exp(-pow((rHex - subWavePos) / (bandW * 0.72), 2.0)) * 0.58;

          float gridFine = cleavageGrid(p, 5.5 + 2.5 * t);
          float gridCoarse = cleavageGrid(p + vec2(0.17, 0.09), 2.8);
          float shatter = clamp(gridFine * 0.72 + gridCoarse * 0.45, 0.0, 1.0);

          float ang = atan(p.y, p.x);
          float sixRays = pow(abs(cos(ang * 3.0)), 10.0) * smoothstep(wavePos + 0.06, 0.0, rEuclid) * (1.0 - t * 0.65);

          float body = (mainRing * (0.45 + 0.85 * shatter) + subRing * (0.40 + 0.75 * gridCoarse)) * fade;
          float hot = (frontEdge * (0.85 + 0.35 * gridFine) + sixRays * 0.55) * fade;
          float mask = 1.0 - smoothstep(0.95, 1.08, rEuclid);

          vec3 col = u_accentColor.rgb * body + u_color.rgb * hot;
          float alpha = clamp((body + hot) * mask * u_alphaMult, 0.0, 1.0);
          gl_FragColor = vec4(col, alpha);
        }
    """
}

object NegentropyCollapseFieldShader {

    private const val EFFECT_ID_BASE = "astd_negentropy_collapse_field_base"
    private const val EFFECT_ID_PRISM = "astd_negentropy_collapse_field_prism"
    private const val PROGRAM_ID_BASE = "astd_negentropy_collapse_field_base_program"
    private const val PROGRAM_ID_PRISM = "astd_negentropy_collapse_field_prism_program"
    private const val MARGIN_MULT = 1.18f
    private const val KEYED_STALE_SECONDS = 0.22f

    private val UNIFORMS = ShaderUniformSchema(
        listOf(
            ShaderUniformDefinition("alphaMult", ShaderUniformType.Float),
            ShaderUniformDefinition("pulse", ShaderUniformType.Float),
            ShaderUniformDefinition("speed", ShaderUniformType.Float),
            ShaderUniformDefinition("domainRadius", ShaderUniformType.Float),
            ShaderUniformDefinition("color", ShaderUniformType.Vec4),
            ShaderUniformDefinition("accentColor", ShaderUniformType.Vec4),
        ),
    )

    private val BASE_SPEC_ALPHA = ShaderEffectSpec(
        id = ShaderEffectKey(EFFECT_ID_BASE),
        program = ShaderProgramSpec(
            id = PROGRAM_ID_BASE,
            vertexSource = ShaderCompatibility.VERTEX_SHADER_SOURCE,
            fragmentSource = FRAGMENT_COLLAPSE_FIELD_BASE,
        ),
        geometry = ShaderGeometrySpec.WorldQuad(110f),
        material = ShaderMaterialSpec(ShaderBlendMode.Alpha),
        uniformSchema = UNIFORMS,
        layer = ShaderEffectLayer.BelowParticles,
        lifetimeSeconds = 2.0f,
        staleAfterSeconds = KEYED_STALE_SECONDS,
        renderRadius = 110f,
    )

    private val BASE_SPEC_PRISM = ShaderEffectSpec(
        id = ShaderEffectKey(EFFECT_ID_PRISM),
        program = ShaderProgramSpec(
            id = PROGRAM_ID_PRISM,
            vertexSource = ShaderCompatibility.VERTEX_SHADER_SOURCE,
            fragmentSource = FRAGMENT_COLLAPSE_FIELD_PRISM,
        ),
        geometry = ShaderGeometrySpec.WorldQuad(110f),
        material = ShaderMaterialSpec(ShaderBlendMode.Additive),
        uniformSchema = UNIFORMS,
        layer = ShaderEffectLayer.BelowParticles,
        lifetimeSeconds = 2.0f,
        staleAfterSeconds = KEYED_STALE_SECONDS,
        renderRadius = 110f,
    )

    fun emit(
        engine: CombatEngineAPI,
        center: Vector2f,
        radius: Float,
        durationSeconds: Float = 2.2f,
        alphaMult: Float = 0.85f,
        pulse: Float = 0.45f,
        coreColor: Color = Color(190, 235, 255, 255),
        accentColor: Color = Color(155, 115, 255, 255),
        layer: ShaderEffectLayer = ShaderEffectLayer.BelowParticles,
        renderOrder: Int = 210,
    ) {
        val safeRadius = radius.coerceAtLeast(20f)
        val safeDuration = durationSeconds.coerceAtLeast(0.15f)
        val extent = safeRadius * MARGIN_MULT
        val runtime = CombatShaderRuntime.ensure(engine)
        val uniforms = ShaderUniformSet(
            UNIFORMS,
            mapOf(
                "alphaMult" to ShaderUniformValue.FloatValue(alphaMult.coerceIn(0f, 1.2f)),
                "pulse" to ShaderUniformValue.FloatValue(pulse.coerceIn(0f, 1f)),
                "speed" to ShaderUniformValue.FloatValue(1f / safeDuration),
                "domainRadius" to ShaderUniformValue.FloatValue(safeRadius),
                "color" to toVec4(coreColor),
                "accentColor" to toVec4(accentColor),
            ),
        )
        runtime.sink.emit(
            spec = BASE_SPEC_ALPHA.copy(
                geometry = ShaderGeometrySpec.WorldQuad(extent),
                layer = layer,
                lifetimeSeconds = safeDuration,
                staleAfterSeconds = safeDuration,
                renderRadius = extent,
            ),
            center = Vector2f(center),
            facing = 0f,
            uniforms = uniforms,
            renderOrder = renderOrder,
        )
        runtime.sink.emit(
            spec = BASE_SPEC_PRISM.copy(
                geometry = ShaderGeometrySpec.WorldQuad(extent),
                layer = layer,
                lifetimeSeconds = safeDuration,
                staleAfterSeconds = safeDuration,
                renderRadius = extent,
            ),
            center = Vector2f(center),
            facing = 0f,
            uniforms = uniforms,
            renderOrder = renderOrder + 1,
        )
    }

    fun upsert(
        engine: CombatEngineAPI,
        instanceId: String,
        center: Vector2f,
        radius: Float,
        alphaMult: Float,
        pulse: Float = 0.35f,
        coreColor: Color = Color(190, 235, 255, 255),
        accentColor: Color = Color(155, 115, 255, 255),
        layer: ShaderEffectLayer = ShaderEffectLayer.BelowParticles,
        renderOrder: Int = 210,
    ) {
        if (alphaMult <= 0.005f) return
        val safeRadius = radius.coerceAtLeast(18f)
        val extent = safeRadius * MARGIN_MULT
        val runtime = CombatShaderRuntime.ensure(engine)
        val uniforms = ShaderUniformSet(
            UNIFORMS,
            mapOf(
                "alphaMult" to ShaderUniformValue.FloatValue(alphaMult.coerceIn(0f, 1.2f)),
                "pulse" to ShaderUniformValue.FloatValue(pulse.coerceIn(0f, 1f)),
                "speed" to ShaderUniformValue.FloatValue(0f),
                "domainRadius" to ShaderUniformValue.FloatValue(safeRadius),
                "color" to toVec4(coreColor),
                "accentColor" to toVec4(accentColor),
            ),
        )
        runtime.sink.upsert(
            spec = BASE_SPEC_ALPHA.copy(
                geometry = ShaderGeometrySpec.WorldQuad(extent),
                layer = layer,
                staleAfterSeconds = KEYED_STALE_SECONDS,
                renderRadius = extent,
            ),
            instanceId = "$instanceId:base",
            center = Vector2f(center),
            facing = 0f,
            uniforms = uniforms,
            renderOrder = renderOrder,
        )
        runtime.sink.upsert(
            spec = BASE_SPEC_PRISM.copy(
                geometry = ShaderGeometrySpec.WorldQuad(extent),
                layer = layer,
                staleAfterSeconds = KEYED_STALE_SECONDS,
                renderRadius = extent,
            ),
            instanceId = "$instanceId:prism",
            center = Vector2f(center),
            facing = 0f,
            uniforms = uniforms,
            renderOrder = renderOrder + 1,
        )
    }

    // NOTE: GLSL comments must be ASCII only for Starsector OpenGL lexer compatibility.
    private const val FRAGMENT_COLLAPSE_FIELD_BASE = """
        uniform float u_time;
        uniform float u_alphaMult;
        uniform float u_pulse;
        uniform float u_speed;
        uniform float u_domainRadius;
        uniform vec4 u_color;
        uniform vec4 u_accentColor;

        varying vec2 v_uv;

        float hexDist(vec2 p) {
          vec2 q = abs(p);
          return max(q.y, q.x * 0.8660254 + q.y * 0.5);
        }

        vec2 rot2(vec2 p, float a) {
          float c = cos(a);
          float s = sin(a);
          return vec2(p.x * c - p.y * s, p.x * s + p.y * c);
        }

        float safeAtan(vec2 v) {
          return (abs(v.x) + abs(v.y) < 0.0001) ? 0.0 : atan(v.y, v.x);
        }

        float hash21(vec2 p) {
          p = fract(p * vec2(123.34, 456.21));
          p += dot(p, p + 45.32);
          return fract(p.x * p.y);
        }

        vec2 hash22(vec2 p) {
          vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
          p3 += dot(p3, p3.yzx + 33.33);
          return fract((p3.xx + p3.yz) * p3.zy);
        }

        float vnoise(vec2 p) {
          vec2 i = floor(p);
          vec2 f = fract(p);
          vec2 u = f * f * (3.0 - 2.0 * f);
          return mix(
            mix(hash21(i), hash21(i + vec2(1.0, 0.0)), u.x),
            mix(hash21(i + vec2(0.0, 1.0)), hash21(i + vec2(1.0, 1.0)), u.x),
            u.y
          );
        }

        vec4 voronoiCrystal(vec2 x) {
          vec2 n = floor(x);
          vec2 f = fract(x);
          float f1 = 8.0;
          float f2 = 8.0;
          vec2 bestId = vec2(0.0);
          for (int j = -1; j <= 1; j++) {
            for (int i = -1; i <= 1; i++) {
              vec2 g = vec2(float(i), float(j));
              vec2 o = hash22(n + g) * 0.82;
              vec2 dVec = g + o - f;
              float d = dot(dVec, dVec);
              if (d < f1) {
                f2 = f1;
                f1 = d;
                bestId = n + g;
              } else if (d < f2) {
                f2 = d;
              }
            }
          }
          vec2 h = hash22(bestId + vec2(19.37, 7.13));
          float s1 = sqrt(max(f1, 0.00001));
          float s2 = sqrt(max(f2, 0.00001));
          return vec4(s1, s2 - s1, h.x, h.y);
        }

        float crystalOuterRadius(float ang) {
          float sec = mod(ang + 3.14159265, 1.04719755) - 0.52359878;
          float absA = abs(sec);
          float spike = 0.16 * max(0.0, 1.0 - absA / 0.18)
                      + 0.065 * max(0.0, 1.0 - abs(absA - 0.34) / 0.11);
          return 0.82 + spike;
        }

        void main() {
          vec2 p = (v_uv * 2.0 - 1.0) * 1.18;
          float lifeFade = 1.0;
          if (u_speed > 0.001) {
            float lifeT = clamp(u_time * u_speed, 0.0, 1.0);
            lifeFade = smoothstep(0.0, 0.08, lifeT) * (1.0 - smoothstep(0.58, 1.0, lifeT));
          }

          vec2 rp = rot2(p, u_time * 0.14);
          float ang = safeAtan(rp);
          float hx = hexDist(rp);
          float outerRad = crystalOuterRadius(ang);
          float rCrys = hx / outerRad;
          float outerMask = 1.0 - smoothstep(0.95, 1.03, rCrys);

          float secAng = mod(ang + 3.14159265, 1.04719755) - 0.52359878;
          float secId = floor((ang + 3.14159265) / 1.04719755);
          float subSide = step(0.0, secAng);
          float tier = step(0.44, hx);
          float baseA = secId * 1.04719755 - 3.14159265 + 0.52359878;
          float tiltA = baseA + (subSide * 2.0 - 1.0) * 0.36;
          float slope = 0.55 + 0.28 * tier;
          vec3 nf = normalize(vec3(cos(tiltA) * slope, sin(tiltA) * slope, 0.72));

          float subMist = 0.65 * vnoise((rp + nf.xy * 0.14) * 2.8) + 0.35 * vnoise((rp + nf.xy * 0.14) * 5.7 + vec2(3.1, 7.4));
          float vScale = clamp(u_domainRadius / 52.0, 3.4, 5.2);
          vec4 vor = voronoiCrystal(rp * vScale);
          vec2 vn = normalize(vec2(vor.z - 0.5, vor.w - 0.5) + vec2(0.001, 0.0));

          vec2 lightDir = vec2(cos(u_time * 0.85 + 0.4), sin(u_time * 0.85 + 0.4));
          float crownNdl = clamp(dot(nf.xy, lightDir) + nf.z * 0.45, 0.0, 1.0);
          float vorNdl = 0.5 + 0.5 * dot(vn, lightDir);
          float blendShade = crownNdl * 0.58 + vorNdl * 0.42;
          float frostHaze = 1.0 - smoothstep(0.02, 0.22, vor.y);

          vec3 voidCol = vec3(0.032, 0.016, 0.088);
          vec3 deepViolet = u_accentColor.rgb * 0.26;
          vec3 deepBlue = u_color.rgb * 0.26;
          vec3 glaze = voidCol * (0.72 + 0.28 * (1.0 - blendShade))
                     + deepViolet * (0.35 + 0.45 * (1.0 - crownNdl))
                     + deepBlue * (blendShade * 0.60 + subMist * 0.24)
                     + u_color.rgb * (frostHaze * 0.07);

          // Fade from opaque-restrained center to gossamer transparent outer rim.
          float radialFade = mix(1.0, 0.10, smoothstep(0.10, 0.96, rCrys));
          float baseAlpha = (0.34 + 0.10 * blendShade + 0.06 * u_pulse) * radialFade * outerMask * lifeFade * u_alphaMult;
          gl_FragColor = vec4(glaze, clamp(baseAlpha, 0.0, 0.46));
        }
    """

    private const val FRAGMENT_COLLAPSE_FIELD_PRISM = """
        uniform float u_time;
        uniform float u_alphaMult;
        uniform float u_pulse;
        uniform float u_speed;
        uniform float u_domainRadius;
        uniform vec4 u_color;
        uniform vec4 u_accentColor;

        varying vec2 v_uv;

        float hexDist(vec2 p) {
          vec2 q = abs(p);
          return max(q.y, q.x * 0.8660254 + q.y * 0.5);
        }

        vec2 rot2(vec2 p, float a) {
          float c = cos(a);
          float s = sin(a);
          return vec2(p.x * c - p.y * s, p.x * s + p.y * c);
        }

        float safeAtan(vec2 v) {
          return (abs(v.x) + abs(v.y) < 0.0001) ? 0.0 : atan(v.y, v.x);
        }

        vec2 hash22(vec2 p) {
          vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
          p3 += dot(p3, p3.yzx + 33.33);
          return fract((p3.xx + p3.yz) * p3.zy);
        }

        vec4 voronoiCrystal(vec2 x) {
          vec2 n = floor(x);
          vec2 f = fract(x);
          float f1 = 8.0;
          float f2 = 8.0;
          vec2 bestId = vec2(0.0);
          for (int j = -1; j <= 1; j++) {
            for (int i = -1; i <= 1; i++) {
              vec2 g = vec2(float(i), float(j));
              vec2 o = hash22(n + g) * 0.82;
              vec2 dVec = g + o - f;
              float d = dot(dVec, dVec);
              if (d < f1) {
                f2 = f1;
                f1 = d;
                bestId = n + g;
              } else if (d < f2) {
                f2 = d;
              }
            }
          }
          vec2 h = hash22(bestId + vec2(19.37, 7.13));
          float s1 = sqrt(max(f1, 0.00001));
          float s2 = sqrt(max(f2, 0.00001));
          return vec4(s1, s2 - s1, h.x, h.y);
        }

        float crystalOuterRadius(float ang) {
          float sec = mod(ang + 3.14159265, 1.04719755) - 0.52359878;
          float absA = abs(sec);
          float spike = 0.16 * max(0.0, 1.0 - absA / 0.18)
                      + 0.065 * max(0.0, 1.0 - abs(absA - 0.34) / 0.11);
          return 0.82 + spike;
        }

        float crownRidgeSdf(vec2 q) {
          float qa = safeAtan(q);
          float qhx = hexDist(q);
          float qOuter = crystalOuterRadius(qa);
          float outerE = abs(qhx - (qOuter - 0.01));
          float midE = abs(qhx - 0.44);
          float radialSeam = abs(sin(qa * 6.0)) * max(length(q), 0.08) * 0.55;
          float radialE = (qhx > 0.22 && qhx < 0.88) ? radialSeam : 1.0;
          return min(outerE, min(midE, radialE));
        }

        void main() {
          vec2 p = (v_uv * 2.0 - 1.0) * 1.18;
          float r = length(p);
          float lifeFade = 1.0;
          if (u_speed > 0.001) {
            float lifeT = clamp(u_time * u_speed, 0.0, 1.0);
            lifeFade = smoothstep(0.0, 0.08, lifeT) * (1.0 - smoothstep(0.58, 1.0, lifeT));
          }

          vec2 rp = rot2(p, u_time * 0.14);
          float ang = safeAtan(rp);
          float hx = hexDist(rp);
          float outerRad = crystalOuterRadius(ang);
          float rCrys = hx / outerRad;
          float outerMask = 1.0 - smoothstep(0.95, 1.06, rCrys);

          vec3 colCyan = vec3(0.451, 0.894, 1.0);
          vec3 colViolet = u_accentColor.rgb;
          vec3 colMagenta = vec3(0.845, 0.420, 1.0);
          vec3 colIce = u_color.rgb;
          vec3 colWhite = vec3(0.95, 0.985, 1.0);

          // 1) 3-channel prismatic dispersion ridges along outer crown, inner hex, and 12 bevel seams.
          vec2 dir = rp / max(r, 0.0001);
          float disp = 0.015;
          float dR = crownRidgeSdf(rp - dir * disp);
          float dG = crownRidgeSdf(rp);
          float dB = crownRidgeSdf(rp + dir * disp);
          float ridgeV = exp(-pow(dR / 0.015, 2.0));
          float ridgeW = exp(-pow(dG / 0.009, 2.0));
          float ridgeC = exp(-pow(dB / 0.015, 2.0));
          vec3 prismRidges = colViolet * (ridgeV * 0.68)
                           + colMagenta * (ridgeV * 0.26)
                           + colWhite * (ridgeW * 0.54)
                           + colCyan * (ridgeC * 0.68);

          // 2) Thin-film crystallization sweep + wave-gated Voronoi cleavage cracks.
          float vScale = clamp(u_domainRadius / 52.0, 3.4, 5.2);
          vec4 vor = voronoiCrystal(rp * vScale);
          float sweepP = fract(hx * 1.25 + u_time * 0.52);
          float sweepWave = exp(-pow((sweepP - 0.50) / 0.13, 2.0));
          float iridPh = hx * 10.0 - u_time * 3.1 + vor.z * 6.2831853;
          vec3 iridCol = colCyan * (0.5 + 0.5 * sin(iridPh)) + colViolet * (0.5 + 0.5 * cos(iridPh));
          float crackSharp = 1.0 - smoothstep(0.008, 0.044, vor.y);
          float crackCore = 1.0 - smoothstep(0.002, 0.016, vor.y);
          vec3 crackCol = iridCol * (crackSharp * (0.14 + 0.76 * sweepWave))
                        + colWhite * (crackCore * (0.12 + 0.72 * sweepWave));

          // 3) Discrete crystal-facet diamond specular glints + crown bevel reflection.
          float secAng = mod(ang + 3.14159265, 1.04719755) - 0.52359878;
          float secId = floor((ang + 3.14159265) / 1.04719755);
          float subSide = step(0.0, secAng);
          float tier = step(0.44, hx);
          float baseA = secId * 1.04719755 - 3.14159265 + 0.52359878;
          float tiltA = baseA + (subSide * 2.0 - 1.0) * 0.36;
          float slope = 0.55 + 0.28 * tier;
          vec3 nf = normalize(vec3(cos(tiltA) * slope, sin(tiltA) * slope, 0.72));
          vec2 lightDir = vec2(cos(u_time * 0.85 + 0.4), sin(u_time * 0.85 + 0.4));
          float crownNdl = clamp(dot(nf.xy, lightDir) + nf.z * 0.45, 0.0, 1.0);
          float plateFlash = pow(0.5 + 0.5 * sin(u_time * 3.0 + vor.z * 17.0 + vor.w * 9.0), 12.0) * (0.20 + 0.90 * sweepWave);
          float crownSpec = pow(crownNdl, 10.0) * 0.42;
          vec3 glintCol = colIce * (plateFlash * 0.68) + (colCyan * 0.52 + colViolet * 0.44) * crownSpec;

          // 4) Smooth continuous real-time rotating prismatic refraction rays (dual counter-rotating layers).
          vec2 op = rot2(p, -u_time * 0.58);
          float oang = safeAtan(op);
          float osec = mod(oang + 0.52359878, 1.04719755) - 0.52359878;
          float perp = osec * max(r, 0.06);
          float radEnv = smoothstep(0.18, 0.46, r) * (1.0 - smoothstep(0.76, 1.02, rCrys));
          float bladeW = max(0.0055 * (0.45 + 0.75 * radEnv), 0.0025);
          float rayCore = exp(-pow(perp / bladeW, 2.0)) * radEnv;
          float rayCyan = exp(-pow((perp - 0.008) / 0.011, 2.0)) * radEnv;
          float rayViolet = exp(-pow((perp + 0.008) / 0.011, 2.0)) * radEnv;
          vec2 oDir = op / max(r, 0.0001);
          float raySweep = 0.58 + 0.55 * pow(max(0.5 + 0.5 * dot(oDir, lightDir), 0.0001), 1.8);
          vec3 raysMain = (colWhite * (rayCore * 0.82) + colCyan * (rayCyan * 0.54) + colViolet * (rayViolet * 0.52)) * raySweep;

          vec2 op2 = rot2(p, u_time * 0.29 + 0.52359878);
          float oang2 = safeAtan(op2);
          float osec2 = mod(oang2 + 0.52359878, 1.04719755) - 0.52359878;
          float perp2 = osec2 * max(r, 0.06);
          float radEnv2 = smoothstep(0.42, 0.62, r) * (1.0 - smoothstep(0.84, 1.04, rCrys));
          float ray2Core = exp(-pow(perp2 / 0.0045, 2.0)) * radEnv2;
          vec3 raysSub = (colCyan * 0.38 + colViolet * 0.34) * (ray2Core * 0.58);

          vec3 rawAdd = (prismRidges + crackCol + glintCol + raysMain + raysSub) * (0.85 + 0.30 * u_pulse);
          float peak = max(rawAdd.r, max(rawAdd.g, rawAdd.b));
          vec3 toned = rawAdd / (1.0 + 0.36 * peak);

          // Restrained overall intensity fading smoothly from center outward (Additive uses GL_SRC_ALPHA, GL_ONE).
          float radialFade = mix(1.0, 0.16, smoothstep(0.14, 0.98, rCrys));
          float finalAlpha = clamp(0.46 * radialFade * outerMask * lifeFade * u_alphaMult, 0.0, 0.56);
          gl_FragColor = vec4(toned, finalAlpha);
        }
    """
}

object PrismFocusReticleShader {

    private const val EFFECT_ID = "astd_prism_focus_reticle"
    private const val PROGRAM_ID = "astd_prism_focus_reticle_program"
    private const val MARGIN_MULT = 1.12f
    private const val KEYED_STALE_SECONDS = 0.16f

    private val UNIFORMS = ShaderUniformSchema(
        listOf(
            ShaderUniformDefinition("alphaMult", ShaderUniformType.Float),
            ShaderUniformDefinition("pulse", ShaderUniformType.Float),
            ShaderUniformDefinition("thickness", ShaderUniformType.Float),
            ShaderUniformDefinition("forward", ShaderUniformType.Vec2),
            ShaderUniformDefinition("color", ShaderUniformType.Vec4),
            ShaderUniformDefinition("accentColor", ShaderUniformType.Vec4),
            ShaderUniformDefinition("deepColor", ShaderUniformType.Vec4),
        ),
    )

    private val BASE_SPEC = ShaderEffectSpec(
        id = ShaderEffectKey(EFFECT_ID),
        program = ShaderProgramSpec(
            id = PROGRAM_ID,
            vertexSource = ShaderCompatibility.VERTEX_SHADER_SOURCE,
            fragmentSource = FRAGMENT_PRISM_RETICLE,
        ),
        geometry = ShaderGeometrySpec.WorldQuad(72f),
        material = ShaderMaterialSpec(ShaderBlendMode.Additive),
        uniformSchema = UNIFORMS,
        layer = ShaderEffectLayer.AboveParticles,
        lifetimeSeconds = 1.0f,
        staleAfterSeconds = KEYED_STALE_SECONDS,
        renderRadius = 72f,
    )

    fun upsert(
        engine: CombatEngineAPI,
        instanceId: String,
        center: Vector2f,
        facingDeg: Float,
        radius: Float,
        chargeLevel: Float,
        alphaMult: Float = 0.95f,
        aspectFlat: Float = 1.0f,
        coreColor: Color = Color(230, 248, 255, 255),
        accentColor: Color = Color(115, 228, 255, 255),
        renderOrder: Int = 230,
        deepColor: Color = deriveDeepColor(accentColor),
    ) {
        require(facingDeg.isFinite()) { "Prism focus reticle facingDeg must be finite: $facingDeg" }
        require(radius.isFinite()) { "Prism focus reticle radius must be finite: $radius" }
        require(chargeLevel.isFinite()) { "Prism focus reticle chargeLevel must be finite: $chargeLevel" }
        require(alphaMult.isFinite()) { "Prism focus reticle alphaMult must be finite: $alphaMult" }
        require(aspectFlat.isFinite()) { "Prism focus reticle aspectFlat must be finite: $aspectFlat" }

        val t = chargeLevel.coerceIn(0f, 1f)
        if (alphaMult <= 0.005f || t <= 0.005f) return
        val safeRadius = radius.coerceAtLeast(18f)
        val extent = safeRadius * MARGIN_MULT
        val rad = Math.toRadians(facingDeg.toDouble())
        val runtime = CombatShaderRuntime.ensure(engine)
        runtime.sink.upsert(
            spec = BASE_SPEC.copy(
                geometry = ShaderGeometrySpec.WorldQuad(extent),
                staleAfterSeconds = KEYED_STALE_SECONDS,
                renderRadius = extent,
            ),
            instanceId = instanceId,
            center = Vector2f(center),
            facing = 0f,
            uniforms = ShaderUniformSet(
                UNIFORMS,
                mapOf(
                    "alphaMult" to ShaderUniformValue.FloatValue(alphaMult.coerceIn(0f, 1.4f)),
                    "pulse" to ShaderUniformValue.FloatValue(t),
                    "thickness" to ShaderUniformValue.FloatValue(aspectFlat.coerceIn(0.6f, 3.0f)),
                    "forward" to ShaderUniformValue.Vec2(cos(rad).toFloat(), sin(rad).toFloat()),
                    "color" to toVec4(coreColor),
                    "accentColor" to toVec4(accentColor),
                    "deepColor" to toVec4(deepColor),
                ),
            ),
            renderOrder = renderOrder,
        )
    }

    private fun deriveDeepColor(accent: Color): Color = Color(
        (accent.red * 0.34f).toInt().coerceIn(0, 255),
        (accent.green * 0.56f).toInt().coerceIn(0, 255),
        (accent.blue * 0.88f).toInt().coerceIn(0, 255),
        accent.alpha,
    )

    // NOTE: GLSL comments must be ASCII only for Starsector OpenGL lexer compatibility.
    private const val FRAGMENT_PRISM_RETICLE = """
        uniform float u_time;
        uniform float u_alphaMult;
        uniform float u_pulse;
        uniform float u_thickness;
        uniform vec2 u_forward;
        uniform vec4 u_color;
        uniform vec4 u_accentColor;
        uniform vec4 u_deepColor;

        varying vec2 v_uv;

        float pfr_sq(float v) {
          return v * v;
        }

        float pfr_hash(vec2 p) {
          p = fract(p * vec2(127.1, 311.7));
          p += dot(p, p + 34.23);
          return fract(p.x * p.y);
        }

        float pfr_vnoise(vec2 p) {
          vec2 i = floor(p);
          vec2 f = fract(p);
          vec2 u = f * f * (3.0 - 2.0 * f);
          float a = pfr_hash(i);
          float b = pfr_hash(i + vec2(1.0, 0.0));
          float c = pfr_hash(i + vec2(0.0, 1.0));
          float d = pfr_hash(i + vec2(1.0, 1.0));
          return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        float pfr_hexProj(float dx, float y, float tiltX, float r, float rot) {
          vec2 q = vec2(dx / max(tiltX, 0.001), y / max(r, 0.001));
          float c = cos(rot);
          float s = sin(rot);
          vec2 rq = vec2(q.x * c - q.y * s, q.x * s + q.y * c);
          vec2 a = abs(rq);
          return max(a.y, a.x * 0.8660254 + a.y * 0.5);
        }

        float pfr_hexAngle(float dx, float y, float tiltX, float r, float rot) {
          vec2 q = vec2(dx / max(tiltX, 0.001), y / max(r, 0.001));
          float c = cos(rot);
          float s = sin(rot);
          vec2 rq = vec2(q.x * c - q.y * s, q.x * s + q.y * c);
          return (length(rq) > 0.0001) ? atan(rq.y, rq.x) : 0.0;
        }

        vec3 pfr_evalRings(vec2 p, float t, float ease, float time, float tiltBase, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          float lockStage = smoothstep(0.76, 1.0, t);
          float jitter = sin(time * 36.0) * 0.008 * lockStage;
          float eps = 0.003;

          vec3 acc = vec3(0.0);

          // Layer 1: outer segmented focus ring + corner brackets
          float x1 = mix(0.34, 0.18, ease);
          float r1 = mix(0.74, 0.44, ease) + jitter * 0.5;
          float rot1 = (1.0 - ease) * 0.85;
          float tilt1 = r1 * tiltBase;
          float dx1 = p.x - x1;
          float d1 = pfr_hexProj(dx1, p.y, tilt1, r1, rot1) - 1.0;
          float gx1 = (pfr_hexProj(dx1 + eps, p.y, tilt1, r1, rot1) - pfr_hexProj(dx1 - eps, p.y, tilt1, r1, rot1)) / (2.0 * eps);
          float gy1 = (pfr_hexProj(dx1, p.y + eps, tilt1, r1, rot1) - pfr_hexProj(dx1, p.y - eps, tilt1, r1, rot1)) / (2.0 * eps);
          float grad1 = max(length(vec2(gx1, gy1)), 0.5);
          float dist1 = abs(d1) / grad1;
          float ang1 = pfr_hexAngle(dx1, p.y, tilt1, r1, rot1);
          float segMask1 = 0.34 + 0.66 * smoothstep(0.18, 0.44, 0.5 + 0.5 * cos(ang1 * 6.0));
          float corner1 = pow(max(0.5 + 0.5 * cos(ang1 * 6.0), 0.0001), 7.0);
          float depth1 = mix(0.48, 1.16, smoothstep(-tilt1 * 0.72, tilt1 * 0.72, dx1));
          float line1 = exp(-pfr_sq(dist1 / 0.0145)) * segMask1;
          float glow1 = exp(-pfr_sq(dist1 / 0.042)) * 0.36;
          float bracketDist = abs(pfr_hexProj(dx1, p.y, tilt1 * 1.12, r1 * 1.12, rot1) - 1.0) / max(grad1 * 0.89, 0.5);
          float bracket1 = exp(-pfr_sq(bracketDist / 0.012)) * pow(max(0.5 + 0.5 * cos(ang1 * 6.0), 0.0001), 10.0) * 0.88;
          acc += (deepColor * glow1 * 0.70 + mainColor * (line1 * 0.86 + glow1 * 0.55 + bracket1 * 0.90) + coreColor * (line1 * corner1 * 0.85 + bracket1 * 0.45)) * depth1;

          // Layer 2: mid primary ring + 30-deg inner prism
          float x2 = mix(0.18, 0.085, ease);
          float r2 = mix(0.52, 0.29, ease) - jitter * 0.4;
          float rot2 = -(1.0 - ease) * 1.0472;
          float tilt2 = r2 * tiltBase;
          float dx2 = p.x - x2;
          float d2 = pfr_hexProj(dx2, p.y, tilt2, r2, rot2) - 1.0;
          float gx2 = (pfr_hexProj(dx2 + eps, p.y, tilt2, r2, rot2) - pfr_hexProj(dx2 - eps, p.y, tilt2, r2, rot2)) / (2.0 * eps);
          float gy2 = (pfr_hexProj(dx2, p.y + eps, tilt2, r2, rot2) - pfr_hexProj(dx2, p.y - eps, tilt2, r2, rot2)) / (2.0 * eps);
          float grad2 = max(length(vec2(gx2, gy2)), 0.5);
          float dist2 = abs(d2) / grad2;
          float ang2 = pfr_hexAngle(dx2, p.y, tilt2, r2, rot2);
          float corner2 = pow(max(0.5 + 0.5 * cos(ang2 * 6.0), 0.0001), 7.5);
          float depth2 = mix(0.52, 1.18, smoothstep(-tilt2 * 0.72, tilt2 * 0.72, dx2));
          float line2 = exp(-pfr_sq(dist2 / 0.014));
          float glow2 = exp(-pfr_sq(dist2 / 0.038)) * 0.40;
          float innerEcho2 = exp(-pfr_sq(abs(pfr_hexProj(dx2, p.y, tilt2 * 0.84, r2 * 0.84, rot2 + 0.5236) - 1.0) / max(grad2 * 1.19, 0.5) / 0.011)) * 0.52;
          acc += (deepColor * glow2 * 0.65 + mainColor * (line2 * 0.92 + glow2 * 0.60 + innerEcho2 * 0.88) + coreColor * (line2 * (0.36 + 0.72 * corner2) + innerEcho2 * 0.28)) * depth2;

          // Layer 3: muzzle inner compression ring + full-charge fill
          float x3 = mix(0.04, 0.0, ease);
          float r3 = mix(0.30, 0.135, ease) + jitter * 0.3;
          float rot3 = (1.0 - ease) * 1.25;
          float tilt3 = r3 * tiltBase;
          float dx3 = p.x - x3;
          float h3 = pfr_hexProj(dx3, p.y, tilt3, r3, rot3);
          float gx3 = (pfr_hexProj(dx3 + eps, p.y, tilt3, r3, rot3) - pfr_hexProj(dx3 - eps, p.y, tilt3, r3, rot3)) / (2.0 * eps);
          float gy3 = (pfr_hexProj(dx3, p.y + eps, tilt3, r3, rot3) - pfr_hexProj(dx3, p.y - eps, tilt3, r3, rot3)) / (2.0 * eps);
          float grad3 = max(length(vec2(gx3, gy3)), 0.5);
          float dist3 = abs(h3 - 1.0) / grad3;
          float depth3 = mix(0.58, 1.20, smoothstep(-tilt3 * 0.72, tilt3 * 0.72, dx3));
          float line3 = exp(-pfr_sq(dist3 / 0.0135)) * (0.85 + 0.45 * t);
          float glow3 = exp(-pfr_sq(dist3 / 0.036)) * 0.44;
          float fill3 = (1.0 - smoothstep(0.84, 1.06, h3)) * (0.14 + 0.38 * t * t);
          acc += (deepColor * (glow3 * 0.60 + fill3 * 0.55) + mainColor * (line3 * 0.88 + glow3 * 0.65 + fill3 * 0.72) + coreColor * (line3 * 0.68 + fill3 * 0.45)) * depth3;

          return acc;
        }

        vec3 pfr_evalStreamsAndCore(vec2 p, float t, float time, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          float pr = length(p);
          float pang = (pr > 0.0001) ? atan(p.y, p.x) : 0.0;
          float fwdSector = 1.0 - smoothstep(0.45, 1.36, abs(pang));

          // Fine centripetal convergence filaments in forward sector
          float streamEnv = smoothstep(0.08, 0.22, pr) * (1.0 - smoothstep(0.56, 0.84, pr)) * fwdSector;
          float spoke = pow(max(0.5 + 0.5 * cos(pang * 10.0 + sin(pr * 5.0 - time * 3.0) * 0.22), 0.0001), 16.0);
          float flow = 0.42 + 0.58 * sin(pr * 18.0 + time * 14.0 + pang * 2.0);
          float filaments = streamEnv * spoke * flow * (0.45 + 0.75 * t);

          // 16 procedural fine crystal motes dragged into muzzle
          vec3 moteAcc = vec3(0.0);
          for (int i = 0; i < 16; i++) {
            float fi = float(i);
            float h1 = pfr_hash(vec2(fi, 1.37));
            float h2 = pfr_hash(vec2(fi, 7.91));
            float h3 = pfr_hash(vec2(fi, 19.43));

            float ang = (h1 * 2.0 - 1.0) * 1.18;
            float speed = mix(0.85, 1.55, h2);
            float life = fract(time * speed + h3);
            float dist = mix(0.82, 0.06, pow(max(life, 0.0001), 0.72));
            vec2 uDir = vec2(cos(ang), sin(ang));
            vec2 vDir = vec2(-uDir.y, uDir.x);
            vec2 rel = p - uDir * dist;
            float dl = dot(rel, uDir);
            float dt = dot(rel, vDir);

            float tailW = (dl > 0.0) ? 0.075 : 0.018;
            float streak = exp(-(pfr_sq(dl / tailW) + pfr_sq(dt / 0.009)));
            float crystal = exp(-(abs(dl) / 0.018 + abs(dt) / 0.012));
            float env = smoothstep(0.0, 0.14, life) * (1.0 - smoothstep(0.82, 1.0, life));
            moteAcc += (mainColor * streak * 0.75 + coreColor * crystal * 1.15) * env * mix(0.55, 1.0, h2);
          }

          // Restrained forward aiming filament
          float guideLine = exp(-pfr_sq(p.y / mix(0.016, 0.009, t)))
                          * smoothstep(-0.02, 0.06, p.x)
                          * (1.0 - smoothstep(0.58, 0.86, p.x))
                          * (0.28 + 0.60 * t);

          // Compact muzzle diamond star core
          float diamondR = abs(p.x) / mix(0.11, 0.075, t) + abs(p.y) / mix(0.085, 0.058, t);
          float diamondCore = exp(-pfr_sq(diamondR)) * (0.55 + 1.05 * t * t);
          float starH = exp(-pfr_sq(p.y / 0.014)) * exp(-pfr_sq(p.x / mix(0.16, 0.26, t))) * (0.45 + 0.55 * t);
          float starV = exp(-pfr_sq(p.x / 0.014)) * exp(-pfr_sq(p.y / mix(0.14, 0.24, t))) * (0.45 + 0.55 * t);
          float coreHalo = exp(-pfr_sq(pr / mix(0.22, 0.15, t))) * (0.30 + 0.52 * t);

          return deepColor * (coreHalo * 0.72 + filaments * 0.30)
               + mainColor * (filaments * 0.85 + guideLine * 0.78 + coreHalo * 0.55 + (starH + starV) * 0.65)
               + coreColor * (diamondCore + guideLine * 0.45 + (starH + starV) * 0.55 + filaments * 0.30)
               + moteAcc * (0.42 + 0.65 * t);
        }

        vec3 pfr_evalFrostMist(vec2 p, float t, float ease, float time, vec3 coreColor, vec3 mainColor, vec3 deepColor) {
          vec2 mp = p - vec2(0.07, 0.0);
          float mr = length(mp);
          float mang = (mr > 0.0001) ? atan(mp.y, mp.x) : 0.0;

          vec2 nCoord1 = vec2(mr * 4.2 + time * 1.45, mang * 2.4 + mr * 1.6);
          float n1 = pfr_vnoise(nCoord1);
          vec2 nCoord2 = vec2(mr * 6.8 + time * 2.25 + n1 * 0.8, mang * 3.8 - mr * 1.2 + 2.7);
          float n2 = pfr_vnoise(nCoord2);
          float mistField = smoothstep(0.26, 0.82, n1 * 0.55 + n2 * 0.45);

          float spread = mix(0.56, 0.40, ease);
          float radial = exp(-pow(max(mr / max(spread, 0.12), 0.0001), 1.75));
          float density = radial * mistField * (0.30 + 0.36 * t);

          return deepColor * (density * 0.90)
               + mainColor * (density * 0.62)
               + coreColor * (density * n2 * 0.24);
        }

        void main() {
          vec2 raw = (v_uv * 2.0 - 1.0) * 1.12;
          vec2 fwd = normalize(u_forward + vec2(0.0001, 0.0));
          vec2 right = vec2(-fwd.y, fwd.x);
          vec2 p = vec2(dot(raw, fwd), dot(raw, right));

          float t = clamp(u_pulse, 0.0, 1.0);
          float ease = 1.0 - pow(max(1.0 - t, 0.0001), 2.35);
          float appear = smoothstep(0.0, 0.14, t);
          float flatness = clamp(u_thickness, 0.6, 3.0);
          float tiltBase = clamp(0.42 / pow(max(flatness, 0.6), 0.35), 0.24, 0.50);

          vec3 coreCol = u_color.rgb;
          vec3 mainCol = u_accentColor.rgb;
          vec3 deepCol = u_deepColor.rgb;

          vec3 hdr = pfr_evalRings(p, t, ease, u_time, tiltBase, coreCol, mainCol, deepCol)
                   + pfr_evalStreamsAndCore(p, t, u_time, coreCol, mainCol, deepCol)
                   + pfr_evalFrostMist(p, t, ease, u_time, coreCol, mainCol, deepCol);

          float boundMask = 1.0 - smoothstep(0.84, 0.99, length(p));
          vec3 c = max(hdr, vec3(0.0)) * appear * boundMask * max(u_alphaMult, 0.0);
          vec3 shoulder = c / (1.0 + 0.16 * max(c - vec3(1.0), vec3(0.0)));
          vec3 target = clamp(mix(c, shoulder, step(vec3(1.0), c)), 0.0, 1.0);

          float alpha = max(target.r, max(target.g, target.b));
          vec3 outRgb = (alpha > 0.0005) ? clamp(target / alpha, 0.0, 1.0) : vec3(0.0);
          gl_FragColor = vec4(outRgb, alpha);
        }
    """
}

private fun toVec4(color: Color): ShaderUniformValue.Vec4 = ShaderUniformValue.Vec4(
    color.red / 255f,
    color.green / 255f,
    color.blue / 255f,
    color.alpha / 255f,
)
