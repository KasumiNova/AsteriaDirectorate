package cn.kasuminova.astd.combat.hullmods.base

import cn.kasuminova.astd.combat.hullmods.base.ASTDDualModeRegistry.configFor
import cn.kasuminova.astd.combat.hullmods.base.ASTDDualModeRegistry.configForShip
import cn.kasuminova.astd.combat.hullmods.base.ASTDDualModeRegistry.configForVariant
import cn.kasuminova.astd.combat.hullmods.base.ASTDDualModeRegistry.genericConfigFor
import cn.kasuminova.astd.combat.hullmods.base.ASTDDualModeRegistry.register
import cn.kasuminova.astd.combat.hullmods.base.ASTDDualModeSwitcherIds.SWITCHER_ID
import cn.kasuminova.astd.impl.combat.DualModeSettingsImpl
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.characters.PersonAPI
import com.fs.starfarer.api.combat.MutableShipStatsAPI
import com.fs.starfarer.api.combat.ShipAPI
import com.fs.starfarer.api.combat.ShipVariantAPI
import com.fs.starfarer.api.fleet.FleetMemberAPI
import com.fs.starfarer.api.impl.campaign.ids.Tags

enum class DualModeSwitchBlockReason(val i18nKey: String) {
    NO_FALLBACK_FLAGSHIP_FOR_PLAYER("ui.hullmod.dual_mode_switcher.blocked.no_fallback_flagship"),
    INTEGRATED_AI_CORE_LOCKED("ui.hullmod.dual_mode_switcher.blocked.integrated_core"),
}

private const val CAPTAIN_UNREMOVABLE_KEY: String = "\$captain_unremovable"
private const val AUTOMATED_MOD_AND_TAG: String = "automated"

private val dualModeLog = Global.getLogger(ASTDDualModeRegistry::class.java)

data class ASTDDualModeConfig(
    val switcherId: String,
    val crewedModeId: String,
    val automatedModeId: String,
    val nextCrewedMarker: String,
    val nextAutomatedMarker: String,
    val crewedSystemId: String?,
    val automatedSystemId: String?,
)

object ASTDDualModeSwitcherIds {
    /** 必须与 hull_mods.csv 中注册通用切换器的行 id 完全一致。 */
    const val SWITCHER_ID: String = "astd_dual_mode_switcher"
}

object ASTDDualModeGenericIds {
    const val MODE_CREWED: String = "astd_mode_crewed"
    const val MODE_AUTOMATED: String = "astd_mode_automated"
    const val NEXT_CREWED: String = "astd_mode_next_crewed"
    const val NEXT_AUTOMATED: String = "astd_mode_next_automated"
}

val GENERIC_DUAL_MODE_CONFIG = ASTDDualModeConfig(
    switcherId = SWITCHER_ID,
    crewedModeId = ASTDDualModeGenericIds.MODE_CREWED,
    automatedModeId = ASTDDualModeGenericIds.MODE_AUTOMATED,
    nextCrewedMarker = ASTDDualModeGenericIds.NEXT_CREWED,
    nextAutomatedMarker = ASTDDualModeGenericIds.NEXT_AUTOMATED,
    crewedSystemId = null,
    automatedSystemId = null,
)

object ASTDDualModeRegistry {
    private val byHullId = LinkedHashMap<String, ASTDDualModeConfig>()

    fun register(hullId: String, config: ASTDDualModeConfig) {
        byHullId[hullId] = config
    }

    fun configFor(hullId: String?): ASTDDualModeConfig? = hullId?.let { byHullId[it] }

    fun genericConfigFor(hullId: String?): ASTDDualModeConfig? =
        if (hullId != null && hullId.startsWith("astd_")) GENERIC_DUAL_MODE_CONFIG else null

    fun configForVariant(variant: ShipVariantAPI?): ASTDDualModeConfig? {
        val v = variant ?: return null
        val hullId = try {
            v.hullSpec?.hullId
        } catch (_: Throwable) {
            null
        }
        val baseHullId = try {
            v.hullSpec?.baseHullId
        } catch (_: Throwable) {
            null
        }
        return configFor(hullId) ?: configFor(baseHullId)
        ?: genericConfigFor(hullId) ?: genericConfigFor(baseHullId)
    }

    fun configForShip(ship: ShipAPI?): ASTDDualModeConfig? {
        val s = ship ?: return null
        val hullId = try {
            s.hullSpec?.hullId
        } catch (_: Throwable) {
            null
        }
        val baseHullId = try {
            s.hullSpec?.baseHullId
        } catch (_: Throwable) {
            null
        }
        return configFor(hullId) ?: configFor(baseHullId)
        ?: genericConfigFor(hullId) ?: genericConfigFor(baseHullId)
    }
}

internal fun ShipVariantAPI?.isASTDShipVariant(): Boolean {
    val variant = this ?: return false
    val hullId = try {
        variant.hullSpec?.hullId
    } catch (_: Throwable) {
        null
    }
    val baseHullId = try {
        variant.hullSpec?.baseHullId
    } catch (_: Throwable) {
        null
    }
    return (hullId ?: "").startsWith("astd_") || (baseHullId ?: "").startsWith("astd_")
}

