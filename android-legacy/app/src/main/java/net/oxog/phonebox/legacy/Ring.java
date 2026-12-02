package net.oxog.phonebox.legacy;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** A ring like the original's ringSvg(): faint track, arc from the top in the given color, an optional pace tick, the value in the middle. */
final class Ring extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), arc = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG), tick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float pct, pace = -1, bandFrom = -1, bandTo; private String value = "", unit = "";
    /** A faint stretch of the ring (the charge guard's band), drawn under the arc; from < 0 removes it. */
    void band(float from, float to) { bandFrom = from; bandTo = to; invalidate(); }
    Ring(android.content.Context c, int color) { super(c); track.setStyle(Paint.Style.STROKE); track.setColor(0x14ffffff); arc.setStyle(Paint.Style.STROKE); arc.setStrokeCap(Paint.Cap.ROUND); arc.setColor(color); tick.setStrokeCap(Paint.Cap.ROUND); tick.setColor(0xd9ffffff); text.setTextAlign(Paint.Align.CENTER); text.setColor(0xffeef2f6); }
    void set(float percent, int color, String value, String unit, float pace) { pct = Math.max(0, Math.min(100, percent)); arc.setColor(color); this.value = value; this.unit = unit; this.pace = pace; invalidate(); }
    @Override protected void onDraw(Canvas canvas) {
        float size = Math.min(getWidth(), getHeight()); if (size <= 0) return; float stroke = size * .09f, r = size / 2 - stroke, cx = getWidth() / 2f, cy = getHeight() / 2f;
        track.setStrokeWidth(stroke); arc.setStrokeWidth(stroke); canvas.drawCircle(cx, cy, r, track);
        if (bandFrom >= 0 && bandTo > bandFrom) { track.setColor(0x40ffffff); canvas.drawArc(new android.graphics.RectF(cx - r, cy - r, cx + r, cy + r), -90 + bandFrom * 3.6f, (bandTo - bandFrom) * 3.6f, false, track); track.setColor(0x14ffffff); }
        if (pct > 0) canvas.drawArc(new android.graphics.RectF(cx - r, cy - r, cx + r, cy + r), -90, pct * 3.6f, false, arc);
        if (pace >= 0) { double a = Math.toRadians(pace * 360 - 90); tick.setStrokeWidth(size * .025f); canvas.drawLine(cx + (float)Math.cos(a) * r * .70f, cy + (float)Math.sin(a) * r * .70f, cx + (float)Math.cos(a) * (r + stroke / 2), cy + (float)Math.sin(a) * (r + stroke / 2), tick); }
        float big = size * .26f; text.setTextSize(big); float w = text.measureText(value);
        while (w > size * .62f && big > 10) { big *= .92f; text.setTextSize(big); w = text.measureText(value); } // long times ("1:25:00") shrink to stay inside the ring
        text.setTextSize(big * .45f); float uw = unit.length() == 0 ? 0 : text.measureText(unit) + big * .05f;
        float x = cx - (w + uw) / 2; text.setTextAlign(Paint.Align.LEFT); text.setColor(0xffeef2f6); text.setTextSize(big); canvas.drawText(value, x, cy + big * .36f, text);
        if (uw > 0) { text.setTextSize(big * .45f); text.setColor(0xff8a94a3); canvas.drawText(unit, x + w + big * .05f, cy + big * .36f, text); }
    }
}
