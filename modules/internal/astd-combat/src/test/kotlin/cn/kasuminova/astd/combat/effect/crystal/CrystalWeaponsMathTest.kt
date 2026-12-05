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
        val plating = CrystalWeaponMath.shardTorrentCostAndDamage(hasPlating = true, maxPoolValue = 20000f, damageMult = 2.0f)
        assertEquals(120f, plating.cost, 1e-4f)
        assertEquals(240f, plating.damage, 1e-4f)

        val hull = CrystalWeaponMath.shardTorrentCostAndDamage(hasPlating = false, maxPoolValue = 20000f, damageMult = 1.5f)
        assertEquals(120f, hull.cost, 1e-4f)
        assertEquals(180f, hull.damage, 1e-4f)

        val scaled = CrystalWeaponMath.shardTorrentCostAndDamage(hasPlating = true, maxPoolValue = 10000f, damageMult = 2.75f)
        assertEquals(110f, scaled.cost, 1e-4f)
        assertEquals(302.5f, scaled.damage, 1e-4f)
    }

    @Test
    fun riftIceLanceDetonatesAtTenOrMoreChillStacksWithFloorHalf() {
        val below = CrystalWeaponMath.riftIceLanceDetonate(9, 200f)
        assertFalse(below.triggered)
        assertEquals(0, below.consumedStacks)

        val odd = CrystalWeaponMath.riftIceLanceDetonate(15, 200f)
        assertTrue(odd.triggered)
        assertEquals(7, odd.consumedStacks)
        assertEquals(1400f, odd.aoeEnergyDamage, 1e-3f)

        val max = CrystalWeaponMath.riftIceLanceDetonate(50, 275f)
        assertEquals(25, max.consumedStacks)
        assertEquals(6875f, max.aoeEnergyDamage, 1e-3f)
    }

    @Test
    fun entropyTorpedoAdaptiveBonusScalesWithDeploymentPointDiff() {
        // 基准 40 的主力舰，实际未减免 DP 为 60 -> 差值 20，砺刃 6%/点 -> +120% 面板 = 2400
        val bonus = CrystalWeaponMath.entropyTorpedoAdaptiveBonus(2000f, 60f, 40f, 0.06f)
        assertEquals(2400f, bonus, 1e-3f)

        // 低于或等于基准无额外伤害
        assertEquals(0f, CrystalWeaponMath.entropyTorpedoAdaptiveBonus(2000f, 35f, 40f, 0.06f), 1e-3f)
    }

    @Test
    fun coneShockwaveGeometryRespectsAngleRadiusWrapAndRange() {
        // 正前方命中
        assertTrue(CrystalWeaponMath.isWithinConeShockwave(0f, 0f, 0f, 400f, 35f, 200f, 0f, 0f))

        // 35° 半张角边界内外（点目标）
        val rad34 = Math.toRadians(34.0)
        val rad36 = Math.toRadians(36.0)
        assertTrue(
            CrystalWeaponMath.isWithinConeShockwave(
                0f, 0f, 0f, 400f, 35f,
                (kotlin.math.cos(rad34) * 200.0).toFloat(),
                (kotlin.math.sin(rad34) * 200.0).toFloat(),
                0f,
            ),
        )
        assertFalse(
            CrystalWeaponMath.isWithinConeShockwave(
                0f, 0f, 0f, 400f, 35f,
                (kotlin.math.cos(rad36) * 200.0).toFloat(),
                (kotlin.math.sin(rad36) * 200.0).toFloat(),
                0f,
            ),
        )

        // 跨越 0°/360° 角度环绕（facing = 350°, 目标在 20° -> 夹角 30° <= 35°）
        val rad20 = Math.toRadians(20.0)
        assertTrue(
            CrystalWeaponMath.isWithinConeShockwave(
                0f, 0f, 350f, 400f, 35f,
                (kotlin.math.cos(rad20) * 250.0).toFloat(),
                (kotlin.math.sin(rad20) * 250.0).toFloat(),
                0f,
            ),
        )

        // 大型舰体半径角补偿：中心偏角 42°，dist = 250, radius = 50 -> asin(0.2) ≈ 11.54°, 42 <= 46.54
        val rad42 = Math.toRadians(42.0)
        assertTrue(
            CrystalWeaponMath.isWithinConeShockwave(
                0f, 0f, 0f, 400f, 35f,
                (kotlin.math.cos(rad42) * 250.0).toFloat(),
                (kotlin.math.sin(rad42) * 250.0).toFloat(),
                50f,
            ),
        )

        // 背面目标排除
        assertFalse(CrystalWeaponMath.isWithinConeShockwave(0f, 0f, 0f, 400f, 35f, -150f, 0f, 20f))

        // 超距排除（表面距离 = 460 - 50 = 410 > 400）
        assertFalse(CrystalWeaponMath.isWithinConeShockwave(0f, 0f, 0f, 400f, 35f, 460f, 0f, 50f))
        // 表面距离恰好在射程内（445 - 50 = 395 <= 400）
        assertTrue(CrystalWeaponMath.isWithinConeShockwave(0f, 0f, 0f, 400f, 35f, 445f, 0f, 50f))

        // 原点落在目标轮廓内（即便中心位于原点后方也必命中）
        assertTrue(CrystalWeaponMath.isWithinConeShockwave(0f, 0f, 0f, 400f, 35f, -30f, 0f, 45f))
    }
}
