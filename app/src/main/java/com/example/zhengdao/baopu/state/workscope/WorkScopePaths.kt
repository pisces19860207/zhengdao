// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百六十七批 · 设定作用域（按作品/卡隔离）——路径层。
//
// 三层落点（工作区 → 作品 → 角色）：
//   抱朴记忆/作品/<slug>/外观描述.json
//   抱朴记忆/作品/<slug>/角色/<roleId>/身体.json   （每人一文件）
//   抱朴记忆/作品/<slug>/角色/_index.json          （机器生成，不许手改）
// 旧路径 抱朴记忆/校准/外观描述.json 按「未归作品」读，并给可迁移回执。
//
// 三条铁律在本层的落点：
//   ① 作用域是作品不是工作区 —— [isUnderWork] 用带尾斜杠的前缀比对，越界即拒；
//   ② 身体数据同域 —— [bodyRel] 只从已校验的 slug 拼，不接任何外部 rel；
//   ③ 无作品上下文只读未归作品 —— [LEGACY_SPEC] 是 slug 为空时的唯一落点，不扫 作品/。
//
// 纯字符串层：零 IO、零时钟、零随机；顶层声明全 internal（硬规七，公开面零变化）。
package com.example.zhengdao.baopu.state.workscope

/** 作用域三层的相对路径构造与校验。纯函数，JVM 直测。 */
internal object WorkScopePaths {

    /**
     * 作品根（整根一个常量，**不写裸「作品」字面量**）：
     * `NovelChapterWriteTest.映射表只有一处` 规定裸 `"作品"` 只许出现在 `NovelPaths.kt`——
     * 那是小说正文真源 `作品/<书名>/`（顶层）。本根在 `抱朴记忆/` 下，管的是按作品隔离的
     * 外观/身体数据，与 NovelPaths 是**两棵不同的树**，所以既不能复用它的 `SOURCE_ROOT`
     * （语义不同），也不能把本文件搬到 `agent/tools/`（会让 `state/casting/CastingCardSource`
     * 反过来 import `agent`，造成依赖倒挂）。这里写成整根 `抱朴记忆/作品` 即可：既守住
     * 「裸作品字面量只有一处」，又零依赖（只 choreography 字符串）。
     */
    const val WORK_ROOT = "抱朴记忆/作品"
    const val ROLE_DIR = "角色"
    const val SPEC_NAME = "外观描述.json"
    const val BODY_NAME = "身体.json"
    const val INDEX_NAME = "_index.json"

    /** 旧路径＝未归作品。slug 为空时唯一可读的设定文件。 */
    const val LEGACY_SPEC = "抱朴记忆/校准/外观描述.json"

    /** 索引里保留的 roleId 名字，角色 id 不许取它（避免 角色/_index.json 与身体文件撞名）。 */
    const val RESERVED_ROLE_ID = "_index"

    private const val MAX_ID = 64

    /** 作品目录：抱朴记忆/作品/<slug>。入参必须先过 [validSlug]。 */
    fun workDir(slug: String): String = "$WORK_ROOT/$slug"

    /** 作品设定：抱朴记忆/作品/<slug>/外观描述.json。 */
    fun specRel(slug: String): String = "${workDir(slug)}/$SPEC_NAME"

    /** 角色身体：抱朴记忆/作品/<slug>/角色/<roleId>/身体.json。 */
    fun bodyRel(slug: String, roleId: String): String = "${workDir(slug)}/$ROLE_DIR/$roleId/$BODY_NAME"

    /** 角色目录：抱朴记忆/作品/<slug>/角色/<roleId>。 */
    fun roleDir(slug: String, roleId: String): String = "${workDir(slug)}/$ROLE_DIR/$roleId"

    /** 机器索引：抱朴记忆/作品/<slug>/角色/_index.json。 */
    fun indexRel(slug: String): String = "${workDir(slug)}/$ROLE_DIR/$INDEX_NAME"

    /**
     * slug 归一校验：空 / `.` / `..` / 含斜杠 / 反斜杠 / 绝对路径 / 控制字符 / 超长 ⇒ null。
     * 汉字、字母、数字、下划线、连字符保留；其余折成下划线后仍需非空。
     */
    fun validSlug(raw: String?): String? = normalizeId(raw)

    /** roleId 校验：规则同 slug，另拒保留名 [RESERVED_ROLE_ID]。 */
    fun validRoleId(raw: String?): String? {
        val id = normalizeId(raw) ?: return null
        if (id == RESERVED_ROLE_ID) return null
        return id
    }

    /**
     * 作用域闸：rel 必须落在 `抱朴记忆/作品/<slug>/` 前缀内。
     * 带尾斜杠比对——`/作品/abc` 不会命中 `/作品/abcd`；同时拒绝任何 `..` 段与反斜杠。
     */
    fun isUnderWork(rel: String, slug: String): Boolean {
        val s = validSlug(slug) ?: return false
        if (rel.contains('\\') || rel.contains("..") || rel.startsWith("/")) return false
        val r = rel.replace('\\', '/')
        return r.startsWith("${workDir(s)}/")
    }

    /** 未归作品回执：提示可迁移，目标形状写死，迁移需确认且不删原文件。 */
    fun unassignedReceipt(): String =
        "未归作品：读到 $LEGACY_SPEC。可迁移到 $WORK_ROOT/<slug>/$SPEC_NAME（需确认；迁移不删原文件）。"

    private fun normalizeId(raw: String?): String? {
        if (raw == null) return null
        val t = raw.trim()
        if (t.isEmpty() || t.length > MAX_ID) return null
        if (t == "." || t == "..") return null
        if (t.contains('/') || t.contains('\\') || t.contains("..")) return null
        if (t.any { it.isISOControl() }) return null
        val folded = buildString(t.length) {
            t.forEach { ch ->
                val ok = ch.isLetterOrDigit() || ch == '_' || ch == '-'
                append(if (ok) ch else '_')
            }
        }
        return folded.ifEmpty { null }
    }
}
