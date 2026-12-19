// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百二十七批 · 918 ShapeAdapter 的唯一落位实现（922 H10 余项）。
// 语义参数（已准入的 AdmittedParameters）→ ShapePrimitive(ConvexShape + Transform3) 列表。
// 只换形、不碰拓扑、不持约束、不做坐标推算（坐标系归 FrameResolver）：
// 输出 transform 恒为单位位姿——形体在自身局部系，跨系搬点不属适配层。
//
// 参数契约（最小工程映射，非解剖学权威）：
//   参数名 `shape.<kind>` 或 `shape.<kind>.<label>`，kind ∈ {sphere, capsule, box, ellipsoid, hull}；
//   值＝逗号分隔有限数：
//     sphere: cx,cy,cz,r            capsule: ax,ay,az,bx,by,bz,r
//     box: cx,cy,cz,hx,hy,hz        ellipsoid: cx,cy,cz,rx,ry,rz
//     hull: 顶点三元组串（至少 3 个数且为 3 的倍数）
// 缺值/坏值/负半径一律 absent(reason)，不造默认值；无形态参数也是 absent(NOT_OBSERVED)。
// 全 internal：公开面零变化（硬规七）。
package com.example.zhengdao.baopu.state.anatomy

import com.example.zhengdao.baopu.state.geometry.Box
import com.example.zhengdao.baopu.state.geometry.Capsule
import com.example.zhengdao.baopu.state.geometry.ConvexHull
import com.example.zhengdao.baopu.state.geometry.ConvexShape
import com.example.zhengdao.baopu.state.geometry.Ellipsoid
import com.example.zhengdao.baopu.state.geometry.Sphere
import com.example.zhengdao.baopu.state.geometry.Vec3

internal object DeclaredShapeAdapter : ShapeAdapter {

    /** 形态参数命名空间：只有 `shape.` 开头的已声明参数进入适配，其余参数不动。 */
    private const val PREFIX: String = "shape."

    /** 无形态参数时的 absent 主体。 */
    private const val SUBJECT: String = "anatomy.shape"

    /** 形状闭集五类（918 指定：形状闭集在 state/geometry/Shapes.kt）。 */
    private val KINDS: Set<String> = setOf("sphere", "capsule", "box", "ellipsoid", "hull")

    override fun adapt(parameters: AdmittedParameters): Resolution<List<ShapePrimitive>> {
        val declarations = parameters.spec.parameters.filter { it.name.startsWith(PREFIX) }
        if (declarations.isEmpty()) {
            return Resolution.Absent(SUBJECT, AbsenceReason.NOT_OBSERVED)
        }
        val primitives = ArrayList<ShapePrimitive>(declarations.size)
        for (declaration in declarations) {
            val name = declaration.name
            when (val value = parameters.read(name)) {
                is Resolution.Absent -> return value
                is Resolution.Present -> {
                    when (val adapted = adaptOne(name, value.value)) {
                        is Resolution.Absent -> return adapted
                        is Resolution.Present -> primitives.add(adapted.value)
                    }
                }
            }
        }
        return Resolution.Present(primitives.toList())
    }

    /** 单参数 → 单形体；任一环节不合法即 absent，不猜测、不兜底。 */
    private fun adaptOne(name: String, raw: String): Resolution<ShapePrimitive> {
        val rest = name.removePrefix(PREFIX)
        val kind = rest.substringBefore('.')
        val label = rest.substringAfter('.', missingDelimiterValue = kind)
        if (rest.isEmpty() || kind !in KINDS || label.isBlank()) {
            return Resolution.Absent(name, AbsenceReason.UNDECLARED_PARAMETER)
        }
        val numbers = parseNumbers(raw)
        if (numbers == null) {
            return Resolution.Absent(name, AbsenceReason.NOT_OBSERVED)
        }
        return buildPrimitive(name, kind, numbers)
    }

    /** 逗号分隔有限数；有任何一个解析不出或非有限 ⇒ null（不跳过、不填零）。 */
    private fun parseNumbers(raw: String): List<Double>? {
        val parts = raw.split(',')
        val numbers = ArrayList<Double>(parts.size)
        for (part in parts) {
            val value = part.trim().toDoubleOrNull()
            if (value == null || !value.isFinite()) return null
            numbers.add(value)
        }
        return numbers
    }

    private fun buildPrimitive(name: String, kind: String, numbers: List<Double>): Resolution<ShapePrimitive> =
        when (kind) {
            "sphere" -> sphereOf(name, numbers)
            "capsule" -> capsuleOf(name, numbers)
            "box" -> boxOf(name, numbers)
            "ellipsoid" -> ellipsoidOf(name, numbers)
            "hull" -> hullOf(name, numbers)
            else -> Resolution.Absent(name, AbsenceReason.UNDECLARED_PARAMETER)
        }

    private fun sphereOf(name: String, n: List<Double>): Resolution<ShapePrimitive> {
        if (n.size != 4 || n.get(3) < 0.0) return absent(name)
        return present(Sphere(Vec3(n.get(0), n.get(1), n.get(2)), n.get(3)))
    }

    private fun capsuleOf(name: String, n: List<Double>): Resolution<ShapePrimitive> {
        if (n.size != 7 || n.get(6) < 0.0) return absent(name)
        val a = Vec3(n.get(0), n.get(1), n.get(2))
        val b = Vec3(n.get(3), n.get(4), n.get(5))
        return present(Capsule(a, b, n.get(6)))
    }

    private fun boxOf(name: String, n: List<Double>): Resolution<ShapePrimitive> {
        if (n.size != 6 || n.get(3) < 0.0 || n.get(4) < 0.0 || n.get(5) < 0.0) return absent(name)
        return present(Box(Vec3(n.get(0), n.get(1), n.get(2)), Vec3(n.get(3), n.get(4), n.get(5))))
    }

    private fun ellipsoidOf(name: String, n: List<Double>): Resolution<ShapePrimitive> {
        if (n.size != 6 || n.get(3) < 0.0 || n.get(4) < 0.0 || n.get(5) < 0.0) return absent(name)
        return present(Ellipsoid(Vec3(n.get(0), n.get(1), n.get(2)), Vec3(n.get(3), n.get(4), n.get(5))))
    }

    private fun hullOf(name: String, n: List<Double>): Resolution<ShapePrimitive> {
        if (n.size < 3 || n.size % 3 != 0) return absent(name)
        val vertices = n.chunked(3).map { triple ->
            Vec3(triple.get(0), triple.get(1), triple.get(2))
        }
        return present(ConvexHull(vertices))
    }

    /** 适配成功：只换形；变换恒为单位位姿（局部系＝输出系，坐标系归 FrameResolver）。 */
    private fun present(shape: ConvexShape): Resolution<ShapePrimitive> =
        Resolution.Present(ShapePrimitive(shape, Transform3.IDENTITY))

    private fun absent(name: String): Resolution<ShapePrimitive> =
        Resolution.Absent(name, AbsenceReason.NOT_OBSERVED)
}
