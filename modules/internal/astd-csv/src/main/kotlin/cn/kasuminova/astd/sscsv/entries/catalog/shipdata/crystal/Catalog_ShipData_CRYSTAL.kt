package cn.kasuminova.astd.sscsv.entries.catalog.shipdata.crystal

import cn.kasuminova.astd.sscsv.entries.ShipDataEntry
import cn.kasuminova.astd.sscsv.entries.catalog.shipdata.shipName

object Ship_astd_hy_101 : ShipDataEntry() {
    override val id: String = "astd_hy_101"
    override val name: String = shipName(id)
    override val designation: String = "护卫舰"
    override val tech: String = "寒曜晶群"
    override val systemId: String = "astd_crystal_negentropy_gaze"

    override val fleetPts: Int = 18
    override val hitpoints: Int = 1500
    override val armorRating: Int = 600
    override val maxFlux: Int = 6000
    override val fluxDissipation: Int = 600
    override val ordnancePoints: Int = 85
    override val maxSpeed: Int = 145
    override val acceleration: Int = 145
    override val deceleration: Int = 125
    override val maxTurnRate: Int = 85
    override val turnAcceleration: Int = 120
    override val mass: Int = 320

    // 无护盾，空出的右键防御槽挂载晶格相变双姿态切换系统
    override val shieldType: String = "PHASE"
    override val defenseId: String = "astd_crystal_lattice_shift"

    override val minCrew: Int = 0
    override val maxCrew: Int = 0
    override val cargo: Int = 30
    override val fuel: Int = 40
    override val fuelPerLy: Int = 1
    override val range: Int = 40
    override val maxBurn: Int = 10
    override val baseValue: Int = 320_000
    override val crPercentPerDay: Double = 5.0
    override val crToDeploy: Double = 15.0
    override val peakCrSec: Int = 420
    override val crLossPerSec: Double = 0.25
    override val suppliesRec: Int = 18
    override val suppliesPerMonth: Int = 18
    override val hints: String = "UNBOARDABLE"
    override val tags: String = "astd_crystal, automated, no_sell, no_dealer"
    override val codexVariantId: String = "astd_hy_101_Empty"
    override val number: Int = 9351
}

object Ship_astd_hy_102 : ShipDataEntry() {
    override val id: String = "astd_hy_102"
    override val name: String = shipName(id)
    override val designation: String = "驱逐舰"
    override val tech: String = "寒曜晶群"
    override val systemId: String = "astd_crystal_supercooling_suppression"

    override val fleetPts: Int = 24
    override val hitpoints: Int = 2500
    override val armorRating: Int = 1000
    override val maxFlux: Int = 8000
    override val fluxDissipation: Int = 800
    override val ordnancePoints: Int = 140
    override val maxSpeed: Int = 90
    override val acceleration: Int = 75
    override val deceleration: Int = 65
    override val maxTurnRate: Int = 48
    override val turnAcceleration: Int = 72
    override val mass: Int = 820

    // 无护盾，空出的右键防御槽挂载晶格相变双姿态切换系统
    override val shieldType: String = "PHASE"
    override val defenseId: String = "astd_crystal_lattice_shift"

    override val minCrew: Int = 0
    override val maxCrew: Int = 0
    override val cargo: Int = 50
    override val fuel: Int = 60
    override val fuelPerLy: Int = 2
    override val range: Int = 40
    override val maxBurn: Int = 9
    override val baseValue: Int = 480_000
    override val crPercentPerDay: Double = 5.0
    override val crToDeploy: Double = 15.0
    override val peakCrSec: Int = 420
    override val crLossPerSec: Double = 0.25
    override val suppliesRec: Int = 24
    override val suppliesPerMonth: Int = 24
    override val hints: String = "UNBOARDABLE"
    override val tags: String = "astd_crystal, automated, no_sell, no_dealer"
    override val codexVariantId: String = "astd_hy_102_Empty"
    override val number: Int = 9352
}

object Ship_astd_hy_103 : ShipDataEntry() {
    override val id: String = "astd_hy_103"
    override val name: String = shipName(id)
    override val designation: String = "驱逐舰"
    override val tech: String = "寒曜晶群"
    override val systemId: String = "astd_crystal_prism_refraction"

    override val fleetPts: Int = 26
    override val hitpoints: Int = 2400
    override val armorRating: Int = 900
    override val maxFlux: Int = 9000
    override val fluxDissipation: Int = 900
    override val ordnancePoints: Int = 135
    override val maxSpeed: Int = 115
    override val acceleration: Int = 110
    override val deceleration: Int = 95
    override val maxTurnRate: Int = 62
    override val turnAcceleration: Int = 92
    override val mass: Int = 640

    // 无护盾，空出的右键防御槽挂载晶格相变双姿态切换系统
    override val shieldType: String = "PHASE"
    override val defenseId: String = "astd_crystal_lattice_shift"

    override val minCrew: Int = 0
    override val maxCrew: Int = 0
    override val cargo: Int = 45
    override val fuel: Int = 60
    override val fuelPerLy: Int = 2
    override val range: Int = 40
    override val maxBurn: Int = 9
    override val baseValue: Int = 520_000
    override val crPercentPerDay: Double = 5.0
    override val crToDeploy: Double = 15.0
    override val peakCrSec: Int = 420
    override val crLossPerSec: Double = 0.25
    override val suppliesRec: Int = 26
    override val suppliesPerMonth: Int = 26
    override val hints: String = "UNBOARDABLE"
    override val tags: String = "astd_crystal, automated, no_sell, no_dealer"
    override val codexVariantId: String = "astd_hy_103_Empty"
    override val number: Int = 9353
}

object Ship_astd_hy_prism_emitter : ShipDataEntry() {
    override val id: String = "astd_hy_prism_emitter"
    override val name: String = shipName(id)
    override val designation: String = ""
    override val tech: String = "寒曜晶群"

    override val hitpoints: Int = 10_000_000
    override val armorRating: Int = 0
    override val maxFlux: Int = 100_000
    override val fluxDissipation: Int = 100_000
    override val ordnancePoints: Int = 0
    override val maxSpeed: Int = 100
    override val acceleration: Int = 100
    override val deceleration: Int = 100
    override val maxTurnRate: Int = 100
    override val turnAcceleration: Int = 100
    override val mass: Int = 100

    override val shieldType: String = "NONE"
    override val minCrew: Int = 0
    override val maxCrew: Int = 0
    override val hints: String = "HIDE_IN_CODEX, UNBOARDABLE"
    override val tags: String = "restricted, no_sell, no_dealer"
    override val number: Int = 9399
}
