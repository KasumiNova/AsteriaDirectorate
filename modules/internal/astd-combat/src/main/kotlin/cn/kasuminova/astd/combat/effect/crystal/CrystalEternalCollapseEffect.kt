package cn.kasuminova.astd.combat.effect.crystal

import cn.kasuminova.astd.impl.combat.DcrDamageAttribution
import cn.kasuminova.astd.impl.combat.ExplosionStrikeImpl
import cn.kasuminova.astd.impl.render.CrystalBeamEndpointCap
import cn.kasuminova.astd.impl.render.CrystalPalette
import cn.kasuminova.astd.impl.render.CrystalVfxPrimitives
import cn.kasuminova.astd.renderer.boxutil.BoxUtilCombatVfx
import cn.kasuminova.astd.renderer.boxutil.pool.PooledCombatVfx
import cn.kasuminova.astd.renderer.boxutil.pool.TrailLease
import cn.kasuminova.astd.renderer.boxutil.pool.TrailLeaseSpec
import cn.kasuminova.astd.renderer.effect.explosion.RiftExplosionPalette
import cn.kasuminova.astd.renderer.effect.explosion.RiftExplosionVfx
import cn.kasuminova.astd.renderer.shader.crystal.CrystalFractureWaveShader
import cn.kasuminova.astd.renderer.shader.crystal.NegentropyCollapseFieldShader
import cn.kasuminova.astd.renderer.shader.crystal.PrismFocusReticleShader
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.BaseEveryFrameCombatPlugin
import com.fs.starfarer.api.combat.BeamAPI
import com.fs.starfarer.api.combat.BeamEffectPlugin
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.DamageType
import com.fs.starfarer.api.combat.EveryFrameWeaponEffectPlugin
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.WeaponAPI
import com.fs.starfarer.api.input.InputEventAPI
import com.fs.starfarer.api.util.IntervalUtil
import org.lazywizard.lazylib.MathUtils
import org.lazywizard.lazylib.VectorUtils
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

class CrystalEternalCollapseBeamEffect : BeamEffectPlugin {

    private var lastBeam: BeamAPI? = null
    private var extractTimer: Float = 0f
    private var lastTarget: ShipAPI? = null

    override fun advance(amount: Float, engine: CombatEngineAPI, beam: BeamAPI) {
        if (engine.isPaused || amount <= 0f) return
        if (beam !== lastBeam) {
            lastBeam = beam
            extractTimer = 0f
            lastTarget = null
        }
        // 蓄能/淡出阶段未达满束状态，不提前触发霜雷抽取
        if (beam.brightness < 0.85f) return

        val target = beam.damageTarget as? ShipAPI ?: run {
            lastTarget = null
            extractTimer = 0f
            return
        }
        val sourceOwner = beam.source?.owner
        if (!target.isAlive || target.isHulk || (sourceOwner != null && target.owner == sourceOwner)) return

        if (target !== lastTarget) {
            lastTarget = target
            extractTimer = 0f
        }

        extractTimer += amount
        while (extractTimer >= EXTRACT_INTERVAL) {
            extractTimer -= EXTRACT_INTERVAL
            if (CrystalStatusAccess.entropyFreezeStacks(target) < EXTRACT_STACKS) break
            val consumed = CrystalStatusAccess.consumeEntropyFreeze(target, EXTRACT_STACKS)
            if (consumed < EXTRACT_STACKS) break
            triggerFrostThunder(engine, beam, target)
        }
    }

