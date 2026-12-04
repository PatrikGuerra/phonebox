package net.oxog.phonebox.legacy;

import android.graphics.Canvas;
import android.graphics.Paint;
import java.util.ArrayList;

/** Sparkline under a metric tile, like the original's canvas: bottom 52 % of the card at half opacity. */
final class Spark extends android.graphics.drawable.Drawable {
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG); private final float radius;
    private final android.graphics.Path path = new android.graphics.Path(), clip = new android.graphics.Path(); private ArrayList<Float> data; private float max = 100;
    Spark(int color, float radius, float density) { this.radius = radius; line.setStyle(Paint.Style.STROKE); line.setStrokeWidth(1.5f * density); line.setColor(color & 0x00ffffff | 0x80000000); fill.setColor(color & 0x00ffffff | 0x24000000); }
    void set(ArrayList<Float> values, float top) { data = values; max = top > 0 ? top : 1; invalidateSelf(); }
    @Override public void draw(Canvas canvas) {
        if (data == null || data.size() < 2) return; android.graphics.Rect b = getBounds(); float top = b.top + b.height() * .48f, h = b.bottom - top; int n = data.size();
        clip.reset(); clip.addRoundRect(new android.graphics.RectF(b), radius, radius, android.graphics.Path.Direction.CW); canvas.save(); canvas.clipPath(clip); path.reset();
        for (int i = 0; i < n; i++) { Float v = data.get(i); float x = b.left + b.width() * i / (float)(n - 1), y = b.bottom - h * Math.max(0, Math.min(1, (v == null || v.isNaN() ? 0 : v) / max)); if (i == 0) path.moveTo(x, y); else path.lineTo(x, y); }
        canvas.drawPath(path, line); path.lineTo(b.right, b.bottom); path.lineTo(b.left, b.bottom); path.close(); canvas.drawPath(path, fill); canvas.restore();
    }
    @Override public void setAlpha(int alpha) { } @Override public void setColorFilter(android.graphics.ColorFilter f) { } @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
}
