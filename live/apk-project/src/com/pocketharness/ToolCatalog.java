package com.pocketharness.live;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Typed tool registry. Each entry declares accepted inputs, required
 * permissions, effect class, goal scope, precondition, handler, verification
 * step, timeout and failure result. Android validates arguments, goal scope and
 * permissions before any handler runs, and never reports success unless the
 * verifier passes. Nothing is downloaded or executed dynamically.
 */
final class ToolCatalog {
    enum Effect { READ, DISPLAY, REVERSIBLE, REVIEW }

    static final String PERM_ACCESSIBILITY = "accessibility";
    static final String PERM_UNLOCKED = "unlocked";
    static final String PERM_SCREEN_CONTEXT = "screen_context";
    static final String PERM_PROVIDER = "provider";
    static final String PERM_DRAFT_REVIEW = "draft_review";

    static final String SCOPE_ANY = "any";
    static final String SCOPE_SCREEN = "screen";
    static final String SCOPE_DRAFT = "draft";
    static final String SCOPE_LOOKUP = "lookup";
    static final String SCOPE_NAVIGATE = "navigate";

    static final class Arg {
        final String name, type;
        final boolean required;
        final int min, max, maxItems;
        Arg(String name, String type, boolean required, int min, int max, int maxItems) {
            this.name = name; this.type = type; this.required = required;
            this.min = min; this.max = max; this.maxItems = maxItems;
        }
    }

    static final class Call {
        final Tool tool;
        final Map<String, Object> args;
        Call(Tool tool, Map<String, Object> args) { this.tool = tool; this.args = Collections.unmodifiableMap(args); }
        String str(String name) { Object v = args.get(name); return v instanceof String ? (String) v : null; }
        Integer integer(String name) {
            Object v = args.get(name);
            return v instanceof Number ? ((Number) v).intValue() : null;
        }
    }

    /** Implemented by the Android session (or a pure-Java test double). */
    interface Host {
        Object run(Call call) throws Exception;
        boolean verify(Call call, Object outcome) throws Exception;
        default List<String> evidence(Call call, Object outcome) { return Collections.emptyList(); }
    }

    interface Handler { Object run(Call call, Host host) throws Exception; }
    interface Verifier { boolean verify(Call call, Object outcome, Host host) throws Exception; }

    static final class Tool {
        final String name, description, precondition, failure, goalScope;
        final List<Arg> args;
        final Set<String> permissions;
        final Effect effect;
        final Handler handler;
        final Verifier verifier;
        final long timeoutMs;
        final boolean modelFacing;

        Tool(String name, String description, List<Arg> args, String[] permissions, Effect effect,
             String precondition, Handler handler, Verifier verifier, long timeoutMs, String failure,
             boolean modelFacing) {
            this(name, description, args, permissions, effect, precondition, handler, verifier,
                timeoutMs, failure, modelFacing, SCOPE_ANY);
        }

