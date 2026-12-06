package cn.kasuminova.astd.impl.render

import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL15
import org.lwjgl.opengl.GL20
import org.lwjgl.opengl.GL30
import org.lwjgl.opengl.GLContext
import kotlin.math.cos
import kotlin.math.sin

class ShaderQuadRenderer {
    private val vertices = BufferUtils.createFloatBuffer(VERTEX_FLOAT_COUNT)
    private val vertexScratch = FloatArray(VERTEX_FLOAT_COUNT)
    private var vboId = 0
    private var vaoId = 0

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

        if (vaoId != 0) {
            GL30.glBindVertexArray(vaoId)
            try {
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vboId)
                GL15.glBufferData(GL15.GL_ARRAY_BUFFER, vertices, GL15.GL_STREAM_DRAW)
                GL11.glDrawArrays(GL11.GL_TRIANGLE_STRIP, 0, QUAD_VERTEX_COUNT)
            } finally {
                GL30.glBindVertexArray(0)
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

        // 仅在 OpenGL 3.0 核心路径启用 VAO（兼容 FastRender），其余环境回退无 VAO 路径。
        if (GLContext.getCapabilities()?.OpenGL30 != true) return

        val createdVao = GL30.glGenVertexArrays()
        if (createdVao == 0) return
        vaoId = createdVao
        GL30.glBindVertexArray(createdVao)
        try {
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vboId)
            GL20.glVertexAttribPointer(ShaderCompatibility.POSITION_ATTRIBUTE, 2, GL11.GL_FLOAT, false, VERTEX_STRIDE, 0L)
            GL20.glVertexAttribPointer(ShaderCompatibility.UV_ATTRIBUTE, 2, GL11.GL_FLOAT, false, VERTEX_STRIDE, 8L)
            GL20.glEnableVertexAttribArray(ShaderCompatibility.POSITION_ATTRIBUTE)
            GL20.glEnableVertexAttribArray(ShaderCompatibility.UV_ATTRIBUTE)
        } finally {
            GL30.glBindVertexArray(0)
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0)
        }
    }

    fun cleanup() {
        if (vaoId != 0) {
            GL30.glDeleteVertexArrays(vaoId)
            vaoId = 0
        }
        if (vboId != 0) {
            GL15.glDeleteBuffers(vboId)
            vboId = 0
        }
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
