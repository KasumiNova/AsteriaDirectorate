package cn.kasuminova.astd.combat.hullmods.crystal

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

    const val HULLMOD_CELESTIAL = "astd_hy_celestial_crystal"
    const val HULLMOD_HETERO_PLATING = "astd_hy_hetero_plating"
    const val HULLMOD_HEX_FLUX_NETWORK = "astd_hy_hex_flux_network"
    const val HULLMOD_SHARD_FIELD = "astd_hy_shard_field"

    const val SYSTEM_LATTICE_SHIFT = "astd_crystal_lattice_shift"
    const val SYSTEM_NEGENTROPY_GAZE = "astd_crystal_negentropy_gaze"

    const val DATA_STANCE_DAMAGE_MULT = "astd_crystal_plating_stance_dmg_mult"
    const val DATA_STANCE_REGEN_MULT = "astd_crystal_plating_stance_regen_mult"
    const val DATA_PLATING_MAX_MULT = "astd_crystal_plating_max_mult"
    const val DATA_PLATING_ARMOR_FRACTION = "astd_crystal_plating_armor_fraction"
    const val DATA_FORCE_CONDENSED_FLAG = "astd_crystal_force_condensed"

    const val AI_CORE_ID_PREFIX = "astd_hy_core_"
}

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

object CrystalShipMath {

    const val PLATING_BLEED_THRESHOLD = 0.15f
    const val PLATING_REGEN_DECAY_START = 0.25f
    const val PLATING_REGEN_DECAY_END = 0.75f
    const val PLATING_REGEN_SOFT_FLUX_PER_POINT = 2.0f
    const val OVERLOAD_CONVERT_MIN_FLUX_LEVEL = 0.50f

    const val CONDENSED_DAMAGE_MULT = 0.80f
    const val CONDENSED_REGEN_MULT = 1.50f
    const val PRECIPITATE_DAMAGE_MULT = 1.25f
    const val PRECIPITATE_REGEN_MULT = 0.0f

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

        // 配置了等效护甲比例时，按护甲公式缩放镀层承伤
        val armorScale = if (platingArmorValue > 0f && safeDamage > 0f) {
            val hitStrength = when (damageType) {
                DamageType.HIGH_EXPLOSIVE -> safeDamage * 2f
                DamageType.KINETIC -> safeDamage * 0.5f
                DamageType.FRAGMENTATION -> safeDamage * 0.25f
                else -> safeDamage
            }
            (hitStrength / (hitStrength + platingArmorValue)).coerceIn(0.15f, 1f)
        } else {
            1f
        }

        val targetAbsorbDmg = safeDamage * absorbFrac
        val platingNeedForDmg = targetAbsorbDmg * typeEff * stanceDamageMult * armorScale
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
        val sprite = weapon.sprite
        if (sprite != null) {
            ShipGlowRenderer.suppressVanillaSprite(sprite)
        }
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
