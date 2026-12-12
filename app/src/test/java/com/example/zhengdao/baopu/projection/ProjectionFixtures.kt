// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百八十二批 · 投影单测夹具（纯核侧）。
//
// 核只吃 [ProjectionValues]：所以这里造的是「卡读出来的值」，不是卡本身。
// 分区顺序与几何从 docs/facts/body-zones.json 现读，区名从 anatomy-zones.json 现读——
// 测试里不抄表，表一改这里跟着走。
package com.example.zhengdao.baopu.projection

import java.io.File
import org.json.JSONObject

internal object ProjectionFixtures {

    fun repoRoot(): File = if (File("docs/facts/body-zones.json").isFile) File(".") else File("..")

    private val zoneJson: JSONObject by lazy { JSONObject(File(repoRoot(), "docs/facts/body-zones.json").readText()) }

    private val anatomyJson: JSONObject by lazy { JSONObject(File(repoRoot(), "docs/facts/anatomy-zones.json").readText()) }

    private val zoneNames: Map<String, String> by lazy {
        val arr = anatomyJson.getJSONArray("zones")
        (0 until arr.length()).associate { i ->
            val o = arr.getJSONObject(i)
            o.getString("zone_id") to o.getString("name")
        }
    }

    /** 13 区，顺序＝body-zones.json 的 zones 数组顺序（R1 的口径）。 */
    val zones: List<ProjectionZone> by lazy {
        val arr = zoneJson.getJSONArray("zones")
        (0 until arr.length()).map { i ->
            val id = arr.getJSONObject(i).getString("zone_id")
            ProjectionZone(id, zoneNames[id] ?: id)
        }
    }

