#!/usr/bin/env python3
"""P3-1 回归闸 ①：绿色包里绝不能混进 stub 绑定（jvmstubs）。

背景：shared 的 jvmSharedMain 依赖 Google 的 KMP 版 androidx.lifecycle / navigation，解析时会把
`*-jvmstubs` 与 `*CommonStubsKt` 一起拖进桌面 runtime。它们与 JetBrains 的真实现同包同名，
一旦进包就是「类在但不是真实现」——编译期全绿、运行时莫名崩。所以对产物本身做一次硬检查。

检查两处（都要干净）：
  1. app-image/app/*.jar：jar 文件名、类条目名、常量池字符串里出现 commonstubs / jvmstubs；
  2. 绿色 ZIP：条目名里出现上述标记（ZIP 内是同名文件，名称不一致本身也是问题）。

用法：python scripts/verify_no_stub_bindings.py --app-image <GIGI 目录> [--zip <zip 路径>]
退出码：0 = 通过；1 = 命中 stub；2 = 参数/IO 错误
"""
from __future__ import annotations

import argparse
import re
import sys
import zipfile
from pathlib import Path

STUB_PATTERN = re.compile(rb"(?i)(commonstubs|jvmstubs)")
STUB_NAME = re.compile(r"(?i)(commonstubs|jvmstubs)")

# 只扫这些类型，避免把 .dat/.dll 全读进内存
JAR_SUFFIX = ".jar"


def scan_jar(jar: Path, hits: list[str]) -> int:
    """扫一个 jar：文件名 → 条目名 → 每个 class 的字节（常量池字符串在里面）。返回扫过的类数"""
    if STUB_NAME.search(jar.name):
        hits.append(f"jar 文件名命中 stub：{jar.name}")
    scanned = 0
    with zipfile.ZipFile(jar) as zf:
        for info in zf.infolist():
            if STUB_NAME.search(info.filename):
                hits.append(f"{jar.name}!{info.filename}")
            if not info.filename.endswith(".class"):
                continue
            scanned += 1
            blob = zf.read(info)
            match = STUB_PATTERN.search(blob)
            if match:
                text = match.group(0).decode("latin-1")
                hits.append(f"{jar.name}!{info.filename} 引用 {text}")
    return scanned


def scan_zip(zip_path: Path, hits: list[str]) -> int:
    scanned = 0
    with zipfile.ZipFile(zip_path) as zf:
        for info in zf.infolist():
            scanned += 1
            if STUB_NAME.search(info.filename):
                hits.append(f"zip!{info.filename}")
    return scanned


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--app-image", required=True, help="jpackage app-image 目录（含 app/ 与 runtime/）")
    parser.add_argument("--zip", default=None, help="绿色 ZIP（可选）")
    args = parser.parse_args()

    app_dir = Path(args.app_image) / "app"
    if not app_dir.is_dir():
        print(f"FAIL 找不到 app 目录：{app_dir}", file=sys.stderr)
        return 2
    jars = sorted(p for p in app_dir.iterdir() if p.suffix.lower() == JAR_SUFFIX)
    if not jars:
        print(f"FAIL app 目录里没有 jar：{app_dir}", file=sys.stderr)
        return 2

    hits: list[str] = []
    classes = 0
    for jar in jars:
        classes += scan_jar(jar, hits)

    zip_entries = 0
    if args.zip:
        zip_path = Path(args.zip)
        if not zip_path.is_file():
            print(f"FAIL 找不到 ZIP：{zip_path}", file=sys.stderr)
            return 2
        zip_entries = scan_zip(zip_path, hits)

    print(f"jars={len(jars)} classes={classes} zip_entries={zip_entries}")
    if hits:
        print(f"FAIL 发现 {len(hits)} 处 stub 绑定：", file=sys.stderr)
        for hit in hits[:40]:
            print(f"  - {hit}", file=sys.stderr)
        return 1
    print("PASS no stub bindings (commonstubs/jvmstubs) in app-image or zip")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
