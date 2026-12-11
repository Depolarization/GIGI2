package com.gigi.tcg.i18n

import android.content.Context
import android.os.Build
import java.util.Locale

// 语言策略本体（enum AppLanguage / apiLangParam）已 P0-B1 迁到 :shared 的
// com.gigi.tcg.i18n.AppLanguage（同包名，调用点零改动）。本文件只留 Android 侧取 Locale 的辅助。

/** 当前系统语言对应的应用语言 */
fun currentAppLanguage(context: Context): AppLanguage = AppLanguage.from(currentSystemLocale(context))

/** 取系统首选 Locale（API 24+ 用 configuration.locales[0]，更低版本回落已废弃字段） */
fun currentSystemLocale(context: Context): Locale {
    val configuration: android.content.res.Configuration = context.resources.configuration
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        configuration.locales[0] ?: Locale.ENGLISH
    } else {
        @Suppress("DEPRECATION")
        configuration.locale ?: Locale.ENGLISH
    }
}
