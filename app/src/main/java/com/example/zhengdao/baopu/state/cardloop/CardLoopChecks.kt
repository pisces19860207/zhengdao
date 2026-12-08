// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百五十批 · 判据（纯函数）：R1 表齐、R4 分流、R3 一致、R5 冻结。
//
// 每条结论一个 code，逐字可断言「红在哪条」。判据只吃观测数据（格表、集合、快照字符串、
// 证据布尔），不复用被测逻辑——所以夹具能喂假证据把每条红臂单独咬出来。
// 三态与 code 的格式沿用 1207 的 [SheetFinding]，不另立一套同义词（R9 的同一口径）。
package com.example.zhengdao.baopu.state.cardloop

import com.example.zhengdao.baopu.state.cardsheet.CharacterSheet
import com.example.zhengdao.baopu.state.cardsheet.SheetFinding
import com.example.zhengdao.baopu.state.cardsheet.SheetVerdict

internal object CardLoopChecks {

    const val CODE_TABLE = "LOOP-R1-TABLE"
    const val CODE_EVIDENCE = "LOOP-R1-EVIDENCE"
    const val CODE_PARTITION = "LOOP-R4-PARTITION"
    const val CODE_FILL_ABSENT = "LOOP-R4-FILL-ABSENT"
    const val CODE_SAME = "LOOP-R3-SAME"
    const val CODE_FROZEN = "LOOP-R5-FROZEN"

    /**
     * R1 映射表齐：盖住全部字段、无空格、每格有话。
     *
     * 「无空格」不是形容词：READ 要有点名的消费者与证据锚；UNWIRED／ABSENT 要有缺席理由。
     * 格自己的 init 已经 require 了这些，这里再判一遍，是为了让判据对**外来格表**也成立
     * （夹具可以造一张缺了理由的假表，不该因为 require 提前抛异常就当成「过」）。
     */
    fun r1Table(cells: List<FieldCell>, allIds: List<String>): List<SheetFinding> {
        val out = mutableListOf<SheetFinding>()
        val got = cells.map { it.fieldId }
        val dup = got.groupingBy { it }.eachCount().filter { it.value > 1 }.keys
        if (dup.isNotEmpty()) out += red(CODE_TABLE, "映射表 id 重复：$dup")
        val missing = allIds.toSet() - got.toSet()
        val extra = got.toSet() - allIds.toSet()
        if (missing.isNotEmpty() || extra.isNotEmpty()) {
            out += red(CODE_TABLE, "映射表与十类字段表不齐：缺 $missing／多 $extra")
        }
        cells.filter { cell -> blanksOf(cell).isNotEmpty() }.forEach { cell ->
            out += red(CODE_TABLE, "字段 ${cell.fieldId} 有空格：${blanksOf(cell)}")
        }
        return out.ifEmpty {
            listOf(ok(CODE_TABLE, "映射表齐：${cells.size} 格，全部点名"))
        }
    }

    private fun blanksOf(cell: FieldCell): List<String> = buildList {
        if (cell.how.isBlank()) add("怎么用")
        when (cell.route) {
            FieldRoute.READ -> {
                if (cell.consumers.isEmpty()) add("消费者")
                if (cell.anchorFile.isBlank() || cell.anchorToken.isBlank()) add("证据锚")
                if (cell.absentWhy.isNotBlank()) add("READ 不该带缺席理由")
            }
            FieldRoute.UNWIRED -> {
                if (cell.consumers.size != 1) add("唯一消费者")
                if (cell.absentWhy.isBlank()) add("为什么还没接")
                if (cell.anchorFile.isBlank()) add("将来该接的文件")
            }
            FieldRoute.ABSENT -> {
                if (cell.consumers.isNotEmpty()) add("ABSENT 不该点名消费者")
                if (cell.absentWhy.isBlank()) add("没人读的理由")
            }
        }
    }

    /**
     * R1 证据：表说「有人读」的必须真有读点，说「没人读」的必须真没有。
     *
     * [hasEvidence] 由调用方给（真源码扫描 or 夹具假件）：判据本身不碰磁盘。
     * 这条是 F1 的另一半——表与源码分家（表说没人读、代码里却在读）必须红。
     */
    fun r1Evidence(cells: List<FieldCell>, hasEvidence: (String) -> Boolean): List<SheetFinding> {
        val out = mutableListOf<SheetFinding>()
        cells.forEach { cell ->
            val ev = hasEvidence(cell.fieldId)
            if (cell.read && !ev) {
                out += red(CODE_EVIDENCE, "字段 ${cell.fieldId} 说有人读，源码里找不到读点（${cell.anchorToken}）")
            }
            if (!cell.read && ev) {
                out += red(
                    CODE_EVIDENCE,
                    "字段 ${cell.fieldId} 表里说没人读，源码里却在读——表与代码分家（映射表漏登读者）",
                )
            }
        }
        val readCount = cells.count { it.read }
        return out.ifEmpty {
            listOf(ok(CODE_EVIDENCE, "证据与表一致：$readCount 格有读点，其余确无读点"))
        }
    }

