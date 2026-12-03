package cn.kasuminova.astd.renderer.crystal

import com.fs.starfarer.api.combat.ShipAPI
import kotlin.math.abs

data class CrystalShipLayerPaths(
    val baseSpritePath: String,
    val glowSpritePath: String,
    val crystalSpritePath: String,
)

class CrystalPlatingHitRipple(
    var localU: Float = 0.5f,
    var localV: Float = 0.5f,
    var ageSeconds: Float = 99f,
    var intensity: Float = 0f,
) {
    val active: Boolean
        get() = intensity > 0.01f && ageSeconds < DURATION_SECONDS

    val progress: Float
        get() = (ageSeconds / DURATION_SECONDS).coerceIn(0f, 1f)

    fun reset(u: Float, v: Float, strength: Float) {
        localU = u.coerceIn(0f, 1f)
        localV = v.coerceIn(0f, 1f)
        ageSeconds = 0f
        intensity = strength.coerceIn(0.15f, 1.5f)
    }

    fun advance(amount: Float) {
        if (ageSeconds < DURATION_SECONDS) {
            ageSeconds += amount
            if (ageSeconds >= DURATION_SECONDS) {
                intensity = 0f
            }
        }
    }

    companion object {
        const val DURATION_SECONDS = 1.45f
    }
}

