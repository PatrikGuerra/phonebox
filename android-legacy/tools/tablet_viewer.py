"""See and touch the Android 2.3 tablet from the PC browser.

Run `python android-legacy/tools/tablet_viewer.py` and open http://127.0.0.1:8790.
The page shows the tablet screen about once a second and sends clicks, drags and the
Back/Home/Menu keys back over adb. It is a still-image refresher, not a live video:
scrcpy needs Android 5 or newer.

Needs adb with the tablet as `device`, root (su) on the tablet, and Pillow.
"""
import argparse
import gzip
import io
import json
import os
import re
import subprocess
import tempfile
import threading
import time
import urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from PIL import Image

KEYS = {"back": 4, "home": 3, "menu": 82}
FRAME_PATH = "/sdcard/phonebox-viewer.gz"


class RootShell:
    """One long-lived `adb shell` with su, so the tablet shows the root toast once instead of on every frame."""

    def __init__(self):
        self.lock = threading.Lock()
        self.proc = None

    def _start(self):
        self.proc = subprocess.Popen(["adb", "shell"], stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        self._send("su")

    def _send(self, line):
        self.proc.stdin.write((line + "\n").encode())
        self.proc.stdin.flush()

    def run(self, command, timeout=10):
        with self.lock:
            if self.proc is None or self.proc.poll() is not None:
                self._start()
            marker = "__PHONEBOX_%d__" % int(time.time() * 1000)
            # Only lines between the two markers are output: the pty also echoes prompts and the command itself.
            self._send("echo %s_A; %s; echo %s" % (marker, command, marker))
            output, started, deadline = [], False, time.monotonic() + timeout
            while time.monotonic() < deadline:
                line = self.proc.stdout.readline().decode(errors="replace").strip()
                if line == marker + "_A":
                    started = True
                elif line == marker and started:
                    return "\n".join(output)
                elif started and line:
                    output.append(line)
            self.proc.kill()
            self.proc = None
            raise TimeoutError(command)


def screen_info(shell):
    """Screen size and frame count from sysfs, touch device and its range from getevent."""
    width, total = map(int, shell.run("cat /sys/class/graphics/fb0/virtual_size").split(","))
    bpp = int(shell.run("cat /sys/class/graphics/fb0/bits_per_pixel"))
    height = 768 if width == 1024 else width * 3 // 4
    frames = max(1, total // height)
    touch = parse_touch(shell.run("getevent -p", timeout=15))
    return {"width": width, "height": height, "bpp": bpp, "frames": frames, **(touch or {"device": "/dev/input/event1", "maxX": width, "maxY": height})}


def parse_touch(text):
    """The first input device with multitouch X/Y (0035/0036) and their max values."""
    for block in re.split(r"add device \d+: ", text)[1:]:
        device = block.split()[0]
        x = re.search(r"0035\s+value \d+, min \d+, max (\d+)", block)
        y = re.search(r"0036\s+value \d+, min \d+, max (\d+)", block)
        if x and y:
            return {"device": device, "maxX": int(x.group(1)), "maxY": int(y.group(1))}
    return None


def pick_frame(raw, size):
    """The last non-blank buffer: with page flipping the newest drawing sits after the older one."""
    frames = [raw[i:i + size] for i in range(0, len(raw) - size + 1, size)]
    if not frames:
        raise ValueError("short screen read: %d bytes" % len(raw))
    shown = [f for f in frames if any(f[::997])]
    return shown[-1] if shown else frames[0]


def to_touch(x, y, info):
    """Page pixels on the screen image to touch-panel units, clamped to the panel."""
    tx = round(max(0, min(info["width"] - 1, x)) * info["maxX"] / info["width"])
    ty = round(max(0, min(info["height"] - 1, y)) * info["maxY"] / info["height"])
    return tx, ty


def touch_events(points, info):
    """sendevent lines for one finger touching down at the first point, moving and lifting at the last."""
    dev, lines = info["device"], []
    for x, y in points:
        tx, ty = to_touch(x, y, info)
        lines += ["sendevent %s 3 48 50" % dev, "sendevent %s 3 50 5" % dev, "sendevent %s 3 53 %d" % (dev, tx),
                  "sendevent %s 3 54 %d" % (dev, ty), "sendevent %s 0 2 0" % dev, "sendevent %s 0 0 0" % dev]
    lines += ["sendevent %s 3 48 0" % dev, "sendevent %s 0 2 0" % dev, "sendevent %s 0 0 0" % dev]
    return lines


GRAB_LOCK = threading.Lock()  # page polls and other clients share one file on the tablet and one on the PC


def grab_png(shell, info):
    with GRAB_LOCK:
        return _grab_png(shell, info)


def _grab_png(shell, info):
    frame = info["width"] * info["height"] * info["bpp"] // 8
    shell.run("dd if=/dev/graphics/fb0 bs=%d count=%d 2>/dev/null | gzip -1 > %s" % (frame, min(2, info["frames"]), FRAME_PATH))
    path = os.path.join(tempfile.gettempdir(), "phonebox-viewer.gz")
    subprocess.run(["adb", "pull", FRAME_PATH, path], capture_output=True, check=True)
    with open(path, "rb") as f:
        data = f.read()
    raw = pick_frame(gzip.decompress(data), frame)
    out = io.BytesIO()
    Image.frombuffer("RGBA", (info["width"], info["height"]), raw, "raw", "BGRA", 0, 1).convert("RGB").save(out, "PNG", compress_level=1)
    return out.getvalue()


PAGE = """<!doctype html><meta charset=utf-8><title>PhoneBox tablet</title>
<style>body{margin:0;background:#06080b;color:#8a94a3;font:14px system-ui;display:flex;flex-direction:column;align-items:center;gap:8px;padding:12px}
img{max-width:100%;max-height:calc(100vh - 90px);cursor:crosshair;border:1px solid #232528;border-radius:8px;user-select:none;-webkit-user-drag:none}
button{background:#181a1e;color:#eef2f6;border:1px solid #26292e;border-radius:8px;padding:8px 16px;font:inherit;cursor:pointer}</style>
<img id=s alt="Tela do tablet" draggable=false>
<div><button data-k=back>Voltar</button> <button data-k=home>Início</button> <button data-k=menu>Menu</button> <span id=st></span></div>
<script>
const s=document.getElementById('s'),st=document.getElementById('st');let down=null,last=0;
function next(){const t=Date.now();const i=new Image();i.onload=()=>{s.src=i.src;st.textContent=(Date.now()-t)+' ms';setTimeout(next,150)};i.onerror=()=>{st.textContent='sem imagem, tentando de novo';setTimeout(next,1500)};i.src='/frame.png?'+t}
function pt(e){const r=s.getBoundingClientRect();return[Math.round((e.clientX-r.left)*s.naturalWidth/r.width),Math.round((e.clientY-r.top)*s.naturalHeight/r.height)]}
function post(u,b){fetch(u,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(b)})}
s.onmousedown=e=>{down=[pt(e)];e.preventDefault()};
s.onmousemove=e=>{if(down&&Date.now()-last>40){down.push(pt(e));last=Date.now()}};
s.onmouseup=e=>{if(!down)return;down.push(pt(e));const p=down.length>8?down.filter((_,i)=>i%Math.ceil(down.length/8)==0).concat([down[down.length-1]]):down;post('/touch',{points:p});down=null};
document.querySelectorAll('button').forEach(b=>b.onclick=()=>post('/key',{key:b.dataset.k}));
next();
</script>"""


def handler(shell, info):
    class Handler(BaseHTTPRequestHandler):
        def log_message(self, *args):
            pass

        def reply(self, code, body=b"", kind="text/plain"):
            self.send_response(code)
            self.send_header("Content-Type", kind)
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(body)

        def do_GET(self):
            path = urllib.parse.urlparse(self.path).path
            if path == "/":
                return self.reply(200, PAGE.encode(), "text/html; charset=utf-8")
            if path == "/frame.png":
                try:
                    return self.reply(200, grab_png(shell, info), "image/png")
                except Exception as error:  # adb dropped or tablet asleep; the page retries
                    return self.reply(503, str(error).encode())
            self.reply(404)

        def do_POST(self):
            try:
                body = json.loads(self.rfile.read(min(int(self.headers.get("Content-Length", 0)), 8192)) or b"{}")
                if self.path == "/touch":
                    points = [(int(p[0]), int(p[1])) for p in body["points"][:12]]
                    if not points:
                        raise ValueError("no points")
                    shell.run("; ".join(touch_events(points, info)))
                elif self.path == "/key" and body.get("key") in KEYS:
                    shell.run("input keyevent %d" % KEYS[body["key"]])
                else:
                    return self.reply(404)
                self.reply(204)
            except (ValueError, KeyError, TypeError, IndexError) as error:
                self.reply(400, str(error).encode())
    return Handler


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--port", type=int, default=8790)
    args = parser.parse_args()
    shell = RootShell()
    info = screen_info(shell)
    print("Tela %(width)dx%(height)d, toque em %(device)s. Abra http://127.0.0.1:" % info + str(args.port))
    ThreadingHTTPServer(("127.0.0.1", args.port), handler(shell, info)).serve_forever()  # localhost only


if __name__ == "__main__":
    main()
