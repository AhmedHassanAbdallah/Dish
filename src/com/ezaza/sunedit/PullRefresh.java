package com.ezaza.sunedit;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.ProgressBar;

/** Pull-down-to-refresh around a scrolling view: drag down at the top, release, the listener runs. */
public class PullRefresh extends FrameLayout {
    public interface OnRefresh { void onRefresh(Runnable done); }

    View content;
    final ProgressBar spinner;
    OnRefresh listener;
    boolean refreshing, dragging;
    float startY;
    final int touchSlop;
    final int trigger;

    public PullRefresh(Context c) {
        super(c);
        touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        trigger = (int) (72 * c.getResources().getDisplayMetrics().density);
        spinner = new ProgressBar(c);
        spinner.setIndeterminate(true);
        int s = (int) (36 * c.getResources().getDisplayMetrics().density);
        LayoutParams lp = new LayoutParams(s, s, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = (int) (8 * c.getResources().getDisplayMetrics().density);
        spinner.setVisibility(GONE);
        addView(spinner, lp);
    }

    public void setContent(View v) {
        if (content != null) removeView(content);
        content = v;
        addView(v, 0, new LayoutParams(-1, -1));
    }

    public void setOnRefreshListener(OnRefresh l) { listener = l; }

    boolean atTop() { return content == null || !content.canScrollVertically(-1); }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        if (refreshing || listener == null) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                startY = e.getY();
                dragging = false;
                break;
            case MotionEvent.ACTION_MOVE:
                if (!dragging && atTop() && e.getY() - startY > touchSlop) {
                    dragging = true;
                    return true;
                }
                break;
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!dragging) return super.onTouchEvent(e);
        float dy = Math.max(0, e.getY() - startY);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                float pull = Math.min(dy, trigger * 1.6f) * 0.5f;
                content.setTranslationY(pull);
                spinner.setVisibility(VISIBLE);
                spinner.setAlpha(Math.min(1f, dy / trigger));
                return true;
            case MotionEvent.ACTION_UP:
                dragging = false;
                if (dy >= trigger) start();
                else reset();
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                reset();
                return true;
        }
        return true;
    }

    void start() {
        refreshing = true;
        spinner.setAlpha(1f);
        spinner.setVisibility(VISIBLE);
        content.animate().translationY(trigger * 0.6f).setDuration(120).start();
        listener.onRefresh(() -> new android.os.Handler(android.os.Looper.getMainLooper()).post(this::reset));
    }

    void reset() {
        refreshing = false;
        spinner.setVisibility(GONE);
        if (content != null) content.animate().translationY(0).setDuration(150).start();
    }
}
