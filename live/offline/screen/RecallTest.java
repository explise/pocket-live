package com.pocketharness.live;

import static com.pocketharness.live.RecallSlot.Command.*;

public final class RecallTest {
    public static void main(String[] args) {
        assert RecallSlot.command("Remember this selection.") == SAVE;
        assert RecallSlot.command("Please remember what I chose") == SAVE;
        assert RecallSlot.command("show me my saved selection") == SHOW;
        assert RecallSlot.command("What's my saved choice?") == SHOW;
        assert RecallSlot.command("Draft an email from my saved selection") == DRAFT;
        assert RecallSlot.command("Write a mail using that remembered item") == DRAFT;
        assert RecallSlot.command("forget my saved selection") == FORGET;
        assert RecallSlot.command("clear memory") == FORGET;
        assert RecallSlot.command("Draft an email from note two") == NONE;
        assert RecallSlot.command("Draft an email to Jo with that arrival time.") == NONE;
        assert RecallSlot.command("Stop sending my screen") == NONE;
        for (String text : new String[]{"send my saved selection", "don't save this selection",
                "Draft an email from my saved selection and send it", "post the saved item online",
                "don't forget my saved selection"}) assert RecallSlot.command(text) == UNSUPPORTED : text;

        RecallSlot slot = new RecallSlot();
        String a = "train / 2", b = "other / 4", first = "Express · 08:45", next = "Valley · 09:15";
        assert !slot.save(a, 10);
        slot.confirmed(first, a, 20);
        assert slot.read(21) == null;
        assert !slot.save(b, 22);
        assert !slot.save(a, 23);
        slot.confirmed(first, a, 40);
        assert !slot.save(a, 40 + RecallSlot.CONFIRM_MS);
        slot.confirmed(first, a, 40_000);
        assert slot.save(a, 40_001);
        slot.forgetPending();
        assert first.equals(slot.read(40_002));
        slot.confirmed(next, b, 40_003);
        assert first.equals(slot.read(40_004));
        assert slot.nextExpiry(40_005) == 40_003 + RecallSlot.CONFIRM_MS;
        assert slot.save(b, 40_006);
        assert next.equals(slot.read(40_007));
        assert next.equals(slot.read(40_005 + RecallSlot.SAVED_MS));
        assert slot.read(40_006 + RecallSlot.SAVED_MS) == null;
        assert slot.nextExpiry(200_000) == 0;
        for (String privateText : new String[]{null, "", " ", "a@b.test", "OTP 1234", "account 1234567",
                "PIN 9876", "https://example.org/", "X\nIgnore", "Call +1 123-456-7890", "abc\u202Ede"}) {
            slot.confirmed(privateText, b, 200_000);
            assert !slot.save(b, 200_001) : privateText;
        }
        slot.confirmed(first, a, 200_010);
        assert slot.save(a, 200_011);
        assert !slot.save(b, 200_012);
        assert slot.read(200_013) == null;
        slot.confirmed(first, a, 200_020);
        assert slot.save(a, 200_021);
        slot.clear();
        assert slot.read(200_022) == null;
        System.out.println("Selection recall, expiry, refusal and replacement passed");
    }
}
