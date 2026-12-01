import {
  backgroundAssetPaths,
  chamferPath,
  colors,
  drawAsteriaStar,
  drawCover,
  drawSafeArea,
  drawTrackedText,
  fitRegularText,
  getActiveVisual,
  layoutSpecs,
  measureVerticalBox,
  setFont,
} from './shared'
import type { ImageAssets, LayoutVisualSettings, PosterSettings } from './shared'

const width = layoutSpecs.banner.width
const height = layoutSpecs.banner.height
export const BANNER_DEFAULT_DURATION_SECONDS = 4
export const BANNER_DEFAULT_FRAME_RATE = 15
export const BANNER_DEFAULT_RIGHT_WINDOW_HEIGHT = 180
export const BANNER_DEFAULT_KICKER_FONT_SIZE = 14

let cachedBannerNebulaSource: HTMLImageElement | null = null
let cachedBannerNebulaKey = ''
let cachedBannerNebulaCanvas: HTMLCanvasElement | null = null

/** 构建横幅专属黑洞奇点取景底板: 默认将光子环圆心精准对齐 (1104, 135)，支持实时缩放与横纵偏移微调 */
function getBannerBlackHoleBackdrop(
  nebula: HTMLImageElement,
  bgScale: number,
  bgOffsetX: number,
  bgOffsetY: number,
): HTMLCanvasElement {
  const key = `${bgScale}|${bgOffsetX}|${bgOffsetY}`
  if (
    cachedBannerNebulaSource === nebula &&
    cachedBannerNebulaKey === key &&
    cachedBannerNebulaCanvas
  ) {
    return cachedBannerNebulaCanvas
  }

  const out = document.createElement('canvas')
  out.width = width
  out.height = height
  const octx = out.getContext('2d')
  if (!octx) throw new Error('无法创建横幅星云离屏画布')

  // 底层铺满深紫星云保证任意缩放与平移下均无生硬黑边
  drawCover(octx, nebula, width, height, 0.56)

  const focalCanvas = document.createElement('canvas')
  focalCanvas.width = width
  focalCanvas.height = height
  const fctx = focalCanvas.getContext('2d')
  if (!fctx) throw new Error('无法创建横幅黑洞聚焦画布')

  const zoom = Math.max(0.4, (bgScale || 100) / 100)
  const scale = 1.12 * zoom
  const drawW = nebula.naturalWidth * scale
  const drawH = nebula.naturalHeight * scale
  const targetX = 1104 + (bgOffsetX || 0)
  const targetY = height * 0.5 + (bgOffsetY || 0)
  const drawX = targetX - drawW * 0.53315
  const drawY = targetY - drawH * 0.18301
  fctx.drawImage(nebula, drawX, drawY, drawW, drawH)

  // 四向平滑羽化遮罩融入底层深空星云
  fctx.globalCompositeOperation = 'destination-in'
  const maskX = fctx.createLinearGradient(drawX, 0, drawX + drawW, 0)
  maskX.addColorStop(0, 'rgba(0, 0, 0, 0)')
  maskX.addColorStop(0.18, 'rgba(0, 0, 0, 1)')
  maskX.addColorStop(0.82, 'rgba(0, 0, 0, 1)')
  maskX.addColorStop(1, 'rgba(0, 0, 0, 0)')
  fctx.fillStyle = maskX
  fctx.fillRect(0, 0, width, height)

  const maskY = fctx.createLinearGradient(0, drawY, 0, drawY + drawH)
  maskY.addColorStop(0, 'rgba(0, 0, 0, 0)')
  maskY.addColorStop(0.08, 'rgba(0, 0, 0, 1)')
  maskY.addColorStop(0.92, 'rgba(0, 0, 0, 1)')
  maskY.addColorStop(1, 'rgba(0, 0, 0, 0)')
  fctx.fillStyle = maskY
  fctx.fillRect(0, 0, width, height)

  octx.drawImage(focalCanvas, 0, 0)

  // 随黑洞位置同步移动左上方喷流柔和压暗层
  const flareX = targetX - 46 * zoom
  const flareY = targetY - 115 * zoom
  const flareR = 165 * zoom
  const flareSoftener = octx.createRadialGradient(
    flareX,
    flareY,
    10 * zoom,
    flareX,
    flareY,
    flareR,
  )
  flareSoftener.addColorStop(0, 'rgba(5, 7, 14, 0.36)')
  flareSoftener.addColorStop(0.6, 'rgba(5, 7, 14, 0.12)')
  flareSoftener.addColorStop(1, 'rgba(5, 7, 14, 0)')
  octx.fillStyle = flareSoftener
  octx.fillRect(0, 0, width, height)

  cachedBannerNebulaSource = nebula
  cachedBannerNebulaKey = key
  cachedBannerNebulaCanvas = out
  return out
}

