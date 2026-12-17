// 最近查询玩家（2026-12-15）：UID 查询页的本地记录。
//
// 口径（用户拍板，2026-12-16 三轮修订）：
// - 最多 10 条，**混排**（不按账号/服务器隔离）；
// - 只有**查询成功**才写入 —— 查无此人 / 接口失败 / 风控屏蔽不留空壳条目；
// - 同一 UID 再次查询 = 移到首位并刷新快照，不产生第二条；
// - **不提供任何删除操作**（单条删除、长按删除、清空都没有）：这是"最近查过谁"的账本，
//   删掉才是反常操作；上限 10 条由写入时截断保证。
//
// 快照内容（列表卡复刻首页「对手材料」卡，见 PlayerQueryRoute.RecentPlayerCard）：
//   头像 / 昵称 / UID / 段位（名 + 星）/ 天梯分 / 巅峰分 / 查询时间。
// 段位虽然能从天梯分推出来，但仍**落库**：段位阈值表以后若调整，历史卡展示的应是"查询当时
// 的段位"，与当时截图一致，而不是被新阈值重算。
//
// 落盘走 UiPrefsPort（Android = SharedPreferences "deckbuilder_ui"，桌面 = %APPDATA%\GIGI\ui_prefs.properties），
// 整表以一条 JSON 存在单键里：条目少（≤10）、无并发写、格式演进只需 ignoreUnknownKeys。

package com.gigi.tcg.ui.screens.playerquery

import com.gigi.tcg.di.UiPrefsPort
import com.gigi.tcg.domain.getTierStars
import com.gigi.tcg.platform.GigiLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * 一条查询记录：UID 是身份，其余是**查询当时的快照**。
 * 接口拿不到的字段留默认值（0 / 空串），UI 走与首页一致的兜底文案。
 */
@Serializable
data class RecentPlayer(
    val uid: String,
    val nickname: String = "",
    val avatarUrl: String? = null,
    /** 查询时间（毫秒）—— 卡片第三行展示，语义是"我什么时候查的"，不是对局时间 */
    val queriedAt: Long = 0L,
    /** 段位名（黄铜/星银/赤金/影幻）；空串 = 当时无段位（天梯 0 分） */
    val tier: String = "",
    /** 段位星数，配合 [tier] 渲染成「黄铜★★★」 */
    val tierStars: Int = 0,
    val ladderScore: Int = 0,
    val peakScore: Int = 0,
)

/**
 * 记录仓库。构造一次、跨页面共用（宿主是 GigiNavHost，一次组合只有一个实例）。
 *
 * 读写都在内存 [MutableStateFlow] 上做，再同步落盘：偏好文件写失败只记日志不抛
 * （丢一条历史可忍受，打断用户查询不可忍受；口径同 DesktopUiPrefsStore）。
 */
class PlayerQueryHistory(
    private val prefs: UiPrefsPort,
    private val json: Json,
) {
    private val _items = MutableStateFlow(load())
    val items: StateFlow<List<RecentPlayer>> = _items.asStateFlow()

    /**
     * 查询成功后调用：把 [uid] 移到首位并覆盖整份快照，超出上限丢最旧一条。
     *
     * 段位在这里由 [ladderScore] 换算后连同结果一起写死 —— 落库的是**当时的段位**。
     */
    fun record(
        uid: String,
        nickname: String?,
        avatarUrl: String?,
        ladderScore: Int,
        peakScore: Int,
    ) {
        // 天梯 <1 分时 getTierStars 返回空名，正好对应"无段位不占位"的展示口径
        val tierStars = getTierStars(ladderScore)
        val entry = RecentPlayer(
            uid = uid,
            nickname = nickname.orEmpty(),
            avatarUrl = avatarUrl?.takeIf { it.isNotBlank() },
            queriedAt = System.currentTimeMillis(),
            tier = tierStars.tier,
            tierStars = tierStars.stars,
            ladderScore = ladderScore,
            peakScore = peakScore,
        )
        val next = buildList {
            add(entry)
            _items.value.forEach { if (it.uid != uid) add(it) }
        }.take(MAX_ITEMS)
        _items.value = next
        persist(next)
    }

    private fun load(): List<RecentPlayer> {
        val raw = prefs.get(KEY).orEmpty()
        if (raw.isBlank()) return emptyList()
        return try {
            json.decodeFromString<List<RecentPlayer>>(raw)
                .filter { it.uid.length == UID_LENGTH }
                .distinctBy { it.uid }
                .take(MAX_ITEMS)
        } catch (e: Exception) {
            // 格式演进 / 手工改坏文件：按空表处理，不让一条坏记录把页面打挂
            GigiLog.w(TAG, "最近查询记录解析失败，按空处理", e)
            emptyList()
        }
    }

    private fun persist(items: List<RecentPlayer>) {
        try {
            // 显式 serializer：`encodeToString(value)` 那个重载是 StringFormat 的扩展函数，
            // 不额外 import 时会去匹配 `encodeToString(serializer, value)`，编译期就报参数错。
            prefs.put(KEY, json.encodeToString(ListSerializer(RecentPlayer.serializer()), items))
        } catch (e: Exception) {
            GigiLog.w(TAG, "最近查询记录写入失败", e)
        }
    }

    companion object {
        const val TAG: String = "GIGI.PlayerQueryHistory"
        const val KEY: String = "player_query_history"
        const val MAX_ITEMS: Int = 10
        const val UID_LENGTH: Int = 9
    }
}