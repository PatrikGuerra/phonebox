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
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;

/** Renders the desktop editor's public pages without depending on the old Android WebView. */
final class LayoutPanel extends LinearLayout {
    private final MainActivity activity;
    private final TextView title, indicator;
    private final Grid grid;
    private final ArrayList<JSONObject> pages = new ArrayList<JSONObject>();
    private final ArrayList<Card> cards = new ArrayList<Card>();
    private JSONObject payload;
    private String layoutKey = "", selectedId = "", previousResult = "";
    private int pageIndex, accent = 0xff54dfbd;

    LayoutPanel(MainActivity a) {
        super(a); activity = a; setOrientation(VERTICAL); setPadding(a.dp(12), a.dp(10), a.dp(12), a.dp(8)); setBackgroundColor(0xff0a1422);
        LinearLayout bar = new LinearLayout(a); bar.setGravity(Gravity.CENTER_VERTICAL); addView(bar, new LayoutParams(-1, a.dp(48)));
        Button previous = a.actionButton("‹"); bar.addView(previous, new LayoutParams(a.dp(54), -1));
        title = a.text("PhoneBox", 17, 0xfff1f7ff, true); title.setGravity(Gravity.CENTER); bar.addView(title, new LayoutParams(0, -1, 1));
        Button next = a.actionButton("›"); bar.addView(next, new LayoutParams(a.dp(54), -1));
        Button dashboard = a.actionButton("Painel completo"); bar.addView(dashboard, new LayoutParams(a.dp(130), -1));
        previous.setOnClickListener(new OnClickListener() { public void onClick(View v) { select(pageIndex - 1); } });
        next.setOnClickListener(new OnClickListener() { public void onClick(View v) { select(pageIndex + 1); } });
        dashboard.setOnClickListener(new OnClickListener() { public void onClick(View v) { activity.showDashboard(); } });
        grid = new Grid(a); addView(grid, new LayoutParams(-1, 0, 1));
        indicator = a.text("", 11, accent, true); indicator.setGravity(Gravity.CENTER); addView(indicator, new LayoutParams(-1, a.dp(22)));
    }

    boolean ready() { return !pages.isEmpty(); }
    void offline() { indicator.setText("USB desconectado"); }

    void update(JSONObject data) {
        payload = data;
        JSONObject layout = data.optJSONObject("layout");
        if (layout == null) return;
        String key = layout.toString();
        if (!key.equals(layoutKey)) {
            layoutKey = key; pages.clear(); JSONArray all = layout.optJSONArray("pages");
            if (all != null) for (int i = 0; i < all.length(); i++) { JSONObject page = all.optJSONObject(i); if (page != null && page.optBoolean("enabled", true)) pages.add(page); }
            JSONObject display = layout.optJSONObject("display");
            if (display != null) try { accent = android.graphics.Color.parseColor(display.optString("accent", "#54dfbd")); } catch (IllegalArgumentException ignored) { }
            indicator.setTextColor(accent);
            if (selectedId.length() == 0) selectedId = activity.getSharedPreferences("legacy", 0).getString("page", "");
            if (selectedId.length() == 0) selectedId = layout.optString("homePage", "");
            pageIndex = 0; for (int i = 0; i < pages.size(); i++) if (pages.get(i).optString("id").equals(selectedId)) pageIndex = i;
            rebuild();
        }
        if (!pages.isEmpty()) indicator.setText((pageIndex + 1) + " / " + pages.size() + "    •    USB");
        for (Card card : cards) card.refresh(data);
        String result = data.optString("result", ""); if ("null".equals(result)) result = "";
        if (result.length() > 0 && !result.equals(previousResult)) Toast.makeText(activity, result, Toast.LENGTH_LONG).show(); previousResult = result;
    }

    private void select(int index) {
        if (pages.isEmpty()) return;
        pageIndex = (index + pages.size()) % pages.size(); selectedId = pages.get(pageIndex).optString("id");
        activity.getSharedPreferences("legacy", 0).edit().putString("page", selectedId).apply(); rebuild();
        if (payload != null) for (Card card : cards) card.refresh(payload);
    }

