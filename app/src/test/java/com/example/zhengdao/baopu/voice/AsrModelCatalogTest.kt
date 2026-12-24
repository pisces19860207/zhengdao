// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.voice

import java.io.File
import java.security.MessageDigest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第六百九十三批 · 内置离线模型清单与状态判据（真读数 + 负例自证）。
 *
 * 判据不许恒绿：READY 的每一条都要有对应的坏例子把它打下来；
 * 资产清单与磁盘真文件逐件比对，防止「代码里写一份哈希、包里放另一份模型」。
 */
class AsrModelCatalogTest {

    private fun readyReadings(): Map<String, AsrModelReading> =
        AsrModelCatalog.ENTRIES.associate {
            it.name to AsrModelReading(true, it.bytes, it.sha256)
        }

    @Test
    fun `合法模型三件齐全_状态READY且本地档算装上`() {
        assertEquals(AsrModelState.READY, AsrModelCatalog.stateOf(readyReadings()))
        assertTrue(AsrModelCatalog.installed(AsrModelState.READY))
    }

    @Test
    fun `缺一件就是ABSENT_不是静默回退`() {
        val missing = readyReadings().toMutableMap().apply { remove("tokens.txt") }
        assertEquals(AsrModelState.ABSENT, AsrModelCatalog.stateOf(missing))
        assertFalse(AsrModelCatalog.installed(AsrModelCatalog.stateOf(missing)))
    }

    @Test
    fun `空文件判EMPTY_不是未装也不是就绪`() {
        val empty = readyReadings().toMutableMap().apply {
            put("model.int8.onnx", AsrModelReading(true, 0L, ""))
        }
        assertEquals(AsrModelState.EMPTY, AsrModelCatalog.stateOf(empty))
        assertFalse(AsrModelCatalog.installed(AsrModelCatalog.stateOf(empty)))
    }

    @Test
    fun `哈希改一个字符就是CORRUPT_大小不符也是CORRUPT`() {
        val bad = readyReadings()["model.int8.onnx"]!!
        val corrupt = readyReadings().toMutableMap().apply {
            put("model.int8.onnx", bad.copy(sha256 = "0" + bad.sha256.substring(1)))
        }
        assertEquals(AsrModelState.CORRUPT, AsrModelCatalog.stateOf(corrupt))
        val wrongSize = readyReadings().toMutableMap().apply {
            put("model.int8.onnx", bad.copy(bytes = bad.bytes - 1))
        }
        assertEquals(AsrModelState.CORRUPT, AsrModelCatalog.stateOf(wrongSize))
    }

    @Test
    fun `清单schema不符判INCOMPATIBLE_不拿旧模型硬跑`() {
        assertEquals(
            AsrModelState.INCOMPATIBLE,
            AsrModelCatalog.stateOf(readyReadings(), schema = AsrModelCatalog.SCHEMA + 1),
        )
    }

    @Test
    fun `体积预算_真实资产合计达标_超一字节与零字节都判红`() {
        val total = AsrModelCatalog.totalAssetBytes()
        assertTrue("随包模型必须 ≤25MiB：实际 $total B", AsrModelCatalog.withinBudget())
        assertTrue(AsrModelCatalog.withinBudget(total))
        assertFalse(AsrModelCatalog.withinBudget(AsrModelCatalog.MAX_ASSET_BYTES + 1))
        assertFalse(AsrModelCatalog.withinBudget(0))
    }

    @Test
    fun `清单里的资产字节数哈希与磁盘真文件逐件一致`() {
        for (entry in AsrModelCatalog.ENTRIES) {
            val file = asset(entry.asset)
            assertTrue("缺随包资产 ${entry.asset}", file.isFile)
            assertEquals("${entry.asset} 体积对不上", entry.assetBytes, file.length())
        }
        for (entry in AsrModelCatalog.ENTRIES) {
            assertEquals(
                "${entry.asset} 的 sha256 与登记一致",
                expectedAssetHash(entry.asset),
                sha256(asset(entry.asset).readBytes()),
            )
        }
    }

