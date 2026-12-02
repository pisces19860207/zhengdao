// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零四十二批 · 形轨.外观统一读数：**单一入口**（980 §五⑤ 的那一刀）。
//
//     appearanceReadingOf(roleId, supplies = 未接线) → AppearanceReading
//
// 一条链路四步，每步只做一件事：
//   ① 收：三源各自供稿（FormAdapter / CastingAdapter / PortraitAdapter），缺谁记谁（SourceGap 带理由）；
//   ② 一条读数都没有 ⇒ **Absent(理由)**（判据 R4：缺源不许返回空默认，也不许给 Present(fields=[])）；
//   ③ 逐字段判：单源⇒SINGLE；两源可比且一致⇒AGREED（取记录最细的那源）；
//      两源可比但不一致⇒**CONFLICT＝判红**（chosen=null，理由里带两侧 file:行）；
//      两源口径不同⇒UNVERIFIED（chosen=null，两值并列，进 needsHuman）；
//   ④ 出 Present：verdict＝RED（有冲突）／HUMAN（有跨口径）／GREEN。
//
// 判定权归属：本函数**只判"两源说的是不是同一件事"**，不判角色美丑、不改任何一源的数据，
// 也不写盘。冲突的最终裁定是人（needsHuman 就是给人看的清单）。
package com.example.zhengdao.baopu.state.appearance

import kotlin.math.abs

/**
 * 外观统一读数的唯一入口。
 *
 * @param roleId 角色 id（空/全空白拒——读数按角色 partition，没角色就没有"这个人的外观"）
 * @param supplies 三源供稿口；缺省＝未接线，此时返回 [AppearanceReading.Absent] 并逐源写明为什么
 */
internal fun appearanceReadingOf(
    roleId: String,
    supplies: AppearanceSupplies = AppearanceSupplies(),
): AppearanceReading {
    require(roleId.isNotBlank()) { "roleId 不许为空：外观读数按角色 partition" }
    val id = roleId.trim()

    val contributions = ArrayList<Contribution>(3)
    when (val form = supplies.form.bodyFor(id)) {
        is SourceSupply.Hit -> contributions.add(FormAdapter.gather(id, form.value))
        is SourceSupply.Miss -> contributions.add(Contribution.Missing(AppearanceSource.FORM, form.reason))
    }
    when (val card = supplies.casting.cardFor(id)) {
        is SourceSupply.Hit -> contributions.add(CastingAdapter.gather(id, card.value))
        is SourceSupply.Miss -> contributions.add(Contribution.Missing(AppearanceSource.CASTING, card.reason))
    }
    when (val portrait = supplies.portrait.portraitFor(id)) {
        is SourceSupply.Hit -> contributions.add(PortraitAdapter.gather(portrait.value))
        is SourceSupply.Miss -> contributions.add(Contribution.Missing(AppearanceSource.PORTRAIT, portrait.reason))
    }

    val gaps = contributions.filterIsInstance<Contribution.Missing>().map { SourceGap(it.source, it.reason) }
    val arrived = contributions.filterIsInstance<Contribution.Ready>()
    val entries = arrived.flatMap { it.entries }
    val omissions = arrived.flatMap { it.omissions }

    if (entries.isEmpty()) return AppearanceReading.Absent(id, absentReason(arrived, gaps, omissions))
    return AppearanceReading.Present(id, resolve(entries), gaps, omissions)
}

/** 按字段表次序出读数（静态行在前、`cast.*` 动态行按 id 排序在后——两跑逐字一致）。 */
private fun resolve(entries: List<Entry>): List<FieldReading> {
    val byField = entries.groupBy { it.fieldId }
    val static = AppearanceCatalog.ALL.map { it.id }.filter { it in byField }
        .map { judge(AppearanceCatalog.spec(it), byField.getValue(it)) }
    val dynamic = byField.keys.filter { it !in AppearanceCatalog.ALL.map { s -> s.id } }.sorted()
        .map { judge(AppearanceCatalog.spec(it), byField.getValue(it)) }
    return static + dynamic
}

