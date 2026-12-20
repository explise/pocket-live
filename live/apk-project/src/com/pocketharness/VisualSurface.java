package com.pocketharness.live;

import android.accessibilityservice.AccessibilityService;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import static android.view.WindowManager.LayoutParams;

/**
 * Renders validated visual plans as native Android overlays: a floating card
 * plus pass-through annotation and highlight windows anchored to verified
 * screen bounds. Returns only dismissal, choice and voice-cue events.
 */
final class VisualSurface {
    interface Listener {
        void onDismissRequested();
        void onChoice(int index, String id);
        void onVoiceRequested();
    }

    interface Renderer {
        View render(VisualPlan.Extension part, LinearLayout content);
    }

    private static final Map<String, Renderer> RENDERERS = new LinkedHashMap<>();

    static synchronized boolean registerExtension(String type, Renderer renderer) {
        if (type == null || renderer == null || !type.matches("[a-z][a-z0-9_]{1,15}")) return false;
        if (VisualPlanner.extension(type) == null || RENDERERS.containsKey(type) || RENDERERS.size() >= 4) return false;
        RENDERERS.put(type, renderer);
        return true;
    }

    static synchronized boolean unregisterExtension(String type) {
        return type != null && RENDERERS.remove(type) != null;
    }

    static synchronized boolean hasRenderer(String type) {
        return RENDERERS.containsKey(type);
    }

    private static final int CARD_TOP = 0xff272632, CARD_BOTTOM = 0xff191820;
    private static final int CARD_STROKE = 0xff393745;
    private static final int TEXT = 0xfffaf9fe, MUTED = LiveStyle.MUTED, MINT = LiveStyle.MINT, MINT_DIM = 0xff78758a;
    private static final int WARM = LiveStyle.AMBER, ROW_BG = 0xff302f3b, ROW_STROKE = 0xff494653;
    private static final int WIN_BG = 0xff353249, WIN_STROKE = LiveStyle.LILAC, TIE_BG = 0xff2b2c21, TIE_STROKE = 0xffc9b374;
    private static final int INK = LiveStyle.INK;

    private final HarnessService service;
    private final WindowManager wm;
    private final LiveStyle style;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final BoundedScrollView card;
    private final LayoutParams cardParams;
    private final MarkLayer marks;
    private final LayoutParams marksParams;
    private final List<View> pins = new ArrayList<>();
    private final List<LayoutParams> pinParams = new ArrayList<>();

    private LinearLayout content;
    private Listener listener;
    private VisualPlan plan;
    private ScreenFrame frame;
    private ScreenBinding binding;
    private boolean cardAttached, marksAttached, collapsed;
    private String shownWindow = "";
    private Rect cardRect = new Rect();
    private Rect safeRect = new Rect();
    private int fullW, fullH;
    private final List<Rect> placedPinRects = new ArrayList<>();