    @Test
    fun `manifest_json与代码清单同源_逐字段核对不许两处各写各的`() {
        val text = asset("manifest.json").readText(Charsets.UTF_8)
        val json = JSONObject(text)
        assertEquals(AsrModelCatalog.SCHEMA, json.getInt("schema"))
        assertEquals(AsrModelCatalog.ENGINE, json.getString("engine"))
        assertEquals(AsrModelCatalog.ENGINE_VERSION, json.getString("engineVersion"))
        assertEquals(AsrModelCatalog.MODEL, json.getString("model"))
        assertEquals(AsrModelCatalog.LICENSE, json.getString("license"))
        assertEquals(AsrModelCatalog.SAMPLE_RATE, json.getInt("sampleRate"))
        assertEquals(AsrModelCatalog.MODELING_UNIT, json.getString("modelingUnit"))
        assertEquals(AsrModelCatalog.DECODING_METHOD, json.getString("decodingMethod"))
        val files = json.getJSONArray("files")
        assertEquals("件数必须与 Kotlin 清单一致", AsrModelCatalog.ENTRIES.size, files.length())
        for (i in 0 until files.length()) {
            val row = files.getJSONObject(i)
            val entry = AsrModelCatalog.ENTRIES.single { it.name == row.getString("name") }
            assertEquals(entry.asset, row.getString("asset"))
            assertEquals(entry.assetBytes, row.getLong("assetBytes"))
            assertEquals(entry.bytes, row.getLong("bytes"))
            assertEquals(entry.sha256, row.getString("sha256"))
            assertEquals(entry.gzip, row.getBoolean("gzip"))
            assertEquals(
                "${entry.asset} 的 manifest 哈希与磁盘一致",
                row.getString("assetSha256"),
                sha256(asset(entry.asset).readBytes()),
            )
        }
    }

    @Test
    fun `通道解析_合法模型走LOCAL_坏模型返回null绝不返回SYSTEM`() {
        assertEquals(VoiceSource.LOCAL, AsrModelCatalog.resolveSource(VoiceSource.LOCAL, AsrModelState.READY))
        for (bad in listOf(
            AsrModelState.ABSENT, AsrModelState.EMPTY, AsrModelState.CORRUPT, AsrModelState.INCOMPATIBLE,
        )) {
            assertNull("坏模型不许降级：$bad", AsrModelCatalog.resolveSource(VoiceSource.LOCAL, bad))
        }
        // 系统档永远显式可选：本地装没装都不顶掉它。
        for (state in AsrModelState.values()) {
            assertEquals(VoiceSource.SYSTEM, AsrModelCatalog.resolveSource(VoiceSource.SYSTEM, state))
        }
    }

    @Test
    fun `端口判定_只有LOCAL用本地实现`() {
        assertTrue(AsrModelCatalog.usesLocalPort(VoiceSource.LOCAL))
        assertFalse(AsrModelCatalog.usesLocalPort(VoiceSource.SYSTEM))
    }

    private fun expectedAssetHash(asset: String): String = when (asset) {
        "model.int8.onnx.gz.bin" -> "a5cb2e7f6f077ff9633e8b6125cb8316d2b044dcd609fd88017107992df719af"
        "tokens.txt" -> "6fed8c6c248516f38e7faa19404b57413e8ce259f1cbc1fa4aebc86eac32fdfd"
        "bbpe.model" -> "503204e0690eff065e30d0e01898c9ab06d0e6dc376a741eb6846198f95b2f82"
        else -> error("不认识的资产 $asset")
    }

    private fun asset(name: String): File = listOf(
        File("app/src/main/assets/asr/$name"),
        File("src/main/assets/asr/$name"),
    ).firstOrNull { it.isFile } ?: throw AssertionError("读不到随包资产 $name")

    private fun sha256(bytes: ByteArray): String = buildString {
        for (b in MessageDigest.getInstance("SHA-256").digest(bytes)) {
            append("%02x".format(b.toInt() and 0xFF))
        }
    }
}
