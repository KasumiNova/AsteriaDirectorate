import type { CardTextConfig, PageTextConfig } from '../data/contentStore'
import type { FighterWing, Ship } from '../data/ships'
import {
  AMMO_FEEDER_ICON_PATH,
  EMP_EMITTER_ICON_PATH,
  damageTypeIconPaths,
} from '../data/weapons'
import type { WeaponItem } from '../data/weapons'
import { drawShip } from './drawShip'
import {
  chamferPath,
  colors,
  drawAsteriaStar,
  drawFittedText,
  drawTrackedText,
  fitRegularText,
  getActiveVisual,
  getBlueprintCanvas,
  getLuminanceAlphaIcon,
  measureVerticalBox,
  seriesThemes,
  setFont,
} from './shared'
import type {
  ImageAssets,
  LayoutVisualSettings,
  PosterLayout,
  PosterSettings,
  SeriesTheme,
} from './shared'

export interface CardRect {
  x: number
  y: number
  w: number
  h: number
}

interface OrnamentPalette {
  primary: string
  secondary: string
  borderAccent: string
  innerFrame: string
  bracketStroke: string
  cornerSheen: string
  headerStripe: string
  headerLeftColor: string
  headerRightColor: string
  badgeTextColor: string
  coreGlowInner: string
  ringOuter: string
  datumStroke: string
  caliperColor: string
}

const weaponCompositeCache = new Map<string, HTMLCanvasElement>()

function resolveOrnamentPalette(theme: SeriesTheme, isUnique: boolean): OrnamentPalette {
  if (isUnique) {
    return {
      primary: colors.gold,
      secondary: theme.accent,
      borderAccent: colors.goldBorder,
      innerFrame: 'rgba(230, 200, 140, 0.2)',
      bracketStroke: 'rgba(230, 200, 140, 0.72)',
      cornerSheen: 'rgba(230, 200, 140, 0.055)',
      headerStripe: 'rgba(230, 200, 140, 0.075)',
      headerLeftColor: '#f6ebd2',
      headerRightColor: colors.gold,
      badgeTextColor: '#f3dfb4',
      coreGlowInner: colors.goldSoft,
      ringOuter: 'rgba(230, 200, 140, 0.28)',
      datumStroke: 'rgba(230, 200, 140, 0.34)',
      caliperColor: colors.gold,
    }
  }
  return {
    primary: theme.accent,
    secondary: theme.lineTint,
    borderAccent: theme.border,
    innerFrame: theme.accentRing,
    bracketStroke: theme.accentBracket,
    cornerSheen: theme.accentFaint,
    headerStripe: theme.accentFaint,
    headerLeftColor: colors.paper,
    headerRightColor: theme.accent,
    badgeTextColor: theme.accent,
    coreGlowInner: theme.accentSoft,
    ringOuter: theme.accentRing,
    datumStroke: theme.accentRing,
    caliperColor: theme.accent,
  }
}

function drawCardGrid(ctx: CanvasRenderingContext2D, rect: CardRect, step = 44): void {
  ctx.save()
  ctx.strokeStyle = 'rgba(135, 170, 225, 0.08)'
  ctx.lineWidth = 1.3
  for (let gx = rect.x + step; gx < rect.x + rect.w; gx += step) {
    ctx.beginPath()
    ctx.moveTo(gx, rect.y)
    ctx.lineTo(gx, rect.y + rect.h)
    ctx.stroke()
  }
  for (let gy = rect.y + step; gy < rect.y + rect.h; gy += step) {
    ctx.beginPath()
    ctx.moveTo(rect.x, gy)
    ctx.lineTo(rect.x + rect.w, gy)
    ctx.stroke()
  }
  ctx.restore()
}

function drawSpanCaliper(
  ctx: CanvasRenderingContext2D,
  x: number,
  centerY: number,
  spanHeight: number,
  label: string,
  color: string,
  fontSize: number,
): void {
  const trimmed = label.trim()
  if (!trimmed) return
  const half = Math.max(22, spanHeight / 2)
  const clampedSize = Math.max(8, Math.min(26, fontSize || 13))
  const labelOffset = Math.round(clampedSize * 0.72 + 6)
  ctx.save()
  ctx.strokeStyle = color
  ctx.globalAlpha = 0.65
  ctx.lineWidth = 2
  ctx.beginPath()
  ctx.moveTo(x - 7, centerY - half)
  ctx.lineTo(x + 7, centerY - half)
  ctx.moveTo(x, centerY - half)
  ctx.lineTo(x, centerY + half)
  ctx.moveTo(x - 7, centerY + half)
  ctx.lineTo(x + 7, centerY + half)
  ctx.stroke()

  ctx.translate(x + labelOffset, centerY)
  ctx.rotate(Math.PI / 2)
  ctx.textAlign = 'center'
  ctx.fillStyle = color
  ctx.globalAlpha = 0.9
  setFont(ctx, clampedSize)
  ctx.fillText(trimmed, 0, 0, Math.max(52, half * 2 + 44))
  ctx.restore()
}

function resolveCardAlpha(visual: LayoutVisualSettings): {
  bodyAlpha: number
  headerAlpha: number
  footerAlpha: number
} {
  const bodyAlpha = Math.max(0.1, Math.min(0.96, visual.cardOpacity / 100))
  const headerAlpha = Math.min(0.94, bodyAlpha + 0.28)
  const footerAlpha = Math.min(0.94, bodyAlpha + 0.26)
  return { bodyAlpha, headerAlpha, footerAlpha }
}

