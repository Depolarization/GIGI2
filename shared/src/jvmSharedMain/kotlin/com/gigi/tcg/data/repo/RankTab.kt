// P1-4a：RankTab 从 :app 的 GigiRepository.kt 里搬出来（同包名 com.gigi.tcg.data.repo，
// 因此 :app 侧所有引用点零改动）。搬家的理由：RankViewModel/RankRoute 迁进 :shared 后
// 需要这个枚举，而它原来跟 GigiRepository 本体同文件（那个文件握着 OkHttp/凭据链，只能在 :app）。

package com.gigi.tcg.data.repo

/** 排行榜 tab：对齐 pageCache.ts fetchRankCached 的 'peak' | 'competition' */
enum class RankTab(val key: String) {
    Peak("peak"),
    Competition("competition"),
}
