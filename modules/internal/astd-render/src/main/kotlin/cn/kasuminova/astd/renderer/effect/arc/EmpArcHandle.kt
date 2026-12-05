package cn.kasuminova.astd.renderer.effect.arc

import com.fs.starfarer.api.combat.CombatEngineAPI

/**
 * 已发射流动电弧的控制句柄。
 */
interface EmpArcHandle {

    /** 电弧先导锋面抵达终点的预计延迟（秒）。 */
    val arrivalDelaySeconds: Float

    /** 当前电弧是否仍处于活跃追踪状态。 */
    val isActive: Boolean

    /** 提前中止电弧渲染与未触发的抵达回调。 */
    fun cancel(engine: CombatEngineAPI)
}
