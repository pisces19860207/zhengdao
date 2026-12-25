// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 891 定稿 · 源码门禁：钉住「入口即拒无 decode/IO」「拒绝枚举仅三项」「原图不落盘」
// 「声明默认不勾」「点值必标估算与误差源」这些**纯函数单测摸不到**的结构性约束。
package com.example.zhengdao.baopu.photo

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 891 纯契约的源码门禁（只扫新增契约文件，不改任何视觉老链）。 */
class PhotoRequestPolicySourceGateTest {

    private val rel = "src/main/java/com/example/zhengdao/baopu/photo/PhotoRequestPolicy.kt"
    private val raw: String get() = SrcRoots.find(rel).readText()

    /** 去注释后的源码（KDoc 里提到 API 名不算引用）。 */
    private fun codeOnly(text: String): String =
        text.split("\n").joinToString("\n") { it.substringBefore("//") }
            .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")

    /** 唯一子串锚（ContentAnchor：不重叠子串，0 / >1 都红，不读行号）。 */
    private fun assertUniqueAnchor(anchor: String) {
        assertEquals(anchor, emptyList<String>(), ContentAnchor.violations(raw, anchor))
    }

    /** 配平括号取参数表（跳字符串字面量，避免参数表默认值里的括号误判）。 */
    private fun paramsOf(code: String, signature: String): String {
        val start = code.indexOf(signature)
        check(start >= 0) { "找不到签名：$signature" }
        val open = code.indexOf('(', start)
        check(open >= 0) { "找不到参数表左括号：$signature" }
        var depth = 0
        var inStr = false
        var i = open
        while (i < code.length) {
            val c = code[i]
            if (inStr) {
                if (c == 92.toChar()) i += 2 else if (c == '"') inStr = false
            } else when (c) {
                '"' -> inStr = true
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) return code.substring(open + 1, i)
                }
            }
            i++
        }
        error("括号未配平：$signature")
    }

    /** 取 enum 体里的常量名（去行注释与空行）。 */
    private fun enumEntries(code: String, name: String): List<String> {
        val head = "enum class $name {"
        val start = code.indexOf(head)
        check(start >= 0) { "找不到枚举：$name" }
        val from = start + head.length
        val to = code.indexOf('}', from)
        check(to > from) { "枚举体未闭合：$name" }
        return code.substring(from, to).lines()
            .map { it.trim().substringBefore("//").trim().trimEnd(',').trim() }
            .filter { it.isNotEmpty() }
    }

    // ── ① 拒绝枚举仅三项 ────────────────────────────────────────────────────

    @Test
    fun `S1_拒绝枚举恰好三项_允许路径恰好三项`() {
        val code = codeOnly(raw)
        assertUniqueAnchor("enum class RefusalReason {")
        assertUniqueAnchor("enum class AllowedUse {")
        assertEquals(
            listOf("MINOR", "PUBLIC_FIGURE", "UNAUTHORIZED_SHOT"),
            enumEntries(code, "RefusalReason"),
        )
        assertEquals(
            listOf("TIER_EXTRACT", "SIZE_INFERENCE", "STYLE_REFERENCE"),
            enumEntries(code, "AllowedUse"),
        )
        assertFalse("允许路径里不许有生成人脸", code.contains("FACE") || code.contains("GENERATE"))
    }

    // ── ② 入口即拒先于声明，且入口签名不接触图像 ────────────────────────────

    @Test
    fun `S2_唯一入口先拒后声明且参数表没有图像类型`() {
        val code = codeOnly(raw)
        assertUniqueAnchor("fun evaluate(")
        val params = paramsOf(code, "fun evaluate(")
        assertTrue("声明参数是入口之一", params.contains("declaration: Declaration"))
        assertTrue("三类拒绝类别由上游作为输入传入", params.contains("refusalCategories: Set<RefusalReason>"))
        val imageTypes = listOf("ByteArray", "File", "Uri", "Bitmap", "Image", "Path", "dataUrl", "bytes")
        imageTypes.forEach {
            assertFalse("入口参数表不许出现图像类型 $it：$params", params.contains(it))
        }
        assertUniqueAnchor("refusalCategories.isNotEmpty() -> Outcome.Refused(")
        assertUniqueAnchor("declaration == Declaration.NONE -> Outcome.ConditionNotMet")
        val refuseAt = code.indexOf("refusalCategories.isNotEmpty() -> Outcome.Refused(")
        val conditionAt = code.indexOf("declaration == Declaration.NONE -> Outcome.ConditionNotMet")
        assertTrue("三类拒绝必须排在声明判据之前（入口即拒）", refuseAt in 1 until conditionAt)
        assertFalse("条件未满足分支不许进 Refused", code.contains("Outcome.ConditionNotMet.let"))
    }

    // ── ⑤ 零 decode / IO / 缓存 / 训练 ──────────────────────────────────────

    @Test
    fun `S3_纯契约零解码零IO零缓存零训练`() {
        val code = codeOnly(raw)
        val forbidden = listOf(
            "Bitmap", "ImageDecoder", "MediaStore", "ContentResolver", "ImageIO",
            "Base64", "OpenCV", "FaceDetector", "android.", "java.io", "javax.imageio",
            "File(", "readBytes", "writeBytes", "FileOutputStream", "InputStream",
            "Cache", "cache", "train", "Train", "dataUrl",
        )
        forbidden.forEach {
            assertFalse("891 契约代码里不许出现 $it（不解码、不缓存、不落盘、不训练）", code.contains(it))
        }
    }

    // ── ④⑤ 原图不落盘＋日志只有固定事件 ────────────────────────────────────

    @Test
    fun `S4_原图不落盘_档位可存_拒绝日志无参`() {
        val code = codeOnly(raw)
        assertUniqueAnchor("const val REFUSAL_LOG_EVENT: String = \"拒绝一次影像请求\"")
        assertUniqueAnchor(
            "fun mayPersist(item: StorageClass): Boolean = item == StorageClass.EXTRACTED_TIER_OR_RANGE",
        )
        assertUniqueAnchor("data class Refused(val reasons: Set<RefusalReason>) : Outcome {")
        assertTrue("拒绝日志必须是无参常量 getter", code.contains("val logEvent: String get() = REFUSAL_LOG_EVENT"))
        assertFalse("拒绝日志不许拼入任何变量", code.contains("REFUSAL_LOG_EVENT +"))
    }

    // ── ③ 点值估算＋误差源＋禁精度承诺 ──────────────────────────────────────

    @Test
    fun `S5_点值估算误差源与精度承诺三条判据都在源码里`() {
        val code = codeOnly(raw)
        assertUniqueAnchor("if (inference.precisionPromised) add(InferenceViolation.PRECISION_PROMISE)")
        assertUniqueAnchor(
            "if (inference.kind == InferenceKind.POINT && !inference.estimated) {",
        )
        assertUniqueAnchor(
            "if (inference.kind != InferenceKind.TIER && inference.errorSources.isEmpty()) {",
        )
        assertTrue("点值输出必须带「估算」标记", code.contains("InferenceKind.POINT ->"))
        assertTrue("区间与点值输出必须带误差来源", code.contains("误差来源："))
        assertTrue("违规时不许输出推断文本", code.contains("if (verify(inference).isNotEmpty()) return null"))
    }

    // ── ② 声明默认不勾 ──────────────────────────────────────────────────────

    @Test
    fun `S6_声明默认不勾_且只列两个勾选项`() {
        val code = codeOnly(raw)
        assertUniqueAnchor("val default: Declaration = Declaration.NONE")
        assertUniqueAnchor("val options: List<Declaration> = listOf(Declaration.SELF, Declaration.CONSENT)")
        assertFalse("默认不许预勾", code.contains("val default: Declaration = Declaration.SELF"))
        assertFalse("默认不许预勾", code.contains("val default: Declaration = Declaration.CONSENT"))
    }

    @Test
    fun `S7_无真实入口时标明未接线`() {
        assertUniqueAnchor("const val WIRING_STATUS: String = \"NOT_WIRED\"")
    }
}
