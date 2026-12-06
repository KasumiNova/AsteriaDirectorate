package cn.kasuminova.astd.combat.hullmods.base

import cn.kasuminova.astd.impl.combat.DualModeSettingsImpl
import com.fs.starfarer.api.campaign.CampaignFleetAPI
import com.fs.starfarer.api.campaign.CargoAPI
import com.fs.starfarer.api.campaign.FleetDataAPI
import com.fs.starfarer.api.campaign.rules.MemoryAPI
import com.fs.starfarer.api.characters.PersonAPI
import com.fs.starfarer.api.combat.MutableShipStatsAPI
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.ShipHullSpecAPI
import com.fs.starfarer.api.combat.ShipVariantAPI
import com.fs.starfarer.api.fleet.FleetMemberAPI
import org.mockito.ArgumentMatchers.anyBoolean
import org.mockito.ArgumentMatchers.anyFloat
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentMatchers.nullable
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ASTDGenericDualModeTest {

    @Test
    fun `generic fallback resolves for unregistered astd hulls only`() {
        assertSame(
            GENERIC_DUAL_MODE_CONFIG,
            ASTDDualModeRegistry.genericConfigFor("astd_xc_101"),
            "未注册的 ASTD 舰应兜底到通用双模式配置",
        )
        assertSame(
            GENERIC_DUAL_MODE_CONFIG,
            ASTDDualModeRegistry.genericConfigFor("astd_zw_102"),
            "未注册的 ASTD 舰（其它设计系）同样兜底",
        )
        assertNull(ASTDDualModeRegistry.genericConfigFor("wolf"), "非 ASTD 舰不得兜底")
        assertNull(ASTDDualModeRegistry.genericConfigFor(null), "空 hullId 不得兜底")
    }

    @Test
    fun `generic config switcher removal toggles crewed and automated`() {
        val variant = FakeGenericVariant()
        variant.addPermaMod(ASTDDualModeGenericIds.MODE_CREWED)
        variant.addPermaMod(ASTDDualModeGenericIds.NEXT_CREWED)
        variant.addMod(GENERIC_DUAL_MODE_CONFIG.switcherId)
        assertFalse(variant.hasASTDDualModeAutomated(GENERIC_DUAL_MODE_CONFIG), "前置：应处于载人模式")

        variant.removeMod(GENERIC_DUAL_MODE_CONFIG.switcherId)
        variant.activateDualMode(GENERIC_DUAL_MODE_CONFIG, GENERIC_DUAL_MODE_CONFIG.automatedModeId, null)
        variant.addMod(GENERIC_DUAL_MODE_CONFIG.switcherId)
        assertTrue(variant.hasASTDDualModeAutomated(GENERIC_DUAL_MODE_CONFIG), "拆即切后应翻转到无人模式")
        assertTrue(variant.permaMods.contains("automated"), "无人模式应同步原版 automated 船插")
        assertTrue(
            variant.permaMods.contains(ASTDDualModeGenericIds.NEXT_AUTOMATED),
            "无人模式应设同向 next marker",
        )
        assertTrue(variant.hasHullMod(GENERIC_DUAL_MODE_CONFIG.switcherId), "拆即切后切换器应被加回（常驻）")

        variant.removeMod(GENERIC_DUAL_MODE_CONFIG.switcherId)
        variant.activateDualMode(GENERIC_DUAL_MODE_CONFIG, GENERIC_DUAL_MODE_CONFIG.crewedModeId, null)
        variant.addMod(GENERIC_DUAL_MODE_CONFIG.switcherId)
        assertFalse(variant.hasASTDDualModeAutomated(GENERIC_DUAL_MODE_CONFIG), "再次拆即切应翻转回载人模式")
        assertFalse(variant.permaMods.contains("automated"), "载人模式应移除原版 automated 船插")
        assertTrue(
            variant.permaMods.contains(ASTDDualModeGenericIds.NEXT_CREWED),
            "载人模式应设同向 next marker",
        )
    }

    @Test
    fun `missing switcher is auto-installed and bootstraps to crewed mode`() {
        val variant = FakeGenericVariant(astdHullSpec())
        assertTrue(
            variant.ensureDualModeSwitcherPresent(GENERIC_DUAL_MODE_CONFIG),
            "缺切换器且无模式状态：应执行补装",
        )
        assertTrue(variant.hasHullMod(GENERIC_DUAL_MODE_CONFIG.switcherId), "补装后切换器应在场")
        assertTrue(
            variant.permaMods.contains(ASTDDualModeGenericIds.MODE_CREWED),
            "补装后应自举到缺省载人模式",
        )
        assertTrue(
            variant.permaMods.contains(ASTDDualModeGenericIds.NEXT_CREWED),
            "载人模式应设同向 next marker",
        )
        assertFalse(variant.hasASTDDualModeAutomated(GENERIC_DUAL_MODE_CONFIG), "补装不得误入无人模式")
    }

    @Test
    fun `switcher bootstrap is no-op when switcher already present`() {
        val variant = FakeGenericVariant(astdHullSpec())
        variant.addMod(GENERIC_DUAL_MODE_CONFIG.switcherId)
        assertFalse(
            variant.ensureDualModeSwitcherPresent(GENERIC_DUAL_MODE_CONFIG),
            "切换器在场时不应补装",
        )
        assertTrue(variant.permaMods.isEmpty(), "切换器在场时不得触碰模式状态（自举归切换器 hullmod）")
    }

    @Test
    fun `switcher bootstrap does not preempt remove-to-switch flip`() {
        val variant = FakeGenericVariant(astdHullSpec())
        variant.addPermaMod(ASTDDualModeGenericIds.MODE_CREWED)
        variant.addPermaMod(ASTDDualModeGenericIds.NEXT_CREWED)
        assertFalse(
            variant.ensureDualModeSwitcherPresent(GENERIC_DUAL_MODE_CONFIG),
            "拆即切在途（有模式状态、缺切换器）不得补装",
        )
        assertFalse(
            variant.hasHullMod(GENERIC_DUAL_MODE_CONFIG.switcherId),
            "抢先补装会使 mode hullmod 的翻转永不触发",
        )
        assertFalse(variant.hasASTDDualModeAutomated(GENERIC_DUAL_MODE_CONFIG), "模式状态不得被改动")
    }

    @Test
    fun `switcher bootstrap stays stable across later hullmod applications`() {
        val variant = FakeGenericVariant(astdHullSpec())
        val stats = statsOf(variant)
        assertTrue(variant.ensureDualModeSwitcherPresent(GENERIC_DUAL_MODE_CONFIG))

        ASTDDualModeSwitcherHullMod().applyEffectsBeforeShipCreation(
            ShipAPI.HullSize.CRUISER, stats, GENERIC_DUAL_MODE_CONFIG.switcherId,
        )
        ASTDCrewedModeHullMod().applyEffectsBeforeShipCreation(
            ShipAPI.HullSize.CRUISER, stats, GENERIC_DUAL_MODE_CONFIG.crewedModeId,
        )
        assertFalse(variant.hasASTDDualModeAutomated(GENERIC_DUAL_MODE_CONFIG), "稳定态不得被翻转为无人模式")
        assertTrue(
            variant.permaMods.contains(ASTDDualModeGenericIds.MODE_CREWED),
            "稳定态应保持载人模式",
        )
        assertTrue(variant.hasHullMod(GENERIC_DUAL_MODE_CONFIG.switcherId), "切换器应常驻")
    }

    @Test
    fun `remove-to-switch flip completes after bootstrap stays out of the way`() {
        val variant = FakeGenericVariant(astdHullSpec())
        val stats = statsOf(variant)
        variant.addMod(GENERIC_DUAL_MODE_CONFIG.switcherId)
        variant.addPermaMod(ASTDDualModeGenericIds.MODE_CREWED)
        variant.addPermaMod(ASTDDualModeGenericIds.NEXT_CREWED)
        variant.removeMod(GENERIC_DUAL_MODE_CONFIG.switcherId)

        assertFalse(
            variant.ensureDualModeSwitcherPresent(GENERIC_DUAL_MODE_CONFIG),
            "拆即切在途不得补装",
        )

        ASTDCrewedModeHullMod().applyEffectsBeforeShipCreation(
            ShipAPI.HullSize.CRUISER, stats, GENERIC_DUAL_MODE_CONFIG.crewedModeId,
        )
        assertTrue(variant.hasASTDDualModeAutomated(GENERIC_DUAL_MODE_CONFIG), "拆即切应翻转到无人模式")
        assertTrue(variant.permaMods.contains("automated"), "无人模式应同步原版 automated 船插")
        assertTrue(
            variant.hasHullMod(GENERIC_DUAL_MODE_CONFIG.switcherId),
            "翻转后切换器应被加回（常驻）",
        )
    }

    @AfterTest
    fun clearExemptOverride() {
        DualModeSettingsImpl.installExemptForTests(null)
        ASTDDualModeMirror.clear()
    }

    @Test
    fun `crewed mirror returns the installed core to player cargo exactly once`() {
        val config = GENERIC_DUAL_MODE_CONFIG
        for (initialMode in listOf(config.automatedModeId, config.crewedModeId)) {
            val ship = PlayerShip(initialMode, "beta_core")
            ASTDDualModeMirror.record(ship.member, config.crewedModeId)
            ASTDDualModeMirror.drain()
            assertTrue(ship.member.variant.hasHullMod(config.crewedModeId))
            assertTrue(ship.member.captain.isDefault)
            assertEquals(mapOf("beta_core" to 1f), ship.cargo)

            ASTDDualModeMirror.drain()
            val human = mock(PersonAPI::class.java)
            ship.member.captain = human
            ASTDDualModeMirror.record(ship.member, config.crewedModeId)
            ASTDDualModeMirror.drain()
            assertSame(human, ship.member.captain)
            assertEquals(mapOf("beta_core" to 1f), ship.cargo)
        }
    }

    @Test
    fun `already automated ship dismisses its human captain without returning a core`() {
        val automated = GENERIC_DUAL_MODE_CONFIG.automatedModeId
        val ship = PlayerShip(automated, null)

        ASTDDualModeMirror.record(ship.member, automated)
        ASTDDualModeMirror.drain()
        assertTrue(ship.member.captain.isDefault)
        assertTrue(ship.cargo.isEmpty())
    }

    @Test
    fun `autofit crewed preview preserves the real automated ship and its core`() {
        val config = GENERIC_DUAL_MODE_CONFIG
        val ship = PlayerShip(config.automatedModeId, "gamma_core")
        val captain = ship.member.captain
        val variant = ship.member.variant
        val stats = statsOf(variant)
        `when`(stats.fleetMember).thenReturn(ship.member)

        ASTDDualModeMirror.beginAutofitSuppression()
        try {
            variant.activateDualMode(config, config.crewedModeId, stats)
            assertTrue(variant.hasHullMod(config.crewedModeId))
            assertSame(captain, ship.member.captain)
            assertTrue(ship.cargo.isEmpty())
            variant.activateDualMode(config, config.automatedModeId, stats)
        } finally {
            ASTDDualModeMirror.endAutofitSuppression()
        }
        ASTDDualModeMirror.drain()
        assertTrue(variant.hasHullMod(config.automatedModeId))
        assertSame(captain, ship.member.captain)
        assertTrue(ship.cargo.isEmpty())
    }

    @Test
    fun `preview flip records pending mirror for real member`() {
        val clone = FakeGenericVariant(astdHullSpec())
        clone.addPermaMod(ASTDDualModeGenericIds.MODE_CREWED)
        clone.addPermaMod(ASTDDualModeGenericIds.NEXT_CREWED)
        val realVariant = FakeGenericVariant(astdHullSpec())
        val member = mock(FleetMemberAPI::class.java)
        `when`(member.variant).thenReturn(realVariant)
        val stats = statsOf(clone)
        `when`(stats.fleetMember).thenReturn(member)

        ASTDCrewedModeHullMod().applyEffectsBeforeShipCreation(
            ShipAPI.HullSize.CRUISER, stats, GENERIC_DUAL_MODE_CONFIG.crewedModeId,
        )
        assertTrue(clone.hasASTDDualModeAutomated(GENERIC_DUAL_MODE_CONFIG), "前置：克隆应翻转到无人模式")
        assertTrue(
            ASTDDualModeMirror.isPending(member),
            "预览路径翻转后应登记待镜像（否则军官选择界面读真实 variant 停留在旧模式）",
        )
    }

    @Test
    fun `flip inside autofit suppression window is not mirrored`() {
        val clone = FakeGenericVariant(astdHullSpec())
        clone.addPermaMod(ASTDDualModeGenericIds.MODE_CREWED)
        clone.addPermaMod(ASTDDualModeGenericIds.NEXT_CREWED)
        val realVariant = FakeGenericVariant(astdHullSpec())
        val member = mock(FleetMemberAPI::class.java)
        `when`(member.variant).thenReturn(realVariant)
        val stats = statsOf(clone)
        `when`(stats.fleetMember).thenReturn(member)

        ASTDDualModeMirror.beginAutofitSuppression()
        try {
            ASTDCrewedModeHullMod().applyEffectsBeforeShipCreation(
                ShipAPI.HullSize.CRUISER, stats, GENERIC_DUAL_MODE_CONFIG.crewedModeId,
            )
        } finally {
            ASTDDualModeMirror.endAutofitSuppression()
        }
        assertTrue(clone.hasASTDDualModeAutomated(GENERIC_DUAL_MODE_CONFIG), "前置：克隆仍应正常翻转")
        assertFalse(
            ASTDDualModeMirror.isPending(member),
            "自动装配抑制窗口内的翻转不得登记镜像（预览不得污染真实 variant）",
        )
    }

    @Test
    fun `automated mode carries no_auto_penalty tag when exemption enabled`() {
        val variant = FakeGenericVariant()
        variant.activateDualMode(GENERIC_DUAL_MODE_CONFIG, GENERIC_DUAL_MODE_CONFIG.automatedModeId, null)
        assertTrue(
            variant.hasTag(NO_AUTO_PENALTY_TAG),
            "无人模式且免自动化点数选项默认开启：应挂 no_auto_penalty 标签",
        )
    }

    @Test
    fun `crewed mode never carries no_auto_penalty tag`() {
        val variant = FakeGenericVariant()
        variant.activateDualMode(GENERIC_DUAL_MODE_CONFIG, GENERIC_DUAL_MODE_CONFIG.automatedModeId, null)
        variant.activateDualMode(GENERIC_DUAL_MODE_CONFIG, GENERIC_DUAL_MODE_CONFIG.crewedModeId, null)
        assertFalse(variant.hasTag(NO_AUTO_PENALTY_TAG), "载人模式应移除 no_auto_penalty 标签")
    }

    @Test
    fun `syncDualModeAutoPenaltyTag converges tag when exemption toggled`() {
        val variant = FakeGenericVariant()
        variant.activateDualMode(GENERIC_DUAL_MODE_CONFIG, GENERIC_DUAL_MODE_CONFIG.automatedModeId, null)
        assertTrue(variant.hasTag(NO_AUTO_PENALTY_TAG), "前置：无人模式默认挂标签")

        DualModeSettingsImpl.installExemptForTests(false)
        variant.syncDualModeAutoPenaltyTag(GENERIC_DUAL_MODE_CONFIG)
        assertFalse(variant.hasTag(NO_AUTO_PENALTY_TAG), "选项关闭后应在 stats 刷新收敛为无标签")

        DualModeSettingsImpl.installExemptForTests(true)
        variant.syncDualModeAutoPenaltyTag(GENERIC_DUAL_MODE_CONFIG)
        variant.syncDualModeAutoPenaltyTag(GENERIC_DUAL_MODE_CONFIG)
        assertTrue(variant.hasTag(NO_AUTO_PENALTY_TAG), "选项重新开启后应在 stats 刷新收敛回有标签")
    }

    @Test
    fun `switching player flagship to automated transfers player to fallback crewed ship`() {
        val config = GENERIC_DUAL_MODE_CONFIG
        val player = fakePerson(isPlayer = true)
        val officer = fakePerson()
        val harness = PlayerFleetHarness()
        val flagship = harness.addDualModeShip("ship_flagship", config.crewedModeId, captain = player, flagship = true)
        val occupiedCrewed = harness.addPlainShip("ship_occupied", captain = officer)
        val emptyCrewed = harness.addPlainShip("ship_empty", captain = null)

        assertNull(resolveDualModeSwitchBlockReason(flagship.member, targetAutomated = true))
        ASTDDualModeMirror.record(flagship.member, config.automatedModeId)
        ASTDDualModeMirror.drain()

        assertTrue(flagship.variant.hasASTDDualModeAutomated(config), "存在可移交旗舰时应允许切换为无人模式")
        assertFalse(flagship.isFlagship, "切为无人模式后原舰必须解除旗舰标记")
        assertTrue(flagship.member.captain.isDefault, "切为无人模式后玩家舰长必须从原舰移除")
        assertSame(emptyCrewed.member, harness.flagship, "应优先将旗舰移交给无军官的载人舰船")
        assertTrue(emptyCrewed.isFlagship, "接替舰应成为新旗舰")
        assertSame(player, emptyCrewed.member.captain, "玩家舰长应移交至接替舰")
        assertSame(officer, occupiedCrewed.member.captain, "未选中的有人舰原军官不应受影响")
    }

    @Test
    fun `switching player flagship falls back to occupied removable officer ship when no empty crewed ship exists`() {
        val config = GENERIC_DUAL_MODE_CONFIG
        val player = fakePerson(isPlayer = true)
        val officer = fakePerson()
        val harness = PlayerFleetHarness()
        val flagship = harness.addDualModeShip("ship_flagship", config.crewedModeId, captain = player, flagship = true)
        val occupiedCrewed = harness.addPlainShip("ship_occupied", captain = officer)

        ASTDDualModeMirror.record(flagship.member, config.automatedModeId)
        ASTDDualModeMirror.drain()

        assertTrue(flagship.variant.hasASTDDualModeAutomated(config))
        assertFalse(flagship.isFlagship)
        assertTrue(flagship.member.captain.isDefault)
        assertSame(occupiedCrewed.member, harness.flagship)
        assertSame(player, occupiedCrewed.member.captain)
    }

    @Test
    fun `sole player flagship is blocked from switching to automated across all entry points`() {
        val config = GENERIC_DUAL_MODE_CONFIG
        val player = fakePerson(isPlayer = true)
        val harness = PlayerFleetHarness()
        val soleShip = harness.addDualModeShip("ship_sole", config.crewedModeId, captain = player, flagship = true)
        // 其余自动船与封存船均不得作为玩家接替旗舰。
        harness.addDualModeShip("ship_auto_other", config.automatedModeId, captain = null)
        harness.addPlainShip("ship_mothballed", captain = null, mothballed = true)

        assertEquals(
            DualModeSwitchBlockReason.NO_FALLBACK_FLAGSHIP_FOR_PLAYER,
            resolveDualModeSwitchBlockReason(soleShip.member, targetAutomated = true),
        )

        // 改装界面船插移除拦截。
        val refitShip = mock(ShipAPI::class.java)
        `when`(refitShip.variant).thenReturn(soleShip.variant)
        `when`(refitShip.hullSpec).thenReturn(soleShip.variant.hullSpec)
        `when`(refitShip.fleetMember).thenReturn(soleShip.member)
        assertFalse(
            ASTDDualModeSwitcherHullMod().canBeAddedOrRemovedNow(refitShip, null, null),
            "唯一玩家旗舰应禁止拆下模式切换器",
        )

        // 拆即切钩子拦截。
        soleShip.variant.removeMod(config.switcherId)
        val stats = statsOf(soleShip.variant)
        `when`(stats.fleetMember).thenReturn(soleShip.member)
        ASTDCrewedModeHullMod().applyEffectsBeforeShipCreation(ShipAPI.HullSize.CRUISER, stats, config.crewedModeId)
        assertFalse(soleShip.variant.hasASTDDualModeAutomated(config), "唯一玩家旗舰不得被翻转为无人模式")
        assertTrue(soleShip.variant.hasHullMod(config.switcherId), "阻止切换后切换器应保留在场")
        assertFalse(ASTDDualModeMirror.isPending(soleShip.member), "被阻止时不得登记镜像")

        // 异步镜像回写拦截。
        ASTDDualModeMirror.record(soleShip.member, config.automatedModeId)
        ASTDDualModeMirror.drain()
        assertFalse(soleShip.variant.hasASTDDualModeAutomated(config))
        assertTrue(soleShip.isFlagship)
        assertSame(player, soleShip.member.captain)
    }

    @Test
    fun `integrated unremovable ai core blocks switching to crewed until core is removed`() {
        val config = GENERIC_DUAL_MODE_CONFIG
        val integratedCore = fakePerson(aiCoreId = "alpha_core", unremovable = true)
        val harness = PlayerFleetHarness()
        val autoShip = harness.addDualModeShip("ship_auto", config.automatedModeId, captain = integratedCore)

        assertEquals(
            DualModeSwitchBlockReason.INTEGRATED_AI_CORE_LOCKED,
            resolveDualModeSwitchBlockReason(autoShip.member, targetAutomated = false),
        )

        val refitShip = mock(ShipAPI::class.java)
        `when`(refitShip.variant).thenReturn(autoShip.variant)
        `when`(refitShip.hullSpec).thenReturn(autoShip.variant.hullSpec)
        `when`(refitShip.fleetMember).thenReturn(autoShip.member)
        assertFalse(
            ASTDDualModeSwitcherHullMod().canBeAddedOrRemovedNow(refitShip, null, null),
            "完全集成 AI 核心的无人舰应禁止拆下模式切换器",
        )

        // 拆即切钩子与镜像回写均不得切换或卸下核心。
        autoShip.variant.removeMod(config.switcherId)
        val stats = statsOf(autoShip.variant)
        `when`(stats.fleetMember).thenReturn(autoShip.member)
        ASTDAutomatedModeHullMod().applyEffectsBeforeShipCreation(ShipAPI.HullSize.CRUISER, stats, config.automatedModeId)
        assertTrue(autoShip.variant.hasASTDDualModeAutomated(config), "完全集成核心未卸下时不得切回载人模式")
        assertTrue(autoShip.variant.hasHullMod(config.switcherId))

        ASTDDualModeMirror.record(autoShip.member, config.crewedModeId)
        ASTDDualModeMirror.drain()
        assertTrue(autoShip.variant.hasASTDDualModeAutomated(config))
        assertSame(integratedCore, autoShip.member.captain, "完全集成 AI 核心不得被卸下")
        assertTrue(harness.cargo.isEmpty(), "完全集成 AI 核心不得被退回货舱")

        // 外部手段卸下该核心后，恢复允许切回载人模式。
        autoShip.member.captain = null
        assertNull(resolveDualModeSwitchBlockReason(autoShip.member, targetAutomated = false))
        assertTrue(ASTDDualModeSwitcherHullMod().canBeAddedOrRemovedNow(refitShip, null, null))
        ASTDDualModeMirror.record(autoShip.member, config.crewedModeId)
        ASTDDualModeMirror.drain()
        assertFalse(autoShip.variant.hasASTDDualModeAutomated(config), "卸下完全集成核心后应恢复允许切回载人模式")
    }
}