    /**
     * R4 未映射字段显式 absent：mapped ∪ absent 必须正好是全部字段，且两集不相交；
     * 更要紧的一条——路由为 ABSENT 的格**一格都不许有值**（填了也没人看）。
     */
    fun r4Partition(
        cells: List<FieldCell>,
        mapped: Set<String>,
        absent: Set<String>,
        allIds: List<String>,
    ): List<SheetFinding> {
        val out = mutableListOf<SheetFinding>()
        val all = allIds.toSet()
        val unlabelled = all - mapped - absent
        if (unlabelled.isNotEmpty()) {
            out += red(CODE_PARTITION, "既没填也没标 absent（没人读也没标）：$unlabelled")
        }
        val both = mapped intersect absent
        if (both.isNotEmpty()) out += red(CODE_PARTITION, "既填了又标 absent：$both")
        val stray = (mapped + absent) - all
        if (stray.isNotEmpty()) out += red(CODE_PARTITION, "出现十类表外的字段：$stray")
        val route = cells.associate { it.fieldId to it.route }
        mapped.filter { route[it] == FieldRoute.ABSENT }.forEach {
            out += red(CODE_FILL_ABSENT, "字段 $it 路由是 ABSENT（没人读），却填了值")
        }
        return out.ifEmpty {
            listOf(
                ok(
                    CODE_PARTITION,
                    "分流齐：填 ${mapped.size} 格／显式 absent ${absent.size} 格／共 ${all.size} 格",
                ),
            )
        }
    }

    /** R3 重启一致：两次读到的快照逐字相同。 */
    fun r3Same(left: String, right: String): List<SheetFinding> = if (left == right) {
        listOf(ok(CODE_SAME, "两次读回逐字一致（${left.length} 字符）"))
    } else {
        listOf(red(CODE_SAME, "重启后卡变了：第一处差异「${firstDiff(left, right)}」"))
    }

    /** 第一处差异：只给上下文，不把整张卡倒出来。 */
    private fun firstDiff(left: String, right: String): String {
        val n = minOf(left.length, right.length)
        var i = 0
        while (i < n && left[i] == right[i]) i++
        if (i == n) return if (left.length > right.length) "左侧更长 +${left.length - n}" else "右侧更长 +${right.length - n}"
        val from = maxOf(0, i - 12)
        return "…${left.substring(from, minOf(left.length, i + 12))}｜${right.substring(from, minOf(right.length, i + 12))}…"
    }

    /**
     * R5 冻结后不再随机：卡头必须带着冻结三件（writer／asOf／revision≥1），
     * 且生成器产出的卡还要对得上 seed——对不上就是「重开一次就换了一具身子」。
     */
    fun r5Frozen(sheet: CharacterSheet, seed: Long?): List<SheetFinding> {
        val meta = sheet.meta
        val out = mutableListOf<SheetFinding>()
        if (meta.writer.isNullOrBlank()) out += red(CODE_FROZEN, "卡头缺 writer：这份卡不知道自己是谁写的")
        if (meta.asOf.isNullOrBlank()) out += red(CODE_FROZEN, "卡头缺 asOf：冻结没有日期")
        if (meta.revision < 1) out += red(CODE_FROZEN, "revision=${meta.revision}：不是保存过的卡")
        if (seed != null && meta.seed != seed) {
            out += red(CODE_FROZEN, "卡头 seed=${meta.seed} 与生成 seed=$seed 不符（冻结没冻住）")
        }
        return out.ifEmpty {
            listOf(
                ok(
                    CODE_FROZEN,
                    "冻结在：writer=${meta.writer}｜mode=${meta.mode}｜seed=${meta.seed ?: "无"}" +
                        "｜asOf=${meta.asOf}｜rev=${meta.revision}",
                ),
            )
        }
    }

    /** 汇总：报告与测试共用一句话读数。 */
    fun summary(findings: List<SheetFinding>): String {
        val red = findings.count { it.verdict == SheetVerdict.RED }
        return "判据 ${findings.size} 条｜红 $red｜" + findings.joinToString("；") { it.code }
    }

    private fun red(code: String, why: String) = SheetFinding(SheetVerdict.RED, code, why)

    private fun ok(code: String, why: String) = SheetFinding(SheetVerdict.PASS, code, why)
}
