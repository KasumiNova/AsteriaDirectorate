package cn.kasuminova.astd.combat.effect.crystal

import cn.kasuminova.astd.api.difficulty.DifficultyTuning
import cn.kasuminova.astd.api.difficulty.ScalingEntry
import cn.kasuminova.astd.api.difficulty.ScalingMap
import cn.kasuminova.astd.combat.effect.generic.ProjectileSpecOnFireDispatcher
import cn.kasuminova.astd.impl.combat.DcrDamageAttribution
import cn.kasuminova.astd.impl.combat.ExplosionStrikeImpl
import cn.kasuminova.astd.impl.combat.FullExplosionFalloffImpl
import cn.kasuminova.astd.impl.difficulty.DifficultyTuningImpl
import cn.kasuminova.astd.impl.render.ASTDColor
import cn.kasuminova.astd.impl.render.BloomFlareSpec
import cn.kasuminova.astd.impl.render.BoxFlareStyle
import cn.kasuminova.astd.impl.render.CrystalPalette
import cn.kasuminova.astd.impl.render.CrystalVfxPrimitives
import cn.kasuminova.astd.renderer.boxutil.BoxUtilCombatVfx
import cn.kasuminova.astd.renderer.effect.explosion.BloomFlareVfxImpl
import cn.kasuminova.astd.renderer.effect.explosion.RiftExplosionPalette
import cn.kasuminova.astd.renderer.effect.explosion.RiftExplosionVfx
import cn.kasuminova.astd.renderer.shader.crystal.CrystalFractureWaveShader
import cn.kasuminova.astd.renderer.shader.crystal.CrystalMuzzleFireShader
import cn.kasuminova.astd.renderer.shader.crystal.NegentropyCollapseFieldShader
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.BaseEveryFrameCombatPlugin
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.CombatEntityAPI
import com.fs.starfarer.api.combat.DamageType
import com.fs.starfarer.api.combat.DamagingProjectileAPI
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
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

object CrystalEntropyTorpedoDifficulty {
    val DP_DIFF_BONUS_PER_POINT = ScalingEntry(0.03f, 0.06f, 0.15f, ScalingMap.LINEAR)
    val HARD_FLUX_FLAT = ScalingEntry(250f, 500f, 1250f, ScalingMap.LINEAR)
    val HARD_FLUX_PCT = ScalingEntry(0.015f, 0.03f, 0.075f, ScalingMap.LINEAR)

    fun resolve(entry: ScalingEntry, sourceOwner: Int): Float =
        resolve(DifficultyTuningImpl, entry, sourceOwner)

    fun resolve(tuning: DifficultyTuning, entry: ScalingEntry, sourceOwner: Int): Float =
        tuning.valueFor(entry, sourceOwner == 0)
}

class CrystalEntropyTorpedoOnFireEffect : OnFireEffectPlugin {

    private val dispatcher = ProjectileSpecOnFireDispatcher()

    override fun onFire(projectile: DamagingProjectileAPI, weapon: WeaponAPI, engine: CombatEngineAPI) {
        dispatcher.onFire(projectile, weapon, engine)
        val missile = projectile as? MissileAPI ?: return
        val muzzle = Vector2f(weapon.getFirePoint(0) ?: missile.location)
        CrystalMuzzleFireShader.emitBurst(
            engine = engine,
            muzzle = muzzle,
            facingDeg = missile.facing,
            halfWidthWorld = 62f,
            durationSeconds = 0.30f,
            intensity = 0.82f,
            coreColor = CrystalMuzzleFireShader.ENTROPY_CORE,
            mainColor = CrystalMuzzleFireShader.ENTROPY_MAIN,
            deepColor = CrystalMuzzleFireShader.ENTROPY_DEEP,
        )
        // 投弹冷紫制动雾团
        BoxUtilCombatVfx.addNebulaParticle(
            engine,
            Vector2f(missile.location),
            Vector2f(),
            42f,
            1.4f,
            0.12f,
            0.30f,
            0.55f,
            Color(CrystalPalette.ENTROPY_MAIN.red, CrystalPalette.ENTROPY_MAIN.green, CrystalPalette.ENTROPY_MAIN.blue, 145),
        )
        engine.addPlugin(EntropyTorpedoWakePlugin(missile))
    }
}

