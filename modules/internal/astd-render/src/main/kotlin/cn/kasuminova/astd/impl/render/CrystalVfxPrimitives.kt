package cn.kasuminova.astd.impl.render

import cn.kasuminova.astd.api.render.BloomFlareVfx
import cn.kasuminova.astd.renderer.boxutil.BoxUtilCombatVfx
import cn.kasuminova.astd.renderer.boxutil.pool.PooledCombatVfx
import cn.kasuminova.astd.renderer.boxutil.pool.TrailLeaseEnvelope
import cn.kasuminova.astd.renderer.boxutil.pool.TrailLeaseKey
import cn.kasuminova.astd.renderer.boxutil.pool.TrailLeaseSpec
import cn.kasuminova.astd.renderer.effect.explosion.BloomFlareVfxImpl
import cn.kasuminova.astd.renderer.effect.projectile.beam.AttachedBeamSpriteRingRenderer
import cn.kasuminova.astd.renderer.effect.projectile.beam.BeamLineUtil
import cn.kasuminova.astd.renderer.shader.crystal.NegentropyCollapseFieldShader
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.CombatEngineLayers
import org.boxutil.units.standard.entity.DistortionEntity
import org.boxutil.units.standard.entity.FlareEntity
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

object CrystalPalette {
    val CHILL_CORE = Color(230, 248, 255, 255)
    val CHILL_MAIN = Color(115, 228, 255, 255)
    val CHILL_DEEP = Color(43, 110, 140, 220)
    val CHILL_MIST = Color(130, 224, 255, 130)

    val ENTROPY_CORE = Color(190, 235, 255, 255)
    val ENTROPY_MAIN = Color(155, 115, 255, 255)
    val ENTROPY_VOID = Color(22, 12, 40, 245)
    val ENTROPY_MIST = Color(138, 102, 238, 135)

    val CHILL_CORE_ASTD = ASTDColor(0xFFE6F8FF)
    val CHILL_MAIN_ASTD = ASTDColor(0xFF73E4FF)
    val ENTROPY_CORE_ASTD = ASTDColor(0xFFBEEBFF)
    val ENTROPY_MAIN_ASTD = ASTDColor(0xFF9B73FF)

    const val TEX_TRAIL_FACET = "graphics/fx/astd_trails_crystal_facet.png"
    const val TEX_TRAIL_MIST = "graphics/fx/astd_trails_frost_mist.png"
    const val TEX_SHARD_HEX = "graphics/fx/astd_shard_hex_crystal.png"
    const val TEX_BOLT_SPEAR = "graphics/fx/astd_bolt_crystal_spear.png"
}

object CrystalVfxPrimitives {

    private val log = Global.getLogger(CrystalVfxPrimitives::class.java)
    private val bloomFlare: BloomFlareVfx = BloomFlareVfxImpl

    val HEX_SHARD_POOL = PooledCombatVfx.SpritePoolKey(
        spritePath = CrystalPalette.TEX_SHARD_HEX,
        layer = CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER,
        glowPower = 0.25f,
        capacity = 2048,
    )

    val CLEAVAGE_BLADE_POOL_KEY = TrailLeaseKey(
        layer = CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER,
        coreSpritePath = CrystalPalette.TEX_TRAIL_FACET,
        fringeSpritePath = CrystalPalette.TEX_TRAIL_FACET,
        mixPower = 1.8f,
        capacity = 48,
    )

    val BEAM_FACET_POOL_KEY = TrailLeaseKey(
        layer = CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER,
        coreSpritePath = CrystalPalette.TEX_TRAIL_FACET,
        fringeSpritePath = CrystalPalette.TEX_TRAIL_FACET,
        mixPower = 0.7f,
        capacity = 32,
    )

    val BEAM_MIST_POOL_KEY = TrailLeaseKey(
        layer = CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER,
        coreSpritePath = CrystalPalette.TEX_TRAIL_MIST,
        fringeSpritePath = CrystalPalette.TEX_TRAIL_MIST,
        mixPower = 0.5f,
        capacity = 32,
    )

    fun preloadTextures() {
        val paths = listOf(
            CrystalPalette.TEX_TRAIL_FACET,
            CrystalPalette.TEX_TRAIL_MIST,
            CrystalPalette.TEX_SHARD_HEX,
            CrystalPalette.TEX_BOLT_SPEAR,
        )
        val settings = Global.getSettings()
        for (path in paths) {
            try {
                settings.loadTexture(path)
            } catch (t: Throwable) {
                log.warn("[ASTD] 寒曜共享特效贴图预加载失败：$path", t)
            }
        }
    }

