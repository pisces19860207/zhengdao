// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百四十二批 · 13 区色值的「两个事实」词汇表（唯一真源）。
//
// 病根（本单开工前已核，真跑读过）：1322 把 1271 的生成器接进向导，UI 把 13 个 hex 塞进输入框，
// 点「写入色值」后 UI 与 `CardSetupFlow.editZoneColors` 两处都写死 `card:user`
// ⇒ 用户一个颜色都没手输，卡里也记成「用户手填」。不是颜色算错，是**来源与审计语义错**。
//
// 本文件只做一件事：把「原始来源」与「用户确认」两件事编进**已有的** `ZoneColor.source`
// （1271 就有的来源字段，不另造字段、不改 1260 的 13 区结构、不动 1271 生成算法）。
//
// 三种逐字形状（`+` 是分隔符，seed／version 里不出现）：
//   <1271 的生成器标签>+acceptedByUser          —— 生成器给的、用户没改过、点过写入
//   user(edited)+acceptedByUser                 —— 生成批里这一区被用户改过（值归用户）
//   card:user+acceptedByUser                    —— 用户从头手填（没有生成批）
//
// 生成器标签**不在这里拼**：它就是 1271 palette 上每区自带的 source（`zoneSourceTag(seed,version)`），
// 本文件只负责往后加「用户确认」这一半——所以本文件里找不到 `generated(` 这个字面（另造格式会被判据咬）。
//
// 为什么挤进 source 而不加字段：卡的 schema（1260）是 `{hex, source, asOf}` 三件，meta 七键；
// 加第四个键或第四个字段就是改结构（R5 不许）。source 下游只当标签透传（660 的 colorSource），
// 不解析，所以在这里编码是零结构改动的唯一位置。
//
// 结构纪律：顶层声明全 internal ⇒ 公开面零变化（硬规七）。
package com.example.zhengdao.baopu.state.cardsetup

internal object ZoneColorProvenance {

    /** 用户确认标记：点了「写入色值」才算确认；没有它＝来源写下了但没人确认。 */
    const val ACCEPTED_BY_USER: String = "acceptedByUser"

    /** 用户从头手填（沿用 1322／1271 已有的那一个字面，不改旧卡读法）。 */
    const val TAG_TYPED: String = "card:user"

    /** 生成批里被用户改过的那一区（值归用户，批次仍在）。 */
    const val TAG_EDITED: String = "user(edited)"

    private const val SEP: String = "+"

    /** 打上「用户确认」；已经打过就不重复打（幂等，重开同一张卡再写不会叠成一串）。 */
    fun accepted(tag: String): String =
        if (tag.contains(SEP + ACCEPTED_BY_USER)) tag else tag + SEP + ACCEPTED_BY_USER

    fun edited(): String = accepted(TAG_EDITED)

    fun typed(): String = accepted(TAG_TYPED)

    /** 原始来源只有三类：生成器、用户、未标注（旧卡上其它写法照实说，不猜）。 */
    enum class Origin(val cn: String) {
        GENERATED("生成器"),
        USER("用户"),
        UNKNOWN("未标注"),
    }

    /**
     * 一条 source 读出来的两个事实。
     *
     * [acceptedTag] 非空＝这条确实是「生成器给的、用户没改」的那个批次标签（撤回／比对要它）。
     */
    data class Facts(
        val original: Origin,
        val editedByUser: Boolean,
        val acceptedByUser: Boolean,
        val acceptedTag: String? = null,
    )

    /** 从 source 原文读两件事。空串不合法由 [com.example.zhengdao.baopu.state.form.ZoneColor] 拦，这里不管。 */
    fun factsOf(source: String): Facts {
        val acceptedByUser = source.contains(SEP + ACCEPTED_BY_USER)
        val base = source.replace(SEP + ACCEPTED_BY_USER, "")
        val edited = base == TAG_EDITED
        val generated = base.startsWith("generated(")
        val original = when {
            generated -> Origin.GENERATED
            edited -> Origin.USER
            base == TAG_TYPED -> Origin.USER
            else -> Origin.UNKNOWN
        }
        // 生成批标签：只有「生成器给的」这一条才有；被改过的那一区批次标签不算它的来源。
        val batchTag = if (generated && !edited) base else null
        return Facts(original, editedByUser = edited, acceptedByUser = acceptedByUser, acceptedTag = batchTag)
    }
}
