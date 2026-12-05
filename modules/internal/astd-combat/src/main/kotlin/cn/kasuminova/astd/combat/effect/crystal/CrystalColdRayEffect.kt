package cn.kasuminova.astd.combat.effect.crystal

import cn.kasuminova.astd.api.difficulty.ScalingEntry
import cn.kasuminova.astd.impl.combat.ExplosionStrikeImpl
import cn.kasuminova.astd.impl.combat.FullExplosionFalloffImpl
import cn.kasuminova.astd.impl.difficulty.DifficultyTuningImpl
import cn.kasuminova.astd.impl.render.CrystalPalette
import cn.kasuminova.astd.impl.render.CrystalVfxPrimitives
import cn.kasuminova.astd.renderer.boxutil.BoxUtilCombatVfx
import cn.kasuminova.astd.renderer.shader.crystal.CrystalColdRayBeamShader
import cn.kasuminova.astd.renderer.shader.crystal.CrystalFractureWaveShader
import cn.kasuminova.astd.renderer.shader.crystal.CrystalMuzzleFireShader
import com.fs.starfarer.api.combat.BeamAPI
import com.fs.starfarer.api.combat.BeamEffectPlugin
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.CombatEntityAPI
import com.fs.starfarer.api.combat.DamageType
import com.fs.starfarer.api.combat.EveryFrameWeaponEffectPlugin
import com.fs.starfarer.api.combat.MissileAPI
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.WeaponAPI
import com.fs.starfarer.api.util.IntervalUtil
import org.lazywizard.lazylib.VectorUtils
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import java.util.WeakHashMap
import kotlin.math.hypot
import kotlin.math.sqrt
import kotlin.random.Random

class CrystalColdRayBeamEffect : BeamEffectPlugin {

    private data class TrackedVictim(
        val entity: CombatEntityAPI,
        val maxHp: Float,
        val lastLoc: Vector2f,
        var ttl: Float,
    )

    private var lastBeam: BeamAPI? = null
    private var chillAccumulator: Float = 0f
    private var lastTarget: CombatEntityAPI? = null
    private val trackedSmalls = ArrayList<TrackedVictim>(8)
    private val hitVfxInterval = IntervalUtil(0.06f, 0.09f)

    override fun advance(amount: Float, engine: CombatEngineAPI, beam: BeamAPI) {
        if (engine.isPaused || amount <= 0f) return
        if (beam !== lastBeam) {
            lastBeam = beam
            chillAccumulator = 0f
            lastTarget = null
        }
        // 光束全额硬辐能伤害
        beam.damage.isForceHardFlux = true

        checkTrackedKills(amount, engine, beam)

        val target = beam.damageTarget
        if (target == null) {
            lastTarget = null
            chillAccumulator = 0f
            return
        }
        val sourceOwner = beam.source?.owner
        val isHostile = sourceOwner == null || target.owner != sourceOwner

        if (isHostile && isExplosionCandidate(target)) {
            recordTrackedSmall(target, beam.to)
        }

        if (beam.didDamageThisFrame()) {
            hitVfxInterval.advance(amount)
            if (hitVfxInterval.intervalElapsed()) {
                val facing = VectorUtils.getAngle(beam.from, beam.to)
                CrystalVfxPrimitives.spawnMixedShardBurst(
                    engine = engine,
                    center = beam.to,
                    count = 1,
                    speedMin = 45f,
                    speedMax = 115f,
                    sizeMin = 4f,
                    sizeMax = 7f,
                    coreColor = CrystalPalette.CHILL_CORE,
                    fringeColor = CrystalPalette.CHILL_MAIN,
                    durationFullLo = 0.08f,
                    durationFullHi = 0.16f,
                    fadeOut = 0.22f,
                    spreadCenterDeg = facing + 180f,
                    spreadHalfAngleDeg = 55f,
                )
            }
        }

        if (isHostile && target is ShipAPI && !target.isHulk && target.isAlive) {
            if (target !== lastTarget) {
                lastTarget = target
                chillAccumulator = 0f
            }
            chillAccumulator += amount
            while (chillAccumulator >= CHILL_TICK_SECONDS) {
                chillAccumulator -= CHILL_TICK_SECONDS
                CrystalStatusAccess.addChill(target, engine, 1)
            }
        }
        checkTrackedKills(0f, engine, beam)
    }

    private fun recordTrackedSmall(target: CombatEntityAPI, hitLoc: Vector2f) {
        for (entry in trackedSmalls) {
            if (entry.entity === target) {
                entry.lastLoc.set(hitLoc)
                entry.ttl = TRACK_TTL_SECONDS
                return
            }
        }
        if (trackedSmalls.size >= MAX_TRACKED_SMALLS) {
            trackedSmalls.removeAt(0)
        }
        trackedSmalls += TrackedVictim(target, target.maxHitpoints, Vector2f(hitLoc), TRACK_TTL_SECONDS)
    }