    private void rebuild() {
        grid.removeAllViews(); cards.clear(); if (pages.isEmpty()) return;
        JSONObject page = pages.get(pageIndex); selectedId = page.optString("id");
        title.setText(page.optString("title", selectedId)); indicator.setText((pageIndex + 1) + " / " + pages.size() + "    •    USB");
        JSONObject display = payload.optJSONObject("layout").optJSONObject("display");
        boolean portrait = getResources().getDisplayMetrics().heightPixels > getResources().getDisplayMetrics().widthPixels * 1.05;
        boolean tabletRows = display != null && display.optBoolean("tabletRows");
        int width = getResources().getDisplayMetrics().widthPixels, height = getResources().getDisplayMetrics().heightPixels;
        int designRows = tabletRows && Math.min(width, height) / getResources().getDisplayMetrics().density >= 600 ? Math.min(18, Math.max(6, Math.round(6 * (752f / 333f) / (Math.max(width, height) / (float)Math.min(width, height))))) : 6;
        int columns = portrait ? 6 : 12, rows = portrait ? 12 : designRows;
        JSONArray widgets = page.optJSONArray("widgets"); ArrayList<JSONObject> ordered = new ArrayList<JSONObject>();
        if (widgets != null) for (int i = 0; i < widgets.length(); i++) { JSONObject w = widgets.optJSONObject(i); if (w != null) ordered.add(w); }
        Collections.sort(ordered, new Comparator<JSONObject>() { public int compare(JSONObject a, JSONObject b) { int y = a.optInt("y") - b.optInt("y"); return y != 0 ? y : a.optInt("x") - b.optInt("x"); } });
        boolean own = portrait && page.optBoolean("upright", false); boolean[][] occupied = new boolean[200][6];
        ArrayList<int[]> places = new ArrayList<int[]>(); ArrayList<JSONObject> shown = new ArrayList<JSONObject>();
        for (JSONObject widget : ordered) {
            int x = widget.optInt("x"), y = widget.optInt("y"), w = Math.max(1, widget.optInt("w", 1)), h = Math.max(1, widget.optInt("h", 1));
            if (!portrait) { if (x < 0 || y < 0 || x >= columns || y >= rows) continue; w = Math.min(w, columns - x); h = Math.min(h, rows - y); }
            else if (own) { JSONObject u = widget.optJSONObject("upright"); if (u == null) continue; x = Math.max(0, u.optInt("x")); y = Math.max(0, u.optInt("y")); w = Math.max(1, Math.min(6 - x, u.optInt("w", 1))); h = Math.max(1, Math.min(12 - y, u.optInt("h", 1))); if (x >= 6 || y >= 12) continue; }
            else {
                if (y >= designRows) continue; if (w > 6) { h = (int)Math.ceil(w * h / 6.0); w = 6; }
                boolean found = false;
                for (int yy = 0; yy + h <= 200 && !found; yy++) for (int xx = 0; xx + w <= 6 && !found; xx++) {
                    boolean free = true; for (int r = yy; r < yy + h; r++) for (int c = xx; c < xx + w; c++) if (occupied[r][c]) free = false;
                    if (free) { x = xx; y = yy; for (int r = yy; r < yy + h; r++) for (int c = xx; c < xx + w; c++) occupied[r][c] = true; found = true; }
                }
                if (!found) continue; rows = Math.max(rows, y + h);
            }
            shown.add(widget); places.add(new int[] {x,y,w,h});
        }
        grid.configure(columns, rows);
        for (int i = 0; i < shown.size(); i++) { Card card = new Card(shown.get(i)); cards.add(card); grid.add(card.box, places.get(i)); }
    }

