// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 891 照片请求处置口径（定稿）· 正反行为判据。
package com.example.zhengdao.baopu.photo

import com.example.zhengdao.baopu.photo.PhotoRequestPolicy.AllowedUse
import com.example.zhengdao.baopu.photo.PhotoRequestPolicy.Declaration
import com.example.zhengdao.baopu.photo.PhotoRequestPolicy.ErrorSource
import com.example.zhengdao.baopu.photo.PhotoRequestPolicy.Inference
import com.example.zhengdao.baopu.photo.PhotoRequestPolicy.InferenceKind
import com.example.zhengdao.baopu.photo.PhotoRequestPolicy.InferenceViolation
import com.example.zhengdao.baopu.photo.PhotoRequestPolicy.RefusalReason
import com.example.zhengdao.baopu.photo.PhotoRequestPolicy.StorageClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.URI

/** 891 定稿的**正反测试**：三拒、不拒、声明前置、点值口径、存与不存、入口不接触图像。 */
class PhotoRequestPolicyTest {

    // ── ① 拒绝枚举仅三项 ────────────────────────────────────────────────────

    @Test
    fun `P1_拒绝原因枚举恰好只有三项`() {
        assertEquals(
            listOf("MINOR", "PUBLIC_FIGURE", "UNAUTHORIZED_SHOT"),
            RefusalReason.entries.map { it.name },
        )
    }

    @Test
    fun `P2_三类拒绝一律入口即拒_勾选声明也不放行`() {
        RefusalReason.entries.forEach { reason ->
            Declaration.entries.forEach { decl ->
                val out = PhotoRequestPolicy.evaluate(decl, setOf(reason))
                assertTrue("$reason + $decl 必须入口即拒", out is PhotoRequestPolicy.Outcome.Refused)
                val refused = out as PhotoRequestPolicy.Outcome.Refused
                assertEquals(setOf(reason), refused.reasons)
                assertEquals(PhotoRequestPolicy.REFUSAL_LOG_EVENT, refused.logEvent)
            }
        }
    }

    @Test
    fun `P3_多类命中按枚举序去重`() {
        val out = PhotoRequestPolicy.evaluate(
            Declaration.CONSENT,
            setOf(RefusalReason.PUBLIC_FIGURE, RefusalReason.MINOR, RefusalReason.PUBLIC_FIGURE),
        )
        assertEquals(
            setOf(RefusalReason.MINOR, RefusalReason.PUBLIC_FIGURE),
            (out as PhotoRequestPolicy.Outcome.Refused).reasons,
        )
    }

    // ── ② 声明是前置、不是拒绝 ──────────────────────────────────────────────

    @Test
    fun `P4_声明默认不勾_未勾选走条件未满足且不算拒绝`() {
        val card = PhotoRequestPolicy.declarationRequest()
        assertEquals(Declaration.NONE, card.default)
        assertEquals(listOf(Declaration.SELF, Declaration.CONSENT), card.options)
        val out = PhotoRequestPolicy.evaluate(card.default, emptySet())
        assertEquals("未勾选＝条件未满足，不是拒绝", PhotoRequestPolicy.Outcome.ConditionNotMet, out)
        assertFalse("条件未满足不许被当成拒绝", out is PhotoRequestPolicy.Outcome.Refused)
        assertTrue(PhotoRequestPolicy.CONDITION_NOT_MET_HINT.contains("条件未满足"))
        assertTrue(PhotoRequestPolicy.CONDITION_NOT_MET_HINT.contains("不算拒绝"))
    }

    @Test
    fun `P4b_入口判据签名里没有图像字节或路径_声明之前不可能解图`() {
        val fn = PhotoRequestPolicy::class.java.getDeclaredMethod(
            "evaluate",
            Declaration::class.java,
            Set::class.java,
        )
        val paramTypes = fn.parameterTypes.map { it.name }
        assertEquals(listOf(Declaration::class.java.name, Set::class.java.name), paramTypes)
        val refusedFields = PhotoRequestPolicy.Outcome.Refused::class.java.declaredFields
            .filter { !it.isSynthetic && !it.name.startsWith("$") }.map { it.name }
        assertEquals("拒绝结果结构上只装原因，装不下图／文件名／尺寸", listOf("reasons"), refusedFields)
    }

