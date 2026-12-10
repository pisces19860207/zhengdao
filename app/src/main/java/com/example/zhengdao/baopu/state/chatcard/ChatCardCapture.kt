// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百七十二批 · 捕获：从一句对话里抽「可稳定的数值／档」。
//
// 不是全文解析：只认一小撮**能落卡或能记账**的说法（身高／体重／体脂／肩宽／三轴档／
// 疤痣／抽烟饮酒／年龄／身份／口音／围度），别的一律不碰。宁可漏，不许猜。
//
// 三条纪律：
//   ① 值必须能对上 1207 的格：数值走 [SheetFields] 的 id，档名最终从既有词表取回
//      （本文件不立第二份档名表，`窄／中／宽` 这类字面只作自然语言线索，不作输出值）；
//   ② 引用句 ≤ 20 字，且尽量把命中的那句带进来（[quoteOf] 以命中点为中心截）；
//   ③ 一句话里同一格只取第一处，重复说法不叠条目（免得一次对话记两遍）。
package com.example.zhengdao.baopu.state.chatcard

import com.example.zhengdao.baopu.state.cardsheet.SheetFields

internal object ChatCardCapture {

    /** 中文数字（只用于「一米七八」这类身高说法）。 */
    private val CN_DIGIT: Map<Char, Int> = mapOf(
        '零' to 0, '〇' to 0, '一' to 1, '二' to 2, '两' to 2, '三' to 3, '四' to 4,
        '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9,
    )

    private val HEIGHT_METER_CN = Regex("""(?:一|1)\s*米\s*([零〇一二两三四五六七八九]{1,3})""")
    private val HEIGHT_METER_ARABIC = Regex("""(?:一|1)\s*米\s*(\d{2})""")
    private val HEIGHT_METER_DOT = Regex("""1\s*[.．]\s*(\d{2})\s*米""")
    private val HEIGHT_LABEL = Regex("""身高[^\d]{0,4}(\d{2,3})""")
    private val HEIGHT_UNIT = Regex("""(\d{3})\s*(?:cm|CM|厘米|公分)""")
    private val HEIGHT_PRONOUN = Regex("""[他她][\s,，:：]{0,2}(\d{3})(?!\s*(?:斤|公斤|kg|KG))""")

    private val WEIGHT_LABEL = Regex("""体重[^\d]{0,4}(\d{2,3}(?:[.．]\d)?)""")
    private val WEIGHT_UNIT = Regex("""(\d{2,3}(?:[.．]\d)?)\s*(?:kg|KG|公斤|千克)""")
    private val WEIGHT_JIN = Regex("""(\d{2,3})\s*斤""")

    private val BODY_FAT = Regex("""体脂(?:率)?[^\d]{0,4}(\d{1,2}(?:[.．]\d{1,2})?)""")
    private val SHOULDER_RATIO = Regex("""肩(?:宽|峰)比[^\d]{0,4}(0?\s*[.．]\s*\d{1,3})""")
    private val MARK = Regex("""([左右])?(脚|腿|手|臂|背|脸|脖子|胸口|腹|腰)?[^，。；、\n]{0,4}(疤痕|疤|痣|胎记|斑)""")
    private val AGE_NUMBER = Regex("""(\d{1,2})\s*岁""")
    private val AGE_WORD = Regex("""(未成年|少年|初中生|高中生|青年|中年|老年)""")
    private val IDENTITY = Regex(
        """(?:他是|她是|身份是|职业是|干的是)\s{0,3}(警察|医生|学生|老师|军人|律师|工人|农民|商人|演员|歌手|作家)""",
    )
    private val ACCENT = Regex("""(?:口音|腔调|说话带)\s{0,3}([^\s，。；、]{1,6})""")
    private val GIRTH = Regex("""(胸围|腰围|臀围|大腿围|臂围)[^\d]{0,4}(\d{2,3})""")

