package com.pocketharness.live;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Immutable, checked visual plan. Numeric values (prices, durations, clock
 * times, ranks) are computed locally in {@link VisualPlanner}; renderers only
 * display these fields.
 */
final class VisualPlan {
    static final String PER_LITRE = "per_litre";
    static final String TOTAL = "total";
    static final String DURATION = "duration";
    static final String TIME = "time";

    abstract static class Part {
        final String type;
        Part(String type) { this.type = type; }
    }

    static final class Card extends Part {
        final String title, body;
        Card(String title, String body) {
            super("card");
            this.title = title;
            this.body = body;
        }
    }

    static final class RowValue {
        final String id, name, evidence, role;
        final BigDecimal volumeMl, total, perLitre, shown;
        final String currency;
        final String shownText;

        RowValue(String id, String name, String evidence, String role, BigDecimal volumeMl,
                 BigDecimal total, BigDecimal perLitre, BigDecimal shown, String currency, String shownText) {
            this.id = id;
            this.name = name;
            this.evidence = evidence;
            this.role = role;
            this.volumeMl = volumeMl;
            this.total = total;
            this.perLitre = perLitre;
            this.shown = shown;
            this.currency = currency;
            this.shownText = shownText;
        }

        /** Temporal row (duration in seconds or clock time in minutes since midnight). */
        RowValue(String id, String name, String evidence, String role, BigDecimal shown, String shownText) {
            this(id, name, evidence, role, null, null, null, shown, "", shownText);
        }

        String displayName() { return name.isEmpty() ? evidence : name; }
    }

    static final class Compare extends Part {
        final String basis;
        final List<RowValue> rows;
        final String winnerId;
        final List<String> lowestIds;   // winner ids (cheapest / longest / earliest); ties contain all
        final boolean tie;
        final BigDecimal saving;
        final String savingText;
        final String highestId;         // opposite extreme used in comparisons

        Compare(String basis, List<RowValue> rows, String winnerId, List<String> lowestIds,
                boolean tie, BigDecimal saving, String savingText, String highestId) {
            super("compare");
            this.basis = basis;
            this.rows = Collections.unmodifiableList(new ArrayList<>(rows));
            this.winnerId = winnerId;
            this.lowestIds = Collections.unmodifiableList(new ArrayList<>(lowestIds));
            this.tie = tie;
            this.saving = saving;
            this.savingText = savingText;
            this.highestId = highestId;
        }

        RowValue row(String id) {
            for (RowValue row : rows) if (row.id.equals(id)) return row;
            return null;
        }

        boolean money() { return PER_LITRE.equals(basis) || TOTAL.equals(basis); }
        boolean duration() { return DURATION.equals(basis); }
        boolean time() { return TIME.equals(basis); }
    }

    static final class Highlight extends Part {
        final List<String> ids, labels;
        Highlight(List<String> ids, List<String> labels) {
            super("highlight");
            this.ids = Collections.unmodifiableList(new ArrayList<>(ids));
            this.labels = Collections.unmodifiableList(new ArrayList<>(labels));
        }
    }

    static final class Arrow extends Part {
        final String id, label, targetLabel;
        Arrow(String id, String label, String targetLabel) {
            super("arrow");
            this.id = id;
            this.label = label;
            this.targetLabel = targetLabel;
        }
    }

    static final class BarValue {
        final String id, name, text;
        final BigDecimal value;
        final double fraction; // 0..1 zero-based bar length
        BarValue(String id, String name, BigDecimal value, String text, double fraction) {
            this.id = id;
            this.name = name;
            this.value = value;
            this.text = text;
            this.fraction = fraction;
        }
    }

    static final class Chart extends Part {
        final String metric, unit;
        final List<BarValue> bars;
        final BigDecimal max;
        final String maxText;
        Chart(String metric, String unit, List<BarValue> bars, BigDecimal max, String maxText) {
            super("chart");
            this.metric = metric;
            this.unit = unit;
            this.bars = Collections.unmodifiableList(new ArrayList<>(bars));
            this.max = max;
            this.maxText = maxText;
        }
    }

