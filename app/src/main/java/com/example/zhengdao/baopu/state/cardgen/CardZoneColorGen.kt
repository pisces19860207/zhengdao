// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百七十一批 · 13 区色值生成器：纯函数。零 IO、零时钟、零随机源。
//
// 可复现由「seed＋version＋zoneId 的确定性哈希」保证（复用 1202 的 [mix]，不改它一行）：
// 同 seed 同版本 ⇒ 13 个 hex 逐字相同；改算法须升 [ZONE_COLOR_VERSION]。
//
// 色系自洽的机器落点：
//   · 基础肤色给出锚点（H/S/L）；
//   · 每区＝锚点 ＋ 该区固定色阶偏移（0 或 -1）＋ seed 决定的 ±2° 色相抖动／±1 点饱和抖动；
//   · 亮度每档 5 个百分点，任一分区最多比底色深 1 档 ⇒ 结构上就到不了「差两档」。
//
// 13 区偏移表按区 id 取，**不是第二份解剖表**：键集合由单测与 body-zones.json 对平；
// 缺一个区或出现表外区一律拒绝，不猜、不补。
//
// 左右相：左相＝年龄／年代给出的全局色阶；右相＝活动习惯给出的同一量。两相相差 ≥2 档
// ⇒ 待核（不落值）；相差 ≤1 档以左相为准，右相只作旁证。
package com.example.zhengdao.baopu.state.cardgen

import com.example.zhengdao.baopu.state.form.ZoneColor
import kotlin.math.abs
import kotlin.math.roundToInt

/** 基础肤色锚点：只作「外观色阶基准」，是示意色值，不是实测（不写成医学/测量事实）。 */
internal val ZONE_TONE_ANCHORS: Map<String, String> = linkedMapOf(
    "白" to "#e8c9b4",
    "黄" to "#d8ac82",
    "麦色" to "#c89a7a",
    "深" to "#96684a",
)

/** 13 区色阶偏移：0＝与底色同档；-1＝深一档（既有口径：龟头比柱身深一档）。 */
internal val ZONE_STEP_BY_ID: Map<String, Int> = linkedMapOf(
    "radix" to 0,
    "shaft" to 0,
    "raphe" to -1,
    "glans" to -1,
    "corona" to -1,
    "sulcus" to -1,
    "frenulum" to -1,
    "meatus" to -1,
    "prepuce" to 0,
    "scrotum" to -1,
    "testis" to -1,
    "cord" to -1,
    "mons" to -1,
)

/** HSL 三件；H 为度（0–360），S/L 为百分点（0–100）。 */
internal data class ZoneHsl(val h: Double, val s: Double, val l: Double)

/** 只做生成器需要的颜色换算；不引 android.graphics（单测里不可用）。 */
internal object ZoneHslMath {

    /** 只接受 #＋6 位十六进制；别的一律 null（生成器自己只产这一种）。 */
    fun parse(hex: String): ZoneHsl? {
        if (hex.length != 7 || !hex.startsWith("#")) return null
        val r = hex.substring(1, 3).toIntOrNull(16) ?: return null
        val g = hex.substring(3, 5).toIntOrNull(16) ?: return null
        val b = hex.substring(5, 7).toIntOrNull(16) ?: return null
        return fromRgb(r / 255.0, g / 255.0, b / 255.0)
    }

    fun toHex(hsl: ZoneHsl): String {
        val l = hsl.l.coerceIn(0.0, 100.0) / 100.0
        val s = hsl.s.coerceIn(0.0, 100.0) / 100.0
        val c = (1.0 - abs(2.0 * l - 1.0)) * s
        val hp = wrap(hsl.h) / 60.0
        val x = c * (1.0 - abs(hp % 2.0 - 1.0))
        val (r1, g1, b1) = when (hp.toInt()) {
            0 -> Triple(c, x, 0.0)
            1 -> Triple(x, c, 0.0)
            2 -> Triple(0.0, c, x)
            3 -> Triple(0.0, x, c)
            4 -> Triple(x, 0.0, c)
            else -> Triple(c, 0.0, x)
        }
        val m = l - c / 2.0
        return "#" + channel(r1 + m) + channel(g1 + m) + channel(b1 + m)
    }

    /** 色相差：取圆周最短距离。 */
    fun hueDistance(a: Double, b: Double): Double {
        val d = abs(wrap(a) - wrap(b))
        return if (d > 180.0) 360.0 - d else d
    }

    private fun fromRgb(r: Double, g: Double, b: Double): ZoneHsl {
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val l = (max + min) / 2.0
        if (max == min) return ZoneHsl(0.0, 0.0, l * 100.0)
        val d = max - min
        val s = d / (1.0 - abs(2.0 * l - 1.0))
        val h = when (max) {
            r -> 60.0 * (((g - b) / d) % 6.0)
            g -> 60.0 * (((b - r) / d) + 2.0)
            else -> 60.0 * (((r - g) / d) + 4.0)
        }
        return ZoneHsl(wrap(h), s * 100.0, l * 100.0)
    }

    private fun wrap(deg: Double): Double {
        val m = deg % 360.0
        return if (m < 0.0) m + 360.0 else m
    }

