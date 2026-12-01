import type { EditablePosterContent } from '../data/contentStore'
import type { Ship, ShipSeries } from '../data/ships'

export type PosterLayout = 'atlasArc' | 'atlasLens' | 'atlasWeapons' | 'banner'
export type ExportScale = 0.25 | 0.5 | 1 | 2
export type EyebrowPosition = 'above' | 'below'

export interface LayoutVisualSettings {
  backgroundOpacity: number
  bgScale: number
  bgOffsetX: number
  bgOffsetY: number
  cardOpacity: number
  bloom: number
  showGrid: boolean
  showAnnotations: boolean
  showSafeArea: boolean
  eyebrowPosition: EyebrowPosition
  eyebrowFontSize: number
  titleFontSize: number
  cardTitleFontSize: number
  fighterTitleFontSize: number
  cardHeaderFontSize: number
  cardBadgeFontSize: number
  cardCaliperFontSize: number
  cardCornerTagFontSize: number
}

export interface PosterSettings {
  layout: PosterLayout
  visuals: Record<PosterLayout, LayoutVisualSettings>
  bannerTitle: string
  bannerSide: string
  bannerKicker: string
  bannerKickerFontSize: number
  bannerSideFontSize: number
  bannerRightWindowHeight: number
  bannerDuration: number
  bannerSweepSpeed: number
  bannerPrismSpeed: number
  bannerRingSpeed: number
  bannerRailSpeed: number
  bannerSpectrumSpeed: number
  bannerFps: number
  content: EditablePosterContent
}

export type ImageAssets = ReadonlyMap<string, HTMLImageElement>

export interface LayoutSpec {
  width: number
  height: number
}

export const layoutSpecs: Record<PosterLayout, LayoutSpec> = {
  atlasArc: { width: 1920, height: 2520 },
  atlasLens: { width: 1920, height: 2944 },
  atlasWeapons: { width: 1920, height: 1840 },
  banner: { width: 1920, height: 270 },
}

export const backgroundAssetPaths: Record<PosterLayout, string> = {
  atlasArc: '/assets/backgrounds/arc-nebula.png',
  atlasLens: '/assets/backgrounds/lens-nebula.png',
  atlasWeapons: '/assets/backgrounds/singularity-nebula.png',
  banner: '/assets/backgrounds/singularity-nebula.png',
}

export interface BackdropCoreFocus {
  rx: number
  ry: number
}

export const backdropCoreFocuses: Record<PosterLayout, BackdropCoreFocus> = {
  atlasArc: { rx: 0.395, ry: 0.14 },
  atlasLens: { rx: 0.495, ry: 0.165 },
  atlasWeapons: { rx: 0.533, ry: 0.183 },
  banner: { rx: 0.533, ry: 0.183 },
}

export function scaledLayoutSize(layout: PosterLayout, scale: number): LayoutSpec {
  const spec = layoutSpecs[layout]
  return {
    width: Math.max(1, Math.round(spec.width * scale)),
    height: Math.max(1, Math.round(spec.height * scale)),
  }
}

export function createDefaultVisualSettings(layout: PosterLayout): LayoutVisualSettings {
  return {
    backgroundOpacity: 68,
    bgScale: 100,
    bgOffsetX: 0,
    bgOffsetY: 0,
    cardOpacity: layout === 'banner' ? 50 : 48,
    bloom: 1.15,
    showGrid: true,
    showAnnotations: true,
    showSafeArea: false,
    eyebrowPosition: 'above',
    eyebrowFontSize: 18,
    titleFontSize: 60,
    cardTitleFontSize: layout === 'atlasWeapons' ? 25 : 31,
    fighterTitleFontSize: 24,
    cardHeaderFontSize: 15,
    cardBadgeFontSize: 15,
    cardCaliperFontSize: 13,
    cardCornerTagFontSize: 14,
  }
}

export function getActiveVisual(
  settings: PosterSettings,
  layout: PosterLayout = settings.layout,
): LayoutVisualSettings {
  return settings.visuals[layout] ?? createDefaultVisualSettings(layout)
}

export interface SeriesTheme {
  accent: string
  accentSoft: string
  accentFaint: string
  accentRing: string
  accentBracket: string
  lineTint: string
  headerRgb: string
  border: string
  tagBg: string
}

