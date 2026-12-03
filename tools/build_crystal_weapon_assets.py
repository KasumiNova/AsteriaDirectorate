#!/usr/bin/env python3
"""生成寒曜晶群 4 张 POT 共享特效贴图与全系武器规范占位图。"""

from __future__ import annotations

import math
from pathlib import Path
from PIL import Image, ImageDraw

REPO_ROOT = Path(__file__).resolve().parent.parent
FX_DIR = REPO_ROOT / "contents" / "graphics" / "fx"
WEAPONS_DIR = REPO_ROOT / "contents" / "graphics" / "weapons"
MISSILES_DIR = REPO_ROOT / "contents" / "graphics" / "missiles"


def clamp01(v: float) -> float:
    return 0.0 if v < 0.0 else (1.0 if v > 1.0 else v)


def smoothstep(e0: float, e1: float, x: float) -> float:
    t = clamp01((x - e0) / max(e1 - e0, 1e-6))
    return t * t * (3.0 - 2.0 * t)


def build_trail_crystal_facet() -> Image.Image:
    """256x64 POT，X 向无缝平铺的晶格折射拖尾。"""
    w, h = 256, 64
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    px = img.load()
    two_pi = 2.0 * math.pi
    for y in range(h):
        ny = (y + 0.5) / h * 2.0 - 1.0
        ay = abs(ny)
        edge_fade = 1.0 - smoothstep(0.68, 0.98, ay)
        core_ridge = math.exp(-((ay / 0.16) ** 2.0))
        sub_rail = math.exp(-(((ay - 0.44) / 0.11) ** 2.0)) * 0.58
        for x in range(w):
            u = x / w
            # 周期性多频三角折面波，保证 X 方向严格无缝循环
            w1 = abs(math.sin(two_pi * (u * 3.0 + ny * 0.45)))
            w2 = abs(math.sin(two_pi * (u * 6.0 - ny * 0.75 + 0.18)))
            w3 = 0.5 + 0.5 * math.cos(two_pi * (u * 12.0 + ay * 1.2))
            facet = (w1 ** 1.6) * 0.55 + (w2 ** 2.2) * 0.35 + (w3 ** 3.0) * 0.25
            sharp = smoothstep(0.35, 0.92, facet)
            alpha = edge_fade * (core_ridge * (0.72 + 0.28 * sharp) + sub_rail * (0.45 + 0.55 * sharp) + (1.0 - ay) * 0.28 * sharp)
            alpha = clamp01(alpha)
            lum = int(round(230 + 25 * clamp01(core_ridge + sharp * 0.5)))
            px[x, y] = (lum, min(255, lum + 4), 255, int(round(alpha * 255)))
    return img


def build_trail_frost_mist() -> Image.Image:
    """256x64 POT，X 向无缝平铺的颗粒感低温冷雾带。"""
    w, h = 256, 64
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    px = img.load()
    two_pi = 2.0 * math.pi
    for y in range(h):
        ny = (y + 0.5) / h * 2.0 - 1.0
        ay = abs(ny)
        envelope = math.exp(-((ay / 0.58) ** 2.4)) * (1.0 - smoothstep(0.75, 1.0, ay))
        for x in range(w):
            u = x / w
            n1 = 0.5 + 0.5 * math.sin(two_pi * (u * 2.0 + math.sin(ny * 2.1) * 0.25))
            n2 = 0.5 + 0.5 * math.cos(two_pi * (u * 5.0 - ny * 0.8 + 0.31))
            n3 = 0.5 + 0.5 * math.sin(two_pi * (u * 11.0 + ny * 1.9 + 0.7))
            n4 = 0.5 + 0.5 * math.cos(two_pi * (u * 19.0 - ny * 3.1 + 0.13))
            cloud = 0.38 * n1 + 0.30 * n2 + 0.20 * n3 + 0.12 * n4
            grain = smoothstep(0.28, 0.88, cloud)
            alpha = clamp01(envelope * (0.30 + 0.70 * grain) * 0.85)
            lum = int(round(225 + 30 * grain))
            px[x, y] = (lum, min(255, lum + 5), 255, int(round(alpha * 255)))
    return img


