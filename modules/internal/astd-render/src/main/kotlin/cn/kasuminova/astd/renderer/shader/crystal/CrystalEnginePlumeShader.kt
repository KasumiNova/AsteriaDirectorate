package cn.kasuminova.astd.renderer.shader.crystal

import cn.kasuminova.astd.impl.render.ShaderClip
import cn.kasuminova.astd.impl.render.ShaderCompatibility
import cn.kasuminova.astd.impl.render.ShaderGlState
import cn.kasuminova.astd.renderer.crystal.CrystalPlumeQuadGeometry
import org.lwjgl.BufferUtils
import org.lwjgl.opengl.ARBVertexArrayObject
import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL15
import org.lwjgl.opengl.GL20
import org.lwjgl.opengl.GL30
import org.lwjgl.opengl.GLContext
import java.nio.FloatBuffer
import kotlin.math.cos
import kotlin.math.sin

object CrystalEnginePlumeShader {

    const val ATTR_POSITION = 0
    const val ATTR_UV = 1
    const val ATTR_PARAMS0 = 2
    const val ATTR_PARAMS1 = 3

    private const val PROGRAM_ID = "astd_crystal_engine_plume_batch"

    // NOTE: GLSL sources and comments must be ASCII only for Starsector OpenGL lexer compatibility.
    const val VERTEX_SOURCE = """
        attribute vec2 a_position;
        attribute vec2 a_uv;
        attribute vec4 a_params0;
        attribute vec4 a_params1;

        uniform vec2 u_clipCenter;
        uniform vec4 u_clipTransform;

        varying vec2 v_uv;
        varying vec4 v_params0;
        varying vec4 v_params1;

        void main() {
          v_uv = a_uv;
          v_params0 = a_params0;
          v_params1 = a_params1;
          vec2 clip = (a_position - u_clipCenter) * u_clipTransform.xy + u_clipTransform.zw;
          gl_Position = vec4(clip, 0.0, 1.0);
        }
    """

