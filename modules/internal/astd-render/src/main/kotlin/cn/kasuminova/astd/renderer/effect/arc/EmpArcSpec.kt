package cn.kasuminova.astd.renderer.effect.arc

import cn.kasuminova.astd.renderer.shader.base.ShaderEffectLayer
import cn.kasuminova.astd.renderer.shader.domain.FlowingLightningArcShader
import java.awt.Color

/**
 * 通用流动电弧的不可变外观与生命周期配置。
 */
data class EmpArcSpec(
    val thickness: Float = DEFAULT_THICKNESS,
    val durationSeconds: Float = DEFAULT_DURATION_SECONDS,
    val mode: EmpArcMode = EmpArcMode.FLOWING_CHASE,
    val tailChase: Float = mode.defaultTailChase,
    val arcAmp: Float = DEFAULT_ARC_AMP,
    val branchIntensity: Float = DEFAULT_BRANCH_INTENSITY,
    val intensity: Float = DEFAULT_INTENSITY,
    val seed: Float? = null,
    val coreColor: Color = DEFAULT_CORE_COLOR,
    val fringeColor: Color = DEFAULT_FRINGE_COLOR,
    val deepColor: Color? = null,
    val layer: ShaderEffectLayer = ShaderEffectLayer.AboveParticles,
    val renderOrder: Int = FlowingLightningArcShader.DEFAULT_RENDER_ORDER,
) {
    init {
        require(thickness.isFinite() && thickness > 0f) { "EmpArcSpec thickness must be positive and finite: $thickness" }
        require(durationSeconds.isFinite() && durationSeconds > 0f) {
            "EmpArcSpec durationSeconds must be positive and finite: $durationSeconds"
        }
        require(tailChase.isFinite()) { "EmpArcSpec tailChase must be finite: $tailChase" }
        require(arcAmp.isFinite()) { "EmpArcSpec arcAmp must be finite: $arcAmp" }
        require(branchIntensity.isFinite()) { "EmpArcSpec branchIntensity must be finite: $branchIntensity" }
        require(intensity.isFinite()) { "EmpArcSpec intensity must be finite: $intensity" }
        if (seed != null) {
            require(seed.isFinite()) { "EmpArcSpec seed must be finite: $seed" }
        }
    }

    companion object {
        const val DEFAULT_THICKNESS = 16f
        const val DEFAULT_DURATION_SECONDS = FlowingLightningArcShader.DEFAULT_DURATION_SECONDS
        const val DEFAULT_ARC_AMP = FlowingLightningArcShader.DEFAULT_ARC_AMP
        const val DEFAULT_BRANCH_INTENSITY = FlowingLightningArcShader.DEFAULT_BRANCH_INTENSITY
        const val DEFAULT_INTENSITY = FlowingLightningArcShader.DEFAULT_INTENSITY

        val DEFAULT_CORE_COLOR = Color(240, 235, 255)
        val DEFAULT_FRINGE_COLOR = Color(164, 108, 255)
    }
}