export const colors = {
  obsidian: '#05070e',
  cardRgb: '7, 11, 22',
  footerRgb: '4, 7, 15',
  paper: '#edf1f7',
  subtext: '#97a6bd',
  muted: '#73849e',
  arc: '#5eb0f2',
  lens: '#b589f5',
  neutralAccent: '#7c99c4',
  gold: '#e6c88c',
  goldSoft: 'rgba(230, 200, 140, 0.16)',
  goldBorder: 'rgba(230, 200, 140, 0.56)',
}

export const seriesThemes: Record<ShipSeries, SeriesTheme> = {
  ARC: {
    accent: '#5eb0f2',
    accentSoft: 'rgba(94, 176, 242, 0.18)',
    accentFaint: 'rgba(94, 176, 242, 0.055)',
    accentRing: 'rgba(94, 176, 242, 0.25)',
    accentBracket: 'rgba(94, 176, 242, 0.58)',
    lineTint: '#55a7e8',
    headerRgb: '15, 42, 78',
    border: 'rgba(90, 158, 224, 0.48)',
    tagBg: 'rgba(20, 58, 106, 0.78)',
  },
  LENS: {
    accent: '#b589f5',
    accentSoft: 'rgba(181, 137, 245, 0.18)',
    accentFaint: 'rgba(181, 137, 245, 0.055)',
    accentRing: 'rgba(181, 137, 245, 0.25)',
    accentBracket: 'rgba(181, 137, 245, 0.58)',
    lineTint: '#a67be8',
    headerRgb: '42, 22, 78',
    border: 'rgba(160, 118, 228, 0.48)',
    tagBg: 'rgba(58, 30, 106, 0.78)',
  },
}

/** 全局唯一无衬线字体栈: 统一使用 Regular (400) 字重，禁用任何等宽字体 */
export const fontSans =
  '"Rubik", "PingFang SC", "Noto Sans SC", "Source Han Sans SC", "Microsoft YaHei", sans-serif'

const blueprintCache = new Map<string, HTMLCanvasElement>()
const silhouetteIconCache = new Map<string, HTMLCanvasElement>()

export function shipAsset(ship: Pick<Ship, 'sprite' | 'bloom'>, bloom = false): string {
  return `/assets/ships/${bloom ? ship.bloom : ship.sprite}`
}

export function setFont(ctx: CanvasRenderingContext2D, size: number): void {
  ctx.font = `400 ${Math.max(8, Math.round(size))}px ${fontSans}`
}

export interface VerticalTextMetrics {
  ascent: number
  descent: number
  height: number
}

export function measureVerticalBox(
  ctx: CanvasRenderingContext2D,
  text: string,
  fallbackSize: number,
): VerticalTextMetrics {
  const sample = text || 'Hg中'
  const m = ctx.measureText(sample)
  const ascent =
    m.actualBoundingBoxAscent > 0 ? m.actualBoundingBoxAscent : fallbackSize * 0.78
  const descent =
    m.actualBoundingBoxDescent >= 0 ? m.actualBoundingBoxDescent : fallbackSize * 0.18
  return {
    ascent,
    descent,
    height: ascent + descent,
  }
}

export function fitRegularText(
  ctx: CanvasRenderingContext2D,
  text: string,
  baseSize: number,
  maxWidth: number,
  minSize = 12,
): number {
  setFont(ctx, baseSize)
  if (!text || maxWidth <= 0) return baseSize
  const w = ctx.measureText(text).width
  if (w <= maxWidth || w <= 0) return baseSize
  const fitted = Math.max(minSize, baseSize * (maxWidth / w))
  setFont(ctx, fitted)
  return fitted
}

export function drawFittedText(
  ctx: CanvasRenderingContext2D,
  text: string,
  x: number,
  y: number,
  baseSize: number,
  maxWidth: number,
  color: string = String(ctx.fillStyle),
  minSize = 14,
): number {
  if (!text) return baseSize
  ctx.save()
  const fitted = fitRegularText(ctx, text, baseSize, maxWidth, minSize)
  ctx.fillStyle = color
  ctx.fillText(text, x, y, maxWidth)
  ctx.restore()
  return fitted
}

