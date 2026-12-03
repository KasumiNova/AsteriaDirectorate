package cn.kasuminova.astd.combat.effect.crystal

import cn.kasuminova.astd.combat.effect.generic.CombatVfxBootstrap
import cn.kasuminova.astd.combat.effect.generic.ProjectileSpecOnFireDispatcher
import cn.kasuminova.astd.impl.combat.ExplosionStrikeImpl
import cn.kasuminova.astd.impl.combat.FullExplosionFalloffImpl
import cn.kasuminova.astd.impl.render.ConeImpactVfx
import cn.kasuminova.astd.impl.render.ConeImpactVfxSpec
import cn.kasuminova.astd.impl.render.CrystalPalette
import cn.kasuminova.astd.impl.render.CrystalVfxPrimitives
import cn.kasuminova.astd.renderer.boxutil.BoxUtilCombatVfx
import cn.kasuminova.astd.renderer.boxutil.pool.PooledCombatVfx
import cn.kasuminova.astd.renderer.boxutil.pool.SpriteLease
import cn.kasuminova.astd.renderer.boxutil.pool.SpriteLeaseKey
import cn.kasuminova.astd.renderer.boxutil.pool.SpriteLeaseSpec
import cn.kasuminova.astd.renderer.boxutil.pool.TrailLeaseEnvelope
import cn.kasuminova.astd.renderer.boxutil.pool.TrailLeaseSpec
import cn.kasuminova.astd.renderer.shader.crystal.CrystalFractureWaveShader
import cn.kasuminova.astd.renderer.shader.crystal.PrismFocusReticleShader
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.CombatEngineLayers
import com.fs.starfarer.api.combat.CombatEntityAPI
import com.fs.starfarer.api.combat.DamageType
import com.fs.starfarer.api.combat.DamagingProjectileAPI
import com.fs.starfarer.api.combat.EveryFrameWeaponEffectPlugin
import com.fs.starfarer.api.combat.OnFireEffectPlugin
import com.fs.starfarer.api.combat.OnHitEffectPlugin
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.WeaponAPI
import com.fs.starfarer.api.combat.listeners.ApplyDamageResultAPI
import com.fs.starfarer.api.util.IntervalUtil
import org.lazywizard.lazylib.MathUtils
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class CrystalRiftIceLanceWeaponEffect : EveryFrameWeaponEffectPlugin {

    private val reticleId = "hy_rift_lance_reticle:" + System.identityHashCode(this)
    private var phantomSpear: SpriteLease? = null
    private val chargeArcInterval = IntervalUtil(0.11f, 0.17f)

    override fun advance(amount: Float, engine: CombatEngineAPI, weapon: WeaponAPI) {
        CombatVfxBootstrap.ensureInstalled(engine)
        if (engine.isPaused || amount <= 0f) return
        val charge = weapon.chargeLevel.coerceIn(0f, 1f)
        if (!weapon.isFiring || weapon.cooldownRemaining > 0.01f || charge <= 0.02f || charge >= 0.995f) {
            releasePhantom()
            return
        }

        val muzzle = weapon.getFirePoint(0) ?: weapon.location
        val facing = weapon.currAngle
        val rad = Math.toRadians(facing.toDouble())
        val ux = cos(rad).toFloat()
        val uy = sin(rad).toFloat()

        // 三层纵向六方导轨蓄能光阵
        PrismFocusReticleShader.upsert(
            engine = engine,
            instanceId = reticleId,
            center = Vector2f(muzzle.x + ux * (18f + 22f * charge), muzzle.y + uy * (18f + 22f * charge)),
            facingDeg = facing,
            radius = 74f,
            chargeLevel = charge,
            alphaMult = 0.94f,
            aspectFlat = 1.0f,
            coreColor = CrystalPalette.CHILL_CORE,
            accentColor = CrystalPalette.CHILL_MAIN,
        )

        // 在炮口正前方由虚化实析出巨型六方冰矛幻影
        syncPhantomSpear(engine, muzzle, facing, ux, uy, charge)

        chargeArcInterval.advance(amount)
        if (chargeArcInterval.intervalElapsed()) {
            val from = MathUtils.getRandomPointOnCircumference(muzzle, 48f * (1.25f - charge * 0.45f))
            val tip = Vector2f(muzzle.x + ux * (56f * charge), muzzle.y + uy * (56f * charge))
            engine.spawnEmpArcVisual(from, null, tip, null, 7f, CrystalPalette.CHILL_MAIN, CrystalPalette.CHILL_CORE)
        }
    }

    private fun syncPhantomSpear(
        engine: CombatEngineAPI,
        muzzle: Vector2f,
        facing: Float,
        ux: Float,
        uy: Float,
        charge: Float,
    ) {
        var lease = phantomSpear
        if (lease == null || !lease.active || lease.entity.hasDelete()) {
            lease = PooledCombatVfx.checkoutSprite(
                engine,
                PHANTOM_SPEAR_POOL_KEY,
                SpriteLeaseSpec(
                    spritePath = CrystalPalette.TEX_BOLT_SPEAR,
                    location = muzzle,
                    facingDeg = facing,
                    bindEmissive = true,
                    baseSizeHalfWidth = 20f,
                    baseSizeHalfHeight = 6f,
                    color = CrystalPalette.CHILL_MAIN,
                    emissiveColor = CrystalPalette.CHILL_CORE,
                    glowPower = 0.65f,
                    watchdogHeartbeat = 0.16f,
                    watchdogFadeOut = 0.10f,
                ),
            )
            if (lease == null) {
                log.warn("[ASTD] 断界冰矛蓄力长矛幻影租约检出失败")
                return
            }
            phantomSpear = lease
        }
        val length = 42f + 138f * charge
        val width = 10f + 18f * charge
        val center = Vector2f(muzzle.x + ux * (length * 0.42f), muzzle.y + uy * (length * 0.42f))
        val e = lease.entity
        e.setStateVanilla(center, BoxUtilCombatVfx.normalizeFacingDeg(facing))
        e.setBaseSizePerTiles(length * 0.5f, width * 0.5f)
        val alpha = (0.18f + 0.82f * charge * charge).coerceIn(0f, 1f)
        val tint = Color(
            (115 + 125 * charge).toInt().coerceIn(0, 255),
            (228 + 25 * charge).toInt().coerceIn(0, 255),
            255,
            (alpha * 255f).toInt().coerceIn(0, 255),
        )
        e.materialData.setColor(tint)
        e.materialData.setEmissiveColor(CrystalPalette.CHILL_CORE)
        lease.touch()
    }

    private fun releasePhantom() {
        phantomSpear?.release(0.06f)
        phantomSpear = null
    }

    companion object {
        private val log = Global.getLogger(CrystalRiftIceLanceWeaponEffect::class.java)
        private val PHANTOM_SPEAR_POOL_KEY = SpriteLeaseKey(
            layer = CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER,
            textureKey = CrystalPalette.TEX_BOLT_SPEAR,
            additive = true,
            instanced = false,
            capacity = 8,
            maxCapacity = 64,
        )
    }
}

