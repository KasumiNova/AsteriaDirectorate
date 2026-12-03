package cn.kasuminova.astd.combat.effect.crystal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CrystalWeaponsMathTest {

    @Test
    fun chillExtraDrCompensationReducesExternalDrProportionally() {
        // 50% 额外减伤（otherTakenMult = 0.5）遇 50 层极寒（-50% 额外减免）-> 保留 25% 减伤（最终承伤 0.75）
        val comp = CrystalStatusMath.chillExtraDrCompensationMult(0.5f, 50)
        assertEquals(0.75f, 0.5f * comp, 1e-4f)

        // 无额外减免或易伤时不做放大
        assertEquals(1f, CrystalStatusMath.chillExtraDrCompensationMult(1.0f, 30), 1e-4f)
        assertEquals(1f, CrystalStatusMath.chillExtraDrCompensationMult(1.25f, 30), 1e-4f)
    }

    @Test
    fun entropyTimeFlowReducesBothBaseAndExtraTimeMult() {
        // 目标拥有 +100% 额外时流（2.0x），25 层熵冻结：额外时流削 50% -> 1.5x，再削 25% -> 1.125x
        val applied = CrystalStatusMath.entropyTimeFlowMultToApply(2.0f, 25)
        assertEquals(1.125f, 2.0f * applied, 1e-4f)

        // 无额外时流（1.0x），30 层熵冻结 -> 0.7x
        val appliedBase = CrystalStatusMath.entropyTimeFlowMultToApply(1.0f, 30)
        assertEquals(0.70f, 1.0f * appliedBase, 1e-4f)
    }

    @Test
    fun entropyHardFluxDissipationClampsAtZero() {
        assertEquals(0.20f, CrystalStatusMath.entropyHardFluxDissipationMult(20), 1e-4f)
        assertEquals(0f, CrystalStatusMath.entropyHardFluxDissipationMult(25), 1e-4f)
        assertEquals(0f, CrystalStatusMath.entropyHardFluxDissipationMult(30), 1e-4f)
    }

    @Test
    fun glacialCutterFragArmorPenetrationMatchesFullPanelStrength() {
        for (armor in listOf(100f, 500f, 1000f, 2400f)) {
            val frameDmg = 32f
            val fullPanel = 1600f
            val equiv = CrystalWeaponMath.glacialCutterEquivalentFragDamage(frameDmg, fullPanel, armor)
            val actualFactor = (equiv * 0.25f / (equiv * 0.25f + armor)).coerceAtLeast(0.15f)
            val expectedFactor = (fullPanel * 0.25f / (fullPanel * 0.25f + armor)).coerceAtLeast(0.15f)
            assertEquals(frameDmg * expectedFactor, equiv * actualFactor, 1e-2f)
        }
    }

    @Test
    fun iceSpikeDoubleArmorPierceMatchesDoubleStrength() {
        val base = 120f
        val armor = 600f
        val effArmor = armor * 0.85f
        val equiv = CrystalWeaponMath.doubleArmorPierceEquivalentDamage(base, armor)
        val actualFactor = (equiv / (equiv + effArmor)).coerceAtLeast(0.15f)
        val expectedFactor = (base * 2f / (base * 2f + effArmor)).coerceAtLeast(0.15f)
        assertEquals(base * expectedFactor, equiv * actualFactor, 1e-2f)
    }

    @Test
    fun shardTorrentCostAndDamageDiffersBetweenPlatingAndHull() {
        val plating = CrystalWeaponMath.shardTorrentCostAndDamage(hasPlating = true, maxPoolValue = 20000f)
        assertEquals(60f, plating.cost, 1e-4f)
        assertEquals(120f, plating.damage, 1e-4f)

        val hull = CrystalWeaponMath.shardTorrentCostAndDamage(hasPlating = false, maxPoolValue = 20000f)
        assertEquals(60f, hull.cost, 1e-4f)
        assertEquals(90f, hull.damage, 1e-4f)
    }

    @Test
    fun riftIceLanceDetonatesAtTenOrMoreChillStacksWithFloorHalf() {
        val below = CrystalWeaponMath.riftIceLanceDetonate(9, 2000f)
        assertFalse(below.triggered)
        assertEquals(0, below.consumedStacks)

        val odd = CrystalWeaponMath.riftIceLanceDetonate(15, 2000f)
        assertTrue(odd.triggered)
        assertEquals(7, odd.consumedStacks)
        assertEquals(2800f, odd.aoeEnergyDamage, 1e-3f)

        val max = CrystalWeaponMath.riftIceLanceDetonate(50, 2000f)
        assertEquals(25, max.consumedStacks)
        assertEquals(10000f, max.aoeEnergyDamage, 1e-3f)
    }

    @Test
    fun entropyTorpedoAdaptiveBonusScalesWithDeploymentPointDiff() {
        // 基准 40 的主力舰，实际未减免 DP 为 60 -> 差值 20，砺刃 6%/点 -> +120% 面板 = 2400
        val bonus = CrystalWeaponMath.entropyTorpedoAdaptiveBonus(2000f, 60f, 40f, 0.06f)
        assertEquals(2400f, bonus, 1e-3f)

        // 低于或等于基准无额外伤害
        assertEquals(0f, CrystalWeaponMath.entropyTorpedoAdaptiveBonus(2000f, 35f, 40f, 0.06f), 1e-3f)
    }
}
