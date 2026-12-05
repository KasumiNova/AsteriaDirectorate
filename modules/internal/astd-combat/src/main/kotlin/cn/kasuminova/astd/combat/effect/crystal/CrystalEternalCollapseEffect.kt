package cn.kasuminova.astd.combat.effect.crystal

import cn.kasuminova.astd.impl.combat.DcrDamageAttribution
import cn.kasuminova.astd.impl.combat.ExplosionStrikeImpl
import cn.kasuminova.astd.impl.combat.FullExplosionFalloffImpl
import cn.kasuminova.astd.impl.render.CrystalPalette
import cn.kasuminova.astd.impl.render.CrystalVfxPrimitives
import cn.kasuminova.astd.renderer.effect.arc.EmpArcMode
import cn.kasuminova.astd.renderer.effect.arc.EmpArcVfx
import cn.kasuminova.astd.renderer.shader.base.ShaderHandle
import cn.kasuminova.astd.renderer.shader.base.ShaderUniformValue
import cn.kasuminova.astd.renderer.shader.crystal.CrystalEternalCollapseBeamShader
import cn.kasuminova.astd.renderer.shader.crystal.CrystalEternalCollapseChargeShader
import cn.kasuminova.astd.renderer.shader.crystal.CrystalMuzzleFireShader
import cn.kasuminova.astd.renderer.shader.crystal.CrystalNegentropyExplosionShader
import com.fs.starfarer.api.combat.BeamAPI
import com.fs.starfarer.api.combat.BeamEffectPlugin
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.DamageType
import com.fs.starfarer.api.combat.EveryFrameWeaponEffectPlugin
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.WeaponAPI
import org.lazywizard.lazylib.MathUtils
import org.lazywizard.lazylib.VectorUtils
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import kotlin.math.hypot
import kotlin.math.sqrt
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
        val dpsDamage = beam.damage?.takeIf { it.isDps }?.computeDamageDealt(1f)?.takeIf { it > 0f }
            ?: beam.damage?.damage?.takeIf { it > 0f }
            ?: beam.weapon?.damage?.damage
        val weaponPanelBurst = dpsDamage?.let { it * BURST_DURATION } ?: PANEL_BURST_DAMAGE
        val thunderDamage = weaponPanelBurst * THUNDER_DAMAGE_RATIO
        val hitPoint = Vector2f(beam.to)
        val source = beam.source
        val owner = source?.owner ?: 0
        val weaponName = beam.weapon?.displayName
        val shieldCovers = ExplosionStrikeImpl.shieldCovers(target, hitPoint)
        val pierceShield = shieldCovers && Random.nextFloat() < SHIELD_PIERCE_CHANCE

        val targetPoint = if (pierceShield) {
            MathUtils.getRandomPointInCircle(target.location, target.collisionRadius * 0.45f)
        } else {
            hitPoint
        }

        EmpArcVfx.spawnVisual(
            engine = engine,
            from = Vector2f(beam.from),
            fromEntity = source,
            to = targetPoint,
            toEntity = target,
            thickness = if (pierceShield) PIERCE_ARC_THICKNESS else NORMAL_ARC_THICKNESS,
            fringeColor = if (pierceShield) PIERCE_ARC_FRINGE else NORMAL_ARC_FRINGE,
            coreColor = if (pierceShield) PIERCE_ARC_CORE else NORMAL_ARC_CORE,
            durationSeconds = ARC_DURATION_SECONDS,
            mode = EmpArcMode.FLOWING_CHASE,
            onArrive = { impactPoint ->
                settleFrostThunderExplosion(
                    engine = engine,
                    source = source,
                    owner = owner,
                    target = target,
                    impactPoint = impactPoint,
                    thunderDamage = thunderDamage,
                    pierceShield = pierceShield,
                    weaponName = weaponName,
                )
            },
        )
    }

    private fun settleFrostThunderExplosion(
        engine: CombatEngineAPI,
        source: ShipAPI?,
        owner: Int,
        target: ShipAPI,
        impactPoint: Vector2f,
        thunderDamage: Float,
        pierceShield: Boolean,
        weaponName: String?,
    ) {
        val targetActive = target.isAlive && !target.isHulk && engine.isEntityInPlay(target)
        if (targetActive) {
            CrystalStatusAccess.raiseHardFluxFloor(target, engine, HARD_FLUX_FLOOR_STEP)
        }

        if (pierceShield) {
            if (targetActive && !target.isPhased) {
                val empDamage = thunderDamage * PIERCE_EMP_RATIO
                engine.applyDamage(
                    target,
                    impactPoint,
                    thunderDamage,
                    DamageType.ENERGY,
                    empDamage,
                    true,
                    false,
                    source,
                    false,
                )
                DcrDamageAttribution.clarify(source, target, DamageType.ENERGY, thunderDamage, empDamage, weaponName)
            }
            ExplosionStrikeImpl.strike(
                engine = engine,
                center = impactPoint,
                radius = PIERCE_AOE_RADIUS,
                damage = thunderDamage * AOE_SPLASH_RATIO,
                damageType = DamageType.ENERGY,
                emp = thunderDamage * SPLASH_EMP_RATIO,
                source = source,
                owner = owner,
                falloff = FullExplosionFalloffImpl,
                victimFilter = { it !== target && it !== source },
                playSound = false,
                weaponName = weaponName,
            )
        } else {
            if (targetActive && !target.isPhased) {
                ExplosionStrikeImpl.strike(
                    engine = engine,
                    center = impactPoint,
                    radius = NORMAL_AOE_RADIUS,
                    damage = thunderDamage,
                    damageType = DamageType.ENERGY,
                    emp = thunderDamage * NORMAL_EMP_RATIO,
                    source = source,
                    owner = owner,
                    falloff = FullExplosionFalloffImpl,
                    victimFilter = { it === target },
                    playSound = false,
                    weaponName = weaponName,
                )
            }
            ExplosionStrikeImpl.strike(
                engine = engine,
                center = impactPoint,
                radius = NORMAL_AOE_RADIUS,
                damage = thunderDamage * AOE_SPLASH_RATIO,
                damageType = DamageType.ENERGY,
                emp = thunderDamage * SPLASH_EMP_RATIO,
                source = source,
                owner = owner,
                falloff = FullExplosionFalloffImpl,
                victimFilter = { it !== target && it !== source },
                playSound = false,
                weaponName = weaponName,
            )
        }

        CrystalNegentropyExplosionShader.emit(
            engine = engine,
            center = impactPoint,
            radius = if (pierceShield) PIERCE_BLAST_VFX_RADIUS else NORMAL_BLAST_VFX_RADIUS,
            durationSeconds = BLAST_VFX_DURATION,
            intensity = BLAST_VFX_INTENSITY,
            coreColor = if (pierceShield) PIERCE_BLAST_CORE else CrystalNegentropyExplosionShader.DEFAULT_CORE_COLOR,
            mainColor = if (pierceShield) PIERCE_BLAST_MAIN else CrystalNegentropyExplosionShader.DEFAULT_MAIN_COLOR,
            deepColor = CrystalNegentropyExplosionShader.DEFAULT_DEEP_COLOR,
        )

        CrystalVfxPrimitives.spawnMixedShardBurst(
            engine = engine,
            center = impactPoint,
            count = if (pierceShield) 16 else 12,
            speedMin = 75f,
            speedMax = 215f,
            sizeMin = 4.5f,
            sizeMax = 9.5f,
            coreColor = if (pierceShield) PIERCE_ARC_CORE else CrystalPalette.ENTROPY_CORE,
            fringeColor = if (pierceShield) PIERCE_ARC_FRINGE else CrystalPalette.ENTROPY_MAIN,
            durationFullLo = 0.10f,
            durationFullHi = 0.22f,
            fadeOut = 0.28f,
        )
    }

    companion object {
        private const val EXTRACT_INTERVAL = 0.30f
        private const val EXTRACT_STACKS = 2
        private const val BURST_DURATION = 3.0f
        private const val PANEL_BURST_DAMAGE = 3200f
        private const val THUNDER_DAMAGE_RATIO = 0.25f
        private const val HARD_FLUX_FLOOR_STEP = 0.01f
        private const val SHIELD_PIERCE_CHANCE = 0.50f

        private const val ARC_DURATION_SECONDS = 0.42f
        private const val NORMAL_ARC_THICKNESS = 16f
        private const val PIERCE_ARC_THICKNESS = 19f

        private const val NORMAL_AOE_RADIUS = 135f
        private const val PIERCE_AOE_RADIUS = 145f
        private const val AOE_SPLASH_RATIO = 0.55f
        private const val NORMAL_EMP_RATIO = 0.25f
        private const val PIERCE_EMP_RATIO = 0.35f
        private const val SPLASH_EMP_RATIO = 0.20f

        private const val NORMAL_BLAST_VFX_RADIUS = 112f
        private const val PIERCE_BLAST_VFX_RADIUS = 128f
        private const val BLAST_VFX_DURATION = 0.62f
        private const val BLAST_VFX_INTENSITY = 0.88f

        private val NORMAL_ARC_CORE = Color(240, 235, 255)
        private val NORMAL_ARC_FRINGE = Color(164, 108, 255)
        private val PIERCE_ARC_CORE = Color(225, 252, 255)
        private val PIERCE_ARC_FRINGE = Color(118, 196, 255)

        private val PIERCE_BLAST_CORE = ShaderUniformValue.Vec3(0.88f, 0.99f, 1.0f)
        private val PIERCE_BLAST_MAIN = ShaderUniformValue.Vec3(0.46f, 0.78f, 1.0f)
    }
}

