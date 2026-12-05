package cn.kasuminova.astd.combat.shipsystems.crystal

import cn.kasuminova.astd.api.difficulty.ScalingEntry
import cn.kasuminova.astd.combat.hullmods.crystal.CrystalShipMath
import cn.kasuminova.astd.combat.hullmods.crystal.CrystalShipVisualBridge
import cn.kasuminova.astd.impl.difficulty.DifficultyTuningImpl
import cn.kasuminova.astd.impl.render.CrystalPalette
import cn.kasuminova.astd.impl.render.CrystalVfxPrimitives
import cn.kasuminova.astd.internal.i18n.I18n
import cn.kasuminova.astd.renderer.boxutil.BoxUtilCombatVfx
import cn.kasuminova.astd.renderer.effect.system.ASTDAfterimageEffect
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.MutableShipStatsAPI
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.ShipSystemAIScript
import com.fs.starfarer.api.combat.ShipSystemAPI
import com.fs.starfarer.api.combat.ShipwideAIFlags
import com.fs.starfarer.api.combat.WeaponAPI
import com.fs.starfarer.api.combat.listeners.AdvanceableListener
import com.fs.starfarer.api.impl.combat.BaseShipSystemScript
import com.fs.starfarer.api.plugins.ShipSystemStatsScript
import com.fs.starfarer.api.util.IntervalUtil
import org.lazywizard.lazylib.MathUtils
import org.lazywizard.lazylib.VectorUtils
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

class CrystalSupercoolingSuppressionStats : BaseShipSystemScript() {

    private var cleanupListenerInstalled: Boolean = false
    private var previousJitterShields: Boolean? = null
    private var burstFiredForCycle: Boolean = false
    private var inhaleTimer: Float = 0f
    private var afterimageTimer: Float = 0f
    private var lastGeneralPct: Int = 0
    private var lastRangePct: Int = 0
    private var lastMobilityPenaltyPct: Int = 0

    override fun apply(
        stats: MutableShipStatsAPI,
        id: String,
        state: ShipSystemStatsScript.State,
        effectLevel: Float,
    ) {
        val ship = stats.entity as? ShipAPI ?: return
        val engine = Global.getCombatEngine() ?: return

        if (!cleanupListenerInstalled) {
            cleanupListenerInstalled = true
            ship.addListener(SuppressionCleanupListener(ship, engine, this))
        }

        val level = effectLevel.coerceIn(0f, 1f)
        if (level <= 0.001f) {
            unapply(stats, id)
            return
        }

        val isPlayer = ship.owner == 0
        val generalBonus = DifficultyTuningImpl.valueFor(GENERAL_BONUS, isPlayer)
        val rangeBonus = DifficultyTuningImpl.valueFor(RANGE_BONUS, isPlayer)
        val values = CrystalShipMath.supercoolingSuppressionStats(
            generalBonus = generalBonus,
            rangeBonus = rangeBonus,
            mobilityPenalty = MOBILITY_PENALTY,
            effectLevel = level,
        )

        lastGeneralPct = values.generalBonusPercent.roundToInt()
        lastRangePct = values.rangeBonusPercent.roundToInt()
        lastMobilityPenaltyPct = ((1f - values.mobilityMult) * 100f).roundToInt()

        stats.maxSpeed.modifyMult(id, values.mobilityMult)
        stats.acceleration.modifyMult(id, values.mobilityMult)
        stats.deceleration.modifyMult(id, values.mobilityMult)
        stats.maxTurnRate.modifyMult(id, values.mobilityMult)
        stats.turnAcceleration.modifyMult(id, values.mobilityMult)

        stats.fluxDissipation.modifyPercent(id, values.generalBonusPercent)

        stats.ballisticRoFMult.modifyPercent(id, values.generalBonusPercent)
        stats.energyRoFMult.modifyPercent(id, values.generalBonusPercent)
        stats.missileRoFMult.modifyPercent(id, values.generalBonusPercent)

        // 能量光束已受 energyWeaponDamageMult 与 energyWeaponRangeBonus 影响，避免与 beam* 双重叠乘
        stats.ballisticWeaponDamageMult.modifyPercent(id, values.generalBonusPercent)
        stats.energyWeaponDamageMult.modifyPercent(id, values.generalBonusPercent)
        stats.missileWeaponDamageMult.modifyPercent(id, values.generalBonusPercent)

        stats.ballisticAmmoRegenMult.modifyPercent(id, values.generalBonusPercent)
        stats.energyAmmoRegenMult.modifyPercent(id, values.generalBonusPercent)
        stats.missileAmmoRegenMult.modifyPercent(id, values.generalBonusPercent)

        stats.ballisticWeaponRangeBonus.modifyPercent(id, values.rangeBonusPercent)
        stats.energyWeaponRangeBonus.modifyPercent(id, values.rangeBonusPercent)
        stats.missileWeaponRangeBonus.modifyPercent(id, values.rangeBonusPercent)

        val visual = CrystalShipVisualBridge.ensureTracked(engine, ship)
        visual.systemLevel = level
        val precipitate = visual.stanceBlend > 0.5f

        if (previousJitterShields == null) {
            previousJitterShields = ship.isJitterShields
        }
        ship.isJitterShields = false
        val jitterColor = if (precipitate) JITTER_PRECIPITATE else JITTER_CONDENSED
        val jitterUnder = if (precipitate) JITTER_UNDER_PRECIPITATE else JITTER_UNDER_CONDENSED
        ship.setJitter(this, jitterColor, 0.50f * level, 3, 0f, 2f + 3f * level)
        ship.setJitterUnder(this, jitterUnder, 0.85f * level, 20, 0f, 5f + 7f * level)

        if (!engine.isPaused) {
            val dt = engine.elapsedInLastFrame
            if (!burstFiredForCycle && level > 0.12f) {
                burstFiredForCycle = true
                spawnActivationPulse(engine, ship, precipitate)
            }
            advanceCryoVfx(engine, ship, precipitate, level, dt)
        }
    }

