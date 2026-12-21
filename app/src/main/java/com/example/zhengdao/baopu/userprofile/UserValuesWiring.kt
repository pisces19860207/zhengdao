// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百五十批 · 931 用户画像的真实表达采集**生产接线**（采集 → 落盘 → 门面可读）。
//
// 由来：1430 的 `UserValuesSource.record()` 在 main 上只有测试在调；本件把真实用户消息
// （会话库 `message` / `part`，role='user' 的正文）读出来 → [UserValuesIntake] 只抽显式
// 自述/回话 → 合并进 `抱朴记忆/用户画像/价值观表达.json` → [UserValuesSource.record] 落盘。
// 落盘后 `WorldModel.userValues(rootPath, nowMs)` 经 1430 的只读口即可读到同一份画像。
//
// 纪律：
//   · 只认 role='user' 的消息；assistant 正文只当「上一句问话」用来判回话，
//     绝不作为表达来源（R2：非用户来源 / 缺原话一律被拒，不落盘）。
//   · atMs 取消息行的 created_at（最后一次真实表达时间，R4），不取当前时钟。
//   · 八轴缺一 ⇒ 未说出的轴不补默认档；读侧 [UserValuesSource.readValues] 仍返回 null（absent）。
//   · 失败不抛进收工链（外层 TriggerWiring safe 兜底）；无新表达不重写文件（幂等）。
package com.example.zhengdao.baopu.userprofile

import android.content.Context
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.state.profile.UserValueAxis
import java.io.File

/** 会话库里的一条文本消息行（真实用户/助手正文；只读，不落别处）。 */
internal data class ChatTextRow(
    val id: Long,
    val sessionId: Long,
    val role: String,
    val createdAt: Long,
    val text: String,
)

/** 931 画像真实表达采集的生产入口（收工旁路）：读真实用户消息 → 抽取 → 落盘。 */
internal object UserValuesWiring {

    private const val ROLE_USER = "user"
    private const val ROLE_ASSISTANT = "assistant"

    /** 每次收工回看最近多少条会话文本（会话上下文 + 问答配对；幂等合并不重记）。 */
    private const val RECENT_LIMIT = 200

    /**
     * 收工触发（TriggerWiring.onRunSettled 的旁路）：从真实会话库读最近文本，
     * 只把用户消息抽成显式表达并合并落盘。返回本次新增表达条数（0＝无新增/无源）。
     */
    fun onRunSettled(ctx: Context, sessionId: Long? = null): Int {
        val root = runCatching { BaopuRuntime.workspaceRoot(ctx) }.getOrNull() ?: return 0
        val rows = runCatching { readChatRows(ctx, sessionId) }.getOrDefault(emptyList())
        if (rows.isEmpty()) return 0
        return ingestChatRows(root, rows)
    }

    /**
     * 纯参数生产入口（JVM 可直测；onRunSettled 从会话库读出 [ChatTextRow] 后调这里）。
     *
     * @param root 工作区根（画像落在 `root/抱朴记忆/用户画像/价值观表达.json`）
     * @param rows 会话文本行（可含 assistant；非 user 行绝不作为表达来源）
     * @return 新增表达条数；无新表达 / 写盘失败 ⇒ 0
     */
    fun ingestChatRows(root: File, rows: List<ChatTextRow>): Int {
        val utterances = utterancesFrom(rows)
        if (utterances.isEmpty()) return 0
        return ingest(root, utterances)
    }

    /** 文本行 → 用户表达（R2：只有 role=='user' 的行能成为表达；R4：时刻取行 created_at）。 */
    internal fun utterancesFrom(rows: List<ChatTextRow>): List<UserUtterance> {
        val lastAssistant = HashMap<Long, String>()
        val out = ArrayList<UserUtterance>()
        for (row in rows.sortedBy { it.id }) {
            when (row.role) {
                ROLE_USER -> out += utteranceOf(row, lastAssistant[row.sessionId].orEmpty())
                ROLE_ASSISTANT -> lastAssistant[row.sessionId] = row.text
                else -> Unit
            }
        }
        return out
    }

    private fun utteranceOf(row: ChatTextRow, previousQuestion: String): UserUtterance {
        val questionAxis = questionAxisOf(previousQuestion)
        val source = if (questionAxis != null) ExpressionSource.REPLY else ExpressionSource.SELF_REPORT
        return UserUtterance(
            speaker = UtteranceSpeaker.USER,
            source = source,
            text = row.text,
            atMs = row.createdAt,
            question = if (source == ExpressionSource.REPLY) previousQuestion else "",
        )
    }

    /** 上一句问话是否明确在问某一个轴（只认明确问句，否则用户这句按自述处理）。 */
    private fun questionAxisOf(question: String): UserValueAxis? {
        if (question.isBlank() || !looksLikeQuestion(question)) return null
        return UserValuesIntake.axesIn(question).singleOrNull()
    }

    private fun looksLikeQuestion(text: String): Boolean =
        text.contains('？') || text.contains('?') || text.contains('吗') ||
            text.contains("多看重") || text.contains("怎么排")

    /** 抽取 + 合并 + 落盘（唯一调 [UserValuesSource.record] 的生产处，R1）。 */
    private fun ingest(root: File, utterances: List<UserUtterance>): Int {
        val incoming = utterances.flatMap { UserValuesIntake.extract(it) }
        if (incoming.isEmpty()) return 0
        val merged = ArrayList(readExisting(root))
        var added = 0
        for (expr in incoming) {
            if (merged.any { same(it, expr) }) continue
            merged += expr
            added++
        }
        if (added == 0) return 0
        return if (UserValuesSource.record(root, merged)) added else 0
    }

    private fun readExisting(root: File): List<UserExpression> {
        val file = File(root, UserValuesSource.REL_PATH)
        if (!file.isFile) return emptyList()
        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return emptyList()
        return UserValuesSource.parse(text)
    }

    private fun same(a: UserExpression, b: UserExpression): Boolean =
        a.axis == b.axis && a.level == b.level && a.quote == b.quote &&
            a.source == b.source && a.atMs == b.atMs

    /** 会话库只读：最近 200 条 user/assistant 文本（每条取首个 text part；倒序取再正序）。 */
    private fun readChatRows(ctx: Context, sessionId: Long?): List<ChatTextRow> {
        val db = BaopuRuntime.db(ctx)
        val where = if (sessionId != null) "AND m.session_id = ? " else ""
        val args: Array<String>? = if (sessionId != null) arrayOf(sessionId.toString()) else null
        return db.read { d ->
            val out = ArrayList<ChatTextRow>()
            d.rawQuery(
                "SELECT m.id, m.session_id, m.role, m.created_at, p.payload FROM message m " +
                    "JOIN part p ON p.message_id = m.id " +
                    "WHERE m.role IN ('user','assistant') AND p.id = (" +
                    "SELECT MIN(p2.id) FROM part p2 WHERE p2.message_id = m.id AND p2.kind = 'text') " +
                    where +
                    "ORDER BY m.id DESC LIMIT $RECENT_LIMIT",
                args,
            ).use { c ->
                while (c.moveToNext()) {
                    out += ChatTextRow(
                        id = c.getLong(0),
                        sessionId = c.getLong(1),
                        role = c.getString(2) ?: "",
                        createdAt = c.getLong(3),
                        text = c.getString(4) ?: "",
                    )
                }
            }
            out.reverse()
            out
        }
    }
}
