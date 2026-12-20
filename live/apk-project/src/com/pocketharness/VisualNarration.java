package com.pocketharness.live;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** A short spoken turn from validated values, independent of how many visual layers show them. */
final class VisualNarration {
    private VisualNarration() {}

    static String line(VisualPlan plan, String fallback) {
        if (fallback == null) return "";
        String text = fallback;
        if (plan != null && fallback.equals(plan.summary)) {
            if (plan.question() != null) {
                StringBuilder ask = new StringBuilder("Which one? ");
                int i = 0;
                for (VisualPlan.Choice choice : plan.question().choices) {
                    ask.append(++i).append(", ").append(choice.label).append(". ");
                }
                text = ask.append("Say the number.").toString();
            } else if (plan.compare() != null) {
                text = comparison(plan.compare(), fallback);
            } else if (plan.timeline() != null && !plan.timeline().entries.isEmpty()) {
                VisualPlan.Timeline timeline = plan.timeline();
                VisualPlan.TimelineEntry first = timeline.entries.get(0);
                if (!first.tied) {
                    String lead = VisualPlan.TIME.equals(timeline.metric) ? " is earliest at "
                        : VisualPlan.DURATION.equals(timeline.metric) ? " is longest at " : " costs the least at ";
                    text = first.name + lead + first.valueText + ".";
                }
            } else if (plan.card() != null && plan.chart() == null && plan.highlight() == null) {
                VisualPlan.Card card = plan.card();
                text = card.body.isEmpty() ? card.title : card.title.replaceFirst("[.!?]?$", ".") + " " + card.body;
            }
        }
        text = text.replace(" · ", ", ").replace("/L per litre", " per litre")
            .replaceAll("(?<=\\d)/L\\b", " per litre")
            .replaceAll("\\b1 h\\b", "1 hour").replaceAll("(?<=\\d) h\\b", " hours")
            .replaceAll("\\b1 min\\b", "1 minute").replaceAll("(?<=\\d) min\\b", " minutes")
            .replaceAll("\\b1 s\\b", "1 second").replaceAll("(?<=\\d) s\\b", " seconds")
            .replaceAll("\\s+", " ").trim();
        if (text.length() <= 340) return text;
        int end = text.lastIndexOf(' ', 336);
        return end > 0 ? text.substring(0, end) + "…" : "The details are on screen.";
    }

    private static String comparison(VisualPlan.Compare c, String fallback) {
        if (c.lowestIds.isEmpty()) return fallback;
        VisualPlan.RowValue best = c.row(c.lowestIds.get(0)), other = c.row(c.highestId);
        if (best == null || other == null) return fallback;
        String unit = VisualPlan.PER_LITRE.equals(c.basis) ? " per litre" : "";
        String value = c.money() ? money(best.shown, best.currency) + unit : best.shownText;
        if (c.tie) {
            StringBuilder names = new StringBuilder();
            for (String id : c.lowestIds) {
                VisualPlan.RowValue tied = c.row(id);
                if (tied == null) return fallback;
                if (names.length() > 0) names.append(id.equals(c.lowestIds.get(c.lowestIds.size()-1)) ? " and " : ", ");
                names.append(tied.displayName());
            }
            return names + " tie at " + value + ".";
        }
        if (c.money()) {
            return best.displayName() + " costs the least at " + value + ". That's "
                + money(c.saving, best.currency) + unit + " less than " + other.displayName() + ".";
        }
        String difference = c.duration() ? ("longest".equals(c.direction) ? " longer than " : " shorter than ")
            : ("earliest".equals(c.direction) ? " before " : " after ");
        return best.displayName() + " is " + c.direction + " at " + value + ". That's "
            + c.savingText + difference + other.displayName() + ".";
    }

    private static String money(BigDecimal value, String currency) {
        BigDecimal amount = value.setScale(2, RoundingMode.HALF_UP);
        String n = amount.stripTrailingZeros().toPlainString();
        boolean one = amount.compareTo(BigDecimal.ONE) == 0;
        if ("INR".equals(currency)) return n + (one ? " rupee" : " rupees");
        if ("JPY".equals(currency)) return n + " yen";
        if ("EUR".equals(currency)) return n + (one ? " euro" : " euros");
        if ("GBP".equals(currency)) return n + (one ? " pound" : " pounds");
        if ("USD".equals(currency) && amount.signum()>0 && amount.compareTo(BigDecimal.ONE)<0) {
            int cents=amount.movePointRight(2).intValue();
            return cents + (cents==1 ? " cent" : " cents");
        }
        return VisualPlan.money(amount, currency);
    }
}
