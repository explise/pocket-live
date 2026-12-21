package com.pocketharness.live;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.io.DataInputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Test-only broadcast seam compiled exclusively into the isolated visual harness APK. */
public final class TestHook extends BroadcastReceiver {
    private static final Object LOCK = new Object();

    static void append(Context ctx, JSONObject row) {
        synchronized (LOCK) {
            try {
                File dir = ctx.getExternalFilesDir(null);
                if (!dir.isDirectory() && !dir.mkdirs()) return;
                try (Writer out = new OutputStreamWriter(new FileOutputStream(new File(dir, "harness-events.jsonl"), true), StandardCharsets.UTF_8)) {
                    out.write(row.toString());
                    out.write('\n');
                }
            } catch (Exception ignored) {}
        }
    }

    private static JSONObject event(String type) throws Exception {
        return new JSONObject().put("type", type).put("t", System.currentTimeMillis());
    }

    private static VisualPlanner.PartValidator meterValidator() {
        return (raw, frame) -> {
            for (String key : raw.keySet()) if (!key.equals("type") && !key.equals("note") && !key.equals("value"))
                throw new VisualPlanner.Failure(VisualPlanner.Code.MALFORMED, "meter_fields");
            String note = VisualPlanner.plain(raw.get("note"), 20, "note", false);
            Object value = raw.get("value");
            if (!(value instanceof Number)) throw new VisualPlanner.Failure(VisualPlanner.Code.MALFORMED, "meter_value");
            long level = ((Number) value).longValue();
            if (level < 1 || level > 5) throw new VisualPlanner.Failure(VisualPlanner.Code.MALFORMED, "meter_range");
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("note", note);
            fields.put("value", level);
            return new VisualPlan.Extension("meter", fields);
        };
    }

    private static VisualSurface.Renderer meterRenderer(final Context app) {
        return (part, parent) -> {
            Object note = part.fields.get("note"), value = part.fields.get("value");
            TextView view = new TextView(app);
            view.setText("Meter · " + note + " · " + value + " of 5");
            view.setTextSize(15);
            view.setTextColor(0xff9cefdc);
            view.setPadding(0, 10, 0, 0);
            return view;
        };
    }

