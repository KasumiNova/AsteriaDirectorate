import { drawAtlas } from './atlas'
import { drawBanner } from './banner'
import { layoutSpecs, scaledLayoutSize } from './shared'
import type { ImageAssets, PosterSettings } from './shared'
import { drawWeaponsAtlas } from './weaponsAtlas'

export function renderPoster(
  canvas: HTMLCanvasElement,
  settings: PosterSettings,
  assets: ImageAssets,
  scale = 1,
  timeSeconds = 0,
): void {
  const spec = layoutSpecs[settings.layout]
  const pixel = scaledLayoutSize(settings.layout, scale)
  if (canvas.width !== pixel.width) canvas.width = pixel.width
  if (canvas.height !== pixel.height) canvas.height = pixel.height
  const ctx = canvas.getContext('2d')
  if (!ctx) throw new Error('当前浏览器无法创建 Canvas 2D 上下文')
  ctx.setTransform(pixel.width / spec.width, 0, 0, pixel.height / spec.height, 0, 0)
  ctx.clearRect(0, 0, spec.width, spec.height)
  ctx.textBaseline = 'alphabetic'
  if (settings.layout === 'atlasArc') drawAtlas(ctx, assets, settings, 'ARC')
  else if (settings.layout === 'atlasLens') drawAtlas(ctx, assets, settings, 'LENS')
  else if (settings.layout === 'atlasWeapons') drawWeaponsAtlas(ctx, assets, settings)
  else drawBanner(ctx, assets, settings, timeSeconds)
}
