// 「我的」账户页（V-navigation-v2 起从一级 Tab 改为右上角账号图标进入的全屏页）：
// ①账户（列表/点选切换/添加/登出，复用 LocalAccountActions 的多账号底座）
// ②我的资产（我的卡组 / 卡背图鉴）③设置（关于）。
// 胜冠之试与收藏对局已提成「记录」底栏任务域，本页不再承载记录入口；
// 组牌器已独立为全屏工作区，从桌面 Rail 顶部 / 手机 FAB 进入，不再挂在资产列表里。
// 页内仍只有下拉刷新这一个手动入口（桌面刷新按钮保持移除，见 DesktopInteractionGateTest）。

package com.gigi.tcg.ui.screens.my

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PersonSearch
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.about_update_check
import com.gigi.tcg.shared.generated.account_add
import com.gigi.tcg.shared.generated.account_logout_confirm_title
import com.gigi.tcg.shared.generated.account_logout_item
import com.gigi.tcg.shared.generated.account_logout_message
import com.gigi.tcg.shared.generated.action_cancel
import com.gigi.tcg.shared.generated.action_logout
import com.gigi.tcg.shared.generated.cd_avatar
import com.gigi.tcg.shared.generated.deckbuilder_entry
import com.gigi.tcg.shared.generated.deckconvert_entry
import com.gigi.tcg.shared.generated.my_account_current
import com.gigi.tcg.shared.generated.my_account_subtitle
import com.gigi.tcg.shared.generated.my_cardback_count
import com.gigi.tcg.shared.generated.my_cardback_entry
import com.gigi.tcg.shared.generated.my_deck_entry
import com.gigi.tcg.shared.generated.my_section_accounts
import com.gigi.tcg.shared.generated.my_section_assets
import com.gigi.tcg.shared.generated.my_section_export
import com.gigi.tcg.shared.generated.my_section_download
import com.gigi.tcg.shared.generated.my_section_more
import com.gigi.tcg.shared.generated.query_title
import com.gigi.tcg.shared.generated.my_summary_decks
import com.gigi.tcg.shared.generated.profile_about_entry
import com.gigi.tcg.shared.generated.profile_section_settings
import org.jetbrains.compose.resources.stringResource
import com.gigi.tcg.data.auth.StoredAccount
import com.gigi.tcg.i18n.displayShortName
import com.gigi.tcg.ui.about.UpdateState
import com.gigi.tcg.ui.about.rememberAboutViewModel
import com.gigi.tcg.ui.components.Avatar
import com.gigi.tcg.ui.components.DesktopContentFrame
import com.gigi.tcg.ui.dialogs.about.UpdateCheckHost
import com.gigi.tcg.ui.export.font.FontSettingsViewModel
import com.gigi.tcg.ui.login.LocalAccountActions

