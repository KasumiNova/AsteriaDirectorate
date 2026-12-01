import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import PosterCanvas from './components/PosterCanvas'
import VideoConverter from './components/VideoConverter'
import {
  STORAGE_KEY,
  createDefaultContent,
  mergeContentWithDefaults,
} from './data/contentStore'
import type { CardTextConfig, PageTextConfig } from './data/contentStore'
import { fighterWings, shipById, ships } from './data/ships'
import { damageTypeLabels, weapons } from './data/weapons'
import type { WeaponDamageType, WeaponIconSpec } from './data/weapons'
import { terminateFFmpeg } from './ffmpeg/engine'
import { encodeBanner, encodePoster } from './ffmpeg/webp'
import type { BannerFormat, PosterFormat } from './ffmpeg/webp'
import { usePosterAssets } from './render/assets'
import {
  BANNER_DEFAULT_DURATION_SECONDS,
  BANNER_DEFAULT_FRAME_RATE,
  BANNER_DEFAULT_KICKER_FONT_SIZE,
  BANNER_DEFAULT_RIGHT_WINDOW_HEIGHT,
} from './render/banner'
import { useRubikFont } from './render/fonts'
import {
  createDefaultVisualSettings,
  getActiveVisual,
  layoutSpecs,
  scaledLayoutSize,
} from './render/shared'
import type {
  ExportScale,
  EyebrowPosition,
  LayoutVisualSettings,
  PosterLayout,
  PosterSettings,
} from './render/shared'

const ALL_LAYOUTS: PosterLayout[] = ['atlasArc', 'atlasLens', 'atlasWeapons', 'banner']

function createDefaultSettings(): PosterSettings {
  return {
    layout: 'atlasArc',
    visuals: {
      atlasArc: createDefaultVisualSettings('atlasArc'),
      atlasLens: createDefaultVisualSettings('atlasLens'),
      atlasWeapons: createDefaultVisualSettings('atlasWeapons'),
      banner: createDefaultVisualSettings('banner'),
    },
    bannerTitle: '内容预览',
    bannerSide: '更新日志',
    bannerKicker: 'ASTERIA DIRECTORATE',
    bannerKickerFontSize: BANNER_DEFAULT_KICKER_FONT_SIZE,
    bannerSideFontSize: 68,
    bannerRightWindowHeight: BANNER_DEFAULT_RIGHT_WINDOW_HEIGHT,
    bannerDuration: BANNER_DEFAULT_DURATION_SECONDS,
    bannerSweepSpeed: 1,
    bannerPrismSpeed: 1,
    bannerRingSpeed: 1,
    bannerRailSpeed: 2,
    bannerSpectrumSpeed: 1,
    bannerFps: BANNER_DEFAULT_FRAME_RATE,
    content: createDefaultContent(),
  }
}

function clampNum(val: unknown, fallback: number, min: number, max: number): number {
  if (typeof val !== 'number' || !Number.isFinite(val)) return fallback
  return Math.max(min, Math.min(max, val))
}

function mergeVisualSettings(layout: PosterLayout, saved: unknown): LayoutVisualSettings {
  const defaults = createDefaultVisualSettings(layout)
  if (!saved || typeof saved !== 'object') return defaults
  const raw = saved as Record<string, unknown>
  return {
    backgroundOpacity: clampNum(raw.backgroundOpacity, defaults.backgroundOpacity, 0, 100),
    bgScale: clampNum(raw.bgScale, defaults.bgScale, 40, 240),
    bgOffsetX: clampNum(raw.bgOffsetX, defaults.bgOffsetX, -640, 640),
    bgOffsetY: clampNum(raw.bgOffsetY, defaults.bgOffsetY, -640, 640),
    cardOpacity: clampNum(raw.cardOpacity, defaults.cardOpacity, 15, 95),
    bloom: clampNum(raw.bloom, defaults.bloom, 0, 2),
    showGrid: typeof raw.showGrid === 'boolean' ? raw.showGrid : defaults.showGrid,
    showAnnotations:
      typeof raw.showAnnotations === 'boolean' ? raw.showAnnotations : defaults.showAnnotations,
    showSafeArea:
      typeof raw.showSafeArea === 'boolean' ? raw.showSafeArea : defaults.showSafeArea,
    eyebrowPosition:
      raw.eyebrowPosition === 'above' || raw.eyebrowPosition === 'below'
        ? raw.eyebrowPosition
        : defaults.eyebrowPosition,
    eyebrowFontSize: clampNum(raw.eyebrowFontSize, defaults.eyebrowFontSize, 12, 36),
    titleFontSize: clampNum(raw.titleFontSize, defaults.titleFontSize, 36, 92),
    cardTitleFontSize: clampNum(raw.cardTitleFontSize, defaults.cardTitleFontSize, 16, 48),
    fighterTitleFontSize: clampNum(
      raw.fighterTitleFontSize,
      defaults.fighterTitleFontSize,
      14,
      38,
    ),
    cardHeaderFontSize: clampNum(raw.cardHeaderFontSize, defaults.cardHeaderFontSize, 10, 26),
    cardBadgeFontSize: clampNum(raw.cardBadgeFontSize, defaults.cardBadgeFontSize, 10, 26),
    cardCaliperFontSize: clampNum(raw.cardCaliperFontSize, defaults.cardCaliperFontSize, 9, 24),
    cardCornerTagFontSize: clampNum(
      raw.cardCornerTagFontSize,
      defaults.cardCornerTagFontSize,
      10,
      24,
    ),
  }
}

