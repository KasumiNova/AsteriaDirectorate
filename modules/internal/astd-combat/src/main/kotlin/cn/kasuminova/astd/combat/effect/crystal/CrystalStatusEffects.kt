package cn.kasuminova.astd.combat.effect.crystal

import cn.kasuminova.astd.api.buff.Buff
import cn.kasuminova.astd.api.buff.BuffHost
import cn.kasuminova.astd.api.buff.BuffLifetime
import cn.kasuminova.astd.api.buff.StackDecayMode
import cn.kasuminova.astd.api.buff.StackableBuff
import cn.kasuminova.astd.api.buff.buffHost
import cn.kasuminova.astd.api.buff.getBuff
import cn.kasuminova.astd.api.combat.CombatFeedback
import cn.kasuminova.astd.impl.combat.CombatFeedbackImpl
import cn.kasuminova.astd.impl.render.CrystalPalette
import cn.kasuminova.astd.impl.render.CrystalVfxPrimitives
import cn.kasuminova.astd.internal.i18n.I18n
import cn.kasuminova.astd.renderer.boxutil.BoxUtilCombatVfx
import cn.kasuminova.astd.renderer.crystal.CrystalShipRenderer
import cn.kasuminova.astd.renderer.shader.base.ShaderEffectLayer
import cn.kasuminova.astd.renderer.shader.crystal.NegentropyCollapseFieldShader
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.MutableStat
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.StatBonus
import com.fs.starfarer.api.util.IntervalUtil
import org.lazywizard.lazylib.MathUtils
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import kotlin.math.floor
import kotlin.random.Random

/**
 * 异构晶层镀层访问接口。异构晶层船插实装后可直接把实现写入 ship.customData[CUSTOM_DATA_KEY]。
 */
interface CrystalPlatingState {
    val currentPlating: Float
    val maxPlating: Float
    fun consumePlating(amount: Float): Float

    companion object {
        const val CUSTOM_DATA_KEY = "astd_crystal_plating_state"
    }
}

object CrystalPlatingAccess {
    fun stateOf(ship: ShipAPI): CrystalPlatingState? =
        ship.customData[CrystalPlatingState.CUSTOM_DATA_KEY] as? CrystalPlatingState
}

object CrystalStatusAccess {

    fun preloadTextures() {
        CrystalVfxPrimitives.preloadTextures()
        CrystalShipRenderer.preloadTextures()
    }

    fun addChill(ship: ShipAPI, engine: CombatEngineAPI, stacks: Int): Int {
        if (stacks <= 0 || !isValidTarget(ship, engine)) return 0
        val host = ship.buffHost()
        val existing = host.find(CrystalChillBuff.BUFF_ID) as? CrystalChillBuff
        val buff = existing ?: CrystalChillBuff(ship, engine, host).also { host.register(it) }
        return buff.addStacks(stacks)
    }

    fun chillStacks(ship: ShipAPI): Int =
        (ship.getBuff(CrystalChillBuff.BUFF_ID) as? CrystalChillBuff)?.stacks ?: 0

    fun consumeChill(ship: ShipAPI, count: Int): Int {
        if (count <= 0) return 0
        val buff = ship.getBuff(CrystalChillBuff.BUFF_ID) as? CrystalChillBuff ?: return 0
        val consumed = buff.stacks.coerceAtMost(count)
        if (consumed > 0) buff.addStacks(-consumed)
        return consumed
    }

    fun addEntropyFreeze(ship: ShipAPI, engine: CombatEngineAPI, stacks: Int): Int {
        if (stacks <= 0 || !isValidTarget(ship, engine)) return 0
        val host = ship.buffHost()
        val existing = host.find(CrystalEntropyFreezeBuff.BUFF_ID) as? CrystalEntropyFreezeBuff
        val buff = existing ?: CrystalEntropyFreezeBuff(ship, engine, host).also { host.register(it) }
        return buff.addStacks(stacks)
    }

    fun entropyFreezeStacks(ship: ShipAPI): Int =
        (ship.getBuff(CrystalEntropyFreezeBuff.BUFF_ID) as? CrystalEntropyFreezeBuff)?.stacks ?: 0

    fun consumeEntropyFreeze(ship: ShipAPI, count: Int): Int {
        if (count <= 0) return 0
        val buff = ship.getBuff(CrystalEntropyFreezeBuff.BUFF_ID) as? CrystalEntropyFreezeBuff ?: return 0
        if (buff.stacks < count) return 0
        buff.addStacks(-count)
        return count
    }

