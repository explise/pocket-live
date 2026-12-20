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
        final String detail;

        Anchor(String id, String itemLabel, String itemRole, String group, int x1, int y1, int x2, int y2,
               String targetLabel, String targetRole, int tx1, int ty1, int tx2, int ty2,
               boolean clickable, String detail) {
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
                && targetRole.equals(other.targetRole) && detail.equals(other.detail);
        }
    }

    final String turnId, provider, window, digest;
    final long consentRevision, capturedAt, expiresAt;
    final List<Anchor> anchors;

    ScreenBinding(String turnId, String provider, long consentRevision, String window, String digest,
                  long capturedAt, long expiresAt, List<Anchor> anchors) {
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

    Anchor anchor(String id) {
        if (id == null) return null;
        for (Anchor anchor : anchors) if (anchor.id.equals(id)) return anchor;
        return null;
    }

    boolean expired(long now) { return now >= expiresAt; }

    boolean matches(ScreenFrame frame) {
        return frame != null && turnId.equals(frame.turnId) && provider.equals(frame.provider)
            && consentRevision == frame.consentRevision && window.equals(frame.window)
            && digest.equals(frame.digest) && anchors.size() == frame.items.size();
    }

    boolean sameWindow(String target) { return window.equals(target); }
}
