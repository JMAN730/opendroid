"""Measure cold process launches on an empty, disposable Android emulator."""

import json
from pathlib import Path
import re
from statistics import median
import subprocess
import sys
import time

PACKAGE = "com.opendroid.aiagent"
COMPONENT = PACKAGE + "/com.opendroid.ai.MainActivity"
RESULTS = Path("runtime-results.json")


def adb(*args, stdin=None):
    return subprocess.run(
        ["adb", "-e", *args], input=stdin, text=True, capture_output=True,
        check=True, timeout=120
    ).stdout.strip()


def shell(command):
    return adb("shell", command)


def number(pattern, output):
    match = re.search(pattern, output, re.MULTILINE)
    if not match:
        raise ValueError(f"Missing metric {pattern}")
    return int(match[1])


def frames(output):
    return number(r"Total frames rendered:\s*(\d+)", output)


def pss(output):
    return number(r"^\s*TOTAL(?: PSS:)?\s+(\d+)\b", output)


def launch():
    result = shell(f"am start -S -W -n {COMPONENT}")
    if "Status: ok" not in result:
        raise RuntimeError("Launch failed")
    return number(r"^TotalTime:\s*(\d+)", result)


def verify_dashboard():
    # Only inspect the synthetic UI. Never persist a hierarchy or include it in logs.
    for _ in range(3):
        if "New chat" in shell("uiautomator dump /sdcard/bench.xml >/dev/null && cat /sdcard/bench.xml"):
            shell("rm -f /sdcard/bench.xml")
            return
    raise RuntimeError("Chat dashboard did not appear")


def frame_span(output):
    # FrameCompleted and IntendedVsync use the same monotonic nanosecond clock.
    times = []
    for block in output.split("---PROFILEDATA---")[1::2]:
        lines = block.strip().splitlines()
        if not lines:
            continue
        names = lines[0].split(",")
        for line in lines[1:]:
            row = dict(zip(names, line.split(",")))
            if "FrameCompleted" in row and "IntendedVsync" in row:
                start, end = int(row["IntendedVsync"]), int(row["FrameCompleted"])
                if 0 < start < end < 2**63 - 1:
                    times.append((start, end))
    if not times:
        return None
    return round((max(end for _, end in times) - min(start for start, _ in times)) / 1e6)


def measure():
    first_frame = launch()
    time.sleep(5)
    gfx = f"dumpsys gfxinfo {PACKAGE}"
    span = frame_span(shell(gfx + " framestats"))
    verify_dashboard()
    before = frames(shell(gfx))
    time.sleep(3)
    after = frames(shell(gfx))
    if after < before:
        raise RuntimeError("Frame counters reset")
    return dict(first_frame_ms=first_frame, frame_span_ms=span, idle_frames=after - before,
                pss_kib=pss(shell(f"dumpsys meminfo {PACKAGE}")))


def main(apks):
    if len(apks) != 2 or any(not Path(apk).is_file() for apk in apks):
        raise SystemExit("Supply baseline and candidate APKs")
    emulated = "1" in (shell("getprop ro.kernel.qemu"), shell("getprop ro.boot.qemu"))
    if not emulated or shell(f"pm list packages {PACKAGE}"):
        raise SystemExit("Requires one fresh emulator without OpenDroid installed")
    results = {"api": shell("getprop ro.build.version.sdk")}
    for label, apk in zip(("base", "candidate"), apks):
        # Only uninstall our own test installation, never an existing user's copy.
        if "Success" not in adb("install", apk):
            raise RuntimeError("APK installation failed")
        try:
            # No profile, permissions, accounts or service credentials are required.
            prefs = "shared_prefs/opendroid_app_settings.xml"
            adb("shell", f"run-as {PACKAGE} sh -c 'mkdir -p shared_prefs && cat > {prefs}'",
                stdin='<map><boolean name="onboarding_completed" value="true" /></map>\n')
            launch()
            time.sleep(6)
            verify_dashboard()
            samples = []
            for _ in range(5):
                samples.append(measure())
                print(label, samples[-1])
            results[label] = samples
            print(label, "median", {k: median(row[k] for row in samples) for k in samples[0]
                                    if all(row[k] is not None for row in samples)})
            RESULTS.write_text(json.dumps(results, indent=2) + "\n", encoding="utf-8")
        finally:
            adb("uninstall", PACKAGE)


if __name__ == "__main__":
    main(sys.argv[1:])
