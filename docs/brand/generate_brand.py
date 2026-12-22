"""Agent Squad 品牌资源生成脚本

职责：用统一的纯数学闭合矢量曲线生成渐变蓝「Sq」品牌图标，确保从 16px favicon 到任意倍率放大都锐利无锯齿。
输出目录：web/workbench/public/brand
用法：python3 docs/brand/generate_brand.py
"""

import math
from pathlib import Path

OUTPUT_DIR = Path(__file__).resolve().parents[1].parent / "web" / "workbench" / "public" / "brand"

# 与前端 design-system.css (--ds-primary: #2f4bff / --ds-text: #101828) 对齐的色板
WORD_INK = "#101828"

# 字标 Squad 的字形路径与相对字距（字号单位）
WORD_GLYPHS = [
    (0.0, "M663 -24C1016 -24 1237 152 1237 430C1237 649 1098 778 789 847L638 882C444 927 367 983 367 1083C367 1205 484 1290 649 1290C823 1290 937 1195 948 1038H1199C1190 1334 983 1514 650 1514C321 1514 102 1336 102 1070C102 861 239 730 537 662L697 626C896 580 974 519 974 414C974 283 851 199 665 199C458 199 334 306 332 486H73C73 167 294 -24 663 -24Z"),
    (1292.0, "M1090 -418V1056H842V909H838C773 1021 655 1077 518 1077C247 1077 63 854 63 529C63 200 244 -21 520 -21C658 -21 769 39 835 159H838V-418ZM579 190C423 190 318 310 318 529C318 747 423 868 579 868C744 868 852 734 852 529C852 323 744 190 579 190Z"),
    (2476.0, "M488 -21C634 -21 741 43 813 162V0H1061V1056H808V459C808 279 710 200 577 200C442 200 364 281 364 436V1056H112V396C112 125 267 -21 488 -21Z"),
    (3631.0, "M434 -17C606 -17 695 55 745 149H749V0H997V720C997 940 834 1077 559 1077C283 1077 111 938 99 728H342C349 817 431 881 554 881C675 881 747 817 747 727V719C747 647 680 644 484 622C266 599 69 540 69 300C69 89 224 -17 434 -17ZM496 170C386 170 315 219 315 302C315 398 407 437 515 453C619 469 717 485 748 505V391C748 268 661 170 496 170Z"),
    (4721.0, "M520 -21C658 -21 774 39 840 161H842V0H1090V1490H838V906H836C768 1022 655 1077 518 1077C247 1077 63 854 63 529C63 200 244 -21 520 -21ZM579 190C423 190 318 310 318 529C318 747 423 868 579 868C744 868 852 734 852 529C852 323 744 190 579 190Z"),
]


def _sample_cubic(p0, p1, p2, p3, n=120):
    pts = []
    for i in range(n):
        t = i / (n - 1)
        mt = 1.0 - t
        x = (mt**3) * p0[0] + 3 * (mt**2) * t * p1[0] + 3 * mt * (t**2) * p2[0] + (t**3) * p3[0]
        y = (mt**3) * p0[1] + 3 * (mt**2) * t * p1[1] + 3 * mt * (t**2) * p2[1] + (t**3) * p3[1]
        pts.append((x, y))
    return pts


def _sample_arc(cx, cy, rx, ry, a0_deg, a1_deg, n=160):
    pts = []
    for i in range(n):
        t = i / (n - 1)
        a = math.radians(a0_deg + (a1_deg - a0_deg) * t)
        pts.append((cx + rx * math.cos(a), cy + ry * math.sin(a)))
    return pts


def _sample_line(p0, p1, n=32):
    pts = []
    for i in range(n):
        t = i / (n - 1)
        pts.append((p0[0] + (p1[0] - p0[0]) * t, p0[1] + (p1[1] - p0[1]) * t))
    return pts


def _dedup_polyline(segments):
    raw = list(segments[0])
    for seg in segments[1:]:
        raw.extend(seg[1:])
    pts = [raw[0]]
    for p in raw[1:]:
        if math.hypot(p[0] - pts[-1][0], p[1] - pts[-1][1]) > 1e-4:
            pts.append(p)
    return pts


