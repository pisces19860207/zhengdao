// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百九十五批 · 单测夹具：一块比例块的几种形状，够咬住 F1–F6。
// 夹具里的数是**读数**，不是新档：区间仍只在 ProportionCatalog 里有一份。
package com.example.zhengdao.baopu.state.bodyparts

object ProportionFixtures {

    /**
     * 660 夹具身材的口径（170、头身比 7.75、肩峰宽 0.2275、臂展 1.015）——四条都在区间内；
     * 另加一条耻骨高比 0.52（走 extra 入口，与未来真源同一条路），
     * 这样「区间被改窄」这类变异才有东西可咬（V3）。
     */
    fun inRange(): ProportionBlock = ProportionCatalog.blockOf(
        stature = 170.0,
        headBody = 7.75,
        shoulder = 0.2275,
        armSpan = 1.015,
        buildWord = "中",
        extra = mapOf(RatioAxis.PUBIC to 0.52),
    )

    /** F1a：九头身 + 一百六十二 ⇒ 撞九头身门槛。 */
    fun nineHead(): ProportionBlock = ProportionCatalog.blockOf(stature = 162.0, headBody = 9.0)

    /** F1b：八点八头身 + 一百六十二 ⇒ 头高只有十八点四，撞「身长头小」那条互斥。 */
    fun nineHeadAdjacent(): ProportionBlock = ProportionCatalog.blockOf(stature = 162.0, headBody = 8.8)

    /** F2：臂展一点一五倍身高 ⇒ 撞手臂过长。 */
    fun longArm(): ProportionBlock = ProportionCatalog.blockOf(stature = 170.0, armSpan = 1.15)

    /** 「头大身短」：一百七十五配六头身 ⇒ 头高二十九点二。 */
    fun bigHead(): ProportionBlock = ProportionCatalog.blockOf(stature = 175.0, headBody = 6.0)

    /** 五五分再往下：耻骨高比 0.47（另五条走 extra 入口，与生产同一条路）。 */
    fun shortLegs(): ProportionBlock = ProportionCatalog.blockOf(
        stature = 170.0,
        extra = mapOf(RatioAxis.PUBIC to 0.47),
    )

    /** 另五条里一条越界（手长比 0.14）：证明表里八条条条能咬，不只是三条。 */
    fun longHand(): ProportionBlock = ProportionCatalog.blockOf(
        stature = 170.0,
        extra = mapOf(RatioAxis.HAND to 0.14),
    )

    /** 空块：未设定身材时的形状。 */
    fun empty(): ProportionBlock = ProportionBlock.EMPTY

    /** 全身取景的正常图（700×1200，宽高比 0.58）。 */
    fun fullShot(width: Int = 700, height: Int = 1200): GeneratedGeometry =
        GeneratedGeometry(width = width, height = height, halfShot = false, judged = true)

    /** 半身取景（胸像）。 */
    fun halfShot(): GeneratedGeometry =
        GeneratedGeometry(width = 800, height = 900, halfShot = true, judged = true)

    /** 597 判不出的取景。 */
    fun unknownShot(): GeneratedGeometry =
        GeneratedGeometry(width = 800, height = 900, halfShot = false, judged = false)
}