    fun spawnHexStarFlare(
        engine: CombatEngineAPI,
        center: Vector2f,
        baseAngleDeg: Float,
        lengthStart: Float,
        lengthEnd: Float,
        width: Float,
        duration: Float,
        coreColor: ASTDColor,
        fringeColor: ASTDColor,
        coreDiscSize: Float = lengthStart * 0.24f,
        glowPower: Float = 0.30f,
        flicker: Boolean = false,
    ) {
        val specs = ArrayList<BloomFlareSpec>(4)
        val starLenStart = lengthStart * 1.25f
        val starLenEnd = lengthEnd * 1.30f
        val starWidth = (width * 1.35f).coerceAtLeast(8f)
        val starCore = ASTDColor(
            (coreColor.red * 0.55f + fringeColor.red * 0.45f).coerceIn(0f, 1f),
            (coreColor.green * 0.55f + fringeColor.green * 0.45f).coerceIn(0f, 1f),
            (coreColor.blue * 0.55f + fringeColor.blue * 0.45f).coerceIn(0f, 1f),
            0.92f,
        )
        val starGlow = (glowPower * 2.1f).coerceIn(0.45f, 0.78f)
        for (offset in HEX_STAR_ANGLES) {
            specs += BloomFlareSpec(
                style = BoxFlareStyle.SHARP_DISC,
                sizeStart = starLenStart,
                sizeEnd = starLenEnd,
                heightStart = starWidth,
                heightEnd = starWidth * 0.58f,
                facingDeg = BoxUtilCombatVfx.normalizeFacingDeg(baseAngleDeg + offset),
                coreColor = starCore,
                fringeColor = fringeColor.scaledAlpha(0.95f),
                glowPower = starGlow,
                noisePower = 0.04f,
                flicker = flicker,
            )
        }
        val cappedDisc = coreDiscSize * 0.62f
        if (cappedDisc > 1f) {
            specs += BloomFlareSpec(
                style = BoxFlareStyle.SMOOTH,
                sizeStart = cappedDisc,
                sizeEnd = cappedDisc * 1.25f,
                heightStart = cappedDisc,
                heightEnd = cappedDisc * 1.25f,
                facingDeg = 0f,
                coreColor = fringeColor.scaledAlpha(0.48f),
                fringeColor = fringeColor.scaledAlpha(0.22f),
                glowPower = (glowPower * 0.45f).coerceAtMost(0.18f),
                noisePower = 0f,
            )
        }
        bloomFlare.spawn(
            engine = engine,
            center = center,
            durationSeconds = duration,
            flares = specs,
            timerFadeIn = (duration * 0.12f).coerceIn(0.02f, 0.08f),
            timerFull = (duration * 0.28f).coerceIn(0.03f, 0.25f),
            timerFadeOut = (duration * 0.60f).coerceAtLeast(0.08f),
        )
    }

    fun spawnHexShardBurst(
        engine: CombatEngineAPI,
        center: Vector2f,
        count: Int,
        speedMin: Float,
        speedMax: Float,
        sizeMin: Float,
        sizeMax: Float,
        coreColor: Color,
        fringeColor: Color,
        durationFullLo: Float = 0.16f,
        durationFullHi: Float = 0.34f,
        fadeOut: Float = 0.36f,
        spreadCenterDeg: Float? = null,
        spreadHalfAngleDeg: Float = 180f,
        random: Random = Random.Default,
    ) {
        repeat(count) {
            val deg = if (spreadCenterDeg != null) {
                spreadCenterDeg + (random.nextFloat() * 2f - 1f) * spreadHalfAngleDeg
            } else {
                random.nextFloat() * 360f
            }
            val rad = Math.toRadians(deg.toDouble())
            val speed = speedMin + random.nextFloat() * (speedMax - speedMin)
            val side = sizeMin + random.nextFloat() * (sizeMax - sizeMin)
            val useCore = random.nextFloat() < 0.28f
            val base = if (useCore) coreColor else fringeColor
            val alpha = (155 + random.nextInt(80)).coerceIn(0, 255)
            val spin = (140f + random.nextFloat() * 380f) * if (random.nextBoolean()) 1f else -1f
            PooledCombatVfx.spawnSprite(
                engine = engine,
                key = HEX_SHARD_POOL,
                x = center.x + (random.nextFloat() - 0.5f) * 8f,
                y = center.y + (random.nextFloat() - 0.5f) * 8f,
                velX = (cos(rad) * speed).toFloat(),
                velY = (sin(rad) * speed).toFloat(),
                facingDeg = BoxUtilCombatVfx.normalizeFacingDeg(deg),
                turnRateDeg = spin,
                scaleX = side * 0.5f,
                scaleY = side * 0.5f,
                color = Color(base.red, base.green, base.blue, alpha),
                emissiveColor = Color(base.red, base.green, base.blue, (alpha * 0.32f).toInt()),
                fadeIn = 0.02f,
                full = durationFullLo + random.nextFloat() * (durationFullHi - durationFullLo),
                fadeOut = fadeOut,
            )
        }
    }

