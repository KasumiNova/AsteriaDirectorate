export type ShipClass = 'CAPITAL_SHIP' | 'CRUISER' | 'DESTROYER' | 'FRIGATE'
export type ShipSeries = 'ARC' | 'LENS'

export interface Ship {
  id: string
  name: string
  designation: string
  series: ShipSeries
  shipClass: ShipClass
  sprite: string
  bloom: string
  wingOverlays?: string[]
  unique?: boolean
  systemName: string
}

export interface FighterWing {
  id: string
  name: string
  designation: string
  series: ShipSeries
  sprite: string
  bloom: string
}

const ship = (
  id: string,
  name: string,
  designation: string,
  series: ShipSeries,
  shipClass: ShipClass,
  systemName: string,
  unique = false,
): Ship => ({
  id,
  name,
  designation,
  series,
  shipClass,
  sprite: `${id}.png`,
  bloom: `${id}_bloom.png`,
  unique,
  systemName,
})

export const ships: Ship[] = [
  ship('astd_xc_001', '星坠', '战列舰', 'ARC', 'CAPITAL_SHIP', '烁雨繁花', true),
  {
    ...ship('astd_xc_002', '星翼', '驱逐舰', 'ARC', 'DESTROYER', '星翼折跃', true),
    wingOverlays: ['astd_xc_002_ghost_dark.png', 'astd_xc_002_ghost_light.png'],
  },
  ship('astd_xc_101', '熔壁', '巡洋舰', 'ARC', 'CRUISER', '装甲护盾增压'),
  ship('astd_xc_102', '烽燧', '战列舰', 'ARC', 'CAPITAL_SHIP', '辐能链接网络'),
  ship('astd_xc_103', '列星', '驱逐舰', 'ARC', 'DESTROYER', '压制模式'),
  ship('astd_xc_104', '逐电', '护卫舰', 'ARC', 'FRIGATE', '静电释放'),
  ship('astd_xc_105', '贯虹', '巡洋舰', 'ARC', 'CRUISER', '贯虹突进'),
  ship('astd_zw_001', '决明', '指挥巡洋舰', 'LENS', 'CRUISER', '引力时流干涉器', true),
  ship('astd_zw_002', '密蒙', '相位巡洋舰', 'LENS', 'CRUISER', '引力磁暴发生器', true),
  ship('astd_zw_101', '舜华', '相位驱逐舰', 'LENS', 'DESTROYER', '引力空间复制器'),
  ship('astd_zw_102', '飞蓬', '航空战列舰', 'LENS', 'CAPITAL_SHIP', '战机引力联结器'),
  ship('astd_zw_103', '茑萝', '相位护航航母', 'LENS', 'DESTROYER', '引力裂隙发生器'),
  {
    ...ship('astd_lh_001', '衔星', '先进炮艇', 'ARC', 'FRIGATE', '落叶飞花'),
    sprite: 'astd_ast_101.png',
    bloom: 'astd_ast_101_arc_bloom.png',
  },
  {
    ...ship('astd_lh_002', '衔星', '先进炮艇', 'LENS', 'FRIGATE', '视界变速'),
    sprite: 'astd_ast_101.png',
    bloom: 'astd_ast_101_lens_bloom.png',
  },
]

export const fighterWings: FighterWing[] = [
  {
    id: 'astd_gemini_bomber',
    name: '双子座',
    designation: '轰炸机',
    series: 'LENS',
    sprite: 'astd_gemini_bomber.png',
    bloom: 'astd_gemini_bomber_bloom.png',
  },
  {
    id: 'astd_surge_fighter',
    name: '电涌',
    designation: '战斗机',
    series: 'LENS',
    sprite: 'astd_surge_fighter.png',
    bloom: 'astd_surge_fighter_bloom.png',
  },
  {
    id: 'astd_gravwell_interceptor',
    name: '引力井',
    designation: '支援战斗机',
    series: 'LENS',
    sprite: 'astd_gravwell_interceptor.png',
    bloom: 'astd_gravwell_interceptor_bloom.png',
  },
  {
    id: 'astd_zw_103_fighter',
    name: '牵丝',
    designation: '重型战斗机',
    series: 'LENS',
    sprite: 'astd_zw_103_fighter.png',
    bloom: 'astd_zw_103_fighter_bloom.png',
  },
]

export const shipById = new Map(ships.map((item) => [item.id, item]))

export const shipSources = [
  ...ships.flatMap((item) => [
    `/assets/ships/${item.sprite}`,
    `/assets/ships/${item.bloom}`,
    ...(item.wingOverlays ? item.wingOverlays.map((overlay) => `/assets/ships/${overlay}`) : []),
  ]),
  ...fighterWings.flatMap((wing) => [
    `/assets/ships/${wing.sprite}`,
    `/assets/ships/${wing.bloom}`,
  ]),
]
