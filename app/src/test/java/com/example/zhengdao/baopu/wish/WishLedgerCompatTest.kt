// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 1485（重派）· S10-B-补1：旧许愿账 product:"CARD" 行的读取兼容回归。
//
// 产品口径（立字据）：S10-B 后旧 CARD 行按坏行跳过、不改写原文件。
// 依据：主仓已定「不再制卡」，WishProduct 收敛为 SKILL／CONTENT／NOVEL（WishTypes.kt）；
// WishLedger.readAll 逐行 runCatching { WishProduct.valueOf(...) }.getOrNull()（WishLedger.kt），
// 遇 product:"CARD" 抛 IllegalArgumentException 后被静默跳过整行，不抛异常、不写盘。
// 历史可见性不由 readAll 硬塞回类型系统，而由只读导出工具 tools/export-legacy-cards.py
// 与 docs/旧卡只读导出与迁移说明-20261226.md 提供（原 JSONL 与草稿/成品一律原样保留）。
package com.example.zhengdao.baopu.wish

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class WishLedgerCompatTest {

    private lateinit var root: File

    // 循环内不反复建目录；@After 统一删净（607 水位口径：不留 zd-wish* 残目录）。
    private val allRoots = mutableListOf<File>()

    @Before
    fun setUp() {
        root = File.createTempFile("zd-wish-compat", "").let { it.delete(); it.mkdirs(); it }
        allRoots += root
    }

    @After
    fun tearDown() {
        allRoots.forEach { it.deleteRecursively() }
        allRoots.clear()
    }

    private fun jsonLine(
        wishId: String,
        stage: String,
        product: String,
        detail: String,
        evidence: String,
        atMs: Long,
    ): String = JSONObject()
        .put("wishId", wishId)
        .put("stage", stage)
        .put("product", product)
        .put("detail", detail)
        .put("evidence", evidence)
        .put("atMs", atMs)
        .toString()

    private fun ledgerFile(): File =
        File(File(root, WishLedger.DIR_NAME), WishLedger.FILE_NAME).apply {
            parentFile?.mkdirs()
        }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun `S10-B 后旧 CARD 行按坏行跳过、不改写原文件（混合 SKILL CONTENT NOVEL 完整读出）`() {
        val card1 = jsonLine("w-card-1", "PROMOTED", "CARD", "旧制卡转正母档", "成品/许愿卡A", 1_700_000_000_001L)
        val skill = jsonLine("w-skill-1", "PROMOTED", "SKILL", "合并 md 技能", "技能已写盘", 1_700_000_000_002L)
        val card2 = jsonLine("w-card-2", "GRAY", "CARD", "旧世界书灰度中", "草稿目录", 1_700_000_000_003L)
        val content = jsonLine("w-content-1", "GRAY", "CONTENT", "微头条草稿", "依据 2 条", 1_700_000_000_004L)
        val novel = jsonLine("w-novel-1", "REJECTED", "NOVEL", "草稿章退回", "出现新人物名", 1_700_000_000_005L)
        // w-skill-1 名下再补一条同 wishId 的 CARD 行，钉住 readByWish 按 wishId 筛也同步滤掉 CARD。
        val cardSameWish = jsonLine("w-skill-1", "ROLLED_BACK", "CARD", "同名许愿的旧卡回滚", "回滚 3 次", 1_700_000_000_006L)
        val raw = listOf(card1, skill, card2, content, novel, cardSameWish).joinToString("\n") + "\n"
        val before = raw.toByteArray(Charsets.UTF_8)
        ledgerFile().writeBytes(before)

        val all = WishLedger.readAll(root)
        assertEquals("混合账只读出三类正常行，CARD 行被跳过", 3, all.size)
        assertEquals(
            listOf(
                WishLedgerEntry("w-skill-1", WishStage.PROMOTED, WishProduct.SKILL, "合并 md 技能", "技能已写盘", 1_700_000_000_002L),
                WishLedgerEntry("w-content-1", WishStage.GRAY, WishProduct.CONTENT, "微头条草稿", "依据 2 条", 1_700_000_000_004L),
                WishLedgerEntry("w-novel-1", WishStage.REJECTED, WishProduct.NOVEL, "草稿章退回", "出现新人物名", 1_700_000_000_005L),
            ),
            all,
        )

        // readByWish 走同一 readAll 过滤：CARD-only 的 wishId 得空表；混合 wishId 只留正常行且不抛。
        assertEquals(emptyList<WishLedgerEntry>(), WishLedger.readByWish(root, "w-card-1"))
        assertEquals(emptyList<WishLedgerEntry>(), WishLedger.readByWish(root, "w-card-2"))
        assertEquals(listOf(all[0]), WishLedger.readByWish(root, "w-skill-1"))

        val after = ledgerFile().readBytes()
        assertTrue("原 JSONL 逐字节不变（非仅内容等价）", before.contentEquals(after))
        assertEquals("原 JSONL SHA-256 不变", sha256(before), sha256(after))
    }

    @Test
    fun `S10-B 后旧 CARD 行按坏行跳过、不改写原文件（纯 CARD 旧账含 CRLF 返回空表且字节不变）`() {
        val rows = listOf(
            jsonLine("wc-1", "WISH", "CARD", "许愿做张卡", "用户原话", 1_700_000_000_101L),
            jsonLine("wc-1", "SPEC_PENDING", "CARD", "卡片规格待确认", "候选 C1/C2/C3", 1_700_000_000_102L),
            jsonLine("wc-2", "PROMOTED", "CARD", "另一张旧卡已转正", "成品/许愿卡B/card.json", 1_700_000_000_103L),
            jsonLine("wc-3", "ROLLBACK_FAILED", "CARD", "旧卡回滚失败记录", "半截态留档", 1_700_000_000_104L),
        )
        // 故意用 CRLF：若 readAll 以后被改成「顺手重写原文件」，行尾归一化会在这里被字节断言抓住。
        val rawBytes = (rows.joinToString("\r\n") + "\r\n").toByteArray(Charsets.UTF_8)
        val file = ledgerFile()
        file.writeBytes(rawBytes)
        val beforeSha = sha256(rawBytes)

        assertEquals("纯 CARD 旧账 readAll 返回空表", emptyList<WishLedgerEntry>(), WishLedger.readAll(root))
        assertEquals(emptyList<WishLedgerEntry>(), WishLedger.readByWish(root, "wc-1"))
        assertEquals(emptyList<WishLedgerEntry>(), WishLedger.readByWish(root, "wc-2"))
        assertEquals(emptyList<WishLedgerEntry>(), WishLedger.readByWish(root, "wc-3"))
        assertEquals(emptyList<WishLedgerEntry>(), WishLedger.readByWish(root, "不存在的 wish"))

        assertTrue("纯 CARD 旧账文件逐字节不变", rawBytes.contentEquals(file.readBytes()))
        assertEquals(beforeSha, sha256(file.readBytes()))
        assertEquals("文件长度不变", rawBytes.size.toLong(), file.length())
    }

    @Test
    fun `产品枚举闭集保持 SKILL CONTENT NOVEL 不含 CARD`() {
        assertEquals(listOf("SKILL", "CONTENT", "NOVEL"), WishProduct.entries.map { it.name })
        val legacyLookup = runCatching { WishProduct.valueOf("CARD") }
        assertTrue("WishProduct.valueOf(\"CARD\") 必须仍抛 IllegalArgumentException（不复活 CARD）", legacyLookup.isFailure)
        assertTrue(legacyLookup.exceptionOrNull() is IllegalArgumentException)
        assertFalse(WishProduct.entries.any { it.name == "CARD" })
    }

    @Test
    fun `账文件不存在时返回空表且不新建文件`() {
        assertEquals(emptyList<WishLedgerEntry>(), WishLedger.readAll(root))
        assertFalse("readAll 不得顺手建账文件", File(root, "${WishLedger.DIR_NAME}/${WishLedger.FILE_NAME}").exists())
    }
}
