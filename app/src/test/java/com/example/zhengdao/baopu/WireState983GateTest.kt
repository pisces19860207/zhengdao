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

    /**
     * 被接设施的原文字节指纹：哈希变 = 有人改了判定语义（Z3）；只加调用点不会动这些目录。
     *
     * **2026-12-01 重钉（ci #2261 / emit #412）**：原值是在 Windows 工作树上算的
     * （CRLF 字节 ＋ `\` 分隔的相对路径），而 CI 是 Linux（LF ＋ `/`）⇒
     * 同一棵树两套指纹；983 的 feat 提交恰好没单独跑过 CI（首个带它的 CI 轮就是
     * 4180f8dbf），所以第一次撞上就红。
     * 口径同 862 的教训：**指纹以仓库内形态为基准**——[hashFiles] 现在先把 CRLF 折成 LF、
     * 相对路径统一用 `/`，两台机器算同一份；下方 7 个值就是仓库形态的摘要。
     */
/**
 * 每个设施在**本单钉指纹那一刻**的文件名单（相对设施目录）。
 *
 * 为什么要名单、不只按目录 walk（2026-12-01 教训，868 撞红）：
 * 本闸的意图是「**被接设施的判定语义不许被改**」，但原实现是对整目录 walk 算
 * SHA-256 —— 于是**后续哪一单往这些包里新增文件，也会被判成「语义被改」**。
 * 868（下体动态）就因此撞红：它新增 6 个 `Dynamics*.kt` 到 `state/erect/`，
 * 一个既有文件都没动。
 *
 * 改成显式名单后：**新增文件不再算改动**（名单里没有它）；**改既有文件仍必红**
 * （名单里有它、内容进哈希）；**删/改名也必红**（文件不见了）。
 * 已核：按这份名单复算，7 个设施的哈希与下方 `facilityHash` 的钉值**逐一相同**
 * ⇒ 本次只是把范围缩到「当时那批文件」，**一个期望值都没改**。
 */
