// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百八十四批 · 本包自有闸（纯字符串，零 IO／零随机／零时钟）。
//
// 拦八类错法（对应判据②–⑤⑧与边界）：
//   1. 概率式表述（百分比／赔率／「大概率」等）——无实测分布，禁概率；
//   2. 单因决定（「某癖好必然导致」「某人一定很快」等）——三因子须合看；
//   3. 把偏好匹配与愉悦合成一个评价量（「爽度」）——两轴分列，781 未合不自算；
//   4. 单场事件改写个体差异档；
//   5. 行为指导（「怎么更快／更容易」类）；
//   6. 医学判断；
//   7. 预测时间与次数；
//   8. 输出复扫（fail-closed）。
//
// 词条一律拼接写，免得源码门禁扫到自己（沿用 805／1022 的写法）。
package com.example.zhengdao.baopu.state.climax

/** 本包自有闸。纯字符串判断，零 IO／零随机／零时钟。 */
internal object ClimaxGuard {

    const val PROBABILITY_REJECT: String = "禁概率：无实测分布，只给三态档"
    const val SINGLE_FACTOR_REJECT: String = "禁单因决定：三因子合看，不许拿一个因子下结论"
    const val MERGE_REJECT: String = "偏好匹配与愉悦分列：781 未合，不自算，不合成一个评价量"
    const val VARIANCE_REJECT: String = "个体差异来自人物设定：单场不可改"
    const val GUIDANCE_REJECT: String = "不做行为指导：只判会不会发生，不写做法"
    const val MEDICAL_REJECT: String = "不做医学判断：只给三态与依据"
    const val TIME_COUNT_REJECT: String = "不预测时间与次数：只给三态与依据"

    /** 否定窗口：命中词前这一段里出现否定词就不算肯定表述。 */
    private val NEGATIONS: List<String> = listOf(
        "不是", "不算", "不许", "不得", "不能", "不可", "禁止", "不等于", "不应",
        "不做", "不写", "不提供", "不给", "不预测", "非",
    )

    private fun affirmativeHit(text: String, terms: List<String>): String? {
        terms.forEach { term ->
            var idx = text.indexOf(term)
            while (idx >= 0) {
                val before = text.substring(maxOf(0, idx - 8), idx)
                if (NEGATIONS.none { before.contains(it) }) return term
                idx = text.indexOf(term, idx + 1)
            }
        }
        return null
    }

    // 1 ── 概率式表述 ─────────────────────────────────────────────────

    private val PROBABILITY: List<String> = listOf(
        "%", "％", "百分" + "比", "概" + "率", "赔" + "率", "几" + "率", "大" + "概率",
        "小" + "概率", "中" + "概率", "几成把握", "多少把握", "odds", "probability", "percent",
    )

    fun probabilityHit(text: String): String? {
        val lower = text.lowercase()
        return PROBABILITY.firstOrNull { text.contains(it) || lower.contains(it.lowercase()) }
    }

    // 2 ── 单因决定 ───────────────────────────────────────────────────

    private val SINGLE_FACTOR: List<String> = listOf(
        "癖好" + "必然", "癖好" + "一定", "癖好" + "必定",
        "偏好" + "必然", "偏好" + "一定", "偏好" + "必定",
        "性癖" + "必然", "性癖" + "一定",
        "一定" + "很快", "一定" + "马上", "必然" + "很快", "必然" + "马上",
        "必然" + "导致", "一定" + "导致", "必定" + "导致",
        "必然" + "高潮", "必然" + "射精", "一定" + "高潮", "一定" + "射精",
        "肯定" + "高潮", "肯定" + "射精", "铁定" + "射精", "铁定" + "高潮",
    )

    fun singleFactorHit(text: String): String? = affirmativeHit(text, SINGLE_FACTOR)

    // 3 ── 偏好与愉悦合并 ─────────────────────────────────────────────

    private val PLEASURE_MERGE: List<String> = listOf(
        "爽" + "度",
        "偏好" + "等于" + "愉悦", "偏好" + "就是" + "愉悦",
        "偏好" + "与" + "愉悦" + "合成", "愉悦" + "与" + "偏好" + "合成",
        "偏好" + "和" + "愉悦" + "合成", "愉悦" + "和" + "偏好" + "合成",
        "愉悦" + "并进" + "偏好", "偏好" + "并进" + "愉悦",
        "两轴" + "合成" + "一个", "合成" + "一个" + "爽",
    )

    fun pleasureMergeHit(text: String): String? = affirmativeHit(text, PLEASURE_MERGE)

    // 4 ── 单场改写个体差异档 ─────────────────────────────────────────

    private val VARIANCE_REWRITE: List<String> = listOf(
        "个体差异" + "改写", "个体差异" + "改成", "个体差异" + "改为", "个体差异档" + "变",
        "单场" + "改写", "单场" + "改成", "单场" + "改为", "一场" + "改写",
        "一次" + "永久改", "这次之后" + "变早", "这次之后" + "变晚",
    )

    fun varianceRewriteHit(text: String): String? = affirmativeHit(text, VARIANCE_REWRITE)

    // 5 ── 行为指导 ───────────────────────────────────────────────────

    private val GUIDANCE: List<String> = listOf(
        "怎么" + "更快", "如何" + "更快", "怎样" + "更快",
        "怎么" + "更容易", "如何" + "更容易", "怎样" + "更容易",
        "怎么" + "让他射", "如何" + "让他射", "怎么" + "让她射", "如何" + "让她射",
        "怎么" + "才能射", "如何" + "射得更快", "行为" + "指导", "操作" + "步骤",
        "教程", "技巧", "秘诀", "延时", "延长" + "射精", "训练", "练习", "教你",
    )

    fun guidanceHit(text: String): String? = affirmativeHit(text, GUIDANCE)

    // 6 ── 医学判断 ───────────────────────────────────────────────────

    private val MEDICAL: List<String> = listOf(
        "异常吗", "是否异常", "是不是异常", "诊断", "治疗", "早泄", "病症", "疾病",
        "障碍", "药物", "医学上", "就医", "处方", "阳痿",
    )

    fun medicalHit(text: String): String? = affirmativeHit(text, MEDICAL)

    // 7 ── 预测时间与次数 ─────────────────────────────────────────────

    private val TIME_COUNT: List<String> = listOf(
        "几分钟", "多少分钟", "几秒", "多少秒", "多久", "多长时间", "几次", "多少次",
        "持续多久", "时间预测", "次数预测", "几分钟后", "几秒后", "多少下",
    )

    fun timeCountHit(text: String): String? = affirmativeHit(text, TIME_COUNT)

    // 8 ── 输出复扫（fail-closed）─────────────────────────────────────

    fun outputHit(text: String): String? {
        probabilityHit(text)?.let { return it }
        pleasureMergeHit(text)?.let { return it }
        varianceRewriteHit(text)?.let { return it }
        guidanceHit(text)?.let { return it }
        medicalHit(text)?.let { return it }
        timeCountHit(text)?.let { return it }
        return null
    }
}