class CrystalShipVisualState(
    val ship: ShipAPI,
    var layerPaths: CrystalShipLayerPaths? = null,
) {
    var stanceBlend: Float = 0f
    var stanceTarget: Float = 0f
    var sweepProgress: Float = 1f
    var sweepDirection: Float = 1f
    var ventLevel: Float = 0f
    var fluxLevel: Float = 0f
    var platingRatio: Float = 1f
    var maxPlating: Float = 0f
    var hasPlating: Boolean = false
    var regenActivity: Float = 0f
    var weaponPulse: Float = 0f
    var systemLevel: Float = 0f
    var breakEventCount: Int = 0
    var reforgeFlash: Float = 0f
    var reforgeProgress: Float = 1f

    var barTrailRatio: Float = 1f
    var barTrailHold: Float = 0f
    var barHitShake: Float = 0f
    var barBreakFlash: Float = 0f

    val hitRipples: Array<CrystalPlatingHitRipple> = Array(HIT_RIPPLE_SLOTS) { CrystalPlatingHitRipple() }
    private var rippleSpawnCooldown: Float = 0f
    private var impactParticleCooldown: Float = 0f
    private var lastPlatingRatio: Float = 1f
    private var wasBroken: Boolean = false

    fun triggerStanceSweep(toPrecipitate: Boolean) {
        stanceTarget = if (toPrecipitate) 1f else 0f
        sweepDirection = if (toPrecipitate) 1f else -1f
        sweepProgress = 0f
    }

    fun hasActivePlatingVisual(): Boolean {
        if (reforgeProgress > 0.001f && reforgeProgress < 0.999f) return true
        for (ripple in hitRipples) {
            if (ripple.active) return true
        }
        return false
    }

    fun consumeImpactParticleGate(): Boolean {
        if (impactParticleCooldown > 0f) return false
        impactParticleCooldown = IMPACT_PARTICLE_MIN_INTERVAL
        return true
    }

    fun syncPlating(current: Float, max: Float, regenerating: Boolean) {
        hasPlating = max > 0f
        maxPlating = max.coerceAtLeast(0f)
        val ratio = if (max > 0f) (current / max).coerceIn(0f, 1f) else 0f
        val delta = lastPlatingRatio - ratio

        if (delta > 0.002f) {
            if (barTrailRatio < lastPlatingRatio) {
                barTrailRatio = lastPlatingRatio
            }
            barTrailHold = 0.16f
            barHitShake = (barHitShake + (delta * 8f).coerceAtMost(0.9f)).coerceAtMost(1f)
        } else if (ratio > barTrailRatio) {
            barTrailRatio = ratio
        }

        if (lastPlatingRatio > 0.001f && ratio <= 0.001f) {
            breakEventCount += 1
            wasBroken = true
            reforgeProgress = 0f
            barBreakFlash = 1f
            barHitShake = 1f
        } else if (wasBroken && ratio >= 0.015f) {
            wasBroken = false
            reforgeFlash = 1f
            reforgeProgress = 0.01f
        }

        regenActivity = if (regenerating && ratio < 0.999f) 1f else 0f
        platingRatio = ratio
        lastPlatingRatio = ratio
    }

    fun recordPlatingHit(localU: Float, localV: Float, normalizedDamage: Float) {
        val u = localU.coerceIn(0f, 1f)
        val v = localV.coerceIn(0f, 1f)
        val strength = (0.45f + normalizedDamage * 4.5f).coerceIn(0.45f, 1.10f)

        // 高频受击优先与同区近期波纹聚合补能，避免重置相位导致频闪
        var bestSlot: CrystalPlatingHitRipple? = null
        var bestDistSq = COALESCE_DIST * COALESCE_DIST
        for (ripple in hitRipples) {
            if (!ripple.active || ripple.ageSeconds >= COALESCE_MAX_AGE) continue
            val du = ripple.localU - u
            val dv = ripple.localV - v
            val dSq = du * du + dv * dv
            if (dSq < bestDistSq) {
                bestDistSq = dSq
                bestSlot = ripple
            }
        }
        if (bestSlot != null) {
            bestSlot.localU = bestSlot.localU * 0.85f + u * 0.15f
            bestSlot.localV = bestSlot.localV * 0.85f + v * 0.15f
            bestSlot.intensity = (bestSlot.intensity + strength * 0.28f).coerceAtMost(1.15f)
            return
        }

        if (rippleSpawnCooldown > 0f) return
        rippleSpawnCooldown = MIN_SPAWN_INTERVAL

        // 优先占用空闲槽，槽满时仅替换最老的波纹
        var targetSlot = hitRipples[0]
        var foundIdle = false
        for (ripple in hitRipples) {
            if (!ripple.active) {
                targetSlot = ripple
                foundIdle = true
                break
            }
            if (ripple.ageSeconds > targetSlot.ageSeconds) {
                targetSlot = ripple
            }
        }
        if (!foundIdle && targetSlot.ageSeconds < MIN_REPLACE_AGE) return
        targetSlot.reset(u, v, strength)
    }

    fun triggerWeaponPulse(strength: Float = 0.7f) {
        weaponPulse = maxOf(weaponPulse, strength.coerceIn(0.15f, 1.2f))
    }

    fun advance(amount: Float) {
        if (amount <= 0f) return
        if (sweepProgress < 1f) {
            sweepProgress = (sweepProgress + amount / SWEEP_DURATION).coerceAtMost(1f)
        }
        val ventTarget = if (ship.fluxTracker?.isVenting == true) 1f else 0f
        ventLevel = moveToward(ventLevel, ventTarget, amount * 4.5f)
        fluxLevel = ship.fluxTracker?.fluxLevel?.coerceIn(0f, 1f) ?: 0f
        weaponPulse = (weaponPulse - amount * 3.2f).coerceAtLeast(0f)
        reforgeFlash = (reforgeFlash - amount * 1.4f).coerceAtLeast(0f)
        if (!wasBroken && reforgeProgress > 0.001f && reforgeProgress < 1f) {
            reforgeProgress = (reforgeProgress + amount / REFORGE_DURATION).coerceAtMost(1f)
        }
        if (rippleSpawnCooldown > 0f) {
            rippleSpawnCooldown = (rippleSpawnCooldown - amount).coerceAtLeast(0f)
        }
        if (impactParticleCooldown > 0f) {
            impactParticleCooldown = (impactParticleCooldown - amount).coerceAtLeast(0f)
        }

        if (barTrailHold > 0f) {
            barTrailHold = (barTrailHold - amount).coerceAtLeast(0f)
        } else if (barTrailRatio > platingRatio) {
            val dropSpeed = maxOf(0.45f, (barTrailRatio - platingRatio) * 3.2f)
            barTrailRatio = (barTrailRatio - amount * dropSpeed).coerceAtLeast(platingRatio)
        }
        barHitShake = (barHitShake - amount * 3.8f).coerceAtLeast(0f)
        barBreakFlash = (barBreakFlash - amount * 2.1f).coerceAtLeast(0f)

        for (ripple in hitRipples) {
            ripple.advance(amount)
        }
    }

    private fun moveToward(current: Float, target: Float, maxDelta: Float): Float {
        val diff = target - current
        return if (abs(diff) <= maxDelta) target else current + if (diff > 0f) maxDelta else -maxDelta
    }

    companion object {
        const val CUSTOM_DATA_KEY = "astd_crystal_ship_visual_state"
        const val HIT_RIPPLE_SLOTS = 6
        private const val SWEEP_DURATION = 0.80f
        private const val REFORGE_DURATION = 1.75f
        private const val COALESCE_DIST = 0.14f
        private const val COALESCE_MAX_AGE = 0.36f
        private const val MIN_SPAWN_INTERVAL = 0.11f
        private const val MIN_REPLACE_AGE = 0.45f
        private const val IMPACT_PARTICLE_MIN_INTERVAL = 0.09f

        fun getOrCreate(ship: ShipAPI): CrystalShipVisualState {
            val existing = ship.customData[CUSTOM_DATA_KEY] as? CrystalShipVisualState
            if (existing != null) return existing
            val created = CrystalShipVisualState(ship)
            ship.setCustomData(CUSTOM_DATA_KEY, created)
            return created
        }

        fun peek(ship: ShipAPI): CrystalShipVisualState? =
            ship.customData[CUSTOM_DATA_KEY] as? CrystalShipVisualState
    }
}