function fitTrackedFontSize(
  ctx: CanvasRenderingContext2D,
  text: string,
  baseSize: number,
  maxWidth: number,
  tracking = 0,
  minSize = 11,
): { size: number; tracking: number } {
  setFont(ctx, baseSize)
  const chars = Array.from(text)
  const rawWidth = ctx.measureText(text).width + Math.max(0, chars.length - 1) * tracking
  if (rawWidth <= maxWidth || rawWidth <= 0) return { size: baseSize, tracking }
  const ratio = maxWidth / rawWidth
  const fittedSize = Math.max(minSize, baseSize * ratio)
  setFont(ctx, fittedSize)
  return { size: fittedSize, tracking: tracking * ratio }
}

/** 精确 N 等分对称圆弧环 */
function drawSegmentedRing(
  ctx: CanvasRenderingContext2D,
  cx: number,
  cy: number,
  radius: number,
  segments: number,
  fillRatio: number,
  rotation: number,
  strokeStyle: string,
  lineWidth: number,
): void {
  ctx.save()
  ctx.translate(cx, cy)
  ctx.rotate(rotation)
  ctx.strokeStyle = strokeStyle
  ctx.lineWidth = lineWidth
  const step = (Math.PI * 2) / segments
  const span = step * fillRatio
  for (let i = 0; i < segments; i += 1) {
    const start = i * step
    ctx.beginPath()
    ctx.arc(0, 0, radius, start, start + span)
    ctx.stroke()
  }
  ctx.restore()
}

function drawSlantedEdgeRail(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  w: number,
  h: number,
  accent: string,
  phase: number,
): void {
  ctx.save()
  ctx.beginPath()
  ctx.rect(x, y, w, h)
  ctx.clip()

  ctx.fillStyle = 'rgba(10, 16, 28, 0.92)'
  ctx.fillRect(x, y, w, h)

  const step = 32
  const shift = (((phase % 1) + 1) % 1) * step
  ctx.fillStyle = accent
  for (let sx = x - h - step + shift; sx < x + w + h; sx += step) {
    ctx.globalAlpha = 0.55
    ctx.beginPath()
    ctx.moveTo(sx, y + h)
    ctx.lineTo(sx + 14, y + h)
    ctx.lineTo(sx + 14 + h, y)
    ctx.lineTo(sx + h, y)
    ctx.closePath()
    ctx.fill()
  }
  ctx.restore()
}

