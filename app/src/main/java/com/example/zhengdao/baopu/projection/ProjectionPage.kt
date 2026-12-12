// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百八十二批 · 组装一页投影（静态 HTML＋内联 SVG，零脚本、零外链）。
//
// 为什么交 HTML：玄览「本地预览」页签吃的就是 HTML 文本（断网、不跑脚本、只显示），
// 所以「图」不需要 App 侧再长一套绘制代码，也不需要任何生图服务。
//
// 阶段与判据的落点（页内 data-* 就是给断言看的）：
//   阶段一 §1 13 区色卡（R1）｜§2 三轴标尺（R2）
//   阶段二 §3 剪影＋头身网格＋火柴人（R3/R4/R5）
//   阶段三 §4 面部档位框（R6）｜§5 下体四层（R7/R8/R9）
//   阶段四 §0 图源与四元组（R10/R11/R12）
package com.example.zhengdao.baopu.projection

internal object ProjectionPage {

    fun render(v: ProjectionValues): ProjectionDoc {
        val stamp = ProjectionStamp(
            cardRevision = v.revision,
            rendererVersion = RENDERER_VERSION,
            asOf = v.asOf,
            hash = ProjectionHash.of(v),
        )
        val html = build(v, stamp)
        return ProjectionDoc(html, stamp, v.origin, ProjectionCheck.check(html, v))
    }

    private fun build(v: ProjectionValues, stamp: ProjectionStamp): String {
        val state = StampState.of(v.stamp, v.revision)
        if (!v.slot.accepted) return refused(v, state)
        return StringBuilder().apply {
            append("<!doctype html><html lang=\"zh\"><head><meta charset=\"utf-8\">")
            append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
            append("<meta name=\"zd-stamp\" content=\"${ProjectionSvg.esc(stamp.quad())}\">")
            append("<title>角色卡视觉投影 · ${ProjectionSvg.esc(v.roleId)}</title>")
            append(style())
            append("</head><body data-projection=\"1\" data-role=\"${ProjectionSvg.esc(v.roleId)}\" ")
            append("data-slot=\"${v.slot.key}\" data-state=\"${state.key}\" data-origin=\"${v.origin.key}\" ")
            append("data-minor=\"${if (v.minor) 1 else 0}\">")
            append(header(v, stamp, state))
            // 全页共用一套 pattern（斜纹／体毛）：放在最前，缺色、缺档、缺数都靠它画「缺」。
            append("<svg width=\"0\" height=\"0\" aria-hidden=\"true\" focusable=\"false\" style=\"position:absolute\">")
            append(ProjectionSvg.defs())
            append("</svg>")
            append("<main>")
            append(swatches(v))
            append(gauges(v))
            append(body(v))
            append(face(v))
            append(genital(v))
            append("</main>")
            append(footer())
            append("</body></html>")
        }.toString()
    }

    /** 律令槽：不画任何东西，只留一句拒收理由（R11 的反面证据）。 */
    private fun refused(v: ProjectionValues, state: StampState): String =
        "<!doctype html><html lang=\"zh\"><head><meta charset=\"utf-8\"><title>不放这里</title></head>" +
            "<body data-projection=\"0\" data-slot=\"${v.slot.key}\" data-state=\"${state.key}\">" +
            "<p>角色卡的外观投影只放玄览，不放律令（律令是设置页）。</p></body></html>"

