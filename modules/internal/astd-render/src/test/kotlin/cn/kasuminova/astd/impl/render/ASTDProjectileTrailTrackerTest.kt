package cn.kasuminova.astd.impl.render

import org.lwjgl.util.vector.Vector2f
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ASTDProjectileTrailTrackerTest {
    @Test
    fun `锚点沿朝向提前 forwardOffset`() {
        val east = trailAnchor(Vector2f(100f, 200f), 0.0, forwardOffset = 10f)
        assertEquals(110f, east.x, 1e-4f)
        assertEquals(200f, east.y, 1e-4f)
        val north = trailAnchor(Vector2f(100f, 200f), PI / 2, forwardOffset = 10f)
        assertEquals(100f, north.x, 1e-4f)
        assertEquals(210f, north.y, 1e-4f)
    }

    @Test
    fun `普通射弹命中或移出战场时立即停止拖尾追踪，穿透弹未淡出前保持追踪`() {
        assertFalse(shouldDestroyTrail(inPlay = true, wasRemoved = false, isExpired = false, didDamage = false))
        assertTrue(shouldDestroyTrail(inPlay = true, wasRemoved = false, isExpired = false, didDamage = true))
        assertFalse(
            shouldDestroyTrail(
                inPlay = true,
                wasRemoved = false,
                isExpired = false,
                didDamage = true,
                canPassThrough = true,
                isFading = false,
            ),
        )
        assertTrue(
            shouldDestroyTrail(
                inPlay = true,
                wasRemoved = false,
                isExpired = false,
                didDamage = true,
                canPassThrough = true,
                isFading = true,
            ),
        )
        assertTrue(shouldDestroyTrail(inPlay = false, wasRemoved = false, isExpired = false, didDamage = false))
        assertTrue(shouldDestroyTrail(inPlay = true, wasRemoved = true, isExpired = false, didDamage = false))
        assertTrue(shouldDestroyTrail(inPlay = true, wasRemoved = false, isExpired = true, didDamage = false))
    }

    @Test
    fun `超射程淡出期节点透明度随弹体亮度平滑衰减`() {
        assertEquals(1f, resolveTrailNodeAlpha(isFading = false, brightness = 0.25f), 1e-4f)
        assertEquals(0.42f, resolveTrailNodeAlpha(isFading = true, brightness = 0.42f), 1e-4f)
        assertEquals(0f, resolveTrailNodeAlpha(isFading = true, brightness = -0.1f), 1e-4f)
        assertEquals(1f, resolveTrailNodeAlpha(isFading = true, brightness = 1.5f), 1e-4f)
        assertEquals(0f, resolveTrailNodeAlpha(isFading = true, brightness = Float.NaN), 1e-4f)
    }

    @Test
    fun `淡出排空期仅在 idleReset 置 NaN 或超时后触发立即销毁`() {
        assertEquals(
            TrailDrainAction.PAUSE_AND_WAIT_IDLE_RESET,
            resolveTrailDrainAction(previousRecordX = 128f, drainElapsedSeconds = 0.05f, maxDrainWaitSeconds = 12f),
        )
        assertEquals(
            TrailDrainAction.PAUSE_AND_WAIT_IDLE_RESET,
            resolveTrailDrainAction(previousRecordX = 0f, drainElapsedSeconds = 11.99f, maxDrainWaitSeconds = 12f),
        )
        assertEquals(
            TrailDrainAction.DESTROY_IMMEDIATE,
            resolveTrailDrainAction(previousRecordX = Float.NaN, drainElapsedSeconds = 0.5f, maxDrainWaitSeconds = 12f),
        )
        assertEquals(
            TrailDrainAction.DESTROY_IMMEDIATE,
            resolveTrailDrainAction(previousRecordX = 128f, drainElapsedSeconds = 12f, maxDrainWaitSeconds = 12f),
        )
    }
}
