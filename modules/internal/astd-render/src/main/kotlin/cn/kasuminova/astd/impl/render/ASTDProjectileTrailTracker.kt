package cn.kasuminova.astd.impl.render

import cn.kasuminova.astd.impl.render.ASTDProjectileTrailTracker.Companion.MIN_ALIVE_ALPHA
import cn.kasuminova.astd.impl.render.ASTDProjectileTrailTracker.Companion.RECEDE_OF_LENGTH
import com.fs.starfarer.api.combat.CombatEngineAPI
import com.fs.starfarer.api.combat.DamagingProjectileAPI
import org.boxutil.base.api.resource.StaticTrailTracker
import org.lwjgl.util.vector.Vector2f
import kotlin.math.cos
import kotlin.math.sin

class ASTDProjectileTrailTracker(
    private val engine: CombatEngineAPI,
    private val projectile: DamagingProjectileAPI,
    private val spec: StaticTrailSpec,
) : StaticTrailTracker {

    private val headLead: Float = spec.headLeadWorld ?: 0f

    private val recede: Float = spec.recede
        ?: ((projectile.projectileSpec?.length ?: 0f) * RECEDE_OF_LENGTH)

    private val canPassThrough: Boolean = projectile.projectileSpec?.let {
        it.isPassThroughFighters || it.isPassThroughMissiles
    } == true

    private var draining: Boolean = false
    private var drainElapsedSeconds: Float = 0f

    override fun advance(amount: Float, elapsedTime: Float, callback: StaticTrailTracker.Result) {
        if (callback.isExpired) return
        if (!draining) {
            if (shouldDestroyTrail(
                    inPlay = engine.isEntityInPlay(projectile),
                    wasRemoved = projectile.wasRemoved(),
                    isExpired = projectile.isExpired,
                    didDamage = projectile.didDamage(),
                    canPassThrough = canPassThrough,
                    isFading = projectile.isFading,
                )
            ) {
                draining = true
            }
        }
        if (draining) {
            advanceDraining(amount, callback)
            return
        }
        val nodeAlpha = resolveTrailNodeAlpha(
            isFading = projectile.isFading,
            brightness = projectile.brightness,
        )
        if (nodeAlpha <= MIN_ALIVE_ALPHA) {
            draining = true
            advanceDraining(amount, callback)
            return
        }
        val facingRad = Math.toRadians(projectile.facing.toDouble())
        val anchor = trailAnchor(
            center = projectile.location,
            facingRad = facingRad,
            forwardOffset = headLead - recede,
        )
        if (!anchor.x.isFinite() || !anchor.y.isFinite() || callback.isNotRecommendedRecordsCurrent(anchor)) {
            callback.pauseOnce()
            return
        }
        callback.currentLocation = anchor
        callback.setCurrentFacing(cos(facingRad).toFloat(), sin(facingRad).toFloat())
        callback.setCurrentAlpha(nodeAlpha)
    }

    /**
     * 规避 BoxUtil 1.6.3 槽位复用未重置内部计数的问题：
     * 通过 pauseOnce() 等待 BoxUtil framePass() 倒计时归零并清零 totalNode/nextNodePtr/shouldLoopWrite
     * （同时触发 callback.idleReset() 将 previousRecordsLocation.x 置为 NaN），随后再立即销毁归还槽位。
     */
    private fun advanceDraining(amount: Float, callback: StaticTrailTracker.Result) {
        if (amount.isFinite() && amount > 0f) {
            drainElapsedSeconds += amount
        }
        val prevX = callback.previousRecordsLocation?.x ?: Float.NaN
        when (resolveTrailDrainAction(prevX, drainElapsedSeconds, MAX_DRAIN_WAIT_SECONDS)) {
            TrailDrainAction.DESTROY_IMMEDIATE -> callback.destroyImmediate()
            TrailDrainAction.PAUSE_AND_WAIT_IDLE_RESET -> callback.pauseOnce()
        }
    }

    companion object {
        const val RECEDE_OF_LENGTH = 0.20f
        const val MIN_ALIVE_ALPHA = 0.01f
        const val MAX_DRAIN_WAIT_SECONDS = StaticTrailDataFactory.MAX_TOTAL_DURATION + 2f
    }
}

internal enum class TrailDrainAction {
    PAUSE_AND_WAIT_IDLE_RESET,
    DESTROY_IMMEDIATE,
}

internal fun resolveTrailDrainAction(
    previousRecordX: Float,
    drainElapsedSeconds: Float,
    maxDrainWaitSeconds: Float,
): TrailDrainAction =
    if (previousRecordX.isNaN() || drainElapsedSeconds >= maxDrainWaitSeconds) {
        TrailDrainAction.DESTROY_IMMEDIATE
    } else {
        TrailDrainAction.PAUSE_AND_WAIT_IDLE_RESET
    }

internal fun shouldDestroyTrail(
    inPlay: Boolean,
    wasRemoved: Boolean,
    isExpired: Boolean,
    didDamage: Boolean,
    canPassThrough: Boolean = false,
    isFading: Boolean = false,
): Boolean = !inPlay || wasRemoved || isExpired || (didDamage && (!canPassThrough || isFading))

internal fun resolveTrailNodeAlpha(isFading: Boolean, brightness: Float): Float {
    if (!isFading) return 1f
    if (!brightness.isFinite()) return 0f
    return brightness.coerceIn(0f, 1f)
}

internal fun trailAnchor(center: Vector2f, facingRad: Double, forwardOffset: Float): Vector2f {
    val cosF = cos(facingRad).toFloat()
    val sinF = sin(facingRad).toFloat()
    return Vector2f(
        center.x + cosF * forwardOffset,
        center.y + sinF * forwardOffset,
    )
}
