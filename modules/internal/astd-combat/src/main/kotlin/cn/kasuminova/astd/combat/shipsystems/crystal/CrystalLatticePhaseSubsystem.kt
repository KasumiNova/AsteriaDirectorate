package cn.kasuminova.astd.combat.shipsystems.crystal

import cn.kasuminova.astd.combat.effect.crystal.CrystalPlatingAccess
import cn.kasuminova.astd.combat.hullmods.crystal.CrystalProjectileMotion
import cn.kasuminova.astd.combat.hullmods.crystal.CrystalShipIds
import cn.kasuminova.astd.combat.hullmods.crystal.CrystalShipMath
import cn.kasuminova.astd.combat.hullmods.crystal.CrystalShipVisualBridge
import cn.kasuminova.astd.impl.render.CrystalPalette
import cn.kasuminova.astd.impl.render.CrystalVfxPrimitives
import cn.kasuminova.astd.internal.i18n.I18n
import cn.kasuminova.astd.renderer.effect.system.ASTDAfterimageEffect
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.DamagingProjectileAPI
import com.fs.starfarer.api.combat.MissileAPI
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.ShipCommand
import com.fs.starfarer.api.util.IntervalUtil
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import java.util.ArrayDeque

class CrystalLatticePhaseSubsystem(
    ship: ShipAPI,
) : org.magiclib.subsystems.MagicSubsystem(ship) {

    private data class PlatingSample(
        val time: Float,
        val ratio: Float,
    )

    private val passiveScanInterval = IntervalUtil(PASSIVE_SCAN_INTERVAL, PASSIVE_SCAN_INTERVAL)
    private val aiScanInterval = IntervalUtil(AI_SCAN_INTERVAL, AI_SCAN_INTERVAL)
    private val platingHistory = ArrayDeque<PlatingSample>()

    private var elapsedClock: Float = 0f
    private var afterimageTimer: Float = 0f
    private var effectsApplied: Boolean = false
    private var previousJitterShields: Boolean? = null

    private val modId: String = "astd_crystal_lattice_phase_${ship.id}"

    override fun getOrder(): Int = ORDER_SHIP_UNIQUE

    override fun getMaxCharges(): Int = MAX_CHARGES

    override fun getBaseChargeRechargeDuration(): Float = CHARGE_RECHARGE_SECONDS

    override fun getBaseInDuration(): Float = PHASE_IN_SECONDS

    override fun getBaseActiveDuration(): Float = PHASE_ACTIVE_SECONDS

    override fun getBaseOutDuration(): Float = PHASE_OUT_SECONDS

    override fun getBaseCooldownDuration(): Float = PHASE_COOLDOWN_SECONDS

    override fun getSystemStatsEffectMult(): Float = 0f

    override fun getDisplayText(): String = I18n[I18n.Categories.MOD, "subsystem.crystal_lattice_phase.name"]

    override fun canActivate(): Boolean = !ship.isHulk && ship.isAlive && !ship.fluxTracker.isOverloadedOrVenting

    override fun shouldActivateAI(amount: Float): Boolean {
        aiScanInterval.advance(amount)
        if (!aiScanInterval.intervalElapsed()) return false
        if (!canActivate()) return false
        return evaluateTrigger(includeAiTactics = true)
    }

    override fun onActivate() {
        val engine = Global.getCombatEngine() ?: return
        if (!ship.isAlive || ship.isHulk) return
        afterimageTimer = 0f
        Global.getSoundPlayer().playSound(ACTIVATE_SOUND, 1.15f, 0.85f, ship.location, ship.velocity)
        spawnPhasePulse(engine, entering = true)
    }

    override fun onFinished() {
        val engine = Global.getCombatEngine()
        if (engine != null && ship.isAlive && !ship.isHulk && engine.isEntityInPlay(ship)) {
            Global.getSoundPlayer().playSound(DEACTIVATE_SOUND, 1.10f, 0.78f, ship.location, ship.velocity)
            spawnPhasePulse(engine, entering = false)
        }
        clearPhaseEffects()
    }

    override fun onShipDeath() {
        clearPhaseEffects()
    }

    override fun advance(amount: Float, isPaused: Boolean) {
        val engine = Global.getCombatEngine() ?: return
        if (!ship.isAlive || ship.isHulk || !engine.isEntityInPlay(ship)) {
            clearPhaseEffects()
            return
        }
        if (isPaused || amount <= 0f) return

        elapsedClock += amount
        recordPlatingSample()

        if (isOn) {
            applyPhaseEffects(engine, amount)
            return
        }

        if (effectsApplied) {
            clearPhaseEffects()
        }

        if (state == State.READY && canActivate() && canActivateInternal()) {
            passiveScanInterval.advance(amount)
            if (passiveScanInterval.intervalElapsed() && evaluateTrigger(includeAiTactics = false)) {
                activate()
            }
        }
    }

    private fun applyPhaseEffects(engine: CombatEngineAPI, amount: Float) {
        val level = effectLevel.coerceIn(0f, 1f)
        val phasedNow = state == State.IN || state == State.ACTIVE || (state == State.OUT && level > 0.5f)
        effectsApplied = true

        ship.isPhased = phasedNow
        ship.extraAlphaMult = 1f - (1f - PHASE_ALPHA_MULT) * level
        ship.setApplyExtraAlphaToEngines(true)
        ship.setCustomData(CrystalShipIds.DATA_PLATING_REGEN_PAUSED, true)

        ship.blockCommandForOneFrame(ShipCommand.FIRE)
        ship.blockCommandForOneFrame(ShipCommand.VENT_FLUX)

        val shipTimeMult = 1f + TIME_FLOW_BONUS * level
        stats.timeMult.modifyMult(modId, shipTimeMult)
        if (ship === engine.playerShip) {
            engine.timeMult.modifyMult(modId, 1f / shipTimeMult)
            engine.maintainStatusForPlayerShip(
                STATUS_KEY,
                STATUS_ICON,
                I18n[I18n.Categories.MOD, "subsystem.crystal_lattice_phase.name"],
                I18n.t(I18n.Categories.MOD, "subsystem.crystal_lattice_phase.status.active"),
                false,
            )
        } else {
            engine.timeMult.unmodify(modId)
        }

        if (previousJitterShields == null) {
            previousJitterShields = ship.isJitterShields
        }
        ship.isJitterShields = false
        ship.setJitter(this, JITTER_COLOR, 0.55f * level, 4, 0f, 3f + 4f * level)
        ship.setJitterUnder(this, JITTER_UNDER_COLOR, 0.90f * level, 18, 0f, 6f + 8f * level)

        CrystalShipVisualBridge.ensureTracked(engine, ship)

        afterimageTimer += amount
        if (afterimageTimer >= AFTERIMAGE_INTERVAL) {
            afterimageTimer = 0f
            ASTDAfterimageEffect.spawnShip(
                engine = engine,
                ship = ship,
                location = Vector2f(ship.location),
                color = CrystalPalette.ENTROPY_MAIN,
                startAlpha = 0.42f * level,
                duration = 0.36f,
                growth = 0.04f,
            )
        }
    }

    private fun clearPhaseEffects() {
        val engine = Global.getCombatEngine()
        engine?.timeMult?.unmodify(modId)
        stats.timeMult.unmodify(modId)
        ship.isPhased = false
        ship.extraAlphaMult = 1f
        ship.removeCustomData(CrystalShipIds.DATA_PLATING_REGEN_PAUSED)
        previousJitterShields?.let {
            ship.isJitterShields = it
            previousJitterShields = null
        }
        effectsApplied = false
    }

    private fun recordPlatingSample() {
        val plating = CrystalPlatingAccess.stateOf(ship) ?: return
        val maxP = plating.maxPlating
        if (maxP <= 1f) return
        val ratio = (plating.currentPlating / maxP).coerceIn(0f, 1f)
        platingHistory.addLast(PlatingSample(elapsedClock, ratio))
        val cutoff = elapsedClock - PLATING_DROP_WINDOW_SECONDS
        while (platingHistory.size > 1 && platingHistory.peekFirst().time < cutoff) {
            platingHistory.removeFirst()
        }
    }

    private fun recentPlatingDropRatio(): Float {
        if (platingHistory.size < 2) return 0f
        var maxRatio = 0f
        for (sample in platingHistory) {
            if (sample.ratio > maxRatio) maxRatio = sample.ratio
        }
        val currentRatio = platingHistory.peekLast().ratio
        return (maxRatio - currentRatio).coerceIn(0f, 1f)
    }

    private fun currentPlatingRatio(): Float {
        val plating = CrystalPlatingAccess.stateOf(ship) ?: return 1f
        val maxP = plating.maxPlating
        return if (maxP > 1f) (plating.currentPlating / maxP).coerceIn(0f, 1f) else 1f
    }

    private fun evaluateTrigger(includeAiTactics: Boolean): Boolean {
        val engine = Global.getCombatEngine() ?: return false
        var singleMax = 0f
        var totalThreat = 0f
        val shipX = ship.location.x
        val shipY = ship.location.y
        val radius = ship.collisionRadius

        fun inspectProjectile(proj: DamagingProjectileAPI) {
            if (proj.owner == ship.owner || proj.isFading || proj.isExpired || proj.didDamage()) return
            val vel = CrystalProjectileMotion.resolveVelocity(proj)
            if (!CrystalShipMath.isProjectileImminentThreat(
                    shipX = shipX,
                    shipY = shipY,
                    collisionRadius = radius,
                    projX = proj.location.x,
                    projY = proj.location.y,
                    velX = vel.x,
                    velY = vel.y,
                    maxTtcSeconds = THREAT_TTC_SECONDS,
                )
            ) {
                return
            }
            val missileWeight = if (proj is MissileAPI) 1.25f else 1f
            val effDmg = (proj.damageAmount + proj.empAmount * 0.35f) * missileWeight
            if (effDmg > singleMax) singleMax = effDmg
            totalThreat += effDmg
        }

        for (proj in engine.projectiles) {
            inspectProjectile(proj)
        }
        for (missile in engine.missiles) {
            inspectProjectile(missile)
        }

        val curPlating = currentPlatingRatio()
        val dropRatio = recentPlatingDropRatio()
        if (CrystalShipMath.shouldTriggerLatticePhase(
                imminentSingleMaxDamage = singleMax,
                imminentTotalDamage = totalThreat,
                recentPlatingDropRatio = dropRatio,
                currentPlatingRatio = curPlating,
                isOverloadedOrVenting = ship.fluxTracker.isOverloadedOrVenting,
            )
        ) {
            return true
        }

        if (!includeAiTactics) return false
        // AI 战术规避：高辐能或极低镀层时遭遇持续近距火力压制主动断层虚化重整站位
        val highFlux = ship.fluxTracker.fluxLevel >= 0.72f
        val moderateThreat = totalThreat >= 320f || dropRatio >= 0.09f
        return highFlux && moderateThreat && charges >= 1
    }

    private fun spawnPhasePulse(engine: CombatEngineAPI, entering: Boolean) {
        val radius = ship.collisionRadius.coerceAtLeast(60f)
        CrystalVfxPrimitives.spawnHexStarFlare(
            engine = engine,
            center = Vector2f(ship.location),
            baseAngleDeg = ship.facing,
            lengthStart = if (entering) radius * 1.15f else radius * 0.75f,
            lengthEnd = if (entering) radius * 1.75f else radius * 1.35f,
            width = 11f,
            duration = 0.34f,
            coreColor = CrystalPalette.ENTROPY_CORE_ASTD,
            fringeColor = CrystalPalette.ENTROPY_MAIN_ASTD,
            coreDiscSize = radius * 0.42f,
            glowPower = 0.24f,
        )
        CrystalVfxPrimitives.spawnDistortion(
            engine = engine,
            center = Vector2f(ship.location),
            sizeIn = if (entering) radius * 1.25f else radius * 0.45f,
            sizeFull = radius * 0.85f,
            sizeOut = if (entering) radius * 0.30f else radius * 1.35f,
            powerIn = 0.28f,
            powerFull = 0.52f,
            powerOut = 0f,
            fadeIn = 0.06f,
            full = 0.10f,
            fadeOut = 0.20f,
        )
        ASTDAfterimageEffect.spawnShip(
            engine = engine,
            ship = ship,
            location = Vector2f(ship.location),
            color = CrystalPalette.CHILL_MAIN,
            startAlpha = 0.58f,
            duration = 0.42f,
            growth = if (entering) 0.06f else -0.02f,
        )
    }

    companion object {
        const val MAX_CHARGES = 2
        const val CHARGE_RECHARGE_SECONDS = 10f
        const val PHASE_IN_SECONDS = 0.15f
        const val PHASE_ACTIVE_SECONDS = 1.70f
        const val PHASE_OUT_SECONDS = 0.15f
        const val TOTAL_DURATION_SECONDS = PHASE_IN_SECONDS + PHASE_ACTIVE_SECONDS + PHASE_OUT_SECONDS
        const val PHASE_COOLDOWN_SECONDS = 1.0f
        const val TIME_FLOW_BONUS = 1.0f

        private const val PHASE_ALPHA_MULT = 0.25f
        private const val THREAT_TTC_SECONDS = 0.65f
        private const val PLATING_DROP_WINDOW_SECONDS = 0.60f
        private const val PASSIVE_SCAN_INTERVAL = 0.05f
        private const val AI_SCAN_INTERVAL = 0.12f
        private const val AFTERIMAGE_INTERVAL = 0.14f

        private const val SUBSYSTEM_INSTALLED_KEY = "astd_crystal_lattice_phase_installed"
        private const val STATUS_KEY = "astd_crystal_lattice_phase_status"
        private const val STATUS_ICON = "graphics/icons/hullsys/astd_hy_lattice_phase.png"
        private const val ACTIVATE_SOUND = "system_phase_cloak_activate"
        private const val DEACTIVATE_SOUND = "system_phase_cloak_deactivate"

        private val JITTER_COLOR = Color(186, 138, 255, 85)
        private val JITTER_UNDER_COLOR = Color(138, 102, 245, 165)

        fun installIfAbsent(ship: ShipAPI) {
            if (ship.customData[SUBSYSTEM_INSTALLED_KEY] == true) return
            ship.setCustomData(SUBSYSTEM_INSTALLED_KEY, true)
            org.magiclib.subsystems.MagicSubsystemsManager.addSubsystemToShip(
                ship,
                CrystalLatticePhaseSubsystem(ship),
            )
        }
    }
}
