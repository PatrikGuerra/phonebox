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

abstract class CardPc extends CardMedia {

        /** Metric tile like the original's W.stat: colored label, big value with small unit, detail line, sparkline. */
        void renderStat(JSONObject data) {
            String metric = options.optString("metric", "cpu"); JSONObject pc = data.optJSONObject("pc"), outer.gpu = pc == null ? null : pc.optJSONObject("gpu"), outer.ping = data.optJSONObject("ping");
            String label = metric.equals("net") ? "REDE" : metric.equals("down") ? "DOWNLOAD" : metric.equals("up") ? "UPLOAD" : metric.toUpperCase(java.util.Locale.US), value = "—", unit = "", sub = " ";
            ArrayList<Float> history = metric.equals("gpu") ? LayoutPanel.this.gpu : metric.equals("ram") ? outer.ram : metric.equals("net") || metric.equals("down") ? outer.down : metric.equals("up") ? outer.up : outer.cpu; float top = 100;
            if (pc != null) {
                if (metric.equals("cpu")) { if (!pc.isNull("cpu")) value = String.valueOf(Math.round(pc.optDouble("cpu"))); unit = "%";
                    String parts = join(pc.isNull("cpuTemp") ? null : Math.round(pc.optDouble("cpuTemp")) + "°C", pc.isNull("cpuPower") ? null : Math.round(pc.optDouble("cpuPower")) + " W");
                    sub = parts.length() > 0 ? parts : shortCpu(pc.optString("cpuName", "")); }
                else if (metric.equals("gpu")) { unit = "%"; if (outer.gpu == null) sub = "Sem dados da GPU"; else { if (!outer.gpu.isNull("util")) value = String.valueOf(Math.round(outer.gpu.optDouble("util")));
                    String parts = join(outer.gpu.isNull("temp") ? null : Math.round(outer.gpu.optDouble("temp")) + "°C", !outer.gpu.isNull("power") ? Math.round(outer.gpu.optDouble("power")) + " W" : !outer.gpu.isNull("powerPct") ? Math.round(outer.gpu.optDouble("powerPct")) + "% energia" : null);
                    sub = parts.length() > 0 ? parts : outer.gpu.optString("name", "GPU"); } }
                else if (metric.equals("ram")) { double used = pc.optDouble("ramUsedGb", Double.NaN), total = pc.optDouble("ramTotalGb", Double.NaN); unit = "GB";
                    if (!Double.isNaN(used)) value = String.format(java.util.Locale.US, "%.1f", used);
                    if (total > 0 && !Double.isNaN(used)) { label = "RAM (" + Math.round(used * 100 / total) + "%)"; sub = String.format(java.util.Locale.US, "%.1f / %d GB", used, Math.round(total)); } }
                else if (metric.equals("net") || metric.equals("down") || metric.equals("up")) { String[] r = outer.rate(pc.optDouble(metric.equals("up") ? "netUpBps" : "netDownBps", Double.NaN)); value = r[0]; unit = r[1];
                    if (metric.equals("net")) { String[] u = outer.rate(pc.optDouble("netUpBps", Double.NaN)); sub = "↑ " + u[0] + " " + u[1] + (outer.ping == null || outer.ping.isNull("ms") ? "" : " · " + Math.round(outer.ping.optDouble("ms")) + " ms"); }
                    top = 1; for (Float v : outer.down) if (v != null && !v.isNaN()) top = Math.max(top, v); for (Float v : outer.up) if (v != null && !v.isNaN()) top = Math.max(top, v); top *= 1.15f; }
            }
            caption.setText(label);
            android.text.SpannableString text = new android.text.SpannableString(value + (unit.length() > 0 ? " " + unit : ""));
            if (unit.length() > 0) { text.setSpan(new android.text.style.RelativeSizeSpan(.45f), value.length(), text.length(), 0); text.setSpan(new android.text.style.ForegroundColorSpan(outer.colors.get("mutedText", 0xff8a94a3)), value.length(), text.length(), 0); }
            body.setText(text); statSub.setText(sub); spark.set(history, top);
        }

        /** Parts joined with " · ", skipping empty ones. */
        private String dots(String... parts) { StringBuilder b = new StringBuilder(); for (String p : parts) if (p != null && p.length() > 0) b.append(b.length() > 0 ? " \u00b7 " : "").append(p); return b.toString(); }

        String join(String a, String b) { return a == null ? (b == null ? "" : b) : b == null ? a : a + " · " + b; }

        /** Same as the original's shortCpu: vendor prefix dropped, first four words kept. */
        private String shortCpu(String name) { String[] words = name.replaceFirst("^(AMD|Intel\\(R\\))\\s*", "").split(" "); StringBuilder b = new StringBuilder(); for (int i = 0; i < Math.min(4, words.length); i++) b.append(i == 0 ? "" : " ").append(words[i]); return b.toString(); }