/** 暗色切角海报总铭牌: 支持自定义眉标上下位置、眉标字号与主标题字号 */
export function drawPosterMasthead(
  ctx: CanvasRenderingContext2D,
  assets: ImageAssets,
  width: number,
  visual: LayoutVisualSettings,
  pageText: PageTextConfig,
  accent: string,
  borderColor: string,
): void {
  const x = 80
  const y = 72
  const w = width - 160
  const h = 172
  const { bodyAlpha } = resolveCardAlpha(visual)
  const mastheadAlpha = Math.min(0.9, bodyAlpha + 0.22)

  ctx.save()
  chamferPath(ctx, x, y, w, h, 20)
  ctx.fillStyle = `rgba(${colors.cardRgb}, ${mastheadAlpha})`
  ctx.fill()
  ctx.clip()

  const topBar = ctx.createLinearGradient(x, y, x + w, y)
  topBar.addColorStop(0, accent)
  topBar.addColorStop(0.55, 'rgba(130, 155, 200, 0.22)')
  topBar.addColorStop(1, accent)
  ctx.fillStyle = topBar
  ctx.fillRect(x, y, w, 4)

  const flag = assets.get('/assets/faction_flag.png')
  if (!flag) throw new Error('缺少势力旗帜贴图: /assets/faction_flag.png')
  const flagW = 200
  const flagH = 125
  const flagX = x + 26
  const flagY = y + Math.round((h - flagH) / 2)
  ctx.save()
  ctx.globalAlpha = 0.92
  ctx.drawImage(flag, flagX, flagY, flagW, flagH)
  ctx.strokeStyle = borderColor
  ctx.lineWidth = 2
  ctx.strokeRect(flagX, flagY, flagW, flagH)
  ctx.restore()

  drawAsteriaStar(ctx, x + w - 84, y + h / 2, 42, 'rgba(220, 232, 255, 0.08)')
  drawAsteriaStar(ctx, x + w - 84, y + h / 2, 20, accent, colors.obsidian)

  const kicker = pageText.kicker.trim()
  const title = pageText.title.trim()
  const textX = flagX + flagW + 34
  const maxTextW = w - (flagW + 200)

  let kickerSize = Math.max(12, Math.min(40, visual.eyebrowFontSize || 18))
  let titleSize = Math.max(32, Math.min(96, visual.titleFontSize || 60))

  if (kicker && title && kickerSize + titleSize > 118) {
    const budgetScale = 118 / (kickerSize + titleSize)
    kickerSize *= budgetScale
    titleSize *= budgetScale
  }

  let kickerTracking = Math.max(1.2, kickerSize * 0.16)
  if (kicker) {
    setFont(ctx, kickerSize)
    const rawKickerW =
      ctx.measureText(kicker).width + Math.max(0, Array.from(kicker).length - 1) * kickerTracking
    if (rawKickerW > maxTextW && rawKickerW > 0) {
      const ratio = maxTextW / rawKickerW
      kickerSize = Math.max(11, kickerSize * ratio)
      kickerTracking *= ratio
    }
  }

  setFont(ctx, kickerSize)
  const kickerBox = measureVerticalBox(ctx, kicker, kickerSize)

  const fittedTitleSize = title ? fitRegularText(ctx, title, titleSize, maxTextW, 20) : titleSize
  setFont(ctx, fittedTitleSize)
  const titleBox = measureVerticalBox(ctx, title, fittedTitleSize)

  if (kicker && title) {
    const gap = Math.round(Math.max(12, Math.min(20, (kickerBox.height + titleBox.height) * 0.22)))
    const totalH = kickerBox.height + gap + titleBox.height
    const topY = y + (h - totalH) * 0.5

    if (visual.eyebrowPosition === 'below') {
      const titleBaseline = topY + titleBox.ascent
      const kickerBaseline = topY + titleBox.height + gap + kickerBox.ascent

      ctx.fillStyle = colors.paper
      setFont(ctx, fittedTitleSize)
      ctx.fillText(title, textX - 2, titleBaseline, maxTextW)

      ctx.fillStyle = accent
      setFont(ctx, kickerSize)
      drawTrackedText(ctx, kicker, textX, kickerBaseline, kickerTracking)
    } else {
      const kickerBaseline = topY + kickerBox.ascent
      const titleBaseline = topY + kickerBox.height + gap + titleBox.ascent

      ctx.fillStyle = accent
      setFont(ctx, kickerSize)
      drawTrackedText(ctx, kicker, textX, kickerBaseline, kickerTracking)

      ctx.fillStyle = colors.paper
      setFont(ctx, fittedTitleSize)
      ctx.fillText(title, textX - 2, titleBaseline, maxTextW)
    }
  } else if (title) {
    const titleBaseline = y + (h - titleBox.height) * 0.5 + titleBox.ascent
    ctx.fillStyle = colors.paper
    setFont(ctx, fittedTitleSize)
    ctx.fillText(title, textX - 2, titleBaseline, maxTextW)
  } else if (kicker) {
    const kickerBaseline = y + (h - kickerBox.height) * 0.5 + kickerBox.ascent
    ctx.fillStyle = accent
    setFont(ctx, kickerSize)
    drawTrackedText(ctx, kicker, textX, kickerBaseline, kickerTracking)
  }

  ctx.restore()

  ctx.save()
  chamferPath(ctx, x, y, w, h, 20)
  ctx.strokeStyle = borderColor
  ctx.lineWidth = 2.4
  ctx.stroke()
  ctx.restore()
}

export function drawSectionHeader(
  ctx: CanvasRenderingContext2D,
  width: number,
  y: number,
  tag: string,
  title: string,
  accent: string,
): void {
  const cleanTag = tag.trim()
  const cleanTitle = title.trim()
  if (!cleanTag && !cleanTitle) return

  ctx.save()
  let cursorX = 80
  if (cleanTag) {
    setFont(ctx, 16)
    const tagW = Math.max(76, ctx.measureText(cleanTag).width + 32)
    ctx.fillStyle = accent
    ctx.fillRect(cursorX, y + 4, tagW, 32)
    ctx.fillStyle = colors.obsidian
    ctx.textAlign = 'center'
    ctx.fillText(cleanTag, cursorX + tagW / 2, y + 25)
    ctx.textAlign = 'left'
    cursorX += tagW + 18
  } else {
    ctx.fillStyle = accent
    ctx.fillRect(cursorX, y + 6, 8, 28)
    cursorX += 24
  }

  if (cleanTitle) {
    setFont(ctx, 27)
    ctx.fillStyle = colors.paper
    ctx.fillText(cleanTitle, cursorX, y + 29)
    cursorX += ctx.measureText(cleanTitle).width + 24
  }

  if (cursorX < width - 100) {
    ctx.strokeStyle = accent
    ctx.globalAlpha = 0.36
    ctx.lineWidth = 2
    ctx.beginPath()
    ctx.moveTo(cursorX, y + 20)
    ctx.lineTo(width - 80, y + 20)
    ctx.stroke()
  }
  ctx.restore()
}

