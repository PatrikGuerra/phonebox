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

abstract class CardMedia extends CardQuota {

        void initVolume() {
            content.removeAllViews(); skyHeader(options.optString("title", "").length() > 0 ? options.optString("title") : "Volume", 0xff8a94a3);
            volRow = new LinearLayout(outer.activity); volRow.setGravity(Gravity.CENTER); LayoutParams rs = new LayoutParams(-1, 0, 1); rs.topMargin = outer.activity.dp(6); content.addView(volRow, rs);
            volBar = outer.new VolumeBar((Card)this); volValue = outer.pageText("--", 20, 0xffedf5ff, false); volValue.setGravity(Gravity.CENTER);
            LinearLayout buttons = new LinearLayout(outer.activity); buttons.setGravity(Gravity.CENTER); LayoutParams bs = new LayoutParams(-1, -2); bs.topMargin = outer.activity.dp(8); content.addView(buttons, bs);
            volMute = roundAction(buttons, "", "mute"); outer.activity.configuredIcon(volMute, "lucide:volume-x", outer.colors.get("text", 0xffeef2f6)); if (volMute.getText().length() == 0) volMute.setText("×"); volMute.setContentDescription("Silenciar");
            volDown = roundAction(buttons, "−", "down"); volDown.setContentDescription("Diminuir volume"); volUp = roundAction(buttons, "+", "up"); volUp.setContentDescription("Aumentar volume");
        }

        Button roundAction(LinearLayout row, String text, final String op) {
            Button b = outer.activity.actionButton(text); b.setTextSize(18); outer.activity.roundButton(b, 0x14ffffff); int size = outer.activity.dp(42); LayoutParams s = new LayoutParams(size, size); if (row.getChildCount() > 0) s.leftMargin = outer.activity.dp(8); row.addView(b, s);
            b.setOnClickListener(new OnClickListener() { public void onClick(View v) { outer.activity.send("media-volume", "", op, null, null); } }); return b;
        }

        void volumeShown(int level, boolean muted) { volValue.setText(muted ? "mudo" : level + "%"); }

        void renderVolume(JSONObject data) {
            boolean vertical = box.getHeight() > box.getWidth() * 1.15f; // same test as the original
            if (volVertical == null || volVertical != vertical) {
                volVertical = vertical; volRow.removeAllViews(); volRow.setOrientation(vertical ? VERTICAL : HORIZONTAL); volBar.vertical = vertical;
                if (vertical) { volRow.addView(volValue, new LayoutParams(-2, -2)); LayoutParams b = new LayoutParams(outer.activity.dp(56), 0, 1); b.topMargin = outer.activity.dp(8); volRow.addView(volBar, b); } // column-reverse: value above the bar
                else { volRow.addView(volBar, new LayoutParams(0, outer.activity.dp(26), 1)); LayoutParams v = new LayoutParams(-2, -2); v.leftMargin = outer.activity.dp(10); volRow.addView(volValue, v); }
            }
            JSONObject a = data.optJSONObject("audio"); boolean available = a != null && a.optBoolean("canControl", true) && !a.isNull("volume");
            volBar.setEnabled(available); volMute.setEnabled(available); volDown.setEnabled(available); volUp.setEnabled(available);
            if (a == null || a.isNull("volume")) { volValue.setText("n/d"); volBar.level = 0; volBar.invalidate(); return; }
            if (!volBar.dragging) { volBar.level = Math.max(0, Math.min(100, a.optInt("volume"))); volBar.muted = a.optBoolean("muted"); volBar.invalidate(); volumeShown(volBar.level, volBar.muted); }
        }

        void initAgenda() {
            content.removeAllViews();
            String title = options.optString("title", "");
            if (type.equals("agenda")) { chartSub = skyHeader(title.length() > 0 ? title : "Agenda", 0xff60a5fa); agendaList = new LinearLayout(outer.activity); agendaList.setOrientation(VERTICAL); content.addView(agendaList, new LayoutParams(-1, -2)); return; }
            chartSub = skyHeader(title.length() > 0 ? title : "A seguir", 0xff8a94a3);
            nuWhen = outer.pageText("", 13, 0xffedf5ff, true); content.addView(nuWhen);
            nuTitle = outer.pageText("", 22, 0xffedf5ff, true); nuTitle.setMaxLines(2); nuTitle.setEllipsize(android.text.TextUtils.TruncateAt.END); content.addView(nuTitle, new LayoutParams(-1, 0, 1));
            nuMeta = outer.pageText("", 12, 0xff91a8be, false); nuMeta.setSingleLine(true); nuMeta.setEllipsize(android.text.TextUtils.TruncateAt.END); content.addView(nuMeta);
            nuSpace = new LayoutParams(-1, outer.activity.dp(6)); nuSpace.topMargin = outer.activity.dp(6);
        }