function loadSavedSettings(): PosterSettings {
  const defaults = createDefaultSettings()
  try {
    const rawText = window.localStorage.getItem(STORAGE_KEY)
    if (!rawText) return defaults
    const parsed = JSON.parse(rawText) as Partial<PosterSettings> & Record<string, unknown>
    const rawVisuals = (
      parsed.visuals && typeof parsed.visuals === 'object' ? parsed.visuals : {}
    ) as Record<string, unknown>

    return {
      ...defaults,
      layout: ALL_LAYOUTS.includes(parsed.layout as PosterLayout)
        ? (parsed.layout as PosterLayout)
        : defaults.layout,
      visuals: {
        atlasArc: mergeVisualSettings('atlasArc', rawVisuals.atlasArc),
        atlasLens: mergeVisualSettings('atlasLens', rawVisuals.atlasLens),
        atlasWeapons: mergeVisualSettings('atlasWeapons', rawVisuals.atlasWeapons),
        banner: mergeVisualSettings('banner', rawVisuals.banner),
      },
      bannerTitle:
        typeof parsed.bannerTitle === 'string' ? parsed.bannerTitle : defaults.bannerTitle,
      bannerSide: typeof parsed.bannerSide === 'string' ? parsed.bannerSide : defaults.bannerSide,
      bannerKicker:
        typeof parsed.bannerKicker === 'string' ? parsed.bannerKicker : defaults.bannerKicker,
      bannerKickerFontSize: clampNum(
        parsed.bannerKickerFontSize,
        defaults.bannerKickerFontSize,
        10,
        28,
      ),
      bannerSideFontSize: clampNum(parsed.bannerSideFontSize, defaults.bannerSideFontSize, 36, 104),
      bannerRightWindowHeight: clampNum(
        parsed.bannerRightWindowHeight,
        defaults.bannerRightWindowHeight,
        96,
        246,
      ),
      bannerDuration: clampNum(parsed.bannerDuration, defaults.bannerDuration, 1.5, 10),
      bannerSweepSpeed: clampNum(parsed.bannerSweepSpeed, defaults.bannerSweepSpeed, 0, 4),
      bannerPrismSpeed: clampNum(parsed.bannerPrismSpeed, defaults.bannerPrismSpeed, 0, 4),
      bannerRingSpeed: clampNum(parsed.bannerRingSpeed, defaults.bannerRingSpeed, 0, 4),
      bannerRailSpeed: clampNum(parsed.bannerRailSpeed, defaults.bannerRailSpeed, 0, 4),
      bannerSpectrumSpeed: clampNum(
        parsed.bannerSpectrumSpeed,
        defaults.bannerSpectrumSpeed,
        0,
        4,
      ),
      bannerFps: Math.round(clampNum(parsed.bannerFps, defaults.bannerFps, 1, 60)),
      content: mergeContentWithDefaults(parsed.content),
    }
  } catch (error) {
    console.warn('读取本地工作台存档失败，已回退默认配置:', error)
    return defaults
  }
}

const seriesCounts = {
  ARC: String(ships.filter((ship) => ship.series === 'ARC').length).padStart(2, '0'),
  LENS: `${String(ships.filter((ship) => ship.series === 'LENS').length).padStart(2, '0')}+${String(fighterWings.length).padStart(2, '0')}`,
  WEAPONS: String(weapons.length).padStart(2, '0'),
}

const layoutNames: Record<PosterLayout, string> = {
  atlasArc: '星坠设计图版',
  atlasLens: '紫菀设计图版',
  atlasWeapons: '现役武备图版',
  banner: '通用横幅编辑',
}

type AtlasLayout = Exclude<PosterLayout, 'banner'>

const layoutCardItems: Record<AtlasLayout, { id: string; label: string }[]> = {
  atlasArc: [
    'astd_xc_001',
    'astd_xc_102',
    'astd_xc_101',
    'astd_xc_105',
    'astd_xc_002',
    'astd_xc_103',
    'astd_xc_104',
    'astd_lh_001',
  ].map((id, idx) => {
    const found = ships.find((s) => s.id === id)
    return {
      id,
      label: `${String(idx + 1).padStart(2, '0')}. ${found?.name ?? id} (${found?.designation ?? ''})`,
    }
  }),
  atlasLens: [
    ...[
      'astd_zw_102',
      'astd_zw_001',
      'astd_zw_002',
      'astd_zw_101',
      'astd_zw_103',
      'astd_lh_002',
    ].map((id, idx) => {
      const found = ships.find((s) => s.id === id)
      return {
        id,
        label: `${String(idx + 1).padStart(2, '0')}. ${found?.name ?? id} (${found?.designation ?? ''})`,
      }
    }),
    ...fighterWings.map((w, idx) => ({
      id: w.id,
      label: `战机 ${idx + 1}. ${w.name} (${w.designation})`,
    })),
  ],
  atlasWeapons: weapons.map((w, idx) => ({
    id: w.id,
    label: `${String(idx + 1).padStart(2, '0')}. [${w.series}] ${w.name}`,
  })),
}

type IconName =
  | 'atlas'
  | 'arc'
  | 'weapon'
  | 'banner'
  | 'grid'
  | 'label'
  | 'safe'
  | 'reset'
  | 'export'
  | 'video'
  | 'play'
  | 'pause'

function Icon({ name }: { name: IconName }) {
  const paths: Record<IconName, React.ReactNode> = {
    atlas: (
      <>
        <rect x="4" y="3" width="16" height="18" />
        <path d="M8 7h8M8 11h8M8 15h4" />
      </>
    ),
    arc: (
      <>
        <path d="M4 4h16v16H4z" />
        <path d="M4 10h16M10 4v16" />
      </>
    ),
    weapon: (
      <>
        <path d="M12 3l4 5v8l-4 5-4-5V8z" />
        <path d="M12 8v8M5 12h3M16 12h3" />
      </>
    ),
    banner: <path d="M3 6h18v12H3zM8 10h8M8 14h5" />,
    grid: (
      <>
        <rect x="3" y="3" width="18" height="18" />
        <path d="M9 3v18M15 3v18M3 9h18M3 15h18" />
      </>
    ),
    label: (
      <>
        <path d="M4 5h16v11H9l-5 4z" />
        <path d="M8 9h8M8 12h5" />
      </>
    ),
    safe: (
      <>
        <path d="M8 3H3v5M16 3h5v5M3 16v5h5M21 16v5h-5" />
        <rect x="7" y="7" width="10" height="10" strokeDasharray="2 2" />
      </>
    ),
    reset: (
      <>
        <path d="M4 10a8 8 0 1 1 2 7" />
        <path d="M4 4v6h6" />
      </>
    ),
    export: (
      <>
        <path d="M12 3v12M7 10l5 5 5-5" />
        <path d="M4 16v5h16v-5" />
      </>
    ),
    video: (
      <>
        <rect x="3" y="5" width="13" height="14" />
        <path d="M16 10l5-3v10l-5-3z" />
      </>
    ),
    play: <path d="M8 5l11 7-11 7z" />,
    pause: <path d="M8 5v14M16 5v14" />,
  }
  return (
    <svg viewBox="0 0 24 24" aria-hidden="true">
      {paths[name]}
    </svg>
  )
}

interface ToggleProps {
  label: string
  description: string
  checked: boolean
  onChange: (checked: boolean) => void
}

function Toggle({ label, description, checked, onChange }: ToggleProps) {
  return (
    <div className="toggle-row">
      <div>
        <span className="control-label">{label}</span>
        <span className="control-description">{description}</span>
      </div>
      <button
        type="button"
        className={`switch ${checked ? 'is-on' : ''}`}
        role="switch"
        aria-checked={checked}
        aria-label={label}
        onClick={() => onChange(!checked)}
      >
        <span />
      </button>
    </div>
  )
}

interface SliderProps {
  idKey: string
  label: string
  value: number
  min: number
  max: number
  step: number
  displayValue: string
  onChange: (value: number) => void
}

function Slider({ idKey, label, value, min, max, step, displayValue, onChange }: SliderProps) {
  const id = `slider-${idKey}`
  return (
    <div className="slider-control">
      <div className="slider-heading">
        <label htmlFor={id}>{label}</label>
        <output htmlFor={id}>{displayValue}</output>
      </div>
      <input
        id={id}
        type="range"
        min={min}
        max={max}
        step={step}
        value={value}
        onChange={(event) => onChange(Number(event.target.value))}
      />
      <div className="range-labels">
        <span>{min}</span>
        <span>{max}</span>
      </div>
    </div>
  )
}

