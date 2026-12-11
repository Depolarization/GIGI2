// 图鉴页（P0-D / 风险①：桌面 GIF 逐帧）：格子自适应 160dp，静态图走 Coil3，动图走 Skia。
// 🔴 GIF 判定只看 URL 后缀：卡面动图在米游社图床就是 .gif 直链；非 .gif 一律按静态图交给 Coil。

package com.gigi.tcg.ui.p0

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.gigi.tcg.data.model.WikiCardEntry
import com.gigi.tcg.desktop.DesktopAppContainer

@Composable
fun WikiP0Screen(container: DesktopAppContainer) {
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var cards by remember { mutableStateOf<List<WikiCardEntry>>(emptyList()) }
    var reloadKey by remember { mutableStateOf(0) }

    LaunchedEffect(reloadKey) {
        loading = true
        error = null
        runCatching { container.fetchWikiCards() }
            .onSuccess { cards = it }
            .onFailure { error = it.message ?: "加载失败" }
        loading = false
    }

    when {
        loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }

        error != null -> Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("图鉴加载失败：$error", color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { reloadKey++ }) { Text("重试") }
        }

        cards.isEmpty() -> Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("图鉴为空（接口返回 0 条）", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { reloadKey++ }) { Text("重新加载") }
        }

        else -> Column(modifier = Modifier.fillMaxSize()) {
            Text(
                "共 ${cards.size} 条 · 动图走 Skia 逐帧（coil-gif 无桌面实现）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            LazyVerticalGrid(
                columns = GridCells.Adaptive(160.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(cards, key = { it.contentId ?: it.title.hashCode() }) { card ->
                    WikiCardTile(card = card, container = container)
                }
            }
        }
    }
}

@Composable
private fun WikiCardTile(card: WikiCardEntry, container: DesktopAppContainer) {
    val url = card.icon?.takeIf { it.isNotBlank() }
    Column {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            when {
                url == null -> Text("无图", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                url.endsWith(".gif", ignoreCase = true) -> SkiaAnimatedGif(
                    url = url,
                    http = container.http,
                    modifier = Modifier.fillMaxSize().padding(6.dp),
                )
                else -> AsyncImage(
                    model = url,
                    contentDescription = card.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(6.dp),
                )
            }
        }
        Text(
            text = card.title.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}
