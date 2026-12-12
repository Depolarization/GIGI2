package com.gigi.tcg

/**
 * 构建期配置的共享副本（域名 / 版本号）。
 *
 * 🔴 事实源仍是 app/build.gradle.kts 的 `buildConfigField` 与 `defaultConfig`；
 *    改域名/版本时**两处同步**。P1 接入构建注入后，本对象改为生成/注入，届时删除手写常量。
 */
object AppConfig {
    const val PASSPORT_BASE: String = "https://passport-api.miyoushe.com"
    const val RECORD_ORIGIN: String = "https://api-takumi-record.mihoyo.com"
    const val BADGE_LOGIN_URL: String = "https://api-takumi.mihoyo.com/common/badge/v1/login/account"
    const val EVENT_ORIGIN: String = "https://hk4e-api.mihoyo.com"
    const val RECORD_ORIGIN_2: String = "https://api-takumi-record.mihoyo.com"
    const val CONTENT_LIST_URL: String =
        "https://act-api-takumi-static.mihoyo.com/common/blackboard/ys_obc/v1/home/content/list?app_sn=ys_obc&channel_id=231"
    const val WIKI_ENTRY_URL_TEMPLATE: String =
        "https://act-api-takumi-static.mihoyo.com/hoyowiki/genshin/wapi/entry_page?app_sn=ys_obc&entry_page_id=ENTRY_PAGE_ID&lang=zh-cn"
    const val LOGIN_URL: String = "https://webstatic.mihoyo.com/ys/event/tcgmatch/index.html#/homePage"
    const val GITHUB_REPO: String = "Depolarization/GIGI2"
    const val CARDSQUARE_BASE_URL: String = "https://api-takumi.mihoyo.com/event/cardsquare/"

    // V76 已把 :app 升到 1.0.5 / 6（dd3aaf9+e60f9df），此处同步；P1-5 再把两处收敛成单一版本源。
    const val VERSION_NAME: String = "1.0.5"
    const val VERSION_CODE: Int = 6
}
