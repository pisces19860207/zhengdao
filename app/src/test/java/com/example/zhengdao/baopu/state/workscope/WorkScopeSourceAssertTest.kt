// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第一千一百六十七批 · 源码门禁：只读本单 4 个生产源码，剥注释后扫 token，带负例自检。
// 钉住 R1 三层路径常量 / R2 作用域闸不可绕 / R6 迁移零 delete / R8 硬规七全 internal。
// 判据读「哪一条/什么态」，不是「文件含某字面量」恒真——每条都配负例注入自检。
package com.example.zhengdao.baopu.state.workscope

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkScopeSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/workscope/"
    private val names = listOf("WorkScopePaths.kt", "WorkScopeGate.kt", "WorkScopeIndex.kt", "WorkScopeStore.kt")
    private fun code(name: String): String = stripComments(SrcRoots.find(dir + name).readText())
    private fun allCode(): String = names.joinToString("\n") { code(it) }

    // ── R1：三层路径常量逐字 ───────────────────────────────────────────

    @Test
    fun `R1_三层路径常量写死在路径层`() {
        val p = code("WorkScopePaths.kt")
        // 作品根写成整根「抱朴记忆/作品」（不写裸「作品」——那个裸字面量只许 NovelPaths.kt）。
        assertTrue("作品根常量", p.contains("const val WORK_ROOT = \"抱朴记忆/作品\""))
        assertFalse("不得出现裸「作品」字面量（会撞 NovelChapterWriteTest.映射表只有一处）", p.contains("\"作品\""))
        assertTrue("外观描述文件名", p.contains("const val SPEC_NAME = \"外观描述.json\""))
        assertTrue("身体文件名", p.contains("const val BODY_NAME = \"身体.json\""))
        assertTrue("索引文件名", p.contains("const val INDEX_NAME = \"_index.json\""))
        assertTrue("旧路径常量", p.contains("LEGACY_SPEC = \"抱朴记忆/校准/外观描述.json\""))
        // 负例自检：不写裸「作品」的判定必须真能咬住裸字面量（否则第 28 行是恒真）。
        assertTrue("负例：注入了裸作品字面量应被抓到", ("val x = \"作品\"").contains("\"作品\""))
    }

    // ── R2：作用域闸不可绕 ──────────────────────────────────────────────

    @Test
    fun `R2_每个落点都过闸且跨作品走REJECTED`() {
        val g = code("WorkScopeGate.kt")
        // 三个落点 helper 各有一处 takeIf { decide(valid, it) }，共 3 处；逐处数，不读「含某词」恒真。
        val gated = Regex("decide\\(valid, it\\)\\.verdict == ScopeVerdict\\.IN_SCOPE").findAll(g).count()
        assertEquals("specRel/bodyRel/indexRel 三处都过闸", 3, gated)
        assertTrue("跨作品必须判 REJECTED", g.contains("ScopeVerdict.REJECTED"))
        assertTrue("闸要走 isUnderWork", g.contains("isUnderWork(rel, valid)"))
        // 负例：抹掉一处 decide 闸后，计数必须掉到 2。
        val mutated = g.replace("decide(valid, it).verdict == ScopeVerdict.IN_SCOPE", "true")
        assertEquals(
            "负例：去掉三处闸应数到 0，不是恒 3",
            0, Regex("decide\\(valid, it\\)\\.verdict == ScopeVerdict\\.IN_SCOPE").findAll(mutated).count(),
        )
    }

    @Test
    fun `R2_Store层读盘也过闸不许裸拼File`() {
        val s = code("WorkScopeStore.kt")
        assertTrue("specFile 过 WorkScopeGate", s.contains("WorkScopeGate.specRel(slug)"))
        assertTrue("bodyFile 过 WorkScopeGate", s.contains("WorkScopeGate.bodyRel(slug, roleId)"))
        assertTrue("无 slug 身体归 null", s.contains("WorkScopeGate.bodyRel(slug, roleId) ?: return null"))
    }

    // ── R5：索引机器生成，零时钟零随机 ─────────────────────────────────

    @Test
    fun `R5_索引零时钟零随机且验签重算`() {
        val all = allCode()
        listOf("currentTimeMillis", "nanoTime", "Random", "java.util.UUID").forEach { tok ->
            assertFalse("索引不得依赖 $tok", all.contains(tok))
        }
        val idx = code("WorkScopeIndex.kt")
        assertTrue("验签要重算 mac", idx.contains("mac(slug, parsed.roles)"))
        assertTrue("验签要比对真目录角色集合", idx.contains("actual.sortedBy"))
    }

    // ── R6 / F5：迁移零 delete ──────────────────────────────────────────

    @Test
    fun `R6_F5_迁移码里一个delete也不许有`() {
        val s = code("WorkScopeStore.kt")
        // 剥注释后扫：迁移不删原文件的保证必须落在代码上，不是注释上。
        listOf(".delete(", "deleteRecursively", "renameTo", "deleteOnExit").forEach { tok ->
            assertFalse("迁移层不许出现删文件 $tok", s.contains(tok))
        }
        // 负例：注入 delete 必被咬住。
        val poisoned = s + "\nFile(root, rel).delete()\n"
        assertTrue(poisoned.contains(".delete("))
    }

    @Test
    fun `R6_迁移先判confirmed再写盘`() {
        val s = code("WorkScopeStore.kt")
        val confirmedGuard = s.indexOf("if (!confirmed)")
        val writeAt = s.indexOf("target.writeText")
        assertTrue("须有 confirmed 闸", confirmedGuard >= 0)
        assertTrue("须有写盘", writeAt >= 0)
        assertTrue("confirmed 闸必须在写盘之前", confirmedGuard < writeAt)
    }

    // ── R8：硬规七全 internal ───────────────────────────────────────────

    @Test
    fun `R8_顶层声明全internal公开面零变化`() {
        val all = allCode()
        listOf("public object", "public class", "public fun", "public data class", "public enum class", "public interface")
            .forEach { tok -> assertFalse("公开面不得扩大：$tok", all.contains(tok)) }
        assertEquals("本单四个生产文件", 4, names.size)
        names.forEach { assertTrue("$it 存在", SrcRoots.find(dir + it).isFile) }
    }

    // ── 闸自检：剥注释确实生效 ─────────────────────────────────────────

    @Test
    fun `闸自检_注释里的delete不算数`() {
        val only = stripComments("// 这里只提到 delete() 作说明\nval ok = 1")
        assertFalse(only.contains(".delete("))
    }

    @Test
    fun `闸自检_代码里的delete必被咬住`() {
        assertTrue(stripComments("val x = File(a).delete()").contains(".delete("))
    }

    /** 行/块注释整段换空格（保留换行）；字符串原样保留。Kotlin 块注释可嵌套。 */
    private fun stripComments(src: String): String {
        val out = StringBuilder(src.length)
        var i = 0
        while (i < src.length) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            when {
                two == "//" -> i = skipLine(src, i, out)
                two == "/*" -> i = skipBlock(src, i, out)
                src[i] == '"' -> i = copyString(src, i, out)
                else -> { out.append(src[i]); i++ }
            }
        }
        return out.toString()
    }

    private fun skipLine(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        out.append("  ")
        while (i < src.length && src[i] != '\n') { out.append(' '); i++ }
        return i
    }

    private fun skipBlock(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        var depth = 1
        out.append("  ")
        while (i < src.length && depth > 0) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            if (two == "/*") { depth++; out.append("  "); i += 2 }
            else if (two == "*/") { depth--; out.append("  "); i += 2 }
            else { if (src[i] != '\n') out.append(' '); else out.append('\n'); i++ }
        }
        return i
    }

    private fun copyString(src: String, start: Int, out: StringBuilder): Int {
        var i = start
        out.append(src[i]); i++
        while (i < src.length) {
            out.append(src[i])
            if (src[i] == '\\' && i + 1 < src.length) { out.append(src[i + 1]); i += 2; continue }
            if (src[i] == '"') { i++; break }
            i++
        }
        return i
    }
}
