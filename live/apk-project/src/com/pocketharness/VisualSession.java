package com.pocketharness.live;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * One bounded visual session per floating bar. Owns turn binding, provider
 * rounds, screen verification, local fast paths, choice expiry, draft handoff
 * and cancellation. Only this class mutates session state; all view work runs
 * on the main thread and tree reads run on a worker.
 */
final class VisualSession {
    static final long REQUEST_TIMEOUT_MS = 15000;
    static final long WORK_LIMIT_MS = 60000;
    static final long CHOICE_TTL_MS = 30000;
    static final long CONTEXT_TTL_MS = 120000;
    static final int MAX_ROUNDS = 4;

    private final HarnessService service;
    private final LivePanel panel;
    private final VisualSurface surface;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService reads = Executors.newSingleThreadExecutor();
    private final ExecutorService cloud = Executors.newSingleThreadExecutor();
    private final ToolCatalog catalog = ToolCatalog.defaults();

    private VisualGateway.Transport injectedTransport;
    private VisualGateway.Transport activeTransport;
    private GoCredential.Binding binding;
    private ScreenFrame frame;
    private ScreenBinding screenBinding;
    private VisualPlan activePlan;
    private String turnRequest = "", originWindow = "", sessionId = "";
    private volatile int generation;
    private int rounds;
    private boolean requestPending, awaitingChoice, working, closed;
    private final LocalRecall recall = new LocalRecall();
    private final ExecutionProof proof = new ExecutionProof();
    private String selectedDigest = "";
    private GoCredential.Binding selectionProvider;
    private long choiceDeadline, workDeadline;
    private String selectedEvidence = "", selectedLabel = "", selectedId = "", previousRequest = "";
    private String currentBasis = "";
    private long contextUntil;
    private boolean spokenTurn;
    private boolean relayoutUsed;
    private boolean surfaceHidden;
    private VisualSurface.Listener surfaceListener;
    private String systemPrompt;
    private VisualPlan pendingPlan;
    private ScreenFrame pendingFrame;
    private ScreenBinding pendingBinding;
    private final List<String> stepLog = new ArrayList<>();
    private List<String> lastLookupMatches = Collections.emptyList();
    private BoardVoice speaker;
    private int speechGeneration;
    private int screenEventTicket;

    VisualSession(HarnessService service, LivePanel panel) {
        this.service = service;
        this.panel = panel;
        this.surface = new VisualSurface(service);
    }

    /** Test-only dependency injection point; production never installs recorded replies. */
    void setTransport(VisualGateway.Transport transport) { this.injectedTransport = transport; }
    VisualSurface surface() { return surface; }
    boolean visualShown() { return surface.isShown(); }
    boolean choiceActive() { return awaitingChoice; }
    boolean pending() { return working || requestPending; }
    boolean turnActive() { return pending() || awaitingChoice || surface.isShown(); }
    String selectedEvidence() { return selectedEvidence; }

    private long now() { return SystemClock.elapsedRealtime(); }

    static final class DraftOutcome {
        final String subject, body;
        DraftOutcome(String subject, String body) { this.subject = subject; this.body = body; }
    }

    static final class NavigationOutcome {
        final String app, page, pkg;
        NavigationOutcome(String app, String page, String pkg) { this.app = app; this.page = page; this.pkg = pkg; }
    }

    static final class LookupOutcome {
        final String app, query, pkg;
        final List<String> matches;
        LookupOutcome(String app, String query, String pkg, List<String> matches) {
            this.app = app; this.query = query; this.pkg = pkg; this.matches = matches;
        }
    }

    private boolean isCurrent(int gen) {
        return !closed && gen == generation && HarnessService.live == panel;
    }

    private boolean consentCurrent(GoCredential.Binding bound) {
        return bound != null && GoCredential.current(Hybrid.prefs(service), bound)
            && Hybrid.visualAllowed(service);
    }

    private boolean currentWindow() {
        return frame != null && screenBinding != null && screenBinding.matches(frame)
            && !screenBinding.expired(now()) && frame.window.equals(ScreenCapture.activeWindow(service))
            && ScreenCapture.unsafeWindow(service, frame.window) == null;
    }

    // A late provider reply must not open an app, display an answer or retry a
    // request after a content change in the same window.
    private void verifySource(int gen, Runnable next) {
        if (!isCurrent(gen)) return;
        final ScreenFrame source = frame;
        final ScreenBinding anchors = screenBinding;
        final GoCredential.Binding provider = binding;
        reads.execute(() -> {
            ScreenCapture.Recheck fresh;
            try {
                fresh = gen == generation && consentCurrent(provider)
                    ? ScreenCapture.recheck(service, source, anchors, now()) : null;
            } catch (RuntimeException error) { fresh = null; }
            final ScreenCapture.Recheck result = fresh;
            ui.post(() -> {
                if (!isCurrent(gen)) return;
                if (!consentCurrent(provider)) { abort("Provider settings changed. Ask again."); return; }
                if (result == null || result.status == ScreenCapture.Status.CONTENT_CHANGED
                    || result.status == ScreenCapture.Status.STALE || !currentWindow()) {
                    abort("The screen changed. Ask again.");
                    return;
                }
                frame = result.frame;
                screenBinding = result.binding;
                next.run();
            });
        });
    }

    private VisualSurface.Listener listener() {
        if (surfaceListener == null) surfaceListener = new VisualSurface.Listener() {
            public void onDismissRequested() { dismissFromSurface(); }
            public void onChoice(int index, String id) { VisualSession.this.onChoice(index, id); }
            public void onVoiceRequested() { listenByVoice(); }
        };
        return surfaceListener;
    }

    private boolean showSurface(VisualPlan plan, ScreenFrame f, ScreenBinding b) {
        if (!surface.show(plan, f, b, listener())) return false;
        surfaceHidden = false;
        return true;
    }

    private boolean renderSurface(VisualPlan plan, ScreenFrame f, ScreenBinding b) {
        if (surface.isShown()) return surface.update(plan, f, b);
        return showSurface(plan, f, b);
    }

    /** Hide the overlay while the floating input/voice card needs the screen; state stays local. */
    void hideForInput() {
        if (closed || surfaceHidden || !surface.isShown()) return;
        surface.dismiss();
        surfaceHidden = true;
    }

    /** Restore a temporarily hidden overlay after cancelling typing/listening. */
    void onInputCancelled() {
        if (closed || pending() || !surfaceHidden || activePlan == null || frame == null || screenBinding == null) return;
        final VisualPlan hidden = activePlan;
        verifySource(generation, () -> {
            if (!surfaceHidden || activePlan != hidden) return;
            if (!showSurface(hidden, frame, screenBinding)) abort("I couldn’t show that again.");
        });
    }

    // ------------------------------------------------------------------ routing

    void route(String request, boolean spoken) {
        if (closed || request == null) return;
        String text = request.trim();
        if (text.isEmpty()) return;
        if (!Hybrid.enabled(service)) {
            panel.sessionIdle("Enable DeepSeek in Pocket Live first.");
            return;
        }
        // A narrow read-only request may be phrased as a question rather than an action.
        if (text.matches("(?i)^how (?:do|can) i get past this page[?!.]?$"))
            text = "Explain this screen and point out the available next steps.";
        if (RecentTurns.correction(text) && panel.continuingChat(text)) {
            panel.legacyCloud(text,spoken);return;
        }
        if (!Hybrid.allowed(text)) {
            panel.sessionIdle("Rephrase without private codes or conflicting instructions.");
            return;
        }
        GoCredential.Binding b = GoCredential.binding(Hybrid.prefs(service));
        boolean visualIntent = VisualPlanner.screenDependent(text) || hasContextualFollowUp(text);
        if(RecentTurns.followUp(text)){
            String source=panel.conversationScope(b,ScreenCapture.activeWindow(service));
            if(panel.recent.visual(source,now()))visualIntent=true;
            else if(!panel.recent.read(source,"",now()).isEmpty()
                    && text.matches("(?i)(?:explain (?:that|this)|which one|what does it say|summari[sz]e this)[.!?]?"))
                visualIntent=false;
        }
        boolean screenAllowed = b != null && Hybrid.visualAllowed(service);
        if (!visualIntent) {
            panel.legacyCloud(text, spoken);
            return;
        }
        if (!screenAllowed) {
            // No screen material, not even cached labels, leaves the device without opt-in.
            panel.sessionIdle("Screen context is off. Turn on screen text in DeepSeek settings to let me look at this app.");
            return;
        }
        startVisualTurn(text, spoken, b);
    }

