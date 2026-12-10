// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百六十九批 · 三轴档名 ↔ 档序（1 起）的**唯一**投影口。
//
// 依据 1261 的规则（`docs/批次报告/1261-档名与数字映射-交付-2026-12-09.md`）：
//   ① **档名是真源，数字只是只读投影**——本文件一个档名都不写；档名逐轴从
//      [AXIS_WORDS]（1222 起它自己从 747 的 AnchorFields.spec 取回）现取，
//      数字＝该档名在本轴声明序里的位置（1 起）。全仓只此一处「档名→数字」换算。
//   ② **反向必须先给轴**——`levelToWord(axis, n)` 的轴是必填参数：骨架的 3 与体脂的 3
//      是两件事，跨轴查在本签名下根本表达不出来（不是靠运行期再拦一道）。
//   ③ **缺号／越界／浮点／NaN／表外词 ⇒ absent（null）**，承 1218 口径：
//      不夹紧、不取整、不猜最近档（1218 §4 点名的五个夹取／取整 API，本文件一个都不用；
//      判据按源码逐词断言它们不出现——这里也不复写，免得判据咬到自己）。
//
// 三条源侧限制（1261 R-6，本文件只负责投影，不做任何换算）：
//   · `body.muscle`：**唯一**有 660 数字口径的轴（`HumanBodySpec.muscleGrade` 1–5）；
//   · `body.frame`：660 无骨架口径（`AnchorBodyBridge` 标「未接入」）⇒ 投影仅供卡侧记录，
//     **不得**由 660 任何字段反填；
//   · `body.fat`：660 收连续量 `bodyFatPct`，**不是** 1–5 档 ⇒ 禁止把体脂率经本表换算成档名。
//
// 纯函数：零 IO、零时钟、零随机、零状态。同一 (axis, word) 两次调用逐位相同。
package com.example.zhengdao.baopu.state.axis

import com.example.zhengdao.baopu.state.cardgen.AXIS_WORDS
import com.example.zhengdao.baopu.state.cardgen.Axis

/**
 * 三轴档名 → 档序（1 起）／档序 → 档名的唯一入口。
 *
 * 为什么不在这里放一张「档名 → 数字」的字面表：那就是第二份档名表（1222 刚把字面量清掉、
 * 1250 又明禁「同一事实两个载体」）。这里只有「取本轴词表 + 算下标」两步，
 * 词表永远来自 [AXIS_WORDS]，[AXIS_WORDS] 永远来自 747。
 */
internal object AxisTier {

    /** 档序从 1 起（与 660 `muscleGrade` 的 1–5 同一读数方向；0 不是档）。 */
    const val LEVEL_BASE: Int = 1

    /** 本轴有几档（＝本轴词表长度；骨架 3、肌肉 4、体脂 3）。 */
    fun count(axis: Axis): Int = AXIS_WORDS.getValue(axis).size

    /**
     * 档名 → 档序（1 起）。没写（null／空串）、表外词、写成数字（"3"）、写成小数（"3.0"）
     * ⇒ null。**不猜最近档**：只认逐字命中本轴词表的那一个。
     */
    fun toLevel(axis: Axis, word: String?): Int? {
        val w = word?.trim().orEmpty()
        if (w.isEmpty()) return null
        val index = AXIS_WORDS.getValue(axis).indexOf(w)
        return if (index < 0) null else index + LEVEL_BASE
    }

    /**
     * 档序 → 档名。**轴必填**：数字只在同一轴内解释。
     *
     * 只认 `Int`：`Double`／`Float`（含 `3.0`、`NaN`、`Infinity`）、`Long`、字符串一律 null
     * ——`3.0` 不是「3 的另一种写法」，它是另一个类型，按 1218 判 absent，不替它取整。
     * 越界与缺号（骨架／体脂的 4、5，肌肉的 5）同样 null：747 没有那一档，造一个就是造口径。
     */
    fun levelToWord(axis: Axis, level: Number?): String? {
        val n = level as? Int ?: return null
        if (n < LEVEL_BASE) return null
        return AXIS_WORDS.getValue(axis).getOrNull(n - LEVEL_BASE)
    }

    /**
     * 三轴一次性投影：卡上三个档名 → 三个档序。三格都缺席 ⇒ null（这一跳没内容，
     * 不返回一个全 null 的记录去冒充「有轴」）。
     */
    fun levelsOf(frame: String?, muscle: String?, fat: String?): AxisLevels? =
        AxisLevels(
            frame = toLevel(Axis.FRAME, frame),
            muscle = toLevel(Axis.MUSCLE, muscle),
            fat = toLevel(Axis.FAT, fat),
        ).takeIf { !it.isEmpty }
}

/**
 * 卡上三轴的只读投影（1 起档序）。**不是 660 的输入**：muscle 由调用方送进
 * `HumanBodySpec.muscleGrade`（唯一有 660 数字口径的轴）；frame／fat 只留在这里当卡侧记录，
 * 不许反填 660（`frame` 无口径、`fat` 是连续量）。
 */
internal data class AxisLevels(
    val frame: Int?,
    val muscle: Int?,
    val fat: Int?,
) {
    init {
        require(frame == null || frame in AxisTier.LEVEL_BASE..AxisTier.count(Axis.FRAME)) {
            "骨架档序越界：$frame（本轴只有 ${AxisTier.count(Axis.FRAME)} 档）"
        }
        require(muscle == null || muscle in AxisTier.LEVEL_BASE..AxisTier.count(Axis.MUSCLE)) {
            "肌量档序越界：$muscle（本轴只有 ${AxisTier.count(Axis.MUSCLE)} 档）"
        }
        require(fat == null || fat in AxisTier.LEVEL_BASE..AxisTier.count(Axis.FAT)) {
            "体脂档序越界：$fat（本轴只有 ${AxisTier.count(Axis.FAT)} 档）"
        }
    }

    val isEmpty: Boolean get() = frame == null && muscle == null && fat == null

    /** 人读一行：`骨架中(2)·肌肉厚(4)·体脂中(2)`；档名由档序反查本轴，不写死。 */
    fun line(): String = listOfNotNull(
        frame?.let { word -> AxisTier.levelToWord(Axis.FRAME, word)?.let { "骨架$it($word)" } },
        muscle?.let { word -> AxisTier.levelToWord(Axis.MUSCLE, word)?.let { "肌肉$it($word)" } },
        fat?.let { word -> AxisTier.levelToWord(Axis.FAT, word)?.let { "体脂$it($word)" } },
    ).joinToString("·")
}
