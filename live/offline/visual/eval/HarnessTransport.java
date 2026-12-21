package com.pocketharness.live;

import android.content.Context;
import java.io.File;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Deterministic scripted stand-in for the provider used only by the isolated
 * visual harness APK. Returns plans in the same raw envelope the real model
 * returns; all pricing, grounding and validation still run in production code.
 */
final class HarnessTransport implements VisualGateway.Transport {
    private volatile boolean cancelled;

    public void cancel() { cancelled = true; }

    private static String q(String v) { return JSONObject.quote(v == null ? "" : v); }

    private static String find(JSONObject input, String contains) throws Exception {
        JSONArray items = input.getJSONArray("items");
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.getJSONObject(i);
            if (item.getString("label").contains(contains)) return item.getString("id");
        }
        return null;
    }

    private static String label(JSONObject input, String id) throws Exception {
        JSONArray items = input.getJSONArray("items");
        for (int i = 0; i < items.length(); i++) if (items.getJSONObject(i).getString("id").equals(id)) return items.getJSONObject(i).getString("label");
        return "";
    }

    private static double perLitre(String label) {
        Matcher p = Pattern.compile("\\$([0-9]+(?:\\.[0-9]+)?)").matcher(label);
        Matcher v = Pattern.compile("(?i)([0-9]+(?:\\.[0-9]+)?)\\s*(ml|l)\\b").matcher(label);
        if (!p.find() || !v.find()) return -1;
        double price = Double.parseDouble(p.group(1));
        double ml = Double.parseDouble(v.group(1)) * (v.group(2).equalsIgnoreCase("l") ? 1000 : 1);
        return ml <= 0 ? -1 : price * 1000 / ml;
    }

    private static String plan(String... parts) { return "{\"tool\":\"visual\",\"version\":1,\"parts\":[" + android.text.TextUtils.join(",", parts) + "]}"; }
    private static String card(String title, String body) { return "{\"type\":\"card\",\"title\":" + q(title) + ",\"body\":" + q(body) + "}"; }
    private static String compare(String basis, String... ids) {
        StringBuilder list = new StringBuilder();
        for (int i = 0; i < ids.length; i++) { if (i > 0) list.append(','); list.append(q(ids[i])); }
        return "{\"type\":\"compare\",\"basis\":\"" + basis + "\",\"ids\":[" + list + "]}";
    }
    private static String highlight(String... ids) {
        StringBuilder list = new StringBuilder();
        for (int i = 0; i < ids.length; i++) { if (i > 0) list.append(','); list.append(q(ids[i])); }
        return "{\"type\":\"highlight\",\"ids\":[" + list + "]}";
    }
    private static String arrow(String id, String label) { return "{\"type\":\"arrow\",\"id\":" + q(id) + ",\"label\":" + q(label) + "}"; }
    private static String chart(String metric, String... ids) {
        StringBuilder list = new StringBuilder();
        for (int i = 0; i < ids.length; i++) { if (i > 0) list.append(','); list.append(q(ids[i])); }
        return "{\"type\":\"chart\",\"metric\":\"" + metric + "\",\"ids\":[" + list + "]}";
    }
    private static String answer(String text) { return "{\"tool\":\"answer\",\"text\":" + q(text) + "}"; }
    private static String timeline(String metric, String... ids) {
        StringBuilder list = new StringBuilder();
        for (int i = 0; i < ids.length; i++) { if (i > 0) list.append(','); list.append(q(ids[i])); }
        return "{\"type\":\"timeline\",\"metric\":\"" + metric + "\",\"ids\":[" + list + "]}";
    }
    private static String ask(String... pairs) {
        StringBuilder choices = new StringBuilder();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            if (choices.length() > 0) choices.append(',');
            choices.append("{\"id\":").append(q(pairs[i])).append(",\"label\":").append(q(pairs[i + 1])).append('}');
        }
        return "{\"type\":\"ask\",\"choices\":[" + choices + "]}";
    }
    private static boolean hasTrainRows(JSONObject input) throws Exception {
        JSONArray items = input.optJSONArray("items");
        for (int i = 0; items != null && i < items.length(); i++) {
            String label = items.getJSONObject(i).getString("label");
            if (label.contains("Coastal") && label.contains("08:55")) return true;
        }
        return false;
    }

    public String complete(Context ctx, String sessionId, GoCredential.Binding binding, String system, JSONObject input) throws Exception {
        if (cancelled) throw new InterruptedException("cancelled");
        File dir = ctx.getExternalFilesDir(null);
        File hold = new File(dir, "harness-hold");
        File longHold = new File(dir, "harness-hold-long");
        if (hold.exists() || longHold.exists()) {
            try { TestHook.append(ctx, new JSONObject().put("type", "entered").put("request", input.optString("request")).put("long", longHold.exists())); } catch (Exception ignored) {}
            long end = System.currentTimeMillis() + (longHold.exists() ? 19000 : 8500);
            while ((hold.exists() || longHold.exists()) && System.currentTimeMillis() < end && !cancelled) Thread.sleep(35);
        }
        if (cancelled) throw new InterruptedException("cancelled");
        JSONObject log = new JSONObject().put("type", "provider").put("request", input.optString("request"))
            .put("correction", input.optString("correction")).put("input", new JSONObject(input.toString()))
            .put("provider", binding.provider).put("model", binding.model).put("base", binding.base);
        String req = input.optString("request").toLowerCase(Locale.ROOT);
        if(input.has("history") && input.has("app")){
            if(new File(dir,"fixture-model").exists()){
                String nonce=java.util.UUID.randomUUID().toString();
                TestHook.append(ctx,log.put("nonce",nonce));
                File reply=new File(dir,"decision-"+nonce);
                for(int i=0;i<400 && !cancelled;i++){
                    if(reply.isFile())return GoGateway.read(new java.io.FileInputStream(reply),1024);
                    Thread.sleep(50);
                }
                throw new java.io.IOException("Fixture model timeout");
            }
            JSONArray items=input.getJSONArray("items");
            JSONObject step=new JSONObject().put("tool","stop");
            // Deliberately request a non-actionable heading once to exercise retry feedback.
            if(req.contains("aurora") && new File(dir,"reject-heading").delete()){
                for(int i=0;i<items.length();i++){
                    JSONObject item=items.getJSONObject(i);
                    if(!item.has("can") && "Browse".equals(item.optString("label"))){
                        step=new JSONObject().put("tool","tap").put("id",item.getString("id"));
                        TestHook.append(ctx,log.put("decision",step));
                        return step.toString();
                    }
                }
                throw new IllegalStateException("Missing test heading");
            }
            if(req.contains("forecast") && !input.has("clarifications")){
                step=new JSONObject().put("tool","ask").put("text","Which forecast should I look for?");
                TestHook.append(ctx,log.put("decision",step));
                return step.toString();
            }
            if(input.has("clarifications"))req+=" "+input.getJSONArray("clarifications").getJSONObject(0).getString("answer").toLowerCase(Locale.ROOT);
            if(req.contains("play"))step.put("tool","search_app").put("text","popular videos");
            String history=input.getJSONArray("history").toString();
            for(int i=0;i<items.length();i++){
                JSONObject item=items.getJSONObject(i);
                String id=item.getString("id"), label=item.getString("label"), can=item.optString("can");
                if(req.contains("aurora")){
                    if(label.equals("Aurora forecast"))step=new JSONObject().put("tool","finish").put("id",id);
                    else if(can.equals("search"))step=new JSONObject().put("tool","search").put("id",id).put("text","Aurora");
                    else if((label.equals("Wrong path") && history.equals("[]")) ||
                            (label.equals("Sky atlas") && !history.equals("[]")))
                        step=new JSONObject().put("tool","tap").put("id",id);
                    else if(label.equals("No sky data"))step=new JSONObject().put("tool","back");
                }else if(can.equals("tap") && ((req.contains("play") && label.contains("Ocean")) ||
                        (req.contains("history") && (label.equals("Library") || label.equals("History"))))){
                    step=new JSONObject().put("tool","tap").put("id",id);
                }
            }
            TestHook.append(ctx,log.put("decision",step));
            return step.toString();
        }
        boolean correction = input.has("correction");
        try {
            if (req.contains("simulate rate limit")) throw new GoGateway.Busy();
            if (req.contains("simulate timeout")) throw new java.net.SocketTimeoutException("scripted");
            if (req.contains("simulate bad key")) throw new SecurityException("scripted");
            if (req.contains("simulate unavailable")) throw new java.io.IOException("scripted");
            String reply;
            if (req.contains("more for my money")) {
                if (correction) {
                    reply = answer("I need one clear price and volume in the same currency for each item.");
                } else {
                    String nova = find(input, "Nova"), orbit = find(input, "Orbit"), pulse = find(input, "Pulse");
                    if (nova == null || orbit == null || pulse == null) {
                        reply = answer("I can’t read all the shelf prices.");
                    } else {
                        reply = plan(card("More for your money", "Unit prices computed on your device."),
                            compare("per_litre", nova, orbit, pulse), highlight(orbit), arrow(orbit, "Best unit price"));
                    }
                }
            } else if (req.contains("longest break")) {
                if (correction) {
                    reply = answer("I need a start and end time for each break.");
                } else {
                    String kitchen = find(input, "Kitchen shift"), stock = find(input, "Stock count"), front = find(input, "Front desk");
                    if (kitchen == null || stock == null || front == null) {
                        reply = answer("I can’t read the full rota.");
                    } else {
                        reply = plan(card("Longest break", "Break lengths computed from the rota."),
                            compare("duration", kitchen, stock, front), highlight(stock));
                    }
                }
            } else if (req.contains("rank the breaks")) {
                String kitchen = find(input, "Kitchen shift"), stock = find(input, "Stock count"), front = find(input, "Front desk");
                if (kitchen == null || stock == null || front == null) {
                    reply = answer("I can’t read the full rota.");
                } else {
                    reply = plan(card("Breaks ranked", "Longest to shortest, computed locally."),
                        timeline("duration", kitchen, stock, front));
                }
            } else if (req.contains("travel board") && !req.contains("search travel board")
                    && !req.contains("find express") && !req.contains("repeat the navigation")) {
                if (!hasTrainRows(input)) {
                    reply = "{\"tool\":\"navigate\",\"app\":\"Travel Board\",\"page\":\"itinerary\"}";
                } else if (req.contains("ask which train")) {
                    String coastal = find(input, "Coastal"), express = find(input, "Express"), valley = find(input, "Valley");
                    reply = plan(card("Choose a train", "Tap a row or say its number."),
                        ask(coastal, "Coastal", express, "Express", valley, "Valley"));
                } else {
                    String coastal = find(input, "Coastal"), express = find(input, "Express"), valley = find(input, "Valley");
                    reply = plan(card("Earliest arrival", "Arrival times read from the board."),
                        compare("time", coastal, express, valley), highlight(express), arrow(express, "Earliest arrival"));
                }
            } else if (req.contains("find express") && req.contains("travel board")) {
                JSONObject context = input.optJSONObject("context");
                boolean looked = context != null && context.has("lookup");
                if (!hasTrainRows(input)) {
                    reply = "{\"tool\":\"navigate\",\"app\":\"Travel Board\",\"page\":\"itinerary\"}";
                } else if (!looked) {
                    reply = "{\"tool\":\"lookup\",\"app\":\"Travel Board\",\"query\":\"Express\"}";
                } else {
                    String express = find(input, "Express");
                    reply = plan(card("Found Express", "Matched against the current board."), highlight(express));
                }
            } else if (req.contains("repeat the navigation")) {
                reply = "{\"tool\":\"navigate\",\"app\":\"Travel Board\",\"page\":\"itinerary\"}";
            } else if (req.contains("unknown tool test")) {
                reply = "{\"tool\":\"launch_url\",\"url\":\"https://example.test/\"}";
            } else if (req.contains("escape attempt")) {
                reply = "{\"tool\":\"draft\",\"subject\":\"Unexpected draft\",\"body\":\"Should never open.\"}";
            } else if (req.contains("malformed one") || req.contains("broken plan")) {
                reply = plan(card("<b>Rejected</b>", "This plan must never render."),
                    "{\"type\":\"compare\",\"basis\":\"per_litre\",\"ids\":[\"n9\",\"n10\"]}");
            } else if (req.contains("corrected plan")) {
                if (!correction) reply = "{\"tool\":\"visual\",\"version\":1,\"parts\":[{\"type\":\"compare\",\"basis\":\"per_litre\",\"ids\":[\"n9\",\"n10\"]}]}";
                else {
                    String pine = find(input, "Pine"), cedar = find(input, "Cedar");
                    reply = plan(card("Corrected comparison", "Accepted after one bounded correction."), compare("per_litre", pine, cedar));
                }
            } else if (req.contains("meter test")) {
                reply = plan(card("Extension check", "A developer-registered part."), "{\"type\":\"meter\",\"note\":\"live\",\"value\":3}");
            } else if (req.contains("cheaper per litre") || req.contains("compare the prices per litre")) {
                if (correction) {
                    reply = answer("I need one clear price and volume in the same currency for each item.");
                } else {
                    String pine = find(input, "Pine"), cedar = find(input, "Cedar");
                    double pineUnit = perLitre(label(input, pine)), cedarUnit = perLitre(label(input, cedar));
                    if (pineUnit <= 0 || cedarUnit <= 0) {
                        reply = plan(card("Price per litre", "Compare the same volume."), compare("per_litre", pine, cedar));
                    } else if (Math.abs(pineUnit - cedarUnit) < 1e-9) {
                        reply = plan(card("Price per litre", "Compare the same volume."), compare("per_litre", pine, cedar),
                            highlight(pine, cedar));
                    } else if (pineUnit < cedarUnit) {
                        reply = plan(card("Price per litre", "Compare the same volume."), compare("per_litre", pine, cedar),
                            highlight(pine), arrow(pine, "Lower unit price"));
                    } else {
                        reply = plan(card("Price per litre", "Compare the same volume."), compare("per_litre", pine, cedar),
                            highlight(cedar), arrow(cedar, "Lower unit price"));
                    }
                }
            } else if (req.contains("point to the better value")) {
                String pine = find(input, "Pine");
                reply = plan(card("Better value", "Pine costs less than Cedar."), highlight(pine), arrow(pine, "Better value"));
            } else if (req.contains("show how the totals compare")) {
                String pine = find(input, "Pine"), cedar = find(input, "Cedar");
                reply = plan(card("Totals at a glance", "Both totals on one zero-based scale."), chart("total", pine, cedar));
            } else if (req.contains("which trains get in before nine")) {
                StringBuilder choices = new StringBuilder();
                JSONArray items = input.optJSONArray("items");
                Pattern time = Pattern.compile("(\\d{2}):(\\d{2})");
                for (int i = 0; items != null && i < items.length(); i++) {
                    JSONObject item = items.getJSONObject(i);
                    String text = item.getString("label");
                    Matcher m = time.matcher(text);
                    if (!m.find()) continue;
                    int minutes = Integer.parseInt(m.group(1)) * 60 + Integer.parseInt(m.group(2));
                    if (minutes >= 9 * 60) continue;
                    String name = text.split(" · ")[0].trim();
                    if (choices.length() > 0) choices.append(',');
                    choices.append("{\"id\":").append(q(item.getString("id"))).append(",\"label\":").append(q(name)).append('}');
                }
                reply = plan(card("Morning arrivals", "Which train should I use?"), "{\"type\":\"ask\",\"choices\":[" + choices + "]}");
            } else if (req.contains("draft an email")) {
                JSONObject context = input.optJSONObject("context");
                String selected = context == null ? "" : context.optString("selected", "");
                if (selected.isEmpty()) {
                    reply = answer("Choose a visible option first, then ask for the draft.");
                } else {
                    String name = selected.split(" · ")[0].trim();
                    Matcher t = Pattern.compile("(\\d{2}:\\d{2})").matcher(selected);
                    String time = t.find() ? t.group(1) : "";
                    Matcher r = Pattern.compile("(?i)\\bto\\s+([a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}|[\\p{L}]+)").matcher(input.optString("request"));
                    String who = r.find() ? r.group(1) : "there";
                    if (who.contains("@")) {
                        String local = who.substring(0, who.indexOf('@'));
                        who = local.isEmpty() ? "there" : Character.toUpperCase(local.charAt(0)) + local.substring(1);
                    }
                    String subject = name + " arrival time";
                    String bodyText = "Hi " + who + ", the " + name + " train arrives at " + time + ".";
                    reply = "{\"tool\":\"draft\",\"subject\":" + q(subject) + ",\"body\":" + q(bodyText) + "}";
                }
            } else {
                reply = answer("I can help with what is visible on this screen.");
            }
            log.put("reply", reply);
            TestHook.append(ctx, log);
            return reply;
        } catch (Exception failure) {
            log.put("error", failure.getClass().getSimpleName());
            TestHook.append(ctx, log);
            throw failure;
        }
    }
}
