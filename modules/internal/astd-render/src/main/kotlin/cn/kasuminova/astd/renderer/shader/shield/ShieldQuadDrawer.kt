package cn.kasuminova.astd.renderer.shader.shield

import cn.kasuminova.astd.impl.render.ShaderClip
import cn.kasuminova.astd.impl.render.ShaderCompatibility
import cn.kasuminova.astd.impl.render.ShaderGlState
import cn.kasuminova.astd.renderer.shield.ShieldImpactSlot
import cn.kasuminova.astd.renderer.shield.ShieldShipState
import org.lwjgl.BufferUtils
import org.lwjgl.opengl.ARBVertexArrayObject
import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL15
import org.lwjgl.opengl.GL20
import org.lwjgl.opengl.GL30
import org.lwjgl.opengl.GLContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal object ShieldShaderCompiler {

    const val ATTR_LOCAL = 0

    // NOTE: GLSL sources and comments must be ASCII only for Starsector OpenGL lexer compatibility.
    const val SHARED_VERTEX_SOURCE = """
        attribute vec2 a_local;

        uniform vec2 u_clipCenter;
        uniform vec4 u_clipTransform;
        uniform vec2 u_shieldCenter;
        uniform vec4 u_shieldBasis;

        varying vec2 v_local;

        void main() {
          v_local = a_local;
          vec2 rightVec = u_shieldBasis.xy;
          vec2 fwdVec = u_shieldBasis.zw;
          vec2 worldPos = u_shieldCenter + rightVec * a_local.x + fwdVec * a_local.y;
          vec2 clip = (worldPos - u_clipCenter) * u_clipTransform.xy + u_clipTransform.zw;
          gl_Position = vec4(clip, 0.0, 1.0);
        }
    """

    fun compileProgram(programId: String, vertexSource: String, fragmentSource: String): Int {
        val shadingLanguageVersion = GL11.glGetString(GL20.GL_SHADING_LANGUAGE_VERSION)
            ?: throw IllegalStateException("OpenGL shading language version unavailable for $programId")
        val isGles = ShaderCompatibility.isGles(shadingLanguageVersion)
        val vertSrc = if (isGles) "#version 100\n$vertexSource" else vertexSource
        val fragSrc = ShaderCompatibility.fragmentSource(fragmentSource, shadingLanguageVersion)

        val vertexShader = compileShader(programId, GL20.GL_VERTEX_SHADER, "vertex", vertSrc)
        var fragmentShader = 0
        try {
            fragmentShader = compileShader(programId, GL20.GL_FRAGMENT_SHADER, "fragment", fragSrc)
            val program = GL20.glCreateProgram()
            check(program != 0) { "Failed to create shader program $programId" }
            GL20.glAttachShader(program, vertexShader)
            GL20.glAttachShader(program, fragmentShader)
            GL20.glBindAttribLocation(program, ATTR_LOCAL, "a_local")
            GL20.glLinkProgram(program)
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
                val message = GL20.glGetProgramInfoLog(program, 4096)
                GL20.glDeleteProgram(program)
                throw IllegalStateException("Failed to link shader program $programId: $message")
            }
            return program
        } finally {
            GL20.glDeleteShader(vertexShader)
            if (fragmentShader != 0) GL20.glDeleteShader(fragmentShader)
        }
    }

    private fun compileShader(programId: String, type: Int, stage: String, source: String): Int {
        val shader = GL20.glCreateShader(type)
        check(shader != 0) { "Failed to create $stage shader for $programId" }
        GL20.glShaderSource(shader, source)
        GL20.glCompileShader(shader)
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            val message = GL20.glGetShaderInfoLog(shader, 4096)
            GL20.glDeleteShader(shader)
            throw IllegalStateException("Failed to compile $stage shader for $programId: $message")
        }
        return shader
    }
}

internal class ShieldQuadDrawer {

    private enum class VaoMode { GL30, ARB, NONE }

    private var vboId: Int = 0
    private var vaoId: Int = 0
    private var vaoMode: VaoMode? = null
    private val reusableDrawContext = ShieldDrawContext()
    private val reusablePassScope = ShieldPassScope(reusableDrawContext)

    fun renderFrame(
        clip: ShaderClip,
        timeSeconds: Float,
        renderPasses: (ShieldPassScope) -> Unit,
    ) {
        ensureGlBuffers()
        reusablePassScope.reset(clip, timeSeconds)

        ShaderGlState.withSavedState {
            GL11.glDisable(GL11.GL_CULL_FACE)
            GL11.glEnable(GL11.GL_BLEND)
            GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE)

            val mode = vaoMode ?: VaoMode.NONE
            if (mode != VaoMode.NONE && vaoId != 0) {
                bindVao(mode, vaoId)
                try {
                    renderPasses(reusablePassScope)
                } finally {
                    bindVao(mode, 0)
                }
            } else {
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vboId)
                try {
                    GL20.glVertexAttribPointer(ShieldShaderCompiler.ATTR_LOCAL, 2, GL11.GL_FLOAT, false, 8, 0L)
                    GL20.glEnableVertexAttribArray(ShieldShaderCompiler.ATTR_LOCAL)
                    renderPasses(reusablePassScope)
                } finally {
                    GL20.glDisableVertexAttribArray(ShieldShaderCompiler.ATTR_LOCAL)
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
    }

    private fun ensureGlBuffers() {
        if (vboId != 0) return
        val quadData = BufferUtils.createFloatBuffer(12).apply {
            put(-1f).put(-1f)
            put(1f).put(-1f)
            put(1f).put(1f)
            put(-1f).put(-1f)
            put(1f).put(1f)
            put(-1f).put(1f)
            flip()
        }
        vboId = GL15.glGenBuffers()
        check(vboId != 0) { "Failed to create shield quad VBO" }

        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vboId)
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, quadData, GL15.GL_STATIC_DRAW)
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0)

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
            GL20.glVertexAttribPointer(ShieldShaderCompiler.ATTR_LOCAL, 2, GL11.GL_FLOAT, false, 8, 0L)
            GL20.glEnableVertexAttribArray(ShieldShaderCompiler.ATTR_LOCAL)
        } finally {
            bindVao(mode, 0)
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0)
        }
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
}

