// 983 · 三处接线的**源码门禁**（只读；不 import 任何生产类，可脱离 Gradle 直编直跑）。
// F1–F5 用「合成源码表」跑负例；F5 用磁盘真源码跑正例。
// 变异 V1/V2/V3 直接改生产源码后重跑 F5 必红；全程不并发 Gradle（E-210）。
package com.example.zhengdao.baopu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class WireState983GateTest {

    private data class Err(val site: String, val code: String, val detail: String)

    private val s1 = "app/src/main/java/com/example/zhengdao/baopu/state/casting/CastingRuntime.kt"
    private val s2 = "app/src/main/java/com/example/zhengdao/baopu/state/snapshot/SnapshotExample.kt"
    private val s2Spec = "app/src/main/java/com/example/zhengdao/baopu/state/snapshot/SnapshotSpec.kt"
    private val s2Asm = "app/src/main/java/com/example/zhengdao/baopu/state/snapshot/SnapshotAssembler.kt"
    private val s3 = "app/src/main/java/com/example/zhengdao/baopu/state/persona/PersonaEnhancement.kt"
    private val evid = "app/src/test/java/com/example/zhengdao/baopu/WireState983EvidenceTest.kt"

    private val anatomyCall = "ExistingAnatomyMapping.zoneIdsForRegion(RegionId(\"genital\"))"
    private val erectCall = "ErectChecks.sceneLine("
    private val wetCall = "WetRule.judge("
    private val viewCall = "ViewChecks.report("
    private val frameCall = "FramePointChecks.all("

    /** 被接设施的原文字节指纹：哈希变 = 有人改了判定语义（Z3）；只加调用点不会动这些目录。 */
    private val facilityHash = mapOf(
        "anatomy" to "9ffb426e74596209a6eeef585967155cb420cb561dab4f82a7878025117f0a0e",
        "erect" to "3112457b9dfe7cef78e8697281211ca511a57f4762323250fc760bc6818750ca",
        "wet" to "fd421522aeb1c3c83ff69320faccab13c89e20560af42131c4cbff5a6c60fade",
        "thermo" to "d8b32c245c891f26b5d6550c31afb10a28c38380d404a3fc693b69d650564097",
        "smell" to "ea03604a4becd6bf60ef6f363f7ecdd778b18ea1260657411ae59a953e0cb902",
        "view" to "aa944b12aba40542787da3583be460588d94a3f08fce1da336a292f84b2e1903",
        "frame" to "0c2331670c76d6ba2ab99b1c5b26cf07fb192507dd772f9196915cc6f51fffc9",
    )

    private fun root(): File {
        val marker = "app/src/main/java/com/example/zhengdao/baopu"
        var dir = File(".").absoluteFile
        repeat(8) {
            if (File(dir, marker).isDirectory) return dir
            if (dir.name == "app" && File(dir, "src/main/java/com/example/zhengdao/baopu").isDirectory) {
                return dir.parentFile
            }
            dir = dir.parentFile ?: return dir
        }
        throw AssertionError("找不到仓库根，user.dir=${System.getProperty("user.dir")}")
    }

    private fun path(rel: String): File = File(root(), rel)

    private fun src(rel: String): File {
        val candidate = path(rel)
        assertTrue("源码文件不存在：$rel", candidate.isFile)
        return candidate
    }

    private fun hashDir(rel: String): String {
        val dir = path(rel)
        assertTrue("设施目录不存在：$rel", dir.isDirectory)
        val digest = MessageDigest.getInstance("SHA-256")
        val files = dir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .sortedBy { it.relativeTo(dir).path }
        var n = 0
        files.forEach { f ->
            digest.update(f.relativeTo(dir).path.toByteArray())
            digest.update(f.readBytes())
            n++
        }
        assertTrue("$rel 源文件数异常：$n", n > 0)
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun realSources(): Map<String, String> =
        listOf(s1, s2, s2Spec, s2Asm, s3, evid).associateWith { src(it).readText() }

    private fun realHashes(): Map<String, String> = facilityHash.keys.associateWith {
        hashDir("app/src/main/java/com/example/zhengdao/baopu/state/$it")
    }

    /** 三处各查「生产调用点 + 可观察证据 + 设施语义未动」；缺调用点同时报 Z5（不许沉默不接）。 */
    private fun audit(sources: Map<String, String>, hashes: Map<String, String>): List<Err> {
        val out = mutableListOf<Err>()
        val casting = sources[s1].orEmpty()
        val example = sources[s2].orEmpty()
        val spec = sources[s2Spec].orEmpty()
        val asm = sources[s2Asm].orEmpty()
        val persona = sources[s3].orEmpty()
        val evidence = sources[evid].orEmpty()

        if (!casting.contains(anatomyCall) || !casting.contains("fun anatomyCheckCount()")) {
            out += Err("anatomy", "Z1", "853 写后口缺 AnatomyCore 生产调用点/只读回执")
            out += Err("anatomy", "Z5", "静默不接且未写「不接（理由）」")
        }
        if (!evidence.contains("anatomyReadbackLine()")) {
            out += Err("anatomy", "Z2", "解剖接线无可观察证据")
        }

        val site2Calls = example.contains(erectCall) && example.contains(wetCall) &&
            spec.contains("FieldSpec(\"body.erect.scene\"") &&
            spec.contains("FieldSpec(\"body.wet.scene\"") &&
            asm.contains("cell(\"body.erect.scene\"") &&
            asm.contains("cell(\"body.wet.scene\"")
        if (!site2Calls) {
            out += Err("snapshot", "Z1", "快照取数侧缺 erect/wet 生产调用点/字段装配")
            out += Err("snapshot", "Z5", "静默不接且未写「不接（理由）」")
        }
        if (!evidence.contains("\"body.erect.scene\"") || !evidence.contains("\"body.wet.scene\"")) {
            out += Err("snapshot", "Z2", "erect/wet 进快照无可观察证据")
        }

        if (!persona.contains(viewCall) || !persona.contains(frameCall)) {
            out += Err("viewframe", "Z1", "总检缺 view/frame 生产调用点")
            out += Err("viewframe", "Z5", "静默不接且未写「不接（理由）」")
        }
        if (!evidence.contains("VIEW-取景矛盾") || !evidence.contains("FRAME-FAT-HIGH-VISIBLE")) {
            out += Err("viewframe", "Z2", "view/frame 进总检无可观察证据")
        }

        facilityHash.forEach { (name, expected) ->
            if (hashes[name] != expected) out += Err(name, "Z3", "被接设施源码指纹变了（$expected → ${hashes[name]}）")
        }
        return out
    }

    @Test
    fun `F5_三处各一真调用点且证据齐_GREEN`() {
        val errors = audit(realSources(), realHashes())
        assertTrue("F5 应全绿，实得：$errors", errors.isEmpty())
    }

    @Test
    fun `F1_只在测试里调解剖_RED_Z1`() {
        val sources = realSources().toMutableMap()
        sources[s1] = sources[s1]!!.replace(anatomyCall, "")
        sources[evid] = sources[evid]!! + "\n// $anatomyCall\n"
        val errors = audit(sources, realHashes())
        assertTrue("F1 必须红在 anatomy/Z1：$errors", errors.any { it.site == "anatomy" && it.code == "Z1" })
    }

    @Test
    fun `F2_接了但没证据_RED_Z2`() {
        val sources = realSources().toMutableMap()
        sources[evid] = sources[evid]!!
            .replace("anatomyReadbackLine()", "hiddenAnatomyReadback()")
            .replace("\"body.erect.scene\"", "\"body.erect.skipped\"")
            .replace("\"body.wet.scene\"", "\"body.wet.skipped\"")
            .replace("VIEW-取景矛盾", "VIEW-无证据")
            .replace("FRAME-FAT-HIGH-VISIBLE", "FRAME-无证据")
        val errors = audit(sources, realHashes())
        assertEquals(
            "F2 三处都该报 Z2：$errors",
            setOf("anatomy", "snapshot", "viewframe"),
            errors.filter { it.code == "Z2" }.map { it.site }.toSet(),
        )
    }

    @Test
    fun `F3_顺手改判定语义_RED_Z3`() {
        val hashes = realHashes().toMutableMap()
        hashes["view"] = "0".repeat(64)
        val errors = audit(realSources(), hashes)
        assertTrue("F3 必须红在 view/Z3：$errors", errors.any { it.site == "view" && it.code == "Z3" })
        assertTrue("哈希自检：真值不该等于全零", realHashes()["view"] != "0".repeat(64))
    }

    @Test
    fun `F4_某处静默不接_RED_Z5`() {
        val sources = realSources().toMutableMap()
        sources[s3] = sources[s3]!!.replace(viewCall, "")
        val errors = audit(sources, realHashes())
        assertTrue("F4 必须红在 viewframe/Z5：$errors", errors.any { it.site == "viewframe" && it.code == "Z5" })
    }
}
