// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百七十二批 · 绑定与落点判定（纯函数，零 IO）。
//
// 两件事：
//   ① 上下文门：没有当前作品／当前角色 ⇒ **一个字节都不写**，只回「先选」；
//      这是 R1／F2 的唯一关口，所有写路径进来先过它；
//   ② 落点判定：一条事实到底能进卡还是只能进账本——看 1207 的路由与闭集，
//      不看本文件的偏好。卡里没读者、没闭集的格，绝不为它伪造一个字段。
package com.example.zhengdao.baopu.state.chatcard

import com.example.zhengdao.baopu.state.cardloop.FieldRoute
import com.example.zhengdao.baopu.state.cardloop.SheetConsumerTable
import com.example.zhengdao.baopu.state.cardsheet.SheetFieldKind
import com.example.zhengdao.baopu.state.cardsheet.SheetFields
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths

internal object ChatCardGate {

    const val CODE_NO_CONTEXT = "CHAT-NO-CONTEXT"
    const val CODE_NO_WORK = "CHAT-NO-WORK"
    const val CODE_NO_ROLE = "CHAT-NO-ROLE"

    /** 归一后的作品；null＝没选或非法。 */
    fun workOf(ctx: ChatContext): String? = WorkScopePaths.validSlug(ctx.work)

    /** 归一后的角色；null＝没选或非法。 */
    fun roleOf(ctx: ChatContext): String? = WorkScopePaths.validRoleId(ctx.roleId)

    /**
     * 上下文门。返回拒绝理由（null＝过）。
     * 文案是给作者看的一行提示，不是异常：对话不中断，只是这一句不落。
     */
    fun refusal(ctx: ChatContext): String? {
        if (workOf(ctx) == null) return "先选作品：还没绑定当前作品，这句先不落卡"
        if (roleOf(ctx) == null) return "先选角色：还没绑定当前角色，这句先不落卡"
        return null
    }

    fun codeOf(ctx: ChatContext): String = when {
        workOf(ctx) == null -> CODE_NO_WORK
        roleOf(ctx) == null -> CODE_NO_ROLE
        else -> CODE_NO_CONTEXT
    }

    /**
     * 落点：红线（强签）永远只进账本；其余看 1207 这一格能不能收。
     *
     * 能进卡的三类：数值格（有限正数）、有闭集的档格（值在表内），且该格路由不是 ABSENT
     * （ABSENT＝全仓没有读者，填了也没人看，1250 的编辑器就会拒）。
     */
    fun tierOf(fact: ChatFact): FactTier {
        if (fact.sign == FactSign.STRONG) return FactTier.LEDGER
        val id = fact.fieldId ?: return FactTier.LEDGER
        if (!SheetFields.known(id)) return FactTier.LEDGER
        if (SheetConsumerTable.cell(id).route == FieldRoute.ABSENT) return FactTier.LEDGER
        val field = SheetFields.field(id)
        return when (field.kind) {
            SheetFieldKind.NUMBER -> if (positive(fact.value)) FactTier.CARD else FactTier.LEDGER
            SheetFieldKind.CLOSED -> if (field.accepts(fact.value)) FactTier.CARD else FactTier.LEDGER
            SheetFieldKind.TEXT, SheetFieldKind.ZONE_COLORS -> FactTier.LEDGER
        }
    }

    private fun positive(raw: String): Boolean {
        val d = raw.toDoubleOrNull() ?: return false
        return d.isFinite() && d > 0.0
    }
}
