// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十九批 · 一条声学读数 + 三态判定 + 唯一出口。
//
// 读数是「一个声源在场景里怎么被听到」的结构化记录，不是声学仿真输入：
// 混响依据 836 的分层场景图（本仓以 860 的 SceneLayer 代理），掩蔽来源按 866/834 口径记名。
package com.example.zhengdao.baopu.state.acoustic

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard
import com.example.zhengdao.baopu.state.view.SceneLayer

/** 三态判定。severity 越大越严——取最严时用它，不依赖枚举声明次序。 */
internal enum class AcousticVerdict(val label: String, val severity: Int) {
    PASS("通过", 0),
    HINT("提示", 1),
    DENY("红", 2),
    ;

    companion object {
        fun worst(a: AcousticVerdict, b: AcousticVerdict): AcousticVerdict =
            if (a.severity >= b.severity) a else b
    }
}

/** 一条结论。 */
internal data class AcousticFinding(
    val verdict: AcousticVerdict,
    val code: String,
    val why: String,
    val source: String = ACOUSTIC_SOURCE,
    val asOf: String = ACOUSTIC_AS_OF,
) {
    init {
        require(code.isNotBlank()) { "结论缺代码：无来源" }
        require(why.isNotBlank()) { "结论缺理由：无来源" }
        BodyPartGuard.rejectMeasures(why)
    }

    /** 一行结论：判定＋代码＋理由（来源 日期）。 */
    fun line(): String =
        "[" + verdict.label + "] " + code + "：" + why + "（" + source + " " + asOf + "）"
}

/** 掩蔽来源：只记名，不测强度。口径引 866（地形）/834（统一快照）。 */
internal enum class MaskSource(val label: String) {
    NONE("无"),
    WIND("风"),
    WATER("水"),
    MACHINE("机器"),
    OTHER("其他声源"),
    ;

    companion object {
        const val COUNT = 5
    }
}

/**
 * 一条声学读数：五档位 + 场景依据 + 掩蔽来源。
 *
 * @param roleId 点名角色/叙述主体；不空
 * @param sceneLayer 836 分层场景图层（860 SceneLayer 代理）：混响依据，不许自造房间尺寸
 * @param note 叙述文本；进文本闸（禁分贝/禁语声十维/禁身体推断）
 */
internal data class AcousticReading(
    val roleId: String,
    val source: SourceTier,
    val distance: DistanceTier,
    val occlusion: OcclusionTier,
    val reverb: ReverbTier,
    val mask: MaskTier,
    val sceneLayer: SceneLayer,
    val maskSource: MaskSource = MaskSource.NONE,
    val note: String = "",
) {
    init {
        require(roleId.isNotBlank()) { "读数缺主体：结论点名不了" }
    }

    val key: AcousticKey get() = AcousticKey(source, distance, occlusion, reverb, mask)

    /** 可闻度三态：只查表。 */
    val audibility: Audibility get() = AcousticCatalog.audibilityOf(key)

    /** 一行读数：主体｜五档｜三态｜场景层；出门前过闸。 */
    fun line(): String {
        val text = roleId + "｜" + key.line() + "｜" + audibility.label +
            "｜场景层 " + sceneLayer.label + "｜掩蔽源 " + maskSource.label
        BodyPartGuard.rejectMeasures(text)
        return text
    }
}
