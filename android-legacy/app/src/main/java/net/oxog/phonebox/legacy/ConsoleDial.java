package net.oxog.phonebox.legacy;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/** The app console's dial (console.js): a finger turning round the ring clicks every 24 degrees; a tap on the knob presses it. */
final class ConsoleDial extends View {
    interface Listener { void turned(int direction); void pressed(); }
    private static final float STEP_DEG = 24f;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG); private final Listener listener; private final int accent; private final float density;
    private float angle, turned, moved, last; private boolean onKnob, tracking;

    ConsoleDial(android.content.Context c, Listener listener, int accent, float density) { super(c); this.listener = listener; this.accent = accent; this.density = density; setClickable(true); }

    private float at(float x, float y) { return (float)Math.toDegrees(Math.atan2(y - getHeight() / 2f, x - getWidth() / 2f)); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f, size = Math.min(getWidth(), getHeight()), dist = (float)Math.hypot(e.getX() - cx, e.getY() - cy);
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN: if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true); onKnob = dist < size * .32f; last = at(e.getX(), e.getY()); turned = 0; moved = 0; tracking = true; return true;
            case MotionEvent.ACTION_MOVE: {
                if (!tracking) return true;
                float now = at(e.getX(), e.getY());
                if (dist < size * .2f) { last = now; return true; } // near the centre a tiny jitter is a big angle
                float delta = now - last; if (delta > 180) delta -= 360; else if (delta < -180) delta += 360;
                last = now; angle += delta; turned += delta; moved += Math.abs(delta);
                while (Math.abs(turned) >= STEP_DEG) { int dir = turned > 0 ? 1 : -1; turned -= dir * STEP_DEG; listener.turned(dir); }
                invalidate(); return true;
            }
            case MotionEvent.ACTION_UP: if (tracking && moved < 6 && onKnob) listener.pressed(); tracking = false; return true;
            case MotionEvent.ACTION_CANCEL: tracking = false; return true;
        }
        return super.onTouchEvent(e);
    }

    @Override protected void onDraw(Canvas canvas) {
        float size = Math.min(getWidth(), getHeight()), cx = getWidth() / 2f, cy = getHeight() / 2f, r = size / 2f - 3 * density;
        paint.setStyle(Paint.Style.FILL); paint.setColor(0x0fffffff); canvas.drawCircle(cx, cy, r, paint);
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2 * density); paint.setColor(0x24ffffff); canvas.drawCircle(cx, cy, r, paint);
        canvas.save(); canvas.rotate(angle, cx, cy);
        paint.setStyle(Paint.Style.FILL); paint.setColor(0x1affffff); canvas.drawCircle(cx, cy, r * .62f, paint);
        paint.setColor(accent); canvas.drawCircle(cx, cy - r * .46f, 4 * density, paint);
        canvas.restore();
    }
}
