// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零四十二批 · 形轨.外观统一读数：类型层（本包零判定权，只做读数聚合）。
// 980 §五⑤：形态（815 → baopu/state/form）／外观卡（850 基于 817 → baopu/state/casting）／
// 立绘（597 → baopu/portrait）三源分立，缺统一读数。
//
// 本包**只聚合、不合并**：三源各自的类仍留在原包、仍是唯一实现处（判据 R3 的机器钉法在
// AppearanceSourceAssertTest）。本包做三件事：把三源已经算好的值收进一张字段表、逐字段做
// 口径互校、缺源如实记账。
//
// 与 597 的 `.appearance.jsonl` 分工（不是同一件事，别混）：
//   597 的账：草稿 / 落账 / 进卡（会在人批后写酒馆角色卡的 extensions.appearance）；
//   本包：**只读**读数——不写盘、不改卡、不留草稿、不产生任何默认值。
//
// 三态出口是类型而不是字符串：Present（有读数）／Absent（缺源，必带理由）／字段级 CONFLICT
// 与 UNVERIFIED（见 [FieldStatus]）。缺源一律 absent(reason)，绝不返回空默认。
package com.example.zhengdao.baopu.state.appearance

/**
 * 三源。顺序即「同粗细时的裁决次序」（FORM → CASTING → PORTRAIT），也是 `line()` 的输出次序。
 *
 * [granularity] 是「该源记录有多细」的序数，**只在两源一致、需要挑一个出来时**用到
 * （判据 R2 的「取记录最细的那源」）：
 *   3＝带 source＋asOf 的数值（可回查到人/表，如 815 的 [Sourced]）；
 *   2＝图上量出来的近似值（597 自述"近似是写明的近似"，量化步长＝采样步长）；
 *   1＝封闭档名（只有相对位置，没有绝对值，817 的卡字段全是这一档）。
 */
internal enum class AppearanceSource(val cn: String, val path: String, val granularity: Int) {
    FORM("形态", "baopu/state/form", 3),
    CASTING("外观卡", "baopu/state/casting", 1),
    PORTRAIT("立绘", "baopu/portrait", 2),
}

/** 值的形状。判红/判一致都按它选尺子，不按字段名猜。 */
internal enum class ValueKind(val cn: String) {
    NUMBER("数值"),
    WORD("档名"),
    TEXT("文本"),
    COLOR("色值"),
}

/**
 * 一条读数的出处（**这就是「冲突要给的 file:行」**）。
 * [anchor] 是该行必须逐字包含的片段——AppearanceSourceAssertTest 会打开磁盘逐条核，
 * 行号漂了当场红（出处不许口说，要能被机器回查）。
 */
internal data class SourceRef(val file: String, val line: Int, val anchor: String) {
    init {
        require(file.startsWith("app/src/main/java/")) { "出处须写仓内相对路径（app/src/main/java/…）：$file" }
        require(line >= 1) { "出处行号须从 1 起：$line" }
        require(anchor.isNotBlank()) { "出处须带锚点片段（否则行号无从核对）" }
    }

    /** 面板/报告里的短写：`PortraitFeatures.kt:53`。 */
    fun at(): String = file.substringAfterLast('/') + ":" + line
}

/** 读数取值。四型各自带 [kind]，[render] 只用于人看的清单（确定性：同值逐字一致）。 */
internal sealed interface AppearanceValue {
    val kind: ValueKind

    fun render(): String

    data class Num(val value: Double, val unit: String) : AppearanceValue {
        init {
            require(value.isFinite()) { "读数非有限：$value" }
        }

        override val kind: ValueKind get() = ValueKind.NUMBER
        override fun render(): String = fmt(value) + if (unit.isEmpty()) "" else " $unit"
    }

    data class Word(val text: String) : AppearanceValue {
        init {
            require(text.isNotBlank()) { "档名不许空" }
        }

        override val kind: ValueKind get() = ValueKind.WORD
        override fun render(): String = text
    }

    data class Text(val text: String) : AppearanceValue {
        init {
            require(text.isNotBlank()) { "文本读数不许空" }
        }

        override val kind: ValueKind get() = ValueKind.TEXT
        override fun render(): String = text
    }

    data class Color(val hex: String) : AppearanceValue {
        init {
            require(HEX.matches(hex)) { "色值须形如 #RRGGBB：$hex" }
        }

        override val kind: ValueKind get() = ValueKind.COLOR
        override fun render(): String = hex.lowercase()
    }

