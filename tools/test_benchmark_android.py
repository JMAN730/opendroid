import json
import sqlite3
from contextlib import closing
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import benchmark_android as benchmark
from benchmark_android import frame_span, frames, memory_summary, pss, require_empty_emulator, verify_dashboard


class AndroidMetricsTest(unittest.TestCase):
    def test_history_fixture_matches_pre_upgrade_schema_and_has_one_current_session(self):
        with TemporaryDirectory() as directory:
            db_path = Path(directory) / "test.db"
            db_path.write_bytes(benchmark.synthetic_history())
            with closing(sqlite3.connect(db_path)) as db:
                self.assertEqual(11, db.execute("PRAGMA user_version").fetchone()[0])
                self.assertEqual("ok", db.execute("PRAGMA integrity_check").fetchone()[0])
                self.assertEqual((12_000, 1), db.execute(
                    "SELECT COUNT(*), SUM(isCurrent) FROM chat_sessions"
                ).fetchone())
                self.assertEqual(0, db.execute("SELECT COUNT(*) FROM conversations").fetchone()[0])

    def test_history_upload_refuses_truncated_data(self):
        with patch.object(benchmark, "adb", return_value=b"2") as adb:
            with self.assertRaises(RuntimeError):
                benchmark.install_history(b"abc")
            self.assertIn("test ! -e", adb.call_args.args[-1])

    def test_allocated_heap_ignores_rss_and_summary_rows(self):
        values = memory_summary(""" Native Heap  123 4 5 6 7 8 900 701 199
 Dalvik Heap  123 4 5 6 800 612 188
 Native Heap: 222 333
 TOTAL PSS: 5432  TOTAL RSS: 10987""")
        self.assertEqual(701, values["native_allocated_kib"])
        self.assertEqual(612, values["managed_allocated_kib"])
        self.assertEqual(222, values["native_heap_kib"])

    def test_balanced_install_order_preserves_both_blocks_of_samples(self):
        for reverse in (False, True):
            with self.subTest(reverse=reverse):
                self.check_order(reverse)

    def check_order(self, reverse):
        with TemporaryDirectory() as directory:
            output = Path(directory) / "results.json"
            apks = [str(Path(directory) / name) for name in ("old.apk", "new.apk")]
            for apk in apks:
                Path(apk).touch()
            with (
                patch.object(benchmark, "RESULTS", output),
                patch.object(benchmark, "require_empty_emulator"),
                patch.object(benchmark, "shell", side_effect=["36", "30.5 0.0"]),
                patch.object(benchmark, "adb", return_value="Success") as adb,
                patch.object(benchmark, "launch") as warmup,
                patch.object(benchmark, "verify_dashboard"),
                patch.object(benchmark, "measure", side_effect=[{"ms": i} for i in range(12)]),
                patch.object(benchmark.time, "sleep") as sleep,
                patch("builtins.print"),
            ):
                benchmark.main(apks, reverse=reverse)
            sleep.assert_any_call(149.5)
            installs = [call.args[1] for call in adb.call_args_list if call.args[0] == "install"]
            order = apks[::-1] if reverse else apks
            self.assertEqual(order + order[::-1], installs)
            self.assertEqual(4, warmup.call_count)
            self.assertEqual(4, sum(call.args[0] == "uninstall" for call in adb.call_args_list))
            results = json.loads(output.read_text(encoding="utf-8"))
            outer, inner = ("candidate", "base") if reverse else ("base", "candidate")
            self.assertEqual([0, 1, 2, 9, 10, 11], [s["ms"] for s in results[outer]])
            self.assertEqual([3, 4, 5, 6, 7, 8], [s["ms"] for s in results[inner]])

    def test_memory_summary_formats(self):
        self.assertEqual(456, pss("  TOTAL  456   123  456"))
        self.assertEqual(456, pss(" TOTAL PSS: 456  TOTAL RSS: 890"))

    def test_frame_counter_is_not_janky_frames(self):
        self.assertEqual(54, frames("Total frames rendered: 54\nJanky frames: 5"))

    def test_missing_samples_do_not_count_as_zero(self):
        with self.assertRaises(ValueError):
            frames("process missing")
        with self.assertRaises(ValueError):
            pss("TOTAL RSS: 100")

    def test_frame_span_uses_named_columns_and_ignores_pending_frames(self):
        profile = """---PROFILEDATA---
Flags,IntendedVsync,Vsync,FrameCompleted,
0,1000000,2000000,4000000,
0,3000000,4000000,8000000,
0,5000000,6000000,9223372036854775807,
---PROFILEDATA---"""
        self.assertEqual(7, frame_span(profile))
        self.assertIsNone(frame_span("no profile"))

    def test_refuse_physical_devices_and_existing_app_data(self):
        for replies in (["", ""], ["1", "", "package:com.opendroid.aiagent"]):
            with patch("benchmark_android.shell", side_effect=replies):
                with self.assertRaises(SystemExit):
                    require_empty_emulator()
        with patch("benchmark_android.shell", side_effect=["", "1", ""]):
            require_empty_emulator()

    def test_missing_dashboard_fails_and_removes_the_temporary_dump(self):
        with patch("benchmark_android.shell", return_value="") as shell:
            with self.assertRaises(RuntimeError):
                verify_dashboard()
            dump = shell.call_args_list[0].args[0].split()[2]
            self.assertTrue(dump.startswith("/sdcard/opendroid-"))
            shell.assert_called_with("rm -f " + dump)

    def test_memory_categories_ignore_rss_and_missing_rows(self):
        self.assertEqual(
            {"pss_kib": 500, "native_heap_kib": 70, "java_heap_kib": 40},
            memory_summary(" Java Heap: 40 99\n Native Heap: 70 93\n TOTAL PSS: 500  TOTAL RSS: 700")
        )
