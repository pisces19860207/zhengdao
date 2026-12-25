// GZAG · 抱朴 · :policy · 第875批（2026-12-25）· 原创纯判定。
//
// §八完整性矩阵：十四变量分四侧（本体 A／覆盖 B／状态 C／观察 D）。
// 字段逐项落到 [GroinEvidence]，不是纸面清单；Absent 格原样带 pending，不补默认。
package com.example.zhengdao.baopu.state.projection

/** 四侧：本体／覆盖／状态／观察。 */
internal enum class MatrixSide(val label: String) {
    BODY("本体"), COVER("覆盖"), STATE("状态"), OBSERVE("观察"),
}

/** 十四变量的稳定机读键（对外可追溯，不随版次改名）。 */
internal enum class MatrixVariable(
    val side: MatrixSide,
    val fieldKey: String,
    val label: String,
    val ticket: String,
) {
    // A 本体侧 ①–⑥
    BODY_SIZE(MatrixSide.BODY, "groinBodySize", "阴茎疲软大小档", "810/814"),
    BODY_ORIENT(MatrixSide.BODY, "groinOrientation", "走向：上翘/平/下垂", "810"),
    BODY_PREPUCE(MatrixSide.BODY, "groinPrepuce", "包皮覆盖位", "804/831"),
    BODY_CONTENT(MatrixSide.BODY, "groinContentTier", "阴囊 contentTier", "730"),
    BODY_SLACK(MatrixSide.BODY, "groinSlackTier", "阴囊 slackTier", "730"),
    BODY_ASYM(MatrixSide.BODY, "groinAsym", "左右不对称", "731/875"),
    // B 覆盖侧 ⑦–⑩
    COVER_PANTS(MatrixSide.COVER, "groinPants", "裤型＋裤腰", "875/881"),
    COVER_LAYERS(MatrixSide.COVER, "groinLayers", "叠层＋各自紧度", "875/881"),
    COVER_FABRIC(MatrixSide.COVER, "groinFabric", "材质（引用687档）", "687"),
    COVER_SEAM(MatrixSide.COVER, "groinSeam", "缝线与裆缝", "875"),
    // C 状态侧 ⑪–⑬
    STATE_ERECT(MatrixSide.STATE, "groinState", "勃起态：软/半勃/硬", "810/868"),
    STATE_THERMAL(MatrixSide.STATE, "groinThermal", "温度与松紧", "730/657"),
    STATE_BUILD(MatrixSide.STATE, "groinFatDir/groinHair/groinAge", "体型·毛发·年龄", "815/807"),
    // D 观察侧 ⑭（归 859，本单只许引用不判）
    OBSERVE_VIEW(MatrixSide.OBSERVE, "groinObserve", "视角·光线（归859）", "859"),
    ;

    companion object {
        const val COUNT = 14
        init { require(entries.size == COUNT) { "完整性矩阵必须恰好十四变量" } }
    }
}

/** 矩阵单格状态。 */
internal enum class MatrixCellState { KNOWN, NONE, ABSENT }

internal data class MatrixCell(
    val variable: MatrixVariable,
    val state: MatrixCellState,
    val value: String,
    val basis: String,
    val pending: String? = null,
)

/** 十四变量四侧矩阵读数。 */
internal data class GroinMatrix(val cells: List<MatrixCell>) {
    init {
        require(cells.map { it.variable } == MatrixVariable.entries) { "矩阵须按十四变量固定顺序齐备" }
    }

    fun cellOf(v: MatrixVariable): MatrixCell = cells.first { it.variable == v }

    fun presentSides(): Set<MatrixSide> =
        cells.filter { it.state == MatrixCellState.KNOWN }.map { it.variable.side }.toSet()

    fun absentCells(): List<MatrixCell> = cells.filter { it.state == MatrixCellState.ABSENT }

    fun pendingTickets(): Set<String> = absentCells().mapNotNull { it.pending }.toSet()
}

/** 矩阵目录自检：十四变量、四侧、字段键唯一、票号非空。 */
internal object GroinMatrixContract {
    fun violations(): List<String> {
        val out = ArrayList<String>()
        if (MatrixVariable.entries.size != MatrixVariable.COUNT) out += "矩阵变量数不是 14"
        if (MatrixSide.entries.size != 4) out += "矩阵侧数不是 4"
        if (MatrixVariable.entries.map { it.fieldKey }.toSet().size != MatrixVariable.COUNT) out += "变量字段键重复"
        MatrixVariable.entries.forEach { v ->
            if (v.ticket.isBlank()) out += "${v.fieldKey} 缺上游票号"
        }
        return out
    }
}

/** 把证据包逐格投影到十四变量矩阵；Absent 原样保留并带 pending。 */
internal object GroinMatrixReader {
    fun read(e: GroinEvidence): GroinMatrix = GroinMatrix(
        listOf(
            cell(MatrixVariable.BODY_SIZE, e.bodyShape),
            cell(MatrixVariable.BODY_ORIENT, e.orientation),
            cell(MatrixVariable.BODY_PREPUCE, e.prepuceCover),
            cell(MatrixVariable.BODY_CONTENT, e.scrotContentTier),
            cell(MatrixVariable.BODY_SLACK, e.scrotSlackTier),
            cell(MatrixVariable.BODY_ASYM, e.groinAsym),
            cell(MatrixVariable.COVER_PANTS, e.groinPants),
            cell(MatrixVariable.COVER_LAYERS, e.groinLayers),
            cell(MatrixVariable.COVER_FABRIC, e.groinFabric),
            cell(MatrixVariable.COVER_SEAM, e.groinSeam),
            cell(MatrixVariable.STATE_ERECT, e.groinState),
            cell(MatrixVariable.STATE_THERMAL, e.groinThermal),
            buildCell(e),
            cell(MatrixVariable.OBSERVE_VIEW, e.groinObserve),
        ),
    )

    private fun <T> cell(v: MatrixVariable, f: GroinField<T>): MatrixCell = when (f) {
        is GroinField.Known -> MatrixCell(v, MatrixCellState.KNOWN, f.value.toString(), f.basis)
        is GroinField.None -> MatrixCell(v, MatrixCellState.NONE, "NONE", f.note)
        is GroinField.Absent -> MatrixCell(v, MatrixCellState.ABSENT, "absent", f.why, f.pending)
    }

    /** C⑬ 体型·毛发·年龄：三项至少一个有据即本格 KNOWN，全缺才 Absent。 */
    private fun buildCell(e: GroinEvidence): MatrixCell {
        val v = MatrixVariable.STATE_BUILD
        val parts = ArrayList<String>()
        if (e.bodyFat is GroinField.Known) parts += "体脂${e.bodyFat.value.label}"
        if (e.fatDirection is GroinField.Known) parts += "方向${e.fatDirection.value.label}"
        if (e.groinHair is GroinField.Known) parts += "毛发${e.groinHair.value.label}"
        if (e.groinAge is GroinField.Known) parts += "年龄${e.groinAge.value.label}"
        return if (parts.isEmpty()) {
            val a = e.bodyFat as? GroinField.Absent
            MatrixCell(v, MatrixCellState.ABSENT, "absent", a?.why ?: "体型·毛发·年龄未给", a?.pending ?: "pending:815")
        } else {
            MatrixCell(v, MatrixCellState.KNOWN, parts.joinToString("·"), "815/807 体型与毛发侧")
        }
    }
}
