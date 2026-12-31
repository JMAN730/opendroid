import unittest

from benchmark_android import frame_span, frames, pss


class AndroidMetricsTest(unittest.TestCase):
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
