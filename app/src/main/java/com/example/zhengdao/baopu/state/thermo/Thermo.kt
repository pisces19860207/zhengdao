// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百三十批 · 对外门面：一次调用完成"判据→求值→红线闸→出口"。
// 只读、纯函数、零装配、零落库；731 等下游只需读 ThermoReading.surface。
//
// 我们不声称什么：
// ① 不声称连续物理量。
// ② 不声称热传递方程。
// ③ 不声称实测校准。
// ④ 固定步数不代表真实时间；方向合理不代表数值准确。
// ⑤ 所有档位是 ○ 工程假设，待实测/校准（校准若无数据来源，就长期保持 ○）；环境装配只接 657 的档，不接完整场景（836 未派）。
package com.example.zhengdao.baopu.state.thermo

/** 对外唯一入口。红线命中则 verdict.red=true 且 reading=null（红不出值）。 */
internal object Thermo {

    fun judge(input: ThermoInput): ThermoVerdict {
        val codes = ArrayList<String>()
        val messages = ArrayList<String>()
        fun collect(issues: List<String>) {
            issues.forEach { codes.add(it.substringBefore(":").trim()); messages.add(it) }
        }
        collect(ThermoChecks.mechanismsComplete())
        collect(ThermoChecks.directionsHold())
        collect(ThermoChecks.noPathological(noteOf(input)))
        if (codes.isNotEmpty()) return ThermoVerdict.bad(codes, messages)

        val reading = ThermoEval.eval(input)
        collect(ThermoChecks.noContinuousLeak(ThermoRenderer.render(reading)))
        if (codes.isNotEmpty()) return ThermoVerdict.bad(codes, messages)
        return ThermoVerdict.ok(reading)
    }

    /** 场景文字里若带病理性温度词也要拦；本门面本身不产生这类词。 */
    private fun noteOf(input: ThermoInput): String = when (input.trigger) {
        CremasterTrigger.NONE -> ""
        else -> input.trigger.label
    }

    fun render(value: ThermoReading): String = ThermoRenderer.render(value)
}
