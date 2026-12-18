package com.anton.tinydesk;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;

import java.util.Locale;

/** App-wide language / appearance settings. */
final class Pref {
    // lang: 0 = follow system, 1 = Traditional Chinese, 2 = English
    // theme: 0 = follow system, 1 = light, 2 = dark
    static boolean zh = true;

    static int get(Context c, String k, int def) {
        return c.getSharedPreferences("s", 0).getInt(k, def);
    }

    static void set(Context c, String k, int v) {
        c.getSharedPreferences("s", 0).edit().putInt(k, v).apply();
    }

    /** Call from attachBaseContext: applies the chosen locale to resources and to WebView. */
    static Context wrap(Context base) {
        int l = get(base, "lang", 1);
        Locale loc;
        if (l == 1) loc = Locale.TRADITIONAL_CHINESE;
        else if (l == 2) loc = Locale.ENGLISH;
        else loc = Resources.getSystem().getConfiguration().getLocales().get(0);
        zh = "zh".equals(loc.getLanguage());
        Locale.setDefault(loc);
        Configuration cfg = new Configuration(base.getResources().getConfiguration());
        cfg.setLocale(loc);
        return base.createConfigurationContext(cfg);
    }

    static boolean dark(Context c) {
        int t = get(c, "theme", 0);
        if (t == 1) return false;
        if (t == 2) return true;
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    /** Pick the Chinese or English text. */
    static String t(String zhText, String enText) {
        return zh ? zhText : enText;
    }
}
