package com.pocketharness.live;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Deterministic picture ordering, deduplication and ambiguity checks. */
public final class PictureChoiceTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static ScreenBinding.Anchor photo(String id, String label, int x1, int y1, int x2, int y2) {
        return new ScreenBinding.Anchor(id, label, "photo", "", x1, y1, x2, y2,
            label, "android.widget.Button", x1, y1, x2, y2, true, label);
    }

    private static ScreenBinding.Anchor riskyPhoto(String id, String label, int x1, int y1, int x2, int y2,
                                                   String target) {
        return new ScreenBinding.Anchor(id, label, "photo", "", x1, y1, x2, y2,
            target, "android.widget.Button", x1, y1, x2, y2, true, target);
    }

    private static ScreenBinding frame(String digest, ScreenBinding.Anchor... anchors) {
        return new ScreenBinding("t", "go", 0, "browser / 1", digest, 1, 100, Arrays.asList(anchors));
    }

    private static AppGoal goal(String command, boolean allowModel) {
        AppGoal goal = AppGoal.route(command, allowModel);
        if (goal == null || goal.image == null) throw new AssertionError("goal parse: " + command);
        return goal;
    }

    private static String chosen(AppGoal goal, ScreenBinding screen) {
        AgentStep step = goal.image.choose(goal, screen);
        return step == null ? null : step.id;
    }

    private static void shuffledVisualOrder() {
        List<ScreenBinding.Anchor> anchors = new ArrayList<>(Arrays.asList(
            photo("n4", "Image of Valley", 0, 420, 200, 600),
            photo("n2", "Image of Harbor", 320, 0, 520, 200),
            photo("n1", "Image of Aurora", 0, 0, 200, 200),
            photo("n3", "Image of Orchard", 0, 220, 200, 400)));
        Collections.shuffle(anchors, new java.util.Random(7));
        ScreenBinding screen = frame("shuffled", anchors.toArray(new ScreenBinding.Anchor[0]));
        check("n1".equals(chosen(goal("Tap the first picture", true), screen)), "top-left first in shuffled traversal");
        check("n2".equals(chosen(goal("Tap the second picture", true), screen)), "same-row second goes left to right");
        check("n3".equals(chosen(goal("Tap the third picture", true), screen)), "next row third");
        check("n4".equals(chosen(goal("Tap the fourth picture", true), screen)), "bottom row fourth");
        check("n4".equals(chosen(goal("Tap the last picture", true), screen)), "last follows visual order");
        check("n1".equals(chosen(goal("Click on an image", false), screen)), "explicit any picks first safe visual target");
    }

    private static void sameRowOrdering() {
        ScreenBinding.Anchor right = photo("n2", "Image of Harbor", 310, 12, 510, 210);
        ScreenBinding.Anchor left = photo("n1", "Image of Aurora", 10, 0, 210, 200);
        ScreenBinding screen = frame("row", right, left);
        check("n1".equals(chosen(goal("click any one of these pictures", false), screen)), "same row left precedes right");
        check("n2".equals(chosen(goal("Tap the 2nd image", true), screen)), "second in same row is right");
        AppGoal unique = goal("Open the Harbor picture", true);
        check("n2".equals(chosen(unique, screen)), "description resolves unique same-row thumbnail");
    }

    private static void dedupeAndDistinctThumbnails() {
        ScreenBinding.Anchor parent = new ScreenBinding.Anchor("n2", "Image of Cat", "photo", "", 0, 0, 300, 200,
            "Image of Cat", "android.widget.FrameLayout", 0, 0, 300, 200, true, "Image of Cat");
        ScreenBinding.Anchor child = photo("n1", "Image of Cat", 0, 0, 300, 200);
        ScreenBinding.Anchor next = photo("n3", "Image of Harbor", 320, 0, 520, 200);
        ScreenBinding screen = frame("dupe", parent, child, next);
        check("n1".equals(chosen(goal("Click on an image", false), screen)), "identical clickable parent collapsed to one");
        check("n3".equals(chosen(goal("Tap the second picture", true), screen)), "second candidate is next thumbnail");
        ScreenBinding.Anchor firstCat = photo("n1", "Image of Cat", 0, 0, 200, 200);
        ScreenBinding.Anchor secondCat = photo("n2", "Image of Cat", 220, 0, 420, 200);
        ScreenBinding cats = frame("cats", firstCat, secondCat);
        check("n2".equals(chosen(goal("Tap the 2nd picture", true), cats)), "distinct equal-label thumbnails preserved");
        check(chosen(goal("Open the cat picture", true), cats) == null, "ambiguous description asks instead of guessing");
    }

    private static void clarificationsAndOutOfRange() {
        ScreenBinding screen = frame("cats",
            photo("n1", "Image of Cat", 0, 0, 200, 200),
            photo("n2", "Image of Domestic cat", 220, 0, 420, 200));
        AppGoal ask = goal("Open the cat picture", true);
        check(chosen(ask, screen) == null, "two matching photos require clarification");
        check(ask.clarifications.answer("Which picture should I tap?", "No, the second image"), "correction answer accepted");
        check("n2".equals(chosen(ask, screen)), "correction answer selects second photo");
        AppGoal out = goal("Open the cat picture", true);
        check(out.clarifications.answer("Which picture should I tap?", "the fourth one"), "out-of-range answer stored");
        check(chosen(out, screen) == null, "out-of-range answer rejected");
        AppGoal retry = goal("Open the cat picture", true);
        check(retry.clarifications.answer("Which picture should I tap?", "the second one"), "second answer");
        check("n2".equals(chosen(retry, screen)), "clarified ordinal resolves to second candidate");
        check(retry.clarifications.answer("Which picture should I tap?", "the third one") == false,
            "duplicate question cannot be reused");
    }

    private static void staleAnswerAndDigest() {
        ScreenBinding original = frame("digest-one",
            photo("n1", "Image of Cat", 0, 0, 200, 200),
            photo("n2", "Image of Domestic cat", 220, 0, 420, 200));
        AppGoal g = goal("Open the cat picture", true);
        check(g.clarifications.answer("Which picture should I tap?", "the second one"), "answer accepted");
        g.image.expectedDigest = "digest-one";
        check("n2".equals(chosen(g, original)), "matching digest allows clarified choice");
        ScreenBinding changed = frame("digest-two",
            photo("n1", "Image of Cat", 0, 0, 200, 200),
            photo("n2", "Image of Domestic cat", 220, 0, 420, 200));
        check(chosen(g, changed) == null, "stale digest rejects clarified answer");
        AppGoal initial = goal("Tap the second picture", true);
        initial.image.expectedDigest = "before";
        check(chosen(initial, changed) == null, "stale expected digest rejects fresh choice");
    }

    private static void riskyAndNoTargets() {
        ScreenBinding screen = frame("risky",
            riskyPhoto("n1", "Image of Sponsored content", 0, 0, 200, 200, "Sponsored"),
            riskyPhoto("n2", "Image of cat", 220, 0, 420, 200, "Subscribe"),
            photo("n3", "Image of domestic cat", 440, 0, 640, 200));
        check("n3".equals(chosen(goal("Click on an image", false), screen)), "any skips risky photo labels");
        check("n3".equals(chosen(goal("Tap the first picture", true), screen)), "first safe photo ignores unsafe earlier ones");
        check(chosen(goal("Tap the second picture", true), screen) == null, "ordinal counts only safe photos");
        check(chosen(goal("Open the sponsored picture", true), screen) == null, "risky description has no safe target");
        ScreenBinding none = frame("none",
            new ScreenBinding.Anchor("n1", "Subscribe", "button", "", 0, 0, 200, 100,
                "Subscribe", "android.widget.Button", 0, 0, 200, 100, true, "Subscribe"),
            riskyPhoto("n2", "Image of Allow", 0, 120, 200, 300, "Allow"));
        check(chosen(goal("Click on an image", false), none) == null, "no safe picture targets returns null");
        check(chosen(goal("Tap the first picture", true), none) == null, "ordinal with no safe targets returns null");
        ScreenBinding unlabeled = frame("unlabeled",
            photo("n1", "Image of item", 0, 0, 200, 200),
            photo("n2", "Image of object", 0, 220, 200, 420));
        check(chosen(goal("Tap the cat picture", true), unlabeled) == null, "unlabeled bitmap content is not inferred");
    }

    public static void main(String[] args) {
        shuffledVisualOrder();
        sameRowOrdering();
        dedupeAndDistinctThumbnails();
        clarificationsAndOutOfRange();
        staleAnswerAndDigest();
        riskyAndNoTargets();
        System.out.println("Picture reading order, dedupe, clarification, digest and risk checks passed");
    }
}
