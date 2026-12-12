#!/usr/bin/env python3
"""P3-3：从真实 Release 资产生成双平台 update.json（供 .github/workflows/update-manifest.yml 调用）。

契约（与 P2-5 的 Kotlin 模型逐字兼容，shared/.../data/github/GitHubModels.kt）：

    {
      "versionName": "1.0.5", "versionCode": 6, "body": "...",
      "downloadUrl": ".../app-release.apk", "publishedAt": "...", "sha256": "...", "size": 123,
      "platforms": {
        "android": { ← 与顶层逐字段相等 },
        "windows": { "versionName": "1.0.5", "versionCode": 6, "downloadUrl": ".../GIGI-1.0.5-windows-x64.zip",
                     "publishedAt": "...", "sha256": "...", "size": 69265439, "body": "..." }
      }
    }

三条纪律：
  1. **顶层保持 Android 旧口径** ⇒ 老客户端（读顶层、不认 platforms）无感；
  2. **版本号只认根 version.properties**（P1-5 之后 app/build.gradle.kts 里已没有 versionName/versionCode，
     从 Gradle 正则抓版本是必炸的老写法）；
  3. 资产必须**真实存在且唯一**：读不到的字段一律不编 —— 缺 apk / 缺 zip / 多个同名候选都直接失败。

用法：
  python scripts/generate_update_manifest.py \
      --assets-dir .manifest --tag v1.0.5 \
      --body-file .manifest/body.md --published-at 2026-12-12T10:00:00Z \
      --repo Depolarization/GIGI2 --output update.json

退出码：0 = 生成成功；1 = 契约不满足（tag/版本/资产数量）；2 = 参数或 IO 错误
"""
from __future__ import annotations

import argparse
import hashlib
import json
import sys
from pathlib import Path
from typing import Iterable
from urllib.parse import quote

REPO_ROOT = Path(__file__).resolve().parent.parent
DEFAULT_VERSION_PROPERTIES = REPO_ROOT / "version.properties"


def die(message: str, code: int = 1) -> "NoReturn":  # type: ignore[name-defined]
    print(f"FAIL {message}", file=sys.stderr)
    raise SystemExit(code)


def read_version_properties(path: Path) -> tuple[str, int]:
    """读 version.name / version.code —— 唯一手写的版本来源"""
    if not path.is_file():
        die(f"找不到版本文件：{path}（--version-properties 指定）", 2)
    values: dict[str, str] = {}
    for raw in path.read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        if "=" not in line:
            continue
        key, value = line.split("=", 1)
        values[key.strip()] = value.strip()
    name = values.get("version.name", "")
    code = values.get("version.code", "")
    if not name:
        die(f"{path} 里没有 version.name", 2)
    if not code.isdigit():
        die(f"{path} 的 version.code 不是整数：{code!r}", 2)
    return name, int(code)


def listing(directory: Path) -> str:
    entries = sorted(p.name for p in directory.iterdir()) if directory.is_dir() else []
    return "\n  ".join(entries) if entries else "<空>"


def pick_single(candidates: Iterable[Path], directory: Path, what: str) -> Path:
    found = sorted(candidates)
    if len(found) != 1:
        die(
            f"{what}：期望恰好 1 个，实际 {len(found)} 个"
            f"{'（' + ', '.join(p.name for p in found) + '）' if found else ''}\n"
            f"--assets-dir 内容：\n  {listing(directory)}"
        )
    return found[0]


def digest(path: Path) -> tuple[str, int]:
    sha = hashlib.sha256()
    size = 0
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            sha.update(chunk)
            size += len(chunk)
    return sha.hexdigest(), size


def asset_url(repo: str, tag: str, filename: str) -> str:
    return f"https://github.com/{repo}/releases/download/{tag}/{quote(filename, safe='')}"


