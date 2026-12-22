// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十四批 · 校准装配总装：660（身体设定/口径表）→ 722（三行）→ 738（注入）。
//
// 这一层只做三件事（工单边界：只做装配，不改 722 格式、不改 738 触发与预算）：
//   ① 把 738 的 provider 缝接到真源——660 BodyState 出不变量行；658 出现读才出状态读数；669 词表出词档行；
//   ② 触发式敏感层（工单追加）：只在命中 669 区名时给带 source+asOf 的 660 读数，未命中一条都不给；
//   ③ 改设定不重启即生效（追加三：「重建校准块」是内部动作，不设用户按钮）——
//      每轮按"设定文件＋口径表"的指纹现算，指纹变了就重建；状态行不参与指纹（它允许逐场变）。
//
// 不做的事：不写死任何身材数字、不给缺失状态填默认值、不进任何闸、不改判定、不新增检索实现。
package com.example.zhengdao.baopu.calibration

import android.content.Context
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.body.AnatomyZone
import com.example.zhengdao.baopu.facts.FactsGate
import com.example.zhengdao.baopu.state.bodyparts.GenitalShapeFeed
import com.example.zhengdao.baopu.state.bodyparts.GenitalShapeRuntime
import com.example.zhengdao.baopu.state.bodyparts.ProportionCatalog
import com.example.zhengdao.baopu.state.bodyparts.ProportionRuntime
import com.example.zhengdao.baopu.state.need.NeedCardSource
import com.example.zhengdao.baopu.state.need.NeedReading
import com.example.zhengdao.baopu.state.form.BodyState
import com.example.zhengdao.baopu.state.form.FactRange
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.form.GenitalZone
import com.example.zhengdao.baopu.state.readback.BodyReadback
import com.example.zhengdao.baopu.state.workscope.WorkScopeIndex
import com.example.zhengdao.baopu.state.workscope.WorkScopeStore
import com.example.zhengdao.baopu.state.readback.ReadbackLines
import com.example.zhengdao.baopu.worldmodel.SceneSpatialPoseReading
import com.example.zhengdao.baopu.worldmodel.SceneSpatialPoseSource
import com.example.zhengdao.baopu.worldmodel.DefaultSceneInputs
import java.io.File
import java.util.Locale
import org.json.JSONObject

/** 装配层的现算结果：只缓存"不逐场变"的部分（660 状态 + 669 词表 + 指纹）。 */
private data class Snapshot(
    val fingerprint: String,
    val state: BodyState?,
    val setting: BodySetting?,
    /** 1200：由 `_index.json` 显式指认的 roleId → BodyState；无作用域时为空表。 */
    val states: Map<String, BodyState>,
    val zones: List<AnatomyZone>,
    /** 1326：词表读不到时**为什么**读不到（null＝读到了）。空表不许一律说成「669缺失」。 */
    val zonesNote: String?,
    val halted: Boolean,
)

/** 660 → 722 → 738 的真装配。生产端唯一认识 Context 的地方（同 PackTools 房型）。 */
internal object CalibrationAssembly {

    /** 无设定时的不变量行口径——「未设定」，不编默认身材（判据②）。 */
    const val UNSET = "未设定"

    private const val FACTS_DIR = "docs/facts"

    /** 治理级应急关闭位（工作区文件，需 who+confirm 双字段；不是设置页里的日常开关）。 */
    const val REL_HALT = "抱朴记忆/校准/应急关闭.json"
    private const val CALIB_DIR = "抱朴记忆/校准"
    private const val PREPUCE_ZONE = "prepuce"

    /** 1326：真的缺/坏时才用的那一句（与「没供给完」分开说）。 */
    private const val ZONES_MISSING = "669缺失"

    const val ID_RANGE = "SENS-RANGE"
    const val ID_GIRTH = "SENS-GIRTH"
    const val ID_SHAPE = "SENS-SHAPE"
    const val ID_PREPUCE = "SENS-PREPUCE"
    const val ID_VESSEL = "SENS-VESSEL"
    const val ID_ZONE = "SENS-ZONE"

    /** 工作区根：生产由 install 注入；单测直接指临时目录。 */
    @Volatile
    var workspaceProvider: (() -> File?)? = null

