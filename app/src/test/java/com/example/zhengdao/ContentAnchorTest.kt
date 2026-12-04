// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百二十八批 · 内容锚判据自身的正反例：
// 只写「真源码过关」的闸是恒绿的，所以这里每条都配了坏例子，断言红在哪条判据上。
package com.example.zhengdao

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentAnchorTest {

    private val anchor = "state = CalibrationBodySource.loadState(root),"

    @Test
    fun R1_片段在且只一次才算过() {
        assertTrue("唯一片段应过：${ContentAnchor.violations("head\n$anchor\ntail", anchor)}",
            ContentAnchor.violations("head\n$anchor\ntail", anchor).isEmpty())
    }

    @Test
    fun R1_片段缺失必红() {
        val bad = ContentAnchor.violations("head\ntail", anchor)
        assertEquals("片段被删却没红＝闸空转", listOf("没找到锚点片段「$anchor」"), bad)
    }

    @Test
    fun R4_片段出现两次必红() {
        val bad = ContentAnchor.violations("$anchor\ntail\n$anchor\n", anchor)
        assertEquals("片段重复却没红＝唯一性没咬住", listOf("锚点片段「$anchor」出现 2 次（须恰一次）"), bad)
    }

    @Test
    fun R1_空片段必红() {
        val bad = ContentAnchor.violations("any source", "")
        assertEquals("空片段会把闸变成恒真", listOf("锚点片段为空（没法定位）"), bad)
    }

    private data class Case(val name: String, val source: String, val line: Int, val oldOk: Boolean, val newOk: Boolean)

    @Test
    fun R2_同输入同结论_只换定位不改判据() {
        val cases = listOf(
            Case("片段在原行且唯一", "head\n$anchor\ntail", 2, true, true),
            Case("片段被删", "head\ntail", 2, false, false),
            Case("片段重复（老口径看不见第二处）", "$anchor\ntail\n$anchor", 1, true, false),
            Case("前面插九行（1103 病根）", "x\n".repeat(9) + "head\n$anchor", 2, false, true),
            Case("片段挪到别的行但仍唯一", "$anchor\nother", 2, false, true),
        )
        for (c in cases) {
            assertEquals("${c.name}：老口径结论被改写了", c.oldOk,
                ContentAnchor.oldLineViolations(c.source, c.line, anchor).isEmpty())
            assertEquals("${c.name}：新口径结论被改写了", c.newOk,
                ContentAnchor.violations(c.source, anchor).isEmpty())
        }
        println("R2 对照 ${cases.size} 例：判据只改定位，重复片段反而被新口径咬住")
    }
}
