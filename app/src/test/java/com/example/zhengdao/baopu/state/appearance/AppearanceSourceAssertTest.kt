// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零四十二批 · 形轨.外观统一读数：源码断言（判据 R2 出处／R3 不合并／R5 硬规七）。
//
// 闸本身要有牙：每条判据都写成**纯函数**（喂假源码出结论），正例跑本包真源码、负例跑伪造源码，
// 两向都断言——只写正例的闸会恒绿（只写负例的闸会乱红）。
// 剥注释口径与 768/790 同构：注释说"不做什么"不算证据，代码里"没有"才算。
package com.example.zhengdao.baopu.state.appearance

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AppearanceSourceAssertTest {

    // ── 读源码 ──────────────────────────────────────────────────────────────

    private fun packageSources(): List<Pair<String, String>> {
        val dir = File("src/main/java/com/example/zhengdao/baopu/state/appearance")
        val fallback = File("../app/src/main/java/com/example/zhengdao/baopu/state/appearance")
        val root = if (dir.isDirectory) dir else fallback
        return root.listFiles { f -> f.isFile && f.name.endsWith(".kt") }.orEmpty()
            .sortedBy { it.name }
            .map { it.name to it.readText() }
    }

    private fun codeOf(): String = packageSources().joinToString("\n") { stripComments(it.second) }

    private fun codeOfFile(name: String): String =
        stripComments(packageSources().first { it.first == name }.second)

    // ── R3：三源各自仍是唯一实现处 ───────────────────────────────────────────

    /** 三源的声明清单（本判据的"钉子"：搬走/合并任何一件，这里就红）。 */
    private val tripleDeclarations: List<Pair<String, List<String>>> = listOf(
        "app/src/main/java/com/example/zhengdao/baopu/state/form/BodyState.kt" to
            listOf("data class BodyState(", "object BodyModel"),
        "app/src/main/java/com/example/zhengdao/baopu/state/form/BodyFrame.kt" to listOf("class BodyFrame("),
        "app/src/main/java/com/example/zhengdao/baopu/state/form/GenitalModel.kt" to listOf("class GenitalModel("),
        "app/src/main/java/com/example/zhengdao/baopu/state/casting/CastingModel.kt" to
            listOf("data class CastingCard("),
        "app/src/main/java/com/example/zhengdao/baopu/state/casting/CastingRefs.kt" to listOf("object CastingRefs"),
        "app/src/main/java/com/example/zhengdao/baopu/portrait/PortraitFeatures.kt" to
            listOf("internal object PortraitFeatures", "internal data class PortraitRead("),
    )

    @Test
    fun R3_三源类仍在原包_逐条恰一处() {
        for ((file, tokens) in tripleDeclarations) {
            val src = SrcRoots.find(file).readText()
            for (token in tokens) {
                assertTrue("$file 丢了声明「$token」——三源被合并或搬走了", token in src)
                assertEquals("$file 里「$token」必须恰有一处", 1, src.split(token).size - 1)
            }
        }
    }

    @Test
    fun R1_供稿口真的指向三源_读它们不改它们() {
        val code = codeOf()
        for (token in listOf(
            "com.example.zhengdao.baopu.state.form.BodyState",
            "com.example.zhengdao.baopu.state.casting.CastingCard",
            "com.example.zhengdao.baopu.portrait.PortraitRead",
            "FormAdapter.gather(",
            "CastingAdapter.gather(",
            "PortraitAdapter.gather(",
        )) {
            assertTrue("供稿口没指向三源：缺「$token」", code.contains(token))
        }
    }

    /** 合并判据（纯函数，供负例夹具喂假源码）：空＝过。 */
    fun mergeViolations(code: String): List<String> {
        val out = ArrayList<String>()
        for (name in SOURCE_TYPES) {
            val decl = Regex(
                "(?m)^\\s*(?:internal\\s+|private\\s+|public\\s+)?" +
                    "(?:data\\s+|sealed\\s+|abstract\\s+|enum\\s+)?" +
                    "(?:class|interface|object)\\s+$name\\b",
            )
            if (decl.containsMatchIn(code)) out.add("把三源的类型搬进聚合层：声明了 $name")
        }
        val signature = Regex("(?m)^[^\\n]*(?:class|fun)\\s+\\w+\\s*\\(([^)]*)\\)")
        for (m in signature.findAll(code)) {
            val hit = MODEL_TYPES.filter { m.groupValues[1].contains(it) }
            if (hit.size >= 2) {
                out.add("把两源以上合并成一个签名（${hit.joinToString("+")}）")
            }
        }
        for (token in SOURCE_ALGORITHM) {
            if (code.contains(token)) out.add("聚合层重算了三源的算法：$token")
        }
        return out
    }

    @Test
    fun R3_聚合层不许合并实现() {
        val bad = mergeViolations(codeOf())
        assertTrue("聚合层动了三源的实现：$bad", bad.isEmpty())
    }

    @Test
    fun F2_把三源合并成一个类必被咬住() {
        val forged = """
            package x
            internal data class AppearanceSnapshot(
                val heightCm: Double,
                val headBodyRatio: Double,
                val cardFields: Map<String, List<String>>,
                val eyeHex: String?,
            ) {
                companion object {
                    fun of(b: BodyState, c: CastingCard, p: PortraitRead) = AppearanceSnapshot(
                        b.spec.heightCm, b.frame.ratios.headBody.value, c.values, p.eyeColor?.hex,
                    )
                }
            }
        """.trimIndent()
        val hits = mergeViolations(stripComments(forged))
        assertTrue("合并成一个类没被咬住：$hits", hits.any { it.contains("把两源以上合并成一个签名") })
    }

    @Test
    fun F2反例_抄走类型也必被咬住() {
        val forged = """
            package x
            internal data class BodyState(val heightCm: Double)
            internal object PortraitFeatures { fun read() = 1 }
        """.trimIndent()
        val hits = mergeViolations(stripComments(forged))
        assertTrue("搬走 BodyState 没被咬住：$hits", hits.any { it.contains("BodyState") })
        assertTrue("搬走 PortraitFeatures 没被咬住：$hits", hits.any { it.contains("PortraitFeatures") })
    }

    @Test
    fun F2反例_自己重算头身比也必被咬住() {
        val forged = "package x\ninternal object Mine { fun hf(r: Double) = 1.0 / r }\n"
        val hits = mergeViolations(forged)
        assertTrue("重算倒数没被咬住：$hits", hits.any { it.contains("重算了三源的算法") })
    }

    @Test
    fun F2反例_干净源码不许假红() {
        val clean = """
            package x
            internal object Ok {
                fun one(roleId: String, body: BodyState) = FormAdapter.gather(roleId, body)
            }
        """.trimIndent()
        val hits = mergeViolations(stripComments(clean))
        assertTrue("干净源码被假红＝闸恒红：$hits", hits.isEmpty())
    }

    @Test
    fun R3_三源不许反向引用聚合层() {
        for ((file, _) in tripleDeclarations) {
            val src = SrcRoots.find(file).readText()
            assertTrue("$file 反向引用了聚合层（三源不该知道聚合层的存在）", "baopu.state.appearance" !in src)
        }
    }

    // ── R2：出处（file:片段）逐条对得上磁盘 ──────────────────────────────────

    @Test
    fun R2_出处表每条锚点片段在文件里且恰一次() {
        val bad = ArrayList<String>()
        for (ref in AppearanceProvenance.ALL) {
            bad.addAll(ContentAnchor.violationsOf(ref.file, ref.anchor))
        }
        assertTrue("出处表与磁盘不符（片段缺失或重复才改表）：$bad", bad.isEmpty())
        println("出处表 ${AppearanceProvenance.ALL.size} 条逐条核过（内容锚）")
    }

    // ── 1128 · 内容锚 R3：出处表逐条在锚点上方插九行（R 号是 1128 的判据号）────
    // 插进去的行是什么无关，只数行数：1103 那次就是这样把 1095 的锚点顶掉九行的。

    @Test
    fun 内容锚R3_出处表每条上方插九行_仍对得上磁盘() {
        val filler = List(9) { "// 1128 夹具：锚点上方插行 ${it + 1}" }
        for (ref in AppearanceProvenance.ALL) {
            val original = SrcRoots.find(ref.file).readText()
            val pinned = ContentAnchor.lineOf(original, ref.anchor)
            val shifted = ContentAnchor.insertAbove(original, ref.anchor, filler)
            val old = ContentAnchor.oldLineViolations(shifted, pinned, ref.anchor)
            assertTrue("${ref.at()} 上方插九行，老口径必红（夹具没咬住病根）：$old", old.isNotEmpty())
            val verdict = ContentAnchor.violations(shifted, ref.anchor)
            assertTrue("${ref.at()} 上方插九行，新口径不许红：$verdict", verdict.isEmpty())
        }
    }

    // ── R5：硬规七（全 internal ⇒ 公开面零变化）──────────────────────────────

    fun publicSurfaceViolations(code: String): List<String> =
        code.lines().filter { line -> TOP_DECL.find(line) != null }.map { "公开顶层声明：${it.trim()}" }

    @Test
    fun R5_包内顶层声明全internal() {
        for ((name, src) in packageSources()) {
            val bad = publicSurfaceViolations(stripComments(src))
            assertTrue("$name 出现公开顶层声明（硬规七要登记入口覆盖）：$bad", bad.isEmpty())
        }
        assertTrue("本批无新公开声明 ⇒ 公开面零变化", publicSurfaceViolations(codeOf()).isEmpty())
    }

    @Test
    fun R5反例_漏写internal必被咬住() {
        val forged = "package x\nclass Leaked\nobject AlsoLeaked\nfun leaked() = 1\ninternal class Fine\n"
        val hits = publicSurfaceViolations(forged)
        assertEquals("三条公开声明必须全部被咬住：$hits", 3, hits.size)
        assertTrue("internal 声明确实被放过", publicSurfaceViolations("internal data class Ok(val a: Int)\n").isEmpty())
    }

    // ── 卫生与防闸空转 ──────────────────────────────────────────────────────

    @Test
    fun 断言_包内零IO零时钟零随机零联网() {
        val banned = listOf(
            "kotlin.random", "Random(", "currentTimeMillis", "nanoTime", "Instant",
            "LocalDateTime", "Thread.sleep", "java.net", "OkHttp", "File(",
            "writeText", "outputStream", "System.getenv", "JSONObject", "android.",
        )
        val code = codeOf()
        val hits = banned.filter { code.contains(it) }.map { "含「$it」" }
        assertTrue("聚合层必须纯读：$hits", hits.isEmpty())
    }

    @Test
    fun 防闸空转_六份主源都真被读到() {
        val files = packageSources().map { it.first }
        for (expected in listOf(
            "AppearanceTypes.kt", "AppearanceProvenance.kt", "AppearanceCatalog.kt",
            "AppearancePorts.kt", "AppearanceAdapters.kt", "AppearanceReadingOf.kt",
        )) {
            assertTrue("缺主源 $expected", files.contains(expected))
        }
        for ((name, src) in packageSources()) {
            assertTrue("$name 剥注释后没有代码（闸空转）", stripComments(src).trim().length > 200)
        }
    }

    // ── 剥注释（与 768 同构：注释换空格、行号不变、字符串原样保留）─────────────

    private fun stripComments(src: String): String {
        val out = StringBuilder()
        var i = 0
        var inStr = false
        var inRaw = false
        var inLine = false
        var inBlock = false
        while (i < src.length) {
            val three = src.startsWith("\"\"\"", i)
            if (inRaw) {
                if (three) {
                    inRaw = false
                    out.append("\"\"\"")
                    i += 3
                    continue
                }
                out.append(src[i])
                i++
                continue
            }
            if (inLine) {
                if (src[i] == '\n') {
                    inLine = false
                    out.append('\n')
                } else {
                    out.append(' ')
                }
                i++
                continue
            }
            if (inBlock) {
                if (src.startsWith("*/", i)) {
                    inBlock = false
                    out.append("  ")
                    i += 2
                    continue
                }
                out.append(if (src[i] == '\n') '\n' else ' ')
                i++
                continue
            }
            if (inStr) {
                if (src[i] == '\\' && i + 1 < src.length) {
                    out.append(src.substring(i, i + 2))
                    i += 2
                    continue
                }
                if (src[i] == '"') inStr = false
                out.append(src[i])
                i++
                continue
            }
            if (three) {
                inRaw = true
                out.append("\"\"\"")
                i += 3
                continue
            }
            if (src[i] == '"') {
                inStr = true
                out.append('"')
                i++
                continue
            }
            if (src.startsWith("//", i)) {
                inLine = true
                i += 2
                continue
            }
            if (src.startsWith("/*", i)) {
                inBlock = true
                i += 2
                continue
            }
            out.append(src[i])
            i++
        }
        return out.toString()
    }

    private companion object {
        val SOURCE_TYPES = listOf(
            "BodyState", "BodyFrame", "BodyModel", "GenitalModel", "HumanBodySpec", "SkinReading",
            "CastingCard", "CastingRefs", "PortraitRead", "PortraitFeatures", "PortraitLedger", "Extent",
        )
        val MODEL_TYPES = listOf("BodyState", "CastingCard", "PortraitRead")
        val SOURCE_ALGORITHM = listOf(
            "contentBox(", "ImageOps", "palette(", "strideOf(", "argb[",
            "resolveLength(", "resolveFlaccid(", "resolveRadii(", "SpecGuard", "ZoneGuard",
            "1.0 /", "Gjk", "Epa",
        )
        val TOP_DECL = Regex(
            "^(?:@\\w+(?:\\([^)]*\\))?\\s*)*" +
                "(?:(?!internal\\b|private\\b)(?:const\\s+)?(?:data\\s+|sealed\\s+|abstract\\s+|enum\\s+)*" +
                "(?:class|interface|object|fun|val|var|typealias)\\b)",
        )
    }
}