/** 极简页脚: 移除右下角冗余编码小字 */
export function drawPosterFooter(
  ctx: CanvasRenderingContext2D,
  width: number,
  y: number,
  leftText: string,
  accent: string,
): void {
  ctx.save()
  ctx.strokeStyle = 'rgba(120, 148, 190, 0.28)'
  ctx.lineWidth = 2
  ctx.beginPath()
  ctx.moveTo(80, y)
  ctx.lineTo(width - 80, y)
  ctx.stroke()

  const maxFootW = width - 220
  if (leftText.trim()) {
    drawAsteriaStar(ctx, 94, y + 34, 10, accent)
    ctx.fillStyle = colors.muted
    setFont(ctx, 18)
    ctx.fillText(leftText.trim(), 118, y + 40, maxFootW)
  }
  ctx.restore()
}

interface CardTypographySpec {
  headerSize: number
  titleSize: number
  badgeSize: number
}

function drawCardHeaderAndFooter(
  ctx: CanvasRenderingContext2D,
  rect: CardRect,
  headerH: number,
  footerH: number,
  cardText: CardTextConfig,
  theme: SeriesTheme,
  palette: OrnamentPalette,
  headerAlpha: number,
  footerAlpha: number,
  typo: CardTypographySpec,
): void {
  // 顶栏: 斜向精密微纹、星徽与主题色/金辉渐变分隔线
  ctx.fillStyle = `rgba(${theme.headerRgb}, ${headerAlpha})`
  ctx.fillRect(rect.x, rect.y, rect.w, headerH)

  ctx.save()
  ctx.beginPath()
  ctx.rect(rect.x + rect.w * 0.45, rect.y, rect.w * 0.55, headerH - 2)
  ctx.clip()
  ctx.fillStyle = palette.headerStripe
  for (let sx = rect.x + rect.w * 0.45; sx < rect.x + rect.w + headerH; sx += 18) {
    ctx.beginPath()
    ctx.moveTo(sx, rect.y + headerH)
    ctx.lineTo(sx + 7, rect.y + headerH)
    ctx.lineTo(sx + 7 + headerH, rect.y)
    ctx.lineTo(sx + headerH, rect.y)
    ctx.closePath()
    ctx.fill()
  }
  ctx.restore()

  const hdrLine = ctx.createLinearGradient(rect.x, 0, rect.x + rect.w, 0)
  hdrLine.addColorStop(0, palette.primary)
  hdrLine.addColorStop(0.35, palette.secondary)
  hdrLine.addColorStop(0.82, palette.secondary)
  hdrLine.addColorStop(1, palette.primary)
  ctx.fillStyle = hdrLine
  ctx.fillRect(rect.x, rect.y + headerH - 2.2, rect.w, 2.2)

  const headerSize = Math.max(9, Math.min(28, typo.headerSize || 15))
  const starR = Math.max(5.2, Math.min(9.5, headerSize * 0.48))
  const leftTextX = rect.x + 20 + Math.round(starR * 2.2)
  const availHeaderSpan = Math.max(120, rect.w - (leftTextX - rect.x) - 24)
  const leftMaxW = cardText.headerRight.trim() ? availHeaderSpan * 0.56 : availHeaderSpan
  const rightMaxW = cardText.headerLeft.trim() ? availHeaderSpan * 0.42 : availHeaderSpan

  if (cardText.headerLeft.trim()) {
    drawAsteriaStar(ctx, rect.x + 18 + starR * 0.65, rect.y + headerH * 0.5, starR, palette.primary, colors.obsidian)
    const fittedLeft = fitRegularText(ctx, cardText.headerLeft.trim(), headerSize, leftMaxW, 9)
    setFont(ctx, fittedLeft)
    const lBox = measureVerticalBox(ctx, cardText.headerLeft.trim(), fittedLeft)
    ctx.fillStyle = palette.headerLeftColor
    ctx.fillText(
      cardText.headerLeft.trim(),
      leftTextX,
      rect.y + (headerH - lBox.height) * 0.5 + lBox.ascent,
      leftMaxW,
    )
  }
  if (cardText.headerRight.trim()) {
    const fittedRight = fitRegularText(ctx, cardText.headerRight.trim(), headerSize, rightMaxW, 9)
    setFont(ctx, fittedRight)
    const rBox = measureVerticalBox(ctx, cardText.headerRight.trim(), fittedRight)
    ctx.textAlign = 'right'
    ctx.fillStyle = palette.headerRightColor
    ctx.fillText(
      cardText.headerRight.trim(),
      rect.x + rect.w - 20,
      rect.y + (headerH - rBox.height) * 0.5 + rBox.ascent,
      rightMaxW,
    )
    ctx.textAlign = 'left'
  }

  // 底栏: 双竖向导标柱、切角铭牌与自适应字号标题
  const footY = rect.y + rect.h - footerH
  ctx.fillStyle = `rgba(${colors.footerRgb}, ${footerAlpha})`
  ctx.fillRect(rect.x, footY, rect.w, footerH)

  const footLine = ctx.createLinearGradient(rect.x, 0, rect.x + rect.w, 0)
  footLine.addColorStop(0, palette.borderAccent)
  footLine.addColorStop(0.5, theme.border)
  footLine.addColorStop(1, palette.borderAccent)
  ctx.fillStyle = footLine
  ctx.fillRect(rect.x, footY, rect.w, 2)

  const badge = cardText.badge.trim()
  let maxTitleW = rect.w - 54
  if (badge) {
    const reqBadgeSize = Math.max(9, Math.min(28, typo.badgeSize || 15))
    const maxBadgeW = rect.w * 0.46
    const fittedBadgeSize = fitRegularText(ctx, badge, reqBadgeSize, maxBadgeW - 24, 9)
    setFont(ctx, fittedBadgeSize)
    const bBox = measureVerticalBox(ctx, badge, fittedBadgeSize)
    const badgeH = Math.min(footerH - 12, Math.max(28, Math.round(fittedBadgeSize * 1.95)))
    const badgeW = Math.min(
      maxBadgeW,
      Math.max(76, ctx.measureText(badge).width + Math.round(fittedBadgeSize * 1.8)),
    )
    const badgeX = rect.x + rect.w - badgeW - 18
    const badgeY = footY + Math.round((footerH - badgeH) / 2)

    chamferPath(ctx, badgeX, badgeY, badgeW, badgeH, [6, 0, 6, 0])
    ctx.fillStyle = theme.tagBg
    ctx.fill()
    ctx.strokeStyle = palette.borderAccent
    ctx.lineWidth = 1.4
    ctx.stroke()
    ctx.fillStyle = palette.primary
    ctx.fillRect(badgeX + 6, badgeY, Math.min(24, badgeW * 0.35), 2)

    ctx.fillStyle = palette.badgeTextColor
    ctx.textAlign = 'center'
    setFont(ctx, fittedBadgeSize)
    ctx.fillText(
      badge,
      badgeX + badgeW / 2,
      badgeY + (badgeH - bBox.height) * 0.5 + bBox.ascent,
      badgeW - 14,
    )
    ctx.textAlign = 'left'
    maxTitleW = badgeX - rect.x - 50
  }

  const reqTitleSize = Math.max(12, Math.min(54, typo.titleSize || 30))
  const barH = Math.min(footerH - 16, Math.max(20, Math.round(reqTitleSize * 0.88)))
  const barY = footY + Math.round((footerH - barH) / 2)
  ctx.fillStyle = palette.primary
  ctx.fillRect(rect.x + 16, barY, 3, barH)
  ctx.fillStyle = palette.secondary
  ctx.fillRect(rect.x + 22, barY + 4, 2, Math.max(10, barH - 8))

  const titleX = rect.x + 32
  const mainTitle = cardText.title.trim()
  const sub = cardText.subtitle.trim()
  const combined = mainTitle && sub ? `${mainTitle}  ·  ${sub}` : mainTitle || sub
  if (combined) {
    const safeMaxW = Math.max(72, maxTitleW)
    const fittedTitle = fitRegularText(ctx, combined, reqTitleSize, safeMaxW, 13)
    setFont(ctx, fittedTitle)
    const tBox = measureVerticalBox(ctx, combined, fittedTitle)
    drawFittedText(
      ctx,
      combined,
      titleX,
      footY + (footerH - tBox.height) * 0.5 + tBox.ascent,
      fittedTitle,
      safeMaxW,
      colors.paper,
      13,
    )
  }
}

