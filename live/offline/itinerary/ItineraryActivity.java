package dev.pocket.itinerary;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Second independent synthetic app with a nonstandard accessibility layout:
 * schedule rows are bare aligned TextView cells (no semantic row container or
 * collection info), and a canvas-drawn route diagram is visible to people but
 * exposes no accessibility nodes at all. No network permission.
 */
public final class ItineraryActivity extends Activity {
    private static final int BG = 0xfff8f4ec, INK = 0xff26221b, MUTED = 0xff6d6455,
        ACCENT = 0xff8a4b18, LINE = 0xffe7dccb, CARD = 0xfffffdf8;

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    private TextView cell(String text, float size, int color, boolean bold, int gravity) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setGravity(gravity);
        v.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        v.setIncludeFontPadding(false);
        v.setPadding(dp(6), dp(14), dp(6), dp(14));
        return v;
    }

    private static final class RouteCanvas extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        RouteCanvas(Context c) { super(c); }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xfffff3df);
            canvas.drawRoundRect(0, 0, w, h, 24, 24, paint);
            // Decorative route diagram drawn only on canvas, with no accessibility node.
            paint.setColor(0xffc98a45);
            paint.setStrokeWidth(8);
            canvas.drawLine(w * 0.14f, h * 0.56f, w * 0.86f, h * 0.56f, paint);
            paint.setColor(0xff8a4b18);
            canvas.drawCircle(w * 0.14f, h * 0.56f, 14, paint);
            canvas.drawCircle(w * 0.50f, h * 0.56f, 14, paint);
            canvas.drawCircle(w * 0.86f, h * 0.56f, 14, paint);
            paint.setColor(0xff5f3b18);
            paint.setTextSize(34);
            paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            canvas.drawText("Route map · Gate B · 6 min walk", w * 0.08f, h * 0.28f, paint);
            paint.setTextSize(26);
            paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            canvas.drawText("North pier", w * 0.05f, h * 0.85f, paint);
            canvas.drawText("Harbour", w * 0.42f, h * 0.85f, paint);
            canvas.drawText("Market", w * 0.76f, h * 0.85f, paint);
        }
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(0xffefe6d7);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22), dp(22), dp(22), dp(28));
        scroll.addView(root, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = cell("Travel Board", 26, INK, true, Gravity.START);
        title.setPadding(dp(2), 0, dp(2), dp(2));
        root.addView(title);
        TextView sub = cell("Synthetic day plan", 14, MUTED, false, Gravity.START);
        sub.setPadding(dp(2), 0, dp(2), dp(16));
        root.addView(sub);

        RouteCanvas map = new RouteCanvas(this);
        root.addView(map, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(150)));

        TextView section = cell("Arrivals board", 13, ACCENT, true, Gravity.START);
        section.setPadding(dp(4), dp(18), dp(2), dp(6));
        section.setLetterSpacing(0.06f);
        root.addView(section);

        LinearLayout table = new LinearLayout(this);
        table.setOrientation(LinearLayout.VERTICAL);
        table.setBackgroundColor(CARD);
        table.setPadding(dp(12), dp(4), dp(12), dp(4));
        root.addView(table, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        table.addView(tableRow("Service", "Arrives", 13, MUTED, false));
        table.addView(tableRow("Coastal", "08:55", 20, INK, true));
        table.addView(tableRow("Express", "08:45", 20, INK, true));
        table.addView(tableRow("Valley", "09:10", 20, INK, true));

        TextView footer = cell("Synthetic schedule · no network", 12, MUTED, false, Gravity.START);
        footer.setPadding(dp(4), dp(18), dp(4), 0);
        root.addView(footer);

        setContentView(scroll);
    }

    private LinearLayout tableRow(String service, String time, float size, int color, boolean bold) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        // Bare aligned TextViews; no clickable row container and no collection info.
        TextView name = cell(service, size, color, bold, Gravity.START);
        row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView arrival = cell(time, size, color, bold, Gravity.END);
        row.addView(arrival, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }
}
