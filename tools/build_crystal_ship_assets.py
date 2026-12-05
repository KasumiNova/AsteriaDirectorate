#!/usr/bin/env python3
"""Generate POT ship sprites for astd_hy_101, packed FX textures from dev-resources, and crystal icons."""

from pathlib import Path
import math
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

REPO = Path(__file__).resolve().parent.parent
FX_SRC = REPO / "dev-resources" / "FX特效图"
SHIPS_DIR = REPO / "contents" / "graphics" / "ships"
FX_OUT = REPO / "contents" / "graphics" / "fx"
HULLMOD_ICONS_OUT = REPO / "contents" / "graphics" / "hullmods"
SYSTEM_ICONS_OUT = REPO / "contents" / "graphics" / "icons" / "hullsys"


def crop_ship_layers_tight(
    layer_pairs: list[tuple[Path, Path]],
    margin: int = 2,
) -> tuple[int, int, int, int]:
    """Crop aligned multi-layer ship sprites tightly to their shared non-transparent union bbox (even dimensions)."""
    imgs = [Image.open(src).convert("RGBA") for src, _ in layer_pairs]
    src_w, src_h = imgs[0].size
    for (src, _), im in zip(layer_pairs, imgs):
        assert im.size == (src_w, src_h), f"{src} size {im.size} != {(src_w, src_h)}"

    comb_alpha = np.zeros((src_h, src_w), dtype=np.uint8)
    for im in imgs:
        comb_alpha = np.maximum(comb_alpha, np.array(im)[..., 3])
    ys, xs = np.where(comb_alpha >= 1)
    assert len(xs) > 0, "Empty sprite layers"

    min_x, max_x = int(xs.min()), int(xs.max())
    min_y, max_y = int(ys.min()), int(ys.max())
    raw_w = (max_x - min_x + 1) + margin * 2
    raw_h = (max_y - min_y + 1) + margin * 2
    out_w = raw_w + (raw_w % 2)
    out_h = raw_h + (raw_h % 2)

    pad_left = (out_w - (max_x - min_x + 1)) // 2
    pad_top = (out_h - (max_y - min_y + 1)) // 2
    crop_x0 = min_x - pad_left
    crop_y0 = min_y - pad_top

    for (_, dst), im in zip(layer_pairs, imgs):
        canvas = Image.new("RGBA", (out_w, out_h), (0, 0, 0, 0))
        canvas.paste(im, (-crop_x0, -crop_y0))
        dst.parent.mkdir(parents=True, exist_ok=True)
        canvas.save(dst)

    return crop_x0, crop_y0, out_w, out_h


