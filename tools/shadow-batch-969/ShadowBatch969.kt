// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百六十九批 · 影子 1000 轮跑批（真代理档版驱动器）。
//
// 与 880 的 `ShadowBatch880.kt` 同一条接线（ShadowWiring.onRunSettled → BrainShadow.onRoundEnd，
// 账本仍由 788 的 ShadowRecorder 落成七键 JSONL），区别只在一个地方：
//   **代理档不再由排程伪造**，而是每轮从生产 731 区级状态（ZoneStateQuery.of 算出的
//    ZoneState.shape.radius）经 969 影子旁路生产者 ProxyTierProducer.fromZone 真读出来。
// 刺激档：生产侧没有任何独立的「刺激档」生产者（663 代理模型未落码、788 之后无第二来源），
//   所以本驱动器把同一轮的 731 代理档作为刺激档喂给影子（stimulusTier = proxyTier）——
//   这是唯一不新造读数的口径；它测的是「SNN 在档粒度上是否还原所喂的 731 档」，
//   不是「SNN 从独立刺激预测 731 档」。该局限原样写进报告，交 788 段 C。
//
// 本轮语料（夹具输入，经生产真链路）：13 个生产物类 × EHS 硬度档 0..4 ×
//   3 种区半径实测覆盖（无覆盖 / 11mm / 18mm，仅覆盖本轮选中区），
//   轮次逐项轮转（周期 13×5×3=195），1000 轮覆盖 5 个整周期余 25 轮。
// 时长沿用 880：r%7==0 走 3000ms 短轮，其余 6000ms；抖动探针沿用 ±2 步。
//
// 本文件**不是生产代码**：住在 `tools/shadow-batch-969/`，与 `app/src/main` 不相干。
package com.example.zhengdao.baopu.batch969

import com.example.zhengdao.baopu.brain.BrainShadow
import com.example.zhengdao.baopu.brain.LifParams
import com.example.zhengdao.baopu.brain.ShadowFeed
import com.example.zhengdao.baopu.inspect.ShadowWiring
import com.example.zhengdao.baopu.shadow.ProxyTierProducer
import com.example.zhengdao.baopu.state.form.BodyModel
import com.example.zhengdao.baopu.state.form.FactsFromMd
import com.example.zhengdao.baopu.state.form.FormTables
import com.example.zhengdao.baopu.state.form.GenitalInput
import com.example.zhengdao.baopu.state.form.HumanBodySpec
import com.example.zhengdao.baopu.state.form.Override
import com.example.zhengdao.baopu.state.form.SkinSpec
import com.example.zhengdao.baopu.state.form.ZoneColor
import com.example.zhengdao.baopu.state.form.ZoneTable
import com.example.zhengdao.baopu.state.geometry.Environment
import com.example.zhengdao.baopu.state.zone.ZoneState
import com.example.zhengdao.baopu.state.zone.ZoneStateQuery
import com.example.zhengdao.baopu.body.AnatomyZone
import com.example.zhengdao.baopu.body.AnatomyZones
import java.io.File

private val ZONES = listOf(
    "radix", "shaft", "raphe", "glans", "corona", "sulcus", "frenulum",
    "meatus", "prepuce", "scrotum", "testis", "cord", "mons",
)

private const val LONG_MS = 6000L
private const val SHORT_MS = 3000L
private const val PROBE_RADIUS = 2
private const val COLOR_SOURCE = "969跑批夹具色板（非授权色值，不入生产）"
private const val AS_OF = "2026-12-20"

/** 3 种区半径覆盖（mm）：null=不覆盖；11.0=档 2 附近；18.0=档 3 附近（相对 refRadius≈18.5mm）。 */
private val OVERRIDES: List<Double?> = listOf(null, 11.0, 18.0)

private fun colors(): Map<String, ZoneColor> = mapOf(
    "radix" to "#c89a7a", "shaft" to "#c89a7a", "raphe" to "#b98a6a",
    "glans" to "#a86a5a", "corona" to "#a86a5a", "sulcus" to "#b07a62",
    "frenulum" to "#b98a6a", "meatus" to "#9a5a4a", "prepuce" to "#c89a7a",
    "scrotum" to "#b08060", "testis" to "#b08060", "cord" to "#b08060",
    "mons" to "#c89a7a",
).mapValues { ZoneColor(it.value, COLOR_SOURCE, AS_OF) }

private class Corpus(
    private val root: File,
    private val props: com.example.zhengdao.baopu.state.form.Proportions,
    private val zones: ZoneTable,
    private val anatomy: List<AnatomyZone>,
) {
    private val cache = HashMap<String, ZoneState>()

    /** 某 (硬度档, 覆盖, 物类) 的生产 731 区级状态（缓存；确定）。 */
    fun state(zone: String, grade: Int, overrideMm: Double?): ZoneState {
        val key = "$zone|$grade|$overrideMm"
        return cache.getOrPut(key) {
            val ov = overrideMm?.let {
                mapOf(zone to Override(it, "969跑批夹具实测（非生产实测）", AS_OF))
            } ?: emptyMap()
            val spec = HumanBodySpec(
                heightCm = 170.0, weightKg = 65.0, bodyFatPct = 18.0, muscleGrade = 3,
                skin = SkinSpec(zoneColors = colors()),
                genital = GenitalInput(turgorGrade = grade, zoneRadiusMm = ov),
            )
            val body = BodyModel.of(spec, props, zones, anatomy, FactsFromMd)
            val query = ZoneStateQuery.of(
                body = body, anatomy = anatomy, zones = zones,
                environment = Environment(0.0, 0.0), thermo = null, impact = null, prepuce = null,
            )
            query.getZoneState(zone)
        }
    }
}