internal class ShieldPassScope(
    private val drawContext: ShieldDrawContext,
) {
    private var clip: ShaderClip? = null
    private var timeSeconds: Float = 0f

    fun reset(clip: ShaderClip, timeSeconds: Float) {
        this.clip = clip
        this.timeSeconds = timeSeconds
    }

    fun withProgram(program: Int, block: (ShieldDrawContext) -> Unit) {
        val currentClip = clip ?: return
        if (program <= 0) return
        ShaderGlState.useProgram(program)
        ShaderCompatibility.uploadClip(program, currentClip)
        GL20.glUniform1f(ShaderCompatibility.uniformLocation(program, "u_time"), timeSeconds)

        drawContext.bindUniforms(
            uShieldCenter = ShaderCompatibility.uniformLocation(program, "u_shieldCenter"),
            uShieldBasis = ShaderCompatibility.uniformLocation(program, "u_shieldBasis"),
            uParams0 = ShaderCompatibility.uniformLocation(program, "u_params0"),
            uParams1 = ShaderCompatibility.uniformLocation(program, "u_params1"),
            uParams2 = ShaderCompatibility.uniformLocation(program, "u_params2"),
            uRingColor = ShaderCompatibility.uniformLocation(program, "u_ringColor"),
            uHit0 = ShaderCompatibility.uniformLocation(program, "u_hit0"),
            uHit1 = ShaderCompatibility.uniformLocation(program, "u_hit1"),
            uHit2 = ShaderCompatibility.uniformLocation(program, "u_hit2"),
            uHit3 = ShaderCompatibility.uniformLocation(program, "u_hit3"),
        )
        block(drawContext)
    }
}

internal class ShieldDrawContext {
    private var uShieldCenter: Int = -1
    private var uShieldBasis: Int = -1
    private var uParams0: Int = -1
    private var uParams1: Int = -1
    private var uParams2: Int = -1
    private var uRingColor: Int = -1
    private var uHit0: Int = -1
    private var uHit1: Int = -1
    private var uHit2: Int = -1
    private var uHit3: Int = -1

    fun bindUniforms(
        uShieldCenter: Int,
        uShieldBasis: Int,
        uParams0: Int,
        uParams1: Int,
        uParams2: Int,
        uRingColor: Int,
        uHit0: Int,
        uHit1: Int,
        uHit2: Int,
        uHit3: Int,
    ) {
        this.uShieldCenter = uShieldCenter
        this.uShieldBasis = uShieldBasis
        this.uParams0 = uParams0
        this.uParams1 = uParams1
        this.uParams2 = uParams2
        this.uRingColor = uRingColor
        this.uHit0 = uHit0
        this.uHit1 = uHit1
        this.uHit2 = uHit2
        this.uHit3 = uHit3
    }

    fun drawShield(
        centerX: Float,
        centerY: Float,
        radius: Float,
        facingDeg: Float,
        fluxLevel: Float,
        ringR: Float,
        ringG: Float,
        ringB: Float,
        alphaScale: Float,
        state: ShieldShipState,
    ) {
        val quadHalf = radius * QUAD_MARGIN
        val facingRad = facingDeg * DEG_TO_RAD
        val fwdX = cos(facingRad)
        val fwdY = sin(facingRad)
        val rightX = fwdY
        val rightY = -fwdX

        GL20.glUniform2f(uShieldCenter, centerX, centerY)
        GL20.glUniform4f(uShieldBasis, rightX * quadHalf, rightY * quadHalf, fwdX * quadHalf, fwdY * quadHalf)
        GL20.glUniform4f(uParams0, radius, state.lastActiveArcDeg, state.openingRate, state.openElapsedSec)
        GL20.glUniform4f(uParams1, fluxLevel, state.lockFlash, state.overloadNormalized(), state.flowPhase)
        GL20.glUniform4f(uParams2, alphaScale, 0f, 0f, 0f)
        GL20.glUniform3f(uRingColor, ringR, ringG, ringB)

        val impacts = state.impacts
        uploadHit(uHit0, impacts[0])
        uploadHit(uHit1, impacts[1])
        uploadHit(uHit2, impacts[2])
        uploadHit(uHit3, impacts[3])

        GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 6)
    }

    private fun uploadHit(location: Int, slot: ShieldImpactSlot) {
        if (location < 0) return
        if (slot.active) {
            GL20.glUniform4f(location, slot.localThetaRad, slot.ageNormalized(), slot.strength, 1f)
        } else {
            GL20.glUniform4f(location, 0f, 1f, 0f, 0f)
        }
    }

    companion object {
        private const val QUAD_MARGIN = 1.15f
        private const val DEG_TO_RAD = (PI / 180.0).toFloat()
    }
}