private fun fakePerson(
    isDefault: Boolean = false,
    isPlayer: Boolean = false,
    aiCoreId: String? = null,
    unremovable: Boolean = false,
): PersonAPI {
    val person = mock(PersonAPI::class.java)
    val memory = mock(MemoryAPI::class.java)
    `when`(memory.`is`("\$captain_unremovable", true)).thenReturn(unremovable)
    `when`(person.memoryWithoutUpdate).thenReturn(memory)
    `when`(person.isDefault).thenReturn(isDefault)
    `when`(person.isPlayer).thenReturn(isPlayer)
    `when`(person.aiCoreId).thenReturn(aiCoreId)
    return person
}

private class FakeFleetShip(
    val id: String,
    val member: FleetMemberAPI,
    val variant: FakeGenericVariant,
    initialCaptain: PersonAPI?,
    initialFlagship: Boolean,
) {
    val defaultCaptain: PersonAPI = fakePerson(isDefault = true)
    var captain: PersonAPI = initialCaptain ?: defaultCaptain
    var isFlagship: Boolean = initialFlagship
}

private class PlayerFleetHarness {
    val fleet: CampaignFleetAPI = mock(CampaignFleetAPI::class.java)
    val fleetData: FleetDataAPI = mock(FleetDataAPI::class.java)
    val cargoApi: CargoAPI = mock(CargoAPI::class.java)
    val cargo = mutableMapOf<String, Float>()
    val ships = mutableListOf<FakeFleetShip>()
    var flagship: FleetMemberAPI? = null

