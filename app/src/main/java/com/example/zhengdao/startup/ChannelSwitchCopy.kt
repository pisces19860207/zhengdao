// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.startup

/**
 * 1259 · 换通道被拦后失败页的三句人话（Context-free 纯函数，JVM 直测）。
 *
 * ## 病根（1245 留下的语义坑）
 * `BaopuRuntime.switchChannel` 里 `ProviderPrefs.save()` 发生在安全模式判定**之前**——
 * 配置其实已经落盘；但失败页只写 1245 那句 [SafeModeSwitchGuard.reason]「换通道未生效」，
 * 用户读成「没保存」，于是反复重试或以为自己填的通道丢了。
 *
 * ## 本单只动文案与状态展示
 * 三句话缺一句都不行，顺序固定：
 *  1. **配置已保存**（写明存到哪）——消除「没保存」的误读；
 *  2. **当前引擎尚未重新装配**（说明为什么）——诚实交代「只落盘、不重建」；
 *  3. **重试或重启后生效**（给下一步）——用户知道该怎么收尾。
 *
 * [reason] 只用来挑「为什么」的档位措辞，**不进展示文本**——那句「换通道未生效」
 * 正是病根，继续贴在失败页等于病没治。原文仍留在 [SafeModeSwitchGuard.reason]（R3 零改动），
 * 并继续给运行日志用。
 */
internal object ChannelSwitchCopy {

    /** 保存落点：与 ProviderPrefs.FILE 同一真相（App 私有存储里的通道配置）。 */
    internal const val SAVED_TO = "zhengdao-baopu-provider"

    /** 第一句：配置已保存。 */
    internal const val LINE_SAVED =
        "① 配置已保存：你选的通道已写入本机 App 私有设置（$SAVED_TO），重新打开设置还能看到。"

    /** 第三句：给下一步——用户主动点「重试」或重启，不是自动重试。 */
    internal const val LINE_NEXT =
        "③ 重试或重启后生效：点错误页的「重试」，或退出 App 再打开，新通道就会装配。"

    /** 三句锚点（判据与夹具共用，避免各写一份口径漂移）。 */
    internal const val ANCHOR_SAVED = "配置已保存"
    internal const val ANCHOR_REASON = "当前引擎尚未重新装配"
    internal const val ANCHOR_NEXT = "重试或重启后生效"

    /**
     * 生成失败页一行 message（三句用换行分开）。
     *
     * [reason] 只决定第二句的「为什么」措辞：它含「安全模式」「未配置」两个档位词，
     * 但那句「换通道未生效」不会出现在返回值里。三档异常（两档都中／只安全模式／只未配置）
     * 与正常态兜底都产出完整的三句——R1「三态文案齐」由此覆盖。
     */
    internal fun message(reason: String): String {
        val why = when {
            reason.contains("安全模式") && reason.contains("未配置") -> "安全模式且通道未配置"
            reason.contains("安全模式") -> "当前处于安全模式"
            reason.contains("未配置") -> "通道还没配置好"
            else -> "当前状态不适合重建"
        }
        return listOf(
            LINE_SAVED,
            "② $ANCHOR_REASON：$why，同步重建会撞启动崩溃，本次只保存、不重建引擎。",
            LINE_NEXT,
        ).joinToString("\n")
    }
}
