// P1-3：ViewModel 层（非 Compose 作用域）的**文案键**。
//
// 为什么需要它：VM 原来直接引用 Android 的 R 资源 id，搬进 :shared 后
// R 不存在。这里用一组**负数合成 id** 走既有的 `LocaleStrings` Int 通道（接口一字未改）：
// - Android 侧：`LocaleStrings.attach` 的解析器先查 [com.gigi.tcg.i18n.TextKeyResolver] 的映射表
//   （负 id → R.string），命中即返回真资源 ⇒ 三语文案完全保持原样；
// - 桌面侧：解析器还没接，`getOrDefault` 直接回落 [defaults] 里的简中原文；
// - 负 id 不会与任何真实 Android 资源 id 冲突（资源 id 恒为正）。
//
// 🔴 新增键必须同时补 [defaults]（简中原文，与 app 的 values/strings.xml 逐字一致）与
//    Android 侧映射表，否则会退化成 "[missing:-xxxx]" 哨兵。

package com.gigi.tcg.i18n

object TextKeys {

    // ===== API 错误分类（apiErrorText 用；判据与 app 的 apiErrorMessageRes 完全同源） =====
    const val API_ERROR_NETWORK = -1001
    const val API_ERROR_THROTTLED = -1002
    const val API_ERROR_GENERIC = -1004

    // ===== 登录页 =====
    const val LOGIN_QR_TITLE = -1101
    const val LOGIN_NO_ROLE_NOTICE = -1102
    const val LOGIN_CHOOSE_ROLE_PARTIAL = -1103
    const val ERROR_QR_FAILED = -1104
    const val ERROR_NETWORK_UNSTABLE = -1105
    const val ERROR_LOGIN_RETRY = -1106

    // ===== 通用 =====
    const val TOAST_SAVE_FAILED = -1201
    const val TOAST_SAVED_TO_ALBUM = -1202
    const val COVER_TITLE_FALLBACK = -1203
    const val ERROR_COVER_PARSE_FAILED = -1204

    // ===== 卡牌统计 =====
    const val STAT_USE_COUNT = -1301
    const val STAT_WIN_RATE = -1302
    const val STAT_WINS = -1303
    const val COMMON_ALL = -1304
    const val CARD_TYPE_MODIFY = -1305
    const val CARD_TYPE_ASSIST = -1306
    const val CARD_TYPE_EVENT = -1307
    const val ERROR_CARD_FETCH_FAILED = -1308
    // P1-4b：图鉴 VM 迁 :shared 后要的三条（键名与 app values 一一对应）
    const val CARD_TYPE_CHARACTER = -1309
    const val ERROR_FORMAT = -1310
    const val COMMON_UNKNOWN = -1311

    // ===== 相册目录名（落盘子目录，随语言变化；P1-3b 起 VM 侧要用） =====
    const val EXPORT_DIR_QR = -1401
    const val EXPORT_DIR_SKILL_ICON = -1402

    // ===== P2-4：桌面图片落盘的错误文案（与 app 的 CardImageSaver 抛的原文逐字一致） =====
    const val ERROR_DOWNLOAD_FAILED_HTTP = -1601
    const val ERROR_DOWNLOAD_EMPTY = -1602
    const val ERROR_IMAGE_ENCODE = -1603

    // ===== P1-4c：服务器显示名（登录页角色副标题等非 Compose 上下文） =====
    const val SERVER_CN_GF01 = -1403
    const val SERVER_CN_QD01 = -1404

    // ===== 图码互转端口反馈（非 Composable；通用成功/失败文案，异常细节只进 GigiLog） =====
    const val DECKCONVERT_SAVED = -1701
    const val DECKCONVERT_SAVE_FAILED = -1702
    const val DECKCONVERT_SHARE_FAILED = -1703
    const val DECKCONVERT_COPIED = -1704