export function drawCover(
  ctx: CanvasRenderingContext2D,
  image: HTMLImageElement,
  width: number,
  height: number,
  alignY = 0.25,
): void {
  const scale = Math.max(width / image.naturalWidth, height / image.naturalHeight)
  const drawWidth = image.naturalWidth * scale
  const drawHeight = image.naturalHeight * scale
  ctx.drawImage(
    image,
    (width - drawWidth) / 2,
    (height - drawHeight) * alignY,
    drawWidth,
    drawHeight,
  )
}

export function drawTrackedText(
  ctx: CanvasRenderingContext2D,
  text: string,
  x: number,
  y: number,
  tracking: number,
): number {
  let cursor = x
  const chars = Array.from(text)
  chars.forEach((character, index) => {
    ctx.fillText(character, cursor, y)
    cursor += ctx.measureText(character).width + (index < chars.length - 1 ? tracking : 0)
  })
  return cursor - x
}

export function chamferPath(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  w: number,
  h: number,
  cuts: number | [number, number, number, number] = 18,
): void {
  const [tl, tr, br, bl] = typeof cuts === 'number' ? [cuts, cuts, cuts, cuts] : cuts
  ctx.beginPath()
  ctx.moveTo(x + tl, y)
  ctx.lineTo(x + w - tr, y)
  if (tr > 0) ctx.lineTo(x + w, y + tr)
  ctx.lineTo(x + w, y + h - br)
  if (br > 0) ctx.lineTo(x + w - br, y + h)
  ctx.lineTo(x + bl, y + h)
  if (bl > 0) ctx.lineTo(x, y + h - bl)
  ctx.lineTo(x, y + tl)
  if (tl > 0) ctx.lineTo(x + tl, y)
  ctx.closePath()
}

export function drawAsteriaStar(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  r: number,
  color = '#ffffff',
  coreColor?: string,
): void {
  ctx.save()
  ctx.translate(x, y)
  ctx.fillStyle = color
  const waist = r * 0.2
  ctx.beginPath()
  ctx.moveTo(0, -r * 1.24)
  ctx.quadraticCurveTo(waist, -waist, r * 0.94, 0)
  ctx.quadraticCurveTo(waist, waist, 0, r * 1.42)
  ctx.quadraticCurveTo(-waist, waist, -r * 0.94, 0)
  ctx.quadraticCurveTo(-waist, -waist, 0, -r * 1.24)
  ctx.closePath()
  ctx.fill()

  if (coreColor) {
    ctx.fillStyle = coreColor
    ctx.beginPath()
    ctx.moveTo(0, -r * 0.44)
    ctx.lineTo(r * 0.24, 0)
    ctx.lineTo(0, r * 0.5)
    ctx.lineTo(-r * 0.24, 0)
    ctx.closePath()
    ctx.fill()
  }
  ctx.restore()
}

function parseColorRgb(tint: string): [number, number, number] {
  const swatch = document.createElement('canvas')
  swatch.width = 1
  swatch.height = 1
  const swCtx = swatch.getContext('2d')
  if (!swCtx) throw new Error('无法创建颜色解析画布')
  swCtx.fillStyle = tint
  swCtx.fillRect(0, 0, 1, 1)
  const [r, g, b] = swCtx.getImageData(0, 0, 1, 1).data
  return [r, g, b]
}