    @Override public void onReceive(final Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        final String action = intent.getStringExtra("action");
        if (action == null) return;
        final PendingResult pending = goAsync();
        final Handler ui = new Handler(Looper.getMainLooper());
        try {
            switch (action) {
                case "timing": {
                    TurnTiming.setSink(intent.getBooleanExtra("enabled", false) ? line -> {
                        try {
                            append(app, event("timing").put("trace",new JSONObject(line)));
                        } catch (Exception ignored) {}
                    } : null);
                    pending.finish();
                    return;
                }
                case "setup": {
                    // The isolated emulator harness uses only synthetic screens and a scripted provider.
                    if (!AccessConsent.accept(app)) throw new IllegalStateException("Test consent setup failed");
                    SharedPreferences prefs = Hybrid.prefs(app);
                    boolean direct = intent.getBooleanExtra("direct", false);
                    GoCredential.save(prefs, "test-go-key-0001".getBytes(StandardCharsets.US_ASCII), false);
                    GoCredential.save(prefs, "test-direct-key-0001".getBytes(StandardCharsets.US_ASCII), true);
                    prefs.edit().putBoolean("hybrid_enabled", true).putBoolean("direct_deepseek", direct)
                        .putBoolean(Hybrid.visualKey(false), true).putBoolean(Hybrid.visualKey(true), true)
                        .putLong("provider_revision", GoCredential.nextRevision(prefs)).commit();
                    append(app, event("setup").put("direct", direct));
                    pending.finish();
                    return;
                }
                case "cleanup": {
                    TurnTiming.setSink(null);
                    ui.post(() -> {
                        try {
                            if (HarnessService.live != null) HarnessService.stopLive();
                            SharedPreferences prefs = Hybrid.prefs(app);
                            prefs.edit().putBoolean("hybrid_enabled", false).remove(GoCredential.SLOT).remove(GoCredential.DIRECT_SLOT)
                                .putBoolean(Hybrid.visualKey(false), false).putBoolean(Hybrid.visualKey(true), false)
                                .putLong("provider_revision", GoCredential.nextRevision(prefs)).commit();
                            append(app, event("cleanup"));
                        } catch (Exception ignored) {}
                    });
                    pending.finish();
                    return;
                }
                case "provider": {
                    SharedPreferences prefs = Hybrid.prefs(app);
                    String op = intent.getStringExtra("op");
                    if (op == null) op = "";
                    boolean direct = GoCredential.direct(prefs);
                    SharedPreferences.Editor edit = prefs.edit();
                    switch (op) {
                        case "toggle": edit.putBoolean("direct_deepseek", !direct); break;
                        case "direct_on": edit.putBoolean("direct_deepseek", true); break;
                        case "direct_off": edit.putBoolean("direct_deepseek", false); break;
                        case "disable": edit.putBoolean("hybrid_enabled", false); break;
                        case "enable": edit.putBoolean("hybrid_enabled", true); break;
                        case "consent_off": edit.putBoolean(Hybrid.visualKey(direct), false); break;
                        case "consent_on": edit.putBoolean(Hybrid.visualKey(direct), true); break;
                        case "go_off": edit.putBoolean(Hybrid.visualKey(false), false); break;
                        case "go_on": edit.putBoolean(Hybrid.visualKey(false), true); break;
                        case "direct_optin_off": edit.putBoolean(Hybrid.visualKey(true), false); break;
                        case "direct_optin_on": edit.putBoolean(Hybrid.visualKey(true), true); break;
                        default: break;
                    }
                    edit.putLong("provider_revision", GoCredential.nextRevision(prefs)).commit();
                    append(app, event("provider_op").put("op", op));
                    pending.finish();
                    return;
                }
                case "bar_session": {
                    // Run on the bound service. Starting instrumentation force-stops it.
                    if (!android.os.Build.HARDWARE.matches("ranchu|goldfish") || HarnessService.current()==null) {
                        pending.finish();
                        return;
                    }
                    try {
                        HarnessService.startLive();
                        LivePanel panel=HarnessService.live;
                        AgentSession session=panel.agentSession;
                        AppGoal goal=AppGoal.route("Open Fixture Video and find Aurora",true);
                        panel.pursue(goal,false,System.nanoTime());
                        AgentSession.Ticket ticket=session.ticket();
                        boolean started=ticket!=null && session.state()==AgentSession.State.RUNNING
                            && goal.request.equals(session.goal());
                        HarnessService.stopLive();
                        boolean ended=!session.current(ticket) && session.state()==AgentSession.State.CLOSED
                            && session.goal().isEmpty();
                        append(app,event("bar_session").put("started",started).put("ended",ended));
                    } finally {
                        HarnessService.stopLive();
                        pending.finish();
                    }
                    return;
                }
                case "start": {
                    ui.post(() -> {
                        try {
                            HarnessService.startLive();
                            append(app, event("start").put("live", HarnessService.live != null));
                        } catch (Exception ignored) {}
                    });
                    pending.finish();
                    return;
                }
                case "stop": {
                    ui.post(() -> {
                        try { HarnessService.stopLive(); append(app, event("stop")); } catch (Exception ignored) {}
                    });
                    pending.finish();
                    return;
                }
                case "request": {
                    final String text = intent.getStringExtra("text");
                    final boolean spoken = intent.getBooleanExtra("spoken", false);
                    ui.post(() -> {
                        try {
                            ensureLive();
                            LivePanel live = HarnessService.live;
                            append(app, event("request").put("text", text).put("spoken", spoken).put("live", live != null));
                            if (live == null) return;
                            if (spoken) live.testVoiceTurn(text); else live.testTypedTurn(text);
                        } catch (Exception failure) {
                            try { append(app, event("error").put("detail", failure.toString())); } catch (Exception ignored) {}
                        }
                    });
                    pending.finish();
                    return;
                }
                case "hands_free": {
                    final String words=intent.getStringExtra("text");
                    ui.post(()->{
                        LivePanel live=HarnessService.live;
                        if(live==null)return;
                        if(words==null)live.startHandsFree();
                        else if(live.wantsVoice() && live.voiceActivity!=null){
                            live.transcript(words);
                            live.voiceActivity.endVoice();
                            live.voiceFinal();
                        }
                    });
                    pending.finish();return;
                }
                case "voice_pcm": {
                    final String path = "voice-second.pcm";
                    new Thread(() -> {
                        String transcript = "";
                        try {
                            byte[] bytes;
                            try (DataInputStream clip = new DataInputStream(app.getAssets().open(path))) {
                                int length = clip.available();
                                if (length <= 0 || length > 320000 || length % 2 != 0)
                                    throw new java.io.IOException("Invalid test clip");
                                bytes = new byte[length];
                                clip.readFully(bytes);
                            }
                            short[] pcm = new short[bytes.length / 2];
                            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
                            try (SpeechStream r = new SpeechStream(Offline.speech(app))) {
                                short[] chunk = new short[1600];
                                for (int off = 0; off < pcm.length; off += chunk.length) {
                                    int len = Math.min(chunk.length, pcm.length - off);
                                    System.arraycopy(pcm, off, chunk, 0, len);
                                    if (r.accept(chunk, len)) break;
                                }
                                transcript = r.finish();
                            }
                        } catch (Throwable failure) {
                            try { append(app, event("voice_error").put("detail", failure.toString())); } catch (Exception ignored) {}
                        }
                        final String decoded = transcript;
                        ui.post(() -> {
                            try {
                                ensureLive();
                                LivePanel live = HarnessService.live;
                                append(app, event("voice_decoded").put("path", path).put("transcript", decoded).put("live", live != null));
                                if (live != null && decoded != null && !decoded.trim().isEmpty()) live.testVoiceTurn(decoded);
                            } catch (Exception failure) {
                                try { append(app, event("error").put("detail", failure.toString())); } catch (Exception ignored) {}
                            }
                        });
                    }, "visual-voice-decode").start();
                    pending.finish();
                    return;
                }
                case "state": {
                    final String nonce = intent.getStringExtra("nonce");
                    ui.post(() -> {
                        try { writeState(app, nonce); } catch (Exception ignored) {}
                    });
                    pending.finish();
                    return;
                }
                case "register_extension": {
                    boolean planner = VisualPlanner.registerExtension("meter", "{\"note\":\"string<=20\",\"value\":\"1..5\"}", meterValidator());
                    boolean renderer = VisualSurface.registerExtension("meter", meterRenderer(app));
                    append(app, event("extension").put("registered", planner && renderer));
                    pending.finish();
                    return;
                }
                case "unregister_extension": {
                    boolean planner = VisualPlanner.unregisterExtension("meter");
                    boolean renderer = VisualSurface.unregisterExtension("meter");
                    append(app, event("extension_removed").put("removed", planner && renderer));
                    pending.finish();
                    return;
                }
                case "remove_renderer": {
                    boolean renderer = VisualSurface.unregisterExtension("meter");
                    append(app, event("renderer_removed").put("removed", renderer));
                    pending.finish();
                    return;
                }
                case "add_renderer": {
                    boolean renderer = VisualSurface.registerExtension("meter", meterRenderer(app));
                    append(app, event("renderer_added").put("added", renderer));
                    pending.finish();
                    return;
                }
                default:
                    pending.finish();
            }
        } catch (Exception failure) {
            try { append(app, event("error").put("detail", failure.toString())); } catch (Exception ignored) {}
            try { pending.finish(); } catch (Exception ignored) {}
        }
    }

