package net.oxog.phonebox.legacy;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** The breathe widget's ball (time.js W.breathe): grows while breathing in, shrinks while breathing out, holds in between. A tap starts or stops it. */
final class Breathe extends View {
    // phase kinds: 0 inhale, 1 hold, 2 exhale
    private final int[] kinds, secs; private final int color, cycle; private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG); private long start;
    private final float density;

    Breathe(android.content.Context c, String pattern, int color, float density) {
        super(c); this.color = color; this.density = density;
        if ("relax".equals(pattern)) { kinds = new int[] { 0, 1, 2 }; secs = new int[] { 4, 7, 8 }; }
        else if ("calm".equals(pattern)) { kinds = new int[] { 0, 2 }; secs = new int[] { 5, 5 }; }
        else { kinds = new int[] { 0, 1, 2, 1 }; secs = new int[] { 4, 4, 4, 4 }; }
        int total = 0; for (int s : secs) total += s; cycle = total;
        setClickable(true);
        setOnClickListener(new OnClickListener() { public void onClick(View v) { start = start == 0 ? android.os.SystemClock.elapsedRealtime() : 0; invalidate(); } });
    }

    private static float ease(float t) { return t * t * (3 - 2 * t); }

    @Override protected void onDraw(Canvas canvas) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f, scale = .45f; String word = "Toque para começar", count = "";
        if (start != 0) {
            float t = ((android.os.SystemClock.elapsedRealtime() - start) / 1000f) % cycle; int i = 0; while (i < secs.length - 1 && t >= secs[i]) { t -= secs[i]; i++; }
            int kind = kinds[i]; float p = ease(Math.min(1, t / secs[i]));
            if (kind == 0) scale = .45f + .55f * p; else if (kind == 2) scale = 1 - .55f * p; else scale = kinds[(i + kinds.length - 1) % kinds.length] == 0 ? 1 : .45f;
            word = kind == 0 ? "Inspire" : kind == 1 ? "Segure" : "Expire"; count = String.valueOf((int)Math.ceil(secs[i] - t));
        }
        float radius = Math.min(getWidth(), getHeight()) * .42f * scale;
        paint.setStyle(Paint.Style.FILL); paint.setColor(color & 0x00ffffff | 0x33000000); canvas.drawCircle(cx, cy, radius, paint);
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2 * density); paint.setColor(color & 0x00ffffff | 0xaa000000); canvas.drawCircle(cx, cy, radius, paint);
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xffedf5ff); paint.setTextAlign(Paint.Align.CENTER);
        float h = getHeight() / density; paint.setFakeBoldText(true); paint.setTextSize(Math.max(13, Math.min(26, h * .09f)) * density);
        if (count.length() == 0) paint.setTextSize(Math.max(12, Math.min(18, h * .07f)) * density);
        if (count.length() == 0) { canvas.drawText("Toque para", cx, cy - 4 * density, paint); canvas.drawText("começar", cx, cy + paint.getTextSize(), paint); } else canvas.drawText(word, cx, cy - 4 * density, paint);
        if (count.length() > 0) { paint.setFakeBoldText(false); paint.setTextSize(Math.max(18, Math.min(52, h * .16f)) * density); canvas.drawText(count, cx, cy + paint.getTextSize() * .9f, paint); }
        if (start != 0) postInvalidateDelayed(40);
    }
}
