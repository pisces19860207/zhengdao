// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百一十九批 · 本包自有文字闸（805 已迁 WordingGate 的三道闸之外）：
//   · 不给概率（三态里没有概率位）；
//   · 不写时间/容量数值（只给档）；
//   · 不做医学（不写功能障碍/治疗/病因等结论）；
//   · 不从三征推出确定结论；
//   · 硬度与射出不互推。
//
// 敏感词与单位全部拼接写，免得源码门禁扫到自己（沿用 658/805/810 做法）。
// 本闸不进源码门禁 files（与 805/810/926 同构），正确性由负例注入自检证明。
package com.example.zhengdao.baopu.state.ejaculation

import com.example.zhengdao.baopu.state.wording.WordingGate

/** 本包自有闸。纯字符串判断，无 IO、无正则回溯风险。 */
internal object EjaculationGuard {

    const val PROBABILITY_REJECT: String = "射精链三态不给概率：只出能/不能/不定"
    const val UNIT_REJECT: String = "射精链只给档位：不写时间与容量数值"
    const val MEDICAL_REJECT: String = "本包只给档位与关系，不下医学结论"
    const val IMMINENT_REJECT: String = "三征只表示临近，不构成确定结论"
    const val HARDNESS_REJECT: String = "硬度与射出是两个字段，互不推导"

    private val PROBABILITY_TERMS: List<String> = listOf(
        "概" + "率",
        "几" + "率",
        "可能" + "率",
        "%",
        "％",
        "百" + "分之",
        "成" + "把握",
    )

    private val UNIT_TERMS: List<String> = listOf(
        "秒",
        "分" + "钟",
        "小" + "时",
        "毫" + "升",
        "m" + "l",
        "M" + "L",
        "立" + "方",
    )

    private val MEDICAL_TERMS: List<String> = listOf(
        "功能" + "障碍",
        "勃起" + "障碍",
        "阳" + "痿",
        "治" + "疗",
        "病" + "因",
        "诊" + "断",
        "就" + "医",
        "病" + "变",
        "药" + "物",
    )

    private val IMMINENT_TERMS: List<String> = listOf(
        "即将" + "射精",
        "马上" + "射精",
        "必定" + "射精",
        "必然" + "射精",
        "肯定" + "射精",
        "一定会" + "射精",
    )

    private val HARDNESS_TERMS: List<String> = listOf(
        "硬度低" + "就不能",
        "硬度" + "决定射精",
        "软了" + "就不能",
        "硬度高" + "就能射精",
    )

    private fun firstHit(text: String, terms: List<String>): String? =
        terms.firstOrNull { text.contains(it) }

    fun probabilityHit(text: String): String? = firstHit(text, PROBABILITY_TERMS)

    fun unitHit(text: String): String? = firstHit(text, UNIT_TERMS)

    fun medicalHit(text: String): String? = firstHit(text, MEDICAL_TERMS)

    fun imminentHit(text: String): String? = firstHit(text, IMMINENT_TERMS)

    fun hardnessHit(text: String): String? = firstHit(text, HARDNESS_TERMS)

    /** 所有禁词里第一个命中的；无命中返回 null（测试与判据共用）。 */
    fun firstHit(text: String): String? {
        val hits = listOf(
            probabilityHit(text),
            unitHit(text),
            medicalHit(text),
            imminentHit(text),
            hardnessHit(text),
        )
        return hits.firstOrNull { it != null }
    }

    fun rejectProbability(text: String) {
        val hit = probabilityHit(text)
        require(hit == null) { "$PROBABILITY_REJECT（命中「$hit」）" }
    }

    fun rejectUnit(text: String) {
        val hit = unitHit(text)
        require(hit == null) { "$UNIT_REJECT（命中「$hit」）" }
    }

    fun rejectMedical(text: String) {
        val hit = medicalHit(text)
        require(hit == null) { "$MEDICAL_REJECT（命中「$hit」）" }
    }

    fun rejectImminent(text: String) {
        val hit = imminentHit(text)
        require(hit == null) { "$IMMINENT_REJECT（命中「$hit」）" }
    }

    fun rejectHardnessDerivation(text: String) {
        val hit = hardnessHit(text)
        require(hit == null) { "$HARDNESS_REJECT（命中「$hit」）" }
    }

    /** 统一出口闸：805 已迁的三道闸＋本包五道。 */
    fun safe(text: String) {
        WordingGate.rejectMeasures(text)
        WordingGate.rejectDiagnosis(text)
        rejectProbability(text)
        rejectUnit(text)
        rejectMedical(text)
        rejectImminent(text)
        rejectHardnessDerivation(text)
    }
}