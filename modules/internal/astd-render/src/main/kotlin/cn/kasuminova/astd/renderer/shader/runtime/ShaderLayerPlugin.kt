package cn.kasuminova.astd.renderer.shader.runtime

import cn.kasuminova.astd.impl.render.ShaderClip
import cn.kasuminova.astd.impl.render.ShaderCompatibility
import cn.kasuminova.astd.impl.render.ShaderGlState
import cn.kasuminova.astd.impl.render.ShaderQuadRenderer
import cn.kasuminova.astd.renderer.shader.base.ShaderBlendMode
import cn.kasuminova.astd.renderer.shader.base.ShaderEffectLayer
import cn.kasuminova.astd.renderer.shader.base.ShaderGeometrySpec
import cn.kasuminova.astd.renderer.shader.base.ShaderTextureWrap
import cn.kasuminova.astd.renderer.shader.base.ShaderUniformValue
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.BaseCombatLayeredRenderingPlugin
import com.fs.starfarer.api.combat.CombatEngineLayers
import com.fs.starfarer.api.combat.ViewportAPI
import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL12
import org.lwjgl.opengl.GL13
import org.lwjgl.opengl.GL20
import java.util.EnumSet
import kotlin.math.abs

class ShaderLayerPlugin(private val queue: ShaderRenderQueue) : BaseCombatLayeredRenderingPlugin(CombatEngineLayers.ABOVE_PARTICLES) {
    private var expired = false
    private val programCache = ShaderProgramCache()
    private val quadRenderer = ShaderQuadRenderer()
    private val textureCache = ShaderTextureCache()
    private val uniformNameCache = HashMap<String, String>()

    override fun getActiveLayers(): EnumSet<CombatEngineLayers> {
        return EnumSet.of(
            CombatEngineLayers.BELOW_SHIPS_LAYER,
            CombatEngineLayers.ABOVE_PARTICLES,
            CombatEngineLayers.ABOVE_SHIPS_LAYER,
            CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER,
        )
    }

    override fun getRenderRadius(): Float = Float.MAX_VALUE

    override fun isExpired(): Boolean = expired

    override fun cleanup() {
        expired = true
        programCache.deleteAll()
        quadRenderer.cleanup()
        textureCache.clear()
    }

    override fun advance(amount: Float) {
        if (expired || Global.getCombatEngine()?.isPaused == true) return
        queue.advance(amount)
    }

    override fun render(layer: CombatEngineLayers, viewport: ViewportAPI) {
        if (expired) return
        val shaderLayer = shaderLayer(layer)
        val snapshots = queue.snapshotsForLayer(shaderLayer)
        if (snapshots.isEmpty()) return
        val viewCenterX = viewport.center.x
        val viewCenterY = viewport.center.y
        val halfVisW = viewport.visibleWidth * 0.5f
        val halfVisH = viewport.visibleHeight * 0.5f
        val clip = ShaderClip.world(viewCenterX, viewCenterY, viewport.visibleWidth, viewport.visibleHeight)

        ShaderStateGuard.withSavedState {
            GL11.glDisable(GL11.GL_CULL_FACE)
            GL11.glEnable(GL11.GL_BLEND)
            var activeBlend: ShaderBlendMode? = null
            var activeProgram = -1
            for (submission in snapshots) {
                val radius = submission.spec.renderRadius
                if (abs(submission.center.x - viewCenterX) > halfVisW + radius ||
                    abs(submission.center.y - viewCenterY) > halfVisH + radius
                ) {
                    continue
                }
                val blendMode = submission.spec.material.blendMode
                if (blendMode != activeBlend) {
                    applyBlend(blendMode)
                    activeBlend = blendMode
                }
                val program = programCache.programFor(submission.spec.program)
                if (program != activeProgram) {
                    ShaderGlState.useProgram(program)
                    ShaderCompatibility.uploadClip(program, clip)
                    activeProgram = program
                }
                uploadUniforms(program, submission)
                renderTexturedGeometry(program, submission)
            }
        }
    }

