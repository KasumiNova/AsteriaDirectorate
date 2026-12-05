package cn.kasuminova.astd.sscsv.entries.catalog.strings

import cn.kasuminova.astd.sscsv.entries.DescriptionEntry
import cn.kasuminova.astd.sscsv.i18n.SsI18n

private fun desc(id: String, key: String, fallback: String = ""): String =
    SsI18n.t("desc.$id.$key", fallback)

abstract class LocalizedDescription(
    final override val id: String,
    final override val type: String,
    private val notesId: String = id,
) : DescriptionEntry() {
    final override val text1: String = desc(id, "text1")
    final override val text2: String = desc(id, "text2")
    final override val text3: String = desc(id, "text3")
    final override val text4: String = desc(id, "text4")
    final override val text5: String = desc(id, "text5")
    final override val notes: String = desc(notesId, "notes")
}

object Desc_astd_xc_001 : LocalizedDescription("astd_xc_001", "SHIP")
object Desc_astd_xc_104 : LocalizedDescription("astd_xc_104", "SHIP")
object Desc_astd_xc_102 : LocalizedDescription("astd_xc_102", "SHIP")
object Desc_astd_zw_002 : LocalizedDescription("astd_zw_002", "SHIP")
object Desc_astd_zw_103 : LocalizedDescription("astd_zw_103", "SHIP")
object Desc_astd_zw_001 : LocalizedDescription("astd_zw_001", "SHIP")
object Desc_astd_zw_102 : LocalizedDescription("astd_zw_102", "SHIP")
object Desc_astd_zw_101 : LocalizedDescription("astd_zw_101", "SHIP")
object Desc_astd_xc_002 : LocalizedDescription("astd_xc_002", "SHIP")
object Desc_astd_xc_101 : LocalizedDescription("astd_xc_101", "SHIP")
object Desc_astd_xc_105 : LocalizedDescription("astd_xc_105", "SHIP")
object Desc_astd_xc_103 : LocalizedDescription("astd_xc_103", "SHIP")

object Desc_astd_arc_shared_flux_network : LocalizedDescription("astd_arc_shared_flux_network", "SHIP_SYSTEM")
object Desc_astd_plasma_armor_shield_boost : LocalizedDescription("astd_plasma_armor_shield_boost", "SHIP_SYSTEM")
object Desc_astd_suppression_mode : LocalizedDescription("astd_suppression_mode", "SHIP_SYSTEM")
object Desc_astd_gravity_phase : LocalizedDescription("astd_gravity_phase", "SHIP_SYSTEM")
object Desc_astd_fighter_grav_link : LocalizedDescription("astd_fighter_grav_link", "SHIP_SYSTEM")
object Desc_astd_grav_rift_generator : LocalizedDescription("astd_grav_rift_generator", "SHIP_SYSTEM")
object Desc_astd_grav_storm : LocalizedDescription("astd_grav_storm", "SHIP_SYSTEM")
object Desc_astd_grav_timeflow_interference : LocalizedDescription("astd_grav_timeflow_interference", "SHIP_SYSTEM")
object Desc_astd_xc_001_burst_flow : LocalizedDescription("astd_xc_001_burst_flow", "SHIP_SYSTEM")
object Desc_astd_rift_shift : LocalizedDescription("astd_rift_shift", "SHIP_SYSTEM")
object Desc_astd_grav_replicator : LocalizedDescription("astd_grav_replicator", "SHIP_SYSTEM")
object Desc_astd_burst_flow_fighter : LocalizedDescription("astd_burst_flow_fighter", "SHIP_SYSTEM")
object Desc_astd_gression_charge : LocalizedDescription("astd_gression_charge", "SHIP_SYSTEM")

object Desc_astd_lh_001 : LocalizedDescription("astd_lh_001", "SHIP")
object Desc_astd_lh_002 : LocalizedDescription("astd_lh_002", "SHIP")
object Desc_astd_lh_001_burst_flow : LocalizedDescription("astd_lh_001_burst_flow", "SHIP_SYSTEM")
object Desc_astd_lh_002_vision_shift : LocalizedDescription("astd_lh_002_vision_shift", "SHIP_SYSTEM")
object Desc_astd_lh_stardust_launcher_arc : LocalizedDescription("astd_lh_stardust_launcher_arc", "WEAPON")
object Desc_astd_lh_stardust_launcher_lens :
    LocalizedDescription("astd_lh_stardust_launcher_lens", "WEAPON", notesId = "astd_lh_stardust_launcher_arc")

