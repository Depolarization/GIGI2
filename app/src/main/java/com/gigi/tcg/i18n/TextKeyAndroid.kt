// P1-3：:shared 的 TextKeys（负合成 id）→ Android 资源 id 的映射表。
//
// 只有「VM 层要文案」的那些键需要在这里登记：VM 拿不到 Context，也不能引用 R，
// 于是 shared 用负数合成 id 走 LocaleStrings 的 Int 通道，Android 侧在这里翻译成真资源 id。
// 🔴 新增 TextKeys 键必须同时补这张表，否则运行时退化成 "[missing:-xxxx]" 哨兵（故意显眼）。

package com.gigi.tcg.i18n

import com.gigi.tcg.R

internal object TextKeyAndroid {

    /** 负 id → R.string；未知/非合成 id 返回 null（调用方原样当资源 id 用） */
    fun resIdOf(key: Int): Int? = when (key) {
        TextKeys.API_ERROR_NETWORK -> R.string.error_check_network
        TextKeys.API_ERROR_THROTTLED -> R.string.error_throttled
        TextKeys.API_ERROR_GENERIC -> R.string.error_api_generic

        TextKeys.LOGIN_QR_TITLE -> R.string.login_qr_title
        TextKeys.LOGIN_NO_ROLE_NOTICE -> R.string.login_no_role_none_notice
        TextKeys.LOGIN_CHOOSE_ROLE_PARTIAL -> R.string.login_choose_role_partial
        TextKeys.ERROR_QR_FAILED -> R.string.error_qr_failed
        TextKeys.ERROR_NETWORK_UNSTABLE -> R.string.error_network_unstable
        TextKeys.ERROR_LOGIN_RETRY -> R.string.error_login_retry

        TextKeys.TOAST_SAVE_FAILED -> R.string.toast_save_failed
        TextKeys.TOAST_SAVED_TO_ALBUM -> R.string.toast_saved_to_album
        TextKeys.COVER_TITLE_FALLBACK -> R.string.cover_title_fallback
        TextKeys.ERROR_COVER_PARSE_FAILED -> R.string.error_cover_parse_failed

        TextKeys.STAT_USE_COUNT -> R.string.stat_use_count
        TextKeys.STAT_WIN_RATE -> R.string.stat_win_rate
        TextKeys.STAT_WINS -> R.string.stat_wins
        TextKeys.COMMON_ALL -> R.string.common_all
        TextKeys.CARD_TYPE_MODIFY -> R.string.card_type_modify
        TextKeys.CARD_TYPE_ASSIST -> R.string.card_type_assist
        TextKeys.CARD_TYPE_EVENT -> R.string.card_type_event
        TextKeys.ERROR_CARD_FETCH_FAILED -> R.string.error_card_fetch_failed
        TextKeys.CARD_TYPE_CHARACTER -> R.string.card_type_character
        TextKeys.SERVER_CN_GF01 -> R.string.server_cn_gf01
        TextKeys.SERVER_CN_QD01 -> R.string.server_cn_qd01
        TextKeys.DECK_IMPORT_TOO_MANY_ROLES -> R.string.deckbuilder_import_too_many_roles
        TextKeys.DECK_IMPORT_TOO_MANY_ACTIONS -> R.string.deckbuilder_import_too_many_actions
        TextKeys.DECK_IMPORT_TOO_MANY_COPIES -> R.string.deckbuilder_import_too_many_copies
        TextKeys.DECK_IMPORT_NOT_RECOGNIZED -> R.string.deckbuilder_import_not_recognized

        TextKeys.DECKCONVERT_SAVED -> R.string.deckconvert_saved
        TextKeys.DECKCONVERT_SAVE_FAILED -> R.string.deckconvert_save_failed
        TextKeys.DECKCONVERT_SHARE_FAILED -> R.string.deckconvert_share_failed
        TextKeys.DECKCONVERT_COPIED -> R.string.deckconvert_copied
        TextKeys.ERROR_FORMAT -> R.string.error_format
        TextKeys.COMMON_UNKNOWN -> R.string.common_unknown

        TextKeys.EXPORT_DIR_QR -> R.string.export_dir_qr
        TextKeys.EXPORT_DIR_SKILL_ICON -> R.string.export_dir_skill_icon

        // P2-4：桌面图片落盘的可读错误文案（与 Android 侧 CardImageSaver 抛的原文逐字同源）
        TextKeys.ERROR_DOWNLOAD_FAILED_HTTP -> R.string.error_download_failed_http
        TextKeys.ERROR_DOWNLOAD_EMPTY -> R.string.error_download_empty
        TextKeys.ERROR_IMAGE_ENCODE -> R.string.error_image_encode

        else -> null
    }
}
