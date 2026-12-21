package com.pocketharness.live;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only explicit requests for these two system switches can enter the write path. */
final class SwitchGoal {
    private static final String DEVICE="(wi[ ‑-]?fi|blue ?tooth)";
    final String label;
    final boolean on;
    private SwitchGoal(String name,boolean on){
        this.label=name.startsWith("wi")?"Wi-Fi":"Bluetooth";
        this.on=on;
    }
    static SwitchGoal parse(String text){
        String s=text.toLowerCase(Locale.ROOT).replaceFirst(" please$","");
        Matcher state=Pattern.compile("(?:turn|switch|set) "+DEVICE+" (?:to )?(on|off)").matcher(s);
        if(state.matches())return new SwitchGoal(state.group(1),state.group(2).equals("on"));
        Matcher first=Pattern.compile("(?:(?:turn|switch) (on|off)|enable|disable) "+DEVICE).matcher(s);
        if(first.matches())return new SwitchGoal(first.group(2),s.startsWith("enable ") || "on".equals(first.group(1)));
        return null;
    }
    static boolean canContinue(String app,String window){
        return "com.android.settings".equals(app) && window!=null && window.startsWith(app+" / ")
            && !LiveRules.systemPrompt(window);
    }
    static boolean used(boolean toggle, boolean pressed, boolean seen, int count){
        return toggle?pressed:seen || count>=3;
    }
    // A slow first activity launch must not consume the entire observation budget.
    static long arrivalDeadline(long now,long deadline,boolean entered){
        if(entered || now>=deadline)return deadline;
        return Math.max(deadline,now+4500);
    }
    // A radio can remain disabled while its adapter initializes. Wait without retrying the press.
    long verifyMillis(){return wifi()?8500:14000;}
    String state(){return on?"on":"off";}
    String reverse(){return "Turn "+label+(on?" off":" on");}
    boolean wifi(){return label.equals("Wi-Fi");}
    boolean target(String title){
        String normalized=ScreenGoal.clean(title).replace("wi fi","wifi");
        return normalized.matches(wifi()?"(use )?wifi":"(use )?bluetooth");
    }
    boolean link(String title,String summary){
        if(target(title))return true;
        // Some Settings builds omit the summary on these exact subpages.
        if(!wifi() && ScreenGoal.clean(title).matches("connection preferences|connected devices"))return true;
        String name=ScreenGoal.clean(title);
        return (wifi()?name.matches("internet|network internet|network and internet"):
                name.matches("connected devices|connection preferences|connections")) &&
                RowQuery.score(label,title,summary)>0;
    }
}
