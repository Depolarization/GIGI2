#!/usr/bin/env python3
"""P3-1 回归闸 ②：绿色包自带的 jlink 运行时必须覆盖 app/*.jar 用到的 JDK 模块。

背景：绿色版用 jpackage --type app-image，运行时只含 `runtime/release` 的 MODULES 列表。
少一个模块 = 某个 API 在开发机（完整 JDK）跑得好好的，用户双击就 NoClassDefFoundError；
而这类崩溃只在 jlink 运行时暴露（P0 记录过 `jdk.unsupported` / `sun.misc.Unsafe` 那次事故）。
所以每次打包后都拿产物自证一遍。

做法（只看常量池里的包引用，不做完整类解析 —— 对「模块是否缺」这个粒度足够）：
  1. 读 runtime/release 的 MODULES；
  2. 扫 app/*.jar 每个 class 的字节，命中已知 JDK 包前缀即记为该模块被引用；
  3. 引用了但 MODULES 里没有 ⇒ FAIL，并列出「模块 ← 哪些 jar」。

用法：python scripts/verify_runtime_modules.py --app-image <GIGI 目录>
退出码：0 = 通过；1 = 缺模块；2 = 参数/IO 错误
"""
from __future__ import annotations

import argparse
import re
import sys
import zipfile
from pathlib import Path

# 包前缀 → 所属 JDK 模块。故意写宽一点（宁可多要求一个模块，也不要漏）。
MODULE_RULES: list[tuple[bytes, str]] = [
    (b"java/awt", "java.desktop"),
    (b"javax/swing", "java.desktop"),
    (b"javax/imageio", "java.desktop"),
    (b"javax/sound", "java.desktop"),
    (b"javax/accessibility", "java.desktop"),
    (b"sun/awt", "java.desktop"),
    (b"com/sun/java/swing", "java.desktop"),
    (b"java/applet", "java.desktop"),
    (b"java/sql", "java.sql"),
    (b"javax/sql", "java.sql"),
    (b"java/net/http", "java.net.http"),
    (b"java/util/logging", "java.logging"),
    (b"java/xml", "java.xml"),
    (b"javax/xml", "java.xml"),
    (b"org/w3c/dom", "java.xml"),
    (b"org/xml/sax", "java.xml"),
    (b"javax/naming", "java.naming"),
    (b"javax/management", "java.management"),
    (b"java/lang/management", "java.management"),
    (b"javax/instrument", "java.instrument"),
    (b"java/lang/instrument", "java.instrument"),
    (b"javax/security/auth/kerberos", "java.security.jgss"),
    (b"java/rmi", "java.rmi"),
    (b"javax/script", "java.scripting"),
    (b"java/prefs", "java.prefs"),
    (b"java/datatransfer", "java.datatransfer"),
    (b"sun/misc", "jdk.unsupported"),
    (b"com/sun/nio/file", "jdk.unsupported"),
    (b"jdk/internal/misc", "jdk.unsupported"),
    (b"java/util/jar", "java.base"),
    (b"java/text", "java.base"),
    (b"javax/net/ssl", "java.base"),
]

MODULES_LINE = re.compile(r'^MODULES="([^"]*)"', re.MULTILINE)


def read_modules(release_file: Path) -> set[str]:
    text = release_file.read_text(encoding="utf-8", errors="replace")
    match = MODULES_LINE.search(text)
    if not match:
        raise SystemExit(f"runtime/release 里没有 MODULES：{release_file}")
    return set(match.group(1).split())


def scan(jars: list[Path]) -> tuple[dict[str, set[str]], int]:
    """返回 {模块: {jar 名}} 与扫描的类数"""
    needed: dict[str, set[str]] = {}
    classes = 0
    for jar in jars:
        with zipfile.ZipFile(jar) as zf:
            for info in zf.infolist():
                if not info.filename.endswith(".class"):
                    continue
                classes += 1
                blob = zf.read(info)
                for prefix, module in MODULE_RULES:
                    if prefix in blob:
                        needed.setdefault(module, set()).add(jar.name)
    return needed, classes


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--app-image", required=True)
    args = parser.parse_args()

    root = Path(args.app_image)
    release = root / "runtime" / "release"
    app_dir = root / "app"
    if not release.is_file():
        print(f"FAIL 找不到 runtime/release：{release}", file=sys.stderr)
        return 2
    if not app_dir.is_dir():
        print(f"FAIL 找不到 app 目录：{app_dir}", file=sys.stderr)
        return 2

    modules = read_modules(release)
    jars = sorted(p for p in app_dir.iterdir() if p.suffix.lower() == ".jar")
    if not jars:
        print(f"FAIL app 目录里没有 jar：{app_dir}", file=sys.stderr)
        return 2

    needed, classes = scan(jars)
    missing = {module: jarset for module, jarset in needed.items() if module not in modules}

    print(f"runtime MODULES ({len(modules)}): {' '.join(sorted(modules))}")
    print(f"jars={len(jars)} classes={classes} referenced_modules={len(needed)}")
    for module in sorted(needed):
        names = ", ".join(sorted(needed[module])[:3])
        more = "" if len(needed[module]) <= 3 else f" (+{len(needed[module]) - 3})"
        flag = "OK " if module in modules else "MISSING "
        print(f"  {flag}{module} ← {names}{more}")

    if missing:
        print(f"FAIL 运行时缺 {len(missing)} 个被引用的模块：", file=sys.stderr)
        for module in sorted(missing):
            print(f"  - {module}", file=sys.stderr)
        print("修法：desktop/build.gradle.kts 的 nativeDistributions.modules(...) 补上后重打包", file=sys.stderr)
        return 1
    print("PASS every referenced JDK module is present in runtime/release")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
