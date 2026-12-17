// 官方图鉴特征同步 + 卡组图识别入口。
//
// 唯一数据源 = cardsquare roles + actions（绝不使用 GIGI「卡牌图鉴」的米游社大百科数据）：
//   1) 目录指纹 = sha256(sorted(kind:id:iconUrl))；
//   2) 特征缓存（20×34 RGB 原始字节，约 1.3MB）按指纹落盘，目录变化时按 id+url 增量复用；
//   3) 图标缺失时并发下载官方缩略图（160×275）并解码算特征；
//   4) 目录 stale 会先 force 刷新一次；识别出现未识别/低置信槽位时强制刷新重建后重试一次（防新卡/改图）。

package com.gigi.tcg.domain.deck.image

import com.gigi.tcg.data.model.CardsquareActionCard
import com.gigi.tcg.data.model.CardsquareRole
import com.gigi.tcg.data.repo.Catalog
import com.gigi.tcg.di.CardsquarePort
import com.gigi.tcg.di.DeckImageImportPort
import com.gigi.tcg.domain.deck.cardThumbUrl
import com.gigi.tcg.platform.GigiLog
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

private const val TAG = "deckImageImport"
private const val CACHE_MAGIC = 0x47494749 // "GIGI"
private const val CACHE_VERSION = 1
private const val CACHE_FILE_NAME = "deck_image_features.bin"
private const val ICON_FETCH_ATTEMPTS = 2
private const val ICON_MIN_BYTES = 500

