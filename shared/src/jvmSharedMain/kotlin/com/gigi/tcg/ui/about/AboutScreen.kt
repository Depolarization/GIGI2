// 关于页正文（V10-B）：公告弹窗 + 说明文案；更新检查/反馈按钮已上移到 AboutDialog 按钮槽。
//
// 本文件刻意做成「内容 Column」而非弹窗：宿主 AboutDialog 的 AlertDialog 已经是导航入口
// （GigiNavHost 里的 aboutOpen），换壳等于改导航——留给后续棒合并时统一处理。
//
// 文案全部走 R.string（V9-F1 keys，F3 补齐更新/公告/反馈段与排版 glue）。
// 🔴 项目符号 / 「label：value」分隔符 / 括号一律不写死在代码里，改由 about_bullet、
// about_label_separator 等资源提供，否则英文设备会带着全角标点。
// 链接跳转必须兜 ActivityNotFoundException：国内设备无默认浏览器、或浏览器被停用时，
// 不兜就是点一下崩一次；兜法是「复制链接 + 提示」，用户仍有路可走。
//
// V40-B 文案精简：「关于本软件」只留项目名（软件形态不必解释、开源协议已在「版本」段列出，
// 不再重复）；数据凭据一条去掉 Keystore 等实现名词，只对用户说「本机加密存储」；
// 反馈段把 B 站主页链接融进句子（前句 + 链接 + 尾巴 about_feedback_tail）；
// 致谢链接不再自称「原理讲解视频」，改述为「思路参考 B 站视频」。
// 2026-12-10 能力矩阵同步：关于本软件补全四类功能；使用要点改为按功能分条，删除已停办的赛事提示；
// 数据段说明卡背图同样来自公开 Wiki；更新说明明确“仅在打开说明并点检查更新时执行”。

package com.gigi.tcg.ui.about

import com.gigi.tcg.di.LocalContainer

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.about_announcement_hint
import com.gigi.tcg.shared.generated.about_announcement_link
import com.gigi.tcg.shared.generated.about_announcement_ok
import com.gigi.tcg.shared.generated.about_announcement_title
import com.gigi.tcg.shared.generated.about_bullet
import com.gigi.tcg.shared.generated.about_bullet_license
import com.gigi.tcg.shared.generated.about_bullet_license_value
import com.gigi.tcg.shared.generated.about_bullet_repo
import com.gigi.tcg.shared.generated.about_bullet_update_check
import com.gigi.tcg.shared.generated.about_data_bullet_credential
import com.gigi.tcg.shared.generated.about_data_bullet_qr
import com.gigi.tcg.shared.generated.about_data_bullet_rate_limit
import com.gigi.tcg.shared.generated.about_data_bullet_source
import com.gigi.tcg.shared.generated.about_data_statement
import com.gigi.tcg.shared.generated.about_fact_project
import com.gigi.tcg.shared.generated.about_feedback_hint
import com.gigi.tcg.shared.generated.about_feedback_tail
import com.gigi.tcg.shared.generated.about_label_separator
import com.gigi.tcg.shared.generated.about_link_bilibili_home
import com.gigi.tcg.shared.generated.about_no_browser
import com.gigi.tcg.shared.generated.about_deckbuilder_import
import com.gigi.tcg.shared.generated.about_deckbuilder_output
import com.gigi.tcg.shared.generated.about_deckbuilder_select
import com.gigi.tcg.shared.generated.about_section_data
import com.gigi.tcg.shared.generated.about_section_deckbuilder
import com.gigi.tcg.shared.generated.about_section_feedback
import com.gigi.tcg.shared.generated.about_section_software
import com.gigi.tcg.shared.generated.about_section_thanks
import com.gigi.tcg.shared.generated.about_section_tips
import com.gigi.tcg.shared.generated.about_section_version
import com.gigi.tcg.shared.generated.about_thanks_body
import com.gigi.tcg.shared.generated.about_thanks_intro
import com.gigi.tcg.shared.generated.about_thanks_link
import com.gigi.tcg.shared.generated.about_thanks_period
import com.gigi.tcg.shared.generated.about_tip_challenge
import com.gigi.tcg.shared.generated.about_tip_deckbuilder
import com.gigi.tcg.shared.generated.about_tip_delay
import com.gigi.tcg.shared.generated.about_tip_library
import com.gigi.tcg.shared.generated.about_tip_login_qr
import com.gigi.tcg.shared.generated.about_tip_multi_account
import com.gigi.tcg.shared.generated.about_tip_recent
import com.gigi.tcg.shared.generated.about_tip_restart
import com.gigi.tcg.shared.generated.about_tip_stats
import com.gigi.tcg.shared.generated.about_value_project
import com.gigi.tcg.shared.generated.about_version
import com.gigi.tcg.shared.generated.font_license_notice
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.ui.platform.LocalPlatform
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gigi.tcg.data.github.GITHUB_REPO_URL
import com.gigi.tcg.ui.components.LocalToast

