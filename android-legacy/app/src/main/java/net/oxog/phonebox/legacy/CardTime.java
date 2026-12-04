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

abstract class CardTime extends CardBase {

        Button circle(LinearLayout row, String icon, boolean main, int color, OnClickListener l) {
            Button b = outer.activity.actionButton(""); outer.activity.roundButton(b, main ? color : 0x14ffffff); circleIcon(b, icon, main);
            int size = outer.activity.dp(circleSize(circleCount)); LayoutParams p = new LayoutParams(size, size); if (row.getChildCount() > 0) p.leftMargin = outer.activity.dp(8); row.addView(b, p); b.setOnClickListener(l); return b;
        }

        void circleIcon(Button b, String icon, boolean main) { outer.activity.configuredIcon(b, "lucide:" + icon, main ? 0xff06080b : outer.colors.get("text", 0xffeef2f6)); if (b.getText().length() == 0) b.setText(icon.equals("play") ? ">" : icon.equals("pause") ? "||" : icon.equals("plus") ? "+" : icon.equals("minus") ? "-" : "·"); }

        void titleRow(String title, int color) { if (caption.getContentDescription() == null) { caption.setVisibility(GONE); content.addView(outer.pageText(title.toUpperCase(java.util.Locale.getDefault()), 11, outer.colors.get("title", color), true), new LayoutParams(-1, -2)); } }

        /** Width this card gets on the screen, from its grid columns: the card is not laid out yet when its buttons are made. */
        float cardDp() { android.util.DisplayMetrics m = outer.activity.getResources().getDisplayMetrics(); return m.widthPixels / m.density * Math.max(1, widget.optInt("w", 4)) / 12f - 40; }

        int circleSize(int count) { return (int)Math.max(34, Math.min(46, (cardDp() - (count - 1) * 8) / count)); }

