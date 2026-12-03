package cn.kasuminova.astd.combat.effect.crystal

import cn.kasuminova.astd.combat.effect.generic.ProjectileSpecOnFireDispatcher
import cn.kasuminova.astd.impl.render.CrystalBeamEndpointCap
import cn.kasuminova.astd.impl.render.CrystalPalette
import cn.kasuminova.astd.impl.render.CrystalVfxPrimitives
import cn.kasuminova.astd.renderer.boxutil.BoxUtilCombatVfx
import cn.kasuminova.astd.renderer.boxutil.pool.PooledCombatVfx
import cn.kasuminova.astd.renderer.boxutil.pool.TrailLease
import cn.kasuminova.astd.renderer.boxutil.pool.TrailLeaseSpec
import cn.kasuminova.astd.renderer.shader.crystal.CrystalFractureWaveShader
import cn.kasuminova.astd.renderer.shader.crystal.PrismFocusReticleShader
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.BaseEveryFrameCombatPlugin
import com.fs.starfarer.api.combat.BeamAPI
import com.fs.starfarer.api.combat.BeamEffectPlugin
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.DamagingProjectileAPI
import com.fs.starfarer.api.combat.EveryFrameWeaponEffectPlugin
import com.fs.starfarer.api.combat.MissileAPI
import com.fs.starfarer.api.combat.OnFireEffectPlugin
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.WeaponAPI
import com.fs.starfarer.api.impl.combat.dem.DEMEffect
import com.fs.starfarer.api.input.InputEventAPI
import com.fs.starfarer.api.util.IntervalUtil
import com.fs.starfarer.api.util.Misc
import org.lazywizard.lazylib.VectorUtils
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import java.util.IdentityHashMap
import kotlin.math.hypot
import kotlin.random.Random

class CrystalPermafrostDemOnFireEffect : OnFireEffectPlugin {

    private val dispatcher = ProjectileSpecOnFireDispatcher()
    private val demEffect = DEMEffect()

    override fun onFire(projectile: DamagingProjectileAPI, weapon: WeaponAPI, engine: CombatEngineAPI) {
        dispatcher.onFire(projectile, weapon, engine)
        demEffect.onFire(projectile, weapon, engine)
        val missile = projectile as? MissileAPI ?: return
        engine.addPlugin(PermafrostDemFlightVfxPlugin(missile))
    }
}

private class PermafrostDemFlightVfxPlugin(
    private val missile: MissileAPI,
) : BaseEveryFrameCombatPlugin() {

    private val flakeInterval = IntervalUtil(0.10f, 0.14f)
    private var lastLoc: Vector2f = Vector2f(missile.location)
    private var done = false

    override fun advance(amount: Float, events: MutableList<InputEventAPI>?) {
        if (done) return
        val engine = Global.getCombatEngine() ?: run {
            done = true
            return
        }
        if (engine.isPaused) return

        if (!engine.isEntityInPlay(missile) || missile.isExpired) {
            spawnShatterDeath(engine, lastLoc)
            done = true
            engine.removePlugin(this)
            return
        }
        lastLoc.set(missile.location)

        flakeInterval.advance(amount)
        if (flakeInterval.intervalElapsed()) {
            val back = Misc.getUnitVectorAtDegreeAngle(missile.facing + 180f)
            val tailPos = Vector2f(missile.location.x + back.x * 13f, missile.location.y + back.y * 13f)
            CrystalVfxPrimitives.spawnHexShardBurst(
                engine = engine,
                center = tailPos,
                count = 1,
                speedMin = 15f,
                speedMax = 45f,
                sizeMin = 4f,
                sizeMax = 7.5f,
                coreColor = CrystalPalette.CHILL_CORE,
                fringeColor = CrystalPalette.CHILL_MAIN,
                durationFullLo = 0.14f,
                durationFullHi = 0.24f,
                fadeOut = 0.28f,
                spreadCenterDeg = missile.facing + 180f,
                spreadHalfAngleDeg = 42f,
            )
        }
    }

    private fun spawnShatterDeath(engine: CombatEngineAPI, loc: Vector2f) {
        CrystalFractureWaveShader.emit(
            engine = engine,
            center = loc,
            radius = 62f,
            durationSeconds = 0.34f,
            coreColor = CrystalPalette.CHILL_CORE,
            accentColor = CrystalPalette.CHILL_MAIN,
            alphaMult = 0.78f,
            ringCount = 1f,
            thickness = 0.16f,
        )
        CrystalVfxPrimitives.spawnHexShardBurst(
            engine = engine,
            center = loc,
            count = 18,
            speedMin = 65f,
            speedMax = 195f,
            sizeMin = 5f,
            sizeMax = 11f,
            coreColor = CrystalPalette.CHILL_CORE,
            fringeColor = CrystalPalette.CHILL_MAIN,
            durationFullLo = 0.12f,
            durationFullHi = 0.24f,
            fadeOut = 0.30f,
        )
    }
}

