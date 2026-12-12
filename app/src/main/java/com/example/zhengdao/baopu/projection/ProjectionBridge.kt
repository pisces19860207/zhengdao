// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百八十二批 · 桥：卡（1207）＋骨架（660）→ 值（[ProjectionValues]）。
//
// 全包只有这一个文件认识 App 的类型；它只做「读值＋搬 cm」，不画、不判、不写。
// 只读：`SheetClass.values` / `zoneColors` / `meta` 与 BodyFrame 的只读快照。
// 没有写入口，也不 import 任何 IO／网络（R13／R14 由源码门核）。
package com.example.zhengdao.baopu.projection

import com.example.zhengdao.baopu.state.cardgen.AXIS_WORDS
import com.example.zhengdao.baopu.state.cardgen.Axis
import com.example.zhengdao.baopu.state.cardsheet.CharacterSheet
import com.example.zhengdao.baopu.state.cardsheet.SheetGroup
import com.example.zhengdao.baopu.state.form.BodyFrame
import com.example.zhengdao.baopu.state.form.HumanBodySpec
import com.example.zhengdao.baopu.state.form.Override
import com.example.zhengdao.baopu.state.form.Proportions

internal object ProjectionBridge {

    /** 三轴的键与中文名（顺序固定：骨架→肌肉→体脂）。 */
    private val AXES = listOf(
        Triple(Axis.FRAME, "frame", "骨架"),
        Triple(Axis.MUSCLE, "muscle", "肌肉"),
        Triple(Axis.FAT, "fat", "体脂"),
    )

    /** 七轴：key 与 body-zones／1207 的字段一一对应，中文名只在这里出现一次。 */
    private val GENITAL_AXES = listOf(
        "length" to "长",
        "girth" to "粗",
        "curve" to "弯",
        "glans" to "头型",
        "skin" to "皮量",
        "puberty" to "发育",
        "phase" to "时相",
    )

    /** 七轴档名→档序：表全部取既有枚举，本文件不写死档名。 */
    private fun genitalGrade(sheet: CharacterSheet, key: String, cn: String): ProjectionGrade {
        val word = first(sheet, SheetGroup.GENITAL, key)
        val table: List<Pair<String, Int>> = when (key) {
            "length" -> com.example.zhengdao.baopu.state.bodyparts.LengthTier.entries.map { it.label to it.level - 1 }
            "girth" -> com.example.zhengdao.baopu.state.bodyparts.Girth.entries.map { it.label to it.level - 1 }
            "curve" -> com.example.zhengdao.baopu.state.bodyparts.CurveTier.entries.map { it.label to it.level - 1 }
            "glans" -> com.example.zhengdao.baopu.state.bodyparts.GlansShapeTier.entries.map { it.label to it.level - 1 }
            "skin" -> com.example.zhengdao.baopu.state.bodyparts.SkinTier.entries.map { it.label to it.level - 1 }
            "puberty" -> com.example.zhengdao.baopu.state.bodyparts.PubertyTier.entries.map { it.label to it.order - 1 }
            else -> com.example.zhengdao.baopu.state.bodyparts.PhaseTier.entries.map { it.label to it.level - 1 }
        }
        val hit = word?.let { w -> table.firstOrNull { it.first == w } }
        return ProjectionGrade(
            key = key,
            cn = cn,
            word = if (hit == null) null else word,
            level = hit?.second,
            steps = table.size,
        )
    }

    private fun axisGrade(sheet: CharacterSheet, axis: Axis, key: String, cn: String): ProjectionGrade {
        val words = AXIS_WORDS.getValue(axis)
        val word = first(sheet, SheetGroup.BODY_CLOSURE, axis.fieldId)
        val level = word?.let { words.indexOf(it) }?.takeIf { it >= 0 }
        return ProjectionGrade(key, cn, if (level == null) null else word, level, words.size)
    }

    /** 面部六格：脸型／眉／眼／鼻／口／瞳。缺就写 `—`，不留空。 */
    private fun faceRows(sheet: CharacterSheet): List<Pair<String, String>> = listOf(
        "脸型" to "faceShape",
        "眉" to "brows",
        "眼" to "eyes",
        "鼻" to "nose",
        "口" to "lips",
        "瞳" to "pupil",
    ).map { (cn, field) ->
        cn to (all(sheet, SheetGroup.FACE_HEAD, field).joinToString("、").ifEmpty { "—" })
    }

    /** 体毛三档 → 图案参数（角度＝形状档序、线距＝疏密档序、边界虚实＝是否最锐档）。 */
    private fun hair(sheet: CharacterSheet): ProjectionHair {
        val shape = first(sheet, SheetGroup.BODY_HAIR, "shape")
        val density = first(sheet, SheetGroup.BODY_HAIR, "distribution")
        val edge = first(sheet, SheetGroup.BODY_HAIR, "edge")
        val shapes = com.example.zhengdao.baopu.state.pubichair.HairShape.entries.map { it.label }
        val densities = com.example.zhengdao.baopu.state.pubichair.DensityGrade.entries.map { it.label }
        val edges = com.example.zhengdao.baopu.state.pubichair.EdgeGrade.entries.map { it.label }
        val angle = listOf(0, 20, 40, 60, 80).getOrElse(shapes.indexOf(shape)) { 40 }
        val gap = listOf(11, 7, 4).getOrElse(densities.indexOf(density)) { 7 }
        val dashed = edge != null && edges.isNotEmpty() && edge != edges.first()
        return ProjectionHair(shape, density, edge, angle, gap, dashed)
    }