    /** 脱敏回执落点（App 私有目录，append-only 单行 JSON）；null ⇒ 只留内存回执。 */
    @Volatile
    var ledgerProvider: (() -> File?)? = null

    @Volatile
    private var snapshot: Snapshot? = null

    /**
     * 1200 · 作用域缝：生产由 install 注入，单测用 [wire] 的三参版直接给 slug。
     * 默认 null＝未归作品——没有作品上下文时不扫任何 `作品/`，旧路径照读。
     * 全 internal：没有新开写口，作品选择由后续单接入，本单只把取数口接通。
     */
    @Volatile
    private var scopeProvider: () -> String? = { null }

    /** 当前作品标识（trim 去空；非法值由 WorkScopeStore 的闸再拒一次）。 */
    fun scopeSlug(): String? = scopeProvider()?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * 1255 · 当前角色缝：与 [scopeProvider] 同一套接法，生产由 install 接到
     * `BaopuRuntime.currentRoleId`，单测用 [wire] 的第四参直接给显式 roleId。
     * 默认 null＝没有选中角色 ⇒ need 取数 absent，**不从角色索引里猜第一个**。
     */
    @Volatile
    private var roleProvider: () -> String? = { null }

    /** 当前角色标识（trim 去空；格式与归属由 WorkScopePaths / NeedCardSource 再验）。 */
    fun roleId(): String? = roleProvider()?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * 一次性把 738 的 provider 缝全部接到真源（重复调用只是重绑同一组闭包）。
     * 1230：need 也走这里——install → wire → `needProvider = { needReading() }`，
     * 与 readbackProvider／lexiconProvider 同一手法，生产端不再留 null。
     */
    fun install(context: Context) {
        val app = context.applicationContext
        wire(
            { BaopuRuntime.workspaceRoot(app) },
            { File(File(app.filesDir, LEDGER_DIR), LEDGER_NAME) },
            { BaopuRuntime.workScopeSlug },
            { BaopuRuntime.currentRoleId },
        )
        // 1249：把上次选中的作品放回运行时缝（SharedPreferences，App 私有）。
        // 1255：同一次 restore 也把角色放回——两份选择同写一份偏好、同一次恢复。
        // 必须在 wire 之后：缝读的是运行时变量，不是安装时的快照。
        // 偏好缺失/坏值 ⇒ 归一成 null ⇒ 未归作品/未选角色，不猜一个顶上。
        WorkScopeSelection.restore(app)
    }