def _ribbon_outline(pts, half_w, cap_start="round", cap_end="round", n_cap=40):
    """将中心曲线扩展为等宽平滑闭合轮廓路径"""
    n = len(pts)
    normals = []
    for i in range(n):
        if i == 0:
            dx, dy = pts[1][0] - pts[0][0], pts[1][1] - pts[0][1]
        elif i == n - 1:
            dx, dy = pts[-1][0] - pts[-2][0], pts[-1][1] - pts[-2][1]
        else:
            dx, dy = pts[i + 1][0] - pts[i - 1][0], pts[i + 1][1] - pts[i - 1][1]
        length = math.hypot(dx, dy) or 1.0
        tx, ty = dx / length, dy / length
        normals.append((-ty, tx))

    left = [(pts[i][0] + half_w * normals[i][0], pts[i][1] + half_w * normals[i][1]) for i in range(n)]
    right = [(pts[i][0] - half_w * normals[i][0], pts[i][1] - half_w * normals[i][1]) for i in range(n)]

    outline = list(left)
    if cap_end == "round":
        px, py = pts[-1]
        ang0 = math.atan2(normals[-1][1], normals[-1][0])
        for i in range(1, n_cap - 1):
            a = ang0 - math.pi * (i / (n_cap - 1))
            outline.append((px + half_w * math.cos(a), py + half_w * math.sin(a)))

    outline.extend(reversed(right))

    if cap_start == "round":
        px, py = pts[0]
        ang0 = math.atan2(-normals[0][1], -normals[0][0])
        for i in range(1, n_cap - 1):
            a = ang0 - math.pi * (i / (n_cap - 1))
            outline.append((px + half_w * math.cos(a), py + half_w * math.sin(a)))

    return outline


def _pts_to_path(pts):
    parts = [f"M {pts[0][0]:.2f} {pts[0][1]:.2f}"]
    for x, y in pts[1:]:
        parts.append(f"L {x:.2f} {y:.2f}")
    parts.append("Z")
    return " ".join(parts)


def _sq_geometry():
    """构建光学居中于 512x512 的 Sq 无限穿插丝带闭合矢量路径"""
    hw = 17.0
    dx, dy = 2.5, 3.5

    # 1. 后层 S 上半弧及斜向穿插段
    s_upper = _sample_arc(189.0 + dx, 211.0 + dy, 38.0, 33.5, -12.0, -228.0, n=160)
    p_end = s_upper[-1]
    a_rad = math.radians(-228.0)
    tx, ty = 38.0 * math.sin(a_rad), -33.5 * math.cos(a_rad)
    t_len = math.hypot(tx, ty)
    tx, ty = tx / t_len, ty / t_len
    s_diag = _sample_cubic(
        p_end,
        (p_end[0] + tx * 26.0, p_end[1] + ty * 26.0),
        (232.0 + dx, 256.0 + dy),
        (247.0 + dx, 286.0 + dy),
        n=120,
    )
    s_back_d = _pts_to_path(_ribbon_outline(_dedup_polyline([s_upper, s_diag]), hw, "round", "butt"))

    # 2. 后层 q 下半圆弧（起始角 208° 完全藏于前景过桥之后，确保内环圆润无缺口）
    q_cx, q_cy, q_r = 310.0 + dx, 256.5 + dy, 47.5
    q_back_d = _pts_to_path(_ribbon_outline(_sample_arc(q_cx, q_cy, q_r, q_r, 208.0, 0.0, n=160), hw, "butt", "butt"))

    # 3. 前层连续丝带：S 底部 -> 过桥上升 -> q 顶部圆弧 -> 右侧竖干
    q_join_deg = -152.0
    q_join_rad = math.radians(q_join_deg)
    q_join_pt = (q_cx + q_r * math.cos(q_join_rad), q_cy + q_r * math.sin(q_join_rad))
    q_tx, q_ty = -math.sin(q_join_rad), math.cos(q_join_rad)

    s_bot_1 = _sample_cubic(
        (148.5 + dx, 291.5 + dy),
        (153.0 + dx, 316.0 + dy),
        (173.0 + dx, 327.5 + dy),
        (196.5 + dx, 327.5 + dy),
        n=100,
    )
    s_bot_2 = _sample_cubic(
        (196.5 + dx, 327.5 + dy),
        (224.0 + dx, 327.5 + dy),
        (q_join_pt[0] - q_tx * 44.0, q_join_pt[1] - q_ty * 44.0),
        q_join_pt,
        n=140,
    )
    q_top_arc = _sample_arc(q_cx, q_cy, q_r, q_r, q_join_deg, 0.0, n=160)
    q_stem_line = _sample_line((q_cx + q_r, q_cy), (q_cx + q_r, 328.0 + dy), n=32)
    fg_d = _pts_to_path(_ribbon_outline(_dedup_polyline([s_bot_1, s_bot_2, q_top_arc, q_stem_line]), hw, "round", "butt"))

    # 4. q 竖干底部圆角收尾（与 S 底部基线 y=348 对齐）
    sx_l = q_cx + q_r - hw
    sx_r = q_cx + q_r + hw
    sy_top = 316.0 + dy
    sy_bot = 344.5 + dy
    stem_bottom_d = (
        f"M {sx_l:.2f} {sy_top:.2f} "
        f"L {sx_r:.2f} {sy_top:.2f} "
        f"L {sx_r:.2f} {sy_bot - 5.0:.2f} "
        f"Q {sx_r:.2f} {sy_bot:.2f} {sx_r - 5.0:.2f} {sy_bot:.2f} "
        f"L {sx_l + 17.0:.2f} {sy_bot:.2f} "
        f"Q {sx_l:.2f} {sy_bot:.2f} {sx_l:.2f} {sy_bot - 17.0:.2f} Z"
    )
    return s_back_d, q_back_d, fg_d, stem_bottom_d, dx, dy