class CrystalPermafrostDemTargetingEffect : EveryFrameWeaponEffectPlugin {

    private var aimElapsed: Float = 0f
    private var brakeBurstSpawned: Boolean = false
    private val reticleId = "hy_permafrost_dem_aim:" + System.identityHashCode(this)

    override fun advance(amount: Float, engine: CombatEngineAPI, weapon: WeaponAPI) {
        if (engine.isPaused || amount <= 0f) return
        val beam = weapon.beams?.firstOrNull()
        if (beam == null || !weapon.isFiring || beam.brightness <= 0.04f) {
            aimElapsed = 0f
            brakeBurstSpawned = false
            return
        }

        aimElapsed += amount
        val progress = (aimElapsed / TARGETING_DURATION).coerceIn(0.05f, 1f)
        val facing = VectorUtils.getAngle(beam.from, beam.to)
        if (!brakeBurstSpawned) {
            brakeBurstSpawned = true
            repeat(6) { i ->
                val deg = i * 60f + Random.nextFloat() * 15f
                val rad = Math.toRadians(deg.toDouble())
                val vel = Vector2f(kotlin.math.cos(rad).toFloat() * 68f, kotlin.math.sin(rad).toFloat() * 68f)
                BoxUtilCombatVfx.addNebulaParticle(
                    engine,
                    Vector2f(beam.from),
                    vel,
                    36f,
                    1.5f,
                    0.12f,
                    0.35f,
                    0.65f,
                    Color(CrystalPalette.CHILL_MAIN.red, CrystalPalette.CHILL_MAIN.green, CrystalPalette.CHILL_MAIN.blue, 145),
                )
            }
        }
        PrismFocusReticleShader.upsert(
            engine = engine,
            instanceId = reticleId,
            center = beam.from,
            facingDeg = facing,
            radius = 58f,
            chargeLevel = progress,
            alphaMult = 0.96f,
            aspectFlat = 1.0f,
            coreColor = CrystalPalette.CHILL_CORE,
            accentColor = CrystalPalette.CHILL_MAIN,
        )
    }

    companion object {
        private const val TARGETING_DURATION = 0.55f
    }
}

class CrystalPermafrostDemPayloadBeamEffect : BeamEffectPlugin {

    private var chillElapsed: Float = 0f
    private var chillApplied: Int = 0
    private var lastBeam: BeamAPI? = null
    private val hitBurstInterval = IntervalUtil(0.055f, 0.085f)

