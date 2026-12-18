package com.anton.tinydesk;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int REQ_SCAN = 1;
    private static final int BLUE = 0xFF2F6BFF;

    private final Handler h = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private final Map<String, Boolean> state = new HashMap<>();
    private final Map<String, Integer> fails = new HashMap<>();
    private final java.util.Set<String> probing = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());
    private LinearLayout list;
    private String lastSig = "";
    private boolean resumed;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!resumed) return;
            probeAll();
            h.postDelayed(this, 4000);
        }
    };

    private boolean dark;
    private Ui.Pal pal;
    private int cBg, cCard, cTxt, cSub, cPill, cSec;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Pref.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        dark = Pref.dark(this);
        pal = new Ui.Pal(dark);
        setTheme(dark ? R.style.D : R.style.T);
        super.onCreate(b);
        cBg = dark ? 0xFF0F1115 : 0xFFF0F3F8;
        cCard = dark ? 0xFF1B1E26 : 0xFFFFFFFF;
        cTxt = dark ? 0xFFF2F4F8 : 0xFF111111;
        cSub = dark ? 0xFF8B93A5 : 0xFF9AA2B3;
        cPill = dark ? 0xFF2A2E38 : 0xFFE2E6EE;
        cSec = dark ? 0xFF9AA2B3 : 0xFF6B7385;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(cBg);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(20), dp(24), dp(16), dp(8));

        TextView title = new TextView(this);
        title.setText(Pref.t("遠程控制", "Remote Access"));
        title.setTextSize(30);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(cTxt);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView plus = new TextView(this);
        plus.setText("+");
        plus.setTextSize(30);
        plus.setGravity(Gravity.CENTER);
        plus.setTextColor(cTxt);
        plus.setIncludeFontPadding(false);
        plus.setBackground(round(cPill, 24));
        plus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivityForResult(new Intent(MainActivity.this, ScanActivity.class), REQ_SCAN);
            }
        });
        TextView more = new TextView(this);
        more.setText("\u22EF");
        more.setTextSize(24);
        more.setGravity(Gravity.CENTER);
        more.setTextColor(cTxt);
        more.setIncludeFontPadding(false);
        more.setBackground(round(cPill, 24));
        more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                settings();
            }
        });
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(dp(48), dp(48));
        mp.rightMargin = dp(10);
        head.addView(more, mp);
        head.addView(plus, new LinearLayout.LayoutParams(dp(48), dp(48)));
        root.addView(head);

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setBackgroundColor(cBg);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(16), dp(4), dp(16), dp(24));
        sv.addView(list, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        render(true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        render(false); // pick up a new name / screenshot after coming back from a session
        h.removeCallbacks(tick);
        h.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        h.removeCallbacks(tick);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        pool.shutdownNow();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_SCAN && res == RESULT_OK && data != null) {
            String err = Store.add(this, data.getStringExtra("text"));
            if (err != null) Toast.makeText(this, err, Toast.LENGTH_SHORT).show();
            else Toast.makeText(this, Pref.t("已新增設備", "Device added"), Toast.LENGTH_SHORT).show();
            render(true);
            probeAll();
        }
    }

    private void probeAll() {
        for (final Store.Dev d : Store.load(this)) {
            final String key = Store.key(d.url);
            final String host = Store.host(d.url);
            final int port = Store.port(d.url);
            if (host == null || !probing.add(key)) continue; // one probe per device at a time
            pool.execute(new Runnable() {
                @Override
                public void run() {
                    // the first packet over a VPN tunnel can take a couple of seconds to wake it up, so try twice
                    boolean ok = false;
                    for (int t = 0; t < 2 && !ok; t++) {
                        Socket s = new Socket();
                        try {
                            s.connect(new InetSocketAddress(host, port), 3000);
                            ok = true;
                        } catch (Exception ignored) {
                        } finally {
                            try {
                                s.close();
                            } catch (Exception ignored) {
                            }
                        }
                    }
                    final boolean res = ok;
                    probing.remove(key);
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            Boolean old = state.get(key);
                            // a device that was online needs two failed rounds in a row before it is shown offline
                            Integer f = fails.get(key);
                            f = res ? 0 : (f == null ? 1 : f + 1);
                            fails.put(key, f);
                            if (!res && old != null && old && f < 2) return;
                            state.put(key, res);
                            if (old == null || old != res) render(false);
                        }
                    });
                }
            });
        }
    }

    private void render(boolean force) {
        List<Store.Dev> all = Store.load(this);
        StringBuilder sig = new StringBuilder();
        List<Store.Dev> on = new ArrayList<>();
        List<Store.Dev> off = new ArrayList<>();
        for (Store.Dev d : all) {
            Boolean s = state.get(Store.key(d.url));
            boolean o = s != null && s;
            (o ? on : off).add(d);
            sig.append(d.name).append('|').append(d.url).append('|').append(o).append('|')
                    .append(Store.thumb(this, d.url).lastModified()).append(';');
        }
        if (!force && sig.toString().equals(lastSig)) return;
        lastSig = sig.toString();

        list.removeAllViews();
        if (all.isEmpty()) {
            TextView t = new TextView(this);
            t.setText(Pref.t("還沒有設備\n點右上角 + 掃描電腦上的 QR 碼", "No devices yet\nTap + to scan the QR code on your PC"));
            t.setTextSize(15);
            t.setGravity(Gravity.CENTER);
            t.setTextColor(cSec);
            t.setLineSpacing(0, 1.3f);
            list.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(300)));
            return;
        }
        if (!on.isEmpty()) {
            section(Pref.t("在線 ", "Online ") + on.size());
            for (Store.Dev d : on) card(d, true);
        }
        if (!off.isEmpty()) {
            section(Pref.t("離線設備 ", "Offline ") + off.size());
            for (Store.Dev d : off) card(d, false);
        }
    }

    private void section(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(16);
        t.setTextColor(cSec);
        t.setPadding(dp(4), dp(16), 0, dp(8));
        list.addView(t);
    }

    private void card(final Store.Dev d, boolean online) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setBackground(round(cCard, 18));
        c.setClipToOutline(true);

        // thumbnail: last screenshot of the computer, else a monitor glyph
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(dp(128), dp(88));
        android.widget.FrameLayout th = new android.widget.FrameLayout(this);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                online ? new int[]{0xFF0B1B4A, 0xFF2F6BFF} : new int[]{0xFF5B6475, 0xFF8A93A6});
        th.setBackground(g);
        Bitmap bm = null;
        java.io.File tf = Store.thumb(this, d.url);
        if (tf.exists()) {
            try {
                bm = BitmapFactory.decodeFile(tf.getPath());
            } catch (Throwable ignored) {
            }
        }
        if (bm != null) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageBitmap(bm);
            if (!online) {
                ColorMatrix cm = new ColorMatrix();
                cm.setSaturation(0f);
                iv.setColorFilter(new ColorMatrixColorFilter(cm));
                iv.setAlpha(0.55f);
            }
            th.addView(iv, new android.widget.FrameLayout.LayoutParams(-1, -1));
        } else {
            th.addView(new Ui.MonitorView(this, 0xCCFFFFFF), new android.widget.FrameLayout.LayoutParams(-1, -1));
        }
        if (online) {
            TextView badge = new TextView(this);
            badge.setText(Pref.t("● 就緒", "● Ready"));
            badge.setTextSize(11);
            badge.setTextColor(Color.WHITE);
            badge.setPadding(dp(8), dp(3), dp(8), dp(3));
            badge.setBackground(round(0x99000000, 10));
            android.widget.FrameLayout.LayoutParams bp = new android.widget.FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
            bp.setMargins(dp(6), dp(6), 0, 0);
            th.addView(badge, bp);
        }
        c.addView(th, tp);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(16), 0, dp(8), 0);
        TextView n = new TextView(this);
        n.setText(d.name);
        n.setTextSize(18);
        n.setSingleLine();
        n.setEllipsize(TextUtils.TruncateAt.END);
        n.setTextColor(online ? cTxt : cSub);
        info.addView(n);
        TextView sub = new TextView(this);
        sub.setText(Store.display(d.url));
        sub.setTextSize(12);
        sub.setSingleLine();
        sub.setEllipsize(TextUtils.TruncateAt.END);
        sub.setTextColor(cSub);
        info.addView(sub);
        c.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextSize(28);
        arrow.setTextColor(0xFF8A93A6);
        arrow.setPadding(0, 0, dp(16), dp(3));
        c.addView(arrow);

        c.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(MainActivity.this, ViewActivity.class);
                i.putExtra("url", d.url);
                i.putExtra("name", d.name);
                startActivity(i);
            }
        });
        c.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                options(d);
                return true;
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(88));
        lp.bottomMargin = dp(12);
        list.addView(c, lp);
    }

    private void options(final Store.Dev d) {
        LinearLayout body = Ui.column(this);
        final android.app.Dialog[] dlg = new android.app.Dialog[1];
        body.addView(Ui.row(this, pal, Pref.t("重新命名", "Rename"), null, null, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg[0].dismiss();
                rename(d);
            }
        }));
        body.addView(Ui.divider(this, pal));
        View del = Ui.row(this, pal, Pref.t("刪除", "Delete"), null, null, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg[0].dismiss();
                confirmDelete(d);
            }
        });
        ((TextView) ((LinearLayout) ((LinearLayout) del).getChildAt(0)).getChildAt(0)).setTextColor(Ui.DANGER);
        body.addView(del);
        dlg[0] = Ui.sheet(this, pal, d.name, body);
        dlg[0].show();
    }

    private void rename(final Store.Dev d) {
        Ui.input(this, pal, Pref.t("重新命名", "Rename"), Pref.t("名稱", "Name"), d.name,
                Pref.t("確定", "OK"), new java.util.function.Consumer<String>() {
                    @Override
                    public void accept(String in) {
                        String s = Store.clean(in);
                        if (s.isEmpty()) return;
                        List<Store.Dev> l = Store.load(MainActivity.this);
                        for (Store.Dev x : l) if (x.url.equals(d.url)) x.name = s;
                        Store.save(MainActivity.this, l);
                        render(true);
                    }
                });
    }

    private void confirmDelete(final Store.Dev d) {
        Ui.confirm(this, pal, Pref.t("刪除「" + d.name + "」？", "Delete \"" + d.name + "\"?"),
                Pref.t("只會從這支手機移除，電腦不受影響。", "Only removed from this phone; the PC is not affected."),
                Pref.t("刪除", "Delete"), true, new Runnable() {
                    @Override
                    public void run() {
                        List<Store.Dev> l = Store.load(MainActivity.this);
                        List<Store.Dev> r = new ArrayList<>();
                        for (Store.Dev x : l) if (!x.url.equals(d.url)) r.add(x);
                        Store.save(MainActivity.this, r);
                        Store.thumb(MainActivity.this, d.url).delete();
                        render(true);
                    }
                });
    }

    private void settings() {
        final String[] langs = {Pref.t("跟隨系統", "System"), "繁體中文", "English"};
        final String[] themes = {Pref.t("跟隨系統", "System"), Pref.t("淺色", "Light"), Pref.t("深色", "Dark")};
        LinearLayout body = Ui.column(this);
        final android.app.Dialog[] dlg = new android.app.Dialog[1];
        body.addView(Ui.row(this, pal, Pref.t("語言", "Language"), null, langs[Pref.get(this, "lang", 1)],
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        dlg[0].dismiss();
                        choose("lang", Pref.t("語言", "Language"), langs, 1);
                    }
                }));
        body.addView(Ui.divider(this, pal));
        body.addView(Ui.row(this, pal, Pref.t("外觀", "Appearance"), null, themes[Pref.get(this, "theme", 0)],
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        dlg[0].dismiss();
                        choose("theme", Pref.t("外觀", "Appearance"), themes, 0);
                    }
                }));
        body.addView(Ui.divider(this, pal));
        body.addView(Ui.switchRow(this, pal, Pref.t("返回手勢直接退出", "Back gesture exits instantly"),
                Pref.t("遠程畫面中按返回或從邊緣滑動，不再詢問確認",
                        "Back button or edge swipe leaves the session without asking"),
                Pref.get(this, "quick", 0) == 1, new java.util.function.Consumer<Boolean>() {
                    @Override
                    public void accept(Boolean on) {
                        Pref.set(MainActivity.this, "quick", on ? 1 : 0);
                    }
                }));
        body.addView(Ui.divider(this, pal));
        body.addView(Ui.sliderRow(this, pal, Pref.t("雙指滾動靈敏度", "Two-finger scroll speed"),
                Pref.t("數字越大滾得越快；電腦滾輪一格需要的移動量會變少",
                        "Higher = fewer finger movement per scroll notch on the PC"),
                5, 100, Pref.get(this, "scroll", 300) / 10, new java.util.function.IntFunction<String>() {
                    @Override
                    public String apply(int v) {
                        return (v / 10) + "." + (v % 10) + "\u00D7";
                    }
                }, new java.util.function.IntConsumer() {
                    @Override
                    public void accept(int v) {
                        Pref.set(MainActivity.this, "scroll", v * 10);
                    }
                }));
        body.addView(prefSwitch("fling", 1, Pref.t("雙指滾動慣性", "Scroll momentum"),
                Pref.t("放手後繼續滑一段", "Keep scrolling after lifting the fingers")));
        body.addView(prefSwitch("natural", 1, Pref.t("自然滾動方向", "Natural scroll direction"),
                Pref.t("手指往上滑，內容往上走（像手機）", "Content follows the fingers, like a phone")));
        body.addView(Ui.divider(this, pal));
        body.addView(prefSwitch("holddrag", 0, Pref.t("按住不動 0.5 秒開始拖曳", "Hold still 0.5 s to start dragging"),
                Pref.t("關閉可避免停一下就誤選文字", "Turn off to stop accidental text selection")));
        body.addView(prefSwitch("nscroll", 1, Pref.t("App 內建雙指滾動", "Built-in two-finger scroll"),
                Pref.t("雙指手勢異常時可關閉，改用網頁原本的", "Turn off to use the web page's own gesture")));
        String ver = "";
        try {
            ver = "TinyDesk " + getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        TextView vt = new TextView(this);
        vt.setText(ver);
        vt.setTextSize(12);
        vt.setTextColor(pal.sub);
        vt.setGravity(Gravity.CENTER);
        vt.setPadding(0, dp(10), 0, 0);
        body.addView(vt);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(body);
        dlg[0] = Ui.sheet(this, pal, Pref.t("設定", "Settings"), sv);
        dlg[0].show();
    }

    private View prefSwitch(final String key, int def, String label, String note) {
        return Ui.switchRow(this, pal, label, note, Pref.get(this, key, def) == 1,
                new java.util.function.Consumer<Boolean>() {
                    @Override
                    public void accept(Boolean on) {
                        Pref.set(MainActivity.this, key, on ? 1 : 0);
                    }
                });
    }

    private void choose(final String key, String title, String[] opts, int def) {
        Ui.choose(this, pal, title, opts, Pref.get(this, key, def), new java.util.function.IntConsumer() {
            @Override
            public void accept(int which) {
                Pref.set(MainActivity.this, key, which);
                recreate();
            }
        });
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