private class EntropyTorpedoWakePlugin(
    private val missile: MissileAPI,
) : BaseEveryFrameCombatPlugin() {

    private val ringInterval = IntervalUtil(0.14f, 0.17f)
    private var done = false

    override fun advance(amount: Float, events: MutableList<InputEventAPI>?) {
        if (done) return
        val engine = Global.getCombatEngine() ?: run {
            done = true
            return
        }
        if (engine.isPaused) return
        if (!engine.isEntityInPlay(missile) || missile.isExpired || missile.isFading) {
            done = true
            engine.removePlugin(this)
            return
        }
        ringInterval.advance(amount)
        if (ringInterval.intervalElapsed()) {
            CrystalFractureWaveShader.emit(
                engine = engine,
                center = missile.location,
                radius = 34f,
                durationSeconds = 0.34f,
                coreColor = CrystalPalette.ENTROPY_CORE,
                accentColor = CrystalPalette.ENTROPY_MAIN,
                alphaMult = 0.62f,
                ringCount = 1f,
                thickness = 0.14f,
            )
        }
    }
}

class CrystalEntropyTorpedoOnHitEffect : OnHitEffectPlugin {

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
        val panel = projectile.damageAmount.coerceAtLeast(1f)
        val source = projectile.source
        val owner = projectile.owner

        var adaptiveRatio = 0f
        if (target is ShipAPI && target.isAlive && !target.isHulk) {
            // 模块舰船取其主舰体部署点数据，且使用基础未减免部署点
            val dpSource = target.parentStation ?: target
            val baseline = resolveDpBaseline(dpSource.hullSize)
            val dp = dpSource.fleetMember?.unmodifiedDeploymentPointsCost ?: baseline
            val perDp = CrystalEntropyTorpedoDifficulty.resolve(CrystalEntropyTorpedoDifficulty.DP_DIFF_BONUS_PER_POINT, owner)
            val adaptiveBonus = CrystalWeaponMath.entropyTorpedoAdaptiveBonus(panel, dp, baseline, perDp)
            if (adaptiveBonus > 0f) {
                adaptiveRatio = (adaptiveBonus / panel).coerceIn(0f, 1.8f)
                engine.applyDamage(
                    target,
                    ExplosionStrikeImpl.resolveDamagePoint(target, hitPoint),
                    adaptiveBonus,
                    DamageType.ENERGY,
                    0f,
                    !shieldHit,
                    false,
                    source,
                    false,
                )
                DcrDamageAttribution.clarify(source, target, DamageType.ENERGY, adaptiveBonus, 0f, projectile.weapon?.displayName)
            }

            CrystalStatusAccess.addEntropyFreeze(target, engine, DIRECT_ENTROPY_STACKS)

            if (shieldHit) {
                val flat = CrystalEntropyTorpedoDifficulty.resolve(CrystalEntropyTorpedoDifficulty.HARD_FLUX_FLAT, owner)
                val pct = CrystalEntropyTorpedoDifficulty.resolve(CrystalEntropyTorpedoDifficulty.HARD_FLUX_PCT, owner)
                val push = CrystalWeaponMath.entropyTorpedoHardFluxPush(target.fluxTracker.maxFlux, flat, pct)
                if (push > 0f && target.fluxTracker.increaseFlux(push, true)) {
                    engine.addFloatingDamageText(Vector2f(hitPoint), push, HARD_FLUX_TEXT_COLOR, target, source)
                }
                // 3 道向舰体内部钻入的短促紫白高压霜弧
                repeat(3) {
                    val inner = MathUtils.getRandomPointInCircle(target.location, target.collisionRadius * 0.45f)
                    engine.spawnEmpArcVisual(hitPoint, target, inner, target, 9f, CrystalPalette.ENTROPY_MAIN, CrystalPalette.ENTROPY_CORE)
                }
            }
        }

