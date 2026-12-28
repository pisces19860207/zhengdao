// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百四十八批 · R5 故障注入用的**真 SharedPreferences 接口实现**。
// 为什么不是"纯内存回执计算器"：这条测试要真的走 ProviderPrefs.saveKeyPool →
// commitPut → commitOn → editor.commit() 的调用链，只有把真接口的实现塞进注入缝，
// 才能让"密文 commit 返回 false"这件事在真实链路上发生（F3：只测计算器 ⇒ 红）。
// 本类实现 android.content.SharedPreferences 与 Editor 的全部方法；commit 由可控开关决定，
// 而且 commit=false 时**真的不写 map**，忠实复刻磁盘写失败的语义。
package com.example.zhengdao.baopu

import android.content.SharedPreferences

/**
 * 可控 commit 的真 SP 接口实现（JVM 单测专用，不进生产）。
 *
 * @param failKeys 这些键的 commit 返回 false 且不落盘；其余键正常落盘。
 *   `@` 前缀无特殊含义，就是键名精确匹配，便于注入"只让密文格写失败、明文格正常"这类分态。
 */
internal class KeySaveSpFake(
    private val failKeys: Set<String> = emptySet(),
    /** 模拟真 SharedPreferences：磁盘 commit 失败后，进程内 map 可能已经被修改。 */
    private val updateMemoryWhenCommitFails: Boolean = false,
) : SharedPreferences {

    private val map = java.util.concurrent.ConcurrentHashMap<String, Any>()
    /** 每次 editor.commit() 的返回值记录，便于断言"真的走到了 commit"。 */
    val commitLog = mutableListOf<Pair<String, Boolean>>()

    fun putDirect(key: String, value: String) { map[key] = value }
    fun getDirect(key: String): String? = map[key] as? String

    override fun edit(): SharedPreferences.Editor = EditorImpl()

    override fun getAll(): MutableMap<String, *> = HashMap(map)
    override fun contains(key: String): Boolean = map.containsKey(key)
    override fun getString(key: String, defValue: String?): String? = map[key] as? String ?: defValue
    override fun getInt(key: String, defValue: Int): Int = (map[key] as? Number)?.toInt() ?: defValue
    override fun getLong(key: String, defValue: Long): Long = (map[key] as? Number)?.toLong() ?: defValue
    override fun getFloat(key: String, defValue: Float): Float = (map[key] as? Number)?.toFloat() ?: defValue
    override fun getBoolean(key: String, defValue: Boolean): Boolean = (map[key] as? Boolean) ?: defValue
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? =
        (map[key] as? Set<String>)?.toMutableSet() ?: defValues
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    private inner class EditorImpl : SharedPreferences.Editor {
        private val pending = LinkedHashMap<String, Any?>()
        private val removes = LinkedHashSet<String>()

        override fun putString(key: String, value: String?): SharedPreferences.Editor {
            if (value == null) removes += key else { pending[key] = value; removes -= key }
            return this
        }
        override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor {
            if (values == null) removes += key else { pending[key] = values.toSet(); removes -= key }
            return this
        }
        override fun putInt(key: String, value: Int): SharedPreferences.Editor { pending[key] = value; removes -= key; return this }
        override fun putLong(key: String, value: Long): SharedPreferences.Editor { pending[key] = value; removes -= key; return this }
        override fun putFloat(key: String, value: Float): SharedPreferences.Editor { pending[key] = value; removes -= key; return this }
        override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor { pending[key] = value; removes -= key; return this }
        override fun remove(key: String): SharedPreferences.Editor { removes += key; pending -= key; return this }
        override fun clear(): SharedPreferences.Editor { pending.clear(); removes.addAll(map.keys); return this }

        override fun commit(): Boolean {
            // 真语义：任一 pending/remove 键命中 failKeys ⇒ 整次 commit 失败、一个字都不落盘。
            val touched = pending.keys + removes
            if (touched.any { it in failKeys }) {
                if (updateMemoryWhenCommitFails) {
                    removes.forEach { map.remove(it) }
                    pending.forEach { (k, v) -> if (v != null) map[k] = v }
                }
                touched.forEach { commitLog += it to false }
                return false
            }
            removes.forEach { map.remove(it) }
            pending.forEach { (k, v) -> if (v != null) map[k] = v }
            touched.forEach { commitLog += it to true }
            return true
        }
        // JVM 单测不跑 apply（生产路径一律 commit）；给个同步实现免得接口编译不过。
        override fun apply() { commit() }
    }
}
