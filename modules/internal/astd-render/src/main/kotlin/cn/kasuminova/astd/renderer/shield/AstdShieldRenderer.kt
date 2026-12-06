package cn.kasuminova.astd.renderer.shield

import cn.kasuminova.astd.impl.render.ShaderClip
import cn.kasuminova.astd.renderer.shader.shield.ArcShieldShader
import cn.kasuminova.astd.renderer.shader.shield.LensShieldShader
import cn.kasuminova.astd.renderer.shader.shield.ShieldDrawContext
import cn.kasuminova.astd.renderer.shader.shield.ShieldQuadDrawer
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.combat.BaseCombatLayeredRenderingPlugin
import com.fs.starfarer.api.combat.BeamAPI
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.CombatEngineLayers
import com.fs.starfarer.api.combat.CombatEntityAPI
import com.fs.starfarer.api.combat.DamageAPI
import com.fs.starfarer.api.combat.DamageType
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.ViewportAPI
import com.fs.starfarer.api.combat.listeners.DamageTakenModifier
import org.lwjgl.util.vector.Vector2f
import java.util.EnumSet
import java.util.IdentityHashMap

object AstdShieldRenderer {

    private const val PLUGIN_KEY = "astd_faction_shield_renderer_plugin"

    fun ensureInstalled(engine: CombatEngineAPI) {
        if (engine.customData[PLUGIN_KEY] is AstdShieldRenderingPlugin) return
        val plugin = AstdShieldRenderingPlugin(engine)
        engine.customData[PLUGIN_KEY] = plugin
        engine.addLayeredRenderingPlugin(plugin)
    }
}

