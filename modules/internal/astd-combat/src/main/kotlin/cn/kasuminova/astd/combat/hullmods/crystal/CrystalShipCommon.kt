package cn.kasuminova.astd.combat.hullmods.crystal

import cn.kasuminova.astd.combat.hullmods.arc.ASTDArmorDamageReduction
import cn.kasuminova.astd.renderer.crystal.CrystalShipLayerPaths
import cn.kasuminova.astd.renderer.crystal.CrystalShipRenderer
import cn.kasuminova.astd.renderer.crystal.CrystalShipVisualState
import cn.kasuminova.astd.renderer.effect.system.ShipGlowRenderer
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.DamageType
import com.fs.starfarer.api.combat.EveryFrameWeaponEffectPlugin
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.WeaponAPI
import kotlin.math.max
import kotlin.math.min

object CrystalShipIds {
    const val DESIGN_TYPE = "寒曜晶群"

    const val HULL_LENGCI = "astd_hy_101"
    const val HULL_LUANJING = "astd_hy_102"

    const val HULLMOD_CELESTIAL = "astd_hy_celestial_crystal"
    const val HULLMOD_HETERO_PLATING = "astd_hy_hetero_plating"
    const val HULLMOD_HEX_FLUX_NETWORK = "astd_hy_hex_flux_network"
    const val HULLMOD_SHARD_FIELD = "astd_hy_shard_field"
    const val HULLMOD_SUPERCONDUCTING_VEIN = "astd_hy_superconducting_vein"

    const val SYSTEM_LATTICE_SHIFT = "astd_crystal_lattice_shift"
    const val SYSTEM_NEGENTROPY_GAZE = "astd_crystal_negentropy_gaze"
    const val SYSTEM_SUPERCOOLING_SUPPRESSION = "astd_crystal_supercooling_suppression"

    const val DATA_STANCE_DAMAGE_MULT = "astd_crystal_plating_stance_dmg_mult"
    const val DATA_STANCE_REGEN_MULT = "astd_crystal_plating_stance_regen_mult"
    const val DATA_PLATING_MAX_MULT = "astd_crystal_plating_max_mult"
    const val DATA_PLATING_ARMOR_FRACTION = "astd_crystal_plating_armor_fraction"
    const val DATA_FORCE_CONDENSED_FLAG = "astd_crystal_force_condensed"
    const val DATA_LATTICE_LOCK_REMAINING = "astd_crystal_lattice_lock_remaining"

    const val AI_CORE_ID_PREFIX = "astd_hy_core_"
}

enum class LatticeShiftPhase {
    IDLE,
    IN,
    ACTIVE,
    OUT,
    COOLDOWN,
}

data class LatticeShiftLockState(
    var initialized: Boolean = false,
    var lastPhase: LatticeShiftPhase = LatticeShiftPhase.IDLE,
    var lockRemaining: Float = 0f,
)

data class LatticeShiftLockStep(
    val blockToggle: Boolean,
    val blockActiveVent: Boolean,
    val lockRemaining: Float,
)

data class PlatingHitResult(
    val platingConsumed: Float,
    val hardFluxAdded: Float,
    val hullPassThroughRatio: Float,
    val empPassThroughRatio: Float,
    val absorbedDamage: Float,
)

data class TrueDamageGuardResult(
    val restoreAmount: Float,
    val platingConsumed: Float,
    val hardFluxAdded: Float,
)

data class NegentropyGazeTimeResult(
    val selfTimeMult: Float,
    val targetTimeMult: Float,
)

data class SupercoolingSuppressionValues(
    val mobilityMult: Float,
    val generalBonusPercent: Float,
    val rangeBonusPercent: Float,
)

data class LargeWeaponFluxTrackerState(
    var firedThisCycle: Boolean = false,
    var awaitingFirstCooldownJump: Boolean = false,
    var prevCooldown: Float = 0f,
    var prevBurstRemaining: Float = 0f,
) {
    fun reset(cooldownRemaining: Float, burstRemaining: Float) {
        firedThisCycle = false
        awaitingFirstCooldownJump = false
        prevCooldown = cooldownRemaining
        prevBurstRemaining = burstRemaining
    }
}

