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
import cn.kasuminova.astd.renderer.shader.crystal.PrismFocusReticleShader
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.BeamAPI
import com.fs.starfarer.api.combat.BeamEffectPlugin
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.DamageType
import com.fs.starfarer.api.combat.EveryFrameWeaponEffectPlugin
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.WeaponAPI
import com.fs.starfarer.api.util.IntervalUtil
import org.lazywizard.lazylib.VectorUtils
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

class CrystalGlacialCutterBeamEffect : BeamEffectPlugin {

    private var chillElapsed: Float = 0f
    private var chillAppliedThisBurst: Int = 0
    private var pendingFragTime: Float = 0f
    private var lastBeam: BeamAPI? = null
    private val sprayInterval = IntervalUtil(0.05f, 0.07f)

    override fun advance(amount: Float, engine: CombatEngineAPI, beam: BeamAPI) {
        if (engine.isPaused || amount <= 0f) return
        if (beam !== lastBeam) {
            lastBeam = beam
            chillElapsed = 0f
            chillAppliedThisBurst = 0
            pendingFragTime = 0f
        }
        // 蓄能/淡出阶段未达满束状态，不提前结算额外破片爆发与极寒叠层
        if (beam.brightness < 0.92f) {
            pendingFragTime = 0f
            return
        }

        val target = beam.damageTarget ?: run {
            pendingFragTime = 0f
            return
        }
        val fullPanelDamage = beam.weapon?.damage?.damage?.coerceAtLeast(1f) ?: PANEL_BURST_DAMAGE
        pendingFragTime += amount

        if (beam.didDamageThisFrame()) {
            val frameFragDamage = fullPanelDamage * (pendingFragTime / BURST_DURATION).coerceAtMost(0.35f)
            pendingFragTime = 0f
            if (frameFragDamage > 0f) {
                val shieldHit = target is ShipAPI && ExplosionStrikeImpl.shieldCovers(target, beam.to)
                val applyAmount = if (!shieldHit && target is ShipAPI) {
                    val cellArmor = armorAt(target, beam.to)
                    CrystalWeaponMath.glacialCutterEquivalentFragDamage(frameFragDamage, fullPanelDamage, cellArmor)
                } else {
                    frameFragDamage
                }
                engine.applyDamage(
                    target,
                    Vector2f(beam.to),
                    applyAmount,
                    DamageType.FRAGMENTATION,
                    0f,
                    false,
                    false,
                    beam.source,
                    false,
                )
                DcrDamageAttribution.clarify(beam.source, target, DamageType.FRAGMENTATION, applyAmount, 0f, beam.weapon?.displayName)
            }
        }

        if (target is ShipAPI && target.isAlive && !target.isHulk && chillAppliedThisBurst < MAX_CHILL_PER_BURST) {
            chillElapsed += amount
            while (chillElapsed >= CHILL_STEP_SECONDS && chillAppliedThisBurst < MAX_CHILL_PER_BURST) {
                chillElapsed -= CHILL_STEP_SECONDS
                chillAppliedThisBurst++
                CrystalStatusAccess.addChill(target, engine, 1)
            }
        }

        sprayInterval.advance(amount)
        if (sprayInterval.intervalElapsed()) {
            spawnSnowAndIceSpray(engine, beam)
        }
    }