    fun spawnCrystalCleavageBlades(
        engine: CombatEngineAPI,
        center: Vector2f,
        baseAngleDeg: Float,
        bladeLength: Float,
        rootWidth: Float,
        duration: Float,
        coreColor: Color,
        fringeColor: Color,
    ) {
        val fadeIn = (duration * 0.12f).coerceIn(0.02f, 0.06f)
        val full = (duration * 0.25f).coerceIn(0.04f, 0.16f)
        val fadeOut = (duration * 0.63f).coerceAtLeast(0.12f)
        for (i in 0 until 6) {
            val angle = BoxUtilCombatVfx.normalizeFacingDeg(baseAngleDeg + i * 60f)
            PooledCombatVfx.checkoutTrail(
                engine = engine,
                key = CLEAVAGE_BLADE_POOL_KEY,
                spec = TrailLeaseSpec(
                    location = Vector2f(center),
                    facingDeg = angle,
                    nodes = listOf(Vector2f(bladeLength, 0f), Vector2f(0f, 0f)),
                    startWidth = 1.2f,
                    endWidth = rootWidth,
                    coreColor = coreColor,
                    fringeColor = fringeColor,
                    startAlpha = 0.05f,
                    endAlpha = 0.95f,
                    startEmissiveAlpha = 0.2f,
                    endEmissiveAlpha = 1.4f,
                    fillStartAlpha = 0f,
                    fillStartFactor = 0.35f,
                    fillEndAlpha = 0f,
                    fillEndFactor = 0.85f,
                    envelope = TrailLeaseEnvelope(fadeIn, full, fadeOut),
                ),
            )
        }
    }

    fun spawnDistortion(
        engine: CombatEngineAPI,
        center: Vector2f,
        sizeIn: Float,
        sizeFull: Float,
        sizeOut: Float,
        powerIn: Float,
        powerFull: Float,
        powerOut: Float,
        fadeIn: Float,
        full: Float,
        fadeOut: Float,
        innerHardness: Float = 0.8f,
        ringHardness: Float = 0.6f,
    ) {
        BoxUtilCombatVfx.ensureReady(engine)
        val d = try {
            DistortionEntity().apply {
                setGlobalTimer(fadeIn, full, fadeOut)
                setSizeIn(sizeIn, sizeIn)
                setSizeFull(sizeFull, sizeFull)
                setSizeOut(sizeOut, sizeOut)
                setInnerIn(0.28f, 0.28f)
                setInnerFull(0.30f, 0.30f)
                setInnerOut(0.55f, 0.55f)
                this.innerHardness = innerHardness
                this.ringHardness = ringHardness
                this.powerIn = powerIn
                this.powerFull = powerFull
                this.powerOut = powerOut
                setLocation(Vector2f(center))
            }
        } catch (t: Throwable) {
            log.warn("[ASTD] 寒曜扭曲实体创建失败，跳过扭曲层", t)
            return
        }
        val state = BoxUtilCombatVfx.addEntity(engine, d)
        if (state != 0) {
            log.warn("[ASTD] 寒曜扭曲实体注册失败（addEntity 返回 $state），跳过扭曲层")
            d.delete()
        }
    }