/** 通用卡片视窗精工装饰层: 普通卡仅保留主题色框体/折角/蓝图角标，星轨相关装饰仅用于唯一舰船 */
function drawCardViewportOrnaments(
  ctx: CanvasRenderingContext2D,
  rect: CardRect,
  bodyTop: number,
  bodyH: number,
  subjectX: number,
  centerY: number,
  ringR: number,
  subjectHalfW: number,
  bpX: number,
  bpW: number,
  bpH: number,
  showAnnotations: boolean,
  theme: SeriesTheme,
  palette: OrnamentPalette,
  showAstrolabe: boolean,
  compact = false,
): void {
  ctx.save()

  // 1. 右上与左下斜切微光暗纹角饰
  const sheenSpan = compact ? 86 : 124
  ctx.fillStyle = palette.cornerSheen
  ctx.beginPath()
  ctx.moveTo(rect.x + rect.w - sheenSpan, bodyTop)
  ctx.lineTo(rect.x + rect.w, bodyTop)
  ctx.lineTo(rect.x + rect.w, bodyTop + sheenSpan)
  ctx.closePath()
  ctx.fill()

  const sheenBottom = compact ? 74 : 106
  ctx.beginPath()
  ctx.moveTo(rect.x, bodyTop + bodyH - sheenBottom)
  ctx.lineTo(rect.x, bodyTop + bodyH)
  ctx.lineTo(rect.x + sheenBottom, bodyTop + bodyH)
  ctx.closePath()
  ctx.fill()

  // 2. 内嵌细线框与四角精工校准直角
  const inPad = compact ? 7 : 10
  ctx.strokeStyle = palette.innerFrame
  ctx.lineWidth = 1
  chamferPath(
    ctx,
    rect.x + inPad,
    bodyTop + inPad,
    rect.w - inPad * 2,
    bodyH - inPad * 2,
    compact ? 8 : 10,
  )
  ctx.stroke()

  const bPad = compact ? 11 : 15
  const brk = compact ? 16 : 22
  const bx0 = rect.x + bPad
  const by0 = bodyTop + bPad
  const bx1 = rect.x + rect.w - bPad
  const by1 = bodyTop + bodyH - bPad
  ctx.strokeStyle = palette.bracketStroke
  ctx.lineWidth = compact ? 1.7 : 2
  ctx.beginPath()
  ctx.moveTo(bx0, by0 + brk)
  ctx.lineTo(bx0, by0)
  ctx.lineTo(bx0 + brk, by0)
  ctx.moveTo(bx1 - brk, by0)
  ctx.lineTo(bx1, by0)
  ctx.lineTo(bx1, by0 + brk)
  ctx.moveTo(bx0, by1 - brk)
  ctx.lineTo(bx0, by1)
  ctx.lineTo(bx0 + brk, by1)
  ctx.moveTo(bx1 - brk, by1)
  ctx.lineTo(bx1, by1)
  ctx.lineTo(bx1, by1 - brk)
  ctx.stroke()

  // 3. 背景柔光与唯一舰船专属天体星轨环
  const glowRadius = showAstrolabe ? ringR * 1.2 : Math.max(rect.w * 0.32, bodyH * 0.56)
  const coreGlow = ctx.createRadialGradient(subjectX, centerY, 8, subjectX, centerY, glowRadius)
  if (showAstrolabe) {
    coreGlow.addColorStop(0, palette.coreGlowInner)
    coreGlow.addColorStop(0.58, theme.accentSoft)
  } else {
    coreGlow.addColorStop(0, theme.accentSoft)
  }
  coreGlow.addColorStop(1, 'rgba(0, 0, 0, 0)')
  ctx.fillStyle = coreGlow
  ctx.fillRect(rect.x, bodyTop, rect.w, bodyH)

  if (showAstrolabe) {
    ctx.save()
    ctx.translate(subjectX, centerY)
    ctx.strokeStyle = palette.ringOuter
    ctx.lineWidth = compact ? 1.2 : 1.4
    ctx.beginPath()
    ctx.arc(0, 0, ringR, 0, Math.PI * 2)
    ctx.stroke()

    const innerR = ringR * 0.78
    const segs = 8
    const step = (Math.PI * 2) / segs
    ctx.strokeStyle = palette.secondary
    ctx.globalAlpha = 0.26
    ctx.lineWidth = compact ? 1.5 : 1.8
    for (let i = 0; i < segs; i += 1) {
      ctx.beginPath()
      ctx.arc(0, 0, innerR, i * step + 0.08, i * step + step * 0.62)
      ctx.stroke()
    }

    for (let t = 0; t < 16; t += 1) {
      ctx.save()
      ctx.rotate((t / 16) * Math.PI * 2)
      ctx.fillStyle = t % 2 === 0 ? palette.primary : palette.secondary
      ctx.globalAlpha = t % 4 === 0 ? 0.62 : 0.32
      ctx.fillRect(ringR - 2.5, -0.9, t % 4 === 0 ? (compact ? 8 : 10) : (compact ? 5 : 6), 1.8)
      ctx.restore()
    }
    ctx.restore()

    const starMajor = compact ? 4.8 : 6.2
    const starMinor = compact ? 4.2 : 5.5
    drawAsteriaStar(ctx, subjectX, centerY - ringR, starMajor, palette.primary)
    drawAsteriaStar(ctx, subjectX, centerY + ringR, starMajor, palette.primary)
    drawAsteriaStar(ctx, subjectX - ringR, centerY, starMinor, palette.secondary)
    drawAsteriaStar(ctx, subjectX + ringR, centerY, starMinor, palette.secondary)
  }

  // 4. 蓝图定界角标 (唯一舰船额外带星轨对准中轴)
  if (showAnnotations) {
    if (showAstrolabe) {
      const bridgeLeft = subjectX + Math.max(ringR, subjectHalfW) + (compact ? 10 : 12)
      const bridgeRight = bpX - bpW * 0.5 - (compact ? 11 : 14)
      if (bridgeRight - bridgeLeft > (compact ? 22 : 26)) {
        const midX = (bridgeLeft + bridgeRight) * 0.5
        const gapHalf = compact ? 10 : 12
        ctx.strokeStyle = palette.datumStroke
        ctx.lineWidth = 1.2
        ctx.beginPath()
        ctx.moveTo(bridgeLeft, centerY)
        ctx.lineTo(midX - gapHalf, centerY)
        ctx.moveTo(midX + gapHalf, centerY)
        ctx.lineTo(bridgeRight, centerY)
        ctx.stroke()
        drawAsteriaStar(ctx, midX, centerY, compact ? 6.2 : 7.5, palette.primary, colors.obsidian)
      }
    }

    const padX = compact ? 7 : 10
    const padY = compact ? 6 : 8
    const fx0 = bpX - bpW * 0.5 - padX
    const fy0 = centerY - bpH * 0.5 - padY
    const fx1 = bpX + bpW * 0.5 + padX
    const fy1 = centerY + bpH * 0.5 + padY
    const tick = compact ? 9 : 12
    ctx.strokeStyle = palette.secondary
    ctx.globalAlpha = 0.44
    ctx.lineWidth = compact ? 1.3 : 1.5
    ctx.beginPath()
    ctx.moveTo(fx0, fy0 + tick)
    ctx.lineTo(fx0, fy0)
    ctx.lineTo(fx0 + tick, fy0)
    ctx.moveTo(fx1 - tick, fy0)
    ctx.lineTo(fx1, fy0)
    ctx.lineTo(fx1, fy0 + tick)
    ctx.moveTo(fx0, fy1 - tick)
    ctx.lineTo(fx0, fy1)
    ctx.lineTo(fx0 + tick, fy1)
    ctx.moveTo(fx1 - tick, fy1)
    ctx.lineTo(fx1, fy1)
    ctx.lineTo(fx1, fy1 - tick)
    ctx.stroke()
  }

  ctx.restore()
}