class CrystalEternalCollapseWeaponEffect : EveryFrameWeaponEffectPlugin {

    private enum class BeamPhase { IDLE, CHARGING, FIRING, FADING }

    private val chargeInstanceId = "hy_eternal_charge:" + System.identityHashCode(this)
    private var chargeHandle: ShaderHandle? = null

    private var beamSerial: Int = 0
    private var activeFadeEntry: CrystalBeamFadeEntry? = null
    private var lastBeam: BeamAPI? = null
    private var phase: BeamPhase = BeamPhase.IDLE
    private var lastCharge: Float = 0f

    override fun advance(amount: Float, engine: CombatEngineAPI, weapon: WeaponAPI) {
        if (engine.isPaused) return
        val beam = weapon.beams?.firstOrNull()
        val charge = weapon.chargeLevel.coerceIn(0f, 1f)
        val hasBeam = beam != null && beam.brightness > 0.02f

        val keepFading = (phase == BeamPhase.FIRING || phase == BeamPhase.FADING) && hasBeam
        if ((!weapon.isFiring && !keepFading) || (charge <= 0.01f && !keepFading)) {
            if (phase != BeamPhase.IDLE) {
                phase = BeamPhase.IDLE
                releaseChargeVisual(engine)
                releaseBeamVisuals(engine)
            }
            lastCharge = charge
            return
        }

        when (phase) {
            BeamPhase.IDLE -> {
                if (charge >= 0.98f) {
                    phase = BeamPhase.FIRING
                    releaseChargeVisual(engine)
                    spawnMuzzleIgnitionFlare(engine, weapon, beam)
                } else {
                    phase = BeamPhase.CHARGING
                }
            }
            BeamPhase.CHARGING -> {
                if (charge >= 0.98f) {
                    phase = BeamPhase.FIRING
                    releaseChargeVisual(engine)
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
                    releaseBeamVisuals(engine)
                }
            }
        }
        lastCharge = charge

        if (phase == BeamPhase.CHARGING) {
            advanceChargeVisuals(engine, weapon, beam, charge)
            return
        }

        releaseChargeVisual(engine)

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
        val pad = (length * 0.034f).coerceIn(10f, 36f)
        val halfWidthWorld = length * 0.5f + pad
        val center = Vector2f((from.x + to.x) * 0.5f, (from.y + to.y) * 0.5f)
        val aspect = (halfWidthWorld / BEAM_HALF_HEIGHT).coerceAtLeast(1f)
        val widthScale = BASE_WIDTH_SCALE * (0.14f + 0.86f * sqrt(alpha))

        entry.updateActiveFrame(
            engine = engine,
            from = from,
            to = to,
            center = center,
            facing = facing,
            halfWidthWorld = halfWidthWorld,
            halfHeightWorld = BEAM_HALF_HEIGHT,
            aspect = aspect,
            beamWidth = widthScale,
            intensity = alpha,
            muzzleAlpha = alpha,
        )
    }