internal fun ShipAPI?.isASTDShip(): Boolean {
    val ship = this ?: return false
    val hullId = try {
        ship.hullSpec?.hullId
    } catch (_: Throwable) {
        null
    }
    val baseHullId = try {
        ship.hullSpec?.baseHullId
    } catch (_: Throwable) {
        null
    }
    return (hullId ?: "").startsWith("astd_") || (baseHullId ?: "").startsWith("astd_")
}

fun ShipVariantAPI.hasASTDDualModeState(config: ASTDDualModeConfig): Boolean =
    permaMods.contains(config.crewedModeId) ||
        permaMods.contains(config.automatedModeId) ||
        permaMods.contains(config.nextCrewedMarker) ||
        permaMods.contains(config.nextAutomatedMarker)

fun ShipVariantAPI.ensureDualModeSwitcherPresent(config: ASTDDualModeConfig): Boolean {
    if (hasHullMod(config.switcherId)) return false
    // 有模式状态但缺切换器说明拆即切尚未完成，此处补装会抢在翻转判定之前，导致拆即切永不触发
    if (hasASTDDualModeState(config)) return false
    addMod(config.switcherId)
    // 补装初始化必须保持 stats=null，避免预览 variant 的翻转被镜像写入真实成员
    ensureASTDDualModeState(config)
    return true
}

fun ShipVariantAPI.ensureASTDDualModeState(config: ASTDDualModeConfig, stats: MutableShipStatsAPI? = null) {
    if (!isASTDShipVariant()) return

    migrateLegacyDualModeState(config)
    syncDualModeAutoPenaltyTag(config)

    val hasCrewed = permaMods.contains(config.crewedModeId)
    val hasAutomated = permaMods.contains(config.automatedModeId)

    if (hasCrewed && hasAutomated) {
        removePermaMod(config.automatedModeId)
        removePermaMod("automated")
        setDualModeNextMarker(config, config.nextCrewedMarker)
        syncDualModeAutoPenaltyTag(config)
        return
    }

    when {
        hasCrewed -> setDualModeNextMarker(config, config.nextCrewedMarker)
        hasAutomated -> setDualModeNextMarker(config, config.nextAutomatedMarker)
        permaMods.contains(config.nextAutomatedMarker) -> activateDualMode(config, config.automatedModeId, stats)
        permaMods.contains(config.nextCrewedMarker) -> activateDualMode(config, config.crewedModeId, stats)
        else -> activateDualMode(config, config.crewedModeId, stats)
    }
}

fun ShipVariantAPI.activateDualMode(config: ASTDDualModeConfig, modeId: String, stats: MutableShipStatsAPI? = null) {
    removePermaMod(config.crewedModeId)
    removePermaMod(config.automatedModeId)
    addPermaMod(modeId)
    val nextMarker = if (modeId == config.automatedModeId) config.nextAutomatedMarker else config.nextCrewedMarker
    setDualModeNextMarker(config, nextMarker)
    if (modeId == config.automatedModeId) {
        if (!permaMods.contains("automated")) addPermaMod("automated")
    } else {
        removePermaMod("automated")
    }
    syncDualModeAutoPenaltyTag(config)
    // 改装预览持有装配副本，舰长属于真实舰船。
    val member = stats?.fleetMember
    if (member != null && member.variant === this) {
        ASTDDualModeMirror.record(member, modeId)
    }
}

fun ShipVariantAPI.hasASTDDualModeAutomated(config: ASTDDualModeConfig): Boolean =
    permaMods.contains(config.automatedModeId) || hasHullMod(config.automatedModeId)

const val NO_AUTO_PENALTY_TAG: String = Tags.TAG_AUTOMATED_NO_PENALTY

fun ShipVariantAPI.syncDualModeAutoPenaltyTag(config: ASTDDualModeConfig) {
    val exempt = hasASTDDualModeAutomated(config) && DualModeSettingsImpl.automatedModeExemptFromAutoPoints
    if (exempt == hasTag(NO_AUTO_PENALTY_TAG)) return
    if (exempt) addTag(NO_AUTO_PENALTY_TAG) else removeTag(NO_AUTO_PENALTY_TAG)
}

fun installDualModeAutoPointsHook() {
    DualModeSettingsImpl.exemptChangedHook = { syncPlayerFleetAutoPenaltyTags() }
}

private fun syncPlayerFleetAutoPenaltyTags() {
    val fleet = Global.getSector()?.playerFleet ?: return
    fleet.fleetData.membersListCopy.forEach { member ->
        val variant = member.variant ?: return@forEach
        if (!variant.isASTDShipVariant()) return@forEach
        val config = ASTDDualModeRegistry.configForVariant(variant) ?: return@forEach
        variant.syncDualModeAutoPenaltyTag(config)
        // 标签影响 Automated 船插的 CR 惩罚（stats 层），显式重建成员 stats 令其即时生效
        member.updateStats()
    }
}