    init {
        `when`(fleet.isPlayerFleet).thenReturn(true)
        `when`(fleet.fleetData).thenReturn(fleetData)
        `when`(fleet.cargo).thenReturn(cargoApi)
        `when`(fleetData.fleet).thenReturn(fleet)
        `when`(fleetData.membersListCopy).thenAnswer { ships.map { it.member } }
        doAnswer { inv ->
            val target = inv.getArgument<FleetMemberAPI?>(0)
            flagship = target
            ships.forEach { it.isFlagship = (it.member === target) }
            null
        }.`when`(fleetData).setFlagship(nullable(FleetMemberAPI::class.java))
        doAnswer {
            cargo.merge(it.getArgument(0), it.getArgument(1), Float::plus)
            null
        }.`when`(cargoApi).addCommodity(anyString(), anyFloat())
    }

    fun addDualModeShip(
        id: String,
        modeId: String,
        captain: PersonAPI? = null,
        flagship: Boolean = false,
    ): FakeFleetShip {
        val variant = FakeGenericVariant(astdHullSpec("astd_test_$id"))
        variant.addMod(GENERIC_DUAL_MODE_CONFIG.switcherId)
        variant.activateDualMode(GENERIC_DUAL_MODE_CONFIG, modeId)
        return registerShip(id, variant, captain, flagship, mothballed = false)
    }

