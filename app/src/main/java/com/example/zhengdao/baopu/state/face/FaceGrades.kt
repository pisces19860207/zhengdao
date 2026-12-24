// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百一十六批 · 面部与发型（外貌差异化）＋眼镜、纹身外观档＋腋毛（并入）。
//
// 本包只给**离散档位与形状枚举**，一个数值都不写：
// · 脸型先定骨相（faceShape ＋ jaw／cheek／chin ＋ 三组骨相形状 ＋ 左右对称性）；
// · 五官给「档位」也给「形状库」（眼／眉／鼻／耳／皮肤／唇／骨相六组）；
// · 嘴型含静态五档＋动态四态（静息／说话／笑／紧抿）的形变；
// · 发型八项＋胡须三项；眼镜两项；纹身类型／位置／大小；
// · 腋毛照 1010 的 4＋4 枚举（直接复用 DensityGrade／EdgeGrade，不另抄一套）。
//
// 边界：不做医美／颜值评价，不做种族／地域归因；特征只作描述，不作归因。
// 与 747 分工：747 管锚定与越界账，本单管脸与头发的档位；与 805／807／815 互补：体型管身，本单管脸。
package com.example.zhengdao.baopu.state.face

/** 本单唯一来源口径。对外每条结论都引用它，不许出处不明。 */
internal const val FACE_SOURCE: String =
    "派工单-2026-12-24-第八百一十六批（面部与发型＋五官形状库＋眼镜纹身＋腋毛）＋" +
        "1010 体毛 4＋4 枚举（只引用不改）＋815 年龄档（只引用不改）＋本项目工程假设"

/** 口径成形日。 */
internal const val FACE_AS_OF: String = "2026-12-24"

/** 性质说明：档位与相对差异模型，不是测量值。 */
internal const val FACE_NOTE: String = "档位与相对差异模型，非测量值；不宣称医学或人体测量标准"

// ── 一、脸型与骨相 ────────────────────────────────────────────────────────

/** 脸型六档（0–5）：方／圆／长／菱形／三角／椭圆。先定骨相，才有「不同的脸」。 */
internal enum class FaceShape(val order: Int, val label: String) {
    SQUARE(0, "方"),
    ROUND(1, "圆"),
    LONG(2, "长"),
    DIAMOND(3, "菱形"),
    TRIANGLE(4, "三角"),
    OVAL(5, "椭圆"),
    ;

    companion object {
        const val COUNT: Int = 6
        const val MAX: Int = 5
    }
}

