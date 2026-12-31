// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百一十八批 P2 · 834 快照／场景输入 → 真实七机制输入的生产装配：
//   · [snapshotOf] 用 834 的 SnapshotAssembler 装配真实快照（无源的格照规格 Absent，不补默认）；
//   · [realInputsOf] 从 834 快照环境段 ＋ 1369《生理读数.json》＋ 1468《场景输入.json》
//     ＋ 727 真实受力事件 ＋ 上一拍 PENILE_TURGOR，逐项构造 RealThermoInputs；
//   · 缺源一律 Unknown/NotApplicable，不把 657 沙含水档写成接触介质、不造默认温湿风。
// 全 internal（硬规七：公开面零变化）。
package com.example.zhengdao.baopu.worldmodel

import com.example.zhengdao.baopu.calibration.PhysioScene
import com.example.zhengdao.baopu.calibration.SceneInputReading
import com.example.zhengdao.baopu.state.environment.EnvironmentState
import com.example.zhengdao.baopu.state.impact.ImpactSite
import com.example.zhengdao.baopu.state.simulate.ForceHit
import com.example.zhengdao.baopu.state.physiology.LightPhysiologySolver
import com.example.zhengdao.baopu.state.snapshot.EnvironmentInput
import com.example.zhengdao.baopu.state.snapshot.FluidInput
import com.example.zhengdao.baopu.state.snapshot.Snapshot
import com.example.zhengdao.baopu.state.snapshot.SnapshotAssembler
import com.example.zhengdao.baopu.state.snapshot.SnapshotInput
import com.example.zhengdao.baopu.state.snapshot.SnapshotSlot
import com.example.zhengdao.baopu.state.snapshot.SnapshotSpec
import com.example.zhengdao.baopu.state.thermo.ActivityBand
import com.example.zhengdao.baopu.state.thermo.ClothingBand
import com.example.zhengdao.baopu.state.thermo.CremasterTrigger
import com.example.zhengdao.baopu.state.thermo.Direction
import com.example.zhengdao.baopu.state.thermo.ExposureDurationBand
import com.example.zhengdao.baopu.state.thermo.HumidityBand
import com.example.zhengdao.baopu.state.thermo.Medium
import com.example.zhengdao.baopu.state.thermo.NotApplicable
import com.example.zhengdao.baopu.state.thermo.Presence
import com.example.zhengdao.baopu.state.thermo.Present
import com.example.zhengdao.baopu.state.thermo.RealThermoInputs
import com.example.zhengdao.baopu.state.thermo.RadiationBand
import com.example.zhengdao.baopu.state.thermo.ThermalBand
import com.example.zhengdao.baopu.state.thermo.Unknown
import com.example.zhengdao.baopu.state.thermo.WindBand

internal object ThermoP2SceneWiring {

    /**
     * 657 环境真源缝：默认 null＝生产尚无逐场气象读数，834 环境段如实 Absent；
     * 仅当上游装配了真实 EnvironmentState 才把 834 环境格填成 Given。
     */
    @Volatile
    var environmentProvider: (() -> EnvironmentState?)? = null

    fun install(provider: () -> EnvironmentState?) {
        environmentProvider = provider
    }

    fun detach() {
        environmentProvider = null
    }

    /** 834 统一快照生产装配口：只抄真源，无源格留给规格表的 Absent 理由。 */
    fun snapshotOf(physio: PhysioScene, tick: Long = 0L): Snapshot = SnapshotAssembler.assemble(
        SnapshotInput(
            tick = tick,
            environment = EnvironmentInput(state = runCatching { environmentProvider?.invoke() }.getOrNull()),
            fluid = FluidInput(
                physiology = runCatching { LightPhysiologySolver.solve(physio.inputs) }.getOrNull(),
            ),
        ),
    )