object CrystalShipMath {

    const val PLATING_BLEED_THRESHOLD = 0.15f
    const val PLATING_REGEN_DECAY_START = 0.25f
    const val PLATING_REGEN_DECAY_END = 0.75f
    const val PLATING_REGEN_SOFT_FLUX_PER_POINT = 2.0f
    const val PLATING_BASE_ARMOR_FRACTION = 0.05f

    const val CONDENSED_DAMAGE_MULT = 0.80f
    const val CONDENSED_REGEN_MULT = 1.0f
    const val CONDENSED_FLUX_DISSIPATION_BONUS = 40f
    const val PRECIPITATE_DAMAGE_MULT = 1.0f
    const val PRECIPITATE_REGEN_MULT = 0.50f
    const val PRECIPITATE_FLUX_REDUCTION = 0.40f
    const val PRECIPITATE_ROF_BONUS = 20f
    const val PRECIPITATE_MOBILITY_BONUS = 25f
    const val LATTICE_STATE_LOCK_SECONDS = 2.0f

    fun platingRegenFluxFactor(fluxLevel: Float): Float {
        val f = fluxLevel.coerceIn(0f, 1f)
        if (f <= PLATING_REGEN_DECAY_START) return 1.0f
        if (f >= PLATING_REGEN_DECAY_END) return 0.25f
        val t = (f - PLATING_REGEN_DECAY_START) / (PLATING_REGEN_DECAY_END - PLATING_REGEN_DECAY_START)
        return 1.0f - t * 0.75f
    }

    fun platingBleedAbsorptionRatio(platingRatio: Float): Float {
        val r = platingRatio.coerceIn(0f, 1f)
        if (r >= PLATING_BLEED_THRESHOLD) return 1.0f
        if (r <= 0f) return 0f
        return (r / PLATING_BLEED_THRESHOLD).coerceIn(0f, 1f)
    }

    fun resolvePlatingHit(
        incomingDamage: Float,
        damageType: DamageType,
        incomingEmp: Float,
        currentPlating: Float,
        maxPlating: Float,
        baseAbsorbEff: Float,
        fragAbsorbEff: Float,
        empAbsorbEff: Float,
        conversionEff: Float,
        stanceDamageMult: Float,
        platingArmorValue: Float = 0f,
        hitStrength: Float? = null,
        effectiveArmorMult: Float = 1f,
        maxArmorDamageReduction: Float = 0.85f,
        damageTakenMult: Float = 1f,
    ): PlatingHitResult {
        if (currentPlating <= 0f || maxPlating <= 0f) {
            return PlatingHitResult(0f, 0f, 1f, 1f, 0f)
        }
        val ratio = (currentPlating / maxPlating).coerceIn(0f, 1f)
        val absorbFrac = platingBleedAbsorptionRatio(ratio)
        if (absorbFrac <= 0f) {
            return PlatingHitResult(0f, 0f, 1f, 1f, 0f)
        }

        val typeEff = if (damageType == DamageType.FRAGMENTATION) fragAbsorbEff else baseAbsorbEff
        val safeDamage = incomingDamage.coerceAtLeast(0f)
        val safeEmp = incomingEmp.coerceAtLeast(0f)
        val safeTakenMult = if (damageTakenMult.isFinite()) damageTakenMult.coerceAtLeast(0f) else 1f

        val armorScale = if (platingArmorValue > 0f && safeDamage > 0f) {
            val effectiveHit = hitStrength ?: ASTDArmorDamageReduction.hitStrength(damageType, safeDamage, isBeam = false)
            ASTDArmorDamageReduction.compute(
                damageAmount = safeDamage,
                hitStrength = effectiveHit,
                armorValue = platingArmorValue,
                minArmorValue = platingArmorValue,
                effectiveArmorMult = effectiveArmorMult,
                maxArmorDamageReduction = maxArmorDamageReduction,
            ).damageMultiplier
        } else {
            1f
        }

        val targetAbsorbDmg = safeDamage * absorbFrac
        val platingNeedForDmg = targetAbsorbDmg * typeEff * stanceDamageMult * armorScale * safeTakenMult
        val targetAbsorbEmp = safeEmp * absorbFrac
        val platingNeedForEmp = targetAbsorbEmp * empAbsorbEff * stanceDamageMult
        val totalNeed = platingNeedForDmg + platingNeedForEmp

        if (totalNeed <= 0f) {
            val pass = (1f - absorbFrac).coerceIn(0f, 1f)
            return PlatingHitResult(0f, 0f, pass, pass, 0f)
        }

        val consumed = min(currentPlating, totalNeed)
        val fulfillment = (consumed / totalNeed).coerceIn(0f, 1f)
        val effectiveAbsorbFrac = (absorbFrac * fulfillment).coerceIn(0f, 1f)
        val passThrough = (1f - effectiveAbsorbFrac).coerceIn(0f, 1f)

        return PlatingHitResult(
            platingConsumed = consumed,
            hardFluxAdded = consumed * conversionEff.coerceAtLeast(0f),
            hullPassThroughRatio = passThrough,
            empPassThroughRatio = passThrough,
            absorbedDamage = safeDamage * effectiveAbsorbFrac,
        )
    }

