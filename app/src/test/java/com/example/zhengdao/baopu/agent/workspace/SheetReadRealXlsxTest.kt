// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百九十三单 · **sheet_read 三张真表复验**（裁定写死「V7 未过三张真表不销」）。
//
// 为什么做：根因已修（WorkspaceRoots / UserPath 剥 `file://` 与百分号），但此前
// `sheet_read` 只被「Kotlin 手搓的最小 zip」喂过——从没拿**真 xlsx**（Excel 兼容的
// 完整包结构）复验过。本单造三张真表放测试资源（不入 assets）：
//   ① 中文 sheet 名（成绩单）；② 合并单元格（A1:B2 锚点）；③ 公式（SUM ×2 + VLOOKUP ×1）。
// 判据（派工单）：V1 三张真实存在 · V2 不报「不存在」（0 次）· V3 每表 ≥2 断言 ·
// V4 公式语义写清 · V5 全绿贴读数 · V6 不改 sheet_read 实现（缺陷另立单）。
//
// 【V4 公式语义——按现有实现定，注明如下】
// `SheetWorkbook.cellText`（SheetRead.kt）对公式单元格（`<c>` 含 `<f>`）取值口径：
//   取 `<v>` 的文本——**Excel/WPS 保存真表时写下的「缓存计算值」**；
//   `<v>` 元素不存在时回落取整个 `<c>` 的 textContent（＝公式原文 `<f>` 的内容，
//   不含前导 `=`）；`<v>` 存在但为空（openpyxl 默认产件写空 `<v/>`）⇒ 读到 null。
// 本单夹具按真表形态注入缓存值（真 Excel 表必带缓存），⇒ **期望读到计算值**
// （180 / 160 / 88），不是公式原文。「无缓存时想拿到公式原文或现场计算」是另一条
// 语义诉求——按 V6 另立单，本单不改实现。
//
// 夹具生成：openpyxl 真件＋缓存值注入（一次性脚本，用完已删；配方见交付报告 993）。
package com.example.zhengdao.baopu.agent.workspace

import com.example.zhengdao.baopu.agent.SheetReadTool
import com.example.zhengdao.baopu.agent.ToolOutcome
import com.example.zhengdao.testkit.TempSandbox
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.URLEncoder

class SheetReadRealXlsxTest {

