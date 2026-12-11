package com.gigi.tcg.i18n

import androidx.annotation.StringRes
import com.gigi.tcg.data.api.ApiError

/**
 * API 错误的三语通道：错误 → @StringRes → 当前系统语言文案。
 *
 * 分类语义与 [describeApiError] 大体一致（限流/网络/CAPTCHA 同一判据，勿单改一边）；
 * 服务端 retcode 消息不可本地化，按产品策略原样透传。Composable 上下文优先
 * `stringResource(apiErrorMessageRes(t)!!)`，非 Compose 层用 [apiErrorText]
 * （依赖 [LocaleStrings.attach]，未注册时回落简中）。
 * ⚠️ 唯一有意分叉见下：`-1` 在本函数走透传（返回 null），[describeApiError] 的简中兜底
 * 仍把 `-1` 归入 RETRYABLE；但 [apiErrorText] 对 null 直接 return 服务端原文，
 * 永远不会拿 `-1` 去调 [describeApiError]，故用户可见路径无残留误标。
 *
 * 🔴「限流文案」判据（V36-3c 起改为**按 kind 语义 + 折算集合判**，不再按 retcode 全集判）：
 * 数据层 [com.gigi.tcg.data.api.MihoyoClient] 只会把「真限流/繁忙码」——即
 * [THROTTLED_FALLBACK_RETCODES]（= RETRYABLE 扣掉 PARAM_ERROR）——在重试耗尽后折算成
 * `kind=throttled`；**参数错误码 `-1` 不折算**，原样按 retcode + 服务端原文上抛。
 * 故这里若仍写 `RETRYABLE_RETCODES.contains(retcode)`，`-1`（∈ RETRYABLE）会命中限流分支 ⇒
 * 用户参数写错却被提示「请求过于频繁，请稍后重试」，指引完全错位（V36-5 实测
 * `{"retcode":-1,"message":"param role_id error…"}`）。改用 [THROTTLED_FALLBACK_RETCODES] 后：
 * 既保留「未折算的 -500004/-110 也给限流文案」的兜底，又**硬性排除 -1**。
 * **勿改回 RETRYABLE_RETCODES**（单测「-1 参数错误不得显示限流文案」钉死此约束）。
 */
@StringRes
fun apiErrorMessageRes(t: Throwable): Int? = apiErrorTextKey(t)?.let { TextKeyAndroid.resIdOf(it) }

/**
 * 非 Compose 层的错误文案入口（Compose 层用 [apiErrorMessageRes] + stringResource）。
 *
 * P1-3：分类判据已下沉到 :shared 的 [apiErrorTextKey]，本函数只做「负合成 id → R.string」的
 * Android 翻译，再走 [LocaleStrings]；resolver 未注册时回落 [TextKeys.defaults] 的简中原文。
 */
fun apiErrorText(t: Throwable): String {
    val key = apiErrorTextKey(t) ?: return (t as? ApiError)?.message.orEmpty()
    val resId = TextKeyAndroid.resIdOf(key) ?: return TextKeys.text(key)
    return LocaleStrings.getOrDefault(resId, TextKeys.defaults[key].orEmpty())
}