/** 将原版黑底灰度系统图标 (ammo_feeder / emp_emitter / damagetype_other) 转换为透明底高亮图标 */
export function getLuminanceAlphaIcon(
  source: HTMLImageElement,
  cacheId: string,
  tint: string,
): HTMLCanvasElement {
  const key = `${cacheId}|${tint}`
  const cached = silhouetteIconCache.get(key)
  if (cached) return cached

  const w = source.naturalWidth
  const h = source.naturalHeight
  if (w <= 0 || h <= 0) {
    throw new Error(`无法处理零尺寸图标: ${cacheId}`)
  }

  const canvas = document.createElement('canvas')
  canvas.width = w
  canvas.height = h
  const ctx = canvas.getContext('2d')
  if (!ctx) throw new Error('无法创建图标离屏画布')
  ctx.drawImage(source, 0, 0)
  const imgData = ctx.getImageData(0, 0, w, h)
  const d = imgData.data
  const [tr, tg, tb] = parseColorRgb(tint)

  for (let y = 0; y < h; y += 1) {
    for (let x = 0; x < w; x += 1) {
      const idx = (y * w + x) * 4
      if (x === 0 || y === 0 || x === w - 1 || y === h - 1) {
        d[idx + 3] = 0
        continue
      }
      const origA = d[idx + 3] / 255
      const lum = (Math.max(d[idx], d[idx + 1], d[idx + 2]) / 255) * origA
      const alpha = lum < 0.03 ? 0 : Math.min(1, Math.pow(lum, 0.85) * 1.06)
      const whiteMix = Math.max(0, (lum - 0.82) / 0.18) * 0.2
      d[idx] = Math.round(tr + (255 - tr) * whiteMix)
      d[idx + 1] = Math.round(tg + (255 - tg) * whiteMix)
      d[idx + 2] = Math.round(tb + (255 - tb) * whiteMix)
      d[idx + 3] = Math.round(alpha * 255)
    }
  }
  ctx.putImageData(imgData, 0, 0)
  silhouetteIconCache.set(key, canvas)
  return canvas
}

export function getBlueprintCanvas(
  source: HTMLImageElement | HTMLCanvasElement,
  cacheId: string,
  tint: string,
): HTMLCanvasElement {
  const key = `${cacheId}|${tint}`
  const cached = blueprintCache.get(key)
  if (cached) return cached

  const w = source instanceof HTMLImageElement ? source.naturalWidth : source.width
  const h = source instanceof HTMLImageElement ? source.naturalHeight : source.height
  if (w <= 0 || h <= 0) {
    throw new Error(`无法从零尺寸图像提取蓝图线稿: ${cacheId}`)
  }
  const srcCanvas = document.createElement('canvas')
  srcCanvas.width = w
  srcCanvas.height = h
  const sctx = srcCanvas.getContext('2d')
  if (!sctx) throw new Error('无法创建离屏蓝图源画布')
  sctx.drawImage(source, 0, 0)
  const d = sctx.getImageData(0, 0, w, h).data

  const outCanvas = document.createElement('canvas')
  outCanvas.width = w
  outCanvas.height = h
  const octx = outCanvas.getContext('2d')
  if (!octx) throw new Error('无法创建离屏蓝图输出画布')
  const out = octx.createImageData(w, h)
  const od = out.data

  const [tr, tg, tb] = parseColorRgb(tint)

  const alphaAt = (px: number, py: number): number => {
    if (px < 0 || py < 0 || px >= w || py >= h) return 0
    return d[(py * w + px) * 4 + 3] / 255
  }
  const lumAt = (px: number, py: number): number => {
    if (px < 0 || py < 0 || px >= w || py >= h) return 0
    const idx = (py * w + px) * 4
    const a = d[idx + 3] / 255
    return ((d[idx] * 0.299 + d[idx + 1] * 0.587 + d[idx + 2] * 0.114) / 255) * a
  }

  for (let y = 0; y < h; y += 1) {
    for (let x = 0; x < w; x += 1) {
      const a = alphaAt(x, y)
      const edgeA =
        Math.abs(alphaAt(x + 1, y) - alphaAt(x - 1, y)) +
        Math.abs(alphaAt(x, y + 1) - alphaAt(x, y - 1))
      const edgeL =
        Math.abs(lumAt(x + 1, y) - lumAt(x - 1, y)) +
        Math.abs(lumAt(x, y + 1) - lumAt(x, y - 1))
      const strength = Math.min(1, edgeA * 1.45 + (a > 0.18 ? edgeL * 1.9 : 0) + a * 0.07)
      const idx = (y * w + x) * 4
      od[idx] = tr
      od[idx + 1] = tg
      od[idx + 2] = tb
      od[idx + 3] = Math.round(strength * 255)
    }
  }
  octx.putImageData(out, 0, 0)
  blueprintCache.set(key, outCanvas)
  return outCanvas
}

