package com.pocketharness.live;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Deterministic JVM checks for the pure-Java visual core (Role B / A contracts). */
public final class VisualCoreTest {
    private static int checks;
    private static ScreenFrame frame;
    private static ScreenFrame trainFrame;

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        checks++;
    }

    private static ScreenFrame frameOf(String... labels) {
        List<ScreenFrame.Item> items = new ArrayList<>();
        for (int i = 0; i < labels.length; i++) {
            String role = labels[i].contains("·") ? "row" : "text";
            items.add(new ScreenFrame.Item("n" + (i + 1), labels[i], role, "", i));
        }
        return new ScreenFrame("turn-1", "go", 7L, "example.store / 11", items, 1000L);
    }

    private static VisualPlanner.Outcome validate(String raw, ScreenFrame f) {
        return VisualPlanner.validate(raw, f);
    }

    private static void fails(String raw, ScreenFrame f, VisualPlanner.Code code, String label) {
        VisualPlanner.Outcome out = VisualPlanner.validate(raw, f);
        check(!out.ok(), label + " should fail");
        check(out.failure.code == code, label + " expected " + code + " got " + out.failure.code + " (" + out.failure.detail + ")");
    }

    private static VisualPlanner.Outcome ok(String raw, ScreenFrame f, String label) {
        VisualPlanner.Outcome out = VisualPlanner.validate(raw, f);
        check(out.ok(), label + " should pass: " + (out.failure == null ? "" : out.failure.code + "/" + out.failure.detail));
        return out;
    }

    public static void main(String[] args) throws Exception {
        jsonChecks();
        frameChecks();
        contractChecks();
        parserRejections();
        comparisonChecks();
        followUpChecks();
        routingChecks();
        catalogChecks();
        temporalChecks();
        extensionChecks();
        benchmark();
        System.out.println("Visual core checks passed (" + checks + " assertions)");
    }

    private static void benchmark() {
        ScreenFrame f = frameOf("Pine · 750 ml · $3.00", "Cedar · 1 L · $3.50");
        String raw = "{\"tool\":\"visual\",\"version\":1,\"parts\":["
            + "{\"type\":\"card\",\"title\":\"Price per litre\",\"body\":\"Compare the same volume.\"},"
            + "{\"type\":\"compare\",\"basis\":\"per_litre\",\"ids\":[\"n1\",\"n2\"]},"
            + "{\"type\":\"highlight\",\"ids\":[\"n2\"]},"
            + "{\"type\":\"arrow\",\"id\":\"n2\",\"label\":\"Lower unit price\"}]}";
        for (int i = 0; i < 400; i++) VisualPlanner.validate(raw, f);
        int runs = 2000;
        long[] parse = new long[runs];
        for (int i = 0; i < runs; i++) {
            long t = System.nanoTime();
            VisualPlanner.Outcome out = VisualPlanner.validate(raw, f);
            parse[i] = System.nanoTime() - t;
            if (!out.ok()) throw new AssertionError("benchmark plan");
        }
        VisualPlan plan = VisualPlanner.validate(raw, f).plan;
        long[] recompare = new long[runs];
        for (int i = 0; i < runs; i++) {
            String basis = (i & 1) == 0 ? "total" : "per_litre";
            long t = System.nanoTime();
            VisualPlanner.Outcome out = VisualPlanner.recompare(plan, f, basis);
            recompare[i] = System.nanoTime() - t;
            if (!out.ok()) throw new AssertionError("benchmark recompare");
        }
        java.util.Arrays.sort(parse);
        java.util.Arrays.sort(recompare);
        System.out.println("Visual planner validate median " + parse[runs / 2] / 1000 + " us, p95 "
            + parse[runs * 95 / 100] / 1000 + " us; recompare median " + recompare[runs / 2] / 1000
            + " us, p95 " + recompare[runs * 95 / 100] / 1000 + " us (JVM, " + runs + " runs)");
    }

    private static void jsonChecks() throws Exception {
        Object parsed = VisualJson.parse("{\"a\":[1,true,null,\"x\\u0041\"]}", 100, 6);
        check(parsed instanceof Map, "object");
        try { VisualJson.parse("{\"a\":1,\"a\":2}", 100, 6); check(false, "duplicate"); }
        catch (VisualJson.Error expected) { check(expected.getMessage().equals("duplicate_key"), "dup key"); }
        for (String bad : new String[]{"{\"a\":1} x", "{\"a\":01}", "{'a':1}", "[1,]", "{\"a\":", "\"line\nbreak\"", "[1] []", "{\"a\":1e}", "{\"a\":NaN}", "\"\\q\""}) {
            try { VisualJson.parse(bad, 200, 6); check(false, "accepted " + bad); }
            catch (VisualJson.Error expected) { check(true, "rejected prefix"); }
        }
        StringBuilder deep = new StringBuilder();
        for (int i = 0; i < 7; i++) deep.append('[');
        deep.append('0');
        for (int i = 0; i < 7; i++) deep.append(']');
        try { VisualJson.parse(deep.toString(), 1000, 6); check(false, "depth"); }
        catch (VisualJson.Error expected) { check(expected.getMessage().equals("depth"), "depth limit"); }
        StringBuilder six = new StringBuilder();
        for (int i = 0; i < 6; i++) six.append('[');
        six.append('0');
        for (int i = 0; i < 6; i++) six.append(']');
        check(VisualJson.parse(six.toString(), 1000, 6) instanceof List, "six levels accepted");
        try { VisualJson.parse("\"" + "aaaaaaaaaa" + "\"", 5, 6); check(false, "size"); }
        catch (VisualJson.Error expected) { check(expected.getMessage().equals("size"), "byte limit"); }
    }

    private static void frameChecks() {
        frame = frameOf("Pine · 750 ml · $3.00", "Cedar · 1 L · $3.50");
        trainFrame = frameOf("Coastal · 08:15", "Express · 08:45", "Valley · 09:10");
        check(frame.items.size() == 2 && frame.find("n2").label.startsWith("Cedar"), "find");
        String payload = frame.providerItemsJson();
        for (String secret : new String[]{"example.store", "turn-1", frame.digest, "go", "x1", "y1", "bounds"}) {
            check(!payload.contains(secret), "payload leaked " + secret);
        }
        check(payload.contains("\"id\":\"n1\"") && payload.contains("\"role\":\"row\"") && payload.contains("\"order\":1"), "payload fields");
        check(frame.totalChars() == "Pine · 750 ml · $3.00".length() + "Cedar · 1 L · $3.50".length(), "char count");
        check(ScreenFrame.computeDigest(frame.window, frame.items).equals(frame.digest), "digest stable");
        try {
            List<ScreenFrame.Item> tooMany = new ArrayList<>();
            for (int i = 0; i < 33; i++) tooMany.add(new ScreenFrame.Item("n" + (i + 1), "Row " + i, "row", "", i));
            new ScreenFrame("t", "go", 1, "w / 1", tooMany, 1);
            check(false, "33 items");
        } catch (IllegalArgumentException expected) { check(true, "item bound"); }
        try { new ScreenFrame.Item("n1", new String(new char[101]).replace('\0', 'a'), "row", "", 0); check(false, "label 101"); }
        catch (IllegalArgumentException expected) { check(true, "label bound"); }
        List<ScreenFrame.Item> many = new ArrayList<>();
        for (int i = 0; i < 25; i++) many.add(new ScreenFrame.Item("n" + (i + 1), new String(new char[90]).replace('\0', 'b'), "row", "", i));
        try { new ScreenFrame("t", "go", 1, "w / 1", many, 1); check(false, "2000 chars"); }
        catch (IllegalArgumentException expected) { check(true, "char bound"); }
        ScreenFrame empty = frameOf();
        check(empty.items.isEmpty() && empty.providerItemsJson().equals("[]"), "empty frame");
        fails("{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"highlight\",\"ids\":[\"n1\"]}]}",
            empty, VisualPlanner.Code.MALFORMED, "forged against empty frame");
    }

    private static void contractChecks() throws Exception {
        // Contract example response.
        String raw = "{\"tool\":\"visual\",\"version\":1,\"parts\":["
            + "{\"type\":\"card\",\"title\":\"Price per litre\",\"body\":\"Compare the same volume.\"},"
            + "{\"type\":\"compare\",\"basis\":\"per_litre\",\"ids\":[\"n1\",\"n2\"]},"
            + "{\"type\":\"highlight\",\"ids\":[\"n2\"]},"
            + "{\"type\":\"arrow\",\"id\":\"n2\",\"label\":\"Lower unit price\"}]}";
        VisualPlanner.Outcome out = ok(raw, frame, "contract example");
        VisualPlan plan = out.plan;
        VisualPlan.Compare compare = plan.compare();
        check(compare != null && compare.basis.equals("per_litre") && !compare.tie, "compare present");
        check(compare.winnerId.equals("n2") && compare.lowestIds.equals(Collections.singletonList("n2")), "Cedar wins per litre");
        VisualPlan.RowValue pine = compare.row("n1"), cedar = compare.row("n2");
        check(pine.perLitre.compareTo(new BigDecimal("4.00")) == 0, "Pine 4.00/L exact: " + pine.perLitre);
        check(cedar.perLitre.compareTo(new BigDecimal("3.50")) == 0, "Cedar 3.50/L exact: " + cedar.perLitre);
        check(compare.saving.compareTo(new BigDecimal("0.50")) == 0 && compare.savingText.equals("$0.50"), "saving 0.50");
        check(pine.shownText.equals("$4.00/L") && cedar.shownText.equals("$3.50/L"), "formatted unit values");
        check(plan.highlight().ids.equals(Collections.singletonList("n2")), "highlight id");
        check(plan.arrow().id.equals("n2") && plan.arrow().targetLabel.equals("Cedar · 1 L · $3.50"), "arrow anchored");
        check(plan.summary.contains("Cedar") && plan.summary.contains("$0.50") && plan.summary.contains("$3.50/L"), "summary: " + plan.summary);
        check(plan.card().title.equals("Price per litre") && plan.card().body.equals("Compare the same volume."), "card");
        check(VisualPlanner.toolOf(raw).equals("visual"), "toolOf");

        // Ask example.
        VisualPlanner.Outcome askOut = ok("{\"tool\":\"visual\",\"version\":1,\"parts\":["
            + "{\"type\":\"card\",\"title\":\"Morning arrivals\",\"body\":\"Which train should I use?\"},"
            + "{\"type\":\"ask\",\"choices\":[{\"id\":\"n1\",\"label\":\"Coastal\"},{\"id\":\"n2\",\"label\":\"Express\"}]}]}",
            trainFrame, "ask example");
        VisualPlan.Question question = askOut.plan.question();
        check(question.choices.size() == 2 && VisualPlanner.selectChoice(askOut.plan, "The second one.").equals("n2"), "ask choice second");
        check(VisualPlanner.selectChoice(askOut.plan, "number two").equals("n2"), "number two");
        check(VisualPlanner.selectChoice(askOut.plan, "the first one").equals("n1"), "first");
        check(VisualPlanner.selectChoice(askOut.plan, "the third one") == null, "out of range");
        check(VisualPlanner.selectChoice(askOut.plan, "Express") == null, "free-form label is not an ordinal");
        check(askOut.plan.summary.contains("Coastal") && askOut.plan.summary.contains("Express"), "ask summary");

        // Chart example.
        VisualPlanner.Outcome chartOut = ok("{\"tool\":\"visual\",\"version\":1,\"parts\":["
            + "{\"type\":\"chart\",\"metric\":\"total\",\"ids\":[\"n1\",\"n2\"]}]}", frame, "chart example");
        VisualPlan.Chart chart = chartOut.plan.chart();
        check(chart.bars.size() == 2 && chart.metric.equals("total"), "chart bars");
        check(Math.abs(chart.bars.get(0).fraction - (3.0 / 3.5)) < 1e-9, "6:7 ratio first: " + chart.bars.get(0).fraction);
        check(Math.abs(chart.bars.get(1).fraction - 1.0) < 1e-12, "max bar full");
        check(chart.bars.get(0).text.equals("$3.00") && chart.bars.get(1).text.equals("$3.50"), "chart units");
        check(chartOut.plan.summary.contains("Totals: Pine $3.00, Cedar $3.50."), "chart summary: " + chartOut.plan.summary);
        check(chartOut.plan.marksOnly() == false && chartOut.plan.hasMarks() == false, "chart no marks");

        // Dismiss legal response.
        VisualPlan dismissed = ok("{\"tool\":\"dismiss\",\"version\":1}", null, "dismiss").plan;
        check(dismissed.dismiss, "dismiss flag");

        // Marks-only plan is legal; renderer supplies close affordance.
        VisualPlan marks = ok("{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"highlight\",\"ids\":[\"n2\"]}]}", frame, "marks only").plan;
        check(marks.marksOnly() && marks.hasMarks() && marks.summary.equals("Highlighted Cedar · 1 L · $3.50."), "marks-only summary");
    }

    private static void parserRejections() {
        String goodCard = "{\"type\":\"card\",\"title\":\"Price\",\"body\":\"Compare.\"}";
        String bads[] = {
            "{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"bogus\",\"x\":1}]}",
            "{\"tool\":\"visual\",\"version\":2,\"parts\":[" + goodCard + "]}",
            "{\"tool\":\"visual\",\"version\":\"1\",\"parts\":[" + goodCard + "]}",
            "{\"tool\":\"visual\",\"version\":1.5,\"parts\":[" + goodCard + "]}",
            "{\"tool\":\"visual\",\"version\":1,\"parts\":[" + goodCard + "],\"extra\":true}",
            "{\"tool\":\"visual\",\"version\":1,\"parts\":[]}",
            "{\"tool\":\"visual\",\"version\":1,\"parts\":[" + goodCard + "," + goodCard + "]}",
            "{\"tool\":\"visual\",\"version\":1,\"parts\":[" + goodCard + "]} trailing",
            "{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"highlight\",\"ids\":[\"n9\"]}]}",
            "{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"highlight\",\"ids\":[\"n1\",\"n1\"]}]}",
            "{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"highlight\",\"ids\":[]}]}",
            "{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"highlight\",\"ids\":[\"n1\",\"n2\",\"n1\"]}]}",
            "{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"card\",\"title\":\""
                + new String(new char[49]).replace('\0', 'x') + "\",\"body\":\"b\"}]}",
            "{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"card\",\"title\":\"t\",\"body\":\""
                + new String(new char[181]).replace('\0', 'x') + "\"}]}",
            "{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"arrow\",\"id\":\"n1\",\"label\":\""
                + new String(new char[29]).replace('\0', 'a') + "\"}]}",
            "{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"arrow\",\"id\":\"n1\",\"label\":\"Lower price\"},{\"type\":\"compare\",\"basis\":\"per_litre\",\"ids\":[\"n1\",\"n2\"]}]}",
            "{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"compare\",\"basis\":\"per_litre\",\"ids\":[\"n1\",\"n2\",\"n3\"]}]}",
            "{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"compare\",\"basis\":\"per_litre\",\"ids\":[\"n1\"]}]}",
            "{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"ask\",\"choices\":[{\"id\":\"n1\",\"label\":\"Coastal\"}]}]}",
            "{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"ask\",\"choices\":[{\"id\":\"n1\",\"label\":\"Coastal\"},{\"id\":\"n1\",\"label\":\"Coastal two\"}]}]}",
            "{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"ask\",\"choices\":[{\"id\":\"n1\",\"label\":\"Coastal\"},{\"id\":\"n2\",\"label\":\"coastal\"}]}]}",
            "{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"ask\",\"choices\":[{\"id\":\"n1\",\"label\":\"Evening\"},{\"id\":\"n2\",\"label\":\"Express\"}]}]}",
            "{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"ask\",\"choices\":[{\"id\":\"n1\",\"label\":\"Coastal <b>\"},{\"id\":\"n2\",\"label\":\"Express\"}]}]}",
            "{\"tool\":\"dismiss\",\"version\":1,\"parts\":[{\"type\":\"card\",\"title\":\"t\",\"body\":\"b\"}]}",
            "{\"tool\":\"answer\",\"text\":\"hi\"}",
            "{\"tool\":\"dismiss\",\"version\":1",
            "{\"tool\":\"visual\",\"tool\":\"visual\",\"version\":1,\"parts\":[" + goodCard + "]}"
        };
        for (int i = 0; i < bads.length; i++) {
            VisualPlanner.Outcome out = VisualPlanner.validate(bads[i], frame);
            check(!out.ok(), "bad reply accepted #" + i);
        }
        // Specific classifications.
        fails("{\"tool\":\"dismiss\",\"version\":2}", null, VisualPlanner.Code.UNSUPPORTED, "version unsupported");
        fails("{\"tool\":\"bogus\",\"version\":1}", null, VisualPlanner.Code.UNSUPPORTED, "unknown tool");
        fails("{\"tool\":\"answer\",\"text\":\"hi\"}", null, VisualPlanner.Code.UNSUPPORTED, "legacy tool routed elsewhere");
        fails("{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"card\",\"title\":\"<b>x</b>\",\"body\":\"b\"}]}",
            frame, VisualPlanner.Code.MALFORMED, "markup");
        fails("{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"card\",\"title\":\"see https://x.test\",\"body\":\"b\"}]}",
            frame, VisualPlanner.Code.MALFORMED, "url");
        fails("{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"card\",\"title\":\"bad \\u0007 bell\",\"body\":\"b\"}]}",
            frame, VisualPlanner.Code.MALFORMED, "control char");
        fails("{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"card\",\"title\":\"t\",\"body\":\"b\"}]} extra",
            frame, VisualPlanner.Code.MALFORMED, "trailing");
        fails("{\"tool\":\"visual\",\"version\":1,\"parts\":[" + goodCard + "]}",
            null, VisualPlanner.Code.MISSING_EVIDENCE, "no frame");
        // 8 KiB cap including multi-byte characters.
        StringBuilder big = new StringBuilder("{\"tool\":\"dismiss\",\"version\":1}");
        while (big.length() < 9000) big.append(' ');
        fails(big.toString(), frame, VisualPlanner.Code.MALFORMED, "over 8 KiB");
        // Contradictory winner arrow pointing at loser.
        fails("{\"tool\":\"visual\",\"version\":1,\"parts\":["
            + "{\"type\":\"compare\",\"basis\":\"per_litre\",\"ids\":[\"n1\",\"n2\"]},"
            + "{\"type\":\"arrow\",\"id\":\"n1\",\"label\":\"Cheaper per litre\"}]}", frame, VisualPlanner.Code.MALFORMED, "contradiction");
        // Tie with a winner arrow is contradictory.
        ScreenFrame tieFrame = frameOf("Pine · 750 ml · $3.00", "Cedar · 1 L · $4.00");
        fails("{\"tool\":\"visual\",\"version\":1,\"parts\":["
            + "{\"type\":\"compare\",\"basis\":\"per_litre\",\"ids\":[\"n1\",\"n2\"]},"
            + "{\"type\":\"arrow\",\"id\":\"n1\",\"label\":\"Lower unit price\"}]}", tieFrame, VisualPlanner.Code.MALFORMED, "tie contradiction");
        // Neutral arrow alongside a comparison is allowed.
        ok("{\"tool\":\"visual\",\"version\":1,\"parts\":["
            + "{\"type\":\"compare\",\"basis\":\"per_litre\",\"ids\":[\"n1\",\"n2\"]},"
            + "{\"type\":\"arrow\",\"id\":\"n1\",\"label\":\"Per litre\"}]}", frame, "neutral arrow");
        // Six distinct parts is the maximum; seven parts and duplicate types are rejected.
        String part = "{\"type\":\"card\",\"title\":\"t\",\"body\":\"b\"}";
        fails("{\"tool\":\"visual\",\"version\":1,\"parts\":[" + part + "," + part + "]}",
            frame, VisualPlanner.Code.MALFORMED, "duplicate part type");
        fails("{\"tool\":\"visual\",\"version\":1,\"parts\":[" + part + "," + part + "," + part + "," + part + "," + part + "," + part + "," + part + "]}",
            frame, VisualPlanner.Code.MALFORMED, "seven parts");
        ok("{\"tool\":\"visual\",\"version\":1,\"parts\":["
            + "{\"type\":\"card\",\"title\":\"t\",\"body\":\"b\"},"
            + "{\"type\":\"compare\",\"basis\":\"total\",\"ids\":[\"n1\",\"n2\"]},"
            + "{\"type\":\"highlight\",\"ids\":[\"n1\"]},"
            + "{\"type\":\"arrow\",\"id\":\"n1\",\"label\":\"Cheaper total\"},"
            + "{\"type\":\"chart\",\"metric\":\"total\",\"ids\":[\"n1\",\"n2\"]},"
            + "{\"type\":\"ask\",\"choices\":[{\"id\":\"n1\",\"label\":\"Pine\"},{\"id\":\"n2\",\"label\":\"Cedar\"}]}]}",
            frame, "six distinct parts");
    }

    private static void comparisonChecks() {
        // Total basis after swapping row order.
        ScreenFrame swapped = frameOf("Cedar · 1 L · $3.50", "Pine · 750 ml · $3.00");
        VisualPlan.Compare total = validate("{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"compare\",\"basis\":\"total\",\"ids\":[\"n1\",\"n2\"]}]}", swapped).plan.compare();
        check(total.winnerId.equals("n2") && total.row("n2").evidence.startsWith("Pine"), "total winner by current order");
        check(total.row("n2").shownText.equals("$3.00") && total.savingText.equals("$0.50"), "total values");
        // Tie.
        ScreenFrame tie = frameOf("Pine · 750 ml · $3.00", "Cedar · 1 L · $4.00");
        VisualPlan.Compare tieCompare = validate("{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"compare\",\"basis\":\"per_litre\",\"ids\":[\"n1\",\"n2\"]}]}", tie).plan.compare();
        check(tieCompare.tie && tieCompare.winnerId == null && tieCompare.lowestIds.size() == 2, "tie no sole winner");
        check(tieCompare.savingText.equals("$0.00"), "tie saving zero");
        // Different units and currency codes across the same row set.
        ScreenFrame units = frameOf("A · 0.75 L · 3.00 USD", "B · 750 mL · USD 4.00", "C · 1 litre · 3.50 USD");
        VisualPlan unitsPlan = validate("{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"compare\",\"basis\":\"per_litre\",\"ids\":[\"n1\",\"n2\",\"n3\"]}]}", units).plan;
        VisualPlan.Compare unitsCompare = unitsPlan.compare();
        check(unitsCompare.winnerId.equals("n3") && unitsCompare.lowestIds.size() == 1, "3-row winner C");
        check(unitsCompare.row("n1").volumeMl.compareTo(new BigDecimal("750")) == 0, "L to ml");
        check(unitsCompare.row("n2").volumeMl.compareTo(new BigDecimal("750")) == 0, "mL kept");
        check(unitsCompare.row("n3").volumeMl.compareTo(new BigDecimal("1000")) == 0, "litre to ml");
        check(unitsCompare.row("n1").perLitre.compareTo(new BigDecimal("4.00")) == 0, "A 4.00/L");
        check(unitsPlan.summary.contains("C is cheapest") && unitsPlan.summary.contains("$3.50/L"), "3-row summary: " + unitsPlan.summary);
        // 4 rows with tie for lowest among three.
        ScreenFrame four = frameOf("A · 1 L · $3.00", "B · 1 L · $3.00", "C · 1 L · $3.00", "D · 1 L · $5.00");
        VisualPlan fourPlan = validate("{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"compare\",\"basis\":\"total\",\"ids\":[\"n1\",\"n2\",\"n3\",\"n4\"]}]}", four).plan;
        VisualPlan.Compare fourCompare = fourPlan.compare();
        check(fourCompare.tie && fourCompare.lowestIds.size() == 3 && fourCompare.winnerId == null, "four-row tie");
        check(fourPlan.summary.contains("A") && fourPlan.summary.contains("tie at $3.00"), "tie summary: " + fourPlan.summary);
        // Exact comparison before rounding: both round to $4.00/L but 749.9 ml is slightly cheaper.
        ScreenFrame close = frameOf("X · 749.8 ml · $3.00", "Y · 749.9 ml · $3.00");
        VisualPlan.Compare exact = validate("{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"compare\",\"basis\":\"per_litre\",\"ids\":[\"n1\",\"n2\"]}]}", close).plan.compare();
        check(exact.winnerId.equals("n2") && !exact.tie, "compare before rounding picks Y");
        check(exact.row("n1").shownText.equals("$4.00/L") && exact.row("n2").shownText.equals("$4.00/L"), "rounded displays equal");
        check(exact.row("n1").perLitre.compareTo(exact.row("n2").perLitre) > 0, "exact values differ");
        check(exact.savingText.equals("$0.00"), "rounded saving");
        // Chart ratio with zero baseline and per-litre metric.
        ScreenFrame chartFrame = frameOf("A · 1 L · $6.00", "B · 1 L · $7.00");
        VisualPlan.Chart chart = validate("{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"chart\",\"metric\":\"total\",\"ids\":[\"n1\",\"n2\"]}]}", chartFrame).plan.chart();
        check(Math.abs(chart.bars.get(0).fraction - 6.0 / 7.0) < 1e-9 && chart.bars.get(1).fraction == 1.0, "6:7 bar ratio");
        VisualPlan.Chart litreChart = validate("{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"chart\",\"metric\":\"per_litre\",\"ids\":[\"n1\",\"n2\"]}]}", frame).plan.chart();
        check(litreChart.bars.get(0).text.equals("$4.00/L") && litreChart.unit.equals("/L"), "per litre chart unit");
        check(Math.abs(litreChart.bars.get(1).fraction - 3.5 / 4.0) < 1e-9 && litreChart.bars.get(0).fraction == 1.0, "per litre ratio");
        // Evidence failures.
        String compare2 = "{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"compare\",\"basis\":\"per_litre\",\"ids\":[\"n1\",\"n2\"]}]}";
        fails(compare2, frameOf("Pine · 750 ml · $3.00", "Cedar · 1 L"), VisualPlanner.Code.MISSING_EVIDENCE, "missing price");
        fails(compare2, frameOf("Pine · 750 ml", "Cedar · 1 L · $3.50"), VisualPlanner.Code.MISSING_EVIDENCE, "missing price 2");
        fails(compare2, frameOf("Pine · $3.00", "Cedar · 1 L · $3.50"), VisualPlanner.Code.MISSING_EVIDENCE, "missing volume");
        fails(compare2, frameOf("Pine · 0 ml · $3.00", "Cedar · 1 L · $3.50"), VisualPlanner.Code.MISSING_EVIDENCE, "zero volume");
        fails(compare2, frameOf("Pine · -750 ml · $3.00", "Cedar · 1 L · $3.50"), VisualPlanner.Code.MISSING_EVIDENCE, "negative volume");
        fails(compare2, frameOf("Pine · 750 ml · $3.00", "Cedar · 1 L · €3.50"), VisualPlanner.Code.MISSING_EVIDENCE, "mixed currency");
        fails(compare2, frameOf("Pine · 750 ml · $3.00 $4.00", "Cedar · 1 L · $3.50"), VisualPlanner.Code.MISSING_EVIDENCE, "ambiguous price");
        fails(compare2, frameOf("Pine · 750 ml 1 L · $3.00", "Cedar · 1 L · $3.50"), VisualPlanner.Code.MISSING_EVIDENCE, "ambiguous volume");
        fails(compare2, frameOf("Pine · 750 ml · $3.005", "Cedar · 1 L · $3.50"), VisualPlanner.Code.MISSING_EVIDENCE, "3 decimals price");
        check(VisualPlanner.validate(compare2, frameOf("Pine · 750 ml · $3.00", "Cedar · 1 L · $3.50")).ok(), "baseline comparison ok");
        for (String v : new String[]{"2 x 500 ml", "2×500ml", "500 ml x 2", "1,000 ml", "1,500 ml"}) {
            VisualPlan.Compare c = ok(compare2, frameOf("Oat · " + v + " · ₹90", "Soy · 1 L · ₹129"), v).plan.compare();
            check("n1".equals(c.winnerId) && c.row("n1").volumeMl.intValue() == (v.equals("1,500 ml") ? 1500 : 1000), v);
        }
        for (String v : new String[]{"1,50 ml", "2 x 500 ml each", "0 x 500 ml", "2 x 3 x 500 ml", "500 ml x 0"})
            fails(compare2, frameOf("A · " + v + " · ₹90", "B · 1 L · ₹129"), VisualPlanner.Code.MISSING_EVIDENCE, v);
        check("n2".equals(ok(compare2.replace("per_litre", "total"), frameOf("A · ₹120", "B · ₹100"), "fares").plan.compare().winnerId), "fares");
        // Rare currency symbols format sensibly.
        VisualPlan.Compare euro = validate("{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"compare\",\"basis\":\"total\",\"ids\":[\"n1\",\"n2\"]}]}",
            frameOf("A · 1 L · €2.00", "B · 1 L · €3.00")).plan.compare();
        check(euro.savingText.equals("€1.00") && euro.row("n1").shownText.equals("€2.00"), "euro formatting");
    }

    private static void followUpChecks() {
        VisualPlan perLitre = validate("{\"tool\":\"visual\",\"version\":1,\"parts\":["
            + "{\"type\":\"card\",\"title\":\"Price per litre\",\"body\":\"Compare the same volume.\"},"
            + "{\"type\":\"compare\",\"basis\":\"per_litre\",\"ids\":[\"n1\",\"n2\"]},"
            + "{\"type\":\"highlight\",\"ids\":[\"n2\"]},"
            + "{\"type\":\"arrow\",\"id\":\"n2\",\"label\":\"Lower unit price\"},"
            + "{\"type\":\"chart\",\"metric\":\"total\",\"ids\":[\"n1\",\"n2\"]}]}", frame).plan;
        check("total".equals(VisualPlanner.requestedBasis("Compare the total instead.")), "basis total phrase");
        check("per_litre".equals(VisualPlanner.requestedBasis("Compare per litre instead.")), "basis litre phrase");
        check(VisualPlanner.requestedBasis("Show a chart of the totals.") == null, "chart request not local basis");
        VisualPlanner.Outcome out = VisualPlanner.followUp(perLitre, frame, "Compare the total instead.");
        check(out != null && out.ok(), "follow-up ok");
        VisualPlan next = out.plan;
        check(next.compare().basis.equals("total") && next.compare().winnerId.equals("n1"), "updated winner Pine total");
        check(next.compare().row("n1").shownText.equals("$3.00") && next.compare().row("n2").shownText.equals("$3.50"), "updated totals");
        check(next.highlight().ids.equals(Collections.singletonList("n1")), "highlight follows new winner");
        check(next.arrow().id.equals("n1") && next.arrow().label.equals("Lower total price"), "arrow follows winner: " + next.arrow().label);
        check(next.chart().metric.equals("total") && next.chart().bars.get(0).text.equals("$3.00"), "chart updated");
        check(next.summary.contains("Pine") && next.summary.contains("$0.50"), "updated summary: " + next.summary);
        check(next.card().title.equals("Total price") && next.card().body.equals("Compare the totals."), "card updated with basis: " + next.card().title + "/" + next.card().body);
        VisualPlanner.Outcome askOnTie = VisualPlanner.recompare(next, frame, "total");
        check(askOnTie.ok(), "same basis is a no-op ok");
        // Follow-up back to per litre reconstructs the original values.
        VisualPlanner.Outcome back = VisualPlanner.followUp(next, frame, "Compare per litre instead.");
        check(back.ok() && back.plan.compare().winnerId.equals("n2") && back.plan.arrow().id.equals("n2"), "round trip basis");
        check(back.plan.arrow().label.equals("Lower unit price"), "arrow label round trip: " + back.plan.arrow().label);
        check(back.plan.highlight().ids.equals(Collections.singletonList("n2")), "highlight round trip");
        check(back.plan.card().title.equals("Price per litre") && back.plan.card().body.equals("Compare the same volume."), "card round trip: " + back.plan.card().title);
        // Tie update removes winner arrow and highlights all lowest rows.
        ScreenFrame tie = frameOf("Pine · 750 ml · $3.00", "Cedar · 1 L · $4.00");
        VisualPlanner.Outcome tieOut = VisualPlanner.followUp(perLitre, tie, "Compare the total instead.");
        check(!tieOut.ok() && tieOut.failure.code == VisualPlanner.Code.STALE_SNAPSHOT, "changed evidence rejected by recompare");
        VisualPlan tieBase = validate("{\"tool\":\"visual\",\"version\":1,\"parts\":["
            + "{\"type\":\"compare\",\"basis\":\"total\",\"ids\":[\"n1\",\"n2\"]},"
            + "{\"type\":\"highlight\",\"ids\":[\"n1\"]},"
            + "{\"type\":\"arrow\",\"id\":\"n1\",\"label\":\"Cheaper total\"}]}", tie).plan;
        check(tieBase.compare().winnerId.equals("n1"), "total winner before tie follow-up");
        VisualPlanner.Outcome toTie = VisualPlanner.followUp(tieBase, tie, "Compare per litre instead.");
        check(toTie.ok() && toTie.plan.compare().tie && toTie.plan.compare().winnerId == null, "tie after recompare");
        check(toTie.plan.arrow() == null, "tie removes winner arrow");
        check(toTie.plan.highlight().ids.size() == 2, "tie highlights both lowest rows");
        check(toTie.plan.summary.contains("tie"), "tie summary");
    }

    private static void routingChecks() {
        check(VisualPlanner.dismissCommand("Dismiss.") && VisualPlanner.dismissCommand("close it") && VisualPlanner.dismissCommand("clear this"), "dismiss commands");
        check(!VisualPlanner.dismissCommand("dismiss the alarm") && !VisualPlanner.dismissCommand("Close Settings"), "dismiss strict");
        check(VisualPlanner.offlineCommand("Go offline.") && VisualPlanner.offlineCommand("turn off the cloud"), "offline commands");
        for (String q : new String[]{"stop sharing", "stop sending my screen", "don't share this anymore",
            "turn off screen sharing", "keep this private", "go off lines", "Please, stop sharing my screen."})
            check(VisualPlanner.offlineCommand(q), q);
        for (String q : new String[]{"How do I get past this page?", "Where do I change my delivery address?", "Can I make it by eight?", "What am I looking at?", "What needs my attention here?", "Which costs less?"})
            check(VisualPlanner.screenDependent(q), q);
        check(VisualPlanner.screenDependent("Point to the unlabeled icon"), "icon request");
        ScreenBinding.Anchor search = new ScreenBinding.Anchor("n1","Search","button","",0,0,90,90,
                "Search","Button",0,0,90,90,true,"");
        ScreenBinding target = new ScreenBinding("t","go",1,"app / 1","digest",0,100,Arrays.asList(search));
        check(!target.imageSafe, "image opt-in absent");
        check(target.navigationTarget("Tap the magnifying glass icon","n1")==search, "navigation alias");
        check(target.navigationTarget("Tap search icon","n2")==null, "unknown target");
        for(String bad : Arrays.asList("Tap send icon","Tap settings","Show search","Tap search and delete","Don't tap search"))
            check(target.navigationTarget(bad,"n1")==null, "no activation: "+bad);
        check(!VisualPlanner.screenDependent("How long does rice take to cook?"), "general duration");
        check(!VisualPlanner.offlineCommand("turn off the lights"), "offline strict");
        check(VisualPlanner.ordinal("the second one", 2) == 1 && VisualPlanner.ordinal("two", 3) == 1 && VisualPlanner.ordinal("last", 3) == 2, "ordinals");
        check(VisualPlanner.ordinal("the fourth one", 3) == -1 && VisualPlanner.ordinal("second and third", 3) == -1
            && VisualPlanner.ordinal("not the second", 3) == -1 && VisualPlanner.ordinal("Express", 2) == -1, "ordinal rejects");
        check("total".equals(VisualPlanner.requestedBasis("No, I meant the total, not per litre.")), "correct basis");
        check("per_litre".equals(VisualPlanner.requestedBasis("Actually per liter not the total")), "correct basis back");
        check(VisualPlanner.requestedBasis("Don't compare the total")==null, "negation");
        check(VisualPlanner.screenDependent("Which is cheaper per litre?"), "dependent cheaper");
        check(VisualPlanner.screenDependent("Compare the total instead."), "dependent compare");
        check(VisualPlanner.screenDependent("Which trains get in before nine?"), "dependent trains");
        check(VisualPlanner.screenDependent("Show how the totals compare."), "dependent compare totals");
        check(VisualPlanner.screenDependent("Point to the better value."), "dependent point");
        check(VisualPlanner.screenDependent("Draft an email to Jo with that arrival time."), "dependent draft context");
        check(VisualPlanner.screenDependent("Highlight the second row"), "dependent highlight");
        for (String plain : new String[]{"What is 12 times 8?", "Explain how transformers work.", "Write a haiku about rain.",
            "What is the total cost of ownership of an electric car?", "Search for the weather tomorrow", "Draft an email to Sam about tennis."}) {
            check(!VisualPlanner.screenDependent(plain), "not screen dependent: " + plain);
        }
        check(VisualPlanner.askedForDraft("Draft an email to Jo with that arrival time."), "asked draft");
        check(!VisualPlanner.askedForDraft("Compare the total instead."), "not asked draft");
    }

    private static void catalogChecks() {
        ToolCatalog catalog = ToolCatalog.defaults();
        check(catalog.get("read_screen") != null && catalog.get("verify") != null && catalog.get("dismiss") != null
            && catalog.get("select_choice") != null && catalog.get("visual") != null && catalog.get("lookup") != null
            && catalog.get("navigate") != null && catalog.get("draft") != null, "default tools");
        for (String name : new String[]{"read_screen", "verify", "dismiss", "select_choice", "visual", "answer", "lookup", "navigate", "draft"}) {
            ToolCatalog.Tool tool = catalog.get(name);
            String schema = tool.schemaJson();
            check(schema.contains("\"timeoutMs\"") && schema.contains("\"precondition\"") && schema.contains("\"failure\"")
                && schema.contains("\"effect\"") && schema.contains("\"permissions\"") && schema.contains("\"args\""), "metadata " + name);
            check(tool.timeoutMs >= 800 && tool.timeoutMs <= 15000, "timeout " + name);
            check(tool.failure != null && !tool.failure.isEmpty(), "failure " + name);
        }
        check(catalog.providerSchema().contains("\"visual\"") && catalog.providerSchema().contains("\"draft\""), "provider schema");
        Set<String> all = new HashSet<>(Arrays.asList(ToolCatalog.PERM_ACCESSIBILITY, ToolCatalog.PERM_UNLOCKED,
            ToolCatalog.PERM_SCREEN_CONTEXT, ToolCatalog.PERM_PROVIDER, ToolCatalog.PERM_DRAFT_REVIEW));
        Set<String> none = Collections.emptySet();
        check(catalog.usable(all).size() == catalog.all().size(), "all granted exposes all");
        check(catalog.usable(none).size() == 1 && catalog.usable(none).get(0).name.equals("dismiss"), "only dismiss needs no permissions");
        check(!catalog.providerSchema().contains("read_screen") && catalog.providerSchema().contains("\"visual\""), "local-only tools hidden from model schema");
        Set<String> readOnly = new HashSet<>(Arrays.asList(ToolCatalog.PERM_ACCESSIBILITY, ToolCatalog.PERM_UNLOCKED));
        check(catalog.usable(readOnly).size() == 3, "accessibility exposes verify/select_choice/dismiss only");
        boolean readExposed = false;
        for (ToolCatalog.Tool tool : catalog.usable(readOnly)) if (tool.name.equals("read_screen")) readExposed = true;
        check(!readExposed, "opt-in gate hides read_screen");
        // Context-filtered exposure: only tools allowed by the current goal and granted permissions.
        String screenTools = catalog.promptToolListFor(all, "Which is cheaper per litre?");
        check(screenTools.contains("\"visual\"") && screenTools.contains("\"answer\"") && screenTools.contains("\"dismiss\"")
            && !screenTools.contains("\"draft\"") && !screenTools.contains("\"lookup\"") && !screenTools.contains("\"navigate\""),
            "screen goal exposes only visual/answer/dismiss: " + screenTools);
        String draftTools = catalog.promptToolListFor(all, "Draft an email to Jo with that arrival time.");
        check(draftTools.contains("\"draft\"") && draftTools.contains("\"answer\""), "draft goal exposes draft: " + draftTools);
        check(!catalog.exposed("draft", all, "Which is cheaper per litre?"), "draft not allowed for price question");
        check(catalog.exposed("draft", all, "Draft an email to Jo"), "draft allowed for draft goal");
        check(!catalog.exposed("visual", none, "Which is cheaper per litre?"), "unpermitted visual hidden");
        final int[] calls = {0, 0, 0};
        final boolean[] verifyResult = {true};
        ToolCatalog.Host host = new ToolCatalog.Host() {
            public Object run(ToolCatalog.Call call) { calls[0]++; return "outcome"; }
            public boolean verify(ToolCatalog.Call call, Object outcome) { calls[1]++; return verifyResult[0] && "outcome".equals(outcome); }
            public List<String> evidence(ToolCatalog.Call call, Object outcome) { calls[2]++; return Collections.singletonList("ev:" + outcome); }
        };
        ToolResult unknown = catalog.invoke("nope", Collections.emptyMap(), all, host, true);
        check(!unknown.ok() && unknown.status == ToolResult.Status.INVALID && unknown.failureReason.equals("unknown_tool") && calls[0] == 0, "unknown tool rejected");
        ToolResult missing = catalog.invoke("select_choice", Collections.emptyMap(), all, host, true);
        check(!missing.ok() && missing.failureReason.startsWith("invalid_args:missing_index") && calls[0] == 0, "missing arg");
        Map<String, Object> outOfRange = new LinkedHashMap<>();
        outOfRange.put("index", 9);
        ToolResult range = catalog.invoke("select_choice", outOfRange, all, host, true);
        check(!range.ok() && range.failureReason.startsWith("invalid_args:range_index") && calls[0] == 0, "range arg");
        Map<String, Object> wrongType = new LinkedHashMap<>();
        wrongType.put("index", "2");
        check(catalog.invoke("select_choice", wrongType, all, host, true).failureReason.startsWith("invalid_args:type_index"), "type arg");
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("index", 1);
        extra.put("send", true);
        check(catalog.invoke("select_choice", extra, all, host, true).failureReason.equals("invalid_args:unknown_send"), "unknown arg");
        ToolResult noPerm = catalog.invoke("visual", Collections.singletonMap("kind", "visual"), none, host, true);
        check(!noPerm.ok() && noPerm.status == ToolResult.Status.DENIED && noPerm.retrySafe && calls[0] == 0, "permission denied");
        ToolResult noPre = catalog.invoke("visual", Collections.singletonMap("kind", "visual"), all, host, false);
        check(!noPre.ok() && noPre.status == ToolResult.Status.DENIED && noPre.failureReason.startsWith("precondition:") && noPre.retrySafe && calls[0] == 0, "precondition denied");
        ToolResult goalDenied = catalog.invoke("draft", new LinkedHashMap<String, Object>() {{ put("subject", "Hi"); put("body", "Body"); }},
            all, host, true, "Which is cheaper per litre?");
        check(!goalDenied.ok() && goalDenied.status == ToolResult.Status.DENIED && goalDenied.failureReason.equals("goal_scope") && calls[0] == 0, "goal scope denied");
        ToolResult success = catalog.invoke("visual", Collections.singletonMap("kind", "visual"), all, host, true);
        check(success.ok() && success.verified && "outcome".equals(success.outcome) && calls[0] == 1 && calls[1] == 1
            && success.evidence.size() == 1 && success.evidence.get(0).equals("ev:outcome") && success.failureReason == null
            && success.elapsedMs >= 0 && !success.retrySafe, "verified success with evidence");
        verifyResult[0] = false;
        ToolResult unverified = catalog.invoke("visual", Collections.singletonMap("kind", "visual"), all, host, true);
        check(!unverified.ok() && !unverified.verified && unverified.status == ToolResult.Status.UNVERIFIED
            && unverified.failureReason.equals("visual_rejected:unverified") && !unverified.retrySafe, "unverified is failure");
        ToolResult throwing = catalog.invoke("dismiss", Collections.emptyMap(), all, new ToolCatalog.Host() {
            public Object run(ToolCatalog.Call call) { throw new IllegalStateException("x"); }
            public boolean verify(ToolCatalog.Call call, Object outcome) { return true; }
        }, true);
        check(!throwing.ok() && throwing.status == ToolResult.Status.FAILED
            && throwing.failureReason.equals("dismiss_unverified:IllegalStateException") && !throwing.retrySafe, "handler failure");
        verifyResult[0] = true;
        // A new tool registers with schema, handler, permission, verifier and evidence without editing another dispatcher.
        ToolCatalog custom = new ToolCatalog();
        ToolCatalog.Tool echo = ToolCatalog.tool("echo", "Test-only echo tool.",
            new ToolCatalog.Arg[]{new ToolCatalog.Arg("text", "string", true, 1, 8, 0)},
            new String[]{"echo_permission"}, ToolCatalog.Effect.DISPLAY, "always",
            (call, h) -> { calls[0]++; return call.str("text").toUpperCase(java.util.Locale.ROOT); },
            (call, outcome, h) -> { calls[1]++; return "HI".equals(outcome); },
            500, "echo_failed", true, ToolCatalog.SCOPE_ANY);
        custom.register(echo);
        check(custom.usable(none).isEmpty(), "custom permission required");
        check(custom.usable(Collections.singleton("echo_permission")).size() == 1, "custom tool exposed with permission");
        check(custom.promptToolListFor(Collections.singleton("echo_permission"), "anything").contains("\"echo\""), "custom tool in prompt schema");
        Map<String, Object> good = new LinkedHashMap<>();
        good.put("text", "hi");
        ToolResult customOk = custom.invoke("echo", good, Collections.singleton("echo_permission"), host, true);
        check(customOk.ok() && "HI".equals(customOk.outcome) && calls[0] == 3 && calls[1] == 3, "custom tool runs via same dispatcher");
        good.put("text", "123456789");
        check(custom.invoke("echo", good, Collections.singleton("echo_permission"), host, true).failureReason.startsWith("invalid_args:length_text"), "custom tool length");
        ToolCatalog.Tool slow = ToolCatalog.tool("slow", "Test-only slow tool.",
            new ToolCatalog.Arg[]{}, new String[]{}, ToolCatalog.Effect.DISPLAY, "always",
            (call, h) -> { try { Thread.sleep(20); } catch (InterruptedException ignored) {} return "late"; },
            (call, outcome, h) -> true, 5, "slow_failed", false);
        custom.register(slow);
        ToolResult timedOut = custom.invoke("slow", Collections.emptyMap(), Collections.singleton("echo_permission"), host, true);
        check(timedOut.status == ToolResult.Status.TIMED_OUT && !timedOut.retrySafe, "tool timeout classified");
        custom.remove("slow");
        check(custom.remove("echo") && custom.get("echo") == null, "custom tool removed");
        check(!custom.invoke("echo", Collections.emptyMap(), none, host, true).ok(), "removed tool unavailable");
        try { custom.register(echo); custom.register(echo); check(false, "duplicate"); }
        catch (IllegalArgumentException expected) { check(true, "duplicate rejected"); }
    }

    private static void temporalChecks() {
        String durations = "{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"compare\",\"basis\":\"duration\",\"ids\":[\"n1\",\"n2\"]}]}";
        for (String v : new String[]{"5 min or 30 min", "09:00–09:00", "10–20 min", "5 min + 7 min", "10 min delay"})
            fails(durations, frameOf("A · " + v, "B · 20 min"), VisualPlanner.Code.MISSING_EVIDENCE, v);
        check("2 h".equals(ok(durations, frameOf("Bus · 08:00–10:00 · 10 min delay", "Train · 1 h"), "journey").plan.compare().row("n1").shownText), "delay");
        check("1 h 30 min".equals(ok(durations, frameOf("Bus · 1 h 30 min", "Train · 1 h"), "compound").plan.compare().row("n1").shownText), "compound");
        String shortest = durations.replace("\"duration\"", "\"duration\",\"direction\":\"shortest\"");
        String latest = shortest.replace("duration", "time").replace("shortest", "latest");
        VisualPlan quick = ok(shortest, frameOf("Bus · 2 h","Train · 45 min"), "shortest").plan;
        check("n2".equals(quick.compare().winnerId) && quick.summary.contains("shortest at 45 min, 1 h 15 min shorter than Bus"), "fastest trip");
        VisualPlan late = ok(latest, frameOf("Bus · 09:15", "Train · 11:30"), "latest").plan;
        check("n2".equals(late.compare().winnerId) && late.summary.contains("latest at 11:30, 2 h 15 min after Bus"), "latest arrival");
        fails(shortest.replace("shortest","latest"), frameOf("A · 1 h","B · 2 h"), VisualPlanner.Code.MALFORMED, "direction mismatch");
        ScreenFrame breaks = frameOf("Morning shift · 10:15–10:30", "Lunch cover · 12:40–13:25", "Afternoon · 15:05–15:35");
        VisualPlanner.Outcome dur = ok("{\"tool\":\"visual\",\"version\":1,\"parts\":["
            + "{\"type\":\"card\",\"title\":\"Longest break\",\"body\":\"Times read from visible rows.\"},"
            + "{\"type\":\"compare\",\"basis\":\"duration\",\"ids\":[\"n1\",\"n2\",\"n3\"]},"
            + "{\"type\":\"highlight\",\"ids\":[\"n2\"]},"
            + "{\"type\":\"arrow\",\"id\":\"n2\",\"label\":\"Longest break\"}]}", breaks, "duration compare");
        VisualPlan.Compare dc = dur.plan.compare();
        check(dc != null && dc.duration() && "n2".equals(dc.winnerId) && dc.rows.size() == 3, "duration winner");
        check("15 min".equals(dc.row("n1").shownText) && "45 min".equals(dc.row("n2").shownText)
            && "30 min".equals(dc.row("n3").shownText), "duration values formatted locally");
        check("30 min".equals(dc.savingText), "duration saving computed locally");
        check(dur.plan.summary.contains("Lunch cover is longest at 45 min") && dur.plan.summary.contains("30 min longer than Morning shift"),
            "duration summary: " + dur.plan.summary);
        // Missing time evidence is refused, never guessed.
        ScreenFrame missing = frameOf("Morning shift · 10:15–10:30", "Lunch cover · time not listed");
        fails("{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"compare\",\"basis\":\"duration\",\"ids\":[\"n1\",\"n2\"]}]}",
            missing, VisualPlanner.Code.MISSING_EVIDENCE, "missing duration evidence");
        fails("{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"compare\",\"basis\":\"time\",\"ids\":[\"n1\",\"n2\"]}]}",
            missing, VisualPlanner.Code.MISSING_EVIDENCE, "missing clock evidence");
        // Time comparison across rows and tie handling.
        ScreenFrame clock = frameOf("Coastal · 08:15", "Express · 08:45", "Valley · 09:10");
        VisualPlanner.Outcome time = ok("{\"tool\":\"visual\",\"version\":1,\"parts\":["
            + "{\"type\":\"compare\",\"basis\":\"time\",\"ids\":[\"n1\",\"n2\",\"n3\"]}]}", clock, "time compare");
        check(time.plan.compare().time() && "n1".equals(time.plan.compare().winnerId)
            && "08:15".equals(time.plan.compare().row("n1").shownText) && "55 min".equals(time.plan.compare().savingText),
            "time winner and gap");
        check(time.plan.summary.contains("Coastal is earliest at 08:15, 55 min before Valley at 09:10"), "time summary: " + time.plan.summary);
        fails("{\"tool\":\"visual\",\"version\":1,\"parts\":["
            + "{\"type\":\"compare\",\"basis\":\"time\",\"ids\":[\"n1\",\"n2\"]},"
            + "{\"type\":\"arrow\",\"id\":\"n2\",\"label\":\"Earliest\"}]}",
            clock, VisualPlanner.Code.MALFORMED, "temporal winner arrow must point to earliest");
        VisualPlanner.Outcome tie = ok("{\"tool\":\"visual\",\"version\":1,\"parts\":["
            + "{\"type\":\"compare\",\"basis\":\"duration\",\"ids\":[\"n1\",\"n2\"]}]}",
            frameOf("A · 10:00–10:30", "B · 11:00–11:30"), "duration tie");
        check(tie.plan.compare().tie && tie.plan.compare().lowestIds.size() == 2 && tie.plan.compare().winnerId == null
            && tie.plan.summary.contains("A and B tie at 30 min"), "duration tie: " + tie.plan.summary);
        // Cross-midnight durations use the next day.
        VisualPlanner.Outcome night = ok("{\"tool\":\"visual\",\"version\":1,\"parts\":["
            + "{\"type\":\"compare\",\"basis\":\"duration\",\"ids\":[\"n1\",\"n2\"]}]}",
            frameOf("Night · 23:30–00:15", "Day · 09:00–09:10"), "cross midnight");
        check("45 min".equals(night.plan.compare().row("n1").shownText) && "n1".equals(night.plan.compare().winnerId),
            "cross-midnight duration");
        // Numbered timeline for durations and prices, ties share rank and skip.
        VisualPlanner.Outcome timeline = ok("{\"tool\":\"visual\",\"version\":1,\"parts\":["
            + "{\"type\":\"timeline\",\"metric\":\"duration\",\"ids\":[\"n1\",\"n2\",\"n3\"]}]}", breaks, "duration timeline");
        VisualPlan.Timeline tl = timeline.plan.timeline();
        check(tl != null && tl.entries.size() == 3 && "n2".equals(tl.entries.get(0).id) && tl.entries.get(0).rank == 1
            && "Lunch cover".equals(tl.entries.get(0).name) && "45 min".equals(tl.entries.get(0).valueText)
            && tl.entries.get(1).rank == 2 && tl.entries.get(2).rank == 3, "duration timeline order");
        VisualPlanner.Outcome tieTimeline = ok("{\"tool\":\"visual\",\"version\":1,\"parts\":["
            + "{\"type\":\"timeline\",\"metric\":\"duration\",\"ids\":[\"n1\",\"n2\"]}]}",
            frameOf("A · 10:00–10:30", "B · 11:00–11:30"), "tie timeline");
        check(tieTimeline.plan.timeline().entries.get(0).tied && tieTimeline.plan.timeline().entries.get(1).tied
            && tieTimeline.plan.timeline().entries.get(0).rank == 1 && tieTimeline.plan.timeline().entries.get(1).rank == 1,
            "tie timeline ranks");
        VisualPlanner.Outcome priceTimeline = ok("{\"tool\":\"visual\",\"version\":1,\"parts\":["
            + "{\"type\":\"timeline\",\"metric\":\"per_litre\",\"ids\":[\"n1\",\"n2\"]}]}", frame, "price timeline");
        check("n2".equals(priceTimeline.plan.timeline().entries.get(0).id)
            && "$3.50/L".equals(priceTimeline.plan.timeline().entries.get(0).valueText), "price timeline local unit price");
        VisualPlanner.Outcome durationChart = ok("{\"tool\":\"visual\",\"version\":1,\"parts\":["
            + "{\"type\":\"chart\",\"metric\":\"duration\",\"ids\":[\"n1\",\"n2\",\"n3\"]}]}", breaks, "duration chart");
        VisualPlan.Chart dchart = durationChart.plan.chart();
        check(dchart.bars.size() == 3 && "45 min".equals(dchart.bars.get(1).text)
            && dchart.bars.get(1).fraction >= 1d - 1e-9
            && Math.abs(dchart.bars.get(0).fraction - 15.0 / 45.0) < 1e-9, "duration chart zero baseline");
        check(VisualPlanner.screenDependent("Which gives me more for my money?"), "unanticipated money phrasing");
        check(VisualPlanner.screenDependent("Which gives me the longest break?"), "unanticipated break phrasing");
        check(VisualPlanner.screenDependent("Find my itinerary in Travel Board and show the earliest arrival."), "itinerary phrasing");
        check(!VisualPlanner.screenDependent("Which river is the longest?"), "general knowledge still excluded");
        // Local basis switch keeps hyphenated phrasing and recomputes totals.
        VisualPlanner.Outcome re = VisualPlanner.recompare(dur.plan, breaks, "per_litre");
        check(!re.ok(), "temporal compare is not a price basis switch");
    }

    private static void extensionChecks() {
        VisualPlanner.PartValidator validator = new VisualPlanner.PartValidator() {
            public VisualPlan.Part validate(Map<String, Object> raw, ScreenFrame f) throws VisualPlanner.Failure {
                if (!raw.keySet().equals(new HashSet<>(Arrays.asList("type", "note")))) throw new VisualPlanner.Failure(VisualPlanner.Code.MALFORMED, "note_fields");
                String note = VisualPlanner.plain(raw.get("note"), 24, "note", false);
                if (f.find("n1") == null) throw new VisualPlanner.Failure(VisualPlanner.Code.MISSING_EVIDENCE, "row");
                Map<String, Object> fields = new LinkedHashMap<>();
                fields.put("note", note);
                fields.put("id", "n1");
                return new VisualPlan.Extension("note", fields);
            }
        };
        check(!VisualPlanner.registerExtension("card", "{}", validator), "cannot override built-in");
        check(VisualPlanner.registerExtension("note", "{\"note\":\"string\"}", validator), "register note");
        check(!VisualPlanner.registerExtension("note", "{}", validator), "no duplicate extension");
        check(VisualPlanner.registeredExtensionTypes().equals(Collections.singletonList("note")), "registered types");
        ToolCatalog catalog = ToolCatalog.defaults();
        check(catalog.providerSchema().contains("\"note\""), "catalog lists extension schema");
        VisualPlanner.Outcome out = ok("{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"note\",\"note\":\"Remember\"}]}", frame, "extension plan");
        check(out.plan.part(VisualPlan.Extension.class) != null && out.plan.part(VisualPlan.Extension.class).fields.get("note").equals("Remember"), "extension fields");
        fails("{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"note\",\"note\":\"Remember\"},{\"type\":\"note\",\"note\":\"Again\"}]}", frame, VisualPlanner.Code.MALFORMED, "duplicate extension part");
        fails("{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"note\",\"note\":\"<b>\"}]}", frame, VisualPlanner.Code.MALFORMED, "extension validator error");
        check(VisualPlanner.unregisterExtension("note"), "unregister note");
        check(!VisualPlanner.unregisterExtension("note"), "unregister twice false");
        check(!catalog.providerSchema().contains("\"note\""), "catalog removes extension schema");
        fails("{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"note\",\"note\":\"Remember\"}]}", frame, VisualPlanner.Code.UNSUPPORTED, "removed extension fails safely");
    }
}
