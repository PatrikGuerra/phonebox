package net.oxog.phonebox.legacy;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** A meter's track: 6 dp, rounded, filled to the share in the meter's color (style.css .track). */
final class Bar extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG); private final float share; private final int color;
    Bar(android.content.Context c, float share, int color) { super(c); this.share = share; this.color = color; }
    @Override protected void onDraw(Canvas canvas) {
        float r = getHeight() / 2f; android.graphics.RectF track = new android.graphics.RectF(0, 0, getWidth(), getHeight());
        paint.setColor(0x14ffffff); canvas.drawRoundRect(track, r, r, paint);
        if (share > 0) { track.right = Math.max(getHeight(), getWidth() * share); paint.setColor(color); canvas.drawRoundRect(track, r, r, paint); }
    }
}
