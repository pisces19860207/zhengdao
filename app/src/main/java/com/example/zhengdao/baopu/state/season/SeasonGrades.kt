// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百四十二批 · 通用季节维（从体毛轴提出来，全仓唯一一处定义）。
//
// 病根：Season 原先只活在 pubichair/HairGrades.kt，是「体毛轴专用」枚举；657 环境维只有
// 风／湿度／日照，没有季节。场景叙事（物候、地形）要按四季取档时，只能再抄一份 Season——
// 同一个概念两处定义，改一处漏一处。本批把四季提到 state/season 共享包：
// · 全仓只有这一处 `enum class Season`（源码断言全仓扫描钉死，见 SeasonSourceAssertTest）；
// · 体毛轴 HairGrades.kt 改成 import 本包的 Season，不再自带定义；
// · 只给档：四季四档，不挂任何日期／节气的具体日子（物候锚只给档，见 PhenologyCatalog）。
// · 顶层声明全 internal ⇒ 公开面零变化（硬规七免登记）。
//
// 1195 修正 · 接线状态：共享维已建立、场景消费未完成（未接场景消费）。
// 657 环境维与场景生成尚未引用本包；勿在注释或文档里声称季节已连到场景。
package com.example.zhengdao.baopu.state.season

/** 本单唯一来源口径。 */
internal const val SEASON_SOURCE: String =
    "派工单-2026-12-06-第一千一百四十二批（通用季节维＋场景地形）＋本项目工程假设"

/** 口径成形日。 */
internal const val SEASON_AS_OF: String = "2026-12-06"

/**
 * 四季，全仓唯一定义。春／夏／秋／冬四档闭集，档名用汉字，没有阿拉伯数字。
 * 原来的 definition 在 pubichair/HairGrades.kt，本批整体搬来此处；体毛轴改为 import 引用，
 * 不许在 pubichair 里再声明 Season 的副本（F2 夹具咬的就是第二份）。
 */
internal enum class Season(val label: String) {
    SPRING("春"),
    SUMMER("夏"),
    AUTUMN("秋"),
    WINTER("冬"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}
