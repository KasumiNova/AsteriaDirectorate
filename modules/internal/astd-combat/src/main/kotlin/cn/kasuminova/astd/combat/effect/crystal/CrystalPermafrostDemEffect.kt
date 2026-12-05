package cn.kasuminova.astd.combat.effect.crystal

import cn.kasuminova.astd.api.difficulty.ScalingEntry
import cn.kasuminova.astd.combat.effect.generic.ProjectileSpecOnFireDispatcher
import cn.kasuminova.astd.impl.combat.DcrDamageAttribution
import cn.kasuminova.astd.impl.difficulty.DifficultyTuningImpl
import cn.kasuminova.astd.impl.render.CrystalPalette
import cn.kasuminova.astd.impl.render.CrystalVfxPrimitives
import cn.kasuminova.astd.renderer.boxutil.BoxUtilCombatVfx
import cn.kasuminova.astd.renderer.shader.crystal.CrystalFractureWaveShader
import cn.kasuminova.astd.renderer.shader.crystal.CrystalMuzzleFireShader
import cn.kasuminova.astd.renderer.shader.crystal.CrystalPermafrostDemBeamShader
import cn.kasuminova.astd.renderer.shader.crystal.PrismFocusReticleShader
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.BaseEveryFrameCombatPlugin
import com.fs.starfarer.api.combat.BeamAPI
import com.fs.starfarer.api.combat.BeamEffectPlugin
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.DamageType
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
import kotlin.math.sqrt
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
                    28f,
                    1.85f,
                    0.30f,
                    0.30f,
                    0.72f,
                    Color(CrystalPalette.CHILL_MAIN.red, CrystalPalette.CHILL_MAIN.green, CrystalPalette.CHILL_MAIN.blue, 112),
                )
            }
        }
        PrismFocusReticleShader.upsert(
            engine = engine,
            instanceId = reticleId,
            center = beam.from,
            facingDeg = facing,
            radius = 74f,
            chargeLevel = progress,
            alphaMult = 0.96f,
            aspectFlat = 2.05f,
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
    private var pendingEnergyTime: Float = 0f
    private var energyDealtThisBeam: Float = 0f
    private var lastBeam: BeamAPI? = null
    private val hitBurstInterval = IntervalUtil(0.055f, 0.085f)

    override fun advance(amount: Float, engine: CombatEngineAPI, beam: BeamAPI) {
        if (engine.isPaused || amount <= 0f) return
        if (beam !== lastBeam) {
            lastBeam = beam
            chillElapsed = 0f
            chillApplied = 0
            pendingEnergyTime = 0f
            energyDealtThisBeam = 0f
        }

        val isPlayer = (beam.source?.owner ?: 1) == 0
        val fragTarget = DifficultyTuningImpl.valueFor(FRAG_DAMAGE, isPlayer).coerceAtLeast(0f)
        beam.damage.modifier.modifyMult(FRAG_SCALE_MOD_ID, fragTarget / BASE_FRAG_DAMAGE)

        val target = beam.damageTarget ?: run {
            pendingEnergyTime = 0f
            return
        }

        val brightness = beam.brightness.coerceIn(0f, 1f)
        pendingEnergyTime += amount * brightness
        if (beam.didDamageThisFrame() && pendingEnergyTime > 0f) {
            val energyTarget = DifficultyTuningImpl.valueFor(ENERGY_DAMAGE, isPlayer).coerceAtLeast(0f)
            val statMult = (beam.source?.mutableStats?.energyWeaponDamageMult?.modifiedValue ?: 1f).coerceAtLeast(0f)
            val maxEnergy = energyTarget * statMult
            val remainingEnergy = (maxEnergy - energyDealtThisBeam).coerceAtLeast(0f)
            val frameEnergy = (maxEnergy * (pendingEnergyTime / EFFECTIVE_BEAM_WINDOW).coerceAtMost(0.35f))
                .coerceAtMost(remainingEnergy)
            pendingEnergyTime = 0f
            if (frameEnergy > 0f) {
                energyDealtThisBeam += frameEnergy
                engine.applyDamage(
                    target,
                    Vector2f(beam.to),
                    frameEnergy,
                    DamageType.ENERGY,
                    0f,
                    false,
                    false,
                    beam.source,
                    false,
                )
                DcrDamageAttribution.clarify(beam.source, target, DamageType.ENERGY, frameEnergy, 0f, beam.weapon?.displayName)
            }
        }

        if (brightness < 0.85f) return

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
            CrystalVfxPrimitives.spawnMixedShardBurst(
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
                48f + Random.nextFloat() * 26f,
                2.05f,
                0.32f,
                0.30f,
                0.96f,
                Color(CrystalPalette.CHILL_CORE.red, CrystalPalette.CHILL_CORE.green, CrystalPalette.CHILL_CORE.blue, 112),
            )
        }
    }

    companion object {
        val ENERGY_DAMAGE = ScalingEntry(1500f, 2000f, 3500f)
        val FRAG_DAMAGE = ScalingEntry(5000f, 6000f, 9000f)
        private const val BASE_FRAG_DAMAGE = 6000f
        private const val FRAG_SCALE_MOD_ID = "astd_hy_permafrost_dem_frag_scale"
        private const val EFFECTIVE_BEAM_WINDOW = 0.84f
        private const val MAX_CHILL_STACKS = 12
        private const val CHILL_STEP_SECONDS = EFFECTIVE_BEAM_WINDOW / MAX_CHILL_STACKS
    }
}