def load_gray_seamless_pot(
    src_path: Path,
    size: int = 256,
    trim: int = 4,
    blur_radius: float = 0.0,
) -> np.ndarray:
    """Trim dark source edges, resample noise to POT, optionally smooth, and cross-fade border seam."""
    im = Image.open(src_path).convert("L")
    if im.width > trim * 2 + 8 and im.height > trim * 2 + 8:
        im = im.crop((trim, trim, im.width - trim, im.height - trim))
    im = im.resize((size, size), Image.Resampling.BICUBIC)
    if blur_radius > 0.0:
        im = im.filter(ImageFilter.GaussianBlur(radius=blur_radius))
    arr = np.array(im, dtype=np.float32) / 255.0
    # Shift by half period and blend smoothly near edges for guaranteed tileability
    shifted = np.roll(np.roll(arr, size // 2, axis=0), size // 2, axis=1)
    t = np.linspace(0.0, 1.0, size, dtype=np.float32)
    wx = np.sin(t * math.pi)
    wy = np.sin(t * math.pi)
    mask = np.outer(wy, wx)
    mask = np.clip((mask - 0.15) / 0.70, 0.0, 1.0)
    mask = mask * mask * (3.0 - 2.0 * mask)
    blended = arr * mask + shifted * (1.0 - mask)
    lo, hi = np.percentile(blended, 2), np.percentile(blended, 98)
    if hi - lo > 1e-4:
        blended = np.clip((blended - lo) / (hi - lo), 0.0, 1.0)
    return blended


def build_refit_condensed_layers(prefix: str) -> None:
    """Pre-render subtle default condensed-stance refit sprites from full-range grayscale combat masks."""
    glow_src = SHIPS_DIR / f"{prefix}_glow.png"
    crys_src = SHIPS_DIR / f"{prefix}_crystal.png"

    glow = np.array(Image.open(glow_src).convert("RGBA"), dtype=np.float32) / 255.0
    g_mask = glow[..., 3] * np.max(glow[..., :3], axis=-1)
    g_spine = np.power(np.clip(g_mask, 0.0, 1.0), 1.8)
    refit_glow = np.zeros_like(glow)
    refit_glow[..., :3] = (
        np.array([0.14, 0.50, 0.92], dtype=np.float32) * (1.0 - g_spine[..., None])
        + np.array([0.58, 0.92, 1.00], dtype=np.float32) * g_spine[..., None]
    )
    refit_glow[..., 3] = np.clip(g_mask * 0.62, 0.0, 0.72)
    Image.fromarray((np.clip(refit_glow, 0.0, 1.0) * 255.0).astype(np.uint8), mode="RGBA").save(
        SHIPS_DIR / f"{prefix}_glow_refit.png"
    )

    crys = np.array(Image.open(crys_src).convert("RGBA"), dtype=np.float32) / 255.0
    c_lum = np.max(crys[..., :3], axis=-1)
    refit_crys = np.zeros_like(crys)
    refit_crys[..., :3] = (
        np.array([0.32, 0.78, 0.96], dtype=np.float32) * (0.45 + 0.60 * c_lum[..., None])
        + np.array([0.82, 0.97, 1.00], dtype=np.float32) * (np.power(c_lum, 2.2) * 0.25)[..., None]
    )
    refit_crys[..., 3] = np.clip(crys[..., 3] * 0.88, 0.0, 0.92)
    Image.fromarray((np.clip(refit_crys, 0.0, 1.0) * 255.0).astype(np.uint8), mode="RGBA").save(
        SHIPS_DIR / f"{prefix}_crystal_refit.png"
    )


def build_pot_fx_assets() -> None:
    FX_OUT.mkdir(parents=True, exist_ok=True)

    # 1) 4-channel RGBA packed crystal plating noise (256x256 POT, seamless)
    # R = Hex lattice (noise_149), G = Voronoi ridge (noise_079), B = Ice cracks (noise_131), A = Facet growth mask (noise_045)
    r_hex = load_gray_seamless_pot(FX_SRC / "噪声贴图" / "noise_149.png", 256)
    g_vor = load_gray_seamless_pot(FX_SRC / "噪声贴图" / "noise_079.png", 256)
    b_crk = load_gray_seamless_pot(FX_SRC / "噪声贴图" / "noise_131.png", 256)
    a_fac = load_gray_seamless_pot(FX_SRC / "噪声贴图" / "noise_045.png", 256)
    pack = np.stack([r_hex, g_vor, b_crk, a_fac], axis=-1)
    Image.fromarray((np.clip(pack, 0.0, 1.0) * 255.0).astype(np.uint8), mode="RGBA").save(
        FX_OUT / "astd_crystal_plating_pack.png"
    )

    # 2) Silky low-frequency vein flow mist (256x256 POT, seamless): R/B=noise_066, G/A=noise_099
    silk_a = load_gray_seamless_pot(FX_SRC / "噪声贴图" / "noise_066.png", 256, trim=4, blur_radius=4.0)
    silk_b = load_gray_seamless_pot(FX_SRC / "噪声贴图" / "noise_099.png", 256, trim=4, blur_radius=4.0)
    flow_rgba = np.stack([silk_a, silk_b, silk_a, silk_b], axis=-1)
    Image.fromarray((np.clip(flow_rgba, 0.0, 1.0) * 255.0).astype(np.uint8), mode="RGBA").save(
        FX_OUT / "astd_crystal_vein_flow.png"
    )

    # 3) Star flash (128x128 POT, radial edge fade)
    def save_centered_pot(src: Path, dst: Path, size: int) -> None:
        im = Image.open(src).convert("RGBA")
        # Fit preserving aspect ratio into square POT
        scale = min((size - 8) / max(1, im.width), (size - 8) / max(1, im.height))
        nw = max(1, int(round(im.width * scale)))
        nh = max(1, int(round(im.height * scale)))
        im = im.resize((nw, nh), Image.Resampling.BICUBIC)
        canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        canvas.paste(im, ((size - nw) // 2, (size - nh) // 2))
        arr = np.array(canvas, dtype=np.float32) / 255.0
        # Ensure grayscale luminance drives alpha cleanly for additive sprites
        lum = np.max(arr[..., :3], axis=-1)
        alpha = arr[..., 3] * lum
        yy, xx = np.mgrid[0:size, 0:size]
        rr = np.sqrt(((xx + 0.5) / size * 2 - 1) ** 2 + ((yy + 0.5) / size * 2 - 1) ** 2)
        radial = np.clip((1.0 - rr) / 0.14, 0.0, 1.0)
        alpha = np.clip(alpha * radial, 0.0, 1.0)
        out = np.zeros_like(arr)
        out[..., :3] = 1.0
        out[..., 3] = alpha
        Image.fromarray((out * 255.0).astype(np.uint8), mode="RGBA").save(dst)

    save_centered_pot(FX_SRC / "闪光贴图" / "flash_098.png", FX_OUT / "astd_crystal_flash_star.png", 128)
    save_centered_pot(FX_SRC / "闪光贴图" / "flash_214.png", FX_OUT / "astd_crystal_flash_impact.png", 128)
    save_centered_pot(FX_SRC / "烟雾贴图" / "smoke_026.png", FX_OUT / "astd_crystal_shatter_ring.png", 256)

    # 4) Strip trail (512x64 POT, horizontal seamless)
    strip = Image.open(FX_SRC / "条带贴图" / "strip_001.png").convert("RGBA").resize((512, 64), Image.Resampling.BICUBIC)
    sarr = np.array(strip, dtype=np.float32) / 255.0
    lum = np.max(sarr[..., :3], axis=-1) * sarr[..., 3]
    # Seamless horizontal blend
    s_shift = np.roll(lum, 256, axis=1)
    wx = np.sin(np.linspace(0.0, math.pi, 512, dtype=np.float32))[None, :]
    wx = np.clip((wx - 0.15) / 0.70, 0.0, 1.0)
    wx = wx * wx * (3.0 - 2.0 * wx)
    lum = lum * wx + s_shift * (1.0 - wx)
    # Soft vertical edge fade
    wy = np.sin(np.linspace(0.0, math.pi, 64, dtype=np.float32))[:, None]
    wy = np.clip(wy / 0.25, 0.0, 1.0)
    lum = np.clip(lum * wy, 0.0, 1.0)
    sout = np.zeros((64, 512, 4), dtype=np.float32)
    sout[..., :3] = 1.0
    sout[..., 3] = lum
    Image.fromarray((sout * 255.0).astype(np.uint8), mode="RGBA").save(FX_OUT / "astd_crystal_trail_siphon.png")


def draw_crystal_icon(path: Path, shape: str, primary=(115, 228, 255), accent=(165, 115, 255)) -> None:
    size = 64  # Render 2x and downsample to 32x32 for crisp AA
    im = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    cx, cy = 32, 32

    # Dark crystalline backing plate
    hex_bg = [(cx + 28 * math.cos(math.radians(a)), cy + 28 * math.sin(math.radians(a))) for a in range(30, 390, 60)]
    d.polygon(hex_bg, fill=(14, 24, 38, 235), outline=(primary[0], primary[1], primary[2], 190))

    if shape == "celestial":
        # 6-point star prism
        outer = [(cx + 22 * math.cos(math.radians(a - 90)), cy + 22 * math.sin(math.radians(a - 90))) for a in range(0, 360, 60)]
        inner = [(cx + 9 * math.cos(math.radians(a - 60)), cy + 9 * math.sin(math.radians(a - 60))) for a in range(0, 360, 60)]
        pts = [p for pair in zip(outer, inner) for p in pair]
        d.polygon(pts, fill=(primary[0], primary[1], primary[2], 230), outline=(235, 250, 255, 255))
        d.ellipse((cx - 5, cy - 5, cx + 5, cy + 5), fill=(245, 252, 255, 255))
    elif shape == "plating":
        # Layered hexagonal armor plates
        for r, col in [(22, (60, 165, 230, 170)), (16, (115, 228, 255, 220)), (9, (225, 248, 255, 245))]:
            pts = [(cx + r * math.cos(math.radians(a - 90)), cy + r * math.sin(math.radians(a - 90))) for a in range(0, 360, 60)]
            d.polygon(pts, outline=col, width=3)
        d.polygon([(cx, cy - 13), (cx + 11, cy), (cx, cy + 13), (cx - 11, cy)], fill=(120, 230, 255, 190), outline=(240, 252, 255, 255))
    elif shape == "flux_network":
        # Six-phase ice node network
        nodes = [(cx + 18 * math.cos(math.radians(a - 90)), cy + 18 * math.sin(math.radians(a - 90))) for a in range(0, 360, 60)]
        for nx, ny in nodes:
            d.line((cx, cy, nx, ny), fill=(primary[0], primary[1], primary[2], 210), width=3)
            d.ellipse((nx - 4, ny - 4, nx + 4, ny + 4), fill=(220, 248, 255, 255))
        d.polygon([(cx, cy - 8), (cx + 7, cy), (cx, cy + 8), (cx - 7, cy)], fill=(accent[0], accent[1], accent[2], 240), outline=(245, 252, 255, 255))
    elif shape == "shard_field":
        # Orbiting shards around spear core
        d.polygon([(cx, cy - 12), (cx + 7, cy + 8), (cx, cy + 4), (cx - 7, cy + 8)], fill=(215, 245, 255, 245))
        for deg in range(0, 360, 45):
            rad = math.radians(deg)
            px, py = cx + 20 * math.cos(rad), cy + 20 * math.sin(rad)
            tx, ty = cx + 14 * math.cos(rad + 0.35), cy + 14 * math.sin(rad + 0.35)
            d.line((tx, ty, px, py), fill=(primary[0], primary[1], primary[2], 235), width=3)
    elif shape == "lattice_shift":
        # Dual-stance split crystal (left blue, right purple)
        left = [(cx - 1, cy - 22), (cx - 19, cy), (cx - 1, cy + 22)]
        right = [(cx + 1, cy - 22), (cx + 19, cy), (cx + 1, cy + 22)]
        d.polygon(left, fill=(70, 195, 255, 235), outline=(220, 248, 255, 255))
        d.polygon(right, fill=(165, 95, 255, 235), outline=(235, 215, 255, 255))
        d.line((cx, cy - 24, cx, cy + 24), fill=(255, 255, 255, 255), width=2)
    elif shape == "negentropy_gaze":
        # Eye/iris of frozen time
        d.arc((cx - 22, cy - 14, cx + 22, cy + 14), 195, 345, fill=(primary[0], primary[1], primary[2], 245), width=4)
        d.arc((cx - 22, cy - 14, cx + 22, cy + 14), 15, 165, fill=(accent[0], accent[1], accent[2], 245), width=4)
        d.ellipse((cx - 9, cy - 9, cx + 9, cy + 9), fill=(26, 14, 52, 255), outline=(200, 242, 255, 255), width=2)
        d.polygon([(cx, cy - 6), (cx + 3, cy), (cx, cy + 6), (cx - 3, cy)], fill=(235, 250, 255, 255))
    elif shape == "superconducting_vein":
        # Twin wing conduits converging into central oversized crystal cannon core
        d.polygon([(cx - 21, cy + 12), (cx - 10, cy - 16), (cx - 5, cy - 6), (cx - 12, cy + 16)], fill=(55, 155, 225, 210), outline=(primary[0], primary[1], primary[2], 240))
        d.polygon([(cx + 21, cy + 12), (cx + 10, cy - 16), (cx + 5, cy - 6), (cx + 12, cy + 16)], fill=(55, 155, 225, 210), outline=(primary[0], primary[1], primary[2], 240))
        d.line((cx - 16, cy + 10, cx - 4, cy - 2), fill=(215, 248, 255, 255), width=3)
        d.line((cx + 16, cy + 10, cx + 4, cy - 2), fill=(215, 248, 255, 255), width=3)
        d.polygon([(cx, cy - 23), (cx + 7, cy - 4), (cx + 4, cy + 19), (cx - 4, cy + 19), (cx - 7, cy - 4)], fill=(primary[0], primary[1], primary[2], 240), outline=(245, 252, 255, 255))
        d.line((cx, cy - 20, cx, cy + 14), fill=(255, 255, 255, 255), width=3)
    elif shape == "supercooling_suppression":
        # Anchored cryogenic lock-down reticle with inward cooling chevrons and frozen core
        for deg in (0, 60, 120, 180, 240, 300):
            rad = math.radians(deg - 90)
            ox, oy = cx + 23 * math.cos(rad), cy + 23 * math.sin(rad)
            ix, iy = cx + 13 * math.cos(rad), cy + 13 * math.sin(rad)
            d.line((ox, oy, ix, iy), fill=(primary[0], primary[1], primary[2], 245), width=3)
        ring = [(cx + 16 * math.cos(math.radians(a - 90)), cy + 16 * math.sin(math.radians(a - 90))) for a in range(0, 360, 60)]
        d.polygon(ring, outline=(accent[0], accent[1], accent[2], 230), width=3)
        core = [(cx, cy - 10), (cx + 8, cy), (cx, cy + 10), (cx - 8, cy)]
        d.polygon(core, fill=(175, 240, 255, 245), outline=(255, 255, 255, 255))
    elif shape == "total_reflection":
        # Faceted mirror crystal reflecting an incoming beam back at high energy
        mirror = [(cx - 4, cy - 20), (cx + 4, cy - 20), (cx + 10, cy), (cx + 4, cy + 20), (cx - 4, cy + 20), (cx - 10, cy)]
        d.polygon(mirror, fill=(45, 130, 200, 210), outline=(225, 250, 255, 255))
        d.line((cx - 23, cy - 12, cx - 7, cy), fill=(primary[0], primary[1], primary[2], 185), width=3)
        d.line((cx - 7, cy, cx - 23, cy + 14), fill=(240, 252, 255, 255), width=4)
        d.line((cx + 7, cy, cx + 22, cy - 13), fill=(accent[0], accent[1], accent[2], 245), width=4)
        d.polygon([(cx + 24, cy - 15), (cx + 16, cy - 15), (cx + 21, cy - 7)], fill=(235, 248, 255, 255))
    elif shape == "prism_refraction":
        # Central prism splitting one beam into three refractive portal beams
        prism = [(cx, cy - 16), (cx + 14, cy + 11), (cx - 14, cy + 11)]
        d.polygon(prism, fill=(55, 145, 215, 215), outline=(235, 252, 255, 255))
        d.line((cx - 23, cy + 2, cx - 6, cy + 2), fill=(245, 252, 255, 255), width=3)
        for ty, col in [(-14, (115, 228, 255, 255)), (2, (220, 248, 255, 255)), (17, (186, 128, 255, 255))]:
            d.line((cx + 6, cy + 2, cx + 23, cy + ty), fill=col, width=3)
            d.ellipse((cx + 20, cy + ty - 3, cx + 26, cy + ty + 3), fill=(245, 252, 255, 255))
    elif shape == "lattice_phase":
        # Split ghostly crystal silhouette symbolizing lattice fault phasing
        ghost = [(cx - 8, cy - 19), (cx + 1, cy), (cx - 8, cy + 19), (cx - 18, cy)]
        d.polygon(ghost, fill=(135, 95, 225, 155), outline=(195, 160, 255, 225))
        solid = [(cx + 7, cy - 19), (cx + 18, cy), (cx + 7, cy + 19), (cx - 3, cy)]
        d.polygon(solid, fill=(95, 215, 255, 235), outline=(240, 252, 255, 255))
        d.line((cx - 1, cy - 22, cx - 1, cy + 22), fill=(255, 255, 255, 235), width=2)

    path.parent.mkdir(parents=True, exist_ok=True)
    im.resize((32, 32), Image.Resampling.LANCZOS).save(path)


def inspect_hull_geometry(prefix: str) -> None:
    """Print tight non-transparent bbox and rough contour coordinates in Starsector ship space."""
    hull_path = SHIPS_DIR / f"{prefix}.png"
    im = Image.open(hull_path).convert("RGBA")
    arr = np.array(im)
    alpha = arr[..., 3] > 20
    ys, xs = np.where(alpha)
    w, h = im.size
    cx, cy = w / 2.0, h / 2.0
    # Starsector ship space: center=(w/2, h/2), +X = UP (forward), +Y = LEFT
    # Image space: x right, y down => shipX = (cy - imgY), shipY = (cx - imgX)
    print(f"Hull {hull_path.name}: size={w}x{h}, img_bbox=({xs.min()},{ys.min()})..({xs.max()},{ys.max()})")
    print(f"  shipX (nose +X) range: [{cy - ys.max():.1f}, {cy - ys.min():.1f}]")
    print(f"  shipY (left +Y) range: [{cx - xs.max():.1f}, {cx - xs.min():.1f}]")
    crys = np.array(Image.open(SHIPS_DIR / f"{prefix}_crystal.png").convert("RGBA"))
    cmask = crys[..., 3] > 60
    visited = np.zeros_like(cmask, dtype=bool)
    clusters = []
    for y in range(h):
        for x in range(w):
            if cmask[y, x] and not visited[y, x]:
                stack = [(x, y)]
                visited[y, x] = True
                pts = []
                while stack:
                    cx0, cy0 = stack.pop()
                    pts.append((cx0, cy0))
                    for dx, dy in ((1,0),(-1,0),(0,1),(0,-1)):
                        nx0, ny0 = cx0 + dx, cy0 + dy
                        if 0 <= nx0 < w and 0 <= ny0 < h and cmask[ny0, nx0] and not visited[ny0, nx0]:
                            visited[ny0, nx0] = True
                            stack.append((nx0, ny0))
                if len(pts) >= 20:
                    mx = sum(p[0] for p in pts) / len(pts)
                    my = sum(p[1] for p in pts) / len(pts)
                    clusters.append((len(pts), round(cy - my, 1), round(cx - mx, 1), round(mx, 1), round(my, 1)))
    print("  crystal tip clusters (px_count, shipX, shipY, imgX, imgY):")
    for cl in sorted(clusters, key=lambda t: -t[2]):
        print("   ", cl)


def process_ship_layers(raw_prefix: str, hull_id: str) -> None:
    raw_pairs = [
        (SHIPS_DIR / f"{raw_prefix}.png", SHIPS_DIR / f"{hull_id}.png"),
        (SHIPS_DIR / f"{raw_prefix}光效.png", SHIPS_DIR / f"{hull_id}_glow.png"),
        (SHIPS_DIR / f"{raw_prefix}水晶.png", SHIPS_DIR / f"{hull_id}_crystal.png"),
    ]
    if all(src.exists() for src, _ in raw_pairs):
        crop_x0, crop_y0, out_w, out_h = crop_ship_layers_tight(raw_pairs, margin=2)
        print(f"Cropped {hull_id} layers: origin=({crop_x0},{crop_y0}), size={out_w}x{out_h}")
    if (SHIPS_DIR / f"{hull_id}.png").exists():
        build_refit_condensed_layers(hull_id)
        inspect_hull_geometry(hull_id)


def main() -> None:
    process_ship_layers("棱刺", "astd_hy_101")
    process_ship_layers("孪晶", "astd_hy_102")
    process_ship_layers("折镜", "astd_hy_103")
    if FX_SRC.exists():
        build_pot_fx_assets()
    draw_crystal_icon(HULLMOD_ICONS_OUT / "astd_hy_celestial_crystal.png", "celestial")
    draw_crystal_icon(HULLMOD_ICONS_OUT / "astd_hy_hetero_plating.png", "plating")
    draw_crystal_icon(HULLMOD_ICONS_OUT / "astd_hy_hex_flux_network.png", "flux_network")
    draw_crystal_icon(HULLMOD_ICONS_OUT / "astd_hy_shard_field.png", "shard_field")
    draw_crystal_icon(HULLMOD_ICONS_OUT / "astd_hy_superconducting_vein.png", "superconducting_vein")
    draw_crystal_icon(HULLMOD_ICONS_OUT / "astd_hy_total_reflection.png", "total_reflection")
    draw_crystal_icon(SYSTEM_ICONS_OUT / "astd_hy_lattice_shift.png", "lattice_shift")
    draw_crystal_icon(SYSTEM_ICONS_OUT / "astd_hy_negentropy_gaze.png", "negentropy_gaze")
    draw_crystal_icon(SYSTEM_ICONS_OUT / "astd_hy_supercooling_suppression.png", "supercooling_suppression")
    draw_crystal_icon(SYSTEM_ICONS_OUT / "astd_hy_prism_refraction.png", "prism_refraction")
    draw_crystal_icon(SYSTEM_ICONS_OUT / "astd_hy_lattice_phase.png", "lattice_phase")
    print("ALL CRYSTAL SHIP ASSETS GENERATED SUCCESSFULLY.")


if __name__ == "__main__":
    main()