    companion object {
        private val HEX = Regex("^#[0-9a-fA-F]{6}$")

        /** 确定性数字写法：四位小数、去掉多余的 0（同值逐字一致，不随区域设置变）。 */
        fun fmt(v: Double): String {
            val r = Math.round(v * 10000.0) / 10000.0
            val i = r.toLong()
            return if (r == i.toDouble()) i.toString() else r.toString()
        }
    }
}

/**
 * 两源都有这个字段时，拿什么尺子互校。**尺子是字段级的，写死在表里，不许按值临时挑**。
 * [Different] 是「口径不同」：档名 vs 色值、档名 vs 毫米，仓内没有对照表——既不判红也不选边，
 * 两值并列留痕交人裁（理由见各条的 basis）。这一支**不许**被当成"静默取一"的后门。
 */
internal sealed interface CompareRule {
    val basis: String

    /** 数值：差不超过 [tolerance] 就算一致。 */
    data class Number(val tolerance: Double, override val basis: String) : CompareRule {
        init {
            require(tolerance > 0.0) { "容差须为正：$tolerance" }
            require(basis.isNotBlank()) { "容差须写口径依据" }
        }
    }

    /** 档名：同一封闭词表内逐字相等。 */
    data class Word(override val basis: String) : CompareRule {
        init {
            require(basis.isNotBlank()) { "口径依据不许空" }
        }
    }

    /** 口径不同（不可直接比）：两值并列，不选边。 */
    data class Different(override val basis: String) : CompareRule {
        init {
            require(basis.isNotBlank()) { "口径不同必须写清为什么不可比" }
        }
    }
}

/**
 * 字段表的一行。**谁能供这个字段**（[suppliers]）＋**怎么互校**（[rule]）＋**为什么**（[basis]）。
 * 一个字段 id 只对应一个物理量；口径不同的两源仍可共用同一个 id——只是互校规则是 Different。
 */
internal data class AppearanceFieldSpec(
    val id: String,
    val cn: String,
    val suppliers: List<AppearanceSource>,
    val rule: CompareRule,
    val basis: String,
) {
    init {
        require(ID.matches(id)) { "字段 id 只许小写字母/数字/下划线/点：$id" }
        require(cn.isNotBlank()) { "字段 $id 缺中文名" }
        require(suppliers.isNotEmpty()) { "字段 $id 没有任何供给源" }
        require(suppliers.distinct().size == suppliers.size) { "字段 $id 的供给源重复" }
        require(basis.isNotBlank()) { "字段 $id 缺口径依据" }
        require(rule !is CompareRule.Different || suppliers.size >= 2) {
            "字段 $id 只有 ${suppliers.size} 个供给源，谈不上「口径不同」"
        }
    }

    val shared: Boolean get() = suppliers.size >= 2
    val comparable: Boolean get() = shared && rule !is CompareRule.Different

    companion object {
        private val ID = Regex("^[a-z][a-z0-9_.]*$")
    }
}

/** 一条读数：哪个源、什么值、出处哪一行。 */
internal data class Entry(
    val fieldId: String,
    val source: AppearanceSource,
    val value: AppearanceValue,
    val ref: SourceRef,
) {
    init {
        require(fieldId.isNotBlank()) { "读数缺字段 id" }
    }

    /** 人看的短写：`形态 0.1333 @BodyFrame.kt:19`。 */
    fun brief(): String = "${source.cn} ${value.render()} @${ref.at()}"
}

/** 一个字段的结论。CONFLICT＝判红（R2）；UNVERIFIED＝两源都有但口径不同（不选边，列进需人裁）。 */
internal enum class FieldStatus(val cn: String) {
    SINGLE("单源"),
    AGREED("两源一致"),
    CONFLICT("冲突"),
    UNVERIFIED("口径不同"),
}

/**
 * 一个字段的读数。[chosen] 是「取哪一个」：SINGLE/AGREED 必给，CONFLICT/UNVERIFIED 必为 null
 * （**不许静默取一**，由 init 钉死）。
 */
internal data class FieldReading(
    val spec: AppearanceFieldSpec,
    val status: FieldStatus,
    val chosen: Entry?,
    val entries: List<Entry>,
    val reason: String,
) {
    init {
        require(entries.isNotEmpty()) { "字段 ${spec.id} 没有任何读数" }
        require(entries.all { it.fieldId == spec.id }) { "字段 ${spec.id} 混进了别的字段的读数" }
        require(entries.all { it.source in spec.suppliers }) {
            "字段 ${spec.id} 出现表外供给源：${entries.map { it.source }}"
        }
        require(reason.isNotBlank()) { "字段 ${spec.id} 缺结论理由" }
        when (status) {
            FieldStatus.SINGLE -> require(entries.size == 1 && chosen == entries[0]) {
                "单源须恰一条读数且即为取值"
            }
            FieldStatus.AGREED -> require(chosen != null && entries.size >= 2 && chosen in entries) {
                "一致的结论必须给出取哪个源（取记录最细的那源）"
            }
            FieldStatus.CONFLICT, FieldStatus.UNVERIFIED -> require(chosen == null) {
                "$status 不许选边（chosen 必须为 null），要人裁"
            }
        }
    }
}

