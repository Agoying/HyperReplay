#!/usr/bin/env python3
"""HyperReplay no-Gradle build: aapt2 -> javac -> d8 -> zip -> zipalign -> apksigner."""
import os
import re
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
APP = PROJECT / "app"
BUILD = PROJECT / ".build"
OUT = PROJECT / "dist"
KEYSTORE = PROJECT / "hyperreplay.keystore"
KS_PASS = "hyperreplay"
VERSION_CODE = 1
VERSION_NAME = "1.0"

JDK_CANDIDATES = [
    os.environ.get("JAVA_HOME", ""),
    r"E:\GitHub\My-codes\VS Code\每日待办\_build_tools\jdk",
    r"C:\Users\ljh15\AppData\Roaming\.minecraft\runtime\java-runtime-delta",
]
SDK_CANDIDATES = [
    os.environ.get("ANDROID_HOME", ""),
    os.environ.get("ANDROID_SDK_ROOT", ""),
    r"E:\GitHub\My-codes\VS Code\每日待办\_build_tools\sdk",
]


def find_jdk():
    for c in JDK_CANDIDATES:
        if c and (Path(c) / "bin" / "javac.exe").exists():
            return Path(c)
    raise SystemExit("JDK not found")


def find_sdk():
    for c in SDK_CANDIDATES:
        if c and (Path(c) / "platforms").exists():
            return Path(c)
    raise SystemExit("Android SDK not found")


def build_tools(sdk):
    versions = []
    for p in (sdk / "build-tools").iterdir():
        if p.is_dir() and re.match(r"^\d+\.\d+\.\d+$", p.name):
            versions.append(tuple(int(x) for x in p.name.split(".")))
    if not versions:
        raise SystemExit("build-tools not found")
    v = max(versions)
    return sdk / "build-tools" / ("%d.%d.%d" % v)


def run(cmd, cwd=None, env=None, shell=False):
    printable = " ".join(str(x) for x in cmd)
    print(">>", printable, flush=True)
    r = subprocess.run(cmd, cwd=str(cwd) if cwd else None, env=env,
                       shell=shell, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    text = r.stdout.decode("utf-8", "replace")
    if text.strip():
        print(text, flush=True)
    if r.returncode != 0:
        raise SystemExit("command failed (%d): %s" % (r.returncode, printable))
    return text


def main():
    jdk = find_jdk()
    sdk = find_sdk()
    bt = build_tools(sdk)
    javac = jdk / "bin" / "javac.exe"
    keytool = jdk / "bin" / "keytool.exe"
    jar = jdk / "bin" / "jar.exe"
    android_jar = sdk / "platforms" / "android-34" / "android.jar"
    aapt2 = bt / "aapt2.exe"
    d8 = bt / "d8.bat"
    zipalign = bt / "zipalign.exe"
    apksigner = bt / "apksigner.bat"
    print("JDK:", jdk)
    print("SDK:", sdk)
    print("Build tools:", bt)

    if BUILD.exists():
        shutil.rmtree(BUILD, ignore_errors=True)
    BUILD.mkdir(parents=True, exist_ok=True)
    work = BUILD / "app"
    shutil.copytree(APP, work)
    (work / "gen").mkdir()
    OUT.mkdir(exist_ok=True)

    env = os.environ.copy()
    env["PATH"] = str(jdk / "bin") + os.pathsep + env.get("PATH", "")
    env["TMP"] = r"E:\GitHub\My-codes\VS Code\Android Root\logs\tmp"
    env["TEMP"] = env["TMP"]
    Path(env["TMP"]).mkdir(parents=True, exist_ok=True)

    # aapt2 cannot handle non-ASCII paths; use an ASCII copy of android.jar
    plat_ascii = BUILD / "android.jar"
    if not plat_ascii.exists():
        shutil.copy2(android_jar, plat_ascii)

    # 1. resources
    res_zip = BUILD / "res.zip"
    run([str(aapt2), "compile", "--dir", str(work / "res"), "-o", str(res_zip)], cwd=work, env=env)
    run([str(aapt2), "link", "-o", str(work / "base.apk"), "-I", str(plat_ascii),
         "--manifest", str(work / "AndroidManifest.xml"), "--java", str(work / "gen"),
         "-R", str(res_zip), "--auto-add-overlay",
         "--min-sdk-version", "33", "--target-sdk-version", "34",
         "--version-code", str(VERSION_CODE), "--version-name", VERSION_NAME], cwd=work, env=env)

    # 2. java
    sources = []
    for root in (work / "src", work / "gen"):
        for p in root.rglob("*.java"):
            sources.append(str(p))
    argfile = work / "sources.txt"
    argfile.write_text("\n".join('"%s"' % s.replace("\\", "/") for s in sources), encoding="utf-8")
    classes = work / "classes"
    classes.mkdir()
    run([str(javac), "-encoding", "UTF-8", "-source", "8", "-target", "8",
         "-Xlint:-options", "-classpath", str(plat_ascii),
         "-d", "classes", "@sources.txt"], cwd=work, env=env)

    # 3. dex
    dexdir = work / "dex"
    dexdir.mkdir()
    classjar = work / "classes.jar"
    with zipfile.ZipFile(classjar, "w", zipfile.ZIP_DEFLATED) as z:
        for p in classes.rglob("*.class"):
            z.write(p, p.relative_to(classes).as_posix())
    run([str(d8), "--release", "--min-api", "33", "--lib", str(plat_ascii),
         "--output", str(dexdir), str(classjar)],
        cwd=work, env=env)

    # 4. package dex into apk
    unaligned = work / "unaligned.apk"
    shutil.copy2(work / "base.apk", unaligned)
    with zipfile.ZipFile(unaligned, "a", zipfile.ZIP_DEFLATED) as z:
        z.write(dexdir / "classes.dex", "classes.dex")

    aligned = work / "aligned.apk"
    run([str(zipalign), "-f", "-p", "4", str(unaligned), str(aligned)], cwd=work, env=env)

    # 5. keystore
    if not KEYSTORE.exists():
        run([str(keytool), "-genkeypair", "-v", "-keystore", str(KEYSTORE),
             "-alias", "hyperreplay", "-keyalg", "RSA", "-keysize", "2048",
             "-validity", "10000", "-storepass", KS_PASS, "-keypass", KS_PASS,
             "-dname", "CN=HyperReplay, OU=Studio, O=HyperReplay, L=Beijing, ST=Beijing, C=CN"],
            env=env)

    final = OUT / ("HyperReplay-%s.apk" % VERSION_NAME)
    run([str(apksigner), "sign", "--ks", str(KEYSTORE), "--ks-pass", "pass:" + KS_PASS,
         "--key-pass", "pass:" + KS_PASS, "--out", str(final), str(aligned)], env=env)
    run([str(apksigner), "verify", "--print-certs", str(final)], env=env)

    named = OUT / ("即时重放-%s.apk" % VERSION_NAME)
    shutil.copy2(final, named)

    print("APK:", named, flush=True)
    print("SIZE:", named.stat().st_size, flush=True)
    print("BUILD_OK", flush=True)


if __name__ == "__main__":
    try:
        main()
    except SystemExit as e:
        print("BUILD_FAILED:", e, flush=True)
        raise
