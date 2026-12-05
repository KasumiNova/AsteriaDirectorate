package cn.kasuminova.astd.renderer.effect.arc

import cn.kasuminova.astd.renderer.shader.base.ShaderEffectLayer
import cn.kasuminova.astd.renderer.shader.domain.FlowingLightningArcShader
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.CombatEntityAPI
import org.lwjgl.util.vector.Vector2f
import java.awt.Color

/**
 * 模组级通用流动电弧视觉特效入口，提供与原版 `spawnEmpArcVisual` 对齐的低迁移成本重载。
 */
object EmpArcVfx {

    private val emitter: EmpArcEmitter = EmpArcEmitterImpl

    fun spawnVisual(
        engine: CombatEngineAPI,
        from: Vector2f,
        fromEntity: CombatEntityAPI? = null,
        to: Vector2f,
        toEntity: CombatEntityAPI? = null,
        spec: EmpArcSpec = EmpArcSpec(),
        onArrive: ((Vector2f) -> Unit)? = null,
    ): EmpArcHandle = emitter.spawnVisual(
        engine = engine,
        from = from,
        fromEntity = fromEntity,
        to = to,
        toEntity = toEntity,
        spec = spec,
        onArrive = onArrive,
    )

    fun spawnVisual(
        engine: CombatEngineAPI,
        from: Vector2f,
        fromEntity: CombatEntityAPI?,
        to: Vector2f,
        toEntity: CombatEntityAPI?,
        thickness: Float,
        fringeColor: Color,
        coreColor: Color,
        durationSeconds: Float = EmpArcSpec.DEFAULT_DURATION_SECONDS,
        mode: EmpArcMode = EmpArcMode.FLOWING_CHASE,
        tailChase: Float = mode.defaultTailChase,
        arcAmp: Float = EmpArcSpec.DEFAULT_ARC_AMP,
        branchIntensity: Float = EmpArcSpec.DEFAULT_BRANCH_INTENSITY,
        intensity: Float = EmpArcSpec.DEFAULT_INTENSITY,
        deepColor: Color? = null,
        seed: Float? = null,
        layer: ShaderEffectLayer = ShaderEffectLayer.AboveParticles,
        renderOrder: Int = FlowingLightningArcShader.DEFAULT_RENDER_ORDER,
        onArrive: ((Vector2f) -> Unit)? = null,
    ): EmpArcHandle = emitter.spawnVisual(
        engine = engine,
        from = from,
        fromEntity = fromEntity,
        to = to,
        toEntity = toEntity,
        spec = EmpArcSpec(
            thickness = thickness,
            durationSeconds = durationSeconds,
            mode = mode,
            tailChase = tailChase,
            arcAmp = arcAmp,
            branchIntensity = branchIntensity,
            intensity = intensity,
            seed = seed,
            coreColor = coreColor,
            fringeColor = fringeColor,
            deepColor = deepColor,
            layer = layer,
            renderOrder = renderOrder,
        ),
        onArrive = onArrive,
    )
}