class CrystalRiftIceLanceOnFireEffect : OnFireEffectPlugin {

    private val dispatcher = ProjectileSpecOnFireDispatcher()

    override fun onFire(projectile: DamagingProjectileAPI, weapon: WeaponAPI, engine: CombatEngineAPI) {
        dispatcher.onFire(projectile, weapon, engine)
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
        CrystalVfxPrimitives.spawnHexStarFlare(
            engine = engine,
            center = muzzle,
            baseAngleDeg = facing,
            lengthStart = 110f,
            lengthEnd = 230f,
            width = 14f,
            duration = 0.34f,
            coreColor = CrystalPalette.CHILL_CORE_ASTD,
            fringeColor = CrystalPalette.CHILL_MAIN_ASTD,
            coreDiscSize = 64f,
            glowPower = 0.25f,
        )
        ConeImpactVfx.spawn(
            engine,
            ConeImpactVfxSpec(
                origin = muzzle,
                facingDeg = facing,
                halfAngleDeg = 26f,
                length = 280f,
                coreColor = CrystalPalette.CHILL_CORE,
                fringeColor = CrystalPalette.CHILL_MAIN,
                duration = 0.44f,
                shardSpritePath = CrystalPalette.TEX_SHARD_HEX,
                uniformShardAspect = true,
            ),
        )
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
        val panel = projectile.damageAmount.coerceAtLeast(1f)
        val chillStacks = if (ship != null && ship.isAlive && !ship.isHulk) CrystalStatusAccess.chillStacks(ship) else 0
        val detonate = CrystalWeaponMath.riftIceLanceDetonate(chillStacks, panel)

        spawnStandardImpact(engine, hitPoint, facing, spawnDistortion = !detonate.triggered)

        if (!detonate.triggered || ship == null) return

        val consumed = CrystalStatusAccess.consumeChill(ship, detonate.consumedStacks)
        if (consumed <= 0) return

        val aoeDamage = panel * (consumed * 0.20f)
        val scale = (1.0f + ((consumed - 5f) / 20f).coerceIn(0f, 0.8f))
        val aoeRadius = DETONATE_BASE_RADIUS * (0.85f + 0.25f * scale)
        val source = projectile.source
        val owner = projectile.owner

        ExplosionStrikeImpl.strike(
            engine = engine,
            center = hitPoint,
            radius = aoeRadius,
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

        spawnChillDetonationVfx(engine, hitPoint, facing, aoeRadius, consumed, scale)
    }

    private fun spawnStandardImpact(engine: CombatEngineAPI, hitPoint: Vector2f, facingDeg: Float, spawnDistortion: Boolean) {
        ConeImpactVfx.spawn(
            engine,
            ConeImpactVfxSpec(
                origin = hitPoint,
                facingDeg = facingDeg,
                halfAngleDeg = 22f,
                length = 240f,
                coreColor = CrystalPalette.CHILL_CORE,
                fringeColor = CrystalPalette.CHILL_MAIN,
                duration = 0.36f,
                shardSpritePath = CrystalPalette.TEX_SHARD_HEX,
                uniformShardAspect = true,
            ),
        )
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
        CrystalVfxPrimitives.spawnHexShardBurst(
            engine = engine,
            center = hitPoint,
            count = 24,
            speedMin = 110f,
            speedMax = 310f,
            sizeMin = 5f,
            sizeMax = 12f,
            coreColor = CrystalPalette.CHILL_CORE,
            fringeColor = CrystalPalette.CHILL_MAIN,
            durationFullLo = 0.14f,
            durationFullHi = 0.26f,
            fadeOut = 0.32f,
            spreadCenterDeg = facingDeg,
            spreadHalfAngleDeg = 48f,
        )
        if (spawnDistortion) {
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
        center: Vector2f,
        facingDeg: Float,
        radius: Float,
        consumedStacks: Int,
        scale: Float,
    ) {
        val baseAngle = BoxUtilCombatVfx.normalizeFacingDeg(facingDeg + 30f)

        // 1. 巨型 60° 三轴六芒星霜白冷耀斑（盖住解理光刃中心起点）
        CrystalVfxPrimitives.spawnHexStarFlare(
            engine = engine,
            center = center,
            baseAngleDeg = baseAngle,
            lengthStart = 180f * scale,
            lengthEnd = 460f * scale,
            width = 24f * scale,
            duration = 0.65f,
            coreColor = CrystalPalette.CHILL_CORE_ASTD,
            fringeColor = CrystalPalette.CHILL_MAIN_ASTD,
            coreDiscSize = 140f * scale,
            glowPower = 0.28f,
            flicker = true,
        )

        // 2. 6 条对称六方解理光刃
        CrystalVfxPrimitives.spawnCrystalCleavageBlades(
            engine = engine,
            center = center,
            baseAngleDeg = baseAngle,
            bladeLength = radius * 0.96f,
            rootWidth = 18f * scale,
            duration = 0.56f,
            coreColor = CrystalPalette.CHILL_CORE,
            fringeColor = CrystalPalette.CHILL_MAIN,
        )

        // 3. 双层嵌套六方解理冲击波 Shader
        CrystalFractureWaveShader.emit(
            engine = engine,
            center = center,
            radius = radius,
            durationSeconds = 0.68f,
            coreColor = CrystalPalette.CHILL_CORE,
            accentColor = CrystalPalette.CHILL_MAIN,
            alphaMult = 0.98f,
            ringCount = 2f,
            thickness = 0.15f,
        )
        CrystalFractureWaveShader.emit(
            engine = engine,
            center = center,
            radius = radius * 0.72f,
            durationSeconds = 0.85f,
            coreColor = Color.WHITE,
            accentColor = CrystalPalette.CHILL_CORE,
            alphaMult = 0.72f,
            ringCount = 1f,
            thickness = 0.12f,
        )

        // 4. 大尺度外扩空间扭曲
        CrystalVfxPrimitives.spawnDistortion(
            engine = engine,
            center = center,
            sizeIn = 48f,
            sizeFull = radius * 0.68f,
            sizeOut = radius * 1.25f,
            powerIn = 0.80f,
            powerFull = 0.55f,
            powerOut = 0f,
            fadeIn = 0.05f,
            full = 0.22f,
            fadeOut = 0.45f,
        )

        // 5. 随消耗极寒层数缩放的漫天六角冰尘雨
        val shardCount = (60 + consumedStacks * 4).coerceAtMost(160)
        CrystalVfxPrimitives.spawnHexShardBurst(
            engine = engine,
            center = center,
            count = shardCount,
            speedMin = 95f,
            speedMax = 410f * scale,
            sizeMin = 6f,
            sizeMax = 16f * scale.coerceAtMost(1.35f),
            coreColor = CrystalPalette.CHILL_CORE,
            fringeColor = CrystalPalette.CHILL_MAIN,
            durationFullLo = 0.22f,
            durationFullHi = 0.45f,
            fadeOut = 0.48f,
        )

        // 6. 漫天白霜冰雾星云
        val nebulaCount = (8 + consumedStacks / 3).coerceAtMost(16)
        repeat(nebulaCount) {
            val pos = MathUtils.getRandomPointInCircle(center, radius * 0.45f)
            val ang = Random.nextFloat() * 360f
            val rad = Math.toRadians(ang.toDouble())
            val vel = Vector2f(cos(rad).toFloat() * (35f + Random.nextFloat() * 65f), sin(rad).toFloat() * (35f + Random.nextFloat() * 65f))
            BoxUtilCombatVfx.addNebulaParticle(
                engine,
                pos,
                vel,
                (75f + Random.nextFloat() * 65f) * scale,
                1.85f,
                0.15f,
                0.45f,
                1.45f + Random.nextFloat() * 0.65f,
                Color(CrystalPalette.CHILL_CORE.red, CrystalPalette.CHILL_CORE.green, CrystalPalette.CHILL_CORE.blue, 130),
            )
        }
    }

    companion object {
        private const val DETONATE_BASE_RADIUS = 340f
    }
}
