package cn.kasuminova.astd.sscsv.entries.catalog.hullmods.crystal

import cn.kasuminova.astd.sscsv.entries.HullModEntry
import cn.kasuminova.astd.sscsv.entries.catalog.hullmods.TAGS_BUILTIN
import cn.kasuminova.astd.sscsv.entries.catalog.hullmods.hullmodName
import cn.kasuminova.astd.sscsv.i18n.SsI18n

private const val TECH_CRYSTAL = "寒曜晶群"

object HullMod_astd_hy_celestial_crystal : HullModEntry() {
    override val id: String = "astd_hy_celestial_crystal"
    override val name: String = hullmodName(id)
    override val tier: Int = 3
    override val rarity: Int = 1
    override val tech: String = TECH_CRYSTAL
    override val tags: String = TAGS_BUILTIN
    override val script: String = "cn.kasuminova.astd.combat.hullmods.crystal.CrystalCelestialHullMod"
    override val short: String = SsI18n.t("hullmod.$id.short")
    override val sprite: String = "graphics/hullmods/astd_hy_celestial_crystal.png"
}

object HullMod_astd_hy_hetero_plating : HullModEntry() {
    override val id: String = "astd_hy_hetero_plating"
    override val name: String = hullmodName(id)
    override val tier: Int = 3
    override val rarity: Int = 1
    override val tech: String = TECH_CRYSTAL
    override val tags: String = TAGS_BUILTIN
    override val script: String = "cn.kasuminova.astd.combat.hullmods.crystal.CrystalHeteroPlatingHullMod"
    override val short: String = SsI18n.t("hullmod.$id.short")
    override val sprite: String = "graphics/hullmods/astd_hy_hetero_plating.png"
}

object HullMod_astd_hy_hex_flux_network : HullModEntry() {
    override val id: String = "astd_hy_hex_flux_network"
    override val name: String = hullmodName(id)
    override val tier: Int = 3
    override val rarity: Int = 1
    override val tech: String = TECH_CRYSTAL
    override val tags: String = TAGS_BUILTIN
    override val script: String = "cn.kasuminova.astd.combat.hullmods.crystal.CrystalHexFluxNetworkHullMod"
    override val short: String = SsI18n.t("hullmod.$id.short")
    override val sprite: String = "graphics/hullmods/astd_hy_hex_flux_network.png"
}

object HullMod_astd_hy_shard_field : HullModEntry() {
    override val id: String = "astd_hy_shard_field"
    override val name: String = hullmodName(id)
    override val tier: Int = 3
    override val rarity: Int = 1
    override val tech: String = TECH_CRYSTAL
    override val tags: String = TAGS_BUILTIN
    override val script: String = "cn.kasuminova.astd.combat.hullmods.crystal.CrystalShardFieldHullMod"
    override val short: String = SsI18n.t("hullmod.$id.short")
    override val sprite: String = "graphics/hullmods/astd_hy_shard_field.png"
}

object HullMod_astd_hy_superconducting_vein : HullModEntry() {
    override val id: String = "astd_hy_superconducting_vein"
    override val name: String = hullmodName(id)
    override val tier: Int = 3
    override val rarity: Int = 1
    override val tech: String = TECH_CRYSTAL
    override val tags: String = TAGS_BUILTIN
    override val script: String = "cn.kasuminova.astd.combat.hullmods.crystal.CrystalSuperconductingVeinHullMod"
    override val short: String = SsI18n.t("hullmod.$id.short")
    override val sprite: String = "graphics/hullmods/astd_hy_superconducting_vein.png"
}

object HullMod_astd_hy_total_reflection : HullModEntry() {
    override val id: String = "astd_hy_total_reflection"
    override val name: String = hullmodName(id)
    override val tier: Int = 3
    override val rarity: Int = 1
    override val tech: String = TECH_CRYSTAL
    override val tags: String = TAGS_BUILTIN
    override val script: String = "cn.kasuminova.astd.combat.hullmods.crystal.CrystalTotalReflectionHullMod"
    override val short: String = SsI18n.t("hullmod.$id.short")
    override val sprite: String = "graphics/hullmods/astd_hy_total_reflection.png"
}
