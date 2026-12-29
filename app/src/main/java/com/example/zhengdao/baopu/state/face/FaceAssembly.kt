// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百一十九批 · 816 面部/发型（外貌差异化）总装接线：角色档案 → 世界模型 → 推演步。
//
// 只做搬运，不改 816 任何判据阈值、不补默认档、不扩角色卡白名单：
//   · [claims] 是角色档案持有的 FaceClaim 索引（install 注入；未注入即空表＝absent(未声明)）；
//   · 同场差异真调 [FaceChecks.scene] / [FaceChecks.sceneLine]；
//   · 嘴型动态真调 [MouthProfile.poseOf]（未给动态态 ⇒ null，不拿静息冒充动态）；
//   · 对外一行真调 [FaceSheet.line]（缺席逐字 absent(未声明)）。
// 推演步与门面只读，不新增 stage、不写任何 SimLevel、不改八阶段次序。
package com.example.zhengdao.baopu.state.face

/** 角色档案 → 816 判据的总装读口。全 internal，公开面零变化。 */
internal object FaceAssembly {

    @Volatile
    private var claimsProvider: () -> Map<String, FaceClaim> = { emptyMap() }

    /** 角色档案存储挂 FaceClaim：由持有者显式给索引，不自造、不猜归属。 */
    fun install(claims: () -> Map<String, FaceClaim>) {
        claimsProvider = claims
    }

    /** 测试收尾：回到「角色档案未挂面部断言」的缺省口径。 */
    fun resetForTest() {
        claimsProvider = { emptyMap() }
    }

    /** 角色档案当前面部断言（按 roleId 排序，确定性）。 */
    fun claims(): List<FaceClaim> = claimsProvider().toSortedMap().values.toList()

    fun claimOf(roleId: String): FaceClaim? = claimsProvider()[roleId]

    /** 同场多角色一致性：真调 [FaceChecks.scene]。 */
    fun scene(claims: List<FaceClaim> = claims()): List<FaceFinding> = FaceChecks.scene(claims)

    /** 同场一行：真调 [FaceChecks.sceneLine]；空表走 absent，不出「过零红」假结论。 */
    fun sceneLine(claims: List<FaceClaim> = claims()): String =
        if (claims.isEmpty()) absentLine() else FaceChecks.sceneLine(claims)

    /** 嘴型态切换：真调 [MouthProfile.poseOf]；claim/mouth/该动态态缺 ⇒ null（不补静息）。 */
    fun poseOf(claim: FaceClaim?, state: MouthState): MouthPose? = claim?.mouth?.poseOf(state)

    /** 单角色对外一行：真调 [FaceSheet.line]；缺席逐字 absent(未声明)。 */
    fun line(claim: FaceClaim?): String = claim?.let { FaceSheet.line(it) } ?: absentLine()

    /**
     * 推演只读附注：有面部断言才输出一行，缺则空串（缺省时旧 trace 逐字不变）。
     * 一次附注同时消费 [FaceSheet.line]、[FaceChecks.scene] 与 [MouthProfile.poseOf]。
     */
    fun note(claims: List<FaceClaim> = claims()): String {
        if (claims.isEmpty()) return ""
        val primary = claims.first()
        val findings = claims.flatMap { FaceChecks.review(it) } + scene(claims)
        val verdict = FaceChecks.verdictOf(findings)
        val poses = MouthState.entries.mapNotNull { poseOf(primary, it) }
        val parts = listOf(
            FaceSheet.line(primary),
            "同场=" + verdict.label,
            "嘴态可读=" + cn(poses.size),
        )
        return parts.joinToString("｜")
    }

    private fun cn(n: Int): String = when {
        n < 10 -> CN[n]
        n == 10 -> "十"
        else -> "十" + CN[n - 10]
    }

    private val CN = listOf("零", "一", "二", "三", "四", "五", "六", "七", "八", "九")

    /** 缺席口径：与 [FaceSheet] 同一头尾、同一 absent 词，不造一个「无面部」默认档。 */
    private fun absentLine(): String =
        FaceSheet.HEAD + " " + FaceSheet.ABSENT + FaceSheet.TAIL
}
