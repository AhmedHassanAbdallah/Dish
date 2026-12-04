package com.ezaza.sunedit;

import android.graphics.Paint;
import android.widget.TextView;

/** Developer: Ahmed Hassan. */
public class Brand {
    public static final String NAME = "احمد حسن  𝐀𝐇𝐌𝐄𝐃 𝐇𝐀𝐒𝐒𝐀𝐍";
    public static final String CONTACT = "01015421255 ♥️";

    static final String NAME_PLAIN_LATIN = "احمد حسن  AHMED HASSAN";
    static final String NAME_PLAIN = "احمد حسن";
    static final String CONTACT_CHECK = "01015421255 ♥";
    static final String CONTACT_PLAIN = "01015421255";

    public static String name(Paint paint) {
        if (paint != null && paint.hasGlyph(NAME)) return NAME;
        if (paint != null && paint.hasGlyph(NAME_PLAIN_LATIN)) return NAME_PLAIN_LATIN;
        return NAME_PLAIN;
    }

    public static String contact(Paint paint) {
        if (paint != null && paint.hasGlyph(CONTACT_CHECK)) return CONTACT;
        return CONTACT_PLAIN;
    }

    public static void name(TextView view) {
        view.setText(name(view.getPaint()));
    }

    public static void contact(TextView view) {
        view.setText(contact(view.getPaint()));
    }
}
