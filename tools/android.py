#!/usr/bin/env python3
"""Run adb commands from tools/android_cmd.txt, line by line, with UTF-8 logging."""
import os
import shlex
import subprocess
import sys
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
ADB = r"E:\GitHub\My-codes\VS Code\Android Root\platform-tools\adb.exe"
CMD_FILE = PROJECT / "tools" / "android_cmd.txt"
LOG = PROJECT / "android.log"


def adb(args, binary=False):
    env = os.environ.copy()
    env["TMP"] = str(PROJECT.parent / "Android Root" / "logs" / "tmp")
    env["TEMP"] = env["TMP"]
    Path(env["TMP"]).mkdir(parents=True, exist_ok=True)
    p = subprocess.run([ADB] + args, stdout=subprocess.PIPE, stderr=subprocess.PIPE, env=env)
    if binary:
        return p.returncode, p.stdout, p.stderr
    out = p.stdout.decode("utf-8", "replace")
    err = p.stderr.decode("utf-8", "replace")
    return p.returncode, out, err


def main():
    lines = [l.strip() for l in CMD_FILE.read_text(encoding="utf-8").splitlines()
             if l.strip() and not l.strip().startswith("#")]
    with LOG.open("w", encoding="utf-8") as log:
        for line in lines:
            parts = shlex.split(line)
            cmd = parts[0]
            log.write(">>> %s\n" % line)
            if cmd == "install":
                rc, out, err = adb(["install", "-r", "-d", parts[1]])
            elif cmd == "uninstall":
                rc, out, err = adb(["uninstall", parts[1]])
            elif cmd == "launch":
                rc, out, err = adb(["shell", "am", "start", "-W", "-n", parts[1]])
            elif cmd == "stop":
                rc, out, err = adb(["shell", "am", "force-stop", parts[1]])
            elif cmd == "shell":
                rc, out, err = adb(["shell"] + parts[1:])
            elif cmd == "screencap":
                rc, data, err = adb(["exec-out", "screencap", "-p"], binary=True)
                if rc == 0 and data.startswith(b"\x89PNG"):
                    Path(parts[1]).write_bytes(data)
                    out = "saved %d bytes" % len(data)
                else:
                    out = "bad png"
                err = err.decode("utf-8", "replace")
            elif cmd == "pull":
                rc, out, err = adb(["pull", parts[1], parts[2]])
            elif cmd == "push":
                rc, out, err = adb(["push", parts[1], parts[2]])
            elif cmd == "logcat":
                n = parts[1] if len(parts) > 1 else "800"
                rc, out, err = adb(["logcat", "-d", "-t", n])
            elif cmd == "clear":
                rc, out, err = adb(["logcat", "-c"])
            elif cmd == "devices":
                rc, out, err = adb(["devices", "-l"])
            else:
                rc, out, err = 1, "", "unknown command"
            log.write(out)
            if err.strip():
                log.write("\n[stderr]\n" + err)
            log.write("\n[rc=%d]\n\n" % rc)
            log.flush()
    print("ANDROID_DONE")


if __name__ == "__main__":
    main()
