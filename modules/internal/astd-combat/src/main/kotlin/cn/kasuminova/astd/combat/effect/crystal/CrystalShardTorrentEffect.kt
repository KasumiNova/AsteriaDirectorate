package cn.kasuminova.astd.combat.effect.crystal

import cn.kasuminova.astd.api.difficulty.ScalingEntry
import cn.kasuminova.astd.combat.effect.generic.CombatVfxBootstrap
import cn.kasuminova.astd.combat.effect.generic.ProjectileSpecOnFireDispatcher
import cn.kasuminova.astd.impl.difficulty.DifficultyTuningImpl
import cn.kasuminova.astd.impl.render.CrystalPalette
import cn.kasuminova.astd.impl.render.CrystalVfxPrimitives
import cn.kasuminova.astd.renderer.boxutil.BoxUtilCombatVfx
import cn.kasuminova.astd.renderer.boxutil.pool.PooledCombatVfx
import cn.kasuminova.astd.renderer.shader.crystal.CrystalMuzzleFireShader
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.CombatEntityAPI
import com.fs.starfarer.api.combat.DamagingProjectileAPI
import com.fs.starfarer.api.combat.EveryFrameWeaponEffectPlugin
import com.fs.starfarer.api.combat.OnFireEffectPlugin
import com.fs.starfarer.api.combat.OnHitEffectPlugin
import com.fs.starfarer.api.combat.WeaponAPI
import com.fs.starfarer.api.combat.listeners.ApplyDamageResultAPI
import com.fs.starfarer.api.util.IntervalUtil
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class CrystalShardTorrentWeaponEffect : EveryFrameWeaponEffectPlugin {

    private val stripInterval = IntervalUtil(0.035f, 0.055f)
    private val lockoutMistInterval = IntervalUtil(0.22f, 0.34f)

    override fun advance(amount: Float, engine: CombatEngineAPI, weapon: WeaponAPI) {
        CombatVfxBootstrap.ensureInstalled(engine)
        if (engine.isPaused || amount <= 0f) return
        val ship = weapon.ship ?: return
        if (!ship.isAlive || ship.isHulk) return

        val plating = CrystalPlatingAccess.stateOf(ship)
        val blocked = if (plating != null && plating.maxPlating > 0f) {
            (plating.currentPlating / plating.maxPlating) < MIN_RESOURCE_RATIO
        } else {
            ship.hullLevel < MIN_RESOURCE_RATIO
        }

        if (blocked) {
            weapon.setForceNoFireOneFrame(true)
            if (weapon.cooldownRemaining < LOCKOUT_COOLDOWN) {
                weapon.setRemainingCooldownTo(LOCKOUT_COOLDOWN)
            }
            lockoutMistInterval.advance(amount)
            if (lockoutMistInterval.intervalElapsed()) {
                val muzzle = weapon.getFirePoint(0) ?: weapon.location
                BoxUtilCombatVfx.addNebulaParticle(
                    engine,
                    muzzle,
                    Vector2f(ship.velocity.x * 0.4f, ship.velocity.y * 0.4f),
                    18f,
                    1.2f,
                    0.15f,
                    0.35f,
                    0.5f,
                    Color(140, 175, 195, 70),
                )
            }
            return
        }

        if (weapon.isFiring || weapon.chargeLevel > 0.05f) {
            stripInterval.advance(amount)
            if (stripInterval.intervalElapsed()) {
                spawnShellPeelingIntake(engine, weapon, usingPlating = plating != null)
            }
        }
    }

    private fun spawnShellPeelingIntake(engine: CombatEngineAPI, weapon: WeaponAPI, usingPlating: Boolean) {
        val muzzle = weapon.getFirePoint(0) ?: weapon.location
        val facing = weapon.currAngle
        val sideSign = if (Random.nextBoolean()) 1f else -1f
        val sideDeg = facing + sideSign * (75f + Random.nextFloat() * 40f)
        val rad = Math.toRadians(sideDeg.toDouble())
        val dist = 20f + Random.nextFloat() * 16f
        val sx = muzzle.x + cos(rad).toFloat() * dist
        val sy = muzzle.y + sin(rad).toFloat() * dist
        val speed = dist / 0.14f
        val shardColor = if (usingPlating) CrystalPalette.CHILL_MAIN else HULL_PEEL_COLOR
        val emissive = if (usingPlating) CrystalPalette.CHILL_CORE else Color(210, 235, 255, 220)
        PooledCombatVfx.spawnSprite(
            engine = engine,
            key = CrystalVfxPrimitives.HEX_SHARD_POOL,
            x = sx,
            y = sy,
            velX = -cos(rad).toFloat() * speed,
            velY = -sin(rad).toFloat() * speed,
            facingDeg = BoxUtilCombatVfx.normalizeFacingDeg(sideDeg + 180f),
            turnRateDeg = sideSign * 260f,
            scaleX = 4.2f,
            scaleY = 2.2f,
            color = shardColor,
            emissiveColor = emissive,
            fadeIn = 0.02f,
            full = 0.08f,
            fadeOut = 0.06f,
        )
    }

    companion object {
        private const val MIN_RESOURCE_RATIO = 0.10f
        private const val LOCKOUT_COOLDOWN = 0.18f
        private val HULL_PEEL_COLOR = Color(145, 175, 200, 225)
    }
}

