// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百八十八批 · 段 B ⑤：影子账本（追加式 JSONL）。
// 行格式＝定稿 §七逐字：{round, zone, proxyTier, snnTier, agree, spikeRate, seed}
//   {"round":1234,"zone":"glans","proxyTier":2,"snnTier":2,"agree":true,"spikeRate":0.4100,"seed":24301}
//
// 为什么手拼而不用 JSONObject：账要被"逐字节复现"审（判据③）。
// JSONObject 的键序在 Android 实现里是插入序、在别处不保证——一旦换实现，同一轮账
// 就不是同一串字节了。这里键序、小数位、布尔字面量全部写死，换环境也一样。
//
// 边界：账本只**追加**，不读、不改、不删；一轮一物类一行，写失败只抛出给接线层兜底
// （接线层按"没有它"处理，绝不影响主链）。
// 第一千四百七十批：跨进程状态文件（脑影状态.json）的读写也归这里——保持"brain 包唯一写盘口"。
// 第一千五百零二批：
//   · 读状态区分 ABSENT（文件真不存在）/ OK / FAILED（存在但读 I/O 失败，不得当 absent）；
//   · 保存用每次唯一临时文件名（同目录 + 进程随机 nonce + 递增序号，非固定 .tmp），写完原子替换；
//     失败只清本次自己的临时文件，不删别人的；
//   · 并发边界：未加文件锁、未做版本比较，**不保证多进程同时保存**（唯一临时名只避免互相
//     覆盖/误删临时文件；同进程多写手请经 ShadowCarry.save 的 synchronized 串行化）。
package com.example.zhengdao.baopu.brain

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/** 1502：状态读取结果类别（FAILED = 文件存在但读 I/O 失败，绝不并入 ABSENT）。 */
internal enum class StateReadKind { ABSENT, OK, FAILED }

internal data class StateReadOutcome(
    val kind: StateReadKind,
    val text: String? = null,
    val detail: String = "",
)

/** 影子账本：一行一条对照记录。 */
internal class ShadowRecorder(private val file: File) {

    /** 账本文件路径（测试与接线层读它）。 */
    fun file(): File = file

    /**
     * 追加一行，返回写进去的那一串（含换行）——给测试逐字节比对用。
     * 档越界当场抛异常（判据④：只许既有档 0–3）。
     */
    fun record(
        round: Long,
        zone: String,
        proxyTier: Int,
        snnTier: Int,
        spikeRate: Double,
        seed: Long = LifParams.SEED,
    ): String {
        val text = line(round, zone, proxyTier, snnTier, spikeRate, seed) + "\n"
        file.parentFile?.mkdirs()
        file.appendText(text, Charsets.UTF_8)
        return text
    }

    /**
     * 1405：影子可塑性账（只追加 brain 包内唯一写盘口）。
     * 与 脑影.jsonl 同级不同文件，默认关时一次都不调；键序写死、逐字节可复现。
     */
    fun recordPlasticity(globalRoot: File, round: Long, training: PlasticTraining): String {
        val text = plasticityLine(round, training) + "\n"
        globalRoot.mkdirs()
        plasticityFile(globalRoot).appendText(text, Charsets.UTF_8)
        return text
    }

