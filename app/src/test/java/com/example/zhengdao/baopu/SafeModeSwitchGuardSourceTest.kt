// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu

import com.example.zhengdao.CodeText
import com.example.zhengdao.GateBodies
import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1245 · 换通道前置闸的源码门禁（R1 / R4）。
 *
 * 为什么是源码门禁：行为用例只能证明「判定函数返回对」，证明不了「生产里真的把判定接在
 * engine() 前面」——只要有人把那几行删掉、行为测试全绿而病根回来。与 617 的
 * FirstLaunchSnapshotGateTest 同款范式：读真源码、按括号配平切函数体、只在函数体内找子串。
 *
 * 关键口径：**token 定位一律在 [CodeText.codeOnly] 空间做**（剥注释／字符串但保留长度与换行）。
 * 否则函数体注释里那句「不触达 engine(appCtx)」会先把 `engine(appCtx)` 命中，判据恒红/恒绿。
 * 这个坑在 1208/1230 多次咬过人，这里显式规避。
 *
 * R1：`switchChannel` 函数体内 `SafeModeSwitchGuard.skipEngine(` 必须出现在
 *     `engine(appCtx)` 之前，且早退分支真的调 `reportSwitchBlocked`（不是静默吞）。
 * R4：`engineInstance = null` 与 `engine(appCtx)` 仍在、且顺序不变（617 判据逐字保留）。
 */
class SafeModeSwitchGuardSourceTest {

    private val runtimeSrc: String by lazy {
        SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/BaopuRuntime.kt").readText()
    }

    /** 函数体的 codeOnly 视图（注释/字符串挖空、长度不变 ⇒ 下标可直接比较）。 */
    private fun codeBody(src: String): String? =
        GateBodies.functionBody(src, "fun switchChannel(")?.let { CodeText.codeOnly(it) }

    /** R1 本体：判定行在 engine 前，且早退接失败页。 */
    private fun guardPrecedesEngine(src: String): Boolean {
        val b = codeBody(src) ?: return false
        val guard = b.indexOf("SafeModeSwitchGuard.skipEngine(")
        val report = b.indexOf("reportSwitchBlocked(")
        val engine = b.indexOf("engine(appCtx)")
        return guard >= 0 && report >= 0 && engine >= 0 && guard < engine && report < engine
    }

    /** R4 本体：617 的置空→同步重建顺序逐字保留。 */
    private fun rebuildStillSynchronous(src: String): Boolean {
        val b = codeBody(src) ?: return false
        val nullify = b.indexOf("engineInstance = null")
        val engine = b.indexOf("engine(appCtx)")
        return nullify >= 0 && engine > nullify
    }

    @Test
    fun `R1_前置判定在engine之前且早退接失败页`() {
        assertNotNull("switchChannel 函数体定位不到（改名了？门禁要跟着改）", codeBody(runtimeSrc))
        assertTrue(
            "engine(appCtx) 必须有前置条件：skipEngine 判定与 reportSwitchBlocked 都要在它之前",
            guardPrecedesEngine(runtimeSrc),
        )
    }

    @Test
    fun `R4_617的置空后同步重建逐字保留`() {
        assertTrue(
            "switchChannel 必须保留 617 判据：engineInstance = null 之后 engine(appCtx)",
            rebuildStillSynchronous(runtimeSrc),
        )
    }

    @Test
    fun `判据自身负例_删掉前置判定必红`() {
        // F1 现场：把整段前置判定从真源码中抹掉（等价于病根——无条件 engine）。
        // 工作树是 CRLF（库存 LF、w/crlf）⇒ 正则换行一律写 \\r?\\n，否则变异根本没发生、
        // 负例"红"是假的（这正是 1230 变异脚本踩过的坑）。
        val bad = runtimeSrc.replace(
            Regex("        // 1245：[\\s\\S]*?            return\\r?\\n        \\}\\r?\\n"),
            "",
        )
        assertFalse("删掉前置判定的坏源码不该还过 R1（门禁是摆设）", guardPrecedesEngine(bad))
        assertTrue("正常源码必须过 R1", guardPrecedesEngine(runtimeSrc))
    }

    @Test
    fun `判据自身负例_把早退改成静默吞必红_F2`() {
        // F2 现场：把 reportSwitchBlocked 调用抹掉（早退但不走失败页 ⇒ 静默吞）。
        val bad = runtimeSrc.replace("reportSwitchBlocked(", "silentlyReturnWithoutPage(")
        assertFalse("静默吞的坏源码不该还过 R1（失败页不可达）", guardPrecedesEngine(bad))
        assertTrue("正常源码必须过 R1", guardPrecedesEngine(runtimeSrc))
    }

    @Test
    fun `判据自身负例_删掉同步重建必红_617`() {
        val bad = runtimeSrc.replace("engine(appCtx)", "engineIfBuilt()")
        assertFalse("把重建换成不装配的 engineIfBuilt，R4 必须红（617 回归）", rebuildStillSynchronous(bad))
        assertTrue("正常源码必须过 R4", rebuildStillSynchronous(runtimeSrc))
    }

    @Test
    fun `自证_假marker定位不到_防恒真`() {
        assertNull(GateBodies.functionBody(runtimeSrc, "fun switchChannelDoesNotExist("))
    }
}
