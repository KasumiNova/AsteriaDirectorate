package cn.kasuminova.astd.combat.effect.crystal

import cn.kasuminova.astd.api.difficulty.ScalingEntry
import cn.kasuminova.astd.impl.combat.DcrDamageAttribution
import cn.kasuminova.astd.impl.combat.ExplosionStrikeImpl
import cn.kasuminova.astd.impl.difficulty.DifficultyTuningImpl
import cn.kasuminova.astd.impl.render.CrystalPalette
import cn.kasuminova.astd.impl.render.CrystalVfxPrimitives
import cn.kasuminova.astd.renderer.boxutil.BoxUtilCombatVfx
import cn.kasuminova.astd.renderer.boxutil.pool.PooledCombatVfx
import cn.kasuminova.astd.renderer.boxutil.pool.TrailLease
import cn.kasuminova.astd.renderer.boxutil.pool.TrailLeaseSpec
import cn.kasuminova.astd.renderer.shader.crystal.CrystalGlacialCutterBeamShader
import cn.kasuminova.astd.renderer.shader.crystal.CrystalMuzzleFireShader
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
import kotlin.math.sqrt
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
        val sourceOwner = beam.source?.owner
        val isHostile = sourceOwner == null || target.owner != sourceOwner
        if (!isHostile) {
            pendingFragTime = 0f
            return
        }
        val dpsDamage = beam.damage?.takeIf { it.isDps }?.computeDamageDealt(1f)?.takeIf { it > 0f }
            ?: beam.damage?.damage?.takeIf { it > 0f }
            ?: beam.weapon?.damage?.damage
        val fullPanelDamage = dpsDamage?.let { it * BURST_DURATION }?.coerceAtLeast(1f) ?: PANEL_BURST_DAMAGE
        val extraFragRatio = DifficultyTuningImpl.valueFor(EXTRA_FRAG_RATIO, (beam.source?.owner ?: 1) == 0).coerceAtLeast(0f)
        pendingFragTime += amount

        if (beam.didDamageThisFrame()) {
            val frameFragDamage = fullPanelDamage * extraFragRatio * (pendingFragTime / BURST_DURATION).coerceAtMost(0.35f)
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
        CrystalVfxPrimitives.spawnMixedShardBurst(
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
            26f + Random.nextFloat() * 16f,
            1.95f,
            0.34f,
            0.28f,
            0.90f,
            Color(230, 248, 255, 108),
        )
    }

    private fun armorAt(ship: ShipAPI, point: Vector2f): Float {
        val grid = ship.armorGrid ?: return 0f
        val cell = grid.getCellAtLocation(point) ?: return 0f
        return grid.getArmorValue(cell[0], cell[1]).coerceAtLeast(0f)
    }

    companion object {
        val EXTRA_FRAG_RATIO = ScalingEntry(0.75f, 1.00f, 1.75f)
        private const val PANEL_BURST_DAMAGE = 1600f
        private const val BURST_DURATION = 1.5f
        private const val MAX_CHILL_PER_BURST = 8
        private const val CHILL_STEP_SECONDS = BURST_DURATION / MAX_CHILL_PER_BURST
    }
}

class CrystalGlacialCutterWeaponEffect : EveryFrameWeaponEffectPlugin {

    private enum class BeamPhase { IDLE, CHARGING, FIRING, FADING }

    private val reticleId = "hy_glacial_cutter_reticle:" + System.identityHashCode(this)
    private var beamSerial: Int = 0
    private var activeFadeEntry: CrystalBeamFadeEntry? = null
    private var lastBeam: BeamAPI? = null
    private var guideLease: TrailLease? = null
    private var phase: BeamPhase = BeamPhase.IDLE
    private var lastCharge: Float = 0f
    private val trailMistInterval = IntervalUtil(0.085f, 0.135f)
    private val endShardInterval = IntervalUtil(0.06f, 0.09f)