        Tool(String name, String description, List<Arg> args, String[] permissions, Effect effect,
             String precondition, Handler handler, Verifier verifier, long timeoutMs, String failure,
             boolean modelFacing, String goalScope) {
            if (name == null || !name.matches("[a-z][a-z0-9_]{1,23}")) throw new IllegalArgumentException("tool name");
            if (description == null || description.length() > 160) throw new IllegalArgumentException("description");
            if (effect == null || timeoutMs < 1 || timeoutMs > 60000) throw new IllegalArgumentException("effect/timeout");
            this.name = name;
            this.description = description;
            this.args = Collections.unmodifiableList(new ArrayList<>(args));
            this.permissions = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(permissions)));
            this.effect = effect;
            this.precondition = precondition == null ? "" : precondition;
            this.handler = handler != null ? handler : (call, host) -> host.run(call);
            this.verifier = verifier != null ? verifier : (call, outcome, host) -> host.verify(call, outcome);
            this.timeoutMs = timeoutMs;
            this.failure = failure == null ? "failed" : failure;
            this.modelFacing = modelFacing;
            this.goalScope = goalScope == null ? SCOPE_ANY : goalScope;
        }

        /** Whether this tool is allowed by the current user goal. */
        boolean allowedFor(String goal) {
            if (SCOPE_ANY.equals(goalScope)) return true;
            if (goal == null) return false;
            switch (goalScope) {
                case SCOPE_SCREEN: return VisualPlanner.screenDependent(goal);
                case SCOPE_DRAFT: return VisualPlanner.askedForDraft(goal);
                case SCOPE_LOOKUP: return goal.matches("(?is).*\\b(search|look in|look up|lookup|find|locate|check|read|open|navigate|go to|take me to|show)\\b.*");
                case SCOPE_NAVIGATE: return goal.matches("(?is).*\\b(search|look in|look up|lookup|find|locate|open|navigate|go to|take me to|show|check|read)\\b.*");
                default: return true;
            }
        }

        String schemaJson() {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("name", name);
            out.put("description", description);
            Map<String, Object> properties = new LinkedHashMap<>();
            List<Object> required = new ArrayList<>();
            for (Arg arg : args) {
                Map<String, Object> def = new LinkedHashMap<>();
                def.put("type", arg.type);
                if (arg.type.equals("string") || arg.type.equals("string_list")) def.put("maxLength", arg.max);
                if (arg.type.equals("integer")) { def.put("minimum", arg.min); def.put("maximum", arg.max); }
                if (arg.type.equals("string_list")) def.put("maxItems", arg.maxItems);
                properties.put(arg.name, def);
                if (arg.required) required.add(arg.name);
            }
            out.put("args", properties);
            out.put("required", required);
            out.put("effect", effect.name().toLowerCase(java.util.Locale.ROOT));
            out.put("permissions", new ArrayList<>(permissions));
            out.put("precondition", precondition);
            out.put("timeoutMs", timeoutMs);
            out.put("failure", failure);
            out.put("goalScope", goalScope);
            return VisualJson.write(out);
        }
    }

    private final Map<String, Tool> tools = new LinkedHashMap<>();

    void register(Tool tool) {
        if (tools.containsKey(tool.name)) throw new IllegalArgumentException("duplicate tool " + tool.name);
        if (tools.size() >= 64) throw new IllegalArgumentException("catalog limit");
        tools.put(tool.name, tool);
    }

    boolean remove(String name) { return tools.remove(name) != null; }

    Tool get(String name) { return tools.get(name); }

    List<Tool> all() { return Collections.unmodifiableList(new ArrayList<>(tools.values())); }

    /** Only capabilities whose permissions are actually granted. */
    List<Tool> usable(Set<String> granted) {
        List<Tool> out = new ArrayList<>();
        for (Tool tool : tools.values()) if (granted.containsAll(tool.permissions)) out.add(tool);
        return out;
    }

    /** Only tools allowed by the current goal and granted permissions. */
    List<Tool> usableFor(Set<String> granted, String goal) {
        List<Tool> out = new ArrayList<>();
        for (Tool tool : tools.values())
            if (granted.containsAll(tool.permissions) && tool.allowedFor(goal)) out.add(tool);
        return out;
    }

    boolean exposed(String name, Set<String> granted, String goal) {
        Tool tool = tools.get(name);
        return tool != null && granted.containsAll(tool.permissions) && tool.allowedFor(goal);
    }

    String providerSchema() {
        List<Object> rows = new ArrayList<>();
        for (Tool tool : tools.values()) if (tool.modelFacing) rows.add(tool.name);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("tools", rows);
        out.put("parts", VisualPlanner.registeredExtensionTypes());
        out.put("partSchemas", VisualPlanner.extensionSchemaJson());
        return VisualJson.write(out);
    }

    /** Model-facing tool names filtered by the current goal and permissions. */
    String promptToolListFor(Set<String> granted, String goal) {
        List<Object> rows = new ArrayList<>();
        for (Tool tool : tools.values()) {
            if (tool.modelFacing && granted.containsAll(tool.permissions) && tool.allowedFor(goal)) rows.add(tool.name);
        }
        return VisualJson.write(rows);
    }

    String promptToolList() {
        List<Object> rows = new ArrayList<>();
        for (Tool tool : tools.values()) if (tool.modelFacing) rows.add(tool.name);
        return VisualJson.write(rows);
    }

    static String validateArgs(Tool tool, Map<String, Object> args) {
        if (args == null) return "missing_args";
        Set<String> allowed = new HashSet<>();
        for (Arg arg : tool.args) {
            allowed.add(arg.name);
            Object value = args.get(arg.name);
            if (value == null) {
                if (arg.required) return "missing_" + arg.name;
                continue;
            }
            switch (arg.type) {
                case "string":
                    if (!(value instanceof String)) return "type_" + arg.name;
                    int length = ((String) value).length();
                    if (length < arg.min || length > arg.max) return "length_" + arg.name;
                    break;
                case "integer":
                    if (!(value instanceof Integer) && !(value instanceof Long)) return "type_" + arg.name;
                    long number = ((Number) value).longValue();
                    if (number < arg.min || number > arg.max) return "range_" + arg.name;
                    break;
                case "boolean":
                    if (!(value instanceof Boolean)) return "type_" + arg.name;
                    break;
                case "string_list":
                    if (!(value instanceof List)) return "type_" + arg.name;
                    List<?> list = (List<?>) value;
                    if (list.size() > arg.maxItems || list.size() < arg.min) return "count_" + arg.name;
                    for (Object item : list) {
                        if (!(item instanceof String) || ((String) item).length() > arg.max) return "item_" + arg.name;
                    }
                    break;
                default:
                    return "schema_" + arg.name;
            }
        }
        for (String key : args.keySet()) if (!allowed.contains(key)) return "unknown_" + key;
        return null;
    }

    /**
     * Validate arguments, goal scope, permissions and precondition, run the
     * handler, then require its verifier to confirm the outcome. Handler never
     * runs on a rejected call. Returns a typed ToolResult with evidence,
     * verification status, failure reason and retry safety.
     */
    ToolResult invoke(String name, Map<String, Object> args, Set<String> granted, Host host,
                      boolean preconditionHolds, String goal) {
        long started = System.nanoTime();
        Tool tool = tools.get(name);
        if (tool == null) return ToolResult.failure(name, ToolResult.Status.INVALID, "unknown_tool", false, null, 0);
        if (goal != null && !tool.allowedFor(goal))
            return ToolResult.failure(name, ToolResult.Status.DENIED, "goal_scope", true, null, elapsed(started));
        String bad = validateArgs(tool, args);
        if (bad != null) return ToolResult.failure(name, ToolResult.Status.INVALID, "invalid_args:" + bad, true, null, elapsed(started));
        if (granted == null || !granted.containsAll(tool.permissions))
            return ToolResult.failure(name, ToolResult.Status.DENIED, "permission_denied", true, null, elapsed(started));
        if (!preconditionHolds)
            return ToolResult.failure(name, ToolResult.Status.DENIED, "precondition:" + tool.precondition, true, null, elapsed(started));
        Object outcome;
        try {
            outcome = tool.handler.run(new Call(tool, args), host);
        } catch (Exception failure) {
            return ToolResult.failed(name, tool.failure + ":" + shortReason(failure), null, elapsed(started));
        }
        boolean verified;
        try {
            verified = outcome != null && tool.verifier.verify(new Call(tool, args), outcome, host);
        } catch (Exception failure) {
            verified = false;
        }
        List<String> evidence = Collections.emptyList();
        try {
            List<String> refs = host.evidence(new Call(tool, args), outcome);
            if (refs != null) evidence = refs;
        } catch (Exception ignored) {}
        if (elapsed(started) > tool.timeoutMs)
            return ToolResult.failure(name, ToolResult.Status.TIMED_OUT, tool.failure + ":timeout", false, outcome, elapsed(started));
        if (!verified)
            return ToolResult.unverified(name, outcome, evidence, tool.failure + ":unverified", elapsed(started));
        return ToolResult.success(name, outcome, evidence, elapsed(started));
    }

    /** Convenience overload without a goal filter (always allowed). */
    ToolResult invoke(String name, Map<String, Object> args, Set<String> granted, Host host, boolean preconditionHolds) {
        return invoke(name, args, granted, host, preconditionHolds, null);
    }

    private static long elapsed(long started) { return (System.nanoTime() - started) / 1000000L; }

    private static String shortReason(Exception failure) {
        String name = failure.getClass().getSimpleName();
        return name.isEmpty() ? "error" : name;
    }

    static Tool tool(String name, String description, Arg[] args, String[] permissions, Effect effect,
                     String precondition, Handler handler, Verifier verifier, long timeoutMs, String failure,
                     boolean modelFacing) {
        return tool(name, description, args, permissions, effect, precondition, handler, verifier,
            timeoutMs, failure, modelFacing, SCOPE_ANY);
    }

    static Tool tool(String name, String description, Arg[] args, String[] permissions, Effect effect,
                     String precondition, Handler handler, Verifier verifier, long timeoutMs, String failure,
                     boolean modelFacing, String goalScope) {
        return new Tool(name, description, Arrays.asList(args), permissions, effect, precondition,
            handler, verifier, timeoutMs, failure, modelFacing, goalScope);
    }

    /** Tools whose handler and verifier delegate to the supplied session Host. */
    static ToolCatalog defaults() {
        ToolCatalog catalog = new ToolCatalog();
        Arg none[] = {};
        catalog.register(tool("read_screen", "Read visible labels from the current app after opt-in.",
            none, new String[]{PERM_ACCESSIBILITY, PERM_SCREEN_CONTEXT, PERM_UNLOCKED}, Effect.READ,
            "unlocked_safe_window_with_opt_in", null, null, 2000, "screen_unavailable", false));
        catalog.register(tool("verify", "Recheck that a captured screen still matches.",
            new Arg[]{new Arg("ids", "string_list", false, 1, 6, 4)},
            new String[]{PERM_ACCESSIBILITY, PERM_UNLOCKED}, Effect.READ, "active_frame",
            null, null, 1800, "screen_changed", false));
        catalog.register(tool("dismiss", "Remove all Pocket Live overlays and pending visuals.",
            none, new String[]{}, Effect.DISPLAY, "overlays_visible",
            null, null, 800, "dismiss_unverified", true, SCOPE_ANY));
        catalog.register(tool("select_choice", "Resolve one displayed choice by its current index.",
            new Arg[]{new Arg("index", "integer", true, 0, 3, 0)},
            new String[]{PERM_ACCESSIBILITY, PERM_UNLOCKED}, Effect.REVERSIBLE, "active_unexpired_choice_set",
            null, null, 1500, "choice_not_current", false));
        catalog.register(tool("visual", "Render a validated visual plan over the current app.",
            new Arg[]{new Arg("kind", "string", true, 3, 16, 0)},
            new String[]{PERM_PROVIDER, PERM_ACCESSIBILITY, PERM_UNLOCKED}, Effect.DISPLAY,
            "validated_plan_and_unchanged_window", null, null, 15000, "visual_rejected", true, SCOPE_SCREEN));
        catalog.register(tool("answer", "Show a short text answer in the floating panel.",
            new Arg[]{new Arg("text", "string", true, 1, 1600, 0)},
            new String[]{PERM_PROVIDER}, Effect.DISPLAY, "provider_enabled",
            null, null, 15000, "answer_rejected", true, SCOPE_ANY));
        catalog.register(tool("lookup", "Search inside one named app and read a matching item.",
            new Arg[]{new Arg("app", "string", true, 1, 45, 0), new Arg("query", "string", true, 1, 100, 0)},
            new String[]{PERM_PROVIDER, PERM_ACCESSIBILITY, PERM_UNLOCKED}, Effect.READ,
            "unlocked_window_and_provider", null, null, 15000, "lookup_unavailable", true, SCOPE_LOOKUP));
        catalog.register(tool("navigate", "Open a named page in an unlocked app.",
            new Arg[]{new Arg("app", "string", true, 1, 45, 0), new Arg("page", "string", true, 1, 100, 0)},
            new String[]{PERM_PROVIDER, PERM_ACCESSIBILITY, PERM_UNLOCKED}, Effect.REVERSIBLE,
            "unlocked_window_and_provider", null, null, 15000, "navigate_unavailable", true, SCOPE_NAVIGATE));
        catalog.register(tool("draft", "Prepare an unsent email draft for review.",
            new Arg[]{new Arg("subject", "string", true, 0, 120, 0), new Arg("body", "string", true, 1, 1800, 0)},
            new String[]{PERM_PROVIDER, PERM_DRAFT_REVIEW}, Effect.REVIEW,
            "explicit_draft_request_in_user_turn", null, null, 15000, "draft_rejected", true, SCOPE_DRAFT));
        return catalog;
    }
}
