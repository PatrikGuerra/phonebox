package net.oxog.phonebox.legacy;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** The moon drawn to its phase, like the original's moonLitPath (sky.js): lit edge plus an elliptical terminator. */
final class MoonDisc extends Drawable {
    static final double SYNODIC = 29.530588853;
    private final Paint dark = new Paint(Paint.ANTI_ALIAS_FLAG), lit = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private double age;

    MoonDisc(int litColor, int darkColor, int ringColor, float ringWidth) {
        lit.setColor(litColor); dark.setColor(darkColor); ring.setColor(ringColor); ring.setStyle(Paint.Style.STROKE); ring.setStrokeWidth(ringWidth);
    }
    /** Days since the last new moon, from the same reference new moon as the original (2000-01-06 18:14 UTC). */
    static double age(long millis) { return ((millis - 947182440000L) / 86400000.0 % SYNODIC + SYNODIC) % SYNODIC; }
    static double illumination(double age) { return (1 - Math.cos(2 * Math.PI * age / SYNODIC)) / 2; }
    static int phase(double age) { return (int)Math.floor((age + SYNODIC / 16) % SYNODIC / (SYNODIC / 8)); }
    void setAge(double days) { age = days; invalidateSelf(); }

    @Override public void draw(Canvas canvas) {
        RectF b = new RectF(getBounds()); float r = Math.min(b.width(), b.height()) / 2 - ring.getStrokeWidth(), cx = b.centerX(), cy = b.centerY();
        if (dark.getColor() != 0) canvas.drawCircle(cx, cy, r, dark);
        if (ring.getColor() != 0) canvas.drawCircle(cx, cy, r, ring);
        double illum = illumination(age); boolean waxing = age < SYNODIC / 2, gibbous = illum > .5;
        float rx = (float)Math.abs(Math.cos(2 * Math.PI * age / SYNODIC)) * r;
        RectF disc = new RectF(cx - r, cy - r, cx + r, cy + r), terminator = new RectF(cx - rx, cy - r, cx + rx, cy + r);
        path.reset(); path.moveTo(cx, cy - r);
        // Waxing: the right half is lit; the terminator bulges left past the middle when gibbous. Waning mirrors it.
        path.arcTo(disc, -90, waxing ? 180 : -180);
        path.arcTo(terminator, 90, waxing == gibbous ? 180 : -180);
        path.close(); canvas.drawPath(path, lit);
    }
    @Override public void setAlpha(int alpha) { lit.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { lit.setColorFilter(filter); dark.setColorFilter(filter); ring.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
