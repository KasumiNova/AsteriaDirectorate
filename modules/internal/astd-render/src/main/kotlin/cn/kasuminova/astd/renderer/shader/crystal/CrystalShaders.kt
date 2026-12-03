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

    /**
     * [aspectFlat] 控制横扁度：1.0 为正六方锁定阵，>1.0（如 2.2）为极寒切割刃横向扁平聚焦刃口。
     */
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
    ) {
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
                ),
            ),
            renderOrder = renderOrder,
        )
    }

    // NOTE: GLSL comments must be ASCII only for Starsector OpenGL lexer compatibility.
    private const val FRAGMENT_PRISM_RETICLE = """
        uniform float u_time;
        uniform float u_alphaMult;
        uniform float u_pulse;
        uniform float u_thickness;
        uniform vec2 u_forward;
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

        void main() {
          vec2 raw = (v_uv * 2.0 - 1.0) * 1.12;
          vec2 fwd = normalize(u_forward + vec2(0.0001, 0.0));
          vec2 right = vec2(-fwd.y, fwd.x);
          vec2 local = vec2(dot(raw, fwd), dot(raw, right));

          float t = clamp(u_pulse, 0.0, 1.0);
          float ease = 1.0 - pow(1.0 - t, 2.0);
          vec2 shaped = vec2(local.x * max(u_thickness, 0.6), local.y);

          float rotOuter = (1.0 - ease) * 1.0472 + u_time * 0.35;
          float rotInner = -(1.0 - ease) * 1.5708 - u_time * 0.55;

          float hOuter = hexDist(rot2(shaped, rotOuter));
          float hMid = hexDist(rot2(shaped, -rotOuter * 0.65));
          float hInner = hexDist(rot2(shaped, rotInner));

          float rOuter = mix(0.86, 0.48, ease);
          float rMid = mix(0.64, 0.31, ease);
          float rInner = mix(0.42, 0.16, ease);

          float ringOuter = exp(-pow((hOuter - rOuter) / 0.036, 2.0)) * 0.72;
          float ringMid = exp(-pow((hMid - rMid) / 0.032, 2.0)) * 0.85;
          float ringInner = exp(-pow((hInner - rInner) / 0.028, 2.0)) * (0.75 + 0.45 * t);

          float axisLine = exp(-pow(local.y / 0.026, 2.0)) * smoothstep(-0.08, 0.08, local.x)
                         * (1.0 - smoothstep(0.72, 1.04, local.x)) * smoothstep(0.28, 0.95, t);
          float coreSpot = exp(-pow(length(shaped) / mix(0.18, 0.09, t), 2.0)) * (0.35 + 0.85 * t * t);

          float edgeMask = 1.0 - smoothstep(0.94, 1.08, length(raw));
          float body = (ringOuter + ringMid) * smoothstep(0.0, 0.15, t);
          float hot = ringInner + axisLine * 0.95 + coreSpot;

          vec3 col = u_accentColor.rgb * body + u_color.rgb * hot;
          float alpha = clamp((body + hot) * edgeMask * u_alphaMult, 0.0, 1.0);
          gl_FragColor = vec4(col, alpha);
        }
    """
}

private fun toVec4(color: Color): ShaderUniformValue.Vec4 = ShaderUniformValue.Vec4(
    color.red / 255f,
    color.green / 255f,
    color.blue / 255f,
    color.alpha / 255f,
)
