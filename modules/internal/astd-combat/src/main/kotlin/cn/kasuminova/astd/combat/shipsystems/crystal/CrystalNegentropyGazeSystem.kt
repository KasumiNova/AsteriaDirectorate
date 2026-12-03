package cn.kasuminova.astd.combat.shipsystems.crystal

import cn.kasuminova.astd.api.difficulty.ScalingEntry
import cn.kasuminova.astd.combat.effect.crystal.CrystalStatusAccess
import cn.kasuminova.astd.combat.hullmods.crystal.CrystalShipMath
import cn.kasuminova.astd.combat.hullmods.crystal.CrystalShipVisualBridge
import cn.kasuminova.astd.impl.difficulty.DifficultyTuningImpl
import cn.kasuminova.astd.impl.render.CrystalPalette
import cn.kasuminova.astd.internal.i18n.I18n
import cn.kasuminova.astd.renderer.boxutil.BoxUtilCombatVfx
import cn.kasuminova.astd.renderer.boxutil.pool.PooledCombatVfx
import cn.kasuminova.astd.renderer.boxutil.pool.TrailLeaseEnvelope
import cn.kasuminova.astd.renderer.boxutil.pool.TrailLeaseKey
import cn.kasuminova.astd.renderer.boxutil.pool.TrailLeaseSpec
import cn.kasuminova.astd.renderer.crystal.CrystalShipAssetCache
import cn.kasuminova.astd.renderer.effect.crystal.CrystalNegentropyMagneticVisual
import cn.kasuminova.astd.renderer.effect.system.ASTDAfterimageEffect
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.CombatEngineLayers
import com.fs.starfarer.api.combat.MutableShipStatsAPI
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.ShipSystemAIScript
import com.fs.starfarer.api.combat.ShipSystemAPI
import com.fs.starfarer.api.combat.ShipwideAIFlags
import com.fs.starfarer.api.combat.listeners.AdvanceableListener
import com.fs.starfarer.api.impl.combat.BaseShipSystemScript
import com.fs.starfarer.api.plugins.ShipSystemStatsScript
import org.lazywizard.lazylib.MathUtils
import org.lazywizard.lazylib.combat.CombatUtils
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import java.util.IdentityHashMap
import kotlin.math.atan2
import kotlin.math.roundToInt

class CrystalNegentropyGazeStats : BaseShipSystemScript() {

