package cn.kasuminova.astd.impl.render

import cn.kasuminova.astd.api.render.FadeReason
import cn.kasuminova.astd.api.render.RenderContext
import cn.kasuminova.astd.renderer.shader.base.ShaderHandle
import cn.kasuminova.astd.renderer.shader.domain.GravityCollapseBeamShader
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.CombatEngineLayers
import org.lazywizard.lazylib.MathUtils
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import kotlin.math.cos
import kotlin.math.sin

class GravityCollapseBeamShaderComponent(
    id: String,
    private val scale: Float = 1f,
    private val beamWidthMul: Float = 1f,
    private val startupBurst: Boolean = true,
    layer: CombatEngineLayers = CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER,
    renderOrder: Int = GravityCollapseBeamShader.DEFAULT_RENDER_ORDER,
) : RenderEntityImpl(id, layer, renderOrder) {

    private val instanceId = "gcp_beam:" + System.identityHashCode(this)
    private var lastEngine: CombatEngineAPI? = null
    private var handle: ShaderHandle? = null

    override fun onAttachSelf(ctx: RenderContext): Boolean {
        val engine = ctx.engine ?: return false
        lastEngine = engine
        if (startupBurst) {
            spawnStartupBurst(engine, ctx.frame.origin, ctx.frame.facing, ctx.frame.intensity.coerceIn(0f, 1f))
        }
        return true
    }

    override fun advanceSelf(ctx: RenderContext, amount: Float) {
        val engine = ctx.engine ?: return
        lastEngine = engine
        val frame = ctx.frame
        val fadeMul = frame.fadeMul.coerceIn(0f, 1f)
        val length = frame.length

        if (fadeMul <= 0.001f || !length.isFinite() || length <= 1f) {
            clearShader()
            return
        }

        val clampedScale = scale.coerceIn(0.35f, 2.25f)
        val clampedWidth = beamWidthMul.coerceIn(0.35f, 1.25f)
        val halfHeight = (74f * clampedScale * (0.75f + 0.25f * clampedWidth)).coerceAtLeast(24f)
        // Shader 两端留有约 3.8% 的羽化边界，沿轴向前后外扩使炮口奇点与命中端对齐世界坐标。
        val pad = (length * 0.038f).coerceIn(10f, 52f)
        val drawLen = length + pad * 2f
        val halfWidth = drawLen * 0.5f

        val rad = Math.toRadians(frame.facing.toDouble())
        val center = Vector2f(
            frame.origin.x + cos(rad).toFloat() * (length * 0.5f),
            frame.origin.y + sin(rad).toFloat() * (length * 0.5f),
        )

        val aspect = (drawLen / (halfHeight * 2f)).coerceAtLeast(1f)
        val beamWidth = (0.88f + 0.24f * clampedWidth) * (0.12f + 0.88f * fadeMul)
        val intensity = GravityCollapseBeamShader.DEFAULT_INTENSITY * fadeMul

        handle = GravityCollapseBeamShader.upsert(
            engine = engine,
            instanceId = instanceId,
            center = center,
            facing = frame.facing,
            halfWidthWorld = halfWidth,
            halfHeightWorld = halfHeight,
            aspect = aspect,
            beamWidth = beamWidth,
            intensity = intensity,
            renderOrder = renderOrder,
        )
    }

    override fun beginFadeOutSelf(reason: FadeReason, seconds: Float) {
        if (seconds <= 0f) {
            clearShader()
        }
    }

    override fun onDetachSelf() {
        clearShader()
        lastEngine = null
    }

    private fun clearShader() {
        val currentHandle = handle ?: return
        handle = null
        val engine = lastEngine ?: return
        GravityCollapseBeamShader.remove(engine, currentHandle)
    }

    private fun spawnStartupBurst(engine: CombatEngineAPI, origin: Vector2f, facing: Float, level: Float) {
        val s = scale.coerceIn(0.35f, 2.25f)
        val t = level.coerceIn(0f, 1f)
        val zeroVel = Vector2f(0f, 0f)
        engine.spawnExplosion(origin, zeroVel, STARTUP_FLASH_COLOR, (110f + 70f * t) * s, 0.18f)

        repeat(STARTUP_SPARK_COUNT) {
            val angle = facing + MathUtils.getRandomNumberInRange(-12f, 12f)
            val speed = MathUtils.getRandomNumberInRange(220f, 640f) * (0.65f + 0.55f * t)
            val velocity = MathUtils.getPointOnCircumference(zeroVel, speed, angle)
            val size = MathUtils.getRandomNumberInRange(14f, 30f) * s
            val duration = MathUtils.getRandomNumberInRange(0.10f, 0.20f)
            val color = if (Math.random() < 0.4) STARTUP_HOT_COLOR else STARTUP_FLASH_COLOR
            engine.addSmoothParticle(origin, velocity, size, 1.0f, duration, color)
        }
    }

    companion object {
        private const val STARTUP_SPARK_COUNT = 6
        private val STARTUP_FLASH_COLOR = Color(255, 55, 55, 165)
        private val STARTUP_HOT_COLOR = Color(255, 145, 135, 185)
    }
}