def build_manifest(
    *,
    version_name: str,
    version_code: int,
    body: str,
    published_at: str,
    repo: str,
    tag: str,
    apk: Path,
    zip_asset: Path,
) -> dict:
    apk_sha, apk_size = digest(apk)
    zip_sha, zip_size = digest(zip_asset)
    for label, path, sha, size in (("apk", apk, apk_sha, apk_size), ("windows zip", zip_asset, zip_sha, zip_size)):
        print(f"asset[{label:11}] {path.name}  size={size}  sha256={sha[:12]}…")

    android = {
        "versionName": version_name,
        "versionCode": version_code,
        "body": body,
        "downloadUrl": asset_url(repo, tag, apk.name),
        "publishedAt": published_at,
        "sha256": apk_sha,
        "size": apk_size,
    }
    windows = {
        "versionName": version_name,
        # 桌面按 versionName 判新旧，versionCode 只是信息位 ⇒ 与根 version.code 保持一致，避免两个真相
        "versionCode": version_code,
        "body": body,
        "downloadUrl": asset_url(repo, tag, zip_asset.name),
        "publishedAt": published_at,
        "sha256": zip_sha,
        "size": zip_size,
    }
    # 顶层 = Android 旧口径（老客户端只读顶层）；platforms.android 与它逐字段相等
    return {**android, "platforms": {"android": dict(android), "windows": windows}}


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="生成 GIGI 双平台 update.json")
    parser.add_argument("--assets-dir", required=True, help="Release 资产下载目录")
    parser.add_argument("--tag", required=True, help="Release tag，必须等于 v{version.name}")
    parser.add_argument("--body-file", required=True, help="Release 正文文件（可空文件）")
    parser.add_argument("--published-at", required=True, help="Release publishedAt（原样写入）")
    parser.add_argument("--repo", required=True, help="owner/repo")
    parser.add_argument("--output", required=True, help="输出 update.json 路径")
    parser.add_argument("--version-properties", default=str(DEFAULT_VERSION_PROPERTIES))
    args = parser.parse_args(argv)

    version_name, version_code = read_version_properties(Path(args.version_properties))
    expected_tag = f"v{version_name}"
    if args.tag != expected_tag:
        die(
            f"tag 与版本不一致：release tag={args.tag!r}，version.properties version.name={version_name!r}"
            f"（期望 tag={expected_tag!r}）"
        )

    assets_dir = Path(args.assets_dir)
    if not assets_dir.is_dir():
        die(f"--assets-dir 不是目录：{assets_dir}", 2)
    body_path = Path(args.body_file)
    if not body_path.is_file():
        die(f"找不到 --body-file：{body_path}", 2)

    files = [p for p in assets_dir.iterdir() if p.is_file()]
    apk = pick_single(
        (p for p in files if p.suffix.lower() == ".apk"),
        assets_dir,
        "APK 资产（期望唯一，通常是 app-release.apk）",
    )
    zip_asset = pick_single(
        (p for p in files if p.suffix.lower() == ".zip" and "windows" in p.name.lower()),
        assets_dir,
        "Windows 绿色 ZIP 资产（文件名须含 windows）",
    )

    body = body_path.read_text(encoding="utf-8")
    manifest = build_manifest(
        version_name=version_name,
        version_code=version_code,
        body=body,
        published_at=args.published_at,
        repo=args.repo,
        tag=args.tag,
        apk=apk,
        zip_asset=zip_asset,
    )

    output = Path(args.output)
    output.parent.mkdir(parents=True, exist_ok=True)
    with output.open("w", encoding="utf-8", newline="\n") as handle:
        json.dump(manifest, handle, ensure_ascii=False, indent=2)
        handle.write("\n")
    print(f"written: {output} ({output.stat().st_size} B)")
    print(f"platforms: android → {manifest['platforms']['android']['downloadUrl']}")
    print(f"platforms: windows → {manifest['platforms']['windows']['downloadUrl']}")
    print(f"windows size = {manifest['platforms']['windows']['size']} B")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
