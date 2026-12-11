// P1-3b：目录读取结果（原 :app CardsquareRepository 的嵌套类，提到顶层以便 :shared 的 VM 端口引用）。
// `stale = true` 表示网络失败、返回的是磁盘上的旧数据（界面据此提示）。

package com.gigi.tcg.data.repo

data class Catalog<T>(val data: T, val stale: Boolean = false)