fun main(args: Array<String>) {
    val rounds = arg(args, "--rounds")?.toInt() ?: 1000
    val repoRoot = File(arg(args, "--repo") ?: ".")
    val outDir = File(arg(args, "--out") ?: error("缺 --out <目录>")).apply { mkdirs() }
    val root = File(outDir, "root").apply { mkdirs() }

    val props = FormTables.loadProportions(repoRoot)
    val zones = FormTables.loadZones(repoRoot)
    val anatomy = AnatomyZones.load(repoRoot)
    val corpus = Corpus(repoRoot, props, zones, anatomy)

    val unstable = StringBuilder()
    val fixture = StringBuilder()
    val shadowLines = StringBuilder()
    var unstableCount = 0
    var longRounds = 0
    var shortRounds = 0
    var missingProxy = 0

    for (r in 1..rounds) {
        val zone = ZONES[(r - 1) % ZONES.size]
        val grade = ((r - 1) / ZONES.size) % 5
        val overrideMm = OVERRIDES[((r - 1) / (ZONES.size * 5)) % OVERRIDES.size]
        val elapsedMs = if (r % 7 == 0) SHORT_MS else LONG_MS
        if (elapsedMs == LONG_MS) longRounds++ else shortRounds++

        val state = corpus.state(zone, grade, overrideMm)
        val proxyTier = ProxyTierProducer.fromZone(state)
        if (proxyTier == null) {
            missingProxy++
            fixture.append(r).append('\t').append(zone).append('\t').append(grade)
                .append('\t').append(overrideMm ?: "-").append('\t').append(elapsedMs)
                .append("\tMISSING\t-\n")
            continue
        }
        // 生产无独立刺激档生产者；唯一不造数的口径：用本轮 731 代理档作刺激档。
        val stimulusTier = proxyTier
        val feeds = listOf(ShadowFeed(zone, proxyTier, stimulusTier, elapsedMs))

        fixture.append(r).append('\t').append(zone).append('\t').append(grade)
            .append('\t').append(overrideMm ?: "-").append('\t').append(elapsedMs)
            .append('\t').append(proxyTier).append('\t').append(stimulusTier).append('\n')

        val wrote = ShadowWiring.onRunSettled(
            enabledProvider = { true },
            root = { root },
            round = { r.toLong() },
            feeds = { feeds },
            run = { rt, rr, fs -> BrainShadow.onRoundEnd(rt, rr, fs, enabled = true) },
            log = { line -> shadowLines.append(line).append('\n') },
        )
        check(wrote == 1) { "第 $r 轮应写 1 行，实际写 $wrote 行（该红就红，不静默）" }

        // 抖动探针（只读）：同一输入把步数 ±2 内挪动，看 turgor 档翻不翻。
        val baseSteps = BrainShadow.stepsOf(elapsedMs)
        val probeSteps = (-PROBE_RADIUS..PROBE_RADIUS)
            .map { baseSteps + it }
            .filter { it in LifParams.STEPS_PER_WINDOW..LifParams.MAX_STEPS }
            .distinct()
        val tiers = probeSteps.map { s ->
            BrainShadow.runZone(ShadowFeed(zone, proxyTier, stimulusTier, s * LifParams.DT_MS.toLong()))
                .turgorTier
        }
        if (tiers.toSet().size > 1) {
            unstableCount++
            unstable.append(r).append('\t').append(zone)
                .append('\t').append(baseSteps)
                .append('\t').append(probeSteps.joinToString(","))
                .append('\t').append(tiers.joinToString(",")).append('\n')
        }
    }

    File(outDir, "unstable.tsv").writeText(
        buildString {
            append("# 969 抖动探针：同一 (物类,731代理档,刺激档) 在步数 ±$PROBE_RADIUS 内 turgor 档不全相同\n")
            append("# round\tzone\tbaseSteps\tprobeSteps\tprobeTiers\n")
            append(unstable)
        },
        Charsets.UTF_8,
    )
    File(outDir, "fixture.tsv").writeText(
        buildString {
            append("# 969 夹具语料（唯一真源）：zone=(r-1)%13、grade=((r-1)/13)%5、")
            append("override=OVERRIDES[((r-1)/65)%3]（null/11.0/18.0）、elapsedMs=(r%7==0?3000:6000）；")
            append("proxyTier=ProxyTierProducer.fromZone(731 ZoneState)、stimulusTier=proxyTier\n")
            append("# round\tzone\tgrade\toverrideMm\telapsedMs\tproxyTier\tstimulusTier\n")
            append(fixture)
        },
        Charsets.UTF_8,
    )
    File(outDir, "shadow-lines.txt").writeText(shadowLines.toString(), Charsets.UTF_8)

    val ledger = File(root, "脑影.jsonl")
    System.err.println(
        "[batch969] rounds=$rounds long=$longRounds short=$shortRounds unstable=$unstableCount " +
            "missingProxy=$missingProxy ledger=${ledger.absolutePath} lines=${if (ledger.isFile) ledger.readLines().size else 0}",
    )
    if (missingProxy > 0) {
        System.err.println("[batch969] MISSING_PROXY=$missingProxy（缺代理档轮次，G2 必红）")
    }
}

private fun arg(args: Array<String>, key: String): String? {
    val i = args.indexOf(key)
    return if (i >= 0 && i + 1 < args.size) args[i + 1] else null
}