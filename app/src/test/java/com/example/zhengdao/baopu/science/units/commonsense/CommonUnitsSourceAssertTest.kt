// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百六十批 · 源码断言（R1）：常识量值换算必须**走 981**，不许手写乘除常量。
// 带牙自检：注入 `666.67 *` 后闸必须咬中（否则判据恒真）。
package com.example.zhengdao.baopu.science.units.commonsense

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertTrue
import org.junit.Test

class CommonUnitsSourceAssertTest {

    private val rel = "app/src/main/java/com/example/zhengdao/baopu/science/units/commonsense/CommonUnits.kt"

    private fun rawSource(): String = SrcRoots.find(rel).readText()

    /** 剥行注释/块注释（注释里可能引用「666.67」做说明，不参与判据）。 */
    private fun codeOf(src: String): String = src
        .replace(Regex("//[^\n]*"), "")
        .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")

    /** 手写乘除常量黑名单：任何命中都说明没走 981、自己写了换算因子。 */
    private fun hitsHandWrittenFactor(code: String): List<String> {
        val banned = listOf("666.67", "666.66", "* 666", "*666")
        return banned.filter { it in code }
    }

    @Test
    fun `R1_换算源码不含手写乘除常量`() {
        val code = codeOf(rawSource())
        val hits = hitsHandWrittenFactor(code)
        assertTrue("CommonUnits.kt 出现手写换算常量：$hits（必须走 981，不许 666.67 这类写死乘除）", hits.isEmpty())
    }

    @Test
    fun `R1_换算源码真调用981_UnitSystem`() {
        val code = codeOf(rawSource())
        assertTrue("必须引用 UnitSystem（走 981）", "UnitSystem." in code)
        assertTrue("长度公制端点须经 981 mToCm", "UnitSystem.mToCm" in code)
        assertTrue("长度公制端点须经 981 mToMm", "UnitSystem.mToMm" in code)
        assertTrue("质量公制端点须经 981 kgToG", "UnitSystem.kgToG" in code)
    }

    @Test
    fun `R1_亩值由丈尺链派生_不写死666点67`() {
        val code = codeOf(rawSource())
        assertTrue("1 亩 = 60 平方丈（派生起点）", "60.0 *" in code)
        assertTrue("1 尺 = 1/3 m（法定市制）", "1.0 / 3.0" in code)
    }

    @Test
    fun `R1_无默认步_口语旧制是两个独立标签`() {
        val code = codeOf(rawSource())
        assertTrue("须有口语步标签", "\"步（口语）\"" in code)
        assertTrue("须有旧制步标签", "\"步（旧制）\"" in code)
        // 裸「步」若作为标签出现 ⇒ 说明留了默认值通吃（R3 反例）
        assertTrue("不许存在默认「步」标签", "\"步\"" !in code)
    }

    @Test
    fun `闸有牙_注入666点67后必须咬中`() {
        val injected = codeOf(rawSource()) + "\nprivate val leak = 1.0 * 666.67\n"
        val hits = hitsHandWrittenFactor(injected)
        assertTrue("注入 `* 666.67` 后闸必须报红（否则判据恒真）", hits.isNotEmpty())
    }

    @Test
    fun `防闸空转_源码真被读到`() {
        val code = codeOf(rawSource())
        assertTrue("剥注释后源码不得为空", code.length > 400)
        assertTrue("须真是 commonsense 包源码", "package com.example.zhengdao.baopu.science.units.commonsense" in code)
        assertTrue("须真有换算入口", "internal object CommonMeasure" in code)
    }

    // ── 1194 复审②：钱票/工分用 Double 的风险只记录，不做定点重构 ────

    @Test
    fun `R3_货币Double风险有TODO与整数分定点说明`() {
        val src = rawSource() // TODO 在注释里，必须扫原文，不能用剥过注释的 codeOf
        assertTrue("钱票段须留 TODO(1194)", "TODO(1194)" in src)
        assertTrue("TODO 须点明 Double 误差风险", "浮点误差" in src)
        assertTrue("TODO 须给出将来方向：整数分", "整数分" in src)
        assertTrue("TODO 须给出将来方向：定点数", "定点数" in src)
        assertTrue("本批不许做定点重构", "不做定点重构" in src)
    }

    @Test
    fun `R3_本批未引入定点类型_边界不扩工程`() {
        val code = codeOf(rawSource())
        assertTrue("不许引入 BigDecimal（定点重构属另单）", "BigDecimal" !in code)
        assertTrue("不许引入 java.math（定点重构属另单）", "java.math" !in code)
    }

    // ── 1194 复审③：口径是「基础单位换算子集」，不许说成全表 ────────

    @Test
    fun `R4_源码口径写子集并列未纳入条目`() {
        val src = rawSource()
        assertTrue("源码头须写「基础单位换算子集已实现」", "基础单位换算子集已实现" in src)
        for (item in listOf("一斗米", "水桶", "一节课", "半晌", "一炷香", "布票", "鸡蛋", "火柴")) {
            assertTrue("源码头未纳入清单缺 $item", item in src)
        }
        assertTrue("源码头不许自称覆盖全表", "全表已机器化" !in src)
    }

    // ── 1194 复审①：两道有限性闸的源码存在性（行为断言在 CommonUnitsTest） ──

    @Test
    fun `R1_入口有限性闸真在convert内`() {
        val code = codeOf(rawSource())
        val body = code.substringAfter("fun convert(value: Double, from: CommonUnit, to: CommonUnit)")
            .substringBefore("fun convert(value: Double, fromLabel: String, toLabel: String)")
        assertTrue("入口须查 !value.isFinite()", "!value.isFinite()" in body)
        assertTrue("入口须在 scale 之前拒收", body.indexOf("!value.isFinite()") < body.indexOf("scale("))
    }

    @Test
    fun `R2_出口有限性闸真在Ok之前`() {
        val code = codeOf(rawSource())
        val body = code.substringAfter("fun convert(value: Double, from: CommonUnit, to: CommonUnit)")
            .substringBefore("fun convert(value: Double, fromLabel: String, toLabel: String)")
        assertTrue("出口须算 converted = scale(...)", "converted = scale(" in body)
        assertTrue("出口须查 !converted.isFinite()", "!converted.isFinite()" in body)
        assertTrue("出口闸须在 Ok 之前", body.indexOf("!converted.isFinite()") < body.indexOf("MeasureResult.Ok"))
    }
}
