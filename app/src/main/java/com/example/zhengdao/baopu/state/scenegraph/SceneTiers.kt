// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百三十六批 · 环境.分层场景图：四层与三类边的词表。
// 「建筑→房间→物体→部件」四层各给 id／类型／尺寸档／可通行性；尺寸档不新造——
// 直接复用 741 的 Grade（小／中／大），本包一个长度数都不存（长度只在 655 测量侧）。
// 三类边各一个枚举：part-of／in·on·behind／affordance；affordance 是闭集五档，
// 不许临场拼词——用户看到的是「可坐／可钻／可倚／可放／可穿」，不是一句自由文本。
package com.example.zhengdao.baopu.state.scenegraph

/** 四层：建筑／房间／物体／部件。层位决定 part-of 只能往上挂一层（部件可挂物体或房间）。 */
internal enum class Layer(val label: String) {
    BUILDING("建筑"),
    ROOM("房间"),
    OBJECT("物体"),
    PART("部件"),
}

/** 节点类型：每个类型自带层位，节点层位由类型推出，不另存一份（防两处漂）。 */
internal enum class NodeType(val layer: Layer, val label: String) {
    HOUSE(Layer.BUILDING, "住宅"),
    SHOP(Layer.BUILDING, "商铺"),
    OFFICE(Layer.BUILDING, "办公楼"),

    BEDROOM(Layer.ROOM, "卧室"),
    BATHROOM(Layer.ROOM, "浴室"),
    LIVING_ROOM(Layer.ROOM, "客厅"),
    CORRIDOR(Layer.ROOM, "走廊"),

    BED(Layer.OBJECT, "床"),
    CABINET(Layer.OBJECT, "柜子"),
    TABLE(Layer.OBJECT, "桌子"),
    SOFA(Layer.OBJECT, "沙发"),
    SHELF(Layer.OBJECT, "架子"),

    DRAWER(Layer.PART, "抽屉"),
    DOOR_LEAF(Layer.PART, "门板"),
    HANDLE(Layer.PART, "把手"),
    APERTURE(Layer.PART, "孔板"),
}

/**
 * 可通行性：这是节点的**声明**，不是测出来的。
 * 只有「要穿过去」的动作（钻入／穿过／进房间）看它；坐下、倚靠、放置不看。
 */
internal enum class Passability(val label: String) {
    OPEN("可通行"),
    NARROW("勉强可通行"),
    BLOCKED("不可通行"),
}

/** 三类边：part-of（拓扑）／placement（方位）／affordance（可做）。 */
internal enum class EdgeKind(val label: String) {
    PART_OF("属于"),
    PLACEMENT("位置"),
    AFFORDANCE("可做"),
}

/** 物件与空间的位置关系：在内／在上／在后。 */
internal enum class Placement(val label: String) {
    IN("在内"),
    ON("在上"),
    BEHIND("在后"),
}

/**
 * 可做项闭集五档。
 *
 * 为什么必须是枚举：动作判定按「要哪一条 affordance 边」查图，
 * 自由文本会让「可坐」与「能坐下」变成两条边、判定却只认其中一条。
 */
internal enum class Affordance(val label: String) {
    SIT("可坐"),
    CRAWL("可钻"),
    LEAN("可倚"),
    PLACE("可放"),
    PASS("可穿"),
}