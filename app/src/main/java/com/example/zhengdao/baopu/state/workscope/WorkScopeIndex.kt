// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百六十七批 · 角色索引（机器生成，供整书扫描，不许手改）。
//
// 生成规则写死：schema 版本 + slug + 逐角色 body 的 SHA-256（按 roleId 排序）+ checksum。
// checksum = SHA-256(canonical + 域分隔常量)；公开规则、无密钥、不含时钟/随机 ⇒ 两跑逐字一致。
// 第一千二百零四批：旧字段名 mac 误导成带密钥的 MAC，实为公开规则算的摘要 ⇒
// 改名 checksum（兼容读旧名 mac）。安全边界写死：**能防误改，不能防有意重算**——
// 知道规则的人可以自己重算一份对得上的索引，所以它不是信任凭据，只防手滑。
// verify 重算 checksum 并与磁盘逐字比对，且核 roleId 集合与真目录一致——手改任一处即红。
// 纯文本层：无 IO、无时钟、无随机；顶层声明全 internal（硬规七）。
package com.example.zhengdao.baopu.state.workscope

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

internal data class IndexEntry(val roleId: String, val sha256: String)

internal data class RoleIndex(val schema: String, val slug: String, val roles: List<IndexEntry>, val checksum: String)

/** `_index.json` 的纯生成与校验（非认证）。人不许手改：改了 checksum 对不上，改了角色集合也对不上。 */
internal object WorkScopeIndex {

    const val SCHEMA = "zd-work-role-index-v1"
    private const val DOMAIN = "1167|work-scope|role-index|v1"
    private const val K_SCHEMA = "schema"
    private const val K_SLUG = "slug"
    private const val K_ROLES = "roles"
    private const val K_ROLE_ID = "roleId"
    private const val K_SHA = "sha256"
    private const val K_CHECKSUM = "checksum"
    private const val K_LEGACY_CHECKSUM = "mac"

    /** canonical 文本：字段顺序固定、roleId 排序，双跑逐字一致。 */
    fun canonical(slug: String, entries: List<IndexEntry>): String = buildString {
        append(SCHEMA).append('|').append(slug)
        entries.sortedBy { it.roleId }.forEach { append('|').append(it.roleId).append(':').append(it.sha256) }
    }

    /** checksum：canonical + 域分隔常量 的 SHA-256 小写十六进制；零时钟零随机、无密钥。 */
    fun checksum(slug: String, entries: List<IndexEntry>): String =
        sha256(canonical(slug, entries) + "|" + DOMAIN)

    /** 生成落盘文本：两跑逐字一致，人可读但不可手改；新名 checksum，不再写 mac。 */
    fun render(slug: String, entries: List<IndexEntry>): String {
        val sorted = entries.sortedBy { it.roleId }
        val roles = sorted.joinToString(prefix = "[", postfix = "]") { e ->
            """{"$K_ROLE_ID":"${esc(e.roleId)}","$K_SHA":"${esc(e.sha256)}"}"""
        }
        return """{"$K_SCHEMA":"$SCHEMA","$K_SLUG":"${esc(slug)}","$K_ROLES":$roles,"$K_CHECKSUM":"${checksum(slug, sorted)}"}"""
    }

    /**
     * 校验（非认证）：解析成功 + schema 对 + slug 对 + checksum 重算一致 + 角色集合与真目录一致，才过。
     * 任一处被手改（改 checksum、改 roleId、加/删角色、改 slug）⇒ false。
     * 只防误改：重算规则公开，有意重算一份对得上的索引可以骗过本闸，别当凭据用。
     */
    fun verify(slug: String, json: String?, actual: List<IndexEntry>): Boolean {
        if (json.isNullOrEmpty()) return false
        val parsed = parse(json) ?: return false
        if (parsed.schema != SCHEMA || parsed.slug != slug) return false
        if (parsed.checksum != checksum(slug, parsed.roles)) return false
        return parsed.roles.sortedBy { it.roleId } == actual.sortedBy { it.roleId }
    }

    /**
     * 解析：坏 JSON / 缺字段 / 表外 schema ⇒ null，绝不抛进主链。
     * 兼容读旧名：优先 checksum，缺失/空时回退 mac（1204 改名，老索引不失效）。
     */
    fun parse(json: String): RoleIndex? = runCatching {
        val o = org.json.JSONObject(json)
        val schema = o.optString(K_SCHEMA)
        val slug = o.optString(K_SLUG)
        val checksum = o.optString(K_CHECKSUM).ifEmpty { o.optString(K_LEGACY_CHECKSUM) }
        val arr = o.optJSONArray(K_ROLES) ?: return@runCatching null
        val roles = ArrayList<IndexEntry>()
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            val rid = e.optString(K_ROLE_ID)
            val sha = e.optString(K_SHA)
            if (rid.isEmpty() || sha.isEmpty()) continue
            roles += IndexEntry(rid, sha)
        }
        RoleIndex(schema, slug, roles, checksum)
    }.getOrNull()

    /** 取一段文本的 SHA-256（小写十六进制）。 */
    fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun esc(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"")
}
