// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第五百一十批 · 许愿流水线接线层：把既有零件接进 WishPorts。
// 不新造引擎/沙盒——技能走 SkillAutoWrite/SkillStore，试跑走 RehearsalRunner，
// 内容走 OutputCitationGate，小说走 NovelProjectStore。
// 本件只提供工厂函数；装配点归 BaopuRuntime（与 SkillTools.spec 同层）。
package com.example.zhengdao.baopu.wish

import com.example.zhengdao.baopu.PersonaFiles
import com.example.zhengdao.baopu.SkillAudit
import com.example.zhengdao.baopu.SkillAutoOutcome
import com.example.zhengdao.baopu.SkillAutoWrite
import com.example.zhengdao.baopu.SkillPromote
import com.example.zhengdao.baopu.SkillProposal
import com.example.zhengdao.baopu.SkillRules
import com.example.zhengdao.baopu.SkillScope
import com.example.zhengdao.baopu.SkillStore
import com.example.zhengdao.baopu.SkillWriteResult
import com.example.zhengdao.baopu.science.time.RealClock
import java.io.File

/** 技能产物的接线工厂（③草稿＋⑥转正/回滚；④试跑由调用方构造 RehearsalPlan）。 */
internal object WishWiring {

    /** ③ 草稿：走 SkillAutoWrite.tryAutoWrite（draft=true，不进生产）。 */
    fun skillWriteDraft(
        projectRoot: File,
        globalRoot: File,
        personaFiles: PersonaFiles,
        stamp: String,
    ): (WishContext, String) -> Boolean = { ctx, body ->
        writeDraft(ctx, projectRoot, globalRoot, personaFiles, stamp, body)
    }

    /** ⑥ 转正：canPromote 闸＋备份＋改头＋审计（与 SkillTools.lifecycle 同口径）。 */
    fun skillPromote(projectRoot: File, personaFiles: PersonaFiles, stamp: String): (WishContext) -> Boolean = { ctx ->
        promoteSkill(ctx, projectRoot, stamp)
    }

    /** ⑥ 回滚：走 SkillAutoWrite.undoAutoWrite（改名 .deleted-*，不真删）。 */
    fun skillRollback(projectRoot: File, personaFiles: PersonaFiles, stamp: String): (WishContext, String) -> Boolean = { ctx, _ ->
        rollbackSkill(ctx, projectRoot, personaFiles, stamp)
    }

    /**
     * ③ 真写草稿。名字必须先过 `sanitizeName`：`SkillWritePolicy` 的 NAME_CONFLICT 否决比对的是
     * `sanitizeName(p.name) != p.name.trim()`，直接把许愿原话当名字递进去 ⇒ 原文里的空格／标点
     * 一律命中否决 ⇒ 每次都是 NeedsConfirm，草稿一条也落不下去。转正／回滚找的是净化后的目录名，
     * 三条路必须同一个口径，否则写进去的和找不到的不是同一条。
     */
    private fun writeDraft(
        ctx: WishContext,
        projectRoot: File,
        globalRoot: File,
        personaFiles: PersonaFiles,
        stamp: String,
        body: String,
    ): Boolean {
        val name = skillName(ctx.wishText) ?: return false
        val proposal = SkillProposal(
            scope = SkillScope.PROJECT,
            name = name,
            body = body,
            reason = "许愿流水线 #${ctx.wishId}",
            draft = true,
        )
        val outcome = SkillAutoWrite.tryAutoWrite(proposal, projectRoot, globalRoot, personaFiles, stamp)
        return outcome is SkillAutoOutcome.Written
    }

    /**
     * 1499 · 技能转正的两步事务（正式正文＋技能审计账）。
     *
     * 改前：`runCatching { … }.isSuccess` 把 [SkillPromote.auditPromote] 的 Boolean 丢了——
     * 正文写成了、审计没写成也对外返回 true，且重试时备份同名 `copyTo(overwrite=false)`
     * 会再炸一次。现在按 [WishPromoteTx] 冻结落点、逐步落凭据：
     *   ① 正文写失败／备份路径被占 ⇒ 直接 false，不落审计、不报成功；
     *   ② 审计写失败 ⇒ 直接 false，正文已 active 也不报成功，重试跳过正文只补审计；
     *   ③ 正文已是 active 且审计已记 ⇒ 幂等重放，不重写正文、不重记审计。
     */
    private fun promoteSkill(ctx: WishContext, projectRoot: File, stamp: String): Boolean {
        val name = skillName(ctx.wishText) ?: return false
        val key = WishPromoteTx.keyOf(ctx.wishId)
        val expected = File(File(SkillRules.projectSkillDir(projectRoot), name), SkillRules.SKILL_FILE)
            .relativeTo(projectRoot).invariantSeparatorsPath
        val initial = beginSkillReceipt(ctx, projectRoot, key, expected) ?: return false
        val file = WishPromoteTx.safeTargetFile(projectRoot, ctx.product, initial.target) ?: return false
        var receipt = initial
        if (!receipt.formalDone || !formalPromoted(file)) {
            if (!promoteFormal(projectRoot, ctx.product, receipt.target, file, name, stamp)) return false
            receipt = receipt.copy(formalDone = true)
            if (!WishPromoteTx.write(projectRoot, receipt)) return false
        }
        if (!receipt.ledgerDone) {
            if (!auditIfNeeded(file, name, receipt)) return false
            receipt = receipt.copy(ledgerDone = true)
            if (!WishPromoteTx.write(projectRoot, receipt)) return false
        }
        return formalPromoted(file)
    }

