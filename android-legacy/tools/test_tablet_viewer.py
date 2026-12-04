import unittest

import tablet_viewer as viewer

INFO = {"width": 1024, "height": 768, "device": "/dev/input/event1", "maxX": 1024, "maxY": 768}


class TabletViewerTest(unittest.TestCase):
    def test_parse_touch_finds_multitouch_device(self):
        text = ('add device 1: /dev/input/event2\n  name: "keys"\n  events:\n    KEY (0001): 0066\n'
                'add device 2: /dev/input/event1\n  name: "ft5x0x_ts"\n  events:\n    ABS (0003): 0030  value 0, min 0, max 255, fuzz 0 flat 0\n'
                '                0035  value 0, min 0, max 1024, fuzz 0 flat 0\n                0036  value 0, min 0, max 768, fuzz 0 flat 0\n')
        self.assertEqual(viewer.parse_touch(text), {"device": "/dev/input/event1", "maxX": 1024, "maxY": 768})
        self.assertIsNone(viewer.parse_touch("add device 1: /dev/input/event0\n  KEY (0001): 0072\n"))

    def test_pick_frame_takes_last_drawn_buffer(self):
        blank, drawn, newer = bytes(2000), b"\x01" * 2000, b"\x02" * 2000
        self.assertEqual(viewer.pick_frame(drawn + newer + blank, 2000), newer)
        self.assertEqual(viewer.pick_frame(blank + blank, 2000), blank)

    def test_touch_is_clamped_and_scaled(self):
        info = dict(INFO, maxX=2048, maxY=1536)
        self.assertEqual(viewer.to_touch(-5, 9999, info), (0, 1534))
        self.assertEqual(viewer.to_touch(512, 384, info), (1024, 768))

    def test_touch_events_lift_once_at_the_end(self):
        lines = viewer.touch_events([(10, 20), (30, 40)], INFO)
        self.assertEqual(lines.count("sendevent /dev/input/event1 3 48 0"), 1)
        self.assertIn("sendevent /dev/input/event1 3 53 30", lines)


if __name__ == "__main__":
    unittest.main()
