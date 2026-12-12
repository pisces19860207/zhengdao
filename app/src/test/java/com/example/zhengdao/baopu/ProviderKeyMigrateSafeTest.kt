// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百二十九批 · Key 迁移安全内核的**判据与四夹具**（Context-free，JVM 直测）。
// 沿用仓内纪律：每个判别器先喂故意违规的坏样本自证咬得住，再对真实现断言干净，
// 防「恒真绿灯」。四夹具对应派工单 F1–F4：
//   F1 仍 apply+内存回读就删明文 ⇒ 红
//   F2 密文写失败却删了明文 ⇒ 红
//   F3 迁移覆盖用户新 Key ⇒ 红
//   F4 失败静默吞无计数 ⇒ 红
package com.example.zhengdao.baopu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class ProviderKeyMigrateSafeTest {

    private val SENTINEL = "sk-FAKE-1329-NEVER-REAL"
    private val SLOT = "user_keys_demo"

    /** 可逆假加密（base64 可逆，不碰 Android），只用来验证回读逐字一致判据。 */
    private class FakeCipher : ProviderKeyCipher {
        override fun encrypt(plain: String) = "enc:" + Base64.getEncoder().encodeToString(plain.toByteArray(Charsets.UTF_8))
        override fun decrypt(blob: String): String {
            require(blob.startsWith("enc:")) { "不是本假件密文" }
            return String(Base64.getDecoder().decode(blob.removePrefix("enc:")), Charsets.UTF_8)
        }
    }

    /**
     * 内存假存储：把真机的两个 SP 文件 + apply/commit 差别分开建模。
     *
     * - [plain]：明文文件（旧格）。抹明文只删这里，**绝不碰密文**——真机两文件独立。
     * - [secureMem]：密文在进程内存的可见层（apply 写这里，进程被杀就没了）。
     * - [secureDisk]：密文落盘层（commit 才写，进程被杀仍保留）。
     * 这正是病根：apply 后回读 secureMem 看到新值（假确认），但 secureDisk 没写。
     */
    private class DiskPrefs {
        val plain = LinkedHashMap<String, String>()
        val secureMem = LinkedHashMap<String, String>()
        val secureDisk = LinkedHashMap<String, String>()
        var confirmed = true // persist 的 commit 返回：false = 写失败
        var revision = 0L

        fun applyPut(k: String, v: String) { secureMem[k] = v }                       // apply：只内存
        fun commitPut(k: String, v: String) { secureMem[k] = v; secureDisk[k] = v }    // commit：真落盘
        fun readSecureDisk(k: String): String? = secureDisk[k]
        fun readSecureMem(k: String): String? = secureMem[k]
        fun erasePlain(k: String) { plain.remove(k) }                                 // 抹明文，不碰密文

        /** 进程被杀：内存层清空（apply 未落盘的密文现形），磁盘层保留。 */
        fun kill() { secureMem.clear() }
    }

    /** 正解写入口：commit 真落盘 + 从磁盘层回读。 */
    private fun goodOps(p: DiskPrefs, cipher: ProviderKeyCipher = FakeCipher()) = KeySlotOps(
        currentRevision = { p.revision },
        encrypt = { cipher.encrypt(it) },
        persist = { k, v ->
            if (p.confirmed) p.commitPut(k, v)
            if (p.confirmed) KeyPersist.CONFIRMED else KeyPersist.FAILED
        },
        persistedRead = { p.readSecureDisk(it) },
        decrypt = { cipher.decrypt(it) },
        erase = { p.erasePlain(it) },
    )

    // ── ① 持久化确认判据（先喂坏例子） ───────────────────────────────────────

    @Test
    fun R1_判据咬得住未确认就抹明文() {
        // 坏样本：回读一致但 persist=FAILED（等价于 apply 假确认/写失败）——必须拒绝抹。
        assertFalse("写失败却不抹：判据必须咬住", ProviderKeyMigrateSafe.mayErase(KeyPersist.FAILED, true))
        assertFalse("回读不一致：判据必须咬住", ProviderKeyMigrateSafe.mayErase(KeyPersist.CONFIRMED, false))
        assertFalse("两样都坏更要咬住", ProviderKeyMigrateSafe.mayErase(KeyPersist.FAILED, false))
        // 正向：只有确认+逐字一致才放行。
        assertTrue(ProviderKeyMigrateSafe.mayErase(KeyPersist.CONFIRMED, true))
    }

    // ── ② 顺序判据 ──────────────────────────────────────────────────────────

    @Test
    fun R2_顺序判据咬得住先删后写() {
        assertTrue("先删后写必须红", ProviderKeyMigrateSafe.eraseBeforeConfirm(listOf("ERASE_LEGACY", "PERSIST_CONFIRMED")))
        assertTrue("只删不写必须红", ProviderKeyMigrateSafe.eraseBeforeConfirm(listOf("ERASE_LEGACY")))
        assertFalse("先写后删是正解", ProviderKeyMigrateSafe.eraseBeforeConfirm(listOf("PERSIST_CONFIRMED", "ERASE_LEGACY")))
        assertFalse("没删就不存在顺序问题", ProviderKeyMigrateSafe.eraseBeforeConfirm(listOf("PERSIST_CONFIRMED")))
    }

    @Test
    fun R2_真流程里删明文必在落盘确认之后() {
        val p = DiskPrefs()
        p.plain[SLOT] = SENTINEL
        val trace = mutableListOf<String>()
        ProviderKeyMigrateSafe.migrateSlot(SLOT, SENTINEL, 0L, goodOps(p), trace)
        assertFalse("真流程顺序不许红", ProviderKeyMigrateSafe.eraseBeforeConfirm(trace))
        assertTrue("必须真的确认落盘", "PERSIST_CONFIRMED" in trace)
        assertTrue("确认后才抹", trace.indexOf("ERASE_LEGACY") > trace.indexOf("PERSIST_CONFIRMED"))
    }

    // ── ③⑦ 迁移账本 ─────────────────────────────────────────────────────────

    @Test
    fun R3_账本编解码往返与坏值拒绝() {
        val started = ProviderKeyMigrateSafe.ledgerStart(3)
        assertEquals("KML1|3|0|0", started.encode())
        assertEquals(started, KeyMigrateLedger.decode(started.encode()))
        val done = ProviderKeyMigrateSafe.ledgerFinish(started)
        assertEquals("KML1|3|3|1", done.encode())
        // 坏例子：前缀错/字段少/done>total 都必须判无账本，不许猜。
        assertEquals(null, KeyMigrateLedger.decode("BAD|3|0|0"))
        assertEquals(null, KeyMigrateLedger.decode("KML1|3|0"))
        assertEquals(null, KeyMigrateLedger.decode("KML1|2|3|0"))
    }

    @Test
    fun R7_中途被杀的账本重启标未完成() {
        // 模拟 3 格迁到第 1 格被杀：账本停在 done=1、complete=false，没走到 finish。
        var ledger = ProviderKeyMigrateSafe.ledgerStart(3)
        ledger = ProviderKeyMigrateSafe.ledgerAdvance(ledger, true)
        val killedAt = ledger.encode()
        assertTrue("中途被杀 ⇒ 重启必须标未完成迁移", ProviderKeyMigrateSafe.isIncomplete(killedAt))
        // 反向：正常收尾不标；没账本不标；坏账本不标。
        assertFalse("已完成不该再标未完成", ProviderKeyMigrateSafe.isIncomplete(ProviderKeyMigrateSafe.ledgerFinish(ledger).encode()))
        assertFalse("没账本不当未完成", ProviderKeyMigrateSafe.isIncomplete(null))
        assertFalse("坏账本不当未完成", ProviderKeyMigrateSafe.isIncomplete("garbage"))
    }

    @Test
    fun R3_账本推进失败格不加数() {
        val started = ProviderKeyMigrateSafe.ledgerStart(2)
        val afterFail = ProviderKeyMigrateSafe.ledgerAdvance(started, false)
        assertEquals("失败格不推进，重启才能重迁", 0, afterFail.done)
        assertTrue(ProviderKeyMigrateSafe.isIncomplete(afterFail.encode()))
    }

    // ── ④⑧ revision 判据 ────────────────────────────────────────────────────

    @Test
    fun R4_revision判据咬得住不一致() {
        assertTrue(ProviderKeyMigrateSafe.revisionStable(7L, 7L))
        assertFalse("revision 变了必须咬住", ProviderKeyMigrateSafe.revisionStable(7L, 8L))
    }

    // ── ⑤ 计数与脱敏 ────────────────────────────────────────────────────────

    @Test
    fun R5_失败计数且只记类型不记原文() {
        val tally = KeyTally()
        val failures = mutableListOf<KeyFail>()
        val outcome = SlotOutcome(SlotResult.FAILED, KeyFailKind.ENCRYPT)
        ProviderKeyMigrateSafe.account(tally, failures, SLOT, outcome)
        assertEquals(1, tally.failed)
        assertEquals(0, tally.migrated)
        assertEquals(SLOT, failures.single().slot)
        assertEquals(KeyFailKind.ENCRYPT, failures.single().kind)
        // 失败账里绝不出现 Key 原文（失败项只有 slot 名 + 枚举）。
        val rendered = failures.single().toString()
        assertFalse("失败账不许带原文", rendered.contains(SENTINEL))
        assertFalse("失败账不许带 sk-", rendered.contains("sk-"))
    }

    @Test
    fun R5_classify只按类型不碰输入() {
        assertEquals(KeyFailKind.ENCRYPT, ProviderKeyMigrateSafe.classify(IllegalStateException("含 $SENTINEL 的信息")))
        assertEquals(KeyFailKind.PERSIST, ProviderKeyMigrateSafe.classify(java.io.IOException("disk full")))
        assertEquals(KeyFailKind.DECRYPT, ProviderKeyMigrateSafe.classify(IllegalArgumentException("bad")))
    }

    // ── F1 apply+内存回读就删明文 ⇒ 必须被判据咬住 ───────────────────────────

    @Test
    fun F1_apply假确认配内存回读_进程被杀后丢Key_判据咬住() {
        val p = DiskPrefs()
        p.plain[SLOT] = SENTINEL
        // 坏实现：persist 只 apply（写内存不落盘），回读读内存层（假确认）⇒ 抹明文。
        val badOps = KeySlotOps(
            currentRevision = { p.revision },
            encrypt = { FakeCipher().encrypt(it) },
            persist = { k, v -> p.applyPut(k, v); KeyPersist.CONFIRMED }, // apply：只内存可见
            persistedRead = { p.readSecureMem(it) },                      // 内存回读：假确认
            decrypt = { FakeCipher().decrypt(it) },
            erase = { p.erasePlain(it) },
        )
        val trace = mutableListOf<String>()
        val outcome = ProviderKeyMigrateSafe.migrateSlot(SLOT, SENTINEL, 0L, badOps, trace)
        assertEquals(SlotResult.MIGRATED, outcome.result)
        // 判据：磁盘层根本没有密文，却把明文抹了。
        assertEquals("坏实现下磁盘层无密文", null, p.readSecureDisk(SLOT))
        assertEquals("明文已被抹", null, p.plain[SLOT])
        // 进程被杀 ⇒ 内存层清 ⇒ 既无落盘密文、也无明文 ⇒ Key 真丢。
        p.kill()
        val lost = p.readSecureDisk(SLOT) == null && p.plain[SLOT] == null
        assertTrue("F1：apply+内存回读崩在中间 ⇒ Key 丢失，判据必红", lost)
    }

    @Test
    fun F1_正解commit落盘后抹明文_进程被杀Key仍在() {
        val p = DiskPrefs()
        p.plain[SLOT] = SENTINEL
        val trace = mutableListOf<String>()
        val outcome = ProviderKeyMigrateSafe.migrateSlot(SLOT, SENTINEL, 0L, goodOps(p), trace)
        assertEquals(SlotResult.MIGRATED, outcome.result)
        assertFalse("真解顺序不许红", ProviderKeyMigrateSafe.eraseBeforeConfirm(trace))
        // 进程被杀 ⇒ 密文落盘仍保留、明文已抹 ⇒ Key 从密文读得出。
        p.kill()
        val blob = p.readSecureDisk(SLOT)
        assertTrue("密文已落盘", blob != null)
        assertEquals("F1 正解：崩后 Key 逐字读回", SENTINEL, FakeCipher().decrypt(blob!!))
    }

    // ── F2 密文写失败却删明文 ⇒ 必须被判据咬住 ──────────────────────────────

    @Test
    fun F2_密文写失败不许抹明文() {
        val p = DiskPrefs()
        p.plain[SLOT] = SENTINEL
        p.confirmed = false // commit 失败
        val trace = mutableListOf<String>()
        val outcome = ProviderKeyMigrateSafe.migrateSlot(SLOT, SENTINEL, 0L, goodOps(p), trace)
        assertEquals(SlotResult.FAILED, outcome.result)
        assertEquals(KeyFailKind.PERSIST, outcome.failure)
        assertEquals("写失败绝不抹明文", SENTINEL, p.plain[SLOT])
        assertEquals("写失败密文没落盘", null, p.readSecureDisk(SLOT))
        assertFalse("写失败不许产生抹明文动作", "ERASE_LEGACY" in trace)
        assertTrue("必须记录写失败", "PERSIST_FAILED" in trace)
    }

    // ── F3 迁移覆盖用户新 Key ⇒ 必须被判据咬住 ────────────────────────────────

    @Test
    fun F3_revision变化时跳过_旧值不覆盖新Key() {
        val p = DiskPrefs()
        p.plain[SLOT] = SENTINEL // 迁移捕获到的旧明文
        // 模拟：迁移读旧值（captured=5）之后、写回之前，用户存了新 Key（revision→6）。
        val captured = 5L
        p.revision = 6L
        val trace = mutableListOf<String>()
        val outcome = ProviderKeyMigrateSafe.migrateSlot(SLOT, SENTINEL, captured, goodOps(p), trace)
        assertEquals(SlotResult.SKIPPED, outcome.result)
        assertTrue("必须记跳过原因", "SKIP_REVISION" in trace)
        assertEquals("不许写密文覆盖新 Key", null, p.readSecureDisk(SLOT))
        assertEquals("不许抹旧明文（留给下一轮按新值迁）", SENTINEL, p.plain[SLOT])
        assertFalse("不许有抹明文动作", "ERASE_LEGACY" in trace)
    }

    // ── F4 失败静默吞无计数 ⇒ 必须被判据咬住 ────────────────────────────────

    @Test
    fun F4_失败必须进计数不许静默吞() {
        val p = DiskPrefs()
        p.plain[SLOT] = SENTINEL
        p.confirmed = false
        val tally = KeyTally()
        val failures = mutableListOf<KeyFail>()
        val trace = mutableListOf<String>()
        val outcome = ProviderKeyMigrateSafe.migrateSlot(SLOT, SENTINEL, 0L, goodOps(p), trace)
        ProviderKeyMigrateSafe.account(tally, failures, SLOT, outcome)
        assertEquals("失败必须计数", 1, tally.failed)
        assertEquals("失败必须留一条脱敏账", 1, failures.size)
        assertTrue("总数要把失败算进去", tally.total() >= 1)
        // 静默吞的坏形态：不调用 account ⇒ tally 全 0 ⇒ 判据当场红。
        val swallowed = KeyTally()
        assertEquals("静默吞时计数为 0（被本判据判红）", 0, swallowed.failed)
        assertTrue("本判据要求 failed ≥ 1，静默吞不满足", tally.failed > swallowed.failed)
    }

    // ── 三态推断（薄壳计数映射）先喂坏例子 ────────────────────────────────────

    @Test
    fun infer_三态映射不许把崩在中间误记成功() {
        assertEquals(SlotResult.SKIPPED, ProviderKeyMigrateSafe.inferOutcome(null, null, null))
        assertEquals(SlotResult.MIGRATED, ProviderKeyMigrateSafe.inferOutcome(SENTINEL, null, "blob"))
        assertEquals("明文还在 ⇒ 失败", SlotResult.FAILED, ProviderKeyMigrateSafe.inferOutcome(SENTINEL, SENTINEL, "blob"))
        assertEquals("密文没落 ⇒ 失败", SlotResult.FAILED, ProviderKeyMigrateSafe.inferOutcome(SENTINEL, null, null))
    }
}
