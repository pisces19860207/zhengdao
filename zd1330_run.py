# -*- coding: utf-8 -*-
"""驱动 Gradle 跑 1330 单类测试：独立 daemon registry，避免撞别人。"""
import os, subprocess, sys

TREE = os.path.dirname(os.path.abspath(__file__))
env = os.environ.copy()
env["JAVA_HOME"] = r"D:\Program Files\Android\Android Studio\jbr"
env["PATH"] = env["JAVA_HOME"] + r"\bin;" + env.get("PATH", "")
env["GRADLE_USER_HOME"] = r"C:\Users\guoli\.gradle"

cmd = [
    os.path.join(TREE, "gradlew.bat"),
    ":app:testDebugUnitTest",
    "--tests", "com.example.zhengdao.baopu.calibration.Recognizable1330Test",
    "--max-workers=1",
    "--console=plain",
    "-Dorg.gradle.daemon.registry.base=C:/tmp/1330-daemons",
]
print("CMD:", " ".join(cmd))
r = subprocess.run(cmd, cwd=TREE, env=env)
print("EXITCODE:", r.returncode)
sys.exit(r.returncode)
