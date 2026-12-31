import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import benchmark_android as benchmark
from benchmark_android import frame_span, frames, memory_summary, pss, require_empty_emulator, verify_dashboard


class AndroidMetricsTest(unittest.TestCase):
    def test_balanced_install_order_preserves_both_blocks_of_samples(self):
        with TemporaryDirectory() as directory:
            output = Path(directory) / "results.json"
            apks = [str(Path(directory) / name) for name in ("old.apk", "new.apk")]
            for apk in apks:
                Path(apk).touch()
            with (
                patch.object(benchmark, "RESULTS", output),
                patch.object(benchmark, "require_empty_emulator"),
                patch.object(benchmark, "shell", return_value="36"),
                patch.object(benchmark, "adb", return_value="Success") as adb,
                patch.object(benchmark, "launch") as warmup,
                patch.object(benchmark, "verify_dashboard"),
                patch.object(benchmark, "measure", side_effect=[{"ms": i} for i in range(12)]),
                patch.object(benchmark.time, "sleep"),
                patch("builtins.print"),
            ):
                benchmark.main(apks)
            installs = [call.args[1] for call in adb.call_args_list if call.args[0] == "install"]
            self.assertEqual(apks + apks[::-1], installs)
            self.assertEqual(4, warmup.call_count)
            self.assertEqual(4, sum(call.args[0] == "uninstall" for call in adb.call_args_list))
            results = json.loads(output.read_text(encoding="utf-8"))
            self.assertEqual([0, 1, 2, 9, 10, 11], [s["ms"] for s in results["base"]])
            self.assertEqual([3, 4, 5, 6, 7, 8], [s["ms"] for s in results["candidate"]])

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
