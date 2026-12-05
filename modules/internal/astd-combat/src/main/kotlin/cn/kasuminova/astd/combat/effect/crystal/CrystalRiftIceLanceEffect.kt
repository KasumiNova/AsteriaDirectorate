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
import cn.kasuminova.astd.renderer.boxutil.pool.PooledCombatVfx
import cn.kasuminova.astd.renderer.boxutil.pool.TrailLeaseEnvelope
import cn.kasuminova.astd.renderer.boxutil.pool.TrailLeaseSpec
import cn.kasuminova.astd.renderer.shader.base.ShaderHandle
import cn.kasuminova.astd.renderer.shader.crystal.CrystalConeShockwaveShader
import cn.kasuminova.astd.renderer.shader.crystal.CrystalMuzzleFireShader
import cn.kasuminova.astd.renderer.shader.crystal.CrystalRiftIceLanceChargeShader
import cn.kasuminova.astd.renderer.shader.crystal.CrystalRiftIceLanceProjectileShader
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.BaseEveryFrameCombatPlugin
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.CombatEntityAPI
import com.fs.starfarer.api.combat.DamageType
import com.fs.starfarer.api.combat.DamagingProjectileAPI
import com.fs.starfarer.api.combat.EveryFrameWeaponEffectPlugin
import com.fs.starfarer.api.combat.OnFireEffectPlugin
import com.fs.starfarer.api.combat.OnHitEffectPlugin
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.WeaponAPI
import com.fs.starfarer.api.combat.listeners.ApplyDamageResultAPI
import com.fs.starfarer.api.input.InputEventAPI
import com.fs.starfarer.api.util.IntervalUtil
import org.lazywizard.lazylib.MathUtils
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class CrystalRiftIceLanceWeaponEffect : EveryFrameWeaponEffectPlugin {

    private val chargeInstanceId = "hy_rift_lance_charge:" + System.identityHashCode(this)
    private var chargeHandle: ShaderHandle? = null
    private val chargeArcInterval = IntervalUtil(0.14f, 0.22f)

    override fun advance(amount: Float, engine: CombatEngineAPI, weapon: WeaponAPI) {
        CombatVfxBootstrap.ensureInstalled(engine)
        if (engine.isPaused || amount <= 0f) return
        val charge = weapon.chargeLevel.coerceIn(0f, 1f)
        if (!weapon.isFiring || weapon.cooldownRemaining > 0.01f || charge <= 0.02f || charge >= 0.995f) {
            releaseChargeVisual(engine)
            return
        }

        val muzzle = weapon.getFirePoint(0) ?: weapon.location
        val facing = weapon.currAngle
        val rad = Math.toRadians(facing.toDouble())
        val ux = cos(rad).toFloat()
        val uy = sin(rad).toFloat()

        chargeHandle = CrystalRiftIceLanceChargeShader.upsert(
            engine = engine,
            instanceId = chargeInstanceId,
            muzzle = muzzle,
            facingDeg = facing,
            chargeLevel = charge,
            halfWidthWorld = CrystalRiftIceLanceChargeShader.DEFAULT_HALF_WIDTH,
            halfHeightWorld = CrystalRiftIceLanceChargeShader.DEFAULT_HALF_HEIGHT,
        )

        chargeArcInterval.advance(amount)
        if (chargeArcInterval.intervalElapsed()) {
            val from = MathUtils.getRandomPointOnCircumference(muzzle, 48f * (1.25f - charge * 0.45f))
            val tip = Vector2f(muzzle.x + ux * (68f * charge), muzzle.y + uy * (68f * charge))
            engine.spawnEmpArcVisual(from, null, tip, null, 6.5f, CrystalPalette.CHILL_MAIN, CrystalPalette.CHILL_CORE)
        }
    }

    private fun releaseChargeVisual(engine: CombatEngineAPI) {
        chargeHandle?.let { CrystalRiftIceLanceChargeShader.remove(engine, it) }
        chargeHandle = null
    }
}

class CrystalRiftIceLanceOnFireEffect : OnFireEffectPlugin {

    private val dispatcher = ProjectileSpecOnFireDispatcher()

