package com.gigi.tcg

import com.gigi.tcg.generated.VersionConfig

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

    // P1-5：版本号收敛为**单一源** —— 仓库根 version.properties 由 :shared 构建生成
    // com.gigi.tcg.generated.VersionConfig（:app 的 BuildConfig 和 :desktop 的 packageVersion
    // 读同一份文件）。此处只转发，禁止再手写数字。
    // AppConfigVersionGateTest（:app）断言 AppConfig == BuildConfig，防生成链失效。
    const val VERSION_NAME: String = VersionConfig.NAME
    const val VERSION_CODE: Int = VersionConfig.CODE
}