    private fun style(): String = "<style>" +
        "body{font:14px/1.6 -apple-system,Segoe UI,Noto Sans SC,sans-serif;margin:0;padding:18px 20px 48px;background:#fafafa;color:#111827}" +
        "h1{font-size:19px;margin:0 0 6px}h2{font-size:15px;margin:26px 0 8px;border-left:4px solid #6b7280;padding-left:8px}" +
        ".meta{font-size:11px;color:#6b7280;font-family:ui-monospace,monospace;word-break:break-all}" +
        ".badge{display:inline-block;font-size:12px;background:#e5e7eb;border-radius:10px;padding:1px 8px;margin-right:6px}" +
        ".stale{margin:10px 0;padding:8px 10px;background:#fef3c7;border:1px solid #f59e0b;border-radius:8px;font-size:13px}" +
        ".stale a{color:#b45309;font-weight:600}" +
        ".grid{display:flex;flex-wrap:wrap;gap:14px 12px}" +
        ".bodywrap{display:flex;gap:8px;align-items:flex-start;flex-wrap:wrap}" +
        "figure{margin:0}figcaption{font-size:11px;color:#6b7280}" +
        "details{margin:8px 0 0;border:1px solid #e5e7eb;border-radius:8px;padding:8px 10px;background:#fff}" +
        "summary{cursor:pointer;font-size:13px;color:#374151}" +
        "table{border-collapse:collapse;font-size:11px;margin-top:8px}td,th{border:1px solid #e5e7eb;padding:2px 6px;text-align:left}" +
        "footer{margin-top:28px;font-size:11px;color:#6b7280;border-top:1px solid #e5e7eb;padding-top:10px}" +
        "</style>"

