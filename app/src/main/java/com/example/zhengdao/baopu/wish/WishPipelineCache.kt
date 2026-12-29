// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百零五批 · 许愿流水线缓存的**工作区作用域**。
//
// 旧形状（516）：`WishFlow` 里一颗进程级 `WishPipeline?`，构造时把当时的工作区根
// 捏进 `WishIOWiring.ports` 的闭包；之后不管工作区切到哪儿都复用同一份，切到 B 后
// 流水线仍往 A 的根里落账、落草稿、转正。本件把缓存收成「按当前规范工作区根分键」：
//   · 键 = [FilePolicy.rootKey]（与读侧搜索/授权账本同一把规范化：canonical 绝对路径）；
//   · 同键复用（保住缓存收益：同一工作区反复调用只装配一次）；
//   · 换键重建（切到 B 必得 B 的流水线；切回 A 得到的是对应当前 A 的流水线，不残留 B）；
//   · 只留一槽：工作区是进程级设置，同一时刻只有一个当前工作区；单槽有界，不随用户
//     选过的文件夹无限增长。
// 并发：先读 @Volatile 槽位快路径；未命中在锁内二次判键并完成构造，别的工作区不会
// 取到本工作区的实例。
package com.example.zhengdao.baopu.wish

import com.example.zhengdao.baopu.FilePolicy
import java.io.File

internal class WishPipelineCache(
    private val keyResolver: (File) -> String = { FilePolicy.rootKey(it) },
) {
    private data class Slot(val key: String, val pipeline: WishPipeline)

    @Volatile private var slot: Slot? = null

    /** 某工作区的缓存键（只读回显/测试用；与内部判定同一把）。 */
    fun keyOf(workspace: File): String = keyResolver(workspace)

    /**
     * 取 [workspace] 对应的流水线：键相同复用旧实例，键不同用 [create] 重建并替换槽位。
     * [create] 在锁内执行，保证同键并发只构造一份。
     */
    fun getOrCreate(workspace: File, create: (File) -> WishPipeline): WishPipeline {
        val key = keyResolver(workspace)
        slot?.let { if (it.key == key) return it.pipeline }
        synchronized(this) {
            slot?.let { if (it.key == key) return it.pipeline }
            val created = create(workspace)
            slot = Slot(key, created)
            return created
        }
    }

    /** 清空槽位（测试/诊断用；生产换工作区靠键不匹配自然重建，不主动调）。 */
    internal fun clear() {
        synchronized(this) { slot = null }
    }
}