    private fun checkTrackedKills(dt: Float, engine: CombatEngineAPI, beam: BeamAPI) {
        val it = trackedSmalls.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            entry.ttl -= dt
            val candidate = entry.entity
            val dead = !engine.isEntityInPlay(candidate) ||
                candidate.hitpoints <= 0f ||
                (candidate is ShipAPI && (!candidate.isAlive || candidate.isHulk)) ||
                (candidate is MissileAPI && (candidate.isExpired || candidate.isFading))
            if (dead) {
                it.remove()
                triggerSmallKillExplosion(engine, beam, candidate, entry)
            } else if (entry.ttl <= 0f) {
                it.remove()
            }
        }
    }

    private fun triggerSmallKillExplosion(
        engine: CombatEngineAPI,
        beam: BeamAPI,
        candidate: CombatEntityAPI,
        entry: TrackedVictim,
    ) {
        val explodedSet = explodedEntitiesOf(engine)
        if (explodedSet.put(candidate, true) != null) return

        val loc = Vector2f(candidate.location ?: entry.lastLoc)
        val source = beam.source
        val owner = source?.owner ?: 0
        val ratio = DifficultyTuningImpl.valueFor(FROST_EXPLOSION_HP_RATIO, owner == 0).coerceAtLeast(0f)
        val damage = (entry.maxHp * ratio).coerceAtLeast(1f)
        ExplosionStrikeImpl.strike(
            engine = engine,
            center = loc,
            radius = FROST_EXPLOSION_RADIUS,
            damage = damage,
            damageType = DamageType.FRAGMENTATION,
            emp = 0f,
            source = source,
            owner = owner,
            falloff = FullExplosionFalloffImpl,
            victimFilter = { victim: CombatEntityAPI -> victim !== candidate && victim !== source },
            playSound = false,
            weaponName = beam.weapon?.displayName,
        )
        spawnFrostKillBurst(engine, loc)
    }

    private fun spawnFrostKillBurst(engine: CombatEngineAPI, loc: Vector2f) {
        val now = engine.getTotalElapsedTime(false)
        val frameGuard = shaderGuardOf(engine)
        if (frameGuard.time != now) {
            frameGuard.time = now
            frameGuard.count = 0
        }
        if (frameGuard.count < MAX_KILL_SHADERS_PER_FRAME) {
            frameGuard.count++
            CrystalFractureWaveShader.emit(
                engine = engine,
                center = loc,
                radius = FROST_EXPLOSION_RADIUS,
                durationSeconds = 0.42f,
                coreColor = CrystalPalette.CHILL_CORE,
                accentColor = CrystalPalette.CHILL_MAIN,
                alphaMult = 0.88f,
                ringCount = 1f,
                thickness = 0.14f,
            )
        }
        val baseAngle = Random.nextFloat() * 60f
        CrystalVfxPrimitives.spawnCrystalCleavageBlades(
            engine = engine,
            center = loc,
            baseAngleDeg = baseAngle,
            bladeLength = FROST_EXPLOSION_RADIUS * 0.72f,
            rootWidth = 5.5f,
            duration = 0.28f,
            coreColor = CrystalPalette.CHILL_CORE,
            fringeColor = CrystalPalette.CHILL_MAIN,
        )
        CrystalVfxPrimitives.spawnHexStarFlare(
            engine = engine,
            center = loc,
            baseAngleDeg = baseAngle,
            lengthStart = 48f,
            lengthEnd = 105f,
            width = 7f,
            duration = 0.30f,
            coreColor = CrystalPalette.CHILL_CORE_ASTD,
            fringeColor = CrystalPalette.CHILL_MAIN_ASTD,
            coreDiscSize = 36f,
            glowPower = 0.22f,
        )
        CrystalVfxPrimitives.spawnHexShardBurst(
            engine = engine,
            center = loc,
            count = 16,
            speedMin = 95f,
            speedMax = 260f,
            sizeMin = 5f,
            sizeMax = 11f,
            coreColor = CrystalPalette.CHILL_CORE,
            fringeColor = CrystalPalette.CHILL_MAIN,
            durationFullLo = 0.12f,
            durationFullHi = 0.24f,
            fadeOut = 0.28f,
        )
        BoxUtilCombatVfx.addNebulaParticle(
            engine,
            loc,
            Vector2f(),
            FROST_EXPLOSION_RADIUS * 0.52f,
            1.80f,
            0.28f,
            0.25f,
            0.62f,
            Color(CrystalPalette.CHILL_MAIN.red, CrystalPalette.CHILL_MAIN.green, CrystalPalette.CHILL_MAIN.blue, 108),
        )
    }

    private fun isExplosionCandidate(entity: CombatEntityAPI): Boolean =
        entity is MissileAPI || (entity is ShipAPI && (entity.isFighter || entity.isDrone))

    private class FrameShaderGuard {
        var time: Float = -1f
        var count: Int = 0
    }

    companion object {
        const val FROST_EXPLOSION_RADIUS = 150f
        val FROST_EXPLOSION_HP_RATIO = ScalingEntry(0.75f, 1.00f, 1.75f)
        private const val CHILL_TICK_SECONDS = 1.0f
        private const val TRACK_TTL_SECONDS = 0.45f
        private const val MAX_TRACKED_SMALLS = 8
        private const val MAX_KILL_SHADERS_PER_FRAME = 3
        private const val EXPLODED_KEY = "astd_hy_cold_ray_exploded"
        private const val SHADER_GUARD_KEY = "astd_hy_cold_ray_shader_guard"

        @Suppress("UNCHECKED_CAST")
        private fun explodedEntitiesOf(engine: CombatEngineAPI): WeakHashMap<CombatEntityAPI, Boolean> =
            engine.customData.getOrPut(EXPLODED_KEY) { WeakHashMap<CombatEntityAPI, Boolean>() }
                as WeakHashMap<CombatEntityAPI, Boolean>

        private fun shaderGuardOf(engine: CombatEngineAPI): FrameShaderGuard =
            engine.customData.getOrPut(SHADER_GUARD_KEY) { FrameShaderGuard() } as FrameShaderGuard
    }
}

