package cn.kasuminova.astd.combat.hullmods.base

import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.CampaignPlugin
import com.fs.starfarer.api.campaign.SectorAPI
import com.fs.starfarer.api.campaign.listeners.RefitScreenListener
import com.fs.starfarer.api.fleet.FleetMemberAPI
import com.fs.starfarer.api.plugins.AutofitPlugin
import org.apache.log4j.Logger
import shipmastery.plugin.ModPlugin
import java.lang.invoke.MethodHandle
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType

object ShipMasteryAutofitIntegration {

    const val MOD_ID: String = "shipmasterysystem"

    private val log: Logger = Logger.getLogger(ShipMasteryAutofitIntegration::class.java)

    fun createIfEnabled(member: FleetMemberAPI?): AutofitPlugin? {
        if (!Global.getSettings().modManager.isModEnabled(MOD_ID)) return null
        val sector = Global.getSector() ?: return null
        return try {
            SmsClassLoaderBridge.pickAutofitPlugin(sector, member)
        } catch (e: Exception) {
            log.error("通过 SMS 自有 ClassLoader 创建自动装配插件失败，已回退至标准自动装配。", e)
            null
        } catch (e: LinkageError) {
            log.error("通过 SMS 自有 ClassLoader 链接自动装配插件失败，已回退至标准自动装配。", e)
            null
        }
    }

    // SectorAPI 未提供已注册 CampaignPlugin 的查询入口，SMS 也未对外暴露非白名单工厂方法；
    // 其 Autofit 与 RefitHandler 类位于 ModPlugin.reflectionWhitelist，必须经 ModPlugin.classLoader 加载，
    // 否则落入游戏脚本 ClassLoader 并在加载 java.lang.reflect.Field 时触发 SecurityException。
    // 独立为内部对象避免未启用 SMS 时提前解析 shipmastery.plugin.ModPlugin。
    private object SmsClassLoaderBridge {

        private const val REFIT_HANDLER_CLASS = "shipmastery.campaign.RefitHandler"
        private const val SMOD_AUTOFIT_PLUGIN_CLASS = "shipmastery.plugin.SModAutofitCampaignPlugin"
        private const val SMOD_AUTOFIT_PLUGIN_SP_CLASS = "shipmastery.plugin.SModAutofitCampaignPluginSP"

        private sealed interface BridgeState {
            class Ready(
                val refitHandlerClass: Class<*>,
                val pluginCtor: MethodHandle,
                val pluginSpCtor: MethodHandle,
            ) : BridgeState

            data object Unavailable : BridgeState
        }

        @Volatile
        private var state: BridgeState? = null

        fun pickAutofitPlugin(sector: SectorAPI, member: FleetMemberAPI?): AutofitPlugin? {
            val ready = resolveState() as? BridgeState.Ready ?: return null
            val refitHandler = findActiveRefitHandler(sector, ready.refitHandlerClass)
            val plugin = ready.pluginCtor.invokeWithArguments(listOf(refitHandler)) as CampaignPlugin
            plugin.pickAutofitPlugin(member)?.plugin?.let { return it }

            val pluginSp = ready.pluginSpCtor.invokeWithArguments(emptyList<Any?>()) as CampaignPlugin
            return pluginSp.pickAutofitPlugin(member)?.plugin
        }

        private fun resolveState(): BridgeState {
            state?.let { return it }
            synchronized(this) {
                state?.let { return it }
                val resolved = try {
                    val smsLoader: ClassLoader = ModPlugin.classLoader
                    val lookup = MethodHandles.publicLookup()
                    val refitHandlerClass = smsLoader.loadClass(REFIT_HANDLER_CLASS)
                    val pluginClass = smsLoader.loadClass(SMOD_AUTOFIT_PLUGIN_CLASS)
                    val pluginSpClass = smsLoader.loadClass(SMOD_AUTOFIT_PLUGIN_SP_CLASS)
                    BridgeState.Ready(
                        refitHandlerClass = refitHandlerClass,
                        pluginCtor = lookup.findConstructor(pluginClass, MethodType.methodType(Void.TYPE, refitHandlerClass)),
                        pluginSpCtor = lookup.findConstructor(pluginSpClass, MethodType.methodType(Void.TYPE)),
                    )
                } catch (e: Exception) {
                    log.error("解析 SMS 自动装配插件构造器失败，后续装配将回退至标准自动装配。", e)
                    BridgeState.Unavailable
                } catch (e: LinkageError) {
                    log.error("链接 SMS 自动装配插件类失败，后续装配将回退至标准自动装配。", e)
                    BridgeState.Unavailable
                }
                state = resolved
                return resolved
            }
        }

        private fun findActiveRefitHandler(sector: SectorAPI, refitHandlerClass: Class<*>): Any? =
            sector.listenerManager
                .getListeners(RefitScreenListener::class.java)
                .firstOrNull { refitHandlerClass.isInstance(it) }
    }
}
