// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十批 · SNN 影子跨轮状态层（按账根 + 物类持有 ShadowNet 实例）。
//
// 跨轮保什么：神经元膜电位 V、自适应阈值 θ、不应期计数、上一步放电位 lastSpikes、
// 累计放电数 spikes——全部活在 [ShadowNet]/[LifNeuron] 实例里，同一账根同一物类下一轮
// 继续用同一个实例，不再每轮 `ShadowNet(zoneId)` 从零开始。
// 不保什么：拓扑（入边表）、权重、偏置——它们由 `Random(seed xor fnv1a(zoneId))` 确定性
// 生成，同一物类每轮逐边相同，随实例缓存即可，不跨进程落盘（v0 只做进程内跨轮）。
// 隔离：按账根绝对路径分桶；不同账根（不同记忆根）互不串状态。
package com.example.zhengdao.baopu.brain

import java.io.File

internal object ShadowCarry {

    private val byRoot = HashMap<String, HashMap<String, ShadowNet>>()

    private fun rootKey(root: File): String = root.absoluteFile.normalize().path

    /** 取（没有就建）该账根该物类的影子网；同一实例跨轮复用 ⇒ 状态延续。 */
    fun netFor(root: File, zoneId: String): ShadowNet = synchronized(this) {
        byRoot.getOrPut(rootKey(root)) { HashMap() }.getOrPut(zoneId) { ShadowNet(zoneId) }
    }

    /** 该账根当前持有的物类数（读数行/测试用）。 */
    fun heldZones(root: File): Int = synchronized(this) { byRoot[rootKey(root)]?.size ?: 0 }

    /** 测试收尾：清空进程内全部跨轮状态。 */
    fun resetForTest() {
        synchronized(this) { byRoot.clear() }
    }
}
