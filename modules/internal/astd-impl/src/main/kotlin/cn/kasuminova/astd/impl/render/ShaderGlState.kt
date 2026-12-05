package cn.kasuminova.astd.impl.render

import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL20

object ShaderGlState {
    private const val SAVED_ATTRIB_MASK =
        GL11.GL_ENABLE_BIT or GL11.GL_COLOR_BUFFER_BIT or GL11.GL_STENCIL_BUFFER_BIT or GL11.GL_POLYGON_BIT

    private val currentProgram = ThreadLocal.withInitial { 0 }

    fun useProgram(program: Int) {
        currentProgram.set(program)
        GL20.glUseProgram(program)
    }

    fun withSavedState(block: () -> Unit) {
        val previousProgram = currentProgram.get()
        GL11.glPushAttrib(SAVED_ATTRIB_MASK)
        try {
            block()
        } finally {
            useProgram(previousProgram)
            GL11.glPopAttrib()
        }
    }
}