    private fun header(v: ProjectionValues, stamp: ProjectionStamp, state: StampState): String {
        val sb = StringBuilder("<header>")
        sb.append("<h1>${ProjectionSvg.esc(v.name)} <small>${ProjectionSvg.esc(v.roleId)}</small></h1>")
        sb.append("<p><span class=\"badge\">图源：${sourceCn(v)}</span>")
        sb.append("<span class=\"badge\">${if (v.minor) "#minor：下体不渲染" else "常规"}</span></p>")
        sb.append("<p class=\"meta\" data-stamp=\"1\">${ProjectionSvg.esc(stamp.quad())}</p>")
        if (state == StampState.STALE) {
            val old = v.stamp?.cardRevision ?: -1
            sb.append("<p class=\"stale\" data-stale-banner=\"1\">图已过期：这张图是卡 revision $old 的，")
                .append("卡已经到 revision ${v.revision}。")
                .append("<a data-redraw=\"1\" href=\"zdprojection://redraw/${ProjectionSvg.esc(v.roleId)}?rev=${v.revision}\">")
                .append("点此重画</a></p>")
        }
        sb.append("</header>")
        return sb.toString()
    }

    private fun sourceCn(v: ProjectionValues): String = when (v.origin) {
        ProjectionOrigin.PORTRAIT -> "已有立绘（${v.portrait?.source ?: ""}）"
        ProjectionOrigin.USER_IMAGE -> "用户自己放的图"
        ProjectionOrigin.DRAWN -> "程序化绘制"
    }

    // ── 阶段一 · ① 13 区色卡（R1）────────────────────────────────────────
    private fun swatches(v: ProjectionValues): String {
        val sb = StringBuilder("<section id=\"s1\" data-section=\"swatches\">")
        sb.append("<h2>① 13 区色卡（按 body-zones 区顺序；缺色画斜纹）</h2><div class=\"grid\">")
        for (z in v.zones) {
            sb.append("<svg width=\"96\" height=\"52\" viewBox=\"0 0 96 52\">")
            sb.append(ProjectionSvg.swatch(2.0, 2.0, 92.0, 24.0, z, v.hexOf(z.id)))
            sb.append("</svg>")
        }
        sb.append("</div>")
        val filled = v.zones.count { ProjectionSvg.validHex(v.hexOf(it.id) ?: "") }
        sb.append("<p class=\"meta\" data-swatch-count=\"${v.zones.size}\" data-swatch-filled=\"$filled\">")
            .append("共 ${v.zones.size} 区，其中 ${filled} 区卡里有 hex，其余斜纹＝缺</p>")
        sb.append("</section>")
        return sb.toString()
    }

    // ── 阶段一 · ② 三轴标尺（R2）────────────────────────────────────────
    private fun gauges(v: ProjectionValues): String {
        val sb = StringBuilder("<section id=\"s2\" data-section=\"axes\">")
        sb.append("<h2>② 三轴标尺（骨架／肌肉／体脂；缺档整条斜纹，不画默认值）</h2>")
        for (g in v.axes) {
            sb.append("<svg width=\"100%\" height=\"42\" viewBox=\"0 0 640 42\">")
            sb.append(ProjectionSvg.gauge(8.0, 22.0, 240.0, 12.0, g.key, g.cn, g.word, g.level, g.steps))
            sb.append("</svg>")
        }
        sb.append("</section>")
        return sb.toString()
    }

    // ── 阶段二 · ③④⑤ 体型 ──────────────────────────────────────────────
    private fun body(v: ProjectionValues): String {
        val sb = StringBuilder("<section id=\"s3\" data-section=\"body\">")
        sb.append("<h2>③ 体型剪影（正视＋侧视）· ④ 头身比网格 · ⑤ 火柴人（只有站姿）</h2>")
        val img = v.originImage
        if (img != null) {
            sb.append("<figure data-source-image=\"1\" data-source=\"${ProjectionSvg.esc(img.source)}\">")
            sb.append("<img src=\"${ProjectionSvg.esc(img.rel)}\" alt=\"${sourceCn(v)}：${ProjectionSvg.esc(img.rel)}\" ")
                .append("style=\"max-width:100%;max-height:520px;border:1px solid #e5e7eb\">")
            sb.append("<figcaption>有图源（${sourceCn(v)}），不再程序化重画——图是投影，不另立第二个真源。</figcaption></figure>")
            sb.append("</section>")
            return sb.toString()
        }
        val shape = v.body
        if (shape == null) {
            val why = if (v.bodyMissing.isEmpty()) "660 拒收（数值超可行域）" else "缺：${v.bodyMissing.joinToString("、")}"
            sb.append("<svg width=\"100%\" height=\"300\" viewBox=\"0 0 640 300\">")
            sb.append(ProjectionSvg.missingRect(40.0, 30.0, 150.0, 230.0, "正视：$why"))
            sb.append(ProjectionSvg.missingRect(210.0, 30.0, 110.0, 230.0, "侧视：$why"))
            sb.append(ProjectionSvg.missingRect(340.0, 30.0, 120.0, 230.0, "头身网格：$why"))
            sb.append(ProjectionSvg.missingRect(480.0, 30.0, 120.0, 230.0, "火柴人：$why"))
            sb.append("</svg>")
            sb.append("<p class=\"meta\" data-body=\"0\" data-body-missing=\"${ProjectionSvg.esc(v.bodyMissing.joinToString(","))}\">")
                .append("体型不画：$why（不拿默认值补）</p>")
            sb.append("</section>")
            return sb.toString()
        }
        sb.append("<div class=\"bodywrap\">")
        sb.append("<div style=\"flex:0 0 420px;max-width:420px\">").append(ProjectionBody.svgFront(shape)).append("</div>")
        sb.append("<div style=\"flex:0 0 260px;max-width:260px\">").append(ProjectionBody.svgSide(shape)).append("</div>")
        sb.append("</div>")
        sb.append("<p class=\"meta\" data-body=\"1\" data-height-cm=\"${ProjectionSvg.num(shape.heightCm)}\" ")
            .append("data-waist-cm=\"${ProjectionSvg.num(ProjectionBody.waistWidthCm(shape))}\" ")
            .append("data-head-body=\"${ProjectionSvg.num(shape.headBody)}\">")
            .append("身高 ${ProjectionSvg.num(shape.heightCm)}cm · 腰截面 ${ProjectionSvg.num(ProjectionBody.waistWidthCm(shape))}cm · ")
            .append("头身比 ${ProjectionSvg.num(shape.headBody)}（660 现算，非实测外形）</p>")
        sb.append("<p class=\"meta\" data-pose-limit=\"1\">火柴人只有站姿：其它姿态本轮没有数据，故不画。</p>")
        sb.append("</section>")
        return sb.toString()
    }

    // ── 阶段三 · ⑥ 面部档位框（R6）──────────────────────────────────────
    private fun face(v: ProjectionValues): String {
        val sb = StringBuilder("<section id=\"s4\" data-section=\"face\">")
        sb.append("<h2>⑥ 面部档位框（只有框＋档名；卡里没有位置与形状，所以不画五官）</h2>")
        sb.append("<svg width=\"100%\" height=\"220\" viewBox=\"0 0 640 220\">")
        sb.append("<g id=\"face\" data-face-box=\"1\">")
        sb.append("<rect x=\"20\" y=\"14\" width=\"150\" height=\"186\" rx=\"10\" fill=\"#ffffff\" stroke=\"#111827\" stroke-width=\"1.5\"/>")
        for ((i, ln) in v.face.withIndex()) {
            sb.append("<text x=\"190\" y=\"${34 + i * 27}\" font-size=\"13\" fill=\"#111827\">")
                .append(ProjectionSvg.esc(ln.first)).append("：").append(ProjectionSvg.esc(ln.second)).append("</text>")
        }
        sb.append("</g></svg>")
        sb.append("</section>")
        return sb.toString()
    }

    // ── 阶段三 · ⑦ 下体四层（R7/R8/R9）──────────────────────────────────
    private fun genital(v: ProjectionValues): String {
        if (v.minor) return ""
        val sb = StringBuilder("<section id=\"s5-wrap\" data-section=\"genital-wrap\">")
        sb.append("<h2>⑦ 下体结构图（四层；默认折叠，点开才看）</h2>")
        sb.append("<details id=\"s5\" data-section=\"genital\"><summary>点开：轮廓／13 区着色／七轴标尺／体毛示意</summary>")
        val complete = v.genital.size == 7 && v.genital.none { it.missing }
        val zonesReady = v.genitalZones.size == v.zones.size
        if (!complete || !zonesReady) {
            val miss = mutableListOf<String>()
            if (!complete) miss.add("七轴不齐（${v.genital.count { !it.missing }}/7）")
            if (!zonesReady) miss.add("分区几何缺（${v.genitalZones.size}/${v.zones.size}）")
            sb.append("<svg width=\"100%\" height=\"220\" viewBox=\"0 0 900 220\">")
            sb.append(ProjectionSvg.dashedRect(20.0, 40.0, 860.0, 150.0, "缺：${miss.joinToString("；")} ⇒ 不画"))
            sb.append("</svg>")
            sb.append("</details></section>")
            return sb.toString()
        }
        sb.append(ProjectionGenital.svg(v, v.genital))
        sb.append("<table data-zone-table=\"1\"><thead><tr><th>编号</th><th>区名</th><th>hex</th></tr></thead><tbody>")
        for ((i, z) in v.zones.withIndex()) {
            val hex = v.hexOf(z.id)
            sb.append("<tr data-zone-row=\"${ProjectionSvg.esc(z.id)}\"><td>${i + 1}</td><td>${ProjectionSvg.esc(z.name)}</td>")
                .append("<td>${if (hex != null && ProjectionSvg.validHex(hex)) ProjectionSvg.esc(hex) else "—"}</td></tr>")
        }
        sb.append("</tbody></table>")
        sb.append("</details></section>")
        return sb.toString()
    }

    private fun footer(): String = "<footer data-limits=\"1\">" +
        "<p>图是卡的投影：<b>不回写卡、不改档、不参与判据</b>。卡一改，这张图就标「已过期」。</p>" +
        "<p>缺数据一律画「缺」：斜纹／虚线／—，绝不画默认值。</p>" +
        "<p>面部只有档位框：卡里只有档名，没有五官的位置与形状，所以一个眼睛、一张嘴都不画。</p>" +
        "<p>体型剪影与火柴人只有站姿；下体是档位示意，不是实测尺寸。不调任何生图 AI。</p>" +
        "</footer>"
}