    override fun onFire(projectile: DamagingProjectileAPI, weapon: WeaponAPI, engine: CombatEngineAPI) {
        dispatcher.onFire(projectile, weapon, engine)
        engine.addPlugin(RiftIceLanceWarheadPlugin(projectile))

        val muzzle = Vector2f(weapon.getFirePoint(0) ?: projectile.location)
        val facing = projectile.facing

        CrystalVfxPrimitives.spawnDistortion(
            engine = engine,
            center = muzzle,
            sizeIn = 55f,
            sizeFull = 135f,
            sizeOut = 215f,
            powerIn = 0.25f,
            powerFull = 0.42f,
            powerOut = 0f,
            fadeIn = 0.08f,
            full = 0.22f,
            fadeOut = 0.42f,
        )
        CrystalMuzzleFireShader.emitBurst(
            engine = engine,
            muzzle = muzzle,
            facingDeg = facing,
            halfWidthWorld = 148f,
            durationSeconds = 0.42f,
            intensity = 1.05f,
            coreColor = CrystalMuzzleFireShader.CHILL_CORE,
            mainColor = CrystalMuzzleFireShader.CHILL_MAIN,
            deepColor = CrystalMuzzleFireShader.CHILL_DEEP,
        )
        CrystalConeShockwaveShader.emit(
            engine = engine,
            origin = muzzle,
            facingDeg = facing,
            length = 260f,
            coneHalfAngleDeg = 28f,
            durationSeconds = 0.42f,
            shardBoost = 0.65f,
        )
    }
}

private class RiftIceLanceWarheadPlugin(
    private val projectile: DamagingProjectileAPI,
) : BaseEveryFrameCombatPlugin() {

    private val warheadInstanceId = "hy_rift_lance_warhead:" + System.identityHashCode(this)
    private var warheadHandle: ShaderHandle? = null
    private var done = false

    override fun advance(amount: Float, events: MutableList<InputEventAPI>?) {
        if (done) return
        val engine = Global.getCombatEngine() ?: run {
            done = true
            return
        }
        if (engine.isPaused) return

        if (!engine.isEntityInPlay(projectile) || projectile.isExpired || projectile.isFading || projectile.didDamage()) {
            removeWarhead(engine)
            done = true
            engine.removePlugin(this)
            return
        }

        val facing = projectile.facing
        val rad = Math.toRadians(facing.toDouble())
        val loc = projectile.location
        // Shader 矛尖在 v_uv.x = 0.90（距中心 +96su），中心后移 80su 使矛尖探出弹体前沿 16su 并向后衔接原版 Trail。
        val center = Vector2f(
            loc.x - cos(rad).toFloat() * CENTER_BACK_OFFSET,
            loc.y - sin(rad).toFloat() * CENTER_BACK_OFFSET,
        )
        warheadHandle = CrystalRiftIceLanceProjectileShader.upsert(
            engine = engine,
            instanceId = warheadInstanceId,
            center = center,
            facing = facing,
            halfWidthWorld = WARHEAD_HALF_WIDTH,
            halfHeightWorld = WARHEAD_HALF_HEIGHT,
        )
    }

    private fun removeWarhead(engine: CombatEngineAPI) {
        warheadHandle?.let { CrystalRiftIceLanceProjectileShader.remove(engine, it) }
        warheadHandle = null
    }

    companion object {
        private const val WARHEAD_HALF_WIDTH = 120f
        private const val WARHEAD_HALF_HEIGHT = 45f
        private const val CENTER_BACK_OFFSET = 80f
    }
}

class CrystalRiftIceLanceOnHitEffect : OnHitEffectPlugin {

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
        val facing = projectile.facing

        val ship = target as? ShipAPI
        val owner = projectile.owner
        val damagePerStack = DifficultyTuningImpl.valueFor(DETONATE_DAMAGE_PER_STACK, owner == 0).coerceAtLeast(0f)
        val chillStacks = if (ship != null && ship.isAlive && !ship.isHulk) CrystalStatusAccess.chillStacks(ship) else 0
        val detonate = CrystalWeaponMath.riftIceLanceDetonate(chillStacks, damagePerStack)

        spawnStandardImpact(engine, hitPoint, facing, triggeredDetonate = detonate.triggered)

        if (!detonate.triggered || ship == null) return

        val consumed = CrystalStatusAccess.consumeChill(ship, detonate.consumedStacks)
        if (consumed <= 0) return

