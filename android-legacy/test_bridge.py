import unittest
import bridge


class BridgeTest(unittest.TestCase):
    def test_authentication_binds_role_nonce_and_message(self):
        key = bytes(range(16))
        signed = bridge.signature(key, "host", "abc", "payload")
        self.assertNotEqual(signed, bridge.signature(key, "tablet", "abc", "payload"))
        self.assertNotEqual(signed, bridge.signature(key, "host", "def", "payload"))
        self.assertNotEqual(signed, bridge.signature(key, "host", "abc", "other"))


if __name__ == "__main__":
    unittest.main()
