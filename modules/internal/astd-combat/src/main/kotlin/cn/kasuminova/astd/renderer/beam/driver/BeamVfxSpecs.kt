package cn.kasuminova.astd.renderer.beam.driver

import cn.kasuminova.astd.api.render.RenderEntity
import cn.kasuminova.astd.impl.render.AnnihilationVortexVortexComponent
import cn.kasuminova.astd.impl.render.AvBeam
import cn.kasuminova.astd.impl.render.BeamCoreComponent
import cn.kasuminova.astd.impl.render.GravityCollapseBeamShaderComponent
import cn.kasuminova.astd.impl.render.PsiHelixComponent
import cn.kasuminova.astd.impl.render.PsiSiphonComponent
import cn.kasuminova.astd.impl.render.renderEntity

object BeamVfxSpecs {

    private val builders: Map<String, () -> RenderEntity> = mapOf(
        "astd_psi_omega" to { psiOmega() },
        "astd_annihilation_vortex" to { annihilationVortex() },
    )

    fun has(id: String): Boolean = builders.containsKey(id)

    fun build(id: String): RenderEntity? = builders[id]?.invoke()

    private fun psiOmega(): RenderEntity = renderEntity("astd_psi_omega") {
        addChild(BeamCoreComponent("astd_psi_omega_core"))
        addChild(PsiHelixComponent("astd_psi_omega_helix"))
        addChild(PsiSiphonComponent("astd_psi_omega_siphon"))
    }

    private fun annihilationVortex(): RenderEntity = renderEntity("astd_annihilation_vortex") {
        addChild(BeamCoreComponent("astd_annihilation_vortex_core", AvBeam.coreSpec()))
        addChild(AnnihilationVortexVortexComponent("astd_annihilation_vortex_vortex"))
    }

    fun gravityCollapse(scale: Float, beamWidthMul: Float, startupBurst: Boolean): RenderEntity =
        renderEntity("astd_gravity_collapse") {
            addChild(
                GravityCollapseBeamShaderComponent(
                    id = "astd_gravity_collapse_shader",
                    scale = scale,
                    beamWidthMul = beamWidthMul,
                    startupBurst = startupBurst,
                ),
            )
        }
}
