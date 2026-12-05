package cn.kasuminova.astd.combat.effect.crystal

import cn.kasuminova.astd.api.difficulty.ScalingEntry
import cn.kasuminova.astd.combat.effect.generic.CombatVfxBootstrap
import cn.kasuminova.astd.combat.effect.generic.ProjectileSpecOnFireDispatcher
import cn.kasuminova.astd.impl.combat.ExplosionStrikeImpl
import cn.kasuminova.astd.impl.combat.FullExplosionFalloffImpl
import cn.kasuminova.astd.impl.difficulty.DifficultyTuningImpl
import cn.kasuminova.astd.impl.render.CrystalPalette
import cn.kasuminova.astd.impl.render.CrystalVfxPrimitives
import cn.kasuminova.astd.renderer.boxutil.BoxUtilCombatVfx
import cn.kasuminova.astd.renderer.shader.base.ShaderHandle
import cn.kasuminova.astd.renderer.shader.crystal.CrystalMuzzleFireShader
import cn.kasuminova.astd.renderer.shader.crystal.CrystalNegentropyExplosionShader
import cn.kasuminova.astd.renderer.shader.crystal.CrystalNegentropyProjectileShader
import cn.kasuminova.astd.renderer.shader.crystal.PrismFocusReticleShader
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
        PrismFocusReticleShader.upsert(
            engine = engine,
            instanceId = fieldId,
            center = muzzle,
            facingDeg = weapon.currAngle,
            radius = 78f,
            chargeLevel = charge,
            alphaMult = 0.35f + 0.60f * charge,
            aspectFlat = 2.05f,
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
        val muzzle = Vector2f(weapon.getFirePoint(0) ?: projectile.location)
        CrystalMuzzleFireShader.emitBurst(
            engine = engine,
            muzzle = muzzle,
            facingDeg = projectile.facing,
            halfWidthWorld = 124f,
            durationSeconds = 0.38f,
            intensity = 0.96f,
            coreColor = CrystalMuzzleFireShader.ENTROPY_CORE,
            mainColor = CrystalMuzzleFireShader.ENTROPY_MAIN,
            deepColor = CrystalMuzzleFireShader.ENTROPY_DEEP,
        )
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

    private val warheadInstanceId = "hy_negentropy_warhead:" + System.identityHashCode(this)
    private var warheadHandle: ShaderHandle? = null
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
            removeWarhead(engine)
            done = true
            engine.removePlugin(this)
            return
        }

        if (!engine.isEntityInPlay(projectile) || projectile.isExpired || projectile.isFading) {
            removeWarhead(engine)
            NegentropyBlastDetonator.detonateOnce(engine, projectile, lastLoc, directTarget = null)
            done = true
            engine.removePlugin(this)
            return
        }
        lastLoc.set(projectile.location)
        warheadHandle = CrystalNegentropyProjectileShader.upsert(
            engine = engine,
            instanceId = warheadInstanceId,
            center = projectile.location,
            facing = projectile.facing,
            halfWidthWorld = WARHEAD_HALF_SIZE,
            halfHeightWorld = WARHEAD_HALF_SIZE,
        )
    }

    private fun removeWarhead(engine: CombatEngineAPI) {
        warheadHandle?.let { CrystalNegentropyProjectileShader.remove(engine, it) }
        warheadHandle = null
    }

    companion object {
        private const val WARHEAD_HALF_SIZE = 64f
    }
}

internal object NegentropyBlastDetonator {

    private const val DETONATED_KEY = "astd_hy_negentropy_blast_detonated"
    private const val BLAST_RADIUS = 260f
    val AOE_DAMAGE_RATIO = ScalingEntry(0.40f, 0.50f, 0.80f)
    private const val ENTROPY_STACKS = 3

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
        val source = projectile.source
        val owner = projectile.owner
        val aoeRatio = DifficultyTuningImpl.valueFor(AOE_DAMAGE_RATIO, owner == 0).coerceAtLeast(0f)
        val aoeDamage = panel * aoeRatio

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
                        entity.collisionRadius * 0.40f,
                        1.70f,
                        0.30f,
                        0.28f,
                        0.68f,
                        Color(CrystalPalette.ENTROPY_MAIN.red, CrystalPalette.ENTROPY_MAIN.green, CrystalPalette.ENTROPY_MAIN.blue, 96),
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

        spawnNegentropyExplosion(engine, center)
    }

    private fun spawnNegentropyExplosion(engine: CombatEngineAPI, center: Vector2f) {
        CrystalNegentropyExplosionShader.emit(
            engine = engine,
            center = center,
            radius = BLAST_RADIUS * 1.15f,
            durationSeconds = CrystalNegentropyExplosionShader.DEFAULT_DURATION_SECONDS,
        )
        CrystalVfxPrimitives.spawnDistortion(
            engine = engine,
            center = center,
            sizeIn = 36f,
            sizeFull = 185f,
            sizeOut = BLAST_RADIUS * 1.15f,
            powerIn = 0.45f,
            powerFull = 0.55f,
            powerOut = 0f,
            fadeIn = 0.14f,
            full = 0.14f,
            fadeOut = 0.38f,
        )
        CrystalVfxPrimitives.spawnMixedShardBurst(
            engine = engine,
            center = center,
            count = 24,
            speedMin = 110f,
            speedMax = 310f,
            sizeMin = 5.5f,
            sizeMax = 12f,
            coreColor = CrystalPalette.ENTROPY_CORE,
            fringeColor = CrystalPalette.ENTROPY_MAIN,
            durationFullLo = 0.16f,
            durationFullHi = 0.30f,
            fadeOut = 0.36f,
        )
        repeat(4) {
            val pos = MathUtils.getRandomPointInCircle(center, BLAST_RADIUS * 0.32f)
            val deg = Random.nextFloat() * 360f
            val rad = Math.toRadians(deg.toDouble())
            val vel = Vector2f(kotlin.math.cos(rad).toFloat() * 48f, kotlin.math.sin(rad).toFloat() * 48f)
            BoxUtilCombatVfx.addNebulaParticle(
                engine,
                pos,
                vel,
                72f + Random.nextFloat() * 36f,
                1.90f,
                0.34f,
                0.28f,
                1.10f,
                Color(CrystalPalette.ENTROPY_MAIN.red, CrystalPalette.ENTROPY_MAIN.green, CrystalPalette.ENTROPY_MAIN.blue, 96),
            )
        }
    }
}
