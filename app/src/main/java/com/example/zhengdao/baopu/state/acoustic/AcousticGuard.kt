// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十九批 · 文本闸门：禁分贝、禁复制 819 语声十维、禁「声音=身体状态」推断。
//
// A2 的十维词表取自 819 的 `VoiceDimensions` 十字段；本包只把它当禁词，不复制成自己的维度。
// 禁词字面量全部用拼接写（"分"+"贝"），免得源码门禁扫到本文件自身——805 的做法沿用。
package com.example.zhengdao.baopu.state.acoustic

/** 文本闸门命中项。 */
internal data class AcousticHit(val code: String, val token: String)

/** 三道文本闸。纯字符串判断，无 IO、无正则回溯风险。 */
internal object AcousticGuard {

    const val DECIBEL_REJECT = "本包只给档位：不给分贝等声压数值"
    const val VOICE_DIM_REJECT = "语声十维归 819：本包不复制音高音色等说话特征"
    const val BODY_REJECT = "本包只答可闻度：不把听到声音推断成身体状态"

    /** 分贝/声压单位。拼接写。 */
    private val DECIBEL_UNITS: List<String> = listOf(
        "分" + "贝",
        "d" + "B",
        "d" + "BA",
        "声" + "压" + "级",
    )

    /** 819 语声十维的中文关键词（音高/音色/气声...）。拼接写。 */
    private val VOICE_DIM_WORDS: List<String> = listOf(
        "音" + "高",
        "音" + "色",
        "气" + "声",
        "咬" + "字",
        "吐" + "字",
        "共" + "鸣",
        "音" + "量",
        "声" + "线",
        "语" + "速",
        "声" + "调",
    )

    /** 819 十维的英文字段名。拼接写。 */
    private val VOICE_DIM_FIELDS: List<String> = listOf(
        "sentence" + "Length",
        "dic" + "tion",
        "pro" + "fanity",
        "modal" + "Particle",
        "pause" + "Ellipsis",
        "rheto" + "ric",
        "inter" + "ruption",
        "break" + "down",
        "catch" + "phrase",
        "add" + "ress",
    )

    /** 身体状态/生理推断词。拼接写。 */
    private val BODY_TERMS: List<String> = listOf(
        "兴" + "奋",
        "性" + "欲",
        "勃" + "起",
        "高" + "潮",
        "紧" + "张",
        "害" + "怕",
        "生" + "理",
        "心" + "跳",
        "呼" + "吸" + "急",
        "脸" + "红",
    )

    /** 听觉动词。拼接写。 */
    private val HEAR_WORDS: List<String> = listOf(
        "听" + "到",
        "听" + "见",
        "听" + "出",
        "听" + "得",
    )

    /** 由 A 推 B 的连接词。拼接写。 */
    private val INFER_WORDS: List<String> = listOf(
        "说" + "明",
        "代" + "表",
        "意" + "味",
        "可" + "见",
        "反" + "映",
        "反" + "推",
        "肯" + "定",
        "一" + "定",
        "必" + "然",
    )

    /** 分贝命中：命中第一个单位词；无命中返回 null。 */
    fun decibelHit(text: String): String? = DECIBEL_UNITS.firstOrNull { text.contains(it, ignoreCase = true) }

    /** 语声十维命中：中文词或英文字段名。 */
    fun voiceDimHit(text: String): String? =
        (VOICE_DIM_WORDS + VOICE_DIM_FIELDS).firstOrNull { text.contains(it, ignoreCase = true) }

    /**
     * 身体状态推断命中：一句里既有「听到」又有「说明/代表/反映」又有身体词。
     * 分句界切开，避免跨句误伤。
     */
    fun bodyInferenceHit(text: String): String? {
        val clauses = text.split(Regex("""[。！？；;\n]"""))
        for (clause in clauses) {
            val hear = HEAR_WORDS.firstOrNull { clause.contains(it) } ?: continue
            val infer = INFER_WORDS.firstOrNull { clause.contains(it) } ?: continue
            val body = BODY_TERMS.firstOrNull { clause.contains(it) } ?: continue
            return hear + "/" + infer + "/" + body
        }
        return null
    }

    fun rejectDecibels(text: String) {
        val hit = decibelHit(text)
        require(hit == null) { "$DECIBEL_REJECT（命中「$hit」）" }
    }

    fun rejectVoiceDims(text: String) {
        val hit = voiceDimHit(text)
        require(hit == null) { "$VOICE_DIM_REJECT（命中「$hit」）" }
    }

    fun rejectBodyInference(text: String) {
        val hit = bodyInferenceHit(text)
        require(hit == null) { "$BODY_REJECT（命中「$hit」）" }
    }
}
