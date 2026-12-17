// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十六批 · G-1 空间坐标与变换契约 ①：坐标系身份。
// ⚠️ 与 865 的 `state/frame/`（骨点目录／骨性标志）无关——那是"标志目录"，
//     本文件是"坐标系身份"，两者只是都带了 frame 一词，语义不重叠、包名不混用。
// 本契约只做身份与父子关系（防环）；不含任何几何量、不含变换、不含时间。
package com.example.zhengdao.baopu.state.geometry

/**
 * 坐标系身份。闭集五种：
 *  - [WORLD]  世界系（唯一根，无父）
 *  - [BODY]   身体系
 *  - [CAMERA] 视点系（860 的视点表达本单不替换，这里只给身份）
 *  - [PART]   部位系 `part:<id>`
 *  - [OBJECT] 物体系 `object:<id>`
 *
 * 用 sealed class 而非全泛型 `Point3<TFrame>`：泛型会让类型爆炸、改动面失控（判据②）。
 * 身份只做"是哪个系"，点与向量仍用 [Vec3]／[PointRef]（见 GeometryContext.kt）。
 */
sealed class FrameId {

    data object WORLD : FrameId()
    data object BODY : FrameId()
    data object CAMERA : FrameId()

    data class PART(val id: String) : FrameId() {
        init { require(id.isNotBlank()) { "part 帧 id 不得空" } }
    }

    data class OBJECT(val id: String) : FrameId() {
        init { require(id.isNotBlank()) { "object 帧 id 不得空" } }
    }

    /** 稳定的字符串身份：world / body / camera / part:<id> / object:<id>。 */
    fun text(): String = when (this) {
        is WORLD -> "world"
        is BODY -> "body"
        is CAMERA -> "camera"
        is PART -> "part:$id"
        is OBJECT -> "object:$id"
    }

    companion object {
        /** 由 [text] 反解身份；非法串返回 null（不抛异常，便于入口校验）。 */
        fun parse(text: String): FrameId? = when {
            text == "world" -> WORLD
            text == "body" -> BODY
            text == "camera" -> CAMERA
            text.startsWith("part:") && text.length > 5 -> PART(text.removePrefix("part:"))
            text.startsWith("object:") && text.length > 7 -> OBJECT(text.removePrefix("object:"))
            else -> null
        }
    }
}

/**
 * 父子关系表：一条 `parent ← child` 的边。方向固定为"父指向子"，与
 * [Transform3] 的 parentFromChild 方向语义同一约定，不许反着写。
 */
data class FrameEdge(val parent: FrameId, val child: FrameId) {
    init { require(parent != child) { "帧不得以自身为父" } }
}

/**
 * 坐标系图的防环校验。只读，不改边表；返回诊断而不是静默丢环。
 * 复杂度刻意压低：单层邻接 + 迭代 DFS，无递归。
 */
object FrameGraph {

    /** 关系诊断。ok=true 表示无环、无重复边、单根。 */
    data class Report(
        val ok: Boolean,
        val reason: String? = null,
        val roots: List<FrameId> = emptyList(),
    )

    /**
     * 校验边表是否构成合法父子森林：
     *  - 每个 child 至多一个父（重复父亲＝歧义，红）；
     *  - 无环（含自环，[FrameEdge] 已挡自环，但两条边仍可构成 2-环）；
     *  - 根必须恰为 [FrameId.WORLD]（世界系唯一根）。
     */
    fun validate(edges: List<FrameEdge>): Report {
        if (edges.isEmpty()) return Report(true, roots = listOf(FrameId.WORLD))
        val childToParent = HashMap<FrameId, FrameId>()
        for (e in edges) {
            if (childToParent.containsKey(e.child)) {
                return Report(false, "帧 ${e.child.text()} 有多个父系")
            }
            childToParent[e.child] = e.parent
        }
        val root = walkToRoot(edges[0].parent, childToParent)
            ?: return Report(false, "检测到坐标系父子环")
        for (e in edges) {
            if (walkToRoot(e.parent, childToParent) != root) {
                return Report(false, "多根：坐标系森林必须同源于 world")
            }
        }
        if (root != FrameId.WORLD) return Report(false, "唯一根必须是 world，实际 ${root.text()}")
        val roots = edges.map { it.parent }.distinct()
        return Report(true, roots = roots)
    }

    /** 从 [start] 迭代上溯到根；遇环返回 null（访问步数超过边数即有环）。 */
    private fun walkToRoot(start: FrameId, parentOf: Map<FrameId, FrameId>): FrameId? {
        var cur = start
        var steps = 0
        while (parentOf.containsKey(cur)) {
            if (steps > parentOf.size) return null
            cur = parentOf.getValue(cur)
            steps++
        }
        return cur
    }
}