    /**
     * 真正的接线（生产与单测走同一条路，避免"测的是一套、装的是另一套"）：
     * 八根缝＝开关／词表／三行／敏感层／回执／711+719+723 取数／当前作品／当前角色。
     * [role] 默认 null＝未选角色；旧的三参调用照旧，不会吃进第四个默认值。
     */
    fun wire(
        workspace: () -> File?,
        ledger: () -> File?,
        scope: () -> String? = { null },
        role: () -> String? = { null },
    ) {
        workspaceProvider = workspace
        ledgerProvider = ledger
        scopeProvider = scope
        roleProvider = role
        CalibrationGovernance.traceSink = { line -> appendLedger(JSONObject().put(EVENT, line)) }
        CalibrationGovernance.fileHaltProvider = { current().halted }
        CalibrationWiring.enabled = { CalibrationGovernance.on() }
        CalibrationWiring.lexiconProvider = { lexicon() }
        CalibrationWiring.readbackProvider = { lines() }
        // 1230：need 真源——卡（1207/1200 的作用域与归属）→ NeedReading（1187 两态）→ NeedSnapshot。
        // 缺卡／缺读数／越界都由 NeedCardSource 给 Absent，1225 的消费者原样只留「未接入」。
        CalibrationPhysiology.needProvider = { needReading() }
        // 995：立绘比例块与 722 三行同源（660 的身高／头身比／肩峰宽／臂展），对外只给档。
        // 设定缺 ⇒ current().state 为 null ⇒ 块为 null ⇒ 空表 ⇒ 与没有本单逐字节一致；
        // 这里不做"缺了给默认身材"——那正是 774 判据② 要挡的。
        ProportionRuntime.install({
            current().state?.let { s ->
                ProportionCatalog.blockOf(
                    stature = s.spec.heightCm,
                    headBody = s.frame.ratios.headBody.value,
                    shoulder = s.frame.ratios.shoulder.value,
                    armSpan = s.frame.ratios.armSpan.value,
                )
            }
        })
        // 1103：867 的下体形状结论进写作上下文——挂在 738 尾部同一片追加段（比例块之后、外观卡之前）。
        // 1121：**真源接上了**——块源不再是空手，而是现取 660 的 BodyState 交给 867 的翻译层。
        // 1103 当时留的原话是「真源落地时只改这一个实参」：本单确实只改了这一个实参，
        // 738 的缝（bodyLineProviders）、867 的五件判定、1103 的运行时一个字都没动。
        // 取不到 / 七档没写 ⇒ GenitalShapeFeed 返回 null ⇒ 空表 ⇒ 与没有本单逐字节一致
        // （不编默认身子这条纪律照旧：缺一档就整块不出，不拿中性档凑一行）。
        GenitalShapeRuntime.install({ GenitalShapeFeed.blockOf(current().state) })
        // ② PhysiologyProvider 的缝在 CalibrationPhysiology.sceneProvider
        //    ——【1236 明文决定·2026-12-07；1369 显式放宽·2026-12-17】
        //    1236 判「无逐场档位真源 ⇒ 生产端恒 null」，并留口：真源出现须另单接入、该决定不放宽，
        //    除非该单显式改它。本单 1369 即该另单，逐条对账：
        //      · 真源＝角色卡同目录《生理读数.json》，走 1207/1200 的卡归属与 1167 作用域闸，
        //        与 1230 的《需要读数.json》同一套管法——卡只当身份锚点，动态档不写进卡内，
        //        不在 1229 SceneSpec/SceneState 里另开字段、不另造一套场景契约；
        //      · 六类档位精确匹配 658 档表（不走会夹取的 of()），且必须带 source＋asOf；
        //      · 缺卡/缺档/越界/无出处一律 null ⇒ 消费者原样留「未接入」，绝不拿 BASELINE 顶上。
        //    只接这一根既有缝：658 求解器与 722 状态行格式一个字未动。
        CalibrationPhysiology.sceneProvider = { physioScene() }
        // 1452 · 空间姿态真源缝：卡同目录《空间姿态.json》→ SceneSpatialPoseReading → 1428 探针。
        // 与 1369  Physiological 读数同一套管法（作用域闸 + 卡归属 + source/asOf 齐），缺档 ⇒ null
        // ⇒ 默认场景源那一拍不写 pose 口、不造单位位姿（fail-closed 仍归 1428 poseVerdict）。
        SceneSpatialPoseSource.install { spatialPoseReading() }
        // 1468：默认场景四字段里的 penile/prostate 真源缝——卡同目录《场景输入.json》，
        // 与 1369《生理读数.json》同一套卡归属与作用域闸；缺卡/缺档/坏档 ⇒ 对应字段 null。
        DefaultSceneInputs.install { sceneInputReading() }
        CalibrationWiring.entryProvider = { zones -> entries(zones) }
        CalibrationWiring.notesObserver = { notes -> observe(notes) }
        // ③ FactsProvider：711 索引 / 719 事实片 / 723 变体的取数（只读原文，解析在 738 那侧复用）。
        CalibrationWiring.observableProvider = { factsJson(OBSERVABLE_NAME) }
        CalibrationWiring.factsProvider = { factsJson(FACT_SLICES_NAME) }
        CalibrationWiring.variantProvider = { factsJson(VARIANTS_NAME) }
        // 1330 · [角色卡] 摘要接进 738 尾部（1215 辨识四组的唯一生产消费者，CONSUMER = b）。
        // 走现成的多贡献者出口 addBodyLine（852/995/1103/1106/1125/神经读数同一条），不另开缝。
        // 现读当前作品/角色卡：无作用域/缺卡/坏卡 ⇒ 空表；只 Loaded 才透传 1215 的 ≤2 行摘要。
        CalibrationWiring.addBodyLine {
            RecognizableNotes.lines(workspaceProvider?.invoke(), scopeSlug(), roleId())
        }
    }