    private val affectedEnemies = IdentityHashMap<ShipAPI, Boolean>()
    private var magneticVisual: CrystalNegentropyMagneticVisual? = null
    private var magneticSpawnFailed: Boolean = false
    private var previousJitterShields: Boolean? = null
    private var cleanupListenerInstalled: Boolean = false
    private var afterimageTimer: Float = 0f
    private var siphonTrailTimer: Float = 0f
    private var lastSelfTimeMult: Float = 1f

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
            ship.addListener(GazeCleanupListener(ship, engine, this))
        }

        val isPlayer = ship.owner == 0
        val level = effectLevel.coerceIn(0f, 1f)

        val baseSelfBonus = DifficultyTuningImpl.valueFor(BASE_TIME_BONUS, isPlayer)
        val extraSelfPerStack = DifficultyTuningImpl.valueFor(EXTRA_SELF_PER_STACK, isPlayer)
        val extraEnemySlowPerStack = DifficultyTuningImpl.valueFor(EXTRA_ENEMY_SLOW_PER_STACK, isPlayer)

        val enemiesInField = ArrayList<Pair<ShipAPI, Int>>(8)
        var totalEntropyStacks = 0
        val nearby = CombatUtils.getShipsWithinRange(ship.location, FIELD_RADIUS)
        for (other in nearby) {
            if (other === ship || other.owner == ship.owner || !other.isAlive || other.isHulk || other.isFighter) continue
            val stacks = CrystalStatusAccess.entropyFreezeStacks(other)
            if (stacks > 0) {
                totalEntropyStacks += stacks
                enemiesInField += other to stacks
            }
        }

        val selfRes = CrystalShipMath.negentropyGazeTimeMults(
            baseSelfBonus = baseSelfBonus,
            extraSelfPerStack = extraSelfPerStack,
            extraEnemySlowPerStack = extraEnemySlowPerStack,
            totalEnemyEntropyStacksInField = totalEntropyStacks,
            targetEntropyStacks = 0,
            effectLevel = level,
        )
        lastSelfTimeMult = selfRes.selfTimeMult
        stats.timeMult.modifyMult(id, selfRes.selfTimeMult)
        if (ship == engine.playerShip) {
            engine.customData[PLAYER_TIME_OWNER_KEY] = ship
            engine.timeMult.modifyMult(PLAYER_TIME_ID, 1f / selfRes.selfTimeMult)
        } else if (engine.customData[PLAYER_TIME_OWNER_KEY] === ship) {
            releasePlayerTimeMult(engine, ship)
        }

        val currentFrameSet = IdentityHashMap<ShipAPI, Boolean>()
        val modId = enemyModId(ship)
        for ((enemy, stacks) in enemiesInField) {
            currentFrameSet[enemy] = true
            val enemyRes = CrystalShipMath.negentropyGazeTimeMults(
                baseSelfBonus = baseSelfBonus,
                extraSelfPerStack = extraSelfPerStack,
                extraEnemySlowPerStack = extraEnemySlowPerStack,
                totalEnemyEntropyStacksInField = totalEntropyStacks,
                targetEntropyStacks = stacks,
                effectLevel = level,
            )
            enemy.mutableStats.timeMult.modifyMult(modId, enemyRes.targetTimeMult)
            affectedEnemies[enemy] = true
        }

        val it = affectedEnemies.keys.iterator()
        while (it.hasNext()) {
            val prev = it.next()
            if (prev !in currentFrameSet || !prev.isAlive || prev.isHulk) {
                prev.mutableStats.timeMult.unmodifyMult(modId)
                it.remove()
            }
        }

        val visual = CrystalShipVisualBridge.ensureTracked(engine, ship)
        visual.systemLevel = level

        val precipitate = visual.stanceBlend > 0.5f
        val fieldCore = if (precipitate) CrystalPalette.ENTROPY_CORE else CrystalPalette.CHILL_CORE
        val fieldFringe = if (precipitate) CrystalPalette.ENTROPY_MAIN else CrystalPalette.CHILL_MAIN

        if (level > 0.02f) {
            val radius = FIELD_RADIUS * (0.45f + 0.55f * level)
            val currentMag = magneticVisual
            val activeMag = if (currentMag == null || currentMag.expired) {
                if (magneticSpawnFailed) {
                    null
                } else {
                    val spawned = CrystalNegentropyMagneticVisual.spawn(engine, ship, radius)
                    if (spawned == null) {
                        magneticSpawnFailed = true
                    } else {
                        magneticVisual = spawned
                    }
                    spawned
                }
            } else {
                currentMag
            }
            activeMag?.update(fieldCore, fieldFringe, level, radius)

            val jitterColor = if (precipitate) JITTER_PRECIPITATE else JITTER_CONDENSED
            val jitterUnder = if (precipitate) JITTER_UNDER_PRECIPITATE else JITTER_UNDER_CONDENSED
            if (previousJitterShields == null) {
                previousJitterShields = ship.isJitterShields
            }
            ship.isJitterShields = false
            ship.setJitter(this, jitterColor, 0.55f * level, 3, 0f, 3f + 4f * level)
            ship.setJitterUnder(this, jitterUnder, 0.85f * level, 18, 0f, 6f + 8f * level)
        } else {
            magneticVisual?.dispose()
            magneticVisual = null
            magneticSpawnFailed = false
            previousJitterShields?.let {
                ship.isJitterShields = it
                previousJitterShields = null
            }
        }

        if (!engine.isPaused) {
            val dt = engine.elapsedInLastFrame
            afterimageTimer += dt
            if (level > 0.35f && afterimageTimer >= 0.12f) {
                afterimageTimer = 0f
                ASTDAfterimageEffect.spawnShip(
                    engine = engine,
                    ship = ship,
                    location = Vector2f(ship.location),
                    color = if (visual.stanceBlend > 0.5f) CrystalPalette.ENTROPY_MAIN else CrystalPalette.CHILL_MAIN,
                    startAlpha = 0.32f * level,
                    duration = 0.36f,
                )
            }
            siphonTrailTimer += dt
            if (level > 0.25f && siphonTrailTimer >= 0.14f) {
                siphonTrailTimer = 0f
                for ((enemy, stacks) in enemiesInField) {
                    spawnSiphonLink(engine, enemy.location, ship.location, stacks, level)
                }
            }
        }
    }

    override fun unapply(stats: MutableShipStatsAPI, id: String) {
        stats.timeMult.unmodify(id)
        val engine = Global.getCombatEngine()
        val ship = stats.entity as? ShipAPI
        if (ship != null && engine != null) {
            clearEffectsFor(engine, ship)
        }
        lastSelfTimeMult = 1f
    }

    internal fun clearEffectsFor(engine: CombatEngineAPI, ship: ShipAPI) {
        releasePlayerTimeMult(engine, ship)
        magneticVisual?.dispose()
        magneticVisual = null
        magneticSpawnFailed = false
        previousJitterShields?.let {
            ship.isJitterShields = it
            previousJitterShields = null
        }
        val modId = enemyModId(ship)
        for (enemy in affectedEnemies.keys) {
            enemy.mutableStats.timeMult.unmodifyMult(modId)
        }
        affectedEnemies.clear()
        if (ship.isAlive && !ship.isHulk && engine.isEntityInPlay(ship)) {
            CrystalShipVisualBridge.ensureTracked(engine, ship).systemLevel = 0f
        }
    }

    override fun getStatusData(index: Int, state: ShipSystemStatsScript.State, effectLevel: Float): ShipSystemStatsScript.StatusData? {
        if (index != 0) return null
        val pct = ((lastSelfTimeMult - 1f) * 100f).roundToInt()
        return ShipSystemStatsScript.StatusData(
            I18n.t(I18n.Categories.MOD, "system.crystal_negentropy_gaze.status", "pct" to pct),
            false,
        )
    }

    private fun releasePlayerTimeMult(engine: CombatEngineAPI, ship: ShipAPI) {
        if (engine.customData[PLAYER_TIME_OWNER_KEY] === ship) {
            engine.timeMult.unmodify(PLAYER_TIME_ID)
            engine.customData.remove(PLAYER_TIME_OWNER_KEY)
        }
    }

    private fun spawnSiphonLink(
        engine: CombatEngineAPI,
        from: Vector2f,
        to: Vector2f,
        stacks: Int,
        level: Float,
    ) {
        val dx = to.x - from.x
        val dy = to.y - from.y
        val len = kotlin.math.sqrt(dx * dx + dy * dy)
        if (len < 12f) return
        val facing = BoxUtilCombatVfx.normalizeFacingDeg(Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat())
        val width = (4.5f + stacks * 0.28f).coerceAtMost(13f)
        PooledCombatVfx.checkoutTrail(
            engine = engine,
            key = SIPHON_TRAIL_KEY,
            spec = TrailLeaseSpec(
                location = Vector2f(from),
                facingDeg = facing,
                nodes = listOf(Vector2f(len, 0f), Vector2f(0f, 0f)),
                startWidth = width * 0.65f,
                endWidth = width,
                coreColor = CrystalPalette.ENTROPY_CORE,
                fringeColor = CrystalPalette.ENTROPY_MAIN,
                startAlpha = 0.18f * level,
                endAlpha = 0.85f * level,
                startEmissiveAlpha = 0.4f,
                endEmissiveAlpha = 1.2f,
                texturePixels = 160f,
                textureSpeed = -460f,
                fillStartAlpha = 0f,
                fillStartFactor = 0.2f,
                fillEndAlpha = 0f,
                fillEndFactor = 0.8f,
                envelope = TrailLeaseEnvelope(0.03f, 0.08f, 0.12f),
            ),
        )
    }

    private fun enemyModId(source: ShipAPI): String = "astd_crystal_negentropy_gaze_${source.id}"

    private class GazeCleanupListener(
        private val ship: ShipAPI,
        private val engine: CombatEngineAPI,
        private val owner: CrystalNegentropyGazeStats,
    ) : AdvanceableListener {
        override fun advance(amount: Float) {
            if (!engine.isEntityInPlay(ship) || ship.isHulk || !ship.isAlive) {
                owner.clearEffectsFor(engine, ship)
                ship.removeListener(this)
            }
        }
    }

    companion object {
        const val FIELD_RADIUS = 1150f
        val BASE_TIME_BONUS = ScalingEntry(0.50f, 1.00f, 2.50f)
        val EXTRA_SELF_PER_STACK = ScalingEntry(0.005f, 0.010f, 0.025f)
        val EXTRA_ENEMY_SLOW_PER_STACK = ScalingEntry(0.0025f, 0.005f, 0.0125f)

        private const val PLAYER_TIME_ID = "astd_crystal_negentropy_gaze_player"
        private const val PLAYER_TIME_OWNER_KEY = "astd_crystal_negentropy_gaze_player_owner"
        private val JITTER_CONDENSED = Color(145, 225, 255, 70)
        private val JITTER_UNDER_CONDENSED = Color(95, 195, 255, 135)
        private val JITTER_PRECIPITATE = Color(185, 140, 255, 75)
        private val JITTER_UNDER_PRECIPITATE = Color(155, 100, 255, 145)
        private val SIPHON_TRAIL_KEY = TrailLeaseKey(
            layer = CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER,
            coreSpritePath = CrystalShipAssetCache.TEX_TRAIL_SIPHON,
            fringeSpritePath = CrystalShipAssetCache.TEX_TRAIL_SIPHON,
            mixPower = 0.9f,
            capacity = 24,
        )
    }
}

