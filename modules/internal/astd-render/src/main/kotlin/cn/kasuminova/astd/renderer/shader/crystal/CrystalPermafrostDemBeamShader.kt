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

object CrystalPermafrostDemBeamShader {

    const val DEFAULT_SPEED = 1.60f
    const val DEFAULT_INTENSITY = 1.00f
    const val DEFAULT_RENDER_ORDER = 114

    val DEFAULT_CORE_COLOR = ShaderUniformValue.Vec3(0.96f, 0.995f, 1.0f)
    val DEFAULT_MAIN_COLOR = ShaderUniformValue.Vec3(0.48f, 0.91f, 1.0f)
    val DEFAULT_MIST_COLOR = ShaderUniformValue.Vec3(0.14f, 0.56f, 0.94f)

    private const val EFFECT_ID = "astd_hy_permafrost_dem_beam"
    private const val PROGRAM_ID = "astd_hy_permafrost_dem_beam_program"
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
        geometry = ShaderGeometrySpec.OrientedQuad(halfWidthWorld = 360f, halfHeightWorld = 80f),
        material = ShaderMaterialSpec(ShaderBlendMode.Additive),
        uniformSchema = UNIFORMS,
        layer = ShaderEffectLayer.ScreenSpace,
        lifetimeSeconds = 1f,
        staleAfterSeconds = STALE_AFTER_SECONDS,
        renderRadius = 369f,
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
        require(aspect.isFinite()) { "Crystal permafrost DEM beam aspect must be finite: $aspect" }
        require(beamWidth.isFinite()) { "Crystal permafrost DEM beam beamWidth must be finite: $beamWidth" }
        require(speed.isFinite()) { "Crystal permafrost DEM beam speed must be finite: $speed" }
        require(intensity.isFinite()) { "Crystal permafrost DEM beam intensity must be finite: $intensity" }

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

        float pfd_sq(float v) {
          return v * v;
        }

        float pfd_hash(vec2 p) {
          p = fract(p * vec2(127.1, 311.7));
          p += dot(p, p + 34.23);
          return fract(p.x * p.y);
        }

        float pfm_hash(vec2 p) {
          p = fract(p * vec2(123.34, 456.21));
          p += dot(p, p + 45.32);
          return fract(p.x * p.y);
        }

