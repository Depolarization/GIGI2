#!/usr/bin/env python3
"""P3-1：把 Android 启动图标转成 Windows 的 .ico（多尺寸，PNG 内嵌）+ 窗口图标 PNG。

输入：app/src/main/res/mipmap-xxxhdpi/ic_launcher.png（192×192，Android 唯一高清方图）
输出：
  desktop/packaging/gigi.ico                        —— exe 图标（16/32/48/256），jpackage/资源嵌入用
  desktop/src/main/resources/icon/gigi-window.png   —— 运行时窗口/任务栏图标（256×256）
     🔴 为什么另出一张 PNG：Java 的 ImageIO 不认识 ICO（JDK 至今无该格式 reader），
     Compose Window(icon=) 只能吃 Painter ⇒ 必须有一份能解码的位图进 classpath。

为什么不用 ImageMagick / rcedit：本机都没有，而 Pillow 已经能写多尺寸 ICO；
256px 用 PNG 压缩（Windows Vista+ 支持），小尺寸用传统 BMP 条目 —— Pillow 自动按 ICO 规范挑。

用法：python scripts/make_icon.py
"""
from __future__ import annotations

import struct
import sys
from pathlib import Path

from PIL import Image, ImageDraw

REPO = Path(__file__).resolve().parent.parent
SRC = REPO / "app" / "src" / "main" / "res" / "mipmap-xxxhdpi" / "ic_launcher.png"
OUT = REPO / "desktop" / "packaging" / "gigi.ico"
WINDOW_PNG = REPO / "desktop" / "src" / "main" / "resources" / "icon" / "gigi-window.png"
SIZES = [(16, 16), (32, 32), (48, 48), (256, 256)]

# 圆角半径（256 画布上的像素）：Windows 桌面图标按圆角方形出图，源 PNG 是满幅直角方块，
# 直接缩放会带四条硬直角。只在 Windows 产物（ico + 窗口 PNG）上盖圆角遮罩，不动安卓源图
# （Android 启动器自己套圆形/方形遮罩，源图保持满幅）。
CORNER_RADIUS_PX = 56


def describe(ico: Path) -> list[str]:
    """读回 ICO 目录，逐条报告尺寸/字节数/是否 PNG 内嵌（自检，不依赖 Pillow 的元数据）"""
    data = ico.read_bytes()
    reserved, kind, count = struct.unpack_from("<HHH", data, 0)
    assert reserved == 0 and kind == 1, f"不是 ICO：reserved={reserved} type={kind}"
    lines = [f"entries={count}"]
    for index in range(count):
        off = 6 + index * 16
        width, height, _colors, _res, _planes, _bpp, size, offset = struct.unpack_from(
            "<BBBBHHII", data, off
        )
        payload = data[offset : offset + size]
        is_png = payload[:8] == b"\x89PNG\r\n\x1a\n"
        lines.append(
            f"  {width or 256}x{height or 256} bytes={size} png={is_png} offset={offset}"
        )
    return lines


def main() -> int:
    if not SRC.is_file():
        print(f"找不到源图：{SRC}", file=sys.stderr)
        return 2
    source = Image.open(SRC).convert("RGBA")
    print(f"source: {SRC.relative_to(REPO)} {source.size} {SRC.stat().st_size}B")

    # 192→256 需要放大：用 LANCZOS，图标是扁平色块，放大不发虚
    canvas = source.resize((256, 256), Image.LANCZOS)
    # 盖圆角遮罩：四角 alpha 置 0，保留中间内容；遮罩先用 4x 超采样再缩回，避免圆角锯齿。
    supersample = 4
    mask = Image.new("L", (256 * supersample, 256 * supersample), 0)
    ImageDraw.Draw(mask).rounded_rectangle(
        [0, 0, 256 * supersample - 1, 256 * supersample - 1],
        radius=CORNER_RADIUS_PX * supersample,
        fill=255,
    )
    mask = mask.resize((256, 256), Image.LANCZOS)
    canvas.putalpha(mask)
    canvas.save(OUT, format="ICO", sizes=SIZES)
    print(f"written: {OUT.relative_to(REPO)} {OUT.stat().st_size}B")
    for line in describe(OUT):
        print(line)

    WINDOW_PNG.parent.mkdir(parents=True, exist_ok=True)
    canvas.save(WINDOW_PNG, format="PNG", optimize=True)
    print(f"written: {WINDOW_PNG.relative_to(REPO)} {WINDOW_PNG.stat().st_size}B")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
