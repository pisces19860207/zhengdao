// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百三十六批 · 环境.分层场景图：节点。
// 每个节点四件齐：id／类型（带层位）／尺寸档／可通行性。尺寸档借 741 的 Grade，
// 本包不出现厘米：房高够不够是 741 的档比较，物件多大是这里的档，两者同一套档位。
// 三类第三方输入按层归位：房间带 741 空间档与 795 容量断言，物体可带 741 空间档
// （能钻进去的柜子），部件带 742 孔位参数（能穿过去的门/孔）。别层带了就构造失败。
package com.example.zhengdao.baopu.state.scenegraph

import com.example.zhengdao.baopu.state.capacity.CapacityClaim
import com.example.zhengdao.baopu.state.containment.Grade
import com.example.zhengdao.baopu.state.containment.SpaceProfile
import com.example.zhengdao.baopu.state.geometry.applied.OpeningParams

/** 一个场景节点。层位由类型推出，避免「类型说房间、层位写物体」这种自相矛盾。 */
internal data class SceneNode(
    val id: String,
    val type: NodeType,
    val size: Grade,
    val passability: Passability,
    val space: SpaceProfile? = null,
    val opening: OpeningParams? = null,
    val capacity: CapacityClaim? = null,
) {
    val layer: Layer get() = type.layer

    init {
        require(id.isNotBlank()) { "节点必须有 id" }
        require(space == null || layer == Layer.ROOM || layer == Layer.OBJECT) {
            "只有房间与物体能带 741 空间档：$id（${layer.label}）"
        }
        require(opening == null || layer == Layer.PART) {
            "只有部件能带 742 孔位参数：$id（${layer.label}）"
        }
        require(capacity == null || layer == Layer.ROOM) {
            "只有房间能带 795 容量断言：$id（${layer.label}）"
        }
    }

    /** 机读快照：只含档名与状态词，不含任何量值。 */
    fun line(): String = buildString {
        append(id).append('｜').append(layer.label).append('/').append(type.label)
        append("｜尺寸").append(size.label).append('｜').append(passability.label)
        space?.let { append("｜空间=").append(it.label) }
        opening?.let { append("｜孔位=").append(it.line()) }
        if (capacity != null) append("｜容量断言=已登记")
    }
}