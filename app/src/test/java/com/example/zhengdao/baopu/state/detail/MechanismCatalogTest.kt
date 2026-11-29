package com.example.zhengdao.baopu.state.detail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 962 段 C 运行时自检：四类机制齐、每类都有触发→表现→代价三段、名字不重复。
 * 只验证表本身；不做诊断、不接判定链，930/928/929 一律不碰。
 */
class MechanismCatalogTest {
    @Test
    fun `四类机制齐且每类都有条目`() {
        val families = MechanismCatalog.entries.map { it.family }.toSet()
        assertEquals(4, families.size)
        MechanismFamily.entries.forEach { family ->
            assertTrue("缺 $family", MechanismCatalog.of(family).isNotEmpty())
        }
    }

    @Test
    fun `每条都有触发表现代价三段且非空白`() {
        MechanismCatalog.entries.forEach { entry ->
            val beat = entry.beat
            assertTrue("${entry.name} 触发空", beat.trigger.isNotBlank())
            assertTrue("${entry.name} 表现空", beat.expression.isNotBlank())
            assertTrue("${entry.name} 代价空", beat.cost.isNotBlank())
        }
    }

    @Test
    fun `同类条目名字不重复`() {
        MechanismFamily.entries.forEach { family ->
            val names = MechanismCatalog.of(family).map { it.name }
            assertEquals("重复：$family", names.size, names.toSet().size)
        }
    }

    @Test
    fun `负例自检 空白三段会被拒`() {
        val threw = runCatching {
            MechanismBeat(trigger = "", expression = "有表现", cost = "有代价")
        }.exceptionOrNull()
        assertTrue("空白触发必须被拒", threw is IllegalArgumentException)
    }
}