    VisualSurface(HarnessService service) {
        this.service = service;
        this.wm = service.getSystemService(WindowManager.class);
        this.style = new LiveStyle(service);
        card = new BoundedScrollView(service);
        card.setVerticalScrollBarEnabled(true);
        card.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
        card.setClipToOutline(true);
        card.setFillViewport(false);
        GradientDrawable shell = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{CARD_TOP, CARD_BOTTOM});
        shell.setCornerRadius(dp(26));
        shell.setStroke(dp(1), CARD_STROKE);
        card.setBackground(shell);
        cardParams = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
            LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE | LayoutParams.FLAG_NOT_TOUCH_MODAL | LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            android.graphics.PixelFormat.TRANSLUCENT);
        cardParams.gravity = Gravity.TOP | Gravity.LEFT;
        marks = new MarkLayer(service);
        marksParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT,
            LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE | LayoutParams.FLAG_NOT_TOUCHABLE | LayoutParams.FLAG_NOT_TOUCH_MODAL
                | LayoutParams.FLAG_LAYOUT_IN_SCREEN | LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.TRANSLUCENT);
        marksParams.gravity = Gravity.TOP | Gravity.LEFT;
    }

    private int dp(int value) { return Math.round(value * service.getResources().getDisplayMetrics().density); }
    private float sp(int value) { return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, service.getResources().getDisplayMetrics()); }

    boolean isShown() { return plan != null && (cardAttached || marksAttached); }
    String shownWindow() { return shownWindow; }
    VisualPlan currentPlan() { return plan; }
    Rect cardRect() { return new Rect(cardRect); }
    List<Rect> annotationRects() { return marks.annotationRects(); }

    // ------------------------------------------------------------------ lifecycle

    boolean show(VisualPlan next, ScreenFrame nextFrame, ScreenBinding nextBinding, Listener nextListener) {
        if (next == null || next.dismiss || nextFrame == null || nextBinding == null || !nextBinding.matches(nextFrame)) {
            dismiss();
            return false;
        }
        if (!renderersReady(next)) { dismiss(); return false; }
        dismiss();
        plan = next;
        frame = nextFrame;
        binding = nextBinding;
        listener = nextListener;
        shownWindow = nextBinding.window;
        try {
            measureScreen();
            if (!layoutCard(true)) { dismiss(); return false; }
            addMarksWindow();
            addPins();
            addCardWindow();
            marks.setContentDescription(next.summary);
            announce(next.summary);
            if (animationsEnabled()) {
                card.setAlpha(0f);
                card.setTranslationY(dp(8));
                card.animate().alpha(1f).translationY(0f).setDuration(170)
                    .setInterpolator(new DecelerateInterpolator()).start();
                marks.setAlpha(0f);
                marks.animate().alpha(1f).setDuration(150).start();
            } else {
                card.setAlpha(1f); card.setTranslationY(0f); marks.setAlpha(1f);
            }
            return cardAttached;
        } catch (RuntimeException unavailable) {
            dismiss();
            return false;
        }
    }

    /** Update an existing surface in place (for example a new comparison basis). */
    boolean update(VisualPlan next, ScreenFrame nextFrame, ScreenBinding nextBinding) {
        if (!isShown() || next == null || next.dismiss || nextFrame == null || nextBinding == null
            || !nextBinding.matches(nextFrame) || !nextBinding.window.equals(shownWindow)) return false;
        if (!renderersReady(next)) { dismiss(); return false; }
        plan = next;
        frame = nextFrame;
        binding = nextBinding;
        try {
            measureScreen();
            if (!layoutCard(true)) { dismiss(); return false; }
            if (cardAttached) {
                cardParams.x = cardRect.left;
                cardParams.y = cardRect.top;
                cardParams.width = cardRect.width();
                wm.updateViewLayout(card, cardParams);
            }
            if (marksAttached) {
                marks.configure(plan, binding, cardRect, safeRect, fullW, fullH);
                marks.setContentDescription(next.summary);
                marks.invalidate();
            }
            rebuildPins();
            announce(next.summary);
            return true;
        } catch (RuntimeException unavailable) {
            dismiss();
            return false;
        }
    }

    void dismiss() {
        ui.removeCallbacksAndMessages(null);
        for (View pin : pins) {
            try { pin.animate().cancel(); if (pin.isAttachedToWindow()) wm.removeViewImmediate(pin); }
            catch (RuntimeException ignored) {}
        }
        pins.clear();
        pinParams.clear();
        placedPinRects.clear();
        try {
            marks.animate().cancel();
            if (marksAttached) wm.removeViewImmediate(marks);
        } catch (RuntimeException ignored) {}
        marksAttached = false;
        try {
            card.animate().cancel();
            if (cardAttached) wm.removeViewImmediate(card);
        } catch (RuntimeException ignored) {}
        cardAttached = false;
        if (content != null) { card.removeView(content); content = null; }
        plan = null;
        frame = null;
        binding = null;
        listener = null;
        shownWindow = "";
        collapsed = false;
        marks.reset();
    }

    private boolean renderersReady(VisualPlan candidate) {
        for (VisualPlan.Part part : candidate.parts) {
            if (!(part instanceof VisualPlan.Extension)) continue;
            String type = part.type;
            if (VisualPlanner.extension(type) == null) return false;
            synchronized (VisualSurface.class) { if (!RENDERERS.containsKey(type)) return false; }
        }
        return true;
    }

    private void announce(String text) {
        if (text == null || text.isEmpty()) return;
        card.announceForAccessibility(text);
    }

    private boolean animationsEnabled() {
        if (Build.VERSION.SDK_INT >= 26) return ValueAnimator.areAnimatorsEnabled();
        try {
            return android.provider.Settings.Global.getFloat(service.getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f;
        } catch (RuntimeException unavailable) { return true; }
    }

    // ------------------------------------------------------------------ geometry

    private void measureScreen() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowManager wmi = service.getSystemService(WindowManager.class);
            android.view.WindowMetrics metrics = wmi.getCurrentWindowMetrics();
            Rect bounds = metrics.getBounds();
            fullW = bounds.width();
            fullH = bounds.height();
            WindowInsets insets = metrics.getWindowInsets();
            android.graphics.Insets bars = insets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            safeRect.set(bars.left, bars.top, fullW - bars.right, fullH - bars.bottom);
        } else {
            android.util.DisplayMetrics metrics = service.getResources().getDisplayMetrics();
            fullW = metrics.widthPixels;
            fullH = metrics.heightPixels;
            safeRect.set(0, dp(24), fullW, fullH - dp(24));
        }
        if (safeRect.width() < dp(160) || safeRect.height() < dp(160)) safeRect.set(0, 0, fullW, fullH);
    }

    private List<Rect> placementTargets() {
        List<Rect> targets = new ArrayList<>();
        if (plan == null || binding == null) return targets;
        List<String> ids = new ArrayList<>();
        if (plan.highlight() != null) ids.addAll(plan.highlight().ids);
        if (plan.arrow() != null) ids.add(plan.arrow().id);
        if (plan.question() != null) for (VisualPlan.Choice choice : plan.question().choices) ids.add(choice.id);
        for (String id : ids) {
            ScreenBinding.Anchor anchor = binding.anchor(id);
            if (anchor == null) continue;
            Rect r = new Rect(anchor.x1, anchor.y1, anchor.x2, anchor.y2);
            if (!r.intersect(safeRect)) continue;
            if (!targets.contains(r)) targets.add(r);
        }
        return targets;
    }

    private static boolean hitsAny(Rect candidate, List<Rect> targets, int margin) {
        for (Rect target : targets) {
            Rect expanded = new Rect(target.left - margin, target.top - margin, target.right + margin, target.bottom + margin);
            if (Rect.intersects(candidate, expanded)) return true;
        }
        return false;
    }

    private int placeY(int width, int height, List<Rect> targets, int bottomReserve) {
        int x = (fullW - width) / 2;
        int top = safeRect.top + dp(6);
        int bottom = safeRect.bottom - bottomReserve - dp(6);
        if (height > bottom - top) return -1;
        int minTop = Integer.MAX_VALUE, maxBottom = Integer.MIN_VALUE;
        for (Rect target : targets) {
            minTop = Math.min(minTop, target.top);
            maxBottom = Math.max(maxBottom, target.bottom);
        }
        int[] candidates;
        int gap = plan != null && plan.arrow() != null ? dp(24) : dp(10);
        if (targets.isEmpty()) candidates = new int[]{safeRect.top + dp(8), bottom - height};
        else candidates = new int[]{
            maxBottom + gap, minTop - gap - height,
            safeRect.top + dp(8), bottom - height, (safeRect.top + safeRect.bottom - height) / 2
        };
        for (int raw : candidates) {
            int y = Math.max(top, Math.min(bottom - height, raw));
            Rect candidate = new Rect(x, y, x + width, y + height);
            if (!hitsAny(candidate, targets, dp(4))) return y;
        }
        return -1;
    }

    private boolean layoutCard(boolean allowCollapse) {
        int horizontal = Math.min(dp(440), Math.max(0, safeRect.width() - dp(20)));
        if (plan.marksOnly()) horizontal = Math.min(horizontal, dp(340));
        if (horizontal < dp(180)) return false;
        int available = Math.max(dp(96), safeRect.height() - dp(104) - dp(16));
        int normalMax = Math.max(dp(120), Math.min(Math.round(safeRect.height() * 0.50f), dp(430)));
        if (plan.marksOnly()) normalMax = Math.min(normalMax, dp(132));
        collapsed = false;
        buildContent(false);
        card.setMaxHeight(Math.min(normalMax, available));
        int specW = View.MeasureSpec.makeMeasureSpec(horizontal, View.MeasureSpec.EXACTLY);
        card.measure(specW, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int height = card.getMeasuredHeight();
        List<Rect> targets = placementTargets();
        // Prefer a slot clear of all compared source rows, even those without a winner mark.
        List<Rect> preferred = new ArrayList<>(targets);
        if (plan.compare() != null) for (VisualPlan.RowValue row : plan.compare().rows) {
            ScreenBinding.Anchor a = binding.anchor(row.id);
            if (a == null) continue;
            Rect bounds = new Rect(a.x1, a.y1, a.x2, a.y2);
            if (bounds.intersect(safeRect) && !preferred.contains(bounds)) preferred.add(bounds);
        }
        int y = placeY(horizontal, height, preferred, dp(104));
        if (y < 0 && preferred.size() != targets.size()) y = placeY(horizontal, height, targets, dp(104));
        if (y < 0 && allowCollapse && !plan.marksOnly()) {
            // Keep the full content scrollable inside the largest free slot before collapsing to a title.
            int gap = plan.arrow() != null ? dp(24) : dp(10);
            int topLimit = safeRect.top + dp(6);
            int bottomLimit = safeRect.bottom - dp(104) - dp(6);
            int minTop = Integer.MAX_VALUE, maxBottom = Integer.MIN_VALUE;
            for (Rect target : targets) {
                minTop = Math.min(minTop, target.top);
                maxBottom = Math.max(maxBottom, target.bottom);
            }
            int fit = 0;
            if (!targets.isEmpty()) {
                fit = Math.max(minTop - gap - topLimit, bottomLimit - maxBottom - gap);
            }
            if (fit >= dp(150)) {
                collapsed = false;
                buildContent(false);
                card.setMaxHeight(Math.min(fit, available));
                card.measure(specW, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                int fitHeight = card.getMeasuredHeight();
                y = placeY(horizontal, fitHeight, targets, dp(104));
                if (y >= 0) height = fitHeight;
            }
            if (y < 0) {
                collapsed = true;
                buildContent(true);
                card.setMaxHeight(Math.min(dp(128), available));
                card.measure(specW, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                height = card.getMeasuredHeight();
                y = placeY(horizontal, height, targets, dp(104));
                if (y < 0) y = placeY(horizontal, height, targets, dp(10));
                if (y < 0) y = Math.max(safeRect.top + dp(4), safeRect.bottom - dp(100) - height);
            }
        } else if (y < 0) {
            y = placeY(horizontal, height, targets, dp(10));
            if (y < 0) y = Math.max(safeRect.top + dp(4), safeRect.bottom - dp(96) - height);
        }
        cardRect.set((fullW - horizontal) / 2, y, (fullW - horizontal) / 2 + horizontal, y + height);
        return true;
    }

    // ------------------------------------------------------------------ windows

    private void addMarksWindow() {
        marks.configure(plan, binding, cardRect, safeRect, fullW, fullH);
        try {
            wm.addView(marks, marksParams);
            marksAttached = true;
        } catch (RuntimeException first) {
            LayoutParams simpler = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT,
                LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                LayoutParams.FLAG_NOT_FOCUSABLE | LayoutParams.FLAG_NOT_TOUCHABLE | LayoutParams.FLAG_NOT_TOUCH_MODAL,
                android.graphics.PixelFormat.TRANSLUCENT);
            simpler.gravity = Gravity.TOP | Gravity.LEFT;
            wm.addView(marks, simpler);
            marksAttached = true;
        }
    }

    private void addCardWindow() {
        cardParams.x = cardRect.left;
        cardParams.y = cardRect.top;
        cardParams.width = cardRect.width();
        wm.addView(card, cardParams);
        cardAttached = true;
    }

    private void addPins() {
        if (plan.question() == null || binding == null) return;
        int size = dp(48), dot = dp(32);
        List<Rect> blockers = new ArrayList<>();
        if (cardRect.width() > 0) blockers.add(new Rect(cardRect));
        VisualPlan.Question question = plan.question();
        for (int i = 0; i < question.choices.size(); i++) {
            VisualPlan.Choice choice = question.choices.get(i);
            ScreenBinding.Anchor anchor = binding.anchor(choice.id);
            if (anchor == null) continue;
            Rect row = new Rect(anchor.x1, anchor.y1, anchor.x2, anchor.y2);
            int minX = safeRect.left + dp(2), maxX = safeRect.right - size - dp(2);
            int y = Math.max(safeRect.top + dp(2), Math.min(safeRect.bottom - size - dp(2), (row.top + row.bottom - size) / 2));
            // Prefer the row's trailing edge (clear of its text), then its leading edge or outside.
            int[] xs = {row.right - size - dp(2), row.left + dp(2), row.right + dp(2), row.left - size - dp(2)};
            Rect chosen = null;
            for (int rawX : xs) {
                int x = Math.max(minX, Math.min(maxX, rawX));
                Rect candidate = new Rect(x, y, x + size, y + size);
                if (hitsAny(candidate, blockers, dp(2))) continue;
                if (hitsAny(candidate, placedPinRects, dp(2))) continue;
                chosen = candidate;
                break;
            }
            if (chosen == null) continue; // card rows remain tappable; never overlap or clip a pin
            placedPinRects.add(chosen);
            final int index = i;
            FrameLayout pin = new FrameLayout(service);
            FrameLayout badgeWrap = new FrameLayout(service);
            TextView badge = MarkedChoices.badge(style, i);
            badgeWrap.addView(badge, new FrameLayout.LayoutParams(dot, dot, Gravity.CENTER));
            pin.addView(badgeWrap, new FrameLayout.LayoutParams(size, size));
            pin.setContentDescription("Option " + (i + 1) + ", " + choice.label);
            pin.setOnClickListener(v -> { if (listener != null) listener.onChoice(index, choice.id); });
            LayoutParams params = new LayoutParams(size, size, LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                LayoutParams.FLAG_NOT_FOCUSABLE | LayoutParams.FLAG_NOT_TOUCH_MODAL | LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                android.graphics.PixelFormat.TRANSLUCENT);
            params.gravity = Gravity.TOP | Gravity.LEFT;
            params.x = chosen.left;
            params.y = chosen.top;
            try {
                wm.addView(pin, params);
                pins.add(pin);
                pinParams.add(params);
                if (animationsEnabled()) {
                    badge.setScaleX(.78f); badge.setScaleY(.78f); badge.setAlpha(.2f);
                    badge.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(i * 30L).setDuration(150).start();
                }
            } catch (RuntimeException unavailable) { /* pins are optional; the card still lists choices */ }
        }
    }

    private void rebuildPins() {
        for (View pin : pins) {
            try { if (pin.isAttachedToWindow()) wm.removeViewImmediate(pin); } catch (RuntimeException ignored) {}
        }
        pins.clear(); pinParams.clear(); placedPinRects.clear();
        addPins();
    }

    // ------------------------------------------------------------------ card content

    private String appLabel(String window) {
        String pkg = ScreenCapture.packageOf(window);
        try {
            android.content.pm.PackageManager pm = service.getPackageManager();
            CharSequence label = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
            String text = label == null ? pkg : label.toString().trim();
            if (text.isEmpty()) text = pkg;
            return text.length() > 24 ? text.substring(0, 23) + "…" : text;
        } catch (Exception unavailable) { return pkg; }
    }

    private static TextView text(Context c, LiveStyle s, String value, int size, int color, boolean strong) {
        TextView view = s.label(value, size, color);
        if (strong) view.setTypeface(s.font(true));
        view.setIncludeFontPadding(false);
        return view;
    }

    private TextView eyebrow() {
        String source = binding == null ? "" : appLabel(binding.window);
        TextView view = style.label(source.isEmpty() ? "Pocket Live" : source, 14, MUTED);
        view.setTypeface(style.font(true));
        view.setLetterSpacing(-0.008f);
        view.setSingleLine(true);
        view.setEllipsize(android.text.TextUtils.TruncateAt.END);
        view.setIncludeFontPadding(false);
        return view;
    }

    private void buildContent(boolean compact) {
        card.scrollTo(0, 0);
        if (content != null) card.removeView(content);
        content = new LinearLayout(service);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(compact ? 14 : 16), dp(compact ? 8 : 11), dp(compact ? 10 : 14), dp(compact ? 8 : 15));

        LinearLayout header = new LinearLayout(service);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView glyph = new ImageView(service);
        glyph.setImageResource(R.drawable.ic_live);
        glyph.setColorFilter(plan.compare()!=null || plan.timeline()!=null?LiveStyle.LILAC:MINT);
        header.addView(glyph, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView source = eyebrow();
        LinearLayout.LayoutParams sourceLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sourceLp.leftMargin = dp(8);
        header.addView(source, sourceLp);
        if (listener != null) {
            ImageButton voice = style.icon(R.drawable.ic_mic, "Ask by voice", false);
            voice.setColorFilter(MINT);
            voice.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40a5efdd),
                style.surface(0x163cdbc1, 24), null));
            voice.setOnClickListener(v -> { if (listener != null) listener.onVoiceRequested(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(48), dp(48));
            lp.leftMargin = dp(4);
            header.addView(voice, lp);
        }
        ImageButton close = style.icon(R.drawable.ic_stop_live, "Dismiss visual", false);
        close.setColorFilter(MUTED);
        close.setBackground(new RippleDrawable(ColorStateList.valueOf(0x32ffffff),
            style.surface(0x01000000, 24), null));
        close.setOnClickListener(v -> { if (listener != null) listener.onDismissRequested(); });
        header.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
        content.addView(header);

        if (plan.marksOnly()) {
            buildMarksOnlyContent(compact);
        } else if (compact) {
            // Collapsed fallback when a large card would cover a marked row: one compact title line.
            TextView title = text(service, style, derivedTitle(), 16, TEXT, true);
            title.setSingleLine(true);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            title.setPadding(0, dp(3), 0, dp(1));
            content.addView(title);
        } else {
            VisualPlan.Card cardPart = plan.card();
            String titleText = cardPart != null ? cardPart.title : derivedTitle();
            String bodyText = cardPart != null ? cardPart.body : derivedBody();
            TextView title = text(service, style, titleText, 24, TEXT, true);
            title.setLetterSpacing(-0.022f);
            title.setLineSpacing(dp(1), 1.02f);
            title.setPadding(0, dp(5), 0, dp(4));
            if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
            // The card already announces its summary once on presentation.
            content.addView(title);
            if (!bodyText.isEmpty()) {
                TextView body = style.label(bodyText, 16, MUTED);
                body.setLineSpacing(dp(2), 1.08f);
                body.setPadding(0, 0, 0, dp(2));
                content.addView(body);
            }
            LinearLayout extra = new LinearLayout(service);
            extra.setOrientation(LinearLayout.VERTICAL);
            content.addView(extra, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            for (VisualPlan.Part part : plan.parts) {
                if (part instanceof VisualPlan.Card) continue;
                if (part instanceof VisualPlan.Compare) addCompare(extra, (VisualPlan.Compare) part);
                else if (part instanceof VisualPlan.Chart) addChart(extra, (VisualPlan.Chart) part);
                else if (part instanceof VisualPlan.Timeline) addTimeline(extra, (VisualPlan.Timeline) part);
                else if (part instanceof VisualPlan.Question) addQuestion(extra, (VisualPlan.Question) part, bodyText.isEmpty());
                else if (part instanceof VisualPlan.Extension) addExtension(extra, (VisualPlan.Extension) part);
            }
        }
        card.addView(content, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private String derivedTitle() {
        if (plan.compare() != null) {
            String basis = plan.compare().basis;
            if (VisualPlan.DURATION.equals(basis)) return "Duration comparison";
            if (VisualPlan.TIME.equals(basis)) return "Time comparison";
            return VisualPlan.PER_LITRE.equals(basis) ? "Price per litre" : "Total price";
        }
        if (plan.timeline() != null) return "Ranked by " + VisualPlan.metricLabel(plan.timeline().metric);
        if (plan.question() != null) return "Which one?";
        if (plan.chart() != null) {
            if (VisualPlan.DURATION.equals(plan.chart().metric)) return "Durations";
            return VisualPlan.PER_LITRE.equals(plan.chart().metric) ? "Per litre" : "Totals";
        }
        if (plan.arrow() != null) return plan.arrow().label;
        if (plan.highlight() != null) return "Highlighted";
        if (plan.card() != null) return plan.card().title;
        return "Pocket Live";
    }

    private String derivedBody() {
        if (plan.question() != null) return "Say the number next to your choice.";
        if (plan.compare() != null) {
            VisualPlan.Compare compare = plan.compare();
            if (compare.tie) return "The marked options are tied.";
            if (compare.duration()) return (compare.direction.equals("shortest") ? "Shortest" : "Longest") + " option is marked. Durations computed on this device.";
            if (compare.time()) return (compare.direction.equals("latest") ? "Latest" : "Earliest") + " option is marked. Times compared on this device.";
            return VisualPlan.PER_LITRE.equals(compare.basis) ? "Compared for one litre each." : "Compared by full price.";
        }
        if (plan.timeline() != null) return "Order computed on this device from visible evidence.";
        if (plan.chart() != null) {
            if (VisualPlan.DURATION.equals(plan.chart().metric)) return "Bars share a zero baseline. Durations computed on this device.";
            return "Bars share a zero baseline. Amounts computed on this device.";
        }
        if (plan.arrow() != null) return plan.arrow().targetLabel;
        if (plan.highlight() != null) return android.text.TextUtils.join(" · ", plan.highlight().labels);
        return "";
    }

    private void buildMarksOnlyContent(boolean compact) {
        // A compact close affordance: title + one line, never a large empty card.
        TextView title = text(service, style, derivedTitle(), compact ? 16 : 18, TEXT, true);
        title.setSingleLine(true);
        title.setLetterSpacing(-0.01f);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setPadding(0, dp(3), 0, dp(1));
        content.addView(title);
        String detail = derivedBody();
        if (!detail.isEmpty()) {
            TextView sub = style.label(detail, 12, MUTED);
            sub.setMaxLines(2);
            sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            content.addView(sub);
        }
    }

    // Preserve names and numbers independently when zoom or long currency values crowd a row.
    private void addValues(LinearLayout row, LinearLayout labels, LinearLayout values) {
        int rowWidth = Math.min(dp(440), safeRect.width() - dp(20)) - content.getPaddingLeft()
            - content.getPaddingRight() - row.getPaddingLeft() - row.getPaddingRight();
        values.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int rankWidth = row.getChildCount() > 1 ? dp(32) : 0;
        if (values.getMeasuredWidth() + rankWidth + sp(82) > rowWidth) {
            LinearLayout block = new LinearLayout(service);
            block.setOrientation(LinearLayout.VERTICAL);
            row.removeView(labels);
            block.addView(labels, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            values.setGravity(Gravity.START);
            values.setPadding(labels.getPaddingLeft(), dp(5), 0, 0);
            TextView number = (TextView) values.getChildAt(0);
            number.setSingleLine(false);
            number.setGravity(Gravity.START);
            block.addView(values, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.addView(block, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        } else {
            row.addView(values, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    private void addCompare(LinearLayout parent, VisualPlan.Compare compare) {
        boolean perLitre = VisualPlan.PER_LITRE.equals(compare.basis);
        boolean duration = compare.duration();
        boolean time = compare.time();
        boolean temporal = duration || time;
        String unit = perLitre ? " per litre" : "";
        String currency = compare.rows.isEmpty() ? "USD" : compare.rows.get(0).currency;
        VisualPlan.RowValue winner = compare.winnerId == null ? null : compare.row(compare.winnerId);
        VisualPlan.RowValue highest = compare.highestId == null ? null : compare.row(compare.highestId);
        String badgeText = compare.tie ? "TIE" : compare.direction.toUpperCase(Locale.ROOT);
        String roleText = compare.tie ? "tie" : compare.direction;
        LinearLayout box = new LinearLayout(service);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(12), 0, 0);
        for (VisualPlan.RowValue row : compare.rows) {
            boolean best = compare.lowestIds.contains(row.id);
            LinearLayout item = new LinearLayout(service);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(12), dp(8), dp(12), dp(8));
            item.setMinimumHeight(dp(54));
            if (best) {
                GradientDrawable bg = style.surface(compare.tie ? TIE_BG : WIN_BG, 15);
                bg.setStroke(dp(1), compare.tie ? TIE_STROKE : WIN_STROKE);
                item.setBackground(bg);
            }
            LinearLayout labels = new LinearLayout(service);
            labels.setOrientation(LinearLayout.VERTICAL);
            TextView name = text(service, style, row.displayName(), 15, TEXT, true);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            labels.addView(name);
            if (!row.evidence.equals(row.displayName())) {
                TextView evidence = style.label(row.evidence, 12, MUTED);
                evidence.setSingleLine(true);
                evidence.setEllipsize(android.text.TextUtils.TruncateAt.END);
                evidence.setPadding(0, dp(2), 0, 0);
                labels.addView(evidence);
            }
            item.addView(labels, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout values = new LinearLayout(service);
            values.setOrientation(LinearLayout.VERTICAL);
            values.setGravity(Gravity.END);
            values.setPadding(dp(8), 0, 0, 0);
            TextView amount = text(service, style, row.shownText, 19, best ? (compare.tie ? WARM : LiveStyle.LILAC) : TEXT, true);
            amount.setFontFeatureSettings("tnum");
            amount.setSingleLine(true);
            amount.setGravity(Gravity.END);
            values.addView(amount, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (best) {
                TextView badge = style.label(badgeText, 9, INK);
                badge.setTypeface(style.font(true));
                badge.setLetterSpacing(0.08f);
                badge.setGravity(Gravity.CENTER);
                badge.setPadding(dp(7), dp(2), dp(7), dp(2));
                badge.setBackground(style.surface(compare.tie ? TIE_STROKE : MINT, 20));
                LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                badgeLp.topMargin = dp(3);
                badgeLp.gravity = Gravity.END;
                values.addView(badge, badgeLp);
            }
            addValues(item, labels, values);
            item.setContentDescription(row.displayName() + ", " + row.shownText
                + (best ? ", " + roleText : "") + ", evidence " + row.evidence);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(7);
            box.addView(item, lp);
        }
        String noteText;
        int noteColor = compare.tie ? WARM : LiveStyle.LILAC;
        if (compare.tie) {
            VisualPlan.RowValue best = compare.row(compare.lowestIds.get(0));
            String tieAmount = best.shownText;
            if (!temporal) tieAmount = VisualPlan.money(best.shown, currency) + unit;
            noteText = "Tie at " + tieAmount + " — no single winner.";
        } else if (winner == null) {
            noteText = "Values computed on this device.";
        } else if (duration) {
            noteText = winner.displayName() + " is " + compare.savingText + (compare.direction.equals("shortest") ? " shorter" : " longer")
                + (highest != null && !highest.id.equals(winner.id) ? " than " + highest.displayName() : "") + ".";
        } else if (time) {
            noteText = winner.displayName() + " is " + compare.savingText + (compare.direction.equals("latest") ? " later" : " earlier")
                + (highest != null && !highest.id.equals(winner.id) ? " than " + highest.displayName() : "") + ".";
        } else {
            noteText = winner.displayName() + " saves " + compare.savingText + unit
                + (highest != null && !highest.id.equals(winner.id) ? " versus " + highest.displayName() : "") + ".";
        }
        // Lead with the result so it is visible before scrolling through evidence.
        TextView note = text(service, style, noteText, 15, noteColor, true);
        note.setPadding(0, 0, 0, dp(9));
        note.setLineSpacing(dp(1), 1.06f);
        box.addView(note, 0);
        parent.addView(box, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void addTimeline(LinearLayout parent, VisualPlan.Timeline timeline) {
        LinearLayout box = new LinearLayout(service);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(12), 0, 0);
        boolean duration = VisualPlan.DURATION.equals(timeline.metric);
        String role = duration ? "longest first" : VisualPlan.TIME.equals(timeline.metric) ? "earliest first" : "lowest first";
        for (VisualPlan.TimelineEntry entry : timeline.entries) {
            LinearLayout item = new LinearLayout(service);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(10), dp(9), dp(12), dp(9));
            item.setMinimumHeight(dp(54));
            if (entry.rank == 1) item.setBackground(style.surface(entry.tied ? TIE_BG : WIN_BG, 15));
            TextView rank = style.label(entry.tied ? entry.rank + "=" : String.valueOf(entry.rank), 14, LiveStyle.LILAC);
            rank.setTypeface(style.font(true));
            rank.setGravity(Gravity.CENTER);
            rank.setBackground(style.surface(entry.tied ? TIE_BG : ROW_BG, 18));
            item.addView(rank, new LinearLayout.LayoutParams(dp(32), dp(32)));
            LinearLayout labels = new LinearLayout(service);
            labels.setOrientation(LinearLayout.VERTICAL);
            labels.setPadding(dp(8), 0, 0, 0);
            TextView name = text(service, style, entry.name, 15, TEXT, true);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            labels.addView(name);
            if (!entry.evidence.equals(entry.name)) {
                TextView evidence = style.label(entry.evidence, 12, MUTED);
                evidence.setSingleLine(true);
                evidence.setEllipsize(android.text.TextUtils.TruncateAt.END);
                evidence.setPadding(0, dp(2), 0, 0);
                labels.addView(evidence);
            }
            item.addView(labels, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout values = new LinearLayout(service);
            values.setOrientation(LinearLayout.VERTICAL);
            values.setGravity(Gravity.END);
            TextView value = text(service, style, entry.valueText, 17, LiveStyle.LILAC, true);
            value.setSingleLine(true);
            value.setFontFeatureSettings("tnum");
            value.setGravity(Gravity.END);
            values.addView(value);
            if (entry.tied) {
                TextView badge = style.label("TIE", 9, INK);
                badge.setTypeface(style.font(true));
                badge.setLetterSpacing(0.08f);
                badge.setGravity(Gravity.CENTER);
                badge.setPadding(dp(7), dp(2), dp(7), dp(2));
                badge.setBackground(style.surface(TIE_STROKE, 20));
                LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                badgeLp.topMargin = dp(3);
                badgeLp.gravity = Gravity.END;
                values.addView(badge, badgeLp);
            }
            addValues(item, labels, values);
            item.setContentDescription("Rank " + entry.rank + (entry.tied ? " tie" : "") + ", " + entry.name
                + ", " + entry.valueText + ", evidence " + entry.evidence);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(7);
            box.addView(item, lp);
        }
        TextView note = style.label("Ranked on this device · " + role, 12, MUTED);
        note.setPadding(dp(2), 0, 0, 0);
        box.addView(note);
        parent.addView(box, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void addChart(LinearLayout parent, VisualPlan.Chart chart) {
        LinearLayout box = new LinearLayout(service);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(13), 0, 0);
        for (VisualPlan.BarValue bar : chart.bars) {
            LinearLayout row = new LinearLayout(service);
            row.setOrientation(LinearLayout.VERTICAL);
            LinearLayout heading = new LinearLayout(service);
            heading.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = text(service, style, bar.name, 14, TEXT, true);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            heading.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView value = text(service, style, bar.text, 14, MINT, true);
            value.setSingleLine(true);
            heading.addView(value);
            row.addView(heading);
            BarTrack track = new BarTrack(service, style, (float) bar.fraction, bar.fraction >= 1d - 1e-9 ? MINT : MINT_DIM,
                bar.name + " " + bar.text + " bar");
            LinearLayout.LayoutParams trackLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(16));
            trackLp.topMargin = dp(6);
            row.addView(track, trackLp);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(10);
            box.addView(row, lp);
        }
        TextView note = style.label(VisualPlan.DURATION.equals(chart.metric)
            ? "Zero-based bars · local durations" : "Zero-based bars · local amounts", 12, MUTED);
        note.setPadding(dp(2), 0, 0, 0);
        box.addView(note);
        parent.addView(box, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void addQuestion(LinearLayout parent, VisualPlan.Question question, boolean padTop) {
        List<VisualPlan.Choice> choices = question.choices;
        for (int i = 0; i < choices.size(); i++) {
            final int index = i;
            VisualPlan.Choice choice = choices.get(i);
            final String id = choice.id;
            String evidence = "";
            if (frame != null) {
                ScreenFrame.Item item = frame.find(choice.id);
                if (item != null) evidence = item.label;
            }
            LinearLayout item = new LinearLayout(service);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(10), dp(7), dp(12), dp(7));
            item.setMinimumHeight(dp(50));
            GradientDrawable bg = style.surface(ROW_BG, 17);
            bg.setStroke(dp(1), ROW_STROKE);
            item.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33a5efdd), bg, null));
            item.addView(MarkedChoices.badge(style, i), new LinearLayout.LayoutParams(dp(32), dp(32)));
            LinearLayout labels = new LinearLayout(service);
            labels.setOrientation(LinearLayout.VERTICAL);
            labels.setPadding(dp(11), 0, 0, 0);
            TextView label = text(service, style, choice.label, 17, TEXT, true);
            label.setMaxLines(3);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            labels.addView(label);
            if (!evidence.isEmpty() && !evidence.equalsIgnoreCase(choice.label)) {
                TextView sub = style.label(evidence, 14, MUTED);
                sub.setMaxLines(2);
                sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
                sub.setPadding(0, dp(2), 0, 0);
                labels.addView(sub);
            }
            item.addView(labels, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            item.setFocusable(true);
            item.setClickable(true);
            item.setContentDescription("Option " + (i + 1) + ", " + choice.label);
            item.setOnClickListener(v -> { if (listener != null) listener.onChoice(index, id); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(i == 0 ? (padTop ? 8 : 8) : 6);
            parent.addView(item, lp);
        }
    }

    private void addExtension(LinearLayout parent, VisualPlan.Extension part) {
        Renderer renderer;
        synchronized (VisualSurface.class) { renderer = RENDERERS.get(part.type); }
        if (renderer == null) return;
        View view = renderer.render(part, parent);
        if (view == null) return;
        if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        parent.addView(view, lp);
    }

    // ------------------------------------------------------------------ bounded scroll

    private static final class BoundedScrollView extends ScrollView {
        int maxHeight;
        BoundedScrollView(Context context) { super(context); }
        void setMaxHeight(int limit) { maxHeight = limit; requestLayout(); }
        @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            int cap = maxHeight > 0 ? maxHeight : getResources().getDisplayMetrics().heightPixels / 2;
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST));
        }
    }

    /** Zero-based horizontal bar; the accessible fill view exposes its measured width. */
    static final class BarTrack extends FrameLayout {
        final View fill;
        final float fraction;
        final int heightPx;
        BarTrack(Context context, LiveStyle style, float fraction, int color, String description) {
            super(context);
            this.fraction = Math.max(0f, Math.min(1f, fraction));
            this.heightPx = Math.max(1, Math.round(13 * context.getResources().getDisplayMetrics().density));
            setBackground(style.surface(0xff1a2426, 8));
            fill = new View(context);
            fill.setBackground(style.surface(color, 8));
            fill.setContentDescription(description);
            fill.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            addView(fill, new FrameLayout.LayoutParams(0, LayoutParams.MATCH_PARENT));
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            setMeasuredDimension(width, heightPx);
            fill.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(heightPx, MeasureSpec.EXACTLY));
        }
        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            int width = right - left;
            int fillWidth = fraction <= 0f ? 0 : Math.max(1, Math.min(width, Math.round(width * fraction)));
            fill.layout(0, 0, fillWidth, bottom - top);
        }
        float fillFraction() {
            return getWidth() <= 0 ? fraction : (float) fill.getWidth() / getWidth();
        }
    }

    // ------------------------------------------------------------------ pass-through annotations

    private static final class MarkLayer extends View {
        private final LiveStyle style;
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint labelFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint labelText = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final List<Rect> highlights = new ArrayList<>();
        private final Rect arrowTarget = new Rect();
        private final Rect arrowLabelRect = new Rect();
        private final Rect cardRect = new Rect();
        private final Path arrowPath = new Path();
        private String arrowLabel = "";
        private boolean hasArrow;
        private float[] arrowHead = new float[0];
        private int safeLeft, safeTop, safeRight, safeBottom;
        private float density;
        private final List<Rect> occupied = new ArrayList<>();

        MarkLayer(Context context) {
            super(context);
            style = (context instanceof HarnessService) ? new LiveStyle(context) : null;
            density = context.getResources().getDisplayMetrics().density;
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            setFocusable(false);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(Math.max(2f, 2.3f * density));
            stroke.setColor(0xff56d9c1);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(0x2447d8bf);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(Math.max(2f, 2.5f * density));
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
            line.setColor(0xff79e8d4);
            labelFill.setStyle(Paint.Style.FILL);
            labelFill.setColor(LiveStyle.AMBER);
            labelText.setColor(0xff15201e);
            labelText.setAntiAlias(true);
            labelText.setTypeface(Typeface.DEFAULT_BOLD);
            labelText.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12,
                context.getResources().getDisplayMetrics()));
            labelText.setTextAlign(Paint.Align.CENTER);
        }

        void reset() {
            highlights.clear();
            occupied.clear();
            arrowLabelRect.setEmpty();
            arrowTarget.setEmpty();
            arrowPath.reset();
            hasArrow = false;
            arrowLabel = "";
            arrowHead = new float[0];
            invalidate();
        }

        List<Rect> annotationRects() {
            List<Rect> out = new ArrayList<>();
            for (Rect r : highlights) out.add(new Rect(r));
            if (hasArrow) out.add(new Rect(arrowTarget));
            return out;
        }

        private static Rect clampTo(Rect r, Rect safe) {
            Rect out = new Rect(r);
            if (!out.intersect(safe)) out.setEmpty();
            return out;
        }

        void configure(VisualPlan plan, ScreenBinding binding, Rect card, Rect safe, int width, int height) {
            reset();
            density = getResources().getDisplayMetrics().density;
            for (ScreenBinding.Anchor a : binding.anchors) {
                Rect bounds = new Rect(a.x1, a.y1, a.x2, a.y2);
                if (bounds.intersect(safe) && bounds.height() < safe.height()/2) occupied.add(bounds);
            }
            this.cardRect.set(card);
            safeLeft = safe.left; safeTop = safe.top; safeRight = safe.right; safeBottom = safe.bottom;
            if (plan.highlight() != null) {
                for (String id : plan.highlight().ids) {
                    ScreenBinding.Anchor anchor = binding.anchor(id);
                    if (anchor == null) continue;
                    Rect r = clampTo(new Rect(anchor.x1, anchor.y1, anchor.x2, anchor.y2), safe);
                    if (!r.isEmpty()) highlights.add(r);
                }
            }
            VisualPlan.Arrow arrow = plan.arrow();
            if (arrow != null) {
                ScreenBinding.Anchor anchor = binding.anchor(arrow.id);
                if (anchor != null) {
                    Rect target = clampTo(new Rect(anchor.x1, anchor.y1, anchor.x2, anchor.y2), safe);
                    if (!target.isEmpty()) {
                        hasArrow = true;
                        arrowTarget.set(target);
                        arrowLabel = arrow.label;
                        computeArrow(target);
                    }
                }
            }
            invalidate();
        }

        private int dp(float value) { return Math.round(value * density); }

        private void computeArrow(Rect target) {
            arrowPath.reset();
            float tcX = target.exactCenterX(), tcY = target.exactCenterY();
            if (cardRect.isEmpty() || Rect.intersects(cardRect, target)) {
                // Card overlaps target (should be prevented): draw a short lead-in from above the target.
                arrowPath.moveTo(tcX, Math.max(safeTop, target.top - dp(34)));
                arrowPath.lineTo(tcX, Math.max(safeTop, target.top - dp(8)));
                arrowHead = head(tcX, Math.max(safeTop, target.top - dp(8)), tcX, Math.max(safeTop, target.top - dp(34)));
                placeLabel(target);
                return;
            }
            float sx, sy;
            float ccX = cardRect.exactCenterX(), ccY = cardRect.exactCenterY();
            float ddx = tcX - ccX, ddy = tcY - ccY;
            if (Math.abs(ddx) * cardRect.height() > Math.abs(ddy) * cardRect.width()) {
                sx = ddx >= 0 ? cardRect.right : cardRect.left;
                sy = Math.max(cardRect.top + dp(18), Math.min(cardRect.bottom - dp(18), tcY));
            } else {
                sx = Math.max(cardRect.left + dp(18), Math.min(cardRect.right - dp(18), tcX));
                sy = ddy >= 0 ? cardRect.bottom : cardRect.top;
            }
            double vx = tcX - sx, vy = tcY - sy;
            double length = Math.sqrt(vx * vx + vy * vy);
            if (length < 1d) { placeLabel(target); return; }
            double ux = vx / length, uy = vy / length;
            double rx = Math.max(1d, target.width() / 2d), ry = Math.max(1d, target.height() / 2d);
            // Intersect the target rectangle, not an ellipse inside it.
            double exit = Math.min(rx / Math.abs(ux), ry / Math.abs(uy));
            float tipX = (float) (tcX - ux * (exit + dp(7)));
            float tipY = (float) (tcY - uy * (exit + dp(7)));
            // A gentle arc keeps the line clear of the card and easy to follow.
            float midX = (float) ((sx + tipX) / 2f - uy * dp(10) * (ddx >= 0 ? 1f : -1f));
            float midY = (float) ((sy + tipY) / 2f + ux * dp(10) * (ddx >= 0 ? 1f : -1f));
            arrowPath.moveTo(sx, sy);
            arrowPath.quadTo(midX, midY, tipX, tipY);
            arrowHead = head(tipX, tipY, midX, midY);
            placeLabel(target);
        }

        private float[] head(float tipX, float tipY, float fromX, float fromY) {
            double dx = fromX - tipX, dy = fromY - tipY;
            double len = Math.sqrt(dx * dx + dy * dy);
            if (len < 0.01) return new float[]{tipX, tipY, tipX, tipY, tipX, tipY};
            double ux = dx / len, uy = dy / len;
            float size = dp(11);
            double spread = Math.toRadians(27);
            float ax1 = (float) (tipX + size * (ux * Math.cos(spread) - uy * Math.sin(spread)));
            float ay1 = (float) (tipY + size * (uy * Math.cos(spread) + ux * Math.sin(spread)));
            float ax2 = (float) (tipX + size * (ux * Math.cos(spread) + uy * Math.sin(spread)));
            float ay2 = (float) (tipY + size * (uy * Math.cos(spread) - ux * Math.sin(spread)));
            return new float[]{ax1, ay1, tipX, tipY, ax2, ay2};
        }

        private void placeLabel(Rect target) {
            float textWidth = labelText.measureText(arrowLabel);
            int w = (int) Math.ceil(textWidth) + dp(18);
            if (w > safeRight - safeLeft - dp(8)) return;
            int h = Math.max(dp(26), (int) Math.ceil(labelText.descent() - labelText.ascent()) + dp(8));
            int cx = target.centerX() - w / 2;
            int cyAbove = target.top - dp(3) - h;
            int cyBelow = target.bottom + dp(6);
            Rect safe = new Rect(safeLeft, safeTop, safeRight, safeBottom);
            Rect[] candidates = new Rect[]{
                new Rect(cx, cyAbove, cx + w, cyAbove + h),
                new Rect(cx, cyBelow, cx + w, cyBelow + h),
                new Rect(target.left - dp(8) - w, target.centerY() - h / 2, target.left - dp(8), target.centerY() + h / 2),
                new Rect(target.right + dp(8), target.centerY() - h / 2, target.right + dp(8) + w, target.centerY() + h / 2)
            };
            Rect best = null;
            Rect inflatedTarget = new Rect(target.left - dp(3), target.top - dp(3), target.right + dp(3), target.bottom + dp(3));
            for (Rect candidate : candidates) {
                int shiftX = candidate.left < safe.left + dp(4) ? safe.left + dp(4) - candidate.left
                    : candidate.right > safe.right - dp(4) ? safe.right - dp(4) - candidate.right : 0;
                int shiftY = candidate.top < safe.top + dp(4) ? safe.top + dp(4) - candidate.top
                    : candidate.bottom > safe.bottom - dp(4) ? safe.bottom - dp(4) - candidate.bottom : 0;
                candidate.offset(shiftX, shiftY);
                if (!safe.contains(candidate) || Rect.intersects(candidate, inflatedTarget)
                        || Rect.intersects(candidate, cardRect) || hitsAny(candidate, occupied, dp(2))) continue;
                best = candidate;
                break;
            }
            // Never put a winning label on another product when rows are adjacent.
            if (best == null) return;
            arrowLabelRect.set(best);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            // Screen coordinates are absolute; a full-screen overlay window can start below the status bar.
            int[] origin = new int[2];
            getLocationOnScreen(origin);
            canvas.save();
            canvas.translate(-origin[0], -origin[1]);
            for (Rect r : highlights) {
                float radius = Math.min(r.height() / 2f, dp(14));
                canvas.drawRoundRect(r.left, r.top, r.right, r.bottom, radius, radius, fill);
                canvas.drawRoundRect(r.left, r.top, r.right, r.bottom, radius, radius, stroke);
            }
            if (hasArrow) {
                canvas.drawPath(arrowPath, line);
                if (arrowHead.length == 6) {
                    canvas.drawLine(arrowHead[0], arrowHead[1], arrowHead[2], arrowHead[3], line);
                    canvas.drawLine(arrowHead[2], arrowHead[3], arrowHead[4], arrowHead[5], line);
                }
                if (!arrowLabelRect.isEmpty() && !arrowLabel.isEmpty()) {
                    float radius = arrowLabelRect.height() / 2f;
                    canvas.drawRoundRect(arrowLabelRect.left, arrowLabelRect.top, arrowLabelRect.right,
                        arrowLabelRect.bottom, radius, radius, labelFill);
                    float baseline = arrowLabelRect.exactCenterY() - (labelText.descent() + labelText.ascent()) / 2f;
                    canvas.drawText(arrowLabel, arrowLabelRect.exactCenterX(), baseline, labelText);
                }
            }
            canvas.restore();
        }

        @Override public boolean onTouchEvent(MotionEvent event) { return false; }
    }
}
