// Android 进程级 applicationContext 持有器（供 shared/androidMain 的 BrokerKit 管理面等使用）。
// 由 :app 的 GigiApp.onCreate 注入；shared 不反向依赖 :app。
package com.gigi.tcg.platform

import android.content.Context

object AndroidAppContext {
    @Volatile
    private var ref: Context? = null

    fun attach(context: Context) {
        ref = context.applicationContext
    }

    fun get(): Context? = ref
}