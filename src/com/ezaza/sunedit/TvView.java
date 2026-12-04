package com.ezaza.sunedit;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Original simple TV icon for smart-TV cards; no brand artwork. */
public class TvView extends View {
    final String label;
    final int accent;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    public TvView(Context c, String label, int accent) { super(c); this.label = label; this.accent = accent; }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float sw = w * 0.92f, sh = h * 0.68f;
        float x = (w - sw) / 2f, y = h * 0.08f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF3A3150);
        c.drawRoundRect(new RectF(x, y, x + sw, y + sh), 18, 18, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(3f, w * 0.035f));
        p.setColor(accent);
        c.drawRoundRect(new RectF(x + sw * 0.08f, y + sh * 0.1f, x + sw * 0.92f, y + sh * 0.78f), 12, 12, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(accent);
        c.drawRoundRect(new RectF(x + sw * 0.42f, y + sh * 0.78f, x + sw * 0.58f, y + sh * 0.9f), 4, 4, p);
        c.drawRoundRect(new RectF(x + sw * 0.28f, y + sh * 0.9f, x + sw * 0.72f, y + sh * 0.98f), 6, 6, p);
        p.setColor(0xFFFFFFFF);
        p.setTextAlign(Paint.Align.CENTER);
        p.setFakeBoldText(true);
        float size = sh * 0.28f;
        p.setTextSize(size);
        float maxText = sw * 0.76f;
        while (size > 8f && p.measureText(label) > maxText) {
            size -= 1f;
            p.setTextSize(size);
        }
        float textY = y + sh * 0.48f - ((p.descent() + p.ascent()) / 2f);
        c.drawText(label, x + sw / 2f, textY, p);
    }
}
