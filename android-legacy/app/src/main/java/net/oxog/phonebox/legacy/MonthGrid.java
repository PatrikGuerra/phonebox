package net.oxog.phonebox.legacy;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Month grid from the original's W.calendar: narrow weekday row, weekends tinted, other months dimmed, today filled. */
final class MonthGrid extends View {
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG); private final float d;
    private int textColor, mutedColor, todayColor; private int firstDay = java.util.Calendar.SUNDAY; private long now;
    MonthGrid(android.content.Context c, int textColor, int mutedColor, int todayColor) { super(c); d = c.getResources().getDisplayMetrics().density; this.textColor = textColor; this.mutedColor = mutedColor; this.todayColor = todayColor; text.setTextAlign(Paint.Align.CENTER); fill.setColor(todayColor); }
    void show(long millis, int weekStart, java.util.TimeZone zone) { now = millis; firstDay = weekStart; this.zone = zone; invalidate(); }
    private java.util.TimeZone zone = java.util.TimeZone.getDefault();
    @Override protected void onDraw(Canvas canvas) {
        java.util.Calendar c = java.util.Calendar.getInstance(zone); c.setTimeInMillis(now); int today = c.get(java.util.Calendar.DAY_OF_MONTH), days = c.getActualMaximum(java.util.Calendar.DAY_OF_MONTH);
        c.set(java.util.Calendar.DAY_OF_MONTH, 1); int lead = (c.get(java.util.Calendar.DAY_OF_WEEK) - firstDay + 7) % 7; c.add(java.util.Calendar.DAY_OF_MONTH, -1); int prevDays = c.get(java.util.Calendar.DAY_OF_MONTH);
        int weeks = (lead + days + 6) / 7; float colW = getWidth() / 7f, headH = Math.min(18 * d, getHeight() * .14f), rowH = (getHeight() - headH) / weeks;
        float size = Math.max(10 * d, Math.min(17 * d, Math.min(rowH * .42f, colW * .42f))); // the original caps day numbers at 15 px
        java.text.SimpleDateFormat weekday = new java.text.SimpleDateFormat("EEE", java.util.Locale.getDefault());
        text.setFakeBoldText(true); text.setTextSize(Math.max(9 * d, size * .72f)); java.util.Calendar h = java.util.Calendar.getInstance();
        for (int i = 0; i < 7; i++) { int day = (firstDay - 1 + i) % 7 + 1; h.set(java.util.Calendar.DAY_OF_WEEK, day); boolean weekend = day == java.util.Calendar.SATURDAY || day == java.util.Calendar.SUNDAY;
            text.setColor(weekend ? 0xfffca5a5 : mutedColor); canvas.drawText(weekday.format(h.getTime()).substring(0, 1).toUpperCase(java.util.Locale.getDefault()), colW * (i + .5f), headH * .8f, text); }
        text.setTextSize(size); text.setFakeBoldText(true); android.graphics.RectF cell = new android.graphics.RectF();
        for (int i = 0; i < weeks * 7; i++) {
            int n = i - lead + 1; boolean out = n < 1 || n > days; int shown = n < 1 ? prevDays + n : n > days ? n - days : n; int day = (firstDay - 1 + i) % 7 + 1; boolean weekend = day == java.util.Calendar.SATURDAY || day == java.util.Calendar.SUNDAY;
            float cx = colW * (i % 7 + .5f), cy = headH + rowH * (i / 7 + .5f);
            if (!out && n == today) { float w = Math.min(colW - 2 * d, size * 2.4f), hh = Math.min(rowH - 2 * d, size * 2.2f); cell.set(cx - w / 2, cy - hh / 2, cx + w / 2, cy + hh / 2); canvas.drawRoundRect(cell, 8 * d, 8 * d, fill); }
            text.setColor(out ? mutedColor & 0x00ffffff | 0x55000000 : !out && n == today ? 0xff06080b : weekend ? 0xfffca5a5 : textColor);
            canvas.drawText(String.valueOf(shown), cx, cy + size * .36f, text);
        }
    }
}
