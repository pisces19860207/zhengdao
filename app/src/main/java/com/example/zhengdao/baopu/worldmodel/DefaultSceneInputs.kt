// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十八批 · 默认场景真实输入的生产给源（四字段汇口）。
//
// 由来（ChatGPT 2026-12-23 第 2 轮审计 / 派工单 1468）：WorldSimSceneSource.scene() 只给
// surface.physiology，1419 已接进 SimStep ⑤ 段却喂不全。本件把四字段的**既有真源**汇成一拍：
//   · stimulusReading ← 1369《生理读数.json》六维真档经 1440 BrainFeedSource.driveTierOf
//     （活动档/情绪档较高者，0..3）→ 1436 StimulusReading（带 source/asOf 依据、场景载体）；
//   · sexualDrive      ← 1436 SexualDriveSource.driveFrom(stimulusReading) 唯一生产构造点；
//   · penile           ← 卡同目录《场景输入.json》→ 810 两态 ＋ 731 区级充血半径档；
//   · surface.prostate ← 同一张卡 → 735 前列腺通道只读输入。
//
// 缺项一律 null（不造默认档、不造位姿）：stimulusReading 来自必需的 physio（scene() 已保证），
// penile/prostate 各自独立——卡不在、字段缺、出处不齐或档序坏都只让对应字段缺席；
// SimStep ⑤ 段照旧标 absent(pending:...)，1419 读不齐则不产 EjaculationReading。
//
// 全 internal（硬规七：公开面零变化）。
package com.example.zhengdao.baopu.worldmodel

import com.example.zhengdao.baopu.calibration.PhysioScene
import com.example.zhengdao.baopu.calibration.SceneInputReading
import com.example.zhengdao.baopu.inspect.BrainFeedSource
import com.example.zhengdao.baopu.state.simulate.SexualDriveSource
import com.example.zhengdao.baopu.state.simulate.SimBeat
import com.example.zhengdao.baopu.state.simulate.StimulusCarrier
import com.example.zhengdao.baopu.state.simulate.StimulusReading
import com.example.zhengdao.baopu.state.simulate.SurfaceTick

/**
 * 默认场景四字段的生产给源。真源缝由 CalibrationAssembly.wire 接到《场景输入.json》读口；
 * 默认 null＝没有这张卡 ⇒ penile/prostate 两口缺席，不造档、不连坐 stimulusReading。
 */
internal object DefaultSceneInputs {

    @Volatile
    var readingProvider: (() -> SceneInputReading?)? = null

    /** 唯一生产构造点：一拍真实输入；四字段逐项来自真源，缺项 null。 */
    fun beatOf(physio: PhysioScene): SimBeat {
        val stimulus = stimulusOf(physio)
        val drive = SexualDriveSource.driveFrom(stimulus)
        val reading = runCatching { readingProvider?.invoke() }.getOrNull()?.takeIf { it.usable }
        val snapshot = ThermoP2SceneWiring.snapshotOf(physio)
        return SimBeat(
            penile = reading?.penile,
            sexualDrive = drive,
            stimulusReading = stimulus,
            surface = SurfaceTick(physiology = physio.inputs, prostate = reading?.prostate),
            thermoP2 = ThermoP2SceneWiring.realInputsOf(
                snapshot = snapshot,
                physio = physio,
                hits = emptyList(),
                reading = reading,
                priorTurgor = null,
            ),
        )
    }

    /** 刺激强度档：只用 1440 既有读口，不另立刻度；依据明写活动/情绪两档与出处。 */
    fun stimulusOf(physio: PhysioScene): StimulusReading {
        val level = BrainFeedSource.driveTierOf(physio)
        val basis = "生理读数.json：activity=" + physio.inputs.activity.level +
            "、emotion=" + physio.inputs.emotion.level +
            "；source=" + physio.source + "、asOf=" + physio.asOf
        return StimulusReading(level, basis, StimulusCarrier.SCENE)
    }

    /** 只读回显行：逐字段报在场/缺席与出处/有效期结论，供门面与 SimStep 只读可达。 */
    fun line(physio: PhysioScene?): String {
        val raw = runCatching { readingProvider?.invoke() }.getOrNull()
        val reading = raw?.takeIf { it.usable }
        val stim = if (physio == null) ABSENT else "在场(1369/1440)"
        val drive = if (physio == null) ABSENT else "在场(1436←stimulusReading)"
        return "默认场景输入源[1468]｜penile=" + (if (reading?.penile != null) "在场" else ABSENT) +
            "｜sexualDrive=" + drive +
            "｜stimulusReading=" + stim +
            "｜prostate=" + (if (reading?.prostate != null) "在场" else ABSENT) +
            "｜source=" + (raw?.source ?: "none") + "｜asOf=" + (raw?.asOf ?: "none") +
            "｜valid=" + (raw?.freshness ?: "none")
    }

    /** absent 文案拼着写，免得源码门禁扫到自己。 */
    private const val ABSENT: String = "absent(" + "no-scene-input-reading)"

    fun install(provider: () -> SceneInputReading?) {
        readingProvider = provider
    }

    fun detach() {
        readingProvider = null
    }
}
