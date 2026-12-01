package net.oxog.phonebox.legacy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import org.json.JSONArray;
import org.json.JSONObject;

/** Read-only six-hour history. Discontinuities remain visible when readings are missing. */
final class GlucoseChart extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private JSONArray points; private long now; private int hours; private double low, high;
    GlucoseChart(Context context) { super(context); }
    void update(JSONArray p, long n, int h, double l, double u) { points = p; now = n; hours = h; low = l; high = u; invalidate(); }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c); if (points == null || points.length() == 0 || now <= 0) return;
        long start = now - hours * 3600000L; double min = Math.min(40, low - 20), max = Math.max(250, high + 20);
        for (int i = 0; i < points.length(); i++) { JSONObject p = points.optJSONObject(i); if (p == null || p.optLong("t") < start) continue; double v = p.optDouble("v", Double.NaN); if (!Double.isNaN(v)) { min = Math.min(min, v); max = Math.max(max, v); } }
        min = Math.max(0, min); double span = Math.max(1, max - min);
        float yHigh = (float)(getHeight() * (1 - (high - min) / span)), yLow = (float)(getHeight() * (1 - (low - min) / span));
        paint.setStyle(Paint.Style.FILL); paint.setColor(0x2534c579); c.drawRect(0, yHigh, getWidth(), yLow, paint);
        Path path = new Path(); boolean active = false; long previous = 0;
        for (int i = 0; i < points.length(); i++) { JSONObject p = points.optJSONObject(i); if (p == null) continue; long t = p.optLong("t"); double v = p.optDouble("v", Double.NaN); if (t < start || t > now || Double.isNaN(v)) continue;
            float x = (float)(getWidth() * (t - start) / (double)(now - start)), y = (float)(getHeight() * (1 - (v - min) / span));
            if (!active || t - previous > 900000 || t <= previous) path.moveTo(x, y); else path.lineTo(x, y); active = true; previous = t;
        }
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2 * getResources().getDisplayMetrics().density); paint.setColor(0xff9dcff4); c.drawPath(path, paint);
    }
}
