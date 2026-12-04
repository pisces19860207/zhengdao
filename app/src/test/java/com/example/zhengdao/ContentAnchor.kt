// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百二十八批 · 出处锚点从 file:行 改为 file:片段。
//
// 判据内容不变（锚点仍是那条代码），只换「怎么定位」：
// 老口径读 lines[line - 1]，任何插入/删除一行都假红（1103 给 CalibrationAssembly 加 9 行，
// 把 1095 钉在 :221 的锚点顶到 :230，而判据其实仍然成立）；
// 新口径只读片段本身：片段必须在文件里**且只出现一次**。
package com.example.zhengdao

/**
 * 唯一子串锚的纯判据。返回空＝过；缺片段／片段重复＝红。
 *
 * 只做字符串计数，不读行号：插入/删除行不会改变结论，片段被删或被复制才会改变结论。
 */
object ContentAnchor {

    /** 纯函数：喂源码文本与锚点片段出结论，供正例与负例夹具共用。 */
    fun violations(source: String, anchor: String): List<String> {
        if (anchor.isEmpty()) return listOf("锚点片段为空（没法定位）")
        var count = 0
        var from = 0
        while (true) {
            val at = source.indexOf(anchor, from)
            if (at < 0) break
            count++
            from = at + anchor.length
        }
        return when {
            count == 0 -> listOf("没找到锚点片段「$anchor」")
            count > 1 -> listOf("锚点片段「$anchor」出现 $count 次（须恰一次）")
            else -> emptyList()
        }
    }

    /** 对仓内相对路径核内容锚；失败信息带路径，便于回查。 */
    fun violationsOf(rel: String, anchor: String): List<String> =
        violations(SrcRoots.find(rel).readText(), anchor).map { "$rel：$it" }

    /** 老口径（file:行），只在回归对照里用：证明「只有定位语义变了」。 */
    fun oldLineViolations(source: String, line: Int, anchor: String): List<String> {
        val lines = source.lines()
        if (line < 1 || line > lines.size) return listOf("第 $line 行越界（共 ${lines.size} 行）")
        return if (anchor in lines[line - 1]) emptyList() else listOf("第 $line 行不含「$anchor」")
    }
}