class DeckImageImporter(
    private val cardsquare: CardsquarePort,
    private val http: OkHttpClient,
    private val cacheDir: Path,
    private val maxWorkers: Int = 8,
    private val decodeBytes: (ByteArray) -> PixelImage? = ::decodeDeckImageBytes,
) : DeckImageImportPort {

    private data class CatalogItem(
        val kind: Int, // 1 role, 2 action
        val id: Int,
        val iconUrl: String?,
        val role: CardsquareRole? = null,
        val action: CardsquareActionCard? = null,
    ) {
        val cacheKey: Long get() = id.toLong() * 4 + kind
    }

    private data class CachedEntry(val kind: Int, val id: Int, val iconUrl: String, val rgb: ByteArray)

    private data class FeatureCacheFile(val fingerprint: String, val entries: Map<Long, CachedEntry>)

    private data class IndexSnapshot(
        val fingerprint: String,
        val index: DeckFeatureIndex,
        val missingCount: Int,
    )

    private val cacheMutex = Mutex()
    @Volatile
    private var memorySnapshot: IndexSnapshot? = null

    override suspend fun recognize(
        imageBytes: ByteArray,
        onProgress: (DeckImageImportProgress) -> Unit,
    ): DeckImageRecognitionResult {
        val image = withContext(Dispatchers.Default) {
            runCatching { decodeBytes(imageBytes) }.getOrNull()
        } ?: return DeckImageRecognitionResult.Failure(DeckImageImportFailure.ImageUnreadable)

        onProgress(DeckImageImportProgress.Recognizing)

        val first = try {
            ensureIndex(forceCatalog = false, onProgress = onProgress)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            GigiLog.w(TAG, "官方目录同步失败", e)
            return DeckImageRecognitionResult.Failure(DeckImageImportFailure.CatalogUnavailable)
        }
        if (first.index.isEmpty) return DeckImageRecognitionResult.Failure(DeckImageImportFailure.CatalogUnavailable)

        var run = withContext(Dispatchers.Default) {
            runCatching { recognizeDeckImage(image, first.index) }.getOrNull()
        }

        // 有未识别 / 低置信槽位：可能是官方新增卡或换图；强制刷新目录并增量重建后重试一次
        if (run == null || run.unresolvedCount > 0 || run.lowConfidenceCount > 0) {
            val refreshed = try {
                ensureIndex(forceCatalog = true, onProgress = onProgress)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                GigiLog.w(TAG, "强制刷新目录失败，沿用首次结果", e)
                null
            }
            if (refreshed != null && refreshed.fingerprint != first.fingerprint && !refreshed.index.isEmpty) {
                val retried = withContext(Dispatchers.Default) {
                    runCatching { recognizeDeckImage(image, refreshed.index) }.getOrNull()
                }
                if (retried != null) run = retried
            }
        }

        if (run == null || (run.roles.isEmpty() && run.actions.isEmpty())) {
            return DeckImageRecognitionResult.Failure(DeckImageImportFailure.NoDeckDetected)
        }
        return run.toSuccess()
    }

    private suspend fun ensureIndex(
        forceCatalog: Boolean,
        onProgress: (DeckImageImportProgress) -> Unit,
    ): IndexSnapshot = cacheMutex.withLock {
        val rolesCatalog = fetchFreshIfStale(forceCatalog) { force -> cardsquare.roles(force) }
        val roleObjects = rolesCatalog.data.roles.orEmpty()
        val roleIds = roleObjects.mapNotNull { it.basic?.itemId }
        if (roleIds.isEmpty()) throw IllegalStateException("官方角色目录为空")
        val actionsCatalog = fetchFreshIfStale(forceCatalog) { force -> cardsquare.actionCards(roleIds, force) }
        val actionObjects = actionsCatalog.data.actions.orEmpty()

        val items = ArrayList<CatalogItem>(roleObjects.size + actionObjects.size)
        roleObjects.forEach { role ->
            val basic = role.basic ?: return@forEach
            val id = basic.itemId ?: return@forEach
            items += CatalogItem(
                kind = 1,
                id = id,
                iconUrl = cardThumbUrl(basic.icon?.takeIf { it.isNotBlank() } ?: basic.iconSmall),
                role = role,
            )
        }
        actionObjects.forEach { action ->
            val basic = action.basic ?: return@forEach
            val id = basic.itemId ?: return@forEach
            items += CatalogItem(
                kind = 2,
                id = id,
                iconUrl = cardThumbUrl(basic.icon?.takeIf { it.isNotBlank() } ?: basic.iconSmall),
                action = action,
            )
        }
        val fingerprint = catalogFingerprint(items)
        val indexable = items.filter { !it.iconUrl.isNullOrBlank() }
        if (indexable.isEmpty()) throw IllegalStateException("官方目录没有可用图标")

        memorySnapshot?.let { snap ->
            if (snap.fingerprint == fingerprint && snap.missingCount == 0) return@withLock snap
        }

        val disk = withContext(Dispatchers.IO) { readCacheFile() }
        val reused = HashMap<Long, ByteArray>()
        if (disk != null) {
            for (item in indexable) {
                val hit = disk.entries[item.cacheKey] ?: continue
                if (hit.iconUrl == item.iconUrl && hit.rgb.size == FEATURE_CHANNELS) {
                    reused[item.cacheKey] = hit.rgb
                }
            }
        }
        val missingItems = indexable.filter { it.cacheKey !in reused }
        val fetched = HashMap<Long, ByteArray>()
        var failedCount = 0
        if (missingItems.isNotEmpty()) {
            onProgress(DeckImageImportProgress.SyncingCatalog(0, missingItems.size))
            val progressDone = AtomicInteger(0)
            coroutineScope {
                val semaphore = Semaphore(maxWorkers)
                val results = missingItems.map { item ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            val rgb = fetchIconFeature(item.iconUrl.orEmpty())
                            if (rgb != null) {
                                val done = progressDone.incrementAndGet()
                                onProgress(DeckImageImportProgress.SyncingCatalog(done, missingItems.size))
                            }
                            item.cacheKey to rgb
                        }
                    }
                }.awaitAll()
                results.forEach { pair ->
                    val key = pair.first
                    val rgb = pair.second
                    if (rgb != null) fetched[key] = rgb else failedCount++
                }
            }
        }

        val allRaw = HashMap<Long, ByteArray>(reused.size + fetched.size)
        allRaw.putAll(reused)
        allRaw.putAll(fetched)
        val complete = failedCount == 0 && allRaw.size == indexable.size

        // 只在有变化或上次不完整时落盘；完整时写当前指纹，不完整时写空指纹（下次仍可复用已下载条目但会重试缺失）
        val upToDate = complete && disk != null && disk.fingerprint == fingerprint && disk.entries.size == allRaw.size
        if (!upToDate && allRaw.isNotEmpty()) {
            val entries = indexable.mapNotNull { item ->
                val rgb = allRaw[item.cacheKey] ?: return@mapNotNull null
                item.cacheKey to CachedEntry(item.kind, item.id, item.iconUrl.orEmpty(), rgb)
            }.toMap()
            writeCacheFile(FeatureCacheFile(if (complete) fingerprint else "", entries))
        }

        val roleById = roleObjects.mapNotNull { r -> r.basic?.itemId?.let { it to r } }.toMap()
        val actionById = actionObjects.mapNotNull { a -> a.basic?.itemId?.let { it to a } }.toMap()
        val roleEntries = ArrayList<IndexedCard>()
        val actionEntries = ArrayList<IndexedCard>()
        withContext(Dispatchers.Default) {
            for (item in indexable) {
                val rgb = allRaw[item.cacheKey] ?: continue
                val feature = normalizeFeature(rgb)
                if (item.kind == 1) {
                    val role = roleById[item.id] ?: item.role ?: continue
                    val basic = role.basic
                    roleEntries += IndexedCard(
                        id = item.id,
                        name = basic?.name,
                        maxCount = basic?.maxCnt ?: 1,
                        feature = feature,
                        role = role,
                    )
                } else {
                    val action = actionById[item.id] ?: item.action ?: continue
                    val basic = action.basic
                    actionEntries += IndexedCard(
                        id = item.id,
                        name = basic?.name,
                        maxCount = basic?.maxCnt ?: 2,
                        feature = feature,
                        action = action,
                    )
                }
            }
        }
        val snapshot = IndexSnapshot(
            fingerprint = fingerprint,
            index = DeckFeatureIndex(roleEntries, actionEntries),
            missingCount = failedCount,
        )
        if (complete) memorySnapshot = snapshot
        GigiLog.i(
            TAG,
            "特征索引就绪：roles=${roleEntries.size} actions=${actionEntries.size} " +
                "reused=${reused.size} fetched=${fetched.size} failed=$failedCount",
        )
        snapshot
    }

    /** 目录 stale 时先 force 刷新一次；force 请求失败则沿用仓库回落（有旧缓存时返回 stale 数据） */
    private suspend fun <T> fetchFreshIfStale(
        forceCatalog: Boolean,
        load: suspend (force: Boolean) -> Catalog<T>,
    ): Catalog<T> {
        val first = load(forceCatalog)
        if (forceCatalog || !first.stale) return first
        return try {
            load(true)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            GigiLog.w(TAG, "目录刷新失败，沿用 stale 缓存", e)
            first
        }
    }

    private suspend fun fetchIconFeature(url: String): ByteArray? {
        if (url.isBlank()) return null
        val normalized = if (url.startsWith("//")) "https:$url" else url
        var lastError: Exception? = null
        for (attempt in 0 until ICON_FETCH_ATTEMPTS) {
            try {
                val request = Request.Builder()
                    .url(normalized)
                    .header("User-Agent", "okhttp/4.12.0")
                    .build()
                val bytes = withContext(Dispatchers.IO) {
                    http.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
                        response.body?.bytes() ?: throw IllegalStateException("empty body")
                    }
                }
                if (bytes.size < ICON_MIN_BYTES) throw IllegalStateException("icon too small: ${bytes.size}")
                val image = withContext(Dispatchers.Default) {
                    runCatching { decodeBytes(bytes) }.getOrNull()
                } ?: throw IllegalStateException("decode icon failed")
                return resampleSlotRgb(
                    image = image,
                    rect = ImageRect(0, 0, image.width, image.height),
                    insetRatio = ICON_INSET_RATIO,
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                lastError = e
                if (attempt + 1 < ICON_FETCH_ATTEMPTS) delay(300L * (attempt + 1))
            }
        }
        GigiLog.w(TAG, "图标下载/解码失败：$normalized", lastError)
        return null
    }

    private fun readCacheFile(): FeatureCacheFile? {
        val file = cacheDir.resolve(CACHE_FILE_NAME).toFile()
        if (!file.isFile) return null
        return runCatching {
            DataInputStream(file.inputStream().buffered()).use { input ->
                if (input.readInt() != CACHE_MAGIC) return null
                if (input.readInt() != CACHE_VERSION) return null
                val fingerprint = input.readUTF()
                val count = input.readInt()
                if (count < 0 || count > 10_000) return null
                val entries = HashMap<Long, CachedEntry>(count)
                repeat(count) {
                    val kind = input.readUnsignedByte()
                    val id = input.readInt()
                    val iconUrl = input.readUTF()
                    val rgb = ByteArray(FEATURE_CHANNELS)
                    input.readFully(rgb)
                    entries[id.toLong() * 4 + kind] = CachedEntry(kind, id, iconUrl, rgb)
                }
                FeatureCacheFile(fingerprint, entries)
            }
        }.onFailure { GigiLog.w(TAG, "读取特征缓存失败", it) }.getOrNull()
    }

    private suspend fun writeCacheFile(cache: FeatureCacheFile) = withContext(Dispatchers.IO) {
        runCatching {
            Files.createDirectories(cacheDir)
            val target = cacheDir.resolve(CACHE_FILE_NAME)
            val tmp = cacheDir.resolve("$CACHE_FILE_NAME.tmp")
            DataOutputStream(Files.newOutputStream(tmp).buffered()).use { out ->
                out.writeInt(CACHE_MAGIC)
                out.writeInt(CACHE_VERSION)
                out.writeUTF(cache.fingerprint)
                out.writeInt(cache.entries.size)
                for (entry in cache.entries.values) {
                    out.writeByte(entry.kind)
                    out.writeInt(entry.id)
                    out.writeUTF(entry.iconUrl)
                    out.write(entry.rgb)
                }
            }
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: Exception) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING)
            }
        }.onFailure { GigiLog.w(TAG, "写入特征缓存失败", it) }
    }

    private fun catalogFingerprint(items: List<CatalogItem>): String {
        val lines = items
            .map { "${it.kind}:${it.id}:${it.iconUrl.orEmpty()}" }
            .sorted()
            .joinToString("\n")
        val digest = MessageDigest.getInstance("SHA-256").digest(lines.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}