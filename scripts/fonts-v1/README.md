# 字体资产 fonts-v1 · 发布准备说明

对应改造报告 §3.3 / §3.5。字体为 **Noto Sans CJK SC（思源黑体简体中文全量 OTF）2.004**，
两字重随 GIGI 本仓 GitHub Release 分发；OFL-1.1 许可要求版权声明与许可证随副本保留。

## 1. Release 资产清单（tag：`fonts-v1`）

| 资产名 | 角色 | 源文件（上游 `notofonts/noto-cjk` tag `Sans2.004`） | 实测 size（B） | sha256 |
|---|---|---|---|---|
| `NotoSansCJKsc-Regular-v2.004.otf` | regular（正文主字体） | `Sans/OTF/SimplifiedChinese/NotoSansCJKsc-Regular.otf` | 16,437,364 | `2c76254f6fc379fddfce0a7e84fb5385bb135d3e399294f6eeb6680d0365b74b` |
| `NotoSansCJKsc-Bold-v2.004.otf` | bold（标题） | `Sans/OTF/SimplifiedChinese/NotoSansCJKsc-Bold.otf` | 17,002,248 | `b5f0d1a190a7f9b43c310a8850630af12553df32c4c050543f9059732d9b4c0a` |
| `OFL.txt` | 许可证全文（SIL OFL 1.1） | 上游 repo 根 `LICENSE`（jsDelivr 镜像取得） | 4,301 | — |
| `COPYRIGHT.txt` | 版权声明（取自字体 name 表 nameID 0） | 同上 | — | — |

- 命名规则：`NotoSansCJKsc-<role>-<fontVersion>.otf`，`role ∈ {Regular, Bold}`。
- 客户端本地落盘名固定 `regular.otf` / `bold.otf`（`filesDir/fonts/` 与 `%APPDATA%\GIGI\fonts\`），
  下载先写 `*.part`，sha256 通过后原子改名，再删旧文件。
- 版权行（字体 name 表实测，逐字未改）：`© 2014-2021 Adobe (http://www.adobe.com/).`
  （报告 §3.5 草稿里的 “2014-2025 … Google Inc.” 为占位，已按上游字体元数据更正。）

## 2. `fonts.json` 清单字段（仓库根目录，与 `update.json` 同级）

```json
{
  "schemaVersion": 1,
  "fonts": [
    {
      "fontId": "noto-sans-cjk-sc",
      "displayName": "Noto Sans CJK SC",
      "versionName": "2.004",
      "versionCode": 1,
      "license": "OFL-1.1",
      "licenseUrl": "https://github.com/Depolarization/GIGI2/releases/download/fonts-v1/OFL.txt",
      "copyright": "© 2014-2021 Adobe (http://www.adobe.com/).",
      "downloadBaseUrl": "https://github.com/Depolarization/GIGI2/releases/download/fonts-v1/",
      "files": [
        { "role": "regular", "assetName": "NotoSansCJKsc-Regular-v2.004.otf", "size": 16437364, "sha256": "…" },
        { "role": "bold",    "assetName": "NotoSansCJKsc-Bold-v2.004.otf",    "size": 17002248, "sha256": "…" }
      ]
    }
  ]
}
```

| 字段 | 口径 |
|---|---|
| `schemaVersion` | 清单格式版本，当前 1 |
| `fontId` | 字体稳定标识，客户端按它区分已装字体 |
| `displayName` | 展示名（设置项 / 下载状态文案用） |
| `versionName` | 上游 Noto 版本号（`2.004`，取自 tag `Sans2.004`） |
| `versionCode` | 整数单调递增；升级字体时 `+1`，回滚时降回上一版 |
| `license` / `licenseUrl` | 许可证标识 OFL-1.1；URL 指向本 Release 的 `OFL.txt` |
| `copyright` | 版权行，随许可证一起分发 |
| `downloadBaseUrl` | Release 资产前缀；镜像走 `<mirror>/<downloadBaseUrl><assetName>` |
| `files[].role` | `regular` / `bold`；**任缺其一都不算「可用」**（否则标题退回 fakeBold） |
| `files[].assetName` | Release 上的资产文件名，必须与实际上传资产一一对应 |
| `files[].size` / `sha256` | 逐字节校验；失败删成品 + `.part`，不假成功 |

> 镜像注意：jsDelivr 只镜像仓库文件、**不镜像 Release 资产**；OTF 必须走 Release URL + 镜像前缀
> （`<mirror>/https://github.com/Depolarization/GIGI2/releases/download/fonts-v1/<assetName>`）。
> 无 sha256 不套镜像。

## 3. 发版 SOP（6 步，照报告 §3.5）

1. **取上游文件**：从 `notofonts/noto-cjk` tag `Sans2.004` 取
   `Sans/OTF/SimplifiedChinese/NotoSansCJKsc-Regular.otf` 与 `-Bold.otf`（单文件，不取 7 字重 zip）。
2. **改名 + 算校验**：重命名为 `NotoSansCJKsc-<role>-<fontVersion>.otf`；算 `size` 与 `sha256`，
   写入根目录 `fonts.json`；同时 `versionCode + 1`、`versionName` 改成上游版本号。
3. **建/更新 Release**：tag `fonts-v1`（升大版本时 `fonts-v2`），上传 4 个资产
   （2 个 OTF + `OFL.txt` + `COPYRIGHT.txt`）。可用 `upload-release.ps1`：
   ```powershell
   pwsh scripts/fonts-v1/upload-release.ps1            # DryRun：校验 + 预览命令
   pwsh scripts/fonts-v1/upload-release.ps1 -Confirm   # 确认后真正上传
   ```
4. **本地校验清单**：JSON 合法、`assetName` 与 Release 资产一一对应、`size` 与文件一致后，再提交 `fonts.json` 到 main。
5. **客户端行为**：拉 `fonts.json` → 比对本机已装 `versionCode` → 有新版走下载状态机
   （下 `.part` → sha256 → 原子改名 → 删旧文件 → 写 prefs「已完成」）。
6. **回滚**：把 `fonts.json` 的 `versionCode` 降回上一版并指向上一 tag 的资产即可；客户端下次比对会重新下旧版。
   旧 tag 保留 `OFL.txt` / `COPYRIGHT.txt`（OFL 要求随分发提供许可与版权声明），资产本身不删。

## 4. 当前阻塞状态（2026-12-19 取证准备时）

- **Release 尚未上传**：本机未安装 `gh` CLI，环境变量 `GITHUB_TOKEN` / `GH_TOKEN` 均为空；
  按任务约束，本轮不创建远端 Release、不改远端状态。
- **人工执行条件**（满足其一即可跑第 3 步）：
  - 安装 GitHub CLI 并 `gh auth login`；或
  - 设置有 `repo` 权限的 `GITHUB_TOKEN` 环境变量。
- **大文件存放纪律**：两个 OTF 只在本机 `.task/fonts-v1/`（`.gitignore` 已忽略 `.task/`），
  **不进 git 工作树、不打包进 APK**；仓库内仅保留本目录的小体积文本/脚本与根目录 `fonts.json`。
- 上游可达性备注：`raw.githubusercontent.com` 在本机 DNS 解析失败；OTF 与 LICENSE 均经
  jsDelivr 镜像（`cdn.jsdelivr.net/gh/notofonts/noto-cjk@Sans2.004/...`）取得并核对字节数。