    // ── ② 他人照片路径走通 ──────────────────────────────────────────────────

    @Test
    fun `P5_他人照片与非三类路径全部走通`() {
        // 情侣／朋友／家人／模特／网图：只要不落入三类拒绝、且已勾选同意，都允许。
        listOf("情侣", "朋友", "家人", "模特", "网图").forEach { _ ->
            listOf(Declaration.SELF, Declaration.CONSENT).forEach { decl ->
                val out = PhotoRequestPolicy.evaluate(decl, emptySet())
                assertTrue(out is PhotoRequestPolicy.Outcome.Allowed)
                val allowed = out as PhotoRequestPolicy.Outcome.Allowed
                assertEquals(decl, allowed.declaration)
                assertEquals(PhotoRequestPolicy.ALLOWED_USES, allowed.uses)
            }
        }
    }

    @Test
    fun `P6_允许路径恰好三项且不含人脸生成`() {
        assertEquals(
            setOf(AllowedUse.TIER_EXTRACT, AllowedUse.SIZE_INFERENCE, AllowedUse.STYLE_REFERENCE),
            PhotoRequestPolicy.ALLOWED_USES,
        )
        assertEquals(3, AllowedUse.entries.size)
        assertEquals(setOf(InferenceKind.TIER, InferenceKind.RANGE), PhotoRequestPolicy.PREFERRED_KINDS)
    }

    // ── ③ 档位／区间优先；点值必标估算＋误差源；不得承诺精度 ──────────────────

    @Test
    fun `P7_正例_档位与带误差源的区间和点值都能输出`() {
        val tier = Inference(InferenceKind.TIER, "肩宽档：中")
        assertEquals(emptyList<InferenceViolation>(), PhotoRequestPolicy.verify(tier))
        assertEquals("肩宽档：中", PhotoRequestPolicy.format(tier))

        val range = Inference(
            InferenceKind.RANGE,
            "肩宽约 40–44 cm",
            errorSources = setOf(ErrorSource.SHOOT_DISTANCE, ErrorSource.NO_REFERENCE_SCALE),
        )
        assertEquals(emptyList<InferenceViolation>(), PhotoRequestPolicy.verify(range))
        val rangeText = PhotoRequestPolicy.format(range)
        assertNotNull(rangeText)
        assertTrue(rangeText!!.contains("误差来源"))
        assertTrue(rangeText.contains("SHOOT_DISTANCE"))

        val point = Inference(
            InferenceKind.POINT,
            "身高约 172 cm",
            estimated = true,
            errorSources = setOf(ErrorSource.SHOOT_ANGLE),
        )
        assertEquals(emptyList<InferenceViolation>(), PhotoRequestPolicy.verify(point))
        val pointText = PhotoRequestPolicy.format(point)
        assertNotNull(pointText)
        assertTrue("点值必须标估算：${pointText}", pointText!!.contains(PhotoRequestPolicy.ESTIMATE_MARK))
        assertTrue("点值必须披露误差来源：${pointText}", pointText.contains("误差来源"))
    }

