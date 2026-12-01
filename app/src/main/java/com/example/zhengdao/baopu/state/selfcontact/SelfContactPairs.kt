// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百六十八批 · 形轨.自接触：部位对表。
// 「谁碰谁」不写死在分支里：目标清单从 660 的代理体**现取**（区＝genital 实例前缀，段＝segments 名），
// 本包不存第二份十三区表、也不存第三份十七段表。表只多记一件事——这一对在本批算不算「可判」。
package com.example.zhengdao.baopu.state.selfcontact

import com.example.zhengdao.baopu.state.form.BodyState

/** 一对可行性的三态：可判 / 本批不判（带理由）/ 目标悬空（带理由）。 */
internal sealed interface PairStatus {
    object Supported : PairStatus
    data class NotInOrder(val reason: String) : PairStatus
    data class UnknownTarget(val reason: String) : PairStatus
}

/** 表里的一行（给报告与覆盖测试用；不带浮点、可逐字节比较）。 */
internal data class PairRow(
    val part: ContactPart,
    val target: ContactTarget,
    val supported: Boolean,
    val note: String,
)

/** 部位对表：规则驱动，目标清单从形体现取。纯函数，零 IO。 */
internal object SelfContactPairs {

    /** 目标 id 的全集（区在前、段在后，各自按名排序；同输入同顺序）。 */
    fun targets(body: BodyState): List<ContactTarget> {
        val zones = body.proxies.genital.map { it.name.substringBefore('.') }.distinct().sorted()
            .map { ContactTarget(TargetKind.ZONE, it) }
        val segments = body.proxies.segments.map { it.name }.distinct().sorted()
            .map { ContactTarget(TargetKind.SEGMENT, it) }
        return zones + segments
    }

    fun statusOf(part: ContactPart, target: ContactTarget, body: BodyState): PairStatus {
        if (!part.judged) {
            return PairStatus.NotInOrder(
                "${part.label}为主动方不在本批：足链与口部子层均未建（派工单 §五–八／§追加），不假装判过",
            )
        }
        return when (target.kind) {
            TargetKind.ZONE -> if (zoneIds(body).contains(target.id)) {
                PairStatus.Supported
            } else {
                PairStatus.UnknownTarget("『${target.id}』不在 660 十三区实例表")
            }
            TargetKind.SEGMENT -> segmentStatus(part, target, body)
        }
    }

    private fun segmentStatus(part: ContactPart, target: ContactTarget, body: BodyState): PairStatus {
        if (body.proxies.segments.none { it.name == target.id }) {
            return PairStatus.UnknownTarget("『${target.id}』不在 660 十七段表")
        }
        val side = part.side
        if (side != null && target.id in setOf("shoulder_$side", "elbow_$side", "wrist_$side")) {
            return PairStatus.NotInOrder(
                "『${target.id}』与主动${part.label}结构相连（同侧臂三段），天然相接不算自接触",
            )
        }
        return PairStatus.Supported
    }

    /** 区 id 唯一来源＝660 代理体实例名（`区.侧` 的前缀）。 */
    fun zoneIds(body: BodyState): Set<String> =
        body.proxies.genital.map { it.name.substringBefore('.') }.toSet()

    /** 全表（主动方×目标全集），给报告与覆盖测试用。 */
    fun rows(body: BodyState): List<PairRow> = ContactPart.entries.flatMap { part ->
        targets(body).map { t ->
            when (val s = statusOf(part, t, body)) {
                is PairStatus.Supported -> PairRow(part, t, true, "本批判")
                is PairStatus.NotInOrder -> PairRow(part, t, false, s.reason)
                is PairStatus.UnknownTarget -> PairRow(part, t, false, s.reason)
            }
        }
    }

    fun supportedRows(body: BodyState): List<PairRow> = rows(body).filter { it.supported }
}
