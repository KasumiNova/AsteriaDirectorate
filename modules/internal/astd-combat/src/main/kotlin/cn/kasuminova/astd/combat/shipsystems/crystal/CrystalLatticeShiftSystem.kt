package cn.kasuminova.astd.combat.shipsystems.crystal

import cn.kasuminova.astd.combat.effect.crystal.CrystalPlatingAccess
import cn.kasuminova.astd.combat.hullmods.crystal.CrystalHeteroPlatingHullMod
import cn.kasuminova.astd.combat.hullmods.crystal.CrystalShipIds
import cn.kasuminova.astd.combat.hullmods.crystal.CrystalShipMath
import cn.kasuminova.astd.combat.hullmods.crystal.CrystalShipVisualBridge
import cn.kasuminova.astd.combat.hullmods.crystal.LatticeShiftLockState
import cn.kasuminova.astd.combat.hullmods.crystal.LatticeShiftPhase
import cn.kasuminova.astd.internal.i18n.I18n
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.MutableShipStatsAPI
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.ShipCommand
import com.fs.starfarer.api.combat.ShipSystemAIScript
import com.fs.starfarer.api.combat.ShipSystemAPI
import com.fs.starfarer.api.combat.ShipwideAIFlags
import com.fs.starfarer.api.impl.combat.BaseShipSystemScript
import com.fs.starfarer.api.plugins.ShipSystemStatsScript
import org.lazywizard.lazylib.MathUtils
import org.lwjgl.util.vector.Vector2f
import java.util.Locale

class CrystalLatticeShiftStats : BaseShipSystemScript() {

    private var lastWasPrecipitate: Boolean = false
    private val lockState = LatticeShiftLockState()
    private var lastElapsed: Float = -1f