def build_shard_hex_crystal() -> Image.Image:
    """64x64 POT，标准纯色正六边形精灵（纯白 RGB + 平滑抗锯齿 Alpha，便于运行时精确染色）。"""
    size = 64
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    px = img.load()
    cx, cy = size * 0.5, size * 0.5
    # 正六边形内切圆半径（顶点外接圆约 28.3px，四周留抗锯齿安全边距）
    apothem = 24.5
    aa_px = 1.25
    for y in range(size):
        dy = abs(y + 0.5 - cy)
        for x in range(size):
            dx = abs(x + 0.5 - cx)
            hex_d = max(dy, dx * 0.8660254037844386 + dy * 0.5)
            alpha = 1.0 - smoothstep(apothem - aa_px, apothem + aa_px, hex_d)
            if alpha <= 0.001:
                continue
            px[x, y] = (255, 255, 255, int(round(clamp01(alpha) * 255)))
    return img


def build_bolt_crystal_spear() -> Image.Image:
    """128x32 POT，尖端朝右 (+u) 的多面体单晶长矛弹头。"""
    w, h = 128, 32
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    px = img.load()
    for y in range(h):
        ny = (y + 0.5) / h * 2.0 - 1.0
        ay = abs(ny)
        for x in range(w):
            u = (x + 0.5) / w  # 0=尾, 1=尖端
            # 棱形矛头包络：在 u=0.78 处最宽，向右尖锐收拢至 u=0.98，向左平缓收窄至尾端
            if u >= 0.78:
                half_w = max(0.0, (0.98 - u) / 0.20) * 0.88
            else:
                half_w = (0.14 + 0.74 * ((u / 0.78) ** 0.85))
            if half_w <= 1e-4:
                continue
            d = ay / half_w
            if d > 1.25:
                continue
            shell = 1.0 - smoothstep(0.72, 1.15, d)
            tail_ramp = smoothstep(0.02, 0.58, u)
            core = math.exp(-((d / 0.34) ** 2.0)) * smoothstep(0.18, 0.88, u)
            edge_glint = smoothstep(0.58, 0.84, d) * (1.0 - smoothstep(0.84, 1.08, d)) * smoothstep(0.45, 0.92, u)
            # 六方刻面横棱
            cross_facet = math.exp(-(((u - 0.78) / 0.045) ** 2.0)) * (1.0 - smoothstep(0.65, 1.0, d)) * 0.55
            alpha = clamp01(shell * tail_ramp * (0.65 + 0.35 * core) + edge_glint * 0.45 + cross_facet * 0.4)
            bright = clamp01(0.62 + 0.38 * core + 0.30 * edge_glint + 0.25 * cross_facet)
            r = int(round(clamp01(0.78 + 0.22 * bright) * 255))
            g = int(round(clamp01(0.92 + 0.08 * bright) * 255))
            b = 255
            px[x, y] = (r, g, b, int(round(alpha * 255)))
    return img


