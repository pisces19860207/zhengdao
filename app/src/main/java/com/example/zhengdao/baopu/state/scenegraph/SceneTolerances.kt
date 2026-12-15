// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百三十六批 · 环境.分层场景图：档界。
// 655／660 只出厘米读数、不出档界；本包把读数切成 741 的小／中／大三档，
// 切法只有这里两个界（一个身位内＝小，房间尺度内＝中，再远＝大）。**不是新档**：
// 档位仍是 741 的 Grade，这里只是「哪一段算哪一档」的一条口径。
package com.example.zhengdao.baopu.state.scenegraph

/** 距离档界与接触容差（厘米）。只在 GeometryBridge 里用，判定侧只认档名。 */
internal object SceneTolerances {

    /** 小于它算「小」：一臂／一个身位之内。 */
    const val NEAR_CM = 60.0

    /** 小于它算「中」：同一房间尺度内；再远算「大」。 */
    const val FAR_CM = 180.0

    /**
     * 接触容差：与 655 的 `contactTolCm` 默认值同为 0——
     * 恰好接触（深度 0）不算互穿，只有真穿进去才算。
     */
    const val CONTACT_CM = 0.0

    /** 口径说明（随读数一起留痕）。 */
    const val BASIS = "距离档＝655 的 GJK 距离按 60/180 厘米切成 741 的小/中/大；本包不测距离、不造新档"
}