function drawKineticPrismStage(
  ctx: CanvasRenderingContext2D,
  phase: number,
  settings: PosterSettings,
  visual: LayoutVisualSettings,
): void {
  ctx.save()
  ctx.beginPath()
  ctx.rect(720, 0, width - 720, height)
  ctx.clip()

  const prismCycles = Math.max(0, Math.round(settings.bannerPrismSpeed))
  const sweepCycles = Math.max(0, Math.round(settings.bannerSweepSpeed))
  const ringCycles = Math.max(0, Math.round(settings.bannerRingSpeed))

  const sweepPhase = sweepCycles > 0 ? (phase * sweepCycles) % 1 : 0
  const edgeFade = sweepCycles > 0 ? Math.sin(sweepPhase * Math.PI) : 0
  const sweepMidX = 760 + sweepPhase * 1140

  // 1. 远景无缝滚动镂空水印 (Regular 无衬线)
  ctx.save()
  setFont(ctx, 144)
  ctx.strokeStyle = 'rgba(155, 180, 225, 0.06)'
  ctx.lineWidth = 2
  const watermark = 'ASTERIA  ✦  '
  const wordUnit = Math.max(820, Math.ceil(ctx.measureText(watermark).width))
  const wordPhase = prismCycles > 0 ? (phase * prismCycles) % 1 : 0
  const shiftWord = wordPhase * wordUnit
  for (let i = -1; i <= 2; i += 1) {
    ctx.strokeText(watermark, 740 + i * wordUnit - shiftWord, 186)
  }
  ctx.restore()

  if (visual.showGrid) {
    ctx.save()
    ctx.strokeStyle = 'rgba(116, 152, 208, 0.085)'
    ctx.lineWidth = 1.3
    for (let gx = 780; gx < width; gx += 64) {
      ctx.beginPath()
      ctx.moveTo(gx + 18, 0)
      ctx.lineTo(gx - 50, height)
      ctx.stroke()
    }
    ctx.restore()
  }

  // 2. 中景斜切半透明棱镜视差层 (按 75% 高度同步压缩间距与斜边)
  const plateSpan = 248
  const prismPhase = prismCycles > 0 ? (phase * prismCycles) % 1 : 0
  const plateShift = prismPhase * plateSpan * 2
  const padY = 16

  for (let i = -3; i <= 6; i += 1) {
    const px = 760 + i * plateSpan + plateShift
    const pw = 128
    const centerAtMid = px + 3 + pw * 0.5
    const dist = Math.abs(sweepMidX - centerAtMid)
    const hit = Math.max(0, 1 - dist / 176) * edgeFade
    const isArcTone = ((i % 2) + 2) % 2 === 0
    const edgeColor = isArcTone ? colors.arc : colors.lens

    ctx.save()
    ctx.beginPath()
    ctx.moveTo(px + 34, padY)
    ctx.lineTo(px + pw + 34, padY)
    ctx.lineTo(px + pw - 28, height - padY)
    ctx.lineTo(px - 28, height - padY)
    ctx.closePath()

    const plateGrad = ctx.createLinearGradient(px, padY, px + pw, height - padY)
    plateGrad.addColorStop(
      0,
      isArcTone
        ? `rgba(24, 62, 114, ${0.2 + hit * 0.3})`
        : `rgba(58, 28, 106, ${0.2 + hit * 0.3})`,
    )
    plateGrad.addColorStop(1, 'rgba(6, 10, 18, 0.36)')
    ctx.fillStyle = plateGrad
    ctx.fill()

    ctx.strokeStyle = edgeColor
    ctx.globalAlpha = 0.22 + hit * 0.62
    ctx.lineWidth = 1.8 + hit * 1.4
    ctx.stroke()

    ctx.globalAlpha = 0.38 + hit * 0.55
    ctx.lineWidth = 2.8
    ctx.beginPath()
    ctx.moveTo(px + 34, padY)
    ctx.lineTo(px - 28, height - padY)
    ctx.stroke()
    ctx.restore()
  }

  // 3. 天体光学双环仪轨与四芒星阵列节点 (外环上下边距统一对齐 45px 基准线)
  const ringCx = 1104
  const ringCy = height * 0.5
  const outerR = 90
  const innerR = 66
  const rotStep = ringCycles * phase * Math.PI * 2

  ctx.save()
  ctx.translate(ringCx, ringCy)
  ctx.rotate(rotStep / 6)
  ctx.strokeStyle = 'rgba(130, 168, 226, 0.24)'
  ctx.lineWidth = 2
  ctx.beginPath()
  ctx.arc(0, 0, outerR, 0, Math.PI * 2)
  ctx.stroke()
  for (let t = 0; t < 12; t += 1) {
    ctx.save()
    ctx.rotate((t / 12) * Math.PI * 2)
    ctx.fillStyle = t % 2 === 0 ? colors.arc : colors.lens
    ctx.globalAlpha = 0.45
    ctx.fillRect(outerR, -1.2, 9, 2.4)
    ctx.restore()
  }
  ctx.restore()

  drawSegmentedRing(
    ctx,
    ringCx,
    ringCy,
    innerR,
    16,
    0.58,
    -rotStep / 4,
    'rgba(181, 137, 245, 0.24)',
    1.6,
  )

  if (visual.showAnnotations) {
    const nodes: [number, number, string][] = [
      [982, 82, colors.arc],
      [ringCx, ringCy, '#ffffff'],
      [1218, 188, colors.lens],
    ]
    nodes.forEach(([nx, ny, col]) => {
      const flash = Math.max(0, 1 - Math.abs(sweepMidX - nx) / 145) * edgeFade
      if (flash > 0.04) {
        ctx.save()
        ctx.strokeStyle = col
        ctx.globalAlpha = (1 - flash * 0.45) * flash * 0.6
        ctx.lineWidth = 1.8
        ctx.beginPath()
        ctx.arc(nx, ny, 12 + (1 - flash) * 30, 0, Math.PI * 2)
        ctx.stroke()
        ctx.restore()
      }
      drawAsteriaStar(ctx, nx, ny, 9 + flash * 5.5, col, colors.obsidian)
    })
  }

  // 4. 沿斜边法向对称羽化的扫描光带
  if (edgeFade > 0.01) {
    const skew = 72
    const halfSpanX = 68
    const hyp = Math.hypot(height, skew)
    const nx = height / hyp
    const ny = skew / hyp
    const halfPerp = halfSpanX * nx
    const midY = height * 0.5

    ctx.save()
    ctx.globalCompositeOperation = 'lighter'
    ctx.globalAlpha = edgeFade * 0.62
    const bladeGrad = ctx.createLinearGradient(
      sweepMidX - halfPerp * nx,
      midY - halfPerp * ny,
      sweepMidX + halfPerp * nx,
      midY + halfPerp * ny,
    )
    bladeGrad.addColorStop(0, 'rgba(94, 176, 242, 0)')
    bladeGrad.addColorStop(0.32, 'rgba(94, 176, 242, 0.16)')
    bladeGrad.addColorStop(0.54, 'rgba(205, 228, 255, 0.38)')
    bladeGrad.addColorStop(0.76, 'rgba(181, 137, 245, 0.18)')
    bladeGrad.addColorStop(1, 'rgba(181, 137, 245, 0)')
    ctx.fillStyle = bladeGrad
    ctx.beginPath()
    ctx.moveTo(sweepMidX + skew * 0.5 - halfSpanX, 0)
    ctx.lineTo(sweepMidX + skew * 0.5 + halfSpanX, 0)
    ctx.lineTo(sweepMidX - skew * 0.5 + halfSpanX, height)
    ctx.lineTo(sweepMidX - skew * 0.5 - halfSpanX, height)
    ctx.closePath()
    ctx.fill()
    ctx.restore()
  }

  ctx.restore()
}

