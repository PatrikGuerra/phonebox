package net.oxog.phonebox.legacy;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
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
    private ServerSocket server;
    private String pending = "";
    private TextView status;
    private TextView cpuValue, ramValue, diskValue, disksDetail;
    private LinearLayout buttons;
    private String shownShortcuts = "";
    private final Handler handler = new Handler();
    private final Runnable checkConnection = new Runnable() {
        public void run() {
            if (lastUpdate != 0 && System.currentTimeMillis() - lastUpdate > 10000) {
                lastUpdate = 0;
                synchronized (MainActivity.this) { pending = ""; }
                status.setText("●  AGUARDANDO USB");
                status.setTextColor(Color.rgb(255, 190, 104));
                cpuValue.setText("--"); ramValue.setText("--"); diskValue.setText("--");
                disksDetail.setText("Conecte o PC para ver as métricas.");
                buttons.removeAllViews();
                shownShortcuts = "";
            }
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
            if (s.length() >= 65536) throw new IOException("message too long");
            s.append((char)c);
        }
        return s.toString();
    }
    private synchronized String takeCommand() { String value = pending; pending = ""; return value; }

    private int dp(float n) { return (int)(n * getResources().getDisplayMetrics().density + .5f); }
    private GradientDrawable shape(int color, int border) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color); drawable.setCornerRadius(dp(12));
        if (border != 0) drawable.setStroke(dp(1), border);
        return drawable;
    }
    @SuppressWarnings("deprecation") private void background(View view, android.graphics.drawable.Drawable drawable) { view.setBackgroundDrawable(drawable); }
    private TextView text(String value, int size, int color, boolean bold) {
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
    private void makeUi(final String secret) {
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true); scroll.setBackgroundColor(0xff0a1422);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(18), dp(16), dp(18), dp(20)); scroll.addView(root);
        LinearLayout header = new LinearLayout(this); header.setGravity(Gravity.CENTER_VERTICAL); root.addView(header);
        LinearLayout heading = new LinearLayout(this); heading.setOrientation(LinearLayout.VERTICAL); header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        heading.addView(text("PHONEBOX  /  DESK PANEL", 11, 0xff54dfbd, true));
        heading.addView(text("Seu PC, à vista.", 24, 0xfff1f7ff, true));
        Button pairing = new Button(this); pairing.setText("Código"); pairing.setTextSize(12); pairing.setTextColor(0xffd8e9f8);
        background(pairing, shape(0xff1b2e42, 0xff3a536b));
        pairing.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { new AlertDialog.Builder(MainActivity.this).setTitle("Código de conexão").setMessage(secret).setPositiveButton("OK", null).show(); } });
        header.addView(pairing, new LinearLayout.LayoutParams(dp(84), dp(42)));
        status = text("●  AGUARDANDO USB", 11, 0xffffbe68, true); LinearLayout.LayoutParams statusSpace = new LinearLayout.LayoutParams(-1, -2); statusSpace.setMargins(0, dp(10), 0, dp(16)); root.addView(status, statusSpace);
        LinearLayout metrics = new LinearLayout(this); root.addView(metrics);
        cpuValue = card(metrics, "PROCESSADOR", "Uso da CPU"); ramValue = card(metrics, "MEMÓRIA", "RAM utilizada"); diskValue = card(metrics, "ARMAZENAMENTO", "Primeiro disco");
        disksDetail = text("Conecte o PC para ver as métricas.", 11, 0xff91a8be, false); LinearLayout.LayoutParams diskSpace = new LinearLayout.LayoutParams(-1, -2); diskSpace.setMargins(0, dp(10), 0, dp(14)); root.addView(disksDetail, diskSpace);
        root.addView(text("ATALHOS", 13, 0xffe3edf7, true));
        TextView hint = text("Toque para controlar seu computador", 11, 0xff91a8be, false); LinearLayout.LayoutParams hintSpace = new LinearLayout.LayoutParams(-1, -2); hintSpace.setMargins(0, dp(3), 0, dp(10)); root.addView(hint, hintSpace);
        buttons = new LinearLayout(this); buttons.setOrientation(LinearLayout.VERTICAL); root.addView(buttons);
        setContentView(scroll);
    }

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
        active = true;
        handler.postDelayed(checkConnection, 2000);
        new Thread(new Runnable() { public void run() { serve(); } }).start();
    }
    private void serve() {
        try {
            server = new ServerSocket(18765, 8, InetAddress.getByName("127.0.0.1"));
            while (active) {
                Socket s = server.accept();
                try { exchange(s); } catch (Exception ignored) { } finally { try { s.close(); } catch (IOException ignored) { } }
            }
        } catch (IOException ignored) { }
    }
    private void exchange(Socket socket) throws Exception {
        socket.setSoTimeout(5000);
        BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), "UTF-8"));
        PrintWriter out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), "UTF-8"), true);
        byte[] nonce = new byte[16]; new SecureRandom().nextBytes(nonce); String challenge = hex(nonce);
        out.println(challenge);
        JSONObject request = new JSONObject(readLine(in));
        String data = request.getString("data");
        if (!java.security.MessageDigest.isEqual(mac("host:" + challenge + ":" + data).getBytes("UTF-8"), request.getString("mac").getBytes("UTF-8"))) return;
        final JSONObject payload = new JSONObject(data);
        String response = new JSONObject().put("command", takeCommand()).toString();
        out.println(new JSONObject().put("data", response).put("mac", mac("tablet:" + challenge + ":" + response)).toString());
        lastUpdate = System.currentTimeMillis();
        runOnUiThread(new Runnable() { public void run() { render(payload); } });
    }
    private void render(JSONObject payload) {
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
            if (i % columns == 0) { row = new LinearLayout(this); buttons.addView(row); }
            final String id = item.optString("id"); Button b = new Button(this); b.setText(item.optString("label", id)); b.setTextSize(14); b.setTextColor(0xffeaf4ff);
            StateListDrawable states = new StateListDrawable(); states.addState(new int[] { android.R.attr.state_pressed }, shape(0xff256451, 0xff54dfbd)); states.addState(new int[] {}, shape(0xff1a2c40, 0xff2c435c)); background(b, states);
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { synchronized (MainActivity.this) { pending = id; } } });
            LinearLayout.LayoutParams cell = new LinearLayout.LayoutParams(0, dp(58), 1); cell.setMargins(0, 0, dp(8), dp(8)); row.addView(b, cell);
        }
    }
    @Override protected void onDestroy() { active = false; handler.removeCallbacks(checkConnection); try { if (server != null) server.close(); } catch (IOException ignored) { } super.onDestroy(); }
}