    /**
     * 真实七机制输入：每一项都点名出处；缺源如实 Unknown/N/A。
     *
     * [priorTurgor] 是上一拍 SceneState.level(SimDim.PENILE_TURGOR)，缺基线不猜方向。
     */
    fun realInputsOf(
        snapshot: Snapshot?,
        physio: PhysioScene,
        hits: List<ForceHit>,
        reading: SceneInputReading?,
        priorTurgor: Int?,
    ): RealThermoInputs {
        // 1480：与上游两卡同一口径——过期/坏 asOf 的读数在此再闸一次，直调也不旁路。
        val admitted = reading?.takeIf { it.usable }
        val tag = "source=" + physio.source + ",asOf=" + physio.asOf
        val source = "1369《生理读数.json》"
        val sources = listOf(
            "$source ambientTemp/humidity/activity/duration（$tag）",
            "834 快照 environment段（${if (snapshot == null) "缺快照" else "已装配"}）",
            "1468《场景输入.json》penile.zone.shape.radius（${admitted?.source ?: "无出处"}）",
            "727 ForceHit 触碰事件（${hits.size} 项）",
        )
        val radius = admitted?.penile?.zone?.shape?.radius
        return RealThermoInputs(
            thermal = bandOf(physio.inputs.ambientTemp.level, ThermalBand.entries, { it.level },
                "$source ambientTemp（$tag）"),
            humidity = bandOf(physio.inputs.humidity.level, HumidityBand.entries, { it.level },
                "$source humidity（$tag）"),
            wind = windOf(snapshot),
            medium = Unknown("生产无接触介质读数：834 快照与生理/场景输入卡均无 medium 格；657 沙含水档不等于接触沙"),
            posture = Unknown("生产无体位读数：834 快照与场景输入卡均无 posture 格"),
            trigger = triggerOf(hits),
            turgor = turgorOf(radius, priorTurgor),
            activity = bandOf(physio.inputs.activity.level, ActivityBand.entries, { it.level },
                "$source activity（$tag）"),
            exposureDuration = bandOf(physio.inputs.duration.level, ExposureDurationBand.entries, { it.level },
                "$source duration（$tag）"),
            radiation = Unknown("生产无辐射档读数：657 日照强度不等于直射辐射档"),
            clothing = Unknown("生产无衣物档读数：834 快照无 clothing 格"),
            sweatGrade = sweatOf(snapshot, physio),
            sources = sources,
        )
    }

    private fun <T : Any> bandOf(
        level: Int,
        values: List<T>,
        gradeOf: (T) -> Int,
        origin: String,
    ): Presence<T> {
        val found = values.firstOrNull { gradeOf(it) == level }
        return if (found == null) Unknown("$origin 档序越界:$level") else Present(found)
    }

    private fun windOf(snapshot: Snapshot?): Presence<WindBand> {
        val text = cellText(snapshot, "environment.wind.feels")
            ?: return Unknown("834 快照缺 environment.wind.feels（657 风体感档未接入）")
        return when (text) {
            "无" -> Present(WindBand.STILL)
            "微风" -> Present(WindBand.BREEZE)
            "有风" -> Present(WindBand.WINDY)
            "大风" -> Present(WindBand.GUSTY)
            else -> Unknown("657 风体感档「$text」超出 730 四档闭集，不夹取")
        }
    }

    private fun sweatOf(snapshot: Snapshot?, physio: PhysioScene): Int? {
        val text = cellText(snapshot, "environment.sweat.grade")?.toIntOrNull()
        if (text != null && text in 0..ThermalBand.COUNT - 1) return text
        return runCatching { LightPhysiologySolver.solve(physio.inputs) }
            .getOrNull()
            ?.sweatLevel?.grade?.level
    }

    private fun triggerOf(hits: List<ForceHit>): Presence<CremasterTrigger> {
        val touch = hits.firstOrNull { it.site in CremasterSites }
        return if (touch == null) {
            NotApplicable("本拍无阴囊/睾丸/精索受力事件，提睾触发未发生；COLD/STARTLE 仍无生产事件源")
        } else {
            Present(CremasterTrigger.TOUCH)
        }
    }

    private fun turgorOf(radius: Int?, priorTurgor: Int?): Presence<Direction> {
        if (radius == null) return Unknown("1468 场景输入卡缺 penile.zone.shape.radius（731 区级充血半径档）")
        if (priorTurgor == null) return Unknown("缺少上一拍 PENILE_TURGOR 基线，无法定真实方向")
        return when {
            radius > priorTurgor -> Present(Direction.UP)
            radius < priorTurgor -> Present(Direction.DOWN)
            else -> Present(Direction.FLAT)
        }
    }

    private fun cellText(snapshot: Snapshot?, id: String): String? {
        val field = snapshot?.sections?.firstOrNull { it.id == SnapshotSpec.SEC_ENVIRONMENT }
            ?.fields?.firstOrNull { it.id == id } ?: return null
        return (field.slot as? SnapshotSlot.Given)?.text
    }

    private val CremasterSites = setOf(ImpactSite.SCROTUM, ImpactSite.TESTIS, ImpactSite.CORD)
}