    override fun apply(
        stats: MutableShipStatsAPI,
        id: String,
        state: ShipSystemStatsScript.State,
        effectLevel: Float,
    ) {
        val ship = stats.entity as? ShipAPI ?: return
        val engine = Global.getCombatEngine() ?: return
        val cloak = ship.phaseCloak
        val tracker = ship.fluxTracker

        val forceCondensed = ship.customData[CrystalShipIds.DATA_FORCE_CONDENSED_FLAG] as? Boolean ?: false
        val isOverloadedOrVenting = tracker.isOverloadedOrVenting
        if (forceCondensed || isOverloadedOrVenting) {
            if (forceCondensed) ship.removeCustomData(CrystalShipIds.DATA_FORCE_CONDENSED_FLAG)
            if (cloak != null && (cloak.isOn || cloak.isActive)) {
                cloak.deactivate()
            }
        }

        val now = engine.getTotalElapsedTime(false)
        val shipDt = if (!engine.isPaused && lastElapsed >= 0f && now > lastElapsed) {
            ((now - lastElapsed) * ship.mutableStats.timeMult.modifiedValue.coerceAtLeast(0.05f)).coerceAtMost(0.25f)
        } else {
            0f
        }
        lastElapsed = now

        val phase = resolvePhase(cloak, state)
        val lockStep = CrystalShipMath.advanceLatticeShiftLock(
            state = lockState,
            phase = phase,
            isOverloadedOrVenting = isOverloadedOrVenting,
            dt = shipDt,
        )
        ship.setCustomData(CrystalShipIds.DATA_LATTICE_LOCK_REMAINING, lockStep.lockRemaining)
        if (lockStep.blockToggle) {
            ship.blockCommandForOneFrame(ShipCommand.TOGGLE_SHIELD_OR_PHASE_CLOAK)
        }
        if (lockStep.blockActiveVent) {
            ship.blockCommandForOneFrame(ShipCommand.VENT_FLUX)
        }

        val blend = when (state) {
            ShipSystemStatsScript.State.IDLE, ShipSystemStatsScript.State.COOLDOWN -> 0f
            else -> effectLevel.coerceIn(0f, 1f)
        }
        val precipitateNow = state == ShipSystemStatsScript.State.IN || state == ShipSystemStatsScript.State.ACTIVE

        val dmgMult = lerp(CrystalShipMath.CONDENSED_DAMAGE_MULT, CrystalShipMath.PRECIPITATE_DAMAGE_MULT, blend)
        val regenMult = lerp(CrystalShipMath.CONDENSED_REGEN_MULT, CrystalShipMath.PRECIPITATE_REGEN_MULT, blend)
        ship.setCustomData(CrystalShipIds.DATA_STANCE_DAMAGE_MULT, dmgMult)
        ship.setCustomData(CrystalShipIds.DATA_STANCE_REGEN_MULT, regenMult)

        val condensedWeight = (1f - blend).coerceIn(0f, 1f)
        if (condensedWeight > 0.001f) {
            stats.fluxDissipation.modifyPercent(id, CrystalShipMath.CONDENSED_FLUX_DISSIPATION_BONUS * condensedWeight)
        } else {
            stats.fluxDissipation.unmodifyPercent(id)
        }

        if (blend > 0.001f) {
            val fluxMult = 1f - CrystalShipMath.PRECIPITATE_FLUX_REDUCTION * blend
            val rofBonus = CrystalShipMath.PRECIPITATE_ROF_BONUS * blend
            val mobBonus = CrystalShipMath.PRECIPITATE_MOBILITY_BONUS * blend
            stats.ballisticWeaponFluxCostMod.modifyMult(id, fluxMult)
            stats.energyWeaponFluxCostMod.modifyMult(id, fluxMult)
            stats.missileWeaponFluxCostMod.modifyMult(id, fluxMult)
            stats.ballisticRoFMult.modifyPercent(id, rofBonus)
            stats.energyRoFMult.modifyPercent(id, rofBonus)
            stats.missileRoFMult.modifyPercent(id, rofBonus)
            stats.maxSpeed.modifyPercent(id, mobBonus)
            stats.acceleration.modifyPercent(id, mobBonus)
            stats.deceleration.modifyPercent(id, mobBonus)
            stats.maxTurnRate.modifyPercent(id, mobBonus)
            stats.turnAcceleration.modifyPercent(id, mobBonus)
        } else {
            unmodifyOffenseStats(stats, id)
        }

        val visual = CrystalShipVisualBridge.ensureTracked(engine, ship)
        visual.stanceBlend = blend
        if (precipitateNow != lastWasPrecipitate) {
            lastWasPrecipitate = precipitateNow
            visual.triggerStanceSweep(toPrecipitate = precipitateNow)
        }

        if (ship == engine.playerShip) {
            val icon = cloak?.specAPI?.iconSpriteName ?: "graphics/icons/hullsys/astd_hy_lattice_shift.png"
            val titleKey = if (blend >= 0.5f) {
                "system.crystal_lattice_shift.precipitate.title"
            } else {
                "system.crystal_lattice_shift.condensed.title"
            }
            val descText = when {
                lockStep.blockActiveVent && lockStep.lockRemaining > 0.01f -> {
                    val secText = String.format(Locale.ROOT, "%.1f", lockStep.lockRemaining)
                    val lockedKey = if (blend >= 0.5f) {
                        "system.crystal_lattice_shift.precipitate.desc_locked"
                    } else {
                        "system.crystal_lattice_shift.condensed.desc_locked"
                    }
                    I18n.t(I18n.Categories.MOD, lockedKey, "sec" to secText)
                }
                lockStep.blockActiveVent -> {
                    val transKey = if (blend >= 0.5f) {
                        "system.crystal_lattice_shift.precipitate.desc_transition"
                    } else {
                        "system.crystal_lattice_shift.condensed.desc_transition"
                    }
                    I18n.t(I18n.Categories.MOD, transKey)
                }
                else -> {
                    val baseKey = if (blend >= 0.5f) {
                        "system.crystal_lattice_shift.precipitate.desc"
                    } else {
                        "system.crystal_lattice_shift.condensed.desc"
                    }
                    I18n.t(I18n.Categories.MOD, baseKey)
                }
            }
            engine.maintainStatusForPlayerShip(
                STATUS_KEY,
                icon,
                I18n[I18n.Categories.MOD, titleKey],
                descText,
                false,
            )
        }
    }

    override fun unapply(stats: MutableShipStatsAPI, id: String) {
        stats.fluxDissipation.unmodifyPercent(id)
        unmodifyOffenseStats(stats, id)
        val ship = stats.entity as? ShipAPI ?: return
        ship.setCustomData(CrystalShipIds.DATA_STANCE_DAMAGE_MULT, CrystalShipMath.CONDENSED_DAMAGE_MULT)
        ship.setCustomData(CrystalShipIds.DATA_STANCE_REGEN_MULT, CrystalShipMath.CONDENSED_REGEN_MULT)
        ship.removeCustomData(CrystalShipIds.DATA_LATTICE_LOCK_REMAINING)
        lockState.initialized = false
        lockState.lastPhase = LatticeShiftPhase.IDLE
        lockState.lockRemaining = 0f
        lastElapsed = -1f
    }

    override fun getStatusData(index: Int, state: ShipSystemStatsScript.State, effectLevel: Float): ShipSystemStatsScript.StatusData? {
        if (index != 0) return null
        return if (effectLevel >= 0.5f) {
            ShipSystemStatsScript.StatusData(
                I18n[I18n.Categories.MOD, "system.crystal_lattice_shift.status.precipitate"],
                false,
            )
        } else {
            ShipSystemStatsScript.StatusData(
                I18n[I18n.Categories.MOD, "system.crystal_lattice_shift.status.condensed"],
                false,
            )
        }
    }

