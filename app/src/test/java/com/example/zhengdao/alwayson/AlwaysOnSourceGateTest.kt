// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百二十一批 · 常驻二原语的源码门禁：
//   ⑥ 唯一调度器：新包不出现第二个 Timer/Scheduler，唤醒预约复用既有 schedule_* 调度层；
//   ⑦ 不越权：Worker 起 Run 只走 RunEngine.send/createSession（既有权限闸/授权档不绕过）；
//   ⑧ 收件箱落本地库（BaopuDb v28 同源表），Handler 只落库不启动执行；
//   每个判别器先喂故意违规样本自证咬得住，再对真源码断言干净。
package com.example.zhengdao.alwayson

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AlwaysOnSourceGateTest {

    private fun read(rel: String): String = SrcRoots.find(rel).readText(Charsets.UTF_8)

    private fun strip(src: String): String = src
        .replace("\r\n", "\n")
        .replace(Regex("(?s)/\\*.*?\\*/"), "")
        .replace(Regex("(?m)//.*$"), "")

    private fun code(rel: String): String = strip(read(rel))

    private fun packageFiles(): List<File> {
        val dir = SrcRoots.find("src/main/java/com/example/zhengdao/alwayson")
        assertTrue("新包目录不存在", dir.isDirectory)
        val files = dir.listFiles { f: File -> f.isFile && f.name.endsWith(".kt") }.orEmpty().sortedBy { it.name }
        assertTrue("新包至少要读到 8 个 .kt（读到 ${files.size} 个说明路径解析坏了）", files.size >= 8)
        return files
    }

    private fun packageCode(): String =
        packageFiles().joinToString("\n") { strip(it.readText(Charsets.UTF_8)) }

    // ── 判别器（可被负例喂红）──────────────────────────────────────────────

    /** 第二个调度器的坏形状：本包自己碰系统闹钟/作业/定时器/休眠等待。 */
    private fun secondSchedulerHits(src: String): List<String> {
        val words = listOf(
            "AlarmManager", "WorkManager", "OneTimeWorkRequest", "PendingIntent",
            "setExact", "setRepeating", "postDelayed", "ScheduledExecutorService",
            "java.util.Timer", "Timer(", "Thread.sleep", "delay(", "while (true)", "while(true)",
        )
        return words.filter { src.contains(it) }
    }

    /** 第二个调度器类的坏形状（ScheduleScheduler 是既有引用，不算新声明）。 */
    private fun schedulerDeclHits(src: String): List<String> =
        Regex("""\b(?:class|object|interface|fun)\s+\w*Scheduler\b""")
            .findAll(src).map { it.value }.toList()

    /** 绕过权限闸的坏形状。 */
    private fun bypassHits(src: String): List<String> {
        val words = listOf(
            "executeApproved", "resumeWithApproval", "approveRestoredPending", "answerChoice",
            "ToolRegistry", "GuardPipeline", "AskGovernance", "AskTier", "setTier", "runBlocking",
        )
        return words.filter { src.contains(it) }
    }

    /** Handler 越界启动执行的坏形状。 */
    private fun handlerEscapeHits(src: String): List<String> {
        val words = listOf("InboxWorker", "InboxRunStarter", "RunEngine", "engine.send", "Thread(", "Runtime")
        return words.filter { src.contains(it) }
    }

    @Test
    fun `判别器自证_负例必须被咬住`() {
        assertTrue(secondSchedulerHits("val am = getSystemService(AlarmManager::class.java)").isNotEmpty())
        assertTrue(secondSchedulerHits("Timer().schedule(1) { }").isNotEmpty())
        assertTrue(schedulerDeclHits("object WakeScheduler { fun tick() {} }").isNotEmpty())
        assertTrue(bypassHits("pipeline.executeApproved(call)").isNotEmpty())
        assertTrue(handlerEscapeHits("InboxWorker(store).drain()").isNotEmpty())
    }

    @Test
    fun `⑥唯一调度器_新包不造第二个Timer或Scheduler_复用既有schedule层`() {
        val pkg = packageCode()
        assertEquals("新包出现了第二个调度器构造：${secondSchedulerHits(pkg)}", emptyList<String>(), secondSchedulerHits(pkg))
        assertEquals("新包自己声明了 Scheduler 类/对象：${schedulerDeclHits(pkg)}", emptyList<String>(), schedulerDeclHits(pkg))
        val wiring = code("src/main/java/com/example/zhengdao/alwayson/AlwaysOnWiring.kt")
        assertTrue("改约/取消必须撤既有调度器的旧槽", wiring.contains("ScheduleScheduler.cancelSlot(app, old)"))
        assertTrue("新预约必须走既有全量重排入口", wiring.contains("ScheduleRunner.rescheduleAll(app)"))
        assertTrue("预约落既有 ScheduleStore，不另存第二份", wiring.contains("ScheduleStore.of(app)"))
        val timer = code("src/main/java/com/example/zhengdao/alwayson/TimerWake.kt")
        assertTrue("唤醒预约复用 ScheduleTask/ONCE", timer.contains("ScheduleFreq.ONCE"))
        assertFalse("TimerWake 不许自己睡等调度", timer.contains("Thread.sleep"))
    }

    @Test
    fun `⑦不越权_Worker起Run只走engine_send_不碰授权档与工具执行器`() {
        val pkg = packageCode()
        assertEquals("新包出现绕过权限闸的形状：${bypassHits(pkg)}", emptyList<String>(), bypassHits(pkg))
        val starter = code("src/main/java/com/example/zhengdao/alwayson/AlwaysOnRunStarter.kt")
        assertTrue("起 Run 只许走 engine.send（用户同一个入口）", starter.contains("engine.send(sid, event.payload)"))
        assertTrue("没有会话时走 engine.createSession", starter.contains("engine.createSession(title = "))
        val wiring = code("src/main/java/com/example/zhengdao/alwayson/AlwaysOnWiring.kt")
        assertTrue("自动启动先过停机闸", wiring.contains("SafetyWiring.blockAutoStartIfHalted("))

        val engine = code("src/main/java/com/example/zhengdao/baopu/agent/RunEngine.kt")
        assertTrue("引擎仍然持有唯一 GuardPipeline 闸", engine.contains("private val pipeline: GuardPipeline"))
        assertTrue("工具调用仍过 pipeline.execute", engine.contains("pipeline.execute("))
        assertTrue("确认制仍过 AskGovernance.askViaMediator", engine.contains("AskGovernance.askViaMediator("))
        val pipeline = code("src/main/java/com/example/zhengdao/baopu/agent/GuardPipeline.kt")
        assertTrue("管线按授权档读 AskTier", pipeline.contains("private val askTier: () -> AskTier = { AskGovernance.currentTier }"))
        val gov = code("src/main/java/com/example/zhengdao/baopu/agent/AskGovernance.kt")
        for (tier in listOf("STRICT(", "STANDARD(", "DELEGATED(")) {
            assertTrue("三档授权档位仍在：$tier", gov.contains(tier))
        }
    }

    @Test
    fun `①③Handler只落库_启动执行只在Worker侧`() {
        val handler = code("src/main/java/com/example/zhengdao/alwayson/InboxHandler.kt")
        assertTrue("Handler 只调用 store.insertIfAbsent", handler.contains("store.insertIfAbsent(event)"))
        assertEquals("Handler 越界碰了执行链：${handlerEscapeHits(handler)}", emptyList<String>(), handlerEscapeHits(handler))
        val worker = code("src/main/java/com/example/zhengdao/alwayson/InboxWorker.kt")
        assertTrue("Worker 从存储认领 pending", worker.contains("store.claimNext(workerId, clock())"))
        assertTrue("Worker 调注入的 starter 起 Run", worker.contains("starter.start(event, clock())"))
        assertTrue("Worker 回写 done", worker.contains("store.complete("))
        assertTrue("Worker 回写失败原因", worker.contains("store.recordFailure("))
    }

    @Test
    fun `②收件箱落既有库同源_v28迁移与SQL防重原子认领`() {
        val db = code("src/main/java/com/example/zhengdao/baopu/BaopuDb.kt")
        assertTrue("VERSION 应为 28（v28 = 721 event_inbox）", db.contains("const val VERSION = 28"))
        assertEquals("onCreate 与升级链两处都要挂 applyV28Migration", 2, Regex("applyV28Migration\\(db\\)").findAll(db).count())
        assertTrue("迁移体必须存在", db.contains("private fun applyV28Migration(db: SQLiteDatabase)"))
        val freeze = db.lines().indexOfFirst { it.contains("zd-baopu-db") } + 1
        val migrate = db.lines().indexOfFirst { it.contains("private fun applyV28Migration") } + 1
        assertTrue("v28 迁移体在单写线程冻结点之下（零位移）", freeze > 0 && migrate > freeze)

        val sql = code("src/main/java/com/example/zhengdao/baopu/AlwaysOnSql.kt")
        assertTrue("event_inbox 建表", sql.contains("CREATE TABLE IF NOT EXISTS event_inbox"))
        assertTrue("event_id 唯一去重键", sql.contains("event_id TEXT PRIMARY KEY"))
        for (col in listOf("retry_count", "created_at", "updated_at", "finished_at", "last_error")) {
            assertTrue("缺列 $col", sql.contains(col))
        }
        assertTrue("重复投递必须 INSERT OR IGNORE", sql.contains("INSERT OR IGNORE INTO event_inbox"))
        assertTrue("认领必须带 state='pending' 条件更新", sql.contains("WHERE event_id = ? AND state = 'pending'"))
        assertTrue("done 必须校验认领者", sql.contains("WHERE event_id = ? AND state = 'claimed' AND claimed_by = ?"))
        assertTrue("失败要累计重试计数并落原因", sql.contains("retry_count = retry_count + 1") && sql.contains("last_error = ?"))

        val store = code("src/main/java/com/example/zhengdao/alwayson/SqliteInboxStore.kt")
        assertTrue("认领在事务里做", store.contains("d.beginTransaction()") && store.contains("d.setTransactionSuccessful()"))
        assertTrue("只有受影响行数 = 1 才算抢到", store.contains("if (execUpdate(d, update) == 1)"))
        assertTrue("仓库层只用 BaopuDb，不自建库", !store.contains("SQLiteOpenHelper") && !store.contains("openOrCreateDatabase"))
        assertTrue("同源库实现走 BaopuRuntime.db", code("src/main/java/com/example/zhengdao/alwayson/AlwaysOnWiring.kt").contains("BaopuRuntime.db("))

        val pkg = packageCode()
        for (net in listOf("HttpURLConnection", "OkHttp", "Retrofit", "ServerSocket")) {
            assertFalse("常驻原语不上云，不许出现 $net", pkg.contains(net))
        }
    }

    @Test
    fun `⑧失败可见_原因落库落账并写运行日志`() {
        val worker = code("src/main/java/com/example/zhengdao/alwayson/InboxWorker.kt")
        assertTrue("失败原因进存储", worker.contains("store.recordFailure(event.eventId, workerId, next.state, reason, now)"))
        assertTrue("失败原因进账", worker.contains("recordLedger(next)"))
        assertTrue("失败必须写运行日志（UI 可见），不许静默", worker.contains("RunLog.log(\"常驻收件箱：event=\${event.eventId} \$tail：\$reason\")"))
        val ledger = code("src/main/java/com/example/zhengdao/alwayson/InboxLedger.kt")
        assertTrue("账可读回失败原因", ledger.contains("lastFailureReason"))
        assertTrue("账写失败也留日志不静默", ledger.contains("常驻收件箱：账写失败"))
    }
}