package cn.kasuminova.astd.campaign.bounty

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class StandardCoresTest {

    @Test
    fun `旗舰档位按难度档映射且 O 档仅 T5 以上旗舰`() {
        assertEquals(StandardCores.Tier.G, StandardCores.flagshipTier(1))
        assertEquals(StandardCores.Tier.B, StandardCores.flagshipTier(2))
        assertEquals(StandardCores.Tier.B, StandardCores.flagshipTier(3))
        assertEquals(StandardCores.Tier.A, StandardCores.flagshipTier(4))
        assertEquals(StandardCores.Tier.O, StandardCores.flagshipTier(5))
        assertEquals(StandardCores.Tier.O, StandardCores.flagshipTier(6))
    }

    @Test
    fun `核心配置方案随难度档分档且同种子确定`() {
        val allowed = mapOf(
            1 to setOf(StandardCores.Tier.G),
            2 to setOf(StandardCores.Tier.G),
            3 to setOf(StandardCores.Tier.G, StandardCores.Tier.B),
            4 to setOf(StandardCores.Tier.B, StandardCores.Tier.A),
            5 to setOf(StandardCores.Tier.B, StandardCores.Tier.A),
        )
        for ((tier, escortAllowed) in allowed) {
            val plan = StandardCores.planFleetCores(24, tier, 42L)
            assertEquals(24, plan.size)
            assertEquals(StandardCores.flagshipTier(tier).commodityId, plan[0], "T$tier 旗舰档位")
            for (id in plan.drop(1)) {
                val escort = StandardCores.byCommodity(id)
                assertTrue(escort in escortAllowed, "T$tier 僚舰档位 $escort 超出允许集 $escortAllowed")
                assertNotEquals(StandardCores.Tier.O, escort, "O 档仅旗舰使用")
            }
            assertEquals(plan, StandardCores.planFleetCores(24, tier, 42L), "T$tier 同种子方案应确定")
        }
        assertEquals(emptyList(), StandardCores.planFleetCores(0, 3, 42L))
    }

    @Test
    fun `可掉落核心判定排除 O 档与原版 Omega 核心`() {
        assertTrue(StandardCores.isCoreDroppable("alpha_core"))
        assertTrue(StandardCores.isCoreDroppable("astd_ai_core_a"))
        assertTrue(StandardCores.isCoreDroppable("sms_alpha_pseudocore"))
        assertFalse(StandardCores.isCoreDroppable("omega_core"))
        assertFalse(StandardCores.isCoreDroppable(StandardCores.Tier.O.commodityId))
    }
}
