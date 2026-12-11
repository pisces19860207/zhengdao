// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百三十八批 · 逐字节基线取证轮。
// 同一份夹具、同一组生产函数，改前／改后各跑一次，输出行以 ZD1238| 打头，
// 由门禁脚本从 test-results XML 里抽出做 diff。本测试只取证，不改判据。
package com.example.zhengdao.baopu.injection

import com.example.zhengdao.baopu.brain.NeuralReadout
import com.example.zhengdao.baopu.brain.NeuralSample
import com.example.zhengdao.baopu.state.appearance.AppearanceReading
import com.example.zhengdao.baopu.state.appearance.AppearanceReadingRuntime
import com.example.zhengdao.baopu.state.bodyparts.GenitalShapeFixtures
import com.example.zhengdao.baopu.state.bodyparts.ProportionBlock
import com.example.zhengdao.baopu.state.casting.CastingCard
import com.example.zhengdao.baopu.state.casting.CastingRuntime
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.pubichair.HairFixtures
import com.example.zhengdao.baopu.state.pubichair.HairSheet
import com.example.zhengdao.baopu.state.readback.BodyReadback
import org.junit.Test

class InjectionLineParity1238Test {

    /**
     * 同一输入走九条生产出口。夹具全写死：不读盘、不读钟、不读模型。
     * 这九行就是 1238 不许改字、不许改序、不许改数的对象。
     */
    @Test
    fun 九行逐字节输出() {
        val shape = GenitalShapeFixtures.legal()
        val state = FormFixtures.state()

        val appearance = try {
            AppearanceReadingRuntime.install(
                readings = { listOf(AppearanceReading.Absent("alice", "缺源夹具")) },
            )
            AppearanceReadingRuntime.lines()
        } finally {
            AppearanceReadingRuntime.detach()
        }

        val casting = try {
            CastingRuntime.install(
                cards = {
                    listOf(
                        CastingCard(
                            roleId = "alice",
                            profileId = "p1",
                            isMain = true,
                            values = linkedMapOf("body.frame" to listOf("中")),
                        ),
                    )
                },
            )
            CastingRuntime.sceneNotes()
        } finally {
            CastingRuntime.detach()
        }

        val lines = listOf(
            BodyReadback.invariantLine(state),
            BodyReadback.statusLine(),
            BodyReadback.vocabLine(FormFixtures.anatomy),
            ProportionBlock().line(),
            shape.line(),
            HairSheet.line(HairFixtures.full),
            appearance.single(),
            casting.single(),
            NeuralReadout.line(
                listOf(NeuralSample("glans", 1, 2, adaptTier = 1, arousalTier = 3)),
            ),
        )
        check(lines.size == 9) { "九行必须恰好九条，实际 ${lines.size}" }
        lines.forEach { println("$MARK$it") }
    }

    companion object {
        const val MARK = "ZD1238|"
    }
}
