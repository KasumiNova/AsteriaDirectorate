package cn.kasuminova.astd.combat.effect.crystal

import cn.kasuminova.astd.combat.effect.generic.CombatVfxBootstrap
import cn.kasuminova.astd.combat.effect.generic.ProjectileSpecOnFireDispatcher
import cn.kasuminova.astd.impl.combat.ExplosionStrikeImpl
import cn.kasuminova.astd.impl.combat.FullExplosionFalloffImpl
import cn.kasuminova.astd.impl.render.CrystalPalette
import cn.kasuminova.astd.impl.render.CrystalVfxPrimitives
import cn.kasuminova.astd.renderer.boxutil.BoxUtilCombatVfx
import cn.kasuminova.astd.renderer.effect.explosion.RiftExplosionPalette
import cn.kasuminova.astd.renderer.effect.explosion.RiftExplosionVfx
import cn.kasuminova.astd.renderer.shader.crystal.CrystalFractureWaveShader
import cn.kasuminova.astd.renderer.shader.crystal.NegentropyCollapseFieldShader
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.BaseEveryFrameCombatPlugin
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.CombatEntityAPI
import com.fs.starfarer.api.combat.DamageType
import com.fs.starfarer.api.combat.DamagingProjectileAPI
import com.fs.starfarer.api.combat.EveryFrameWeaponEffectPlugin
import com.fs.starfarer.api.combat.MissileAPI
import com.fs.starfarer.api.combat.OnFireEffectPlugin
import com.fs.starfarer.api.combat.OnHitEffectPlugin
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.WeaponAPI
import com.fs.starfarer.api.combat.listeners.ApplyDamageResultAPI
import com.fs.starfarer.api.input.InputEventAPI
import com.fs.starfarer.api.util.IntervalUtil
import org.lazywizard.lazylib.MathUtils
import org.lazywizard.lazylib.combat.CombatUtils
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import java.util.IdentityHashMap
import kotlin.math.hypot
import kotlin.random.Random

class CrystalNegentropyBlastWeaponEffect : EveryFrameWeaponEffectPlugin {

    private val fieldId = "hy_negentropy_charge:" + System.identityHashCode(this)
    private val arcInterval = IntervalUtil(0.08f, 0.14f)

    override fun advance(amount: Float, engine: CombatEngineAPI, weapon: WeaponAPI) {
        CombatVfxBootstrap.ensureInstalled(engine)
        if (engine.isPaused || amount <= 0f) return
        val charge = weapon.chargeLevel.coerceIn(0f, 1f)
        if (!weapon.isFiring || weapon.cooldownRemaining > 0.01f || charge <= 0.04f) return

        val muzzle = weapon.getFirePoint(0) ?: weapon.location
        NegentropyCollapseFieldShader.upsert(
            engine = engine,
            instanceId = fieldId,
            center = muzzle,
            radius = 24f + 26f * charge,
            alphaMult = 0.35f + 0.60f * charge,
            pulse = charge,
            coreColor = CrystalPalette.ENTROPY_CORE,
            accentColor = CrystalPalette.ENTROPY_MAIN,
        )

        arcInterval.advance(amount)
        if (arcInterval.intervalElapsed()) {
            val from = MathUtils.getRandomPointOnCircumference(muzzle, 34f + 28f * (1f - charge * 0.4f))
            engine.spawnEmpArcVisual(from, null, muzzle, null, 6.5f, CrystalPalette.ENTROPY_MAIN, CrystalPalette.ENTROPY_CORE)
        }
    }
}

class CrystalNegentropyBlastOnFireEffect : OnFireEffectPlugin {

    private val dispatcher = ProjectileSpecOnFireDispatcher()

    override fun onFire(projectile: DamagingProjectileAPI, weapon: WeaponAPI, engine: CombatEngineAPI) {
        dispatcher.onFire(projectile, weapon, engine)
        engine.addPlugin(NegentropyBlastExpireWatcher(projectile))
    }
}

class CrystalNegentropyBlastOnHitEffect : OnHitEffectPlugin {

    override fun onHit(
        projectile: DamagingProjectileAPI,
        target: CombatEntityAPI,
        point: Vector2f?,
        shieldHit: Boolean,
        damageResult: ApplyDamageResultAPI,
        engine: CombatEngineAPI,
    ) {
        if (engine.isPaused) return
        val loc = Vector2f(point ?: projectile.location ?: return)
        NegentropyBlastDetonator.detonateOnce(engine, projectile, loc, directTarget = target)
    }
}

