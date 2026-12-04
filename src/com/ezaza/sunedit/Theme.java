package com.ezaza.sunedit;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

public class Theme {
    public static final int AUTO = 0, LIGHT = 1, DARK = 2;
    public static int BG, BG_MID, BG_END, CARD, CARD_ALT, FIELD, PUR, PUR_L, TXT, MUT, LINE, RED, GRN, GRN_L, WARN_BG, WARN_TXT, ERROR_BG;

    public static int mode(Context c) { return c.getSharedPreferences("s", 0).getInt("themeMode", AUTO); }

    public static boolean dark(Context c) {
        int mode = mode(c);
        if (mode == LIGHT) return false;
        if (mode == DARK) return true;
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    public static String modeName(Context c) {
        int mode = mode(c);
        return mode == LIGHT ? "فاتح" : mode == DARK ? "داكن" : "تلقائي";
    }

    public static void apply(Context c) {
        if (dark(c)) {
            BG = 0xFF17132A; BG_MID = 0xFF101B32; BG_END = 0xFF13251F;
            CARD = 0xB32E2A4D; CARD_ALT = 0xB3353157; FIELD = 0x9938335A;
            PUR = 0xFF8B5CF6; PUR_L = 0x804C3F7E;
            TXT = 0xFFF5F3FF; MUT = 0xFFBDB8D6; LINE = 0xFF49436A;
            RED = 0xFFFF7B7B; GRN = 0xFF43C98A; GRN_L = 0xFF173B31;
            WARN_BG = 0xFF4A3518; WARN_TXT = 0xFFFFD98A; ERROR_BG = 0xFF4A242A;
        } else {
            BG = 0xFFF6F1FF; BG_MID = 0xFFEAF5FF; BG_END = 0xFFEFFBF4;
            CARD = 0xD9FFFFFF; CARD_ALT = 0xD9FAF9FE; FIELD = 0xB3FFFFFF;
            PUR = 0xFF7C4DDB; PUR_L = 0xB3E3D9FA;
            TXT = 0xFF1E1B2E; MUT = 0xFF7C7893; LINE = 0xFFE6E1F2;
            RED = 0xFFD64545; GRN = 0xFF1E9E6A; GRN_L = 0xFFE3F6EE;
            WARN_BG = 0xFFFFF4D6; WARN_TXT = 0xFF805800; ERROR_BG = 0xFFFCE8E8;
        }
    }

    public static void applyBackground(View view) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{BG, BG_MID, BG_END});
        view.setBackground(g);
    }

    public static void applyWindow(Activity activity) {
        activity.getWindow().setStatusBarColor(BG);
        activity.getWindow().setNavigationBarColor(BG_END);
        activity.getWindow().getDecorView().setSystemUiVisibility(dark(activity) ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
    }
}