    override fun advance(amount: Float, engine: CombatEngineAPI, beam: BeamAPI) {
        if (engine.isPaused || amount <= 0f) return
        if (beam.brightness < 0.85f) return
        if (beam !== lastBeam) {
            lastBeam = beam
            chillElapsed = 0f
            chillApplied = 0
        }

        val target = beam.damageTarget ?: return
        if (target is ShipAPI && target.isAlive && !target.isHulk && chillApplied < MAX_CHILL_STACKS) {
            chillElapsed += amount
            while (chillElapsed >= CHILL_STEP_SECONDS && chillApplied < MAX_CHILL_STACKS) {
                chillElapsed -= CHILL_STEP_SECONDS
                chillApplied++
                CrystalStatusAccess.addChill(target, engine, 1)
            }
        }

        hitBurstInterval.advance(amount)
        if (hitBurstInterval.intervalElapsed()) {
            val facing = VectorUtils.getAngle(beam.from, beam.to)
            CrystalVfxPrimitives.spawnHexShardBurst(
                engine = engine,
                center = beam.to,
                count = 7,
                speedMin = 95f,
                speedMax = 260f,
                sizeMin = 6f,
                sizeMax = 13f,
                coreColor = CrystalPalette.CHILL_CORE,
                fringeColor = CrystalPalette.CHILL_MAIN,
                durationFullLo = 0.14f,
                durationFullHi = 0.28f,
                fadeOut = 0.34f,
                spreadCenterDeg = facing + 180f,
                spreadHalfAngleDeg = 75f,
            )
            BoxUtilCombatVfx.addNebulaParticle(
                engine,
                Vector2f(beam.to),
                Vector2f(),
                64f + Random.nextFloat() * 34f,
                1.7f,
                0.10f,
                0.35f,
                0.90f,
                Color(CrystalPalette.CHILL_CORE.red, CrystalPalette.CHILL_CORE.green, CrystalPalette.CHILL_CORE.blue, 140),
            )
        }
    }

    companion object {
        private const val PAYLOAD_DURATION = 1.0f
        private const val MAX_CHILL_STACKS = 15
        private const val CHILL_STEP_SECONDS = PAYLOAD_DURATION / MAX_CHILL_STACKS
    }
}

class CrystalPermafrostDemPayloadVfx : EveryFrameWeaponEffectPlugin {

    private class BeamState(val keyPrefix: String) {
        var beam: BeamAPI? = null
        var coreLease: TrailLease? = null
        var mainLease: TrailLease? = null
        var mistLease: TrailLease? = null
        var elapsed: Float = 0f
        var fireImpactSpawned: Boolean = false
        val arcInterval = IntervalUtil(0.07f, 0.10f)
        val cap = CrystalBeamEndpointCap(
            keyPrefix = keyPrefix,
            coreColor = CrystalPalette.CHILL_CORE,
            fringeColor = CrystalPalette.CHILL_MAIN,
            startGlowSize = 28f,
            startCrossLength = 210f,
            startCrossWidth = 24f,
            endGlowSize = 34f,
            endCrossLength = 240f,
            endCrossWidth = 26f,
            useVoidField = false,
        )
    }

    override fun advance(amount: Float, engine: CombatEngineAPI, weapon: WeaponAPI) {
        if (engine.isPaused) return
        val states = statesOf(engine)
        val beam = weapon.beams?.firstOrNull()
        if (beam == null || !weapon.isFiring || beam.brightness <= 0.04f) {
            states.remove(weapon)?.let { releaseState(it) }
            return
        }

        var state = states[weapon]
        if (state == null) {
            state = BeamState("hy_permafrost_payload:" + System.identityHashCode(weapon))
            states[weapon] = state
        } else if (state.beam !== beam) {
            releaseState(state)
            state.elapsed = 0f
            state.fireImpactSpawned = false
        }
        state.beam = beam
        state.elapsed += amount

        val from = beam.from
        val to = beam.to
        val length = hypot((to.x - from.x).toDouble(), (to.y - from.y).toDouble()).toFloat()
        if (length < 2f) {
            releaseState(state)
            return
        }
        val facing = VectorUtils.getAngle(from, to)
        val alpha = beam.brightness.coerceIn(0f, 1f)
        val ramp = (state.elapsed / 0.12f).coerceIn(0.15f, 1f) * alpha

        if (!state.fireImpactSpawned && alpha >= 0.90f) {
            state.fireImpactSpawned = true
            spawnFireImpact(engine, from, to, facing)
        }

        state.coreLease = ensureLease(engine, state.coreLease, CrystalVfxPrimitives.BEAM_FACET_POOL_KEY, from, facing, length, 8f, CrystalPalette.CHILL_CORE, 620f)
        state.mainLease = ensureLease(engine, state.mainLease, CrystalVfxPrimitives.BEAM_FACET_POOL_KEY, from, facing, length, 22f, CrystalPalette.CHILL_MAIN, 420f)
        state.mistLease = ensureLease(engine, state.mistLease, CrystalVfxPrimitives.BEAM_MIST_POOL_KEY, from, facing, length, 38f, CrystalPalette.CHILL_MIST, 280f)

        state.coreLease?.let { updateLease(it, from, facing, length, 8f * ramp.coerceAtLeast(0.25f), 0.84f * ramp, 0.52f * ramp); it.touch() }
        state.mainLease?.let { updateLease(it, from, facing, length, 22f * ramp.coerceAtLeast(0.25f), 0.58f * ramp, 0.30f * ramp); it.touch() }
        state.mistLease?.let { updateLease(it, from, facing, length, 38f * ramp.coerceAtLeast(0.25f), 0.32f * ramp, 0.14f * ramp); it.touch() }

        state.cap.sync(engine, from, to, facing, ramp, endScale = if (beam.damageTarget != null) 1.25f else 0.90f)

        if (alpha >= 0.85f) {
            state.arcInterval.advance(amount)
            if (state.arcInterval.intervalElapsed()) {
                engine.spawnEmpArcVisual(from, null, to, null, 14f, CrystalPalette.CHILL_MAIN, CrystalPalette.CHILL_CORE)
            }
        }
    }