    /**
     * Screen-dependent semantic requests go to the visual planner before the
     * local literal-action model; literal commands ("Point to Wi-Fi", "Open
     * Clock", "Read this screen") stay on the fast local/offline paths.
     */
    boolean routeEarly(String raw, boolean spoken) {
        if (closed) return false;
        String request = Hybrid.strip(raw == null ? "" : raw);
        if (request.isEmpty() || !Hybrid.enabled(service) || !VisualPlanner.screenDependent(request)) return false;
        if (request.toLowerCase(Locale.ROOT).startsWith("preview ")) return false;
        if (literalLocal(request) && !request.matches("(?i).*\\b(?:icons?|unlabeled|unlabelled|screenshot)\\b.*")) return false;
        route(request, spoken);
        return true;
    }

    private static boolean literalLocal(String request) {
        String lower = request.trim().toLowerCase(Locale.ROOT);
        boolean semantic = lower.matches(".*\\b(better|worse|cheaper|cheapest|best|worst|value|deal|saving|savings|"
            + "total|totals|per litre|per liter|unit price|compare|comparison|chart|graph|bar|timeline|highlight|arrow|"
            + "annotat\\w*|which|visible|row|rows|option|options|first|second|third|last|other)\\b.*");
        if (lower.matches("^(point to|show me where|where is|where\u2019s|where's|highlight) .+") && !semantic) return true;
        if (lower.matches("^(open|launch|start|tap|click|press|select|choose|scroll|swipe|go|type|search|find|read) .+") && !semantic) return true;
        return false;
    }

    private boolean sameSelectionSource(ScreenFrame source) {
        return source != null && source.digest.equals(selectedDigest) && selectionProvider != null
            && source.provider.equals(selectionProvider.provider)
            && source.consentRevision == selectionProvider.consentRevision;
    }

    private boolean hasContextualFollowUp(String request) {
        if (selectedEvidence.isEmpty() || now() >= contextUntil) return false;
        return request.matches("(?is).*\\b(draft|email|e-?mail|write|send|reply|compose|use|with|that|selected|chosen|it)\\b.*");
    }

    private void startVisualTurn(String request, boolean spoken, GoCredential.Binding bound) {
        int gen = ++generation;
        cancelTransport();
        ui.removeCallbacksAndMessages(null);
        resetTurnState(false);
        surface.dismiss();
        stopSpeech();
        turnRequest = request;
        spokenTurn = spoken;
        binding = bound;
        sessionId = UUID.randomUUID().toString();
        workDeadline = now() + WORK_LIMIT_MS;
        relayoutUsed = false;
        rounds = 0;
        stepLog.clear();
        lastLookupMatches = Collections.emptyList();
        proof.reset();
        working = true;
        pendingPlan = null;
        pendingFrame = null;
        pendingBinding = null;
        panel.sessionPrepare(spoken);
        panel.sessionWorking(request, "Reading screen");
        final String turnId = "t" + gen + "-" + Long.toHexString(System.nanoTime());
        final GoCredential.Binding requestBinding = bound;
        reads.execute(() -> {
            String origin = "";
            String unsafe = "unavailable";
            ScreenCapture.Capture captured = ScreenCapture.fail("unavailable");
            try {
                origin = ScreenCapture.activeWindow(service);
                unsafe = origin.isEmpty() ? "no_window" : ScreenCapture.unsafeWindow(service, origin);
                if (!origin.isEmpty() && unsafe == null) {
                    captured = ScreenCapture.capture(service, origin, turnId, requestBinding.provider,
                        requestBinding.consentRevision, now());
                } else {
                    captured = ScreenCapture.fail(origin.isEmpty() ? "no_window" : unsafe);
                }
            } catch (RuntimeException failure) {
                captured = ScreenCapture.fail("unavailable");
            }
            final String resolvedOrigin = origin;
            final String resolvedUnsafe = unsafe;
            final ScreenCapture.Capture result = captured;
            ui.post(() -> { if (isCurrent(gen)) onCaptured(gen, resolvedOrigin, resolvedUnsafe, result); });
        });
    }

    private void onCaptured(int gen, String origin, String unsafe, ScreenCapture.Capture capture) {
        if (!isCurrent(gen) || !requestPendingOrIdle(gen)) return;
        if (origin.isEmpty() || unsafe != null) {
            generation++;
            resetTurnState(false);
            if ("protected_prompt".equals(unsafe) || "locked".equals(unsafe)) {
                panel.sessionIdle("Unlock and finish any Android prompt first. Nothing was shared.");
            } else if ("own_app".equals(unsafe)) {
                panel.sessionIdle("Open another app first, then ask again.");
            } else {
                panel.sessionIdle("Open an unlocked app first. Nothing was shared.");
            }
            return;
        }
        originWindow = origin;
        if (!capture.ok()) {
            String failure = capture.failure == null ? "" : capture.failure;
            if (failure.matches("protected_prompt|login|password_field|credentials|otp|payment|locked")) {
                fail("This screen looks private. Nothing was shared.");
            } else if (failure.equals("empty_screen")) {
                fail("No readable labels on this screen.");
            } else {
                fail("Open an app screen first. Nothing was shared.");
            }
            return;
        }
        frame = capture.frame;
        screenBinding = capture.binding;
        if (!selectedEvidence.isEmpty() && (!hasContextualFollowUp(turnRequest)
                || !sameSelectionSource(frame))) {
            boolean needed = hasContextualFollowUp(turnRequest) && VisualPlanner.askedForDraft(turnRequest);
            clearContext();
            if (needed) { fail("The selected item changed. Choose it again."); return; }
        }
        sendRound(gen, null);
    }

    private boolean requestPendingOrIdle(int gen) {
        return !closed && gen == generation && binding != null && frame == null && !requestPending;
    }

    // ------------------------------------------------------------------ provider round

    private void sendRound(final int gen, String correction) {
        if (!isCurrent(gen)) return;
        if (requestPending) return;
        if (rounds >= MAX_ROUNDS) { fail("I couldn’t verify that plan."); return; }
        if (now() >= workDeadline) { fail("That took too long. Ask again."); return; }
        if (frame == null || screenBinding == null) { fail("Screen unavailable. Try again."); return; }
        if (!consentCurrent(binding)) { abort("Provider settings changed. Ask again."); return; }
        if (!currentWindow()) { abort("The screen changed. Ask again."); return; }
        rounds++;
        requestPending = true;
        panel.sessionWorking(turnRequest, correction == null ? "Asking DeepSeek" : "Updating plan");
        final int round = rounds;
        final String session = sessionId;
        final GoCredential.Binding requestBinding = binding;
        final ScreenFrame requestFrame = frame;
        final JSONObject input;
        final String prompt;
        try {
            if (systemPrompt == null) systemPrompt = VisualGateway.systemPrompt(service);
            prompt = systemPrompt;
            input = VisualGateway.input(turnRequest, requestFrame, contextJson(), correction,
                catalog.promptToolListFor(grantedPermissions(), turnRequest));
        } catch (Exception setupFailure) {
            fail("DeepSeek prompt unavailable.");
            return;
        }
        if (input.toString().length() > VisualGateway.MAX_INPUT_CHARS + 1200) {
            fail("That request is too large.");
            return;
        }
        final VisualGateway.Transport transport = injectedTransport != null ? injectedTransport : new VisualGateway.HttpTransport(service, requestFrame, screenBinding);
        if (round == 1 && transport instanceof VisualGateway.HttpTransport && screenBinding.imageSafe)
            ((VisualGateway.HttpTransport)transport).allowFirstImage();
        activeTransport = transport;
        final Runnable timeout = () -> {
            if (closed || gen != generation || !requestPending || rounds != round) return;
            requestPending = false;
            generation++;
            cancelTransport();
            surface.dismiss();
            resetTurnState(false);
            panel.sessionIdle("DeepSeek timed out. Try again.");
        };
        ui.postDelayed(timeout, Math.min(REQUEST_TIMEOUT_MS, Math.max(1, workDeadline - now())));
        cloud.execute(() -> {
            String reply = null;
            Exception failure = null;
            try {
                if (gen != generation || !consentCurrent(requestBinding)) throw new InterruptedException();
                reply = transport.complete(service, session, requestBinding, prompt, input);
            } catch (Exception error) {
                failure = error;
            }
            final String text = reply;
            final Exception error = failure;
            ui.post(() -> {
                ui.removeCallbacks(timeout);
                if (!isCurrent(gen) || !requestPending || rounds != round) return;
                requestPending = false;
                onReply(gen, round, text, error);
            });
        });
    }

