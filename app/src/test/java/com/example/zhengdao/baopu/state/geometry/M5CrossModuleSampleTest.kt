// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.state.geometry

import com.example.zhengdao.baopu.geometry.applied.AppliedJudge
import com.example.zhengdao.baopu.geometry.applied.AppliedVerdict
import com.example.zhengdao.baopu.geometry.applied.Gate
import com.example.zhengdao.baopu.geometry.applied.Pole
import com.example.zhengdao.baopu.geometry.applied.Space
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * 984 · M5 跨模块验证样板：`state.geometry`（GJK/EPA 数值内核）× `geometry.applied`（989 闭式判定器）。
 *
 * 同喂 989 基准 docs/geometry/applied-gate-baseline-989.json（期望值=解析几何手算），三向对拍：
 * ① 闭式路：AppliedJudge 三态/代码 == 基准期望（逐组精确相等，零容差）；
 * ② 数值路：内核用「胶囊杆 × 四门框盒」的 GJK/EPA 碰撞，独立回答闭式声称的两条几何谓词——
 *    P1 截面包含（F2：D ≤ min(H,W)）、P2 平面斜放（F4/F5：L ≤ √((H−D)²+(W−D)²)），逐组相等；
 * ③ 三态合成：由 P1/P2＋净空比较推出的三态 == 判定器三态。
 *
 * 通过条件（事前钉死，963 §5）：①15/15、②24/24 精确＋2 组夹逼（B07/B15）、③9/9，零差异。
 * 1368 修复 H1 后 B10·P2 已从 [KNOWN_KERNEL_GAPS] 迁移为常规对拍项（docs/M5样板-几何.md §3.3）。
 *
 * 深度容差 DEPTH_TOL=1e-6 cm（造表时钉死，不许事后放宽）。
 * 内核每次读数一律 `println` 成 READ|/GAP| 行：Gradle 把它收进 XML 的 system-out，读数可点验。
 */
