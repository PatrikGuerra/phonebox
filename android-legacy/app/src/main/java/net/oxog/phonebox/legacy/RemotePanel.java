package net.oxog.phonebox.legacy;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.SystemClock;
import android.util.Base64;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONException;
import org.json.JSONObject;

/** Displays the original browser panel streamed from the paired computer. */
final class RemotePanel extends LinearLayout {
    private final MainActivity activity;
    private final ImageView image;
    private final TextView status;
    private Bitmap bitmap;
    private String lastFrame = "";
    private String previousResult = "";
    private boolean touching;
    private long lastMove;
    private volatile int viewportWidth = 1024, viewportHeight = 650;

    RemotePanel(final MainActivity a) {
        super(a); activity = a; setOrientation(VERTICAL); setBackgroundColor(0xff06080b);
        LinearLayout bar = new LinearLayout(a); bar.setGravity(Gravity.CENTER_VERTICAL); addView(bar, new LayoutParams(-1, a.dp(42)));
        status = a.text("Conectando ao painel original...", 11, 0xff54dfbd, true); bar.addView(status, new LayoutParams(0, -2, 1));
        Button pages = a.actionButton("Telas"); bar.addView(pages, new LayoutParams(a.dp(62), -1)); pages.setOnClickListener(new OnClickListener() { public void onClick(View v) { activity.showLayouts(); } });
        Button dashboard = a.actionButton("Painel"); bar.addView(dashboard, new LayoutParams(a.dp(68), -1)); dashboard.setOnClickListener(new OnClickListener() { public void onClick(View v) { activity.showDashboard(); } });
        Button keyboard = a.actionButton("Teclado"); bar.addView(keyboard, new LayoutParams(a.dp(76), -1)); keyboard.setOnClickListener(new OnClickListener() { public void onClick(View v) { typeText(); } });
        Button erase = a.actionButton("Apagar"); bar.addView(erase, new LayoutParams(a.dp(72), -1)); erase.setOnClickListener(new OnClickListener() { public void onClick(View v) { key("Backspace"); } });
        Button enter = a.actionButton("Enter"); bar.addView(enter, new LayoutParams(a.dp(60), -1)); enter.setOnClickListener(new OnClickListener() { public void onClick(View v) { key("Enter"); } });
        Button escape = a.actionButton("Esc"); bar.addView(escape, new LayoutParams(a.dp(48), -1)); escape.setOnClickListener(new OnClickListener() { public void onClick(View v) { key("Escape"); } });
        image = new ImageView(a) { @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) { super.onSizeChanged(w, h, oldw, oldh); if (w >= 200 && h >= 200) { viewportWidth = w; viewportHeight = h; } } };
        image.setScaleType(ImageView.ScaleType.FIT_CENTER); addView(image, new LayoutParams(-1, 0, 1));
        image.setOnTouchListener(new OnTouchListener() { public boolean onTouch(View v, MotionEvent e) { return pointer(e); } });
    }

    void offline() { status.setText("USB desconectado • dados anteriores"); status.setTextColor(0xffffbe68); }
    int viewportWidth() { return viewportWidth; }
    int viewportHeight() { return viewportHeight; }
    void update(JSONObject payload) {
        String result = payload.optString("result", ""); if ("null".equals(result)) result = "";
        if (result.startsWith("Falha:") && !result.equals(previousResult)) android.widget.Toast.makeText(activity, result, android.widget.Toast.LENGTH_LONG).show(); previousResult = result;
        String error = payload.optString("originalError", ""); if ("null".equals(error)) error = "";
        String frame = payload.optString("originalFrame", ""); if ("null".equals(frame)) frame = "";
        if (error.length() > 0) { status.setText(error.startsWith("Falha:") ? error : "Falha: " + error); status.setTextColor(0xffff8a80); return; }
        if (frame.length() == 0) { status.setText("Conectando ao painel original..."); status.setTextColor(0xffffbe68); return; }
        status.setTextColor(0xff54dfbd);
        status.setText("PAINEL ORIGINAL • USB");
        if (frame.equals(lastFrame)) return;
        try {
            byte[] bytes = Base64.decode(frame, Base64.DEFAULT); BitmapFactory.Options options = new BitmapFactory.Options(); options.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap next = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options); if (next == null) return;
            Bitmap old = bitmap; bitmap = next; lastFrame = frame; image.setImageBitmap(next); if (old != null && !old.isRecycled()) old.recycle();
        } catch (IllegalArgumentException ignored) { status.setText("Imagem inválida"); }
    }
    private boolean pointer(MotionEvent event) {
        if (bitmap == null) return true;
        float scale = Math.min(image.getWidth() / (float)bitmap.getWidth(), image.getHeight() / (float)bitmap.getHeight());
        if (scale <= 0) return true;
        float left = (image.getWidth() - bitmap.getWidth() * scale) / 2f, top = (image.getHeight() - bitmap.getHeight() * scale) / 2f;
        float x = (event.getX() - left) / (bitmap.getWidth() * scale), y = (event.getY() - top) / (bitmap.getHeight() * scale);
        int action = event.getAction() & MotionEvent.ACTION_MASK;
        if (action == MotionEvent.ACTION_DOWN) { if (x < 0 || x > 1 || y < 0 || y > 1) return true; touching = true; lastMove = 0; sendPointer("down", x, y); }
        else if (touching && action == MotionEvent.ACTION_MOVE) { long now = SystemClock.elapsedRealtime(); if (now - lastMove >= 200) { lastMove = now; sendPointer("move", x, y); } }
        else if (touching && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) { touching = false; sendPointer("up", x, y); }
        return true;
    }
    private void sendPointer(String op, float x, float y) {
        try { JSONObject action = new JSONObject(); action.put("op", op); action.put("x", Math.max(0, Math.min(1, x))); action.put("y", Math.max(0, Math.min(1, y))); activity.sendScreen(action); }
        catch (JSONException ignored) { }
    }
    private void key(String value) {
        try { JSONObject action = new JSONObject(); action.put("op", "key"); action.put("key", value); activity.sendScreen(action); }
        catch (JSONException ignored) { }
    }
    private void typeText() {
        final EditText input = new EditText(activity); input.setSingleLine(false); input.setFilters(new android.text.InputFilter[] { new android.text.InputFilter.LengthFilter(500) });
        new AlertDialog.Builder(activity).setTitle("Digitar no campo selecionado").setView(input).setPositiveButton("Enviar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int which) {
            try { JSONObject action = new JSONObject(); action.put("op", "text"); action.put("text", input.getText().toString()); activity.sendScreen(action); } catch (JSONException ignored) { }
        } }).setNegativeButton("Cancelar", null).show();
    }
}