    override fun advance(amount: Float, engine: CombatEngineAPI, weapon: WeaponAPI) {
        if (engine.isPaused) return
        val beam = weapon.beams?.firstOrNull()
        val charge = weapon.chargeLevel.coerceIn(0f, 1f)
        val hasBeam = beam != null && beam.brightness > 0.02f

        val keepFading = (phase == BeamPhase.FIRING || phase == BeamPhase.FADING) && hasBeam
        if ((!weapon.isFiring && !keepFading) || (charge <= 0.01f && !keepFading)) {
            if (phase != BeamPhase.IDLE) {
                phase = BeamPhase.IDLE
                releaseBeamVisuals(engine)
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
                    releaseBeamVisuals(engine)
                }
            }
        }
        lastCharge = charge

        if (phase == BeamPhase.CHARGING) {
            advanceChargeVisuals(engine, weapon, beam, charge)
            return
        }

        if (!hasBeam) {
            releaseBeamVisuals(engine)
            return
        }

        val activeBeam = beam ?: return
        val from = activeBeam.from
        val to = activeBeam.to
        val length = hypot((to.x - from.x).toDouble(), (to.y - from.y).toDouble()).toFloat()
        if (!length.isFinite() || length < 2f) {
            releaseBeamVisuals(engine)
            return
        }
        if (activeBeam !== lastBeam) {
            releaseBeamVisuals(engine)
            lastBeam = activeBeam
        }
        val entry = ensureFadeEntry(engine)
        val facing = VectorUtils.getAngle(from, to)
        val alpha = activeBeam.brightness.coerceIn(0f, 1f)

        // Shader 两端在 v_uv.x = 0.032 / 0.968 对齐炮口与末端，沿轴向外扩保证精准贴合。
        val pad = (length * 0.0342f).coerceIn(10f, 44f)
        val drawLen = length + pad * 2f
        val halfWidthWorld = drawLen * 0.5f
        val halfHeightWorld = (activeBeam.width * 2.2f).coerceIn(58f, 64f)
        val center = Vector2f((from.x + to.x) * 0.5f, (from.y + to.y) * 0.5f)
        val aspect = (halfWidthWorld / halfHeightWorld).coerceAtLeast(1f)
        val beamWidth = BASE_BEAM_WIDTH * (0.14f + 0.86f * sqrt(alpha))
        val intensity = CrystalGlacialCutterBeamShader.DEFAULT_INTENSITY * alpha

        entry.updateActiveFrame(
            engine = engine,
            from = from,
            to = to,
            center = center,
            facing = facing,
            halfWidthWorld = halfWidthWorld,
            halfHeightWorld = halfHeightWorld,
            aspect = aspect,
            beamWidth = beamWidth,
            intensity = intensity,
            muzzleAlpha = alpha,
        )

        if (amount > 0f && alpha > 0.25f && length >= 48f) {
            trailMistInterval.advance(amount)
            if (trailMistInterval.intervalElapsed()) {
                spawnTrailingFrostMist(engine, from, to, length, alpha)
            }
        }