    private fun resolvePhase(cloak: ShipSystemAPI?, state: ShipSystemStatsScript.State): LatticeShiftPhase {
        val sysState = cloak?.state
        return when (sysState) {
            ShipSystemAPI.SystemState.IN -> LatticeShiftPhase.IN
            ShipSystemAPI.SystemState.ACTIVE -> LatticeShiftPhase.ACTIVE
            ShipSystemAPI.SystemState.OUT -> LatticeShiftPhase.OUT
            ShipSystemAPI.SystemState.COOLDOWN -> LatticeShiftPhase.COOLDOWN
            ShipSystemAPI.SystemState.IDLE -> LatticeShiftPhase.IDLE
            null -> when (state) {
                ShipSystemStatsScript.State.IN -> LatticeShiftPhase.IN
                ShipSystemStatsScript.State.ACTIVE -> LatticeShiftPhase.ACTIVE
                ShipSystemStatsScript.State.OUT -> LatticeShiftPhase.OUT
                ShipSystemStatsScript.State.COOLDOWN -> LatticeShiftPhase.COOLDOWN
                ShipSystemStatsScript.State.IDLE -> LatticeShiftPhase.IDLE
            }
        }
    }

    private fun unmodifyOffenseStats(stats: MutableShipStatsAPI, id: String) {
        stats.ballisticWeaponFluxCostMod.unmodifyMult(id)
        stats.energyWeaponFluxCostMod.unmodifyMult(id)
        stats.missileWeaponFluxCostMod.unmodifyMult(id)
        stats.ballisticRoFMult.unmodifyPercent(id)
        stats.energyRoFMult.unmodifyPercent(id)
        stats.missileRoFMult.unmodifyPercent(id)
        stats.maxSpeed.unmodifyPercent(id)
        stats.acceleration.unmodifyPercent(id)
        stats.deceleration.unmodifyPercent(id)
        stats.maxTurnRate.unmodifyPercent(id)
        stats.turnAcceleration.unmodifyPercent(id)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    companion object {
        private const val STATUS_KEY = "astd_crystal_lattice_shift_status"
    }
}

class CrystalLatticeShiftAI : ShipSystemAIScript {

    private var ship: ShipAPI? = null
    private var engine: CombatEngineAPI? = null
    private var system: ShipSystemAPI? = null
    private var evalTimer: Float = 0f
    private var holdTimer: Float = 0f

    override fun init(
        ship: ShipAPI,
        system: ShipSystemAPI,
        flags: ShipwideAIFlags,
        engine: CombatEngineAPI,
    ) {
        this.ship = ship
        this.system = system
        this.engine = engine
    }

    override fun advance(
        amount: Float,
        missileDangerDir: Vector2f?,
        collisionDangerDir: Vector2f?,
        target: ShipAPI?,
    ) {
        val s = ship ?: return
        val sys = system ?: return
        val eng = engine ?: return
        if (eng.isPaused || s.isHulk || !s.isAlive) return

        if (holdTimer > 0f) holdTimer = (holdTimer - amount).coerceAtLeast(0f)
        evalTimer += amount
        if (evalTimer < 0.20f) return
        evalTimer = 0f

        val lockRem = (s.customData[CrystalShipIds.DATA_LATTICE_LOCK_REMAINING] as? Float) ?: 0f
        if (lockRem > 0.01f) return
        if (sys.state == ShipSystemAPI.SystemState.IN || sys.state == ShipSystemAPI.SystemState.OUT) return

        val plating = CrystalPlatingAccess.stateOf(s)
        val platingRatio = if (plating != null && plating.maxPlating > 1f) {
            (plating.currentPlating / plating.maxPlating).coerceIn(0f, 1f)
        } else {
            1f
        }
        val recentDrop = (plating as? CrystalHeteroPlatingHullMod.PlatingRuntimeListener)?.recentDropRatio() ?: 0f
        val engaged = target != null && target.isAlive && !target.isHulk &&
            MathUtils.getDistance(s, target) <= 1350f

        val currentlyOn = sys.isOn

        val wantPrecipitate = CrystalShipMath.latticeShiftAiDecision(
            currentlyPrecipitate = currentlyOn,
            platingRatio = platingRatio,
            fluxLevel = s.fluxTracker.fluxLevel,
            recentPlatingDropRatio = recentDrop,
            hasEngagedTarget = engaged,
            isVentingOrOverloaded = s.fluxTracker.isOverloadedOrVenting,
            holdTimerRemaining = holdTimer,
        )

        if (wantPrecipitate != currentlyOn && !sys.isCoolingDown) {
            s.giveCommand(ShipCommand.TOGGLE_SHIELD_OR_PHASE_CLOAK, null, 0)
            holdTimer = 2.5f
        }
    }
}
