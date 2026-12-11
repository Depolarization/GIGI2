package com.gigi.tcg.i18n

import android.content.Context

/**
 * :shared 的 LocaleStrings 桥在 Android 侧的装配点：把「资源 id → 当前语言文案」的解析器
 * 与「当前界面语言」注入平台无关的 LocaleStrings。
 *
 * 既有调用点（GigiApp.onCreate / AppContainer 懒装配、单测 tearDown 的 attach(null)）全部零改动。
 */
fun LocaleStrings.attach(context: Context?) {
    if (context == null) {
        installResolver(null)
        installLanguage(AppLanguage.SimplifiedChinese)
        return
    }
    val app = context.applicationContext
    installResolver { id -> runCatching { app.resources.getString(id) }.getOrNull() }
    installLanguage(runCatching { currentAppLanguage(app) }.getOrDefault(AppLanguage.SimplifiedChinese))
}