        if (amount > 0f && alpha > 0.15f) {
            endShardInterval.advance(amount)
            if (endShardInterval.intervalElapsed()) {
                spawnEndpointShards(engine, to, facing, hasTarget = activeBeam.damageTarget != null)
            }
        }
    }

    private fun advanceChargeVisuals(engine: CombatEngineAPI, weapon: WeaponAPI, beam: BeamAPI?, charge: Float) {
        val muzzle = beam?.from ?: weapon.getFirePoint(0) ?: weapon.location
        val facing = if (beam != null) VectorUtils.getAngle(beam.from, beam.to) else weapon.currAngle
        PrismFocusReticleShader.upsert(
            engine = engine,
            instanceId = reticleId,
            center = muzzle,
            facingDeg = facing,
            radius = 72f,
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
                val guide = ensureGuideLease(engine, beam.from, facing, len)
                guide?.let { updateGuideLease(it, beam.from, facing, len, 1.4f + 1.2f * charge, 0.34f * charge, 0.16f * charge); it.touch() }
            }
        }
    }

    private fun spawnTrailingFrostMist(
        engine: CombatEngineAPI,
        from: Vector2f,
        to: Vector2f,
        length: Float,
        alpha: Float,
    ) {
        val dirX = (to.x - from.x) / length
        val dirY = (to.y - from.y) / length
        val perpX = -dirY
        val perpY = dirX
        val count = if (length > 520f && Random.nextBoolean()) 2 else 1
        repeat(count) {
            val t = 0.08f + Random.nextFloat() * 0.84f
            val side = if (Random.nextBoolean()) 1f else -1f
            val offset = (Random.nextFloat() * 10f) * side
            val at = Vector2f(
                from.x + dirX * (length * t) + perpX * offset,
                from.y + dirY * (length * t) + perpY * offset,
            )
            val lateralSpeed = (12f + Random.nextFloat() * 22f) * side
            val forwardSpeed = 24f + Random.nextFloat() * 44f
            val vel = Vector2f(
                dirX * forwardSpeed + perpX * lateralSpeed,
                dirY * forwardSpeed + perpY * lateralSpeed,
            )
            val size = 20f + Random.nextFloat() * 14f
            val color = Color(145, 228, 255, (88f * alpha).toInt().coerceIn(0, 255))
            engine.addNebulaSmokeParticle(at, vel, size, 2.05f, 0.38f, 0.22f, 0.72f, color)
        }
    }

    private fun spawnEndpointShards(
        engine: CombatEngineAPI,
        to: Vector2f,
        facing: Float,
        hasTarget: Boolean,
    ) {
        if (hasTarget) {
            CrystalVfxPrimitives.spawnMixedShardBurst(
                engine = engine,
                center = to,
                count = 2,
                speedMin = 60f,
                speedMax = 148f,
                sizeMin = 4.5f,
                sizeMax = 8.5f,
                coreColor = CrystalPalette.CHILL_CORE,
                fringeColor = CrystalPalette.CHILL_MAIN,
                durationFullLo = 0.08f,
                durationFullHi = 0.18f,
                fadeOut = 0.24f,
                spreadCenterDeg = facing + 180f,
                spreadHalfAngleDeg = 70f,
            )
        } else {
            val count = if (Random.nextFloat() < 0.5f) 2 else 3
            CrystalVfxPrimitives.spawnMixedShardBurst(
                engine = engine,
                center = to,
                count = count,
                speedMin = 34f,
                speedMax = 96f,
                sizeMin = 4.2f,
                sizeMax = 7.8f,
                coreColor = CrystalPalette.CHILL_CORE,
                fringeColor = CrystalPalette.CHILL_MAIN,
                durationFullLo = 0.10f,
                durationFullHi = 0.22f,
                fadeOut = 0.26f,
                spreadCenterDeg = null,
            )
        }
    }

    private fun releaseGuideVisual() {
        guideLease?.release(0.06f)
        guideLease = null
    }

    private fun spawnFireBurst(engine: CombatEngineAPI, from: Vector2f, facing: Float) {
        CrystalVfxPrimitives.spawnDistortion(
            engine = engine,
            center = from,
            sizeIn = 18f,
            sizeFull = 108f,
            sizeOut = 158f,
            powerIn = 0.28f,
            powerFull = 0.65f,
            powerOut = 0.0f,
            fadeIn = 0.04f,
            full = 0.08f,
            fadeOut = 0.24f,
            innerHardness = 0.72f,
            ringHardness = 0.52f,
        )
        CrystalMuzzleFireShader.emitBurst(
            engine = engine,
            muzzle = from,
            facingDeg = facing,
            halfWidthWorld = MUZZLE_BURST_HALF_WIDTH,
            durationSeconds = 0.36f,
            intensity = 1.0f,
            coreColor = CrystalMuzzleFireShader.CHILL_CORE,
            mainColor = CrystalMuzzleFireShader.CHILL_MAIN,
            deepColor = CrystalMuzzleFireShader.CHILL_DEEP,
        )
        CrystalVfxPrimitives.spawnMixedShardBurst(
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

    private fun ensureGuideLease(
        engine: CombatEngineAPI,
        from: Vector2f,
        facing: Float,
        length: Float,
    ): TrailLease? {
        val current = guideLease
        if (current != null && current.active && !current.entity.hasDelete() && current.entity.isValid) return current
        val lease = PooledCombatVfx.checkoutTrail(
            engine,
            CrystalVfxPrimitives.BEAM_FACET_POOL_KEY,
            TrailLeaseSpec(
                location = Vector2f(from),
                facingDeg = facing,
                nodes = listOf(Vector2f(0f, 0f), Vector2f(length, 0f)),
                startWidth = 1.8f,
                endWidth = 1.8f * 0.88f,
                coreColor = CrystalPalette.CHILL_MAIN,
                fringeColor = CrystalPalette.CHILL_MAIN,
                startAlpha = 0.9f,
                endAlpha = 0.9f,
                startEmissiveAlpha = 1.0f,
                endEmissiveAlpha = 1.0f,
                texturePixels = 220f,
                textureSpeed = 420f,
                watchdogHeartbeat = 0.15f,
                watchdogFadeOut = 0.22f,
            ),
        )
        if (lease == null) log.warn("[ASTD] 极寒切割刃引导束租约检出失败")
        guideLease = lease
        return lease
    }

    private fun updateGuideLease(lease: TrailLease, from: Vector2f, facing: Float, length: Float, width: Float, alpha: Float, emissive: Float) {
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

    private fun ensureFadeEntry(engine: CombatEngineAPI): CrystalBeamFadeEntry {
        activeFadeEntry?.takeIf { it.isActive }?.let { return it }
        val keyPrefix = "hy_glacial_cutter:${System.identityHashCode(this)}:${++beamSerial}"
        val entry = CrystalBeamFadeEntry(
            instanceId = "$keyPrefix:shader",
            muzzleSustain = CrystalBeamMuzzleSustainSpec(
                instanceId = "$keyPrefix:muzzle",
                halfWidthWorld = MUZZLE_SUSTAIN_HALF_WIDTH,
                intensity = 0.94f,
                coreColor = CrystalMuzzleFireShader.CHILL_CORE,
                mainColor = CrystalMuzzleFireShader.CHILL_MAIN,
                deepColor = CrystalMuzzleFireShader.CHILL_DEEP,
            ),
            fadeDuration = CrystalBeamFadeEntry.DEFAULT_FADE_DURATION,
            upsertShader = { eng, id, center, facing, halfW, halfH, aspect, bw, intensity ->
                CrystalGlacialCutterBeamShader.upsert(
                    engine = eng,
                    instanceId = id,
                    center = center,
                    facing = facing,
                    halfWidthWorld = halfW,
                    halfHeightWorld = halfH,
                    aspect = aspect,
                    beamWidth = bw,
                    intensity = intensity,
                )
            },
            removeShader = { eng, handle -> CrystalGlacialCutterBeamShader.remove(eng, handle) },
        )
        CrystalBeamFadeGuardian.ensure(engine).register(entry)
        activeFadeEntry = entry
        return entry
    }

    private fun releaseBeamVisuals(engine: CombatEngineAPI) {
        activeFadeEntry?.finishOrFadeOut(engine)
        activeFadeEntry = null
        lastBeam = null
    }

    companion object {
        private val log = Global.getLogger(CrystalGlacialCutterWeaponEffect::class.java)
        private const val BASE_BEAM_WIDTH = 1.05f
        private const val MUZZLE_BURST_HALF_WIDTH = 92f
        private const val MUZZLE_SUSTAIN_HALF_WIDTH = 78f
    }
}
