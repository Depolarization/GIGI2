#!/usr/bin/env python3
"""P3-1：把 Android 启动图标转成 Windows 的 .ico（多尺寸，PNG 内嵌）。

输入：app/src/main/res/mipmap-xxxhdpi/ic_launcher.png（192×192，Android 唯一高清方图）
输出：desktop/packaging/gigi.ico（16/32/48/256）

为什么不用 ImageMagick / rcedit：本机都没有，而 Pillow 已经能写多尺寸 ICO；
256px 用 PNG 压缩（Windows Vista+ 支持），小尺寸用传统 BMP 条目 —— Pillow 自动按 ICO 规范挑。

用法：python scripts/make_icon.py
"""
from __future__ import annotations

import struct
import sys
from pathlib import Path

from PIL import Image

REPO = Path(__file__).resolve().parent.parent
SRC = REPO / "app" / "src" / "main" / "res" / "mipmap-xxxhdpi" / "ic_launcher.png"
OUT = REPO / "desktop" / "packaging" / "gigi.ico"
SIZES = [(16, 16), (32, 32), (48, 48), (256, 256)]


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
    canvas.save(OUT, format="ICO", sizes=SIZES)
    print(f"written: {OUT.relative_to(REPO)} {OUT.stat().st_size}B")
    for line in describe(OUT):
        print(line)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
