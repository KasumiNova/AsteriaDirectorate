package cn.kasuminova.astd.combat.hullmods.crystal

import cn.kasuminova.astd.api.difficulty.ScalingEntry
import cn.kasuminova.astd.combat.hullmods.base.signedPercentOf
import cn.kasuminova.astd.impl.difficulty.DifficultyTuningImpl
import cn.kasuminova.astd.ui.dsl.HullmodThemes
import cn.kasuminova.astd.ui.dsl.HullmodTone
import cn.kasuminova.astd.ui.dsl.hl
import cn.kasuminova.astd.ui.dsl.hullmodCard
import cn.kasuminova.astd.ui.dsl.v
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.BaseHullMod
import com.fs.starfarer.api.combat.BeamAPI
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.CombatEntityAPI
import com.fs.starfarer.api.combat.DamageAPI
import com.fs.starfarer.api.combat.DamagingProjectileAPI
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.WeaponAPI
import com.fs.starfarer.api.combat.listeners.AdvanceableListener
import com.fs.starfarer.api.combat.listeners.DamageDealtModifier
import com.fs.starfarer.api.loading.BeamWeaponSpecAPI
import com.fs.starfarer.api.ui.TooltipMakerAPI
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import java.util.IdentityHashMap

class CrystalSuperconductingVeinHullMod : BaseHullMod() {

    companion object {
        val DAMAGE_BONUS_RATIO = ScalingEntry(0.25f, 0.50f, 1.25f)
        const val EXTRA_FLUX_RATIO = 0.75f
        private const val MOD_ID = "astd_hy_superconducting_vein"

        private val THEME = HullmodThemes.CRYSTAL

        internal fun isLargeSlotWeapon(weapon: WeaponAPI?): Boolean {
            if (weapon == null || weapon.isDecorative) return false
            val slotSize = weapon.slot?.slotSize ?: weapon.size
            return slotSize == WeaponAPI.WeaponSize.LARGE
        }
    }

    override fun advanceInCombat(ship: ShipAPI, amount: Float) {
        val engine = Global.getCombatEngine() ?: return
        if (ship.isHulk || !ship.isAlive) return
        if (!ship.hasListenerOfClass(SuperconductingVeinListener::class.java)) {
            ship.addListener(SuperconductingVeinListener(ship, engine))
        }
    }

    override fun showInRefitScreenModPickerFor(ship: ShipAPI): Boolean = false

    override fun addPostDescriptionSection(
        tooltip: TooltipMakerAPI,
        hullSize: ShipAPI.HullSize,
        ship: ShipAPI?,
        width: Float,
        isForModSpec: Boolean,
    ) {
        val isPlayer = ship == null || ship.owner == 0
        val damageBonus = DifficultyTuningImpl.valueFor(DAMAGE_BONUS_RATIO, isPlayer)
        val dmgText = signedPercentOf(damageBonus)
        val fluxText = signedPercentOf(EXTRA_FLUX_RATIO)

        tooltip.hullmodCard(width, THEME, spec?.displayName) {
            para("ui.hullmod.crystal_superconducting_vein.desc")
            heading("ui.hullmod.export.section.effect")
            table {
                row(
                    "ui.hullmod.crystal_superconducting_vein.row.damage.label",
                    "ui.hullmod.crystal_superconducting_vein.row.damage.value",
                    HullmodTone.DEFAULT, HullmodTone.POSITIVE,
                    v("pct", dmgText),
                )
                row(
                    "ui.hullmod.crystal_superconducting_vein.row.flux.label",
                    "ui.hullmod.crystal_superconducting_vein.row.flux.value",
                    HullmodTone.DEFAULT, HullmodTone.RED,
                    v("pct", fluxText),
                )
            }
            para(
                "ui.hullmod.crystal_superconducting_vein.line.detail",
                v("dmg", dmgText),
                v("flux", fluxText),
                hl(dmgText, HullmodTone.POSITIVE),
                hl(fluxText, HullmodTone.RED),
            )
            spacer(6f)
            para("ui.hullmod.export.difficulty_note", hl("难度系数", HullmodTone.DEFAULT))
        }
    }

    override fun getBorderColor(): Color = THEME.borderColor

    override fun getNameColor(): Color = THEME.nameColor