    private fun advanceChargeVisuals(
        engine: CombatEngineAPI,
        weapon: WeaponAPI,
        beam: BeamAPI?,
        charge: Float,
    ) {
        val muzzle = beam?.from ?: weapon.getFirePoint(0) ?: weapon.location
        val facing = if (beam != null) VectorUtils.getAngle(beam.from, beam.to) else weapon.currAngle
        chargeHandle = CrystalEternalCollapseChargeShader.upsert(
            engine = engine,
            instanceId = chargeInstanceId,
            muzzle = muzzle,
            facingDeg = facing,
            chargeLevel = charge,
        )
    }

    private fun spawnMuzzleIgnitionFlare(engine: CombatEngineAPI, weapon: WeaponAPI, beam: BeamAPI?) {
        val muzzle = beam?.from ?: weapon.getFirePoint(0) ?: weapon.location
        val dir = if (beam != null) VectorUtils.getAngle(beam.from, beam.to) else weapon.currAngle
        CrystalMuzzleFireShader.emitBurst(
            engine = engine,
            muzzle = muzzle,
            facingDeg = dir,
            halfWidthWorld = MUZZLE_BURST_HALF_WIDTH,
            durationSeconds = 0.44f,
            intensity = 1.04f,
            coreColor = CrystalMuzzleFireShader.ENTROPY_CORE,
            mainColor = CrystalMuzzleFireShader.ENTROPY_MAIN,
            deepColor = CrystalMuzzleFireShader.ENTROPY_DEEP,
        )
    }