    /**
     * 1230 建管道 / 1255 接显式角色：need 取数的唯一入口（被上面那条闭包现读，
     * 不进指纹、不缓存——状态逐场变）。
     *
     * 角色只认「人点选的当前角色」这一条：无选中 ⇒ rid 为 null ⇒ Absent；
     * 绝不从 `_index.json` 的角色名单里猜第一个（`singleOrNull()` 已删），
     * 也不拿某一个人的读数替另一个人认领（1200/1218 的归属纪律）。
     * 作品与角色是否匹配由 NeedCardSource 的卡存在性与路径闸再验一次。
     */
    private fun needReading(): NeedReading {
        val root = workspaceProvider?.invoke()
        val slug = scopeSlug()
        val rid = roleId()
        return NeedCardSource.reading(root, slug, rid)
    }

    /**
     * 1369 · 生理真源唯一取数口（被上面那条闭包现读，不进指纹、不缓存——状态逐场变）。
     * 作品/角色两根缝与 need 同源：无选中角色 ⇒ null，绝不从角色索引里猜第一个。
     * 取不到 / 六档缺一 / 无出处 ⇒ PhysioCardSource 给 null ⇒ 空表 ⇒ 与没有本单逐字节一致。
     */
    private fun physioScene(): PhysioScene? =
        PhysioCardSource.scene(workspaceProvider?.invoke(), scopeSlug(), roleId())

    /**
     * 1452 · 空间姿态真源：卡同目录《空间姿态.json》→ SceneSpatialPoseReading。
     * 现读、不缓存；缺卡/缺档/越界/无出处一律 null ⇒ 默认场景源那一拍不写 pose 口。
     */
    private fun spatialPoseReading(): SceneSpatialPoseReading? =
        SpatialPoseCardSource.reading(workspaceProvider?.invoke(), scopeSlug(), roleId())
    /** 1468 · 场景输入真源唯一取数口（被 DefaultSceneInputs 的缝现读，不进指纹、不缓存）。 */
    private fun sceneInputReading(): SceneInputReading? =
        SceneInputCardSource.reading(workspaceProvider?.invoke(), scopeSlug(), roleId())

    /** 真源原文：文件不在/读不动 ⇒ 空串（解析端拿到空表，不编条目）。 */
    fun factsJson(name: String): String {
        val root = workspaceProvider?.invoke() ?: return ""
        val file = File(File(root, FACTS_DIR), name)
        return runCatching { if (file.isFile) file.readText() else "" }.getOrDefault("")
    }

    /** 「重建校准块」：丢掉现算缓存。内部动作，没有按钮、不需要重启（追加三）。 */
    fun rebuild() {
        snapshot = null
    }

    /** 测试收尾：回到"未装配"，与"没有本单"逐字节一致（判据⑥）。 */
    fun resetForTest() {
        snapshot = null
        workspaceProvider = null
        ledgerProvider = null
        scopeProvider = { null }
        roleProvider = { null }
        CalibrationPhysiology.sceneProvider = null
        CalibrationPhysiology.needProvider = null
        SceneSpatialPoseSource.detach()
        DefaultSceneInputs.detach()
        ProportionRuntime.resetForTest()
        GenitalShapeRuntime.resetForTest()
        CalibrationGovernance.resetForTest()
        CalibrationWiring.resetForTest()
    }

    // ── ① 三行（722 是唯一格式源）────────────────────────────────────────

    /** 三行现算：不变量行吃 660，状态行吃 658（缺位＝722 的留位），词档行吃 669。 */
    fun lines(): ReadbackLines {
        val s = current()
        return ReadbackLines(
            invariant = invariantLine(s),
            status = CalibrationPhysiology.statusLine(),
            vocab = vocabLine(s),
        )
    }

    private fun invariantLine(s: Snapshot): String {
        val state = s.state ?: return "${BodyReadback.INVARIANT_TAG} $UNSET（660无设定）"
        return ReadbackLines.clip(BodyReadback.invariantLine(state))
    }

    private fun vocabLine(s: Snapshot): String {
        // 1326①：空表有两种来路，话得分开说——「还没供给完」不是「669缺失」。
        if (s.zones.isEmpty()) return "${BodyReadback.VOCAB_TAG} ${ReadbackLines.UNWIRED}（${s.zonesNote ?: ZONES_MISSING}）"
        return ReadbackLines.clip(BodyReadback.vocabLine(s.zones))
    }

