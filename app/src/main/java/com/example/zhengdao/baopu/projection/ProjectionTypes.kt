// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百八十二批 · 角色卡视觉投影（阶段一～四）：类型与口径。
//
// 一句话原则：数值是唯一真源（角色卡 1207）；图是它的投影。
//   · 图不回写卡、不改档、不参与判据（本包零写 API，R13 读盘核）；
//   · 缺数据就画「缺」（斜纹／虚线／—），绝不画默认值；
//   · 任何图里都不许出现具体五官；
//   · 不调生图 AI（本包零网络、零绘图服务依赖，R14 读盘核）。
//
// 分层（2026-12-11 收敛）：
//   · 本文件起是**纯核**：不认识 CharacterSheet、不认识 BodyFrame，只吃 [ProjectionValues]。
//     这样它能脱离 App 编译（本机并发构建把 Gradle 挤爆时的退路），也逼着「图只吃值」不变味。
//   · 卡→值 的翻译只有一处：[ProjectionBridge]（app 侧，唯一 import 1207／660 的文件）。
//
// 本包只产**静态 HTML＋内联 SVG**：这正是玄览「本地预览」页签能直接显示的东西
// （PreviewTool 只喂 HTML 文本、断网、不跑脚本），因此展示位天然落在玄览，不在律令。
//
// 顶层声明全 internal ⇒ 公开面零变化（硬规七，978／1207 先例）。
package com.example.zhengdao.baopu.projection

/** 本批唯一来源口径。 */
internal const val PROJECTION_SOURCE: String = "派工单-第一千二百八十二批-角色卡视觉投影"

/** 口径成形日。 */
internal const val PROJECTION_AS_OF: String = "2026-12-11"

/** 渲染器版本：样式或几何规则一改就抬，旧图据此判过期。 */
internal const val RENDERER_VERSION: String = "proj-1"

/**
 * 展示位。只收玄览（期望者），拒收律令（规矩者）。
 * 律令是设置页，放卡的外观投影等于把「看图」混进「改设置」。
 */
internal enum class ProjectionSlot(val key: String, val cn: String) {
    XUANLAN("xuanlan", "玄览"),
    LULING("luling", "律令"),
    ;

    val accepted: Boolean get() = this == XUANLAN
}

/** 图源：立绘优先，其次用户自己放的图，两者都没有才程序化绘制。 */
internal enum class ProjectionOrigin(val key: String, val cn: String) {
    PORTRAIT("portrait", "已有立绘"),
    USER_IMAGE("user", "用户自己放的图"),
    DRAWN("drawn", "程序化绘制"),
}

/** 一张图源。rel 是相对工作区根的路径；source 记谁给的（597／1103／1105／user）。 */
internal data class ProjectionImage(val rel: String, val source: String) {
    init {
        require(rel.isNotBlank()) { "图源路径不许空" }
        require(source.isNotBlank()) { "图源缺 source（分不清是立绘还是用户图）" }
    }

    val isUser: Boolean get() = source == "user"
}

/**
 * 图带四元组（R11）：cardRevision／rendererVersion／asOf／hash。
 * hash 只覆盖输入（不是图片字节），用于「同一张卡同一版渲染器 ⇒ 同一张图」的自证。
 */
internal data class ProjectionStamp(
    val cardRevision: Int,
    val rendererVersion: String,
    val asOf: String,
    val hash: String,
) {
    init {
        require(cardRevision >= 0) { "cardRevision 不许为负" }
        require(rendererVersion.isNotBlank()) { "缺 rendererVersion" }
        require(asOf.isNotBlank()) { "缺 asOf" }
        require(hash.length == 64 && hash.all { it in "0123456789abcdef" }) { "hash 须为 64 位小写十六进制" }
    }

    fun quad(): String =
        "cardRevision=$cardRevision · rendererVersion=$rendererVersion · asOf=$asOf · hash=$hash"
}

