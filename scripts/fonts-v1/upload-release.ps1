<#
.SYNOPSIS
  上传 fonts-v1 Release 资产到 GIGI2 仓库（2 个全量 OTF + OFL.txt + COPYRIGHT.txt）。

.DESCRIPTION
  对应改造报告 §3.5 的发版 SOP 第 3 步。本脚本默认 DryRun（只校验、打印将执行的命令，
  不创建/更新任何远端 Release）；显式加 -Confirm 才真正上传。

  凭据两条路径（按优先级）：
    1. gh CLI 已安装且 `gh auth status` 已登录 → `gh release create/upload`；
    2. 无 gh → 要求环境变量 GITHUB_TOKEN（或 GH_TOKEN）有 repo 权限，走 GitHub Releases REST API。

  大体积 OTF 只存在于本机 .task/（git 已忽略），从不进仓库工作树、不打包进 APK。

.PARAMETER RepoSlug
  owner/repo，默认取自 git remote：Depolarization/GIGI2。

.PARAMETER Tag
  Release tag，默认 fonts-v1（升大版本时改 fonts-v2）。

.PARAMETER Confirm
  不加 = DryRun；加上才真正创建 Release 并上传资产。

.EXAMPLE
  pwsh scripts/fonts-v1/upload-release.ps1              # 只校验 + 预览
  pwsh scripts/fonts-v1/upload-release.ps1 -Confirm    # 实际上传
#>
[CmdletBinding()]
param(
  [string]$RepoSlug = "Depolarization/GIGI2",
  [string]$Tag = "fonts-v1",
  [switch]$Confirm
)

$ErrorActionPreference = "Stop"
$root = Resolve-Path (Join-Path $PSScriptRoot "..\..")
$stageDir = Join-Path $root ".task\fonts-v1\stage"

# 源缓存（本机 .task 内，git 忽略）：Regular 来自上一轮 fontprobe，Bold 来自本轮 fonts-v1
$regularSource = Join-Path $root ".task\five-improve-2026-12-18\fontprobe\NotoSansCJKsc-Regular.otf"
$boldSource   = Join-Path $root ".task\fonts-v1\NotoSansCJKsc-Bold.otf"

$assets = @(
  @{ Role = "regular"; Source = $regularSource; AssetName = "NotoSansCJKsc-Regular-v2.004.otf" },
  @{ Role = "bold";    Source = $boldSource;    AssetName = "NotoSansCJKsc-Bold-v2.004.otf" },
  @{ Role = "license"; Source = (Join-Path $PSScriptRoot "OFL.txt");      AssetName = "OFL.txt" },
  @{ Role = "copyright"; Source = (Join-Path $PSScriptRoot "COPYRIGHT.txt"); AssetName = "COPYRIGHT.txt" }
)

# ---- 1. 暂存：把 OTF 复制成 Release 资产名（OFL/COPYRIGHT 原地取用）----
New-Item -ItemType Directory -Force $stageDir | Out-Null
foreach ($a in $assets) {
  if (-not (Test-Path $a.Source)) { throw "资产缺失：$($a.Source)" }
  if ($a.Role -in @("regular", "bold")) {
    $staged = Join-Path $stageDir $a.AssetName
    Copy-Item $a.Source $staged -Force
    $a.Staged = $staged
  } else {
    $a.Staged = $a.Source
  }
  $len = (Get-Item $a.Staged).Length
  if ($len -le 0) { throw "资产为空：$($a.Staged)" }
  Write-Host ("[校验] {0,-34} {1,10} B" -f $a.AssetName, $len)
}

# ---- 2. 与 fonts.json 清单核对 size（sha256 在客户端下载时校验）----
$manifest = Get-Content (Join-Path $root "fonts.json") -Raw | ConvertFrom-Json
foreach ($f in $manifest.fonts[0].files) {
  $staged = Join-Path $stageDir $f.assetName
  if (-not (Test-Path $staged)) { throw "清单资产未暂存：$($f.assetName)" }
  $actual = (Get-Item $staged).Length
  if ($actual -ne [int64]$f.size) {
    throw "size 不一致：$($f.assetName) 清单=$($f.size) 实测=$actual"
  }
  Write-Host ("[清单] {0,-34} size 一致 ✓" -f $f.assetName)
}

