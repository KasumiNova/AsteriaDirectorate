package cn.kasuminova.astd.combat.hullmods.crystal

import cn.kasuminova.astd.combat.hullmods.arc.ASTDArmorDamageReduction
import cn.kasuminova.astd.renderer.crystal.CrystalShipLayerPaths
import cn.kasuminova.astd.renderer.crystal.CrystalShipRenderer
import cn.kasuminova.astd.renderer.crystal.CrystalShipVisualState
import cn.kasuminova.astd.renderer.effect.system.ShipGlowRenderer
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.DamageType
import com.fs.starfarer.api.combat.DamagingProjectileAPI
import com.fs.starfarer.api.combat.EveryFrameWeaponEffectPlugin
import com.fs.starfarer.api.combat.MutableStat
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.WeaponAPI
import com.fs.starfarer.api.loading.ProjectileSpawnType
import com.fs.starfarer.api.util.Misc
import org.lwjgl.util.vector.Vector2f
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

object CrystalShipIds {
    const val DESIGN_TYPE = "寒曜晶群"

    const val HULL_LENGCI = "astd_hy_101"
    const val HULL_LUANJING = "astd_hy_102"
    const val HULL_ZHEJING = "astd_hy_103"
    const val HULL_PRISM_EMITTER = "astd_hy_prism_emitter"

    const val HULLMOD_CELESTIAL = "astd_hy_celestial_crystal"
    const val HULLMOD_HETERO_PLATING = "astd_hy_hetero_plating"
    const val HULLMOD_HEX_FLUX_NETWORK = "astd_hy_hex_flux_network"
    const val HULLMOD_SHARD_FIELD = "astd_hy_shard_field"
    const val HULLMOD_SUPERCONDUCTING_VEIN = "astd_hy_superconducting_vein"
    const val HULLMOD_TOTAL_REFLECTION = "astd_hy_total_reflection"

    const val SYSTEM_LATTICE_SHIFT = "astd_crystal_lattice_shift"
    const val SYSTEM_NEGENTROPY_GAZE = "astd_crystal_negentropy_gaze"
    const val SYSTEM_SUPERCOOLING_SUPPRESSION = "astd_crystal_supercooling_suppression"
    const val SYSTEM_PRISM_REFRACTION = "astd_crystal_prism_refraction"