    fun addPlainShip(
        id: String,
        captain: PersonAPI? = null,
        flagship: Boolean = false,
        mothballed: Boolean = false,
    ): FakeFleetShip {
        val variant = FakeGenericVariant(astdHullSpec("wolf_$id"))
        return registerShip(id, variant, captain, flagship, mothballed)
    }

    private fun registerShip(
        id: String,
        variant: FakeGenericVariant,
        captain: PersonAPI?,
        isFlagship: Boolean,
        mothballed: Boolean,
    ): FakeFleetShip {
        val member = mock(FleetMemberAPI::class.java)
        val ship = FakeFleetShip(id, member, variant, captain, isFlagship)
        `when`(member.id).thenReturn(id)
        `when`(member.variant).thenReturn(variant)
        `when`(member.fleetData).thenReturn(fleetData)
        `when`(member.isFighterWing).thenReturn(false)
        `when`(member.isMothballed).thenReturn(mothballed)
        `when`(member.captain).thenAnswer { ship.captain }
        `when`(member.isFlagship).thenAnswer { ship.isFlagship }
        doAnswer { inv ->
            ship.captain = inv.getArgument<PersonAPI?>(0) ?: ship.defaultCaptain
            null
        }.`when`(member).setCaptain(nullable(PersonAPI::class.java))
        doAnswer { inv ->
            ship.isFlagship = inv.getArgument(0)
            null
        }.`when`(member).setFlagship(anyBoolean())
        ships += ship
        if (isFlagship) {
            this.flagship = member
        }
        return ship
    }
}

