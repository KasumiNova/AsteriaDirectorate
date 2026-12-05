package cn.kasuminova.astd.renderer.shield

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

internal enum class ShieldStyleVariant {
    ARC,
    LENS,
}

internal class ShieldImpactSlot {
    var localThetaRad: Float = 0f
    var elapsedSec: Float = 0f
    var durationSec: Float = 0.24f
    var strength: Float = 0f
    var active: Boolean = false

    fun ageNormalized(): Float {
        if (!active || durationSec <= 0f) return 1f
        return (elapsedSec / durationSec).coerceIn(0f, 1f)
    }

    fun advance(dt: Float) {
        if (!active) return
        elapsedSec += dt
        if (elapsedSec >= durationSec) {
            active = false
            strength = 0f
            elapsedSec = 0f
        }
    }

    fun reset() {
        active = false
        strength = 0f
        elapsedSec = 0f
        localThetaRad = 0f
    }
}

internal class ShieldShipState(
    val variant: ShieldStyleVariant,
) {
    var wasOn: Boolean = false
    var openElapsedSec: Float = 99f
    var openingRate: Float = 0f
    var prevActiveArcDeg: Float = 0f
    var lastActiveArcDeg: Float = 0f
    var lastMaxArcDeg: Float = 0f
    var lastFacingDeg: Float = 0f
    var lastRadius: Float = 0f
    var lockFlash: Float = 0f
    var overloadElapsedSec: Float = -1f
    var flowPhase: Float = 0f
    var visibilityAlpha: Float = 0f
    val impacts: Array<ShieldImpactSlot> = Array(AstdShieldMath.MAX_IMPACT_SLOTS) { ShieldImpactSlot() }

    fun isRenderable(): Boolean {
        if (overloadElapsedSec in 0f..AstdShieldMath.OVERLOAD_DURATION_SEC) return true
        return visibilityAlpha > AstdShieldMath.MIN_RENDER_ALPHA &&
            lastActiveArcDeg > AstdShieldMath.MIN_RENDER_ARC_DEG &&
            lastRadius > 1f
    }

    fun renderAlpha(): Float {
        if (overloadElapsedSec in 0f..AstdShieldMath.OVERLOAD_DURATION_SEC) return 1f
        val v = visibilityAlpha.coerceIn(0f, 1f)
        return v * v * (3f - 2f * v)
    }

    fun overloadNormalized(): Float {
        if (overloadElapsedSec < 0f) return -1f
        return (overloadElapsedSec / AstdShieldMath.OVERLOAD_DURATION_SEC).coerceAtMost(1.5f)
    }
}

internal object AstdShieldMath {

    const val MAX_IMPACT_SLOTS = 4
    const val OVERLOAD_DURATION_SEC = 0.85f
    const val MIN_RENDER_ARC_DEG = 0.5f
    const val MIN_RENDER_ALPHA = 0.004f

    private const val DEG_TO_RAD = (PI / 180.0).toFloat()
    private const val OPEN_FADE_RATE = 18.0f
    private const val CLOSE_FADE_DURATION_SEC = 0.26f
    private const val COOLDOWN_WINDOW_SEC = 0.15f
    private const val MERGE_ANGLE_RAD = 0.16f
    private const val UPGRADE_MARGIN = 0.08f
    private const val BEAM_DPS_WINDOW_SEC = 0.45f
    private const val FULL_ARC_LOCK_THRESHOLD_DEG = 355f
    private const val FULL_ARC_TRIGGER_DEG = 359f

    fun resolveVariant(hullStyleId: String?): ShieldStyleVariant? = when (hullStyleId) {
        "ASTD_ARC" -> ShieldStyleVariant.ARC
        "ASTD_LENS" -> ShieldStyleVariant.LENS
        else -> null
    }

    fun effectiveImpactDamage(rawDamage: Float, isDps: Boolean): Float {
        if (rawDamage <= 0f) return 0f
        return if (isDps) rawDamage * BEAM_DPS_WINDOW_SEC else rawDamage
    }

