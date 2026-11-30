// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百七十八批 · 791 §六 #14「三层验收全只报不拦」的 harness 缺口实现。
//
// 现状（基线 e00a0179d 实测）：RunEngine 的 Text 分支把三层验收读数
//   （产物闸 findings / 军令状 pledgeVerdict / 回答自检 AnswerGate.findings）
//   全部只 log + 贴 notice，**没有一个能挡住 settle(DONE)**——H2 明令「红必须停」。
//
// 本文件立**唯一**的验收裁决：三层各自出档（红/黄/绿），汇总出总档与「拦不拦」。
// 纪律：
//   · 纯函数、零 Android/IO、JVM 直测；
//   · 只裁决不改判据——三层的档由各层既有读数映射来，本层不重算任何验收；
//   · 红 = 硬失败（FAIL / 产物不过 / 回答矛盾），必须拦；黄 = 提示（UNVERIFIABLE/
//     可疑），只报不拦；绿 = 全过。
//
// 阈值 [BaopuKernel.Harness.ACCEPT_RED_LIMIT] 在 kernel（H4 同源纪律）。
package com.example.zhengdao.baopu.harness

import com.example.zhengdao.baopu.kernel.BaopuKernel

/** LayerTier 三档（闭集）。 */
internal enum class AcceptanceTier {
    /** 绿：这一层过了。 */
    GREEN,
    /** 黄：判不了/有可疑，提示但不拦。 */
    YELLOW,
    /** 红：硬失败，必须拦。 */
    RED,
}

/** 一层验收的输入（引擎把既有读数映射成档，不改判据本体）。 */
internal data class AcceptanceLayer(
    val name: String,
    val tier: AcceptanceTier,
    val detail: String = "",
)

/** 三层汇总裁决。 */
internal data class AcceptanceVerdict(
    val tier: AcceptanceTier,
    val mustStop: Boolean,
    val redCount: Int,
    val summary: String,
)

/** #14 三层验收硬闸（红必须停）。 */
internal object AcceptanceGate {

    /** 红档条数线，真相源在 kernel。 */
    val RED_LIMIT: Int get() = BaopuKernel.Harness.ACCEPT_RED_LIMIT

    /**
     * 把契约三态映射成验收档（不改判据，只归类）：
     * PASS → 绿；UNVERIFIABLE → 黄；FAIL → 红。null = 本轮无契约 ⇒ 不参与（绿）。
     */
    fun fromContract(status: String?): AcceptanceTier = when (status) {
        null, "", "PASS" -> AcceptanceTier.GREEN
        "UNVERIFIABLE" -> AcceptanceTier.YELLOW
        "FAIL" -> AcceptanceTier.RED
        else -> AcceptanceTier.YELLOW // 认不出 ⇒ 从严提示，不静默当过
    }

    /** 产物闸：无不过项 ⇒ 绿；有 ⇒ 红（产物不过就是硬失败）。 */
    fun fromArtifacts(hardFailCount: Int): AcceptanceTier =
        if (hardFailCount > 0) AcceptanceTier.RED else AcceptanceTier.GREEN

    /** 回答自检：无可疑 ⇒ 绿；有可疑 ⇒ 黄（只报不判卷，与 AnswerGate 纪律一致）。 */
    fun fromAnswer(suspicionCount: Int): AcceptanceTier =
        if (suspicionCount > 0) AcceptanceTier.YELLOW else AcceptanceTier.GREEN

    /**
     * 汇总三层（唯一出口）。红档达到 [RED_LIMIT] ⇒ [AcceptanceVerdict.mustStop]=true。
     *
     * @param enabled 开关（false ⇒ 退化为「只报不拦」的旧行为，供对照实验）
     */
    fun judge(
        layers: List<AcceptanceLayer>,
        enabled: Boolean = HarnessSwitches.ACCEPTANCE_GATE_ENABLED_DEFAULT,
        redLimit: Int = RED_LIMIT,
    ): AcceptanceVerdict {
        val red = layers.count { it.tier == AcceptanceTier.RED }
        val yellow = layers.count { it.tier == AcceptanceTier.YELLOW }
        val tier = when {
            red >= redLimit.coerceAtLeast(1) -> AcceptanceTier.RED
            yellow > 0 -> AcceptanceTier.YELLOW
            else -> AcceptanceTier.GREEN
        }
        val mustStop = enabled && tier == AcceptanceTier.RED
        val redNames = layers.filter { it.tier == AcceptanceTier.RED }.joinToString("、") { it.name }
        val summary = when (tier) {
            AcceptanceTier.RED -> "验收红：$redNames 不过（$red 条硬失败）"
            AcceptanceTier.YELLOW -> "验收黄：$yellow 层判不了/有可疑，已提示"
            AcceptanceTier.GREEN -> "验收绿：三层全过"
        }
        return AcceptanceVerdict(tier, mustStop, red, summary)
    }

    /** 拦下来的 notice（人话，进界面）。 */
    fun stopNotice(v: AcceptanceVerdict): String =
        "${v.summary}——本轮先停下，按上面点名的地方改完再继续"
}
