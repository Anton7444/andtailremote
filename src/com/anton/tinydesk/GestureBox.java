package com.anton.tinydesk;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.widget.FrameLayout;

/**
 * Sits around the viewer and takes over the two-finger scroll gesture.
 * <p>
 * The TailRemote page turns two-finger movement into 1 wheel unit per CSS pixel, and Windows needs 120 units for a
 * single wheel notch, so a long swipe barely moves anything. Here the two-finger scroll is recognised natively,
 * multiplied by {@link #gain}, optionally continued as a fling, and handed to {@link Sink} (which feeds the page's
 * own wheel handling). Pinch-zoom, taps and everything else still go to the page untouched.
 * <p>
 * It can also stop the page's "hold a finger still for half a second to start dragging" behaviour, which is what
 * selects text on the PC by accident.
 */
final class GestureBox extends FrameLayout {
    interface Sink {
        /** Wheel deltas in the page's units (positive y = scroll down). */
        void scroll(float dx, float dy);
    }

    float gain = 3f;
    boolean natural = true;      // content follows the fingers
    boolean fling = true;
    boolean nativeScroll = true; // false = leave two-finger gestures to the page completely
    boolean suppressHold = true; // true = no hold-to-drag
    Sink sink;

    private static final int IDLE = 0, PAIR = 1, SCROLL = 2, PASS = 3, ENDING = 4;
    private static final long HOLD_MS = 380;

    private final Handler h = new Handler(Looper.getMainLooper());
    private final float dp;
    private int mode = IDLE;

    // two-finger state (pixels)
    private float c0x, c0y, s0, lastX, lastY;
    private final long[] st = new long[8];
    private final float[] sx = new float[8], sy = new float[8];
    private int sn;

    // fling (dp per second)
    private float vx, vy;
    private long flingAt;
    private boolean flinging;

    // hold suppression
    private float holdX, holdY, holdSx, holdSy;
    private int holdSrc;
    private boolean holding;

    GestureBox(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
    }

    private final Runnable flingTick = new Runnable() {
        @Override
        public void run() {
            if (!flinging) return;
            long now = SystemClock.uptimeMillis();
            float dt = Math.min(0.05f, (now - flingAt) / 1000f);
            flingAt = now;
            float k = (float) Math.exp(-dt / 0.40f);
            vx *= k;
            vy *= k;
            if (Math.hypot(vx, vy) < 60f) {
                flinging = false;
                return;
            }
            emit(vx * dt, vy * dt);
            h.postDelayed(this, 16);
        }
    };