    private fun channel(v: Double): String = (v * 255.0).roundToInt().coerceIn(0, 255)
        .toString(16).padStart(2, '0')
}

internal object CardZoneColorGen {

    const val CODE_BAD_VERSION = "ZONE-BAD-VERSION"
    const val CODE_BAD_ZONES = "ZONE-BAD-ZONES"
    const val CODE_BAD_TONE = "ZONE-BAD-TONE"

    /**
     * 生成 13 区色值。
     *
     * [zoneIds] 由调用方从 660 的区表传入（唯一真源 body-zones.json）；本函数不内置第二份 13 区清单。
     */
    fun generate(
        seed: Long,
        version: String,
        asOf: String,
        inputs: ZoneGenInputs,
        zoneIds: List<String>,
    ): ZoneOutcome {
        if (version != ZONE_COLOR_VERSION) {
            return ZoneOutcome.Refused(CODE_BAD_VERSION, "版本须为 $ZONE_COLOR_VERSION，实为「$version」（改算法先升版本）")
        }
        badZones(zoneIds)?.let { return ZoneOutcome.Refused(CODE_BAD_ZONES, it) }
        val tone = inputs.baseSkinTone?.trim().orEmpty()
        if (tone.isEmpty()) {
            return ZoneOutcome.Absent("卡没有基础肤色：整组 absent，不编默认色（R5）")
        }
        val anchorHex = ZONE_TONE_ANCHORS[tone]
            ?: return ZoneOutcome.Refused(CODE_BAD_TONE, "基础肤色「$tone」不在 ${ZONE_TONE_ANCHORS.keys} 内")
        val anchor = ZoneHslMath.parse(anchorHex)
            ?: return ZoneOutcome.Refused(CODE_BAD_TONE, "锚点色值不合法：$anchorHex")

        val left = stepOfAge(inputs.ageBand)
        val right = stepOfActivity(inputs.activity)
        if (abs(left - right) >= ZONE_CROSS_GAP) {
            return ZoneOutcome.NeedsReview(
                "ZONE-LEFT-RIGHT",
                "左右相不一致：年龄/年代给 $left 档，活动习惯给 $right 档，相差 ≥$ZONE_CROSS_GAP 档 ⇒ 只落待核，不落值",
            )
        }
        val palette = paletteOf(seed, version, asOf, tone, anchor, left, inputs.era, zoneIds)
        return ZoneOutcome.Generated(palette)
    }

    /** 逐区产出。色阶只看锚点＋左相档；右相在 ≤1 档时只作旁证，不叠加（免得两套读数各改一半）。 */
    private fun paletteOf(
        seed: Long,
        version: String,
        asOf: String,
        tone: String,
        anchor: ZoneHsl,
        step: Int,
        era: WorkEra,
        zoneIds: List<String>,
    ): ZonePalette {
        val colors = LinkedHashMap<String, ZoneColor>()
        zoneIds.forEach { zone ->
            val offset = ZONE_STEP_BY_ID[zone] ?: 0
            val hue = anchor.h + era.hueShift + hueJitter(seed, version, zone)
            val sat = anchor.s + era.satShift + satJitter(seed, version, zone)
            val light = anchor.l + (step + offset) * ZONE_STEP_L
            colors[zone] = ZoneColor(
                hex = ZoneHslMath.toHex(ZoneHsl(hue, sat, light)),
                source = zoneSourceTag(seed, version),
                asOf = asOf,
            )
        }
        return ZonePalette(seed, version, tone, step, asOf, colors)
    }

    /** seed 只改色相 ±2°，不改色阶：深浅由解剖偏移定，不让随机源把某区推离底色。 */
    private fun hueJitter(seed: Long, version: String, zone: String): Double =
        (Math.floorMod(mix(seed, version, "zone|$zone"), 5) - 2).toDouble()

    /** 饱和度抖动 ±1 点，仍远小于规则上限 10 点。 */
    private fun satJitter(seed: Long, version: String, zone: String): Double =
        (Math.floorMod(mix(seed, version, "sat|$zone"), 5) - 2) * 0.5

    /** 左相：年龄档只作「外观年资」，青年偏亮、老年偏暗；不写生理/医学因果。 */
    private fun stepOfAge(ageBand: String?): Int = when (ageBand?.trim()) {
        "青年" -> 1
        "老年" -> -1
        else -> 0
    }

    /** 右相：活动习惯只作「生活史」旁证，劳作偏深、久坐偏浅；不推断职业。 */
    private fun stepOfActivity(activity: String?): Int = when (activity?.trim()) {
        "劳作" -> -1
        "久坐" -> 1
        else -> 0
    }

    /** 区表必须是 13 个、不重复、全在色阶表内；否则拒绝，不猜。 */
    private fun badZones(zoneIds: List<String>): String? = when {
        zoneIds.size != ZONE_COUNT -> "区表须恰好 $ZONE_COUNT 区，实为 ${zoneIds.size}"
        zoneIds.toSet().size != zoneIds.size -> "区表有重复：$zoneIds"
        zoneIds.any { it !in ZONE_STEP_BY_ID } -> "区表出现表外区：${zoneIds.filter { it !in ZONE_STEP_BY_ID }}"
        else -> null
    }
}
