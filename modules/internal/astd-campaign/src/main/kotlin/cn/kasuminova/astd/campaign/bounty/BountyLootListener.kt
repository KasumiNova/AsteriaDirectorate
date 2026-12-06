package cn.kasuminova.astd.campaign.bounty

import cn.kasuminova.astd.campaign.bounty.core.BountyCasualtyLootInput
import cn.kasuminova.astd.campaign.bounty.core.BountyLootPlanner
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.campaign.BaseCampaignEventListener
import com.fs.starfarer.api.campaign.CampaignFleetAPI
import com.fs.starfarer.api.campaign.CargoAPI
import com.fs.starfarer.api.campaign.FleetEncounterContextPlugin
import com.fs.starfarer.api.combat.ShipVariantAPI
import com.fs.starfarer.api.combat.WeaponAPI
import com.fs.starfarer.api.fleet.FleetMemberAPI
import com.fs.starfarer.api.loading.VariantSource
import java.util.Random
import org.apache.log4j.Logger
import org.magiclib.bounty.MagicBountyCoordinator
import org.magiclib.bounty.MagicBountyLoader

class BountyLootListener : BaseCampaignEventListener(false) {

    private val log: Logger = Global.getLogger(BountyLootListener::class.java)

    override fun reportEncounterLootGenerated(plugin: FleetEncounterContextPlugin?, loot: CargoAPI?) {
        if (plugin == null || loot == null) return
        val battle = plugin.battle ?: return
        val winner = plugin.winner ?: return
        val loser = plugin.loser ?: return
        if (!battle.isPlayerSide(battle.getSideFor(winner))) return

        val loserFleets = battle.getSnapshotSideFor(loser) ?: return
        val bountyFleets = loserFleets.filter(::isAstdBountyFleet)
        if (bountyFleets.isEmpty()) return

        val winnerData = plugin.winnerData ?: return
        val playerContrib = plugin.computePlayerContribFraction().coerceIn(0f, 1f)
        if (playerContrib <= 0f) return

        val activeFlagshipIds = MagicBountyCoordinator.getInstance().activeBounties.values
            .mapNotNullTo(HashSet()) { it.flagshipId }

        val casualties = mutableListOf<BountyCasualtyLootInput>()
        val signatureBuilder = StringBuilder()
        for (data in winnerData.enemyCasualties) {
            if (data.status == FleetEncounterContextPlugin.Status.REPAIRED) continue
            val member = data.member ?: continue
            if (member.isFighterWing) continue
            if (member.hullSpec.hasTag("no_battle_salvage")) continue

            val sourceFleet = battle.getSourceFleet(member)
            if (sourceFleet != null && !isAstdBountyFleet(sourceFleet)) continue

            val statusMult = if (data.status == FleetEncounterContextPlugin.Status.CAPTURED) CAPTURED_SALVAGE_MULT else 1f
            val salvageMult = statusMult * playerContrib
            if (salvageMult <= 0f) continue

            val weaponIds = mutableListOf<String>()
            val wingIds = mutableListOf<String>()
            val lootVariant = resolveUnstrippedVariant(member)
            collectDroppableEquipment(lootVariant, weaponIds, wingIds)

            val coreId = resolveDroppableAiCoreId(member)
            val vanillaCoreProb = if (coreId != null) vanillaCoreDropProb(member, coreId) else 0f
            val isFlagship = member.isFlagship || member.id in activeFlagshipIds

            casualties += BountyCasualtyLootInput(
                flagship = isFlagship,
                salvageMult = salvageMult,
                weaponIds = weaponIds,
                wingIds = wingIds,
                aiCoreId = coreId,
                vanillaCoreDropProb = vanillaCoreProb,
            )
            signatureBuilder.append(member.id).append('|')
        }
        if (casualties.isEmpty()) return

        val settings = Global.getSettings()
        val playerStats = Global.getSector().playerFleet.stats.dynamic
        val vanillaWeaponProb = playerStats.getValue("enemy_weapon_recovery_mod", settings.getFloat("salvageWeaponProb"))
        val vanillaWingProb = playerStats.getValue("enemy_wing_recovery_mod", settings.getFloat("salvageWingProb"))

        val existingWeapons = LinkedHashMap<String, Int>()
        val existingWings = LinkedHashMap<String, Int>()
        val existingCores = LinkedHashMap<String, Int>()
        for (casualty in casualties) {
            for (weaponId in casualty.weaponIds) {
                existingWeapons.computeIfAbsent(weaponId) { loot.getNumWeapons(weaponId) }
            }
            for (wingId in casualty.wingIds) {
                existingWings.computeIfAbsent(wingId) { loot.getNumFighters(wingId) }
            }
            val coreId = casualty.aiCoreId
            if (coreId != null) {
                existingCores.computeIfAbsent(coreId) { loot.getCommodityQuantity(coreId).toInt() }
            }
        }

        val allowCoreFloor = bountyFleets.any { !it.memoryWithoutUpdate.getBoolean(CORE_FLOOR_PAID_MEMKEY) }
        val seed = Global.getSector().playerBattleSeed xor (signatureBuilder.toString().hashCode().toLong() * 31L)
        val plan = BountyLootPlanner.planExtraLoot(
            casualties = casualties,
            existingWeapons = existingWeapons,
            existingWings = existingWings,
            existingCores = existingCores,
            vanillaWeaponProb = vanillaWeaponProb,
            vanillaWingProb = vanillaWingProb,
            allowCoreFloor = allowCoreFloor,
            random = Random(seed),
        )

        var addedAnything = false
        for ((weaponId, count) in plan.extraWeapons) {
            if (count > 0) {
                loot.addWeapons(weaponId, count)
                addedAnything = true
            }
        }
        for ((wingId, count) in plan.extraWings) {
            if (count > 0) {
                loot.addFighters(wingId, count)
                addedAnything = true
            }
        }
        for ((coreId, count) in plan.extraCores) {
            if (count > 0) {
                loot.addCommodity(coreId, count.toFloat())
                addedAnything = true
            }
        }

        val anyCoreDropped = plan.coreFloorTriggered ||
            plan.extraCores.isNotEmpty() ||
            existingCores.values.any { it > 0 }
        if (anyCoreDropped) {
            for (fleet in bountyFleets) {
                fleet.memoryWithoutUpdate.set(CORE_FLOOR_PAID_MEMKEY, true)
            }
        }
        if (addedAnything) {
            loot.sort()
            log.info(
                "[ASTD] 赏金战利品补充完成（击毁 ${casualties.size} 艘）：" +
                    "武器=${plan.extraWeapons.values.sum()} 门，战机=${plan.extraWings.values.sum()} 联队，" +
                    "核心=${plan.extraCores}",
            )
        }
    }

