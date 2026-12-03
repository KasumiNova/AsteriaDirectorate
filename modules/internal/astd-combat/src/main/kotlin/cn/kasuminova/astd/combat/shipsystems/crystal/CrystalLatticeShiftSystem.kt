package cn.kasuminova.astd.combat.shipsystems.crystal

import cn.kasuminova.astd.combat.effect.crystal.CrystalPlatingAccess
import cn.kasuminova.astd.combat.hullmods.crystal.CrystalHeteroPlatingHullMod
import cn.kasuminova.astd.combat.hullmods.crystal.CrystalShipIds
import cn.kasuminova.astd.combat.hullmods.crystal.CrystalShipMath
import cn.kasuminova.astd.combat.hullmods.crystal.CrystalShipVisualBridge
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

class CrystalLatticeShiftStats : BaseShipSystemScript() {

    private var lastWasPrecipitate: Boolean = false

    override fun apply(
        stats: MutableShipStatsAPI,
        id: String,
        state: ShipSystemStatsScript.State,
        effectLevel: Float,
    ) {
        val ship = stats.entity as? ShipAPI ?: return
        val engine = Global.getCombatEngine() ?: return
        val cloak = ship.phaseCloak

        val forceCondensed = ship.customData[CrystalShipIds.DATA_FORCE_CONDENSED_FLAG] as? Boolean ?: false
        if (forceCondensed || ship.fluxTracker.isVenting) {
            if (forceCondensed) ship.removeCustomData(CrystalShipIds.DATA_FORCE_CONDENSED_FLAG)
            if (cloak != null && (cloak.isOn || cloak.isActive)) {
                cloak.deactivate()
            }
        }

        val blend = when (state) {
            ShipSystemStatsScript.State.IDLE, ShipSystemStatsScript.State.COOLDOWN -> 0f
            else -> effectLevel.coerceIn(0f, 1f)
        }
        val precipitateNow = state == ShipSystemStatsScript.State.IN || state == ShipSystemStatsScript.State.ACTIVE

        // 析出态与凝晶态平滑过渡插值
        val dmgMult = lerp(CrystalShipMath.CONDENSED_DAMAGE_MULT, CrystalShipMath.PRECIPITATE_DAMAGE_MULT, blend)
        val regenMult = lerp(CrystalShipMath.CONDENSED_REGEN_MULT, CrystalShipMath.PRECIPITATE_REGEN_MULT, blend)
        ship.setCustomData(CrystalShipIds.DATA_STANCE_DAMAGE_MULT, dmgMult)
        ship.setCustomData(CrystalShipIds.DATA_STANCE_REGEN_MULT, regenMult)

        if (blend > 0.001f) {
            val fluxMult = 1f - 0.40f * blend
            val rofBonus = 25f * blend
            val mobBonus = 20f * blend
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
            if (blend >= 0.5f) {
                engine.maintainStatusForPlayerShip(
                    STATUS_KEY,
                    icon,
                    I18n[I18n.Categories.MOD, "system.crystal_lattice_shift.precipitate.title"],
                    I18n.t(I18n.Categories.MOD, "system.crystal_lattice_shift.precipitate.desc"),
                    false,
                )
            } else {
                engine.maintainStatusForPlayerShip(
                    STATUS_KEY,
                    icon,
                    I18n[I18n.Categories.MOD, "system.crystal_lattice_shift.condensed.title"],
                    I18n.t(I18n.Categories.MOD, "system.crystal_lattice_shift.condensed.desc"),
                    false,
                )
            }
        }
    }

    override fun unapply(stats: MutableShipStatsAPI, id: String) {
        unmodifyOffenseStats(stats, id)
        val ship = stats.entity as? ShipAPI ?: return
        ship.setCustomData(CrystalShipIds.DATA_STANCE_DAMAGE_MULT, CrystalShipMath.CONDENSED_DAMAGE_MULT)
        ship.setCustomData(CrystalShipIds.DATA_STANCE_REGEN_MULT, CrystalShipMath.CONDENSED_REGEN_MULT)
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

        val plating = CrystalPlatingAccess.stateOf(s)
        val platingRatio = if (plating != null && plating.maxPlating > 1f) {
            (plating.currentPlating / plating.maxPlating).coerceIn(0f, 1f)
        } else {
            1f
        }
        val recentDrop = (plating as? CrystalHeteroPlatingHullMod.PlatingRuntimeListener)?.recentDropRatio() ?: 0f
        val engaged = target != null && target.isAlive && !target.isHulk &&
            MathUtils.getDistance(s, target) <= 1350f
        if (sys.state == ShipSystemAPI.SystemState.IN || sys.state == ShipSystemAPI.SystemState.OUT) return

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
