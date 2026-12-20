package com.pocketharness.live;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Strict validator and local comparison engine for model-selected visual plans.
 * Pure Java: no Android imports, so every rule is exercised by JVM tests.
 */
final class VisualPlanner {
    static final int MAX_REPLY_BYTES = 8192;
    static final int MAX_DEPTH = 6;
    static final int MAX_PARTS = 6;

    enum Code { MISSING_EVIDENCE, MALFORMED, STALE_SNAPSHOT, UNSUPPORTED, PERMISSION_DENIED, LIMIT }

    static final class Failure extends Exception {
        final Code code;
        final String detail;
        Failure(Code code, String detail) {
            super(code + ": " + detail);
            this.code = code;
            this.detail = detail;
        }
    }

    static final class Outcome {
        final VisualPlan plan;
        final Failure failure;
        private Outcome(VisualPlan plan, Failure failure) { this.plan = plan; this.failure = failure; }
        static Outcome ok(VisualPlan plan) { return new Outcome(plan, null); }
        static Outcome fail(Code code, String detail) { return new Outcome(null, new Failure(code, detail)); }
        boolean ok() { return plan != null; }
    }

    interface PartValidator {
        VisualPlan.Part validate(Map<String, Object> raw, ScreenFrame frame) throws Failure;
    }

    static final class PartSpec {
        final String type, schema;
        final PartValidator validator;
        PartSpec(String type, String schema, PartValidator validator) {
            this.type = type; this.schema = schema; this.validator = validator;
        }
    }

    private static final Set<String> BUILT_IN = new LinkedHashSet<>(java.util.Arrays.asList(
        "card", "compare", "highlight", "arrow", "chart", "ask", "timeline"));
    private static final Map<String, PartSpec> EXTENSIONS = new LinkedHashMap<>();
    private static final int MAX_EXTENSIONS = 4;

    private VisualPlanner() {}

    // ------------------------------------------------------------------ extension registry

    /** Developers can register an additional renderer-backed part; built-ins cannot be replaced. */
    static synchronized boolean registerExtension(String type, String schema, PartValidator validator) {
        if (type == null || !type.matches("[a-z][a-z0-9_]{1,15}") || schema == null || schema.length() > 300
            || validator == null || BUILT_IN.contains(type) || EXTENSIONS.containsKey(type)
            || EXTENSIONS.size() >= MAX_EXTENSIONS) return false;
        EXTENSIONS.put(type, new PartSpec(type, schema, validator));
        return true;
    }

    static synchronized boolean unregisterExtension(String type) {
        return type != null && EXTENSIONS.remove(type) != null;
    }

    static synchronized List<String> registeredExtensionTypes() {
        return new ArrayList<>(EXTENSIONS.keySet());
    }

    /** Schema fragment listing every accepted part type for developer documentation and prompts. */
    static synchronized String extensionSchemaJson() {
        List<Object> out = new ArrayList<>();
        for (PartSpec spec : EXTENSIONS.values()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("type", spec.type);
            row.put("schema", spec.schema);
            out.add(row);
        }
        return VisualJson.write(out);
    }

    static synchronized PartSpec extension(String type) {
        return EXTENSIONS.get(type);
    }

    // ------------------------------------------------------------------ public entry points

    static String toolOf(String raw) throws Failure {
        Object parsed;
        try { parsed = VisualJson.parse(raw, MAX_REPLY_BYTES, MAX_DEPTH); }
        catch (VisualJson.Error error) { throw new Failure(Code.MALFORMED, error.getMessage()); }
        Map<String, Object> root = asObject(parsed, "root");
        Object tool = root.get("tool");
        if (!(tool instanceof String) || ((String) tool).length() > 24) throw new Failure(Code.MALFORMED, "tool");
        return (String) tool;
    }

    /** Parse and return the top-level argument map for a non-visual tool reply. */
    static Map<String, Object> replyArgs(String raw) throws Failure {
        Object parsed;
        try { parsed = VisualJson.parse(raw, MAX_REPLY_BYTES, MAX_DEPTH); }
        catch (VisualJson.Error error) { throw new Failure(Code.MALFORMED, error.getMessage()); }
        Map<String, Object> root = asObject(parsed, "root");
        Object tool = root.get("tool");
        if (!(tool instanceof String)) throw new Failure(Code.MALFORMED, "tool");
        Map<String, Object> args = new LinkedHashMap<>(root);
        args.remove("tool");
        return args;
    }

    /** Validate a complete raw reply for the visual or dismiss tool against the frame. */
    static Outcome validate(String raw, ScreenFrame frame) {
        try {
            return Outcome.ok(validateOrThrow(raw, frame));
        } catch (Failure failure) {
            return new Outcome(null, failure);
        }
    }

