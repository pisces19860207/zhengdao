// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百九十二批 · 推演引擎：一拍之内的写账（冲突检测的**唯一**一处）。
//
// 规则只有两条，都写死在这里：
//   ① **同维不同档 ⇒ 冲突**。两个部件（或两个阶段）在同一拍对同一维写了不同的档，
//      引擎不选"更合理的那个"、不取平均、不后者覆盖前者——直接记账并让整拍红。
//      为什么：两个部件互相矛盾时，"挑一个"等于引擎替它们做了一次判决，而判决归各自的单。
//   ② **同维同档 ⇒ 一致**，只算一次写（幂等），并在拍的记录里记一条"一致"计数。
//      一致不是冲突：657 与 835 对同一片天给出同一个体感档，本来就该是同一条事实。
//   ③ **只对账不落账 ⇒ [probe]**：1347 的阴茎步拿 810 的角度档和已写的"形态·垂度"对一次；
//      没人写过就不写（不替 730 造垂度）、同档记一致、不同档记冲突。
//
// 冲突的**粒度**是"维"而不是"部件"：这正好对上派工单举的例子——730 说垂度↓、727 说压扁↑，
// 落在同一维（形态·垂度）上就是两条不同的档，于是报冲突，而不是静默留下一条。
package com.example.zhengdao.baopu.state.simulate

/** 一次写的下场。 */
internal enum class WriteVerdict {
    /** 这一维第一次被写。 */
    ACCEPTED,

    /** 已有人写过同一个档：算一致，不重复记账。 */
    AGREED,

    /** 已有人写过不同的档：冲突，整拍红。 */
    CONFLICT,
}

/** 一次**只对账、不落账**的探针下场（1347：810 的角度档拿去和 730/727 的垂度对）。 */
internal enum class ProbeVerdict {
    /** 这一维本拍还没人写过：不写、不冲突——引擎不替别人造这一维。 */
    NO_PRIOR,

    /** 与已写档相同：记一笔一致。 */
    AGREED,

    /** 与已写档不同：记一笔冲突（整拍红，不取一）。 */
    CONFLICT,
}

/**
 * 一拍的写账器。
 *
 * 顺序是**第一次写入的顺序**（`LinkedHashMap`），不是维度声明序——这样 trace 读起来就是
 * "逐段按件落账"的过程，而不是一张事后排好的表。
 */
internal class SimLedger(private val beat: Int) {

    private val byDim = LinkedHashMap<SimDim, SimLevel>()
    private val owner = LinkedHashMap<SimDim, String>()
    private val accepted = ArrayList<SimLevel>()
    private val conflicts = ArrayList<SimConflict>()
    private var agreements = 0

    /** 记一次写。返回这一笔的下场，调用方据此在阶段记录里写"接受/一致/冲突"。 */
    fun write(part: String, level: SimLevel): WriteVerdict {
        val existing = byDim[level.dim]
        if (existing == null) {
            byDim[level.dim] = level
            owner[level.dim] = part
            accepted.add(level)
            return WriteVerdict.ACCEPTED
        }
        if (existing.level == level.level) {
            agreements++
            return WriteVerdict.AGREED
        }
        conflicts.add(
            SimConflict(
                beat = beat,
                dim = level.dim,
                first = owner.getValue(level.dim),
                firstLevel = existing.level,
                second = part,
                secondLevel = level.level,
            ),
        )
        return WriteVerdict.CONFLICT
    }

    /** 这一拍真正落下的写（冲突的那一笔**不落**——整拍要红，落一半更糟）。 */
    fun accepted(): List<SimLevel> = accepted.toList()

    /** 这一拍查出来的冲突（按发现次序）。 */
    fun conflicts(): List<SimConflict> = conflicts.toList()

    /**
     * 探一次：只看这一维**已经写过**的档，与 [level] 比。
     *
     * 与 [write] 的分界写在名字里：`write` 会落账，`probe` **绝不落账**——
     * 1347 的阴茎步只有 810 的角度档，拿去和 730 的垂度/727 的压扁对账；
     * 这一维没人写过时它就不写（引擎不替 730 造垂度），同档记一致，不同档记冲突。
     */
    fun probe(part: String, level: SimLevel): ProbeVerdict {
        val existing = byDim[level.dim] ?: return ProbeVerdict.NO_PRIOR
        if (existing.level == level.level) {
            agreements++
            return ProbeVerdict.AGREED
        }
        conflicts.add(
            SimConflict(
                beat = beat,
                dim = level.dim,
                first = owner.getValue(level.dim),
                firstLevel = existing.level,
                second = part,
                secondLevel = level.level,
            ),
        )
        return ProbeVerdict.CONFLICT
    }

    /** 一致了几笔。 */
    fun agreements(): Int = agreements
}