private class NegentropyBlastExpireWatcher(
    private val projectile: DamagingProjectileAPI,
) : BaseEveryFrameCombatPlugin() {

    private var lastLoc: Vector2f = Vector2f(projectile.location)
    private var done = false

    override fun advance(amount: Float, events: MutableList<InputEventAPI>?) {
        if (done) return
        val engine = Global.getCombatEngine() ?: run {
            done = true
            return
        }
        if (engine.isPaused) return

        if (NegentropyBlastDetonator.hasDetonated(engine, projectile)) {
            done = true
            engine.removePlugin(this)
            return
        }

        if (!engine.isEntityInPlay(projectile) || projectile.isExpired || projectile.isFading) {
            NegentropyBlastDetonator.detonateOnce(engine, projectile, lastLoc, directTarget = null)
            done = true
            engine.removePlugin(this)
            return
        }
        lastLoc.set(projectile.location)
    }
}

internal object NegentropyBlastDetonator {

    private const val DETONATED_KEY = "astd_hy_negentropy_blast_detonated"
    private const val BLAST_RADIUS = 260f
    private const val AOE_DAMAGE_RATIO = 0.50f
    private const val ENTROPY_STACKS = 3

    private val VOID_RIFT_PALETTE = RiftExplosionPalette(
        border = CrystalPalette.ENTROPY_MAIN,
        underglow = Color(45, 22, 96, 150),
        windup = CrystalPalette.ENTROPY_CORE,
        black = CrystalPalette.ENTROPY_VOID,
    )

    @Suppress("UNCHECKED_CAST")
    private fun detonatedOf(engine: CombatEngineAPI): IdentityHashMap<DamagingProjectileAPI, Boolean> =
        engine.customData.getOrPut(DETONATED_KEY) { IdentityHashMap<DamagingProjectileAPI, Boolean>() }
            as IdentityHashMap<DamagingProjectileAPI, Boolean>

    fun hasDetonated(engine: CombatEngineAPI, projectile: DamagingProjectileAPI): Boolean =
        detonatedOf(engine).containsKey(projectile)

    fun detonateOnce(
        engine: CombatEngineAPI,
        projectile: DamagingProjectileAPI,
        center: Vector2f,
        directTarget: CombatEntityAPI?,
    ) {
        if (detonatedOf(engine).put(projectile, true) != null) return

        val panel = projectile.damageAmount.coerceAtLeast(1f)
        val aoeDamage = panel * AOE_DAMAGE_RATIO
        val source = projectile.source
        val owner = projectile.owner

        val affectedShips = IdentityHashMap<ShipAPI, Boolean>()
        if (directTarget is ShipAPI && directTarget.isAlive && !directTarget.isHulk && directTarget.owner != owner) {
            affectedShips[directTarget] = true
        }

        val victims = ExplosionStrikeImpl.strike(
            engine = engine,
            center = center,
            radius = BLAST_RADIUS,
            damage = aoeDamage,
            damageType = DamageType.ENERGY,
            emp = 0f,
            source = source,
            owner = owner,
            falloff = FullExplosionFalloffImpl,
            victimFilter = { v: CombatEntityAPI -> v !== projectile && v !== source },
            playSound = false,
            weaponName = projectile.weapon?.displayName,
        )
        for (v in victims) {
            if (v is ShipAPI && v.isAlive && !v.isHulk && v.owner != owner) {
                affectedShips[v] = true
            }
        }

        // 推动周围非相位目标并施加 3 层熵冻结
        for (entity in CombatUtils.getEntitiesWithinRange(center, BLAST_RADIUS)) {
            if (entity === projectile || entity === source) continue
            if (entity !is ShipAPI && entity !is MissileAPI) continue
            if (entity is ShipAPI && (!entity.isAlive || entity.isHulk || entity.isPhased)) continue
            val dx = entity.location.x - center.x
            val dy = entity.location.y - center.y
            val centerDist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            val surfaceDist = (centerDist - entity.collisionRadius).coerceAtLeast(0f)
            val pushSpeed = CrystalWeaponMath.negentropyBlastPushSpeed(surfaceDist, BLAST_RADIUS, entity.mass)
            if (pushSpeed > 1f) {
                val ux = if (centerDist > 1e-2f) dx / centerDist else 1f
                val uy = if (centerDist > 1e-2f) dy / centerDist else 0f
                entity.velocity.x += ux * pushSpeed
                entity.velocity.y += uy * pushSpeed
                if (entity is ShipAPI && !entity.isFighter) {
                    BoxUtilCombatVfx.addNebulaParticle(
                        engine,
                        Vector2f(entity.location),
                        Vector2f(-ux * 40f, -uy * 40f),
                        entity.collisionRadius * 0.45f,
                        1.35f,
                        0.10f,
                        0.30f,
                        0.60f,
                        Color(CrystalPalette.ENTROPY_MAIN.red, CrystalPalette.ENTROPY_MAIN.green, CrystalPalette.ENTROPY_MAIN.blue, 110),
                    )
                }
            }
            if (entity is ShipAPI && entity.owner != owner) {
                affectedShips[entity] = true
            }
        }

        for (ship in affectedShips.keys) {
            CrystalStatusAccess.addEntropyFreeze(ship, engine, ENTROPY_STACKS)
        }

        spawnTwoBeatShockwave(engine, center, projectile.facing)
    }