    val genitalZones: List<ProjectionZoneGeom> by lazy {
        val arr = zoneJson.getJSONArray("zones")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val ax = o.getJSONArray("axial")
            ProjectionZoneGeom(
                id = o.getString("zone_id"),
                radiusFactor = o.getDouble("radius_factor"),
                axialFrom = ax.getDouble(0),
                axialTo = ax.getDouble(1),
                proxy = o.getString("proxy"),
            )
        }
    }

    fun curvatureMax(): Double = zoneJson.getJSONObject("domains").getJSONObject("curvature_deg_max").getDouble("value")

    /** 夹具色板：只用于测试，不是授权色值。 */
    fun colors(missing: Set<String> = emptySet()): Map<String, String> =
        zones.filterNot { it.id in missing }.associate { z ->
            z.id to (if (z.id == "glans") "#a86a5a" else "#c89a7a")
        }

    /** 一档：index 为 null ⇒ 卡里没填（画斜纹）。 */
    fun grade(key: String, cn: String, words: List<String>, index: Int?): ProjectionGrade =
        ProjectionGrade(key, cn, index?.let { words[it] }, index, words.size)

    private val FRAME = listOf("窄", "中", "宽")
    private val MUSCLE = listOf("无", "薄", "中", "厚")
    private val FAT = listOf("低", "中", "高")

    /**
     * 660 的输出样例（头高、肩峰、四截面、四肢半径、关节高度都是 cm）。
     * 这里用一组固定比例的样例值，只为了验「几何会不会随尺寸变」，不是 660 的公式。
     */
    fun shape(height: Double, waistCm: Double, shoulderCm: Double, thicknessRatio: Double = 0.62): ProjectionBodyShape {
        val head = height / 7.75
        val neckBase = height * 0.845
        val headBase = height * 0.872
        val top = height
        val shoulderY = height * 0.818
        val hipY = height * 0.53
        val pelvisTop = height * 0.56
        val shoulderJointX = shoulderCm / 2 * 0.86
        val hipJointX = waistCm * 0.56
        // 前后厚（cm）：约为同截面宽的一半多一点，随胖瘦（thicknessRatio）变。
        val thickness = waistCm * thicknessRatio
        val sections = listOf(
            ProjectionSection("pelvis", hipY, waistCm * 1.12, thickness * 1.05),
            ProjectionSection("waist", height * 0.62, waistCm, thickness),
            ProjectionSection("chest_lower", height * 0.70, waistCm * 1.14, thickness * 1.06),
            ProjectionSection("chest_upper", height * 0.77, shoulderCm * 0.80, thickness * 1.10),
        )
        val thigh = height * 0.245
        val calf = height * 0.246
        val upperArm = height * 0.186
        val forearm = height * 0.156
        val hand = height * 0.108
        return ProjectionBodyShape(
            heightCm = height,
            headCm = head,
            headBody = height / head,
            topY = top,
            headBaseY = headBase,
            neckBaseY = neckBase,
            shoulderY = shoulderY,
            shoulderJointX = shoulderJointX,
            shoulderWidthCm = shoulderCm,
            pelvisTopY = pelvisTop,
            hipY = hipY,
            hipJointX = hipJointX,
            sections = sections,
            radii = mapOf(
                "head" to head * 0.40,
                "neck" to head * 0.26,
                "upper_arm" to waistCm * 0.10,
                "forearm" to waistCm * 0.082,
                "hand" to waistCm * 0.055,
                "thigh" to waistCm * 0.22,
                "calf" to waistCm * 0.16,
                "foot" to waistCm * 0.075,
            ),
            segments = mapOf(
                "head" to head,
                "neck" to height * 0.03,
                "upper_arm" to upperArm,
                "forearm" to forearm,
                "hand" to hand,
                "thigh" to thigh,
                "calf" to calf,
                "foot" to height * 0.152,
            ),
            waistWidthCm = waistCm,
        )
    }

    /** 瘦高／矮胖／壮实：三个 660 样例，只为验「高矮胖瘦看得出」。 */
    fun thin(): ProjectionBodyShape = shape(188.0, 24.0, 40.0, 0.50)

    fun fat(): ProjectionBodyShape = shape(162.0, 36.0, 48.0, 0.86)

    fun muscular(): ProjectionBodyShape = shape(178.0, 28.0, 48.0, 0.62)

    fun values(
        roleId: String = "lin",
        name: String = "林某",
        revision: Int = 3,
        body: ProjectionBodyShape? = shape(175.0, 28.0, 44.0),
        bodyMissing: List<String> = emptyList(),
        zoneHex: Map<String, String> = colors(),
        frame: Int? = 1,
        muscle: Int? = 2,
        fat: Int? = 1,
        face: List<Pair<String, String>> = listOf(
            "脸型" to "长方", "眉" to "平直", "眼" to "细长", "鼻" to "直", "口" to "薄", "瞳" to "深褐",
        ),
        genital: Boolean = true,
        hair: Boolean = true,
        minor: Boolean = false,
        slot: ProjectionSlot = ProjectionSlot.XUANLAN,
        portrait: ProjectionImage? = null,
        userImage: ProjectionImage? = null,
        stamp: ProjectionStamp? = null,
    ): ProjectionValues {
        val axes = listOf(
            grade("frame", "骨架", FRAME, frame),
            grade("muscle", "肌肉", MUSCLE, muscle),
            grade("fat", "体脂", FAT, fat),
        )
        val gen = if (genital) {
            listOf(
                grade("length", "长", listOf("短", "偏短", "中", "偏长", "长"), 2),
                grade("girth", "粗", listOf("细", "偏细", "中", "偏粗", "粗"), 2),
                grade("curve", "弯", listOf("直", "微弯", "中弯", "强弯"), 1),
                grade("glans", "头型", listOf("平", "中", "尖"), 1),
                grade("skin", "皮量", listOf("紧", "偏紧", "适中", "富余"), 2),
                grade("puberty", "发育", listOf("未熟", "初熟", "成熟", "盛"), 1),
                grade("phase", "时相", listOf("疲", "半", "举"), 1),
            )
        } else {
            emptyList()
        }
        return ProjectionValues(
            roleId = roleId,
            name = name,
            revision = revision,
            zones = zones,
            zoneHex = zoneHex,
            axes = axes,
            body = body,
            bodyMissing = bodyMissing,
            face = face,
            genital = gen,
            hair = if (hair) ProjectionHair("卷", "中", "清晰", 40, 7, false) else ProjectionHair(null, null, null),
            genitalZones = genitalZones,
            curvatureMaxDeg = curvatureMax(),
            minor = minor,
            slot = slot,
            portrait = portrait,
            userImage = userImage,
            stamp = stamp,
        )
    }

    fun doc(v: ProjectionValues = values()): ProjectionDoc = ProjectionPage.render(v)

    /** 取页面里某一段（含头不含尾）；没有就给空串。 */
    fun slice(html: String, start: String, end: String): String {
        val i = html.indexOf(start)
        if (i < 0) return ""
        val j = html.indexOf(end, i + start.length)
        return if (j < 0) html.substring(i) else html.substring(i, j + end.length)
    }

    fun countOf(html: String, needle: String): Int {
        var n = 0
        var i = html.indexOf(needle)
        while (i >= 0) {
            n++
            i = html.indexOf(needle, i + needle.length)
        }
        return n
    }
}
