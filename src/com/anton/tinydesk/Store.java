package com.anton.tinydesk;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

final class Store {
    static final class Dev {
        String name;
        String url;
    }

    private static final String PREF = "d";
    private static final String KEY = "l";

    static List<Dev> load(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREF, 0);
        String s = sp.getString(KEY, "");
        List<Dev> r = new ArrayList<>();
        for (String line : s.split("\n")) {
            int i = line.indexOf('\t');
            if (i < 0) continue;
            Dev d = new Dev();
            d.name = line.substring(0, i);
            d.url = line.substring(i + 1);
            r.add(d);
        }
        return r;
    }

    static void save(Context c, List<Dev> l) {
        StringBuilder sb = new StringBuilder();
        for (Dev d : l) {
            sb.append(clean(d.name)).append('\t').append(d.url.replace('\n', ' ')).append('\n');
        }
        c.getSharedPreferences(PREF, 0).edit().putString(KEY, sb.toString()).apply();
    }

    static String clean(String s) {
        return s.replace('\t', ' ').replace('\n', ' ').trim();
    }

    /** Host without IPv6 brackets, or null when the text is not a usable http(s) URL. */
    static String host(String url) {
        try {
            String h = new URI(url).getHost();
            if (h == null) return null;
            if (h.startsWith("[") && h.endsWith("]")) h = h.substring(1, h.length() - 1);
            return h;
        } catch (Exception e) {
            return null;
        }
    }

    static int port(String url) {
        try {
            URI u = new URI(url);
            if (u.getPort() > 0) return u.getPort();
            return "https".equalsIgnoreCase(u.getScheme()) ? 443 : 80;
        } catch (Exception e) {
            return 80;
        }
    }

    static String key(String url) {
        String h = host(url);
        return h == null ? url : h.toLowerCase() + ":" + port(url);
    }

    static String display(String url) {
        String h = host(url);
        if (h == null) return url;
        return (h.indexOf(':') >= 0 ? "[" + h + "]" : h) + ":" + port(url);
    }

    /** Lower-cases the scheme only (QR codes carry HTTP://...); the rest, including the token, is kept as is. */
    static String norm(String url) {
        String t = url.trim();
        int i = t.indexOf(':');
        return i <= 0 ? t : t.substring(0, i).toLowerCase() + t.substring(i);
    }

    /** scheme://host:port of a device link. */
    static String base(String url) {
        try {
            URI u = new URI(norm(url));
            String h = u.getHost();
            if (h == null) return norm(url);
            if (h.indexOf(':') >= 0 && !h.startsWith("[")) h = "[" + h + "]";
            return u.getScheme() + "://" + h + (u.getPort() > 0 ? ":" + u.getPort() : "");
        } catch (Exception e) {
            return norm(url);
        }
    }

    /** Null when the text is a usable TailRemote link, otherwise a message to show the user. */
    static String check(String text) {
        if (text == null || text.trim().isEmpty()) return Pref.t("內容為空", "Empty text");
        String t = text.trim();
        String low = t.toLowerCase();
        if (!(low.startsWith("http://") || low.startsWith("https://")) || host(t) == null) {
            return Pref.t("這不是 TailRemote 的連線 QR 碼", "This is not a TailRemote connection QR code");
        }
        try {
            URI u = new URI(norm(t));
            String path = u.getPath() == null ? "" : u.getPath();
            // direct-mode short link is /t/<token>; "/t/" alone has no token
            if (path.equalsIgnoreCase("/t") || path.equalsIgnoreCase("/t/")) return noToken();
            String q = u.getRawQuery();
            if (q != null) {
                for (String kv : q.split("&")) {
                    if (kv.equalsIgnoreCase("token") || kv.equalsIgnoreCase("token=")) return noToken();
                }
            }
        } catch (Exception e) {
            return Pref.t("網址格式不正確", "Malformed address");
        }
        return null;
    }

    private static String noToken() {
        return Pref.t("這個 QR 碼沒有包含存取密鑰。請用電腦 TailRemote「LAN / VPN」分頁上顯示的 QR 碼",
                "This QR code has no access token. Use the QR code shown on the LAN / VPN tab of TailRemote on the PC");
    }

    /** Adds or updates a device from scanned text. Returns null on success, else an error message. */
    static String add(Context c, String text) {
        String err = check(text);
        if (err != null) return err;
        String t = norm(text);
        List<Dev> l = load(c);
        String k = key(t);
        for (Dev d : l) {
            if (key(d.url).equals(k)) {
                d.url = t;
                save(c, l);
                return null;
            }
        }
        Dev d = new Dev();
        d.name = host(t);
        d.url = t;
        l.add(d);
        save(c, l);
        return null;
    }

    /** Gives a device the computer's real name, unless the user already renamed it. */
    static boolean autoName(Context c, String url, String computerName) {
        String nn = clean(computerName);
        if (nn.isEmpty()) return false;
        List<Dev> l = load(c);
        String k = key(url);
        for (Dev d : l) {
            if (key(d.url).equals(k)) {
                String h = host(d.url);
                if (d.name.equalsIgnoreCase(h == null ? "" : h) || d.name.equalsIgnoreCase(display(d.url))) {
                    d.name = nn;
                    save(c, l);
                    return true;
                }
                return false;
            }
        }
        return false;
    }

    static File thumb(Context c, String url) {
        return new File(c.getFilesDir(), "th_" + key(url).replaceAll("[^A-Za-z0-9._-]", "_") + ".jpg");
    }
}