    fun resolveTrueDamageGuard(
        protectedValue: Float,
        currentValue: Float,
        currentPlating: Float,
        maxPlating: Float,
        baseAbsorbEff: Float,
        conversionEff: Float,
        stanceDamageMult: Float,
    ): TrueDamageGuardResult {
        val drop = protectedValue - currentValue
        if (drop <= 0.01f || currentPlating <= 0f || maxPlating <= 0f) {
            return TrueDamageGuardResult(0f, 0f, 0f)
        }
        val absorbFrac = platingBleedAbsorptionRatio(currentPlating / maxPlating)
        if (absorbFrac <= 0f) return TrueDamageGuardResult(0f, 0f, 0f)

        val desiredRestore = drop * absorbFrac
        val needPlating = desiredRestore * baseAbsorbEff.coerceAtLeast(0.05f) * stanceDamageMult.coerceAtLeast(0.1f)
        val consumed = min(currentPlating, needPlating)
        val actualRestore = if (needPlating > 0f) desiredRestore * (consumed / needPlating) else 0f
        return TrueDamageGuardResult(
            restoreAmount = actualRestore,
            platingConsumed = consumed,
            hardFluxAdded = consumed * conversionEff.coerceAtLeast(0f),
        )
    }

    fun advanceLatticeShiftLock(
        state: LatticeShiftLockState,
        phase: LatticeShiftPhase,
        isOverloadedOrVenting: Boolean,
        dt: Float,
    ): LatticeShiftLockStep {
        val safeDt = dt.coerceAtLeast(0f)
        if (!state.initialized) {
            state.initialized = true
            state.lastPhase = phase
            state.lockRemaining = 0f
            return LatticeShiftLockStep(blockToggle = false, blockActiveVent = false, lockRemaining = 0f)
        }

        val enteredPrecipitate = phase == LatticeShiftPhase.ACTIVE && state.lastPhase != LatticeShiftPhase.ACTIVE
        val returnedToCondensed = (phase == LatticeShiftPhase.COOLDOWN || phase == LatticeShiftPhase.IDLE) &&
            (state.lastPhase == LatticeShiftPhase.OUT || state.lastPhase == LatticeShiftPhase.ACTIVE || state.lastPhase == LatticeShiftPhase.IN)

        if (enteredPrecipitate || returnedToCondensed) {
            state.lockRemaining = LATTICE_STATE_LOCK_SECONDS
        } else if (state.lockRemaining > 0f && phase != LatticeShiftPhase.IN && phase != LatticeShiftPhase.OUT) {
            state.lockRemaining = (state.lockRemaining - safeDt).coerceAtLeast(0f)
        }
        state.lastPhase = phase

        if (isOverloadedOrVenting) {
            if (phase == LatticeShiftPhase.ACTIVE || phase == LatticeShiftPhase.IN) {
                state.lockRemaining = 0f
            }
            return LatticeShiftLockStep(
                blockToggle = false,
                blockActiveVent = false,
                lockRemaining = state.lockRemaining,
            )
        }

        val inTransition = phase == LatticeShiftPhase.IN || phase == LatticeShiftPhase.OUT
        val locked = inTransition || state.lockRemaining > 0f
        return LatticeShiftLockStep(
            blockToggle = locked,
            blockActiveVent = locked,
            lockRemaining = state.lockRemaining,
        )
    }

