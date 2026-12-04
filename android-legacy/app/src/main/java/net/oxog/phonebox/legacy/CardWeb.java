package net.oxog.phonebox.legacy;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.SeekBar;
import android.os.Handler;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import static android.widget.LinearLayout.*;
import android.widget.LinearLayout.LayoutParams;
import android.view.View.OnClickListener;
import net.oxog.phonebox.legacy.LayoutPanel.HistoryChart;
import net.oxog.phonebox.legacy.LayoutPanel.VolumeBar;

abstract class CardWeb extends CardPc {

        void renderInbox(JSONObject data) {
            JSONArray notes = data.optJSONArray("notifications"); long now = outer.nowMillis(); float d = outer.activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 34) / 60);
            String key = (notes == null ? "" : notes.toString()) + fit + now / 60000; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView clear = skyHeader("Notificações", 0xff8a94a3); clear.setText("Limpar"); clear.setTextColor(0xff91a8be); clear.setGravity(Gravity.CENTER); clear.setPadding(outer.activity.dp(10), outer.activity.dp(3), outer.activity.dp(10), outer.activity.dp(3)); outer.activity.background(clear, outer.activity.shape(0x12ffffff, 0)); clear.setClickable(true); clear.setContentDescription("Limpar notificações");
            clear.setOnClickListener(new OnClickListener() { public void onClick(View v) { outer.activity.queue("action:{\"kind\":\"inbox-clear\"}"); } });
            LinearLayout.LayoutParams cp = (LinearLayout.LayoutParams)clear.getLayoutParams(); cp.width = -2; cp.weight = 0; ((LinearLayout)clear.getParent()).setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL); // a small chip on the right, not a full-width bar
            if (notes == null || notes.length() == 0) { content.addView(outer.pageText("Nenhuma notificação", 13, 0xff91a8be, false)); return; }
            for (int i = 0; i < Math.min(fit, notes.length()); i++) { JSONObject n = notes.optJSONObject(i); if (n == null) continue; String title = n.optString("title"), text = n.optString("text");
                LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL); outer.activity.background(row, outer.activity.shape(0x09ffffff, 0)); LayoutParams rs = new LayoutParams(-1, -2); rs.topMargin = outer.activity.dp(5); content.addView(row, rs);
                View bar = new View(outer.activity); bar.setBackgroundColor(levelColor(n.optString("level"), 0xff5b6472)); row.addView(bar, new LayoutParams(outer.activity.dp(3), outer.activity.dp(44)));
                LinearLayout col = new LinearLayout(outer.activity); col.setOrientation(VERTICAL); col.setPadding(outer.activity.dp(9), outer.activity.dp(5), outer.activity.dp(9), outer.activity.dp(5)); row.addView(col, new LayoutParams(0, -2, 1));
                LinearLayout head = new LinearLayout(outer.activity); col.addView(head); TextView t1 = outer.pageText(title.length() > 0 ? title : text, 13, 0xffedf5ff, true); t1.setSingleLine(true); t1.setEllipsize(android.text.TextUtils.TruncateAt.END); head.addView(t1, new LayoutParams(0, -2, 1));
                if (n.optLong("at") > 0) { TextView age = outer.pageText(shortAge(now - n.optLong("at")), 11, 0xff5b6472, false); age.setPadding(outer.activity.dp(8), 0, 0, 0); head.addView(age); }
                if (title.length() > 0 && text.length() > 0) { TextView t2 = outer.pageText(text, 12, 0xff91a8be, false); t2.setMaxLines(2); t2.setEllipsize(android.text.TextUtils.TruncateAt.END); col.addView(t2); }
            }
        }

        void renderPush(JSONObject data) {
            String name = options.optString("key", "my-value"); JSONObject pushed = data.optJSONObject("pushed"); JSONObject item = pushed == null ? null : pushed.optJSONObject(name); long now = outer.nowMillis();
            String key = (item == null ? "-" : item.toString()) + options.toString() + box.getHeight() + now / 60000; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            Object raw = item == null || item.isNull("data") ? null : item.opt("data"); JSONObject obj = raw instanceof JSONObject ? (JSONObject)raw : null; JSONArray arr = raw instanceof JSONArray ? (JSONArray)raw : null;
            Object value = obj != null ? first(obj, "value", "state", "status") : arr != null ? null : raw; String sub = obj == null ? null : text(first(obj, "sub", "subtitle", "text", "message")); JSONArray items = obj != null && obj.optJSONArray("items") != null ? obj.optJSONArray("items") : arr;
            if (obj != null && value == null && items == null && sub == null) value = obj.toString();
            String title = options.optString("title", "").length() > 0 ? options.optString("title") : obj != null && text(first(obj, "title", "label", "name")) != null ? text(first(obj, "title", "label", "name")) : name;
            TextView age = skyHeader(title, 0xff8a94a3); if (item != null && item.optLong("at") > 0) age.setText(shortAge(now - item.optLong("at")));
            if (raw == null && items == null) { content.addView(outer.pageText("Sem dados: " + name, 13, 0xff91a8be, false)); TextView hint = outer.pageText("POST /api/push/" + name, 11, 0xff5b6472, false); content.addView(hint); return; }
            String level = levelOf(obj == null ? "" : obj.optString("level"), value); String customColor = obj == null ? "" : obj.optString("color"); int color = customColor.matches("#[0-9a-fA-F]{6}") ? android.graphics.Color.parseColor(customColor) : levelColor(level, outer.colors.get("title", 0xff54dfbd));
            String unit = obj != null && obj.has("unit") ? obj.optString("unit") : options.optString("unit", ""); String style = options.optString("style", "auto"); if (style.equals("auto")) style = items != null ? "list" : "big";
            double progress = obj != null && obj.has("progress") && !obj.isNull("progress") ? (obj.optDouble("progress") > 1 ? obj.optDouble("progress") / 100 : obj.optDouble("progress")) : Double.NaN;
            if (style.equals("list")) {
                float d = outer.activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 34) / 28);
                if (items == null && value != null) { items = new JSONArray(); items.put(value); }
                for (int i = 0; items != null && i < Math.min(fit, items.length()); i++) { Object x = items.opt(i); LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rs = new LayoutParams(-1, outer.activity.dp(26)); rs.topMargin = outer.activity.dp(2); content.addView(row, rs); outer.activity.background(row, outer.activity.shape(0x09ffffff, 0)); row.setPadding(outer.activity.dp(8), 0, outer.activity.dp(8), 0);
                    if (x instanceof JSONObject) { JSONObject xo = (JSONObject)x; Object xv = first(xo, "value", "status"); String l = levelOf(xo.optString("level"), xv); TextView a = outer.pageText(text(first(xo, "label", "title", "name")) == null ? "" : text(first(xo, "label", "title", "name")), 13, 0xffedf5ff, false); a.setSingleLine(true); a.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(a, new LayoutParams(0, -2, 1)); row.addView(outer.pageText(fmtValue(xv), 13, levelColor(l, 0xffedf5ff), true)); }
                    else { TextView a = outer.pageText(fmtValue(x), 13, 0xffedf5ff, false); a.setSingleLine(true); a.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(a, new LayoutParams(0, -2, 1)); } }
            } else if (style.equals("gauge")) {
                double min = obj != null && obj.has("min") ? obj.optDouble("min") : options.optDouble("min", 0), max = obj != null && obj.has("max") ? obj.optDouble("max") : options.optDouble("max", 100); double num = value instanceof Number ? ((Number)value).doubleValue() : Double.NaN; if (Double.isNaN(num) && value != null) try { num = Double.parseDouble(String.valueOf(value)); } catch (NumberFormatException e) { }
                double pct = !Double.isNaN(progress) ? progress * 100 : !Double.isNaN(num) ? (num - min) / (max - min == 0 ? 1 : max - min) * 100 : 0;
                Ring ring = ringIn(content, color); ring.set((float)pct, color, fmtValue(value != null ? value : Math.round(pct)), unit, -1); if (sub != null) { TextView s = outer.pageText(sub, 11, 0xff91a8be, false); s.setGravity(Gravity.CENTER); s.setSingleLine(true); content.addView(s, new LayoutParams(-1, -2)); }
            } else {
                bigValue(value, unit, color); if (sub != null) { TextView s = outer.pageText(sub, 13, 0xff91a8be, false); s.setGravity(Gravity.CENTER); content.addView(s, new LayoutParams(-1, -2)); }
                if (!Double.isNaN(progress)) { LayoutParams bs = new LayoutParams(-1, outer.activity.dp(6)); bs.topMargin = outer.activity.dp(8); content.addView(new Bar(outer.activity, (float)Math.max(0, Math.min(1, progress)), color), bs); }
            }
        }

        void bigValue(Object value, String unit, int color) {
            String v = fmtValue(value); android.text.SpannableString s = new android.text.SpannableString(unit.length() > 0 ? v + " " + unit : v); if (unit.length() > 0) s.setSpan(new android.text.style.RelativeSizeSpan(.4f), v.length(), s.length(), 0);
            TextView big = outer.pageText("", 40, color, false); big.setText(s); big.setTypeface(outer.activity.light()); big.setGravity(Gravity.CENTER); big.setIncludeFontPadding(false); bigText = big; scaleBig(.3f, 26, 64); content.addView(big, new LayoutParams(-1, 0, 1));
        }

        Object first(JSONObject o, String... keys) { for (String k : keys) if (o.has(k) && !o.isNull(k)) return o.opt(k); return null; }

        String text(Object o) { return o == null || o == JSONObject.NULL ? null : String.valueOf(o); }

        // on air: a sign that lights red while the microphone, the camera, OBS or a pushed value say so; meeting status looks the same
        void renderOnAir(JSONObject data) {
            JSONObject privacy = data.optJSONObject("privacy"), obs = data.optJSONObject("meetingObs"), pushed = data.optJSONObject("pushed"); String source = options.optString("source", "both"), pushKey = options.optString("key", "onair");
            boolean mic = (source.equals("both") || source.equals("mic")) && privacy != null && privacy.optBoolean("mic"), cam = (source.equals("both") || source.equals("camera")) && privacy != null && privacy.optBoolean("camera");
            boolean live = obs != null && (source.equals("both") || source.equals("obs")) && (obs.optBoolean("streaming") || obs.optBoolean("recording") && !obs.optBoolean("recordPaused"));
            JSONObject item = pushed == null || pushKey.length() == 0 ? null : pushed.optJSONObject(pushKey); Object pv = item == null ? null : item.opt("data"); if (pv instanceof JSONObject) pv = ((JSONObject)pv).opt("value");
            String ps = pv == null || pv == JSONObject.NULL ? "" : String.valueOf(pv).toLowerCase(java.util.Locale.US); boolean pushedOn = pv instanceof Number ? ((Number)pv).doubleValue() != 0 : !ps.equals("") && !ps.equals("false") && !ps.equals("0") && !ps.equals("off") && !ps.equals("no");
            boolean on = mic || cam || live || pushedOn; String label = options.optString("text", options.optString("title", "")).length() > 0 ? options.optString("text", options.optString("title", "")) : "NO AR";
            String state = on ? dots(mic ? "microfone" : "", cam ? "câmera" : "", live ? (obs.optBoolean("streaming") ? "OBS ao vivo" : "OBS gravando") : "", pushedOn && pv instanceof String ? (String)pv : "") : (source.equals("mic") || source.equals("camera")) && privacy != null && privacy.isNull("mic") ? "Não detectável neste PC" : privacy == null && !source.equals("push") && !source.equals("obs") ? "Estado indisponível" : "Fora do ar";
            String key = label + on + state + box.getHeight() + box.getWidth(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews(); if (caption.getContentDescription() == null) caption.setVisibility(GONE); content.setGravity(Gravity.CENTER);
            TextView sign = outer.activity.text(label.toUpperCase(java.util.Locale.getDefault()), 26, on ? 0xffffffff : 0xff3f4651, true); sign.setGravity(Gravity.CENTER); sign.setSingleLine(true); float h = box.getHeight() / outer.activity.getResources().getDisplayMetrics().density, w = box.getWidth() / outer.activity.getResources().getDisplayMetrics().density; sign.setTextSize(Math.max(14, Math.min(40, Math.min(h * .26f, w / Math.max(4, label.length() * .95f)))));
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); g.setCornerRadius(outer.activity.dp(12)); g.setColor(on ? 0xffdc2626 : 0x00000000); g.setStroke(outer.activity.dp(3), on ? 0xfffca5a5 : 0xff3f4651); outer.activity.background(sign, g); sign.setPadding(outer.activity.dp(14), outer.activity.dp(6), outer.activity.dp(14), outer.activity.dp(6)); content.addView(sign, new LayoutParams(-2, -2));
            TextView sub = outer.pageText(state, 12, on ? 0xfffecaca : 0xff91a8be, false); sub.setGravity(Gravity.CENTER); sub.setSingleLine(true); sub.setEllipsize(android.text.TextUtils.TruncateAt.END); LayoutParams ss = new LayoutParams(-2, -2); ss.topMargin = outer.activity.dp(8); content.addView(sub, ss);
        }

        // ---- wave 6, after the original's W.docker, W.ha, W.mqtt and W.obs: state dots, entity tiles, a values list with actions, LIVE/REC pills
        Button smallButton(String label, int color) { Button b = outer.activity.actionButton(label); b.setTextColor(color); b.setMinHeight(outer.activity.dp(36)); b.setTextSize(13); return b; }

        LinearLayout pill(int radius, int fill, int stroke) { LinearLayout l = new LinearLayout(outer.activity); l.setGravity(Gravity.CENTER_VERTICAL); android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); g.setCornerRadius(outer.activity.dp(radius)); g.setColor(fill); g.setStroke(outer.activity.dp(1), stroke); outer.activity.background(l, g); return l; }

        View dot(int color, int size) { View v = new View(outer.activity); android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); g.setShape(android.graphics.drawable.GradientDrawable.OVAL); g.setColor(color); outer.activity.background(v, g); v.setLayoutParams(new LayoutParams(outer.activity.dp(size), outer.activity.dp(size))); return v; }

        void renderDocker(JSONObject data) {
            JSONObject controls = data.optJSONObject("controls"), docker = controls == null ? null : controls.optJSONObject("docker"), snap = docker == null ? null : docker.optJSONObject("snapshot"); final boolean control = docker != null && docker.optBoolean("control");
            String filter = options.optString("filter", "").toLowerCase(java.util.Locale.US); boolean onlyRunning = options.has("stopped") && !options.optBoolean("stopped", true);
            ArrayList<JSONObject> matched = new ArrayList<JSONObject>(), items = new ArrayList<JSONObject>(); JSONArray all = snap == null ? null : snap.optJSONArray("containers");
            if (all != null) for (int i = 0; i < all.length(); i++) { JSONObject c = all.optJSONObject(i); if (c == null) continue; if (filter.length() > 0 && !c.optString("name").toLowerCase(java.util.Locale.US).contains(filter) && !c.optString("project").toLowerCase(java.util.Locale.US).contains(filter)) continue; matched.add(c); }
            int running = 0; for (JSONObject c : matched) if (!onlyRunning || c.optString("state").equals("running")) { items.add(c); if (c.optString("state").equals("running")) running++; }
            float d = outer.activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 34) / 38 - (dockerOpen.length() > 0 ? 1 : 0));
            String key = String.valueOf(docker) + options + dockerOpen + fit; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView count = skyHeader(options.optString("title", "").length() > 0 ? options.optString("title") : "Docker", 0xff38bdf8);
            if (snap == null) { content.addView(outer.pageText("Carregando...", 13, 0xff91a8be, false)); return; }
            if (!snap.optBoolean("available")) { content.addView(outer.pageText(snap.isNull("error") || snap.optString("error").length() == 0 ? "O Docker não está rodando" : snap.optString("error"), 13, 0xff91a8be, false)); return; }
            count.setText(running + "/" + matched.size());
            if (items.isEmpty()) { content.addView(outer.pageText(matched.size() > 0 ? "Nenhum container rodando (" + matched.size() + " parados)" : filter.length() > 0 ? "Nenhum container combina com \"" + options.optString("filter") + "\"" : "Nenhum container", 13, 0xff91a8be, false)); return; }
            for (int i = 0; i < Math.min(fit, items.size()); i++) { final JSONObject c = items.get(i); final String id = c.optString("id"), state = c.optString("state"), health = c.optString("health");
                int color = health.equals("unhealthy") ? 0xffef4444 : state.equals("running") ? (health.equals("starting") ? 0xfff59e0b : 0xff22c55e) : state.equals("restarting") || state.equals("paused") ? 0xfff59e0b : 0xff4b5563;
                LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(outer.activity.dp(6), 0, outer.activity.dp(6), 0); if (id.equals(dockerOpen)) outer.activity.background(row, outer.activity.shape(0x0fffffff, 0)); LayoutParams rs = new LayoutParams(-1, outer.activity.dp(36)); rs.topMargin = outer.activity.dp(2); content.addView(row, rs);
                View dot = dot(color, 8); ((LayoutParams)dot.getLayoutParams()).rightMargin = outer.activity.dp(8); row.addView(dot);
                String sub = join(c.optString("project").length() > 0 ? c.optString("project") : null, c.optString("image").split("@")[0]); android.text.SpannableString label = new android.text.SpannableString(c.optString("name") + "  " + sub);
                label.setSpan(new android.text.style.RelativeSizeSpan(.82f), c.optString("name").length(), label.length(), 0); label.setSpan(new android.text.style.ForegroundColorSpan(0xff91a8be), c.optString("name").length(), label.length(), 0);
                TextView name = outer.pageText("", 14, state.equals("running") ? 0xffedf5ff : 0xff91a8be, false); name.setText(label); name.setSingleLine(true); name.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(name, new LayoutParams(0, -2, 1));
                String stat = state.equals("running") ? (c.isNull("cpu") ? c.optString("status") : String.format(java.util.Locale.US, "%.1f%%", c.optDouble("cpu")) + (c.isNull("mem") ? "" : " · " + c.optString("mem"))) : c.optString("status").replaceAll(" ago$", "");
                TextView st = outer.pageText(stat, 12, 0xff91a8be, false); st.setSingleLine(true); st.setPadding(outer.activity.dp(8), 0, 0, 0); row.addView(st);
                row.setClickable(true); row.setOnClickListener(new OnClickListener() { public void onClick(View v) { if (!control) { Toast.makeText(outer.activity, "Ligue \"Permitir iniciar / parar\" nas opções do widget no PC", Toast.LENGTH_LONG).show(); return; } dockerOpen = id.equals(dockerOpen) ? "" : id; contentKey = ""; if (outer.payload != null) refresh(outer.payload); } });
                if (id.equals(dockerOpen)) { LinearLayout acts = new LinearLayout(outer.activity); acts.setPadding(outer.activity.dp(22), outer.activity.dp(2), outer.activity.dp(6), outer.activity.dp(4)); content.addView(acts, new LayoutParams(-1, -2));
                    String[][] buttons = state.equals("running") ? new String[][] { { "Reiniciar", "restart" }, { "Parar", "stop" } } : new String[][] { { "Iniciar", "start" } };
                    for (final String[] b : buttons) { Button button = smallButton(b[0], b[1].equals("stop") ? 0xfffca5a5 : b[1].equals("start") ? 0xff86efac : 0xffedf5ff); LayoutParams bp = new LayoutParams(0, outer.activity.dp(38), 1); if (acts.getChildCount() > 0) bp.leftMargin = outer.activity.dp(8); acts.addView(button, bp);
                        button.setOnClickListener(new OnClickListener() { public void onClick(View v) { outer.activity.send("docker", id, b[1], null, null); dockerOpen = ""; contentKey = ""; Toast.makeText(outer.activity, c.optString("name") + ": " + (b[1].equals("stop") ? "parando" : b[1].equals("start") ? "iniciando" : "reiniciando"), Toast.LENGTH_SHORT).show(); } }); } }
            }
        }

        String haIcon(String domain, String state, String deviceClass) {
            if (domain.equals("lock")) return state.equals("unlocked") ? "lock-open" : "lock"; if (domain.equals("light")) return "lightbulb"; if (domain.equals("switch") || domain.equals("input_boolean")) return "toggle-right"; if (domain.equals("fan")) return "fan";
            if (domain.equals("cover")) return "blinds"; if (domain.equals("climate")) return "thermometer"; if (domain.equals("scene")) return "palette"; if (domain.equals("script") || domain.equals("button") || domain.equals("input_button")) return "play"; if (domain.equals("automation")) return "workflow";
            if (domain.equals("media_player")) return "tv"; if (domain.equals("camera")) return "camera"; if (domain.equals("sensor")) return deviceClass.equals("temperature") ? "thermometer" : "gauge"; if (domain.equals("binary_sensor")) return "circle-dot"; return "house";
        }

        String haState(JSONObject e) {
            String s = e.optString("state"), dom = e.optString("id").split("\\.")[0], dc = e.optString("deviceClass"); if (s.length() == 0) return "-";
            if (s.equals("unavailable")) return "indisponível"; if (s.equals("unknown")) return "-";
            if (dom.equals("binary_sensor")) { boolean on = s.equals("on"); if (dc.equals("door") || dc.equals("window") || dc.equals("garage_door") || dc.equals("opening")) return on ? "Aberto" : "Fechado"; if (dc.equals("motion") || dc.equals("occupancy") || dc.equals("presence")) return on ? "Detectado" : "Sem detecção"; if (dc.equals("moisture")) return on ? "Molhado" : "Seco"; return on ? "Ligado" : "Desligado"; }
            if (dom.equals("scene") || dom.equals("script") || dom.equals("button") || dom.equals("input_button")) return "Executar";
            if (s.matches("-?\\d+(\\.\\d+)?")) { double n = Double.parseDouble(s); String v = Math.abs(n) >= 100 ? String.valueOf(Math.round(n)) : String.valueOf(Math.round(n * 10) / 10.0).replaceAll("\\.0$", ""); return v + (e.optString("unit").length() > 0 ? " " + e.optString("unit") : ""); }
            return s.equals("on") ? "Ligado" : s.equals("off") ? "Desligado" : s.equals("open") ? "Aberto" : s.equals("closed") ? "Fechado" : s.equals("locked") ? "Trancado" : s.equals("unlocked") ? "Destrancado" : s.equals("playing") ? "Tocando" : s.equals("paused") ? "Pausado" : s.equals("idle") ? "Ocioso" : s.equals("home") ? "Em casa" : s.equals("not_home") ? "Fora" : s.replace('_', ' ').substring(0, 1).toUpperCase(java.util.Locale.getDefault()) + s.replace('_', ' ').substring(1);
        }

        void renderHa(JSONObject data) {
            JSONObject ha = data.optJSONObject("ha"); JSONArray entities = ha == null ? null : ha.optJSONArray("entities"), listed = options.optJSONArray("items"); long now = android.os.SystemClock.elapsedRealtime(); ArrayList<JSONObject> rows = new ArrayList<JSONObject>();
            if (listed != null && listed.length() > 0) { for (int i = 0; i < listed.length() && rows.size() < 60; i++) { JSONObject it = listed.optJSONObject(i); if (it != null && it.optString("id").contains(".")) rows.add(it); } }
            else for (String id : options.optString("entities", "").split("[,;\\s]+")) if (id.contains(".") && rows.size() < 60) { JSONObject r = new JSONObject(); try { r.put("id", id); } catch (org.json.JSONException ignored) { } rows.add(r); }
            java.util.Iterator<java.util.Map.Entry<String, Long>> it = haBusy.entrySet().iterator(); while (it.hasNext()) if (now - it.next().getValue() > 1500) it.remove();
            float d = outer.activity.getResources().getDisplayMetrics().density; float wDp = (box.getWidth() - box.getPaddingLeft() - box.getPaddingRight()) / d, hDp = (box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d; boolean titled = options.optString("title", "").length() > 0;
            int cols = Math.max(1, (int)((wDp + 6) / 112)), fitRows = Math.max(1, (int)((hDp - (titled ? 28 : 0) + 6) / 72)); String key = String.valueOf(ha) + options + cols + fitRows + haBusy.keySet(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            if (titled) skyHeader(options.optString("title"), 0xff41bdf5); else if (caption.getContentDescription() == null) caption.setVisibility(GONE);
            if (rows.isEmpty()) { content.addView(outer.pageText("Configure entidades no PC", 13, 0xff91a8be, false)); return; }
            if (ha == null) { content.addView(outer.pageText("Carregando...", 13, 0xff91a8be, false)); return; }
            if (!ha.optBoolean("configured")) { content.addView(outer.pageText(ha.optString("error", "Configure o Home Assistant em Configurações › Geral"), 13, 0xff91a8be, false)); return; }
            LinearLayout line = null; int shown = 0;
            for (int i = 0; i < rows.size() && i < cols * fitRows; i++) { JSONObject row = rows.get(i); final String id = row.optString("id"); JSONObject e = null; if (entities != null) for (int j = 0; j < entities.length(); j++) { JSONObject x = entities.optJSONObject(j); if (x != null && id.equals(x.optString("id"))) { e = x; break; } }
                if (e == null) { e = new JSONObject(); try { e.put("id", id); e.put("state", "unknown"); e.put("name", id); } catch (org.json.JSONException ignored) { } }
                String dom = id.substring(0, id.indexOf('.')), st = e.optString("state"); boolean active = ",on,open,opening,unlocked,playing,home,cleaning,heat,cool,heat_cool,auto,detected,".contains("," + st + ","), canControl = (row.has("control") ? row.optBoolean("control") : options.optBoolean("control")) && ",light,switch,fan,input_boolean,automation,siren,humidifier,group,cover,media_player,lock,scene,script,".contains("," + dom + ",") && !st.equals("unavailable");
                if (i % cols == 0) { line = new LinearLayout(outer.activity); LayoutParams ls = new LayoutParams(-1, outer.activity.dp(66)); ls.topMargin = i == 0 ? 0 : outer.activity.dp(6); content.addView(line, ls); }
                LinearLayout tile = pill(12, active ? 0x24facc15 : 0x0dffffff, active ? 0x59facc15 : 0x12ffffff); tile.setOrientation(VERTICAL); tile.setGravity(Gravity.CENTER_VERTICAL); tile.setPadding(outer.activity.dp(9), outer.activity.dp(5), outer.activity.dp(9), outer.activity.dp(5)); if (st.equals("unavailable") || haBusy.containsKey(id)) tile.setPadding(outer.activity.dp(9), outer.activity.dp(5), outer.activity.dp(9), outer.activity.dp(5));
                int fg = active ? 0xfffde68a : 0xffedf5ff; if (row.optBoolean("showIcon", true)) { android.graphics.drawable.Drawable g = outer.activity.lucide(row.optString("icon", "").length() > 0 ? row.optString("icon") : "lucide:" + haIcon(dom, st, e.optString("deviceClass")), outer.activity.dp(20), active ? 0xfffde68a : 0xffc9d6e2); if (g != null) { android.widget.ImageView iv = new android.widget.ImageView(outer.activity); iv.setImageDrawable(g); tile.addView(iv, new LayoutParams(outer.activity.dp(22), outer.activity.dp(22))); } }
                if (row.optBoolean("showName", true)) { TextView nm = outer.pageText(row.optString("name", "").length() > 0 ? row.optString("name") : e.optString("name", id), 12, 0xff91a8be, false); nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.END); tile.addView(nm); }
                TextView stateText = outer.pageText(haState(e), 15, haBusy.containsKey(id) || st.equals("unavailable") ? 0xff6b7280 : fg, true); stateText.setSingleLine(true); stateText.setEllipsize(android.text.TextUtils.TruncateAt.END); tile.addView(stateText);
                LayoutParams tp = new LayoutParams(0, -1, 1); if (i % cols > 0) tp.leftMargin = outer.activity.dp(6); line.addView(tile, tp);
                if (canControl) { tile.setClickable(true); tile.setOnClickListener(new OnClickListener() { public void onClick(View v) { if (haBusy.containsKey(id)) return; haBusy.put(id, android.os.SystemClock.elapsedRealtime()); outer.activity.send("ha", id, "", null, null); contentKey = ""; if (outer.payload != null) refresh(outer.payload); } }); }
                shown++;
            }
            if (line != null) for (int pad = shown % cols; pad > 0 && pad < cols; pad++) { LayoutParams tp = new LayoutParams(0, -1, 1); tp.leftMargin = outer.activity.dp(6); line.addView(new View(outer.activity), tp); }
            if (!ha.isNull("error") && ha.optString("error").length() > 0) { TextView er = outer.pageText(ha.optString("error"), 12, 0xfff59e0b, false); content.addView(er); }
        }

        void mqArm(String id) { mqArmed = id; mqArmedAt = android.os.SystemClock.elapsedRealtime(); contentKey = ""; if (outer.payload != null) refresh(outer.payload); }

        void mqSend(JSONObject a, Double value) { mqArmed = ""; mqPending = Double.NaN; outer.activity.sendMqtt(pageId, widget.optString("id"), a.optString("id"), value); contentKey = ""; if (outer.payload != null) refresh(outer.payload); }

        boolean mqOn(Object v) { if (v instanceof JSONObject) v = ((JSONObject)v).opt("value"); if (v instanceof Boolean) return (Boolean)v; if (v instanceof Number) return ((Number)v).doubleValue() != 0; String s = v == null ? "" : String.valueOf(v).toLowerCase(java.util.Locale.US); return s.equals("on") || s.equals("true") || s.equals("1") || s.equals("yes") || s.equals("open") || s.equals("locked"); }

        void renderMqtt(JSONObject data) {
            if (mqDragging) return; if (mqArmed.length() > 0 && android.os.SystemClock.elapsedRealtime() - mqArmedAt > 4000) { mqArmed = ""; mqPending = Double.NaN; contentKey = ""; }
            JSONObject mqtt = data.optJSONObject("mqtt"), pushed = data.optJSONObject("pushed"), layout = data.optJSONObject("layout"); JSONArray defs = layout == null ? null : layout.optJSONArray("mqttActions"); long now = outer.nowMillis();
            String key = String.valueOf(mqtt) + String.valueOf(pushed) + String.valueOf(defs) + options + mqArmed + mqPending + now / 60000; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView last = skyHeader(options.optString("title", "").length() > 0 ? options.optString("title") : "MQTT", 0xff8a94a3); String state = mqtt == null ? "" : mqtt.optString("state", "off");
            if (mqtt != null && !mqtt.isNull("lastMessageAt") && mqtt.optLong("lastMessageAt") > 0) last.setText("há " + shortAge(now - mqtt.optLong("lastMessageAt")).replace("agora", "instantes"));
            LinearLayout line = new LinearLayout(outer.activity); line.setGravity(Gravity.CENTER_VERTICAL); LayoutParams ll = new LayoutParams(-1, -2); ll.topMargin = outer.activity.dp(4); content.addView(line, ll);
            View status = dot(state.equals("connected") ? 0xff22c55e : state.equals("connecting") ? 0xfff59e0b : state.equals("error") ? 0xffef4444 : 0xff6b7280, 10); ((LayoutParams)status.getLayoutParams()).rightMargin = outer.activity.dp(8); line.addView(status);
            String kind = mqtt == null ? "" : mqtt.optString("errorKind"); String text = mqtt == null ? "Carregando..." : state.equals("connected") ? "Conectado" : state.equals("connecting") ? "Conectando..." : state.equals("error") ? (kind.equals("dns") || kind.equals("refused") || kind.equals("timeout") ? "Sem rede até o broker" : kind.equals("tls") ? "Falha de TLS" : kind.equals("auth") ? "Usuário ou senha recusados" : kind.equals("config") ? "Configuração inválida" : "Erro de MQTT") : "Ligue o MQTT em Configurações › Geral › MQTT";
            line.addView(outer.pageText(text, 13, state.equals("connected") ? 0xffedf5ff : 0xff91a8be, false), new LayoutParams(0, -2, 1));
            for (String raw : options.optString("keys", "").split(",")) { String id = raw.trim(); if (id.length() == 0) continue; JSONObject item = pushed == null ? null : pushed.optJSONObject(id); Object v = item == null ? null : item.opt("data"); JSONObject obj = v instanceof JSONObject ? (JSONObject)v : null; Object value = obj != null ? first(obj, "value", "state", "status") : v;
                LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rs = new LayoutParams(-1, -2); rs.topMargin = outer.activity.dp(5); content.addView(row, rs);
                TextView k = outer.pageText(id, 14, 0xff91a8be, false); k.setSingleLine(true); k.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(k, new LayoutParams(0, -2, 1));
                if (value == null) { row.addView(outer.pageText("sem dados", 12, 0xff6b7280, false)); continue; }
                String unit = obj != null && !obj.isNull("unit") ? " " + obj.optString("unit") : ""; row.addView(outer.pageText(fmtValue(value) + unit, 14, levelColor(levelOf(obj == null ? "" : obj.optString("level"), value), 0xffedf5ff), true));
                if (item != null && item.optLong("at") > 0) { TextView age = outer.pageText(shortAge(now - item.optLong("at")), 11, 0xff6b7280, false); age.setPadding(outer.activity.dp(8), 0, 0, 0); row.addView(age); } }
            if (!options.optBoolean("control") || defs == null) return;
            String selected = "," + options.optString("actions", "").replace(" ", "") + ","; for (int i = 0; i < defs.length(); i++) { final JSONObject a = defs.optJSONObject(i); if (a == null || !selected.contains("," + a.optString("id") + ",")) continue; final String id = a.optString("id"); final boolean armed = mqArmed.equals(id), ask = !a.has("askFirst") || a.optBoolean("askFirst");
                String stateKey = a.optString("stateKey", ""); JSONObject item = stateKey.length() == 0 || pushed == null ? null : pushed.optJSONObject(stateKey); Object sv = item == null ? null : item.opt("data");
                LinearLayout row = pill(10, 0x0dffffff, armed ? 0xff38bdf8 : 0x14ffffff); row.setPadding(outer.activity.dp(10), outer.activity.dp(4), outer.activity.dp(10), outer.activity.dp(4)); LayoutParams rs = new LayoutParams(-1, outer.activity.dp(a.optString("kind").equals("slider") ? 50 : 46)); rs.topMargin = outer.activity.dp(6); content.addView(row, rs);
                if (a.optString("kind").equals("slider")) { JSONObject range = a.optJSONObject("range"); final double min = range == null ? 0 : range.optDouble("min", 0), max = range == null ? 100 : range.optDouble("max", 100), step = range == null || range.optDouble("step", 1) <= 0 ? 1 : range.optDouble("step", 1);
                    TextView nm = outer.pageText(a.optString("name", id), 13, 0xff91a8be, false); nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(nm, new LayoutParams(0, -2, 2));
                    final android.widget.SeekBar bar = new android.widget.SeekBar(outer.activity); final int steps = (int)Math.max(1, Math.min(1000, Math.round((max - min) / step))); bar.setMax(steps); double shownValue = !Double.isNaN(mqPending) && armed ? mqPending : sv instanceof JSONObject ? ((JSONObject)sv).optDouble("value", min) : sv instanceof Number ? ((Number)sv).doubleValue() : min; if (Double.isNaN(shownValue)) shownValue = min; bar.setProgress((int)Math.max(0, Math.min(steps, Math.round((shownValue - min) / step)))); row.addView(bar, new LayoutParams(0, -2, 3));
                    final TextView val = outer.pageText(String.format(java.util.Locale.US, step < 1 ? "%.2f" : "%.0f", shownValue), 13, 0xffedf5ff, true); val.setPadding(outer.activity.dp(6), 0, outer.activity.dp(6), 0); row.addView(val);
                    bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() { public void onProgressChanged(android.widget.SeekBar b, int p, boolean user) { if (user) val.setText(String.format(java.util.Locale.US, step < 1 ? "%.2f" : "%.0f", min + p * step)); } public void onStartTrackingTouch(android.widget.SeekBar b) { mqDragging = true; }
                        public void onStopTrackingTouch(android.widget.SeekBar b) { mqDragging = false; double v = min + b.getProgress() * step; if (ask) { mqPending = v; mqArm(id); } else mqSend(a, v); } });
                    if (armed && !Double.isNaN(mqPending)) { Button go = smallButton("Enviar", 0xff06080b); outer.activity.roundButton(go, 0xff38bdf8); go.setMinWidth(outer.activity.dp(64)); row.addView(go, new LayoutParams(-2, outer.activity.dp(34))); go.setOnClickListener(new OnClickListener() { public void onClick(View v) { mqSend(a, mqPending); } }); }
                    continue; }
                boolean toggle = a.optString("kind").equals("toggle"), on = toggle && sv != null && mqOn(sv); TextView nm = outer.pageText(a.optString("name", id), 14, 0xffedf5ff, true); nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(nm, new LayoutParams(0, -2, 1));
                if (toggle && on) outer.activity.background(row, outer.activity.shape(0x2422c55e, 0x8c22c55e)); TextView as = outer.pageText(armed ? "Toque de novo para enviar" : toggle ? (sv == null ? "-" : on ? "Ligado" : "Desligado") : "", 12, armed ? 0xff38bdf8 : on ? 0xff22c55e : 0xff91a8be, false); row.addView(as);
                row.setClickable(true); row.setOnClickListener(new OnClickListener() { public void onClick(View v) { if (ask && !armed) mqArm(id); else mqSend(a, null); } }); }
        }

        // obs: LIVE and REC pills with their timers, the current scene with the mic, and the scenes as buttons
        String obsDur(long ms) { long s = Math.max(0, ms / 1000); return (s >= 3600 ? s / 3600 + ":" : "") + String.format(java.util.Locale.US, "%02d:%02d", s / 60 % 60, s % 60); }

        void renderObsWidget(JSONObject data) {
            JSONObject obs = data.optJSONObject("obs"); long since = Math.max(0, outer.nowMillis() - data.optLong("epochMs", outer.nowMillis())); String key = String.valueOf(obs) + options + (outer.nowMillis() / 1000) + box.getHeight(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView sub = skyHeader("OBS", 0xffa78bfa); if (obs == null) { content.addView(outer.pageText("Carregando...", 13, 0xff91a8be, false)); return; }
            if (!obs.optBoolean("enabled")) { content.addView(outer.pageText("Ligue o OBS em Configurações › Geral", 13, 0xff91a8be, false)); return; }
            if (!obs.optBoolean("connected")) { content.addView(outer.pageText(obs.isNull("error") || obs.optString("error").length() == 0 ? "Conectando..." : obs.optString("error"), 13, 0xff91a8be, false)); return; }
            final boolean control = obs.optBoolean("control"); boolean paused = obs.optBoolean("recordPaused");
            LinearLayout top = new LinearLayout(outer.activity); LayoutParams ts = new LayoutParams(-1, outer.activity.dp(46)); ts.topMargin = outer.activity.dp(6); content.addView(top, ts);
            for (int i = 0; i < 2; i++) { final boolean live = i == 0; boolean on = live ? obs.optBoolean("streaming") : obs.optBoolean("recording"); long ms = live ? obs.optLong("streamMs") : obs.optLong("recordMs"); String label = live ? "LIVE" : paused ? "PAUSADO" : "REC";
                LinearLayout p = pill(12, on ? (live ? 0x33ef4444 : 0x29f43f5e) : 0x0dffffff, on ? (live ? 0x80ef4444 : 0x73f43f5e) : 0x12ffffff); p.setPadding(outer.activity.dp(6), 0, outer.activity.dp(4), 0);
                View led = dot(on ? 0xffef4444 : 0xff3f4651, 10); ((LayoutParams)led.getLayoutParams()).rightMargin = outer.activity.dp(6); p.addView(led); boolean wide = (box.getWidth() - box.getPaddingLeft() - box.getPaddingRight()) / outer.activity.getResources().getDisplayMetrics().density > 300; if (wide) p.addView(outer.pageText(label, 13, on ? 0xffffffff : 0xff91a8be, true), new LayoutParams(0, -2, 1));
                TextView dur = outer.pageText(on ? obsDur(ms + (paused && !live ? 0 : since)) : "off", wide ? 15 : 13, on ? 0xffffffff : 0xff91a8be, false); dur.setSingleLine(true); p.addView(dur, wide ? new LayoutParams(-2, -2) : new LayoutParams(0, -2, 1));
                LayoutParams pp = new LayoutParams(0, -1, 1); if (i > 0) pp.leftMargin = outer.activity.dp(6); top.addView(p, pp); if (control) { p.setClickable(true); p.setOnClickListener(new OnClickListener() { public void onClick(View v) { outer.activity.send("obs", "", live ? "stream" : "record", null, null); } }); } }
            LinearLayout sceneRow = new LinearLayout(outer.activity); sceneRow.setGravity(Gravity.CENTER_VERTICAL); LayoutParams ss = new LayoutParams(-1, -2); ss.topMargin = outer.activity.dp(8); content.addView(sceneRow, ss);
            sceneRow.addView(outer.pageText("Cena", 13, 0xff91a8be, false)); TextView cur = outer.pageText(obs.isNull("scene") ? "-" : obs.optString("scene"), 16, 0xffedf5ff, true); cur.setSingleLine(true); cur.setEllipsize(android.text.TextUtils.TruncateAt.END); cur.setPadding(outer.activity.dp(8), 0, 0, 0); sceneRow.addView(cur, new LayoutParams(0, -2, 1));
            if (!obs.isNull("micMuted")) { boolean muted = obs.optBoolean("micMuted"); android.graphics.drawable.Drawable g = outer.activity.lucide(muted ? "lucide:mic-off" : "lucide:mic", outer.activity.dp(20), muted ? 0xff9ca3af : 0xffedf5ff); if (g != null) { android.widget.ImageView mic = new android.widget.ImageView(outer.activity); mic.setImageDrawable(g); sceneRow.addView(mic, new LayoutParams(outer.activity.dp(26), outer.activity.dp(26))); if (control) { mic.setClickable(true); mic.setOnClickListener(new OnClickListener() { public void onClick(View v) { outer.activity.send("obs", "", "mic", null, null); } }); } } }
            JSONArray scenes = obs.optJSONArray("scenes"); if (options.has("scenes") && !options.optBoolean("scenes", true) || scenes == null) return; float d = outer.activity.getResources().getDisplayMetrics().density; int rowsFit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 130) / 44), cols = Math.max(1, (int)((box.getWidth() - box.getPaddingLeft() - box.getPaddingRight()) / d / 104)); LinearLayout line = null;
            for (int i = 0; i < Math.min(scenes.length(), rowsFit * cols); i++) { final String name = scenes.optString(i); if (i % cols == 0) { line = new LinearLayout(outer.activity); LayoutParams ls = new LayoutParams(-1, outer.activity.dp(38)); ls.topMargin = outer.activity.dp(6); content.addView(line, ls); } boolean now = name.equals(obs.optString("scene"));
                Button b = outer.activity.actionButton(name); b.setTextSize(13); b.setSingleLine(true); b.setEllipsize(android.text.TextUtils.TruncateAt.END); b.setMinHeight(outer.activity.dp(34)); b.setTextColor(0xffedf5ff); if (now) { b.setTypeface(null, android.graphics.Typeface.BOLD); outer.activity.background(b, outer.activity.shape(0x38a78bfa, 0x8ca78bfa)); }
                LayoutParams bp = new LayoutParams(0, -1, 1); if (i % cols > 0) bp.leftMargin = outer.activity.dp(6); line.addView(b, bp); if (control && !now) b.setOnClickListener(new OnClickListener() { public void onClick(View v) { outer.activity.send("obs", name, "scene", null, null); } }); }
        }

        String hourWord(int hour) { return PT_HOURS[hour % 12]; }

        String minuteWord(int m) { return m == 5 ? "cinco" : m == 10 ? "dez" : m == 15 ? "quinze" : m == 20 ? "vinte" : m == 25 ? "vinte e cinco" : "meia"; }

        // wordclock: the time in words to the nearest five minutes, the hour in the accent colour, today's date below
        void renderWordClock(JSONObject data) {
            java.util.Calendar c = java.util.Calendar.getInstance(outer.hostZone()); c.setTimeInMillis(outer.nowMillis());
            int total = c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE), r = Math.round(total / 5f) * 5, m = r % 60, hr = r / 60 % 24; boolean exact = r == total, over = total > r;
            String first, hourPart, before = "", after = "";
            if (m == 0) { if (hr == 0 || hr == 12) { hourPart = hr == 0 ? "meia-noite" : "meio-dia"; } else hourPart = hourWord(hr) + (hr % 12 == 1 ? " hora" : " horas"); }
            else if (m <= 30) { hourPart = hourWord(hr); after = " e " + minuteWord(m); }
            else { int next = (hr + 1) % 24; before = minuteWord(60 - m) + " para " + (next == 0 ? "a " : next == 12 ? "o " : next % 12 == 1 ? "a " : "as "); hourPart = next == 0 ? "meia-noite" : next == 12 ? "meio-dia" : hourWord(next); }
            first = (before.length() > 0 ? before : hourPart);
            String lead = exact ? (first.startsWith("uma") || first.startsWith("meio") || first.startsWith("meia-noite") ? "É" : "São") : over ? "Pouco depois de" : "Quase";
            java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("EEEE, d 'de' MMMM", new java.util.Locale("pt", "BR")); fmt.setTimeZone(outer.hostZone()); String date = fmt.format(c.getTime());
            float d = outer.activity.getResources().getDisplayMetrics().density; float side = Math.min(box.getWidth(), box.getHeight()) / d; int mainSize = (int)Math.max(22, Math.min(76, side * .15f));
            String key = lead + before + hourPart + after + date + mainSize; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews(); if (caption.getContentDescription() == null) caption.setVisibility(GONE);
            content.setGravity(Gravity.CENTER_VERTICAL); content.addView(outer.pageText(lead, (int)Math.max(12, Math.min(22, side * .06f)), 0xff91a8be, false), new LayoutParams(-1, -2));
            android.text.SpannableString words = new android.text.SpannableString(before + hourPart + after); int at = before.length(); words.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), at, at + hourPart.length(), 0); words.setSpan(new android.text.style.ForegroundColorSpan(outer.accent), at, at + hourPart.length(), 0);
            TextView main = outer.pageText("", mainSize, 0xffedf5ff, false); main.setText(words); main.setTypeface(outer.activity.light()); content.addView(main, new LayoutParams(-1, -2));
            TextView day = outer.pageText(date, (int)Math.max(11, Math.min(18, side * .05f)), 0xff91a8be, false); LayoutParams ds = new LayoutParams(-1, -2); ds.topMargin = outer.activity.dp(6); content.addView(day, ds);
        }

        // breathe: the ball and its count; one tap starts or stops
        void initBreathe() {
            content.removeAllViews(); if (caption.getContentDescription() == null) caption.setVisibility(GONE);
            content.addView(new Breathe(outer.activity, options.optString("pattern", "box"), outer.accent, outer.activity.getResources().getDisplayMetrics().density), new LayoutParams(-1, 0, 1));
        }

        void renderQuote(JSONObject data) {
            ArrayList<String[]> list = new ArrayList<String[]>(); for (String line : options.optString("quotes", "").split("\\n")) { line = line.trim(); if (line.length() == 0) continue; int i = line.lastIndexOf(" \u2014 "); list.add(i > 0 ? new String[] { line.substring(0, i), line.substring(i + 3) } : new String[] { line, "" }); }
            if (list.isEmpty()) for (String[] q : QUOTES) list.add(q);
            long mins = Math.max(1, options.optInt("minutes", 30)); int idx = (int)((outer.nowMillis() / (mins * 60000L) + quoteOffset) % list.size()); String[] q = list.get(idx);
            float d = outer.activity.getResources().getDisplayMetrics().density, h = box.getHeight() / d; float factor = q[0].length() < 40 ? 1.25f : q[0].length() < 80 ? 1f : .8f; int size = (int)Math.max(12, Math.min(26, factor * .075f * h));
            String key = q[0] + q[1] + size; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews(); if (caption.getContentDescription() == null) caption.setVisibility(GONE); content.setGravity(Gravity.CENTER_VERTICAL);
            TextView mark = outer.pageText("\u201C", (int)Math.max(26, Math.min(56, h * .2f)), outer.accent & 0x00ffffff | 0x2e000000, false); mark.setTypeface(android.graphics.Typeface.SERIF); mark.setIncludeFontPadding(false); content.addView(mark, new LayoutParams(-2, -2));
            TextView quote = outer.pageText(q[0], size, 0xffedf5ff, false); quote.setTypeface(android.graphics.Typeface.SERIF, android.graphics.Typeface.ITALIC); content.addView(quote, new LayoutParams(-1, -2));
            if (q[1].length() > 0) { TextView by = outer.pageText("\u2014 " + q[1], (int)Math.max(10, Math.min(14, h * .07f)), 0xff91a8be, false); LayoutParams bs = new LayoutParams(-1, -2); bs.topMargin = outer.activity.dp(4); content.addView(by, bs); }
            if (!insideStack) box.setOnClickListener(new OnClickListener() { public void onClick(View v) { quoteOffset++; contentKey = ""; if (outer.payload != null) refresh(outer.payload); } });
        }

        // water-intake: today's total against the goal, a bar and quick buttons; saved on the tablet, one total per day
        void renderWater(JSONObject data) {
            if (outer.hostEpoch <= 0) return; // the day comes from the PC's clock; before the first payload the tablet's zone would start a new day
            final android.content.SharedPreferences prefs = outer.activity.getSharedPreferences("widgets", 0); final String key = "water:" + pageId + "/" + widget.optString("id"), today = String.valueOf(dayStartOf(outer.nowMillis()));
            final int goal = Math.max(1, Math.min(20000, options.optInt("goalMl", 2000))); long interval = Math.max(0, Math.min(720, options.optInt("reminderMinutes", 0))) * 60000L;
            if (!today.equals(prefs.getString(key + ":day", ""))) prefs.edit().putString(key + ":day", today).putInt(key + ":total", 0).putLong(key + ":due", interval > 0 ? outer.nowMillis() + interval : 0).commit();
            int total = prefs.getInt(key + ":total", 0); long due = prefs.getLong(key + ":due", 0);
            if (interval > 0 && total < goal && due > 0 && outer.nowMillis() >= due) { prefs.edit().putLong(key + ":due", outer.nowMillis() + interval).commit(); Toast.makeText(outer.activity, "Hora de beber água", Toast.LENGTH_LONG).show(); }
            float d = outer.activity.getResources().getDisplayMetrics().density; int h = (int)(box.getHeight() / d);
            String state = total + "/" + goal + "/" + h; if (state.equals(contentKey)) return; contentKey = state; content.removeAllViews();
            final java.text.NumberFormat nf = java.text.NumberFormat.getIntegerInstance(new java.util.Locale("pt", "BR"));
            skyHeader("Água", 0xff38bdf8); TextView totalText = outer.pageText(nf.format(total) + " ml / " + nf.format(goal) + " ml", h < 120 || box.getWidth() / d < 300 ? 15 : 20, 0xffedf5ff, true); content.addView(totalText, new LayoutParams(-1, -2));
            LayoutParams bs = new LayoutParams(-1, outer.activity.dp(8)); bs.topMargin = outer.activity.dp(6); content.addView(new Bar(outer.activity, Math.min(1f, total / (float)goal), 0xff38bdf8), bs);
            LayoutParams rs = new LayoutParams(-1, -2); rs.topMargin = outer.activity.dp(4); content.addView(outer.pageText(nf.format(Math.max(0, goal - total)) + " ml restantes", 11, 0xff91a8be, false), rs);
            if (h < 110) return;
            LinearLayout row = new LinearLayout(outer.activity); LayoutParams ls = new LayoutParams(-1, outer.activity.dp(38)); ls.topMargin = outer.activity.dp(8); content.addView(row, ls);
            final int[] amounts = { 250, 500 };
            for (int i = 0; i < amounts.length; i++) { final int amount = amounts[i]; Button b = smallButton("+" + amount + " ml", 0xffedf5ff); LayoutParams bp = new LayoutParams(0, -1, 1); if (i > 0) bp.leftMargin = outer.activity.dp(6); row.addView(b, bp);
                b.setOnClickListener(new OnClickListener() { public void onClick(View v) { prefs.edit().putInt(key + ":total", prefs.getInt(key + ":total", 0) + amount).putLong(key + ":due", options.optInt("reminderMinutes", 0) > 0 ? outer.nowMillis() + Math.min(720, options.optInt("reminderMinutes", 0)) * 60000L : 0).commit(); contentKey = ""; if (outer.payload != null) refresh(outer.payload); } }); }
        }

        void renderMeetingTimer(JSONObject data) {
            final android.content.SharedPreferences prefs = outer.activity.getSharedPreferences("widgets", 0); final String key = "meeting-timer:" + options.optString("timerId", "default");
            long elapsed = prefs.getLong(key + ":elapsed", 0), started = prefs.getLong(key + ":started", 0); long now = outer.nowMillis(); if (started > now) started = 0; long ms = elapsed + (started > 0 ? now - started : 0); boolean running = started > 0, late = ms >= Math.max(1, options.optInt("minutes", 30)) * 60000L;
            String shape = "mt" + running; if (!shape.equals(contentKey) || meetingClock == null) { contentKey = shape; content.removeAllViews(); skyHeader(options.optString("title", "").length() > 0 ? options.optString("title") : "Timer de reunião", 0xff38bdf8);
                meetingClock = outer.pageText("0:00", 40, 0xffedf5ff, false); meetingClock.setTypeface(outer.activity.light()); meetingClock.setGravity(Gravity.CENTER); meetingClock.setIncludeFontPadding(false); bigText = meetingClock; scaleBig(.3f, 24, 56); content.addView(meetingClock, new LayoutParams(-1, 0, 1));
                LinearLayout row = new LinearLayout(outer.activity); LayoutParams ls = new LayoutParams(-1, outer.activity.dp(38)); content.addView(row, ls);
                Button go = smallButton(running ? "Pausar" : "Iniciar", 0xffedf5ff), reset = smallButton("Zerar", 0xffedf5ff); row.addView(go, new LayoutParams(0, -1, 1)); LayoutParams rp = new LayoutParams(0, -1, 1); rp.leftMargin = outer.activity.dp(6); row.addView(reset, rp);
                go.setOnClickListener(new OnClickListener() { public void onClick(View v) { long t = outer.nowMillis(), e = prefs.getLong(key + ":elapsed", 0), s = prefs.getLong(key + ":started", 0); if (s > 0 && s <= t) prefs.edit().putLong(key + ":elapsed", e + t - s).putLong(key + ":started", 0).commit(); else prefs.edit().putLong(key + ":started", t).commit(); contentKey = ""; if (outer.payload != null) refresh(outer.payload); } });
                reset.setOnClickListener(new OnClickListener() { public void onClick(View v) { prefs.edit().putLong(key + ":elapsed", 0).putLong(key + ":started", 0).commit(); contentKey = ""; if (outer.payload != null) refresh(outer.payload); } }); }
            meetingClock.setText(clock(ms / 1000)); meetingClock.setSingleLine(true); if (meetingClock.getText().length() > 5) meetingClock.setTextSize(Math.min(meetingClock.getTextSize() / outer.activity.getResources().getDisplayMetrics().density, 32)); meetingClock.setTextColor(late ? 0xffef4444 : outer.colors.get("text", 0xffeef2f6));
        }

        // focushistory: the last seven days of finished pomodoro focus steps, kept on the tablet
        String focusDay(long ms) { java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US); f.setTimeZone(outer.hostZone()); return f.format(new java.util.Date(ms)); }

        void addFocusMinutes(int minutes) {
            android.content.SharedPreferences prefs = outer.activity.getSharedPreferences("widgets", 0); try { JSONObject h = new JSONObject(prefs.getString("focus-history", "{}")); String k = focusDay(outer.nowMillis()); h.put(k, h.optInt(k, 0) + minutes); prefs.edit().putString("focus-history", h.toString()).commit(); } catch (org.json.JSONException ignored) { }
        }

        void renderFocusHistory(JSONObject data) {
            JSONObject h; try { h = new JSONObject(outer.activity.getSharedPreferences("widgets", 0).getString("focus-history", "{}")); } catch (org.json.JSONException e) { h = new JSONObject(); }
            int[] mins = new int[7]; String[] days = new String[7]; int sum = 0; java.text.SimpleDateFormat wd = new java.text.SimpleDateFormat("EEE", new java.util.Locale("pt", "BR")); wd.setTimeZone(outer.hostZone());
            for (int i = 0; i < 7; i++) { long ms = outer.nowMillis() - (6 - i) * 86400000L; mins[i] = h.optInt(focusDay(ms), 0); sum += mins[i]; days[i] = wd.format(new java.util.Date(ms)).replace(".", ""); if (box.getWidth() / outer.activity.getResources().getDisplayMetrics().density < 300) days[i] = days[i].substring(0, 1).toUpperCase(); }
            StringBuilder b = new StringBuilder(); for (int m : mins) b.append(m).append(','); String key = b.toString() + days[6] + box.getHeight(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView total = skyHeader(box.getWidth() / outer.activity.getResources().getDisplayMetrics().density < 300 ? "Foco" : "Histórico de foco", 0xffef4444); total.setText(sum + " min"); total.setTextColor(outer.colors.get("text", 0xffeef2f6));
            content.addView(new FocusLine(outer.activity, mins, days, 0xffef4444, outer.colors.get("mutedText", 0xff8a94a3), outer.colors.get("text", 0xffeef2f6), outer.activity.getResources().getDisplayMetrics().density), new LayoutParams(-1, 0, 1));
        }

        // ---- wave 8, after the original's W.hackernews, W.exchange, W.crypto, W.stocks and W.feeds: data the bridge fetches (or the agent keeps) and the tablet only draws
        String num(double v) {
            String s = Math.abs(v) >= 1000 ? String.format(new java.util.Locale("pt", "BR"), "%,.0f", v) : Math.abs(v) >= 10 ? String.format(new java.util.Locale("pt", "BR"), "%.2f", v) : new java.math.BigDecimal(v).round(new java.math.MathContext(4)).toPlainString().replace('.', ',');
            return s;
        }

        ArrayList<String> optionLines(String name, String[] fallback) {
            ArrayList<String> out = new ArrayList<String>(); Object raw = options.opt(name);
            if (raw instanceof JSONArray) { JSONArray a = (JSONArray)raw; for (int i = 0; i < a.length(); i++) if (a.optString(i).trim().length() > 0) out.add(a.optString(i).trim()); }
            else if (raw instanceof String) { for (String line : ((String)raw).split("\\n")) if (line.trim().length() > 0) out.add(line.trim()); }
            if (!(raw instanceof JSONArray) && !(raw instanceof String)) for (String f : fallback) out.add(f);
            return out;
        }

        TextView agoSub(TextView sub, long at) { sub.setText(at > 0 ? shortAge(outer.nowMillis() - at) : ""); return sub; }

        // hackernews: rank, title, and score, comments and site
        void renderHackerNews(JSONObject data) {
            JSONObject web = data.optJSONObject("web"), hn = web == null ? null : web.optJSONObject("hn"); JSONArray items = hn == null ? null : hn.optJSONArray("items");
            float d = outer.activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 30) / 40);
            String key = String.valueOf(hn) + fit + outer.nowMillis() / 60000; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView sub = skyHeader("Hacker News", 0xffff6600); if (hn != null) agoSub(sub, hn.optLong("at"));
            if (items == null || items.length() == 0) { content.addView(outer.pageText(hn == null ? "Carregando..." : "Sem notícias agora", 13, 0xff91a8be, false)); return; }
            for (int i = 0; i < Math.min(fit, items.length()); i++) { JSONObject it = items.optJSONObject(i); if (it == null) continue;
                LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rs = new LayoutParams(-1, outer.activity.dp(38)); rs.topMargin = outer.activity.dp(2); content.addView(row, rs);
                TextView rank = outer.pageText(String.valueOf(i + 1), 13, 0xffff6600, true); rank.setMinWidth(outer.activity.dp(22)); row.addView(rank);
                LinearLayout text = new LinearLayout(outer.activity); text.setOrientation(VERTICAL); row.addView(text, new LayoutParams(0, -2, 1));
                TextView title = outer.pageText(it.optString("t"), 14, 0xffedf5ff, false); title.setSingleLine(true); title.setEllipsize(android.text.TextUtils.TruncateAt.END); text.addView(title);
                TextView meta = outer.pageText("\u25B2 " + it.optInt("s") + " \u00B7 " + it.optInt("c") + " comentários \u00B7 " + it.optString("h"), 11, 0xff91a8be, false); meta.setSingleLine(true); meta.setEllipsize(android.text.TextUtils.TruncateAt.END); text.addView(meta); }
        }

        // exchange and crypto: a row per symbol with price, change and a small line
        void fxRows(JSONObject entry, int count) {
            JSONArray rows = entry == null ? null : entry.optJSONArray("rows"); boolean narrow = box.getWidth() / outer.activity.getResources().getDisplayMetrics().density < 260; float density = outer.activity.getResources().getDisplayMetrics().density;
            if (rows == null || rows.length() == 0) { content.addView(outer.pageText(entry == null ? "Carregando..." : "Cotações indisponíveis", 13, 0xff91a8be, false)); return; }
            for (int i = 0; i < Math.min(count, rows.length()); i++) { JSONObject r = rows.optJSONObject(i); if (r == null) continue; boolean hasPct = !r.isNull("p"); double pct = r.optDouble("p", 0); int color = pct >= 0 ? 0xff22c55e : 0xffef4444;
                LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rs = new LayoutParams(-1, outer.activity.dp(34)); rs.topMargin = outer.activity.dp(2); content.addView(row, rs);
                TextView name = outer.pageText(r.optString("s"), 14, 0xffedf5ff, true); name.setMinWidth(outer.activity.dp(narrow ? 44 : 56)); row.addView(name);
                TextView value = outer.pageText(num(r.optDouble("v")), 14, 0xffedf5ff, false); value.setSingleLine(true); row.addView(value, new LayoutParams(0, -2, 1));
                if (!narrow) { TextView chg = outer.pageText(hasPct ? (pct >= 0 ? "\u25B2 " : "\u25BC ") + String.format(new java.util.Locale("pt", "BR"), "%.2f%%", Math.abs(pct)) : "\u2014", 12, hasPct ? color : 0xff91a8be, true); chg.setGravity(Gravity.RIGHT); chg.setPadding(outer.activity.dp(6), 0, outer.activity.dp(6), 0); row.addView(chg); }
                JSONArray s = r.optJSONArray("series"); if (s != null && s.length() > 1) { float[] series = new float[s.length()]; for (int j = 0; j < series.length; j++) series[j] = (float)s.optDouble(j, 0); row.addView(new MiniLine(outer.activity, series, color, density), new LayoutParams(outer.activity.dp(narrow ? 44 : 64), outer.activity.dp(22))); } }
        }

        void renderExchange(JSONObject data) {
            String base = options.optString("base", "EUR").toUpperCase(java.util.Locale.US); if (base.length() == 0) base = "EUR"; ArrayList<String> syms = optionLines("symbols", new String[] { "TRY", "USD", "GBP" }); StringBuilder k = new StringBuilder("fx:" + base + ":");
            for (int i = 0; i < Math.min(8, syms.size()); i++) k.append(i > 0 ? "," : "").append(syms.get(i).toUpperCase(java.util.Locale.US));
            JSONObject web = data.optJSONObject("web"), entry = web == null ? null : web.optJSONObject(k.toString()); float d = outer.activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 30) / 36);
            String key = String.valueOf(entry) + fit + box.getWidth(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView sub = skyHeader("1 " + base, 0xff38bdf8); if (entry != null && entry.optString("date").length() > 0) sub.setText("BCE \u00B7 " + entry.optString("date")); fxRows(entry, fit);
        }

        void renderCrypto(JSONObject data) {
            String currency = options.optString("currency", "usd").toLowerCase(java.util.Locale.US); if (currency.length() == 0) currency = "usd"; ArrayList<String> coins = optionLines("coins", new String[] { "bitcoin", "ethereum", "solana" }); StringBuilder k = new StringBuilder("cg:" + currency + ":");
            for (int i = 0; i < Math.min(8, coins.size()); i++) k.append(i > 0 ? "," : "").append(coins.get(i).toLowerCase(java.util.Locale.US));
            JSONObject web = data.optJSONObject("web"), entry = web == null ? null : web.optJSONObject(k.toString()); float d = outer.activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 30) / 36);
            String key = String.valueOf(entry) + fit + box.getWidth(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView sub = skyHeader("Cripto", 0xfff59e0b); sub.setText(currency.toUpperCase(java.util.Locale.US) + " \u00B7 24 h \u00B7 7 d"); fxRows(entry, fit);
        }

        // stocks (list mode): name, price, change in percent and points, the whole row in the up or down colour
        void renderStocks(JSONObject data) {
            JSONObject st = data.optJSONObject("stocks"); JSONArray quotes = st == null ? null : st.optJSONArray("quotes"); boolean greenUp = "green-up".equals(options.optString("colours")); int up = greenUp ? 0xff22c55e : 0xffef4444, down = greenUp ? 0xffef4444 : 0xff22c55e;
            float d = outer.activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 30) / 34);
            String key = String.valueOf(st) + fit + greenUp; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView sub = skyHeader("Ações", 0xff38bdf8); if (quotes != null && quotes.length() > 0) sub.setText(!st.isNull("error") ? "Dados podem estar desatualizados" : "");
            if (quotes == null || quotes.length() == 0) { content.addView(outer.pageText(st == null || st.length() == 0 ? "Carregando..." : "Cotações indisponíveis", 13, 0xff91a8be, false)); return; }
            for (int i = 0; i < Math.min(fit, quotes.length()); i++) { JSONObject q = quotes.optJSONObject(i); if (q == null) continue; double pct = q.optDouble("changePct"), chg = q.optDouble("change"); int color = pct > 0 ? up : pct < 0 ? down : 0xff91a8be;
                LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rs = new LayoutParams(-1, outer.activity.dp(32)); rs.topMargin = outer.activity.dp(2); content.addView(row, rs);
                String name = q.optString("englishName").length() > 0 ? q.optString("englishName") : q.optString("name").length() > 0 ? q.optString("name") : q.optString("code");
                TextView n = outer.pageText(name, 14, color, true); n.setSingleLine(true); n.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(n, new LayoutParams(0, -2, 1));
                TextView price = outer.pageText(num(q.optDouble("price")), 14, color, false); price.setGravity(Gravity.RIGHT); price.setPadding(outer.activity.dp(8), 0, 0, 0); row.addView(price);
                TextView p = outer.pageText((pct > 0 ? "+" : "") + String.format(java.util.Locale.US, "%.2f%%", pct), 13, color, true); p.setGravity(Gravity.RIGHT); p.setMinWidth(outer.activity.dp(64)); row.addView(p);
                if (box.getWidth() / d >= 300) { TextView c = outer.pageText((chg > 0 ? "+" : "") + String.format(java.util.Locale.US, "%.2f", chg), 12, color, false); c.setGravity(Gravity.RIGHT); c.setMinWidth(outer.activity.dp(50)); row.addView(c); } }
        }

        // feeds: headlines from the PC's RSS list; a tap opens one on the PC when the widget allows it, and it stops looking unread
        boolean feedRead(String id) { return ("," + outer.activity.getSharedPreferences("widgets", 0).getString("feeds-read", "") + ",").contains("," + id + ","); }

        void markFeedRead(String id) {
            android.content.SharedPreferences prefs = outer.activity.getSharedPreferences("widgets", 0); String[] ids = prefs.getString("feeds-read", "").split(","); StringBuilder b = new StringBuilder(); int from = Math.max(0, ids.length - 499);
            for (int i = from; i < ids.length; i++) if (ids[i].length() > 0 && !ids[i].equals(id)) b.append(ids[i]).append(','); prefs.edit().putString("feeds-read", b.append(id).toString()).commit();
        }

        void renderFeeds(JSONObject data) {
            final JSONObject fd = data.optJSONObject("feeds"); JSONArray all = fd == null ? null : fd.optJSONArray("items"); String only = options.optString("feed", "").trim().toLowerCase(java.util.Locale.getDefault()), cat = options.optString("category", "").trim().toLowerCase(java.util.Locale.getDefault());
            boolean showSource = options.optBoolean("showSource", true), showTime = options.optBoolean("showTime", true); int lines = options.optInt("lines", 1); lines = lines == 2 || lines == 3 ? lines : 1; final boolean canOpen = options.optBoolean("open") && fd != null && fd.optBoolean("canOpen");
            ArrayList<JSONObject> items = new ArrayList<JSONObject>(); if (all != null) for (int i = 0; i < all.length() && items.size() < 60; i++) { JSONObject it = all.optJSONObject(i); if (it == null) continue; if (only.length() > 0 && !it.optString("source").toLowerCase(java.util.Locale.getDefault()).equals(only)) continue; if (cat.length() > 0 && !it.optString("category").toLowerCase(java.util.Locale.getDefault()).equals(cat)) continue; items.add(it); }
            String key = items.toString() + canOpen + lines + showSource + showTime + outer.nowMillis() / 60000 + box.getWidth(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            JSONArray errors = fd == null ? null : fd.optJSONArray("errors"); String title = options.has("title") && !options.isNull("title") ? options.optString("title") : "Notícias"; if (title.length() > 0) { TextView sub = skyHeader(title, 0xfff59e0b); if (errors != null && errors.length() > 0) sub.setText("!"); } else if (caption.getContentDescription() == null) caption.setVisibility(GONE);
            if (fd == null || fd.length() == 0) { content.addView(outer.pageText("Carregando...", 13, 0xff91a8be, false)); return; }
            if (items.isEmpty()) { content.addView(outer.pageText(errors != null && errors.length() > 0 ? errors.optString(0) : all != null && all.length() > 0 ? "Nenhuma notícia deste feed" : "Adicione feeds nas configurações do PC", 13, 0xff91a8be, false)); return; }
            long now = outer.nowMillis();
            for (final JSONObject it : items) { final String id = it.optString("id"); final boolean link = it.optBoolean("openable") && canOpen, read = feedRead(id);
                LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(outer.activity.dp(8), outer.activity.dp(5), outer.activity.dp(8), outer.activity.dp(5)); if (link && !read) outer.activity.background(row, outer.activity.shape(0x1af59e0b, 0)); LayoutParams rs = new LayoutParams(-1, -2); rs.topMargin = outer.activity.dp(3); content.addView(row, rs);
                LinearLayout text = new LinearLayout(outer.activity); text.setOrientation(VERTICAL); row.addView(text, new LayoutParams(0, -2, 1));
                TextView t = outer.pageText(it.optString("title"), 14, link && read ? 0xff91a8be : 0xffedf5ff, false); if (lines == 1) t.setSingleLine(true); else t.setMaxLines(lines); t.setEllipsize(android.text.TextUtils.TruncateAt.END); text.addView(t);
                StringBuilder meta = new StringBuilder(); if (showSource && it.optString("source").length() > 0) meta.append(it.optString("source")); if (showTime && it.optLong("published") > 0) meta.append(meta.length() > 0 ? " \u00B7 " : "").append(shortAge(now - it.optLong("published")));
                if (meta.length() > 0) { TextView m = outer.pageText(meta.toString(), 11, 0xff91a8be, false); m.setSingleLine(true); m.setEllipsize(android.text.TextUtils.TruncateAt.END); text.addView(m); }
                if (it.optBoolean("openable")) { row.setClickable(true); row.setOnClickListener(new OnClickListener() { public void onClick(View v) {
                    if (!canOpen) { Toast.makeText(outer.activity, "Ative \"Abrir no PC\" nas opções do widget", Toast.LENGTH_LONG).show(); return; }
                    outer.activity.send("feeds", id, "open", null, null); markFeedRead(id); Toast.makeText(outer.activity, "Abrindo no PC", Toast.LENGTH_SHORT).show(); contentKey = ""; if (outer.payload != null) refresh(outer.payload); } }); } }
        }

        // ---- wave 9, after the original's W.command, W.rules, W.chargecare, W.pcswitch and W.apps. The app console is not drawn yet.
        String hostName(JSONObject data) { Object h = data.opt("host"); return h instanceof JSONObject ? ((JSONObject)h).optString("name", ((JSONObject)h).optString("hostname", "")) : h == null || h == JSONObject.NULL ? "" : String.valueOf(h); }

        void renderApps(JSONObject data) {
            String key = "apps" + box.getHeight(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            skyHeader(options.optString("title", "").length() > 0 ? options.optString("title") : "Apps", 0xff38bdf8); content.addView(outer.pageText("A lista de apps só existe no macOS por enquanto", 13, 0xff91a8be, false));
        }

        void renderPcSwitch(JSONObject data) {
            String name = hostName(data); String key = "pcs" + name + box.getHeight(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            if (options.optString("title", "x").length() > 0) skyHeader(options.optString("title", "").length() > 0 ? options.optString("title") : "Computadores", 0xff38bdf8);
            LinearLayout pc = pill(10, 0x1438bdf8, 0x8038bdf8); pc.setPadding(outer.activity.dp(12), 0, outer.activity.dp(12), 0); LayoutParams ps = new LayoutParams(-1, outer.activity.dp(40)); ps.topMargin = outer.activity.dp(6); content.addView(pc, ps);
            pc.addView(outer.pageText(name.length() > 0 ? name : "Este computador", 14, 0xffedf5ff, true), new LayoutParams(0, -2, 1)); ((TextView)pc.getChildAt(0)).setSingleLine(true); ((TextView)pc.getChildAt(0)).setEllipsize(android.text.TextUtils.TruncateAt.END);
            content.addView(outer.pageText("Cabo USB conectado: o painel usa este computador", 11, 0xff91a8be, false), new LayoutParams(-1, -2));
        }

        // command: the output of a command the PC runs (the agent keeps it fresh); a tap runs it now
        void renderCommand(JSONObject data) {
            JSONObject all = data.optJSONObject("commands"), res = all == null ? null : all.optJSONObject(pageId + "/" + widget.optString("id")); long at = res == null ? 0 : res.optLong("at");
            String key = String.valueOf(res) + outer.nowMillis() / 1000 + box.getHeight(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            skyHeader(options.optString("title", "").length() > 0 ? options.optString("title") : "Comando", 0xff38bdf8);
            String out = res == null ? "…" : res.optString("output"); if (res != null && out.length() == 0) out = res.optBoolean("running") ? "Executando..." : "Sem saída"; boolean big = res != null && out.length() <= 14 && out.indexOf('\n') < 0 && out.length() > 0;
            TextView text = outer.pageText(out, big ? 34 : 12, res != null && !res.optBoolean("ok", true) ? 0xfff87171 : 0xffedf5ff, big); text.setTypeface(big ? outer.activity.light() : android.graphics.Typeface.MONOSPACE); if (big) text.setGravity(Gravity.CENTER); content.addView(text, new LayoutParams(-1, 0, 1));
            if (res != null && at > 0) { TextView foot = outer.pageText((res.optBoolean("running") ? "atualizando · " : "") + shortAge(outer.nowMillis() - at) + (res.optDouble("durationMs") > 0 ? " · " + Math.round(res.optDouble("durationMs")) + " ms" : ""), 11, 0xff91a8be, false); content.addView(foot, new LayoutParams(-1, -2)); }
            if (!insideStack) box.setOnClickListener(new OnClickListener() { public void onClick(View v) { outer.activity.send("command", pageId + "/" + widget.optString("id"), "run", null, null); } });
        }

        // rules: the PC's automation rules, the ones that hold now first, and a button that pauses them all for an hour
        void renderRules(JSONObject data) {
            JSONObject rules = data.optJSONObject("rules"); JSONArray list = rules == null ? null : rules.optJSONArray("list"), active = rules == null ? null : rules.optJSONArray("active"); long until = rules == null || rules.isNull("pausedUntil") ? 0 : rules.optLong("pausedUntil"); final boolean paused = until > outer.nowMillis();
            float d = outer.activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 80) / 34);
            String key = String.valueOf(rules) + paused + fit; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            LinearLayout head = new LinearLayout(outer.activity); head.setGravity(Gravity.CENTER_VERTICAL); if (caption.getContentDescription() == null) caption.setVisibility(GONE); content.addView(head, new LayoutParams(-1, -2));
            TextView title = outer.pageText((options.optString("title", "").length() > 0 ? options.optString("title") : "Regras").toUpperCase(java.util.Locale.getDefault()), 11, outer.colors.get("title", 0xff22c55e), true); head.addView(title, new LayoutParams(0, -2, 1));
            if (rules == null) { content.addView(outer.pageText("Carregando...", 13, 0xff91a8be, false)); return; }
            TextView pause = outer.pageText(paused ? "Retomar" : "Pausar 1 h", 12, 0xffedf5ff, true); pause.setPadding(outer.activity.dp(10), outer.activity.dp(4), outer.activity.dp(10), outer.activity.dp(4)); outer.activity.background(pause, outer.activity.shape(0x14ffffff, 0)); pause.setClickable(true); head.addView(pause);
            pause.setOnClickListener(new OnClickListener() { public void onClick(View v) { outer.activity.send("rules", "", paused ? "resume" : "pause", null, null); } });
            if (list == null || list.length() == 0) { content.addView(outer.pageText("Adicione regras nas configurações do PC", 12, 0xff91a8be, false)); return; }
            if (paused) { java.text.SimpleDateFormat hm = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()); hm.setTimeZone(outer.hostZone()); content.addView(outer.pageText("Pausadas até " + hm.format(new java.util.Date(until)), 11, 0xfff59e0b, false), new LayoutParams(-1, -2)); }
            java.util.HashSet<String> on = new java.util.HashSet<String>(); if (active != null) for (int j = 0; j < active.length(); j++) on.add(active.optString(j));
            ArrayList<JSONObject> sorted = new ArrayList<JSONObject>(), rest = new ArrayList<JSONObject>();
            for (int i = 0; i < list.length(); i++) { JSONObject r = list.optJSONObject(i); if (r == null) continue; if (on.contains(r.optString("id"))) sorted.add(r); else rest.add(r); }
            sorted.addAll(rest);
            for (int i = 0; i < Math.min(fit, sorted.size()); i++) { JSONObject r = sorted.get(i); boolean lit = on.contains(r.optString("id")) && !paused;
                LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(outer.activity.dp(8), 0, outer.activity.dp(8), 0); outer.activity.background(row, outer.activity.shape(lit ? 0x1a22c55e : 0x09ffffff, 0)); LayoutParams rs = new LayoutParams(-1, outer.activity.dp(30)); rs.topMargin = outer.activity.dp(4); content.addView(row, rs);
                TextView name = outer.pageText(r.optString("name").length() > 0 ? r.optString("name") : r.optString("when"), 14, lit ? 0xffedf5ff : 0xff91a8be, false); name.setSingleLine(true); name.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(name, new LayoutParams(0, -2, 1));
                row.addView(dot(lit ? 0xff22c55e : 0xff3f4651, 8)); }
        }

        void renderChargeCare(JSONObject data) {
            JSONObject ch = data.optJSONObject("charge"); boolean enabled = ch != null && ch.optBoolean("enabled"); int min = ch == null ? 50 : ch.optInt("min", 50), max = ch == null ? 80 : ch.optInt("max", 80);
            android.content.Intent b = outer.activity.registerReceiver(null, new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)); if (b == null) return;
            int level = b.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) * 100 / Math.max(1, b.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100)); boolean plugged = b.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0; float temp = b.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
            if (careRing == null) { content.removeAllViews(); skyHeader("Cuidado da bateria", 0xff22c55e); careRing = ringIn(content, 0xff22c55e); careText = outer.pageText("", 11, 0xff91a8be, false); careText.setGravity(Gravity.CENTER); content.addView(careText, new LayoutParams(-1, -2)); }
            int color = level <= 20 ? 0xffef4444 : enabled && level > max ? 0xfff59e0b : plugged ? 0xff22c55e : outer.accent;
            careRing.band(enabled ? min : -1, enabled ? max : -1); careRing.set(Math.max(0, level), color, level < 0 ? "—" : String.valueOf(level), level < 0 ? "" : "%", -1);
            careText.setText(!enabled ? "Cuidado desligado" + (temp > 0 ? " · " + Math.round(temp) + "°C" : "") : plugged ? "Carrega até " + max + "%" + (level >= max ? " · desliga logo" : "") : "Volta a carregar em " + min + "%");
        }
}
