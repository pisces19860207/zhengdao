// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百六十七批 · 角色索引（机器生成，供整书扫描，不许手改）。
//
// 生成规则写死：schema 版本 + slug + 逐角色 body 的 SHA-256（按 roleId 排序）+ mac。
// mac = SHA-256(canonical + 域分隔常量)，不含时钟/随机 ⇒ 两跑逐字一致。
// verify 重算 mac 并与磁盘逐字比对，且核 roleId 集合与真目录一致——手改任一处即红。
// 纯文本层：无 IO、无时钟、无随机；顶层声明全 internal（硬规七）。
package com.example.zhengdao.baopu.state.workscope

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

internal data class IndexEntry(val roleId: String, val sha256: String)

internal data class RoleIndex(val schema: String, val slug: String, val roles: List<IndexEntry>, val mac: String)

/** `_index.json` 的纯生成与验签。人不许手改：改了 mac 对不上，改了角色集合也对不上。 */
internal object WorkScopeIndex {

    const val SCHEMA = "zd-work-role-index-v1"
    private const val DOMAIN = "1167|work-scope|role-index|v1"
    private const val K_SCHEMA = "schema"
    private const val K_SLUG = "slug"
    private const val K_ROLES = "roles"
    private const val K_ROLE_ID = "roleId"
    private const val K_SHA = "sha256"
    private const val K_MAC = "mac"

    /** canonical 文本：字段顺序固定、roleId 排序，双跑逐字一致。 */
    fun canonical(slug: String, entries: List<IndexEntry>): String = buildString {
        append(SCHEMA).append('|').append(slug)
        entries.sortedBy { it.roleId }.forEach { append('|').append(it.roleId).append(':').append(it.sha256) }
    }

    /** mac：canonical + 域分隔常量 的 SHA-256 小写十六进制；零时钟零随机。 */
    fun mac(slug: String, entries: List<IndexEntry>): String = sha256(canonical(slug, entries) + "|" + DOMAIN)

    /** 生成落盘文本：两跑逐字一致，人可读但不可手改。 */
    fun render(slug: String, entries: List<IndexEntry>): String {
        val sorted = entries.sortedBy { it.roleId }
        val roles = sorted.joinToString(prefix = "[", postfix = "]") { e ->
            """{"$K_ROLE_ID":"${esc(e.roleId)}","$K_SHA":"${esc(e.sha256)}"}"""
        }
        return """{"$K_SCHEMA":"$SCHEMA","$K_SLUG":"${esc(slug)}","$K_ROLES":$roles,"$K_MAC":"${mac(slug, sorted)}"}"""
    }

    /**
     * 验签：解析成功 + schema 对 + slug 对 + mac 重算一致 + 角色集合与真目录一致，才过。
     * 任一处被手改（改 mac、改 roleId、加/删角色、改 slug）⇒ false。
     */
    fun verify(slug: String, json: String?, actual: List<IndexEntry>): Boolean {
        if (json.isNullOrEmpty()) return false
        val parsed = parse(json) ?: return false
        if (parsed.schema != SCHEMA || parsed.slug != slug) return false
        if (parsed.mac != mac(slug, parsed.roles)) return false
        return parsed.roles.sortedBy { it.roleId } == actual.sortedBy { it.roleId }
    }

    /** 解析：坏 JSON / 缺字段 / 表外 schema ⇒ null，绝不抛进主链。 */
    fun parse(json: String): RoleIndex? = runCatching {
        val o = org.json.JSONObject(json)
        val schema = o.optString(K_SCHEMA)
        val slug = o.optString(K_SLUG)
        val mac = o.optString(K_MAC)
        val arr = o.optJSONArray(K_ROLES) ?: return@runCatching null
        val roles = ArrayList<IndexEntry>()
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            val rid = e.optString(K_ROLE_ID)
            val sha = e.optString(K_SHA)
            if (rid.isEmpty() || sha.isEmpty()) continue
            roles += IndexEntry(rid, sha)
        }
        RoleIndex(schema, slug, roles, mac)
    }.getOrNull()

    /** 取一段文本的 SHA-256（小写十六进制）。 */
    fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun esc(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"")
}
