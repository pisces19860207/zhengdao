// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百零七批 · 空模板：零预填（R2）与路径归一。
// F1 的正面：模板里只有一个默认身高体重就红——夹具把 170/60 填进去，判据必须咬住。
package com.example.zhengdao.baopu.state.cardsheet

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardSheetTemplateTest {

    private val work = "作品甲"
    private val roleId = "沈砚"

    @Test
    fun `R2 空模板十类齐且全 absent 零值`() {
        val json = CardSheetTemplate.emptyCardJson(work, roleId)
        val root = JSONObject(json)
        assertEquals("schema", SHEET_SCHEMA, root.getString("schema"))
        assertEquals("work", work, root.getString("work"))
        assertEquals("roleId", roleId, root.getString("roleId"))
        SheetGroup.entries.forEach { g ->
            val cls = root.getJSONObject(g.key)
            assertEquals("${g.key} 须 absent", "absent", cls.getString("state"))
            assertEquals("${g.key} 不许带值", 1, cls.keys().asSequence().count())
        }
        assertEquals("判据须过", SheetVerdict.PASS, CardSheetChecks.r2ZeroPrefill(json).verdict)
    }

    @Test
    fun `R2 卡头零预填 不写写权与时间`() {
        val meta = JSONObject(CardSheetTemplate.emptyCardJson(work, roleId)).getJSONObject("meta")
        listOf("writer", "mode", "seed", "asOf", "renamedFrom").forEach { k ->
            assertTrue("meta.$k 须为 null", meta.isNull(k))
        }
        assertEquals("revision 零", 0, meta.getInt("revision"))
        assertEquals("migratedFrom 空", 0, meta.getJSONArray("migratedFrom").length())
    }

    @Test
    fun `F1 模板带默认身高体重必红`() {
        val prefilled = CardSheetTemplate.emptyCardJson(work, roleId).replace(
            "\"body\": {\"state\": \"absent\"}",
            "\"body\": {\"state\": \"set\", \"heightCm\": 178, \"weightKg\": 70}",
        )
        val f = CardSheetChecks.r2ZeroPrefill(prefilled)
        assertEquals("预填须红", SheetVerdict.RED, f.verdict)
        assertEquals("红在零预填", CardSheetChecks.CODE_ZERO_PREFILL, f.code)
        assertTrue("须点名 body 的预填值：${f.why}", f.why.contains("heightCm") && f.why.contains("weightKg"))
        // 负例对照：同一个判据对空白模板必须过（否则它只会恒红）
        assertEquals("空白须过", SheetVerdict.PASS, CardSheetChecks.r2ZeroPrefill(CardSheetTemplate.emptyCardJson(work, roleId)).verdict)
    }

    @Test
    fun `R2 非法JSON判红且点名不可解析`() {
        val f = CardSheetChecks.r2ZeroPrefill("{ not json")
        assertEquals("非法 JSON 须红", SheetVerdict.RED, f.verdict)
        assertEquals("红在不可解析", CardSheetChecks.CODE_UNPARSEABLE, f.code)
        assertTrue("须说清不是合法 JSON：${f.why}", f.why.contains("合法 JSON"))
    }

    @Test
    fun `路径归一到作品作用域`() {
        val rel = CardSheetTemplate.cardRelPath(work, roleId)
        assertEquals("抱朴记忆/作品/作品甲/角色/沈砚/卡.json", rel)
        assertTrue("须过作用域闸", com.example.zhengdao.baopu.state.workscope.WorkScopePaths.isUnderWork(rel, work))
        assertTrue("角色目录来自 1167", rel.contains("/角色/"))
    }

    @Test
    fun `非法 id 直接抛 不许折成合法路径`() {
        listOf("_index", "../x", "", "a/b").forEach { bad ->
            var thrown = false
            try {
                CardSheetTemplate.cardRelPath(work, bad)
            } catch (e: IllegalArgumentException) {
                thrown = true
            }
            assertTrue("roleId「$bad」须抛", thrown)
        }
        var slugThrown = false
        try {
            CardSheetTemplate.cardRelPath("../逃逸", roleId)
        } catch (e: IllegalArgumentException) {
            slugThrown = true
        }
        assertTrue("作品名带 .. 须抛", slugThrown)
    }

    @Test
    fun `空骨架模型十类全absent且零值`() {
        val s = CharacterSheet.empty(work, roleId)
        assertEquals("十类", 10, s.groups.size)
        assertEquals("全 absent", 10, s.absentGroups.size)
        assertTrue("没有任何值", s.groups.values.all { it.isEmpty })
        assertEquals("卡头空白", SheetMeta.EMPTY, s.meta)
        assertFalse("writer 不许预填", s.meta.writer != null)
    }

    @Test
    fun `同一输入两次生成逐字相同`() {
        assertEquals("模板须确定性", CardSheetTemplate.emptyCardJson(work, roleId), CardSheetTemplate.emptyCardJson(work, roleId))
    }
}
