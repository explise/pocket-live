package com.pocketharness.live;

import android.app.KeyguardManager;
import android.graphics.Rect;
import android.util.DisplayMetrics;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Bounded Android snapshot adapter. Reads visible labels from the current app,
 * drops hidden fields, edits, passwords, keyboards, notifications, system UI,
 * offscreen text and sensitive identifiers, rejects protected screens and keeps
 * row grouping even when price and volume are separate views.
 *
 * The redacted {@link ScreenFrame} goes to the model; {@link ScreenBinding}
 * anchors stay on device.
 */
final class ScreenCapture {
    enum Status { SAME, LAYOUT_CHANGED, CONTENT_CHANGED, STALE }

    static final class Capture {
        final ScreenFrame frame;
        final ScreenBinding binding;
        final String failure;
        Capture(ScreenFrame frame, ScreenBinding binding, String failure) {
            this.frame = frame; this.binding = binding; this.failure = failure;
        }
        boolean ok() { return frame != null && binding != null; }
    }

    static final class Recheck {
        final Status status;
        final ScreenFrame frame;
        final ScreenBinding binding;
        final String detail;
        Recheck(Status status, ScreenFrame frame, ScreenBinding binding, String detail) {
            this.status = status; this.frame = frame; this.binding = binding; this.detail = detail;
        }
    }

    private ScreenCapture() {}

    static String targetLabel(CharSequence value){return Collector.clean(value,160);}

    static String packageOf(String window) {
        if (window == null) return "";
        int at = window.indexOf(" / ");
        return at < 0 ? window : window.substring(0, at);
    }

