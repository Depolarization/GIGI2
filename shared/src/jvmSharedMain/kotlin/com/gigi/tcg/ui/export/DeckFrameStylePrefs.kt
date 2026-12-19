// 卡框样式的唯一读取封装与纯函数选框规则（2026-12-19 四项设置口径）：
//
// 四个独立偏好键（值域 `normal | gold | diamond`，缺省/非法回落各自默认值）：
// - [FRAME_STYLE_CHARACTER_DOWNLOAD_PREF_KEY] `frame_style_character_download`：详情页角色静态卡面下载样式，默认 Normal；
// - [FRAME_STYLE_ACTION_DOWNLOAD_PREF_KEY] `frame_style_action_download`：详情页行动静态卡面下载样式，默认 Normal；
// - [FRAME_STYLE_CHARACTER_EXPORT_PREF_KEY] `frame_style_character_export`：导出图角色牌槽位样式，默认 Diamond；
// - [FRAME_STYLE_ACTION_EXPORT_PREF_KEY] `frame_style_action_export`：导出图行动牌槽位样式，默认 Diamond。
//
// 不读取、不迁移历史旧键；历史残留值不影响默认与行为。
// 选框：Normal 走 cid 3300 异画判定，Gold/Diamond 全覆盖；下载仅静态卡面（AlbumRoot + png）套样式，
// 头像 / 技能图标 / .gif 一律 Normal 原样直下。

package com.gigi.tcg.ui.export

import com.gigi.tcg.di.UiPrefsPort
import com.gigi.tcg.ui.screens.carddetail.DownloadDir
import com.gigi.tcg.ui.screens.carddetail.DownloadOption

/** 角色牌下载样式偏好键（活跃链路） */
const val FRAME_STYLE_CHARACTER_DOWNLOAD_PREF_KEY: String = "frame_style_character_download"

/** 行动牌下载样式偏好键（活跃链路） */
const val FRAME_STYLE_ACTION_DOWNLOAD_PREF_KEY: String = "frame_style_action_download"

/** 角色牌导出样式偏好键（活跃链路） */
const val FRAME_STYLE_CHARACTER_EXPORT_PREF_KEY: String = "frame_style_character_export"

/** 行动牌导出样式偏好键（活跃链路） */
const val FRAME_STYLE_ACTION_EXPORT_PREF_KEY: String = "frame_style_action_export"

/** 实际套到卡面上的框素材（Normal/Esoteric 为现状两框，Gold/Diamond 为我方新增） */
enum class DeckFrameAsset { Normal, Esoteric, Gold, Diamond }

/**
 * 偏好值 → 样式；非法/缺省返回 null（供回落判定）。
 */
fun DeckFrameStyle.Companion.parseOrNull(raw: String?): DeckFrameStyle? = when (raw?.trim()?.lowercase()) {
    "gold" -> DeckFrameStyle.Gold
    "diamond" -> DeckFrameStyle.Diamond
    "normal" -> DeckFrameStyle.Normal
    else -> null
}

/**
 * 偏好值 → 样式；缺省/非法回落 [default]。
 */
fun DeckFrameStyle.Companion.fromPrefs(
    raw: String?,
    default: DeckFrameStyle = DeckFrameStyle.Normal,
): DeckFrameStyle = parseOrNull(raw) ?: default

/** 唯一读取封装：角色牌下载样式，默认 Normal */
fun UiPrefsPort.frameStyleCharacterDownload(): DeckFrameStyle =
    DeckFrameStyle.fromPrefs(get(FRAME_STYLE_CHARACTER_DOWNLOAD_PREF_KEY), DeckFrameStyle.Normal)

/** 唯一读取封装：行动牌下载样式，默认 Normal */
fun UiPrefsPort.frameStyleActionDownload(): DeckFrameStyle =
    DeckFrameStyle.fromPrefs(get(FRAME_STYLE_ACTION_DOWNLOAD_PREF_KEY), DeckFrameStyle.Normal)

/** 唯一读取封装：角色牌导出样式，默认 Diamond */
fun UiPrefsPort.frameStyleCharacterExport(): DeckFrameStyle =
    DeckFrameStyle.fromPrefs(get(FRAME_STYLE_CHARACTER_EXPORT_PREF_KEY), DeckFrameStyle.Diamond)

/** 唯一读取封装：行动牌导出样式，默认 Diamond */
fun UiPrefsPort.frameStyleActionExport(): DeckFrameStyle =
    DeckFrameStyle.fromPrefs(get(FRAME_STYLE_ACTION_EXPORT_PREF_KEY), DeckFrameStyle.Diamond)

/**
 * 行动牌槽位选框：
 * - Normal：cid 3300 → 异画框，否则普通框（与现状逐像素一致）；
 * - Gold：全部金框（覆盖 3300 异画）；
 * - Diamond：全部钻框（覆盖 3300 异画）。
 */
fun resolveActionFrameAsset(style: DeckFrameStyle, cardId: Long?): DeckFrameAsset = when (style) {
    DeckFrameStyle.Normal -> if (usesEsotericFrame(cardId)) DeckFrameAsset.Esoteric else DeckFrameAsset.Normal
    DeckFrameStyle.Gold -> DeckFrameAsset.Gold
    DeckFrameStyle.Diamond -> DeckFrameAsset.Diamond
}

/**
 * 角色牌槽位选框：口径与行动牌一致 —— Normal 走 cid 3300 异画判定，Gold/Diamond 全覆盖。
 */
fun resolveRoleFrameAsset(style: DeckFrameStyle, cardId: Long?): DeckFrameAsset = when (style) {
    DeckFrameStyle.Normal -> if (usesEsotericFrame(cardId)) DeckFrameAsset.Esoteric else DeckFrameAsset.Normal
    DeckFrameStyle.Gold -> DeckFrameAsset.Gold
    DeckFrameStyle.Diamond -> DeckFrameAsset.Diamond
}

/** 样式层纯函数：仅静态卡面（[DownloadDir.AlbumRoot] + `png`）套样式；头像 / 技能图标 / .gif 一律回落 Normal */
fun resolveDownloadFrameStyle(style: DeckFrameStyle, option: DownloadOption): DeckFrameStyle =
    if (option.dir == DownloadDir.AlbumRoot && option.extension == "png") style else DeckFrameStyle.Normal

/**
 * 下载按牌型分派：角色牌走角色下载档，行动牌走行动下载档（各自独立，不再强制 Normal）。
 * 头像 / 技能图标 / .gif 的 Normal 回落由 [resolveDownloadFrameStyle] 二次处理。
 */
fun resolveDownloadFrameStyleForCard(
    isAction: Boolean,
    roleStyle: DeckFrameStyle,
    actionStyle: DeckFrameStyle,
): DeckFrameStyle = if (isAction) actionStyle else roleStyle
