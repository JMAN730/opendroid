"""Measure cold process launches on an empty, disposable Android emulator."""

import argparse
from contextlib import closing
import json
from pathlib import Path
import re
import sqlite3
from statistics import median
import subprocess
from tempfile import TemporaryDirectory
import time
from uuid import uuid4

PACKAGE = "com.opendroid.aiagent"
COMPONENT = PACKAGE + "/com.opendroid.ai.MainActivity"
RESULTS = Path("runtime-results.json")
HISTORY_SIZE = 12_000
SCHEMA = Path(__file__).resolve().parents[1] / "app/schemas/com.opendroid.ai.data.db.OpenDroidDatabase/11.json"


def adb(*args, stdin=None):
    return subprocess.run(
        ["adb", "-e", *args], input=stdin, text=not isinstance(stdin, bytes), capture_output=True,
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


def memory_summary(output):
    # Summary rows are PSS KiB on both versions. Newer builds also show an RSS column.
    values = {"pss_kib": pss(output)}
    for name in ("Java Heap", "Native Heap", "Code", "Graphics", "Private Other", "System"):
        match = re.search(r"^\s*" + name + r":\s+(\d+)", output, re.MULTILINE)
        if match:
            values[name.lower().replace(" ", "_") + "_kib"] = int(match[1])
    # PSS and RSS columns differ by API. The last three columns of each detailed
    # heap row are heap size, allocated and free, in KiB.
    for name, key in (("Dalvik Heap", "managed"), ("Native Heap", "native")):
        match = re.search(r"^\s*" + name + r"\s+([0-9 ]+)$", output, re.MULTILINE)
        if match:
            fields = match[1].split()
            if len(fields) >= 7:
                values[key + "_allocated_kib"] = int(fields[-2])
    return values


def synthetic_history():
    """Build a synthetic Room fixture at the common pre-optimization version."""
    schema = json.loads(SCHEMA.read_text(encoding="utf-8"))["database"]
    with TemporaryDirectory() as temp:
        path = Path(temp) / "history.db"
        with closing(sqlite3.connect(path)) as db:
            for table in schema["entities"]:
                for item in [table, *table.get("indices", [])]:
                    db.execute(item["createSql"].replace("${TABLE_NAME}", table["tableName"]))
            for statement in schema["setupQueries"]:
                db.execute(statement)
            db.execute("PRAGMA user_version = 11")
            db.executemany(
                "INSERT INTO chat_sessions (id,title,createdAt,updatedAt,isCurrent) VALUES (?,?,?,?,?)",
                ((f"session-{i:08}", f"Synthetic project discussion {i:08}", i, i, i == HISTORY_SIZE)
                 for i in range(1, HISTORY_SIZE + 1)),
            )
            db.commit()
        return path.read_bytes()


def install_history(fixture):
    # Only used after a clean install and before the first app launch. No device DB is read.
    path = "databases/opendroid_database"
    size = adb("shell", "-T", f"run-as {PACKAGE} sh -c 'mkdir -p databases && "
               f"test ! -e {path} && cat > {path} && wc -c < {path}'", stdin=fixture)
    if size != str(len(fixture)).encode("ascii"):
        raise RuntimeError("Could not install the synthetic history")


def launch():
    result = shell(f"am start -S -W -n {COMPONENT}")
    if "Status: ok" not in result:
        raise RuntimeError("Launch failed")
    return number(r"^TotalTime:\s*(\d+)", result)


def verify_dashboard():
    # Keep the hierarchy out of logs and clean up even after a failed launch.
    path = f"/sdcard/opendroid-{uuid4().hex}.xml"
    try:
        for _ in range(3):
            if "New chat" in shell(f"uiautomator dump {path} >/dev/null && cat {path}"):
                return
    finally:
        shell(f"rm -f {path}")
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
                **memory_summary(shell(f"dumpsys meminfo {PACKAGE}")))


def require_empty_emulator():
    emulated = "1" in (shell("getprop ro.kernel.qemu"), shell("getprop ro.boot.qemu"))
    if not emulated or shell(f"pm list packages -u {PACKAGE}"):
        raise SystemExit("Requires one fresh emulator without OpenDroid installed")


def main(apks, *, history=False, reverse=False):
    if len(apks) != 2 or any(not Path(apk).is_file() for apk in apks):
        raise SystemExit("Supply baseline and candidate APKs")
    require_empty_emulator()
    api = shell("getprop ro.build.version.sdk")
    results = {"api": api, "sessions_seeded": HISTORY_SIZE if history else 0,
               "candidate_first": reverse}
    fixture = synthetic_history() if history else None
    if int(api) >= 36:
        # Early boot on the hosted Google APIs image strongly changes ART heap behavior.
        time.sleep(max(0, 180 - float(shell("cat /proc/uptime").split()[0])))
    # Reverse the second pair to balance a gradual change in emulator speed.
    pair = list(zip(("base", "candidate"), apks))
    if reverse:
        pair.reverse()
    for label, apk in pair + pair[::-1]:
        # Only uninstall our own test installation, never an existing user's copy.
        if "Success" not in adb("install", apk):
            raise RuntimeError("APK installation failed")
        try:
            if fixture is not None:
                install_history(fixture)
            # No profile, permissions, accounts or service credentials are required.
            prefs = "shared_prefs/opendroid_app_settings.xml"
            adb("shell", f"run-as {PACKAGE} sh -c 'mkdir -p shared_prefs && cat > {prefs}'",
                stdin='<map><boolean name="onboarding_completed" value="true" /></map>\n')
            launch()
            time.sleep(6)
            verify_dashboard()
            samples = results.setdefault(label, [])
            for _ in range(3):
                samples.append(measure())
                print(label, samples[-1])
            print(label, "median", {k: median(row[k] for row in samples) for k in samples[0]
                                    if all(row.get(k) is not None for row in samples)})
            RESULTS.write_text(json.dumps(results, indent=2) + "\n", encoding="utf-8")
        finally:
            adb("uninstall", PACKAGE)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apks", nargs=2, metavar="APK")
    parser.add_argument("--history", action="store_true", help="Seed 12,000 synthetic chat sessions")
    parser.add_argument("--reverse", action="store_true", help="Put the candidate in the outer blocks")
    args = parser.parse_args()
    main(args.apks, history=args.history, reverse=args.reverse)
