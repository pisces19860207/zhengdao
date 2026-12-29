// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百一十九批 · 875 裆部隆起度总装给源：把纯判据 [GroinChecks.judge] 接进世界模型／推演只读链。
//
// 三条硬边界：
//   · 不新造档、不改 875 阈值、不把 687 可见度／814 本体形状混进隆起计算；
//   · 775 冻结子区全表作为入口校验（888 五列账「已引用／全表」的真实落点），
//     子区码越界 ⇒ 明确 absent，不猜档；
//   · 1514 输出轴隔离：groinBulge 引用账与 groinAxis 引用账分别输出，走向轴变量绝不进隆起账。
package com.example.zhengdao.baopu.state.projection

import com.example.zhengdao.baopu.state.subzone.SubzoneId

/** 一拍的 875 场景输入：已由上游给出的 875 证据包 ＋ 可选的 775 真子区码。 */
internal data class GroinSceneInput(
    val evidence: GroinEvidence,
    val subzoneCode: String? = null,
)

/** 875 生产总装给源：只读判据、只读出口，缺省返回 ""／null（不补默认档）。 */
internal object GroinSource {

    const val TAG: String = "外观隆起(875)"

    /** 888 全表引用落点：逐字读 775 的十五个冻结 code，不另抄一份常量表。 */
    fun subzoneCodes(): Set<String> = SubzoneId.entries.map { it.code }.toSet()

    fun evidenceFrom(scene: GroinSceneInput?): GroinEvidence? {
        if (scene == null) return null
        val code = scene.subzoneCode ?: return scene.evidence
        return if (code in subzoneCodes()) scene.evidence else null
    }

    fun verdictOf(scene: GroinSceneInput?): GroinVerdict? = evidenceFrom(scene)?.let { GroinChecks.judge(it) }

    /** 唯一总装渲染行：按 1514 分轴列出真实引用；缺输入 ⇒ ""（旧 trace 逐字节等价）。 */
    fun line(scene: GroinSceneInput?): String {
        if (scene == null) return ""
        if (scene.subzoneCode != null && scene.subzoneCode !in subzoneCodes()) {
            return TAG + "｜absent(775子区码越界)"
        }
        return when (val verdict = GroinChecks.judge(scene.evidence)) {
            is GroinVerdict.Graded -> {
                val data = verdict.data
                listOf(
                    TAG,
                    "姿态=" + data.groinPose.label,
                    "groinBulge=" + data.groinBulge.label,
                    "groinAxis=" + data.groinAxis.label,
                    "bulge引用=" + data.citations.joinToString(",") { it.variable?.name ?: "POSE" },
                    "axis引用=" + data.axisCitations.joinToString(",") { it.variable?.name ?: "POSE" },
                    data.sentence,
                ).joinToString("｜")
            }
            is GroinVerdict.Absent ->
                TAG + "｜absent(" + verdict.missing.joinToString(",") + ")｜" + verdict.pending.sorted().joinToString(",")
            is GroinVerdict.Refused ->
                TAG + "｜" + verdict.findings.joinToString("；") { it.line() }
        }
    }
}
