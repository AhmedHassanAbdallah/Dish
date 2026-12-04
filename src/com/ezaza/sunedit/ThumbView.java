package com.ezaza.sunedit;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Round receiver picture inside a violet ring; shows a neutral receiver icon until (or without) a picture. */
public class ThumbView extends View {
    Bitmap bmp;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    public ThumbView(Context c) { super(c); }
    public void setBitmap(Bitmap b) { bmp = b; invalidate(); }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), d = Math.min(w, h), cx = w / 2, cy = h / 2, r = d / 2 - 2;
        float ring = d * 0.04f;
        p.setStyle(Paint.Style.FILL); p.setShader(null);
        p.setColor(Theme.PUR);
        c.drawCircle(cx, cy, r, p);
        float ir = r - ring;
        if (bmp != null) {
            p.setColor(0xFFFFFFFF);
            c.drawCircle(cx, cy, ir, p);
            float s = Math.min(bmp.getWidth(), bmp.getHeight());
            Rect src = new Rect((int) ((bmp.getWidth() - s) / 2), (int) ((bmp.getHeight() - s) / 2), (int) ((bmp.getWidth() + s) / 2), (int) ((bmp.getHeight() + s) / 2));
            float ip = ir - d * 0.03f;
            Path clip = new Path(); clip.addCircle(cx, cy, ip, Path.Direction.CW);
            c.save(); c.clipPath(clip);
            c.drawBitmap(bmp, src, new RectF(cx - ip, cy - ip, cx + ip, cy + ip), p);
            c.restore();
        } else {
            p.setColor(0xFF2A2442);
            c.drawCircle(cx, cy, ir, p);
            p.setColor(0xFF6B6286);
            c.drawRoundRect(new RectF(cx - d * 0.28f, cy + d * 0.02f, cx + d * 0.28f, cy + d * 0.2f), 6, 6, p);
            p.setColor(Theme.PUR);
            c.drawArc(new RectF(cx - d * 0.18f, cy - d * 0.28f, cx + d * 0.18f, cy + d * 0.08f), 20, 180, true, p);
        }
    }
}