    fun raiseHardFluxFloor(ship: ShipAPI, engine: CombatEngineAPI, ratioDelta: Float) {
        if (ratioDelta <= 0f || !isValidTarget(ship, engine)) return
        val host = ship.buffHost()
        val existing = host.find(CrystalHardFluxFloorBuff.BUFF_ID) as? CrystalHardFluxFloorBuff
        val buff = existing ?: CrystalHardFluxFloorBuff(ship, engine, host).also { host.register(it) }
        buff.raiseFloor(ratioDelta)
    }

    private fun isValidTarget(ship: ShipAPI, engine: CombatEngineAPI): Boolean =
        ship.isAlive && !ship.isHulk && engine.isEntityInPlay(ship)
}

class CrystalChillBuff(
    private val ship: ShipAPI,
    private val engine: CombatEngineAPI,
    private val host: BuffHost,
) : StackableBuff {

    private var stackCount: Int = 0
    private var decayTimer: Float = 0f
    private val vfxInterval = IntervalUtil(0.18f, 0.28f)

    override val id: String get() = BUFF_ID
    override val lifetime: BuffLifetime get() = BuffLifetime.HOST_BOUND
    override val decayMode: StackDecayMode get() = StackDecayMode.CONTINUOUS
    override val stacks: Int get() = stackCount
    override val maxStacks: Int get() = CrystalStatusMath.CHILL_MAX_STACKS

    override fun addStacks(n: Int): Int {
        val before = stackCount
        stackCount = (stackCount + n).coerceIn(0, maxStacks)
        if (n > 0) decayTimer = 0f
        if (stackCount <= 0) {
            host.remove(this)
        } else {
            applyStats()
        }
        return stackCount - before
    }

    override fun advance(amount: Float) {
        if (stackCount <= 0) {
            host.remove(this)
            return
        }
        decayTimer += amount
        while (decayTimer >= CrystalStatusMath.CHILL_DECAY_SECONDS && stackCount > 0) {
            decayTimer -= CrystalStatusMath.CHILL_DECAY_SECONDS
            stackCount -= 1
        }
        if (stackCount <= 0) {
            host.remove(this)
            return
        }
        applyStats()
        advanceVisuals(amount)
        maintainHud()
    }

    override fun isHostValid(): Boolean = ship.isAlive && !ship.isHulk && engine.isEntityInPlay(ship)

    override fun onRemove() {
        val stats = ship.mutableStats
        stats.ballisticRoFMult.unmodifyMult(BUFF_ID)
        stats.energyRoFMult.unmodifyMult(BUFF_ID)
        stats.missileRoFMult.unmodifyMult(BUFF_ID)
        stats.maxSpeed.unmodifyMult(BUFF_ID)
        stats.acceleration.unmodifyMult(BUFF_ID)
        stats.deceleration.unmodifyMult(BUFF_ID)
        stats.turnAcceleration.unmodifyMult(BUFF_ID)
        stats.maxTurnRate.unmodifyMult(BUFF_ID)
        stats.hullDamageTakenMult.unmodifyMult(BUFF_ID)
        stats.armorDamageTakenMult.unmodifyMult(BUFF_ID)
        stats.shieldDamageTakenMult.unmodifyMult(BUFF_ID)
        stats.hullDamageTakenMult.unmodifyMult(EXTRA_DR_MOD_ID)
        stats.armorDamageTakenMult.unmodifyMult(EXTRA_DR_MOD_ID)
        stats.shieldDamageTakenMult.unmodifyMult(EXTRA_DR_MOD_ID)
    }

    private fun applyStats() {
        val stats = ship.mutableStats
        val slowMult = CrystalStatusMath.chillMobilityAndRofMult(stackCount)
        stats.ballisticRoFMult.modifyMult(BUFF_ID, slowMult)
        stats.energyRoFMult.modifyMult(BUFF_ID, slowMult)
        stats.missileRoFMult.modifyMult(BUFF_ID, slowMult)
        stats.maxSpeed.modifyMult(BUFF_ID, slowMult)
        stats.acceleration.modifyMult(BUFF_ID, slowMult)
        stats.deceleration.modifyMult(BUFF_ID, slowMult)
        stats.turnAcceleration.modifyMult(BUFF_ID, slowMult)
        stats.maxTurnRate.modifyMult(BUFF_ID, slowMult)

        val hullArmorVuln = CrystalStatusMath.chillHullArmorTakenMult(stackCount)
        stats.hullDamageTakenMult.modifyMult(BUFF_ID, hullArmorVuln)
        stats.armorDamageTakenMult.modifyMult(BUFF_ID, hullArmorVuln)

        applyExtraDrReduction(stats.hullDamageTakenMult)
        applyExtraDrReduction(stats.armorDamageTakenMult)
        applyExtraDrReduction(stats.shieldDamageTakenMult)
    }

    private fun applyExtraDrReduction(stat: MutableStat) {
        val otherMult = otherMultOf(stat, BUFF_ID, EXTRA_DR_MOD_ID)
        val comp = CrystalStatusMath.chillExtraDrCompensationMult(otherMult, stackCount)
        if (comp > 1.0001f) {
            stat.modifyMult(EXTRA_DR_MOD_ID, comp)
        } else {
            stat.unmodifyMult(EXTRA_DR_MOD_ID)
        }
    }

    private fun advanceVisuals(amount: Float) {
        vfxInterval.advance(amount)
        if (!vfxInterval.intervalElapsed()) return
        val radius = ship.collisionRadius.coerceAtLeast(24f)
        val loc = MathUtils.getRandomPointInCircle(ship.location, radius * 0.85f)
        val mistAlpha = when {
            stackCount >= 30 -> 145
            stackCount >= 10 -> 110
            else -> 75
        }
        BoxUtilCombatVfx.addNebulaParticle(
            engine,
            loc,
            Vector2f(ship.velocity.x * 0.35f, ship.velocity.y * 0.35f),
            radius * 0.32f,
            1.45f,
            0.15f,
            0.35f,
            0.75f,
            Color(CrystalPalette.CHILL_MAIN.red, CrystalPalette.CHILL_MAIN.green, CrystalPalette.CHILL_MAIN.blue, mistAlpha),
        )
        if (stackCount >= 10) {
            val shardCount = if (stackCount >= 30) 3 else 1
            CrystalVfxPrimitives.spawnHexShardBurst(
                engine = engine,
                center = loc,
                count = shardCount,
                speedMin = 14f,
                speedMax = 44f,
                sizeMin = 5f,
                sizeMax = if (stackCount >= 30) 11f else 8f,
                coreColor = CrystalPalette.CHILL_CORE,
                fringeColor = CrystalPalette.CHILL_MAIN,
                durationFullLo = 0.14f,
                durationFullHi = 0.28f,
                fadeOut = 0.32f,
            )
        }
    }

    private fun maintainHud() {
        if (ship != engine.playerShip) return
        val slowPct = stackCount
        val dmgPct = floor(stackCount * 0.5f * 10f) / 10f
        feedback.maintainPlayerStatus(
            engine,
            HUD_KEY,
            HUD_ICON,
            I18n[I18n.Categories.MOD, "ui.crystal.chill.title"],
            I18n.t(
                I18n.Categories.MOD,
                "ui.crystal.chill.desc",
                "stacks" to stackCount,
                "slow" to slowPct,
                "vuln" to dmgPct,
            ),
            negative = true,
        )
    }

    companion object {
        const val BUFF_ID = "astd_crystal_chill"
        private const val EXTRA_DR_MOD_ID = "astd_crystal_chill_extra_dr"
        private const val HUD_KEY = "astd_crystal_chill_status"
        private const val HUD_ICON = "graphics/hullmods/astd_arc_singularity_power.png"
        private val feedback: CombatFeedback = CombatFeedbackImpl
    }
}

