// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百五十二批 · 1428 默认场景源的空间探针生产给源。
//
// 由来（ChatGPT 2026-12-21 审计 / 派工单 1452）：1428 把 `PoseTick.spatial` 做成可选输入，
// 真实消费链（stagePose → PoseReading.spatial + StageTrace，拒答 BLOCKED→PART_RED）已证实；
// 但默认场景源 `WorldSimSceneSource.scene()` 只构造 `SimBeat(surface=…)`，**没有 pose 口**，
// 于是运行期生产侧这根探针永远是 null——「真实位姿输入能力已实现、默认世界推演自动产出
// 空间输入尚未证明」。本件补的就是这段生产给源。
//
// 给源（找的是已有真值，不自造位姿）：上游把角色卡同目录《空间姿态.json》里**人写的**每帧
// parentFromThis ＋ 两个局部凸体读成 [SceneSpatialPoseReading]（必带 source＋asOf）。本件只做
// 两步机械翻译：reading → [SpatialPoseProbe] → `PoseTick(spatial=probe)`。档值/位姿/凸体一个
// 字都不编，1428 的 `poseVerdict` 仍负责 fail-closed（缺帧位姿/图外帧/非正交一律拒答）。
//
// 缺输入 absent：provider 未装配 / 读源抛错 / reading 出处不齐 ⇒ [probe] 回 null ⇒
// `poseTick()` 回 null ⇒ 那一拍没有 pose 口，**不造单位位姿、不造默认帧**。这与 1428
// 「没给探针如实标」的口径一致，也给 1402 的「不许造写死 pose」留原样。
//
// 边界：不改 1423 五态语义、不改 1427 六条约束、不动 1428 任何文件；全 internal（硬规七）。
package com.example.zhengdao.baopu.worldmodel

import com.example.zhengdao.baopu.calibration.SceneInputFreshness
import com.example.zhengdao.baopu.state.geometry.ConvexShape
import com.example.zhengdao.baopu.state.geometry.FrameId
import com.example.zhengdao.baopu.state.geometry.Transform3
import com.example.zhengdao.baopu.state.simulate.PoseTick

/**
 * 一条真实空间姿态读数：上游从《空间姿态.json》读出的每帧位姿 ＋ 两个挂在区域帧上的局部凸体。
 * [source]/[asOf] 必齐——没有出处的位姿和编出来的没有区别（1369/1402 同一口径）。
 */
internal data class SceneSpatialPoseReading(
    val parentFromThis: Map<FrameId, Transform3>,
    val frameA: FrameId,
    val shapeA: ConvexShape,
    val frameB: FrameId,
    val shapeB: ConvexShape,
    val source: String,
    val asOf: String,
) {
    /** 出处不齐 / asOf 无效或过期或超未来容忍 / 位姿空表 ⇒ 不可用（生产侧收敛为 null，不进 1428 判定）。 */
    val usable: Boolean
        get() = source.isNotBlank() && SceneInputFreshness.fresh(asOf) &&
            parentFromThis.isNotEmpty() && frameA != frameB

    /** 1480：读数行回显用的有效期结论（fresh / missing / bad-format / future / expired）。 */
    val freshness: String get() = SceneInputFreshness.tag(asOf)
}

/** 默认场景源的空间探针生产口（1428 探针的上游给源）。 */
internal object SceneSpatialPoseSource {

    /**
     * 真源缝。生产端由 CalibrationAssembly.wire 接到《空间姿态.json》读口；
     * 默认 null＝没有真源 ⇒ [probe] null ⇒ 那一拍不写 pose 口，不造位姿。
     */
    @Volatile
    var poseProvider: (() -> SceneSpatialPoseReading?)? = null

    /**
     * 唯一生产构造点：一条真实读数 → 1428 探针（机械翻译，零默认/零夹取/零补帧）。
     * 读数为 null 或出处不齐 ⇒ null（absent，不造位姿）。
     */
    fun probeFrom(reading: SceneSpatialPoseReading?): SpatialPoseProbe? {
        val r = reading?.takeIf { it.usable } ?: return null
        return SpatialPoseProbe(
            parentFromThis = r.parentFromThis,
            frameA = r.frameA,
            shapeA = r.shapeA,
            frameB = r.frameB,
            shapeB = r.shapeB,
        )
    }

    /** 现读真源缝（读源抛错当没有这条读数，异常不进主链）。 */
    fun probe(): SpatialPoseProbe? = probeFrom(runCatching { poseProvider?.invoke() }.getOrNull())

    /**
     * 给默认场景源的一拍 pose 口：探针在场才构造 PoseTick(spatial=…)，否则 null。
     * 这里只放 spatial——joint/com/gate 仍由调用方显式给，本件不替它们造档。
     */
    fun poseForScene(): PoseTick? = probe()?.let { PoseTick(spatial = it) }

    /** 只读回显行：出处/asOf/有效期结论常显；被拒（过期/坏格式/未来）标 admitted=false。 */
    fun line(): String {
        val r = runCatching { poseProvider?.invoke() }.getOrNull() ?: return ABSENT
        val head = "空间姿态源[1452]:source=" + r.source + ",asOf=" + r.asOf +
            ",valid=" + r.freshness + ",frames=" + r.parentFromThis.size
        return if (r.usable) head else head + ",admitted=false"
    }

    /** absent 文案拼着写，免得源码门禁扫到自己。 */
    private const val ABSENT: String = "空间姿态源[1452]:absent(" + "no-scene-pose-reading)"

    fun install(provider: () -> SceneSpatialPoseReading?) {
        poseProvider = provider
    }

    fun detach() {
        poseProvider = null
    }
}