    companion object {

        /** 1405：可塑性影子账文件名。 */
        const val PLASTICITY_FILE_NAME = "脑影可塑性.jsonl"

        fun plasticityFile(globalRoot: File?): File = File(globalRoot, PLASTICITY_FILE_NAME)

        /** 1405：可塑性一行账的纯文本（键序与小数位写死，不调用方自造读数）。 */
        fun plasticityLine(round: Long, training: PlasticTraining): String =
            buildString {
                append("{\"round\":").append(round)
                append(",\"seed\":").append(training.seed)
                append(",\"steps\":").append(training.steps)
                append(",\"agree0\":").append(fmt(training.baselineAgreement))
                append(",\"agree1\":").append(fmt(training.finalAgreement))
                append(",\"quality0\":").append(fmt(training.baselineQuality))
                append(",\"quality1\":").append(fmt(training.finalQuality))
                append(",\"improved\":").append(training.improved)
                append(",\"weights\":\"").append(training.final.line()).append('"')
                append('}')
            }

        private fun fmt(v: Double?): String =
            if (v == null) "null" else String.format(Locale.ROOT, "%.6f", v)


        /** 账本文件名（放在抱朴记忆根下；与"进化影子.jsonl"同级、不同文件）。 */
        const val FILE_NAME = "脑影.jsonl"

        /** 建档口：调用方给抱朴记忆根，本文件不自己找根（零 android 依赖）。 */
        fun under(globalRoot: File): ShadowRecorder = ShadowRecorder(File(globalRoot, FILE_NAME))

        /** 1470：跨进程跨轮状态文件名（放在同一抱朴记忆根下，与 脑影.jsonl 同级不同文件）。 */
        const val STATE_FILE_NAME = "脑影状态.json"

        /** 1470：不兼容/损坏状态文件的隔离后缀（不再自动读回）。 */
        const val STATE_BAD_SUFFIX = ".bad"

        /** 1470：状态文件路径。 */
        fun stateFile(globalRoot: File): File = File(globalRoot, STATE_FILE_NAME)

        /** 1502：仅测试注入（模拟读 I/O 失败）；默认 null 走真实文件读取。 */
        @Volatile
        internal var readStateTestHook: ((File) -> String?)? = null

        /** 1502：仅测试注入（临时文件已写、原子改名前）；默认 null。 */
        @Volatile
        internal var beforeReplaceTestHook: ((File, File) -> Unit)? = null

        private val tempNonce: String = UUID.randomUUID().toString().replace("-", "")
        private val tempSeq = AtomicLong(0L)

        /** 1502：每次唯一的同目录临时文件名（进程随机 nonce + 递增序号，不是固定 .tmp）。 */
        internal fun newTempFile(globalRoot: File): File =
            File(globalRoot, STATE_FILE_NAME + ".tmp." + tempNonce + "-" + tempSeq.incrementAndGet())

        /** 1502：读状态原文：ABSENT=文件不存在；OK=读到文本；FAILED=存在但读失败（调用方保留旧档）。 */
        fun readState(globalRoot: File): StateReadOutcome {
            val file = stateFile(globalRoot)
            return try {
                val hook = readStateTestHook
                if (hook != null) {
                    val text = hook(file)
                    if (text == null) {
                        StateReadOutcome(StateReadKind.ABSENT)
                    } else {
                        StateReadOutcome(StateReadKind.OK, text)
                    }
                } else if (!file.exists()) {
                    StateReadOutcome(StateReadKind.ABSENT)
                } else {
                    StateReadOutcome(StateReadKind.OK, file.readText(Charsets.UTF_8))
                }
            } catch (e: Exception) {
                StateReadOutcome(StateReadKind.FAILED, detail = e.javaClass.simpleName)
            }
        }

        /**
         * 1470/1502：唯一临时文件 → 写 → 原子替换（同卷优先 ATOMIC_MOVE，不支持退 REPLACE_EXISTING）。
         * 失败只清本次自己的临时文件并返回 false 不抛给收工链。
         * 仅单进程内由 ShadowCarry.synchronized 串行；**不保证多进程同时保存**（无文件锁/版本比较）。
         */
        fun writeState(globalRoot: File, text: String): Boolean {
            val tmp = newTempFile(globalRoot)
            val ok = runCatching {
                globalRoot.mkdirs()
                tmp.writeText(text, Charsets.UTF_8)
                beforeReplaceTestHook?.invoke(tmp, stateFile(globalRoot))
                replaceState(tmp, stateFile(globalRoot))
                true
            }.getOrDefault(false)
            if (!ok) runCatching { tmp.delete() }
            return ok
        }

        /** 1470：不兼容/损坏档移到 .bad 隔离（原文件不在 ⇒ false）。 */
        fun quarantineState(globalRoot: File): Boolean {
            val target = stateFile(globalRoot)
            if (!target.isFile) return false
            return runCatching {
                val bad = File(globalRoot, STATE_FILE_NAME + STATE_BAD_SUFFIX)
                Files.move(target.toPath(), bad.toPath(), StandardCopyOption.REPLACE_EXISTING)
                true
            }.getOrDefault(false)
        }

        /** 1470：过期清理删状态文件（不存在 ⇒ false）。 */
        fun deleteState(globalRoot: File): Boolean = stateFile(globalRoot).delete()

        /** 1470：原子替换：同卷 ATOMIC_MOVE，平台不支持就退回 REPLACE_EXISTING。 */
        private fun replaceState(tmp: File, target: File) {
            val atomic = runCatching {
                Files.move(
                    tmp.toPath(), target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE,
                )
            }.isSuccess
            if (!atomic) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        }

        /**
         * 一行账的纯文本（不落盘、无 IO）。键序与位宽即定稿 §七。
         * [agree] 由两档自行推出——不许调用方塞一个"看着像"的值进来。
         */
        fun line(
            round: Long,
            zone: String,
            proxyTier: Int,
            snnTier: Int,
            spikeRate: Double,
            seed: Long = LifParams.SEED,
        ): String {
            require(zone.isNotBlank()) { "物类 id 不能为空" }
            require(proxyTier in 0..MapToTier.TIER_MAX) { "代理档只许 0–3，收到 $proxyTier" }
            require(snnTier in 0..MapToTier.TIER_MAX) { "影子档只许 0–3，收到 $snnTier" }
            require(spikeRate.isFinite()) { "放电率必须是有限值，收到 $spikeRate" }
            return buildString {
                append("{\"round\":").append(round)
                append(",\"zone\":\"").append(escape(zone)).append('"')
                append(",\"proxyTier\":").append(proxyTier)
                append(",\"snnTier\":").append(snnTier)
                append(",\"agree\":").append(proxyTier == snnTier)
                append(",\"spikeRate\":")
                    .append(String.format(Locale.ROOT, "%.4f", spikeRate))
                append(",\"seed\":").append(seed)
                append('}')
            }
        }

        /** 最小转义：只处理 JSON 字符串里必须转义的两种字符，别的一律原样。 */
        private fun escape(text: String): String =
            text.replace("\\", "\\\\").replace("\"", "\\\"")
    }
}