object Desc_astd_gcp12 : LocalizedDescription("astd_gcp12", "WEAPON")
object Desc_astd_gcp8 : LocalizedDescription("astd_gcp8", "WEAPON", notesId = "astd_gcp12")
object Desc_astd_gcp4 : LocalizedDescription("astd_gcp4", "WEAPON", notesId = "astd_gcp12")
object Desc_astd_gcp2 : LocalizedDescription("astd_gcp2", "WEAPON", notesId = "astd_gcp12")
object Desc_astd_charge_needle : LocalizedDescription("astd_charge_needle", "WEAPON")
object Desc_astd_heavy_charge_needle : LocalizedDescription("astd_heavy_charge_needle", "WEAPON", notesId = "astd_charge_needle")
object Desc_astd_electric_drive_accelerator : LocalizedDescription("astd_electric_drive_accelerator", "WEAPON")
object Desc_astd_annihilation_vortex : LocalizedDescription("astd_annihilation_vortex", "WEAPON")
object Desc_astd_qiongjue_phase_railgun : LocalizedDescription("astd_qiongjue_phase_railgun", "WEAPON")
object Desc_astd_positron_shockwave : LocalizedDescription("astd_positron_shockwave", "WEAPON")
object Desc_astd_seven_stars : LocalizedDescription("astd_seven_stars", "WEAPON")
object Desc_astd_gemini_dem_launcher : LocalizedDescription("astd_gemini_dem_launcher", "WEAPON")
object Desc_astd_gemini_dem_pod : LocalizedDescription("astd_gemini_dem_pod", "WEAPON", notesId = "astd_gemini_dem_launcher")
object Desc_astd_heavy_ion_pulse : LocalizedDescription("astd_heavy_ion_pulse", "WEAPON")
object Desc_astd_stellar_mrm_launcher : LocalizedDescription("astd_stellar_mrm_launcher", "WEAPON")
object Desc_astd_stellar_mrm_pod : LocalizedDescription("astd_stellar_mrm_pod", "WEAPON", notesId = "astd_stellar_mrm_launcher")
object Desc_astd_piercing_lance : LocalizedDescription("astd_piercing_lance", "WEAPON")
object Desc_astd_starfall_echo : LocalizedDescription("astd_starfall_echo", "WEAPON")
object Desc_astd_starfall_wing : LocalizedDescription("astd_starfall_wing", "WEAPON")
object Desc_astd_cuifeng_torpedo : LocalizedDescription("astd_cuifeng_torpedo", "WEAPON")
object Desc_astd_cuifeng_launcher : LocalizedDescription("astd_cuifeng_launcher", "WEAPON", notesId = "astd_cuifeng_torpedo")
object Desc_astd_ice_shard_mirv : LocalizedDescription("astd_ice_shard_mirv", "WEAPON")
object Desc_astd_ice_shard_mirv_pod : LocalizedDescription("astd_ice_shard_mirv_pod", "WEAPON", notesId = "astd_ice_shard_mirv")

object Desc_astd_hy_cold_ray : LocalizedDescription("astd_hy_cold_ray", "WEAPON")
object Desc_astd_hy_ice_spike : LocalizedDescription("astd_hy_ice_spike", "WEAPON")
object Desc_astd_hy_glacial_cutter : LocalizedDescription("astd_hy_glacial_cutter", "WEAPON")
object Desc_astd_hy_permafrost_dem : LocalizedDescription("astd_hy_permafrost_dem", "WEAPON")
object Desc_astd_hy_shard_torrent : LocalizedDescription("astd_hy_shard_torrent", "WEAPON")
object Desc_astd_hy_negentropy_blast : LocalizedDescription("astd_hy_negentropy_blast", "WEAPON")
object Desc_astd_hy_rift_ice_lance : LocalizedDescription("astd_hy_rift_ice_lance", "WEAPON")
object Desc_astd_hy_eternal_collapse : LocalizedDescription("astd_hy_eternal_collapse", "WEAPON")
object Desc_astd_hy_entropy_torpedo : LocalizedDescription("astd_hy_entropy_torpedo", "WEAPON")

object Desc_astd_ai_core_g : LocalizedDescription("astd_ai_core_g", "RESOURCE")
object Desc_astd_ai_core_b : LocalizedDescription("astd_ai_core_b", "RESOURCE")
object Desc_astd_ai_core_a : LocalizedDescription("astd_ai_core_a", "RESOURCE")
object Desc_astd_ai_core_o : LocalizedDescription("astd_ai_core_o", "RESOURCE")

object Desc_astd_gemini_bomber : LocalizedDescription("astd_gemini_bomber", "SHIP")
object Desc_astd_surge_fighter : LocalizedDescription("astd_surge_fighter", "SHIP")
object Desc_astd_gravwell_interceptor : LocalizedDescription("astd_gravwell_interceptor", "SHIP")

object Desc_astd_hy_101 : LocalizedDescription("astd_hy_101", "SHIP")
object Desc_astd_hy_102 : LocalizedDescription("astd_hy_102", "SHIP")
object Desc_astd_hy_103 : LocalizedDescription("astd_hy_103", "SHIP")
object Desc_astd_crystal_lattice_shift : LocalizedDescription("astd_crystal_lattice_shift", "SHIP_SYSTEM")
object Desc_astd_crystal_negentropy_gaze : LocalizedDescription("astd_crystal_negentropy_gaze", "SHIP_SYSTEM")
object Desc_astd_crystal_supercooling_suppression : LocalizedDescription("astd_crystal_supercooling_suppression", "SHIP_SYSTEM")
object Desc_astd_crystal_prism_refraction : LocalizedDescription("astd_crystal_prism_refraction", "SHIP_SYSTEM")
