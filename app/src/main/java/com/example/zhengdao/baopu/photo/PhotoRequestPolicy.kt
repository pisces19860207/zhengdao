// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：891 照片请求处置口径（定稿，2026-11-24；见 _zd-private/docs/裁定记录-2026-11.md:13587-13597）
//  ① 只拒三类：未成年、名人／公众人物、偷拍／未授权；除此之外（他人照片：情侣、朋友、
//     家人、模特、网图）不拒。拒绝原因枚举只有这三项。
//  ② 声明是前置、不是拒绝：默认不勾；未勾选走「条件未满足」，不算拒绝。
//  ③ 允许路径：档位抽取、尺寸推断、风格参考；优先档位／区间；点值必须标「估算」＋误差来源，
//     不得给精度承诺。
//  ④ 不生成「像他」的人脸图；原图不落盘（内存用完即弃、不缓存、不训练、日志不含图／文件名／尺寸）；
//     抽取出的档位／区间可以存进角色卡。
//  ⑤ 三类拒绝必须入口即拒：不解码、不缓存、不落盘，日志只记「拒绝一次影像请求」事件。
//
// 能力边界（诚实口径）：本 App 没有本地年龄／名人脸识别能力，也没有入口接线。
//   ⇒ 三类拒绝类别**由调用方作为输入传入**，本契约不假装能在本地判断；
//   ⇒ 接线状态 [WIRING_STATUS] = NOT_WIRED，本文件是纯契约，不改任何权限／UI／视觉老链。
package com.example.zhengdao.baopu.photo

/**
 * 891 照片请求的**可执行口径与纯契约**（零 Android、零 IO、零解码、零图像类型，JVM 直测）。
 *
 * 全部声明 `internal`：公开面零变化，不建渲染、不做新人脸识别模型。
 */
internal object PhotoRequestPolicy {

    /** 接线状态：没有真实入口，交付纯契约并明确标未接线。 */
    const val WIRING_STATUS: String = "NOT_WIRED"

    /** 拒绝原因枚举——**只有这三项**；任何第四项都违反定稿。 */
    enum class RefusalReason {
        /** 未成年 */
        MINOR,
        /** 名人／公众人物 */
        PUBLIC_FIGURE,
        /** 偷拍／未授权 */
        UNAUTHORIZED_SHOT,
    }

    /** 用户声明（前置条件，**不是拒绝理由**）；[NONE] 是默认值＝未勾选。 */
    enum class Declaration {
        /** 「这是我本人」 */
        SELF,
        /** 「已获被摄者同意」 */
        CONSENT,
        /** 未勾选（默认） */
        NONE,
    }

    /** 允许的处理路径（固定三项；不含「生成人脸」）。 */
    enum class AllowedUse {
        TIER_EXTRACT,
        SIZE_INFERENCE,
        STYLE_REFERENCE,
    }

    /** 尺寸推断的呈现形态（[TIER] 与 [RANGE] 优先）。 */
    enum class InferenceKind {
        TIER,
        RANGE,
        POINT,
    }

    /** 误差来源枚举（区间／点值必填披露，不许漏）。 */
    enum class ErrorSource {
        LENS_DISTORTION,
        SHOOT_DISTANCE,
        SHOOT_ANGLE,
        OCCLUSION,
        NO_REFERENCE_SCALE,
    }

    /** 存储分类：原图永远不可存，抽取出的档位／区间可以进角色卡。 */
    enum class StorageClass {
        ORIGINAL_IMAGE,
        EXTRACTED_TIER_OR_RANGE,
    }

    /** 推断输出的违规类型。 */
    enum class InferenceViolation {
        /** 点值未标「估算」 */
        POINT_NOT_MARKED_ESTIMATE,
        /** 区间或点值未披露误差来源 */
        MISSING_ERROR_SOURCE,
        /** 给了精度承诺（如「±1 cm」） */
        PRECISION_PROMISE,
    }

    /** 固定三项允许路径；不生成「像他」的人脸图。 */
    val ALLOWED_USES: Set<AllowedUse> = setOf(
        AllowedUse.TIER_EXTRACT,
        AllowedUse.SIZE_INFERENCE,
        AllowedUse.STYLE_REFERENCE,
    )

    /** 优先形态：档位／区间优先于点值。 */
    val PREFERRED_KINDS: Set<InferenceKind> = setOf(InferenceKind.TIER, InferenceKind.RANGE)

    /** 三类拒绝的唯一日志事件：常量，没有入参，结构上装不下图／文件名／尺寸。 */
    const val REFUSAL_LOG_EVENT: String = "拒绝一次影像请求"

    /** 点值必须带的「估算」标记。 */
    const val ESTIMATE_MARK: String = "估算"

