package com.pocketharness.live;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Passive native progress/review card for one TaskRun generation.
 *
 * It only renders a stage, an optional sanitized public label in REVIEW and
 * two explicit callbacks (prepare draft / cancel). It never dispatches tools,
 * opens apps, starts audio or requests focus.
 *
 * Emulator inspection plan (disposable PocketLiveQA only, synthetic fixture):
 * 1. Night mode: toggle `adb shell cmd uimode night yes` and `no` while the card
 *    is in SEARCH, REVIEW and DRAFT. Confirm mint/lavender labels and white
 *    result text remain legible against the dark panel over both light and dark
 *    fixture screens, and that no hidden result text remains after leaving
 *    REVIEW or after the card is detached.
 * 2. Reduced motion: with the system animator scale set to 0 / remove animations
 *    enabled, confirm this card itself adds no animation or delay and the
 *    stage/result appear immediately; cancellation remains reachable.
 * 3. TalkBack: enable TalkBack on the disposable emulator (or inspect via
 *    UIAutomator). Confirm the stage label is announced politely, REVIEW reads
 *    the public result once followed by "Prepare draft" and "Cancel task"
 *    controls, SEARCH exposes "Cancel task" and no result, DRAFT never
 *    announces success, buttons are 48 dp or larger, text wraps at 2.0 font
 *    scale, and no stage moves focus into the microphone or opens the keyboard.
 * 4. Small screen/landscape: resize to a 320x480 dp profile or landscape; the
 *    card caps height at half the display and buttons stay reachable without
 *    covering the microphone stop control.
 */
final class TaskProgress extends LinearLayout {
    private final LiveStyle style;
    private final TextView stageLabel;
    private final TextView resultText,effectText;
    private final LinearLayout actions;
    private final TextView acceptButton;
    private final TextView cancelButton;
    private long generation;
    private Runnable acceptAction;
    private Runnable cancelAction;
    private boolean actionsLive;