    const val DATA_STANCE_DAMAGE_MULT = "astd_crystal_plating_stance_dmg_mult"
    const val DATA_STANCE_REGEN_MULT = "astd_crystal_plating_stance_regen_mult"
    const val DATA_PLATING_MAX_MULT = "astd_crystal_plating_max_mult"
    const val DATA_PLATING_ARMOR_FRACTION = "astd_crystal_plating_armor_fraction"
    const val DATA_PLATING_REGEN_PAUSED = "astd_crystal_plating_regen_paused"
    const val DATA_FORCE_CONDENSED_FLAG = "astd_crystal_force_condensed"
    const val DATA_LATTICE_LOCK_REMAINING = "astd_crystal_lattice_lock_remaining"
    const val DATA_PRISM_REFRACTION_SCANNED = "astd_crystal_prism_refraction_scanned"
    const val MOD_PLATING_EMP_GUARD = "astd_crystal_hetero_plating_emp_guard"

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

data class Vec2f(
    val x: Float,
    val y: Float,
)

data class ReflectionCandidate(
    val x: Float,
    val y: Float,
    val isFighter: Boolean,
    val obstructedBySelf: Boolean = false,
)

data class ReflectionSelection(
    val dirX: Float,
    val dirY: Float,
    val targetIndex: Int,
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
        empDamageTakenMult: Float = 1f,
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
        val safeEmpTakenMult = if (empDamageTakenMult.isFinite()) empDamageTakenMult.coerceAtLeast(0f) else 1f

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
        val platingNeedForEmp = targetAbsorbEmp * empAbsorbEff * stanceDamageMult * safeEmpTakenMult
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

    const val LATTICE_PHASE_SINGLE_DAMAGE_THRESHOLD = 450f
    const val LATTICE_PHASE_TOTAL_DAMAGE_THRESHOLD = 750f
    const val LATTICE_PHASE_PLATING_DROP_THRESHOLD = 0.18f
    const val LATTICE_PHASE_LOW_PLATING_THRESHOLD = 0.20f
    const val LATTICE_PHASE_LOW_PLATING_DROP_THRESHOLD = 0.06f

    const val REFLECTION_MIN_OUTWARD_DOT = 0.15f
    const val REFLECTION_MIRROR_MIN_OUTWARD_DOT = 0.25f

    fun isProjectileImminentThreat(
        shipX: Float,
        shipY: Float,
        collisionRadius: Float,
        projX: Float,
        projY: Float,
        velX: Float,
        velY: Float,
        maxTtcSeconds: Float,
    ): Boolean {
        if (!collisionRadius.isFinite() || !maxTtcSeconds.isFinite() || maxTtcSeconds <= 0f) return false
        val speedSq = velX * velX + velY * velY
        if (!speedSq.isFinite() || speedSq <= 1f) return false
        val rx = shipX - projX
        val ry = shipY - projY
        val safeRadius = collisionRadius.coerceAtLeast(16f) * 1.15f
        val distSq = rx * rx + ry * ry
        if (distSq <= safeRadius * safeRadius) return true

        val dot = rx * velX + ry * velY
        if (dot <= 0f) return false
        val tClosest = (dot / speedSq).coerceAtMost(maxTtcSeconds)
        val cx = projX + velX * tClosest - shipX
        val cy = projY + velY * tClosest - shipY
        return cx * cx + cy * cy <= safeRadius * safeRadius
    }

    fun shouldTriggerLatticePhase(
        imminentSingleMaxDamage: Float,
        imminentTotalDamage: Float,
        recentPlatingDropRatio: Float,
        currentPlatingRatio: Float,
        isOverloadedOrVenting: Boolean,
    ): Boolean {
        if (isOverloadedOrVenting) return false
        val safeSingle = if (imminentSingleMaxDamage.isFinite()) imminentSingleMaxDamage else 0f
        val safeTotal = if (imminentTotalDamage.isFinite()) imminentTotalDamage else 0f
        val safeDrop = if (recentPlatingDropRatio.isFinite()) recentPlatingDropRatio.coerceIn(0f, 1f) else 0f
        val safeRatio = if (currentPlatingRatio.isFinite()) currentPlatingRatio.coerceIn(0f, 1f) else 1f
        if (safeSingle >= LATTICE_PHASE_SINGLE_DAMAGE_THRESHOLD) return true
        if (safeTotal >= LATTICE_PHASE_TOTAL_DAMAGE_THRESHOLD) return true
        if (safeDrop >= LATTICE_PHASE_PLATING_DROP_THRESHOLD) return true
        return safeRatio < LATTICE_PHASE_LOW_PLATING_THRESHOLD && safeDrop >= LATTICE_PHASE_LOW_PLATING_DROP_THRESHOLD
    }

    fun computeOutwardNormal(
        shipX: Float,
        shipY: Float,
        hitX: Float,
        hitY: Float,
        segAx: Float? = null,
        segAy: Float? = null,
        segBx: Float? = null,
        segBy: Float? = null,
    ): Vec2f {
        val outX = hitX - shipX
        val outY = hitY - shipY
        val outLen = hypot(outX.toDouble(), outY.toDouble()).toFloat()
        val fallback = if (outLen > 1e-4f) Vec2f(outX / outLen, outY / outLen) else Vec2f(1f, 0f)

        if (segAx == null || segAy == null || segBx == null || segBy == null) {
            return fallback
        }
        val ex = segBx - segAx
        val ey = segBy - segAy
        val eLen = hypot(ex.toDouble(), ey.toDouble()).toFloat()
        if (!eLen.isFinite() || eLen <= 1e-4f) return fallback

        var nx = -ey / eLen
        var ny = ex / eLen
        val dot = nx * fallback.x + ny * fallback.y
        if (dot < 0f) {
            nx = -nx
            ny = -ny
        } else if (dot < 0.05f && outLen > 1e-4f) {
            return fallback
        }
        return Vec2f(nx, ny)
    }

    fun isValidReflectionDirection(
        outwardNormalX: Float,
        outwardNormalY: Float,
        dirX: Float,
        dirY: Float,
        minDot: Float = REFLECTION_MIN_OUTWARD_DOT,
    ): Boolean {
        val nLen = hypot(outwardNormalX.toDouble(), outwardNormalY.toDouble()).toFloat()
        val dLen = hypot(dirX.toDouble(), dirY.toDouble()).toFloat()
        if (!nLen.isFinite() || !dLen.isFinite() || nLen <= 1e-4f || dLen <= 1e-4f) return false
        val dot = (outwardNormalX * dirX + outwardNormalY * dirY) / (nLen * dLen)
        return dot >= minDot
    }

    fun computeMirrorReflectionDir(
        inVelX: Float,
        inVelY: Float,
        outwardNormalX: Float,
        outwardNormalY: Float,
    ): Vec2f {
        val nLen = hypot(outwardNormalX.toDouble(), outwardNormalY.toDouble()).toFloat()
        val nx = if (nLen > 1e-4f) outwardNormalX / nLen else 1f
        val ny = if (nLen > 1e-4f) outwardNormalY / nLen else 0f

        val vLen = hypot(inVelX.toDouble(), inVelY.toDouble()).toFloat()
        if (!vLen.isFinite() || vLen <= 1e-4f) return Vec2f(nx, ny)
        val dx = inVelX / vLen
        val dy = inVelY / vLen
        val vn = dx * nx + dy * ny
        // 若入射方向未指向表面内部，直接沿法线方向折返，避免继续穿入舰体
        val rx: Float
        val ry: Float
        if (vn >= -0.05f) {
            rx = nx
            ry = ny
        } else {
            rx = dx - 2f * vn * nx
            ry = dy - 2f * vn * ny
        }
        val rLen = hypot(rx.toDouble(), ry.toDouble()).toFloat()
        if (!rLen.isFinite() || rLen <= 1e-4f) return Vec2f(nx, ny)
        val ux = rx / rLen
        val uy = ry / rLen
        val outDot = ux * nx + uy * ny
        if (outDot < REFLECTION_MIRROR_MIN_OUTWARD_DOT) {
            val blendX = ux + nx * (REFLECTION_MIRROR_MIN_OUTWARD_DOT - outDot + 0.25f)
            val blendY = uy + ny * (REFLECTION_MIRROR_MIN_OUTWARD_DOT - outDot + 0.25f)
            val bLen = hypot(blendX.toDouble(), blendY.toDouble()).toFloat()
            return if (bLen > 1e-4f) Vec2f(blendX / bLen, blendY / bLen) else Vec2f(nx, ny)
        }
        return Vec2f(ux, uy)
    }

    fun selectReflectionDirection(
        hitX: Float,
        hitY: Float,
        outwardNormalX: Float,
        outwardNormalY: Float,
        inVelX: Float,
        inVelY: Float,
        candidates: List<ReflectionCandidate>,
    ): ReflectionSelection {
        var bestIndex = -1
        var bestIsFighter = true
        var bestDistSq = Float.MAX_VALUE
        var bestDirX = 0f
        var bestDirY = 0f

        for (i in candidates.indices) {
            val c = candidates[i]
            if (c.obstructedBySelf) continue
            val dx = c.x - hitX
            val dy = c.y - hitY
            val distSq = dx * dx + dy * dy
            if (!distSq.isFinite() || distSq <= 1f) continue
            if (!isValidReflectionDirection(outwardNormalX, outwardNormalY, dx, dy)) continue

            val betterPriority = bestIndex < 0 || (!c.isFighter && bestIsFighter)
            val samePriorityCloser = (c.isFighter == bestIsFighter) && distSq < bestDistSq
            if (betterPriority || samePriorityCloser) {
                val invLen = 1f / sqrt(distSq)
                bestIndex = i
                bestIsFighter = c.isFighter
                bestDistSq = distSq
                bestDirX = dx * invLen
                bestDirY = dy * invLen
            }
        }

        if (bestIndex >= 0) {
            return ReflectionSelection(bestDirX, bestDirY, bestIndex)
        }
        val mirror = computeMirrorReflectionDir(inVelX, inVelY, outwardNormalX, outwardNormalY)
        return ReflectionSelection(mirror.x, mirror.y, -1)
    }

    fun computePrismPortalPositions(
        shipX: Float,
        shipY: Float,
        shipRadius: Float,
        targetX: Float,
        targetY: Float,
        targetRadius: Float,
        count: Int = 3,
        jitterSamples: FloatArray = floatArrayOf(0f, 0f, 0f),
    ): List<Vec2f> {
        if (count <= 0) return emptyList()
        val dx = targetX - shipX
        val dy = targetY - shipY
        val rawDist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        val baseAngle = if (rawDist > 1e-3f) kotlin.math.atan2(dy.toDouble(), dx.toDouble()) else 0.0
        val safeTargetR = targetRadius.coerceAtLeast(30f)
        val minRadius = max(shipRadius.coerceAtLeast(40f) + 120f, safeTargetR + 170f)
        val fixedRadius = max(rawDist, minRadius)

        val clearanceChord = max(safeTargetR + 145f, 165f)
        val minPortalSepRad = max(0.18, (115.0 / fixedRadius).coerceAtMost(0.42))
        val innerMinRad = max(
            kotlin.math.asin((clearanceChord / (2f * fixedRadius)).coerceIn(0.08f, 0.78f)).toDouble() * 2.0,
            minPortalSepRad,
        )
        val innerMaxRad = (innerMinRad + minPortalSepRad * 0.65).coerceAtMost(Math.PI * 0.48)
        val outerMinRad = (innerMaxRad + minPortalSepRad).coerceAtMost(Math.PI * 0.72)
        val outerMaxRad = (outerMinRad + minPortalSepRad * 0.55).coerceAtMost(Math.PI * 0.85)

        val slots = ArrayList<Vec2f>(count)
        for (i in 0 until count) {
            val jitter = if (i < jitterSamples.size && jitterSamples[i].isFinite()) {
                jitterSamples[i].coerceIn(-1f, 1f)
            } else {
                0f
            }
            val u = (jitter + 1f) * 0.5
            val angleOffset = when {
                count == 1 -> jitter * 0.25
                count == 3 -> when (i) {
                    0 -> -(innerMinRad + (innerMaxRad - innerMinRad) * u)
                    1 -> innerMinRad + (innerMaxRad - innerMinRad) * u
                    else -> {
                        val side = if (jitter >= 0f) 1.0 else -1.0
                        val outerU = kotlin.math.abs(jitter).toDouble()
                        side * (outerMinRad + (outerMaxRad - outerMinRad) * outerU)
                    }
                }
                else -> {
                    val totalSpan = max(outerMaxRad, minPortalSepRad * (count - 1) * 0.55).coerceAtMost(Math.PI * 0.85)
                    val step = if (count > 1) (2.0 * totalSpan) / (count - 1) else 0.0
                    val base = -totalSpan + i * step
                    base + jitter * (step * 0.18)
                }
            }
            val angle = baseAngle + angleOffset
            slots += Vec2f(
                shipX + (cos(angle) * fixedRadius).toFloat(),
                shipY + (sin(angle) * fixedRadius).toFloat(),
            )
        }
        return slots
    }

    fun prismReplicaDamage(baseDamage: Float, damageRatio: Float): Float {
        if (!baseDamage.isFinite() || !damageRatio.isFinite()) return 0f
        return (baseDamage * damageRatio).coerceAtLeast(0f)
    }

    fun prismReplicaFlux(baseFlux: Float, fluxRatio: Float): Float {
        if (!baseFlux.isFinite() || !fluxRatio.isFinite()) return 0f
        return (baseFlux * fluxRatio).coerceAtLeast(0f)
    }

    const val MAX_PURE_EMP_EFFECTIVE_MULT = 5.0f

    // 只读计算剔除指定 multMod 后的 MutableStat 有效值，避免镀层 EMP 拦截探针被外部削抗逻辑误当成舰体自身抗性。
    fun effectiveStatExcludingMult(stat: MutableStat, excludedMultId: String): Float {
        if (stat.getMultStatMod(excludedMultId) == null) {
            return stat.modifiedValue
        }
        val base = stat.baseValue
        var flatSum = 0f
        for (mod in stat.flatMods.values) {
            flatSum += mod.value
        }
        var percentSum = 0f
        for (mod in stat.percentMods.values) {
            percentSum += mod.value
        }
        var multProduct = 1f
        for ((key, mod) in stat.multMods) {
            if (key != excludedMultId) {
                multProduct *= mod.value
            }
        }
        val effective = (base + base * percentSum / 100f + flatSum) * multProduct
        return if (effective.isFinite()) effective.coerceAtLeast(0f) else 0f
    }

    // 通过引擎最终生效的 totalEmpMult 反推原始基础 EMP，再乘以剔除探针后的真实承伤倍率，防止外部修饰放大导致镀层瞬间蒸发。
    fun resolvePureEmpPlatingInput(
        appliedEmp: Float,
        totalEmpMult: Float,
        realEmpMultWithoutProbe: Float,
        maxRealEmpMult: Float = MAX_PURE_EMP_EFFECTIVE_MULT,
    ): Float {
        if (!appliedEmp.isFinite() || appliedEmp <= 0f) return 0f
        if (!totalEmpMult.isFinite() || totalEmpMult <= 0f) return 0f
        val safeReal = if (realEmpMultWithoutProbe.isFinite()) {
            realEmpMultWithoutProbe.coerceIn(0f, maxRealEmpMult.coerceAtLeast(0f))
        } else {
            1f
        }
        val baseEmp = (appliedEmp / totalEmpMult).coerceAtLeast(0f)
        val effective = baseEmp * safeReal
        return if (effective.isFinite()) effective.coerceAtLeast(0f) else 0f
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

object CrystalProjectileMotion {

    // BALLISTIC_AS_BEAM (MovingRay) 的 velocity 字段不承载真实弹道速度，需由朝向与 moveSpeed 重建。
    fun resolveVelocity(proj: DamagingProjectileAPI): Vector2f {
        if (proj.spawnType == ProjectileSpawnType.BALLISTIC_AS_BEAM) {
            val speed = proj.moveSpeed.coerceAtLeast(0f)
            val dir = Misc.getUnitVectorAtDegreeAngle(proj.facing)
            return Vector2f(dir.x * speed, dir.y * speed)
        }
        val vel = proj.velocity
        if (vel.lengthSquared() > 1f) return vel
        val speed = proj.moveSpeed.coerceAtLeast(0f)
        val dir = Misc.getUnitVectorAtDegreeAngle(proj.facing)
        return Vector2f(dir.x * speed, dir.y * speed)
    }
}

class CrystalShipDecoEffect : EveryFrameWeaponEffectPlugin {

    override fun advance(amount: Float, engine: CombatEngineAPI, weapon: WeaponAPI) {
        if (!ShipGlowRenderer.isActiveCombatShip(engine, weapon.ship)) {
            ShipGlowRenderer.suppressBarrelForUiPreview(weapon)
            return
        }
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