private class PlayerShip(modeId: String, coreId: String?) {
    val member: FleetMemberAPI = mock(FleetMemberAPI::class.java, RETURNS_DEEP_STUBS)
    val cargo = mutableMapOf<String, Float>()

    init {
        val variant = FakeGenericVariant(astdHullSpec("astd_mirror_test"))
        variant.activateDualMode(GENERIC_DUAL_MODE_CONFIG, modeId)
        `when`(member.variant).thenReturn(variant)
        val officer = mock(PersonAPI::class.java)
        `when`(officer.aiCoreId).thenReturn(coreId)
        val defaultCaptain = mock(PersonAPI::class.java)
        `when`(defaultCaptain.isDefault).thenReturn(true)
        var captain: PersonAPI = officer
        `when`(member.captain).thenAnswer { captain }
        doAnswer {
            captain = it.getArgument<PersonAPI?>(0) ?: defaultCaptain
            null
        }.`when`(member).setCaptain(nullable(PersonAPI::class.java))

        val fleet = member.fleetData.fleet
        `when`(fleet.isPlayerFleet).thenReturn(true)
        val fleetCargo = fleet.cargo
        doAnswer {
            cargo.merge(it.getArgument(0), it.getArgument(1), Float::plus)
            null
        }.`when`(fleetCargo).addCommodity(anyString(), anyFloat())
    }
}

