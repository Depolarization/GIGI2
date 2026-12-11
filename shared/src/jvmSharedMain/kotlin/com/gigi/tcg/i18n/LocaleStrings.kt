package com.gigi.tcg.i18n

/**
 * 非 Compose 上下文（数据层 / ViewModel）取本地化字符串的桥。
 * Compose 侧优先用 `stringResource(id)`；本桥只服务于拿不到 Context 的层。
 * 平台无关：解析器由平台层注入（Android 见 LocaleStringsAndroid.attach）。
 */
object LocaleStrings {

    /** 解析器：资源 id → 当前语言文案；解析不出返回 null。可整体替换（单测无需平台环境） */
    private var resolver: ((Int) -> String?)? = null

    /** 当前界面语言（数据层接口 lang 参数用），默认简中。 */
    private var language: AppLanguage = AppLanguage.SimplifiedChinese

    /** 注入自定义解析器（平台层/特殊宿主用）；传 null 解除 */
    fun installResolver(resolver: ((Int) -> String?)?) {
        this.resolver = resolver
    }

    /** 兼容旧名：单测/特殊宿主注入解析器；传 null 解除 */
    fun installResolverForTest(resolver: ((Int) -> String?)?) {
        installResolver(resolver)
    }

    /** 设置当前界面语言（平台层 attach 时调用） */
    fun installLanguage(language: AppLanguage) {
        this.language = language
    }

    /** 当前界面语言 */
    fun currentLanguage(): AppLanguage = language

    /** 解析器是否就绪（注入过）；未就绪时调用方应回落字面量而非哨兵 */
    val resolved: Boolean get() = resolver != null

    /** 按资源 id 取当前语言字符串；未注册时返回哨兵，便于排查漏接 */
    fun get(id: Int): String = runCatching { resolver?.invoke(id) }.getOrNull() ?: "[missing:$id]"

    /** 带参数版本（资源里用 `%1$s` 等占位符）；解析失败同样返回哨兵 */
    fun get(id: Int, vararg args: Any): String {
        val template = runCatching { resolver?.invoke(id) }.getOrNull() ?: return "[missing:$id]"
        return runCatching { String.format(template, *args) }.getOrDefault(template)
    }

    /** 解析不出（未注册/id 非法/解析抛错）时回落到调用方字面量 —— 数据层离线单测的默认文案通道 */
    fun getOrDefault(id: Int, default: String): String =
        runCatching { resolver?.invoke(id) }.getOrNull() ?: default

    /**
     * 带参数的 [getOrDefault]：模板取不到时用 `default` 作为格式化模板。
     * 供**纯函数**（导出表头/徽章这类要在无平台环境的 JVM 单测里直接调用的代码）使用，
     * 让旧调用点与测试断言都不必改。
     */
    fun getOrDefault(id: Int, default: String, vararg args: Any): String {
        val template = runCatching { resolver?.invoke(id) }.getOrNull() ?: default
        return runCatching { String.format(template, *args) }.getOrDefault(template)
    }
}
