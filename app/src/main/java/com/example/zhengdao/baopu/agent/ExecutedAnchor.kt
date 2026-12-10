// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一百二百八十六批 · 执行锚三态（探针 1285 实证：批准执行后、清库前的崩溃窗口会再执行一遍）。
// 本文件全 internal ⇒ 公开面零变化（978 先例），硬规七无需登记。
package com.example.zhengdao.baopu.agent

import com.example.zhengdao.baopu.PendingRow

/**
 * pending 行的执行状态（**只看库里落了什么，不猜执行结果**）。
 *
 * 三态的分界线是两格锚：
 * - [NOT_EXECUTED]：两格都空 ⇒ 这张卡还没进过执行；恢复时**可以**走批准执行。
 * - [EXECUTED_UNKNOWN]：`executedAt` 有、`verifiedAt` 空 ⇒ 已经落了「我要执行」，
 *   但进程在执行中（或返回前）没了，结果无人核对。恢复时**不许重做**——
 *   「宁可标未知，不许重做」，因为这条老指令可能已经改了盘，再跑一遍就是二次落盘。
 * - [EXECUTED_VERIFIED]：两格都有 ⇒ 执行流程正常返回并核对过，同样**不许重做**。
 *
 * 为什么「未知」不能并进「未执行」：那正是 1285 探针抓到的病根——崩溃窗口里
 * pending 行还在、执行锚还没落，恢复逻辑只认「行在不在」就会把已经执行过的再跑一遍。
 */
internal enum class ExecState {
    NOT_EXECUTED,
    EXECUTED_UNKNOWN,
    EXECUTED_VERIFIED,
}

/**
 * 执行锚的三态判定（纯函数、零副作用、可 JVM 直测）。
 *
 * 判定只读 [PendingRow] 的两格锚；既不查账本、不查文件、也不看进程内存——
 * 进程都没了，那些都不作数，只有落了盘的两格是真值。
 */
internal object ExecutedAnchor {

    /** 库行 → 三态。先判核对锚再判执行锚：`verifiedAt` 有值时 `executedAt` 必有值。 */
    fun stateOf(row: PendingRow): ExecState = when {
        row.verifiedAt != null -> ExecState.EXECUTED_VERIFIED
        row.executedAt != null -> ExecState.EXECUTED_UNKNOWN
        else -> ExecState.NOT_EXECUTED
    }

    /**
     * 恢复时能不能执行这一行：**只有「未执行」能**。
     *
     * null（没有 pending）也判 false——没有行就不该变出一次执行；
     * 两个已执行态一律 false，宁可把结果留在未知，也不拿二次执行去赌。
     */
    fun shouldExecute(row: PendingRow?): Boolean =
        row != null && stateOf(row) == ExecState.NOT_EXECUTED

    /** 恢复卡要不要出给人工点：**与 [shouldExecute] 同一口径**，避免两处判反。 */
    fun shouldRestoreCard(row: PendingRow?): Boolean = shouldExecute(row)

    /** 一句话人话（日志与「能看出它执行过」的读数行都用这一句，不许别处另编）。 */
    fun lineOf(state: ExecState): String = when (state) {
        ExecState.NOT_EXECUTED -> "未执行：可以继续批准执行"
        ExecState.EXECUTED_UNKNOWN -> "已执行（结果未知）：不重复执行"
        ExecState.EXECUTED_VERIFIED -> "已执行（已核对）：不重复执行"
    }
}
