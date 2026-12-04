package net.oxog.phonebox.legacy;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** Static approximation of the panel's ambient background, with no per-frame animation. */
final class PageBackground extends Drawable {
    private final int base;
    private final Paint fill = new Paint();
    private final Paint primary = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint secondary = new Paint(Paint.ANTI_ALIAS_FLAG);

    PageBackground(int baseColor, int accent, boolean subdued) {
        base = baseColor;
        int strength = subdued ? 45 : 100;
        int rgb = accent & 0x00ffffff;
        primary.setShader(new RadialGradient(0, 0, .7f,
                new int[] { Color.argb(41 * strength / 100, Color.red(rgb), Color.green(rgb), Color.blue(rgb)), rgb },
                null, Shader.TileMode.CLAMP));
        secondary.setShader(new RadialGradient(0, 0, .7f,
                new int[] { Color.argb(15 * strength / 100, Color.red(rgb), Color.green(rgb), Color.blue(rgb)), rgb },
                null, Shader.TileMode.CLAMP));
    }

    @Override public void draw(Canvas canvas) {
        android.graphics.Rect r = getBounds();
        fill.setColor(base); canvas.drawRect(r, fill);
        canvas.save(); canvas.translate(r.left + r.width() * .78f, r.top + r.height() * .30f);
        canvas.scale(r.width() * .60f, r.height() * .80f); canvas.drawCircle(0, 0, .7f, primary); canvas.restore();
        canvas.save(); canvas.translate(r.left + r.width() * .10f, r.top + r.height());
        canvas.scale(r.width() * .50f, r.height() * .60f); canvas.drawCircle(0, 0, .7f, secondary); canvas.restore();
    }
    @Override public void setAlpha(int alpha) { fill.setAlpha(alpha); primary.setAlpha(alpha); secondary.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { fill.setColorFilter(filter); primary.setColorFilter(filter); secondary.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