    private fun ensureFadeEntry(engine: CombatEngineAPI): CrystalBeamFadeEntry {
        activeFadeEntry?.takeIf { it.isActive }?.let { return it }
        val instanceId = "hy_eternal_beam:${System.identityHashCode(this)}:${++beamSerial}"
        val entry = CrystalBeamFadeEntry(
            instanceId = instanceId,
            muzzleSustain = CrystalBeamMuzzleSustainSpec(
                instanceId = "$instanceId:muzzle",
                halfWidthWorld = MUZZLE_SUSTAIN_HALF_WIDTH,
                intensity = 0.96f,
                coreColor = CrystalMuzzleFireShader.ENTROPY_CORE,
                mainColor = CrystalMuzzleFireShader.ENTROPY_MAIN,
                deepColor = CrystalMuzzleFireShader.ENTROPY_DEEP,
            ),
            fadeDuration = CrystalBeamFadeEntry.DEFAULT_FADE_DURATION,
            upsertShader = { eng, id, center, facing, halfW, halfH, aspect, fadeWidth, fadeAlpha ->
                CrystalEternalCollapseBeamShader.upsert(
                    engine = eng,
                    instanceId = id,
                    center = center,
                    facing = facing,
                    halfWidthWorld = halfW,
                    halfHeightWorld = halfH,
                    aspect = aspect,
                    widthScale = fadeWidth,
                    alpha = fadeAlpha,
                    intensity = CrystalEternalCollapseBeamShader.DEFAULT_INTENSITY,
                )
            },
            removeShader = { eng, handle -> CrystalEternalCollapseBeamShader.remove(eng, handle) },
        )
        CrystalBeamFadeGuardian.ensure(engine).register(entry)
        activeFadeEntry = entry
        return entry
    }

    private fun releaseChargeVisual(engine: CombatEngineAPI) {
        chargeHandle?.let { CrystalEternalCollapseChargeShader.remove(engine, it) }
        chargeHandle = null
    }

    private fun releaseBeamVisuals(engine: CombatEngineAPI) {
        activeFadeEntry?.finishOrFadeOut(engine)
        activeFadeEntry = null
        lastBeam = null
    }

    companion object {
        private const val BEAM_HALF_HEIGHT = 64f
        private const val BASE_WIDTH_SCALE = 1.0f
        private const val MUZZLE_BURST_HALF_WIDTH = 140f
        private const val MUZZLE_SUSTAIN_HALF_WIDTH = 116f
    }
}
