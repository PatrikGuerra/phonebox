import unittest
import json
import socket
import threading
import datetime
import io
from pathlib import Path
from unittest.mock import patch
import bridge


class BridgeTest(unittest.TestCase):
    def test_page_palettes_are_independent_and_change_layout_revision(self):
        original = {'pages':[{'id':'a', 'widgets':[], 'palette':{'background':'#123456'}},
                             {'id':'b', 'widgets':[], 'palette':{'background':'#ABCDEF'}}]}
        layout = bridge.panel_layout(original, '1')
        self.assertEqual(layout['pages'][0]['palette']['background'], '#123456')
        self.assertEqual(layout['pages'][1]['palette']['background'], '#ABCDEF')
        changed = json.loads(json.dumps(original)); changed['pages'][0]['palette']['background'] = '#654321'
        self.assertNotEqual(layout['revision'], bridge.panel_layout(changed, '1')['revision'])
        self.assertEqual(layout['pages'][1]['palette'], changed['pages'][1]['palette'])

    def test_lucide_maps_reference_valid_offline_font_glyphs(self):
        root = Path(__file__).parent / 'app' / 'src' / 'main' / 'assets' / 'lucide'
        names = json.loads((root / 'codepoints.json').read_text(encoding='utf-8'))
        emoji = json.loads((root / 'emoji.json').read_text(encoding='utf-8'))
        self.assertGreaterEqual(len(names), 2000)
        self.assertEqual(emoji['🎵'], 'music')
        self.assertEqual(emoji['⚠'], 'triangle-alert')
        self.assertTrue(all(name in names for name in emoji.values()))
        self.assertTrue(all(0xe000 <= value <= 0xf8ff for value in names.values()))
        self.assertGreater((root / 'lucide.ttf').stat().st_size, 1000)
        self.assertIn('ISC License', (root / 'LICENSE.txt').read_text(encoding='utf-8'))

    def test_shortcut_icons_are_forwarded_and_bounded(self):
        config = {'pages':[{'id':'home','widgets':[]}], 'shortcuts':[
            {'id':'emoji', 'label':'Música', 'icon':'🎵'},
            {'id':'name', 'label':'Casa', 'icon':'lucide:house'},
            {'id':'invalid', 'label':'Inválido', 'icon':{}},
            {'id':'long', 'label':'Longo', 'icon':'a'*200}]}
        def fake(path, post=False):
            if path.startswith('/api/state'): return {'pc':{}}
            if path == '/api/config': return {'config':config}
            return {}
        with patch('bridge.api', side_effect=fake):
            result = bridge.SnapshotCollector().collect('home')['payload']['shortcuts']
        self.assertEqual([s['icon'] for s in result], ['🎵', 'lucide:house', '', 'a'*128])

    def test_html_value_shortcut_requires_configured_id_and_finite_number(self):
        def cmd(ident, value): return 'action:' + json.dumps({'kind':'html-run', 'id':ident, 'value':value})
        with patch('bridge.api', return_value={}) as api:
            bridge.execute(cmd('safe', 1.25), [{'id':'safe'}], {}, [])
            api.assert_called_once_with('/api/run/safe?value=1.25', post=True)
            for ident, value in [('other', 1), ('safe', True), ('safe', float('nan')), ('safe', '1')]:
                with self.assertRaises(ValueError): bridge.execute(cmd(ident, value), [{'id':'safe'}], {}, [])

    def test_html_data_is_only_collected_for_visible_widget_and_is_bounded(self):
        config = {'pages':[{'id':'home','widgets':[{'type':'stat'}]}, {'id':'custom','widgets':[{'type':'html'}]}]}
        calls = []
        def fake(path, post=False):
            calls.append(path)
            if path.startswith('/api/state'): return {'pc':{'cpu':42}}
            if path == '/api/config': return {'config':config}
            if path == '/api/push': return {'items':{'small':{'data':42}, 'large':{'data':'x'*3000}}}
            return {}
        with patch('bridge.api', side_effect=fake):
            collector = bridge.SnapshotCollector(); collector.collect('home')
            self.assertNotIn('/api/push', calls)
            data = collector.collect('custom')['payload']
            self.assertEqual(data['htmlPush'], {'small':{'data':42}})
            self.assertIn('/api/quotas', calls); self.assertIn('/api/work', calls)

    def test_media_seek_rejects_stale_track_and_invalid_position(self):
        media = {"app":"player", "title":"Música / Olá", "durMs":120000, "canSeek":True}
        track = bridge.media_identity(media)
        def command(value, identity): return 'action:' + json.dumps({"kind":"media", "op":"seek", "value":value, "track":identity}, ensure_ascii=False)
        def fake(path, post=False): return {"media":media} if path == "/api/media" else {"ok":True}
        with patch("bridge.api", side_effect=fake) as api:
            bridge.execute(command(30000, track), [], {}, [], media=media)
            api.assert_any_call("/api/media/seek?ms=30000", post=True)
            with self.assertRaises(ValueError): bridge.execute(command(30000, 'old'), [], {}, [], media=media)
            with self.assertRaises(ValueError): bridge.execute(command(120001, track), [], {}, [], media=media)
            with self.assertRaises(ValueError): bridge.execute(command(10, track), [], {}, [], media=dict(media, canSeek=False))
            bridge.execute(command(30000, json.dumps(json.loads(track), ensure_ascii=True).replace('/', '\\/')), [], {}, [], media=media)
        with patch("bridge.api", return_value={"media":dict(media, title="Outra")}):
            with self.assertRaises(ValueError): bridge.execute(command(30000, track), [], {}, [], media=media)

    def test_deck_media_seek_requires_matching_player_and_track(self):
        player = {"id":"p", "title":"song", "duration":10000, "canSeek":True}; controls = {"media":[player]}
        cmd = 'action:' + json.dumps({"kind":"deck-media", "id":"p", "op":"seek", "value":5000, "track":bridge.deck_media_identity(player)})
        def fake(path, post=False): return {"media":[player]} if path == "/api/controls/state" else {"ok":True}
        with patch("bridge.api", side_effect=fake) as api:
            bridge.execute(cmd, [], controls, [])
            self.assertIn("/api/controls/command/media?id=p&op=seek&value=5000", api.call_args.args[0])
            controls["media"] = [dict(player, title="other")]
            with self.assertRaises(ValueError): bridge.execute(cmd, [], controls, [])
        with patch("bridge.api", return_value={"media":[dict(player, title="other")]}):
            with self.assertRaises(ValueError): bridge.execute(cmd, [], {"media":[player]}, [])

    @unittest.skipIf(bridge.Image is None, "Pillow unavailable")
    def test_artwork_is_bounded_and_stale_fetch_is_ignored(self):
        img = bridge.Image.new("RGB", (500, 400), "red"); encoded = io.BytesIO(); img.save(encoded, format="PNG")
        art = bridge.Artwork(); key = ('track', 1); art.key = key
        with patch("bridge.urllib.request.urlopen", return_value=io.BytesIO(encoded.getvalue())):
            art._fetch(key)
        raw = bridge.base64.b64decode(art.value)
        self.assertLessEqual(len(raw), 24576)
        with bridge.Image.open(io.BytesIO(raw)) as resized: self.assertLessEqual(max(resized.size), 160)
        art.key = ('new', 2); old_value = art.value
        with patch("bridge.urllib.request.urlopen", return_value=io.BytesIO(encoded.getvalue())): art._fetch(key)
        self.assertEqual(art.value, old_value)

    def test_environment_respects_location_and_loads_solar_and_air_data(self):
        env = bridge.Environment(); key = ("sun", -23.5, -46.6, "São Paulo")
        solar = {"daily":{"sunrise":["2026-01-01T05:30"], "sunset":["2026-01-01T19:00"], "daylight_duration":[48600], "uv_index_max":[8]}}
        with patch("bridge.urllib.request.urlopen", return_value=io.BytesIO(json.dumps(solar).encode())):
            env._fetch(key)
        self.assertEqual(env.values[key]["sunrise"], "2026-01-01T05:30")
        self.assertIsNone(env.update({"weather":{"lat":91,"lon":0}}, "sun"))
        airkey = ("air", -23.5, -46.6, "São Paulo")
        with patch("bridge.urllib.request.urlopen", return_value=io.BytesIO(b'{"current":{"european_aqi":25,"pm2_5":3}}')):
            env._fetch(airkey)
        self.assertEqual(env.values[airkey]["european_aqi"], 25)
        with patch("bridge.urllib.request.urlopen", side_effect=OSError("offline")):
            env._fetch(airkey)
        self.assertIsNone(env.values[airkey])

    def test_batteries_only_requested_for_visible_page(self):
        config = {"pages":[{"id":"home", "widgets":[{"type":"stat"}]}, {"id":"battery", "widgets":[{"type":"batteries"}]}]}; calls = []
        def fake(path, post=False):
            calls.append(path)
            if path.startswith("/api/state"): return {"pc":{}}
            if path == "/api/config": return {"config":config}
            if path == "/api/batteries": return {"devices":[{"name":"Mouse", "level":50}]}
            return {}
        with patch("bridge.api", side_effect=fake):
            c = bridge.SnapshotCollector(); c.collect("home"); self.assertNotIn("/api/batteries", calls)
            result = c.collect("battery"); self.assertEqual(result["payload"]["batteries"][0]["level"], 50)

    def test_obs_view_is_typed_and_bounded(self):
        full = {"enabled":True, "control":True, "snapshot":{"streaming":True, "recording":"yes", "streamMs":5000, "recordMs":True, "scene":"S"*500, "micMuted":False, "scenes":["A", 3, "B"]}}
        view = bridge.obs_view({"connected":True}, full)
        self.assertEqual((view["connected"], view["enabled"], view["control"], view["streaming"], view["recording"]), (True, True, True, True, False))
        self.assertEqual((view["streamMs"], view["recordMs"], len(view["scene"]), view["micMuted"], view["scenes"]), (5000, 0, 256, False, ["A", "B"]))
        off = bridge.obs_view({}, {})
        self.assertEqual((off["enabled"], off["connected"], off["scene"], off["micMuted"]), (False, False, None, None))

    def test_fixture_overlays_payload_only_when_env_is_set(self):
        import os, tempfile
        with tempfile.NamedTemporaryFile("w", suffix=".json", delete=False, encoding="utf-8") as f:
            json.dump({"controls":{"docker":{"control":True}}, "mqtt":{"state":"ok"}}, f)
        try:
            payload = {"controls":{"audio":{}}, "mqtt":{"state":"off"}}
            self.assertEqual(bridge.apply_fixture(dict(payload))["mqtt"]["state"], "off")
            with patch.dict(os.environ, {"PHONEBOX_FIXTURE":f.name}):
                out = bridge.apply_fixture(dict(payload))
            self.assertEqual((out["mqtt"]["state"], sorted(out["controls"])), ("ok", ["audio", "docker"]))
        finally:
            os.unlink(f.name)

    def test_stack_exposes_only_selected_enabled_child(self):
        layout = {"pages":[{"id":"home", "widgets":[{"id":"s", "type":"stack", "options":{"widgets":[{"id":"cpu", "type":"stat"}, {"id":"cal", "type":"calendar"}, {"id":"hidden", "type":"docker", "enabled":False}, {"id":"nested", "type":"stack"}]}}]}]}
        shown = bridge.active_layout(layout, "home", {"s":"cal"})
        self.assertTrue(bridge.has_widget(shown, {"calendar"}, "home"))
        self.assertFalse(bridge.has_widget(shown, {"stat", "docker", "stack"}, "home"))
        self.assertEqual(shown["pages"][0]["widgets"][0]["id"], "s:cal")
        fallback = bridge.active_layout(layout, "home", {"s":"hidden"})
        self.assertTrue(bridge.has_widget(fallback, {"stat"}, "home"))

    def test_stack_collection_fetches_only_active_child(self):
        config = {"pages":[{"id":"home", "widgets":[{"id":"s", "type":"stack", "options":{"widgets":[{"id":"a", "type":"stat"}, {"id":"b", "type":"calendar"}]}}]}]}
        calls = []
        def fake(path, post=False):
            calls.append(path)
            if path.startswith("/api/state"): return {"pc":{}}
            if path == "/api/config": return {"config":config}
            return {"events":[]}
        c = bridge.SnapshotCollector()
        with patch("bridge.api", side_effect=fake):
            c.collect("home", {"s":"a"}); self.assertNotIn("/api/calendar", calls)
            c.collect("home", {"s":"b"}); self.assertIn("/api/calendar", calls)

    def test_stack_child_mqtt_uses_composite_widget_identity(self):
        layout = {"pages":[{"id":"home", "widgets":[{"id":"s", "type":"stack", "options":{"widgets":[{"id":"mqtt-card", "type":"mqtt", "options":{"control":True, "actions":"light"}}]}}]}], "mqttActions":[{"id":"light", "kind":"button"}]}
        active = bridge.active_layout(layout, "home", {"s":"mqtt-card"})
        command = 'action:' + json.dumps({"kind":"mqtt", "page":"home", "widget":"s:mqtt-card", "id":"light"})
        with patch("bridge.api", return_value={"ok":True}) as api:
            bridge.execute(command, [], {}, [], layout=active)
            api.assert_called_once_with("/api/mqtt/action/light?widget=home%2Fs%3Amqtt-card", post=True)

    def test_onair_collects_privacy_and_only_its_visible_push_key(self):
        config = {"pages":[{"id":"home", "widgets":[{"type":"onair", "options":{"key":"meeting"}}]}, {"id":"other", "widgets":[{"type":"onair", "options":{"key":"private"}}]}]}
        calls = []
        def fake(path, post=False):
            calls.append(path)
            if path.startswith("/api/state"): return {"pc":{}, "privacy":{"mic":True}, "obs":{"recording":True}}
            if path == "/api/config": return {"config":config}
            if path == "/api/push/meeting": return {"data":True}
            return {}
        with patch("bridge.api", side_effect=fake):
            result = bridge.SnapshotCollector().collect("home")["payload"]
        self.assertTrue(result["privacy"]["mic"])
        self.assertTrue(result["meetingObs"]["recording"])
        self.assertTrue(result["pushed"]["meeting"]["data"])
        self.assertNotIn("/api/push/private", calls)

    def test_timezone_offsets_use_pc_database_for_visible_page_and_dst(self):
        layout = {"pages":[{"id":"home", "widgets":[{"type":"worldclock", "options":{"zones":["São Paulo=America/Sao_Paulo", "NY=America/New_York", "Invalid=Not/A_Zone"]}}, {"type":"analog", "options":{"zone":"Asia/Tokyo"}}, {"type":"analog", "options":{"zone":[]}}]}, {"id":"other", "widgets":[{"type":"analog", "options":{"zone":"Europe/London"}}]}]}
        winter = bridge.timezone_offsets(layout, "home", datetime.datetime(2026, 1, 1, tzinfo=datetime.timezone.utc))
        summer = bridge.timezone_offsets(layout, "home", datetime.datetime(2026, 7, 1, tzinfo=datetime.timezone.utc))
        self.assertEqual(winter["America/Sao_Paulo"], -3 * 3600000)
        self.assertEqual(winter["Asia/Tokyo"], 9 * 3600000)
        self.assertEqual(winter["America/New_York"], -5 * 3600000)
        self.assertEqual(summer["America/New_York"], -4 * 3600000)
        self.assertNotIn("Europe/London", winter)
        self.assertNotIn("Not/A_Zone", winter)

    def test_trackpad_requires_opt_in_and_limits_movement(self):
        layout = {"pages":[{"id":"home", "widgets":[{"type":"trackpad", "options":{"control":True}}]}]}
        with patch("bridge.trackpad_api") as send:
            bridge.execute('action:{"kind":"trackpad","op":"move","dx":10,"dy":-4}', [], {}, [], layout=layout)
            send.assert_called_once_with({"type":"move", "dx":10, "dy":-4, "delta":0})
            with self.assertRaises(ValueError): bridge.execute('action:{"kind":"trackpad","op":"move","dx":501}', [], {}, [], layout=layout)
            with self.assertRaises(ValueError): bridge.execute('action:{"kind":"trackpad","op":"mousedown"}', [], {}, [], layout=layout)
            with self.assertRaises(ValueError): bridge.execute('action:{"kind":"trackpad","op":"click"}', [], {}, [], layout={"pages":[]})

    def test_mqtt_and_ha_actions_respect_widget_permissions(self):
        layout = {"pages":[{"id":"home", "widgets":[
            {"id":"m", "type":"mqtt", "options":{"control":True, "actions":"lamp"}},
            {"id":"h", "type":"ha", "options":{"items":[{"id":"light.office", "control":True}, {"id":"lock.door", "control":False}]}}]}],
            "mqttActions":[{"id":"lamp", "kind":"button"}]}
        with patch("bridge.api", return_value={"ok":True}) as api:
            bridge.execute('action:{"kind":"mqtt","id":"lamp","page":"home","widget":"m"}', [], {}, [], layout=layout)
            self.assertEqual(api.call_args.args[0], "/api/mqtt/action/lamp?widget=home%2Fm")
            with self.assertRaises(ValueError): bridge.execute('action:{"kind":"mqtt","id":"lamp","page":"home","widget":"other"}', [], {}, [], layout=layout)
            bridge.execute('action:{"kind":"ha","id":"light.office"}', [], {}, [], layout=layout)
            self.assertEqual(api.call_args.args[0], "/api/ha/toggle/light.office")
            with self.assertRaises(ValueError): bridge.execute('action:{"kind":"ha","id":"lock.door"}', [], {}, [], layout=layout)

    def test_system_controls_validate_monitor_and_plan(self):
        controls = {"monitors":[{"id":"screen", "brightness":50}], "powerPlans":[{"id":"balanced", "available":True}]}
        with patch("bridge.api", return_value={"ok":True}) as api:
            bridge.execute('action:{"kind":"brightness","id":"screen","value":75}', [], controls, [])
            self.assertIn("brightness?id=screen&value=75", api.call_args.args[0])
            with self.assertRaises(ValueError): bridge.execute('action:{"kind":"brightness","id":"screen","value":101}', [], controls, [])
            with self.assertRaises(ValueError): bridge.execute('action:{"kind":"power-plan","id":"other"}', [], controls, [])
            bridge.execute('action:{"kind":"power-plan","id":"balanced"}', [], controls, [])
            self.assertIn("power-plan?id=balanced", api.call_args.args[0])
            with self.assertRaises(ValueError): bridge.execute('action:{"kind":"system","op":"lock"}', [], controls, [], layout={"pages":[]})

    def test_docker_actions_require_known_container_and_enabled_control(self):
        controls = {"docker":{"control":True, "snapshot":{"containers":[{"id":"abc123"}]}}}
        with patch("bridge.api", return_value={"ok":True}) as api:
            bridge.execute('action:{"kind":"docker","id":"abc123","op":"restart"}', [], controls, [])
            api.assert_called_once_with("/api/docker/abc123/restart", post=True)
            with self.assertRaises(ValueError): bridge.execute('action:{"kind":"docker","id":"other","op":"stop"}', [], controls, [])
            with self.assertRaises(ValueError): bridge.execute('action:{"kind":"docker","id":"abc123","op":"delete"}', [], controls, [])
            controls["docker"]["control"] = False
            with self.assertRaises(ValueError): bridge.execute('action:{"kind":"docker","id":"abc123","op":"stop"}', [], controls, [])

    def test_github_prs_keep_only_drawn_fields_and_session_fields_are_bounded(self):
        prs = bridge.github_prs([{"repo": "o/r", "number": 3, "title": "T" * 300, "draft": True, "review": "APPROVED", "ci": "SUCCESS", "token": "SECRET"}, {"number": "x"}, "bad"] + [{"repo": "o/r", "number": i, "title": "t"} for i in range(20)])
        self.assertEqual(len(prs), 6)  # the first 8 entries, minus the two invalid ones
        self.assertEqual((prs[0]["number"], len(prs[0]["title"]), prs[0]["draft"], prs[0]["review"]), (3, 160, True, "APPROVED"))
        self.assertNotIn("SECRET", json.dumps(prs))
        self.assertEqual(bridge.github_prs(None), [])

    def test_vikunja_done_requires_control_option_and_a_listed_task(self):
        layout = {"pages":[{"id":"home", "widgets":[{"type":"vikunja", "options":{"control":True}}]}]}
        controls = {"vikunja":{"canDone":True, "ids":[7]}}
        with patch("bridge.api", return_value={"ok":True}) as api:
            bridge.execute('action:{"kind":"vikunja","id":"7","op":"done"}', [], controls, [], layout=layout)
            api.assert_called_once_with("/api/vikunja/done?id=7", post=True)
            with self.assertRaises(ValueError): bridge.execute('action:{"kind":"vikunja","id":"8","op":"done"}', [], controls, [], layout=layout)
            with self.assertRaises(ValueError): bridge.execute('action:{"kind":"vikunja","id":"7&x=1","op":"done"}', [], controls, [], layout=layout)
            off = {"pages":[{"id":"home", "widgets":[{"type":"vikunja"}]}]}
            with self.assertRaises(ValueError): bridge.execute('action:{"kind":"vikunja","id":"7","op":"done"}', [], controls, [], layout=off)

    def test_feeds_open_requires_the_option_and_a_listed_item(self):
        layout = {"pages":[{"id":"home", "widgets":[{"type":"feeds", "options":{"open":True}}]}]}
        controls = {"feeds":{"canOpen":True, "ids":["a1"]}}
        with patch("bridge.api", return_value={"ok":True}) as api:
            bridge.execute('action:{"kind":"feeds","id":"a1","op":"open"}', [], controls, [], layout=layout)
            api.assert_called_once_with("/api/feeds/open?id=a1", post=True)
            with self.assertRaises(ValueError): bridge.execute('action:{"kind":"feeds","id":"zz","op":"open"}', [], controls, [], layout=layout)
            off = {"pages":[{"id":"home", "widgets":[{"type":"feeds"}]}]}
            with self.assertRaises(ValueError): bridge.execute('action:{"kind":"feeds","id":"a1","op":"open"}', [], controls, [], layout=off)

    def test_internet_widgets_are_typed_bounded_and_keyed_like_the_tablet_expects(self):
        self.assertEqual(bridge.fx_spec({})[2], "fx:EUR:TRY,USD,GBP")
        self.assertEqual(bridge.fx_spec({"base":"usd", "symbols":"brl\neur"})[2], "fx:USD:BRL,EUR")
        self.assertEqual(bridge.cg_spec({"coins":["Bitcoin"], "currency":"BRL"})[2], "cg:brl:bitcoin")
        self.assertEqual(len(bridge.thin(list(range(168)), 42)), 42); self.assertEqual(bridge.thin(list(range(168)), 42)[-1], 167.0)
        self.assertEqual(bridge.thin([1, "x", None, True, float("nan"), 2], 10), [1.0, 2.0])
        rates = {"rates":{"2026-11-28":{"USD":1.0}, "2026-12-01":{"USD":1.1}}}
        with patch("bridge.fetch_json", return_value=rates):
            view = bridge.fx_load("EUR", ["USD", "XXX"])
        self.assertEqual((view["date"], len(view["rows"]), round(view["rows"][0]["p"], 1)), ("2026-12-01", 1, 10.0))
        self.assertIsNone(bridge.fx_load("EUR; drop", ["USD"])); self.assertIsNone(bridge.cg_load("usd", ["a&b"]))
        stocks = bridge.stocks_view({"quotes":[{"code":"x", "price":"bad", "changePct":1.5}, "junk"], "error":5})
        self.assertEqual((len(stocks["quotes"]), stocks["quotes"][0]["price"], stocks["error"]), (1, 0, None))
        feeds = bridge.feeds_view({"items":[{"id":"a", "title":"T", "published":-5}, {"title":"no id"}], "canOpen":True, "errors":["e"]})
        self.assertEqual((len(feeds["items"]), feeds["items"][0]["published"], feeds["canOpen"]), (1, 0, True))

    def test_web_cache_keeps_the_last_value_when_a_reload_fails(self):
        cache = bridge.WebCache(); entry = {"value":None, "next":0, "busy":True}
        cache.load(entry, 60, lambda: {"v":1}); self.assertEqual(entry["value"], {"v":1})
        cache.load(entry, 60, lambda: (_ for _ in ()).throw(OSError())); self.assertEqual(entry["value"], {"v":1})

    def test_command_rules_and_charge_views_are_typed_and_actions_are_gated(self):
        self.assertEqual(bridge.command_view({"output":"x"*3000, "ok":False, "at":"bad"}), {"output":"x"*2000, "ok":False, "running":False, "at":0, "durationMs":0})
        rules = bridge.rules_view({"rules":[{"id":"a", "name":"A", "when":"idle"}, {"id":"b", "enabled":False}, "junk"]}, {"rules":["a", 5], "rulesPaused":-1})
        self.assertEqual((len(rules["list"]), rules["active"], rules["pausedUntil"]), (1, ["a"], None))
        self.assertEqual(bridge.charge_view({"charge":{"enabled":True, "min":"x", "max":90}}), {"enabled":True, "min":50, "max":90})
        layout = {"pages":[{"id":"home", "widgets":[{"id":"c1", "type":"command"}, {"id":"r", "type":"rules"}]}]}
        with patch("bridge.api", return_value={"ok":True}) as api:
            bridge.execute('action:{"kind":"command","id":"home/c1","op":"run"}', [], {}, [], layout=layout)
            api.assert_called_once_with("/api/widget/home/c1?force=true")
            with self.assertRaises(ValueError): bridge.execute('action:{"kind":"command","id":"home/zz","op":"run"}', [], {}, [], layout=layout)
            bridge.execute('action:{"kind":"rules","id":"","op":"pause"}', [], {}, [], layout=layout)
            api.assert_called_with("/api/rules/pause?minutes=60", post=True)
            with self.assertRaises(ValueError): bridge.execute('action:{"kind":"rules","id":"","op":"pause"}', [], {}, [], layout={"pages":[{"id":"home", "widgets":[]}]})

    def test_vikunja_is_fetched_only_with_the_widget_and_cut_to_40_tasks(self):
        config = {"pages":[{"id":"home", "widgets":[{"type":"stat"}]}, {"id":"tasks", "widgets":[{"type":"vikunja"}]}], "shortcuts":[]}
        raw = {"tasks":[{"id":i, "title":"T" * 300, "due":1700000000000, "priority":9, "project":"Casa"} for i in range(60)] + [{"id":"x", "title":"bad"}], "configured":True, "canDone":True}
        calls = []
        def fake(path, post=False):
            calls.append(path)
            if path == "/api/state": return {"pc": {}}
            if path == "/api/config": return {"config":config, "version":"1"}
            if path == "/api/vikunja": return raw
            return {}
        collector = bridge.SnapshotCollector()
        with patch("bridge.api", side_effect=fake):
            collector.collect("home"); self.assertNotIn("/api/vikunja", calls)
            snapshot = collector.collect("tasks")
        tasks = snapshot["payload"]["vikunja"]["tasks"]
        self.assertEqual(len(tasks), 40)
        self.assertEqual((len(tasks[0]["title"]), tasks[0]["priority"], tasks[0]["project"]), (160, 0, "Casa"))
        self.assertEqual(snapshot["controls"]["vikunja"], {"canDone": True, "ids": list(range(40))})

    def test_safety_commands_require_widget_and_known_restore_state(self):
        layout = {"pages":[{"id":"home", "widgets":[{"type":"panic-mute"}]}]}
        with patch("bridge.api", return_value={"ok":True}) as api:
            bridge.execute('action:{"kind":"safety","op":"panic"}', [], {}, [], layout=layout)
            api.assert_called_once_with("/api/controls/command/panic", post=True)
            with self.assertRaises(ValueError): bridge.execute('action:{"kind":"safety","op":"mics-on"}', [], {}, [], layout=layout)
            with self.assertRaises(ValueError): bridge.execute('action:{"kind":"safety","op":"mics-camera-off"}', [], {}, [], layout=layout)
            bridge.execute('action:{"kind":"safety","op":"mics-on"}', [], {"micsToUnmute":1}, [], layout=layout)
            self.assertEqual(api.call_args.args[0], "/api/controls/command/mics-on")

    def test_push_values_only_for_visible_page_and_notifications_follow_sequence(self):
        config = {"pages":[{"id":"home", "widgets":[{"type":"push", "options":{"key":"build"}}, {"type":"inbox"}]}, {"id":"other", "widgets":[{"type":"push", "options":{"key":"private"}}]}]}
        calls = []
        def fake(path, post=False):
            calls.append(path)
            if path == "/api/config": return {"config":config}
            if path == "/api/state": return {"pc":{}, "evSeq":10}
            if path == "/api/state?ev=10": return {"pc":{}, "evSeq":11, "events":[{"kind":"notify", "data":{"title":"CI", "text":"OK"}}]}
            if path == "/api/push/build": return {"data":{"value":42}}
            return {}
        collector = bridge.SnapshotCollector()
        with patch("bridge.api", side_effect=fake):
            first = collector.collect("home"); second = collector.collect("home")
        self.assertEqual(first["payload"]["pushed"]["build"]["data"]["value"], 42)
        self.assertGreater(first["payload"]["epochMs"], 1_700_000_000_000)
        self.assertIsInstance(first["payload"]["utcOffsetMs"], int)
        self.assertNotIn("/api/push/private", calls)
        self.assertEqual(second["payload"]["notifications"][0]["title"], "CI")
        self.assertEqual(first["payload"]["notifications"], [])
        toast = collector.pending_toast()
        self.assertEqual(toast[0], "CI · OK")
        self.assertIs(collector.pending_toast(), toast)  # retain until the tablet exchange succeeds
        collector.delivered_toast(toast)
        self.assertIsNone(collector.pending_toast())

    def test_toasts_expire_and_can_be_cleared_for_original_panel(self):
        collector = bridge.SnapshotCollector()
        with patch("bridge.time.monotonic", return_value=100):
            collector.notification_toasts.append(("old", 99))
            collector.notification_toasts.append(("current", 110))
            self.assertEqual(collector.pending_toast()[0], "current")
            collector.clear_toasts()
            self.assertIsNone(collector.pending_toast())

    def test_collector_recovers_notification_sequence_after_agent_restart(self):
        collector = bridge.SnapshotCollector(); collector.event_seq = 90
        def fake(path, post=False):
            if path == "/api/config": return {"config":{"pages":[]}}
            if path == "/api/state?ev=90": return {"pc":{}, "evSeq":2}
            if path == "/api/state?ev=0": return {"pc":{}, "evSeq":2, "events":[{"kind":"notify", "data":{"text":"new"}}]}
            return {}
        with patch("bridge.api", side_effect=fake):
            collector.collect("home"); result = collector.collect("home")
        self.assertEqual(result["payload"]["notifications"][0]["text"], "new")

    def test_authenticated_exchange_preserves_viewer_selection(self):
        client, device = socket.socketpair()
        key, nonce = bytes(range(16)), "a" * 32
        def tablet():
            with device, device.makefile("rwb") as stream:
                stream.write((nonce + "\n").encode()); stream.flush()
                request = json.loads(stream.readline())
                self.assertEqual(request["mac"], bridge.signature(key, "host", nonce, request["data"]))
                data = json.dumps({"command":"", "viewer":"original"})
                response = {"data":data, "mac":bridge.signature(key, "tablet", nonce, data)}
                stream.write((json.dumps(response) + "\n").encode()); stream.flush()
        thread = threading.Thread(target=tablet); thread.start()
        try:
            with patch("bridge.socket.create_connection", return_value=client):
                self.assertEqual(bridge.exchange(key, {"frame":"test"}, with_state=True)["viewer"], "original")
        finally:
            thread.join(timeout=3)
        self.assertFalse(thread.is_alive())

    def test_persistent_session_uses_fresh_challenge_for_each_message(self):
        client, device = socket.socketpair(); key = bytes(range(16)); seen = []
        def tablet():
            with device, device.makefile("rwb") as stream:
                for nonce in ("a" * 32, "b" * 32):
                    stream.write((nonce + "\n").encode()); stream.flush()
                    request = json.loads(stream.readline()); seen.append(request["mac"])
                    self.assertEqual(request["mac"], bridge.signature(key, "host", nonce, request["data"]))
                    data = json.dumps({"protocol":2, "command":""})
                    stream.write((json.dumps({"data":data, "mac":bridge.signature(key, "tablet", nonce, data)}) + "\n").encode()); stream.flush()
        thread = threading.Thread(target=tablet); thread.start(); session = bridge.DeviceSession(key)
        try:
            with patch("bridge.socket.create_connection", return_value=client) as connect:
                self.assertEqual(session.exchange({"x":1})["protocol"], 2)
                self.assertEqual(session.exchange({"x":1})["protocol"], 2)
                connect.assert_called_once()
        finally:
            session.close(); thread.join(timeout=3)
        self.assertFalse(thread.is_alive()); self.assertNotEqual(seen[0], seen[1])

    def test_session_closes_for_legacy_tablet(self):
        client, device = socket.socketpair(); key = bytes(range(16)); nonce = "c" * 32
        def tablet():
            with device, device.makefile("rwb") as stream:
                stream.write((nonce + "\n").encode()); stream.flush(); stream.readline()
                data = json.dumps({"command":""})
                stream.write((json.dumps({"data":data, "mac":bridge.signature(key, "tablet", nonce, data)}) + "\n").encode()); stream.flush()
        thread = threading.Thread(target=tablet); thread.start(); session = bridge.DeviceSession(key)
        try:
            with patch("bridge.socket.create_connection", return_value=client):
                self.assertEqual(session.exchange({})["command"], "")
                self.assertIsNone(session.socket)
        finally:
            session.close(); thread.join(timeout=3)
        self.assertFalse(thread.is_alive())

    def test_layout_revision_changes_with_content(self):
        first = bridge.panel_layout({"pages":[{"id":"a"}]}, "1")
        same = bridge.panel_layout({"pages":[{"id":"a"}]}, "1")
        changed = bridge.panel_layout({"pages":[{"id":"b"}]}, "1")
        self.assertEqual(first["revision"], same["revision"])
        self.assertNotEqual(first["revision"], changed["revision"])

    def test_delta_sends_only_changes_and_unacknowledged_layout(self):
        layout = bridge.panel_layout({"pages":[{"id":"home"}]}, "1")
        previous = {"layout":layout, "pc":{"cpu":1}, "weather":None}
        current = {"layout":layout, "pc":{"cpu":2}, "weather":None}
        self.assertEqual(bridge.native_delta(current, previous, layout["revision"]), {"pc":{"cpu":2}})
        self.assertEqual(bridge.native_delta(current, current, ""), {"layout":layout})
        self.assertEqual(bridge.native_delta(current, None, ""), current)

    def test_collector_requests_only_active_page_data(self):
        config = {"pages":[{"id":"home", "widgets":[{"type":"stat"}]}, {"id":"work", "widgets":[{"type":"processes"}, {"type":"calendar"}]}], "shortcuts":[]}
        calls = []
        def fake(path, post=False):
            calls.append(path)
            if path == "/api/state": return {"pc": {}}
            if path == "/api/config": return {"config":config, "version":"1"}
            return {"groups":[], "events":[]}
        collector = bridge.SnapshotCollector()
        with patch("bridge.api", side_effect=fake):
            collector.collect("home")
            self.assertNotIn("/api/procs?top=30", calls)
            self.assertNotIn("/api/calendar", calls)
            calls.clear(); collector.collect("work")
            self.assertIn("/api/procs?top=30", calls)
            self.assertIn("/api/calendar", calls)
            self.assertNotIn("/api/controls/state", calls)

    def test_collector_fetches_actions_for_deck_widgets(self):
        config = {"pages":[{"id":"deck", "widgets":[{"type":"app-dock"}]}], "shortcuts":[]}
        def fake(path, post=False):
            if path == "/api/state": return {"pc":{}}
            if path == "/api/config": return {"config":config, "version":"1"}
            if path == "/api/controls/state": return {"audio":{}, "actions":[{"id":"a", "kind":"app", "name":"Editor", "available":True}]}
            return {}
        with patch("bridge.api", side_effect=fake):
            snapshot = bridge.SnapshotCollector().collect("deck")
        self.assertEqual(snapshot["controls"]["actions"][0]["id"], "a")

    def test_authentication_binds_role_nonce_and_message(self):
        key = bytes(range(16))
        signed = bridge.signature(key, "host", "abc", "payload")
        self.assertNotEqual(signed, bridge.signature(key, "tablet", "abc", "payload"))
        self.assertNotEqual(signed, bridge.signature(key, "host", "def", "payload"))
        self.assertNotEqual(signed, bridge.signature(key, "host", "abc", "other"))

    @patch("bridge.api", return_value={"ok": True})
    def test_controls_only_forward_known_targets(self, api):
        controls = {"audio": {"devices": [{"id": "speaker", "canControl": True}]}, "actions": []}
        bridge.execute('action:{"kind":"device","id":"speaker","value":40}', [], controls, [])
        self.assertIn("/api/controls/command/device?", api.call_args.args[0])
        with self.assertRaises(ValueError):
            bridge.execute('action:{"kind":"device","id":"other","value":40}', [], controls, [])
        with self.assertRaises(ValueError):
            bridge.execute('action:{"kind":"device","id":"speaker","value":101}', [], controls, [])
        with self.assertRaises(ValueError):
            bridge.execute('action:{"kind":"kill","id":"protected"}', [], controls, [{"name":"protected", "locked":True}])

    @patch("bridge.api", return_value={"ok": False, "error": "desativado"})
    def test_agent_rejection_is_reported(self, api):
        with self.assertRaisesRegex(ValueError, "desativado"):
            bridge.execute('action:{"kind":"media","op":"next"}', [], {}, [])

    @patch("bridge.api")
    def test_offline_command_is_never_replayed(self, api):
        with self.assertRaisesRegex(ValueError, "indisponível"):
            bridge.execute("safe", [{"id":"safe"}], {}, [], online=False)
        api.assert_not_called()

    def test_session_closes_socket_even_when_stream_close_fails(self):
        session = bridge.DeviceSession(b"key")
        class Broken:
            def close(self): raise OSError("closed")
        class Socket:
            closed = False
            def close(self): self.closed = True
        sock = Socket(); session.stream = Broken(); session.socket = sock
        session.close()
        self.assertTrue(sock.closed); self.assertIsNone(session.socket)

    @patch("bridge.api", return_value={"ok": True})
    def test_radio_and_process_must_be_in_snapshot(self, api):
        controls = {"actions": [{"id":"radio-1", "kind":"radio"}]}
        bridge.execute('action:{"kind":"radio","id":"radio-1","op":"toggle"}', [], controls, [])
        bridge.execute('action:{"kind":"kill","id":"test.exe"}', [], controls, [{"name":"test.exe", "locked":False}])
        with self.assertRaises(ValueError):
            bridge.execute('action:{"kind":"radio","id":"other","op":"toggle"}', [], controls, [])
        with self.assertRaises(ValueError):
            bridge.execute('action:{"kind":"media","op":"shutdown"}', [], controls, [])

    @patch("bridge.api", return_value={"ok": True})
    def test_deck_commands_are_bound_to_configured_targets(self, api):
        controls = {"actions":[{"id":"build", "kind":"task", "available":True}], "shortcuts":[{"id":"app", "kind":"app"}], "profiles":[{"id":"focus"}]}
        bridge.execute('action:{"kind":"deck","id":"build","op":""}', [], controls, [])
        bridge.execute('action:{"kind":"deck","id":"shortcut:app","op":"focus"}', [], controls, [])
        bridge.execute('action:{"kind":"profile","id":"focus"}', [], controls, [])
        with self.assertRaises(ValueError): bridge.execute('action:{"kind":"deck","id":"other","op":""}', [], controls, [])
        with self.assertRaises(ValueError): bridge.execute('action:{"kind":"deck","id":"build","op":"stop"}', [], controls, [])
        with self.assertRaises(ValueError): bridge.execute('action:{"kind":"profile","id":"other"}', [], controls, [])
        with self.assertRaises(ValueError): bridge.execute('action:{"kind":"sound-stop","id":"build"}', [], controls, [])
        controls["actions"].append({"id":"tone", "kind":"sound"})
        bridge.execute('action:{"kind":"sound-stop","id":"tone"}', [], controls, [])

    def test_media_volume_requires_widget_and_valid_value(self):
        layout = {"pages": [{"id": "home", "widgets": [{"type": "media"}]}]}
        with patch("bridge.api", return_value={"ok": True}) as api:
            bridge.execute('action:{"kind":"media-volume","op":"set","value":37}', [], {}, [], layout=layout)
            api.assert_called_once_with('/api/volume?level=37', post=True)
            for value in (-1, 101, True, 1.5):
                with self.assertRaises(ValueError):
                    bridge.execute('action:' + json.dumps({"kind": "media-volume", "op": "set", "value": value}), [], {}, [], layout=layout)
            with self.assertRaises(ValueError):
                bridge.execute('action:{"kind":"media-volume","op":"mute"}', [], {}, [], layout={"pages": []})
            self.assertEqual(api.call_count, 1)
            bridge.execute('action:{"kind":"media-volume","op":"mute"}', [], {}, [], layout=layout)
            self.assertEqual(api.call_args.args[0], '/api/volume?op=mute')
            volume_page = {"pages": [{"id": "audio", "widgets": [{"type": "volume"}]}]}
            bridge.execute('action:{"kind":"media-volume","op":"up"}', [], {}, [], layout=volume_page)
            self.assertEqual(api.call_args.args[0], '/api/volume?op=up')
            with self.assertRaises(ValueError):
                bridge.execute('action:{"kind":"media-volume","op":"max"}', [], {}, [], layout=volume_page)

    def test_weather_captures_optional_daily_and_feels_like(self):
        weather = bridge.Weather()
        data = {"current": {"temperature_2m": 21, "weather_code": 2, "apparent_temperature": 19},
                "daily": {"temperature_2m_max": [27], "temperature_2m_min": [17]}}
        with patch("bridge.urllib.request.urlopen", return_value=io.BytesIO(json.dumps(data).encode())):
            weather._fetch((1, 2, "Cidade"))
        self.assertEqual((weather.value["temperature"], weather.value["feelsLike"], weather.value["high"], weather.value["low"]), (21, 19, 27, 17))
        with patch("bridge.urllib.request.urlopen", return_value=io.BytesIO(b'{"current":{"temperature_2m":10,"weather_code":0}}')):
            weather._fetch((1, 2, "Cidade"))
        self.assertIsNone(weather.value["high"])

    def test_glucose_snapshot_is_bounded_and_redacts_unknown_fields(self):
        raw = {"now":{"value":130,"time":1700000000000,"direction":"Flat","delta":5,"token":"SECRET"},
               "history":[{"t":1700000000000,"v":120,"secret":"SECRET"}]*300,
               "targets":{"low":70,"high":180}, "timeInRange":{"in":80,"samples":250},
               "iob":1.2,"cob":12,"errors":["SECRET"],"token":"SECRET"}
        result = bridge.glucose_snapshot(raw)
        self.assertEqual(result["now"]["value"], 130)
        self.assertEqual(len(result["history"]), 288)
        self.assertNotIn("SECRET", json.dumps(result))
        self.assertTrue(result["error"])
        self.assertIsNone(bridge.glucose_snapshot({"now":{"value":True,"time":123}})["now"])
        self.assertIsNone(bridge.glucose_snapshot({"now":{"value":float("nan"),"time":123}})["now"])

    def test_glucose_lumose_stale_flag_and_brief_are_bounded(self):
        result = bridge.glucose_snapshot({"now":{"value":128,"time":1700000000000,"stale":True},
                                         "timeInRange":{"in":80,"samples":300}, "extras":{"brief":"A" * 300}})
        self.assertTrue(result["now"]["stale"])
        self.assertEqual(result["timeInRange"]["samples"], 300)
        self.assertEqual(len(result["extras"]["brief"]), 240)

    def test_weather_rejects_invalid_coordinates(self):
        weather = bridge.Weather()
        with patch("bridge.threading.Thread") as thread:
            weather.update({"weather":{"lat":1000, "lon":0}})
            thread.assert_not_called()

    def test_clock_display_options_are_sent_without_private_fields(self):
        layout = bridge.panel_layout({"display": {"showSeconds": False, "hour12": True, "secret": "private"}})
        self.assertFalse(layout["display"]["showSeconds"])
        self.assertTrue(layout["display"]["hour12"])
        self.assertNotIn("secret", layout["display"])
        changed = bridge.panel_layout({"display": {"showSeconds": True, "hour12": True}})
        self.assertNotEqual(layout["revision"], changed["revision"])

    def test_calendar_uses_pc_timezone_and_ignores_invalid_dates(self):
        events = bridge.calendar_events({"events":[{"title":"Reunião", "start": 1700000000000}, {"title":"Inválido", "start": -1}]})
        self.assertEqual(len(events), 1)
        self.assertEqual(events[0]["date"], bridge.datetime.datetime.fromtimestamp(1700000000).strftime("%d/%m %H:%M"))

    def test_process_icons_sent_once_after_delivery(self):
        icons = bridge.ProcessIcons()
        icons.cache = {"msedge": "AAA", "nada": ""}
        groups = [{"name": "msedge", "hasIcon": True}, {"name": "nada", "hasIcon": True}, {"name": "../x", "hasIcon": True}, {"name": "semicone", "hasIcon": False}]
        self.assertEqual(icons.update(groups), {"msedge": "AAA"})
        self.assertEqual(icons.update(groups), {"msedge": "AAA"})  # not delivered yet: offered again
        icons.delivered({"msedge": "AAA"})
        self.assertEqual(icons.update(groups), {})
        icons.resend()
        self.assertEqual(icons.update(groups), {"msedge": "AAA"})
        self.assertEqual(icons.loading, set())  # no fetch for unsafe names or apps without an icon

    def test_quota_provider_keeps_ring_fields_and_drops_bad_types(self):
        raw = {"id": "claude", "name": "Claude", "plan": "Max", "extra": "x" * 300, "updatedAt": 5, "error": None, "secret": "no",
               "limits": [{"label": "5-hour", "percent": 42.5, "resetsAt": 1700000000000, "windowSec": 18000, "severity": "warning", "token": "no"}, "bad"],
               "codex": {"model": "gpt", "effort": "high", "totalTokens": 9, "lastInput": "x"}}
        p = bridge.quota_provider(raw)
        self.assertNotIn("secret", p)
        self.assertEqual(len(p["extra"]), 120)
        self.assertEqual(p["limits"], [{"label": "5-hour", "percent": 42.5, "resetDescription": None, "resetsAt": 1700000000000, "windowSec": 18000, "severity": "warning"}])
        self.assertEqual((p["codex"]["model"], p["codex"]["totalTokens"], p["codex"]["lastInput"]), ("gpt", 9, None))

    def test_calendar_keeps_agenda_fields_and_rejects_bad_colors(self):
        raw = {"events": [{"title": "Dia todo", "start": 1700000000000, "end": 1700086400000, "allDay": True, "location": "Casa", "calendar": "Pessoal", "color": "#22c55e"},
                          {"title": "Fim antes", "start": 1700000000000, "end": 5, "color": "red; x"}] + [{"title": str(i), "start": 1700000000000 + i} for i in range(60)]}
        events = bridge.calendar_events(raw)
        self.assertEqual(len(events), 40)
        self.assertEqual({k: events[0][k] for k in ("end", "allDay", "location", "calendar", "color")}, {"end": 1700086400000, "allDay": True, "location": "Casa", "calendar": "Pessoal", "color": "#22c55e"})
        self.assertEqual((events[1]["end"], events[1]["color"]), (1700000000000, ""))

    def test_layout_preserves_pages_and_public_widget_options(self):
        pages = [{"id":"home", "enabled":True, "widgets":[{"type":"stat", "x":3, "y":1, "w":4, "h":2, "options":{"metric":"gpu"}}]}, {"id":"hidden", "enabled":False}]
        layout = bridge.panel_layout({"pages":pages, "homePage":"home", "display":{"accent":"#123456", "secret":"private"}, "secret":"private"})
        self.assertEqual(layout["pages"], pages)
        self.assertEqual(layout["homePage"], "home")
        self.assertNotIn("secret", layout)
        self.assertNotIn("secret", layout["display"])
        self.assertTrue(bridge.has_widget(layout, {"stat"}))
        self.assertFalse(bridge.has_widget(layout, {"clock"}))

    @patch("bridge.api", return_value={"version": "8"})
    def test_note_updates_only_current_note_and_version(self, api):
        layout = {"version":"7", "pages":[{"id":"p", "enabled":True, "widgets":[{"id":"n", "type":"note"}]}]}
        command = 'action:{"kind":"note","id":"n","page":"p","text":"Olá","version":"7"}'
        bridge.execute(command, [], {}, [], None, layout)
        self.assertIn("/api/widget/p/n/note?", api.call_args.args[0])
        with self.assertRaises(ValueError):
            bridge.execute(command.replace('"version":"7"', '"version":"6"'), [], {}, [], None, layout)
        with self.assertRaises(ValueError):
            bridge.execute(command.replace('"id":"n"', '"id":"other"'), [], {}, [], None, layout)

    @patch("bridge.api", return_value={"ok": True})
    def test_obs_scene_must_be_advertised(self, api):
        bridge.execute('action:{"kind":"obs","op":"scene","id":"Live"}', [], {}, [], {"scenes":["Live"]})
        self.assertIn("/api/controls/obs/scene?", api.call_args.args[0])
        with self.assertRaises(ValueError):
            bridge.execute('action:{"kind":"obs","op":"scene","id":"Other"}', [], {}, [], {"scenes":["Live"]})
        with self.assertRaises(ValueError):
            bridge.execute(123, [], {}, [])

    def test_parse_weather_starts_hourly_at_current_hour(self):
        data = {"current": {"time": "2026-11-30T12:45", "temperature_2m": 25.6, "weather_code": 95, "is_day": 1, "apparent_temperature": 28},
                "hourly": {"time": ["2026-11-30T11:00", "2026-11-30T12:00", "2026-11-30T13:00"], "temperature_2m": [24, 25, 26],
                           "weather_code": [3, 95, 1], "precipitation_probability": [10, 76, 20], "is_day": [1, 1, 1]},
                "daily": {"time": ["2026-11-30", "2026-12-01"], "temperature_2m_max": [27, 29], "temperature_2m_min": [17, 18],
                          "weather_code": [95, 3], "precipitation_probability_max": [90, 30]}}
        value = bridge.parse_weather(data, "Caxias do Sul")
        self.assertEqual([h["time"] for h in value["hourly"]], ["12", "13"])
        self.assertEqual(value["hourly"][0], {"time": "12", "temp": 25, "code": 95, "rain": 76, "day": 1})
        self.assertEqual(value["daily"][1], {"date": "2026-12-01", "high": 29, "low": 18, "code": 3, "rain": 30})
        self.assertEqual((value["high"], value["low"], value["isDay"]), (27, 17, 1))


if __name__ == "__main__":
    unittest.main()