    /** 触发词表：区名一律取 669 词表，词表读不到才回落 738 的内置兜底表。 */
    fun lexicon(): CalibrationLexicon {
        val names = current().zones.map { it.name }.filter { it.isNotBlank() }
        return if (names.isEmpty()) CalibrationLexicon.MINIMAL else CalibrationLexicon.MINIMAL.copy(zoneNames = names)
    }

    // ── ② 触发式敏感层（命中 669 区名才给，每条自带 source+asOf）──────────

    /** [matchedZones] 为空 ⇒ 一条都不给：未命中零注入，也不写回执（工单追加·纪律①③）。 */
    fun entries(matchedZones: List<String>): List<SourceEntry> {
        if (matchedZones.isEmpty()) return emptyList()
        val s = current()
        val g = s.state?.genital ?: return emptyList()
        val meta = s.setting ?: return emptyList()
        val out = ArrayList<SourceEntry>()
        out += rangeEntry(ID_RANGE, "勃起长度区间", g.lengthRangeMm)
        out += rangeEntry(ID_GIRTH, "直径区间", g.diameterRangeMm)
        out += textEntry(ID_SHAPE, "形态${g.shape}·弯曲${g.bendDirection}·表面${g.surfaceGrade}", meta)
        out += textEntry(ID_VESSEL, "青筋${g.vesselVisibility}", meta)
        out += g.zones.filter { it.zoneId == PREPUCE_ZONE }.map { zonePrepuceEntry(it) }
        out += g.zones.filter { it.name in matchedZones }.map { zoneEntry(it) }
        return out
    }

    private fun rangeEntry(id: String, label: String, r: FactRange): SourceEntry = SourceEntry(
        id = id, text = "$label ${num(r.low)}–${num(r.high)}${r.unit}", source = r.source, asOf = r.asOf,
    )

    private fun textEntry(id: String, text: String, meta: BodySetting): SourceEntry =
        SourceEntry(id = id, text = text, source = meta.source, asOf = meta.asOf)

    private fun zoneEntry(z: GenitalZone): SourceEntry = SourceEntry(
        id = "$ID_ZONE-${z.zoneId}",
        text = "${z.name}半径${num(z.radiusMm.low)}–${num(z.radiusMm.high)}${z.radiusMm.unit}·表面${z.surfaceGrade}",
        source = z.radiusMm.source,
        asOf = z.radiusMm.asOf,
    )

    private fun zonePrepuceEntry(z: GenitalZone): SourceEntry = SourceEntry(
        id = "$ID_PREPUCE-${z.zoneId}",
        text = "${z.name}${if (z.retractable) "可回缩" else "常态覆盖"}",
        source = z.radiusMm.source,
        asOf = z.radiusMm.asOf,
    )

    private fun num(v: Double): String =
        if (!v.isFinite()) ReadbackLines.UNWIRED else String.format(Locale.ROOT, "%.1f", v)

    // ── ③ 指纹现算：改设定不重启即生效；状态行不参与（逐场变）────────────

    private fun current(): Snapshot {
        val root = workspaceProvider?.invoke()
        val stamp = fingerprintOf(root)
        val cached = snapshot
        if (cached != null && cached.fingerprint == stamp) return cached
        return build(root, stamp).also { fresh ->
            val before = cached?.halted
            if (before != null && before != fresh.halted) CalibrationGovernance.traceHalt(fresh.halted)
            snapshot = fresh
        }
    }

