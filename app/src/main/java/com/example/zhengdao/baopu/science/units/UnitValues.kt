// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百八十一批 · 单位值类型：薄包装，与 UnitSystem 直连公式一一对应。
// 口径：981 **不重命名任何既有字段**（radiusMm/heightCm 照旧）——本文件是给后续批次
// 逐步收口用的值类型；包装/拆包零拷贝（@JvmInline），换算逐位走 UnitSystem 同一条公式。
//
// 零 android import：本包只依赖 Kotlin 标准库。
package com.example.zhengdao.baopu.science.units

/** 毫米（form 三件 GenitalModel 的 radiusMm/axialFromMm 等字段口径）。 */
@JvmInline value class Millimeters(val value: Double) {
    fun toCm(): Centimeters = Centimeters(UnitSystem.mmToCm(value))
    fun toM(): Meters = Meters(UnitSystem.mmToM(value))
    fun toUnit(): Unit = Unit.MILLIMETER
}

/** 厘米（HeightField/BodyFrame 的 centerCm/heightCm 口径）。 */
@JvmInline value class Centimeters(val value: Double) {
    fun toMm(): Millimeters = Millimeters(UnitSystem.cmToMm(value))
    fun toM(): Meters = Meters(UnitSystem.cmToM(value))
    fun toUnit(): Unit = Unit.CENTIMETER
}

/** 米。 */
@JvmInline value class Meters(val value: Double) {
    fun toCm(): Centimeters = Centimeters(UnitSystem.mToCm(value))
    fun toMm(): Millimeters = Millimeters(UnitSystem.mToMm(value))
    fun toUnit(): Unit = Unit.METER
}

/** 克。 */
@JvmInline value class Grams(val value: Double) {
    fun toKg(): Kilograms = Kilograms(UnitSystem.gToKg(value))
    fun toUnit(): Unit = Unit.GRAM
}

/** 千克（BodyFrame 的 weightKg 口径）。 */
@JvmInline value class Kilograms(val value: Double) {
    fun toG(): Grams = Grams(UnitSystem.kgToG(value))
    fun toUnit(): Unit = Unit.KILOGRAM
}

/** 度（Flexibility/curvature_deg 口径）。 */
@JvmInline value class Degrees(val value: Double) {
    fun toRad(): Radians = Radians(UnitSystem.degToRad(value))
    fun toUnit(): Unit = Unit.DEGREE
}

/** 弧度。 */
@JvmInline value class Radians(val value: Double) {
    fun toDeg(): Degrees = Degrees(UnitSystem.radToDeg(value))
    fun toUnit(): Unit = Unit.RADIAN
}