    override fun unapply(stats: MutableShipStatsAPI, id: String) {
        stats.maxSpeed.unmodifyMult(id)
        stats.acceleration.unmodifyMult(id)
        stats.deceleration.unmodifyMult(id)
        stats.maxTurnRate.unmodifyMult(id)
        stats.turnAcceleration.unmodifyMult(id)

        stats.fluxDissipation.unmodifyPercent(id)
        stats.ballisticRoFMult.unmodifyPercent(id)
        stats.energyRoFMult.unmodifyPercent(id)
        stats.missileRoFMult.unmodifyPercent(id)
        stats.ballisticWeaponDamageMult.unmodifyPercent(id)
        stats.energyWeaponDamageMult.unmodifyPercent(id)
        stats.missileWeaponDamageMult.unmodifyPercent(id)
        stats.ballisticAmmoRegenMult.unmodifyPercent(id)
        stats.energyAmmoRegenMult.unmodifyPercent(id)
        stats.missileAmmoRegenMult.unmodifyPercent(id)
        stats.ballisticWeaponRangeBonus.unmodifyPercent(id)
        stats.energyWeaponRangeBonus.unmodifyPercent(id)
        stats.missileWeaponRangeBonus.unmodifyPercent(id)

        val engine = Global.getCombatEngine()
        val ship = stats.entity as? ShipAPI
        if (ship != null && engine != null) {
            clearVisualsFor(engine, ship)
        }
        burstFiredForCycle = false
        inhaleTimer = 0f
        afterimageTimer = 0f
        lastGeneralPct = 0
        lastRangePct = 0
        lastMobilityPenaltyPct = 0
    }

    internal fun clearVisualsFor(engine: CombatEngineAPI, ship: ShipAPI) {
        previousJitterShields?.let {
            ship.isJitterShields = it
            previousJitterShields = null
        }
        if (ship.isAlive && !ship.isHulk && engine.isEntityInPlay(ship)) {
            CrystalShipVisualBridge.ensureTracked(engine, ship).systemLevel = 0f
        }
    }

    override fun getStatusData(
        index: Int,
        state: ShipSystemStatsScript.State,
        effectLevel: Float,
    ): ShipSystemStatsScript.StatusData? = when (index) {
        0 -> ShipSystemStatsScript.StatusData(
            I18n.t(I18n.Categories.MOD, "system.crystal_supercooling.status.offense", "pct" to lastGeneralPct),
            false,
        )
        1 -> ShipSystemStatsScript.StatusData(
            I18n.t(
                I18n.Categories.MOD,
                "system.crystal_supercooling.status.range_mobility",
                "range" to lastRangePct,
                "mob" to lastMobilityPenaltyPct,
            ),
            false,
        )
        else -> null
    }