/** 一个字段的判定（R2 的全部逻辑就这一处；冲突必给两侧 file:行）。 */
private fun judge(spec: AppearanceFieldSpec, entries: List<Entry>): FieldReading {
    if (entries.size == 1) {
        val only = entries[0]
        return FieldReading(
            spec, FieldStatus.SINGLE, only, entries,
            "仅「${only.source.cn}」供此字段（${only.ref.at()}）",
        )
    }
    val rule = spec.rule
    if (rule is CompareRule.Different) {
        return FieldReading(spec, FieldStatus.UNVERIFIED, null, entries, "两源都有、口径不同、不选边：" + rule.basis)
    }
    val bad = disagreements(rule, entries)
    if (bad.isEmpty()) {
        val pick = finest(entries)
        return FieldReading(
            spec, FieldStatus.AGREED, pick, entries,
            "两源一致（${ruleName(rule)}）；取记录最细的「${pick.source.cn}」（粗细 ${pick.source.granularity}，${pick.ref.at()}）",
        )
    }
    return FieldReading(
        spec, FieldStatus.CONFLICT, null, entries,
        "两源冲突，不许静默取一：" + bad.joinToString("；"),
    )
}

/** 逐条与第一条比；不一致的给出两侧「值@file:行」。 */
private fun disagreements(rule: CompareRule, entries: List<Entry>): List<String> {
    val base = entries[0]
    return entries.drop(1).mapNotNull { other ->
        if (agrees(rule, base, other)) null else "${base.brief()} ↔ ${other.brief()}"
    }
}

/** 同一个尺子下的"算不算一致"。值类型对不上也按不一致算（宁可判红，不许悄悄放过）。 */
private fun agrees(rule: CompareRule, a: Entry, b: Entry): Boolean = when (rule) {
    is CompareRule.Number -> {
        val x = a.value as? AppearanceValue.Num
        val y = b.value as? AppearanceValue.Num
        x != null && y != null && abs(x.value - y.value) <= rule.tolerance
    }
    is CompareRule.Word -> {
        val x = a.value as? AppearanceValue.Word
        val y = b.value as? AppearanceValue.Word
        x != null && y != null && x.text == y.text
    }
    is CompareRule.Different -> false
}

/** 取「记录最细」的那源：粗细降序，同粗细按枚举次序（FORM→CASTING→PORTRAIT）。 */
private fun finest(entries: List<Entry>): Entry =
    entries.sortedWith(compareBy<Entry> { it.source.granularity }.thenBy { it.source.ordinal }).last()

private fun ruleName(rule: CompareRule): String = when (rule) {
    is CompareRule.Number -> "数值容差 ${AppearanceValue.fmt(rule.tolerance)}"
    is CompareRule.Word -> "档名逐字"
    is CompareRule.Different -> "口径不同"
}

/**
 * 缺源理由（R4）：三源皆缺／源到了却零读数，都要说清是谁、为什么。
 * 返回值必非空——Absent 的 init 会再拦一次。
 */
private fun absentReason(
    arrived: List<Contribution.Ready>,
    gaps: List<SourceGap>,
    omissions: List<String>,
): String {
    val gapText = if (gaps.isEmpty()) {
        "无源缺席"
    } else {
        gaps.joinToString("；") { "${it.source.cn}——${it.reason}" }
    }
    val arrivedText =
        if (arrived.isEmpty()) {
            ""
        } else {
            "；到了的源也没供读数：" + arrived.joinToString("；") { "${it.source.cn}（${it.entries.size} 条）" }
        }
    val why = if (omissions.isEmpty()) "；且没留下任何理由" else "；留痕：" + omissions.joinToString("；")
    return "没有一条外观读数：缺源——$gapText$arrivedText$why"
}
