"""Squad 品牌资源生成脚本

职责：用同一份机器人小队图形，生成工作台使用的全部 SVG 品牌资源，保证各尺寸造型一致。
输出目录：web/workbench/public/brand
用法：python3 docs/brand/generate_brand.py
"""

from pathlib import Path

OUTPUT_DIR = Path(__file__).resolve().parents[1].parent / "web" / "workbench" / "public" / "brand"

# 天蓝色系配色
SKY_MAIN = "#0EA5E9"
SKY_LIGHT = "#38BDF8"
SKY_DEEP = "#0284C7"
FACE_INK = "#0C2D48"
CHEEK = "#FDA4AF"
WORD_INK = "#0C4A6E"

# 字标 Squad 的字形路径与相对字距（字号单位）
WORD_GLYPHS = [
    (0.0, "M663 -24C1016 -24 1237 152 1237 430C1237 649 1098 778 789 847L638 882C444 927 367 983 367 1083C367 1205 484 1290 649 1290C823 1290 937 1195 948 1038H1199C1190 1334 983 1514 650 1514C321 1514 102 1336 102 1070C102 861 239 730 537 662L697 626C896 580 974 519 974 414C974 283 851 199 665 199C458 199 334 306 332 486H73C73 167 294 -24 663 -24Z"),
    (1292.0, "M1090 -418V1056H842V909H838C773 1021 655 1077 518 1077C247 1077 63 854 63 529C63 200 244 -21 520 -21C658 -21 769 39 835 159H838V-418ZM579 190C423 190 318 310 318 529C318 747 423 868 579 868C744 868 852 734 852 529C852 323 744 190 579 190Z"),
    (2476.0, "M488 -21C634 -21 741 43 813 162V0H1061V1056H808V459C808 279 710 200 577 200C442 200 364 281 364 436V1056H112V396C112 125 267 -21 488 -21Z"),
    (3631.0, "M434 -17C606 -17 695 55 745 149H749V0H997V720C997 940 834 1077 559 1077C283 1077 111 938 99 728H342C349 817 431 881 554 881C675 881 747 817 747 727V719C747 647 680 644 484 622C266 599 69 540 69 300C69 89 224 -17 434 -17ZM496 170C386 170 315 219 315 302C315 398 407 437 515 453C619 469 717 485 748 505V391C748 268 661 170 496 170Z"),
    (4721.0, "M520 -21C658 -21 774 39 840 161H842V0H1090V1490H838V906H836C768 1022 655 1077 518 1077C247 1077 63 854 63 529C63 200 244 -21 520 -21ZM579 190C423 190 318 310 318 529C318 747 423 868 579 868C744 868 852 734 852 529C852 323 744 190 579 190Z"),
]


def side_head(center_x: float, tilt: float, happy: bool, animated: bool, begin: str) -> str:
    """生成两侧队员头像：躲在队长身后、向中间微倾，五官偏外侧露出；一个眯眼笑，一个睁眼看向中间"""
    left = center_x - 70
    face_x = center_x - 12 if center_x < 256 else center_x + 12
    if happy:
        eyes = (
            f'<path d="M{face_x - 24} 318 Q{face_x - 14} 305 {face_x - 4} 318" fill="none" stroke="{FACE_INK}" stroke-width="8" stroke-linecap="round"/>'
            f'<path d="M{face_x + 4} 318 Q{face_x + 14} 305 {face_x + 24} 318" fill="none" stroke="{FACE_INK}" stroke-width="8" stroke-linecap="round"/>'
        )
    else:
        eye_shift = -3 if center_x > 256 else 3
        eye_body = (
            f'<circle cx="{face_x - 14}" cy="316" r="10" fill="{FACE_INK}"/>'
            f'<circle cx="{face_x + 14}" cy="316" r="10" fill="{FACE_INK}"/>'
            f'<circle cx="{face_x - 14 + eye_shift}" cy="312" r="3.2" fill="#FFFFFF"/>'
            f'<circle cx="{face_x + 14 + eye_shift}" cy="312" r="3.2" fill="#FFFFFF"/>'
        )
        eyes = blink(eye_body, 316, "5.6s", begin) if animated else eye_body

    head = (
        f'<g transform="rotate({tilt} {center_x} 316)">'
        f'<path d="M{face_x} 256 V238" stroke="{SKY_DEEP}" stroke-width="8" stroke-linecap="round"/>'
        f'<circle cx="{face_x}" cy="230" r="10" fill="{SKY_DEEP}"/>'
        f'<rect x="{left}" y="256" width="140" height="120" rx="46" fill="{SKY_LIGHT}"/>'
        f'<rect x="{left + 18}" y="276" width="104" height="80" rx="30" fill="#FFFFFF"/>'
        f'{eyes}'
        f'<ellipse cx="{face_x - 32}" cy="336" rx="8" ry="5" fill="{CHEEK}" opacity="0.8"/>'
        f'<ellipse cx="{face_x + 32}" cy="336" rx="8" ry="5" fill="{CHEEK}" opacity="0.8"/>'
        f'</g>'
    )
    if not animated:
        return head
    return (
        f'<g>{head}'
        f'<animateTransform attributeName="transform" type="translate" values="0 0;0 -5;0 0" '
        f'keyTimes="0;0.5;1" dur="3.2s" begin="{begin}" repeatCount="indefinite" calcMode="spline" '
        f'keySplines="0.45 0 0.55 1;0.45 0 0.55 1"/></g>'
    )


