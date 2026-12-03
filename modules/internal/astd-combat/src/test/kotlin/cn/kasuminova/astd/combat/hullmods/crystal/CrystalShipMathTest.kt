package cn.kasuminova.astd.combat.hullmods.crystal

import com.fs.starfarer.api.combat.DamageType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CrystalShipMathTest {

    @Test
    fun `plating regen flux curve decays linearly between 25pct and 75pct`() {
        assertEquals(1.0f, CrystalShipMath.platingRegenFluxFactor(0f), 1e-4f)
        assertEquals(1.0f, CrystalShipMath.platingRegenFluxFactor(0.25f), 1e-4f)
        assertEquals(0.625f, CrystalShipMath.platingRegenFluxFactor(0.50f), 1e-4f)
        assertEquals(0.25f, CrystalShipMath.platingRegenFluxFactor(0.75f), 1e-4f)
        assertEquals(0.25f, CrystalShipMath.platingRegenFluxFactor(1.0f), 1e-4f)
    }

    @Test
    fun `plating bleed curve absorbs fully above 15pct and releases proportionally below`() {
        assertEquals(1.0f, CrystalShipMath.platingBleedAbsorptionRatio(0.50f), 1e-4f)
        assertEquals(1.0f, CrystalShipMath.platingBleedAbsorptionRatio(0.15f), 1e-4f)
        assertEquals(0.5f, CrystalShipMath.platingBleedAbsorptionRatio(0.075f), 1e-4f)
        assertEquals(0.0f, CrystalShipMath.platingBleedAbsorptionRatio(0.0f), 1e-4f)
    }

    @Test
    fun `resolvePlatingHit splits frag, emp, stance multiplier, and partial depletion accurately`() {
        val fullHit = CrystalShipMath.resolvePlatingHit(
            incomingDamage = 1000f,
            damageType = DamageType.FRAGMENTATION,
            incomingEmp = 500f,
            currentPlating = 2000f,
            maxPlating = 4000f,
            baseAbsorbEff = 0.90f,
            fragAbsorbEff = 0.30f,
            empAbsorbEff = 0.10f,
            conversionEff = 0.50f,
            stanceDamageMult = 0.80f,
        )
        // need = (1000 * 0.30 + 500 * 0.10) * 0.80 = 280
        assertEquals(280f, fullHit.platingConsumed, 1e-3f)
        assertEquals(140f, fullHit.hardFluxAdded, 1e-3f)
        assertEquals(0f, fullHit.hullPassThroughRatio, 1e-4f)
        assertEquals(1000f, fullHit.absorbedDamage, 1e-3f)

        // 当剩余镀层不足以覆盖单次重击时，按满足率放行溢出伤害
        val overflowHit = CrystalShipMath.resolvePlatingHit(
            incomingDamage = 1000f,
            damageType = DamageType.ENERGY,
            incomingEmp = 0f,
            currentPlating = 450f,
            maxPlating = 2000f,
            baseAbsorbEff = 0.90f,
            fragAbsorbEff = 0.30f,
            empAbsorbEff = 0.10f,
            conversionEff = 0.50f,
            stanceDamageMult = 1.0f,
        )
        assertEquals(450f, overflowHit.platingConsumed, 1e-3f)
        assertEquals(0.5f, overflowHit.hullPassThroughRatio, 1e-4f)
        assertEquals(500f, overflowHit.absorbedDamage, 1e-3f)
    }

    @Test
    fun `resolveTrueDamageGuard anchors hull in full plating and partially releases below 15pct`() {
        val fullGuard = CrystalShipMath.resolveTrueDamageGuard(
            protectedValue = 1500f,
            currentValue = 1100f,
            currentPlating = 1000f,
            maxPlating = 4000f,
            baseAbsorbEff = 0.90f,
            conversionEff = 0.50f,
            stanceDamageMult = 1.0f,
        )
        assertEquals(400f, fullGuard.restoreAmount, 1e-3f)
        assertEquals(360f, fullGuard.platingConsumed, 1e-3f)
        assertEquals(180f, fullGuard.hardFluxAdded, 1e-3f)

        val bleedGuard = CrystalShipMath.resolveTrueDamageGuard(
            protectedValue = 1500f,
            currentValue = 1100f,
            currentPlating = 300f,
            maxPlating = 4000f, // 7.5% -> 50% 吸收
            baseAbsorbEff = 0.90f,
            conversionEff = 0.50f,
            stanceDamageMult = 1.0f,
        )
        assertEquals(200f, bleedGuard.restoreAmount, 1e-3f)
        assertEquals(180f, bleedGuard.platingConsumed, 1e-3f)
    }

    @Test
    fun `latticeShiftAiDecision respects emergency fallback and hold hysteresis`() {
        assertTrue(
            CrystalShipMath.latticeShiftAiDecision(
                currentlyPrecipitate = false,
                platingRatio = 0.80f,
                fluxLevel = 0.30f,
                recentPlatingDropRatio = 0.02f,
                hasEngagedTarget = true,
                isVentingOrOverloaded = false,
                holdTimerRemaining = 0f,
            ),
        )
        // 即使防抖期内，镀层跌破 25% 紧急线也必须立即回切凝晶态
        assertFalse(
            CrystalShipMath.latticeShiftAiDecision(
                currentlyPrecipitate = true,
                platingRatio = 0.20f,
                fluxLevel = 0.40f,
                recentPlatingDropRatio = 0.05f,
                hasEngagedTarget = true,
                isVentingOrOverloaded = false,
                holdTimerRemaining = 2.0f,
            ),
        )
        // 正常保持窗口内避免边界抖动
        assertTrue(
            CrystalShipMath.latticeShiftAiDecision(
                currentlyPrecipitate = true,
                platingRatio = 0.32f,
                fluxLevel = 0.70f,
                recentPlatingDropRatio = 0.05f,
                hasEngagedTarget = true,
                isVentingOrOverloaded = false,
                holdTimerRemaining = 1.2f,
            ),
        )
    }

    @Test
    fun `negentropyGazeTimeMults aggregates field entropy stacks and clamps enemy slow`() {
        val res = CrystalShipMath.negentropyGazeTimeMults(
            baseSelfBonus = 1.0f,
            extraSelfPerStack = 0.01f,
            extraEnemySlowPerStack = 0.005f,
            totalEnemyEntropyStacksInField = 45,
            targetEntropyStacks = 20,
            effectLevel = 1.0f,
        )
        assertEquals(2.45f, res.selfTimeMult, 1e-4f)
        assertEquals(0.90f, res.targetTimeMult, 1e-4f)

        val extreme = CrystalShipMath.negentropyGazeTimeMults(
            baseSelfBonus = 2.5f,
            extraSelfPerStack = 0.025f,
            extraEnemySlowPerStack = 0.0125f,
            totalEnemyEntropyStacksInField = 100,
            targetEntropyStacks = 80,
            effectLevel = 1.0f,
        )
        assertEquals(6.0f, extreme.selfTimeMult, 1e-4f)
        assertEquals(0.25f, extreme.targetTimeMult, 1e-4f)
    }
}
