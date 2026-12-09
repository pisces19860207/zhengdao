// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百二十一批 · 660 → 867 的翻译层：`BodyState` 的七档字段 → `GenitalShapeBlock`。
//
// 1103 把 867 的结论接进了 738 尾部，但块源没有真源（L-2 半档：块里要的七档在 660 没有字段）。
// 本文件就是那段管子：从 660 的 `BodyState` 现取七个档序，按 867 自己的表还原成档，
// 交给 1103 的 `GenitalShapeRuntime`。738 的缝、867 的判据，本文件一行都不改。
//
// 三条纪律：
//   · **不补默认身子**：七轴缺一轴、档序越界、不是整数 ⇒ 整块 null（867 的块七字段全必填，
//     939 的口径是「不许替人预设发育档」——凑六档等于替人认领一具身子）；
//   · **不夹紧**：`LengthTier.of(9)` 会静悄悄夹成末档。所以先在 `ShapeAxis.tierCount` 的区间里核，
//     过了才交 `of()`——此时 `of()` 是恒等，夹紧这条歧路根本走不到（「阈值不许猜」）；
//   · **不改字**：本文件不拼任何一行文本。行由 867 的 `GenitalShapeBlock.line()` 出，
//     挡由 867 的 `GenitalShapeJudge.check()` 判，注入由 1103 的 `lines()` 做。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.baopu.state.form.BodyState
import com.example.zhengdao.baopu.state.form.Sourced
import kotlin.math.floor

/**
 * 七档上身：`BodyState` 的七个 `genital*Tier` → 867 的形状块。
 *
 * 只读、无状态、不读盘、不读时钟：同一份 `BodyState` 跑两遍，块逐字相同。
 */
internal object GenitalShapeFeed {

    /**
     * 唯一入口。七轴全在且都合法 ⇒ 块；否则 null（下游据此一声不出）。
     *
     * 参数收 nullable，是为了让调用点保持 1103 的写法 `current().state?.let { … }` 的等价形态：
     * 没有设定（660 未装配）与七档没写，走的是同一条「不出块」的路，不需要两套分支。
     */
    fun blockOf(state: BodyState?): GenitalShapeBlock? {
        if (state == null) return null
        val length = level(ShapeAxis.LENGTH, state.genitalLengthTier) ?: return null
        val girth = level(ShapeAxis.GIRTH, state.genitalGirthTier) ?: return null
        val curve = level(ShapeAxis.CURVE, state.genitalCurveTier) ?: return null
        val glans = level(ShapeAxis.GLANS, state.genitalGlansShapeTier) ?: return null
        val skin = level(ShapeAxis.SKIN, state.genitalSkinTier) ?: return null
        val puberty = level(ShapeAxis.PUBERTY, state.genitalPubertyTier) ?: return null
        val phase = level(ShapeAxis.PHASE, state.genitalPhaseTier) ?: return null
        return GenitalShapeBlock(
            length = LengthTier.of(length),
            girth = Girth.of(girth),
            curve = CurveTier.of(curve),
            glansShape = GlansShapeTier.of(glans),
            skin = SkinTier.of(skin),
            puberty = PubertyTier.entries[puberty],
            phase = PhaseTier.of(phase),
        )
    }

    /**
     * 一轴的档序：null（没设定）／非有限／非整数／不在 `0 until tierCount` ⇒ null。
     *
     * 档数从 [ShapeAxis.tierCount] 取，不在这里另写 3 或 4——867 改档数，本文件自动跟着改，
     * 不会出现「表里四档、这里还认三档」的第二份真相。
     */
    private fun level(axis: ShapeAxis, s: Sourced?): Int? {
        if (s == null) return null
        val v = s.value
        if (!v.isFinite() || v != floor(v)) return null
        return v.toInt().takeIf { it in 0 until axis.tierCount }
    }

    /**
     * R3 的五处来源注入点（file:行）。形照 1095 的 `AppearanceAssembly.INDEX_ANCHORS`：
     * 行号写死在表里，测试打开磁盘逐行核「第 N 行确实含这段锚文」——文件一漂就红，
     * 免得报告里的 `file:行` 变成三个月后没人敢信的历史快照。
     *
     * 2026-12-08（ci #2432 / emit #583）：1236 在 `CalibrationAssembly.kt` 的 130-141 行补了决定注释，
     * `genitalBodyRoles` 被顶到 391 行 ⇒ 本表这条当场红；按磁盘现状重钉 383 → 391（锚文一字未改）。
     * 2026-12-08（1249）：`install` 里加了 4 行（把持久化的当前作品放回作用域缝），同一文件的两条
     * 注入点一起下移 4 行 ⇒ 重钉 391 → 417、138 → 142（锚文一字未改；这次是**两条一起红**，
     * 单测在第一条红处就抛，别只改先报的那一条）。
     * 2026-12-09（1263）：判据改成「文件＋锚文，该锚文在文件里**全文唯一命中**」——`line`
     * 从此**判据不读**（只留给人看的历史账），上面那些重钉行号的记录不再需要续写。
     * 第 2 条锚文原为 `return state.withGenitalTiers(setting.genital)`：1200 的 `stateOf` 在
     * 同一文件里复制了同一句（236／389 各一处）⇒ 不再唯一，按 1263 ①「锚不独特要换锚」
     * 换成 `loadState` 的签名行（该文件里只此一处）。
     *
     * 为什么是这五处：从「作者在 身体.json 写什么」到「738 尾部出一行」的整条链，
     * 每一段都只留一个点——写进门（JSON 段）、解析成档序、挂到 BodyState、按角色认归属、
     * 交给 738。少一处就是断链，多处一处就是双源。
     */
    val ANCHORS: List<Anchor> = listOf(
        Anchor(
            "作者写的七档（身体.json 的 genitalTiers 段）",
            "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationBodySource.kt",
            164,
            "private fun genital(o: JSONObject): GenitalTierSetting?",
        ),
        Anchor(
            "七档挂上 BodyState（copy 注入，几何不动）",
            "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationBodySource.kt",
            236,
            "fun loadState(root: File?): BodyState?",
        ),
        Anchor(
            "字段本体（七个 genital*Tier）",
            "app/src/main/java/com/example/zhengdao/baopu/state/form/BodyState.kt",
            125,
            "val genitalLengthTier: Sourced? = null,",
        ),
        Anchor(
            "按角色认归属（与 1095 同一份索引）",
            "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationAssembly.kt",
            417,
            "fun genitalBodyRoles(roleIds: () -> Set<String>)",
        ),
        Anchor(
            "交给 1103 的 738 尾部（1103 说的「只改这一个实参」）",
            "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationAssembly.kt",
            142,
            "GenitalShapeRuntime.install({ GenitalShapeFeed.blockOf(current().state) })",
        ),
    )

    /** 一处注入点：谁持有、哪一行（`line` 只给人读，判据不读）、那一行长什么样（`anchor`，判据读）。 */
    internal data class Anchor(
        val what: String,
        val file: String,
        val line: Int,
        val anchor: String,
    )
}