    const val FRAGMENT_SOURCE = """
        uniform float u_time;

        varying vec2 v_uv;
        varying vec4 v_params0;
        varying vec4 v_params1;

        float cpf_sq(float v) {
          return v * v;
        }

        float cpf_h(vec2 p) {
          vec2 q = fract(p * vec2(127.1, 311.7));
          q += dot(q, q + 34.23);
          return fract(q.x * q.y);
        }

        float cpf_vn(vec2 p) {
          vec2 i = floor(p);
          vec2 f = fract(p);
          vec2 u = f * f * (3.0 - 2.0 * f);
          return mix(
            mix(cpf_h(i), cpf_h(i + vec2(1.0, 0.0)), u.x),
            mix(cpf_h(i + vec2(0.0, 1.0)), cpf_h(i + vec2(1.0, 1.0)), u.x),
            u.y
          );
        }

        void main() {
          float alphaScale = clamp(v_params1.z, 0.0, 1.5);
          if (alphaScale <= 0.001) {
            gl_FragColor = vec4(0.0);
            return;
          }
          float th = clamp(v_params0.x, 0.0, 1.45);
          float alive = smoothstep(0.01, 0.07, th);
          float edgeX = smoothstep(0.0, 0.06, v_uv.x) * (1.0 - smoothstep(0.84, 1.0, v_uv.x));
          float edgeY = smoothstep(0.0, 0.10, v_uv.y) * (1.0 - smoothstep(0.90, 1.0, v_uv.y));
          float edgeMask = edgeX * edgeY * alive;
          if (edgeMask <= 0.001) {
            gl_FragColor = vec4(0.0);
            return;
          }

          float st = clamp(v_params0.y, 0.0, 1.0);
          float vt = clamp(v_params0.z, 0.0, 1.0);
          float bend = clamp(v_params0.w, -1.0, 1.0);
          float seed = v_params1.x;
          float asp = max(v_params1.y, 0.5);

          float wx = (v_uv.x - 0.16) * asp * 2.0;
          float wy = (v_uv.y - 0.5) * 2.0;

          float thNorm = clamp(th, 0.0, 1.25);
          float plumeLen = mix(0.88, 2.88, pow(max(thNorm / 1.25, 0.0001), 0.72));
          plumeLen = mix(plumeLen, max(plumeLen * 0.76, 0.95), vt * 0.55);
          float uAxis = max(wx, 0.0) / max(plumeLen, 0.35);
          if (wx < -0.50 || uAxis > 1.25) {
            gl_FragColor = vec4(0.0);
            return;
          }

          float flowT = v_params1.w;
          float s1 = seed * 6.28318;
          float s2 = seed * 11.73;

          float bendAmt = bend * 0.38 * uAxis * uAxis;
          float sway = (sin(wx * 1.65 - flowT * 2.4 + s1) * 0.055
                     +  sin(wx * 2.95 - flowT * 3.9 + s2) * 0.024) * smoothstep(0.06, 0.80, uAxis);
          float py = wy - bendAmt - sway;

          // 2-octave fast continuous flow noise (zero texture reads)
          float n1 = cpf_vn(vec2(wx * 1.45 - flowT * 1.65 + seed * 3.1, py * 2.85 + seed * 5.7));
          float n2 = cpf_vn(vec2(wx * 2.95 - flowT * 2.90 + seed * 7.3, py * 5.40 - flowT * 0.35 + seed * 2.1));
          float fbm = n1 * 0.65 + n2 * 0.35;
          float warpY = ((n1 - 0.5) * 0.24 + (n2 - 0.5) * 0.11 + 0.045 * sin(wx * 3.1 - flowT * 3.3 + s1)) * smoothstep(-0.16, 0.42, wx);
          float ny = py + warpY;

          // Organic overflowing envelope
          float backFade = smoothstep(-0.34, 0.05, wx);
          float swell = 1.0 + 0.36 * sin(clamp(uAxis, 0.0, 1.0) * 3.14159) * exp(-uAxis * 1.25);
          float taper = pow(max(1.0 - smoothstep(0.05, 1.08, uAxis), 0.0001), 0.72);
          float envW = mix(0.22, 0.29, clamp(th, 0.0, 1.0)) * mix(1.0, 1.18, vt) * swell * (0.18 + 0.82 * taper);

          // 1. Cohesive cleft origin
          float rx = (wx + 0.03) / mix(0.21, 0.30, clamp(th, 0.0, 1.0));
          float ry = (wy + warpY * 0.22) / mix(0.14, 0.19, clamp(th, 0.0, 1.0));
          float rSq = rx * rx + ry * ry;
          float rootCore = exp(-rSq * 3.4) * (0.64 + 0.38 * clamp(th, 0.0, 1.15));
          float rootHalo = exp(-rSq * 0.82) * 0.40;

          // 2. Sculpted inner plasma stream with silk ridges
          float rA0 = 1.0 - abs(n1 * 2.0 - 1.0);
          float rB0 = 1.0 - abs(n2 * 2.0 - 1.0);
          float silk = pow(max(clamp(rA0 * 0.62 + rB0 * 0.38, 0.0, 1.0), 0.0001), 1.35);
          float surge = 0.64 + 0.36 * sin(wx * 3.5 - flowT * 4.8 + (n1 - 0.5) * 2.8 + s1);

          float coreW = max(envW * (0.28 + 0.14 * (1.0 - clamp(uAxis, 0.0, 1.0))), 0.034);
          float coreSpine = exp(-cpf_sq(ny / coreW)) * backFade * (1.0 - smoothstep(0.16, 0.90, uAxis)) * (0.58 + 0.42 * silk) * surge;
          float core = clamp((rootCore * 0.92 + coreSpine * mix(0.62, 1.16, clamp(th, 0.0, 1.15))) * edgeMask, 0.0, 1.65);

          // 3. Overflowing auroral ribbons: emerge tightly from cleft, then blossom outward
          float ribAx = smoothstep(-0.20, 0.08, wx) * (1.0 - smoothstep(0.22, 1.12, uAxis));
          float spread = 0.36 + 0.64 * smoothstep(0.02, 0.36, uAxis);
          float offTop = envW * spread * (0.60 + sin(wx * 2.25 - flowT * 2.85 + s1) * 0.34 + (n1 - 0.5) * 0.42);
          float offBot = -envW * spread * (0.58 + cos(wx * 2.60 - flowT * 3.25 + s2) * 0.36 + (n2 - 0.5) * 0.40);
          float offMid = envW * spread * 0.42 * sin(wx * 3.85 - flowT * 4.45 + s1 * 0.6 + 1.4) + (n1 - 0.5) * 0.07;
          float tkOut = max(envW * 0.23, 0.030);
          float tkIn = max(envW * 0.18, 0.024);
          float rTop = exp(-cpf_sq((py - offTop + warpY * 0.52) / tkOut)) * (0.55 + 0.45 * rA0);
          float rBot = exp(-cpf_sq((py - offBot + warpY * 0.52) / tkOut)) * (0.55 + 0.45 * rB0);
          float rMid = exp(-cpf_sq((py - offMid + warpY * 0.68) / tkIn)) * (0.52 + 0.48 * silk);

          float bodySheet = exp(-cpf_sq(ny / max(envW * (0.90 + 0.28 * (fbm - 0.5)), 0.06))) * (0.42 + 0.78 * silk) * (0.68 + 0.32 * surge);
          float wispGate = smoothstep(0.16, 0.50, uAxis) * (1.0 - smoothstep(0.62, 1.14, uAxis));
          float wispBase = max(0.5 + 0.5 * sin(ny * 15.0 + (n2 - 0.5) * 4.8 + wx * 2.2 - flowT * 4.8 + s2), 0.0001);
          float wisps = pow(wispBase, 2.5) * exp(-cpf_sq(ny / max(envW * 1.16, 0.07))) * wispGate * 0.66;
          float ribbon = clamp((bodySheet * 0.68 + rTop * 0.76 + rBot * 0.76 + rMid * 0.66 + wisps) * ribAx * mix(0.65, 1.16, clamp(th, 0.0, 1.15)) * edgeMask, 0.0, 1.72);

          // 4. Outer overflowing aura mist
          float mistBody = exp(-cpf_sq(ny / max(envW * 1.42, 0.12))) * smoothstep(-0.36, 0.06, wx) * (1.0 - smoothstep(0.20, 1.16, uAxis)) * (0.48 + 0.52 * fbm);
          float mist = clamp((rootHalo + mistBody * 0.66) * mix(0.64, 1.0, clamp(th, 0.0, 1.0)) * edgeMask, 0.0, 1.2);

          // 5. Crisp drifting crystal motes strictly hugging wake (zero cell clipping)
          float moteGate = smoothstep(0.06, 0.26, uAxis) * (1.0 - smoothstep(0.58, 1.12, uAxis))
                         * exp(-cpf_sq(py / max(mix(0.26, 0.36, clamp(th, 0.0, 1.0)) * (1.0 - 0.55 * smoothstep(0.25, 1.08, uAxis)), 0.11)))
                         * edgeMask;
          float motes = 0.0;
          if (moteGate > 0.004) {
            float str = mix(1.15, 1.50, clamp(th, 0.0, 1.0));
            vec2 pA = vec2(wx * 2.8 - flowT * 1.45 + seed * 9.1, py * 4.8 + sin(wx * 1.8 - flowT * 1.6) * 0.20 + seed * 5.3);
            vec2 idA = floor(pA);
            vec2 gvA = fract(pA) - 0.5;
            float hA = cpf_h(idA + vec2(seed * 3.7, 1.1));
            if (hA > 0.64) {
              float hA2 = cpf_h(idA + vec2(7.3, seed * 2.9));
              vec2 dA = gvA - vec2((hA - 0.82) * 0.72, (hA2 - 0.5) * 0.38);
              float cfA = (1.0 - smoothstep(0.34, 0.50, abs(gvA.x))) * (1.0 - smoothstep(0.34, 0.50, abs(gvA.y)));
              motes += exp(-(abs(dA.x) / str + abs(dA.y) * 1.15) * 23.0) * cfA * (0.55 + 0.45 * sin(u_time * 8.5 + hA * 31.4)) * 0.95;
            }
            vec2 pB = vec2(wx * 4.3 - flowT * 1.90 + seed * 13.7, py * 6.8 - cos(wx * 2.4 - flowT * 2.1) * 0.18 + seed * 8.1);
            vec2 idB = floor(pB);
            vec2 gvB = fract(pB) - 0.5;
            float hB = cpf_h(idB + vec2(4.2, seed * 6.1));
            if (hB > 0.68) {
              float hB2 = cpf_h(idB + vec2(seed * 1.9, 9.4));
              vec2 dB = gvB - vec2((hB - 0.84) * 0.70, (hB2 - 0.5) * 0.36);
              float cfB = (1.0 - smoothstep(0.34, 0.50, abs(gvB.x))) * (1.0 - smoothstep(0.34, 0.50, abs(gvB.y)));
              motes += exp(-(abs(dB.x) / (str * 1.1) + abs(dB.y) * 1.25) * 26.0) * cfB * (0.50 + 0.50 * cos(u_time * 11.0 + hB2 * 25.1)) * 0.72;
            }
            motes = clamp(motes * moteGate * mix(0.65, 1.15, clamp(th, 0.0, 1.1)), 0.0, 1.3);
          }

          // 6. Crystal stance / vent palette + shoulder tonemap unpremultiply
          vec3 outerCol = mix(mix(vec3(0.07, 0.32, 0.88), vec3(0.30, 0.10, 0.82), st), vec3(0.46, 0.76, 0.94), vt * 0.84);
          vec3 midCol   = mix(mix(vec3(0.26, 0.86, 1.00), vec3(0.76, 0.34, 1.00), st), vec3(0.76, 0.93, 1.00), vt * 0.84);
          vec3 coreCol  = mix(mix(vec3(0.90, 0.99, 1.00), vec3(0.95, 0.84, 1.00), st), vec3(0.94, 0.99, 1.00), vt * 0.80);

          float wave = clamp(0.42 * silk + 0.28 * surge + 0.30 * (1.0 - clamp(uAxis, 0.0, 1.0)), 0.0, 1.0);
          vec3 ribTint = mix(outerCol, midCol, clamp(0.25 + 0.75 * wave, 0.0, 1.0));
          vec3 prismEdge = vec3(0.24, 0.90, 1.00) * (st * (1.0 - vt * 0.82) * ribbon * (1.0 - clamp(core, 0.0, 1.0)) * 0.44);
          float boost = mix(0.72, 1.18, clamp(th, 0.0, 1.25));

          vec3 hdr = (outerCol * (mist * 0.64)
                   + ribTint * (ribbon * 0.98)
                   + prismEdge
                   + mix(midCol, coreCol, smoothstep(0.32, 1.10, core)) * (core * 1.18)
                   + mix(midCol, coreCol, 0.65) * (motes * 1.25)) * boost;

          vec3 c = max(hdr, vec3(0.0));
          vec3 mapped = c / (vec3(1.0) + c * 0.46);
          float a = clamp(max(mapped.r, max(mapped.g, mapped.b)), 0.0, 1.0);
          vec3 outRgb = a > 0.0005 ? clamp(mapped / a, 0.0, 1.0) : vec3(0.0);
          gl_FragColor = vec4(outRgb, a * clamp(alphaScale, 0.0, 1.0));
        }
    """

