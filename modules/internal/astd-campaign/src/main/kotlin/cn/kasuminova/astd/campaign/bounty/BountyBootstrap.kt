package cn.kasuminova.astd.campaign.bounty

import com.fs.starfarer.api.Global

object BountyBootstrap {

    fun onGameLoad() {
        val sector = Global.getSector() ?: return

        sector.addTransientScript(BountyFleetTuneScript())
        sector.addTransientScript(BountyCoreLootScript())

        if (!sector.memoryWithoutUpdate.getBoolean(StandardCoreCampaignPlugin.MEMORY_PLUGIN_ADDED)) {
            sector.registerPlugin(StandardCoreCampaignPlugin())
            sector.memoryWithoutUpdate.set(StandardCoreCampaignPlugin.MEMORY_PLUGIN_ADDED, true)
        }

        StandardCores.patchChatterBinding(sector)
    }
}
