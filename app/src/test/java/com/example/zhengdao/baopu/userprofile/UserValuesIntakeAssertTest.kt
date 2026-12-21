// 1450 source gate for user values intake production chain (R1-R4).
package com.example.zhengdao.baopu.userprofile

import com.example.zhengdao.SrcRoots
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class UserValuesIntakeAssertTest {

    private val intakePath = "app/src/main/java/com/example/zhengdao/baopu/userprofile/UserValuesIntake.kt"
    private val wiringPath = "app/src/main/java/com/example/zhengdao/baopu/userprofile/UserValuesWiring.kt"
    private val sourcePath = "app/src/main/java/com/example/zhengdao/baopu/userprofile/UserValuesSource.kt"
    private val triggerPath = "app/src/main/java/com/example/zhengdao/baopu/inspect/TriggerWiring.kt"

    private fun raw(path: String): String = SrcRoots.find(path).readText(Charsets.UTF_8)

    private fun src(path: String): String = stripComments(raw(path))

    private val wallClockToken = "System.current" + "TimeMillis"

    private fun stripComments(source: String): String {
        val sb = StringBuilder()
        var i = 0
        var inBlock = false
        var inString = false
        while (i < source.length) {
            val c = source[i]
            val next = if (i + 1 < source.length) source[i + 1] else '\u0000'
            if (inBlock) {
                if (c == '*' && next == '/') {
                    inBlock = false
                    i += 2
                } else {
                    i += 1
                }
            } else if (inString) {
                sb.append(c)
                if (c == '"' && next != '"') inString = false
                i += 1
            } else if (c == '/' && next == '/') {
                while (i < source.length && source[i] != '\n') i += 1
            } else if (c == '/' && next == '*') {
                inBlock = true
                i += 2
            } else {
                if (c == '"') inString = true
                sb.append(c)
                i += 1
            }
        }
        return sb.toString()
    }

    private fun count(text: String, needle: String): Int {
        var n = 0
        var i = 0
        while (true) {
            i = text.indexOf(needle, i)
            if (i < 0) return n
            n += 1
            i += needle.length
        }
    }

    private fun mainRoot(): File = listOf(File("app/src/main/java"), File("src/main/java"))
        .firstOrNull { it.isDirectory } ?: error("main source root not found")

    private fun allMainKt(): List<Pair<String, String>> {
        val root = mainRoot()
        return root.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }
            .map { it.relativeTo(root).invariantSeparatorsPath to stripComments(it.readText(Charsets.UTF_8)) }
            .toList()
    }

    @Test
    fun r1WritePointAndSettleHook() {
        val calls = allMainKt().filter { it.second.contains("UserValuesSource.record(") }
        assertEquals("exactly one production record call: ${calls.map { it.first }}", 1, calls.size)
        assertTrue(
            "record call must live in UserValuesWiring.kt",
            calls.single().first.endsWith("baopu/userprofile/UserValuesWiring.kt"),
        )
        val wiring = src(wiringPath)
        assertTrue("write point calls record", wiring.contains("UserValuesSource.record(root, merged)"))
        assertTrue("root from runtime", wiring.contains("BaopuRuntime.workspaceRoot(ctx)"))
        assertTrue("db role filter", wiring.contains("m.role IN ('user','assistant')"))

        val trigger = src(triggerPath)
        assertEquals(1, count(trigger, "UserValuesWiring.onRunSettled(ctx, sessionId)"))
        assertTrue("hook in safe guard", trigger.contains("safe(\"用户画像\")"))
        val block = trigger.substring(trigger.indexOf("safe(\"用户画像\")")).substringBefore("return ran")
        assertFalse("bypass not counted in ran", block.contains("ran++"))
        val loopAt = trigger.indexOf("LoopWiring.onRunSettled(ctx, nowMs, sessionId)")
        val uvAt = trigger.indexOf("UserValuesWiring.onRunSettled(ctx, sessionId)")
        assertTrue("intake runs after loop", loopAt in 0 until uvAt)
    }

    @Test
    fun r2UserOnlyAndQuote() {
        val intake = src(intakePath)
        assertTrue("reject non USER speaker", intake.contains("utterance.speaker != UtteranceSpeaker.USER"))
        assertTrue(
            "direct constructor with quote validation",
            intake.contains("UserExpression(axis, level, trimmed, utterance.source, utterance.atMs)"),
        )
        assertTrue("self report source", intake.contains("ExpressionSource.SELF_REPORT"))
        assertTrue("reply source", intake.contains("ExpressionSource.REPLY"))
        assertTrue("blank text rejected", intake.contains("utterance.text.isBlank()"))
        val wiring = src(wiringPath)
        assertTrue("only user role makes utterances", wiring.contains("ROLE_USER -> out += utteranceOf(row"))
        assertTrue(
            "assistant rows only fill question cache",
            wiring.contains("ROLE_ASSISTANT -> lastAssistant[row.sessionId] = row.text"),
        )
        assertEquals("assistant rows never produce utterances", 0, count(wiring, "ROLE_ASSISTANT -> out"))
    }

    @Test
    fun r3NoFabricationAndSourceUntouched() {
        val intake = src(intakePath)
        assertFalse("intake must not build UserValues", intake.contains("UserValues("))
        assertFalse("intake must not clamp levels", intake.contains("MIN_LEVEL") || intake.contains("coerceIn"))
        val wiring = src(wiringPath)
        assertFalse("wiring must not build UserValues", wiring.contains("UserValues("))
        assertTrue("miss-axis check stays in 1430 source", src(sourcePath).contains("UserValueAxis.entries.size"))
        assertTrue("absent path still returns null", src(sourcePath).contains("return null"))
        val plain = UserValuesIntake.extract(
            UserUtterance(
                UtteranceSpeaker.USER,
                ExpressionSource.SELF_REPORT,
                "\u6211\u5e73\u65f6\u4e5f\u804a\u804a\u5bb6\u5ead\u548c\u5de5\u4f5c",
                1_700_000_000_000L,
            ),
        )
        assertTrue("axis words without explicit level cue must not yield levels", plain.isEmpty())
    }

    @Test
    fun r4TimeFromRowAndNoWallClock() {
        val wiring = src(wiringPath)
        assertTrue("atMs from row.createdAt", wiring.contains("atMs = row.createdAt"))
        assertFalse("wiring must not read wall clock", wiring.contains(wallClockToken))
        val intake = src(intakePath)
        assertFalse("intake must not read wall clock", intake.contains(wallClockToken))
        assertFalse("intake must be pure JVM", intake.contains("import android") || intake.contains("java.io"))
        assertTrue("intake uses caller-provided atMs", intake.contains("utterance.atMs"))
    }

    @Test
    fun negativeInjectionsCaught() {
        val injectedClock = stripComments("val at = $wallClockToken()")
        assertTrue("clock injection caught", injectedClock.contains(wallClockToken))

        val injectedAssistant = stripComments("ROLE_ASSISTANT -> out += utteranceOf(row, \"\")")
        assertTrue("assistant output injection caught", count(injectedAssistant, "ROLE_ASSISTANT -> out") > 0)

        val injectedRecord = stripComments(
            "val a = UserValuesSource.record(root, one)\nval b = UserValuesSource.record(root, two)",
        )
        assertEquals("second record call caught", 2, count(injectedRecord, "UserValuesSource.record("))

        val commentOnly = stripComments("// " + wallClockToken + "\nval ok = 1")
        assertFalse("comment clock ignored", commentOnly.contains(wallClockToken))
        println("SOURCE-READING 1450 negative injections 4/4 caught")
    }
}