/** 下颌线清晰度四档（0–3）。只给档，不给角度。 */
internal enum class JawGrade(val order: Int, val label: String) {
    FAINT(0, "不显"),
    SOFT(1, "柔和"),
    CLEAR(2, "清晰"),
    DISTINCT(3, "分明"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

/** 颧骨／颊部饱满度四档（0–3）。 */
internal enum class CheekGrade(val order: Int, val label: String) {
    FLAT(0, "平"),
    SLIGHT(1, "略平"),
    MID(2, "适中"),
    FULL(3, "饱满"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

/**
 * 下巴形状四档（0–3）：尖／圆／平／后缩。
 * 追加的形状库点名「尖／平／后缩」三形，原单要 0–3 四档，第四档取「圆」。
 */
internal enum class ChinShape(val order: Int, val label: String) {
    POINTED(0, "尖"),
    ROUND(1, "圆"),
    FLAT(2, "平"),
    RECEDED(3, "后缩"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

/** 颧骨形状：平／高（追加形状库六组之一：面部结构）。 */
internal enum class Cheekbone(val label: String) {
    FLAT("平"),
    HIGH("高"),
    ;

    companion object {
        const val COUNT: Int = 2
    }
}

/** 下颌宽窄：窄／中／宽（追加形状库六组之一：面部结构）。 */
internal enum class JawWidth(val label: String) {
    NARROW("窄"),
    MID("中"),
    WIDE("宽"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 左右对称程度：无／轻／明显。完全没有不对称的脸几乎不存在。 */
internal enum class SymmetryLevel(val order: Int, val label: String) {
    NONE(0, "无"),
    SLIGHT(1, "轻"),
    OBVIOUS(2, "明显"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 方向三值：左／右／无。不对称必须带方向，对称不带方向。 */
internal enum class Side(val label: String) {
    LEFT("左"),
    RIGHT("右"),
    NONE("无"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

// ── 二、五官档位与形状库 ──────────────────────────────────────────────────

/** 眼型五档（追加形状库）：杏／长／圆／三角／下垂。 */
internal enum class EyeShape(val label: String) {
    ALMOND("杏"),
    LONG("长"),
    ROUND("圆"),
    TRIANGLE("三角"),
    DROOP("下垂"),
    ;

    companion object {
        const val COUNT: Int = 5
    }
}

/** 眼睛大小三档。 */
internal enum class EyeSize(val label: String) {
    SMALL("小"),
    MID("中"),
    LARGE("大"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 眼皮三档：单／内双／平行双。 */
internal enum class LidType(val label: String) {
    SINGLE("单"),
    INNER("内双"),
    PARALLEL("平行双"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 眼角走向：上扬／平／下垂。 */
internal enum class Canthus(val label: String) {
    UP("上扬"),
    FLAT("平"),
    DOWN("下垂"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 眼距：窄／中／宽。 */
internal enum class EyeDistance(val label: String) {
    NARROW("窄"),
    MID("中"),
    WIDE("宽"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 眼窝深浅：浅／中／深。 */
internal enum class EyeDepth(val label: String) {
    SHALLOW("浅"),
    MID("中"),
    DEEP("深"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/**
 * 眉形五档：平直／上挑／下压／弧／断眉。
 * 原单形状（平直／上扬／下压／弧）与追加形状库（平直／上挑／下压／断眉）取并集：
 * 「上扬」并进「上挑」，保留「弧」与「断眉」。
 */
internal enum class BrowShape(val label: String) {
    STRAIGHT("平直"),
    RAISED("上挑"),
    LOWERED("下压"),
    ARCHED("弧"),
    BROKEN("断眉"),
    ;

    companion object {
        const val COUNT: Int = 5
    }
}

/** 眉浓淡：淡／中／浓。 */
internal enum class BrowWeight(val label: String) {
    LIGHT("淡"),
    MID("中"),
    THICK("浓"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 眉距：窄／中／宽。 */
internal enum class BrowSpacing(val label: String) {
    NARROW("窄"),
    MID("中"),
    WIDE("宽"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 眉尾：收／平／散／下垂。 */
internal enum class BrowTail(val label: String) {
    TAPER("收"),
    FLAT("平"),
    SPREAD("散"),
    DROOP("下垂"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

/** 鼻梁形状四档（追加形状库）：直／驼峰／凹／宽平。 */
internal enum class NoseBridge(val label: String) {
    STRAIGHT("直"),
    HUMP("驼峰"),
    CONCAVE("凹"),
    WIDE_FLAT("宽平"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

/** 鼻梁高低：低／中／高。 */
internal enum class BridgeHeight(val label: String) {
    LOW("低"),
    MID("中"),
    HIGH("高"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 鼻头形状：肉／尖／球（原单 肉／尖＋追加形状库 球）。 */
internal enum class NoseTip(val label: String) {
    FLESHY("肉"),
    POINTED("尖"),
    BULBOUS("球"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 鼻翼宽窄：窄／中／宽。 */
internal enum class AlaWidth(val label: String) {
    NARROW("窄"),
    MID("中"),
    WIDE("宽"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 鼻尖朝向：正／微翘／微垂。 */
internal enum class TipDirection(val label: String) {
    STRAIGHT("正"),
    UP("微翘"),
    DOWN("微垂"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 鼻孔外露度：不外露／略露／外露。 */
internal enum class NostrilShow(val label: String) {
    HIDDEN("不外露"),
    SLIGHT("略露"),
    SHOWN("外露"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 耳廓：贴／中／招（原单 贴耳／招风＋追加形状库 中）。 */
internal enum class EarProtrude(val label: String) {
    FLAT("贴"),
    MID("中"),
    PROTRUDE("招"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 耳朵大小：小／中／大。 */
internal enum class EarSize(val label: String) {
    SMALL("小"),
    MID("中"),
    LARGE("大"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 耳垂：连生／分离。 */
internal enum class LobeType(val label: String) {
    ATTACHED("连生"),
    FREE("分离"),
    ;

    companion object {
        const val COUNT: Int = 2
    }
}

/** 皮肤类型：油／干／中性。 */
internal enum class SkinType(val label: String) {
    OILY("油"),
    DRY("干"),
    NORMAL("中性"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 毛孔可见度：不显／可见／明显。 */
internal enum class PoreVisibility(val label: String) {
    HIDDEN("不显"),
    VISIBLE("可见"),
    OBVIOUS("明显"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 瑕疵：无／少量／明显。 */
internal enum class Blemish(val label: String) {
    NONE("无"),
    FEW("少量"),
    OBVIOUS("明显"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 皮肤质感：细腻／一般／粗糙（档案倾向里「体力劳动＝皮肤粗糙」只作方向）。 */
internal enum class SkinTexture(val label: String) {
    SMOOTH("细腻"),
    MID("一般"),
    ROUGH("粗糙"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

// ── 三、嘴型（静态＋动态四态） ────────────────────────────────────────────

/** 静态嘴型五档（0–4）。 */
internal enum class MouthShape(val order: Int, val label: String) {
    THIN(0, "薄唇"),
    MID(1, "中等"),
    FULL(2, "厚唇"),
    UPPER_THIN_LOWER_FULL(3, "上唇薄下唇厚"),
    UPPER_FULL_LOWER_THIN(4, "上唇厚下唇薄"),
    ;

    /** 追加形状库的口径：薄／中／厚三形。复合五档按上唇取薄厚档。 */
    val lipShape: LipShape
        get() = when (this) {
            THIN, UPPER_THIN_LOWER_FULL -> LipShape.THIN
            MID -> LipShape.MID
            FULL, UPPER_FULL_LOWER_THIN -> LipShape.FULL
        }

    companion object {
        const val COUNT: Int = 5
        const val MAX: Int = 4
    }
}

/** 追加形状库唇形三档：薄／中／厚。 */
internal enum class LipShape(val label: String) {
    THIN("薄"),
    MID("中"),
    FULL("厚"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 唇峰明显度：不明显／中／明显。 */
internal enum class CupidsBow(val label: String) {
    FAINT("不明显"),
    MID("中"),
    CLEAR("明显"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 嘴角：上扬／平／下垂。 */
internal enum class MouthCorner(val label: String) {
    UP("上扬"),
    FLAT("平"),
    DOWN("下垂"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 笑时齿显：露齿／不露。 */
internal enum class ToothShow(val label: String) {
    SHOW("露齿"),
    HIDE("不露"),
    ;

    companion object {
        const val COUNT: Int = 2
    }
}

/** 嘴型动态四态：静息（默认）／说话／笑／紧抿。 */
internal enum class MouthState(val label: String) {
    REST("静息"),
    SPEAK("说话"),
    SMILE("笑"),
    PRESS("紧抿"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

/** 张口度：合／微张／半张／大张。 */
internal enum class MouthOpen(val label: String) {
    CLOSED("合"),
    SLIGHT("微张"),
    HALF("半张"),
    WIDE("大张"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

/** 动态齿显：不露／微露／露齿。 */
internal enum class TeethVisible(val label: String) {
    NONE("不露"),
    SLIGHT("微露"),
    SHOWN("露齿"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 笑时颊部隆起：无／轻／明显。 */
internal enum class CheekRaise(val label: String) {
    NONE("无"),
    LIGHT("轻"),
    CLEAR("明显"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 眼周变化：无／微眯／眯起。 */
internal enum class EyeSquint(val label: String) {
    NONE("无"),
    SLIGHT("微眯"),
    NARROW("眯起"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 唇线：常态／压薄（紧抿）。 */
internal enum class LipLine(val label: String) {
    NORMAL("常态"),
    PRESSED("压薄"),
    ;

    companion object {
        const val COUNT: Int = 2
    }
}

/** 下巴紧度：松／紧。 */
internal enum class ChinTension(val label: String) {
    RELAXED("松"),
    TENSE("紧"),
    ;

    companion object {
        const val COUNT: Int = 2
    }
}

// ── 四、发型与胡须 ────────────────────────────────────────────────────────

/** 发长五档：寸头／短发／中长／长发／及肩以上。 */
internal enum class HairLength(val order: Int, val label: String) {
    BUZZ(0, "寸头"),
    SHORT(1, "短发"),
    MEDIUM(2, "中长"),
    LONG(3, "长发"),
    SHOULDER_PLUS(4, "及肩以上"),
    ;

    companion object {
        const val COUNT: Int = 5
    }
}

/** 分缝：无分缝／中分／三七／二八／侧分。侧分必须带方向。 */
internal enum class PartingStyle(val label: String) {
    NONE("无分缝"),
    MIDDLE("中分"),
    THREE_SEVEN("三七"),
    TWO_EIGHT("二八"),
    SIDE("侧分"),
    ;

    companion object {
        const val COUNT: Int = 5
    }
}

/** 发质：直／微卷／卷／硬挺／软塌。 */
internal enum class HairTexture(val label: String) {
    STRAIGHT("直"),
    SLIGHT_WAVE("微卷"),
    WAVY("卷"),
    STIFF("硬挺"),
    LIMP("软塌"),
    ;

    companion object {
        const val COUNT: Int = 5
    }
}

/** 前额：刘海四档（无／碎／齐／斜）＋全部后梳＋露出额头。 */
internal enum class FrontStyle(val label: String) {
    NONE("无刘海"),
    WISPY("碎刘海"),
    FULL_FRINGE("齐刘海"),
    SIDE("斜刘海"),
    SLICKED_BACK("全部后梳"),
    EXPOSED("露出额头"),
    ;

    companion object {
        const val COUNT: Int = 6
    }
}

/** 发际线：圆／平直／M型退（与年龄档联动）／高额。 */
internal enum class Hairline(val label: String) {
    ROUND("圆"),
    STRAIGHT("平直"),
    M_RECEDING("M型退"),
    HIGH("高额"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

/** 鬓角：无／短／及耳／长。 */
internal enum class Sideburn(val label: String) {
    NONE("无"),
    SHORT("短"),
    EAR("及耳"),
    LONG("长"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

/** 造型：自然／定型（发胶／油头）／凌乱／湿。 */
internal enum class Styling(val label: String) {
    NATURAL("自然"),
    SET("定型"),
    MESSY("凌乱"),
    WET("湿"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

/** 发色：黑／深棕／棕／灰白（与年龄档一致）／染（须给依据）。 */
internal enum class HairColor(val label: String) {
    BLACK("黑"),
    DARK_BROWN("深棕"),
    BROWN("棕"),
    GRAY("灰白"),
    DYED("染"),
    ;

    companion object {
        const val COUNT: Int = 5
    }
}

/** 头发变化的时间依据种类：剪了／长了／淋湿了／重梳了／染了。 */
internal enum class HairChangeKind(val label: String) {
    CUT("剪"),
    GROW("长"),
    WET("淋湿"),
    RESTYLE("重梳"),
    DYE("染"),
    ;

    companion object {
        const val COUNT: Int = 5
    }
}

/** 职业／场景档（只用于「发型与职业一致」的提示，不做职业归因）。 */
internal enum class WorkContext(val label: String) {
    NONE("无"),
    CONSTRUCTION("工地"),
    OUTDOOR("户外"),
    OFFICE("办公室"),
    INDOOR("室内"),
    STUDENT("学生"),
    ;

    companion object {
        const val COUNT: Int = 6
    }
}

/** 胡须形态：无／胡茬／唇上／下颌／全须。 */
internal enum class BeardShape(val label: String) {
    NONE("无"),
    STUBBLE("胡茬"),
    UPPER_LIP("唇上"),
    JAW("下颌"),
    FULL("全须"),
    ;

    companion object {
        const val COUNT: Int = 5
    }
}

/** 胡须长度档：无／短／中／长。 */
internal enum class BeardLength(val label: String) {
    NONE("无"),
    SHORT("短"),
    MID("中"),
    LONG("长"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

/** 胡须修剪度：自然／修剪／精修。 */
internal enum class BeardTrim(val label: String) {
    NATURAL("自然"),
    TRIMMED("修剪"),
    NEAT("精修"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

// ── 五、眼镜与纹身外观档 ──────────────────────────────────────────────────

/** 眼镜：无／细框／粗框／半框／隐形。 */
internal enum class GlassesFrame(val label: String) {
    NONE("无"),
    THIN("细框"),
    THICK("粗框"),
    HALF("半框"),
    CONTACT("隐形"),
    ;

    companion object {
        const val COUNT: Int = 5
    }
}

/** 镜片反光：无／弱／强。 */
internal enum class LensGlare(val label: String) {
    NONE("无"),
    WEAK("弱"),
    STRONG("强"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 纹身类型：无／小图案／大图案／纹字。只给类型档，禁具体图案内容的政治／宗教指向。 */
internal enum class TattooKind(val label: String) {
    NONE("无"),
    SMALL("小图案"),
    LARGE("大图案"),
    TEXT("纹字"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

/** 纹身位置：无／前臂／上臂／胸口／后背／腰侧。 */
internal enum class TattooPos(val label: String) {
    NONE("无"),
    FOREARM("前臂"),
    UPPER_ARM("上臂"),
    CHEST("胸口"),
    BACK("后背"),
    FLANK("腰侧"),
    ;

    companion object {
        const val COUNT: Int = 6
    }
}

/** 纹身覆盖面积档：无／小／中／大。 */
internal enum class TattooSize(val label: String) {
    NONE("无"),
    SMALL("小"),
    MID("中"),
    LARGE("大"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

// ── 六、腋毛（照 1010 口径；分布／边界直接复用 DensityGrade／EdgeGrade） ──

/** 腋毛左右：对称／不对称（不对称必须带方向）。 */
internal enum class Laterality(val label: String) {
    SYMMETRIC("对称"),
    ASYMMETRIC("不对称"),
    ;

    companion object {
        const val COUNT: Int = 2
    }
}

/** 腋毛变化的时间依据：剃了／长了。 */
internal enum class AxillaryChangeKind(val label: String) {
    SHAVED("剃"),
    GROWN("长"),
    ;

    companion object {
        const val COUNT: Int = 2
    }
}
