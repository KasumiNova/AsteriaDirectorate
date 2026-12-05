package cn.kasuminova.astd.renderer.crystal

import cn.kasuminova.astd.impl.render.CrystalPalette
import cn.kasuminova.astd.impl.render.CrystalVfxPrimitives
import cn.kasuminova.astd.impl.render.ShaderClip
import cn.kasuminova.astd.impl.render.ShaderCompatibility
import cn.kasuminova.astd.impl.render.ShaderGlState
import cn.kasuminova.astd.impl.render.ShaderQuadRenderer
import cn.kasuminova.astd.renderer.boxutil.BoxUtilCombatVfx
import cn.kasuminova.astd.renderer.boxutil.pool.PooledCombatVfx
import cn.kasuminova.astd.renderer.shader.crystal.CrystalEngineBatchRenderer
import cn.kasuminova.astd.renderer.shader.crystal.CrystalEnginePlumeShader
import cn.kasuminova.astd.renderer.shader.crystal.CrystalShipShaders
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.BaseCombatLayeredRenderingPlugin
import com.fs.starfarer.api.combat.BaseEveryFrameCombatPlugin
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.CombatEngineLayers
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.ShipEngineControllerAPI
import com.fs.starfarer.api.combat.ViewportAPI
import com.fs.starfarer.api.input.InputEventAPI
import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL12
import org.lwjgl.opengl.GL13
import org.lwjgl.opengl.GL20
import org.lwjgl.util.vector.Vector2f
import java.awt.Color
import java.util.EnumSet
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

object CrystalShipRenderer {

    private const val ENGINE_KEY = "astd_crystal_ship_renderer"
    private const val ENGINE_SUPPRESS_KEY = "astd_crystal_engine_plume_suppress"
    private const val THRUST_RISE_RATE = 3.4f
    private const val THRUST_FALL_RATE = 2.6f
    private const val BEND_RATE = 5.5f
    private val TRANSPARENT_COLOR = Color(0, 0, 0, 0)
    private val log = Global.getLogger(CrystalShipRenderer::class.java)

    val STAR_FLASH_POOL = PooledCombatVfx.SpritePoolKey(
        spritePath = CrystalShipAssetCache.TEX_FLASH_STAR,
        layer = CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER,
        glowPower = 0.35f,
        capacity = 256,
    )

    val IMPACT_FLASH_POOL = PooledCombatVfx.SpritePoolKey(
        spritePath = CrystalShipAssetCache.TEX_FLASH_IMPACT,
        layer = CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER,
        glowPower = 0.40f,
        capacity = 256,
    )

    val SHATTER_RING_POOL = PooledCombatVfx.SpritePoolKey(
        spritePath = CrystalShipAssetCache.TEX_SHATTER_RING,
        layer = CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER,
        glowPower = 0.45f,
        capacity = 32,
    )

    fun preloadTextures() {
        CrystalShipAssetCache.preloadSharedTextures()
    }

    fun ensureInstalled(engine: CombatEngineAPI) {
        if (engine.customData[ENGINE_KEY] is RuntimePlugin) return
        try {
            BoxUtilCombatVfx.ensureReady(engine)
            val hullLayerPlugin = HullLayerPlugin(engine)
            val plumeLayerPlugin = EnginePlumeLayerPlugin(engine)
            val runtimePlugin = RuntimePlugin(engine, hullLayerPlugin, plumeLayerPlugin)
            engine.addLayeredRenderingPlugin(plumeLayerPlugin)
            engine.addLayeredRenderingPlugin(hullLayerPlugin)
            engine.addPlugin(runtimePlugin)
            engine.customData[ENGINE_KEY] = runtimePlugin
        } catch (t: Throwable) {
            log.warn("[ASTD] 寒曜统一舰船渲染器安装失败", t)
        }
    }

    fun registerShip(
        engine: CombatEngineAPI,
        ship: ShipAPI,
        paths: CrystalShipLayerPaths? = null,
    ): CrystalShipVisualState {
        ensureInstalled(engine)
        val state = CrystalShipVisualState.getOrCreate(ship)
        if (paths != null && state.layerPaths == null) {
            state.layerPaths = paths
        }
        val plugin = engine.customData[ENGINE_KEY] as? RuntimePlugin
        plugin?.track(ship, state)
        return state
    }

    fun spawnPlatingImpactVfx(
        engine: CombatEngineAPI,
        ship: ShipAPI,
        state: CrystalShipVisualState,
        worldHitPoint: Vector2f,
        damageAmount: Float,
    ) {
        val uv = worldPointToPlatingUv(ship, worldHitPoint)
        val normDmg = if (state.maxPlating > 1f) (damageAmount / state.maxPlating).coerceIn(0.01f, 0.45f) else 0.08f
        state.recordPlatingHit(uv.x, uv.y, normDmg)

        if (!state.consumeImpactParticleGate()) return

        val coreCol = if (state.stanceBlend > 0.5f) CrystalPalette.ENTROPY_CORE else CrystalPalette.CHILL_CORE
        val fringeCol = if (state.stanceBlend > 0.5f) CrystalPalette.ENTROPY_MAIN else CrystalPalette.CHILL_MAIN
        val flashSize = (18f + normDmg * 110f).coerceIn(18f, 44f)
        PooledCombatVfx.spawnSprite(
            engine = engine,
            key = IMPACT_FLASH_POOL,
            x = worldHitPoint.x,
            y = worldHitPoint.y,
            velX = ship.velocity.x * 0.45f,
            velY = ship.velocity.y * 0.45f,
            facingDeg = BoxUtilCombatVfx.normalizeFacingDeg(Random.nextFloat() * 360f),
            turnRateDeg = 0f,
            scaleX = flashSize,
            scaleY = flashSize,
            color = Color(fringeCol.red, fringeCol.green, fringeCol.blue, 225),
            emissiveColor = Color(coreCol.red, coreCol.green, coreCol.blue, 180),
            fadeIn = 0.015f,
            full = 0.045f,
            fadeOut = 0.16f,
        )

        val shardCount = (3 + (normDmg * 28f).toInt()).coerceIn(3, 8)
        CrystalVfxPrimitives.spawnHexShardBurst(
            engine = engine,
            center = worldHitPoint,
            count = shardCount,
            speedMin = 40f,
            speedMax = 135f,
            sizeMin = 5f,
            sizeMax = 11f,
            coreColor = coreCol,
            fringeColor = fringeCol,
            durationFullLo = 0.10f,
            durationFullHi = 0.22f,
            fadeOut = 0.28f,
        )
    }

