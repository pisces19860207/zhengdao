// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零四十二批 · 形轨.外观统一读数：字段表测试（判据 R1）。
// R1 要的是"三源各供哪些字段"这张表本身可核：行数、谁供谁、路由、动态命名空间、
// 以及"表外字段当场炸"（不许静默丢字段）。
package com.example.zhengdao.baopu.state.appearance

import com.example.zhengdao.baopu.state.casting.CastingRefs
import com.example.zhengdao.baopu.state.casting.RefSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceCatalogTest {

    // ── R1：三源供稿表 ──────────────────────────────────────────────────────

    @Test
    fun R1_静态表19行_三源各供哪些字段可数() {
        println("── 外观统一读数·三源供稿表（静态 ${AppearanceCatalog.ALL.size} 行）──")
        AppearanceCatalog.table().forEach { println(it) }
        println(
            "── 卡字段动态行：可填 ${AppearanceCatalog.castFillableCount()} 项" +
                " − 并进共供 ${AppearanceCatalog.castFillableCount() - AppearanceCatalog.castDynamicCount()} 项" +
                " = ${AppearanceCatalog.castDynamicCount()} 行（统一 id 前缀 \"${AppearanceCatalog.CAST_PREFIX}\"）──",
        )

        assertEquals("静态行数", 19, AppearanceCatalog.ALL.size)
        assertEquals("形态供 12 独占＋2 共供", 14, AppearanceCatalog.forSource(AppearanceSource.FORM).size)
        assertEquals("立绘供 4 独占＋2 共供", 6, AppearanceCatalog.forSource(AppearanceSource.PORTRAIT).size)
        assertEquals("卡供 2 共供（其余走 cast.* 动态行）", 2, AppearanceCatalog.forSource(AppearanceSource.CASTING).size)
        assertEquals("两源以上共供的字段", 3, AppearanceCatalog.ALL.count { it.shared })
        assertEquals("其中可比（同口径）的字段", 1, AppearanceCatalog.ALL.count { it.comparable })
        assertEquals("口径不同（不选边）的字段", 2, AppearanceCatalog.ALL.count { it.rule is CompareRule.Different })
        assertEquals(
            "唯一可比的共供字段是头高占比",
            "head_fraction",
            AppearanceCatalog.ALL.single { it.comparable }.id,
        )
    }

    @Test
    fun R1_卡字段动态行不抄白名单_按817现算() {
        val fillable = CastingRefs.CARD_FIELDS.count { it.source != RefSource.NONE }
        assertEquals("可填卡字段＝白名单里 RefSource≠NONE 的", fillable, AppearanceCatalog.castFillableCount())
        assertEquals("动态行＝可填 − 并进共供的两处", fillable - 2, AppearanceCatalog.castDynamicCount())
        assertEquals(
            "同名静态行不许占用 cast.* 前缀",
            0,
            AppearanceCatalog.ALL.count { it.id.startsWith(AppearanceCatalog.CAST_PREFIX) },
        )
    }

    @Test
    fun R1_共供路由两处_其余加cast前缀() {
        assertEquals("瞳色并进共供字段", "eye_color", AppearanceCatalog.castUnifiedId("face.pupil"))
        assertEquals("疲软尺寸并进共供字段", "genital.flaccid", AppearanceCatalog.castUnifiedId("prepuce.size"))
        assertEquals("其余加 cast. 前缀", "cast.body.frame", AppearanceCatalog.castUnifiedId("body.frame"))
        assertEquals("反向可回查", "face.pupil", AppearanceCatalog.cardFieldOf("eye_color"))
        assertEquals("反向可回查", "body.frame", AppearanceCatalog.cardFieldOf("cast.body.frame"))
        assertNull("共供字段不属于某一个卡字段", AppearanceCatalog.cardFieldOf("head_fraction"))
    }

    @Test
    fun R1_动态字段取其真源的中文名与档名() {
        val spec = AppearanceCatalog.spec("cast.body.frame")
        assertEquals("骨架", spec.cn)
        assertEquals(listOf(AppearanceSource.CASTING), spec.suppliers)
        val ref = CastingRefs.field("body.frame")
        assertEquals("中文名逐字取自 817", ref.cn, spec.cn)
        assertTrue("口径里要写明来源档", spec.basis.contains(ref.source.name))
    }

    @Test
    fun R1_表外字段当场炸_不许静默丢() {
        for (bad in listOf("height_cm2", "cast.not_a_card_field", "cast.hair.style", "eye_color ")) {
            var threw = false
            try {
                AppearanceCatalog.spec(bad)
            } catch (e: IllegalArgumentException) {
                threw = true
            }
            assertTrue("表外字段「$bad」必须当场拒（不许悄悄消失）", threw)
            assertTrue("表外字段「$bad」也不算已知", !AppearanceCatalog.known(bad))
        }
        assertTrue("白名单字段是已知的", AppearanceCatalog.known("cast.body.frame"))
        assertTrue("共供字段是已知的", AppearanceCatalog.known("head_fraction"))
    }

    @Test
    fun R1_共供字段的供给源与口径依据都写清了() {
        for (spec in AppearanceCatalog.ALL.filter { it.shared }) {
            assertTrue("共供字段 ${spec.id} 至少要两源", spec.suppliers.size >= 2)
            assertTrue("共供字段 ${spec.id} 要写口径依据", spec.basis.isNotBlank())
            if (spec.rule is CompareRule.Different) {
                assertTrue("口径不同的理由要写清", (spec.rule as CompareRule.Different).basis.length > 20)
            }
        }
    }

    @Test
    fun R1_记录粗细是源的性质_序为形态大于立绘大于卡() {
        assertEquals(3, AppearanceSource.FORM.granularity)
        assertEquals(2, AppearanceSource.PORTRAIT.granularity)
        assertEquals(1, AppearanceSource.CASTING.granularity)
    }

    /**
     * 第一千一百五十五批：卡字段 id 的驼峰必须先归一成合法小写。
     *
     * 这条不是"补个用例"：1155 真机实测把 `g.pubicHairSpread` 直接拼成 `cast.g.pubicHairSpread`，
     * 被 `AppearanceFieldSpec` 的 `^[a-z][a-z0-9_.]*$` 拒掉，异常一路抛到 1042 的批量口，
     * 整批 `[外观读数]` 归零。负例：旧形态（未归一）**不许**再被认——认了就等于留着那条路。
     */
    @Test
    fun R1_驼峰卡字段归一成合法id_且反查回817原名() {
        val unified = AppearanceCatalog.castUnifiedId("g.pubicHairSpread")
        assertEquals("驼峰→下划线小写", "cast.g.pubic_hair_spread", unified)
        assertEquals("反查回 817 原名", "g.pubicHairSpread", AppearanceCatalog.cardFieldOf(unified))
        assertEquals("现合成行的中文名逐字取 817", CastingRefs.field("g.pubicHairSpread").cn, AppearanceCatalog.spec(unified).cn)
        assertTrue("归一后的 id 是已知字段", AppearanceCatalog.known(unified))
        // 负例：未归一的旧形态不许被认（否则两条路并存＝第二份真相）
        assertNull("未归一的驼峰 id 不许再被认", AppearanceCatalog.cardFieldOf("cast.g.pubicHairSpread"))
        assertFalse("未归一的驼峰 id 也不算已知", AppearanceCatalog.known("cast.g.pubicHairSpread"))
        // 负例：小写字段的映射不许被这次改动影响
        assertEquals("小写字段原样透传", "cast.body.frame", AppearanceCatalog.castUnifiedId("body.frame"))
        assertEquals("小写字段反查不变", "body.frame", AppearanceCatalog.cardFieldOf("cast.body.frame"))
    }
}
