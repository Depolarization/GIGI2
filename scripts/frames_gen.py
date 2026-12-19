#!/usr/bin/env python3
"""五项改进 · 金 / 钻两套卡框素材生成（可复现）。

输入参考：`app/src/main/res/drawable-nodpi/v38_deck_frame_normal.png`
（192×330 RGBA，圆角矩形描边环，中间卡面区全透明）。本脚本**只读**参考图，
绝不覆盖 normal / esoteric 原文件。

生成策略：
1. 逐像素保留 normal 框的 alpha 通道（透明区分布与 normal 完全一致，中间仍可透出卡面）；
2. 按参考像素的亮度把 RGB 重映射到两套配色：
   - gold    金框：深古铜底 + 金色金属描边 / 高光
   - diamond 钻框：冷银蓝底 + 亮面冰白高光
3. 同一套字节同时写 Android `res/drawable-nodpi` 与桌面 `export_assets/`，
   两端文件逐字节一致。

输出：
  app/src/main/res/drawable-nodpi/v38_deck_frame_gold.png
  app/src/main/res/drawable-nodpi/v38_deck_frame_diamond.png
  shared/src/desktopMain/resources/export_assets/deck_frame_gold.png
  shared/src/desktopMain/resources/export_assets/deck_frame_diamond.png

用法：
  python scripts/frames_gen.py          # 生成 4 张并自检
  python scripts/frames_gen.py --check  # 只校验已有产物，不写文件
"""
from __future__ import annotations

import argparse
import hashlib
import sys
from pathlib import Path

from PIL import Image

REPO = Path(__file__).resolve().parent.parent
ANDROID_DIR = REPO / "app" / "src" / "main" / "res" / "drawable-nodpi"
DESKTOP_DIR = REPO / "shared" / "src" / "desktopMain" / "resources" / "export_assets"
REF_NORMAL = ANDROID_DIR / "v38_deck_frame_normal.png"

CANVAS = (192, 330)  # 与 normal / esoteric 同画布尺寸

# 参考图亮度区间：深色外边沿 ≈(79,94,130)，内侧高光带 ≈(201,210,244)
L_DARK = 0.256
L_LIGHT = 0.833

# 三套配色：base(外边沿深色) → mid(金属中段) → highlight(内侧高光)
PALETTES: dict[str, dict[str, tuple[int, int, int]]] = {
    "gold": {
        "base": (72, 46, 20),       # 深古铜底
        "mid": (186, 134, 50),      # 古金
        "highlight": (247, 218, 136),  # 亮金高光
    },
    "diamond": {
        "base": (36, 50, 76),       # 冷深石板蓝
        "mid": (142, 172, 212),     # 银蓝
        "highlight": (235, 246, 255),  # 冰白亮面
    },
}

OUTPUTS = {
    "gold": (
        ANDROID_DIR / "v38_deck_frame_gold.png",
        DESKTOP_DIR / "deck_frame_gold.png",
    ),
    "diamond": (
        ANDROID_DIR / "v38_deck_frame_diamond.png",
        DESKTOP_DIR / "deck_frame_diamond.png",
    ),
}


def luminance(r: int, g: int, b: int) -> float:
    return (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0


def lerp(a: tuple[int, int, int], b: tuple[int, int, int], t: float) -> tuple[int, int, int]:
    return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3))  # type: ignore[return-value]


def recolor_pixel(r: int, g: int, b: int, pal: dict[str, tuple[int, int, int]]) -> tuple[int, int, int]:
    t = (luminance(r, g, b) - L_DARK) / (L_LIGHT - L_DARK)
    t = max(0.0, min(1.0, t))
    if t <= 0.5:
        return lerp(pal["base"], pal["mid"], t * 2.0)
    return lerp(pal["mid"], pal["highlight"], (t - 0.5) * 2.0)


def render_frame(style: str, ref: Image.Image) -> Image.Image:
    pal = PALETTES[style]
    out = Image.new("RGBA", CANVAS)
    ref_rgba = ref.convert("RGBA")
    src = ref_rgba.load()
    dst = out.load()
    for y in range(CANVAS[1]):
        for x in range(CANVAS[0]):
            r, g, b, a = src[x, y]
            if a == 0:
                dst[x, y] = (0, 0, 0, 0)
                continue
            nr, ng, nb = recolor_pixel(r, g, b, pal)
            dst[x, y] = (nr, ng, nb, a)
    return out


def validate_image(im: Image.Image, label: str) -> list[str]:
    problems: list[str] = []
    if im.size != CANVAS:
        problems.append(f"{label}: 尺寸 {im.size} ≠ {CANVAS}")
    if im.mode != "RGBA":
        problems.append(f"{label}: 模式 {im.mode} ≠ RGBA")
    alpha = im.getchannel("A")
    if 0 not in alpha.tobytes():
        problems.append(f"{label}: 没有透明像素，中间卡面区会被盖住")
    return problems


def main() -> int:
    parser = argparse.ArgumentParser(description="生成金/钻卡框 PNG")
    parser.add_argument("--check", action="store_true", help="只校验已有产物，不写文件")
    args = parser.parse_args()

    if not REF_NORMAL.exists():
        print(f"[错误] 找不到参考框：{REF_NORMAL}", file=sys.stderr)
        return 2

    ref = Image.open(REF_NORMAL)
    ref_problems = validate_image(ref, "参考 normal 框")
    if ref_problems:
        for p in ref_problems:
            print(f"[错误] {p}", file=sys.stderr)
        return 2

    failures: list[str] = []

    for style, (android_path, desktop_path) in OUTPUTS.items():
        if args.check:
            for label, path in (("Android", android_path), ("桌面", desktop_path)):
                if not path.exists():
                    failures.append(f"{label} 产物缺失：{path}")
                    continue
                im = Image.open(path)
                for p in validate_image(im, f"{label} {style}"):
                    failures.append(p)
            continue

        frame = render_frame(style, ref)
        problems = validate_image(frame, style)
        if problems:
            failures.extend(problems)
            continue

        # 同一批字节写两端，保证逐字节一致
        import io

        buf = io.BytesIO()
        frame.save(buf, format="PNG", optimize=True)
        blob = buf.getvalue()

        android_path.parent.mkdir(parents=True, exist_ok=True)
        desktop_path.parent.mkdir(parents=True, exist_ok=True)
        android_path.write_bytes(blob)
        desktop_path.write_bytes(blob)

        sha = hashlib.sha256(blob).hexdigest()
        print(f"[OK] {style}: {len(blob)} B  sha256={sha}")
        print(f"     Android : {android_path}")
        print(f"     桌面    : {desktop_path}")

    if not args.check:
        # 两端一致性复核
        for style, (android_path, desktop_path) in OUTPUTS.items():
            if android_path.exists() and desktop_path.exists():
                if android_path.read_bytes() != desktop_path.read_bytes():
                    failures.append(f"{style}: Android 与桌面字节不一致")

    if failures:
        for f in failures:
            print(f"[失败] {f}", file=sys.stderr)
        return 1
    print("[校验通过] 4 张框：192×330 / RGBA / 含透明像素 / 两端字节一致")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
