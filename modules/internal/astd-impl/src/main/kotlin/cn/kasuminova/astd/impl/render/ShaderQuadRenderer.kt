package cn.kasuminova.astd.impl.render

import org.lwjgl.BufferUtils
import org.lwjgl.opengl.ARBVertexArrayObject
import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL15
import org.lwjgl.opengl.GL20
import org.lwjgl.opengl.GL30
import org.lwjgl.opengl.GLContext
import kotlin.math.cos
import kotlin.math.sin

class ShaderQuadRenderer {
    private enum class VaoMode { GL30, ARB, NONE }

    private val vertices = BufferUtils.createFloatBuffer(VERTEX_FLOAT_COUNT)
    private val vertexScratch = FloatArray(VERTEX_FLOAT_COUNT)
    private var vboId = 0
    private var vaoId = 0
    private var vaoMode: VaoMode? = null

    fun draw(x: Float, y: Float, width: Float, height: Float) {
        require(width.isFinite() && height.isFinite()) { "Quad extent must be finite" }
        vertexScratch[0] = x; vertexScratch[1] = y; vertexScratch[2] = 0f; vertexScratch[3] = 0f
        vertexScratch[4] = x + width; vertexScratch[5] = y; vertexScratch[6] = 1f; vertexScratch[7] = 0f
        vertexScratch[8] = x; vertexScratch[9] = y + height; vertexScratch[10] = 0f; vertexScratch[11] = 1f
        vertexScratch[12] = x + width; vertexScratch[13] = y + height; vertexScratch[14] = 1f; vertexScratch[15] = 1f
        drawScratchBuffer()
    }

    fun drawOriented(
        centerX: Float,
        centerY: Float,
        halfWidth: Float,
        halfHeight: Float,
        angleDeg: Float,
        uEnd: Float = 1f,
        vEnd: Float = 1f,
    ) {
        require(halfWidth.isFinite() && halfHeight.isFinite() && angleDeg.isFinite()) {
            "Oriented quad parameters must be finite"
        }
        val rad = Math.toRadians(angleDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val rxX = halfWidth * c
        val rxY = halfWidth * s
        val uyX = -halfHeight * s
        val uyY = halfHeight * c

        vertexScratch[0] = centerX - rxX - uyX
        vertexScratch[1] = centerY - rxY - uyY
        vertexScratch[2] = 0f
        vertexScratch[3] = 0f

        vertexScratch[4] = centerX + rxX - uyX
        vertexScratch[5] = centerY + rxY - uyY
        vertexScratch[6] = uEnd
        vertexScratch[7] = 0f

        vertexScratch[8] = centerX - rxX + uyX
        vertexScratch[9] = centerY - rxY + uyY
        vertexScratch[10] = 0f
        vertexScratch[11] = vEnd

        vertexScratch[12] = centerX + rxX + uyX
        vertexScratch[13] = centerY + rxY + uyY
        vertexScratch[14] = uEnd
        vertexScratch[15] = vEnd
        drawScratchBuffer()
    }

    private fun drawScratchBuffer() {
        ensureBuffers()
        vertices.clear()
        vertices.put(vertexScratch)
        vertices.flip()

        val mode = vaoMode ?: VaoMode.NONE
        if (mode != VaoMode.NONE && vaoId != 0) {
            bindVao(mode, vaoId)
            try {
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vboId)
                GL15.glBufferData(GL15.GL_ARRAY_BUFFER, vertices, GL15.GL_STREAM_DRAW)
                GL11.glDrawArrays(GL11.GL_TRIANGLE_STRIP, 0, QUAD_VERTEX_COUNT)
            } finally {
                bindVao(mode, 0)
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0)
            }
            return
        }

        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vboId)
        try {
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, vertices, GL15.GL_STREAM_DRAW)
            GL20.glVertexAttribPointer(ShaderCompatibility.POSITION_ATTRIBUTE, 2, GL11.GL_FLOAT, false, VERTEX_STRIDE, 0L)
            GL20.glVertexAttribPointer(ShaderCompatibility.UV_ATTRIBUTE, 2, GL11.GL_FLOAT, false, VERTEX_STRIDE, 8L)
            GL20.glEnableVertexAttribArray(ShaderCompatibility.POSITION_ATTRIBUTE)
            GL20.glEnableVertexAttribArray(ShaderCompatibility.UV_ATTRIBUTE)
            GL11.glDrawArrays(GL11.GL_TRIANGLE_STRIP, 0, QUAD_VERTEX_COUNT)
        } finally {
            GL20.glDisableVertexAttribArray(ShaderCompatibility.POSITION_ATTRIBUTE)
            GL20.glDisableVertexAttribArray(ShaderCompatibility.UV_ATTRIBUTE)
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0)
        }
    }

    private fun ensureBuffers() {
        if (vboId != 0) return
        vboId = GL15.glGenBuffers()
        check(vboId != 0) { "Failed to create shader quad VBO" }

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
            GL20.glVertexAttribPointer(ShaderCompatibility.POSITION_ATTRIBUTE, 2, GL11.GL_FLOAT, false, VERTEX_STRIDE, 0L)
            GL20.glVertexAttribPointer(ShaderCompatibility.UV_ATTRIBUTE, 2, GL11.GL_FLOAT, false, VERTEX_STRIDE, 8L)
            GL20.glEnableVertexAttribArray(ShaderCompatibility.POSITION_ATTRIBUTE)
            GL20.glEnableVertexAttribArray(ShaderCompatibility.UV_ATTRIBUTE)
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

    companion object {
        private const val QUAD_VERTEX_COUNT = 4
        private const val VERTEX_FLOAT_COUNT = QUAD_VERTEX_COUNT * 4
        private const val VERTEX_STRIDE = 4 * Float.SIZE_BYTES

        fun quadVertices(x: Float, y: Float, width: Float, height: Float): FloatArray = floatArrayOf(
            x, y, 0f, 0f,
            x + width, y, 1f, 0f,
            x, y + height, 0f, 1f,
            x + width, y + height, 1f, 1f,
        )
    }
}