function drawCardOuterBorder(
  ctx: CanvasRenderingContext2D,
  rect: CardRect,
  cut: number,
  theme: SeriesTheme,
  palette: OrnamentPalette,
  lineWidth: number,
): void {
  ctx.save()
  chamferPath(ctx, rect.x, rect.y, rect.w, rect.h, cut)
  const borderGrad = ctx.createLinearGradient(rect.x, rect.y, rect.x + rect.w, rect.y + rect.h)
  borderGrad.addColorStop(0, palette.borderAccent)
  borderGrad.addColorStop(0.32, theme.border)
  borderGrad.addColorStop(0.68, theme.border)
  borderGrad.addColorStop(1, palette.borderAccent)
  ctx.strokeStyle = borderGrad
  ctx.lineWidth = lineWidth
  ctx.stroke()
  ctx.restore()
}

function drawUniqueCornerPill(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  label: string,
  fontSize: number,
  palette: OrnamentPalette,
  isUnique: boolean,
): void {
  const text = label.trim()
  if (!text) return
  ctx.save()
  const reqSize = Math.max(9, Math.min(26, fontSize || 14))
  const fittedSize = fitRegularText(ctx, text, reqSize, 210, 9)
  setFont(ctx, fittedSize)
  const box = measureVerticalBox(ctx, text, fittedSize)
  const pillH = Math.max(25, Math.round(fittedSize * 1.95))
  const starR = Math.max(5.2, Math.min(8.5, fittedSize * 0.48))
  const textOffset = Math.round(starR * 2.4 + 12)
  const pillW = Math.min(260, Math.max(88, ctx.measureText(text).width + textOffset + 14))

  chamferPath(ctx, x, y, pillW, pillH, 6)
  ctx.fillStyle = 'rgba(6, 10, 20, 0.86)'
  ctx.fill()
  ctx.strokeStyle = palette.borderAccent
  ctx.lineWidth = 1.4
  ctx.stroke()

  drawAsteriaStar(ctx, x + 9 + starR * 0.85, y + pillH * 0.5, starR, palette.primary)
  ctx.fillStyle = isUnique ? '#f5e2ba' : colors.paper
  ctx.fillText(text, x + textOffset, y + (pillH - box.height) * 0.5 + box.ascent, pillW - textOffset - 10)
  ctx.restore()
}

