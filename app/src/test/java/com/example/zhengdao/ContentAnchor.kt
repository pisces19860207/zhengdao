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
 * **作用域**：整份文件原文——注释、字符串字面量都算在内（不剥注释），按不重叠子串计数。
 * 所以片段在注释里被原样引用一次也算重复：这时把表里的片段加长到不再重复，不许放松唯一性。
 *
 * 只做字符串计数，不读行号：插入/删除行不会改变结论，片段被删或被复制才会改变结论。
 * 代价要说清：表里的 line 字段本闸不再核（`SourceRef.line` 运行期仍拼进 `at()` 的理由文本，
 * `INDEX_ANCHORS.line` 已经无人读）⇒ 行号漂了不会再红，改源码的人也不必再回头改表。
 */
object ContentAnchor {

    /** 纯函数：喂源码文本与锚点片段出结论，供正例与负例夹具共用。 */
    fun violations(source: String, anchor: String): List<String> {
        if (anchor.isEmpty()) return listOf("锚点片段为空（没法定位）")
        val found = ArrayList<Int>()
        var from = 0
        while (true) {
            val at = source.indexOf(anchor, from)
            if (at < 0) break
            found += at
            from = at + anchor.length
        }
        return when (found.size) {
            0 -> listOf("没找到锚点片段「$anchor」")
            1 -> emptyList()
            else -> listOf(
                "锚点片段「$anchor」出现 ${found.size} 次" +
                    "（第 ${found.joinToString("、") { lineNumberAt(source, it).toString() }} 行；须恰一次）",
            )
        }
    }

    /** 对仓内相对路径核内容锚；失败信息带路径，便于回查。 */
    fun violationsOf(rel: String, anchor: String): List<String> =
        violations(SrcRoots.find(rel).readText(), anchor).map { "$rel：$it" }

    // ── 回归夹具用的文本工具：只认锚点、不认别的行 ──────────────────────────
    // 夹具自己去认「某行注释」「某行 import」当插入点的话，那些行一改夹具就红——
    // 那正是本批要治的病，不能带进夹具里。

    /** 锚点片段所在行（1 起）。不是恰好一行含它 ⇒ 抛错：夹具前提不成立，后面的对照就不作数。 */
    fun lineOf(source: String, anchor: String): Int {
        val lines = source.lines()
        val hits = lines.indices.filter { anchor in lines[it] }
        check(hits.size == 1) { "夹具前提不成立：含锚点「$anchor」的行有 ${hits.size} 行（须恰 1 行）" }
        return hits[0] + 1
    }

    /** 在锚点那一行的正上方插入 [block]（＝「锚点上方加了 block.size 行」）。 */
    fun insertAbove(source: String, anchor: String, block: List<String>): String {
        val lines = source.lines().toMutableList()
        lines.addAll(lineOf(source, anchor) - 1, block)
        return lines.joinToString("\n")
    }

    /** 删掉锚点那一行（＝「有人把锚点那句删了」）。 */
    fun removeLine(source: String, anchor: String): String {
        val lines = source.lines().toMutableList()
        lines.removeAt(lineOf(source, anchor) - 1)
        return lines.joinToString("\n")
    }

    private fun lineNumberAt(source: String, at: Int): Int = source.substring(0, at).count { it == '\n' } + 1

    /** 老口径（file:行），只在回归对照里用：证明「只有定位语义变了」。 */
    fun oldLineViolations(source: String, line: Int, anchor: String): List<String> {
        val lines = source.lines()
        if (line < 1 || line > lines.size) return listOf("第 $line 行越界（共 ${lines.size} 行）")
        return if (anchor in lines[line - 1]) emptyList() else listOf("第 $line 行不含「$anchor」")
    }
}