    /**
     * 用 660 现算骨架。三件数（身高／体重／体脂率）缺一，或 660 拒收（超可行域），
     * 就返回 null 并列出缺项——调用方画「缺」，不拿平均值补。
     */
    private fun body(sheet: CharacterSheet, props: Proportions): Pair<ProjectionBodyShape?, List<String>> {
        val h = number(sheet, "heightCm")
        val w = number(sheet, "weightKg")
        val fat = number(sheet, "bodyFatPct")
        val missing = mutableListOf<String>()
        if (h == null) missing.add("身高")
        if (w == null) missing.add("体重")
        if (fat == null) missing.add("体脂率")
        if (missing.isNotEmpty()) return null to missing
        val muscle = axisGrade(sheet, Axis.MUSCLE, "muscle", "肌肉")
        val spec = HumanBodySpec(
            heightCm = h!!,
            weightKg = w!!,
            bodyFatPct = fat!!,
            muscleGrade = muscle.level?.plus(1),
            shoulderRatio = shoulder(sheet, props),
        )
        val frame = runCatching { BodyFrame(spec, props) }.getOrNull() ?: return null to emptyList()
        val shape = ProjectionBodyShape(
            heightCm = frame.spec.heightCm,
            headCm = frame.cm("head"),
            headBody = frame.ratios.headBody.value,
            topY = frame.layout.topY,
            headBaseY = frame.layout.headBaseY,
            neckBaseY = frame.layout.neckBaseY,
            shoulderY = frame.layout.shoulderY,
            shoulderJointX = frame.layout.shoulderJointX,
            shoulderWidthCm = frame.ratios.shoulder.value * frame.spec.heightCm,
            pelvisTopY = frame.layout.pelvisTopY,
            hipY = frame.layout.hipY,
            hipJointX = frame.layout.hipJointX,
            sections = frame.sections.map {
                ProjectionSection(it.id, it.yCm, it.widthCm.value, it.thicknessCm.value)
            },
            radii = frame.radii.mapValues { it.value.value },
            segments = listOf("head", "neck", "upper_arm", "forearm", "hand", "thigh", "calf", "foot")
                .associateWith { frame.cm(it) },
            waistWidthCm = frame.sections.firstOrNull { it.id == "waist" }?.widthCm?.value ?: 0.0,
        )
        return shape to emptyList()
    }

    /** 卡里的肩宽比优先；没有就按骨架三档落 995 肩峰宽区间的端点。 */
    private fun shoulder(sheet: CharacterSheet, props: Proportions): Override? {
        val asOf = sheet.meta.asOf?.takeIf { it.isNotBlank() } ?: PROJECTION_AS_OF
        number(sheet, "shoulderRatio")?.let { return Override(it, "角色卡 body.shoulderRatio", asOf) }
        val level = axisGrade(sheet, Axis.FRAME, "frame", "骨架").level ?: return null
        val band = props.ratio("shoulder_biacromial")
        val v = when (level) {
            0 -> band.low
            1 -> band.default
            2 -> band.high
            else -> return null
        }
        return Override(v, "角色卡 bodyClosure.frame→995 肩峰宽区间端点", asOf)
    }

    fun values(
        sheet: CharacterSheet,
        name: String,
        zones: List<ProjectionZone>,
        props: Proportions,
        genitalZones: List<ProjectionZoneGeom>,
        curvatureMaxDeg: Double,
        stamp: ProjectionStamp? = null,
        minor: Boolean = false,
        slot: ProjectionSlot = ProjectionSlot.XUANLAN,
        portrait: ProjectionImage? = null,
        userImage: ProjectionImage? = null,
        asOf: String = PROJECTION_AS_OF,
    ): ProjectionValues {
        val (shape, missing) = body(sheet, props)
        return ProjectionValues(
            roleId = sheet.roleId,
            name = name,
            revision = sheet.meta.revision,
            zones = zones,
            zoneHex = zones.mapNotNull { z -> sheet.of(SheetGroup.SKIN_SURFACE).zoneColor(z.id)?.hex?.let { z.id to it } }.toMap(),
            axes = AXES.map { (axis, key, cn) -> axisGrade(sheet, axis, key, cn) },
            body = shape,
            bodyMissing = missing,
            face = faceRows(sheet),
            genital = GENITAL_AXES.map { (key, cn) -> genitalGrade(sheet, key, cn) },
            hair = hair(sheet),
            genitalZones = genitalZones,
            curvatureMaxDeg = curvatureMaxDeg,
            minor = minor,
            slot = slot,
            portrait = portrait,
            userImage = userImage,
            stamp = stamp,
            asOf = asOf,
        )
    }

    private fun first(sheet: CharacterSheet, group: SheetGroup, field: String): String? =
        sheet.of(group).of(field).firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    private fun all(sheet: CharacterSheet, group: SheetGroup, field: String): List<String> =
        sheet.of(group).of(field).map { it.trim() }.filter { it.isNotEmpty() }

    private fun number(sheet: CharacterSheet, field: String): Double? =
        first(sheet, SheetGroup.BODY, field)?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
}