    fun latticeShiftAiDecision(
        currentlyPrecipitate: Boolean,
        platingRatio: Float,
        fluxLevel: Float,
        recentPlatingDropRatio: Float,
        hasEngagedTarget: Boolean,
        isVentingOrOverloaded: Boolean,
        holdTimerRemaining: Float,
    ): Boolean {
        if (isVentingOrOverloaded) return false
        if (currentlyPrecipitate) {
            val emergency = platingRatio < 0.25f || fluxLevel > 0.82f || recentPlatingDropRatio > 0.22f
            if (emergency) return false
            if (holdTimerRemaining > 0f) return true
            return platingRatio >= 0.35f && fluxLevel <= 0.75f && hasEngagedTarget
        }
        if (holdTimerRemaining > 0f) return false
        return hasEngagedTarget && platingRatio >= 0.55f && fluxLevel <= 0.65f && recentPlatingDropRatio < 0.12f
    }

    fun negentropyGazeTimeMults(
        baseSelfBonus: Float,
        extraSelfPerStack: Float,
        extraEnemySlowPerStack: Float,
        totalEnemyEntropyStacksInField: Int,
        targetEntropyStacks: Int,
        effectLevel: Float,
    ): NegentropyGazeTimeResult {
        val lvl = effectLevel.coerceIn(0f, 1f)
        val selfBonus = (baseSelfBonus + totalEnemyEntropyStacksInField.coerceAtLeast(0) * extraSelfPerStack) * lvl
        val slowFrac = (targetEntropyStacks.coerceAtLeast(0) * extraEnemySlowPerStack * lvl).coerceIn(0f, 0.75f)
        return NegentropyGazeTimeResult(
            selfTimeMult = 1f + max(0f, selfBonus),
            targetTimeMult = (1f - slowFrac).coerceAtLeast(0.25f),
        )
    }

    fun supercoolingSuppressionStats(
        generalBonus: Float,
        rangeBonus: Float,
        mobilityPenalty: Float,
        effectLevel: Float,
    ): SupercoolingSuppressionValues {
        val lvl = effectLevel.coerceIn(0f, 1f)
        val clampedPenalty = mobilityPenalty.coerceIn(0f, 0.95f)
        return SupercoolingSuppressionValues(
            mobilityMult = (1f - clampedPenalty * lvl).coerceAtLeast(0.05f),
            generalBonusPercent = max(0f, generalBonus) * 100f * lvl,
            rangeBonusPercent = max(0f, rangeBonus) * 100f * lvl,
        )
    }