/** 缺一个源：缺谁、为什么缺（理由不许空——空理由＝说不清，等于静默）。 */
internal data class SourceGap(val source: AppearanceSource, val reason: String) {
    init {
        require(reason.isNotBlank()) { "缺 ${source.cn} 的理由不许空" }
    }
}

/** 三源供稿的一次结果：到了（带读数与"该给没给"的留痕）／没到（带理由）。 */
internal sealed interface Contribution {
    val source: AppearanceSource

    data class Ready(
        override val source: AppearanceSource,
        val entries: List<Entry>,
        val omissions: List<String>,
    ) : Contribution {
        init {
            require(omissions.all { it.isNotBlank() }) { "留痕理由不许空" }
        }
    }

    data class Missing(override val source: AppearanceSource, val reason: String) : Contribution {
        init {
            require(reason.isNotBlank()) { "缺 ${source.cn} 的理由不许空" }
        }
    }
}

/** 整份读数的结论三档：判红（有冲突）／需人裁（有跨口径）／可交（其余）。 */
internal enum class AppearanceVerdict(val cn: String) {
    GREEN("可交"),
    HUMAN("需人裁"),
    RED("判红"),
}

/**
 * 统一读数：要么有（[Present]），要么明说缺（[Absent]）。
 * Present 的 [fields] 不许为空——「有源却零字段」是空默认，必须走 Absent（R4）。
 */
internal sealed interface AppearanceReading {
    val roleId: String

    /** 稳定快照：只出 id 与计数，**不出值**（隐私面：本包不把身体读数摊进日志）。 */
    fun line(): String

    data class Present(
        override val roleId: String,
        val fields: List<FieldReading>,
        val gaps: List<SourceGap>,
        val omissions: List<String>,
    ) : AppearanceReading {
        init {
            require(fields.isNotEmpty()) { "有源却零字段＝空默认，必须走 Absent" }
            require(fields.map { it.spec.id }.toSet().size == fields.size) { "同一字段重复出读数" }
        }

        val conflicts: List<FieldReading> get() = fields.filter { it.status == FieldStatus.CONFLICT }
        val unverified: List<FieldReading> get() = fields.filter { it.status == FieldStatus.UNVERIFIED }
        val shared: List<FieldReading> get() = fields.filter { it.spec.shared }

        /** 到了的源（按枚举次序）。 */
        val sources: List<AppearanceSource>
            get() = AppearanceSource.entries.filter { s -> gaps.none { it.source == s } }

        val verdict: AppearanceVerdict
            get() = when {
                conflicts.isNotEmpty() -> AppearanceVerdict.RED
                unverified.isNotEmpty() -> AppearanceVerdict.HUMAN
                else -> AppearanceVerdict.GREEN
            }

        /** 需要人裁决的字段（冲突＋跨口径），顺序＝字段表次序。 */
        val needsHuman: List<String> get() = (conflicts + unverified).map { it.spec.id }

        fun of(fieldId: String): FieldReading? = fields.firstOrNull { it.spec.id == fieldId }

        /** 取到的值；没取到（冲突/跨口径/本就没有）一律 null——不许回默认。 */
        fun value(fieldId: String): AppearanceValue? = of(fieldId)?.chosen?.value

        override fun line(): String = buildString {
            append("role=").append(roleId)
            append("|src=").append(sources.joinToString("+") { it.name })
            append("|fields=").append(fields.size)
            fields.forEach { append('|').append(it.spec.id).append('=').append(it.status.name) }
            append("|conflict=").append(conflicts.size)
            append("|unverified=").append(unverified.size)
            append("|gap=").append(gaps.size)
            append("|omit=").append(omissions.size)
            append("|verdict=").append(verdict.name)
        }
    }

    data class Absent(override val roleId: String, val reason: String) : AppearanceReading {
        init {
            require(reason.isNotBlank()) { "缺源必须给理由（不许空默认）" }
        }

        val verdict: AppearanceVerdict get() = AppearanceVerdict.RED

        override fun line(): String = "role=$roleId|absent|verdict=RED|reason=$reason"
    }
}
