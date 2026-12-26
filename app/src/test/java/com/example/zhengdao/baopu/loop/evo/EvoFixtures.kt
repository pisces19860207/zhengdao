// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段C · 测试夹具：只造符合 786 报告 schema 的读数（真实 grader 另测）。
package com.example.zhengdao.baopu.loop.evo

internal object EvoFixtures {

    const val SHA = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"

    fun score(accuracyNumerator: Int = 100, hallNumerator: Int = 0): Narrative786Score {
        val acc = accuracyNumerator / 100.0
        val hall = hallNumerator / 18.0
        val json = "{" +
            "\"schema\":\"narrative-eval-report/1\"," +
            "\"input\":{\"valid\":100}," +
            "\"truth\":{\"total\":100,\"sha256\":\"$SHA\",\"counts\":{\"支持\":40,\"矛盾\":42,\"未知\":18}}," +
            "\"metrics\":{" +
            "\"overall_accuracy\":{\"numerator\":$accuracyNumerator,\"denominator\":100,\"rate\":$acc}," +
            "\"hallucination_rate\":{\"numerator\":$hallNumerator,\"denominator\":18,\"rate\":$hall}" +
            "}}"
        return Narrative786Score.parseReport(json)!!
    }

    fun proof(
        baseAcc: Int = 100,
        baseHall: Int = 0,
        candAcc: Int = 100,
        candHall: Int = 0,
    ): EvoEvalProof = EvoEvalProof(score(baseAcc, baseHall), score(candAcc, candHall))

    /** 满足 1509 最小改善幅度（准确率 +1/100）的证明，供非判分类测试作合法默认夹具。 */
    fun improvedProof(): EvoEvalProof = proof(baseAcc = 99, candAcc = 100)

    fun proposal(
        id: String = "p1",
        changes: List<ParamChange> = listOf(ParamChange(EvoParamKey.UNKNOWN_RATIO_LIMIT, 2, 3)),
        counterexamples: List<EvoCounterexample> = listOf(EvoCounterexample("ce1", "边界：UNKNOWN=20% 不触发", "观察：不弹")),
        evaluation: EvoEvalProof? = improvedProof(),
    ): EvoProposal = EvoProposal(id, changes, counterexamples, evaluation)
}