        LinearLayout buttonRow() { LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER); LayoutParams p = new LayoutParams(-1, -2); p.topMargin = outer.activity.dp(6); content.addView(row, p); return row; }

        String clock(long seconds) { return seconds >= 3600 ? String.format(java.util.Locale.US, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60) : String.format(java.util.Locale.US, "%d:%02d", seconds / 60, seconds % 60); }

        int accentOf(int fallback) { String c = options.optString("color", ""); try { return c.matches("#[0-9a-fA-F]{6}") ? android.graphics.Color.parseColor(c) : fallback; } catch (IllegalArgumentException e) { return fallback; } }

        void scaleBig(float fraction, int min, int max) { float h = box.getHeight() / outer.activity.getResources().getDisplayMetrics().density; if (bigText != null && h > 0) bigText.setTextSize(Math.max(min, Math.min(max, h * fraction))); }

        // timer: presets until one is picked, then a dial with clear and pause
        void initTimer() {
            titleRow(options.optString("label", "").length() > 0 ? options.optString("label") : "Timer", 0xff38bdf8); dial = ringIn(content, accentOf(0xff38bdf8)); btnRow = buttonRow();
            android.content.SharedPreferences prefs = outer.activity.getSharedPreferences("widgets", 0); String key = timerKey();
            timerSeconds = prefs.getInt(key + ":left", 0); timerUntil = prefs.getLong(key + ":end", 0); timerTotal = prefs.getInt(key + ":total", 0);
            if (timerUntil > android.os.SystemClock.elapsedRealtime() + 10800000L) { timerUntil = 0; timerSeconds = 0; timerTotal = 0; }
            timerButtons(); tickTimer();
        }

        void timerButtons() {
            btnRow.removeAllViews(); final int color = accentOf(0xff38bdf8);
            if (timerTotal == 0) {
                String raw = options.optString("presets", "1\n3\n5\n10\n15\n25"); int shown = 0, room = (int)Math.max(2, Math.min(6, cardDp() / 46));
                for (String part : raw.split("[\\n,;]+")) { final int minutes; try { minutes = Integer.parseInt(part.trim()); } catch (NumberFormatException e) { continue; } if (minutes <= 0 || minutes > 180 || shown++ >= room) continue;
                    Button chip = outer.activity.actionButton(minutes + "m"); chip.setMinHeight(outer.activity.dp(36)); chip.setMinWidth(outer.activity.dp(38)); chip.setTextSize(13); chip.setSingleLine(true); chip.setPadding(outer.activity.dp(4), 0, outer.activity.dp(4), 0); LayoutParams p = new LayoutParams(-2, outer.activity.dp(36)); p.leftMargin = p.rightMargin = outer.activity.dp(2); btnRow.addView(chip, p);
                    chip.setOnClickListener(new OnClickListener() { public void onClick(View v) { timerTotal = minutes * 60; timerSeconds = timerTotal; timerUntil = android.os.SystemClock.elapsedRealtime() + timerSeconds * 1000L; saveTimer(); timerButtons(); tickTimer(); } }); }
                return;
            }
            circle(btnRow, "x", false, color, new OnClickListener() { public void onClick(View v) { timerTotal = 0; timerSeconds = 0; timerUntil = 0; saveTimer(); timerButtons(); tickTimer(); } });
            circle(btnRow, timerUntil > 0 ? "pause" : "play", true, color, new OnClickListener() { public void onClick(View v) {
                if (timerUntil > 0) { timerSeconds = (int)Math.max(0, (timerUntil - android.os.SystemClock.elapsedRealtime() + 999) / 1000); timerUntil = 0; } else if (timerSeconds > 0) timerUntil = android.os.SystemClock.elapsedRealtime() + timerSeconds * 1000L;
                saveTimer(); timerButtons(); tickTimer(); } });
        }

        void tickTimer() {
            if (dial == null) return; int color = accentOf(0xff38bdf8);
            if (timerUntil > 0) { timerSeconds = (int)Math.max(0, (timerUntil - android.os.SystemClock.elapsedRealtime() + 999) / 1000);
                if (timerSeconds == 0) { timerUntil = 0; timerTotal = 0; saveTimer(); timerButtons(); Toast.makeText(outer.activity, "Tempo esgotado" + (options.optString("label", "").length() > 0 ? ": " + options.optString("label") : ""), Toast.LENGTH_LONG).show(); } }
            dial.set(timerTotal > 0 ? 100f * timerSeconds / timerTotal : 0, color, timerTotal > 0 ? clock(timerSeconds) : "-", "", -1);
        }

        // pomodoro: focus, break and a long break after every N focus sessions; the dial changes colour with the phase
        ArrayList<int[]> pomoPlan() {
            int focus = Math.max(1, Math.min(180, options.optInt("focus", 25))) * 60, brk = Math.max(1, Math.min(60, options.optInt("break", 5))) * 60, longBreak = Math.max(1, Math.min(120, options.optInt("longBreak", 15))) * 60, every = Math.max(0, Math.min(12, options.optInt("longEvery", 0)));
            ArrayList<int[]> plan = new ArrayList<int[]>(); if (every == 0) { plan.add(new int[] { 0, focus }); plan.add(new int[] { 1, brk }); } else for (int i = 0; i < every; i++) { plan.add(new int[] { 0, focus }); plan.add(i == every - 1 ? new int[] { 2, longBreak } : new int[] { 1, brk }); }
            return plan;
        }

        void initPomodoro() {
            if (caption.getContentDescription() == null) caption.setVisibility(GONE);
            dial = ringIn(content, 0xffef4444);
            phaseText = outer.pageText("Foco", 12, 0xff91a8be, true); phaseText.setGravity(Gravity.CENTER); content.addView(phaseText, new LayoutParams(-1, -2));
            countText = outer.pageText("", 11, 0xff91a8be, false); countText.setGravity(Gravity.CENTER); content.addView(countText, new LayoutParams(-1, -2)); btnRow = buttonRow();
            android.content.SharedPreferences prefs = outer.activity.getSharedPreferences("widgets", 0); String key = timerKey(); ArrayList<int[]> plan = pomoPlan();
            String day = String.valueOf(dayStartOf(outer.nowMillis())); pomoStep = prefs.getInt(key + ":step", 0); pomoCount = day.equals(prefs.getString(key + ":day", "")) ? prefs.getInt(key + ":count", 0) : 0; if (pomoStep >= plan.size()) pomoStep = 0;
            timerSeconds = prefs.getInt(key + ":left", plan.get(pomoStep)[1]); timerUntil = prefs.getLong(key + ":end", 0); if (timerUntil > android.os.SystemClock.elapsedRealtime() + 10800000L) { timerUntil = 0; timerSeconds = plan.get(pomoStep)[1]; }
            circleCount = 3; circle(btnRow, "rotate-ccw", false, 0, new OnClickListener() { public void onClick(View v) { pomoStep = 0; timerUntil = 0; timerSeconds = pomoPlan().get(0)[1]; savePomodoro(); tickPomodoro(); } });
            circle(btnRow, "play", true, 0xffef4444, new OnClickListener() { public void onClick(View v) { Button b = (Button)v;
                if (timerUntil > 0) { timerSeconds = (int)Math.max(0, (timerUntil - android.os.SystemClock.elapsedRealtime() + 999) / 1000); timerUntil = 0; } else if (timerSeconds > 0) timerUntil = android.os.SystemClock.elapsedRealtime() + timerSeconds * 1000L;
                savePomodoro(); tickPomodoro(); } });
            circle(btnRow, "skip-forward", false, 0, new OnClickListener() { public void onClick(View v) { pomoStep = (pomoStep + 1) % pomoPlan().size(); timerUntil = 0; timerSeconds = pomoPlan().get(pomoStep)[1]; savePomodoro(); tickPomodoro(); } });
            circleCount = 2; tickPomodoro();
        }

        void savePomodoro() { String key = timerKey(); outer.activity.getSharedPreferences("widgets", 0).edit().putInt(key + ":step", pomoStep).putInt(key + ":left", timerSeconds).putLong(key + ":end", timerUntil).putInt(key + ":count", pomoCount).putString(key + ":day", String.valueOf(dayStartOf(outer.nowMillis()))).commit(); }

        void tickPomodoro() {
            if (dial == null) return; ArrayList<int[]> plan = pomoPlan(); if (pomoStep >= plan.size()) pomoStep = 0;
            if (timerUntil > 0) { int left = (int)Math.max(0, (timerUntil - android.os.SystemClock.elapsedRealtime() + 999) / 1000);
                if (left == 0) { if (plan.get(pomoStep)[0] == 0) { pomoCount++; addFocusMinutes(plan.get(pomoStep)[1] / 60); } pomoStep = (pomoStep + 1) % plan.size(); timerSeconds = plan.get(pomoStep)[1]; timerUntil = android.os.SystemClock.elapsedRealtime() + timerSeconds * 1000L; savePomodoro();
                    Toast.makeText(outer.activity, plan.get(pomoStep)[0] == 0 ? "Hora de focar" : "Hora da pausa", Toast.LENGTH_LONG).show(); } else timerSeconds = left; }
            int kind = plan.get(pomoStep)[0], total = plan.get(pomoStep)[1], color = kind == 0 ? 0xffef4444 : kind == 1 ? 0xff22c55e : 0xff38bdf8;
            dial.set(100f * timerSeconds / total, color, clock(timerSeconds), "", -1); phaseText.setText(kind == 0 ? "Foco" : kind == 1 ? "Pausa" : "Pausa longa"); phaseText.setTextColor(color);
            countText.setText(pomoCount == 0 ? "Nenhum pomodoro hoje" : pomoCount + (pomoCount == 1 ? " pomodoro hoje" : " pomodoros hoje"));
            if (btnRow.getChildCount() > 1) circleIcon((Button)btnRow.getChildAt(1), timerUntil > 0 ? "pause" : "play", true);
        }

        // stopwatch: big light time, flag or reset and play or pause, last laps below
        void initStopwatch() {
            titleRow("Cronômetro", 0xff22c55e); bigText = outer.pageText("0:00.0", 40, 0xff91a8be, false); bigText.setTypeface(outer.activity.light()); bigText.setGravity(Gravity.CENTER); bigText.setIncludeFontPadding(false); content.addView(bigText, new LayoutParams(-1, -2));
            android.content.SharedPreferences prefs = outer.activity.getSharedPreferences("widgets", 0); stopwatchStart = prefs.getLong(timerKey() + ":start", 0); stopwatchElapsed = prefs.getLong(timerKey() + ":elapsed", 0); if (stopwatchStart > android.os.SystemClock.elapsedRealtime()) stopwatchStart = 0;
            btnRow = buttonRow();
            circle(btnRow, "rotate-ccw", false, 0, new OnClickListener() { public void onClick(View v) { android.content.SharedPreferences p = outer.activity.getSharedPreferences("widgets", 0); String laps = p.getString(timerKey() + ":laps", "");
                if (stopwatchStart != 0) laps = (laps.length() == 0 ? "" : laps + ",") + (stopwatchElapsed + android.os.SystemClock.elapsedRealtime() - stopwatchStart); else { stopwatchElapsed = 0; laps = ""; }
                p.edit().putString(timerKey() + ":laps", laps).commit(); saveStopwatch(); tickStopwatch(); } });
            circle(btnRow, "play", true, 0xff22c55e, new OnClickListener() { public void onClick(View v) { if (stopwatchStart == 0) stopwatchStart = android.os.SystemClock.elapsedRealtime(); else { stopwatchElapsed += android.os.SystemClock.elapsedRealtime() - stopwatchStart; stopwatchStart = 0; } saveStopwatch(); tickStopwatch(); } });
            swLaps = new LinearLayout(outer.activity); swLaps.setOrientation(VERTICAL); LayoutParams ls = new LayoutParams(-1, 0, 1); ls.topMargin = outer.activity.dp(6); content.addView(swLaps, ls); tickStopwatch();
        }

        void tickStopwatch() {
            if (bigText == null) return; long ms = stopwatchElapsed + (stopwatchStart == 0 ? 0 : android.os.SystemClock.elapsedRealtime() - stopwatchStart), s = ms / 1000; boolean running = stopwatchStart != 0;
            bigText.setText(running ? clock(s) : clock(s) + "." + ms % 1000 / 100); bigText.setTextColor(running ? outer.colors.get("text", 0xffeef2f6) : outer.colors.get("mutedText", 0xff8a94a3)); scaleBig(.2f, 24, 56);
            if (btnRow.getChildCount() > 1) { circleIcon((Button)btnRow.getChildAt(0), running ? "flag" : "rotate-ccw", false); circleIcon((Button)btnRow.getChildAt(1), running ? "pause" : "play", true); } renderLaps();
        }

        void renderLaps() {
            if (swLaps == null) return; String laps = outer.activity.getSharedPreferences("widgets", 0).getString(timerKey() + ":laps", ""); float d = outer.activity.getResources().getDisplayMetrics().density; int room = Math.max(0, (int)(box.getHeight() / d - 190) / 20); String key = laps + room; if (key.equals(swShown)) return; swShown = key; swLaps.removeAllViews();
            String[] all = laps.length() == 0 ? new String[0] : laps.split(",");
            for (int i = all.length - 1; i >= Math.max(0, all.length - Math.min(6, room)); i--) { long ms; try { ms = Long.parseLong(all[i]); } catch (NumberFormatException e) { continue; } long s = ms / 1000;
                LinearLayout row = new LinearLayout(outer.activity); row.setPadding(outer.activity.dp(8), 0, outer.activity.dp(8), 0); row.addView(outer.pageText("#" + (i + 1), 12, 0xff91a8be, false), new LayoutParams(0, -2, 1)); row.addView(outer.pageText(clock(s) + "." + ms % 1000 / 100, 12, 0xff91a8be, false)); swLaps.addView(row); }
        }

        // counter: label and a small reset, a big violet number, minus and plus
        void renderCounter(JSONObject data) {
            String clock = data.optString("clock", ""); int at = clock.lastIndexOf(' '); String today = at >= 0 ? clock.substring(at + 1) : "";
            final String key = "layout-counter:" + pageId + ":" + widget.optString("id") + ":" + (options.optBoolean("daily", true) ? today : "always");
            if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews(); final int color = accentOf(0xffa78bfa);
            final android.content.SharedPreferences prefs = outer.activity.getSharedPreferences("widgets", 0); if (caption.getContentDescription() == null) caption.setVisibility(GONE);
            LinearLayout head = new LinearLayout(outer.activity); head.setGravity(Gravity.CENTER_VERTICAL); content.addView(head, new LayoutParams(-1, -2));
            head.addView(outer.pageText((options.optString("label", "").length() > 0 ? options.optString("label") : "Contador").toUpperCase(java.util.Locale.getDefault()), 11, outer.colors.get("title", 0xff91a8be), true), new LayoutParams(0, -2, 1));
            final TextView number = outer.pageText(String.valueOf(prefs.getInt(key, 0)), 40, color, false); number.setTypeface(outer.activity.light()); number.setGravity(Gravity.CENTER); number.setIncludeFontPadding(false); bigText = number; scaleBig(.3f, 28, 64); content.addView(number, new LayoutParams(-1, 0, 1));
            TextView reset = outer.pageText("Zerar", 11, 0xff91a8be, true); reset.setPadding(outer.activity.dp(8), outer.activity.dp(3), outer.activity.dp(8), outer.activity.dp(3)); outer.activity.background(reset, outer.activity.shape(0x12ffffff, 0)); reset.setClickable(true); head.addView(reset);
            reset.setOnClickListener(new OnClickListener() { public void onClick(View v) { prefs.edit().putInt(key, 0).commit(); number.setText("0"); } });
            LinearLayout row = buttonRow(); final int step = options.optInt("step", 1) == 0 ? 1 : options.optInt("step", 1);
            for (int i = 0; i < 2; i++) { final int direction = i == 0 ? -1 : 1; circle(row, i == 0 ? "minus" : "plus", i == 1, color, new OnClickListener() { public void onClick(View v) { int value = prefs.getInt(key, 0) + direction * step; prefs.edit().putInt(key, value).commit(); number.setText(String.valueOf(value)); } }); }
        }

        // checklist: green title with n / total, rows with a drawn box and a strike-through when done
        void renderChecklist(JSONObject data) {
            JSONArray items = options.optJSONArray("items"); String today = data.optString("clock", ""); int at = today.lastIndexOf(' '); if (at >= 0) today = today.substring(at + 1);
            final String prefix = "layout-check:" + pageId + ":" + widget.optString("id") + ":" + (options.optBoolean("daily", true) ? today : "always") + ":";
            final android.content.SharedPreferences prefs = outer.activity.getSharedPreferences("widgets", 0); int doneCount = 0; StringBuilder state = new StringBuilder(); if (items != null) for (int i = 0; i < items.length(); i++) { boolean on = prefs.getBoolean(prefix + i, false); state.append(on ? '1' : '0'); if (on) doneCount++; }
            float d = outer.activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 34) / 38);
            String key = (items == null ? "[]" : items.toString()) + prefix + state + fit; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView sub = skyHeader(options.optString("title", "").length() > 0 ? options.optString("title") : "Hoje", 0xff22c55e); boolean all = items != null && items.length() > 0 && doneCount == items.length();
            sub.setText(items == null ? "" : doneCount + " / " + items.length()); sub.setTextColor(all ? 0xff22c55e : 0xff5b6472);
            if (items == null || items.length() == 0) { content.addView(outer.pageText("Configure tarefas no editor", 12, 0xff91a8be, false)); return; }
            for (int i = 0; i < Math.min(fit, items.length()); i++) { final int index = i; final String id = prefix + i; final boolean done = prefs.getBoolean(id, false);
                LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(outer.activity.dp(8), 0, outer.activity.dp(8), 0); outer.activity.background(row, outer.activity.shape(0x09ffffff, 0)); LayoutParams rs = new LayoutParams(-1, outer.activity.dp(34)); rs.topMargin = outer.activity.dp(4); content.addView(row, rs);
                android.widget.ImageView box2 = new android.widget.ImageView(outer.activity); android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(); bg.setCornerRadius(outer.activity.dp(5));
                if (done) { bg.setColor(0xff22c55e); bg.setStroke(outer.activity.dp(2), 0xff22c55e); android.graphics.drawable.Drawable tick = outer.activity.lucide("lucide:check", outer.activity.dp(14), 0xff06080b); if (tick != null) box2.setImageDrawable(tick); } else { bg.setColor(0x00000000); bg.setStroke(outer.activity.dp(2), 0xff5b6472); }
                outer.activity.background(box2, bg); box2.setScaleType(android.widget.ImageView.ScaleType.CENTER); LayoutParams bs = new LayoutParams(outer.activity.dp(20), outer.activity.dp(20)); bs.rightMargin = outer.activity.dp(9); row.addView(box2, bs);
                TextView text = outer.pageText(items.optString(i), 14, done ? 0xff91a8be : 0xffedf5ff, false); text.setSingleLine(true); text.setEllipsize(android.text.TextUtils.TruncateAt.END); if (done) text.setPaintFlags(text.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG); row.addView(text, new LayoutParams(0, -2, 1));
                row.setClickable(true); row.setOnClickListener(new OnClickListener() { public void onClick(View v) { prefs.edit().putBoolean(id, !done).commit(); contentKey = ""; if (outer.payload != null) refresh(outer.payload); } });
            }
        }

        // note: warm gradient card in the note's colour, text sized by its length; label: plain text, large and vertically centred
        void styleNote() {
            int base = accentOf(0xfffbbf24), top = outer.mix(0xff10131a, base, .30f), bottom = outer.mix(0xff0b0d12, base, .14f);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[] { top, bottom }); g.setCornerRadius(outer.activity.dp(14)); g.setStroke(outer.activity.dp(1), base & 0x00ffffff | 0x66000000);
            int pl = box.getPaddingLeft(), pt = box.getPaddingTop(), pr = box.getPaddingRight(), pb = box.getPaddingBottom(); outer.activity.background(box, g); box.setPadding(pl, pt, pr, pb);
            if (caption.getContentDescription() == null) caption.setVisibility(GONE); String text = options.optString("text", ""); body.setTextColor(outer.mix(0xffffffff, base, .25f)); body.setTextSize(text.length() < 25 ? 22 : text.length() < 70 ? 17 : text.length() < 160 ? 14 : 12);
        }

        void styleLabel() { if (caption.getContentDescription() == null) caption.setVisibility(GONE); String text = options.optString("text", ""); body.setTextSize(text.length() < 20 ? 30 : text.length() < 50 ? 22 : 16); body.setGravity(Gravity.CENTER_VERTICAL); }

        String timerKey() { return "layout-timer:" + pageId + ":" + widget.optString("id"); }

        void dispose() { if (procDialog != null) { procDialog.dismiss(); procDialog = null; } if (stackChild != null) stackChild.dispose(); if (html != null) { box.removeView(html); html.destroy(); html = null; } }

        String stackChildId() { JSONObject item = stackItems == null ? null : stackItems.optJSONObject(stackIndex); return item == null ? "" : item.optString("id", "card-" + stackIndex); }

        void initStack() {
            Object raw = options.opt("widgets"); JSONArray input = raw instanceof JSONArray ? (JSONArray)raw : null;
            if (input == null && raw instanceof String) try { input = new JSONArray((String)raw); } catch (org.json.JSONException ignored) { }
            if (input == null) try { input = new JSONArray("[{\"type\":\"clock\"},{\"type\":\"weather\"},{\"type\":\"media\"}]"); } catch (org.json.JSONException ignored) { }
            stackItems = new JSONArray(); if (input != null) for (int i = 0; i < Math.min(12, input.length()); i++) { JSONObject child = input.optJSONObject(i); if (child == null || !child.optBoolean("enabled", true) || !child.optBoolean("active", true)) continue; String t = child.optString("type", ""); if (t.length() == 0 || t.equals("stack") || t.equals("command")) continue; try { JSONObject copy = new JSONObject(child.toString()); if (!copy.has("id")) copy.put("id", "card-" + i); stackItems.put(copy); } catch (org.json.JSONException ignored) { } }
            content.removeAllViews(); LinearLayout nav = new ButtonRow(outer.activity); content.addView(nav); Button prev = outer.pageButton("‹"); prev.setContentDescription("Item anterior"); nav.addView(prev, new LayoutParams(0, -2, 1)); Button next = outer.pageButton("›"); next.setContentDescription("Próximo item"); nav.addView(next, new LayoutParams(0, -2, 1)); final Button pause = outer.pageButton("Pausar"); nav.addView(pause, new LayoutParams(0, -2, 2));
            prev.setOnClickListener(new OnClickListener() { public void onClick(View v) { rotateStack(-1); } }); next.setOnClickListener(new OnClickListener() { public void onClick(View v) { rotateStack(1); } }); pause.setOnClickListener(new OnClickListener() { public void onClick(View v) { stackPaused = !stackPaused; stackLast = android.os.SystemClock.elapsedRealtime(); pause.setText(stackPaused ? "Continuar" : "Pausar"); } });
            stackDots = outer.pageText("", 11, outer.accent, false); if (options.optBoolean("showDots", true)) content.addView(stackDots); stackHost = new LinearLayout(outer.activity); stackHost.setOrientation(VERTICAL); content.addView(stackHost, new LayoutParams(-1, -2)); showStack();
        }

        void showStack() { stackLast = android.os.SystemClock.elapsedRealtime(); if (stackChild != null) stackChild.dispose(); stackHost.removeAllViews(); stackChild = null; if (stackItems.length() == 0) { stackHost.addView(outer.pageText("Nenhum componente configurado", 12, 0xff91a8be, false)); return; }
            JSONObject item = stackItems.optJSONObject(stackIndex); try { JSONObject child = new JSONObject(item.toString()); child.put("id", widget.optString("id") + ":" + stackChildId()); stackChild = new Card(outer, child, true); stackHost.addView(stackChild.box, new LayoutParams(-1, outer.activity.dp(180))); stackDots.setText((stackIndex + 1) + " / " + stackItems.length()); outer.updateStackState(); if (outer.payload != null) stackChild.refresh(outer.payload); } catch (org.json.JSONException ignored) { }
        }

        void rotateStack(int by) { if (stackItems.length() == 0) return; stackIndex = (stackIndex + by + stackItems.length()) % stackItems.length(); showStack(); }
}
