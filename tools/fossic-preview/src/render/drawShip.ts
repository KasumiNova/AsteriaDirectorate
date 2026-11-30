import type { FighterWing, Ship } from '../data/ships'
import { shipAsset } from './shared'
import type { ImageAssets } from './shared'

export interface DrawShipOptions {
  x: number
  y: number
  width: number
  bloom?: number
  halo?: number
  shadow?: boolean
}

type HullRenderable = Pick<Ship, 'sprite' | 'bloom'> & { wingOverlays?: string[] } | FighterWing

export function drawShip(
  ctx: CanvasRenderingContext2D,
  ship: HullRenderable,
  assets: ImageAssets,
  options: DrawShipOptions,
): boolean {
  const sprite = assets.get(shipAsset(ship))
  const bloom = assets.get(shipAsset(ship, true))
  if (!sprite || !bloom) return false

  const height = options.width * (sprite.naturalHeight / sprite.naturalWidth)
  const intensity = options.bloom ?? 1.15
  const halo = options.halo ?? 0.22
  ctx.save()
  ctx.translate(options.x, options.y)
  ctx.imageSmoothingEnabled = true
  ctx.imageSmoothingQuality = 'high'

  // 接触暗影增强与暗色网格底板的立体层次
  if (options.shadow !== false) {
    ctx.save()
    const outputScale = Math.hypot(ctx.getTransform().a, ctx.getTransform().b)
    ctx.filter = `blur(${Math.max(6, options.width * 0.045) * outputScale}px) brightness(0)`
    ctx.globalAlpha = 0.65
    ctx.drawImage(sprite, -options.width / 2 + 6, -height / 2 + 12, options.width, height)
    ctx.restore()
  }

  ctx.drawImage(sprite, -options.width / 2, -height / 2, options.width, height)

  ctx.globalCompositeOperation = 'lighter'
  if (halo > 0 && intensity > 0) {
    ctx.save()
    ctx.globalAlpha = Math.min(1, intensity * halo)
    const outputScale = Math.hypot(ctx.getTransform().a, ctx.getTransform().b)
    ctx.filter = `blur(${Math.max(3, options.width * 0.024) * outputScale}px)`
    ctx.drawImage(bloom, -options.width / 2, -height / 2, options.width, height)
    ctx.restore()
  }
  if (intensity > 0) {
    ctx.globalAlpha = Math.min(1, intensity)
    ctx.drawImage(bloom, -options.width / 2, -height / 2, options.width, height)
    if (intensity > 1) {
      ctx.globalAlpha = Math.min(1, intensity - 1)
      ctx.drawImage(bloom, -options.width / 2, -height / 2, options.width, height)
    }
  }

  // 星翼专属虚数光翼双层: 对齐游戏内 ABOVE_SHIPS_LAYER 零额外模糊加色混合 (ghost_dark + ghost_light)
  if ('wingOverlays' in ship && ship.wingOverlays && ship.wingOverlays.length > 0 && intensity > 0) {
    const wingAlpha = Math.min(0.92, 0.82 * intensity)
    for (const overlayName of ship.wingOverlays) {
      const wing = assets.get(`/assets/ships/${overlayName}`)
      if (!wing) throw new Error(`缺少舰体叠加光翼贴图: ${overlayName}`)
      ctx.save()
      ctx.globalCompositeOperation = 'lighter'
      ctx.globalAlpha = wingAlpha
      ctx.drawImage(wing, -options.width / 2, -height / 2, options.width, height)
      ctx.restore()
    }
  }
  ctx.restore()
  return true
}
