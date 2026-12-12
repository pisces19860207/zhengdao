// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百二十六批 · facts 消费侧的唯一门（三态读数）。
//
// 病根：`AnatomyZones.load` 读不到文件就抛/抛不出来就空表，消费侧于是把两种完全不同的处境
// 说成同一句话——「资料缺失」：
//   · 冷启抢跑（install 还在后台跑）⇒ 其实一会儿就有；
//   · 真缺（已就绪，文件就是不在了）⇒ 才是缺。
// 这一层的唯一职责就是**先问供给相位，再看文件**，把三态分开给出去：
//   READY ⇒ 读到了；PROVISIONING/FAILED ⇒ UNAVAILABLE（不许崩、不许说缺）；
//   已就绪但文件不在/解析不过 ⇒ MISSING（真的缺/真的坏）。
//
// 顶层声明全 internal（硬规七）：公开面零变化。
package com.example.zhengdao.baopu.facts

import com.example.zhengdao.baopu.body.AnatomyZone
import com.example.zhengdao.baopu.body.AnatomyZones
import java.io.File

/** 消费侧唯一门（全 internal，只服务 :app）。 */
internal object FactsGate {

    /** 三态读数。UNAVAILABLE 与 MISSING 是**两件事**：前者是「还没好」，后者是「真缺/真坏」。 */
    sealed class ZonesRead {
        data class Ready(val zones: List<AnatomyZone>) : ZonesRead()

        /** 没供给完／供给失败——**不许**当缺文件，也不许崩。 */
        data class Unavailable(val reason: String) : ZonesRead()

        /** 已就绪但文件不在或解析不过——这才是真缺/真坏。 */
        data class Missing(val detail: String) : ZonesRead()
    }

    const val NOT_READY: String = "资料还没供给完"
    const val SUPPLY_FAILED: String = "内置资料供给失败"
    const val MISSING_FILE: String = "已就绪但文件不在"
    private const val PARSE_FAILED: String = "已就绪但解析失败："

    /**
     * 读 13 区词表。
     *
     * [readiness]／[read] 可注入：生产用 [FactsBundle.readinessFor] 与真读盘；用例据此喂
     * 「人为延迟 install」「文件损坏」两类负例，不必起 Android。
     */
    fun zones(
        root: File,
        readiness: (File) -> FactsBundle.Readiness = FactsBundle::readinessFor,
        read: (File) -> String = { it.readText(Charsets.UTF_8) },
    ): ZonesRead {
        when (readiness(root)) {
            FactsBundle.Readiness.PROVISIONING -> return ZonesRead.Unavailable(NOT_READY)
            FactsBundle.Readiness.FAILED -> return ZonesRead.Unavailable(SUPPLY_FAILED)
            FactsBundle.Readiness.READY -> Unit
        }
        val file = File(root, AnatomyZones.REL_PATH)
        if (!file.isFile) return ZonesRead.Missing(MISSING_FILE)
        // 用 parse 而不是 load：load 是「唯一加载口」的既有口径（源码闸钉住），
        // 这里只要「把读到的文本解析成 13 区」，失败归 MISSING 而不是抛给界面。
        return runCatching { ZonesRead.Ready(AnatomyZones.parse(read(file))) }
            .getOrElse { ZonesRead.Missing(PARSE_FAILED + it.javaClass.simpleName) }
    }

    /** 一句话读数（null＝就绪且读到了）：给回执/界面用，三态各说各的。 */
    fun noteOf(read: ZonesRead): String? = when (read) {
        is ZonesRead.Ready -> null
        is ZonesRead.Unavailable -> read.reason
        is ZonesRead.Missing -> read.detail
    }
}
