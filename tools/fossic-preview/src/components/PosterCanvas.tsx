import { useEffect, useRef } from 'react'
import { renderPoster } from '../render'
import { scaledLayoutSize } from '../render/shared'
import type { ImageAssets, PosterLayout, PosterSettings } from '../render/shared'

interface PosterCanvasProps {
  settings: PosterSettings
  assets: ImageAssets
  resourcesReady: boolean
  playing: boolean
  scale: number
  onRenderError: (message: string) => void
}

const labels: Record<PosterLayout, string> = {
  atlasArc: '星坠设计舰船技术图版预览',
  atlasLens: '紫菀设计舰船技术图版预览',
  atlasWeapons: '菀星设计总局现役武备图版预览',
  banner: '循环动画横幅预览',
}

export default function PosterCanvas({
  settings,
  assets,
  resourcesReady,
  playing,
  scale,
  onRenderError,
}: PosterCanvasProps) {
  const canvasRef = useRef<HTMLCanvasElement>(null)
  const timeRef = useRef(0)
  const hadErrorRef = useRef(false)
  const pixel = scaledLayoutSize(settings.layout, scale)

  useEffect(() => {
    const canvas = canvasRef.current
    if (!canvas || !resourcesReady) return
    let frame = 0
    let active = true
    const start = performance.now() - timeRef.current * 1000
    const draw = (time: number) => {
      if (!active) return
      try {
        timeRef.current = time
        renderPoster(canvas, settings, assets, scale, time)
        if (hadErrorRef.current) {
          hadErrorRef.current = false
          onRenderError('')
        }
      } catch (error) {
        console.error(error)
        hadErrorRef.current = true
        onRenderError(error instanceof Error ? error.message : String(error))
        active = false
      }
    }
    if (settings.layout === 'banner' && playing) {
      const tick = (now: number) => {
        draw((now - start) / 1000)
        if (active) frame = requestAnimationFrame(tick)
      }
      frame = requestAnimationFrame(tick)
    } else {
      draw(settings.layout === 'banner' ? timeRef.current : 0)
    }
    return () => {
      active = false
      cancelAnimationFrame(frame)
    }
  }, [assets, resourcesReady, onRenderError, playing, scale, settings])

  return (
    <canvas
      ref={canvasRef}
      className={`poster-canvas poster-canvas--${settings.layout}`}
      width={pixel.width}
      height={pixel.height}
      role="img"
      aria-label={labels[settings.layout]}
    />
  )
}
