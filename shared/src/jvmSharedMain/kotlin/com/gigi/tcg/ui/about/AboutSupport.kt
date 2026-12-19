// 关于 / 文档中心共用支持：公告 VM 入口与外链打开兜底。
//
// 原 AboutScreen 的长文正文已拆分为 ui/docs 下的独立文档中心（多章 HTML 外置资源）；
// 本文件只保留被文档中心与公告/更新逻辑复用的两件小工具，不放任何说明正文。

package com.gigi.tcg.ui.about

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.ui.platform.LocalPlatform
import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.about_no_browser
import com.gigi.tcg.ui.components.LocalToast
import androidx.lifecycle.viewmodel.compose.viewModel
import org.jetbrains.compose.resources.stringResource

/** 关于页 VM：宿主传容器（P1-4c 起走 :shared 的容器版工厂；VM 挂在 Activity 作用域，跨开关复用同一份已读队列） */
@Composable
fun rememberAboutViewModel(container: GigiContainer): AboutViewModel =
    viewModel(factory = AboutViewModel.factory(container))

/**
 * 外链打开器：无浏览器（或被停用）时兜底「复制链接 + Toast」。
 * 文档正文与公告弹窗共用同一份兜底，避免两处行为漂移。
 */
@Composable
fun rememberLinkOpener(): (String) -> Unit {
    // P1-4c：Context / Intent / 剪贴板三件套都收进 GigiPlatform；
    // openUrl 返回 false（本机没有浏览器）时回落「复制链接 + 提示」，语义与迁移前一字不差。
    val platform = LocalPlatform.current
    val toast = LocalToast.current
    val noBrowser = stringResource(Res.string.about_no_browser)
    return remember(platform, noBrowser, toast) {
        { url ->
            if (!platform.openUrl(url)) {
                platform.copyToClipboard(url)
                toast(noBrowser)
            }
        }
    }
}