    private void onReply(int gen, int round, String reply, Exception error) {
        if (!isCurrent(gen)) return;
        SharedPreferences prefs = Hybrid.prefs(service);
        if (binding == null || !GoCredential.current(prefs, binding) || !Hybrid.visualAllowed(service)) {
            fail("Provider settings changed. Ask again.");
            return;
        }
        if (error != null) {
            if (error instanceof VisualGateway.SourceChanged) { abort("The screen changed. Ask again."); return; }
            if (error instanceof java.net.SocketTimeoutException) { fail("DeepSeek timed out. Try again."); return; }
            if (error instanceof InterruptedException || error instanceof java.io.InterruptedIOException) {
                fail("DeepSeek was interrupted. Try again."); return;
            }
            if (error instanceof SecurityException || error instanceof ProviderErrors.Status) { fail(ProviderErrors.message(error)); return; }
            if (error instanceof GoGateway.Busy) { fail("DeepSeek is rate limited. Try again later."); return; }
            if (error instanceof org.json.JSONException) { invalid(gen, round, new VisualPlanner.Failure(VisualPlanner.Code.MALFORMED, "envelope")); return; }
            fail("DeepSeek unavailable. Try again.");
            return;
        }
        if (reply == null) { invalid(gen, round, new VisualPlanner.Failure(VisualPlanner.Code.MALFORMED, "empty")); return; }
        String tool;
        try {
            tool = VisualPlanner.toolOf(reply);
        } catch (VisualPlanner.Failure failure) {
            invalid(gen, round, failure);
            return;
        }
        if (tool.equals("visual")) {
            VisualPlanner.Outcome outcome = VisualPlanner.validate(reply, frame);
            if (!outcome.ok()) { invalid(gen, round, outcome.failure); return; }
            if (outcome.plan.dismiss) { handleDismissReply(gen, round); return; }
            renderPlan(gen, outcome.plan);
            return;
        }
        if (tool.equals("dismiss")) {
            VisualPlanner.Outcome outcome = VisualPlanner.validate(reply, frame);
            if (!outcome.ok()) { invalid(gen, round, outcome.failure); return; }
            handleDismissReply(gen, round);
            return;
        }
        if (tool.equals("answer") || tool.equals("draft") || tool.equals("lookup") || tool.equals("navigate")) {
            Map<String, Object> args;
            try {
                args = VisualPlanner.replyArgs(reply);
            } catch (VisualPlanner.Failure failure) {
                invalid(gen, round, failure);
                return;
            }
            if (tool.equals("draft")) handleToolReply(gen, round, tool, args);
            else verifySource(gen, () -> handleToolReply(gen, round, tool, args));
            return;
        }
        invalid(gen, round, new VisualPlanner.Failure(VisualPlanner.Code.UNSUPPORTED, "tool"));
    }

    private void handleDismissReply(int gen, int round) {
        if (!isCurrent(gen)) return;
        ToolResult result = invokeTool("dismiss", Collections.<String, Object>emptyMap(), true);
        if (!result.ok()) { handleToolFailure(gen, round, "dismiss", result); return; }
        recall.clear();
        clearContext();
        generation++;
        ui.removeCallbacks(choiceExpiry);
        resetTurnState(false);
        panel.sessionIdle("");
    }

    private void handleToolReply(int gen, int round, String tool, Map<String, Object> args) {
        if (!isCurrent(gen)) return;
        if (tool.equals("draft") && !VisualPlanner.askedForDraft(turnRequest)) {
            invalid(gen, round, new VisualPlanner.Failure(VisualPlanner.Code.MALFORMED, "draft_not_requested"));
            return;
        }
        boolean precondition = binding != null && frame != null && screenBinding != null;
        ToolResult result = invokeTool(tool, args, precondition);
        if (result.status == ToolResult.Status.INVALID) {
            invalid(gen, round, new VisualPlanner.Failure(VisualPlanner.Code.MALFORMED, result.failureReason));
            return;
        }
        if (!result.ok()) {
            handleToolFailure(gen, round, tool, result);
            return;
        }
        switch (tool) {
            case "answer": {
                rememberReply(((LiveReply)result.outcome).body);
                generation++;
                resetTurnState(false);
                panel.sessionPresent((LiveReply) result.outcome);
                return;
            }
            case "draft": {
                DraftOutcome draft = (DraftOutcome) result.outcome;
                openDraft(gen, draft.subject, draft.body);
                return;
            }
            case "navigate": {
                startNavigateStep(gen, result.outcome == null ? null : (NavigationOutcome) result.outcome);
                return;
            }
            case "lookup": {
                startLookupStep(gen, result.outcome == null ? null : (LookupOutcome) result.outcome);
                return;
            }
            default:
                fail("I couldn’t verify that plan.");
        }
    }

    private void handleToolFailure(int gen, int round, String tool, ToolResult result) {
        String reason = result.failureReason == null ? "" : result.failureReason;
        if (tool.equals("draft")) {
            if (reason.contains("draft_not_requested") || reason.contains("goal_scope") || reason.contains("permission_denied")
                || reason.startsWith("precondition:")) {
                invalid(gen, round, new VisualPlanner.Failure(VisualPlanner.Code.UNSUPPORTED, "draft_not_requested"));
                return;
            }
            fail("I couldn’t verify that draft.");
            return;
        }
        if (tool.equals("navigate")) {
            if (reason.contains("app_unavailable")) { fail("App unavailable."); return; }
            if (reason.contains("IllegalArgumentException")) { fail("Use the app and page names from your request."); return; }
            fail("I couldn’t open that app.");
            return;
        }
        if (tool.equals("lookup")) {
            if (reason.contains("no_match")) { fail("I couldn’t find that on this screen."); return; }
            if (reason.contains("app_not_open")) { fail("Open " + (frame == null ? "that app" : "that app") + " first."); return; }
            fail("I couldn’t search that screen.");
            return;
        }
        fail("I couldn’t verify that plan.");
    }

    // ------------------------------------------------------------------ unified tool host

    private ToolResult invokeTool(String name, Map<String, Object> args, boolean precondition) {
        return catalog.invoke(name, args, grantedPermissions(), toolHost(), precondition, turnRequest);
    }

    private ToolCatalog.Host toolHost() {
        return new ToolCatalog.Host() {
            public Object run(ToolCatalog.Call call) throws Exception { return executeTool(call); }
            public boolean verify(ToolCatalog.Call call, Object outcome) throws Exception { return verifyTool(call, outcome); }
            public List<String> evidence(ToolCatalog.Call call, Object outcome) { return evidenceFor(call, outcome); }
        };
    }

    private static void requireLiteral(String request, String phrase, String label) {
        if (request == null || phrase == null || phrase.trim().isEmpty()) throw new IllegalArgumentException(label);
        Pattern p = Pattern.compile("(?i)(?<![\\w.])" + Pattern.quote(phrase) + "(?!\\w)");
        if (!p.matcher(request).find()) throw new IllegalArgumentException(label);
    }

