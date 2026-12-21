package com.pocketharness.live;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable, bounded, redacted snapshot of the visible elements of one app window.
 * Local fields (window, digest, turn, provider, consent revision) never appear in
 * {@link #providerItemsJson()}; Android anchors live in {@link ScreenBinding}.
 */
final class ScreenFrame {
    static final int MAX_ITEMS = 32;
    static final int MAX_LABEL = 100;
    static final int MAX_CHARS = 2000;

    static final class Item {
        final String id;
        final String label;
        final String role;
        final String group;
        final int order;
        final String state;

        Item(String id, String label, String role, String group, int order) {
            this(id,label,role,group,order,"");
        }

        Item(String id, String label, String role, String group, int order, String state) {
            if(state==null || !state.matches("(?:selected(?: (?:checked|unchecked))?(?: partial)?|(?:checked|unchecked)(?: partial)?|partial)?"))
                throw new IllegalArgumentException("state");
            this.state=state.trim();
            if (id == null || label == null || role == null || group == null) throw new IllegalArgumentException("item");
            if (!id.matches("n[1-9][0-9]?")) throw new IllegalArgumentException("id");
            if (label.isEmpty() || label.codePointCount(0,label.length()) > MAX_LABEL) throw new IllegalArgumentException("label");
            for (int i = 0; i < label.length(); i++) {
                char c = label.charAt(i);
                if (c < 0x20 || c == 0x7f || Character.isISOControl(c)) throw new IllegalArgumentException("control");
            }
            if (!role.matches("[a-z][a-z0-9_]{0,15}")) throw new IllegalArgumentException("role");
            if (!group.isEmpty() && !group.matches("g[1-9][0-9]{0,2}")) throw new IllegalArgumentException("group");
            if (order < 0) throw new IllegalArgumentException("order");
            this.id = id;
            this.label = label;
            this.role = role;
            this.group = group;
            this.order = order;
        }

        String semanticKey() {
            return id + "\t" + role + "\t" + group + "\t" + label + (state.isEmpty()?"":"\t"+state);
        }
    }

    final String turnId, provider, window, digest;
    final long consentRevision, capturedAt;
    final List<Item> items;

    ScreenFrame(String turnId, String provider, long consentRevision, String window,
                List<Item> items, long capturedAt) {
        if (turnId == null || turnId.isEmpty() || turnId.length() > 80) throw new IllegalArgumentException("turn");
        if (!"direct".equals(provider) && !"go".equals(provider)) throw new IllegalArgumentException("provider");
        if (window == null || window.isEmpty() || window.length() > 160) throw new IllegalArgumentException("window");
        if (items == null || items.size() > MAX_ITEMS) throw new IllegalArgumentException("items");
        List<Item> copy = new ArrayList<>();
        int chars = 0;
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            if (item == null || item.order != i || !item.id.equals("n" + (i + 1))) throw new IllegalArgumentException("order");
            chars += item.label.codePointCount(0, item.label.length());
            if (chars > MAX_CHARS) throw new IllegalArgumentException("chars");
            copy.add(item);
        }
        this.turnId = turnId;
        this.provider = provider;
        this.consentRevision = consentRevision;
        this.window = window;
        this.items = Collections.unmodifiableList(copy);
        this.capturedAt = capturedAt;
        this.digest = computeDigest(window, this.items);
    }

    Item find(String id) {
        if (id == null) return null;
        for (Item item : items) if (item.id.equals(id)) return item;
        return null;
    }

    int totalChars() {
        int chars = 0;
        for (Item item : items) chars += item.label.codePointCount(0, item.label.length());
        return chars;
    }

    /** Only redacted, visible fields go to the provider. No window, digest, bounds or consent state. */
    String providerItemsJson() {
        List<Object> rows = new ArrayList<>();
        for (Item item : items) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", item.id);
            row.put("role", item.role);
            row.put("label", item.label);
            row.put("group", item.group);
            row.put("order", item.order);
            if(!item.state.isEmpty())row.put("state",item.state);
            rows.add(row);
        }
        return VisualJson.write(rows);
    }

    static String computeDigest(String window, List<Item> items) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            sha.update((window + "\n").getBytes(StandardCharsets.UTF_8));
            for (Item item : items) sha.update((item.semanticKey() + "\n").getBytes(StandardCharsets.UTF_8));
            byte[] out = sha.digest();
            StringBuilder hex = new StringBuilder(out.length * 2);
            for (byte b : out) hex.append(String.format("%02x", b & 0xff));
            return hex.toString();
        } catch (Exception unavailable) {
            throw new IllegalStateException("SHA-256 unavailable", unavailable);
        }
    }

    /** Local equality used to detect in-place changes in labels, roles or row order. */
    boolean sameSemantics(ScreenFrame other) {
        if (other == null || !window.equals(other.window) || items.size() != other.items.size()) return false;
        for (int i = 0; i < items.size(); i++) {
            if (!items.get(i).semanticKey().equals(other.items.get(i).semanticKey())) return false;
        }
        return true;
    }
}