    private fun spawnActivationPulse(engine: CombatEngineAPI, ship: ShipAPI, precipitate: Boolean) {
        val radius = ship.collisionRadius.coerceAtLeast(80f)
        val coreColor = if (precipitate) CrystalPalette.ENTROPY_CORE_ASTD else CrystalPalette.CHILL_CORE_ASTD
        val fringeColor = if (precipitate) CrystalPalette.ENTROPY_MAIN_ASTD else CrystalPalette.CHILL_MAIN_ASTD
        CrystalVfxPrimitives.spawnHexStarFlare(
            engine = engine,
            center = Vector2f(ship.location),
            baseAngleDeg = ship.facing,
            lengthStart = radius * 1.15f,
            lengthEnd = radius * 1.90f,
            width = 14f,
            duration = 0.42f,
            coreColor = coreColor,
            fringeColor = fringeColor,
            coreDiscSize = radius * 0.55f,
            glowPower = 0.24f,
        )
        CrystalVfxPrimitives.spawnDistortion(
            engine = engine,
            center = Vector2f(ship.location),
            sizeIn = radius * 1.35f,
            sizeFull = radius * 0.72f,
            sizeOut = radius * 0.20f,
            powerIn = 0.25f,
            powerFull = 0.48f,
            powerOut = 0f,
            fadeIn = 0.08f,
            full = 0.14f,
            fadeOut = 0.26f,
        )
    }

    private fun advanceCryoVfx(
        engine: CombatEngineAPI,
        ship: ShipAPI,
        precipitate: Boolean,
        level: Float,
        dt: Float,
    ) {
        inhaleTimer += dt
        if (inhaleTimer >= 0.075f) {
            inhaleTimer = 0f
            val baseR = ship.collisionRadius.coerceAtLeast(80f)
            val spawnR = baseR * (1.25f + Random.nextFloat() * 0.55f)
            val ang = Random.nextFloat() * (Math.PI * 2.0)
            val px = ship.location.x + cos(ang).toFloat() * spawnR
            val py = ship.location.y + sin(ang).toFloat() * spawnR
            val pullSpeed = 95f + 85f * level
            val vel = Vector2f(
                ship.velocity.x * 0.5f - cos(ang).toFloat() * pullSpeed,
                ship.velocity.y * 0.5f - sin(ang).toFloat() * pullSpeed,
            )
            val mistBase = if (precipitate) CrystalPalette.ENTROPY_MAIN else CrystalPalette.CHILL_MAIN
            BoxUtilCombatVfx.addNebulaParticle(
                engine,
                Vector2f(px, py),
                vel,
                26f + Random.nextFloat() * 18f,
                0.35f,
                0.18f,
                0.22f,
                0.55f,
                Color(mistBase.red, mistBase.green, mistBase.blue, (68 * level).toInt().coerceIn(18, 90)),
            )

            val mainWeapon = ship.allWeapons.firstOrNull { !it.isDecorative && it.slot?.slotSize == WeaponAPI.WeaponSize.LARGE }
            if (mainWeapon != null && Random.nextFloat() < 0.45f) {
                val muzzle = mainWeapon.getFirePoint(0) ?: mainWeapon.location
                CrystalVfxPrimitives.spawnHexShardBurst(
                    engine = engine,
                    center = muzzle,
                    count = 2,
                    speedMin = 28f,
                    speedMax = 88f,
                    sizeMin = 3.5f,
                    sizeMax = 7.0f,
                    coreColor = if (precipitate) CrystalPalette.ENTROPY_CORE else CrystalPalette.CHILL_CORE,
                    fringeColor = mistBase,
                    durationFullLo = 0.08f,
                    durationFullHi = 0.16f,
                    fadeOut = 0.22f,
                    spreadCenterDeg = mainWeapon.currAngle,
                    spreadHalfAngleDeg = 55f,
                )
            }
        }

        afterimageTimer += dt
        if (level > 0.30f && afterimageTimer >= 0.18f) {
            afterimageTimer = 0f
            ASTDAfterimageEffect.spawnShip(
                engine = engine,
                ship = ship,
                location = Vector2f(ship.location),
                color = if (precipitate) CrystalPalette.ENTROPY_MAIN else CrystalPalette.CHILL_MAIN,
                startAlpha = 0.28f * level,
                duration = 0.34f,
                growth = 0.03f,
            )
        }
    }

