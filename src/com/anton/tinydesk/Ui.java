package com.anton.tinydesk;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.SeekBar;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** Small helpers for the app's own bottom sheets, so dialogs look like part of the app. */
final class Ui {
    private Ui() {
    }

    static final int ACCENT = 0xFF2F6BFF;
    static final int DANGER = 0xFFE5484D;

    static final class Pal {
        final boolean dark;
        final int bg, card, txt, sub, pill, line;

        Pal(boolean dark) {
            this.dark = dark;
            bg = dark ? 0xFF0F1115 : 0xFFF0F3F8;
            card = dark ? 0xFF1B1E26 : 0xFFFFFFFF;
            txt = dark ? 0xFFF2F4F8 : 0xFF111111;
            sub = dark ? 0xFF8B93A5 : 0xFF6B7385;
            pill = dark ? 0xFF2A2E38 : 0xFFE9EDF4;
            line = dark ? 0xFF2A2E38 : 0xFFE6E9F0;
        }
    }

    static int dp(Context c, int v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    static GradientDrawable round(Context c, int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    /** A bottom sheet with a title and a body; the caller shows it. */
    static Dialog sheet(Activity a, Pal p, String title, View body) {
        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        FrameLayout wrap = new FrameLayout(a);
        wrap.setPadding(dp(a, 10), 0, dp(a, 10), dp(a, 10));
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(a, p.card, 24));
        box.setPadding(dp(a, 20), dp(a, 18), dp(a, 20), dp(a, 14));
        if (title != null) {
            TextView t = new TextView(a);
            t.setText(title);
            t.setTextSize(18);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            t.setTextColor(p.txt);
            t.setPadding(0, 0, 0, dp(a, 8));
            box.addView(t);
        }
        box.addView(body, new LinearLayout.LayoutParams(-1, -2));
        wrap.addView(box, new FrameLayout.LayoutParams(-1, -2));
        d.setContentView(wrap);
        Window w = d.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setGravity(Gravity.BOTTOM);
        w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        w.setDimAmount(0.55f);
        return d;
    }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    /** A tappable settings-style row: label (and optional note) on the left, value and chevron on the right. */
    static View row(Context c, Pal p, String label, String note, String value, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(c, 56));
        LinearLayout left = column(c);
        TextView t = new TextView(c);
        t.setText(label);
        t.setTextSize(16);
        t.setTextColor(p.txt);
        left.addView(t);
        if (note != null) {
            TextView n = new TextView(c);
            n.setText(note);
            n.setTextSize(12);
            n.setTextColor(p.sub);
            n.setPadding(0, dp(c, 2), dp(c, 12), 0);
            left.addView(n);
        }
        r.addView(left, new LinearLayout.LayoutParams(0, -2, 1f));
        if (value != null) {
            TextView v = new TextView(c);
            v.setText(value);
            v.setTextSize(15);
            v.setTextColor(p.sub);
            r.addView(v);
            TextView ch = new TextView(c);
            ch.setText("\u203A");
            ch.setTextSize(22);
            ch.setTextColor(p.sub);
            ch.setPadding(dp(c, 8), 0, 0, dp(c, 2));
            r.addView(ch);
        }
        if (click != null) r.setOnClickListener(click);
        return r;
    }