@RunWith(Parameterized::class)
class M5CrossModuleSampleTest(
    private val id: String,
    private val case: JSONObject,
) {

    companion object {
        /** 碰撞深度阈（cm）：相交且 EPA 深度 > 此值才算「放不下」；相切（深度≈0）算放得下。 */
        private const val DEPTH_TOL = 1e-6

        /**
         * 闭式自身「恰在边界」的判据（相对精确，不是容差带）：|L − diag| ≤ BOUNDARY_REL × diag。
         * 命中即「恰相切」——闭式这一侧是物理边界的刀刃点，内核侧没有唯一分离方向（见 §3.3）。
         */
        private const val BOUNDARY_REL = 1e-12

        /**
         * 夹逼步长（cm）＝989 基准自身的分辨步长：B07（L=500）与 B08（L=500.001）之差。
         * 恰相切组改用「切点两侧各问一次」代替单点相等：两点都仍要求严格相等，不是放宽。
         */
        private const val SANDWICH_STEP = 1e-3

        /**
         * 已登记的内核差距（963 §6.3：只登记、不改基准、不迁就实现）。
         * 组号 → 谓词。断言写成「登记当前行为」：内核修好（谓词翻转）本条即红，
         * 提醒回来更新 docs/M5样板-几何.md §3.3 与本表；禁止为变绿而删表项。
         * 1368（H1 红线）修好 B10·P2（3e5 斜放杆漏检）后，按登记协议移出本表并更新 §3.3。
         */
        private val KNOWN_KERNEL_GAPS: Map<String, String> = emptyMap()

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> {
            val candidates = listOf(
                File("../docs/geometry/applied-gate-baseline-989.json"), // cwd = app/
                File("docs/geometry/applied-gate-baseline-989.json"),    // cwd = 仓根
            )
            val f = candidates.firstOrNull { it.isFile }
                ?: error("找不到 989 基准 JSON（试过：${candidates.joinToString { it.path }}）")
            val arr = JSONObject(f.readText(Charsets.UTF_8)).getJSONArray("cases")
            return (0 until arr.length()).map {
                arrayOf(arr.getJSONObject(it).getString("id"), arr.getJSONObject(it))
            }
        }
    }

    private fun num(o: JSONObject, key: String): Double? = if (o.isNull(key)) null else o.getDouble(key)

    /** 门框四盒（含角区）：门洞 x∈±W/2、y∈±H/2，墙厚 T，框深 BAR。 */
    private fun frame(h: Double, w: Double, t: Double): List<Box> {
        val bar = max(h, w)
        return listOf(
            Box(Vec3(w / 2 + bar / 2, 0.0, 0.0), Vec3(bar / 2, h / 2 + bar, t / 2)),
            Box(Vec3(-(w / 2 + bar / 2), 0.0, 0.0), Vec3(bar / 2, h / 2 + bar, t / 2)),
            Box(Vec3(0.0, h / 2 + bar / 2, 0.0), Vec3(w / 2, bar / 2, t / 2)),
            Box(Vec3(0.0, -(h / 2 + bar / 2), 0.0), Vec3(w / 2, bar / 2, t / 2)),
        )
    }

    /** 碰撞口径：GJK 相交 且 EPA 深度 > DEPTH_TOL 才算「放不下」；相切（深度≈0）算放得下。 */
    private fun collides(pole: Capsule, bar: Box): Boolean {
        val g = Gjk.distance(pole, bar)
        if (!g.intersecting) return false
        val e = Epa.penetration(pole, bar) ?: return false
        return e.depthCm > DEPTH_TOL
    }

    private fun fits(poleLen: Double, radius: Double, dir: Vec3, bars: List<Box>): Boolean {
        val half = poleLen / 2
        val pole = Capsule(dir * (-half), dir * half, radius)
        return bars.none { collides(pole, it) }
    }

    /** 诊断读数（逐盒 GJK/EPA 原始值）：钉进 READ| 行与断言消息，归因时不必再猜。 */
    private fun barReads(poleLen: Double, radius: Double, dir: Vec3, bars: List<Box>): String {
        val half = poleLen / 2
        val pole = Capsule(dir * (-half), dir * half, radius)
        return bars.mapIndexed { i, b ->
            val g = Gjk.distance(pole, b)
            val e = if (g.intersecting) Epa.penetration(pole, b) else null
            "bar$i[gjk=${g.status},int=${g.intersecting},d=${g.distanceCm}," +
                "epa=" + (e?.let { "${it.status}/${it.depthCm}/${it.normal}" } ?: "-") + "]"
        }.joinToString(" ")
    }

    private fun assertPred(which: String, closed: Boolean, kernel: Boolean, reads: () -> String) {
        if (kernel == closed) {
            assertEquals("$which 内核与闭式一致", closed, kernel)
        } else {
            assertEquals("$which 内核=$kernel 闭式=$closed 逐盒读数=${reads()}", closed, kernel)
        }
    }

    @Test
    fun `M5三向对拍_逐组`() {
        // ① 闭式路：判定器 vs 基准期望（verdict/code 精确相等，零容差）
        val gateObj = case.getJSONObject("gate")
        val poleObj = case.getJSONObject("pole")
        val spaceObj = case.getJSONObject("space")
        val h = num(gateObj, "h"); val w = num(gateObj, "w"); val t = num(gateObj, "t")
        val l = num(poleObj, "l"); val d = num(poleObj, "d")
        val clear = num(spaceObj, "outsideClearance")
        val turn = num(spaceObj, "turnRadius")
        val finding = AppliedJudge.check(
            Gate(h, w, t),
            Pole(l, d, poleObj.optBoolean("rigid")),
            Space(clear, turn),
        )
        val exp = case.getJSONObject("expect")
        assertEquals("$id verdict（闭式路）", exp.getString("verdict"), finding.verdict.name)
        assertEquals("$id code（闭式路）", exp.getString("code"), finding.code)

        // ② 数值路：内核谓词 vs 闭式谓词（几何非法组跳过——两侧都无从构造，①已核）
        if (h == null || w == null || t == null || l == null || d == null) return
        if (!h.isFinite() || !w.isFinite() || !t.isFinite() || !l.isFinite() || !d.isFinite()) return
        if (h <= 0.0 || w <= 0.0 || t <= 0.0 || l <= 0.0 || d < 0.0) return
        val bars = frame(h!!, w!!, t!!)
        val radius = d / 2
        val p1Kernel = fits(l, radius, Vec3.UNIT_Z, bars)
        val p1Closed = d <= minOf(h, w)
        assertPred("$id P1 截面包含（F2 D≤min(H,W)）", p1Closed, p1Kernel) {
            barReads(l, radius, Vec3.UNIT_Z, bars)
        }
        println("READ|$id|P1|closed=$p1Closed|kernel=$p1Kernel|${barReads(l, radius, Vec3.UNIT_Z, bars)}")

        val dx = w - d
        val dy = h - d
        if (dx <= 0.0 && dy <= 0.0) return
        val diag = hypot(dx, dy)
        val u = Vec3(dx, dy, 0.0).normalized()
        val p2Closed = l <= diag
        val onBoundary = abs(l - diag) <= BOUNDARY_REL * max(1.0, diag)
        val gapPredicate = KNOWN_KERNEL_GAPS[id]

        if (onBoundary) {
            // 恰相切（闭式自身边界）：EPA 在切点处没有唯一分离方向，单点深度是伪读数
            // （实证：D=0 时 depth 读到 12.0＝墙半厚 T/2；±1e-3 两侧读数正常）⇒ 改夹逼。
            val inner = fits(l - SANDWICH_STEP, radius, u, bars)
            val outer = fits(l + SANDWICH_STEP, radius, u, bars)
            println(
                "READ|$id|P2|onBoundary=true|closed=$p2Closed|sandwich L±$SANDWICH_STEP|" +
                    "inner=$inner|outer=$outer|${barReads(l, radius, u, bars)}",
            )
            assertTrue(
                "$id P2 恰相切（L=$l=diag，闭式自身边界）⇒ 夹逼内侧 L=${l - SANDWICH_STEP} 必须放得下；" +
                    "内侧=${inner} 逐盒读数=${barReads(l - SANDWICH_STEP, radius, u, bars)}",
                inner,
            )
            assertTrue(
                "$id P2 恰相切（L=$l=diag）⇒ 夹逼外侧 L=${l + SANDWICH_STEP} 必须放不下；" +
                    "外侧=${outer} 逐盒读数=${barReads(l + SANDWICH_STEP, radius, u, bars)}",
                !outer,
            )
        } else if (gapPredicate == "P2") {
            // 已登记漏检：闭式仍按基准判（基准不迁就实现），内核当前行为钉成断言。
            val p2Kernel = fits(l, radius, u, bars)
            println("READ|$id|P2|gap=true|closed=$p2Closed|kernel=$p2Kernel|${barReads(l, radius, u, bars)}")
            assertEquals(
                "$id P2 闭式仍按基准判（登记漏检不改基准；若这条红＝基准口径被动了）",
                false, p2Closed,
            )
            assertEquals(
                "$id P2 已登记内核漏检（984-1：尺度比 3e5 的混合尺度对把真实穿越读成 ~1e-4 cm 分离）；" +
                    "本条红＝内核已修好 ⇒ 更新 docs/M5样板-几何.md §3.3 与 KNOWN_KERNEL_GAPS。" +
                    "当前读数=${barReads(l, radius, u, bars)}",
                true, p2Kernel,
            )
        } else {
            val p2Kernel = fits(l, radius, u, bars)
            println("READ|$id|P2|closed=$p2Closed|kernel=$p2Kernel|${barReads(l, radius, u, bars)}")
            assertPred("$id P2 平面斜放（F4/F5 L≤√((H−D)²+(W−D)²)）", p2Closed, p2Kernel) {
                barReads(l, radius, u, bars)
            }

            // ③ 三态合成：内核谓词＋净空比较 推三态 == 判定器三态
            //    （INSUFFICIENT 组不比；恰相切组与登记漏检组的数值谓词不是单值可信，已在上两支处理）
            //    998 口径：斜放分支计入墙厚 F6（proj=√(L²−clear²) ≤ diag 且 T·proj/clear ≤ max(H−D,W−D)），
            //    AXIAL_CLEAR 前计入转向可行性 F7（turnRadius ≥ L/2）。
            if (finding.verdict != AppliedVerdict.INSUFFICIENT) {
                val tri = when {
                    !p1Kernel -> AppliedVerdict.CANNOT_PASS
                    clear != null && clear >= l!! -> {
                        if (turn != null && turn < l!! / 2.0) AppliedVerdict.CANNOT_PASS
                        else AppliedVerdict.CAN_PASS
                    }
                    else -> {
                        val c = clear ?: 0.0
                        val proj = if (c == 0.0) l!! else kotlin.math.sqrt(maxOf(0.0, l!! * l!! - c * c))
                        val fitsPlane = proj <= diag
                        val wallOk = t == 0.0 || (c > 0.0 && t!! * proj / c <= maxOf(dx, dy))
                        if (fitsPlane && wallOk) AppliedVerdict.CAN_PASS
                        else AppliedVerdict.CANNOT_PASS
                    }
                }
                assertEquals("$id 三态（数值路合成 vs 闭式路）", finding.verdict, tri)
            }
        }
    }
}
