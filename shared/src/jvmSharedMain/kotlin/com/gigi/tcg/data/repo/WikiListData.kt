package com.gigi.tcg.data.repo

import com.gigi.tcg.data.model.WikiChannelNode
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 图鉴列表响应体（fetchCardWikiList 的 data 形态：{ list?: WikiChannelNode[] }） */
@Serializable
data class WikiListData(
    @SerialName("list") val list: List<WikiChannelNode>? = null,
)
