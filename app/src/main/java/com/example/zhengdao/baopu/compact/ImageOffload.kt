// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百三十五批 · ② 图片卸载（R4）。
//
// 病根：附件/截图原样进上下文（data URL / base64 正文）时，一张 1 MB 的截图
// 就是 ~35 万字符 —— 抵得上一整章正文；写三章就顶到上限，而且这些二进制对
// 「下一句怎么写」几乎不提供信息。
//
// 口径：**图不进正文**，正文里只留一行「图 N：一句话说明」＋可点开的指针；
// 原图仍在用户消息里（点开能看），模型要继续用图就让用户复述关键内容。
//
// 结构性保证：本文件**没有**任何把 dataUrl 写回文本的分支——[render] 的入参是
// dataUrl，出参只有 caption 与指针；判据 [CompactionAudit.auditImageContext]
// 再从渲染结果反查 base64/控制字符（双保险）。
package com.example.zhengdao.baopu.compact

internal object ImageOffload {

    /** 指针前缀（`zd://image/<id>`；原图挂在用户那条消息上，id 由调用方给）。 */
    const val POINTER_PREFIX = "zd://image/"

    /** 一句话说明最多多少字（超了截断：说明是索引，不是正文）。 */
    const val MAX_CAPTION_CHARS = 40

    /** 一行卸载说明。 */
    fun line(index: Int, caption: String, bytes: Int, id: String): String {
        val say = caption.trim().let {
            when {
                it.isEmpty() -> "附图 $index（未给说明）"
                it.length <= MAX_CAPTION_CHARS -> it
                else -> it.take(MAX_CAPTION_CHARS) + "…"
            }
        }
        return "图 $index：$say（${sizeText(bytes)}；原图可点开：$POINTER_PREFIX$id）"
    }

    /**
     * 把一组 data URL 渲染成卸载说明（顺序 = 入参顺序，编号从 1 起）。
     *
     * @param captions 每张图的一句话说明（缺省/空 ⇒ 退化为「附图 N（未给说明）」）
     */
    fun render(dataUrls: List<String>, captions: List<String> = emptyList()): List<String> =
        dataUrls.mapIndexed { i, url ->
            line(
                index = i + 1,
                caption = captions.getOrElse(i) { "" },
                bytes = bytesOf(url),
                id = "img-" + (i + 1),
            )
        }

    /** data URL ⇒ 原始字节数（base64 段长度 × 3/4；量不出就 0，不抛）。 */
    fun bytesOf(dataUrl: String): Int {
        val b64 = dataUrl.substringAfter("base64,", "")
        if (b64.isEmpty()) return 0
        val pad = b64.takeLast(2).count { it == '=' }
        return (b64.length * 3 / 4 - pad).coerceAtLeast(0)
    }

    /** 人话大小（KB 起；不足 1 KB 直说）。 */
    fun sizeText(bytes: Int): String = when {
        bytes <= 0 -> "大小未知"
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> "${bytes / 1024 / 1024} MB"
    }

    /** 这段文本里有没有二进制痕迹（base64 / data URL / 控制字符）。 */
    fun looksBinary(text: String): Boolean {
        if (text.contains("base64", ignoreCase = true)) return true
        if (text.contains("data:image", ignoreCase = true)) return true
        return text.any { ch -> ch.code < 0x09 || (ch.code in 0x0B..0x1F && ch.code != 0x0D) }
    }

    /** 这一行是不是卸载说明（带指针）。 */
    fun isOffloaded(line: String): Boolean = line.contains(POINTER_PREFIX)
}