    private fun triggerFrostThunder(engine: CombatEngineAPI, beam: BeamAPI, target: ShipAPI) {
        val weaponPanelBurst = beam.weapon?.damage?.damage?.let { it * BURST_DURATION } ?: PANEL_BURST_DAMAGE
        val thunderDamage = weaponPanelBurst * THUNDER_DAMAGE_RATIO
        val hitPoint = Vector2f(beam.to)
        val source = beam.source
        val shieldCovers = ExplosionStrikeImpl.shieldCovers(target, hitPoint)
        val pierceShield = shieldCovers && Random.nextFloat() < SHIELD_PIERCE_CHANCE

        // 强制抬升 1% 硬辐能阈值并增加对应硬辐能
        CrystalStatusAccess.raiseHardFluxFloor(target, engine, HARD_FLUX_FLOOR_STEP)

        // 沿光束反向抽回炮口的紫青抽魂脉冲
        engine.addPlugin(ReverseSiphonPulsePlugin(Vector2f(hitPoint), Vector2f(beam.from)))

        // 霜雷起点取光束中后段偏置位置，凌空劈向目标
        val midX = beam.from.x + (hitPoint.x - beam.from.x) * (0.55f + Random.nextFloat() * 0.25f)
        val midY = beam.from.y + (hitPoint.y - beam.from.y) * (0.55f + Random.nextFloat() * 0.25f)
        val skyOrigin = MathUtils.getRandomPointOnCircumference(Vector2f(midX, midY), 48f + Random.nextFloat() * 32f)

        if (pierceShield) {
            // 穿盾霜雷：在盾面爆发冰青六角穿透环，直击舰体深处并触发热寂紫黑脉冲
            CrystalFractureWaveShader.emit(
                engine = engine,
                center = hitPoint,
                radius = 68f,
                durationSeconds = 0.36f,
                coreColor = CrystalPalette.ENTROPY_CORE,
                accentColor = CrystalPalette.CHILL_MAIN,
                alphaMult = 0.92f,
                ringCount = 1f,
                thickness = 0.14f,
            )
            val interiorPoint = MathUtils.getRandomPointInCircle(target.location, target.collisionRadius * 0.45f)
            engine.applyDamage(
                target,
                interiorPoint,
                thunderDamage,
                DamageType.ENERGY,
                thunderDamage * 0.35f,
                true,
                false,
                source,
                false,
            )
            DcrDamageAttribution.clarify(source, target, DamageType.ENERGY, thunderDamage, thunderDamage * 0.35f, beam.weapon?.displayName)

            engine.spawnEmpArcVisual(skyOrigin, null, hitPoint, target, 14f, CrystalPalette.ENTROPY_MAIN, Color.WHITE)
            engine.spawnEmpArcVisual(hitPoint, target, interiorPoint, target, 12f, CrystalPalette.CHILL_MAIN, CrystalPalette.ENTROPY_CORE)
            RiftExplosionVfx.riftExplosion(engine, interiorPoint, radius = 34f, fadeOut = 0.48f, palette = THUNDER_VOID_PALETTE)
            // 围绕目标舰体瞬时收紧的硬辐锁死环
            CrystalFractureWaveShader.emit(
                engine = engine,
                center = target.location,
                radius = target.collisionRadius * 1.15f,
                durationSeconds = 0.42f,
                coreColor = CrystalPalette.ENTROPY_CORE,
                accentColor = CrystalPalette.ENTROPY_MAIN,
                alphaMult = 0.85f,
                ringCount = 1f,
                thickness = 0.12f,
            )
        } else {
            val damagePoint = ExplosionStrikeImpl.resolveDamagePoint(target, hitPoint)
            engine.applyDamage(
                target,
                damagePoint,
                thunderDamage,
                DamageType.ENERGY,
                thunderDamage * 0.25f,
                false,
                false,
                source,
                false,
            )
            DcrDamageAttribution.clarify(source, target, DamageType.ENERGY, thunderDamage, thunderDamage * 0.25f, beam.weapon?.displayName)
            engine.spawnEmpArcVisual(skyOrigin, null, hitPoint, target, 13f, CrystalPalette.ENTROPY_MAIN, CrystalPalette.ENTROPY_CORE)
            val branch = MathUtils.getRandomPointOnCircumference(hitPoint, 38f)
            engine.spawnEmpArcVisual(skyOrigin, null, branch, null, 6.5f, CrystalPalette.ENTROPY_MAIN, CrystalPalette.ENTROPY_CORE)
            CrystalFractureWaveShader.emit(
                engine = engine,
                center = hitPoint,
                radius = 56f,
                durationSeconds = 0.32f,
                coreColor = CrystalPalette.ENTROPY_CORE,
                accentColor = CrystalPalette.ENTROPY_MAIN,
                alphaMult = 0.82f,
                ringCount = 1f,
                thickness = 0.16f,
            )
        }

        CrystalVfxPrimitives.spawnHexShardBurst(
            engine = engine,
            center = hitPoint,
            count = 12,
            speedMin = 75f,
            speedMax = 210f,
            sizeMin = 5f,
            sizeMax = 10f,
            coreColor = CrystalPalette.ENTROPY_CORE,
            fringeColor = CrystalPalette.ENTROPY_MAIN,
            durationFullLo = 0.10f,
            durationFullHi = 0.22f,
            fadeOut = 0.28f,
        )
    }

