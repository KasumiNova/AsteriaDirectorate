package cn.kasuminova.astd.campaign.bounty

import cn.kasuminova.astd.campaign.bounty.core.BountyFitRules
import cn.kasuminova.astd.campaign.bounty.core.BountyOfficerSkills
import cn.kasuminova.astd.campaign.bounty.core.BountyPoolConfig
import cn.kasuminova.astd.combat.hullmods.HullmodIncompatibility
import com.fs.starfarer.api.combat.ShieldAPI
import com.fs.starfarer.api.combat.ShipAPI
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BountyFleetTuningTest {

    private val fitRules: BountyFitRules = BountyFitRulesImpl()

    @Test
    fun `独特舰与排除名单舰体不可作为护航位`() {
        assertTrue(BountyFleetTunerImpl.isEscortExcludedHull("astd_xc_001", astdUnique = true))
        assertTrue(BountyFleetTunerImpl.isEscortExcludedHull("astd_xc_104", astdUnique = false))
        assertFalse(BountyFleetTunerImpl.isEscortExcludedHull("astd_xc_101", astdUnique = false))
    }

    @Test
    fun `核心军官技能按统一优先级顺序取前 N 个且处理越界输入`() {
        val priority = BountyFleetTunerImpl.BOUNTY_OFFICER_SKILL_PRIORITY
        for (level in 1..priority.size) {
            assertEquals(priority.take(level), BountyFleetTunerImpl.bountyOfficerSkills(level))
        }
        assertEquals(emptyList(), BountyFleetTunerImpl.bountyOfficerSkills(0))
        assertEquals(emptyList(), BountyFleetTunerImpl.bountyOfficerSkills(-3))
        assertEquals(priority, BountyFleetTunerImpl.bountyOfficerSkills(priority.size + 10))
    }

    @Test
    fun `固有技能菀星战斗智能仅随 ASTD 制式核心置于首位并扣减通用技能槽`() {
        val table = listOf(
            "helmsmanship", "target_analysis", "impact_mitigation",
            "field_modulation", "gunnery_implants", "combat_endurance", "damage_control",
        )
        val astdResolved = BountyFleetTunerImpl.resolveCoreOfficerSkills(table, level = 6, astdCore = true)
        assertEquals(StandardCores.COMBAT_INTEL_SKILL_ID, astdResolved.first())
        assertEquals(6, astdResolved.size)

        val vanillaResolved = BountyFleetTunerImpl.resolveCoreOfficerSkills(table, level = 6, astdCore = false)
        assertTrue(StandardCores.COMBAT_INTEL_SKILL_ID !in vanillaResolved)
        assertEquals(BountyFleetTunerImpl.resolveOfficerSkills(table, 6), vanillaResolved)

        assertTrue(
            StandardCores.COMBAT_INTEL_SKILL_ID !in BountyFleetTunerImpl.planModuleCoreSkills(
                listOf("sms_shared_knowledge", "helmsmanship", "target_analysis"), table,
            ),
        )
    }

    @Test
    fun `变体技能表按全局优先级取舍且未登记变体回退默认优先级`() {
        val mixed = listOf("combat_endurance", "custom_skill_x", "helmsmanship", "custom_skill_y")
        assertEquals(
            listOf("helmsmanship", "combat_endurance"),
            BountyFleetTunerImpl.resolveOfficerSkills(mixed, 2),
        )
        val customs = listOf("custom_skill_a", "helmsmanship", "custom_skill_b")
        assertEquals(
            listOf("helmsmanship", "custom_skill_a"),
            BountyFleetTunerImpl.resolveOfficerSkills(customs, 2),
        )
        val table = listOf("combat_endurance", "helmsmanship", "point_defense")
        assertEquals(table, BountyFleetTunerImpl.resolveOfficerSkills(table, 3))
        assertEquals(table, BountyFleetTunerImpl.resolveOfficerSkills(table, 20))
        assertEquals(
            BountyFleetTunerImpl.bountyOfficerSkills(5),
            BountyFleetTunerImpl.resolveOfficerSkills(null, 5),
        )
    }

    @Test
    fun `预设组成迁移保留旗舰与配额内成员并裁掉配额外成员`() {
        val quotas = mapOf("astd_xc_101_Standard" to 1, "astd_xc_103_Standard" to 2)
        val members = listOf(
            true to "astd_xc_101_Standard",
            false to "astd_xc_103_Standard",
            false to "astd_xc_103_Standard",
            false to "astd_xc_103_Standard",
            false to "radiant_Standard",
            false to "astd_zw_101_Standard",
        )
        assertEquals(
            listOf(true, true, true, false, false, false),
            BountyFleetTunerImpl.planPresetRetention(members, quotas),
        )
        assertEquals(
            listOf(true, false, false),
            BountyFleetTunerImpl.planPresetRetention(
                listOf(true to "astd_xc_101_Standard", false to "astd_xc_101_Standard", false to "radiant_Standard"),
                emptyMap(),
            ),
        )
        assertEquals(
            emptyList(),
            BountyFleetTunerImpl.planPresetRetention(emptyList(), quotas),
        )
    }

    @Test
    fun `模组核心技能适配保留特殊技能并按变体技能表等量补齐去重`() {
        val alphaLike = listOf(
            "sms_shared_knowledge", "helmsmanship", "target_analysis", "impact_mitigation",
            "field_modulation", "gunnery_implants", "combat_endurance",
        )
        val table = BountyOfficerSkills.forVariant("astd_xc_002_Standard")!!
        val planned = BountyFleetTunerImpl.planModuleCoreSkills(alphaLike, table)
        assertEquals(alphaLike.size, planned.size)
        assertEquals(listOf("sms_shared_knowledge"), planned.take(1))
        planned.drop(1).forEach { assertTrue(it in table) }
        assertEquals(planned.distinct().size, planned.size)

        val shortTable = BountyFleetTunerImpl.planModuleCoreSkills(alphaLike, listOf("combat_endurance", "helmsmanship"))
        assertEquals(alphaLike.size, shortTable.size)
        assertEquals(listOf("sms_shared_knowledge", "combat_endurance", "helmsmanship"), shortTable.take(3))
        assertEquals(shortTable.distinct().size, shortTable.size)

        val allSpecial = listOf("sms_a", "sms_b")
        assertEquals(allSpecial, BountyFleetTunerImpl.planModuleCoreSkills(allSpecial, table))
    }

    @Test
    fun `SMod 适用性与相位实盾判定按船体特征过滤候选`() {
        assertTrue(fitRules.isPhaseShip(isPhaseHint = false, shieldType = ShieldAPI.ShieldType.PHASE))
        assertTrue(fitRules.isPhaseShip(isPhaseHint = true, shieldType = ShieldAPI.ShieldType.OMNI))
        assertFalse(fitRules.isPhaseShip(isPhaseHint = false, shieldType = ShieldAPI.ShieldType.OMNI))

        assertFalse(fitRules.hasRealShield(ShieldAPI.ShieldType.PHASE))
        assertFalse(fitRules.hasRealShield(ShieldAPI.ShieldType.NONE))
        assertTrue(fitRules.hasRealShield(ShieldAPI.ShieldType.OMNI))
        assertTrue(fitRules.hasRealShield(ShieldAPI.ShieldType.FRONT))

        assertTrue(fitRules.isSmodApplicable("adaptive_coils", phase = true, hasShield = false, missileCapable = false))
        assertFalse(fitRules.isSmodApplicable("adaptive_coils", phase = false, hasShield = true, missileCapable = true))
        assertTrue(fitRules.isSmodApplicable("hardenedshieldemitter", phase = false, hasShield = true, missileCapable = false))
        assertFalse(fitRules.isSmodApplicable("hardenedshieldemitter", phase = true, hasShield = false, missileCapable = true))
        assertTrue(fitRules.isSmodApplicable("magazines", phase = false, hasShield = true, missileCapable = true))
        assertFalse(fitRules.isSmodApplicable("magazines", phase = false, hasShield = true, missileCapable = false))
    }

    @Test
    fun `目标定位系互斥过滤阻止同类 SMod 重复安装`() {
        val targetingCandidates = BountyFitRules.SMOD_PRIORITY.filter { it in HullmodIncompatibility.TARGETING_FAMILY }
        assertTrue(targetingCandidates.isNotEmpty())
        targetingCandidates.forEach { id ->
            HullmodIncompatibility.TARGETING_FAMILY.filter { it != id }.forEach { present ->
                assertTrue(id in HullmodIncompatibility.forbiddenCandidates(listOf(present)))
            }
        }
    }

    @Test
    fun `OP 回收方案从存量较多侧交替拆除且不超预算`() {
        assertEquals(2 to 2, fitRules.planOpReclaim(caps = 5, vents = 5, opPerUnit = 1, neededOp = 4, budget = 14))
        assertEquals(1 to 0, fitRules.planOpReclaim(caps = 2, vents = 2, opPerUnit = 1, neededOp = 1, budget = 14))
        assertEquals(3 to 0, fitRules.planOpReclaim(caps = 20, vents = 2, opPerUnit = 1, neededOp = 3, budget = 14))
        assertEquals(1 to 1, fitRules.planOpReclaim(caps = 5, vents = 5, opPerUnit = 4, neededOp = 8, budget = 14))
        assertEquals(2 to 1, fitRules.planOpReclaim(caps = 5, vents = 5, opPerUnit = 2, neededOp = 6, budget = 14))
        val (caps, vents) = fitRules.planOpReclaim(caps = 10, vents = 10, opPerUnit = 4, neededOp = 99, budget = 14)
        assertTrue((caps + vents) * 4 <= 14)
        assertEquals(12, (caps + vents) * 4)
        assertEquals(1 to 0, fitRules.planOpReclaim(caps = 1, vents = 0, opPerUnit = 1, neededOp = 99, budget = 14))
        assertEquals(0 to 0, fitRules.planOpReclaim(caps = 5, vents = 5, opPerUnit = 1, neededOp = 0, budget = 14))
        assertEquals(0 to 0, fitRules.planOpReclaim(caps = 5, vents = 5, opPerUnit = 4, neededOp = 4, budget = 3))
    }

    @Test
    fun `SMod 候选与已装 SHU 冲突时按互斥表阻断`() {
        assertTrue(fitRules.isSmodBlockedByShu("hardenedshieldemitter", BountyFitRules.SHU_PLASMA_DYNAMO))
        assertFalse(fitRules.isSmodBlockedByShu("heavyarmor", BountyFitRules.SHU_PLASMA_DYNAMO))
        assertFalse(fitRules.isSmodBlockedByShu("hardenedshieldemitter", null))
        assertTrue(fitRules.isSmodBlockedByShu("fluxbreakers", BountyFitRules.SHU_HYPERSHUNT))
        assertFalse(fitRules.isSmodBlockedByShu("hardenedshieldemitter", BountyFitRules.SHU_HYPERSHUNT))
    }

    @Test
    fun `SHU 候选按舰级与航母特征过滤并调整权重`() {
        val capital = fitRules.shuCandidates(ShipAPI.HullSize.CAPITAL_SHIP, carrier = false)
        val frigate = fitRules.shuCandidates(ShipAPI.HullSize.FRIGATE, carrier = false)
        assertTrue(capital.any { it.first == BountyFitRules.SHU_HYPERSHUNT })
        assertTrue(frigate.none { it.first == BountyFitRules.SHU_HYPERSHUNT })
        assertTrue(fitRules.shuCandidates(ShipAPI.HullSize.CRUISER, carrier = true).any { it.first == BountyFitRules.SHU_DRONE_REPLICATOR })
        assertTrue(capital.none { it.first == BountyFitRules.SHU_DRONE_REPLICATOR })
        val destroyerWeight = fitRules.shuCandidates(ShipAPI.HullSize.DESTROYER, carrier = false)
            .first { it.first == BountyFitRules.SHU_DEALMAKER }.second
        val cruiserWeight = fitRules.shuCandidates(ShipAPI.HullSize.CRUISER, carrier = false)
            .first { it.first == BountyFitRules.SHU_DEALMAKER }.second
        assertTrue(destroyerWeight > cruiserWeight)
    }

    @Test
    fun `唯一舰装舰核心表旗舰 O 档且僚舰可打捞`() {
        BountyPoolConfig.UNIQUE_FLAGSHIP_BOUNTIES.forEach { key ->
            val plan = BountyFleetTunerImpl.planBountyCores(key, 20, 42L)
            assertEquals(20, plan.size)
            assertEquals(StandardCores.Tier.O.commodityId, plan[0])
        }
        val plan = BountyFleetTunerImpl.planBountyCores("astd_bounty_xc_001", 20, 42L)
        val droppableIds = StandardCores.Tier.entries.filter { it.droppable }.map { it.commodityId }.toSet()
        assertTrue(plan.drop(1).all { it in droppableIds })
        assertEquals(plan, BountyFleetTunerImpl.planBountyCores("astd_bounty_xc_001", 20, 42L))
    }

    @Test
    fun `rogue 装舰核心表旗舰固定 Alpha 且僚舰出自核心池`() {
        val pool = BountyPoolConfig.ROGUE_ESCORT_CORE_POOL
        val plan = BountyFleetTunerImpl.planRogueCores(20, pool, Random(42L))
        assertEquals(20, plan.size)
        assertEquals(BountyPoolConfig.ROGUE_FLAGSHIP_CORE, plan[0])
        val poolIds = pool.map { it.first }.toSet()
        assertTrue(plan.drop(1).all { it in poolIds })
        assertEquals(emptyList(), BountyFleetTunerImpl.planRogueCores(20, emptyList(), Random(1L)))
        assertEquals(emptyList(), BountyFleetTunerImpl.planRogueCores(0, pool, Random(1L)))
        assertEquals(plan, BountyFleetTunerImpl.planRogueCores(20, pool, Random(42L)))
    }

    @Test
    fun `核心打捞保底至少一枚且排除不可掉落核心`() {
        assertTrue(StandardCores.isCoreDroppable("alpha_core"))
        assertTrue(StandardCores.isCoreDroppable("sms_alpha_pseudocore"))
        assertFalse(StandardCores.isCoreDroppable("omega_core"))
        assertFalse(StandardCores.isCoreDroppable(StandardCores.Tier.O.commodityId))

        val installed = listOf(
            "alpha_core", "astd_ai_core_b", "sms_gamma_pseudocore", "omega_core",
        )
        for (seed in 0L until 64L) {
            val loot = StandardCores.rollCoreLoot(installed, seed)
            assertTrue("omega_core" !in loot.keys)
            assertEquals("alpha_core", loot.keys.first())
            assertTrue(loot.keys.all { it in installed })
            assertTrue(loot.values.sum() >= 1)
        }
    }
}
