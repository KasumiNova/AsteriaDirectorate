package cn.kasuminova.astd.impl.combat

import org.lwjgl.util.vector.Vector2f
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CombatGridQueryTest {

    @Test
    fun `平方距离判定包含碰撞半径边界并拒绝非有限或负半径`() {
        val center = Vector2f(0f, 0f)
        assertTrue(CombatGridQuery.isWithinRangeSq(center, Vector2f(100f, 0f), range = 80f, extraRadius = 20f))
        assertFalse(CombatGridQuery.isWithinRangeSq(center, Vector2f(100.1f, 0f), range = 80f, extraRadius = 20f))
        assertTrue(CombatGridQuery.isWithinRangeSq(center, Vector2f(80f, 0f), range = 80f, extraRadius = -10f))
        assertFalse(CombatGridQuery.isWithinRangeSq(center, Vector2f(0f, 0f), range = -1f, extraRadius = 0f))
        assertFalse(CombatGridQuery.isWithinRangeSq(center, Vector2f(0f, 0f), range = Float.NaN, extraRadius = 10f))
        assertFalse(CombatGridQuery.isWithinRangeSq(center, Vector2f(0f, 0f), range = Float.POSITIVE_INFINITY, extraRadius = 0f))
    }
}
