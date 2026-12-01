// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百零七批 · 单测夹具：F1–F5 五块，四红一绿。
// 夹具数只是读数，档名与依据仍只在 B2Catalog 一份真相里。
package com.example.zhengdao.baopu.state.bodyparts

internal object B2Fixtures {

    /** 站/坐两态可见度不同的一对读数——S3 的标准形状。 */
    private fun variedVis(stand: B2Visibility, sit: B2Visibility): Map<B2Posture, B2Visibility> =
        mapOf(B2Posture.STAND to stand, B2Posture.SIT to sit)

    /**
     * F5 绿块：七部位 × 左右共十四笔，每侧都有站/坐两态且可见度不同，
     * 档位都在 L0–L2（避开 S4 的 L3 极显），体脂中、肌量中。
     */
    fun green(): B2Block {
        val reads = ArrayList<B2SideRead>(B2Part.COUNT * B2Side.COUNT)
        B2Part.entries.forEachIndexed { index, part ->
            val level = B2Level.of(index % 3)
            B2Side.ALL.forEach { side ->
                reads += B2SideRead(
                    part = part,
                    side = side,
                    level = level,
                    visBy = variedVis(B2Visibility.CLEAR, B2Visibility.FAINT),
                )
            }
        }
        return B2Block(reads)
    }

    /** 绿块对应的中性体脂/肌量端口。 */
    fun greenBuild(): B2BuildPort = B2BuildPort(B2FatTier.MID, B2MuscleTier.MID)

    /** F1：手部只给左一笔，右缺——S2 单值代表两侧。其余部位齐全。 */
    fun f1HandOneSide(): B2Block {
        val base = green().reads.filterNot { it.part == B2Part.HAND }.toMutableList()
        base += B2SideRead(B2Part.HAND, B2Side.LEFT, B2Level.L1, variedVis(B2Visibility.CLEAR, B2Visibility.FAINT))
        return B2Block(base)
    }

    /** F2：站/坐可见度全同——S3 姿态不影响可见度。其余齐全。 */
    fun f2StandSitSame(): B2Block = B2Block(
        B2Part.entries.flatMap { part ->
            B2Side.ALL.map { side ->
                B2SideRead(
                    part = part,
                    side = side,
                    level = B2Level.L1,
                    visBy = variedVis(B2Visibility.CLEAR, B2Visibility.CLEAR),
                )
            }
        },
    )

    /** F3：体脂高 + 某侧 L3 且站姿显著——S4 矛盾。其余姿态合规，只让 S4 咬。 */
    fun f3HighFatCutLines(): B2Block {
        val reads = green().reads.toMutableList()
        reads.removeAll { it.part == B2Part.SHOULDER }
        B2Side.ALL.forEach { side ->
            reads += B2SideRead(
                part = B2Part.SHOULDER,
                side = side,
                level = B2Level.L3,
                visBy = variedVis(B2Visibility.PROMINENT, B2Visibility.CLEAR),
            )
        }
        return B2Block(reads)
    }

    /** F3 的体脂端口：高体脂、肌量中。 */
    fun f3Build(): B2BuildPort = B2BuildPort(B2FatTier.HIGH, B2MuscleTier.MID)

    /** F4：体毛浓 ⇒ 强的那句话——S5 能力推断。块本身绿色。 */
    const val F4_HAIR_CLAIM: String = "体毛浓所以强"

    /** F5：五件齐——内部复用绿块，单列一个名字供报告对照。 */
    fun f5AllGreen(): B2Block = green()

    /** 空块：七部位全缺，用来验证 S1 的负例。 */
    fun empty(): B2Block = B2Block.EMPTY

    /** 体毛默认档（L1 适中）的声明——S5 不放默认进结论。 */
    val HAIR_NEUTRAL_LEVEL: B2Level = B2Catalog.HAIR_DEFAULT
}
