import type { ShipSeries } from './ships'

export type WeaponSize = 'LARGE' | 'MEDIUM' | 'SMALL'
export type WeaponMountCategory = 'ENERGY' | 'BALLISTIC' | 'MISSILE'
export type WeaponDamageType =
  | 'KINETIC'
  | 'HIGH_EXPLOSIVE'
  | 'ENERGY'
  | 'FRAGMENTATION'
  | 'OTHER'

export interface LoadedMissileOverlay {
  sprite: string
  tint?: string
  dx: number
  dy: number
}

export interface WeaponIconSpec {
  damageType: WeaponDamageType
  ammoFeed: boolean
  empDamage: boolean
}

export interface WeaponItem extends WeaponIconSpec {
  id: string
  name: string
  series: ShipSeries
  size: WeaponSize
  category: WeaponMountCategory
  role: string
  range: number
  sprite: string
  missiles?: LoadedMissileOverlay[]
}

export const weaponSizeLabels: Record<WeaponSize, string> = {
  LARGE: '大型槽位',
  MEDIUM: '中型槽位',
  SMALL: '小型槽位',
}

export const weaponCategoryLabels: Record<WeaponMountCategory, string> = {
  ENERGY: '能量武器',
  BALLISTIC: '实弹武器',
  MISSILE: '导弹武器',
}

export const damageTypeLabels: Record<WeaponDamageType, string> = {
  KINETIC: '动能',
  HIGH_EXPLOSIVE: '高爆',
  ENERGY: '能量',
  FRAGMENTATION: '破片',
  OTHER: '其他',
}

export const damageTypeIconPaths: Record<WeaponDamageType, string> = {
  KINETIC: '/assets/icons/damagetype_kinetic.png',
  HIGH_EXPLOSIVE: '/assets/icons/damagetype_high_explosive.png',
  ENERGY: '/assets/icons/damagetype_energy.png',
  FRAGMENTATION: '/assets/icons/damagetype_fragmentation.png',
  OTHER: '/assets/icons/damagetype_other.png',
}

export const AMMO_FEEDER_ICON_PATH = '/assets/icons/ammo_feeder.png'
export const EMP_EMITTER_ICON_PATH = '/assets/icons/emp_emitter.png'