        String hm(long ms) { java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()); f.setTimeZone(outer.hostZone()); return f.format(new java.util.Date(ms)); }

        long dayStart(long ms) { java.util.Calendar c = java.util.Calendar.getInstance(outer.hostZone()); c.setTimeInMillis(ms); c.set(java.util.Calendar.HOUR_OF_DAY, 0); c.set(java.util.Calendar.MINUTE, 0); c.set(java.util.Calendar.SECOND, 0); c.set(java.util.Calendar.MILLISECOND, 0); return c.getTimeInMillis(); }

        String dayName(long ms, long now) { long diff = Math.round((dayStart(ms) - dayStart(now)) / 86400000.0); if (diff == 0) return "Hoje"; if (diff == 1) return "Amanhã"; java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("EEE, d MMM", java.util.Locale.getDefault()); f.setTimeZone(outer.hostZone()); return f.format(new java.util.Date(ms)); }

        String until(long ms, long now) { long m = Math.round((ms - now) / 60000.0); return m < 1 ? "agora" : m < 60 ? "em " + m + " min" : m < 1440 ? "em " + (m / 60) + " h " + (m % 60) + " min" : ""; }

        int eventColor(JSONObject e) { String c = e.optString("color", ""); try { return c.length() == 7 ? android.graphics.Color.parseColor(c) : 0xff60a5fa; } catch (IllegalArgumentException ex) { return 0xff60a5fa; } }

        /** Events still running or ahead, from the selected calendars (option `calendars`, comma separated). */
        ArrayList<JSONObject> events(JSONObject data, long now, long until, boolean timedOnly) {
            JSONObject cal = data.optJSONObject("calendar"); JSONArray all = cal == null ? null : cal.optJSONArray("events"); ArrayList<JSONObject> out = new ArrayList<JSONObject>();
            String only = "," + options.optString("calendars", "").toLowerCase(java.util.Locale.ROOT).replace(" ", "") + ",";
            if (all != null) for (int i = 0; i < all.length(); i++) { JSONObject e = all.optJSONObject(i); if (e == null || e.optLong("end") <= now || e.optLong("start") >= until || (timedOnly && e.optBoolean("allDay"))) continue;
                if (only.length() > 2 && !only.contains("," + e.optString("calendar").toLowerCase(java.util.Locale.ROOT).replace(" ", "") + ",")) continue; out.add(e); }
            Collections.sort(out, new Comparator<JSONObject>() { public int compare(JSONObject a, JSONObject b) { return Long.valueOf(a.optLong("start")).compareTo(b.optLong("start")); } });
            return out;
        }

        void renderAgenda(JSONObject data) {
            long now = outer.nowMillis(); JSONObject cal = data.optJSONObject("calendar");
            if (type.equals("nextup")) { renderNextUp(data, now); return; }
            double days = Math.max(1, Math.min(14, options.optDouble("days", 7)));
            ArrayList<JSONObject> list = events(data, now, dayStart(now) + (long)(days * 86400000L), false);
            JSONObject cur = null, next = null; for (JSONObject e : list) if (!e.optBoolean("allDay")) { if (cur == null && e.optLong("start") <= now) cur = e; if (next == null && e.optLong("start") > now) next = e; }
            String key = list.toString() + now / 30000; if (key.equals(contentKey)) return; contentKey = key; agendaList.removeAllViews();
            chartSub.setText(cal != null && cal.optInt("errors") > 0 ? "erro em um calendário" : "");
            if (cal == null || cal.length() == 0) { agendaList.addView(outer.pageText("Carregando...", 13, 0xff91a8be, false)); return; }
            if (list.isEmpty()) { agendaList.addView(outer.pageText(cal.isNull("updated") ? "Adicione um calendário em Configurações › Geral" : "Nada nos próximos " + (int)days + " dias", 13, 0xff91a8be, false)); return; }
            String lastDay = "";
            for (JSONObject e : list) {
                long at = Math.max(now, e.optLong("start")); String day = dayName(at, now);
                if (!day.equals(lastDay)) { TextView h = outer.pageText(day.toUpperCase(java.util.Locale.getDefault()), 11, 0xff91a8be, true); LayoutParams hs = new LayoutParams(-1, -2); hs.topMargin = lastDay.length() == 0 ? 0 : outer.activity.dp(6); agendaList.addView(h, hs); lastDay = day; }
                boolean isNow = e == cur; int color = eventColor(e);
                LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(outer.activity.dp(6), outer.activity.dp(4), outer.activity.dp(6), outer.activity.dp(4));
                if (isNow) outer.activity.background(row, outer.activity.shape(color & 0x00ffffff | 0x2e000000, 0));
                View dot = new View(outer.activity); android.graphics.drawable.GradientDrawable circle = new android.graphics.drawable.GradientDrawable(); circle.setShape(android.graphics.drawable.GradientDrawable.OVAL); circle.setColor(color); outer.activity.background(dot, circle); LayoutParams dotSpace = new LayoutParams(outer.activity.dp(8), outer.activity.dp(8)); dotSpace.rightMargin = outer.activity.dp(8); row.addView(dot, dotSpace);
                TextView time = outer.pageText(e.optBoolean("allDay") ? "dia todo" : hm(e.optLong("start")), 13, 0xff91a8be, false); row.addView(time, new LayoutParams(outer.activity.dp(58), -2));
                String loc = options.optBoolean("location", true) ? e.optString("location", "") : ""; android.text.SpannableString t = new android.text.SpannableString(e.optString("title") + (loc.length() > 0 ? " · " + loc : ""));
                if (loc.length() > 0) { t.setSpan(new android.text.style.ForegroundColorSpan(outer.colors.get("mutedText", 0xff8a94a3)), t.length() - loc.length() - 3, t.length(), 0); t.setSpan(new android.text.style.RelativeSizeSpan(.86f), t.length() - loc.length() - 3, t.length(), 0); }
                TextView title = outer.pageText("", 14, 0xffedf5ff, false); title.setText(t); title.setSingleLine(true); title.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(title, new LayoutParams(0, -2, 1));
                String whenText = isNow ? "até " + hm(e.optLong("end")) : e == next ? until(e.optLong("start"), now) : "";
                if (whenText.length() > 0) { TextView when = outer.activity.text(whenText, 12, color, true); when.setPadding(outer.activity.dp(8), 0, 0, 0); row.addView(when); }
                agendaList.addView(row, new LayoutParams(-1, -2));
            }
        }

        void renderNextUp(JSONObject data, long now) {
            JSONObject cal = data.optJSONObject("calendar"); ArrayList<JSONObject> list = events(data, now, Long.MAX_VALUE, true);
            JSONObject cur = null, next = null; for (JSONObject e : list) { if (cur == null && e.optLong("start") <= now) cur = e; if (next == null && e.optLong("start") > now) next = e; }
            JSONObject ev = cur != null ? cur : next;
            if (nuBar != null) { content.removeView(nuBar); nuBar = null; }
            if (ev == null) { nuWhen.setText(""); nuMeta.setText(""); nuTitle.setText(cal == null || cal.length() == 0 ? "Carregando..." : cal.isNull("updated") && list.isEmpty() ? "Adicione um calendário em Configurações › Geral" : "Nenhum evento"); return; }
            int color = eventColor(ev); long target = cur != null ? ev.optLong("end") : ev.optLong("start"); long left = Math.round((target - now) / 60000.0);
            String dur = left < 60 ? Math.max(1, left) + " min" : (left / 60) + " h " + (left % 60) + " min";
            boolean sameDay = dayStart(ev.optLong("start")) == dayStart(now);
            java.text.SimpleDateFormat weekday = new java.text.SimpleDateFormat("EEEE", java.util.Locale.getDefault()); weekday.setTimeZone(outer.hostZone());
            nuWhen.setTextColor(color); nuWhen.setText((cur != null ? "agora · faltam " + dur : sameDay || left < 720 ? "em " + dur : weekday.format(new java.util.Date(ev.optLong("start")))).toUpperCase(java.util.Locale.getDefault()));
            nuTitle.setText(ev.optString("title"));
            String meta = hm(ev.optLong("start")) + "–" + hm(ev.optLong("end")); if (ev.optString("location", "").length() > 0) meta += " · " + ev.optString("location"); if (cur != null && next != null) meta += " · depois " + next.optString("title") + " às " + hm(next.optLong("start"));
            nuMeta.setText(meta);
            if (cur != null) { float share = Math.min(1, (now - ev.optLong("start")) / (float)Math.max(1, ev.optLong("end") - ev.optLong("start"))); nuBar = new Bar(outer.activity, share, color); content.addView(nuBar, nuSpace); }
        }

        void initClock(float scale) {
            clockWarning = caption.getContentDescription() != null; caption.setVisibility(GONE); // bare like the original; the warning moves to the status line
            content.removeAllViews();
            boolean centered = options.optString("align", "start").equals("center");
            content.setGravity(centered ? Gravity.CENTER_HORIZONTAL : Gravity.LEFT);
            clockStatus = outer.pageText("", 12, 0xff91a8be, false); clockStatus.setTextSize(12 * scale); clockStatus.setSingleLine(true); clockStatus.setEllipsize(android.text.TextUtils.TruncateAt.END); content.addView(clockStatus);
            clockStatus.setVisibility(options.optBoolean("status", true) || clockWarning ? VISIBLE : GONE);
            if (clockWarning) { clockStatus.setClickable(true); clockStatus.setContentDescription(caption.getContentDescription()); clockStatus.setOnClickListener(new OnClickListener() { public void onClick(View v) { caption.performClick(); } }); }
            clockTime = outer.pageText("--:--", 48, outer.colors.get("text", 0xffedf5ff), false); clockTime.setTypeface(outer.activity.light()); clockTime.setIncludeFontPadding(false);
            clockTime.setTextSize(48 * scale); clockTime.setSingleLine(true); content.addView(clockTime);
            clockDate = outer.pageText("", 17, 0xffc9d1db, false); clockDate.setTextSize(17 * scale); content.addView(clockDate);
            clockDate.setVisibility(options.optBoolean("date", true) ? VISIBLE : GONE);
            LinearLayout wx = new LinearLayout(outer.activity); wx.setGravity(Gravity.CENTER_VERTICAL); LayoutParams wxSpace = new LayoutParams(-2, -2); wxSpace.topMargin = outer.activity.dp(8); content.addView(wx, wxSpace);
            clockTemp = outer.pageText("", 30, 0xffedf5ff, false); clockTemp.setTextSize(30 * scale); clockTemp.setTypeface(outer.activity.light()); clockTemp.setCompoundDrawablePadding(outer.activity.dp(8)); wx.addView(clockTemp);
            clockWeather = outer.pageText("", 13, 0xffedf5ff, false); clockWeather.setTextSize(13 * scale); clockWeather.setPadding(outer.activity.dp(10), 0, 0, 0); wx.addView(clockWeather);
            wx.setVisibility(options.optBoolean("weather", true) ? VISIBLE : GONE);
            updateClock();
        }

        /** Fits the time to the card like the original's --tf share of the widget height, capped by its width. */
        void fitClock() {
            int h = box.getHeight() - box.getPaddingTop() - box.getPaddingBottom(), w = box.getWidth() - box.getPaddingLeft() - box.getPaddingRight(); if (h <= 0 || w <= 0) return;
            float share = .84f - (clockStatus.getVisibility() == VISIBLE ? .1f : 0) - (clockDate.getVisibility() == VISIBLE ? .11f : 0) - (((View)clockTemp.getParent()).getVisibility() == VISIBLE ? .2f : 0);
            float size = Math.min(h * share, w * .30f);
            if (Math.abs(clockTime.getTextSize() - size) > 1) clockTime.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size);
        }

        void updateStatus() {
            if (outer.payload == null) return;
            android.text.SpannableStringBuilder s = new android.text.SpannableStringBuilder();
            s.append("●"); s.setSpan(new android.text.style.ForegroundColorSpan(outer.isConnected ? 0xff22c55e : 0xffef4444), 0, 1, 0);
            s.append("  ").append(outer.isConnected ? outer.payload.optString("host", "PC") : "PC não conectado");
            JSONObject update = outer.payload.optJSONObject("update");
            if (update != null && update.optString("latest", "").length() > 0) { s.append("  ·  "); int at = s.length(); s.append("↑ ").append(update.optString("latest")).append(" disponível"); s.setSpan(new android.text.style.ForegroundColorSpan(0xff93c5fd), at, s.length(), 0); s.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), at, s.length(), 0); }
            if (clockWarning) { s.append("   "); int at = s.length(); s.append("!"); android.graphics.drawable.Drawable sign = new PanelIcon("warning", 0xffffbe68, outer.activity.dp(16)); s.setSpan(new CenteredIconSpan(sign), at, s.length(), 0); } // Android 2.3 fonts have no ⚠ glyph
            clockStatus.setText(s);
        }

        void updateClock() {
            if (clockTime == null) return;
            if (outer.hostEpoch <= 0) { clockTime.setText("--:--"); clockDate.setText(""); }
            else {
                JSONObject layout = outer.payload == null ? null : outer.payload.optJSONObject("layout");
                JSONObject display = layout == null ? null : layout.optJSONObject("display");
                boolean h12 = display != null && display.optBoolean("hour12", false);
                boolean seconds = display == null || display.optBoolean("showSeconds", true);
                java.util.Date now = new java.util.Date(outer.nowMillis());
                java.text.SimpleDateFormat time = new java.text.SimpleDateFormat(h12 ? "h:mm" : "HH:mm", java.util.Locale.getDefault());
                time.setTimeZone(outer.hostZone()); String main = time.format(now);
                java.text.SimpleDateFormat sec = new java.text.SimpleDateFormat("ss", java.util.Locale.getDefault()); sec.setTimeZone(outer.hostZone());
                String suffix = seconds ? " " + sec.format(now) : "";
                if (h12) { java.text.SimpleDateFormat period = new java.text.SimpleDateFormat(" a", java.util.Locale.getDefault()); period.setTimeZone(outer.hostZone()); suffix += period.format(now); }
                android.text.SpannableString text = new android.text.SpannableString(main + suffix);
                int colon = main.indexOf(':'); if (colon >= 0) text.setSpan(new android.text.style.ForegroundColorSpan(clockTime.getCurrentTextColor() & 0x00ffffff | 0x8c000000), colon, colon + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                if (suffix.length() > 0) { text.setSpan(new android.text.style.RelativeSizeSpan(.22f), main.length(), text.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); text.setSpan(new android.text.style.SuperscriptSpan(), main.length(), text.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); text.setSpan(new android.text.style.ForegroundColorSpan(outer.colors.get("mutedText", 0xff8a94a3)), main.length(), text.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); }
                clockTime.setText(text); fitClock();
                java.text.SimpleDateFormat date = new java.text.SimpleDateFormat("EEEE, d MMMM", java.util.Locale.getDefault()); date.setTimeZone(outer.hostZone()); clockDate.setText(date.format(now));
            }
            updateStatus();
            fillWeather(outer.payload == null ? null : outer.payload.optJSONObject("weather"), clockTemp, clockWeather, outer.activity.dp(32), false);
        }

        void styleMediaSeek(SeekBar seek, int height) {
            android.graphics.drawable.GradientDrawable track = new android.graphics.drawable.GradientDrawable(); track.setColor(0x1fffffff); track.setCornerRadius(outer.activity.dp(2));
            android.graphics.drawable.GradientDrawable progress = new android.graphics.drawable.GradientDrawable(); progress.setColor(outer.colors.get("text", 0xffeef2f6)); progress.setCornerRadius(outer.activity.dp(2));
            android.graphics.drawable.ClipDrawable clip = new android.graphics.drawable.ClipDrawable(progress, Gravity.LEFT, android.graphics.drawable.ClipDrawable.HORIZONTAL);
            android.graphics.drawable.LayerDrawable layers = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] { track, clip });
            layers.setId(0, android.R.id.background); layers.setId(1, android.R.id.progress);
            int inset = outer.activity.dp((height - 4) / 2); layers.setLayerInset(0, 0, inset, 0, inset); layers.setLayerInset(1, 0, inset, 0, inset);
            seek.setProgressDrawable(layers); android.graphics.drawable.GradientDrawable thumb = new android.graphics.drawable.GradientDrawable(); thumb.setShape(android.graphics.drawable.GradientDrawable.OVAL); thumb.setColor(outer.colors.get("text", 0xffeef2f6)); thumb.setSize(outer.activity.dp(14), outer.activity.dp(14)); seek.setThumb(thumb);
            // Keep the whole thumb inside the bar so it is not clipped or drawn over neighbours.
            int half = outer.activity.dp(7); seek.setPadding(half, 0, half, 0); seek.setThumbOffset(half);
        }

        void initMedia() {
            content.removeAllViews();
            if (type.equals("media")) {
                if (caption.getContentDescription() == null) caption.setVisibility(GONE); // the original shows its MEDIA label next to the cover instead
                LinearLayout header = new LinearLayout(outer.activity); header.setGravity(Gravity.CENTER_VERTICAL); content.addView(header, new LayoutParams(-1, 0, 1)); // grows like the original's .m-top (flex: 1)
                int ambient = outer.colors.get("icon", outer.accent) & 0x00ffffff;
                android.graphics.drawable.GradientDrawable coverFill = new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[] { ambient | 0x59000000, 0x0affffff }); coverFill.setCornerRadius(outer.activity.dp(12));
                android.widget.FrameLayout cover = new android.widget.FrameLayout(outer.activity); outer.activity.background(cover, coverFill); header.addView(cover, new LayoutParams(outer.activity.dp(84), outer.activity.dp(84)));
                mediaPlaceholder = outer.pageText("♪", 34, 0x80ffffff, false); mediaPlaceholder.setGravity(Gravity.CENTER); cover.addView(mediaPlaceholder, new android.widget.FrameLayout.LayoutParams(-1, -1));
                mediaImage = new android.widget.ImageView(outer.activity); mediaImage.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP); cover.addView(mediaImage, new android.widget.FrameLayout.LayoutParams(-1, -1)); mediaImage.setVisibility(GONE);
                LinearLayout labels = new LinearLayout(outer.activity); labels.setOrientation(VERTICAL); labels.setPadding(outer.activity.dp(14), 0, 0, 0); header.addView(labels, new LayoutParams(0, -2, 1));
                String appLabel = options.optString("title", ""); labels.addView(outer.pageText((appLabel.length() > 0 ? appLabel : "Mídia").toUpperCase(java.util.Locale.getDefault()), 11, outer.colors.get("title", ambient | 0xff000000), true));
                mediaTitle = outer.pageText("Nada em reprodução", 19, 0xffedf5ff, true); mediaTitle.setMaxLines(2); labels.addView(mediaTitle);
                mediaArtist = outer.pageText("Pressione reproduzir", 13, 0xff91a8be, false); mediaArtist.setMaxLines(2); labels.addView(mediaArtist);
            } else { mediaTitle = outer.pageText("Nenhuma mídia ativa", 14, 0xffedf5ff, true); content.addView(mediaTitle); }
            mediaSeek = new SeekBar(outer.activity); mediaSeek.setContentDescription("Posição da faixa"); mediaSeek.setMax(1000); mediaSeek.setBackgroundColor(android.graphics.Color.TRANSPARENT); styleMediaSeek(mediaSeek, 28); content.addView(mediaSeek, new LayoutParams(-1, outer.activity.dp(28)));
            LinearLayout times = new LinearLayout(outer.activity); content.addView(times, new LayoutParams(-1, -2));
            mediaTime = outer.pageText("0:00", 11, 0xff91a8be, false); times.addView(mediaTime, new LayoutParams(0, -2, 1));
            mediaTotal = outer.pageText("0:00", 11, 0xff91a8be, false); mediaTotal.setGravity(Gravity.RIGHT); times.addView(mediaTotal, new LayoutParams(-2, -2));
            mediaSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() { public void onProgressChanged(SeekBar b, int progress, boolean fromUser) { if (fromUser) times(mediaDuration * progress / 1000, mediaDuration); } public void onStartTrackingTouch(SeekBar b) { mediaDragging = true; draggingTrack = mediaTrack; } public void onStopTrackingTouch(SeekBar b) { mediaDragging = false; if (draggingTrack.equals(mediaTrack) && mediaDuration > 0) outer.activity.sendMedia(type.equals("media") ? "media" : "deck-media", mediaPlayer, "seek", mediaDuration * b.getProgress() / 1000, draggingTrack); } });
            if (!type.equals("media-seek")) { LinearLayout row = new ButtonRow(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rowSpace = new LayoutParams(-1, -2); rowSpace.topMargin = outer.activity.dp(4); content.addView(row, rowSpace);
                for (final String op : new String[] {"prev", "playpause", "next"}) { boolean play = op.equals("playpause"); Button b = outer.pageButton(""); if (play) outer.activity.roundButton(b, outer.colors.get("text", 0xffeef2f6)); else outer.activity.flatButton(b);
                    if (play) mediaPlay = b; else outer.activity.icon(b, op.equals("prev") ? "previous" : "next", op.equals("prev") ? "Faixa anterior" : "Próxima faixa", outer.colors.get("text", 0xffeef2f6));
                    row.addView(b, new LayoutParams(outer.activity.dp(play ? 52 : 36), outer.activity.dp(play ? 52 : 44))); b.setOnClickListener(new OnClickListener() { public void onClick(View v) { outer.activity.sendMedia(type.equals("media") ? "media" : "deck-media", mediaPlayer, op, null, null); } }); }
                mediaPlayIcon = -1; setPlayingIcon(false); if (type.equals("media")) mediaControls = row; }
            if (type.equals("media")) {
                LinearLayout volumeRow = mediaControls; View gap = new View(outer.activity); volumeRow.addView(gap, new LayoutParams(outer.activity.dp(8), 1));
                mediaMute = outer.pageButton(""); outer.activity.flatButton(mediaMute); setMuteIcon(false); volumeRow.addView(mediaMute, new LayoutParams(outer.activity.dp(32), outer.activity.dp(44)));
                mediaMute.setOnClickListener(new OnClickListener() { public void onClick(View v) { outer.activity.send("media-volume", "", "mute", null, null); } });
                mediaVolume = new SeekBar(outer.activity); mediaVolume.setBackgroundColor(android.graphics.Color.TRANSPARENT); mediaVolume.setMax(100); styleMediaSeek(mediaVolume, 48); mediaVolume.setContentDescription("Volume do computador"); volumeRow.addView(mediaVolume, new LayoutParams(0, outer.activity.dp(48), 1));
                mediaVolumeValue = outer.pageText("--", 12, 0xff91a8be, false); mediaVolumeValue.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL); LayoutParams valueParams = new LayoutParams(outer.activity.dp(28), -2); valueParams.leftMargin = outer.activity.dp(4); volumeRow.addView(mediaVolumeValue, valueParams);
                mediaVolume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() { public void onProgressChanged(SeekBar b, int n, boolean user) { if (user) mediaVolumeValue.setText(String.valueOf(n)); } public void onStartTrackingTouch(SeekBar b) { mediaVolumeDragging = true; } public void onStopTrackingTouch(SeekBar b) { mediaVolumeDragging = false; outer.activity.send("media-volume", "", "set", b.getProgress(), null); } });
            }
        }

        String mediaClock(long ms) { long s = Math.max(0, ms / 1000); return String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60); }

        void times(long position, long duration) { mediaTime.setText(mediaClock(position)); mediaTotal.setText(mediaClock(duration)); }

        void setPlayingIcon(boolean playing) { int next = playing ? 1 : 0; if (mediaPlay != null && mediaPlayIcon != next) { mediaPlayIcon = next; outer.activity.icon(mediaPlay, playing ? "pause" : "play", playing ? "Pausar" : "Reproduzir", 0xff06080b); } }

        void setMuteIcon(boolean muted) {
            int next = muted ? 1 : 0; if (mediaMute == null || mediaMuteIcon == next) return; mediaMuteIcon = next;
            outer.activity.muteIcon(mediaMute, muted, outer.colors.get("mutedText", 0xff8a94a3));
        }

        void renderMedia(JSONObject data) {
            if (mediaVolume != null) { JSONObject audio = data.optJSONObject("audio"); boolean available = audio != null && audio.optBoolean("canControl") && !audio.isNull("volume"); mediaVolume.setEnabled(available); mediaMute.setEnabled(available); if (available && !mediaVolumeDragging) { int volume = Math.max(0, Math.min(100, audio.optInt("volume"))); mediaVolume.setProgress(volume); mediaVolumeValue.setText(String.valueOf(volume)); setMuteIcon(audio.optBoolean("muted")); } else if (!available) mediaVolumeValue.setText("--"); }
            JSONObject m = data.optJSONObject("media"); boolean deck = !type.equals("media");
            if (deck) { JSONObject controls = data.optJSONObject("controls"); JSONArray players = controls == null ? null : controls.optJSONArray("media"); m = null; String chosen = options.optString("player", ""); if (players != null) for (int i = 0; i < players.length(); i++) { JSONObject candidate = players.optJSONObject(i); if (candidate != null && (chosen.length() == 0 || chosen.equals(candidate.optString("id")))) { m = candidate; break; } } }
            if (m == null) { mediaTrack = ""; mediaPlayer = ""; mediaDuration = 0; mediaTitle.setText(mediaArtist == null ? "Nenhuma mídia ativa" : "Nada em reprodução"); if (mediaArtist != null) mediaArtist.setText("Pressione reproduzir"); setPlayingIcon(false); mediaSeek.setEnabled(false); if (!mediaDragging) mediaSeek.setProgress(0); mediaTime.setText("0:00"); mediaTotal.setText("0:00"); if (mediaImage != null) { mediaImage.setImageDrawable(null); mediaImage.setVisibility(GONE); mediaArt = ""; } return; }
            setPlayingIcon(m.optBoolean("playing"));
            mediaPlayer = deck ? m.optString("id") : ""; mediaDuration = Math.max(0, m.optLong(deck ? "duration" : "durMs", 0)); String title = m.optString("title", "Mídia"); String artist = m.optString(deck ? "name" : "artist", ""); mediaTitle.setText(mediaArtist == null ? title + "\n" + artist : title); if (mediaArtist != null) mediaArtist.setText(artist);
            JSONArray identity = new JSONArray(); identity.put(deck ? mediaPlayer : m.optString("app", "")); identity.put(title); identity.put(mediaDuration); mediaTrack = identity.toString();
            long position = Math.max(0, Math.min(mediaDuration, m.optLong(deck ? "position" : "posMs", 0))); mediaSeek.setEnabled(m.optBoolean("canSeek") && mediaDuration > 0); if (!mediaDragging) { mediaSeek.setProgress(mediaDuration > 0 ? (int)(position * 1000 / mediaDuration) : 0); times(position, mediaDuration); }
            if (mediaImage != null) { String art = data.optString("mediaArt", ""); if ("null".equals(art)) art = ""; if (!art.equals(mediaArt)) { mediaArt = art; if (art.length() == 0) { mediaImage.setImageDrawable(null); mediaImage.setVisibility(GONE); } else try { byte[] bytes = android.util.Base64.decode(art, android.util.Base64.DEFAULT); android.graphics.Bitmap bitmap = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length); mediaImage.setImageBitmap(bitmap); mediaImage.setVisibility(bitmap == null ? GONE : VISIBLE); } catch (IllegalArgumentException e) { mediaImage.setVisibility(GONE); } } }
        }

        void saveTimer() { outer.activity.getSharedPreferences("widgets", 0).edit().putLong(timerKey() + ":end", timerUntil).putInt(timerKey() + ":left", timerSeconds).putInt(timerKey() + ":total", timerTotal).commit(); }

        void saveStopwatch() { outer.activity.getSharedPreferences("widgets", 0).edit().putLong(timerKey() + ":start", stopwatchStart).putLong(timerKey() + ":elapsed", stopwatchElapsed).commit(); }

        void initGlucose(float scale) {
            content.removeAllViews();
            boolean compact = widget.optInt("h", 1) <= 1;
            if (compact && caption.getContentDescription() == null) caption.setVisibility(GONE);
            glucoseValue = outer.pageText("--", 30, outer.colors.get("text", 0xffedf5ff), true); glucoseValue.setTextSize((compact ? 22 : 30) * scale); content.addView(glucoseValue);
            glucoseDetail = outer.pageText("Glicose indisponível", 11, 0xff91a8be, false); content.addView(glucoseDetail);
            if (widget.optInt("h", 1) >= 2) { glucoseChart = new GlucoseChart(outer.activity); content.addView(glucoseChart, new LayoutParams(-1, outer.activity.dp(50))); }
            if (widget.optInt("h", 1) >= 3 && options.optBoolean("showExtras", true)) { glucoseExtras = outer.pageText("", 11, 0xff91a8be, false); content.addView(glucoseExtras); }
        }

        String glucoseNumber(double value) { return options.optString("units", "mg/dL").equals("mmol/L") ? String.format(java.util.Locale.US, "%.1f", value / 18) : String.format(java.util.Locale.US, "%.0f", value); }

        void renderGlucose(JSONObject data) {
            JSONObject g = data.optJSONObject("glucose"), reading = g == null ? null : g.optJSONObject("now");
            if (reading == null || reading.isNull("value") || reading.optLong("time", 0) <= 0) { glucoseValue.setText("--"); glucoseValue.setTextColor(0xff9aa3ab); glucoseDetail.setText("Glicose indisponível"); if (glucoseChart != null) glucoseChart.update(null, 0, 3, 70, 180); if (glucoseExtras != null) glucoseExtras.setText(""); return; }
            double value = reading.optDouble("value", Double.NaN); long stamp = reading.optLong("time", 0), current = outer.nowMillis();
            if (Double.isNaN(value) || stamp > current + 300000) { glucoseValue.setText("--"); glucoseDetail.setText("Glicose indisponível"); return; }
            JSONObject target = g.optJSONObject("targets"); double low = options.optDouble("low", target == null ? 70 : target.optDouble("low", 70)); double high = options.optDouble("high", target == null ? 180 : target.optDouble("high", 180));
            if (Double.isNaN(low) || Double.isNaN(high) || low < 20 || high > 1000 || low >= high) { low = 70; high = 180; }
            long age = Math.max(0, (current - stamp) / 60000); boolean stale = age >= 15 || reading.optBoolean("stale", false);
            String direction = reading.optString("direction", ""); String arrow = direction.equals("DoubleUp") ? "↑↑" : direction.equals("SingleUp") ? "↑" : direction.equals("FortyFiveUp") ? "↗" : direction.equals("Flat") ? "→" : direction.equals("FortyFiveDown") ? "↘" : direction.equals("SingleDown") ? "↓" : direction.equals("DoubleDown") ? "↓↓" : "";
            String valueText = glucoseNumber(value); android.text.SpannableString metric = new android.text.SpannableString(valueText + "  " + arrow);
            if (arrow.length() > 0) metric.setSpan(new android.text.style.ForegroundColorSpan(stale ? 0xff9aa3ab : 0xffb8c6d4), valueText.length(), metric.length(), 0);
            glucoseValue.setText(metric); glucoseValue.setTextColor(stale ? 0xff9aa3ab : value < low ? 0xfffb7185 : value > high ? 0xffffbe68 : 0xff54dfbd);
            double change = reading.optDouble("delta", Double.NaN); String delta = Double.isNaN(change) ? "--" : (change > 0 ? "+" : "") + glucoseNumber(change);
            glucoseDetail.setText(options.optString("units", "mg/dL") + " · " + delta + " · há " + age + " min" + (stale ? " · leitura antiga" : "") + (g.optBoolean("error") ? " · falha de conexão" : ""));
            if (glucoseChart != null) glucoseChart.update(g.optJSONArray("history"), current, Math.max(1, Math.min(6, options.optInt("hours", 3))), low, high);
            if (glucoseExtras != null) { StringBuilder out = new StringBuilder();
                if (!g.isNull("iob")) out.append("IOB ").append(g.optString("iob")).append(" U  "); if (!g.isNull("cob")) out.append("COB ").append(g.optString("cob")).append(" g  ");
                JSONObject tir = g.optJSONObject("timeInRange"); if (tir != null && !tir.isNull("in")) out.append("Na faixa do servidor estimada (24h): ").append(Math.round(tir.optDouble("in"))).append("% (").append(tir.optString("samples")).append(" leituras)  ");
                JSONObject pump = g.optJSONObject("pump"); if (pump != null) { if (!pump.isNull("reservoir")) out.append("Reservatório ").append(pump.optString("reservoir")).append(" U  "); if (!pump.isNull("battery")) out.append("Bateria ").append(pump.optString("battery")).append("%  "); }
                if (!g.isNull("loop")) out.append("Loop ").append(g.optString("loop")).append("  "); JSONObject extra = g.optJSONObject("extras"); if (extra != null) { if (!extra.isNull("sensorAge")) out.append("Sensor ").append(extra.optString("sensorAge")).append("  "); if (!extra.isNull("cannulaAge")) out.append("Cânula ").append(extra.optString("cannulaAge")).append("  "); if (!extra.isNull("brief")) out.append("IA: ").append(extra.optString("brief")); } glucoseExtras.setText(out.toString()); }
        }

        void tick() {
            if (type.equals("clock")) { updateClock(); return; }
            if (type.equals("countdown")) { renderCountdown(); return; }
            if ((type.equals("app-console") || type.equals("image") || type.equals("photos") || type.equals("camera") || type.equals("dictate") || type.equals("mqtt") || type.equals("ha") || type.equals("obs") || type.equals("inbox") || type.equals("push") || type.equals("sessions") || type.equals("glucose") || type.equals("worldclock") || type.equals("guba") || type.equals("hadash") || type.equals("llama-swap") || type.equals("lyrics") || type.equals("steam") || type.equals("steam-activity") || type.equals("apps") || type.equals("pcswitch") || type.equals("command") || type.equals("rules") || type.equals("chargecare") || type.equals("hackernews") || type.equals("exchange") || type.equals("crypto") || type.equals("stocks") || type.equals("feeds") || type.equals("wordclock") || type.equals("quote") || type.equals("water-intake") || type.equals("meeting-timer") || type.equals("focushistory") || type.equals("progress") || type.equals("quotas") || type.equals("codexbar") || type.equals("vikunja")) && outer.payload != null) { refresh(outer.payload); return; }
            if (type.equals("stack")) { int interval = Math.max(0, Math.min(600, options.optInt("interval", 10))); if (!stackPaused && interval > 0 && stackItems != null && stackItems.length() > 1 && android.os.SystemClock.elapsedRealtime() - stackLast >= interval * 1000L) rotateStack(1); if (stackChild != null) stackChild.tick(); return; }
            if (type.equals("stopwatch")) { tickStopwatch(); return; }
            if (type.equals("timer")) { tickTimer(); return; }
            if (type.equals("pomodoro")) { tickPomodoro(); return; }
        }
}