    private Object executeTool(ToolCatalog.Call call) throws Exception {
        String name = call.tool.name;
        if (name.equals("visual")) {
            if (pendingPlan == null || pendingFrame == null || pendingBinding == null)
                throw new IllegalStateException("no_plan");
            return showSurface(pendingPlan, pendingFrame, pendingBinding);
        }
        if (name.equals("answer")) {
            String text = call.str("text");
            if (text == null || text.matches("(?s).*\\p{C}.*")) throw new IllegalArgumentException("text");
            return new LiveReply("DeepSeek", "Answer", text, -1);
        }
        if (name.equals("draft")) {
            String subject = call.str("subject"), body = call.str("body");
            if (subject == null || body == null || subject.matches("(?s).*\\p{C}.*") || body.matches("(?s).*\\p{C}.*"))
                throw new IllegalArgumentException("draft");
            return new DraftOutcome(subject, body);
        }
        if (name.equals("dismiss")) {
            surface.dismiss();
            surfaceHidden = false;
            activePlan = null;
            return Boolean.TRUE;
        }
        if (name.equals("navigate")) {
            String app = call.str("app"), page = call.str("page");
            requireLiteral(turnRequest, app, "app");
            requireLiteral(turnRequest, page, "page");
            if (!LiveRules.allowed("open " + app, 0)) throw new IllegalArgumentException("app");
            if (page.matches("(?i).*\\b(then|or|tap|click|press|type|navigate|open|also|toggle|launch|switch|start|enable|disable)\\b.*")
                || !RowQuery.safe(page)) throw new IllegalArgumentException("page");
            String pkg = Offline.resolve(service, app);
            if (pkg == null || pkg.equals(service.getPackageName())) throw new IllegalStateException("app_unavailable");
            return new NavigationOutcome(app, page, pkg);
        }
        if (name.equals("lookup")) {
            String app = call.str("app"), query = call.str("query");
            requireLiteral(turnRequest, app, "app");
            requireLiteral(turnRequest, query, "query");
            if (query.matches(".*\\p{C}.*")) throw new IllegalArgumentException("query");
            String pkg = Offline.resolve(service, app);
            if (pkg == null || pkg.equals(service.getPackageName())) throw new IllegalStateException("app_unavailable");
            if (frame == null || !ScreenCapture.packageOf(frame.window).equals(pkg))
                throw new IllegalStateException("app_not_open");
            List<String> matches = new ArrayList<>();
            String needle = query.toLowerCase(Locale.ROOT);
            for (ScreenFrame.Item item : frame.items) {
                if (item.label.toLowerCase(Locale.ROOT).contains(needle)) matches.add(item.id + "=" + item.label);
            }
            if (matches.isEmpty()) throw new IllegalStateException("no_match");
            return new LookupOutcome(app, query, pkg, matches);
        }
        throw new UnsupportedOperationException(name);
    }

    private boolean verifyTool(ToolCatalog.Call call, Object outcome) {
        String name = call.tool.name;
        if (name.equals("visual")) {
            return Boolean.TRUE.equals(outcome) && surface.isShown()
                && pendingBinding != null && surface.shownWindow().equals(pendingBinding.window);
        }
        if (name.equals("answer")) {
            if (!(outcome instanceof LiveReply)) return false;
            LiveReply reply = (LiveReply) outcome;
            return reply.body != null && !reply.body.isEmpty() && reply.body.equals(call.str("text"));
        }
        if (name.equals("draft")) {
            return outcome instanceof DraftOutcome
                && ((DraftOutcome) outcome).subject.equals(call.str("subject"))
                && ((DraftOutcome) outcome).body.equals(call.str("body"));
        }
        if (name.equals("dismiss")) return Boolean.TRUE.equals(outcome) && !surface.isShown() && activePlan == null;
        if (name.equals("navigate")) {
            return outcome instanceof NavigationOutcome
                && !((NavigationOutcome) outcome).pkg.equals(service.getPackageName());
        }
        if (name.equals("lookup")) {
            return outcome instanceof LookupOutcome && !((LookupOutcome) outcome).matches.isEmpty();
        }
        return outcome != null;
    }

    private List<String> evidenceFor(ToolCatalog.Call call, Object outcome) {
        String name = call.tool.name;
        List<String> refs = new ArrayList<>();
        if (name.equals("visual") && pendingBinding != null) {
            refs.add("surface:" + pendingBinding.window);
            if (pendingFrame != null) refs.add("frame:" + pendingFrame.digest);
        } else if (name.equals("answer")) {
            refs.add("panel:answer");
        } else if (name.equals("draft")) {
            refs.add("draft:review");
        } else if (name.equals("dismiss")) {
            refs.add("surface:dismissed");
        } else if (name.equals("navigate") && outcome instanceof NavigationOutcome) {
            refs.add("app:" + ((NavigationOutcome) outcome).pkg);
        } else if (name.equals("lookup") && outcome instanceof LookupOutcome) {
            for (String match : ((LookupOutcome) outcome).matches) refs.add("match:" + match);
        }
        return refs;
    }

    // ------------------------------------------------------------------ multi-step loop

