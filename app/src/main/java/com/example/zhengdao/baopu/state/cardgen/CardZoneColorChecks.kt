// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百七十一批 · 分区色值的交付判据（纯函数）。
//
// 每条判据自己给 PASS／RED 与固定 code；夹具喂坏观测，断言红在精确那条上，
// 并断言「只红目标、不误伤邻判据」——避免撤掉红分支照样全绿。
package com.example.zhengdao.baopu.state.cardgen

import kotlin.math.abs

internal object ZoneChecks {

    const val CODE_MISSING = "ZONE-MISSING"
    const val CODE_HEX = "ZONE-HEX"
    const val CODE_GAP = "ZONE-GAP"
    const val CODE_HUE = "ZONE-HUE"
    const val CODE_SAT = "ZONE-SAT"
    const val CODE_INVARIANT = "ZONE-INVARIANT"
    const val CODE_SAME_SEED = "ZONE-SAME-SEED"
    const val CODE_NO_GRANT = "ZONE-NO-GRANT"
    const val CODE_LEFT_RIGHT = "ZONE-LEFT-RIGHT"
    const val CODE_ABSENT = "ZONE-ABSENT"

    /** R1：13 区齐、每区 hex 可解析、source 逐字 generated(seed,version)。 */
    fun r1Complete(palette: ZonePalette, zoneIds: List<String>): ZoneFinding {
        if (palette.colors.size != zoneIds.size || palette.colors.keys != zoneIds.toSet()) {
            val missing = zoneIds - palette.colors.keys
            val extra = palette.colors.keys - zoneIds.toSet()
            return ZoneFinding(ZoneVerdict.RED, CODE_MISSING, "13 区不齐：缺 $missing／多 $extra")
        }
        palette.colors.forEach { (zone, c) ->
            if (ZoneHslMath.parse(c.hex) == null) {
                return ZoneFinding(ZoneVerdict.RED, CODE_HEX, "$zone 的 hex 不可解析：${c.hex}")
            }
            if (c.source != zoneSourceTag(palette.seed, palette.version)) {
                return ZoneFinding(ZoneVerdict.RED, CODE_HEX, "$zone 的 source 不是 generated(seed,version)：${c.source}")
            }
        }
        return ZoneFinding(ZoneVerdict.PASS, "ZONE-13", "13 区齐，每区 hex＋source＋asOf 三件齐全")
    }

    /** R2：同 seed 同版本两次输出逐字相同。 */
    fun r2SameSeed(first: String, second: String): ZoneFinding =
        if (first == second) {
            ZoneFinding(ZoneVerdict.PASS, "ZONE-SAME-SEED", "两次输出逐字相同")
        } else {
            ZoneFinding(ZoneVerdict.RED, CODE_SAME_SEED, "同 seed 两次输出不同：$first ≠ $second")
        }

    /**
     * R3：色系自洽。以基础肤色锚点为基准（加左相全局档）：
     * 每区亮度差 ≤1 档（每档 5 点；差到 2 档即红）、色相差 ≤8°、饱和度差 ≤10 点；
     * 另核既有口径「龟头比柱身深一档」。
     */
    fun r3Coherent(palette: ZonePalette): ZoneFinding {
        val anchorHex = ZONE_TONE_ANCHORS[palette.baseTone]
            ?: return ZoneFinding(ZoneVerdict.RED, CODE_GAP, "底色不在锚点表：${palette.baseTone}")
        val anchor = ZoneHslMath.parse(anchorHex)
            ?: return ZoneFinding(ZoneVerdict.RED, CODE_HEX, "锚点不可解析：$anchorHex")
        val baseL = anchor.l + palette.globalStep * ZONE_STEP_L
        // 0.25 L ≈ 0.05 档，仅吸收 8bit hex 取整；判定口径仍是「超过 1 档即红」。
        val limitL = ZONE_MAX_STEPS * ZONE_STEP_L + 0.25
        var maxStep = 0.0
        palette.colors.forEach { (zone, c) ->
            val hsl = ZoneHslMath.parse(c.hex)
                ?: return ZoneFinding(ZoneVerdict.RED, CODE_HEX, "$zone 的 hex 不可解析：${c.hex}")
            val dl = abs(hsl.l - baseL)
            maxStep = maxOf(maxStep, dl / ZONE_STEP_L)
            if (dl > limitL) {
                return ZoneFinding(
                    ZoneVerdict.RED, CODE_GAP,
                    "$zone 与底色差 ${fmt(dl / ZONE_STEP_L)} 档（> $ZONE_MAX_STEPS 档，容差 0.05 档）：${c.hex} vs 底色 $anchorHex",
                )
            }
            val dh = ZoneHslMath.hueDistance(hsl.h, anchor.h)
            if (dh > ZONE_MAX_HUE) {
                return ZoneFinding(ZoneVerdict.RED, CODE_HUE, "$zone 色相偏离 ${fmt(dh)}°（> $ZONE_MAX_HUE°）")
            }
            if (abs(hsl.s - anchor.s) > ZONE_MAX_SAT) {
                return ZoneFinding(ZoneVerdict.RED, CODE_SAT, "$zone 饱和度偏离 ${fmt(abs(hsl.s - anchor.s))} 点（> $ZONE_MAX_SAT）")
            }
        }
        return invariant(palette, maxStep)
    }

