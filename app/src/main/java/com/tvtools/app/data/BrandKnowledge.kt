package com.tvtools.app.data

import android.content.Context
import org.json.JSONObject

/** 一个品牌的 ADB 调试指南。 */
data class BrandGuide(
    val id: String,
    val name: String,
    val keywords: List<String>,
    val steps: String,
    val tips: List<String>,
)

/** 品牌 ADB 知识库：assets/brand_knowledge.json → 搜索 + 手风琴展示。 */
class BrandKnowledge(private val app: Context) {

    val brands: List<BrandGuide> by lazy {
        runCatching {
            val text = app.assets.open("brand_knowledge.json").bufferedReader().use { it.readText() }
            val root = JSONObject(text)
            val arr = root.getJSONArray("brands")
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val kws = o.optJSONArray("keywords")
                val tips = o.optJSONArray("tips")
                BrandGuide(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    keywords = (0 until (kws?.length() ?: 0)).map { kws.getString(it) },
                    steps = o.optString("steps"),
                    tips = (0 until (tips?.length() ?: 0)).map { tips.getString(it) },
                )
            }
        }.getOrDefault(emptyList())
    }

    /** 品牌名 / id / 关键词 / 正文模糊匹配（忽略大小写）。 */
    fun search(query: String): List<BrandGuide> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return brands
        return brands.filter { g ->
            g.name.lowercase().contains(q) ||
                g.id.contains(q) ||
                g.keywords.any { it.lowercase().contains(q) } ||
                g.steps.lowercase().contains(q) ||
                g.tips.any { it.lowercase().contains(q) }
        }
    }
}