private class AstdShieldRenderingPlugin(
    private val engine: CombatEngineAPI,
) : BaseCombatLayeredRenderingPlugin(CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER) {

    private val states = IdentityHashMap<ShipAPI, ShieldShipState>()
    private val observers = IdentityHashMap<ShipAPI, ShieldImpactObserver>()
    private val seenShips = IdentityHashMap<ShipAPI, Boolean>()
    private val drawer = ShieldQuadDrawer()
    private var elapsedTime = 0f
    private var arcShaderFailed = false
    private var lensShaderFailed = false

    override fun getActiveLayers(): EnumSet<CombatEngineLayers> = ACTIVE_LAYERS

    override fun getRenderRadius(): Float = Float.MAX_VALUE

    override fun isExpired(): Boolean = false

    override fun advance(amount: Float) {
        val dt = if (engine.isPaused) 0f else amount.coerceIn(0f, 0.1f)
        elapsedTime += dt
        seenShips.clear()

        val ships = engine.ships
        for (i in 0 until ships.size) {
            val ship = ships[i] ?: continue
            val variant = resolveEligibleVariant(ship) ?: continue
            val shield = ship.shield ?: continue
            seenShips[ship] = true

            val existing = states[ship]
            val state = if (existing != null && existing.variant == variant) {
                existing
            } else {
                ShieldShipState(variant).also { states[ship] = it }
            }
            ensureImpactListenerAttached(ship, state)

            val fluxTracker = ship.fluxTracker
            val isOverloaded = fluxTracker?.isOverloaded == true
            val fluxLevel = fluxTracker?.fluxLevel ?: 0f
            val radius = shield.radius.coerceAtLeast(ship.collisionRadius)

            AstdShieldMath.stepShieldState(
                state = state,
                dt = dt,
                isOn = shield.isOn,
                isOverloaded = isOverloaded,
                activeArcDeg = shield.activeArc,
                maxArcDeg = shield.arc,
                facingDeg = shield.facing,
                radius = radius,
                fluxLevel = fluxLevel,
            )
        }

        val iterator = states.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            val ship = entry.key
            if (!seenShips.containsKey(ship) || !engine.isEntityInPlay(ship)) {
                detachImpactListener(ship)
                iterator.remove()
            }
        }
    }

    override fun render(layer: CombatEngineLayers, viewport: ViewportAPI) {
        if (layer != CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER) return
        if (states.isEmpty()) return

        var hasArc = false
        var hasLens = false
        for (state in states.values) {
            if (!state.isRenderable()) continue
            when (state.variant) {
                ShieldStyleVariant.ARC -> hasArc = true
                ShieldStyleVariant.LENS -> hasLens = true
            }
            if (hasArc && hasLens) break
        }
        if (!hasArc && !hasLens) return

        val arcProgram = if (hasArc && !arcShaderFailed) resolveArcProgram() else 0
        val lensProgram = if (hasLens && !lensShaderFailed) resolveLensProgram() else 0
        if (arcProgram <= 0 && lensProgram <= 0) return

        val clip = ShaderClip.world(
            viewport.center.x,
            viewport.center.y,
            viewport.visibleWidth,
            viewport.visibleHeight,
        )
        val viewMinX = viewport.llx
        val viewMinY = viewport.lly
        val viewMaxX = viewMinX + viewport.visibleWidth
        val viewMaxY = viewMinY + viewport.visibleHeight
        val viewAlpha = viewport.alphaMult.coerceIn(0f, 1f)

        drawer.renderFrame(clip, elapsedTime) { passes ->
            if (arcProgram > 0) {
                passes.withProgram(arcProgram) { ctx ->
                    renderVariant(ctx, ShieldStyleVariant.ARC, viewMinX, viewMinY, viewMaxX, viewMaxY, viewAlpha)
                }
            }
            if (lensProgram > 0) {
                passes.withProgram(lensProgram) { ctx ->
                    renderVariant(ctx, ShieldStyleVariant.LENS, viewMinX, viewMinY, viewMaxX, viewMaxY, viewAlpha)
                }
            }
        }
    }

    override fun cleanup() {
        for ((ship, observer) in observers) {
            ship.removeListener(observer)
        }
        observers.clear()
        states.clear()
        seenShips.clear()
        drawer.cleanup()
    }

    private fun renderVariant(
        ctx: ShieldDrawContext,
        variant: ShieldStyleVariant,
        viewMinX: Float,
        viewMinY: Float,
        viewMaxX: Float,
        viewMaxY: Float,
        viewAlpha: Float,
    ) {
        val defaultR = if (variant == ShieldStyleVariant.ARC) DEFAULT_ARC_R else DEFAULT_LENS_R
        val defaultG = if (variant == ShieldStyleVariant.ARC) DEFAULT_ARC_G else DEFAULT_LENS_G
        val defaultB = if (variant == ShieldStyleVariant.ARC) DEFAULT_ARC_B else DEFAULT_LENS_B

        for ((ship, state) in states) {
            if (state.variant != variant || !state.isRenderable()) continue
            val shield = ship.shield ?: continue
            val center = shield.location ?: ship.location ?: continue
            val radius = state.lastRadius.coerceAtLeast(1f)
            val cullPad = radius * 1.25f

            if (center.x + cullPad < viewMinX || center.x - cullPad > viewMaxX ||
                center.y + cullPad < viewMinY || center.y - cullPad > viewMaxY
            ) {
                continue
            }

            val ringColor = shield.ringColor
            val ringR = if (ringColor != null) ringColor.red / 255f else defaultR
            val ringG = if (ringColor != null) ringColor.green / 255f else defaultG
            val ringB = if (ringColor != null) ringColor.blue / 255f else defaultB
            val fluxLevel = ship.fluxTracker?.fluxLevel ?: 0f
            val alphaScale = viewAlpha * ship.alphaMult.coerceIn(0f, 1f) * state.renderAlpha()

            ctx.drawShield(
                centerX = center.x,
                centerY = center.y,
                radius = radius,
                facingDeg = state.lastFacingDeg,
                fluxLevel = fluxLevel,
                ringR = ringR,
                ringG = ringG,
                ringB = ringB,
                alphaScale = alphaScale,
                state = state,
            )
        }
    }

    private fun resolveArcProgram(): Int {
        val program = try {
            ArcShieldShader.getProgram()
        } catch (ex: Throwable) {
            arcShaderFailed = true
            log.error("[ASTD] Failed to initialize ARC shield shader", ex)
            return 0
        }
        if (program <= 0) {
            arcShaderFailed = true
        }
        return program
    }

    private fun resolveLensProgram(): Int {
        val program = try {
            LensShieldShader.getProgram()
        } catch (ex: Throwable) {
            lensShaderFailed = true
            log.error("[ASTD] Failed to initialize LENS shield shader", ex)
            return 0
        }
        if (program <= 0) {
            lensShaderFailed = true
        }
        return program
    }

    private fun resolveEligibleVariant(ship: ShipAPI): ShieldStyleVariant? {
        if (ship.isHulk || !ship.isAlive || ship.isFighter) return null
        return AstdShieldMath.resolveVariant(ship.hullStyleId)
    }

    private fun ensureImpactListenerAttached(ship: ShipAPI, state: ShieldShipState) {
        val existing = observers[ship]
        if (existing != null && existing.tracks(state)) return
        if (existing != null) {
            ship.removeListener(existing)
        }
        val observer = ShieldImpactObserver(ship, state)
        observers[ship] = observer
        ship.addListener(observer)
    }

    private fun detachImpactListener(ship: ShipAPI) {
        val observer = observers.remove(ship) ?: return
        ship.removeListener(observer)
    }

    private class ShieldImpactObserver(
        private val ship: ShipAPI,
        private val state: ShieldShipState,
    ) : DamageTakenModifier {

        fun tracks(targetState: ShieldShipState): Boolean = state === targetState

        override fun modifyDamageTaken(
            param: Any?,
            target: CombatEntityAPI?,
            damage: DamageAPI?,
            point: Vector2f?,
            shieldHit: Boolean,
        ): String? {
            if (!shieldHit || target !== ship || damage == null || point == null) return null
            val shield = ship.shield ?: return null
            if (!shield.isOn) return null

            val isBeam = damage.isDps || param is BeamAPI
            val rawDamage = AstdShieldMath.effectiveImpactDamage(damage.damage.coerceAtLeast(0f), isBeam)
            if (rawDamage <= 0.5f) return null

            val typeMult = when (damage.type) {
                DamageType.KINETIC -> 2.0f
                DamageType.HIGH_EXPLOSIVE -> 0.5f
                DamageType.FRAGMENTATION -> 0.25f
                else -> 1.0f
            }
            val effectiveShieldFlux = rawDamage * typeMult * shield.fluxPerPointOfDamage.coerceAtLeast(0.25f)
            val maxFlux = ship.fluxTracker?.maxFlux ?: 4000f
            val strength = AstdShieldMath.normalizeImpactStrength(effectiveShieldFlux, maxFlux)
            if (strength <= 0f) return null

            val center = shield.location ?: ship.location ?: return null
            val localTheta = AstdShieldMath.computeImpactLocalThetaRad(
                shieldCenterX = center.x,
                shieldCenterY = center.y,
                shieldFacingDeg = shield.facing,
                hitX = point.x,
                hitY = point.y,
            )
            AstdShieldMath.recordImpact(state, localTheta, strength)
            return null
        }
    }

    companion object {
        private const val DEFAULT_ARC_R = 0.70f
        private const val DEFAULT_ARC_G = 0.89f
        private const val DEFAULT_ARC_B = 1.00f
        private const val DEFAULT_LENS_R = 0.84f
        private const val DEFAULT_LENS_G = 0.72f
        private const val DEFAULT_LENS_B = 1.00f
        private val ACTIVE_LAYERS: EnumSet<CombatEngineLayers> =
            EnumSet.of(CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER)
        private val log = Global.getLogger(AstdShieldRenderingPlugin::class.java)
    }
}