    private fun worldPointToPlatingUv(ship: ShipAPI, worldPoint: Vector2f): Vector2f {
        val sprite = ship.spriteAPI ?: return Vector2f(0.5f, 0.5f)
        val facing = BoxUtilCombatVfx.normalizeFacingDeg(ship.facing - 90f)
        val rad = Math.toRadians(facing.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val offX = sprite.width * 0.5f - sprite.centerX
        val offY = sprite.height * 0.5f - sprite.centerY
        val centerX = ship.location.x + offX * c - offY * s
        val centerY = ship.location.y + offX * s + offY * c
        val dx = worldPoint.x - centerX
        val dy = worldPoint.y - centerY
        val lx = dx * c + dy * s
        val ly = -dx * s + dy * c
        val pad = CrystalShipAssetCache.SDF_PAD_PX.toFloat()
        val halfW = sprite.width * 0.5f + pad
        val halfH = sprite.height * 0.5f + pad
        return Vector2f(
            ((lx + halfW) / (2f * halfW)).coerceIn(0f, 1f),
            ((ly + halfH) / (2f * halfH)).coerceIn(0f, 1f),
        )
    }

    private class TrackedEngineSlot(
        val engine: ShipEngineControllerAPI.ShipEngineAPI,
        val thrustAxisX: Float,
        val thrustAxisY: Float,
        val localRelX: Float,
        val localRelY: Float,
        val turnMoment: Float,
        val isLateral: Boolean,
        val seed: Float,
        var smoothedThrust: Float = 0.36f,
        var smoothedBend: Float = 0f,
        var flowPhase: Float = seed * 17.31f,
    )

    private class TrackedEntry(
        val ship: ShipAPI,
        val state: CrystalShipVisualState,
        var lastBreakCount: Int = 0,
        var tipSparkTimer: Float = 0f,
        var ventInhaleTimer: Float = 0f,
        var engineSlots: List<TrackedEngineSlot> = emptyList(),
        var engineSlotsInitialized: Boolean = false,
        var maxTurnMoment: Float = 0f,
        var vanillaFlameBaseSuppressed: Boolean = false,
    )

    private class EnginePlumeLayerPlugin(
        private val engine: CombatEngineAPI,
    ) : BaseCombatLayeredRenderingPlugin(CombatEngineLayers.BELOW_SHIPS_LAYER) {

        private val batchRenderer = CrystalEngineBatchRenderer()
        private var engineProgram: Int = 0
        private var shaderFailed: Boolean = false
        private var expired: Boolean = false
        private var timeSeconds: Float = 0f

        var entriesSnapshot: List<TrackedEntry> = emptyList()

        override fun getActiveLayers(): EnumSet<CombatEngineLayers> =
            EnumSet.of(CombatEngineLayers.BELOW_SHIPS_LAYER)

        override fun getRenderRadius(): Float = Float.MAX_VALUE

        override fun isExpired(): Boolean = expired

        override fun cleanup() {
            expired = true
            ShaderCompatibility.deleteProgram(engineProgram)
            engineProgram = 0
            batchRenderer.cleanup()
            entriesSnapshot = emptyList()
        }

        override fun advance(amount: Float) {
            if (!engine.isPaused && amount > 0f) {
                timeSeconds += amount
            }
        }

        override fun render(layer: CombatEngineLayers, viewport: ViewportAPI) {
            if (expired || shaderFailed) return
            val entries = entriesSnapshot
            if (entries.isEmpty()) return
            if (!ensureProgram()) return

            batchRenderer.begin()
            for (entry in entries) {
                val ship = entry.ship
                if (!ship.isAlive || ship.isHulk) continue
                val shipAlpha = ship.alphaMult.coerceIn(0f, 1f)
                if (shipAlpha <= 0.01f) continue
                val cullRadius = ship.collisionRadius.coerceAtLeast(48f) + 380f
                if (!viewport.isNearViewport(ship.location, cullRadius)) continue
                val slots = entry.engineSlots
                if (slots.isEmpty()) continue

                val controller = ship.engineController
                val extendLen = resolveExtendScale(controller?.extendLengthFraction)
                val extendWid = resolveExtendScale(controller?.extendWidthFraction)
                val state = entry.state
                val shipFacing = ship.facing

                for (slotState in slots) {
                    val thrust = slotState.smoothedThrust
                    if (thrust <= 0.01f) continue
                    val shipEngine = slotState.engine
                    if (shipEngine.isPermanentlyDisabled) continue
                    val loc = shipEngine.location ?: continue
                    val engineSlot = shipEngine.engineSlot ?: continue

                    val worldAngleDeg = shipFacing + engineSlot.angle
                    val geometry = CrystalEnginePlumeMath.computePlumeQuadGeometry(
                        anchorX = loc.x,
                        anchorY = loc.y,
                        worldAngleDeg = worldAngleDeg,
                        slotLength = engineSlot.length,
                        slotWidth = engineSlot.width,
                        lengthScale = extendLen,
                        widthScale = extendWid,
                    )
                    val slotAlpha = (if (engineSlot.width >= 8f) MAIN_PLUME_ALPHA else AUX_PLUME_ALPHA) * shipAlpha
                    batchRenderer.appendPlume(
                        geometry = geometry,
                        thrust = thrust,
                        stance = state.stanceBlend,
                        vent = state.ventLevel,
                        bend = slotState.smoothedBend,
                        seed = slotState.seed,
                        alphaMult = slotAlpha,
                        flowPhase = slotState.flowPhase,
                    )
                }
            }

            val clip = ShaderClip.world(
                viewport.center.x,
                viewport.center.y,
                viewport.visibleWidth,
                viewport.visibleHeight,
            )
            batchRenderer.flush(engineProgram, clip, timeSeconds)
        }

        private fun ensureProgram(): Boolean {
            if (engineProgram != 0) return true
            return try {
                engineProgram = CrystalEnginePlumeShader.compileProgram()
                true
            } catch (t: Throwable) {
                shaderFailed = true
                log.warn("[ASTD] 寒曜舰船能量尾焰着色器编译失败，停用自定义尾焰层", t)
                false
            }
        }

        companion object {
            private const val MAIN_PLUME_ALPHA = 0.82f
            private const val AUX_PLUME_ALPHA = 0.72f
        }
    }

    private class HullLayerPlugin(
        private val engine: CombatEngineAPI,
    ) : BaseCombatLayeredRenderingPlugin(CombatEngineLayers.ABOVE_SHIPS_LAYER) {

        private val quadRenderer = ShaderQuadRenderer()
        private var veinsProgram: Int = 0
        private var tipsProgram: Int = 0
        private var platingProgram: Int = 0
        private var shaderFailed: Boolean = false
        private var expired: Boolean = false
        private var timeSeconds: Float = 0f

        var entriesSnapshot: List<TrackedEntry> = emptyList()
        var onCleanupCallback: (() -> Unit)? = null

        override fun getActiveLayers(): EnumSet<CombatEngineLayers> =
            EnumSet.of(CombatEngineLayers.ABOVE_SHIPS_LAYER)

        override fun getRenderRadius(): Float = Float.MAX_VALUE

        override fun isExpired(): Boolean = expired

        override fun cleanup() {
            expired = true
            ShaderCompatibility.deleteProgram(veinsProgram)
            ShaderCompatibility.deleteProgram(tipsProgram)
            ShaderCompatibility.deleteProgram(platingProgram)
            veinsProgram = 0
            tipsProgram = 0
            platingProgram = 0
            quadRenderer.cleanup()
            entriesSnapshot = emptyList()
            onCleanupCallback?.invoke()
            onCleanupCallback = null
        }

        override fun advance(amount: Float) {
            if (!engine.isPaused && amount > 0f) {
                timeSeconds += amount
            }
        }

        override fun render(layer: CombatEngineLayers, viewport: ViewportAPI) {
            if (expired || shaderFailed) return
            val entries = entriesSnapshot
            if (entries.isEmpty()) return
            if (!ensurePrograms()) return

            val packTex = CrystalShipAssetCache.sharedFxTexture(CrystalShipAssetCache.TEX_PLATING_PACK)
            val flowTex = CrystalShipAssetCache.sharedFxTexture(CrystalShipAssetCache.TEX_VEIN_FLOW)
            val clip = ShaderClip.world(
                viewport.center.x,
                viewport.center.y,
                viewport.visibleWidth,
                viewport.visibleHeight,
            )

            ShaderGlState.withSavedState {
                GL11.glDisable(GL11.GL_CULL_FACE)
                GL11.glEnable(GL11.GL_BLEND)
                GL11.glPushAttrib(GL11.GL_TEXTURE_BIT)
                try {
                    for (entry in entries) {
                        val ship = entry.ship
                        if (!ship.isAlive || ship.isHulk) continue
                        val radius = ship.collisionRadius.coerceAtLeast(48f) + 64f
                        if (!viewport.isNearViewport(ship.location, radius)) continue
                        renderShip(ship, entry.state, clip, packTex, flowTex)
                    }
                } finally {
                    GL11.glPopAttrib()
                }
            }
        }

        private fun renderShip(
            ship: ShipAPI,
            state: CrystalShipVisualState,
            clip: ShaderClip,
            packTex: CrystalGlTexture?,
            flowTex: CrystalGlTexture?,
        ) {
            val sprite = ship.spriteAPI ?: return
            val hullId = ship.hullSpec?.hullId ?: return
            val paths = state.layerPaths ?: CrystalShipLayerPaths(
                baseSpritePath = ship.hullSpec.spriteName ?: return,
                glowSpritePath = "",
                crystalSpritePath = "",
            )
            val assets = CrystalShipAssetCache.assetsFor(hullId, paths) ?: return
            val shipAlpha = ship.alphaMult.coerceIn(0f, 1f)
            if (shipAlpha <= 0.01f) return

            val facing = BoxUtilCombatVfx.normalizeFacingDeg(ship.facing - 90f)
            val rad = Math.toRadians(facing.toDouble())
            val c = cos(rad).toFloat()
            val s = sin(rad).toFloat()
            val offX = sprite.width * 0.5f - sprite.centerX
            val offY = sprite.height * 0.5f - sprite.centerY
            val cx = ship.location.x + offX * c - offY * s
            val cy = ship.location.y + offX * s + offY * c
            val halfW = sprite.width * 0.5f
            val halfH = sprite.height * 0.5f

            val crystalTex = assets.crystalTexture
            val glowTex = assets.glowTexture

            if (crystalTex != null) {
                // Pass 3A: Alpha material tint preserving painted crystal facets
                drawTipsPass(
                    program = tipsProgram,
                    clip = clip,
                    crystalTex = crystalTex,
                    state = state,
                    cx = cx,
                    cy = cy,
                    halfW = halfW,
                    halfH = halfH,
                    facing = facing,
                    passMode = 0f,
                    alphaMult = shipAlpha,
                )
            }

            if (glowTex != null && flowTex != null) {
                // Pass 2: Additive animated energy veins
                GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE)
                ShaderGlState.useProgram(veinsProgram)
                ShaderCompatibility.uploadClip(veinsProgram, clip)
                bindDualTextures(veinsProgram, glowTex.texId, flowTex.texId)
                GL20.glUniform1f(ShaderCompatibility.uniformLocation(veinsProgram, "u_time"), timeSeconds)
                GL20.glUniform2f(ShaderCompatibility.uniformLocation(veinsProgram, "u_uvScale"), glowTex.uEnd, glowTex.vEnd)
                GL20.glUniform2f(ShaderCompatibility.uniformLocation(veinsProgram, "u_hullSize"), sprite.width, sprite.height)
                GL20.glUniform4f(
                    ShaderCompatibility.uniformLocation(veinsProgram, "u_stance"),
                    state.stanceBlend,
                    state.sweepProgress,
                    state.sweepDirection,
                    state.ventLevel,
                )
                GL20.glUniform4f(
                    ShaderCompatibility.uniformLocation(veinsProgram, "u_energy"),
                    state.fluxLevel,
                    state.weaponPulse,
                    state.systemLevel,
                    shipAlpha,
                )
                quadRenderer.drawOriented(cx, cy, halfW, halfH, facing, glowTex.uEnd, glowTex.vEnd)
            }

            if (crystalTex != null) {
                // Pass 3B: Additive prism glow + chromatic dispersion
                drawTipsPass(
                    program = tipsProgram,
                    clip = clip,
                    crystalTex = crystalTex,
                    state = state,
                    cx = cx,
                    cy = cy,
                    halfW = halfW,
                    halfH = halfH,
                    facing = facing,
                    passMode = 1f,
                    alphaMult = shipAlpha,
                )
            }

            if (state.hasPlating && state.platingRatio > 0.002f && state.hasActivePlatingVisual() && packTex != null) {
                val sdfTex = assets.sdfTexture
                val padHalfW = halfW + assets.sdfPadPx.toFloat()
                val padHalfH = halfH + assets.sdfPadPx.toFloat()
                GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA)
                ShaderGlState.useProgram(platingProgram)
                ShaderCompatibility.uploadClip(platingProgram, clip)
                bindDualTextures(platingProgram, sdfTex.texId, packTex.texId)
                GL20.glUniform2f(ShaderCompatibility.uniformLocation(platingProgram, "u_uvScale"), sdfTex.uEnd, sdfTex.vEnd)
                GL20.glUniform2f(ShaderCompatibility.uniformLocation(platingProgram, "u_hullSize"), padHalfW * 2f, padHalfH * 2f)
                GL20.glUniform4f(
                    ShaderCompatibility.uniformLocation(platingProgram, "u_stance"),
                    state.stanceBlend,
                    state.platingRatio,
                    state.regenActivity,
                    state.ventLevel,
                )
                GL20.glUniform4f(
                    ShaderCompatibility.uniformLocation(platingProgram, "u_plating"),
                    state.reforgeProgress,
                    assets.sdfMaxDistPx,
                    state.systemLevel,
                    shipAlpha,
                )
                uploadHitUniform(platingProgram, "u_hit0", state.hitRipples[0])
                uploadHitUniform(platingProgram, "u_hit1", state.hitRipples[1])
                uploadHitUniform(platingProgram, "u_hit2", state.hitRipples[2])
                uploadHitUniform(platingProgram, "u_hit3", state.hitRipples[3])
                uploadHitUniform(platingProgram, "u_hit4", state.hitRipples[4])
                uploadHitUniform(platingProgram, "u_hit5", state.hitRipples[5])
                quadRenderer.drawOriented(cx, cy, padHalfW, padHalfH, facing, sdfTex.uEnd, sdfTex.vEnd)
            }
        }