    // ===== P1-4c：组牌器分享码导入的失败原因（对话框内的内联错误，非 Compose 上下文） =====
    const val DECK_IMPORT_TOO_MANY_ROLES = -1501
    const val DECK_IMPORT_TOO_MANY_ACTIONS = -1502
    const val DECK_IMPORT_TOO_MANY_COPIES = -1503
    const val DECK_IMPORT_NOT_RECOGNIZED = -1504

    /**
     * 简中原文（与 app `values/strings.xml` 逐字一致）。
     * 平台解析器缺席或未映射时由 [LocaleStrings.getOrDefault] 回落，保证桌面侧不出现空串/哨兵。
     */
    val defaults: Map<Int, String> = mapOf(
        API_ERROR_NETWORK to "请检查网络重试",
        API_ERROR_THROTTLED to "请求过于频繁，请稍后重试",
        API_ERROR_GENERIC to "接口返回异常，请稍后重试",
        LOGIN_QR_TITLE to "扫码登录",
        LOGIN_NO_ROLE_NOTICE to "该米游社账号未绑定任何原神角色，请先在米游社「我的角色」中绑定后再试",
        LOGIN_CHOOSE_ROLE_PARTIAL to "已保存 %1\$d 个账户，%2\$d 个失败：%3\$s",
        ERROR_QR_FAILED to "二维码生成失败",
        ERROR_NETWORK_UNSTABLE to "网络不稳定，请重试",
        ERROR_LOGIN_RETRY to "登录失败，请重试",
        TOAST_SAVE_FAILED to "保存失败，请重试",
        TOAST_SAVED_TO_ALBUM to "已保存到相册",
        COVER_TITLE_FALLBACK to "卡面",
        ERROR_COVER_PARSE_FAILED to "获取数据失败",
        STAT_USE_COUNT to "出场次数",
        STAT_WIN_RATE to "胜率",
        STAT_WINS to "胜场",
        COMMON_ALL to "全部",
        CARD_TYPE_MODIFY to "装备牌",
        CARD_TYPE_ASSIST to "支援牌",
        CARD_TYPE_EVENT to "事件牌",
        ERROR_CARD_FETCH_FAILED to "卡牌信息获取失败: %1\$s",
        CARD_TYPE_CHARACTER to "角色牌",
        ERROR_FORMAT to "返回数据格式异常",
        COMMON_UNKNOWN to "未知",
        EXPORT_DIR_QR to "二维码",
        EXPORT_DIR_SKILL_ICON to "技能图标",
        ERROR_DOWNLOAD_FAILED_HTTP to "下载失败 HTTP %1\$d",
        ERROR_DOWNLOAD_EMPTY to "下载失败：响应为空",
        ERROR_IMAGE_ENCODE to "图片编码失败",
        SERVER_CN_GF01 to "天空岛",
        SERVER_CN_QD01 to "世界树",
        DECK_IMPORT_TOO_MANY_ROLES to "角色超过 3 名",
        DECK_IMPORT_TOO_MANY_ACTIONS to "行动牌超过 30 张",
        DECK_IMPORT_TOO_MANY_COPIES to "有牌超过单牌上限",
        DECK_IMPORT_NOT_RECOGNIZED to "无法识别该分享码，请检查后重试",
        DECKCONVERT_SAVED to "已保存",
        DECKCONVERT_SAVE_FAILED to "保存失败",
        DECKCONVERT_SHARE_FAILED to "分享失败",
        DECKCONVERT_COPIED to "已复制",
    )

    /** 取文案：平台解析器优先，取不到回落简中原文（键漏登记时返回空串并保持不崩） */
    fun text(key: Int): String = LocaleStrings.getOrDefault(key, defaults[key].orEmpty())

    /** 带参数版本（模板默认值同样来自 [defaults]） */
    fun text(key: Int, vararg args: Any): String =
        LocaleStrings.getOrDefault(key, defaults[key].orEmpty(), *args)
}