    private static void ensureLive() {
        if (HarnessService.current() != null && HarnessService.live == null) HarnessService.startLive();
    }

    private static String panelText(View view) {
        if (view == null) return "";
        StringBuilder out = new StringBuilder();
        collectPanel(view, out);
        return out.toString();
    }

    private static void collectPanel(View view, StringBuilder out) {
        if (view == null || !view.isShown()) return;
        if (view instanceof TextView) {
            CharSequence t = ((TextView) view).getText();
            if (t != null && t.length() > 0) { if (out.length() > 0) out.append(" | "); out.append(t); }
        }
        if (view.getContentDescription() != null && view.getContentDescription().length() > 0
            && !(view instanceof TextView)) {
            if (out.length() > 0) out.append(" | ");
            out.append(view.getContentDescription());
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collectPanel(group.getChildAt(i), out);
        }
    }

    private static void writeState(Context app, String nonce) throws Exception {
        JSONObject state = new JSONObject();
        state.put("nonce", nonce == null ? "" : nonce);
        SharedPreferences prefs = Hybrid.prefs(app);
        state.put("hybridEnabled", Hybrid.enabled(app));
        state.put("direct", GoCredential.direct(prefs));
        state.put("visualAllowed", Hybrid.visualAllowed(app));
        state.put("revision", GoCredential.revision(prefs));
        state.put("optinGo", Hybrid.screenOptIn(prefs, false));
        state.put("optinDirect", Hybrid.screenOptIn(prefs, true));
        LivePanel live = HarnessService.live;
        state.put("live", live != null);
        state.put("service", HarnessService.current() != null);
        try { state.put("active", ScreenCapture.activeWindow(HarnessService.current())); } catch (Exception ignored) {}
        android.util.DisplayMetrics metrics = app.getResources().getDisplayMetrics();
        state.put("display", new JSONArray().put(metrics.widthPixels).put(metrics.heightPixels));
        if (live != null) {
            VisualSession session = live.visualSession;
            VisualSurface surface = session.surface();
            state.put("shown", session.visualShown());
            state.put("pending", session.pending());
            state.put("choiceActive", session.choiceActive());
            state.put("turnActive", session.turnActive());
            state.put("selected", session.selectedEvidence());
            Rect card = surface.cardRect();
            state.put("card", new JSONArray().put(card.left).put(card.top).put(card.right).put(card.bottom));
            JSONArray marks = new JSONArray();
            for (Rect r : surface.annotationRects()) marks.put(new JSONArray().put(r.left).put(r.top).put(r.right).put(r.bottom));
            state.put("marks", marks);
            state.put("ui", surface.dumpUiForHarness());
            state.put("panel", panelText(live.card));
            state.put("choicePins",live.questionPins.attachedCount());
            state.put("handsFree",live.handsFree());
            state.put("recording",live.wantsVoice() && live.voiceActivity!=null);
        }
        File dir = app.getExternalFilesDir(null);
        if (!dir.isDirectory() && !dir.mkdirs()) return;
        File temp = new File(dir, "harness-state.tmp");
        try (Writer out = new OutputStreamWriter(new FileOutputStream(temp), StandardCharsets.UTF_8)) {
            out.write(state.toString());
        }
        temp.renameTo(new File(dir, "harness-state.json"));
    }
}
