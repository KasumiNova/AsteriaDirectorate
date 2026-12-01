import { fighterWings, shipById } from '../data/ships'
import type { ShipSeries } from '../data/ships'
import {
  drawFighterBlueprintCard,
  drawPosterFooter,
  drawPosterMasthead,
  drawSectionHeader,
  drawShipBlueprintCard,
} from './blueprintCard'
import {
  drawDarkNebulaBackdrop,
  drawSafeArea,
  getActiveVisual,
  layoutSpecs,
  seriesThemes,
} from './shared'
import type { ImageAssets, PosterSettings } from './shared'

type ClassSectionTitleKey =
  | 'sectionCapitalTitle'
  | 'sectionCruiserTitle'
  | 'sectionDestroyerTitle'
  | 'sectionFrigateTitle'

interface AtlasClassSection {
  titleKey: ClassSectionTitleKey
  ids: string[]
  rowHeight: number
}

const arcSections: AtlasClassSection[] = [
  { titleKey: 'sectionCapitalTitle', ids: ['astd_xc_001', 'astd_xc_102'], rowHeight: 508 },
  { titleKey: 'sectionCruiserTitle', ids: ['astd_xc_101', 'astd_xc_105'], rowHeight: 456 },
  { titleKey: 'sectionDestroyerTitle', ids: ['astd_xc_002', 'astd_xc_103'], rowHeight: 432 },
  { titleKey: 'sectionFrigateTitle', ids: ['astd_xc_104', 'astd_lh_001'], rowHeight: 400 },
]

const lensSections: AtlasClassSection[] = [
  { titleKey: 'sectionCapitalTitle', ids: ['astd_zw_102'], rowHeight: 496 },
  { titleKey: 'sectionCruiserTitle', ids: ['astd_zw_001', 'astd_zw_002'], rowHeight: 452 },
  { titleKey: 'sectionDestroyerTitle', ids: ['astd_zw_101', 'astd_zw_103'], rowHeight: 424 },
  { titleKey: 'sectionFrigateTitle', ids: ['astd_lh_002'], rowHeight: 392 },
]

export function drawAtlas(
  ctx: CanvasRenderingContext2D,
  assets: ImageAssets,
  settings: PosterSettings,
  series: ShipSeries,
): void {
  const layoutKey = series === 'ARC' ? 'atlasArc' : 'atlasLens'
  const { width, height } = layoutSpecs[layoutKey]
  const theme = seriesThemes[series]
  const visual = getActiveVisual(settings, layoutKey)
  const pageText = settings.content.pages[layoutKey]

  drawDarkNebulaBackdrop(ctx, assets, visual, width, height, theme.accent, layoutKey)
  drawPosterMasthead(ctx, assets, width, visual, pageText, theme.accent, theme.border)

  const colW = 866
  const gapX = 28
  const rowGapY = 24
  const sectionHeaderStep = 54
  const sectionGapY = 32
  const sections = series === 'ARC' ? arcSections : lensSections

  let cursorY = 276

  sections.forEach((section, sectionIndex) => {
    const title = pageText[section.titleKey].trim()
    if (title) {
      drawSectionHeader(ctx, width, cursorY, '', title, theme.accent)
      cursorY += sectionHeaderStep
    }

    for (let offset = 0; offset < section.ids.length; offset += 2) {
      const rowIds = section.ids.slice(offset, offset + 2)
      const isSingle = rowIds.length === 1
      rowIds.forEach((id, colIndex) => {
        const ship = shipById.get(id)
        const cardText = settings.content.cards[id]
        if (!ship || !cardText) throw new Error(`图鉴缺少舰体数据: ${id}`)
        const cardX = isSingle ? Math.round((width - colW) * 0.5) : 80 + colIndex * (colW + gapX)
        drawShipBlueprintCard(
          ctx,
          assets,
          ship,
          cardText,
          {
            x: cardX,
            y: cursorY,
            w: colW,
            h: section.rowHeight,
          },
          settings,
          layoutKey,
        )
      })
      cursorY += section.rowHeight
      if (offset + 2 < section.ids.length) {
        cursorY += rowGapY
      }
    }

    const hasNextSection = sectionIndex < sections.length - 1 || series === 'LENS'
    if (hasNextSection) {
      cursorY += sectionGapY
    }
  })

  if (series === 'LENS') {
    const hasWingHeader =
      Boolean(pageText.sectionPrimaryTag.trim()) || Boolean(pageText.sectionPrimaryTitle.trim())
    if (hasWingHeader) {
      drawSectionHeader(
        ctx,
        width,
        cursorY,
        pageText.sectionPrimaryTag,
        pageText.sectionPrimaryTitle,
        theme.accent,
      )
      cursorY += sectionHeaderStep
    }

    const wingW = 422
    const wingGap = 24
    const wingH = 368
    fighterWings.forEach((wing, index) => {
      const cardText = settings.content.cards[wing.id]
      if (!cardText) throw new Error(`图鉴缺少战机文本配置: ${wing.id}`)
      drawFighterBlueprintCard(
        ctx,
        assets,
        wing,
        cardText,
        {
          x: 80 + index * (wingW + wingGap),
          y: cursorY,
          w: wingW,
          h: wingH,
        },
        settings,
        layoutKey,
      )
    })
    cursorY += wingH
  }

  const footerY = Math.max(cursorY + 36, height - 102)
  drawPosterFooter(ctx, width, footerY, pageText.footerLeft, theme.accent)

  if (visual.showSafeArea) drawSafeArea(ctx, width, height, 36)
}
