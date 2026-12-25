// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百五十九批 · 内部 3D 真值／外部 2D 呈现（分层原则）· 契约自检与编造审计。
//
// 契约自检（LayerContract）把 859 的硬规矩变成可跑的函数：
//   ① 3D 提供方只许白名单票号；② 2D 每条必须指到两个不同的 3D 量；
//   ③ READY/NOT_READY 与判据出处互锁（未交付不许挂出处＝防假称接线）；
//   ④ 方向只许 3D→2D→文本，反向/跳层一律不算数。
//
// 编造审计（LayerAudit）是 absent 夹具的另一半：拿 3D 真值包重抄一遍账——
// 下游若把缺项编成档位/文本、或把未交付项编成档位、或依据词与真值对不上 ⇒ 判红。
package com.example.zhengdao.baopu.state.layering

/** 审计结论两态：通过／红。 */
internal enum class AuditState(val label: String) {
    PASS("通过"),
    RED("红"),
}

/** 一条审计结论：状态＋稳定代号＋人话细节。 */
internal data class AuditFinding(val state: AuditState, val code: String, val detail: String) {
    fun line(): String = "${state.label}|$code|$detail"
}

/** 契约自检：表驱动目录的静态不变量 ＋ 方向单行。 */
internal object LayerContract {

    /** 3D 提供方白名单：859 点名的六家 ＋ 已交付的 660/860/861（见 TruthProvider KDoc）。 */
    val allowedProviderTickets: Set<String> = setOf("655", "660", "686", "741", "742", "790", "795", "860", "861")

    fun providerTicketAllowed(ticket: String): Boolean = ticket in allowedProviderTickets

    /** 两个 3D 量的配对检查：缺一或相同都是违规（2D 每条必须指到两个 3D 量）。 */
    fun pairProblem(first: TruthQuantity?, second: TruthQuantity?): String? = when {
        first == null || second == null -> "2D 每条必须指到两个 3D 量：量缺位"
        first == second -> "两个 3D 量不能是同一个：${first.label}"
        else -> null
    }

    /** 交付状态与判据出处的互锁：READY 必须有出处；NOT_READY 不许挂出处。 */
    fun readinessProblem(readiness: Readiness, providerRef: String?): String? = when {
        readiness == Readiness.READY && providerRef.isNullOrBlank() -> "READY 项缺判据本体出处"
        readiness == Readiness.NOT_READY && !providerRef.isNullOrBlank() -> "NOT_READY 项不许挂判据出处（防假称接线）"
        else -> null
    }

    /** 逐条对目录与方向做自检；返回空表示全绿。 */
    fun violations(): List<String> {
        val out = ArrayList<String>()
        collectQuantityViolations(out)
        ProjectionKind.entries.forEach { kind -> collectKindViolations(kind, out) }
        collectDirectionViolations(out)
        return out
    }

    /** 目录自检结论：全绿给一条 PASS，有违规逐条给 RED。 */
    fun audit(): List<AuditFinding> {
        val problems = violations()
        if (problems.isEmpty()) {
            return listOf(AuditFinding(AuditState.PASS, "契约自检", "3D 真值 7 量／2D 判据 5 项／方向单向全绿"))
        }
        return problems.map { AuditFinding(AuditState.RED, "契约违规", it) }
    }

    private fun collectQuantityViolations(out: MutableList<String>) {
        TruthQuantity.entries.forEach { quantity ->
            if (quantity.providers.isEmpty()) out += "3D 量 ${quantity.label} 没有提供方"
            quantity.providers.filter { !providerTicketAllowed(it.ticket) }.forEach { provider ->
                out += "3D 量 ${quantity.label} 挂了白名单外提供方 ${provider.ticket}"
            }
        }
    }

    private fun collectKindViolations(kind: ProjectionKind, out: MutableList<String>) {
        pairProblem(kind.first, kind.second)?.let { out += "${kind.label}：$it" }
        readinessProblem(kind.readiness, kind.providerRef)?.let { out += "${kind.label}：$it" }
        if (kind.readiness == Readiness.NOT_READY && kind.allowedWords.isNotEmpty()) {
            out += "${kind.label}：未交付项不该有档位词表"
        }
        if (kind.readiness == Readiness.READY && kind.allowedWords.isEmpty()) {
            out += "${kind.label}：已交付项缺档位词表"
        }
    }

    private fun collectDirectionViolations(out: MutableList<String>) {
        if (!Layer.TRUTH_3D.mayFeed(Layer.PROJECTION_2D) || !Layer.PROJECTION_2D.mayFeed(Layer.TEXT)) {
            out += "正向流缺边：3D→2D 或 2D→文本"
        }
        val illegal = listOf(
            Layer.PROJECTION_2D.mayFeed(Layer.TRUTH_3D),
            Layer.TEXT.mayFeed(Layer.PROJECTION_2D),
            Layer.TEXT.mayFeed(Layer.TRUTH_3D),
            Layer.TRUTH_3D.mayFeed(Layer.TEXT),
        )
        if (illegal.any { it }) out += "出现反向或跳层边：3D→2D→文本必须单向"
    }
}

/**
 * 编造审计：拿 3D 真值包复核一条 2D／文本读数是否名副其实。
 *
 * 缺项被编成档位、未交付项被编成档位/缺项、依据词与真值对不上——都判红，不做任何修补。
 */
