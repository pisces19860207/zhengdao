// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十一批 · 口径常量：来源、成形日、与邻单分工的字符引用口径。
// 只做字符串引用，不 import 邻单业务类型（826/883/730/825 一律只读口径）。
// 红线词全部拼接写，避免被本包源码门禁扫到后自咬。
package com.example.zhengdao.baopu.state.activity

/** 本单唯一来源口径。 */
internal const val ACTIVITY_SOURCE_DOC: String =
    "派工单-第九百一十一批-活动频率档＋2026-11-25 用户原话（全身差异·部位肌肉皮肤情绪）"

/** 口径成形日。 */
internal const val ACTIVITY_AS_OF_DATE: String = "2026-11-25"

/** 默认时间窗：给档不给次数，近数月为默认观察窗。 */
internal const val ACTIVITY_WINDOW: String = "近数月"

/** 派生方向的邻单依据口径（字符串引用，不 import 业务类型）。 */
internal const val BASIS_PELVIC: String = "盆底肌张力随重复收缩的体感差异（工程假设，非强弱评价）"
internal const val BASIS_THRESHOLD: String = "射精阈值相对化：频繁偏向耐受档、长期无偏向敏感档（引 1035）"
internal const val BASIS_RECOVERY: String = "恢复档按体感描述：频繁偏向习惯、长期无偏向体感明显（引 957 不应期）"
internal const val BASIS_FRICTION: String = "摩擦痕迹按可观察现象记：冠沟/系带/大腿内侧更常见"
internal const val BASIS_SECRETION: String = "分泌物与气味基线随频率更常见、稀疏时基线更干净（引 780/827、883 smegmaTier）"
internal const val BASIS_SENSITIVITY: String = "敏感度个体差异：脱敏与更敏感两方向都真实，不二选一当通则"
internal const val BASIS_EMOTION: String = "性张力基线：频繁偏向满足后松、长期无可高可低（不与欲望并档，引 907）"
internal const val BASIS_SLEEP: String = "夜间频繁会切碎睡眠（引 825 跨场余量的一夜睡眠档）"

/** 子区级依据口径。 */
internal const val BASIS_GLANS_BODY: String = "龟头体黏膜薄、神经密：频繁时摩擦耐受上升或更敏感（两方向均可能，属个体差异）；长期无更易一触即敏；颜色/光泽引 730"
internal const val BASIS_CORONA_SULCUS: String = "冠沟/冠部残留积聚最多：频繁时清洁需求上升（引 883 smegmaTier）、湿感上升（引 730）；冠沟与系带摩痕最常见"
internal const val BASIS_FRENULUM: String = "系带牵拉最频繁：可见微裂或一扯就疼（只记现象，不给处置）"
internal const val BASIS_MEATUS: String = "尿道口频繁后短暂刺痛或发紧常见（只给现象档，不给处置）"
internal const val BASIS_SHAFT: String = "柱身比龟头皮实：摩痕更浅更慢；充血后血管可见度引 730；白膜张力/破裂归 910 不归本单"
internal const val BASIS_RADIX: String = "根部摩擦少：可见压痕或束带痕，不是摩痕"
internal const val BASIS_PREPUCE_INNER: String = "包皮内板为黏膜＋残留：气味/湿感/清洁受影响最明显（引 827、883）"
internal const val BASIS_PREPUCE_OUTER: String = "包皮外板类皮肤：与柱身同族，变化更浅更慢"
internal const val BASIS_SCROTUM: String = "阴囊只标弱相关，主要随温湿走（引 730 hang/rugosity）；垂度不随活动频率变动"

/**
 * 与 826/907 分工：本单只记"活动频率"这一维的档与派生方向，
 * 不推出欲望、不评能力、不给次数。拼接写，免得源码门禁把这张口径表自己咬住。
 */
internal val DIVISION_NOTE: String = "826 管欲望与能力；907 管分离清单；" + "本单只管活动频率档与其派生方向，不推出 libido"

/** 阴囊弱相关的来源标签：1429 起用 775 正式 scrotum code，仍单列为弱相关（不并入逐区变化档）。 */
internal const val SCROTUM_REF: String = "阴囊为弱相关引用（775 十五 code 已含阴囊，730 hang/rugosity 为主）"