    private fun spawnSnowAndIceSpray(engine: CombatEngineAPI, beam: BeamAPI) {
        val beamFacing = VectorUtils.getAngle(beam.from, beam.to)
        val backLeft = beamFacing + 145f
        val backRight = beamFacing - 145f
        CrystalVfxPrimitives.spawnHexShardBurst(
            engine = engine,
            center = beam.to,
            count = 4,
            speedMin = 70f,
            speedMax = 195f,
            sizeMin = 5f,
            sizeMax = 10f,
            coreColor = CrystalPalette.CHILL_CORE,
            fringeColor = CrystalPalette.CHILL_MAIN,
            durationFullLo = 0.12f,
            durationFullHi = 0.24f,
            fadeOut = 0.30f,
            spreadCenterDeg = if (Random.nextBoolean()) backLeft else backRight,
            spreadHalfAngleDeg = 35f,
        )
        val velRad = Math.toRadians((if (Random.nextBoolean()) backLeft else backRight).toDouble())
        val vel = Vector2f(cos(velRad).toFloat() * 55f, sin(velRad).toFloat() * 55f)
        BoxUtilCombatVfx.addNebulaParticle(
            engine,
            Vector2f(beam.to),
            vel,
            34f + Random.nextFloat() * 20f,
            1.65f,
            0.12f,
            0.35f,
            0.85f,
            Color(230, 248, 255, 135),
        )
    }

    private fun armorAt(ship: ShipAPI, point: Vector2f): Float {
        val grid = ship.armorGrid ?: return 0f
        val cell = grid.getCellAtLocation(point) ?: return 0f
        return grid.getArmorValue(cell[0], cell[1]).coerceAtLeast(0f)
    }

    companion object {
        private const val PANEL_BURST_DAMAGE = 1600f
        private const val BURST_DURATION = 1.0f
        private const val MAX_CHILL_PER_BURST = 10
        private const val CHILL_STEP_SECONDS = BURST_DURATION / MAX_CHILL_PER_BURST
    }
}

class CrystalGlacialCutterWeaponEffect : EveryFrameWeaponEffectPlugin {

    private enum class BeamPhase { IDLE, CHARGING, FIRING, FADING }

    private val reticleId = "hy_glacial_cutter_reticle:" + System.identityHashCode(this)
    private val ringKey = "hy_glacial_cutter_ring:" + System.identityHashCode(this)
    private var coreLease: TrailLease? = null
    private var bladeLease: TrailLease? = null
    private var mistLease: TrailLease? = null
    private var guideLease: TrailLease? = null
    private var phase: BeamPhase = BeamPhase.IDLE
    private var lastCharge: Float = 0f
    private val chargeParticleInterval = IntervalUtil(0.03f, 0.05f)

