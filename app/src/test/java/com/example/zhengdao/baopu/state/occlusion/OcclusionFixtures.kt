// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百六十一批 · 测试夹具：R5 三用例的几何摆位（树后的人／门框挡半边／完全可见）。
//
// 夹具只负责「把人和遮挡物摆好」；期望值一律写在测试里手算，不从被测实现取常量自证。
//
// 坐标约定（cm，与 655 内核同单位）：
//   视点在原点、朝 +Z 看；人站 z=100 平面，脸在正前方，左右肩各偏 ±30。
//   遮挡物摆在 z=50 平面（视点与人之间）：
//     · 「树」半径 45 的球把整颗人头的三条视线全挡住（脸/左右肩都挡）；
//     · 「门框」是一个偏左的盒（x∈[-65,5]），挡住脸与左肩的视线，右肩的视线从盒右侧绕过。
//   这些几何关系已用探针实测（见交付报告「夹具几何自证」一节），不是纸上推定。
package com.example.zhengdao.baopu.state.occlusion

import com.example.zhengdao.baopu.state.geometry.Box
import com.example.zhengdao.baopu.state.geometry.Sphere
import com.example.zhengdao.baopu.state.geometry.Vec3

internal object OcclusionFixtures {

    /** 视点：站在原点，朝前看。 */
    val eye: Vec3 = Vec3(0.0, 0.0, 0.0)

    /** 人脸：正前方。side=null —— 脸是个正面，不归属左右上下。 */
    val face: SamplePoint = SamplePoint("脸", null, Vec3(0.0, 0.0, 100.0))

    /** 左肩：side=LEFT。 */
    val leftShoulder: SamplePoint = SamplePoint("左肩", ExposedSide.LEFT, Vec3(-30.0, 0.0, 100.0))

    /** 右肩：side=RIGHT。 */
    val rightShoulder: SamplePoint = SamplePoint("右肩", ExposedSide.RIGHT, Vec3(30.0, 0.0, 100.0))

    /** 站着的人：脸 + 左右肩三个采样部位。 */
    fun person(): OcclusionTarget = OcclusionTarget("人", listOf(face, leftShoulder, rightShoulder))

    /**
     * 树：半径 45 的球，球心在原点与人之间的 (0,0,50)。
     * 视点到脸/左右肩三条视线都被它罩住 ⇒ 整颗人不可见（R5 用例一）。
     */
    val tree: Occluder = Occluder("树", Sphere(Vec3(0.0, 0.0, 50.0), 45.0))

    /**
     * 门框：偏左的盒。中心 (-35,0,50)、半宽 (30,100,5) ⇒ x∈[-65,-5]。
     * 只挡住左肩的视线（x=-30 恰在盒内）；脸(0) 与右肩(+30) 的视线都从盒子右侧绕过 ⇒ 露右侧（R5 用例二）。
     */
    val doorFrame: Occluder = Occluder("门框", Box(Vec3(-35.0, 0.0, 50.0), Vec3(30.0, 100.0, 5.0)))

    /** 视点带着一组候选遮挡物。 */
    fun viewpoint(candidates: List<Occluder>): OcclusionViewpoint = OcclusionViewpoint(eye, candidates)

    /** 用例一：树后的人。 */
    fun behindTree(): Pair<OcclusionTarget, OcclusionViewpoint> = person() to viewpoint(listOf(tree))

    /** 用例二：门框挡半边。 */
    fun behindDoorFrame(): Pair<OcclusionTarget, OcclusionViewpoint> = person() to viewpoint(listOf(doorFrame))

    /** 用例三：完全可见（没有遮挡者）。 */
    fun fullyVisible(): Pair<OcclusionTarget, OcclusionViewpoint> = person() to viewpoint(emptyList())
}