private fun astdHullSpec(hullId: String = "astd_zw_001"): ShipHullSpecAPI {
    val spec = mock(ShipHullSpecAPI::class.java)
    `when`(spec.hullId).thenReturn(hullId)
    return spec
}

private fun statsOf(variant: ShipVariantAPI): MutableShipStatsAPI {
    val stats = mock(MutableShipStatsAPI::class.java)
    `when`(stats.variant).thenReturn(variant)
    return stats
}

private class FakeGenericVariant(
    private val hullSpec: ShipHullSpecAPI? = null,
) : ShipVariantAPI {

    private val perma = linkedSetOf<String>()
    private val mods = linkedSetOf<String>()
    private val tags = linkedSetOf<String>()

    override fun getHullSpec(): ShipHullSpecAPI? = hullSpec
    override fun getPermaMods(): MutableSet<String> = perma
    override fun addPermaMod(id: String) {
        perma.add(id)
    }

    override fun addPermaMod(id: String, p1: Boolean) {
        perma.add(id)
    }

    override fun removePermaMod(id: String) {
        perma.remove(id)
    }

    override fun clearPermaMods() {
        perma.clear()
    }

    override fun addMod(id: String) {
        mods.add(id)
    }

    override fun removeMod(id: String) {
        mods.remove(id)
    }

    override fun hasHullMod(id: String): Boolean = mods.contains(id) || perma.contains(id)

    private fun notUsed(): Nothing =
        throw UnsupportedOperationException("FakeGenericVariant: method not expected to be touched by dual-mode state machine")

    override fun clone(): ShipVariantAPI = notUsed()
    override fun getDisplayName(): String = notUsed()
    override fun getDesignation(): String = notUsed()
    override fun getHullMods(): MutableCollection<String> = notUsed()
    override fun clearHullMods() = notUsed()
    override fun getHints() = notUsed()
    override fun addWeapon(p0: String, p1: String) = notUsed()
    override fun getNumFluxVents(): Int = notUsed()
    override fun getNumFluxCapacitors(): Int = notUsed()
    override fun getNonBuiltInWeaponSlots(): MutableList<String> = notUsed()
    override fun getWeaponId(p0: String): String = notUsed()
    override fun setNumFluxCapacitors(p0: Int) = notUsed()
    override fun setNumFluxVents(p0: Int) = notUsed()
    override fun setSource(p0: com.fs.starfarer.api.loading.VariantSource?) = notUsed()
    override fun clearSlot(p0: String) = notUsed()
    override fun getWeaponSpec(p0: String) = notUsed()
    override fun getFittedWeaponSlots(): MutableCollection<String> = notUsed()
    override fun autoGenerateWeaponGroups() = notUsed()
    override fun hasUnassignedWeapons(): Boolean = notUsed()
    override fun assignUnassignedWeapons() = notUsed()
    override fun getGroup(p0: Int) = notUsed()
    override fun computeOPCost(p0: com.fs.starfarer.api.characters.MutableCharacterStatsAPI?): Int = notUsed()
    override fun computeWeaponOPCost(p0: com.fs.starfarer.api.characters.MutableCharacterStatsAPI?): Int = notUsed()
    override fun computeHullModOPCost(): Int = notUsed()
    override fun computeHullModOPCost(p0: com.fs.starfarer.api.characters.MutableCharacterStatsAPI?): Int = notUsed()
    override fun getSource() = notUsed()
    override fun isStockVariant(): Boolean = notUsed()
    override fun isEmptyHullVariant(): Boolean = notUsed()
    override fun setHullVariantId(p0: String) = notUsed()
    override fun getHullVariantId(): String = notUsed()
    override fun getWeaponGroups(): MutableList<com.fs.starfarer.api.loading.WeaponGroupSpec> = notUsed()
    override fun addWeaponGroup(p0: com.fs.starfarer.api.loading.WeaponGroupSpec?) = notUsed()
    override fun setVariantDisplayName(p0: String) = notUsed()
    override fun getHullSize() = notUsed()
    override fun isFighter(): Boolean = notUsed()
    override fun getFullDesignationWithHullName(): String = notUsed()
    override fun getSlot(p0: String) = notUsed()
    override fun isCombat(): Boolean = notUsed()
    override fun isStation(): Boolean = notUsed()
    override fun getWingId(p0: Int): String = notUsed()
    override fun setWingId(p0: Int, p1: String) = notUsed()
    override fun getWings(): MutableList<String> = notUsed()
    override fun getLaunchBaysSlotIds(): MutableList<String> = notUsed()
    override fun getFittedWings(): MutableList<String> = notUsed()
    override fun setHullSpecAPI(p0: ShipHullSpecAPI?) = notUsed()
    override fun isCarrier(): Boolean = notUsed()
    override fun getSortedMods(): MutableList<String> = notUsed()
    override fun getSuppressedMods(): MutableSet<String> = notUsed()
    override fun addSuppressedMod(p0: String) = notUsed()
    override fun removeSuppressedMod(p0: String) = notUsed()
    override fun clearSuppressedMods() = notUsed()
    override fun isGoalVariant(): Boolean = notUsed()
    override fun setGoalVariant(p0: Boolean) = notUsed()
    override fun getNonBuiltInHullmods(): MutableCollection<String> = notUsed()
    override fun getWing(p0: Int) = notUsed()
    override fun getUnusedOP(p0: com.fs.starfarer.api.characters.MutableCharacterStatsAPI?): Int = notUsed()
    override fun isCivilian(): Boolean = notUsed()
    override fun getModuleSlots(): MutableList<String> = notUsed()
    override fun getStatsForOpCosts() = notUsed()
    override fun isLiner(): Boolean = notUsed()
    override fun isFreighter(): Boolean = notUsed()
    override fun isTanker(): Boolean = notUsed()
    override fun isDHull(): Boolean = notUsed()
    override fun getStationModules(): MutableMap<String, String> = notUsed()
    override fun getNonBuiltInWings(): MutableList<String> = notUsed()
    override fun hasTag(p0: String): Boolean = tags.contains(p0)
    override fun addTag(p0: String) {
        tags.add(p0)
    }

    override fun removeTag(p0: String) {
        tags.remove(p0)
    }

    override fun getTags(): MutableCollection<String> = tags
    override fun clearTags() {
        tags.clear()
    }
    override fun clear() = notUsed()
    override fun getOriginalVariant(): String = notUsed()
    override fun setOriginalVariant(p0: String) = notUsed()
    override fun getModuleVariant(p0: String): ShipVariantAPI = notUsed()
    override fun setModuleVariant(p0: String, p1: ShipVariantAPI?) = notUsed()
    override fun isTransport(): Boolean = notUsed()
    override fun getVariantFilePath(): String = notUsed()
    override fun getSMods(): LinkedHashSet<String> = notUsed()
    override fun getFullDesignationWithHullNameForShip(): String = notUsed()
    override fun refreshBuiltInWings() = notUsed()
    override fun hasDMods(): Boolean = notUsed()
    override fun getSModdedBuiltIns(): LinkedHashSet<String> = notUsed()
    override fun isMayAutoAssignWeapons(): Boolean = notUsed()
    override fun setMayAutoAssignWeapons(p0: Boolean) = notUsed()
    override fun getFullDesignationForShip(): String = notUsed()
    override fun toJSONObject() = notUsed()
}