    private fun spawnFireImpact(engine: CombatEngineAPI, from: Vector2f, to: Vector2f, facing: Float) {
        CrystalVfxPrimitives.spawnDistortion(
            engine = engine,
            center = from,
            sizeIn = 20f,
            sizeFull = 72f,
            sizeOut = 140f,
            powerIn = 0.25f,
            powerFull = 0.48f,
            powerOut = 0f,
            fadeIn = 0.04f,
            full = 0.10f,
            fadeOut = 0.26f,
        )
        CrystalVfxPrimitives.spawnHexStarFlare(
            engine = engine,
            center = from,
            baseAngleDeg = facing + 30f,
            lengthStart = 95f,
            lengthEnd = 210f,
            width = 16f,
            duration = 0.40f,
            coreColor = CrystalPalette.CHILL_CORE_ASTD,
            fringeColor = CrystalPalette.CHILL_MAIN_ASTD,
            coreDiscSize = 68f,
            glowPower = 0.28f,
        )
        CrystalFractureWaveShader.emit(
            engine = engine,
            center = to,
            radius = 125f,
            durationSeconds = 0.48f,
            coreColor = CrystalPalette.CHILL_CORE,
            accentColor = CrystalPalette.CHILL_MAIN,
            alphaMult = 0.92f,
            ringCount = 2f,
            thickness = 0.16f,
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
        speed: Float,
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
                endWidth = width * 0.92f,
                coreColor = color,
                fringeColor = CrystalPalette.CHILL_MAIN,
                startAlpha = 0.92f,
                endAlpha = 0.92f,
                startEmissiveAlpha = 1.1f,
                endEmissiveAlpha = 1.1f,
                texturePixels = 256f,
                textureSpeed = speed,
                watchdogHeartbeat = 0.16f,
                watchdogFadeOut = 0.30f,
            ),
        )
        if (lease == null) log.warn("[ASTD] 永冻霜流 DEM 载荷束体租约检出失败")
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
        e.endWidth = width * 0.92f
        e.startColorAlpha = alpha
        e.endColorAlpha = alpha
        e.startEmissiveAlpha = emissive
        e.endEmissiveAlpha = emissive
    }

    private fun releaseState(state: BeamState) {
        state.coreLease?.release(0.28f)
        state.mainLease?.release(0.28f)
        state.mistLease?.release(0.32f)
        state.coreLease = null
        state.mainLease = null
        state.mistLease = null
        state.cap.retire()
    }

    companion object {
        private val log = Global.getLogger(CrystalPermafrostDemPayloadVfx::class.java)
        private const val STATES_KEY = "astd_hy_permafrost_dem_payload_vfx"

        @Suppress("UNCHECKED_CAST")
        private fun statesOf(engine: CombatEngineAPI): IdentityHashMap<WeaponAPI, BeamState> =
            engine.customData.getOrPut(STATES_KEY) { IdentityHashMap<WeaponAPI, BeamState>() }
                as IdentityHashMap<WeaponAPI, BeamState>
    }
}
