package com.ezaza.sunedit;

import android.app.AlertDialog;
import android.content.Context;
import android.view.View;
import android.view.Window;

/** Plain themed AlertDialog builder (right-to-left, follows the in-app light/dark theme). No watermark. */
public class Dlg extends AlertDialog.Builder {
    public Dlg(Context c) {
        super(c, Theme.dark(c) ? android.R.style.Theme_Material_Dialog_Alert : android.R.style.Theme_Material_Light_Dialog_Alert);
    }

    @Override
    public AlertDialog show() {
        AlertDialog d = super.show();
        rtl(d);
        return d;
    }

    @Override
    public AlertDialog create() {
        AlertDialog d = super.create();
        Window w = d.getWindow();
        if (w != null) w.getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return d;
    }

    static void rtl(AlertDialog d) {
        try {
            Window w = d.getWindow();
            if (w != null) w.getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        } catch (Exception ignored) { }
    }
}