    private fun applyBlend(blendMode: ShaderBlendMode) {
        when (blendMode) {
            ShaderBlendMode.Additive -> GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE)
            ShaderBlendMode.Alpha -> GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA)
        }
    }

    private fun uploadUniforms(program: Int, submission: ShaderSubmission) {
        GL20.glUniform1f(ShaderCompatibility.uniformLocation(program, "u_time"), submission.ageSeconds)
        for ((key, value) in submission.uniforms.values) {
            val uniformName = uniformNameCache.getOrPut(key) { "u_$key" }
            val location = ShaderCompatibility.uniformLocation(program, uniformName)
            when (value) {
                is ShaderUniformValue.FloatValue -> GL20.glUniform1f(location, value.value)
                is ShaderUniformValue.Vec2 -> GL20.glUniform2f(location, value.x, value.y)
                is ShaderUniformValue.Vec3 -> GL20.glUniform3f(location, value.x, value.y, value.z)
                is ShaderUniformValue.Vec4 -> GL20.glUniform4f(location, value.x, value.y, value.z, value.w)
                is ShaderUniformValue.IntValue -> GL20.glUniform1i(location, value.value)
                is ShaderUniformValue.BooleanValue -> GL20.glUniform1i(location, if (value.value) 1 else 0)
            }
        }
    }

    private fun renderTexturedGeometry(program: Int, submission: ShaderSubmission) {
        val texture = submission.spec.material.texture
        if (texture == null) {
            renderGeometry(submission)
            return
        }
        val cached = textureCache.textureFor(texture.path) ?: return
        val targetWrapS = texture.wrapU.glValue()
        val targetWrapT = texture.wrapV.glValue()
        val restoreWrapS = targetWrapS != cached.originalWrapS
        val restoreWrapT = targetWrapT != cached.originalWrapT
        GL11.glPushAttrib(GL11.GL_TEXTURE_BIT)
        try {
            GL13.glActiveTexture(GL13.GL_TEXTURE0)
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, cached.textureId)
            if (restoreWrapS) {
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, targetWrapS)
            }
            if (restoreWrapT) {
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, targetWrapT)
            }
            GL20.glUniform1i(ShaderCompatibility.uniformLocation(program, "u_texture"), 0)
            renderGeometry(submission)
        } finally {
            if (restoreWrapS) {
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, cached.originalWrapS)
            }
            if (restoreWrapT) {
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, cached.originalWrapT)
            }
            GL11.glPopAttrib()
        }
    }

    private fun ShaderTextureWrap.glValue(): Int = when (this) {
        ShaderTextureWrap.Repeat -> GL11.GL_REPEAT
        ShaderTextureWrap.Clamp -> GL12.GL_CLAMP_TO_EDGE
    }

    private fun renderGeometry(submission: ShaderSubmission) {
        when (val geometry = submission.spec.geometry) {
            is ShaderGeometrySpec.WorldQuad -> renderWorldQuad(submission, geometry)
            is ShaderGeometrySpec.OrientedQuad -> renderOrientedQuad(submission, geometry)
        }
    }

    private fun renderWorldQuad(submission: ShaderSubmission, geometry: ShaderGeometrySpec.WorldQuad) {
        val center = submission.center
        val extent = geometry.halfExtentWorld
        quadRenderer.draw(center.x - extent, center.y - extent, extent * 2f, extent * 2f)
    }

    private fun renderOrientedQuad(submission: ShaderSubmission, geometry: ShaderGeometrySpec.OrientedQuad) {
        val center = submission.center
        quadRenderer.drawOriented(
            center.x,
            center.y,
            geometry.halfWidthWorld,
            geometry.halfHeightWorld,
            submission.facing,
        )
    }

    companion object {
        fun combatLayer(layer: ShaderEffectLayer): CombatEngineLayers = when (layer) {
            ShaderEffectLayer.BelowParticles -> CombatEngineLayers.BELOW_SHIPS_LAYER
            ShaderEffectLayer.AboveParticles -> CombatEngineLayers.ABOVE_PARTICLES
            ShaderEffectLayer.AboveShips -> CombatEngineLayers.ABOVE_SHIPS_LAYER
            ShaderEffectLayer.ScreenSpace -> CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER
        }

        private fun shaderLayer(layer: CombatEngineLayers): ShaderEffectLayer = when (layer) {
            CombatEngineLayers.BELOW_SHIPS_LAYER -> ShaderEffectLayer.BelowParticles
            CombatEngineLayers.ABOVE_SHIPS_LAYER -> ShaderEffectLayer.AboveShips
            CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER -> ShaderEffectLayer.ScreenSpace
            else -> ShaderEffectLayer.AboveParticles
        }
    }
}
