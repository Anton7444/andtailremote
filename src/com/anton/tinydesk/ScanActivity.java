package com.anton.tinydesk;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.hardware.Camera;
import android.os.Bundle;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@SuppressWarnings("deprecation")
public class ScanActivity extends Activity implements SurfaceHolder.Callback, Camera.PreviewCallback {
    private Camera cam;
    private SurfaceView sv;
    private FrameLayout root;
    private SurfaceHolder holder;
    private boolean surfaceReady;
    private volatile boolean busy;
    private volatile boolean done;
    private int pw, ph;
    private final ExecutorService ex = Executors.newSingleThreadExecutor();
    private final QRCodeReader reader = new QRCodeReader();
    private final Map<DecodeHintType, Object> hints = new HashMap<>();

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Pref.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        setTheme(Pref.dark(this) ? R.style.D : R.style.T);
        super.onCreate(b);
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);

        sv = new SurfaceView(this);
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        sv.getHolder().addCallback(this);

        root.addView(new Finder(this), new FrameLayout.LayoutParams(-1, -1));

        TextView hint = new TextView(this);
        hint.setText(Pref.t("掃描電腦上 TailRemote 視窗裡的 QR 碼", "Scan the QR code in the TailRemote window on your PC"));
        hint.setTextColor(0xFFFFFFFF);
        hint.setTextSize(15);
        hint.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        hp.bottomMargin = dp(120);
        root.addView(hint, hp);

        TextView manual = new TextView(this);
        manual.setText(Pref.t("手動輸入網址", "Enter address manually"));
        manual.setTextColor(0xFFFFFFFF);
        manual.setTextSize(15);
        manual.setGravity(Gravity.CENTER);
        manual.setPadding(dp(24), dp(12), dp(24), dp(12));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(0x66FFFFFF);
        g.setCornerRadius(dp(24));
        manual.setBackground(g);
        manual.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                manualInput();
            }
        });
        FrameLayout.LayoutParams mp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        mp.bottomMargin = dp(48);
        root.addView(manual, mp);

        TextView close = new TextView(this);
        close.setText("✕");
        close.setTextColor(0xFFFFFFFF);
        close.setTextSize(24);
        close.setGravity(Gravity.CENTER);
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.TOP | Gravity.START);
        cp.topMargin = dp(32);
        root.addView(close, cp);

        setContentView(root);
        getWindow().setStatusBarColor(0xFF000000);
        getWindow().setNavigationBarColor(0xFF000000);

        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) {
            if (surfaceReady) openCam();
        } else {
            Toast.makeText(this, Pref.t("需要相機權限才能掃碼，也可以手動輸入網址", "Camera permission is needed to scan; you can also enter the address manually"), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void surfaceCreated(SurfaceHolder h) {
        holder = h;
        surfaceReady = true;
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) openCam();
    }

    @Override
    public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) {
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder h) {
        surfaceReady = false;
        closeCam();
    }

    private void openCam() {
        if (cam != null || holder == null) return;
        try {
            cam = Camera.open();
            Camera.Parameters p = cam.getParameters();
            int sw = getResources().getDisplayMetrics().widthPixels;
            int sh = getResources().getDisplayMetrics().heightPixels;
            double target = (double) sh / sw;
            Camera.Size best = null;
            double bestScore = 1e9;
            List<Camera.Size> sizes = p.getSupportedPreviewSizes();
            for (Camera.Size s : sizes) {
                if (s.width > 1600 || s.width < 640) continue;
                double score = Math.abs((double) s.width / s.height - target) * 10 + Math.abs(s.width - 1280) / 1280.0;
                if (score < bestScore) {
                    bestScore = score;
                    best = s;
                }
            }
            if (best == null) best = sizes.get(0);
            pw = best.width;
            ph = best.height;
            p.setPreviewSize(pw, ph);
            List<String> modes = p.getSupportedFocusModes();
            if (modes != null && modes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            }
            cam.setParameters(p);

            Camera.CameraInfo info = new Camera.CameraInfo();
            Camera.getCameraInfo(0, info);
            int rot = getWindowManager().getDefaultDisplay().getRotation() * 90;
            cam.setDisplayOrientation((info.orientation - rot + 360) % 360);

            // cover the screen, keeping the preview's aspect ratio
            double ar = (double) ph / pw; // portrait width / height
            int vw = sw, vh = (int) (sw / ar);
            if (vh < sh) {
                vh = sh;
                vw = (int) (sh * ar);
            }
            sv.setLayoutParams(new FrameLayout.LayoutParams(vw, vh, Gravity.CENTER));

            cam.setPreviewDisplay(holder);
            cam.setPreviewCallback(this);
            cam.startPreview();
        } catch (Exception e) {
            Toast.makeText(this, Pref.t("無法開啟相機，可以手動輸入網址", "Cannot open the camera; enter the address manually"), Toast.LENGTH_LONG).show();
            closeCam();
        }
    }

    private void closeCam() {
        if (cam != null) {
            try {
                cam.setPreviewCallback(null);
                cam.stopPreview();
            } catch (Exception ignored) {
            }
            try {
                cam.release();
            } catch (Exception ignored) {
            }
            cam = null;
        }
    }

    @Override
    public void onPreviewFrame(final byte[] data, Camera c) {
        if (busy || done) return;
        busy = true;
        final int w = pw, h = ph;
        ex.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    PlanarYUVLuminanceSource src = new PlanarYUVLuminanceSource(data, w, h, 0, 0, w, h, false);
                    Result r = reader.decode(new BinaryBitmap(new HybridBinarizer(src)), hints);
                    finishWith(r.getText());
                } catch (Exception ignored) {
                } finally {
                    reader.reset();
                    busy = false;
                }
            }
        });
    }

    private String lastBad = "";
    private long lastBadAt;

    private void finishWith(final String text) {
        if (done) return;
        final String err = Store.check(text);
        if (err != null) {
            // keep scanning; just tell the user why this code was not accepted (at most every 2.5 s per code)
            long now = android.os.SystemClock.elapsedRealtime();
            if (!text.equals(lastBad) || now - lastBadAt > 2500) {
                lastBad = text == null ? "" : text;
                lastBadAt = now;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(ScanActivity.this, err, Toast.LENGTH_LONG).show();
                    }
                });
            }
            return;
        }
        done = true;
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                setResult(RESULT_OK, new Intent().putExtra("text", text));
                finish();
            }
        });
    }

    private void manualInput() {
        Ui.input(this, new Ui.Pal(true), Pref.t("輸入連線網址", "Enter address"),
                "http://100.64.0.2:7444/?token=...", "", Pref.t("新增", "Add"),
                new java.util.function.Consumer<String>() {
                    @Override
                    public void accept(String t) {
                        finishWith(t);
                    }
                });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        closeCam();
        ex.shutdownNow();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private static final class Finder extends View {
        private final Paint dim = new Paint();
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);

        Finder(android.content.Context c) {
            super(c);
            dim.setColor(0x88000000);
            line.setColor(0xFF2F6BFF);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(8f);
            line.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override
        protected void onDraw(Canvas cv) {
            int w = getWidth(), h = getHeight();
            float s = Math.min(w, h) * 0.66f;
            float l = (w - s) / 2f, t = (h - s) / 2f - h * 0.05f, r = l + s, b = t + s;
            cv.drawRect(0, 0, w, t, dim);
            cv.drawRect(0, b, w, h, dim);
            cv.drawRect(0, t, l, b, dim);
            cv.drawRect(r, t, w, b, dim);
            float k = s * 0.14f;
            cv.drawLine(l, t, l + k, t, line);
            cv.drawLine(l, t, l, t + k, line);
            cv.drawLine(r, t, r - k, t, line);
            cv.drawLine(r, t, r, t + k, line);
            cv.drawLine(l, b, l + k, b, line);
            cv.drawLine(l, b, l, b - k, line);
            cv.drawLine(r, b, r - k, b, line);
            cv.drawLine(r, b, r, b - k, line);
        }
    }
}
