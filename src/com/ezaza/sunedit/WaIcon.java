package com.ezaza.sunedit;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Original flat green chat-bubble-with-handset icon in WhatsApp-style colours (not the official logo file). */
public class WaIcon extends View {
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    public WaIcon(Context c) { super(c); }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2f, cx = w / 2f, cy = h / 2f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF25D366);
        c.drawCircle(cx, cy, r, p);
        // bubble: ring radius .56r, stroke .12r, gap at bottom-left for the tail
        p.setStyle(Paint.Style.STROKE);
        p.setColor(0xFFFFFFFF);
        p.setStrokeWidth(r * 0.12f);
        p.setStrokeCap(Paint.Cap.ROUND);
        float br = r * 0.56f;
        c.drawArc(new RectF(cx - br, cy - br, cx + br, cy + br), 125f, 325f, false, p);
        // tail: filled rounded triangle
        p.setStyle(Paint.Style.FILL);
        Path t = new Path();
        t.moveTo(cx - r * 0.50f, cy + r * 0.22f);
        t.lineTo(cx - r * 0.66f, cy + r * 0.74f);
        t.lineTo(cx - r * 0.12f, cy + r * 0.52f);
        t.close();
        c.drawPath(t, p);
        // handset: thick curved stroke with round ends
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(r * 0.19f);
        Path ph = new Path();
        ph.moveTo(cx - r * 0.20f, cy - r * 0.30f);
        ph.cubicTo(cx - r * 0.34f, cy - r * 0.02f, cx - r * 0.02f, cy + r * 0.30f, cx + r * 0.30f, cy + r * 0.20f);
        c.drawPath(ph, p);
        // earpiece / mouthpiece blobs
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(cx - r * 0.20f, cy - r * 0.30f, r * 0.105f, p);
        c.drawCircle(cx + r * 0.30f, cy + r * 0.20f, r * 0.105f, p);
    }
}