/** 舰船切角工程蓝图展卡 */
export function drawShipBlueprintCard(
  ctx: CanvasRenderingContext2D,
  assets: ImageAssets,
  ship: Ship,
  cardText: CardTextConfig,
  rect: CardRect,
  settings: PosterSettings,
  layout: PosterLayout,
): void {
  const theme = seriesThemes[ship.series]
  const visual = getActiveVisual(settings, layout)
  const sprite = assets.get(`/assets/ships/${ship.sprite}`)
  if (!sprite) throw new Error(`图鉴缺少舰体主贴图: ${ship.id}`)

  const isUnique = Boolean(ship.unique)
  const palette = resolveOrnamentPalette(theme, isUnique)
  const { bodyAlpha, headerAlpha, footerAlpha } = resolveCardAlpha(visual)
  const headerH = Math.max(42, Math.round((visual.cardHeaderFontSize || 15) * 2.15))
  const footerH = Math.max(
    66,
    Math.round(
      Math.max((visual.cardTitleFontSize || 31) * 1.65, (visual.cardBadgeFontSize || 15) * 2.3),
    ),
  )
  const bodyTop = rect.y + headerH
  const bodyH = rect.h - headerH - footerH
  const centerY = bodyTop + bodyH * 0.5

  ctx.save()
  chamferPath(ctx, rect.x, rect.y, rect.w, rect.h, 18)
  ctx.fillStyle = `rgba(${colors.cardRgb}, ${bodyAlpha})`
  ctx.fill()
  ctx.clip()

  if (visual.showGrid) drawCardGrid(ctx, rect, 44)

  const shipX = visual.showAnnotations ? rect.x + rect.w * 0.31 : rect.x + rect.w * 0.5
  const maxBoxW = visual.showAnnotations ? rect.w * 0.4 : rect.w * 0.62
  const maxBoxH = bodyH * 0.82
  const naturalScale =
    ship.shipClass === 'FRIGATE' ? 1.68 : ship.shipClass === 'DESTROYER' ? 1.3 : 1.16
  const fitScale = Math.min(
    naturalScale,
    maxBoxW / sprite.naturalWidth,
    maxBoxH / sprite.naturalHeight,
  )
  const drawW = sprite.naturalWidth * fitScale
  const drawH = sprite.naturalHeight * fitScale
  const bpW = drawW * 1.06
  const bpH = drawH * 1.06
  const bpX = rect.x + rect.w * 0.71
  const ringR = Math.min(bodyH * 0.41, Math.max(84, Math.max(drawW, drawH) * 0.44))

  drawCardViewportOrnaments(
    ctx,
    rect,
    bodyTop,
    bodyH,
    shipX,
    centerY,
    ringR,
    drawW * 0.5,
    bpX,
    bpW,
    bpH,
    visual.showAnnotations,
    theme,
    palette,
    isUnique,
    false,
  )

  if (visual.showAnnotations) {
    const bp = getBlueprintCanvas(sprite, `ship:${ship.sprite}`, theme.lineTint)
    ctx.save()
    ctx.globalAlpha = isUnique ? 0.54 : 0.48
    ctx.drawImage(bp, bpX - bpW / 2, centerY - bpH / 2, bpW, bpH)
    ctx.restore()

    const maxCalX = rect.x + rect.w - Math.round((visual.cardCaliperFontSize || 13) * 1.3 + 22)
    const caliperX = Math.min(maxCalX, bpX + bpW / 2 + 22)
    drawSpanCaliper(
      ctx,
      caliperX,
      centerY,
      bpH,
      cardText.caliper,
      palette.caliperColor,
      visual.cardCaliperFontSize,
    )
  }

  const drawn = drawShip(ctx, ship, assets, {
    x: shipX,
    y: centerY,
    width: drawW,
    bloom: visual.bloom,
    halo: isUnique ? 0.28 : 0.23,
  })
  if (!drawn) throw new Error(`图鉴舰体绘制失败: ${ship.id}`)

  drawUniqueCornerPill(
    ctx,
    rect.x + 23,
    bodyTop + 21,
    cardText.uniqueTag,
    visual.cardCornerTagFontSize,
    palette,
    isUnique,
  )

  drawCardHeaderAndFooter(
    ctx,
    rect,
    headerH,
    footerH,
    cardText,
    theme,
    palette,
    headerAlpha,
    footerAlpha,
    {
      headerSize: visual.cardHeaderFontSize,
      titleSize: visual.cardTitleFontSize,
      badgeSize: visual.cardBadgeFontSize,
    },
  )
  ctx.restore()

  drawCardOuterBorder(ctx, rect, 18, theme, palette, isUnique ? 2.6 : 2.3)
}