    private fun build(root: File?, stamp: String): Snapshot {
        val slug = scopeSlug()
        val legacy = if (slug == null) CalibrationBodySource.feed(root, null, null) else null
        // 名单只从 _index.json 来；逐 roleId 现读卡（卡优先，Missing 才回 legacy 并标 source）。
        val roles = if (slug == null) emptyList() else WorkScopeStore.roleIdsFromIndex(root, slug)
        val feeds = LinkedHashMap<String, CalibrationBodySource.BodyFeed>()
        roles.forEach { rid -> feeds[rid] = CalibrationBodySource.feed(root, slug, rid) }
        val states = LinkedHashMap<String, BodyState>()
        feeds.forEach { (rid, f) -> f.state?.let { states[rid] = it } }
        // 1326①：词表经消费侧唯一门读——先问供给相位再谈文件。
        // 冷启抢跑 ⇒ Unavailable（还没供给完）；已就绪但文件不在/解析不过 ⇒ Missing（真的缺/坏）。
        val zoneRead = if (root == null) null else FactsGate.zones(root)
        return Snapshot(
            fingerprint = stamp,
            setting = if (slug == null) legacy?.setting else feeds.values.firstNotNullOfOrNull { it.setting },
            // 无作用域走未归作品旧路径；有作用域时只有名单恰一个才出全局 [身体] 行——
            // 多男主各取各的在 states 里，全局行不替任何一个人认领（不串值）。
            state = if (slug == null) legacy?.state else states.values.singleOrNull(),
            states = states,
            zones = (zoneRead as? FactsGate.ZonesRead.Ready)?.zones ?: emptyList(),
            zonesNote = zoneRead?.let { FactsGate.noteOf(it) },
            halted = haltFileOf(root)?.let { CalibrationGovernance.sealOk(it) } == true,
        )
    }

    /**
     * 治理只读的一行来源账：来源／落点／坏卡 code。读数里必须能看见「是不是回落」。
     * 无作用域 ⇒ 未归作品旧路径；有作用域但索引无人 ⇒ 明确 none，不冒充 legacy。
     */
    fun bodyFeedLine(): String {
        val root = workspaceProvider?.invoke()
        val slug = scopeSlug()
        if (slug != null && WorkScopeStore.roleIdsFromIndex(root, slug).isEmpty()) {
            return "来源=none｜角色索引为空"
        }
        val rid = if (slug == null) null else WorkScopeStore.roleIdsFromIndex(root, slug).firstOrNull()
        val f = CalibrationBodySource.feed(root, slug, rid)
        val codes = if (f.codes.isEmpty()) "" else "｜codes=${f.codes.joinToString(",")}"
        // 1269：卡上三轴档的只读投影（档名＋档序）。肌肉档同时已进 660；
        // 骨架／体脂只在这里被读出来给人看，660 一个都不取（1261 的源侧限制）。
        val axis = f.setting?.axis?.let { a -> "｜轴=${a.line()}" }.orEmpty()
        return "来源=${f.sourceTag}｜落点=${f.rel ?: "-"}$codes$axis"
    }

    /**
     * 治理级应急关闭位（工作区文件，重启仍生效）：`{who,confirm}` 两个字段都对上治理口径才算按下去。
     * 这不是日常开关——设置页里没有它，写它的人必须是治理角色，且每次生效都留痕（判据：追加三）。
     */
    private fun haltFileOf(root: File?): String? {
        if (root == null) return null
        val file = File(root, REL_HALT)
        return runCatching { if (file.isFile) file.readText() else null }.getOrNull()
    }

    /** 指纹＝设定文件、开关位与口径表每张表的名字＋大小＋改动时间（只 stat，不读内容）。 */
    private fun fingerprintOf(root: File?): String {
        if (root == null) return NO_ROOT
        val parts = ArrayList<String>()
        CalibrationBodySource.specFile(root)?.let { parts += stampOf(it) }
        // 卡是人手改的文件：指纹取内容 sha（不是只看 mtime），改一个字也重建；
        // 卡不存在时才退到身体文件的时间戳（兼容回落路径同样要热生效）。
        scopeSlug()?.let { slug ->
            WorkScopeStore.roleIdsFromIndex(root, slug).forEach { rid ->
                val card = runCatching { CardSheetTemplate.cardFile(root, slug, rid) }.getOrNull()
                if (card?.isFile == true) {
                    val text = runCatching { card.readText() }.getOrNull().orEmpty()
                    parts += "card:$rid:${WorkScopeIndex.sha256(text)}"
                } else {
                    WorkScopeStore.bodyFile(root, slug, rid)?.let { parts += stampOf(it) }
                }
            }
        }
        File(root, CALIB_DIR).listFiles()?.sortedBy { it.name }?.forEach { parts += stampOf(it) }
        File(root, FACTS_DIR).listFiles()?.sortedBy { it.name }?.forEach { parts += stampOf(it) }
        return parts.joinToString("|")
    }

