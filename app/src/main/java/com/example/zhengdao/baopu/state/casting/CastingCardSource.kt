// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百四十八批 · 852 卡源接线：`roleId → CastingCard` 的生产真源。
//
// 卡源三选一定 A（853 描写抽取）：三处生产注释点名它——
//   CastingRuntime.kt:6-9、BaopuRuntime.kt:532-534、CalibrationAssembly.kt:102-106；
//   852 报告 §五第2条「把自由文本对进封闭档＝文本抽取，那是 853 的活」、第5条「853 → 852 绑卡源」。
// B（设置侧手填角色卡）不存在：设置侧只有模型/通道卡，没有 817 封闭档录入口。
// C（CharBible.traits 解析）不是独立源：traits 自由文本抽档正是 853 的输入形态。
//
// 两种"文本→封闭档"的写法都归口到这里（同属 A，不另起卡源）：
//   · values：作者直接写好的封闭档（如 g.pubicHairSpread 阴毛分布——853 词表未收此维，只能显式声明）；
//   · prose ：作者的角色描写文本 → 853 ProseExtractor 抽成档（prepuce.* / trace.* 等）。
// 同字段两者都在时，显式 values 优先（作者明确写过的不被正文抽取覆盖）。
// 747 连续量→档阈值 ○待核（不猜）：本层不碰 660 数值，只吃作者已写好的字/档。
//
// 硬规十七「缺就 absent」：设定文件缺 / 角色 roleId 空 / 既无 values 又无 prose /
// 853 抽不出档 / 卡构造被 817 拒（表外字段或表外档名）⇒ 该角色不出卡，绝造不出默认卡。
package com.example.zhengdao.baopu.state.casting

import com.example.zhengdao.baopu.state.extract.ProseExtractor
import java.io.File
import org.json.JSONObject

/**
 * 852 卡源的唯一装配处。读盘只在 [cards] 里、由 BaopuRuntime 注入工作区根一次；
 * [parse] 是纯函数，供 JVM 单测直接喂文本，不建临时目录（水闸中性）。
 */
internal object CastingCardSource {

    /** 设定文件落点（与 `身体.json` 同房型：根里没有裸文件，放 抱朴记忆/校准 下）。 */
    const val REL_SPEC = "抱朴记忆/校准/外观描述.json"

    private const val F_CHARACTERS = "characters"
    private const val F_ROLE_ID = "roleId"
    private const val F_PROFILE_ID = "profileId"
    private const val F_IS_MAIN = "isMain"
    private const val F_VALUES = "values"
    private const val F_PROSE = "prose"

    /**
     * 一千一百六十七批 · 设定作用域：
     *   slug 为空 ⇒ 未归作品（旧路径 [REL_SPEC]，兼容读 + 可迁移回执）；
     *   slug 非空 ⇒ 作品域内 `抱朴记忆/作品/<slug>/外观描述.json`，由 WorkScopeGate 闸住，
     *               跨作品路径 / 非法 slug 一律读不到（宁 absent 不跨书取）。
     * 无作品上下文的生产接线走前者——签名不变，1148 判据原样绿。
     */
    fun specFile(root: File?, slug: String?): File? = com.example.zhengdao.baopu.state.workscope.WorkScopeStore.specFile(root, slug)

    /** 设定文件：不存在 ⇒ null（absent，不造默认卡）。无作品上下文 ⇒ 未归作品。 */
    fun specFile(root: File?): File? = specFile(root, null)

    /** 现读设定文件；读不动 / 解析不出 ⇒ 空表。生产唯一入口（无作品上下文 ⇒ 未归作品）。 */
    fun cards(root: File?): List<CastingCard> = cards(root, null)

    /** 按作品读设定：域外一律空表，绝不串到别的作品。 */
    fun cards(root: File?, slug: String?): List<CastingCard> {
        val file = specFile(root, slug) ?: return emptyList()
        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return emptyList()
        return parse(text)
    }

    /**
     * 纯函数：设定 JSON → 卡表。
     * 每个角色独立构造，任一角色坏（表外字段/档名、非法 JSON）只跳这一个，不拖垮整表、不抛进主链。
     * roleId 空 / 既无 values 又无 prose / 抽不出任何档 ⇒ 跳过（缺就 absent）。
     */
    fun parse(json: String): List<CastingCard> {
        val o = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val arr = runCatching { o.optJSONArray(F_CHARACTERS) }.getOrNull() ?: return emptyList()
        val out = ArrayList<CastingCard>()
        for (i in 0 until arr.length()) {
            cardOf(arr.optJSONObject(i) ?: continue)?.let { out += it }
        }
        return out
    }

    /** 单角色 → 卡；roleId 空 / 无档 / 卡被 817 拒 ⇒ null（缺就 absent）。 */
    private fun cardOf(item: JSONObject): CastingCard? {
        val roleId = item.optString(F_ROLE_ID).trim()
        if (roleId.isEmpty()) return null
        val values = valuesOf(item)
        if (values.isEmpty()) return null
        val profileId = item.optString(F_PROFILE_ID).trim().ifEmpty { roleId }
        val isMain = item.optBoolean(F_IS_MAIN, false)
        return runCatching {
            CastingCard(roleId = roleId, profileId = profileId, isMain = isMain, values = values)
        }.getOrNull()
    }

    /** 显式声明档 + 853 描写抽取档（显式优先）；两者皆无 ⇒ 空表。 */
    private fun valuesOf(item: JSONObject): Map<String, List<String>> {
        val values = LinkedHashMap(readValues(item.optJSONObject(F_VALUES)))
        val prose = item.optString(F_PROSE).trim()
        if (prose.isNotEmpty()) {
            ProseExtractor.extract(prose).observedForCheck().forEach { (field, grades) ->
                if (field !in values) values[field] = grades.distinct()
            }
        }
        return values
    }

    /** 字段→档名列表；空数组字段丢弃（CastingCard 也拒空值）。 */
    private fun readValues(o: JSONObject?): Map<String, List<String>> {
        if (o == null) return emptyMap()
        val out = LinkedHashMap<String, List<String>>()
        o.keys().forEach { field ->
            val arr = runCatching { o.optJSONArray(field) }.getOrNull() ?: return@forEach
            val words = ArrayList<String>()
            for (j in 0 until arr.length()) {
                arr.optString(j).trim().takeIf { it.isNotEmpty() }?.let { words += it }
            }
            if (words.isNotEmpty()) out[field] = words.distinct()
        }
        return out
    }
}
