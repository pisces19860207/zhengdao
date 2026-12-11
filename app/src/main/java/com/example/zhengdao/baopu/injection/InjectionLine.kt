// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百三十八批 · 738 注入行的**最小结构**与**全树唯一渲染出口**。
//
// 三件只做三件（重构，不是改行为）：
//   · InjectionLine 只有五个字段：id / title / content / source / absentReason；
//   · 九个行头（8 既有 + [神经读数]）全部经这一处出文本，别处只给字段、不拼行；
//   · absentReason 非空＝显式缺数，空＝非 absent。输出逐字节照旧。
//
// 行序与行文字的真相不在这里：行序由 738 各缝的注册/拼接顺序定，
// 行文字由各生产者的 content 定；本文件只负责把 title 与正文接成一行。
package com.example.zhengdao.baopu.injection

/**
 * 一条注入行。字段只有五个，多一个都不造。
 *
 * [id] 稳定标识（body/status/neural…），不随行文字改；
 * [title] 行头（如 `[身体]`）；[content] 正文，**不含行头与行头后的空格**；
 * [source] 来源单号（660/867/1185…）；[absentReason] 非空即显式缺数，空即非 absent。
 */
internal data class InjectionLine(
    val id: String,
    val title: String,
    val content: String,
    val source: String,
    val absentReason: String = "",
)

/** 九个稳定的 id。不拿行头当 id：行头是给人看的，id 是给机器认的。 */
internal object InjectionLineIds {
    const val BODY = "body"
    const val STATUS = "status"
    const val VOCAB = "vocab"
    const val PROPORTION = "proportion"
    const val GENITAL_SHAPE = "genital_shape"
    const val HAIR = "hair"
    const val APPEARANCE_READ = "appearance_read"
    const val APPEARANCE = "appearance"
    const val NEURAL = "neural"
}

/**
 * 全树唯一渲染出口：**由 List<InjectionLine> 出最终文本**。
 *
 * 一条一行，入参顺序即行序；行内形状恒为 `title + " " + 正文`，
 * 正文缺省（空且 [InjectionLine.absentReason] 非空）时用 absentReason 顶上——
 * 这是「原来没数据就空」显式化的唯一落点，不改任何既有字节。
 *
 * 最终提示词的段间 `\n` 仍由 ContextAssembler 既有 join 负责（本单不碰），
 * 所以本函数之外不许再出现行头与正文的手拼。
 */
internal object InjectionLines {

    /** 唯一渲染函数。 */
    fun render(lines: List<InjectionLine>): List<String> = lines.map { line ->
        val body = if (line.content.isEmpty() && line.absentReason.isNotEmpty()) {
            line.absentReason
        } else {
            line.content
        }
        line.title + " " + body
    }
}
