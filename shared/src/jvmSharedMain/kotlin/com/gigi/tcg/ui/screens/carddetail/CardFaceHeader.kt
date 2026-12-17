// 详情页每页顶部的卡面头部（v69）：标准 / 自行巧局两页共用同一张标准卡面。
// 视觉与技能图标下载角标同语言：28dp 圆 + surface 底 + 1dp outline + 16dp Download；
// 外层 48dp 触控区。下载事件由 CardDetailContent 注入，和旧卡面页共用同一个 coverDialog。
// 🔴 与技能图标一致：右下角下载角标只是装饰（自身不挂点击事件），点击事件只挂在卡面主体 Box 上；
// 主体点击的 ripple 必须被卡面圆角裁切。

package com.gigi.tcg.ui.screens.carddetail

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.cd_download_card_face
import com.gigi.tcg.shared.generated.cover_title_fallback
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gigi.tcg.data.model.CardBasicInfo
import com.gigi.tcg.ui.components.AppImage

private val CARD_FACE_WIDTH = 168.dp
private const val CARD_ASPECT_RATIO: Float = 7f / 12f
private val DOWNLOAD_BADGE_SIZE = 28.dp
private val DOWNLOAD_TOUCH_SIZE = 48.dp

@Composable
internal fun CardFaceHeader(
    info: CardBasicInfo,
    onDownload: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val name = info.name?.takeIf { it.isNotBlank() }
        ?: stringResource(Res.string.cover_title_fallback)
    val url = info.commonImg?.takeIf { it.isNotBlank() }
        ?: info.goldImg?.takeIf { it.isNotBlank() }
    val canDownload = onDownload != null && url != null
    val downloadLabel = stringResource(Res.string.cd_download_card_face, name)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .width(CARD_FACE_WIDTH)
                .aspectRatio(CARD_ASPECT_RATIO)
                .clip(MaterialTheme.shapes.medium)
                .then(
                    if (canDownload) {
                        Modifier
                            .clickable(
                                onClickLabel = downloadLabel,
                                onClick = { onDownload?.invoke() },
                            )
                            .semantics { contentDescription = downloadLabel }
                    } else {
                        Modifier
                    },
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            ) {
                if (url != null) {
                    AppImage(
                        model = url,
                        contentDescription = name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            if (canDownload) {
                // 参考技能图标：角标仅作下载指示，自身不挂 clickable/semantics
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(DOWNLOAD_TOUCH_SIZE),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        modifier = Modifier.size(DOWNLOAD_BADGE_SIZE),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
