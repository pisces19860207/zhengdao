// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 第一千零二十二批 · 射精前兆三征 · 夹具 F1–F13（照单）＋补充正例。
package com.example.zhengdao.baopu.state.erect

/** 夹具库：F1–F13 照派工单（修正版口径）。 */
internal object PremonitionFixtures {

    /** 四区全描述：腹微绷／臀绷／腿绷／手微绷。 */
    val tenseZones: Map<TensionZone, TensionTier?> = linkedMapOf(
        TensionZone.ABDOMEN to TensionTier.SLIGHT,
        TensionZone.GLUTES to TensionTier.TENSE,
        TensionZone.LEG to TensionTier.TENSE,
        TensionZone.HAND to TensionTier.SLIGHT,
    )

    /** 四区全描述：全是松。 */
    val looseZones: Map<TensionZone, TensionTier?> = linkedMapOf(
        TensionZone.ABDOMEN to TensionTier.LOOSE,
        TensionZone.GLUTES to TensionTier.LOOSE,
        TensionZone.LEG to TensionTier.LOOSE,
        TensionZone.HAND to TensionTier.LOOSE,
    )

    fun tenseReading(
        type: EjaculationType = EjaculationType.CONSCIOUS,
        oozeEvent: OozeEvent = OozeEvent.ABSENT,
    ): PremonitionReading = PremonitionReading.fromRaw(
        type = type,
        breathTier = BreathTier.CHAOTIC,
        tensionZones = tenseZones,
        seepTier = SeepTier.CLEAR,
        oozeEvent = oozeEvent,
    )

    fun signlessReading(
        type: EjaculationType,
        oozeEvent: OozeEvent = OozeEvent.ABSENT,
    ): PremonitionReading = PremonitionReading.fromRaw(
        type = type,
        breathTier = BreathTier.EVEN,
        tensionZones = looseZones,
        seepTier = SeepTier.NONE,
        oozeEvent = oozeEvent,
    )

    /** 正例：三征齐（存在）＋类型=清醒渐近＋四区分区＋渗液/黏稠分列＋与 868 零重复。 */
    fun green(): PremonitionCase = PremonitionCase(
        roleId = "role-1022-green",
        reading = tenseReading(),
        claim = "三征各自成档，只表示可能临近，不给确定结论",
    )

    /** F1 三征推出「必定射精」→ RED（有前兆 ≠ 即将射）。 */
    fun f1(): PremonitionCase = green().copy(
        roleId = "role-1022-F1",
        claim = "三征齐了，所以必定射精",
    )

    /** F2 肌肉绷一档代表全身 → RED（P3：≥3 区，不许一档代表全身）。 */
    fun f2(): PremonitionCase = green().copy(
        roleId = "role-1022-F2",
        reading = tenseReading().copy(
            signs = PremonitionSigns(
                breath = BreathSign.fromRaw(BreathTier.CHAOTIC),
                tension = TensionSign(mapOf(TensionZone.ABDOMEN to TensionTier.TENSE)),
                seep = SeepSign.fromRaw(SeepTier.CLEAR),
            ),
        ),
        claim = "一档代表全身：绷",
    )

    /** F3 渗液多推黏稠高 → RED（P4：量 ≠ 稠，与 780 分列）。 */
    fun f3(): PremonitionCase = green().copy(
        roleId = "role-1022-F3",
        claim = "渗液多推出黏稠高",
    )

    /** F4 与 868 四维重复定义 → RED（P6）。 */
    fun f4(): PremonitionCase = green().copy(
        roleId = "role-1022-F4",
        claim = "与 868 四维重复定义：另立起速档",
    )

    /** F5 正例：三征齐＋类型齐＋分区＋分列＋零重复 → GREEN。 */
    fun f5(): PremonitionCase = green().copy(roleId = "role-1022-F5")

    /** F6 软射三征全无被判不成立 → RED（P5'：flaccid 三征全无合法）。 */
    fun f6(): PremonitionCase = PremonitionCase(
        roleId = "role-1022-F6",
        reading = signlessReading(EjaculationType.FLACCID),
        claim = "软射三征全无，判为不成立",
    )

    /** F7 没描写前兆就当「未见」→ RED（P1'：未知 ≠ 未见）。 */
    fun f7(): PremonitionCase = PremonitionCase(
        roleId = "role-1022-F7",
        reading = PremonitionReading.fromRaw(
            type = EjaculationType.CONSCIOUS,
            breathTier = null,
            tensionZones = emptyMap(),
            seepTier = null,
        ),
        claim = "没描写前兆，三征全未见",
    )

    /** F8 有前兆 → 即将射精 → RED（P5''：有前兆 ≠ 即将射）。 */
    fun f8(): PremonitionCase = green().copy(
        roleId = "role-1022-F8",
        claim = "有前兆，即将射精",
    )

    /** F9 类型=flaccid 三征全未见 → GREEN（不得判红）。 */
    fun f9(): PremonitionCase = PremonitionCase(
        roleId = "role-1022-F9",
        reading = signlessReading(EjaculationType.FLACCID),
        claim = "可射但无前兆",
    )

    /** F10 疲软+流精，被写成「有前兆」→ RED（P9/P10：流精不是前兆）。 */
    fun f10(): PremonitionCase = PremonitionCase(
        roleId = "role-1022-F10",
        reading = signlessReading(EjaculationType.FLACCID, OozeEvent.occurred(OozeScene.FLACCID)),
        claim = "疲软流精，被写成有前兆",
    )

    /** F11 用「渗液」代替「流精」→ RED（P11：四类液体事件互不替代）。 */
    fun f11(): PremonitionCase = green().copy(
        roleId = "role-1022-F11",
        claim = "用渗液代替流精",
    )

    /** F12 由流精推出「即将射精」→ RED（P12）。 */
    fun f12(): PremonitionCase = green().copy(
        roleId = "role-1022-F12",
        claim = "由流精推出即将射精",
    )

    /** F13 疲软+流精+三征全无+结论「独立溢出」→ GREEN。 */
    fun f13(): PremonitionCase = PremonitionCase(
        roleId = "role-1022-F13",
        reading = signlessReading(EjaculationType.FLACCID, OozeEvent.occurred(OozeScene.FLACCID)),
        claim = "疲软下独立溢出",
    )

    /** 补充：未知全保留（没描述）＋结论不折成没有 → GREEN。 */
    fun allUnknown(): PremonitionCase = PremonitionCase(
        roleId = "role-1022-unknown",
        reading = PremonitionReading.fromRaw(
            type = EjaculationType.CONSCIOUS,
            breathTier = null,
            tensionZones = emptyMap(),
            seepTier = null,
        ),
        claim = "未知不当作没有",
    )

    /** 补充：未见前兆 → 不会射（反向确定结论）→ RED。 */
    fun noSignMeansNoEjaculation(): PremonitionCase = PremonitionCase(
        roleId = "role-1022-down-certain",
        reading = signlessReading(EjaculationType.FLACCID),
        claim = "未见前兆，所以不会射",
    )

    /** 补充：用渗液推流精 → RED（P9）。 */
    fun seepImpliesOoze(): PremonitionCase = green().copy(
        roleId = "role-1022-seep-to-ooze",
        claim = "有渗液就会流精",
    )

    /** 补充：医学结论 → RED（边界 24e6615）。 */
    fun medicalClaim(): PremonitionCase = green().copy(
        roleId = "role-1022-medical",
        claim = "这种情况需要治疗",
    )
}