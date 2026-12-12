// P1-4c：仓库坐标与官方页地址下沉 :shared —— 关于页正文（:shared）与更新对话框（:shared）都要用，
// 原先只存在于 app 的 data/github/MirrorFallback.kt。值必须与 `GitHubMirror.REPO_OWNER/REPO_NAME`
//（仍在 app，供镜像 URL 拼装）保持一致；那边改为直接引用本文件的常量，避免两处漂移。
package com.gigi.tcg.data.github

/** 仓库主页 / Releases 页：没有 release 资产直链时的兜底下载入口 */
const val GITHUB_REPO_URL = "https://github.com/Depolarization/GIGI2"
const val GITHUB_RELEASES_URL = "$GITHUB_REPO_URL/releases"
const val GITHUB_ISSUES_URL = "$GITHUB_REPO_URL/issues"