    static final class Choice {
        final String id, label;
        Choice(String id, String label) {
            this.id = id;
            this.label = label;
        }
    }

    static final class Question extends Part {
        final List<Choice> choices;
        Question(List<Choice> choices) {
            super("ask");
            this.choices = Collections.unmodifiableList(new ArrayList<>(choices));
        }
        Choice choice(int index) { return index >= 0 && index < choices.size() ? choices.get(index) : null; }
        int indexOf(String id) {
            for (int i = 0; i < choices.size(); i++) if (choices.get(i).id.equals(id)) return i;
            return -1;
        }
    }

    /** One row of a locally ranked timeline (time, duration, or price). */
    static final class TimelineEntry {
        final int rank;
        final String id, name, evidence, valueText;
        final BigDecimal value;
        final boolean tied;
        TimelineEntry(int rank, String id, String name, String evidence, BigDecimal value, String valueText, boolean tied) {
            this.rank = rank;
            this.id = id;
            this.name = name;
            this.evidence = evidence;
            this.value = value;
            this.valueText = valueText;
            this.tied = tied;
        }
    }

    static final class Timeline extends Part {
        final String metric;
        final List<TimelineEntry> entries;
        Timeline(String metric, List<TimelineEntry> entries) {
            super("timeline");
            this.metric = metric;
            this.entries = Collections.unmodifiableList(new ArrayList<>(entries));
        }
    }

    /** Test-only or developer-registered visual part. Renderers must be registered separately. */
    static final class Extension extends Part {
        final Map<String, Object> fields;
        Extension(String type, Map<String, Object> fields) {
            super(type);
            this.fields = immutableMap(fields);
        }
        private static Object freeze(Object value) {
            if (value instanceof Map) return immutableMap((Map<?, ?>) value);
            if (value instanceof List) {
                List<Object> out = new ArrayList<>();
                for (Object item : (List<?>) value) out.add(freeze(item));
                return Collections.unmodifiableList(out);
            }
            if (value instanceof BigDecimal) {
                BigDecimal number = (BigDecimal) value;
                try { return number.longValueExact(); } catch (ArithmeticException ignored) { return number; }
            }
            return value;
        }
        private static Map<String, Object> immutableMap(Map<?, ?> source) {
            Map<String, Object> out = new LinkedHashMap<>();
            if (source != null) for (Map.Entry<?, ?> e : source.entrySet()) out.put(String.valueOf(e.getKey()), freeze(e.getValue()));
            return Collections.unmodifiableMap(out);
        }
    }

    final boolean dismiss;
    final List<Part> parts;
    final String summary;

    VisualPlan(boolean dismiss, List<Part> parts, String summary) {
        this.dismiss = dismiss;
        this.parts = Collections.unmodifiableList(new ArrayList<>(parts));
        this.summary = summary == null ? "" : summary;
    }

    static VisualPlan dismiss() { return new VisualPlan(true, Collections.emptyList(), "Dismissed."); }

    boolean isEmpty() { return !dismiss && parts.isEmpty(); }

    <T extends Part> T part(Class<T> kind) {
        for (Part part : parts) if (kind.isInstance(part)) return kind.cast(part);
        return null;
    }

    Card card() { return part(Card.class); }
    Compare compare() { return part(Compare.class); }
    Highlight highlight() { return part(Highlight.class); }
    Arrow arrow() { return part(Arrow.class); }
    Chart chart() { return part(Chart.class); }
    Question question() { return part(Question.class); }
    Timeline timeline() { return part(Timeline.class); }

    boolean marksOnly() {
        if (parts.isEmpty()) return false;
        for (Part part : parts) {
            if (!(part instanceof Highlight || part instanceof Arrow)) return false;
        }
        return true;
    }

    boolean hasMarks() { return highlight() != null || arrow() != null; }