/** 舰载战机联队紧凑切角蓝图卡 */
export function drawFighterBlueprintCard(
  ctx: CanvasRenderingContext2D,
  assets: ImageAssets,
  wing: FighterWing,
  cardText: CardTextConfig,
  rect: CardRect,
  settings: PosterSettings,
  layout: PosterLayout,
): void {
  const theme = seriesThemes[wing.series]
  const palette = resolveOrnamentPalette(theme, false)
  const visual = getActiveVisual(settings, layout)
  const sprite = assets.get(`/assets/ships/${wing.sprite}`)
  if (!sprite) throw new Error(`图鉴缺少战机贴图: ${wing.id}`)

  const { bodyAlpha, headerAlpha, footerAlpha } = resolveCardAlpha(visual)
  const headerH = Math.max(36, Math.round((visual.cardHeaderFontSize || 15) * 2.1))
  const footerH = Math.max(
    58,
    Math.round(
      Math.max((visual.fighterTitleFontSize || 24) * 1.7, (visual.cardBadgeFontSize || 15) * 2.2),
    ),
  )
  const bodyTop = rect.y + headerH
  const bodyH = rect.h - headerH - footerH
  const centerY = bodyTop + bodyH * 0.5

  ctx.save()
  chamferPath(ctx, rect.x, rect.y, rect.w, rect.h, 15)
  ctx.fillStyle = `rgba(${colors.cardRgb}, ${bodyAlpha})`
  ctx.fill()
  ctx.clip()

  if (visual.showGrid) drawCardGrid(ctx, rect, 36)

  const scale = Math.min(
    2.45,
    (rect.w * 0.34) / sprite.naturalWidth,
    (bodyH * 0.72) / sprite.naturalHeight,
  )
  const drawW = sprite.naturalWidth * scale
  const drawH = sprite.naturalHeight * scale
  const shipX = visual.showAnnotations ? rect.x + rect.w * 0.31 : rect.x + rect.w * 0.5
  const bpW = drawW * 1.08
  const bpH = drawH * 1.08
  const bpX = rect.x + rect.w * 0.71
  const ringR = Math.min(bodyH * 0.34, Math.max(54, Math.max(drawW, drawH) * 0.56))

  drawCardViewportOrnaments(
    ctx,
    rect,
    bodyTop,
    bodyH,
    shipX,
    centerY,
    ringR,
    drawW * 0.5,
    bpX,
    bpW,
    bpH,
    visual.showAnnotations,
    theme,
    palette,
    false,
    true,
  )

  if (visual.showAnnotations) {
    const bp = getBlueprintCanvas(sprite, `wing:${wing.sprite}`, theme.lineTint)
    ctx.save()
    ctx.globalAlpha = 0.48
    ctx.drawImage(bp, bpX - bpW / 2, centerY - bpH / 2, bpW, bpH)
    ctx.restore()

    if (cardText.caliper.trim()) {
      const maxCalX = rect.x + rect.w - Math.round((visual.cardCaliperFontSize || 13) * 1.3 + 18)
      drawSpanCaliper(
        ctx,
        maxCalX,
        centerY,
        bpH,
        cardText.caliper,
        palette.caliperColor,
        visual.cardCaliperFontSize,
      )
    }
  }

  const drawn = drawShip(ctx, wing, assets, {
    x: shipX,
    y: centerY,
    width: drawW,
    bloom: visual.bloom,
    halo: 0.22,
  })
  if (!drawn) throw new Error(`图鉴战机绘制失败: ${wing.id}`)

  drawCardHeaderAndFooter(
    ctx,
    rect,
    headerH,
    footerH,
    cardText,
    theme,
    palette,
    headerAlpha,
    footerAlpha,
    {
      headerSize: visual.cardHeaderFontSize,
      titleSize: visual.fighterTitleFontSize,
      badgeSize: visual.cardBadgeFontSize,
    },
  )
  ctx.restore()

  drawCardOuterBorder(ctx, rect, 15, theme, palette, 2.1)
}

/** 合成仅含武器主体与静态挂载弹头的离屏画布, 不叠加任何开火发光层 */
function buildWeaponBaseComposite(weapon: WeaponItem, assets: ImageAssets): HTMLCanvasElement {
  const cached = weaponCompositeCache.get(weapon.id)
  if (cached) return cached

  const base = assets.get(`/assets/weapons/${weapon.sprite}`)
  if (!base) throw new Error(`武备图鉴缺少主贴图: ${weapon.id}`)

  const pad = 20
  const cw = base.naturalWidth + pad * 2
  const ch = base.naturalHeight + pad * 2
  const canvas = document.createElement('canvas')
  canvas.width = cw
  canvas.height = ch
  const ctx = canvas.getContext('2d')
  if (!ctx) throw new Error('无法创建武器离屏合成画布')

  const cx = cw / 2
  const cy = ch / 2
  ctx.drawImage(base, cx - base.naturalWidth / 2, cy - base.naturalHeight / 2)

  if (weapon.missiles) {
    weapon.missiles.forEach((m) => {
      const mSprite = assets.get(`/assets/weapons/${m.sprite}`)
      if (!mSprite) throw new Error(`武备图鉴缺少挂载弹头贴图: ${m.sprite}`)
      const mx = cx + m.dx - mSprite.naturalWidth / 2
      const my = cy + m.dy - mSprite.naturalHeight / 2

      if (m.tint) {
        const tinted = document.createElement('canvas')
        tinted.width = mSprite.naturalWidth
        tinted.height = mSprite.naturalHeight
        const tctx = tinted.getContext('2d')
        if (!tctx) throw new Error('无法创建弹头染色画布')
        tctx.drawImage(mSprite, 0, 0)
        tctx.globalCompositeOperation = 'multiply'
        tctx.fillStyle = m.tint
        tctx.fillRect(0, 0, tinted.width, tinted.height)
        tctx.globalCompositeOperation = 'destination-in'
        tctx.drawImage(mSprite, 0, 0)
        ctx.drawImage(tinted, mx, my)
      } else {
        ctx.drawImage(mSprite, mx, my)
      }
    })
  }

  weaponCompositeCache.set(weapon.id, canvas)
  return canvas
}