    /** 一句话 → 若干事实（按首次出现序，同一格只留一条）。 */
    fun extract(text: String): List<ChatFact> {
        if (text.isBlank()) return emptyList()
        val fat = fatPctFact(text)
        val shoulder = shoulderRatioFact(text)
        val candidates = listOfNotNull(
            heightFact(text),
            weightFact(text),
            fat,
            shoulder,
            if (shoulder == null) frameFact(text) else null,
            muscleFact(text),
            if (fat == null) fatTierFact(text) else null,
            activityFact(text),
            markFact(text),
            smokingFact(text),
            drinkingFact(text),
            ageFact(text),
            identityFact(text),
            accentFact(text),
            girthFact(text),
        )
        val out = LinkedHashMap<String, ChatFact>()
        candidates.forEach { fact ->
            val key = fact.fieldId ?: fact.label
            if (key !in out) out[key] = fact
        }
        return out.values.toList()
    }

    // ── 连续量 ──────────────────────────────────────────────────────────

    private fun heightFact(text: String): ChatFact? {
        val hit = firstOf(
            text,
            HEIGHT_LABEL to { m -> digits(m.groupValues[1]) },
            HEIGHT_UNIT to { m -> digits(m.groupValues[1]) },
            HEIGHT_METER_CN to { m -> cnMeter(m.groupValues[1]) },
            HEIGHT_METER_ARABIC to { m -> digits(m.groupValues[1])?.let { 100.0 + it } },
            HEIGHT_METER_DOT to { m -> digits(m.groupValues[1])?.let { 100.0 + it } },
            HEIGHT_PRONOUN to { m -> digits(m.groupValues[1]) },
        ) ?: return null
        val cm = hit.second
        if (cm !in 100.0..250.0) return null
        val v = trimNumber(cm)
        return fact("heightCm", "身高", v, "身高 $v", text, hit.first.range.first)
    }

    private fun weightFact(text: String): ChatFact? {
        val kg = firstOf(
            text,
            WEIGHT_LABEL to { m -> number(m.groupValues[1]) },
            WEIGHT_UNIT to { m -> number(m.groupValues[1]) },
        )
        if (kg != null && kg.second in 30.0..200.0) {
            val v = trimNumber(kg.second)
            return fact("weightKg", "体重", v, "体重 $v", text, kg.first.range.first)
        }
        val jin = firstOf(text, WEIGHT_JIN to { m -> digits(m.groupValues[1]) }) ?: return null
        if (jin.second !in 60.0..400.0) return null
        val v = trimNumber(jin.second / 2.0)
        return fact("weightKg", "体重", v, "体重 $v", text, jin.first.range.first)
    }

    private fun fatPctFact(text: String): ChatFact? {
        val hit = firstOf(text, BODY_FAT to { m -> number(m.groupValues[1]) }) ?: return null
        if (hit.second !in 3.0..60.0) return null
        val v = trimNumber(hit.second)
        return fact("bodyFatPct", "体脂率", v, "体脂率 $v%", text, hit.first.range.first)
    }

    private fun shoulderRatioFact(text: String): ChatFact? {
        val hit = firstOf(text, SHOULDER_RATIO to { m -> number(m.groupValues[1]) }) ?: return null
        if (hit.second !in 0.15..0.45) return null
        val v = trimNumber(hit.second)
        return fact("shoulderRatio", "肩宽比", v, "肩宽比 $v", text, hit.first.range.first)
    }

    // ── 档 ─────────────────────────────────────────────────────────────

    private fun frameFact(text: String): ChatFact? {
        val bareShoulder = text.contains("肩宽") && !Regex("""肩宽\s*\d""").containsMatchIn(text)
        val hint = when {
            bareShoulder || text.contains("宽肩") || text.contains("肩膀宽") || text.contains("肩很宽") ||
                text.contains("骨架宽") || text.contains("骨架大") -> "宽"
            text.contains("窄肩") || text.contains("肩膀窄") || text.contains("骨架窄") ||
                text.contains("骨架小") -> "窄"
            else -> null
        }
        val word = axisWord("frame", hint) ?: return null
        return fact("frame", "骨架", word, "骨架 $word", text, text.indexOf(word).coerceAtLeast(0))
    }

