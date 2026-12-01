import { weapons } from '../data/weapons'
import {
  drawPosterFooter,
  drawPosterMasthead,
  drawSectionHeader,
  drawWeaponBlueprintCard,
} from './blueprintCard'
import {
  colors,
  drawDarkNebulaBackdrop,
  drawSafeArea,
  getActiveVisual,
  layoutSpecs,
  seriesThemes,
} from './shared'
import type { ImageAssets, PosterSettings } from './shared'

export function drawWeaponsAtlas(
  ctx: CanvasRenderingContext2D,
  assets: ImageAssets,
  settings: PosterSettings,
): void {
  const { width, height } = layoutSpecs.atlasWeapons
  const visual = getActiveVisual(settings, 'atlasWeapons')
  const pageText = settings.content.pages.atlasWeapons

  drawDarkNebulaBackdrop(ctx, assets, visual, width, height, colors.neutralAccent, 'atlasWeapons')
  drawPosterMasthead(
    ctx,
    assets,
    width,
    visual,
    pageText,
    colors.arc,
    'rgba(116, 150, 204, 0.46)',
  )

  const arcWeapons = weapons.filter((w) => w.series === 'ARC')
  const lensWeapons = weapons.filter((w) => w.series === 'LENS')

  // 上半区: 星坠设计 9 型现役武备 (3x3)
  drawSectionHeader(
    ctx,
    width,
    274,
    pageText.sectionPrimaryTag,
    pageText.sectionPrimaryTitle,
    seriesThemes.ARC.accent,
  )

  const arcCols = 3
  const arcCardW = 570
  const arcCardH = 296
  const arcGapX = 25
  const arcGapY = 22

  arcWeapons.forEach((weapon, index) => {
    const cardText = settings.content.cards[weapon.id]
    if (!cardText) throw new Error(`缺少武器文本配置: ${weapon.id}`)
    const col = index % arcCols
    const row = Math.floor(index / arcCols)
    drawWeaponBlueprintCard(
      ctx,
      assets,
      weapon,
      cardText,
      {
        x: 80 + col * (arcCardW + arcGapX),
        y: 328 + row * (arcCardH + arcGapY),
        w: arcCardW,
        h: arcCardH,
      },
      settings,
    )
  })

  // 下半区: 紫菀设计 引力坍缩炮系列 4 型 (1x4)
  drawSectionHeader(
    ctx,
    width,
    1296,
    pageText.sectionSecondaryTag,
    pageText.sectionSecondaryTitle,
    seriesThemes.LENS.accent,
  )

  const lensCardW = 422
  const lensCardH = 352
  const lensGapX = 24
  lensWeapons.forEach((weapon, index) => {
    const cardText = settings.content.cards[weapon.id]
    if (!cardText) throw new Error(`缺少武器文本配置: ${weapon.id}`)
    drawWeaponBlueprintCard(
      ctx,
      assets,
      weapon,
      cardText,
      {
        x: 80 + index * (lensCardW + lensGapX),
        y: 1350,
        w: lensCardW,
        h: lensCardH,
      },
      settings,
    )
  })

  drawPosterFooter(ctx, width, 1738, pageText.footerLeft, colors.neutralAccent)

  if (visual.showSafeArea) drawSafeArea(ctx, width, height, 36)
}
