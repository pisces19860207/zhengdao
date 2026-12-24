// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百一十七批 · 外发花费账本的 prefs 落盘（上限＋usage 账本同一份 JSON）。
//
// 为什么落 prefs 不进 BaopuDb：上限与 usage 都是低频小数据，进库表就要动 VERSION 与迁移，
// 本单边界不许碰库版本（与 630 McpBudgetPrefs 同一条红线）。存的是单位数、动作名、备注，
// 没有提示词、没有图片、没有 Key。
package com.example.zhengdao.baopu.spend

import android.content.Context
import androidx.core.content.edit

internal class PrefsSpendBudgetStorage(context: Context) : SpendBudgetStorage {

    private val prefs = context.applicationContext
        .getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override fun read(): String? = prefs.getString(KEY, null)

    override fun write(json: String) {
        // 仓内统一用 core-ktx 的 edit {}（默认 apply），避开 lint 的 ApplySharedPref / UseKtx。
        prefs.edit { putString(KEY, json) }
    }

    companion object {
        const val FILE = "baopu_spend"

        private const val KEY = "budget"
    }
}