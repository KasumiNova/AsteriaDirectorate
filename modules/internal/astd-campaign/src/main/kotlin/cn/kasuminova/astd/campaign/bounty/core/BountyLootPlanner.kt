package cn.kasuminova.astd.campaign.bounty.core

import java.util.Random

data class BountyCasualtyLootInput(
    val flagship: Boolean,
    val salvageMult: Float,
    val weaponIds: List<String>,
    val wingIds: List<String>,
    val aiCoreId: String?,
    val vanillaCoreDropProb: Float,
)

data class BountyLootPlan(
    val extraWeapons: Map<String, Int>,
    val extraWings: Map<String, Int>,
    val extraCores: Map<String, Int>,
    val coreFloorTriggered: Boolean,
)

object BountyLootPlanner {

    const val TARGET_WEAPON_DROP_PROB: Float = 0.60f
    const val TARGET_WING_DROP_PROB: Float = 0.60f
    const val TARGET_CORE_DROP_PROB: Float = 0.50f

    fun extraDropProb(targetProb: Float, vanillaProb: Float): Float {
        if (!targetProb.isFinite() || !vanillaProb.isFinite()) return 0f
        val clampedTarget = targetProb.coerceIn(0f, 1f)
        val clampedVanilla = vanillaProb.coerceIn(0f, 1f)
        if (clampedTarget <= clampedVanilla || clampedVanilla >= 1f) return 0f
        return ((clampedTarget - clampedVanilla) / (1f - clampedVanilla)).coerceIn(0f, 1f)
    }

    fun planExtraLoot(
        casualties: List<BountyCasualtyLootInput>,
        existingWeapons: Map<String, Int>,
        existingWings: Map<String, Int>,
        existingCores: Map<String, Int>,
        vanillaWeaponProb: Float,
        vanillaWingProb: Float,
        allowCoreFloor: Boolean,
        random: Random,
        targetWeaponProb: Float = TARGET_WEAPON_DROP_PROB,
        targetWingProb: Float = TARGET_WING_DROP_PROB,
        targetCoreProb: Float = TARGET_CORE_DROP_PROB,
    ): BountyLootPlan {
        val extraWeapons = planExtraItemDrops(
            casualties = casualties,
            itemsOf = { it.weaponIds },
            existingCounts = existingWeapons,
            vanillaProb = vanillaWeaponProb,
            targetProb = targetWeaponProb,
            random = random,
        )
        val extraWings = planExtraItemDrops(
            casualties = casualties,
            itemsOf = { it.wingIds },
            existingCounts = existingWings,
            vanillaProb = vanillaWingProb,
            targetProb = targetWingProb,
            random = random,
        )
        val (extraCores, floorTriggered) = planExtraCoreDrops(
            casualties = casualties,
            existingCores = existingCores,
            allowCoreFloor = allowCoreFloor,
            targetCoreProb = targetCoreProb,
            random = random,
        )
        return BountyLootPlan(
            extraWeapons = extraWeapons,
            extraWings = extraWings,
            extraCores = extraCores,
            coreFloorTriggered = floorTriggered,
        )
    }

    private fun planExtraItemDrops(
        casualties: List<BountyCasualtyLootInput>,
        itemsOf: (BountyCasualtyLootInput) -> List<String>,
        existingCounts: Map<String, Int>,
        vanillaProb: Float,
        targetProb: Float,
        random: Random,
    ): Map<String, Int> {
        val grouped = LinkedHashMap<String, MutableList<Float>>()
        for (casualty in casualties) {
            if (!casualty.salvageMult.isFinite() || casualty.salvageMult <= 0f) continue
            for (itemId in itemsOf(casualty)) {
                grouped.getOrPut(itemId) { mutableListOf() }.add(casualty.salvageMult)
            }
        }
        if (grouped.isEmpty()) return emptyMap()

        val clampedVanilla = if (vanillaProb.isFinite()) vanillaProb.coerceIn(0f, 1f) else 0f
        val clampedTarget = if (targetProb.isFinite()) targetProb.coerceIn(0f, 1f) else 0f
        val additions = LinkedHashMap<String, Int>()
        for ((itemId, mults) in grouped) {
            val alreadyDropped = (existingCounts[itemId] ?: 0).coerceIn(0, mults.size)
            val undropped = mults.sortedDescending().drop(alreadyDropped)
            for (mult in undropped) {
                val pExtra = extraDropProb(clampedTarget * mult, clampedVanilla * mult)
                if (pExtra > 0f && random.nextFloat() < pExtra) {
                    additions.merge(itemId, 1, Int::plus)
                }
            }
        }
        return additions
    }

    private fun planExtraCoreDrops(
        casualties: List<BountyCasualtyLootInput>,
        existingCores: Map<String, Int>,
        allowCoreFloor: Boolean,
        targetCoreProb: Float,
        random: Random,
    ): Pair<Map<String, Int>, Boolean> {
        val coreEntries = casualties.filter { it.aiCoreId != null && it.salvageMult.isFinite() && it.salvageMult > 0f }
        if (coreEntries.isEmpty()) return emptyMap<String, Int>() to false

        val grouped = LinkedHashMap<String, MutableList<BountyCasualtyLootInput>>()
        for (entry in coreEntries) {
            grouped.getOrPut(entry.aiCoreId!!) { mutableListOf() }.add(entry)
        }

        val additions = LinkedHashMap<String, Int>()
        for ((coreId, entries) in grouped) {
            var remainingExisting = (existingCores[coreId] ?: 0).coerceIn(0, entries.size)
            val flagships = entries.filter { it.flagship }
            val escorts = entries.filterNot { it.flagship }.sortedByDescending { it.vanillaCoreDropProb }

            for (@Suppress("UNUSED_VARIABLE") ignored in flagships) {
                if (remainingExisting > 0) {
                    remainingExisting--
                } else {
                    additions.merge(coreId, 1, Int::plus)
                }
            }

            val undroppedEscorts = escorts.drop(remainingExisting)
            for (escort in undroppedEscorts) {
                val effectiveTarget = (targetCoreProb * escort.salvageMult).coerceIn(0f, 1f)
                val pExtra = extraDropProb(effectiveTarget, escort.vanillaCoreDropProb)
                if (pExtra > 0f && random.nextFloat() < pExtra) {
                    additions.merge(coreId, 1, Int::plus)
                }
            }
        }

        val totalDroppableCoresInLoot = grouped.keys.sumOf { coreId ->
            (existingCores[coreId] ?: 0) + (additions[coreId] ?: 0)
        }
        if (allowCoreFloor && totalDroppableCoresInLoot == 0) {
            val fallbackId = coreEntries.first().aiCoreId!!
            additions.merge(fallbackId, 1, Int::plus)
            return additions to true
        }
        return additions to false
    }
}
