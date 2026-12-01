import { fighterWings, ships } from './ships'
import { damageTypeLabels, weaponCategoryLabels, weaponSizeLabels, weapons } from './weapons'
import type { WeaponDamageType, WeaponIconSpec } from './weapons'

export interface PageTextConfig {
  kicker: string
  title: string
  sectionCapitalTitle: string
  sectionCruiserTitle: string
  sectionDestroyerTitle: string
  sectionFrigateTitle: string
  sectionPrimaryTag: string
  sectionPrimaryTitle: string
  sectionSecondaryTag: string
  sectionSecondaryTitle: string
  footerLeft: string
}

export interface CardTextConfig {
  headerLeft: string
  headerRight: string
  title: string
  subtitle: string
  badge: string
  caliper: string
  uniqueTag: string
}

export interface EditablePosterContent {
  pages: {
    atlasArc: PageTextConfig
    atlasLens: PageTextConfig
    atlasWeapons: PageTextConfig
  }
  cards: Record<string, CardTextConfig>
  weaponIcons: Record<string, WeaponIconSpec>
}

export const STORAGE_KEY = 'astd.fossic-preview.workspace.v3'

const defaultShipSpans: Record<string, string> = {
  astd_xc_001: '484 SU',
  astd_xc_002: '264 SU',
  astd_xc_101: '174 SU',
  astd_xc_102: '248 SU',
  astd_xc_103: '206 SU',
  astd_xc_104: '86 SU',
  astd_xc_105: '291 SU',
  astd_zw_001: '220 SU',
  astd_zw_002: '280 SU',
  astd_zw_101: '196 SU',
  astd_zw_102: '310 SU',
  astd_zw_103: '168 SU',
  astd_lh_001: '92 SU',
  astd_lh_002: '92 SU',
}

export function createDefaultContent(): EditablePosterContent {
  const cards: Record<string, CardTextConfig> = {}
  const weaponIcons: Record<string, WeaponIconSpec> = {}

  ships.forEach((ship) => {
    cards[ship.id] = {
      headerLeft: ship.id.toUpperCase(),
      headerRight: ship.series === 'ARC' ? '菀星设计局-星坠' : '菀星设计局-紫菀',
      title: ship.name,
      subtitle: ship.designation,
      badge: `战术系统 · ${ship.systemName}`,
      caliper: defaultShipSpans[ship.id] ?? '',
      uniqueTag: ship.unique ? '唯一舰船' : '',
    }
  })

  fighterWings.forEach((wing) => {
    cards[wing.id] = {
      headerLeft: wing.id.toUpperCase(),
      headerRight: '菀星设计局-紫菀',
      title: wing.name,
      subtitle: wing.designation,
      badge: '',
      caliper: '',
      uniqueTag: '',
    }
  })

  weapons.forEach((wpn) => {
    cards[wpn.id] = {
      headerLeft: `${weaponSizeLabels[wpn.size]} · ${weaponCategoryLabels[wpn.category]}`,
      headerRight: `${wpn.role} · ${wpn.range}su`,
      title: wpn.name,
      subtitle: '',
      badge: wpn.series === 'ARC' ? '菀星设计局-星坠' : '菀星设计局-紫菀',
      caliper: `${wpn.range} SU`,
      uniqueTag: '',
    }
    weaponIcons[wpn.id] = {
      damageType: wpn.damageType,
      ammoFeed: wpn.ammoFeed,
      empDamage: wpn.empDamage,
    }
  })

  return {
    pages: {
      atlasArc: {
        kicker: 'ASTERIA DIRECTORATE',
        title: '星坠设计 · 现役舰船图鉴',
        sectionCapitalTitle: '主力舰',
        sectionCruiserTitle: '巡洋舰',
        sectionDestroyerTitle: '驱逐舰',
        sectionFrigateTitle: '护卫舰',
        sectionPrimaryTag: '',
        sectionPrimaryTitle: '',
        sectionSecondaryTag: '',
        sectionSecondaryTitle: '',
        footerLeft: '星坠设计',
      },
      atlasLens: {
        kicker: 'ASTERIA DIRECTORATE',
        title: '紫菀设计 · 现役舰船图鉴',
        sectionCapitalTitle: '主力舰',
        sectionCruiserTitle: '巡洋舰',
        sectionDestroyerTitle: '驱逐舰',
        sectionFrigateTitle: '护卫舰',
        sectionPrimaryTag: '',
        sectionPrimaryTitle: '舰载无人战机联队',
        sectionSecondaryTag: '',
        sectionSecondaryTitle: '',
        footerLeft: '紫菀设计',
      },
      atlasWeapons: {
        kicker: 'ASTERIA DIRECTORATE',
        title: '菀星设计总局 · 现役武备图鉴',
        sectionCapitalTitle: '',
        sectionCruiserTitle: '',
        sectionDestroyerTitle: '',
        sectionFrigateTitle: '',
        sectionPrimaryTag: 'ARC',
        sectionPrimaryTitle: '星坠设计',
        sectionSecondaryTag: 'LENS',
        sectionSecondaryTitle: '紫菀设计 · 引力坍缩炮系列',
        footerLeft: '菀星设计总局',
      },
    },
    cards,
    weaponIcons,
  }
}

function mergeRecord<T extends object>(defaults: T, saved: unknown): T {
  if (!saved || typeof saved !== 'object') return { ...defaults }
  const out = { ...defaults }
  const rec = saved as Record<string, unknown>
  for (const key of Object.keys(defaults) as (keyof T)[]) {
    if (typeof rec[key as string] === typeof defaults[key]) {
      out[key] = rec[key as string] as T[keyof T]
    }
  }
  return out
}

const validDamageTypes = new Set<string>(Object.keys(damageTypeLabels))

export function mergeContentWithDefaults(saved: unknown): EditablePosterContent {
  const defaults = createDefaultContent()
  if (!saved || typeof saved !== 'object') return defaults
  const raw = saved as Record<string, unknown>
  const rawPages = (raw.pages && typeof raw.pages === 'object' ? raw.pages : {}) as Record<
    string,
    unknown
  >
  const rawCards = (raw.cards && typeof raw.cards === 'object' ? raw.cards : {}) as Record<
    string,
    unknown
  >
  const rawWeaponIcons = (
    raw.weaponIcons && typeof raw.weaponIcons === 'object' ? raw.weaponIcons : {}
  ) as Record<string, unknown>

  const mergedCards: Record<string, CardTextConfig> = {}
  for (const [id, defCard] of Object.entries(defaults.cards)) {
    mergedCards[id] = mergeRecord(defCard, rawCards[id])
  }

  const mergedIcons: Record<string, WeaponIconSpec> = {}
  for (const [id, defIcon] of Object.entries(defaults.weaponIcons)) {
    const candidate = mergeRecord(defIcon, rawWeaponIcons[id])
    mergedIcons[id] = {
      damageType: validDamageTypes.has(candidate.damageType)
        ? (candidate.damageType as WeaponDamageType)
        : defIcon.damageType,
      ammoFeed: Boolean(candidate.ammoFeed),
      empDamage: Boolean(candidate.empDamage),
    }
  }

  return {
    pages: {
      atlasArc: mergeRecord(defaults.pages.atlasArc, rawPages.atlasArc),
      atlasLens: mergeRecord(defaults.pages.atlasLens, rawPages.atlasLens),
      atlasWeapons: mergeRecord(defaults.pages.atlasWeapons, rawPages.atlasWeapons),
    },
    cards: mergedCards,
    weaponIcons: mergedIcons,
  }
}
