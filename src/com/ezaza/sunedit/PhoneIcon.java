package com.ezaza.sunedit;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Simple original phone handset icon. */
public class PhoneIcon extends View {
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    public PhoneIcon(Context c) { super(c); }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2f, cx = w / 2f, cy = h / 2f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(Theme.PUR);
        c.drawCircle(cx, cy, r, p);
        p.setColor(0xFFFFFFFF);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(r * 0.20f);
        p.setStrokeCap(Paint.Cap.ROUND);
        Path ph = new Path();
        ph.moveTo(cx - r * 0.32f, cy - r * 0.30f);
        ph.cubicTo(cx - r * 0.44f, cy + r * 0.02f, cx - r * 0.02f, cy + r * 0.42f, cx + r * 0.34f, cy + r * 0.30f);
        c.drawPath(ph, p);
        p.setStyle(Paint.Style.FILL);
        c.drawRoundRect(new RectF(cx - r * 0.47f, cy - r * 0.48f, cx - r * 0.13f, cy - r * 0.18f), r * 0.12f, r * 0.12f, p);
        c.drawRoundRect(new RectF(cx + r * 0.12f, cy + r * 0.16f, cx + r * 0.46f, cy + r * 0.46f), r * 0.12f, r * 0.12f, p);
    }
}
