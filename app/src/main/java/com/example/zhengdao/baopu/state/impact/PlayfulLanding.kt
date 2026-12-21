// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百九十八批 · 玩闹落点与后果估计主口：先给「可能落在哪」，再给「后果范围」。
//
// 判定顺序（写在结果 order 里，不许跳步）：
//   ① 落点集合：11 区＋概率方向（无百分比、无点值；下体六项必在）
//   ② 缓冲层先减档：四项 0–2 → cushionTotal → 按落点区有效缓冲（薄区扣 2 档）
//   ③ 能量档：起跳源＋高度＋起跳力＋体重＋着地部位 → 727 ImpactTable.impact 三段查表（只调用，不改 727）
//   ④ 后果档范围＝727 能量档 − 落点有效缓冲（先减缓冲再判后果；默认 ≤2 档）
//   ⑤ 上限闸：3 档只在 高处＋硬着地（头/膝）＋无缓冲 且 能量到顶（高＋助跑＋重＋头/膝）时允许，标「罕见」
//
// 边界：不做精确弹道/刚体仿真（无浮点、无积分）；不做医学判断；不是格斗/器械/连续殴打语境。
package com.example.zhengdao.baopu.state.impact

internal object PlayfulLanding {

    /** 唯一判定口：全档位输入 → 落点集合＋后果档范围＋不确定性＋护住档＋失控/认知/事后＋缓冲。 */
    fun evaluate(input: PlayfulInput): PlayfulResult {
        // ② 缓冲层先减档：先算 cushionTotal，再进入能量与后果（判定顺序不跳步）
        val cushionTotal = input.cushion.total
        val cushionNote = PlayfulLandingTable.cushionNote(input.cushion)
        // ① 落点集合：集合＋概率方向（不给点值、不给百分比）
        val zones = PlayfulLandingTable.zoneOdds(input)
        // ③ 能量档：起跳源＋高度＋起跳力＋体重＋着地部位 → 727 三段映射（只调用 ImpactTable.impact，不改 727）
        val speed = PlayfulLandingTable.speedOf(input)
        val mass = PlayfulLandingTable.massOf(input)
        val impact = ImpactTable.impact(speed, mass, input.contactArea.areaTier)
        val energyTier = impact.level
        // ④ 后果档范围：先减缓冲（按落点区有效缓冲）再判后果
        val zoneTiers = PlayfulLandingTable.zoneTiers(zones, energyTier, input.cushion)
        val rareBases = PlayfulLandingTable.rareBases(input, cushionTotal)
        val rare = rareBases.size == 3 && PlayfulLandingTable.energyTop(input)
        val range = PlayfulLandingTable.tierRange(zoneTiers, rare)
        return PlayfulResult(
            likelyZones = zones,
            impactTier = range,
            uncertainty = PlayfulLandingTable.UNCERTAINTY,
            guardAction = PlayfulLandingTable.guardAction(input),
            forceControl = input.forceControl,
            awareness = input.awareness,
            aftermath = PlayfulLandingTable.aftermath(input, range),
            cushion = input.cushion,
            cushionTotal = cushionTotal,
            energyTier = energyTier,
            speed = speed,
            rare = rare,
            tierBasis = tierBasis(input, speed, mass, energyTier, range, rare, rareBases),
            cushionNote = cushionNote,
            distortionNotes = distortionNotes(input),
            order = PlayfulLandingTable.ORDER,
        )
    }

    private fun tierBasis(
        input: PlayfulInput,
        speed: SpeedTier,
        mass: MassTier,
        energyTier: Int,
        range: TierRange,
        rare: Boolean,
        rareBases: List<String>,
    ): List<String> {
        val energyLine = "能量档=$energyTier（727 三段映射：速度=${speed.label}｜质量=${mass.label}｜" +
            "面积=${input.contactArea.label}｜失控档=${input.forceControl.label}）"
        if (rare) {
            return rareBases + listOf(
                energyLine,
                "能量到顶（高＋助跑＋重＋头/膝着地）＋三依据齐 ⇒ 仅此处允许上探 3 档，并标「罕见」",
            )
        }
        val capLine = "家庭玩闹语境：默认上限 ≤2 档；3 档须 高处＋硬着地＋无缓冲 且能量到顶（本单 $range）"
        return listOf(energyLine, "先减缓冲再判后果：落点有效缓冲后档位取范围 ${range.label}", capLine)
    }

    private fun distortionNotes(input: PlayfulInput): List<String> {
        val out = mutableListOf<String>()
        if (input.awareness == Awareness.UNDERSTANDS) {
            out += "失真提示：孩子通常不会「理解」后果量级（典型＝完全没意识到）；认知只影响事后反应，不影响后果档"
        }
        if (input.forceControl == ForceControl.CONTROLLED) {
            out += "有控制档依据=${input.controlBasis?.trim()}"
        }
        return out
    }
}