package net.oxog.phonebox.legacy;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** The day arc from the original's W.sun: a dotted half ellipse, the travelled part in amber and the sun on it. */
final class SunArc extends View {
    private final Paint back = new Paint(Paint.ANTI_ALIAS_FLAG), front = new Paint(Paint.ANTI_ALIAS_FLAG), horizon = new Paint(Paint.ANTI_ALIAS_FLAG), sun = new Paint(Paint.ANTI_ALIAS_FLAG); private final float d; private float f = -1; private boolean night;
    SunArc(android.content.Context c, int color) {
        super(c); d = c.getResources().getDisplayMetrics().density;
        back.setStyle(Paint.Style.STROKE); back.setStrokeWidth(1.5f * d); back.setColor(0x4dffffff); back.setPathEffect(new android.graphics.DashPathEffect(new float[] { 2 * d, 4 * d }, 0));
        front.setStyle(Paint.Style.STROKE); front.setStrokeWidth(2.5f * d); front.setColor(color); front.setStrokeCap(Paint.Cap.ROUND);
        horizon.setStrokeWidth(d); horizon.setColor(0x1fffffff); sun.setColor(color);
    }
    void set(float fraction, boolean isNight) { f = fraction; night = isNight; invalidate(); }
    @Override protected void onDraw(Canvas canvas) {
        // viewBox 200 × 80, arc from (10, 75) to (190, 75) with radii 90 × 70, aligned to the bottom like xMidYMax meet
        float s = Math.min(getWidth() / 200f, getHeight() / 80f), ox = (getWidth() - 200 * s) / 2, oy = getHeight() - 80 * s;
        android.graphics.RectF oval = new android.graphics.RectF(ox + 10 * s, oy + 5 * s, ox + 190 * s, oy + 145 * s);
        canvas.drawLine(ox + 2 * s, oy + 75 * s, ox + 198 * s, oy + 75 * s, horizon); canvas.drawArc(oval, 180, 180, false, back);
        if (f < 0) return;
        canvas.drawArc(oval, 180, 180 * f, false, front);
        double a = Math.PI * (1 + f); float x = (float)(oval.centerX() + oval.width() / 2 * Math.cos(a)), y = (float)(oval.centerY() + oval.height() / 2 * Math.sin(a));
        sun.setColor(night ? 0xff475569 : front.getColor()); canvas.drawCircle(x, y, 7 * s, sun);
    }
}
