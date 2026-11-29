// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十九批 · 五维档位目录 + 可闻度查找表（唯一真相）。
//
// 目录在 init 里把「漏维、档序不连续、表项数不符、三态不齐」全部拦下；
// 可闻度在 init 由档序步数一次性生成 324 项 Map，之后运行期只查表、不计算。
package com.example.zhengdao.baopu.state.acoustic

/** 一条可闻度查表的键：五维全齐。 */
internal data class AcousticKey(
    val source: SourceTier,
    val distance: DistanceTier,
    val occlusion: OcclusionTier,
    val reverb: ReverbTier,
    val mask: MaskTier,
) {
    fun line(): String = listOf(source.label, distance.label, occlusion.label, reverb.label, mask.label)
        .joinToString("/")
}

/** 五维档位目录 + 可闻度表。 */
internal object AcousticCatalog {

    val SOURCES: List<SourceTier> = SourceTier.entries
    val DISTANCES: List<DistanceTier> = DistanceTier.entries
    val OCCLUSIONS: List<OcclusionTier> = OcclusionTier.entries
    val REVERBS: List<ReverbTier> = ReverbTier.entries
    val MASKS: List<MaskTier> = MaskTier.entries

    /** 五维档位数，表规模由此推出，不手写 324。 */
    const val DIMENSION_COUNT = 5

    /** 基档：无遮挡/近/干/无掩蔽 = 听得到（level 2）。其余按步数递减。 */
    private const val BASE_LEVEL = 2

    /**
     * 档序步数必须从 0 起、单调不降。允许相邻档共享步数（干与略混响都在基线 0），
     * 因为步数是「降几档」的贡献，不是档的序号——两份共享同一贡献是合法的。
     */
    private fun stepsAreOrdered(steps: List<Int>): Boolean =
        steps.isNotEmpty() && steps.first() == 0 && steps == steps.sorted()

    /** 可闻度表：4×3×3×3×3 = 324 项，由档序步数生成一次。 */
    val AUDIBILITY: Map<AcousticKey, Audibility> = buildMap {
        for (source in SOURCES) {
            for (distance in DISTANCES) {
                for (occlusion in OCCLUSIONS) {
                    for (reverb in REVERBS) {
                        for (mask in MASKS) {
                            val key = AcousticKey(source, distance, occlusion, reverb, mask)
                            val steps = distance.steps + occlusion.steps + reverb.steps + mask.steps
                            put(key, Audibility.of(BASE_LEVEL - steps))
                        }
                    }
                }
            }
        }
    }

    /** 五维档数逐一核对。拆开写，免得 init 块圈复杂度顶到闸。 */
    private fun checkCounts() {
        require(SOURCES.size == SourceTier.COUNT) { "声源维档数不符" }
        require(DISTANCES.size == DistanceTier.COUNT) { "距离维档数不符" }
        require(OCCLUSIONS.size == OcclusionTier.COUNT) { "遮挡维档数不符" }
        require(REVERBS.size == ReverbTier.COUNT) { "混响维档数不符" }
        require(MASKS.size == MaskTier.COUNT) { "掩蔽维档数不符" }
    }

    /** 四档序从 0 起、单调不降。 */
    private fun checkSteps() {
        require(stepsAreOrdered(DISTANCES.map { it.steps })) { "距离档序不合法" }
        require(stepsAreOrdered(OCCLUSIONS.map { it.steps })) { "遮挡档序不合法" }
        require(stepsAreOrdered(REVERBS.map { it.steps })) { "混响档序不合法" }
        require(stepsAreOrdered(MASKS.map { it.steps })) { "掩蔽档序不合法" }
    }

    /** 表规模与三态齐。 */
    private fun checkTable() {
        val expected = SourceTier.COUNT * DistanceTier.COUNT * OcclusionTier.COUNT *
            ReverbTier.COUNT * MaskTier.COUNT
        require(AUDIBILITY.size == expected) { "可闻度表应有 $expected 项，实为 ${AUDIBILITY.size}" }
        require(AUDIBILITY.values.toSet().size == Audibility.COUNT) { "可闻度三态不全" }
    }

    init {
        checkCounts()
        checkSteps()
        checkTable()
    }

    /** 表规模，供判据与测试引用（不手写数字）。 */
    val size: Int get() = AUDIBILITY.size

    /** 唯一读表入口：五维 → 三态。绝不在此处计算。 */
    fun audibilityOf(key: AcousticKey): Audibility = AUDIBILITY.getValue(key)

    /** 可闻度不变量：隔墙 + 近，无论声源/混响/掩蔽，都不许判「听得到」。 */
    fun wallNearNeverAudible(): Boolean = SOURCES.all { source ->
        REVERBS.all { reverb ->
            MASKS.all { mask ->
                audibilityOf(
                    AcousticKey(source, DistanceTier.NEAR, OcclusionTier.WALL, reverb, mask),
                ) != Audibility.AUDIBLE
            }
        }
    }

    /** 三态是否都在表里出现（A4 的结构性保证）。 */
    fun allStatesPresent(): Boolean = AUDIBILITY.values.toSet() == Audibility.entries.toSet()

    /** 真空白档（无遮挡/近/干/无掩蔽）必须「听得到」，否则表整体偏移了。 */
    fun anchorAudible(): Boolean = SOURCES.all { source ->
        audibilityOf(
            AcousticKey(source, DistanceTier.NEAR, OcclusionTier.NONE, ReverbTier.DRY, MaskTier.NONE),
        ) == Audibility.AUDIBLE
    }

    /** 隔门 + 近，无掩蔽无混响时须为「隐约」——F4 的相邻档，防止一刀切。 */
    fun doorNearFaint(): Boolean = SOURCES.all { source ->
        audibilityOf(
            AcousticKey(source, DistanceTier.NEAR, OcclusionTier.DOOR, ReverbTier.DRY, MaskTier.NONE),
        ) == Audibility.FAINT
    }
}