    fun compileProgram(): Int {
        val shadingLanguageVersion = GL11.glGetString(GL20.GL_SHADING_LANGUAGE_VERSION)
            ?: throw IllegalStateException("Missing GLSL version while compiling $PROGRAM_ID")
        val isGles = ShaderCompatibility.isGles(shadingLanguageVersion)
        val vertSrc = if (isGles) "#version 100\n$VERTEX_SOURCE" else VERTEX_SOURCE
        val fragSrc = ShaderCompatibility.fragmentSource(FRAGMENT_SOURCE, shadingLanguageVersion)

        val vertexShader = compileShader(GL20.GL_VERTEX_SHADER, "vertex", vertSrc)
        var fragmentShader = 0
        try {
            fragmentShader = compileShader(GL20.GL_FRAGMENT_SHADER, "fragment", fragSrc)
            val program = GL20.glCreateProgram()
            check(program != 0) { "Failed to create shader program $PROGRAM_ID" }
            GL20.glAttachShader(program, vertexShader)
            GL20.glAttachShader(program, fragmentShader)
            GL20.glBindAttribLocation(program, ATTR_POSITION, "a_position")
            GL20.glBindAttribLocation(program, ATTR_UV, "a_uv")
            GL20.glBindAttribLocation(program, ATTR_PARAMS0, "a_params0")
            GL20.glBindAttribLocation(program, ATTR_PARAMS1, "a_params1")
            GL20.glLinkProgram(program)
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
                val message = GL20.glGetProgramInfoLog(program, 4096)
                GL20.glDeleteProgram(program)
                throw IllegalStateException("Failed to link shader program $PROGRAM_ID: $message")
            }
            return program
        } finally {
            GL20.glDeleteShader(vertexShader)
            if (fragmentShader != 0) GL20.glDeleteShader(fragmentShader)
        }
    }

    private fun compileShader(type: Int, stage: String, source: String): Int {
        val shader = GL20.glCreateShader(type)
        check(shader != 0) { "Failed to create $stage shader for $PROGRAM_ID" }
        GL20.glShaderSource(shader, source)
        GL20.glCompileShader(shader)
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            val message = GL20.glGetShaderInfoLog(shader, 4096)
            GL20.glDeleteShader(shader)
            throw IllegalStateException("Failed to compile $stage shader for $PROGRAM_ID: $message")
        }
        return shader
    }
}