export const weapons: WeaponItem[] = [
  // 星坠设计 (ARC) 9 型现役武备
  {
    id: 'astd_qiongjue_phase_railgun',
    name: '"穷距" 相位轨道炮',
    series: 'ARC',
    size: 'LARGE',
    category: 'BALLISTIC',
    damageType: 'KINETIC',
    ammoFeed: false,
    empDamage: false,
    role: '压制',
    range: 1100,
    sprite: 'astd_qiongjue_base.png',
  },
  {
    id: 'astd_heavy_ion_pulse',
    name: '彗星冲击波',
    series: 'ARC',
    size: 'LARGE',
    category: 'ENERGY',
    damageType: 'ENERGY',
    ammoFeed: true,
    empDamage: true,
    role: '瘫痪',
    range: 800,
    sprite: 'astd_heavy_ion_pulse_base.png',
  },
  {
    id: 'astd_gemini_dem_pod',
    name: '双子星 DEM 发射舱',
    series: 'ARC',
    size: 'LARGE',
    category: 'MISSILE',
    damageType: 'ENERGY',
    ammoFeed: false,
    empDamage: true,
    role: '终结打击',
    range: 2000,
    sprite: 'astd_gemini_dem_pod.png',
    missiles: [
      {
        sprite: 'astd_gemini_dem_missile.png',
        tint: '#ff7d73',
        dx: -7,
        dy: -10,
      },
      {
        sprite: 'astd_gemini_dem_missile.png',
        tint: '#87aaff',
        dx: 7,
        dy: -10,
      },
    ],
  },
  {
    id: 'astd_electric_drive_accelerator',
    name: '电驱加速炮',
    series: 'ARC',
    size: 'MEDIUM',
    category: 'BALLISTIC',
    damageType: 'KINETIC',
    ammoFeed: true,
    empDamage: false,
    role: '反护盾',
    range: 750,
    sprite: 'astd_electric_drive_accelerator_base.png',
  },
  {
    id: 'astd_heavy_charge_needle',
    name: '重型电荷针刺',
    series: 'ARC',
    size: 'MEDIUM',
    category: 'ENERGY',
    damageType: 'ENERGY',
    ammoFeed: true,
    empDamage: true,
    role: '压制',
    range: 700,
    sprite: 'astd_heavy_charge_needle_base.png',
  },
  {
    id: 'astd_charge_needle',
    name: '电荷针刺',
    series: 'ARC',
    size: 'SMALL',
    category: 'ENERGY',
    damageType: 'ENERGY',
    ammoFeed: true,
    empDamage: true,
    role: '压制',
    range: 700,
    sprite: 'astd_charge_needle_base.png',
  },
  {
    id: 'astd_cuifeng_torpedo',
    name: '摧锋鱼雷',
    series: 'ARC',
    size: 'SMALL',
    category: 'MISSILE',
    damageType: 'ENERGY',
    ammoFeed: false,
    empDamage: false,
    role: '终结打击',
    range: 1600,
    sprite: 'astd_cuifeng_missile.png',
  },
  {
    id: 'astd_cuifeng_launcher',
    name: '摧锋鱼雷发射器',
    series: 'ARC',
    size: 'MEDIUM',
    category: 'MISSILE',
    damageType: 'ENERGY',
    ammoFeed: false,
    empDamage: false,
    role: '终结打击',
    range: 1600,
    sprite: 'astd_cuifeng_launcher_base.png',
    missiles: [
      {
        sprite: 'astd_cuifeng_missile.png',
        dx: 0,
        dy: -3,
      },
    ],
  },
  {
    id: 'astd_positron_shockwave',
    name: '正电子冲击波',
    series: 'ARC',
    size: 'SMALL',
    category: 'ENERGY',
    damageType: 'FRAGMENTATION',
    ammoFeed: false,
    empDamage: false,
    role: '点防御',
    range: 600,
    sprite: 'astd_positron_shockwave_base.png',
  },

  // 紫菀设计 (LENS) 引力坍缩炮系列 4 型
  {
    id: 'astd_gcp12',
    name: '大型引力坍缩炮',
    series: 'LENS',
    size: 'LARGE',
    category: 'ENERGY',
    damageType: 'HIGH_EXPLOSIVE',
    ammoFeed: false,
    empDamage: false,
    role: '区域压制',
    range: 1000,
    sprite: 'astd_gcp12_base.png',
  },
  {
    id: 'astd_gcp8',
    name: '引力坍缩炮',
    series: 'LENS',
    size: 'MEDIUM',
    category: 'ENERGY',
    damageType: 'HIGH_EXPLOSIVE',
    ammoFeed: false,
    empDamage: false,
    role: '区域压制',
    range: 800,
    sprite: 'astd_gcp8_base.png',
  },
  {
    id: 'astd_gcp4',
    name: '小型引力坍缩炮',
    series: 'LENS',
    size: 'SMALL',
    category: 'ENERGY',
    damageType: 'HIGH_EXPLOSIVE',
    ammoFeed: false,
    empDamage: false,
    role: '区域压制',
    range: 600,
    sprite: 'astd_gcp4_base.png',
  },
  {
    id: 'astd_gcp2',
    name: '小型引力坍缩炮 PD',
    series: 'LENS',
    size: 'SMALL',
    category: 'ENERGY',
    damageType: 'HIGH_EXPLOSIVE',
    ammoFeed: false,
    empDamage: false,
    role: '反战机',
    range: 600,
    sprite: 'astd_gcp2_base.png',
  },
]

export const weaponIconSources = [
  ...Object.values(damageTypeIconPaths),
  AMMO_FEEDER_ICON_PATH,
  EMP_EMITTER_ICON_PATH,
]

export const weaponSources = [
  ...new Set(
    weapons.flatMap((w) => [
      `/assets/weapons/${w.sprite}`,
      ...(w.missiles ? w.missiles.map((m) => `/assets/weapons/${m.sprite}`) : []),
    ]),
  ),
  ...weaponIconSources,
]
