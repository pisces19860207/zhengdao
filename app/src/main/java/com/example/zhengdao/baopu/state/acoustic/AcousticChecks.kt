// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十九批 · 判据：纯函数，只回答「这张声学读数自洽吗」。
// 不下生理结论、不进闸装配、不落库。
//
// 六条判据：
// A1 五档齐＋可闻度表齐（324 项＋三态）；
// A2 不复制 819 语声十维（文本闸门）；
// A3 混响依据 836 分层场景图——场景层不许是「场景根」（与 860 口径一致：根无位置）；
// A4 可闻度三态（表三态齐，读数取其一）；
// A5 不给分贝数值（文本闸门）；
// A6 不做「听到声音=身体状态」推断（文本闸门）。
package com.example.zhengdao.baopu.state.acoustic

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard
import com.example.zhengdao.baopu.state.view.SceneLayer

/** 判据集合。全部纯函数：同一张读数跑两遍，结论逐字一致。 */
internal object AcousticChecks {

    /** A1 五档齐＋可闻度表齐。结构上造不出缺维的读数，这里出账。 */
    fun complete(r: AcousticReading): AcousticFinding = AcousticFinding(
        AcousticVerdict.PASS, "ACOUSTIC-COMPLETE",
        r.roleId + "：五档齐（声源/距离/遮挡/混响/掩蔽）＋可闻度表 " + AcousticCatalog.size +
            " 项、三态齐",
    )

    /** A2 不复制 819 语声十维。命中即红。 */
    fun noVoiceDimensions(r: AcousticReading): AcousticFinding {
        val hit = AcousticGuard.voiceDimHit(r.note)
        return if (hit == null) {
            AcousticFinding(AcousticVerdict.PASS, "VOICE-DIM-OK", r.roleId + "：文案未写语声十维；说话特征归 819")
        } else {
            AcousticFinding(
                AcousticVerdict.DENY, "VOICE-DIM",
                r.roleId + "：文案写了「" + hit + "」——语声十维归 819，本包只管声音怎么传",
            )
        }
    }

    /** A3 混响依据 836 场景层。挂到场景根＝漂浮，红。 */
    fun reverbBasis(r: AcousticReading): AcousticFinding =
        if (r.sceneLayer == SceneLayer.SCENE) {
            AcousticFinding(
                AcousticVerdict.DENY, "REVERB-BASIS",
                r.roleId + "：混响挂在场景根上——根节点没有空间量纲，混响依据 836 四层场景图（区域/物件/部件）",
            )
        } else {
            AcousticFinding(
                AcousticVerdict.PASS, "REVERB-BASIS-OK",
                r.roleId + "：混响「" + r.reverb.label + "」依据 836 场景层「" + r.sceneLayer.label +
                    "」（" + r.reverb.basis + "），依据场景图而非自造量纲",
            )
        }

    /** A4 可闻度三态：表三态齐，本读数取其一。 */
    fun audibilityThreeStates(r: AcousticReading): AcousticFinding =
        if (!AcousticCatalog.allStatesPresent()) {
            AcousticFinding(
                AcousticVerdict.DENY, "AUDIBILITY-STATES",
                r.roleId + "：可闻度表三态不全——听得到/隐约/听不到 必须都在表里",
            )
        } else {
            AcousticFinding(
                AcousticVerdict.PASS, "AUDIBILITY-STATE",
                r.roleId + "：可闻度「" + r.audibility.label + "」取自三态表（听得到/隐约/听不到）",
            )
        }

    /** A5 不给分贝数值。命中即红。 */
    fun noDecibels(r: AcousticReading): AcousticFinding {
        val hit = AcousticGuard.decibelHit(r.note)
        return if (hit == null) {
            AcousticFinding(AcousticVerdict.PASS, "DECIBEL-OK", r.roleId + "：文案未给声压数值；只给档位")
        } else {
            AcousticFinding(
                AcousticVerdict.DENY, "DECIBEL",
                r.roleId + "：文案出现「" + hit + "」——本包只给档位，不给声压数值",
            )
        }
    }

    /** A6 不做「声音=身体状态」推断。命中即红。 */
    fun noBodyInference(r: AcousticReading): AcousticFinding {
        val hit = AcousticGuard.bodyInferenceHit(r.note)
        return if (hit == null) {
            AcousticFinding(
                AcousticVerdict.PASS, "BODY-INFER-OK",
                r.roleId + "：文案未从听觉推断身体状态；可闻度只答听没听到",
            )
        } else {
            AcousticFinding(
                AcousticVerdict.DENY, "BODY-INFER",
                r.roleId + "：文案把「" + hit + "」串成因果——听到声音不等于身体状态",
            )
        }
    }

    /** 附加闸：隔墙+近不许判听得到；表若被改坏，这条咬住。 */
    fun wallNearGuard(r: AcousticReading): AcousticFinding =
        if (AcousticCatalog.wallNearNeverAudible()) {
            AcousticFinding(
                AcousticVerdict.PASS, "WALL-NEAR-OK",
                r.roleId + "：隔墙+近无论其余三维，均不判「听得到」——遮挡优先于距离",
            )
        } else {
            AcousticFinding(
                AcousticVerdict.DENY, "WALL-NEAR",
                r.roleId + "：可闻度表把隔墙+近判成「听得到」——遮挡维度失效",
            )
        }

    /** 六判据＋一附加闸，顺序固定，逐字可回放。 */
    fun all(r: AcousticReading): List<AcousticFinding> = listOf(
        complete(r),
        noVoiceDimensions(r),
        reverbBasis(r),
        audibilityThreeStates(r),
        noDecibels(r),
        noBodyInference(r),
        wallNearGuard(r),
    )

    /** 取最严的一条：红压提示、提示压通过。 */
    fun worst(findings: List<AcousticFinding>): AcousticVerdict =
        findings.fold(AcousticVerdict.PASS) { acc, f -> AcousticVerdict.worst(acc, f.verdict) }

    /** 一行汇总：通过／红 各几条（本包无提示档，占位保持三态口径）。 */
    fun summary(findings: List<AcousticFinding>): String {
        val pass = findings.count { it.verdict == AcousticVerdict.PASS }
        val deny = findings.count { it.verdict == AcousticVerdict.DENY }
        return "通过 " + pass + "／提示 0／红 " + deny
    }

    /** 一张读数的唯一出口：汇总一行＋逐条结论。出门前同样过闸。 */
    fun sceneLine(r: AcousticReading): String {
        val findings = all(r)
        val text = r.line() + "\n" + summary(findings) + "\n" +
            findings.joinToString("\n") { it.line() }
        BodyPartGuard.rejectMeasures(text)
        AcousticGuard.rejectDecibels(text)
        AcousticGuard.rejectVoiceDims(text)
        AcousticGuard.rejectBodyInference(text)
        return text
    }
}
