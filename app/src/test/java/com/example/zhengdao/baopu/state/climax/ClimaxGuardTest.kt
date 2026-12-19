// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百八十四批 · 档位取值边界与自有闸正负例。
package com.example.zhengdao.baopu.state.climax

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

internal class ClimaxGuardTest {

    @Test
    fun 档位of与档序边界() {
        assertEquals(EjacVariance.EARLY, EjacVariance.of("early"))
        assertEquals(EjacVariance.DIFFICULT, EjacVariance.of("difficult"))
        assertNull(EjacVariance.of("unknown"))
        assertEquals(PreferenceFit.STRONG_AVERSION, PreferenceFit.of(-2))
        assertEquals(PreferenceFit.OBSESSION, PreferenceFit.of(2))
        assertNull(PreferenceFit.of(3))
        assertEquals(ClimaxTriState.UNLIKELY, ClimaxTriState.ofRank(-5))
        assertEquals(ClimaxTriState.LIKELY, ClimaxTriState.ofRank(99))
        assertEquals(1, ClimaxTriState.POSSIBLE.rank)
    }

    @Test
    fun 概率闸正负例() {
        listOf("80% 会", "概率很高", "赔率一比二", "大概率发生", "Odds are high", "50 percent").forEach {
            assertNotNull("必须拦：$it", ClimaxGuard.probabilityHit(it))
        }
        listOf("likely 三态", "依据链 3 条", "个体差异优先于规则").forEach {
            assertNull("不误伤：$it", ClimaxGuard.probabilityHit(it))
        }
    }

    @Test
    fun 单因决定闸正负例() {
        listOf("癖好必然导致", "某人一定很快", "性癖一定高潮", "偏好必定射精").forEach {
            assertNotNull("必须拦：$it", ClimaxGuard.singleFactorHit(it))
        }
        listOf("三因子合看", "不能说癖好必然导致", "偏好匹配与愉悦分列").forEach {
            assertNull("不误伤：$it", ClimaxGuard.singleFactorHit(it))
        }
    }

    @Test
    fun 合并愉悦闸与改写闸与指导闸正负例() {
        assertNotNull(ClimaxGuard.pleasureMergeHit("合成一个爽度"))
        assertNotNull(ClimaxGuard.pleasureMergeHit("偏好与愉悦合成一轴"))
        assertNull(ClimaxGuard.pleasureMergeHit("偏好匹配与愉悦分列"))
        assertNotNull(ClimaxGuard.varianceRewriteHit("个体差异改成早"))
        assertNull(ClimaxGuard.varianceRewriteHit("个体差异单场不可改"))
        assertNotNull(ClimaxGuard.guidanceHit("教我如何更快"))
        assertNull(ClimaxGuard.guidanceHit("不做行为指导"))
        assertNotNull(ClimaxGuard.medicalHit("是不是异常"))
        assertNull(ClimaxGuard.medicalHit("非医疗判断"))
        assertNotNull(ClimaxGuard.timeCountHit("能持续多久"))
        assertNull(ClimaxGuard.timeCountHit("不预测时间与次数"))
    }

    @Test
    fun 输出闸正例通过负例拦截() {
        val out = ClimaxChecks.sceneLine(ClimaxFixtures.likely())
        assertNull("正常输出必须过闸", ClimaxGuard.outputHit(out))
        listOf("命中 50% 概率", "爽度", "怎么更快", "是不是异常", "几分钟后").forEach {
            assertNotNull("输出闸必须拦：$it", ClimaxGuard.outputHit(it))
        }
    }
}