/** 原「反馈」入口：B 站主页，AboutDialog 的「反馈」按钮与正文共用同一跳转兜底 */
internal const val BILIBILI_FEEDBACK_URL = "https://space.bilibili.com/560719483"

/**
 * label/value 均存 @StringRes id，渲染期再解析（顶层 val 拿不到 Compose 作用域）。
 * V40-B：只剩项目名一行——软件形态用户装了就知道，开源协议在「版本」段已有，均不再重复。
 */
private val PROJECT_FACTS = listOf(
    Res.string.about_fact_project to Res.string.about_value_project,
)

private val USAGE_TIP_IDS = listOf(
    Res.string.about_tip_delay,
    Res.string.about_tip_restart,
    Res.string.about_tip_recent,
    Res.string.about_tip_library,
    Res.string.about_tip_stats,
    Res.string.about_tip_deckbuilder,
    Res.string.about_tip_challenge,
    // V28-D：多账户共存说明从登录页撤到这里——它是「怎么用」的行为说明，不是权限声明
    Res.string.about_tip_multi_account,
    // 2026-12-19：登录页撤下的服务器范围/成功后自动删图说明迁入此处（与多账户条目各说一件事）
    Res.string.about_tip_login_qr,
)

private val DECKBUILDER_TIP_IDS = listOf(
    Res.string.about_deckbuilder_select,
    Res.string.about_deckbuilder_import,
    Res.string.about_deckbuilder_output,
)

private val DATA_SOURCE_BULLET_IDS = listOf(
    Res.string.about_data_bullet_source,
    Res.string.about_data_bullet_credential,
    // 2026-12-19 晚：公开接口每日 30 次限流提示（查询玩家信息 / 查询文件信息）
    Res.string.about_data_bullet_rate_limit,
    // V28-D：补首登页撤下的「二维码由米哈游通行证签发 + 按所选服务器换凭据」，
    // 「仅本机保存、不上传」这半句已由上一条 credential 覆盖，此处不重复
    Res.string.about_data_bullet_qr,
    Res.string.about_bullet_update_check,
)

/** 关于页 VM：宿主传容器（P1-4c 起走 :shared 的容器版工厂；VM 挂在 Activity 作用域，跨开关复用同一份已读队列） */
@Composable
fun rememberAboutViewModel(container: GigiContainer): AboutViewModel =
    viewModel(factory = AboutViewModel.factory(container))