def draw_crystal_placeholder(
    width: int,
    height: int,
    palette: str,
    shape: str,
) -> tuple[Image.Image, Image.Image]:
    """生成规范偶数像素、炮口朝上、底部裁齐的寒曜闭合晶簇占位底图与发光层。"""
    base = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    glow = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    db = ImageDraw.Draw(base)
    dg = ImageDraw.Draw(glow)

    dark_rock = (34, 46, 66, 255)
    mid_rock = (58, 82, 108, 255)
    edge_hi = (158, 212, 236, 255)
    if palette == "chill":
        core_dim = (72, 165, 200, 235)
        glow_mid = (115, 228, 255, 215)
        glow_hot = (232, 249, 255, 255)
    else:
        core_dim = (108, 76, 185, 235)
        glow_mid = (155, 115, 255, 220)
        glow_hot = (205, 240, 255, 255)

    cx = width / 2.0
    w, h = float(width), float(height)

    if shape == "needle":
        outer = [(cx, 1), (w - 3, h * 0.56), (w - 4, h - 1), (4, h - 1), (3, h * 0.56)]
        inner = [(cx, 3), (cx + w * 0.22, h * 0.58), (cx, h - 4), (cx - w * 0.22, h * 0.58)]
        core = [(cx, 2), (cx + w * 0.13, h * 0.48), (cx, h * 0.72), (cx - w * 0.13, h * 0.48)]
    elif shape == "channel":
        outer = [(w * 0.24, 3), (w * 0.76, 3), (w - 2, h * 0.45), (w - 3, h - 1), (3, h - 1), (2, h * 0.45)]
        inner = [(w * 0.34, 6), (w * 0.66, 6), (w - 5, h * 0.55), (w - 6, h - 3), (6, h - 3), (5, h * 0.55)]
        core = [(cx, 2), (cx + w * 0.15, h * 0.25), (cx + w * 0.12, h * 0.78), (cx - w * 0.12, h * 0.78), (cx - w * 0.15, h * 0.25)]
    elif shape == "blade":
        outer = [(w * 0.14, 4), (w * 0.86, 4), (w - 2, h * 0.42), (w - 5, h - 1), (5, h - 1), (2, h * 0.42)]
        inner = [(w * 0.22, 7), (w * 0.78, 7), (w - 6, h * 0.52), (w - 8, h - 4), (8, h - 4), (6, h * 0.52)]
        core = [(w * 0.18, 3), (w * 0.82, 3), (w * 0.74, h * 0.26), (w * 0.26, h * 0.26)]
    elif shape == "cradle":
        outer = [(w * 0.18, 2), (w * 0.82, 2), (w - 2, h * 0.38), (w - 4, h - 1), (4, h - 1), (2, h * 0.38)]
        inner = [(w * 0.30, 6), (w * 0.70, 6), (w * 0.76, h - 4), (w * 0.24, h - 4)]
        core = [(cx - w * 0.16, 6), (cx + w * 0.16, 6), (cx + w * 0.18, h * 0.74), (cx - w * 0.18, h * 0.74)]
    elif shape == "jaw":
        outer = [(w * 0.16, 2), (w * 0.38, h * 0.24), (w * 0.62, h * 0.24), (w * 0.84, 2), (w - 2, h * 0.46), (w - 4, h - 1), (4, h - 1), (2, h * 0.46)]
        inner = [(w * 0.26, h * 0.26), (w * 0.74, h * 0.26), (w - 6, h * 0.64), (w - 8, h - 3), (8, h - 3), (6, h * 0.64)]
        core = [(cx, h * 0.16), (cx + w * 0.20, h * 0.44), (cx, h * 0.72), (cx - w * 0.20, h * 0.44)]
    elif shape == "orb":
        outer = [(w * 0.22, 3), (w * 0.78, 3), (w - 2, h * 0.36), (w - 2, h * 0.82), (w * 0.82, h - 1), (w * 0.18, h - 1), (2, h * 0.82), (2, h * 0.36)]
        inner = [(w * 0.30, 8), (w * 0.70, 8), (w - 7, h * 0.44), (w - 8, h - 5), (8, h - 5), (7, h * 0.44)]
        core = [(cx, h * 0.18), (cx + w * 0.22, h * 0.36), (cx + w * 0.16, h * 0.60), (cx - w * 0.16, h * 0.60), (cx - w * 0.22, h * 0.36)]
    elif shape == "lance":
        outer = [(cx, 1), (w * 0.78, h * 0.22), (w - 2, h * 0.56), (w - 4, h - 1), (4, h - 1), (2, h * 0.56), (w * 0.22, h * 0.22)]
        inner = [(cx, 6), (w * 0.68, h * 0.30), (w - 7, h * 0.65), (w - 8, h - 4), (8, h - 4), (7, h * 0.65), (w * 0.32, h * 0.30)]
        core = [(cx, 1), (cx + w * 0.12, h * 0.24), (cx + w * 0.08, h * 0.84), (cx - w * 0.08, h * 0.84), (cx - w * 0.12, h * 0.24)]
    else:  # ring / collapse
        outer = [(w * 0.28, 2), (w * 0.72, 2), (w - 2, h * 0.32), (w - 2, h * 0.72), (w * 0.72, h - 1), (w * 0.28, h - 1), (2, h * 0.72), (2, h * 0.32)]
        inner = [(w * 0.34, 8), (w * 0.66, 8), (w - 7, h * 0.36), (w - 7, h * 0.68), (w * 0.66, h - 6), (w * 0.34, h - 6), (7, h * 0.68), (7, h * 0.36)]
        core = [(cx, h * 0.22), (cx + w * 0.24, h * 0.42), (cx, h * 0.68), (cx - w * 0.24, h * 0.42)]

    db.polygon(outer, fill=dark_rock, outline=edge_hi)
    db.polygon(inner, fill=mid_rock, outline=edge_hi)
    db.polygon(core, fill=core_dim)

    dg.polygon(core, fill=glow_mid)
    # 中心热核线条
    dg.line([(cx, max(2.0, h * 0.12)), (cx, h * 0.74)], fill=glow_hot, width=max(2, int(round(w * 0.08))))
    if shape == "ring":
        # 深渊黑心反差
        r_void = max(3, int(round(min(w, h) * 0.14)))
        cy_void = int(round(h * 0.44))
        db.ellipse([cx - r_void, cy_void - r_void, cx + r_void, cy_void + r_void], fill=(18, 10, 32, 255), outline=glow_mid)
        dg.ellipse([cx - r_void - 2, cy_void - r_void - 2, cx + r_void + 2, cy_void + r_void + 2], outline=glow_hot, width=2)

    return base, glow


