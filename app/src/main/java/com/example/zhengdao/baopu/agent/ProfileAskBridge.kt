// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千四百零一批 · SNN 四桥的**生产调用者**（弹卡链上那一道）。
//
// 由来（ChatGPT 2026-12-18 审计第二条）：931 建了用户画像件、933 把画像接到类脑排序并测了 13 项，
// 但 main 里四个桥接函数**只有测试在调**——「内部桥接完成」不等于「抱朴实际工作流程调用」，
// 933 那句「接入完成」只能算内部桥接。本文件把能真接的那一条接进真实工作流，
// 并把接不上的三条的**原因与归属**写在这里（详情逐条见 `docs/装配登记表.md` 本批四行）：
//
//   · **已接通**：`LeftPhaseBridge.orderOptions`（左相选项顺序）——调用点在本文件
//     `orderBeforeShow`，生产入口在 `agent/RunEngine.kt` 的 `askGroup`（多问卡出卡之前）。
//   · **未接通（本批不硬接）**：`CardDecision.decide`／`MediatorProfileBridge.optionsAfterReading`／
//     `RightChancellorBridge.rankedHints` 三个桥的入参都含 `UserValues`（八轴必须齐全＋
//     observedAtMs>0，见 `UserValues.kt` 的构造校验），而 main 里没有任何生产真源能产出它——
//     `UserValues`/`UserState` 在 `state/profile/` 包外零引用（931 的「单向观测桥」与画像持久化
//     都没落地；280 批那个按问询类计数的偏好黑箱存的是「问哪类题可省」，不是八轴价值观，
//     拿它凑八轴＝自己拍档）。该由谁接：画像 intake 单（用户声明／回话抽取八轴＋持久化读口）
//     落地后，把三个调用点分别落在 `askUser`（弹卡决定与调解器选项）与
//     `verify/ChancellorWiring.kt`（右相提示行）——位置本批已定，见登记表。
//
// 两条纪律（派工单 1401 判据③）：
// 1. **只排序、不判定**：本文件只换一张卡里选项的先后，集合／id／必答／默认／文案一个字不改，
//    不碰右相的三态结论（判据住在 `verify/ChancellorGate.kt`，本文件不 import 它，
//    也不产出任何判定值）；`ProfileAskBridgeWiringTest` 逐条钉。
// 2. **没真源就不调**：心境／压力／价值观三格在生产侧没有真读数，本批一律不造
//    （承 330 的 `SessionShape` 规矩——缺的那格不许拿"看起来正常"的默认值顶上）；
//    只有**用户亲口的免打扰授权**与**队列正忙**这两个真值在场时才给「时间预算」一档，
//    两格都没报 ⇒ 返回原卡、桥一次都不调 ⇒ 出卡与接线前逐字相同。

package com.example.zhengdao.baopu.agent

import com.example.zhengdao.baopu.state.profile.LeftPhaseBridge
import com.example.zhengdao.baopu.state.profile.UserState
import com.example.zhengdao.baopu.state.profile.UserTimeBudget

/**
 * 弹卡链上的画像排序调用者（1401）。
 *
 * 纯函数：零 IO、零时钟（`nowMs` 由调用方给，与 `QuietCardGate` 同一口径）。
 */
internal object ProfileAskBridge {

    /** 出卡前问一次排序桥的结果：要出的那张卡，加一行留痕（没换序 ⇒ 留痕为 null）。 */
    internal data class Ordered(val request: AskUserRequest, val trace: String? = null)

    /**
     * 真读数 ⇒ `UserState`（只填**有真源的那一格**）。
     *
     * - 用户亲口说过「不弹卡／别弹了／直接干／只要结果」且授权还在期内 ⇒ 时间预算＝没有；
     * - 没授权但她正连着发指令／在打字（队列里还有活）⇒ 时间预算＝紧；
     * - 两格都没报 ⇒ **null**（＝没读数，不许据此排序，更不许据此判「她现在有空」）。
     *
     * 心境／压力两格生产侧无真源，恒取 `UserState` 声明的缺省档（＝没读到），
     * 因此本调用点的换序只由「时间预算」这一格真值驱动。
     */
    fun availabilityState(grant: QuietGrant?, shape: SessionShape, nowMs: Long): UserState? {
        val budget = when {
            QuietMode.active(grant, nowMs) -> UserTimeBudget.NONE
            shape.busy -> UserTimeBudget.TIGHT
            else -> return null
        }
        return UserState(timeBudget = budget)
    }

    /**
     * 出卡之前问排序桥（`RunEngine.askGroup` 的生产调用点）。
     *
     * 只动 [AskQuestion.options] 的顺序：`AskUserRequest` 的其余字段（问题／事由分类／附文／
     * 拆卡提示／自检标）一概不碰；单问形状（`askUser`）不在本条链上——那里的硬形状是
     * 「推荐项必须排第一」（`AskUserCard.kt` 校验），换序会顶破它，本批不接（登记表写明）。
     */
    fun orderBeforeShow(
        request: AskUserRequest,
        grant: QuietGrant?,
        shape: SessionShape,
        nowMs: Long,
    ): Ordered {
        val state = availabilityState(grant, shape, nowMs) ?: return Ordered(request)
        if (request.questions.isEmpty()) return Ordered(request)
        val reordered = request.questions.map { reorderOptions(it, state) }
        if (reordered == request.questions) return Ordered(request)
        return Ordered(
            request.copy(questions = reordered),
            "SNN 选项排序｜时间预算＝${budgetCn(state.timeBudget)}｜只换先后，选项集合与答案键不动",
        )
    }

    /** 档名 → 人话（日志留痕用；不引第三方枚举表）。 */
    private fun budgetCn(budget: UserTimeBudget): String = when (budget) {
        UserTimeBudget.NONE -> "没有"
        UserTimeBudget.TIGHT -> "紧"
        UserTimeBudget.PLENTY -> "宽裕"
    }

    /** 一问之内的选项换序（同文案的选项按原序配对，id／detail／必答一律不动）。 */
    internal fun reorderOptions(question: AskQuestion, state: UserState): AskQuestion {
        if (question.options.size <= 1) return question
        val labels = question.options.map { it.label }
        val ordered = LeftPhaseBridge.orderOptions(labels, state)
        if (ordered == labels) return question
        val pool = LinkedHashMap<String, MutableList<AskUserOption>>()
        question.options.forEach { option -> pool.getOrPut(option.label) { mutableListOf() }.add(option) }
        val picked = ordered.map { label -> pool.getValue(label).removeAt(0) }
        return if (picked == question.options) question else question.copy(options = picked)
    }
}
