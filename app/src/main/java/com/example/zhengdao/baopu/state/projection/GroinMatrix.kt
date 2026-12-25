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

/** C⑬ 一格聚合四项字段：每项各自保留 Known／None／Absent 与真实 pending。 */
internal data class MatrixPart(
    val fieldKey: String,
    val state: MatrixCellState,
    val value: String,
    val basis: String,
    val pending: String? = null,
)

internal data class MatrixCell(
    val variable: MatrixVariable,
    val state: MatrixCellState,
    val value: String,
    val basis: String,
    val pending: String? = null,
    /** 聚合格（现为 STATE_BUILD）逐子项状态；单值格为空。 */
    val parts: List<MatrixPart> = emptyList(),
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

    /** 票据只来自真实 Absent（含聚合格中逐项 Absent）；None 不出票据，也不替它造票。 */
    fun pendingTickets(): Set<String> = cells.flatMap { cell ->
        listOfNotNull(cell.pending) + cell.parts.mapNotNull { it.pending }
    }.toSet()

    fun partsOf(v: MatrixVariable): List<MatrixPart> = cellOf(v).parts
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

    /**
     * C⑬ 体型·毛发·年龄：四项聚合，但逐项状态必须原样保留——
     * 全 None 就是 NONE（不造 pending:815），部分 Known 不抹掉其余 None/Absent 的票据。
     */
    private fun buildCell(e: GroinEvidence): MatrixCell {
        val v = MatrixVariable.STATE_BUILD
        val parts = listOf(
            part("bodyFat", e.bodyFat),
            part("fatDirection", e.fatDirection),
            part("groinHair", e.groinHair),
            part("groinAge", e.groinAge),
        )
        val known = parts.filter { it.state == MatrixCellState.KNOWN }
        val state = when {
            known.isNotEmpty() -> MatrixCellState.KNOWN
            parts.any { it.state == MatrixCellState.ABSENT } -> MatrixCellState.ABSENT
            else -> MatrixCellState.NONE
        }
        val value = when (state) {
            MatrixCellState.KNOWN -> known.joinToString("·") { it.value }
            MatrixCellState.ABSENT -> "absent"
            MatrixCellState.NONE -> "NONE"
        }
        val basis = parts.joinToString("；") { "${it.fieldKey}:${it.basis}" }
        val pending = if (state == MatrixCellState.ABSENT) parts.firstNotNullOfOrNull { it.pending } else null
        return MatrixCell(v, state, value, basis, pending, parts)
    }

    private fun <T> part(fieldKey: String, f: GroinField<T>): MatrixPart = when (f) {
        is GroinField.Known -> MatrixPart(fieldKey, MatrixCellState.KNOWN, f.value.toString(), f.basis)
        is GroinField.None -> MatrixPart(fieldKey, MatrixCellState.NONE, "NONE", f.note)
        is GroinField.Absent -> MatrixPart(fieldKey, MatrixCellState.ABSENT, "absent", f.why, f.pending)
    }
}
