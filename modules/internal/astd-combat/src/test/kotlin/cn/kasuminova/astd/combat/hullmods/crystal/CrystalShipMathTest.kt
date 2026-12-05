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
        assertEquals(280f, fullHit.platingConsumed, 1e-3f)
        assertEquals(140f, fullHit.hardFluxAdded, 1e-3f)
        assertEquals(0f, fullHit.hullPassThroughRatio, 1e-4f)
        assertEquals(1000f, fullHit.absorbedDamage, 1e-3f)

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

        val armoredBeamHit = CrystalShipMath.resolvePlatingHit(
            incomingDamage = 20f,
            damageType = DamageType.ENERGY,
            incomingEmp = 0f,
            currentPlating = 2000f,
            maxPlating = 4000f,
            baseAbsorbEff = 1.0f,
            fragAbsorbEff = 0.30f,
            empAbsorbEff = 0.10f,
            conversionEff = 0.40f,
            stanceDamageMult = 1.0f,
            platingArmorValue = 50f,
            hitStrength = 500f,
        )
        val expectedArmorMult = 500f / (500f + 50f)
        assertEquals(20f * expectedArmorMult, armoredBeamHit.platingConsumed, 1e-3f)
        assertEquals(20f * expectedArmorMult * 0.40f, armoredBeamHit.hardFluxAdded, 1e-3f)

        val ventingArmoredHit = CrystalShipMath.resolvePlatingHit(
            incomingDamage = 1000f,
            damageType = DamageType.KINETIC,
            incomingEmp = 0f,
            currentPlating = 2000f,
            maxPlating = 4000f,
            baseAbsorbEff = 1.0f,
            fragAbsorbEff = 0.30f,
            empAbsorbEff = 0.10f,
            conversionEff = 0.40f,
            stanceDamageMult = 0.80f,
            platingArmorValue = 40f,
            hitStrength = 500f,
            damageTakenMult = 0.67f,
        )
        val expectedKineticArmorMult = 500f / (500f + 40f)
        val expectedConsumed = 1000f * 0.80f * expectedKineticArmorMult * 0.67f
        assertEquals(expectedConsumed, ventingArmoredHit.platingConsumed, 1e-3f)
        assertEquals(expectedConsumed * 0.40f, ventingArmoredHit.hardFluxAdded, 1e-3f)
        assertEquals(0f, ventingArmoredHit.hullPassThroughRatio, 1e-4f)
    }

    @Test
    fun `advanceLatticeShiftLock enforces 2s hold per stance and allows overload vent override`() {
        val state = LatticeShiftLockState()

        val init = CrystalShipMath.advanceLatticeShiftLock(state, LatticeShiftPhase.IDLE, false, 0.05f)
        assertFalse(init.blockToggle)
        assertFalse(init.blockActiveVent)

        val entering = CrystalShipMath.advanceLatticeShiftLock(state, LatticeShiftPhase.IN, false, 0.4f)
        assertTrue(entering.blockToggle)
        assertTrue(entering.blockActiveVent)

        val activeStart = CrystalShipMath.advanceLatticeShiftLock(state, LatticeShiftPhase.ACTIVE, false, 0.05f)
        assertTrue(activeStart.blockToggle)
        assertTrue(activeStart.blockActiveVent)
        assertEquals(2.0f, activeStart.lockRemaining, 1e-4f)

        val activeMid = CrystalShipMath.advanceLatticeShiftLock(state, LatticeShiftPhase.ACTIVE, false, 1.2f)
        assertTrue(activeMid.blockToggle)
        assertTrue(activeMid.blockActiveVent)
        assertEquals(0.8f, activeMid.lockRemaining, 1e-4f)

        val activeUnlocked = CrystalShipMath.advanceLatticeShiftLock(state, LatticeShiftPhase.ACTIVE, false, 0.9f)
        assertFalse(activeUnlocked.blockToggle)
        assertFalse(activeUnlocked.blockActiveVent)
        assertEquals(0f, activeUnlocked.lockRemaining, 1e-4f)

        val leaving = CrystalShipMath.advanceLatticeShiftLock(state, LatticeShiftPhase.OUT, false, 0.4f)
        assertTrue(leaving.blockToggle)
        assertTrue(leaving.blockActiveVent)

        val condensedLock = CrystalShipMath.advanceLatticeShiftLock(state, LatticeShiftPhase.COOLDOWN, false, 0.05f)
        assertTrue(condensedLock.blockToggle)
        assertTrue(condensedLock.blockActiveVent)
        assertEquals(2.0f, condensedLock.lockRemaining, 1e-4f)

        val condensedUnlock = CrystalShipMath.advanceLatticeShiftLock(state, LatticeShiftPhase.IDLE, false, 2.0f)
        assertFalse(condensedUnlock.blockToggle)
        assertFalse(condensedUnlock.blockActiveVent)

        CrystalShipMath.advanceLatticeShiftLock(state, LatticeShiftPhase.IN, false, 0.2f)
        CrystalShipMath.advanceLatticeShiftLock(state, LatticeShiftPhase.ACTIVE, false, 0.05f)
        val interrupted = CrystalShipMath.advanceLatticeShiftLock(state, LatticeShiftPhase.ACTIVE, true, 0.05f)
        assertFalse(interrupted.blockToggle)
        assertFalse(interrupted.blockActiveVent)
        assertEquals(0f, interrupted.lockRemaining, 1e-4f)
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
            maxPlating = 4000f,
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

    @Test
    fun `supercoolingSuppressionStats interpolates mobility penalty and bonuses by effectLevel`() {
        val half = CrystalShipMath.supercoolingSuppressionStats(
            generalBonus = 1.0f,
            rangeBonus = 0.50f,
            mobilityPenalty = 0.60f,
            effectLevel = 0.5f,
        )
        assertEquals(0.70f, half.mobilityMult, 1e-4f)
        assertEquals(50f, half.generalBonusPercent, 1e-4f)
        assertEquals(25f, half.rangeBonusPercent, 1e-4f)

        val fullDawn = CrystalShipMath.supercoolingSuppressionStats(
            generalBonus = 2.5f,
            rangeBonus = 0.80f,
            mobilityPenalty = 0.60f,
            effectLevel = 1.0f,
        )
        assertEquals(0.40f, fullDawn.mobilityMult, 1e-4f)
        assertEquals(250f, fullDawn.generalBonusPercent, 1e-4f)
        assertEquals(80f, fullDawn.rangeBonusPercent, 1e-4f)
    }

    @Test
    fun `advanceLargeWeaponExtraFlux charges single-shot once per cycle and beams scaled by charge`() {
        val shotState = LargeWeaponFluxTrackerState()
        assertEquals(
            0f,
            CrystalShipMath.advanceLargeWeaponExtraFlux(
                state = shotState,
                isBeam = false,
                isBurstBeam = false,
                isFiring = true,
                isInBurst = false,
                isInterruptibleBurst = false,
                chargeLevel = 0.6f,
                cooldownRemaining = 0f,
                burstRemaining = 0f,
                fluxCostToFire = 3500f,
                beamFluxPerSecond = 0f,
                extraFluxRatio = 1.0f,
                dt = 0.05f,
            ),
            1e-4f,
        )
        assertEquals(
            3500f,
            CrystalShipMath.advanceLargeWeaponExtraFlux(
                state = shotState,
                isBeam = false,
                isBurstBeam = false,
                isFiring = true,
                isInBurst = false,
                isInterruptibleBurst = false,
                chargeLevel = 1.0f,
                cooldownRemaining = 0f,
                burstRemaining = 0f,
                fluxCostToFire = 3500f,
                beamFluxPerSecond = 0f,
                extraFluxRatio = 1.0f,
                dt = 0.05f,
            ),
            1e-4f,
        )
        assertEquals(
            0f,
            CrystalShipMath.advanceLargeWeaponExtraFlux(
                state = shotState,
                isBeam = false,
                isBurstBeam = false,
                isFiring = true,
                isInBurst = false,
                isInterruptibleBurst = false,
                chargeLevel = 0.98f,
                cooldownRemaining = 5.5f,
                burstRemaining = 0f,
                fluxCostToFire = 3500f,
                beamFluxPerSecond = 0f,
                extraFluxRatio = 1.0f,
                dt = 0.05f,
            ),
            1e-4f,
        )
        assertEquals(
            0f,
            CrystalShipMath.advanceLargeWeaponExtraFlux(
                state = shotState,
                isBeam = false,
                isBurstBeam = false,
                isFiring = false,
                isInBurst = false,
                isInterruptibleBurst = false,
                chargeLevel = 0f,
                cooldownRemaining = 2.0f,
                burstRemaining = 0f,
                fluxCostToFire = 3500f,
                beamFluxPerSecond = 0f,
                extraFluxRatio = 1.0f,
                dt = 0.05f,
            ),
            1e-4f,
        )
        assertEquals(
            3500f,
            CrystalShipMath.advanceLargeWeaponExtraFlux(
                state = shotState,
                isBeam = false,
                isBurstBeam = false,
                isFiring = true,
                isInBurst = false,
                isInterruptibleBurst = false,
                chargeLevel = 1.0f,
                cooldownRemaining = 0f,
                burstRemaining = 0f,
                fluxCostToFire = 3500f,
                beamFluxPerSecond = 0f,
                extraFluxRatio = 1.0f,
                dt = 0.05f,
            ),
            1e-4f,
        )

        val beamState = LargeWeaponFluxTrackerState()
        assertEquals(
            93.35f,
            CrystalShipMath.advanceLargeWeaponExtraFlux(
                state = beamState,
                isBeam = true,
                isBurstBeam = true,
                isFiring = true,
                isInBurst = true,
                isInterruptibleBurst = false,
                chargeLevel = 0.5f,
                cooldownRemaining = 0f,
                burstRemaining = 2.5f,
                fluxCostToFire = 9000f,
                beamFluxPerSecond = 1867f,
                extraFluxRatio = 1.0f,
                dt = 0.1f,
            ),
            1e-2f,
        )
        assertEquals(
            186.7f,
            CrystalShipMath.advanceLargeWeaponExtraFlux(
                state = beamState,
                isBeam = true,
                isBurstBeam = true,
                isFiring = true,
                isInBurst = true,
                isInterruptibleBurst = false,
                chargeLevel = 1.0f,
                cooldownRemaining = 0f,
                burstRemaining = 2.4f,
                fluxCostToFire = 9000f,
                beamFluxPerSecond = 1867f,
                extraFluxRatio = 1.0f,
                dt = 0.1f,
            ),
            1e-2f,
        )
        assertEquals(
            0f,
            CrystalShipMath.advanceLargeWeaponExtraFlux(
                state = beamState,
                isBeam = true,
                isBurstBeam = true,
                isFiring = true,
                isInBurst = false,
                isInterruptibleBurst = false,
                chargeLevel = 0.3f,
                cooldownRemaining = 4.2f,
                burstRemaining = 0f,
                fluxCostToFire = 9000f,
                beamFluxPerSecond = 1867f,
                extraFluxRatio = 1.0f,
                dt = 0.1f,
            ),
            1e-4f,
        )
    }

    @Test
    fun `advanceLargeWeaponExtraFlux settles interruptible burst without double-charging first shot`() {
        val state = LargeWeaponFluxTrackerState()
        val shot1 = CrystalShipMath.advanceLargeWeaponExtraFlux(
            state = state,
            isBeam = false,
            isBurstBeam = false,
            isFiring = true,
            isInBurst = true,
            isInterruptibleBurst = true,
            chargeLevel = 1.0f,
            cooldownRemaining = 0f,
            burstRemaining = 0.45f,
            fluxCostToFire = 200f,
            beamFluxPerSecond = 0f,
            extraFluxRatio = 1.0f,
            dt = 0.02f,
        )
        assertEquals(200f, shot1, 1e-4f)
        val firstJumpNextFrame = CrystalShipMath.advanceLargeWeaponExtraFlux(
            state = state,
            isBeam = false,
            isBurstBeam = false,
            isFiring = true,
            isInBurst = true,
            isInterruptibleBurst = true,
            chargeLevel = 1.0f,
            cooldownRemaining = 0.15f,
            burstRemaining = 0.43f,
            fluxCostToFire = 200f,
            beamFluxPerSecond = 0f,
            extraFluxRatio = 1.0f,
            dt = 0.02f,
        )
        assertEquals(0f, firstJumpNextFrame, 1e-4f)
        val mid = CrystalShipMath.advanceLargeWeaponExtraFlux(
            state = state,
            isBeam = false,
            isBurstBeam = false,
            isFiring = true,
            isInBurst = true,
            isInterruptibleBurst = true,
            chargeLevel = 1.0f,
            cooldownRemaining = 0.05f,
            burstRemaining = 0.35f,
            fluxCostToFire = 200f,
            beamFluxPerSecond = 0f,
            extraFluxRatio = 1.0f,
            dt = 0.02f,
        )
        assertEquals(0f, mid, 1e-4f)
        val shot2 = CrystalShipMath.advanceLargeWeaponExtraFlux(
            state = state,
            isBeam = false,
            isBurstBeam = false,
            isFiring = true,
            isInBurst = true,
            isInterruptibleBurst = true,
            chargeLevel = 1.0f,
            cooldownRemaining = 0.15f,
            burstRemaining = 0.25f,
            fluxCostToFire = 200f,
            beamFluxPerSecond = 0f,
            extraFluxRatio = 1.0f,
            dt = 0.02f,
        )
        assertEquals(200f, shot2, 1e-4f)
    }
}
