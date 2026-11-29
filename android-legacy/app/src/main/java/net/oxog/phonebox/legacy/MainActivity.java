package net.oxog.phonebox.legacy;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.view.View;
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
    private LinearLayout buttons;
    private final Handler handler = new Handler();
    private final Runnable checkConnection = new Runnable() {
        public void run() {
            if (lastUpdate != 0 && System.currentTimeMillis() - lastUpdate > 10000) {
                lastUpdate = 0;
                synchronized (MainActivity.this) { pending = ""; }
                status.setText("Aguardando PC via USB");
                buttons.removeAllViews();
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
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(20, 20, 20, 20);
        TextView title = new TextView(this); title.setText("PhoneBox Legacy\nCódigo: " + secret); title.setTextSize(18); root.addView(title);
        status = new TextView(this); status.setText("Aguardando PC via USB"); status.setTextSize(20); root.addView(status);
        ScrollView scroll = new ScrollView(this); buttons = new LinearLayout(this); buttons.setOrientation(LinearLayout.VERTICAL); scroll.addView(buttons); root.addView(scroll);
        setContentView(root);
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
        if (pc == null) { status.setText("Agente indisponível no PC"); return; }
        StringBuilder text = new StringBuilder();
        text.append("CPU: ").append(pc.optString("cpu", "--")).append("%\nRAM: ").append(pc.optString("ramUsedGb", "--")).append(" / ").append(pc.optString("ramTotalGb", "--")).append(" GB\n");
        JSONArray disks = pc.optJSONArray("disks");
        if (disks != null) for (int i = 0; i < disks.length(); i++) { JSONObject d = disks.optJSONObject(i); if (d != null) text.append(d.optString("name")).append(": ").append(d.optString("usedGb")).append(" / ").append(d.optString("totalGb")).append(" GB\n"); }
        status.setText(text.toString());
        buttons.removeAllViews();
        JSONArray list = payload.optJSONArray("shortcuts");
        if (list != null) for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.optJSONObject(i); if (item == null) continue;
            final String id = item.optString("id"); Button b = new Button(this); b.setText(item.optString("label", id));
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { synchronized (MainActivity.this) { pending = id; } } }); buttons.addView(b);
        }
    }
    @Override protected void onDestroy() { active = false; handler.removeCallbacks(checkConnection); try { if (server != null) server.close(); } catch (IOException ignored) { } super.onDestroy(); }
}
