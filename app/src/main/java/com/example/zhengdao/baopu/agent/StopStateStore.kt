// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第五百零七批 · 停机记录的**落盘壳**（471 的前置）：人手叫停后，重启 App/重启手机
// 仍是停的——`stopRequested` 原来是纯内存字段，进程一死就忘，这是本单要堵的洞。
//
// 第一千二百八十七批（P0，1285 探针 B2 `load=null`）· 原子化返修：
//   老写法 `file.writeText(...)` 直接覆盖目标文件，写到一半被 kill -9 ⇒ 半截 JSON；
//   `load()` 又用 `getOrNull()` 把「读不动」和「没有叫停」压成同一个 null
//   ⇒ 安全机制自己失忆、重启照跑。本版两处都改：
//     ① 写落同目录 `.tmp` → fsync → 原子 move 覆盖目标；任一步崩，目标文件保持原样，
//        半成品留在 `.tmp`（不删，作为证据）。
//     ② 读分三态：null＝从未停/明确解除；RECORD＝明确叫停；UNKNOWN＝文件坏了或
//        只剩半成品 ⇒ **保守视为已停**（宁可误停，不可误跑），引擎记一条日志。
//
// 落点：App 私有 `filesDir/baopu/run-stop-state.json`（机器状态，不进工作区）。
// **为什么必须是这个位置**：模型的文件工具被 PathGuard 圈在 workspace roots 里，
// App 私有目录够不着 ⇒ 模型没有任何"改掉停机记录"的通道（507 判据：模型调解除 ⇒ 拒，
// 拒得连改文件这条路都不存在）。文件不在 ＝ 没有叫停记录；读不动 **不再是** 没叫停。
package com.example.zhengdao.baopu.agent

import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.json.JSONObject

/**
 * 一条叫停记录：叫停时正在跑的会话 id（没有会话在跑 ＝ null）＋ 时刻。
 *
 * 记会话 id 是为了分清「停的是谁」：被停的那个会话自己续跑要被闸住（507 主判据），
 * 人切到别的会话续跑则按 176 §2 的既有口径放行——跨会话的人工切换本身就是解除。
 *
 * [kind] 是 1287 加的**读数来源**（不是新的停机语义）：
 * RECORD＝真记录；UNKNOWN＝文件坏/半成品，只说明「不知道停没停」，按最保守解释＝停。
 * 默认 RECORD 让老调用方与老用例逐字不变（R5：不改触发条件、不改 StopState 语义）。
 */
internal data class StoppedRun(
    val sessionId: Long?,
    val atMs: Long,
    val kind: StopReadKind = StopReadKind.RECORD,
)

/** 读回来源：与 `null`（从未停/明确解除）三者互不混淆（R3 可区分读数）。 */
internal enum class StopReadKind {
    /** 目标文件里的明确叫停记录。 */
    RECORD,

    /** 目标文件坏了，或只留下 rename 前的半成品 ⇒ 未知 ⇒ 保守视为已停。 */
    UNKNOWN,
}

/**
 * 停机记录的读写壳（**只认引擎一个写家**——模型与 UI 都没有口）。
 *
 * 写是同步的小文件（一行 JSON，几十字节）：叫停/解除是人的动作频次，撑不起异步账；
 * 写失败返回 false 并由调用方落日志——记账失败不许把停止/续跑主流程带崩（65/89 口径）。
 * 纯 JVM 可测（org.json 在单测里有真实现，见 app/build.gradle.kts）。
 *
 * @param faultAt 仅测试注入点：temp 写完并 fsync、还没 rename 时回调。抛异常 ⇒ 模拟
 *   「写到一半崩了」。生产装配不传（默认 null），行为与没有这个参数时逐字一致。
 */
internal class StopStateStore(
    private val file: File,
    private val faultAt: ((String) -> Unit)? = null,
) {

    /** 同目录半成品；rename 成功后不再存在，崩在 rename 前则留下当证据。 */
    private val tempFile: File get() = File(file.parentFile, file.name + ".tmp")

    /** 叫停记录（原子写：temp → fsync → rename；同一时刻至多一条叫停态）。 */
    fun mark(sessionId: Long?, atMs: Long): Boolean = runCatching {
        file.parentFile?.mkdirs()
        val payload = JSONObject()
            .put("stopped", true)
            .put("sessionId", sessionId ?: -1L)
            .put("atMs", atMs)
            .toString()
            .toByteArray(Charsets.UTF_8)
        FileOutputStream(tempFile).use { out ->
            out.write(payload)
            out.flush()
            out.fd.sync() // 落盘后再 rename，别让断电把空壳换成目标文件
        }
        faultAt?.invoke("temp-written") // 测试注入：此刻目标文件仍是旧内容/不存在
        try {
            Files.move(
                tempFile.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (notAtomic: AtomicMoveNotSupportedException) {
            // 文件系统不支持原子 move 时的降级：目标仍是「整体替换」，不会留半截文件。
            Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        true
    }.getOrDefault(false)

    /**
     * 读回叫停记录。三态，绝不再把「读不动」压成「没停」：
     * - 目标文件在且是合法记录 ⇒ [StoppedRun] / RECORD；
     * - 目标文件在但读不动/形状不对 ⇒ [StoppedRun] / UNKNOWN（保守＝已停）；
     * - 目标不在但 `.tmp` 在（rename 前崩了）⇒ UNKNOWN（保守＝已停）；
     * - 两者都不在 ⇒ null（从未停）。
     */
    fun load(): StoppedRun? = runCatching {
        when {
            file.isFile -> parse(file.readText(Charsets.UTF_8))
            // rename 前崩了：半截文件留在 temp，目标还没换上 ⇒ 未知 ⇒ 保守视为已停。
            tempFile.isFile -> StoppedRun(null, 0L, StopReadKind.UNKNOWN)
            else -> null // 文件不存在 ＝ 从未停，与「文件坏了」不同形（三条②）
        }
    }.getOrElse { StoppedRun(null, 0L, StopReadKind.UNKNOWN) } // 读不动 ⇒ 未知 ⇒ 停

    private fun parse(text: String): StoppedRun? {
        val o = JSONObject(text)
        if (!o.optBoolean("stopped", false)) return null // 明确解除过 ＝ 没停
        val sid = o.optLong("sessionId", -1L)
        return StoppedRun(sessionId = if (sid > 0L) sid else null, atMs = o.optLong("atMs", 0L))
    }

    /** 解除（人发新消息/切会话续跑时由引擎调）：删目标 + 删半成品 ＝ 没有叫停记录。 */
    fun clear(): Boolean = runCatching {
        val targetGone = !file.isFile || file.delete()
        val tempGone = !tempFile.isFile || tempFile.delete()
        targetGone && tempGone
    }.getOrDefault(false)
}
