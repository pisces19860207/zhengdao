// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 取证：把六页投影落盘（静态 HTML），供浏览器截图与人工复核。
// 落盘目录：app/build/tmp/zd1282/（构建产物，不进版本库）。
package com.example.zhengdao.baopu.projection

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectionEvidenceTest {

    private val out: File by lazy {
        File(ProjectionFixtures.repoRoot(), "app/build/tmp/zd1282").apply { mkdirs() }
    }

    private fun write(name: String, html: String): File =
        File(out, name).apply { writeText(html) }

    @Test
    fun 落盘六页取证() {
        val drawn = ProjectionFixtures.doc()
        write("01-drawn.html", drawn.html)
        write("02-thin.html", ProjectionFixtures.doc(ProjectionFixtures.values(name = "瘦高样例", body = ProjectionFixtures.thin())).html)
        write("03-fat.html", ProjectionFixtures.doc(ProjectionFixtures.values(name = "矮胖样例", body = ProjectionFixtures.fat())).html)

        val old = drawn.stamp
        write("04-stale.html", ProjectionFixtures.doc(ProjectionFixtures.values(revision = 4, stamp = old)).html)
        write("05-minor.html", ProjectionFixtures.doc(ProjectionFixtures.values(name = "未成年人样例", minor = true)).html)
        write(
            "06-portrait.html",
            ProjectionFixtures.doc(
                ProjectionFixtures.values(name = "有立绘样例", portrait = ProjectionImage("立绘/lin.png", "597")),
            ).html,
        )
        write(
            "07-missing.html",
            ProjectionFixtures.doc(
                ProjectionFixtures.values(
                    name = "缺数样例",
                    body = null,
                    bodyMissing = listOf("身高", "体重"),
                    frame = null,
                    zoneHex = ProjectionFixtures.colors(setOf("glans", "scrotum")),
                ),
            ).html,
        )

        // 08 只是取证副本：把 <details> 手动展开，好让截图看见四层。
        // 正式页面（01–07）一律保持折叠——R8 断言的就是那个默认值。
        write("08-genital-open.html", drawn.html.replace("<details id=\"s5\"", "<details id=\"s5\" open"))

        for (n in listOf("01-drawn", "02-thin", "03-fat", "04-stale", "05-minor", "06-portrait", "07-missing", "08-genital-open")) {
            val f = File(out, "$n.html")
            assertTrue("没落盘：${f.absolutePath}", f.isFile && f.length() > 2000)
        }
        println("ZD1282_EVIDENCE_DIR=" + out.absolutePath)
    }
}
