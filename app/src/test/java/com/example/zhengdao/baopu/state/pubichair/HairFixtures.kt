// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零一十批 · 夹具：一份全绿 F0、五条矛盾组合 CX1–CX5、A1–A4 四条反惯性件。
// 夹具只把「一句话」写成结构，不替判据改错：错的地方原样留着，让判据咬。
package com.example.zhengdao.baopu.state.pubichair

/** 一条矛盾夹具：编号与矛盾表逐字对齐，红必须落在指定代码上。 */
internal data class HairFixtureCase(
    val id: String,
    val claim: HairClaim,
    val code: String,
    val token: String,
)

internal object HairFixtures {

    private const val GREEN_NOTE: String = "毛流顺，疏密不均，逐处记档"
    private const val GREEN_HYGIENE: String = "按日清洗并留体味档"

    /** 三十二格默认表，可逐格覆盖造坏例子。 */
    fun seasonTime(
        note: String = "四季昼夜按相对常态档记",
        overrides: Map<OffsetKey, Offset> = emptyMap(),
    ): Decl<SeasonTimeClaim> = Decl.of(SeasonTimeClaim(HairCatalog.BASE_OFFSETS + overrides, note))

    /** 刺激部位默认按刺激轴排序，不按 sens。 */
    fun trigger(
        sites: List<TriggerSite> = HairCatalog.TRIGGER_ORDER,
        note: String = "按刺激强弱逐处记",
    ): Decl<TriggerClaim> = Decl.of(TriggerClaim(sites, note))

    fun claim(
        density: Decl<DensityGrade> = Decl.of(DensityGrade.MEDIUM),
        shape: Decl<HairShape> = Decl.of(HairShape.NATURAL),
        edge: Decl<EdgeGrade> = Decl.of(EdgeGrade.NATURAL),
        sites: Decl<Set<HairSite>> = Decl.of(HairSite.entries.toSet()),
        odor: Decl<OdorGrade> = Decl.of(OdorGrade.LIGHT),
        seasonTime: Decl<SeasonTimeClaim> = seasonTime(),
        trigger: Decl<TriggerClaim> = trigger(),
        note: String = GREEN_NOTE,
        hygieneNote: String? = GREEN_HYGIENE,
    ): HairClaim = HairClaim.of(
        density = density,
        shape = shape,
        edge = edge,
        sites = sites,
        odor = odor,
        seasonTime = seasonTime,
        trigger = trigger,
        note = note,
        hygieneNote = hygieneNote,
    )

    /** F0：全绿。review() 一条都不出。 */
    val full: HairClaim = claim()

    /** 1120 组合一：密＋倒三角。密度与形状同时给，仍须全绿（两轴正交）。 */
    val denseTriangle: HairClaim = claim(
        density = Decl.of(DensityGrade.DENSE),
        shape = Decl.of(HairShape.INVERTED_TRIANGLE),
    )

    /** 1120 组合二：稀＋自然。 */
    val sparseNatural: HairClaim = claim(
        density = Decl.of(DensityGrade.SPARSE),
        shape = Decl.of(HairShape.NATURAL),
    )

    /** CX1：无毛＋留茬。 */
    val cx1: HairClaim = claim(
        density = Decl.of(DensityGrade.NONE),
        edge = Decl.of(EdgeGrade.STUBBLE),
    )

    /** CX2：剃过＋密。 */
    val cx2: HairClaim = claim(
        density = Decl.of(DensityGrade.DENSE),
        edge = Decl.of(EdgeGrade.SHAVED),
    )

    /** CX3：同句既自然又整齐（「修得整齐」命中 A1 的整齐宣称，边界也声明为整齐）。 */
    val cx3: HairClaim = claim(
        edge = Decl.of(EdgeGrade.TIDY),
        note = "自然生长又修得整齐",
    )

    /** CX4：时令描写写具体度数。 */
    val cx4: HairClaim = claim(
        seasonTime = seasonTime(note = "夏季三十度上下，夜间30度"),
    )

    /** CX5：刺激部位照抄 sens 排序。 */
    val cx5: HairClaim = claim(
        trigger = trigger(sites = HairCatalog.sensOrderedSites()),
    )

    /** 矛盾表五行逐条配夹具，代码取表里的原文，不许测试侧另写一套。 */
    val contradictions: List<HairFixtureCase> = listOf(
        HairFixtureCase("CX1", cx1, HairChecks.C1_NO_STUBBLE, "留茬必然有毛"),
        HairFixtureCase("CX2", cx2, HairChecks.C2_SHAVED_DENSE, "剃是把毛剃掉"),
        HairFixtureCase("CX3", cx3, HairChecks.C3_NATURAL_TIDY, "互斥"),
        HairFixtureCase("CX4", cx4, HairChecks.C4_SEASON_DEGREE, "±1 档"),
        HairFixtureCase("CX5", cx5, HairChecks.C5_SENS_COPY, "两条轴"),
    )

    /** A1：写了「修剪整齐」却没声明边界＝整齐。 */
    val a1: HairClaim = claim(note = "修剪整齐")

    /** A2：只写「下面」，位点只给耻骨阴阜一处。 */
    val a2: HairClaim = claim(
        sites = Decl.of(setOf(HairSite.MONS)),
        note = "只写下面那一块",
    )

    /** A3：形态只给「规整」，卷／顺与疏密不均都没写。 */
    val a3: HairClaim = claim(note = "形态规整")

    /** A4：体味缺档。 */
    val a4: HairClaim = claim(odor = Decl.undeclared())
}