private val facilityFiles = mapOf(
        "anatomy" to listOf("AnatomyCore.kt", "AnatomyMapping.kt", "AnatomyRegion.kt", "ConstraintEngine.kt", "ExistingAnatomyMapping.kt", "FrameResolver.kt", "RegionCatalog.kt", "RegionSpec.kt", "ShapeAdapter.kt", "Subzone.kt", "TopologyGraph.kt", "TorsoRegionExample.kt", "Validation.kt", "Zone.kt"),
        "erect" to listOf("ErectChecks.kt", "ErectGrades.kt", "ErectGuard.kt", "ErectReading.kt", "ErectSheet.kt", "ErectSource.kt", "ReflexChecks.kt", "ReflexEvent.kt", "ReflexGrades.kt", "ReflexGuard.kt", "ReflexSheet.kt", "ReflexSource.kt"),
        "wet" to listOf("WetChecks.kt", "WetClock.kt", "WetGrades.kt", "WetRenderer.kt", "WetRule.kt", "WetSolver.kt"),
        "thermo" to listOf("Thermo.kt", "ThermoChecks.kt", "ThermoClock.kt", "ThermoEval.kt", "ThermoGrades.kt", "ThermoModel.kt", "ThermoRenderer.kt", "ThermoRules.kt"),
        "smell" to listOf("Odor.kt", "OdorChecks.kt", "OdorGrades.kt", "OdorModel.kt", "OdorRefs.kt", "OdorRenderer.kt", "OdorRules.kt", "OdorWords.kt"),
        "view" to listOf("Frustum.kt", "Projection.kt", "SceneNodeRef.kt", "ViewChecks.kt", "ViewGrades.kt", "Viewpoint.kt"),
        "frame" to listOf("FrameCatalog.kt", "FrameChecks.kt", "FrameGrades.kt", "FrameGuard.kt", "FrameReading.kt"),
)

    private val facilityHash = mapOf(
        // 1429 重钉：anatomy/ExistingAnatomyMapping.kt 加 scrotum→ImpactSite.SCROTUM 一条（775 新 code）；
        // 既有 14 码逐字未动、映射语义只是新增。指纹按本文件 hashFiles 同算法独立复算。
        "anatomy" to "ca0380d9f5327ce25818dfdfd836a121018dd7b54f6d3636d310c63fa9bebe42",
        "erect" to "11ec01b2be18a771921ccbb5a69b077a045b5378e6b19f8c92c61b29a4718c81",
        // 1032 重钉：两处域内时钟由自持 object 改为注入 Clock，判定语义/常量未变
        // （六例行为对比＋12 常量实算见 ClockDomainInjectTest／check-clock-domain-1032.py）。
        // 指纹按本文件 hashFiles 同算法独立复算；名单未扩、其它 5 处钉值一字未动。
        "wet" to "2f472fa9dd604d3c85fcf01d26b06f4c98ba19a939cbc550cbd90d231a2a11a0",
        // 913 重钉：Thermo.kt 文件头加五条“不声称什么”声明（仅注释、零代码行改动）；
        // 新增 P0 契约 7 文件按 1020 逐条登记于 facilityAdditions["thermo"]，不进本指纹名单。
        "thermo" to "de8f4da70159d6d23e6ef413640b00beb3bf0667738a742e8d1fcc399091a3db",
        "smell" to "ec76786d65fae39971c277737cac7ce506d203cfc7de2515c66cdfb9151704d7",
        "view" to "b742f2a033582cba76a0d5fa7579fa45bfee00ed79ac5b89fb88a2552364bc8e",
        // 1429 重钉：frame/FrameCatalog.kt、FrameChecks.kt 的计数锁 14→15（加 775 正式子区 code scrotum）；
        // 判定语义不变，仅计数随 775 表扩到 15 码。指纹按本文件 hashFiles 同算法独立复算。
        "frame" to "1b692531d281e52f7c3b0a2901caf94f7ef01453ddf88e7f882275401e787cc9",
    )

    /**
     * 1020 · 设施新增文件登记（facilityAdditions）。
     *
     * 983 改成显式名单后「新增文件不再触发哈希红」，后批新增件一度无人登记；
     * 1020 要求：新增的 .kt 必须逐条登记 文件＋批次＋谁用/为什么（用途），
     * 未登记的新增 ⇒ 红（G4），登记了但文件不见了 ⇒ 也红。
     * 既有 [facilityFiles] 名单与 [facilityHash] 钉值一字未动。
     */
    private data class FacilityAddition(val file: String, val batch: String, val purpose: String)

    private val facilityAdditions: Map<String, List<FacilityAddition>> = mapOf(
        "anatomy" to listOf(
            FacilityAddition("DeclaredTopologyGraph.kt", "1376", "918 TopologyGraph 实现；WorldModel.anatomy／SimStep.anatomyTopology 只读出口"),
            FacilityAddition("DeclaredShapeAdapter.kt", "1427", "918 ShapeAdapter 实现；WorldModel.anatomyShape／SimStep.anatomyShape 只读出口"),
            FacilityAddition("DeclaredConstraintEngine.kt", "1427", "918 ConstraintEngine 实现；WorldModel.anatomyConstraints／SimStep.anatomyConstraints 只读出口"),
            FacilityAddition("PelvicFrame.kt", "919", "G1 骨盆参考系：唯一 FrameId.PART(pelvis) 父系 WORLD＋一条 FrameEdge＋单位位姿；WorldModel.pelvicFrame／SimStep 只读留痕"),
            FacilityAddition("RegionFrames.kt", "919", "G1 区域 LocalFrame 表（pelvis←perineum←penis←glans）；防环走 916 FrameGraph.validate、变换只走 Transform3"),
            FacilityAddition("RegionAnchor.kt", "919", "G1 区域锚点（ROOT@part:pelvis／DISTAL@part:glans），用 916 PointRef 带帧锚点"),
        ),
        "erect" to listOf(
            FacilityAddition("DynamicsChecks.kt", "868", "下体动态四维判据（DynamicsChecks.all／sceneLine）"),
            FacilityAddition("DynamicsGrades.kt", "868", "下体动态八套枚举（起速／维持／消退／半硬态等）"),
            FacilityAddition("DynamicsGuard.kt", "868", "下体动态包自有闸"),
            FacilityAddition("DynamicsReading.kt", "868", "下体动态读数（三源／回落／两段落）"),
            FacilityAddition("DynamicsSheet.kt", "868", "下体动态四维表与整张单"),
            FacilityAddition("DynamicsSource.kt", "868", "下体动态口径常量"),
            FacilityAddition("PremonitionChecks.kt", "1022", "射精前兆三征判据 P1'–P12；SimStep.semenPremonition／WorldModel.semenPremonition 只读出口调用"),
            FacilityAddition("PremonitionGrades.kt", "1022", "射精前兆档位：三征三值／呼吸四档／肌肉绷四区四档／渗液四档／射精类型／流精场景／四类液体事件"),
            FacilityAddition("PremonitionGuard.kt", "1022", "射精前兆包自有闸（确定结论／未知折成未见／渗稠合并／液体替换／数值／医学）"),
            FacilityAddition("PremonitionReading.kt", "1022", "射精前兆读数：三征独立三值＋类型维度＋oozeEvent 独立轴"),
            FacilityAddition("PremonitionSheet.kt", "1022", "射精前兆两栏输出（signs＋inference）与整张单"),
            FacilityAddition("PremonitionSource.kt", "1022", "射精前兆口径常量与 730 节拍对齐（BreathCadence730）"),
            FacilityAddition("AfterglowChecks.kt", "957", "高潮·不应期判据 E1–E12 纯函数；SimStep.afterglow／WorldModel.afterglow 只读出口调用"),
            FacilityAddition("AfterglowEvent.kt", "957", "高潮后声明输入模型：基础六档＋追加五档＋背景因素闭集＋叙述文本"),
            FacilityAddition("AfterglowGrades.kt", "957", "高潮·不应期档位枚举：基础六档＋追加五档＋背景因素闭集（零数值）"),
            FacilityAddition("AfterglowGuard.kt", "957", "高潮·不应期包自有字符串闸（一枪倒／医学／推能力／神化／绝对化／合成恢复度）"),
            FacilityAddition("AfterglowSheet.kt", "957", "高潮·不应期基础六档冻结表（判据 E1 落点）"),
            FacilityAddition("AfterglowSource.kt", "957", "高潮·不应期口径常量与未合依赖（784／911）的 absent(pending:<号>) 口径"),
        ),
        "frame" to listOf(
            FacilityAddition("SkeletonCatalog.kt", "900", "骨架三层：点→段→关节目录"),
            FacilityAddition("SkeletonChecks.kt", "900", "骨架三层判据"),
            FacilityAddition("SkeletonGrades.kt", "900", "骨架三层档位"),
            FacilityAddition("SkeletonGuard.kt", "900", "骨架三层自有闸"),
        ),
        "thermo" to listOf(
            FacilityAddition("ThermoBoundary.kt", "913", "912 可解释边界：五条不声称声明／拍参照／数值禁用／量级守卫"),
            FacilityAddition("ThermoContracts.kt", "913", "P0 输入契约：EnvironmentSnapshot 七项三态＋ExposureContext"),
            FacilityAddition("ThermoLegacySwitch.kt", "913", "P0 旧版开关：默认旧行为，新契约并行"),
            FacilityAddition("ThermoMechanismState.kt", "913", "P0 内层状态：Fixed100 定点 0–100＋MechanismState"),
            FacilityAddition("ThermoModelConfig.kt", "913", "P0 参数唯一真源：时间步/边界/权重集中，○ 工程参数"),
            FacilityAddition("ThermoP0.kt", "913", "P0 包装门面：新契约快照与渲染，不改七机制"),
            FacilityAddition("ThermoStateContracts.kt", "913", "P0 外层契约：StateDelta／ExposureResult／StateSnapshot 只含档位"),
            FacilityAddition("ThermoEvolveModel.kt", "914", "P1 演化内核状态/配置/贡献/边界/trace（0–100 定点仅内层）"),
            FacilityAddition("ThermoMechanism.kt", "914", "P1 机制接口与 fixture（默认只接 fixture，不接真实七机制）"),
            FacilityAddition("ThermoEvolver.kt", "914", "P1 确定性演化内核：advance/recover/trend/replay/boundary/snapshot"),
            FacilityAddition("ThermoRealInputs.kt", "1518", "P2 真实机制三态输入契约：逐项真源与出处、缺源 Unknown/NotApplicable"),
            FacilityAddition("ThermoRealSeven.kt", "1518", "P2 旧 730 真实七机制 M1..M7 接入，查 MechanismTable 且缺源不回 fixture"),
            FacilityAddition("ThermoP2Contract.kt", "1518", "P2 ThermoContract.runRealSeven：真源→演化内核→StateSnapshot/ThermoReading"),
        ),
    )

    private fun diskFacilityFiles(): Map<String, Set<String>> = facilityHash.keys.associateWith { name ->
        val dir = path("app/src/main/java/com/example/zhengdao/baopu/state/$name")
        dir.listFiles().orEmpty()
            .filter { it.isFile && it.extension == "kt" }
            .map { it.name }
            .toSet()
    }

    /** G4：新增文件必须按 1020 登记；未登记、撞名单、缺批次/用途、登记后失踪都红。 */
    private fun additionErrors(
        actual: Map<String, Set<String>>,
        existing: Map<String, List<String>>,
        additions: Map<String, List<FacilityAddition>>,
    ): List<Err> {
        val out = mutableListOf<Err>()
        facilityHash.keys.forEach { name ->
            val listed = existing[name].orEmpty().toSet()
            val adds = additions[name].orEmpty()
            val addFiles = adds.map { it.file }
            val dup = addFiles.groupingBy { it }.eachCount().filter { it.value > 1 }.keys
            if (dup.isNotEmpty()) out += Err(name, "G4", "新增登记重复：$dup")
            adds.forEach { a ->
                if (a.file in listed) out += Err(name, "G4", "新增登记撞既有名单：${a.file}")
                if (a.batch.isBlank() || a.purpose.isBlank()) {
                    out += Err(name, "G4", "新增登记缺批次或用途：${a.file}")
                }
            }
            val extra = actual[name].orEmpty() - listed - addFiles.toSet()
            if (extra.isNotEmpty()) out += Err(name, "G4", "新增未登记文件：$extra")
            val missing = addFiles.toSet() - actual[name].orEmpty()
            if (missing.isNotEmpty()) out += Err(name, "G4", "已登记新增文件不见了：$missing")
        }
        return out
    }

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

    private fun hashFiles(dirRel: String, files: List<String>): String {
        val dir = path(dirRel)
        assertTrue("设施目录不存在：$dirRel", dir.isDirectory)
        assertTrue("$dirRel 的文件名单为空（名单配错会恒绿）", files.isNotEmpty())
        val digest = MessageDigest.getInstance("SHA-256")
        files.sorted().forEach { name ->
            val f = File(dir, name)
            // 删了/改名了也必须红：名单里点名的文件不见了＝设施被动过
            assertTrue("$dirRel/$name 不见了（被删或改名）——设施被动过", f.isFile)
            digest.update(name.toByteArray(Charsets.UTF_8))
            val text = f.readText(Charsets.UTF_8).replace("\r\n", "\n")
            digest.update(text.toByteArray(Charsets.UTF_8))
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun realSources(): Map<String, String> =
        listOf(s1, s2, s2Spec, s2Asm, s3, evid).associateWith { src(it).readText() }

private fun realHashes(): Map<String, String> = facilityHash.keys.associateWith {
    hashFiles("app/src/main/java/com/example/zhengdao/baopu/state/$it", facilityFiles.getValue(it))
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
        out += additionErrors(diskFacilityFiles(), facilityFiles, facilityAdditions)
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

    // ── 1020 / G4：设施新增文件登记 ─────────────────────────────────

    @Test
    fun `G4_新增文件已按1020登记_GREEN`() {
        val errors = additionErrors(diskFacilityFiles(), facilityFiles, facilityAdditions)
        assertTrue("G4 应全绿，实得：$errors", errors.isEmpty())
    }

    @Test
    fun `G4负例_未登记新文件_RED`() {
        val actual = diskFacilityFiles().toMutableMap()
        actual["erect"] = actual.getValue("erect") + "SneakyNew.kt"
        val errors = additionErrors(actual, facilityFiles, facilityAdditions)
        assertTrue("未登记新文件必须红在 erect/G4：$errors", errors.any { it.site == "erect" && it.code == "G4" && it.detail.contains("SneakyNew.kt") })
    }

    @Test
    fun `G4负例_登记文件不见了_RED`() {
        val actual = diskFacilityFiles().toMutableMap()
        actual["erect"] = actual.getValue("erect") - "PremonitionGuard.kt"
        val errors = additionErrors(actual, facilityFiles, facilityAdditions)
        assertTrue("登记后失踪必须红在 erect/G4：$errors", errors.any { it.site == "erect" && it.code == "G4" && it.detail.contains("PremonitionGuard.kt") })
    }

    @Test
    fun `G4负例_缺批次或用途_RED`() {
        val bad = mapOf("erect" to listOf(FacilityAddition("PremonitionGuard.kt", "", "")))
        val errors = additionErrors(diskFacilityFiles(), facilityFiles, bad)
        assertTrue("缺批次或用途必须红：$errors", errors.count { it.site == "erect" && it.code == "G4" } >= 2)
    }
}
