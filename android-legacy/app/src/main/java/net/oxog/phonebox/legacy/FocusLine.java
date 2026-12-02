package net.oxog.phonebox.legacy;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/** Seven days of focus minutes as a line (basic.js W.focushistory): 0 at the bottom, today last with a dot; a tap marks one day and shows its minutes. */
final class FocusLine extends View {
    private final int[] mins; private final String[] days; private final int color, muted, text; private final float density; private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int selected = -1; private float lastX;
    private final Runnable clear = new Runnable() { public void run() { selected = -1; invalidate(); } };

    FocusLine(android.content.Context c, int[] mins, String[] days, int color, int muted, int text, float density) {
        super(c); this.mins = mins; this.days = days; this.color = color; this.muted = muted; this.text = text; this.density = density; setClickable(true);
        setOnClickListener(new OnClickListener() { public void onClick(View v) {
            int i = Math.max(0, Math.min(6, (int)(lastX / Math.max(1, getWidth()) * 7))); removeCallbacks(clear); selected = i == selected ? -1 : i; if (selected >= 0) postDelayed(clear, 4000); invalidate(); } });
    }

    @Override public boolean onTouchEvent(MotionEvent e) { lastX = e.getX(); return super.onTouchEvent(e); }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight(), labels = 16 * density, top = 18 * density, bottom = h - labels - 6 * density, max = 1; for (int m : mins) max = Math.max(max, m);
        paint.setTextAlign(Paint.Align.CENTER); paint.setTextSize(11 * density); paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 7; i++) { paint.setColor(i == selected ? text : i == 6 ? color : muted); paint.setFakeBoldText(i == 6 || i == selected); canvas.drawText(days[i], w * (i + .5f) / 7, h - 3 * density, paint); }
        paint.setFakeBoldText(false); float[] xs = new float[7], ys = new float[7];
        for (int i = 0; i < 7; i++) { xs[i] = w * (i + .5f) / 7; ys[i] = bottom - (bottom - top) * mins[i] / max; }
        if (selected >= 0) { paint.setColor(muted & 0x00ffffff | 0xb0000000); paint.setStrokeWidth(density); canvas.drawLine(xs[selected], top, xs[selected], h - labels, paint); }
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2 * density); paint.setStrokeJoin(Paint.Join.ROUND); paint.setColor(color);
        for (int i = 0; i < 6; i++) canvas.drawLine(xs[i], ys[i], xs[i + 1], ys[i + 1], paint);
        paint.setStyle(Paint.Style.FILL); canvas.drawCircle(xs[6], ys[6], 4 * density, paint);
        if (selected >= 0) { String tip = days[selected] + " · " + mins[selected] + " min"; paint.setTextSize(12 * density); paint.setFakeBoldText(true); float tw = paint.measureText(tip) + 16 * density, x = Math.max(tw / 2, Math.min(w - tw / 2, xs[selected]));
            paint.setColor(0xff0b0e12); canvas.drawRoundRect(new android.graphics.RectF(x - tw / 2, 0, x + tw / 2, 17 * density), 6 * density, 6 * density, paint); paint.setColor(text); canvas.drawText(tip, x, 13 * density, paint); }
    }
}