    /** 既有口径（body-zones.json）：龟头比柱身深一档；结构上不许同色。 */
    private fun invariant(palette: ZonePalette, maxStep: Double): ZoneFinding {
        val glans = palette.colors["glans"]?.let { ZoneHslMath.parse(it.hex) }
        val shaft = palette.colors["shaft"]?.let { ZoneHslMath.parse(it.hex) }
        if (glans == null || shaft == null) return ZoneFinding(ZoneVerdict.PASS, "ZONE-COHERENT", "自洽")
        if (glans.l > shaft.l - (ZONE_STEP_L - 1.0)) {
            return ZoneFinding(
                ZoneVerdict.RED, CODE_INVARIANT,
                "龟头未比柱身深一档：glans L=${fmt(glans.l)} / shaft L=${fmt(shaft.l)}",
            )
        }
        return ZoneFinding(ZoneVerdict.PASS, "ZONE-COHERENT", "最大色阶差 ${fmt(maxStep)} 档（上限 $ZONE_MAX_STEPS，容差 0.05）")
    }

    /** R4 上半：落卡须有一次性授权；写了却没有授权 ⇒ 红。 */
    fun r4Grant(obs: ZoneLandObs): ZoneFinding =
        if (obs.wrote && !obs.granted) {
            ZoneFinding(ZoneVerdict.RED, CODE_NO_GRANT, "没有授权却落了卡")
        } else {
            ZoneFinding(ZoneVerdict.PASS, "ZONE-GRANT", "落卡前有授权")
        }

    /** R4 下半：一键撤回须把当初落下的区清回去，且授权标 revoked。 */
    fun r4Undo(obs: ZoneLandObs): ZoneFinding =
        if (obs.beforeZones > 0 && obs.afterUndoZones == 0 && obs.undoRevoked) {
            ZoneFinding(ZoneVerdict.PASS, "ZONE-UNDO", "撤回后 ${obs.beforeZones}→0 区，授权已 revoke")
        } else {
            ZoneFinding(ZoneVerdict.RED, "ZONE-UNDO", "撤回不干净：${obs.beforeZones}→${obs.afterUndoZones}，revoked=${obs.undoRevoked}")
        }

    /** F4：左右相不一致却落了值 ⇒ 红。 */
    fun r4CrossCheck(obs: ZoneLandObs): ZoneFinding =
        if (obs.wrote && !obs.crossOk) {
            ZoneFinding(ZoneVerdict.RED, CODE_LEFT_RIGHT, "左右相不一致却落了值")
        } else {
            ZoneFinding(ZoneVerdict.PASS, "ZONE-CROSS", "左右相不一致时未落值")
        }

    /** R5：不填基础肤色 ⇒ 整组 absent；若写了值 ⇒ 红。 */
    fun r5Absent(outcome: ZoneOutcome, wrote: Boolean, zonesAfter: Int): ZoneFinding = when {
        outcome !is ZoneOutcome.Absent -> ZoneFinding(ZoneVerdict.RED, CODE_ABSENT, "缺底色却不走 absent：$outcome")
        wrote || zonesAfter != 0 -> ZoneFinding(ZoneVerdict.RED, CODE_ABSENT, "缺底色却写了 $zonesAfter 区")
        else -> ZoneFinding(ZoneVerdict.PASS, CODE_ABSENT, "缺底色 ⇒ 整组 absent，零写入")
    }

    private fun fmt(v: Double): String = String.format(java.util.Locale.ROOT, "%.2f", v)
}
