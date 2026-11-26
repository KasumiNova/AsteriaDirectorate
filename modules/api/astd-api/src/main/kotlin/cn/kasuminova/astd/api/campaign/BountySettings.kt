package cn.kasuminova.astd.api.campaign

/**
 * 提供赏金舰队的运行期配置视图，用于解耦战役调谐逻辑与底层模组设置读取。
 *
 * 仅限战役主线程调用；属性值随设置变更实时刷新，调用方不得缓存结果。
 */
interface BountySettings {

    /**
     * 补齐赏金舰队时是否持续补充至游戏舰队规模上限。
     *
     * 为 `true` 时按预设舰级分布补充菀星设计总局量产舰船直至达到舰队上限；
     * 为 `false` 时按预设舰级分布补充本家量产舰船，使舰队总规模达到预设规模的两倍。
     * 只读查询，无副作用。
     */
    val fillToFleetCap: Boolean
}