    /**
     * Topmost application window below any Pocket Live overlay/IME in
     * "package / windowId" form, or "" when unavailable. Using the window list
     * avoids treating our own focused dock/input window as the target app while
     * the user types. If the top application window is Pocket Live itself it is
     * returned (and then rejected as own_app).
     */
    static String activeWindow(HarnessService service) {
        if (service == null) return "";
        try {
            if (service.getSystemService(KeyguardManager.class).isKeyguardLocked()) return "";
            java.util.List<android.view.accessibility.AccessibilityWindowInfo> windows = service.getWindows();
            if (windows != null) {
                String best = "";
                int bestLayer = Integer.MIN_VALUE;
                for (android.view.accessibility.AccessibilityWindowInfo window : windows) {
                    if (window.getType() != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                    AccessibilityNodeInfo root = window.getRoot();
                    if (root == null) continue;
                    String found;
                    try {
                        if (root.getPackageName() == null) continue;
                        found = root.getPackageName() + " / " + root.getWindowId();
                    } finally { root.recycle(); }
                    if (window.isActive()) return found;
                    int layer = window.getLayer();
                    if (layer > bestLayer) { bestLayer = layer; best = found; }
                }
                if (!best.isEmpty()) return best;
            }
            AccessibilityNodeInfo root = service.getRootInActiveWindow();
            if (root == null) return "";
            try {
                if (root.getPackageName() == null) return "";
                return root.getPackageName() + " / " + root.getWindowId();
            } finally { root.recycle(); }
        } catch (RuntimeException unavailable) { return ""; }
    }

    /** A modal system permission/installer dialog anywhere on screen blocks capture. */
    private static boolean hasSystemPrompt(HarnessService service) {
        try {
            java.util.List<android.view.accessibility.AccessibilityWindowInfo> windows = service.getWindows();
            if (windows == null) return false;
            for (android.view.accessibility.AccessibilityWindowInfo window : windows) {
                AccessibilityNodeInfo root = window.getRoot();
                if (root == null) continue;
                String pkg;
                try { pkg = String.valueOf(root.getPackageName()); }
                finally { root.recycle(); }
                if (pkg.contains("permissioncontroller") || pkg.contains("packageinstaller")) return true;
            }
        } catch (RuntimeException ignored) {}
        return false;
    }

    /** Reason a window must never be read or overlaid, or null when safe. */
    static String unsafeWindow(HarnessService service, String window) {
        if (service == null || window == null || window.isEmpty()) return "no_window";
        try {
            if (service.getSystemService(KeyguardManager.class).isKeyguardLocked()) return "locked";
            if (hasSystemPrompt(service)) return "protected_prompt";
            String pkg = packageOf(window);
            if (pkg.equals(service.getPackageName())) return "own_app";
            if (LiveRules.systemPrompt(window) || pkg.contains("permissioncontroller") || pkg.contains("packageinstaller"))
                return "protected_prompt";
            if (pkg.equals("com.android.systemui")) return "system_ui";
            if (pkg.toLowerCase(Locale.ROOT).matches(".*(inputmethod|keyboard|gboard|swiftkey|honeyboard).*"))
                return "keyboard";
            if (window.trim().isEmpty()) return "no_window";
            return null;
        } catch (RuntimeException unavailable) { return "unavailable"; }
    }

    /**
     * Root node of the specific access window matching "package / windowId".
     * Uses the window list so our own focused overlay or the IME becoming the
     * active window never masquerades as a changed target app.
     */
    static AccessibilityNodeInfo rootFor(HarnessService service, String window) {
        try {
            java.util.List<android.view.accessibility.AccessibilityWindowInfo> windows = service.getWindows();
            if (windows != null) {
                for (android.view.accessibility.AccessibilityWindowInfo candidate : windows) {
                    AccessibilityNodeInfo root = candidate.getRoot();
                    if (root == null) continue;
                    CharSequence pkg = root.getPackageName();
                    if (pkg != null && window.equals(pkg + " / " + root.getWindowId())) return root;
                    root.recycle();
                }
            }
            AccessibilityNodeInfo fallback = service.getRootInActiveWindow();
            if (fallback == null) return null;
            CharSequence pkg = fallback.getPackageName();
            if (pkg != null && window.equals(pkg + " / " + fallback.getWindowId())) return fallback;
            fallback.recycle();
        } catch (RuntimeException unavailable) {}
        return null;
    }

    static Capture capture(HarnessService service, String window, String turnId, String provider,
                           long consentRevision, long now) {
        return capture(service,window,turnId,provider,consentRevision,now,false);
    }

    static Capture capture(HarnessService service, String window, String turnId, String provider,
                           long consentRevision, long now, boolean picturesOnly) {
        if (!"direct".equals(provider) && !"go".equals(provider)) return fail("provider");
        String blocked = unsafeWindow(service, window);
        if (blocked != null) return fail(blocked);
        String pkg = packageOf(window);
        AccessibilityNodeInfo root = null;
        try {
            root = rootFor(service, window);
            if (root == null) return fail("window_changed");
            DisplayMetrics metrics = service.getResources().getDisplayMetrics();
            Collector collector = new Collector(pkg, metrics.widthPixels, metrics.heightPixels);
            collector.picturesOnly = picturesOnly;
            collector.images = !picturesOnly && Hybrid.imagesAllowed(service)
                && !pkg.toLowerCase(Locale.ROOT).matches(".*(bank|wallet|password|authenticator|keychain|payment).*");
            collector.walk(root, 0, null, 0);
            if (collector.unsafe != null) return fail(collector.unsafe);
            if (collector.passwordSeen) return fail("password_field");
            if (collector.loginSeen && collector.editableCount > 0) return fail("login");
            return collector.finish(window, turnId, provider, consentRevision, now);
        } catch (RuntimeException stale) {
            return fail("unavailable");
        } finally {
            if (root != null) root.recycle();
        }
    }

    static Capture fail(String reason) { return new Capture(null, null, reason); }

    /**
     * Re-read the current screen and classify change. Content changes (including
     * in-place label edits and reordered rows) invalidate evidence; pure geometry
     * shifts produce a fresh binding for the same semantic frame.
     */
    static Recheck recheck(HarnessService service, ScreenFrame frame, ScreenBinding binding, long now) {
        if (frame == null || binding == null || !binding.matches(frame))
            return new Recheck(Status.STALE, null, null, "binding_mismatch");
        if (binding.expired(now)) return new Recheck(Status.STALE, null, null, "expired");
        String active = activeWindow(service);
        if (!frame.window.equals(active)) return new Recheck(Status.STALE, null, null, "window_changed");
        Capture fresh = capture(service, frame.window, frame.turnId, frame.provider, frame.consentRevision, now,
            !binding.anchors.isEmpty() && binding.anchors.get(0).itemRole.equals("photo"));
        if (!fresh.ok()) return new Recheck(Status.STALE, null, null, fresh.failure);
        if (!frame.sameSemantics(fresh.frame) || !frame.digest.equals(fresh.frame.digest))
            return new Recheck(Status.CONTENT_CHANGED, fresh.frame, fresh.binding, "content_changed");
        boolean sameGeometry = binding.anchors.size() == fresh.binding.anchors.size();
        for (int i = 0; sameGeometry && i < binding.anchors.size(); i++)
            sameGeometry = binding.anchors.get(i).sameGeometry(fresh.binding.anchors.get(i));
        return new Recheck(sameGeometry ? Status.SAME : Status.LAYOUT_CHANGED, fresh.frame, fresh.binding,
            sameGeometry ? "same" : "layout_changed");
    }

    // ------------------------------------------------------------------ collector

    private static final Pattern CREDENTIAL = Pattern.compile(
        "(?i)\\b(password|passcode|pass code|passphrase|otp|one[ -]?time (?:code|password)|verification code|"
            + "security code|2fa|two[ -]?factor|authenticator|backup codes?|recovery (?:phrase|code|key)|seed phrase|"
            + "private key|api key|access token|atm pin|card number|credit card|debit card|cvv|cvc|ssn|"
            + "social security|bank account|routing number|iban)\\b");
    private static final Pattern PAYMENT = Pattern.compile(
        "(?i)\\b(pay now|payment method|checkout|place order|complete purchase|billing address|card details|"
            + "expires? \\d{2}/\\d{2}|order total|confirm payment)\\b");
    private static final Pattern OTP_VALUE = Pattern.compile(
        "(?i)\\b(?:code|otp|pin)\\b[^0-9]{0,8}\\d{4,8}\\b|\\b\\d{4,8}\\b[^0-9]{0,8}\\b(?:code|otp)\\b");
    private static final Pattern LOGIN = Pattern.compile(
        "(?i)\\b(sign in|log in|login|create (?:an )?account|forgot password|welcome back|enter your password|"
            + "use your fingerprint|continue with (?:google|email|phone))\\b");
    private static final Pattern IDENTIFIER = Pattern.compile(
        "(?i)[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}|\\d(?:[ -]?\\d){9,}");

    private static final class ClickTarget {
        final int id;
        final String label, role;
        final Rect bounds;
        final String resource,state;
        ClickTarget(int id, String label, String role, Rect bounds, String resource, String state) {
            this.resource=resource;
            this.state=state;
            this.id = id; this.label = label; this.role = role; this.bounds = bounds;
        }
    }

    private static final class Frag {
        final String text, hint;
        final Rect bounds;
        final ClickTarget click;
        final int collection;
        Frag(String text, String hint, Rect bounds, ClickTarget click, int collection) {
            this.text = text; this.hint = hint; this.bounds = bounds; this.click = click; this.collection = collection;
        }
    }

    private static final class Group {
        final String label, role;
        final Rect rect;
        final boolean grouped;
        final ClickTarget click;
        Group(String label, String role, Rect rect, boolean grouped, ClickTarget click) {
            this.label = label; this.role = role; this.rect = rect; this.grouped = grouped; this.click = click;
        }
    }

    private static final class Collector {
        private final String pkg;
        private final int width, height;
        private final List<Frag> fragments = new ArrayList<>();
        int visited, editableCount;
        boolean passwordSeen, loginSeen, images, imageBlocked, scrollUp, scrollDown;
        boolean picturesOnly;
        final List<Group> pictures = new ArrayList<>();
        final List<Group> icons = new ArrayList<>();
        final Map<String,Integer> resourceCounts = new LinkedHashMap<>();
        Rect viewport;
        String unsafe;
        private int collections = 1, clicks = 1;

        Collector(String pkg, int width, int height) {
            this.pkg = pkg;
            this.width = width;
            this.height = height;
        }

        private static String clean(CharSequence raw, int max) {
            if (raw == null) return "";
            String value = raw.toString();
            StringBuilder out = new StringBuilder();
            boolean space = false;
            int count = 0;
            for (int i = 0; i < value.length() && count < max; i++) {
                char c = value.charAt(i);
                if (Character.isISOControl(c) || Character.getType(c) == Character.FORMAT
                    || Character.isWhitespace(c) || c == '\u00a0' || c == '\u202f') {
                    if (out.length() > 0) space = true;
                    continue;
                }
                if (space) { out.append(' '); space = false; count++; }
                out.append(c);
                count++;
            }
            return out.toString().trim();
        }

        private Rect clamp(Rect r) {
            return new Rect(Math.max(0, r.left), Math.max(0, r.top), Math.min(width, r.right), Math.min(height, r.bottom));
        }

        void walk(AccessibilityNodeInfo n, int depth, ClickTarget inherited, int collection) {
            if (n == null || unsafe != null || depth > 30 || ++visited > 500) { imageBlocked = true; return; }
            if (!pkg.equals(String.valueOf(n.getPackageName()))) { imageBlocked = true; return; }
            if (n.isPassword()) { passwordSeen = true; return; }
            if (n.isEditable()) {
                editableCount++;
                boolean empty = android.text.TextUtils.isEmpty(n.getText()) ||
                    (android.os.Build.VERSION.SDK_INT>=26 && n.isShowingHintText());
                if (!empty) imageBlocked = true;
                if (empty && n.isVisibleToUser() && n.isEnabled() && AccessibleScreen.searchEditor(n)) {
                    Rect box=new Rect();
                    n.getBoundsInScreen(box);
                    if(!box.isEmpty()) fragments.add(new Frag("Search","search",box,null,0));
                }
                return;
            }
            if (!n.isVisibleToUser()) return;

            Rect raw = new Rect();
            n.getBoundsInScreen(raw);
            boolean onScreen = !raw.isEmpty() && raw.right > 0 && raw.bottom > 0
                && raw.left < width && raw.top < height;
            Rect bounds = onScreen ? clamp(raw) : null;

            if (bounds!=null && n.isEnabled() && n.isScrollable()) {
                scrollUp |= n.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
                scrollDown |= n.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            }
            if (images && !imageBlocked) {
                if (depth == 0) viewport = bounds;
                String all = String.valueOf(n.getText()) + " " + n.getContentDescription();
                imageBlocked = all.length() > 4096 || IDENTIFIER.matcher(all).find()
                    || CREDENTIAL.matcher(all).find() || PAYMENT.matcher(all).find()
                    || OTP_VALUE.matcher(all).find() || LOGIN.matcher(all).find();
            }
            String own = clean(n.getText() != null && n.getText().length() > 0 ? n.getText() : n.getContentDescription(), 160);
            if (!own.isEmpty()) {
                if (CREDENTIAL.matcher(own).find()) { unsafe = "credentials"; return; }
                if (PAYMENT.matcher(own).find()) { unsafe = "payment"; return; }
                if (OTP_VALUE.matcher(own).find()) { unsafe = "otp"; return; }
                if (LOGIN.matcher(own).find()) loginSeen = true;
                if (IDENTIFIER.matcher(own).find()) own = "";
            }

            String resource=n.getViewIdResourceName();
            String nav=images?ScreenBinding.navigationLabel(pkg,resource):"";
            if(!nav.isEmpty())resourceCounts.put(resource,resourceCounts.containsKey(resource)?resourceCounts.get(resource)+1:1);
            String cls = String.valueOf(n.getClassName());
            String state=((n.isSelected()?"selected ":"")
                +(n.isCheckable()?(n.isChecked()?"checked ":"unchecked "):"")
                +(bounds!=null && !bounds.equals(raw)?"partial":"")).trim();
            ClickTarget click = inherited;
            if (n.isClickable() && n.isEnabled() && bounds != null) {
                click = new ClickTarget(clicks++, own, cls, new Rect(bounds),"",state);
                // Preserve individual web image buttons even inside a single collection row.
                if (picturesOnly && !n.isCheckable() && ImageRequest.picture(cls,own,bounds.width(),bounds.height(),width))
                    pictures.add(new Group(truncate(own,ScreenFrame.MAX_LABEL),"photo",bounds,false,click));
            }
            int col = collection;
            if (n.getCollectionItemInfo() != null) col = collections++;

            if (bounds != null && !own.isEmpty() && own.length() >= 1) {
                String hint;
                if (n.isCheckable() && cls.endsWith("Switch")) hint = "switch";
                else if (n.getViewIdResourceName() != null && n.getViewIdResourceName().contains("tab")) hint = "tab";
                else if (cls.endsWith("Layout") || cls.endsWith("ViewGroup")
                    || cls.endsWith("ListView") || cls.endsWith("RecyclerView")) hint = "row";
                else if (n.isClickable() || n.isSelected()) hint = "button";
                else hint = "text";
                fragments.add(new Frag(own, hint, bounds, click, col));
            }

            int count = n.getChildCount();
            if (images && count == 0 && bounds != null && own.isEmpty()
                    && (n.isClickable() || cls.contains("Image") || cls.contains("Icon"))
                    && bounds.width() < width * .8 && bounds.height() < height * .8)
            {
                boolean known=!nav.isEmpty() && n.isClickable() && n.isEnabled() && !n.isCheckable()
                    && android.text.TextUtils.isEmpty(n.getText()) && android.text.TextUtils.isEmpty(n.getContentDescription())
                    && (cls.equals("android.widget.ImageButton") || cls.equals("android.widget.ImageView"));
                if(known)icons.add(new Group(nav,"button",bounds,false,new ClickTarget(clicks++,nav,cls,bounds,resource,state)));
                else icons.add(new Group("Unlabeled icon","icon",bounds,false,null));
            }
            for (int i = 0; i < count && unsafe == null && visited <= 500; i++) {
                AccessibilityNodeInfo child = n.getChild(i);
                if (child == null) { imageBlocked = true; continue; }
                try { walk(child, depth + 1, click, col); }
                finally { child.recycle(); }
            }
        }

        private boolean rowAligned(Frag cluster, Frag next) {
            if ("search".equals(cluster.hint) || "search".equals(next.hint) || cluster.click != next.click) return false;
            int overlap = Math.min(cluster.bounds.bottom, next.bounds.bottom)
                - Math.max(cluster.bounds.top, next.bounds.top);
            int minHeight = Math.min(cluster.bounds.height(), next.bounds.height());
            if (minHeight <= 0 || overlap < Math.max(1, (int) (minHeight * 0.45f))) return false;
            int gap = cluster.bounds.right < next.bounds.left ? next.bounds.left - cluster.bounds.right
                : next.bounds.right < cluster.bounds.left ? cluster.bounds.left - next.bounds.right : 0;
            return gap <= width * 0.6f;
        }

        private Group combine(List<Frag> group, boolean collectionRow) {
            List<Frag> ordered = new ArrayList<>(group);
            ordered.sort((a, b) -> a.bounds.left != b.bounds.left ? Integer.compare(a.bounds.left, b.bounds.left)
                : Integer.compare(a.bounds.top, b.bounds.top));
            Set<String> seen = new LinkedHashSet<>();
            StringBuilder label = new StringBuilder();
            Rect union = new Rect();
            boolean first = true;
            ClickTarget click = null;
            for (Frag frag : ordered) {
                if (!seen.add(frag.text)) continue;
                if (!first) label.append(" · ");
                label.append(frag.text);
                first = false;
                if (union.isEmpty()) union.set(frag.bounds);
                else union.union(frag.bounds);
                if (click == null && frag.click != null) click = frag.click;
            }
            String text = truncate(label.toString(), ScreenFrame.MAX_LABEL);
            if (text.isEmpty() || union.isEmpty()) return null;
            boolean grouped = ordered.size() > 1 || collectionRow;
            String role = grouped ? "row" : ordered.get(0).hint;
            // Outline the whole row container when a clickable row wraps its labels.
            Rect outline = clamp(union);
            if (grouped && click != null && click.bounds.contains(outline)) outline = new Rect(click.bounds);
            return new Group(text, role, outline, grouped, click);
        }

        private static String truncate(String value, int max) {
            if (value.codePointCount(0, value.length()) <= max) return value;
            return value.substring(0, value.offsetByCodePoints(0, max)).trim();
        }

        Capture finish(String window, String turnId, String provider, long consentRevision, long now) {
            // Group collection rows by container identity, then align remaining fragments into visual rows.
            Map<Integer, List<Frag>> collected = new LinkedHashMap<>();
            List<Frag> loose = new ArrayList<>();
            for (Frag frag : fragments) {
                if (frag.collection > 0) {
                    List<Frag> list = collected.get(frag.collection);
                    if (list == null) { list = new ArrayList<>(); collected.put(frag.collection, list); }
                    list.add(frag);
                } else loose.add(frag);
            }
            List<Group> groups = new ArrayList<>();
            for (List<Frag> row : collected.values()) {
                Group g = combine(row, true);
                if (g != null) groups.add(g);
            }
            List<List<Frag>> clusters = new ArrayList<>();
            for (Frag frag : loose) {
                List<Frag> found = null;
                for (List<Frag> cluster : clusters) if (rowAligned(cluster.get(0), frag)) { found = cluster; break; }
                if (found == null) { found = new ArrayList<>(); clusters.add(found); }
                found.add(frag);
            }
            for (List<Frag> cluster : clusters) {
                Group g = combine(cluster, false);
                if (g != null) groups.add(g);
            }
            boolean imageSafe = images && !imageBlocked && !loginSeen && !passwordSeen;
            if (imageSafe) {
                for(Group icon:icons){
                    if(icon.click!=null && resourceCounts.get(icon.click.resource)!=1)
                        groups.add(new Group("Unlabeled icon","icon",icon.rect,false,null));
                    else groups.add(icon);
                }
                // A canvas may have no accessible children. These regions are for drawing only.
                if (groups.isEmpty() && viewport != null && viewport.width() >= 120 && viewport.height() >= 160) {
                    for (int y = 0; y < 4; y++) for (int x = 0; x < 3; x++) {
                        Rect box = new Rect(viewport.left + viewport.width()*x/3, viewport.top + viewport.height()*y/4,
                            viewport.left + viewport.width()*(x+1)/3, viewport.top + viewport.height()*(y+1)/4);
                        groups.add(new Group("Image region " + (groups.size()+1), "region", box, false, null));
                    }
                }
            }
            if (picturesOnly) groups = pictures;
            groups.sort((a, b) -> a.rect.top != b.rect.top ? Integer.compare(a.rect.top, b.rect.top)
                : Integer.compare(a.rect.left, b.rect.left));
            if (groups.isEmpty()) return fail("empty_screen");

            List<ScreenFrame.Item> items = new ArrayList<>();
            List<ScreenBinding.Anchor> anchors = new ArrayList<>();
            int chars = 0;
            for (Group group : groups) {
                if (items.size() >= ScreenFrame.MAX_ITEMS) break;
                int length = group.label.codePointCount(0, group.label.length());
                if (chars + length > ScreenFrame.MAX_CHARS) break;
                String id = "n" + (items.size() + 1);
                String groupName = group.grouped ? "g" + (items.size() + 1) : "";
                items.add(new ScreenFrame.Item(id, group.label, group.role, groupName, items.size(),
                    group.click==null?"":group.click.state));
                Rect r = group.rect;
                ClickTarget click = group.click;
                String targetLabel = click != null && !click.label.isEmpty() ? click.label : group.label;
                String targetRole = click != null ? click.role : group.role;
                Rect target = click != null ? click.bounds : r;
                anchors.add(new ScreenBinding.Anchor(id, group.label, group.role, groupName,
                    r.left, r.top, r.right, r.bottom, targetLabel, targetRole,
                    target.left, target.top, target.right, target.bottom, click != null, click == null ? "" : click.label, click == null ? "" : click.resource));
                chars += length;
            }
            if (items.isEmpty()) return fail("empty_screen");
            try {
                ScreenFrame frame = new ScreenFrame(turnId, provider, consentRevision, window, items, now);
                ScreenBinding binding = new ScreenBinding(turnId, provider, consentRevision, window, frame.digest,
                    now, now + ScreenBinding.TTL_MS, anchors, imageSafe, scrollUp, scrollDown, editableCount>0);
                return new Capture(frame, binding, null);
            } catch (IllegalArgumentException invalid) {
                return fail("bounded");
            }
        }
    }
}
