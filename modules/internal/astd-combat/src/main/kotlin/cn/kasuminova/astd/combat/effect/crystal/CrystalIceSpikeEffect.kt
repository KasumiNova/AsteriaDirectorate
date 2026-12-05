package cn.kasuminova.astd.combat.effect.crystal

import cn.kasuminova.astd.api.difficulty.ScalingEntry
import cn.kasuminova.astd.impl.combat.DcrDamageAttribution
import cn.kasuminova.astd.impl.difficulty.DifficultyTuningImpl
import cn.kasuminova.astd.impl.render.CrystalPalette
import cn.kasuminova.astd.impl.render.CrystalVfxPrimitives
import cn.kasuminova.astd.renderer.boxutil.BoxUtilCombatVfx
import cn.kasuminova.astd.renderer.boxutil.pool.PooledCombatVfx
import cn.kasuminova.astd.renderer.boxutil.pool.SpriteLease
import cn.kasuminova.astd.renderer.boxutil.pool.SpriteLeaseKey
import cn.kasuminova.astd.renderer.boxutil.pool.SpriteLeaseSpec
import cn.kasuminova.astd.renderer.shader.crystal.CrystalFractureWaveShader
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.BaseEveryFrameCombatPlugin
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.CombatEngineLayers
import com.fs.starfarer.api.combat.CombatEntityAPI
import com.fs.starfarer.api.combat.DamageType
import com.fs.starfarer.api.combat.DamagingProjectileAPI
import com.fs.starfarer.api.combat.OnHitEffectPlugin
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.listeners.ApplyDamageResultAPI
import com.fs.starfarer.api.input.InputEventAPI
import com.fs.starfarer.api.util.IntervalUtil
import com.fs.starfarer.api.util.Misc
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class CrystalIceSpikeOnHitEffect : OnHitEffectPlugin {

    override fun onHit(
        projectile: DamagingProjectileAPI,
        target: CombatEntityAPI,
        point: Vector2f?,
        shieldHit: Boolean,
        damageResult: ApplyDamageResultAPI,
        engine: CombatEngineAPI,
    ) {
        if (engine.isPaused) return
        val hitPoint = Vector2f(point ?: projectile.location ?: return)
        val ship = target as? ShipAPI ?: return
        if (!ship.isAlive || ship.isHulk) return

        CrystalStatusAccess.addEntropyFreeze(ship, engine, ENTROPY_STACKS_ON_HIT)

        if (shieldHit) {
            CrystalFractureWaveShader.emit(
                engine = engine,
                center = hitPoint,
                radius = 44f,
                durationSeconds = 0.28f,
                coreColor = CrystalPalette.ENTROPY_CORE,
                accentColor = CrystalPalette.ENTROPY_MAIN,
                alphaMult = 0.72f,
                ringCount = 1f,
                thickness = 0.16f,
            )
            CrystalVfxPrimitives.spawnHexShardBurst(
                engine = engine,
                center = hitPoint,
                count = 7,
                speedMin = 70f,
                speedMax = 165f,
                sizeMin = 4f,
                sizeMax = 8f,
                coreColor = CrystalPalette.ENTROPY_CORE,
                fringeColor = CrystalPalette.ENTROPY_MAIN,
                durationFullLo = 0.08f,
                durationFullHi = 0.18f,
                fadeOut = 0.22f,
                spreadCenterDeg = projectile.facing + 180f,
                spreadHalfAngleDeg = 60f,
            )
            return
        }

        val panelDamage = projectile.damageAmount.coerceAtLeast(1f)
        val sourceOwner = projectile.owner
        engine.addPlugin(
            AttachedCrystalIceSpikePlugin(
                ship = ship,
                source = projectile.source,
                sourceOwner = sourceOwner,
                hitPoint = hitPoint,
                spikeFacingDeg = projectile.facing,
                panelDamage = panelDamage,
                weaponDisplayName = projectile.weapon?.displayName,
            ),
        )
    }

    companion object {
        private const val ENTROPY_STACKS_ON_HIT = 1
        val TICK_DAMAGE_RATIO = ScalingEntry(0.40f, 0.50f, 0.80f)
    }
}

