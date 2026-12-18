package com.anton.tinydesk;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.SslErrorHandler;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.cert.X509Certificate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSession;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

public class ViewActivity extends Activity {
    private static final int REQ_FILE = 2;
    private static final int REQ_SCAN = 3;

    /** 'ok|<page title>' when video is playing, 'auth' when the viewer is asking for an access token, else 'wait'. */
    private static final String JS_STATE =
            "(function(){var v=document.getElementById('screen');"
                    + "if(v&&v.videoWidth>0&&v.readyState>=2)return 'ok|'+document.title;"
                    + "var f=document.getElementById('authForm');"
                    + "if(f&&!f.hidden)return 'auth';return 'wait';})()";

    /** Small JPEG of the remote screen, empty string when it cannot be read or is completely black. */
    private static final String JS_SHOT =
            "(function(){try{var v=document.getElementById('screen');if(!v||!(v.videoWidth>0))return '';"
                    + "var w=360,h=Math.max(1,Math.round(w*v.videoHeight/v.videoWidth));"
                    + "var c=document.createElement('canvas');c.width=w;c.height=h;var x=c.getContext('2d');"
                    + "x.drawImage(v,0,0,w,h);var d=x.getImageData(0,0,w,h).data,s=0;"
                    + "for(var i=0;i<d.length;i+=64)s+=d[i]+d[i+1]+d[i+2];if(!s)return '';"
                    + "return c.toDataURL('image/jpeg',0.7);}catch(e){return ''}})()";

    /**
     * Gives the app a way to scroll the remote PC through the page's own mouse-wheel handling: a wheel event aimed at
     * where the cursor is (or the middle of the picture when there is no cursor), so the host scrolls what is under it.
     */
    private static final String JS_WHEEL =
            "(function(){if(window.__tdw)return;window.__tdw=function(dx,dy){"
                    + "var s=document.getElementById('stage');if(!s)return 0;"
                    + "var v=document.getElementById('screen'),x=innerWidth/2,y=innerHeight/2;"
                    + "var c=document.getElementById('touchCursor');"
                    + "if(c&&!c.hidden){var r=c.getBoundingClientRect();if(r.width>0){x=r.left+2;y=r.top+2;}}"
                    + "if(v){var q=v.getBoundingClientRect();"
                    + "x=Math.min(Math.max(x,q.left+2),q.right-2);y=Math.min(Math.max(y,q.top+2),q.bottom-2);}"
                    + "s.dispatchEvent(new WheelEvent('wheel',{deltaX:dx,deltaY:dy,deltaMode:0,clientX:x,clientY:y,"
                    + "bubbles:true,cancelable:true}));return 1;};})()";

    /** Stops long-press / drag from selecting text on the viewer page (inputs stay editable). */
    private static final String JS_NOSEL =
            "(function(){if(window.__tdns)return;window.__tdns=1;var s=document.createElement('style');"
                    + "s.textContent='*{-webkit-user-select:none!important;user-select:none!important;"
                    + "-webkit-touch-callout:none!important}input,textarea,[contenteditable]{"
                    + "-webkit-user-select:text!important;user-select:text!important}';"
                    + "(document.head||document.documentElement).appendChild(s);"
                    + "document.addEventListener('contextmenu',function(e){e.preventDefault()},true);"
                    + "document.addEventListener('selectionchange',function(){var a=document.activeElement;"
                    + "if(a&&(a.tagName=='INPUT'||a.tagName=='TEXTAREA'))return;var g=window.getSelection();"
                    + "if(g&&!g.isCollapsed)g.removeAllRanges()});})()";