        val aoeDamage = consumed * damagePerStack
        val scale = (1.0f + ((consumed - 5f) / 20f).coerceIn(0f, 0.8f))
        val coneRange = DETONATE_CONICAL_BASE_RANGE * (0.85f + 0.25f * scale)
        val source = projectile.source

        ExplosionStrikeImpl.strike(
            engine = engine,
            center = hitPoint,
            radius = coneRange,
            damage = aoeDamage,
            damageType = DamageType.ENERGY,
            emp = 0f,
            source = source,
            owner = owner,
            falloff = FullExplosionFalloffImpl,
            victimFilter = { v: CombatEntityAPI ->
                v !== projectile && v !== source && (
                    v === ship || CrystalWeaponMath.isWithinConeShockwave(
                        originX = hitPoint.x,
                        originY = hitPoint.y,
                        facingDeg = facing,
                        coneRange = coneRange,
                        halfAngleDeg = DETONATE_CONE_HALF_ANGLE_DEG,
                        targetX = v.location.x,
                        targetY = v.location.y,
                        targetRadius = v.collisionRadius,
                    )
                )
            },
            playSound = false,
            weaponName = projectile.weapon?.displayName,
        )

        spawnChillDetonationVfx(engine, hitPoint, facing, coneRange, consumed, scale)
    }

    private fun spawnStandardImpact(
        engine: CombatEngineAPI,
        hitPoint: Vector2f,
        facingDeg: Float,
        triggeredDetonate: Boolean,
    ) {
        if (!triggeredDetonate) {
            CrystalConeShockwaveShader.emit(
                engine = engine,
                origin = hitPoint,
                facingDeg = facingDeg,
                length = 230f,
                coneHalfAngleDeg = 32f,
                durationSeconds = 0.45f,
                shardBoost = 0.80f,
            )
        }
        PooledCombatVfx.checkoutTrail(
            engine,
            CrystalVfxPrimitives.CLEAVAGE_BLADE_POOL_KEY,
            TrailLeaseSpec(
                location = hitPoint,
                facingDeg = facingDeg,
                nodes = listOf(Vector2f(195f, 0f), Vector2f(0f, 0f)),
                startWidth = 6f,
                endWidth = 28f,
                coreColor = CrystalPalette.CHILL_CORE,
                fringeColor = CrystalPalette.CHILL_MAIN,
                startAlpha = 0.20f,
                endAlpha = 0.95f,
                startEmissiveAlpha = 0.6f,
                endEmissiveAlpha = 1.8f,
                fillStartAlpha = 0f,
                fillStartFactor = 0.25f,
                fillEndAlpha = 0f,
                fillEndFactor = 0.90f,
                envelope = TrailLeaseEnvelope(0f, 0.06f, 0.22f),
            ),
        )
        CrystalVfxPrimitives.spawnHexStarFlare(
            engine = engine,
            center = hitPoint,
            baseAngleDeg = facingDeg,
            lengthStart = 85f,
            lengthEnd = 175f,
            width = 13f,
            duration = 0.32f,
            coreColor = CrystalPalette.CHILL_CORE_ASTD,
            fringeColor = CrystalPalette.CHILL_MAIN_ASTD,
            coreDiscSize = 54f,
            glowPower = 0.24f,
        )
        CrystalVfxPrimitives.spawnMixedShardBurst(
            engine = engine,
            center = hitPoint,
            count = 18,
            speedMin = 110f,
            speedMax = 310f,
            sizeMin = 5f,
            sizeMax = 11f,
            coreColor = CrystalPalette.CHILL_CORE,
            fringeColor = CrystalPalette.CHILL_MAIN,
            durationFullLo = 0.14f,
            durationFullHi = 0.26f,
            fadeOut = 0.32f,
            spreadCenterDeg = facingDeg,
            spreadHalfAngleDeg = 38f,
        )
        if (!triggeredDetonate) {
            CrystalVfxPrimitives.spawnDistortion(
                engine = engine,
                center = hitPoint,
                sizeIn = 20f,
                sizeFull = 76f,
                sizeOut = 148f,
                powerIn = 0f,
                powerFull = 0.40f,
                powerOut = 0f,
                fadeIn = 0.03f,
                full = 0.06f,
                fadeOut = 0.22f,
            )
        }
    }

    private fun spawnChillDetonationVfx(
        engine: CombatEngineAPI,
        origin: Vector2f,
        facingDeg: Float,
        coneRange: Float,
        consumedStacks: Int,
        scale: Float,
    ) {
        val rad = Math.toRadians(facingDeg.toDouble())
        val ux = cos(rad).toFloat()
        val uy = sin(rad).toFloat()

        // 1. 70° 大范围晶格碎裂锥状冲击波 Shader
        CrystalConeShockwaveShader.emit(
            engine = engine,
            origin = origin,
            facingDeg = facingDeg,
            length = coneRange * 1.08f,
            coneHalfAngleDeg = DETONATE_CONE_HALF_ANGLE_DEG,
            durationSeconds = 0.65f,
            shardBoost = 1.25f,
            intensity = 1.05f,
        )

        // 2. 命中顶点六芒冷耀斑
        CrystalVfxPrimitives.spawnHexStarFlare(
            engine = engine,
            center = origin,
            baseAngleDeg = facingDeg,
            lengthStart = 120f * scale,
            lengthEnd = 280f * scale,
            width = 18f * scale,
            duration = 0.48f,
            coreColor = CrystalPalette.CHILL_CORE_ASTD,
            fringeColor = CrystalPalette.CHILL_MAIN_ASTD,
            coreDiscSize = 86f * scale,
            glowPower = 0.26f,
            flicker = true,
        )

        // 3. 沿冲击方向偏前的外扩空间扭曲波
        val distortionCenter = Vector2f(origin.x + ux * (coneRange * 0.22f), origin.y + uy * (coneRange * 0.22f))
        CrystalVfxPrimitives.spawnDistortion(
            engine = engine,
            center = distortionCenter,
            sizeIn = 44f,
            sizeFull = coneRange * 0.56f,
            sizeOut = coneRange * 0.96f,
            powerIn = 0.72f,
            powerFull = 0.50f,
            powerOut = 0f,
            fadeIn = 0.05f,
            full = 0.18f,
            fadeOut = 0.40f,
        )

        // 4. 沿 70° 扇面喷射的高速三角+六边形混合冰晶碎屑
        val shardCount = (36 + consumedStacks * 2).coerceAtMost(84)
        CrystalVfxPrimitives.spawnMixedShardBurst(
            engine = engine,
            center = origin,
            count = shardCount,
            speedMin = 120f,
            speedMax = 440f * scale,
            sizeMin = 5.5f,
            sizeMax = 14f * scale.coerceAtMost(1.30f),
            coreColor = CrystalPalette.CHILL_CORE,
            fringeColor = CrystalPalette.CHILL_MAIN,
            durationFullLo = 0.18f,
            durationFullHi = 0.36f,
            fadeOut = 0.40f,
            spreadCenterDeg = facingDeg,
            spreadHalfAngleDeg = DETONATE_CONE_HALF_ANGLE_DEG,
        )

        // 5. 沿锥形柔和淡入膨胀的低温星云残雾
        val nebulaCount = (5 + consumedStacks / 5).coerceAtMost(10)
        repeat(nebulaCount) {
            val deg = facingDeg + (Random.nextFloat() * 2f - 1f) * DETONATE_CONE_HALF_ANGLE_DEG * 0.92f
            val rAng = Math.toRadians(deg.toDouble())
            val dist = coneRange * (0.08f + Random.nextFloat() * 0.58f)
            val pos = Vector2f(origin.x + cos(rAng).toFloat() * dist, origin.y + sin(rAng).toFloat() * dist)
            val spd = 45f + Random.nextFloat() * 85f
            val vel = Vector2f(cos(rAng).toFloat() * spd, sin(rAng).toFloat() * spd)
            BoxUtilCombatVfx.addNebulaParticle(
                engine,
                pos,
                vel,
                (52f + Random.nextFloat() * 38f) * scale,
                1.95f,
                0.34f,
                0.30f,
                1.25f + Random.nextFloat() * 0.55f,
                Color(CrystalPalette.CHILL_CORE.red, CrystalPalette.CHILL_CORE.green, CrystalPalette.CHILL_CORE.blue, 96),
            )
        }
    }

    companion object {
        val DETONATE_DAMAGE_PER_STACK = ScalingEntry(175f, 200f, 275f)
        private const val DETONATE_CONICAL_BASE_RANGE = 400f
        private const val DETONATE_CONE_HALF_ANGLE_DEG = 35f
    }
}
