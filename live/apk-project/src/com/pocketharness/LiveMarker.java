package com.pocketharness.live;

import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.view.WindowManager.LayoutParams;
import com.pocketharness.live.HarnessService.Node;

/** A non-interactive outline in display coordinates. Never covers the target's touch surface. */
final class LiveMarker {
    private final HarnessService owner;
    private final WindowManager wm;
    private View active;
    LiveMarker(HarnessService owner) {
        this.owner=owner;
        wm=owner.getSystemService(WindowManager.class);
    }
    void clear() {
        if (active==null) return;
        View v=active;
        active=null;
        v.animate().cancel();
        if (v.isAttachedToWindow()) wm.removeViewImmediate(v);
    }
    void show(Node n,boolean point) {
        clear();
        int unit=Math.max(1,Math.round(owner.getResources().getDisplayMetrics().density));
        int width=n.x2-n.x1, height=n.y2-n.y1;
        if (width<=0 || height<=0) return;
        View v=new View(owner);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        GradientDrawable shape=new GradientDrawable();
        shape.setCornerRadius(Math.min(height/2f,14*unit));
        shape.setStroke(2*unit,0xff009b89);
        shape.setColor(point?0x2835eccb:0x5547e7cc);
        v.setBackground(shape);
        LayoutParams p=new LayoutParams(width,height,LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE|LayoutParams.FLAG_NOT_TOUCHABLE|LayoutParams.FLAG_LAYOUT_IN_SCREEN|
            LayoutParams.FLAG_LAYOUT_NO_LIMITS,PixelFormat.TRANSLUCENT);
        p.gravity=Gravity.TOP|Gravity.LEFT;
        p.x=n.x1; p.y=n.y1;
        try { wm.addView(v,p); } catch (RuntimeException unavailable) { return; }
        active=v;
        v.setAlpha(.45f);
        v.animate().alpha(1).setDuration(105).start();
        v.postDelayed(() -> {
            if (active==v) v.animate().alpha(0).setDuration(220)
                .withEndAction(() -> { if (active==v) clear(); }).start();
        },point?2900:190);
    }
}
