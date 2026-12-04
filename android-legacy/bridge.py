"""USB bridge for the Android 2.3 panel. Requires a running PhoneBox agent."""
import getpass
import base64
from collections import deque
import datetime
import hashlib
import hmac
import io
import json
import math
import os
import random
import re
import socket
import subprocess
import sys
import threading
import time
import urllib.parse
import urllib.request
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError
from original_panel import OriginalPanel
try:
    from PIL import Image
except ImportError:
    Image = None

PORT = 18765
AGENT = "http://127.0.0.1:8765"
DECK_WIDGETS = {"app-dock", "hotkeys", "macro-pad", "window-layouts", "project-launcher", "snippets", "presentation",
                "display-profiles", "focus-profile", "meeting-controls", "discord-controls", "meeting-profile", "task-runner",
                "dev-servers", "services", "workflow-runner", "script-pad", "soundboard", "radio", "playlists", "plex-playlists",
                "audio-routing", "external-mixer", "midi-pad", "osc-pad"}


def signature(key, role, nonce, data):
    message = (role + ":" + nonce + ":" + data).encode("utf-8")
    return hmac.new(key, message, hashlib.sha256).hexdigest()


def api(path, post=False):
    request = urllib.request.Request(AGENT + path, data=b"" if post else None)
    with urllib.request.urlopen(request, timeout=4) as response:
        body = response.read()
        return json.loads(body) if body else None


