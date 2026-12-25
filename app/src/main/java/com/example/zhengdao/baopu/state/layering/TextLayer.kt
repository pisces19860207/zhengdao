// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百五十九批 · 内部 3D 真值／外部 2D 呈现（分层原则）· 第三层：文本（对外）。
//
// 文本层只干两件事：拿 2D 判据已经出好的档位词，拼成一句对外可读的描写（档位词＋短句）。
// 不新造词（词必须在 2D 项的词表内）、不反推（出来不回头改 2D/3D）、不编造（2D 缺项／未交付
// 就原样递下去，文本层没有「无中生有」的分支）。
// 词表口径对齐 817 摘要（≤40 字短句）与 821 词表（档位词＋描写）：本层不重写二者，只立门禁。
package com.example.zhengdao.baopu.state.layering

/** 文本通道：817 摘要（短句）与 821 词表（档位词＋描写）。 */
internal enum class TextKind(val label: String, val ticket: String) {
    SUMMARY_817("摘要", "817"),
    LEXICON_821("词表", "821"),
}

/** 一条对外文本读数：有据出词句／缺项无词句／拒绝无词句／未交付无词句。 */
internal sealed interface TextReading {
    val kind: TextKind
    val projectionKind: ProjectionKind

    /** 出文本：档位词必须在来源 2D 项词表内，句子 ≤40 字、无模糊词，且原样带着追溯对。 */
    data class Graded(
        override val kind: TextKind,
        override val projectionKind: ProjectionKind,
        val word: String,
        val sentence: String,
        val trace: TracePair,
    ) : TextReading {
        init {
            require(projectionKind.readiness == Readiness.READY) {
                "未交付项（${projectionKind.ticket}）不许出文本"
            }
            require(word in projectionKind.allowedWords) {
                "文本档位词不在 ${projectionKind.label} 词表内：$word"
            }
            require(sentence.contains(word)) { "描写里必须出现档位词：$word" }
            require(sentence.length <= MAX_SENTENCE_CHARS) {
                "一句话不超过 $MAX_SENTENCE_CHARS 字，实为 ${sentence.length}：$sentence"
            }
            require(HEDGING_WORDS.none { it in sentence }) { "描写不许带模糊词：$sentence" }
            require(trace.kind == projectionKind) { "文本追溯对不是这一项的：${trace.kind.label}" }
        }

        companion object {
            const val MAX_SENTENCE_CHARS: Int = 40
            val HEDGING_WORDS: List<String> = listOf("大概", "可能", "也许", "或许", "似乎")
        }
    }

    /** 缺项：没有档位词、没有描写，原样递下去。 */
    data class Absent(
        override val kind: TextKind,
        override val projectionKind: ProjectionKind,
        val missing: List<TruthQuantity>,
        val why: String,
    ) : TextReading {
        init {
            require(missing.isNotEmpty()) { "文本缺项必须点名缺的是哪些 3D 量" }
            require(why.isNotBlank()) { "文本缺项必须写明原因" }
        }
    }

    /** 2D 判据拒绝（fail-closed）：同样不出词句。 */
    data class Refused(
        override val kind: TextKind,
        override val projectionKind: ProjectionKind,
        val reason: String,
    ) : TextReading {
        init {
            require(reason.isNotBlank()) { "文本拒绝必须写明理由" }
        }
    }

    /** 2D 判据未交付：同样不出词句。 */
    data class NotReady(
        override val kind: TextKind,
        override val projectionKind: ProjectionKind,
        val reason: String,
    ) : TextReading {
        init {
            require(reason.isNotBlank()) { "文本未交付必须写明原因" }
        }
    }

    fun line(): String = when (this) {
        is Graded -> "${kind.label}｜$word｜$sentence｜${trace.line()}"
        is Absent -> "${kind.label}｜缺项(${missing.joinToString("、") { it.label }})｜$why"
        is Refused -> "${kind.label}｜拒绝｜$reason"
        is NotReady -> "${kind.label}｜NOT_READY｜$reason"
    }
}

/** 文本层唯一入口：只能从一条 2D 判据读数派生，不做任何「补充」。 */
internal object TextChecks {

    fun draft(kind: TextKind, projection: ProjectionReading): TextReading = when (projection) {
        is ProjectionReading.Graded -> TextReading.Graded(
            kind = kind,
            projectionKind = projection.kind,
            word = projection.word,
            sentence = sentenceOf(kind, projection.kind, projection.word),
            trace = projection.trace,
        )
        is ProjectionReading.Absent -> TextReading.Absent(
            kind, projection.kind, projection.missing, projection.why,
        )
        is ProjectionReading.Refused -> TextReading.Refused(kind, projection.kind, projection.reason)
        is ProjectionReading.NotReady -> TextReading.NotReady(kind, projection.kind, projection.reason)
    }

    /** 一句话模板：通道 ＋ 2D 项 ＋ 档位词，纯确定性（同输入逐字一致）。 */
    private fun sentenceOf(kind: TextKind, projectionKind: ProjectionKind, word: String): String =
        "${kind.label}·${projectionKind.label}：$word"
}
