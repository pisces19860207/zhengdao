// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百零七批 · 只读装载（R4）与坏卡报红的测试。
// R4 的判法：读前读后逐字节比 + 目录项不变 + 读不到时目录不被建出来——
// 不是「源码里看起来没写」，而是「跑完磁盘上什么都没变」。
package com.example.zhengdao.baopu.state.cardsheet

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class CardSheetLoadTest {

    private val work = "作品甲"
    private val roleId = "沈砚"
    private val tempDirs = mutableListOf<File>()

    private fun newRoot(): File {
        val dir = Files.createTempDirectory("cardsheet-1207-").toFile()
        tempDirs += dir
        return dir
    }

    @After
    fun clean() {
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    private fun writeCard(root: File, text: String): File {
        val f = File(root, CardSheetTemplate.cardRelPath(work, roleId))
        f.parentFile.mkdirs()
        f.writeText(text)
        return f
    }

    @Test
    fun `R4 读空模板得 Loaded 十类全 absent`() {
        val root = newRoot()
        writeCard(root, CardSheetTemplate.emptyCardJson(work, roleId))
        val result = CardSheetLoad.loadSheet(root, work, roleId)
        assertTrue("须读到：$result", result is SheetLoadResult.Loaded)
        val sheet = (result as SheetLoadResult.Loaded).sheet
        assertEquals("十类全 absent", 10, sheet.absentGroups.size)
        assertEquals("roleId", roleId, sheet.roleId)
        assertEquals("work", work, sheet.work)
    }

    @Test
    fun `R4 读卡前后磁盘逐字节不变`() {
        val root = newRoot()
        val file = writeCard(root, CardSheetTemplate.emptyCardJson(work, roleId))
        val beforeBytes = file.readBytes()
        val beforeMtime = file.lastModified()
        val beforeListing = root.walkTopDown().map { it.relativeTo(root).path }.toList().sorted()

        CardSheetLoad.loadSheet(root, work, roleId)

        assertTrue("字节须不变", beforeBytes.contentEquals(file.readBytes()))
        assertEquals("mtime 须不变", beforeMtime, file.lastModified())
        assertEquals("目录项须不变", beforeListing, root.walkTopDown().map { it.relativeTo(root).path }.toList().sorted())
    }

    @Test
    fun `R4 读不到只报 Missing 不建目录不落空卡`() {
        val root = newRoot()
        val result = CardSheetLoad.loadSheet(root, work, roleId)
        assertTrue("须 Missing", result is SheetLoadResult.Missing)
        assertFalse("作品目录不许被建出来", File(root, "抱朴记忆").exists())
        assertEquals("根下仍为空", 0, root.listFiles()?.size ?: 0)
    }

    @Test
    fun `坏 JSON 报 Invalid 且点名`() {
        val root = newRoot()
        writeCard(root, "{ 半个卡")
        val result = CardSheetLoad.loadSheet(root, work, roleId)
        assertTrue("须 Invalid", result is SheetLoadResult.Invalid)
        val inv = result as SheetLoadResult.Invalid
        assertTrue("须点名 JSON", inv.findings.any { it.code == CardSheetLoad.CODE_BAD_JSON })
    }

    @Test
    fun `卡头与请求不符 跨书取数即红`() {
        val root = newRoot()
        // 卡写在请求路径上，但卡内 work 写了别人——模拟「同名文件里装着别人的卡」
        writeCard(root, CardSheetTemplate.emptyCardJson("别的作品", roleId))
        val inv = CardSheetLoad.loadSheet(root, work, roleId) as SheetLoadResult.Invalid
        assertTrue("须点名 work 不符", inv.findings.any { it.code == CardSheetLoad.CODE_WORK_MISMATCH })
    }

    @Test
    fun `表外档值报 Invalid 且点名闭集`() {
        val root = newRoot()
        val json = CardSheetTemplate.emptyCardJson(work, roleId).replace(
            "\"faceHead\": {\"state\": \"absent\"}",
            "\"faceHead\": {\"state\": \"set\", \"faceShape\": \"一张很有故事的脸\"}",
        )
        writeCard(root, json)
        val inv = CardSheetLoad.loadSheet(root, work, roleId) as SheetLoadResult.Invalid
        assertTrue("须点名闭集", inv.findings.any { it.code == CardSheetChecks.CODE_NOT_IN_CLOSED })
    }

    @Test
    fun `七轴缺一 读卡即红`() {
        val root = newRoot()
        val seven = SheetFields.SEVEN_AXES.dropLast(1).joinToString(", ") {
            "\"$it\": \"${SheetFields.field(it).words().first()}\""
        }
        val json = CardSheetTemplate.emptyCardJson(work, roleId).replace(
            "\"genital\": {\"state\": \"absent\"}",
            "\"genital\": {\"state\": \"set\", $seven}",
        )
        writeCard(root, json)
        val inv = CardSheetLoad.loadSheet(root, work, roleId) as SheetLoadResult.Invalid
        assertTrue("须点名七轴", inv.findings.any { it.code == CardSheetChecks.CODE_SEVEN_AXES })
    }

    @Test
    fun `用户填好的卡可以读进来`() {
        val root = newRoot()
        val seven = SheetFields.SEVEN_AXES.joinToString(", ") {
            "\"$it\": \"${SheetFields.field(it).words().first()}\""
        }
        val json = CardSheetTemplate.emptyCardJson(work, roleId)
            .replace("\"identity\": {\"state\": \"absent\"}",
                "\"identity\": {\"state\": \"set\", \"roleId\": \"$roleId\", \"name\": \"$roleId\"}")
            .replace("\"bodyClosure\": {\"state\": \"absent\"}",
                "\"bodyClosure\": {\"state\": \"set\", \"frame\": \"宽\"}")
            .replace("\"genital\": {\"state\": \"absent\"}", "\"genital\": {\"state\": \"set\", $seven}")
        writeCard(root, json)
        val result = CardSheetLoad.loadSheet(root, work, roleId)
        assertTrue("合法卡须 Loaded：$result", result is SheetLoadResult.Loaded)
        val sheet = (result as SheetLoadResult.Loaded).sheet
        assertEquals("骨架值读回", listOf("宽"), sheet.bodyClosure.of("frame"))
        assertEquals("身份读回", listOf(roleId), sheet.identity.of("roleId"))
        assertEquals("七轴读回", 7, SheetFields.SEVEN_AXES.count { sheet.genital.of(it).isNotEmpty() })
        assertEquals("其余七类仍 absent", 7, sheet.absentGroups.size)
    }

    @Test
    fun `缺类报红 不是静默补空槽`() {
        val root = newRoot()
        val json = CardSheetTemplate.emptyCardJson(work, roleId)
            .replace("\"voice\": {\"state\": \"absent\"},\n", "")
        writeCard(root, json)
        val inv = CardSheetLoad.loadSheet(root, work, roleId) as SheetLoadResult.Invalid
        assertTrue("缺类须点名", inv.findings.any { it.code == CardSheetChecks.CODE_TEN_GROUPS })
    }
}