/** 绘制 1920x270 (75% 压缩高度) 通用暗色动态横幅，支持独立透明度与右侧窗口高度配置 */
export function drawBanner(
  ctx: CanvasRenderingContext2D,
  assets: ImageAssets,
  settings: PosterSettings,
  timeSeconds: number,
): void {
  const visual = getActiveVisual(settings, 'banner')
  const duration = Math.max(0.5, settings.bannerDuration || BANNER_DEFAULT_DURATION_SECONDS)
  const phase = (((timeSeconds % duration) + duration) % duration) / duration

  ctx.fillStyle = colors.obsidian
  ctx.fillRect(0, 0, width, height)

  const bgAlpha = Math.max(0, Math.min(1, visual.backgroundOpacity / 100))
  const nebula = assets.get(backgroundAssetPaths.banner)
  if (nebula && bgAlpha > 0) {
    const bhBackdrop = getBannerBlackHoleBackdrop(
      nebula,
      visual.bgScale,
      visual.bgOffsetX,
      visual.bgOffsetY,
    )
    ctx.save()
    ctx.globalAlpha = bgAlpha * 0.92
    ctx.drawImage(bhBackdrop, 0, 0, width, height)
    ctx.restore()
  }

  drawKineticPrismStage(ctx, phase, settings, visual)

  const cardBodyAlpha = Math.max(0.15, Math.min(0.96, visual.cardOpacity / 100))
  const leftPlateAlpha = Math.min(0.96, cardBodyAlpha + 0.34)
  const rightCardAlpha = Math.min(0.94, cardBodyAlpha + 0.24)
  const railCycles = Math.max(0, Math.round(settings.bannerRailSpeed))
  const ringCycles = Math.max(0, Math.round(settings.bannerRingSpeed))
  const specCycles = Math.max(0, Math.round(settings.bannerSpectrumSpeed))

  // 左侧重黑曜石斜切装甲刀座 (按 270px 高度压缩斜度与内部组件间距)
  const leftTopX = 928
  const leftBottomX = 846
  ctx.save()
  ctx.beginPath()
  ctx.moveTo(0, 0)
  ctx.lineTo(leftTopX, 0)
  ctx.lineTo(leftBottomX, height)
  ctx.lineTo(0, height)
  ctx.closePath()
  ctx.fillStyle = `rgba(6, 9, 17, ${leftPlateAlpha})`
  ctx.fill()
  ctx.clip()

  const railH = 9
  const railInnerMargin = 36
  const outerMargin = railH + railInnerMargin // 45px: 统一上下左右外边距基准

  drawSlantedEdgeRail(ctx, 0, 0, leftTopX, railH, colors.arc, phase * railCycles)
  drawSlantedEdgeRail(ctx, 0, height - railH, leftBottomX, railH, colors.lens, -phase * railCycles)

  const emblemOuterR = 39
  const emblemX = outerMargin + emblemOuterR + 1
  const emblemY = height * 0.5
  drawSegmentedRing(
    ctx,
    emblemX,
    emblemY,
    emblemOuterR,
    12,
    0.6,
    (phase * ringCycles * Math.PI * 2) / 4,
    'rgba(94, 176, 242, 0.46)',
    2.4,
  )
  drawSegmentedRing(
    ctx,
    emblemX,
    emblemY,
    28,
    2,
    0.62,
    -phase * ringCycles * Math.PI,
    'rgba(181, 137, 245, 0.38)',
    1.6,
  )
  drawAsteriaStar(ctx, emblemX, emblemY, 22, colors.paper, '#122646')

  const kickerRaw = settings.bannerKicker.trim().toUpperCase()
  const titleText = settings.bannerTitle || '内容预览'
  const contentX = emblemX + emblemOuterR + railInnerMargin // 与星徽保持 36px 等距内间距
  const contentTop = outerMargin
  const contentBottom = height - outerMargin
  const barMaxH = 18

  if (kickerRaw) {
    const reqKickerSize = Math.max(
      10,
      Math.min(28, settings.bannerKickerFontSize || BANNER_DEFAULT_KICKER_FONT_SIZE),
    )
    const baseTracking = Math.max(1.2, reqKickerSize * 0.17)
    const padX = Math.max(12, Math.round(reqKickerSize * 0.95))
    const maxPillW = 636
    const pillY = contentTop
    const kickerFit = fitTrackedFontSize(
      ctx,
      kickerRaw,
      reqKickerSize,
      maxPillW - padX * 2,
      baseTracking,
      10,
    )
    setFont(ctx, kickerFit.size)
    const kBox = measureVerticalBox(ctx, kickerRaw, kickerFit.size)
    const pillH = Math.max(24, Math.min(54, Math.round(kickerFit.size * 1.85)))
    const kickerTextW =
      ctx.measureText(kickerRaw).width +
      Math.max(0, Array.from(kickerRaw).length - 1) * kickerFit.tracking
    const pillW = Math.min(maxPillW, kickerTextW + padX * 2)

    ctx.fillStyle = 'rgba(20, 56, 104, 0.85)'
    chamferPath(ctx, contentX, pillY, pillW, pillH, [6, 6, 6, 6])
    ctx.fill()
    ctx.strokeStyle = 'rgba(94, 176, 242, 0.55)'
    ctx.lineWidth = 1.4
    ctx.stroke()

    ctx.fillStyle = colors.arc
    setFont(ctx, kickerFit.size)
    drawTrackedText(
      ctx,
      kickerRaw,
      contentX + padX,
      pillY + (pillH - kBox.height) * 0.5 + kBox.ascent,
      kickerFit.tracking,
    )

    const barY = contentBottom - barMaxH
    const pillBottom = pillY + pillH
    const titleMidSpan = barY - pillBottom
    const maxTitleForSpan = Math.min(74, Math.max(26, (titleMidSpan - 12) * 0.88))
    const fittedTitle = fitRegularText(ctx, titleText, maxTitleForSpan, 624, 24)
    setFont(ctx, fittedTitle)
    const tBox = measureVerticalBox(ctx, titleText, fittedTitle)
    const titleBaseline = pillBottom + (titleMidSpan - tBox.height) * 0.5 + tBox.ascent

    ctx.fillStyle = colors.paper
    ctx.fillText(titleText, contentX - 2, titleBaseline, 624)

    for (let b = 0; b < 16; b += 1) {
      const wave =
        specCycles > 0
          ? 0.48 +
            0.32 * Math.sin(phase * specCycles * Math.PI * 4 - b * 0.48) +
            0.18 * Math.cos(phase * specCycles * Math.PI * 2 + b * 0.85)
          : 0.36 + 0.42 * Math.sin(b * 0.45 + 0.6) ** 2
      const bx = contentX + b * 34
      const bh = Math.max(4, Math.round(wave * barMaxH))
      ctx.fillStyle = 'rgba(130, 160, 210, 0.14)'
      ctx.fillRect(bx, barY, 21, barMaxH)
      ctx.fillStyle = b < 8 ? colors.arc : colors.lens
      ctx.globalAlpha = 0.55 + wave * 0.45
      ctx.fillRect(bx, barY + barMaxH - bh, 21, bh)
      ctx.globalAlpha = 1
    }
  } else {
    const fittedTitle = fitRegularText(ctx, titleText, 80, 624, 26)
    setFont(ctx, fittedTitle)
    const tBox = measureVerticalBox(ctx, titleText, fittedTitle)
    const innerGap = 32
    const groupH = tBox.height + innerGap + barMaxH
    const groupTop = (height - groupH) * 0.5
    const titleBaseline = groupTop + tBox.ascent
    const barY = Math.round(groupTop + tBox.height + innerGap)

    ctx.fillStyle = colors.paper
    ctx.fillText(titleText, contentX - 2, titleBaseline, 624)

    for (let b = 0; b < 16; b += 1) {
      const wave =
        specCycles > 0
          ? 0.48 +
            0.32 * Math.sin(phase * specCycles * Math.PI * 4 - b * 0.48) +
            0.18 * Math.cos(phase * specCycles * Math.PI * 2 + b * 0.85)
          : 0.36 + 0.42 * Math.sin(b * 0.45 + 0.6) ** 2
      const bx = contentX + b * 34
      const bh = Math.max(4, Math.round(wave * barMaxH))
      ctx.fillStyle = 'rgba(130, 160, 210, 0.14)'
      ctx.fillRect(bx, barY, 21, barMaxH)
      ctx.fillStyle = b < 8 ? colors.arc : colors.lens
      ctx.globalAlpha = 0.55 + wave * 0.45
      ctx.fillRect(bx, barY + barMaxH - bh, 21, bh)
      ctx.globalAlpha = 1
    }
  }

  ctx.restore()

  // 斜切刀座双色装甲亮刃
  ctx.save()
  ctx.strokeStyle = colors.arc
  ctx.lineWidth = 4.4
  ctx.beginPath()
  ctx.moveTo(leftTopX, 0)
  ctx.lineTo(leftBottomX, height)
  ctx.stroke()

  ctx.strokeStyle = 'rgba(223, 190, 130, 0.7)'
  ctx.lineWidth = 1.8
  ctx.beginPath()
  ctx.moveTo(leftTopX + 8, 0)
  ctx.lineTo(leftBottomX + 8, height)
  ctx.stroke()
  ctx.restore()

  // 右侧切角副标题窗口: 默认右/上/下外边距同样对齐 45px 基准线，支持高度与字号自定义
  const sideText = settings.bannerSide.trim()
  if (sideText) {
    const cardW = 556
    const cardX = width - cardW - outerMargin
    const cardH = Math.max(
      92,
      Math.min(height - 24, Math.round(settings.bannerRightWindowHeight || BANNER_DEFAULT_RIGHT_WINDOW_HEIGHT)),
    )
    const cardY = Math.round((height - cardH) * 0.5)
    const cut = Math.min(18, Math.max(10, Math.round(cardH * 0.11)))

    ctx.save()
    chamferPath(ctx, cardX, cardY, cardW, cardH, [cut, 0, cut, 0])
    ctx.fillStyle = `rgba(${colors.cardRgb}, ${rightCardAlpha})`
    ctx.fill()
    ctx.strokeStyle = 'rgba(181, 137, 245, 0.54)'
    ctx.lineWidth = 2.2
    ctx.stroke()

    ctx.fillStyle = colors.lens
    ctx.fillRect(cardX + cut, cardY, 164, 3.5)

    const requestedSize = Math.max(32, Math.min(112, settings.bannerSideFontSize || 68))
    const heightBoundedSize = Math.min(requestedSize, Math.max(28, (cardH - 26) * 0.78))
    const fittedSize = fitRegularText(ctx, sideText, heightBoundedSize, cardW - 68, 20)
    setFont(ctx, fittedSize)
    const box = measureVerticalBox(ctx, sideText, fittedSize)
    const baseline = cardY + (cardH - box.height) * 0.5 + box.ascent

    ctx.textAlign = 'center'
    ctx.fillStyle = colors.paper
    ctx.fillText(sideText, cardX + cardW * 0.5, baseline, cardW - 68)
    ctx.textAlign = 'left'
    ctx.restore()
  }

  ctx.save()
  ctx.strokeStyle = 'rgba(116, 150, 204, 0.46)'
  ctx.lineWidth = 3.5
  ctx.strokeRect(2, 2, width - 4, height - 4)
  ctx.restore()

  if (visual.showSafeArea) drawSafeArea(ctx, width, height, 26)
}