        private fun drawTipsPass(
            program: Int,
            clip: ShaderClip,
            crystalTex: CrystalGlTexture,
            state: CrystalShipVisualState,
            cx: Float,
            cy: Float,
            halfW: Float,
            halfH: Float,
            facing: Float,
            passMode: Float,
            alphaMult: Float,
        ) {
            if (passMode < 0.5f) {
                GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA)
            } else {
                GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE)
            }
            ShaderGlState.useProgram(program)
            ShaderCompatibility.uploadClip(program, clip)
            GL13.glActiveTexture(GL13.GL_TEXTURE0)
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, crystalTex.texId)
            GL20.glUniform1i(ShaderCompatibility.uniformLocation(program, "u_texture"), 0)
            GL20.glUniform1f(ShaderCompatibility.uniformLocation(program, "u_time"), timeSeconds)
            GL20.glUniform2f(ShaderCompatibility.uniformLocation(program, "u_uvScale"), crystalTex.uEnd, crystalTex.vEnd)
            GL20.glUniform2f(ShaderCompatibility.uniformLocation(program, "u_hullSize"), halfW * 2f, halfH * 2f)
            GL20.glUniform4f(
                ShaderCompatibility.uniformLocation(program, "u_stance"),
                state.stanceBlend,
                state.sweepProgress,
                state.sweepDirection,
                state.ventLevel,
            )
            GL20.glUniform4f(
                ShaderCompatibility.uniformLocation(program, "u_energy"),
                state.fluxLevel,
                passMode,
                state.systemLevel,
                alphaMult,
            )
            quadRenderer.drawOriented(cx, cy, halfW, halfH, facing, crystalTex.uEnd, crystalTex.vEnd)
        }

        private fun bindDualTextures(program: Int, primaryTexId: Int, auxTexId: Int) {
            GL13.glActiveTexture(GL13.GL_TEXTURE0)
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, primaryTexId)
            val tex0Loc = ShaderCompatibility.uniformLocation(program, "u_texture")
            if (tex0Loc >= 0) GL20.glUniform1i(tex0Loc, 0)

            GL13.glActiveTexture(GL13.GL_TEXTURE1)
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, auxTexId)
            val tex1Loc = ShaderCompatibility.uniformLocation(program, "u_auxTex")
            if (tex1Loc >= 0) GL20.glUniform1i(tex1Loc, 1)
        }

        private fun uploadHitUniform(program: Int, name: String, ripple: CrystalPlatingHitRipple) {
            val loc = ShaderCompatibility.uniformLocation(program, name)
            if (loc < 0) return
            if (ripple.active) {
                GL20.glUniform4f(loc, ripple.localU, ripple.localV, ripple.progress, ripple.intensity)
            } else {
                GL20.glUniform4f(loc, 0.5f, 0.5f, 1f, 0f)
            }
        }

        private fun ensurePrograms(): Boolean {
            if (veinsProgram != 0 && tipsProgram != 0 && platingProgram != 0) return true
            return try {
                if (veinsProgram == 0) {
                    veinsProgram = ShaderCompatibility.compileProgram("astd_crystal_veins", CrystalShipShaders.FRAGMENT_CRYSTAL_VEINS)
                }
                if (tipsProgram == 0) {
                    tipsProgram = ShaderCompatibility.compileProgram("astd_crystal_tips", CrystalShipShaders.FRAGMENT_CRYSTAL_TIPS)
                }
                if (platingProgram == 0) {
                    platingProgram = ShaderCompatibility.compileProgram("astd_crystal_hex_plating", CrystalShipShaders.FRAGMENT_CRYSTAL_HEX_PLATING)
                }
                true
            } catch (t: Throwable) {
                shaderFailed = true
                log.warn("[ASTD] 寒曜舰船着色器编译失败，停用自定义舰船层", t)
                false
            }
        }
    }

    private fun resolveExtendScale(shifter: com.fs.starfarer.api.util.ValueShifterAPI?): Float {
        if (shifter == null) return 1f
        val delta = shifter.curr - shifter.base
        if (!delta.isFinite()) return 1f
        return (1f + delta).coerceIn(0.4f, 2.2f)
    }

    private fun lerpChannel(a: Int, b: Int, t: Float): Int =
        (a + (b - a) * t).toInt().coerceIn(0, 255)

    private fun computeContrailColor(stanceBlend: Float, ventLevel: Float): Color {
        val st = stanceBlend.coerceIn(0f, 1f)
        val vt = ventLevel.coerceIn(0f, 1f)
        val baseR = lerpChannel(115, 172, st)
        val baseG = lerpChannel(228, 92, st)
        val baseB = lerpChannel(255, 255, st)
        val baseA = lerpChannel(34, 36, st)
        return Color(
            lerpChannel(baseR, 210, vt),
            lerpChannel(baseG, 240, vt),
            lerpChannel(baseB, 255, vt),
            lerpChannel(baseA, 30, vt),
        )
    }

    private class RuntimePlugin(
        private val engine: CombatEngineAPI,
        private val hullLayerPlugin: HullLayerPlugin,
        private val plumeLayerPlugin: EnginePlumeLayerPlugin,
    ) : BaseEveryFrameCombatPlugin() {

        private val tracked = IdentityHashMap<ShipAPI, TrackedEntry>()
        private val barQuadRenderer = ShaderQuadRenderer()
        private var barProgram: Int = 0
        private var barShaderFailed: Boolean = false
        private var uiTime: Float = 0f

        init {
            hullLayerPlugin.onCleanupCallback = {
                ShaderCompatibility.deleteProgram(barProgram)
                barProgram = 0
                barQuadRenderer.cleanup()
                plumeLayerPlugin.entriesSnapshot = emptyList()
                tracked.clear()
            }
        }

        fun track(ship: ShipAPI, state: CrystalShipVisualState) {
            if (tracked.containsKey(ship) || ship.isHulk) return
            val entry = TrackedEntry(ship, state, lastBreakCount = state.breakEventCount)
            syncEngineSlots(entry)
            suppressVanillaEngines(entry)
            tracked[ship] = entry
        }

        override fun advance(amount: Float, events: MutableList<InputEventAPI>?) {
            if (tracked.isEmpty()) {
                hullLayerPlugin.entriesSnapshot = emptyList()
                plumeLayerPlugin.entriesSnapshot = emptyList()
                return
            }
            val paused = engine.isPaused
            if (!paused && amount > 0f) {
                uiTime += amount
            }

            val it = tracked.entries.iterator()
            while (it.hasNext()) {
                val entry = it.next().value
                val ship = entry.ship
                if (!engine.isEntityInPlay(ship) || ship.isHulk || !ship.isAlive) {
                    if (ship.isHulk && !paused) {
                        spawnHulkShatter(ship, entry.state)
                    }
                    it.remove()
                    continue
                }
                if (!paused) {
                    entry.state.advance(amount)
                    advanceBoxUtilAccents(entry, amount)
                }
                advanceEngines(entry, amount, paused)
            }
            val snapshot = tracked.values.toList()
            hullLayerPlugin.entriesSnapshot = snapshot
            plumeLayerPlugin.entriesSnapshot = snapshot
        }

        private fun syncEngineSlots(entry: TrackedEntry) {
            val ship = entry.ship
            val controller = ship.engineController ?: return
            val shipEngines = controller.shipEngines ?: return
            if (shipEngines.isEmpty()) {
                if (entry.engineSlots.isNotEmpty()) {
                    entry.engineSlots = emptyList()
                    entry.maxTurnMoment = 0f
                }
                entry.engineSlotsInitialized = false
                return
            }

            val currentSlots = entry.engineSlots
            if (entry.engineSlotsInitialized &&
                currentSlots.size == shipEngines.size &&
                currentSlots[0].engine === shipEngines[0]
            ) {
                return
            }

            val previousByEngine = if (currentSlots.isNotEmpty()) {
                IdentityHashMap<ShipEngineControllerAPI.ShipEngineAPI, TrackedEngineSlot>(currentSlots.size).apply {
                    for (slot in currentSlots) {
                        put(slot.engine, slot)
                    }
                }
            } else {
                null
            }

            val hullId = ship.hullSpec?.hullId ?: ship.id.orEmpty()
            val shipLoc = ship.location
            val rad = Math.toRadians((-ship.facing).toDouble())
            val cosNeg = cos(rad).toFloat()
            val sinNeg = sin(rad).toFloat()

            val slots = ArrayList<TrackedEngineSlot>(shipEngines.size)
            var maxMoment = 0f
            for (i in shipEngines.indices) {
                val shipEngine = shipEngines[i]
                val engineSlot = shipEngine.engineSlot ?: continue
                val slotRad = Math.toRadians(engineSlot.angle.toDouble())
                val thrustAxisX = -cos(slotRad).toFloat()
                val thrustAxisY = -sin(slotRad).toFloat()

                val engineLoc = shipEngine.location
                val localRelX: Float
                val localRelY: Float
                if (shipLoc != null && engineLoc != null) {
                    val dx = engineLoc.x - shipLoc.x
                    val dy = engineLoc.y - shipLoc.y
                    localRelX = dx * cosNeg - dy * sinNeg
                    localRelY = dx * sinNeg + dy * cosNeg
                } else {
                    localRelX = 0f
                    localRelY = 0f
                }

                val moment = localRelX * thrustAxisY - localRelY * thrustAxisX
                maxMoment = max(maxMoment, abs(moment))
                val isLateral = abs(thrustAxisY) > 0.35f
                val seed = CrystalEnginePlumeMath.computeEngineSeed(hullId, i)
                val prev = previousByEngine?.get(shipEngine)
                slots += TrackedEngineSlot(
                    engine = shipEngine,
                    thrustAxisX = thrustAxisX,
                    thrustAxisY = thrustAxisY,
                    localRelX = localRelX,
                    localRelY = localRelY,
                    turnMoment = moment,
                    isLateral = isLateral,
                    seed = seed,
                    smoothedThrust = prev?.smoothedThrust ?: 0.36f,
                    smoothedBend = prev?.smoothedBend ?: 0f,
                    flowPhase = prev?.flowPhase ?: (seed * 17.31f),
                )
            }
            entry.engineSlots = slots
            entry.maxTurnMoment = maxMoment
            entry.engineSlotsInitialized = slots.size == shipEngines.size
        }

        private fun suppressVanillaEngines(entry: TrackedEntry) {
            val controller = entry.ship.engineController ?: return
            if (!entry.vanillaFlameBaseSuppressed) {
                controller.flameColorShifter?.setBase(TRANSPARENT_COLOR)
                entry.vanillaFlameBaseSuppressed = true
            }
            val contrailColor = computeContrailColor(entry.state.stanceBlend, entry.state.ventLevel)
            controller.fadeToOtherColor(ENGINE_SUPPRESS_KEY, TRANSPARENT_COLOR, contrailColor, 1f, 1f)
        }

        private fun advanceEngines(entry: TrackedEntry, amount: Float, paused: Boolean) {
            val ship = entry.ship
            val controller = ship.engineController ?: return
            syncEngineSlots(entry)
            suppressVanillaEngines(entry)

            if (paused || amount <= 0f) return
            val slots = entry.engineSlots
            if (slots.isEmpty()) return

            val accelerating = controller.isAccelerating
            val braking = controller.isDecelerating || controller.isAcceleratingBackwards
            val strafingLeft = controller.isStrafingLeft
            val strafingRight = controller.isStrafingRight
            val turningLeft = controller.isTurningLeft
            val turningRight = controller.isTurningRight
            val extendLen = resolveExtendScale(controller.extendLengthFraction)
            val systemLevel = entry.state.systemLevel
            val maxMoment = entry.maxTurnMoment
            val angVel = ship.angularVelocity
            val controllerDisabled = controller.isFlamedOut || controller.isDisabled

            for (slotState in slots) {
                val shipEngine = slotState.engine
                val usable = !controllerDisabled && !shipEngine.isDisabled && !shipEngine.isPermanentlyDisabled
                val targetThrust = CrystalEnginePlumeMath.computeEngineThrustTarget(
                    usable = usable,
                    accelerating = accelerating,
                    braking = braking,
                    strafingLeft = strafingLeft,
                    strafingRight = strafingRight,
                    turningLeft = turningLeft,
                    turningRight = turningRight,
                    thrustAxisX = slotState.thrustAxisX,
                    thrustAxisY = slotState.thrustAxisY,
                    turnMoment = slotState.turnMoment,
                    maxMoment = maxMoment,
                    isLateral = slotState.isLateral,
                    systemLevel = systemLevel,
                    extendLengthRatio = extendLen,
                )
                val thrustRate = if (targetThrust >= slotState.smoothedThrust) THRUST_RISE_RATE else THRUST_FALL_RATE
                slotState.smoothedThrust = CrystalEnginePlumeMath.moveToward(
                    slotState.smoothedThrust,
                    targetThrust,
                    thrustRate * amount,
                )

                val targetBend = CrystalEnginePlumeMath.computeEngineBendTarget(
                    angularVelocityDegPerSec = angVel,
                    strafingLeft = strafingLeft,
                    strafingRight = strafingRight,
                    thrustAxisX = slotState.thrustAxisX,
                    thrustAxisY = slotState.thrustAxisY,
                    localRelX = slotState.localRelX,
                    localRelY = slotState.localRelY,
                )
                slotState.smoothedBend = CrystalEnginePlumeMath.moveToward(
                    slotState.smoothedBend,
                    targetBend,
                    BEND_RATE * amount,
                )
                slotState.flowPhase = CrystalEnginePlumeMath.advanceFlowPhase(
                    currentPhase = slotState.flowPhase,
                    dt = amount,
                    thrust = slotState.smoothedThrust,
                    vent = entry.state.ventLevel,
                )
            }
        }

        override fun renderInUICoords(viewport: ViewportAPI) {
            if (barShaderFailed || !engine.isUIShowingHUD || tracked.isEmpty()) return
            val commandAlpha = (1f - (engine.combatUI?.commandUIOpacity ?: 0f)).coerceIn(0f, 1f)
            val dialogMult = if (engine.isUIShowingDialog) 0.33f else 1f
            val uiAlpha = (commandAlpha * dialogMult * viewport.alphaMult).coerceIn(0f, 1f)
            if (uiAlpha <= 0.01f) return
            if (!ensureBarProgram()) return

            val screenW = Global.getSettings().screenWidth
            val screenH = Global.getSettings().screenHeight
            val clip = ShaderClip.ui(screenW, screenH)
            val viewMult = viewport.viewMult.coerceAtLeast(0.05f)

            ShaderGlState.withSavedState {
                GL11.glDisable(GL11.GL_CULL_FACE)
                GL11.glEnable(GL11.GL_BLEND)
                GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA)
                ShaderGlState.useProgram(barProgram)
                ShaderCompatibility.uploadClip(barProgram, clip)
                GL20.glUniform1f(ShaderCompatibility.uniformLocation(barProgram, "u_time"), uiTime)

                for (entry in tracked.values) {
                    val ship = entry.ship
                    val state = entry.state
                    if (!state.hasPlating || ship.isFighter || ship.isHulk || !ship.isAlive) continue
                    if (!viewport.isNearViewport(ship.location, ship.collisionRadius + 120f)) continue
                    drawPlatingBar(viewport, ship, state, viewMult, uiAlpha)
                }
            }
        }

        private fun drawPlatingBar(
            viewport: ViewportAPI,
            ship: ShipAPI,
            state: CrystalShipVisualState,
            viewMult: Float,
            uiAlpha: Float,
        ) {
            val baseW = when (ship.hullSize) {
                ShipAPI.HullSize.CAPITAL_SHIP -> 132f
                ShipAPI.HullSize.CRUISER -> 104f
                ShipAPI.HullSize.DESTROYER -> 90f
                else -> 76f
            }
            val barW = (baseW / viewMult.coerceIn(0.65f, 2.2f)).coerceIn(52f, 150f)
            val barH = when (ship.hullSize) {
                ShipAPI.HullSize.CAPITAL_SHIP -> 16f
                ShipAPI.HullSize.CRUISER -> 14f
                ShipAPI.HullSize.DESTROYER -> 13f
                else -> 12f
            }

            val sx = viewport.convertWorldXtoScreenX(ship.location.x)
            val sy = viewport.convertWorldYtoScreenY(ship.location.y)
            val yOffset = (ship.collisionRadius / viewMult) + 18f
            val shakeX = if (state.barHitShake > 0.02f) {
                (sin(uiTime * 68f) * 3.2f * state.barHitShake)
            } else {
                0f
            }

            val x = (sx - barW * 0.5f + shakeX).toInt().toFloat()
            val y = (sy + yOffset).toInt().toFloat()

            GL20.glUniform2f(ShaderCompatibility.uniformLocation(barProgram, "u_resolution"), barW, barH)
            GL20.glUniform4f(
                ShaderCompatibility.uniformLocation(barProgram, "u_barState"),
                state.platingRatio,
                state.barTrailRatio,
                state.stanceBlend,
                state.ventLevel,
            )
            GL20.glUniform4f(
                ShaderCompatibility.uniformLocation(barProgram, "u_barFx"),
                state.regenActivity,
                state.reforgeFlash,
                state.barBreakFlash,
                uiAlpha,
            )
            barQuadRenderer.draw(x, y, barW, barH)
        }

        private fun advanceBoxUtilAccents(entry: TrackedEntry, amount: Float) {
            val ship = entry.ship
            val state = entry.state

            if (state.breakEventCount != entry.lastBreakCount) {
                entry.lastBreakCount = state.breakEventCount
                spawnPlatingBreakBurst(ship, state)
            }

            val hullId = ship.hullSpec?.hullId ?: return
            val paths = state.layerPaths ?: return
            val assets = CrystalShipAssetCache.assetsFor(hullId, paths) ?: return
            if (assets.tipAnchors.isEmpty()) return

            // Subtle tip star flashes during precipitate stance / active tactical system / stance sweep
            val tipRate = when {
                state.systemLevel > 0.1f -> 0.14f
                state.sweepProgress < 0.99f -> 0.10f
                state.stanceBlend > 0.5f -> 0.34f
                else -> 0.85f
            }
            entry.tipSparkTimer += amount
            if (entry.tipSparkTimer >= tipRate) {
                entry.tipSparkTimer = 0f
                val anchor = assets.tipAnchors[Random.nextInt(assets.tipAnchors.size)]
                val worldPos = anchorToWorld(ship, anchor)
                val col = if (state.stanceBlend > 0.5f) CrystalPalette.ENTROPY_MAIN else CrystalPalette.CHILL_MAIN
                val core = if (state.stanceBlend > 0.5f) CrystalPalette.ENTROPY_CORE else CrystalPalette.CHILL_CORE
                val size = (10f + state.systemLevel * 12f + state.stanceBlend * 5f)
                PooledCombatVfx.spawnSprite(
                    engine = engine,
                    key = STAR_FLASH_POOL,
                    x = worldPos.x,
                    y = worldPos.y,
                    velX = ship.velocity.x * 0.6f,
                    velY = ship.velocity.y * 0.6f,
                    facingDeg = BoxUtilCombatVfx.normalizeFacingDeg(ship.facing + Random.nextFloat() * 45f - 22.5f),
                    turnRateDeg = 0f,
                    scaleX = size,
                    scaleY = size,
                    color = Color(col.red, col.green, col.blue, 190),
                    emissiveColor = Color(core.red, core.green, core.blue, 145),
                    fadeIn = 0.04f,
                    full = 0.08f,
                    fadeOut = 0.24f,
                )
            }

            // Venting frost-DR state: gentle inward cold mist suction from crystal tips (no thick outline!)
            if (state.ventLevel > 0.25f) {
                entry.ventInhaleTimer += amount
                if (entry.ventInhaleTimer >= 0.09f) {
                    entry.ventInhaleTimer = 0f
                    val anchor = assets.tipAnchors[Random.nextInt(assets.tipAnchors.size)]
                    val tipPos = anchorToWorld(ship, anchor)
                    val toCenter = Vector2f(ship.location.x - tipPos.x, ship.location.y - tipPos.y)
                    val len = toCenter.length()
                    if (len > 2f) {
                        toCenter.scale(52f / len)
                    }
                    toCenter.x += ship.velocity.x * 0.5f
                    toCenter.y += ship.velocity.y * 0.5f
                    BoxUtilCombatVfx.addNebulaParticle(
                        engine,
                        tipPos,
                        toCenter,
                        18f,
                        0.45f,
                        0.15f,
                        0.30f,
                        0.52f,
                        Color(200, 240, 255, 92),
                    )
                }
            }
        }

        private fun spawnPlatingBreakBurst(ship: ShipAPI, state: CrystalShipVisualState) {
            val radius = ship.collisionRadius.coerceAtLeast(36f)
            PooledCombatVfx.spawnSprite(
                engine = engine,
                key = SHATTER_RING_POOL,
                x = ship.location.x,
                y = ship.location.y,
                velX = ship.velocity.x * 0.35f,
                velY = ship.velocity.y * 0.35f,
                facingDeg = BoxUtilCombatVfx.normalizeFacingDeg(ship.facing),
                turnRateDeg = 35f,
                scaleX = radius * 1.45f,
                scaleY = radius * 1.45f,
                color = Color(CrystalPalette.ENTROPY_MAIN.red, CrystalPalette.ENTROPY_MAIN.green, CrystalPalette.ENTROPY_MAIN.blue, 220),
                emissiveColor = Color(CrystalPalette.CHILL_CORE.red, CrystalPalette.CHILL_CORE.green, CrystalPalette.CHILL_CORE.blue, 175),
                fadeIn = 0.03f,
                full = 0.08f,
                fadeOut = 0.36f,
            )
            CrystalVfxPrimitives.spawnHexShardBurst(
                engine = engine,
                center = ship.location,
                count = (16 + (radius * 0.14f).toInt()).coerceIn(16, 36),
                speedMin = 70f,
                speedMax = 210f,
                sizeMin = 7f,
                sizeMax = 15f,
                coreColor = CrystalPalette.CHILL_CORE,
                fringeColor = if (state.stanceBlend > 0.5f) CrystalPalette.ENTROPY_MAIN else CrystalPalette.CHILL_MAIN,
                durationFullLo = 0.16f,
                durationFullHi = 0.32f,
                fadeOut = 0.42f,
            )
            CrystalVfxPrimitives.spawnDistortion(
                engine = engine,
                center = ship.location,
                sizeIn = radius * 0.55f,
                sizeFull = radius * 1.35f,
                sizeOut = radius * 1.75f,
                powerIn = 18f,
                powerFull = 28f,
                powerOut = 0f,
                fadeIn = 0.05f,
                full = 0.10f,
                fadeOut = 0.25f,
            )
        }

        private fun spawnHulkShatter(ship: ShipAPI, state: CrystalShipVisualState) {
            val radius = ship.collisionRadius.coerceAtLeast(32f)
            CrystalVfxPrimitives.spawnHexShardBurst(
                engine = engine,
                center = ship.location,
                count = (18 + (radius * 0.15f).toInt()).coerceIn(18, 36),
                speedMin = 40f,
                speedMax = 160f,
                sizeMin = 6f,
                sizeMax = 14f,
                coreColor = CrystalPalette.CHILL_CORE,
                fringeColor = if (state.stanceBlend > 0.5f) CrystalPalette.ENTROPY_MAIN else CrystalPalette.CHILL_MAIN,
                durationFullLo = 0.18f,
                durationFullHi = 0.36f,
                fadeOut = 0.45f,
            )
        }

        private fun anchorToWorld(ship: ShipAPI, anchor: CrystalTipAnchor): Vector2f {
            val sprite = ship.spriteAPI ?: return Vector2f(ship.location)
            val facing = BoxUtilCombatVfx.normalizeFacingDeg(ship.facing - 90f)
            val rad = Math.toRadians(facing.toDouble())
            val c = cos(rad).toFloat()
            val s = sin(rad).toFloat()
            val offX = sprite.width * 0.5f - sprite.centerX + anchor.localX
            val offY = sprite.height * 0.5f - sprite.centerY + anchor.localY
            return Vector2f(
                ship.location.x + offX * c - offY * s,
                ship.location.y + offX * s + offY * c,
            )
        }

        private fun ensureBarProgram(): Boolean {
            if (barProgram != 0) return true
            return try {
                barProgram = ShaderCompatibility.compileProgram(
                    "astd_crystal_plating_bar",
                    CrystalShipShaders.FRAGMENT_CRYSTAL_PLATING_BAR,
                )
                true
            } catch (t: Throwable) {
                barShaderFailed = true
                log.warn("[ASTD] 寒曜镀层血条着色器编译失败，停用血条层", t)
                false
            }
        }
    }
}