def trackpad_api(body):
    request = urllib.request.Request(AGENT + "/api/trackpad", data=json.dumps(body).encode("utf-8"), headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(request, timeout=4) as response:
        response.read()


def optional(path, fallback):
    try:
        return api(path)
    except (OSError, ValueError):
        return fallback


def quota_overview(raw):
    """The cost overview card (CodexBar `cost`): totals over a window, up to 6 subscriptions and 6 models, typed and bounded."""
    if not isinstance(raw, dict): return None
    num = lambda d, k, top=1e15: d[k] if type(d.get(k)) in (int, float) and not isinstance(d.get(k), bool) and math.isfinite(d[k]) and 0 <= d[k] <= top else 0
    text = lambda d, k, n=60: d[k][:n] if isinstance(d.get(k), str) else ""
    code = lambda d, fallback: d["currencyCode"].upper() if isinstance(d.get("currencyCode"), str) and re.fullmatch(r"[A-Za-z]{3}", d["currencyCode"]) else fallback
    currency = code(raw, "USD")
    subs = [{"name": text(s, "name"), "tokens": num(s, "tokens"), "cost": num(s, "cost"), "currencyCode": code(s, currency)} for s in (raw.get("subscriptions") or [])[:6] if isinstance(s, dict)]
    models = [{"name": text(m, "modelName") or text(m, "name"), "cost": num(m, "cost"), "currencyCode": code(m, currency)} for m in (raw.get("topModels") or [])[:6] if isinstance(m, dict)]
    return {"totalTokens": num(raw, "totalTokens"), "totalCost": num(raw, "totalCost"), "currencyCode": currency, "windowDays": int(num(raw, "windowDays", 366)) or 30,
            "providerCount": int(num(raw, "providerCount", 1000)) or len(subs), "updatedAt": num(raw, "updatedAt", 4102444800000) or None, "subscriptions": subs, "topModels": models}


def quota_provider(p):
    """One AI provider for the quota widgets: what W.quotas draws (rings, reset time, pace, plan, footer, Codex session)."""
    text = lambda v, n=80: str(v)[:n] if isinstance(v, str) else None
    number = lambda v: v if type(v) in (int, float) else None
    out = {"id": text(p.get("id"), 40), "name": text(p.get("name")), "plan": text(p.get("plan"), 40), "extra": text(p.get("extra"), 120),
           "error": text(p.get("error"), 160), "updatedAt": number(p.get("updatedAt")),
           "limits": [{"label": text(l.get("label")), "percent": number(l.get("percent")), "resetDescription": text(l.get("resetDescription")),
                       "resetsAt": number(l.get("resetsAt")), "windowSec": number(l.get("windowSec")), "severity": text(l.get("severity"), 20)}
                      for l in (p.get("limits") or [])[:8] if isinstance(l, dict)]}
    codex = p.get("codex")
    if isinstance(codex, dict):
        out["codex"] = {k: (text(codex.get(k), 60) if k in ("model", "effort") else number(codex.get(k)))
                        for k in ("model", "effort", "totalTokens", "totalInput", "totalOutput", "totalCached", "totalReasoning", "lastInput", "contextWindow")}
    return out


def glucose_snapshot(raw):
    """Bounded glucose data only; never pass through credentials or unknown fields."""
    if not isinstance(raw, dict): return {}
    def number(value, low, high):
        return value if type(value) in (int, float) and math.isfinite(value) and low <= value <= high else None
    now = raw.get("now") if isinstance(raw.get("now"), dict) else {}
    value, stamp = number(now.get("value"), 20, 1000), number(now.get("time"), 1, 4102444800000)
    reading = None
    if value is not None and stamp is not None:
        direction = now.get("direction") if now.get("direction") in ("DoubleUp", "SingleUp", "FortyFiveUp", "Flat", "FortyFiveDown", "SingleDown", "DoubleDown") else None
        reading = {"value": value, "time": stamp, "direction": direction, "delta": number(now.get("delta"), -980, 980), "stale": now.get("stale") is True}
    points = []
    history = raw.get("history") if isinstance(raw.get("history"), list) else []
    for point in history[-288:]:
        if not isinstance(point, dict): continue
        t, v = number(point.get("t"), 1, 4102444800000), number(point.get("v"), 20, 1000)
        if t is not None and v is not None: points.append({"t": t, "v": v})
    target = raw.get("targets") if isinstance(raw.get("targets"), dict) else {}
    low, high = number(target.get("low"), 20, 1000), number(target.get("high"), 20, 1000)
    if low is None or high is None or low >= high: low, high = 70, 180
    tir = raw.get("timeInRange") if isinstance(raw.get("timeInRange"), dict) else {}
    pct = number(tir.get("in"), 0, 100); samples = number(tir.get("samples"), 1, 8640)
    pump = raw.get("pump") if isinstance(raw.get("pump"), dict) else {}
    extras = raw.get("extras") if isinstance(raw.get("extras"), dict) else {}
    text = lambda x: x[:32] if isinstance(x, str) else None
    return {"now": reading, "history": points, "targets": {"low": low, "high": high},
            "timeInRange": {"in": pct, "samples": samples} if pct is not None and samples is not None else None,
            "iob": number(raw.get("iob"), 0, 1000), "cob": number(raw.get("cob"), 0, 10000),
            "pump": {"reservoir": number(pump.get("reservoir"), 0, 10000), "battery": number(pump.get("battery"), 0, 100)},
            "loop": text(raw.get("loop")), "extras": {"sensorAge": text(extras.get("sensorAge")), "cannulaAge": text(extras.get("cannulaAge")), "brief": extras.get("brief")[:240] if isinstance(extras.get("brief"), str) else None},
            "error": bool(raw.get("errors"))}


def obs_view(deck, full):
    """OBS widget state: typed and bounded. `deck` is /api/controls/obs (connected, scenes), `full` is /api/obs (enabled, control, snapshot)."""
    deck = deck if isinstance(deck, dict) else {}; full = full if isinstance(full, dict) else {}
    snap = full.get("snapshot") if isinstance(full.get("snapshot"), dict) else {}
    num = lambda k: snap[k] if type(snap.get(k)) in (int, float) and not isinstance(snap.get(k), bool) else 0
    scenes = [s for s in (snap.get("scenes") or deck.get("scenes") or [])[:50] if isinstance(s, str) and len(s) <= 256]
    return {"connected": bool(deck.get("connected") or snap.get("connected")), "scenes": scenes, "enabled": full.get("enabled") is True, "control": full.get("control") is True,
            "streaming": snap.get("streaming") is True, "recording": snap.get("recording") is True, "recordPaused": snap.get("recordPaused") is True,
            "streamMs": num("streamMs"), "recordMs": num("recordMs"), "scene": snap["scene"][:256] if isinstance(snap.get("scene"), str) else None,
            "micMuted": snap["micMuted"] if isinstance(snap.get("micMuted"), bool) else None, "error": snap["error"][:200] if isinstance(snap.get("error"), str) else None}


def apply_fixture(payload):
    """Test seam: PHONEBOX_FIXTURE=<json path> overlays fake docker/ha/mqtt/obs data (`controls` is merged, other keys replace)."""
    path = os.environ.get("PHONEBOX_FIXTURE")
    if not path: return payload
    try:
        with open(path, encoding="utf-8") as f: fixture = json.load(f)
    except (OSError, ValueError):
        return payload
    if not isinstance(fixture, dict): return payload
    for key, value in fixture.items():
        if key in ("controls", "layout") and isinstance(value, dict) and isinstance(payload.get(key), dict): payload[key] = dict(payload[key], **value)
        else: payload[key] = value
    if isinstance(payload.get("layout"), dict) and "layout" in fixture:  # the tablet only takes a layout whose revision changed
        layout = {k: v for k, v in payload["layout"].items() if k != "revision"}
        layout["revision"] = hashlib.sha256(json.dumps(layout, sort_keys=True, ensure_ascii=True, separators=(",", ":")).encode("utf-8")).hexdigest()
        payload["layout"] = layout
    return payload


def github_prs(items, limit=8):
    """Pull requests for the GitHub widget: the fields prRow() draws, cut like the other lists."""
    out = []
    for pr in (items or [])[:limit]:
        if not isinstance(pr, dict) or type(pr.get("number")) is not int: continue
        text = lambda k, n: pr[k][:n] if isinstance(pr.get(k), str) else None
        out.append({"repo": text("repo", 80), "number": pr["number"], "title": text("title", 160), "draft": pr.get("draft") is True, "review": text("review", 24), "ci": text("ci", 16)})
    return out


def vikunja_tasks(raw, limit=40):
    """Open Vikunja tasks for the tablet: the fields the widget draws, cut like the calendar events."""
    tasks = []
    for task in (raw.get("tasks") or [])[:limit]:
        if not isinstance(task, dict) or type(task.get("id")) is not int or not isinstance(task.get("title"), str):
            continue
        due, project, done = task.get("due"), task.get("project"), task.get("percentDone")
        tasks.append({"id": task["id"], "title": task["title"][:160], "project": project[:60] if isinstance(project, str) else "",
                      "projectId": task.get("projectId") if type(task.get("projectId")) is int else None,
                      "due": due if type(due) in (int, float) and 0 <= due <= 4102444800000 else None,
                      "priority": task.get("priority") if type(task.get("priority")) is int and 0 <= task["priority"] <= 5 else 0,
                      "percentDone": done if type(done) in (int, float) and 0 <= done <= 1 else 0})
    error = raw.get("error")
    return {"tasks": tasks, "updated": raw.get("updated"), "error": error[:200] if isinstance(error, str) else None,
            "configured": raw.get("configured") is True, "canDone": raw.get("canDone") is True}


def fetch_json(url):
    request = urllib.request.Request(url, headers={"User-Agent": "PhoneBox"})
    with urllib.request.urlopen(request, timeout=8) as response:
        return json.loads(response.read(2_000_000))


def option_lines(value, default):
    items = value if isinstance(value, list) else value.split("\n") if isinstance(value, str) else default
    return [str(x).strip() for x in items if str(x).strip()]


def fx_spec(options):
    base = str(options.get("base") or "EUR").upper()
    symbols = [x.upper() for x in option_lines(options.get("symbols"), ["TRY", "USD", "GBP"])][:8]
    return base, symbols, "fx:" + base + ":" + ",".join(symbols)


def cg_spec(options):
    coins = [x.lower() for x in option_lines(options.get("coins"), ["bitcoin", "ethereum", "solana"])][:8]
    currency = str(options.get("currency") or "usd").lower()
    return currency, coins, "cg:" + currency + ":" + ",".join(coins)


def thin(series, limit):
    """At most `limit` points, evenly spread, the last one kept."""
    series = [float(v) for v in series if type(v) in (int, float) and not isinstance(v, bool) and math.isfinite(v)]
    if len(series) <= limit: return series
    return [series[round(i * (len(series) - 1) / (limit - 1))] for i in range(limit)]


def hn_load():
    items = []
    for ident in fetch_json("https://hacker-news.firebaseio.com/v0/topstories.json")[:15]:
        try: item = fetch_json("https://hacker-news.firebaseio.com/v0/item/" + str(int(ident)) + ".json")
        except (OSError, ValueError): continue
        if not isinstance(item, dict) or not isinstance(item.get("title"), str): continue
        host = urllib.parse.urlparse(item["url"]).hostname if isinstance(item.get("url"), str) else None
        count = lambda k: item[k] if type(item.get(k)) is int else 0
        items.append({"t": item["title"][:200], "s": count("score"), "c": count("descendants"), "h": (host or "news.ycombinator.com").removeprefix("www.")[:80]})
    return {"at": int(time.time() * 1000), "items": items} if items else None


def fx_load(base, symbols):
    if not re.fullmatch(r"[A-Z]{3}", base) or not symbols or not all(re.fullmatch(r"[A-Z]{3}", x) for x in symbols): return None
    start = (datetime.date.today() - datetime.timedelta(days=31)).isoformat()
    rates = fetch_json("https://api.frankfurter.dev/v1/" + start + "..?" + urllib.parse.urlencode({"base": base, "symbols": ",".join(symbols)})).get("rates") or {}
    days = sorted(rates)
    if not days: return None
    rows = []
    for symbol in symbols:
        series = [rates[day][symbol] for day in days if isinstance(rates[day], dict) and type(rates[day].get(symbol)) in (int, float) and rates[day][symbol] > 0]
        if not series: continue
        change = (series[-1] - series[-2]) / series[-2] * 100 if len(series) > 1 else None
        rows.append({"s": symbol, "v": series[-1], "p": change, "series": thin(series, 32)})
    return {"at": int(time.time() * 1000), "date": days[-1], "rows": rows}


def cg_load(currency, coins):
    if not re.fullmatch(r"[a-z]{2,8}", currency) or not coins or not all(re.fullmatch(r"[a-z0-9-]{1,64}", x) for x in coins): return None
    raw = fetch_json("https://api.coingecko.com/api/v3/coins/markets?" + urllib.parse.urlencode({"vs_currency": currency, "ids": ",".join(coins), "sparkline": "true", "price_change_percentage": "24h"}))
    rows = []
    for coin in raw[:8]:
        if not isinstance(coin, dict) or type(coin.get("current_price")) not in (int, float): continue
        change = coin.get("price_change_percentage_24h")
        rows.append({"s": str(coin.get("symbol") or "")[:12].upper(), "v": coin["current_price"], "p": change if type(change) in (int, float) else 0,
                     "series": thin((coin.get("sparkline_in_7d") or {}).get("price") or [], 42)})
    return {"at": int(time.time() * 1000), "rows": rows} if rows else None


class WebCache:
    """Internet data for the hackernews, exchange and crypto widgets. A thread reloads it when its time is up, so a slow site never stalls the panel."""
    def __init__(self):
        self.entries, self.lock = {}, threading.Lock()

    def get(self, key, ttl, loader):
        with self.lock:
            entry = self.entries.setdefault(key, {"value": None, "next": 0, "busy": False})
            if time.monotonic() >= entry["next"] and not entry["busy"]:
                entry["busy"] = True
                threading.Thread(target=self.load, args=(entry, ttl, loader), daemon=True).start()
            return entry["value"]

    def load(self, entry, ttl, loader):
        try: value = loader()
        except (OSError, ValueError, KeyError, TypeError, AttributeError): value = None
        with self.lock:
            if value is not None: entry["value"] = value
            entry["next"] = time.monotonic() + (ttl if value is not None else 60)
            entry["busy"] = False


def stocks_view(raw, limit=30):
    raw = raw if isinstance(raw, dict) else {}
    text = lambda q, k, n: q[k][:n] if isinstance(q.get(k), str) else ""
    num = lambda q, k: q[k] if type(q.get(k)) in (int, float) and math.isfinite(q[k]) else 0
    quotes = [{"code": text(q, "code", 24), "name": text(q, "name", 60), "englishName": text(q, "englishName", 60), "price": num(q, "price"), "change": num(q, "change"), "changePct": num(q, "changePct")}
              for q in (raw.get("quotes") or [])[:limit] if isinstance(q, dict)]
    return {"quotes": quotes, "updated": raw.get("updated") if isinstance(raw.get("updated"), str) else None, "error": raw.get("error")[:200] if isinstance(raw.get("error"), str) else None}


def feeds_view(raw, limit=60):
    raw = raw if isinstance(raw, dict) else {}
    items = []
    for item in (raw.get("items") or [])[:limit]:
        if not isinstance(item, dict) or not isinstance(item.get("id"), str) or not isinstance(item.get("title"), str): continue
        published = item.get("published")
        items.append({"id": item["id"][:64], "title": item["title"][:200], "source": str(item.get("source") or "")[:60], "category": str(item.get("category") or "")[:40],
                      "published": published if type(published) in (int, float) and 0 <= published <= 4102444800000 else 0, "openable": item.get("openable") is True})
    return {"items": items, "updated": raw.get("updated") if type(raw.get("updated")) in (int, float, str) else None, "canOpen": raw.get("canOpen") is True,
            "errors": [str(e)[:200] for e in (raw.get("errors") or [])[:5]]}


def command_view(raw):
    """What a command widget draws: its output (cut), whether it failed, and when it ran."""
    raw = raw if isinstance(raw, dict) else {}
    num = lambda k: raw[k] if type(raw.get(k)) in (int, float) and math.isfinite(raw[k]) else 0
    return {"output": raw["output"][:2000] if isinstance(raw.get("output"), str) else "", "ok": raw.get("ok") is not False, "running": raw.get("running") is True, "at": num("at"), "durationMs": num("durationMs")}


def rules_view(config, state):
    """The rules of the agent's config and which hold now, for the rules widget."""
    listed = [{"id": r["id"][:64], "name": str(r.get("name") or "")[:80], "when": str(r.get("when") or "")[:40]}
              for r in (config.get("rules") or [])[:40] if isinstance(r, dict) and isinstance(r.get("id"), str) and r.get("enabled") is not False]
    active = [i[:64] for i in (state.get("rules") or [])[:40] if isinstance(i, str)] if isinstance(state.get("rules"), list) else []
    paused = state.get("rulesPaused")
    return {"list": listed, "active": active, "pausedUntil": paused if type(paused) in (int, float) and 0 < paused <= 4102444800000 else None}


def charge_view(config):
    charge = config.get("charge") if isinstance(config.get("charge"), dict) else {}
    pct = lambda k, d: charge[k] if type(charge.get(k)) is int and 0 <= charge[k] <= 100 else d
    return {"enabled": charge.get("enabled") is True, "min": pct("min", 50), "max": pct("max", 80)}


def iso_ms(value):
    """Epoch ms of an ISO time from the agent (a time without a zone is the PC's local time), or None."""
    if not isinstance(value, str): return None
    try:
        text = re.sub(r"\.(\d+)", lambda m: "." + m.group(1)[:6].ljust(6, "0"), value.strip().replace("Z", "+00:00"), count=1)
        return int(datetime.datetime.fromisoformat(text).timestamp() * 1000)
    except (ValueError, OverflowError, OSError): return None


def llamaswap_view(raw):
    """What the llama-swap widget draws: loaded models, requests in flight, today's totals and the speed. Empty until the agent answers."""
    if not isinstance(raw, dict) or not raw: return {}
    text = lambda v, n: v[:n] if isinstance(v, str) else ""
    count = lambda v: v if type(v) is int and 0 <= v <= 10 ** 12 else None
    listed = raw.get("inflightRequests") if isinstance(raw.get("inflightRequests"), list) else []
    reqs = [{"id": text(r.get("id"), 64), "model": text(r.get("model"), 80), "elapsedMs": count(r.get("elapsedMs")) or 0} for r in listed[:8] if isinstance(r, dict) and text(r.get("id"), 64)]
    tps = raw.get("genTps")
    models = raw.get("loadedModels") if isinstance(raw.get("loadedModels"), list) else []
    return {"configured": raw.get("configured") is not False, "connected": raw.get("connected") is True, "error": text(raw.get("error"), 120), "version": text(raw.get("version"), 40),
            "loadedModels": [m[:80] for m in models[:6] if isinstance(m, str)], "genTps": tps if type(tps) in (int, float) and math.isfinite(tps) and 0 <= tps <= 100000 else None,
            "todayRequests": count(raw.get("todayRequests")), "todayInputTokens": count(raw.get("todayInputTokens")), "todayOutputTokens": count(raw.get("todayOutputTokens")),
            "lastRequestAt": iso_ms(raw.get("lastRequestAt")), "inflight": max(len(reqs), count(raw.get("inflight")) or 0), "inflightRequests": reqs}


LRC_LEAD = re.compile(r"\s*(?:\[\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?\]\s*)+")
LRC_STAMP = re.compile(r"\[(\d{1,3}):(\d{1,2}(?:[.:]\d{1,3})?)\]")


def parse_lrc(text, limit=400):
    """Timed lyrics "[01:02.50] words" as [[ms, words]] in time order (lyrics.js parseLrc); a line without a time is left out."""
    lines = []
    for raw in str(text or "").splitlines():
        lead = LRC_LEAD.match(raw)
        if not lead: continue
        words = raw[lead.end():].strip()[:160]
        for m in LRC_STAMP.finditer(lead.group(0)):  # a line sung twice carries two times
            lines.append([round((int(m.group(1)) * 60 + float(m.group(2).replace(":", "."))) * 1000), words])
    lines.sort(key=lambda line: line[0])
    return lines[:limit]


def lyrics_view(raw):
    """The agent's answer for one track as the widget draws it: a status and the timed lines or the plain text, cut to a size the tablet holds."""
    raw = raw if isinstance(raw, dict) else {}
    text = lambda v, n: v[:n] if isinstance(v, str) else ""
    plain = "\n".join(line[:160] for line in text(raw.get("plain"), 20000).splitlines()[:300])
    return {"status": raw["status"] if raw.get("status") in {"ok", "notfound", "idle", "off", "error"} else "error", "title": text(raw.get("title"), 120), "artist": text(raw.get("artist"), 120),
            "lines": parse_lrc(raw.get("synced")), "plain": plain, "instrumental": raw.get("instrumental") is True}


def lyrics_media_view(raw):
    """The track playing on the PC: what the lyrics widget needs to follow it. None for nothing or a phone's track (the agent only knows the PC's)."""
    if not isinstance(raw, dict) or raw.get("phone") is True or not isinstance(raw.get("title"), str) or not raw["title"].strip(): return None
    text = lambda k, n: raw[k][:n] if isinstance(raw.get(k), str) else ""
    ms = lambda k: raw[k] if type(raw.get(k)) in (int, float) and math.isfinite(raw[k]) and 0 <= raw[k] <= 10 ** 9 else 0
    return {"app": text("app", 80), "title": text("title", 160), "artist": text("artist", 160), "album": text("album", 160), "durMs": int(ms("durMs")), "posMs": int(ms("posMs")), "playing": raw.get("playing") is True}


def lyrics_fetch(ident):
    """One lookup. The agent may take ~10 s to ask LRCLIB, longer than api() waits."""
    with urllib.request.urlopen(AGENT + "/api/lyrics?" + urllib.parse.urlencode({"widget": ident}), timeout=25) as response:
        view = lyrics_view(json.loads(response.read()))
    if view["status"] == "error": raise ValueError("lyrics lookup failed")  # WebCache retries in a minute
    return view


def lyrics_widgets(layout, page, all_data):
    """(page/widget id, widget) of each lyrics widget on the visible page; a stack card's id is stack:card, as the agent names it."""
    return [(p["id"] + "/" + w["id"], w) for p in layout.get("pages", []) if p.get("enabled", True) and isinstance(p.get("id"), str) and (all_data or p.get("id") == page)
            for w in (p.get("widgets") or []) if w.get("type") == "lyrics" and isinstance(w.get("id"), str)][:6]


def lyrics_data(web, widgets, raw_media):
    """The "lyrics" payload: the track and, per widget, its lyrics. Only a widget with its own "lookup" turned on asks the agent, once per song."""
    media = lyrics_media_view(raw_media)
    track = "\n".join([media["app"], media["title"], media["artist"], media["album"], str(media["durMs"])]) if media else ""
    items, live = {}, set()
    for ident, widget in widgets:
        if (widget.get("options") or {}).get("lookup") is not True: items[ident] = {"status": "off"}
        elif not track: items[ident] = {"status": "idle"}
        else:
            key = "lyrics:" + ident + "\n" + track; live.add(key)
            value = web.get(key, 3600, lambda ident=ident: lyrics_fetch(ident))
            if value is None:
                with web.lock: entry = dict(web.entries.get(key) or {})
                value = entry.get("value") or {"status": "error" if not entry.get("busy") and entry.get("next", 0) > time.monotonic() else "loading"}
            items[ident] = value
    with web.lock:
        for key in [k for k in web.entries if k.startswith("lyrics:") and k not in live]: del web.entries[key]
    return {"media": media, "items": items}


def spectrum_view(raw):
    """One spectrum frame: up to 48 band levels 0-100 (None while there is none), and whether the agent captures."""
    raw = raw if isinstance(raw, dict) else {}
    bands = raw.get("b")
    ok = isinstance(bands, list) and all(type(v) in (int, float) and math.isfinite(v) for v in bands[:48])
    return {"b": [min(100, max(0, int(v))) for v in bands[:48]] if ok and bands else None, "shown": raw.get("shown") is not False, "active": raw.get("active") is not False}


class SpectrumFeed:
    """Polls /api/spectrum about 5 times a second while a spectrum widget is on the visible page and puts each new frame straight into the collector's snapshot (collect() only runs every 2 s)."""
    def __init__(self, collector):
        self.collector, self.until, self.value = collector, 0, None
        threading.Thread(target=self._run, daemon=True).start()

    def want(self): self.until = time.monotonic() + 4  # collect() renews it; the poll stops by itself once the widget is off the page

    def _run(self):
        while not self.collector.stopped:
            if time.monotonic() >= self.until: time.sleep(.25); continue
            try: view = spectrum_view(api("/api/spectrum"))
            except (OSError, ValueError): time.sleep(1); continue
            if view != self.value: self.value = view; self.publish(view)
            time.sleep(.2)

    def publish(self, view):
        with self.collector.lock:
            snap = self.collector.snapshot
            if snap is None: return
            self.collector.snapshot = dict(snap, payload=dict(snap["payload"], spectrum=view)); self.collector.generation += 1


def clip(value, limit):
    return value[:limit] if isinstance(value, str) else ""


def stamp(value, low, high):
    """An integer inside [low, high] or 0: timestamps and counters the agent sends are typed before the tablet sees them."""
    return value if type(value) is int and low <= value <= high else 0


def discord_ops(layout):
    """The voice actions the Discord widgets on enabled pages allow, by the agent's rule: the bar's Control allows mute, deafen and leave only."""
    ops = set()
    if any((w.get("options") or {}).get("control") is True for w in visible_widgets(layout, None, "discord")): ops |= {"mute", "deafen", "inputmode", "leave", "join"}
    if any((w.get("options") or {}).get("control") is True for w in visible_widgets(layout, None, "discord-bar")): ops |= {"mute", "deafen", "leave"}
    return ops


def discord_people(items, limit):
    return [{"id": clip(m.get("id"), 64), "name": clip(m.get("name"), 40), "muted": m.get("muted") is True, "deafened": m.get("deafened") is True, "speaking": m.get("speaking") is True}
            for m in (items if isinstance(items, list) else [])[:limit] if isinstance(m, dict) and isinstance(m.get("id"), str)]


def discord_view(raw, ops):
    """What the discord and discord-bar widgets draw: the agent's snapshot cut to what is drawn (no avatars, no icons), plus the allowed actions."""
    raw = raw if isinstance(raw, dict) else {}
    if not raw: return {}
    snap = raw.get("snapshot") if isinstance(raw.get("snapshot"), dict) else {}
    channels = [{"id": clip(c.get("id"), 64), "name": clip(c.get("name"), 60), "guild": clip(c.get("guild"), 60), "guildId": clip(c.get("guildId"), 64), "people": discord_people(c.get("people"), 8)}
                for c in (snap.get("channels") if isinstance(snap.get("channels"), list) else [])[:60] if isinstance(c, dict) and isinstance(c.get("id"), str)]
    notes = [{"title": clip(n.get("title"), 80), "body": clip(n.get("body"), 160), "ts": stamp(n.get("ts"), 0, 4102444800000)}
             for n in (snap.get("notifications") if isinstance(snap.get("notifications"), list) else [])[:6] if isinstance(n, dict)]
    return {"enabled": raw.get("enabled") is True, "connected": snap.get("connected") is True, "error": clip(snap.get("error"), 120),
            "muted": snap.get("muted") is True, "deafened": snap.get("deafened") is True,
            "inputMode": snap.get("inputMode") if snap.get("inputMode") in {"VOICE_ACTIVITY", "PUSH_TO_TALK"} else "", "pttKey": snap.get("pttKey") is True,
            "channelId": clip(snap.get("channelId"), 64), "channelName": clip(snap.get("channelName"), 60), "channelKind": clip(snap.get("channelKind"), 20),
            "members": discord_people(snap.get("members"), 25), "channels": channels, "notifications": notes, "ops": sorted(ops)}


def steam_view(raw):
    """What the steam and steam-activity widgets draw: presence only, no avatars; the friends in a game or online come first so the cut keeps them."""
    raw = raw if isinstance(raw, dict) else {}
    if not raw: return {}
    snap = raw.get("snapshot") if isinstance(raw.get("snapshot"), dict) else {}
    friends = [{"id": clip(f.get("id"), 32), "name": clip(f.get("name"), 40), "state": f["state"] if type(f.get("state")) is int and 0 <= f["state"] <= 6 else -1,
                "game": clip(f.get("game"), 60), "lastLogoff": stamp(f.get("lastLogoff"), 1, 4102444800)}
               for f in (snap.get("friends") if isinstance(snap.get("friends"), list) else []) if isinstance(f, dict) and isinstance(f.get("id"), str)]
    friends.sort(key=lambda f: (not f["game"], f["state"] <= 0))
    events = [{"id": clip(e.get("id"), 32), "name": clip(e.get("name"), 40), "kind": e.get("kind") if e.get("kind") in {"playing", "online", "offline"} else "online",
               "game": clip(e.get("game"), 60), "at": stamp(e.get("at"), 0, 4102444800000)}
              for e in (snap.get("activity") if isinstance(snap.get("activity"), list) else [])[:20] if isinstance(e, dict) and isinstance(e.get("id"), str)]
    return {"enabled": raw.get("enabled") is True, "connected": snap.get("connected") is True, "error": clip(snap.get("error"), 120),
            "total": stamp(snap.get("totalFriends"), 0, 100000), "online": stamp(snap.get("onlineCount"), 0, 100000), "friends": friends[:80], "activity": events}


def steam_library_view(raw):
    """What the steam-library widget draws: the installed Steam games (not the ones found outside Steam) without covers, and the app id running now."""
    raw = raw if isinstance(raw, dict) else {}
    if not raw: return {}
    games = []
    for g in (raw.get("games") if isinstance(raw.get("games"), list) else [])[:200]:
        if len(games) >= 60: break
        if not isinstance(g, dict) or not isinstance(g.get("id"), str) or not re.fullmatch(r"[0-9]{1,10}", g["id"]): continue
        progress = g.get("progress")
        games.append({"id": g["id"], "name": clip(g.get("name"), 80), "state": g.get("state") if g.get("state") in {"ready", "update", "updating", "paused"} else "ready",
                      "progress": round(progress, 3) if type(progress) in (int, float) and math.isfinite(progress) and 0 <= progress <= 1 else None})
    running = raw.get("running")
    return {"enabled": raw.get("enabled") is True, "found": raw.get("found") is True, "error": clip(raw.get("error"), 120),
            "running": running if isinstance(running, str) and re.fullmatch(r"[0-9]{1,10}", running) else "", "games": games}


def guba_spec(options):
    """The stock code of a guba widget (six digits, 002317 by default), or None when it is not valid: the agent refuses anything else."""
    code = str((options if isinstance(options, dict) else {}).get("code") or "002317").strip()
    return code if re.fullmatch(r"[0-9]{6}", code) else None


def guba_view(raw, limit=15):
    """The posts the guba widget draws, typed and cut. The tablet takes the first `count` of them."""
    raw = raw if isinstance(raw, dict) else {}
    text = lambda p, k, n: p[k][:n] if isinstance(p.get(k), str) else ""
    num = lambda p, k: p[k] if type(p.get(k)) is int and 0 <= p[k] <= 10**9 else 0
    posts = [{"title": text(p, "title", 120), "author": text(p, "author", 24), "time": text(p, "time", 19), "reads": num(p, "reads"), "comments": num(p, "comments")}
             for p in (raw.get("posts") if isinstance(raw.get("posts"), list) else [])[:limit] if isinstance(p, dict)]
    updated = raw.get("updated")
    return {"posts": posts, "updated": updated if type(updated) in (int, float) and 0 < updated <= 4102444800000 else 0, "stale": raw.get("error") == "stale"}


def guba_load(code):
    """One fetch of the agent's guba feed (it keeps its own cache and the last good list); None keeps the previous value and retries soon."""
    view = guba_view(api("/api/guba?code=" + code + "&count=15"))
    return view if view["posts"] else None


def fit_jpeg(raw, box=(640, 480), limit=70000):
    """A picture shrunk to fit the tablet: JPEG as base64, small enough for one USB message. None when Pillow is missing or it cannot be made."""
    if Image is None: return None
    with Image.open(io.BytesIO(raw)) as image:
        if image.width * image.height > 40_000_000: raise ValueError("Imagem grande demais")
        image.draft("RGB", box); image.thumbnail(box)
        if image.mode in ("RGBA", "LA", "P"):
            image = image.convert("RGBA"); flat = Image.new("RGB", image.size, (11, 14, 18)); flat.paste(image, mask=image.split()[-1]); image = flat
        else:
            image = image.convert("RGB")
        for quality in (72, 56, 40):
            out = io.BytesIO(); image.save(out, format="JPEG", quality=quality)
            if out.tell() <= limit: return base64.b64encode(out.getvalue()).decode("ascii")
    return None


def image_load(url, minutes):
    """The picture of an image widget, fetched here because the tablet has no internet."""
    if not re.fullmatch(r"https?://[^\s]{1,2000}", url): return None
    target = url + (("&" if "?" in url else "?") + "_t=" + str(int(time.time()))) if minutes > 0 else url
    request = urllib.request.Request(target, headers={"User-Agent": "PhoneBox"})
    with urllib.request.urlopen(request, timeout=10) as response: raw = response.read(6 * 1024 * 1024 + 1)
    if len(raw) > 6 * 1024 * 1024: raise ValueError("Imagem grande")
    data = fit_jpeg(raw)
    return {"b": data, "at": int(time.time() * 1000)} if data else None


class PhotoShow:
    """Photo frame: every `interval` seconds the bridge takes the next photo of the agent's list (one thread per frame) and keeps one small picture to send."""
    def __init__(self):
        self.frames, self.lock = {}, threading.Lock()

    def get(self, key, options):
        interval = min(3600, max(5, int(options.get("interval") or 30) if str(options.get("interval") or "30").isdigit() else 30))
        with self.lock:
            frame = self.frames.setdefault(key, {"ids": [], "order": [], "listAt": 0, "next": 0, "busy": False, "n": 0, "status": "loading", "error": None, "b": ""})
            if not frame["busy"] and time.monotonic() >= frame["next"]:
                frame["busy"] = True
                threading.Thread(target=self.advance, args=(frame, options.get("shuffle") is not False, interval), daemon=True).start()
            return {"status": frame["status"], "error": frame["error"], "b": frame["b"], "n": frame["n"]}

    def advance(self, frame, shuffle, interval):
        delay = 5
        try:
            if not frame["ids"] or time.monotonic() - frame["listAt"] > 600:
                listing = api("/api/photos") or {}
                frame["listAt"] = time.monotonic()
                ids = [i for i in (listing.get("ids") or [])[:5000] if isinstance(i, str) and re.fullmatch(r"[A-Za-z0-9._~-]{1,200}", i)]
                if listing.get("scanning") is True: frame["status"], delay = "loading", 60; return
                if ids != frame["ids"]: frame["ids"], frame["order"] = ids, []
                if not ids: frame["status"], frame["error"], delay = "setup", (listing.get("error") if isinstance(listing.get("error"), str) else None), 60; return
            if not frame["order"]:
                frame["order"] = list(frame["ids"])
                if shuffle: random.shuffle(frame["order"])
            ident = frame["order"].pop(0)
            with urllib.request.urlopen(AGENT + "/api/photos/" + urllib.parse.quote(ident, safe=""), timeout=10) as response: raw = response.read(12 * 1024 * 1024 + 1)
            if len(raw) > 12 * 1024 * 1024: raise ValueError("Foto grande")
            data = fit_jpeg(raw)
            if data: frame["b"], frame["n"], frame["status"], frame["error"], delay = data, frame["n"] + 1, "ok", None, interval
        except (OSError, ValueError, KeyError, TypeError, AttributeError):
            pass
        finally:
            frame["next"], frame["busy"] = time.monotonic() + delay, False


def console_view(raw):
    """The app console's state for one widget: the focused app's profile (labels only), typed and bounded."""
    raw = raw if isinstance(raw, dict) else {}
    profile = raw.get("profile") if isinstance(raw.get("profile"), dict) else None
    if profile is not None and not (isinstance(profile.get("id"), str) and re.fullmatch(r"[A-Za-z0-9._~-]{1,64}", profile["id"])): profile = None
    dial = (profile or {}).get("dial") if isinstance((profile or {}).get("dial"), dict) else {}
    view = None if profile is None else {"id": profile["id"], "label": str(profile.get("label") or "")[:60],
                                         "keys": [str(k)[:30] for k in (profile.get("keys") or [])[:12]],
                                         "dial": {k: dial.get(k) is True for k in ("left", "right", "press")}}
    return {"supported": raw.get("supported") is True, "control": raw.get("control") is True, "profile": view, "known": bool(raw)}


def calendar_events(calendar, limit=40):
    """Upcoming events for the agenda widgets: the fields W.agenda draws, cut to a size the USB link carries easily."""
    events = []
    for event in calendar.get("events", [])[:limit]:
        timestamp, end = event.get("start"), event.get("end")
        if type(timestamp) in (int, float) and 0 <= timestamp <= 4102444800000:
            color = str(event.get("color") or "")
            events.append({"title": str(event.get("title", ""))[:160],
                           "date": datetime.datetime.fromtimestamp(timestamp / 1000).strftime("%d/%m %H:%M"),  # older tablet builds show this
                           "start": timestamp, "end": end if type(end) in (int, float) and end >= timestamp else timestamp,
                           "allDay": event.get("allDay") is True, "location": str(event.get("location") or "")[:80],
                           "calendar": str(event.get("calendar") or "")[:60], "color": color if re.fullmatch(r"#[0-9a-fA-F]{6}", color) else ""})
    return events


def panel_layout(config, version=None):
    """The editor's public page model; the agent already removes private widget options."""
    display = config.get("display") or {}
    codex_bar = config.get("codexBar") if isinstance(config.get("codexBar"), dict) else {}
    layout = {"pages": config.get("pages") or [], "homePage": config.get("homePage"), "version": version, "mqttActions": config.get("mqttActions") or [],
              "display": {key: display.get(key) for key in ("appearance", "accent", "theme", "tabletRows", "orientation", "pageBar", "pageBarSide", "showSeconds", "hour12", "weekStart")},
              "codexBar": {key: codex_bar.get(key) for key in ("providers", "rotate", "pageSize", "rotateInterval")}}
    canonical = json.dumps(layout, sort_keys=True, ensure_ascii=True, separators=(",", ":"))
    layout["revision"] = hashlib.sha256(canonical.encode("utf-8")).hexdigest()
    return layout


def native_delta(snapshot, previous, revision):
    """Send changed fields only; resend layout until the tablet acknowledges it."""
    payload = {key: value for key, value in snapshot.items() if previous is None or previous.get(key) != value}
    layout = snapshot.get("layout") or {}
    if revision != layout.get("revision"):
        payload["layout"] = layout
    else:
        payload.pop("layout", None)
    return payload


def has_widget(layout, types, page=None):
    return any(w.get("type") in types for p in layout.get("pages", [])
               if p.get("enabled", True) and (not page or page == "__dashboard__" or p.get("id") == page)
               for w in (p.get("widgets") or []))


def active_layout(layout, page, selections):
    """Expose only each visible stack's active child to data collection and actions."""
    pages = []
    for p in layout.get("pages", []):
        widgets = []
        for w in p.get("widgets") or []:
            if w.get("type") != "stack":
                widgets.append(w); continue
            raw = (w.get("options") or {}).get("widgets")
            if raw is None: raw = [{"type": "clock"}, {"type": "weather"}, {"type": "media"}]
            if isinstance(raw, str):
                try: raw = json.loads(raw)
                except ValueError: raw = []
            if not isinstance(raw, list): continue
            children = []
            for i, c in enumerate(raw[:12]):
                if not isinstance(c, dict) or c.get("enabled") is False or c.get("active") is False or c.get("type") in (None, "", "stack", "command"): continue
                child = dict(c, id=str(w.get("id", "")) + ":" + str(c.get("id", "card-" + str(i))))
                children.append(child)
            selected = selections.get(str(w.get("id", ""))) if isinstance(selections, dict) else None
            child = next((c for c in children if c["id"] == str(w.get("id", "")) + ":" + str(selected)), None)
            if child is None and children: child = children[0]
            if child: widgets.append(child)
        pages.append(dict(p, widgets=widgets))
    return dict(layout, pages=pages)


def visible_widgets(layout, page, kind):
    return [w for p in layout.get("pages", []) if p.get("enabled", True) and (not page or page == "__dashboard__" or p.get("id") == page)
            for w in (p.get("widgets") or []) if w.get("type") == kind]


WORLD_CLOCK_DEFAULTS = ["Tallinn=Europe/Tallinn", "Istanbul=Europe/Istanbul", "London=Europe/London", "New York=America/New_York", "Tokyo=Asia/Tokyo"]  # W.worldclock's defaults


def timezone_offsets(layout, page, now):
    zones = set()
    for widget in visible_widgets(layout, page, "analog"):
        zone = (widget.get("options") or {}).get("zone", "")
        if isinstance(zone, str): zones.add(zone.strip())
    for widget in visible_widgets(layout, page, "worldclock"):
        listed = (widget.get("options") or {}).get("zones") or WORLD_CLOCK_DEFAULTS
        if isinstance(listed, list):
            zones.update(x.split("=", 1)[-1].strip() for x in listed if isinstance(x, str))
    offsets = {}
    for zone in sorted(z for z in zones if isinstance(z, str) and 0 < len(z) <= 128)[:40]:
        try:
            offset = now.astimezone(ZoneInfo(zone)).utcoffset()
            if offset is not None: offsets[zone] = int(offset.total_seconds() * 1000)
        except (ZoneInfoNotFoundError, ValueError, OSError):
            pass
    return offsets


def ha_items(options):
    items = options.get("items") or []
    if items:
        return [(x.get("id", ""), x.get("control", options.get("control") is True) is True) for x in items if isinstance(x, dict)]
    return [(s, options.get("control") is True) for s in re.split(r"[,;\s]+", options.get("entities") or "") if s]


class PanelData:
    def __init__(self):
        self.values = {}
        self.next_update = {}

    def get(self, key, path, interval):
        if time.monotonic() >= self.next_update.get(key, 0):
            self.values[key] = optional(path, {})
            self.next_update[key] = time.monotonic() + interval
        return self.values[key]


def execute(command, shortcuts, controls, processes, obs=None, layout=None, online=True, media=None):
    """Only forward actions for controls present in the latest agent snapshot."""
    if not command:
        return None
    if not online:
        raise ValueError("Agente indisponível")
    if not isinstance(command, str) or len(command) > 8192:
        raise ValueError("Comando inválido")
    if not command.startswith("action:"):
        if command not in {s["id"] for s in shortcuts}:
            raise ValueError("Atalho desconhecido")
        return api("/api/run/" + urllib.parse.quote(command, safe=""), post=True)
    action = json.loads(command[7:])
    if not isinstance(action, dict):
        raise ValueError("Comando inválido")
    kind, op, ident = action.get("kind"), action.get("op", ""), action.get("id", "")
    if not all(isinstance(x, str) and len(x) <= 2048 for x in (kind, op, ident)):
        raise ValueError("Comando inválido")
    path = None
    if kind == "html-run":
        value = action.get("value")
        if ident not in {s["id"] for s in shortcuts} or type(value) not in (int, float) or not math.isfinite(value):
            raise ValueError("Atalho ou valor inválido")
        path = "/api/run/" + urllib.parse.quote(ident, safe="") + "?" + urllib.parse.urlencode({"value": format(value, ".12g")})
    elif kind == "note":
        page_id, text, version = action.get("page"), action.get("text"), action.get("version")
        if not isinstance(page_id, str) or not isinstance(text, str) or len(text) > 500 or not isinstance(version, str):
            raise ValueError("Nota inválida")
        if not layout or version != layout.get("version") or not any(p.get("id") == page_id and p.get("enabled", True) and any(w.get("id") == ident and w.get("type") == "note" for w in (p.get("widgets") or [])) for p in layout.get("pages", [])):
            raise ValueError("A página mudou; abra a nota novamente")
        path = "/api/widget/" + urllib.parse.quote(page_id, safe="") + "/" + urllib.parse.quote(ident, safe="") + "/note?" + urllib.parse.urlencode({"text": text, "version": version})
    elif kind == "media" and op in {"prev", "next", "playpause"}:
        path = "/api/media/" + op
    elif kind == "media" and op == "seek":
        value = action.get("value"); track = action.get("track")
        if not isinstance(media, dict) or not media.get("canSeek") or not same_track(track, media_identity(media)) or type(value) is not int or not 0 <= value <= media.get("durMs", 0): raise ValueError("Faixa mudou ou busca indisponível")
        current = api("/api/media").get("media")
        if not isinstance(current, dict) or not current.get("canSeek") or not same_track(track, media_identity(current)) or value > current.get("durMs", 0): raise ValueError("Faixa mudou ou busca indisponível")
        path = "/api/media/seek?" + urllib.parse.urlencode({"ms": value})
    elif kind == "media-volume":
        if not layout or not has_widget(layout, {"media", "volume"}): raise ValueError("Widget de volume indisponível")
        if op == "set" and type(action.get("value")) is int and 0 <= action["value"] <= 100:
            path = "/api/volume?" + urllib.parse.urlencode({"level": action["value"]})
        elif op in {"mute", "up", "down"}: path = "/api/volume?op=" + op
        else: raise ValueError("Volume inválido")
    elif kind == "deck-media" and op in {"seek", "prev", "next", "playpause"}:
        player = next((p for p in controls.get("media", []) if p.get("id") == ident), None)
        if not player: raise ValueError("Player indisponível")
        query = {"id": ident, "op": op}
        if op == "seek":
            value = action.get("value")
            if not player.get("canSeek") or not same_track(action.get("track"), deck_media_identity(player)) or type(value) is not int or not 0 <= value <= player.get("duration", 0): raise ValueError("Faixa mudou ou busca indisponível")
            fresh = api("/api/controls/state"); current = next((p for p in fresh.get("media", []) if p.get("id") == ident), None)
            if not current or not current.get("canSeek") or not same_track(action.get("track"), deck_media_identity(current)) or value > current.get("duration", 0): raise ValueError("Faixa mudou ou busca indisponível")
            query["value"] = value
        path = "/api/controls/command/media?" + urllib.parse.urlencode(query)
    elif kind == "obs" and op in {"record", "stream", "pause", "mic"}:
        path = ("/api/obs/" if op == "mic" else "/api/controls/obs/") + op
    elif kind == "obs" and op == "scene" and ident in (obs or {}).get("scenes", []):
        path = "/api/controls/obs/scene?" + urllib.parse.urlencode({"id": ident})
    elif kind == "kill" and any(p.get("name") == ident and not p.get("locked") for p in processes):
        path = "/api/procs/kill?" + urllib.parse.urlencode({"name": ident})
    elif kind in {"device", "session"}:
        audio = controls.get("audio") or {}
        entries = audio.get("devices" if kind == "device" else "sessions") or []
        if not any(x.get("id") == ident and (kind != "device" or x.get("canControl")) for x in entries):
            raise ValueError("Controle de áudio indisponível")
        query = {"id": ident}
        if type(action.get("value")) is int and 0 <= action["value"] <= 100:
            query["value"] = action["value"]
        elif type(action.get("muted")) is bool:
            query["muted"] = str(action["muted"]).lower()
        else:
            raise ValueError("Volume inválido")
        path = "/api/controls/command/" + kind + "?" + urllib.parse.urlencode(query)
    elif kind == "radio" and op == "toggle" and any(a.get("id") == ident and a.get("kind") == "radio" for a in controls.get("actions", [])):
        path = "/api/controls/command/action?" + urllib.parse.urlencode({"id": ident, "op": "toggle"})
    elif kind == "deck":
        items = list(controls.get("actions", [])) + [dict(s, id="shortcut:" + s["id"]) for s in controls.get("shortcuts", [])]
        target = next((a for a in items if a.get("id") == ident and a.get("available") is not False), None)
        if not target or op not in {"", "focus", "toggle", "stop"} or (op == "focus" and target.get("kind") not in {"app", "shortcut"}) or (op == "toggle" and target.get("kind") != "radio") or (op == "stop" and target.get("kind") != "server"):
            raise ValueError("Ação do Control Deck indisponível")
        path = "/api/controls/command/action?" + urllib.parse.urlencode({"id": ident, "op": op})
    elif kind == "profile" and any(p.get("id") == ident and p.get("available") is not False for p in controls.get("profiles", [])):
        path = "/api/controls/command/profile?" + urllib.parse.urlencode({"id": ident})
    elif kind == "sound-stop" and any(a.get("id") == ident and a.get("kind") in {"sound", "radio"} for a in controls.get("actions", [])):
        path = "/api/controls/command/sound-stop?" + urllib.parse.urlencode({"id": ident})
    elif kind == "safety" and op in {"panic", "mics-camera-off", "mics-on"}:
        widgets = {"panic-mute"} if op == "panic" else {"panic-mute", "mics-camera-off"} if op == "mics-on" else {"mics-camera-off"}
        if not layout or not has_widget(layout, widgets):
            raise ValueError("Controle indisponível")
        if op == "mics-on" and not controls.get("micsToUnmute"):
            raise ValueError("Nenhum microfone para reativar")
        path = "/api/controls/command/" + op
    elif kind == "docker" and op in {"start", "stop", "restart"}:
        docker = controls.get("docker") or {}
        if not docker.get("control") or not any(c.get("id") == ident for c in (docker.get("snapshot") or {}).get("containers", [])):
            raise ValueError("Controle de container indisponível")
        path = "/api/docker/" + urllib.parse.quote(ident, safe="") + "/" + op
    elif kind == "system" and op in {"lock", "monitor-off"} and layout and has_widget(layout, {"system-keys"}):
        path = "/api/controls/command/" + op
    elif kind == "power-plan" and any(p.get("id") == ident and p.get("available") is not False for p in controls.get("powerPlans", [])):
        path = "/api/controls/command/power-plan?" + urllib.parse.urlencode({"id": ident})
    elif kind == "brightness" and any(m.get("id") == ident and type(m.get("brightness")) is int for m in controls.get("monitors", [])):
        value = action.get("value")
        if type(value) is not int or not 0 <= value <= 100: raise ValueError("Brilho inválido")
        path = "/api/controls/command/brightness?" + urllib.parse.urlencode({"id": ident, "value": value})
    elif kind == "ha" and layout and any(ident == entity and can for w in visible_widgets(layout, None, "ha") for entity, can in ha_items(w.get("options") or {})):
        path = "/api/ha/toggle/" + urllib.parse.quote(ident, safe="")
    elif kind == "vikunja" and op == "done":
        vikunja = controls.get("vikunja") or {}
        if not layout or not vikunja.get("canDone") or not any((w.get("options") or {}).get("control") is True for w in visible_widgets(layout, None, "vikunja")) \
                or not re.fullmatch(r"[0-9]{1,18}", ident) or int(ident) not in vikunja.get("ids", []):
            raise ValueError("Marcar tarefa indisponível")
        path = "/api/vikunja/done?" + urllib.parse.urlencode({"id": ident})
    elif kind == "console" and re.fullmatch(r"k\d{1,2}|dial-left|dial-right|dial-press", op):
        page_id, _, widget_id = ident.partition("/")
        profile = (controls.get("console") or {}).get(ident)
        times = action.get("value", 1)
        if not layout or not profile or type(times) is not int or not 1 <= times <= 5 or not any(w.get("id") == widget_id and (w.get("options") or {}).get("control") is True
                for p in layout.get("pages", []) if p.get("enabled", True) and p.get("id") == page_id for w in (p.get("widgets") or []) if w.get("type") == "app-console"):
            raise ValueError("Console indisponível")
        path = "/api/console/" + urllib.parse.quote(profile, safe="") + "/" + op + "?" + urllib.parse.urlencode({"widget": ident, "times": times})
    elif kind == "command" and op == "run":
        page_id, _, widget_id = ident.partition("/")
        if not layout or not any(w.get("id") == widget_id for p in layout.get("pages", []) if p.get("enabled", True) and p.get("id") == page_id for w in (p.get("widgets") or []) if w.get("type") == "command"):
            raise ValueError("Comando indisponível")
        api("/api/widget/" + urllib.parse.quote(page_id, safe="") + "/" + urllib.parse.quote(widget_id, safe="") + "?force=true")
        return None
    elif kind == "rules" and op in {"pause", "resume"} and layout and has_widget(layout, {"rules"}):
        path = "/api/rules/pause?minutes=" + ("60" if op == "pause" else "0")
# none: the three widgets only read; the lyrics lines are not tappable
    elif kind == "discord" and op in {"mute", "deafen", "inputmode", "leave", "join"}:
        if not layout or op not in discord_ops(layout) or (op == "join" and ident not in (controls.get("discord") or {}).get("channels", [])):
            raise ValueError("Controle do Discord indisponível")
        path = "/api/discord/" + op + ("?" + urllib.parse.urlencode({"channel": ident}) if op == "join" else "")
    elif kind == "steam-launch" and op == "start":
        head, _, game = ident.rpartition("#"); page_id, _, widget_id = head.partition("/")
        if not layout or game not in (controls.get("steamlib") or {}).get("ids", []) or not any((w.get("options") or {}).get("allowLaunch") is True
                for p in layout.get("pages", []) if p.get("enabled", True) and p.get("id") == page_id for w in (p.get("widgets") or []) if w.get("id") == widget_id and w.get("type") == "steam-library"):
            raise ValueError("Iniciar jogo indisponível")
        path = "/api/steam/launch?" + urllib.parse.urlencode({"id": game, "widget": page_id + "/" + widget_id})
    elif kind == "feeds" and op == "open":
        feeds = controls.get("feeds") or {}
        if not layout or not feeds.get("canOpen") or not any((w.get("options") or {}).get("open") is True for w in visible_widgets(layout, None, "feeds")) or ident not in feeds.get("ids", []):
            raise ValueError("Abrir notícia indisponível")
        path = "/api/feeds/open?" + urllib.parse.urlencode({"id": ident})
    elif kind == "mqtt" and layout:
        page_id, widget_id = action.get("page"), action.get("widget")
        widget = next((w for p in layout.get("pages", []) if p.get("enabled", True) and p.get("id") == page_id for w in (p.get("widgets") or []) if w.get("id") == widget_id and w.get("type") == "mqtt"), None)
        opts = (widget or {}).get("options") or {}
        definition = next((a for a in layout.get("mqttActions", []) if a.get("id") == ident), None)
        if opts.get("control") is not True or ident not in [x.strip() for x in str(opts.get("actions") or "").split(",")] or not definition:
            raise ValueError("Ação MQTT indisponível")
        query = {"widget": str(page_id) + "/" + str(widget_id)}
        if definition.get("kind") == "slider":
            value = action.get("value")
            if not isinstance(value, (int, float)) or isinstance(value, bool) or not -1000000000 <= value <= 1000000000: raise ValueError("Valor MQTT inválido")
            query["value"] = str(value)
        path = "/api/mqtt/action/" + urllib.parse.quote(ident, safe="") + "?" + urllib.parse.urlencode(query)
    elif kind == "trackpad" and op in {"move", "click", "rightclick", "scroll"}:
        if not layout or not any((w.get("options") or {}).get("control") is True for w in visible_widgets(layout, None, "trackpad")):
            raise ValueError("Trackpad indisponível")
        values = {k: action.get(k, 0) for k in ("dx", "dy", "delta")}
        if any(type(v) not in (int, float) or not -500 <= v <= 500 for v in values.values()): raise ValueError("Movimento inválido")
        trackpad_api(dict(values, type=op))
        return None
    if path is None:
        raise ValueError("Comando não permitido")
    result = api(path, post=True)
    if isinstance(result, dict) and (result.get("ok") is False or result.get("error")):
        raise ValueError(result.get("error") or "Controle indisponível")
    return result


class Weather:
    def __init__(self):
        self.value = None
        self.next_update = 0
        self.location = None
        self.loading = False

    def update(self, config):
        weather = config.get("weather") or {}
        lat, lon = weather.get("lat"), weather.get("lon")
        if type(lat) not in (int, float) or type(lon) not in (int, float) or not (-90 <= lat <= 90 and -180 <= lon <= 180):
            return
        location = (lat, lon, str(weather.get("city") or ""))
        if self.loading or (self.location == location and time.monotonic() < self.next_update):
            return
        self.location, self.loading = location, True
        threading.Thread(target=self._fetch, args=(location,), daemon=True).start()

    def _fetch(self, location):
        try:
            query = urllib.parse.urlencode({"latitude": location[0], "longitude": location[1], "current": "temperature_2m,apparent_temperature,weather_code,is_day",
                                            "hourly": "temperature_2m,weather_code,precipitation_probability,is_day", "daily": "temperature_2m_max,temperature_2m_min,weather_code,precipitation_probability_max",
                                            "forecast_days": 7, "timezone": "auto"})
            with urllib.request.urlopen("https://api.open-meteo.com/v1/forecast?" + query, timeout=8) as response:
                data = json.load(response)
            self.value = parse_weather(data, location[2])
            self.next_update = time.monotonic() + 840
        except (OSError, ValueError, KeyError, TypeError):
            self.value = None
            self.next_update = time.monotonic() + 60
        finally:
            self.loading = False


def parse_weather(data, city):
    """Current conditions plus the next 24 hours and 7 days, trimmed to what the tablet's weather widgets draw."""
    current = data["current"]
    daily = data.get("daily") or {}
    hourly = data.get("hourly") or {}
    def column(block, name, i):
        values = block.get(name) or []
        return values[i] if i < len(values) else None
    times = hourly.get("time") or []
    start = next((i for i, stamp in enumerate(times) if stamp[:13] == str(current.get("time", ""))[:13]), 0)
    hours = [{"time": times[i][11:13], "temp": column(hourly, "temperature_2m", i), "code": column(hourly, "weather_code", i),
              "rain": column(hourly, "precipitation_probability", i), "day": column(hourly, "is_day", i)}
             for i in range(start, min(len(times), start + 24)) if column(hourly, "temperature_2m", i) is not None]
    days = [{"date": stamp, "high": column(daily, "temperature_2m_max", i), "low": column(daily, "temperature_2m_min", i),
             "code": column(daily, "weather_code", i), "rain": column(daily, "precipitation_probability_max", i)}
            for i, stamp in enumerate((daily.get("time") or [])[:7]) if column(daily, "temperature_2m_max", i) is not None]
    return {"city": city, "temperature": current["temperature_2m"], "code": current["weather_code"], "isDay": current.get("is_day"),
            "feelsLike": current.get("apparent_temperature"),
            "high": (daily.get("temperature_2m_max") or [None])[0],
            "low": (daily.get("temperature_2m_min") or [None])[0], "hourly": hours, "daily": days}


class Environment:
    """Fetch slow environmental data outside the USB loop and retain it by location."""
    def __init__(self):
        self.values, self.next_update, self.loading = {}, {}, set()

    def update(self, config, kind):
        weather = config.get("weather") or {}; lat, lon = weather.get("lat"), weather.get("lon")
        if type(lat) not in (int, float) or type(lon) not in (int, float) or not (-90 <= lat <= 90 and -180 <= lon <= 180): return None
        key = (kind, lat, lon, str(weather.get("city") or "")[:100])
        if key not in self.loading and time.monotonic() >= self.next_update.get(key, 0):
            self.loading.add(key); threading.Thread(target=self._fetch, args=(key,), daemon=True).start()
        return self.values.get(key)

    def _fetch(self, key):
        kind, lat, lon, city = key
        try:
            if kind == "sun":
                url = "https://api.open-meteo.com/v1/forecast?" + urllib.parse.urlencode({"latitude":lat, "longitude":lon, "daily":"sunrise,sunset,daylight_duration,uv_index_max", "timezone":"auto", "forecast_days":1})
            else:
                url = "https://air-quality-api.open-meteo.com/v1/air-quality?" + urllib.parse.urlencode({"latitude":lat, "longitude":lon, "current":"european_aqi,pm2_5,pm10,ozone,nitrogen_dioxide", "timezone":"auto"})
            with urllib.request.urlopen(url, timeout=8) as response: data = json.loads(response.read(65537))
            if kind == "sun":
                daily = data.get("daily") or {}
                def first(name):
                    values = daily.get(name) or []
                    return values[0] if values else None
                value = {"city":city, "sunrise":first("sunrise"), "sunset":first("sunset"), "daylight":first("daylight_duration"), "uv":first("uv_index_max")}
            else:
                current = data.get("current") or {}; value = {"city":city, **{k:current.get(k) for k in ("european_aqi", "pm2_5", "pm10", "ozone", "nitrogen_dioxide")}}
            self.values[key] = value; self.next_update[key] = time.monotonic() + (900 if kind == "sun" else 1800)
        except (OSError, ValueError, TypeError, AttributeError):
            self.values[key] = None; self.next_update[key] = time.monotonic() + 60
        finally:
            self.loading.discard(key)


def media_identity(media):
    return json.dumps([media.get("app", ""), media.get("title", ""), media.get("durMs", 0)], ensure_ascii=False, separators=(",", ":"))


def deck_media_identity(media):
    return json.dumps([media.get("id", ""), media.get("title", ""), media.get("duration", 0)], ensure_ascii=False, separators=(",", ":"))


def same_track(received, expected):
    try: return isinstance(received, str) and json.loads(received) == json.loads(expected)
    except (TypeError, ValueError): return False


class ProcessIcons:
    """Process icons for the tablet: each app's 32 px PNG is fetched once, off the USB loop, and sent once.

    The tablet keeps what it received on disk, so after the first time a name costs nothing on the link."""
    MAX_BYTES = 8192

    def __init__(self):
        self.cache, self.sent, self.loading = {}, set(), set()

    def update(self, groups):
        """New icons to send now (name -> base64 PNG) for the given process groups."""
        fresh = {}
        for group in groups[:30]:
            name = group.get("name")
            if not isinstance(name, str) or not re.fullmatch(r"[A-Za-z0-9._ -]{1,64}", name) or not group.get("hasIcon"):
                continue
            if name in self.cache:
                if name not in self.sent and self.cache[name]:
                    fresh[name] = self.cache[name]  # marked sent only once the tablet has received it (delivered)
            elif name not in self.loading:
                self.loading.add(name); threading.Thread(target=self._fetch, args=(name,), daemon=True).start()
        return fresh

    def delivered(self, icons):
        self.sent.update(icons or {})

    def resend(self):
        self.sent.clear()  # a new tablet session may have lost its cache

    def _fetch(self, name):
        try:
            with urllib.request.urlopen(AGENT + "/api/procs/icon?" + urllib.parse.urlencode({"name": name}), timeout=4) as response:
                raw = response.read(self.MAX_BYTES + 1)
            self.cache[name] = base64.b64encode(raw).decode("ascii") if 0 < len(raw) <= self.MAX_BYTES and raw[:8] == b"\x89PNG\r\n\x1a\n" else ""
        except (OSError, ValueError):
            self.cache[name] = ""  # no icon: the row keeps its text only
        finally:
            self.loading.discard(name)


class Artwork:
    def __init__(self):
        self.key, self.value, self.loading, self.retry_at = None, None, False, 0

    def update(self, media):
        key = (media_identity(media), media.get("artId")) if isinstance(media, dict) and media.get("artId") else None
        if key != self.key: self.key, self.value, self.retry_at = key, None, 0
        if key and not self.value and not self.loading and Image is not None and time.monotonic() >= self.retry_at:
            self.loading = True; threading.Thread(target=self._fetch, args=(key,), daemon=True).start()
        return self.value if key == self.key else None

    def _fetch(self, key):
        try:
            with urllib.request.urlopen(AGENT + "/api/art", timeout=4) as response: raw = response.read(4 * 1024 * 1024 + 1)
            if len(raw) > 4 * 1024 * 1024: raise ValueError("Capa grande")
            with Image.open(io.BytesIO(raw)) as image:
                if image.width * image.height > 16000000: raise ValueError("Dimensões de capa excessivas")
                image.thumbnail((160, 160)); image = image.convert("RGB"); out = io.BytesIO(); image.save(out, format="JPEG", quality=60)
            value = base64.b64encode(out.getvalue()).decode("ascii") if out.tell() <= 24576 else None
            if self.key == key: self.value = value
        except (OSError, ValueError, Image.DecompressionBombError):
            if self.key == key: self.value, self.retry_at = "", time.monotonic() + 30
        finally:
            self.loading = False


class SnapshotCollector:
    """Collect visible-page data independently of the USB input loop."""
    def __init__(self):
        self.weather, self.panel_data, self.environment, self.artwork, self.web, self.photos = Weather(), PanelData(), Environment(), Artwork(), WebCache(), PhotoShow()
        self.lock, self.wake = threading.Lock(), threading.Event()
        self.page = None
        self.stacks = {}
        self.snapshot = None
        self.generation = 0
        self.event_seq = None
        self.notifications = []
        self.notification_toasts = deque(maxlen=20)
        self.procs_until = 0  # a tap on a CPU/RAM widget asks for the process list for a while (monotonic deadline)
        self.icons = ProcessIcons()
        self.stopped = False
        self.thread = threading.Thread(target=self._run, daemon=True)

    def start(self): self.thread.start()

    def stop(self):
        self.stopped = True; self.wake.set(); self.thread.join(timeout=5)

    def set_page(self, page, stacks=None):
        if not isinstance(page, str) or not page or len(page) > 256:
            return
        with self.lock:
            selections = {k: v for k, v in (stacks or {}).items() if isinstance(k, str) and isinstance(v, str) and len(k) <= 256 and len(v) <= 256} if isinstance(stacks, dict) else {}
            if page == self.page and selections == self.stacks: return
            self.page, self.stacks = page, selections
        self.wake.set()

    def current(self):
        with self.lock:
            return self.snapshot, self.generation

    def pending_toast(self):
        with self.lock:
            while self.notification_toasts and self.notification_toasts[0][1] <= time.monotonic():
                self.notification_toasts.popleft()
            return self.notification_toasts[0] if self.notification_toasts else None

    def delivered_toast(self, item):
        with self.lock:
            if self.notification_toasts and self.notification_toasts[0] is item:
                self.notification_toasts.popleft()

    def clear_toasts(self):
        with self.lock: self.notification_toasts.clear()

    def collect(self, page, stacks=None):
        state = api("/api/state" + ("?ev=" + str(self.event_seq) if self.event_seq is not None else ""))
        seq = state.get("evSeq")
        if type(seq) is int:
            if self.event_seq is not None and seq < self.event_seq:
                self.event_seq = 0
            else:
                for event in state.get("events") or []:
                    if event.get("kind") == "notify" and isinstance(event.get("data"), dict):
                        item = event["data"]
                        note = {k: str(item.get(k) or "")[:300] for k in ("title", "text", "level")}
                        note["at"] = int(time.time() * 1000)  # the inbox shows how long ago each one came
                        self.notifications.insert(0, note)
                        message = " · ".join(x for x in (note["title"], note["text"]) if x)
                        if message:
                            with self.lock: self.notification_toasts.append((message[:300], time.monotonic() + 60))
                del self.notifications[20:]
                self.event_seq = seq
        response = api("/api/config")
        config = response["config"]
        layout = panel_layout(config, response.get("version"))
        active = active_layout(layout, page, stacks or {})
        all_data = not page or page == "__dashboard__"
        def wants(types): return all_data or has_widget(active, types, page)
        pushed = {}
        if wants({"push"}):
            keys = {str((w.get("options") or {}).get("key") or "my-value") for p in active.get("pages", [])
                    if p.get("enabled", True) and (all_data or p.get("id") == page)
                    for w in (p.get("widgets") or []) if w.get("type") == "push"}
        else:
            keys = set()
        for widget in visible_widgets(active, page, "mqtt"):
            keys.update(x.strip() for x in str((widget.get("options") or {}).get("keys") or "").split(",") if x.strip())
        for widget in visible_widgets(active, page, "onair"):
            key = (widget.get("options") or {}).get("key", "onair")
            if isinstance(key, str) and key: keys.add(key)
        for key in sorted(keys)[:16]:
                if re.fullmatch(r"[a-zA-Z0-9._-]{1,64}", key):
                    item = optional("/api/push/" + urllib.parse.quote(key, safe=""), None)
                    if isinstance(item, dict) and len(json.dumps(item, ensure_ascii=True)) <= 1024:
                        pushed[key] = item
        shortcuts = [{"id": s["id"], "label": s["label"], "icon": s.get("icon", "")[:128] if isinstance(s.get("icon", ""), str) else ""} for s in config.get("shortcuts", [])]
        controls = {}
        if wants({"volume", "audio-mixer", "app-volume", "device-volume", "microphone", "audio-inputs", "audio-outputs", "panic-mute", "mics-camera-off", "brightness", "power-plans", "media-remote", "media-seek"} | DECK_WIDGETS):
            raw = optional("/api/controls/state", {}); audio = raw.get("audio") or {}
            controls = {"audio": {"devices": [{k: item.get(k) for k in ("id", "name", "direction", "volume", "muted", "canControl")} for item in audio.get("devices", [])[:20]],
                                  "sessions": [{k: item.get(k) for k in ("id", "name", "volume", "muted")} for item in audio.get("sessions", [])[:20]]},
                        "actions": [{k: item.get(k) for k in ("id", "name", "kind", "state", "available")} for item in raw.get("actions", [])[:100]],
                        "shortcuts": [{k: item.get(k) for k in ("id", "name", "kind", "state", "available")} for item in raw.get("shortcuts", [])[:100]],
                        "profiles": [{k: item.get(k) for k in ("id", "name", "kind", "state", "available")} for item in raw.get("profiles", [])[:40]],
                        "micsToUnmute": raw.get("micsToUnmute", 0), "media": [{k: item.get(k) for k in ("id", "name", "title", "playing", "position", "duration", "canSeek")} for item in raw.get("media", [])[:20]],
                        "monitors": [{k: item.get(k) for k in ("id", "name", "brightness")} for item in raw.get("monitors", [])[:20]],
                        "powerPlans": [{k: item.get(k) for k in ("id", "name", "state", "available")} for item in raw.get("powerPlans", [])[:20]]}
        raw_procs = optional("/api/procs?top=30", {}) if wants({"processes", "topprocs"}) or time.monotonic() < self.procs_until else {}  # stat/chart/meters ask for it on a tap
        processes = raw_procs.get("groups", [])[:30]
        procs_summary = {"total": raw_procs.get("total"), "apps": raw_procs.get("groupCount")} if raw_procs else None
        if wants({"docker"}):
            raw = optional("/api/docker", {}); snap = raw.get("snapshot") or {}
            controls["docker"] = {"control": bool(raw.get("control")), "snapshot": {
                "available": bool(snap.get("available")), "error": str(snap.get("error") or "")[:200],
                "containers": [{k: c.get(k) for k in ("id", "name", "image", "state", "status", "health", "cpu", "mem", "project")} for c in (snap.get("containers") or [])[:40]]}}
        ha_ids = list(dict.fromkeys(entity for w in visible_widgets(active, page, "ha") for entity, _ in ha_items(w.get("options") or {}) if isinstance(entity, str) and "." in entity and len(entity) <= 200))[:40]
        ha = optional("/api/ha/states?" + urllib.parse.urlencode({"ids": ",".join(ha_ids)}), {}) if ha_ids else {}
        mqtt = optional("/api/mqtt/status", {}) if wants({"mqtt"}) else {}
        raw_calendar = optional("/api/calendar", {}) if wants({"calendar", "agenda", "nextup"}) else {}
        calendar = {"events": calendar_events(raw_calendar), "updated": raw_calendar.get("updated"), "errors": len(raw_calendar.get("errors") or [])} if raw_calendar else {}
        vikunja = vikunja_tasks(self.panel_data.get("vikunja", "/api/vikunja", 10)) if wants({"vikunja"}) else {}
        glucose = glucose_snapshot(self.panel_data.get("glucose", "/api/glucose", 60)) if wants({"glucose"}) else {}
        if vikunja: controls["vikunja"] = {"canDone": vikunja["canDone"], "ids": [t["id"] for t in vikunja["tasks"]]}
        web = {}
        if wants({"hackernews"}): web["hn"] = self.web.get("hn", 900, hn_load)
        for widget in visible_widgets(active, page, "exchange"):
            base, symbols, key = fx_spec(widget.get("options") or {})
            if key not in web: web[key] = self.web.get(key, 3600, lambda base=base, symbols=symbols: fx_load(base, symbols))
        for widget in visible_widgets(active, page, "crypto"):
            currency, coins, key = cg_spec(widget.get("options") or {})
            if key not in web: web[key] = self.web.get(key, 300, lambda currency=currency, coins=coins: cg_load(currency, coins))
        stocks = stocks_view(self.panel_data.get("stocks", "/api/stocks", 30)) if wants({"stocks"}) else {}
        feeds = feeds_view(self.panel_data.get("feeds", "/api/feeds", 60)) if wants({"feeds"}) else {}
        if feeds: controls["feeds"] = {"canOpen": feeds["canOpen"], "ids": [i["id"] for i in feeds["items"] if i["openable"]]}
        commands = {}
        for p in active.get("pages", []):
            if p.get("enabled", True) and (all_data or p.get("id") == page):
                for w in p.get("widgets") or []:
                    if w.get("type") == "command" and isinstance(w.get("id"), str) and isinstance(p.get("id"), str) and len(commands) < 12:
                        ident = p["id"] + "/" + w["id"]
                        commands[ident] = command_view(self.panel_data.get("cmd:" + ident, "/api/widget/" + urllib.parse.quote(p["id"], safe="") + "/" + urllib.parse.quote(w["id"], safe=""), 5))
        rules = rules_view(config, state) if wants({"rules"}) else {}
        charge = charge_view(config) if wants({"chargecare"}) else {}
        llamaswap = llamaswap_view(optional("/api/llamaswap", {})) if wants({"llama-swap"}) else {}
        lyric_widgets = lyrics_widgets(active, page, all_data)
        lyrics = lyrics_data(self.web, lyric_widgets, (optional("/api/media", {}) or {}).get("media")) if lyric_widgets else {}
        spectrum = None
        if wants({"spectrum"}):
            feed = getattr(self, "spectrum_feed", None) or SpectrumFeed(self); self.spectrum_feed = feed
            feed.want(); spectrum = feed.value
        discord = discord_view(self.panel_data.get("discord", "/api/discord", 1), discord_ops(active)) if wants({"discord", "discord-bar"}) else {}
        if discord: controls["discord"] = {"channels": [c["id"] for c in discord["channels"]]}
        steam = steam_view(self.panel_data.get("steam", "/api/steam", 15)) if wants({"steam", "steam-activity"}) else {}
        steam_library = steam_library_view(self.panel_data.get("steam-library", "/api/steam/library", 5)) if wants({"steam-library"}) else {}
        if steam_library: controls["steamlib"] = {"ids": [g["id"] for g in steam_library["games"]]}
        guba = {}
        for widget in visible_widgets(active, page, "guba"):
            code = guba_spec(widget.get("options"))
            if code and code not in guba and len(guba) < 4:
                value = self.web.get("guba:" + code, 300, lambda code=code: guba_load(code))
                # failed: a first load was tried and gave nothing, so the widget says offline instead of loading
                guba[code] = value if value is not None else {"posts": [], "updated": 0, "stale": False, "failed": self.web.entries["guba:" + code]["next"] > 0}
        images = {}
        for widget in visible_widgets(active, page, "image")[:4]:
            options = widget.get("options") or {}; url = str(options.get("url") or "")
            minutes = options.get("minutes") if type(options.get("minutes")) in (int, float) and options.get("minutes") > 0 else 0
            if url not in images: images[url] = self.web.get("img:" + url, max(60, minutes * 60) if minutes else 6 * 3600, lambda url=url, minutes=minutes: image_load(url, minutes))
        photos = {}
        for p in active.get("pages", []):
            if p.get("enabled", True) and (all_data or p.get("id") == page):
                for w in p.get("widgets") or []:
                    if w.get("type") == "photos" and isinstance(w.get("id"), str) and isinstance(p.get("id"), str) and len(photos) < 4:
                        photos[p["id"] + "/" + w["id"]] = self.photos.get(p["id"] + "/" + w["id"], w.get("options") or {})
        consoles = {}
        for p in active.get("pages", []):
            if p.get("enabled", True) and (all_data or p.get("id") == page):
                for w in p.get("widgets") or []:
                    if w.get("type") == "app-console" and isinstance(w.get("id"), str) and isinstance(p.get("id"), str) and len(consoles) < 3:
                        ident = p["id"] + "/" + w["id"]
                        consoles[ident] = console_view(self.panel_data.get("console:" + ident, "/api/console?widget=" + urllib.parse.quote(ident, safe=""), 1))
        if consoles: controls["console"] = {k: v["profile"]["id"] for k, v in consoles.items() if v["profile"]}
        raw_obs = optional("/api/controls/obs", {}) if wants({"obs", "obs-recording", "obs-scenes"}) else {}
        obs = obs_view(raw_obs, optional("/api/obs", {}) if wants({"obs"}) else {})
        quotas = {}
        if wants({"quotas", "codexbar", "quotaring", "html"}):
            raw = self.panel_data.get("quotas", "/api/quotas", 30)
            quotas = {"providers": [quota_provider(p) for p in (raw.get("providers") or [])[:20] if isinstance(p, dict)], "overview": quota_overview(raw.get("overview"))}
        work = {}
        if wants({"sessions", "github", "html"}):
            raw = self.panel_data.get("work", "/api/work", 5); github = raw.get("github") or {}
            work = {"sessions": [{k: (s.get(k)[:160] if isinstance(s.get(k), str) else s.get(k) if type(s.get(k)) in (int, float, bool) else None) for k in ("id", "tool", "name", "project", "status", "model", "effort", "title", "since", "recent")} for s in (raw.get("sessions") or [])[:20]],
                    "github": {"user": github.get("user") if isinstance(github.get("user"), str) else None, "notifications": github.get("notifications"), "reviews": len(github.get("reviewRequests") or []), "pullRequests": len(github.get("myPrs") or []), "error": github.get("error"),
                               "reviewRequests": github_prs(github.get("reviewRequests")), "myPrs": github_prs(github.get("myPrs"))}}
        if wants({"clock", "weather", "forecast", "html"}): self.weather.update(config)
        html_push = {}
        if wants({"html"}):
            raw_push = self.panel_data.get("html-push", "/api/push", 2)
            items = raw_push.get("items", {}) if isinstance(raw_push, dict) else {}
            if isinstance(items, dict):
                for key, item in list(items.items())[:32]:
                    if isinstance(key, str) and len(json.dumps(item, ensure_ascii=True)) <= 2048:
                        html_push[key] = item
        media = optional("/api/media", {}).get("media") if wants({"media"}) else state.get("media")
        art = self.artwork.update(media) if wants({"media"}) else None
        batteries = self.panel_data.get("batteries", "/api/batteries", 20).get("devices", [])[:40] if wants({"batteries"}) else []
        sun = self.environment.update(config, "sun") if wants({"sun"}) else None
        air = self.environment.update(config, "air") if wants({"air"}) else None
        payload = {"pc": state.get("pc"), "ping": state.get("ping"), "host": state.get("host"), "update": state.get("update"), "media": media, "mediaArt": art, "shortcuts": shortcuts,
                   "controls": controls, "audio": {k: (state.get("audio") or {}).get(k) for k in ("volume", "muted", "canControl")} if wants({"media", "volume"}) else None, "processes": processes, "procsSummary": procs_summary, "procIcons": self.icons.update(processes) if processes else {}, "calendar": calendar, "vikunja": vikunja, "glucose": glucose, "llamaswap": llamaswap, "lyrics": lyrics, "spectrum": spectrum, "discord": discord, "steam": steam, "steamLibrary": steam_library, "guba": guba, "images": images, "photos": photos, "consoles": consoles, "commands": commands, "rules": rules, "charge": charge, "web": web, "stocks": stocks, "feeds": feeds, "obs": obs, "weather": self.weather.value,
                   "layout": layout, "quotas": quotas, "work": work, "pushed": pushed, "notifications": self.notifications[:], "batteries": batteries, "sun": sun, "air": air,
                   "htmlPush": html_push, "ha": ha, "mqtt": mqtt, "privacy": state.get("privacy") if wants({"meeting-status", "onair"}) else None,
                   "meetingObs": state.get("obs") if wants({"meeting-status", "onair"}) else None,
                   "epochMs": int(time.time() * 1000), "utcOffsetMs": int(datetime.datetime.now().astimezone().utcoffset().total_seconds() * 1000),
                   "timezoneOffsets": timezone_offsets(active, page, datetime.datetime.now(datetime.timezone.utc)),
                   "agentOffline": False, "clock": datetime.datetime.now().strftime("%H:%M  •  %d/%m/%Y")}
        payload = apply_fixture(payload); controls = payload["controls"]; obs = payload["obs"]
        return {"payload": payload, "shortcuts": shortcuts, "controls": controls, "processes": processes, "obs": obs, "layout": active, "media": media}

    def _run(self):
        while not self.stopped:
            with self.lock: page, stacks = self.page, dict(self.stacks)
            try:
                snapshot = self.collect(page, stacks)
                with self.lock:
                    self.snapshot = snapshot; self.generation += 1
            except (OSError, ValueError, KeyError, TypeError, AttributeError):
                with self.lock:
                    if self.snapshot and not self.snapshot["payload"].get("agentOffline"):
                        self.snapshot = dict(self.snapshot)
                        self.snapshot["payload"] = dict(self.snapshot["payload"], pc=None, agentOffline=True)
                        self.generation += 1
            self.wake.wait(2); self.wake.clear()


def exchange(key, payload, with_state=False):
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
            response = json.loads(data)
            if not isinstance(response, dict):
                raise ValueError("Resposta inválida do tablet")
            return response if with_state else response.get("command", "")


class DeviceSession:
    """Reuse authenticated USB connections when the tablet supports protocol 2."""
    def __init__(self, key):
        self.key = key
        self.socket = None
        self.stream = None

    def close(self):
        try:
            if self.stream is not None: self.stream.close()
        except OSError:
            pass
        try:
            if self.socket is not None: self.socket.close()
        except OSError:
            pass
        self.stream = self.socket = None

    def exchange(self, payload):
        try:
            if self.socket is None:
                self.socket = socket.create_connection(("127.0.0.1", PORT), timeout=5)
                self.socket.settimeout(7)
                self.stream = self.socket.makefile("rwb")
            nonce = self.stream.readline(100).decode("ascii").strip()
            if not re.fullmatch(r"[0-9a-f]{32}", nonce):
                raise ValueError("Desafio inválido")
            data = json.dumps(payload, ensure_ascii=True, separators=(",", ":"))
            request = {"data": data, "mac": signature(self.key, "host", nonce, data)}
            self.stream.write((json.dumps(request, ensure_ascii=True) + "\n").encode("ascii")); self.stream.flush()
            reply = json.loads(self.stream.readline(65537))
            data = reply["data"]
            if not hmac.compare_digest(signature(self.key, "tablet", nonce, data), reply["mac"]):
                raise ValueError("Autenticação do tablet falhou")
            response = json.loads(data)
            if not isinstance(response, dict):
                raise ValueError("Resposta inválida do tablet")
            if response.get("protocol") != 2:
                self.close()
            return response
        except (OSError, ValueError, KeyError, TypeError):
            self.close()
            raise


def main():
    code = getpass.getpass("Código exibido no tablet: ").strip().lower()
    if not re.fullmatch(r"[0-9a-f]{32}", code):
        sys.exit("Código inválido")
    key = bytes.fromhex(code)
    subprocess.run(["adb", "forward", "tcp:%d" % PORT, "tcp:%d" % PORT], check=True, stdout=subprocess.DEVNULL)
    print("Conectando ao tablet e ao agente PhoneBox. Ctrl+C encerra.")
    collector = SnapshotCollector()
    collector.start()
    original = OriginalPanel(AGENT)
    session = DeviceSession(key)
    viewing_original = False
    next_original_retry = 0
    last_contact = time.monotonic()
    snapshot = None
    known_revision = None
    protocol = 1
    delivered_generation = -1
    delivered_snapshot = None
    tablet_instance = None
    shortcuts, controls, processes, obs, layout = [], {}, [], {}, {}
    result = None
    try:
        while True:
            try:
                collected, generation = collector.current()
                if collected is None:
                    time.sleep(.25); continue
                snapshot = collected["payload"]
                shortcuts, controls, processes, obs, layout = (collected[k] for k in ("shortcuts", "controls", "processes", "obs", "layout"))
                needs_layout = bool(snapshot) and known_revision != (snapshot.get("layout") or {}).get("revision")
                payload = ({"originalFrame": original.frame, "originalError": original.error} if viewing_original else
                           dict(snapshot or {}) if protocol != 2 else
                           native_delta(snapshot or {}, delivered_snapshot, known_revision) if generation != delivered_generation or needs_layout else {})
                if not viewing_original and known_revision and (payload.get("layout") or {}).get("revision") == known_revision:
                    payload.pop("layout", None)
                toast = collector.pending_toast() if not viewing_original and result is None else None
                payload["result"] = toast[0] if toast else result
                response = session.exchange(payload)
                if toast: collector.delivered_toast(toast)
                if viewing_original: collector.clear_toasts()  # the original panel shows these events itself
                collector.icons.delivered(payload.get("procIcons"))
                collector.set_page(response.get("page"), response.get("stacks"))
                if not viewing_original and (generation != delivered_generation or needs_layout):
                    delivered_snapshot = snapshot
                    delivered_generation = generation
                last_contact = time.monotonic()
                command = response.get("command", "")
                known_revision = response.get("layoutRevision")
                protocol = response.get("protocol", 1)
                instance = response.get("instanceId")
                if instance and instance != tablet_instance:
                    tablet_instance = instance; delivered_snapshot = None; delivered_generation = -1; collector.icons.resend()
                result = None
                wants_original = response.get("viewer") == "original"
                if wants_original != viewing_original:
                    viewing_original = wants_original
                    if viewing_original: original.set_locale(response.get("locale")); original.start()
                    else: original.stop()
                if viewing_original:
                    if not original.error:
                        original.start()
                    elif time.monotonic() >= next_original_retry:
                        original.start(); next_original_retry = time.monotonic() + 10
                    original.resize(response.get("width"), response.get("height"))
                if command:
                    try:
                        action = json.loads(command[7:]) if isinstance(command, str) and command.startswith("action:") else {}
                        if isinstance(action, dict) and action.get("kind") == "procs":
                            collector.procs_until = time.monotonic() + 30
                            result = None
                        elif isinstance(action, dict) and action.get("kind") == "inbox-clear":
                            collector.notifications.clear()  # the history lives only in the bridge, like the original's session list
                            result = "Notificações limpas"
                        elif isinstance(action, dict) and action.get("kind") == "screen":
                            if not viewing_original: raise ValueError("Painel original não está aberto")
                            original.input(action)
                        else:
                            execute(command, shortcuts, controls, processes, obs, layout, online=not snapshot.get("agentOffline"), media=collected.get("media"))
                            result = None if isinstance(action, dict) and action.get("kind") == "trackpad" else "Comando enviado"
                    except (OSError, ValueError, KeyError, TypeError) as exc:
                        result = "Falha: " + str(exc)
            except (OSError, ValueError, KeyError, json.JSONDecodeError) as exc:
                print("Aguardando conexão:", exc, flush=True)
                if viewing_original and time.monotonic() - last_contact > 15:
                    original.stop(); viewing_original = False
                # ADB can discard the forwarding rule after a USB disconnect.
                subprocess.run(["adb", "forward", "tcp:%d" % PORT, "tcp:%d" % PORT],
                               check=False, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            trackpad_page = not viewing_original and protocol == 2 and has_widget(layout, {"trackpad", "spectrum"}, collector.page)
            time.sleep(.05 if trackpad_page else .25 if viewing_original or protocol == 2 else 2)
    finally:
        collector.stop()
        session.close()
        original.stop()
        subprocess.run(["adb", "forward", "--remove", "tcp:%d" % PORT], check=False, stdout=subprocess.DEVNULL)


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        pass