/**
 * 外链打开器：无浏览器（或被停用）时兜底「复制链接 + Toast」。
 * 正文与 AboutDialog 的按钮共用同一份兜底，避免两处行为漂移。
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

@Composable
fun AboutScreen(
    viewModel: AboutViewModel = rememberAboutViewModel(LocalContainer.current),
    modifier: Modifier = Modifier,
) {
    val openUrl = rememberLinkOpener()
    val announcements by viewModel.pendingAnnouncements.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.loadAnnouncements() }

    Column(modifier = modifier.verticalScroll(rememberScrollState())) {
        val bullet = stringResource(Res.string.about_bullet)
        val labelSep = stringResource(Res.string.about_label_separator)
        SectionTitle(stringResource(Res.string.about_section_software))
        val factRows = PROJECT_FACTS.map { (labelId, valueId) ->
            stringResource(labelId) to stringResource(valueId)
        }
        factRows.forEach { (label, value) ->
            AboutParagraph {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(label) }
                append("$labelSep$value")
            }
        }

        SectionTitle(stringResource(Res.string.about_section_version))
        // 2026-12-15：正文不再展示版本码（用户要求「无需版本码」），只留版本名。
        val versionLine = stringResource(
            Res.string.about_version,
            LocalContainer.current.appVersionName,
        )
        val repoLabel = stringResource(Res.string.about_bullet_repo)
        val licenseLabel = stringResource(Res.string.about_bullet_license)
        val licenseValue = stringResource(Res.string.about_bullet_license_value)
        AboutParagraph { append(versionLine) }
        AboutParagraph {
            append(bullet)
            append(repoLabel)
            appendLink("Depolarization/GIGI2", GITHUB_REPO_URL)
        }
        AboutParagraph {
            append(bullet)
            append(licenseLabel)
            append(licenseValue)
        }
        // 导出字体（思源黑体 Noto Sans CJK SC）许可声明：随本应用关于页一并展示，设置页不再单列说明
        val fontLicense = stringResource(Res.string.font_license_notice)
        AboutParagraph {
            append(bullet)
            append(fontLicense)
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

        SectionTitle(stringResource(Res.string.about_section_tips))
        // AboutParagraph 的 lambda 不是 Composable scope，stringResource 一律先在组合内解析
        USAGE_TIP_IDS.forEach { tipId ->
            val tip = stringResource(tipId)
            AboutParagraph { append("$bullet$tip") }
        }

        SectionTitle(stringResource(Res.string.about_section_deckbuilder))
        DECKBUILDER_TIP_IDS.forEach { tipId ->
            val tip = stringResource(tipId)
            AboutParagraph { append("$bullet$tip") }
        }

        SectionTitle(stringResource(Res.string.about_section_data))
        // V10-E：原写法把一句话拆成 4 段用 FontWeight.Bold 拼，bold 片段在中文（无空格）
        // 下被当成一个不可断行单元，与前后文黏连、换行错乱。改成单一自然句，去掉 bold，
        // 让系统正常按词/字断行。
        val dataStatement = stringResource(Res.string.about_data_statement)
        AboutParagraph { append("$bullet$dataStatement") }
        DATA_SOURCE_BULLET_IDS.forEach { bulletId ->
            val text = stringResource(bulletId)
            AboutParagraph { append("$bullet$text") }
        }

        SectionTitle(stringResource(Res.string.about_section_thanks))
        val thanksIntro = stringResource(Res.string.about_thanks_intro)
        val thanksLink = stringResource(Res.string.about_thanks_link)
        val thanksPeriod = stringResource(Res.string.about_thanks_period)
        val thanksBody = stringResource(Res.string.about_thanks_body)
        AboutParagraph {
            append(thanksIntro)
            appendLink(thanksLink, "https://www.bilibili.com/video/BV1boF5z6E9G")
            append(thanksPeriod)
        }
        AboutParagraph { append(thanksBody) }

        SectionTitle(stringResource(Res.string.about_section_feedback))
        // V40-B：链接不再孤零零挂在句尾，改为「前句 + 链接 + 尾巴」读作一句完整的话
        val feedbackIntro = stringResource(Res.string.about_feedback_hint)
        val feedbackTail = stringResource(Res.string.about_feedback_tail)
        val bilibiliHome = stringResource(Res.string.about_link_bilibili_home)
        AboutParagraph {
            append("$bullet$feedbackIntro")
            appendLink(bilibiliHome, BILIBILI_FEEDBACK_URL)
            append(feedbackTail)
        }
    }

    // 公告逐条确认：只弹队列第一条，「知道了」即记已读，队列自然推进到下一条。
    announcements.firstOrNull()?.let { announcement ->
        AlertDialog(
            onDismissRequest = { viewModel.markAnnouncementRead(announcement.id) },
            title = {
                Text(
                    announcement.title.ifBlank { stringResource(Res.string.about_announcement_title) },
                )
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(announcement.body, style = MaterialTheme.typography.bodyMedium)
                    announcement.url?.takeIf { it.isNotBlank() }?.let { url ->
                        Spacer(Modifier.size(8.dp))
                        Text(
                            stringResource(Res.string.about_announcement_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { openUrl(url) },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.markAnnouncementRead(announcement.id) }) {
                    Text(
                        stringResource(
                            if (announcement.url.isNullOrBlank()) Res.string.about_announcement_ok
                            else Res.string.about_announcement_link,
                        ),
                    )
                }
            },
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
    )
}

@Composable
private fun AboutParagraph(build: AnnotatedString.Builder.() -> Unit) {
    Text(
        text = buildAnnotatedString(build),
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}

private fun AnnotatedString.Builder.appendLink(text: String, url: String) {
    pushLink(LinkAnnotation.Url(url = url))
    withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) { append(text) }
    pop()
}