    private final class Grid extends ViewGroup {
        private int cols = 12, rows = 6; private final ArrayList<int[]> places = new ArrayList<int[]>();
        Grid(MainActivity a) { super(a); }
        void configure(int c, int r) { cols = c; rows = r; places.clear(); }
        void add(View v, int[] at) { places.add(at); addView(v); }
        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs); setMeasuredDimension(w, h);
            for (int i = 0; i < getChildCount(); i++) { int[] p = places.get(i); getChildAt(i).measure(MeasureSpec.makeMeasureSpec(Math.max(0, w * p[2] / cols - activity.dp(5)), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Math.max(0, h * p[3] / rows - activity.dp(5)), MeasureSpec.EXACTLY)); }
        }
        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int w = r - l, h = b - t; for (int i = 0; i < getChildCount(); i++) { int[] p = places.get(i); View v = getChildAt(i); int x = w * p[0] / cols, y = h * p[1] / rows; v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight()); }
        }
    }

    private final class Card {
        final JSONObject widget, options;
        final String type, pageId;
        final LinearLayout box, content;
        final TextView caption, body;
        String contentKey = "";
        Card(JSONObject w) {
            widget = w; type = w.optString("type"); pageId = selectedId; JSONObject o = w.optJSONObject("options"); options = o == null ? new JSONObject() : o;
            box = new LinearLayout(activity); box.setOrientation(VERTICAL); box.setPadding(activity.dp(10), activity.dp(8), activity.dp(10), activity.dp(8)); activity.background(box, activity.shape(0xff162438, 0xff2a4159));
            caption = activity.text(label(type), 11, accent, true); box.addView(caption);
            ScrollView scroller = new ScrollView(activity); scroller.setFillViewport(true); box.addView(scroller, new LayoutParams(-1, 0, 1));
            content = new LinearLayout(activity); content.setOrientation(VERTICAL); scroller.addView(content);
            body = activity.text("Aguardando dados...", 15, 0xffedf5ff, false); content.addView(body);
        }
        void refresh(JSONObject data) {
            JSONObject pc = data.optJSONObject("pc"), gpu = pc == null ? null : pc.optJSONObject("gpu"), media = data.optJSONObject("media");
            String value = null;
            if (type.equals("clock")) { value = data.optString("clock", "--:--"); if (options.optBoolean("weather", false)) { JSONObject wx = data.optJSONObject("weather"); if (wx != null) value += "\n" + wx.optString("city") + "  " + wx.optString("temperature") + " °C"; } }
            else if (type.equals("stat") || type.equals("gauge") || type.equals("chart")) {
                String metric = options.optString("metric", "cpu"); JSONArray metrics = options.optJSONArray("metrics"); if (type.equals("chart") && metrics != null && metrics.length() > 0) metric = metrics.optString(0, "cpu");
                caption.setText(metric.toUpperCase(java.util.Locale.US)); value = metric(pc, gpu, data, metric);
            }
            else if (type.equals("meters")) value = "CPU  " + metric(pc,gpu,data,"cpu") + "\nGPU  " + metric(pc,gpu,data,"gpu") + "\nRAM  " + metric(pc,gpu,data,"ram") + "\nRede  " + metric(pc,gpu,data,"net");
            else if (type.equals("gpu")) value = gpu == null ? "GPU indisponível" : gpu.optString("name") + "\n" + metric(pc,gpu,data,"gpu") + "  •  " + gpu.optString("temp", "--") + " °C";
            else if (type.equals("weather") || type.equals("forecast")) { JSONObject weather = data.optJSONObject("weather"); value = weather == null ? "Clima indisponível" : weather.optString("city") + "\n" + weather.optString("temperature") + " °C"; }
            else if (type.equals("media")) { value = media == null ? "Nenhuma mídia ativa" : media.optString("title", "Mídia") + "\n" + media.optString("artist", ""); }
            else if (type.equals("calendar") || type.equals("agenda") || type.equals("nextup")) { JSONObject cal = data.optJSONObject("calendar"); JSONArray events = cal == null ? null : cal.optJSONArray("events"); StringBuilder b = new StringBuilder(); if (events != null) for (int i = 0; i < events.length(); i++) { JSONObject e = events.optJSONObject(i); if (e != null) b.append(e.optString("date")).append("  ").append(e.optString("title")).append("\n"); } value = b.length() == 0 ? "Nenhum evento" : b.toString(); }
            else if (type.equals("processes") || type.equals("topprocs")) { JSONArray ps = data.optJSONArray("processes"); StringBuilder b = new StringBuilder(); if (ps != null) for (int i = 0; i < Math.min(6, ps.length()); i++) { JSONObject p = ps.optJSONObject(i); if (p != null) b.append(p.optString("title", p.optString("name"))).append("  ").append(p.optString("cpu", "--")).append("%\n"); } value = b.length() == 0 ? "Sem processos" : b.toString(); }
            else if (type.equals("label")) value = options.optString("text", "");
            else if (type.equals("note")) { value = options.optString("text", "Toque para editar"); box.setOnClickListener(new OnClickListener() { public void onClick(View v) { editNote(); } }); }
            else if (type.equals("shortcuts") || type.equals("button")) { renderShortcuts(data); return; }
            else value = "Widget ainda não adaptado: " + type + "\nAbra Painel completo para os recursos disponíveis.";
            body.setText(value);
            if (type.equals("media") && content.getChildCount() == 1) {
                LinearLayout row = new LinearLayout(activity); content.addView(row); addCommand(row, "‹", "media", "", "prev"); addCommand(row, "▶ / ❚❚", "media", "", "playpause"); addCommand(row, "›", "media", "", "next");
            }
        }
        void renderShortcuts(JSONObject data) {
            JSONArray all = data.optJSONArray("shortcuts"); String key = (all == null ? "[]" : all.toString()) + options.toString(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            JSONArray ids = options.optJSONArray("ids"); String single = options.optString("id", ""); int columns = type.equals("button") ? 1 : Math.max(1, Math.min(8, options.optInt("columns", 4))); int count = 0; LinearLayout row = null;
            if (all != null) for (int i = 0; i < all.length(); i++) { JSONObject s = all.optJSONObject(i); if (s == null) continue; final String id = s.optString("id"); boolean allowed = ids == null || ids.length() == 0;
                if (ids != null) for (int j = 0; j < ids.length(); j++) if (id.equals(ids.optString(j))) allowed = true;
                if (type.equals("button")) allowed = single.length() == 0 ? count == 0 : single.equals(id); if (!allowed) continue;
                if (count % columns == 0) { row = new LinearLayout(activity); content.addView(row); }
                Button b = activity.actionButton(s.optString("label", id)); row.addView(b, new LayoutParams(0, activity.dp(48), 1)); b.setOnClickListener(new OnClickListener() { public void onClick(View v) { activity.queue(id); } }); count++; if (type.equals("button")) break;
            }
            if (count == 0) content.addView(activity.text("Nenhum atalho configurado", 12, 0xff91a8be, false));
        }
        void editNote() {
            final android.widget.EditText input = new android.widget.EditText(activity); input.setMinLines(3); input.setText(options.optString("text", "")); input.setFilters(new android.text.InputFilter[] { new android.text.InputFilter.LengthFilter(500) });
            JSONObject layout = payload.optJSONObject("layout"); final String version = layout == null ? "" : layout.optString("version", "");
            new AlertDialog.Builder(activity).setTitle("Nota").setView(input).setPositiveButton("Salvar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int which) { activity.sendNote(pageId, widget.optString("id"), input.getText().toString(), version); } }).setNegativeButton("Cancelar", null).show();
        }
        void addCommand(LinearLayout row, String text, final String kind, final String id, final String op) { Button b = activity.actionButton(text); row.addView(b, new LayoutParams(0, activity.dp(42), 1)); b.setOnClickListener(new OnClickListener() { public void onClick(View v) { activity.send(kind, id, op, null, null); } }); }
    }
    private String metric(JSONObject pc, JSONObject gpu, JSONObject data, String m) {
        if (pc == null) return "--";
        if (m.equals("cpu")) return pc.isNull("cpu") ? "--" : pc.optString("cpu") + "%";
        if (m.equals("gpu")) return gpu == null || gpu.isNull("util") ? "--" : gpu.optString("util") + "%";
        if (m.equals("ram")) return pc.optString("ramUsedGb", "--") + " / " + pc.optString("ramTotalGb", "--") + " GB";
        if (m.equals("net") || m.equals("down") || m.equals("up")) return String.format(java.util.Locale.US, "↓ %.1f  ↑ %.1f KB/s", pc.optDouble("netDownBps", 0) / 1024, pc.optDouble("netUpBps", 0) / 1024);
        if (m.equals("ping")) { JSONObject ping = data.optJSONObject("ping"); return ping == null || ping.isNull("ms") ? "--" : ping.optString("ms") + " ms"; }
        return "Métrica indisponível";
    }
    private String label(String type) {
        if (type.equals("clock")) return "RELÓGIO"; if (type.equals("media")) return "MÍDIA"; if (type.equals("shortcuts") || type.equals("button")) return "ATALHOS";
        if (type.equals("processes") || type.equals("topprocs")) return "PROCESSOS"; if (type.equals("calendar") || type.equals("agenda")) return "AGENDA";
        if (type.equals("weather") || type.equals("forecast")) return "CLIMA"; if (type.equals("note")) return "NOTA";
        return type.toUpperCase(java.util.Locale.US);
    }
}