/** 图与卡的相对状态：卡 revision 变了 ⇒ 旧图过期（R12）。 */
internal enum class StampState(val key: String) {
    CURRENT("current"),
    STALE("stale"),
    ;

    companion object {
        /** 没有图（首画）不算过期；有图且 revision 不等才算。 */
        fun of(stamp: ProjectionStamp?, cardRevision: Int): StampState =
            if (stamp == null || stamp.cardRevision == cardRevision) CURRENT else STALE
    }
}

/** 一个分区的展示口径：id 与中文名都从 669 词表来，本包不抄第二份名字表。 */
internal data class ProjectionZone(val id: String, val name: String) {
    init {
        require(id.isNotBlank() && name.isNotBlank()) { "分区 id／名不许空" }
    }
}

/** body-zones.json 里一区的几何口径（轴向区间＋半径系数），只搬运，不解释。 */
internal data class ProjectionZoneGeom(
    val id: String,
    val radiusFactor: Double,
    val axialFrom: Double,
    val axialTo: Double,
    val proxy: String,
) {
    init {
        require(id.isNotBlank()) { "区 id 不许空" }
        require(radiusFactor > 0.0 && radiusFactor.isFinite()) { "$id 半径系数须为正有限数" }
        require(axialFrom <= axialTo) { "$id 轴向区间倒置" }
    }
}

/**
 * 一档读数。word 为 null ⇒ 卡里没填；level 为 null ⇒ 档名不在既有词表（同样按缺画）。
 * steps 是该轴的档数，用来把档序画成「x/y 档」，不改写档名。
 */
internal data class ProjectionGrade(
    val key: String,
    val cn: String,
    val word: String?,
    val level: Int?,
    val steps: Int,
) {
    init {
        require(key.isNotBlank() && cn.isNotBlank()) { "轴要有 key 与中文名" }
        require(steps >= 0) { "档数不许为负" }
    }

    val missing: Boolean get() = word == null || level == null || steps <= 0
}

/**
 * 体毛三档：只驱动斜纹的角度／线距／边界虚实。
 * 档名→图案参数 由桥按既有枚举算好（本包不认识档名词表）。
 */
internal data class ProjectionHair(
    val shape: String?,
    val density: String?,
    val edge: String?,
    val angleDeg: Int = 40,
    val gapPx: Int = 7,
    val dashedBoundary: Boolean = false,
) {
    val missing: Boolean get() = shape == null || density == null || edge == null
}

/** 660 现算出来的骨架，用 cm 搬过来（本包只做 cm→px，不上手算骨架）。 */
internal data class ProjectionSection(
    val id: String,
    val yCm: Double,
    val widthCm: Double,
    val thicknessCm: Double,
)

internal data class ProjectionBodyShape(
    val heightCm: Double,
    val headCm: Double,
    val headBody: Double,
    val topY: Double,
    val headBaseY: Double,
    val neckBaseY: Double,
    val shoulderY: Double,
    val shoulderJointX: Double,
    val shoulderWidthCm: Double,
    val pelvisTopY: Double,
    val hipY: Double,
    val hipJointX: Double,
    val sections: List<ProjectionSection>,
    val radii: Map<String, Double>,
    val segments: Map<String, Double>,
    val waistWidthCm: Double,
) {
    fun cm(id: String): Double = segments[id] ?: 0.0

    fun radius(id: String): Double = radii[id] ?: 0.0
}

/**
 * 投影输入：**卡读出来的值**，不是卡本身。
 * 本包不碰文件、不碰时钟、不碰网络；卡→值 的翻译只在 [ProjectionBridge]。
 */