    private fun muscleFact(text: String): ChatFact? {
        val hint = Regex("""肌肉(无|薄|中|厚)""").find(text)?.groupValues?.get(1)
        val word = axisWord("muscle", hint) ?: return null
        return fact("muscle", "肌肉", word, "肌肉 $word", text, text.indexOf(word).coerceAtLeast(0))
    }

    private fun fatTierFact(text: String): ChatFact? {
        val hint = Regex("""体脂(低|中|高)""").find(text)?.groupValues?.get(1)
        val word = axisWord("fat", hint) ?: return null
        return fact("fat", "体脂", word, "体脂 $word", text, text.indexOf(word).coerceAtLeast(0))
    }

    private fun activityFact(text: String): ChatFact? {
        val hint = when {
            text.contains("久坐") || text.contains("常坐") -> "久坐"
            text.contains("干农活") || text.contains("下地") || text.contains("劳作") -> "劳作"
            text.contains("练武") || text.contains("健身") || text.contains("训练") -> "训练"
            else -> null
        }
        val word = axisWord("activity", hint) ?: return null
        return fact("activity", "活动习惯", word, "活动习惯 $word", text, text.indexOf(word).coerceAtLeast(0))
    }

    // ── 疤痣 / 习惯 ─────────────────────────────────────────────────────

    private fun markFact(text: String): ChatFact? {
        val m = MARK.find(text) ?: return null
        val loc = listOf(m.groupValues[1], m.groupValues[2]).filter { it.isNotBlank() }.joinToString("")
        val raw = m.groupValues[3]
        val mark = if (raw == "疤痕") "疤" else raw
        val fieldId = if (mark == "胎记") null else "surfaceMarks"
        val label = if (mark == "胎记") "胎记" else "疤痣斑"
        val display = if (loc.isBlank()) mark else "$mark（$loc）"
        return ChatFact(
            fieldId = fieldId, label = label, value = mark, display = display,
            quote = quoteOf(text, m.range.first), detail = loc,
        )
    }

    private fun smokingFact(text: String): ChatFact? {
        val m = Regex("""(抽烟|吸烟|烟瘾|烟不离手)""").find(text) ?: return null
        return ChatFact(
            fieldId = "smoking", label = "抽烟", value = "抽烟", display = "抽烟",
            quote = quoteOf(text, m.range.first),
        )
    }

    private fun drinkingFact(text: String): ChatFact? {
        val m = Regex("""(喝酒|饮酒)""").find(text) ?: return null
        return ChatFact(
            fieldId = "drinking", label = "饮酒", value = "饮酒", display = "饮酒",
            quote = quoteOf(text, m.range.first),
        )
    }

    // ── 红线：年龄 / 身份 ────────────────────────────────────────────────

    private fun ageFact(text: String): ChatFact? {
        AGE_NUMBER.find(text)?.let { m ->
            val age = digits(m.groupValues[1]) ?: 0.0
            val note = if (age in 1.0..17.0) "涉未成年" else "年龄档"
            return ChatFact(
                fieldId = "ageBand", label = "年龄", value = "${m.groupValues[1]}岁",
                display = "年龄 ${m.groupValues[1]}", quote = quoteOf(text, m.range.first),
                sign = FactSign.STRONG, note = note,
            )
        }
        val m = AGE_WORD.find(text) ?: return null
        val raw = m.groupValues[1]
        val note = if (raw in setOf("未成年", "少年", "初中生", "高中生")) "涉未成年" else "年龄档"
        return ChatFact(
            fieldId = "ageBand", label = "年龄", value = raw, display = "年龄 $raw",
            quote = quoteOf(text, m.range.first), sign = FactSign.STRONG, note = note,
        )
    }

    private fun identityFact(text: String): ChatFact? {
        val m = IDENTITY.find(text) ?: return null
        return ChatFact(
            fieldId = null, label = "身份", value = m.groupValues[1],
            display = "身份 ${m.groupValues[1]}", quote = quoteOf(text, m.range.first),
            sign = FactSign.STRONG, note = "身份",
        )
    }

    // ── 账本项：口音 / 围度 ─────────────────────────────────────────────