    private class ReverseSiphonPulsePlugin(
        private val start: Vector2f,
        private val end: Vector2f,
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
            val t = (elapsed / DURATION).coerceIn(0f, 1f)
            val ease = t * t
            val px = start.x + (end.x - start.x) * ease
            val py = start.y + (end.y - start.y) * ease
            BoxUtilCombatVfx.addNebulaParticle(
                engine,
                Vector2f(px, py),
                Vector2f(),
                28f * (1.2f - 0.5f * t),
                0.7f,
                0.05f,
                0.15f,
                0.18f,
                Color(CrystalPalette.ENTROPY_CORE.red, CrystalPalette.ENTROPY_CORE.green, CrystalPalette.ENTROPY_CORE.blue, 175),
            )
            if (t >= 1f) {
                done = true
                engine.removePlugin(this)
            }
        }

        companion object {
            private const val DURATION = 0.22f
        }
    }

    companion object {
        private const val EXTRACT_INTERVAL = 0.30f
        private const val EXTRACT_STACKS = 2
        private const val BURST_DURATION = 3.0f
        private const val PANEL_BURST_DAMAGE = 3200f
        private const val THUNDER_DAMAGE_RATIO = 0.25f
        private const val HARD_FLUX_FLOOR_STEP = 0.01f
        private const val SHIELD_PIERCE_CHANCE = 0.50f

        private val THUNDER_VOID_PALETTE = RiftExplosionPalette(
            border = CrystalPalette.ENTROPY_MAIN,
            underglow = Color(36, 18, 82, 160),
            windup = CrystalPalette.ENTROPY_CORE,
            black = CrystalPalette.ENTROPY_VOID,
        )
    }
}

class CrystalEternalCollapseWeaponEffect : EveryFrameWeaponEffectPlugin {

    private enum class BeamPhase { IDLE, CHARGING, FIRING, FADING }

    private val chargeVoidId = "hy_eternal_charge_void:" + System.identityHashCode(this)
    private val chargeReticleId = "hy_eternal_charge_reticle:" + System.identityHashCode(this)
    private val reverseRingKey = "hy_eternal_reverse_rings:" + System.identityHashCode(this)
    private val chargeIntakeInterval = IntervalUtil(0.03f, 0.05f)
    private val helixInterval = IntervalUtil(0.045f, 0.065f)

    private var coreLease: TrailLease? = null
    private var facetLease: TrailLease? = null
    private var voidMistLease: TrailLease? = null
    private var guideLease: TrailLease? = null
    private var phase: BeamPhase = BeamPhase.IDLE
    private var lastCharge: Float = 0f

    // 端点采用克制托底圆盘 + 大尺度彩色六芒星，彻底消除过曝大白球
    private val endpointCap = CrystalBeamEndpointCap(
        keyPrefix = "hy_eternal_collapse:" + System.identityHashCode(this),
        coreColor = CrystalPalette.ENTROPY_CORE,
        fringeColor = CrystalPalette.ENTROPY_MAIN,
        startGlowSize = 28f,
        startCrossLength = 215f,
        startCrossWidth = 24f,
        endGlowSize = 34f,
        endCrossLength = 245f,
        endCrossWidth = 26f,
        useVoidField = true,
    )

