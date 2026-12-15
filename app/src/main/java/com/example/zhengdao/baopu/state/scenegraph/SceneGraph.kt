// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百三十六批 · 环境.分层场景图：一张图与它的不变量。
// 构造即校验，校验不过就抛——图不合法时不许进入判定（否则「这个房间能不能做这个动作」
// 会对着半张图给出假结论）：
//   ① 四层齐备、id 不重、边不重、边端点都存在
//   ② part-of 只能往上挂一层、每个非建筑恰好一个父、沿父链必须追到建筑（无环）
//   ③ 位置边的物件端只能是物体/部件，空间端只能是房间/物体，且空间端不许是物件自己的子孙
//   ④ 可做边的语境必须是本节点的上级空间（床在卧室里可坐 ⇒ 卧室是床的上级）
// 查询全部按固定次序返回；snapshot() 两跑逐字节相同。
package com.example.zhengdao.baopu.state.scenegraph

/** 分层场景图：节点表＋关系边表。纯数据，无 IO、无时钟、无随机。 */
internal class SceneGraph(nodes: List<SceneNode>, edges: List<SceneEdge>) {

    val nodes: List<SceneNode> = nodes.sortedBy { it.id }
    val edges: List<SceneEdge> = edges.sortedWith(SceneEdge.ORDER)

    private val byId: Map<String, SceneNode> = this.nodes.associateBy { it.id }
    private val parentById: Map<String, String>
    private val childrenById: Map<String, List<SceneNode>>

    init {
        require(this.nodes.map { it.id }.distinct().size == this.nodes.size) {
            "节点 id 不许重复：${this.nodes.map { it.id }.groupBy { id -> id }.filterValues { it.size > 1 }.keys}"
        }
        require(this.edges.distinct().size == this.edges.size) { "同一条边不许登记两次" }
        val dangling = this.edges.flatMap { listOf(it.from, it.to) }.filter { it !in byId }.distinct()
        require(dangling.isEmpty()) { "边指向不存在的节点：$dangling" }
        validateLayers()
        parentById = partOfParents()
        childrenById = parentById.entries
            .groupBy({ it.value }, { byId.getValue(it.key) })
            .mapValues { (_, kids) -> kids.sortedBy { it.id } }
        validateRooted()
        this.edges.forEach(::validateEdge)
    }

    fun node(id: String): SceneNode? = byId[id]

    fun parentOf(id: String): SceneNode? = parentById[id]?.let { byId[it] }

    fun childrenOf(id: String): List<SceneNode> = childrenById[id].orEmpty()

    /** 物件那一条位置边（in/on/behind）；没有就返回 null。 */
    fun placementEdgeOf(id: String): SceneEdge? =
        edges.firstOrNull { it.kind == EdgeKind.PLACEMENT && it.from == id }

    /** 某个节点登记的某项可做边；没登记就返回 null（判定据此判死，不猜）。 */
    fun affordanceEdgeOf(id: String, affordance: Affordance): SceneEdge? =
        edges.firstOrNull { it.kind == EdgeKind.AFFORDANCE && it.from == id && it.affordance == affordance }

    /** 从节点往上直到建筑的 id 链（不含自己）；用于把阻塞原因指到「哪一层」。 */
    fun lineageOf(id: String): List<String> {
        val out = ArrayList<String>()
        var cur = parentById[id]
        while (cur != null) {
            out += cur
            cur = parentById[cur]
        }
        return out
    }

    /** 逐字节快照：节点按 id、边按固定次序。 */
    fun snapshot(): String = buildString {
        nodes.forEach { append(it.line()).append('\n') }
        append("--\n")
        edges.forEach { append(it.line()).append('\n') }
    }

    private fun validateLayers() {
        val missing = Layer.entries.filter { layer -> nodes.none { it.layer == layer } }
        require(missing.isEmpty()) { "四层节点必须齐备，缺：${missing.map { it.label }}" }
    }

    private fun partOfParents(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (edge in edges.filter { it.kind == EdgeKind.PART_OF }) {
            val child = byId.getValue(edge.from)
            val parent = byId.getValue(edge.to)
            require(child.layer != Layer.BUILDING) { "建筑不许有父：${child.id}" }
            require(parent.layer in allowedParents(child.layer)) {
                "part-of 层位不合：${child.id}(${child.layer.label}) → ${parent.id}(${parent.layer.label})"
            }
            require(child.id !in out) { "一个节点只能有一个父：${child.id}" }
            out[child.id] = parent.id
        }
        val orphans = nodes.filter { it.layer != Layer.BUILDING && it.id !in out }
        require(orphans.isEmpty()) { "非建筑节点必须挂在父上，缺：${orphans.map { it.id }}" }
        return out
    }

    private fun allowedParents(layer: Layer): Set<Layer> = when (layer) {
        Layer.BUILDING -> emptySet()
        Layer.ROOM -> setOf(Layer.BUILDING)
        Layer.OBJECT -> setOf(Layer.ROOM)
        Layer.PART -> setOf(Layer.OBJECT, Layer.ROOM)
    }

    private fun validateRooted() {
        for (node in nodes) {
            var cur = node.id
            var hops = 0
            while (parentById.containsKey(cur)) {
                cur = parentById.getValue(cur)
                hops += 1
                require(hops < nodes.size) { "part-of 出现环：${node.id}" }
            }
            require(byId.getValue(cur).layer == Layer.BUILDING) {
                "节点沿父链追不到建筑：${node.id}（停在 ${byId.getValue(cur).id}）"
            }
        }
    }

    private fun validateEdge(edge: SceneEdge) {
        when (edge.kind) {
            EdgeKind.PART_OF -> Unit
            EdgeKind.PLACEMENT -> validatePlacement(edge)
            EdgeKind.AFFORDANCE -> validateAffordance(edge)
        }
    }

    private fun validatePlacement(edge: SceneEdge) {
        val item = byId.getValue(edge.from)
        val space = byId.getValue(edge.to)
        require(item.layer == Layer.OBJECT || item.layer == Layer.PART) {
            "位置边的物件端只能是物体/部件：${edge.line()}"
        }
        require(space.layer == Layer.ROOM || space.layer == Layer.OBJECT) {
            "位置边的空间端只能是房间/物体：${edge.line()}"
        }
        require(!isAncestorOf(item.id, space.id)) { "空间端不许是物件自己的子孙：${edge.line()}" }
    }

    private fun validateAffordance(edge: SceneEdge) {
        require(isAncestorOf(edge.to, edge.from)) { "可做边的语境必须是本节点的上级空间：${edge.line()}" }
    }

    private fun isAncestorOf(ancestorId: String, nodeId: String): Boolean {
        var cur = parentById[nodeId] ?: return false
        while (true) {
            if (cur == ancestorId) return true
            cur = parentById[cur] ?: return false
        }
    }
}