    fun upsertBeamRings(
        engine: CombatEngineAPI,
        key: String,
        from: Vector2f,
        to: Vector2f,
        spacing: Float,
        travelSpeed: Float,
        sideHalf: Float,
        alongHalf: Float,
        color: Color,
        headScale: Float,
        tailScale: Float,
        glowPower: Float = 1.0f,
        maxInstances: Int = 32,
    ) {
        val line = BeamLineUtil.fromPoints(from, to) ?: return
        try {
            AttachedBeamSpriteRingRenderer.upsert(
                engine = engine,
                key = key,
                line = line,
                spec = AttachedBeamSpriteRingRenderer.Spec(
                    mode = AttachedBeamSpriteRingRenderer.Mode.PERMANENT,
                    spacing = spacing,
                    travelSpeed = travelSpeed,
                    aSideHalf = sideHalf,
                    bAlongHalf = alongHalf,
                    color = color,
                    headScale = headScale,
                    tailScale = tailScale,
                    endFadeDistance = 68f,
                    spawnFadeInDistance = 26f,
                    glowPower = glowPower,
                    layer = CombatEngineLayers.ABOVE_PARTICLES,
                    maxInstances = maxInstances,
                ),
            )
        } catch (t: Throwable) {
            log.warn("[ASTD] 寒曜光束环流渲染失败（key=$key）", t)
        }
    }

    private val HEX_STAR_ANGLES = floatArrayOf(0f, 60f, 120f)
}

/**
 * 寒曜光束起终点遮盖器。克制平滑圆盘避免过曝白球，以大尺度彩色尖锐星芒（SHARP_DISC）
 * 作为端点视觉主角，并支持可选暗渊场覆盖光束实体切面。
 */
