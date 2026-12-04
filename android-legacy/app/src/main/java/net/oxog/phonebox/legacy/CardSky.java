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

abstract class CardSky extends CardTime {

        /** Title row like .w-title: colored label on the left, a dim note on the right; the plain caption hides unless it carries a warning. */
        TextView skyHeader(String title, int color) {
            LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL);
            if (caption.getContentDescription() == null) { caption.setVisibility(GONE); row.addView(outer.pageText(title.toUpperCase(java.util.Locale.getDefault()), 11, outer.colors.get("title", color), true), new LayoutParams(-2, -2)); }
            TextView sub = outer.pageText("", 11, 0xff5b6472, false); sub.setGravity(Gravity.RIGHT); sub.setPadding(outer.activity.dp(8), 0, 0, 0); sub.setSingleLine(true); sub.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(sub, new LayoutParams(0, -2, 1));
            content.addView(row, new LayoutParams(-1, -2)); return sub;
        }

        void initSky(float scale) {
            content.removeAllViews();
            if (type.equals("weather")) {
                if (caption.getContentDescription() == null) caption.setVisibility(GONE);
                content.setGravity(Gravity.CENTER_VERTICAL); LinearLayout wx = new LinearLayout(outer.activity); wx.setGravity(Gravity.CENTER_VERTICAL); content.addView(wx, new LayoutParams(-1, -2));
                skyTemp = outer.pageText("", 40, 0xffedf5ff, false); skyTemp.setTextSize(40 * scale); skyTemp.setTypeface(outer.activity.light()); skyTemp.setCompoundDrawablePadding(outer.activity.dp(10)); wx.addView(skyTemp);
                LinearLayout lines = new LinearLayout(outer.activity); lines.setOrientation(VERTICAL); lines.setPadding(outer.activity.dp(12), 0, 0, 0); wx.addView(lines, new LayoutParams(0, -2, 1));
                skyMeta = outer.pageText("", 15, 0xffedf5ff, false); skyMeta.setTextSize(15 * scale); skyMeta.setSingleLine(true); skyMeta.setEllipsize(android.text.TextUtils.TruncateAt.END); lines.addView(skyMeta);
                skyNote = outer.pageText("", 14, 0xff91a8be, false); skyNote.setTextSize(14 * scale); skyNote.setSingleLine(true); skyNote.setEllipsize(android.text.TextUtils.TruncateAt.END); lines.addView(skyNote);
            } else if (type.equals("forecast")) {
                skySub = skyHeader(options.optString("mode").equals("daily") ? "Próximos 7 dias" : "Próximas horas", 0xff8a94a3);
                skyRow = new LinearLayout(outer.activity); skyRow.setGravity(Gravity.CENTER_VERTICAL); content.addView(skyRow, new LayoutParams(-1, 0, 1));
            } else if (type.equals("sun")) {
                skySub = skyHeader("Sol e lua", 0xfffbbf24);
                skyArc = new SunArc(outer.activity, outer.colors.get("title", 0xfffbbf24)); content.addView(skyArc, new LayoutParams(-1, 0, 1));
                LinearLayout row = new LinearLayout(outer.activity); content.addView(row, new LayoutParams(-1, -2));
                skyLeft = outer.pageText("", 13, 0xffedf5ff, true); skyMid = outer.pageText("", 12, 0xff91a8be, false); skyMid.setGravity(Gravity.CENTER); skyMid.setSingleLine(true); skyMid.setEllipsize(android.text.TextUtils.TruncateAt.END); skyMid.setPadding(outer.activity.dp(6), 0, outer.activity.dp(6), 0); skyRight = outer.pageText("", 13, 0xffedf5ff, true);
                row.addView(skyLeft); row.addView(skyMid, new LayoutParams(0, -2, 1)); row.addView(skyRight);
                skyMoonText = outer.pageText("", 12, 0xff91a8be, false); skyMoonText.setGravity(Gravity.CENTER); skyMoonText.setCompoundDrawablePadding(outer.activity.dp(5)); content.addView(skyMoonText, new LayoutParams(-1, -2));
                skyMoonIcon = new MoonDisc(outer.colors.get("mutedText", 0xff8a94a3), 0, outer.colors.get("mutedText", 0xff8a94a3), outer.activity.dp(1)); skyMoonIcon.setBounds(0, 0, outer.activity.dp(14), outer.activity.dp(14));
            } else if (type.equals("air")) {
                skySub = skyHeader("Qualidade do ar", 0xff8a94a3); skyHeaderTitle = (TextView)((LinearLayout)skySub.getParent()).getChildAt(0);
                LinearLayout main = new LinearLayout(outer.activity); main.setGravity(Gravity.CENTER_VERTICAL); content.addView(main, new LayoutParams(-1, 0, 1));
                skyValue = outer.pageText("—", 52, 0xffedf5ff, false); skyValue.setTextSize(52 * scale); skyValue.setTypeface(outer.activity.light()); skyValue.setIncludeFontPadding(false); main.addView(skyValue);
                skyNote = outer.pageText("", 14, 0xff91a8be, false); skyNote.setPadding(outer.activity.dp(12), 0, 0, 0); main.addView(skyNote, new LayoutParams(0, -2, 1));
                skyRow = new LinearLayout(outer.activity); content.addView(skyRow, new LayoutParams(-1, -2));
            } else if (type.equals("calendar")) {
                skySub = skyHeader(" ", 0xff8a94a3); skyHeaderTitle = (TextView)((LinearLayout)skySub.getParent()).getChildAt(0);
                skyCalendar = new MonthGrid(outer.activity, outer.colors.get("text", 0xffeef2f6), outer.colors.get("mutedText", 0xff8a94a3), outer.colors.get("icon", outer.accent)); LayoutParams gridSpace = new LayoutParams(-1, 0, 1); gridSpace.topMargin = outer.activity.dp(4); content.addView(skyCalendar, gridSpace);
            } else if (type.equals("moon")) {
                skyHeader("Lua", 0xff8a94a3);
                LinearLayout main = new LinearLayout(outer.activity); main.setGravity(Gravity.CENTER_VERTICAL); content.addView(main, new LayoutParams(-1, 0, 1));
                skyMoon = new MoonDisc(0xffece7d8, 0xff1a1d24, 0x1fffffff, outer.activity.dp(1)); View disc = new View(outer.activity); disc.setBackgroundDrawable(skyMoon); skyMoonView = disc; main.addView(disc, new LayoutParams(outer.activity.dp(110), outer.activity.dp(110)));
                LinearLayout text = new LinearLayout(outer.activity); text.setOrientation(VERTICAL); text.setPadding(outer.activity.dp(16), 0, 0, 0); main.addView(text, new LayoutParams(0, -2, 1));
                skyMeta = outer.pageText("", 15, 0xffedf5ff, true); skyMeta.setTextSize(15 * scale); text.addView(skyMeta); skyNote = outer.pageText("", 13, 0xff91a8be, false); text.addView(skyNote); skyMoonText = outer.pageText("", 13, 0xff8a94a3, false); text.addView(skyMoonText);
            }
        }

        void renderCalendar(long now) {
            JSONObject layout = outer.payload == null ? null : outer.payload.optJSONObject("layout"), display = layout == null ? null : layout.optJSONObject("display");
            String start = display == null ? "" : display.optString("weekStart", ""); // same setting as the original: sunday, monday or auto (locale)
            int first = start.equals("sunday") ? java.util.Calendar.SUNDAY : start.equals("auto") ? java.util.Calendar.getInstance(java.util.Locale.getDefault()).getFirstDayOfWeek() : java.util.Calendar.MONDAY;
            java.util.Calendar c = java.util.Calendar.getInstance(outer.hostZone()); c.setTimeInMillis(now);
            int week; if (first == java.util.Calendar.MONDAY) { c.setFirstDayOfWeek(java.util.Calendar.MONDAY); c.setMinimalDaysInFirstWeek(4); week = c.get(java.util.Calendar.WEEK_OF_YEAR); } // ISO week, like isoWeek()
            else { java.util.Calendar jan = (java.util.Calendar)c.clone(); jan.set(java.util.Calendar.DAY_OF_YEAR, 1); int leading = (jan.get(java.util.Calendar.DAY_OF_WEEK) - first + 7) % 7; week = 1 + (c.get(java.util.Calendar.DAY_OF_YEAR) - 1 + leading) / 7; }
            java.text.SimpleDateFormat month = new java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale.getDefault()); month.setTimeZone(outer.hostZone());
            if (skyHeaderTitle != null) skyHeaderTitle.setText(month.format(new java.util.Date(now)).toUpperCase(java.util.Locale.getDefault()));
            skySub.setText((box.getWidth() > 0 && box.getWidth() < outer.activity.dp(260) ? "Sem. " : "Semana ") + week); skyCalendar.show(now, first, outer.hostZone()); // short label so narrow cards keep it whole
        }

        void renderSky(JSONObject data) {
            JSONObject wx = data.optJSONObject("weather"); long now = outer.nowMillis();
            if (type.equals("weather")) { fillWeather(wx, skyTemp, skyMeta, outer.activity.dp(44), true); CharSequence t = skyMeta.getText(); int cut = t.toString().indexOf('\n'); skyNote.setText(cut < 0 ? "" : t.subSequence(cut + 1, t.length())); if (cut >= 0) skyMeta.setText(t.subSequence(0, cut)); return; }
            if (type.equals("forecast")) { renderForecast(wx); return; }
            if (type.equals("calendar")) { renderCalendar(now); return; }
            if (type.equals("moon")) { int dp = Math.max(outer.activity.dp(60), Math.min(box.getHeight() - box.getPaddingTop() - box.getPaddingBottom() - outer.activity.dp(30), (int)((box.getWidth() - box.getPaddingLeft() - box.getPaddingRight()) * .42f))); if (dp > 0 && skyMoonView.getLayoutParams().width != dp) { skyMoonView.getLayoutParams().width = dp; skyMoonView.getLayoutParams().height = dp; skyMoonView.requestLayout(); }
                double age = MoonDisc.age(now); skyMoon.setAge(age); skyMeta.setText(outer.MOON_NAMES[MoonDisc.phase(age)]); skyNote.setText(Math.round(MoonDisc.illumination(age) * 100) + "% iluminada");
                boolean waxing = age < MoonDisc.SYNODIC / 2; double days = ((waxing ? MoonDisc.SYNODIC / 2 : MoonDisc.SYNODIC) - age + MoonDisc.SYNODIC) % MoonDisc.SYNODIC; String which = waxing ? "Lua cheia" : "Lua nova";
                skyMoonText.setText(days < .5 ? which + " esta noite" : days < 1.5 ? which + " amanhã" : which + " em " + Math.round(days) + " dias"); return; }
            if (type.equals("sun")) { renderSun(data.optJSONObject("sun"), now); return; }
            if (type.equals("air")) { renderAir(data.optJSONObject("air")); }
        }

        void renderForecast(JSONObject wx) {
            boolean daily = options.optString("mode").equals("daily"); JSONArray items = wx == null ? null : wx.optJSONArray(daily ? "daily" : "hourly");
            skySub.setText(wx == null ? "" : wx.optString("city", ""));
            float density = outer.activity.getResources().getDisplayMetrics().density;
            int width = (int)((box.getWidth() - box.getPaddingLeft() - box.getPaddingRight()) / density), height = (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / density); if (width <= 0) width = 400;
            // Same test as the original (taller than 0.9 × wide), measured on the editor preview's cell shape (about 68 × 56 px)
            // so the tablet's 4:3 screen picks the layout the live preview shows.
            boolean vertical = widget.optInt("h", 3) * 56 > .9f * widget.optInt("w", 12) * 68;
            int room = vertical ? height - 30 : width - 16, n = Math.max(3, Math.min(daily ? 7 : 12, room / (vertical ? 36 : 45))), step = n >= 10 ? 1 : daily ? 1 : 2;
            String key = n + ":" + vertical + ":" + (items == null ? "" : items.toString()); if (key.equals(skyKey)) return; skyKey = key; skyRow.removeAllViews();
            skyRow.setOrientation(vertical ? VERTICAL : HORIZONTAL);
            if (items == null || items.length() == 0) { skyRow.addView(outer.pageText("Previsão indisponível", 14, 0xff91a8be, false)); return; }
            java.text.SimpleDateFormat weekday = new java.text.SimpleDateFormat("EEE", java.util.Locale.getDefault());
            for (int k = 0; k < n && k * step < items.length(); k++) { JSONObject it = items.optJSONObject(k * step); if (it == null) break;
                LinearLayout cell = new LinearLayout(outer.activity); cell.setOrientation(vertical ? HORIZONTAL : VERTICAL); cell.setGravity(vertical ? Gravity.CENTER_VERTICAL : Gravity.CENTER_HORIZONTAL); skyRow.addView(cell, vertical ? new LayoutParams(-1, 0, 1) : new LayoutParams(0, -2, 1));
                String when = daily ? (k == 0 ? "Hoje" : weekday.format(parseDay(it.optString("date")))) : (k == 0 ? "Agora" : it.optString("time"));
                TextView label = outer.pageText(when, vertical ? 11 : 12, 0xff91a8be, false); cell.addView(label, vertical ? new LayoutParams(outer.activity.dp(32), -2) : new LayoutParams(-2, -2));
                android.widget.ImageView icon = new android.widget.ImageView(outer.activity); icon.setImageDrawable(new PanelIcon(outer.weatherIcon(it.optInt("code", 3), daily || it.optInt("day", 1) == 1), outer.colors.get("text", 0xffeef2f6), outer.activity.dp(vertical ? 18 : 24)));
                int iconSize = outer.activity.dp(vertical ? 18 : 24); LayoutParams iconSpace = new LayoutParams(iconSize, iconSize); if (vertical) iconSpace.rightMargin = outer.activity.dp(5); else { iconSpace.topMargin = outer.activity.dp(8); iconSpace.bottomMargin = outer.activity.dp(8); } cell.addView(icon, iconSpace);
                String high = Math.round(it.optDouble(daily ? "high" : "temp")) + "°", low = daily ? " " + Math.round(it.optDouble("low")) + "°" : "";
                android.text.SpannableString temp = new android.text.SpannableString(high + low);
                temp.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, high.length(), 0);
                if (daily) { temp.setSpan(new android.text.style.ForegroundColorSpan(outer.colors.get("mutedText", 0xff8a94a3)), high.length(), temp.length(), 0); temp.setSpan(new android.text.style.RelativeSizeSpan(.8f), high.length(), temp.length(), 0); }
                TextView value = outer.pageText("", vertical ? 13 : 14, 0xffedf5ff, false); value.setSingleLine(true); value.setText(temp); cell.addView(value, vertical ? new LayoutParams(0, -2, 1) : new LayoutParams(-2, -2));
                int rain = it.isNull("rain") ? 0 : it.optInt("rain"); TextView drop = outer.activity.text(rain >= 20 ? rain + "%" : " ", vertical ? 10 : 11, 0xff7dd3fc, true); if (vertical) drop.setGravity(Gravity.RIGHT); cell.addView(drop, vertical ? new LayoutParams(outer.activity.dp(30), -2) : new LayoutParams(-2, -2)); // the original shows rain from 20 %
                if (!vertical) for (int c = 0; c < cell.getChildCount(); c++) if (cell.getChildAt(c) instanceof TextView) ((TextView)cell.getChildAt(c)).setGravity(Gravity.CENTER_HORIZONTAL);
            }
        }

        java.util.Date parseDay(String date) { try { java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US); return f.parse(date); } catch (java.text.ParseException e) { return new java.util.Date(); } }

        void renderSun(JSONObject sun, long now) {
            long rise = -1, set = -1; java.text.SimpleDateFormat iso = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm", java.util.Locale.US); iso.setTimeZone(outer.hostZone());
            if (sun != null) try { rise = iso.parse(sun.optString("sunrise")).getTime(); set = iso.parse(sun.optString("sunset")).getTime(); } catch (java.text.ParseException ignored) { }
            if (set <= rise) { skyArc.set(-1, false); skyLeft.setText(""); skyRight.setText(""); skySub.setText(""); skyMoonText.setText(""); skyMid.setText(sun == null ? "Carregando..." : "Dados solares indisponíveis"); return; }
            float f = Math.max(0, Math.min(1, (now - rise) / (float)(set - rise))); skyArc.set(f, now < rise || now > set);
            skyLeft.setText("↑ " + sun.optString("sunrise").substring(11, 16)); skyRight.setText(sun.optString("sunset").substring(11, 16) + " ↓");
            skyMid.setText(now < rise ? "Nasce em " + duration(rise - now) : now > set ? "Após o pôr do sol" : duration(set - now) + " de luz restante");
            long day = sun.isNull("daylight") ? (set - rise) : (long)(sun.optDouble("daylight") * 1000); skySub.setText("Dia " + duration(day) + (sun.isNull("uv") ? "" : " · UV " + Math.round(sun.optDouble("uv"))));
            double age = MoonDisc.age(now); skyMoonIcon.setAge(age); android.text.SpannableString moon = new android.text.SpannableString("\ufffc  " + outer.MOON_NAMES[MoonDisc.phase(age)] + " · " + Math.round(MoonDisc.illumination(age) * 100) + "%"); moon.setSpan(new CenteredIconSpan(skyMoonIcon), 0, 1, 0); skyMoonText.setText(moon);
        }

        void renderAir(JSONObject air) {
            skySub.setText(air == null ? "" : air.optString("city", ""));
            double aqi = air == null || air.isNull("european_aqi") ? -1 : air.optDouble("european_aqi", -1);
            int color = 0xff8a94a3; String band = "";
            for (Object[] b : outer.AQI_BANDS) if (aqi >= 0 && aqi <= (Integer)b[0]) { band = (String)b[1]; color = (Integer)b[2]; break; }
            if (skyHeaderTitle != null) skyHeaderTitle.setTextColor(outer.colors.get("title", color));
            skyValue.setTextColor(aqi >= 0 ? color : outer.colors.get("text", 0xffeef2f6)); skyValue.setText(aqi >= 0 ? String.valueOf(Math.round(aqi)) : "—"); skyNote.setText(aqi >= 0 ? band + " · Índice europeu" : air == null ? "Carregando..." : "Indisponível");
            String key = air == null ? "" : air.toString(); if (key.equals(skyKey)) return; skyKey = key; skyRow.removeAllViews();
            if (air != null) for (String[] p : new String[][] {{"pm2_5", "PM2.5"}, {"pm10", "PM10"}, {"ozone", "O₃"}, {"nitrogen_dioxide", "NO₂"}}) if (!air.isNull(p[0])) {
                TextView chip = outer.pageText(p[1] + " " + Math.round(air.optDouble(p[0])), 11, 0xffedf5ff, false); chip.setSingleLine(true); chip.setPadding(outer.activity.dp(6), outer.activity.dp(3), outer.activity.dp(6), outer.activity.dp(3)); outer.activity.background(chip, outer.activity.shape(0x14ffffff, 0x1fffffff));
                LayoutParams space = new LayoutParams(-2, -2); space.rightMargin = outer.activity.dp(4); skyRow.addView(chip, space); }
        }

        String duration(long ms) { long m = Math.max(0, ms / 60000); return m >= 60 ? m / 60 + " h " + m % 60 + " min" : m + " min"; }

        /** Big icon and temperature plus a two-line summary, shared by the clock and the weather widget. */
        void fillWeather(JSONObject wx, TextView temp, TextView meta, int iconSize, boolean boldFirstLine) {
            if (wx == null || wx.isNull("temperature")) { temp.setText(""); temp.setCompoundDrawables(null, null, null, null); temp.setTag(null); meta.setText("Clima indisponível"); return; }
            int code = wx.optInt("code", -1); String icon = outer.weatherIcon(code, wx.isNull("isDay") || wx.optInt("isDay", 1) == 1);
            if (!icon.equals(temp.getTag())) { temp.setTag(icon); temp.setCompoundDrawables(new PanelIcon(icon, outer.colors.get("text", 0xffeef2f6), iconSize), null, null, null); }
            temp.setText(Math.round(wx.optDouble("temperature")) + "°");
            String details = ""; if (!wx.isNull("high") && !wx.isNull("low")) details += "↑" + Math.round(wx.optDouble("high")) + "°  ↓" + Math.round(wx.optDouble("low")) + "°"; if (!wx.isNull("feelsLike")) details += (details.length() > 0 ? "  ·  " : "") + "Sensação " + Math.round(wx.optDouble("feelsLike")) + "°";
            String summary = outer.weatherName(code) + " · " + wx.optString("city", "");
            android.text.SpannableString text = new android.text.SpannableString(summary + (details.length() > 0 ? "\n" + details : ""));
            if (boldFirstLine) text.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, summary.length(), 0);
            if (details.length() > 0) text.setSpan(new android.text.style.ForegroundColorSpan(outer.colors.get("mutedText", 0xff8a94a3)), text.length() - details.length(), text.length(), 0);
            meta.setText(text);
        }

        // ---- world clocks, after the original's W.worldclock: one column per zone (rows when taller), name, time, "Hoje, +5h"
        void renderWorldClock(JSONObject data) {
            JSONArray listed = options.optJSONArray("zones"); ArrayList<String[]> zones = new ArrayList<String[]>();
            String[] defaults = { "Tallinn=Europe/Tallinn", "Istanbul=Europe/Istanbul", "London=Europe/London", "New York=America/New_York", "Tokyo=Asia/Tokyo" };
            int count = listed != null && listed.length() > 0 ? listed.length() : defaults.length;
            for (int i = 0; i < Math.min(12, count); i++) { String z = listed != null && listed.length() > 0 ? listed.optString(i, "") : defaults[i]; int eq = z.indexOf('=');
                zones.add(eq > 0 ? new String[] { z.substring(0, eq).trim(), z.substring(eq + 1).trim() } : new String[] { z.substring(z.lastIndexOf('/') + 1).replace('_', ' '), z.trim() }); }
            long now = outer.nowMillis(); boolean vertical = box.getHeight() > box.getWidth() * 1.1f;
            String key = (now / 60000) + ":" + outer.hostZone().getRawOffset() + ":" + vertical + ":" + box.getWidth() + (outer.payload == null ? "" : String.valueOf(outer.payload.optJSONObject("timezoneOffsets"))); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            if (caption.getContentDescription() == null) caption.setVisibility(GONE);
            LinearLayout row = new LinearLayout(outer.activity); row.setOrientation(vertical ? VERTICAL : HORIZONTAL); content.addView(row, new LayoutParams(-1, 0, 1));
            java.util.TimeZone home = outer.hostZone(); java.util.Calendar here = java.util.Calendar.getInstance(home); here.setTimeInMillis(now);
            float d = outer.activity.getResources().getDisplayMetrics().density; int cell = (int)((vertical ? box.getHeight() / Math.max(1, zones.size()) : box.getWidth() / Math.max(1, zones.size())) / d);
            for (int i = 0; i < zones.size(); i++) {
                String[] z = zones.get(i); java.util.TimeZone zone = outer.zoneFromHost(z[1]);
                LinearLayout col = new LinearLayout(outer.activity); col.setOrientation(VERTICAL); col.setGravity(Gravity.CENTER);
                if (i > 0) { View line = new View(outer.activity); line.setBackgroundColor(outer.colors.get("border", 0x14ffffff)); row.addView(line, vertical ? new LayoutParams(-1, 1) : new LayoutParams(1, -1)); }
                row.addView(col, vertical ? new LayoutParams(-1, 0, 1) : new LayoutParams(0, -1, 1));
                TextView name = outer.pageText(z[0].toUpperCase(java.util.Locale.getDefault()), 11, 0xff91a8be, true); name.setSingleLine(true); name.setEllipsize(android.text.TextUtils.TruncateAt.END); name.setGravity(Gravity.CENTER); col.addView(name);
                TextView time = outer.pageText(zone == null ? "??" : "", Math.max(14, Math.min(40, (int)(Math.min(vertical ? box.getHeight() / Math.max(1, zones.size()) : box.getHeight(), vertical ? box.getWidth() : box.getWidth() / Math.max(1, zones.size())) / d * .3f))), 0xffedf5ff, false); time.setTypeface(outer.activity.light()); time.setIncludeFontPadding(false); time.setGravity(Gravity.CENTER); time.setSingleLine(true); col.addView(time);
                TextView sub = outer.pageText(zone == null ? "fuso desconhecido" : "", Math.max(8, Math.min(11, (vertical ? 99 : cell) / 7)), 0xff91a8be, false); sub.setGravity(Gravity.CENTER); sub.setSingleLine(true); col.addView(sub); // fit "Amanhã, +5h" in narrow columns
                if (zone == null) continue;
                java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()); f.setTimeZone(zone); time.setText(f.format(new java.util.Date(now)));
                java.util.Calendar there = java.util.Calendar.getInstance(zone); there.setTimeInMillis(now);
                int dayDiff = there.get(java.util.Calendar.YEAR) * 400 + there.get(java.util.Calendar.DAY_OF_YEAR) - here.get(java.util.Calendar.YEAR) * 400 - here.get(java.util.Calendar.DAY_OF_YEAR); dayDiff = Integer.signum(dayDiff);
                double diffH = (zone.getOffset(now) - home.getOffset(now)) / 3600000.0; String day = dayDiff > 0 ? "Amanhã" : dayDiff < 0 ? "Ontem" : "Hoje";
                String hours = diffH == Math.rint(diffH) ? String.valueOf((long)Math.abs(diffH)) : String.valueOf(Math.abs(diffH)).replace('.', ',');
                sub.setText(diffH == 0 ? day : day + ", " + (diffH > 0 ? "+" : "−") + hours + "h");
            }
        }

        // ---- rings for gauge, quota ring and the tablet battery, like ringSvg(): track, arc from the top, value in the middle
        Ring ringIn(LinearLayout parent, int color) {
            Ring ring = new Ring(outer.activity, color); LayoutParams rs = new LayoutParams(-1, 0, 1); parent.addView(ring, rs); return ring;
        }

        void renderGauge(JSONObject data) {
            String metric = options.optString("metric", "cpu"); String[] parts = outer.metricParts(metric, data); JSONObject pc = data.optJSONObject("pc");
            double pct;
            if (metric.equals("ram")) pct = pc == null || pc.optDouble("ramTotalGb", 0) <= 0 ? 0 : pc.optDouble("ramUsedGb", 0) * 100 / pc.optDouble("ramTotalGb");
            else { double v = 0; try { v = Double.parseDouble(parts[0].replace(',', '.')); } catch (NumberFormatException e) { } if (metric.equals("net") || metric.equals("down") || metric.equals("up")) { JSONObject p2 = data.optJSONObject("pc"); double bps = p2 == null ? 0 : p2.optDouble(metric.equals("up") ? "netUpBps" : "netDownBps", 0) / 1024; pct = bps * 100 / outer.metricMax(metric); } else pct = v * 100 / outer.metricMax(metric); }
            int base = outer.colors.get("title", outer.metricColor(metric)); boolean hot = metric.equals("gputemp") || metric.equals("cputemp") || metric.equals("hotspot");
            int color = hot ? (pct > 85 ? 0xffef4444 : pct > 75 ? 0xfff59e0b : base) : pct >= 95 ? 0xffef4444 : pct >= 85 ? 0xfff59e0b : base;
            if (gaugeRing == null) { content.removeAllViews(); if (caption.getContentDescription() == null) caption.setVisibility(GONE); content.setGravity(Gravity.CENTER_HORIZONTAL);
                gaugeRing = ringIn(content, color); gaugeLabel = outer.pageText(outer.chartShort(metric), 11, base, true); gaugeLabel.setGravity(Gravity.CENTER); content.addView(gaugeLabel, new LayoutParams(-1, -2));
                gaugeSub = outer.pageText("", 11, 0xff91a8be, false); gaugeSub.setGravity(Gravity.CENTER); gaugeSub.setSingleLine(true); gaugeSub.setEllipsize(android.text.TextUtils.TruncateAt.END); content.addView(gaugeSub, new LayoutParams(-1, -2)); }
            gaugeRing.set((float)pct, color, parts[0], parts[1], -1); gaugeSub.setText(parts[2]); gaugeSub.setVisibility(box.getHeight() / outer.activity.getResources().getDisplayMetrics().density > 120 ? VISIBLE : GONE);
        }

        void renderBattery() {
            android.content.Intent b = outer.activity.registerReceiver(null, new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)); // sticky: no receiver kept
            int level = b == null ? -1 : b.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) * 100 / Math.max(1, b.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100));
            boolean plugged = b != null && b.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0; float temp = b == null ? 0 : b.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
            if (gaugeRing == null) { content.removeAllViews(); if (caption.getContentDescription() == null) caption.setVisibility(GONE);
                gaugeRing = ringIn(content, 0xff84cc16); gaugeLabel = outer.pageText("TABLET", 11, 0xff8a94a3, true); gaugeLabel.setGravity(Gravity.CENTER); content.addView(gaugeLabel, new LayoutParams(-1, -2));
                gaugeSub = outer.pageText("", 11, 0xff91a8be, false); gaugeSub.setGravity(Gravity.CENTER); gaugeSub.setSingleLine(true); gaugeSub.setEllipsize(android.text.TextUtils.TruncateAt.END); content.addView(gaugeSub, new LayoutParams(-1, -2)); }
            int color = plugged ? 0xff22c55e : level <= 20 ? 0xffef4444 : level <= 40 ? 0xfff59e0b : 0xff84cc16;
            gaugeRing.set(Math.max(0, level), color, level < 0 ? "—" : String.valueOf(level), level < 0 ? "" : "%", -1); gaugeLabel.setTextColor(color);
            gaugeSub.setText((plugged ? "Carregando" : "Na bateria") + (temp > 0 ? " · " + Math.round(temp) + "°C" : "")); // Android 2.3 fonts have no ⚡ glyph
        }
}
