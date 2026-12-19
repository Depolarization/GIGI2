package com.gigi.tcg

import android.app.Application
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.gif.GifDecoder
import com.gigi.tcg.di.AppContainer
import com.gigi.tcg.di.GigiContainerHost
import com.gigi.tcg.i18n.LocaleStrings
import com.gigi.tcg.i18n.attach
import com.gigi.tcg.platform.AndroidAppContext
import com.gigi.tcg.platform.AndroidPlatformEnv
import com.gigi.tcg.platform.Platform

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
class GigiApp : Application(), SingletonImageLoader.Factory, GigiContainerHost {
    override val container: AppContainer by lazy { AppContainer(this) }

    override fun newImageLoader(context: coil3.PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(GifDecoder.Factory()) }
            .build()

    override fun onCreate() {
        super.onCreate()
        // 数据层/ViewModel 取三语文案的桥（只存 applicationContext）
        LocaleStrings.attach(this)
        AndroidAppContext.attach(this)
        // 2026-12-19 施工修复：Android 壳此前漏装 PlatformEnv（只有桌面壳装）。
        // 设置页字体条目（FontStore.fontDir → Platform.env.dataDir）一进「我的」就 fail-fast，
        // 连带把组牌器入口整块挡掉 ⇒ 必须在 Application 启动时装配，口径对齐 DesktopPlatformEnv。
        Platform.install(AndroidPlatformEnv(this))
    }
}
