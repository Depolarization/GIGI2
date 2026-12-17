// 排行榜材料改造的「先看效果」离屏稿（2026-12-16 第六轮，用户说没目测不确定效果）。
// 纯离屏 Skia 渲染，不弹窗、不抢焦点；打完把 PNG 交给用户看，确认口径后再改 RankRoute 本体。
// 这一版画的是**提案**：名次 / 头像 / 昵称+UID / 最右积分，本人行主题色满宽底（Arco 口径）。
package com.gigi.tcg.ui.screens.rank

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.gigi.tcg.ui.theme.GigiTheme
import java.io.File
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class RankRowPreviewProbeTest {

    private val outputDir = File("../build/evidence")

    private data class Mock(val rank: Int, val name: String, val uid: String, val score: Int, val mine: Boolean)

    private val rows = listOf(
        Mock(1, "曦落", "253990148", 2311, false),
        Mock(2, "旅行者", "341408724", 2292, false),
        Mock(47, "Oscuro", "261958214", 1420, true),
        Mock(48, "燕双鹰", "280732282", 1418, false),
    )

    private fun render(widthPx: Int, heightPx: Int, out: String) {
        val scene = ImageComposeScene(width = widthPx, height = heightPx, density = Density(2f)) {
            GigiTheme(darkTheme = true) {
                val scheme = MaterialTheme.colorScheme
                Column(Modifier.fillMaxSize().background(scheme.background)) {
                    rows.forEach { row ->
                        val mine = row.mine
                        val rankColor = when (row.rank) {
                            1 -> Color(0xFFFFD166)
                            2 -> Color(0xFFCFD8DC)
                            3 -> Color(0xFFC98B5B)
                            else -> scheme.onSurfaceVariant
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (mine) {
                                        Modifier.drawBehind {
                                            drawRect(color = scheme.primary.copy(alpha = 0.12f))
                                        }
                                    } else {
                                        Modifier
                                    },
                                )
                                .padding(start = 8.dp, end = 16.dp)
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${row.rank}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = if (row.rank <= 3) FontWeight.Bold else FontWeight.Normal,
                                color = rankColor,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                modifier = Modifier.width(40.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(scheme.surfaceVariant),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = row.name.take(1),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 16.dp),
                            ) {
                                Text(
                                    text = row.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (mine) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = row.uid,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = "${row.score}",
                                // 七轮：积分等宽字体（与 RankRow 本体同口径）
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                                fontWeight = FontWeight.SemiBold,
                                color = if (mine) scheme.primary else scheme.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                    // 对照：改版前那一行（分数 · UID 挤在同一行）
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 8.dp, end = 16.dp)
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Start,
                    ) {
                        Text(
                            "48",
                            style = MaterialTheme.typography.titleMedium,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.width(40.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(scheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) { Text("旧", style = MaterialTheme.typography.bodyMedium) }
                        Column(Modifier.weight(1f).padding(start = 16.dp)) {
                            Text("旧版：积分与 UID 挤在一行", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "1418 · 280732282",
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
        try {
            scene.render(0)
            val image = scene.render()
            val data = requireNotNull(image.encodeToData(EncodedImageFormat.PNG)) { "PNG 编码返回 null" }
            outputDir.mkdirs()
            File(outputDir, out).writeBytes(data.bytes)
        } finally {
            scene.close()
        }
    }

    @Test
    fun `排行榜材料提案离屏渲染`() {
        val ok = runCatching { render(widthPx = 880, heightPx = 660, out = "rank-row-proposal.png") }
        assumeTrue("离屏渲染不可用：${ok.exceptionOrNull()?.message}", ok.isSuccess)
        val file = File(outputDir, "rank-row-proposal.png")
        assertTrue("提案图必须落盘且非空", file.isFile && file.length() > 1024)
    }
}