    fun normalizeImpactStrength(shieldFluxDamage: Float, maxFlux: Float): Float {
        if (shieldFluxDamage <= 0f) return 0f
        val safeMaxFlux = maxFlux.coerceAtLeast(1000f)
        val reference = (180f + sqrt(safeMaxFlux) * 3.8f).coerceIn(260f, 780f)
        val ratio = (shieldFluxDamage / reference).coerceAtLeast(0f)
        return ratio.pow(0.60f).coerceIn(0.18f, 1.0f)
    }

    fun impactDurationForStrength(strength: Float): Float {
        val s = strength.coerceIn(0.15f, 1.0f)
        return 0.22f + 0.42f * s
    }

    fun computeImpactLocalThetaRad(
        shieldCenterX: Float,
        shieldCenterY: Float,
        shieldFacingDeg: Float,
        hitX: Float,
        hitY: Float,
    ): Float {
        val facingRad = shieldFacingDeg * DEG_TO_RAD
        val fwdX = cos(facingRad)
        val fwdY = sin(facingRad)
        val rightX = fwdY
        val rightY = -fwdX

        val dx = hitX - shieldCenterX
        val dy = hitY - shieldCenterY
        val localRight = dx * rightX + dy * rightY
        val localFwd = dx * fwdX + dy * fwdY
        return atan2(localRight, localFwd)
    }

    fun shortestAngleDiffRad(a: Float, b: Float): Float {
        val d = a - b
        return atan2(sin(d), cos(d))
    }

    fun recordImpact(state: ShieldShipState, localThetaRad: Float, strength: Float) {
        val clamped = strength.coerceIn(0.15f, 1.0f)
        val duration = impactDurationForStrength(clamped)

        var targetSlot: ShieldImpactSlot? = null
        for (slot in state.impacts) {
            if (!slot.active) continue
            if (slot.elapsedSec <= COOLDOWN_WINDOW_SEC &&
                abs(shortestAngleDiffRad(slot.localThetaRad, localThetaRad)) <= MERGE_ANGLE_RAD
            ) {
                if (clamped > slot.strength + UPGRADE_MARGIN) {
                    slot.strength = clamped
                    slot.durationSec = impactDurationForStrength(clamped)
                    slot.elapsedSec = 0f
                    slot.localThetaRad = localThetaRad
                }
                return
            }
        }

        for (slot in state.impacts) {
            if (!slot.active) {
                targetSlot = slot
                break
            }
        }

        if (targetSlot == null) {
            var bestScore = Float.POSITIVE_INFINITY
            for (slot in state.impacts) {
                val remainingWeight = (1f - slot.ageNormalized()) * (0.4f + 0.6f * slot.strength)
                if (remainingWeight < bestScore) {
                    bestScore = remainingWeight
                    targetSlot = slot
                }
            }
        }

        val chosen = targetSlot ?: state.impacts[0]
        chosen.localThetaRad = localThetaRad
        chosen.elapsedSec = 0f
        chosen.durationSec = duration
        chosen.strength = clamped
        chosen.active = true
    }

    fun computeFlowSpeed(fluxLevel: Float): Float {
        val fx = fluxLevel.coerceIn(0f, 1f)
        return 0.85f + 0.90f * fx
    }

