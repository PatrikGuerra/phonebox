package net.oxog.phonebox.legacy;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** The small price line in an exchange or crypto row (helpers.js sparkLine): the series scaled to the view, one colour. */
final class MiniLine extends View {
    private final float[] series; private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG); private final float stroke;
    MiniLine(android.content.Context c, float[] series, int color, float density) {
        super(c); this.series = series; stroke = 1.5f * density; paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(stroke); paint.setColor(color); paint.setStrokeJoin(Paint.Join.ROUND);
    }
    @Override protected void onDraw(Canvas canvas) {
        int n = series.length; if (n < 2) return; float lo = series[0], hi = series[0]; for (float v : series) { lo = Math.min(lo, v); hi = Math.max(hi, v); }
        float span = hi - lo == 0 ? 1 : hi - lo, w = getWidth() - stroke, h = getHeight() - 2 * stroke, px = stroke / 2, py = 0;
        for (int i = 0; i < n; i++) { float x = stroke / 2 + w * i / (n - 1), y = stroke + h * (1 - (series[i] - lo) / span); if (i > 0) canvas.drawLine(px, py, x, y, paint); px = x; py = y; }
    }
}
