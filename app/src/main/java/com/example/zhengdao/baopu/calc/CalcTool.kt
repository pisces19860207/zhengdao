// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百八十八批 · 工具壳：把精确计算接进 ToolRegistry 的**生产调用点**。
// 纯计算、零 IO、零模型调用、零网络 ⇒ FREE / R0 / readOnly / parallelSafe。
package com.example.zhengdao.baopu.calc

import com.example.zhengdao.baopu.agent.ToolOutcome
import com.example.zhengdao.baopu.agent.ToolPermission
import com.example.zhengdao.baopu.agent.ToolSpec
import com.example.zhengdao.baopu.agent.ToolTimeout
import com.example.zhengdao.baopu.agent.jsonArrayOf
import com.example.zhengdao.baopu.agent.jsonObjectOf
import org.json.JSONObject

internal object CalcTool {

    const val NAME = "calc"
    const val ARG_EXPRESSION = "expression"

    /** 工具描述会进系统提示：明确「算数必须调本工具」，且说明两栏输出。 */
    const val DESCRIPTION: String =
        "精确计算工具：算数、换算单位、比较数值一律用本工具，不要自己心算或估。" +
            "支持四则、括号、整数幂、百分号、单位后缀（3.5kg+200g）、sqrt、round。" +
            "除不尽时给精确分数与小数两栏（exact | approx）；异量纲相加会报错并点名两个单位。"

    fun spec(): ToolSpec = ToolSpec(
        name = NAME,
        description = DESCRIPTION,
        inputSchema = jsonObjectOf(
            "type" to "object",
            "properties" to jsonObjectOf(
                ARG_EXPRESSION to jsonObjectOf(
                    "type" to "string",
                    "description" to "要算的表达式，如 7*8、1/3、3.5kg+200g、sqrt(2)、round(1/3, 4)",
                ),
            ),
            "required" to jsonArrayOf(ARG_EXPRESSION),
            "additionalProperties" to false,
        ),
        permission = ToolPermission.FREE,
        timeoutMs = ToolTimeout.FILE_MS,
        riskTier = "R0",
        readOnly = true,
        parallelSafe = true,
    ) { args -> execute(args) }

    /** 生产执行体：入参校验 → 真解析 → 两栏输出；失败给人话，不静默返回 0。 */
    fun execute(args: JSONObject): ToolOutcome {
        val raw = args.opt(ARG_EXPRESSION)
        if (raw !is String || raw.isBlank()) {
            return ToolOutcome.Failed("请给 expression（要算的表达式），例如 7*8")
        }
        return try {
            val answer = CalcEngine.evaluate(raw.trim())
            ToolOutcome.Ok(CalcEngine.toJson(answer).toString())
        } catch (e: CalcException) {
            ToolOutcome.Failed("算不了：${e.message}")
        } catch (e: ArithmeticException) {
            ToolOutcome.Failed("算不了：数值超出可精确表示的范围")
        }
    }
}