def sq_defs(dx: float, dy: float, include_tile: bool = False) -> str:
    tile_defs = ""
    if include_tile:
        tile_defs = (
            '<linearGradient id="sq-tile-bg" x1="0.15" y1="0" x2="0.85" y2="1">'
            '<stop offset="0%" stop-color="#FFFFFF"/>'
            '<stop offset="68%" stop-color="#FAFBFD"/>'
            '<stop offset="100%" stop-color="#F1F4FA"/>'
            '</linearGradient>'
            '<linearGradient id="sq-tile-rim" x1="0" y1="0" x2="0" y2="1">'
            '<stop offset="0%" stop-color="#E4E9F2"/>'
            '<stop offset="50%" stop-color="#D5DCE8"/>'
            '<stop offset="100%" stop-color="#C6D0E0"/>'
            '</linearGradient>'
        )
    return (
        f"<defs>{tile_defs}"
        f'<linearGradient id="sq-grad-main" x1="{132 + dx}" y1="{160 + dy}" x2="{375 + dx}" y2="{345 + dy}" gradientUnits="userSpaceOnUse">'
        '<stop offset="0%" stop-color="#6180FF"/>'
        '<stop offset="35%" stop-color="#4463FF"/>'
        '<stop offset="68%" stop-color="#2E4CFF"/>'
        '<stop offset="100%" stop-color="#1D33C2"/>'
        "</linearGradient>"
        f'<linearGradient id="sq-grad-s-back" x1="{135 + dx}" y1="{165 + dy}" x2="{255 + dx}" y2="{290 + dy}" gradientUnits="userSpaceOnUse">'
        '<stop offset="0%" stop-color="#6180FF"/>'
        '<stop offset="62%" stop-color="#4968FF"/>'
        '<stop offset="100%" stop-color="#2C47EB"/>'
        "</linearGradient>"
        f'<linearGradient id="sq-grad-q-back" x1="{262 + dx}" y1="{260 + dy}" x2="{358 + dx}" y2="{305 + dy}" gradientUnits="userSpaceOnUse">'
        '<stop offset="0%" stop-color="#2742E3"/>'
        '<stop offset="50%" stop-color="#3555FF"/>'
        '<stop offset="100%" stop-color="#223AD1"/>'
        "</linearGradient>"
        f'<linearGradient id="sq-sh1" x1="{206 + dx}" y1="{255 + dy}" x2="{246 + dx}" y2="{275 + dy}" gradientUnits="userSpaceOnUse">'
        '<stop offset="0%" stop-color="#0B1666" stop-opacity="0"/>'
        '<stop offset="55%" stop-color="#0B1666" stop-opacity="0.18"/>'
        '<stop offset="100%" stop-color="#081154" stop-opacity="0.48"/>'
        "</linearGradient>"
        f'<linearGradient id="sq-sh2" x1="{266 + dx}" y1="{265 + dy}" x2="{304 + dx}" y2="{294 + dy}" gradientUnits="userSpaceOnUse">'
        '<stop offset="0%" stop-color="#081154" stop-opacity="0.52"/>'
        '<stop offset="45%" stop-color="#0B1666" stop-opacity="0.18"/>'
        '<stop offset="100%" stop-color="#0B1666" stop-opacity="0"/>'
        "</linearGradient>"
        f'<linearGradient id="sq-sh3" x1="{342 + dx}" y1="{282 + dy}" x2="{314 + dx}" y2="{296 + dy}" gradientUnits="userSpaceOnUse">'
        '<stop offset="0%" stop-color="#081154" stop-opacity="0.46"/>'
        '<stop offset="48%" stop-color="#0B1666" stop-opacity="0.16"/>'
        '<stop offset="100%" stop-color="#0B1666" stop-opacity="0"/>'
        "</linearGradient>"
        '<filter id="sq-drop" x="-15%" y="-15%" width="130%" height="140%">'
        '<feDropShadow dx="0" dy="5" stdDeviation="5.5" flood-color="#1D33C2" flood-opacity="0.20"/>'
        "</filter>"
        "</defs>"
    )