    /** 未被玩家回收的可恢复舰体已由 prepareShipForRecovery 剥离约 75% 槽位，须回溯 originalVariant 还原完整装配。 */
    private fun resolveUnstrippedVariant(member: FleetMemberAPI): ShipVariantAPI {
        val current = member.variant
        if (current.source != VariantSource.REFIT) return current
        val stockId = current.originalVariant ?: return current
        val stock = Global.getSettings().getVariant(stockId) ?: return current
        return if (stock.hullSpec?.hullId == member.hullSpec.hullId) stock else current
    }

    private fun collectDroppableEquipment(
        variant: ShipVariantAPI,
        weaponsOut: MutableList<String>,
        wingsOut: MutableList<String>,
    ) {
        val settings = Global.getSettings()
        for (slotId in variant.nonBuiltInWeaponSlots) {
            val weaponId = variant.getWeaponId(slotId) ?: continue
            val spec = settings.getWeaponSpec(weaponId) ?: continue
            if (spec.hasTag("no_drop") || spec.aiHints.contains(WeaponAPI.AIHints.SYSTEM)) continue
            weaponsOut += weaponId
        }
        for (wingId in variant.nonBuiltInWings) {
            val spec = settings.getFighterWingSpec(wingId) ?: continue
            if (spec.hasTag("no_drop")) continue
            wingsOut += wingId
        }
        for (slotId in variant.moduleSlots) {
            val slot = variant.getSlot(slotId) ?: continue
            if (!slot.isStationModule) continue
            val moduleVariant = variant.getModuleVariant(slotId) ?: continue
            collectDroppableEquipment(moduleVariant, weaponsOut, wingsOut)
        }
    }

    private fun resolveDroppableAiCoreId(member: FleetMemberAPI): String? {
        if (member.variant.hasTag("no_ai_core_drop")) return null
        val captain = member.captain ?: return null
        val coreId = captain.memoryWithoutUpdate.getString(AI_CORE_POSSIBLE_RECOVERY_KEY)
            ?: captain.takeIf { it.isAICore }?.aiCoreId
            ?: return null
        if (!StandardCores.isCoreDroppable(coreId)) return null
        val spec = Global.getSettings().getCommoditySpec(coreId) ?: return null
        if (spec.hasTag("no_drop")) return null
        return coreId
    }

    private fun vanillaCoreDropProb(member: FleetMemberAPI, coreId: String): Float {
        val settings = Global.getSettings()
        var prob = settings.getFloat("drop_prob_officer_$coreId")
        val multKey = when {
            member.isStation -> "drop_prob_mult_ai_core_station"
            member.isFrigate -> "drop_prob_mult_ai_core_frigate"
            member.isDestroyer -> "drop_prob_mult_ai_core_destroyer"
            member.isCruiser -> "drop_prob_mult_ai_core_cruiser"
            member.isCapital -> "drop_prob_mult_ai_core_capital"
            else -> null
        }
        if (multKey != null) {
            prob *= settings.getFloat(multKey)
        }
        return prob.coerceIn(0f, 1f)
    }

    private fun isAstdBountyFleet(fleet: CampaignFleetAPI): Boolean =
        fleet.tags.contains(MagicBountyLoader.BOUNTY_FLEET_TAG) &&
            fleet.tags.any { it.startsWith(BountyFleetTunerImpl.BOUNTY_KEY_PREFIX) }

    companion object {
        const val CORE_FLOOR_PAID_MEMKEY: String = "\$astd_bounty_core_floor_paid"
        private const val AI_CORE_POSSIBLE_RECOVERY_KEY: String = "\$aiCoreIdForPossibleRecovery"
        private const val CAPTURED_SALVAGE_MULT: Float = 0.1f
    }
}