    static VisualPlan validateOrThrow(String raw, ScreenFrame frame) throws Failure {
        Object parsed;
        try { parsed = VisualJson.parse(raw, MAX_REPLY_BYTES, MAX_DEPTH); }
        catch (VisualJson.Error error) { throw new Failure(Code.MALFORMED, error.getMessage()); }
        Map<String, Object> root = asObject(parsed, "root");
        Object toolValue = root.get("tool");
        if (!(toolValue instanceof String)) throw new Failure(Code.MALFORMED, "tool");
        String tool = (String) toolValue;
        if (tool.equals("dismiss")) {
            exactKeys(root, "dismiss", "tool", "version");
            versionOne(root);
            return VisualPlan.dismiss();
        }
        if (!tool.equals("visual")) throw new Failure(Code.UNSUPPORTED, "tool");
        exactKeys(root, "visual", "tool", "version", "parts");
        versionOne(root);
        if (frame == null) throw new Failure(Code.MISSING_EVIDENCE, "screen_frame");
        Object partsValue = root.get("parts");
        if (!(partsValue instanceof List)) throw new Failure(Code.MALFORMED, "parts");
        List<?> rawParts = (List<?>) partsValue;
        if (rawParts.isEmpty() || rawParts.size() > MAX_PARTS) throw new Failure(Code.MALFORMED, "parts_count");

        List<VisualPlan.Part> parts = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Object entry : rawParts) {
            Map<String, Object> rawPart = asObject(entry, "part");
            Object typeValue = rawPart.get("type");
            if (!(typeValue instanceof String)) throw new Failure(Code.MALFORMED, "part_type");
            String type = (String) typeValue;
            if (!seen.add(type)) throw new Failure(Code.MALFORMED, "duplicate_part");
            VisualPlan.Part part;
            if (BUILT_IN.contains(type)) part = validateBuiltIn(type, rawPart, frame);
            else {
                PartSpec spec = extension(type);
                if (spec == null) throw new Failure(Code.UNSUPPORTED, "unknown_part_type");
                try {
                    part = spec.validator.validate(Collections.unmodifiableMap(new LinkedHashMap<>(rawPart)), frame);
                } catch (RuntimeException bad) {
                    throw new Failure(Code.MALFORMED, "extension_rejected");
                }
                if (part == null || !type.equals(part.type)) throw new Failure(Code.MALFORMED, "extension_part");
            }
            parts.add(part);
        }
        checkConsistency(parts);
        return new VisualPlan(false, parts, VisualPlan.summarize(parts));
    }

    private static VisualPlan.Part validateBuiltIn(String type, Map<String, Object> p, ScreenFrame frame) throws Failure {
        if (type.equals("card")) {
            exactKeys(p, "card", "type", "title", "body");
            String title = plain(p.get("title"), 48, "title", false);
            String body = plain(p.get("body"), 180, "body", true);
            return new VisualPlan.Card(title, body);
        }
        if (type.equals("compare")) {
            if (p.containsKey("direction")) exactKeys(p, "compare", "type", "basis", "ids", "direction");
            else exactKeys(p, "compare", "type", "basis", "ids");
            String basis = basis(p.get("basis"));
            List<String> ids = ids(p.get("ids"), frame, 2, 4);
            boolean duration = VisualPlan.DURATION.equals(basis);
            if (duration || VisualPlan.TIME.equals(basis)) {
                String direction = p.containsKey("direction") ? plain(p.get("direction"), 8, "direction", false)
                    : duration ? "longest" : "earliest";
                if (!direction.matches(duration ? "longest|shortest" : "earliest|latest"))
                    throw new Failure(Code.MALFORMED, "invalid_direction");
                return temporalComparison(temporalRows(frame, ids, basis), basis, direction);
            }
            if (p.containsKey("direction")) throw new Failure(Code.MALFORMED, "invalid_direction");
            return comparison(rows(frame, ids), basis);
        }
        if (type.equals("highlight")) {
            exactKeys(p, "highlight", "type", "ids");
            List<String> ids = ids(p.get("ids"), frame, 1, 4);
            return new VisualPlan.Highlight(ids, labels(frame, ids));
        }
        if (type.equals("arrow")) {
            exactKeys(p, "arrow", "type", "id", "label");
            String id = id(p.get("id"), frame);
            String label = plain(p.get("label"), 28, "arrow_label", false);
            return new VisualPlan.Arrow(id, label, frame.find(id).label);
        }
        if (type.equals("chart")) {
            exactKeys(p, "chart", "type", "metric", "ids");
            String metric = metricBasis(p.get("metric"));
            List<String> ids = ids(p.get("ids"), frame, 2, 4);
            if (VisualPlan.DURATION.equals(metric)) return chartValues(VisualPlan.DURATION, "", temporalRows(frame, ids, metric));
            return chart(rows(frame, ids), metric);
        }
        if (type.equals("timeline")) {
            exactKeys(p, "timeline", "type", "metric", "ids");
            String metric = basis(p.get("metric"));
            List<String> ids = ids(p.get("ids"), frame, 2, 4);
            List<VisualPlan.RowValue> rows;
            if (VisualPlan.DURATION.equals(metric) || VisualPlan.TIME.equals(metric))
                rows = temporalRows(frame, ids, metric);
            else rows = moneyRowsForBasis(rows(frame, ids), metric);
            return buildTimeline(metric, rows);
        }
        if (type.equals("ask")) {
            exactKeys(p, "ask", "type", "choices");
            Object value = p.get("choices");
            if (!(value instanceof List)) throw new Failure(Code.MALFORMED, "choices");
            List<?> rawChoices = (List<?>) value;
            if (rawChoices.size() < 2 || rawChoices.size() > 4) throw new Failure(Code.MALFORMED, "choices_count");
            List<VisualPlan.Choice> choices = new ArrayList<>();
            Set<String> idsSeen = new HashSet<>(), labelsSeen = new HashSet<>();
            for (Object entry : rawChoices) {
                Map<String, Object> choice = asObject(entry, "choice");
                exactKeys(choice, "choice", "id", "label");
                String id = id(choice.get("id"), frame);
                String label = plain(choice.get("label"), 36, "choice_label", false);
                if (!idsSeen.add(id)) throw new Failure(Code.MALFORMED, "duplicate_choice");
                if (!labelsSeen.add(label.toLowerCase(Locale.ROOT))) throw new Failure(Code.MALFORMED, "duplicate_label");
                if (!grounded(frame.find(id).label, label)) throw new Failure(Code.MALFORMED, "ungrounded_label");
                choices.add(new VisualPlan.Choice(id, label));
            }
            return new VisualPlan.Question(choices);
        }
        throw new Failure(Code.UNSUPPORTED, "unknown_part_type");
    }

    private static void checkConsistency(List<VisualPlan.Part> parts) throws Failure {
        VisualPlan.Compare compare = null;
        VisualPlan.Arrow arrow = null;
        for (VisualPlan.Part part : parts) {
            if (part instanceof VisualPlan.Compare) compare = (VisualPlan.Compare) part;
            if (part instanceof VisualPlan.Arrow) arrow = (VisualPlan.Arrow) part;
        }
        if (compare != null && arrow != null && claimsWinner(arrow.label)) {
            if (compare.tie) throw new Failure(Code.MALFORMED, "contradictory_winner");
            if (!compare.lowestIds.contains(arrow.id)) throw new Failure(Code.MALFORMED, "contradictory_winner");
        }
    }

    private static final Pattern WINNER_CLAIM = Pattern.compile(
        "(?i).*\\b(cheaper|cheapest|lower|lowest|better|best|winner|wins|saving|saves|value|deal|bargain|"
            + "earlier|earliest|later|latest|sooner|soonest|longer|longest|shorter|shortest)\\b.*");

    static boolean claimsWinner(String label) {
        return label != null && WINNER_CLAIM.matcher(label).matches();
    }

    // ------------------------------------------------------------------ local comparison engine

    static final class ParsedRow {
        final BigDecimal volumeMl, price;
        final String currency, name;
        ParsedRow(BigDecimal volumeMl, BigDecimal price, String currency, String name) {
            this.volumeMl = volumeMl; this.price = price; this.currency = currency; this.name = name;
        }
    }

    private static final Pattern PRICE = Pattern.compile(
        "(?i)(?:([$€£¥₹])\\s*([0-9]+(?:\\.[0-9]+)?)"
            + "|(?<![a-z])(USD|EUR|GBP|JPY|INR|CAD|AUD)\\s*([0-9]+(?:\\.[0-9]+)?)"
            + "|([0-9]+(?:\\.[0-9]+)?)\\s*(USD|EUR|GBP|JPY|INR|CAD|AUD)(?![a-z]))");
    private static final Pattern VOLUME = Pattern.compile(
        "(?i)(?<![0-9a-z.,])(?:(\\d+)\\s*[x×]\\s*)?"
            + "((?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?)\\s*(ml|millilit(?:er|re)s?|l|lit(?:er|re)s?)"
            + "(?:\\s*[x×]\\s*(\\d+))?(?![a-z0-9.])");
    private static final String[] CURRENCIES = {"USD", "EUR", "GBP", "JPY", "INR", "CAD", "AUD"};
    private static final String[] CURRENCY_SYMBOLS = {"$", "€", "£", "¥", "₹"};

    static ParsedRow parseRow(ScreenFrame.Item item) throws Failure {
        String label = item.label.replace('\u00a0', ' ').replace('\u202f', ' ').trim();
        Matcher price = PRICE.matcher(label);
        int priceCount = 0, priceStart = -1, priceEnd = -1;
        BigDecimal amount = null;
        String currency = null;
        while (price.find()) {
            priceCount++;
            if (priceCount > 1) throw new Failure(Code.MISSING_EVIDENCE, "ambiguous_price");
            if (price.start() > 0) {
                char before = label.charAt(price.start() - 1);
                if (before == '-' || before == '\u2212' || before == '+' || before == '.' || Character.isDigit(before))
                    throw new Failure(Code.MISSING_EVIDENCE, "invalid_price");
            }
            int end = price.end();
            if (end < label.length()) {
                char after = label.charAt(end);
                boolean extraDigit = after == ',' && end + 1 < label.length() && Character.isDigit(label.charAt(end + 1))
                    || after == '.' && end + 1 < label.length() && Character.isDigit(label.charAt(end + 1));
                if (after == '.' && end + 1 < label.length()
                    && (label.charAt(end + 1) == '$' || label.charAt(end + 1) == '€' || label.charAt(end + 1) == '£'))
                    extraDigit = true;
                if (Character.isDigit(after) || extraDigit)
                    throw new Failure(Code.MISSING_EVIDENCE, "invalid_price");
            }
            String number;
            if (price.group(1) != null) { currency = symbolCurrency(price.group(1)); number = price.group(2); }
            else if (price.group(3) != null) { currency = price.group(3).toUpperCase(Locale.ROOT); number = price.group(4); }
            else { currency = price.group(6).toUpperCase(Locale.ROOT); number = price.group(5); }
            try { amount = new BigDecimal(number); }
            catch (NumberFormatException bad) { throw new Failure(Code.MISSING_EVIDENCE, "invalid_price"); }
            if (amount.scale() > 2 || amount.signum() < 0)
                throw new Failure(Code.MISSING_EVIDENCE, "invalid_price");
            priceStart = price.start(); priceEnd = end;
        }
        if (priceCount == 0) throw new Failure(Code.MISSING_EVIDENCE, "missing_price");

        Matcher volume = VOLUME.matcher(label);
        int volumeCount = 0, volumeStart = -1, volumeEnd = -1;
        BigDecimal ml = null;
        while (volume.find()) {
            volumeCount++;
            if (volumeCount > 1) throw new Failure(Code.MISSING_EVIDENCE, "ambiguous_volume");
            if (volume.start() > 0 && (label.charAt(volume.start() - 1) == '-' || label.charAt(volume.start() - 1) == '\u2212'))
                throw new Failure(Code.MISSING_EVIDENCE, "invalid_volume");
            // Never use a partial match for a chained pack or a malformed quantity.
            String beforeVolume = label.substring(0, volume.start());
            String afterVolume = label.substring(volume.end());
            if (volume.group(1) != null && volume.group(4) != null
                    || ((volume.group(1) != null || volume.group(4) != null)
                        && label.matches("(?is).*\\b(?:each|per bottle|per unit)\\b.*"))
                    || beforeVolume.matches("(?is).*\\d\\s*[x×]\\s*$")
                    || afterVolume.matches("(?is)^\\s*[x×]\\s*[\\d.,+-].*")
                    || volume.start() < priceEnd && priceStart < volume.end())
                throw new Failure(Code.MISSING_EVIDENCE, "ambiguous_volume");
            String count = volume.group(1) == null ? volume.group(4) : volume.group(1);
            BigDecimal quantity;
            try {
                quantity = new BigDecimal(volume.group(2).replace(",", ""));
                if (count != null) quantity = quantity.multiply(new BigDecimal(count));
            }
            catch (NumberFormatException bad) { throw new Failure(Code.MISSING_EVIDENCE, "invalid_volume"); }
            if (quantity.signum() <= 0) throw new Failure(Code.MISSING_EVIDENCE, "invalid_volume");
            String unit = volume.group(3).toLowerCase(Locale.ROOT);
            ml = unit.startsWith("m") ? quantity : quantity.multiply(BigDecimal.valueOf(1000));
            volumeStart = volume.start(); volumeEnd = volume.end();
        }
        if (volumeCount == 0)
            return new ParsedRow(null, amount, currency, nameOf(label, priceStart, priceEnd, priceEnd, priceEnd, item));
        if (ml == null || ml.signum() <= 0) throw new Failure(Code.MISSING_EVIDENCE, "invalid_volume");
        String name = nameOf(label, priceStart, priceEnd, volumeStart, volumeEnd, item);
        return new ParsedRow(ml, amount, currency, name);
    }

    private static String symbolCurrency(String symbol) {
        for (int i = 0; i < CURRENCY_SYMBOLS.length; i++) if (CURRENCY_SYMBOLS[i].equals(symbol)) return CURRENCIES[i];
        throw new IllegalArgumentException("symbol");
    }

    private static String nameOf(String label, int ps, int pe, int vs, int ve, ScreenFrame.Item item) {
        int[][] spans = {{ps, pe}, {vs, ve}};
        if (spans[0][0] > spans[1][0]) { int[] tmp = spans[0]; spans[0] = spans[1]; spans[1] = tmp; }
        String stripped = label.substring(0, spans[0][0]) + " · " + label.substring(spans[0][1], spans[1][0])
            + " · " + label.substring(spans[1][1]);
        List<String> kept = new ArrayList<>();
        for (String part : stripped.split("[·|•]")) {
            String piece = part.replaceAll("\\s+", " ").trim();
            if (piece.isEmpty() || piece.matches("[-–—:;,./()\\s]+")) continue;
            kept.add(piece);
        }
        String name = androidFreeJoin(kept);
        if (name.isEmpty()) name = label;
        if (name.codePointCount(0, name.length()) > 40) {
            name = name.substring(0, name.offsetByCodePoints(0, 40)).trim();
        }
        return name;
    }

    private static String androidFreeJoin(List<String> parts) {
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (out.length() > 0) out.append(' ');
            out.append(part);
        }
        return out.toString().trim();
    }

    private static List<VisualPlan.RowValue> rows(ScreenFrame frame, List<String> ids) throws Failure {
        List<VisualPlan.RowValue> out = new ArrayList<>();
        String currency = null;
        for (String id : ids) {
            ScreenFrame.Item item = frame.find(id);
            if (item == null) throw new Failure(Code.MALFORMED, "forged_reference");
            ParsedRow parsed = parseRow(item);
            if (currency == null) currency = parsed.currency;
            else if (!currency.equals(parsed.currency)) throw new Failure(Code.MISSING_EVIDENCE, "mixed_currency");
            BigDecimal perLitre = parsed.volumeMl == null ? null : parsed.price.multiply(BigDecimal.valueOf(1000))
                .divide(parsed.volumeMl, MathContext.DECIMAL128);
            out.add(new VisualPlan.RowValue(item.id, parsed.name, item.label, item.role,
                parsed.volumeMl, parsed.price, perLitre, parsed.price, currency, ""));
        }
        // Rebuild with the final currency symbol/format once all rows agree.
        List<VisualPlan.RowValue> complete = new ArrayList<>();
        for (VisualPlan.RowValue row : out) complete.add(withText(row, currency));
        return complete;
    }

    private static VisualPlan.RowValue withText(VisualPlan.RowValue row, String currency) {
        return new VisualPlan.RowValue(row.id, row.name, row.evidence, row.role, row.volumeMl, row.total,
            row.perLitre, row.shown, currency, "");
    }

    private static List<VisualPlan.RowValue> moneyRowsForBasis(List<VisualPlan.RowValue> parsed, String basis) throws Failure {
        boolean perLitre = VisualPlan.PER_LITRE.equals(basis);
        String currency = parsed.get(0).currency;
        List<VisualPlan.RowValue> rows = new ArrayList<>();
        for (VisualPlan.RowValue row : parsed) {
            if (perLitre && row.perLitre == null) throw new Failure(Code.MISSING_EVIDENCE, "missing_volume");
            BigDecimal shown = perLitre ? row.perLitre : row.total;
            rows.add(new VisualPlan.RowValue(row.id, row.name, row.evidence, row.role, row.volumeMl, row.total,
                row.perLitre, shown, currency, VisualPlan.moneyValue(shown, currency, perLitre)));
        }
        return rows;
    }

    private static VisualPlan.Compare comparison(List<VisualPlan.RowValue> parsed, String basis) throws Failure {
        String currency = parsed.get(0).currency;
        List<VisualPlan.RowValue> rows = moneyRowsForBasis(parsed, basis);
        VisualPlan.RowValue lowest = null, highest = null;
        for (VisualPlan.RowValue row : rows) {
            if (lowest == null || row.shown.compareTo(lowest.shown) < 0) lowest = row;
            if (highest == null || row.shown.compareTo(highest.shown) > 0) highest = row;
        }
        List<String> lowestIds = new ArrayList<>();
        for (VisualPlan.RowValue row : rows) if (row.shown.compareTo(lowest.shown) == 0) lowestIds.add(row.id);
        boolean tie = lowestIds.size() > 1;
        BigDecimal saving = highest.shown.subtract(lowest.shown);
        String savingText = VisualPlan.money(saving, currency);
        return new VisualPlan.Compare(basis, rows, tie ? null : lowest.id, lowestIds, tie, saving, savingText, highest.id, "lowest");
    }

    private static VisualPlan.Compare temporalComparison(List<VisualPlan.RowValue> rows, String basis, String direction) {
        boolean maximize = direction.equals("longest") || direction.equals("latest");
        boolean duration = VisualPlan.DURATION.equals(basis);
        VisualPlan.RowValue best = null, other = null;
        for (VisualPlan.RowValue row : rows) {
            if (best == null || (maximize ? row.shown.compareTo(best.shown) > 0 : row.shown.compareTo(best.shown) < 0))
                best = row;
            if (other == null || (maximize ? row.shown.compareTo(other.shown) < 0 : row.shown.compareTo(other.shown) > 0))
                other = row;
        }
        List<String> bestIds = new ArrayList<>();
        for (VisualPlan.RowValue row : rows) if (row.shown.compareTo(best.shown) == 0) bestIds.add(row.id);
        boolean tie = bestIds.size() > 1;
        BigDecimal saving = best.shown.subtract(other.shown).abs();
        String savingText = duration ? formatDuration(saving)
            : formatDuration(saving.multiply(BigDecimal.valueOf(60)));
        return new VisualPlan.Compare(basis, rows, tie ? null : best.id, bestIds, tie, saving, savingText, other.id, direction);
    }

    private static VisualPlan.Chart chart(List<VisualPlan.RowValue> parsed, String metric) throws Failure {
        boolean perLitre = VisualPlan.PER_LITRE.equals(metric);
        return chartValues(metric, perLitre ? "/L" : "", moneyRowsForBasis(parsed, metric));
    }

    private static VisualPlan.Chart chartValues(String metric, String unit, List<VisualPlan.RowValue> rows) {
        BigDecimal max = BigDecimal.ZERO;
        for (VisualPlan.RowValue row : rows) if (row.shown.compareTo(max) > 0) max = row.shown;
        List<VisualPlan.BarValue> bars = new ArrayList<>();
        for (VisualPlan.RowValue row : rows) {
            double fraction = max.signum() == 0 ? 0d : row.shown.divide(max, MathContext.DECIMAL64).doubleValue();
            if (fraction < 0d) fraction = 0d;
            if (fraction > 1d) fraction = 1d;
            bars.add(new VisualPlan.BarValue(row.id, row.displayName(), row.shown, row.shownText, fraction));
        }
        String maxText = rows.get(0).shownText;
        for (VisualPlan.RowValue row : rows) if (row.shown.compareTo(max) == 0 && row.shownText != null) maxText = row.shownText;
        return new VisualPlan.Chart(metric, unit, bars, max, maxText);
    }

    private static VisualPlan.Timeline buildTimeline(String metric, List<VisualPlan.RowValue> rows) {
        List<VisualPlan.RowValue> sorted = new ArrayList<>(rows);
        sorted.sort((a, b) -> {
            int cmp = a.shown.compareTo(b.shown);
            if (VisualPlan.DURATION.equals(metric)) cmp = -cmp;
            return cmp != 0 ? cmp : Integer.compare(rows.indexOf(a), rows.indexOf(b));
        });
        List<VisualPlan.TimelineEntry> entries = new ArrayList<>();
        int i = 0;
        while (i < sorted.size()) {
            int j = i + 1;
            while (j < sorted.size() && sorted.get(j).shown.compareTo(sorted.get(i).shown) == 0) j++;
            boolean tied = j - i > 1;
            for (int k = i; k < j; k++) {
                VisualPlan.RowValue row = sorted.get(k);
                entries.add(new VisualPlan.TimelineEntry(i + 1, row.id, row.displayName(), row.evidence,
                    row.shown, row.shownText, tied));
            }
            i = j;
        }
        return new VisualPlan.Timeline(metric, entries);
    }

    // ------------------------------------------------------------------ temporal parsing (duration / clock time)

    private static final Pattern TIME_RANGE = Pattern.compile(
        "(?i)(?<![0-9:])(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?\\s*(?:-|to|until)\\s*"
            + "(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?(?![a-z0-9:])");
    private static final Pattern DURATION_TOKEN = Pattern.compile(
        "(?i)(?<![0-9a-z.])(\\d+(?:\\.\\d+)?)\\s*(hours?|hrs?|h|minutes?|mins?|min|m|seconds?|secs?|sec|s)(?![a-z])");
    private static final Pattern CLOCK_AMPM = Pattern.compile(
        "(?i)(?<![0-9:])(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)(?![a-z])");
    private static final Pattern CLOCK_24 = Pattern.compile(
        "(?<![0-9:])(\\d{1,2}):(\\d{2})(?![0-9:])");

    static final class TemporalResult {
        final BigDecimal value;
        final String text;
        TemporalResult(BigDecimal value, String text) { this.value = value; this.text = text; }
    }

    private static String normalizeTemporal(String label) {
        return label.replace('\u2013', '-').replace('\u2014', '-').replace('\u2212', '-')
            .replace('\u00a0', ' ').replace('\u202f', ' ');
    }

    private static Integer clockMinutes(String hText, String mText, String ampm) {
        try {
            int h = Integer.parseInt(hText);
            int m = mText == null ? 0 : Integer.parseInt(mText);
            if (m < 0 || m > 59) return null;
            if (ampm != null) {
                if (h < 1 || h > 12) return null;
                boolean pm = ampm.equalsIgnoreCase("pm");
                if (h == 12) h = 0;
                if (pm) h += 12;
            } else {
                if (h < 0 || h > 23) return null;
            }
            return h * 60 + m;
        } catch (NumberFormatException bad) { return null; }
    }

    static String formatClock(int minutes) {
        int value = ((minutes % 1440) + 1440) % 1440;
        return String.format(Locale.ROOT, "%02d:%02d", value / 60, value % 60);
    }

    static String formatDuration(BigDecimal seconds) {
        long total = seconds.setScale(0, RoundingMode.HALF_UP).longValue();
        long h = total / 3600, m = (total % 3600) / 60, sec = total % 60;
        StringBuilder out = new StringBuilder();
        if (h > 0) out.append(h).append(" h");
        if (m > 0) { if (out.length() > 0) out.append(' '); out.append(m).append(" min"); }
        if (sec > 0 || out.length() == 0) { if (out.length() > 0) out.append(' '); out.append(sec).append(" s"); }
        return out.toString();
    }

    private static TemporalResult durationValue(ScreenFrame.Item item) throws Failure {
        String label = normalizeTemporal(item.label);
        BigDecimal total = BigDecimal.ZERO;
        Matcher range = TIME_RANGE.matcher(label);
        if (range.find()) {
            Integer start = clockMinutes(range.group(1), range.group(2), range.group(3));
            Integer end = clockMinutes(range.group(4), range.group(5), range.group(6));
            if (start == null || end == null || start.equals(end)
                || (range.group(2) == null && range.group(3) == null)
                || (range.group(5) == null && range.group(6) == null)
                || range.find())
                throw new Failure(Code.MISSING_EVIDENCE, "ambiguous_duration");
            // A labeled delay does not replace the visible scheduled journey.
            int elapsed = (end - start + 1440) % 1440;
            total = BigDecimal.valueOf(elapsed * 60L);
        } else {
            if (label.matches("(?is).*\\b(?:delay(?:ed)?|or|between)\\b.*"))
                throw new Failure(Code.MISSING_EVIDENCE, "ambiguous_duration");
            int previousEnd = -1, previousFactor = Integer.MAX_VALUE;
            Matcher token = DURATION_TOKEN.matcher(label);
            while (token.find()) {
                String unit = token.group(2).toLowerCase(Locale.ROOT);
                int factor = unit.startsWith("h") ? 3600 : unit.startsWith("m") ? 60 : 1;
                if (factor >= previousFactor || previousEnd >= 0 &&
                        !label.substring(previousEnd, token.start()).matches("(?i)\\s*(?:,|and)?\\s*"))
                    throw new Failure(Code.MISSING_EVIDENCE, "ambiguous_duration");
                total = total.add(new BigDecimal(token.group(1)).multiply(BigDecimal.valueOf(factor)));
                previousEnd = token.end();
                previousFactor = factor;
            }
        }
        if (total.signum() <= 0) throw new Failure(Code.MISSING_EVIDENCE, "missing_duration");
        String name = temporalName(item, label, VisualPlan.DURATION);
        return new TemporalResult(total, formatDuration(total));
    }

    private static TemporalResult timeValue(ScreenFrame.Item item) throws Failure {
        String label = normalizeTemporal(item.label);
        Matcher range = TIME_RANGE.matcher(label);
        if (range.find()) {
            Integer start = clockMinutes(range.group(1), range.group(2), range.group(3));
            boolean hasClockForm = range.group(2) != null || range.group(3) != null;
            if (start != null && hasClockForm) {
                return new TemporalResult(BigDecimal.valueOf(start), formatClock(start));
            }
        }
        Matcher ampm = CLOCK_AMPM.matcher(label);
        Integer found = null;
        while (ampm.find()) {
            Integer value = clockMinutes(ampm.group(1), ampm.group(2), ampm.group(3));
            if (value == null) throw new Failure(Code.MISSING_EVIDENCE, "invalid_time");
            if (found != null && !found.equals(value)) throw new Failure(Code.MISSING_EVIDENCE, "ambiguous_time");
            found = value;
        }
        if (found == null) {
            Matcher clock = CLOCK_24.matcher(label);
            while (clock.find()) {
                Integer value = clockMinutes(clock.group(1), clock.group(2), null);
                if (value == null) throw new Failure(Code.MISSING_EVIDENCE, "invalid_time");
                if (found != null && !found.equals(value)) throw new Failure(Code.MISSING_EVIDENCE, "ambiguous_time");
                found = value;
            }
        }
        if (found == null) throw new Failure(Code.MISSING_EVIDENCE, "missing_time");
        return new TemporalResult(BigDecimal.valueOf(found), formatClock(found));
    }

    private static String temporalName(ScreenFrame.Item item, String normalized, String basis) {
        String name = normalized;
        if (VisualPlan.DURATION.equals(basis)) {
            name = DURATION_TOKEN.matcher(name).replaceAll(" ").replaceAll("(?i)\\bdelay(?:ed)?\\b", " ");
            name = TIME_RANGE.matcher(name).replaceAll(" ");
        } else {
            name = TIME_RANGE.matcher(name).replaceAll(" ");
            name = CLOCK_AMPM.matcher(name).replaceAll(" ");
            name = CLOCK_24.matcher(name).replaceAll(" ");
        }
        List<String> kept = new ArrayList<>();
        for (String part : name.split("[·|•]")) {
            String piece = part.replaceAll("\\s+", " ").trim();
            if (piece.isEmpty() || piece.matches("[-–—:;,./()\\s]+")) continue;
            kept.add(piece);
        }
        String result = androidFreeJoin(kept);
        if (result.isEmpty()) result = item.label;
        if (result.codePointCount(0, result.length()) > 40)
            result = result.substring(0, result.offsetByCodePoints(0, 40)).trim();
        return result;
    }

    private static List<VisualPlan.RowValue> temporalRows(ScreenFrame frame, List<String> ids, String basis) throws Failure {
        boolean duration = VisualPlan.DURATION.equals(basis);
        List<VisualPlan.RowValue> out = new ArrayList<>();
        for (String id : ids) {
            ScreenFrame.Item item = frame.find(id);
            if (item == null) throw new Failure(Code.MALFORMED, "forged_reference");
            TemporalResult parsed = duration ? durationValue(item) : timeValue(item);
            String name = temporalName(item, normalizeTemporal(item.label), basis);
            out.add(new VisualPlan.RowValue(item.id, name, item.label, item.role, parsed.value, parsed.text));
        }
        return out;
    }

    // ------------------------------------------------------------------ local follow-ups

    private static final Pattern TOTAL_FOLLOW_UP = Pattern.compile(
        "(?i).*\\b(total|totals|overall|full price|full cost)\\b.*");
    private static final Pattern LITRE_FOLLOW_UP = Pattern.compile(
        "(?i).*\\b(per (litre|liter)|unit price|price per (litre|liter)|by volume)\\b.*");
    private static final Pattern NOT_BASIS = Pattern.compile(
        "(?i).*\\b(chart|graph|bar|plot|diagram|picture|timeline|arrow|highlight|email|draft|send|open|tap|click)\\b.*");

    /** Returns "total" or "per_litre" when an utterance asks to change comparison basis. */
    static String requestedBasis(String utterance) {
        if (utterance == null || utterance.length() > 160 || NOT_BASIS.matcher(utterance).matches()) return null;
        // Only resolve a correction when both sides clearly identify price bases.
        String basis = "(?:the )?(?:total|full price|unit price|per lit(?:re|er))";
        Matcher correction = Pattern.compile("(?i)^(?:(?:no|actually)[, ]+)?(?:i meant )?(" + basis
            + ")[, ]+not " + basis + "[.!]?$").matcher(utterance.trim());
        if (correction.matches()) utterance = correction.group(1);
        else if (utterance.matches("(?i).*\\b(?:not|never|don't|dont|cancel|stop)\\b.*")) return null;
        boolean total = TOTAL_FOLLOW_UP.matcher(utterance).matches();
        boolean litre = LITRE_FOLLOW_UP.matcher(utterance).matches();
        if (total == litre) return null;
        return total ? VisualPlan.TOTAL : VisualPlan.PER_LITRE;
    }

    static Outcome recompare(VisualPlan current, ScreenFrame fresh, String newBasis) {
        try {
            if (current == null || fresh == null) throw new Failure(Code.MISSING_EVIDENCE, "no_comparison");
            VisualPlan.Compare existing = current.compare();
            if (existing == null) throw new Failure(Code.UNSUPPORTED, "no_comparison");
            if (!existing.money()) throw new Failure(Code.UNSUPPORTED, "not_price_comparison");
            List<String> ids = new ArrayList<>();
            for (VisualPlan.RowValue row : existing.rows) {
                ScreenFrame.Item item = fresh.find(row.id);
                if (item == null || !item.label.equals(row.evidence))
                    throw new Failure(Code.STALE_SNAPSHOT, "row_changed");
                ids.add(row.id);
            }
            if (newBasis.equals(existing.basis)) return Outcome.ok(current);
            VisualPlan.Compare next = comparison(rows(fresh, ids), newBasis);
            List<VisualPlan.Part> parts = new ArrayList<>();
            for (VisualPlan.Part part : current.parts) {
                if (part instanceof VisualPlan.Compare) parts.add(next);
                else if (part instanceof VisualPlan.Card) {
                    VisualPlan.Card oldCard = (VisualPlan.Card) part;
                    parts.add(new VisualPlan.Card(recompareTitle(oldCard.title, newBasis),
                        recompareBody(oldCard.body, newBasis)));
                } else if (part instanceof VisualPlan.Chart) {
                    VisualPlan.Chart old = (VisualPlan.Chart) part;
                    List<String> chartIds = new ArrayList<>();
                    for (VisualPlan.BarValue bar : old.bars) {
                        ScreenFrame.Item item = fresh.find(bar.id);
                        if (item == null) throw new Failure(Code.STALE_SNAPSHOT, "chart_row_changed");
                        chartIds.add(bar.id);
                    }
                    parts.add(chart(rows(fresh, chartIds), newBasis));
                } else if (part instanceof VisualPlan.Highlight) {
                    List<String> marked = new ArrayList<>(next.tie ? next.lowestIds
                        : Collections.singletonList(next.winnerId));
                    parts.add(new VisualPlan.Highlight(marked, labels(fresh, marked)));
                } else if (part instanceof VisualPlan.Question) {
                    // A local basis switch retires any displayed choice mapping.
                } else if (part instanceof VisualPlan.Timeline) {
                    VisualPlan.Timeline old = (VisualPlan.Timeline) part;
                    if (!VisualPlan.PER_LITRE.equals(old.metric) && !VisualPlan.TOTAL.equals(old.metric))
                        return Outcome.fail(Code.UNSUPPORTED, "unsupported_follow_up");
                    List<String> timelineIds = new ArrayList<>();
                    for (VisualPlan.TimelineEntry entry : old.entries) {
                        ScreenFrame.Item item = fresh.find(entry.id);
                        if (item == null || !item.label.equals(entry.evidence))
                            throw new Failure(Code.STALE_SNAPSHOT, "timeline_row_changed");
                        timelineIds.add(entry.id);
                    }
                    parts.add(buildTimeline(newBasis, moneyRowsForBasis(rows(fresh, timelineIds), newBasis)));
                } else if (part instanceof VisualPlan.Arrow) {
                    if (next.tie) continue;
                    VisualPlan.Arrow old = (VisualPlan.Arrow) part;
                    String label = old.label.replaceAll("(?i)unit price", "total price")
                        .replaceAll("(?i)per litre", "total");
                    if (VisualPlan.PER_LITRE.equals(newBasis)) {
                        label = label.replaceAll("(?i)total price", "unit price");
                    }
                    if (label.length() > 28) label = label.substring(0, 28).trim();
                    if (label.isEmpty()) label = VisualPlan.PER_LITRE.equals(newBasis) ? "Lower unit price" : "Lower total";
                    parts.add(new VisualPlan.Arrow(next.winnerId, label, fresh.find(next.winnerId).label));
                } else {
                    return Outcome.fail(Code.UNSUPPORTED, "unsupported_follow_up");
                }
            }
            return Outcome.ok(new VisualPlan(false, parts, VisualPlan.summarize(parts)));
        } catch (Failure failure) {
            return new Outcome(null, failure);
        }
    }

    private static String recompareTitle(String title, String basis) {
        String out;
        if (VisualPlan.TOTAL.equals(basis)) {
            if (title.matches("(?i)price per[- ](litre|liter)")) return "Total price";
            out = title.replaceAll("(?i)per[- ](litre|liter)", "total").replaceAll("(?i)unit price", "total price");
        } else {
            if (title.matches("(?i)(total|totals) price")) return "Price per litre";
            out = title.replaceAll("(?i)total price", "unit price").replaceAll("(?i)\\btotal\\b", "per litre");
        }
        return out.length() <= 48 && !out.isEmpty() ? out : title;
    }

    private static String recompareBody(String body, String basis) {
        String out;
        if (VisualPlan.TOTAL.equals(basis)) {
            if (body.matches("(?i)compare the same volume\\.?")) return "Compare the totals.";
            out = body.replaceAll("(?i)per[- ](litre|liter)", "total").replaceAll("(?i)unit prices?", "total prices");
        } else {
            if (body.matches("(?i)compare the totals\\.?")) return "Compare the same volume.";
            out = body.replaceAll("(?i)total prices?", "unit price").replaceAll("(?i)\\btotals?\\b", "per litre");
        }
        if (out.length() > 0 && Character.isLowerCase(out.charAt(0)) && body.length() > 0 && Character.isUpperCase(body.charAt(0))) {
            out = Character.toUpperCase(out.charAt(0)) + out.substring(1);
        }
        return out.length() <= 180 ? out : body;
    }

    static Outcome followUp(VisualPlan current, ScreenFrame fresh, String utterance) {
        String basis = requestedBasis(utterance);
        if (basis == null || current == null || current.compare() == null) return null;
        return recompare(current, fresh, basis);
    }

    private static final Pattern DISMISS = Pattern.compile(
        "(?i)^(?:please )?(?:dismiss|close(?: it| this| that)?|clear(?: it| this| that| the overlay)?|"
            + "hide(?: it| this| that| the overlay)?|remove (?:it|this|that|the overlay)|stop showing(?: it| this)?|"
            + "go away|never ?mind|cancel(?: that| this)?|done|that'?s all|thanks,? that'?s all)[.!]?$");

    static boolean dismissCommand(String text) {
        return text != null && DISMISS.matcher(text.trim()).matches();
    }

    private static final Pattern OFFLINE = Pattern.compile(
        "(?i)^(?:please[, ]+)?(?:go off ?lines?|switch to offline(?: mode)?|use offline(?: mode)?|"
            + "(?:turn|switch) off (?:deepseek|the cloud|cloud|online|network)|"
            + "disable (?:deepseek|the cloud|cloud|provider|online)|"
            + "stop using (?:the )?(?:cloud|network)|privacy mode|keep (?:this|it) (?:private|local)|"
            + "(?:stop|disable|turn off|switch off) (?:screen sharing|sharing(?: (?:my|the|this) screen)?|sending (?:my|the|this) screen)|"
            + "(?:do not|don['’ ]?t) (?:share|send) (?:this|it|my screen)(?: anymore)?)(?: please)?[.!?]?$");

    static boolean offlineCommand(String text) {
        return text != null && OFFLINE.matcher(text.trim()).matches();
    }

    private static final Pattern ORDINAL = Pattern.compile(
        "^(?:choose |pick |select |open |use |go with )?(?:the )?(?:number |option |choice |result )?"
            + "(first|second|third|fourth|1st|2nd|3rd|4th|one|two|three|four|1|2|3|4|last)"
            + "(?: one| option| choice| result)?$");

    /** Resolve a spoken ordinal against a displayed one-based mapping. Never accepts free-form text. */
    static int ordinal(String text, int count) {
        if (count < 2 || count > 4 || text == null) return -1;
        String s = text.trim().toLowerCase(Locale.ROOT).replace('’', '\'')
            .replaceAll("[.!?,]+$", "").replaceAll("\\s+", " ");
        Matcher m = ORDINAL.matcher(s);
        if (!m.matches()) return -1;
        String word = m.group(1);
        if (word.equals("last")) return count - 1;
        int index;
        switch (word) {
            case "first": case "1st": case "one": case "1": index = 0; break;
            case "second": case "2nd": case "two": case "2": index = 1; break;
            case "third": case "3rd": case "three": case "3": index = 2; break;
            default: index = 3; break;
        }
        return index < count ? index : -1;
    }

    /** Resolve a spoken ordinal to a currently displayed choice id, or null. */
    static String selectChoice(VisualPlan plan, String utterance) {
        if (plan == null || plan.question() == null) return null;
        int index = ordinal(utterance, plan.question().choices.size());
        if (index < 0) return null;
        return plan.question().choices.get(index).id;
    }

    // ------------------------------------------------------------------ request routing

    private static final String VALUE_TERMS =
        "price|prices|cost|costs|costing|cheaper|cheapest|expensive|value|deal|deals|buy|buying|bought|money|"
            + "save|saving|savings|worth|bargain|per[- ]litre|per[- ]liter|unit price|total|totals|spend|budget|"
            + "more for (?:my|the|your) money|best price|lowest price|highest price";
    private static final String TIME_TERMS =
        "break|breaks|duration|durations|how long|lasts?|longest break|longest rest|longest time|longest duration|"
            + "longest shift|longest option|shortest break|shortest rest|shortest time|shortest duration|"
            + "soonest|earliest|latest|arrives?|arrival|departs?|departure|departures|schedule|itinerary|time off|"
            + "rest|shift|shifts|before (?:nine|noon|midnight|one|two|three|four|five|six|seven|eight|ten|eleven|twelve|\\d{1,2})|"
            + "after (?:nine|noon|midnight|one|two|three|four|five|six|seven|eight|ten|eleven|twelve|\\d{1,2})|"
            + "by (?:nine|noon|midnight|\\d{1,2})|faster|slower|quicker";
    private static final Pattern SCREEN_REQUEST = Pattern.compile(
        "(?is).*\\b(compare|comparison|versus|vs\\.?|difference|cheaper|cheapest|per[- ](?:litre|liter)|unit price|"
            + "better (?:buy|value|deal)|best (?:buy|value|deal)|worse value|more for (?:my|the|your) money|worth it|"
            + "this screen|the screen|on screen|visible|shown|listed|on this screen|on the screen|"
            + "this page|what am i looking at|what needs my attention here|which costs (?:less|more)|"
            + "where (?:do|can) i (?:change|edit|update) my (?:delivery|shipping|billing) address|"
            + "can i make it by (?:one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|noon|midnight|\\d{1,2})|"
            + "this row|that row|this item|that item|this option|that option|these (?:rows|items|options|products|prices|times|breaks|shifts)|"
            + "those (?:rows|items|options|products|prices|times|breaks|shifts)|that (?:arrival|row|item|option|price|time|value|one)|"
            + "the (?:first|second|third|fourth|last|other|next) one|row \\d|option \\d|item \\d|"
            + "highlight|point to|point at|arrow|annotate|mark (?:the|this|that|it)|"
            + "chart|graph|bar chart|timeline|rank|ranked|sort|order(?:ed)? by|"
            + "show (?:me )?(?:the )?(?:difference|comparison|totals?|prices?|costs?|times?|schedule|breaks?|durations?|how .* compare)|"
            + "totals compare|total instead|per[- ](?:litre|liter) instead|how long (?:is|does|will) (?:this|that|it|the trip)|duration|schedule|itinerary|"
            + "arrives?|arrival|departs?|departure|before (?:nine|noon|midnight|\\d{1,2})|after (?:nine|noon|midnight|\\d{1,2})|"
            + "earliest|latest|soonest|longest|shortest|faster|slower|quicker|break|breaks|shift|shifts|time off|"
            + "which (?:one|ones|option|options|row|rows|item|items|product|products|plan|plans|gives|offers|has|have|takes|lasts|comes|gets|should)|"
            + "most expensive|least expensive|read (?:this|the screen|it)|summari[sz]e (?:this|the screen)|"
            + "explain (?:this|that|the screen|these)|dismiss|what does (?:this|it) say)\\b.*");

    static boolean screenDependent(String request) {
        if (request == null || request.trim().isEmpty() || request.length() > 600) return false;
        String text = request.trim();
        if (text.matches("(?i).*\\b(?:unlabelled|unlabeled|icon|icons|screenshot|screen image|in this picture|on this page|on this screen)\\b.*"))return true;
        if (SCREEN_REQUEST.matcher(text).matches()) {
            // A bare general-knowledge superlative ("Which is the longest river?") is not screen evidence.
            if (text.matches("(?is).*\\b(?:river|mountain|planet|country|city|ocean|animal|building|language|president|person|movie|film|book|song|team|player)\\b.*")
                && !text.matches("(?is).*\\b(?:this|that|these|those|on screen|visible|shown|listed|here|option|row|item|break|schedule|shift|price|cost|money|total)\\b.*"))
                return false;
            return true;
        }
        return false;
    }

    static boolean askedForDraft(String request) {
        return request != null && request.length() <= 600
            && request.matches("(?is).*\\b(write|draft|compose|prepare|create|reply|email)\\b.*");
    }

    // ------------------------------------------------------------------ strict field helpers

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asObject(Object value, String field) throws Failure {
        if (!(value instanceof Map)) throw new Failure(Code.MALFORMED, field);
        return (Map<String, Object>) value;
    }

    private static void exactKeys(Map<String, Object> map, String field, String... keys) throws Failure {
        Set<String> expected = new HashSet<>(java.util.Arrays.asList(keys));
        if (map.size() != expected.size() || !expected.containsAll(map.keySet()))
            throw new Failure(Code.MALFORMED, field + "_fields");
    }

    private static void versionOne(Map<String, Object> root) throws Failure {
        Object value = root.get("version");
        if (!(value instanceof BigDecimal)) throw new Failure(Code.MALFORMED, "version");
        BigDecimal number = (BigDecimal) value;
        if (number.scale() != 0 || number.compareTo(BigDecimal.ONE) != 0)
            throw new Failure(Code.UNSUPPORTED, "version");
    }

    private static String basis(Object value) throws Failure {
        if (!(value instanceof String)) throw new Failure(Code.MALFORMED, "basis");
        String basis = (String) value;
        if (!basis.equals(VisualPlan.PER_LITRE) && !basis.equals(VisualPlan.TOTAL)
            && !basis.equals(VisualPlan.DURATION) && !basis.equals(VisualPlan.TIME))
            throw new Failure(Code.MALFORMED, "basis");
        return basis;
    }

    private static String metricBasis(Object value) throws Failure {
        String metric = basis(value);
        if (VisualPlan.TIME.equals(metric)) throw new Failure(Code.MALFORMED, "metric");
        return metric;
    }

    private static String id(Object value, ScreenFrame frame) throws Failure {
        if (!(value instanceof String) || ((String) value).length() > 6) throw new Failure(Code.MALFORMED, "id");
        String id = (String) value;
        if (frame == null || frame.find(id) == null) throw new Failure(Code.MALFORMED, "forged_reference");
        return id;
    }

    private static List<String> ids(Object value, ScreenFrame frame, int min, int max) throws Failure {
        if (!(value instanceof List)) throw new Failure(Code.MALFORMED, "ids");
        List<?> list = (List<?>) value;
        if (list.size() < min || list.size() > max) throw new Failure(Code.MALFORMED, "ids_count");
        List<String> ids = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Object entry : list) {
            String id = id(entry, frame);
            if (!seen.add(id)) throw new Failure(Code.MALFORMED, "duplicate_id");
            ids.add(id);
        }
        return ids;
    }

    private static List<String> labels(ScreenFrame frame, List<String> ids) {
        List<String> labels = new ArrayList<>();
        for (String id : ids) labels.add(frame.find(id).label);
        return labels;
    }

    private static final Pattern MARKUP = Pattern.compile(
        "(?i)<[^>]*>|&(?:#\\d+|#x[0-9a-f]+|[a-z][a-z0-9]{1,10});|`{1,3}|\\*\\*|__");
    private static final Pattern URL = Pattern.compile(
        "(?i)(?:[a-z][a-z0-9+.-]{1,15}://|www\\.|javascript:|data:)\\S*");

    static String plain(Object value, int max, String field, boolean allowEmpty) throws Failure {
        if (!(value instanceof String)) throw new Failure(Code.MALFORMED, field);
        String raw = (String) value;
        if (raw.length() > max * 4 + 16) throw new Failure(Code.MALFORMED, field + "_length");
        StringBuilder normalized = new StringBuilder();
        boolean space = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c < 0x20 || c == 0x7f || (c >= 0x80 && c <= 0x9f) || c == '\u2028' || c == '\u2029'
                || (Character.getType(c) == Character.FORMAT)) throw new Failure(Code.MALFORMED, field + "_control");
            if (Character.isWhitespace(c) || c == '\u00a0' || c == '\u202f') { space = normalized.length() > 0; continue; }
            if (space) { normalized.append(' '); space = false; }
            normalized.append(c);
        }
        String text = normalized.toString();
        int length = text.codePointCount(0, text.length());
        if ((!allowEmpty && length == 0) || length > max) throw new Failure(Code.MALFORMED, field + "_length");
        if (MARKUP.matcher(text).find() || URL.matcher(text).find())
            throw new Failure(Code.MALFORMED, field + "_markup");
        return text;
    }

    private static boolean grounded(String rowLabel, String choiceLabel) {
        String row = rowLabel.toLowerCase(Locale.ROOT);
        String choice = choiceLabel.toLowerCase(Locale.ROOT);
        if (choice.length() < 2 || choice.length() > row.length()) return false;
        int from = 0;
        while (true) {
            int at = row.indexOf(choice, from);
            if (at < 0) return false;
            int end = at + choice.length();
            boolean left = at == 0 || !Character.isLetterOrDigit(row.codePointBefore(at));
            boolean right = end == row.length() || !Character.isLetterOrDigit(row.codePointAt(end));
            if (left && right) return true;
            from = at + 1;
        }
    }
}