class CrystalEntropyFreezeBuff(
    private val ship: ShipAPI,
    private val engine: CombatEngineAPI,
    private val host: BuffHost,
) : StackableBuff {

    private var stackCount: Int = 0
    private var decayTimer: Float = 0f
    private val vfxInterval = IntervalUtil(0.22f, 0.34f)
    private val shaderInstanceId = "crystal_entropy:" + System.identityHashCode(this)

    override val id: String get() = BUFF_ID
    override val lifetime: BuffLifetime get() = BuffLifetime.HOST_BOUND
    override val decayMode: StackDecayMode get() = StackDecayMode.CONTINUOUS
    override val stacks: Int get() = stackCount
    override val maxStacks: Int get() = CrystalStatusMath.ENTROPY_MAX_STACKS

    override fun addStacks(n: Int): Int {
        val before = stackCount
        stackCount = (stackCount + n).coerceIn(0, maxStacks)
        if (n > 0) decayTimer = 0f
        if (stackCount <= 0) {
            host.remove(this)
        } else {
            applyStats()
        }
        return stackCount - before
    }

    override fun advance(amount: Float) {
        if (stackCount <= 0) {
            host.remove(this)
            return
        }
        decayTimer += amount
        while (decayTimer >= CrystalStatusMath.ENTROPY_DECAY_SECONDS && stackCount > 0) {
            decayTimer -= CrystalStatusMath.ENTROPY_DECAY_SECONDS
            stackCount -= 1
        }
        if (stackCount <= 0) {
            host.remove(this)
            return
        }
        applyStats()
        advanceVisuals(amount)
        maintainHud()
    }

    override fun isHostValid(): Boolean = ship.isAlive && !ship.isHulk && engine.isEntityInPlay(ship)

    override fun onRemove() {
        ship.mutableStats.timeMult.unmodifyMult(BUFF_ID)
        ship.mutableStats.hardFluxDissipationFraction.unmodifyMult(BUFF_ID)
    }

    private fun applyStats() {
        val otherTime = otherMultOf(ship.mutableStats.timeMult, BUFF_ID)
        val timeMultToApply = CrystalStatusMath.entropyTimeFlowMultToApply(otherTime, stackCount)
        ship.mutableStats.timeMult.modifyMult(BUFF_ID, timeMultToApply)

        val hardFluxMult = CrystalStatusMath.entropyHardFluxDissipationMult(stackCount)
        ship.mutableStats.hardFluxDissipationFraction.modifyMult(BUFF_ID, hardFluxMult)
    }

    private fun advanceVisuals(amount: Float) {
        val radius = ship.collisionRadius.coerceAtLeast(28f)
        if (stackCount >= 10) {
            val intensity = ((stackCount - 8f) / 22f).coerceIn(0.15f, 1f)
            NegentropyCollapseFieldShader.upsert(
                engine = engine,
                instanceId = shaderInstanceId,
                center = ship.location,
                radius = radius * 1.15f,
                alphaMult = 0.16f + 0.18f * intensity,
                pulse = intensity,
                coreColor = CrystalPalette.ENTROPY_CORE,
                accentColor = CrystalPalette.ENTROPY_MAIN,
                layer = ShaderEffectLayer.BelowParticles,
            )
        }
        vfxInterval.advance(amount)
        if (!vfxInterval.intervalElapsed()) return
        val from = MathUtils.getRandomPointOnCircumference(ship.location, radius * 1.05f)
        val inward = Vector2f(ship.location.x - from.x, ship.location.y - from.y)
        if (inward.lengthSquared() > 1f) {
            inward.normalise()
            inward.scale(35f)
        }
        BoxUtilCombatVfx.addNebulaParticle(
            engine,
            from,
            inward,
            radius * 0.24f,
            0.75f,
            0.12f,
            0.30f,
            0.65f,
            Color(CrystalPalette.ENTROPY_MAIN.red, CrystalPalette.ENTROPY_MAIN.green, CrystalPalette.ENTROPY_MAIN.blue, if (stackCount >= 20) 135 else 85),
        )
        if (stackCount >= 10 && Random.nextFloat() < (if (stackCount >= 20) 0.55f else 0.25f)) {
            val arcEnd = MathUtils.getRandomPointInCircle(ship.location, radius * 0.65f)
            engine.spawnEmpArcVisual(
                from, ship, arcEnd, ship,
                4.5f,
                CrystalPalette.ENTROPY_MAIN,
                CrystalPalette.ENTROPY_CORE,
            )
        }
    }

    private fun maintainHud() {
        if (ship != engine.playerShip) return
        val hardPct = (stackCount * 4).coerceAtMost(100)
        feedback.maintainPlayerStatus(
            engine,
            HUD_KEY,
            HUD_ICON,
            I18n[I18n.Categories.MOD, "ui.crystal.entropy_freeze.title"],
            I18n.t(
                I18n.Categories.MOD,
                "ui.crystal.entropy_freeze.desc",
                "stacks" to stackCount,
                "time" to stackCount,
                "hard" to hardPct,
            ),
            negative = true,
        )
    }

    companion object {
        const val BUFF_ID = "astd_crystal_entropy_freeze"
        private const val HUD_KEY = "astd_crystal_entropy_freeze_status"
        private const val HUD_ICON = "graphics/hullmods/astd_lens_singularity_power.png"
        private val feedback: CombatFeedback = CombatFeedbackImpl
    }
}