# ---- 3. 上传：gh 优先，否则 REST API ----
$gh = Get-Command gh -ErrorAction SilentlyContinue
$releaseTitle = "Noto Sans CJK SC fonts $Tag"
$releaseNotes = "Noto Sans CJK SC 2.004（Regular + Bold，全量 OTF）。许可证 OFL-1.1，随附 OFL.txt / COPYRIGHT.txt。"

if (-not $Confirm) {
  Write-Host "`n[DryRun] 未加 -Confirm，不改动远端。计划执行："
  if ($gh) {
    Write-Host "  gh release create $Tag -R $RepoSlug --title `"$releaseTitle`" --notes `"$releaseNotes`" <4 个资产>"
  } else {
    $token = $env:GITHUB_TOKEN ?? $env:GH_TOKEN
    if (-not $token) { Write-Host "  （本机无 gh，且未设 GITHUB_TOKEN/GH_TOKEN；确认上传前需先具备其一）" }
    Write-Host "  POST https://api.github.com/repos/$RepoSlug/releases （tag_name=$Tag）→ 逐资产 upload_url"
  }
  return
}

if ($gh) {
  # 已存在同名 tag 时 create 会报错，退回 upload
  gh release create $Tag -R $RepoSlug --title $releaseTitle --notes $releaseNotes @($assets.Staged)
  if ($LASTEXITCODE -ne 0) {
    Write-Host "create 失败（可能 Release 已存在），改走 upload ..."
    gh release upload $Tag -R $RepoSlug @($assets.Staged)
  }
  if ($LASTEXITCODE -ne 0) { throw "gh 上传失败，退出码 $LASTEXITCODE" }
  Write-Host "[完成] Release $Tag 已上传：https://github.com/$RepoSlug/releases/tag/$Tag"
} else {
  $token = $env:GITHUB_TOKEN ?? $env:GH_TOKEN
  if (-not $token) { throw "无 gh CLI 且未设置 GITHUB_TOKEN/GH_TOKEN，无法上传" }
  # 3.1 建 Release（已存在同名 Release 时复用它，保证脚本可重入）
  $apiHeaders = @{ Authorization = "Bearer $token"; Accept = "application/vnd.github+json"; "User-Agent" = "gigi-agent" }
  try {
    $body = @{ tag_name = $Tag; name = $releaseTitle; body = $releaseNotes } | ConvertTo-Json
    $rel = Invoke-RestMethod -Method Post -Uri "https://api.github.com/repos/$RepoSlug/releases" `
      -Headers $apiHeaders -Body $body -ContentType "application/json"
  } catch {
    $code = $_.Exception.Response.StatusCode.value__
    if ($code -eq 422) {
      Write-Host "Release $Tag 已存在，复用并补传缺失资产 ..."
      $rel = Invoke-RestMethod -Method Get -Uri "https://api.github.com/repos/$RepoSlug/releases/tags/$Tag" -Headers $apiHeaders
    } else { throw }
  }
  # 3.2 逐资产上传（已存在同名资产则跳过；上传地址去掉 {?name,label} 模板后缀）
  $uploadBase = ([string]$rel.upload_url) -replace '\{[^}]+\}', ''
  $existing = @{}
  (Invoke-RestMethod -Method Get -Uri "https://api.github.com/repos/$RepoSlug/releases/$($rel.id)/assets" -Headers $apiHeaders) | ForEach-Object { $existing[$_.name] = $_.size }
  foreach ($a in $assets) {
    if ($existing.ContainsKey($a.AssetName)) {
      Write-Host "[跳过] $($a.AssetName) 已存在（$($existing[$a.AssetName]) B）"
      continue
    }
    $uri = "$uploadBase" + "?name=" + [uri]::EscapeDataString($a.AssetName)
    Invoke-RestMethod -Method Post -Uri $uri -Headers $apiHeaders -InFile $a.Staged -ContentType "application/octet-stream" | Out-Null
    Write-Host "[上传] $($a.AssetName)"
  }
  Write-Host "[完成] Release $Tag 已上传：$($rel.html_url)"
}
