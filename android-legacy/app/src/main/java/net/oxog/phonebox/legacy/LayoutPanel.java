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
    final MainActivity activity;
    final TextView indicator;
    final PageDots dots;
    final LinearLayout navigation;
    final Button previousButton, nextButton, dashboardButton;
    final Grid grid;
    final ArrayList<JSONObject> pages = new ArrayList<JSONObject>();
    final ArrayList<Card> cards = new ArrayList<Card>();
    JSONObject payload;
    JSONObject cachedLayout;
    volatile String revision = "";
    String layoutKey = "", previousResult = "";
    volatile String selectedId = "";
    volatile String stackState = "{}";
    int pageIndex, accent = 0xff54dfbd;
    String theme = "default";
    PageColors colors = new PageColors(null);
    boolean disconnected = true;
    long hostEpoch = 0, hostElapsed = 0, lastTelemetry = 0;
    int hostOffset = 0;
    final ArrayList<Float> cpu = new ArrayList<Float>(), gpu = new ArrayList<Float>(), ram = new ArrayList<Float>(), down = new ArrayList<Float>(), up = new ArrayList<Float>();
    final Handler handler = new Handler();
    final Runnable tick = new Runnable() { public void run() { for (Card card : cards) card.tick(); updateIndicator(); handler.postDelayed(this, 1000); } };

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
    void updateStackState() { JSONObject state = new JSONObject(); for (Card c : cards) if (c.type.equals("stack") && c.stackChild != null) try { state.put(c.widget.optString("id"), c.stackChildId()); } catch (org.json.JSONException ignored) { } stackState = state.toString(); }
    void restore() {
        String stored = activity.getSharedPreferences("legacy", 0).getString("cachedLayout", "");
        if (stored.length() == 0) return;
        try { JSONObject data = new JSONObject(); data.put("layout", new JSONObject(stored)); update(data); offline(); }
        catch (org.json.JSONException ignored) { }
    }
    void offline() { disconnected = true; updateIndicator(); }
    void updateIndicator() {
        if (pages.isEmpty()) return;
        boolean unavailable = payload != null && payload.optBoolean("agentOffline");
        long age = lastTelemetry == 0 ? -1 : Math.max(0, (android.os.SystemClock.elapsedRealtime() - lastTelemetry) / 1000);
        String last = age < 0 ? "última atualização desconhecida" : "última atualização há " + age + " s";
        String message = disconnected ? "Reconectando USB • " + last : unavailable ? "PC indisponível • " + last : age >= 3 ? "USB conectado • " + last : "";
        // The original page row shows only dots; the connection text appears only when something is wrong.
        indicator.setVisibility(message.length() == 0 ? GONE : VISIBLE); indicator.setText(message); indicator.setContentDescription(message + ". Toque para ajuda de conexão");
        isConnected = message.length() == 0;
    }
    boolean isConnected;
    /** Page indicator from the original: a pill for the current page and small dots for the rest. */
    static final class PageDots extends View {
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
    String lastSeq = null;
    void sample(ArrayList<Float> history, double value) { if (history.size() >= HIST) history.remove(0); history.add(Double.isNaN(value) ? 0f : (float)value); } // the original pushes 0 for a missing value
    long nowMillis() { return hostEpoch > 0 ? hostEpoch + android.os.SystemClock.elapsedRealtime() - hostElapsed : System.currentTimeMillis(); }
    java.util.TimeZone hostZone() { return hostEpoch > 0 ? new java.util.SimpleTimeZone(hostOffset, "PhoneBox-PC") : java.util.TimeZone.getDefault(); }
    java.util.TimeZone zoneFromHost(String zone) { JSONObject offsets = payload == null ? null : payload.optJSONObject("timezoneOffsets"); return offsets == null || offsets.isNull(zone) ? null : new java.util.SimpleTimeZone(offsets.optInt(zone), zone); }

    /** Process icons received from the bridge: memory first, then the app's cache folder, so each one crosses USB once. */
    final java.util.HashMap<String, android.graphics.Bitmap> procIcons = new java.util.HashMap<String, android.graphics.Bitmap>();
    java.io.File iconFile(String name) { return new java.io.File(new java.io.File(activity.getCacheDir(), "proc-icons"), name.replaceAll("[^A-Za-z0-9._-]", "_") + ".png"); }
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

    void select(int index) {
        if (pages.isEmpty()) return;
        pageIndex = (index + pages.size()) % pages.size(); selectedId = pages.get(pageIndex).optString("id");
        activity.getSharedPreferences("legacy", 0).edit().putString("page", selectedId).apply(); rebuild();
        if (payload != null) for (Card card : cards) card.refresh(payload);
        showPageBadge();
    }

    android.widget.PopupWindow pageBadge;
    final Runnable hideBadge = new Runnable() { public void run() { if (pageBadge != null) try { pageBadge.dismiss(); } catch (RuntimeException ignored) { } pageBadge = null; } };
    final Runnable fadeBadge = new Runnable() { public void run() {
        if (pageBadge == null) return; android.view.animation.AnimationSet out = new android.view.animation.AnimationSet(true);
        out.addAnimation(new android.view.animation.TranslateAnimation(0, 0, 0, -activity.dp(30))); out.addAnimation(new android.view.animation.AlphaAnimation(1, 0)); out.setDuration(250); out.setFillAfter(true);
        pageBadge.getContentView().startAnimation(out); handler.postDelayed(hideBadge, 250); } };
    /** A short badge that slides down from the top with the page icon and name, so a swipe shows where it landed. */
    void showPageBadge() {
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

    void selectId(String id) { for (int i = 0; i < pages.size(); i++) if (pages.get(i).optString("id").equals(id)) { select(i); return; } }

    /** The page picker, in the app's own style: a sheet with a grid of page tiles, the current one highlighted. */
    void showPagePicker() {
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

    void rebuild() {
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
        for (int i = 0; i < shown.size(); i++) { Card card = new Card(this, shown.get(i)); cards.add(card); grid.add(card.box, places.get(i)); } updateStackState();
    }

    final class Grid extends ViewGroup {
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
    static final String PRESETS = "{\"default\":{},\"cards\":{\"radius\":18,\"gap\":12,\"padding\":12,\"border\":true,\"shadow\":false},\"flat\":{\"radius\":12,\"gap\":12,\"padding\":12,\"border\":false,\"shadow\":false},\"borderless\":{\"radius\":0,\"gap\":12,\"padding\":12,\"border\":false,\"shadow\":false},\"seamless\":{\"radius\":0,\"gap\":0,\"padding\":12,\"border\":true,\"shadow\":false},\"glass\":{\"radius\":20,\"gap\":10,\"padding\":12}}";
    Object appearance(JSONObject page, JSONObject widget, String key) {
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
    static String[] rate(double bps) {
        if (Double.isNaN(bps) || bps < 0) return new String[] { "—", "" };
        if (bps < 1024) return new String[] { String.valueOf(Math.round(bps)), "B/s" };
        double k = bps / 1024; if (k < 1024) return new String[] { k < 10 ? String.format(java.util.Locale.US, "%.1f", k) : String.valueOf(Math.round(k)), "KB/s" };
        return new String[] { String.format(java.util.Locale.US, "%.1f", k / 1024), "MB/s" };
    }
    static final String[] MOON_NAMES = { "Lua nova", "Crescente", "Quarto crescente", "Gibosa crescente", "Lua cheia", "Gibosa minguante", "Quarto minguante", "Minguante" };
    /** European AQI bands from the original's AQI_BANDS (sky.js): upper limit, name, color. */
    static final Object[][] AQI_BANDS = { { 20, "Boa", 0xff22c55e }, { 40, "Razoável", 0xff84cc16 }, { 60, "Moderada", 0xffeab308 }, { 80, "Ruim", 0xfff97316 }, { 100, "Muito ruim", 0xffef4444 }, { Integer.MAX_VALUE, "Extremamente ruim", 0xffa855f7 } };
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
    int pageBackground() { return colors.get("background", theme.equals("amoled") ? 0xff000000 : theme.equals("warm") ? 0xff0e0907 : theme.equals("graphite") ? 0xff16181c : theme.equals("midnight") ? 0xff060a17 : 0xff06080b); }
    static int mix(int a, int b, float t) {
        return 0xff000000 | Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t) << 16 | Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t) << 8 | Math.round((a & 255) * (1 - t) + (b & 255) * t);
    }
    /** The original's metric colors (style.css :root --cpu, --gpu, --ram, --net, --up). */
    static int metricColor(String metric) {
        return metric.equals("gpu") || metric.equals("vram") ? 0xff84cc16 : metric.equals("ram") ? 0xffa78bfa : metric.equals("net") || metric.equals("down") ? 0xfff59e0b : metric.equals("up") ? 0xff60a5fa : metric.equals("ping") ? 0xff38bdf8 : metric.equals("gputemp") ? 0xfff97316 : metric.equals("cputemp") ? 0xfffb7185 : metric.equals("hotspot") ? 0xffef4444 : metric.equals("gpupower") ? 0xfffacc15 : metric.equals("gpuclock") ? 0xffa78bfa : metric.equals("cpupower") ? 0xffa3e635 : 0xff2dd4bf;
    }
    TextView pageText(String value, int size, int color, boolean bold) {
        if (color == 0xffedf5ff) color = colors.get("text", 0xffeef2f6);
        else if (color == 0xff91a8be || color == 0xffb6c7d7) color = colors.get("mutedText", 0xff8a94a3);
        return activity.text(value, size, color, bold);
    }
    Button pageButton(String value) { Button button = activity.actionButton(value); activity.styleButton(button, colors); button.setMinHeight(activity.dp(48)); button.setSingleLine(false); return button; }
    /** A page palette's chartN color wins; otherwise each metric keeps its original color, like the original's chartColor(). */
    int chartColor(int index, String metric) { return colors.get("chart" + (index + 1), metricColor(metric)); }

    String compatibility(String type, JSONObject options) {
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
        else if (type.equals("app-console")) allowed = ",control,dial,";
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

    final class AnalogClock extends View {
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
    final class VolumeBar extends View {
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

    final class HistoryChart extends View {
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
    static final int HIST = 90;
    final ArrayList<Float> vram = new ArrayList<Float>(), ping = new ArrayList<Float>(), gputemp = new ArrayList<Float>(), cputemp = new ArrayList<Float>(), hotspot = new ArrayList<Float>(), gpupower = new ArrayList<Float>(), gpuclock = new ArrayList<Float>(), cpupower = new ArrayList<Float>();
    /** Metrics the tablet can chart, a subset of the original's METRICS (main.js). */
    static final String CHART_METRICS = ",cpu,gpu,ram,vram,net,down,up,ping,gputemp,cputemp,hotspot,gpupower,gpuclock,cpupower,";
    ArrayList<Float> history(String metric) {
        return metric.equals("gpu") ? gpu : metric.equals("ram") ? ram : metric.equals("vram") ? vram : metric.equals("net") || metric.equals("down") ? down : metric.equals("up") ? up : metric.equals("ping") ? ping : metric.equals("gputemp") ? gputemp
            : metric.equals("cputemp") ? cputemp : metric.equals("hotspot") ? hotspot : metric.equals("gpupower") ? gpupower : metric.equals("gpuclock") ? gpuclock : metric.equals("cpupower") ? cpupower : cpu;
    }
    static float top(ArrayList<Float> values, float floor) { float t = floor; for (Float v : values) if (v != null && !v.isNaN()) t = Math.max(t, v); return t; }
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
    String chartLabel(String metric) { return metric.equals("cpu") ? "Processador" : metric.equals("gpu") ? "Gráficos" : metric.equals("ram") ? "Memória" : metric.equals("vram") ? "Memória de vídeo" : metric.equals("net") ? "Rede" : metric.equals("down") ? "Download" : metric.equals("up") ? "Upload" : metric.equals("ping") ? "Ping" : metric.equals("gputemp") ? "Temperatura da GPU"
        : metric.equals("cputemp") ? "Temperatura do CPU" : metric.equals("hotspot") ? "Hot spot da GPU" : metric.equals("gpupower") ? "Energia da GPU" : metric.equals("gpuclock") ? "Clock da GPU" : metric.equals("cpupower") ? "Energia do CPU" : metric; }
    String chartShort(String metric) { return metric.equals("net") ? "REDE" : metric.equals("gputemp") ? "GPU TEMP" : metric.equals("cputemp") ? "CPU TEMP" : metric.equals("hotspot") ? "HOT SPOT" : metric.equals("gpupower") ? "GPU W" : metric.equals("gpuclock") ? "GPU MHz" : metric.equals("cpupower") ? "CPU W" : metric.toUpperCase(java.util.Locale.US); }
    /** Video memory share, like the original's gpuMem(): an integrated GPU counts its shared memory too. */
    static double[] gpuMem(JSONObject g) {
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
    static String joinParts(String a, String b) { return a == null ? (b == null ? "" : b) : b == null ? a : a + " · " + b; }
    static String shortCpuName(String name) { String[] words = name.replaceFirst("^(AMD|Intel\\(R\\))\\s*", "").split(" "); StringBuilder b = new StringBuilder(); for (int i = 0; i < Math.min(4, words.length); i++) b.append(i == 0 ? "" : " ").append(words[i]); return b.toString(); }
    String metric(JSONObject pc, JSONObject gpu, JSONObject data, String m) {
        if (pc == null) return "--";
        if (m.equals("cpu")) return pc.isNull("cpu") ? "--" : pc.optString("cpu") + "%";
        if (m.equals("gpu")) return gpu == null || gpu.isNull("util") ? "--" : gpu.optString("util") + "%";
        if (m.equals("ram")) return pc.optString("ramUsedGb", "--") + " / " + pc.optString("ramTotalGb", "--") + " GB";
        if (m.equals("net") || m.equals("down") || m.equals("up")) return String.format(java.util.Locale.US, "↓ %.1f  ↑ %.1f KB/s", pc.optDouble("netDownBps", 0) / 1024, pc.optDouble("netUpBps", 0) / 1024);
        if (m.equals("ping")) { JSONObject ping = data.optJSONObject("ping"); return ping == null || ping.isNull("ms") ? "--" : ping.optString("ms") + " ms"; }
        return "Métrica indisponível";
    }
    String deckKinds(String type) {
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
    String label(String type) {
        if (type.equals("clock")) return "RELÓGIO"; if (type.equals("media")) return "MÍDIA"; if (type.equals("shortcuts") || type.equals("button")) return "ATALHOS";
        if (type.equals("processes") || type.equals("topprocs")) return "PROCESSOS"; if (type.equals("calendar") || type.equals("agenda")) return "AGENDA";
        if (type.equals("weather") || type.equals("forecast")) return "CLIMA"; if (type.equals("note")) return "NOTA";
        return type.toUpperCase(java.util.Locale.US);
    }
}