/** 渲染武器卡视窗左上角纵向属性角标栏: 伤害类型 / 弹匣充能 / EMP 损坏 */
function drawWeaponTraitIcons(
  ctx: CanvasRenderingContext2D,
  assets: ImageAssets,
  weapon: WeaponItem,
  settings: PosterSettings,
  rect: CardRect,
  bodyTop: number,
  bodyH: number,
  theme: SeriesTheme,
): void {
  const iconSpec = settings.content.weaponIcons[weapon.id] ?? {
    damageType: weapon.damageType,
    ammoFeed: weapon.ammoFeed,
    empDamage: weapon.empDamage,
  }

  const dmgPath = damageTypeIconPaths[iconSpec.damageType]
  const rawDmg = assets.get(dmgPath)
  if (!rawDmg) throw new Error(`缺少伤害类型图标: ${dmgPath}`)

  const icons: (HTMLImageElement | HTMLCanvasElement)[] = [
    iconSpec.damageType === 'OTHER'
      ? getLuminanceAlphaIcon(rawDmg, 'dmg:other', '#9dd8ff')
      : rawDmg,
  ]

  if (iconSpec.ammoFeed) {
    const rawAmmo = assets.get(AMMO_FEEDER_ICON_PATH)
    if (!rawAmmo) throw new Error(`缺少弹匣/充能图标: ${AMMO_FEEDER_ICON_PATH}`)
    icons.push(getLuminanceAlphaIcon(rawAmmo, 'icon:ammo_feeder', '#9dd8ff'))
  }

  if (iconSpec.empDamage) {
    const rawEmp = assets.get(EMP_EMITTER_ICON_PATH)
    if (!rawEmp) throw new Error(`缺少 EMP 损坏图标: ${EMP_EMITTER_ICON_PATH}`)
    icons.push(getLuminanceAlphaIcon(rawEmp, 'icon:emp_emitter', '#9dd8ff'))
  }

  const availColH = Math.max(96, bodyH - 44)
  const boxGap = 6
  const boxSize = Math.min(40, Math.max(28, Math.floor((availColH - boxGap * 2) / 3)))
  const boxX = rect.x + 17
  const startY = bodyTop + 17

  ctx.save()
  ctx.imageSmoothingEnabled = true
  ctx.imageSmoothingQuality = 'high'

  icons.forEach((iconImg, idx) => {
    const by = startY + idx * (boxSize + boxGap)
    ctx.fillStyle = 'rgba(5, 9, 18, 0.78)'
    ctx.fillRect(boxX, by, boxSize, boxSize)

    ctx.strokeStyle = theme.border
    ctx.lineWidth = 1.3
    ctx.strokeRect(boxX, by, boxSize, boxSize)

    ctx.fillStyle = theme.accent
    ctx.fillRect(boxX, by, 8, 2)
    ctx.fillRect(boxX, by, 2, 8)

    const pad = Math.max(3, Math.round(boxSize * 0.1))
    ctx.drawImage(iconImg, boxX + pad, by + pad, boxSize - pad * 2, boxSize - pad * 2)
  })

  ctx.restore()
}

/** 现役武器切角工程蓝图展卡: 主题色精工框饰、主体贴图、正交线稿与左上角属性图标列 */
export function drawWeaponBlueprintCard(
  ctx: CanvasRenderingContext2D,
  assets: ImageAssets,
  weapon: WeaponItem,
  cardText: CardTextConfig,
  rect: CardRect,
  settings: PosterSettings,
): void {
  const theme = seriesThemes[weapon.series]
  const palette = resolveOrnamentPalette(theme, false)
  const visual = getActiveVisual(settings, 'atlasWeapons')
  const base = assets.get(`/assets/weapons/${weapon.sprite}`)
  if (!base) throw new Error(`武备图鉴缺少贴图: ${weapon.id}`)

  const comp = buildWeaponBaseComposite(weapon, assets)
  const { bodyAlpha, headerAlpha, footerAlpha } = resolveCardAlpha(visual)

  const headerH = Math.max(38, Math.round((visual.cardHeaderFontSize || 15) * 2.1))
  const footerH = Math.max(
    60,
    Math.round(
      Math.max((visual.cardTitleFontSize || 25) * 1.7, (visual.cardBadgeFontSize || 15) * 2.2),
    ),
  )
  const bodyTop = rect.y + headerH
  const bodyH = rect.h - headerH - footerH
  const centerY = bodyTop + bodyH * 0.5

  ctx.save()
  chamferPath(ctx, rect.x, rect.y, rect.w, rect.h, 16)
  ctx.fillStyle = `rgba(${colors.cardRgb}, ${bodyAlpha})`
  ctx.fill()
  ctx.clip()

  if (visual.showGrid) drawCardGrid(ctx, rect, 38)

  const scale = weapon.size === 'LARGE' ? 2.25 : weapon.size === 'MEDIUM' ? 2.5 : 2.85
  const drawW = comp.width * scale
  const drawH = comp.height * scale
  const wpnRatio = rect.w < 460 ? 0.375 : 0.355
  const wpnX = visual.showAnnotations ? rect.x + rect.w * wpnRatio : rect.x + rect.w * 0.54
  const bpW = drawW * 1.06
  const bpH = drawH * 1.06
  const bpX = rect.x + rect.w * 0.72
  const ringR = Math.min(bodyH * 0.35, rect.w < 460 ? 64 : 70)

  drawCardViewportOrnaments(
    ctx,
    rect,
    bodyTop,
    bodyH,
    wpnX,
    centerY,
    ringR,
    (base.naturalWidth * scale) * 0.5,
    bpX,
    bpW,
    bpH,
    visual.showAnnotations,
    theme,
    palette,
    false,
    true,
  )

  if (visual.showAnnotations) {
    const bp = getBlueprintCanvas(comp, `wpn:${weapon.id}`, theme.lineTint)
    ctx.save()
    ctx.globalAlpha = 0.5
    ctx.drawImage(bp, bpX - bpW / 2, centerY - bpH / 2, bpW, bpH)
    ctx.restore()

    const visSpanH = base.naturalHeight * scale
    const maxCalX = rect.x + rect.w - Math.round((visual.cardCaliperFontSize || 13) * 1.3 + 20)
    drawSpanCaliper(
      ctx,
      maxCalX,
      centerY,
      visSpanH,
      cardText.caliper,
      palette.caliperColor,
      visual.cardCaliperFontSize,
    )
  }

  ctx.save()
  ctx.imageSmoothingEnabled = true
  ctx.imageSmoothingQuality = 'high'
  const outputScale = Math.hypot(ctx.getTransform().a, ctx.getTransform().b)
  ctx.save()
  ctx.filter = `blur(${5.5 * outputScale}px) brightness(0)`
  ctx.globalAlpha = 0.62
  ctx.drawImage(comp, wpnX - drawW / 2 + 4, centerY - drawH / 2 + 8, drawW, drawH)
  ctx.restore()

  ctx.drawImage(comp, wpnX - drawW / 2, centerY - drawH / 2, drawW, drawH)
  ctx.restore()

  drawWeaponTraitIcons(ctx, assets, weapon, settings, rect, bodyTop, bodyH, theme)

  drawCardHeaderAndFooter(
    ctx,
    rect,
    headerH,
    footerH,
    cardText,
    theme,
    palette,
    headerAlpha,
    footerAlpha,
    {
      headerSize: visual.cardHeaderFontSize,
      titleSize: visual.cardTitleFontSize,
      badgeSize: visual.cardBadgeFontSize,
    },
  )
  ctx.restore()

  drawCardOuterBorder(ctx, rect, 16, theme, palette, 2.2)
}