def draw_missile_placeholder(width: int, height: int, palette: str) -> tuple[Image.Image, Image.Image]:
    """生成弹头朝上的晶体导弹占位底图与发光层。"""
    base = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    glow = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    db = ImageDraw.Draw(base)
    dg = ImageDraw.Draw(glow)

    cx = width / 2.0
    w, h = float(width), float(height)
    dark_rock = (32, 44, 64, 255)
    edge_hi = (165, 220, 240, 255)
    if palette == "chill":
        core_dim = (90, 195, 230, 245)
        glow_mid = (115, 228, 255, 225)
        glow_hot = (232, 249, 255, 255)
    else:
        core_dim = (118, 82, 200, 245)
        glow_mid = (155, 115, 255, 225)
        glow_hot = (205, 240, 255, 255)

    body = [(cx, 1), (w - 2, h * 0.28), (w - 3, h * 0.76), (cx + 2, h - 1), (cx - 2, h - 1), (3, h * 0.76), (2, h * 0.28)]
    core = [(cx, 3), (cx + w * 0.22, h * 0.30), (cx + w * 0.14, h * 0.74), (cx - w * 0.14, h * 0.74), (cx - w * 0.22, h * 0.30)]
    db.polygon(body, fill=dark_rock, outline=edge_hi)
    db.polygon(core, fill=core_dim)
    dg.polygon(core, fill=glow_mid)
    dg.line([(cx, 3), (cx, h * 0.78)], fill=glow_hot, width=2)
    return base, glow


def main() -> None:
    FX_DIR.mkdir(parents=True, exist_ok=True)
    WEAPONS_DIR.mkdir(parents=True, exist_ok=True)
    MISSILES_DIR.mkdir(parents=True, exist_ok=True)

    fx_outputs = {
        "astd_trails_crystal_facet.png": build_trail_crystal_facet(),
        "astd_trails_frost_mist.png": build_trail_frost_mist(),
        "astd_shard_hex_crystal.png": build_shard_hex_crystal(),
        "astd_bolt_crystal_spear.png": build_bolt_crystal_spear(),
    }
    for name, img in fx_outputs.items():
        path = FX_DIR / name
        img.save(path)
        print(f"FX: {path.relative_to(REPO_ROOT)} ({img.size[0]}x{img.size[1]})")

    weapon_specs = [
        ("astd_hy_cold_ray", (26, 30), None, "chill", "needle"),
        ("astd_hy_ice_spike", (28, 34), None, "entropy", "channel"),
        ("astd_hy_glacial_cutter", (38, 44), None, "chill", "blade"),
        ("astd_hy_permafrost_dem", (40, 42), None, "chill", "cradle"),
        ("astd_hy_shard_torrent", (40, 44), None, "chill", "jaw"),
        ("astd_hy_negentropy_blast", (54, 64), (50, 58), "entropy", "orb"),
        ("astd_hy_rift_ice_lance", (52, 74), (50, 60), "chill", "lance"),
        ("astd_hy_eternal_collapse", (52, 66), (48, 58), "entropy", "ring"),
    ]
    for wid, turret_sz, hp_sz, palette, shape in weapon_specs:
        base, glow = draw_crystal_placeholder(turret_sz[0], turret_sz[1], palette, shape)
        base.save(WEAPONS_DIR / f"{wid}_base.png")
        glow.save(WEAPONS_DIR / f"{wid}_glow.png")
        print(f"WPN: {wid} turret {turret_sz[0]}x{turret_sz[1]}")
        if hp_sz is not None:
            hp_base, hp_glow = draw_crystal_placeholder(hp_sz[0], hp_sz[1], palette, shape)
            hp_base.save(WEAPONS_DIR / f"{wid}_hp.png")
            hp_glow.save(WEAPONS_DIR / f"{wid}_hp_glow.png")
            print(f"WPN: {wid} hp {hp_sz[0]}x{hp_sz[1]}")

    dem_msl, dem_glow = draw_missile_placeholder(16, 30, "chill")
    dem_msl.save(MISSILES_DIR / "astd_hy_permafrost_dem_msl.png")
    dem_glow.save(MISSILES_DIR / "astd_hy_permafrost_dem_msl_glow.png")
    print("MSL: astd_hy_permafrost_dem_msl (16x30)")

    torp_msl, _ = draw_missile_placeholder(16, 32, "entropy")
    torp_msl.save(MISSILES_DIR / "astd_hy_entropy_torpedo.png")
    print("MSL: astd_hy_entropy_torpedo (16x32)")


if __name__ == "__main__":
    main()
