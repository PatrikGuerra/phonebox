import unittest
from original_panel import OriginalPanel, validate_input


class OriginalPanelTest(unittest.TestCase):
    def test_pointer_is_normalized(self):
        self.assertEqual(validate_input({"op": "down", "x": .4, "y": .8}), "down")
        for invalid in ({"op":"down", "x": -1, "y": 0}, {"op":"up", "x": True, "y": 0}, {"op":"move", "x": 0, "y": 2}):
            with self.assertRaises(ValueError): validate_input(invalid)

    def test_keyboard_is_bounded(self):
        self.assertEqual(validate_input({"op":"text", "text":"olá"}), "text")
        self.assertEqual(validate_input({"op":"key", "key":"Enter"}), "key")
        for invalid in ({"op":"key", "key":"Control+A"}, {"op":"text", "text":"x" * 501}, {"op":"navigate", "url":"file:///"}):
            with self.assertRaises(ValueError): validate_input(invalid)

    def test_resize_preserves_aspect_and_bounds(self):
        panel = OriginalPanel("http://127.0.0.1:8765")
        panel.resize(1600, 2400)
        event = panel.commands.get_nowait()
        self.assertEqual((event["width"], event["height"]), (853, 1280))
        panel.resize(2, 3)
        self.assertTrue(panel.commands.empty())

    def test_locale_uses_valid_device_language(self):
        panel = OriginalPanel("http://127.0.0.1:8765")
        panel.set_locale("pt-BR")
        self.assertEqual(panel.locale, "pt-BR")
        panel.set_locale("pt-BR;bad")
        self.assertEqual(panel.locale, "pt-BR")


if __name__ == "__main__": unittest.main()