private fun ShipVariantAPI.migrateLegacyDualModeState(config: ASTDDualModeConfig) {
    val stateIds = listOf(
        config.crewedModeId,
        config.automatedModeId,
        config.nextCrewedMarker,
        config.nextAutomatedMarker,
    )
    for (id in stateIds) {
        if (hasHullMod(id) && !permaMods.contains(id)) {
            removeMod(id)
            addPermaMod(id)
        }
    }
}

private fun ShipVariantAPI.setDualModeNextMarker(config: ASTDDualModeConfig, markerId: String) {
    removePermaMod(config.nextCrewedMarker)
    removePermaMod(config.nextAutomatedMarker)
    addPermaMod(markerId)
}

// 与原版 Misc.isUnremovable / Misc.isAutomated 语义一致，避免在无游戏上下文环境触发 Misc 静态初始化。
private fun isUnremovableCaptain(captain: PersonAPI?): Boolean =
    captain?.memoryWithoutUpdate?.`is`(CAPTAIN_UNREMOVABLE_KEY, true) == true

private fun isAutomatedMember(member: FleetMemberAPI?): Boolean {
    val variant = member?.variant ?: return false
    return variant.hasHullMod(AUTOMATED_MOD_AND_TAG) ||
        variant.hasTag(AUTOMATED_MOD_AND_TAG) ||
        variant.hullSpec?.hasTag(AUTOMATED_MOD_AND_TAG) == true
}

internal fun isIntegratedUnremovableAiCore(captain: PersonAPI?): Boolean =
    captain != null && !captain.isDefault && captain.aiCoreId != null && isUnremovableCaptain(captain)

internal fun resolveFleetMemberForShip(ship: ShipAPI?): FleetMemberAPI? =
    ship?.fleetMember ?: ship?.mutableStats?.fleetMember

internal fun findFallbackFlagship(current: FleetMemberAPI, members: List<FleetMemberAPI>): FleetMemberAPI? {
    var occupiedCandidate: FleetMemberAPI? = null
    for (other in members) {
        if (other === current) continue
        if (current.id != null && other.id == current.id) continue
        if (other.isFighterWing || other.isMothballed) continue
        if (isAutomatedMember(other)) continue
        val otherCaptain = other.captain
        if (otherCaptain == null || otherCaptain.isDefault) {
            return other
        }
        if (!otherCaptain.isPlayer &&
            otherCaptain.aiCoreId == null &&
            !isUnremovableCaptain(otherCaptain) &&
            occupiedCandidate == null
        ) {
            occupiedCandidate = other
        }
    }
    return occupiedCandidate
}

internal fun resolveDualModeSwitchBlockReason(
    member: FleetMemberAPI?,
    targetAutomated: Boolean,
): DualModeSwitchBlockReason? {
    val fleetData = member?.fleetData ?: return null
    val fleet = fleetData.fleet ?: return null
    if (!fleet.isPlayerFleet) return null
    val captain = member.captain ?: return null
    if (captain.isDefault) return null

    if (targetAutomated) {
        if (captain.isPlayer && findFallbackFlagship(member, fleetData.membersListCopy) == null) {
            return DualModeSwitchBlockReason.NO_FALLBACK_FLAGSHIP_FOR_PLAYER
        }
    } else if (isIntegratedUnremovableAiCore(captain)) {
        return DualModeSwitchBlockReason.INTEGRATED_AI_CORE_LOCKED
    }
    return null
}

internal fun clearIncompatibleDualModeCaptain(member: FleetMemberAPI, config: ASTDDualModeConfig) {
    val fleetData = member.fleetData ?: return
    val fleet = fleetData.fleet ?: return
    if (!fleet.isPlayerFleet) return
    val captain = member.captain ?: return
    if (captain.isDefault) return
    val automated = member.variant.hasASTDDualModeAutomated(config)
    val coreId = captain.aiCoreId
    if (automated == (coreId != null)) return

    if (isUnremovableCaptain(captain)) {
        dualModeLog.warn("[ASTD] 舰船 ${member.id} 的舰长或完全集成 AI 核心不可移除，已跳过自动卸载")
        return
    }

    if (automated && captain.isPlayer) {
        val fallback = findFallbackFlagship(member, fleetData.membersListCopy)
        if (fallback == null) {
            dualModeLog.warn("[ASTD] 舰船 ${member.id} 切换为无人模式时未找到可移交的玩家旗舰，跳过卸载玩家舰长")
            return
        }
        val fallbackCaptain = fallback.captain
        if (fallbackCaptain != null && !fallbackCaptain.isDefault && !fallbackCaptain.isPlayer) {
            fallback.captain = null
        }
        member.setFlagship(false)
        member.captain = null
        fleetData.setFlagship(fallback)
        fallback.setFlagship(true)
        fallback.captain = captain
        fleetData.setSyncNeeded()
        fleetData.syncIfNeeded()
        dualModeLog.info("[ASTD] 舰船 ${member.id} 切换为无人模式，已将玩家旗舰移交至 ${fallback.id}")
        return
    }

    if (coreId != null) fleet.cargo.addCommodity(coreId, 1f)
    member.captain = null
}