class CrystalColdRayWeaponEffect : EveryFrameWeaponEffectPlugin {

    private var beamSerial: Int = 0
    private var activeFadeEntry: CrystalBeamFadeEntry? = null
    private var lastBeam: BeamAPI? = null
    private val trailMistInterval = IntervalUtil(0.11f, 0.17f)
    private val endShardInterval = IntervalUtil(0.055f, 0.085f)

    override fun advance(amount: Float, engine: CombatEngineAPI, weapon: WeaponAPI) {
        if (engine.isPaused) return
        val beam = weapon.beams?.firstOrNull()
        val charge = weapon.chargeLevel.coerceIn(0f, 1f)
        if (beam == null || beam.brightness <= 0.04f) {
            releaseVisuals(engine)
            return
        }

        val from = beam.from
        val to = beam.to
        val len = hypot((to.x - from.x).toDouble(), (to.y - from.y).toDouble()).toFloat()
        if (!len.isFinite() || len < 2f) {
            releaseVisuals(engine)
            return
        }

        val facing = VectorUtils.getAngle(from, to)
        if (beam !== lastBeam) {
            releaseVisuals(engine)
            lastBeam = beam
            CrystalMuzzleFireShader.emitBurst(
                engine = engine,
                muzzle = from,
                facingDeg = facing,
                halfWidthWorld = MUZZLE_BURST_HALF_WIDTH,
                durationSeconds = 0.28f,
                intensity = 0.85f,
                coreColor = CrystalMuzzleFireShader.CHILL_CORE,
                mainColor = CrystalMuzzleFireShader.CHILL_MAIN,
                deepColor = CrystalMuzzleFireShader.CHILL_DEEP,
            )
        }
        val entry = ensureFadeEntry(engine)

        val alpha = (beam.brightness * charge.coerceAtLeast(0.25f)).coerceIn(0f, 1f)
        val pad = (len * 0.035f).coerceIn(8f, 26f)
        val drawLen = len + pad * 2f
        val center = Vector2f((from.x + to.x) * 0.5f, (from.y + to.y) * 0.5f)
        val aspect = (drawLen / (BEAM_HALF_HEIGHT * 2f)).coerceAtLeast(1f)
        val beamWidth = BASE_BEAM_WIDTH * (0.14f + 0.86f * sqrt(alpha))
        val intensity = CrystalColdRayBeamShader.DEFAULT_INTENSITY * alpha

        entry.updateActiveFrame(
            engine = engine,
            from = from,
            to = to,
            center = center,
            facing = facing,
            halfWidthWorld = drawLen * 0.5f,
            halfHeightWorld = BEAM_HALF_HEIGHT,
            aspect = aspect,
            beamWidth = beamWidth,
            intensity = intensity,
            muzzleAlpha = alpha,
        )

        if (amount > 0f && alpha > 0.25f && len >= 36f) {
            trailMistInterval.advance(amount)
            if (trailMistInterval.intervalElapsed()) {
                spawnTrailingFrostMist(engine, from, to, len, alpha)
            }
        }

        if (amount > 0f && alpha > 0.15f) {
            endShardInterval.advance(amount)
            if (endShardInterval.intervalElapsed()) {
                spawnEndpointShards(engine, to, facing, hasTarget = beam.damageTarget != null)
            }
        }
    }

