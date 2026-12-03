package cn.kasuminova.astd.combat.effect.crystal

import cn.kasuminova.astd.impl.combat.ExplosionStrikeImpl
import cn.kasuminova.astd.impl.combat.FullExplosionFalloffImpl
import cn.kasuminova.astd.impl.render.CrystalBeamEndpointCap
import cn.kasuminova.astd.impl.render.CrystalPalette
import cn.kasuminova.astd.impl.render.CrystalVfxPrimitives
import cn.kasuminova.astd.renderer.boxutil.BoxUtilCombatVfx
import cn.kasuminova.astd.renderer.boxutil.pool.PooledCombatVfx
import cn.kasuminova.astd.renderer.boxutil.pool.TrailLease
import cn.kasuminova.astd.renderer.boxutil.pool.TrailLeaseSpec
import cn.kasuminova.astd.renderer.shader.crystal.CrystalFractureWaveShader
import com.fs.starfarer.api.Global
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
                CrystalVfxPrimitives.spawnHexShardBurst(
                    engine = engine,
                    center = beam.to,
                    count = 2,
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
        val damage = entry.maxHp.coerceAtLeast(1f)
        val source = beam.source
        val owner = source?.owner ?: 0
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
            FROST_EXPLOSION_RADIUS * 0.65f,
            1.4f,
            0.08f,
            0.25f,
            0.55f,
            Color(CrystalPalette.CHILL_MAIN.red, CrystalPalette.CHILL_MAIN.green, CrystalPalette.CHILL_MAIN.blue, 130),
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
        private const val CHILL_TICK_SECONDS = 0.5f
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

    private var coreLease: TrailLease? = null
    private var fringeLease: TrailLease? = null
    private val endpointCap = CrystalBeamEndpointCap(
        keyPrefix = "hy_cold_ray:" + System.identityHashCode(this),
        coreColor = CrystalPalette.CHILL_CORE,
        fringeColor = CrystalPalette.CHILL_MAIN,
        startGlowSize = 14f,
        startCrossLength = 68f,
        startCrossWidth = 12f,
        endGlowSize = 16f,
        endCrossLength = 84f,
        endCrossWidth = 14f,
        useVoidField = false,
    )

    override fun advance(amount: Float, engine: CombatEngineAPI, weapon: WeaponAPI) {
        if (engine.isPaused) return
        val beam = weapon.beams?.firstOrNull()
        val charge = weapon.chargeLevel.coerceIn(0f, 1f)
        if (beam == null || beam.brightness <= 0.04f) {
            releaseVisuals()
            return
        }

        val from = beam.from
        val to = beam.to
        val len = hypot((to.x - from.x).toDouble(), (to.y - from.y).toDouble()).toFloat()
        if (len < 2f) {
            releaseVisuals()
            return
        }

        val facing = VectorUtils.getAngle(from, to)
        val alpha = (beam.brightness * charge.coerceAtLeast(0.25f)).coerceIn(0f, 1f)
        val core = ensureLease(engine, coreLease, isCore = true, from, facing, len) { coreLease = it }
        val fringe = ensureLease(engine, fringeLease, isCore = false, from, facing, len) { fringeLease = it }

        core?.let {
            updateBeamLease(it, from, facing, len, width = 2.6f * alpha.coerceAtLeast(0.35f), alpha = 0.80f * alpha, emissive = 0.45f * alpha)
            it.touch()
        }
        fringe?.let {
            updateBeamLease(it, from, facing, len, width = 7.5f * alpha.coerceAtLeast(0.35f), alpha = 0.56f * alpha, emissive = 0.24f * alpha)
            it.touch()
        }

        val hitScale = if (beam.damageTarget != null) 1.20f else 0.78f
        endpointCap.sync(engine, from, to, facing, alpha, endScale = hitScale)
    }

    private fun ensureLease(
        engine: CombatEngineAPI,
        current: TrailLease?,
        isCore: Boolean,
        from: Vector2f,
        facing: Float,
        length: Float,
        assign: (TrailLease?) -> Unit,
    ): TrailLease? {
        if (current != null && current.active && !current.entity.hasDelete() && current.entity.isValid) return current
        val lease = PooledCombatVfx.checkoutTrail(
            engine,
            CrystalVfxPrimitives.BEAM_FACET_POOL_KEY,
            TrailLeaseSpec(
                location = Vector2f(from),
                facingDeg = facing,
                nodes = listOf(Vector2f(0f, 0f), Vector2f(length, 0f)),
                startWidth = if (isCore) 3.8f else 10.5f,
                endWidth = if (isCore) 3.4f else 9.5f,
                coreColor = if (isCore) CrystalPalette.CHILL_CORE else CrystalPalette.CHILL_MAIN,
                fringeColor = CrystalPalette.CHILL_MAIN,
                startAlpha = 0.9f,
                endAlpha = 0.9f,
                startEmissiveAlpha = if (isCore) 1.3f else 0.8f,
                endEmissiveAlpha = if (isCore) 1.3f else 0.8f,
                texturePixels = 160f,
                textureSpeed = if (isCore) 520f else 360f,
                watchdogHeartbeat = 0.14f,
                watchdogFadeOut = 0.14f,
            ),
        )
        if (lease == null) {
            log.warn("[ASTD] 寒芒析射流束体租约检出失败（isCore=$isCore），跳过该层")
        }
        assign(lease)
        return lease
    }

    private fun updateBeamLease(lease: TrailLease, from: Vector2f, facing: Float, length: Float, width: Float, alpha: Float, emissive: Float) {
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
        e.endWidth = width * 0.92f
        e.startColorAlpha = alpha
        e.endColorAlpha = alpha
        e.startEmissiveAlpha = emissive
        e.endEmissiveAlpha = emissive
    }

    private fun releaseVisuals() {
        coreLease?.release(0.14f)
        fringeLease?.release(0.14f)
        coreLease = null
        fringeLease = null
        endpointCap.retire()
    }

    companion object {
        private val log = Global.getLogger(CrystalColdRayWeaponEffect::class.java)
    }
}