    private val endpointCap = CrystalBeamEndpointCap(
        keyPrefix = "hy_glacial_cutter:" + System.identityHashCode(this),
        coreColor = CrystalPalette.CHILL_CORE,
        fringeColor = CrystalPalette.CHILL_MAIN,
        startGlowSize = 22f,
        startCrossLength = 148f,
        startCrossWidth = 20f,
        endGlowSize = 26f,
        endCrossLength = 170f,
        endCrossWidth = 22f,
        useVoidField = false,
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
                releaseBeamVisuals()
                releaseGuideVisual()
            }
            lastCharge = charge
            return
        }

        // Starsector Burst Beam 在 chargeup 阶段就会生成 beam 且 chargeLevel 从 0 爬升至 1，
        // 必须通过状态机将蓄能上升期与满束爆发/收束淡出期明确分离。
        when (phase) {
            BeamPhase.IDLE -> {
                if (charge >= 0.98f) {
                    phase = BeamPhase.FIRING
                    val muzzle = beam?.from ?: weapon.getFirePoint(0) ?: weapon.location
                    val dir = if (beam != null) VectorUtils.getAngle(beam.from, beam.to) else weapon.currAngle
                    spawnFireBurst(engine, muzzle, dir)
                } else {
                    phase = BeamPhase.CHARGING
                }
            }
            BeamPhase.CHARGING -> {
                if (charge >= 0.98f) {
                    phase = BeamPhase.FIRING
                    releaseGuideVisual()
                    val muzzle = beam?.from ?: weapon.getFirePoint(0) ?: weapon.location
                    val dir = if (beam != null) VectorUtils.getAngle(beam.from, beam.to) else weapon.currAngle
                    spawnFireBurst(engine, muzzle, dir)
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
                    releaseBeamVisuals()
                }
            }
        }
        lastCharge = charge

        if (phase == BeamPhase.CHARGING) {
            advanceChargeVisuals(engine, amount, weapon, beam, charge)
            return
        }

        if (!hasBeam) {
            releaseBeamVisuals()
            return
        }

        val activeBeam = beam ?: return
        val from = activeBeam.from
        val to = activeBeam.to
        val length = hypot((to.x - from.x).toDouble(), (to.y - from.y).toDouble()).toFloat()
        if (length < 2f) {
            releaseBeamVisuals()
            return
        }
        val facing = VectorUtils.getAngle(from, to)
        val alpha = activeBeam.brightness.coerceIn(0f, 1f)

        val core = ensureLease(engine, coreLease, CrystalVfxPrimitives.BEAM_FACET_POOL_KEY, from, facing, length, 5.5f, CrystalPalette.CHILL_CORE, 520f) { coreLease = it }
        val blade = ensureLease(engine, bladeLease, CrystalVfxPrimitives.BEAM_FACET_POOL_KEY, from, facing, length, 15f, CrystalPalette.CHILL_MAIN, 340f) { bladeLease = it }
        val mist = ensureLease(engine, mistLease, CrystalVfxPrimitives.BEAM_MIST_POOL_KEY, from, facing, length, 26f, CrystalPalette.CHILL_MIST, 240f) { mistLease = it }

        core?.let { updateLease(it, from, facing, length, 5.5f * alpha.coerceAtLeast(0.40f), 0.82f * alpha, 0.48f * alpha); it.touch() }
        blade?.let { updateLease(it, from, facing, length, 15f * alpha.coerceAtLeast(0.40f), 0.58f * alpha, 0.28f * alpha); it.touch() }
        mist?.let { updateLease(it, from, facing, length, 26f * alpha.coerceAtLeast(0.40f), 0.30f * alpha, 0.12f * alpha); it.touch() }

        CrystalVfxPrimitives.upsertBeamRings(
            engine = engine,
            key = ringKey,
            from = from,
            to = to,
            spacing = 128f,
            travelSpeed = 880f,
            sideHalf = 19f,
            alongHalf = 6f,
            color = Color(CrystalPalette.CHILL_MAIN.red, CrystalPalette.CHILL_MAIN.green, CrystalPalette.CHILL_MAIN.blue, (118f * alpha).toInt().coerceIn(0, 255)),
            headScale = 0.65f,
            tailScale = 1.05f,
            glowPower = 0.45f,
            maxInstances = 28,
        )

        val hitScale = if (activeBeam.damageTarget != null) 1.25f else 0.85f
        endpointCap.sync(engine, from, to, facing, alpha, endScale = hitScale)
    }

    private fun advanceChargeVisuals(engine: CombatEngineAPI, amount: Float, weapon: WeaponAPI, beam: BeamAPI?, charge: Float) {
        val muzzle = beam?.from ?: weapon.getFirePoint(0) ?: weapon.location
        val facing = if (beam != null) VectorUtils.getAngle(beam.from, beam.to) else weapon.currAngle
        PrismFocusReticleShader.upsert(
            engine = engine,
            instanceId = reticleId,
            center = muzzle,
            facingDeg = facing,
            radius = 56f,
            chargeLevel = charge,
            alphaMult = 0.94f,
            aspectFlat = 2.15f,
            coreColor = CrystalPalette.CHILL_CORE,
            accentColor = CrystalPalette.CHILL_MAIN,
        )
        // 蓄能阶段投射极细低亮瞄准引导束，明确区分蓄能与满束爆发
        if (beam != null) {
            val len = hypot((beam.to.x - beam.from.x).toDouble(), (beam.to.y - beam.from.y).toDouble()).toFloat()
            if (len >= 4f) {
                val guide = ensureLease(engine, guideLease, CrystalVfxPrimitives.BEAM_FACET_POOL_KEY, beam.from, facing, len, 1.8f, CrystalPalette.CHILL_MAIN, 420f) { guideLease = it }
                guide?.let { updateLease(it, beam.from, facing, len, 1.4f + 1.2f * charge, 0.34f * charge, 0.16f * charge); it.touch() }
            }
        }
        chargeParticleInterval.advance(amount)
        if (chargeParticleInterval.intervalElapsed()) {
            repeat(2) {
                val deg = facing + (Random.nextFloat() * 140f - 70f)
                val rad = Math.toRadians(deg.toDouble())
                val dist = 36f + Random.nextFloat() * 34f * (1.1f - charge * 0.5f)
                val sx = muzzle.x + cos(rad).toFloat() * dist
                val sy = muzzle.y + sin(rad).toFloat() * dist
                val speed = dist / 0.22f
                PooledCombatVfx.spawnSprite(
                    engine = engine,
                    key = CrystalVfxPrimitives.HEX_SHARD_POOL,
                    x = sx,
                    y = sy,
                    velX = -cos(rad).toFloat() * speed,
                    velY = -sin(rad).toFloat() * speed,
                    facingDeg = BoxUtilCombatVfx.normalizeFacingDeg(deg + 180f),
                    turnRateDeg = 220f,
                    scaleX = 3.6f,
                    scaleY = 3.6f,
                    color = CrystalPalette.CHILL_CORE,
                    emissiveColor = CrystalPalette.CHILL_MAIN,
                    fadeIn = 0.03f,
                    full = 0.12f,
                    fadeOut = 0.08f,
                )
            }
        }
    }

    private fun releaseGuideVisual() {
        guideLease?.release(0.06f)
        guideLease = null
    }

    private fun spawnFireBurst(engine: CombatEngineAPI, from: Vector2f, facing: Float) {
        CrystalVfxPrimitives.spawnHexStarFlare(
            engine = engine,
            center = from,
            baseAngleDeg = facing,
            lengthStart = 64f,
            lengthEnd = 128f,
            width = 11f,
            duration = 0.28f,
            coreColor = CrystalPalette.CHILL_CORE_ASTD,
            fringeColor = CrystalPalette.CHILL_MAIN_ASTD,
            coreDiscSize = 42f,
            glowPower = 0.25f,
        )
        CrystalVfxPrimitives.spawnHexShardBurst(
            engine = engine,
            center = from,
            count = 12,
            speedMin = 90f,
            speedMax = 210f,
            sizeMin = 5f,
            sizeMax = 9f,
            coreColor = CrystalPalette.CHILL_CORE,
            fringeColor = CrystalPalette.CHILL_MAIN,
            durationFullLo = 0.10f,
            durationFullHi = 0.20f,
            fadeOut = 0.24f,
            spreadCenterDeg = facing,
            spreadHalfAngleDeg = 35f,
        )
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
        assign: (TrailLease?) -> Unit,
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
                endWidth = width * 0.88f,
                coreColor = color,
                fringeColor = CrystalPalette.CHILL_MAIN,
                startAlpha = 0.9f,
                endAlpha = 0.9f,
                startEmissiveAlpha = 1.0f,
                endEmissiveAlpha = 1.0f,
                texturePixels = 220f,
                textureSpeed = texSpeed,
                watchdogHeartbeat = 0.15f,
                watchdogFadeOut = 0.22f,
            ),
        )
        if (lease == null) log.warn("[ASTD] 极寒切割刃束体租约检出失败")
        assign(lease)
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
        e.endWidth = width * 0.88f
        e.startColorAlpha = alpha
        e.endColorAlpha = alpha
        e.startEmissiveAlpha = emissive
        e.endEmissiveAlpha = emissive
    }

    private fun releaseBeamVisuals() {
        coreLease?.release(0.22f)
        bladeLease?.release(0.22f)
        mistLease?.release(0.26f)
        coreLease = null
        bladeLease = null
        mistLease = null
        endpointCap.retire()
    }

    companion object {
        private val log = Global.getLogger(CrystalGlacialCutterWeaponEffect::class.java)
    }
}
