// P1-3：`apiErrorText` 的平台无关实现。
//
// 分类判据与 app 的 `i18n/ApiErrorLocalisation.kt#apiErrorMessageRes` **完全同源**
// （限流/网络/CAPTCHA/空消息的顺序一字不改，勿单改一边），只是把 R.string id 换成 [TextKeys]，
// 让已迁到 :shared 的 ViewModel 也能拿到同样的三语文案。
//
// 回落口径保持原样：解析器未注册（桌面 JVM 单测）时仍走 [describeApiError] 的简中兜底。

package com.gigi.tcg.i18n

import com.gigi.tcg.data.api.API_ERROR_KIND_NETWORK
import com.gigi.tcg.data.api.API_ERROR_KIND_THROTTLED
import com.gigi.tcg.data.api.ApiError
import com.gigi.tcg.data.api.CAPTCHA_REQUIRED_RETCODES
import com.gigi.tcg.data.api.THROTTLED_FALLBACK_RETCODES
import com.gigi.tcg.data.api.describeApiError

/**
 * 错误 → 文案键（null = 服务端原文透传，无可本地化资源）。
 *
 * 顺序约束见 app 侧同名文档：`-1` 参数错误必须落在 THROTTLED 分支之外；
 * 1034（人机验证）必须在 `message.isNullOrBlank()` 之前判。
 */
fun apiErrorTextKey(t: Throwable): Int? = when {
    t !is ApiError -> TextKeys.API_ERROR_NETWORK
    t.kind == API_ERROR_KIND_THROTTLED || THROTTLED_FALLBACK_RETCODES.contains(t.retcode ?: 0) ->
        TextKeys.API_ERROR_THROTTLED
    CAPTCHA_REQUIRED_RETCODES.contains(t.retcode ?: 0) -> TextKeys.API_ERROR_CAPTCHA
    t.kind == API_ERROR_KIND_NETWORK -> TextKeys.API_ERROR_NETWORK
    t.message.isNullOrBlank() -> TextKeys.API_ERROR_GENERIC
    else -> null // 服务端原样消息
}

/** 错误 → 三语文案；服务端消息透传；桥未注册时回落简中（与 describeApiError 同结果）
 *
 * P1-3：本文件在 :shared 内不能引用 R，故按 [apiErrorTextKey] 的负合成 id 走 LocaleStrings。
 * Android 侧的 com.gigi.tcg.i18n.apiErrorText（在 :app）负责把负 id 翻成真 R.string；
 * 两者运行时文案一致（app 的 resolver 也认负 id），分名只为避免同包同签名冲突。
 */
fun apiErrorTextLocalized(t: Throwable): String {
    val key = apiErrorTextKey(t)
        ?: return (t as ApiError).message.orEmpty()
    return if (LocaleStrings.resolved) {
        LocaleStrings.get(key)
    } else {
        @Suppress("DEPRECATION")
        describeApiError(t)
    }
}
