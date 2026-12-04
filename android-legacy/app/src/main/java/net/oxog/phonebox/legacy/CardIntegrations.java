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

abstract class CardIntegrations extends CardWeb {

        String llsTok(JSONObject d, String name) { if (d.isNull(name)) return "—"; double n = d.optDouble(name); return n >= 1e6 ? String.format(java.util.Locale.US, "%.1fM", n / 1e6) : n >= 1e3 ? String.format(java.util.Locale.US, "%.1fk", n / 1e3) : String.valueOf(Math.round(n)); }

        void renderLlamaSwap(JSONObject data) {
            JSONObject d = data.optJSONObject("llamaswap"); long tickAt = android.os.SystemClock.elapsedRealtime(); String raw = String.valueOf(d); if (!raw.equals(llsRaw)) { llsRaw = raw; llsAt = tickAt; }
            JSONArray reqs = d == null ? null : d.optJSONArray("inflightRequests"); int n = d == null ? 0 : d.optInt("inflight"); long plus = tickAt - llsAt;
            String key = raw + (reqs != null && reqs.length() > 0 ? plus / 1000 : 0) + "|" + outer.nowMillis() / 60000 + "|" + box.getHeight(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            LinearLayout head = new LinearLayout(outer.activity); head.setGravity(Gravity.CENTER_VERTICAL); content.addView(head, new LayoutParams(-1, -2));
            head.addView(outer.pageText("LLAMA-SWAP", 11, outer.colors.get("title", 0xff7d9c85), true), new LayoutParams(0, -2, 1));
            boolean up = d != null && d.optBoolean("connected");
            if (up) { View st = dot(n > 0 ? 0xfff59e0b : 0xff10b981, 7); ((LayoutParams)st.getLayoutParams()).rightMargin = outer.activity.dp(6); head.addView(st); head.addView(outer.pageText(d.optString("version", ""), 11, 0xff91a8be, false)); }
            if (d == null || d.length() == 0) { content.addView(outer.pageText("Carregando...", 13, 0xff91a8be, false)); return; }
            if (!d.optBoolean("configured", true)) { content.addView(outer.pageText("Defina o endereço do servidor nas configurações do PC", 12, 0xff91a8be, false)); return; }
            if (!up) { content.addView(outer.pageText(d.optString("error", "").length() > 0 ? "llama-swap está offline" : "Carregando...", 13, 0xff91a8be, false)); return; }
            JSONArray models = d.optJSONArray("loadedModels");
            for (int i = 0; models != null && i < models.length(); i++) { TextView m = outer.pageText(models.optString(i), 13, 0xffedf5ff, true); m.setSingleLine(true); m.setEllipsize(android.text.TextUtils.TruncateAt.END); content.addView(m, new LayoutParams(-1, -2)); }
            ArrayList<JSONObject> list = new ArrayList<JSONObject>(); for (int i = 0; reqs != null && i < reqs.length(); i++) { JSONObject r = reqs.optJSONObject(i); if (r != null) list.add(r); }
            java.util.Collections.sort(list, new java.util.Comparator<JSONObject>() { public int compare(JSONObject a, JSONObject b) { return b.optLong("elapsedMs") > a.optLong("elapsedMs") ? 1 : b.optLong("elapsedMs") < a.optLong("elapsedMs") ? -1 : 0; } });
            LinearLayout hero = new LinearLayout(outer.activity); hero.setGravity(Gravity.CENTER_VERTICAL); LayoutParams hs = new LayoutParams(-1, -2); hs.topMargin = outer.activity.dp(6); content.addView(hero, hs);
            hero.addView(outer.pageText("Em andamento", 12, 0xff91a8be, true), new LayoutParams(0, -2, 1)); hero.addView(outer.pageText(String.valueOf(n), 26, 0xffedf5ff, true));
            if (!list.isEmpty()) { TextView oldest = outer.pageText("  " + (list.get(0).optLong("elapsedMs") + plus) / 1000 + "s", 12, 0xff91a8be, true); hero.addView(oldest); }
            for (int i = 0; i < Math.min(3, list.size()); i++) { JSONObject r = list.get(i);
                LinearLayout row = new LinearLayout(outer.activity); content.addView(row, new LayoutParams(-1, -2));
                TextView name = outer.pageText(r.optString("model", r.optString("id")), 12, 0xffedf5ff, false); name.setSingleLine(true); name.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(name, new LayoutParams(0, -2, 1));
                row.addView(outer.pageText((r.optLong("elapsedMs") + plus) / 1000 + "s", 12, 0xff91a8be, true)); }
            if (n > 3) content.addView(outer.pageText("+" + (n - 3), 11, 0xff91a8be, true), new LayoutParams(-1, -2));
            content.addView(new View(outer.activity), new LayoutParams(-1, 0, 1));
            LinearLayout today = new LinearLayout(outer.activity); content.addView(today, new LayoutParams(-1, -2));
            today.addView(outer.pageText("Hoje", 12, 0xff91a8be, false), new LayoutParams(0, -2, 1)); today.addView(outer.pageText((d.isNull("todayRequests") ? "—" : String.valueOf(d.optInt("todayRequests"))) + " req · " + llsTok(d, "todayInputTokens") + " ent / " + llsTok(d, "todayOutputTokens") + " saí", 12, 0xffedf5ff, false));
            LinearLayout foot = new LinearLayout(outer.activity); LayoutParams fs = new LayoutParams(-1, -2); fs.topMargin = outer.activity.dp(6); content.addView(foot, fs);
            LinearLayout speed = new LinearLayout(outer.activity); speed.setOrientation(LinearLayout.VERTICAL); speed.addView(outer.pageText("VELOCIDADE", 10, 0xff91a8be, true)); speed.addView(outer.pageText(d.isNull("genTps") ? "—" : String.format(java.util.Locale.US, "%.1f tok/s", d.optDouble("genTps")), 16, 0xffedf5ff, true)); foot.addView(speed, new LayoutParams(0, -2, 1));
            LinearLayout lastReq = new LinearLayout(outer.activity); lastReq.setOrientation(LinearLayout.VERTICAL); lastReq.addView(outer.pageText("ÚLTIMA REQUISIÇÃO", 10, 0xff91a8be, true));
            String age = d.isNull("lastRequestAt") ? "—" : shortAge(outer.nowMillis() - d.optLong("lastRequestAt")); lastReq.addView(outer.pageText(age.equals("agora") || age.equals("—") ? age : age + " atrás", 12, 0xffedf5ff, true)); foot.addView(lastReq, new LayoutParams(0, -2, 1));
        }

        void initLyrics() {
            content.removeAllViews(); LinearLayout head = new LinearLayout(outer.activity); head.setGravity(Gravity.CENTER_VERTICAL); content.addView(head, new LayoutParams(-1, -2));
            head.addView(outer.pageText((options.optString("title", "").length() > 0 ? options.optString("title") : "Letras").toUpperCase(java.util.Locale.getDefault()), 11, outer.colors.get("title", 0xffa78bfa), true), new LayoutParams(0, -2, 1)); head.addView(outer.pageText("LRCLIB", 9, 0xff91a8be, false));
            lyNote = outer.pageText("", 12, 0xff91a8be, false); lyNote.setGravity(Gravity.CENTER); content.addView(lyNote, new LayoutParams(-1, -2));
            lyScroll = new android.widget.ScrollView(outer.activity); lyScroll.setVerticalScrollBarEnabled(false); lyList = new LinearLayout(outer.activity); lyList.setOrientation(LinearLayout.VERTICAL); lyScroll.addView(lyList, new android.widget.FrameLayout.LayoutParams(-1, -2)); content.addView(lyScroll, new LayoutParams(-1, 0, 1));
        }

        void lyricsNote(String text) { lyList.removeAllViews(); lyRows.clear(); lyTimes = new long[0]; lyScroll.setVisibility(GONE); lyNote.setText(text); lyNote.setVisibility(VISIBLE); lyNote.setLayoutParams(new LayoutParams(-1, -2)); }

        int lyOffset(String app) {
            int general = Math.max(-5000, Math.min(5000, options.optInt("offset", 0))); JSONArray per = options.optJSONArray("playerOffsets");
            for (int i = 0; per != null && i < per.length(); i++) { String s = per.optString(i); int at = s.lastIndexOf('='); if (at < 1 || !s.substring(0, at).trim().equalsIgnoreCase(app.trim())) continue; try { return Math.max(-5000, Math.min(5000, Integer.parseInt(s.substring(at + 1).trim()))); } catch (NumberFormatException blank) { /* "Spotify=" keeps the general offset */ } }
            return general;
        }

        void renderLyrics(JSONObject data) {
            if (lyList == null) return;
            if (box.getHeight() > 0) { int want = Math.max(outer.activity.dp(60), box.getHeight() - box.getPaddingTop() - box.getPaddingBottom() - outer.activity.dp(34)); if (lyScroll.getLayoutParams() == null || lyScroll.getLayoutParams().height != want) lyScroll.setLayoutParams(new LayoutParams(-1, want)); } // the card sits in a scroller, so a weight would not bound the list
            JSONObject ly = data.optJSONObject("lyrics"), m = ly == null ? null : ly.optJSONObject("media"), items = ly == null ? null : ly.optJSONObject("items"), res = items == null ? null : items.optJSONObject(pageId + "/" + widget.optString("id"));
            String status = res == null ? "loading" : res.optString("status", "loading"), plain = res == null ? "" : res.optString("plain", ""); JSONArray lines = res == null ? null : res.optJSONArray("lines"); int count = lines == null ? 0 : lines.length();
            boolean timed = count > 0 && m != null && m.optLong("durMs") > 0, instrumental = res != null && res.optBoolean("instrumental");
            String key = status + "|" + (res == null ? "" : res.optString("title") + "|" + res.optString("artist")) + "|" + count + "|" + plain.length() + "|" + timed + "|" + instrumental + "|" + box.getHeight(); if (!key.equals(lyKey)) { lyKey = key; lyShown = -2;
                if (!status.equals("ok")) lyricsNote(status.equals("off") ? "Ative \"Buscar letras no LRCLIB\" neste widget nas configurações do PC" : status.equals("idle") ? "Nada tocando" : status.equals("notfound") ? "Letra não encontrada" : status.equals("error") ? "Não foi possível buscar a letra" : "Buscando letras...");
                else if (instrumental && count == 0) lyricsNote("Faixa instrumental");
                else if (count == 0 && plain.trim().length() == 0) lyricsNote("Letra não encontrada");
                else { lyList.removeAllViews(); lyRows.clear(); lyScroll.setVisibility(VISIBLE); lyScroll.scrollTo(0, 0); int pad = timed ? box.getHeight() / 2 : 0; lyList.setPadding(0, pad, 0, pad);
                    float hdp = box.getHeight() / outer.activity.getResources().getDisplayMetrics().density; int size = timed ? (int)Math.max(14, Math.min(24, hdp * .09)) : 14; lyTimes = new long[timed ? count : 0];
                    if (count > 0) for (int i = 0; i < count; i++) { JSONArray l = lines.optJSONArray(i); String text = l == null ? "" : l.optString(1, ""); if (timed && l != null) lyTimes[i] = l.optLong(0);
                        TextView row = outer.pageText(text.length() > 0 ? text : timed ? "..." : " ", size, timed ? 0x52ffffff : 0xffedf5ff, timed); row.setPadding(0, outer.activity.dp(3), 0, outer.activity.dp(3)); lyList.addView(row, new LayoutParams(-1, -2)); lyRows.add(row); }
                    else { String[] all = plain.split("\n"); for (int i = 0; i < all.length; i++) { TextView row = outer.pageText(all[i].trim().length() > 0 ? all[i].trim() : " ", size, 0xffedf5ff, false); lyList.addView(row, new LayoutParams(-1, -2)); } }
                    lyNote.setText(timed ? "" : count > 0 ? "Sem posição do player: a letra não acompanha a música" : "Letra sem tempo"); lyNote.setVisibility(timed ? GONE : VISIBLE); lyNote.setLayoutParams(new LayoutParams(-1, -2)); } }
            if (timed && lyRows.size() > 0) followLyrics(m);
        }

        void followLyrics(JSONObject m) {
            long now = android.os.SystemClock.elapsedRealtime(), pos = m.optLong("posMs"); String track = m.optString("app") + "|" + m.optString("title") + "|" + m.optLong("durMs"); if (pos != lySample || !track.equals(lyTrack)) { lySample = pos; lySampleAt = now; lyTrack = track; }
            long at = pos + (m.optBoolean("playing") ? now - lySampleAt : 0) + lyOffset(m.optString("app")); int idx = -1; for (int i = lyTimes.length - 1; i >= 0; i--) if (lyTimes[i] <= at) { idx = i; break; }
            if (idx == lyShown) return; lyShown = idx;
            for (int i = 0; i < lyRows.size(); i++) lyRows.get(i).setTextColor(i == idx ? outer.colors.get("text", 0xffeef2f6) : i < idx ? 0x33ffffff : 0x52ffffff);
            final TextView row = lyRows.get(Math.max(0, idx)); lyScroll.post(new Runnable() { public void run() { if (row.getHeight() == 0) { lyShown = -2; return; } lyScroll.smoothScrollTo(0, Math.max(0, row.getTop() - lyScroll.getHeight() / 2 + row.getHeight() / 2)); } });
        }

        void initSpectrum() {
            content.removeAllViews(); if (options.optString("title", "").length() > 0) skyHeader(options.optString("title"), 0xff2dd4bf);
            int color = 0xff2dd4bf; try { color = android.graphics.Color.parseColor(options.optString("color", "#2dd4bf")); } catch (IllegalArgumentException ignored) { }
            specBars = new SpectrumBars(outer.activity, (int)Math.round(options.optDouble("bars", 24)), options.optString("style", "classic"), color, options.optBoolean("segments", true), options.optBoolean("peaks", true), options.optString("falloff", "normal"), outer.activity.getResources().getDisplayMetrics().density);
            content.addView(specBars, new LayoutParams(-1, 0, 1)); specMsg = outer.pageText("Aguardando áudio...", 12, 0xff91a8be, false); specMsg.setGravity(Gravity.CENTER); content.addView(specMsg, new LayoutParams(-1, -2));
        }

        void feedSpectrum(JSONObject s) {
            if (type.equals("stack")) { if (stackChild != null) stackChild.feedSpectrum(s); return; }
            if (specBars == null) return; JSONArray b = s == null ? null : s.optJSONArray("b"); if (b != null) specBars.feed(b);
            specMsg.setText(s != null && !s.optBoolean("shown", true) ? "Salve a página para ver o espectro" : s != null && !s.optBoolean("active", true) ? "Captura de áudio indisponível" : "Aguardando áudio..."); specMsg.setVisibility(b == null || !s.optBoolean("shown", true) || !s.optBoolean("active", true) ? VISIBLE : GONE);
        }

        void renderSpectrum(JSONObject data) { feedSpectrum(data.optJSONObject("spectrum")); }

        int rowsFit(int chromeDp, int rowDp) { float d = outer.activity.getResources().getDisplayMetrics().density; return Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - chromeDp) / rowDp); }

        TextView ellipsized(TextView t) { t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END); return t; }

        int nameColor(String name) { int h = 7; for (int i = 0; i < name.length(); i++) h = h * 31 + name.charAt(i); return android.graphics.Color.HSVToColor(new float[] { (h & 0x7fffffff) % 360, 0.45f, 0.72f }); }

        String firstLetter(String name) { String s = name.trim(); return s.length() == 0 ? "?" : new String(Character.toChars(s.codePointAt(0))).toUpperCase(java.util.Locale.getDefault()); }

        // a round avatar: the initial on a colour taken from the name; ring > 0 draws a 2 dp ring of that colour (who is speaking, who is playing)
        void addAvatar(LinearLayout row, String name, int sizeDp, int ring) {
            TextView v = outer.pageText(firstLetter(name), sizeDp >= 30 ? 14 : 11, 0xff06080b, true); v.setGravity(Gravity.CENTER);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); g.setShape(android.graphics.drawable.GradientDrawable.OVAL); g.setColor(nameColor(name)); if (ring != 0) g.setStroke(outer.activity.dp(2), ring); outer.activity.background(v, g);
            LayoutParams ls = new LayoutParams(outer.activity.dp(sizeDp), outer.activity.dp(sizeDp)); ls.rightMargin = outer.activity.dp(8); row.addView(v, ls);
        }

        // "agora" / "h\u00e1 3 min" for something that happened ms ago
        String agoText(long ms) { String age = shortAge(ms); return age.equals("agora") ? "agora" : "h\u00e1 " + age; }

        void gone(String text) { content.addView(outer.pageText(text, 13, 0xff91a8be, false)); }

        void rerender() { contentKey = ""; if (outer.payload != null) refresh(outer.payload); }


        // discord: the voice channel you are in, who is there, mute / deafen / input mode / leave, the voice channels to join and notifications
        boolean dcCan(JSONObject dc, String op) {
            JSONArray ops = dc.optJSONArray("ops"); if (ops == null || !options.optBoolean("control")) return false;
            for (int i = 0; i < ops.length(); i++) if (op.equals(ops.optString(i))) return true;
            return false;
        }

        View dcButton(String icon, String fallback, boolean on, boolean enabled, final String op) {
            int fg = !enabled ? 0xff5b6472 : on ? 0xfff87171 : 0xffedf5ff;
            LinearLayout b = pill(10, on ? 0x33ef4444 : 0x14ffffff, on ? 0x80ef4444 : 0x1fffffff); b.setGravity(Gravity.CENTER);
            android.graphics.drawable.Drawable g = outer.activity.lucide(icon, outer.activity.dp(18), fg);
            if (g != null) { android.widget.ImageView iv = new android.widget.ImageView(outer.activity); iv.setImageDrawable(g); b.addView(iv, new LayoutParams(outer.activity.dp(18), outer.activity.dp(18))); } else b.addView(outer.pageText(fallback, 12, fg, true));
            b.setContentDescription(op);
            if (enabled) b.setOnClickListener(new OnClickListener() { public void onClick(View v) { outer.activity.send("discord", "", op, null, null); } });
            return b;
        }

        void renderDiscord(JSONObject data) {
            JSONObject dc = data.optJSONObject("discord"); int fit = rowsFit(110, 30); boolean control = options.optBoolean("control");
            String key = String.valueOf(dc) + dcOpen + fit + control; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            skyHeader("Discord", 0xff5865f2);
            if (dc == null || dc.length() == 0) { gone("Carregando..."); return; }
            if (!dc.optBoolean("enabled")) { gone("Ative o Discord em Configura\u00e7\u00f5es > Geral no PC"); return; }
            if (!dc.optBoolean("connected")) { gone(dc.optString("error").length() > 0 ? dc.optString("error") : "Conectando..."); return; }
            final String here = dc.optString("channelId"); boolean inCall = here.length() > 0; String mode = dc.optString("inputMode");
            LinearLayout top = new LinearLayout(outer.activity); top.setGravity(Gravity.CENTER_VERTICAL); content.addView(top, new LayoutParams(-1, outer.activity.dp(42)));
            LinearLayout names = new LinearLayout(outer.activity); names.setOrientation(VERTICAL); top.addView(names, new LayoutParams(0, -2, 1));
            names.addView(ellipsized(outer.pageText(inCall ? dc.optString("channelName") : "Fora de canal", 15, 0xffedf5ff, true)));
            if (dc.optString("channelKind").length() > 0) names.addView(ellipsized(outer.pageText(dc.optString("channelKind"), 11, 0xff91a8be, false)));
            String[][] buttons = { { "mute", "lucide:mic-off", "M" }, { "deafen", "lucide:headphone-off", "S" }, { "inputmode", "lucide:hand", "PTT" }, { "leave", "lucide:phone-off", "X" } };
            for (int i = 0; i < buttons.length; i++) {
                String op = buttons[i][0]; if (op.equals("inputmode") && mode.length() == 0 || op.equals("leave") && !inCall) continue;
                boolean on = op.equals("mute") ? dc.optBoolean("muted") : op.equals("deafen") ? dc.optBoolean("deafened") : op.equals("inputmode") && mode.equals("PUSH_TO_TALK");
                String icon = op.equals("mute") && !on ? "lucide:mic" : op.equals("deafen") && !on ? "lucide:headphones" : op.equals("leave") ? "lucide:phone-off" : buttons[i][1];
                LayoutParams bs = new LayoutParams(outer.activity.dp(38), outer.activity.dp(36)); bs.leftMargin = outer.activity.dp(6); top.addView(dcButton(icon, buttons[i][2], on, dcCan(dc, op), op), bs);
            }
            if (mode.equals("PUSH_TO_TALK") && !dc.optBoolean("pttKey")) content.addView(outer.pageText("Pressione para falar sem tecla definida: ningu\u00e9m ouve voc\u00ea", 11, 0xfff59e0b, false), new LayoutParams(-1, -2));
            int left = fit; JSONArray members = dc.optJSONArray("members");
            if (inCall && members != null) {
                int shown = Math.min(members.length(), Math.max(1, left / 2));
                for (int i = 0; i < shown; i++) { JSONObject m = members.optJSONObject(i); if (m == null) continue; boolean deaf = m.optBoolean("deafened"), mute = m.optBoolean("muted");
                    LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rs = new LayoutParams(-1, outer.activity.dp(30)); rs.topMargin = outer.activity.dp(2); content.addView(row, rs);
                    addAvatar(row, m.optString("name"), 24, m.optBoolean("speaking") ? 0xff22c55e : 0);
                    row.addView(ellipsized(outer.pageText(m.optString("name"), 14, deaf || mute ? 0xff91a8be : 0xffedf5ff, false)), new LayoutParams(0, -2, 1));
                    if (deaf || mute) row.addView(outer.pageText(deaf ? "surdo" : "mudo", 11, 0xfff87171, false)); }
                left -= shown + (members.length() > shown ? 1 : 0);
                if (members.length() > shown) content.addView(outer.pageText("+" + (members.length() - shown), 11, 0xff91a8be, false), new LayoutParams(-1, -2));
            }
            JSONArray channels = dc.optJSONArray("channels");
            if (options.optBoolean("channels", true) && channels != null && channels.length() > 0 && left > 0) {
                java.util.LinkedHashMap<String, ArrayList<JSONObject>> servers = new java.util.LinkedHashMap<String, ArrayList<JSONObject>>();
                for (int i = 0; i < channels.length(); i++) { JSONObject c = channels.optJSONObject(i); if (c == null) continue; String gid = c.optString("guildId").length() > 0 ? c.optString("guildId") : c.optString("guild"); if (!servers.containsKey(gid)) servers.put(gid, new ArrayList<JSONObject>()); servers.get(gid).add(c); }
                for (java.util.Map.Entry<String, ArrayList<JSONObject>> e : servers.entrySet()) {
                    if (left <= 0) break; final String gid = e.getKey(); ArrayList<JSONObject> list = e.getValue(); boolean hasHere = false; for (JSONObject c : list) if (c.optString("id").equals(here)) hasHere = true;
                    final boolean open = dcOpen.contains("o:" + gid) || hasHere && !dcOpen.contains("c:" + gid); String gname = list.get(0).optString("guild").length() > 0 ? list.get(0).optString("guild") : "Outro servidor";
                    LinearLayout head = new LinearLayout(outer.activity); head.setGravity(Gravity.CENTER_VERTICAL); head.setPadding(outer.activity.dp(6), 0, outer.activity.dp(6), 0); outer.activity.background(head, outer.activity.shape(hasHere ? 0x1a5865f2 : 0x09ffffff, 0)); LayoutParams hs = new LayoutParams(-1, outer.activity.dp(30)); hs.topMargin = outer.activity.dp(3); content.addView(head, hs); left--;
                    addAvatar(head, gname, 24, 0); head.addView(ellipsized(outer.pageText(gname, 13, 0xffedf5ff, true)), new LayoutParams(0, -2, 1)); head.addView(outer.pageText(list.size() + (list.size() == 1 ? " canal" : " canais") + (open ? "  \u25B2" : "  \u25BC"), 11, 0xff91a8be, false));
                    head.setOnClickListener(new OnClickListener() { public void onClick(View v) { if (open) { dcOpen.remove("o:" + gid); dcOpen.add("c:" + gid); } else { dcOpen.add("o:" + gid); dcOpen.remove("c:" + gid); } rerender(); } });
                    if (!open) continue;
                    for (JSONObject c : list) { if (left <= 0) break; final String id = c.optString("id"); boolean cur = id.equals(here); boolean canJoin = dcCan(dc, "join") && !cur;
                        LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(outer.activity.dp(18), 0, outer.activity.dp(6), 0); LayoutParams rs = new LayoutParams(-1, outer.activity.dp(28)); content.addView(row, rs); left--;
                        row.addView(ellipsized(outer.pageText(c.optString("name"), 13, cur ? 0xff22c55e : canJoin ? 0xffedf5ff : 0xff91a8be, cur)), new LayoutParams(0, -2, 1));
                        JSONArray people = c.optJSONArray("people"); if (people != null && people.length() > 0) row.addView(outer.pageText(String.valueOf(people.length()), 11, 0xff91a8be, false));
                        if (canJoin) row.setOnClickListener(new OnClickListener() { public void onClick(View v) { outer.activity.send("discord", id, "join", null, null); } }); }
                }
            }
            JSONArray notes = dc.optJSONArray("notifications");
            if (options.optBoolean("notifications", true) && notes != null && notes.length() > 0 && left > 0) {
                for (int i = 0; i < Math.min(Math.min(3, left), notes.length()); i++) { JSONObject n = notes.optJSONObject(i); if (n == null) continue;
                    LinearLayout line = new LinearLayout(outer.activity); line.setOrientation(VERTICAL); line.setPadding(outer.activity.dp(8), outer.activity.dp(2), outer.activity.dp(8), outer.activity.dp(2)); outer.activity.background(line, outer.activity.shape(0x09ffffff, 0)); LayoutParams ls = new LayoutParams(-1, -2); ls.topMargin = outer.activity.dp(3); content.addView(line, ls);
                    line.addView(ellipsized(outer.pageText(n.optString("title"), 12, 0xffedf5ff, true))); line.addView(ellipsized(outer.pageText(n.optString("body"), 11, 0xff91a8be, false))); }
            }
        }

        // discord-bar: the channel you are in as a bar; it hides while you are in none (unless "autoHide" is off)
        void renderDiscordBar(JSONObject data) {
            JSONObject dc = data.optJSONObject("discord"); final String here = dc == null ? "" : dc.optString("channelId"); boolean ready = dc != null && dc.optBoolean("enabled") && dc.optBoolean("connected"), inCall = ready && here.length() > 0;
            boolean hide = dc != null && dc.length() > 0 && !inCall && options.optBoolean("autoHide", true) && !insideStack; box.setVisibility(hide ? View.INVISIBLE : View.VISIBLE);
            float d = outer.activity.getResources().getDisplayMetrics().density; boolean wide = box.getWidth() / d >= 300; boolean control = options.optBoolean("control");
            String key = String.valueOf(dc) + wide + control + hide; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews(); if (hide) return;
            if (!inCall) { gone(dc == null || dc.length() == 0 ? "Carregando..." : !dc.optBoolean("enabled") ? "Ative o Discord em Configura\u00e7\u00f5es > Geral no PC" : !dc.optBoolean("connected") ? (dc.optString("error").length() > 0 ? dc.optString("error") : "Conectando...") : "Fora de canal"); return; }
            String guild = ""; JSONArray channels = dc.optJSONArray("channels"); if (channels != null) for (int i = 0; i < channels.length(); i++) { JSONObject c = channels.optJSONObject(i); if (c != null && here.equals(c.optString("id"))) guild = c.optString("guild"); }
            LinearLayout bar = new LinearLayout(outer.activity); bar.setGravity(Gravity.CENTER_VERTICAL); content.addView(bar, new LayoutParams(-1, -1));
            LinearLayout names = new LinearLayout(outer.activity); names.setOrientation(VERTICAL); bar.addView(names, new LayoutParams(0, -2, 1));
            names.addView(ellipsized(outer.pageText(dc.optString("channelName"), 15, 0xffedf5ff, true))); if (guild.length() > 0) names.addView(ellipsized(outer.pageText(guild, 11, 0xff91a8be, false)));
            JSONArray members = dc.optJSONArray("members");
            if (wide && members != null) { LinearLayout stack = new LinearLayout(outer.activity); stack.setGravity(Gravity.CENTER_VERTICAL);
                for (int i = 0; i < Math.min(5, members.length()); i++) { JSONObject m = members.optJSONObject(i); if (m != null) addAvatar(stack, m.optString("name"), 26, m.optBoolean("speaking") ? 0xff22c55e : 0); }
                if (members.length() > 5) stack.addView(outer.pageText("+" + (members.length() - 5), 11, 0xff91a8be, false)); bar.addView(stack, new LayoutParams(-2, -2)); }
            String[][] buttons = { { "mute", "M" }, { "deafen", "S" }, { "leave", "X" } };
            for (int i = 0; i < buttons.length; i++) { String op = buttons[i][0]; boolean on = op.equals("mute") ? dc.optBoolean("muted") : op.equals("deafen") && dc.optBoolean("deafened");
                String icon = op.equals("mute") ? (on ? "lucide:mic-off" : "lucide:mic") : op.equals("deafen") ? (on ? "lucide:headphone-off" : "lucide:headphones") : "lucide:phone-off";
                LayoutParams bs = new LayoutParams(outer.activity.dp(38), outer.activity.dp(36)); bs.leftMargin = outer.activity.dp(6); bar.addView(dcButton(icon, buttons[i][1], on, dcCan(dc, op), op), bs); }
        }


        // steam: friends' presence; a coloured circle with the initial stands in for the avatar
        String steamLabel(JSONObject f) {
            String game = f.optString("game"); int st = f.optInt("state", -1); long off = f.optLong("lastLogoff");
            if (game.length() > 0) return "Jogando " + game;
            if (st > 0) { switch (st) { case 1: return "Online"; case 2: return "Ocupado"; case 3: return "Ausente"; case 4: return "Soneca"; case 5: return "Quer trocar"; case 6: return "Quer jogar"; default: return "Online"; } }
            if (off > 0) { String age = agoText(outer.nowMillis() - off * 1000L); return age.equals("agora") ? "Visto agora" : "Visto " + age; }
            return st == 0 ? "Offline" : "?";
        }

        void renderSteam(JSONObject data) {
            JSONObject st = data.optJSONObject("steam"); boolean offline = options.optBoolean("offline"); int fit = rowsFit(60, 36);
            String key = String.valueOf(st) + offline + fit + outer.nowMillis() / 60000; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView sub = skyHeader("Steam", 0xff66c0f4); JSONArray all = st == null ? null : st.optJSONArray("friends");
            if (st == null || st.length() == 0) { gone("Carregando..."); return; }
            if (!st.optBoolean("enabled")) { gone("Ative o Steam em Configura\u00e7\u00f5es > Geral no PC"); return; }
            if (!st.optBoolean("connected") && (all == null || all.length() == 0)) { gone(st.optString("error").length() > 0 ? st.optString("error") : "Conectando..."); return; }
            sub.setText(st.optInt("online") + "/" + st.optInt("total") + " online");
            if (st.optString("error").length() > 0) content.addView(outer.pageText(st.optString("error"), 11, 0xfff59e0b, false), new LayoutParams(-1, -2));
            ArrayList<JSONObject> friends = new ArrayList<JSONObject>(); if (all != null) for (int i = 0; i < all.length(); i++) { JSONObject f = all.optJSONObject(i); if (f != null && (offline || f.optInt("state", -1) > 0)) friends.add(f); }
            java.util.Collections.sort(friends, new java.util.Comparator<JSONObject>() { public int compare(JSONObject a, JSONObject b) { int ga = a.optString("game").length() > 0 ? 0 : 1, gb = b.optString("game").length() > 0 ? 0 : 1; return ga != gb ? ga - gb : a.optString("name").compareToIgnoreCase(b.optString("name")); } });
            if (st.optInt("total") == 0) { gone("Nenhum amigo encontrado"); return; }
            if (all == null || all.length() == 0) { gone("Nenhum amigo vis\u00edvel"); return; }
            if (friends.isEmpty()) { gone("Ningu\u00e9m online agora"); return; }
            for (int i = 0; i < Math.min(fit, friends.size()); i++) { JSONObject f = friends.get(i); boolean playing = f.optString("game").length() > 0, online = f.optInt("state", -1) > 0; int tone = playing ? 0xff90ba3c : online ? 0xff66c0f4 : 0xff6b7280;
                LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rs = new LayoutParams(-1, outer.activity.dp(36)); rs.topMargin = outer.activity.dp(2); content.addView(row, rs);
                addAvatar(row, f.optString("name"), 28, tone);
                LinearLayout text = new LinearLayout(outer.activity); text.setOrientation(VERTICAL); row.addView(text, new LayoutParams(0, -2, 1));
                text.addView(ellipsized(outer.pageText(f.optString("name"), 14, online ? 0xffedf5ff : 0xff91a8be, false))); text.addView(ellipsized(outer.pageText(steamLabel(f), 11, playing ? 0xff90ba3c : 0xff91a8be, false))); }
        }

        // steam-activity: a short history of friends coming online, going offline and starting games
        void renderSteamActivity(JSONObject data) {
            JSONObject st = data.optJSONObject("steam"); int fit = rowsFit(60, 36); String key = String.valueOf(st) + fit + outer.nowMillis() / 60000; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView sub = skyHeader("Atividade Steam", 0xff66c0f4); JSONArray events = st == null ? null : st.optJSONArray("activity");
            if (st == null || st.length() == 0) { gone("Carregando..."); return; }
            if (!st.optBoolean("enabled")) { gone("Ative o Steam em Configura\u00e7\u00f5es > Geral no PC"); return; }
            if (!st.optBoolean("connected") && (events == null || events.length() == 0)) { gone(st.optString("error").length() > 0 ? st.optString("error") : "Conectando..."); return; }
            sub.setText(String.valueOf(events == null ? 0 : events.length()));
            if (st.optString("error").length() > 0) content.addView(outer.pageText(st.optString("error"), 11, 0xfff59e0b, false), new LayoutParams(-1, -2));
            if (events == null || events.length() == 0) { gone("Sem atividade recente"); return; }
            for (int i = 0; i < Math.min(fit, events.length()); i++) { JSONObject e = events.optJSONObject(i); if (e == null) continue; String kind = e.optString("kind"); long at = e.optLong("at");
                LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rs = new LayoutParams(-1, outer.activity.dp(36)); rs.topMargin = outer.activity.dp(2); content.addView(row, rs);
                addAvatar(row, e.optString("name"), 28, kind.equals("playing") ? 0xff90ba3c : 0);
                LinearLayout text = new LinearLayout(outer.activity); text.setOrientation(VERTICAL); row.addView(text, new LayoutParams(0, -2, 1));
                text.addView(ellipsized(outer.pageText(e.optString("name").length() > 0 ? e.optString("name") : "Usu\u00e1rio", 14, 0xffedf5ff, true)));
                text.addView(ellipsized(outer.pageText(kind.equals("playing") ? "Jogando " + e.optString("game") : kind.equals("offline") ? "Ficou offline" : "Ficou online", 11, 0xff91a8be, false)));
                if (at > 0) row.addView(outer.pageText(agoText(outer.nowMillis() - at), 11, 0xff91a8be, false)); }
        }

        // steam-library: the installed games (favourites first), what updates, the one being played; with "allowLaunch" a tap starts a game (two taps with "confirm", the default)
        void renderSteamLibrary(JSONObject data) {
            JSONObject lib = data.optJSONObject("steamLibrary"); JSONArray games = lib == null ? null : lib.optJSONArray("games"); final boolean canLaunch = options.optBoolean("allowLaunch") && !insideStack, confirm = options.optBoolean("confirm", true); boolean only = options.optBoolean("onlyFavorites");
            int limit = Math.max(1, Math.min(60, options.optInt("limit", 8))), fit = rowsFit(60, 46); String running = lib == null ? "" : lib.optString("running");
            String key = String.valueOf(lib) + options.opt("favorites") + only + limit + fit + canLaunch + slArmed; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView sub = skyHeader(options.optString("title", "").length() > 0 ? options.optString("title") : "Biblioteca Steam", 0xff66c0f4);
            if (lib == null || lib.length() == 0) { gone("Carregando..."); return; }
            if (!lib.optBoolean("enabled")) { gone("Biblioteca Steam desativada"); return; }
            if (!lib.optBoolean("found")) { gone("Steam n\u00e3o encontrado neste computador"); return; }
            if (games == null || games.length() == 0) { gone(lib.optString("error").length() > 0 ? "N\u00e3o foi poss\u00edvel ler a biblioteca" : "Nenhum jogo instalado"); return; }
            sub.setText(String.valueOf(games.length()));
            ArrayList<String> favs = new ArrayList<String>(); Object raw = options.opt("favorites"); if (raw instanceof JSONArray) for (int i = 0; i < ((JSONArray)raw).length(); i++) favs.add(((JSONArray)raw).optString(i));
            ArrayList<JSONObject> picked = new ArrayList<JSONObject>(), rest = new ArrayList<JSONObject>();
            for (String f : favs) for (int i = 0; i < games.length(); i++) { JSONObject g = games.optJSONObject(i); if (g != null && f.equals(g.optString("id")) && !picked.contains(g)) picked.add(g); }
            if (!only) for (int i = 0; i < games.length(); i++) { JSONObject g = games.optJSONObject(i); if (g != null && !picked.contains(g)) rest.add(g); }
            picked.addAll(rest); if (picked.isEmpty()) { gone("Nenhum dos favoritos est\u00e1 instalado"); return; }
            for (int i = 0; i < Math.min(Math.min(limit, fit), picked.size()); i++) { final JSONObject g = picked.get(i); final String id = g.optString("id"), name = g.optString("name"); final boolean isRunning = id.equals(running), armed = id.equals(slArmed); String state = g.optString("state"); boolean progress = !g.isNull("progress") && !state.equals("ready");
                int pct = (int)Math.round(g.optDouble("progress", 0) * 100);
                String status = armed ? "Toque de novo para iniciar" : isRunning ? "Jogando agora" : state.equals("updating") ? (progress ? "Atualizando " + pct + "%" : "Atualizando") : state.equals("paused") ? (progress ? "Pausado " + pct + "%" : "Pausado") : state.equals("update") ? "Na fila" : "";
                LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(outer.activity.dp(6), 0, outer.activity.dp(6), 0); outer.activity.background(row, outer.activity.shape(armed ? 0x2266c0f4 : isRunning ? 0x1a22c55e : 0x09ffffff, 0)); LayoutParams rs = new LayoutParams(-1, outer.activity.dp(42)); rs.topMargin = outer.activity.dp(3); content.addView(row, rs);
                String[] words = name.trim().split("[\\s:._\\-\u2013]+"); String ini = firstLetter(words[0]) + (words.length > 1 && words[1].length() > 0 ? firstLetter(words[1]) : "");
                TextView cover = outer.pageText(ini, 12, 0xff06080b, true); cover.setGravity(Gravity.CENTER); outer.activity.background(cover, outer.activity.shape(nameColor(name), 0)); LayoutParams cs = new LayoutParams(outer.activity.dp(32), outer.activity.dp(32)); cs.rightMargin = outer.activity.dp(8); row.addView(cover, cs);
                LinearLayout text = new LinearLayout(outer.activity); text.setOrientation(VERTICAL); row.addView(text, new LayoutParams(0, -2, 1));
                text.addView(ellipsized(outer.pageText(name, 14, 0xffedf5ff, isRunning)));
                if (status.length() > 0) text.addView(ellipsized(outer.pageText(status, 11, isRunning ? 0xff22c55e : 0xff91a8be, false)));
                if (progress) { LayoutParams bs = new LayoutParams(-1, outer.activity.dp(4)); bs.topMargin = outer.activity.dp(2); text.addView(new Bar(outer.activity, (float)Math.max(0, Math.min(1, g.optDouble("progress", 0))), 0xff66c0f4), bs); }
                row.setOnClickListener(new OnClickListener() { public void onClick(View v) {
                    if (!canLaunch) { android.widget.Toast.makeText(outer.activity, "Ative \"Permitir que o painel inicie jogos\" no widget", android.widget.Toast.LENGTH_SHORT).show(); return; }
                    if (isRunning) { android.widget.Toast.makeText(outer.activity, name + " j\u00e1 est\u00e1 em execu\u00e7\u00e3o", android.widget.Toast.LENGTH_SHORT).show(); return; }
                    if (!confirm || id.equals(slArmed)) { slArmed = ""; android.widget.Toast.makeText(outer.activity, "Iniciando " + name, android.widget.Toast.LENGTH_SHORT).show(); outer.activity.send("steam-launch", pageId + "/" + widget.optString("id") + "#" + id, "start", null, null); rerender(); return; }
                    slArmed = id; rerender(); box.postDelayed(new Runnable() { public void run() { if (id.equals(slArmed)) { slArmed = ""; rerender(); } } }, 4000);
                } });
            }
        }

        // ---- wave 10 part C, after the original's W.guba and W.hadash. The Home Assistant dashboard is a web page the tablet cannot show, so hadash only says so.
        // guba: the latest posts of the East Money stock forum for the widget's code; the bridge fetches them (the tablet never goes online)
        void renderGuba(JSONObject data) {
            String code = options.optString("code", "002317").trim(); if (code.length() == 0) code = "002317"; int count = Math.max(1, Math.min(15, options.optInt("count", 10)));
            JSONObject all = data.optJSONObject("guba"), g = all == null ? null : all.optJSONObject(code); JSONArray posts = g == null ? null : g.optJSONArray("posts");
            float d = outer.activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 30) / 40);
            String key = code + count + String.valueOf(g) + fit + outer.nowMillis() / 60000; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView sub = skyHeader("Fórum de ações · " + code, 0xff38bdf8);
            if (!code.matches("[0-9]{6}")) { content.addView(outer.pageText("Código de ação inválido", 13, 0xff91a8be, false)); return; }
            if (posts == null || posts.length() == 0) { content.addView(outer.pageText(g != null && g.optBoolean("failed") ? "Fórum indisponível agora" : "Carregando...", 13, 0xff91a8be, false)); return; }
            long at = g.optLong("updated"); String time = at > 0 ? new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(new java.util.Date(at)) : "";
            sub.setText(g.optBoolean("stale") ? (time.length() > 0 ? time + " · " : "") + "desatualizado" : time);
            for (int i = 0; i < Math.min(Math.min(fit, count), posts.length()); i++) { JSONObject p = posts.optJSONObject(i); if (p == null) continue;
                LinearLayout row = new LinearLayout(outer.activity); row.setOrientation(VERTICAL); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rs = new LayoutParams(-1, outer.activity.dp(38)); rs.topMargin = outer.activity.dp(2); content.addView(row, rs);
                TextView title = outer.pageText(p.optString("title"), 14, 0xffedf5ff, false); title.setSingleLine(true); title.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(title);
                String when = p.optString("time"); when = when.length() >= 16 ? when.substring(5, 16) : when; // "11-23 22:35"
                String author = p.optString("author"); if (author.length() > 10) author = author.substring(0, 10);
                TextView meta = outer.pageText(author + " · " + when + " · " + p.optInt("reads") + " leituras · " + p.optInt("comments") + " comentários", 11, 0xff91a8be, false); meta.setSingleLine(true); meta.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(meta); }
        }

        // hadash: the original opens the Home Assistant web dashboard in a frame, which Android 2.3 cannot do; the entities themselves are the "ha" widget
        void renderHaDash(JSONObject data) {
            String path = options.optString("dashboard", "").trim(); if (path.length() == 0) path = "lovelace"; if (path.length() > 40) path = path.substring(0, 40);
            String key = "hadash" + path + box.getHeight(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            skyHeader("Home Assistant", 0xff38bdf8);
            content.addView(outer.pageText("O painel \"" + path + "\" é uma página web e não abre neste tablet", 13, 0xffedf5ff, false), new LayoutParams(-1, -2));
            content.addView(outer.pageText("Para ver e controlar entidades, use o widget de entidades do Home Assistant", 12, 0xff91a8be, false), new LayoutParams(-1, -2));
        }

        void showPicture(String b64, String key, boolean contain, String caption, String message, boolean fade) {
            int h = Math.max(outer.activity.dp(40), box.getHeight() - box.getPaddingTop() - box.getPaddingBottom() - (caption != null && caption.length() > 0 ? outer.activity.dp(22) : 0));
            if (picView == null) { content.removeAllViews(); picView = new android.widget.ImageView(outer.activity); picView.setAdjustViewBounds(false); content.addView(picView, new LayoutParams(-1, h)); picText = outer.pageText("", 13, 0xff91a8be, false); picText.setGravity(Gravity.CENTER); content.addView(picText, new LayoutParams(-1, -2)); }
            LayoutParams lp = (LayoutParams)picView.getLayoutParams(); if (lp.height != h) { lp.height = h; picView.setLayoutParams(lp); }
            picView.setScaleType(contain ? android.widget.ImageView.ScaleType.FIT_CENTER : android.widget.ImageView.ScaleType.CENTER_CROP);
            if (b64 == null || b64.length() == 0) { if (picBitmap != null) { picView.setImageDrawable(null); picBitmap.recycle(); picBitmap = null; picKey = ""; } picText.setText(message); picText.setVisibility(VISIBLE); picView.setVisibility(GONE); return; }
            picText.setVisibility(caption != null && caption.length() > 0 ? VISIBLE : GONE); picText.setText(caption == null ? "" : caption); picView.setVisibility(VISIBLE);
            if (key.equals(picKey)) return; picKey = key;
            try { byte[] raw = android.util.Base64.decode(b64, android.util.Base64.DEFAULT); android.graphics.Bitmap next = android.graphics.BitmapFactory.decodeByteArray(raw, 0, raw.length); android.graphics.Bitmap old = picBitmap; picBitmap = next; picView.setImageBitmap(next); if (old != null) old.recycle();
                if (fade && next != null) { android.view.animation.AlphaAnimation a = new android.view.animation.AlphaAnimation(0f, 1f); a.setDuration(600); picView.startAnimation(a); } }
            catch (IllegalArgumentException bad) { picText.setText("Imagem inválida"); picText.setVisibility(VISIBLE); }
        }

        void renderImage(JSONObject data) {
            if (caption.getContentDescription() == null) caption.setVisibility(GONE); String url = options.optString("url", ""); JSONObject images = data.optJSONObject("images"), entry = images == null ? null : images.optJSONObject(url);
            if (!url.toLowerCase(java.util.Locale.US).startsWith("http://") && !url.toLowerCase(java.util.Locale.US).startsWith("https://")) { showPicture(null, "", false, null, "Defina o endereço da imagem nas opções do widget", false); return; }
            showPicture(entry == null ? null : entry.optString("b"), entry == null ? "" : entry.optString("at"), "contain".equals(options.optString("fit")), options.optString("caption", ""), entry == null ? "Carregando..." : "Imagem indisponível", false);
        }

        void renderPhotos(JSONObject data) {
            if (caption.getContentDescription() == null) caption.setVisibility(GONE); JSONObject all = data.optJSONObject("photos"), frame = all == null ? null : all.optJSONObject(pageId + "/" + widget.optString("id")); String status = frame == null ? "loading" : frame.optString("status", "loading");
            String message = status.equals("setup") ? (frame.isNull("error") || frame.optString("error").length() == 0 ? "Escolha a pasta das fotos nas configurações do PC" : frame.optString("error")) : "Carregando...";
            showPicture(frame == null || !status.equals("ok") ? null : frame.optString("b"), frame == null ? "" : frame.optString("n"), "contain".equals(options.optString("fit")), "", message, true);
        }

        void renderUnavailable(String what) {
            if (caption.getContentDescription() == null) caption.setVisibility(GONE); String key = "na" + box.getHeight(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            skyHeader(what, 0xff91a8be); content.addView(outer.pageText("Indisponível no Android 2.3: este aparelho não tem a API necessária", 13, 0xff91a8be, false));
        }

        void editNote() {
            final android.widget.EditText input = new android.widget.EditText(outer.activity); input.setMinLines(3); input.setText(options.optString("text", "")); input.setFilters(new android.text.InputFilter[] { new android.text.InputFilter.LengthFilter(500) });
            JSONObject layout = outer.payload.optJSONObject("layout"); final String version = layout == null ? "" : layout.optString("version", "");
            new AlertDialog.Builder(outer.activity).setTitle("Nota").setView(input).setPositiveButton("Salvar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int which) { outer.activity.sendNote(pageId, widget.optString("id"), input.getText().toString(), version); } }).setNegativeButton("Cancelar", null).show();
        }

        void addCommand(LinearLayout row, String text, final String kind, final String id, final String op) { Button b = outer.pageButton(text); row.addView(b, new LayoutParams(0, -2, 1)); b.setOnClickListener(new OnClickListener() { public void onClick(View v) { outer.activity.send(kind, id, op, null, null); } }); }
        // app-console: keys and a dial for the app in front on the PC. The agent says which profile matches (labels only); a key press or dial clicks go back by profile and slot.
        int dialPending; boolean dialSending; String consoleIdent = "";
        void sendDial() {
            if (dialSending || dialPending == 0) return; final int n = Math.max(-5, Math.min(5, dialPending)); dialPending -= n; dialSending = true;
            outer.activity.send("console", consoleIdent, n > 0 ? "dial-right" : "dial-left", Math.abs(n), null);
            content.postDelayed(new Runnable() { public void run() { dialSending = false; sendDial(); } }, 150);
        }
        void renderAppConsole(JSONObject data) {
            if (caption.getContentDescription() == null) caption.setVisibility(GONE);
            consoleIdent = pageId + "/" + widget.optString("id"); JSONObject all = data.optJSONObject("consoles"), view = all == null ? null : all.optJSONObject(consoleIdent);
            JSONObject profile = view == null ? null : view.optJSONObject("profile"); final boolean usable = profile != null && view.optBoolean("control") && options.optBoolean("control");
            String key = String.valueOf(view) + usable + outer.activity.getResources().getDisplayMetrics().widthPixels + box.getHeight() + box.getWidth(); if (key.equals(contentKey)) return; contentKey = key; dialPending = 0; content.removeAllViews();
            float d = outer.activity.getResources().getDisplayMetrics().density;
            if (profile != null) { TextView title = outer.pageText(profile.optString("label").toUpperCase(java.util.Locale.getDefault()), 11, 0xff38bdf8, true); content.addView(title, new LayoutParams(-1, -2)); }
            String note = view == null || !view.optBoolean("known") ? "Console indisponível: confira o aparelho cadastrado no agente" : !view.optBoolean("supported") ? "O console de apps só funciona no Windows" : profile == null ? "Nenhum perfil para o app em foco" : !view.optBoolean("control") || !options.optBoolean("control") ? "Ative \"Enviar teclas ao computador\" nas opções do widget" : "";
            JSONArray keys = profile == null ? null : profile.optJSONArray("keys"); JSONObject dial = profile == null ? null : profile.optJSONObject("dial");
            boolean hasDial = usable && options.optBoolean("dial", true) && dial != null && (dial.optBoolean("left") || dial.optBoolean("right") || dial.optBoolean("press"));
            int cols = keys == null ? 1 : (int)Math.max(1, Math.min(keys.length(), Math.min(4, box.getWidth() / d / 90)));
            if (keys != null && keys.length() > 0) { LinearLayout row = null; for (int i = 0; i < keys.length(); i++) { final int slot = i;
                if (i % cols == 0) { row = new LinearLayout(outer.activity); LayoutParams rs = new LayoutParams(-1, outer.activity.dp(40)); rs.topMargin = outer.activity.dp(6); content.addView(row, rs); }
                Button b = smallButton(keys.optString(i), 0xffedf5ff); b.setEnabled(usable); b.setSingleLine(true); LayoutParams bp = new LayoutParams(0, -1, 1); if (i % cols > 0) bp.leftMargin = outer.activity.dp(6); row.addView(b, bp);
                b.setOnClickListener(new OnClickListener() { public void onClick(View v) { outer.activity.send("console", consoleIdent, "k" + slot, 1, null); } }); } }
            if (note.length() > 0) { TextView t = outer.pageText(note, 12, 0xff91a8be, false); LayoutParams ns = new LayoutParams(-1, -2); ns.topMargin = outer.activity.dp(8); content.addView(t, ns); }
            if (hasDial) { final JSONObject dialInfo = dial; ConsoleDial wheel = new ConsoleDial(outer.activity, new ConsoleDial.Listener() {
                    public void turned(int direction) { if (direction > 0 ? dialInfo.optBoolean("right") : dialInfo.optBoolean("left")) { dialPending += direction; sendDial(); } }
                    public void pressed() { if (dialInfo.optBoolean("press")) outer.activity.send("console", consoleIdent, "dial-press", 1, null); } }, outer.accent, d);
                int size = (int)Math.max(outer.activity.dp(90), Math.min(outer.activity.dp(170), box.getHeight() - box.getPaddingTop() - box.getPaddingBottom() - outer.activity.dp(110)));
                LayoutParams ws = new LayoutParams(size, size); ws.gravity = Gravity.CENTER_HORIZONTAL; ws.topMargin = outer.activity.dp(8); content.addView(wheel, ws); }
        }
}
