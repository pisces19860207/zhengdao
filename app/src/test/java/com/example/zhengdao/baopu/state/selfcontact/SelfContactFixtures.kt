// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百六十八批 · 形轨.自接触：单测夹具。只读 docs/facts 三件，零写盘、零临时目录。
// 区态夹具的做法：先取 731 真查询结果，再 **copy 改两个档位**（cling/flatten）——
// 这样测的是「规则对区态有没有牙」，而不是「731 今天算出什么」，且不去改 731 一个字节。
package com.example.zhengdao.baopu.state.selfcontact

import com.example.zhengdao.baopu.state.bearing.Bearing6
import com.example.zhengdao.baopu.state.form.BodyState
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.geometry.Environment
import com.example.zhengdao.baopu.state.zone.ZoneFixtures
import com.example.zhengdao.baopu.state.zone.ZoneState

internal object SelfContactFixtures {

    val body: BodyState by lazy { FormFixtures.state() }

    val env: Environment = Environment(0.0, 0.0)

    /**
     * 731 区态夹具：档位由夹具指定（cling/flatten），其余逐字取 731 真查询结果。
     * 取默认 query()（thermo 非空）⇒ pose.cling 的 evidence 必然是「present」，copy 改值不会破 validate。
     */
    fun zoneState(zoneId: String = "glans", cling: Int = 0, flatten: Int = 0): ZoneState {
        val base = ZoneFixtures.query().getZoneState(zoneId)
        return base.copy(pose = base.pose.copy(cling = cling, flatten = flatten))
    }

    fun zone(id: String): ContactTarget = ContactTarget(TargetKind.ZONE, id)

    fun seg(name: String): ContactTarget = ContactTarget(TargetKind.SEGMENT, name)

    fun req(
        part: ContactPart = ContactPart.HAND_R,
        target: ContactTarget = zone("glans"),
        bearing: Bearing6 = Bearing6.FRONT,
        mode: ContactMode = ContactMode.PALM,
        force: ForceTier = ForceTier.MEDIUM,
    ): SelfContactRequest = SelfContactRequest(part, target, bearing, mode, force)

    /** 判定（默认不带 790 交叉、不带受限）。 */
    fun judge(
        request: SelfContactRequest,
        zoneState: ZoneState? = null,
        restriction: SelfContactRestriction = SelfContactRestrictions.NONE,
    ): SelfContactOutcome = SelfContactJudge.judge(body, env, request, zoneState, null, restriction)

    fun reached(outcome: SelfContactOutcome): SelfContactReading {
        require(outcome is SelfContactOutcome.Reached) { "期望可达，得：${describe(outcome)}" }
        return outcome.reading
    }

    fun blocked(outcome: SelfContactOutcome): SelfContactBlockage {
        require(outcome is SelfContactOutcome.Blocked) { "期望不可达，得：${describe(outcome)}" }
        return outcome.blockage
    }

    fun insufficient(outcome: SelfContactOutcome): SelfContactOutcome.Insufficient {
        require(outcome is SelfContactOutcome.Insufficient) { "期望条件不足，得：${describe(outcome)}" }
        return outcome
    }

    fun describe(outcome: SelfContactOutcome): String = when (outcome) {
        is SelfContactOutcome.Reached -> "可达(${outcome.reading.targetInstance}/${outcome.reading.area}/${outcome.reading.pressure})"
        is SelfContactOutcome.Blocked -> "不可达(${outcome.blockage.blockedBy.joinToString()})：${outcome.blockage.detail}"
        is SelfContactOutcome.Insufficient -> "条件不足(${outcome.absences.joinToString { it.what }})"
    }
}