    override fun advance(amount: Float, engine: CombatEngineAPI, weapon: WeaponAPI) {
        if (engine.isPaused) return
        val beam = weapon.beams?.firstOrNull()
        val charge = weapon.chargeLevel.coerceIn(0f, 1f)
        val hasBeam = beam != null && beam.brightness > 0.02f

        val keepFading = (phase == BeamPhase.FIRING || phase == BeamPhase.FADING) && hasBeam
        if ((!weapon.isFiring && !keepFading) || (charge <= 0.01f && !keepFading)) {
            if (phase != BeamPhase.IDLE) {
                phase = BeamPhase.IDLE
                releaseVisuals()
                releaseGuideVisual()
            }
            lastCharge = charge
            return
        }

        // 将 chargeup 蓄能阶段与满束爆发/收束淡出阶段彻底分离
        when (phase) {
            BeamPhase.IDLE -> {
                if (charge >= 0.98f) {
                    phase = BeamPhase.FIRING
                    spawnMuzzleIgnitionFlare(engine, weapon, beam)
                } else {
                    phase = BeamPhase.CHARGING
                }
            }
            BeamPhase.CHARGING -> {
                if (charge >= 0.98f) {
                    phase = BeamPhase.FIRING
                    releaseGuideVisual()
                    spawnMuzzleIgnitionFlare(engine, weapon, beam)
                }
            }
            BeamPhase.FIRING -> {
                if (!weapon.isFiring || (charge < 0.97f && charge < lastCharge)) {
                    phase = BeamPhase.FADING
                }
            }
            BeamPhase.FADING -> {
                if (weapon.isFiring && charge > lastCharge + 1e-4f && weapon.cooldownRemaining <= 0.01f) {
                    phase = BeamPhase.CHARGING
                    releaseVisuals()
                }
            }
        }
        lastCharge = charge

        if (phase == BeamPhase.CHARGING) {
            advanceChargeVisuals(engine, amount, weapon, beam, charge)
            return
        }

        if (!hasBeam) {
            releaseVisuals()
            return
        }

        val activeBeam = beam ?: return
        val from = activeBeam.from
        val to = activeBeam.to
        val length = hypot((to.x - from.x).toDouble(), (to.y - from.y).toDouble()).toFloat()
        if (length < 2f) {
            releaseVisuals()
            return
        }
        val facing = VectorUtils.getAngle(from, to)
        val alpha = activeBeam.brightness.coerceIn(0f, 1f)

        // 纹理速度为负：表现为热量与时间沿着光束从目标倒流吸回炮口；收敛 emissive 保持细节清晰不过曝
        coreLease = ensureLease(engine, coreLease, CrystalVfxPrimitives.BEAM_FACET_POOL_KEY, from, facing, length, 6.5f, CrystalPalette.ENTROPY_CORE, -640f)
        facetLease = ensureLease(engine, facetLease, CrystalVfxPrimitives.BEAM_FACET_POOL_KEY, from, facing, length, 20f, CrystalPalette.ENTROPY_MAIN, -420f)
        voidMistLease = ensureLease(engine, voidMistLease, CrystalVfxPrimitives.BEAM_MIST_POOL_KEY, from, facing, length, 36f, Color(92, 56, 175, 210), -260f)

        coreLease?.let { updateLease(it, from, facing, length, 6.5f * alpha.coerceAtLeast(0.40f), 0.84f * alpha, 0.50f * alpha); it.touch() }
        facetLease?.let { updateLease(it, from, facing, length, 20f * alpha.coerceAtLeast(0.40f), 0.60f * alpha, 0.30f * alpha); it.touch() }
        voidMistLease?.let { updateLease(it, from, facing, length, 36f * alpha.coerceAtLeast(0.40f), 0.34f * alpha, 0.14f * alpha); it.touch() }

        // 反向光环流：传入 to -> from 使环从着弹点一路倒流吸回炮口
        CrystalVfxPrimitives.upsertBeamRings(
            engine = engine,
            key = reverseRingKey,
            from = to,
            to = from,
            spacing = 132f,
            travelSpeed = 620f,
            sideHalf = 24f,
            alongHalf = 9f,
            color = Color(CrystalPalette.ENTROPY_MAIN.red, CrystalPalette.ENTROPY_MAIN.green, CrystalPalette.ENTROPY_MAIN.blue, (124f * alpha).toInt().coerceIn(0, 255)),
            headScale = 1.10f,
            tailScale = 0.55f,
            glowPower = 0.50f,
            maxInstances = 36,
        )

        // 螺旋回流正六边形冰尘粒子
        helixInterval.advance(amount)
        if (helixInterval.intervalElapsed()) {
            val tAlong = Random.nextFloat()
            val rad = Math.toRadians(facing.toDouble())
            val ux = cos(rad).toFloat()
            val uy = sin(rad).toFloat()
            val rx = -uy
            val ry = ux
            val side = (Random.nextFloat() * 2f - 1f) * 24f
            val px = from.x + ux * (length * tAlong) + rx * side
            val py = from.y + uy * (length * tAlong) + ry * side
            PooledCombatVfx.spawnSprite(
                engine = engine,
                key = CrystalVfxPrimitives.HEX_SHARD_POOL,
                x = px,
                y = py,
                velX = -ux * 210f - rx * side * 1.6f,
                velY = -uy * 210f - ry * side * 1.6f,
                facingDeg = BoxUtilCombatVfx.normalizeFacingDeg(facing + 180f),
                turnRateDeg = 220f,
                scaleX = 4.2f,
                scaleY = 4.2f,
                color = CrystalPalette.ENTROPY_CORE,
                emissiveColor = CrystalPalette.ENTROPY_MAIN,
                fadeIn = 0.04f,
                full = 0.14f,
                fadeOut = 0.16f,
            )
        }

        endpointCap.sync(engine, from, to, facing, alpha, endScale = if (activeBeam.damageTarget != null) 1.25f else 0.90f)
    }

