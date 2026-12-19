// 登录/添加账户页（设计 §4.5：全屏 Scaffold，非弹窗）—— V27-E 按 M3 重构：
// CenterAlignedTopAppBar（标题按分支：首登「扫码登录」/ 添加账户「添加账户」，
// navigationIcon 返回箭头仅添加账户分支）+ 可滚动单列，区块间距走 M3 阶梯 24dp、
// 卡内 16dp、按钮与说明文字 8dp。落盘编排（PNG、Pictures/GIGI/二维码/、换码后自动删图）
// 收敛在 LoginViewModel.saveQrToAlbum，页面只做展示与 Snackbar 反馈。
// V28-D：① 页底两段说明文本（首登凭据去向 / 添加账户多账户共存）撤出本页——与「关于」
// 对话框重复，正文归 about 段；② 服务器二选一从 FilterChip 换成撑满的 SegmentedButton
// （与保存卡面弹窗的普通/动态切换同款控件，chip 居中悬浮不像一个「开关」）；
// ③ 二维码卡内只放码本身（换码按钮移出卡外），保证码相对卡片四边等距、几何居中。
// V29-B：④ 添加账户页撤掉正文的品牌标题行（顶栏已经是「添加账户」，正文再挂一行是同一句
// 话讲两遍）；⑤ 「保存」「重新生成」改为同款 OutlinedButton 等宽横向并列，失败态不再另起
// 主按钮——两处都是 viewModel.retry，按状态换形态只是让用户重新找按钮；
// ⑥ 按钮下方原先两段灰字（「请扫码并确认登录」+「成功后自动删图」）合并为一句，并入
// login_status_waiting、删 login_qr_autodelete_hint；
// ⑦ 切换服务器不再重新出码（换码只由码自身失效驱动，见 LoginViewModel.selectServer）。
// V33（2026-09-28）：⑧ 拆除服务器二选一控件（SegmentedButton）—— 二维码与服务器无关，
// 服务器归属的正确决策时机在扫码确认之后（LoginViewModel.finalize → 唯一角色自动登录 /
// 多角色 ChooseRole 弹选择）。原控件的信息功能（"支持这两台服"）由二维码下方的
// login_servers_supported 一行说明承接；⑨ 新增 RoleChooserDialog（多角色账号的选择器）。
// V34（2026-09-28）：⑩ RoleChooserDialog 由单选改**多选**（样式对齐统计页导出对话框的
// ExportOptionRow：整行可点 + Checkbox）：默认全选、确认按钮在至少勾一项时可用，
// 勾中的角色逐个登录并保存为多账户（提交顺序 = 候选列表顺序，见 selectedRolesInOrder）；
// 部分失败时对话框带 notice 重现（只列失败项），用户无需重新扫码即可补登。
// 2026-12-19（minimal 收敛）：顶栏改左对齐 TopAppBar（与主壳同源）；二维码从整宽 Card 收成
// 256dp 固定方形块（20dp 圆角 + 12dp 静区）；状态一句居中，服务器范围/自动删图等长说明迁入
// 顶栏 Info 图标打开的说明对话框；操作按状态显隐，
// 按钮改回工程内既有的 FilledTonalButton（保存/失败换码）+ TextButton（等待态换码）wrap-content 小尺寸；
// 换码中给旧码叠遮罩 + 进度环，已扫描/换码中/生成中不显示可点操作。