class CrystalShardTorrentOnFireEffect : OnFireEffectPlugin {

    private val dispatcher = ProjectileSpecOnFireDispatcher()

    override fun onFire(projectile: DamagingProjectileAPI, weapon: WeaponAPI, engine: CombatEngineAPI) {
        dispatcher.onFire(projectile, weapon, engine)
        val ship = weapon.ship ?: return
        val plating = CrystalPlatingAccess.stateOf(ship)
        val muzzle = weapon.getFirePoint(0) ?: projectile.location

        CrystalMuzzleFireShader.emitBurst(
            engine = engine,
            muzzle = muzzle,
            facingDeg = projectile.facing,
            halfWidthWorld = 54f,
            durationSeconds = 0.22f,
            intensity = 0.72f,
            coreColor = CrystalMuzzleFireShader.CHILL_CORE,
            mainColor = CrystalMuzzleFireShader.CHILL_MAIN,
            deepColor = CrystalMuzzleFireShader.CHILL_DEEP,
        )

        val isPlayer = ship.owner == 0
        if (plating != null && plating.maxPlating > 0f) {
            val minReserve = plating.maxPlating * 0.10f
            val available = (plating.currentPlating - minReserve).coerceAtLeast(0f)
            val mult = DifficultyTuningImpl.valueFor(PLATING_DAMAGE_MULT, isPlayer).coerceAtLeast(0f)
            val calc = CrystalWeaponMath.shardTorrentCostAndDamage(hasPlating = true, maxPoolValue = plating.maxPlating, damageMult = mult)
            val actualCost = if (available > 0f) plating.consumePlating(calc.cost.coerceAtMost(available)) else 0f
            projectile.damage.damage = (actualCost * mult).coerceAtLeast(1f)
            CrystalVfxPrimitives.spawnHexShardBurst(
                engine = engine,
                center = muzzle,
                count = 3,
                speedMin = 120f,
                speedMax = 240f,
                sizeMin = 3.5f,
                sizeMax = 6.5f,
                coreColor = CrystalPalette.CHILL_CORE,
                fringeColor = CrystalPalette.CHILL_MAIN,
                durationFullLo = 0.06f,
                durationFullHi = 0.12f,
                fadeOut = 0.16f,
                spreadCenterDeg = projectile.facing,
                spreadHalfAngleDeg = 22f,
            )
        } else {
            val mult = DifficultyTuningImpl.valueFor(HULL_DAMAGE_MULT, isPlayer).coerceAtLeast(0f)
            val calc = CrystalWeaponMath.shardTorrentCostAndDamage(hasPlating = false, maxPoolValue = ship.maxHitpoints, damageMult = mult)
            val minReserve = ship.maxHitpoints * 0.10f
            val removable = (ship.hitpoints - minReserve).coerceAtLeast(0f)
            val actualCost = calc.cost.coerceAtMost(removable)
            if (actualCost > 0f) {
                ship.hitpoints = (ship.hitpoints - actualCost).coerceAtLeast(1f)
            }
            projectile.damage.damage = (actualCost * mult).coerceAtLeast(1f)
            CrystalVfxPrimitives.spawnHexShardBurst(
                engine = engine,
                center = muzzle,
                count = 4,
                speedMin = 110f,
                speedMax = 220f,
                sizeMin = 4f,
                sizeMax = 7.5f,
                coreColor = Color(220, 240, 255, 255),
                fringeColor = Color(92, 118, 145, 235),
                durationFullLo = 0.08f,
                durationFullHi = 0.14f,
                fadeOut = 0.18f,
                spreadCenterDeg = projectile.facing,
                spreadHalfAngleDeg = 28f,
            )
        }
    }

    companion object {
        val PLATING_DAMAGE_MULT = ScalingEntry(1.75f, 2.00f, 2.75f)
        val HULL_DAMAGE_MULT = ScalingEntry(1.25f, 1.50f, 2.25f)
    }
}

class CrystalShardTorrentOnHitEffect : OnHitEffectPlugin {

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
        val backFacing = projectile.facing + 180f
        CrystalVfxPrimitives.spawnHexShardBurst(
            engine = engine,
            center = loc,
            count = if (shieldHit) 7 else 5,
            speedMin = 95f,
            speedMax = 240f,
            sizeMin = 4f,
            sizeMax = 8.5f,
            coreColor = CrystalPalette.CHILL_CORE,
            fringeColor = CrystalPalette.CHILL_MAIN,
            durationFullLo = 0.08f,
            durationFullHi = 0.16f,
            fadeOut = 0.22f,
            spreadCenterDeg = backFacing,
            spreadHalfAngleDeg = 68f,
        )
        engine.addHitParticle(loc, Vector2f(), if (shieldHit) 32f else 24f, 0.9f, 0.10f, CrystalPalette.CHILL_CORE)
    }
}