    private fun advanceChargeVisuals(engine: CombatEngineAPI, amount: Float, weapon: WeaponAPI, beam: BeamAPI?, charge: Float) {
        val muzzle = beam?.from ?: weapon.getFirePoint(0) ?: weapon.location
        val facing = if (beam != null) VectorUtils.getAngle(beam.from, beam.to) else weapon.currAngle
        NegentropyCollapseFieldShader.upsert(
            engine = engine,
            instanceId = chargeVoidId,
            center = muzzle,
            radius = 28f + 44f * charge,
            alphaMult = 0.42f + 0.45f * charge,
            pulse = charge,
            coreColor = CrystalPalette.ENTROPY_CORE,
            accentColor = CrystalPalette.ENTROPY_MAIN,
        )
        PrismFocusReticleShader.upsert(
            engine = engine,
            instanceId = chargeReticleId,
            center = muzzle,
            facingDeg = facing,
            radius = 74f,
            chargeLevel = charge,
            alphaMult = 0.92f,
            aspectFlat = 1.0f,
            coreColor = CrystalPalette.ENTROPY_CORE,
            accentColor = CrystalPalette.ENTROPY_MAIN,
        )
        if (beam != null) {
            val len = hypot((beam.to.x - beam.from.x).toDouble(), (beam.to.y - beam.from.y).toDouble()).toFloat()
            if (len >= 4f) {
                guideLease = ensureLease(engine, guideLease, CrystalVfxPrimitives.BEAM_FACET_POOL_KEY, beam.from, facing, len, 2.2f, CrystalPalette.ENTROPY_MAIN, -460f)
                guideLease?.let { updateLease(it, beam.from, facing, len, 1.6f + 1.6f * charge, 0.36f * charge, 0.18f * charge); it.touch() }
            }
        }
        chargeIntakeInterval.advance(amount)
        if (chargeIntakeInterval.intervalElapsed()) {
            repeat(3) {
                val deg = Random.nextFloat() * 360f
                val rad = Math.toRadians(deg.toDouble())
                val dist = 54f + Random.nextFloat() * 56f * (1.15f - charge * 0.55f)
                val sx = muzzle.x + cos(rad).toFloat() * dist
                val sy = muzzle.y + sin(rad).toFloat() * dist
                val speed = dist / 0.24f
                PooledCombatVfx.spawnSprite(
                    engine = engine,
                    key = CrystalVfxPrimitives.HEX_SHARD_POOL,
                    x = sx,
                    y = sy,
                    velX = -cos(rad).toFloat() * speed,
                    velY = -sin(rad).toFloat() * speed,
                    facingDeg = BoxUtilCombatVfx.normalizeFacingDeg(deg + 180f),
                    turnRateDeg = 240f,
                    scaleX = 4.2f,
                    scaleY = 4.2f,
                    color = if (Random.nextFloat() < 0.4f) CrystalPalette.ENTROPY_CORE else CrystalPalette.ENTROPY_MAIN,
                    emissiveColor = CrystalPalette.ENTROPY_MAIN,
                    fadeIn = 0.03f,
                    full = 0.12f,
                    fadeOut = 0.09f,
                )
            }
        }
    }