def sq_mark_group(s_back_d: str, q_back_d: str, fg_d: str, stem_bottom_d: str, with_shadow: bool = True) -> str:
    flt = ' filter="url(#sq-drop)"' if with_shadow else ""
    return (
        f"<g{flt}>"
        f'<path d="{s_back_d}" fill="url(#sq-grad-s-back)"/>'
        f'<path d="{s_back_d}" fill="url(#sq-sh1)"/>'
        f'<path d="{q_back_d}" fill="url(#sq-grad-q-back)"/>'
        f'<path d="{q_back_d}" fill="url(#sq-sh2)"/>'
        f'<path d="{q_back_d}" fill="url(#sq-sh3)"/>'
        f'<path d="{fg_d}" fill="url(#sq-grad-main)"/>'
        f'<path d="{stem_bottom_d}" fill="url(#sq-grad-main)"/>'
        "</g>"
    )


def wordmark(x: float, baseline: float, scale: float) -> str:
    """按起点、基线和缩放输出 Squad 字标"""
    paths = []
    for advance, path in WORD_GLYPHS:
        glyph_x = x + advance * scale
        paths.append(
            f'<path d="{path}" fill="{WORD_INK}" transform="translate({glyph_x:.3f},{baseline:.3f}) scale({scale},{-scale})"/>'
        )
    return "".join(paths)


def svg(width: int, height: int, body: str, title: str) -> str:
    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" viewBox="0 0 {width} {height}">'
        f"<title>{title}</title>{body}</svg>\n"
    )


def build() -> dict:
    """生成全部品牌 SVG 资源"""
    s_back_d, q_back_d, fg_d, stem_bottom_d, dx, dy = _sq_geometry()
    defs_tile = sq_defs(dx, dy, include_tile=True)
    defs_plain = sq_defs(dx, dy, include_tile=False)
    mark_shadow = sq_mark_group(s_back_d, q_back_d, fg_d, stem_bottom_d, with_shadow=True)
    mark_flat = sq_mark_group(s_back_d, q_back_d, fg_d, stem_bottom_d, with_shadow=False)

    # 满幅瓷白圆角底框（适配 16px favicon、20px 侧栏与大尺寸应用图标）
    tile_rect = (
        '<rect x="10" y="10" width="492" height="492" rx="116" fill="url(#sq-tile-bg)" stroke="url(#sq-tile-rim)" stroke-width="6"/>'
    )

    # 在 512x512 画布内将 Sq 以 (256, 256) 为中心放大到饱满比例
    def scaled_mark(scale: float, mark_xml: str) -> str:
        return f'<g transform="translate(256 256) scale({scale}) translate(-256 -256)">{mark_xml}</g>'

    return {
        # 主应用图标与工作台图标（满幅瓷白圆角框 + 渐变蓝 Sq）
        "squad-icon.svg": svg(512, 512, defs_tile + tile_rect + scaled_mark(1.42, mark_shadow), "Agent Squad"),
        # 小尺寸 favicon（略放大图形增强 16px 可辨识度）
        "squad-favicon.svg": svg(512, 512, defs_tile + tile_rect + scaled_mark(1.50, mark_flat), "Agent Squad"),
        # 透明无框独立图形（侧栏折叠态、头像、深浅底复用）
        "squad-symbol.svg": svg(512, 512, defs_plain + scaled_mark(1.78, mark_flat), "Agent Squad"),
        # 横版完整 Logo（780x320：左图标 + 右 Squad 字标）
        "squad-logo.svg": svg(
            780,
            320,
            defs_tile
            + f'<g transform="translate(16 32) scale(0.5)">{tile_rect}{scaled_mark(1.42, mark_shadow)}</g>'
            + wordmark(312, 212, 0.0752),
            "Agent Squad",
        ),
        # 纯字标
        "squad-wordmark.svg": svg(500, 200, wordmark(30, 150, 0.0752), "Agent Squad"),
    }


if __name__ == "__main__":
    OUTPUT_DIR.mkdir(parents=True, exist_ok=True)
    for name, content in build().items():
        (OUTPUT_DIR / name).write_text(content, encoding="utf-8")
        print(f"写入 {name}")