// 设计稿 .profile-page 的桌面宽：账户/资产/设置是设置型列表，1200dp 会把行尾摘要甩到屏幕边缘。
private val PROFILE_CONTENT_MAX_WIDTH = 680.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyRoute(
    container: GigiContainer,
    onOpenDeck: () -> Unit,
    onOpenCardBack: () -> Unit,
    onOpenDeckWorkspace: () -> Unit,
    onOpenPlayerQuery: () -> Unit,
    onOpenDeckConvert: () -> Unit,
    onOpenAbout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: MyViewModel = viewModel(key = "my", factory = MyViewModel.factory(container))
    val fontViewModel: FontSettingsViewModel = viewModel(
        key = "font-settings",
        factory = FontSettingsViewModel.factory(container),
    )
    // 更新检查：与「说明」对话框共用同一个 VM（Activity 作用域），结果弹窗由 UpdateCheckHost 托管。
    val aboutViewModel = rememberAboutViewModel(container)
    val updateState by aboutViewModel.updateState.collectAsStateWithLifecycle()
    val checkingUpdate = updateState is UpdateState.Checking
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val activeUid by viewModel.activeUid.collectAsStateWithLifecycle()
    val deckList by viewModel.deckList.collectAsStateWithLifecycle()
    val cardBackList by viewModel.cardBackList.collectAsStateWithLifecycle()
    val actions = LocalAccountActions.current
    var logoutConfirmOpen by remember { mutableStateOf(false) }

    // 进入页面 / 切换账户后拉四组摘要 + 头像回填：**串行错峰**（VM 内部延迟），
    // 不再一次性并发多个私有接口（正中米游社 -500004 保流窗口；口径同首页首刷 runStaggeredFirstLoad）。
    // 🔴 这里不调 `refresh()` 式的全清重载：装载本身是幂等的 —— VM 只在**账户变化**时清空，
    // 页面重入（离开 Composition 后 LaunchedEffect 重启）静默替换缓存值，数字不再闪（用户第 12 项）。
    LaunchedEffect(activeUid) { viewModel.loadAllStaggered() }

    // 🔴 本页没有任何刷新入口（2026-12-16 用户图4）：桌面滚轮会把页面轻微下拉，旧的下拉刷新手势区
    // 就会吐一个转圈；而我的页本来也不需要刷新语义（账户/资产/更多功能/关于都是进出即拉、
    // 切换账户自动重载）。所以这里只留一个普通滚动列表，刷新相关的 VM 字段本页一律不碰。

    // 摘要口径：数据没到 / 列表为空 ⇒ 整段不显示（显示 0 会把「还没拉到」误报成「真的没有」）
    val deckSummary = deckList?.deckList?.size?.takeIf { it > 0 }
        ?.let { stringResource(Res.string.my_summary_decks, it) }
    val cardBacks = cardBackList?.cardBackList.orEmpty()
    val cardBackSummary = cardBacks.takeIf { it.isNotEmpty() }?.let { backs ->
        stringResource(Res.string.my_cardback_count, backs.count { it.hasObtained == true }, backs.size)
    }
    // favouriteMatches 实测恒为 []（未收藏任何一局）⇒ 条数 0 属正常，同样不显示
    // （记录入口已提成底栏任务域，本页不再显示收藏/胜冠摘要）

    DesktopContentFrame(
        modifier = modifier,
        maxWidth = PROFILE_CONTENT_MAX_WIDTH,
    ) {
        // 单个 LazyColumn 就是唯一滚动容器：路由 modifier 只给外层（StateViews 那类把 fillMaxWidth
        // 写在后面的坑不在这条路径上），页面不再包裹任何下拉刷新手势区。
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "accounts") {
                SectionCard(title = stringResource(Res.string.my_section_accounts)) {
                    accounts.forEach { account ->
                        AccountRow(
                            account = account,
                            active = account.uid == activeUid,
                            onSelect = { actions.switchAccount(account.uid) },
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    AddAccountRow(onClick = actions.addAccount)
                    LogoutRow(onClick = { logoutConfirmOpen = true })
                }
            }
            item(key = "assets") {
                SectionCard(title = stringResource(Res.string.my_section_assets)) {
                    EntryRow(
                        label = stringResource(Res.string.my_deck_entry),
                        trailing = deckSummary,
                        onClick = onOpenDeck,
                        leadingIcon = Icons.Outlined.Style,
                    )
                    EntryRow(
                        label = stringResource(Res.string.my_cardback_entry),
                        trailing = cardBackSummary,
                        onClick = onOpenCardBack,
                        leadingIcon = Icons.Outlined.Wallpaper,
                    )
                }
            }
            // 更多功能（2026-12-15 二轮）：组牌器 + 玩家查询。两者都不是「当前屏幕的创建动作」，
            // 不做跨页常驻 FAB / Rail 按钮，统一从这里进独立全屏页。
            item(key = "more") {
                SectionCard(title = stringResource(Res.string.my_section_more)) {
                    EntryRow(
                        label = stringResource(Res.string.deckbuilder_entry),
                        onClick = onOpenDeckWorkspace,
                        leadingIcon = Icons.Outlined.Edit,
                    )
                    EntryRow(
                        label = stringResource(Res.string.query_title),
                        onClick = onOpenPlayerQuery,
                        leadingIcon = Icons.Outlined.PersonSearch,
                    )
                    EntryRow(
                        label = stringResource(Res.string.deckconvert_entry),
                        onClick = onOpenDeckConvert,
                        leadingIcon = Icons.Outlined.SwapHoriz,
                    )
                }
            }
            // 下载卡：角色牌边框 + 行动牌边框（2026-12-19 四项口径）
            item(key = "download") {
                SectionCard(title = stringResource(Res.string.my_section_download)) {
                    CharacterDownloadStyleEntryRow(container.uiPrefs)
                    ActionDownloadStyleEntryRow(container.uiPrefs)
                }
            }
            // 导出卡：角色牌边框 + 行动牌边框 + 字体
            item(key = "export") {
                SectionCard(title = stringResource(Res.string.my_section_export)) {
                    CharacterExportFrameEntryRow(container.uiPrefs)
                    ActionExportFrameEntryRow(container.uiPrefs)
                    FontEntryRow(fontViewModel)
                }
            }
            // 关于卡：只留检查更新 + 说明
            item(key = "settings") {
                SectionCard(title = stringResource(Res.string.profile_section_settings)) {
                    // 检查更新（2026-12-15 从「说明」对话框拆出）：动作条目，不出 chevron；
                    // 不挂版本号副标题（版本名/版本码对检查动作没有信息量，二轮按用户要求去掉）。
                    EntryRow(
                        label = stringResource(Res.string.about_update_check),
                        onClick = aboutViewModel::checkUpdate,
                        leadingIcon = Icons.Outlined.SystemUpdate,
                        showChevron = false,
                        enabled = !checkingUpdate,
                        trailingContent = if (checkingUpdate) {
                            {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                            }
                        } else {
                            null
                        },
                    )
                    EntryRow(
                        label = stringResource(Res.string.profile_about_entry),
                        onClick = onOpenAbout,
                        leadingIcon = Icons.Outlined.Info,
                    )
                }
            }
        }
        UpdateCheckHost(container = container, viewModel = aboutViewModel)
    }

    // 登出确认（与既有顶栏菜单同款对话框，触发点随账号管理迁入本页）
    if (logoutConfirmOpen) {
        AlertDialog(
            onDismissRequest = { logoutConfirmOpen = false },
            title = { Text(stringResource(Res.string.account_logout_confirm_title)) },
            text = { Text(stringResource(Res.string.account_logout_message)) },
            dismissButton = {
                TextButton(onClick = { logoutConfirmOpen = false }) { Text(stringResource(Res.string.action_cancel)) }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        logoutConfirmOpen = false
                        actions.logout()
                    },
                ) { Text(stringResource(Res.string.action_logout)) }
            },
        )
    }
}

