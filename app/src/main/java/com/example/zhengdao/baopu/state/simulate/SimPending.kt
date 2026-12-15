// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百九十二批 · 推演引擎：**缺项表**（蓝总管 2026-12-15 20:00 两问裁定的落账）。
//
// 裁定原话要点：
//   ① 第 ④ 步**不扩展**——保持"只收档"，不调 655/686 的连续几何入口。892 是调度与串接，
//      不是几何求解器；要连续几何就让 655/686 自己判、本包只收档/三态；要连续入口另立单。
//   ② **726 进六步**（档位级、无积分器；作为第 ④ 步子部件或单独半步，沿用 trace、冲突照报）；
//      **749 不进**（固定步长＋约束投影＋trust 分级，另一层颗粒度，与"非连续物理仿真"冲突）。
//      未合期间两者都写 absent(pending:726/749)，推演继续但标注缺项。
//
// 于是本表是"事实"而不是"开关"：部件没合，推演照跑；跑出来的每一拍都带一条缺项行，
// 谁读 trace 都知道这一拍少算了哪一层。**缺项不算调用**（不进 [BeatTrace.calledCount]）——
// 把没调的算成调过，就是另一种谎报。
package com.example.zhengdao.baopu.state.simulate

/**
 * 一个还没合入、但已被裁定"要参与推演"或"要标注缺项"的部件。
 *
 * [code] 就是裁定里写的编号；[slot] 是它落在六步里的位置（"不进六步"也是位置的一种说法）。
 */
internal enum class SimPending(val code: String, val part: String, val slot: String, val reason: String) {
    /** 裁定 ②：进六步，位在第 ④ 步（子部件或半步）。合入前空着，不拿别的件顶。 */
    SWAY_726(
        code = "726",
        part = "726 摆动",
        slot = "第④步子部件位（留空）",
        reason = "待合·合入后按档位级参与第④步，冲突照走 SimLedger",
    ),

    /** 裁定 ②：不进六步。标出来是因为"它不在"本身是这一拍的口径，不是遗漏。 */
    LIMIT_749(
        code = "749",
        part = "749 受限动力学",
        slot = "不进六步",
        reason = "待合·裁为另一层颗粒度（固定步长＋约束投影＋trust 分级），与档位级推演不同层",
    ),
    ;

    /** trace 里的机读记号：`absent(pending:726)`。 */
    fun token(): String = "absent(pending:" + code + ")"

    /** 一拍的缺项行：记号 ＋ 部件 ＋ 位置 ＋ 为什么。 */
    fun line(): String = "缺项｜" + token() + "｜" + part + "｜" + slot + "｜" + reason

    companion object {
        /** 当前构建期全部缺项。合入一件就删一行——缺项表只许变短。 */
        val ALL: List<SimPending> = entries.toList()
    }
}