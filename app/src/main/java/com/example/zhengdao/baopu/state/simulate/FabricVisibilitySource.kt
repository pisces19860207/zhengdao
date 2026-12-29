// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百一十九批 · 687 布料与着装可见度总装给源：真实场景输入 → FabricVisibilityWire。
//
// 只搬运、不改 687 任何分档、阈值与来源标签：
//   · 唯一判读口是 [FabricVisibilityWire.grade]（此前生产零 caller），不绕过它另算 r/H/C；
//   · 保留五分区四因素档、总述与来源标签（666 实测 C 表 + 扩展属性 ○ 设定）；
//   · 输入缺 ⇒ absent，不给默认面料/站姿；表外面料 ⇒ 687 原生 Refused（不静默放行）。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.body.ColorDepth
import com.example.zhengdao.baopu.body.ExternalPressure
import com.example.zhengdao.baopu.body.FabricProfiles
import com.example.zhengdao.baopu.body.FabricVisibilityVerdict
import com.example.zhengdao.baopu.body.FabricVisibilityWire
import com.example.zhengdao.baopu.body.SilhouettePosture

/** 一拍的面料/姿态读数：来自场景供稿，缺谁就整条缺席（不猜面料、不默认站姿）。 */
internal data class FabricSceneInput(
    val fabricName: String,
    val posture: SilhouettePosture,
    val pressure: ExternalPressure = ExternalPressure.NONE,
    val colorDepth: ColorDepth = ColorDepth.MEDIUM,
    val wetFilm: Int = 0,
    val beatsElapsed: Int = 0,
)

/** 687 总装只读给源：生产唯一入口 [FabricVisibilityWire.grade] 的调用点。 */
internal object FabricVisibilitySource {

    fun verdictOf(input: FabricSceneInput?): FabricVisibilityVerdict? = input?.let {
        FabricVisibilityWire.grade(
            heightField = FabricVisibilityWire.FIXTURE,
            fabricName = it.fabricName,
            posture = it.posture,
            pressure = it.pressure,
            colorDepth = it.colorDepth,
            wetFilm = it.wetFilm,
            beatsElapsed = it.beatsElapsed,
        )
    }

    /** 推演只读附注：有输入才出字，缺省空串（旧 trace 逐字不变）。 */
    fun line(input: FabricSceneInput?): String = verdictOf(input)?.let { verdict ->
        FABRIC_TAG + "｜来源=" + sourceOf(input!!.fabricName) + "｜" + verdict.sentence
    } ?: ""

    /** 来源标签原样取自 687 材质扩展表（○ 设定不冒充实测）；表外面料由 Wire 自己拒绝。 */
    private fun sourceOf(fabricName: String): String =
        FabricProfiles.byName(fabricName)?.thickness?.source?.label ?: "表外拒绝"

    private const val FABRIC_TAG = "687 布料可见度"
}
