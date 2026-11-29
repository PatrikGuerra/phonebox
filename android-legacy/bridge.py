"""USB bridge for the Android 2.3 panel. Requires a running PhoneBox agent."""
import getpass
import hashlib
import hmac
import json
import re
import socket
import subprocess
import sys
import time
import urllib.parse
import urllib.request

PORT = 18765
AGENT = "http://127.0.0.1:8765"


def signature(key, role, nonce, data):
    message = (role + ":" + nonce + ":" + data).encode("utf-8")
    return hmac.new(key, message, hashlib.sha256).hexdigest()


def api(path, post=False):
    request = urllib.request.Request(AGENT + path, data=b"" if post else None)
    with urllib.request.urlopen(request, timeout=4) as response:
        return json.load(response) if not post else None


def exchange(key, payload):
    with socket.create_connection(("127.0.0.1", PORT), timeout=5) as sock:
        sock.settimeout(5)
        with sock.makefile("rwb") as stream:
            nonce = stream.readline(100).decode("ascii").strip()
            if not re.fullmatch(r"[0-9a-f]{32}", nonce):
                raise ValueError("Desafio inválido")
            data = json.dumps(payload, ensure_ascii=True, separators=(",", ":"))
            request = {"data": data, "mac": signature(key, "host", nonce, data)}
            stream.write((json.dumps(request, ensure_ascii=True) + "\n").encode("ascii")); stream.flush()
            response = json.loads(stream.readline(65537))
            data = response["data"]
            if not hmac.compare_digest(signature(key, "tablet", nonce, data), response["mac"]):
                raise ValueError("Autenticação do tablet falhou")
            return json.loads(data).get("command", "")


def main():
    code = getpass.getpass("Código exibido no tablet: ").strip().lower()
    if not re.fullmatch(r"[0-9a-f]{32}", code):
        sys.exit("Código inválido")
    key = bytes.fromhex(code)
    subprocess.run(["adb", "forward", "tcp:%d" % PORT, "tcp:%d" % PORT], check=True, stdout=subprocess.DEVNULL)
    print("Conectando ao tablet e ao agente PhoneBox. Ctrl+C encerra.")
    try:
        while True:
            try:
                state = api("/api/state")
                config = api("/api/config")["config"]
                shortcuts = [{"id": s["id"], "label": s["label"]} for s in config.get("shortcuts", [])]
                command = exchange(key, {"pc": state.get("pc"), "shortcuts": shortcuts})
                if command and command in {s["id"] for s in shortcuts}:
                    api("/api/run/" + urllib.parse.quote(command, safe=""), post=True)
            except (OSError, ValueError, KeyError, json.JSONDecodeError) as exc:
                print("Aguardando conexão:", exc, flush=True)
                # ADB can discard the forwarding rule after a USB disconnect.
                subprocess.run(["adb", "forward", "tcp:%d" % PORT, "tcp:%d" % PORT],
                               check=False, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            time.sleep(2)
    finally:
        subprocess.run(["adb", "forward", "--remove", "tcp:%d" % PORT], check=False, stdout=subprocess.DEVNULL)


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        pass