/**
 * 账户行头像直径：**48dp**（用户 2026-09-29 拍板，V37-G）。
 * 口径 = M3 `ListItem` 的 **LeadingAvatar** 标准尺寸（列表行首头像），账户行正是列表行；
 * 原 56dp 比行首头像规范大一档，用户报「头像略大」。
 * ⚠️ 首页/统计页资料卡的头像（`PlayerInfoHeader.PLAYER_INFO_AVATAR_DP` = 64dp）是**另一处材料**，
 * 用户只说「我的页面」⇒ 本棒不动它。
 */
internal val MyAccountAvatarSize = 48.dp

/** 分区卡片：M3 filled Card，标题走 primary 色 titleSmall（区块小标题的工程惯例） */
@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = MyRowHorizontalPadding, vertical = 8.dp),
            )
            content()
        }
    }
}

/**
 * 账号行：头像 + 昵称 + 「UID · 服」，当前账户行尾 Check 并禁点（点自己无操作）。
 * V36/2，尺寸与回填口径 V37-G 更新：
 * - 头像走 [StoredAccount.avatar]，直径 [MyAccountAvatarSize]（48dp = M3 ListItem LeadingAvatar）。
 *   该字段由「我的」页装载链对 my_home_page 的回填补齐（V36/2b 引入，V37-G 起**逐账户覆盖全部账户**，
 *   见 MyViewModel.backfillAllAvatars），登录接口的 avatar_url 只是顺带兜住。
 * - 🔴 缺字段/空白（存量未补齐、接口无头像、该账户请求失败）时**保留占位回落**：
 *   [Avatar] 自己画圆形 Person 占位，不留空、不隐藏头像位（行高因此不随回填进度跳动）。
 * - 2026-12-19 用户指示：账户行列表数据不再显示牌手等级，副标题只留 UID · 服；
 *   「我的」页也随之下线只为该字段服务的 basicInfo 拉取。
 */
@Composable
private fun AccountRow(
    account: StoredAccount,
    active: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !active, onClick = onSelect)
            .padding(horizontal = MyRowHorizontalPadding, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(
            url = account.avatar,
            size = MyAccountAvatarSize,
            contentDescription = stringResource(Res.string.cd_avatar),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
        ) {
            Text(
                account.displayName(),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // 分隔符沿用「我的」域既有口径（对局/旬区间也用 " · " 串），不为它单开文案
            Text(
                stringResource(Res.string.my_account_subtitle, account.uid, account.server().displayShortName()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (active) {
            Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = stringResource(Res.string.my_account_current),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** 添加账号行（复用账户系统既有动作 account_add） */
@Composable
private fun AddAccountRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = MyRowHorizontalPadding, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Outlined.Add,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            stringResource(Res.string.account_add),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

/** 退出当前账户行（error 色，触发确认对话框；真正删除动作仍在 AppGate.logout） */
@Composable
private fun LogoutRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = MyRowHorizontalPadding, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.Logout,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
        )
        Text(
            stringResource(Res.string.account_logout_item),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

/**
 * 二级页入口行：文案（可带副标题）+ 弱化摘要（可空）+ 尾部 chevron。
 * 摘要为 null（数据未就绪 / 列表为空）时整段不渲染，行退化成纯文案 —— 一级页不因缺数据出现「0 组」。
 * internal：四个二级页的行组件同源，放开给它们复用（此前 private 导致各页手搓一份）。
 *
 * 2026-12-15 扩展（「检查更新」条目需要）：
 * - [subtitle]：标题下一行的弱化说明（版本名这类「行内属性」，不是行尾摘要）。
 * - [showChevron]：动作用条目不出箭头（「进入某页」才出）。
 * - [trailingContent]：行尾自定义内容槽（检查中转圈），与 [trailing] 互斥使用。
 * - [enabled]：动作进行中禁点（视觉走 disabled 色，不隐藏）。
 */
@Composable
internal fun EntryRow(
    label: String,
    onClick: () -> Unit,
    trailing: String? = null,
    leadingIcon: ImageVector? = null,
    subtitle: String? = null,
    showChevron: Boolean = true,
    enabled: Boolean = true,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val contentColor = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = MyRowHorizontalPadding, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = if (leadingIcon != null) 12.dp else 0.dp),
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                color = contentColor,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (trailing != null) {
            Text(
                trailing,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
        trailingContent?.invoke()
        if (showChevron) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