    private class SuperconductingVeinListener(
        private val ship: ShipAPI,
        private val engine: CombatEngineAPI,
    ) : DamageDealtModifier, AdvanceableListener {

        private val trackers = IdentityHashMap<WeaponAPI, LargeWeaponFluxTrackerState>()

        override fun modifyDamageDealt(
            param: Any?,
            target: CombatEntityAPI?,
            damage: DamageAPI?,
            point: Vector2f?,
            shieldHit: Boolean,
        ): String? {
            val weapon = when (param) {
                is DamagingProjectileAPI -> param.weapon
                is BeamAPI -> param.weapon
                else -> null
            }
            if (!isLargeSlotWeapon(weapon)) return null
            val dmgBonus = DifficultyTuningImpl.valueFor(DAMAGE_BONUS_RATIO, ship.owner == 0).coerceAtLeast(0f)
            damage?.modifier?.modifyMult(MOD_ID, 1f + dmgBonus)
            return MOD_ID
        }

        override fun advance(amount: Float) {
            if (!engine.isEntityInPlay(ship) || ship.isHulk || !ship.isAlive) {
                trackers.clear()
                ship.removeListener(this)
                return
            }
            if (engine.isPaused || amount <= 0f) return
            val fluxTracker = ship.fluxTracker ?: return
            if (fluxTracker.isOverloadedOrVenting) {
                for (weapon in ship.allWeapons) {
                    if (!isLargeSlotWeapon(weapon)) continue
                    trackers.getOrPut(weapon) { LargeWeaponFluxTrackerState() }
                        .reset(weapon.cooldownRemaining, weapon.burstFireTimeRemaining)
                }
                return
            }

            for (weapon in ship.allWeapons) {
                if (!isLargeSlotWeapon(weapon)) continue
                val state = trackers.getOrPut(weapon) { LargeWeaponFluxTrackerState() }
                if (weapon.isDisabled) {
                    state.reset(weapon.cooldownRemaining, weapon.burstFireTimeRemaining)
                    continue
                }
                val spec = weapon.spec
                val beamFluxPerSec = if (weapon.isBeam) resolveBeamFluxPerSecond(weapon) else 0f
                val extraFlux = CrystalShipMath.advanceLargeWeaponExtraFlux(
                    state = state,
                    isBeam = weapon.isBeam,
                    isBurstBeam = weapon.isBurstBeam,
                    isFiring = weapon.isFiring,
                    isInBurst = weapon.isInBurst,
                    isInterruptibleBurst = spec?.isInterruptibleBurst == true,
                    chargeLevel = weapon.chargeLevel,
                    cooldownRemaining = weapon.cooldownRemaining,
                    burstRemaining = weapon.burstFireTimeRemaining,
                    fluxCostToFire = weapon.fluxCostToFire,
                    beamFluxPerSecond = beamFluxPerSec,
                    extraFluxRatio = EXTRA_FLUX_RATIO,
                    dt = amount,
                )
                if (extraFlux > 0f) {
                    fluxTracker.increaseFlux(extraFlux, false)
                }
            }
        }

        private fun resolveBeamFluxPerSecond(weapon: WeaponAPI): Float {
            if (!weapon.isBurstBeam) {
                return weapon.fluxCostToFire.coerceAtLeast(0f)
            }
            val beamSpec = weapon.spec as? BeamWeaponSpecAPI
            val basePerSec = (beamSpec?.fluxPerSecond?.takeIf { it > 0f }
                ?: beamSpec?.energyPerSecond?.takeIf { it > 0f }
                ?: weapon.derivedStats?.fluxPerSecond
                ?: 0f).coerceAtLeast(0f)
            if (basePerSec <= 0f) return 0f

            val stats = ship.mutableStats
            val typeMult = when (weapon.type) {
                WeaponAPI.WeaponType.BALLISTIC -> stats.ballisticWeaponFluxCostMod.computeEffective(1f)
                WeaponAPI.WeaponType.MISSILE -> stats.missileWeaponFluxCostMod.computeEffective(1f)
                else -> stats.energyWeaponFluxCostMod.computeEffective(1f)
            }
            val beamMult = stats.beamWeaponFluxCostMult.modifiedValue
            return (basePerSec * typeMult * beamMult).coerceAtLeast(0f)
        }
    }
}