    fun advanceLargeWeaponExtraFlux(
        state: LargeWeaponFluxTrackerState,
        isBeam: Boolean,
        isBurstBeam: Boolean,
        isFiring: Boolean,
        isInBurst: Boolean,
        isInterruptibleBurst: Boolean,
        chargeLevel: Float,
        cooldownRemaining: Float,
        burstRemaining: Float,
        fluxCostToFire: Float,
        beamFluxPerSecond: Float,
        extraFluxRatio: Float,
        dt: Float,
    ): Float {
        if (dt <= 0f || extraFluxRatio <= 0f) {
            state.prevCooldown = cooldownRemaining
            state.prevBurstRemaining = burstRemaining
            return 0f
        }

        if (isBeam) {
            val active = if (isBurstBeam) {
                isFiring && cooldownRemaining <= 0.001f && chargeLevel > 0.01f
            } else {
                isFiring && chargeLevel > 0.01f
            }
            state.firedThisCycle = active
            state.awaitingFirstCooldownJump = false
            state.prevCooldown = cooldownRemaining
            state.prevBurstRemaining = burstRemaining
            val scale = chargeLevel.coerceIn(0f, 1f)
            return if (active && beamFluxPerSecond > 0f) beamFluxPerSecond * extraFluxRatio * scale * dt else 0f
        }

        // 不可中断连发武器的 weapon.fluxCostToFire 已包含整轮 burstSize 总辐能，每轮仅结算一次；
        // 可中断连发武器的 weapon.fluxCostToFire 为单发辐能，需在后续单发冷却跃升时逐发结算。
        var extraFlux = 0f
        val cooldownJumped = cooldownRemaining > state.prevCooldown + 0.005f
        val burstJumped = isInterruptibleBurst && burstRemaining > state.prevBurstRemaining + 0.005f
        val reachedFullCharge = isFiring && chargeLevel >= 0.999f

        if (!state.firedThisCycle) {
            if (reachedFullCharge || cooldownJumped || burstJumped) {
                if (fluxCostToFire > 0f) {
                    extraFlux = fluxCostToFire * extraFluxRatio
                }
                state.firedThisCycle = true
                state.awaitingFirstCooldownJump = isInterruptibleBurst && reachedFullCharge && !cooldownJumped
            }
        } else if (isInterruptibleBurst && cooldownJumped) {
            if (state.awaitingFirstCooldownJump) {
                state.awaitingFirstCooldownJump = false
            } else if (fluxCostToFire > 0f) {
                extraFlux = fluxCostToFire * extraFluxRatio
            }
        }

        if (!isInBurst && chargeLevel < 0.95f && !cooldownJumped && !burstJumped) {
            state.firedThisCycle = false
            state.awaitingFirstCooldownJump = false
        }
        state.prevCooldown = cooldownRemaining
        state.prevBurstRemaining = burstRemaining
        return extraFlux
    }
}

object CrystalShipVisualBridge {

    fun deriveLayerPaths(ship: ShipAPI): CrystalShipLayerPaths? {
        val base = ship.hullSpec?.spriteName ?: return null
        if (!base.endsWith(".png")) return null
        val prefix = base.removeSuffix(".png")
        return CrystalShipLayerPaths(
            baseSpritePath = base,
            glowSpritePath = "${prefix}_glow.png",
            crystalSpritePath = "${prefix}_crystal.png",
        )
    }

    fun ensureTracked(engine: CombatEngineAPI, ship: ShipAPI): CrystalShipVisualState =
        CrystalShipRenderer.registerShip(engine, ship, deriveLayerPaths(ship))
}

class CrystalShipDecoEffect : EveryFrameWeaponEffectPlugin {

    override fun advance(amount: Float, engine: CombatEngineAPI, weapon: WeaponAPI) {
        ShipGlowRenderer.suppressVanillaWeaponSprites(weapon)
        weapon.animation?.alphaMult = 0f

        val ship = weapon.ship ?: return
        if (ship.isHulk || !ship.isAlive) return
        val state = CrystalShipVisualBridge.ensureTracked(engine, ship)

        if (!engine.isPaused) {
            val now = engine.getTotalElapsedTime(false)
            val lastScan = ship.customData[LAST_PULSE_SCAN_KEY] as? Float ?: -1f
            if (now != lastScan) {
                ship.setCustomData(LAST_PULSE_SCAN_KEY, now)
                for (w in ship.allWeapons) {
                    if (w.isDecorative) continue
                    if (w.isFiring) {
                        state.triggerWeaponPulse(0.55f)
                        break
                    }
                }
            }
        }
    }

    companion object {
        private const val LAST_PULSE_SCAN_KEY = "astd_crystal_deco_last_pulse_scan"
    }
}