    List<String> markedIds() {
        List<String> ids = new ArrayList<>();
        Highlight highlight = highlight();
        if (highlight != null) for (String id : highlight.ids) if (!ids.contains(id)) ids.add(id);
        Arrow arrow = arrow();
        if (arrow != null && !ids.contains(arrow.id)) ids.add(arrow.id);
        Question question = question();
        if (question != null) for (Choice choice : question.choices) if (!ids.contains(choice.id)) ids.add(choice.id);
        return ids;
    }

    static final String[] SYMBOLS = {"USD", "EUR", "GBP", "JPY", "INR", "CAD", "AUD"};
    static final String[] SYMBOL_TEXT = {"$", "€", "£", "¥", "₹", "CA$", "A$"};

    static String symbol(String currency) {
        for (int i = 0; i < SYMBOLS.length; i++) if (SYMBOLS[i].equals(currency)) return SYMBOL_TEXT[i];
        return currency + " ";
    }

    static String money(BigDecimal amount, String currency) {
        return symbol(currency) + amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    static String moneyValue(BigDecimal amount, String currency, boolean perLitre) {
        return money(amount, currency) + (perLitre ? "/L" : "");
    }

    static String metricLabel(String metric) {
        if (PER_LITRE.equals(metric)) return "per litre";
        if (DURATION.equals(metric)) return "duration";
        if (TIME.equals(metric)) return "time";
        return "total";
    }

    static final class Builder {
        boolean dismiss;
        final List<Part> parts = new ArrayList<>();

        Builder add(Part part) { parts.add(part); return this; }

        VisualPlan build() {
            if (dismiss) return VisualPlan.dismiss();
            return new VisualPlan(false, parts, summarize(parts));
        }
    }

    static VisualPlan.Builder builder() { return new Builder(); }

    static String summarize(List<Part> parts) {
        StringBuilder out = new StringBuilder();
        for (Part part : parts) {
            String line = null;
            if (part instanceof Compare) line = summarizeCompare((Compare) part);
            else if (part instanceof Chart) line = summarizeChart((Chart) part);
            else if (part instanceof Question) line = summarizeQuestion((Question) part);
            else if (part instanceof Timeline) line = summarizeTimeline((Timeline) part);
            else if (part instanceof Arrow) {
                Arrow arrow = (Arrow) part;
                line = arrow.label + ": " + arrow.targetLabel + ".";
            } else if (part instanceof Highlight) {
                Highlight highlight = (Highlight) part;
                if (highlight.labels.size() == 1) line = "Highlighted " + highlight.labels.get(0) + ".";
                else if (!highlight.labels.isEmpty()) line = "Highlighted " + highlight.labels.size() + " items.";
            } else if (part instanceof Card) {
                Card card = (Card) part;
                line = card.title + (card.body.isEmpty() ? "." : ": " + card.body);
            }
            if (line == null || line.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(line);
            if (out.length() >= 300) break;
        }
        String text = out.toString().trim();
        if (text.length() > 340) text = text.substring(0, 337).trim() + "…";
        return text;
    }

    private static String listNames(List<RowValue> rows, List<String> ids) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            RowValue row = null;
            for (RowValue candidate : rows) if (candidate.id.equals(ids.get(i))) row = candidate;
            if (row == null) continue;
            if (out.length() > 0) out.append(i == ids.size() - 1 ? " and " : ", ");
            out.append(row.displayName());
        }
        return out.toString();
    }

