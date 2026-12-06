package cn.kasuminova.astd.campaign.bounty

import cn.kasuminova.astd.campaign.bounty.core.BountyCasualtyLootInput
import cn.kasuminova.astd.campaign.bounty.core.BountyLootPlanner
import java.util.Random
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BountyLootPlannerTest {

    @Test
    fun `补差概率精确补齐目标掉率且越界输入钳制`() {
        assertEquals(0.35f / 0.75f, BountyLootPlanner.extraDropProb(0.60f, 0.25f), 1e-5f)
        assertEquals(0.45f / 0.95f, BountyLootPlanner.extraDropProb(0.50f, 0.05f), 1e-5f)
        assertEquals(0f, BountyLootPlanner.extraDropProb(0.20f, 0.25f), 1e-5f)
        assertEquals(0f, BountyLootPlanner.extraDropProb(0.60f, 1.0f), 1e-5f)
        assertEquals(0f, BountyLootPlanner.extraDropProb(0f, 0f), 1e-5f)
        assertEquals(1f, BountyLootPlanner.extraDropProb(1.2f, 0.25f), 1e-5f)
    }

    @Test
    fun `武器与战机补差总数不超过击毁装配总量且不重复已保底项`() {
        val casualties = listOf(
            BountyCasualtyLootInput(
                flagship = true,
                salvageMult = 1f,
                weaponIds = listOf("astd_piercing_lance", "astd_gcp8", "astd_gcp8"),
                wingIds = listOf("astd_gemini_bomber_wing"),
                aiCoreId = null,
                vanillaCoreDropProb = 0f,
            ),
        )
        for (seed in 0L until 64L) {
            val plan = BountyLootPlanner.planExtraLoot(
                casualties = casualties,
                existingWeapons = mapOf("astd_piercing_lance" to 1, "astd_gcp8" to 1),
                existingWings = mapOf("astd_gemini_bomber_wing" to 1),
                existingCores = emptyMap(),
                vanillaWeaponProb = 0.25f,
                vanillaWingProb = 0.25f,
                allowCoreFloor = false,
                random = Random(seed),
            )
            assertEquals(0, plan.extraWeapons["astd_piercing_lance"] ?: 0)
            assertTrue((plan.extraWeapons["astd_gcp8"] ?: 0) in 0..1)
            assertEquals(0, plan.extraWings["astd_gemini_bomber_wing"] ?: 0)
        }
    }

    @Test
    fun `大样本下原版与补差合计武器掉率收敛至目标值`() {
        val trials = 4000
        val mountsPerTrial = 10
        val vanillaProb = 0.25f
        val targetProb = 0.60f
        val rnd = Random(20261206L)
        var totalDropped = 0
        repeat(trials) {
            var vanillaDropped = 0
            repeat(mountsPerTrial) {
                if (rnd.nextFloat() < vanillaProb) vanillaDropped++
            }
            val plan = BountyLootPlanner.planExtraLoot(
                casualties = listOf(
                    BountyCasualtyLootInput(
                        flagship = false,
                        salvageMult = 1f,
                        weaponIds = List(mountsPerTrial) { "astd_gcp12" },
                        wingIds = emptyList(),
                        aiCoreId = null,
                        vanillaCoreDropProb = 0f,
                    ),
                ),
                existingWeapons = mapOf("astd_gcp12" to vanillaDropped),
                existingWings = emptyMap(),
                existingCores = emptyMap(),
                vanillaWeaponProb = vanillaProb,
                vanillaWingProb = vanillaProb,
                allowCoreFloor = false,
                random = rnd,
                targetWeaponProb = targetProb,
            )
            val added = plan.extraWeapons["astd_gcp12"] ?: 0
            assertTrue(vanillaDropped + added <= mountsPerTrial)
            totalDropped += vanillaDropped + added
        }
        val observed = totalDropped.toDouble() / (trials * mountsPerTrial)
        assertTrue(abs(observed - targetProb) < 0.015, "期望掉率偏离目标：observed=$observed")
    }

    @Test
    fun `旗舰可掉落核心必掉且原版已掉时不重复发放`() {
        val flagshipOnly = listOf(
            BountyCasualtyLootInput(
                flagship = true,
                salvageMult = 1f,
                weaponIds = emptyList(),
                wingIds = emptyList(),
                aiCoreId = "alpha_core",
                vanillaCoreDropProb = 0.15f,
            ),
        )
        val missingPlan = BountyLootPlanner.planExtraLoot(
            casualties = flagshipOnly,
            existingWeapons = emptyMap(),
            existingWings = emptyMap(),
            existingCores = emptyMap(),
            vanillaWeaponProb = 0.25f,
            vanillaWingProb = 0.25f,
            allowCoreFloor = true,
            random = Random(1L),
        )
        assertEquals(mapOf("alpha_core" to 1), missingPlan.extraCores)
        assertFalse(missingPlan.coreFloorTriggered)

        val alreadyInLootPlan = BountyLootPlanner.planExtraLoot(
            casualties = flagshipOnly,
            existingWeapons = emptyMap(),
            existingWings = emptyMap(),
            existingCores = mapOf("alpha_core" to 1),
            vanillaWeaponProb = 0.25f,
            vanillaWingProb = 0.25f,
            allowCoreFloor = true,
            random = Random(1L),
        )
        assertEquals(emptyMap(), alreadyInLootPlan.extraCores)
        assertFalse(alreadyInLootPlan.coreFloorTriggered)
    }

    @Test
    fun `僚舰核心全落空时仅在允许保底时补发一枚`() {
        val escorts = listOf(
            BountyCasualtyLootInput(
                flagship = false,
                salvageMult = 1f,
                weaponIds = emptyList(),
                wingIds = emptyList(),
                aiCoreId = "astd_ai_core_a",
                vanillaCoreDropProb = 0.20f,
            ),
            BountyCasualtyLootInput(
                flagship = false,
                salvageMult = 1f,
                weaponIds = emptyList(),
                wingIds = emptyList(),
                aiCoreId = "astd_ai_core_b",
                vanillaCoreDropProb = 0.20f,
            ),
        )
        val missSeed = findAllMissSeed(2, BountyLootPlanner.extraDropProb(0.50f, 0.20f))

        val withFloor = BountyLootPlanner.planExtraLoot(
            casualties = escorts,
            existingWeapons = emptyMap(),
            existingWings = emptyMap(),
            existingCores = emptyMap(),
            vanillaWeaponProb = 0.25f,
            vanillaWingProb = 0.25f,
            allowCoreFloor = true,
            random = Random(missSeed),
        )
        assertEquals(mapOf("astd_ai_core_a" to 1), withFloor.extraCores)
        assertTrue(withFloor.coreFloorTriggered)

        val withoutFloor = BountyLootPlanner.planExtraLoot(
            casualties = escorts,
            existingWeapons = emptyMap(),
            existingWings = emptyMap(),
            existingCores = emptyMap(),
            vanillaWeaponProb = 0.25f,
            vanillaWingProb = 0.25f,
            allowCoreFloor = false,
            random = Random(missSeed),
        )
        assertEquals(emptyMap(), withoutFloor.extraCores)
        assertFalse(withoutFloor.coreFloorTriggered)
    }

    @Test
    fun `零贡献度或无击毁时不产生任何战利品补充`() {
        val zeroContrib = listOf(
            BountyCasualtyLootInput(
                flagship = true,
                salvageMult = 0f,
                weaponIds = listOf("astd_gcp12"),
                wingIds = listOf("astd_gemini_bomber_wing"),
                aiCoreId = "alpha_core",
                vanillaCoreDropProb = 0.15f,
            ),
        )
        val plan = BountyLootPlanner.planExtraLoot(
            casualties = zeroContrib,
            existingWeapons = emptyMap(),
            existingWings = emptyMap(),
            existingCores = emptyMap(),
            vanillaWeaponProb = 0.25f,
            vanillaWingProb = 0.25f,
            allowCoreFloor = true,
            random = Random(7L),
        )
        assertEquals(emptyMap(), plan.extraWeapons)
        assertEquals(emptyMap(), plan.extraWings)
        assertEquals(emptyMap(), plan.extraCores)
        assertFalse(plan.coreFloorTriggered)
    }

    private fun findAllMissSeed(rolls: Int, prob: Float): Long {
        for (seed in 0L until 10_000L) {
            val rnd = Random(seed)
            if ((0 until rolls).all { rnd.nextFloat() >= prob }) return seed
        }
        error("未找到全落空种子")
    }
}
