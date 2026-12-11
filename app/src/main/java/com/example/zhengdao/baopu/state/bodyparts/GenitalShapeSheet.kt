// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百六十七批 · 唯一机读出口：一条形状读完七档。
//
// 出口只有 [GenitalShapeBlock.line]：一行七档＋层级，构造时与出线时都过 [GenitalShapeGuard]。
// 七个字段全是必填、没有默认值——**本层不设「默认身子」**：默认长短粗细就是在替人认领一具
// 身子（939 的口径：发育档不许替人预设）。缺什么就由装配层如实缺着，不在这里补。
//
// 三级几何（[AssemblyLevel.L3_SURFACE]）在构造处允许存在——判据要能咬到它（S5），
// 但到了出线就会被打回：那一档的档名本来就出不了提示行。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.baopu.injection.InjectionLine
import com.example.zhengdao.baopu.injection.InjectionLineIds
import com.example.zhengdao.baopu.injection.InjectionLines

/**
 * 一条形状读数：五组形态档 ＋ 发育档 ＋ 时相 ＋ 几何层级。
 *
 * 长／粗用 920 的档，皮量用 810 三档的细分，发育档用 939 的四档——全部是**引用**，
 * 本类一个档都不新立（S6：不改 920／848／866 既有字段）。
 */
internal data class GenitalShapeBlock(
    val length: LengthTier,
    val girth: Girth,
    val curve: CurveTier,
    val glansShape: GlansShapeTier,
    val skin: SkinTier,
    val puberty: PubertyTier,
    val phase: PhaseTier,
    val level: AssemblyLevel = AssemblyLevel.CEILING,
    val source: String = GENITAL_SHAPE_SOURCE,
    val asOf: String = GENITAL_SHAPE_AS_OF,
) {
    init {
        require(source.isNotBlank()) { "形状块必须有来源口径" }
        GenitalShapeGuard.rejectDiagnosis(puberty.label)
    }

    /** 某轴此刻落在第几档。组合表与判据都只认这一个读数口。 */
    fun levelOf(axis: ShapeAxis): Int = when (axis) {
        ShapeAxis.LENGTH -> length.level
        ShapeAxis.GIRTH -> girth.level
        ShapeAxis.CURVE -> curve.level
        ShapeAxis.GLANS -> glansShape.level
        ShapeAxis.SKIN -> skin.level
        ShapeAxis.PUBERTY -> puberty.order
        ShapeAxis.PHASE -> phase.level
    }

    /** 七档标签，按 [ShapeAxis] 次序；报告与夹具都从这一处取。 */
    fun labels(): List<String> = ShapeAxis.entries.map { axis -> labelOf(axis) }

    /** 某轴此刻的档名。 */
    fun labelOf(axis: ShapeAxis): String = when (axis) {
        ShapeAxis.LENGTH -> length.label
        ShapeAxis.GIRTH -> girth.label
        ShapeAxis.CURVE -> curve.label
        ShapeAxis.GLANS -> glansShape.label
        ShapeAxis.SKIN -> skin.label
        ShapeAxis.PUBERTY -> puberty.label
        ShapeAxis.PHASE -> phase.label
    }

    /**
     * 唯一出口：一行七档＋层级。
     * 全行过四闸（不许数字、不许单位、不许判词、不许三级几何词）。
     */
    fun line(): String {
        val content = ShapeAxis.entries.joinToString("；") { axis ->
            axis.label + "=" + labelOf(axis)
        } + "；层级=" + level.label + TAIL
        val text = InjectionLines.render(
            listOf(
                InjectionLine(
                    id = InjectionLineIds.GENITAL_SHAPE,
                    title = LINE_HEAD,
                    content = content,
                    source = "867",
                ),
            ),
        ).single()
        GenitalShapeGuard.rejectAll(text)
        return text
    }

    companion object {
        /** 注入行头（738 尾部追加段的身份标记，与 `[比例]`／`[外观]` 并列不冲突）。 */
        const val LINE_HEAD: String = "[下体形状]"

        /** 行尾口径声明：只有 ○，没有数字、没有日期。 */
        const val TAIL: String = "（○本项目约定）"
    }
}