    @Test
    fun `sheet_read_三张真表都不报不存在_且逐表断言内容`() {
        TempSandbox.use("zd993-real-xlsx") { ws ->
            // ── ① 真 xlsx：中文 sheet 名 ────────────────────────────────────
            val f1 = unpack("ws-zh-sheet.xlsx", ws, "成绩单.xlsx")
            val out1 = SheetReadTool.run(JSONObject().put("path", "成绩单.xlsx"), ws)
            val grid1 = assertRealRead(out1, "① 中文 sheet 名")
            // 断言 1-①：sheet 清单里是中文名「成绩单」（真表清单来自 xl/workbook.xml）
            assertEquals(
                "sheet 清单第一条必须是中文 sheet 名：${grid1.getJSONArray("sheets")}",
                "成绩单",
                grid1.getJSONArray("sheets").getString(0),
            )
            // 断言 2-①：数据行原样可读（hasHeader 缺省 false ⇒ 表头行也在 rows 里）
            val rows1 = grid1.getJSONArray("rows")
            assertEquals("张三", rows1.getJSONArray(1).getString(0))
            assertEquals("90", rows1.getJSONArray(1).getString(1))
            assertEquals("王五", rows1.getJSONArray(3).getString(0))

            // ① 附带复验根因修复面：`file://` 前缀＋百分号编码的中文文件名也必须真读到
            //   （模型最常打 `file:///` 三斜杠；真机附件目录常带百分号编码）。
            val encoded = URLEncoder.encode(f1.name, "UTF-8")
            val viaScheme = SheetReadTool.run(
                JSONObject().put("path", "file:///" + f1.parent.replace('\\', '/') + "/" + encoded),
                ws,
            )
            val gridScheme = assertRealRead(viaScheme, "① file://＋百分号")
            assertTrue(
                "file://＋百分号也要读到同一张表的数据：${gridScheme.getJSONArray("rows")}",
                gridScheme.getJSONArray("rows").getJSONArray(2).getString(0) == "李四",
            )

            // ① 附带：按中文 sheet 名点读（resolveTarget 的名字精确匹配支路）
            val byName = SheetReadTool.run(
                JSONObject().put("path", "成绩单.xlsx").put("sheet", "成绩单"),
                ws,
            )
            assertRealRead(byName, "① 按 sheet 名点读")

            // ── ② 真 xlsx：合并单元格（A1:B2 锚点「季度汇总」） ──────────────
            unpack("ws-merged.xlsx", ws, "汇总表.xlsx")
            val out2 = SheetReadTool.run(JSONObject().put("path", "汇总表.xlsx"), ws)
            val grid2 = assertRealRead(out2, "② 合并单元格")
            val rows2 = grid2.getJSONArray("rows")
            // 断言 1-②：合并区**锚点**值原样读出
            assertEquals("季度汇总", rows2.getJSONArray(0).getString(0))
            // 断言 2-②：合并区非锚点格**原样缺席**（真表里只有锚点带值；本实现不补 null 占位）
            assertEquals(
                "合并区锚点行只该有锚点一格：${rows2.getJSONArray(0)}",
                1,
                rows2.getJSONArray(0).length(),
            )
            assertEquals(
                "合并区第二行（无单元格）原样空行：${rows2.getJSONArray(1)}",
                0,
                rows2.getJSONArray(1).length(),
            )
            // 断言 3-②：合并区之外的普通数据不受影响
            assertEquals("1200", rows2.getJSONArray(3).getString(1))

            // ── ③ 真 xlsx：公式（SUM ×2 + VLOOKUP ×1，带真 Excel 形态的缓存计算值）──
            unpack("ws-formula.xlsx", ws, "核算表.xlsx")
            val out3 = SheetReadTool.run(JSONObject().put("path", "核算表.xlsx"), ws)
            val grid3 = assertRealRead(out3, "③ 公式")
            val rows3 = grid3.getJSONArray("rows")
            // 断言 1-③：SUM 读到**缓存计算值**（见文件头 V4 语义注明；非公式原文）
            assertEquals(
                "SUM(B2:C2) 应读到缓存计算值 180：${rows3.getJSONArray(1)}",
                "180",
                rows3.getJSONArray(1).getString(3),
            )
            assertEquals(
                "SUM(B3:C3) 应读到缓存计算值 160：${rows3.getJSONArray(2)}",
                "160",
                rows3.getJSONArray(2).getString(3),
            )
            // 断言 2-③：VLOOKUP 同口径（G2=张三 ⇒ 语文列 88）
            assertEquals(
                "VLOOKUP 应读到缓存计算值 88：${rows3.getJSONArray(2)}",
                "88",
                rows3.getJSONArray(2).getString(7),
            )
            // 断言 3-③：公式格旁边的普通格不受污染（原样纪律）
            assertEquals("88", rows3.getJSONArray(1).getString(1))
            assertEquals("李四", rows3.getJSONArray(2).getString(0))
        }
    }

    /** V2 主判据：读成 Ok，且输出**一个字都不许**出现「不存在／未认领」（0 次）。 */
    private fun assertRealRead(out: ToolOutcome, label: String): JSONObject {
        assertTrue("$label 必须读成功（真表真实存在）：$out", out is ToolOutcome.Ok)
        val text = (out as ToolOutcome.Ok).text
        assertFalse("$label 不许报「不存在」（V2，0 次）：$text", text.contains("不存在"))
        assertFalse("$label 不许报「未认领」（真 xlsx 必须认得出）：$text", text.contains("未认领"))
        return JSONObject(text)
    }

    /** 测试资源（app/src/test/resources/workspace/）→ 沙箱工作区，落成中文名真文件。 */
    private fun unpack(resource: String, ws: File, asName: String): File {
        val bytes = javaClass.getResourceAsStream("/workspace/$resource")!!
            .use { it.readBytes() }
        val f = File(ws, asName)
        f.writeBytes(bytes)
        return f
    }
}