        float pfm_vnoise(vec2 p) {
          vec2 i = floor(p);
          vec2 f = fract(p);
          vec2 u = f * f * (3.0 - 2.0 * f);
          float a = pfm_hash(i);
          float b = pfm_hash(i + vec2(1.0, 0.0));
          float c = pfm_hash(i + vec2(0.0, 1.0));
          float d = pfm_hash(i + vec2(1.0, 1.0));
          return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        float pfs_hexProj(float dx, float y, float tiltX, float r, float rot) {
          vec2 q = vec2(dx / max(tiltX, 0.001), y / max(r, 0.001));
          float c = cos(rot);
          float s = sin(rot);
          vec2 rq = vec2(q.x * c - q.y * s, q.x * s + q.y * c);
          vec2 a = abs(rq);
          return max(a.y, a.x * 0.8660254 + a.y * 0.5);
        }

        float pfs_splinterTri(vec2 q, float lenSz, float widSz) {
          float ay = abs(q.y);
          float dBack = -lenSz * 0.72 - q.x;
          vec2 n = normalize(vec2(widSz, 1.72 * lenSz));
          float dSlope = dot(vec2(q.x - lenSz, ay), n);
          return max(dBack, dSlope);
        }

        float pfs_diamondDist(vec2 q, float lenSz, float widSz) {
          vec2 n = normalize(vec2(widSz, lenSz));
          return dot(abs(q) - vec2(lenSz, 0.0), n);
        }

        vec3 evalPermafrostCore(vec2 uv, float time, float asp, float bw, float speed, vec3 coreColor, vec3 mainColor, vec3 mistColor) {
          float x = uv.x;
          float y = (uv.y - 0.5) * 2.0;

          float wx = (x - 0.032) * asp;
          float muzzleIn = smoothstep(0.008, 0.038, x);
          float endOut = 1.0 - smoothstep(0.945, 0.992, x);
          float axialEnv = muzzleIn * endOut;
          float edgeY = 1.0 - smoothstep(0.82, 0.99, abs(y));

          float jetSpread = mix(0.84, 1.28, smoothstep(0.04, 0.92, x));

          float tremor = (sin(wx * 6.2 - time * speed * 22.0) * 0.60
                        + sin(wx * 13.6 - time * speed * 36.0 + 1.3) * 0.40)
                        * 0.0064 * bw * smoothstep(0.04, 0.22, x);
          float dy = y - tremor;
          float ay = abs(dy);

          float machWave = 0.5 + 0.5 * sin(wx * 5.4 - time * speed * 25.0);
          float machSharp = pow(max(machWave, 0.0001), 2.6);

          float coreW = 0.045 * bw * mix(0.92, 1.12, x) * (0.88 + 0.24 * machSharp);
          float flowPulse = 0.85 + 0.15 * sin(wx * 6.0 - time * speed * 23.0)
                          + 0.11 * sin(wx * 14.2 - time * speed * 38.0 + 0.9);
          float coreHot = exp(-pfd_sq(ay / max(coreW * 0.48, 0.0020))) * flowPulse;
          float coreBody = exp(-pfd_sq(ay / max(coreW * 1.32, 0.0044))) * flowPulse;
          float machNode = exp(-pfd_sq(ay / max(coreW * 0.85, 0.0032))) * machSharp * 0.62;

          float chevronA = wx * 2.5 - time * speed * 16.0 - ay * 5.6;
          float chevronB = wx * 4.8 - time * speed * 24.0 - ay * 8.4 + 1.8;
          float chevronC = wx * 8.8 - time * speed * 33.0 - ay * 12.0 + 0.7;
          float streamA = pow(max(0.5 + 0.5 * sin(chevronA), 0.0001), 2.6);
          float streamB = pow(max(0.5 + 0.5 * sin(chevronB), 0.0001), 3.4);
          float streamC = pow(max(0.5 + 0.5 * sin(chevronC), 0.0001), 4.2);

          float chopA = 0.45 + 0.55 * smoothstep(0.25, 0.78, 0.5 + 0.5 * sin(wx * 11.4 - time * speed * 29.0 + sign(dy) * 1.2));
          float chopB = 0.35 + 0.65 * smoothstep(0.30, 0.82, 0.5 + 0.5 * sin(wx * 15.8 - time * speed * 37.0 - sign(dy) * 1.9));

          float innerSheathW = 0.145 * bw * jetSpread;
          float innerSheath = exp(-pow(max(ay / max(innerSheathW, 0.008), 0.0001), 1.82));

          float railOffset1 = 0.095 * bw * jetSpread * (0.93 + 0.09 * sin(wx * 3.1 - time * speed * 13.5));
          float bladeRail1 = exp(-pfd_sq((ay - railOffset1) / max(0.020 * bw, 0.0024)))
                           * (0.40 + 0.60 * streamA) * chopA;

          float railOffset2 = 0.195 * bw * jetSpread * (0.94 + 0.09 * cos(wx * 2.4 - time * speed * 10.2));
          float bladeRail2 = exp(-pfd_sq((ay - railOffset2) / max(0.025 * bw, 0.0032)))
                           * (0.28 + 0.72 * streamB) * chopB * 0.76 * smoothstep(0.05, 0.22, x);

          float serration = exp(-pfd_sq((ay - 0.142 * bw * jetSpread) / max(0.032 * bw, 0.0040)))
                          * streamC * 0.64 * smoothstep(0.05, 0.19, x);

          // Organic frost-crack micro arcs skimming along beam flanks
          float arcPath1 = (sin(wx * 4.2 - time * speed * 17.5) * 0.58 + sin(wx * 10.5 - time * speed * 28.0 + 1.4) * 0.42) * 0.16 * bw * jetSpread;
          float arcGate1 = smoothstep(0.32, 0.80, 0.5 + 0.5 * sin(wx * 2.2 - time * speed * 8.5 + 0.4));
          float crack1 = exp(-pfd_sq((y - arcPath1) / max(0.011 * bw, 0.0020))) * arcGate1 * 0.85 * smoothstep(0.05, 0.18, x);

          float arcPath2 = (cos(wx * 5.1 - time * speed * 20.5 + 2.1) * 0.55 + sin(wx * 12.2 - time * speed * 33.0) * 0.45) * 0.22 * bw * jetSpread;
          float arcGate2 = smoothstep(0.40, 0.86, 0.5 + 0.5 * sin(wx * 2.8 - time * speed * 10.2 + 2.5));
          float crack2 = exp(-pfd_sq((y - arcPath2) / max(0.010 * bw, 0.0020))) * arcGate2 * 0.72 * smoothstep(0.07, 0.22, x);

          // Strong muzzle throat and cryo-flame nozzle cone (no circular end spot)
          float ringScale = mix(0.35, 1.0, clamp(bw, 0.0, 1.0)) * max(bw, 1.0);
          float mr = length(vec2(wx, y));
          float nozzleSpot = exp(-pfd_sq(mr / max(0.125 * ringScale, 0.025))) * 1.24;
          float nozzleFlare = exp(-pfd_sq(wx / max(0.064 * ringScale, 0.018))) * exp(-pfd_sq(y / max(0.28 * ringScale, 0.05))) * 0.65;
          float nozzleCone = exp(-pfd_sq(y / max((0.072 + max(wx, 0.0) * 0.18) * ringScale, 0.012)))
                           * smoothstep(-0.04, 0.045, wx) * exp(-max(wx, 0.0) / 0.86) * 0.64;

          vec3 col = mistColor * (innerSheath * 0.42 + nozzleCone * 0.58 + bladeRail2 * 0.30)
                   + mainColor * (coreBody * 0.86 + innerSheath * (0.50 + 0.38 * streamA) + (bladeRail1 + bladeRail2) * 0.88 + serration * 0.68 + (crack1 + crack2) * 0.82 + nozzleCone * 0.54 + nozzleFlare * 0.78)
                   + coreColor * (coreHot * 1.66 + coreBody * 0.62 + machNode + bladeRail1 * 0.40 + serration * 0.32 + (crack1 + crack2) * 0.56 + nozzleSpot + nozzleFlare * 0.52);
          return col * axialEnv * edgeY;
        }

        vec3 evalPermafrostShards(vec2 uv, float time, float asp, float bw, float speed, vec3 coreColor, vec3 mainColor, vec3 mistColor) {
          float x = uv.x;
          float y = (uv.y - 0.5) * 2.0;

          float axialEnv = smoothstep(0.014, 0.062, x) * (1.0 - smoothstep(0.92, 0.99, x));
          float edgeY = 1.0 - smoothstep(0.82, 0.99, abs(y));
          float wx = (x - 0.032) * asp * 2.0;

          // Part A: Heavy fractured 3D hex compression rings with overload clefts
          vec3 ringAcc = vec3(0.0);
          float spacing = 2.20;
          float travel = time * speed * 6.30;
          float uRing = wx - travel;
          float baseCell = floor(uRing / spacing);
          float eps = 0.0025;

          for (int k = -1; k <= 1; k++) {
            float idx = baseCell + float(k);
            float cx = (idx + 0.5) * spacing + travel;
            float nx = cx / max(asp * 2.0, 2.0) + 0.032;
            if (nx < 0.02 || nx > 0.98) continue;

            float life = smoothstep(0.03, 0.11, nx) * (1.0 - smoothstep(0.86, 0.97, nx));
            if (life <= 0.001) continue;

            float ringScale = mix(0.35, 1.0, clamp(bw, 0.0, 1.0)) * max(bw, 1.0);
            float ringR = mix(0.25, 0.42, smoothstep(0.04, 0.92, nx)) * ringScale;
            float tiltX = ringR * 0.28;
            float dx = wx - cx;
            if (abs(dx) > ringR * 1.65) continue;

            float rot = idx * 0.64 + time * speed * 0.72;
            float d0 = pfs_hexProj(dx, y, tiltX, ringR, rot) - 1.0;
            float gx = (pfs_hexProj(dx + eps, y, tiltX, ringR, rot) - pfs_hexProj(dx - eps, y, tiltX, ringR, rot)) / (2.0 * eps);
            float gy = (pfs_hexProj(dx, y + eps, tiltX, ringR, rot) - pfs_hexProj(dx, y - eps, tiltX, ringR, rot)) / (2.0 * eps);
            float safeGrad = max(length(vec2(gx, gy)), 0.5);
            float distWorld = abs(d0) / safeGrad;

            vec2 q = vec2(dx / max(tiltX, 0.001), y / max(ringR, 0.001));
            float cRot = cos(rot);
            float sRot = sin(rot);
            vec2 rq = vec2(q.x * cRot - q.y * sRot, q.x * sRot + q.y * cRot);
            float ang = (length(rq) > 0.0001) ? atan(rq.y, rq.x) : 0.0;

            float cleftPhase = ang * 2.0 + idx * 1.9;
            float cleftWave = smoothstep(0.76, 0.94, 0.5 + 0.5 * cos(cleftPhase));
            float ringKeep = 1.0 - 0.85 * cleftWave;

            float strokeCore = exp(-pfd_sq(distWorld / 0.0195)) * ringKeep;
            float strokeGlow = exp(-pfd_sq(distWorld / 0.052)) * 0.50 * ringKeep;

            float dOuter = pfs_hexProj(dx - tiltX * 0.16, y, tiltX * 1.15, ringR * 1.15, rot + 0.08) - 1.0;
            float outerSplinter = exp(-pfd_sq(abs(dOuter) / max(safeGrad * 0.87, 0.5) / 0.015)) * cleftWave * 0.92;

            float dx2 = dx + tiltX * 0.56;
            float dEcho = pfs_hexProj(dx2, y, tiltX * 0.80, ringR * 0.80, rot + 0.5236) - 1.0;
            float echoStroke = exp(-pfd_sq(abs(dEcho) / (safeGrad * 1.24) / 0.0135)) * 0.44;

            float depthSide = mix(0.45, 1.18, smoothstep(-tiltX * 0.72, tiltX * 0.72, dx));
            float cornerWave = pow(max(0.5 + 0.5 * cos(ang * 6.0), 0.0001), 6.5);
            float cornerGlint = strokeCore * cornerWave * 0.92;

            vec3 rCol = mistColor * (strokeGlow * 0.65)
                      + mainColor * (strokeCore * 0.94 + strokeGlow * 0.68 + echoStroke * 0.85 + outerSplinter * 0.92)
                      + coreColor * (strokeCore * 0.50 + cornerGlint + echoStroke * 0.26 + outerSplinter * 0.58);
            ringAcc += rCol * depthSide * life;
          }

          // Part B: Dual-lane translucent ice-blade splinters streaming along beam
          vec3 shardAcc = vec3(0.0);
          float jetSpread = mix(0.84, 1.28, smoothstep(0.04, 0.92, x));
          float shardSpan = mix(0.45, 1.0, clamp(bw, 0.0, 1.0)) * max(bw, 1.0);

          // Lane 0: larger shards
          float laneScale0 = 2.65;
          float sx0 = wx * laneScale0 - time * speed * 15.5;
          float baseIx0 = floor(sx0);
          float fx0 = fract(sx0);
          for (int dx = -1; dx <= 1; dx++) {
            float ix = baseIx0 + float(dx);
            float h0 = pfd_hash(vec2(ix, 3.17));
            if (h0 < 0.22) continue;
            float h1 = pfd_hash(vec2(ix, 11.41));
            float h2 = pfd_hash(vec2(ix, 23.79));
            float h3 = pfd_hash(vec2(ix, 37.13));

            float side = (h1 > 0.5) ? 1.0 : -1.0;
            float py = side * mix(0.11, 0.44, fract(h1 * 2.0)) * jetSpread * shardSpan;
            float px = float(dx) + 0.18 + h3 * 0.64;
            vec2 rel = vec2((fx0 - px) / laneScale0, y - py);

            float tilt = side * mix(0.04, 0.18, h2);
            float ct = cos(tilt);
            float st = sin(tilt);
            vec2 q = vec2(rel.x * ct - rel.y * st, rel.x * st + rel.y * ct);

            float lenSz = mix(0.042, 0.082, h2);
            float widSz = lenSz * mix(0.28, 0.42, h3);
            float sd = (h0 > 0.56) ? pfs_splinterTri(q, lenSz, widSz) : pfs_diamondDist(q, lenSz, widSz);

            float bodyFill = (1.0 - smoothstep(-0.002, 0.0035, sd)) * 0.58;
            float rimEdge = exp(-pfd_sq(sd / 0.0036));
            float tipShine = exp(-pfd_sq((q.x - lenSz * 0.62) / max(lenSz * 0.36, 0.01))) * exp(-pfd_sq(q.y / max(widSz * 0.55, 0.006))) * 0.85;
            float wake = exp(-pfd_sq((q.x + lenSz * 1.45) / max(lenSz * 1.90, 0.02))) * exp(-pfd_sq(q.y / max(widSz * 0.34, 0.005))) * (1.0 - smoothstep(-0.02, 0.01, q.x)) * 0.62;

            float alphaSh = mix(0.58, 1.0, h0);
            shardAcc += (mistColor * (bodyFill * 0.65 + wake * 0.55)
                       + mainColor * (bodyFill * 0.82 + rimEdge * 0.90 + wake * 0.85)
                       + coreColor * (rimEdge * 0.72 + tipShine)) * alphaSh;
          }

          // Lane 1: faster medium-fine shards
          float laneScale1 = 4.10;
          float sx1 = wx * laneScale1 - time * speed * 21.0 + 7.3;
          float baseIx1 = floor(sx1);
          float fx1 = fract(sx1);
          for (int dx = -1; dx <= 1; dx++) {
            float ix = baseIx1 + float(dx);
            float h0 = pfd_hash(vec2(ix, 5.83));
            if (h0 < 0.20) continue;
            float h1 = pfd_hash(vec2(ix, 17.29));
            float h2 = pfd_hash(vec2(ix, 29.61));
            float h3 = pfd_hash(vec2(ix, 43.07));

            float side = (h1 > 0.5) ? 1.0 : -1.0;
            float py = side * mix(0.08, 0.48, fract(h1 * 2.0)) * jetSpread * shardSpan;
            float px = float(dx) + 0.16 + h3 * 0.68;
            vec2 rel = vec2((fx1 - px) / laneScale1, y - py);

            float tilt = side * mix(0.03, 0.16, h2);
            float ct = cos(tilt);
            float st = sin(tilt);
            vec2 q = vec2(rel.x * ct - rel.y * st, rel.x * st + rel.y * ct);

            float lenSz = mix(0.024, 0.048, h2);
            float widSz = lenSz * mix(0.28, 0.42, h3);
            float sd = (h0 > 0.54) ? pfs_splinterTri(q, lenSz, widSz) : pfs_diamondDist(q, lenSz, widSz);

            float bodyFill = (1.0 - smoothstep(-0.0018, 0.0030, sd)) * 0.58;
            float rimEdge = exp(-pfd_sq(sd / 0.0030));
            float tipShine = exp(-pfd_sq((q.x - lenSz * 0.60) / max(lenSz * 0.36, 0.008))) * exp(-pfd_sq(q.y / max(widSz * 0.52, 0.005))) * 0.80;
            float wake = exp(-pfd_sq((q.x + lenSz * 1.40) / max(lenSz * 1.85, 0.015))) * exp(-pfd_sq(q.y / max(widSz * 0.32, 0.004))) * (1.0 - smoothstep(-0.016, 0.008, q.x)) * 0.58;

            float alphaSh = mix(0.52, 0.96, h0);
            shardAcc += (mistColor * (bodyFill * 0.60 + wake * 0.50)
                       + mainColor * (bodyFill * 0.78 + rimEdge * 0.86 + wake * 0.82)
                       + coreColor * (rimEdge * 0.68 + tipShine)) * alphaSh * 0.90;
          }

          // Part C: High-frequency fine ice-dust needle rain
          vec3 dustAcc = vec3(0.0);
          float dustScale = 6.4;
          float sxD = wx * dustScale - time * speed * 25.0 + 13.7;
          float baseIxD = floor(sxD);
          float fxD = fract(sxD);
          for (int dx = -1; dx <= 1; dx++) {
            float ix = baseIxD + float(dx);
            float hA = pfd_hash(vec2(ix, 2.71));
            if (hA < 0.24) continue;
            float hB = pfd_hash(vec2(ix, 9.19));
            float hC = pfd_hash(vec2(ix, 21.37));

            float side = (hB > 0.5) ? 1.0 : -1.0;
            float py = side * mix(0.055, 0.50, fract(hB * 2.0)) * jetSpread * shardSpan;
            float px = float(dx) + 0.18 + hC * 0.64;
            float ddx = fxD - px;
            float ddy = y - py;

            float tailW = (ddx < 0.0) ? 0.34 : 0.048;
            float needle = exp(-(pfd_sq(ddx / tailW) + pfd_sq(ddy / 0.0075)));
            float glint = exp(-(abs(ddx) / 0.032 + abs(ddy) / 0.015));
            float twinkle = 0.54 + 0.46 * sin(time * 22.0 + ix * 6.1);

            dustAcc += (mainColor * needle * 0.78 + coreColor * glint * 1.08) * twinkle * mix(0.45, 1.0, hA);
          }

          return (ringAcc * 0.66 + shardAcc * 0.95 + dustAcc * 0.72) * axialEnv * edgeY;
        }

        vec3 evalPermafrostMist(vec2 uv, float time, float asp, float bw, float speed, vec3 coreColor, vec3 mainColor, vec3 mistColor) {
          float x = uv.x;
          float y = (uv.y - 0.5) * 2.0;
          float ay = abs(y);

          float wx = (x - 0.032) * asp;
          float muzzleIn = smoothstep(0.010, 0.072, x);
          float endOut = 1.0 - smoothstep(0.90, 0.992, x);
          float axialEnv = muzzleIn * endOut;
          float edgeY = 1.0 - smoothstep(0.75, 0.99, ay);

          float mistGrow = smoothstep(0.0, 0.38, time);
          float mistWave = smoothstep(0.0, 0.26, time - x * 0.14);
          float mistAlphaIn = smoothstep(0.0, 0.30, time) * mix(0.20, 1.0, mistWave);

          float mistSpan = mix(0.45, 1.0, clamp(bw, 0.0, 1.0)) * max(bw, 1.0);
          float plumeSpread = mix(0.36, 0.76, pow(max(smoothstep(0.02, 0.92, x), 0.0001), 0.70))
                            * mistSpan
                            * mix(0.24, 1.0, mistGrow);
          float ny = y / max(plumeSpread, 0.06);
          float sideSign = (y >= 0.0) ? 1.0 : -1.0;

          // Layer 1: high-speed blizzard streaks
          vec2 p1 = vec2(wx * 2.05 - time * speed * 7.4, ny * 2.45 - sideSign * wx * 0.32);
          float n1 = pfm_vnoise(p1);
          float n1Detail = pfm_vnoise(p1 * 2.35 + vec2(-time * speed * 3.2, 3.7 + n1 * 0.68));
          float wispField = n1 * 0.56 + n1Detail * 0.44;

          // Layer 2: domain-warped billowing cryo clouds
          vec2 p2 = vec2(wx * 1.08 - time * speed * 3.5 + 4.1, ny * 1.42 - sideSign * (time * speed * 0.78 + wx * 0.22));
          float n2 = pfm_vnoise(p2);
          float n2Curl = pfm_vnoise(p2 * 2.05 + vec2(n1 * 1.15, -n1 * 0.95));
          float cloudField = n2 * 0.48 + n2Curl * 0.52;

          // Layer 3: fine frost-powder grain layer
          vec2 p3 = vec2(wx * 4.6 - time * speed * 11.2 + 8.9, ny * 5.2 - sideSign * wx * 0.26);
          float powderNoise = pfm_vnoise(p3);

          float mistRaw = wispField * 0.48 + cloudField * 0.52;
          float mistBillow = smoothstep(0.20, 0.78, mistRaw);
          float mistFineWisp = smoothstep(0.32, 0.82, wispField);
          float curlCrest = smoothstep(0.52, 0.86, cloudField) * mistBillow;
          float powderSpark = smoothstep(0.60, 0.92, powderNoise) * mistBillow;

          float coreCarve = mix(0.42, 1.0, smoothstep(0.04, 0.20, ay));
          float radialSoft = exp(-pow(max(ay / max(plumeSpread * 0.98, 0.10), 0.0001), 1.62));
          float radialInner = exp(-pow(max(ay / max(plumeSpread * 0.54, 0.06), 0.0001), 1.82));
          float axialDensity = mix(0.80, 1.18, smoothstep(0.04, 0.42, x));

          float cloudLayer = radialSoft * mistBillow * axialDensity * 0.58 * coreCarve;
          float wispLayer = radialInner * mistFineWisp * axialDensity * 0.50 * coreCarve;
          float crestLayer = radialSoft * curlCrest * axialDensity * 0.30 * coreCarve;
          float powderLayer = radialSoft * powderSpark * axialDensity * 0.34 * coreCarve;

          vec3 col = mistColor * (cloudLayer * 0.95 + wispLayer * 0.38)
                   + mainColor * (cloudLayer * 0.60 + wispLayer * 0.82 + crestLayer * 0.60 + powderLayer * 0.70)
                   + coreColor * (wispLayer * 0.36 + crestLayer * 0.62 + powderLayer * 0.88 + cloudLayer * radialInner * 0.24);
          return col * axialEnv * edgeY * mistAlphaIn;
        }

        void main() {
          float asp = max(u_aspect, 1.0);
          float bw = clamp(u_beamWidth, 0.08, 2.5);

          vec3 hdr = evalPermafrostCore(v_uv, u_time, asp, bw, u_speed, u_coreColor, u_mainColor, u_mistColor)
                   + evalPermafrostShards(v_uv, u_time, asp, bw, u_speed, u_coreColor, u_mainColor, u_mistColor)
                   + evalPermafrostMist(v_uv, u_time, asp, bw, u_speed, u_coreColor, u_mainColor, u_mistColor);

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