class CrystalNegentropyGazeAI : ShipSystemAIScript {

    private var ship: ShipAPI? = null
    private var engine: CombatEngineAPI? = null
    private var system: ShipSystemAPI? = null
    private var evalTimer: Float = 0f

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
        if (eng.isPaused || s.isHulk || !s.isAlive || sys.isActive || sys.isCoolingDown) return
        if (s.fluxTracker.isOverloadedOrVenting) return

        evalTimer += amount
        if (evalTimer < 0.25f) return
        evalTimer = 0f

        var score = 0f
        if (target != null && target.isAlive && !target.isHulk) {
            val dist = MathUtils.getDistance(s, target)
            if (dist <= CrystalNegentropyGazeStats.FIELD_RADIUS) {
                score += 1.0f
            }
        }
        val nearby = CombatUtils.getShipsWithinRange(s.location, CrystalNegentropyGazeStats.FIELD_RADIUS)
        var entropyTotal = 0
        for (other in nearby) {
            if (other.owner == s.owner || !other.isAlive || other.isHulk || other.isFighter) continue
            entropyTotal += CrystalStatusAccess.entropyFreezeStacks(other)
        }
        score += entropyTotal * 0.12f

        if (score >= 1.0f && s.fluxTracker.fluxLevel < 0.80f) {
            s.useSystem()
        }
    }
}
