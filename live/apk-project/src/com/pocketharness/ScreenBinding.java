package com.pocketharness.live;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Local-only anchors for a {@link ScreenFrame}. Never serialized and never sent
 * to the provider. Each anchor ties a redacted item id to the exact label, role
 * and screen bounds verified on the Android tree, including its click target.
 */
final class ScreenBinding {
    static final long TTL_MS = 60000;

    static final class Anchor {
        final String id, itemLabel, itemRole, group;
        final int x1, y1, x2, y2;
        final String targetLabel, targetRole;
        final int tx1, ty1, tx2, ty2;
        final boolean clickable;
        final String detail, resource;

        Anchor(String id, String itemLabel, String itemRole, String group, int x1, int y1, int x2, int y2,
               String targetLabel, String targetRole, int tx1, int ty1, int tx2, int ty2,
               boolean clickable, String detail) {
            this(id,itemLabel,itemRole,group,x1,y1,x2,y2,targetLabel,targetRole,tx1,ty1,tx2,ty2,clickable,detail,"");
        }

        Anchor(String id, String itemLabel, String itemRole, String group, int x1, int y1, int x2, int y2,
               String targetLabel, String targetRole, int tx1, int ty1, int tx2, int ty2,
               boolean clickable, String detail, String resource) {
            this.resource=resource;
            if (id == null || itemLabel == null || itemRole == null) throw new IllegalArgumentException("anchor");
            this.id = id;
            this.itemLabel = itemLabel;
            this.itemRole = itemRole;
            this.group = group == null ? "" : group;
            this.x1 = x1; this.y1 = y1; this.x2 = x2; this.y2 = y2;
            this.targetLabel = targetLabel == null ? itemLabel : targetLabel;
            this.targetRole = targetRole == null ? "" : targetRole;
            this.tx1 = tx1; this.ty1 = ty1; this.tx2 = tx2; this.ty2 = ty2;
            this.clickable = clickable;
            this.detail = detail == null ? "" : detail;
        }

        boolean sameGeometry(Anchor other) {
            return other != null && x1 == other.x1 && y1 == other.y1 && x2 == other.x2 && y2 == other.y2
                && tx1 == other.tx1 && ty1 == other.ty1 && tx2 == other.tx2 && ty2 == other.ty2
                && clickable == other.clickable && targetLabel.equals(other.targetLabel)
                && targetRole.equals(other.targetRole) && detail.equals(other.detail) && resource.equals(other.resource);
        }
    }

    final String turnId, provider, window, digest;
    final long consentRevision, capturedAt, expiresAt;
    final List<Anchor> anchors;
    final boolean imageSafe,scrollUp,scrollDown;

    ScreenBinding(String turnId, String provider, long consentRevision, String window, String digest,
                  long capturedAt, long expiresAt, List<Anchor> anchors) {
        this(turnId, provider, consentRevision, window, digest, capturedAt, expiresAt, anchors, false);
    }

    ScreenBinding(String turnId, String provider, long consentRevision, String window, String digest,
                  long capturedAt, long expiresAt, List<Anchor> anchors, boolean imageSafe) {
        this(turnId,provider,consentRevision,window,digest,capturedAt,expiresAt,anchors,imageSafe,false,false);
    }

    ScreenBinding(String turnId, String provider, long consentRevision, String window, String digest,
                  long capturedAt, long expiresAt, List<Anchor> anchors, boolean imageSafe, boolean scrollUp, boolean scrollDown) {
        this(turnId,provider,consentRevision,window,digest,capturedAt,expiresAt,anchors,imageSafe,scrollUp,scrollDown,false);
    }

    final boolean hasEditor;
    ScreenBinding(String turnId, String provider, long consentRevision, String window, String digest,
                  long capturedAt, long expiresAt, List<Anchor> anchors, boolean imageSafe, boolean scrollUp,
                  boolean scrollDown, boolean hasEditor) {
        this.hasEditor=hasEditor;
        this.scrollUp=scrollUp;
        this.scrollDown=scrollDown;
        this.imageSafe = imageSafe;
        if (anchors == null || anchors.size() > ScreenFrame.MAX_ITEMS) throw new IllegalArgumentException("anchors");
        this.turnId = turnId;
        this.provider = provider;
        this.consentRevision = consentRevision;
        this.window = window;
        this.digest = digest;
        this.capturedAt = capturedAt;
        this.expiresAt = expiresAt;
        this.anchors = Collections.unmodifiableList(new ArrayList<>(anchors));
    }

    // Review displays only the label. Two visually equivalent labels cannot
    // identify a single record, even when the planner picked an explicit id.
    Anchor uniqueDraftSource(String label) {
        if (label == null || label.trim().isEmpty()) return null;
        Anchor match = null;
        for (Anchor a : anchors) {
            if (!a.itemLabel.trim().equalsIgnoreCase(label.trim())) continue;
            if (match != null || !a.itemLabel.equals(label) || a.clickable
                    || a.itemRole.matches("icon|region|search|switch")) return null;
            match = a;
        }
        return match;
    }

    // Local view IDs are never included in provider items. Only map known
    // read-only navigation affordances, never infer an action from pixels.
    static String navigationLabel(String pkg, String resource) {
        if(pkg==null || pkg.isEmpty() || resource==null || !resource.startsWith(pkg+":id/"))return "";
        switch(resource.substring(pkg.length()+4)){
            case "search": case "action_search": case "search_button": case "menu_search": return "Search";
            case "nav_home": case "tab_home": return "Home";
            case "nav_library": case "tab_library": return "Library";
            case "nav_history": case "tab_history": return "History";
            default: return "";
        }
    }

    Anchor anchor(String id) {
        if (id == null) return null;
        for (Anchor anchor : anchors) if (anchor.id.equals(id)) return anchor;
        return null;
    }

    // A visual arrow can select a control, but only the user's own explicit
    // navigation command determines whether it can be activated.
    Anchor navigationTarget(String request, String id) {
        Anchor selected = anchor(id);
        if (selected == null || !selected.clickable || request == null) return null;
        java.util.regex.Matcher command = java.util.regex.Pattern.compile(
            "(?i)^(?:please )?(?:tap|press|click|open) (?:on )?(?:the )?(search|settings|home|menu|back|filters?|library|inbox|history|downloads|profile|explore|more options|magnifying glass|gear|three dots)(?: icon| button| tab)?(?: on this screen)?[.!]?$"
        ).matcher(request.trim());
        if (!command.matches()) return null;
        String label = command.group(1).toLowerCase(java.util.Locale.ROOT);
        if (label.equals("magnifying glass")) label = "search";
        if (label.equals("gear")) label = "settings";
        if (label.equals("three dots")) label = "more options";
        if (!label.equalsIgnoreCase(selected.targetLabel) || !label.equalsIgnoreCase(selected.itemLabel)) return null;
        for (Anchor a : anchors) if (a != selected && a.clickable && label.equalsIgnoreCase(a.targetLabel)) return null;
        return selected;
    }

    boolean expired(long now) { return now >= expiresAt; }

    boolean matches(ScreenFrame frame) {
        return frame != null && turnId.equals(frame.turnId) && provider.equals(frame.provider)
            && consentRevision == frame.consentRevision && window.equals(frame.window)
            && digest.equals(frame.digest) && anchors.size() == frame.items.size();
    }

    boolean sameWindow(String target) { return window.equals(target); }
}