def blink(eye_body: str, eye_y: float, duration: str, begin: str) -> str:
    """给眼睛加眨眼动画：以眼睛中线为轴纵向压扁再恢复"""
    return (
        f'<g transform="translate(0 {eye_y})"><g>'
        f'<g transform="translate(0 {-eye_y})">{eye_body}</g>'
        f'<animateTransform attributeName="transform" type="scale" values="1 1;1 0.1;1 1;1 1" '
        f'keyTimes="0;0.03;0.06;1" dur="{duration}" begin="{begin}" repeatCount="indefinite"/>'
        f'</g></g>'
    )


def leader_head(animated: bool) -> str:
    """生成中间队长头像：更大、带天线信号灯、微笑和腮红"""
    eye_body = (
        f'<circle cx="226" cy="250" r="15" fill="{FACE_INK}"/>'
        f'<circle cx="286" cy="250" r="15" fill="{FACE_INK}"/>'
        f'<circle cx="221" cy="244" r="5" fill="#FFFFFF"/>'
        f'<circle cx="281" cy="244" r="5" fill="#FFFFFF"/>'
    )
    eyes = blink(eye_body, 250, "4.2s", "1.2s") if animated else eye_body

    signal = ""
    if animated:
        signal = (
            f'<circle cx="256" cy="128" r="18" fill="{SKY_LIGHT}" opacity="0.5">'
            f'<animate attributeName="r" values="18;34;34" keyTimes="0;0.6;1" dur="2.4s" repeatCount="indefinite"/>'
            f'<animate attributeName="opacity" values="0.5;0;0" keyTimes="0;0.6;1" dur="2.4s" repeatCount="indefinite"/>'
            f'</circle>'
        )

    head = (
        f'{signal}'
        f'<path d="M256 176 V142" stroke="{SKY_DEEP}" stroke-width="10" stroke-linecap="round"/>'
        f'<circle cx="256" cy="128" r="18" fill="{SKY_MAIN}"/>'
        f'<circle cx="250" cy="122" r="6" fill="#FFFFFF" opacity="0.9"/>'
        f'<rect x="138" y="232" width="24" height="56" rx="12" fill="{SKY_DEEP}"/>'
        f'<rect x="350" y="232" width="24" height="56" rx="12" fill="{SKY_DEEP}"/>'
        f'<rect x="156" y="176" width="200" height="168" rx="60" fill="{SKY_MAIN}"/>'
        f'<rect x="180" y="204" width="152" height="108" rx="42" fill="#FFFFFF"/>'
        f'{eyes}'
        f'<path d="M236 281 Q256 297 276 281" fill="none" stroke="{FACE_INK}" stroke-width="8" stroke-linecap="round"/>'
        f'<ellipse cx="204" cy="282" rx="11" ry="7" fill="{CHEEK}" opacity="0.8"/>'
        f'<ellipse cx="308" cy="282" rx="11" ry="7" fill="{CHEEK}" opacity="0.8"/>'
    )
    if not animated:
        return head
    return (
        f'<g>{head}'
        f'<animateTransform attributeName="transform" type="translate" values="0 0;0 -6;0 0" '
        f'keyTimes="0;0.5;1" dur="3.2s" repeatCount="indefinite" calcMode="spline" '
        f'keySplines="0.45 0 0.55 1;0.45 0 0.55 1"/></g>'
    )


def squad_symbol(animated: bool = False) -> str:
    """组装三人小队：两侧队员在后，队长在前居中"""
    return (
        f'<g transform="translate(0 10)">'
        f'{side_head(118, 8, True, animated, "0.4s")}'
        f'{side_head(394, -8, False, animated, "0.8s")}'
        f'{leader_head(animated)}'
        f'</g>'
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
        f'<title>{title}</title>{body}</svg>\n'
    )


def build() -> dict:
    """生成全部品牌资源内容"""
    icon_background = (
        '<defs><linearGradient id="squad-bg" x1="0" y1="0" x2="0" y2="1">'
        '<stop offset="0" stop-color="#F0F9FF"/><stop offset="1" stop-color="#BAE6FD"/>'
        '</linearGradient></defs>'
        '<rect width="512" height="512" rx="116" fill="url(#squad-bg)"/>'
    )
    return {
        # 小尺寸图标：网页标题栏 favicon、管理端 22px 图标，只保留队长保证 16px 可辨认
        "squad-favicon.svg": svg(512, 512, icon_background + f'<g transform="translate(-115 -73) scale(1.45)">{leader_head(False)}</g>', "Squad"),
        # 应用图标：完整小队，用于 64px 以上场景
        "squad-icon.svg": svg(512, 512, icon_background + f'<g transform="translate(30 22) scale(0.88)">{squad_symbol()}</g>', "Squad"),
        # 透明底图形：侧栏折叠态、移动端头部、Agent 头像
        "squad-symbol.svg": svg(512, 512, squad_symbol(), "Squad"),
        # 对话初始页动效图
        "squad-hero.svg": svg(512, 512, squad_symbol(animated=True), "Squad"),
        # 横版 logo：比例与侧栏 156x64 一致
        "squad-logo.svg": svg(780, 320, f'<g transform="translate(0 4) scale(0.6)">{squad_symbol()}</g>' + wordmark(326, 212, 0.0752), "Squad"),
        # 纯字标
        "squad-wordmark.svg": svg(500, 200, wordmark(30, 150, 0.0752), "Squad"),
    }


if __name__ == "__main__":
    OUTPUT_DIR.mkdir(parents=True, exist_ok=True)
    for name, content in build().items():
        (OUTPUT_DIR / name).write_text(content, encoding="utf-8")
        print(f"写入 {name}")