package com.gigi.tcg.ui.login

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.account_add
import com.gigi.tcg.shared.generated.action_back
import com.gigi.tcg.shared.generated.action_regenerate
import com.gigi.tcg.shared.generated.login_choose_role_confirm
import com.gigi.tcg.shared.generated.login_choose_role_rescan
import com.gigi.tcg.shared.generated.login_choose_role_title
import com.gigi.tcg.shared.generated.login_expired_notice
import com.gigi.tcg.shared.generated.login_qr_image_desc
import com.gigi.tcg.shared.generated.login_qr_save
import com.gigi.tcg.shared.generated.login_qr_scanned_badge
import com.gigi.tcg.shared.generated.login_qr_scanned_confirm
import com.gigi.tcg.shared.generated.login_qr_title
import com.gigi.tcg.shared.generated.login_status_choose_role
import com.gigi.tcg.shared.generated.profile_about_entry
import com.gigi.tcg.shared.generated.login_status_failed
import com.gigi.tcg.shared.generated.login_status_finalizing
import com.gigi.tcg.shared.generated.login_status_generating
import com.gigi.tcg.shared.generated.login_status_join
import com.gigi.tcg.shared.generated.login_status_refreshing
import com.gigi.tcg.shared.generated.login_status_scanned
import com.gigi.tcg.shared.generated.login_status_success
import com.gigi.tcg.shared.generated.login_status_waiting
import com.gigi.tcg.shared.generated.toast_saved_to_album_path
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gigi.tcg.data.auth.AuthFinalizeResult
import com.gigi.tcg.data.ServerId
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.i18n.LocaleStrings
import com.gigi.tcg.i18n.TextKeys
import com.gigi.tcg.ui.docs.DocCenterScreen
import com.gigi.tcg.ui.platform.PlatformBackHandler
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    viewModel: LoginViewModel,
    container: GigiContainer,
    expiredNotice: Boolean = false,
    addAccount: Boolean = false,
    onCancelAddAccount: (() -> Unit)? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val saving by viewModel.qrSaving.collectAsStateWithLifecycle()

    // 「说明」入口：与「我的」页共用同一文档中心（DocCenterScreen），承载服务器范围/自动删图等说明
    var aboutOpen by remember { mutableStateOf(false) }

    // 保存二维码的反馈走本页 Scaffold 的 Snackbar：本页挂在 AppGate 状态机上，
    // 拿不到 NavHost 内 provide 的 LocalToast（首登时 NavHost 根本不在组合里）。
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // 「已保存到相册：%1$s」的带参模板：协程里不能调 stringResource，先在此取原文再替换占位符
    val savedAlbumTemplate = stringResource(Res.string.toast_saved_to_album_path)

    // 添加账户页存在上一级（当前账户主界面）：系统返回键等价顶栏返回；
    // 首登页无上一级，不接管，保持系统默认（退出应用）。
    PlatformBackHandler(enabled = addAccount && onCancelAddAccount != null) {
        onCancelAddAccount?.invoke()
    }

    Scaffold(
        topBar = {
            // 2026-12-19 minimal 收敛：顶栏改左对齐 TopAppBar，与主壳层 GigiNavHost 同源；
            // 返回仍走 navigationIcon 的 IconButton + Outlined 箭头。
            TopAppBar(
                title = {
                    Text(stringResource(if (addAccount) Res.string.account_add else Res.string.login_qr_title))
                },
                navigationIcon = {
                    if (addAccount) {
                        IconButton(onClick = { onCancelAddAccount?.invoke() }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = stringResource(Res.string.action_back),
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { aboutOpen = true }) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = stringResource(Res.string.profile_about_entry),
                        )
                    }
                },
            )
        },
        snackbarHost = {
            // V37-H：与 GigiToast.kt ToastHost 同构，显式传四色槽，不吃 M3 默认回落。
            // M3 1.3.2 深色基线 inverseSurface=#E6E0E9（浅），若走默认则浅底浅字≈1.0:1 夜间不可读。
            val colorScheme = MaterialTheme.colorScheme
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = colorScheme.inverseSurface,
                    contentColor = colorScheme.inverseOnSurface,
                    actionContentColor = colorScheme.inversePrimary,
                    dismissActionContentColor = colorScheme.inverseOnSurface,
                )
            }
        },
    ) { innerPadding ->
        // 单列可滚动，内容限宽 420dp 水平居中；区块只保留「码 → 状态 → 操作」三层，
        // 顶栏下方不再叠居中大标题，避免 1080P 竖屏上码块撑满宽度、按钮像两条横幅。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // ① 服务器级提示：登录失效 / NoRole（error 色，仅在有提示时占位）
                if (expiredNotice || state.notice != null) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (expiredNotice) {
                            NoticeText(stringResource(Res.string.login_expired_notice))
                        }
                        state.notice?.let { NoticeText(it) }
                    }
                    Spacer(Modifier.height(16.dp))
                }

                // ② 二维码块：256dp 固定方形、20dp 圆角，码内容四周留 12dp 静区；
                //    不再套整宽 Card（旧版 345dp 卡 + 313dp 码在竖屏上过于抢眼）。
                QrTile(state)
                Spacer(Modifier.height(20.dp))

                // ③ 状态一句居中、是唯一动态焦点；服务器范围/自动删图等长说明已迁入「说明」对话框。
                Text(
                    statusText(state),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state is LoginUiState.Failed) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )

                // ④ 操作按状态显隐，按钮尺寸/风格统一回工程内 M3 组件：
                //    - Waiting：FilledTonalButton「保存」+ TextButton「刷新」居中并排，wrap-content（默认 40dp 高）；
                //    - Failed：只剩 FilledTonalButton「刷新」（唯一出路，升为 tonal 主动作）；
                //    - Scanned / Refreshing / Checking / Finalizing：不给可点操作，避免干扰当前流程。
                val qrState = state as? LoginUiState.Qr
                val phase = qrState?.phase
                val isFailed = state is LoginUiState.Failed
                val showSave = phase == QrPhase.Waiting
                val showRegenerate = isFailed || phase == QrPhase.Waiting
                if (showSave || showRegenerate) {
                    Spacer(Modifier.height(20.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showSave) {
                            FilledTonalButton(
                                enabled = !saving,
                                onClick = {
                                    scope.launch {
                                        // 协程上下文拿不了 stringResource：模板在组合期取好，协程里只做占位替换
                                        val message = when (val outcome = viewModel.saveQrToAlbum()) {
                                            is QrSaveOutcome.Success ->
                                                savedAlbumTemplate.replace("%1\$s", outcome.albumPath)
                                            is QrSaveOutcome.Failure -> outcome.message
                                            // P2-4：桌面在文件对话框里取消 ⇒ 静默（取消 = 没发生，不弹 Snackbar）
                                            QrSaveOutcome.Cancelled -> null
                                        } ?: return@launch
                                        snackbarHostState.showSnackbar(message)
                                    }
                                },
                            ) {
                                if (saving) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = LocalContentColor.current,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(stringResource(Res.string.login_qr_save))
                            }
                        }
                        if (showRegenerate) {
                            if (isFailed) {
                                FilledTonalButton(onClick = { viewModel.retry() }) {
                                    Text(stringResource(Res.string.action_regenerate))
                                }
                            } else {
                                TextButton(
                                    enabled = !saving,
                                    onClick = { viewModel.retry() },
                                ) {
                                    Text(stringResource(Res.string.action_regenerate))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    // ⑨ 角色选择对话框（V33，V34 改多选）：多角色账号（典型：官服+渠道服各一）时覆盖本页展示候选。
    //    码已确认失效、凭据未写入，用户勾选（默认全选）后逐个登录并保存；「重新扫码」给换账号出口。
    //    部分失败时本态带着 notice 重现（candidates 只列失败项），用户可直接补登失败角色。
    (state as? LoginUiState.ChooseRole)?.let { chooseRole ->
        RoleChooserDialog(
            candidates = chooseRole.candidates,
            notice = chooseRole.notice,
            onConfirm = { viewModel.chooseRoles(it) },
            onRescan = { viewModel.begin() },
        )
    }

    if (aboutOpen) {
        // 全屏覆盖说明页：自带背景与返回；系统返回键先关说明页，不再误触「取消添加账户」
        PlatformBackHandler(enabled = true) { aboutOpen = false }
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            DocCenterScreen(container = container, onBack = { aboutOpen = false })
        }
    }
}

/** 登录失效 / NoRole 等服务器级提示：居中 error 文案（不改按钮布局）。 */
@Composable
private fun NoticeText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** 扫码登录页二维码块边长：256dp 固定方形（不再吃掉整屏宽度），配 20dp 圆角与 12dp 静区。 */
internal val LoginQrTileSize = 256.dp
internal val LoginQrTileCorner = 20.dp
private val LoginQrQuietZone = 12.dp

/**
 * 二维码块：有码时纸面恒白（扫码解码必须高对比，不受深浅主题影响），
 * 占位/失败态走 `surfaceContainerLowest` 槽随主题切换（见 [QrBox] 与 LoginQrPlaceholderContrastTest）。
 */
@Composable
private fun QrTile(state: LoginUiState) {
    val hasQr = state is LoginUiState.Qr
    Box(
        modifier = Modifier
            .size(LoginQrTileSize)
            .clip(RoundedCornerShape(LoginQrTileCorner))
            .background(if (hasQr) Color.White else MaterialTheme.colorScheme.surfaceContainerLowest),
        contentAlignment = Alignment.Center,
    ) {
        QrBox(state)
    }
}

/** 二维码展示框：有码画码（已扫描/换码中叠蒙层）；无码画占位——失败留空、其余显示 loading。
 *  尺寸由父级 [QrTile] 固定方形决定（fillMaxSize）；码四周静区由 Image 的 12dp padding 提供。 */
@Composable
private fun QrBox(state: LoginUiState) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val qr = state as? LoginUiState.Qr
        if (qr != null) {
            Image(
                bitmap = qr.payload,
                contentDescription = stringResource(Res.string.login_qr_image_desc),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(LoginQrQuietZone),
                contentScale = ContentScale.Fit,
            )
            when (qr.phase) {
                QrPhase.Scanned -> {
                    // M3 scrim：半透明黑遮罩 + 白色对勾徽标，明示「已扫、等手机确认」
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.7f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = stringResource(Res.string.login_qr_scanned_badge),
                                tint = Color.White,
                            )
                            Text(
                                stringResource(Res.string.login_qr_scanned_confirm),
                                color = Color.White,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
                QrPhase.Refreshing -> {
                    // 过期换码中：旧码来不及撤下，压一层遮罩 + 白色进度环，避免被误扫
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(32.dp),
                            strokeWidth = 3.dp,
                            color = Color.White,
                        )
                    }
                }
                QrPhase.Waiting -> Unit
            }
        } else {
            // 🔴 V39-H2（G2 审计清单②，仅夜间不达标）：占位底原先**写死** Color.White，
            // 而 CircularProgressIndicator 的前景随主题 ⇒ 夜间浅紫 primary(#D0BCFF) 压白底只有 1.70:1 ✗
            // （白档 6.44 ✓，是"半随主题"的典型错配）。
            // **是否真需白底？判定：不需要。** 依据：① 这个 Box 只在 `qr == null`（生成中/失败）时组合，
            // 与二维码永不同时出现；② 二维码位图自带白像素（LoginViewModel.encodeQrBitmap 把亮模块写成
            // 0xFFFFFFFF，并带 MARGIN=1 静区），扫码所需的白底由位图自己提供，跟容器无关；
            // ③ Failed 态这里是个**空的**白方块，没有任何可扫内容。⇒ 白底纯属观感延续，不是业务约束，
            // 按最小改法换色槽。
            // 改法：底换 `surfaceContainerLowest`（白档恰好 = 0xFFFFFFFF，**白天观感一字不变**；夜档 #0F0D13），
            // 并把前景显式钉成 `primary`——这与 M3 1.3.2 该组件的默认档同值（字节码直证：
            // `ProgressIndicatorDefaults.getCircularColor` → `ProgressIndicatorTokens.ActiveIndicatorColor`
            // = `ColorSchemeKeyTokens.Primary`），写出来是为了让"前景/背景同源"在源码中可见、可测，
            // 照 GigiToast.kt:122 的成对钉死口径。
            // 实测（图标级门槛 3.0，LoginQrPlaceholderContrastTest）：
            //   夜 primary #D0BCFF / onSurface #E6E0E9 × #0F0D13 = 11.33 / 14.90
            //   白 primary #6750A4 / onSurface #1D1B20 × #FFFFFF =  6.44 / 17.07
            //   （改前：夜 1.70 ✗ / 白 6.44 ✓）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(LoginQrTileCorner)),
                contentAlignment = Alignment.Center,
            ) {
                if (state !is LoginUiState.Failed) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun statusText(state: LoginUiState): String = when (state) {
    is LoginUiState.Checking -> stringResource(Res.string.login_status_generating)
    is LoginUiState.Qr -> when (state.phase) {
        QrPhase.Waiting -> stringResource(Res.string.login_status_waiting)
        QrPhase.Scanned -> stringResource(Res.string.login_status_scanned)
        QrPhase.Refreshing -> stringResource(Res.string.login_status_refreshing)
    }
    is LoginUiState.Finalizing -> stringResource(Res.string.login_status_finalizing)
    is LoginUiState.ChooseRole -> stringResource(Res.string.login_status_choose_role)
    is LoginUiState.Failed -> stringResource(Res.string.login_status_failed, state.message)
    is LoginUiState.LoggedIn -> stringResource(Res.string.login_status_success)
}


/**
 * 角色选择对话框（V33 引入，V34 改多选）：该米游社账号绑定了多个可登录角色时展示候选
 * （典型：官服+渠道服各一）。勾选（**默认全选**，与统计页导出多选同一产品决策：主用途是
 * "都要"）后点「登录并保存」→ [LoginViewModel.chooseRoles] 携选中区服逐个完成凭据交换并
 * 落盘为多账户；「重新扫码」→ [LoginViewModel.begin] 换一张码重来（想换账号的场景）。
 *
 * [notice]：部分成功时由 VM 带回（"已保存 N 个账户，M 个失败：原因"，候选此时只列失败项），
 * 帮用户在框内直接补登，不必重新扫码。
 *
 * 🔴 不允许点外部/返回键关闭：此刻凭据已确认但未落盘，必须显式决断（登录 / 重新扫码）
 * 才能离开，静默关闭会让用户以为登录卡死。
 */
@Composable
private fun RoleChooserDialog(
    candidates: List<AuthFinalizeResult.BoundRole>,
    notice: String?,
    onConfirm: (List<AuthFinalizeResult.BoundRole>) -> Unit,
    onRescan: () -> Unit,
) {
    // 默认全选；勾选态以候选为 key —— 部分失败重现对话框（候选变为失败项）时重置为全选，
    // 用户直接确认即可重试全部失败项。
    var selected by remember(candidates) { mutableStateOf(initialRoleSelection(candidates)) }
    AlertDialog(
        onDismissRequest = { /* 不提供隐式关闭：显式登录或重新扫码 */ },
        title = { Text(stringResource(Res.string.login_choose_role_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                notice?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                candidates.forEach { role ->
                    RoleOptionRow(
                        role = role,
                        checked = role.uid in selected,
                        onCheckedChange = { now ->
                            selected = if (now) selected + role.uid else selected - role.uid
                        },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selected.isNotEmpty(),
                onClick = { onConfirm(selectedRolesInOrder(candidates, selected)) },
            ) {
                Text(stringResource(Res.string.login_choose_role_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onRescan) {
                Text(stringResource(Res.string.login_choose_role_rescan))
            }
        },
    )
}

/**
 * 多选项行（V34，样式对齐统计页导出对话框的 ExportOptionRow）：整行可点 + 左 Checkbox、
 * 右两行文案（昵称 + [roleSubtitle]）。Checkbox 自身与整行点击都切换勾选（M3 惯用手势），
 * 不冲突——Checkbox 消费自身点击，行只响应其余区域。
 */
@Composable
private fun RoleOptionRow(
    role: AuthFinalizeResult.BoundRole,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Column(modifier = Modifier.padding(start = 4.dp)) {
            Text(
                role.nickname?.takeIf { it.isNotEmpty() } ?: role.uid,
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                roleSubtitle(role),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * 角色行副标题：「服名 · Lv.N · UID xxxxx」—— 展示数据可直接判别的身份要素，
 * 让用户一眼确认要点哪个号（跟原本"先选服再扫"相比，这里给的是**真实存在的角色**）。
 * 服名优先服务端 region_name，缺失回落本地映射；Lv 缺失则省略该段（"Lv."/UID 为游戏通用写法，不入 i18n）。
 */
internal fun roleSubtitle(role: AuthFinalizeResult.BoundRole): String = listOfNotNull(
    role.regionName?.takeIf { it.isNotEmpty() } ?: serverDisplayNameLiteral(role.region),
    role.level?.let { "Lv.$it" },
    "UID ${role.uid}",
).joinToString(" · ")

/**
 * 非 Compose 上下文的服名（P1-4c）：region 标识符 → 显示名。
 * 走 [TextKeys] 的负合成 id 通道（Android 解析回 server_* 资源 id，桌面回落简中原文），
 * 未知标识符原样返回 —— 宁可多显示一个原始值，也不让副标题凭空少一段。
 */
private fun serverDisplayNameLiteral(id: String): String {
    val server = ServerId.from(id) ?: return id
    val key = if (server == ServerId.Official) TextKeys.SERVER_CN_GF01 else TextKeys.SERVER_CN_QD01
    return TextKeys.text(key)
}

/**
 * 角色选择初始集合（V34 多选）：**默认全选** —— 与统计页导出多选同一产品决策，
 * 主用途是"两个角色都要"（纯函数，JVM 单测钉死）。
 */
internal fun initialRoleSelection(candidates: List<AuthFinalizeResult.BoundRole>): Set<String> =
    candidates.mapTo(LinkedHashSet()) { it.uid }

/**
 * 取勾选中的角色，**按候选列表顺序**输出（= 服务端绑定列表顺序，官服通常在前）——
 * 提交顺序与勾选先后无关，保证 VM 侧"激活账户 = 第一个成功角色"的语义稳定可预期。
 * 纯函数，JVM 单测钉死。
 */
internal fun selectedRolesInOrder(
    candidates: List<AuthFinalizeResult.BoundRole>,
    selected: Set<String>,
): List<AuthFinalizeResult.BoundRole> = candidates.filter { it.uid in selected }
