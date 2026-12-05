// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百六十七批 · 作用域闸（三条铁律的判定核心）。
//
// 四态：IN_SCOPE（作品域内）· REJECTED（跨作品/非法，一律拒）·
// UNASSIGNED（无作品上下文，只读未归作品）· ABSENT（域内但文件缺）。
// 判定纯函数：不建目录、不读盘、不写盘；文件存在性由 Store 层另判。
// 顶层声明全 internal（硬规七）。
package com.example.zhengdao.baopu.state.workscope

/** 作用域判定四态。 */
internal enum class ScopeVerdict { IN_SCOPE, REJECTED, UNASSIGNED, ABSENT }

/** 一次作用域判定的结果。唯一出口 [line] 只给状态与理由，不泄露身体数值。 */
internal data class ScopeDecision(
    val verdict: ScopeVerdict,
    val rel: String?,
    val reason: String,
) {
    fun line(): String = "作用域=${verdict.name} 落点=${rel ?: "-"} 理由=$reason"
}

/**
 * 作用域闸。三条铁律在判定层的落点：
 *   ① 作用域是作品不是工作区——[rel] 必须落在 `抱朴记忆/作品/<slug>/` 前缀内；
 *   ② 身体数据同域——本闸只认同一个 [slug]，[rel] 里混进别的作品即 REJECTED；
 *   ③ 无作品上下文——[slug] 空 ⇒ UNASSIGNED 指向旧路径，绝不指向任何 作品/ 路径。
 */
internal object WorkScopeGate {

    /** slug 空 ⇒ 未归作品；slug 非法 ⇒ 拒；rel 越界 ⇒ 拒；否则域内。 */
    fun decide(slug: String?, rel: String?): ScopeDecision {
        val s = slug?.trim()
        if (s.isNullOrEmpty()) {
            return ScopeDecision(
                ScopeVerdict.UNASSIGNED,
                WorkScopePaths.LEGACY_SPEC,
                "无作品上下文，只读未归作品（不扫任何作品目录）",
            )
        }
        val valid = WorkScopePaths.validSlug(s)
            ?: return ScopeDecision(ScopeVerdict.REJECTED, null, "作品标识非法：$s")
        if (rel.isNullOrEmpty()) {
            return ScopeDecision(ScopeVerdict.REJECTED, null, "缺相对路径，无法判定作品域")
        }
        if (!WorkScopePaths.isUnderWork(rel, valid)) {
            return ScopeDecision(ScopeVerdict.REJECTED, rel, "跨作品拒绝：作品[$valid] 不得读落在域外的 $rel")
        }
        return ScopeDecision(ScopeVerdict.IN_SCOPE, rel, "作品[$valid] 域内")
    }

    /** 作品设定相对路径（先过闸再拼，双保险）；slug 空 ⇒ 未归作品旧路径。 */
    fun specRel(slug: String?): String? {
        val s = slug?.trim()
        if (s.isNullOrEmpty()) return WorkScopePaths.LEGACY_SPEC
        val valid = WorkScopePaths.validSlug(s) ?: return null
        val rel = WorkScopePaths.specRel(valid)
        return rel.takeIf { decide(valid, it).verdict == ScopeVerdict.IN_SCOPE }
    }

    /** 角色身体相对路径（先过闸再拼）；slug 空 ⇒ null（宁 absent，不跨书取）。 */
    fun bodyRel(slug: String?, roleId: String?): String? {
        val s = slug?.trim()
        if (s.isNullOrEmpty()) return null
        val valid = WorkScopePaths.validSlug(s) ?: return null
        val rid = WorkScopePaths.validRoleId(roleId) ?: return null
        val rel = WorkScopePaths.bodyRel(valid, rid)
        return rel.takeIf { decide(valid, it).verdict == ScopeVerdict.IN_SCOPE }
    }

    /** 索引相对路径；slug 空 ⇒ null。 */
    fun indexRel(slug: String?): String? {
        val s = slug?.trim()
        if (s.isNullOrEmpty()) return null
        val valid = WorkScopePaths.validSlug(s) ?: return null
        val rel = WorkScopePaths.indexRel(valid)
        return rel.takeIf { decide(valid, it).verdict == ScopeVerdict.IN_SCOPE }
    }
}