    private class SuppressionCleanupListener(
        private val ship: ShipAPI,
        private val engine: CombatEngineAPI,
        private val owner: CrystalSupercoolingSuppressionStats,
    ) : AdvanceableListener {
        override fun advance(amount: Float) {
            if (!engine.isEntityInPlay(ship) || ship.isHulk || !ship.isAlive) {
                owner.clearVisualsFor(engine, ship)
                ship.removeListener(this)
            }
        }
    }

    companion object {
        const val MOBILITY_PENALTY = 0.60f
        val GENERAL_BONUS = ScalingEntry(0.50f, 1.00f, 2.50f)
        val RANGE_BONUS = ScalingEntry(0.40f, 0.50f, 0.80f)

        private val JITTER_CONDENSED = Color(135, 228, 255, 65)
        private val JITTER_UNDER_CONDENSED = Color(78, 185, 255, 130)
        private val JITTER_PRECIPITATE = Color(178, 132, 255, 70)
        private val JITTER_UNDER_PRECIPITATE = Color(145, 92, 255, 135)
    }
}

class CrystalSupercoolingSuppressionAI : ShipSystemAIScript {

    private var ship: ShipAPI? = null
    private var system: ShipSystemAPI? = null
    private var engine: CombatEngineAPI? = null
    private val scanInterval = IntervalUtil(0.25f, 0.25f)

    override fun init(
        ship: ShipAPI,
        system: ShipSystemAPI,
        flags: ShipwideAIFlags,
        engine: CombatEngineAPI,
    ) {
        this.ship = ship
        this.system = system
        this.engine = engine
        scanInterval.forceIntervalElapsed()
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
        if (sys.isOn || sys.state != ShipSystemAPI.SystemState.IDLE || !sys.canBeActivated()) return

        scanInterval.advance(amount)
        if (!scanInterval.intervalElapsed()) return

        val tracker = s.fluxTracker ?: return
        if (tracker.isOverloadedOrVenting || tracker.fluxLevel >= 0.78f) return
        if (collisionDangerDir != null && collisionDangerDir.lengthSquared() > 0.01f) return
        if (missileDangerDir != null && missileDangerDir.lengthSquared() > 0.01f && tracker.fluxLevel > 0.55f) return

        val activeTarget = validTarget(s, eng, target) ?: validTarget(s, eng, s.shipTarget) ?: return
        val baseRange = primaryWeaponRange(s).coerceAtLeast(800f)
        val rangeBonus = DifficultyTuningImpl.valueFor(
            CrystalSupercoolingSuppressionStats.RANGE_BONUS,
            s.owner == 0,
        )
        val effectiveRange = baseRange * (1f + rangeBonus * 0.85f)
        val distance = MathUtils.getDistance(s, activeTarget)
        if (distance > effectiveRange) return

        // 前向固定主炮需目标位于前向扇区，避免背身锚定浪费持续窗口
        val angleToTarget = VectorUtils.getAngle(s.location, activeTarget.location)
        val angleDiff = abs(MathUtils.getShortestRotation(s.facing, angleToTarget))
        if (angleDiff > 45f) return

        val targetFlux = activeTarget.fluxTracker
        val targetVulnerable = targetFlux != null && (targetFlux.isOverloadedOrVenting || targetFlux.fluxLevel >= 0.55f)
        if (distance <= baseRange * 1.10f || targetVulnerable) {
            s.useSystem()
        }
    }

    private fun validTarget(self: ShipAPI, engine: CombatEngineAPI, candidate: ShipAPI?): ShipAPI? {
        if (candidate == null || candidate === self || candidate.owner == self.owner) return null
        if (!candidate.isAlive || candidate.isHulk || candidate.isFighter || !engine.isEntityInPlay(candidate)) return null
        return candidate
    }

    private fun primaryWeaponRange(ship: ShipAPI): Float {
        var largeRange = 0f
        var maxRange = 0f
        for (w in ship.allWeapons) {
            if (w.isDecorative || w.type == WeaponAPI.WeaponType.MISSILE) continue
            val r = w.range
            if (r > maxRange) maxRange = r
            if (w.slot?.slotSize == WeaponAPI.WeaponSize.LARGE && r > largeRange) {
                largeRange = r
            }
        }
        return if (largeRange > 0f) largeRange else maxRange
    }
}
