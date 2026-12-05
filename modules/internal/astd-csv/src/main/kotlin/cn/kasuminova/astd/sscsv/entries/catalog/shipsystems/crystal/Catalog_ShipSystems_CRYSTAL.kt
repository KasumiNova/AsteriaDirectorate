package cn.kasuminova.astd.sscsv.entries.catalog.shipsystems.crystal

import cn.kasuminova.astd.sscsv.entries.ShipSystemWithSystemFileEntry
import cn.kasuminova.astd.sscsv.entries.catalog.shipsystems.systemName

object Sys_astd_crystal_lattice_shift : ShipSystemWithSystemFileEntry() {
    override val id: String = "astd_crystal_lattice_shift"
    override val name: String = systemName(id)

    override val systemType: String = "STAT_MOD"
    override val aiType: String = "CUSTOM"
    override val aiScript: String =
        "cn.kasuminova.astd.combat.shipsystems.crystal.CrystalLatticeShiftAI"
    override val statsScript: String =
        "cn.kasuminova.astd.combat.shipsystems.crystal.CrystalLatticeShiftStats"

    override val toggle: Boolean = true
    override val isPhaseCloak: Boolean = false
    override val chargeUp: Double = 0.8
    override val active: Double? = null
    override val down: Double = 0.8
    override val cooldown: Double = 2.0

    override val tags: String = "defensive"
    override val icon: String = "graphics/icons/hullsys/astd_hy_lattice_shift.png"
    override val useSound: String = "system_entropy"
    override val deactivateSound: String = "system_damper_off"

    override val extraSystemRawFields: Map<String, String> = linkedMapOf(
        "runScriptWhilePaused" to "true",
        "runScriptWhileIdle" to "true",
        "canNotCauseOverload" to "true",
    )
}

object Sys_astd_crystal_negentropy_gaze : ShipSystemWithSystemFileEntry() {
    override val id: String = "astd_crystal_negentropy_gaze"
    override val name: String = systemName(id)

    override val systemType: String = "STAT_MOD"
    override val aiType: String = "CUSTOM"
    override val aiScript: String =
        "cn.kasuminova.astd.combat.shipsystems.crystal.CrystalNegentropyGazeAI"
    override val statsScript: String =
        "cn.kasuminova.astd.combat.shipsystems.crystal.CrystalNegentropyGazeStats"

    override val chargeUp: Double = 1.0
    override val active: Double = 11.0
    override val down: Double = 1.0
    override val cooldown: Double = 15.0

    override val icon: String = "graphics/icons/hullsys/astd_hy_negentropy_gaze.png"
    override val useSound: String = "system_temporalshell"
    override val loopSound: String = "system_temporalshell_loop"
    override val deactivateSound: String = "system_temporalshell_off"

    override val extraSystemRawFields: Map<String, String> = linkedMapOf(
        "canUseWhileRightClickSystemOn" to "true",
    )
}

object Sys_astd_crystal_supercooling_suppression : ShipSystemWithSystemFileEntry() {
    override val id: String = "astd_crystal_supercooling_suppression"
    override val name: String = systemName(id)

    override val systemType: String = "STAT_MOD"
    override val aiType: String = "CUSTOM"
    override val aiScript: String =
        "cn.kasuminova.astd.combat.shipsystems.crystal.CrystalSupercoolingSuppressionAI"
    override val statsScript: String =
        "cn.kasuminova.astd.combat.shipsystems.crystal.CrystalSupercoolingSuppressionStats"

    override val chargeUp: Double = 1.0
    override val active: Double = 10.0
    override val down: Double = 1.0
    override val cooldown: Double = 15.0

    override val icon: String = "graphics/icons/hullsys/astd_hy_supercooling_suppression.png"
    override val useSound: String = "system_high_energy_focus_activate"
    override val loopSound: String = "system_high_energy_focus_loop"
    override val deactivateSound: String = "system_high_energy_focus_deactivate"

    override val extraSystemRawFields: Map<String, String> = linkedMapOf(
        "canUseWhileRightClickSystemOn" to "true",
    )
}

object Sys_astd_crystal_prism_refraction : ShipSystemWithSystemFileEntry() {
    override val id: String = "astd_crystal_prism_refraction"
    override val name: String = systemName(id)

    override val systemType: String = "STAT_MOD"
    override val aiType: String = "CUSTOM"
    override val aiScript: String =
        "cn.kasuminova.astd.combat.shipsystems.crystal.CrystalPrismRefractionAI"
    override val statsScript: String =
        "cn.kasuminova.astd.combat.shipsystems.crystal.CrystalPrismRefractionStats"

    override val chargeUp: Double = 0.25
    override val active: Double = 4.0
    override val down: Double = 0.25
    override val cooldown: Double = 12.0

    override val icon: String = "graphics/icons/hullsys/astd_hy_prism_refraction.png"
    override val useSound: String = "system_entropy"
    override val loopSound: String = "system_high_energy_focus_loop"
    override val deactivateSound: String = "system_high_energy_focus_deactivate"

    override val extraSystemRawFields: Map<String, String> = linkedMapOf(
        "canUseWhileRightClickSystemOn" to "true",
    )
}
