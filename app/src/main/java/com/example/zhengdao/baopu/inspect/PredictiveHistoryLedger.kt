// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十七批 · 预测历史账（append-only JSONL，落 <工作区>/记忆/智能闭环/预测账.jsonl）。
// 一行五样齐：预测 id / 预测 / 实际 / 偏差 / 时间；缺数据不写行（不造）；坏行跳过不堵整本账。
package com.example.zhengdao.baopu.inspect

import com.example.zhengdao.baopu.MemoryLayout
import com.example.zhengdao.baopu.predictive.PredictiveHistoryReadPort
import com.example.zhengdao.baopu.predictive.PredictiveLevel
import com.example.zhengdao.baopu.predictive.PredictiveRecord
import com.example.zhengdao.baopu.predictive.SurpriseTier
import com.example.zhengdao.core.RunLog
import java.io.File
import org.json.JSONObject

internal class PredictiveHistoryLedger(private val wsRoot: File) {

    val dir: File = File(MemoryLayout.memoryDir(wsRoot), LOOP_DIR)

    fun file(): File = File(dir, FILE)

    /** 追加一条预测历史；缺数据/坏输入/写盘失败返回 null（不造、不抛）。 */
    @Synchronized
    fun append(
        beat: Int,
        predicted: List<PredictiveLevel>,
        actual: List<PredictiveLevel>,
        delta: Int,
        tier: SurpriseTier,
        atMs: Long,
    ): PredictiveRecord? {
        if (predicted.isEmpty() || actual.isEmpty() || delta < 0 || tier == SurpriseTier.UNKNOWN) return null
        val id = "pred-$beat-$atMs-${all().size + 1}"
        val rec = runCatching {
            PredictiveRecord(id, beat, predicted, actual, delta, tier, atMs)
        }.getOrNull() ?: return null
        val ok = runCatching {
            val f = file()
            f.parentFile?.mkdirs()
            f.appendText(toJson(rec).toString() + "\n", Charsets.UTF_8)
        }.onFailure {
            RunLog.log("预测账：没落上——${it.javaClass.simpleName}: ${it.message}")
        }.isSuccess
        if (!ok) return null
        PredictiveHistoryReadPort.update(rec.line())
        return rec
    }

    /** 读回全部有效行；坏行/越界档/重复维度跳过（坏输入不冒充有效预测）。 */
    fun all(): List<PredictiveRecord> {
        val f = file()
        if (!f.isFile) return emptyList()
        return runCatching { f.readLines(Charsets.UTF_8).mapNotNull(::parse) }.getOrDefault(emptyList())
    }

    private fun parse(raw: String): PredictiveRecord? {
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val id = o.optString("id")
        val tier = SurpriseTier.ofWire(o.optString("tier")) ?: return null
        val predicted = parseLevels(o.optString("predicted")) ?: return null
        val actual = parseLevels(o.optString("actual")) ?: return null
        val at = o.optLong("at", -1L)
        if (id.isBlank() || at < 0L) return null
        return runCatching {
            PredictiveRecord(id, o.optInt("beat", -1), predicted, actual, o.optInt("delta", -1), tier, at)
        }.getOrNull()
    }

    private fun parseLevels(raw: String): List<PredictiveLevel>? {
        if (raw.isBlank()) return null
        val out = ArrayList<PredictiveLevel>()
        for (part in raw.split(",")) {
            val eq = part.indexOf('=')
            if (eq <= 0 || eq >= part.length - 1) return null
            val dim = part.substring(0, eq).trim()
            val level = part.substring(eq + 1).trim().toIntOrNull() ?: return null
            out += runCatching { PredictiveLevel(dim, level) }.getOrNull() ?: return null
        }
        return out
    }

    companion object {
        /** 与 loop/LoopLedger.kt:LedgerFiles.DIR 同一落点（<工作区>/记忆/智能闭环）。 */
        const val LOOP_DIR = "智能闭环"
        const val FILE = "预测账.jsonl"

        fun toJson(r: PredictiveRecord): JSONObject = JSONObject()
            .put("v", 1)
            .put("id", r.id)
            .put("beat", r.beat)
            .put("predicted", r.predictedLine())
            .put("actual", r.actualLine())
            .put("delta", r.delta)
            .put("tier", r.tier.wire)
            .put("at", r.atMs)
    }
}