    private fun spawnEndpointShards(
        engine: CombatEngineAPI,
        to: Vector2f,
        facing: Float,
        hasTarget: Boolean,
    ) {
        val count = if (Random.nextFloat() < 0.5f) 2 else 3
        if (hasTarget) {
            CrystalVfxPrimitives.spawnMixedShardBurst(
                engine = engine,
                center = to,
                count = count,
                speedMin = 55f,
                speedMax = 140f,
                sizeMin = 4f,
                sizeMax = 8f,
                coreColor = CrystalPalette.CHILL_CORE,
                fringeColor = CrystalPalette.CHILL_MAIN,
                durationFullLo = 0.08f,
                durationFullHi = 0.18f,
                fadeOut = 0.22f,
                spreadCenterDeg = facing + 180f,
                spreadHalfAngleDeg = 75f,
            )
        } else {
            CrystalVfxPrimitives.spawnMixedShardBurst(
                engine = engine,
                center = to,
                count = count,
                speedMin = 28f,
                speedMax = 85f,
                sizeMin = 3.5f,
                sizeMax = 6.8f,
                coreColor = CrystalPalette.CHILL_CORE,
                fringeColor = CrystalPalette.CHILL_MAIN,
                durationFullLo = 0.10f,
                durationFullHi = 0.22f,
                fadeOut = 0.26f,
                spreadCenterDeg = null,
            )
        }
    }

    private fun spawnTrailingFrostMist(
        engine: CombatEngineAPI,
        from: Vector2f,
        to: Vector2f,
        len: Float,
        alpha: Float,
    ) {
        val t = 0.08f + Random.nextFloat() * 0.84f
        val dirX = (to.x - from.x) / len
        val dirY = (to.y - from.y) / len
        val perpX = -dirY
        val perpY = dirX
        val at = Vector2f(from.x + dirX * (len * t), from.y + dirY * (len * t))
        val side = if (Random.nextBoolean()) 1f else -1f
        val lateralSpeed = (8f + Random.nextFloat() * 16f) * side
        val forwardSpeed = 20f + Random.nextFloat() * 35f
        val vel = Vector2f(
            dirX * forwardSpeed + perpX * lateralSpeed,
            dirY * forwardSpeed + perpY * lateralSpeed,
        )
        val size = 14f + Random.nextFloat() * 12f
        val color = Color(150, 232, 255, (82f * alpha).toInt().coerceIn(0, 255))
        engine.addNebulaSmokeParticle(at, vel, size, 1.95f, 0.36f, 0.22f, 0.62f, color)
    }

    private fun ensureFadeEntry(engine: CombatEngineAPI): CrystalBeamFadeEntry {
        activeFadeEntry?.takeIf { it.isActive }?.let { return it }
        val keyPrefix = "hy_cold_ray:${System.identityHashCode(this)}:${++beamSerial}"
        val entry = CrystalBeamFadeEntry(
            instanceId = "$keyPrefix:shader",
            muzzleSustain = CrystalBeamMuzzleSustainSpec(
                instanceId = "$keyPrefix:muzzle",
                halfWidthWorld = MUZZLE_SUSTAIN_HALF_WIDTH,
                intensity = 0.88f,
                coreColor = CrystalMuzzleFireShader.CHILL_CORE,
                mainColor = CrystalMuzzleFireShader.CHILL_MAIN,
                deepColor = CrystalMuzzleFireShader.CHILL_DEEP,
            ),
            fadeDuration = CrystalBeamFadeEntry.DEFAULT_FADE_DURATION,
            upsertShader = { eng, id, center, facing, halfW, halfH, aspect, bw, intensity ->
                CrystalColdRayBeamShader.upsert(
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
            removeShader = { eng, handle -> CrystalColdRayBeamShader.remove(eng, handle) },
        )
        CrystalBeamFadeGuardian.ensure(engine).register(entry)
        activeFadeEntry = entry
        return entry
    }

    private fun releaseVisuals(engine: CombatEngineAPI) {
        activeFadeEntry?.finishOrFadeOut(engine)
        activeFadeEntry = null
        lastBeam = null
    }

    companion object {
        private const val BEAM_HALF_HEIGHT = 32f
        private const val BASE_BEAM_WIDTH = 0.92f
        private const val MUZZLE_BURST_HALF_WIDTH = 56f
        private const val MUZZLE_SUSTAIN_HALF_WIDTH = 48f
    }
}
