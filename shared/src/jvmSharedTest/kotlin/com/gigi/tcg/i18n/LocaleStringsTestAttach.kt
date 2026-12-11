// P1-1：JVM 测试侧的 LocaleStrings 装配替身。
//
// 生产环境的 attach(context) 在 :app（需要 android.content.Context），JVM 源集看不到。
// 但数据层单测只用到「卸载」语义（attach(null) = 清解析器 + 语言回简中），
// 故这里给出**同名同调用形态**的替身，让从 :app 迁来的测试保持源码零改动。
// 🔴 本文件只在测试源集（jvmSharedTest）里编译，不参与任何 main 编译，不会被产品误用。

package com.gigi.tcg.i18n

/** attach(null) 语义：解除解析器 + 语言回简中（与 :app 的 LocaleStringsAndroid.attach(null) 逐条一致） */
fun LocaleStrings.attach(context: Any?) {
    installResolverForTest(null)
    installLanguage(AppLanguage.SimplifiedChinese)
}
