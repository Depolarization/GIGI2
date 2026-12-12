// P1-4c：源码闸门的路径解析助手。
//
// 页面已从 :app 下沉到 :shared（jvmSharedMain / commonMain），而闸门测试仍写在 :app 的 test 源集
// （它们守的是「工程长什么样」，不是某个模块的接口）。这里按候选路径依次探测，命中即用：
// 工作目录是 :app 模块根（Gradle 默认），所以 ../shared/... 直接可达。
package com.gigi.tcg

import java.io.File

private const val APP_PREFIX = "src/main/java/com/gigi/tcg/"
private const val SHARED_JVM_PREFIX = "../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/"
private const val SHARED_COMMON_PREFIX = "../shared/src/commonMain/kotlin/com/gigi/tcg/"

/** 按 :app → :shared(jvmSharedMain) → :shared(commonMain) 探测；都不在时返回 :app 路径（断言会给出明确失败）。 */
fun sourceFile(path: String): File {
    val candidates = when {
        path.startsWith(APP_PREFIX) -> listOf(
            path,
            SHARED_JVM_PREFIX + path.removePrefix(APP_PREFIX),
            SHARED_COMMON_PREFIX + path.removePrefix(APP_PREFIX),
        )
        else -> listOf(path)
    }
    return candidates.map(::File).firstOrNull { it.exists() } ?: File(path)
}

fun sourceText(path: String): String = sourceFile(path).readText()