        /** Values above the history, like the original W.chart: one big value and a chip, or one colored value per metric. */
        void renderChart(JSONObject data) {
            JSONObject pc = data.optJSONObject("pc"), g = pc == null ? null : pc.optJSONObject("gpu"), p = data.optJSONObject("ping"); chartMain.removeAllViews();
            boolean net = true; for (int i = 0; i < chartMetrics.length(); i++) { String m = chartMetrics.optString(i); net &= m.equals("down") || m.equals("up"); }
            if (chartMetrics.length() == 1) {
                String metric = chartMetrics.optString(0); String[] parts = outer.metricParts(metric, data);
                android.text.SpannableString value = new android.text.SpannableString(parts[0] + (parts[1].length() > 0 ? " " + parts[1] : ""));
                if (parts[1].length() > 0) { value.setSpan(new android.text.style.RelativeSizeSpan(.45f), parts[0].length(), value.length(), 0); value.setSpan(new android.text.style.ForegroundColorSpan(outer.colors.get("mutedText", 0xff8a94a3)), parts[0].length(), value.length(), 0); }
                TextView big = outer.pageText("", 30, 0xffedf5ff, true); big.setText(value); chartMain.addView(big, new LayoutParams(0, -2, 1));
                if (parts[2].length() > 0) { TextView chip = outer.pageText(parts[2], 11, 0xffcdd5df, false); chip.setSingleLine(true); chip.setEllipsize(android.text.TextUtils.TruncateAt.END); chip.setPadding(outer.activity.dp(7), outer.activity.dp(3), outer.activity.dp(7), outer.activity.dp(3)); outer.activity.background(chip, outer.activity.shape(0x0fffffff, 0)); chartMain.addView(chip, new LayoutParams(-2, -2)); }
                chartSub.setText(pc == null ? "" : metric.equals("cpu") ? pc.optString("cpuName", "") : metric.equals("gpu") && g != null ? g.optString("name", "") : "");
            } else {
                for (int i = 0; i < chartMetrics.length(); i++) {
                    String metric = chartMetrics.optString(i); String[] parts = outer.metricParts(metric, data); String prefix = metric.equals("down") ? "↓ " : metric.equals("up") ? "↑ " : outer.chartShort(metric) + " ";
                    android.text.SpannableString text = new android.text.SpannableString(prefix + parts[0] + " " + parts[1]); text.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), prefix.length(), text.length(), 0); text.setSpan(new android.text.style.RelativeSizeSpan(1.4f), prefix.length(), text.length(), 0);
                    TextView item = outer.activity.text("", 12, outer.chartColor(i, metric), false); item.setText(text); item.setSingleLine(true); LayoutParams space = new LayoutParams(-2, -2); space.rightMargin = outer.activity.dp(12); chartMain.addView(item, space);
                }
                chartSub.setText(net && p != null ? "Ping " + (p.isNull("ms") ? "—" : Math.round(p.optDouble("ms")) + " ms") + " · perda " + p.optString("lossPct", "0") + "%" : "");
            }
            chart.invalidate();
        }

        /** One GPU in detail like the original's W.gpu: vendor and name, load and temperatures, meters, then chips; smaller cards drop chips, then meters. */
        void renderGpu(JSONObject data) {
            JSONObject pc = data.optJSONObject("pc"); JSONArray gpus = pc == null ? null : pc.optJSONArray("gpus"); int idx = Math.max(0, Math.min(3, options.optInt("adapter", 0)));
            JSONObject g = gpus != null && gpus.length() > idx ? gpus.optJSONObject(idx) : idx == 0 && pc != null ? pc.optJSONObject("gpu") : null;
            float d = outer.activity.getResources().getDisplayMetrics().density; int h = (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d);
            String key = (g == null ? "" : g.toString()) + (h / 10); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            if (caption.getContentDescription() == null) caption.setVisibility(GONE);
            int gpuColor = outer.colors.get("title", outer.metricColor("gpu"));
            LinearLayout head = new LinearLayout(outer.activity); head.setGravity(Gravity.CENTER_VERTICAL); content.addView(head, new LayoutParams(-1, -2));
            String vendor = g == null ? "GPU" : g.optString("vendor").equals("nvidia") ? "NVIDIA" : g.optString("vendor").equals("amd") ? "AMD" : g.optString("vendor").equals("intel") ? "Intel" : "GPU";
            head.addView(outer.pageText(vendor + (g != null && g.optBoolean("integrated") ? " · iGPU" : ""), 11, gpuColor, true));
            TextView name = outer.pageText(g == null ? "" : g.optString("name").replaceFirst("^(NVIDIA|AMD|Intel\\(R\\))\\s+", "").replaceAll("\\((TM|R)\\)", "").trim(), 11, 0xff91a8be, false); name.setGravity(Gravity.RIGHT); name.setSingleLine(true); name.setEllipsize(android.text.TextUtils.TruncateAt.END); name.setPadding(outer.activity.dp(10), 0, 0, 0); head.addView(name, new LayoutParams(0, -2, 1));
            if (g == null) { TextView empty = outer.pageText(pc == null ? "Aguardando..." : idx > 0 ? "Sem segunda GPU" : "Sem dados da GPU", 14, 0xff91a8be, false); LayoutParams s = new LayoutParams(-1, -2); s.topMargin = outer.activity.dp(18); content.addView(empty, s); return; }
            LinearLayout big = new LinearLayout(outer.activity); big.setGravity(Gravity.BOTTOM); content.addView(big, new LayoutParams(-1, -2));
            android.text.SpannableString load = new android.text.SpannableString((g.isNull("util") ? "—" : String.valueOf(Math.round(g.optDouble("util")))) + " % de carga"); int cut = load.toString().indexOf(" % de carga");
            load.setSpan(new android.text.style.RelativeSizeSpan(.42f), cut, load.length(), 0); load.setSpan(new android.text.style.ForegroundColorSpan(outer.colors.get("mutedText", 0xff8a94a3)), cut, load.length(), 0);
            TextView value = outer.pageText("", Math.max(20, Math.min(34, h / 6)), 0xffedf5ff, false); value.setText(load); big.addView(value, new LayoutParams(0, -2, 1));
            String temps = outer.joinParts(outer.joinParts(g.isNull("temp") ? null : Math.round(g.optDouble("temp")) + "°C", g.isNull("hotSpot") ? null : "hot spot " + Math.round(g.optDouble("hotSpot")) + "°"), null); if (!g.isNull("memTemp")) temps = outer.joinParts(temps.length() == 0 ? null : temps, "memória " + Math.round(g.optDouble("memTemp")) + "°");
            TextView temp = outer.activity.text(temps, 12, 0xfffdba74, false); temp.setSingleLine(true); temp.setPadding(0, 0, 0, outer.activity.dp(4)); big.addView(temp);
            LinearLayout list = new LinearLayout(outer.activity); list.setOrientation(VERTICAL); LayoutParams ls = new LayoutParams(-1, 0, 1); ls.topMargin = outer.activity.dp(6); content.addView(list, ls);
            double[] mem = outer.gpuMem(g); int meters = 0, maxMeters = h <= 120 ? 1 : 4; // the original keeps only the first meter in short cards
            if (mem != null && meters < maxMeters) { list.addView(meter(g.optBoolean("integrated") && g.optDouble("sharedTotal", 0) > 0 ? "Memória da GPU" : "VRAM", String.format(java.util.Locale.US, "%.1f / %d GB", mem[0], Math.round(mem[1])), mem[0] / mem[1], gpuColor), meterSpace()); meters++; }
            if (meters < maxMeters && !g.optBoolean("integrated") && g.optDouble("sharedTotal", 0) > 0 && !g.isNull("sharedUsed")) { list.addView(meter("Memória compartilhada", String.format(java.util.Locale.US, "%.1f GB", g.optDouble("sharedUsed")), g.optDouble("sharedUsed") / g.optDouble("sharedTotal"), 0xff64748b), meterSpace()); meters++; }
            if (meters < maxMeters && (!g.isNull("power") || !g.isNull("powerPct"))) { boolean watts = !g.isNull("power"); double limit = g.optDouble("powerLimit", 0);
                list.addView(meter("Energia", watts ? (limit > 0 ? Math.round(g.optDouble("power")) + " / " + Math.round(limit) + " W" : Math.round(g.optDouble("power")) + " W") : Math.round(g.optDouble("powerPct")) + "% do limite", watts && limit > 0 ? g.optDouble("power") / limit : g.optDouble("powerPct", 0) / 100, 0xfffacc15), meterSpace()); meters++; }
            double hottest = Math.max(g.optDouble("temp", -1), g.optDouble("hotSpot", -1));
            if (meters < maxMeters && hottest >= 0) { double max = g.optDouble("tempMax", 0) > 0 ? g.optDouble("tempMax") : !g.isNull("hotSpot") ? 110 : 100; int heat = hottest >= max - 5 ? 0xffef4444 : hottest >= max - 15 ? 0xfff59e0b : 0xfff97316;
                list.addView(meter("Temperatura", Math.round(hottest) + " / " + Math.round(max) + "°C", hottest / max, heat), meterSpace()); }
            if (h > 190) { // chips, as the original shows them only in taller cards
                FlowRow chips = new FlowRow(outer.activity, outer.activity.dp(5), 2); LayoutParams cs = new LayoutParams(-1, -2); cs.topMargin = outer.activity.dp(8); content.addView(chips, cs);
                String fan = !g.isNull("fan") ? "Fan " + Math.round(g.optDouble("fan")) + "%" + (!g.isNull("fanRpm") ? " · " + Math.round(g.optDouble("fanRpm")) + " rpm" : "") : !g.isNull("fanRpm") ? "Fan " + Math.round(g.optDouble("fanRpm")) + " rpm" : null;
                String source = g.optString("source", "").replace("lhm", "LibreHardwareMonitor").replace("windows", "Windows").replace("+", " + ");
                for (String c : new String[] { g.isNull("clock") ? null : "Núcleo " + Math.round(g.optDouble("clock")) + " MHz", g.isNull("memClock") ? null : "Memória " + Math.round(g.optDouble("memClock")) + " MHz", fan, g.optString("driver", "").length() > 0 ? "Driver " + g.optString("driver") : null, source.length() > 0 ? source : null }) {
                    if (c == null) continue; TextView chip = outer.pageText(c, 11, 0xffcdd5df, false); chip.setSingleLine(true); chip.setPadding(outer.activity.dp(7), outer.activity.dp(3), outer.activity.dp(7), outer.activity.dp(3)); outer.activity.background(chip, outer.activity.shape(0x0fffffff, 0)); chips.addView(chip); }
            }
        }

        /** Memory bars like the original W.meters: RAM, each GPU's memory, then one bar per disk; uptime on the right. */
        void renderMeters(JSONObject data) {
            JSONObject pc = data.optJSONObject("pc"); if (pc == null) return;
            long s = pc.optLong("uptimeSec", -1); if (s >= 0) { long d = s / 86400, h = s % 86400 / 3600, m = s % 3600 / 60; chartSub.setText("Ligado há " + (d > 0 ? d + " d " + h + " h" : h > 0 ? h + " h " + m + " min" : m + " min")); }
            String key = pc.optString("ramUsedGb") + pc.optString("gpus") + pc.optString("gpu") + pc.optString("disks"); if (key.equals(contentKey)) return; contentKey = key; metersList.removeAllViews();
            double used = pc.optDouble("ramUsedGb", 0), total = pc.optDouble("ramTotalGb", 0);
            if (total > 0) metersList.addView(meter("RAM", String.format(java.util.Locale.US, "%.1f / %d GB", used, Math.round(total)), used / total, outer.metricColor("ram")), meterSpace());
            JSONArray gpus = pc.optJSONArray("gpus"); if (gpus == null || gpus.length() == 0) { gpus = new JSONArray(); if (pc.optJSONObject("gpu") != null) gpus.put(pc.optJSONObject("gpu")); }
            for (int i = 0; i < gpus.length(); i++) { JSONObject g = gpus.optJSONObject(i); double[] mem = outer.gpuMem(g); if (mem == null) continue; boolean dedicated = !(g.optBoolean("integrated") && g.optDouble("sharedTotal", 0) > 0);
                String name = gpus.length() > 1 ? (dedicated ? "VRAM" : "GPU") + " · " + g.optString("name", "").replaceFirst("^(NVIDIA|AMD|Intel\\(R\\))\\s+", "") : dedicated ? "VRAM" : "MEMÓRIA DA GPU";
                metersList.addView(meter(name, String.format(java.util.Locale.US, "%.1f / %d GB", mem[0], Math.round(mem[1])), mem[0] / mem[1], outer.metricColor("gpu")), meterSpace()); }
            JSONArray disks = pc.optJSONArray("disks");
            if (disks != null && disks.length() > 0) { LinearLayout row = new LinearLayout(outer.activity); metersList.addView(row, meterSpace());
                for (int i = 0; i < disks.length(); i++) { JSONObject dk = disks.optJSONObject(i); if (dk == null || dk.optDouble("totalGb", 0) <= 0) continue; double share = dk.optDouble("usedGb") / dk.optDouble("totalGb");
                    LayoutParams cell = new LayoutParams(0, -2, 1); if (i > 0) cell.leftMargin = outer.activity.dp(8); row.addView(meter(dk.optString("name").equals("/") ? "DISCO" : dk.optString("name"), Math.round(share * 100) + "%", share, 0xff94a3b8), cell); } }
        }

        LayoutParams meterSpace() { LayoutParams space = new LayoutParams(-1, 0, 1); space.gravity = Gravity.CENTER_VERTICAL; return space; }
 // rows spread like justify-content: space-evenly
        View meter(String name, String value, double share, int color) {
            LinearLayout box = new LinearLayout(outer.activity); box.setOrientation(VERTICAL); box.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout row = new LinearLayout(outer.activity); box.addView(row, new LayoutParams(-1, -2));
            TextView label = outer.pageText(name, 12, 0xff91a8be, false); label.setSingleLine(true); label.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(label, new LayoutParams(0, -2, 1));
            row.addView(outer.pageText(value, 12, 0xffd5dce5, false));
            Bar bar = new Bar(outer.activity, (float)Math.max(0, Math.min(1, share)), color); LayoutParams track = new LayoutParams(-1, outer.activity.dp(6)); track.topMargin = outer.activity.dp(3); box.addView(bar, track);
            return box;
        }

        /** Like the original's bindProcessLink(): tapping a CPU or RAM tile, chart or the memory meters lists the busiest processes. */
        void bindProcessLink() {
            if (processLinked || insideStack) return; processLinked = true;
            String sort = null;
            if (type.equals("stat")) { String m = options.optString("metric", "cpu"); sort = m.equals("cpu") ? "cpu" : m.equals("ram") ? "mem" : null; }
            else if (type.equals("chart") && chartMetrics != null) { String all = chartMetrics.toString(); sort = all.contains("\"cpu\"") ? "cpu" : all.contains("\"ram\"") ? "mem" : null; }
            else if (type.equals("meters")) sort = "mem";
            if (sort == null) return;
            final boolean byCpu = sort.equals("cpu");
            OnClickListener open = new OnClickListener() { public void onClick(View v) { showProcesses(byCpu); } };
            box.setClickable(true); box.setContentDescription((byCpu ? "Processador" : "Memória") + ". Toque para ver os processos");
            box.setOnClickListener(open); content.setOnClickListener(open); // the ScrollView takes touches on the content, so it needs its own listener
        }

        /** The bridge sends the list for 30 s per request; an open sheet asks again before that runs out. */
        void askProcesses() { procAsked = android.os.SystemClock.elapsedRealtime(); outer.activity.queue("action:{\"kind\":\"procs\"}"); }

        void showProcesses(boolean byCpu) {
            procByCpu = byCpu; askProcesses();
            android.widget.PopupWindow[] holder = new android.widget.PopupWindow[1];
            LinearLayout sheet = outer.sheet(holder, "PROCESSOS", byCpu ? "por CPU" : "por memória", outer.colors.get("title", outer.metricColor(byCpu ? "cpu" : "ram")), outer.activity.dp(560));
            procRows = (LinearLayout)sheet.getChildAt(1); procDialog = holder[0];
            fillProcesses(); procDialog.showAtLocation(LayoutPanel.this, Gravity.CENTER, 0, 0);
        }

        void fillProcesses() {
            JSONArray list = outer.payload == null ? null : outer.payload.optJSONArray("processes"); ArrayList<JSONObject> rows = new ArrayList<JSONObject>();
            if (list != null) for (int i = 0; i < list.length(); i++) if (list.optJSONObject(i) != null) rows.add(list.optJSONObject(i));
            if (rows.isEmpty()) { if (procRows.getChildCount() == 0) procRows.addView(outer.pageText("Carregando...", 14, 0xff91a8be, false)); return; } // keep the last list while a new one is on its way
            String key = rows.toString() + outer.procIcons.size(); if (key.equals(procRows.getTag())) return; procRows.setTag(key); procRows.removeAllViews(); // redraw when an icon arrives
            sortProcesses(rows, procByCpu); double top = Math.max(.1, rows.get(0).optDouble(procByCpu ? "cpu" : "memMb", 0)); int color = outer.colors.get("title", outer.metricColor(procByCpu ? "cpu" : "ram"));
            for (int i = 0; i < Math.min(10, rows.size()); i++) { LayoutParams space = new LayoutParams(-1, outer.activity.dp(42)); space.topMargin = outer.activity.dp(6); procRows.addView(processRow(rows.get(i), procByCpu, top, color, true), space); }
        }

        void refresh(JSONObject data) {
            if (procDialog != null) { if (procDialog.isShowing()) { fillProcesses(); if (android.os.SystemClock.elapsedRealtime() - procAsked > 20000) askProcesses(); } else procDialog = null; }
            bindProcessLink();
            if (type.equals("stack")) { if (stackChild != null) stackChild.refresh(data); return; }
            if (type.equals("html")) { if (html != null) html.refresh(data); return; }
            if (chart != null) { renderChart(data); return; }
            if (type.equals("meters")) { renderMeters(data); return; }
            JSONObject pc = data.optJSONObject("pc"), outer.gpu = pc == null ? null : pc.optJSONObject("gpu"), media = data.optJSONObject("media");
            String value = null;
            if (type.equals("clock")) { updateClock(); return; }
            else if (type.equals("stat")) { renderStat(data); return; }
            else if (type.equals("weather") || type.equals("forecast") || type.equals("sun") || type.equals("air") || type.equals("moon") || type.equals("calendar")) { renderSky(data); return; }
            else if (type.equals("agenda") || type.equals("nextup")) { renderAgenda(data); return; }
            else if (type.equals("volume")) { renderVolume(data); return; }
            else if (type.equals("gpu")) { renderGpu(data); return; }
            else if (type.equals("worldclock")) { renderWorldClock(data); return; }
            else if (type.equals("gauge")) { renderGauge(data); return; }
            else if (type.equals("battery")) { renderBattery(); return; }
            else if (type.equals("quotas") || type.equals("codexbar")) { renderQuotas(data); return; }
            else if (type.equals("quotaring")) { renderQuotaRing(data); return; }
            else if (type.equals("countdown")) { renderCountdown(); return; }
            else if (type.equals("progress")) { renderProgress(); return; }
            else if (type.equals("batteries")) { renderBatteries(data); return; }
            else if (type.equals("topprocs")) { renderTopProcs(data); return; }
            else if (type.equals("vikunja")) { renderVikunja(data); return; }
            else if (type.equals("glucose")) { renderGlucose(data); return; }
            else if (type.equals("inbox")) { renderInbox(data); return; }
            else if (type.equals("push")) { renderPush(data); return; }
            else if (type.equals("onair") || type.equals("meeting-status")) { renderOnAir(data); return; }
            else if (type.equals("sessions")) { renderSessions(data); return; }
            else if (type.equals("github")) { renderGithub(data); return; }
            else if (type.equals("stat") || type.equals("gauge") || type.equals("chart")) {
                String metric = options.optString("metric", "cpu"); if (type.equals("chart")) metric = chartMetrics.optString(0, "");
                if (!type.equals("chart")) caption.setText(metric.toUpperCase(java.util.Locale.US)); value = metric.length() == 0 ? "Métricas indisponíveis" : outer.metric(pc, outer.gpu, data, metric);
            }
            else if (type.equals("meters")) value = "CPU  " + outer.metric(pc,outer.gpu,data,"cpu") + "\nGPU  " + outer.metric(pc,outer.gpu,data,"gpu") + "\nRAM  " + outer.metric(pc,outer.gpu,data,"ram") + "\nRede  " + outer.metric(pc,outer.gpu,data,"net");
            else if (type.equals("gpu")) value = outer.gpu == null ? "GPU indisponível" : outer.gpu.optString("name") + "\n" + outer.metric(pc,outer.gpu,data,"gpu") + "  •  " + outer.gpu.optString("temp", "--") + " °C";
            else if (type.equals("weather") || type.equals("forecast")) { JSONObject weather = data.optJSONObject("weather"); value = weather == null ? "Clima indisponível" : weather.optString("city") + "\n" + weather.optString("temperature") + " °C"; }
            else if (type.equals("media") || type.equals("media-remote") || type.equals("media-seek")) { renderMedia(data); return; }
            else if (type.equals("calendar") || type.equals("agenda") || type.equals("nextup")) { JSONObject cal = data.optJSONObject("calendar"); JSONArray events = cal == null ? null : cal.optJSONArray("events"); StringBuilder b = new StringBuilder(); if (events != null) for (int i = 0; i < events.length(); i++) { JSONObject e = events.optJSONObject(i); if (e != null) b.append(e.optString("date")).append("  ").append(e.optString("title")).append("\n"); } value = b.length() == 0 ? "Nenhum evento" : b.toString(); }
            else if (type.equals("processes")) { renderProcesses(data); return; }
            else if (type.equals("label")) value = options.optString("text", "");
            else if (type.equals("note")) { value = options.optString("text", "Toque para editar"); if (!insideStack) box.setOnClickListener(new OnClickListener() { public void onClick(View v) { editNote(); } }); }
            else if (type.equals("panic-mute") || type.equals("mics-camera-off")) { renderSafety(data); return; }
            else if (type.equals("docker")) { renderDocker(data); return; }
            else if (type.equals("brightness") || type.equals("power-plans") || type.equals("system-keys")) { renderSystem(data); return; }
            else if (type.equals("ha")) { renderHa(data); return; }
            else if (type.equals("mqtt")) { renderMqtt(data); return; }
            else if (type.equals("trackpad")) return;
            else if (type.equals("analog")) return;
            else if (type.equals("sun")) { JSONObject sun = data.optJSONObject("sun"); if (sun == null) value = "Dados solares indisponíveis"; else { String rise = sun.optString("sunrise", ""), set = sun.optString("sunset", ""); int day = sun.optInt("daylight", -1); double age = ((outer.nowMillis() - 947182440000L) / 86400000.0 % 29.530588853 + 29.530588853) % 29.530588853; String[] phases = {"Nova", "Crescente", "Quarto crescente", "Gibosa crescente", "Cheia", "Gibosa minguante", "Quarto minguante", "Minguante"}; int phase = (int)Math.floor((age + 29.530588853 / 16) % 29.530588853 / (29.530588853 / 8)); value = sun.optString("city", "") + "\nNascer: " + (rise.length() >= 16 ? rise.substring(11,16) : "--") + "  Pôr: " + (set.length() >= 16 ? set.substring(11,16) : "--") + (day < 0 ? "" : "\nLuz: " + (day / 3600) + "h " + (day / 60 % 60) + "min") + (sun.isNull("uv") ? "" : "  UV " + sun.optString("uv")) + "\nLua: " + phases[phase]; } }
            else if (type.equals("air")) { JSONObject air = data.optJSONObject("air"); if (air == null || air.isNull("european_aqi") || air.optDouble("european_aqi", -1) < 0) value = "Qualidade do ar indisponível"; else { int aqi = air.optInt("european_aqi", -1); String band = aqi <= 20 ? "Boa" : aqi <= 40 ? "Razoável" : aqi <= 60 ? "Moderada" : aqi <= 80 ? "Ruim" : aqi <= 100 ? "Muito ruim" : "Extremamente ruim"; StringBuilder text = new StringBuilder(air.optString("city", "")).append("\nÍndice europeu: ").append(aqi).append(" • ").append(band); for (String[] pollutant : new String[][] {{"pm2_5","PM2.5"},{"pm10","PM10"},{"ozone","O3"},{"nitrogen_dioxide","NO2"}}) if (!air.isNull(pollutant[0])) text.append("\n").append(pollutant[1]).append(": ").append(air.optString(pollutant[0])).append(" µg/m³"); value = text.toString(); } }
            else if (type.equals("timer") || type.equals("pomodoro") || type.equals("stopwatch")) { tick(); return; }
            else if (type.equals("counter")) { renderCounter(data); return; }
            else if (type.equals("checklist")) { renderChecklist(data); return; }
            else if (type.equals("radio")) { renderRadio(data); return; }
            else if (outer.deckKinds(type).length() > 0) { renderDeck(data); return; }
            else if (type.equals("volume") || type.equals("audio-mixer") || type.equals("app-volume") || type.equals("device-volume") || type.equals("microphone") || type.equals("audio-inputs") || type.equals("audio-outputs")) { renderAudio(data); return; }
            else if (type.equals("obs")) { renderObsWidget(data); return; }
            else if (type.equals("obs-recording") || type.equals("obs-scenes")) { renderObs(data); return; }
            else if (type.equals("llama-swap")) { renderLlamaSwap(data); return; }
            else if (type.equals("lyrics")) { renderLyrics(data); return; }
            else if (type.equals("spectrum")) { renderSpectrum(data); return; }
            else if (type.equals("discord")) { renderDiscord(data); return; }
            else if (type.equals("discord-bar")) { renderDiscordBar(data); return; }
            else if (type.equals("steam")) { renderSteam(data); return; }
            else if (type.equals("steam-activity")) { renderSteamActivity(data); return; }
            else if (type.equals("steam-library")) { renderSteamLibrary(data); return; }
            else if (type.equals("guba")) { renderGuba(data); return; }
            else if (type.equals("hadash")) { renderHaDash(data); return; }
            else if (type.equals("image")) { renderImage(data); return; }
            else if (type.equals("photos")) { renderPhotos(data); return; }
            else if (type.equals("camera")) { renderUnavailable("Câmera"); return; }
            else if (type.equals("dictate")) { renderUnavailable("Ditado"); return; }
            else if (type.equals("apps")) { renderApps(data); return; }
            else if (type.equals("pcswitch")) { renderPcSwitch(data); return; }
            else if (type.equals("command")) { renderCommand(data); return; }
            else if (type.equals("rules")) { renderRules(data); return; }
            else if (type.equals("chargecare")) { renderChargeCare(data); return; }
            else if (type.equals("hackernews")) { renderHackerNews(data); return; }
            else if (type.equals("exchange")) { renderExchange(data); return; }
            else if (type.equals("crypto")) { renderCrypto(data); return; }
            else if (type.equals("stocks")) { renderStocks(data); return; }
            else if (type.equals("feeds")) { renderFeeds(data); return; }
            else if (type.equals("wordclock")) { renderWordClock(data); return; }
            else if (type.equals("breathe")) return;
            else if (type.equals("quote")) { renderQuote(data); return; }
            else if (type.equals("water-intake")) { renderWater(data); return; }
            else if (type.equals("meeting-timer")) { renderMeetingTimer(data); return; }
            else if (type.equals("focushistory")) { renderFocusHistory(data); return; }
            else if (type.equals("pagebuttons")) { renderPageButtons(); return; }
            else if (type.equals("shortcuts") || type.equals("button")) { renderShortcuts(data); return; }
            else value = "Widget ainda não adaptado: " + type + "\nAbra Painel completo para os recursos disponíveis.";
            body.setText(value);
            if (chart != null) chart.invalidate();
            if ((type.equals("media") || type.equals("media-remote")) && content.getChildCount() == 1) {
                LinearLayout row = new ButtonRow(outer.activity); content.addView(row); addCommand(row, "‹", "media", "", "prev"); addCommand(row, "▶ / ❚❚", "media", "", "playpause"); addCommand(row, "›", "media", "", "next");
            }
        }

        String privacyValue(JSONObject privacy, String key) { return privacy == null || privacy.isNull(key) ? "indisponível" : privacy.optBoolean(key) ? "em uso" : "livre"; }

        void renderSystem(JSONObject data) {
            if (adjusting) return; JSONObject controls = data.optJSONObject("controls"); JSONArray items = controls == null ? null : controls.optJSONArray(type.equals("brightness") ? "monitors" : "powerPlans");
            String key = type + String.valueOf(items); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            if (type.equals("system-keys")) { LinearLayout row = new ButtonRow(outer.activity); content.addView(row); addCommand(row, "Bloquear", "system", "", "lock"); row = new ButtonRow(outer.activity); content.addView(row); addCommand(row, "Desligar tela", "system", "", "monitor-off"); return; }
            if (items != null) for (int i = 0; i < items.length(); i++) { JSONObject item = items.optJSONObject(i); if (item == null) continue; final String id = item.optString("id");
                if (type.equals("power-plans")) { LinearLayout row = new ButtonRow(outer.activity); content.addView(row); Button b = outer.pageButton(item.optString("name") + (item.optString("state").equals("Active") ? " (ativo)" : "")); row.addView(b, new LayoutParams(-1, -2)); b.setEnabled(item.optBoolean("available", true)); b.setOnClickListener(new OnClickListener() { public void onClick(View v) { outer.activity.send("power-plan", id, "", null, null); } }); }
                else { String filter = options.optString("device", ""); if (filter.length() > 0 && !filter.equals(id)) continue; content.addView(outer.pageText(item.optString("name"), 12, 0xffedf5ff, false)); SeekBar seek = new SeekBar(outer.activity); seek.setMax(100); seek.setProgress(item.optInt("brightness", 0)); seek.setEnabled(!item.isNull("brightness")); content.addView(seek); seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() { public void onProgressChanged(SeekBar b, int n, boolean user) { } public void onStartTrackingTouch(SeekBar b) { adjusting = true; } public void onStopTrackingTouch(SeekBar b) { adjusting = false; outer.activity.send("brightness", id, "", b.getProgress(), null); } }); }
            }
            if (content.getChildCount() == 0) content.addView(outer.pageText("Controle indisponível", 12, 0xff91a8be, false));
        }

        void renderSafety(JSONObject data) {
            JSONObject controls = data.optJSONObject("controls"); int reopen = controls == null ? 0 : controls.optInt("micsToUnmute");
            String key = type + ":" + reopen; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            LinearLayout row = new ButtonRow(outer.activity); content.addView(row);
            addCommand(row, type.equals("panic-mute") ? "Silenciar tudo" : "Microfones e câmera OBS", "safety", "", type.equals("panic-mute") ? "panic" : "mics-camera-off");
            if (reopen > 0) { LinearLayout restore = new ButtonRow(outer.activity); content.addView(restore); addCommand(restore, "Reativar microfones", "safety", "", "mics-on"); }
        }

        void renderProcesses(JSONObject data) {
            // After the original's W.processes: pink title, totals, CPU/RAM switch, then cards in one or two columns.
            final android.content.SharedPreferences prefs = outer.activity.getSharedPreferences("widgets", 0); final boolean byCpu = !"mem".equals(prefs.getString("procSort", "cpu"));
            JSONArray groups = data.optJSONArray("processes"); JSONObject pc = data.optJSONObject("pc"), summary = data.optJSONObject("procsSummary");
            float d = outer.activity.getResources().getDisplayMetrics().density; int w = (int)((box.getWidth() - box.getPaddingLeft() - box.getPaddingRight()) / d), h = (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d);
            int cols = w > 460 ? 2 : 1, rows = Math.max(1, (h - 46) / 50); // a card row needs about 44 dp plus the gap on Android 2.3
            String key = (groups == null ? "" : groups.toString()) + byCpu + cols + rows + outer.procIcons.size() + (pc == null ? "" : pc.optString("cpu") + pc.optString("ramUsedGb")); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            LinearLayout head = new LinearLayout(outer.activity); head.setGravity(Gravity.CENTER_VERTICAL); content.addView(head, new LayoutParams(-1, -2));
            if (caption.getContentDescription() == null) caption.setVisibility(GONE);
            head.addView(outer.pageText("PROCESSOS", 11, outer.colors.get("title", 0xfff472b6), true));
            String load = pc == null ? "" : byCpu ? (pc.isNull("cpu") ? "" : "CPU total " + Math.round(pc.optDouble("cpu")) + "% · ") : pc.optDouble("ramTotalGb", 0) > 0 ? "RAM total " + Math.round(pc.optDouble("ramUsedGb") * 100 / pc.optDouble("ramTotalGb")) + "% · " : "";
            String count = summary == null || summary.isNull("total") ? "" : summary.optInt("total") + " processos" + (w > 380 && !summary.isNull("apps") ? " · " + summary.optInt("apps") + " apps · toque em um para detalhes" : "");
            TextView sum = outer.pageText(load + count, 12, 0xff91a8be, false); sum.setSingleLine(true); sum.setEllipsize(android.text.TextUtils.TruncateAt.END); sum.setPadding(outer.activity.dp(10), 0, outer.activity.dp(8), 0); head.addView(sum, new LayoutParams(0, -2, 1));
            LinearLayout seg = new LinearLayout(outer.activity); seg.setPadding(outer.activity.dp(3), outer.activity.dp(3), outer.activity.dp(3), outer.activity.dp(3)); outer.activity.background(seg, outer.activity.shape(0x0fffffff, 0x14ffffff)); head.addView(seg);
            for (final String option : new String[] { "cpu", "mem" }) { boolean on = option.equals(byCpu ? "cpu" : "mem"); TextView b = outer.pageText(option.equals("cpu") ? "CPU" : "RAM", 12, on ? 0xffedf5ff : 0xff91a8be, true); b.setPadding(outer.activity.dp(14), outer.activity.dp(5), outer.activity.dp(14), outer.activity.dp(5)); if (on) outer.activity.background(b, outer.activity.shape(0x1fffffff, 0)); b.setClickable(true);
                b.setOnClickListener(new OnClickListener() { public void onClick(View v) { prefs.edit().putString("procSort", option).commit(); contentKey = ""; refresh(outer.payload); } }); seg.addView(b); }
            ArrayList<JSONObject> list = new ArrayList<JSONObject>(); if (groups != null) for (int i = 0; i < groups.length(); i++) if (groups.optJSONObject(i) != null) list.add(groups.optJSONObject(i));
            if (list.isEmpty()) { TextView empty = outer.pageText("Aguardando processos...", 13, 0xff91a8be, false); LayoutParams s = new LayoutParams(-1, -2); s.topMargin = outer.activity.dp(10); content.addView(empty, s); return; }
            sortProcesses(list, byCpu); int shown = Math.min(list.size(), cols * rows); double max = Math.max(.1, list.get(0).optDouble(byCpu ? "cpu" : "memMb", 0));
            LinearLayout grid = new LinearLayout(outer.activity); LayoutParams gs = new LayoutParams(-1, 0, 1); gs.topMargin = outer.activity.dp(8); content.addView(grid, gs);
            for (int c = 0; c < cols; c++) { LinearLayout col = new LinearLayout(outer.activity); col.setOrientation(VERTICAL); LayoutParams cs = new LayoutParams(0, -1, 1); if (c > 0) cs.leftMargin = outer.activity.dp(8); grid.addView(col, cs);
                for (int r = 0; r < rows; r++) { int i = c * rows + r; if (i >= shown) break; final JSONObject p = list.get(i); View row = processRow(p, byCpu, max, outer.colors.get("title", 0xfff472b6), true); LayoutParams rs = new LayoutParams(-1, 0, 1); if (r > 0) rs.topMargin = outer.activity.dp(6); col.addView(row, rs);
                    row.setClickable(true); row.setOnClickListener(new OnClickListener() { public void onClick(View v) { showProcessDetail(p); } }); }
                for (int r = Math.max(0, shown - c * rows); r < rows; r++) { View filler = new View(outer.activity); LayoutParams rs = new LayoutParams(-1, 0, 1); if (r > 0) rs.topMargin = outer.activity.dp(6); col.addView(filler, rs); } } // keeps row height even when a column is short
        }

        void sortProcesses(ArrayList<JSONObject> list, final boolean byCpu) {
            Collections.sort(list, new Comparator<JSONObject>() { public int compare(JSONObject a, JSONObject b) { int first = Double.compare(b.optDouble(byCpu ? "cpu" : "memMb", 0), a.optDouble(byCpu ? "cpu" : "memMb", 0)); return first != 0 || !byCpu ? first : Double.compare(b.optDouble("memMb", 0), a.optDouble("memMb", 0)); } });
        }

        String memText(double mb) { return mb >= 1024 ? String.format(java.util.Locale.US, "%.1f GB", mb / 1024) : Math.round(mb) + " MB"; }

        /** One process like the original's .proc: icon, name with ×count and lock, a bar, the sorted value and the other one. */
        View processRow(JSONObject p, boolean byCpu, double max, int color, boolean card) {
            LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL);
            if (card) { row.setPadding(outer.activity.dp(10), outer.activity.dp(4), outer.activity.dp(10), outer.activity.dp(4)); outer.activity.background(row, outer.activity.shape(0x0affffff, 0x14ffffff)); }
            android.graphics.Bitmap bitmap = outer.procIcon(p.optString("name")); android.widget.ImageView icon = new android.widget.ImageView(outer.activity); int size = outer.activity.dp(card ? 26 : 22); LayoutParams is = new LayoutParams(size, size); is.rightMargin = outer.activity.dp(10); if (bitmap != null) icon.setImageBitmap(bitmap); row.addView(icon, is);
            LinearLayout info = new LinearLayout(outer.activity); info.setOrientation(VERTICAL); row.addView(info, new LayoutParams(0, -2, 1));
            android.text.SpannableStringBuilder title = new android.text.SpannableStringBuilder(p.optString("title", p.optString("name"))); title.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, title.length(), 0);
            int count = p.optInt("count", 1); if (count > 1) { int at = title.length(); title.append("  ×").append(String.valueOf(count)); title.setSpan(new android.text.style.ForegroundColorSpan(outer.colors.get("mutedText", 0xff8a94a3)), at, title.length(), 0); title.setSpan(new android.text.style.RelativeSizeSpan(.86f), at, title.length(), 0); }
            if (p.optBoolean("locked")) { android.graphics.drawable.Drawable lock = outer.activity.lucide("lucide:lock", outer.activity.dp(12), outer.colors.get("mutedText", 0xff8a94a3)); if (lock != null) { title.append("  "); int at = title.length(); title.append("\ufffc"); title.setSpan(new CenteredIconSpan(lock), at, at + 1, 0); } }
            TextView name = outer.pageText("", 14, 0xffedf5ff, false); name.setText(title); name.setSingleLine(true); name.setEllipsize(android.text.TextUtils.TruncateAt.END); info.addView(name);
            double value = p.optDouble(byCpu ? "cpu" : "memMb", 0); LayoutParams track = new LayoutParams(-1, outer.activity.dp(3)); track.topMargin = outer.activity.dp(4); info.addView(new Bar(outer.activity, (float)Math.min(1, value / max), color), track);
            LinearLayout nums = new LinearLayout(outer.activity); nums.setOrientation(VERTICAL); nums.setGravity(Gravity.RIGHT); nums.setPadding(outer.activity.dp(12), 0, 0, 0); row.addView(nums);
            String cpu = String.format(java.util.Locale.US, "%.1f%%", p.optDouble("cpu", 0)), mem = memText(p.optDouble("memMb", 0));
            TextView main = outer.pageText(byCpu ? cpu : mem, 14, 0xffedf5ff, true); main.setGravity(Gravity.RIGHT); nums.addView(main);
            TextView other = outer.pageText(byCpu ? mem : cpu, 11, 0xff91a8be, false); other.setGravity(Gravity.RIGHT); nums.addView(other);
            return row;
        }

        /** Details of one process in the panel's own sheet; ending it needs a second tap, like a confirmation. */
        void showProcessDetail(final JSONObject p) {
            final boolean canKill = type.equals("processes") && options.optBoolean("allowKill", true) && !p.optBoolean("locked");
            final android.widget.PopupWindow[] holder = new android.widget.PopupWindow[1];
            LinearLayout sheet = outer.sheet(holder, p.optString("title", p.optString("name")).toUpperCase(java.util.Locale.getDefault()), p.optString("name"), outer.colors.get("title", 0xfff472b6), outer.activity.dp(420));
            LinearLayout body = (LinearLayout)sheet.getChildAt(1);
            body.addView(processRow(p, true, Math.max(.1, p.optDouble("cpu", 0)), outer.colors.get("title", 0xfff472b6), false));
            String facts = (p.optInt("count", 1) > 1 ? p.optInt("count") + " processos · " : "") + (p.optBoolean("locked") ? "protegido pelo PhoneBox" : canKill ? "pode ser encerrado" : "encerrar está desativado neste widget");
            TextView info = outer.pageText(facts, 12, 0xff91a8be, false); LayoutParams is = new LayoutParams(-1, -2); is.topMargin = outer.activity.dp(10); body.addView(info, is);
            if (canKill) {
                final Button kill = outer.activity.actionButton("Encerrar"); kill.setTextColor(0xfffca5a5); outer.activity.background(kill, outer.activity.shape(0x29ef4444, 0x66ef4444)); LayoutParams ks = new LayoutParams(-1, outer.activity.dp(44)); ks.topMargin = outer.activity.dp(12); body.addView(kill, ks);
                kill.setOnClickListener(new OnClickListener() { boolean armed; public void onClick(View v) {
                    if (!armed) { armed = true; kill.setText("Toque de novo para encerrar · dados não salvos se perdem"); return; }
                    outer.activity.send("kill", p.optString("name"), "", null, null); holder[0].dismiss(); } });
            }
            holder[0].showAtLocation(LayoutPanel.this, Gravity.CENTER, 0, 0);
        }

        void renderAudio(JSONObject data) {
            if (adjusting) return; JSONObject controls = data.optJSONObject("controls"), audio = controls == null ? null : controls.optJSONObject("audio"); String key = audio == null ? "{}" : audio.toString(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            for (String group : new String[] {"devices", "sessions"}) { JSONArray list = audio == null ? null : audio.optJSONArray(group); if (list == null) continue;
                for (int i = 0; i < list.length(); i++) { JSONObject item = list.optJSONObject(i); if (item == null) continue; final String kind = group.equals("devices") ? "device" : "session", id = item.optString("id");
                    String direction = item.optString("direction"); if ((type.equals("microphone") || type.equals("audio-inputs")) && (!kind.equals("device") || !direction.equals("input"))) continue;
                    if ((type.equals("audio-outputs") || type.equals("device-volume") || type.equals("volume")) && (!kind.equals("device") || !direction.equals("output"))) continue;
                    if (type.equals("app-volume") && !kind.equals("session")) continue;
                    String filter = options.optString(kind.equals("device") ? "device" : "application", ""); if (filter.length() > 0 && !id.equalsIgnoreCase(filter) && !item.optString("name").toLowerCase(java.util.Locale.US).contains(filter.toLowerCase(java.util.Locale.US))) continue;
                    final boolean muted = item.optBoolean("muted"); LinearLayout row = new ButtonRow(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL); content.addView(row);
                    row.addView(outer.pageText(item.optString("name", id), 11, 0xffedf5ff, false), new LayoutParams(0, -2, 2)); SeekBar seek = new SeekBar(outer.activity); seek.setMax(100); seek.setProgress(item.optInt("volume")); row.addView(seek, new LayoutParams(0, outer.activity.dp(48), 2));
                    seek.setEnabled(!kind.equals("device") || item.optBoolean("canControl")); seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() { public void onProgressChanged(SeekBar b, int n, boolean user) { } public void onStartTrackingTouch(SeekBar b) { adjusting = true; } public void onStopTrackingTouch(SeekBar b) { adjusting = false; outer.activity.send(kind, id, "", b.getProgress(), null); } });
                    Button mute = outer.pageButton(""); outer.activity.muteIcon(mute, muted, outer.colors.get("icon", 0xffeaf4ff)); row.addView(mute, new LayoutParams(outer.activity.dp(64), -2)); mute.setEnabled(!kind.equals("device") || item.optBoolean("canControl")); mute.setOnClickListener(new OnClickListener() { public void onClick(View v) { outer.activity.send(kind, id, "", null, !muted); } });
                }
            }
            if (content.getChildCount() == 0) content.addView(outer.pageText("Áudio indisponível", 12, 0xff91a8be, false));
        }

        void renderObs(JSONObject data) {
            JSONObject obs = data.optJSONObject("obs"); String key = obs == null ? "{}" : obs.toString(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            if (obs == null || !obs.optBoolean("connected")) { content.addView(outer.pageText("OBS indisponível", 12, 0xff91a8be, false)); return; }
            content.addView(outer.pageText("OBS conectado", 12, outer.accent, true)); if (!options.optBoolean("control", type.equals("obs"))) return;
            if (!type.equals("obs-scenes")) { LinearLayout row = new ButtonRow(outer.activity); content.addView(row); addCommand(row, "Gravar", "obs", "", "record"); addCommand(row, "Transmitir", "obs", "", "stream"); }
            if (!type.equals("obs-recording")) { JSONArray scenes = obs.optJSONArray("scenes"); if (scenes != null) for (int i = 0; i < scenes.length(); i++) { String name = scenes.optString(i); LinearLayout row = new ButtonRow(outer.activity); content.addView(row); addCommand(row, name, "obs", name, "scene"); } }
        }

        void renderRadio(JSONObject data) {
            JSONObject controls = data.optJSONObject("controls"); JSONArray actions = controls == null ? null : controls.optJSONArray("actions"); String key = actions == null ? "[]" : actions.toString(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            JSONArray ids = options.optJSONArray("ids");
            if (actions != null) for (int i = 0; i < actions.length(); i++) { JSONObject a = actions.optJSONObject(i); if (a == null || !a.optString("kind").equals("radio") || !selected(ids, a.optString("id"))) continue; LinearLayout row = new ButtonRow(outer.activity); content.addView(row); addCommand(row, a.optString("name", "Rádio"), "radio", a.optString("id"), "toggle"); }
            if (content.getChildCount() == 0) content.addView(outer.pageText("Configure estações no PC", 12, 0xff91a8be, false));
        }

        void renderDeck(JSONObject data) {
            JSONObject controls = data.optJSONObject("controls"); if (controls == null) return;
            String key = controls.toString() + options.toString(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            String kinds = outer.deckKinds(type); JSONArray ids = options.optJSONArray("ids");
            for (String group : new String[] {"actions", "shortcuts", "profiles"}) {
                if (group.equals("profiles") && !type.equals("focus-profile") && !type.equals("meeting-profile")) continue;
                JSONArray list = controls.optJSONArray(group); if (list == null) continue;
                for (int i = 0; i < list.length(); i++) { JSONObject item = list.optJSONObject(i); if (item == null) continue;
                    String itemKind = item.optString("kind"); if (!group.equals("profiles") && !kinds.contains("," + itemKind + ",")) continue;
                    final String id = (group.equals("shortcuts") ? "shortcut:" : "") + item.optString("id"); if (!selected(ids, id)) continue;
                    final String kind = group.equals("profiles") ? "profile" : "deck"; final String op = type.equals("app-dock") ? "focus" : "";
                    LinearLayout row = new ButtonRow(outer.activity); content.addView(row); Button b = outer.pageButton(item.optString("name", id));
                    row.addView(b, new LayoutParams(0, outer.activity.dp(44), 1)); b.setEnabled(item.isNull("available") || item.optBoolean("available", true));
                    b.setOnClickListener(new OnClickListener() { public void onClick(View v) { outer.activity.send(kind, id, op, null, null); } });
                    if (type.equals("dev-servers") && itemKind.equals("server")) addCommand(row, "Parar", "deck", id, "stop");
                    if (type.equals("soundboard") && itemKind.equals("sound")) addCommand(row, "Parar", "sound-stop", id, "");
                }
            }
            if (content.getChildCount() == 0) content.addView(outer.pageText("Configure ações no Control Deck do PC", 12, 0xff91a8be, false));
        }

        boolean selected(JSONArray ids, String id) { if (ids == null || ids.length() == 0) return true; for (int i = 0; i < ids.length(); i++) if (id.equals(ids.optString(i))) return true; return false; }

        void renderPageButtons() {
            String key = outer.pages.toString() + options.toString(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews(); JSONArray ids = options.optJSONArray("ids");
            LinearLayout list = new ButtonRow(outer.activity); list.setOrientation(VERTICAL); content.addView(list, new LayoutParams(-1, -2));
            for (int i = 0; i < outer.pages.size(); i++) { final int index = i; JSONObject p = outer.pages.get(i); boolean visible = ids == null || ids.length() == 0; if (ids != null) for (int j = 0; j < ids.length(); j++) if (p.optString("id").equals(ids.optString(j))) visible = true; if (!visible) continue;
                Button b = outer.pageButton(p.optString("title")); outer.activity.configuredIcon(b, p.optString("icon", ""), outer.colors.get("icon", 0xffeaf4ff)); list.addView(b, new LayoutParams(-1, -2)); b.setOnClickListener(new OnClickListener() { public void onClick(View v) { outer.select(index); } }); }
        }

        void renderShortcuts(JSONObject data) {
            JSONArray all = data.optJSONArray("shortcuts"); String key = (all == null ? "[]" : all.toString()) + options.toString() + ":" + content.getWidth(); if (key.equals(contentKey)) return;
            if (content.getWidth() <= 0) { content.post(new Runnable() { public void run() { if (outer.payload != null && content.getWidth() > 0) renderShortcuts(outer.payload); } }); return; }
            contentKey = key; content.removeAllViews();
            JSONArray ids = options.optJSONArray("ids"); String single = options.optString("id", ""); int columns = type.equals("button") ? 1 : Math.max(1, Math.min(Math.min(8, options.optInt("columns", 4)), (content.getWidth() + outer.activity.dp(6)) / outer.activity.dp(54))); int count = 0; LinearLayout row = null;
            ArrayList<JSONObject> chosen = new ArrayList<JSONObject>();
            if (all != null) {
                if (type.equals("button")) { JSONObject found = null; for (int i = 0; i < all.length(); i++) { JSONObject s = all.optJSONObject(i); if (s != null && single.equals(s.optString("id"))) { found = s; break; } } if (found == null && all.length() > 0) found = all.optJSONObject(0); if (found != null) chosen.add(found); }
                else if (ids != null && ids.length() > 0) { for (int j = 0; j < ids.length(); j++) for (int i = 0; i < all.length(); i++) { JSONObject s = all.optJSONObject(i); if (s != null && ids.optString(j).equals(s.optString("id"))) { chosen.add(s); break; } } }
                else for (int i = 0; i < all.length(); i++) { JSONObject s = all.optJSONObject(i); if (s != null) chosen.add(s); }
            }
            for (JSONObject s : chosen) { final String id = s.optString("id");
                if (count % columns == 0) { row = new ButtonRow(outer.activity); if (type.equals("button")) content.addView(row, new LayoutParams(-1, 0, 1)); else content.addView(row); }
                Button b = outer.pageButton(s.optString("label", id)); outer.activity.configuredIcon(b, s.optString("icon", ""), outer.colors.get("icon", 0xffeaf4ff)); if (type.equals("button")) b.setTextSize(18); row.addView(b, new LayoutParams(0, type.equals("button") ? -1 : -2, 1)); b.setOnClickListener(new OnClickListener() { public void onClick(View v) { outer.activity.queue(id); } }); count++;
            }
            if (count == 0) content.addView(outer.pageText("Nenhum atalho configurado", 12, 0xff91a8be, false));
        }

        // ---- notifications, pushed values and the on-air sign, after the original's W.inbox, W.push and W.onair
        int levelColor(String level, int fallback) { return level.equals("ok") || level.equals("success") ? 0xff22c55e : level.equals("warn") || level.equals("warning") ? 0xfff59e0b : level.equals("error") || level.equals("fail") || level.equals("failure") ? 0xffef4444 : level.equals("info") ? 0xff60a5fa : fallback; }

        /** The original's levelOf(): a word such as "ok", "down" or "building" in the value stands for a level. */
        String levelOf(String declared, Object value) {
            if (declared != null && declared.length() > 0) return declared; if (!(value instanceof String)) return ""; String v = ((String)value).toLowerCase(java.util.Locale.US);
            return v.matches("ok|pass|passed|success|green|up|online") ? "ok" : v.matches("fail|failed|failure|error|red|down|offline|broken") ? "error" : v.matches("running|pending|building|warn|warning|yellow") ? "warn" : "";
        }

        String fmtValue(Object x) { if (x instanceof Number) { double v = ((Number)x).doubleValue(); return Math.abs(v) >= 100 ? String.valueOf(Math.round(v)) : String.valueOf(Math.round(v * 10) / 10.0).replaceAll("\\.0$", ""); } if (x instanceof Boolean) return ((Boolean)x) ? "Ligado" : "Desligado"; return x == null || x == JSONObject.NULL ? "-" : String.valueOf(x); }
}