class CrystalBeamEndpointCap(
    private val keyPrefix: String,
    private val coreColor: Color,
    private val fringeColor: Color,
    private val startGlowSize: Float,
    private val startCrossLength: Float,
    private val startCrossWidth: Float,
    private val endGlowSize: Float,
    private val endCrossLength: Float,
    private val endCrossWidth: Float,
    private val useVoidField: Boolean = false,
) {
    private var startGlow: FlareEntity? = null
    private var startCrossA: FlareEntity? = null
    private var startCrossB: FlareEntity? = null
    private var endGlow: FlareEntity? = null
    private var endCrossA: FlareEntity? = null
    private var endCrossB: FlareEntity? = null
    private var endCrossC: FlareEntity? = null

    fun sync(
        engine: CombatEngineAPI,
        from: Vector2f,
        to: Vector2f,
        facingDeg: Float,
        alphaMul: Float,
        endScale: Float = 1f,
    ) {
        val alpha = alphaMul.coerceIn(0f, 1f)
        if (alpha <= 0.01f) {
            retire()
            return
        }
        val normFacing = BoxUtilCombatVfx.normalizeFacingDeg(facingDeg)
        val perpFacing = BoxUtilCombatVfx.normalizeFacingDeg(facingDeg + 90f)

        val sg = ensureFlare(engine, startGlow, true, startGlowSize, startGlowSize) { startGlow = it }
        val sca = ensureFlare(engine, startCrossA, false, startCrossLength, startCrossWidth) { startCrossA = it }
        val scb = ensureFlare(engine, startCrossB, false, startCrossLength * 0.72f, startCrossWidth * 0.85f) { startCrossB = it }
        val eg = ensureFlare(engine, endGlow, true, endGlowSize * endScale, endGlowSize * endScale) { endGlow = it }
        val eca = ensureFlare(engine, endCrossA, false, endCrossLength * endScale, endCrossWidth * endScale) { endCrossA = it }
        val ecb = ensureFlare(engine, endCrossB, false, endCrossLength * endScale * 0.92f, endCrossWidth * endScale * 0.95f) { endCrossB = it }
        val ecc = ensureFlare(engine, endCrossC, false, endCrossLength * endScale * 0.80f, endCrossWidth * endScale * 0.88f) { endCrossC = it }

        updateFlare(sg, from, 0f, alpha * 0.58f, startGlowSize, startGlowSize)
        updateFlare(sca, from, perpFacing, alpha * 0.96f, startCrossLength, startCrossWidth)
        updateFlare(scb, from, normFacing, alpha * 0.82f, startCrossLength * 0.72f, startCrossWidth * 0.85f)

        updateFlare(eg, to, 0f, alpha * 0.60f, endGlowSize * endScale, endGlowSize * endScale)
        updateFlare(eca, to, BoxUtilCombatVfx.normalizeFacingDeg(normFacing + 60f), alpha * 0.98f, endCrossLength * endScale, endCrossWidth * endScale)
        updateFlare(ecb, to, BoxUtilCombatVfx.normalizeFacingDeg(normFacing + 120f), alpha * 0.94f, endCrossLength * endScale * 0.92f, endCrossWidth * endScale * 0.95f)
        updateFlare(ecc, to, normFacing, alpha * 0.82f, endCrossLength * endScale * 0.80f, endCrossWidth * endScale * 0.88f)

        if (useVoidField) {
            NegentropyCollapseFieldShader.upsert(
                engine = engine,
                instanceId = "$keyPrefix:start_void",
                center = from,
                radius = startGlowSize * 1.45f,
                alphaMult = alpha * 0.72f,
                pulse = 0.55f,
                coreColor = coreColor,
                accentColor = fringeColor,
            )
            NegentropyCollapseFieldShader.upsert(
                engine = engine,
                instanceId = "$keyPrefix:end_void",
                center = to,
                radius = endGlowSize * endScale * 1.65f,
                alphaMult = alpha * 0.78f,
                pulse = 0.75f,
                coreColor = coreColor,
                accentColor = fringeColor,
            )
        }
    }

    fun retire() {
        retireFlare(startGlow)
        retireFlare(startCrossA)
        retireFlare(startCrossB)
        retireFlare(endGlow)
        retireFlare(endCrossA)
        retireFlare(endCrossB)
        retireFlare(endCrossC)
        startGlow = null
        startCrossA = null
        startCrossB = null
        endGlow = null
        endCrossA = null
        endCrossB = null
        endCrossC = null
    }

    private fun ensureFlare(
        engine: CombatEngineAPI,
        current: FlareEntity?,
        smooth: Boolean,
        w: Float,
        h: Float,
        assign: (FlareEntity?) -> Unit,
    ): FlareEntity? {
        if (current != null && !current.hasDelete()) return current
        BoxUtilCombatVfx.ensureReady(engine)
        val capCore = coreColor
        val capFringe = fringeColor
        val f = try {
            FlareEntity().apply {
                setLayer(CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER)
                setAdditiveBlend()
                if (smooth) {
                    setSmooth()
                    setSize(w, h)
                    autoAspect()
                    // 平滑底盘只作克制主色托底，杜绝过曝纯白球
                    setCoreColor(Color(capFringe.red, capFringe.green, capFringe.blue, 128))
                    setFringeColor(Color(capFringe.red, capFringe.green, capFringe.blue, 58))
                    glowPower = 0.16f
                } else {
                    setSharpDisc()
                    setSize(w, h)
                    autoAspect()
                    // 尖锐星芒采用主色倾向高饱和芯 + 饱满锐度盘厚，成为端点主角
                    val tintedCore = Color(
                        ((capCore.red * 0.55f + capFringe.red * 0.45f).toInt()).coerceIn(0, 255),
                        ((capCore.green * 0.55f + capFringe.green * 0.45f).toInt()).coerceIn(0, 255),
                        ((capCore.blue * 0.55f + capFringe.blue * 0.45f).toInt()).coerceIn(0, 255),
                        240,
                    )
                    setCoreColor(tintedCore)
                    setFringeColor(Color(capFringe.red, capFringe.green, capFringe.blue, 245))
                    glowPower = 0.66f
                    discRatio = 2.6f
                }
                setGlobalTimer(0f, KEEPALIVE, FADE_OUT)
            }
        } catch (t: Throwable) {
            log.warn("[ASTD] 寒曜光束端点遮盖 FlareEntity 创建失败（key=$keyPrefix），跳过该层", t)
            assign(null)
            return null
        }
        val state = BoxUtilCombatVfx.addEntity(engine, f)
        if (state != 0) {
            log.warn("[ASTD] 寒曜光束端点遮盖 FlareEntity 注册失败（addEntity 返回 $state，key=$keyPrefix）")
            f.delete()
            assign(null)
            return null
        }
        assign(f)
        return f
    }

    private fun updateFlare(entity: FlareEntity?, pos: Vector2f, facingDeg: Float, alpha: Float, w: Float, h: Float) {
        if (entity == null) return
        entity.setStateVanilla(pos, facingDeg)
        entity.setSize(w, h)
        entity.globalAlpha = alpha
        entity.setGlobalTimer(0f, KEEPALIVE, FADE_OUT)
    }

    private fun retireFlare(entity: FlareEntity?) {
        entity?.setGlobalTimer(0f, 0.01f, FADE_OUT)
    }

    companion object {
        private val log = Global.getLogger(CrystalBeamEndpointCap::class.java)
        private const val KEEPALIVE = 0.14f
        private const val FADE_OUT = 0.22f
    }
}
