package net.oxog.phonebox.legacy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** Offline Lucide icon font, loaded once only when a configured icon is needed. */
final class LucideIcons {
    private final Typeface font;
    private final JSONObject codepoints, emojis;

    LucideIcons(Context context) throws Exception {
        font = Typeface.createFromAsset(context.getAssets(), "lucide/lucide.ttf");
        codepoints = read(context, "lucide/codepoints.json");
        emojis = read(context, "lucide/emoji.json");
    }
    private static JSONObject read(Context context, String name) throws Exception {
        InputStream in = context.getAssets().open(name);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] buffer = new byte[4096]; int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            return new JSONObject(out.toString("UTF-8"));
        } finally { in.close(); }
    }
    Drawable icon(String configured, int size, int color) {
        if (configured == null || configured.length() > 128) return null;
        String value = configured.trim().replace("\ufe0f", "");
        String name = value.startsWith("lucide:") ? value.substring(7) : emojis.optString(value, "");
        int codepoint = codepoints.optInt(name, 0);
        if (codepoint < 0xe000 || codepoint > 0xf8ff) return null;
        return new Glyph(font, (char)codepoint, size, color);
    }
    private static final class Glyph extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String character;
        Glyph(Typeface font, char character, int size, int color) {
            this.character = String.valueOf(character); paint.setColor(color); paint.setTypeface(font); paint.setTextSize(size); paint.setTextAlign(Paint.Align.CENTER); setBounds(0, 0, size, size);
        }
        @Override public void draw(Canvas canvas) {
            Paint.FontMetrics f; paint.setTextSize(getBounds().height()); f = paint.getFontMetrics();
            canvas.drawText(character, getBounds().exactCenterX(), getBounds().exactCenterY() - (f.ascent + f.descent) / 2, paint);
        }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
