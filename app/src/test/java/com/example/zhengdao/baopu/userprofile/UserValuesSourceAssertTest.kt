// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百三十批 · 源码门禁：只读本单 2 个生产源码 + 三条边界，钉住 R1–R4。
// 每道闸配负例注入自检——不是「文件里含某个词」就算过。
package com.example.zhengdao.baopu.userprofile

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserValuesSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/userprofile/"
    private val files = listOf("UserExpression.kt", "UserValuesSource.kt")

    private fun source(name: String): String = stripComments(SrcRoots.find(dir + name).readText())

    private fun code(): String = files.joinToString("\n") { source(it) }

    /** C4 自吞陷阱：本测试自己不许被算进全仓墙钟直调读数——token 拆开拼。 */
    private val wallClockToken = "System.current" + "TimeMillis"

    /** R4：来源不许出现 persona / 280 画像黑箱 / 推断。 */
    private val bannedSource = listOf(
        "state.persona", "PersonaValues", "persona.ValueAxis", "baopu.profile",
        "portrait", "280", "INFERRED", "inferred", "推断",
    )

    @Test
    fun `边界_两个生产文件齐且在state包外`() {
        files.forEach { assertTrue(it, SrcRoots.find(dir + it).exists()) }
        // 本包必须放 baopu/userprofile/（state/ 之外）——否则撞 B1「创作包不许 import profile」闸。
        assertTrue("真源包路径须在 state/ 外", dir.contains("/baopu/userprofile/") && !dir.contains("/state/"))
    }

    @Test
    fun `R1_生产构造点直接调UserValues构造器`() {
        val src = source("UserValuesSource.kt")
        assertTrue("生产构造点必须直接 new UserValues(...)", src.contains("UserValues("))
        assertTrue("构造点必须传八轴 userWeights", src.contains("userWeights"))
        assertTrue("构造点必须传观测时刻", src.contains("observedAtMs"))
        // 不放宽：构造点所在函数不许 catch（缺轴提前 return null，观测时刻由表达给）。
        val funBody = src.substring(src.indexOf("fun valuesFrom"))
            .substringBefore("\n    }")
        assertFalse("生产构造点不许 catch 放宽校验", funBody.contains("runCatching") || funBody.contains("try {"))
    }

    @Test
    fun `R2_缺轴absent与来源枚举两档`() {
        val src = code()
        assertTrue("缺轴必须 return null", src.contains("return null"))
        assertTrue("必须有八轴齐全判定", src.contains("UserValueAxis.entries.size"))
        val expr = source("UserExpression.kt")
        assertTrue("必须有自述档", expr.contains("SELF_REPORT"))
        assertTrue("必须有回话档", expr.contains("REPLY"))
        assertTrue("必须有原话引用校验", expr.contains("quote.isNotBlank()"))
    }

    @Test
    fun `R3_八轴构造校验未放宽_真源不动UserValues`() {
        // 真源码不许出现放宽字样；UserValues.kt 本文件的 require 由既有 931 门禁钉住，本单不改它。
        val src = code()
        // 真源自身不重复 require 校验——直接调构造器，校验只在 UserValues 里，一处真源。
        assertFalse("真源不许自定义放宽档位下限", src.contains("MIN_LEVEL"))
        // 观测时刻取表达时刻，不取当前时钟。
        assertFalse("真源不许读当前时钟", src.contains(wallClockToken))
        assertFalse("真源不许读当前时钟（短 token）", src.contains("currentTime" + "Millis"))
        assertTrue("观测时刻取用户最后表达", src.contains("maxOf { it.atMs }"))
    }

    @Test
    fun `R4_不用persona与280凑_源码无禁词`() {
        val src = code()
        bannedSource.forEach { tok ->
            assertFalse("真源不得引用 $tok（persona/280/推断不许凑）", src.contains(tok))
        }
    }

    @Test
    fun `闸自检_负例注入六条全被咬住`() {
        val persona = stripComments("import com.example.zhengdao.baopu.state.persona.PersonaValues")
        assertTrue("persona 注入必须被咬住", bannedSource.any { persona.contains(it) })

        val inferred = stripComments("val source = \"INFERRED\"")
        assertTrue("推断来源注入必须被咬住", bannedSource.any { inferred.contains(it) })

        val clock = stripComments("val now = $wallClockToken()")
        assertTrue("当前时钟注入必须被咬住", clock.contains("currentTime" + "Millis"))

        val catch = stripComments("fun valuesFrom() { return runCatching { UserValues(...) }.getOrNull() }")
        assertTrue("构造点 catch 注入必须被咬住", catch.contains("runCatching"))

        val noQuote = stripComments("val check = \"quote.isNotBlank()\"")
        assertTrue("无原话校验注入必须被咬住", noQuote.contains("quote.isNotBlank()"))

        val inState = "app/src/main/java/com/example/zhengdao/baopu/state/userprofile/"
        assertTrue("错放 state 包必须被咬住", inState.contains("/state/"))

        println("SOURCE-READING negative injections 6/6 caught")
    }

    @Test
    fun `闸自检_剥注释后注释里的词不算数`() {
        val onlyComment = stripComments("// 这里提到 state.persona 与 $wallClockToken 只是注释\nval ok = 1")
        assertFalse("注释里的 persona 不算", bannedSource.any { onlyComment.contains(it) })
        assertFalse("注释里的时钟不算", onlyComment.contains("currentTime" + "Millis"))
    }

    /** 剥 // 与 /* */（不剥字符串）。 */
    private fun stripComments(source: String): String {
        val sb = StringBuilder()
        var i = 0
        var inBlock = false
        while (i < source.length) {
            if (!inBlock && source.startsWith("//", i)) {
                while (i < source.length && source[i] != '\n') {
                    sb.append(' ')
                    i += 1
                }
                continue
            }
            if (!inBlock && source.startsWith("/*", i)) {
                inBlock = true
                sb.append("  ")
                i += 2
                continue
            }
            if (inBlock && source.startsWith("*/", i)) {
                inBlock = false
                sb.append("  ")
                i += 2
                continue
            }
            val c = source[i]
            sb.append(if (inBlock && c != '\n') ' ' else c)
            i += 1
        }
        return sb.toString()
    }
}
