// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百三十批 · 931 用户画像的生产真源 / intake（1401 三条未接桥的根因修复）。
//
// 由来：main 上 `UserValues(` 只出现在测试夹具里，生产侧没有构造点——
//   `UserValues.kt:83-87` 要求八轴齐全且观测时刻 > 0，缺一轴造不出来。
//   本件给八轴一个唯一生产入口：**只从用户实际表达（自述 / 回话）来**。
//
// 四道硬约束（源码门禁逐条钉住）：
//   ① 来源只有 ExpressionSource 两档（自述 / 回话），且每条必带原话引用——
//      930 角色人格 / 280 画像黑箱 / 模型推断从类型上就进不来；
//   ② 八轴缺一即 absent（返回 null，不造默认档、不夹取、不凑齐）；
//   ③ 构造直接调 UserValues(...) 构造器，八轴齐全校验原样保留、不放宽；
//   ④ 观测时刻取用户最后一次表达的时刻（不是拿当前时钟顶），画像新旧可被真实判定。
//
// 落盘格式（人可核对，与《需要读数.json》同房型）：工作区根下
//   `抱朴记忆/用户画像/价值观表达.json`，一条表达一行：
// { "expressions": [
//     { "axis": "FAMILY", "level": 3, "quote": "我最看重家", "source": "SELF_REPORT", "atMs": 1790000000000 },
//     ...
//   ] }
// 八轴各可取多条（取最新一条为准）；缺任一轴 ⇒ 整张画像 absent。
// 本包在 state/ 之外（baopu/userprofile/）——不碰 profile 包的「零 IO 零装配」闸，
// 也避开 B1「创作包不许 import profile」的方向闸（本包是用户层入口，不是创作包）。
package com.example.zhengdao.baopu.userprofile

import com.example.zhengdao.baopu.state.profile.UserValueAxis
import com.example.zhengdao.baopu.state.profile.UserValueWeight
import com.example.zhengdao.baopu.state.profile.UserValues
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** 931 用户画像的唯一生产真源：用户表达 → 八轴档 → UserValues；缺轴 ⇒ absent。 */
internal object UserValuesSource {

    /** 落点：工作区根下，与校准读数同层，不裸放根文件。 */
    const val REL_PATH: String = "抱朴记忆/用户画像/价值观表达.json"

    /** 缺源 / 缺轴的缺席口径（机读码不带数字）。 */
    const val ABSENT: String = "absent(no-user-expression)"

    private const val F_EXPRESSIONS = "expressions"
    private const val F_AXIS = "axis"
    private const val F_LEVEL = "level"
    private const val F_QUOTE = "quote"
    private const val F_SOURCE = "source"
    private const val F_AT = "atMs"

    /**
     * 生产构造点（R1）：用户表达列表 → [UserValues]。
     *
     * 每轴取最新一条表达为准；八轴齐全才调 [UserValues] 构造器（校验原样，不放宽）；
     * 任一轴缺 ⇒ null（absent，不凑、不夹取、不造默认档）。
     * 观测时刻取用户最后一次表达的时刻，不是当前时钟——画像新旧可被真实判定。
     */
    fun valuesFrom(exprs: List<UserExpression>): UserValues? {
        val byAxis = LinkedHashMap<UserValueAxis, UserExpression>()
        for (expr in exprs) {
            val prev = byAxis[expr.axis]
            if (prev == null || expr.atMs > prev.atMs) byAxis[expr.axis] = expr
        }
        if (byAxis.size != UserValueAxis.entries.size) return null
        val observedAtMs = byAxis.values.maxOf { it.atMs }
        val weights = UserValueAxis.entries.map { axis ->
            val expr = byAxis[axis] ?: return null
            UserValueWeight(axis, expr.level)
        }
        // 构造器校验原样执行：八轴齐全 + 观测时刻 > 0，这里不 catch、不放宽。
        return UserValues(userWeights = weights, observedAtMs = observedAtMs)
    }

    /**
     * 只读回显行（给推演引擎 / 世界模型门面）：有画像给逐轴档位与观测时刻，缺则 absent。
     * 不改状态、不写盘、不替缺轴造默认档。
     */
    fun line(root: File?, nowMs: Long): String {
        val values = root?.let { readValues(it) } ?: return ABSENT
        val stale = values.isStale(nowMs)
        val axes = values.userWeights.joinToString("、") { it.line() }
        return "八轴齐全｜$axes｜观测 ${values.observedAtMs}${if (stale) "（旧画像）" else ""}"
    }

    /** 读盘取画像：无文件 / 读不动 / 解析不出八轴 ⇒ null（absent）。 */
    fun readValues(root: File): UserValues? {
        val file = File(root, REL_PATH)
        if (!file.isFile) return null
        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        return valuesFrom(parse(text))
    }

    /**
     * 纯解析：JSON → 用户表达列表。逐条校验，坏一条只跳这一条，不拖垮整表、不抛进主链。
     * source 只认 SELF_REPORT / REPLY 两档——往 JSON 塞 persona / 推断来源一律不认（R4）。
     * 无原话引用的条目直接丢弃（R2）。
     */
    fun parse(json: String): List<UserExpression> {
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val arr = runCatching { obj.optJSONArray(F_EXPRESSIONS) }.getOrNull() ?: return emptyList()
        val out = ArrayList<UserExpression>()
        for (i in 0 until arr.length()) {
            expressionOf(arr.optJSONObject(i) ?: continue)?.let { out += it }
        }
        return out
    }

    /** 单条 → 用户表达；任一项非法（轴名表外 / 档位越界 / 无原话 / 来源表外 / 时刻非法）⇒ null。 */
    private fun expressionOf(item: JSONObject): UserExpression? {
        val axis = runCatching { UserValueAxis.valueOf(item.optString(F_AXIS).trim()) }.getOrNull()
            ?: return null
        val level = item.optInt(F_LEVEL, Int.MIN_VALUE)
        val quote = item.optString(F_QUOTE).trim()
        val source = runCatching { ExpressionSource.valueOf(item.optString(F_SOURCE).trim()) }.getOrNull()
            ?: return null
        val atMs = item.optLong(F_AT, 0L)
        return runCatching { UserExpression(axis, level, quote, source, atMs) }.getOrNull()
    }

    /** 落盘：把已确认的用户表达写成 JSON（人可核对）。写不动返回 false，不抛进主链。 */
    fun record(root: File, exprs: List<UserExpression>): Boolean {
        if (exprs.isEmpty()) return false
        return runCatching {
            val file = File(root, REL_PATH)
            file.parentFile?.mkdirs()
            file.writeText(dump(exprs), Charsets.UTF_8)
            true
        }.getOrDefault(false)
    }

    /** 序列化（纯函数，供落盘与单测比对）。 */
    fun dump(exprs: List<UserExpression>): String {
        val arr = JSONArray()
        for (expr in exprs) {
            arr.put(
                JSONObject()
                    .put(F_AXIS, expr.axis.name)
                    .put(F_LEVEL, expr.level)
                    .put(F_QUOTE, expr.quote)
                    .put(F_SOURCE, expr.source.name)
                    .put(F_AT, expr.atMs),
            )
        }
        return JSONObject().put(F_EXPRESSIONS, arr).toString()
    }
}