    private fun stampOf(f: File): String = "${f.name}:${f.length()}:${f.lastModified()}"

    // ── ④ 回执（脱敏：只有条数与类别，没有身体数值）──────────────────────

    private fun observe(notes: List<String>) {
        CalibrationGovernance.setReceipt(CalibrationGovernance.receiptOf(notes))
        val receipt = CalibrationGovernance.lastReceipt ?: return
        appendLedger(
            JSONObject()
                .put("entries", receipt.entryCount)
                .put(CATEGORIES, receipt.categories.joinToString(",")),
        )
    }

    private fun appendLedger(payload: JSONObject) {
        val file = ledgerProvider?.invoke() ?: return
        runCatching {
            file.parentFile?.mkdirs()
            file.appendText(payload.put("atMs", System.currentTimeMillis()).toString() + "\n")
        }
    }

    /** 治理只读摘要：只有原因与计数，不含任何身体数值。 */
    fun statusLineSummary(): String {
        val s = current()
        val root = workspaceProvider?.invoke()
        val slug = scopeSlug()
        val rid = if (slug == null) null else WorkScopeStore.roleIdsFromIndex(root, slug).firstOrNull()
        val why = if (slug != null && rid == null) "角色索引为空"
        else CalibrationBodySource.degradeReason(root, slug, rid)
        val body = if (s.state == null) "身体$UNSET（$why；${bodyFeedLine()}）" else "身体已装配"
        val phys = "状态:${CalibrationPhysiology.wiredCount()}/4项带真读数"
        val zones = if (s.zones.isEmpty()) ReadbackLines.UNWIRED else "${s.zones.size}区"
        val gate = if (s.halted) " · 应急关闭中" else ""
        return "$body · $phys · 词档$zones$gate"
    }

    /**
     * 一千零九十五批定义、一千二百批改归属口径：形态源索引由 `_index.json` **显式指认**，
     * 不再靠「角色恰一个」推。名单里两个男主就出两条，各取各的卡（卡 Missing 才回落到 legacy）；
     * 无作用域（未归作品旧路径）时没有身份映射 ⇒ 空表——缺源由 1042 明说理由，
     * 绝不拿单例身材充数，更不把 A 的身子挂到 B 身上。
     */
    fun appearanceBodyRoles(roleIds: () -> Set<String>): Map<String, BodyState> {
        val states = current().states
        if (states.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, BodyState>()
        roleIds().forEach { rid -> states[rid]?.let { out[rid] = it } }
        return out
    }

    /**
     * 一千一百二十一批 · 下体七档的归属：**与 [appearanceBodyRoles] 是同一份索引**，不新造第二套。
     *
     * 为什么单独起个名字而不是让调用方直接叫 `appearanceBodyRoles`：这七个字段（长／粗／弯／
     * 头型／皮量／发育／时相）是 1121 才挂到 [BodyState] 上的，消费方按名字找「下体档归谁」时
     * 不该被迫去读 1095 的外观三源；而**机制一个都没加**——这里直接委托，改一处两处同时变，
     * 不会出现「外观按一套规矩认归属、下体按另一套」的分叉。
     *
     * 738 尾部那条贡献者签名是 `() -> List<String>`（1103 定的，本单不改），没有 roleId 入参：
     * 全局那一份仍按「未归作品才出」处理；需要按角色取七档的消费方（多角色单、按角色出外观
     * 读数的那类）从这里拿，认的仍是 [appearanceBodyRoles] 这一份 `_index.json` 显式映射。
     */
    fun genitalBodyRoles(roleIds: () -> Set<String>): Map<String, BodyState> = appearanceBodyRoles(roleIds)

    private const val LEDGER_DIR = "calibration"
    private const val LEDGER_NAME = "注入账.jsonl"
    private const val EVENT = "event"
    private const val CATEGORIES = "categories"
    private const val NO_ROOT = "no-root"

    /** 711 / 719 / 723 三张真源表在 docs/facts 下的文件名。 */
    private const val OBSERVABLE_NAME = "observable-index.json"
    private const val FACT_SLICES_NAME = "fact-slices.json"
    private const val VARIANTS_NAME = "variants.json"
}