        // 紧邻范围溅射与 3 层熵冻结
        val nearby = ExplosionStrikeImpl.strike(
            engine = engine,
            center = hitPoint,
            radius = SPLASH_RADIUS,
            damage = panel * 0.45f,
            damageType = DamageType.ENERGY,
            emp = 0f,
            source = source,
            owner = owner,
            falloff = FullExplosionFalloffImpl,
            victimFilter = { v: CombatEntityAPI -> v !== projectile && v !== source && v !== target },
            playSound = false,
            weaponName = projectile.weapon?.displayName,
        )
        for (v in nearby) {
            if (v is ShipAPI && v.isAlive && !v.isHulk && v.owner != owner) {
                CrystalStatusAccess.addEntropyFreeze(v, engine, SPLASH_ENTROPY_STACKS)
            }
        }

        val scale = (1.0f + adaptiveRatio * 0.36f).coerceIn(1.0f, 1.65f)
        spawnSlowMoEntropyBlast(engine, hitPoint, projectile.facing, scale)
        engine.addPlugin(EntropyResidualFieldPlugin(Vector2f(hitPoint), 165f * scale, owner))
    }

    private class EntropyResidualFieldPlugin(
        private val center: Vector2f,
        private val radius: Float,
        private val owner: Int,
    ) : BaseEveryFrameCombatPlugin() {

        private var elapsed = 0f
        private val pulseInterval = IntervalUtil(0.8f, 0.8f)
        private var done = false

        override fun advance(amount: Float, events: MutableList<InputEventAPI>?) {
            if (done) return
            val engine = Global.getCombatEngine() ?: run {
                done = true
                return
            }
            if (engine.isPaused) return
            elapsed += amount
            pulseInterval.advance(amount)
            if (pulseInterval.intervalElapsed()) {
                for (entity in CombatUtils.getEntitiesWithinRange(center, radius)) {
                    if (entity is ShipAPI && entity.isAlive && !entity.isHulk && !entity.isPhased && entity.owner != owner) {
                        CrystalStatusAccess.addEntropyFreeze(entity, engine, 1)
                    }
                }
            }
            if (elapsed >= RESIDUAL_FIELD_DURATION) {
                done = true
                engine.removePlugin(this)
            }
        }
    }

    private fun spawnSlowMoEntropyBlast(engine: CombatEngineAPI, center: Vector2f, facingDeg: Float, scale: Float) {
        val baseAngle = BoxUtilCombatVfx.normalizeFacingDeg(facingDeg + 30f)

        // 1. 60° 六芒星冷紫白巨耀斑 + 闪烁长冷光柱
        CrystalVfxPrimitives.spawnHexStarFlare(
            engine = engine,
            center = center,
            baseAngleDeg = baseAngle,
            lengthStart = 180f * scale,
            lengthEnd = 520f * scale,
            width = 24f * scale,
            duration = 0.56f,
            coreColor = CrystalPalette.ENTROPY_CORE_ASTD,
            fringeColor = CrystalPalette.ENTROPY_MAIN_ASTD,
            coreDiscSize = 110f * scale,
            glowPower = 0.24f,
        )
        BloomFlareVfxImpl.spawn(
            engine = engine,
            center = center,
            durationSeconds = 0.55f,
            flares = listOf(
                BloomFlareSpec(
                    style = BoxFlareStyle.SMOOTH_DISC,
                    sizeStart = 360f * scale,
                    sizeEnd = 820f * scale,
                    heightStart = 46f * scale,
                    heightEnd = 36f * scale,
                    facingDeg = Random.nextFloat() * 360f,
                    coreColor = ASTDColor(0x80BEEBFF),
                    fringeColor = ASTDColor(0x809B73FF),
                    glowPower = 0.14f,
                    noisePower = 0.05f,
                    flicker = true,
                ),
            ),
        )

        // 2. 紫黑暗核 + 内缩外弹双相扭曲
        RiftExplosionVfx.riftExplosion(engine, center, radius = 58f * scale, fadeOut = 0.72f, palette = TORPEDO_VOID_PALETTE)
        CrystalVfxPrimitives.spawnDistortion(
            engine = engine,
            center = center,
            sizeIn = 180f * scale,
            sizeFull = 80f * scale,
            sizeOut = 320f * scale,
            powerIn = 0.85f,
            powerFull = 0.65f,
            powerOut = 0f,
            fadeIn = 0.08f,
            full = 0.24f,
            fadeOut = 0.52f,
        )

        // 3. 双层六方解理冲击波 Shader
        CrystalFractureWaveShader.emit(
            engine = engine,
            center = center,
            radius = 220f * scale,
            durationSeconds = 0.62f,
            coreColor = CrystalPalette.ENTROPY_CORE,
            accentColor = CrystalPalette.ENTROPY_MAIN,
            alphaMult = 0.96f,
            ringCount = 2f,
            thickness = 0.15f,
        )

        // 4. 暗紫冰晶雨（较长寿命模拟低温慢放）
        val shards = (64 * scale).toInt().coerceIn(60, 105)
        CrystalVfxPrimitives.spawnHexShardBurst(
            engine = engine,
            center = center,
            count = shards,
            speedMin = 70f,
            speedMax = 240f * scale,
            sizeMin = 6f,
            sizeMax = 15f,
            coreColor = CrystalPalette.ENTROPY_CORE,
            fringeColor = CrystalPalette.ENTROPY_MAIN,
            durationFullLo = 0.28f,
            durationFullHi = 0.55f,
            fadeOut = 0.52f,
        )

        // 5. 残留 2.5s 低温时流迟滞雾域
        NegentropyCollapseFieldShader.emit(
            engine = engine,
            center = center,
            radius = 165f * scale,
            durationSeconds = RESIDUAL_FIELD_DURATION,
            alphaMult = 0.82f,
            pulse = 0.60f,
            coreColor = CrystalPalette.ENTROPY_CORE,
            accentColor = CrystalPalette.ENTROPY_MAIN,
        )
        repeat(6) {
            val pos = MathUtils.getRandomPointInCircle(center, 70f * scale)
            val ang = Random.nextFloat() * 360f
            val rad = Math.toRadians(ang.toDouble())
            val vel = Vector2f(cos(rad).toFloat() * 18f, sin(rad).toFloat() * 18f)
            BoxUtilCombatVfx.addNebulaParticle(
                engine,
                pos,
                vel,
                90f * scale,
                1.5f,
                0.18f,
                0.55f,
                RESIDUAL_FIELD_DURATION,
                Color(CrystalPalette.ENTROPY_MAIN.red, CrystalPalette.ENTROPY_MAIN.green, CrystalPalette.ENTROPY_MAIN.blue, 125),
            )
        }
    }

    private fun resolveDpBaseline(hullSize: ShipAPI.HullSize?): Float = when (hullSize) {
        ShipAPI.HullSize.FRIGATE -> CrystalWeaponMath.entropyTorpedoDpBaseline(0)
        ShipAPI.HullSize.DESTROYER -> CrystalWeaponMath.entropyTorpedoDpBaseline(1)
        ShipAPI.HullSize.CRUISER -> CrystalWeaponMath.entropyTorpedoDpBaseline(2)
        ShipAPI.HullSize.CAPITAL_SHIP -> CrystalWeaponMath.entropyTorpedoDpBaseline(3)
        else -> 5f
    }

    companion object {
        private const val DIRECT_ENTROPY_STACKS = 6
        private const val SPLASH_ENTROPY_STACKS = 3
        private const val SPLASH_RADIUS = 180f
        private const val RESIDUAL_FIELD_DURATION = 2.5f
        private val HARD_FLUX_TEXT_COLOR = Color(180, 125, 255)
        private val TORPEDO_VOID_PALETTE = RiftExplosionPalette(
            border = CrystalPalette.ENTROPY_MAIN,
            underglow = Color(32, 14, 78, 175),
            windup = CrystalPalette.ENTROPY_CORE,
            black = CrystalPalette.ENTROPY_VOID,
        )
    }
}
