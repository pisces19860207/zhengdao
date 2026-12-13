// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百二十五批 · 文字闸：只拦「拿机制顶替事实」的说法，不评价任何具体写法。
// 词表只在本文件出现，且全部拼接构造——源码门禁不扫本文件（与 810/896 同口径），
// 将来有人误把本文件加进扫描清单时也不会自咬。
//
// 为什么拦这几个词：它们共同的句式是「不交代过程，直接说结果」。
//   余量层要的是「落下来的事实」，一句「按默认」「自然恢复」就把这一层抹了。
package com.example.zhengdao.baopu.state.carryover

internal object CarryoverGuard {

    /** 顶替事实的机制词：缺项写成值、余量写成清零，都从这里漏过去。 */
    private val mechanismWords: List<String> = listOf(
        "按" + "默认",
        "补" + "默认",
        "照旧" + "填",
        "自然" + "恢复",
        "时间" + "久了",
    )

    fun rejectMechanism(text: String) {
        val hit = mechanismWords.firstOrNull { it in text }
        require(hit == null) { "余量要写落下来的事实，不写机制：命中「$hit」" }
    }

    /** 唯一出口前的合检：非空 + 不顶替。 */
    fun requireStated(text: String) {
        require(text.isNotBlank()) { "结论与依据都不许空" }
        rejectMechanism(text)
    }

    /**
     * 渐退依据只对痕迹型强制：写了依据，就说明「为什么这一段可以淡」。
     * 其余类型（体力、汗、衣物）不需要为「恢复」交代理由。
     */
    fun requireBasisWhenTrace(item: ResidueItem, basis: String?) {
        if (item.durability.basisRequired) {
            require(basis != null && basis.isNotBlank()) {
                "痕迹型余量要清掉必须给依据：${item.label}不能没有交代就淡了"
            }
        }
    }
}