export default function App() {
  const [settings, setSettings] = useState<PosterSettings>(() => loadSavedSettings())
  const [selectedCardByLayout, setSelectedCardByLayout] = useState<Record<AtlasLayout, string>>({
    atlasArc: layoutCardItems.atlasArc[0].id,
    atlasLens: layoutCardItems.atlasLens[0].id,
    atlasWeapons: layoutCardItems.atlasWeapons[0].id,
  })
  const [exportScale, setExportScale] = useState<ExportScale>(1)
  const [posterFormat, setPosterFormat] = useState<PosterFormat>('webp')
  const [bannerFormat, setBannerFormat] = useState<BannerFormat>('webp')
  const [bannerStatic, setBannerStatic] = useState(false)
  const [exporting, setExporting] = useState(false)
  const [exportProgress, setExportProgress] = useState(0)
  const [notice, setNotice] = useState('')
  const [exportError, setExportError] = useState('')
  const [renderError, setRenderError] = useState('')
  const [playing, setPlaying] = useState(true)
  const [videoOpen, setVideoOpen] = useState(false)
  const [videoBusy, setVideoBusy] = useState(false)
  const exportCancelled = useRef(false)

  const { assets, errors: assetErrors, pending } = usePosterAssets()
  const { ready: fontsReady, error: fontError } = useRubikFont()
  const spec = layoutSpecs[settings.layout]
  const activeVisual = getActiveVisual(settings)
  const isBanner = settings.layout === 'banner'
  const isShipAtlas = settings.layout === 'atlasArc' || settings.layout === 'atlasLens'
  const animatedBanner = isBanner && !bannerStatic
  const exportSize = scaledLayoutSize(settings.layout, exportScale)
  const resourcesReady = pending === 0 && fontsReady && assetErrors.length === 0 && !fontError

  const defaultContent = useMemo(() => createDefaultContent(), [])

  useEffect(() => {
    try {
      window.localStorage.setItem(STORAGE_KEY, JSON.stringify(settings))
    } catch (error) {
      console.warn('写入本地工作台存档失败:', error)
    }
  }, [settings])

  function update<K extends keyof PosterSettings>(key: K, value: PosterSettings[K]): void {
    setSettings((current) => ({ ...current, [key]: value }))
    setNotice('')
    setExportError('')
  }

  function updateVisual<K extends keyof LayoutVisualSettings>(
    key: K,
    value: LayoutVisualSettings[K],
    targetLayout: PosterLayout = settings.layout,
  ): void {
    setSettings((current) => ({
      ...current,
      visuals: {
        ...current.visuals,
        [targetLayout]: {
          ...getActiveVisual(current, targetLayout),
          [key]: value,
        },
      },
    }))
    setNotice('')
    setExportError('')
  }

  function resetCurrentLayoutVisual(): void {
    const targetLayout = settings.layout
    setSettings((current) => ({
      ...current,
      visuals: {
        ...current.visuals,
        [targetLayout]: createDefaultVisualSettings(targetLayout),
      },
    }))
    setNotice('已恢复当前版式画面与字号默认参数')
    setExportError('')
  }

  function updatePageText<K extends keyof PageTextConfig>(
    layout: AtlasLayout,
    key: K,
    value: PageTextConfig[K],
  ): void {
    setSettings((current) => ({
      ...current,
      content: {
        ...current.content,
        pages: {
          ...current.content.pages,
          [layout]: {
            ...current.content.pages[layout],
            [key]: value,
          },
        },
      },
    }))
    setNotice('')
    setExportError('')
  }

  function updateCardText<K extends keyof CardTextConfig>(
    cardId: string,
    key: K,
    value: CardTextConfig[K],
  ): void {
    setSettings((current) => ({
      ...current,
      content: {
        ...current.content,
        cards: {
          ...current.content.cards,
          [cardId]: {
            ...current.content.cards[cardId],
            [key]: value,
          },
        },
      },
    }))
    setNotice('')
    setExportError('')
  }

  function updateWeaponIcon<K extends keyof WeaponIconSpec>(
    weaponId: string,
    key: K,
    value: WeaponIconSpec[K],
  ): void {
    setSettings((current) => ({
      ...current,
      content: {
        ...current.content,
        weaponIcons: {
          ...current.content.weaponIcons,
          [weaponId]: {
            ...current.content.weaponIcons[weaponId],
            [key]: value,
          },
        },
      },
    }))
    setNotice('')
    setExportError('')
  }

  function resetCurrentCard(cardId: string): void {
    const defCard = defaultContent.cards[cardId]
    if (!defCard) return
    const defIcon = defaultContent.weaponIcons[cardId]
    setSettings((current) => ({
      ...current,
      content: {
        ...current.content,
        cards: {
          ...current.content.cards,
          [cardId]: { ...defCard },
        },
        weaponIcons: defIcon
          ? {
              ...current.content.weaponIcons,
              [cardId]: { ...defIcon },
            }
          : current.content.weaponIcons,
      },
    }))
    setNotice('已恢复当前卡片默认配置')
    setExportError('')
  }

  const onRenderError = useCallback((message: string) => setRenderError(message), [])

  function changeLayout(layout: PosterLayout): void {
    if (exporting || videoBusy) return
    update('layout', layout)
    setExportScale(1)
    setVideoOpen(false)
  }

  function resetAll(): void {
    if (exporting || videoBusy) return
    const fresh = createDefaultSettings()
    setSettings(fresh)
    setExportScale(1)
    setPosterFormat('webp')
    setBannerFormat('webp')
    setBannerStatic(false)
    setPlaying(true)
    try {
      window.localStorage.removeItem(STORAGE_KEY)
    } catch (error) {
      console.warn('清理本地存档失败:', error)
    }
    setNotice('全部参数与文案存档已恢复默认')
    setExportError('')
  }

  async function exportPoster(): Promise<void> {
    if (exporting || videoBusy || !resourcesReady || renderError) return
    if (
      animatedBanner &&
      (!Number.isInteger(settings.bannerFps) || settings.bannerFps < 1 || settings.bannerFps > 60)
    ) {
      setNotice('')
      setExportError('导出 FPS 必须是 1 到 60 的整数')
      return
    }
    const format = animatedBanner ? bannerFormat : posterFormat
    const formatName = animatedBanner && format === 'png' ? 'APNG' : format.toUpperCase()
    exportCancelled.current = false
    setExporting(true)
    setExportProgress(0)
    setNotice(animatedBanner ? `准备生成动画 ${formatName}…` : `正在生成无损 ${formatName}…`)
    setExportError('')
    const onProgress = (progress: { message: string; value: number }) => {
      setNotice(progress.message)
      setExportProgress(progress.value)
    }
    try {
      const blob = animatedBanner
        ? await encodeBanner(
            { settings, assets, scale: exportScale, format: bannerFormat },
            onProgress,
          )
        : await encodePoster(
            { settings, assets, scale: exportScale, format: posterFormat },
            onProgress,
          )
      const url = URL.createObjectURL(blob)
      const link = document.createElement('a')
      link.href = url
      link.download = `fossic-${settings.layout}${isBanner && bannerStatic ? '-static' : ''}-${exportSize.width}x${exportSize.height}.${format}`
      document.body.appendChild(link)
      link.click()
      link.remove()
      window.setTimeout(() => URL.revokeObjectURL(url), 1000)
      setNotice(
        `已导出 ${exportSize.width} × ${exportSize.height} ${animatedBanner ? '动画 ' : ''}${formatName}`,
      )
      setExportProgress(1)
    } catch (error) {
      console.error(error)
      setExportError(
        exportCancelled.current
          ? '导出已取消'
          : `导出失败: ${error instanceof Error ? error.message : String(error)}`,
      )
      setNotice('')
    } finally {
      setExporting(false)
    }
  }

  function cancelExport(): void {
    exportCancelled.current = true
    terminateFFmpeg()
    setNotice('正在终止导出')
  }

  const blocked = exporting || videoBusy || !resourcesReady || Boolean(renderError)
  const fpsDisplay = Number.isFinite(settings.bannerFps) ? settings.bannerFps : '--'
  const footerText =
    settings.layout === 'atlasArc'
      ? `ARC / ${seriesCounts.ARC} HULLS`
      : settings.layout === 'atlasLens'
        ? `LENS / ${seriesCounts.LENS} UNITS`
        : settings.layout === 'atlasWeapons'
          ? `ORDNANCE / ${seriesCounts.WEAPONS} WEAPONS`
          : `${fpsDisplay} FPS / ${settings.bannerDuration.toFixed(1)} SEC / LOOP`

  const atlasLayout = !isBanner ? (settings.layout as AtlasLayout) : null
  const activePageText = atlasLayout ? settings.content.pages[atlasLayout] : null
  const activeCardId = atlasLayout ? selectedCardByLayout[atlasLayout] : ''
  const activeCardText = activeCardId ? settings.content.cards[activeCardId] : null
  const activeWeaponIcon =
    atlasLayout === 'atlasWeapons' && activeCardId
      ? settings.content.weaponIcons[activeCardId]
      : null
  const isSelectedShip = Boolean(activeCardId && shipById.has(activeCardId))

  return (
    <div className="workbench">
      <header className="app-header">
        <div className="app-brand">
          <img src="/assets/crest.png" alt="" />
          <div>
            <strong>FOSSIC</strong>
            <span>宣传图版工作台</span>
          </div>
        </div>
        <div className="document-title">
          <span>ASTERIA DIRECTORATE</span>
          <span className="document-divider">/</span>
          <span>{layoutNames[settings.layout]}</span>
        </div>
        <div className={`engine-status ${resourcesReady ? 'is-ready' : ''}`}>
          <span className="status-dot" />
          {!fontsReady && !fontError
            ? '载入 Rubik'
            : pending > 0
              ? `载入素材 ${pending}`
              : assetErrors.length > 0 || fontError
                ? '资源异常'
                : '就绪 · 本地存档同步'}
        </div>
      </header>

      <div className="workspace">
        <nav className="tool-rail" aria-label="工作台工具">
          <div className="rail-group">
            <button
              disabled={exporting || videoBusy}
              className={settings.layout === 'atlasArc' && !videoOpen ? 'is-active' : ''}
              title="星坠设计"
              aria-label="切换到星坠设计图鉴"
              onClick={() => changeLayout('atlasArc')}
            >
              <Icon name="atlas" />
            </button>
            <button
              disabled={exporting || videoBusy}
              className={settings.layout === 'atlasLens' && !videoOpen ? 'is-active' : ''}
              title="紫菀设计"
              aria-label="切换到紫菀设计图鉴"
              onClick={() => changeLayout('atlasLens')}
            >
              <Icon name="arc" />
            </button>
            <button
              disabled={exporting || videoBusy}
              className={settings.layout === 'atlasWeapons' && !videoOpen ? 'is-active' : ''}
              title="现役武备"
              aria-label="切换到现役武备图鉴"
              onClick={() => changeLayout('atlasWeapons')}
            >
              <Icon name="weapon" />
            </button>
            <button
              disabled={exporting || videoBusy}
              className={settings.layout === 'banner' && !videoOpen ? 'is-active' : ''}
              title="通用横幅"
              aria-label="切换到通用横幅"
              onClick={() => changeLayout('banner')}
            >
              <Icon name="banner" />
            </button>
            <button
              disabled={exporting}
              className={videoOpen ? 'is-active' : ''}
              title="视频转 WebP / GIF"
              aria-label="打开视频转动画工具"
              aria-pressed={videoOpen}
              onClick={() => setVideoOpen(true)}
            >
              <Icon name="video" />
            </button>
          </div>
          <div className="rail-group rail-group--middle">
            <button
              disabled={videoOpen}
              className={activeVisual.showGrid ? 'is-active' : ''}
              title="网格与等势线"
              aria-label="切换坐标网格"
              aria-pressed={activeVisual.showGrid}
              onClick={() => updateVisual('showGrid', !activeVisual.showGrid)}
            >
              <Icon name="grid" />
            </button>
            <button
              disabled={videoOpen}
              className={activeVisual.showAnnotations ? 'is-active' : ''}
              title="工程蓝图与标尺"
              aria-label="切换舰船标注"
              aria-pressed={activeVisual.showAnnotations}
              onClick={() => updateVisual('showAnnotations', !activeVisual.showAnnotations)}
            >
              <Icon name="label" />
            </button>
            <button
              disabled={videoOpen}
              className={activeVisual.showSafeArea ? 'is-active' : ''}
              title="安全边距"
              aria-label="切换安全边距"
              aria-pressed={activeVisual.showSafeArea}
              onClick={() => updateVisual('showSafeArea', !activeVisual.showSafeArea)}
            >
              <Icon name="safe" />
            </button>
          </div>
          <div className="rail-group rail-group--bottom">
            <button
              title="清空存档并重置参数"
              aria-label="重置参数"
              disabled={exporting || videoBusy || videoOpen}
              onClick={resetAll}
            >
              <Icon name="reset" />
            </button>
            <button
              className="rail-export"
              title="导出图片"
              aria-label="导出图片"
              disabled={blocked || videoOpen}
              onClick={exportPoster}
            >
              <Icon name="export" />
            </button>
          </div>
        </nav>

        <main className="preview-area">
          <div className="preview-meta">
            <div>
              <span className="meta-index">
                {String(Object.keys(layoutNames).indexOf(settings.layout) + 1).padStart(2, '0')}
              </span>
              <span>{layoutNames[settings.layout]}</span>
            </div>
            <span>
              {isBanner ? exportSize.width : spec.width} ×{' '}
              {isBanner ? exportSize.height : spec.height} PX
            </span>
          </div>
          <div className={`canvas-stage canvas-stage--${settings.layout}`}>
            <div className="canvas-registration canvas-registration--top" />
            <PosterCanvas
              settings={settings}
              assets={assets}
              resourcesReady={resourcesReady}
              playing={playing}
              scale={isBanner ? exportScale : 1}
              onRenderError={onRenderError}
            />
            <div className="canvas-registration canvas-registration--bottom" />
          </div>
          <div className="preview-footer">
            <span>CANVAS 2D · INDEPENDENT SAVE</span>
            <span>{footerText}</span>
            <span>{isBanner ? (playing ? '循环播放中' : '已暂停') : '预览等比缩放'}</span>
          </div>
        </main>

        {videoOpen ? (
          <VideoConverter onClose={() => setVideoOpen(false)} onBusyChange={setVideoBusy} />
        ) : (
          <aside className="inspector" aria-label="海报参数">
            <div className="inspector-heading">
              <div>
                <span className="eyebrow">INSPECTOR</span>
                <h1>海报参数与文案</h1>
              </div>
              <button
                type="button"
                className="text-button"
                disabled={exporting || videoBusy}
                onClick={resetAll}
              >
                重置存档
              </button>
            </div>

            <section className="panel-section">
              <h2>
                <span>01</span>版式
              </h2>
              <div className="layout-options">
                <button
                  disabled={exporting || videoBusy}
                  className={settings.layout === 'atlasArc' ? 'is-selected' : ''}
                  onClick={() => changeLayout('atlasArc')}
                >
                  <span>星坠设计</span>
                  <small>ARC / {seriesCounts.ARC}</small>
                </button>
                <button
                  disabled={exporting || videoBusy}
                  className={settings.layout === 'atlasLens' ? 'is-selected' : ''}
                  onClick={() => changeLayout('atlasLens')}
                >
                  <span>紫菀设计</span>
                  <small>LENS / {seriesCounts.LENS}</small>
                </button>
                <button
                  disabled={exporting || videoBusy}
                  className={settings.layout === 'atlasWeapons' ? 'is-selected' : ''}
                  onClick={() => changeLayout('atlasWeapons')}
                >
                  <span>现役武备</span>
                  <small>WPN / {seriesCounts.WEAPONS}</small>
                </button>
                <button
                  disabled={exporting || videoBusy}
                  className={settings.layout === 'banner' ? 'is-selected' : ''}
                  onClick={() => changeLayout('banner')}
                >
                  <span>通用横幅</span>
                  <small>1920 × 270</small>
                </button>
              </div>
            </section>

            {isBanner && (
              <>
                <section className="panel-section banner-fields">
                  <h2>
                    <span>02</span>横幅文本与右侧窗口
                  </h2>
                  <label>
                    主文本
                    <input
                      value={settings.bannerTitle}
                      onChange={(event) => update('bannerTitle', event.target.value)}
                    />
                  </label>
                  <label>
                    右侧窗口文本
                    <input
                      value={settings.bannerSide}
                      onChange={(event) => update('bannerSide', event.target.value)}
                    />
                  </label>
                  <label>
                    顶部标记 (留空隐藏)
                    <input
                      value={settings.bannerKicker}
                      onChange={(event) => update('bannerKicker', event.target.value)}
                    />
                  </label>
                  <div className="inline-slider">
                    <Slider
                      idKey="banner-kicker-font"
                      label="顶部标记字号"
                      value={settings.bannerKickerFontSize}
                      min={10}
                      max={28}
                      step={1}
                      displayValue={`${settings.bannerKickerFontSize}px`}
                      onChange={(value) => update('bannerKickerFontSize', value)}
                    />
                  </div>
                  <div className="inline-slider">
                    <Slider
                      idKey="banner-right-height"
                      label="右侧窗口高度"
                      value={settings.bannerRightWindowHeight}
                      min={96}
                      max={246}
                      step={2}
                      displayValue={`${settings.bannerRightWindowHeight}px`}
                      onChange={(value) => update('bannerRightWindowHeight', value)}
                    />
                  </div>
                  <div className="inline-slider">
                    <Slider
                      idKey="banner-side-font"
                      label="右侧窗口字号"
                      value={settings.bannerSideFontSize}
                      min={36}
                      max={104}
                      step={2}
                      displayValue={`${settings.bannerSideFontSize}px`}
                      onChange={(value) => update('bannerSideFontSize', value)}
                    />
                  </div>
                </section>

                <section className="panel-section banner-fields">
                  <h2>
                    <span>03</span>横幅动画速度
                  </h2>
                  <Slider
                    idKey="banner-duration"
                    label="循环周期时长 (越小越快)"
                    value={settings.bannerDuration}
                    min={1.5}
                    max={10}
                    step={0.5}
                    displayValue={`${settings.bannerDuration.toFixed(1)}s`}
                    onChange={(value) => update('bannerDuration', value)}
                  />
                  <Slider
                    idKey="banner-sweep"
                    label="扫描光波速度"
                    value={settings.bannerSweepSpeed}
                    min={0}
                    max={4}
                    step={1}
                    displayValue={
                      settings.bannerSweepSpeed === 0 ? '关闭' : `${settings.bannerSweepSpeed}x`
                    }
                    onChange={(value) => update('bannerSweepSpeed', value)}
                  />
                  <Slider
                    idKey="banner-prism"
                    label="棱镜视差速度"
                    value={settings.bannerPrismSpeed}
                    min={0}
                    max={4}
                    step={1}
                    displayValue={
                      settings.bannerPrismSpeed === 0 ? '静止' : `${settings.bannerPrismSpeed}x`
                    }
                    onChange={(value) => update('bannerPrismSpeed', value)}
                  />
                  <Slider
                    idKey="banner-ring"
                    label="光学仪轨转速"
                    value={settings.bannerRingSpeed}
                    min={0}
                    max={4}
                    step={1}
                    displayValue={
                      settings.bannerRingSpeed === 0 ? '静止' : `${settings.bannerRingSpeed}x`
                    }
                    onChange={(value) => update('bannerRingSpeed', value)}
                  />
                  <Slider
                    idKey="banner-rail"
                    label="边缘导轨速度"
                    value={settings.bannerRailSpeed}
                    min={0}
                    max={4}
                    step={1}
                    displayValue={
                      settings.bannerRailSpeed === 0 ? '静止' : `${settings.bannerRailSpeed}x`
                    }
                    onChange={(value) => update('bannerRailSpeed', value)}
                  />
                  <Slider
                    idKey="banner-spectrum"
                    label="能量光谱律动"
                    value={settings.bannerSpectrumSpeed}
                    min={0}
                    max={4}
                    step={1}
                    displayValue={
                      settings.bannerSpectrumSpeed === 0
                        ? '静止'
                        : `${settings.bannerSpectrumSpeed}x`
                    }
                    onChange={(value) => update('bannerSpectrumSpeed', value)}
                  />
                  <label>
                    导出 FPS
                    <input
                      type="number"
                      min="1"
                      max="60"
                      step="1"
                      value={Number.isNaN(settings.bannerFps) ? '' : settings.bannerFps}
                      disabled={exporting || bannerStatic}
                      onChange={(event) => {
                        const raw = event.target.value
                        update('bannerFps', raw === '' ? Number.NaN : Number(raw))
                      }}
                    />
                  </label>
                  <button
                    type="button"
                    className="playback-button"
                    onClick={() => setPlaying((current) => !current)}
                  >
                    <Icon name={playing ? 'pause' : 'play'} />
                    {playing ? '暂停动画' : '播放动画'}
                  </button>
                </section>
              </>
            )}

            {atlasLayout && activePageText && (
              <>
                <section className="panel-section banner-fields">
                  <h2>
                    <span>02</span>版面文案与标题字号
                  </h2>
                  <label>
                    海报眉标 (留空隐藏)
                    <input
                      value={activePageText.kicker}
                      onChange={(e) => updatePageText(atlasLayout, 'kicker', e.target.value)}
                    />
                  </label>
                  <label>
                    眉标位置
                    <div className="export-scale export-scale--compact" role="group" aria-label="眉标位置">
                      {([
                        ['above', '主标题上方'],
                        ['below', '主标题下方'],
                      ] as [EyebrowPosition, string][]).map(([pos, label]) => (
                        <button
                          key={pos}
                          type="button"
                          className={activeVisual.eyebrowPosition === pos ? 'is-selected' : ''}
                          aria-pressed={activeVisual.eyebrowPosition === pos}
                          onClick={() => updateVisual('eyebrowPosition', pos, atlasLayout)}
                        >
                          {label}
                        </button>
                      ))}
                    </div>
                  </label>
                  <div className="inline-slider">
                    <Slider
                      idKey={`${atlasLayout}-eyebrow-size`}
                      label="眉标字号"
                      value={activeVisual.eyebrowFontSize}
                      min={12}
                      max={36}
                      step={1}
                      displayValue={`${activeVisual.eyebrowFontSize}px`}
                      onChange={(value) => updateVisual('eyebrowFontSize', value, atlasLayout)}
                    />
                  </div>
                  <label>
                    海报主标题
                    <input
                      value={activePageText.title}
                      onChange={(e) => updatePageText(atlasLayout, 'title', e.target.value)}
                    />
                  </label>
                  <div className="inline-slider">
                    <Slider
                      idKey={`${atlasLayout}-title-size`}
                      label="主标题字号"
                      value={activeVisual.titleFontSize}
                      min={36}
                      max={92}
                      step={2}
                      displayValue={`${activeVisual.titleFontSize}px`}
                      onChange={(value) => updateVisual('titleFontSize', value, atlasLayout)}
                    />
                  </div>
                  {isShipAtlas && (
                    <>
                      <div className="field-grid field-grid--compact">
                        <label>
                          主力舰分隔标题
                          <input
                            value={activePageText.sectionCapitalTitle}
                            onChange={(e) =>
                              updatePageText(atlasLayout, 'sectionCapitalTitle', e.target.value)
                            }
                          />
                        </label>
                        <label>
                          巡洋舰分隔标题
                          <input
                            value={activePageText.sectionCruiserTitle}
                            onChange={(e) =>
                              updatePageText(atlasLayout, 'sectionCruiserTitle', e.target.value)
                            }
                          />
                        </label>
                      </div>
                      <div className="field-grid field-grid--compact">
                        <label>
                          驱逐舰分隔标题
                          <input
                            value={activePageText.sectionDestroyerTitle}
                            onChange={(e) =>
                              updatePageText(atlasLayout, 'sectionDestroyerTitle', e.target.value)
                            }
                          />
                        </label>
                        <label>
                          护卫舰分隔标题
                          <input
                            value={activePageText.sectionFrigateTitle}
                            onChange={(e) =>
                              updatePageText(atlasLayout, 'sectionFrigateTitle', e.target.value)
                            }
                          />
                        </label>
                      </div>
                    </>
                  )}
                  {(atlasLayout === 'atlasLens' || atlasLayout === 'atlasWeapons') && (
                    <div className="field-grid field-grid--compact">
                      <label>
                        {atlasLayout === 'atlasLens' ? '战机联队角标' : '分栏一角标'}
                        <input
                          value={activePageText.sectionPrimaryTag}
                          onChange={(e) =>
                            updatePageText(atlasLayout, 'sectionPrimaryTag', e.target.value)
                          }
                        />
                      </label>
                      <label>
                        {atlasLayout === 'atlasLens' ? '战机联队标题' : '分栏一标题'}
                        <input
                          value={activePageText.sectionPrimaryTitle}
                          onChange={(e) =>
                            updatePageText(atlasLayout, 'sectionPrimaryTitle', e.target.value)
                          }
                        />
                      </label>
                    </div>
                  )}
                  {atlasLayout === 'atlasWeapons' && (
                    <div className="field-grid field-grid--compact">
                      <label>
                        分栏二角标
                        <input
                          value={activePageText.sectionSecondaryTag}
                          onChange={(e) =>
                            updatePageText(atlasLayout, 'sectionSecondaryTag', e.target.value)
                          }
                        />
                      </label>
                      <label>
                        分栏二标题
                        <input
                          value={activePageText.sectionSecondaryTitle}
                          onChange={(e) =>
                            updatePageText(atlasLayout, 'sectionSecondaryTitle', e.target.value)
                          }
                        />
                      </label>
                    </div>
                  )}
                  <label>
                    页脚左下文本 (留空隐藏)
                    <input
                      value={activePageText.footerLeft}
                      onChange={(e) => updatePageText(atlasLayout, 'footerLeft', e.target.value)}
                    />
                  </label>
                </section>

                {activeCardText && (
                  <section className="panel-section banner-fields">
                    <div className="section-header-row">
                      <h2>
                        <span>03</span>卡片各类字号 (当前版式)
                      </h2>
                    </div>
                    <Slider
                      idKey={`${atlasLayout}-card-title-size`}
                      label={atlasLayout === 'atlasWeapons' ? '武器名称字号' : '舰船主标题字号'}
                      value={activeVisual.cardTitleFontSize}
                      min={16}
                      max={48}
                      step={1}
                      displayValue={`${activeVisual.cardTitleFontSize}px`}
                      onChange={(value) => updateVisual('cardTitleFontSize', value, atlasLayout)}
                    />
                    {atlasLayout === 'atlasLens' && (
                      <Slider
                        idKey={`${atlasLayout}-fighter-title-size`}
                        label="战机卡主标题字号"
                        value={activeVisual.fighterTitleFontSize}
                        min={14}
                        max={38}
                        step={1}
                        displayValue={`${activeVisual.fighterTitleFontSize}px`}
                        onChange={(value) =>
                          updateVisual('fighterTitleFontSize', value, atlasLayout)
                        }
                      />
                    )}
                    <Slider
                      idKey={`${atlasLayout}-card-header-size`}
                      label="卡片顶栏字号"
                      value={activeVisual.cardHeaderFontSize}
                      min={10}
                      max={26}
                      step={1}
                      displayValue={`${activeVisual.cardHeaderFontSize}px`}
                      onChange={(value) => updateVisual('cardHeaderFontSize', value, atlasLayout)}
                    />
                    <Slider
                      idKey={`${atlasLayout}-card-badge-size`}
                      label="卡片右侧标签字号"
                      value={activeVisual.cardBadgeFontSize}
                      min={10}
                      max={26}
                      step={1}
                      displayValue={`${activeVisual.cardBadgeFontSize}px`}
                      onChange={(value) => updateVisual('cardBadgeFontSize', value, atlasLayout)}
                    />
                    <Slider
                      idKey={`${atlasLayout}-card-caliper-size`}
                      label="标尺标注字号"
                      value={activeVisual.cardCaliperFontSize}
                      min={9}
                      max={24}
                      step={1}
                      displayValue={`${activeVisual.cardCaliperFontSize}px`}
                      onChange={(value) => updateVisual('cardCaliperFontSize', value, atlasLayout)}
                    />
                    {isShipAtlas && (
                      <Slider
                        idKey={`${atlasLayout}-card-corner-size`}
                        label="左上角标铭牌字号"
                        value={activeVisual.cardCornerTagFontSize}
                        min={10}
                        max={24}
                        step={1}
                        displayValue={`${activeVisual.cardCornerTagFontSize}px`}
                        onChange={(value) =>
                          updateVisual('cardCornerTagFontSize', value, atlasLayout)
                        }
                      />
                    )}
                  </section>
                )}

                {activeCardText && (
                  <section className="panel-section banner-fields">
                    <div className="section-header-row">
                      <h2>
                        <span>04</span>单卡编辑
                      </h2>
                      <button
                        type="button"
                        className="text-button"
                        onClick={() => resetCurrentCard(activeCardId)}
                      >
                        重置此卡
                      </button>
                    </div>
                    <label>
                      选择目标卡片
                      <select
                        value={activeCardId}
                        onChange={(e) =>
                          setSelectedCardByLayout((cur) => ({
                            ...cur,
                            [atlasLayout]: e.target.value,
                          }))
                        }
                      >
                        {layoutCardItems[atlasLayout].map((item) => (
                          <option key={item.id} value={item.id}>
                            {item.label}
                          </option>
                        ))}
                      </select>
                    </label>
                    <div className="field-grid field-grid--compact">
                      <label>
                        主名称
                        <input
                          value={activeCardText.title}
                          onChange={(e) => updateCardText(activeCardId, 'title', e.target.value)}
                        />
                      </label>
                      <label>
                        舰级 / 副名
                        <input
                          value={activeCardText.subtitle}
                          onChange={(e) => updateCardText(activeCardId, 'subtitle', e.target.value)}
                        />
                      </label>
                    </div>
                    <label>
                      右侧标签 (留空隐藏)
                      <input
                        value={activeCardText.badge}
                        onChange={(e) => updateCardText(activeCardId, 'badge', e.target.value)}
                      />
                    </label>
                    <div className="field-grid field-grid--compact">
                      <label>
                        顶栏左侧
                        <input
                          value={activeCardText.headerLeft}
                          onChange={(e) =>
                            updateCardText(activeCardId, 'headerLeft', e.target.value)
                          }
                        />
                      </label>
                      <label>
                        顶栏右侧
                        <input
                          value={activeCardText.headerRight}
                          onChange={(e) =>
                            updateCardText(activeCardId, 'headerRight', e.target.value)
                          }
                        />
                      </label>
                    </div>
                    <label>
                      标尺标注 (留空隐藏)
                      <input
                        value={activeCardText.caliper}
                        onChange={(e) => updateCardText(activeCardId, 'caliper', e.target.value)}
                      />
                    </label>
                    {isSelectedShip && (
                      <label>
                        左上角标 (唯一舰船铭牌，留空隐藏)
                        <input
                          value={activeCardText.uniqueTag}
                          onChange={(e) =>
                            updateCardText(activeCardId, 'uniqueTag', e.target.value)
                          }
                        />
                      </label>
                    )}
                    {activeWeaponIcon && (
                      <>
                        <label>
                          伤害类型图标
                          <select
                            value={activeWeaponIcon.damageType}
                            onChange={(e) =>
                              updateWeaponIcon(
                                activeCardId,
                                'damageType',
                                e.target.value as WeaponDamageType,
                              )
                            }
                          >
                            {(Object.keys(damageTypeLabels) as WeaponDamageType[]).map((dt) => (
                              <option key={dt} value={dt}>
                                {damageTypeLabels[dt]} ({dt})
                              </option>
                            ))}
                          </select>
                        </label>
                        <label className="check-row">
                          <input
                            type="checkbox"
                            checked={activeWeaponIcon.ammoFeed}
                            onChange={(e) =>
                              updateWeaponIcon(activeCardId, 'ammoFeed', e.target.checked)
                            }
                          />
                          <span>弹匣 / 充能式武器标记</span>
                        </label>
                        <label className="check-row">
                          <input
                            type="checkbox"
                            checked={activeWeaponIcon.empDamage}
                            onChange={(e) =>
                              updateWeaponIcon(activeCardId, 'empDamage', e.target.checked)
                            }
                          />
                          <span>EMP 损坏武器标记</span>
                        </label>
                      </>
                    )}
                  </section>
                )}
              </>
            )}

            <section className="panel-section">
              <div className="section-header-row">
                <h2>
                  <span>{isBanner ? '04' : '05'}</span>当前版式透明度与画面
                </h2>
                <button
                  type="button"
                  className="text-button"
                  onClick={resetCurrentLayoutVisual}
                >
                  恢复本页
                </button>
              </div>
              <Slider
                idKey={`${settings.layout}-bg-opacity`}
                label="背景图透明度 (仅当前版式)"
                value={activeVisual.backgroundOpacity}
                min={0}
                max={100}
                step={1}
                displayValue={`${activeVisual.backgroundOpacity}%`}
                onChange={(value) => updateVisual('backgroundOpacity', value)}
              />
              <Slider
                idKey={`${settings.layout}-bg-scale`}
                label="背景缩放比例"
                value={activeVisual.bgScale}
                min={40}
                max={240}
                step={1}
                displayValue={`${activeVisual.bgScale}%`}
                onChange={(value) => updateVisual('bgScale', value)}
              />
              <Slider
                idKey={`${settings.layout}-bg-offset-x`}
                label="背景横向偏移"
                value={activeVisual.bgOffsetX}
                min={-640}
                max={640}
                step={2}
                displayValue={`${activeVisual.bgOffsetX > 0 ? '+' : ''}${activeVisual.bgOffsetX}px`}
                onChange={(value) => updateVisual('bgOffsetX', value)}
              />
              <Slider
                idKey={`${settings.layout}-bg-offset-y`}
                label="背景纵向偏移"
                value={activeVisual.bgOffsetY}
                min={-640}
                max={640}
                step={2}
                displayValue={`${activeVisual.bgOffsetY > 0 ? '+' : ''}${activeVisual.bgOffsetY}px`}
                onChange={(value) => updateVisual('bgOffsetY', value)}
              />
              <Slider
                idKey={`${settings.layout}-card-opacity`}
                label="卡片底板不透明度 (仅当前版式)"
                value={activeVisual.cardOpacity}
                min={15}
                max={95}
                step={1}
                displayValue={`${activeVisual.cardOpacity}%`}
                onChange={(value) => updateVisual('cardOpacity', value)}
              />
              {isShipAtlas && (
                <Slider
                  idKey={`${settings.layout}-bloom`}
                  label="舰体发光强度 (仅当前版式)"
                  value={activeVisual.bloom}
                  min={0}
                  max={2}
                  step={0.05}
                  displayValue={activeVisual.bloom.toFixed(2)}
                  onChange={(value) => updateVisual('bloom', value)}
                />
              )}
            </section>

            <section className="panel-section panel-section--toggles">
              <h2>
                <span>{isBanner ? '05' : '06'}</span>当前版式辅助图层
              </h2>
              <Toggle
                label="网格与等势线"
                description="卡片方格与背景等势线"
                checked={activeVisual.showGrid}
                onChange={(value) => updateVisual('showGrid', value)}
              />
              <Toggle
                label="工程蓝图与标尺"
                description="右侧轮廓线稿、标尺与光效节点"
                checked={activeVisual.showAnnotations}
                onChange={(value) => updateVisual('showAnnotations', value)}
              />
              <Toggle
                label="安全边距"
                description="显示画面安全区域"
                checked={activeVisual.showSafeArea}
                onChange={(value) => updateVisual('showSafeArea', value)}
              />
            </section>

            <section className="panel-section export-section">
              <h2>
                <span>{isBanner ? '06' : '07'}</span>导出
              </h2>
              {isBanner && (
                <div className="export-scale" aria-label="横幅导出类型">
                  <button
                    disabled={exporting}
                    className={!bannerStatic ? 'is-selected' : ''}
                    aria-pressed={!bannerStatic}
                    onClick={() => {
                      setBannerStatic(false)
                      setNotice('')
                      setExportError('')
                    }}
                  >
                    动画
                  </button>
                  <button
                    disabled={exporting}
                    className={bannerStatic ? 'is-selected' : ''}
                    aria-pressed={bannerStatic}
                    onClick={() => {
                      setBannerStatic(true)
                      setNotice('')
                      setExportError('')
                    }}
                  >
                    静态图
                  </button>
                </div>
              )}
              {animatedBanner ? (
                <div className="export-scale export-scale--formats" aria-label="动画格式">
                  {(['webp', 'gif', 'png'] as BannerFormat[]).map((format) => (
                    <button
                      key={format}
                      disabled={exporting}
                      className={bannerFormat === format ? 'is-selected' : ''}
                      aria-pressed={bannerFormat === format}
                      onClick={() => {
                        setBannerFormat(format)
                        setNotice('')
                        setExportError('')
                      }}
                    >
                      {format === 'png' ? 'APNG' : format.toUpperCase()}
                    </button>
                  ))}
                </div>
              ) : (
                <div className="export-scale" aria-label="图片格式">
                  {(['webp', 'png'] as PosterFormat[]).map((format) => (
                    <button
                      key={format}
                      disabled={exporting}
                      className={posterFormat === format ? 'is-selected' : ''}
                      aria-pressed={posterFormat === format}
                      onClick={() => {
                        setPosterFormat(format)
                        setNotice('')
                        setExportError('')
                      }}
                    >
                      {format.toUpperCase()}
                    </button>
                  ))}
                </div>
              )}
              {isBanner ? (
                <div className="export-scale export-scale--resolutions" aria-label="横幅导出分辨率">
                  {([0.25, 0.5, 1, 2] as ExportScale[]).map((scale) => {
                    const scaled = scaledLayoutSize('banner', scale)
                    return (
                      <button
                        key={scale}
                        disabled={exporting}
                        className={exportScale === scale ? 'is-selected' : ''}
                        aria-pressed={exportScale === scale}
                        onClick={() => {
                          setExportScale(scale)
                          setNotice('')
                          setExportError('')
                        }}
                      >
                        {scaled.width} × {scaled.height}
                      </button>
                    )
                  })}
                </div>
              ) : (
                <div className="export-scale" aria-label="导出比例">
                  {([1, 2] as ExportScale[]).map((scale) => (
                    <button
                      key={scale}
                      disabled={exporting}
                      className={exportScale === scale ? 'is-selected' : ''}
                      aria-pressed={exportScale === scale}
                      onClick={() => {
                        setExportScale(scale)
                        setNotice('')
                        setExportError('')
                      }}
                    >
                      {scale}x
                    </button>
                  ))}
                </div>
              )}
              <div className="export-spec">
                <span>
                  {animatedBanner
                    ? `ANIMATED ${bannerFormat === 'png' ? 'APNG' : bannerFormat.toUpperCase()} / ${fpsDisplay} FPS`
                    : `${posterFormat.toUpperCase()} / 无损压缩`}
                </span>
                <span>
                  {exportSize.width} × {exportSize.height}
                </span>
              </div>
              <button type="button" className="export-button" disabled={blocked} onClick={exportPoster}>
                <Icon name="export" />
                <span>
                  {exporting
                    ? '正在导出…'
                    : !resourcesReady
                      ? '等待资源加载'
                      : animatedBanner
                        ? `导出动画 ${bannerFormat === 'png' ? 'APNG' : bannerFormat.toUpperCase()}`
                        : `导出 ${posterFormat.toUpperCase()}`}
                </span>
              </button>
              {exporting && (
                <button type="button" className="cancel-button" onClick={cancelExport}>
                  取消导出
                </button>
              )}
              {(notice || exporting) && (
                <p className="notice" role="status">
                  {notice}
                </p>
              )}
              {exporting && <progress className="export-progress" max="1" value={exportProgress} />}
              {exportError && (
                <p className="error-message" role="alert">
                  {exportError}
                </p>
              )}
            </section>
          </aside>
        )}
      </div>

      {(assetErrors.length > 0 || renderError || fontError) && (
        <div className="global-error" role="alert">
          <strong>渲染错误</strong>
          {renderError && <span>{renderError}</span>}
          {fontError && <span>{fontError}</span>}
          {assetErrors.map((error) => (
            <span key={error}>{error}</span>
          ))}
        </div>
      )}
    </div>
  )
}
