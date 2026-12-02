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

/** Renders the desktop editor's public pages, using WebView only for custom HTML. */
final class LayoutPanel extends LinearLayout {
    private final MainActivity activity;
    private final TextView indicator;
    private final PageDots dots;
    private final LinearLayout navigation;
    private final Button previousButton, nextButton, dashboardButton;
    private final Grid grid;
    private final ArrayList<JSONObject> pages = new ArrayList<JSONObject>();
    private final ArrayList<Card> cards = new ArrayList<Card>();
    private JSONObject payload;
    private JSONObject cachedLayout;
    private volatile String revision = "";
    private String layoutKey = "", previousResult = "";
    private volatile String selectedId = "";
    private volatile String stackState = "{}";
    private int pageIndex, accent = 0xff54dfbd;
    private String theme = "default";
    private PageColors colors = new PageColors(null);
    private boolean disconnected = true;
    private long hostEpoch = 0, hostElapsed = 0, lastTelemetry = 0;
    private int hostOffset = 0;
    private final ArrayList<Float> cpu = new ArrayList<Float>(), gpu = new ArrayList<Float>(), ram = new ArrayList<Float>(), down = new ArrayList<Float>(), up = new ArrayList<Float>();
    private final Handler handler = new Handler();
    private final Runnable tick = new Runnable() { public void run() { for (Card card : cards) card.tick(); updateIndicator(); handler.postDelayed(this, 1000); } };

    LayoutPanel(MainActivity a) {
        super(a); activity = a; setOrientation(VERTICAL); setPadding(a.dp(12), a.dp(10), a.dp(12), a.dp(4)); setBackgroundColor(0xff06080b);
        // Like the original panel: no title bar, a compact page row under the grid.
        LinearLayout bar = new LinearLayout(a); navigation = bar; bar.setGravity(Gravity.CENTER);
        Button previous = a.actionButton(""); a.flatButton(previous); bar.addView(previous, new LayoutParams(a.dp(44), -1));
        a.icon(previous, "back", "Página anterior", 0x99ffffff);
        dots = new PageDots(a); dots.setFocusable(true); dots.setClickable(true); dots.setOnClickListener(new OnClickListener() { public void onClick(View v) { showPagePicker(); } }); bar.addView(dots, new LayoutParams(-2, -1));
        Button next = a.actionButton(""); a.flatButton(next); bar.addView(next, new LayoutParams(a.dp(44), -1));
        a.icon(next, "forward", "Próxima página", 0x99ffffff);
        Button dashboard = a.actionButton(""); a.flatButton(dashboard); bar.addView(dashboard, new LayoutParams(a.dp(44), -1));
        a.configuredIcon(dashboard, "lucide:layout-grid", 0x99ffffff); dashboard.setContentDescription("Painel completo");
        previousButton = previous; nextButton = next; dashboardButton = dashboard;
        previous.setOnClickListener(new OnClickListener() { public void onClick(View v) { select(pageIndex - 1); } });
        next.setOnClickListener(new OnClickListener() { public void onClick(View v) { select(pageIndex + 1); } });
        dashboard.setOnClickListener(new OnClickListener() { public void onClick(View v) { activity.showDashboard(); } });
        grid = new Grid(a); addView(grid, new LayoutParams(-1, 0, 1)); addView(bar, new LayoutParams(-1, a.dp(40)));
        indicator = a.text("", 12, 0xffffbe68, true); indicator.setGravity(Gravity.CENTER_VERTICAL); indicator.setPadding(a.dp(8), 0, 0, 0); indicator.setFocusable(true); indicator.setOnClickListener(new OnClickListener() { public void onClick(View v) { new AlertDialog.Builder(activity).setTitle("Conexão").setMessage("A reconexão é automática. Verifique o cabo USB, a ponte e o agente PhoneBox no PC.").setPositiveButton("OK", null).show(); } }); bar.addView(indicator, new LayoutParams(-2, -1));
    }

    boolean ready() { return !pages.isEmpty(); }
    String revision() { return revision; }
    String currentPage() { return selectedId; }
    String currentStacks() { return stackState; }
    private void updateStackState() { JSONObject state = new JSONObject(); for (Card c : cards) if (c.type.equals("stack") && c.stackChild != null) try { state.put(c.widget.optString("id"), c.stackChildId()); } catch (org.json.JSONException ignored) { } stackState = state.toString(); }
    void restore() {
        String stored = activity.getSharedPreferences("legacy", 0).getString("cachedLayout", "");
        if (stored.length() == 0) return;
        try { JSONObject data = new JSONObject(); data.put("layout", new JSONObject(stored)); update(data); offline(); }
        catch (org.json.JSONException ignored) { }
    }
    void offline() { disconnected = true; updateIndicator(); }
    private void updateIndicator() {
        if (pages.isEmpty()) return;
        boolean unavailable = payload != null && payload.optBoolean("agentOffline");
        long age = lastTelemetry == 0 ? -1 : Math.max(0, (android.os.SystemClock.elapsedRealtime() - lastTelemetry) / 1000);
        String last = age < 0 ? "última atualização desconhecida" : "última atualização há " + age + " s";
        String message = disconnected ? "Reconectando USB • " + last : unavailable ? "PC indisponível • " + last : age >= 3 ? "USB conectado • " + last : "";
        // The original page row shows only dots; the connection text appears only when something is wrong.
        indicator.setVisibility(message.length() == 0 ? GONE : VISIBLE); indicator.setText(message); indicator.setContentDescription(message + ". Toque para ajuda de conexão");
        isConnected = message.length() == 0;
    }
    private boolean isConnected;
    /** Page indicator from the original: a pill for the current page and small dots for the rest. */
    private static final class PageDots extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG); private final android.graphics.RectF r = new android.graphics.RectF(); private final float d; private int count, index;
        PageDots(android.content.Context c) { super(c); d = c.getResources().getDisplayMetrics().density; }
        void show(int count, int index) { this.count = count; this.index = index; requestLayout(); invalidate(); }
        @Override protected void onMeasure(int w, int h) { setMeasuredDimension((int)((count * 12 + 10 + 16) * d), getDefaultSize(0, h)); }
        @Override protected void onDraw(Canvas canvas) {
            float x = 8 * d, y = getHeight() / 2f;
            for (int i = 0; i < count; i++) { float w = (i == index ? 16 : 6) * d; paint.setColor(i == index ? 0xb3ffffff : 0x38ffffff); r.set(x, y - 3 * d, x + w, y + 3 * d); canvas.drawRoundRect(r, 3 * d, 3 * d, paint); x += w + 6 * d; }
        }
    }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); handler.post(tick); }
    @Override protected void onDetachedFromWindow() { handler.removeCallbacks(tick); super.onDetachedFromWindow(); }
    private String lastSeq = null;
    private void sample(ArrayList<Float> history, double value) { if (history.size() >= HIST) history.remove(0); history.add(Double.isNaN(value) ? 0f : (float)value); } // the original pushes 0 for a missing value
    private long nowMillis() { return hostEpoch > 0 ? hostEpoch + android.os.SystemClock.elapsedRealtime() - hostElapsed : System.currentTimeMillis(); }
    private java.util.TimeZone hostZone() { return hostEpoch > 0 ? new java.util.SimpleTimeZone(hostOffset, "PhoneBox-PC") : java.util.TimeZone.getDefault(); }
    private java.util.TimeZone zoneFromHost(String zone) { JSONObject offsets = payload == null ? null : payload.optJSONObject("timezoneOffsets"); return offsets == null || offsets.isNull(zone) ? null : new java.util.SimpleTimeZone(offsets.optInt(zone), zone); }

    /** Process icons received from the bridge: memory first, then the app's cache folder, so each one crosses USB once. */
    private final java.util.HashMap<String, android.graphics.Bitmap> procIcons = new java.util.HashMap<String, android.graphics.Bitmap>();
    private java.io.File iconFile(String name) { return new java.io.File(new java.io.File(activity.getCacheDir(), "proc-icons"), name.replaceAll("[^A-Za-z0-9._-]", "_") + ".png"); }
    void storeIcons(JSONObject icons) {
        if (icons == null) return; java.util.Iterator<String> names = icons.keys();
        while (names.hasNext()) { String name = names.next(); try { byte[] png = android.util.Base64.decode(icons.optString(name), android.util.Base64.DEFAULT); android.graphics.Bitmap bitmap = android.graphics.BitmapFactory.decodeByteArray(png, 0, png.length); if (bitmap == null) continue; procIcons.put(name, bitmap);
            java.io.File file = iconFile(name); file.getParentFile().mkdirs(); java.io.FileOutputStream out = new java.io.FileOutputStream(file); try { out.write(png); } finally { out.close(); } } catch (IllegalArgumentException e) { } catch (java.io.IOException e) { } }
    }
    android.graphics.Bitmap procIcon(String name) {
        if (procIcons.containsKey(name)) return procIcons.get(name);
        java.io.File file = iconFile(name); android.graphics.Bitmap bitmap = file.isFile() ? android.graphics.BitmapFactory.decodeFile(file.getPath()) : null;
        if (bitmap != null) procIcons.put(name, bitmap); // a missing icon is looked up again, it may still arrive
        return bitmap;
    }
    // a spectrum frame arrives alone about 5 times a second: feed the bars and skip the full refresh of every card
    void spectrumFrame(JSONObject frame) { for (Card card : cards) card.feedSpectrum(frame); }
    void update(JSONObject data) {
        storeIcons(data.optJSONObject("procIcons"));
        payload = data;
        long epoch = data.optLong("epochMs", 0); if (epoch > 0 && epoch != hostEpoch) { hostEpoch = epoch; hostElapsed = android.os.SystemClock.elapsedRealtime(); hostOffset = data.optInt("utcOffsetMs", 0); if (!data.optBoolean("agentOffline") && !data.isNull("pc")) lastTelemetry = hostElapsed; }
        JSONObject pc = data.optJSONObject("pc"), graphics = pc == null ? null : pc.optJSONObject("gpu");
        // One point per agent sample (pc.seq), like the original: a state resent for a media change adds none.
        String seq = pc == null ? "" : pc.optString("seq", ""); boolean fresh = pc != null && (seq.length() == 0 || !seq.equals(lastSeq)); if (pc != null) lastSeq = seq;
        if (fresh) { sample(cpu, pc.optDouble("cpu", Double.NaN)); sample(gpu, graphics == null ? Double.NaN : graphics.optDouble("util", Double.NaN));
            double total = pc.optDouble("ramTotalGb", Double.NaN); sample(ram, total > 0 ? pc.optDouble("ramUsedGb", Double.NaN) * 100 / total : Double.NaN);
            sample(down, pc.optDouble("netDownBps", Double.NaN) / 1024); sample(up, pc.optDouble("netUpBps", Double.NaN) / 1024);
            double[] mem = gpuMem(graphics); sample(vram, mem == null || mem[1] <= 0 ? Double.NaN : mem[0] * 100 / mem[1]);
            JSONObject p = data.optJSONObject("ping"); sample(ping, p == null || p.isNull("ms") ? Double.NaN : p.optDouble("ms"));
            sample(gputemp, graphics == null || graphics.isNull("temp") ? Double.NaN : graphics.optDouble("temp"));
            sample(cputemp, pc.optDouble("cpuTemp", Double.NaN)); sample(cpupower, pc.optDouble("cpuPower", Double.NaN));
            sample(hotspot, graphics == null ? Double.NaN : graphics.optDouble("hotSpot", Double.NaN)); sample(gpuclock, graphics == null ? Double.NaN : graphics.optDouble("clock", Double.NaN));
            sample(gpupower, graphics == null ? Double.NaN : !graphics.isNull("power") ? graphics.optDouble("power") : graphics.optDouble("powerPct", Double.NaN)); }
        JSONObject layout = data.optJSONObject("layout");
        if (layout != null) {
            String incoming = layout.optString("revision", "");
            cachedLayout = layout;
            if (incoming.length() > 0 && !incoming.equals(revision)) {
                revision = incoming;
                activity.getSharedPreferences("legacy", 0).edit().putString("cachedLayout", layout.toString()).apply();
            }
        } else if (cachedLayout != null) {
            layout = cachedLayout;
            try { data.put("layout", layout); } catch (org.json.JSONException ignored) { }
        }
        if (layout == null) return;
        String key = layout.toString();
        if (!key.equals(layoutKey)) {
            layoutKey = key; pages.clear(); JSONArray all = layout.optJSONArray("pages");
            if (all != null) for (int i = 0; i < all.length(); i++) { JSONObject page = all.optJSONObject(i); if (page != null && page.optBoolean("enabled", true)) pages.add(page); }
            JSONObject display = layout.optJSONObject("display");
            if (display != null) try { accent = android.graphics.Color.parseColor(display.optString("accent", "#54dfbd")); } catch (IllegalArgumentException ignored) { }
            theme = display == null ? "default" : display.optString("theme", "default");
            setBackgroundColor(theme.equals("amoled") ? 0xff000000 : theme.equals("warm") ? 0xff0e0907 : theme.equals("graphite") ? 0xff16181c : theme.equals("midnight") ? 0xff060a17 : 0xff06080b);
            if (selectedId.length() == 0) selectedId = activity.getSharedPreferences("legacy", 0).getString("page", "");
            if (selectedId.length() == 0) selectedId = layout.optString("homePage", "");
            pageIndex = 0; for (int i = 0; i < pages.size(); i++) if (pages.get(i).optString("id").equals(selectedId)) pageIndex = i;
            rebuild();
        }
        disconnected = false;
        updateIndicator();
        for (Card card : cards) card.refresh(data);
        String result = data.optString("result", ""); if ("null".equals(result)) result = "";
        if (result.length() > 0 && !result.equals(previousResult)) Toast.makeText(activity, result, Toast.LENGTH_LONG).show(); previousResult = result;
    }

    private void select(int index) {
        if (pages.isEmpty()) return;
        pageIndex = (index + pages.size()) % pages.size(); selectedId = pages.get(pageIndex).optString("id");
        activity.getSharedPreferences("legacy", 0).edit().putString("page", selectedId).apply(); rebuild();
        if (payload != null) for (Card card : cards) card.refresh(payload);
        showPageBadge();
    }

    private android.widget.PopupWindow pageBadge;
    private final Runnable hideBadge = new Runnable() { public void run() { if (pageBadge != null) try { pageBadge.dismiss(); } catch (RuntimeException ignored) { } pageBadge = null; } };
    private final Runnable fadeBadge = new Runnable() { public void run() {
        if (pageBadge == null) return; android.view.animation.AnimationSet out = new android.view.animation.AnimationSet(true);
        out.addAnimation(new android.view.animation.TranslateAnimation(0, 0, 0, -activity.dp(30))); out.addAnimation(new android.view.animation.AlphaAnimation(1, 0)); out.setDuration(250); out.setFillAfter(true);
        pageBadge.getContentView().startAnimation(out); handler.postDelayed(hideBadge, 250); } };
    /** A short badge that slides down from the top with the page icon and name, so a swipe shows where it landed. */
    private void showPageBadge() {
        handler.removeCallbacks(fadeBadge); handler.removeCallbacks(hideBadge); hideBadge.run(); if (getWindowToken() == null) return;
        JSONObject page = pages.get(pageIndex); TextView badge = activity.text(page.optString("title", page.optString("id")), 15, colors.get("text", 0xffeef2f6), true);
        badge.setSingleLine(true); badge.setGravity(Gravity.CENTER_VERTICAL); badge.setPadding(activity.dp(16), activity.dp(8), activity.dp(18), activity.dp(8));
        android.graphics.drawable.Drawable icon = activity.lucide(page.optString("icon", ""), activity.dp(18), colors.get("icon", accent));
        if (icon != null) { if (icon.getBounds().isEmpty()) icon.setBounds(0, 0, activity.dp(18), activity.dp(18)); badge.setCompoundDrawables(icon, null, null, null); badge.setCompoundDrawablePadding(activity.dp(8)); }
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(); bg.setColor(0xf2181b20); bg.setCornerRadius(activity.dp(20)); bg.setStroke(activity.dp(1), 0x24ffffff); activity.background(badge, bg);
        pageBadge = new android.widget.PopupWindow(badge, -2, -2, false); pageBadge.setTouchable(false);
        int[] at = new int[2]; getLocationOnScreen(at); // below the status bar, over the panel's top edge
        pageBadge.showAtLocation(this, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, at[1] + activity.dp(12));
        android.view.animation.AnimationSet in = new android.view.animation.AnimationSet(true);
        in.addAnimation(new android.view.animation.TranslateAnimation(0, 0, -activity.dp(30), 0)); in.addAnimation(new android.view.animation.AlphaAnimation(0, 1)); in.setDuration(220); badge.startAnimation(in);
        handler.postDelayed(fadeBadge, 1300);
    }

    private void selectId(String id) { for (int i = 0; i < pages.size(); i++) if (pages.get(i).optString("id").equals(id)) { select(i); return; } }

    /** The page picker, in the app's own style: a sheet with a grid of page tiles, the current one highlighted. */
    private void showPagePicker() {
        if (pages.isEmpty() || getWindowToken() == null) return;
        final android.widget.PopupWindow[] holder = new android.widget.PopupWindow[1];
        int accentColor = colors.get("icon", accent);
        LinearLayout sheet = sheet(holder, "PÁGINAS", pages.size() + (pages.size() == 1 ? " página" : " páginas"), accentColor, activity.dp(640));
        LinearLayout body = (LinearLayout)sheet.getChildAt(1);
        int columns = pages.size() > 9 ? 4 : 3, tileH = activity.dp(76), gap = activity.dp(8), rows = (pages.size() + columns - 1) / columns;
        ScrollView scroll = new ScrollView(activity); scroll.setVerticalScrollBarEnabled(false); LinearLayout grid = new LinearLayout(activity); grid.setOrientation(VERTICAL); scroll.addView(grid);
        body.addView(scroll, new LinearLayout.LayoutParams(-1, Math.min(rows * (tileH + gap), (int)(getHeight() * .75f))));
        LinearLayout row = null;
        for (int i = 0; i < pages.size(); i++) {
            final int index = i; JSONObject page = pages.get(i); String name = page.optString("title", page.optString("id")); boolean current = i == pageIndex;
            if (i % columns == 0) { row = new LinearLayout(activity); LinearLayout.LayoutParams rs = new LinearLayout.LayoutParams(-1, tileH); rs.bottomMargin = gap; grid.addView(row, rs); }
            LinearLayout tile = new LinearLayout(activity); tile.setOrientation(VERTICAL); tile.setGravity(Gravity.CENTER); tile.setPadding(activity.dp(6), activity.dp(6), activity.dp(6), activity.dp(6));
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(); bg.setCornerRadius(activity.dp(14));
            bg.setColor(current ? accentColor & 0x00ffffff | 0x29000000 : 0x0dffffff); bg.setStroke(activity.dp(current ? 2 : 1), current ? accentColor : 0x1fffffff); activity.background(tile, bg);
            android.graphics.drawable.Drawable glyph = activity.lucide(page.optString("icon", ""), activity.dp(24), current ? accentColor : colors.get("text", 0xffeef2f6));
            if (glyph == null) glyph = activity.lucide("lucide:layout-grid", activity.dp(24), current ? accentColor : colors.get("mutedText", 0xff8a94a3));
            if (glyph != null) { android.widget.ImageView iv = new android.widget.ImageView(activity); iv.setImageDrawable(glyph); LinearLayout.LayoutParams is = new LinearLayout.LayoutParams(activity.dp(26), activity.dp(26)); is.bottomMargin = activity.dp(6); tile.addView(iv, is); }
            TextView label = pageText(name, 13, current ? accentColor : 0xffedf5ff, current); label.setGravity(Gravity.CENTER); label.setMaxLines(2); label.setEllipsize(android.text.TextUtils.TruncateAt.END); tile.addView(label, new LinearLayout.LayoutParams(-1, -2));
            tile.setContentDescription(name + (current ? ", página atual" : "")); tile.setClickable(true); tile.setFocusable(true);
            tile.setOnClickListener(new OnClickListener() { public void onClick(View v) { holder[0].dismiss(); if (index != pageIndex) select(index); } });
            LinearLayout.LayoutParams ts = new LinearLayout.LayoutParams(0, -1, 1); if (i % columns > 0) ts.leftMargin = gap; row.addView(tile, ts);
        }
        for (int i = pages.size() % columns; i > 0 && i < columns; i++) { LinearLayout.LayoutParams ts = new LinearLayout.LayoutParams(0, -1, 1); ts.leftMargin = gap; row.addView(new View(activity), ts); } // keep the last row's tiles the same width
        final ScrollView scroller = scroll; final int rowEnd = (pageIndex / columns + 1) * (tileH + gap); scroll.post(new Runnable() { public void run() { scroller.scrollTo(0, Math.max(0, rowEnd - scroller.getHeight())); } }); // scroll only when the current page is below the fold
        holder[0].showAtLocation(this, Gravity.CENTER, 0, 0);
    }

    /** A dim backdrop with a dark card: header (title, subtitle, close) and an empty body at index 1. Tap outside, × or Back closes it. */
    LinearLayout sheet(final android.widget.PopupWindow[] holder, String title, String subtitle, int color, int maxWidth) {
        android.widget.FrameLayout dim = new android.widget.FrameLayout(activity); dim.setBackgroundColor(0xb3000000);
        LinearLayout sheet = new LinearLayout(activity); sheet.setOrientation(VERTICAL); int pad = activity.dp(16); sheet.setPadding(pad, activity.dp(12), pad, pad);
        android.graphics.drawable.GradientDrawable card = new android.graphics.drawable.GradientDrawable(); card.setColor(colors.get("surface", 0xff111316)); card.setCornerRadius(activity.dp(18)); card.setStroke(activity.dp(1), colors.get("border", 0xff26292e)); activity.background(sheet, card);
        sheet.setClickable(true); // taps on the card must not reach the backdrop
        LinearLayout head = new LinearLayout(activity); head.setGravity(Gravity.CENTER_VERTICAL); sheet.addView(head, new LayoutParams(-1, -2));
        TextView t = pageText(title, 12, color, true); t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END); head.addView(t, new LayoutParams(-2, -2));
        TextView sub = pageText(subtitle, 12, 0xff91a8be, false); sub.setSingleLine(true); sub.setEllipsize(android.text.TextUtils.TruncateAt.END); sub.setPadding(activity.dp(8), 0, 0, 0); head.addView(sub, new LayoutParams(0, -2, 1));
        Button close = activity.actionButton(""); activity.flatButton(close); activity.configuredIcon(close, "lucide:x", colors.get("mutedText", 0xff8a94a3)); if (close.getText().length() == 0) close.setText("×"); close.setContentDescription("Fechar"); head.addView(close, new LayoutParams(activity.dp(40), activity.dp(40)));
        LinearLayout body = new LinearLayout(activity); body.setOrientation(VERTICAL); LayoutParams bs = new LayoutParams(-1, -2); bs.topMargin = activity.dp(6); sheet.addView(body, bs);
        int width = Math.min(maxWidth, (int)(LayoutPanel.this.getWidth() * .9f)); dim.addView(sheet, new android.widget.FrameLayout.LayoutParams(width, -2, Gravity.CENTER));
        final android.widget.PopupWindow popup = new android.widget.PopupWindow(dim, -1, -1, true); holder[0] = popup;
        popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0)); // needed for Back to close it on Android 2.3
        OnClickListener dismiss = new OnClickListener() { public void onClick(View v) { popup.dismiss(); } }; dim.setOnClickListener(dismiss); close.setOnClickListener(dismiss);
        return sheet;
    }

    private void rebuild() {
        for (Card card : cards) card.dispose(); grid.removeAllViews(); cards.clear(); stackState = "{}"; if (pages.isEmpty()) return;
        JSONObject page = pages.get(pageIndex); selectedId = page.optString("id"); colors = new PageColors(page.optJSONObject("palette"));
        int background = theme.equals("amoled") ? 0xff000000 : theme.equals("warm") ? 0xff0e0907 : theme.equals("graphite") ? 0xff16181c : theme.equals("midnight") ? 0xff060a17 : 0xff06080b;
        if (colors.has("background") || theme.equals("amoled")) setBackgroundColor(colors.get("background", background));
        else activity.background(this, new PageBackground(background, accent, theme.equals("graphite")));
        navigation.setBackgroundColor(colors.get("headerBackground", android.graphics.Color.TRANSPARENT));
        Object pagePadding = appearance(page, null, "pagePadding"); int side = activity.dp(pagePadding instanceof Number ? ((Number)pagePadding).intValue() : 12); setPadding(side, activity.dp(10), side, activity.dp(4));
        int navIcon = colors.get("icon", 0x99ffffff);
        activity.icon(previousButton, "back", "Página anterior", navIcon); activity.icon(nextButton, "forward", "Próxima página", navIcon); activity.configuredIcon(dashboardButton, "lucide:layout-grid", navIcon); dashboardButton.setContentDescription("Painel completo");
        dots.show(pages.size(), pageIndex); dots.setContentDescription("Página " + (pageIndex + 1) + " de " + pages.size() + ": " + page.optString("title", selectedId) + ". Toque para escolher outra página"); updateIndicator();
        JSONObject display = payload.optJSONObject("layout").optJSONObject("display");
        boolean portrait = getResources().getDisplayMetrics().heightPixels > getResources().getDisplayMetrics().widthPixels * 1.05;
        boolean tabletRows = display != null && display.optBoolean("tabletRows");
        int width = getResources().getDisplayMetrics().widthPixels, height = getResources().getDisplayMetrics().heightPixels;
        int designRows = tabletRows && Math.min(width, height) / getResources().getDisplayMetrics().density >= 600 ? Math.min(18, Math.max(6, Math.round(6 * (752f / 333f) / (Math.max(width, height) / (float)Math.min(width, height))))) : 6;
        int columns = portrait ? 6 : 12, rows = portrait ? 12 : designRows;
        JSONArray widgets = page.optJSONArray("widgets"); ArrayList<JSONObject> ordered = new ArrayList<JSONObject>();
        if (widgets != null) for (int i = 0; i < widgets.length(); i++) { JSONObject w = widgets.optJSONObject(i); if (w != null) ordered.add(w); }
        Collections.sort(ordered, new Comparator<JSONObject>() { public int compare(JSONObject a, JSONObject b) { int y = a.optInt("y") - b.optInt("y"); return y != 0 ? y : a.optInt("x") - b.optInt("x"); } });
        boolean own = false; if (portrait && page.optBoolean("upright", false)) for (JSONObject w : ordered) if (w.optJSONObject("upright") != null) { own = true; break; }
        boolean[][] occupied = new boolean[200][6];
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
        Object configuredGap = appearance(page, null, "gap"); int gap = configuredGap instanceof Number ? Math.max(0, Math.min(24, ((Number)configuredGap).intValue())) : 5;
        grid.configure(columns, rows, gap);
        for (int i = 0; i < shown.size(); i++) { Card card = new Card(shown.get(i)); cards.add(card); grid.add(card.box, places.get(i)); } updateStackState();
    }

    private final class Grid extends ViewGroup {
        private int cols = 12, rows = 6, gap = 5; private final ArrayList<int[]> places = new ArrayList<int[]>();
        Grid(MainActivity a) { super(a); }
        void configure(int c, int r, int g) { cols = c; rows = r; gap = g; places.clear(); }
        void add(View v, int[] at) { places.add(at); addView(v); }
        // Gaps only between cells: the outer cells reach the grid edges, aligned with the top bar.
        private int start(int size, int at, int count) { return (size + activity.dp(gap)) * at / count; }
        private int span(int size, int at, int length, int count) { return Math.max(0, start(size, at + length, count) - start(size, at, count) - activity.dp(gap)); }
        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs); setMeasuredDimension(w, h);
            for (int i = 0; i < getChildCount(); i++) { int[] p = places.get(i); getChildAt(i).measure(MeasureSpec.makeMeasureSpec(span(w, p[0], p[2], cols), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(span(h, p[1], p[3], rows), MeasureSpec.EXACTLY)); }
        }
        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int w = r - l, h = b - t; for (int i = 0; i < getChildCount(); i++) { int[] p = places.get(i); View v = getChildAt(i); int x = start(w, p[0], cols), y = start(h, p[1], rows); v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight()); }
        }
    }

    // Same presets and rules as the editor's appearance.js resolve(): a style sets radius, gap, padding and border, later layers win.
    private static final String PRESETS = "{\"default\":{},\"cards\":{\"radius\":18,\"gap\":12,\"padding\":12,\"border\":true,\"shadow\":false},\"flat\":{\"radius\":12,\"gap\":12,\"padding\":12,\"border\":false,\"shadow\":false},\"borderless\":{\"radius\":0,\"gap\":12,\"padding\":12,\"border\":false,\"shadow\":false},\"seamless\":{\"radius\":0,\"gap\":0,\"padding\":12,\"border\":true,\"shadow\":false},\"glass\":{\"radius\":20,\"gap\":10,\"padding\":12}}";
    private Object appearance(JSONObject page, JSONObject widget, String key) {
        JSONObject layout = payload == null ? null : payload.optJSONObject("layout"), display = layout == null ? null : layout.optJSONObject("display");
        JSONObject[] layers = { display == null ? null : display.optJSONObject("appearance"), page == null ? null : page.optJSONObject("appearance"), widget == null ? null : widget.optJSONObject("appearance") };
        JSONObject result = new JSONObject();
        try {
            JSONObject presets = new JSONObject(PRESETS);
            for (JSONObject layer : layers) {
                if (layer == null) continue;
                Object style = layer.opt("style");
                if (style instanceof String && presets.has((String)style)) {
                    if (style.equals("default")) result = new JSONObject();
                    JSONObject preset = presets.getJSONObject((String)style); java.util.Iterator<String> names = preset.keys(); while (names.hasNext()) { String name = names.next(); result.put(name, preset.get(name)); }
                    result.put("style", style); if (style.equals("glass")) { result.remove("border"); result.remove("shadow"); }
                }
                Object font = layer.opt("font"); if (font instanceof String && ",default,sans,rounded,condensed,serif,mono,".contains("," + font + ",")) result.put("font", font);
                Object scale = layer.opt("fontScale"); if (scale instanceof Number) result.put("fontScale", Math.max(50, Math.min(200, Math.round(((Number)scale).doubleValue()))));
                for (String limit : new String[] { "radius:32", "gap:24", "padding:24", "pagePadding:32" }) { String name = limit.substring(0, limit.indexOf(':')); Object v = layer.opt(name); if (v instanceof Number) result.put(name, Math.max(0, Math.min(Integer.parseInt(limit.substring(limit.indexOf(':') + 1)), (int)Math.round(((Number)v).doubleValue())))); }
                for (String flag : new String[] { "border", "shadow" }) { Object v = layer.opt(flag); if (v instanceof Boolean) result.put(flag, v); }
            }
        } catch (org.json.JSONException ignored) { }
        return result.opt(key);
    }

    /** Byte rate like the original's rateStr: B/s, KB/s or MB/s, value and unit apart. */
    private static String[] rate(double bps) {
        if (Double.isNaN(bps) || bps < 0) return new String[] { "—", "" };
        if (bps < 1024) return new String[] { String.valueOf(Math.round(bps)), "B/s" };
        double k = bps / 1024; if (k < 1024) return new String[] { k < 10 ? String.format(java.util.Locale.US, "%.1f", k) : String.valueOf(Math.round(k)), "KB/s" };
        return new String[] { String.format(java.util.Locale.US, "%.1f", k / 1024), "MB/s" };
    }
    private static final String[] MOON_NAMES = { "Lua nova", "Crescente", "Quarto crescente", "Gibosa crescente", "Lua cheia", "Gibosa minguante", "Quarto minguante", "Minguante" };
    /** European AQI bands from the original's AQI_BANDS (sky.js): upper limit, name, color. */
    private static final Object[][] AQI_BANDS = { { 20, "Boa", 0xff22c55e }, { 40, "Razoável", 0xff84cc16 }, { 60, "Moderada", 0xffeab308 }, { 80, "Ruim", 0xfff97316 }, { 100, "Muito ruim", 0xffef4444 }, { Integer.MAX_VALUE, "Extremamente ruim", 0xffa855f7 } };
    /** WMO weather code to a short Portuguese name. */
    static String weatherName(int code) {
        return code == 0 ? "Céu limpo" : code == 1 ? "Predomínio de sol" : code == 2 ? "Parcialmente nublado" : code == 3 ? "Nublado" : code == 45 || code == 48 ? "Neblina"
            : code >= 51 && code <= 57 ? "Garoa" : code >= 61 && code <= 67 ? "Chuva" : code >= 71 && code <= 77 || code == 85 || code == 86 ? "Neve" : code >= 80 && code <= 82 ? "Pancadas de chuva" : code >= 95 ? "Tempestade" : "Clima";
    }
    /** WMO weather code to a PanelIcon kind; clear and partly cloudy nights show the moon. */
    static String weatherIcon(int code, boolean day) {
        if (code == 0 || code == 1) return day ? "weather-sun" : "weather-moon";
        if (code == 2) return day ? "weather-partly" : "weather-moon";
        if (code == 45 || code == 48) return "weather-fog";
        if (code >= 95) return "weather-thunder";
        if (code >= 71 && code <= 77 || code == 85 || code == 86) return "weather-snow";
        if (code >= 51 && code <= 67 || code >= 80 && code <= 82) return "weather-rain";
        return "weather-cloud";
    }
    private int pageBackground() { return colors.get("background", theme.equals("amoled") ? 0xff000000 : theme.equals("warm") ? 0xff0e0907 : theme.equals("graphite") ? 0xff16181c : theme.equals("midnight") ? 0xff060a17 : 0xff06080b); }
    private static int mix(int a, int b, float t) {
        return 0xff000000 | Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t) << 16 | Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t) << 8 | Math.round((a & 255) * (1 - t) + (b & 255) * t);
    }
    /** The original's metric colors (style.css :root --cpu, --gpu, --ram, --net, --up). */
    private static int metricColor(String metric) {
        return metric.equals("gpu") || metric.equals("vram") ? 0xff84cc16 : metric.equals("ram") ? 0xffa78bfa : metric.equals("net") || metric.equals("down") ? 0xfff59e0b : metric.equals("up") ? 0xff60a5fa : metric.equals("ping") ? 0xff38bdf8 : metric.equals("gputemp") ? 0xfff97316 : metric.equals("cputemp") ? 0xfffb7185 : metric.equals("hotspot") ? 0xffef4444 : metric.equals("gpupower") ? 0xfffacc15 : metric.equals("gpuclock") ? 0xffa78bfa : metric.equals("cpupower") ? 0xffa3e635 : 0xff2dd4bf;
    }
    private TextView pageText(String value, int size, int color, boolean bold) {
        if (color == 0xffedf5ff) color = colors.get("text", 0xffeef2f6);
        else if (color == 0xff91a8be || color == 0xffb6c7d7) color = colors.get("mutedText", 0xff8a94a3);
        return activity.text(value, size, color, bold);
    }
    private Button pageButton(String value) { Button button = activity.actionButton(value); activity.styleButton(button, colors); button.setMinHeight(activity.dp(48)); button.setSingleLine(false); return button; }
    /** A page palette's chartN color wins; otherwise each metric keeps its original color, like the original's chartColor(). */
    private int chartColor(int index, String metric) { return colors.get("chart" + (index + 1), metricColor(metric)); }

    private String compatibility(String type, JSONObject options) {
        String allowed;
        if (deckKinds(type).length() > 0) allowed = ",title,ids,";
        else if (type.equals("html")) allowed = ",html,url,transparent,title,";
        else if (type.equals("clock")) allowed = ",weather,date,align,";
        else if (type.equals("stat") || type.equals("gauge")) allowed = ",metric,";
        else if (type.equals("chart")) allowed = ",metrics,";
        else if (type.equals("shortcuts")) allowed = ",ids,columns,";
        else if (type.equals("button")) allowed = ",id,";
        else if (type.equals("note") || type.equals("label")) allowed = ",text,color,";
        else if (type.equals("push")) allowed = ",key,title,unit,style,min,max,";
        else if (type.equals("inbox")) allowed = ",";
        else if (type.equals("panic-mute") || type.equals("mics-camera-off")) allowed = ",title,";
        else if (type.equals("docker")) allowed = ",title,filter,stopped,control,";
        else if (type.equals("brightness")) allowed = ",title,device,";
        else if (type.equals("power-plans") || type.equals("system-keys")) allowed = ",title,";
        else if (type.equals("ha")) allowed = ",title,items,entities,control,";
        else if (type.equals("mqtt")) allowed = ",title,keys,actions,control,";
        else if (type.equals("trackpad")) allowed = ",title,control,sensitivity,naturalScroll,scrollSpeed,scrollBar,scrollBarWidth,";
        else if (type.equals("analog")) allowed = ",seconds,numbers,zone,label,";
        else if (type.equals("worldclock")) allowed = ",zones,";
        else if (type.equals("breathe")) allowed = ",pattern,";
        else if (type.equals("hackernews")) allowed = ",";
        else if (type.equals("apps") || type.equals("pcswitch") || type.equals("rules")) allowed = ",title,";
        else if (type.equals("command")) allowed = ",title,command,commandUnix,interval,";
        else if (type.equals("chargecare")) allowed = ",";
        else if (type.equals("image")) allowed = ",url,fit,caption,minutes,";
        else if (type.equals("photos")) allowed = ",interval,fit,shuffle,";
        else if (type.equals("camera") || type.equals("dictate")) allowed = ",";
        else if (type.equals("llama-swap")) allowed = ",";
        else if (type.equals("lyrics")) allowed = ",title,lookup,offset,playerOffsets,plain,";
        else if (type.equals("spectrum")) allowed = ",title,bars,style,color,segments,peaks,falloff,";
        else if (type.equals("discord")) allowed = ",control,channels,notifications,";
        else if (type.equals("discord-bar")) allowed = ",control,autoHide,";
        else if (type.equals("steam")) allowed = ",offline,";
        else if (type.equals("steam-activity")) allowed = ",";
        else if (type.equals("steam-library")) allowed = ",title,favorites,onlyFavorites,limit,allowLaunch,confirm,";
        else if (type.equals("guba")) allowed = ",code,count,";
        else if (type.equals("hadash")) allowed = ",dashboard,";
        else if (type.equals("exchange")) allowed = ",base,symbols,";
        else if (type.equals("crypto")) allowed = ",coins,currency,";
        else if (type.equals("stocks")) allowed = ",colours,";
        else if (type.equals("feeds")) allowed = ",title,feed,category,showSource,showTime,lines,open,";
        else if (type.equals("quote")) allowed = ",quotes,minutes,";
        else if (type.equals("water-intake")) allowed = ",goalMl,reminderMinutes,";
        else if (type.equals("meeting-timer")) allowed = ",title,minutes,timerId,";
        else if (type.equals("wordclock") || type.equals("focushistory")) allowed = ",";
        else if (type.equals("countdown")) allowed = ",label,target,";
        else if (type.equals("battery")) allowed = ",";
        else if (type.equals("batteries")) allowed = ",title,phone,low,";
        else if (type.equals("sun") || type.equals("air") || type.equals("moon") || type.equals("weather") || type.equals("calendar")) allowed = ",";
        else if (type.equals("forecast")) allowed = ",mode,";
        else if (type.equals("gauge")) allowed = ",metric,";
        else if (type.equals("topprocs")) allowed = ",sort,";
        else if (type.equals("vikunja")) allowed = ",title,project,due,limit,control,";
        else if (type.equals("glucose")) allowed = ",title,units,low,high,hours,showExtras,";
        else if (type.equals("quotas") || type.equals("codexbar")) allowed = ",providers,rotate,pageSize,rotateInterval,"; // showOverview is not drawn yet
        else if (type.equals("quotaring")) allowed = ",provider,limit,";
        else if (type.equals("gpu")) allowed = ",adapter,";
        else if (type.equals("agenda")) allowed = ",title,days,calendars,location,";
        else if (type.equals("nextup")) allowed = ",title,calendars,";
        else if (type.equals("stack")) allowed = ",widgets,interval,showDots,";
        else if (type.equals("onair") || type.equals("meeting-status")) allowed = ",source,key,text,title,";
        else if (type.equals("media-remote") || type.equals("media-seek")) allowed = ",title,player,";
        else if (type.equals("progress")) allowed = ",";
        else if (type.equals("processes")) allowed = ",allowKill,";
        else if (type.equals("checklist")) allowed = ",items,daily,title,";
        else if (type.equals("counter")) allowed = ",label,step,daily,color,";
        else if (type.equals("stopwatch")) allowed = ",";
        else if (type.equals("pomodoro")) allowed = ",focus,break,longBreak,longEvery,";
        else if (type.equals("timer")) allowed = ",label,presets,color,";
        else if (type.equals("radio") || type.equals("pagebuttons")) allowed = ",title,ids,";
        else if (type.equals("obs")) allowed = ",control,title,scenes,";
        else if (type.equals("obs-recording") || type.equals("obs-scenes")) allowed = ",control,title,";
        else if (type.equals("audio-mixer") || type.equals("app-volume")) allowed = ",title,application,";
        else if (type.equals("device-volume") || type.equals("microphone")) allowed = ",title,device,";
        else if (type.equals("media") || type.equals("media-remote") || type.equals("meters") || type.equals("gpu") || type.equals("weather") || type.equals("forecast") || type.equals("calendar") || type.equals("agenda") || type.equals("nextup") || type.equals("topprocs") || type.equals("quotas") || type.equals("codexbar") || type.equals("quotaring") || type.equals("sessions") || type.equals("github") || type.equals("timer") || type.equals("volume") || type.equals("audio-inputs") || type.equals("audio-outputs")) allowed = ",";
        else return "";
        StringBuilder unsupported = new StringBuilder(); java.util.Iterator<String> keys = options.keys();
        while (keys.hasNext()) { String key = keys.next(); if (!options.isNull(key) && !allowed.contains("," + key + ",")) { if (unsupported.length() > 0) unsupported.append(", "); unsupported.append(key); } }
        String limitation = "";
        if (type.equals("html")) limitation = "HTML e JavaScript compatíveis com Android 2.3; páginas externas indisponíveis; dados parcialmente adaptados";
        else if (type.equals("trackpad")) limitation = "arrastar arquivos, gestos avançados e rolagem inercial";
        else if (type.equals("inbox")) limitation = "histórico só enquanto a ponte estiver aberta";
        else if (type.equals("chart")) { JSONArray metrics = options.optJSONArray("metrics"); int supported = 0; if (metrics != null) for (int i = 0; i < metrics.length(); i++) { String name = metrics.optString(i, ""); if (CHART_METRICS.contains("," + name + ",") && name.length() > 0) supported++; else { if (limitation.length() > 0) limitation += ", "; limitation += name; } } if (limitation.length() > 0) limitation = "métricas indisponíveis: " + limitation; if (supported > 5) limitation += (limitation.length() > 0 ? "; " : "") + "máximo de cinco métricas"; }
        else if (type.equals("media-remote") || type.equals("media-seek")) limitation = "sem seletor de player no tablet; configure no PC";
        else if ((type.equals("quotas") || type.equals("codexbar")) && options.optBoolean("showOverview")) limitation = "cartão de visão geral";
        else if (type.equals("sessions")) limitation = "painel de detalhes e conversa ao tocar";
        else if (type.equals("obs-recording") || type.equals("obs-scenes")) limitation = "controles avançados do OBS";
        else if (type.equals("shortcuts") || type.equals("button")) limitation = "pressão longa e estados";
        else if (type.equals("timer") || type.equals("pomodoro")) limitation = "alarme em outras páginas";
        if (limitation.length() > 0) { if (unsupported.length() > 0) unsupported.append(", "); unsupported.append(limitation); }
        if (unsupported.length() == 0) return "";
        return "Opções ainda não adaptadas neste widget: " + unsupported.toString();
    }

    private final class AnalogClock extends View {
        final JSONObject options; final Paint paint = new Paint(1);
        AnalogClock(JSONObject options) { super(activity); this.options = options; }
        /** Drawn in the original's 100 × 100 viewBox (widgets/time.js W.analog, style.css .analog), scaled to the cell. */
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas); float side = Math.min(getWidth(), getHeight()); if (side <= 0) return;
            canvas.save(); canvas.translate((getWidth() - side) / 2f, (getHeight() - side) / 2f); canvas.scale(side / 100f, side / 100f);
            int text = colors.get("text", 0xffeef2f6), ambient = colors.get("icon", accent);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStyle(Paint.Style.FILL); paint.setColor(0x09ffffff); canvas.drawCircle(50, 50, 48.5f, paint);
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(.8f); paint.setColor(colors.get("border", 0x14ffffff)); canvas.drawCircle(50, 50, 48.5f, paint);
            for (int i = 0; i < 60; i++) { boolean big = i % 5 == 0; double a = i * Math.PI / 30; float r1 = big ? 40 : 43.5f; paint.setStrokeWidth(big ? 1.6f : .6f); paint.setColor(big ? 0xb3ffffff : 0x40ffffff);
                canvas.drawLine(50 + r1 * (float)Math.sin(a), 50 - r1 * (float)Math.cos(a), 50 + 46.5f * (float)Math.sin(a), 50 - 46.5f * (float)Math.cos(a), paint); }
            if (options.optBoolean("numbers")) { paint.setStyle(Paint.Style.FILL); paint.setTextSize(8); paint.setFakeBoldText(true); paint.setTextAlign(Paint.Align.CENTER); paint.setColor(colors.get("mutedText", 0xff8a94a3));
                String[] n = { "12", "3", "6", "9" }; for (int i = 0; i < 4; i++) canvas.drawText(n[i], 50 + 33 * (float)Math.sin(i * Math.PI / 2), 50 - 33 * (float)Math.cos(i * Math.PI / 2) + 3.6f, paint); }
            String zone = options.optString("zone", ""); java.util.TimeZone timezone = zone.length() == 0 ? hostZone() : zoneFromHost(zone);
            if (timezone == null) { paint.setStyle(Paint.Style.FILL); paint.setTextSize(6); paint.setTextAlign(Paint.Align.CENTER); paint.setColor(colors.get("mutedText", 0xff8a94a3)); canvas.drawText("Fuso indisponível no PC", 50, 52, paint); canvas.restore(); postInvalidateDelayed(5000); return; }
            java.util.Calendar now = java.util.Calendar.getInstance(timezone); now.setTimeInMillis(nowMillis());
            float sec = now.get(java.util.Calendar.SECOND), minute = now.get(java.util.Calendar.MINUTE) + sec / 60f, hour = now.get(java.util.Calendar.HOUR) + minute / 60f;
            paint.setStyle(Paint.Style.STROKE);
            hand(canvas, hour * 30, 3, 23, 3.4f, text); hand(canvas, minute * 6, 5, 38, 2.2f, text);
            boolean seconds = options.optBoolean("seconds", true); if (seconds) hand(canvas, sec * 6, 10, 42, .9f, ambient);
            paint.setStyle(Paint.Style.FILL); paint.setColor(ambient); canvas.drawCircle(50, 50, 2.4f, paint);
            canvas.restore(); postInvalidateDelayed(seconds ? 1000 : 15000);
        }
        /** A hand from `tail` units behind the hub to `length` units ahead, at `degrees` clockwise from 12. */
        void hand(Canvas canvas, float degrees, float tail, float length, float width, int color) { double a = Math.toRadians(degrees); float sx = (float)Math.sin(a), cy = (float)Math.cos(a); paint.setColor(color); paint.setStrokeWidth(width); canvas.drawLine(50 - tail * sx, 50 + tail * cy, 50 + length * sx, 50 - length * cy, paint); }
    }

    /** The volume bar from the original's W.volume: a rounded track, filled white (grey when muted), dragged to set the level. Upright when taller than wide. */
    private final class VolumeBar extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG); private final android.graphics.RectF r = new android.graphics.RectF(); int level; boolean muted, vertical, dragging; long lastSent; Card owner;
        VolumeBar(Card card) { super(activity); owner = card; setClickable(true); }
        @Override protected void onDraw(Canvas canvas) {
            float rad = Math.min(getWidth(), getHeight()) / 2f; r.set(0, 0, getWidth(), getHeight()); paint.setColor(0x14ffffff); canvas.drawRoundRect(r, rad, rad, paint);
            if (level <= 0) return; float f = level / 100f;
            if (vertical) r.top = getHeight() - Math.max(2 * rad, getHeight() * f); else r.right = Math.max(2 * rad, getWidth() * f);
            paint.setColor(muted ? 0xff5b6472 : colors.get("text", 0xffeef2f6)); canvas.drawRoundRect(r, rad, rad, paint);
        }
        @Override public boolean onTouchEvent(android.view.MotionEvent e) {
            if (!isEnabled()) return false;
            int action = e.getAction();
            if (action == android.view.MotionEvent.ACTION_DOWN || action == android.view.MotionEvent.ACTION_MOVE) {
                dragging = true; getParent().requestDisallowInterceptTouchEvent(true); // the card's ScrollView must not steal the drag
                float f = vertical ? 1 - e.getY() / getHeight() : e.getX() / getWidth(); level = Math.round(Math.max(0, Math.min(1, f)) * 100); muted = false; invalidate(); owner.volumeShown(level, false);
                long now = android.os.SystemClock.elapsedRealtime(); if (now - lastSent > 150) { lastSent = now; activity.send("media-volume", "", "set", level, null); } // like the original's 80 ms debounce, kept light for USB
                return true;
            }
            if (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL) { activity.send("media-volume", "", "set", level, null); dragging = false; return true; }
            return true;
        }
    }

    private final class HistoryChart extends View {
        private final JSONArray metrics; private final Paint paint = new Paint(1); float radius;
        private final android.graphics.PathEffect[] patterns;
        HistoryChart(JSONArray m) { super(activity); metrics = m; float d = activity.getResources().getDisplayMetrics().density; patterns = new android.graphics.PathEffect[] { null, new android.graphics.DashPathEffect(new float[] {8*d, 4*d}, 0), new android.graphics.DashPathEffect(new float[] {2*d, 3*d}, 0), new android.graphics.DashPathEffect(new float[] {8*d, 3*d, 2*d, 3*d}, 0), new android.graphics.DashPathEffect(new float[] {2*d, 3*d, 2*d, 3*d, 8*d, 3*d}, 0) }; }
        ArrayList<Float> values(String metric) { return history(metric); }
        /** Same drawing as the original's chart() (main.js): faint grid, newest point on the right, shading first, then 1.6 dp lines. */
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas); int w = getWidth(), hh = getHeight(); if (w <= 0 || hh <= 0) return; float d = activity.getResources().getDisplayMetrics().density;
            if (radius > 0) { android.graphics.Path clip = new android.graphics.Path(); clip.addRoundRect(new android.graphics.RectF(0, -radius, w, hh), radius, radius, android.graphics.Path.Direction.CW); canvas.clipPath(clip); } // follow the card's rounded bottom corners
            paint.setPathEffect(null); paint.setShader(null); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(1); paint.setColor(0x0fffffff);
            for (int i = 1; i < 4; i++) { float y = Math.round(hh * i / 4f) + .5f; canvas.drawLine(0, y, w, y, paint); }
            float top = 4 * d, step = w / (float)(HIST - 1); int n = Math.min(5, metrics.length());
            android.graphics.Path[] lines = new android.graphics.Path[n];
            for (int k = 0; k < n; k++) {
                String metric = metrics.optString(k, "cpu"); ArrayList<Float> data = values(metric); if (data.size() < 2) continue; float max = metricMax(metric);
                android.graphics.Path line = new android.graphics.Path(); float x0 = w - (data.size() - 1) * step;
                for (int i = 0; i < data.size(); i++) { float v = data.get(i); if (Float.isNaN(v) || Float.isInfinite(v)) v = 0; float x = x0 + i * step, y = hh - Math.min(v, max) / max * (hh - top); if (i == 0) line.moveTo(x, y); else line.lineTo(x, y); }
                lines[k] = line;
                android.graphics.Path shade = new android.graphics.Path(line); shade.lineTo(w, hh); shade.lineTo(x0, hh); shade.close();
                int c = chartColor(k, metric) & 0x00ffffff; paint.setStyle(Paint.Style.FILL); paint.setShader(new android.graphics.LinearGradient(0, 0, 0, hh, c | 0x55000000, c, android.graphics.Shader.TileMode.CLAMP)); canvas.drawPath(shade, paint); paint.setShader(null);
            }
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(1.6f * d); paint.setStrokeJoin(Paint.Join.ROUND);
            for (int k = 0; k < n; k++) if (lines[k] != null) { paint.setColor(chartColor(k, metrics.optString(k, "cpu"))); canvas.drawPath(lines[k], paint); }
        }
    }
    /** Points kept per metric, like the original's HIST. */
    private static final int HIST = 90;
    private final ArrayList<Float> vram = new ArrayList<Float>(), ping = new ArrayList<Float>(), gputemp = new ArrayList<Float>(), cputemp = new ArrayList<Float>(), hotspot = new ArrayList<Float>(), gpupower = new ArrayList<Float>(), gpuclock = new ArrayList<Float>(), cpupower = new ArrayList<Float>();
    /** Metrics the tablet can chart, a subset of the original's METRICS (main.js). */
    static final String CHART_METRICS = ",cpu,gpu,ram,vram,net,down,up,ping,gputemp,cputemp,hotspot,gpupower,gpuclock,cpupower,";
    ArrayList<Float> history(String metric) {
        return metric.equals("gpu") ? gpu : metric.equals("ram") ? ram : metric.equals("vram") ? vram : metric.equals("net") || metric.equals("down") ? down : metric.equals("up") ? up : metric.equals("ping") ? ping : metric.equals("gputemp") ? gputemp
            : metric.equals("cputemp") ? cputemp : metric.equals("hotspot") ? hotspot : metric.equals("gpupower") ? gpupower : metric.equals("gpuclock") ? gpuclock : metric.equals("cpupower") ? cpupower : cpu;
    }
    private static float top(ArrayList<Float> values, float floor) { float t = floor; for (Float v : values) if (v != null && !v.isNaN()) t = Math.max(t, v); return t; }
    /** Chart top for a metric, as each METRICS[...].max() in the original. */
    float metricMax(String metric) {
        if (metric.equals("net") || metric.equals("down") || metric.equals("up")) return Math.max(top(down, 1), top(up, 1)) * 1.15f;
        if (metric.equals("ping")) return top(ping, 50) * 1.2f;
        if (metric.equals("hotspot")) return 110;
        if (metric.equals("gpuclock")) return top(gpuclock, 1000) * 1.1f;
        if (metric.equals("cpupower")) return top(cpupower, 50);
        if (metric.equals("gpupower")) { JSONObject pc = payload == null ? null : payload.optJSONObject("pc"), g = pc == null ? null : pc.optJSONObject("gpu"); return g != null && !g.isNull("power") ? Math.max((float)g.optDouble("powerLimit", 0), top(gpupower, 50)) : 100; }
        return 100;
    }
    private String chartLabel(String metric) { return metric.equals("cpu") ? "Processador" : metric.equals("gpu") ? "Gráficos" : metric.equals("ram") ? "Memória" : metric.equals("vram") ? "Memória de vídeo" : metric.equals("net") ? "Rede" : metric.equals("down") ? "Download" : metric.equals("up") ? "Upload" : metric.equals("ping") ? "Ping" : metric.equals("gputemp") ? "Temperatura da GPU"
        : metric.equals("cputemp") ? "Temperatura do CPU" : metric.equals("hotspot") ? "Hot spot da GPU" : metric.equals("gpupower") ? "Energia da GPU" : metric.equals("gpuclock") ? "Clock da GPU" : metric.equals("cpupower") ? "Energia do CPU" : metric; }
    private String chartShort(String metric) { return metric.equals("net") ? "REDE" : metric.equals("gputemp") ? "GPU TEMP" : metric.equals("cputemp") ? "CPU TEMP" : metric.equals("hotspot") ? "HOT SPOT" : metric.equals("gpupower") ? "GPU W" : metric.equals("gpuclock") ? "GPU MHz" : metric.equals("cpupower") ? "CPU W" : metric.toUpperCase(java.util.Locale.US); }
    /** Video memory share, like the original's gpuMem(): an integrated GPU counts its shared memory too. */
    private static double[] gpuMem(JSONObject g) {
        if (g == null) return null;
        if (g.optBoolean("integrated") && g.optDouble("sharedTotal", 0) > 0) return new double[] { g.optDouble("vramUsed", 0) + g.optDouble("sharedUsed", 0), g.optDouble("vramTotal", 0) + g.optDouble("sharedTotal", 0) };
        return g.optDouble("vramTotal", 0) > 0 ? new double[] { g.optDouble("vramUsed", 0), g.optDouble("vramTotal") } : null;
    }
    /** Value, unit and detail of one metric, as the original's metricText() and METRICS[...].sub(). */
    String[] metricParts(String metric, JSONObject data) {
        JSONObject pc = data.optJSONObject("pc"), g = pc == null ? null : pc.optJSONObject("gpu"), p = data.optJSONObject("ping"); String v = "—", u = "", sub = "";
        if (pc == null) return new String[] { v, u, sub };
        if (metric.equals("cpu")) { if (!pc.isNull("cpu")) v = String.valueOf(Math.round(pc.optDouble("cpu"))); u = "%"; sub = joinParts(pc.isNull("cpuTemp") ? null : Math.round(pc.optDouble("cpuTemp")) + "°C", pc.isNull("cpuPower") ? null : Math.round(pc.optDouble("cpuPower")) + " W"); if (sub.length() == 0) sub = shortCpuName(pc.optString("cpuName", "")); }
        else if (metric.equals("gpu")) { u = "%"; if (g == null) sub = "Sem dados da GPU"; else { if (!g.isNull("util")) v = String.valueOf(Math.round(g.optDouble("util"))); sub = joinParts(g.isNull("temp") ? null : Math.round(g.optDouble("temp")) + "°C", !g.isNull("power") ? Math.round(g.optDouble("power")) + " W" : null); } }
        else if (metric.equals("ram")) { u = "GB"; double used = pc.optDouble("ramUsedGb", Double.NaN), total = pc.optDouble("ramTotalGb", 0); if (!Double.isNaN(used)) v = String.format(java.util.Locale.US, "%.1f", used); if (total > 0 && !Double.isNaN(used)) sub = String.format(java.util.Locale.US, "%.1f / %d GB", used, Math.round(total)); }
        else if (metric.equals("vram")) { u = "%"; double[] m = gpuMem(g); if (m == null) sub = "Sem dados da GPU"; else { v = String.valueOf(Math.round(m[0] * 100 / m[1])); sub = String.format(java.util.Locale.US, "%.1f / %d GB", m[0], Math.round(m[1])); } }
        else if (metric.equals("net") || metric.equals("down") || metric.equals("up")) { String[] r = rate(pc.optDouble(metric.equals("up") ? "netUpBps" : "netDownBps", Double.NaN)); v = r[0]; u = r[1]; if (metric.equals("net")) { String[] up = rate(pc.optDouble("netUpBps", Double.NaN)); sub = "↑ " + up[0] + " " + up[1] + (p == null || p.isNull("ms") ? "" : " · " + Math.round(p.optDouble("ms")) + " ms"); } }
        else if (metric.equals("ping")) { u = "ms"; if (p != null && !p.isNull("ms")) v = String.valueOf(Math.round(p.optDouble("ms"))); if (p != null) sub = "média " + (p.isNull("avgMs") ? "—" : String.valueOf(Math.round(p.optDouble("avgMs")))) + " ms · perda " + p.optString("lossPct", "0") + "%"; }
        else if (metric.equals("gputemp")) { u = "°C"; if (g != null && !g.isNull("temp")) v = String.valueOf(Math.round(g.optDouble("temp"))); }
        else if (metric.equals("cputemp")) { u = "°C"; if (!pc.isNull("cpuTemp")) { v = String.valueOf(Math.round(pc.optDouble("cpuTemp"))); sub = shortCpuName(pc.optString("cpuName", "")); } else sub = "precisa do LibreHardwareMonitor"; }
        else if (metric.equals("hotspot")) { u = "°C"; if (g == null || g.isNull("hotSpot")) sub = "precisa do LibreHardwareMonitor"; else { v = String.valueOf(Math.round(g.optDouble("hotSpot"))); sub = joinParts(g.isNull("temp") ? null : "Borda " + Math.round(g.optDouble("temp")) + "°", g.isNull("memTemp") ? null : "Memória " + Math.round(g.optDouble("memTemp")) + "°"); } }
        else if (metric.equals("gpupower")) { boolean watts = g != null && !g.isNull("power"); u = watts ? "W" : "%"; if (g == null || (!watts && g.isNull("powerPct"))) sub = "Sem dados de energia"; else { v = String.valueOf(Math.round(watts ? g.optDouble("power") : g.optDouble("powerPct"))); sub = watts && g.optDouble("powerLimit", 0) > 0 ? "de " + Math.round(g.optDouble("powerLimit")) + " W de limite" : watts ? g.optString("name", "") : "do limite de energia"; } }
        else if (metric.equals("gpuclock")) { u = "MHz"; if (g == null || g.isNull("clock")) sub = "Sem dados de clock"; else { v = String.valueOf(Math.round(g.optDouble("clock"))); if (!g.isNull("memClock")) sub = "Memória " + Math.round(g.optDouble("memClock")) + " MHz"; } }
        else if (metric.equals("cpupower")) { u = "W"; if (!pc.isNull("cpuPower")) { v = String.valueOf(Math.round(pc.optDouble("cpuPower"))); sub = shortCpuName(pc.optString("cpuName", "")); } else sub = "precisa do LibreHardwareMonitor"; }
        return new String[] { v, u, sub };
    }
    private static String joinParts(String a, String b) { return a == null ? (b == null ? "" : b) : b == null ? a : a + " · " + b; }
    private static String shortCpuName(String name) { String[] words = name.replaceFirst("^(AMD|Intel\\(R\\))\\s*", "").split(" "); StringBuilder b = new StringBuilder(); for (int i = 0; i < Math.min(4, words.length); i++) b.append(i == 0 ? "" : " ").append(words[i]); return b.toString(); }

    private final class Card {
        final JSONObject widget, options;
        final String type, pageId;
        final boolean insideStack;
        final LinearLayout box, content;
        final TextView caption, body;
        Spark spark; TextView statSub;
        TextView glucoseValue, glucoseDetail, glucoseExtras; GlucoseChart glucoseChart;
        String contentKey = "";
        HistoryChart chart;
        JSONArray chartMetrics;
        TextView chartSub; LinearLayout chartMain, metersList;
        LegacyHtmlWidget html;
        long timerUntil;
        int timerSeconds;
        long stopwatchStart, stopwatchElapsed;
        boolean adjusting;
        JSONArray stackItems; int stackIndex; boolean stackPaused; long stackLast; Card stackChild; LinearLayout stackHost; TextView stackDots;
        TextView clockTime, clockDate, clockWeather;
        TextView mediaPlaceholder, mediaArtist, mediaVolumeValue; SeekBar mediaVolume; Button mediaMute; LinearLayout mediaControls; int mediaMuteIcon = -1; boolean mediaVolumeDragging;
        android.widget.ImageView mediaImage; SeekBar mediaSeek; TextView mediaTime, mediaTotal, mediaTitle; Button mediaPlay; int mediaPlayIcon = -1; String mediaArt = "", mediaTrack = "", mediaPlayer = "", draggingTrack = ""; boolean mediaDragging; long mediaDuration;
        Card(JSONObject w) { this(w, false); }
        Card(JSONObject w, boolean nested) {
            widget = w; insideStack = nested; type = w.optString("type"); pageId = selectedId; JSONObject o = w.optJSONObject("options"); options = o == null ? new JSONObject() : o;
            JSONObject page = pages.get(pageIndex); Object paddingValue = appearance(page, w, "padding"), radiusValue = appearance(page, w, "radius"), styleValue = appearance(page, w, "style"), borderValue = appearance(page, w, "border"), fontValue = appearance(page, w, "font"), scaleValue = appearance(page, w, "fontScale");
            int padding = paddingValue instanceof Number ? Math.max(0, Math.min(24, ((Number)paddingValue).intValue())) : 10;
            int radius = radiusValue instanceof Number ? Math.max(0, Math.min(32, ((Number)radiusValue).intValue())) : 12;
            String style = styleValue instanceof String ? (String)styleValue : "default";
            boolean border = borderValue instanceof Boolean ? (Boolean)borderValue : true; // presets already set border; default cards keep the 1 px line
            int fill = theme.equals("warm") ? 0xff302119 : theme.equals("graphite") ? 0xff292b30 : theme.equals("amoled") ? 0xff121212 : 0xff111316;
            fill = colors.get("surface", fill);
            if (style.equals("flat")) fill = mix(pageBackground(), colors.get("text", 0xffeef2f6), .06f); // color-mix(--bg 94%, --text)
            if (style.equals("borderless") || type.equals("clock") || type.equals("analog") || type.equals("wordclock")) fill = android.graphics.Color.TRANSPARENT; // the original clocks are bare (no card)
            if (type.equals("clock") || type.equals("analog") || type.equals("wordclock")) border = false;
            android.graphics.drawable.GradientDrawable surface = new android.graphics.drawable.GradientDrawable(); surface.setColor(fill); surface.setCornerRadius(activity.dp(radius)); if (border) surface.setStroke(activity.dp(1), colors.get("border", 0xff232528));
            if (style.equals("glass") && !type.equals("clock") && !type.equals("shortcuts") && !type.equals("processes") && !type.equals("quotas") && !type.equals("note")) {
                // Glass from appearance.css: diagonal white sheen over the page and a light rim; no blur or shadow on Android 2.3.
                surface = new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[] { 0x29ffffff, 0x0dffffff, 0x14ffffff }); surface.setCornerRadius(activity.dp(radius));
                if (!(borderValue instanceof Boolean) || (Boolean)borderValue) surface.setStroke(activity.dp(1), 0x42ffffff);
            }
            box = new LinearLayout(activity); box.setOrientation(VERTICAL); box.setPadding(activity.dp(padding), activity.dp(padding), activity.dp(padding), activity.dp(padding)); activity.background(box, surface);
            if (type.equals("stat")) { spark = new Spark(colors.get("title", metricColor(options.optString("metric", "cpu"))), activity.dp(radius), activity.getResources().getDisplayMetrics().density); activity.background(box, new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] { surface, spark })); box.setPadding(activity.dp(padding), activity.dp(padding), activity.dp(padding), activity.dp(padding)); } // a LayerDrawable background resets the padding
            String details = compatibility(type, options); if (insideStack && type.equals("note")) details = details.length() == 0 ? "Edição de nota dentro do Stack ainda não é suportada pelo agente" : details + "; edição de nota dentro do Stack indisponível"; final String warning = details;
            String captionText = options.optString("title", ""); if (captionText.length() == 0) captionText = options.optString("label", ""); if (captionText.length() == 0) captionText = label(type);
            caption = pageText(captionText, 12, colors.get("title", accent), true); caption.setMinHeight(activity.dp(24)); caption.setGravity(Gravity.CENTER_VERTICAL); box.addView(caption);
            String iconKind = type.equals("gpu") ? "gpu" : ""; // the original's clock, media and metric tiles have no title icon
            if (type.equals("stat") || type.equals("gauge")) caption.setTextColor(colors.get("title", metricColor(options.optString("metric", "cpu"))));
            if (iconKind.equals("clock") || iconKind.equals("media") || iconKind.equals("cpu") || iconKind.equals("gpu") || iconKind.equals("ram") || iconKind.equals("net")) { caption.setCompoundDrawablePadding(activity.dp(6)); caption.setCompoundDrawables(new PanelIcon(iconKind, colors.get("icon", accent), activity.dp(16)), null, null, null); }
            if (warning.length() > 0) {
                final String warningTitle = captionText;
                caption.setCompoundDrawablePadding(activity.dp(6));
                caption.setCompoundDrawables(caption.getCompoundDrawables()[0], null, new PanelIcon("warning", 0xffffbe68, activity.dp(20)), null);
                // Grow the touch target into the card padding without moving the title line.
                int reach = activity.dp(Math.min(12, padding)); caption.setMinHeight(activity.dp(24) + 2 * reach); LayoutParams tall = new LayoutParams(-1, -2); tall.topMargin = -reach; tall.bottomMargin = -reach; caption.setLayoutParams(tall);
                caption.setContentDescription(captionText + ". Aviso de compatibilidade. " + warning);
                caption.setOnClickListener(new OnClickListener() { public void onClick(View v) { new AlertDialog.Builder(activity).setTitle("Compatibilidade: " + warningTitle).setMessage(warning + "\n\nAjuste as opções no editor do PC quando disponível.").setPositiveButton("OK", null).show(); } });
            }
            ScrollView scroller = new ScrollView(activity); scroller.setFillViewport(true); scroller.setVerticalScrollBarEnabled(false); box.addView(scroller, new LayoutParams(-1, 0, 1));
            content = new LinearLayout(activity); content.setOrientation(VERTICAL); scroller.addView(content);
            body = pageText("Aguardando dados...", 15, 0xffedf5ff, false); content.addView(body);
            if (type.equals("html") && options.optString("url", "").trim().length() == 0) {
                if (options.optBoolean("transparent")) box.setBackgroundColor(android.graphics.Color.TRANSPARENT);
                box.removeView(scroller); html = new LegacyHtmlWidget(activity, options, new LegacyHtmlWidget.Actions() {
                    public void run(String id) { activity.queue(id); }
                    public void runValue(String id, double value) { try { JSONObject action = new JSONObject(); action.put("kind", "html-run"); action.put("id", id); action.put("value", value); activity.queue("action:" + action.toString()); } catch (org.json.JSONException ignored) { } }
                    public void go(String page) { selectId(page); }
                }); box.addView(html, new LayoutParams(-1, 0, 1));
            } else if (type.equals("html")) body.setText("Páginas externas exigem Android 7 ou superior.");
            float scale = scaleValue instanceof Number ? Math.max(50, Math.min(200, ((Number)scaleValue).intValue())) / 100f : 1f; caption.setTextSize(12 * scale); body.setTextSize(15 * scale);
            if (type.equals("stat")) { body.setTextSize(28 * scale); statSub = pageText(" ", 12, 0xff91a8be, false); statSub.setTextSize(12 * scale); statSub.setSingleLine(true); statSub.setEllipsize(android.text.TextUtils.TruncateAt.END); content.addView(statSub); }
            else if (type.equals("gauge")) { String metric = options.optString("metric", "cpu"); body.setTextSize((metric.equals("net") || metric.equals("down") || metric.equals("up") ? 15 : 20) * scale); } else if (type.equals("clock")) body.setTextSize(18 * scale);
            if (fontValue instanceof String) { String font = (String)fontValue; android.graphics.Typeface face = font.equals("mono") ? android.graphics.Typeface.MONOSPACE : font.equals("serif") ? android.graphics.Typeface.SERIF : font.equals("condensed") ? android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.NORMAL) : android.graphics.Typeface.SANS_SERIF; body.setTypeface(face); caption.setTypeface(face, android.graphics.Typeface.BOLD); }
            if (type.equals("chart")) {
                // After the original's W.chart: colored name and detail on top, the value(s), then the history filling the rest.
                JSONArray metrics = options.optJSONArray("metrics"); chartMetrics = new JSONArray();
                if (metrics != null) for (int i = 0; i < metrics.length() && chartMetrics.length() < 5; i++) { String metric = metrics.optString(i, ""); if (CHART_METRICS.contains("," + metric + ",") && metric.length() > 0) chartMetrics.put(metric); }
                if (chartMetrics.length() == 0) chartMetrics.put("cpu");
                content.removeView(body); boolean net = true; StringBuilder names = new StringBuilder();
                for (int i = 0; i < chartMetrics.length(); i++) { String m = chartMetrics.optString(i); net &= m.equals("down") || m.equals("up"); names.append(i == 0 ? "" : " · ").append(chartLabel(m)); }
                String first = chartMetrics.optString(0);
                chartSub = skyHeader(chartMetrics.length() == 1 ? chartLabel(first) : net ? "Rede" : names.toString(), chartColor(0, first));
                chartMain = new LinearLayout(activity); chartMain.setGravity(Gravity.CENTER_VERTICAL); LayoutParams mainSpace = new LayoutParams(-1, -2); mainSpace.topMargin = activity.dp(1); content.addView(chartMain, mainSpace);
                chart = new HistoryChart(chartMetrics); LayoutParams area = new LayoutParams(-1, 0, 1); area.topMargin = activity.dp(6); content.addView(chart, area);
                // The history reaches the card's sides and bottom like the original's canvas: only the text keeps the padding.
                int side = activity.dp(padding); box.setPadding(0, box.getPaddingTop(), 0, 0); caption.setPadding(side, 0, side, 0); chartMain.setPadding(side, 0, side, 0); ((View)chartSub.getParent()).setPadding(side, 0, side, 0);
                chart.radius = activity.dp(radius);
            }
            if (type.equals("meters")) {
                content.removeView(body); chartSub = skyHeader("Memória", colors.get("title", metricColor("ram")));
                metersList = new LinearLayout(activity); metersList.setOrientation(VERTICAL); LayoutParams listSpace = new LayoutParams(-1, 0, 1); listSpace.topMargin = activity.dp(8); content.addView(metersList, listSpace);
            }
            if (type.equals("glucose")) initGlucose(scale);
            if (type.equals("clock")) initClock(scale);
            if (type.equals("analog")) { content.removeView(body); if (caption.getContentDescription() == null) caption.setVisibility(GONE); content.addView(new AnalogClock(options), new LayoutParams(-1, 0, 1));
                String label = options.optString("label", "").trim(); if (label.length() > 0) { TextView l = pageText(label.toUpperCase(java.util.Locale.getDefault()), 13, 0xff91a8be, true); l.setGravity(Gravity.CENTER_HORIZONTAL); content.addView(l, new LayoutParams(-1, -2)); } }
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
        // ---- timer, pomodoro, stopwatch, counter, checklist, note and label, after the original's time widgets:
        //      a dial or a big light number, round icon buttons, state kept in SharedPreferences
        Ring dial; TextView bigText, phaseText, countText; LinearLayout btnRow; int timerTotal, pomoStep, pomoCount; LinearLayout swLaps; String swShown = "";
        Button circle(LinearLayout row, String icon, boolean main, int color, OnClickListener l) {
            Button b = activity.actionButton(""); activity.roundButton(b, main ? color : 0x14ffffff); circleIcon(b, icon, main);
            int size = activity.dp(circleSize(circleCount)); LayoutParams p = new LayoutParams(size, size); if (row.getChildCount() > 0) p.leftMargin = activity.dp(8); row.addView(b, p); b.setOnClickListener(l); return b;
        }
        void circleIcon(Button b, String icon, boolean main) { activity.configuredIcon(b, "lucide:" + icon, main ? 0xff06080b : colors.get("text", 0xffeef2f6)); if (b.getText().length() == 0) b.setText(icon.equals("play") ? ">" : icon.equals("pause") ? "||" : icon.equals("plus") ? "+" : icon.equals("minus") ? "-" : "·"); }
        void titleRow(String title, int color) { if (caption.getContentDescription() == null) { caption.setVisibility(GONE); content.addView(pageText(title.toUpperCase(java.util.Locale.getDefault()), 11, colors.get("title", color), true), new LayoutParams(-1, -2)); } }
        /** Width this card gets on the screen, from its grid columns: the card is not laid out yet when its buttons are made. */
        float cardDp() { android.util.DisplayMetrics m = activity.getResources().getDisplayMetrics(); return m.widthPixels / m.density * Math.max(1, widget.optInt("w", 4)) / 12f - 40; }
        int circleSize(int count) { return (int)Math.max(34, Math.min(46, (cardDp() - (count - 1) * 8) / count)); }
        int circleCount = 2;
        LinearLayout buttonRow() { LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER); LayoutParams p = new LayoutParams(-1, -2); p.topMargin = activity.dp(6); content.addView(row, p); return row; }
        String clock(long seconds) { return seconds >= 3600 ? String.format(java.util.Locale.US, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60) : String.format(java.util.Locale.US, "%d:%02d", seconds / 60, seconds % 60); }
        int accentOf(int fallback) { String c = options.optString("color", ""); try { return c.matches("#[0-9a-fA-F]{6}") ? android.graphics.Color.parseColor(c) : fallback; } catch (IllegalArgumentException e) { return fallback; } }
        void scaleBig(float fraction, int min, int max) { float h = box.getHeight() / activity.getResources().getDisplayMetrics().density; if (bigText != null && h > 0) bigText.setTextSize(Math.max(min, Math.min(max, h * fraction))); }
        // timer: presets until one is picked, then a dial with clear and pause
        void initTimer() {
            titleRow(options.optString("label", "").length() > 0 ? options.optString("label") : "Timer", 0xff38bdf8); dial = ringIn(content, accentOf(0xff38bdf8)); btnRow = buttonRow();
            android.content.SharedPreferences prefs = activity.getSharedPreferences("widgets", 0); String key = timerKey();
            timerSeconds = prefs.getInt(key + ":left", 0); timerUntil = prefs.getLong(key + ":end", 0); timerTotal = prefs.getInt(key + ":total", 0);
            if (timerUntil > android.os.SystemClock.elapsedRealtime() + 10800000L) { timerUntil = 0; timerSeconds = 0; timerTotal = 0; }
            timerButtons(); tickTimer();
        }
        void timerButtons() {
            btnRow.removeAllViews(); final int color = accentOf(0xff38bdf8);
            if (timerTotal == 0) {
                String raw = options.optString("presets", "1\n3\n5\n10\n15\n25"); int shown = 0, room = (int)Math.max(2, Math.min(6, cardDp() / 46));
                for (String part : raw.split("[\\n,;]+")) { final int minutes; try { minutes = Integer.parseInt(part.trim()); } catch (NumberFormatException e) { continue; } if (minutes <= 0 || minutes > 180 || shown++ >= room) continue;
                    Button chip = activity.actionButton(minutes + "m"); chip.setMinHeight(activity.dp(36)); chip.setMinWidth(activity.dp(38)); chip.setTextSize(13); chip.setSingleLine(true); chip.setPadding(activity.dp(4), 0, activity.dp(4), 0); LayoutParams p = new LayoutParams(-2, activity.dp(36)); p.leftMargin = p.rightMargin = activity.dp(2); btnRow.addView(chip, p);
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
                if (timerSeconds == 0) { timerUntil = 0; timerTotal = 0; saveTimer(); timerButtons(); Toast.makeText(activity, "Tempo esgotado" + (options.optString("label", "").length() > 0 ? ": " + options.optString("label") : ""), Toast.LENGTH_LONG).show(); } }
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
            phaseText = pageText("Foco", 12, 0xff91a8be, true); phaseText.setGravity(Gravity.CENTER); content.addView(phaseText, new LayoutParams(-1, -2));
            countText = pageText("", 11, 0xff91a8be, false); countText.setGravity(Gravity.CENTER); content.addView(countText, new LayoutParams(-1, -2)); btnRow = buttonRow();
            android.content.SharedPreferences prefs = activity.getSharedPreferences("widgets", 0); String key = timerKey(); ArrayList<int[]> plan = pomoPlan();
            String day = String.valueOf(dayStartOf(nowMillis())); pomoStep = prefs.getInt(key + ":step", 0); pomoCount = day.equals(prefs.getString(key + ":day", "")) ? prefs.getInt(key + ":count", 0) : 0; if (pomoStep >= plan.size()) pomoStep = 0;
            timerSeconds = prefs.getInt(key + ":left", plan.get(pomoStep)[1]); timerUntil = prefs.getLong(key + ":end", 0); if (timerUntil > android.os.SystemClock.elapsedRealtime() + 10800000L) { timerUntil = 0; timerSeconds = plan.get(pomoStep)[1]; }
            circleCount = 3; circle(btnRow, "rotate-ccw", false, 0, new OnClickListener() { public void onClick(View v) { pomoStep = 0; timerUntil = 0; timerSeconds = pomoPlan().get(0)[1]; savePomodoro(); tickPomodoro(); } });
            circle(btnRow, "play", true, 0xffef4444, new OnClickListener() { public void onClick(View v) { Button b = (Button)v;
                if (timerUntil > 0) { timerSeconds = (int)Math.max(0, (timerUntil - android.os.SystemClock.elapsedRealtime() + 999) / 1000); timerUntil = 0; } else if (timerSeconds > 0) timerUntil = android.os.SystemClock.elapsedRealtime() + timerSeconds * 1000L;
                savePomodoro(); tickPomodoro(); } });
            circle(btnRow, "skip-forward", false, 0, new OnClickListener() { public void onClick(View v) { pomoStep = (pomoStep + 1) % pomoPlan().size(); timerUntil = 0; timerSeconds = pomoPlan().get(pomoStep)[1]; savePomodoro(); tickPomodoro(); } });
            circleCount = 2; tickPomodoro();
        }
        void savePomodoro() { String key = timerKey(); activity.getSharedPreferences("widgets", 0).edit().putInt(key + ":step", pomoStep).putInt(key + ":left", timerSeconds).putLong(key + ":end", timerUntil).putInt(key + ":count", pomoCount).putString(key + ":day", String.valueOf(dayStartOf(nowMillis()))).commit(); }
        void tickPomodoro() {
            if (dial == null) return; ArrayList<int[]> plan = pomoPlan(); if (pomoStep >= plan.size()) pomoStep = 0;
            if (timerUntil > 0) { int left = (int)Math.max(0, (timerUntil - android.os.SystemClock.elapsedRealtime() + 999) / 1000);
                if (left == 0) { if (plan.get(pomoStep)[0] == 0) { pomoCount++; addFocusMinutes(plan.get(pomoStep)[1] / 60); } pomoStep = (pomoStep + 1) % plan.size(); timerSeconds = plan.get(pomoStep)[1]; timerUntil = android.os.SystemClock.elapsedRealtime() + timerSeconds * 1000L; savePomodoro();
                    Toast.makeText(activity, plan.get(pomoStep)[0] == 0 ? "Hora de focar" : "Hora da pausa", Toast.LENGTH_LONG).show(); } else timerSeconds = left; }
            int kind = plan.get(pomoStep)[0], total = plan.get(pomoStep)[1], color = kind == 0 ? 0xffef4444 : kind == 1 ? 0xff22c55e : 0xff38bdf8;
            dial.set(100f * timerSeconds / total, color, clock(timerSeconds), "", -1); phaseText.setText(kind == 0 ? "Foco" : kind == 1 ? "Pausa" : "Pausa longa"); phaseText.setTextColor(color);
            countText.setText(pomoCount == 0 ? "Nenhum pomodoro hoje" : pomoCount + (pomoCount == 1 ? " pomodoro hoje" : " pomodoros hoje"));
            if (btnRow.getChildCount() > 1) circleIcon((Button)btnRow.getChildAt(1), timerUntil > 0 ? "pause" : "play", true);
        }
        // stopwatch: big light time, flag or reset and play or pause, last laps below
        void initStopwatch() {
            titleRow("Cronômetro", 0xff22c55e); bigText = pageText("0:00.0", 40, 0xff91a8be, false); bigText.setTypeface(activity.light()); bigText.setGravity(Gravity.CENTER); bigText.setIncludeFontPadding(false); content.addView(bigText, new LayoutParams(-1, -2));
            android.content.SharedPreferences prefs = activity.getSharedPreferences("widgets", 0); stopwatchStart = prefs.getLong(timerKey() + ":start", 0); stopwatchElapsed = prefs.getLong(timerKey() + ":elapsed", 0); if (stopwatchStart > android.os.SystemClock.elapsedRealtime()) stopwatchStart = 0;
            btnRow = buttonRow();
            circle(btnRow, "rotate-ccw", false, 0, new OnClickListener() { public void onClick(View v) { android.content.SharedPreferences p = activity.getSharedPreferences("widgets", 0); String laps = p.getString(timerKey() + ":laps", "");
                if (stopwatchStart != 0) laps = (laps.length() == 0 ? "" : laps + ",") + (stopwatchElapsed + android.os.SystemClock.elapsedRealtime() - stopwatchStart); else { stopwatchElapsed = 0; laps = ""; }
                p.edit().putString(timerKey() + ":laps", laps).commit(); saveStopwatch(); tickStopwatch(); } });
            circle(btnRow, "play", true, 0xff22c55e, new OnClickListener() { public void onClick(View v) { if (stopwatchStart == 0) stopwatchStart = android.os.SystemClock.elapsedRealtime(); else { stopwatchElapsed += android.os.SystemClock.elapsedRealtime() - stopwatchStart; stopwatchStart = 0; } saveStopwatch(); tickStopwatch(); } });
            swLaps = new LinearLayout(activity); swLaps.setOrientation(VERTICAL); LayoutParams ls = new LayoutParams(-1, 0, 1); ls.topMargin = activity.dp(6); content.addView(swLaps, ls); tickStopwatch();
        }
        void tickStopwatch() {
            if (bigText == null) return; long ms = stopwatchElapsed + (stopwatchStart == 0 ? 0 : android.os.SystemClock.elapsedRealtime() - stopwatchStart), s = ms / 1000; boolean running = stopwatchStart != 0;
            bigText.setText(running ? clock(s) : clock(s) + "." + ms % 1000 / 100); bigText.setTextColor(running ? colors.get("text", 0xffeef2f6) : colors.get("mutedText", 0xff8a94a3)); scaleBig(.2f, 24, 56);
            if (btnRow.getChildCount() > 1) { circleIcon((Button)btnRow.getChildAt(0), running ? "flag" : "rotate-ccw", false); circleIcon((Button)btnRow.getChildAt(1), running ? "pause" : "play", true); } renderLaps();
        }
        void renderLaps() {
            if (swLaps == null) return; String laps = activity.getSharedPreferences("widgets", 0).getString(timerKey() + ":laps", ""); float d = activity.getResources().getDisplayMetrics().density; int room = Math.max(0, (int)(box.getHeight() / d - 190) / 20); String key = laps + room; if (key.equals(swShown)) return; swShown = key; swLaps.removeAllViews();
            String[] all = laps.length() == 0 ? new String[0] : laps.split(",");
            for (int i = all.length - 1; i >= Math.max(0, all.length - Math.min(6, room)); i--) { long ms; try { ms = Long.parseLong(all[i]); } catch (NumberFormatException e) { continue; } long s = ms / 1000;
                LinearLayout row = new LinearLayout(activity); row.setPadding(activity.dp(8), 0, activity.dp(8), 0); row.addView(pageText("#" + (i + 1), 12, 0xff91a8be, false), new LayoutParams(0, -2, 1)); row.addView(pageText(clock(s) + "." + ms % 1000 / 100, 12, 0xff91a8be, false)); swLaps.addView(row); }
        }
        // counter: label and a small reset, a big violet number, minus and plus
        void renderCounter(JSONObject data) {
            String clock = data.optString("clock", ""); int at = clock.lastIndexOf(' '); String today = at >= 0 ? clock.substring(at + 1) : "";
            final String key = "layout-counter:" + pageId + ":" + widget.optString("id") + ":" + (options.optBoolean("daily", true) ? today : "always");
            if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews(); final int color = accentOf(0xffa78bfa);
            final android.content.SharedPreferences prefs = activity.getSharedPreferences("widgets", 0); if (caption.getContentDescription() == null) caption.setVisibility(GONE);
            LinearLayout head = new LinearLayout(activity); head.setGravity(Gravity.CENTER_VERTICAL); content.addView(head, new LayoutParams(-1, -2));
            head.addView(pageText((options.optString("label", "").length() > 0 ? options.optString("label") : "Contador").toUpperCase(java.util.Locale.getDefault()), 11, colors.get("title", 0xff91a8be), true), new LayoutParams(0, -2, 1));
            final TextView number = pageText(String.valueOf(prefs.getInt(key, 0)), 40, color, false); number.setTypeface(activity.light()); number.setGravity(Gravity.CENTER); number.setIncludeFontPadding(false); bigText = number; scaleBig(.3f, 28, 64); content.addView(number, new LayoutParams(-1, 0, 1));
            TextView reset = pageText("Zerar", 11, 0xff91a8be, true); reset.setPadding(activity.dp(8), activity.dp(3), activity.dp(8), activity.dp(3)); activity.background(reset, activity.shape(0x12ffffff, 0)); reset.setClickable(true); head.addView(reset);
            reset.setOnClickListener(new OnClickListener() { public void onClick(View v) { prefs.edit().putInt(key, 0).commit(); number.setText("0"); } });
            LinearLayout row = buttonRow(); final int step = options.optInt("step", 1) == 0 ? 1 : options.optInt("step", 1);
            for (int i = 0; i < 2; i++) { final int direction = i == 0 ? -1 : 1; circle(row, i == 0 ? "minus" : "plus", i == 1, color, new OnClickListener() { public void onClick(View v) { int value = prefs.getInt(key, 0) + direction * step; prefs.edit().putInt(key, value).commit(); number.setText(String.valueOf(value)); } }); }
        }
        // checklist: green title with n / total, rows with a drawn box and a strike-through when done
        void renderChecklist(JSONObject data) {
            JSONArray items = options.optJSONArray("items"); String today = data.optString("clock", ""); int at = today.lastIndexOf(' '); if (at >= 0) today = today.substring(at + 1);
            final String prefix = "layout-check:" + pageId + ":" + widget.optString("id") + ":" + (options.optBoolean("daily", true) ? today : "always") + ":";
            final android.content.SharedPreferences prefs = activity.getSharedPreferences("widgets", 0); int doneCount = 0; StringBuilder state = new StringBuilder(); if (items != null) for (int i = 0; i < items.length(); i++) { boolean on = prefs.getBoolean(prefix + i, false); state.append(on ? '1' : '0'); if (on) doneCount++; }
            float d = activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 34) / 38);
            String key = (items == null ? "[]" : items.toString()) + prefix + state + fit; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView sub = skyHeader(options.optString("title", "").length() > 0 ? options.optString("title") : "Hoje", 0xff22c55e); boolean all = items != null && items.length() > 0 && doneCount == items.length();
            sub.setText(items == null ? "" : doneCount + " / " + items.length()); sub.setTextColor(all ? 0xff22c55e : 0xff5b6472);
            if (items == null || items.length() == 0) { content.addView(pageText("Configure tarefas no editor", 12, 0xff91a8be, false)); return; }
            for (int i = 0; i < Math.min(fit, items.length()); i++) { final int index = i; final String id = prefix + i; final boolean done = prefs.getBoolean(id, false);
                LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(activity.dp(8), 0, activity.dp(8), 0); activity.background(row, activity.shape(0x09ffffff, 0)); LayoutParams rs = new LayoutParams(-1, activity.dp(34)); rs.topMargin = activity.dp(4); content.addView(row, rs);
                android.widget.ImageView box2 = new android.widget.ImageView(activity); android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(); bg.setCornerRadius(activity.dp(5));
                if (done) { bg.setColor(0xff22c55e); bg.setStroke(activity.dp(2), 0xff22c55e); android.graphics.drawable.Drawable tick = activity.lucide("lucide:check", activity.dp(14), 0xff06080b); if (tick != null) box2.setImageDrawable(tick); } else { bg.setColor(0x00000000); bg.setStroke(activity.dp(2), 0xff5b6472); }
                activity.background(box2, bg); box2.setScaleType(android.widget.ImageView.ScaleType.CENTER); LayoutParams bs = new LayoutParams(activity.dp(20), activity.dp(20)); bs.rightMargin = activity.dp(9); row.addView(box2, bs);
                TextView text = pageText(items.optString(i), 14, done ? 0xff91a8be : 0xffedf5ff, false); text.setSingleLine(true); text.setEllipsize(android.text.TextUtils.TruncateAt.END); if (done) text.setPaintFlags(text.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG); row.addView(text, new LayoutParams(0, -2, 1));
                row.setClickable(true); row.setOnClickListener(new OnClickListener() { public void onClick(View v) { prefs.edit().putBoolean(id, !done).commit(); contentKey = ""; if (payload != null) refresh(payload); } });
            }
        }
        // note: warm gradient card in the note's colour, text sized by its length; label: plain text, large and vertically centred
        void styleNote() {
            int base = accentOf(0xfffbbf24), top = mix(0xff10131a, base, .30f), bottom = mix(0xff0b0d12, base, .14f);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[] { top, bottom }); g.setCornerRadius(activity.dp(14)); g.setStroke(activity.dp(1), base & 0x00ffffff | 0x66000000);
            int pl = box.getPaddingLeft(), pt = box.getPaddingTop(), pr = box.getPaddingRight(), pb = box.getPaddingBottom(); activity.background(box, g); box.setPadding(pl, pt, pr, pb);
            if (caption.getContentDescription() == null) caption.setVisibility(GONE); String text = options.optString("text", ""); body.setTextColor(mix(0xffffffff, base, .25f)); body.setTextSize(text.length() < 25 ? 22 : text.length() < 70 ? 17 : text.length() < 160 ? 14 : 12);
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
            content.removeAllViews(); LinearLayout nav = new ButtonRow(activity); content.addView(nav); Button prev = pageButton("‹"); prev.setContentDescription("Item anterior"); nav.addView(prev, new LayoutParams(0, -2, 1)); Button next = pageButton("›"); next.setContentDescription("Próximo item"); nav.addView(next, new LayoutParams(0, -2, 1)); final Button pause = pageButton("Pausar"); nav.addView(pause, new LayoutParams(0, -2, 2));
            prev.setOnClickListener(new OnClickListener() { public void onClick(View v) { rotateStack(-1); } }); next.setOnClickListener(new OnClickListener() { public void onClick(View v) { rotateStack(1); } }); pause.setOnClickListener(new OnClickListener() { public void onClick(View v) { stackPaused = !stackPaused; stackLast = android.os.SystemClock.elapsedRealtime(); pause.setText(stackPaused ? "Continuar" : "Pausar"); } });
            stackDots = pageText("", 11, accent, false); if (options.optBoolean("showDots", true)) content.addView(stackDots); stackHost = new LinearLayout(activity); stackHost.setOrientation(VERTICAL); content.addView(stackHost, new LayoutParams(-1, -2)); showStack();
        }
        void showStack() { stackLast = android.os.SystemClock.elapsedRealtime(); if (stackChild != null) stackChild.dispose(); stackHost.removeAllViews(); stackChild = null; if (stackItems.length() == 0) { stackHost.addView(pageText("Nenhum componente configurado", 12, 0xff91a8be, false)); return; }
            JSONObject item = stackItems.optJSONObject(stackIndex); try { JSONObject child = new JSONObject(item.toString()); child.put("id", widget.optString("id") + ":" + stackChildId()); stackChild = new Card(child, true); stackHost.addView(stackChild.box, new LayoutParams(-1, activity.dp(180))); stackDots.setText((stackIndex + 1) + " / " + stackItems.length()); updateStackState(); if (payload != null) stackChild.refresh(payload); } catch (org.json.JSONException ignored) { }
        }
        void rotateStack(int by) { if (stackItems.length() == 0) return; stackIndex = (stackIndex + by + stackItems.length()) % stackItems.length(); showStack(); }
        // ---- weather & sky widgets, after the original's W.weather, W.forecast, W.sun, W.air and W.moon
        TextView skySub, skyTemp, skyMeta, skyValue, skyNote, skyLeft, skyMid, skyRight, skyMoonText; LinearLayout skyRow; SunArc skyArc; MoonDisc skyMoon, skyMoonIcon; String skyKey = "";
        /** Title row like .w-title: colored label on the left, a dim note on the right; the plain caption hides unless it carries a warning. */
        TextView skyHeader(String title, int color) {
            LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL);
            if (caption.getContentDescription() == null) { caption.setVisibility(GONE); row.addView(pageText(title.toUpperCase(java.util.Locale.getDefault()), 11, colors.get("title", color), true), new LayoutParams(-2, -2)); }
            TextView sub = pageText("", 11, 0xff5b6472, false); sub.setGravity(Gravity.RIGHT); sub.setPadding(activity.dp(8), 0, 0, 0); sub.setSingleLine(true); sub.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(sub, new LayoutParams(0, -2, 1));
            content.addView(row, new LayoutParams(-1, -2)); return sub;
        }
        void initSky(float scale) {
            content.removeAllViews();
            if (type.equals("weather")) {
                if (caption.getContentDescription() == null) caption.setVisibility(GONE);
                content.setGravity(Gravity.CENTER_VERTICAL); LinearLayout wx = new LinearLayout(activity); wx.setGravity(Gravity.CENTER_VERTICAL); content.addView(wx, new LayoutParams(-1, -2));
                skyTemp = pageText("", 40, 0xffedf5ff, false); skyTemp.setTextSize(40 * scale); skyTemp.setTypeface(activity.light()); skyTemp.setCompoundDrawablePadding(activity.dp(10)); wx.addView(skyTemp);
                LinearLayout lines = new LinearLayout(activity); lines.setOrientation(VERTICAL); lines.setPadding(activity.dp(12), 0, 0, 0); wx.addView(lines, new LayoutParams(0, -2, 1));
                skyMeta = pageText("", 15, 0xffedf5ff, false); skyMeta.setTextSize(15 * scale); skyMeta.setSingleLine(true); skyMeta.setEllipsize(android.text.TextUtils.TruncateAt.END); lines.addView(skyMeta);
                skyNote = pageText("", 14, 0xff91a8be, false); skyNote.setTextSize(14 * scale); skyNote.setSingleLine(true); skyNote.setEllipsize(android.text.TextUtils.TruncateAt.END); lines.addView(skyNote);
            } else if (type.equals("forecast")) {
                skySub = skyHeader(options.optString("mode").equals("daily") ? "Próximos 7 dias" : "Próximas horas", 0xff8a94a3);
                skyRow = new LinearLayout(activity); skyRow.setGravity(Gravity.CENTER_VERTICAL); content.addView(skyRow, new LayoutParams(-1, 0, 1));
            } else if (type.equals("sun")) {
                skySub = skyHeader("Sol e lua", 0xfffbbf24);
                skyArc = new SunArc(activity, colors.get("title", 0xfffbbf24)); content.addView(skyArc, new LayoutParams(-1, 0, 1));
                LinearLayout row = new LinearLayout(activity); content.addView(row, new LayoutParams(-1, -2));
                skyLeft = pageText("", 13, 0xffedf5ff, true); skyMid = pageText("", 12, 0xff91a8be, false); skyMid.setGravity(Gravity.CENTER); skyMid.setSingleLine(true); skyMid.setEllipsize(android.text.TextUtils.TruncateAt.END); skyMid.setPadding(activity.dp(6), 0, activity.dp(6), 0); skyRight = pageText("", 13, 0xffedf5ff, true);
                row.addView(skyLeft); row.addView(skyMid, new LayoutParams(0, -2, 1)); row.addView(skyRight);
                skyMoonText = pageText("", 12, 0xff91a8be, false); skyMoonText.setGravity(Gravity.CENTER); skyMoonText.setCompoundDrawablePadding(activity.dp(5)); content.addView(skyMoonText, new LayoutParams(-1, -2));
                skyMoonIcon = new MoonDisc(colors.get("mutedText", 0xff8a94a3), 0, colors.get("mutedText", 0xff8a94a3), activity.dp(1)); skyMoonIcon.setBounds(0, 0, activity.dp(14), activity.dp(14));
            } else if (type.equals("air")) {
                skySub = skyHeader("Qualidade do ar", 0xff8a94a3); skyHeaderTitle = (TextView)((LinearLayout)skySub.getParent()).getChildAt(0);
                LinearLayout main = new LinearLayout(activity); main.setGravity(Gravity.CENTER_VERTICAL); content.addView(main, new LayoutParams(-1, 0, 1));
                skyValue = pageText("—", 52, 0xffedf5ff, false); skyValue.setTextSize(52 * scale); skyValue.setTypeface(activity.light()); skyValue.setIncludeFontPadding(false); main.addView(skyValue);
                skyNote = pageText("", 14, 0xff91a8be, false); skyNote.setPadding(activity.dp(12), 0, 0, 0); main.addView(skyNote, new LayoutParams(0, -2, 1));
                skyRow = new LinearLayout(activity); content.addView(skyRow, new LayoutParams(-1, -2));
            } else if (type.equals("calendar")) {
                skySub = skyHeader(" ", 0xff8a94a3); skyHeaderTitle = (TextView)((LinearLayout)skySub.getParent()).getChildAt(0);
                skyCalendar = new MonthGrid(activity, colors.get("text", 0xffeef2f6), colors.get("mutedText", 0xff8a94a3), colors.get("icon", accent)); LayoutParams gridSpace = new LayoutParams(-1, 0, 1); gridSpace.topMargin = activity.dp(4); content.addView(skyCalendar, gridSpace);
            } else if (type.equals("moon")) {
                skyHeader("Lua", 0xff8a94a3);
                LinearLayout main = new LinearLayout(activity); main.setGravity(Gravity.CENTER_VERTICAL); content.addView(main, new LayoutParams(-1, 0, 1));
                skyMoon = new MoonDisc(0xffece7d8, 0xff1a1d24, 0x1fffffff, activity.dp(1)); View disc = new View(activity); disc.setBackgroundDrawable(skyMoon); skyMoonView = disc; main.addView(disc, new LayoutParams(activity.dp(110), activity.dp(110)));
                LinearLayout text = new LinearLayout(activity); text.setOrientation(VERTICAL); text.setPadding(activity.dp(16), 0, 0, 0); main.addView(text, new LayoutParams(0, -2, 1));
                skyMeta = pageText("", 15, 0xffedf5ff, true); skyMeta.setTextSize(15 * scale); text.addView(skyMeta); skyNote = pageText("", 13, 0xff91a8be, false); text.addView(skyNote); skyMoonText = pageText("", 13, 0xff8a94a3, false); text.addView(skyMoonText);
            }
        }
        TextView skyHeaderTitle; View skyMoonView; MonthGrid skyCalendar;
        void renderCalendar(long now) {
            JSONObject layout = payload == null ? null : payload.optJSONObject("layout"), display = layout == null ? null : layout.optJSONObject("display");
            String start = display == null ? "" : display.optString("weekStart", ""); // same setting as the original: sunday, monday or auto (locale)
            int first = start.equals("sunday") ? java.util.Calendar.SUNDAY : start.equals("auto") ? java.util.Calendar.getInstance(java.util.Locale.getDefault()).getFirstDayOfWeek() : java.util.Calendar.MONDAY;
            java.util.Calendar c = java.util.Calendar.getInstance(hostZone()); c.setTimeInMillis(now);
            int week; if (first == java.util.Calendar.MONDAY) { c.setFirstDayOfWeek(java.util.Calendar.MONDAY); c.setMinimalDaysInFirstWeek(4); week = c.get(java.util.Calendar.WEEK_OF_YEAR); } // ISO week, like isoWeek()
            else { java.util.Calendar jan = (java.util.Calendar)c.clone(); jan.set(java.util.Calendar.DAY_OF_YEAR, 1); int leading = (jan.get(java.util.Calendar.DAY_OF_WEEK) - first + 7) % 7; week = 1 + (c.get(java.util.Calendar.DAY_OF_YEAR) - 1 + leading) / 7; }
            java.text.SimpleDateFormat month = new java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale.getDefault()); month.setTimeZone(hostZone());
            if (skyHeaderTitle != null) skyHeaderTitle.setText(month.format(new java.util.Date(now)).toUpperCase(java.util.Locale.getDefault()));
            skySub.setText((box.getWidth() > 0 && box.getWidth() < activity.dp(260) ? "Sem. " : "Semana ") + week); skyCalendar.show(now, first, hostZone()); // short label so narrow cards keep it whole
        }
        void renderSky(JSONObject data) {
            JSONObject wx = data.optJSONObject("weather"); long now = nowMillis();
            if (type.equals("weather")) { fillWeather(wx, skyTemp, skyMeta, activity.dp(44), true); CharSequence t = skyMeta.getText(); int cut = t.toString().indexOf('\n'); skyNote.setText(cut < 0 ? "" : t.subSequence(cut + 1, t.length())); if (cut >= 0) skyMeta.setText(t.subSequence(0, cut)); return; }
            if (type.equals("forecast")) { renderForecast(wx); return; }
            if (type.equals("calendar")) { renderCalendar(now); return; }
            if (type.equals("moon")) { int dp = Math.max(activity.dp(60), Math.min(box.getHeight() - box.getPaddingTop() - box.getPaddingBottom() - activity.dp(30), (int)((box.getWidth() - box.getPaddingLeft() - box.getPaddingRight()) * .42f))); if (dp > 0 && skyMoonView.getLayoutParams().width != dp) { skyMoonView.getLayoutParams().width = dp; skyMoonView.getLayoutParams().height = dp; skyMoonView.requestLayout(); }
                double age = MoonDisc.age(now); skyMoon.setAge(age); skyMeta.setText(MOON_NAMES[MoonDisc.phase(age)]); skyNote.setText(Math.round(MoonDisc.illumination(age) * 100) + "% iluminada");
                boolean waxing = age < MoonDisc.SYNODIC / 2; double days = ((waxing ? MoonDisc.SYNODIC / 2 : MoonDisc.SYNODIC) - age + MoonDisc.SYNODIC) % MoonDisc.SYNODIC; String which = waxing ? "Lua cheia" : "Lua nova";
                skyMoonText.setText(days < .5 ? which + " esta noite" : days < 1.5 ? which + " amanhã" : which + " em " + Math.round(days) + " dias"); return; }
            if (type.equals("sun")) { renderSun(data.optJSONObject("sun"), now); return; }
            if (type.equals("air")) { renderAir(data.optJSONObject("air")); }
        }
        void renderForecast(JSONObject wx) {
            boolean daily = options.optString("mode").equals("daily"); JSONArray items = wx == null ? null : wx.optJSONArray(daily ? "daily" : "hourly");
            skySub.setText(wx == null ? "" : wx.optString("city", ""));
            float density = activity.getResources().getDisplayMetrics().density;
            int width = (int)((box.getWidth() - box.getPaddingLeft() - box.getPaddingRight()) / density), height = (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / density); if (width <= 0) width = 400;
            // Same test as the original (taller than 0.9 × wide), measured on the editor preview's cell shape (about 68 × 56 px)
            // so the tablet's 4:3 screen picks the layout the live preview shows.
            boolean vertical = widget.optInt("h", 3) * 56 > .9f * widget.optInt("w", 12) * 68;
            int room = vertical ? height - 30 : width - 16, n = Math.max(3, Math.min(daily ? 7 : 12, room / (vertical ? 36 : 45))), step = n >= 10 ? 1 : daily ? 1 : 2;
            String key = n + ":" + vertical + ":" + (items == null ? "" : items.toString()); if (key.equals(skyKey)) return; skyKey = key; skyRow.removeAllViews();
            skyRow.setOrientation(vertical ? VERTICAL : HORIZONTAL);
            if (items == null || items.length() == 0) { skyRow.addView(pageText("Previsão indisponível", 14, 0xff91a8be, false)); return; }
            java.text.SimpleDateFormat weekday = new java.text.SimpleDateFormat("EEE", java.util.Locale.getDefault());
            for (int k = 0; k < n && k * step < items.length(); k++) { JSONObject it = items.optJSONObject(k * step); if (it == null) break;
                LinearLayout cell = new LinearLayout(activity); cell.setOrientation(vertical ? HORIZONTAL : VERTICAL); cell.setGravity(vertical ? Gravity.CENTER_VERTICAL : Gravity.CENTER_HORIZONTAL); skyRow.addView(cell, vertical ? new LayoutParams(-1, 0, 1) : new LayoutParams(0, -2, 1));
                String when = daily ? (k == 0 ? "Hoje" : weekday.format(parseDay(it.optString("date")))) : (k == 0 ? "Agora" : it.optString("time"));
                TextView label = pageText(when, vertical ? 11 : 12, 0xff91a8be, false); cell.addView(label, vertical ? new LayoutParams(activity.dp(32), -2) : new LayoutParams(-2, -2));
                android.widget.ImageView icon = new android.widget.ImageView(activity); icon.setImageDrawable(new PanelIcon(weatherIcon(it.optInt("code", 3), daily || it.optInt("day", 1) == 1), colors.get("text", 0xffeef2f6), activity.dp(vertical ? 18 : 24)));
                int iconSize = activity.dp(vertical ? 18 : 24); LayoutParams iconSpace = new LayoutParams(iconSize, iconSize); if (vertical) iconSpace.rightMargin = activity.dp(5); else { iconSpace.topMargin = activity.dp(8); iconSpace.bottomMargin = activity.dp(8); } cell.addView(icon, iconSpace);
                String high = Math.round(it.optDouble(daily ? "high" : "temp")) + "°", low = daily ? " " + Math.round(it.optDouble("low")) + "°" : "";
                android.text.SpannableString temp = new android.text.SpannableString(high + low);
                temp.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, high.length(), 0);
                if (daily) { temp.setSpan(new android.text.style.ForegroundColorSpan(colors.get("mutedText", 0xff8a94a3)), high.length(), temp.length(), 0); temp.setSpan(new android.text.style.RelativeSizeSpan(.8f), high.length(), temp.length(), 0); }
                TextView value = pageText("", vertical ? 13 : 14, 0xffedf5ff, false); value.setSingleLine(true); value.setText(temp); cell.addView(value, vertical ? new LayoutParams(0, -2, 1) : new LayoutParams(-2, -2));
                int rain = it.isNull("rain") ? 0 : it.optInt("rain"); TextView drop = activity.text(rain >= 20 ? rain + "%" : " ", vertical ? 10 : 11, 0xff7dd3fc, true); if (vertical) drop.setGravity(Gravity.RIGHT); cell.addView(drop, vertical ? new LayoutParams(activity.dp(30), -2) : new LayoutParams(-2, -2)); // the original shows rain from 20 %
                if (!vertical) for (int c = 0; c < cell.getChildCount(); c++) if (cell.getChildAt(c) instanceof TextView) ((TextView)cell.getChildAt(c)).setGravity(Gravity.CENTER_HORIZONTAL);
            }
        }
        java.util.Date parseDay(String date) { try { java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US); return f.parse(date); } catch (java.text.ParseException e) { return new java.util.Date(); } }
        void renderSun(JSONObject sun, long now) {
            long rise = -1, set = -1; java.text.SimpleDateFormat iso = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm", java.util.Locale.US); iso.setTimeZone(hostZone());
            if (sun != null) try { rise = iso.parse(sun.optString("sunrise")).getTime(); set = iso.parse(sun.optString("sunset")).getTime(); } catch (java.text.ParseException ignored) { }
            if (set <= rise) { skyArc.set(-1, false); skyLeft.setText(""); skyRight.setText(""); skySub.setText(""); skyMoonText.setText(""); skyMid.setText(sun == null ? "Carregando..." : "Dados solares indisponíveis"); return; }
            float f = Math.max(0, Math.min(1, (now - rise) / (float)(set - rise))); skyArc.set(f, now < rise || now > set);
            skyLeft.setText("↑ " + sun.optString("sunrise").substring(11, 16)); skyRight.setText(sun.optString("sunset").substring(11, 16) + " ↓");
            skyMid.setText(now < rise ? "Nasce em " + duration(rise - now) : now > set ? "Após o pôr do sol" : duration(set - now) + " de luz restante");
            long day = sun.isNull("daylight") ? (set - rise) : (long)(sun.optDouble("daylight") * 1000); skySub.setText("Dia " + duration(day) + (sun.isNull("uv") ? "" : " · UV " + Math.round(sun.optDouble("uv"))));
            double age = MoonDisc.age(now); skyMoonIcon.setAge(age); android.text.SpannableString moon = new android.text.SpannableString("\ufffc  " + MOON_NAMES[MoonDisc.phase(age)] + " · " + Math.round(MoonDisc.illumination(age) * 100) + "%"); moon.setSpan(new CenteredIconSpan(skyMoonIcon), 0, 1, 0); skyMoonText.setText(moon);
        }
        void renderAir(JSONObject air) {
            skySub.setText(air == null ? "" : air.optString("city", ""));
            double aqi = air == null || air.isNull("european_aqi") ? -1 : air.optDouble("european_aqi", -1);
            int color = 0xff8a94a3; String band = "";
            for (Object[] b : AQI_BANDS) if (aqi >= 0 && aqi <= (Integer)b[0]) { band = (String)b[1]; color = (Integer)b[2]; break; }
            if (skyHeaderTitle != null) skyHeaderTitle.setTextColor(colors.get("title", color));
            skyValue.setTextColor(aqi >= 0 ? color : colors.get("text", 0xffeef2f6)); skyValue.setText(aqi >= 0 ? String.valueOf(Math.round(aqi)) : "—"); skyNote.setText(aqi >= 0 ? band + " · Índice europeu" : air == null ? "Carregando..." : "Indisponível");
            String key = air == null ? "" : air.toString(); if (key.equals(skyKey)) return; skyKey = key; skyRow.removeAllViews();
            if (air != null) for (String[] p : new String[][] {{"pm2_5", "PM2.5"}, {"pm10", "PM10"}, {"ozone", "O₃"}, {"nitrogen_dioxide", "NO₂"}}) if (!air.isNull(p[0])) {
                TextView chip = pageText(p[1] + " " + Math.round(air.optDouble(p[0])), 11, 0xffedf5ff, false); chip.setSingleLine(true); chip.setPadding(activity.dp(6), activity.dp(3), activity.dp(6), activity.dp(3)); activity.background(chip, activity.shape(0x14ffffff, 0x1fffffff));
                LayoutParams space = new LayoutParams(-2, -2); space.rightMargin = activity.dp(4); skyRow.addView(chip, space); }
        }
        String duration(long ms) { long m = Math.max(0, ms / 60000); return m >= 60 ? m / 60 + " h " + m % 60 + " min" : m + " min"; }
        /** Big icon and temperature plus a two-line summary, shared by the clock and the weather widget. */
        void fillWeather(JSONObject wx, TextView temp, TextView meta, int iconSize, boolean boldFirstLine) {
            if (wx == null || wx.isNull("temperature")) { temp.setText(""); temp.setCompoundDrawables(null, null, null, null); temp.setTag(null); meta.setText("Clima indisponível"); return; }
            int code = wx.optInt("code", -1); String icon = weatherIcon(code, wx.isNull("isDay") || wx.optInt("isDay", 1) == 1);
            if (!icon.equals(temp.getTag())) { temp.setTag(icon); temp.setCompoundDrawables(new PanelIcon(icon, colors.get("text", 0xffeef2f6), iconSize), null, null, null); }
            temp.setText(Math.round(wx.optDouble("temperature")) + "°");
            String details = ""; if (!wx.isNull("high") && !wx.isNull("low")) details += "↑" + Math.round(wx.optDouble("high")) + "°  ↓" + Math.round(wx.optDouble("low")) + "°"; if (!wx.isNull("feelsLike")) details += (details.length() > 0 ? "  ·  " : "") + "Sensação " + Math.round(wx.optDouble("feelsLike")) + "°";
            String summary = weatherName(code) + " · " + wx.optString("city", "");
            android.text.SpannableString text = new android.text.SpannableString(summary + (details.length() > 0 ? "\n" + details : ""));
            if (boldFirstLine) text.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, summary.length(), 0);
            if (details.length() > 0) text.setSpan(new android.text.style.ForegroundColorSpan(colors.get("mutedText", 0xff8a94a3)), text.length() - details.length(), text.length(), 0);
            meta.setText(text);
        }
        // ---- world clocks, after the original's W.worldclock: one column per zone (rows when taller), name, time, "Hoje, +5h"
        void renderWorldClock(JSONObject data) {
            JSONArray listed = options.optJSONArray("zones"); ArrayList<String[]> zones = new ArrayList<String[]>();
            String[] defaults = { "Tallinn=Europe/Tallinn", "Istanbul=Europe/Istanbul", "London=Europe/London", "New York=America/New_York", "Tokyo=Asia/Tokyo" };
            int count = listed != null && listed.length() > 0 ? listed.length() : defaults.length;
            for (int i = 0; i < Math.min(12, count); i++) { String z = listed != null && listed.length() > 0 ? listed.optString(i, "") : defaults[i]; int eq = z.indexOf('=');
                zones.add(eq > 0 ? new String[] { z.substring(0, eq).trim(), z.substring(eq + 1).trim() } : new String[] { z.substring(z.lastIndexOf('/') + 1).replace('_', ' '), z.trim() }); }
            long now = nowMillis(); boolean vertical = box.getHeight() > box.getWidth() * 1.1f;
            String key = (now / 60000) + ":" + hostZone().getRawOffset() + ":" + vertical + ":" + box.getWidth() + (payload == null ? "" : String.valueOf(payload.optJSONObject("timezoneOffsets"))); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            if (caption.getContentDescription() == null) caption.setVisibility(GONE);
            LinearLayout row = new LinearLayout(activity); row.setOrientation(vertical ? VERTICAL : HORIZONTAL); content.addView(row, new LayoutParams(-1, 0, 1));
            java.util.TimeZone home = hostZone(); java.util.Calendar here = java.util.Calendar.getInstance(home); here.setTimeInMillis(now);
            float d = activity.getResources().getDisplayMetrics().density; int cell = (int)((vertical ? box.getHeight() / Math.max(1, zones.size()) : box.getWidth() / Math.max(1, zones.size())) / d);
            for (int i = 0; i < zones.size(); i++) {
                String[] z = zones.get(i); java.util.TimeZone zone = zoneFromHost(z[1]);
                LinearLayout col = new LinearLayout(activity); col.setOrientation(VERTICAL); col.setGravity(Gravity.CENTER);
                if (i > 0) { View line = new View(activity); line.setBackgroundColor(colors.get("border", 0x14ffffff)); row.addView(line, vertical ? new LayoutParams(-1, 1) : new LayoutParams(1, -1)); }
                row.addView(col, vertical ? new LayoutParams(-1, 0, 1) : new LayoutParams(0, -1, 1));
                TextView name = pageText(z[0].toUpperCase(java.util.Locale.getDefault()), 11, 0xff91a8be, true); name.setSingleLine(true); name.setEllipsize(android.text.TextUtils.TruncateAt.END); name.setGravity(Gravity.CENTER); col.addView(name);
                TextView time = pageText(zone == null ? "??" : "", Math.max(14, Math.min(40, (int)(Math.min(vertical ? box.getHeight() / Math.max(1, zones.size()) : box.getHeight(), vertical ? box.getWidth() : box.getWidth() / Math.max(1, zones.size())) / d * .3f))), 0xffedf5ff, false); time.setTypeface(activity.light()); time.setIncludeFontPadding(false); time.setGravity(Gravity.CENTER); time.setSingleLine(true); col.addView(time);
                TextView sub = pageText(zone == null ? "fuso desconhecido" : "", Math.max(8, Math.min(11, (vertical ? 99 : cell) / 7)), 0xff91a8be, false); sub.setGravity(Gravity.CENTER); sub.setSingleLine(true); col.addView(sub); // fit "Amanhã, +5h" in narrow columns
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
            Ring ring = new Ring(activity, color); LayoutParams rs = new LayoutParams(-1, 0, 1); parent.addView(ring, rs); return ring;
        }
        void renderGauge(JSONObject data) {
            String metric = options.optString("metric", "cpu"); String[] parts = metricParts(metric, data); JSONObject pc = data.optJSONObject("pc");
            double pct;
            if (metric.equals("ram")) pct = pc == null || pc.optDouble("ramTotalGb", 0) <= 0 ? 0 : pc.optDouble("ramUsedGb", 0) * 100 / pc.optDouble("ramTotalGb");
            else { double v = 0; try { v = Double.parseDouble(parts[0].replace(',', '.')); } catch (NumberFormatException e) { } if (metric.equals("net") || metric.equals("down") || metric.equals("up")) { JSONObject p2 = data.optJSONObject("pc"); double bps = p2 == null ? 0 : p2.optDouble(metric.equals("up") ? "netUpBps" : "netDownBps", 0) / 1024; pct = bps * 100 / metricMax(metric); } else pct = v * 100 / metricMax(metric); }
            int base = colors.get("title", metricColor(metric)); boolean hot = metric.equals("gputemp") || metric.equals("cputemp") || metric.equals("hotspot");
            int color = hot ? (pct > 85 ? 0xffef4444 : pct > 75 ? 0xfff59e0b : base) : pct >= 95 ? 0xffef4444 : pct >= 85 ? 0xfff59e0b : base;
            if (gaugeRing == null) { content.removeAllViews(); if (caption.getContentDescription() == null) caption.setVisibility(GONE); content.setGravity(Gravity.CENTER_HORIZONTAL);
                gaugeRing = ringIn(content, color); gaugeLabel = pageText(chartShort(metric), 11, base, true); gaugeLabel.setGravity(Gravity.CENTER); content.addView(gaugeLabel, new LayoutParams(-1, -2));
                gaugeSub = pageText("", 11, 0xff91a8be, false); gaugeSub.setGravity(Gravity.CENTER); gaugeSub.setSingleLine(true); gaugeSub.setEllipsize(android.text.TextUtils.TruncateAt.END); content.addView(gaugeSub, new LayoutParams(-1, -2)); }
            gaugeRing.set((float)pct, color, parts[0], parts[1], -1); gaugeSub.setText(parts[2]); gaugeSub.setVisibility(box.getHeight() / activity.getResources().getDisplayMetrics().density > 120 ? VISIBLE : GONE);
        }
        Ring gaugeRing; TextView gaugeLabel, gaugeSub;
        void renderBattery() {
            android.content.Intent b = activity.registerReceiver(null, new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)); // sticky: no receiver kept
            int level = b == null ? -1 : b.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) * 100 / Math.max(1, b.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100));
            boolean plugged = b != null && b.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0; float temp = b == null ? 0 : b.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
            if (gaugeRing == null) { content.removeAllViews(); if (caption.getContentDescription() == null) caption.setVisibility(GONE);
                gaugeRing = ringIn(content, 0xff84cc16); gaugeLabel = pageText("TABLET", 11, 0xff8a94a3, true); gaugeLabel.setGravity(Gravity.CENTER); content.addView(gaugeLabel, new LayoutParams(-1, -2));
                gaugeSub = pageText("", 11, 0xff91a8be, false); gaugeSub.setGravity(Gravity.CENTER); gaugeSub.setSingleLine(true); gaugeSub.setEllipsize(android.text.TextUtils.TruncateAt.END); content.addView(gaugeSub, new LayoutParams(-1, -2)); }
            int color = plugged ? 0xff22c55e : level <= 20 ? 0xffef4444 : level <= 40 ? 0xfff59e0b : 0xff84cc16;
            gaugeRing.set(Math.max(0, level), color, level < 0 ? "—" : String.valueOf(level), level < 0 ? "" : "%", -1); gaugeLabel.setTextColor(color);
            gaugeSub.setText((plugged ? "Carregando" : "Na bateria") + (temp > 0 ? " · " + Math.round(temp) + "°C" : "")); // Android 2.3 fonts have no ⚡ glyph
        }
        static final String QUOTA_COLORS = "antigravity=#38bdf8,claude=#d97757,codex=#e5e7eb,cursor=#67e8f9,grok=#f8fafc";
        int quotaColor(String id) { String base = id == null ? "" : id.split("@")[0]; for (String pair : QUOTA_COLORS.split(",")) if (pair.startsWith(base + "=")) return android.graphics.Color.parseColor(pair.substring(pair.indexOf('=') + 1)); return 0xff94a3b8; }
        String resetText(long at) {
            if (at <= 0) return ""; long now = nowMillis(); java.text.SimpleDateFormat hm = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()); hm.setTimeZone(hostZone());
            java.text.SimpleDateFormat day = new java.text.SimpleDateFormat("EEE HH:mm", java.util.Locale.getDefault()); day.setTimeZone(hostZone());
            return (dayStartOf(at) == dayStartOf(now) ? hm : day).format(new java.util.Date(at)) + " · em " + duration(Math.max(0, at - now));
        }
        long dayStartOf(long ms) { java.util.Calendar c = java.util.Calendar.getInstance(hostZone()); c.setTimeInMillis(ms); c.set(java.util.Calendar.HOUR_OF_DAY, 0); c.set(java.util.Calendar.MINUTE, 0); c.set(java.util.Calendar.SECOND, 0); c.set(java.util.Calendar.MILLISECOND, 0); return c.getTimeInMillis(); }
        /** The original's paceInfo(): share of the window gone, and a short verdict; null without a window. */
        Object[] pace(JSONObject l) {
            long resets = l.optLong("resetsAt", 0); double win = l.optDouble("windowSec", 0) * 1000, percent = l.optDouble("percent", 0); if (resets <= 0 || win <= 0) return null;
            double left = resets - nowMillis(), elapsed = Math.min(1, Math.max(0, 1 - left / win));
            if (percent >= 100) return new Object[] { elapsed, "over", "limite atingido" };
            if (elapsed < .04 || percent < 1) return new Object[] { elapsed, "calm", "sobra bastante" };
            double rate = percent / (elapsed * win), to100 = (100 - percent) / rate; if (to100 < left) return new Object[] { elapsed, "over", "acaba em " + duration((long)to100) };
            double diff = percent - elapsed * 100; return new Object[] { elapsed, diff > 10 ? "fast" : diff < -10 ? "calm" : "", diff > 10 ? "acima do ritmo" : diff < -10 ? "sobra bastante" : "no ritmo" };
        }
        int quotaOffset; long quotaRotated;
        void renderQuotas(JSONObject data) {
            JSONObject q = data.optJSONObject("quotas"); JSONArray all = q == null ? null : q.optJSONArray("providers"); ArrayList<JSONObject> list = new ArrayList<JSONObject>();
            String wanted = "," + options.optString("providers", "").replace(" ", "") + ",";
            JSONObject display = payload == null ? null : payload.optJSONObject("layout"); display = display == null ? null : display.optJSONObject("codexBar");
            JSONArray w = options.optJSONArray("providers"); if (w == null && display != null) w = display.optJSONArray("providers"); // like the original: no list means the shared one
            if (w != null) { StringBuilder b = new StringBuilder(","); for (int i = 0; i < w.length(); i++) b.append(w.optString(i)).append(","); wanted = b.toString(); }
            if (all != null) for (int i = 0; i < all.length(); i++) { JSONObject p = all.optJSONObject(i); if (p != null && (wanted.length() <= 2 || wanted.contains("," + p.optString("id") + ","))) list.add(p); }
            boolean rotate = options.has("rotate") ? options.optBoolean("rotate") : display == null || display.optBoolean("rotate", true);
            int pageSize = options.has("pageSize") ? Math.max(0, Math.min(6, options.optInt("pageSize", 2))) : display == null ? 2 : display.optInt("pageSize", 2);
            int interval = options.has("rotateInterval") ? Math.max(2, Math.min(300, options.optInt("rotateInterval", 8))) : display == null ? 8 : display.optInt("rotateInterval", 8);
            boolean paging = rotate && pageSize > 0 && list.size() > pageSize; long now = android.os.SystemClock.elapsedRealtime();
            if (paging && now - quotaRotated >= interval * 1000L) { if (quotaRotated > 0) quotaOffset = (quotaOffset + 1) % list.size(); quotaRotated = now; }
            if (quotaOffset >= Math.max(1, list.size())) quotaOffset = 0;
            ArrayList<JSONObject> visible = new ArrayList<JSONObject>(); if (paging) for (int i = 0; i < pageSize; i++) visible.add(list.get((quotaOffset + i) % list.size())); else visible.addAll(list);
            String key = visible.toString() + quotaOffset + (nowMillis() / 30000); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            if (caption.getContentDescription() == null) caption.setVisibility(GONE);
            if (q == null) { content.addView(pageText("As cotas chegam quando o PC estiver conectado.", 13, 0xff91a8be, false)); return; }
            if (list.isEmpty()) { content.addView(pageText(wanted.length() > 2 ? "Sem dados para os provedores escolhidos" : "Nenhum provedor de cota ativo", 13, 0xff91a8be, false)); return; }
            LinearLayout grid = new LinearLayout(activity); content.addView(grid, new LayoutParams(-1, 0, 1));
            for (JSONObject p : visible) {
                int color = quotaColor(p.optString("id")); JSONArray limits = p.optJSONArray("limits"); int n = limits == null ? 0 : limits.length();
                LinearLayout card = new LinearLayout(activity); card.setOrientation(VERTICAL); card.setPadding(activity.dp(14), activity.dp(10), activity.dp(14), activity.dp(10));
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[] { color & 0x00ffffff | 0x21000000, colors.get("surface", 0xff111316) }); bg.setCornerRadius(activity.dp(18)); bg.setStroke(activity.dp(1), colors.get("border", 0x14ffffff)); activity.background(card, bg);
                LayoutParams cs = new LayoutParams(0, -1, paging ? 1 : Math.max(1, n) + .3f); if (grid.getChildCount() > 0) cs.leftMargin = activity.dp(10); grid.addView(card, cs);
                LinearLayout head = new LinearLayout(activity); head.setGravity(Gravity.CENTER_VERTICAL); card.addView(head, new LayoutParams(-1, -2));
                head.addView(activity.text("●", 15, color, true)); TextView nm = pageText(p.optString("name"), 15, 0xffedf5ff, true); nm.setPadding(activity.dp(8), 0, activity.dp(8), 0); head.addView(nm);
                if (p.optString("plan", "").length() > 0 && !p.isNull("plan")) { TextView plan = activity.text(p.optString("plan"), 11, color, true); plan.setPadding(activity.dp(8), activity.dp(2), activity.dp(8), activity.dp(2)); activity.background(plan, activity.shape(color & 0x00ffffff | 0x26000000, 0)); head.addView(plan); }
                TextView upd = pageText(p.isNull("updatedAt") ? "" : "há " + duration(Math.max(0, System.currentTimeMillis() - p.optLong("updatedAt"))), 11, 0xff5b6472, false); upd.setGravity(Gravity.RIGHT); head.addView(upd, new LayoutParams(0, -2, 1));
                LinearLayout rings = new LinearLayout(activity); rings.setGravity(Gravity.CENTER); card.addView(rings, new LayoutParams(-1, 0, 1));
                for (int i = 0; i < n; i++) { JSONObject l = limits.optJSONObject(i); if (l == null) continue; Object[] pc = pace(l); double percent = l.optDouble("percent", 0);
                    int rc = percent >= 95 || "critical".equals(l.optString("severity")) ? 0xffef4444 : percent >= 80 || "warning".equals(l.optString("severity")) ? 0xfff59e0b : color;
                    LinearLayout col = new LinearLayout(activity); col.setOrientation(VERTICAL); col.setGravity(Gravity.CENTER_HORIZONTAL); rings.addView(col, new LayoutParams(0, -1, 1));
                    Ring ring = ringIn(col, rc); ring.set((float)percent, rc, String.valueOf(Math.round(percent)), "%", pc == null ? -1 : ((Double)pc[0]).floatValue());
                    TextView lab = pageText(l.optString("label"), 12, 0xffedf5ff, true); lab.setGravity(Gravity.CENTER); lab.setSingleLine(true); col.addView(lab, new LayoutParams(-1, -2));
                    if (p.optString("id").equals("codex")) { TextView left = activity.text(Math.max(0, Math.round(100 - percent)) + "% restante", 11, 0xff86efac, true); left.setGravity(Gravity.CENTER); col.addView(left, new LayoutParams(-1, -2)); }
                    String reset = l.optLong("resetsAt", 0) > 0 ? resetText(l.optLong("resetsAt")) : l.optString("resetDescription", ""); TextView rs = pageText(reset, 11, 0xff91a8be, false); rs.setGravity(Gravity.CENTER); rs.setSingleLine(true); rs.setEllipsize(android.text.TextUtils.TruncateAt.END); col.addView(rs, new LayoutParams(-1, -2));
                    if (pc != null) { String cls = (String)pc[1]; TextView pt = activity.text((String)pc[2], 11, cls.equals("over") ? 0xfffca5a5 : cls.equals("fast") ? 0xfffbbf24 : 0xff86efac, true); pt.setGravity(Gravity.CENTER); col.addView(pt, new LayoutParams(-1, -2)); } }
                if (n == 0) rings.addView(pageText("Sem dados", 12, 0xff91a8be, false));
                JSONObject cx = p.optJSONObject("codex");
                if (cx != null) { LinearLayout details = new LinearLayout(activity); details.setOrientation(VERTICAL); card.addView(details, new LayoutParams(-1, -2));
                    if (cx.optString("model", "").length() > 0 && !cx.isNull("model")) details.addView(detailRow("Última sessão local", cx.optString("model") + (cx.isNull("effort") ? "" : " · " + cx.optString("effort"))));
                    if (!cx.isNull("totalTokens")) details.addView(detailRow("Tokens da sessão", tokens(cx.optDouble("totalTokens"))));
                    if (!cx.isNull("lastInput") && cx.optDouble("contextWindow", 0) > 0) details.addView(detailRow("Contexto", tokens(cx.optDouble("lastInput")) + " / " + tokens(cx.optDouble("contextWindow")))); }
                String extra = p.isNull("extra") ? "" : p.optString("extra"), err = p.isNull("error") ? "" : p.optString("error");
                if (extra.length() > 0 || err.length() > 0) { LinearLayout foot = new LinearLayout(activity); LayoutParams fs = new LayoutParams(-1, -2); fs.topMargin = activity.dp(6); card.addView(foot, fs);
                    TextView ex = activity.text(extra, 11, extra.startsWith("Limit reached") ? 0xfffca5a5 : 0xff8a94a3, false); ex.setSingleLine(true); ex.setEllipsize(android.text.TextUtils.TruncateAt.END); foot.addView(ex, new LayoutParams(0, -2, 1));
                    if (err.length() > 0) { TextView er = activity.text(err, 11, 0xfffca5a5, false); er.setSingleLine(true); er.setEllipsize(android.text.TextUtils.TruncateAt.END); foot.addView(er, new LayoutParams(0, -2, 1)); } }
            }
            if (paging) { LinearLayout dots = new LinearLayout(activity); dots.setGravity(Gravity.CENTER); LayoutParams ds = new LayoutParams(-1, activity.dp(14)); ds.topMargin = activity.dp(4); content.addView(dots, ds);
                for (int i = 0; i < list.size(); i++) { final int at = i; View dot = new View(activity); android.graphics.drawable.GradientDrawable c = new android.graphics.drawable.GradientDrawable(); c.setShape(android.graphics.drawable.GradientDrawable.OVAL); c.setColor(i == quotaOffset ? 0xb3ffffff : 0x38ffffff); activity.background(dot, c);
                    LayoutParams s = new LayoutParams(activity.dp(7), activity.dp(7)); s.leftMargin = s.rightMargin = activity.dp(4); dots.addView(dot, s); }
                content.setClickable(true); final int size = list.size(); content.setOnClickListener(new OnClickListener() { public void onClick(View v) { quotaOffset = (quotaOffset + 1) % size; quotaRotated = android.os.SystemClock.elapsedRealtime(); contentKey = ""; refresh(payload); } }); }
        }
        View detailRow(String label, String value) { LinearLayout row = new LinearLayout(activity); TextView l = pageText(label, 11, 0xff91a8be, false); row.addView(l, new LayoutParams(0, -2, 1)); TextView v = pageText(value, 11, 0xffedf5ff, true); v.setSingleLine(true); row.addView(v); return row; }
        String tokens(double n) { return n >= 1e6 ? String.format(java.util.Locale.US, "%.1fM", n / 1e6) : n >= 1e3 ? String.format(java.util.Locale.US, "%.1fk", n / 1e3) : String.valueOf(Math.round(n)); }
        void renderQuotaRing(JSONObject data) {
            String prov = options.optString("provider", "claude"); int idx = options.optInt("limit", 0); int base = quotaColor(prov);
            JSONObject q = data.optJSONObject("quotas"); JSONArray all = q == null ? null : q.optJSONArray("providers"); JSONObject p = null;
            if (all != null) for (int i = 0; i < all.length(); i++) if (all.optJSONObject(i) != null && prov.equals(all.optJSONObject(i).optString("id"))) p = all.optJSONObject(i);
            JSONObject l = p == null || p.optJSONArray("limits") == null ? null : p.optJSONArray("limits").optJSONObject(idx);
            if (gaugeRing == null) { content.removeAllViews(); if (caption.getContentDescription() == null) caption.setVisibility(GONE);
                gaugeRing = ringIn(content, base); gaugeLabel = pageText("", 11, 0xffedf5ff, true); gaugeLabel.setGravity(Gravity.CENTER); gaugeLabel.setSingleLine(true); content.addView(gaugeLabel, new LayoutParams(-1, -2));
                gaugeSub = pageText("", 11, 0xff91a8be, false); gaugeSub.setGravity(Gravity.CENTER); gaugeSub.setSingleLine(true); content.addView(gaugeSub, new LayoutParams(-1, -2)); }
            String name = p == null ? prov : p.optString("name", prov);
            if (l == null) { gaugeRing.set(0, base, "—", "", -1); gaugeLabel.setText("● " + name); gaugeSub.setText(q == null ? "Aguardando..." : "Sem dados"); return; }
            Object[] pc = pace(l); double percent = l.optDouble("percent", 0); int color = percent >= 95 ? 0xffef4444 : percent >= 80 ? 0xfff59e0b : base;
            gaugeRing.set((float)percent, color, String.valueOf(Math.round(percent)), "%", pc == null ? -1 : ((Double)pc[0]).floatValue());
            gaugeLabel.setText("● " + name + " · " + l.optString("label")); gaugeSub.setText(l.optLong("resetsAt", 0) > 0 ? resetText(l.optLong("resetsAt")) : l.optString("resetDescription", ""));
            gaugeSub.setTextColor(pc != null && "over".equals(pc[1]) ? 0xfffca5a5 : colors.get("mutedText", 0xff8a94a3));
        }
        // ---- countdown and time progress
        void renderCountdown() {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})(?:[ T](\\d{1,2}):(\\d{2})(?::(\\d{2}))?)?$").matcher(options.optString("target", "").trim());
            long target = -1;
            if (m.matches()) { java.util.Calendar c = java.util.Calendar.getInstance(hostZone()); c.setLenient(false); try { c.clear(); c.set(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)) - 1, Integer.parseInt(m.group(3)), m.group(4) == null ? 0 : Integer.parseInt(m.group(4)), m.group(5) == null ? 0 : Integer.parseInt(m.group(5)), m.group(6) == null ? 0 : Integer.parseInt(m.group(6))); target = c.getTimeInMillis(); } catch (IllegalArgumentException e) { target = -1; } }
            if (cdValue == null) { content.removeAllViews(); if (caption.getContentDescription() == null) caption.setVisibility(GONE); content.setGravity(Gravity.CENTER);
                TextView label = pageText(options.optString("label", "").length() > 0 ? options.optString("label") : "Contagem regressiva", 12, 0xff91a8be, true); label.setGravity(Gravity.CENTER); content.addView(label, new LayoutParams(-1, -2));
                cdValue = pageText("—", 40, 0xffedf5ff, false); cdValue.setTypeface(activity.light()); cdValue.setGravity(Gravity.CENTER); cdValue.setSingleLine(true); content.addView(cdValue, new LayoutParams(-1, -2));
                cdSub = pageText("", 12, 0xff91a8be, false); cdSub.setGravity(Gravity.CENTER); content.addView(cdSub, new LayoutParams(-1, -2));
                if (target < 0) cdSub.setText("Use o formato AAAA-MM-DD ou AAAA-MM-DD HH:MM"); else { java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("EEE, d MMM yyyy, HH:mm", java.util.Locale.getDefault()); f.setTimeZone(hostZone()); cdSub.setText(f.format(new java.util.Date(target))); } }
            if (target < 0) return;
            long d = target - nowMillis(); boolean past = d < 0; d = Math.abs(d); long days = d / 86400000, hrs = d % 86400000 / 3600000, mins = d % 3600000 / 60000, secs = d % 60000 / 1000;
            cdValue.setText((past ? "+" : "") + (days > 0 ? days + "d " + hrs + "h" : hrs > 0 ? String.format(java.util.Locale.US, "%dh %02dm", hrs, mins) : String.format(java.util.Locale.US, "%d:%02d", mins, secs)));
            cdValue.setTextColor(past ? colors.get("mutedText", 0xff8a94a3) : colors.get("text", 0xffeef2f6));
            float dens = activity.getResources().getDisplayMetrics().density, hgt = box.getHeight() / dens, wid = (box.getWidth() - box.getPaddingLeft() - box.getPaddingRight()) / dens;
            cdValue.setTextSize(Math.max(16, Math.min(Math.min(56, hgt * .32f), wid / (cdValue.getText().length() * .5f + .5f)))); // fit the width too, like the original's cqw sizing
        }
        TextView cdValue, cdSub;
        void renderProgress() {
            JSONObject layout = payload == null ? null : payload.optJSONObject("layout"), display = layout == null ? null : layout.optJSONObject("display"); String start = display == null ? "" : display.optString("weekStart", "");
            int first = start.equals("sunday") ? java.util.Calendar.SUNDAY : start.equals("auto") ? java.util.Calendar.getInstance(java.util.Locale.getDefault()).getFirstDayOfWeek() : java.util.Calendar.MONDAY;
            long now = nowMillis(); String key = (now / 60000) + ":" + hostZone().getRawOffset() + ":" + first; if (key.equals(contentKey)) return; contentKey = key;
            java.util.Calendar c = java.util.Calendar.getInstance(hostZone()); c.setTimeInMillis(now); long day0 = dayStartOf(now);
            java.util.Calendar w = java.util.Calendar.getInstance(hostZone()); w.setTimeInMillis(day0); w.add(java.util.Calendar.DAY_OF_MONTH, -((w.get(java.util.Calendar.DAY_OF_WEEK) - first + 7) % 7)); long wk0 = w.getTimeInMillis(); w.add(java.util.Calendar.DAY_OF_MONTH, 7); long wk1 = w.getTimeInMillis();
            java.util.Calendar m0 = (java.util.Calendar)c.clone(); m0.setTimeInMillis(day0); m0.set(java.util.Calendar.DAY_OF_MONTH, 1); java.util.Calendar m1 = (java.util.Calendar)m0.clone(); m1.add(java.util.Calendar.MONTH, 1);
            java.util.Calendar y0 = (java.util.Calendar)m0.clone(); y0.set(java.util.Calendar.MONTH, 0); java.util.Calendar y1 = (java.util.Calendar)y0.clone(); y1.add(java.util.Calendar.YEAR, 1);
            java.util.Calendar d1 = java.util.Calendar.getInstance(hostZone()); d1.setTimeInMillis(day0); d1.add(java.util.Calendar.DAY_OF_MONTH, 1);
            double[] vals = { (now - day0) / (double)(d1.getTimeInMillis() - day0), (now - wk0) / (double)(wk1 - wk0), (now - m0.getTimeInMillis()) / (double)(m1.getTimeInMillis() - m0.getTimeInMillis()), (now - y0.getTimeInMillis()) / (double)(y1.getTimeInMillis() - y0.getTimeInMillis()) };
            content.removeAllViews(); skyHeader("Tempo", 0xff8a94a3); LinearLayout list = new LinearLayout(activity); list.setOrientation(VERTICAL); LayoutParams ls = new LayoutParams(-1, 0, 1); ls.topMargin = activity.dp(4); content.addView(list, ls);
            String[] names = { "Dia", "Semana", "Mês", "Ano" };
            for (int i = 0; i < 4; i++) list.addView(meter(names[i], String.format(java.util.Locale.US, i == 3 ? "%.1f%%" : "%.0f%%", vals[i] * 100), vals[i], colors.get("icon", accent)), meterSpace());
        }
        // ---- batteries of the PC's wireless devices, plus this tablet, like the original's W.batteries
        void renderBatteries(JSONObject data) {
            JSONArray devices = data.optJSONArray("batteries"); ArrayList<JSONObject> list = new ArrayList<JSONObject>(); if (devices != null) for (int i = 0; i < devices.length(); i++) if (devices.optJSONObject(i) != null) list.add(devices.optJSONObject(i));
            if (options.optBoolean("phone", true)) { android.content.Intent b = activity.registerReceiver(null, new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED));
                if (b != null) try { JSONObject me = new JSONObject(); me.put("name", "Este tablet"); me.put("level", b.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) * 100 / Math.max(1, b.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100))); me.put("kind", "phone"); me.put("charging", b.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0); if (me.optInt("level") >= 0) list.add(me); } catch (org.json.JSONException ignored) { } }
            String key = list.toString() + box.getHeight(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            skyHeader(options.optString("title", "").length() > 0 ? options.optString("title") : "Baterias", 0xff4ade80);
            if (list.isEmpty()) { content.addView(pageText(devices == null ? "Carregando..." : "Nenhum dispositivo sem fio informa bateria", 13, 0xff91a8be, false)); return; }
            int low = options.optInt("low", 20); if (low <= 0) low = 20; int barWidth = Math.max(activity.dp(40), (int)((box.getWidth() - box.getPaddingLeft() - box.getPaddingRight()) * .3f)); // grid column minmax(40px, 30%)
            for (JSONObject dv : list) {
                int level = dv.optInt("level"); int color = level <= low ? 0xffef4444 : level <= low * 2 ? 0xfff59e0b : 0xff22c55e; String kind = dv.optString("kind");
                LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL); content.addView(row, new LayoutParams(-1, 0, 1)); // rows spread like space-evenly
                String icon = kind.equals("phone") ? "lucide:smartphone" : kind.equals("mouse") ? "lucide:mouse" : kind.equals("keyboard") ? "lucide:keyboard" : kind.equals("headset") || kind.equals("headphones") ? "lucide:headphones" : kind.equals("controller") || kind.equals("gamepad") ? "lucide:gamepad-2" : "lucide:battery";
                android.graphics.drawable.Drawable glyph = activity.lucide(icon, activity.dp(18), colors.get("mutedText", 0xff8a94a3)); android.widget.ImageView iv = new android.widget.ImageView(activity); if (glyph != null) iv.setImageDrawable(glyph); LayoutParams is = new LayoutParams(activity.dp(24), activity.dp(20)); is.rightMargin = activity.dp(8); row.addView(iv, is);
                TextView name = pageText(dv.optString("name"), 14, level <= low ? 0xfffca5a5 : 0xffedf5ff, false); name.setSingleLine(true); name.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(name, new LayoutParams(0, -2, 1));
                LayoutParams bs = new LayoutParams(barWidth, activity.dp(6)); bs.leftMargin = activity.dp(8); bs.rightMargin = activity.dp(8); row.addView(new Bar(activity, Math.max(0, Math.min(1, level / 100f)), color), bs);
                TextView pct = pageText(level + "%", 14, 0xffedf5ff, true); pct.setGravity(Gravity.RIGHT); row.addView(pct, new LayoutParams(activity.dp(46), -2));
                if (dv.optBoolean("charging")) { android.graphics.drawable.Drawable zap = activity.lucide("lucide:zap", activity.dp(13), 0xff22c55e); if (zap != null) { android.text.SpannableString s = new android.text.SpannableString("\ufffc" + level + "%"); s.setSpan(new CenteredIconSpan(zap), 0, 1, 0); pct.setText(s); } }
            }
        }
        // ---- top processes, after the original's W.topprocs: a short list, one line each, sorted by CPU or memory
        void renderTopProcs(JSONObject data) {
            final boolean byMem = "mem".equals(options.optString("sort")); JSONArray groups = data.optJSONArray("processes"); JSONObject pc = data.optJSONObject("pc");
            float d = activity.getResources().getDisplayMetrics().density; int n = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 30) / 26);
            String key = (groups == null ? "" : groups.toString()) + n + procIcons.size() + (pc == null ? "" : pc.optString("cpu") + pc.optString("ramUsedGb")); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            String title = byMem ? "Mais memória" : "Mais CPU"; if (pc != null) title += byMem && pc.optDouble("ramTotalGb", 0) > 0 ? " (" + Math.round(pc.optDouble("ramUsedGb") * 100 / pc.optDouble("ramTotalGb")) + "% · " + Math.round(pc.optDouble("ramUsedGb")) + "/" + Math.round(pc.optDouble("ramTotalGb")) + " GB)" : !byMem && !pc.isNull("cpu") ? " (" + Math.round(pc.optDouble("cpu")) + "%)" : "";
            skyHeader(title, colors.get("title", 0xfff472b6));
            ArrayList<JSONObject> list = new ArrayList<JSONObject>(); if (groups != null) for (int i = 0; i < groups.length(); i++) if (groups.optJSONObject(i) != null) list.add(groups.optJSONObject(i));
            if (list.isEmpty()) { content.addView(pageText("Medindo...", 13, 0xff91a8be, false)); return; }
            sortProcesses(list, !byMem);
            for (int i = 0; i < Math.min(n, list.size()); i++) { final JSONObject p = list.get(i);
                LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rs = new LayoutParams(-1, activity.dp(24)); rs.topMargin = activity.dp(2); content.addView(row, rs);
                android.graphics.Bitmap bitmap = procIcon(p.optString("name")); android.widget.ImageView icon = new android.widget.ImageView(activity); if (bitmap != null) icon.setImageBitmap(bitmap); LayoutParams is = new LayoutParams(activity.dp(18), activity.dp(18)); is.rightMargin = activity.dp(8); row.addView(icon, is);
                TextView nm = pageText(p.optString("title", p.optString("name")) + (p.optInt("count", 1) > 1 ? " ×" + p.optInt("count") : ""), 13, 0xffedf5ff, false); nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(nm, new LayoutParams(0, -2, 1));
                row.addView(pageText(byMem ? memText(p.optDouble("memMb", 0)) : String.format(java.util.Locale.US, "%.1f%%", p.optDouble("cpu", 0)), 13, 0xffedf5ff, true));
                row.setClickable(true); row.setOnClickListener(new OnClickListener() { public void onClick(View v) { showProcessDetail(p); } }); }
        }
        // ---- Vikunja tasks, after the web W.vikunja: priority dot, title, then project, due date and progress; overdue in red
        long vkArmed = -1, vkArmedAt; final java.util.HashMap<Long, Long> vkDone = new java.util.HashMap<Long, Long>(); // id -> when it was sent
        static final String VK_PRIORITY = "0,0xff94a3b8,0xff60a5fa,0xfff59e0b,0xfff97316,0xffef4444";
        void renderVikunja(JSONObject data) {
            JSONObject vk = data.optJSONObject("vikunja"); JSONArray all = vk == null ? null : vk.optJSONArray("tasks"); long now = nowMillis();
            if (vkArmed >= 0 && android.os.SystemClock.elapsedRealtime() - vkArmedAt > 4000) vkArmed = -1; // like the web: a second tap within 4 s
            final boolean canDone = options.optBoolean("control") && vk != null && vk.optBoolean("canDone");
            String project = options.optString("project", "").trim().toLowerCase(java.util.Locale.getDefault()), due = options.optString("due", "all");
            long until = due.equals("overdue") ? now : due.equals("today") ? dayStartOf(now) + 86400000L : due.equals("week") ? now + 7 * 86400000L : Long.MAX_VALUE;
            float d = activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 30) / 40);
            int limit = Math.min(fit, Math.max(1, Math.min(100, options.optInt("limit", 20))));
            ArrayList<JSONObject> list = new ArrayList<JSONObject>();
            if (all != null) for (int i = 0; i < all.length() && list.size() < limit; i++) { JSONObject t = all.optJSONObject(i); if (t == null) continue;
                Long sent = vkDone.get(t.optLong("id")); if (sent != null && android.os.SystemClock.elapsedRealtime() - sent < 30000) continue; // shows again if it failed
                if (project.length() > 0 && !t.optString("project").toLowerCase(java.util.Locale.getDefault()).equals(project) && !String.valueOf(t.opt("projectId")).equals(project)) continue;
                if (until != Long.MAX_VALUE && (t.isNull("due") || t.optLong("due") >= until)) continue;
                list.add(t); }
            String key = list.toString() + canDone + vkArmed + now / 60000 + (vk == null ? "-" : vk.optString("error") + vk.optBoolean("configured")) + box.getHeight(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            String title = options.has("title") && !options.isNull("title") ? options.optString("title") : "Vikunja"; if (caption.getContentDescription() == null) caption.setVisibility(GONE); if (title.length() > 0) skyHeader(title, 0xff818cf8);
            if (vk == null || vk.length() == 0) { content.addView(pageText("Carregando...", 13, 0xff91a8be, false)); return; }
            if (list.isEmpty()) { String err = vk.isNull("error") ? "" : vk.optString("error"); content.addView(pageText(!vk.optBoolean("configured") ? "Configure o Vikunja em Configurações › Geral" : err.length() > 0 && vk.isNull("updated") ? err : "Nenhuma tarefa aberta", 13, 0xff91a8be, false)); return; }
            String[] dots = VK_PRIORITY.split(",");
            for (final JSONObject t : list) {
                final long id = t.optLong("id"); boolean late = !t.isNull("due") && t.optLong("due") < now; int priority = Math.max(0, Math.min(5, t.optInt("priority")));
                LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(activity.dp(6), 0, activity.dp(6), 0); LayoutParams rs = new LayoutParams(-1, activity.dp(38)); rs.topMargin = activity.dp(2); content.addView(row, rs);
                if (id == vkArmed) activity.background(row, activity.shape(0x296366f1, 0));
                View dot = new View(activity); if (priority > 0) { android.graphics.drawable.GradientDrawable c = new android.graphics.drawable.GradientDrawable(); c.setShape(android.graphics.drawable.GradientDrawable.OVAL); c.setColor((int)Long.parseLong(dots[priority].substring(2), 16)); activity.background(dot, c); }
                LayoutParams ds = new LayoutParams(activity.dp(8), activity.dp(8)); ds.rightMargin = activity.dp(8); row.addView(dot, ds);
                LinearLayout text = new LinearLayout(activity); text.setOrientation(VERTICAL); row.addView(text, new LayoutParams(0, -2, 1));
                TextView name = pageText(t.optString("title"), 14, 0xffedf5ff, false); name.setSingleLine(true); name.setEllipsize(android.text.TextUtils.TruncateAt.END); text.addView(name);
                String meta = id == vkArmed ? "Toque de novo para marcar como feita" : vkMeta(t, now);
                if (meta.length() > 0) { TextView m = pageText(meta, 11, late && id != vkArmed ? 0xfff87171 : 0xff91a8be, false); m.setSingleLine(true); m.setEllipsize(android.text.TextUtils.TruncateAt.END); text.addView(m); }
                row.setClickable(true); row.setOnClickListener(new OnClickListener() { public void onClick(View v) {
                    if (!canDone) { Toast.makeText(activity, "Marcar tarefas está desativado: ative \"Marcar tarefas como feitas pelo telefone\" no widget", Toast.LENGTH_LONG).show(); return; }
                    if (vkArmed != id) { vkArmed = id; vkArmedAt = android.os.SystemClock.elapsedRealtime(); }
                    else { vkArmed = -1; vkDone.put(id, android.os.SystemClock.elapsedRealtime()); activity.send("vikunja", String.valueOf(id), "done", null, null); } // hidden here at once; the bridge's next list agrees
                    contentKey = ""; if (payload != null) refresh(payload); } });
            }
        }
        String vkMeta(JSONObject t, long now) {
            StringBuilder b = new StringBuilder();
            for (String part : new String[] { t.optString("project", ""), t.isNull("due") ? "" : relDue(t.optLong("due"), now), t.optDouble("percentDone", 0) > 0 ? Math.round(t.optDouble("percentDone") * 100) + "%" : "" })
                if (part.length() > 0) b.append(b.length() > 0 ? " · " : "").append(part);
            return b.toString();
        }
        String relDue(long due, long now) {
            long ms = Math.abs(due - now); if (ms < 60000) return "agora";
            String dur = ms < 3600000 ? ms / 60000 + " min" : ms < 86400000 ? ms / 3600000 + " h" : ms / 86400000 + " d";
            return due > now ? "em " + dur : "há " + dur;
        }
        // ---- AI sessions, after the original's W.sessions (list part): status dot, tool badge, title and folder, how long
        void renderSessions(JSONObject data) {
            JSONObject work = data.optJSONObject("work"); JSONArray all = work == null ? null : work.optJSONArray("sessions"); long now = nowMillis();
            float d = activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 34) / 42);
            ArrayList<JSONObject> list = new ArrayList<JSONObject>(); if (all != null) for (int i = 0; i < all.length(); i++) if (all.optJSONObject(i) != null) list.add(all.optJSONObject(i));
            java.util.Collections.sort(list, new java.util.Comparator<JSONObject>() { public int compare(JSONObject a, JSONObject b) { int x = sessionOrder(a.optString("status")), y = sessionOrder(b.optString("status")); return x != y ? x - y : Long.signum(b.optLong("since") - a.optLong("since")); } });
            String key = list.toString() + fit + now / 20000; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            int busy = 0, waiting = 0, idle = 0, done = 0; for (JSONObject s : list) { String st = s.optString("status"); if (st.equals("busy") || st.equals("shell")) busy++; else if (st.equals("waiting")) waiting++; else if (st.equals("idle")) idle++; else done++; }
            TextView sum = skyHeader("Sessões", 0xffd97757);
                sum.setText(work == null ? "" : list.isEmpty() ? "nenhuma sessão aberta" : dots(busy > 0 ? busy + " em andamento" : "", waiting > 0 ? waiting + " esperando" : "", idle > 0 ? idle + " ociosa" + (idle > 1 ? "s" : "") : "", done > 0 ? done + " concluída" + (done > 1 ? "s" : "") : ""));
            if (work == null) { content.addView(pageText("Aguardando dados...", 13, 0xff91a8be, false)); return; }
            if (list.isEmpty()) { content.addView(pageText("Nenhuma sessão de IA aberta", 13, 0xff91a8be, false)); return; }
            for (int i = 0; i < Math.min(fit, list.size()); i++) { JSONObject s = list.get(i); String st = s.optString("status"); boolean wait = st.equals("waiting");
                LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(activity.dp(10), 0, activity.dp(10), 0); LayoutParams rs = new LayoutParams(-1, activity.dp(40)); rs.topMargin = activity.dp(4); content.addView(row, rs);
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(); bg.setCornerRadius(activity.dp(10)); bg.setColor(wait ? 0x1aef4444 : 0x09ffffff); bg.setStroke(activity.dp(1), wait ? 0x73ef4444 : 0x00000000); activity.background(row, bg);
                // no View.setAlpha on API 10: idle rows get dimmer colours instead
                View dot = new View(activity); android.graphics.drawable.GradientDrawable c = new android.graphics.drawable.GradientDrawable(); c.setShape(android.graphics.drawable.GradientDrawable.OVAL); c.setColor(sessionColor(st)); activity.background(dot, c); LayoutParams ds = new LayoutParams(activity.dp(8), activity.dp(8)); ds.rightMargin = activity.dp(8); row.addView(dot, ds);
                String tool = s.optString("tool"); TextView badge = activity.text(tool.length() > 0 ? tool.substring(0, 1).toUpperCase(java.util.Locale.US) : "?", 11, quotaColor(tool), true); badge.setGravity(Gravity.CENTER); row.addView(badge, new LayoutParams(activity.dp(16), -2));
                LinearLayout text = new LinearLayout(activity); text.setOrientation(VERTICAL); text.setPadding(activity.dp(6), 0, 0, 0); row.addView(text, new LayoutParams(0, -2, 1));
                String title = s.isNull("title") || s.optString("title").length() == 0 ? s.optString("project", s.optString("name")) : s.optString("title"); String folder = s.isNull("title") || s.optString("title").length() == 0 ? "" : s.optString("project");
                TextView nm = pageText(title, 13, st.equals("idle") ? 0xff9fb0c2 : 0xffedf5ff, true); nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.END); text.addView(nm);
                String detail = dots(s.isNull("model") ? "" : s.optString("model"), s.isNull("effort") ? "" : s.optString("effort")); if (detail.length() == 0) detail = sessionText(st);
                TextView meta = pageText(dots(folder, detail), 10, 0xff91a8be, false); meta.setSingleLine(true); meta.setEllipsize(android.text.TextUtils.TruncateAt.END); text.addView(meta);
                TextView age = pageText(shortAge(now - s.optLong("since")), 11, wait ? 0xfffca5a5 : st.equals("busy") ? 0xfffcd34d : 0xff91a8be, false); age.setPadding(activity.dp(8), 0, 0, 0); row.addView(age);
            }
        }
        int sessionOrder(String s) { return s.equals("waiting") ? 0 : s.equals("busy") ? 1 : s.equals("shell") ? 2 : s.equals("idle") ? 3 : 4; }
        int sessionColor(String s) { return s.equals("busy") ? 0xfff59e0b : s.equals("shell") ? 0xff60a5fa : s.equals("waiting") ? 0xffef4444 : s.equals("completed") || s.equals("stopped") ? 0xff22c55e : s.equals("failed") ? 0xffef4444 : 0xff6b7280; }
        String sessionText(String s) { return s.equals("busy") ? "trabalhando" : s.equals("waiting") ? "esperando" : s.equals("shell") ? "shell" : s.equals("completed") ? "concluída" : s.equals("failed") ? "falhou" : s.equals("stopped") ? "parada" : s.equals("idle") ? "ociosa" : "desconhecido"; }
        String shortAge(long ms) { long s = Math.max(0, ms / 1000); return s < 60 ? "agora" : s < 3600 ? s / 60 + " min" : s < 86400 ? s / 3600 + " h" : s / 86400 + " d"; }
        // ---- GitHub, after the original's W.github: review requests and my pull requests with CI dot, repo, title and review state
        void renderGithub(JSONObject data) {
            JSONObject work = data.optJSONObject("work"), g = work == null ? null : work.optJSONObject("github");
            float d = activity.getResources().getDisplayMetrics().density; int rows = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 92) / 25);
            String key = (g == null ? "-" : g.toString()) + rows; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView sub = skyHeader("GitHub", 0xffc9d1d9);
            if (g == null || g.isNull("notifications")) { content.addView(pageText("GitHub indisponível", 13, 0xff91a8be, false)); return; }
            int n = g.optInt("notifications"); sub.setText((g.isNull("user") ? "" : "@" + g.optString("user") + "   ") + "sino " + (n >= 50 ? "50+" : String.valueOf(n)));
            JSONArray rev = g.optJSONArray("reviewRequests"), mine = g.optJSONArray("myPrs"); int nRev = rev == null ? 0 : rev.length(), nMine = mine == null ? 0 : mine.length();
            int showRev = Math.min(Math.max(nRev, 1), Math.max(1, rows / 2));
            githubSection("Revisões pedidas", g.optInt("reviews", nRev), rev, showRev, false, "Nenhuma revisão pedida");
            githubSection("Meus pull requests", g.optInt("pullRequests", nMine), mine, Math.max(1, rows - showRev), true, "Nenhum pull request aberto");
            if (!g.isNull("error") && g.optString("error").length() > 0) { TextView e = pageText("GitHub: " + g.optString("error"), 11, 0xfffca5a5, false); content.addView(e); }
        }
        void githubSection(String title, int count, JSONArray prs, int max, boolean mine, String empty) {
            LinearLayout head = new LinearLayout(activity); LayoutParams hs = new LayoutParams(-1, -2); hs.topMargin = activity.dp(6); content.addView(head, hs);
            head.addView(pageText(title.toUpperCase(java.util.Locale.getDefault()), 10, 0xff91a8be, true), new LayoutParams(0, -2, 1)); head.addView(pageText(String.valueOf(count), 11, 0xffedf5ff, true));
            if (prs == null || prs.length() == 0) { content.addView(pageText(empty, 12, 0xff91a8be, false)); return; }
            for (int i = 0; i < Math.min(max, prs.length()); i++) { JSONObject p = prs.optJSONObject(i); if (p == null) continue;
                LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rs = new LayoutParams(-1, activity.dp(22)); rs.topMargin = activity.dp(3); content.addView(row, rs);
                String ci = p.isNull("ci") ? "" : p.optString("ci"); int cc = ci.equals("SUCCESS") ? 0xff4ade80 : ci.equals("FAILURE") || ci.equals("ERROR") ? 0xfff87171 : ci.equals("PENDING") || ci.equals("EXPECTED") ? 0xfffbbf24 : 0xff6b7280;
                if (mine) { View dot = new View(activity); android.graphics.drawable.GradientDrawable c = new android.graphics.drawable.GradientDrawable(); c.setShape(android.graphics.drawable.GradientDrawable.OVAL); c.setColor(cc); activity.background(dot, c); LayoutParams ds = new LayoutParams(activity.dp(8), activity.dp(8)); ds.rightMargin = activity.dp(7); row.addView(dot, ds); }
                String repo = p.optString("repo"); TextView rp = pageText(repo.substring(repo.indexOf('/') + 1) + " #" + p.optInt("number"), 12, 0xff91a8be, false); rp.setSingleLine(true); rp.setEllipsize(android.text.TextUtils.TruncateAt.END); rp.setPadding(0, 0, activity.dp(7), 0); row.addView(rp, new LayoutParams(-2, -2));
                TextView tt = pageText(p.optString("title"), 12, 0xffedf5ff, false); tt.setSingleLine(true); tt.setEllipsize(android.text.TextUtils.TruncateAt.END); if (p.optBoolean("draft")) { tt.setTextColor(0xff91a8be); tt.setTypeface(null, android.graphics.Typeface.ITALIC); } row.addView(tt, new LayoutParams(0, -2, 1));
                String rv = p.isNull("review") ? "" : p.optString("review"); if (rv.equals("APPROVED") || rv.equals("CHANGES_REQUESTED")) { TextView chip = activity.text(rv.equals("APPROVED") ? "aprovado" : "mudanças", 10, rv.equals("APPROVED") ? 0xff86efac : 0xfffca5a5, false); chip.setPadding(activity.dp(5), activity.dp(1), activity.dp(5), activity.dp(1)); activity.background(chip, activity.shape(rv.equals("APPROVED") ? 0x264ade80 : 0x26f87171, 0)); row.addView(chip); }
            }
        }
        // ---- volume, after the original's W.volume (widgets/pc.js): title, the bar with its value, then mute, − and +
        VolumeBar volBar; TextView volValue; LinearLayout volRow; Button volMute, volDown, volUp; Boolean volVertical;
        void initVolume() {
            content.removeAllViews(); skyHeader(options.optString("title", "").length() > 0 ? options.optString("title") : "Volume", 0xff8a94a3);
            volRow = new LinearLayout(activity); volRow.setGravity(Gravity.CENTER); LayoutParams rs = new LayoutParams(-1, 0, 1); rs.topMargin = activity.dp(6); content.addView(volRow, rs);
            volBar = new VolumeBar(this); volValue = pageText("--", 20, 0xffedf5ff, false); volValue.setGravity(Gravity.CENTER);
            LinearLayout buttons = new LinearLayout(activity); buttons.setGravity(Gravity.CENTER); LayoutParams bs = new LayoutParams(-1, -2); bs.topMargin = activity.dp(8); content.addView(buttons, bs);
            volMute = roundAction(buttons, "", "mute"); activity.configuredIcon(volMute, "lucide:volume-x", colors.get("text", 0xffeef2f6)); if (volMute.getText().length() == 0) volMute.setText("×"); volMute.setContentDescription("Silenciar");
            volDown = roundAction(buttons, "−", "down"); volDown.setContentDescription("Diminuir volume"); volUp = roundAction(buttons, "+", "up"); volUp.setContentDescription("Aumentar volume");
        }
        Button roundAction(LinearLayout row, String text, final String op) {
            Button b = activity.actionButton(text); b.setTextSize(18); activity.roundButton(b, 0x14ffffff); int size = activity.dp(42); LayoutParams s = new LayoutParams(size, size); if (row.getChildCount() > 0) s.leftMargin = activity.dp(8); row.addView(b, s);
            b.setOnClickListener(new OnClickListener() { public void onClick(View v) { activity.send("media-volume", "", op, null, null); } }); return b;
        }
        void volumeShown(int level, boolean muted) { volValue.setText(muted ? "mudo" : level + "%"); }
        void renderVolume(JSONObject data) {
            boolean vertical = box.getHeight() > box.getWidth() * 1.15f; // same test as the original
            if (volVertical == null || volVertical != vertical) {
                volVertical = vertical; volRow.removeAllViews(); volRow.setOrientation(vertical ? VERTICAL : HORIZONTAL); volBar.vertical = vertical;
                if (vertical) { volRow.addView(volValue, new LayoutParams(-2, -2)); LayoutParams b = new LayoutParams(activity.dp(56), 0, 1); b.topMargin = activity.dp(8); volRow.addView(volBar, b); } // column-reverse: value above the bar
                else { volRow.addView(volBar, new LayoutParams(0, activity.dp(26), 1)); LayoutParams v = new LayoutParams(-2, -2); v.leftMargin = activity.dp(10); volRow.addView(volValue, v); }
            }
            JSONObject a = data.optJSONObject("audio"); boolean available = a != null && a.optBoolean("canControl", true) && !a.isNull("volume");
            volBar.setEnabled(available); volMute.setEnabled(available); volDown.setEnabled(available); volUp.setEnabled(available);
            if (a == null || a.isNull("volume")) { volValue.setText("n/d"); volBar.level = 0; volBar.invalidate(); return; }
            if (!volBar.dragging) { volBar.level = Math.max(0, Math.min(100, a.optInt("volume"))); volBar.muted = a.optBoolean("muted"); volBar.invalidate(); volumeShown(volBar.level, volBar.muted); }
        }
        // ---- agenda and next up, after the original's W.agenda and W.nextup (widgets/pc.js)
        LinearLayout agendaList; TextView nuWhen, nuTitle, nuMeta; Bar nuBar; LayoutParams nuSpace;
        void initAgenda() {
            content.removeAllViews();
            String title = options.optString("title", "");
            if (type.equals("agenda")) { chartSub = skyHeader(title.length() > 0 ? title : "Agenda", 0xff60a5fa); agendaList = new LinearLayout(activity); agendaList.setOrientation(VERTICAL); content.addView(agendaList, new LayoutParams(-1, -2)); return; }
            chartSub = skyHeader(title.length() > 0 ? title : "A seguir", 0xff8a94a3);
            nuWhen = pageText("", 13, 0xffedf5ff, true); content.addView(nuWhen);
            nuTitle = pageText("", 22, 0xffedf5ff, true); nuTitle.setMaxLines(2); nuTitle.setEllipsize(android.text.TextUtils.TruncateAt.END); content.addView(nuTitle, new LayoutParams(-1, 0, 1));
            nuMeta = pageText("", 12, 0xff91a8be, false); nuMeta.setSingleLine(true); nuMeta.setEllipsize(android.text.TextUtils.TruncateAt.END); content.addView(nuMeta);
            nuSpace = new LayoutParams(-1, activity.dp(6)); nuSpace.topMargin = activity.dp(6);
        }
        String hm(long ms) { java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()); f.setTimeZone(hostZone()); return f.format(new java.util.Date(ms)); }
        long dayStart(long ms) { java.util.Calendar c = java.util.Calendar.getInstance(hostZone()); c.setTimeInMillis(ms); c.set(java.util.Calendar.HOUR_OF_DAY, 0); c.set(java.util.Calendar.MINUTE, 0); c.set(java.util.Calendar.SECOND, 0); c.set(java.util.Calendar.MILLISECOND, 0); return c.getTimeInMillis(); }
        String dayName(long ms, long now) { long diff = Math.round((dayStart(ms) - dayStart(now)) / 86400000.0); if (diff == 0) return "Hoje"; if (diff == 1) return "Amanhã"; java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("EEE, d MMM", java.util.Locale.getDefault()); f.setTimeZone(hostZone()); return f.format(new java.util.Date(ms)); }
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
            long now = nowMillis(); JSONObject cal = data.optJSONObject("calendar");
            if (type.equals("nextup")) { renderNextUp(data, now); return; }
            double days = Math.max(1, Math.min(14, options.optDouble("days", 7)));
            ArrayList<JSONObject> list = events(data, now, dayStart(now) + (long)(days * 86400000L), false);
            JSONObject cur = null, next = null; for (JSONObject e : list) if (!e.optBoolean("allDay")) { if (cur == null && e.optLong("start") <= now) cur = e; if (next == null && e.optLong("start") > now) next = e; }
            String key = list.toString() + now / 30000; if (key.equals(contentKey)) return; contentKey = key; agendaList.removeAllViews();
            chartSub.setText(cal != null && cal.optInt("errors") > 0 ? "erro em um calendário" : "");
            if (cal == null || cal.length() == 0) { agendaList.addView(pageText("Carregando...", 13, 0xff91a8be, false)); return; }
            if (list.isEmpty()) { agendaList.addView(pageText(cal.isNull("updated") ? "Adicione um calendário em Configurações › Geral" : "Nada nos próximos " + (int)days + " dias", 13, 0xff91a8be, false)); return; }
            String lastDay = "";
            for (JSONObject e : list) {
                long at = Math.max(now, e.optLong("start")); String day = dayName(at, now);
                if (!day.equals(lastDay)) { TextView h = pageText(day.toUpperCase(java.util.Locale.getDefault()), 11, 0xff91a8be, true); LayoutParams hs = new LayoutParams(-1, -2); hs.topMargin = lastDay.length() == 0 ? 0 : activity.dp(6); agendaList.addView(h, hs); lastDay = day; }
                boolean isNow = e == cur; int color = eventColor(e);
                LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(activity.dp(6), activity.dp(4), activity.dp(6), activity.dp(4));
                if (isNow) activity.background(row, activity.shape(color & 0x00ffffff | 0x2e000000, 0));
                View dot = new View(activity); android.graphics.drawable.GradientDrawable circle = new android.graphics.drawable.GradientDrawable(); circle.setShape(android.graphics.drawable.GradientDrawable.OVAL); circle.setColor(color); activity.background(dot, circle); LayoutParams dotSpace = new LayoutParams(activity.dp(8), activity.dp(8)); dotSpace.rightMargin = activity.dp(8); row.addView(dot, dotSpace);
                TextView time = pageText(e.optBoolean("allDay") ? "dia todo" : hm(e.optLong("start")), 13, 0xff91a8be, false); row.addView(time, new LayoutParams(activity.dp(58), -2));
                String loc = options.optBoolean("location", true) ? e.optString("location", "") : ""; android.text.SpannableString t = new android.text.SpannableString(e.optString("title") + (loc.length() > 0 ? " · " + loc : ""));
                if (loc.length() > 0) { t.setSpan(new android.text.style.ForegroundColorSpan(colors.get("mutedText", 0xff8a94a3)), t.length() - loc.length() - 3, t.length(), 0); t.setSpan(new android.text.style.RelativeSizeSpan(.86f), t.length() - loc.length() - 3, t.length(), 0); }
                TextView title = pageText("", 14, 0xffedf5ff, false); title.setText(t); title.setSingleLine(true); title.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(title, new LayoutParams(0, -2, 1));
                String whenText = isNow ? "até " + hm(e.optLong("end")) : e == next ? until(e.optLong("start"), now) : "";
                if (whenText.length() > 0) { TextView when = activity.text(whenText, 12, color, true); when.setPadding(activity.dp(8), 0, 0, 0); row.addView(when); }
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
            java.text.SimpleDateFormat weekday = new java.text.SimpleDateFormat("EEEE", java.util.Locale.getDefault()); weekday.setTimeZone(hostZone());
            nuWhen.setTextColor(color); nuWhen.setText((cur != null ? "agora · faltam " + dur : sameDay || left < 720 ? "em " + dur : weekday.format(new java.util.Date(ev.optLong("start")))).toUpperCase(java.util.Locale.getDefault()));
            nuTitle.setText(ev.optString("title"));
            String meta = hm(ev.optLong("start")) + "–" + hm(ev.optLong("end")); if (ev.optString("location", "").length() > 0) meta += " · " + ev.optString("location"); if (cur != null && next != null) meta += " · depois " + next.optString("title") + " às " + hm(next.optLong("start"));
            nuMeta.setText(meta);
            if (cur != null) { float share = Math.min(1, (now - ev.optLong("start")) / (float)Math.max(1, ev.optLong("end") - ev.optLong("start"))); nuBar = new Bar(activity, share, color); content.addView(nuBar, nuSpace); }
        }
        TextView clockStatus, clockTemp; boolean clockWarning;
        void initClock(float scale) {
            clockWarning = caption.getContentDescription() != null; caption.setVisibility(GONE); // bare like the original; the warning moves to the status line
            content.removeAllViews();
            boolean centered = options.optString("align", "start").equals("center");
            content.setGravity(centered ? Gravity.CENTER_HORIZONTAL : Gravity.LEFT);
            clockStatus = pageText("", 12, 0xff91a8be, false); clockStatus.setTextSize(12 * scale); clockStatus.setSingleLine(true); clockStatus.setEllipsize(android.text.TextUtils.TruncateAt.END); content.addView(clockStatus);
            clockStatus.setVisibility(options.optBoolean("status", true) || clockWarning ? VISIBLE : GONE);
            if (clockWarning) { clockStatus.setClickable(true); clockStatus.setContentDescription(caption.getContentDescription()); clockStatus.setOnClickListener(new OnClickListener() { public void onClick(View v) { caption.performClick(); } }); }
            clockTime = pageText("--:--", 48, colors.get("text", 0xffedf5ff), false); clockTime.setTypeface(activity.light()); clockTime.setIncludeFontPadding(false);
            clockTime.setTextSize(48 * scale); clockTime.setSingleLine(true); content.addView(clockTime);
            clockDate = pageText("", 17, 0xffc9d1db, false); clockDate.setTextSize(17 * scale); content.addView(clockDate);
            clockDate.setVisibility(options.optBoolean("date", true) ? VISIBLE : GONE);
            LinearLayout wx = new LinearLayout(activity); wx.setGravity(Gravity.CENTER_VERTICAL); LayoutParams wxSpace = new LayoutParams(-2, -2); wxSpace.topMargin = activity.dp(8); content.addView(wx, wxSpace);
            clockTemp = pageText("", 30, 0xffedf5ff, false); clockTemp.setTextSize(30 * scale); clockTemp.setTypeface(activity.light()); clockTemp.setCompoundDrawablePadding(activity.dp(8)); wx.addView(clockTemp);
            clockWeather = pageText("", 13, 0xffedf5ff, false); clockWeather.setTextSize(13 * scale); clockWeather.setPadding(activity.dp(10), 0, 0, 0); wx.addView(clockWeather);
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
            if (payload == null) return;
            android.text.SpannableStringBuilder s = new android.text.SpannableStringBuilder();
            s.append("●"); s.setSpan(new android.text.style.ForegroundColorSpan(isConnected ? 0xff22c55e : 0xffef4444), 0, 1, 0);
            s.append("  ").append(isConnected ? payload.optString("host", "PC") : "PC não conectado");
            JSONObject update = payload.optJSONObject("update");
            if (update != null && update.optString("latest", "").length() > 0) { s.append("  ·  "); int at = s.length(); s.append("↑ ").append(update.optString("latest")).append(" disponível"); s.setSpan(new android.text.style.ForegroundColorSpan(0xff93c5fd), at, s.length(), 0); s.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), at, s.length(), 0); }
            if (clockWarning) { s.append("   "); int at = s.length(); s.append("!"); android.graphics.drawable.Drawable sign = new PanelIcon("warning", 0xffffbe68, activity.dp(16)); s.setSpan(new CenteredIconSpan(sign), at, s.length(), 0); } // Android 2.3 fonts have no ⚠ glyph
            clockStatus.setText(s);
        }
        void updateClock() {
            if (clockTime == null) return;
            if (hostEpoch <= 0) { clockTime.setText("--:--"); clockDate.setText(""); }
            else {
                JSONObject layout = payload == null ? null : payload.optJSONObject("layout");
                JSONObject display = layout == null ? null : layout.optJSONObject("display");
                boolean h12 = display != null && display.optBoolean("hour12", false);
                boolean seconds = display == null || display.optBoolean("showSeconds", true);
                java.util.Date now = new java.util.Date(nowMillis());
                java.text.SimpleDateFormat time = new java.text.SimpleDateFormat(h12 ? "h:mm" : "HH:mm", java.util.Locale.getDefault());
                time.setTimeZone(hostZone()); String main = time.format(now);
                java.text.SimpleDateFormat sec = new java.text.SimpleDateFormat("ss", java.util.Locale.getDefault()); sec.setTimeZone(hostZone());
                String suffix = seconds ? " " + sec.format(now) : "";
                if (h12) { java.text.SimpleDateFormat period = new java.text.SimpleDateFormat(" a", java.util.Locale.getDefault()); period.setTimeZone(hostZone()); suffix += period.format(now); }
                android.text.SpannableString text = new android.text.SpannableString(main + suffix);
                int colon = main.indexOf(':'); if (colon >= 0) text.setSpan(new android.text.style.ForegroundColorSpan(clockTime.getCurrentTextColor() & 0x00ffffff | 0x8c000000), colon, colon + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                if (suffix.length() > 0) { text.setSpan(new android.text.style.RelativeSizeSpan(.22f), main.length(), text.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); text.setSpan(new android.text.style.SuperscriptSpan(), main.length(), text.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); text.setSpan(new android.text.style.ForegroundColorSpan(colors.get("mutedText", 0xff8a94a3)), main.length(), text.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); }
                clockTime.setText(text); fitClock();
                java.text.SimpleDateFormat date = new java.text.SimpleDateFormat("EEEE, d MMMM", java.util.Locale.getDefault()); date.setTimeZone(hostZone()); clockDate.setText(date.format(now));
            }
            updateStatus();
            fillWeather(payload == null ? null : payload.optJSONObject("weather"), clockTemp, clockWeather, activity.dp(32), false);
        }
        void styleMediaSeek(SeekBar seek, int height) {
            android.graphics.drawable.GradientDrawable track = new android.graphics.drawable.GradientDrawable(); track.setColor(0x1fffffff); track.setCornerRadius(activity.dp(2));
            android.graphics.drawable.GradientDrawable progress = new android.graphics.drawable.GradientDrawable(); progress.setColor(colors.get("text", 0xffeef2f6)); progress.setCornerRadius(activity.dp(2));
            android.graphics.drawable.ClipDrawable clip = new android.graphics.drawable.ClipDrawable(progress, Gravity.LEFT, android.graphics.drawable.ClipDrawable.HORIZONTAL);
            android.graphics.drawable.LayerDrawable layers = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] { track, clip });
            layers.setId(0, android.R.id.background); layers.setId(1, android.R.id.progress);
            int inset = activity.dp((height - 4) / 2); layers.setLayerInset(0, 0, inset, 0, inset); layers.setLayerInset(1, 0, inset, 0, inset);
            seek.setProgressDrawable(layers); android.graphics.drawable.GradientDrawable thumb = new android.graphics.drawable.GradientDrawable(); thumb.setShape(android.graphics.drawable.GradientDrawable.OVAL); thumb.setColor(colors.get("text", 0xffeef2f6)); thumb.setSize(activity.dp(14), activity.dp(14)); seek.setThumb(thumb);
            // Keep the whole thumb inside the bar so it is not clipped or drawn over neighbours.
            int half = activity.dp(7); seek.setPadding(half, 0, half, 0); seek.setThumbOffset(half);
        }
        void initMedia() {
            content.removeAllViews();
            if (type.equals("media")) {
                if (caption.getContentDescription() == null) caption.setVisibility(GONE); // the original shows its MEDIA label next to the cover instead
                LinearLayout header = new LinearLayout(activity); header.setGravity(Gravity.CENTER_VERTICAL); content.addView(header, new LayoutParams(-1, 0, 1)); // grows like the original's .m-top (flex: 1)
                int ambient = colors.get("icon", accent) & 0x00ffffff;
                android.graphics.drawable.GradientDrawable coverFill = new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[] { ambient | 0x59000000, 0x0affffff }); coverFill.setCornerRadius(activity.dp(12));
                android.widget.FrameLayout cover = new android.widget.FrameLayout(activity); activity.background(cover, coverFill); header.addView(cover, new LayoutParams(activity.dp(84), activity.dp(84)));
                mediaPlaceholder = pageText("♪", 34, 0x80ffffff, false); mediaPlaceholder.setGravity(Gravity.CENTER); cover.addView(mediaPlaceholder, new android.widget.FrameLayout.LayoutParams(-1, -1));
                mediaImage = new android.widget.ImageView(activity); mediaImage.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP); cover.addView(mediaImage, new android.widget.FrameLayout.LayoutParams(-1, -1)); mediaImage.setVisibility(GONE);
                LinearLayout labels = new LinearLayout(activity); labels.setOrientation(VERTICAL); labels.setPadding(activity.dp(14), 0, 0, 0); header.addView(labels, new LayoutParams(0, -2, 1));
                String appLabel = options.optString("title", ""); labels.addView(pageText((appLabel.length() > 0 ? appLabel : "Mídia").toUpperCase(java.util.Locale.getDefault()), 11, colors.get("title", ambient | 0xff000000), true));
                mediaTitle = pageText("Nada em reprodução", 19, 0xffedf5ff, true); mediaTitle.setMaxLines(2); labels.addView(mediaTitle);
                mediaArtist = pageText("Pressione reproduzir", 13, 0xff91a8be, false); mediaArtist.setMaxLines(2); labels.addView(mediaArtist);
            } else { mediaTitle = pageText("Nenhuma mídia ativa", 14, 0xffedf5ff, true); content.addView(mediaTitle); }
            mediaSeek = new SeekBar(activity); mediaSeek.setContentDescription("Posição da faixa"); mediaSeek.setMax(1000); mediaSeek.setBackgroundColor(android.graphics.Color.TRANSPARENT); styleMediaSeek(mediaSeek, 28); content.addView(mediaSeek, new LayoutParams(-1, activity.dp(28)));
            LinearLayout times = new LinearLayout(activity); content.addView(times, new LayoutParams(-1, -2));
            mediaTime = pageText("0:00", 11, 0xff91a8be, false); times.addView(mediaTime, new LayoutParams(0, -2, 1));
            mediaTotal = pageText("0:00", 11, 0xff91a8be, false); mediaTotal.setGravity(Gravity.RIGHT); times.addView(mediaTotal, new LayoutParams(-2, -2));
            mediaSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() { public void onProgressChanged(SeekBar b, int progress, boolean fromUser) { if (fromUser) times(mediaDuration * progress / 1000, mediaDuration); } public void onStartTrackingTouch(SeekBar b) { mediaDragging = true; draggingTrack = mediaTrack; } public void onStopTrackingTouch(SeekBar b) { mediaDragging = false; if (draggingTrack.equals(mediaTrack) && mediaDuration > 0) activity.sendMedia(type.equals("media") ? "media" : "deck-media", mediaPlayer, "seek", mediaDuration * b.getProgress() / 1000, draggingTrack); } });
            if (!type.equals("media-seek")) { LinearLayout row = new ButtonRow(activity); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rowSpace = new LayoutParams(-1, -2); rowSpace.topMargin = activity.dp(4); content.addView(row, rowSpace);
                for (final String op : new String[] {"prev", "playpause", "next"}) { boolean play = op.equals("playpause"); Button b = pageButton(""); if (play) activity.roundButton(b, colors.get("text", 0xffeef2f6)); else activity.flatButton(b);
                    if (play) mediaPlay = b; else activity.icon(b, op.equals("prev") ? "previous" : "next", op.equals("prev") ? "Faixa anterior" : "Próxima faixa", colors.get("text", 0xffeef2f6));
                    row.addView(b, new LayoutParams(activity.dp(play ? 52 : 36), activity.dp(play ? 52 : 44))); b.setOnClickListener(new OnClickListener() { public void onClick(View v) { activity.sendMedia(type.equals("media") ? "media" : "deck-media", mediaPlayer, op, null, null); } }); }
                mediaPlayIcon = -1; setPlayingIcon(false); if (type.equals("media")) mediaControls = row; }
            if (type.equals("media")) {
                LinearLayout volumeRow = mediaControls; View gap = new View(activity); volumeRow.addView(gap, new LayoutParams(activity.dp(8), 1));
                mediaMute = pageButton(""); activity.flatButton(mediaMute); setMuteIcon(false); volumeRow.addView(mediaMute, new LayoutParams(activity.dp(32), activity.dp(44)));
                mediaMute.setOnClickListener(new OnClickListener() { public void onClick(View v) { activity.send("media-volume", "", "mute", null, null); } });
                mediaVolume = new SeekBar(activity); mediaVolume.setBackgroundColor(android.graphics.Color.TRANSPARENT); mediaVolume.setMax(100); styleMediaSeek(mediaVolume, 48); mediaVolume.setContentDescription("Volume do computador"); volumeRow.addView(mediaVolume, new LayoutParams(0, activity.dp(48), 1));
                mediaVolumeValue = pageText("--", 12, 0xff91a8be, false); mediaVolumeValue.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL); LayoutParams valueParams = new LayoutParams(activity.dp(28), -2); valueParams.leftMargin = activity.dp(4); volumeRow.addView(mediaVolumeValue, valueParams);
                mediaVolume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() { public void onProgressChanged(SeekBar b, int n, boolean user) { if (user) mediaVolumeValue.setText(String.valueOf(n)); } public void onStartTrackingTouch(SeekBar b) { mediaVolumeDragging = true; } public void onStopTrackingTouch(SeekBar b) { mediaVolumeDragging = false; activity.send("media-volume", "", "set", b.getProgress(), null); } });
            }
        }
        String mediaClock(long ms) { long s = Math.max(0, ms / 1000); return String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60); }
        void times(long position, long duration) { mediaTime.setText(mediaClock(position)); mediaTotal.setText(mediaClock(duration)); }
        void setPlayingIcon(boolean playing) { int next = playing ? 1 : 0; if (mediaPlay != null && mediaPlayIcon != next) { mediaPlayIcon = next; activity.icon(mediaPlay, playing ? "pause" : "play", playing ? "Pausar" : "Reproduzir", 0xff06080b); } }
        void setMuteIcon(boolean muted) {
            int next = muted ? 1 : 0; if (mediaMute == null || mediaMuteIcon == next) return; mediaMuteIcon = next;
            activity.muteIcon(mediaMute, muted, colors.get("mutedText", 0xff8a94a3));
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
        void saveTimer() { activity.getSharedPreferences("widgets", 0).edit().putLong(timerKey() + ":end", timerUntil).putInt(timerKey() + ":left", timerSeconds).putInt(timerKey() + ":total", timerTotal).commit(); }
        void saveStopwatch() { activity.getSharedPreferences("widgets", 0).edit().putLong(timerKey() + ":start", stopwatchStart).putLong(timerKey() + ":elapsed", stopwatchElapsed).commit(); }
        void initGlucose(float scale) {
            content.removeAllViews();
            boolean compact = widget.optInt("h", 1) <= 1;
            if (compact && caption.getContentDescription() == null) caption.setVisibility(GONE);
            glucoseValue = pageText("--", 30, colors.get("text", 0xffedf5ff), true); glucoseValue.setTextSize((compact ? 22 : 30) * scale); content.addView(glucoseValue);
            glucoseDetail = pageText("Glicose indisponível", 11, 0xff91a8be, false); content.addView(glucoseDetail);
            if (widget.optInt("h", 1) >= 2) { glucoseChart = new GlucoseChart(activity); content.addView(glucoseChart, new LayoutParams(-1, activity.dp(50))); }
            if (widget.optInt("h", 1) >= 3 && options.optBoolean("showExtras", true)) { glucoseExtras = pageText("", 11, 0xff91a8be, false); content.addView(glucoseExtras); }
        }
        String glucoseNumber(double value) { return options.optString("units", "mg/dL").equals("mmol/L") ? String.format(java.util.Locale.US, "%.1f", value / 18) : String.format(java.util.Locale.US, "%.0f", value); }
        void renderGlucose(JSONObject data) {
            JSONObject g = data.optJSONObject("glucose"), reading = g == null ? null : g.optJSONObject("now");
            if (reading == null || reading.isNull("value") || reading.optLong("time", 0) <= 0) { glucoseValue.setText("--"); glucoseValue.setTextColor(0xff9aa3ab); glucoseDetail.setText("Glicose indisponível"); if (glucoseChart != null) glucoseChart.update(null, 0, 3, 70, 180); if (glucoseExtras != null) glucoseExtras.setText(""); return; }
            double value = reading.optDouble("value", Double.NaN); long stamp = reading.optLong("time", 0), current = nowMillis();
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
            if ((type.equals("image") || type.equals("photos") || type.equals("camera") || type.equals("dictate") || type.equals("mqtt") || type.equals("ha") || type.equals("obs") || type.equals("inbox") || type.equals("push") || type.equals("sessions") || type.equals("glucose") || type.equals("worldclock") || type.equals("guba") || type.equals("hadash") || type.equals("llama-swap") || type.equals("lyrics") || type.equals("steam") || type.equals("steam-activity") || type.equals("apps") || type.equals("pcswitch") || type.equals("command") || type.equals("rules") || type.equals("chargecare") || type.equals("hackernews") || type.equals("exchange") || type.equals("crypto") || type.equals("stocks") || type.equals("feeds") || type.equals("wordclock") || type.equals("quote") || type.equals("water-intake") || type.equals("meeting-timer") || type.equals("focushistory") || type.equals("progress") || type.equals("quotas") || type.equals("codexbar") || type.equals("vikunja")) && payload != null) { refresh(payload); return; }
            if (type.equals("stack")) { int interval = Math.max(0, Math.min(600, options.optInt("interval", 10))); if (!stackPaused && interval > 0 && stackItems != null && stackItems.length() > 1 && android.os.SystemClock.elapsedRealtime() - stackLast >= interval * 1000L) rotateStack(1); if (stackChild != null) stackChild.tick(); return; }
            if (type.equals("stopwatch")) { tickStopwatch(); return; }
            if (type.equals("timer")) { tickTimer(); return; }
            if (type.equals("pomodoro")) { tickPomodoro(); return; }
        }
        /** Metric tile like the original's W.stat: colored label, big value with small unit, detail line, sparkline. */
        void renderStat(JSONObject data) {
            String metric = options.optString("metric", "cpu"); JSONObject pc = data.optJSONObject("pc"), gpu = pc == null ? null : pc.optJSONObject("gpu"), ping = data.optJSONObject("ping");
            String label = metric.equals("net") ? "REDE" : metric.equals("down") ? "DOWNLOAD" : metric.equals("up") ? "UPLOAD" : metric.toUpperCase(java.util.Locale.US), value = "—", unit = "", sub = " ";
            ArrayList<Float> history = metric.equals("gpu") ? LayoutPanel.this.gpu : metric.equals("ram") ? ram : metric.equals("net") || metric.equals("down") ? down : metric.equals("up") ? up : cpu; float top = 100;
            if (pc != null) {
                if (metric.equals("cpu")) { if (!pc.isNull("cpu")) value = String.valueOf(Math.round(pc.optDouble("cpu"))); unit = "%";
                    String parts = join(pc.isNull("cpuTemp") ? null : Math.round(pc.optDouble("cpuTemp")) + "°C", pc.isNull("cpuPower") ? null : Math.round(pc.optDouble("cpuPower")) + " W");
                    sub = parts.length() > 0 ? parts : shortCpu(pc.optString("cpuName", "")); }
                else if (metric.equals("gpu")) { unit = "%"; if (gpu == null) sub = "Sem dados da GPU"; else { if (!gpu.isNull("util")) value = String.valueOf(Math.round(gpu.optDouble("util")));
                    String parts = join(gpu.isNull("temp") ? null : Math.round(gpu.optDouble("temp")) + "°C", !gpu.isNull("power") ? Math.round(gpu.optDouble("power")) + " W" : !gpu.isNull("powerPct") ? Math.round(gpu.optDouble("powerPct")) + "% energia" : null);
                    sub = parts.length() > 0 ? parts : gpu.optString("name", "GPU"); } }
                else if (metric.equals("ram")) { double used = pc.optDouble("ramUsedGb", Double.NaN), total = pc.optDouble("ramTotalGb", Double.NaN); unit = "GB";
                    if (!Double.isNaN(used)) value = String.format(java.util.Locale.US, "%.1f", used);
                    if (total > 0 && !Double.isNaN(used)) { label = "RAM (" + Math.round(used * 100 / total) + "%)"; sub = String.format(java.util.Locale.US, "%.1f / %d GB", used, Math.round(total)); } }
                else if (metric.equals("net") || metric.equals("down") || metric.equals("up")) { String[] r = rate(pc.optDouble(metric.equals("up") ? "netUpBps" : "netDownBps", Double.NaN)); value = r[0]; unit = r[1];
                    if (metric.equals("net")) { String[] u = rate(pc.optDouble("netUpBps", Double.NaN)); sub = "↑ " + u[0] + " " + u[1] + (ping == null || ping.isNull("ms") ? "" : " · " + Math.round(ping.optDouble("ms")) + " ms"); }
                    top = 1; for (Float v : down) if (v != null && !v.isNaN()) top = Math.max(top, v); for (Float v : up) if (v != null && !v.isNaN()) top = Math.max(top, v); top *= 1.15f; }
            }
            caption.setText(label);
            android.text.SpannableString text = new android.text.SpannableString(value + (unit.length() > 0 ? " " + unit : ""));
            if (unit.length() > 0) { text.setSpan(new android.text.style.RelativeSizeSpan(.45f), value.length(), text.length(), 0); text.setSpan(new android.text.style.ForegroundColorSpan(colors.get("mutedText", 0xff8a94a3)), value.length(), text.length(), 0); }
            body.setText(text); statSub.setText(sub); spark.set(history, top);
        }
        /** Parts joined with " · ", skipping empty ones. */
        private String dots(String... parts) { StringBuilder b = new StringBuilder(); for (String p : parts) if (p != null && p.length() > 0) b.append(b.length() > 0 ? " \u00b7 " : "").append(p); return b.toString(); }
        private String join(String a, String b) { return a == null ? (b == null ? "" : b) : b == null ? a : a + " · " + b; }
        /** Same as the original's shortCpu: vendor prefix dropped, first four words kept. */
        private String shortCpu(String name) { String[] words = name.replaceFirst("^(AMD|Intel\\(R\\))\\s*", "").split(" "); StringBuilder b = new StringBuilder(); for (int i = 0; i < Math.min(4, words.length); i++) b.append(i == 0 ? "" : " ").append(words[i]); return b.toString(); }
        /** Values above the history, like the original W.chart: one big value and a chip, or one colored value per metric. */
        void renderChart(JSONObject data) {
            JSONObject pc = data.optJSONObject("pc"), g = pc == null ? null : pc.optJSONObject("gpu"), p = data.optJSONObject("ping"); chartMain.removeAllViews();
            boolean net = true; for (int i = 0; i < chartMetrics.length(); i++) { String m = chartMetrics.optString(i); net &= m.equals("down") || m.equals("up"); }
            if (chartMetrics.length() == 1) {
                String metric = chartMetrics.optString(0); String[] parts = metricParts(metric, data);
                android.text.SpannableString value = new android.text.SpannableString(parts[0] + (parts[1].length() > 0 ? " " + parts[1] : ""));
                if (parts[1].length() > 0) { value.setSpan(new android.text.style.RelativeSizeSpan(.45f), parts[0].length(), value.length(), 0); value.setSpan(new android.text.style.ForegroundColorSpan(colors.get("mutedText", 0xff8a94a3)), parts[0].length(), value.length(), 0); }
                TextView big = pageText("", 30, 0xffedf5ff, true); big.setText(value); chartMain.addView(big, new LayoutParams(0, -2, 1));
                if (parts[2].length() > 0) { TextView chip = pageText(parts[2], 11, 0xffcdd5df, false); chip.setSingleLine(true); chip.setEllipsize(android.text.TextUtils.TruncateAt.END); chip.setPadding(activity.dp(7), activity.dp(3), activity.dp(7), activity.dp(3)); activity.background(chip, activity.shape(0x0fffffff, 0)); chartMain.addView(chip, new LayoutParams(-2, -2)); }
                chartSub.setText(pc == null ? "" : metric.equals("cpu") ? pc.optString("cpuName", "") : metric.equals("gpu") && g != null ? g.optString("name", "") : "");
            } else {
                for (int i = 0; i < chartMetrics.length(); i++) {
                    String metric = chartMetrics.optString(i); String[] parts = metricParts(metric, data); String prefix = metric.equals("down") ? "↓ " : metric.equals("up") ? "↑ " : chartShort(metric) + " ";
                    android.text.SpannableString text = new android.text.SpannableString(prefix + parts[0] + " " + parts[1]); text.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), prefix.length(), text.length(), 0); text.setSpan(new android.text.style.RelativeSizeSpan(1.4f), prefix.length(), text.length(), 0);
                    TextView item = activity.text("", 12, chartColor(i, metric), false); item.setText(text); item.setSingleLine(true); LayoutParams space = new LayoutParams(-2, -2); space.rightMargin = activity.dp(12); chartMain.addView(item, space);
                }
                chartSub.setText(net && p != null ? "Ping " + (p.isNull("ms") ? "—" : Math.round(p.optDouble("ms")) + " ms") + " · perda " + p.optString("lossPct", "0") + "%" : "");
            }
            chart.invalidate();
        }
        /** One GPU in detail like the original's W.gpu: vendor and name, load and temperatures, meters, then chips; smaller cards drop chips, then meters. */
        void renderGpu(JSONObject data) {
            JSONObject pc = data.optJSONObject("pc"); JSONArray gpus = pc == null ? null : pc.optJSONArray("gpus"); int idx = Math.max(0, Math.min(3, options.optInt("adapter", 0)));
            JSONObject g = gpus != null && gpus.length() > idx ? gpus.optJSONObject(idx) : idx == 0 && pc != null ? pc.optJSONObject("gpu") : null;
            float d = activity.getResources().getDisplayMetrics().density; int h = (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d);
            String key = (g == null ? "" : g.toString()) + (h / 10); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            if (caption.getContentDescription() == null) caption.setVisibility(GONE);
            int gpuColor = colors.get("title", metricColor("gpu"));
            LinearLayout head = new LinearLayout(activity); head.setGravity(Gravity.CENTER_VERTICAL); content.addView(head, new LayoutParams(-1, -2));
            String vendor = g == null ? "GPU" : g.optString("vendor").equals("nvidia") ? "NVIDIA" : g.optString("vendor").equals("amd") ? "AMD" : g.optString("vendor").equals("intel") ? "Intel" : "GPU";
            head.addView(pageText(vendor + (g != null && g.optBoolean("integrated") ? " · iGPU" : ""), 11, gpuColor, true));
            TextView name = pageText(g == null ? "" : g.optString("name").replaceFirst("^(NVIDIA|AMD|Intel\\(R\\))\\s+", "").replaceAll("\\((TM|R)\\)", "").trim(), 11, 0xff91a8be, false); name.setGravity(Gravity.RIGHT); name.setSingleLine(true); name.setEllipsize(android.text.TextUtils.TruncateAt.END); name.setPadding(activity.dp(10), 0, 0, 0); head.addView(name, new LayoutParams(0, -2, 1));
            if (g == null) { TextView empty = pageText(pc == null ? "Aguardando..." : idx > 0 ? "Sem segunda GPU" : "Sem dados da GPU", 14, 0xff91a8be, false); LayoutParams s = new LayoutParams(-1, -2); s.topMargin = activity.dp(18); content.addView(empty, s); return; }
            LinearLayout big = new LinearLayout(activity); big.setGravity(Gravity.BOTTOM); content.addView(big, new LayoutParams(-1, -2));
            android.text.SpannableString load = new android.text.SpannableString((g.isNull("util") ? "—" : String.valueOf(Math.round(g.optDouble("util")))) + " % de carga"); int cut = load.toString().indexOf(" % de carga");
            load.setSpan(new android.text.style.RelativeSizeSpan(.42f), cut, load.length(), 0); load.setSpan(new android.text.style.ForegroundColorSpan(colors.get("mutedText", 0xff8a94a3)), cut, load.length(), 0);
            TextView value = pageText("", Math.max(20, Math.min(34, h / 6)), 0xffedf5ff, false); value.setText(load); big.addView(value, new LayoutParams(0, -2, 1));
            String temps = joinParts(joinParts(g.isNull("temp") ? null : Math.round(g.optDouble("temp")) + "°C", g.isNull("hotSpot") ? null : "hot spot " + Math.round(g.optDouble("hotSpot")) + "°"), null); if (!g.isNull("memTemp")) temps = joinParts(temps.length() == 0 ? null : temps, "memória " + Math.round(g.optDouble("memTemp")) + "°");
            TextView temp = activity.text(temps, 12, 0xfffdba74, false); temp.setSingleLine(true); temp.setPadding(0, 0, 0, activity.dp(4)); big.addView(temp);
            LinearLayout list = new LinearLayout(activity); list.setOrientation(VERTICAL); LayoutParams ls = new LayoutParams(-1, 0, 1); ls.topMargin = activity.dp(6); content.addView(list, ls);
            double[] mem = gpuMem(g); int meters = 0, maxMeters = h <= 120 ? 1 : 4; // the original keeps only the first meter in short cards
            if (mem != null && meters < maxMeters) { list.addView(meter(g.optBoolean("integrated") && g.optDouble("sharedTotal", 0) > 0 ? "Memória da GPU" : "VRAM", String.format(java.util.Locale.US, "%.1f / %d GB", mem[0], Math.round(mem[1])), mem[0] / mem[1], gpuColor), meterSpace()); meters++; }
            if (meters < maxMeters && !g.optBoolean("integrated") && g.optDouble("sharedTotal", 0) > 0 && !g.isNull("sharedUsed")) { list.addView(meter("Memória compartilhada", String.format(java.util.Locale.US, "%.1f GB", g.optDouble("sharedUsed")), g.optDouble("sharedUsed") / g.optDouble("sharedTotal"), 0xff64748b), meterSpace()); meters++; }
            if (meters < maxMeters && (!g.isNull("power") || !g.isNull("powerPct"))) { boolean watts = !g.isNull("power"); double limit = g.optDouble("powerLimit", 0);
                list.addView(meter("Energia", watts ? (limit > 0 ? Math.round(g.optDouble("power")) + " / " + Math.round(limit) + " W" : Math.round(g.optDouble("power")) + " W") : Math.round(g.optDouble("powerPct")) + "% do limite", watts && limit > 0 ? g.optDouble("power") / limit : g.optDouble("powerPct", 0) / 100, 0xfffacc15), meterSpace()); meters++; }
            double hottest = Math.max(g.optDouble("temp", -1), g.optDouble("hotSpot", -1));
            if (meters < maxMeters && hottest >= 0) { double max = g.optDouble("tempMax", 0) > 0 ? g.optDouble("tempMax") : !g.isNull("hotSpot") ? 110 : 100; int heat = hottest >= max - 5 ? 0xffef4444 : hottest >= max - 15 ? 0xfff59e0b : 0xfff97316;
                list.addView(meter("Temperatura", Math.round(hottest) + " / " + Math.round(max) + "°C", hottest / max, heat), meterSpace()); }
            if (h > 190) { // chips, as the original shows them only in taller cards
                FlowRow chips = new FlowRow(activity, activity.dp(5), 2); LayoutParams cs = new LayoutParams(-1, -2); cs.topMargin = activity.dp(8); content.addView(chips, cs);
                String fan = !g.isNull("fan") ? "Fan " + Math.round(g.optDouble("fan")) + "%" + (!g.isNull("fanRpm") ? " · " + Math.round(g.optDouble("fanRpm")) + " rpm" : "") : !g.isNull("fanRpm") ? "Fan " + Math.round(g.optDouble("fanRpm")) + " rpm" : null;
                String source = g.optString("source", "").replace("lhm", "LibreHardwareMonitor").replace("windows", "Windows").replace("+", " + ");
                for (String c : new String[] { g.isNull("clock") ? null : "Núcleo " + Math.round(g.optDouble("clock")) + " MHz", g.isNull("memClock") ? null : "Memória " + Math.round(g.optDouble("memClock")) + " MHz", fan, g.optString("driver", "").length() > 0 ? "Driver " + g.optString("driver") : null, source.length() > 0 ? source : null }) {
                    if (c == null) continue; TextView chip = pageText(c, 11, 0xffcdd5df, false); chip.setSingleLine(true); chip.setPadding(activity.dp(7), activity.dp(3), activity.dp(7), activity.dp(3)); activity.background(chip, activity.shape(0x0fffffff, 0)); chips.addView(chip); }
            }
        }
        /** Memory bars like the original W.meters: RAM, each GPU's memory, then one bar per disk; uptime on the right. */
        void renderMeters(JSONObject data) {
            JSONObject pc = data.optJSONObject("pc"); if (pc == null) return;
            long s = pc.optLong("uptimeSec", -1); if (s >= 0) { long d = s / 86400, h = s % 86400 / 3600, m = s % 3600 / 60; chartSub.setText("Ligado há " + (d > 0 ? d + " d " + h + " h" : h > 0 ? h + " h " + m + " min" : m + " min")); }
            String key = pc.optString("ramUsedGb") + pc.optString("gpus") + pc.optString("gpu") + pc.optString("disks"); if (key.equals(contentKey)) return; contentKey = key; metersList.removeAllViews();
            double used = pc.optDouble("ramUsedGb", 0), total = pc.optDouble("ramTotalGb", 0);
            if (total > 0) metersList.addView(meter("RAM", String.format(java.util.Locale.US, "%.1f / %d GB", used, Math.round(total)), used / total, metricColor("ram")), meterSpace());
            JSONArray gpus = pc.optJSONArray("gpus"); if (gpus == null || gpus.length() == 0) { gpus = new JSONArray(); if (pc.optJSONObject("gpu") != null) gpus.put(pc.optJSONObject("gpu")); }
            for (int i = 0; i < gpus.length(); i++) { JSONObject g = gpus.optJSONObject(i); double[] mem = gpuMem(g); if (mem == null) continue; boolean dedicated = !(g.optBoolean("integrated") && g.optDouble("sharedTotal", 0) > 0);
                String name = gpus.length() > 1 ? (dedicated ? "VRAM" : "GPU") + " · " + g.optString("name", "").replaceFirst("^(NVIDIA|AMD|Intel\\(R\\))\\s+", "") : dedicated ? "VRAM" : "MEMÓRIA DA GPU";
                metersList.addView(meter(name, String.format(java.util.Locale.US, "%.1f / %d GB", mem[0], Math.round(mem[1])), mem[0] / mem[1], metricColor("gpu")), meterSpace()); }
            JSONArray disks = pc.optJSONArray("disks");
            if (disks != null && disks.length() > 0) { LinearLayout row = new LinearLayout(activity); metersList.addView(row, meterSpace());
                for (int i = 0; i < disks.length(); i++) { JSONObject dk = disks.optJSONObject(i); if (dk == null || dk.optDouble("totalGb", 0) <= 0) continue; double share = dk.optDouble("usedGb") / dk.optDouble("totalGb");
                    LayoutParams cell = new LayoutParams(0, -2, 1); if (i > 0) cell.leftMargin = activity.dp(8); row.addView(meter(dk.optString("name").equals("/") ? "DISCO" : dk.optString("name"), Math.round(share * 100) + "%", share, 0xff94a3b8), cell); } }
        }
        LayoutParams meterSpace() { LayoutParams space = new LayoutParams(-1, 0, 1); space.gravity = Gravity.CENTER_VERTICAL; return space; } // rows spread like justify-content: space-evenly
        View meter(String name, String value, double share, int color) {
            LinearLayout box = new LinearLayout(activity); box.setOrientation(VERTICAL); box.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout row = new LinearLayout(activity); box.addView(row, new LayoutParams(-1, -2));
            TextView label = pageText(name, 12, 0xff91a8be, false); label.setSingleLine(true); label.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(label, new LayoutParams(0, -2, 1));
            row.addView(pageText(value, 12, 0xffd5dce5, false));
            Bar bar = new Bar(activity, (float)Math.max(0, Math.min(1, share)), color); LayoutParams track = new LayoutParams(-1, activity.dp(6)); track.topMargin = activity.dp(3); box.addView(bar, track);
            return box;
        }
        boolean processLinked;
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
        android.widget.PopupWindow procDialog; LinearLayout procRows; boolean procByCpu;
        /** In-app sheet in the panel's own style (dim backdrop, dark card, metric-colored title), not a system dialog. */
        long procAsked;
        /** The bridge sends the list for 30 s per request; an open sheet asks again before that runs out. */
        void askProcesses() { procAsked = android.os.SystemClock.elapsedRealtime(); activity.queue("action:{\"kind\":\"procs\"}"); }
        void showProcesses(boolean byCpu) {
            procByCpu = byCpu; askProcesses();
            android.widget.PopupWindow[] holder = new android.widget.PopupWindow[1];
            LinearLayout sheet = sheet(holder, "PROCESSOS", byCpu ? "por CPU" : "por memória", colors.get("title", metricColor(byCpu ? "cpu" : "ram")), activity.dp(560));
            procRows = (LinearLayout)sheet.getChildAt(1); procDialog = holder[0];
            fillProcesses(); procDialog.showAtLocation(LayoutPanel.this, Gravity.CENTER, 0, 0);
        }
        void fillProcesses() {
            JSONArray list = payload == null ? null : payload.optJSONArray("processes"); ArrayList<JSONObject> rows = new ArrayList<JSONObject>();
            if (list != null) for (int i = 0; i < list.length(); i++) if (list.optJSONObject(i) != null) rows.add(list.optJSONObject(i));
            if (rows.isEmpty()) { if (procRows.getChildCount() == 0) procRows.addView(pageText("Carregando...", 14, 0xff91a8be, false)); return; } // keep the last list while a new one is on its way
            String key = rows.toString() + procIcons.size(); if (key.equals(procRows.getTag())) return; procRows.setTag(key); procRows.removeAllViews(); // redraw when an icon arrives
            sortProcesses(rows, procByCpu); double top = Math.max(.1, rows.get(0).optDouble(procByCpu ? "cpu" : "memMb", 0)); int color = colors.get("title", metricColor(procByCpu ? "cpu" : "ram"));
            for (int i = 0; i < Math.min(10, rows.size()); i++) { LayoutParams space = new LayoutParams(-1, activity.dp(42)); space.topMargin = activity.dp(6); procRows.addView(processRow(rows.get(i), procByCpu, top, color, true), space); }
        }
        void refresh(JSONObject data) {
            if (procDialog != null) { if (procDialog.isShowing()) { fillProcesses(); if (android.os.SystemClock.elapsedRealtime() - procAsked > 20000) askProcesses(); } else procDialog = null; }
            bindProcessLink();
            if (type.equals("stack")) { if (stackChild != null) stackChild.refresh(data); return; }
            if (type.equals("html")) { if (html != null) html.refresh(data); return; }
            if (chart != null) { renderChart(data); return; }
            if (type.equals("meters")) { renderMeters(data); return; }
            JSONObject pc = data.optJSONObject("pc"), gpu = pc == null ? null : pc.optJSONObject("gpu"), media = data.optJSONObject("media");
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
                if (!type.equals("chart")) caption.setText(metric.toUpperCase(java.util.Locale.US)); value = metric.length() == 0 ? "Métricas indisponíveis" : metric(pc, gpu, data, metric);
            }
            else if (type.equals("meters")) value = "CPU  " + metric(pc,gpu,data,"cpu") + "\nGPU  " + metric(pc,gpu,data,"gpu") + "\nRAM  " + metric(pc,gpu,data,"ram") + "\nRede  " + metric(pc,gpu,data,"net");
            else if (type.equals("gpu")) value = gpu == null ? "GPU indisponível" : gpu.optString("name") + "\n" + metric(pc,gpu,data,"gpu") + "  •  " + gpu.optString("temp", "--") + " °C";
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
            else if (type.equals("sun")) { JSONObject sun = data.optJSONObject("sun"); if (sun == null) value = "Dados solares indisponíveis"; else { String rise = sun.optString("sunrise", ""), set = sun.optString("sunset", ""); int day = sun.optInt("daylight", -1); double age = ((nowMillis() - 947182440000L) / 86400000.0 % 29.530588853 + 29.530588853) % 29.530588853; String[] phases = {"Nova", "Crescente", "Quarto crescente", "Gibosa crescente", "Cheia", "Gibosa minguante", "Quarto minguante", "Minguante"}; int phase = (int)Math.floor((age + 29.530588853 / 16) % 29.530588853 / (29.530588853 / 8)); value = sun.optString("city", "") + "\nNascer: " + (rise.length() >= 16 ? rise.substring(11,16) : "--") + "  Pôr: " + (set.length() >= 16 ? set.substring(11,16) : "--") + (day < 0 ? "" : "\nLuz: " + (day / 3600) + "h " + (day / 60 % 60) + "min") + (sun.isNull("uv") ? "" : "  UV " + sun.optString("uv")) + "\nLua: " + phases[phase]; } }
            else if (type.equals("air")) { JSONObject air = data.optJSONObject("air"); if (air == null || air.isNull("european_aqi") || air.optDouble("european_aqi", -1) < 0) value = "Qualidade do ar indisponível"; else { int aqi = air.optInt("european_aqi", -1); String band = aqi <= 20 ? "Boa" : aqi <= 40 ? "Razoável" : aqi <= 60 ? "Moderada" : aqi <= 80 ? "Ruim" : aqi <= 100 ? "Muito ruim" : "Extremamente ruim"; StringBuilder text = new StringBuilder(air.optString("city", "")).append("\nÍndice europeu: ").append(aqi).append(" • ").append(band); for (String[] pollutant : new String[][] {{"pm2_5","PM2.5"},{"pm10","PM10"},{"ozone","O3"},{"nitrogen_dioxide","NO2"}}) if (!air.isNull(pollutant[0])) text.append("\n").append(pollutant[1]).append(": ").append(air.optString(pollutant[0])).append(" µg/m³"); value = text.toString(); } }
            else if (type.equals("timer") || type.equals("pomodoro") || type.equals("stopwatch")) { tick(); return; }
            else if (type.equals("counter")) { renderCounter(data); return; }
            else if (type.equals("checklist")) { renderChecklist(data); return; }
            else if (type.equals("radio")) { renderRadio(data); return; }
            else if (deckKinds(type).length() > 0) { renderDeck(data); return; }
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
                LinearLayout row = new ButtonRow(activity); content.addView(row); addCommand(row, "‹", "media", "", "prev"); addCommand(row, "▶ / ❚❚", "media", "", "playpause"); addCommand(row, "›", "media", "", "next");
            }
        }
        String privacyValue(JSONObject privacy, String key) { return privacy == null || privacy.isNull(key) ? "indisponível" : privacy.optBoolean(key) ? "em uso" : "livre"; }
        void renderSystem(JSONObject data) {
            if (adjusting) return; JSONObject controls = data.optJSONObject("controls"); JSONArray items = controls == null ? null : controls.optJSONArray(type.equals("brightness") ? "monitors" : "powerPlans");
            String key = type + String.valueOf(items); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            if (type.equals("system-keys")) { LinearLayout row = new ButtonRow(activity); content.addView(row); addCommand(row, "Bloquear", "system", "", "lock"); row = new ButtonRow(activity); content.addView(row); addCommand(row, "Desligar tela", "system", "", "monitor-off"); return; }
            if (items != null) for (int i = 0; i < items.length(); i++) { JSONObject item = items.optJSONObject(i); if (item == null) continue; final String id = item.optString("id");
                if (type.equals("power-plans")) { LinearLayout row = new ButtonRow(activity); content.addView(row); Button b = pageButton(item.optString("name") + (item.optString("state").equals("Active") ? " (ativo)" : "")); row.addView(b, new LayoutParams(-1, -2)); b.setEnabled(item.optBoolean("available", true)); b.setOnClickListener(new OnClickListener() { public void onClick(View v) { activity.send("power-plan", id, "", null, null); } }); }
                else { String filter = options.optString("device", ""); if (filter.length() > 0 && !filter.equals(id)) continue; content.addView(pageText(item.optString("name"), 12, 0xffedf5ff, false)); SeekBar seek = new SeekBar(activity); seek.setMax(100); seek.setProgress(item.optInt("brightness", 0)); seek.setEnabled(!item.isNull("brightness")); content.addView(seek); seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() { public void onProgressChanged(SeekBar b, int n, boolean user) { } public void onStartTrackingTouch(SeekBar b) { adjusting = true; } public void onStopTrackingTouch(SeekBar b) { adjusting = false; activity.send("brightness", id, "", b.getProgress(), null); } }); }
            }
            if (content.getChildCount() == 0) content.addView(pageText("Controle indisponível", 12, 0xff91a8be, false));
        }
        void renderSafety(JSONObject data) {
            JSONObject controls = data.optJSONObject("controls"); int reopen = controls == null ? 0 : controls.optInt("micsToUnmute");
            String key = type + ":" + reopen; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            LinearLayout row = new ButtonRow(activity); content.addView(row);
            addCommand(row, type.equals("panic-mute") ? "Silenciar tudo" : "Microfones e câmera OBS", "safety", "", type.equals("panic-mute") ? "panic" : "mics-camera-off");
            if (reopen > 0) { LinearLayout restore = new ButtonRow(activity); content.addView(restore); addCommand(restore, "Reativar microfones", "safety", "", "mics-on"); }
        }
        void renderProcesses(JSONObject data) {
            // After the original's W.processes: pink title, totals, CPU/RAM switch, then cards in one or two columns.
            final android.content.SharedPreferences prefs = activity.getSharedPreferences("widgets", 0); final boolean byCpu = !"mem".equals(prefs.getString("procSort", "cpu"));
            JSONArray groups = data.optJSONArray("processes"); JSONObject pc = data.optJSONObject("pc"), summary = data.optJSONObject("procsSummary");
            float d = activity.getResources().getDisplayMetrics().density; int w = (int)((box.getWidth() - box.getPaddingLeft() - box.getPaddingRight()) / d), h = (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d);
            int cols = w > 460 ? 2 : 1, rows = Math.max(1, (h - 46) / 50); // a card row needs about 44 dp plus the gap on Android 2.3
            String key = (groups == null ? "" : groups.toString()) + byCpu + cols + rows + procIcons.size() + (pc == null ? "" : pc.optString("cpu") + pc.optString("ramUsedGb")); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            LinearLayout head = new LinearLayout(activity); head.setGravity(Gravity.CENTER_VERTICAL); content.addView(head, new LayoutParams(-1, -2));
            if (caption.getContentDescription() == null) caption.setVisibility(GONE);
            head.addView(pageText("PROCESSOS", 11, colors.get("title", 0xfff472b6), true));
            String load = pc == null ? "" : byCpu ? (pc.isNull("cpu") ? "" : "CPU total " + Math.round(pc.optDouble("cpu")) + "% · ") : pc.optDouble("ramTotalGb", 0) > 0 ? "RAM total " + Math.round(pc.optDouble("ramUsedGb") * 100 / pc.optDouble("ramTotalGb")) + "% · " : "";
            String count = summary == null || summary.isNull("total") ? "" : summary.optInt("total") + " processos" + (w > 380 && !summary.isNull("apps") ? " · " + summary.optInt("apps") + " apps · toque em um para detalhes" : "");
            TextView sum = pageText(load + count, 12, 0xff91a8be, false); sum.setSingleLine(true); sum.setEllipsize(android.text.TextUtils.TruncateAt.END); sum.setPadding(activity.dp(10), 0, activity.dp(8), 0); head.addView(sum, new LayoutParams(0, -2, 1));
            LinearLayout seg = new LinearLayout(activity); seg.setPadding(activity.dp(3), activity.dp(3), activity.dp(3), activity.dp(3)); activity.background(seg, activity.shape(0x0fffffff, 0x14ffffff)); head.addView(seg);
            for (final String option : new String[] { "cpu", "mem" }) { boolean on = option.equals(byCpu ? "cpu" : "mem"); TextView b = pageText(option.equals("cpu") ? "CPU" : "RAM", 12, on ? 0xffedf5ff : 0xff91a8be, true); b.setPadding(activity.dp(14), activity.dp(5), activity.dp(14), activity.dp(5)); if (on) activity.background(b, activity.shape(0x1fffffff, 0)); b.setClickable(true);
                b.setOnClickListener(new OnClickListener() { public void onClick(View v) { prefs.edit().putString("procSort", option).commit(); contentKey = ""; refresh(payload); } }); seg.addView(b); }
            ArrayList<JSONObject> list = new ArrayList<JSONObject>(); if (groups != null) for (int i = 0; i < groups.length(); i++) if (groups.optJSONObject(i) != null) list.add(groups.optJSONObject(i));
            if (list.isEmpty()) { TextView empty = pageText("Aguardando processos...", 13, 0xff91a8be, false); LayoutParams s = new LayoutParams(-1, -2); s.topMargin = activity.dp(10); content.addView(empty, s); return; }
            sortProcesses(list, byCpu); int shown = Math.min(list.size(), cols * rows); double max = Math.max(.1, list.get(0).optDouble(byCpu ? "cpu" : "memMb", 0));
            LinearLayout grid = new LinearLayout(activity); LayoutParams gs = new LayoutParams(-1, 0, 1); gs.topMargin = activity.dp(8); content.addView(grid, gs);
            for (int c = 0; c < cols; c++) { LinearLayout col = new LinearLayout(activity); col.setOrientation(VERTICAL); LayoutParams cs = new LayoutParams(0, -1, 1); if (c > 0) cs.leftMargin = activity.dp(8); grid.addView(col, cs);
                for (int r = 0; r < rows; r++) { int i = c * rows + r; if (i >= shown) break; final JSONObject p = list.get(i); View row = processRow(p, byCpu, max, colors.get("title", 0xfff472b6), true); LayoutParams rs = new LayoutParams(-1, 0, 1); if (r > 0) rs.topMargin = activity.dp(6); col.addView(row, rs);
                    row.setClickable(true); row.setOnClickListener(new OnClickListener() { public void onClick(View v) { showProcessDetail(p); } }); }
                for (int r = Math.max(0, shown - c * rows); r < rows; r++) { View filler = new View(activity); LayoutParams rs = new LayoutParams(-1, 0, 1); if (r > 0) rs.topMargin = activity.dp(6); col.addView(filler, rs); } } // keeps row height even when a column is short
        }
        void sortProcesses(ArrayList<JSONObject> list, final boolean byCpu) {
            Collections.sort(list, new Comparator<JSONObject>() { public int compare(JSONObject a, JSONObject b) { int first = Double.compare(b.optDouble(byCpu ? "cpu" : "memMb", 0), a.optDouble(byCpu ? "cpu" : "memMb", 0)); return first != 0 || !byCpu ? first : Double.compare(b.optDouble("memMb", 0), a.optDouble("memMb", 0)); } });
        }
        String memText(double mb) { return mb >= 1024 ? String.format(java.util.Locale.US, "%.1f GB", mb / 1024) : Math.round(mb) + " MB"; }
        /** One process like the original's .proc: icon, name with ×count and lock, a bar, the sorted value and the other one. */
        View processRow(JSONObject p, boolean byCpu, double max, int color, boolean card) {
            LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL);
            if (card) { row.setPadding(activity.dp(10), activity.dp(4), activity.dp(10), activity.dp(4)); activity.background(row, activity.shape(0x0affffff, 0x14ffffff)); }
            android.graphics.Bitmap bitmap = procIcon(p.optString("name")); android.widget.ImageView icon = new android.widget.ImageView(activity); int size = activity.dp(card ? 26 : 22); LayoutParams is = new LayoutParams(size, size); is.rightMargin = activity.dp(10); if (bitmap != null) icon.setImageBitmap(bitmap); row.addView(icon, is);
            LinearLayout info = new LinearLayout(activity); info.setOrientation(VERTICAL); row.addView(info, new LayoutParams(0, -2, 1));
            android.text.SpannableStringBuilder title = new android.text.SpannableStringBuilder(p.optString("title", p.optString("name"))); title.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, title.length(), 0);
            int count = p.optInt("count", 1); if (count > 1) { int at = title.length(); title.append("  ×").append(String.valueOf(count)); title.setSpan(new android.text.style.ForegroundColorSpan(colors.get("mutedText", 0xff8a94a3)), at, title.length(), 0); title.setSpan(new android.text.style.RelativeSizeSpan(.86f), at, title.length(), 0); }
            if (p.optBoolean("locked")) { android.graphics.drawable.Drawable lock = activity.lucide("lucide:lock", activity.dp(12), colors.get("mutedText", 0xff8a94a3)); if (lock != null) { title.append("  "); int at = title.length(); title.append("\ufffc"); title.setSpan(new CenteredIconSpan(lock), at, at + 1, 0); } }
            TextView name = pageText("", 14, 0xffedf5ff, false); name.setText(title); name.setSingleLine(true); name.setEllipsize(android.text.TextUtils.TruncateAt.END); info.addView(name);
            double value = p.optDouble(byCpu ? "cpu" : "memMb", 0); LayoutParams track = new LayoutParams(-1, activity.dp(3)); track.topMargin = activity.dp(4); info.addView(new Bar(activity, (float)Math.min(1, value / max), color), track);
            LinearLayout nums = new LinearLayout(activity); nums.setOrientation(VERTICAL); nums.setGravity(Gravity.RIGHT); nums.setPadding(activity.dp(12), 0, 0, 0); row.addView(nums);
            String cpu = String.format(java.util.Locale.US, "%.1f%%", p.optDouble("cpu", 0)), mem = memText(p.optDouble("memMb", 0));
            TextView main = pageText(byCpu ? cpu : mem, 14, 0xffedf5ff, true); main.setGravity(Gravity.RIGHT); nums.addView(main);
            TextView other = pageText(byCpu ? mem : cpu, 11, 0xff91a8be, false); other.setGravity(Gravity.RIGHT); nums.addView(other);
            return row;
        }
        /** Details of one process in the panel's own sheet; ending it needs a second tap, like a confirmation. */
        void showProcessDetail(final JSONObject p) {
            final boolean canKill = type.equals("processes") && options.optBoolean("allowKill", true) && !p.optBoolean("locked");
            final android.widget.PopupWindow[] holder = new android.widget.PopupWindow[1];
            LinearLayout sheet = sheet(holder, p.optString("title", p.optString("name")).toUpperCase(java.util.Locale.getDefault()), p.optString("name"), colors.get("title", 0xfff472b6), activity.dp(420));
            LinearLayout body = (LinearLayout)sheet.getChildAt(1);
            body.addView(processRow(p, true, Math.max(.1, p.optDouble("cpu", 0)), colors.get("title", 0xfff472b6), false));
            String facts = (p.optInt("count", 1) > 1 ? p.optInt("count") + " processos · " : "") + (p.optBoolean("locked") ? "protegido pelo PhoneBox" : canKill ? "pode ser encerrado" : "encerrar está desativado neste widget");
            TextView info = pageText(facts, 12, 0xff91a8be, false); LayoutParams is = new LayoutParams(-1, -2); is.topMargin = activity.dp(10); body.addView(info, is);
            if (canKill) {
                final Button kill = activity.actionButton("Encerrar"); kill.setTextColor(0xfffca5a5); activity.background(kill, activity.shape(0x29ef4444, 0x66ef4444)); LayoutParams ks = new LayoutParams(-1, activity.dp(44)); ks.topMargin = activity.dp(12); body.addView(kill, ks);
                kill.setOnClickListener(new OnClickListener() { boolean armed; public void onClick(View v) {
                    if (!armed) { armed = true; kill.setText("Toque de novo para encerrar · dados não salvos se perdem"); return; }
                    activity.send("kill", p.optString("name"), "", null, null); holder[0].dismiss(); } });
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
                    final boolean muted = item.optBoolean("muted"); LinearLayout row = new ButtonRow(activity); row.setGravity(Gravity.CENTER_VERTICAL); content.addView(row);
                    row.addView(pageText(item.optString("name", id), 11, 0xffedf5ff, false), new LayoutParams(0, -2, 2)); SeekBar seek = new SeekBar(activity); seek.setMax(100); seek.setProgress(item.optInt("volume")); row.addView(seek, new LayoutParams(0, activity.dp(48), 2));
                    seek.setEnabled(!kind.equals("device") || item.optBoolean("canControl")); seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() { public void onProgressChanged(SeekBar b, int n, boolean user) { } public void onStartTrackingTouch(SeekBar b) { adjusting = true; } public void onStopTrackingTouch(SeekBar b) { adjusting = false; activity.send(kind, id, "", b.getProgress(), null); } });
                    Button mute = pageButton(""); activity.muteIcon(mute, muted, colors.get("icon", 0xffeaf4ff)); row.addView(mute, new LayoutParams(activity.dp(64), -2)); mute.setEnabled(!kind.equals("device") || item.optBoolean("canControl")); mute.setOnClickListener(new OnClickListener() { public void onClick(View v) { activity.send(kind, id, "", null, !muted); } });
                }
            }
            if (content.getChildCount() == 0) content.addView(pageText("Áudio indisponível", 12, 0xff91a8be, false));
        }
        void renderObs(JSONObject data) {
            JSONObject obs = data.optJSONObject("obs"); String key = obs == null ? "{}" : obs.toString(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            if (obs == null || !obs.optBoolean("connected")) { content.addView(pageText("OBS indisponível", 12, 0xff91a8be, false)); return; }
            content.addView(pageText("OBS conectado", 12, accent, true)); if (!options.optBoolean("control", type.equals("obs"))) return;
            if (!type.equals("obs-scenes")) { LinearLayout row = new ButtonRow(activity); content.addView(row); addCommand(row, "Gravar", "obs", "", "record"); addCommand(row, "Transmitir", "obs", "", "stream"); }
            if (!type.equals("obs-recording")) { JSONArray scenes = obs.optJSONArray("scenes"); if (scenes != null) for (int i = 0; i < scenes.length(); i++) { String name = scenes.optString(i); LinearLayout row = new ButtonRow(activity); content.addView(row); addCommand(row, name, "obs", name, "scene"); } }
        }
        void renderRadio(JSONObject data) {
            JSONObject controls = data.optJSONObject("controls"); JSONArray actions = controls == null ? null : controls.optJSONArray("actions"); String key = actions == null ? "[]" : actions.toString(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            JSONArray ids = options.optJSONArray("ids");
            if (actions != null) for (int i = 0; i < actions.length(); i++) { JSONObject a = actions.optJSONObject(i); if (a == null || !a.optString("kind").equals("radio") || !selected(ids, a.optString("id"))) continue; LinearLayout row = new ButtonRow(activity); content.addView(row); addCommand(row, a.optString("name", "Rádio"), "radio", a.optString("id"), "toggle"); }
            if (content.getChildCount() == 0) content.addView(pageText("Configure estações no PC", 12, 0xff91a8be, false));
        }
        void renderDeck(JSONObject data) {
            JSONObject controls = data.optJSONObject("controls"); if (controls == null) return;
            String key = controls.toString() + options.toString(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            String kinds = deckKinds(type); JSONArray ids = options.optJSONArray("ids");
            for (String group : new String[] {"actions", "shortcuts", "profiles"}) {
                if (group.equals("profiles") && !type.equals("focus-profile") && !type.equals("meeting-profile")) continue;
                JSONArray list = controls.optJSONArray(group); if (list == null) continue;
                for (int i = 0; i < list.length(); i++) { JSONObject item = list.optJSONObject(i); if (item == null) continue;
                    String itemKind = item.optString("kind"); if (!group.equals("profiles") && !kinds.contains("," + itemKind + ",")) continue;
                    final String id = (group.equals("shortcuts") ? "shortcut:" : "") + item.optString("id"); if (!selected(ids, id)) continue;
                    final String kind = group.equals("profiles") ? "profile" : "deck"; final String op = type.equals("app-dock") ? "focus" : "";
                    LinearLayout row = new ButtonRow(activity); content.addView(row); Button b = pageButton(item.optString("name", id));
                    row.addView(b, new LayoutParams(0, activity.dp(44), 1)); b.setEnabled(item.isNull("available") || item.optBoolean("available", true));
                    b.setOnClickListener(new OnClickListener() { public void onClick(View v) { activity.send(kind, id, op, null, null); } });
                    if (type.equals("dev-servers") && itemKind.equals("server")) addCommand(row, "Parar", "deck", id, "stop");
                    if (type.equals("soundboard") && itemKind.equals("sound")) addCommand(row, "Parar", "sound-stop", id, "");
                }
            }
            if (content.getChildCount() == 0) content.addView(pageText("Configure ações no Control Deck do PC", 12, 0xff91a8be, false));
        }
        boolean selected(JSONArray ids, String id) { if (ids == null || ids.length() == 0) return true; for (int i = 0; i < ids.length(); i++) if (id.equals(ids.optString(i))) return true; return false; }
        void renderPageButtons() {
            String key = pages.toString() + options.toString(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews(); JSONArray ids = options.optJSONArray("ids");
            LinearLayout list = new ButtonRow(activity); list.setOrientation(VERTICAL); content.addView(list, new LayoutParams(-1, -2));
            for (int i = 0; i < pages.size(); i++) { final int index = i; JSONObject p = pages.get(i); boolean visible = ids == null || ids.length() == 0; if (ids != null) for (int j = 0; j < ids.length(); j++) if (p.optString("id").equals(ids.optString(j))) visible = true; if (!visible) continue;
                Button b = pageButton(p.optString("title")); activity.configuredIcon(b, p.optString("icon", ""), colors.get("icon", 0xffeaf4ff)); list.addView(b, new LayoutParams(-1, -2)); b.setOnClickListener(new OnClickListener() { public void onClick(View v) { select(index); } }); }
        }
        void renderShortcuts(JSONObject data) {
            JSONArray all = data.optJSONArray("shortcuts"); String key = (all == null ? "[]" : all.toString()) + options.toString() + ":" + content.getWidth(); if (key.equals(contentKey)) return;
            if (content.getWidth() <= 0) { content.post(new Runnable() { public void run() { if (payload != null && content.getWidth() > 0) renderShortcuts(payload); } }); return; }
            contentKey = key; content.removeAllViews();
            JSONArray ids = options.optJSONArray("ids"); String single = options.optString("id", ""); int columns = type.equals("button") ? 1 : Math.max(1, Math.min(Math.min(8, options.optInt("columns", 4)), (content.getWidth() + activity.dp(6)) / activity.dp(54))); int count = 0; LinearLayout row = null;
            ArrayList<JSONObject> chosen = new ArrayList<JSONObject>();
            if (all != null) {
                if (type.equals("button")) { JSONObject found = null; for (int i = 0; i < all.length(); i++) { JSONObject s = all.optJSONObject(i); if (s != null && single.equals(s.optString("id"))) { found = s; break; } } if (found == null && all.length() > 0) found = all.optJSONObject(0); if (found != null) chosen.add(found); }
                else if (ids != null && ids.length() > 0) { for (int j = 0; j < ids.length(); j++) for (int i = 0; i < all.length(); i++) { JSONObject s = all.optJSONObject(i); if (s != null && ids.optString(j).equals(s.optString("id"))) { chosen.add(s); break; } } }
                else for (int i = 0; i < all.length(); i++) { JSONObject s = all.optJSONObject(i); if (s != null) chosen.add(s); }
            }
            for (JSONObject s : chosen) { final String id = s.optString("id");
                if (count % columns == 0) { row = new ButtonRow(activity); if (type.equals("button")) content.addView(row, new LayoutParams(-1, 0, 1)); else content.addView(row); }
                Button b = pageButton(s.optString("label", id)); activity.configuredIcon(b, s.optString("icon", ""), colors.get("icon", 0xffeaf4ff)); if (type.equals("button")) b.setTextSize(18); row.addView(b, new LayoutParams(0, type.equals("button") ? -1 : -2, 1)); b.setOnClickListener(new OnClickListener() { public void onClick(View v) { activity.queue(id); } }); count++;
            }
            if (count == 0) content.addView(pageText("Nenhum atalho configurado", 12, 0xff91a8be, false));
        }
        // ---- notifications, pushed values and the on-air sign, after the original's W.inbox, W.push and W.onair
        int levelColor(String level, int fallback) { return level.equals("ok") || level.equals("success") ? 0xff22c55e : level.equals("warn") || level.equals("warning") ? 0xfff59e0b : level.equals("error") || level.equals("fail") || level.equals("failure") ? 0xffef4444 : level.equals("info") ? 0xff60a5fa : fallback; }
        /** The original's levelOf(): a word such as "ok", "down" or "building" in the value stands for a level. */
        String levelOf(String declared, Object value) {
            if (declared != null && declared.length() > 0) return declared; if (!(value instanceof String)) return ""; String v = ((String)value).toLowerCase(java.util.Locale.US);
            return v.matches("ok|pass|passed|success|green|up|online") ? "ok" : v.matches("fail|failed|failure|error|red|down|offline|broken") ? "error" : v.matches("running|pending|building|warn|warning|yellow") ? "warn" : "";
        }
        String fmtValue(Object x) { if (x instanceof Number) { double v = ((Number)x).doubleValue(); return Math.abs(v) >= 100 ? String.valueOf(Math.round(v)) : String.valueOf(Math.round(v * 10) / 10.0).replaceAll("\\.0$", ""); } if (x instanceof Boolean) return ((Boolean)x) ? "Ligado" : "Desligado"; return x == null || x == JSONObject.NULL ? "-" : String.valueOf(x); }
        void renderInbox(JSONObject data) {
            JSONArray notes = data.optJSONArray("notifications"); long now = nowMillis(); float d = activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 34) / 60);
            String key = (notes == null ? "" : notes.toString()) + fit + now / 60000; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView clear = skyHeader("Notificações", 0xff8a94a3); clear.setText("Limpar"); clear.setTextColor(0xff91a8be); clear.setGravity(Gravity.CENTER); clear.setPadding(activity.dp(10), activity.dp(3), activity.dp(10), activity.dp(3)); activity.background(clear, activity.shape(0x12ffffff, 0)); clear.setClickable(true); clear.setContentDescription("Limpar notificações");
            clear.setOnClickListener(new OnClickListener() { public void onClick(View v) { activity.queue("action:{\"kind\":\"inbox-clear\"}"); } });
            LinearLayout.LayoutParams cp = (LinearLayout.LayoutParams)clear.getLayoutParams(); cp.width = -2; cp.weight = 0; ((LinearLayout)clear.getParent()).setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL); // a small chip on the right, not a full-width bar
            if (notes == null || notes.length() == 0) { content.addView(pageText("Nenhuma notificação", 13, 0xff91a8be, false)); return; }
            for (int i = 0; i < Math.min(fit, notes.length()); i++) { JSONObject n = notes.optJSONObject(i); if (n == null) continue; String title = n.optString("title"), text = n.optString("text");
                LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL); activity.background(row, activity.shape(0x09ffffff, 0)); LayoutParams rs = new LayoutParams(-1, -2); rs.topMargin = activity.dp(5); content.addView(row, rs);
                View bar = new View(activity); bar.setBackgroundColor(levelColor(n.optString("level"), 0xff5b6472)); row.addView(bar, new LayoutParams(activity.dp(3), activity.dp(44)));
                LinearLayout col = new LinearLayout(activity); col.setOrientation(VERTICAL); col.setPadding(activity.dp(9), activity.dp(5), activity.dp(9), activity.dp(5)); row.addView(col, new LayoutParams(0, -2, 1));
                LinearLayout head = new LinearLayout(activity); col.addView(head); TextView t1 = pageText(title.length() > 0 ? title : text, 13, 0xffedf5ff, true); t1.setSingleLine(true); t1.setEllipsize(android.text.TextUtils.TruncateAt.END); head.addView(t1, new LayoutParams(0, -2, 1));
                if (n.optLong("at") > 0) { TextView age = pageText(shortAge(now - n.optLong("at")), 11, 0xff5b6472, false); age.setPadding(activity.dp(8), 0, 0, 0); head.addView(age); }
                if (title.length() > 0 && text.length() > 0) { TextView t2 = pageText(text, 12, 0xff91a8be, false); t2.setMaxLines(2); t2.setEllipsize(android.text.TextUtils.TruncateAt.END); col.addView(t2); }
            }
        }
        void renderPush(JSONObject data) {
            String name = options.optString("key", "my-value"); JSONObject pushed = data.optJSONObject("pushed"); JSONObject item = pushed == null ? null : pushed.optJSONObject(name); long now = nowMillis();
            String key = (item == null ? "-" : item.toString()) + options.toString() + box.getHeight() + now / 60000; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            Object raw = item == null || item.isNull("data") ? null : item.opt("data"); JSONObject obj = raw instanceof JSONObject ? (JSONObject)raw : null; JSONArray arr = raw instanceof JSONArray ? (JSONArray)raw : null;
            Object value = obj != null ? first(obj, "value", "state", "status") : arr != null ? null : raw; String sub = obj == null ? null : text(first(obj, "sub", "subtitle", "text", "message")); JSONArray items = obj != null && obj.optJSONArray("items") != null ? obj.optJSONArray("items") : arr;
            if (obj != null && value == null && items == null && sub == null) value = obj.toString();
            String title = options.optString("title", "").length() > 0 ? options.optString("title") : obj != null && text(first(obj, "title", "label", "name")) != null ? text(first(obj, "title", "label", "name")) : name;
            TextView age = skyHeader(title, 0xff8a94a3); if (item != null && item.optLong("at") > 0) age.setText(shortAge(now - item.optLong("at")));
            if (raw == null && items == null) { content.addView(pageText("Sem dados: " + name, 13, 0xff91a8be, false)); TextView hint = pageText("POST /api/push/" + name, 11, 0xff5b6472, false); content.addView(hint); return; }
            String level = levelOf(obj == null ? "" : obj.optString("level"), value); String customColor = obj == null ? "" : obj.optString("color"); int color = customColor.matches("#[0-9a-fA-F]{6}") ? android.graphics.Color.parseColor(customColor) : levelColor(level, colors.get("title", 0xff54dfbd));
            String unit = obj != null && obj.has("unit") ? obj.optString("unit") : options.optString("unit", ""); String style = options.optString("style", "auto"); if (style.equals("auto")) style = items != null ? "list" : "big";
            double progress = obj != null && obj.has("progress") && !obj.isNull("progress") ? (obj.optDouble("progress") > 1 ? obj.optDouble("progress") / 100 : obj.optDouble("progress")) : Double.NaN;
            if (style.equals("list")) {
                float d = activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 34) / 28);
                if (items == null && value != null) { items = new JSONArray(); items.put(value); }
                for (int i = 0; items != null && i < Math.min(fit, items.length()); i++) { Object x = items.opt(i); LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rs = new LayoutParams(-1, activity.dp(26)); rs.topMargin = activity.dp(2); content.addView(row, rs); activity.background(row, activity.shape(0x09ffffff, 0)); row.setPadding(activity.dp(8), 0, activity.dp(8), 0);
                    if (x instanceof JSONObject) { JSONObject xo = (JSONObject)x; Object xv = first(xo, "value", "status"); String l = levelOf(xo.optString("level"), xv); TextView a = pageText(text(first(xo, "label", "title", "name")) == null ? "" : text(first(xo, "label", "title", "name")), 13, 0xffedf5ff, false); a.setSingleLine(true); a.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(a, new LayoutParams(0, -2, 1)); row.addView(pageText(fmtValue(xv), 13, levelColor(l, 0xffedf5ff), true)); }
                    else { TextView a = pageText(fmtValue(x), 13, 0xffedf5ff, false); a.setSingleLine(true); a.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(a, new LayoutParams(0, -2, 1)); } }
            } else if (style.equals("gauge")) {
                double min = obj != null && obj.has("min") ? obj.optDouble("min") : options.optDouble("min", 0), max = obj != null && obj.has("max") ? obj.optDouble("max") : options.optDouble("max", 100); double num = value instanceof Number ? ((Number)value).doubleValue() : Double.NaN; if (Double.isNaN(num) && value != null) try { num = Double.parseDouble(String.valueOf(value)); } catch (NumberFormatException e) { }
                double pct = !Double.isNaN(progress) ? progress * 100 : !Double.isNaN(num) ? (num - min) / (max - min == 0 ? 1 : max - min) * 100 : 0;
                Ring ring = ringIn(content, color); ring.set((float)pct, color, fmtValue(value != null ? value : Math.round(pct)), unit, -1); if (sub != null) { TextView s = pageText(sub, 11, 0xff91a8be, false); s.setGravity(Gravity.CENTER); s.setSingleLine(true); content.addView(s, new LayoutParams(-1, -2)); }
            } else {
                bigValue(value, unit, color); if (sub != null) { TextView s = pageText(sub, 13, 0xff91a8be, false); s.setGravity(Gravity.CENTER); content.addView(s, new LayoutParams(-1, -2)); }
                if (!Double.isNaN(progress)) { LayoutParams bs = new LayoutParams(-1, activity.dp(6)); bs.topMargin = activity.dp(8); content.addView(new Bar(activity, (float)Math.max(0, Math.min(1, progress)), color), bs); }
            }
        }
        void bigValue(Object value, String unit, int color) {
            String v = fmtValue(value); android.text.SpannableString s = new android.text.SpannableString(unit.length() > 0 ? v + " " + unit : v); if (unit.length() > 0) s.setSpan(new android.text.style.RelativeSizeSpan(.4f), v.length(), s.length(), 0);
            TextView big = pageText("", 40, color, false); big.setText(s); big.setTypeface(activity.light()); big.setGravity(Gravity.CENTER); big.setIncludeFontPadding(false); bigText = big; scaleBig(.3f, 26, 64); content.addView(big, new LayoutParams(-1, 0, 1));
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
            TextView sign = activity.text(label.toUpperCase(java.util.Locale.getDefault()), 26, on ? 0xffffffff : 0xff3f4651, true); sign.setGravity(Gravity.CENTER); sign.setSingleLine(true); float h = box.getHeight() / activity.getResources().getDisplayMetrics().density, w = box.getWidth() / activity.getResources().getDisplayMetrics().density; sign.setTextSize(Math.max(14, Math.min(40, Math.min(h * .26f, w / Math.max(4, label.length() * .95f)))));
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); g.setCornerRadius(activity.dp(12)); g.setColor(on ? 0xffdc2626 : 0x00000000); g.setStroke(activity.dp(3), on ? 0xfffca5a5 : 0xff3f4651); activity.background(sign, g); sign.setPadding(activity.dp(14), activity.dp(6), activity.dp(14), activity.dp(6)); content.addView(sign, new LayoutParams(-2, -2));
            TextView sub = pageText(state, 12, on ? 0xfffecaca : 0xff91a8be, false); sub.setGravity(Gravity.CENTER); sub.setSingleLine(true); sub.setEllipsize(android.text.TextUtils.TruncateAt.END); LayoutParams ss = new LayoutParams(-2, -2); ss.topMargin = activity.dp(8); content.addView(sub, ss);
        }
        // ---- wave 6, after the original's W.docker, W.ha, W.mqtt and W.obs: state dots, entity tiles, a values list with actions, LIVE/REC pills
        Button smallButton(String label, int color) { Button b = activity.actionButton(label); b.setTextColor(color); b.setMinHeight(activity.dp(36)); b.setTextSize(13); return b; }
        LinearLayout pill(int radius, int fill, int stroke) { LinearLayout l = new LinearLayout(activity); l.setGravity(Gravity.CENTER_VERTICAL); android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); g.setCornerRadius(activity.dp(radius)); g.setColor(fill); g.setStroke(activity.dp(1), stroke); activity.background(l, g); return l; }
        View dot(int color, int size) { View v = new View(activity); android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); g.setShape(android.graphics.drawable.GradientDrawable.OVAL); g.setColor(color); activity.background(v, g); v.setLayoutParams(new LayoutParams(activity.dp(size), activity.dp(size))); return v; }
        // docker: a row per container with a state dot; a tap opens restart / stop / start when the widget allows control
        String dockerOpen = "";
        void renderDocker(JSONObject data) {
            JSONObject controls = data.optJSONObject("controls"), docker = controls == null ? null : controls.optJSONObject("docker"), snap = docker == null ? null : docker.optJSONObject("snapshot"); final boolean control = docker != null && docker.optBoolean("control");
            String filter = options.optString("filter", "").toLowerCase(java.util.Locale.US); boolean onlyRunning = options.has("stopped") && !options.optBoolean("stopped", true);
            ArrayList<JSONObject> matched = new ArrayList<JSONObject>(), items = new ArrayList<JSONObject>(); JSONArray all = snap == null ? null : snap.optJSONArray("containers");
            if (all != null) for (int i = 0; i < all.length(); i++) { JSONObject c = all.optJSONObject(i); if (c == null) continue; if (filter.length() > 0 && !c.optString("name").toLowerCase(java.util.Locale.US).contains(filter) && !c.optString("project").toLowerCase(java.util.Locale.US).contains(filter)) continue; matched.add(c); }
            int running = 0; for (JSONObject c : matched) if (!onlyRunning || c.optString("state").equals("running")) { items.add(c); if (c.optString("state").equals("running")) running++; }
            float d = activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 34) / 38 - (dockerOpen.length() > 0 ? 1 : 0));
            String key = String.valueOf(docker) + options + dockerOpen + fit; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView count = skyHeader(options.optString("title", "").length() > 0 ? options.optString("title") : "Docker", 0xff38bdf8);
            if (snap == null) { content.addView(pageText("Carregando...", 13, 0xff91a8be, false)); return; }
            if (!snap.optBoolean("available")) { content.addView(pageText(snap.isNull("error") || snap.optString("error").length() == 0 ? "O Docker não está rodando" : snap.optString("error"), 13, 0xff91a8be, false)); return; }
            count.setText(running + "/" + matched.size());
            if (items.isEmpty()) { content.addView(pageText(matched.size() > 0 ? "Nenhum container rodando (" + matched.size() + " parados)" : filter.length() > 0 ? "Nenhum container combina com \"" + options.optString("filter") + "\"" : "Nenhum container", 13, 0xff91a8be, false)); return; }
            for (int i = 0; i < Math.min(fit, items.size()); i++) { final JSONObject c = items.get(i); final String id = c.optString("id"), state = c.optString("state"), health = c.optString("health");
                int color = health.equals("unhealthy") ? 0xffef4444 : state.equals("running") ? (health.equals("starting") ? 0xfff59e0b : 0xff22c55e) : state.equals("restarting") || state.equals("paused") ? 0xfff59e0b : 0xff4b5563;
                LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(activity.dp(6), 0, activity.dp(6), 0); if (id.equals(dockerOpen)) activity.background(row, activity.shape(0x0fffffff, 0)); LayoutParams rs = new LayoutParams(-1, activity.dp(36)); rs.topMargin = activity.dp(2); content.addView(row, rs);
                View dot = dot(color, 8); ((LayoutParams)dot.getLayoutParams()).rightMargin = activity.dp(8); row.addView(dot);
                String sub = join(c.optString("project").length() > 0 ? c.optString("project") : null, c.optString("image").split("@")[0]); android.text.SpannableString label = new android.text.SpannableString(c.optString("name") + "  " + sub);
                label.setSpan(new android.text.style.RelativeSizeSpan(.82f), c.optString("name").length(), label.length(), 0); label.setSpan(new android.text.style.ForegroundColorSpan(0xff91a8be), c.optString("name").length(), label.length(), 0);
                TextView name = pageText("", 14, state.equals("running") ? 0xffedf5ff : 0xff91a8be, false); name.setText(label); name.setSingleLine(true); name.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(name, new LayoutParams(0, -2, 1));
                String stat = state.equals("running") ? (c.isNull("cpu") ? c.optString("status") : String.format(java.util.Locale.US, "%.1f%%", c.optDouble("cpu")) + (c.isNull("mem") ? "" : " · " + c.optString("mem"))) : c.optString("status").replaceAll(" ago$", "");
                TextView st = pageText(stat, 12, 0xff91a8be, false); st.setSingleLine(true); st.setPadding(activity.dp(8), 0, 0, 0); row.addView(st);
                row.setClickable(true); row.setOnClickListener(new OnClickListener() { public void onClick(View v) { if (!control) { Toast.makeText(activity, "Ligue \"Permitir iniciar / parar\" nas opções do widget no PC", Toast.LENGTH_LONG).show(); return; } dockerOpen = id.equals(dockerOpen) ? "" : id; contentKey = ""; if (payload != null) refresh(payload); } });
                if (id.equals(dockerOpen)) { LinearLayout acts = new LinearLayout(activity); acts.setPadding(activity.dp(22), activity.dp(2), activity.dp(6), activity.dp(4)); content.addView(acts, new LayoutParams(-1, -2));
                    String[][] buttons = state.equals("running") ? new String[][] { { "Reiniciar", "restart" }, { "Parar", "stop" } } : new String[][] { { "Iniciar", "start" } };
                    for (final String[] b : buttons) { Button button = smallButton(b[0], b[1].equals("stop") ? 0xfffca5a5 : b[1].equals("start") ? 0xff86efac : 0xffedf5ff); LayoutParams bp = new LayoutParams(0, activity.dp(38), 1); if (acts.getChildCount() > 0) bp.leftMargin = activity.dp(8); acts.addView(button, bp);
                        button.setOnClickListener(new OnClickListener() { public void onClick(View v) { activity.send("docker", id, b[1], null, null); dockerOpen = ""; contentKey = ""; Toast.makeText(activity, c.optString("name") + ": " + (b[1].equals("stop") ? "parando" : b[1].equals("start") ? "iniciando" : "reiniciando"), Toast.LENGTH_SHORT).show(); } }); } }
            }
        }
        // home assistant: a grid of entity tiles with an icon, the name and the state; lit amber when on, a tap switches what may be switched
        final java.util.HashMap<String, Long> haBusy = new java.util.HashMap<String, Long>();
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
            float d = activity.getResources().getDisplayMetrics().density; float wDp = (box.getWidth() - box.getPaddingLeft() - box.getPaddingRight()) / d, hDp = (box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d; boolean titled = options.optString("title", "").length() > 0;
            int cols = Math.max(1, (int)((wDp + 6) / 112)), fitRows = Math.max(1, (int)((hDp - (titled ? 28 : 0) + 6) / 72)); String key = String.valueOf(ha) + options + cols + fitRows + haBusy.keySet(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            if (titled) skyHeader(options.optString("title"), 0xff41bdf5); else if (caption.getContentDescription() == null) caption.setVisibility(GONE);
            if (rows.isEmpty()) { content.addView(pageText("Configure entidades no PC", 13, 0xff91a8be, false)); return; }
            if (ha == null) { content.addView(pageText("Carregando...", 13, 0xff91a8be, false)); return; }
            if (!ha.optBoolean("configured")) { content.addView(pageText(ha.optString("error", "Configure o Home Assistant em Configurações › Geral"), 13, 0xff91a8be, false)); return; }
            LinearLayout line = null; int shown = 0;
            for (int i = 0; i < rows.size() && i < cols * fitRows; i++) { JSONObject row = rows.get(i); final String id = row.optString("id"); JSONObject e = null; if (entities != null) for (int j = 0; j < entities.length(); j++) { JSONObject x = entities.optJSONObject(j); if (x != null && id.equals(x.optString("id"))) { e = x; break; } }
                if (e == null) { e = new JSONObject(); try { e.put("id", id); e.put("state", "unknown"); e.put("name", id); } catch (org.json.JSONException ignored) { } }
                String dom = id.substring(0, id.indexOf('.')), st = e.optString("state"); boolean active = ",on,open,opening,unlocked,playing,home,cleaning,heat,cool,heat_cool,auto,detected,".contains("," + st + ","), canControl = (row.has("control") ? row.optBoolean("control") : options.optBoolean("control")) && ",light,switch,fan,input_boolean,automation,siren,humidifier,group,cover,media_player,lock,scene,script,".contains("," + dom + ",") && !st.equals("unavailable");
                if (i % cols == 0) { line = new LinearLayout(activity); LayoutParams ls = new LayoutParams(-1, activity.dp(66)); ls.topMargin = i == 0 ? 0 : activity.dp(6); content.addView(line, ls); }
                LinearLayout tile = pill(12, active ? 0x24facc15 : 0x0dffffff, active ? 0x59facc15 : 0x12ffffff); tile.setOrientation(VERTICAL); tile.setGravity(Gravity.CENTER_VERTICAL); tile.setPadding(activity.dp(9), activity.dp(5), activity.dp(9), activity.dp(5)); if (st.equals("unavailable") || haBusy.containsKey(id)) tile.setPadding(activity.dp(9), activity.dp(5), activity.dp(9), activity.dp(5));
                int fg = active ? 0xfffde68a : 0xffedf5ff; if (row.optBoolean("showIcon", true)) { android.graphics.drawable.Drawable g = activity.lucide(row.optString("icon", "").length() > 0 ? row.optString("icon") : "lucide:" + haIcon(dom, st, e.optString("deviceClass")), activity.dp(20), active ? 0xfffde68a : 0xffc9d6e2); if (g != null) { android.widget.ImageView iv = new android.widget.ImageView(activity); iv.setImageDrawable(g); tile.addView(iv, new LayoutParams(activity.dp(22), activity.dp(22))); } }
                if (row.optBoolean("showName", true)) { TextView nm = pageText(row.optString("name", "").length() > 0 ? row.optString("name") : e.optString("name", id), 12, 0xff91a8be, false); nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.END); tile.addView(nm); }
                TextView stateText = pageText(haState(e), 15, haBusy.containsKey(id) || st.equals("unavailable") ? 0xff6b7280 : fg, true); stateText.setSingleLine(true); stateText.setEllipsize(android.text.TextUtils.TruncateAt.END); tile.addView(stateText);
                LayoutParams tp = new LayoutParams(0, -1, 1); if (i % cols > 0) tp.leftMargin = activity.dp(6); line.addView(tile, tp);
                if (canControl) { tile.setClickable(true); tile.setOnClickListener(new OnClickListener() { public void onClick(View v) { if (haBusy.containsKey(id)) return; haBusy.put(id, android.os.SystemClock.elapsedRealtime()); activity.send("ha", id, "", null, null); contentKey = ""; if (payload != null) refresh(payload); } }); }
                shown++;
            }
            if (line != null) for (int pad = shown % cols; pad > 0 && pad < cols; pad++) { LayoutParams tp = new LayoutParams(0, -1, 1); tp.leftMargin = activity.dp(6); line.addView(new View(activity), tp); }
            if (!ha.isNull("error") && ha.optString("error").length() > 0) { TextView er = pageText(ha.optString("error"), 12, 0xfff59e0b, false); content.addView(er); }
        }
        // mqtt: the connection, the pushed values it lists and, with control on, its buttons, toggles and sliders (a tap arms, a second one sends)
        String mqArmed = ""; long mqArmedAt; double mqPending = Double.NaN; boolean mqDragging;
        void mqArm(String id) { mqArmed = id; mqArmedAt = android.os.SystemClock.elapsedRealtime(); contentKey = ""; if (payload != null) refresh(payload); }
        void mqSend(JSONObject a, Double value) { mqArmed = ""; mqPending = Double.NaN; activity.sendMqtt(pageId, widget.optString("id"), a.optString("id"), value); contentKey = ""; if (payload != null) refresh(payload); }
        boolean mqOn(Object v) { if (v instanceof JSONObject) v = ((JSONObject)v).opt("value"); if (v instanceof Boolean) return (Boolean)v; if (v instanceof Number) return ((Number)v).doubleValue() != 0; String s = v == null ? "" : String.valueOf(v).toLowerCase(java.util.Locale.US); return s.equals("on") || s.equals("true") || s.equals("1") || s.equals("yes") || s.equals("open") || s.equals("locked"); }
        void renderMqtt(JSONObject data) {
            if (mqDragging) return; if (mqArmed.length() > 0 && android.os.SystemClock.elapsedRealtime() - mqArmedAt > 4000) { mqArmed = ""; mqPending = Double.NaN; contentKey = ""; }
            JSONObject mqtt = data.optJSONObject("mqtt"), pushed = data.optJSONObject("pushed"), layout = data.optJSONObject("layout"); JSONArray defs = layout == null ? null : layout.optJSONArray("mqttActions"); long now = nowMillis();
            String key = String.valueOf(mqtt) + String.valueOf(pushed) + String.valueOf(defs) + options + mqArmed + mqPending + now / 60000; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView last = skyHeader(options.optString("title", "").length() > 0 ? options.optString("title") : "MQTT", 0xff8a94a3); String state = mqtt == null ? "" : mqtt.optString("state", "off");
            if (mqtt != null && !mqtt.isNull("lastMessageAt") && mqtt.optLong("lastMessageAt") > 0) last.setText("há " + shortAge(now - mqtt.optLong("lastMessageAt")).replace("agora", "instantes"));
            LinearLayout line = new LinearLayout(activity); line.setGravity(Gravity.CENTER_VERTICAL); LayoutParams ll = new LayoutParams(-1, -2); ll.topMargin = activity.dp(4); content.addView(line, ll);
            View status = dot(state.equals("connected") ? 0xff22c55e : state.equals("connecting") ? 0xfff59e0b : state.equals("error") ? 0xffef4444 : 0xff6b7280, 10); ((LayoutParams)status.getLayoutParams()).rightMargin = activity.dp(8); line.addView(status);
            String kind = mqtt == null ? "" : mqtt.optString("errorKind"); String text = mqtt == null ? "Carregando..." : state.equals("connected") ? "Conectado" : state.equals("connecting") ? "Conectando..." : state.equals("error") ? (kind.equals("dns") || kind.equals("refused") || kind.equals("timeout") ? "Sem rede até o broker" : kind.equals("tls") ? "Falha de TLS" : kind.equals("auth") ? "Usuário ou senha recusados" : kind.equals("config") ? "Configuração inválida" : "Erro de MQTT") : "Ligue o MQTT em Configurações › Geral › MQTT";
            line.addView(pageText(text, 13, state.equals("connected") ? 0xffedf5ff : 0xff91a8be, false), new LayoutParams(0, -2, 1));
            for (String raw : options.optString("keys", "").split(",")) { String id = raw.trim(); if (id.length() == 0) continue; JSONObject item = pushed == null ? null : pushed.optJSONObject(id); Object v = item == null ? null : item.opt("data"); JSONObject obj = v instanceof JSONObject ? (JSONObject)v : null; Object value = obj != null ? first(obj, "value", "state", "status") : v;
                LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rs = new LayoutParams(-1, -2); rs.topMargin = activity.dp(5); content.addView(row, rs);
                TextView k = pageText(id, 14, 0xff91a8be, false); k.setSingleLine(true); k.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(k, new LayoutParams(0, -2, 1));
                if (value == null) { row.addView(pageText("sem dados", 12, 0xff6b7280, false)); continue; }
                String unit = obj != null && !obj.isNull("unit") ? " " + obj.optString("unit") : ""; row.addView(pageText(fmtValue(value) + unit, 14, levelColor(levelOf(obj == null ? "" : obj.optString("level"), value), 0xffedf5ff), true));
                if (item != null && item.optLong("at") > 0) { TextView age = pageText(shortAge(now - item.optLong("at")), 11, 0xff6b7280, false); age.setPadding(activity.dp(8), 0, 0, 0); row.addView(age); } }
            if (!options.optBoolean("control") || defs == null) return;
            String selected = "," + options.optString("actions", "").replace(" ", "") + ","; for (int i = 0; i < defs.length(); i++) { final JSONObject a = defs.optJSONObject(i); if (a == null || !selected.contains("," + a.optString("id") + ",")) continue; final String id = a.optString("id"); final boolean armed = mqArmed.equals(id), ask = !a.has("askFirst") || a.optBoolean("askFirst");
                String stateKey = a.optString("stateKey", ""); JSONObject item = stateKey.length() == 0 || pushed == null ? null : pushed.optJSONObject(stateKey); Object sv = item == null ? null : item.opt("data");
                LinearLayout row = pill(10, 0x0dffffff, armed ? 0xff38bdf8 : 0x14ffffff); row.setPadding(activity.dp(10), activity.dp(4), activity.dp(10), activity.dp(4)); LayoutParams rs = new LayoutParams(-1, activity.dp(a.optString("kind").equals("slider") ? 50 : 46)); rs.topMargin = activity.dp(6); content.addView(row, rs);
                if (a.optString("kind").equals("slider")) { JSONObject range = a.optJSONObject("range"); final double min = range == null ? 0 : range.optDouble("min", 0), max = range == null ? 100 : range.optDouble("max", 100), step = range == null || range.optDouble("step", 1) <= 0 ? 1 : range.optDouble("step", 1);
                    TextView nm = pageText(a.optString("name", id), 13, 0xff91a8be, false); nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(nm, new LayoutParams(0, -2, 2));
                    final android.widget.SeekBar bar = new android.widget.SeekBar(activity); final int steps = (int)Math.max(1, Math.min(1000, Math.round((max - min) / step))); bar.setMax(steps); double shownValue = !Double.isNaN(mqPending) && armed ? mqPending : sv instanceof JSONObject ? ((JSONObject)sv).optDouble("value", min) : sv instanceof Number ? ((Number)sv).doubleValue() : min; if (Double.isNaN(shownValue)) shownValue = min; bar.setProgress((int)Math.max(0, Math.min(steps, Math.round((shownValue - min) / step)))); row.addView(bar, new LayoutParams(0, -2, 3));
                    final TextView val = pageText(String.format(java.util.Locale.US, step < 1 ? "%.2f" : "%.0f", shownValue), 13, 0xffedf5ff, true); val.setPadding(activity.dp(6), 0, activity.dp(6), 0); row.addView(val);
                    bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() { public void onProgressChanged(android.widget.SeekBar b, int p, boolean user) { if (user) val.setText(String.format(java.util.Locale.US, step < 1 ? "%.2f" : "%.0f", min + p * step)); } public void onStartTrackingTouch(android.widget.SeekBar b) { mqDragging = true; }
                        public void onStopTrackingTouch(android.widget.SeekBar b) { mqDragging = false; double v = min + b.getProgress() * step; if (ask) { mqPending = v; mqArm(id); } else mqSend(a, v); } });
                    if (armed && !Double.isNaN(mqPending)) { Button go = smallButton("Enviar", 0xff06080b); activity.roundButton(go, 0xff38bdf8); go.setMinWidth(activity.dp(64)); row.addView(go, new LayoutParams(-2, activity.dp(34))); go.setOnClickListener(new OnClickListener() { public void onClick(View v) { mqSend(a, mqPending); } }); }
                    continue; }
                boolean toggle = a.optString("kind").equals("toggle"), on = toggle && sv != null && mqOn(sv); TextView nm = pageText(a.optString("name", id), 14, 0xffedf5ff, true); nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(nm, new LayoutParams(0, -2, 1));
                if (toggle && on) activity.background(row, activity.shape(0x2422c55e, 0x8c22c55e)); TextView as = pageText(armed ? "Toque de novo para enviar" : toggle ? (sv == null ? "-" : on ? "Ligado" : "Desligado") : "", 12, armed ? 0xff38bdf8 : on ? 0xff22c55e : 0xff91a8be, false); row.addView(as);
                row.setClickable(true); row.setOnClickListener(new OnClickListener() { public void onClick(View v) { if (ask && !armed) mqArm(id); else mqSend(a, null); } }); }
        }
        // obs: LIVE and REC pills with their timers, the current scene with the mic, and the scenes as buttons
        String obsDur(long ms) { long s = Math.max(0, ms / 1000); return (s >= 3600 ? s / 3600 + ":" : "") + String.format(java.util.Locale.US, "%02d:%02d", s / 60 % 60, s % 60); }
        void renderObsWidget(JSONObject data) {
            JSONObject obs = data.optJSONObject("obs"); long since = Math.max(0, nowMillis() - data.optLong("epochMs", nowMillis())); String key = String.valueOf(obs) + options + (nowMillis() / 1000) + box.getHeight(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView sub = skyHeader("OBS", 0xffa78bfa); if (obs == null) { content.addView(pageText("Carregando...", 13, 0xff91a8be, false)); return; }
            if (!obs.optBoolean("enabled")) { content.addView(pageText("Ligue o OBS em Configurações › Geral", 13, 0xff91a8be, false)); return; }
            if (!obs.optBoolean("connected")) { content.addView(pageText(obs.isNull("error") || obs.optString("error").length() == 0 ? "Conectando..." : obs.optString("error"), 13, 0xff91a8be, false)); return; }
            final boolean control = obs.optBoolean("control"); boolean paused = obs.optBoolean("recordPaused");
            LinearLayout top = new LinearLayout(activity); LayoutParams ts = new LayoutParams(-1, activity.dp(46)); ts.topMargin = activity.dp(6); content.addView(top, ts);
            for (int i = 0; i < 2; i++) { final boolean live = i == 0; boolean on = live ? obs.optBoolean("streaming") : obs.optBoolean("recording"); long ms = live ? obs.optLong("streamMs") : obs.optLong("recordMs"); String label = live ? "LIVE" : paused ? "PAUSADO" : "REC";
                LinearLayout p = pill(12, on ? (live ? 0x33ef4444 : 0x29f43f5e) : 0x0dffffff, on ? (live ? 0x80ef4444 : 0x73f43f5e) : 0x12ffffff); p.setPadding(activity.dp(6), 0, activity.dp(4), 0);
                View led = dot(on ? 0xffef4444 : 0xff3f4651, 10); ((LayoutParams)led.getLayoutParams()).rightMargin = activity.dp(6); p.addView(led); boolean wide = (box.getWidth() - box.getPaddingLeft() - box.getPaddingRight()) / activity.getResources().getDisplayMetrics().density > 300; if (wide) p.addView(pageText(label, 13, on ? 0xffffffff : 0xff91a8be, true), new LayoutParams(0, -2, 1));
                TextView dur = pageText(on ? obsDur(ms + (paused && !live ? 0 : since)) : "off", wide ? 15 : 13, on ? 0xffffffff : 0xff91a8be, false); dur.setSingleLine(true); p.addView(dur, wide ? new LayoutParams(-2, -2) : new LayoutParams(0, -2, 1));
                LayoutParams pp = new LayoutParams(0, -1, 1); if (i > 0) pp.leftMargin = activity.dp(6); top.addView(p, pp); if (control) { p.setClickable(true); p.setOnClickListener(new OnClickListener() { public void onClick(View v) { activity.send("obs", "", live ? "stream" : "record", null, null); } }); } }
            LinearLayout sceneRow = new LinearLayout(activity); sceneRow.setGravity(Gravity.CENTER_VERTICAL); LayoutParams ss = new LayoutParams(-1, -2); ss.topMargin = activity.dp(8); content.addView(sceneRow, ss);
            sceneRow.addView(pageText("Cena", 13, 0xff91a8be, false)); TextView cur = pageText(obs.isNull("scene") ? "-" : obs.optString("scene"), 16, 0xffedf5ff, true); cur.setSingleLine(true); cur.setEllipsize(android.text.TextUtils.TruncateAt.END); cur.setPadding(activity.dp(8), 0, 0, 0); sceneRow.addView(cur, new LayoutParams(0, -2, 1));
            if (!obs.isNull("micMuted")) { boolean muted = obs.optBoolean("micMuted"); android.graphics.drawable.Drawable g = activity.lucide(muted ? "lucide:mic-off" : "lucide:mic", activity.dp(20), muted ? 0xff9ca3af : 0xffedf5ff); if (g != null) { android.widget.ImageView mic = new android.widget.ImageView(activity); mic.setImageDrawable(g); sceneRow.addView(mic, new LayoutParams(activity.dp(26), activity.dp(26))); if (control) { mic.setClickable(true); mic.setOnClickListener(new OnClickListener() { public void onClick(View v) { activity.send("obs", "", "mic", null, null); } }); } } }
            JSONArray scenes = obs.optJSONArray("scenes"); if (options.has("scenes") && !options.optBoolean("scenes", true) || scenes == null) return; float d = activity.getResources().getDisplayMetrics().density; int rowsFit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 130) / 44), cols = Math.max(1, (int)((box.getWidth() - box.getPaddingLeft() - box.getPaddingRight()) / d / 104)); LinearLayout line = null;
            for (int i = 0; i < Math.min(scenes.length(), rowsFit * cols); i++) { final String name = scenes.optString(i); if (i % cols == 0) { line = new LinearLayout(activity); LayoutParams ls = new LayoutParams(-1, activity.dp(38)); ls.topMargin = activity.dp(6); content.addView(line, ls); } boolean now = name.equals(obs.optString("scene"));
                Button b = activity.actionButton(name); b.setTextSize(13); b.setSingleLine(true); b.setEllipsize(android.text.TextUtils.TruncateAt.END); b.setMinHeight(activity.dp(34)); b.setTextColor(0xffedf5ff); if (now) { b.setTypeface(null, android.graphics.Typeface.BOLD); activity.background(b, activity.shape(0x38a78bfa, 0x8ca78bfa)); }
                LayoutParams bp = new LayoutParams(0, -1, 1); if (i % cols > 0) bp.leftMargin = activity.dp(6); line.addView(b, bp); if (control && !now) b.setOnClickListener(new OnClickListener() { public void onClick(View v) { activity.send("obs", name, "scene", null, null); } }); }
        }
        // ---- wave 7, after the original's W.wordclock, W.quote, W['water-intake'], W['meeting-timer'], W.breathe and W.focushistory
        final String[] PT_HOURS = { "doze", "uma", "duas", "três", "quatro", "cinco", "seis", "sete", "oito", "nove", "dez", "onze" };
        String hourWord(int hour) { return PT_HOURS[hour % 12]; }
        String minuteWord(int m) { return m == 5 ? "cinco" : m == 10 ? "dez" : m == 15 ? "quinze" : m == 20 ? "vinte" : m == 25 ? "vinte e cinco" : "meia"; }
        // wordclock: the time in words to the nearest five minutes, the hour in the accent colour, today's date below
        void renderWordClock(JSONObject data) {
            java.util.Calendar c = java.util.Calendar.getInstance(hostZone()); c.setTimeInMillis(nowMillis());
            int total = c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE), r = Math.round(total / 5f) * 5, m = r % 60, hr = r / 60 % 24; boolean exact = r == total, over = total > r;
            String first, hourPart, before = "", after = "";
            if (m == 0) { if (hr == 0 || hr == 12) { hourPart = hr == 0 ? "meia-noite" : "meio-dia"; } else hourPart = hourWord(hr) + (hr % 12 == 1 ? " hora" : " horas"); }
            else if (m <= 30) { hourPart = hourWord(hr); after = " e " + minuteWord(m); }
            else { int next = (hr + 1) % 24; before = minuteWord(60 - m) + " para " + (next == 0 ? "a " : next == 12 ? "o " : next % 12 == 1 ? "a " : "as "); hourPart = next == 0 ? "meia-noite" : next == 12 ? "meio-dia" : hourWord(next); }
            first = (before.length() > 0 ? before : hourPart);
            String lead = exact ? (first.startsWith("uma") || first.startsWith("meio") || first.startsWith("meia-noite") ? "É" : "São") : over ? "Pouco depois de" : "Quase";
            java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("EEEE, d 'de' MMMM", new java.util.Locale("pt", "BR")); fmt.setTimeZone(hostZone()); String date = fmt.format(c.getTime());
            float d = activity.getResources().getDisplayMetrics().density; float side = Math.min(box.getWidth(), box.getHeight()) / d; int mainSize = (int)Math.max(22, Math.min(76, side * .15f));
            String key = lead + before + hourPart + after + date + mainSize; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews(); if (caption.getContentDescription() == null) caption.setVisibility(GONE);
            content.setGravity(Gravity.CENTER_VERTICAL); content.addView(pageText(lead, (int)Math.max(12, Math.min(22, side * .06f)), 0xff91a8be, false), new LayoutParams(-1, -2));
            android.text.SpannableString words = new android.text.SpannableString(before + hourPart + after); int at = before.length(); words.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), at, at + hourPart.length(), 0); words.setSpan(new android.text.style.ForegroundColorSpan(accent), at, at + hourPart.length(), 0);
            TextView main = pageText("", mainSize, 0xffedf5ff, false); main.setText(words); main.setTypeface(activity.light()); content.addView(main, new LayoutParams(-1, -2));
            TextView day = pageText(date, (int)Math.max(11, Math.min(18, side * .05f)), 0xff91a8be, false); LayoutParams ds = new LayoutParams(-1, -2); ds.topMargin = activity.dp(6); content.addView(day, ds);
        }
        // breathe: the ball and its count; one tap starts or stops
        void initBreathe() {
            content.removeAllViews(); if (caption.getContentDescription() == null) caption.setVisibility(GONE);
            content.addView(new Breathe(activity, options.optString("pattern", "box"), accent, activity.getResources().getDisplayMetrics().density), new LayoutParams(-1, 0, 1));
        }
        // quote: one quote from a local list, the same for `minutes`; a tap shows the next
        final String[][] QUOTES = { { "The best way out is always through.", "Robert Frost" }, { "Simplicity is the ultimate sophistication.", "Leonardo da Vinci" }, { "Well begun is half done.", "Aristotle" },
            { "Premature optimization is the root of all evil.", "Donald Knuth" }, { "Talk is cheap. Show me the code.", "Linus Torvalds" }, { "First, solve the problem. Then, write the code.", "John Johnson" },
            { "Programs must be written for people to read.", "Harold Abelson" }, { "Make it work, make it right, make it fast.", "Kent Beck" }, { "Deleted code is debugged code.", "Jeff Sickel" },
            { "Waste no more time arguing what a good man should be. Be one.", "Marcus Aurelius" }, { "What stands in the way becomes the way.", "Marcus Aurelius" }, { "We suffer more often in imagination than in reality.", "Seneca" },
            { "Luck is what happens when preparation meets opportunity.", "Seneca" }, { "Do what you can, with what you have, where you are.", "Theodore Roosevelt" }, { "Nothing in life is to be feared, it is only to be understood.", "Marie Curie" },
            { "Imagination is more important than knowledge.", "Albert Einstein" }, { "Knowledge is power.", "Francis Bacon" }, { "Measure twice, cut once.", "Proverb" }, { "Rome wasn\u2019t built in a day.", "Proverb" },
            { "Drop by drop, a lake is formed.", "Turkish proverb" }, { "Patience is bitter, but its fruit is sweet.", "Proverb" }, { "A journey of a thousand miles begins with a single step.", "Laozi" } };
        int quoteOffset;
        void renderQuote(JSONObject data) {
            ArrayList<String[]> list = new ArrayList<String[]>(); for (String line : options.optString("quotes", "").split("\\n")) { line = line.trim(); if (line.length() == 0) continue; int i = line.lastIndexOf(" \u2014 "); list.add(i > 0 ? new String[] { line.substring(0, i), line.substring(i + 3) } : new String[] { line, "" }); }
            if (list.isEmpty()) for (String[] q : QUOTES) list.add(q);
            long mins = Math.max(1, options.optInt("minutes", 30)); int idx = (int)((nowMillis() / (mins * 60000L) + quoteOffset) % list.size()); String[] q = list.get(idx);
            float d = activity.getResources().getDisplayMetrics().density, h = box.getHeight() / d; float factor = q[0].length() < 40 ? 1.25f : q[0].length() < 80 ? 1f : .8f; int size = (int)Math.max(12, Math.min(26, factor * .075f * h));
            String key = q[0] + q[1] + size; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews(); if (caption.getContentDescription() == null) caption.setVisibility(GONE); content.setGravity(Gravity.CENTER_VERTICAL);
            TextView mark = pageText("\u201C", (int)Math.max(26, Math.min(56, h * .2f)), accent & 0x00ffffff | 0x2e000000, false); mark.setTypeface(android.graphics.Typeface.SERIF); mark.setIncludeFontPadding(false); content.addView(mark, new LayoutParams(-2, -2));
            TextView quote = pageText(q[0], size, 0xffedf5ff, false); quote.setTypeface(android.graphics.Typeface.SERIF, android.graphics.Typeface.ITALIC); content.addView(quote, new LayoutParams(-1, -2));
            if (q[1].length() > 0) { TextView by = pageText("\u2014 " + q[1], (int)Math.max(10, Math.min(14, h * .07f)), 0xff91a8be, false); LayoutParams bs = new LayoutParams(-1, -2); bs.topMargin = activity.dp(4); content.addView(by, bs); }
            if (!insideStack) box.setOnClickListener(new OnClickListener() { public void onClick(View v) { quoteOffset++; contentKey = ""; if (payload != null) refresh(payload); } });
        }
        // water-intake: today's total against the goal, a bar and quick buttons; saved on the tablet, one total per day
        void renderWater(JSONObject data) {
            if (hostEpoch <= 0) return; // the day comes from the PC's clock; before the first payload the tablet's zone would start a new day
            final android.content.SharedPreferences prefs = activity.getSharedPreferences("widgets", 0); final String key = "water:" + pageId + "/" + widget.optString("id"), today = String.valueOf(dayStartOf(nowMillis()));
            final int goal = Math.max(1, Math.min(20000, options.optInt("goalMl", 2000))); long interval = Math.max(0, Math.min(720, options.optInt("reminderMinutes", 0))) * 60000L;
            if (!today.equals(prefs.getString(key + ":day", ""))) prefs.edit().putString(key + ":day", today).putInt(key + ":total", 0).putLong(key + ":due", interval > 0 ? nowMillis() + interval : 0).commit();
            int total = prefs.getInt(key + ":total", 0); long due = prefs.getLong(key + ":due", 0);
            if (interval > 0 && total < goal && due > 0 && nowMillis() >= due) { prefs.edit().putLong(key + ":due", nowMillis() + interval).commit(); Toast.makeText(activity, "Hora de beber água", Toast.LENGTH_LONG).show(); }
            float d = activity.getResources().getDisplayMetrics().density; int h = (int)(box.getHeight() / d);
            String state = total + "/" + goal + "/" + h; if (state.equals(contentKey)) return; contentKey = state; content.removeAllViews();
            final java.text.NumberFormat nf = java.text.NumberFormat.getIntegerInstance(new java.util.Locale("pt", "BR"));
            skyHeader("Água", 0xff38bdf8); TextView totalText = pageText(nf.format(total) + " ml / " + nf.format(goal) + " ml", h < 120 || box.getWidth() / d < 300 ? 15 : 20, 0xffedf5ff, true); content.addView(totalText, new LayoutParams(-1, -2));
            LayoutParams bs = new LayoutParams(-1, activity.dp(8)); bs.topMargin = activity.dp(6); content.addView(new Bar(activity, Math.min(1f, total / (float)goal), 0xff38bdf8), bs);
            LayoutParams rs = new LayoutParams(-1, -2); rs.topMargin = activity.dp(4); content.addView(pageText(nf.format(Math.max(0, goal - total)) + " ml restantes", 11, 0xff91a8be, false), rs);
            if (h < 110) return;
            LinearLayout row = new LinearLayout(activity); LayoutParams ls = new LayoutParams(-1, activity.dp(38)); ls.topMargin = activity.dp(8); content.addView(row, ls);
            final int[] amounts = { 250, 500 };
            for (int i = 0; i < amounts.length; i++) { final int amount = amounts[i]; Button b = smallButton("+" + amount + " ml", 0xffedf5ff); LayoutParams bp = new LayoutParams(0, -1, 1); if (i > 0) bp.leftMargin = activity.dp(6); row.addView(b, bp);
                b.setOnClickListener(new OnClickListener() { public void onClick(View v) { prefs.edit().putInt(key + ":total", prefs.getInt(key + ":total", 0) + amount).putLong(key + ":due", options.optInt("reminderMinutes", 0) > 0 ? nowMillis() + Math.min(720, options.optInt("reminderMinutes", 0)) * 60000L : 0).commit(); contentKey = ""; if (payload != null) refresh(payload); } }); }
        }
        // meeting-timer: elapsed time with start/pause and reset, red once it passes `minutes`
        TextView meetingClock; String meetingKey = "";
        void renderMeetingTimer(JSONObject data) {
            final android.content.SharedPreferences prefs = activity.getSharedPreferences("widgets", 0); final String key = "meeting-timer:" + options.optString("timerId", "default");
            long elapsed = prefs.getLong(key + ":elapsed", 0), started = prefs.getLong(key + ":started", 0); long now = nowMillis(); if (started > now) started = 0; long ms = elapsed + (started > 0 ? now - started : 0); boolean running = started > 0, late = ms >= Math.max(1, options.optInt("minutes", 30)) * 60000L;
            String shape = "mt" + running; if (!shape.equals(contentKey) || meetingClock == null) { contentKey = shape; content.removeAllViews(); skyHeader(options.optString("title", "").length() > 0 ? options.optString("title") : "Timer de reunião", 0xff38bdf8);
                meetingClock = pageText("0:00", 40, 0xffedf5ff, false); meetingClock.setTypeface(activity.light()); meetingClock.setGravity(Gravity.CENTER); meetingClock.setIncludeFontPadding(false); bigText = meetingClock; scaleBig(.3f, 24, 56); content.addView(meetingClock, new LayoutParams(-1, 0, 1));
                LinearLayout row = new LinearLayout(activity); LayoutParams ls = new LayoutParams(-1, activity.dp(38)); content.addView(row, ls);
                Button go = smallButton(running ? "Pausar" : "Iniciar", 0xffedf5ff), reset = smallButton("Zerar", 0xffedf5ff); row.addView(go, new LayoutParams(0, -1, 1)); LayoutParams rp = new LayoutParams(0, -1, 1); rp.leftMargin = activity.dp(6); row.addView(reset, rp);
                go.setOnClickListener(new OnClickListener() { public void onClick(View v) { long t = nowMillis(), e = prefs.getLong(key + ":elapsed", 0), s = prefs.getLong(key + ":started", 0); if (s > 0 && s <= t) prefs.edit().putLong(key + ":elapsed", e + t - s).putLong(key + ":started", 0).commit(); else prefs.edit().putLong(key + ":started", t).commit(); contentKey = ""; if (payload != null) refresh(payload); } });
                reset.setOnClickListener(new OnClickListener() { public void onClick(View v) { prefs.edit().putLong(key + ":elapsed", 0).putLong(key + ":started", 0).commit(); contentKey = ""; if (payload != null) refresh(payload); } }); }
            meetingClock.setText(clock(ms / 1000)); meetingClock.setTextColor(late ? 0xffef4444 : colors.get("text", 0xffeef2f6));
        }
        // focushistory: the last seven days of finished pomodoro focus steps, kept on the tablet
        String focusDay(long ms) { java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US); f.setTimeZone(hostZone()); return f.format(new java.util.Date(ms)); }
        void addFocusMinutes(int minutes) {
            android.content.SharedPreferences prefs = activity.getSharedPreferences("widgets", 0); try { JSONObject h = new JSONObject(prefs.getString("focus-history", "{}")); String k = focusDay(nowMillis()); h.put(k, h.optInt(k, 0) + minutes); prefs.edit().putString("focus-history", h.toString()).commit(); } catch (org.json.JSONException ignored) { }
        }
        void renderFocusHistory(JSONObject data) {
            JSONObject h; try { h = new JSONObject(activity.getSharedPreferences("widgets", 0).getString("focus-history", "{}")); } catch (org.json.JSONException e) { h = new JSONObject(); }
            int[] mins = new int[7]; String[] days = new String[7]; int sum = 0; java.text.SimpleDateFormat wd = new java.text.SimpleDateFormat("EEE", new java.util.Locale("pt", "BR")); wd.setTimeZone(hostZone());
            for (int i = 0; i < 7; i++) { long ms = nowMillis() - (6 - i) * 86400000L; mins[i] = h.optInt(focusDay(ms), 0); sum += mins[i]; days[i] = wd.format(new java.util.Date(ms)).replace(".", ""); if (box.getWidth() / activity.getResources().getDisplayMetrics().density < 300) days[i] = days[i].substring(0, 1).toUpperCase(); }
            StringBuilder b = new StringBuilder(); for (int m : mins) b.append(m).append(','); String key = b.toString() + days[6] + box.getHeight(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView total = skyHeader(box.getWidth() / activity.getResources().getDisplayMetrics().density < 300 ? "Foco" : "Histórico de foco", 0xffef4444); total.setText(sum + " min"); total.setTextColor(colors.get("text", 0xffeef2f6));
            content.addView(new FocusLine(activity, mins, days, 0xffef4444, colors.get("mutedText", 0xff8a94a3), colors.get("text", 0xffeef2f6), activity.getResources().getDisplayMetrics().density), new LayoutParams(-1, 0, 1));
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
        TextView agoSub(TextView sub, long at) { sub.setText(at > 0 ? shortAge(nowMillis() - at) : ""); return sub; }
        // hackernews: rank, title, and score, comments and site
        void renderHackerNews(JSONObject data) {
            JSONObject web = data.optJSONObject("web"), hn = web == null ? null : web.optJSONObject("hn"); JSONArray items = hn == null ? null : hn.optJSONArray("items");
            float d = activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 30) / 40);
            String key = String.valueOf(hn) + fit + nowMillis() / 60000; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView sub = skyHeader("Hacker News", 0xffff6600); if (hn != null) agoSub(sub, hn.optLong("at"));
            if (items == null || items.length() == 0) { content.addView(pageText(hn == null ? "Carregando..." : "Sem notícias agora", 13, 0xff91a8be, false)); return; }
            for (int i = 0; i < Math.min(fit, items.length()); i++) { JSONObject it = items.optJSONObject(i); if (it == null) continue;
                LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rs = new LayoutParams(-1, activity.dp(38)); rs.topMargin = activity.dp(2); content.addView(row, rs);
                TextView rank = pageText(String.valueOf(i + 1), 13, 0xffff6600, true); rank.setMinWidth(activity.dp(22)); row.addView(rank);
                LinearLayout text = new LinearLayout(activity); text.setOrientation(VERTICAL); row.addView(text, new LayoutParams(0, -2, 1));
                TextView title = pageText(it.optString("t"), 14, 0xffedf5ff, false); title.setSingleLine(true); title.setEllipsize(android.text.TextUtils.TruncateAt.END); text.addView(title);
                TextView meta = pageText("\u25B2 " + it.optInt("s") + " \u00B7 " + it.optInt("c") + " comentários \u00B7 " + it.optString("h"), 11, 0xff91a8be, false); meta.setSingleLine(true); meta.setEllipsize(android.text.TextUtils.TruncateAt.END); text.addView(meta); }
        }
        // exchange and crypto: a row per symbol with price, change and a small line
        void fxRows(JSONObject entry, int count) {
            JSONArray rows = entry == null ? null : entry.optJSONArray("rows"); boolean narrow = box.getWidth() / activity.getResources().getDisplayMetrics().density < 260; float density = activity.getResources().getDisplayMetrics().density;
            if (rows == null || rows.length() == 0) { content.addView(pageText(entry == null ? "Carregando..." : "Cotações indisponíveis", 13, 0xff91a8be, false)); return; }
            for (int i = 0; i < Math.min(count, rows.length()); i++) { JSONObject r = rows.optJSONObject(i); if (r == null) continue; boolean hasPct = !r.isNull("p"); double pct = r.optDouble("p", 0); int color = pct >= 0 ? 0xff22c55e : 0xffef4444;
                LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rs = new LayoutParams(-1, activity.dp(34)); rs.topMargin = activity.dp(2); content.addView(row, rs);
                TextView name = pageText(r.optString("s"), 14, 0xffedf5ff, true); name.setMinWidth(activity.dp(narrow ? 44 : 56)); row.addView(name);
                TextView value = pageText(num(r.optDouble("v")), 14, 0xffedf5ff, false); value.setSingleLine(true); row.addView(value, new LayoutParams(0, -2, 1));
                if (!narrow) { TextView chg = pageText(hasPct ? (pct >= 0 ? "\u25B2 " : "\u25BC ") + String.format(new java.util.Locale("pt", "BR"), "%.2f%%", Math.abs(pct)) : "\u2014", 12, hasPct ? color : 0xff91a8be, true); chg.setGravity(Gravity.RIGHT); chg.setPadding(activity.dp(6), 0, activity.dp(6), 0); row.addView(chg); }
                JSONArray s = r.optJSONArray("series"); if (s != null && s.length() > 1) { float[] series = new float[s.length()]; for (int j = 0; j < series.length; j++) series[j] = (float)s.optDouble(j, 0); row.addView(new MiniLine(activity, series, color, density), new LayoutParams(activity.dp(narrow ? 44 : 64), activity.dp(22))); } }
        }
        void renderExchange(JSONObject data) {
            String base = options.optString("base", "EUR").toUpperCase(java.util.Locale.US); if (base.length() == 0) base = "EUR"; ArrayList<String> syms = optionLines("symbols", new String[] { "TRY", "USD", "GBP" }); StringBuilder k = new StringBuilder("fx:" + base + ":");
            for (int i = 0; i < Math.min(8, syms.size()); i++) k.append(i > 0 ? "," : "").append(syms.get(i).toUpperCase(java.util.Locale.US));
            JSONObject web = data.optJSONObject("web"), entry = web == null ? null : web.optJSONObject(k.toString()); float d = activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 30) / 36);
            String key = String.valueOf(entry) + fit + box.getWidth(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView sub = skyHeader("1 " + base, 0xff38bdf8); if (entry != null && entry.optString("date").length() > 0) sub.setText("BCE \u00B7 " + entry.optString("date")); fxRows(entry, fit);
        }
        void renderCrypto(JSONObject data) {
            String currency = options.optString("currency", "usd").toLowerCase(java.util.Locale.US); if (currency.length() == 0) currency = "usd"; ArrayList<String> coins = optionLines("coins", new String[] { "bitcoin", "ethereum", "solana" }); StringBuilder k = new StringBuilder("cg:" + currency + ":");
            for (int i = 0; i < Math.min(8, coins.size()); i++) k.append(i > 0 ? "," : "").append(coins.get(i).toLowerCase(java.util.Locale.US));
            JSONObject web = data.optJSONObject("web"), entry = web == null ? null : web.optJSONObject(k.toString()); float d = activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 30) / 36);
            String key = String.valueOf(entry) + fit + box.getWidth(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView sub = skyHeader("Cripto", 0xfff59e0b); sub.setText(currency.toUpperCase(java.util.Locale.US) + " \u00B7 24 h \u00B7 7 d"); fxRows(entry, fit);
        }
        // stocks (list mode): name, price, change in percent and points, the whole row in the up or down colour
        void renderStocks(JSONObject data) {
            JSONObject st = data.optJSONObject("stocks"); JSONArray quotes = st == null ? null : st.optJSONArray("quotes"); boolean greenUp = "green-up".equals(options.optString("colours")); int up = greenUp ? 0xff22c55e : 0xffef4444, down = greenUp ? 0xffef4444 : 0xff22c55e;
            float d = activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 30) / 34);
            String key = String.valueOf(st) + fit + greenUp; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView sub = skyHeader("Ações", 0xff38bdf8); if (quotes != null && quotes.length() > 0) sub.setText(!st.isNull("error") ? "Dados podem estar desatualizados" : "");
            if (quotes == null || quotes.length() == 0) { content.addView(pageText(st == null || st.length() == 0 ? "Carregando..." : "Cotações indisponíveis", 13, 0xff91a8be, false)); return; }
            for (int i = 0; i < Math.min(fit, quotes.length()); i++) { JSONObject q = quotes.optJSONObject(i); if (q == null) continue; double pct = q.optDouble("changePct"), chg = q.optDouble("change"); int color = pct > 0 ? up : pct < 0 ? down : 0xff91a8be;
                LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rs = new LayoutParams(-1, activity.dp(32)); rs.topMargin = activity.dp(2); content.addView(row, rs);
                String name = q.optString("englishName").length() > 0 ? q.optString("englishName") : q.optString("name").length() > 0 ? q.optString("name") : q.optString("code");
                TextView n = pageText(name, 14, color, true); n.setSingleLine(true); n.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(n, new LayoutParams(0, -2, 1));
                TextView price = pageText(num(q.optDouble("price")), 14, color, false); price.setGravity(Gravity.RIGHT); price.setPadding(activity.dp(8), 0, 0, 0); row.addView(price);
                TextView p = pageText((pct > 0 ? "+" : "") + String.format(java.util.Locale.US, "%.2f%%", pct), 13, color, true); p.setGravity(Gravity.RIGHT); p.setMinWidth(activity.dp(64)); row.addView(p);
                if (box.getWidth() / d >= 300) { TextView c = pageText((chg > 0 ? "+" : "") + String.format(java.util.Locale.US, "%.2f", chg), 12, color, false); c.setGravity(Gravity.RIGHT); c.setMinWidth(activity.dp(50)); row.addView(c); } }
        }
        // feeds: headlines from the PC's RSS list; a tap opens one on the PC when the widget allows it, and it stops looking unread
        boolean feedRead(String id) { return ("," + activity.getSharedPreferences("widgets", 0).getString("feeds-read", "") + ",").contains("," + id + ","); }
        void markFeedRead(String id) {
            android.content.SharedPreferences prefs = activity.getSharedPreferences("widgets", 0); String[] ids = prefs.getString("feeds-read", "").split(","); StringBuilder b = new StringBuilder(); int from = Math.max(0, ids.length - 499);
            for (int i = from; i < ids.length; i++) if (ids[i].length() > 0 && !ids[i].equals(id)) b.append(ids[i]).append(','); prefs.edit().putString("feeds-read", b.append(id).toString()).commit();
        }
        void renderFeeds(JSONObject data) {
            final JSONObject fd = data.optJSONObject("feeds"); JSONArray all = fd == null ? null : fd.optJSONArray("items"); String only = options.optString("feed", "").trim().toLowerCase(java.util.Locale.getDefault()), cat = options.optString("category", "").trim().toLowerCase(java.util.Locale.getDefault());
            boolean showSource = options.optBoolean("showSource", true), showTime = options.optBoolean("showTime", true); int lines = options.optInt("lines", 1); lines = lines == 2 || lines == 3 ? lines : 1; final boolean canOpen = options.optBoolean("open") && fd != null && fd.optBoolean("canOpen");
            ArrayList<JSONObject> items = new ArrayList<JSONObject>(); if (all != null) for (int i = 0; i < all.length() && items.size() < 60; i++) { JSONObject it = all.optJSONObject(i); if (it == null) continue; if (only.length() > 0 && !it.optString("source").toLowerCase(java.util.Locale.getDefault()).equals(only)) continue; if (cat.length() > 0 && !it.optString("category").toLowerCase(java.util.Locale.getDefault()).equals(cat)) continue; items.add(it); }
            String key = items.toString() + canOpen + lines + showSource + showTime + nowMillis() / 60000 + box.getWidth(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            JSONArray errors = fd == null ? null : fd.optJSONArray("errors"); String title = options.has("title") && !options.isNull("title") ? options.optString("title") : "Notícias"; if (title.length() > 0) { TextView sub = skyHeader(title, 0xfff59e0b); if (errors != null && errors.length() > 0) sub.setText("!"); } else if (caption.getContentDescription() == null) caption.setVisibility(GONE);
            if (fd == null || fd.length() == 0) { content.addView(pageText("Carregando...", 13, 0xff91a8be, false)); return; }
            if (items.isEmpty()) { content.addView(pageText(errors != null && errors.length() > 0 ? errors.optString(0) : all != null && all.length() > 0 ? "Nenhuma notícia deste feed" : "Adicione feeds nas configurações do PC", 13, 0xff91a8be, false)); return; }
            long now = nowMillis();
            for (final JSONObject it : items) { final String id = it.optString("id"); final boolean link = it.optBoolean("openable") && canOpen, read = feedRead(id);
                LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(activity.dp(8), activity.dp(5), activity.dp(8), activity.dp(5)); if (link && !read) activity.background(row, activity.shape(0x1af59e0b, 0)); LayoutParams rs = new LayoutParams(-1, -2); rs.topMargin = activity.dp(3); content.addView(row, rs);
                LinearLayout text = new LinearLayout(activity); text.setOrientation(VERTICAL); row.addView(text, new LayoutParams(0, -2, 1));
                TextView t = pageText(it.optString("title"), 14, link && read ? 0xff91a8be : 0xffedf5ff, false); if (lines == 1) t.setSingleLine(true); else t.setMaxLines(lines); t.setEllipsize(android.text.TextUtils.TruncateAt.END); text.addView(t);
                StringBuilder meta = new StringBuilder(); if (showSource && it.optString("source").length() > 0) meta.append(it.optString("source")); if (showTime && it.optLong("published") > 0) meta.append(meta.length() > 0 ? " \u00B7 " : "").append(shortAge(now - it.optLong("published")));
                if (meta.length() > 0) { TextView m = pageText(meta.toString(), 11, 0xff91a8be, false); m.setSingleLine(true); m.setEllipsize(android.text.TextUtils.TruncateAt.END); text.addView(m); }
                if (it.optBoolean("openable")) { row.setClickable(true); row.setOnClickListener(new OnClickListener() { public void onClick(View v) {
                    if (!canOpen) { Toast.makeText(activity, "Ative \"Abrir no PC\" nas opções do widget", Toast.LENGTH_LONG).show(); return; }
                    activity.send("feeds", id, "open", null, null); markFeedRead(id); Toast.makeText(activity, "Abrindo no PC", Toast.LENGTH_SHORT).show(); contentKey = ""; if (payload != null) refresh(payload); } }); } }
        }
        // ---- wave 9, after the original's W.command, W.rules, W.chargecare, W.pcswitch and W.apps. The app console is not drawn yet.
        String hostName(JSONObject data) { Object h = data.opt("host"); return h instanceof JSONObject ? ((JSONObject)h).optString("name", ((JSONObject)h).optString("hostname", "")) : h == null || h == JSONObject.NULL ? "" : String.valueOf(h); }
        void renderApps(JSONObject data) {
            String key = "apps" + box.getHeight(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            skyHeader(options.optString("title", "").length() > 0 ? options.optString("title") : "Apps", 0xff38bdf8); content.addView(pageText("A lista de apps só existe no macOS por enquanto", 13, 0xff91a8be, false));
        }
        void renderPcSwitch(JSONObject data) {
            String name = hostName(data); String key = "pcs" + name + box.getHeight(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            if (options.optString("title", "x").length() > 0) skyHeader(options.optString("title", "").length() > 0 ? options.optString("title") : "Computadores", 0xff38bdf8);
            LinearLayout pc = pill(10, 0x1438bdf8, 0x8038bdf8); pc.setPadding(activity.dp(12), 0, activity.dp(12), 0); LayoutParams ps = new LayoutParams(-1, activity.dp(40)); ps.topMargin = activity.dp(6); content.addView(pc, ps);
            pc.addView(pageText(name.length() > 0 ? name : "Este computador", 14, 0xffedf5ff, true), new LayoutParams(0, -2, 1)); ((TextView)pc.getChildAt(0)).setSingleLine(true); ((TextView)pc.getChildAt(0)).setEllipsize(android.text.TextUtils.TruncateAt.END);
            content.addView(pageText("Cabo USB conectado: o painel usa este computador", 11, 0xff91a8be, false), new LayoutParams(-1, -2));
        }
        // command: the output of a command the PC runs (the agent keeps it fresh); a tap runs it now
        void renderCommand(JSONObject data) {
            JSONObject all = data.optJSONObject("commands"), res = all == null ? null : all.optJSONObject(pageId + "/" + widget.optString("id")); long at = res == null ? 0 : res.optLong("at");
            String key = String.valueOf(res) + nowMillis() / 1000 + box.getHeight(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            skyHeader(options.optString("title", "").length() > 0 ? options.optString("title") : "Comando", 0xff38bdf8);
            String out = res == null ? "…" : res.optString("output"); if (res != null && out.length() == 0) out = res.optBoolean("running") ? "Executando..." : "Sem saída"; boolean big = res != null && out.length() <= 14 && out.indexOf('\n') < 0 && out.length() > 0;
            TextView text = pageText(out, big ? 34 : 12, res != null && !res.optBoolean("ok", true) ? 0xfff87171 : 0xffedf5ff, big); text.setTypeface(big ? activity.light() : android.graphics.Typeface.MONOSPACE); if (big) text.setGravity(Gravity.CENTER); content.addView(text, new LayoutParams(-1, 0, 1));
            if (res != null && at > 0) { TextView foot = pageText((res.optBoolean("running") ? "atualizando · " : "") + shortAge(nowMillis() - at) + (res.optDouble("durationMs") > 0 ? " · " + Math.round(res.optDouble("durationMs")) + " ms" : ""), 11, 0xff91a8be, false); content.addView(foot, new LayoutParams(-1, -2)); }
            if (!insideStack) box.setOnClickListener(new OnClickListener() { public void onClick(View v) { activity.send("command", pageId + "/" + widget.optString("id"), "run", null, null); } });
        }
        // rules: the PC's automation rules, the ones that hold now first, and a button that pauses them all for an hour
        void renderRules(JSONObject data) {
            JSONObject rules = data.optJSONObject("rules"); JSONArray list = rules == null ? null : rules.optJSONArray("list"), active = rules == null ? null : rules.optJSONArray("active"); long until = rules == null || rules.isNull("pausedUntil") ? 0 : rules.optLong("pausedUntil"); final boolean paused = until > nowMillis();
            float d = activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 80) / 34);
            String key = String.valueOf(rules) + paused + fit; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            LinearLayout head = new LinearLayout(activity); head.setGravity(Gravity.CENTER_VERTICAL); if (caption.getContentDescription() == null) caption.setVisibility(GONE); content.addView(head, new LayoutParams(-1, -2));
            TextView title = pageText((options.optString("title", "").length() > 0 ? options.optString("title") : "Regras").toUpperCase(java.util.Locale.getDefault()), 11, colors.get("title", 0xff22c55e), true); head.addView(title, new LayoutParams(0, -2, 1));
            if (rules == null) { content.addView(pageText("Carregando...", 13, 0xff91a8be, false)); return; }
            TextView pause = pageText(paused ? "Retomar" : "Pausar 1 h", 12, 0xffedf5ff, true); pause.setPadding(activity.dp(10), activity.dp(4), activity.dp(10), activity.dp(4)); activity.background(pause, activity.shape(0x14ffffff, 0)); pause.setClickable(true); head.addView(pause);
            pause.setOnClickListener(new OnClickListener() { public void onClick(View v) { activity.send("rules", "", paused ? "resume" : "pause", null, null); } });
            if (list == null || list.length() == 0) { content.addView(pageText("Adicione regras nas configurações do PC", 12, 0xff91a8be, false)); return; }
            if (paused) { java.text.SimpleDateFormat hm = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()); hm.setTimeZone(hostZone()); content.addView(pageText("Pausadas até " + hm.format(new java.util.Date(until)), 11, 0xfff59e0b, false), new LayoutParams(-1, -2)); }
            java.util.HashSet<String> on = new java.util.HashSet<String>(); if (active != null) for (int j = 0; j < active.length(); j++) on.add(active.optString(j));
            ArrayList<JSONObject> sorted = new ArrayList<JSONObject>(), rest = new ArrayList<JSONObject>();
            for (int i = 0; i < list.length(); i++) { JSONObject r = list.optJSONObject(i); if (r == null) continue; if (on.contains(r.optString("id"))) sorted.add(r); else rest.add(r); }
            sorted.addAll(rest);
            for (int i = 0; i < Math.min(fit, sorted.size()); i++) { JSONObject r = sorted.get(i); boolean lit = on.contains(r.optString("id")) && !paused;
                LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(activity.dp(8), 0, activity.dp(8), 0); activity.background(row, activity.shape(lit ? 0x1a22c55e : 0x09ffffff, 0)); LayoutParams rs = new LayoutParams(-1, activity.dp(30)); rs.topMargin = activity.dp(4); content.addView(row, rs);
                TextView name = pageText(r.optString("name").length() > 0 ? r.optString("name") : r.optString("when"), 14, lit ? 0xffedf5ff : 0xff91a8be, false); name.setSingleLine(true); name.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(name, new LayoutParams(0, -2, 1));
                row.addView(dot(lit ? 0xff22c55e : 0xff3f4651, 8)); }
        }
        // chargecare: this tablet's battery with the charge guard's band from the PC's settings
        Ring careRing; TextView careText;
        void renderChargeCare(JSONObject data) {
            JSONObject ch = data.optJSONObject("charge"); boolean enabled = ch != null && ch.optBoolean("enabled"); int min = ch == null ? 50 : ch.optInt("min", 50), max = ch == null ? 80 : ch.optInt("max", 80);
            android.content.Intent b = activity.registerReceiver(null, new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)); if (b == null) return;
            int level = b.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) * 100 / Math.max(1, b.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100)); boolean plugged = b.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0; float temp = b.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
            if (careRing == null) { content.removeAllViews(); skyHeader("Cuidado da bateria", 0xff22c55e); careRing = ringIn(content, 0xff22c55e); careText = pageText("", 11, 0xff91a8be, false); careText.setGravity(Gravity.CENTER); content.addView(careText, new LayoutParams(-1, -2)); }
            int color = level <= 20 ? 0xffef4444 : enabled && level > max ? 0xfff59e0b : plugged ? 0xff22c55e : accent;
            careRing.band(enabled ? min : -1, enabled ? max : -1); careRing.set(Math.max(0, level), color, level < 0 ? "—" : String.valueOf(level), level < 0 ? "" : "%", -1);
            careText.setText(!enabled ? "Cuidado desligado" + (temp > 0 ? " · " + Math.round(temp) + "°C" : "") : plugged ? "Carrega até " + max + "%" + (level >= max ? " · desliga logo" : "") : "Volta a carregar em " + min + "%");
        }
        // ---- wave 10a, after the original's W['llama-swap'], W.lyrics and W.spectrum. Lyrics lines are not tappable (no seek) and the spectrum has no album colours.
        // llama-swap: the router's loaded models, the requests in flight (their seconds keep running here between polls), today's totals and the speed
        String llsRaw = ""; long llsAt;
        String llsTok(JSONObject d, String name) { if (d.isNull(name)) return "—"; double n = d.optDouble(name); return n >= 1e6 ? String.format(java.util.Locale.US, "%.1fM", n / 1e6) : n >= 1e3 ? String.format(java.util.Locale.US, "%.1fk", n / 1e3) : String.valueOf(Math.round(n)); }
        void renderLlamaSwap(JSONObject data) {
            JSONObject d = data.optJSONObject("llamaswap"); long tickAt = android.os.SystemClock.elapsedRealtime(); String raw = String.valueOf(d); if (!raw.equals(llsRaw)) { llsRaw = raw; llsAt = tickAt; }
            JSONArray reqs = d == null ? null : d.optJSONArray("inflightRequests"); int n = d == null ? 0 : d.optInt("inflight"); long plus = tickAt - llsAt;
            String key = raw + (reqs != null && reqs.length() > 0 ? plus / 1000 : 0) + "|" + nowMillis() / 60000 + "|" + box.getHeight(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            LinearLayout head = new LinearLayout(activity); head.setGravity(Gravity.CENTER_VERTICAL); content.addView(head, new LayoutParams(-1, -2));
            head.addView(pageText("LLAMA-SWAP", 11, colors.get("title", 0xff7d9c85), true), new LayoutParams(0, -2, 1));
            boolean up = d != null && d.optBoolean("connected");
            if (up) { View st = dot(n > 0 ? 0xfff59e0b : 0xff10b981, 7); ((LayoutParams)st.getLayoutParams()).rightMargin = activity.dp(6); head.addView(st); head.addView(pageText(d.optString("version", ""), 11, 0xff91a8be, false)); }
            if (d == null || d.length() == 0) { content.addView(pageText("Carregando...", 13, 0xff91a8be, false)); return; }
            if (!d.optBoolean("configured", true)) { content.addView(pageText("Defina o endereço do servidor nas configurações do PC", 12, 0xff91a8be, false)); return; }
            if (!up) { content.addView(pageText(d.optString("error", "").length() > 0 ? "llama-swap está offline" : "Carregando...", 13, 0xff91a8be, false)); return; }
            JSONArray models = d.optJSONArray("loadedModels");
            for (int i = 0; models != null && i < models.length(); i++) { TextView m = pageText(models.optString(i), 13, 0xffedf5ff, true); m.setSingleLine(true); m.setEllipsize(android.text.TextUtils.TruncateAt.END); content.addView(m, new LayoutParams(-1, -2)); }
            ArrayList<JSONObject> list = new ArrayList<JSONObject>(); for (int i = 0; reqs != null && i < reqs.length(); i++) { JSONObject r = reqs.optJSONObject(i); if (r != null) list.add(r); }
            java.util.Collections.sort(list, new java.util.Comparator<JSONObject>() { public int compare(JSONObject a, JSONObject b) { return b.optLong("elapsedMs") > a.optLong("elapsedMs") ? 1 : b.optLong("elapsedMs") < a.optLong("elapsedMs") ? -1 : 0; } });
            LinearLayout hero = new LinearLayout(activity); hero.setGravity(Gravity.CENTER_VERTICAL); LayoutParams hs = new LayoutParams(-1, -2); hs.topMargin = activity.dp(6); content.addView(hero, hs);
            hero.addView(pageText("Em andamento", 12, 0xff91a8be, true), new LayoutParams(0, -2, 1)); hero.addView(pageText(String.valueOf(n), 26, 0xffedf5ff, true));
            if (!list.isEmpty()) { TextView oldest = pageText("  " + (list.get(0).optLong("elapsedMs") + plus) / 1000 + "s", 12, 0xff91a8be, true); hero.addView(oldest); }
            for (int i = 0; i < Math.min(3, list.size()); i++) { JSONObject r = list.get(i);
                LinearLayout row = new LinearLayout(activity); content.addView(row, new LayoutParams(-1, -2));
                TextView name = pageText(r.optString("model", r.optString("id")), 12, 0xffedf5ff, false); name.setSingleLine(true); name.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(name, new LayoutParams(0, -2, 1));
                row.addView(pageText((r.optLong("elapsedMs") + plus) / 1000 + "s", 12, 0xff91a8be, true)); }
            if (n > 3) content.addView(pageText("+" + (n - 3), 11, 0xff91a8be, true), new LayoutParams(-1, -2));
            content.addView(new View(activity), new LayoutParams(-1, 0, 1));
            LinearLayout today = new LinearLayout(activity); content.addView(today, new LayoutParams(-1, -2));
            today.addView(pageText("Hoje", 12, 0xff91a8be, false), new LayoutParams(0, -2, 1)); today.addView(pageText((d.isNull("todayRequests") ? "—" : String.valueOf(d.optInt("todayRequests"))) + " req · " + llsTok(d, "todayInputTokens") + " ent / " + llsTok(d, "todayOutputTokens") + " saí", 12, 0xffedf5ff, false));
            LinearLayout foot = new LinearLayout(activity); LayoutParams fs = new LayoutParams(-1, -2); fs.topMargin = activity.dp(6); content.addView(foot, fs);
            LinearLayout speed = new LinearLayout(activity); speed.setOrientation(LinearLayout.VERTICAL); speed.addView(pageText("VELOCIDADE", 10, 0xff91a8be, true)); speed.addView(pageText(d.isNull("genTps") ? "—" : String.format(java.util.Locale.US, "%.1f tok/s", d.optDouble("genTps")), 16, 0xffedf5ff, true)); foot.addView(speed, new LayoutParams(0, -2, 1));
            LinearLayout lastReq = new LinearLayout(activity); lastReq.setOrientation(LinearLayout.VERTICAL); lastReq.addView(pageText("ÚLTIMA REQUISIÇÃO", 10, 0xff91a8be, true));
            String age = d.isNull("lastRequestAt") ? "—" : shortAge(nowMillis() - d.optLong("lastRequestAt")); lastReq.addView(pageText(age.equals("agora") || age.equals("—") ? age : age + " atrás", 12, 0xffedf5ff, true)); foot.addView(lastReq, new LayoutParams(0, -2, 1));
        }
        // lyrics: the words of the song on the PC, the line being sung lit and kept in the middle. The bridge asks the agent (LRCLIB) and the tablet only draws; the position runs here between the bridge's samples.
        android.widget.ScrollView lyScroll; LinearLayout lyList; TextView lyNote; String lyKey = "", lyTrack = ""; final ArrayList<TextView> lyRows = new ArrayList<TextView>(); long[] lyTimes = new long[0]; int lyShown = -2; long lySample = -1, lySampleAt;
        void initLyrics() {
            content.removeAllViews(); LinearLayout head = new LinearLayout(activity); head.setGravity(Gravity.CENTER_VERTICAL); content.addView(head, new LayoutParams(-1, -2));
            head.addView(pageText((options.optString("title", "").length() > 0 ? options.optString("title") : "Letras").toUpperCase(java.util.Locale.getDefault()), 11, colors.get("title", 0xffa78bfa), true), new LayoutParams(0, -2, 1)); head.addView(pageText("LRCLIB", 9, 0xff91a8be, false));
            lyNote = pageText("", 12, 0xff91a8be, false); lyNote.setGravity(Gravity.CENTER); content.addView(lyNote, new LayoutParams(-1, -2));
            lyScroll = new android.widget.ScrollView(activity); lyScroll.setVerticalScrollBarEnabled(false); lyList = new LinearLayout(activity); lyList.setOrientation(LinearLayout.VERTICAL); lyScroll.addView(lyList, new android.widget.FrameLayout.LayoutParams(-1, -2)); content.addView(lyScroll, new LayoutParams(-1, 0, 1));
        }
        void lyricsNote(String text) { lyList.removeAllViews(); lyRows.clear(); lyTimes = new long[0]; lyScroll.setVisibility(GONE); lyNote.setText(text); lyNote.setVisibility(VISIBLE); lyNote.setLayoutParams(new LayoutParams(-1, -2)); }
        int lyOffset(String app) {
            int general = Math.max(-5000, Math.min(5000, options.optInt("offset", 0))); JSONArray per = options.optJSONArray("playerOffsets");
            for (int i = 0; per != null && i < per.length(); i++) { String s = per.optString(i); int at = s.lastIndexOf('='); if (at < 1 || !s.substring(0, at).trim().equalsIgnoreCase(app.trim())) continue; try { return Math.max(-5000, Math.min(5000, Integer.parseInt(s.substring(at + 1).trim()))); } catch (NumberFormatException blank) { /* "Spotify=" keeps the general offset */ } }
            return general;
        }
        void renderLyrics(JSONObject data) {
            if (lyList == null) return;
            if (box.getHeight() > 0) { int want = Math.max(activity.dp(60), box.getHeight() - box.getPaddingTop() - box.getPaddingBottom() - activity.dp(34)); if (lyScroll.getLayoutParams() == null || lyScroll.getLayoutParams().height != want) lyScroll.setLayoutParams(new LayoutParams(-1, want)); } // the card sits in a scroller, so a weight would not bound the list
            JSONObject ly = data.optJSONObject("lyrics"), m = ly == null ? null : ly.optJSONObject("media"), items = ly == null ? null : ly.optJSONObject("items"), res = items == null ? null : items.optJSONObject(pageId + "/" + widget.optString("id"));
            String status = res == null ? "loading" : res.optString("status", "loading"), plain = res == null ? "" : res.optString("plain", ""); JSONArray lines = res == null ? null : res.optJSONArray("lines"); int count = lines == null ? 0 : lines.length();
            boolean timed = count > 0 && m != null && m.optLong("durMs") > 0, instrumental = res != null && res.optBoolean("instrumental");
            String key = status + "|" + (res == null ? "" : res.optString("title") + "|" + res.optString("artist")) + "|" + count + "|" + plain.length() + "|" + timed + "|" + instrumental + "|" + box.getHeight(); if (!key.equals(lyKey)) { lyKey = key; lyShown = -2;
                if (!status.equals("ok")) lyricsNote(status.equals("off") ? "Ative \"Buscar letras no LRCLIB\" neste widget nas configurações do PC" : status.equals("idle") ? "Nada tocando" : status.equals("notfound") ? "Letra não encontrada" : status.equals("error") ? "Não foi possível buscar a letra" : "Buscando letras...");
                else if (instrumental && count == 0) lyricsNote("Faixa instrumental");
                else if (count == 0 && plain.trim().length() == 0) lyricsNote("Letra não encontrada");
                else { lyList.removeAllViews(); lyRows.clear(); lyScroll.setVisibility(VISIBLE); lyScroll.scrollTo(0, 0); int pad = timed ? box.getHeight() / 2 : 0; lyList.setPadding(0, pad, 0, pad);
                    float hdp = box.getHeight() / activity.getResources().getDisplayMetrics().density; int size = timed ? (int)Math.max(14, Math.min(24, hdp * .09)) : 14; lyTimes = new long[timed ? count : 0];
                    if (count > 0) for (int i = 0; i < count; i++) { JSONArray l = lines.optJSONArray(i); String text = l == null ? "" : l.optString(1, ""); if (timed && l != null) lyTimes[i] = l.optLong(0);
                        TextView row = pageText(text.length() > 0 ? text : timed ? "..." : " ", size, timed ? 0x52ffffff : 0xffedf5ff, timed); row.setPadding(0, activity.dp(3), 0, activity.dp(3)); lyList.addView(row, new LayoutParams(-1, -2)); lyRows.add(row); }
                    else { String[] all = plain.split("\n"); for (int i = 0; i < all.length; i++) { TextView row = pageText(all[i].trim().length() > 0 ? all[i].trim() : " ", size, 0xffedf5ff, false); lyList.addView(row, new LayoutParams(-1, -2)); } }
                    lyNote.setText(timed ? "" : count > 0 ? "Sem posição do player: a letra não acompanha a música" : "Letra sem tempo"); lyNote.setVisibility(timed ? GONE : VISIBLE); lyNote.setLayoutParams(new LayoutParams(-1, -2)); } }
            if (timed && lyRows.size() > 0) followLyrics(m);
        }
        void followLyrics(JSONObject m) {
            long now = android.os.SystemClock.elapsedRealtime(), pos = m.optLong("posMs"); String track = m.optString("app") + "|" + m.optString("title") + "|" + m.optLong("durMs"); if (pos != lySample || !track.equals(lyTrack)) { lySample = pos; lySampleAt = now; lyTrack = track; }
            long at = pos + (m.optBoolean("playing") ? now - lySampleAt : 0) + lyOffset(m.optString("app")); int idx = -1; for (int i = lyTimes.length - 1; i >= 0; i--) if (lyTimes[i] <= at) { idx = i; break; }
            if (idx == lyShown) return; lyShown = idx;
            for (int i = 0; i < lyRows.size(); i++) lyRows.get(i).setTextColor(i == idx ? colors.get("text", 0xffeef2f6) : i < idx ? 0x33ffffff : 0x52ffffff);
            final TextView row = lyRows.get(Math.max(0, idx)); lyScroll.post(new Runnable() { public void run() { if (row.getHeight() == 0) { lyShown = -2; return; } lyScroll.smoothScrollTo(0, Math.max(0, row.getTop() - lyScroll.getHeight() / 2 + row.getHeight() / 2)); } });
        }
        // spectrum: LED bars of the sound the PC plays. The bridge polls the agent about 5 times a second and the bars animate the fall between frames; a frame is fed straight to the bars (see spectrumFrame in LayoutPanel)
        SpectrumBars specBars; TextView specMsg;
        void initSpectrum() {
            content.removeAllViews(); if (options.optString("title", "").length() > 0) skyHeader(options.optString("title"), 0xff2dd4bf);
            int color = 0xff2dd4bf; try { color = android.graphics.Color.parseColor(options.optString("color", "#2dd4bf")); } catch (IllegalArgumentException ignored) { }
            specBars = new SpectrumBars(activity, (int)Math.round(options.optDouble("bars", 24)), options.optString("style", "classic"), color, options.optBoolean("segments", true), options.optBoolean("peaks", true), options.optString("falloff", "normal"), activity.getResources().getDisplayMetrics().density);
            content.addView(specBars, new LayoutParams(-1, 0, 1)); specMsg = pageText("Aguardando áudio...", 12, 0xff91a8be, false); specMsg.setGravity(Gravity.CENTER); content.addView(specMsg, new LayoutParams(-1, -2));
        }
        void feedSpectrum(JSONObject s) {
            if (type.equals("stack")) { if (stackChild != null) stackChild.feedSpectrum(s); return; }
            if (specBars == null) return; JSONArray b = s == null ? null : s.optJSONArray("b"); if (b != null) specBars.feed(b);
            specMsg.setText(s != null && !s.optBoolean("shown", true) ? "Salve a página para ver o espectro" : s != null && !s.optBoolean("active", true) ? "Captura de áudio indisponível" : "Aguardando áudio..."); specMsg.setVisibility(b == null || !s.optBoolean("shown", true) || !s.optBoolean("active", true) ? VISIBLE : GONE);
        }
        void renderSpectrum(JSONObject data) { feedSpectrum(data.optJSONObject("spectrum")); }
        // ---- wave 10b, after the original's W.discord, W['discord-bar'], W.steam, W['steam-activity'] and W['steam-library'].
        // Images (avatars, covers, server icons) are not sent to the tablet: a coloured circle or square with the initial stands in.
        final java.util.HashSet<String> dcOpen = new java.util.HashSet<String>(); String slArmed = "";
        int rowsFit(int chromeDp, int rowDp) { float d = activity.getResources().getDisplayMetrics().density; return Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - chromeDp) / rowDp); }
        TextView ellipsized(TextView t) { t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END); return t; }
        int nameColor(String name) { int h = 7; for (int i = 0; i < name.length(); i++) h = h * 31 + name.charAt(i); return android.graphics.Color.HSVToColor(new float[] { (h & 0x7fffffff) % 360, 0.45f, 0.72f }); }
        String firstLetter(String name) { String s = name.trim(); return s.length() == 0 ? "?" : new String(Character.toChars(s.codePointAt(0))).toUpperCase(java.util.Locale.getDefault()); }
        // a round avatar: the initial on a colour taken from the name; ring > 0 draws a 2 dp ring of that colour (who is speaking, who is playing)
        void addAvatar(LinearLayout row, String name, int sizeDp, int ring) {
            TextView v = pageText(firstLetter(name), sizeDp >= 30 ? 14 : 11, 0xff06080b, true); v.setGravity(Gravity.CENTER);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); g.setShape(android.graphics.drawable.GradientDrawable.OVAL); g.setColor(nameColor(name)); if (ring != 0) g.setStroke(activity.dp(2), ring); activity.background(v, g);
            LayoutParams ls = new LayoutParams(activity.dp(sizeDp), activity.dp(sizeDp)); ls.rightMargin = activity.dp(8); row.addView(v, ls);
        }
        // "agora" / "h\u00e1 3 min" for something that happened ms ago
        String agoText(long ms) { String age = shortAge(ms); return age.equals("agora") ? "agora" : "h\u00e1 " + age; }
        void gone(String text) { content.addView(pageText(text, 13, 0xff91a8be, false)); }
        void rerender() { contentKey = ""; if (payload != null) refresh(payload); }

        // discord: the voice channel you are in, who is there, mute / deafen / input mode / leave, the voice channels to join and notifications
        boolean dcCan(JSONObject dc, String op) {
            JSONArray ops = dc.optJSONArray("ops"); if (ops == null || !options.optBoolean("control")) return false;
            for (int i = 0; i < ops.length(); i++) if (op.equals(ops.optString(i))) return true;
            return false;
        }
        View dcButton(String icon, String fallback, boolean on, boolean enabled, final String op) {
            int fg = !enabled ? 0xff5b6472 : on ? 0xfff87171 : 0xffedf5ff;
            LinearLayout b = pill(10, on ? 0x33ef4444 : 0x14ffffff, on ? 0x80ef4444 : 0x1fffffff); b.setGravity(Gravity.CENTER);
            android.graphics.drawable.Drawable g = activity.lucide(icon, activity.dp(18), fg);
            if (g != null) { android.widget.ImageView iv = new android.widget.ImageView(activity); iv.setImageDrawable(g); b.addView(iv, new LayoutParams(activity.dp(18), activity.dp(18))); } else b.addView(pageText(fallback, 12, fg, true));
            b.setContentDescription(op);
            if (enabled) b.setOnClickListener(new OnClickListener() { public void onClick(View v) { activity.send("discord", "", op, null, null); } });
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
            LinearLayout top = new LinearLayout(activity); top.setGravity(Gravity.CENTER_VERTICAL); content.addView(top, new LayoutParams(-1, activity.dp(42)));
            LinearLayout names = new LinearLayout(activity); names.setOrientation(VERTICAL); top.addView(names, new LayoutParams(0, -2, 1));
            names.addView(ellipsized(pageText(inCall ? dc.optString("channelName") : "Fora de canal", 15, 0xffedf5ff, true)));
            if (dc.optString("channelKind").length() > 0) names.addView(ellipsized(pageText(dc.optString("channelKind"), 11, 0xff91a8be, false)));
            String[][] buttons = { { "mute", "lucide:mic-off", "M" }, { "deafen", "lucide:headphone-off", "S" }, { "inputmode", "lucide:hand", "PTT" }, { "leave", "lucide:phone-off", "X" } };
            for (int i = 0; i < buttons.length; i++) {
                String op = buttons[i][0]; if (op.equals("inputmode") && mode.length() == 0 || op.equals("leave") && !inCall) continue;
                boolean on = op.equals("mute") ? dc.optBoolean("muted") : op.equals("deafen") ? dc.optBoolean("deafened") : op.equals("inputmode") && mode.equals("PUSH_TO_TALK");
                String icon = op.equals("mute") && !on ? "lucide:mic" : op.equals("deafen") && !on ? "lucide:headphones" : op.equals("leave") ? "lucide:phone-off" : buttons[i][1];
                LayoutParams bs = new LayoutParams(activity.dp(38), activity.dp(36)); bs.leftMargin = activity.dp(6); top.addView(dcButton(icon, buttons[i][2], on, dcCan(dc, op), op), bs);
            }
            if (mode.equals("PUSH_TO_TALK") && !dc.optBoolean("pttKey")) content.addView(pageText("Pressione para falar sem tecla definida: ningu\u00e9m ouve voc\u00ea", 11, 0xfff59e0b, false), new LayoutParams(-1, -2));
            int left = fit; JSONArray members = dc.optJSONArray("members");
            if (inCall && members != null) {
                int shown = Math.min(members.length(), Math.max(1, left / 2));
                for (int i = 0; i < shown; i++) { JSONObject m = members.optJSONObject(i); if (m == null) continue; boolean deaf = m.optBoolean("deafened"), mute = m.optBoolean("muted");
                    LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rs = new LayoutParams(-1, activity.dp(30)); rs.topMargin = activity.dp(2); content.addView(row, rs);
                    addAvatar(row, m.optString("name"), 24, m.optBoolean("speaking") ? 0xff22c55e : 0);
                    row.addView(ellipsized(pageText(m.optString("name"), 14, deaf || mute ? 0xff91a8be : 0xffedf5ff, false)), new LayoutParams(0, -2, 1));
                    if (deaf || mute) row.addView(pageText(deaf ? "surdo" : "mudo", 11, 0xfff87171, false)); }
                left -= shown + (members.length() > shown ? 1 : 0);
                if (members.length() > shown) content.addView(pageText("+" + (members.length() - shown), 11, 0xff91a8be, false), new LayoutParams(-1, -2));
            }
            JSONArray channels = dc.optJSONArray("channels");
            if (options.optBoolean("channels", true) && channels != null && channels.length() > 0 && left > 0) {
                java.util.LinkedHashMap<String, ArrayList<JSONObject>> servers = new java.util.LinkedHashMap<String, ArrayList<JSONObject>>();
                for (int i = 0; i < channels.length(); i++) { JSONObject c = channels.optJSONObject(i); if (c == null) continue; String gid = c.optString("guildId").length() > 0 ? c.optString("guildId") : c.optString("guild"); if (!servers.containsKey(gid)) servers.put(gid, new ArrayList<JSONObject>()); servers.get(gid).add(c); }
                for (java.util.Map.Entry<String, ArrayList<JSONObject>> e : servers.entrySet()) {
                    if (left <= 0) break; final String gid = e.getKey(); ArrayList<JSONObject> list = e.getValue(); boolean hasHere = false; for (JSONObject c : list) if (c.optString("id").equals(here)) hasHere = true;
                    final boolean open = dcOpen.contains("o:" + gid) || hasHere && !dcOpen.contains("c:" + gid); String gname = list.get(0).optString("guild").length() > 0 ? list.get(0).optString("guild") : "Outro servidor";
                    LinearLayout head = new LinearLayout(activity); head.setGravity(Gravity.CENTER_VERTICAL); head.setPadding(activity.dp(6), 0, activity.dp(6), 0); activity.background(head, activity.shape(hasHere ? 0x1a5865f2 : 0x09ffffff, 0)); LayoutParams hs = new LayoutParams(-1, activity.dp(30)); hs.topMargin = activity.dp(3); content.addView(head, hs); left--;
                    addAvatar(head, gname, 24, 0); head.addView(ellipsized(pageText(gname, 13, 0xffedf5ff, true)), new LayoutParams(0, -2, 1)); head.addView(pageText(list.size() + (list.size() == 1 ? " canal" : " canais") + (open ? "  \u25B2" : "  \u25BC"), 11, 0xff91a8be, false));
                    head.setOnClickListener(new OnClickListener() { public void onClick(View v) { if (open) { dcOpen.remove("o:" + gid); dcOpen.add("c:" + gid); } else { dcOpen.add("o:" + gid); dcOpen.remove("c:" + gid); } rerender(); } });
                    if (!open) continue;
                    for (JSONObject c : list) { if (left <= 0) break; final String id = c.optString("id"); boolean cur = id.equals(here); boolean canJoin = dcCan(dc, "join") && !cur;
                        LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(activity.dp(18), 0, activity.dp(6), 0); LayoutParams rs = new LayoutParams(-1, activity.dp(28)); content.addView(row, rs); left--;
                        row.addView(ellipsized(pageText(c.optString("name"), 13, cur ? 0xff22c55e : canJoin ? 0xffedf5ff : 0xff91a8be, cur)), new LayoutParams(0, -2, 1));
                        JSONArray people = c.optJSONArray("people"); if (people != null && people.length() > 0) row.addView(pageText(String.valueOf(people.length()), 11, 0xff91a8be, false));
                        if (canJoin) row.setOnClickListener(new OnClickListener() { public void onClick(View v) { activity.send("discord", id, "join", null, null); } }); }
                }
            }
            JSONArray notes = dc.optJSONArray("notifications");
            if (options.optBoolean("notifications", true) && notes != null && notes.length() > 0 && left > 0) {
                for (int i = 0; i < Math.min(Math.min(3, left), notes.length()); i++) { JSONObject n = notes.optJSONObject(i); if (n == null) continue;
                    LinearLayout line = new LinearLayout(activity); line.setOrientation(VERTICAL); line.setPadding(activity.dp(8), activity.dp(2), activity.dp(8), activity.dp(2)); activity.background(line, activity.shape(0x09ffffff, 0)); LayoutParams ls = new LayoutParams(-1, -2); ls.topMargin = activity.dp(3); content.addView(line, ls);
                    line.addView(ellipsized(pageText(n.optString("title"), 12, 0xffedf5ff, true))); line.addView(ellipsized(pageText(n.optString("body"), 11, 0xff91a8be, false))); }
            }
        }
        // discord-bar: the channel you are in as a bar; it hides while you are in none (unless "autoHide" is off)
        void renderDiscordBar(JSONObject data) {
            JSONObject dc = data.optJSONObject("discord"); final String here = dc == null ? "" : dc.optString("channelId"); boolean ready = dc != null && dc.optBoolean("enabled") && dc.optBoolean("connected"), inCall = ready && here.length() > 0;
            boolean hide = dc != null && dc.length() > 0 && !inCall && options.optBoolean("autoHide", true) && !insideStack; box.setVisibility(hide ? View.INVISIBLE : View.VISIBLE);
            float d = activity.getResources().getDisplayMetrics().density; boolean wide = box.getWidth() / d >= 300; boolean control = options.optBoolean("control");
            String key = String.valueOf(dc) + wide + control + hide; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews(); if (hide) return;
            if (!inCall) { gone(dc == null || dc.length() == 0 ? "Carregando..." : !dc.optBoolean("enabled") ? "Ative o Discord em Configura\u00e7\u00f5es > Geral no PC" : !dc.optBoolean("connected") ? (dc.optString("error").length() > 0 ? dc.optString("error") : "Conectando...") : "Fora de canal"); return; }
            String guild = ""; JSONArray channels = dc.optJSONArray("channels"); if (channels != null) for (int i = 0; i < channels.length(); i++) { JSONObject c = channels.optJSONObject(i); if (c != null && here.equals(c.optString("id"))) guild = c.optString("guild"); }
            LinearLayout bar = new LinearLayout(activity); bar.setGravity(Gravity.CENTER_VERTICAL); content.addView(bar, new LayoutParams(-1, -1));
            LinearLayout names = new LinearLayout(activity); names.setOrientation(VERTICAL); bar.addView(names, new LayoutParams(0, -2, 1));
            names.addView(ellipsized(pageText(dc.optString("channelName"), 15, 0xffedf5ff, true))); if (guild.length() > 0) names.addView(ellipsized(pageText(guild, 11, 0xff91a8be, false)));
            JSONArray members = dc.optJSONArray("members");
            if (wide && members != null) { LinearLayout stack = new LinearLayout(activity); stack.setGravity(Gravity.CENTER_VERTICAL);
                for (int i = 0; i < Math.min(5, members.length()); i++) { JSONObject m = members.optJSONObject(i); if (m != null) addAvatar(stack, m.optString("name"), 26, m.optBoolean("speaking") ? 0xff22c55e : 0); }
                if (members.length() > 5) stack.addView(pageText("+" + (members.length() - 5), 11, 0xff91a8be, false)); bar.addView(stack, new LayoutParams(-2, -2)); }
            String[][] buttons = { { "mute", "M" }, { "deafen", "S" }, { "leave", "X" } };
            for (int i = 0; i < buttons.length; i++) { String op = buttons[i][0]; boolean on = op.equals("mute") ? dc.optBoolean("muted") : op.equals("deafen") && dc.optBoolean("deafened");
                String icon = op.equals("mute") ? (on ? "lucide:mic-off" : "lucide:mic") : op.equals("deafen") ? (on ? "lucide:headphone-off" : "lucide:headphones") : "lucide:phone-off";
                LayoutParams bs = new LayoutParams(activity.dp(38), activity.dp(36)); bs.leftMargin = activity.dp(6); bar.addView(dcButton(icon, buttons[i][1], on, dcCan(dc, op), op), bs); }
        }

        // steam: friends' presence; a coloured circle with the initial stands in for the avatar
        String steamLabel(JSONObject f) {
            String game = f.optString("game"); int st = f.optInt("state", -1); long off = f.optLong("lastLogoff");
            if (game.length() > 0) return "Jogando " + game;
            if (st > 0) { switch (st) { case 1: return "Online"; case 2: return "Ocupado"; case 3: return "Ausente"; case 4: return "Soneca"; case 5: return "Quer trocar"; case 6: return "Quer jogar"; default: return "Online"; } }
            if (off > 0) { String age = agoText(nowMillis() - off * 1000L); return age.equals("agora") ? "Visto agora" : "Visto " + age; }
            return st == 0 ? "Offline" : "?";
        }
        void renderSteam(JSONObject data) {
            JSONObject st = data.optJSONObject("steam"); boolean offline = options.optBoolean("offline"); int fit = rowsFit(60, 36);
            String key = String.valueOf(st) + offline + fit + nowMillis() / 60000; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView sub = skyHeader("Steam", 0xff66c0f4); JSONArray all = st == null ? null : st.optJSONArray("friends");
            if (st == null || st.length() == 0) { gone("Carregando..."); return; }
            if (!st.optBoolean("enabled")) { gone("Ative o Steam em Configura\u00e7\u00f5es > Geral no PC"); return; }
            if (!st.optBoolean("connected") && (all == null || all.length() == 0)) { gone(st.optString("error").length() > 0 ? st.optString("error") : "Conectando..."); return; }
            sub.setText(st.optInt("online") + "/" + st.optInt("total") + " online");
            if (st.optString("error").length() > 0) content.addView(pageText(st.optString("error"), 11, 0xfff59e0b, false), new LayoutParams(-1, -2));
            ArrayList<JSONObject> friends = new ArrayList<JSONObject>(); if (all != null) for (int i = 0; i < all.length(); i++) { JSONObject f = all.optJSONObject(i); if (f != null && (offline || f.optInt("state", -1) > 0)) friends.add(f); }
            java.util.Collections.sort(friends, new java.util.Comparator<JSONObject>() { public int compare(JSONObject a, JSONObject b) { int ga = a.optString("game").length() > 0 ? 0 : 1, gb = b.optString("game").length() > 0 ? 0 : 1; return ga != gb ? ga - gb : a.optString("name").compareToIgnoreCase(b.optString("name")); } });
            if (st.optInt("total") == 0) { gone("Nenhum amigo encontrado"); return; }
            if (all == null || all.length() == 0) { gone("Nenhum amigo vis\u00edvel"); return; }
            if (friends.isEmpty()) { gone("Ningu\u00e9m online agora"); return; }
            for (int i = 0; i < Math.min(fit, friends.size()); i++) { JSONObject f = friends.get(i); boolean playing = f.optString("game").length() > 0, online = f.optInt("state", -1) > 0; int tone = playing ? 0xff90ba3c : online ? 0xff66c0f4 : 0xff6b7280;
                LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rs = new LayoutParams(-1, activity.dp(36)); rs.topMargin = activity.dp(2); content.addView(row, rs);
                addAvatar(row, f.optString("name"), 28, tone);
                LinearLayout text = new LinearLayout(activity); text.setOrientation(VERTICAL); row.addView(text, new LayoutParams(0, -2, 1));
                text.addView(ellipsized(pageText(f.optString("name"), 14, online ? 0xffedf5ff : 0xff91a8be, false))); text.addView(ellipsized(pageText(steamLabel(f), 11, playing ? 0xff90ba3c : 0xff91a8be, false))); }
        }
        // steam-activity: a short history of friends coming online, going offline and starting games
        void renderSteamActivity(JSONObject data) {
            JSONObject st = data.optJSONObject("steam"); int fit = rowsFit(60, 36); String key = String.valueOf(st) + fit + nowMillis() / 60000; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView sub = skyHeader("Atividade Steam", 0xff66c0f4); JSONArray events = st == null ? null : st.optJSONArray("activity");
            if (st == null || st.length() == 0) { gone("Carregando..."); return; }
            if (!st.optBoolean("enabled")) { gone("Ative o Steam em Configura\u00e7\u00f5es > Geral no PC"); return; }
            if (!st.optBoolean("connected") && (events == null || events.length() == 0)) { gone(st.optString("error").length() > 0 ? st.optString("error") : "Conectando..."); return; }
            sub.setText(String.valueOf(events == null ? 0 : events.length()));
            if (st.optString("error").length() > 0) content.addView(pageText(st.optString("error"), 11, 0xfff59e0b, false), new LayoutParams(-1, -2));
            if (events == null || events.length() == 0) { gone("Sem atividade recente"); return; }
            for (int i = 0; i < Math.min(fit, events.length()); i++) { JSONObject e = events.optJSONObject(i); if (e == null) continue; String kind = e.optString("kind"); long at = e.optLong("at");
                LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rs = new LayoutParams(-1, activity.dp(36)); rs.topMargin = activity.dp(2); content.addView(row, rs);
                addAvatar(row, e.optString("name"), 28, kind.equals("playing") ? 0xff90ba3c : 0);
                LinearLayout text = new LinearLayout(activity); text.setOrientation(VERTICAL); row.addView(text, new LayoutParams(0, -2, 1));
                text.addView(ellipsized(pageText(e.optString("name").length() > 0 ? e.optString("name") : "Usu\u00e1rio", 14, 0xffedf5ff, true)));
                text.addView(ellipsized(pageText(kind.equals("playing") ? "Jogando " + e.optString("game") : kind.equals("offline") ? "Ficou offline" : "Ficou online", 11, 0xff91a8be, false)));
                if (at > 0) row.addView(pageText(agoText(nowMillis() - at), 11, 0xff91a8be, false)); }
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
                LinearLayout row = new LinearLayout(activity); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(activity.dp(6), 0, activity.dp(6), 0); activity.background(row, activity.shape(armed ? 0x2266c0f4 : isRunning ? 0x1a22c55e : 0x09ffffff, 0)); LayoutParams rs = new LayoutParams(-1, activity.dp(42)); rs.topMargin = activity.dp(3); content.addView(row, rs);
                String[] words = name.trim().split("[\\s:._\\-\u2013]+"); String ini = firstLetter(words[0]) + (words.length > 1 && words[1].length() > 0 ? firstLetter(words[1]) : "");
                TextView cover = pageText(ini, 12, 0xff06080b, true); cover.setGravity(Gravity.CENTER); activity.background(cover, activity.shape(nameColor(name), 0)); LayoutParams cs = new LayoutParams(activity.dp(32), activity.dp(32)); cs.rightMargin = activity.dp(8); row.addView(cover, cs);
                LinearLayout text = new LinearLayout(activity); text.setOrientation(VERTICAL); row.addView(text, new LayoutParams(0, -2, 1));
                text.addView(ellipsized(pageText(name, 14, 0xffedf5ff, isRunning)));
                if (status.length() > 0) text.addView(ellipsized(pageText(status, 11, isRunning ? 0xff22c55e : 0xff91a8be, false)));
                if (progress) { LayoutParams bs = new LayoutParams(-1, activity.dp(4)); bs.topMargin = activity.dp(2); text.addView(new Bar(activity, (float)Math.max(0, Math.min(1, g.optDouble("progress", 0))), 0xff66c0f4), bs); }
                row.setOnClickListener(new OnClickListener() { public void onClick(View v) {
                    if (!canLaunch) { android.widget.Toast.makeText(activity, "Ative \"Permitir que o painel inicie jogos\" no widget", android.widget.Toast.LENGTH_SHORT).show(); return; }
                    if (isRunning) { android.widget.Toast.makeText(activity, name + " j\u00e1 est\u00e1 em execu\u00e7\u00e3o", android.widget.Toast.LENGTH_SHORT).show(); return; }
                    if (!confirm || id.equals(slArmed)) { slArmed = ""; android.widget.Toast.makeText(activity, "Iniciando " + name, android.widget.Toast.LENGTH_SHORT).show(); activity.send("steam-launch", pageId + "/" + widget.optString("id") + "#" + id, "start", null, null); rerender(); return; }
                    slArmed = id; rerender(); box.postDelayed(new Runnable() { public void run() { if (id.equals(slArmed)) { slArmed = ""; rerender(); } } }, 4000);
                } });
            }
        }
        // ---- wave 10 part C, after the original's W.guba and W.hadash. The Home Assistant dashboard is a web page the tablet cannot show, so hadash only says so.
        // guba: the latest posts of the East Money stock forum for the widget's code; the bridge fetches them (the tablet never goes online)
        void renderGuba(JSONObject data) {
            String code = options.optString("code", "002317").trim(); if (code.length() == 0) code = "002317"; int count = Math.max(1, Math.min(15, options.optInt("count", 10)));
            JSONObject all = data.optJSONObject("guba"), g = all == null ? null : all.optJSONObject(code); JSONArray posts = g == null ? null : g.optJSONArray("posts");
            float d = activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 30) / 40);
            String key = code + count + String.valueOf(g) + fit + nowMillis() / 60000; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView sub = skyHeader("Fórum de ações · " + code, 0xff38bdf8);
            if (!code.matches("[0-9]{6}")) { content.addView(pageText("Código de ação inválido", 13, 0xff91a8be, false)); return; }
            if (posts == null || posts.length() == 0) { content.addView(pageText(g != null && g.optBoolean("failed") ? "Fórum indisponível agora" : "Carregando...", 13, 0xff91a8be, false)); return; }
            long at = g.optLong("updated"); String time = at > 0 ? new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(new java.util.Date(at)) : "";
            sub.setText(g.optBoolean("stale") ? (time.length() > 0 ? time + " · " : "") + "desatualizado" : time);
            for (int i = 0; i < Math.min(Math.min(fit, count), posts.length()); i++) { JSONObject p = posts.optJSONObject(i); if (p == null) continue;
                LinearLayout row = new LinearLayout(activity); row.setOrientation(VERTICAL); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rs = new LayoutParams(-1, activity.dp(38)); rs.topMargin = activity.dp(2); content.addView(row, rs);
                TextView title = pageText(p.optString("title"), 14, 0xffedf5ff, false); title.setSingleLine(true); title.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(title);
                String when = p.optString("time"); when = when.length() >= 16 ? when.substring(5, 16) : when; // "11-23 22:35"
                String author = p.optString("author"); if (author.length() > 10) author = author.substring(0, 10);
                TextView meta = pageText(author + " · " + when + " · " + p.optInt("reads") + " leituras · " + p.optInt("comments") + " comentários", 11, 0xff91a8be, false); meta.setSingleLine(true); meta.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(meta); }
        }
        // hadash: the original opens the Home Assistant web dashboard in a frame, which Android 2.3 cannot do; the entities themselves are the "ha" widget
        void renderHaDash(JSONObject data) {
            String path = options.optString("dashboard", "").trim(); if (path.length() == 0) path = "lovelace"; if (path.length() > 40) path = path.substring(0, 40);
            String key = "hadash" + path + box.getHeight(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            skyHeader("Home Assistant", 0xff38bdf8);
            content.addView(pageText("O painel \"" + path + "\" é uma página web e não abre neste tablet", 13, 0xffedf5ff, false), new LayoutParams(-1, -2));
            content.addView(pageText("Para ver e controlar entidades, use o widget de entidades do Home Assistant", 12, 0xff91a8be, false), new LayoutParams(-1, -2));
        }
        // ---- wave 11, after the original's W.image and W.photos: the bridge downloads and shrinks the picture, the tablet decodes one small JPEG. camera and dictate need APIs Android 2.3 lacks.
        android.widget.ImageView picView; android.graphics.Bitmap picBitmap; String picKey = "", picNote = ""; TextView picText;
        void showPicture(String b64, String key, boolean contain, String caption, String message, boolean fade) {
            int h = Math.max(activity.dp(40), box.getHeight() - box.getPaddingTop() - box.getPaddingBottom() - (caption != null && caption.length() > 0 ? activity.dp(22) : 0));
            if (picView == null) { content.removeAllViews(); picView = new android.widget.ImageView(activity); picView.setAdjustViewBounds(false); content.addView(picView, new LayoutParams(-1, h)); picText = pageText("", 13, 0xff91a8be, false); picText.setGravity(Gravity.CENTER); content.addView(picText, new LayoutParams(-1, -2)); }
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
            skyHeader(what, 0xff91a8be); content.addView(pageText("Indisponível no Android 2.3: este aparelho não tem a API necessária", 13, 0xff91a8be, false));
        }
        void editNote() {
            final android.widget.EditText input = new android.widget.EditText(activity); input.setMinLines(3); input.setText(options.optString("text", "")); input.setFilters(new android.text.InputFilter[] { new android.text.InputFilter.LengthFilter(500) });
            JSONObject layout = payload.optJSONObject("layout"); final String version = layout == null ? "" : layout.optString("version", "");
            new AlertDialog.Builder(activity).setTitle("Nota").setView(input).setPositiveButton("Salvar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int which) { activity.sendNote(pageId, widget.optString("id"), input.getText().toString(), version); } }).setNegativeButton("Cancelar", null).show();
        }
        void addCommand(LinearLayout row, String text, final String kind, final String id, final String op) { Button b = pageButton(text); row.addView(b, new LayoutParams(0, -2, 1)); b.setOnClickListener(new OnClickListener() { public void onClick(View v) { activity.send(kind, id, op, null, null); } }); }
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
    private String deckKinds(String type) {
        if (type.equals("app-dock")) return ",app,shortcut,"; if (type.equals("hotkeys")) return ",keys,"; if (type.equals("macro-pad")) return ",macro,";
        if (type.equals("window-layouts")) return ",window-layout,"; if (type.equals("project-launcher")) return ",project,app,"; if (type.equals("snippets")) return ",snippet,text,";
        if (type.equals("presentation")) return ",presentation,"; if (type.equals("display-profiles")) return ",display-profile,"; if (type.equals("focus-profile")) return ",focus,macro,";
        if (type.equals("meeting-controls")) return ",meeting,"; if (type.equals("meeting-profile")) return ",meeting,macro,"; if (type.equals("discord-controls")) return ",discord,";
        if (type.equals("task-runner")) return ",task,"; if (type.equals("script-pad")) return ",task,shortcut,"; if (type.equals("dev-servers")) return ",server,";
        if (type.equals("services")) return ",service,"; if (type.equals("workflow-runner")) return ",workflow,"; if (type.equals("soundboard")) return ",sound,";
        if (type.equals("playlists")) return ",playlist,"; if (type.equals("plex-playlists")) return ",plex-playlist,"; if (type.equals("audio-routing")) return ",audio-route,";
        if (type.equals("external-mixer")) return ",mixer,mixer-mute,"; if (type.equals("midi-pad")) return ",midi,"; if (type.equals("osc-pad")) return ",osc,";
        return "";
    }
    private String label(String type) {
        if (type.equals("clock")) return "RELÓGIO"; if (type.equals("media")) return "MÍDIA"; if (type.equals("shortcuts") || type.equals("button")) return "ATALHOS";
        if (type.equals("processes") || type.equals("topprocs")) return "PROCESSOS"; if (type.equals("calendar") || type.equals("agenda")) return "AGENDA";
        if (type.equals("weather") || type.equals("forecast")) return "CLIMA"; if (type.equals("note")) return "NOTA";
        return type.toUpperCase(java.util.Locale.US);
    }
}