    private void startNavigateStep(int gen, NavigationOutcome nav) {
        if (!isCurrent(gen)) return;
        if (nav == null) { fail("I couldn’t open that app."); return; }
        if (!proof.reserve("navigate", nav.pkg, nav.page)) { fail("That step already ran. Ask again."); return; }
        if (rounds >= MAX_ROUNDS || now() >= workDeadline) { fail("Step limit reached. Ask again."); return; }
        if (!currentWindow() || !consentCurrent(binding)) { abort("The screen changed. Ask again."); return; }
        String active = ScreenCapture.activeWindow(service);
        boolean already = active.startsWith(nav.pkg + " / ");
        if (!already) {
            Intent launch;
            try { launch = service.getPackageManager().getLaunchIntentForPackage(nav.pkg); }
            catch (RuntimeException failure) { launch = null; }
            if (launch == null) { fail("App unavailable."); return; }
            try { service.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (RuntimeException failure) { fail("I couldn’t open " + nav.app + "."); return; }
            panel.sessionWorking(turnRequest, "Opening " + nav.app);
            awaitAppWindow(gen, nav, 0);
        } else {
            reobserveAndContinue(gen, nav, null);
        }
    }

    private void awaitAppWindow(int gen, NavigationOutcome nav, int attempt) {
        if (!isCurrent(gen)) return;
        if (!consentCurrent(binding)) { abort("Provider settings changed. Ask again."); return; }
        String active = ScreenCapture.activeWindow(service);
        if (active.startsWith(nav.pkg + " / ")) { reobserveAndContinue(gen, nav, null); return; }
        if (attempt >= 22 || now() >= workDeadline) { fail("I couldn’t open " + nav.app + "."); return; }
        ui.postDelayed(() -> awaitAppWindow(gen, nav, attempt + 1), 120);
    }

    private void startLookupStep(int gen, LookupOutcome lookup) {
        if (!isCurrent(gen)) return;
        if (lookup == null) { fail("I couldn’t search that screen."); return; }
        if (!proof.reserve("lookup", lookup.pkg, lookup.query)) { fail("That step already ran. Ask again."); return; }
        panel.sessionWorking(turnRequest, "Checking " + lookup.app);
        reobserveAndContinue(gen, null, lookup);
    }

    private void reobserveAndContinue(int gen, NavigationOutcome nav, LookupOutcome lookup) {
        if (!isCurrent(gen)) return;
        final String pkg = nav == null ? lookup.pkg : nav.pkg;
        final GoCredential.Binding bound = binding;
        final String turnId = "s" + gen + "-" + Long.toHexString(System.nanoTime());
        reads.execute(() -> {
            ScreenFrame previous = null;
            ScreenCapture.Capture result = ScreenCapture.fail("unstable");
            for (int attempt = 0; attempt < 8; attempt++) {
                if (attempt > 0) {
                    try { Thread.sleep(140); } catch (InterruptedException interrupted) { return; }
                }
                if (gen != generation) return;
                if (!consentCurrent(bound)) { result = ScreenCapture.fail("provider"); break; }
                String window = ScreenCapture.activeWindow(service);
                if (window.isEmpty()) { previous = null; continue; }
                if (!window.startsWith(pkg + " / ")) { result = ScreenCapture.fail("window_changed"); break; }
                ScreenCapture.Capture current = ScreenCapture.capture(service, window, turnId,
                    bound.provider, bound.consentRevision, now());
                if (!current.ok()) {
                    previous = null;
                    result = current;
                    if (!"empty_screen".equals(current.failure) && !"unavailable".equals(current.failure)) break;
                    continue;
                }
                // Require consecutive matching captures. Never fall back to a prior
                // readable frame after a password prompt, app switch or unstable load.
                if (ExecutionProof.stable(previous, current.frame)) { result = current; break; }
                previous = current.frame;
                result = ScreenCapture.fail("unstable");
            }
            final ScreenCapture.Capture stable = result;
            ui.post(() -> onStepCaptured(gen, nav, lookup, stable));
        });
    }

    private void onStepCaptured(int gen, NavigationOutcome nav, LookupOutcome lookup, ScreenCapture.Capture capture) {
        if (!isCurrent(gen)) return;
        if (!consentCurrent(binding)) { abort("Provider settings changed. Ask again."); return; }
        if (!capture.ok()) {
            String failure = capture.failure == null ? "" : capture.failure;
            if (failure.matches("protected_prompt|login|password_field|credentials|otp|payment|locked"))
                abort("The next screen looks private. I stopped before sharing it.");
            else if (failure.equals("empty_screen")) abort("No readable labels on that screen.");
            else abort("The screen changed. Ask again.");
            return;
        }
        ScreenFrame fresh = capture.frame;
        if (!fresh.window.equals(ScreenCapture.activeWindow(service))) { abort("The screen changed. Ask again."); return; }
        if (lookup != null) {
            if (!ExecutionProof.sameSource(frame, fresh)) { abort("The screen changed. Ask again."); return; }
            lastLookupMatches = ExecutionProof.matches(fresh, lookup.query);
            if (lastLookupMatches.isEmpty()) { abort("That item is no longer visible. Ask again."); return; }
            stepLog.add("looked up " + lookup.query + " in " + lookup.app);
        } else {
            lastLookupMatches = Collections.emptyList();
            stepLog.add(ExecutionProof.opened(nav.app, nav.page, fresh));
        }
        if (!sameSelectionSource(fresh)) clearSelection();
        originWindow = fresh.window;
        frame = fresh;
        screenBinding = capture.binding;
        sendRound(gen, null);
    }

    private void invalid(int gen, int round, VisualPlanner.Failure failure) {
        if (!isCurrent(gen)) return;
        if ("ambiguous_duration".equals(failure.detail) || "ambiguous_time".equals(failure.detail)) {
            fail(messageFor(failure));
            return;
        }
        // One correction is allowed for invalid model output and counts as a round.
        if (rounds < MAX_ROUNDS && now() < workDeadline && proof.allowCorrection()) {
            verifySource(gen, () -> sendRound(gen, failure.code + ":" + failure.detail));
            return;
        }
        fail(messageFor(failure));
    }

    private static String messageFor(VisualPlanner.Failure failure) {
        switch (failure.code) {
            case MISSING_EVIDENCE:
                if (failure.detail.matches("ambiguous_duration|ambiguous_time"))
                    return "I see more than one possible time. Which time or range should I use?";
                if (failure.detail.contains("mixed_currency")) return "Those prices use different currencies, so I can’t compare them.";
                if (failure.detail.contains("screen_frame")) return "I couldn’t read the screen. Try again.";
                if (failure.detail.matches("missing_price|missing_volume|ambiguous_price|ambiguous_volume|invalid_price|invalid_volume"))
                    return "I need a clear price and volume for each item to compare.";
                return "I need more visible detail to do that.";
            case STALE_SNAPSHOT:
                return "The screen changed. Ask again.";
            case UNSUPPORTED:
                return "That visual isn’t supported.";
            case PERMISSION_DENIED:
                return "Permission is needed for that.";
            case LIMIT:
                return "That request is too large.";
            default:
                return "I couldn’t verify that plan.";
        }
    }

    // ------------------------------------------------------------------ render with verification

    private void renderPlan(final int gen, final VisualPlan plan) {
        if (!isCurrent(gen)) return;
        panel.sessionWorking(turnRequest, "Checking screen");
        final ScreenFrame requestFrame = frame;
        final ScreenBinding requestBinding = screenBinding;
        final GoCredential.Binding requestProvider = binding;
        reads.execute(() -> {
            ScreenCapture.Recheck recheck;
            try {
                SharedPreferences prefs = Hybrid.prefs(service);
                boolean eligible = requestProvider != null && GoCredential.current(prefs, requestProvider)
                    && Hybrid.visualAllowed(service) && requestFrame.window.equals(ScreenCapture.activeWindow(service));
                recheck = eligible ? ScreenCapture.recheck(service, requestFrame, requestBinding, now())
                    : new ScreenCapture.Recheck(ScreenCapture.Status.STALE, null, null, "provider_or_window");
            } catch (RuntimeException failure) {
                recheck = new ScreenCapture.Recheck(ScreenCapture.Status.STALE, null, null, "unavailable");
            }
            final ScreenCapture.Recheck result = recheck;
            ui.post(() -> { if (isCurrent(gen)) afterRenderRecheck(gen, plan, result); });
        });
    }

    private void afterRenderRecheck(int gen, VisualPlan plan, ScreenCapture.Recheck recheck) {
        if (!isCurrent(gen)) return;
        switch (recheck.status) {
            case SAME:
                frame = recheck.frame;
                screenBinding = recheck.binding;
                showValidated(gen, plan);
                return;
            case LAYOUT_CHANGED:
                if (relayoutUsed) { fail("The screen kept moving. Ask again."); return; }
                relayoutUsed = true;
                frame = recheck.frame;
                screenBinding = recheck.binding;
                showValidated(gen, plan);
                return;
            case CONTENT_CHANGED:
                fail("The screen changed. Ask again.");
                return;
            default:
                fail("The screen changed. Ask again.");
        }
    }

    private Set<String> grantedPermissions() {
        Set<String> granted = new HashSet<>();
        if (Hybrid.enabled(service)) granted.add(ToolCatalog.PERM_PROVIDER);
        if (HarnessService.isEnabled()) granted.add(ToolCatalog.PERM_ACCESSIBILITY);
        if (!service.getSystemService(android.app.KeyguardManager.class).isKeyguardLocked()) granted.add(ToolCatalog.PERM_UNLOCKED);
        if (Hybrid.visualAllowed(service)) granted.add(ToolCatalog.PERM_SCREEN_CONTEXT);
        if (VisualPlanner.askedForDraft(turnRequest)) granted.add(ToolCatalog.PERM_DRAFT_REVIEW);
        return granted;
    }

    private void showValidated(final int gen, final VisualPlan plan) {
        if (!isCurrent(gen)) return;
        if (!consentCurrent(binding) || !currentWindow()
            || !originWindow.equals(screenBinding == null ? "" : screenBinding.window)
            || service.getSystemService(android.app.KeyguardManager.class).isKeyguardLocked()) {
            fail("The screen changed. Ask again.");
            return;
        }
        if (rounds == 1 && !relayoutUsed && plan.arrow() != null && plan.parts.size() == 1) {
            ScreenBinding.Anchor target = screenBinding.navigationTarget(turnRequest, plan.arrow().id);
            if (target != null) {
                boolean clicked = panel.activateNavigation(originWindow, target);
                abort(clicked ? "Tapped " + target.targetLabel : "Control changed. Ask again.");
                return;
            }
        }
        final ScreenBinding verifiedBinding = screenBinding;
        pendingPlan = plan;
        pendingFrame = frame;
        pendingBinding = verifiedBinding;
        ToolResult result;
        try {
            result = invokeTool("visual", Collections.<String, Object>singletonMap("kind", "visual"), true);
        } finally {
            pendingPlan = null;
            pendingFrame = null;
            pendingBinding = null;
        }
        if (!result.ok() || !surface.isShown()) {
            fail("I couldn’t show that safely.");
            return;
        }
        activePlan = plan;
        if(plan.question()==null)rememberReply(plan.summary);
        working = false;
        requestPending = false;
        currentBasis = plan.compare() != null ? plan.compare().basis : "";
        panel.sessionCompact("");
        if (plan.question() != null) {
            awaitingChoice = true;
            choiceDeadline = now() + CHOICE_TTL_MS;
            ui.postDelayed(choiceExpiry, CHOICE_TTL_MS + 40);
        } else {
            awaitingChoice = false;
        }
        speak(plan.summary);
    }

    private final Runnable choiceExpiry = new Runnable() {
        public void run() {
            if (closed || !awaitingChoice) return;
            if (now() < choiceDeadline) { ui.postDelayed(this, Math.max(40, choiceDeadline - now() + 20)); return; }
            awaitingChoice = false;
            int gen = ++generation;
            surface.dismiss();
            activePlan = null;
            frame = null;
            screenBinding = null;
            panel.sessionIdle("The choices expired. Ask again.");
        }
    };

    // ------------------------------------------------------------------ choice resolution

    void onChoice(final int index, final String id) {
        if (closed || !awaitingChoice || activePlan == null || activePlan.question() == null) return;
        if (now() >= choiceDeadline) {
            awaitingChoice = false;
            generation++;
            surface.dismiss();
            activePlan = null;
            panel.sessionIdle("The choices expired. Ask again.");
            return;
        }
        final VisualPlan.Question question = activePlan.question();
        if (index < 0 || index >= question.choices.size() || !question.choices.get(index).id.equals(id)) return;
        final int gen = generation;
        final GoCredential.Binding bound = binding;
        if (bound == null || !GoCredential.current(Hybrid.prefs(service), bound) || !Hybrid.visualAllowed(service)) {
            abort("Screen context changed. Ask again.");
            return;
        }
        final ScreenFrame requestFrame = frame;
        final ScreenBinding requestBinding = screenBinding;
        reads.execute(() -> {
            ScreenCapture.Recheck recheck;
            try {
                boolean sameWindow = requestFrame.window.equals(ScreenCapture.activeWindow(service));
                recheck = sameWindow ? ScreenCapture.recheck(service, requestFrame, requestBinding, now())
                    : new ScreenCapture.Recheck(ScreenCapture.Status.STALE, null, null, "window");
            } catch (RuntimeException failure) {
                recheck = new ScreenCapture.Recheck(ScreenCapture.Status.STALE, null, null, "unavailable");
            }
            final ScreenCapture.Recheck result = recheck;
            ui.post(() -> { if (isCurrent(gen) && awaitingChoice) confirmChoice(gen, index, id, result); });
        });
    }

    private void confirmChoice(int gen, int index, String id, ScreenCapture.Recheck recheck) {
        if (!isCurrent(gen) || !awaitingChoice) return;
        if (!consentCurrent(binding) || !currentWindow() || now() >= choiceDeadline) {
            abort("The choices changed. Ask again.");
            return;
        }
        if (recheck.status == ScreenCapture.Status.STALE || recheck.status == ScreenCapture.Status.CONTENT_CHANGED) {
            awaitingChoice = false;
            abort("The choices moved. Ask again.");
            return;
        }
        if (recheck.status == ScreenCapture.Status.LAYOUT_CHANGED) {
            if (relayoutUsed) { awaitingChoice = false; abort("The choices moved. Ask again."); return; }
            relayoutUsed = true;
            frame = recheck.frame;
            screenBinding = recheck.binding;
        } else if (recheck.status == ScreenCapture.Status.SAME) {
            // Keep verified semantics; anchors are identical.
        }
        VisualPlan.Question question = activePlan == null ? null : activePlan.question();
        if (question == null || index >= question.choices.size() || !question.choices.get(index).id.equals(id)) return;
        VisualPlan.Choice choice = question.choices.get(index);
        ScreenFrame.Item item = frame.find(id);
        String evidence = item == null ? choice.label : item.label;
        awaitingChoice = false;
        ui.removeCallbacks(choiceExpiry);
        selectedId = id;
        selectedLabel = choice.label;
        selectedEvidence = evidence;
        selectedDigest = frame.digest;
        selectionProvider = binding;
        previousRequest = turnRequest;
        contextUntil = now() + CONTEXT_TTL_MS;
        currentBasis = "";
        List<VisualPlan.Part> parts = new ArrayList<>();
        parts.add(new VisualPlan.Card(choice.label + " selected", evidence + " · Ask for the next step, or say dismiss."));
        parts.add(new VisualPlan.Highlight(Collections.singletonList(id), Collections.singletonList(evidence)));
        VisualPlan confirmation = new VisualPlan(false, parts, choice.label + " selected. " + evidence + ".");
        activePlan = confirmation;
        if (!renderSurface(confirmation, frame, screenBinding)) {
            surface.dismiss();
            surfaceHidden = false;
            clearSelection();
            panel.sessionIdle("I couldn’t confirm that choice.");
            return;
        }
        recall.confirmed(service, item == null ? null : item.label, now());
        panel.sessionCompact("");
        speak(confirmation.summary);
    }

    // ------------------------------------------------------------------ voice choice & local follow-ups

    /**
     * Called at the very start of every user utterance (typed and voice).
     * Returns true when handled locally with no provider call.
     */
    boolean beginUtterance(String text, boolean spoken) {
        if (closed || text == null) return false;
        String t = text.trim();
        if (t.isEmpty()) return false;
        stopSpeech();
        if (DeviceMemory.claims(service,t)) {
            generation++;
            cancelTransport();
            ui.removeCallbacksAndMessages(null);
            surface.dismiss();
            resetTurnState(false);
            clearContext();
            String reply=DeviceMemory.handle(service,t,spoken);
            panel.sessionIdle(reply==null?"Try that memory request again.":reply);
            if(spoken && reply!=null)speak(reply);
            return true;
        }
        if (recall.matches(t)) {
            generation++;
            cancelTransport();
            surface.dismiss();
            resetTurnState(false);
            recall.handle(service, panel, t, spoken, now());
            clearContext();
            return true;
        }
        boolean shown = surface.isShown() || (surfaceHidden && activePlan != null);
        boolean stop = t.matches("(?i)^(stop|stop listening|cancel|cancel that|never ?mind|nevermind|abort|forget it)[.!]?$");

        boolean dismiss = VisualPlanner.dismissCommand(t);
        if (stop || dismiss) {
            if(stop)panel.recent.clear();
            recall.clear();
            clearContext();
            if (pending() || shown || awaitingChoice || activePlan != null) {
                abort(stop ? "Stopped." : "");
                return true;
            }
        }
        if (VisualPlanner.offlineCommand(Hybrid.strip(t))) {
            recall.clear();
            generation++;
            cancelTransport();
            ui.removeCallbacksAndMessages(null);
            surface.dismiss();
            resetTurnState(false);
            clearContext();
            panel.recent.clear();
            Hybrid.turnOff(service, false);
            panel.sessionIdle("Offline mode. Cloud assistance is off.");
            if (spoken) speak("Offline mode. Cloud assistance is off.");
            return true;
        }
        // Local basis switches are handled before retiring a displayed choice mapping.
        if (shown && activePlan != null && activePlan.compare() != null && activePlan.compare().money() && !requestPending) {
            String basis = VisualPlanner.requestedBasis(t);
            if (basis != null) {
                spokenTurn = spoken;
                startLocalRecompare(t, basis);
                return true;
            }
        }
        if (awaitingChoice && activePlan != null && activePlan.question() != null) {
            int count = activePlan.question().choices.size();
            int index = VisualPlanner.ordinal(t, count);
            if (index >= 0) {
                VisualPlan.Choice choice = activePlan.question().choices.get(index);
                spokenTurn = spoken;
                onChoice(index, choice.id);
                return true;
            }
            if (t.matches("(?i)^(?:the )?(?:number |option |choice )?(?:[1-9]|one|two|three|four|five|first|second|third|fourth|last)(?: one| option| choice)?[.!]?$")) {
                panel.sessionHint("Say 1 to " + count + " or tap a row");
                speak("Say one to " + count + ", or tap a row.");
                return true;
            }
            // A different request redirects the assistant; retire the stale choice mapping.
            awaitingChoice = false;
            ui.removeCallbacks(choiceExpiry);
            generation++;
            surface.dismiss();
            surfaceHidden = false;
            resetTurnState(false);
        }
        if (pending()) {
            generation++;
            cancelTransport();
            ui.removeCallbacksAndMessages(null);
            resetTurnState(false);
        }
        if (surface.isShown() || awaitingChoice || surfaceHidden) {
            generation++;
            ui.removeCallbacks(choiceExpiry);
            surface.dismiss();
            surfaceHidden = false;
            resetTurnState(false);
            // Selection memory stays available for a contextual draft follow-up until TTL.
        }
        return false;
    }

    private void startLocalRecompare(String utterance, String basis) {
        awaitingChoice = false;
        ui.removeCallbacks(choiceExpiry);
        final int gen = ++generation;
        working = true;
        final VisualPlan current = activePlan;
        final ScreenFrame requestFrame = frame;
        final ScreenBinding requestBinding = screenBinding;
        final GoCredential.Binding bound = binding;
        panel.sessionWorking(utterance, "Updating comparison");
        reads.execute(() -> {
            ScreenCapture.Recheck recheck;
            try {
                boolean eligible = bound != null && GoCredential.current(Hybrid.prefs(service), bound)
                    && Hybrid.visualAllowed(service) && requestFrame.window.equals(ScreenCapture.activeWindow(service));
                recheck = eligible ? ScreenCapture.recheck(service, requestFrame, requestBinding, now())
                    : new ScreenCapture.Recheck(ScreenCapture.Status.STALE, null, null, "consent_or_window");
            } catch (RuntimeException failure) {
                recheck = new ScreenCapture.Recheck(ScreenCapture.Status.STALE, null, null, "unavailable");
            }
            final ScreenCapture.Recheck result = recheck;
            ui.post(() -> { if (isCurrent(gen)) localRecompareReady(gen, current, basis, result); });
        });
    }

    private void localRecompareReady(int gen, VisualPlan current, String basis, ScreenCapture.Recheck recheck) {
        if (!isCurrent(gen)) return;
        if (recheck.status == ScreenCapture.Status.STALE || recheck.status == ScreenCapture.Status.CONTENT_CHANGED) {
            abort("The screen changed. Ask again.");
            return;
        }
        if (recheck.status == ScreenCapture.Status.LAYOUT_CHANGED && relayoutUsed) {
            abort("The screen moved. Ask again.");
            return;
        }
        if (recheck.status == ScreenCapture.Status.LAYOUT_CHANGED) relayoutUsed = true;
        frame = recheck.frame;
        screenBinding = recheck.binding;
        VisualPlanner.Outcome outcome = VisualPlanner.recompare(current, frame, basis);
        if (!outcome.ok()) {
            if (outcome.failure.code == VisualPlanner.Code.STALE_SNAPSHOT) abort("The screen changed. Ask again.");
            else abort("I couldn’t update the comparison.");
            return;
        }
        VisualPlan updated = outcome.plan;
        if (!renderSurface(updated, frame, screenBinding)) {
            abort("I couldn’t update the comparison.");
            return;
        }
        working = false;
        activePlan = updated;
        currentBasis = updated.compare() != null ? updated.compare().basis : basis;
        panel.sessionCompact("");
        speak(updated.summary);
    }

    // ------------------------------------------------------------------ verified draft handoff

    private void openDraft(final int gen, final String subject, final String body) {
        if (!isCurrent(gen)) return;
        if (!VisualPlanner.askedForDraft(turnRequest)) { fail("I didn’t open a draft."); return; }
        panel.sessionWorking(turnRequest, "Verifying source");
        final ScreenFrame requestFrame = frame;
        final ScreenBinding requestBinding = screenBinding;
        final String request = turnRequest;
        final GoCredential.Binding bound = binding;
        reads.execute(() -> {
            ScreenCapture.Recheck recheck;
            try {
                boolean eligible = bound != null && GoCredential.current(Hybrid.prefs(service), bound)
                    && Hybrid.visualAllowed(service) && requestFrame.window.equals(ScreenCapture.activeWindow(service));
                recheck = eligible ? ScreenCapture.recheck(service, requestFrame, requestBinding, now())
                    : new ScreenCapture.Recheck(ScreenCapture.Status.STALE, null, null, "changed");
            } catch (RuntimeException failure) {
                recheck = new ScreenCapture.Recheck(ScreenCapture.Status.STALE, null, null, "unavailable");
            }
            final ScreenCapture.Recheck settled = recheck;
            ui.post(() -> { if (isCurrent(gen)) openDraftVerified(gen, request, subject, body, settled); });
        });
    }

    private void openDraftVerified(int gen, String request, String subject, String body, ScreenCapture.Recheck recheck) {
        if (!isCurrent(gen)) return;
        if (recheck.status == ScreenCapture.Status.STALE || recheck.status == ScreenCapture.Status.CONTENT_CHANGED) {
            fail("The source changed. Draft stopped.");
            return;
        }
        if (!consentCurrent(binding) || !currentWindow()) { abort("The source changed. Draft stopped."); return; }
        if (!selectedEvidence.isEmpty()) {
            if (now() >= contextUntil || !sameSelectionSource(recheck.frame)) {
                abort("The selection expired. Choose it again."); return;
            }
            // The selected row must still be visible in the verified frame.
            ScreenFrame fresh = recheck.frame;
            boolean found = false;
            for (ScreenFrame.Item item : fresh.items) if (item.label.equals(selectedEvidence)) { found = true; break; }
            if (!found) { fail("The selected item moved. Draft stopped."); return; }
        }
        frame = recheck.frame;
        screenBinding = recheck.binding;
        String email = firstEmail(request);
        String name = email == null ? recipientName(request) : "";
        final boolean useVoice = spokenTurn;
        generation++;
        resetTurnState(false);
        surface.dismiss();
        clearContext();
        boolean opened = false;
        if (email != null) {
            opened = MailComposer.open(service, new MailDraft(email, subject, body));
        }
        if (!opened) {
            try {
                DraftActivity.launchReview(service, name, subject, body, useVoice);
                opened = true;
            } catch (RuntimeException failure) { opened = false; }
        }
        if (!opened) {
            panel.sessionIdle("No draft editor available. Your text is still in the request.");
            return;
        }
        panel.sessionIdle("");
        HarnessService.stopLive();
    }

    private static final Pattern EMAIL = Pattern.compile("[a-z0-9_+-]+(?:\\.[a-z0-9_+-]+)*@(?:[a-z0-9-]+\\.)+[a-z]{2,24}",
        Pattern.CASE_INSENSITIVE);

    static String firstEmail(String request) {
        Matcher m = EMAIL.matcher(request == null ? "" : request);
        return m.find() ? MailDraft.address(m.group()) : null;
    }

    private static final Pattern RECIPIENT = Pattern.compile(
        "(?i)\\b(?:to|for)\\s+([\\p{L}][\\p{L}'’-]{0,24}(?:\\s+[\\p{L}][\\p{L}'’-]{0,24}){0,2})\\b");

    private static final Set<String> NAME_STOP = new HashSet<>(Arrays.asList(
        "with", "about", "saying", "that", "which", "regarding", "and", "or", "to", "for", "at", "from", "on", "in",
        "asking", "telling", "subject", "body", "using", "please", "now", "the", "a", "an", "my", "this", "these",
        "those", "me", "you", "review", "approval", "tomorrow", "today", "her", "his", "their", "them"));

    static String recipientName(String request) {
        if (request == null) return "";
        Matcher m = RECIPIENT.matcher(request);
        if (!m.find()) return "";
        List<String> kept = new ArrayList<>();
        for (String word : m.group(1).trim().split("\\s+")) {
            if (NAME_STOP.contains(word.toLowerCase(Locale.ROOT))) break;
            kept.add(word);
            if (kept.size() == 2) break;
        }
        return kept.isEmpty() ? "" : android.text.TextUtils.join(" ", kept);
    }

    // ------------------------------------------------------------------ invalidation

    private void abort(String message) {
        generation++;
        cancelTransport();
        ui.removeCallbacks(choiceExpiry);
        surface.dismiss();
        resetTurnState(false);
        clearContext();
        panel.sessionIdle(message);
    }

    private void fail(String message) {
        generation++;
        cancelTransport();
        ui.removeCallbacks(choiceExpiry);
        surface.dismiss();
        resetTurnState(false);
        panel.sessionIdle(message);
    }

    private void dismissFromSurface() {
        if (closed) return;
        recall.clear();
        cancelTransport();
        generation++;
        ui.removeCallbacks(choiceExpiry);
        surface.dismiss();
        resetTurnState(false);
        clearContext();
        panel.sessionIdle("");
    }

    private void listenByVoice() {
        if (closed || panel == null) return;
        stopSpeech();
        panel.sessionListen();
    }

    private void resetTurnState(boolean keepChoice) {
        stopSpeech();
        working = false;
        stepLog.clear();
        lastLookupMatches = Collections.emptyList();
        proof.reset();
        requestPending = false;
        awaitingChoice = false;
        surfaceHidden = false;
        activePlan = null;
        frame = null;
        screenBinding = null;
        binding = null;
        originWindow = "";
        turnRequest = "";
        rounds = 0;
        relayoutUsed = false;
        activeTransport = null;
        ui.removeCallbacks(choiceExpiry);
        ui.removeCallbacksAndMessages(null);
        if (!keepChoice) { /* selection memory lives outside turn state */ }
    }

    private void clearSelection() {
        recall.forgetPending();
        selectedDigest = "";
        selectionProvider = null;
        selectedEvidence = "";
        selectedLabel = "";
        selectedId = "";
        previousRequest = "";
        contextUntil = 0;
    }

    private void clearContext() {
        clearSelection();
        currentBasis = "";
        stepLog.clear();
        lastLookupMatches = Collections.emptyList();
        proof.reset();
    }

    private void cancelTransport() {
        VisualGateway.Transport transport = activeTransport;
        activeTransport = null;
        if (transport != null) { try { transport.cancel(); } catch (RuntimeException ignored) {} }
    }

    /** Called when the user starts speaking again; cancels pending work but keeps a shown visual. */
    void cancelPendingForInterruption() {
        if (closed || !pending()) return;
        generation++;
        cancelTransport();
        surface.dismiss();
        resetTurnState(false);
    }

    /** Stop covers capture, navigation, verification and network work. */
    boolean cancelWorking() {
        if (closed || !pending()) return false;
        cancelPendingForInterruption();
        recall.clear();
        clearContext();
        return true;
    }

    /** Accessibility events from other apps: debounce a fresh verification of displayed evidence. */
    void onScreenEvent() {
        if (closed || !surface.isShown() || frame == null || screenBinding == null) return;
        final int ticket = ++screenEventTicket;
        ui.removeCallbacks(screenCheck);
        ui.postDelayed(screenCheck, 230);
    }

    private final Runnable screenCheck = new Runnable() {
        public void run() {
            if (closed || !surface.isShown() || frame == null || screenBinding == null || requestPending) return;
            final int gen = generation;
            final ScreenFrame requestFrame = frame;
            final ScreenBinding requestBinding = screenBinding;
            final GoCredential.Binding bound = binding;
            final long checkTime = SystemClock.elapsedRealtime();
            reads.execute(() -> {
                ScreenCapture.Recheck recheck;
                try {
                    SharedPreferences prefs = Hybrid.prefs(service);
                    boolean eligible = bound != null && GoCredential.current(prefs, bound) && Hybrid.visualAllowed(service)
                        && requestFrame.window.equals(ScreenCapture.activeWindow(service));
                    recheck = eligible ? ScreenCapture.recheck(service, requestFrame, requestBinding, checkTime)
                        : new ScreenCapture.Recheck(ScreenCapture.Status.STALE, null, null, "window_or_consent");
                } catch (RuntimeException failure) {
                    recheck = new ScreenCapture.Recheck(ScreenCapture.Status.STALE, null, null, "unavailable");
                }
                final ScreenCapture.Recheck result = recheck;
                ui.post(() -> { if (isCurrent(gen) && surface.isShown()) onScreenRechecked(gen, result); });
            });
        }
    };

    private void onScreenRechecked(int gen, ScreenCapture.Recheck recheck) {
        if (!isCurrent(gen) || !surface.isShown()) return;
        if (recheck.status == ScreenCapture.Status.SAME) {
            if (recheck.binding != null) screenBinding = recheck.binding;
            return;
        }
        if (recheck.status == ScreenCapture.Status.LAYOUT_CHANGED) {
            if (!relayoutUsed) {
                relayoutUsed = true;
                frame = recheck.frame;
                screenBinding = recheck.binding;
                if (activePlan != null) surface.update(activePlan, frame, screenBinding);
                return;
            }
            abort("The screen changed. Ask again.");
            return;
        }
        // In-place text edits, reordering, scroll, lock or consent loss invalidate the evidence.
        abort("The screen changed. Ask again.");
    }

    /** Rotation invalidates geometry and any pending callbacks; overlays are removed. */
    void onConfigurationChanged() {
        if (closed) return;
        recall.clear();
        boolean involved = pending() || awaitingChoice || surface.isShown() || activePlan != null || frame != null;
        if (!involved) return;
        boolean wasPending = pending();
        generation++;
        cancelTransport();
        ui.removeCallbacksAndMessages(null);
        surface.dismiss();
        resetTurnState(false);
        clearContext();
        if (panel != null) panel.sessionIdle(wasPending ? "Screen rotated. Stopped." : "Screen rotated. Ask again.");
    }

    /** Settings changes or service shutdown: cancel everything and remove all overlays. */
    void stopSpeech() {
        speechGeneration = -1;
        if (speaker != null) speaker.stop();
        if (panel != null) panel.visualSpeechStopped();
    }

    void close() {
        if (closed) return;
        closed = true;
        recall.clear();
        generation++;
        cancelTransport();
        ui.removeCallbacksAndMessages(null);
        try { reads.shutdownNow(); } catch (RuntimeException ignored) {}
        try { cloud.shutdownNow(); } catch (RuntimeException ignored) {}
        surface.dismiss();
        surfaceHidden = false;
        clearContext();
        stopSpeech();
        if (speaker != null) {
            speaker.close();
            speaker = null;
        }
    }

    // ------------------------------------------------------------------ context and speech

    private void rememberReply(String answer){
        if(frame!=null && binding!=null && answer!=null && !answer.trim().isEmpty() && !VisualPlanner.askedForDraft(turnRequest))
            panel.rememberExchange(panel.conversationScope(binding,frame.window),turnRequest,answer,frame.digest);
    }

    private JSONObject contextJson() {
        JSONObject context = new JSONObject();
        try {
            List<Map<String,String>> recent=PlannerContext.prior(panel.recent,panel.conversationScope(binding,frame.window),frame.digest,now(),true);
            if(!recent.isEmpty())context.put("recent",new org.json.JSONArray(recent));
            if (!selectedEvidence.isEmpty() && now() < contextUntil) {
                context.put("selected", selectedEvidence);
                if (!selectedLabel.isEmpty()) context.put("selectedLabel", selectedLabel);
                if (!previousRequest.isEmpty()) context.put("previousRequest", previousRequest);
            }
            if (!currentBasis.isEmpty() && surface.isShown()) context.put("basis", currentBasis);
            if (!stepLog.isEmpty()) {
                org.json.JSONArray steps = new org.json.JSONArray();
                for (String step : stepLog) steps.put(step);
                context.put("steps", steps);
            }
            if (!lastLookupMatches.isEmpty()) {
                org.json.JSONArray matches = new org.json.JSONArray();
                for (String match : lastLookupMatches) matches.put(match);
                context.put("lookup", matches);
            }
        } catch (JSONException ignored) {}
        return context;
    }

    /** Speak one answer per turn, even when several marks and charts repeat the same evidence. */
    void speak(String text) {
        if (closed || panel == null || text == null) return;
        stopSpeech();
        if (activePlan != null && !spokenTurn) return;
        speechGeneration = generation;
        String line = VisualNarration.line(activePlan, text);
        if(activePlan!=null && activePlan.question()==null && DeviceMemory.brief(service)){
            int end=line.indexOf(". ");
            if(end>0)line=line.substring(0,end+1);
        }
        if (line.isEmpty() || Hybrid.sensitive(line)) {
            finishSpeech();
            return;
        }
        if (speaker == null) {
            speaker = new BoardVoice(service, new BoardVoice.Listener() {
                @Override public void started(String words) {
                    if (isCurrent(speechGeneration) && spokenTurn && activePlan != null && surface.isShown())
                        panel.visualSpeechStarted(words);
                }
                @Override public void finished(boolean success) {
                    // Even a device without an installed English voice may continue a guided turn.
                    finishSpeech();
                }
            });
        }
        speaker.say(line, null);
    }

    private void finishSpeech() {
        boolean resume = isCurrent(speechGeneration) && activePlan != null && surface.isShown()
            && !requestPending && spokenTurn;
        speechGeneration = -1;
        if (resume) panel.visualSpeechFinished();
        else panel.visualSpeechStopped();
    }
}