    private fun accentFact(text: String): ChatFact? {
        val m = ACCENT.find(text) ?: return null
        return ChatFact(
            fieldId = "accentBand", label = "口音", value = m.groupValues[1],
            display = "口音 ${m.groupValues[1]}", quote = quoteOf(text, m.range.first),
        )
    }

    private fun girthFact(text: String): ChatFact? {
        val m = GIRTH.find(text) ?: return null
        val id = when (m.groupValues[1]) {
            "胸围" -> "girthChest"
            "腰围" -> "girthWaist"
            "臀围" -> "girthHip"
            "大腿围" -> "girthThigh"
            else -> "girthArm"
        }
        return ChatFact(
            fieldId = id, label = m.groupValues[1], value = m.groupValues[2],
            display = "${m.groupValues[1]} ${m.groupValues[2]}", quote = quoteOf(text, m.range.first),
        )
    }

    // ── 工具 ───────────────────────────────────────────────────────────

    /** 事实构造：引用句从这里一次算好，任何路径都绕不过「带出处」。 */
    private fun fact(
        fieldId: String,
        label: String,
        value: String,
        display: String,
        text: String,
        at: Int,
    ): ChatFact = ChatFact(
        fieldId = fieldId, label = label, value = value, display = display,
        quote = quoteOf(text, at),
    )

    /** 档名只从 1207 挂的既有词表取回；词表里没有就不输出（不新造档）。 */
    private fun axisWord(fieldId: String, hint: String?): String? {
        if (hint.isNullOrBlank()) return null
        val words = runCatching { SheetFields.field(fieldId).words() }.getOrDefault(emptyList())
        return words.firstOrNull { it == hint || it.contains(hint) }
    }

    private fun firstOf(
        text: String,
        vararg rules: Pair<Regex, (MatchResult) -> Double?>,
    ): Pair<MatchResult, Double>? {
        for ((regex, map) in rules) {
            val m = regex.find(text) ?: continue
            val v = map(m) ?: continue
            return m to v
        }
        return null
    }

    private fun digits(raw: String): Double? = raw.trim().toDoubleOrNull()

    private fun number(raw: String): Double? = raw.replace('．', '.').replace(" ", "").toDoubleOrNull()

    /** 中文身高：一米七八 → 178；一米八 → 180。 */
    private fun cnMeter(raw: String): Double? {
        val ds = ArrayList<Int>(raw.length)
        for (ch in raw) ds += CN_DIGIT[ch] ?: return null
        return when (ds.size) {
            1 -> (100 + ds[0] * 10).toDouble()
            2 -> (100 + ds[0] * 10 + ds[1]).toDouble()
            3 -> (100 + ds[0] * 100 + ds[1] * 10 + ds[2]).toDouble()
            else -> null
        }
    }

    private fun trimNumber(d: Double): String =
        if (d == d.toLong().toDouble()) d.toLong().toString() else String.format(java.util.Locale.US, "%.1f", d)

    /**
     * 引用句：以命中点为中心，在句读／换行之间截 ≤20 字，且保证包含命中字符。
     * 长句里命中在后面时，不拿句首 20 字糊弄（那样答不上「这句哪来的」）。
     */
    fun quoteOf(text: String, at: Int): String {
        val delims = charArrayOf('。', '！', '？', '；', '\n')
        val safeAt = at.coerceIn(0, (text.length - 1).coerceAtLeast(0))
        val segStart = text.lastIndexOfAny(delims, safeAt).let { if (it < 0) 0 else it + 1 }
        val segEnd = text.indexOfAny(delims, safeAt).let { if (it < 0) text.length else it }
        var start = maxOf(segStart, safeAt - 6)
        var end = minOf(segEnd, start + CHAT_QUOTE_MAX)
        if (end - start < CHAT_QUOTE_MAX) start = maxOf(segStart, end - CHAT_QUOTE_MAX)
        val raw = text.substring(start, end).trim()
        return if (raw.length <= CHAT_QUOTE_MAX) raw else raw.take(CHAT_QUOTE_MAX)
    }
}
