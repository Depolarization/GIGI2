package com.gigi.tcg

import android.app.Application
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.gif.GifDecoder
import com.gigi.tcg.di.AppContainer
import com.gigi.tcg.i18n.LocaleStrings
import com.gigi.tcg.i18n.attach

/**
 * V10-D → P2-3：卡面图鉴的卡面含官方 GIF 动图，必须给 ImageLoader 显式装 GifDecoder。
 *
 * coil3 同样**不走 ServiceLoader**——`coil-gif` 只提供 `coil3.gif.GifDecoder.Factory`，
 * 不显式注册时没有任何 Decoder 能处理 GIF，AsyncImagePainter 直接走 State.Error，
 * 卡面显示为加载失败占位图。
 *
 * P2-3 起实现 coil3 的 [SingletonImageLoader.Factory]：全工程（AppImage / PlatformRemoteImage /
 * 导出取图）共用这一个实例，与桌面侧 `setSingletonImageLoaderFactory` 是同一套 KMP 栈。
 */
class GigiApp : Application(), SingletonImageLoader.Factory {
    val container: AppContainer by lazy { AppContainer(this) }

    override fun newImageLoader(context: coil3.PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(GifDecoder.Factory()) }
            .build()

    override fun onCreate() {
        super.onCreate()
        // 数据层/ViewModel 取三语文案的桥（只存 applicationContext）
        LocaleStrings.attach(this)
    }
}