    TaskProgress(Context context) {
        super(context);
        style = new LiveStyle(context);
        setOrientation(VERTICAL);
        setPadding(style.dp(14), style.dp(10), style.dp(14), style.dp(10));
        GradientDrawable background = style.surface(LiveStyle.PANEL, 20);
        background.setStroke(style.dp(1), 0xff544f61);
        setBackground(background);
        setFocusable(false);
        setFocusableInTouchMode(false);
        setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        setClipToPadding(false);

        stageLabel = style.label("", 14, LiveStyle.MINT);
        stageLabel.setTypeface(style.font(true));
        stageLabel.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        stageLabel.setSingleLine(false);
        stageLabel.setPadding(0, 0, 0, style.dp(4));
        addView(stageLabel, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        resultText = style.label("", 16, Color.WHITE);
        resultText.setTypeface(style.font(true));
        resultText.setLineSpacing(style.dp(2), 1);
        resultText.setSingleLine(false);
        resultText.setMaxLines(4);
        resultText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        resultText.setTextIsSelectable(false);
        resultText.setPadding(0, 0, 0, style.dp(8));
        resultText.setVisibility(GONE);
        addView(resultText, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        effectText=style.label("",14,LiveStyle.MUTED);
        effectText.setSingleLine(false);
        effectText.setPadding(0,0,0,style.dp(10));
        effectText.setVisibility(GONE);
        addView(effectText,new LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT));

        actions = new LinearLayout(context);
        actions.setOrientation(HORIZONTAL);
        actions.setGravity(android.view.Gravity.CENTER_VERTICAL);
        actions.setPadding(0, style.dp(2), 0, 0);
        acceptButton = style.action("Prepare draft");
        acceptButton.setMinHeight(style.dp(48));
        acceptButton.setMinimumHeight(style.dp(48));
        acceptButton.setMinWidth(style.dp(48));
        acceptButton.setSingleLine(false);
        acceptButton.setContentDescription("Prepare draft");
        acceptButton.setFocusable(true);
        acceptButton.setFocusableInTouchMode(false);
        cancelButton = style.label("Cancel", 15, Color.WHITE);
        cancelButton.setTypeface(style.font(true));
        cancelButton.setGravity(android.view.Gravity.CENTER);
        cancelButton.setMinHeight(style.dp(48));
        cancelButton.setMinimumHeight(style.dp(48));
        cancelButton.setMinWidth(style.dp(48));
        cancelButton.setPadding(style.dp(8), 0, style.dp(8), 0);
        cancelButton.setBackground(style.surface(0xff393745, 24));
        cancelButton.setContentDescription("Cancel task");
        cancelButton.setSingleLine(false);
        cancelButton.setFocusable(true);
        cancelButton.setFocusableInTouchMode(false);
        LayoutParams acceptParams = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1.4f);
        LayoutParams cancelParams = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        cancelParams.leftMargin = style.dp(8);
        actions.addView(acceptButton, acceptParams);
        actions.addView(cancelButton, cancelParams);
        actions.setVisibility(GONE);
        addView(actions, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        render(null, "", null, null);
    }

    void render(TaskRun.Stage stage, String displayLabel, Runnable accept, Runnable cancel) {
        long ticket = ++generation;
        detachListeners();
        stageLabel.setText("");
        stageLabel.setVisibility(GONE);
        resultText.setText("");
        resultText.setVisibility(GONE);
        effectText.setVisibility(GONE);
        actions.setVisibility(GONE);
        acceptButton.setVisibility(GONE);
        cancelButton.setVisibility(GONE);
        acceptButton.setEnabled(false);
        cancelButton.setEnabled(false);
        if (stage == null) return;
        String heading;
        switch (stage) {
            case SEARCH:
                heading = "Searching";
                stageLabel.setTextColor(LiveStyle.MINT);
                bindActions(ticket, null, cancel);
                break;
            case REVIEW:
                heading = "Review result";
                stageLabel.setTextColor(LiveStyle.LILAC);
                String clean = sanitize(displayLabel);
                if (!clean.isEmpty()) {
                    resultText.setText(clean);
                    resultText.setVisibility(VISIBLE);
                }
                if(!clean.isEmpty())effectText.setVisibility(VISIBLE);
                bindActions(ticket, clean.isEmpty() ? null : accept, cancel);
                break;
            case DRAFT:
                heading = "Preparing draft";
                stageLabel.setTextColor(LiveStyle.MINT);
                break;
            case CONSUMED:
                heading = "Draft preview ready";
                stageLabel.setTextColor(LiveStyle.MINT);
                break;
            case CANCELLED:
                heading = "Cancelled";
                stageLabel.setTextColor(LiveStyle.MUTED);
                break;
            case EXPIRED:
                heading = "Timed out";
                stageLabel.setTextColor(LiveStyle.AMBER);
                break;
            default:
                heading = "";
        }
        stageLabel.setText(heading);
        stageLabel.setVisibility(heading.isEmpty() ? GONE : VISIBLE);
    }

    void destination(AppGoal.Destination destination){
        effectText.setText(destination.effect);
        String label=destination.action;
        acceptButton.setText(label);
        acceptButton.setContentDescription(label);
    }

    private void bindActions(long ticket, Runnable accept, Runnable cancel) {
        if (accept != null) {
            acceptAction = accept;
            acceptButton.setVisibility(VISIBLE);
            acceptButton.setEnabled(true);
            acceptButton.setOnClickListener(v -> deliver(true, ticket));
        }
        if (cancel != null) {
            cancelAction = cancel;
            cancelButton.setVisibility(VISIBLE);
            cancelButton.setEnabled(true);
            cancelButton.setOnClickListener(v -> deliver(false, ticket));
        }
        actions.setVisibility((accept != null || cancel != null) ? VISIBLE : GONE);
        actionsLive = accept != null || cancel != null;
    }

    private void deliver(boolean accept, long ticket) {
        if (ticket != generation || !actionsLive) return;
        actionsLive = false;
        Runnable action = accept ? acceptAction : cancelAction;
        acceptAction = null;
        cancelAction = null;
        acceptButton.setOnClickListener(null);
        cancelButton.setOnClickListener(null);
        acceptButton.setEnabled(false);
        cancelButton.setEnabled(false);
        if (action != null) action.run();
    }

    private void detachListeners() {
        actionsLive = false;
        acceptAction = null;
        cancelAction = null;
        acceptButton.setOnClickListener(null);
        cancelButton.setOnClickListener(null);
        acceptButton.setEnabled(false);
        cancelButton.setEnabled(false);
    }

    private static String sanitize(String label) {
        if (label == null) return "";
        String clean = label.trim();
        if (clean.isEmpty() || clean.matches("(?s).*[\\p{Cc}\\p{Cf}\\p{Cs}].*")) return "";
        return clean;
    }

    @Override protected void onDetachedFromWindow() {
        generation++;
        detachListeners();
        stageLabel.setText("");
        stageLabel.setVisibility(GONE);
        resultText.setText("");
        resultText.setVisibility(GONE);
        effectText.setVisibility(GONE);
        actions.setVisibility(GONE);
        acceptButton.setVisibility(GONE);
        cancelButton.setVisibility(GONE);
        super.onDetachedFromWindow();
    }

    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        DisplayMetrics metrics = getResources().getDisplayMetrics();
        int widthMode = MeasureSpec.getMode(widthMeasureSpec);
        int width = widthMode == MeasureSpec.UNSPECIFIED
            ? Math.min(style.dp(340), Math.max(1, metrics.widthPixels - style.dp(16)))
            : Math.min(MeasureSpec.getSize(widthMeasureSpec), Math.max(1, metrics.widthPixels - style.dp(8)));
        int maxHeight = Math.max(style.dp(48), Math.min(style.dp(320), metrics.heightPixels / 2));
        if (MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.UNSPECIFIED) {
            int supplied = MeasureSpec.getSize(heightMeasureSpec);
            if (supplied > 0) maxHeight = Math.min(maxHeight, Math.max(style.dp(48), supplied));
        }
        super.onMeasure(MeasureSpec.makeMeasureSpec(Math.max(1, width), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST));
    }
}