    static View switchRow(Context c, Pal p, String label, String note, boolean on, final Consumer<Boolean> change) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(c, 56));
        LinearLayout left = column(c);
        TextView t = new TextView(c);
        t.setText(label);
        t.setTextSize(16);
        t.setTextColor(p.txt);
        left.addView(t);
        if (note != null) {
            TextView n = new TextView(c);
            n.setText(note);
            n.setTextSize(12);
            n.setTextColor(p.sub);
            n.setPadding(0, dp(c, 2), dp(c, 12), 0);
            left.addView(n);
        }
        r.addView(left, new LinearLayout.LayoutParams(0, -2, 1f));
        final Switch s = new Switch(c);
        s.setChecked(on);
        int[][] st = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(st, new int[]{0xFFFFFFFF, p.dark ? 0xFFB0B7C6 : 0xFFFFFFFF}));
        s.setTrackTintList(new ColorStateList(st, new int[]{ACCENT, p.dark ? 0xFF3A3F4C : 0xFFC9CED9}));
        s.setOnCheckedChangeListener((b, v) -> change.accept(v));
        r.addView(s);
        r.setOnClickListener(v -> s.toggle());
        return r;
    }

    /** Label with the current value on the right and a slider below; values are integers min..max. */
    static View sliderRow(Context c, Pal p, String label, String note, final int min, int max, int value,
                          final java.util.function.IntFunction<String> fmt, final IntConsumer change) {
        LinearLayout col = column(c);
        col.setPadding(0, dp(c, 10), 0, dp(c, 8));
        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = new TextView(c);
        t.setText(label);
        t.setTextSize(16);
        t.setTextColor(p.txt);
        top.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView val = new TextView(c);
        val.setText(fmt.apply(value));
        val.setTextSize(15);
        val.setTextColor(ACCENT);
        val.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(val);
        col.addView(top);
        if (note != null) {
            TextView n = new TextView(c);
            n.setText(note);
            n.setTextSize(12);
            n.setTextColor(p.sub);
            n.setPadding(0, dp(c, 2), 0, 0);
            col.addView(n);
        }
        SeekBar sb = new SeekBar(c);
        sb.setMax(max - min);
        sb.setProgress(value - min);
        sb.setProgressTintList(ColorStateList.valueOf(ACCENT));
        sb.setThumbTintList(ColorStateList.valueOf(ACCENT));
        sb.setProgressBackgroundTintList(ColorStateList.valueOf(p.dark ? 0xFF3A3F4C : 0xFFC9CED9));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar b, int pr, boolean fromUser) {
                val.setText(fmt.apply(pr + min));
                if (fromUser) change.accept(pr + min);
            }

            @Override
            public void onStartTrackingTouch(SeekBar b) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar b) {
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(c, 6);
        col.addView(sb, lp);
        return col;
    }

    static View divider(Context c, Pal p) {
        View v = new View(c);
        v.setBackgroundColor(p.line);
        v.setLayoutParams(new LinearLayout.LayoutParams(-1, 1));
        return v;
    }

    static TextView button(Context c, String text, int bg, int fg) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(15);
        t.setTextColor(fg);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 20), dp(c, 12), dp(c, 20), dp(c, 12));
        t.setBackground(round(c, bg, 24));
        return t;
    }

    /** Sheet with a list of options and a check mark on the selected one. */
    static void choose(Activity a, Pal p, String title, String[] opts, int selected, final IntConsumer pick) {
        LinearLayout body = column(a);
        final Dialog[] d = new Dialog[1];
        for (int i = 0; i < opts.length; i++) {
            final int idx = i;
            LinearLayout r = new LinearLayout(a);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setMinimumHeight(dp(a, 52));
            TextView t = new TextView(a);
            t.setText(opts[i]);
            t.setTextSize(16);
            t.setTextColor(i == selected ? ACCENT : p.txt);
            r.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
            if (i == selected) {
                TextView ck = new TextView(a);
                ck.setText("\u2713");
                ck.setTextSize(18);
                ck.setTextColor(ACCENT);
                r.addView(ck);
            }
            r.setOnClickListener(v -> {
                d[0].dismiss();
                pick.accept(idx);
            });
            body.addView(r);
        }
        d[0] = sheet(a, p, title, body);
        d[0].show();
    }

    /** Message sheet with Cancel and a confirm button. */
    static void confirm(Activity a, Pal p, String title, String msg, String ok, boolean danger, final Runnable onOk) {
        LinearLayout body = column(a);
        if (msg != null) {
            TextView m = new TextView(a);
            m.setText(msg);
            m.setTextSize(14);
            m.setTextColor(p.sub);
            m.setLineSpacing(0, 1.2f);
            m.setPadding(0, 0, 0, dp(a, 10));
            body.addView(m);
        }
        final Dialog[] d = new Dialog[1];
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(a, 8), 0, 0);
        TextView no = button(a, Pref.t("取消", "Cancel"), p.pill, p.txt);
        no.setOnClickListener(v -> d[0].dismiss());
        TextView yes = button(a, ok, danger ? DANGER : ACCENT, 0xFFFFFFFF);
        yes.setOnClickListener(v -> {
            d[0].dismiss();
            onOk.run();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        row.addView(no, lp);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, -2, 1f);
        lp2.leftMargin = dp(a, 10);
        row.addView(yes, lp2);
        body.addView(row);
        d[0] = sheet(a, p, title, body);
        d[0].show();
    }

    /** Sheet with a one-line text field. */
    static void input(Activity a, Pal p, String title, String hint, String initial, String ok, final Consumer<String> done) {
        LinearLayout body = column(a);
        final EditText e = new EditText(a);
        e.setSingleLine();
        e.setText(initial == null ? "" : initial);
        e.setHint(hint);
        e.setTextSize(16);
        e.setTextColor(p.txt);
        e.setHintTextColor(p.sub);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        e.setBackground(round(a, p.pill, 14));
        e.setPadding(dp(a, 14), dp(a, 12), dp(a, 14), dp(a, 12));
        e.setSelectAllOnFocus(true);
        body.addView(e, new LinearLayout.LayoutParams(-1, -2));
        final Dialog[] d = new Dialog[1];
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(a, 14), 0, 0);
        TextView no = button(a, Pref.t("取消", "Cancel"), p.pill, p.txt);
        no.setOnClickListener(v -> d[0].dismiss());
        TextView yes = button(a, ok, ACCENT, 0xFFFFFFFF);
        yes.setOnClickListener(v -> {
            String s = e.getText().toString().trim();
            if (s.isEmpty()) return;
            d[0].dismiss();
            done.accept(s);
        });
        row.addView(no, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, -2, 1f);
        lp2.leftMargin = dp(a, 10);
        row.addView(yes, lp2);
        body.addView(row);
        d[0] = sheet(a, p, title, body);
        d[0].getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        d[0].show();
        e.requestFocus();
    }

    /** A simple monitor glyph, used where a computer has no screenshot yet. */
    static final class MonitorView extends View {
        private final Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);

        MonitorView(Context c, int color) {
            super(c);
            pt.setColor(color);
            pt.setStyle(Paint.Style.STROKE);
            pt.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            float s = Math.min(w, h);
            pt.setStrokeWidth(Math.max(2f, s * 0.05f));
            float cx = w / 2f, cy = h / 2f;
            float bw = s * 0.62f, bh = s * 0.42f;
            RectF r = new RectF(cx - bw / 2, cy - bh / 2 - s * 0.05f, cx + bw / 2, cy + bh / 2 - s * 0.05f);
            cv.drawRoundRect(r, s * 0.06f, s * 0.06f, pt);
            cv.drawLine(cx, r.bottom, cx, r.bottom + s * 0.1f, pt);
            cv.drawLine(cx - s * 0.14f, r.bottom + s * 0.1f, cx + s * 0.14f, r.bottom + s * 0.1f, pt);
        }
    }
}
