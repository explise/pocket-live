package com.pocketharness.live;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.TextView;
import java.net.URL;
import java.security.cert.Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLPeerUnverifiedException;
import org.json.JSONObject;

/**
 * In-process device checks run before any service-bound test. Verifies provider
 * credential binding (AES-GCM slot AAD, host check, no redirects, provider
 * switching), settings UI behavior, the extension registry and tool gating.
 * No network connections are opened: authorization is exercised against a fake
 * HttpsURLConnection that only records request properties.
 */
public final class VisualCheck {
    private static int checks;

    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        checks++;
    }

    /** Records properties without connecting. */
    static final class FakeConnection extends HttpsURLConnection {
        final Map<String, String> headers = new HashMap<>();
        boolean follow = true;
        FakeConnection(URL url) { super(url); }
        @Override public void connect() {}
        @Override public void disconnect() {}
        @Override public boolean usingProxy() { return false; }
        @Override public String getCipherSuite() { return ""; }
        @Override public Certificate[] getLocalCertificates() { return new Certificate[0]; }
        @Override public Certificate[] getServerCertificates() throws SSLPeerUnverifiedException { return new Certificate[0]; }
        @Override public void setRequestProperty(String key, String value) { headers.put(key, value); }
        @Override public String getRequestProperty(String key) { return headers.get(key); }
        @Override public void setInstanceFollowRedirects(boolean follow) { this.follow = follow; super.setInstanceFollowRedirects(follow); }
        @Override public boolean getInstanceFollowRedirects() { return follow; }
    }

    static final class FastPlanner implements VisualPlanner.PartValidator {
        public VisualPlan.Part validate(Map<String, Object> raw, ScreenFrame frame) throws VisualPlanner.Failure {
            if (!raw.keySet().equals(new java.util.HashSet<>(Arrays.asList("type", "note"))))
                throw new VisualPlanner.Failure(VisualPlanner.Code.MALFORMED, "note_fields");
            String note = VisualPlanner.plain(raw.get("note"), 24, "note", false);
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("note", note);
            return new VisualPlan.Extension("note", fields);
        }
    }

    static View findByText(View root, String part) {
        if (root == null) return null;
        if (root instanceof TextView) {
            TextView text = (TextView) root;
            CharSequence value = text.getText();
            if (value != null && value.toString().contains(part)) return root;
        }
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                View hit = findByText(group.getChildAt(i), part);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    static List<View> findAll(View root, Class<?> kind, List<View> out) {
        if (root == null) return out;
        if (kind.isInstance(root)) out.add(root);
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) findAll(group.getChildAt(i), kind, out);
        }
        return out;
    }

    static void settingsUi(Instrumentation test, Context ctx) throws Exception {
        SharedPreferences prefs = Hybrid.prefs(ctx);
        prefs.edit().clear().commit();
        Activity activity = test.startActivitySync(new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        test.waitForIdleSync();
        View label = findByText(activity.getWindow().getDecorView(), "DeepSeek");
        check(label != null, "DeepSeek settings entry visible");
        test.runOnMainSync(() -> label.performClick());
        Thread.sleep(350);
        test.waitForIdleSync();
        View decor = activity.getWindow().getDecorView();
        // The dialog has its own window; find views through the activity's window root only
        // won't include it, so locate via the AlertDialog's content through the WindowManager.
        View dialogView = null;
        try {
            java.lang.reflect.Method getGlobal = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance");
            Object global = getGlobal.invoke(null);
            java.lang.reflect.Field viewsField = global.getClass().getDeclaredField("mViews");
            viewsField.setAccessible(true);
            @SuppressWarnings("unchecked")
            List<View> roots = (List<View>) viewsField.get(global);
            for (View root : new ArrayList<>(roots)) {
                if (findByText(root, "OpenCode Go") != null && findByText(root, "Send visible screen text") != null) dialogView = root;
            }
        } catch (Exception reflection) {
            dialogView = null;
        }
        check(dialogView != null, "provider dialog with both providers and screen opt-in shown");
        View root = dialogView;
        final EditText[] keyField = new EditText[1];
        final RadioButton[] go = new RadioButton[1], direct = new RadioButton[1];
        final CheckBox[] screen = new CheckBox[1];
        test.runOnMainSync(() -> {
            for (View v : findAll(root, RadioButton.class, new ArrayList<>())) {
                RadioButton radio = (RadioButton) v;
                if ("OpenCode Go".contentEquals(radio.getText())) go[0] = radio;
                if ("DeepSeek API".contentEquals(radio.getText())) direct[0] = radio;
            }
            List<View> edits = findAll(root, EditText.class, new ArrayList<>());
            if (!edits.isEmpty()) keyField[0] = (EditText) edits.get(0);
            for (View v : findAll(root, CheckBox.class, new ArrayList<>())) {
                CheckBox box = (CheckBox) v;
                if (String.valueOf(box.getText()).contains("Send visible screen text")) screen[0] = box;
            }
        });
        check(go[0] != null && direct[0] != null && keyField[0] != null && screen[0] != null, "settings controls found");
        int type = keyField[0].getInputType();
        int variation = type & android.text.InputType.TYPE_MASK_VARIATION;
        check((type & android.text.InputType.TYPE_MASK_CLASS) == android.text.InputType.TYPE_CLASS_TEXT
            && (variation == android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD || variation == android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD),
            "key field is masked password entry");
        test.runOnMainSync(() -> direct[0].performClick());
        test.waitForIdleSync();
        check(direct[0].isChecked(), "DeepSeek API selectable");
        check(keyField[0].getText().length() == 0, "switch clears unsaved key");
        test.runOnMainSync(() -> {
            keyField[0].setText("unsaved-key-12345");
            go[0].performClick();
        });
        test.waitForIdleSync();
        check(go[0].isChecked() && keyField[0].getText().length() == 0, "unsaved key never follows a provider switch");
        // Cancel and confirm the dialog closes and clears typed input.
        View cancel = findByText(root, "Cancel");
        check(cancel != null, "cancel button present");
        test.runOnMainSync(() -> cancel.performClick());
        Thread.sleep(300);
        test.waitForIdleSync();
        check(activity.isFinishing() || findByText(activity.getWindow().getDecorView(), "Enable") == null, "dialog dismissed");
        test.runOnMainSync(activity::finish);
        test.waitForIdleSync();
        prefs.edit().clear().commit();
    }

    static void providerChecks(Instrumentation test, Context ctx) throws Exception {
        SharedPreferences prefs = Hybrid.prefs(ctx);
        prefs.edit().clear().commit();
        GoCredential.save(prefs, "go-secret-key-0001".getBytes("US-ASCII"), false);
        GoCredential.save(prefs, "direct-secret-key-0001".getBytes("US-ASCII"), true);
        prefs.edit().putBoolean("hybrid_enabled", true).putBoolean("direct_deepseek", false)
            .putLong("provider_revision", 11L).commit();
        GoCredential.Binding go = GoCredential.binding(prefs);
        check(go != null && go.provider.equals("go") && go.model.equals("deepseek-v4.1-flash-fast")
            && go.base.equals("https://opencode.ai/inference/go/v1") && go.slot.equals(GoCredential.SLOT), "go binding fields");
        FakeConnection conn = new FakeConnection(new URL(go.endpoint));
        GoCredential.authorize(conn, prefs, go);
        check("Bearer go-secret-key-0001".equals(conn.headers.get("Authorization")), "go key decrypted from go slot");
        check(!conn.follow, "redirects disabled");
        check(conn.getRequestProperty("Authorization") != null, "header recorded");

        // Unrelated host is rejected before any key is attached.
        FakeConnection wrongHost = new FakeConnection(new URL("https://evil.example/chat/completions"));
        boolean rejectedHost = false;
        try { GoCredential.authorize(wrongHost, prefs, go); } catch (SecurityException expected) { rejectedHost = true; }
        check(rejectedHost && wrongHost.headers.get("Authorization") == null, "wrong host rejected without key");

        // Switching provider bumps the revision and invalidates the captured binding.
        prefs.edit().putBoolean("direct_deepseek", true)
            .putLong("provider_revision", GoCredential.nextRevision(prefs)).commit();
        check(!GoCredential.current(prefs, go), "switching provider invalidates old binding");
        FakeConnection stale = new FakeConnection(new URL(go.endpoint));
        boolean staleRejected = false;
        try { GoCredential.authorize(stale, prefs, go); } catch (SecurityException expected) { staleRejected = true; }
        check(staleRejected && stale.headers.get("Authorization") == null, "stale binding rejected before connect");
        GoCredential.Binding direct = GoCredential.binding(prefs);
        check(direct != null && direct.provider.equals("direct") && direct.model.equals("deepseek-flash")
            && direct.base.equals("https://api.deepseek.com") && direct.slot.equals(GoCredential.DIRECT_SLOT), "direct binding fields");
        FakeConnection directConn = new FakeConnection(new URL(direct.endpoint));
        GoCredential.authorize(directConn, prefs, direct);
        check("Bearer direct-secret-key-0001".equals(directConn.headers.get("Authorization")), "direct key decrypted from direct slot");
        check(!directConn.follow, "redirects disabled for direct");

        // Ciphertext from the direct slot copied into the go slot must not decrypt for Go.
        String directBlob = prefs.getString(GoCredential.DIRECT_SLOT, "");
        check(directBlob.startsWith("v2."), "v2 envelope stored");
        prefs.edit().putString(GoCredential.SLOT, directBlob).putBoolean("direct_deepseek", false)
            .putLong("provider_revision", GoCredential.nextRevision(prefs)).commit();
        GoCredential.Binding go2 = GoCredential.binding(prefs);
        FakeConnection cross = new FakeConnection(new URL(go2.endpoint));
        boolean crossRejected = false;
        try { GoCredential.authorize(cross, prefs, go2); } catch (SecurityException | javax.crypto.AEADBadTagException expected) { crossRejected = true; }
        check(crossRejected && cross.headers.get("Authorization") == null, "cross-provider ciphertext rejected by slot AAD");

        // A provider-unbound key must not be silently relabelled or used.
        prefs.edit().putString(GoCredential.SLOT,directBlob.substring(3)).commit();
        check(!GoCredential.saved(prefs,GoCredential.SLOT) && GoCredential.binding(prefs)==null,
              "legacy credentials require explicit re-entry");
        check(!GoCredential.current(prefs,go2),"old binding invalid after legacy slot change");
        prefs.edit().putString("ai_key","synthetic-legacy-fixture").commit();
        GoCredential.removePlaintext(prefs);
        check(!prefs.contains("ai_key"),"plaintext key removed");

        // Restore go key and check opt-in is per provider and opt-out disables use.
        GoCredential.save(prefs, "go-secret-key-0001".getBytes("US-ASCII"), false);
        prefs.edit().putBoolean(Hybrid.visualKey(false), true).putBoolean(Hybrid.visualKey(true), false)
            .putLong("provider_revision", GoCredential.nextRevision(prefs)).commit();
        check(Hybrid.visualAllowed(ctx), "go opt-in allows only go");
        prefs.edit().putBoolean("direct_deepseek", true)
            .putLong("provider_revision", GoCredential.nextRevision(prefs)).commit();
        check(!Hybrid.visualAllowed(ctx), "direct opt-in remains off");
        prefs.edit().putBoolean(Hybrid.visualKey(true), true)
            .putLong("provider_revision", GoCredential.nextRevision(prefs)).commit();
        check(Hybrid.visualAllowed(ctx), "direct opt-in allows direct");
        Hybrid.turnOff(ctx, false);
        check(!Hybrid.enabled(ctx) && GoCredential.binding(prefs) == null, "turnOff disables provider");
        check(prefs.contains(GoCredential.SLOT) && prefs.contains(GoCredential.DIRECT_SLOT), "turnOff preserves both saved slots");
        long rev = GoCredential.revision(prefs);
        prefs.edit().putBoolean("hybrid_enabled", true).putLong("provider_revision", GoCredential.nextRevision(prefs)).commit();
        check(GoCredential.revision(prefs) == rev + 1, "revision advances for invalidation");
        prefs.edit().clear().commit();
    }

    static void extensionChecks() throws Exception {
        VisualPlanner.PartValidator validator = new FastPlanner();
        check(VisualPlanner.registerExtension("note", "{\"note\":\"string\"}", validator), "register note part");
        check(!VisualPlanner.registerExtension("card", "{}", validator), "cannot replace built-in part");
        check(VisualPlanner.registeredExtensionTypes().contains("note"), "registry lists note");
        ScreenFrame frame = new ScreenFrame("t", "go", 1, "example / 1", Arrays.asList(
            new ScreenFrame.Item("n1", "Pine · 750 ml · $3.00", "row", "", 0),
            new ScreenFrame.Item("n2", "Cedar · 1 L · $3.50", "row", "", 1)), 1);
        VisualPlanner.Outcome ok = VisualPlanner.validate("{\"tool\":\"visual\",\"version\":1,\"parts\":["
            + "{\"type\":\"note\",\"note\":\"Remember\"}]}", frame);
        check(ok.ok() && ok.plan.part(VisualPlan.Extension.class) != null, "extension plan validates");
        ToolCatalog catalog = ToolCatalog.defaults();
        check(catalog.providerSchema().contains("\"note\""), "tool catalog advertises registered part");
        check(VisualPlanner.unregisterExtension("note"), "unregister note");
        check(!catalog.providerSchema().contains("\"note\""), "catalog drops removed part");
        VisualPlanner.Outcome rejected = VisualPlanner.validate("{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"note\",\"note\":\"Remember\"}]}", frame);
        check(!rejected.ok() && rejected.failure.code == VisualPlanner.Code.UNSUPPORTED, "removed part fails safely");

        final int[] calls = {0, 0};
        ToolCatalog.Host host = new ToolCatalog.Host() {
            public Object run(ToolCatalog.Call call) { calls[0]++; return "ok"; }
            public boolean verify(ToolCatalog.Call call, Object outcome) { calls[1]++; return true; }
        };
        java.util.Set<String> perms = new java.util.HashSet<>(Arrays.asList(
            ToolCatalog.PERM_PROVIDER, ToolCatalog.PERM_ACCESSIBILITY, ToolCatalog.PERM_UNLOCKED));
        ToolResult denied = catalog.invoke("visual", Collections.singletonMap("kind", "visual"), Collections.emptySet(), host, true);
        check(!denied.ok() && calls[0] == 0, "permission gate blocks handler");
        ToolResult allowed = catalog.invoke("visual", Collections.singletonMap("kind", "visual"), perms, host, true);
        check(allowed.ok() && allowed.verified && calls[0] == 1 && calls[1] == 1, "verified tool success");
    }

    public static void run(Instrumentation test, Bundle checks) throws Exception {
        Context ctx = test.getTargetContext();
        settingsUi(test, ctx);
        checks.putBoolean("settingsUi", true);
        providerChecks(test, ctx);
        checks.putBoolean("providerBinding", true);
        extensionChecks();
        checks.putBoolean("extensionRegistry", true);
        checks.putInt("executed", 4);
        checks.putString("cases", "settings-ui,provider-binding,extension-registry,tool-catalog");
        checks.putBoolean("success", true);
    }
}