/** 按当前版式独立透明度与专属星空背景绘制暗色背景与双层分度外框 */
export function drawDarkNebulaBackdrop(
  ctx: CanvasRenderingContext2D,
  assets: ImageAssets,
  visual: LayoutVisualSettings,
  width: number,
  height: number,
  frameAccent: string,
  layout: PosterLayout = 'atlasWeapons',
): void {
  ctx.fillStyle = colors.obsidian
  ctx.fillRect(0, 0, width, height)

  const bgAlpha = Math.max(0, Math.min(1, visual.backgroundOpacity / 100))
  const nebula = assets.get(backgroundAssetPaths[layout])
  const coreFocus = backdropCoreFocuses[layout]
  if (nebula && bgAlpha > 0) {
    const zoom = Math.max(0.4, (visual.bgScale || 100) / 100)
    const offX = visual.bgOffsetX || 0
    const offY = visual.bgOffsetY || 0
    const baseScale = Math.max(width / nebula.naturalWidth, height / nebula.naturalHeight)
    const scale = baseScale * zoom
    const drawW = nebula.naturalWidth * scale
    const drawH = nebula.naturalHeight * scale
    const drawX = (width - drawW) * 0.5 + offX
    const alignY = layout === 'atlasWeapons' ? 0.22 : 0.1
    const drawY = (height - drawH) * alignY + offY

    ctx.save()
    ctx.globalAlpha = bgAlpha
    ctx.drawImage(nebula, drawX, drawY, drawW, drawH)
    ctx.restore()

    const coreX = drawX + drawW * coreFocus.rx
    const coreY = drawY + drawH * coreFocus.ry
    const coreR = 420 * zoom
    const coreSoftener = ctx.createRadialGradient(coreX, coreY, 20 * zoom, coreX, coreY, coreR)
    coreSoftener.addColorStop(0, `rgba(5, 7, 14, ${0.36 * bgAlpha})`)
    coreSoftener.addColorStop(0.65, `rgba(5, 7, 14, ${0.12 * bgAlpha})`)
    coreSoftener.addColorStop(1, 'rgba(5, 7, 14, 0)')
    ctx.fillStyle = coreSoftener
    ctx.fillRect(0, 0, width, height)
  }

  if (visual.showGrid) {
    ctx.save()
    ctx.strokeStyle = frameAccent
    ctx.globalAlpha = 0.12
    ctx.lineWidth = 2
    for (let yBase = 340, i = 0; yBase < height - 60; yBase += 260, i += 1) {
      ctx.beginPath()
      ctx.moveTo(42, yBase)
      ctx.bezierCurveTo(
        width * 0.3,
        yBase - 105 + (i % 2) * 150,
        width * 0.7,
        yBase + 115 - (i % 2) * 140,
        width - 42,
        yBase - 30,
      )
      ctx.stroke()
    }
    ctx.restore()
  }

  ctx.save()
  ctx.strokeStyle = frameAccent
  ctx.globalAlpha = 0.44
  ctx.lineWidth = 3
  ctx.strokeRect(36, 36, width - 72, height - 72)

  ctx.globalAlpha = 0.22
  ctx.lineWidth = 1.8
  ctx.strokeRect(50, 50, width - 100, height - 100)

  ctx.fillStyle = frameAccent
  ctx.globalAlpha = 0.28
  const seg = 96
  for (let x = 56; x < width - 150; x += seg * 2) {
    ctx.fillRect(x, 38, seg, 9)
    ctx.fillRect(x, height - 47, seg, 9)
  }
  for (let y = 56; y < height - 150; y += seg * 2) {
    ctx.fillRect(38, y, 9, seg)
    ctx.fillRect(width - 47, y, 9, seg)
  }
  ctx.restore()
}

export function drawSafeArea(
  ctx: CanvasRenderingContext2D,
  width: number,
  height: number,
  fontSize = 18,
): void {
  const margin = Math.round(Math.min(width, height) * 0.045)
  ctx.save()
  ctx.strokeStyle = 'rgba(225, 190, 115, 0.55)'
  ctx.lineWidth = 2
  ctx.setLineDash([12, 12])
  ctx.strokeRect(margin, margin, width - margin * 2, height - margin * 2)
  ctx.setLineDash([])
  ctx.fillStyle = 'rgba(225, 190, 115, 0.8)'
  setFont(ctx, fontSize)
  ctx.fillText(`SAFE / ${margin}px`, margin + 14, Math.max(20, fontSize + 4, margin - 12))
  ctx.restore()
}
