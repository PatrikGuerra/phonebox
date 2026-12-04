package net.oxog.phonebox.legacy;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.view.View;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.Toast;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.content.DialogInterface;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.security.SecureRandom;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public class MainActivity extends Activity {
    private byte[] key;
    private volatile boolean active;
    private volatile long lastUpdate;
    /** True while another PhoneBox screen or app holds the USB port 18765 (serve() keeps retrying). */
    volatile boolean portBusy;
    private volatile ServerSocket server;
    private Button clickedButton;
    private final java.util.ArrayList<String> pending = new java.util.ArrayList<String>();
    private TextView status;
    private TextView cpuValue, ramValue, diskValue, disksDetail;
    private LinearLayout buttons, processesView, controlsView, radioView, checklistItems, obsScenes;
    private TextView hardwareDetail, clockView, weatherView, calendarView, mediaView, timerView, noteView, checklistView, obsStatus;
    private Graph graph, ramGraph;
    private String shownProcesses = "", shownControls = "", shownRadio = "", shownObs = "", previousResult = "";
    private boolean adjusting;
    private View dashboard;
    private LayoutPanel layoutPanel;
    private RemotePanel remotePanel;
    private volatile boolean originalVisible;
    private volatile boolean agentOnline;
    private volatile boolean showingLayouts = true, layoutVisible;
    private JSONObject lastPayload;
    private final JSONObject nativeData = new JSONObject();
    private final String instanceId = java.util.UUID.randomUUID().toString();
    private long timerUntil;
    private int timerSeconds = 25 * 60;
    private String shownShortcuts = "";
    private LucideIcons lucideIcons;
    private boolean lucideUnavailable;
    private final Handler handler = new Handler();
    private final Runnable checkConnection = new Runnable() {
        public void run() {
            if (lastUpdate != 0 && android.os.SystemClock.elapsedRealtime() - lastUpdate > 10000) {
                lastUpdate = 0;
                synchronized (MainActivity.this) { pending.clear(); }
                status.setText("●  AGUARDANDO USB");
                status.setTextColor(Color.rgb(255, 190, 104));
                cpuValue.setText("--"); ramValue.setText("--"); diskValue.setText("--");
                clockView.setText("Relógio do PC indisponível");
                disksDetail.setText("Conecte o PC para ver as métricas.");
                buttons.removeAllViews();
                processesView.removeAllViews(); controlsView.removeAllViews(); radioView.removeAllViews();
                hardwareDetail.setText("Aguardando dados do computador.");
                obsScenes.removeAllViews(); shownProcesses = ""; shownControls = ""; shownRadio = ""; shownObs = "";
                if (layoutPanel != null) layoutPanel.offline();
                if (remotePanel != null) remotePanel.offline();
                shownShortcuts = "";
            }
            if (timerUntil > 0) {
                timerSeconds = (int)Math.max(0, (timerUntil - System.currentTimeMillis() + 999) / 1000);
                if (timerSeconds == 0) { timerUntil = 0; Toast.makeText(MainActivity.this, "Pomodoro concluído", Toast.LENGTH_LONG).show(); }
            }
            timerView.setText(String.format(java.util.Locale.US, "%02d:%02d", timerSeconds / 60, timerSeconds % 60));
            if (active) handler.postDelayed(this, 2000);
        }
    };

    private static String hex(byte[] bytes) {
        StringBuilder s = new StringBuilder();
        for (byte b : bytes) s.append(String.format(java.util.Locale.US, "%02x", b & 255));
        return s.toString();
    }
    private static byte[] unhex(String s) {
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) out[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        return out;
    }
    private String mac(String text) throws Exception {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(key, "HmacSHA256"));
        return hex(m.doFinal(text.getBytes("UTF-8")));
    }
    private static String readLine(BufferedReader r) throws IOException {
        StringBuilder s = new StringBuilder();
        for (int c; (c = r.read()) != -1 && c != '\n';) {
            if (s.length() >= 1048576) throw new IOException("message too long");
            s.append((char)c);
        }
        return s.toString();
    }
    private synchronized String takeCommand() {
        if (lastUpdate != 0 && android.os.SystemClock.elapsedRealtime() - lastUpdate > 3000) pending.clear();
        return pending.isEmpty() ? "" : pending.remove(0);
    }
    synchronized void queue(String value) {
        if (!originalVisible && (!agentOnline || lastUpdate == 0 || android.os.SystemClock.elapsedRealtime() - lastUpdate > 3000)) { Toast.makeText(this, "PC desconectado", Toast.LENGTH_SHORT).show(); return; }
        if (pending.size() >= 16) { Toast.makeText(this, "Aguarde os comandos anteriores", Toast.LENGTH_SHORT).show(); return; }
        pending.add(value);
        if (clickedButton != null) {
            final Button button = clickedButton;
            button.setEnabled(false);
            Toast.makeText(this, "Enviando comando…", Toast.LENGTH_SHORT).show();
            handler.postDelayed(new Runnable() { public void run() { button.setEnabled(true); } }, 1500);
        }
    }
    synchronized void send(String kind, String id, String op, Integer value, Boolean muted) {
        try {
            JSONObject action = new JSONObject(); action.put("kind", kind); action.put("id", id); action.put("op", op);
            if (value != null) action.put("value", value); if (muted != null) action.put("muted", muted);
            queue("action:" + action.toString());
        } catch (org.json.JSONException ignored) { }
    }
    synchronized void sendNote(String page, String id, String value, String version) {
        try { JSONObject action = new JSONObject(); action.put("kind", "note"); action.put("id", id); action.put("page", page); action.put("text", value); action.put("version", version); queue("action:" + action.toString()); }
        catch (org.json.JSONException ignored) { }
    }
    synchronized void sendMqtt(String page, String widget, String id, Double value) {
        try { JSONObject action = new JSONObject(); action.put("kind", "mqtt"); action.put("page", page); action.put("widget", widget); action.put("id", id); if (value != null) action.put("value", value); queue("action:" + action.toString()); }
        catch (org.json.JSONException ignored) { }
    }
    synchronized void sendMedia(String kind, String id, String op, Long value, String track) {
        try { JSONObject action = new JSONObject(); action.put("kind", kind); action.put("id", id); action.put("op", op); if (value != null) action.put("value", value); if (track != null) action.put("track", track); queue("action:" + action.toString()); }
        catch (org.json.JSONException ignored) { }
    }
    synchronized void sendTrackpad(String op, int dx, int dy, int delta) {
        try { JSONObject action = new JSONObject(); action.put("kind", "trackpad"); action.put("op", op); action.put("dx", dx); action.put("dy", dy); action.put("delta", delta);
            if (op.equals("move") && !pending.isEmpty()) { String last = pending.get(pending.size() - 1); if (last.startsWith("action:")) { JSONObject prev = new JSONObject(last.substring(7)); if (prev.optString("kind").equals("trackpad") && prev.optString("op").equals("move")) { action.put("dx", Math.max(-500, Math.min(500, prev.optInt("dx") + dx))); action.put("dy", Math.max(-500, Math.min(500, prev.optInt("dy") + dy))); pending.remove(pending.size() - 1); } } }
            queue("action:" + action.toString()); }
        catch (org.json.JSONException ignored) { }
    }
    synchronized void sendScreen(JSONObject action) {
        try {
            action.put("kind", "screen"); String op = action.optString("op");
            if (op.equals("move") && !pending.isEmpty()) {
                String last = pending.get(pending.size() - 1);
                if (last.startsWith("action:")) { JSONObject previous = new JSONObject(last.substring(7)); if (previous.optString("kind").equals("screen") && previous.optString("op").equals("move")) pending.remove(pending.size() - 1); }
            }
            if (op.equals("up") && pending.size() >= 16) for (int i = 0; i < pending.size(); i++) {
                String item = pending.get(i); if (!item.startsWith("action:")) continue; JSONObject previous = new JSONObject(item.substring(7));
                if (previous.optString("kind").equals("screen") && previous.optString("op").equals("move")) { pending.remove(i); break; }
            }
            queue("action:" + action.toString());
        }
        catch (org.json.JSONException ignored) { }
    }

    private final class Graph extends View {
        private final float[] values = new float[60]; private int count;
        private final Paint paint = new Paint(1);
        Graph() { super(MainActivity.this); }
        void add(double value) { if (Double.isNaN(value)) return; if (count == values.length) { System.arraycopy(values, 1, values, 0, values.length - 1); count--; } values[count++] = (float)Math.max(0, Math.min(100, value)); invalidate(); }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas); paint.setColor(0xff263a50); paint.setStrokeWidth(dp(1));
            canvas.drawLine(0, getHeight() / 2, getWidth(), getHeight() / 2, paint);
            paint.setColor(0xff54dfbd); paint.setStrokeWidth(dp(2));
            for (int i = 1; i < count; i++) canvas.drawLine((i - 1) * getWidth() / 59f, getHeight() * (1 - values[i - 1] / 100f), i * getWidth() / 59f, getHeight() * (1 - values[i] / 100f), paint);
        }
    }

    int dp(float n) { return (int)(n * getResources().getDisplayMetrics().density + .5f); }
    GradientDrawable shape(int color, int border) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color); drawable.setCornerRadius(dp(12));
        if (border != 0) drawable.setStroke(dp(1), border);
        return drawable;
    }
    @SuppressWarnings("deprecation") void background(View view, android.graphics.drawable.Drawable drawable) { view.setBackgroundDrawable(drawable); }
    TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this); view.setText(value); view.setTextSize(size); view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }
    private TextView card(LinearLayout row, String title, String caption) {
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL); card.setPadding(dp(14), dp(12), dp(14), dp(12));
        background(card, shape(0xff162438, 0xff263a50));
        LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(0, dp(112), 1); space.setMargins(0, 0, dp(8), 0); row.addView(card, space);
        card.addView(text(title, 11, 0xff9aaec4, true));
        TextView value = text("--", 24, 0xfff1f7ff, true); card.addView(value);
        card.addView(text(caption, 11, 0xff8ca4ba, false));
        return value;
    }
    private void section(LinearLayout root, String label) {
        TextView heading = text(label, 13, 0xffe3edf7, true);
        LinearLayout.LayoutParams margin = new LinearLayout.LayoutParams(-1, -2); margin.setMargins(0, dp(18), 0, dp(8)); root.addView(heading, margin);
    }
    /** House button: icon and label share one centered line and the icon follows the text size. */
    private final class FeedbackButton extends Button {
        private android.graphics.drawable.Drawable icon; private CharSequence label = "";
        FeedbackButton() { super(MainActivity.this); }
        void setContent(android.graphics.drawable.Drawable icon, CharSequence label) {
            this.icon = icon; this.label = label == null ? "" : label;
            if (icon == null) { setText(this.label); return; }
            int size = Math.round(getTextSize() * 1.7f); icon.setBounds(0, 0, size, size);
            android.text.SpannableStringBuilder value = new android.text.SpannableStringBuilder(this.label.length() == 0 ? "\ufffc" : "\ufffc  ");
            value.setSpan(new CenteredIconSpan(icon), 0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); value.append(this.label);
            setText(value); setGravity(Gravity.CENTER); icon.setAlpha(isEnabled() ? 255 : 100);
        }
        /** Label without the icon; falls back to the plain text when a caller replaced it. */
        CharSequence label() {
            CharSequence value = getText();
            boolean ours = value instanceof android.text.Spanned && ((android.text.Spanned)value).getSpans(0, value.length(), CenteredIconSpan.class).length > 0;
            return ours ? label : value;
        }
        @Override public void setTextSize(float size) { super.setTextSize(size); if (icon != null) setContent(icon, label); }
        @Override protected void drawableStateChanged() {
            super.drawableStateChanged();
            CharSequence value = getText();
            if (value instanceof android.text.Spanned) {
                android.text.Spanned spanned = (android.text.Spanned)value;
                for (CenteredIconSpan span : spanned.getSpans(0, spanned.length(), CenteredIconSpan.class)) span.getDrawable().setAlpha(isEnabled() ? 255 : 100);
            }
        }
        @Override public boolean performClick() {
            Button previous = clickedButton; clickedButton = this;
            try { return super.performClick(); } finally { clickedButton = previous; }
        }
    }
    Button actionButton(String label) {
        Button b = new FeedbackButton(); b.setText(label); b.setTextSize(12); b.setGravity(Gravity.CENTER); b.setIncludeFontPadding(false); b.setMinWidth(dp(48)); b.setMinHeight(dp(48)); b.setPadding(dp(8), dp(4), dp(8), dp(4)); styleButton(b, null); return b;
    }
    void styleButton(Button b, PageColors colors) {
        if (colors == null) colors = new PageColors(null);
        b.setTextColor(new android.content.res.ColorStateList(new int[][] { new int[] { -android.R.attr.state_enabled }, new int[] {} }, new int[] { 0xff8091a3, colors.get("buttonText", 0xffeaf4ff) }));
        StateListDrawable states = new StateListDrawable(); states.addState(new int[] { -android.R.attr.state_enabled }, shape(colors.get("buttonDisabled", 0xff0d0f12), 0xff1c1e22)); states.addState(new int[] { android.R.attr.state_pressed }, shape(colors.get("buttonPressed", 0xff1d3b37), 0xff2dd4bf)); states.addState(new int[] { android.R.attr.state_focused }, shape(colors.get("buttonPressed", 0xff17302d), 0xff2dd4bf)); states.addState(new int[] {}, shape(colors.get("buttonBackground", 0xff181a1e), 0xff26292e)); background(b, states);
    }
    /** Icon button with no fill, like the original's transport and volume icons; a soft pill shows the press. */
    void flatButton(Button b) {
        StateListDrawable states = new StateListDrawable(); android.graphics.drawable.GradientDrawable pressed = new android.graphics.drawable.GradientDrawable(); pressed.setColor(0x1affffff); pressed.setCornerRadius(dp(24));
        states.addState(new int[] { android.R.attr.state_pressed }, pressed); states.addState(new int[] { android.R.attr.state_focused }, pressed); states.addState(new int[] {}, new android.graphics.drawable.ColorDrawable(0)); background(b, states);
    }
    /** Filled circle for the main action (play), white with a dark icon like the original. */
    void roundButton(Button b, int fill) {
        StateListDrawable states = new StateListDrawable();
        android.graphics.drawable.GradientDrawable normal = new android.graphics.drawable.GradientDrawable(); normal.setShape(android.graphics.drawable.GradientDrawable.OVAL); normal.setColor(fill);
        android.graphics.drawable.GradientDrawable down = new android.graphics.drawable.GradientDrawable(); down.setShape(android.graphics.drawable.GradientDrawable.OVAL); down.setColor(fill & 0x00ffffff | 0xb0000000);
        states.addState(new int[] { android.R.attr.state_pressed }, down); states.addState(new int[] {}, normal); background(b, states);
    }
    void icon(Button button, String kind, String description) {
        icon(button, kind, description, 0xffeaf4ff);
    }
    void icon(Button button, String kind, String description, int color) {
        button.setCompoundDrawables(null, null, null, null); ((FeedbackButton)button).setContent(new PanelIcon(kind, color, dp(20)), "");
        button.setContentDescription(description);
    }
    /** Icon-only mute toggle that shows the current state; text is the fallback when Lucide is missing. */
    void muteIcon(Button button, boolean muted, int color) {
        ((FeedbackButton)button).setContent(null, ""); configuredIcon(button, muted ? "lucide:volume-x" : "lucide:volume-2", color);
        if (button.getText().length() == 0) button.setText(muted ? "Mudo" : "Som");
        button.setContentDescription(muted ? "Áudio mudo. Toque para ativar" : "Áudio ativo. Toque para silenciar");
    }
    private Typeface lightFace; private boolean lightTried;
    /** Thin face for big numbers (clock, temperature); Android 2.3 ships none, so it comes from the assets. */
    Typeface light() {
        if (!lightTried) { lightTried = true; try { lightFace = Typeface.createFromAsset(getAssets(), "fonts/Roboto-Light.ttf"); } catch (RuntimeException e) { lightFace = null; } }
        return lightFace == null ? Typeface.DEFAULT : lightFace;
    }
    /** A Lucide glyph as a drawable (for spans and image views), or null when the font or the name is missing. */
    android.graphics.drawable.Drawable lucide(String name, int size, int color) {
        if (lucideUnavailable) return null;
        if (lucideIcons == null) try { lucideIcons = new LucideIcons(this); } catch (Exception e) { lucideUnavailable = true; return null; }
        return lucideIcons.icon(name, size, color);
    }
    void configuredIcon(Button button, String configured) {
        configuredIcon(button, configured, 0xffeaf4ff);
    }
    void configuredIcon(Button button, String configured, int color) {
        if (configured == null || configured.length() == 0 || lucideUnavailable) return;
        if (lucideIcons == null) try { lucideIcons = new LucideIcons(this); } catch (Exception e) { lucideUnavailable = true; return; }
        android.graphics.drawable.Drawable drawable = lucideIcons.icon(configured, dp(20), color);
        if (drawable != null) { FeedbackButton b = (FeedbackButton)button; CharSequence label = b.label(); b.setContent(drawable, label); button.setContentDescription(label); }
    }
    private void button(LinearLayout row, String label, final String kind, final String id, final String op) {
        Button b = actionButton(label); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(48), 1); p.setMargins(0, 0, dp(6), dp(6)); row.addView(b, p);
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { send(kind, id, op, null, null); } });
    }
    private void editText(final String key, String title, final TextView target) {
        final android.content.SharedPreferences prefs = getSharedPreferences("widgets", MODE_PRIVATE);
        final EditText input = new EditText(this); input.setText(prefs.getString(key, "")); input.setMinLines(3);
        new AlertDialog.Builder(this).setTitle(title).setView(input).setPositiveButton("Salvar", new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int which) { String value = input.getText().toString(); prefs.edit().putString(key, value).commit(); target.setText(value.length() == 0 ? "Toque para editar" : value); }
        }).setNegativeButton("Cancelar", null).show();
    }
    private void renderChecklist() {
        final android.content.SharedPreferences prefs = getSharedPreferences("widgets", MODE_PRIVATE);
        checklistItems.removeAllViews();
        String[] lines = prefs.getString("checklist", "").split("\n");
        for (String entry : lines) {
            final String item = entry.trim(); if (item.length() == 0) continue;
            CheckBox box = new CheckBox(this); box.setText(item); box.setTextColor(0xffeaf4ff); box.setChecked(prefs.getBoolean("checked:" + item, false));
            box.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() { public void onCheckedChanged(CompoundButton b, boolean checked) { prefs.edit().putBoolean("checked:" + item, checked).commit(); } });
            checklistItems.addView(box);
        }
        checklistView.setText("Editar lista");
    }
    private void makeUi(final String secret) {
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true); scroll.setBackgroundColor(0xff091320);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(18), dp(16), dp(18), dp(20)); scroll.addView(root);
        LinearLayout header = new ButtonRow(this); header.setGravity(Gravity.CENTER_VERTICAL); root.addView(header);
        LinearLayout heading = new LinearLayout(this); heading.setOrientation(LinearLayout.VERTICAL); header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        heading.addView(text("PHONEBOX  /  DESK PANEL", 11, 0xff54dfbd, true));
        heading.addView(text("Seu PC, à vista.", 24, 0xfff1f7ff, true));
        Button pairing = actionButton("Código");
        pairing.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { new AlertDialog.Builder(MainActivity.this).setTitle("Código de conexão").setMessage(secret).setPositiveButton("OK", null).show(); } });
        header.addView(pairing, new LinearLayout.LayoutParams(dp(84), dp(48)));
        Button pagesButton = actionButton("Telas"); header.addView(pagesButton, new LinearLayout.LayoutParams(dp(84), dp(48)));
        pagesButton.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { showLayouts(); } });
        status = text("●  AGUARDANDO USB", 11, 0xffffbe68, true); LinearLayout.LayoutParams statusSpace = new LinearLayout.LayoutParams(-1, -2); statusSpace.setMargins(0, dp(10), 0, dp(16)); root.addView(status, statusSpace);
        LinearLayout metrics = new LinearLayout(this); root.addView(metrics);
        cpuValue = card(metrics, "PROCESSADOR", "Uso da CPU"); ramValue = card(metrics, "MEMÓRIA", "RAM utilizada"); diskValue = card(metrics, "ARMAZENAMENTO", "Primeiro disco");
        disksDetail = text("Conecte o PC para ver as métricas.", 11, 0xff91a8be, false); LinearLayout.LayoutParams diskSpace = new LinearLayout.LayoutParams(-1, -2); diskSpace.setMargins(0, dp(10), 0, dp(14)); root.addView(disksDetail, diskSpace);
        root.addView(text("ATALHOS", 13, 0xffe3edf7, true));
        TextView hint = text("Toque para controlar seu computador", 11, 0xff91a8be, false); LinearLayout.LayoutParams hintSpace = new LinearLayout.LayoutParams(-1, -2); hintSpace.setMargins(0, dp(3), 0, dp(10)); root.addView(hint, hintSpace);
        buttons = new LinearLayout(this); buttons.setOrientation(LinearLayout.VERTICAL); root.addView(buttons);
        section(root, "MONITORAMENTO");
        hardwareDetail = text("Aguardando dados do computador.", 13, 0xffc8d9e9, false); root.addView(hardwareDetail);
        root.addView(text("CPU • últimos 2 minutos", 11, 0xff91a8be, false));
        graph = new Graph(); root.addView(graph, new LinearLayout.LayoutParams(-1, dp(65)));
        root.addView(text("RAM • últimos 2 minutos", 11, 0xff91a8be, false));
        ramGraph = new Graph(); root.addView(ramGraph, new LinearLayout.LayoutParams(-1, dp(65)));
        root.addView(text("Processos em destaque", 12, 0xffe3edf7, true));
        processesView = new LinearLayout(this); processesView.setOrientation(LinearLayout.VERTICAL); root.addView(processesView);
        section(root, "CONTROLES");
        mediaView = text("Nenhuma mídia ativa", 13, 0xffc8d9e9, false); root.addView(mediaView);
        LinearLayout mediaButtons = new LinearLayout(this); root.addView(mediaButtons);
        button(mediaButtons, "Anterior", "media", "", "prev"); button(mediaButtons, "Reproduzir / pausar", "media", "", "playpause"); button(mediaButtons, "Próxima", "media", "", "next");
        controlsView = new LinearLayout(this); controlsView.setOrientation(LinearLayout.VERTICAL); root.addView(controlsView);
        obsStatus = text("OBS indisponível", 12, 0xff91a8be, false); root.addView(obsStatus);
        LinearLayout obsButtons = new LinearLayout(this); root.addView(obsButtons);
        button(obsButtons, "OBS gravar", "obs", "", "record"); button(obsButtons, "OBS transmitir", "obs", "", "stream"); button(obsButtons, "OBS microfone", "obs", "", "mic");
        obsScenes = new LinearLayout(this); obsScenes.setOrientation(LinearLayout.VERTICAL); root.addView(obsScenes);
        section(root, "WIDGETS");
        clockView = text("--:--", 22, 0xff54dfbd, true); root.addView(clockView);
        weatherView = text("Clima indisponível", 13, 0xffc8d9e9, false); root.addView(weatherView);
        calendarView = text("Nenhum evento configurado", 13, 0xffc8d9e9, false); root.addView(calendarView);
        root.addView(text("Rádio • estações configuradas no PC", 12, 0xffe3edf7, true));
        radioView = new LinearLayout(this); radioView.setOrientation(LinearLayout.VERTICAL); root.addView(radioView);
        timerView = text("25:00", 24, 0xffeaf4ff, true); root.addView(timerView);
        LinearLayout timerButtons = new ButtonRow(this); root.addView(timerButtons);
        Button start = actionButton("Pomodoro iniciar / pausar"); timerButtons.addView(start, new LinearLayout.LayoutParams(0, dp(48), 1));
        start.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (timerUntil == 0 && timerSeconds > 0) timerUntil = System.currentTimeMillis() + timerSeconds * 1000L; else timerUntil = 0; } });
        Button reset = actionButton("Reiniciar 25 min"); timerButtons.addView(reset, new LinearLayout.LayoutParams(0, dp(48), 1));
        reset.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { timerUntil = 0; timerSeconds = 25 * 60; timerView.setText("25:00"); } });
        Button custom = actionButton("Definir minutos"); timerButtons.addView(custom, new LinearLayout.LayoutParams(0, dp(48), 1));
        custom.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            final EditText input = new EditText(MainActivity.this); input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER); input.setText("10");
            new AlertDialog.Builder(MainActivity.this).setTitle("Temporizador: 1 a 180 minutos").setView(input).setPositiveButton("Definir", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int which) {
                try { int minutes = Integer.parseInt(input.getText().toString()); if (minutes < 1 || minutes > 180) throw new NumberFormatException(); timerUntil = 0; timerSeconds = minutes * 60; timerView.setText(String.format(java.util.Locale.US, "%02d:00", minutes)); }
                catch (NumberFormatException e) { Toast.makeText(MainActivity.this, "Escolha de 1 a 180 minutos", Toast.LENGTH_LONG).show(); }
            } }).setNegativeButton("Cancelar", null).show();
        } });
        final android.content.SharedPreferences widgets = getSharedPreferences("widgets", MODE_PRIVATE);
        root.addView(text("Notas", 12, 0xffe3edf7, true));
        noteView = text(widgets.getString("note", "Toque para editar"), 14, 0xffc8d9e9, false); noteView.setPadding(dp(8), dp(8), dp(8), dp(8)); root.addView(noteView);
        noteView.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { editText("note", "Notas", noteView); } });
        root.addView(text("Lista de tarefas", 12, 0xffe3edf7, true));
        checklistItems = new LinearLayout(this); checklistItems.setOrientation(LinearLayout.VERTICAL); root.addView(checklistItems);
        checklistView = text("Editar lista", 14, 0xff54dfbd, true); checklistView.setPadding(dp(8), dp(8), dp(8), dp(8)); root.addView(checklistView);
        checklistView.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            final EditText input = new EditText(MainActivity.this); input.setMinLines(3); input.setText(widgets.getString("checklist", ""));
            new AlertDialog.Builder(MainActivity.this).setTitle("Tarefas: uma por linha").setView(input).setPositiveButton("Salvar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int which) { widgets.edit().putString("checklist", input.getText().toString()).commit(); renderChecklist(); } }).setNegativeButton("Cancelar", null).show();
        } });
        renderChecklist();
        dashboard = scroll; setContentView(dashboard);
    }

    void showDashboard() { originalVisible = false; showingLayouts = false; layoutVisible = false; setContentView(dashboard); if (lastPayload != null) render(lastPayload); }
    void showLayouts() { originalVisible = false; showingLayouts = true; if (layoutPanel != null && layoutPanel.ready()) { setContentView(layoutPanel); layoutVisible = true; } else { setContentView(dashboard); layoutVisible = false; } }
    void showOriginal() { originalVisible = true; showingLayouts = false; layoutVisible = false; setContentView(remotePanel); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        android.content.SharedPreferences prefs = getSharedPreferences("legacy", MODE_PRIVATE);
        String secret = prefs.getString("key", null);
        if (secret == null) {
            byte[] bytes = new byte[16]; new SecureRandom().nextBytes(bytes); secret = hex(bytes);
            prefs.edit().putString("key", secret).commit();
        }
        key = unhex(secret);
        makeUi(secret);
        layoutPanel = new LayoutPanel(this);
        remotePanel = new RemotePanel(this);
        layoutPanel.restore(); showLayouts();
        active = true;
        handler.postDelayed(checkConnection, 2000);
        new Thread(new Runnable() { public void run() { serve(); } }).start();
    }
    private void serve() {
        // The USB port can be taken by another screen or app (android-legacy/docs/bug-duas-telas.md): say so, and keep
        // trying, so this screen gets the port as soon as the other one lets go of it.
        while (active && server == null) {
            try {
                ServerSocket s = new ServerSocket(); s.setReuseAddress(true);
                s.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 18765), 8);
                if (!active) { s.close(); return; }
                server = s;
            } catch (IOException busy) {
                if (!portBusy) { portBusy = true; runOnUiThread(new Runnable() { public void run() { if (layoutPanel != null) layoutPanel.updateIndicator(); } }); }
                try { Thread.sleep(2000); } catch (InterruptedException e) { return; }
            }
        }
        if (portBusy) { portBusy = false; runOnUiThread(new Runnable() { public void run() { if (layoutPanel != null) layoutPanel.updateIndicator(); } }); }
        try {
            while (active) {
                Socket s = server.accept();
                try { exchange(s); } catch (Exception ignored) { } finally { try { s.close(); } catch (IOException ignored) { } }
            }
        } catch (IOException ignored) { }
    }
    private void exchange(Socket socket) throws Exception {
        socket.setSoTimeout(7000);
        BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), "UTF-8"));
        PrintWriter out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), "UTF-8"), true);
        while (active) {
        byte[] nonce = new byte[16]; new SecureRandom().nextBytes(nonce); String challenge = hex(nonce);
        out.println(challenge);
        JSONObject request = new JSONObject(readLine(in));
        String data = request.getString("data");
        if (!java.security.MessageDigest.isEqual(mac("host:" + challenge + ":" + data).getBytes("UTF-8"), request.getString("mac").getBytes("UTF-8"))) return;
        final JSONObject payload = new JSONObject(data);
        java.util.Locale language = java.util.Locale.getDefault(); String tag = language.getLanguage(); if (language.getCountry().length() > 0) tag += "-" + language.getCountry();
        String response = new JSONObject().put("command", takeCommand()).put("viewer", originalVisible ? "original" : "native")
            .put("width", remotePanel.viewportWidth()).put("height", remotePanel.viewportHeight()).put("locale", tag)
            .put("protocol", 2).put("layoutRevision", layoutPanel.revision())
            .put("page", showingLayouts && layoutVisible ? layoutPanel.currentPage() : "__dashboard__").put("stacks", new JSONObject(layoutPanel.currentStacks())).put("instanceId", instanceId).toString();
        out.println(new JSONObject().put("data", response).put("mac", mac("tablet:" + challenge + ":" + response)).toString());
        lastUpdate = android.os.SystemClock.elapsedRealtime();
        runOnUiThread(new Runnable() { public void run() { render(payload); } });
        }
    }
    private void renderProcesses(JSONArray list) {
        String fingerprint = list == null ? "[]" : list.toString();
        if (fingerprint.equals(shownProcesses)) return;
        shownProcesses = fingerprint; processesView.removeAllViews();
        if (list == null || list.length() == 0) { processesView.addView(text("Nenhum processo disponível", 12, 0xff91a8be, false)); return; }
        for (int i = 0; i < list.length(); i++) {
            JSONObject p = list.optJSONObject(i); if (p == null) continue;
            final String name = p.optString("name");
            Button entry = actionButton(p.optString("title", name) + "  •  " + p.optString("cpu", "--") + "% CPU  •  " + p.optString("memMb", "--") + " MB");
            // Process samples refresh frequently; rebuilding a focused button would scroll the panel back to the top.
            entry.setFocusable(false);
            entry.setEnabled(!p.optBoolean("locked")); processesView.addView(entry, new LinearLayout.LayoutParams(-1, dp(44)));
            entry.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                new AlertDialog.Builder(MainActivity.this).setTitle("Encerrar processo?").setMessage("Encerrar todas as instâncias de " + name + "? Dados não salvos podem ser perdidos.")
                    .setPositiveButton("Encerrar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int which) { send("kill", name, "", null, null); } }).setNegativeButton("Cancelar", null).show();
            } });
        }
    }
    private void audioItem(JSONObject item, final String kind) {
        final String id = item.optString("id"); final boolean muted = item.optBoolean("muted");
        LinearLayout row = new ButtonRow(this); row.setGravity(Gravity.CENTER_VERTICAL); controlsView.addView(row);
        TextView label = text(item.optString("name", id), 12, 0xffc8d9e9, false); row.addView(label, new LinearLayout.LayoutParams(0, -2, 2));
        SeekBar volume = new SeekBar(this); volume.setMax(100); volume.setProgress(item.optInt("volume", 0)); row.addView(volume, new LinearLayout.LayoutParams(0, dp(48), 2));
        volume.setEnabled(!"device".equals(kind) || item.optBoolean("canControl"));
        volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) { }
            public void onStartTrackingTouch(SeekBar bar) { adjusting = true; }
            public void onStopTrackingTouch(SeekBar bar) { adjusting = false; send(kind, id, "", bar.getProgress(), null); }
        });
        Button mute = actionButton(""); muteIcon(mute, muted, 0xffeaf4ff); row.addView(mute, new LinearLayout.LayoutParams(dp(75), dp(45)));
        mute.setEnabled(!"device".equals(kind) || item.optBoolean("canControl"));
        mute.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { send(kind, id, "", null, !muted); } });
    }
    private void renderControls(JSONObject controls) {
        if (controls == null || adjusting) return;
        JSONObject audio = controls.optJSONObject("audio"); String fingerprint = audio == null ? "{}" : audio.toString();
        if (!fingerprint.equals(shownControls)) {
            shownControls = fingerprint; controlsView.removeAllViews(); int count = 0;
            if (audio != null) for (String key : new String[] {"devices", "sessions"}) {
                JSONArray items = audio.optJSONArray(key); if (items == null) continue;
                for (int i = 0; i < items.length(); i++) { JSONObject item = items.optJSONObject(i); if (item != null) { audioItem(item, "devices".equals(key) ? "device" : "session"); count++; } }
            }
            if (count == 0) controlsView.addView(text("Dispositivos de áudio indisponíveis", 12, 0xff91a8be, false));
        }
        JSONArray radio = controls.optJSONArray("actions"); String radioKey = radio == null ? "[]" : radio.toString();
        if (!radioKey.equals(shownRadio)) {
            shownRadio = radioKey; radioView.removeAllViews();
            if (radio == null || radio.length() == 0) radioView.addView(text("Configure estações no Control Deck do PC", 12, 0xff91a8be, false));
            else for (int i = 0; i < radio.length(); i++) { JSONObject r = radio.optJSONObject(i); if (r == null || !r.optString("kind").equals("radio")) continue;
                LinearLayout row = new ButtonRow(this); radioView.addView(row); button(row, r.optString("name", "Rádio"), "radio", r.optString("id"), "toggle"); }
        }
    }
    private void renderExtras(JSONObject payload, JSONObject pc) {
        clockView.setText(payload.optString("clock", "--:--"));
        graph.add(pc.optDouble("cpu", Double.NaN));
        double total = pc.optDouble("ramTotalGb", 0); if (total > 0) ramGraph.add(pc.optDouble("ramUsedGb", 0) * 100 / total);
        JSONObject gpu = pc.optJSONObject("gpu"), ping = payload.optJSONObject("ping");
        String gpuText = gpu == null ? "GPU indisponível" : gpu.optString("name", "GPU") + " • " + gpu.optString("util", "--") + "% • " + gpu.optString("temp", "--") + " °C • VRAM " + (gpu.isNull("vramUsed") ? "--" : String.format(java.util.Locale.US, "%.1f", gpu.optDouble("vramUsed"))) + " / " + gpu.optString("vramTotal", "--") + " GB";
        hardwareDetail.setText(gpuText + "\nRede ↓ " + String.format(java.util.Locale.US, "%.1f", pc.optDouble("netDownBps", 0) / 1024) + " KB/s  ↑ " + String.format(java.util.Locale.US, "%.1f", pc.optDouble("netUpBps", 0) / 1024) + " KB/s  •  Ping " + (ping == null || ping.isNull("ms") ? "--" : ping.optString("ms")) + " ms");
        renderProcesses(payload.optJSONArray("processes")); renderControls(payload.optJSONObject("controls"));
        JSONObject obs = payload.optJSONObject("obs"); obsStatus.setText(obs != null && obs.optBoolean("connected") ? "OBS conectado" : "OBS indisponível • configure no PC");
        JSONArray scenes = obs == null ? null : obs.optJSONArray("scenes"); String sceneKey = scenes == null ? "[]" : scenes.toString();
        if (!sceneKey.equals(shownObs)) { shownObs = sceneKey; obsScenes.removeAllViews(); if (scenes != null) for (int i = 0; i < scenes.length(); i++) {
            String scene = scenes.optString(i); LinearLayout row = new ButtonRow(this); obsScenes.addView(row); button(row, "Cena: " + scene, "obs", scene, "scene");
        } }
        JSONObject media = payload.optJSONObject("media"); mediaView.setText(media == null ? "Nenhuma mídia ativa" : media.optString("title", "Mídia") + " • " + media.optString("artist", "") + (media.optBoolean("playing") ? "  ▶" : "  ❚❚"));
        JSONObject weather = payload.optJSONObject("weather");
        if (weather == null) weatherView.setText("Clima indisponível • configure a cidade no PC");
        else { int code = weather.optInt("code", -1); String condition = code == 0 ? "Céu limpo" : code <= 3 && code >= 1 ? "Nublado" : code == 45 || code == 48 ? "Nevoeiro" : code >= 51 && code <= 67 || code >= 80 && code <= 82 ? "Chuva" : code >= 71 && code <= 77 || code == 85 || code == 86 ? "Neve" : code >= 95 ? "Tempestade" : "Condições indisponíveis";
            weatherView.setText(weather.optString("city") + " • " + weather.optString("temperature", "--") + " °C • " + condition); }
        JSONObject calendar = payload.optJSONObject("calendar"); JSONArray events = calendar == null ? null : calendar.optJSONArray("events");
        if (events == null || events.length() == 0) calendarView.setText("Nenhum evento configurado");
        else { StringBuilder upcoming = new StringBuilder("Agenda"); for (int i = 0; i < Math.min(3, events.length()); i++) { JSONObject e = events.optJSONObject(i); if (e != null) upcoming.append("\n").append(e.optString("date", "--")).append(" • ").append(e.optString("title")); } calendarView.setText(upcoming.toString()); }
        String result = payload.optString("result", ""); if ("null".equals(result)) result = "";
        if (result.length() > 0 && !result.equals(previousResult)) Toast.makeText(this, result, Toast.LENGTH_LONG).show(); previousResult = result;
    }
    private void render(JSONObject payload) {
        if (originalVisible) { if (payload.optJSONObject("layout") != null) layoutPanel.update(payload); remotePanel.update(payload); return; }
        String result = payload.optString("result", "");
        if (result.length() > 0 && !result.equals("null")) Toast.makeText(this, result, Toast.LENGTH_SHORT).show();
        if (payload != nativeData && layoutVisible && payload.has("spectrum") && payload.length() == (payload.has("result") ? 2 : 1)) { try { nativeData.put("spectrum", payload.get("spectrum")); } catch (org.json.JSONException ignored) { } layoutPanel.spectrumFrame(payload.optJSONObject("spectrum")); return; }
        boolean changed = false;
        if (payload != nativeData) {
            java.util.Iterator<String> keys = payload.keys();
            while (keys.hasNext()) { String key = keys.next(); if (key.equals("result")) continue; try { nativeData.put(key, payload.get(key)); changed = true; } catch (org.json.JSONException ignored) { } }
            if (!changed) return;
            payload = nativeData;
        }
        lastPayload = payload;
        agentOnline = !payload.optBoolean("agentOffline") && !payload.isNull("pc");
        layoutPanel.update(payload);
        if (showingLayouts && layoutPanel.ready()) {
            if (!layoutVisible) { setContentView(layoutPanel); layoutVisible = true; }
            return;
        }
        if (layoutVisible && !layoutPanel.ready()) { setContentView(dashboard); layoutVisible = false; }
        JSONObject pc = payload.optJSONObject("pc");
        if (pc == null) { status.setText("●  AGENTE INDISPONÍVEL"); status.setTextColor(0xffffbe68); return; }
        status.setText("●  CONECTADO POR USB"); status.setTextColor(0xff54dfbd);
        cpuValue.setText(pc.isNull("cpu") ? "--" : pc.optString("cpu", "--") + "%");
        ramValue.setText(pc.optString("ramUsedGb", "--") + " GB");
        StringBuilder detail = new StringBuilder("RAM  ").append(pc.optString("ramUsedGb", "--")).append(" / ").append(pc.optString("ramTotalGb", "--")).append(" GB");
        JSONArray disks = pc.optJSONArray("disks");
        diskValue.setText("--");
        if (disks != null) for (int i = 0; i < disks.length(); i++) { JSONObject d = disks.optJSONObject(i); if (d != null) { if (i == 0) diskValue.setText(d.optString("usedGb", "--") + " GB"); detail.append("   •   ").append(d.optString("name")).append(" ").append(d.optString("usedGb")).append(" / ").append(d.optString("totalGb")).append(" GB"); } }
        disksDetail.setText(detail.toString());
        renderExtras(payload, pc);
        JSONArray list = payload.optJSONArray("shortcuts");
        String fingerprint = list == null ? "[]" : list.toString();
        if (fingerprint.equals(shownShortcuts)) return;
        shownShortcuts = fingerprint;
        buttons.removeAllViews();
        LinearLayout row = null;
        int columns = getResources().getDisplayMetrics().widthPixels / (getResources().getDisplayMetrics().density >= 2 ? dp(150) : dp(170));
        columns = Math.max(1, Math.min(3, columns));
        if (list != null) for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.optJSONObject(i); if (item == null) continue;
            if (i % columns == 0) { row = new ButtonRow(this); buttons.addView(row); }
            final String id = item.optString("id"); Button b = actionButton(item.optString("label", id)); b.setTextSize(14); configuredIcon(b, item.optString("icon", ""));
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { queue(id); } });
            LinearLayout.LayoutParams cell = new LinearLayout.LayoutParams(0, dp(58), 1); cell.setMargins(0, 0, dp(8), dp(8)); row.addView(b, cell);
        }
    }
    @Override protected void onDestroy() { active = false; handler.removeCallbacks(checkConnection); try { if (server != null) server.close(); } catch (IOException ignored) { } super.onDestroy(); }
}
