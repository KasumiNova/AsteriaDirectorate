package cn.kasuminova.astd.renderer.effect.arc

/**
 * 流动电弧的生命周期形态。
 */
enum class EmpArcMode(val defaultTailChase: Float) {
    /** 先导抵达后在全段保持放电并整体衰减。 */
    FULL_SPAN(0f),

    /** 起始端随后追逐消散，呈现沿路径疾驰的滑流脉冲。 */
    FLOWING_CHASE(1f),
}