/**
 * 全场单 Draw Call 动态 VBO 批处理渲染器，支持 GL30 / ARB VAO 双路径与零热路径 GL 回读。
 */
internal class CrystalEngineBatchRenderer {

    private enum class VaoMode { GL30, ARB, NONE }

    private var capacityPlumes = INITIAL_PLUME_CAPACITY
    private var scratch = FloatArray(capacityPlumes * FLOATS_PER_PLUME)
    private var buffer: FloatBuffer = BufferUtils.createFloatBuffer(capacityPlumes * FLOATS_PER_PLUME)
    private var floatCount = 0
    private var vboId = 0
    private var vaoId = 0
    private var vaoMode: VaoMode? = null

    fun begin() {
        floatCount = 0
    }

    fun appendPlume(
        geometry: CrystalPlumeQuadGeometry,
        thrust: Float,
        stance: Float,
        vent: Float,
        bend: Float,
        seed: Float,
        alphaMult: Float,
        flowPhase: Float,
    ) {
        ensureScratchCapacity(floatCount + FLOATS_PER_PLUME)

        val c = cos(geometry.worldAngleRad)
        val s = sin(geometry.worldAngleRad)
        val rxX = geometry.halfLength * c
        val rxY = geometry.halfLength * s
        val uyX = -geometry.halfWidth * s
        val uyY = geometry.halfWidth * c

        val x00 = geometry.centerX - rxX - uyX
        val y00 = geometry.centerY - rxY - uyY
        val x10 = geometry.centerX + rxX - uyX
        val y10 = geometry.centerY + rxY - uyY
        val x01 = geometry.centerX - rxX + uyX
        val y01 = geometry.centerY - rxY + uyY
        val x11 = geometry.centerX + rxX + uyX
        val y11 = geometry.centerY + rxY + uyY

        val asp = geometry.aspect
        writeVertex(x00, y00, 0f, 0f, thrust, stance, vent, bend, seed, asp, alphaMult, flowPhase)
        writeVertex(x10, y10, 1f, 0f, thrust, stance, vent, bend, seed, asp, alphaMult, flowPhase)
        writeVertex(x11, y11, 1f, 1f, thrust, stance, vent, bend, seed, asp, alphaMult, flowPhase)

        writeVertex(x00, y00, 0f, 0f, thrust, stance, vent, bend, seed, asp, alphaMult, flowPhase)
        writeVertex(x11, y11, 1f, 1f, thrust, stance, vent, bend, seed, asp, alphaMult, flowPhase)
        writeVertex(x01, y01, 0f, 1f, thrust, stance, vent, bend, seed, asp, alphaMult, flowPhase)
    }