    private fun spawnTwoBeatShockwave(engine: CombatEngineAPI, center: Vector2f, facingDeg: Float) {
        // 第 1 拍：瞬时冷缩内吸与紫黑暗核闪暗
        RiftExplosionVfx.riftExplosion(engine, center, radius = 42f, fadeOut = 0.55f, palette = VOID_RIFT_PALETTE)
        CrystalVfxPrimitives.spawnDistortion(
            engine = engine,
            center = center,
            sizeIn = 150f,
            sizeFull = 55f,
            sizeOut = 22f,
            powerIn = 0.35f,
            powerFull = 0.72f,
            powerOut = 0f,
            fadeIn = 0.02f,
            full = 0.05f,
            fadeOut = 0.06f,
        )
        // 第 2 拍：延迟 0.08s 爆发球面六方震爆与 1.2s 时间塌陷残域
        engine.addPlugin(NegentropySecondBeatPlugin(Vector2f(center), facingDeg))
    }

    private class NegentropySecondBeatPlugin(
        private val center: Vector2f,
        private val facingDeg: Float,
    ) : BaseEveryFrameCombatPlugin() {

        private var elapsed = 0f
        private var done = false

        override fun advance(amount: Float, events: MutableList<InputEventAPI>?) {
            if (done) return
            val engine = Global.getCombatEngine() ?: run {
                done = true
                return
            }
            if (engine.isPaused) return
            elapsed += amount
            if (elapsed < SECOND_BEAT_DELAY) return

            done = true
            CrystalFractureWaveShader.emit(
                engine = engine,
                center = center,
                radius = BLAST_RADIUS,
                durationSeconds = 0.58f,
                coreColor = CrystalPalette.ENTROPY_CORE,
                accentColor = CrystalPalette.ENTROPY_MAIN,
                alphaMult = 0.94f,
                ringCount = 2f,
                thickness = 0.16f,
            )
            NegentropyCollapseFieldShader.emit(
                engine = engine,
                center = center,
                radius = BLAST_RADIUS * 0.68f,
                durationSeconds = 1.25f,
                alphaMult = 0.78f,
                pulse = 0.65f,
                coreColor = CrystalPalette.ENTROPY_CORE,
                accentColor = CrystalPalette.ENTROPY_MAIN,
            )
            CrystalVfxPrimitives.spawnHexStarFlare(
                engine = engine,
                center = center,
                baseAngleDeg = facingDeg + 30f,
                lengthStart = 120f,
                lengthEnd = 290f,
                width = 16f,
                duration = 0.42f,
                coreColor = CrystalPalette.ENTROPY_CORE_ASTD,
                fringeColor = CrystalPalette.ENTROPY_MAIN_ASTD,
                coreDiscSize = 86f,
                glowPower = 0.24f,
            )
            CrystalVfxPrimitives.spawnDistortion(
                engine = engine,
                center = center,
                sizeIn = 40f,
                sizeFull = 175f,
                sizeOut = BLAST_RADIUS * 1.15f,
                powerIn = 0.65f,
                powerFull = 0.45f,
                powerOut = 0f,
                fadeIn = 0.04f,
                full = 0.14f,
                fadeOut = 0.36f,
            )
            CrystalVfxPrimitives.spawnHexShardBurst(
                engine = engine,
                center = center,
                count = 42,
                speedMin = 120f,
                speedMax = 340f,
                sizeMin = 6f,
                sizeMax = 14f,
                coreColor = CrystalPalette.ENTROPY_CORE,
                fringeColor = CrystalPalette.ENTROPY_MAIN,
                durationFullLo = 0.16f,
                durationFullHi = 0.32f,
                fadeOut = 0.36f,
            )
            repeat(6) {
                val pos = MathUtils.getRandomPointInCircle(center, BLAST_RADIUS * 0.35f)
                val deg = Random.nextFloat() * 360f
                val rad = Math.toRadians(deg.toDouble())
                val vel = Vector2f(kotlin.math.cos(rad).toFloat() * 55f, kotlin.math.sin(rad).toFloat() * 55f)
                BoxUtilCombatVfx.addNebulaParticle(
                    engine,
                    pos,
                    vel,
                    95f + Random.nextFloat() * 45f,
                    1.6f,
                    0.12f,
                    0.35f,
                    1.05f,
                    Color(CrystalPalette.ENTROPY_MAIN.red, CrystalPalette.ENTROPY_MAIN.green, CrystalPalette.ENTROPY_MAIN.blue, 125),
                )
            }
            engine.removePlugin(this)
        }

        companion object {
            private const val SECOND_BEAT_DELAY = 0.08f
        }
    }
}
