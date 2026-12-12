#!/usr/bin/env python3
"""P3-3：generate_update_manifest.py 的自测（纯 stdlib，无需 pytest）。

为什么要有：这份清单是「用户点更新」的唯一依据 —— 顶层字段错了 Android 老客户端无感降级，
windows 分区错了桌面会把 APK 当 ZIP 下载。四种情况必须逐条锁死：
  1. 正常双资产 ⇒ 结构正确、顶层 == platforms.android、windows 指向 zip 且 size/sha 是 zip 的；
  2. tag 与 version.properties 不一致 ⇒ 非 0；
  3. 缺 windows zip ⇒ 非 0；
  4. 多个 apk ⇒ 非 0（宁可让 CI 红，也不能猜哪个是给用户的）。

用法：python scripts/test_generate_update_manifest.py  （退出码 0 = 全通过）
"""
from __future__ import annotations

import hashlib
import io
import json
import sys
import tempfile
from contextlib import redirect_stderr, redirect_stdout
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import generate_update_manifest as gen  # noqa: E402


APK_BYTES = b"apk-bytes-" + bytes(range(64))
ZIP_BYTES = b"zip-bytes-" + bytes(range(128))


def write_version(path: Path, name: str = "1.0.5", code: str = "6") -> Path:
    path.write_text(
        "# comment line\nversion.name=" + name + "\nversion.code=" + code + "\n",
        encoding="utf-8",
    )
    return path


def run(argv: list[str]) -> tuple[int, str, str]:
    """跑生成器，返回 (exit_code, stdout, stderr)；不吞异常也不真的退出进程"""
    out, err = io.StringIO(), io.StringIO()
    try:
        with redirect_stdout(out), redirect_stderr(err):
            code = gen.main(argv)
    except SystemExit as exc:  # die() 走的就是这条路
        code = exc.code if isinstance(exc.code, int) else 1
    return code, out.getvalue(), err.getvalue()


def base_args(tmp: Path, assets: Path, tag: str = "v1.0.5") -> list[str]:
    body = tmp / "body.md"
    body.write_text("1.0.5 更新内容\n- 桌面正式版\n", encoding="utf-8")
    return [
        "--assets-dir",
        str(assets),
        "--tag",
        tag,
        "--body-file",
        str(body),
        "--published-at",
        "2026-12-12T10:00:00Z",
        "--repo",
        "Depolarization/GIGI2",
        "--output",
        str(tmp / "update.json"),
        "--version-properties",
        str(tmp / "version.properties"),
    ]


def happy_path() -> None:
    with tempfile.TemporaryDirectory() as raw:
        tmp = Path(raw)
        write_version(tmp / "version.properties")
        assets = tmp / "assets"
        assets.mkdir()
        (assets / "app-release.apk").write_bytes(APK_BYTES)
        (assets / "GIGI-1.0.5-windows-x64.zip").write_bytes(ZIP_BYTES)

        code, stdout, stderr = run(base_args(tmp, assets))
        assert code == 0, f"正常路径应成功，实际 exit={code}\n{stderr}"
        assert "sha256=" in stdout and "windows" in stdout, stdout

        text = (tmp / "update.json").read_text(encoding="utf-8")
        assert text.endswith("\n"), "文件必须以便于 git diff 的换行结尾"
        assert text.startswith('{\n  "versionName": "1.0.5"'), f"应为 indent=2 且首字段 versionName：\n{text[:80]}"

        data = json.loads(text)
        assert data["versionName"] == "1.0.5" and data["versionCode"] == 6, data
        assert data["downloadUrl"].endswith("/v1.0.5/app-release.apk"), data["downloadUrl"]
        assert data["sha256"] == hashlib.sha256(APK_BYTES).hexdigest()
        assert data["size"] == len(APK_BYTES)

        platform = data["platforms"]
        assert set(platform) == {"android", "windows"}, platform.keys()
        assert platform["android"] == {k: v for k, v in data.items() if k != "platforms"}, (
            "platforms.android 必须与顶层逐字段相等（老客户端读顶层）"
        )

        windows = platform["windows"]
        assert windows["downloadUrl"] == (
            "https://github.com/Depolarization/GIGI2/releases/download/v1.0.5/GIGI-1.0.5-windows-x64.zip"
        ), windows["downloadUrl"]
        assert windows["sha256"] == hashlib.sha256(ZIP_BYTES).hexdigest(), "windows.sha256 必须是 ZIP 的"
        assert windows["size"] == len(ZIP_BYTES), "windows.size 必须是 ZIP 的真实字节数"
        assert windows["versionCode"] == 6, "windows.versionCode 用根 version.code（仅信息位）"
        assert windows["versionName"] == data["versionName"]
        assert windows["publishedAt"] == data["publishedAt"]
        print("PASS happy path")


def tag_mismatch() -> None:
    with tempfile.TemporaryDirectory() as raw:
        tmp = Path(raw)
        write_version(tmp / "version.properties")
        assets = tmp / "assets"
        assets.mkdir()
        (assets / "app-release.apk").write_bytes(APK_BYTES)
        (assets / "GIGI-1.0.5-windows-x64.zip").write_bytes(ZIP_BYTES)

        code, _, stderr = run(base_args(tmp, assets, tag="v1.0.4"))
        assert code != 0, "tag 与 version.name 不一致必须失败"
        assert "不一致" in stderr, stderr
        assert not (tmp / "update.json").exists(), "失败时不得写出半份清单"
        print("PASS tag mismatch rejected")


def missing_zip() -> None:
    with tempfile.TemporaryDirectory() as raw:
        tmp = Path(raw)
        write_version(tmp / "version.properties")
        assets = tmp / "assets"
        assets.mkdir()
        (assets / "app-release.apk").write_bytes(APK_BYTES)

        code, _, stderr = run(base_args(tmp, assets))
        assert code != 0, "缺 windows zip 必须失败"
        assert "Windows" in stderr, stderr
        assert "app-release.apk" in stderr, "失败信息要列出目录内容，方便 CI 排查"
        print("PASS missing windows zip rejected")


def multiple_apks() -> None:
    with tempfile.TemporaryDirectory() as raw:
        tmp = Path(raw)
        write_version(tmp / "version.properties")
        assets = tmp / "assets"
        assets.mkdir()
        (assets / "app-release.apk").write_bytes(APK_BYTES)
        (assets / "app-debug.apk").write_bytes(b"another")
        (assets / "GIGI-1.0.5-windows-x64.zip").write_bytes(ZIP_BYTES)

        code, _, stderr = run(base_args(tmp, assets))
        assert code != 0, "多个 apk 必须失败（不许猜）"
        assert "APK" in stderr and "2 个" in stderr, stderr
        print("PASS multiple apks rejected")


def filename_is_url_encoded() -> None:
    """文件名带空格时 URL 必须编码，否则 Release 下载 404"""
    assert gen.asset_url("o/r", "v1.0.5", "GIGI 1.0.5.zip") == (
        "https://github.com/o/r/releases/download/v1.0.5/GIGI%201.0.5.zip"
    )
    assert gen.asset_url("o/r", "v1.0.5", "a+b.zip").endswith("a%2Bb.zip")
    print("PASS url encoding")


def main() -> int:
    happy_path()
    tag_mismatch()
    missing_zip()
    multiple_apks()
    filename_is_url_encoded()
    print("ALL PASS generate_update_manifest")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