    private final Runnable holdTick = new Runnable() {
        @Override
        public void run() {
            if (!holding) return;
            // Restart the page's finger-down so its 0.5 s hold timer never fires while the finger rests.
            long now = SystemClock.uptimeMillis();
            MotionEvent c = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, holdX, holdY, 0);
            c.setSource(holdSrc);
            GestureBox.super.dispatchTouchEvent(c);
            c.recycle();
            MotionEvent d = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, holdX, holdY, 0);
            d.setSource(holdSrc);
            GestureBox.super.dispatchTouchEvent(d);
            d.recycle();
            holdSx = holdX;
            holdSy = holdY;
            h.postDelayed(this, HOLD_MS);
        }
    };

    /** Finger movement in dp -> wheel units. */
    private void emit(float fdx, float fdy) {
        if (sink == null) return;
        float s = natural ? -gain : gain;
        sink.scroll(fdx * s, fdy * s);
    }

    private void stopFling() {
        flinging = false;
        h.removeCallbacks(flingTick);
    }

    private void stopHold() {
        holding = false;
        h.removeCallbacks(holdTick);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stopFling();
        stopHold();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        int act = ev.getActionMasked();
        int n = ev.getPointerCount();

        // ---- hold-to-drag suppression (single finger only) ----
        if (suppressHold) {
            if (act == MotionEvent.ACTION_DOWN) {
                holdX = holdSx = ev.getX();
                holdY = holdSy = ev.getY();
                holdSrc = ev.getSource();
                holding = true;
                h.removeCallbacks(holdTick);
                h.postDelayed(holdTick, HOLD_MS);
            } else if (n == 1 && act == MotionEvent.ACTION_MOVE) {
                holdX = ev.getX();
                holdY = ev.getY();
                if (Math.hypot(holdX - holdSx, holdY - holdSy) > 3f * dp) stopHold(); // the page clears its own timer too
            } else if (n != 1 || act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                stopHold();
            }
        }

        if (act == MotionEvent.ACTION_DOWN) {
            stopFling();
            mode = IDLE;
        }
        if (!nativeScroll) return super.dispatchTouchEvent(ev);

        switch (act) {
            case MotionEvent.ACTION_POINTER_DOWN:
                if (n == 2) {
                    mode = PAIR;
                    c0x = cx(ev);
                    c0y = cy(ev);
                    s0 = span(ev);
                    sn = 0;
                    return super.dispatchTouchEvent(ev);
                }
                mode = PASS;
                break;
            case MotionEvent.ACTION_MOVE:
                if (mode == PAIR && n == 2) {
                    float x = cx(ev), y = cy(ev);
                    float dc = (float) Math.hypot(x - c0x, y - c0y);
                    float ds = Math.abs(span(ev) - s0);
                    if (Math.max(dc, ds) < 10f * dp) break;
                    if (ds >= 14f * dp && ds >= 1.6f * dc) {
                        mode = PASS; // a pinch: the page zooms
                        break;
                    }
                    if (dc >= 10f * dp) {
                        // it is a scroll: end the page's gesture without a click and take over
                        MotionEvent c = MotionEvent.obtain(ev);
                        c.setAction(MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(c);
                        c.recycle();
                        mode = SCROLL;
                        lastX = c0x;
                        lastY = c0y;
                        scrollMove(ev);
                        return true;
                    }
                    break;
                }
                if (mode == SCROLL) {
                    if (n == 2) scrollMove(ev);
                    return true;
                }
                if (mode == ENDING) return true;
                break;
            case MotionEvent.ACTION_POINTER_UP:
                if (mode == SCROLL) {
                    endScroll();
                    mode = ENDING;
                    return true;
                }
                if (mode == PAIR) mode = PASS; // fingers lifted without moving: leave the tap to the page
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                boolean mine = mode == SCROLL || mode == ENDING;
                if (mode == SCROLL) endScroll();
                mode = IDLE;
                if (mine) return true;
                break;
            default:
                break;
        }
        if (mode == SCROLL || mode == ENDING) return true;
        return super.dispatchTouchEvent(ev);
    }

    private void scrollMove(MotionEvent ev) {
        float x = cx(ev), y = cy(ev);
        long t = ev.getEventTime();
        if (sn == st.length) {
            System.arraycopy(st, 1, st, 0, sn - 1);
            System.arraycopy(sx, 1, sx, 0, sn - 1);
            System.arraycopy(sy, 1, sy, 0, sn - 1);
            sn--;
        }
        st[sn] = t;
        sx[sn] = x;
        sy[sn] = y;
        sn++;
        emit((x - lastX) / dp, (y - lastY) / dp);
        lastX = x;
        lastY = y;
    }

    private void endScroll() {
        if (!fling || sn < 2) return;
        long tEnd = st[sn - 1];
        if (SystemClock.uptimeMillis() - tEnd > 80) return; // the fingers rested before lifting
        int i = sn - 1;
        while (i > 0 && tEnd - st[i - 1] <= 100) i--;
        long dt = tEnd - st[i];
        if (dt < 8) return;
        float fx = (sx[sn - 1] - sx[i]) / dp / (dt / 1000f);
        float fy = (sy[sn - 1] - sy[i]) / dp / (dt / 1000f);
        float sp = (float) Math.hypot(fx, fy);
        if (sp < 250f) return;
        if (sp > 5000f) {
            fx *= 5000f / sp;
            fy *= 5000f / sp;
        }
        vx = fx;
        vy = fy;
        flingAt = SystemClock.uptimeMillis();
        flinging = true;
        h.removeCallbacks(flingTick);
        h.post(flingTick);
    }

    private static float cx(MotionEvent e) {
        return (e.getX(0) + e.getX(1)) / 2f;
    }

    private static float cy(MotionEvent e) {
        return (e.getY(0) + e.getY(1)) / 2f;
    }

    private static float span(MotionEvent e) {
        return (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
    }
}
