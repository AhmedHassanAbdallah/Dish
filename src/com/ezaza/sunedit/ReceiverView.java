package com.ezaza.sunedit;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Simple original vector drawing of a satellite receiver box and dish (no photos). */
public class ReceiverView extends View {
    final int accent;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    public ReceiverView(Context c, int accent) { super(c); this.accent = accent; }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        p.setStyle(Paint.Style.FILL);
        // dish
        float dx = w * 0.5f, dy = h * 0.2f, dr = Math.min(w, h) * 0.3f;
        p.setColor(0xFF6B6286);
        c.drawArc(new RectF(dx - dr, dy - dr, dx + dr, dy + dr), 20, 180, true, p);
        p.setColor(accent);
        c.drawCircle(dx + dr * 0.55f, dy - dr * 0.55f, dr * 0.12f, p);
        p.setStrokeWidth(dr * 0.08f); p.setStyle(Paint.Style.STROKE); p.setColor(0xFF6B6286);
        c.drawLine(dx, dy + dr * 0.5f, dx, dy + dr * 1.1f, p);
        p.setStyle(Paint.Style.FILL);
        // receiver box
        float bw = w * 0.9f, bh = h * 0.24f, bx = (w - bw) / 2, by = h * 0.55f;
        p.setColor(0xFF3A3150);
        c.drawRoundRect(new RectF(bx, by, bx + bw, by + bh), 14, 14, p);
        p.setColor(0xFF1E1A2B);
        c.drawRoundRect(new RectF(bx + bw * 0.08f, by + bh * 0.25f, bx + bw * 0.5f, by + bh * 0.75f), 6, 6, p);
        p.setColor(accent);
        c.drawCircle(bx + bw * 0.68f, by + bh * 0.5f, bh * 0.1f, p);
        p.setColor(0xFF6B6286);
        c.drawCircle(bx + bw * 0.82f, by + bh * 0.5f, bh * 0.1f, p);
        // feet
        c.drawRect(bx + bw * 0.1f, by + bh, bx + bw * 0.2f, by + bh + 8, p);
        c.drawRect(bx + bw * 0.8f, by + bh, bx + bw * 0.9f, by + bh + 8, p);
    }
}