    private fun spawnMuzzleIgnitionFlare(engine: CombatEngineAPI, weapon: WeaponAPI, beam: BeamAPI?) {
        val muzzle = beam?.from ?: weapon.getFirePoint(0) ?: weapon.location
        val dir = if (beam != null) VectorUtils.getAngle(beam.from, beam.to) else weapon.currAngle
        CrystalVfxPrimitives.spawnHexStarFlare(
            engine = engine,
            center = muzzle,
            baseAngleDeg = dir + 30f,
            lengthStart = 110f,
            lengthEnd = 240f,
            width = 16f,
            duration = 0.42f,
            coreColor = CrystalPalette.ENTROPY_CORE_ASTD,
            fringeColor = CrystalPalette.ENTROPY_MAIN_ASTD,
            coreDiscSize = 42f,
            glowPower = 0.30f,
        )
    }

    private fun releaseGuideVisual() {
        guideLease?.release(0.06f)
        guideLease = null
    }

    private fun ensureLease(
        engine: CombatEngineAPI,
        current: TrailLease?,
        poolKey: cn.kasuminova.astd.renderer.boxutil.pool.TrailLeaseKey,
        from: Vector2f,
        facing: Float,
        length: Float,
        width: Float,
        color: Color,
        texSpeed: Float,
    ): TrailLease? {
        if (current != null && current.active && !current.entity.hasDelete() && current.entity.isValid) return current
        val lease = PooledCombatVfx.checkoutTrail(
            engine,
            poolKey,
            TrailLeaseSpec(
                location = Vector2f(from),
                facingDeg = facing,
                nodes = listOf(Vector2f(0f, 0f), Vector2f(length, 0f)),
                startWidth = width,
                endWidth = width * 0.90f,
                coreColor = color,
                fringeColor = CrystalPalette.ENTROPY_MAIN,
                startAlpha = 0.92f,
                endAlpha = 0.92f,
                startEmissiveAlpha = 1.0f,
                endEmissiveAlpha = 1.0f,
                texturePixels = 256f,
                textureSpeed = texSpeed,
                watchdogHeartbeat = 0.16f,
                watchdogFadeOut = 0.30f,
            ),
        )
        if (lease == null) log.warn("[ASTD] 永寂坍缩束束体租约检出失败")
        return lease
    }

    private fun updateLease(lease: TrailLease, from: Vector2f, facing: Float, length: Float, width: Float, alpha: Float, emissive: Float) {
        val e = lease.entity
        val nodes = e.nodes
        if (nodes != null && nodes.size >= 2) {
            nodes[1].x = length
            e.setNodeRefreshIndex(0)
            e.setNodeRefreshAllFromCurrentIndex()
            e.submitNodes()
        }
        e.setStateVanilla(from, BoxUtilCombatVfx.normalizeFacingDeg(facing))
        e.startWidth = width
        e.endWidth = width * 0.90f
        e.startColorAlpha = alpha
        e.endColorAlpha = alpha
        e.startEmissiveAlpha = emissive
        e.endEmissiveAlpha = emissive
    }

    private fun releaseVisuals() {
        coreLease?.release(0.28f)
        facetLease?.release(0.28f)
        voidMistLease?.release(0.32f)
        coreLease = null
        facetLease = null
        voidMistLease = null
        endpointCap.retire()
    }

    companion object {
        private val log = Global.getLogger(CrystalEternalCollapseWeaponEffect::class.java)
    }
}