    private static final String DIAG_JS =
            "(function(){try{var st={ch:'-',mouse:'-',tx:0,err:0,te:0,pd:0,last:''};"
                    + "var P=window.RTCPeerConnection;if(!P)return;var o=P.prototype.createDataChannel;"
                    + "P.prototype.createDataChannel=function(l){var c=o.apply(this,arguments);"
                    + "var k=(l==='mouse')?'mouse':'ch';st[k]='new';"
                    + "c.addEventListener('open',function(){st[k]='open'});"
                    + "c.addEventListener('close',function(){st[k]='closed'});"
                    + "c.addEventListener('error',function(){st[k]='error'});"
                    + "var s=c.send;c.send=function(d){if(k==='ch')st.tx++;"
                    + "try{return s.apply(this,arguments)}catch(e){st.err++;st.last=String(e).slice(0,60);throw e}};"
                    + "return c};"
                    + "document.addEventListener('touchend',function(){st.te++},true);"
                    + "document.addEventListener('pointerdown',function(){st.pd++},true);"
                    + "window.addEventListener('error',function(e){st.last=String(e.message).slice(0,60)});"
                    + "setInterval(function(){if(window.TD&&TD.s)TD.s(JSON.stringify(st))},400);"
                    + "}catch(e){}})();";

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Ui.Pal pal = new Ui.Pal(true);
    private TextView dbg;
    private WebView wv;
    private FrameLayout root;
    private LinearLayout ov, rowA;
    private FrameLayout iconBox;
    private ProgressBar spin;
    private TextView ovTitle, ovSub, btnRetry, btnRescan, btnToken;
    private View custom;
    private WebChromeClient.CustomViewCallback customCb;
    private ValueCallback<Uri[]> fileCb;
    private String url, name;
    private boolean connected, failed;
    private long t0;
    private int kbH, imeH, shots;
    private boolean authShown;

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            if (isFinishing() || wv == null) return;
            wv.evaluateJavascript(JS_STATE, new ValueCallback<String>() {
                @Override
                public void onReceiveValue(String v) {
                    onState(unjson(v));
                }
            });
            if (!connected && !failed) {
                long dt = SystemClock.elapsedRealtime() - t0;
                if (dt > 35000) {
                    showError(Pref.t("連線逾時，電腦沒有回應", "Timed out: the PC did not respond"));
                } else if (dt > 15000) {
                    ovSub.setText(Pref.t("連線較久：請確認電腦上的 TailRemote 已開啟，\n且防火牆沒有擋住 UDP",
                            "Taking a while: make sure TailRemote is running on the PC\nand that UDP is not blocked by a firewall"));
                }
            }
            h.postDelayed(this, connected ? 2000 : 300);
        }
    };

    private final Runnable shot = new Runnable() {
        @Override
        public void run() {
            if (!connected || isFinishing()) return;
            capture();
            h.postDelayed(this, shots++ < 6 ? 5000 : 30000);
        }
    };

    private void onState(String st) {
        if (st.startsWith("ok|")) {
            if (!connected) onConnected(st.substring(3));
        } else if (st.equals("auth")) {
            if (connected) {
                // the session asked for the token again (expired or revoked)
                connected = false;
                h.removeCallbacks(shot);
            }
            if (!authShown) showAuthError();
        }
    }

    /** Decodes the JSON string that evaluateJavascript returns; empty for null / non-strings. */
    private static String unjson(String v) {
        if (v == null || v.equals("null")) return "";
        try {
            Object o = new org.json.JSONTokener(v).nextValue();
            return o instanceof String ? (String) o : "";
        } catch (Exception e) {
            return "";
        }
    }

    private void wheel(float dx, float dy) {
        if (!connected || wv == null) return;
        wv.evaluateJavascript(String.format(java.util.Locale.US, "window.__tdw&&__tdw(%.1f,%.1f)", dx, dy), null);
    }

    private void capture() {
        if (wv == null) return;
        wv.evaluateJavascript(JS_SHOT, new ValueCallback<String>() {
            @Override
            public void onReceiveValue(String v) {
                final String d = unjson(v);
                int c = d.indexOf(',');
                if (!d.startsWith("data:image") || c < 0) return;
                final String b64 = d.substring(c + 1);
                final File f = Store.thumb(ViewActivity.this, url);
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            byte[] bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT);
                            File tmp = new File(f.getPath() + ".tmp");
                            FileOutputStream o = new FileOutputStream(tmp);
                            o.write(bytes);
                            o.close();
                            if (!tmp.renameTo(f)) tmp.delete();
                        } catch (Exception ignored) {
                        }
                    }
                }).start();
            }
        });
    }

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Pref.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        setTheme(Pref.dark(this) ? R.style.D : R.style.T);
        super.onCreate(b);
        url = getIntent().getStringExtra("url");
        name = getIntent().getStringExtra("name");
        if (url == null) {
            finish();
            return;
        }
        url = Store.norm(url);
        if (name == null) name = Store.display(url);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        getWindow().setAttributes(lp);
        getWindow().setStatusBarColor(0xFF000000);
        getWindow().setNavigationBarColor(0xFF000000);

        GestureBox gb = new GestureBox(this);
        gb.gain = Pref.get(this, "scroll", 300) / 100f; // two-finger scroll speed, set in the app settings
        gb.natural = Pref.get(this, "natural", 1) == 1;
        gb.fling = Pref.get(this, "fling", 1) == 1;
        gb.nativeScroll = Pref.get(this, "nscroll", 1) == 1;
        gb.suppressHold = Pref.get(this, "holddrag", 0) == 0;
        gb.sink = new GestureBox.Sink() {
            @Override
            public void scroll(float dx, float dy) {
                wheel(dx, dy);
            }
        };
        root = gb;
        root.setBackgroundColor(0xFF000000);
        wv = new WebView(this);
        wv.setBackgroundColor(0xFF000000);
        wv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        wv.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                return true; // swallow: no text selection handles
            }
        });
        wv.setLongClickable(false);
        wv.setHapticFeedbackEnabled(false);
        root.addView(wv, new FrameLayout.LayoutParams(-1, -1));
        dbg = new TextView(this);
        dbg.setTextSize(10);
        dbg.setTypeface(Typeface.MONOSPACE);
        dbg.setTextColor(0xFFA0FFA0);
        dbg.setBackgroundColor(0x99000000);
        dbg.setPadding(dp(4), dp(2), dp(4), dp(2));
        dbg.setText("diag...");
        dbg.setVisibility(View.GONE);
        FrameLayout.LayoutParams dp0 = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        dp0.leftMargin = dp(6);
        dp0.bottomMargin = dp(6);
        root.addView(dbg, dp0);
        buildOverlay();
        setContentView(root);
        watchKeyboard();
        wv.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void s(final String j) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (dbg != null) dbg.setText(j.replace("\"", "").replace("{", "").replace("}", ""));
                    }
                });
            }
        }, "TD");

        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setAllowFileAccess(false);

        wv.setWebViewClient(new WebViewClient() {
            @Override
            public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame() && !connected) showError(String.valueOf(e.getDescription()));
            }

            @Override
            public void onPageFinished(WebView v, String u) {
                v.evaluateJavascript(JS_NOSEL, null);
                v.evaluateJavascript(JS_WHEEL, null);
            }

            @Override
            public void onReceivedHttpError(WebView v, WebResourceRequest r, WebResourceResponse e) {
                if (!r.isForMainFrame() || connected) return;
                int c = e.getStatusCode();
                if (c == 401) showAuthError();
                else if (c == 429) showError(Pref.t("密鑰輸入錯誤次數太多，電腦暫時拒絕連線。\n請等一分鐘後再試。",
                        "Too many wrong tokens: the PC is refusing connections.\nWait a minute and try again."));
                else showError("HTTP " + c);
            }

            @Override
            public void onReceivedSslError(WebView v, SslErrorHandler hd, SslError e) {
                hd.proceed();
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                try {
                    if (!r.isForMainFrame() || !"GET".equals(r.getMethod())) return null;
                    String path = r.getUrl().getPath();
                    if (path != null && !path.isEmpty() && !path.equals("/") && !path.equals("/index.html")) return null;
                    return withDiag(r);
                } catch (Throwable t) {
                    return null;
                }
            }
        });

        wv.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(PermissionRequest r) {
                r.grant(r.getResources());
            }

            @Override
            public void onShowCustomView(View v, CustomViewCallback cb) {
                if (custom != null) {
                    cb.onCustomViewHidden();
                    return;
                }
                custom = v;
                customCb = cb;
                root.addView(v, new FrameLayout.LayoutParams(-1, -1));
            }

            @Override
            public void onHideCustomView() {
                if (custom == null) return;
                root.removeView(custom);
                custom = null;
                if (customCb != null) customCb.onCustomViewHidden();
                customCb = null;
            }

            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                try {
                    startActivityForResult(p.createIntent(), REQ_FILE);
                } catch (Exception e) {
                    fileCb = null;
                    return false;
                }
                return true;
            }
        });

        wv.setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String u, String ua, String cd, String mime, long len) {
                try {
                    DownloadManager.Request r = new DownloadManager.Request(Uri.parse(u));
                    String fn = URLUtil.guessFileName(u, cd, mime);
                    r.setTitle(fn);
                    r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                    r.setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS, fn);
                    ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(r);
                    Toast.makeText(ViewActivity.this, Pref.t("開始下載：", "Downloading: ") + fn, Toast.LENGTH_SHORT).show();
                } catch (Exception e) {
                    Toast.makeText(ViewActivity.this, Pref.t("下載失敗", "Download failed"), Toast.LENGTH_SHORT).show();
                }
            }
        });

        start();
        immersive();
    }

    /** Fetches the viewer page ourselves so a small diagnostic script can run before the page's own scripts. */
    private WebResourceResponse withDiag(WebResourceRequest r) throws Exception {
        String u = r.getUrl().toString();
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        if (c instanceof HttpsURLConnection) {
            SSLContext sc = SSLContext.getInstance("TLS");
            sc.init(null, new TrustManager[]{new X509TrustManager() {
                public void checkClientTrusted(X509Certificate[] x, String a) {
                }

                public void checkServerTrusted(X509Certificate[] x, String a) {
                }

                public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            }}, null);
            ((HttpsURLConnection) c).setSSLSocketFactory(sc.getSocketFactory());
            ((HttpsURLConnection) c).setHostnameVerifier(new HostnameVerifier() {
                public boolean verify(String host, SSLSession s) {
                    return true;
                }
            });
        }
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(5000);
        c.setReadTimeout(10000);
        for (Map.Entry<String, String> e : r.getRequestHeaders().entrySet()) {
            String k = e.getKey();
            if (k.equalsIgnoreCase("Accept-Encoding") || k.equalsIgnoreCase("Cookie") || k.equalsIgnoreCase("Range")) continue;
            c.setRequestProperty(k, e.getValue());
        }
        String ck = CookieManager.getInstance().getCookie(u);
        if (ck != null) c.setRequestProperty("Cookie", ck);
        int code = c.getResponseCode();
        String ct = c.getContentType();
        if (code != 200 || ct == null || !ct.toLowerCase().contains("text/html")) {
            c.disconnect();
            return null; // let WebView handle redirects / errors itself
        }
        Map<String, String> hdr = new HashMap<>();
        for (Map.Entry<String, List<String>> e : c.getHeaderFields().entrySet()) {
            String k = e.getKey();
            if (k == null || e.getValue().isEmpty()) continue;
            if (k.equalsIgnoreCase("Set-Cookie")) {
                for (String v : e.getValue()) CookieManager.getInstance().setCookie(u, v);
                continue;
            }
            if (k.equalsIgnoreCase("Content-Security-Policy") || k.equalsIgnoreCase("Content-Security-Policy-Report-Only")
                    || k.equalsIgnoreCase("Content-Length") || k.equalsIgnoreCase("Content-Encoding")
                    || k.equalsIgnoreCase("Transfer-Encoding")) continue;
            hdr.put(k, e.getValue().get(0));
        }
        InputStream in = c.getInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        String html = new String(bo.toByteArray(), "UTF-8");
        String tag = "<script>" + DIAG_JS + "</script>";
        Matcher m = Pattern.compile("<head[^>]*>", Pattern.CASE_INSENSITIVE).matcher(html);
        html = m.find() ? html.substring(0, m.end()) + tag + html.substring(m.end()) : tag + html;
        return new WebResourceResponse("text/html", "utf-8", 200, "OK", hdr,
                new ByteArrayInputStream(html.getBytes("UTF-8")));
    }

    /** Native "connecting" screen drawn over the web viewer until video is actually playing. */
    private void buildOverlay() {
        ov = new LinearLayout(this);
        ov.setOrientation(LinearLayout.VERTICAL);
        ov.setGravity(Gravity.CENTER);
        ov.setBackgroundColor(pal.bg);
        ov.setClickable(true);
        ov.setPadding(dp(32), dp(32), dp(32), dp(32));

        iconBox = new FrameLayout(this);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF0B1B4A, 0xFF2F6BFF});
        g.setCornerRadius(dp(22));
        iconBox.setBackground(g);
        iconBox.addView(new Ui.MonitorView(this, 0xEEFFFFFF), new FrameLayout.LayoutParams(-1, -1));
        ov.addView(iconBox, new LinearLayout.LayoutParams(dp(76), dp(76)));

        spin = new ProgressBar(this);
        spin.setIndeterminateTintList(ColorStateList.valueOf(Ui.ACCENT));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(36), dp(36));
        sp.topMargin = dp(28);
        ov.addView(spin, sp);

        ovTitle = new TextView(this);
        ovTitle.setTextSize(18);
        ovTitle.setTypeface(Typeface.DEFAULT_BOLD);
        ovTitle.setTextColor(pal.txt);
        ovTitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
        tp.topMargin = dp(20);
        ov.addView(ovTitle, tp);

        ovSub = new TextView(this);
        ovSub.setTextSize(13);
        ovSub.setTextColor(pal.sub);
        ovSub.setGravity(Gravity.CENTER);
        ovSub.setLineSpacing(0, 1.25f);
        LinearLayout.LayoutParams up = new LinearLayout.LayoutParams(-2, -2);
        up.topMargin = dp(8);
        ov.addView(ovSub, up);

        // primary actions, shown only for errors
        rowA = new LinearLayout(this);
        rowA.setOrientation(LinearLayout.HORIZONTAL);
        rowA.setGravity(Gravity.CENTER);
        btnRescan = Ui.button(this, Pref.t("重新掃描 QR", "Rescan QR"), Ui.ACCENT, 0xFFFFFFFF);
        btnRescan.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivityForResult(new Intent(ViewActivity.this, ScanActivity.class), REQ_SCAN);
            }
        });
        btnToken = Ui.button(this, Pref.t("輸入密鑰", "Enter token"), pal.pill, pal.txt);
        btnToken.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                askToken();
            }
        });
        btnRetry = Ui.button(this, Pref.t("重試", "Retry"), Ui.ACCENT, 0xFFFFFFFF);
        btnRetry.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                start();
            }
        });
        rowA.addView(btnRetry);
        LinearLayout.LayoutParams lt = new LinearLayout.LayoutParams(-2, -2);
        lt.leftMargin = dp(10);
        LinearLayout.LayoutParams lt2 = new LinearLayout.LayoutParams(-2, -2);
        lt2.leftMargin = dp(10);
        rowA.addView(btnRescan, lt);
        rowA.addView(btnToken, lt2);
        LinearLayout.LayoutParams ra = new LinearLayout.LayoutParams(-2, -2);
        ra.topMargin = dp(30);
        ov.addView(rowA, ra);

        TextView back = Ui.button(this, Pref.t("返回", "Back"), 0x00000000, pal.sub);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
        bp.topMargin = dp(10);
        ov.addView(back, bp);

        root.addView(ov, new FrameLayout.LayoutParams(-1, -1));
    }

    private void showOverlay() {
        ov.animate().cancel();
        if (ov.getParent() == null) root.addView(ov, new FrameLayout.LayoutParams(-1, -1));
        ov.setClickable(true);
        ov.setFocusable(true);
        ov.setEnabled(true);
        ov.setAlpha(1f);
        ov.setVisibility(View.VISIBLE);
    }

    private void start() {
        failed = false;
        authShown = false;
        connected = false;
        shots = 0;
        t0 = SystemClock.elapsedRealtime();
        h.removeCallbacks(shot);
        showOverlay();
        spin.setVisibility(View.VISIBLE);
        rowA.setVisibility(View.GONE);
        ovTitle.setText(Pref.t("正在連線到 ", "Connecting to ") + name);
        ovSub.setText(Store.display(url));
        wv.loadUrl(url);
        h.removeCallbacks(poll);
        h.postDelayed(poll, 300);
    }

    /** Network-style failure: only Retry makes sense. */
    private void showError(String desc) {
        if (connected) return;
        failed = true;
        showOverlay();
        spin.setVisibility(View.GONE);
        rowA.setVisibility(View.VISIBLE);
        btnRetry.setVisibility(View.VISIBLE);
        btnRescan.setVisibility(View.VISIBLE);
        btnToken.setVisibility(View.GONE);
        ovTitle.setText(Pref.t("無法連線", "Cannot connect"));
        ovSub.setText(desc + Pref.t("\n\n請確認電腦已開機、TailRemote 在運行，\n手機和電腦在同一網絡或 VPN",
                "\n\nMake sure the PC is on and TailRemote is running,\nand that this phone and the PC share a network or VPN"));
    }

    /** The viewer is asking for an access token: the QR had none, or it is wrong / revoked. */
    private void showAuthError() {
        failed = true;
        authShown = true;
        showOverlay();
        spin.setVisibility(View.GONE);
        rowA.setVisibility(View.VISIBLE);
        btnRetry.setVisibility(View.GONE);
        btnRescan.setVisibility(View.VISIBLE);
        btnToken.setVisibility(View.VISIBLE);
        ovTitle.setText(Pref.t("需要正確的存取密鑰", "Access token needed"));
        ovSub.setText(Pref.t("這個 QR 碼沒有密鑰，或密鑰錯誤、已更換。\n請在電腦 TailRemote 的「LAN / VPN」分頁\n重新取得 QR 碼，或直接輸入密鑰。",
                "This QR code has no token, or the token is wrong or was changed.\nGet a fresh QR code on the LAN / VPN tab of TailRemote\non the PC, or type the token in."));
    }

    private void askToken() {
        Ui.input(this, pal, Pref.t("輸入存取密鑰", "Enter access token"),
                Pref.t("電腦上顯示的密鑰", "Token shown on the PC"), "",
                Pref.t("連線", "Connect"), new java.util.function.Consumer<String>() {
                    @Override
                    public void accept(String tok) {
                        try {
                            retryWith(Store.base(url) + "/?token=" + URLEncoder.encode(tok, "UTF-8"));
                        } catch (Exception ignored) {
                        }
                    }
                });
    }

    /** Tries a new link; it is only saved once the video really plays. */
    private void retryWith(String newUrl) {
        CookieManager.getInstance().removeAllCookies(null); // drop the old session so the new token is really tested
        url = Store.norm(newUrl);
        start();
    }

    private void onConnected(String title) {
        if (connected) return;
        connected = true;
        failed = false;
        authShown = false;
        // keep a working link (also stores a freshly scanned / typed token)
        Store.add(this, url);
        // the page title is "<computer name> · TailRemote"
        String nm = title == null ? "" : title;
        int i = nm.indexOf(" \u00B7 ");
        if (i > 0) nm = nm.substring(0, i);
        nm = nm.trim();
        if (!nm.isEmpty() && !nm.equalsIgnoreCase("TailRemote")) {
            Store.autoName(this, url, nm);
            for (Store.Dev d : Store.load(this)) if (Store.key(d.url).equals(Store.key(url))) name = d.name;
        }
        // stop swallowing touches immediately; the overlay must never block the viewer
        ov.setClickable(false);
        ov.setFocusable(false);
        ov.setEnabled(false);
        ov.animate().alpha(0f).setDuration(200).start();
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!connected) return;
                ov.animate().cancel();
                ov.setVisibility(View.GONE);
                if (ov.getParent() == root) root.removeView(ov);
            }
        }, 300);
        h.removeCallbacks(shot);
        h.postDelayed(shot, 2000);
    }

    /** Shrinks the web view above the soft keyboard so the remote screen stays visible. */
    private void watchKeyboard() {
        getWindow().getDecorView().getViewTreeObserver().addOnGlobalLayoutListener(
                new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
                    @Override
                    public void onGlobalLayout() {
                        updateKeyboard();
                    }
                });
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public WindowInsets onApplyWindowInsets(View v, WindowInsets ins) {
                    imeH = ins.getInsets(WindowInsets.Type.ime()).bottom;
                    updateKeyboard();
                    return ins;
                }
            });
        }
    }

    private void updateKeyboard() {
        View decor = getWindow().getDecorView();
        Rect r = new Rect();
        decor.getWindowVisibleDisplayFrame(r);
        int diff = decor.getRootView().getHeight() - r.bottom;
        int kb = Math.max(diff, imeH);
        if (kb < dp(120)) kb = 0;
        if (kb == kbH) return;
        kbH = kb;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) wv.getLayoutParams();
        lp.bottomMargin = kb;
        wv.setLayoutParams(lp);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_SCAN) {
            if (res == RESULT_OK && data != null) {
                String text = data.getStringExtra("text");
                String err = Store.check(text);
                if (err != null) Toast.makeText(this, err, Toast.LENGTH_LONG).show();
                else retryWith(text);
            }
            return;
        }
        if (req == REQ_FILE && fileCb != null) {
            fileCb.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            fileCb = null;
            return;
        }
        super.onActivityResult(req, res, data);
    }

    @Override
    public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f) immersive();
    }

    @SuppressWarnings("deprecation")
    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (custom != null) {
            wv.getWebChromeClient().onHideCustomView();
            return;
        }
        if (ov.getParent() == root && ov.getVisibility() == View.VISIBLE) {
            finish();
            return;
        }
        if (Pref.get(this, "quick", 0) == 1) {
            finish();
            return;
        }
        Ui.confirm(this, pal, Pref.t("結束遠程控制？", "End remote session?"), null,
                Pref.t("結束", "End"), true, new Runnable() {
                    @Override
                    public void run() {
                        finish();
                    }
                });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (wv != null) wv.onResume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (connected) capture();
        if (wv != null) wv.onPause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        h.removeCallbacks(poll);
        h.removeCallbacks(shot);
        if (wv != null) {
            root.removeView(wv);
            wv.destroy();
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