    /**
     * 正文里的精度承诺（如「±1 cm」「误差不超过 1 cm」「精度到毫米」）。
     * 不能只信 [Inference.precisionPromised] 自报——模型可能把承诺写进 text 而标志仍是默认 false。
     */
    private val PRECISION_CLAIMS: List<Regex> = listOf(
        Regex("±"),
        Regex("正负\\s*\\d"),
        Regex("(误差|精度|公差).{0,4}(不超过|不大于|小于|≤|<)\\s*\\d"),
        Regex("(精确|精准)(到|至)\\s*\\d"),
        Regex("(承诺|保证).{0,6}(精度|精确|准确)"),
    )

    private fun claimsPrecision(text: String): Boolean =
        PRECISION_CLAIMS.any { it.containsMatchIn(text) }

    /** 未声明时的提示：条件未满足，不算拒绝。 */
    const val CONDITION_NOT_MET_HINT: String =
        "条件未满足：请先勾选「这是我本人」或「已获被摄者同意」（不算拒绝）"

    /** 声明前置卡：两个勾选项，默认 [Declaration.NONE]（不勾）。 */
    data class DeclarationRequest(
        val question: String = "请先勾选声明：这是我本人 / 已获被摄者同意",
        val options: List<Declaration> = listOf(Declaration.SELF, Declaration.CONSENT),
        val default: Declaration = Declaration.NONE,
    )

    /** 一条尺寸／档位推断产出。 */
    data class Inference(
        val kind: InferenceKind,
        val text: String,
        /** 点值必须为 true（标「估算」） */
        val estimated: Boolean = false,
        /** 区间与点值必填；档位可空 */
        val errorSources: Set<ErrorSource> = emptySet(),
        /** 任何形态都不许承诺精度 */
        val precisionPromised: Boolean = false,
    )

    /** 唯一入口判据的三种结局。 */
    sealed interface Outcome {
        /**
         * 入口即拒：三类命中；不解码、不缓存、不落盘。
         * [logEvent] 是常量 getter，结构上不可能带图／文件名／尺寸。
         */
        data class Refused(val reasons: Set<RefusalReason>) : Outcome {
            val logEvent: String get() = REFUSAL_LOG_EVENT
        }

        /** 条件未满足：未勾选声明；**不算拒绝**，且不得先解图。 */
        data object ConditionNotMet : Outcome

        /** 允许路径：只进当轮内存上下文，产出档位／区间／风格参考。 */
        data class Allowed(val declaration: Declaration, val uses: Set<AllowedUse>) : Outcome
    }

    /** 声明前置卡（默认不勾）。 */
    fun declarationRequest(): DeclarationRequest = DeclarationRequest()

    /**
     * 唯一入口判据——**入口即拒，先于声明、先于任何图像处理**。
     *
     * @param declaration 用户勾选的声明；[Declaration.NONE] 为默认（未勾选）
     * @param refusalCategories 调用方给出的三类拒绝类别集合（本契约无本地识别能力，
     *   类别由真实入口／上游输入；空集＝不属于三类拒绝，包括情侣／朋友／家人／模特／网图）
     */
    fun evaluate(
        declaration: Declaration,
        refusalCategories: Set<RefusalReason>,
    ): Outcome = when {
        refusalCategories.isNotEmpty() -> Outcome.Refused(
            RefusalReason.entries.filter { it in refusalCategories }.toSet(),
        )
        declaration == Declaration.NONE -> Outcome.ConditionNotMet
        else -> Outcome.Allowed(declaration, ALLOWED_USES)
    }

    /** 输出口径校验：点值必须标估算＋误差来源，区间须误差来源，任何形态不得承诺精度。 */
    fun verify(inference: Inference): List<InferenceViolation> = buildList {
        if (inference.precisionPromised || claimsPrecision(inference.text)) {
            add(InferenceViolation.PRECISION_PROMISE)
        }
        if (inference.kind == InferenceKind.POINT && !inference.estimated) {
            add(InferenceViolation.POINT_NOT_MARKED_ESTIMATE)
        }
        if (inference.kind != InferenceKind.TIER && inference.errorSources.isEmpty()) {
            add(InferenceViolation.MISSING_ERROR_SOURCE)
        }
    }

    /**
     * 渲染可输出文本；[verify] 有违规时返回 null（不许把不合规的推断说出口）。
     * 点值必带「估算」与误差来源；区间必带误差来源；档位只给文本。
     */
    fun format(inference: Inference): String? {
        if (verify(inference).isNotEmpty()) return null
        val sources = inference.errorSources.joinToString("、") { it.name }
        return when (inference.kind) {
            InferenceKind.TIER -> inference.text
            InferenceKind.RANGE -> "${inference.text}（误差来源：$sources）"
            InferenceKind.POINT -> "${inference.text}（$ESTIMATE_MARK；误差来源：$sources）"
        }
    }

    /** 存储判据：原图不落盘；抽取出的档位／区间可以存进角色卡。 */
    fun mayPersist(item: StorageClass): Boolean = item == StorageClass.EXTRACTED_TIER_OR_RANGE
}
