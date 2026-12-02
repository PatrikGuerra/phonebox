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

/** One widget on a page: the constructor builds it, refresh() and tick() redraw it. The widget code lives in the classes it extends. */
final class Card extends CardIntegrations {

        Card(LayoutPanel host, JSONObject w) { this(host, w, false); }

        Card(LayoutPanel host, JSONObject w, boolean nested) {
            outer = host;
            widget = w; insideStack = nested; type = w.optString("type"); pageId = outer.selectedId; JSONObject o = w.optJSONObject("options"); options = o == null ? new JSONObject() : o;
            JSONObject page = outer.pages.get(outer.pageIndex); Object paddingValue = outer.appearance(page, w, "padding"), radiusValue = outer.appearance(page, w, "radius"), styleValue = outer.appearance(page, w, "style"), borderValue = outer.appearance(page, w, "border"), fontValue = outer.appearance(page, w, "font"), scaleValue = outer.appearance(page, w, "fontScale");
            int padding = paddingValue instanceof Number ? Math.max(0, Math.min(24, ((Number)paddingValue).intValue())) : 10;
            int radius = radiusValue instanceof Number ? Math.max(0, Math.min(32, ((Number)radiusValue).intValue())) : 12;
            String style = styleValue instanceof String ? (String)styleValue : "default";
            boolean border = borderValue instanceof Boolean ? (Boolean)borderValue : true; // presets already set border; default cards keep the 1 px line
            int fill = outer.theme.equals("warm") ? 0xff302119 : outer.theme.equals("graphite") ? 0xff292b30 : outer.theme.equals("amoled") ? 0xff121212 : 0xff111316;
            fill = outer.colors.get("surface", fill);
            if (style.equals("flat")) fill = outer.mix(outer.pageBackground(), outer.colors.get("text", 0xffeef2f6), .06f); // color-mix(--bg 94%, --text)
            if (style.equals("borderless") || type.equals("clock") || type.equals("analog") || type.equals("wordclock")) fill = android.graphics.Color.TRANSPARENT; // the original clocks are bare (no card)
            if (type.equals("clock") || type.equals("analog") || type.equals("wordclock")) border = false;
            android.graphics.drawable.GradientDrawable surface = new android.graphics.drawable.GradientDrawable(); surface.setColor(fill); surface.setCornerRadius(outer.activity.dp(radius)); if (border) surface.setStroke(outer.activity.dp(1), outer.colors.get("border", 0xff232528));
            if (style.equals("glass") && !type.equals("clock") && !type.equals("shortcuts") && !type.equals("processes") && !type.equals("quotas") && !type.equals("note")) {
                // Glass from appearance.css: diagonal white sheen over the page and a light rim; no blur or shadow on Android 2.3.
                surface = new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[] { 0x29ffffff, 0x0dffffff, 0x14ffffff }); surface.setCornerRadius(outer.activity.dp(radius));
                if (!(borderValue instanceof Boolean) || (Boolean)borderValue) surface.setStroke(outer.activity.dp(1), 0x42ffffff);
            }
            box = new LinearLayout(outer.activity); box.setOrientation(VERTICAL); box.setPadding(outer.activity.dp(padding), outer.activity.dp(padding), outer.activity.dp(padding), outer.activity.dp(padding)); outer.activity.background(box, surface);
            if (type.equals("stat")) { spark = new Spark(outer.colors.get("title", outer.metricColor(options.optString("metric", "cpu"))), outer.activity.dp(radius), outer.activity.getResources().getDisplayMetrics().density); outer.activity.background(box, new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] { surface, spark })); box.setPadding(outer.activity.dp(padding), outer.activity.dp(padding), outer.activity.dp(padding), outer.activity.dp(padding)); } // a LayerDrawable background resets the padding
            String details = outer.compatibility(type, options); if (insideStack && type.equals("note")) details = details.length() == 0 ? "Edição de nota dentro do Stack ainda não é suportada pelo agente" : details + "; edição de nota dentro do Stack indisponível"; final String warning = details;
            String captionText = options.optString("title", ""); if (captionText.length() == 0) captionText = options.optString("label", ""); if (captionText.length() == 0) captionText = outer.label(type);
            caption = outer.pageText(captionText, 12, outer.colors.get("title", outer.accent), true); caption.setMinHeight(outer.activity.dp(24)); caption.setGravity(Gravity.CENTER_VERTICAL); box.addView(caption);
            String iconKind = type.equals("gpu") ? "gpu" : ""; // the original's clock, media and metric tiles have no title icon
            if (type.equals("stat") || type.equals("gauge")) caption.setTextColor(outer.colors.get("title", outer.metricColor(options.optString("metric", "cpu"))));
            if (iconKind.equals("clock") || iconKind.equals("media") || iconKind.equals("cpu") || iconKind.equals("gpu") || iconKind.equals("ram") || iconKind.equals("net")) { caption.setCompoundDrawablePadding(outer.activity.dp(6)); caption.setCompoundDrawables(new PanelIcon(iconKind, outer.colors.get("icon", outer.accent), outer.activity.dp(16)), null, null, null); }
            if (warning.length() > 0) {
                final String warningTitle = captionText;
                caption.setCompoundDrawablePadding(outer.activity.dp(6));
                caption.setCompoundDrawables(caption.getCompoundDrawables()[0], null, new PanelIcon("warning", 0xffffbe68, outer.activity.dp(20)), null);
                // Grow the touch target into the card padding without moving the title line.
                int reach = outer.activity.dp(Math.min(12, padding)); caption.setMinHeight(outer.activity.dp(24) + 2 * reach); LayoutParams tall = new LayoutParams(-1, -2); tall.topMargin = -reach; tall.bottomMargin = -reach; caption.setLayoutParams(tall);
                caption.setContentDescription(captionText + ". Aviso de compatibilidade. " + warning);
                caption.setOnClickListener(new OnClickListener() { public void onClick(View v) { new AlertDialog.Builder(outer.activity).setTitle("Compatibilidade: " + warningTitle).setMessage(warning + "\n\nAjuste as opções no editor do PC quando disponível.").setPositiveButton("OK", null).show(); } });
            }
            ScrollView scroller = new ScrollView(outer.activity); scroller.setFillViewport(true); scroller.setVerticalScrollBarEnabled(false); box.addView(scroller, new LayoutParams(-1, 0, 1));
            content = new LinearLayout(outer.activity); content.setOrientation(VERTICAL); scroller.addView(content);
            body = outer.pageText("Aguardando dados...", 15, 0xffedf5ff, false); content.addView(body);
            if (type.equals("html") && options.optString("url", "").trim().length() == 0) {
                if (options.optBoolean("transparent")) box.setBackgroundColor(android.graphics.Color.TRANSPARENT);
                box.removeView(scroller); html = new LegacyHtmlWidget(outer.activity, options, new LegacyHtmlWidget.Actions() {
                    public void run(String id) { outer.activity.queue(id); }
                    public void runValue(String id, double value) { try { JSONObject action = new JSONObject(); action.put("kind", "html-run"); action.put("id", id); action.put("value", value); outer.activity.queue("action:" + action.toString()); } catch (org.json.JSONException ignored) { } }
                    public void go(String page) { outer.selectId(page); }
                }); box.addView(html, new LayoutParams(-1, 0, 1));
            } else if (type.equals("html")) body.setText("Páginas externas exigem Android 7 ou superior.");
            float scale = scaleValue instanceof Number ? Math.max(50, Math.min(200, ((Number)scaleValue).intValue())) / 100f : 1f; caption.setTextSize(12 * scale); body.setTextSize(15 * scale);
            if (type.equals("stat")) { body.setTextSize(28 * scale); statSub = outer.pageText(" ", 12, 0xff91a8be, false); statSub.setTextSize(12 * scale); statSub.setSingleLine(true); statSub.setEllipsize(android.text.TextUtils.TruncateAt.END); content.addView(statSub); }
            else if (type.equals("gauge")) { String metric = options.optString("metric", "cpu"); body.setTextSize((metric.equals("net") || metric.equals("down") || metric.equals("up") ? 15 : 20) * scale); } else if (type.equals("clock")) body.setTextSize(18 * scale);
            if (fontValue instanceof String) { String font = (String)fontValue; android.graphics.Typeface face = font.equals("mono") ? android.graphics.Typeface.MONOSPACE : font.equals("serif") ? android.graphics.Typeface.SERIF : font.equals("condensed") ? android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.NORMAL) : android.graphics.Typeface.SANS_SERIF; body.setTypeface(face); caption.setTypeface(face, android.graphics.Typeface.BOLD); }
            if (type.equals("chart")) {
                // After the original's W.chart: colored name and detail on top, the value(s), then the history filling the rest.
                JSONArray metrics = options.optJSONArray("metrics"); chartMetrics = new JSONArray();
                if (metrics != null) for (int i = 0; i < metrics.length() && chartMetrics.length() < 5; i++) { String metric = metrics.optString(i, ""); if (outer.CHART_METRICS.contains("," + metric + ",") && metric.length() > 0) chartMetrics.put(metric); }
                if (chartMetrics.length() == 0) chartMetrics.put("cpu");
                content.removeView(body); boolean net = true; StringBuilder names = new StringBuilder();
                for (int i = 0; i < chartMetrics.length(); i++) { String m = chartMetrics.optString(i); net &= m.equals("down") || m.equals("up"); names.append(i == 0 ? "" : " · ").append(outer.chartLabel(m)); }
                String first = chartMetrics.optString(0);
                chartSub = skyHeader(chartMetrics.length() == 1 ? outer.chartLabel(first) : net ? "Rede" : names.toString(), outer.chartColor(0, first));
                chartMain = new LinearLayout(outer.activity); chartMain.setGravity(Gravity.CENTER_VERTICAL); LayoutParams mainSpace = new LayoutParams(-1, -2); mainSpace.topMargin = outer.activity.dp(1); content.addView(chartMain, mainSpace);
                chart = outer.new HistoryChart(chartMetrics); LayoutParams area = new LayoutParams(-1, 0, 1); area.topMargin = outer.activity.dp(6); content.addView(chart, area);
                // The history reaches the card's sides and bottom like the original's canvas: only the text keeps the padding.
                int side = outer.activity.dp(padding); box.setPadding(0, box.getPaddingTop(), 0, 0); caption.setPadding(side, 0, side, 0); chartMain.setPadding(side, 0, side, 0); ((View)chartSub.getParent()).setPadding(side, 0, side, 0);
                chart.radius = outer.activity.dp(radius);
            }
            if (type.equals("meters")) {
                content.removeView(body); chartSub = skyHeader("Memória", outer.colors.get("title", outer.metricColor("ram")));
                metersList = new LinearLayout(outer.activity); metersList.setOrientation(VERTICAL); LayoutParams listSpace = new LayoutParams(-1, 0, 1); listSpace.topMargin = outer.activity.dp(8); content.addView(metersList, listSpace);
            }
            if (type.equals("glucose")) initGlucose(scale);
            if (type.equals("clock")) initClock(scale);
            if (type.equals("analog")) { content.removeView(body); if (caption.getContentDescription() == null) caption.setVisibility(GONE); content.addView(outer.new AnalogClock(options), new LayoutParams(-1, 0, 1));
                String label = options.optString("label", "").trim(); if (label.length() > 0) { TextView l = outer.pageText(label.toUpperCase(java.util.Locale.getDefault()), 13, 0xff91a8be, true); l.setGravity(Gravity.CENTER_HORIZONTAL); content.addView(l, new LayoutParams(-1, -2)); } }
            if (type.equals("stack")) initStack();
            if (type.equals("media") || type.equals("media-remote") || type.equals("media-seek")) initMedia();
            if (type.equals("weather") || type.equals("forecast") || type.equals("sun") || type.equals("air") || type.equals("moon") || type.equals("calendar")) initSky(scale);
            if (type.equals("agenda") || type.equals("nextup")) initAgenda();
            if (type.equals("volume")) initVolume();
            if (type.equals("timer")) { content.removeAllViews(); initTimer(); }
            if (type.equals("pomodoro")) { content.removeAllViews(); initPomodoro(); }
            if (type.equals("stopwatch")) { content.removeAllViews(); initStopwatch(); }
            if (type.equals("breathe")) initBreathe();
            if ((type.equals("llama-swap") || type.equals("lyrics") || type.equals("spectrum") || type.equals("discord") || type.equals("discord-bar") || type.equals("steam") || type.equals("steam-activity") || type.equals("steam-library") || type.equals("guba") || type.equals("hadash")) && caption.getContentDescription() == null) caption.setVisibility(GONE); // these draw their own title
            if (type.equals("lyrics")) initLyrics();
            if (type.equals("spectrum")) initSpectrum();
            if (type.equals("note")) styleNote();
            if (type.equals("label")) styleLabel();
        }

}