    fun flush(program: Int, clip: ShaderClip, timeSeconds: Float) {
        if (floatCount <= 0 || program <= 0) return
        ensureGlBuffers()

        buffer.clear()
        buffer.put(scratch, 0, floatCount)
        buffer.flip()
        val vertexCount = floatCount / FLOATS_PER_VERTEX

        ShaderGlState.withSavedState {
            GL11.glDisable(GL11.GL_CULL_FACE)
            GL11.glEnable(GL11.GL_BLEND)
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE)
            ShaderGlState.useProgram(program)
            ShaderCompatibility.uploadClip(program, clip)
            GL20.glUniform1f(ShaderCompatibility.uniformLocation(program, "u_time"), timeSeconds)

            val mode = vaoMode ?: VaoMode.NONE
            if (mode != VaoMode.NONE && vaoId != 0) {
                bindVao(mode, vaoId)
                try {
                    GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vboId)
                    GL15.glBufferData(GL15.GL_ARRAY_BUFFER, buffer, GL15.GL_STREAM_DRAW)
                    GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, vertexCount)
                } finally {
                    bindVao(mode, 0)
                    GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0)
                }
            } else {
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vboId)
                try {
                    GL15.glBufferData(GL15.GL_ARRAY_BUFFER, buffer, GL15.GL_STREAM_DRAW)
                    bindAttributePointers()
                    enableAttributeArrays()
                    GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, vertexCount)
                } finally {
                    disableAttributeArrays()
                    GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0)
                }
            }
        }
    }

    fun cleanup() {
        val mode = vaoMode
        if (vaoId != 0 && mode != null && mode != VaoMode.NONE) {
            deleteVao(mode, vaoId)
            vaoId = 0
        }
        if (vboId != 0) {
            GL15.glDeleteBuffers(vboId)
            vboId = 0
        }
        vaoMode = null
        floatCount = 0
    }

    private fun writeVertex(
        x: Float,
        y: Float,
        u: Float,
        v: Float,
        thrust: Float,
        stance: Float,
        vent: Float,
        bend: Float,
        seed: Float,
        aspect: Float,
        alphaMult: Float,
        flowPhase: Float,
    ) {
        val idx = floatCount
        scratch[idx] = x
        scratch[idx + 1] = y
        scratch[idx + 2] = u
        scratch[idx + 3] = v
        scratch[idx + 4] = thrust
        scratch[idx + 5] = stance
        scratch[idx + 6] = vent
        scratch[idx + 7] = bend
        scratch[idx + 8] = seed
        scratch[idx + 9] = aspect
        scratch[idx + 10] = alphaMult
        scratch[idx + 11] = flowPhase
        floatCount = idx + FLOATS_PER_VERTEX
    }

    private fun ensureScratchCapacity(requiredFloats: Int) {
        if (requiredFloats <= scratch.size) return
        var newPlumes = capacityPlumes
        while (newPlumes * FLOATS_PER_PLUME < requiredFloats) {
            newPlumes *= 2
        }
        capacityPlumes = newPlumes
        val newSize = newPlumes * FLOATS_PER_PLUME
        scratch = scratch.copyOf(newSize)
        buffer = BufferUtils.createFloatBuffer(newSize)
    }

    private fun ensureGlBuffers() {
        if (vboId != 0) return
        vboId = GL15.glGenBuffers()
        check(vboId != 0) { "Failed to create crystal engine plume batch VBO" }

        val mode = detectVaoMode()
        vaoMode = mode
        if (mode == VaoMode.NONE) return

        val createdVao = genVao(mode)
        if (createdVao == 0) {
            vaoMode = VaoMode.NONE
            return
        }
        vaoId = createdVao
        bindVao(mode, createdVao)
        try {
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vboId)
            bindAttributePointers()
            enableAttributeArrays()
        } finally {
            bindVao(mode, 0)
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0)
        }
    }

    private fun bindAttributePointers() {
        GL20.glVertexAttribPointer(CrystalEnginePlumeShader.ATTR_POSITION, 2, GL11.GL_FLOAT, false, VERTEX_STRIDE, 0L)
        GL20.glVertexAttribPointer(CrystalEnginePlumeShader.ATTR_UV, 2, GL11.GL_FLOAT, false, VERTEX_STRIDE, 8L)
        GL20.glVertexAttribPointer(CrystalEnginePlumeShader.ATTR_PARAMS0, 4, GL11.GL_FLOAT, false, VERTEX_STRIDE, 16L)
        GL20.glVertexAttribPointer(CrystalEnginePlumeShader.ATTR_PARAMS1, 4, GL11.GL_FLOAT, false, VERTEX_STRIDE, 32L)
    }

    private fun enableAttributeArrays() {
        GL20.glEnableVertexAttribArray(CrystalEnginePlumeShader.ATTR_POSITION)
        GL20.glEnableVertexAttribArray(CrystalEnginePlumeShader.ATTR_UV)
        GL20.glEnableVertexAttribArray(CrystalEnginePlumeShader.ATTR_PARAMS0)
        GL20.glEnableVertexAttribArray(CrystalEnginePlumeShader.ATTR_PARAMS1)
    }

    private fun disableAttributeArrays() {
        GL20.glDisableVertexAttribArray(CrystalEnginePlumeShader.ATTR_POSITION)
        GL20.glDisableVertexAttribArray(CrystalEnginePlumeShader.ATTR_UV)
        GL20.glDisableVertexAttribArray(CrystalEnginePlumeShader.ATTR_PARAMS0)
        GL20.glDisableVertexAttribArray(CrystalEnginePlumeShader.ATTR_PARAMS1)
    }

    private fun detectVaoMode(): VaoMode {
        val caps = GLContext.getCapabilities() ?: return VaoMode.NONE
        return when {
            caps.OpenGL30 -> VaoMode.GL30
            caps.GL_ARB_vertex_array_object -> VaoMode.ARB
            else -> VaoMode.NONE
        }
    }

    private fun genVao(mode: VaoMode): Int = when (mode) {
        VaoMode.GL30 -> GL30.glGenVertexArrays()
        VaoMode.ARB -> ARBVertexArrayObject.glGenVertexArrays()
        VaoMode.NONE -> 0
    }

    private fun bindVao(mode: VaoMode, id: Int) {
        when (mode) {
            VaoMode.GL30 -> GL30.glBindVertexArray(id)
            VaoMode.ARB -> ARBVertexArrayObject.glBindVertexArray(id)
            VaoMode.NONE -> Unit
        }
    }

    private fun deleteVao(mode: VaoMode, id: Int) {
        when (mode) {
            VaoMode.GL30 -> GL30.glDeleteVertexArrays(id)
            VaoMode.ARB -> ARBVertexArrayObject.glDeleteVertexArrays(id)
            VaoMode.NONE -> Unit
        }
    }

    companion object {
        private const val INITIAL_PLUME_CAPACITY = 256
        private const val VERTICES_PER_PLUME = 6
        private const val FLOATS_PER_VERTEX = 12
        private const val FLOATS_PER_PLUME = VERTICES_PER_PLUME * FLOATS_PER_VERTEX
        private const val VERTEX_STRIDE = FLOATS_PER_VERTEX * Float.SIZE_BYTES
    }
}
