// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百一十七批 · 外发花费账本的 prefs 落盘（上限＋usage 账本同一份 JSON）。
// 第一千五百批 · 改同步 commit＋写后读回校验：失败抛出，绝不用异步 apply 吞失败、先改内存。
//
// 为什么落 prefs 不进 BaopuDb：上限与 usage 都是低频小数据，进库表就要动 VERSION 与迁移，
// 本单边界不许碰库版本（与 630 McpBudgetPrefs 同一条红线）。存的是单位数、动作名、备注，
// 没有提示词、没有图片、没有 Key。
package com.example.zhengdao.baopu.spend

import android.content.Context
import android.content.SharedPreferences

internal class PrefsSpendBudgetStorage(
    private val prefs: SharedPreferences,
) : SpendBudgetStorage {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE),
    )

    override fun read(): String? = prefs.getString(KEY, null)

    override fun write(json: String) {
        // 不能只看读回：SharedPreferences 写盘失败时内存也可能已经更新，读回仍是新值。
        // 这里必须拿 editor.commit() 的布尔返回值，失败立刻抛给账本整体回滚。
        if (!commitOn(prefs.edit(), KEY, json)) {
            throw IllegalStateException("外发花费账本写盘失败")
        }
        if (prefs.getString(KEY, null) != json) {
            throw IllegalStateException("外发花费账本写盘后读回不一致")
        }
    }

    /** 单独交给 helper 做 put＋commit，避开 KTX `edit {}` 把 commit 换成丢弃布尔的建议。 */
    private fun commitOn(editor: SharedPreferences.Editor, key: String, value: String): Boolean {
        editor.putString(key, value)
        return editor.commit()
    }

    companion object {
        const val FILE = "baopu_spend"

        private const val KEY = "budget"
    }
}
