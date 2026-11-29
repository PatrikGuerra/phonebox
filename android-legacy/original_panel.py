"""Render the upstream panel in an isolated local browser for the legacy USB client."""
import base64
import os
import queue
import re
import shutil
import threading
import time

WIDTH, HEIGHT = 1024, 650


def validate_input(action):
    operation = action.get("op")
    if operation in {"down", "move", "up"}:
        x, y = action.get("x"), action.get("y")
        if type(x) not in (float, int) or type(y) not in (float, int) or not (0 <= x <= 1 and 0 <= y <= 1):
            raise ValueError("Coordenadas inválidas")
    elif operation == "text":
        if not isinstance(action.get("text"), str) or len(action["text"]) > 500:
            raise ValueError("Texto inválido")
    elif operation == "key":
        if action.get("key") not in {"Enter", "Backspace", "Escape", "Tab"}:
            raise ValueError("Tecla inválida")
    else:
        raise ValueError("Entrada inválida")
    return operation


def browser_path():
    candidates = [os.environ.get("PHONEBOX_BROWSER"),
                  os.path.join(os.environ.get("PROGRAMFILES(X86)", ""), "Microsoft", "Edge", "Application", "msedge.exe"),
                  os.path.join(os.environ.get("PROGRAMFILES", ""), "Google", "Chrome", "Application", "chrome.exe"),
                  shutil.which("microsoft-edge"), shutil.which("chromium"), shutil.which("google-chrome")]
    return next((p for p in candidates if p and os.path.isfile(p)), None)


class OriginalPanel:
    def __init__(self, agent, profile=None):
        self.agent = agent
        self.profile = profile or os.path.join(os.environ.get("LOCALAPPDATA") or os.path.expanduser("~"), "PhoneBoxLegacy", "browser")
        self.frame = None
        self.error = None
        self.target_size = (WIDTH, HEIGHT)
        self.locale = "en-US"
        self.commands = queue.Queue(maxsize=48)
        self.stopped = threading.Event()
        self.thread = None

    def start(self):
        if self.thread and self.thread.is_alive():
            return
        self.stopped.clear()
        self.frame = None
        self.error = None
        self.target_size = (WIDTH, HEIGHT)
        while not self.commands.empty():
            try: self.commands.get_nowait()
            except queue.Empty: break
        self.thread = threading.Thread(target=self._run, daemon=True)
        self.thread.start()

    def stop(self):
        self.stopped.set()
        if self.thread:
            self.thread.join(timeout=5)

    def input(self, action):
        validate_input(action)
        try:
            self.commands.put_nowait(action)
        except queue.Full:
            raise ValueError("Aguarde o painel responder")

    def resize(self, width, height):
        if type(width) is not int or type(height) is not int or not (200 <= width <= 4096 and 200 <= height <= 4096):
            return
        scale = min(1, 1280 / width, 1280 / height)
        size = (round(width * scale), round(height * scale))
        if size == self.target_size:
            return
        try:
            self.commands.put_nowait({"op": "resize", "width": size[0], "height": size[1]})
            self.target_size = size
        except queue.Full:
            pass

    def set_locale(self, value):
        if isinstance(value, str) and re.fullmatch(r"[A-Za-z]{2,3}(?:-[A-Za-z]{2,4})?", value):
            self.locale = value

    def _run(self):
        try:
            from playwright.sync_api import sync_playwright
            executable = browser_path()
            if not executable:
                raise RuntimeError("Browser missing")
            with sync_playwright() as playwright:
                context = playwright.chromium.launch_persistent_context(self.profile, headless=True, executable_path=executable,
                                                                         viewport={"width": WIDTH, "height": HEIGHT}, device_scale_factor=1, locale=self.locale)
                try:
                    page = context.pages[0] if context.pages else context.new_page()
                    viewport = {"width": WIDTH, "height": HEIGHT}
                    origin = self.agent + "/panel/"
                    def restrict(route):
                        request = route.request
                        if request.is_navigation_request() and request.frame == page.main_frame and not request.url.startswith(origin):
                            route.abort()
                        else:
                            route.continue_()
                    page.route("**/*", restrict)
                    page.goto(origin, wait_until="domcontentloaded", timeout=20000)
                    self.error = None
                    next_frame = 0
                    pressed_at = 0
                    while not self.stopped.is_set():
                        for _ in range(24):
                            try: action = self.commands.get_nowait()
                            except queue.Empty: break
                            op = action["op"]
                            if op == "resize":
                                viewport = {"width": action["width"], "height": action["height"]}
                                page.set_viewport_size(viewport)
                            elif op in {"down", "move", "up"}:
                                page.mouse.move(action["x"] * viewport["width"], action["y"] * viewport["height"])
                                if op == "down": page.mouse.down(); pressed_at = time.monotonic()
                                if op == "move" and pressed_at: pressed_at = time.monotonic()
                                if op == "up": page.mouse.up(); pressed_at = 0
                            elif op == "text": page.keyboard.insert_text(action["text"])
                            elif op == "key": page.keyboard.press(action["key"])
                        if pressed_at and time.monotonic() - pressed_at > 4:
                            page.mouse.up(); pressed_at = 0
                        if time.monotonic() >= next_frame:
                            self.frame = base64.b64encode(page.screenshot(type="jpeg", quality=50, animations="disabled")).decode("ascii")
                            next_frame = time.monotonic() + .5
                        page.wait_for_timeout(50)
                finally:
                    context.close()
        except Exception:
            self.error = "Painel original indisponível: verifique Playwright, navegador e agente no PC."
            self.frame = None
