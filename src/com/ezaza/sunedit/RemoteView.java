package com.ezaza.sunedit;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Simple original vector drawing of a remote control (no photos). */
public class RemoteView extends View {
    final int kind; // 0 sunplus, 1 gx, 2 hisilicon
    final int accent;
    final String label;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    public RemoteView(Context c, int kind, int accent) { this(c, kind, accent, null); }
    public RemoteView(Context c, int kind, int accent, String label) { super(c); this.kind = kind; this.accent = accent; this.label = label; }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float bw = Math.min(w * 0.8f, h * 0.42f), bh = h * 0.94f;
        float x = (w - bw) / 2, y = h * 0.03f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF3A3150);
        c.drawRoundRect(new RectF(x, y, x + bw, y + bh), bw * 0.25f, bw * 0.25f, p);
        // power button
        p.setColor(0xFFE5484D);
        c.drawCircle(x + bw * 0.25f, y + bh * 0.09f, bw * 0.1f, p);
        // mute
        p.setColor(0xFF6B6286);
        c.drawCircle(x + bw * 0.75f, y + bh * 0.09f, bw * 0.1f, p);
        // dpad
        float cx = x + bw / 2, cy = y + bh * 0.34f, r = bw * 0.3f;
        p.setColor(0xFF4D4468);
        c.drawCircle(cx, cy, r, p);
        p.setColor(accent);
        c.drawCircle(cx, cy, r * 0.38f, p);
        // style differs per type
        if (kind == 0) {
            // number grid 3x3
            grid(c, x, y + bh * 0.58f, bw, bh * 0.3f, 3, 3, 0xFF6B6286);
        } else if (kind == 1) {
            // color keys then 3x2 grid
            float ky = y + bh * 0.58f;
            int[] cols = {0xFFE5484D, 0xFF3FB950, 0xFFF2C94C, 0xFF3B82F6};
            for (int i = 0; i < 4; i++) { p.setColor(cols[i]); c.drawRoundRect(new RectF(x + bw * (0.1f + i * 0.21f), ky, x + bw * (0.27f + i * 0.21f), ky + bh * 0.03f), 6, 6, p); }
            grid(c, x, y + bh * 0.66f, bw, bh * 0.24f, 3, 2, 0xFF6B6286);
        } else {
            // wide bar + 4x2 grid
            p.setColor(accent);
            c.drawRoundRect(new RectF(x + bw * 0.15f, y + bh * 0.58f, x + bw * 0.85f, y + bh * 0.62f), 8, 8, p);
            grid(c, x, y + bh * 0.66f, bw, bh * 0.24f, 4, 2, 0xFF6B6286);
        }
        if (label != null && !label.isEmpty()) {
            // receiver type printed at the bottom of the remote, shrunk to fit its width
            p.setColor(0xFFFFFFFF);
            p.setTextAlign(Paint.Align.CENTER);
            p.setFakeBoldText(true);
            float size = bw * 0.2f;
            p.setTextSize(size);
            while (size > 6f && p.measureText(label) > bw * 0.82f) { size -= 1f; p.setTextSize(size); }
            float ty = y + bh * 0.945f - ((p.descent() + p.ascent()) / 2f);
            c.drawText(label, x + bw / 2f, ty, p);
            p.setFakeBoldText(false);
        }
    }

    void grid(Canvas c, float x, float y, float bw, float gh, int cols, int rows, int col) {
        p.setColor(col);
        float cw = bw * 0.8f / cols, ch = gh / rows;
        for (int i = 0; i < cols; i++) for (int j = 0; j < rows; j++) {
            float l = x + bw * 0.1f + i * cw + cw * 0.12f, t = y + j * ch + ch * 0.12f;
            c.drawRoundRect(new RectF(l, t, l + cw * 0.76f, t + ch * 0.7f), 8, 8, p);
        }
    }
}