internal object LayerAudit {

    fun auditProjection(reading: ProjectionReading, truth: TruthBundle): AuditFinding {
        val kind = reading.kind
        if (kind.readiness == Readiness.NOT_READY) {
            return auditNotReady(kind, reading is ProjectionReading.NotReady, reading.line())
        }
        if (reading is ProjectionReading.NotReady) {
            return red("已交付项谎称NOT_READY", "${kind.label}（${kind.ticket}）已交付，却给了：${reading.line()}")
        }
        val missingActual = actualMissing(kind, truth)
        return when (reading) {
            is ProjectionReading.Graded -> auditGraded2d(reading, truth)
            is ProjectionReading.Absent -> auditAbsent2d(reading, missingActual)
            is ProjectionReading.Refused -> auditRefused2d(reading, missingActual)
            is ProjectionReading.NotReady -> red("已交付项谎称NOT_READY", kind.label)
        }
    }

    fun auditText(reading: TextReading, truth: TruthBundle): AuditFinding {
        val kind = reading.projectionKind
        if (kind.readiness == Readiness.NOT_READY) {
            return auditNotReady(kind, reading is TextReading.NotReady, reading.line(), prefix = "文本")
        }
        if (reading is TextReading.NotReady) {
            return red("文本谎称NOT_READY", "${kind.label}（${kind.ticket}）已交付，却给了：${reading.line()}")
        }
        val missingActual = actualMissing(kind, truth)
        return when (reading) {
            is TextReading.Graded -> auditGradedText(reading, truth)
            is TextReading.Absent -> auditAbsentText(reading, missingActual)
            is TextReading.Refused -> auditRefusedText(reading, missingActual)
            is TextReading.NotReady -> red("文本谎称NOT_READY", kind.label)
        }
    }

    private fun actualMissing(kind: ProjectionKind, truth: TruthBundle): List<TruthQuantity> =
        listOf(kind.first, kind.second).filter { truth.readingOf(it) is TruthReading.Absent }

    private fun auditNotReady(
        kind: ProjectionKind,
        isNotReady: Boolean,
        line: String,
        prefix: String = "2D",
    ): AuditFinding = if (isNotReady) {
        pass("未交付项如实NOT_READY", kind.label)
    } else {
        red("${prefix}编造未交付项", "${kind.label}（${kind.ticket}）未交付，却给了：$line")
    }

    private fun auditGraded2d(graded: ProjectionReading.Graded, truth: TruthBundle): AuditFinding {
        traceProblem(graded.trace, truth, graded.word)?.let { return red("缺项被编成档位", it) }
        return pass("2D档位对得上两个3D量", graded.line())
    }

    private fun auditAbsent2d(absent: ProjectionReading.Absent, missingActual: List<TruthQuantity>): AuditFinding {
        if (missingActual.isEmpty()) return red("3D有据却报缺项", absent.line())
        if (absent.missing.toSet() != missingActual.toSet()) return red("缺项名单不实", absent.line())
        return pass("缺项如实下传", absent.line())
    }

    private fun auditRefused2d(refused: ProjectionReading.Refused, missingActual: List<TruthQuantity>): AuditFinding =
        if (missingActual.isEmpty()) pass("拒绝判读有据", refused.line())
        else red("缺项被编成拒绝", "${refused.line()}（实际缺：${missingActual.map { it.label }}）")

    private fun auditGradedText(graded: TextReading.Graded, truth: TruthBundle): AuditFinding {
        traceProblem(graded.trace, truth, graded.word)?.let { return red("文本编造", it) }
        return pass("文本对得上两个3D量", graded.line())
    }

    private fun auditAbsentText(absent: TextReading.Absent, missingActual: List<TruthQuantity>): AuditFinding {
        if (missingActual.isEmpty()) return red("文本把有据报成缺项", absent.line())
        if (absent.missing.toSet() != missingActual.toSet()) return red("文本缺项名单不实", absent.line())
        return pass("文本缺项如实下传", absent.line())
    }

    private fun auditRefusedText(refused: TextReading.Refused, missingActual: List<TruthQuantity>): AuditFinding =
        if (missingActual.isEmpty()) pass("文本拒绝有据", refused.line())
        else red("文本把缺项编成拒绝", refused.line())

    /** 追溯对逐条与 3D 真值对账：缺项、出处不符、依据不符，任一即返回问题描述。 */
    private fun traceProblem(trace: TracePair, truth: TruthBundle, word: String): String? {
        for (ref in listOf(trace.first, trace.second)) {
            val reading = truth.readingOf(ref.quantity)
            if (reading !is TruthReading.Present) {
                return "${ref.quantity.label} 缺项，却被编成「$word」"
            }
            if (truth.providerOf(ref.quantity) != ref.provider) {
                return "${ref.quantity.label} 出处应为 ${truth.providerOf(ref.quantity)?.ticket}，实为 ${ref.provider.ticket}"
            }
            if (reading.basis != ref.basis) {
                return "${ref.quantity.label} 依据应为「${reading.basis}」，实为「${ref.basis}」"
            }
        }
        return null
    }

    private fun pass(code: String, detail: String): AuditFinding = AuditFinding(AuditState.PASS, code, detail)

    private fun red(code: String, detail: String): AuditFinding = AuditFinding(AuditState.RED, code, detail)
}