    private fun beginSkillReceipt(
        ctx: WishContext,
        projectRoot: File,
        key: String,
        expected: String,
    ): WishPromoteReceipt? = when (val state = WishPromoteTx.readState(projectRoot, key)) {
        is WishReceiptRead.Invalid, is WishReceiptRead.Damaged -> null
        is WishReceiptRead.Valid -> {
            val existing = state.receipt
            val same = existing.wishId == ctx.wishId && existing.product == ctx.product.name &&
                existing.target == expected
            if (same) {
                WishPromoteTx.begin(
                    projectRoot, key, ctx.wishId, ctx.product, expected, RealClock.nowMillis(),
                )
            } else {
                null
            }
        }
        WishReceiptRead.Missing -> WishPromoteTx.begin(
            projectRoot, key, ctx.wishId, ctx.product, expected, RealClock.nowMillis(),
        )
    }

    private fun formalPromoted(file: File): Boolean {
        val body = WishPromoteTx.readTextNoFollow(file) ?: return false
        return SkillStore.statusOf(body) == "active"
    }

    private fun promoteFormal(
        workspace: File,
        product: WishProduct,
        target: String,
        file: File,
        name: String,
        stamp: String,
    ): Boolean {
        val body = WishPromoteTx.readTextNoFollow(file) ?: return false
        if (SkillStore.statusOf(body) == "active") return true
        if (!SkillStore.canPromote(body)) return false
        val parentRel = target.substringBeforeLast('/', "")
        val backupRel = "$parentRel/${name}${SkillStore.BACKUP_MARK}$stamp"
        val backup = WishPromoteTx.safeWorkspaceFile(workspace, backupRel) ?: return false
        if (backup.exists() && !backup.isFile) return false
        if (!backup.isFile) {
            if (!WishPromoteTx.writeWorkspaceText(workspace, backupRel, body, overwrite = false)) return false
        }
        val next = SkillStore.promoteBody(body)
        if (!WishPromoteTx.writeTargetText(workspace, product, target, next, overwrite = true)) return false
        return formalPromoted(file)
    }

    /** 审计账已记过同一转正（按事务起点时间＋技能名）则跳过，否则真调并认 Boolean。 */
    private fun auditIfNeeded(file: File, name: String, receipt: WishPromoteReceipt): Boolean {
        val auditDir = file.parentFile?.parentFile ?: return false
        return auditPresent(auditDir, name, receipt) ||
            SkillPromote.auditPromote(file, "project", name, SkillPromote.REASON_FULL_USES)
    }

    private fun auditPresent(auditDir: File, name: String, receipt: WishPromoteReceipt): Boolean {
        val text = runCatching { SkillAudit.fileIn(auditDir).readText(Charsets.UTF_8) }
            .getOrNull().orEmpty()
        return SkillPromote.parseLines(text).any {
            it.action == SkillPromote.ACTION_PROMOTE && it.name == name && it.ts >= receipt.createdAtMs
        }
    }

    /**
     * 1525 · 对账用的只读核验：技能正文已 active 且审计账有该技能本次转正记录（不写盘）。
     * 凭据里的落点必须落在本项目技能目录内，防伪造/越界凭据把别的文件认成交付物。
     */
    internal fun skillDeliverablesPresent(projectRoot: File, receipt: WishPromoteReceipt): Boolean {
        val product = WishProduct.entries.firstOrNull { it.name == receipt.product } ?: return false
        if (product != WishProduct.SKILL) return false
        val formal = WishPromoteTx.safeTargetFile(projectRoot, product, receipt.target) ?: return false
        if (formal.name != SkillRules.SKILL_FILE) return false
        val skillDir = formal.parentFile ?: return false
        if (skillDir.parentFile?.canonicalFile != SkillRules.projectSkillDir(projectRoot).canonicalFile) return false
        val auditDir = skillDir.parentFile ?: return false
        return formalPromoted(formal) && auditPresent(auditDir, skillDir.name, receipt)
    }

    private fun rollbackSkill(ctx: WishContext, projectRoot: File, personaFiles: PersonaFiles, stamp: String): Boolean {
        val name = skillName(ctx.wishText) ?: return false
        val result = SkillAutoWrite.undoAutoWrite(name, projectRoot, personaFiles, stamp)
        return result is SkillWriteResult.Written
    }

    /** 技能名称安全化（与 SkillStore.sanitizeName 同口径，供外部构造 proposal 用）。 */
    fun skillName(wishText: String): String? = SkillStore.sanitizeName(wishText.take(32))
}