    fun stepShieldState(
        state: ShieldShipState,
        dt: Float,
        isOn: Boolean,
        isOverloaded: Boolean,
        activeArcDeg: Float,
        maxArcDeg: Float,
        facingDeg: Float,
        radius: Float,
        fluxLevel: Float,
    ) {
        val safeDt = dt.coerceIn(0f, 0.1f)
        val clampedActive = activeArcDeg.coerceIn(0f, 360f)
        val clampedMax = maxArcDeg.coerceIn(0f, 360f)

        state.flowPhase += safeDt * computeFlowSpeed(fluxLevel)
        if (state.flowPhase > 10_000f) {
            state.flowPhase -= 10_000f
        }

        for (slot in state.impacts) {
            slot.advance(safeDt)
        }

        if (state.lockFlash > 0f) {
            state.lockFlash = (state.lockFlash * exp(-safeDt * 10f)).let { if (it < 0.002f) 0f else it }
        }

        if (state.wasOn && !isOn && isOverloaded && state.lastActiveArcDeg > MIN_RENDER_ARC_DEG) {
            state.overloadElapsedSec = 0f
            state.openingRate = 0f
            state.lockFlash = 0f
            state.visibilityAlpha = 0f
            state.wasOn = false
            for (slot in state.impacts) {
                slot.reset()
            }
            return
        }

        if (state.overloadElapsedSec >= 0f) {
            if (isOn) {
                state.overloadElapsedSec = -1f
            } else {
                state.overloadElapsedSec += safeDt
                if (state.overloadElapsedSec > OVERLOAD_DURATION_SEC) {
                    state.overloadElapsedSec = -1f
                    state.lastActiveArcDeg = 0f
                    state.visibilityAlpha = 0f
                }
                state.wasOn = false
                return
            }
        }

        if (isOn && !state.wasOn) {
            state.openElapsedSec = 0f
            state.prevActiveArcDeg = clampedActive
            state.openingRate = 0f
            state.lockFlash = 0f
        }

        if (isOn) {
            state.openElapsedSec += safeDt
            state.visibilityAlpha = (state.visibilityAlpha + safeDt * OPEN_FADE_RATE).coerceAtMost(1f)
            val arcVelocity = if (safeDt > 1e-5f) (clampedActive - state.prevActiveArcDeg) / safeDt else 0f
            val stillUnfolding = clampedActive < clampedMax - 0.35f && arcVelocity > 1.5f
            val targetRate = if (stillUnfolding) {
                (arcVelocity / 16f).coerceIn(0.45f, 1.0f)
            } else {
                0f
            }
            val smoothAlpha = 1f - exp(-safeDt * if (targetRate > state.openingRate) 16f else 9f)
            state.openingRate += (targetRate - state.openingRate) * smoothAlpha
            if (state.openingRate < 0.003f) {
                state.openingRate = 0f
            }

            if (clampedMax >= FULL_ARC_LOCK_THRESHOLD_DEG &&
                state.prevActiveArcDeg < FULL_ARC_TRIGGER_DEG &&
                clampedActive >= FULL_ARC_TRIGGER_DEG
            ) {
                state.lockFlash = 1f
            }

            state.lastActiveArcDeg = clampedActive
            state.lastMaxArcDeg = clampedMax
            state.lastFacingDeg = facingDeg
            state.lastRadius = radius
            state.prevActiveArcDeg = clampedActive
            state.wasOn = true
        } else {
            state.openingRate = 0f
            state.openElapsedSec = 99f
            state.wasOn = false
            state.prevActiveArcDeg = clampedActive

            if (state.visibilityAlpha > 0f && state.lastActiveArcDeg > MIN_RENDER_ARC_DEG) {
                state.visibilityAlpha = (state.visibilityAlpha - safeDt / CLOSE_FADE_DURATION_SEC).coerceAtLeast(0f)
                // Keep last valid arc/facing while fading out even if engine snaps activeArc to 0 mid-fade.
                if (clampedActive > MIN_RENDER_ARC_DEG) {
                    state.lastActiveArcDeg = clampedActive
                }
                if (radius > 1f) {
                    state.lastRadius = radius
                }
                state.lastFacingDeg = facingDeg
                state.lastMaxArcDeg = clampedMax
            } else {
                state.visibilityAlpha = 0f
                state.lastActiveArcDeg = 0f
            }

            if (state.visibilityAlpha <= MIN_RENDER_ALPHA) {
                state.visibilityAlpha = 0f
                state.lastActiveArcDeg = 0f
                for (slot in state.impacts) {
                    slot.reset()
                }
            }
        }
    }
}