    private static String summarizeCompare(Compare compare) {
        if (compare.duration()) return summarizeDurationCompare(compare);
        if (compare.time()) return summarizeTimeCompare(compare);
        boolean perLitre = PER_LITRE.equals(compare.basis);
        String unit = perLitre ? " per litre" : "";
        List<RowValue> rows = compare.rows;
        RowValue lowest = null, highest = null;
        for (RowValue row : rows) {
            if (lowest == null || row.shown.compareTo(lowest.shown) < 0) lowest = row;
            if (highest == null || row.shown.compareTo(highest.shown) > 0) highest = row;
        }
        if (lowest == null || highest == null) return null;
        if (compare.tie) {
            String names = listNames(rows, compare.lowestIds);
            return names + (compare.lowestIds.size() > 1 ? " tie at " : " is lowest at ")
                + money(lowest.shown, lowest.currency) + (perLitre ? "/L" : "") + unit + ".";
        }
        RowValue winner = compare.row(compare.winnerId);
        if (winner == null) return null;
        String currency = winner.currency;
        if (rows.size() == 2) {
            return winner.displayName() + " is " + compare.savingText + unit + " cheaper: "
                + money(winner.shown, currency) + (perLitre ? "/L" : "") + " versus "
                + highest.displayName() + " at " + money(highest.shown, currency) + (perLitre ? "/L" : "") + ".";
        }
        return winner.displayName() + " is cheapest" + unit + " at " + money(winner.shown, currency)
            + (perLitre ? "/L" : "") + ", saving " + compare.savingText + unit + " versus "
            + highest.displayName() + " at " + money(highest.shown, currency) + (perLitre ? "/L" : "") + ".";
    }

    private static String summarizeDurationCompare(Compare compare) {
        List<RowValue> rows = compare.rows;
        RowValue longest = null, shortest = null;
        for (RowValue row : rows) {
            if (longest == null || row.shown.compareTo(longest.shown) > 0) longest = row;
            if (shortest == null || row.shown.compareTo(shortest.shown) < 0) shortest = row;
        }
        if (longest == null || shortest == null) return null;
        if (compare.tie) return listNames(rows, compare.lowestIds) + " tie at " + longest.shownText + ".";
        RowValue winner = compare.row(compare.winnerId);
        if (winner == null) return null;
        return winner.displayName() + " is longest at " + winner.shownText + ", " + compare.savingText
            + " longer than " + shortest.displayName() + " at " + shortest.shownText + ".";
    }

    private static String summarizeTimeCompare(Compare compare) {
        List<RowValue> rows = compare.rows;
        RowValue earliest = null, latest = null;
        for (RowValue row : rows) {
            if (earliest == null || row.shown.compareTo(earliest.shown) < 0) earliest = row;
            if (latest == null || row.shown.compareTo(latest.shown) > 0) latest = row;
        }
        if (earliest == null || latest == null) return null;
        if (compare.tie) return listNames(rows, compare.lowestIds) + " tie at " + earliest.shownText + ".";
        RowValue winner = compare.row(compare.winnerId);
        if (winner == null) return null;
        return winner.displayName() + " is earliest at " + winner.shownText + ", " + compare.savingText
            + " before " + latest.displayName() + " at " + latest.shownText + ".";
    }

    private static String summarizeChart(Chart chart) {
        String label;
        if (PER_LITRE.equals(chart.metric)) label = "Per litre";
        else if (DURATION.equals(chart.metric)) label = "Durations";
        else label = "Totals";
        StringBuilder out = new StringBuilder(label).append(": ");
        for (int i = 0; i < chart.bars.size(); i++) {
            BarValue bar = chart.bars.get(i);
            if (i > 0) out.append(", ");
            out.append(bar.name).append(' ').append(bar.text);
        }
        return out.append('.').toString();
    }

    private static String summarizeQuestion(Question question) {
        StringBuilder out = new StringBuilder("Choose one: ");
        for (int i = 0; i < question.choices.size(); i++) {
            if (i > 0) out.append(", ");
            out.append(question.choices.get(i).label);
        }
        return out.append('.').toString();
    }

    private static String summarizeTimeline(Timeline timeline) {
        StringBuilder out = new StringBuilder("Ranked by ").append(metricLabel(timeline.metric)).append(": ");
        for (int i = 0; i < timeline.entries.size(); i++) {
            TimelineEntry entry = timeline.entries.get(i);
            if (i > 0) out.append("; ");
            out.append(entry.rank).append(". ").append(entry.name).append(' ').append(entry.valueText);
        }
        return out.append('.').toString();
    }

    static String lower(String s) { return s.toLowerCase(Locale.ROOT); }
}
