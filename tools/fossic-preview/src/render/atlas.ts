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

const arcRows: { ids: [string, string]; height: number }[] = [
  { ids: ['astd_xc_001', 'astd_xc_102'], height: 516 },
  { ids: ['astd_xc_101', 'astd_xc_105'], height: 462 },
  { ids: ['astd_xc_002', 'astd_xc_103'], height: 438 },
  { ids: ['astd_xc_104', 'astd_lh_001'], height: 406 },
]

const lensRows: { ids: [string, string]; height: number }[] = [
  { ids: ['astd_zw_102', 'astd_zw_001'], height: 508 },
  { ids: ['astd_zw_002', 'astd_zw_103'], height: 462 },
  { ids: ['astd_zw_101', 'astd_lh_002'], height: 426 },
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

  drawDarkNebulaBackdrop(ctx, assets, visual, width, height, theme.accent)
  drawPosterMasthead(ctx, assets, width, visual, pageText, theme.accent, theme.border)

  const colW = 866
  const gapX = 28

  if (series === 'ARC') {
    const gapY = 28
    let cursorY = 276
    arcRows.forEach((row) => {
      row.ids.forEach((id, colIndex) => {
        const ship = shipById.get(id)
        const cardText = settings.content.cards[id]
        if (!ship || !cardText) throw new Error(`图鉴缺少舰体数据: ${id}`)
        drawShipBlueprintCard(
          ctx,
          assets,
          ship,
          cardText,
          {
            x: 80 + colIndex * (colW + gapX),
            y: cursorY,
            w: colW,
            h: row.height,
          },
          settings,
          layoutKey,
        )
      })
      cursorY += row.height + gapY
    })

    drawPosterFooter(ctx, width, 2218, pageText.footerLeft, theme.accent)
  } else {
    const gapY = 26
    let cursorY = 276
    lensRows.forEach((row) => {
      row.ids.forEach((id, colIndex) => {
        const ship = shipById.get(id)
        const cardText = settings.content.cards[id]
        if (!ship || !cardText) throw new Error(`图鉴缺少舰体数据: ${id}`)
        drawShipBlueprintCard(
          ctx,
          assets,
          ship,
          cardText,
          {
            x: 80 + colIndex * (colW + gapX),
            y: cursorY,
            w: colW,
            h: row.height,
          },
          settings,
          layoutKey,
        )
      })
      cursorY += row.height + gapY
    })

    drawSectionHeader(
      ctx,
      width,
      1752,
      pageText.sectionPrimaryTag,
      pageText.sectionPrimaryTitle,
      theme.accent,
    )

    const wingW = 422
    const wingGap = 24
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
          y: 1808,
          w: wingW,
          h: 374,
        },
        settings,
        layoutKey,
      )
    })

    drawPosterFooter(ctx, width, 2218, pageText.footerLeft, theme.accent)
  }

  if (visual.showSafeArea) drawSafeArea(ctx, width, height, 36)
}