class CrystalHardFluxFloorBuff(
    private val ship: ShipAPI,
    private val engine: CombatEngineAPI,
    private val host: BuffHost,
) : Buff {

    private var floorRatio: Float = 0f
    private var wasVenting: Boolean = false
    private var wasOverloaded: Boolean = false

    override val id: String get() = BUFF_ID
    override val lifetime: BuffLifetime get() = BuffLifetime.HOST_BOUND

    fun raiseFloor(deltaRatio: Float) {
        floorRatio = (floorRatio + deltaRatio).coerceIn(0f, MAX_FLOOR_RATIO)
        val maxFlux = ship.fluxTracker.maxFlux
        if (maxFlux > 0f) {
            val deltaFlux = maxFlux * deltaRatio
            ship.fluxTracker.increaseFlux(deltaFlux, true)
            enforceFloor()
        }
    }

    override fun advance(amount: Float) {
        if (floorRatio <= 0f) {
            host.remove(this)
            return
        }
        val tracker = ship.fluxTracker
        val ventingNow = tracker.isVenting
        val overloadedNow = tracker.isOverloaded
        // 强制排辐完成或过载结束（含边沿跳变帧）时解除硬辐能锁死底线
        val ventCompleted = (wasVenting && !ventingNow && !overloadedNow) || (ventingNow && tracker.currFlux <= 1f)
        val overloadEnded = wasOverloaded && !overloadedNow
        wasVenting = ventingNow
        wasOverloaded = overloadedNow
        if (ventCompleted || overloadEnded) {
            floorRatio = 0f
            host.remove(this)
            return
        }
        enforceFloor()
        maintainHud()
    }

    override fun isHostValid(): Boolean = ship.isAlive && !ship.isHulk && engine.isEntityInPlay(ship)

    override fun onRemove() {
        floorRatio = 0f
    }

    private fun enforceFloor() {
        val tracker = ship.fluxTracker
        if (tracker.isOverloadedOrVenting) return
        val maxFlux = tracker.maxFlux
        if (maxFlux <= 0f) return
        val minHard = maxFlux * floorRatio
        if (tracker.hardFlux < minHard) {
            tracker.setHardFlux(minHard)
        }
        if (tracker.currFlux < minHard) {
            tracker.setCurrFlux(minHard)
        }
    }

    private fun maintainHud() {
        if (ship != engine.playerShip) return
        val pct = floor(floorRatio * 1000f) / 10f
        feedback.maintainPlayerStatus(
            engine,
            HUD_KEY,
            HUD_ICON,
            I18n[I18n.Categories.MOD, "ui.crystal.hard_flux_floor.title"],
            I18n.t(I18n.Categories.MOD, "ui.crystal.hard_flux_floor.desc", "pct" to pct),
            negative = true,
        )
    }

    companion object {
        const val BUFF_ID = "astd_crystal_hard_flux_floor"
        private const val MAX_FLOOR_RATIO = 0.60f
        private const val HUD_KEY = "astd_crystal_hard_flux_floor_status"
        private const val HUD_ICON = "graphics/hullmods/astd_lens_singularity_power.png"
        private val feedback: CombatFeedback = CombatFeedbackImpl
    }
}

private fun otherMultOf(stat: MutableStat, vararg excludedIds: String): Float {
    var percentSum = 0f
    for ((id, mod) in stat.percentMods) {
        if (id !in excludedIds) percentSum += mod.value
    }
    var mult = (1f + percentSum / 100f).coerceAtLeast(0.05f)
    for ((id, mod) in stat.multMods) {
        if (id !in excludedIds) mult *= mod.value
    }
    return mult
}

private fun otherMultOf(stat: StatBonus, vararg excludedIds: String): Float {
    var percentSum = 0f
    for ((id, mod) in stat.percentBonuses) {
        if (id !in excludedIds) percentSum += mod.value
    }
    var mult = (1f + percentSum / 100f).coerceAtLeast(0.05f)
    for ((id, mod) in stat.multBonuses) {
        if (id !in excludedIds) mult *= mod.value
    }
    return mult
}