private class AttachedCrystalIceSpikePlugin(
    private val ship: ShipAPI,
    private val source: ShipAPI?,
    private val sourceOwner: Int,
    hitPoint: Vector2f,
    spikeFacingDeg: Float,
    private val panelDamage: Float,
    private val weaponDisplayName: String?,
) : BaseEveryFrameCombatPlugin() {

    private val initialShipFacing: Float = ship.facing
    private val localOffset: Vector2f = toLocalOffset(ship.location, initialShipFacing, hitPoint)
    private val relativeSpikeFacing: Float = Misc.getAngleDiff(initialShipFacing, spikeFacingDeg)

    private var elapsed: Float = 0f
    private var ticksCompleted: Int = 0
    private var pulseBoost: Float = 0f
    private var done: Boolean = false
    private var spriteLease: SpriteLease? = null
    private val mistInterval = IntervalUtil(0.24f, 0.36f)

    override fun advance(amount: Float, events: MutableList<InputEventAPI>?) {
        if (done) return
        val engine = Global.getCombatEngine() ?: run {
            finish(null, shatter = false)
            return
        }
        if (engine.isPaused) return

        if (!ship.isAlive || ship.isHulk || !engine.isEntityInPlay(ship)) {
            finish(engine, shatter = true)
            return
        }

        elapsed += amount
        pulseBoost = (pulseBoost - amount * 3.5f).coerceAtLeast(0f)

        val worldPos = toWorldPoint(ship.location, ship.facing, localOffset)
        val worldFacing = BoxUtilCombatVfx.normalizeFacingDeg(ship.facing + relativeSpikeFacing)
        syncAttachedSprite(engine, worldPos, worldFacing)

        mistInterval.advance(amount)
        if (mistInterval.intervalElapsed()) {
            BoxUtilCombatVfx.addNebulaParticle(
                engine,
                worldPos,
                Vector2f(ship.velocity.x * 0.4f, ship.velocity.y * 0.4f),
                20f,
                1.3f,
                0.15f,
                0.35f,
                0.55f,
                Color(CrystalPalette.ENTROPY_MAIN.red, CrystalPalette.ENTROPY_MAIN.green, CrystalPalette.ENTROPY_MAIN.blue, 95),
            )
        }

        while (ticksCompleted < TOTAL_TICKS && elapsed >= (ticksCompleted + 1) * TICK_INTERVAL) {
            ticksCompleted++
            triggerTick(engine, worldPos, worldFacing)
            if (!ship.isAlive || ship.isHulk) {
                finish(engine, shatter = true)
                return
            }
        }

        if (elapsed >= ATTACH_DURATION) {
            finish(engine, shatter = true)
        }
    }

    private fun triggerTick(engine: CombatEngineAPI, worldPos: Vector2f, worldFacing: Float) {
        val ratio = DifficultyTuningImpl.valueFor(CrystalIceSpikeOnHitEffect.TICK_DAMAGE_RATIO, sourceOwner == 0).coerceAtLeast(0f)
        val baseTickDamage = panelDamage * ratio
        val armorEquivalent = computeDoublePierceDamage(ship, worldPos, baseTickDamage)
        engine.applyDamage(
            ship,
            Vector2f(worldPos),
            armorEquivalent,
            DamageType.ENERGY,
            0f,
            true,
            false,
            source,
            false,
        )
        DcrDamageAttribution.clarify(source, ship, DamageType.ENERGY, armorEquivalent, 0f, weaponDisplayName)
        CrystalStatusAccess.addChill(ship, engine, 1)

        pulseBoost = 1f
        CrystalFractureWaveShader.emit(
            engine = engine,
            center = worldPos,
            radius = 34f,
            durationSeconds = 0.28f,
            coreColor = CrystalPalette.CHILL_CORE,
            accentColor = CrystalPalette.ENTROPY_MAIN,
            alphaMult = 0.78f,
            ringCount = 1f,
            thickness = 0.18f,
        )
        CrystalVfxPrimitives.spawnHexShardBurst(
            engine = engine,
            center = worldPos,
            count = 7,
            speedMin = 45f,
            speedMax = 120f,
            sizeMin = 4f,
            sizeMax = 7.5f,
            coreColor = CrystalPalette.CHILL_CORE,
            fringeColor = CrystalPalette.CHILL_MAIN,
            durationFullLo = 0.08f,
            durationFullHi = 0.16f,
            fadeOut = 0.22f,
            spreadCenterDeg = worldFacing + 180f,
            spreadHalfAngleDeg = 95f,
        )
        val arcEnd = Vector2f(
            worldPos.x + (Random.nextFloat() - 0.5f) * 32f,
            worldPos.y + (Random.nextFloat() - 0.5f) * 32f,
        )
        engine.spawnEmpArcVisual(worldPos, ship, arcEnd, ship, 4f, CrystalPalette.CHILL_MAIN, CrystalPalette.CHILL_CORE)
    }

    private fun syncAttachedSprite(engine: CombatEngineAPI, worldPos: Vector2f, worldFacing: Float) {
        var lease = spriteLease
        if (lease == null || !lease.active || lease.entity.hasDelete()) {
            lease = PooledCombatVfx.checkoutSprite(
                engine,
                ATTACHED_SPIKE_POOL_KEY,
                SpriteLeaseSpec(
                    spritePath = CrystalPalette.TEX_BOLT_SPEAR,
                    location = worldPos,
                    facingDeg = worldFacing,
                    bindEmissive = true,
                    baseSizeHalfWidth = SPIKE_LENGTH * 0.5f,
                    baseSizeHalfHeight = SPIKE_WIDTH * 0.5f,
                    color = CrystalPalette.ENTROPY_CORE,
                    emissiveColor = CrystalPalette.ENTROPY_MAIN,
                    glowPower = 0.55f,
                    watchdogHeartbeat = 0.18f,
                    watchdogFadeOut = 0.12f,
                ),
            )
            if (lease == null) {
                log.warn("[ASTD] 逆熵冰锥实体附着租约检出失败，跳过实体冰锥渲染")
                return
            }
            spriteLease = lease
        }
        val entity = lease.entity
        // 实体冰锥半埋入舰体，沿朝向回退 25% 长度
        val rad = Math.toRadians(worldFacing.toDouble())
        val anchor = Vector2f(
            worldPos.x - cos(rad).toFloat() * (SPIKE_LENGTH * 0.28f),
            worldPos.y - sin(rad).toFloat() * (SPIKE_LENGTH * 0.28f),
        )
        val scale = 1f + pulseBoost * 0.28f
        entity.setStateVanilla(anchor, worldFacing)
        entity.setBaseSizePerTiles(SPIKE_LENGTH * 0.5f * scale, SPIKE_WIDTH * 0.5f * scale)
        val mat = entity.materialData
        val glowColor = if (pulseBoost > 0.2f) CrystalPalette.CHILL_CORE else CrystalPalette.ENTROPY_MAIN
        mat.setColor(if (pulseBoost > 0.2f) Color.WHITE else CrystalPalette.ENTROPY_CORE)
        mat.setEmissiveColor(glowColor)
        lease.touch()
    }

    private fun finish(engine: CombatEngineAPI?, shatter: Boolean) {
        if (done) return
        done = true
        spriteLease?.release(0.08f)
        spriteLease = null
        if (engine != null) {
            if (shatter) {
                val pos = toWorldPoint(ship.location, ship.facing, localOffset)
                CrystalVfxPrimitives.spawnHexShardBurst(
                    engine = engine,
                    center = pos,
                    count = 10,
                    speedMin = 55f,
                    speedMax = 145f,
                    sizeMin = 4.5f,
                    sizeMax = 8.5f,
                    coreColor = CrystalPalette.ENTROPY_CORE,
                    fringeColor = CrystalPalette.ENTROPY_MAIN,
                    durationFullLo = 0.10f,
                    durationFullHi = 0.20f,
                    fadeOut = 0.26f,
                )
            }
            engine.removePlugin(this)
        }
    }

    private fun computeDoublePierceDamage(ship: ShipAPI, point: Vector2f, baseDamage: Float): Float {
        val grid = ship.armorGrid ?: return baseDamage
        val cell = grid.getCellAtLocation(point) ?: return baseDamage
        val armor = grid.getArmorValue(cell[0], cell[1]).coerceAtLeast(0f)
        return CrystalWeaponMath.doubleArmorPierceEquivalentDamage(baseDamage, armor)
    }

    companion object {
        private val log = Global.getLogger(AttachedCrystalIceSpikePlugin::class.java)
        private const val ATTACH_DURATION = 3.0f
        private const val TICK_INTERVAL = 1.0f
        private const val TOTAL_TICKS = 3
        private const val SPIKE_LENGTH = 26f
        private const val SPIKE_WIDTH = 9f

        private val ATTACHED_SPIKE_POOL_KEY = SpriteLeaseKey(
            layer = CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER,
            textureKey = CrystalPalette.TEX_BOLT_SPEAR,
            additive = false,
            instanced = false,
            capacity = 64,
            maxCapacity = 4096,
        )

        private fun toLocalOffset(shipLoc: Vector2f, shipFacingDeg: Float, worldPoint: Vector2f): Vector2f {
            val dx = worldPoint.x - shipLoc.x
            val dy = worldPoint.y - shipLoc.y
            val rad = Math.toRadians(-shipFacingDeg.toDouble())
            val c = cos(rad).toFloat()
            val s = sin(rad).toFloat()
            return Vector2f(dx * c - dy * s, dx * s + dy * c)
        }

        private fun toWorldPoint(shipLoc: Vector2f, shipFacingDeg: Float, local: Vector2f): Vector2f {
            val rad = Math.toRadians(shipFacingDeg.toDouble())
            val c = cos(rad).toFloat()
            val s = sin(rad).toFloat()
            return Vector2f(
                shipLoc.x + local.x * c - local.y * s,
                shipLoc.y + local.x * s + local.y * c,
            )
        }
    }
}