internal data class ProjectionValues(
    val roleId: String,
    val name: String,
    val revision: Int,
    val zones: List<ProjectionZone>,
    val zoneHex: Map<String, String>,
    val axes: List<ProjectionGrade>,
    val body: ProjectionBodyShape?,
    val bodyMissing: List<String>,
    val face: List<Pair<String, String>>,
    val genital: List<ProjectionGrade>,
    val hair: ProjectionHair,
    val genitalZones: List<ProjectionZoneGeom>,
    val curvatureMaxDeg: Double,
    val minor: Boolean = false,
    val slot: ProjectionSlot = ProjectionSlot.XUANLAN,
    val portrait: ProjectionImage? = null,
    val userImage: ProjectionImage? = null,
    val stamp: ProjectionStamp? = null,
    val asOf: String = PROJECTION_AS_OF,
) {
    init {
        require(roleId.isNotBlank()) { "缺 roleId" }
        require(name.isNotBlank()) { "缺姓名" }
        require(zones.isNotEmpty()) { "分区表为空：不许拿空表画色卡" }
        require(curvatureMaxDeg > 0.0 && curvatureMaxDeg.isFinite()) { "曲率上界须为正有限数" }
        require(axes.map { it.key } == listOf("frame", "muscle", "fat")) { "三轴固定为 骨架／肌肉／体脂" }
    }

    /** 图源优先级：立绘 → 用户图 → 程序化（R10）。 */
    val origin: ProjectionOrigin
        get() = when {
            portrait != null -> ProjectionOrigin.PORTRAIT
            userImage != null -> ProjectionOrigin.USER_IMAGE
            else -> ProjectionOrigin.DRAWN
        }

    val originImage: ProjectionImage?
        get() = portrait ?: userImage

    fun hexOf(zoneId: String): String? = zoneHex[zoneId]?.takeIf { it.isNotBlank() }
}

/** 一条投影判据结论（只报红；投影没有「须核」这种灰档）。 */
internal data class ProjectionFinding(val code: String, val why: String) {
    init {
        require(code.isNotBlank() && why.isNotBlank()) { "结论须带 code 与理由" }
    }

    fun line(): String = "[红] $code：$why"
}

/** 一页投影：HTML 文本＋四元组＋图源＋自检结论。 */
internal data class ProjectionDoc(
    val html: String,
    val stamp: ProjectionStamp,
    val origin: ProjectionOrigin,
    val findings: List<ProjectionFinding>,
) {
    val ok: Boolean get() = findings.isEmpty()
}

/** 输入指纹：同值同渲染器 ⇒ 同一串；卡改一个字就变。 */
internal object ProjectionHash {

    fun of(v: ProjectionValues): String {
        val sb = StringBuilder()
        sb.append(PROJECTION_SOURCE).append('|').append(v.roleId).append('|')
        sb.append(RENDERER_VERSION).append('|').append(v.revision).append('|')
        for (z in v.zones) sb.append(z.id).append('=').append(z.name).append(',').append(v.zoneHex[z.id] ?: "—").append(';')
        for (a in v.axes) sb.append(a.key).append(':').append(a.word ?: "—").append(';')
        for (f in v.face) sb.append(f.first).append(':').append(f.second).append(';')
        for (g in v.genital) sb.append(g.key).append(':').append(g.word ?: "—").append(';')
        sb.append(v.hair.shape ?: "—").append('/').append(v.hair.density ?: "—").append('/').append(v.hair.edge ?: "—").append(';')
        v.body?.let {
            sb.append("h=").append(it.heightCm).append(",hb=").append(it.headBody)
                .append(",w=").append(it.waistWidthCm).append(';')
        }
        sb.append(v.minor).append('|').append(v.origin.key).append('|')
        sb.append(v.portrait?.rel ?: "").append('|').append(v.userImage?.rel ?: "")
        return sha256(sb.toString())
    }

    private fun sha256(text: String): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        val bytes = md.digest(text.toByteArray(Charsets.UTF_8))
        val out = StringBuilder(64)
        for (b in bytes) {
            val x = b.toInt() and 0xFF
            out.append("0123456789abcdef"[x ushr 4]).append("0123456789abcdef"[x and 0x0F])
        }
        return out.toString()
    }
}