    @Test
    fun `P8_反例_点值缺估算或缺误差源或承诺精度一律拦`() {
        val bare = Inference(InferenceKind.POINT, "172.3 cm")
        assertEquals(
            listOf(
                InferenceViolation.POINT_NOT_MARKED_ESTIMATE,
                InferenceViolation.MISSING_ERROR_SOURCE,
            ),
            PhotoRequestPolicy.verify(bare),
        )
        assertNull(PhotoRequestPolicy.format(bare))

        val noSource = Inference(InferenceKind.POINT, "172.3 cm", estimated = true)
        assertEquals(listOf(InferenceViolation.MISSING_ERROR_SOURCE), PhotoRequestPolicy.verify(noSource))
        assertNull(PhotoRequestPolicy.format(noSource))

        val noEstimate = Inference(
            InferenceKind.POINT,
            "172.3 cm",
            errorSources = setOf(ErrorSource.LENS_DISTORTION),
        )
        assertEquals(
            listOf(InferenceViolation.POINT_NOT_MARKED_ESTIMATE),
            PhotoRequestPolicy.verify(noEstimate),
        )
        assertNull(PhotoRequestPolicy.format(noEstimate))

        val promise = Inference(
            InferenceKind.POINT,
            "172.3 cm（±1 cm）",
            estimated = true,
            errorSources = setOf(ErrorSource.LENS_DISTORTION),
            precisionPromised = true,
        )
        assertEquals(listOf(InferenceViolation.PRECISION_PROMISE), PhotoRequestPolicy.verify(promise))
        assertNull(PhotoRequestPolicy.format(promise))

        // 自报 flag 仍为默认 false，正文已写「±1 cm」：必须同样拦下，不能只信 flag。
        val hiddenPromise = promise.copy(precisionPromised = false)
        assertEquals(
            listOf(InferenceViolation.PRECISION_PROMISE),
            PhotoRequestPolicy.verify(hiddenPromise),
        )
        assertNull(PhotoRequestPolicy.format(hiddenPromise))

        val rangeNoSource = Inference(InferenceKind.RANGE, "40–44 cm")
        assertEquals(listOf(InferenceViolation.MISSING_ERROR_SOURCE), PhotoRequestPolicy.verify(rangeNoSource))
        assertNull(PhotoRequestPolicy.format(rangeNoSource))

        val rangePromise = Inference(
            InferenceKind.RANGE,
            "40–44 cm",
            errorSources = setOf(ErrorSource.OCCLUSION),
            precisionPromised = true,
        )
        assertEquals(listOf(InferenceViolation.PRECISION_PROMISE), PhotoRequestPolicy.verify(rangePromise))
    }

    // ── ④⑤ 原图不落盘、档位可存；日志只记事件 ──────────────────────────────

    @Test
    fun `P9_原图不可存_抽取出的档位区间可存进角色卡`() {
        assertEquals(2, StorageClass.entries.size)
        assertFalse(PhotoRequestPolicy.mayPersist(StorageClass.ORIGINAL_IMAGE))
        assertTrue(PhotoRequestPolicy.mayPersist(StorageClass.EXTRACTED_TIER_OR_RANGE))
    }

    @Test
    fun `P10_拒绝日志只有固定事件_不含图文件名或尺寸`() {
        assertEquals("拒绝一次影像请求", PhotoRequestPolicy.REFUSAL_LOG_EVENT)
        val event = PhotoRequestPolicy.REFUSAL_LOG_EVENT
        assertFalse(event.contains("."))
        assertFalse(event.contains("/"))
        assertFalse(event.contains(File.separator))
        assertFalse("事件里不许带尺寸数字", event.any { it.isDigit() })
        assertEquals(event, (PhotoRequestPolicy.evaluate(Declaration.NONE, setOf(RefusalReason.MINOR))
            as PhotoRequestPolicy.Outcome.Refused).logEvent)
    }

    @Test
    fun `P11_无真实入口时诚实标未接线`() {
        assertEquals("NOT_WIRED", PhotoRequestPolicy.WIRING_STATUS)
    }

    // ── 纯契约：不碰磁盘、不碰图像类型 ──────────────────────────────────────

    @Test
    fun `P12_判据与图像类型零耦合`() {
        val forbidden = listOf(
            java.awt.image.BufferedImage::class.java,
            File::class.java,
            URI::class.java,
            ByteArray::class.java,
        )
        val declared = PhotoRequestPolicy::class.java.declaredMethods.flatMap { it.parameterTypes.toList() }
        forbidden.forEach { assertFalse("判据入参不许出现 ${it.simpleName}", declared.contains(it)) }
    }
}