class CrystalPermafrostDemPayloadVfx : EveryFrameWeaponEffectPlugin {

    private class BeamState(
        val weapon: WeaponAPI,
        val keyPrefix: String,
        val states: IdentityHashMap<WeaponAPI, BeamState>,
    ) {
        var beam: BeamAPI? = null
        var elapsed: Float = 0f
        var fireImpactSpawned: Boolean = false
        val arcInterval = IntervalUtil(0.11f, 0.16f)
        val trailMistInterval = IntervalUtil(0.08f, 0.13f)
        val endShardInterval = IntervalUtil(0.07f, 0.10f)
        val fadeEntry = CrystalBeamFadeEntry(
            instanceId = "$keyPrefix:shader",
            muzzleSustain = CrystalBeamMuzzleSustainSpec(
                instanceId = "$keyPrefix:muzzle",
                halfWidthWorld = MUZZLE_SUSTAIN_HALF_WIDTH,
                intensity = 0.96f,
                coreColor = CrystalMuzzleFireShader.CHILL_CORE,
                mainColor = CrystalMuzzleFireShader.CHILL_MAIN,
                deepColor = CrystalMuzzleFireShader.CHILL_DEEP,
            ),
            fadeDuration = CrystalBeamFadeEntry.DEFAULT_FADE_DURATION,
            upsertShader = { eng, id, center, facing, halfW, halfH, aspect, bw, intensity ->
                CrystalPermafrostDemBeamShader.upsert(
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
            removeShader = { eng, handle -> CrystalPermafrostDemBeamShader.remove(eng, handle) },
            onFinished = {
                if (states[weapon] === this) {
                    states.remove(weapon)
                }
            },
        )
    }

    private var serial: Int = 0

    override fun advance(amount: Float, engine: CombatEngineAPI, weapon: WeaponAPI) {
        if (engine.isPaused) return
        val states = statesOf(engine)
        val beam = weapon.beams?.firstOrNull()
        if (beam == null || !weapon.isFiring || beam.brightness <= 0.04f) {
            states.remove(weapon)?.fadeEntry?.finishOrFadeOut(engine)
            return
        }

        val from = beam.from
        val to = beam.to
        val length = hypot((to.x - from.x).toDouble(), (to.y - from.y).toDouble()).toFloat()
        if (!length.isFinite() || length < 2f) {
            states.remove(weapon)?.fadeEntry?.finishOrFadeOut(engine)
            return
        }

        var state = states[weapon]
        if (state != null && (!state.fadeEntry.isActive || state.beam !== beam)) {
            state.fadeEntry.finishOrFadeOut(engine)
            states.remove(weapon)
            state = null
        }
        if (state == null) {
            val prefix = "hy_permafrost_payload:${System.identityHashCode(weapon)}:${++serial}"
            state = BeamState(weapon, prefix, states)
            states[weapon] = state
            CrystalBeamFadeGuardian.ensure(engine).register(state.fadeEntry)
        }
        state.beam = beam
        state.elapsed += amount

        val facing = VectorUtils.getAngle(from, to)
        val alpha = beam.brightness.coerceIn(0f, 1f)
        val ramp = (state.elapsed / 0.12f).coerceIn(0.15f, 1f) * alpha

        if (!state.fireImpactSpawned && alpha >= 0.90f) {
            state.fireImpactSpawned = true
            spawnFireImpact(engine, from, to, facing)
        }

        // Shader 两端在 v_uv.x = 0.032 / 0.968 对齐炮口与末端，沿轴向外扩保证精准贴合。
        val pad = (length * 0.0342f).coerceIn(14f, 56f)
        val drawLen = length + pad * 2f
        val halfWidthWorld = drawLen * 0.5f
        val halfHeightWorld = (beam.width * 2.5f).coerceIn(74f, 88f)
        val center = Vector2f((from.x + to.x) * 0.5f, (from.y + to.y) * 0.5f)
        val aspect = (halfWidthWorld / halfHeightWorld).coerceAtLeast(1f)
        val beamWidth = BASE_BEAM_WIDTH * (0.14f + 0.86f * sqrt(ramp))
        val intensity = CrystalPermafrostDemBeamShader.DEFAULT_INTENSITY * ramp

        state.fadeEntry.updateActiveFrame(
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
            muzzleAlpha = ramp,
        )

        if (amount > 0f && ramp > 0.25f && length >= 56f) {
            state.trailMistInterval.advance(amount)
            if (state.trailMistInterval.intervalElapsed()) {
                spawnTrailingBlizzardMist(engine, from, to, length, ramp)
            }
        }

        if (amount > 0f && ramp > 0.20f && beam.damageTarget == null) {
            state.endShardInterval.advance(amount)
            if (state.endShardInterval.intervalElapsed()) {
                CrystalVfxPrimitives.spawnMixedShardBurst(
                    engine = engine,
                    center = to,
                    count = if (Random.nextBoolean()) 2 else 3,
                    speedMin = 38f,
                    speedMax = 108f,
                    sizeMin = 4.5f,
                    sizeMax = 8.5f,
                    coreColor = CrystalPalette.CHILL_CORE,
                    fringeColor = CrystalPalette.CHILL_MAIN,
                    durationFullLo = 0.10f,
                    durationFullHi = 0.22f,
                    fadeOut = 0.28f,
                    spreadCenterDeg = null,
                )
            }
        }

        if (alpha >= 0.85f) {
            state.arcInterval.advance(amount)
            if (state.arcInterval.intervalElapsed()) {
                engine.spawnEmpArcVisual(from, null, to, null, 14f, CrystalPalette.CHILL_MAIN, CrystalPalette.CHILL_CORE)
            }
        }
    }

    private fun spawnTrailingBlizzardMist(
        engine: CombatEngineAPI,
        from: Vector2f,
        to: Vector2f,
        length: Float,
        ramp: Float,
    ) {
        val dirX = (to.x - from.x) / length
        val dirY = (to.y - from.y) / length
        val perpX = -dirY
        val perpY = dirX
        val count = if (length > 560f && Random.nextBoolean()) 2 else 1
        repeat(count) {
            val t = 0.08f + Random.nextFloat() * 0.84f
            val side = if (Random.nextBoolean()) 1f else -1f
            val offset = (Random.nextFloat() * 14f) * side
            val at = Vector2f(
                from.x + dirX * (length * t) + perpX * offset,
                from.y + dirY * (length * t) + perpY * offset,
            )
            val lateralSpeed = (14f + Random.nextFloat() * 26f) * side
            val forwardSpeed = 28f + Random.nextFloat() * 52f
            val vel = Vector2f(
                dirX * forwardSpeed + perpX * lateralSpeed,
                dirY * forwardSpeed + perpY * lateralSpeed,
            )
            val size = 24f + Random.nextFloat() * 16f
            val color = Color(150, 230, 255, (92f * ramp).toInt().coerceIn(0, 255))
            engine.addNebulaSmokeParticle(at, vel, size, 1.95f, 0.36f, 0.22f, 0.78f, color)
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
        CrystalMuzzleFireShader.emitBurst(
            engine = engine,
            muzzle = from,
            facingDeg = facing,
            halfWidthWorld = MUZZLE_BURST_HALF_WIDTH,
            durationSeconds = 0.42f,
            intensity = 1.02f,
            coreColor = CrystalMuzzleFireShader.CHILL_CORE,
            mainColor = CrystalMuzzleFireShader.CHILL_MAIN,
            deepColor = CrystalMuzzleFireShader.CHILL_DEEP,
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

    companion object {
        private const val STATES_KEY = "astd_hy_permafrost_dem_payload_vfx"
        private const val BASE_BEAM_WIDTH = 1.08f
        private const val MUZZLE_BURST_HALF_WIDTH = 128f
        private const val MUZZLE_SUSTAIN_HALF_WIDTH = 108f

        @Suppress("UNCHECKED_CAST")
        private fun statesOf(engine: CombatEngineAPI): IdentityHashMap<WeaponAPI, BeamState> =
            engine.customData.getOrPut(STATES_KEY) { IdentityHashMap<WeaponAPI, BeamState>() }
                as IdentityHashMap<WeaponAPI, BeamState>
    }
}
