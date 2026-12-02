// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千零五十八批（2026-12-02 授权闭环修复）**源码门禁**：
// G1 生产路径不再默认全量授权 · G2 USER 批准行只在用户点「开工」之后 ·
// G3 修法 A 的 grant/onStart 真传进开工卡。
//
// 变异靶心：V1 恢复全勾（G1 源码臂红）· V2 actor 改 SYSTEM（G2 源码臂红）·
// V3 删逐次问早退（行为臂 GrantClosure1058BehaviorTest 红）。
package com.example.zhengdao.baopu.authz

import com.example.zhengdao.CodeText
import com.example.zhengdao.GateBodies
import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GrantClosure1058SourceTest {

    private fun src(rel: String): String = SrcRoots.find(rel).readText(Charsets.UTF_8)
    private fun code(rel: String): String = CodeText.codeOnly(src(rel))

    private fun count(hay: String, needle: String): Int =
        if (needle.isEmpty()) 0 else Regex(Regex.escape(needle)).findAll(hay).count()

    @Test
    fun `G1_源码_契约入效只挂候选不开单`() {
        val ctrl = code("app/src/main/java/com/example/zhengdao/baopu/agent/PlanController.kt")
        assertEquals(
            "buildOffer 仍恰好一处（977 的候选口不许摘）",
            1, count(ctrl, "TaskGrantWire.buildOffer("),
        )
        assertTrue(
            "契约入效必须把候选挂板（卡面才有 facts 可画）",
            ctrl.contains("TaskGrantBoard.noteCandidate("),
        )
        assertFalse(
            "契约入效不许再调默认全勾：G1 红在这行",
            ctrl.contains("defaultGrantSelection("),
        )
        val iSubmit = ctrl.indexOf("fun submit(")
        val iNext = ctrl.indexOf("fun answerContractCard(")
        assertTrue("submit / answerContractCard 两个锚点都要在", iSubmit > 0 && iNext > iSubmit)
        val submit = ctrl.substring(iSubmit, iNext)
        assertFalse(
            "submit 里不许藏着开单调用（只能挂候选）：G1 红在 submit 函数体",
            submit.contains("TaskGrantWire.openGrant(") || submit.contains("startTaskGrant("),
        )
    }

    @Test
    fun `G1_源码_卡上默认一个都不勾`() {
        val section = code("app/src/main/java/com/example/zhengdao/baopu/authz/TaskGrantSection.kt")
        val body = GateBodies.functionBody(section, "fun defaultGrantSelection(")
            ?: error("找不到 defaultGrantSelection，V1 失去靶心")
        assertTrue(
            "V1 靶心：默认必须是空勾选，恢复全勾就红在这条函数体",
            body.contains("emptyList()"),
        )
        assertFalse(
            "默认函数体不许再出现全量映射",
            body.contains("facts.objects.map"),
        )
    }

    @Test
    fun `G2_源码_openGrant唯一调用点由开工按钮触发`() {
        val ctrl = code("app/src/main/java/com/example/zhengdao/baopu/agent/PlanController.kt")
        val wire = code("app/src/main/java/com/example/zhengdao/baopu/authz/TaskGrantWire.kt")
        val card = code("app/src/main/java/com/example/zhengdao/ui/baopu/BaopuPlanCard.kt")
        val section = code("app/src/main/java/com/example/zhengdao/baopu/authz/TaskGrantSection.kt")
        val screen = code("app/src/main/java/com/example/zhengdao/ui/baopu/BaopuScreen.kt")

        assertEquals(
            "openGrant 全生产只有一个调用点（977 结论不动）",
            1, count(ctrl, "TaskGrantWire.openGrant("),
        )
        val iStart = ctrl.indexOf("fun startTaskGrant(")
        assertTrue("找不到 startTaskGrant（G2 失去靶心）", iStart > 0)
        val body = ctrl.substring(iStart) // startTaskGrant 在文件末尾，后面没有别的生产函数
        assertTrue(
            "唯一调用点必须在 startTaskGrant 里：G2 红在这里",
            body.contains("TaskGrantWire.openGrant("),
        )
        assertTrue(
            "V2 靶心：开单行必须由 USER 落账，不许改 SYSTEM 掩盖",
            wire.contains("actor = DecisionActor.USER"),
        )
        assertTrue(
            "开工按钮把勾选交回调用方（不是空实现）",
            section.contains("onStart(selection)"),
        )
        assertTrue(
            "计划卡把 onStart 接到授权段（不是画个空壳）",
            card.contains("BaopuPlanGrantSection(facts = grant, onStart = onStart)"),
        )
        assertTrue(
            "屏幕层的 onStart 真接到开单口",
            screen.contains("startTaskGrant(offer, selection,"),
        )
    }

    @Test
    fun `G4_源码_逐次问早退还在`() {
        val raw = src("app/src/main/java/com/example/zhengdao/baopu/authz/TaskGrantWire.kt")
        val wire = CodeText.codeOnly(raw)
        assertTrue(
            "V3 靶心：空勾选早退的理由逐字说逐次问，删掉就红",
            raw.contains("一个都没勾＝这一单不授权免问（照旧逐次问）"),
        )
        assertTrue(
            "V3 靶心：早退判断还在（空对象或空动作一律不放行）",
            wire.contains("chosenObjects.isEmpty() || chosenActions.isEmpty()"),
        )
    }

    @Test
    fun `G3_源码_面板把grant和onStart传进开工卡`() {
        val area = code("app/src/main/java/com/example/zhengdao/ui/baopu/BaopuPlanArea.kt")
        val screen = code("app/src/main/java/com/example/zhengdao/ui/baopu/BaopuScreen.kt")
        assertTrue(
            "BaopuPlanArea 必须收 grant（G3 红在签名）",
            area.contains("grant: TaskGrantFacts? = null"),
        )
        assertTrue(
            "BaopuPlanArea 必须收 onStart（G3 红在签名）",
            area.contains("onStart: ((GrantSelection) -> Unit)? = null"),
        )
        val cardArgs = GateBodies.callArgs(area, "BaopuPlanCard(")
        assertTrue(
            "卡面调用要真传 grant=grant 与 onStart=onStart（F3 空实现就红在这里）",
            cardArgs.any { it.contains("grant = grant") && it.contains("onStart = onStart") },
        )
        val areaArgs = GateBodies.callArgs(screen, "BaopuPlanArea(")
        assertTrue(
            "屏幕层要传真候选 facts 与真回调，不是两个 null",
            areaArgs.any { it.contains("grant = grantCandidate?.facts") && it.contains("onStart =") },
        )
    }
}
