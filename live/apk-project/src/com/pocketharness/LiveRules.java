package com.pocketharness.live;

import java.util.Locale;

/** Validate automatic actions and invalidate pending callbacks on cancellation. */
final class LiveRules {
    private volatile int generation;
    int reset() { return ++generation; }
    boolean current(int token) { return generation == token; }

    static boolean cancelled(String text) {
        String s=text.trim().toLowerCase(Locale.ROOT).replace('’','\'');
        return s.isEmpty() || s.matches("(?s).*\\b(do not|don't|dont|don t|never|not|no|instead|actually|wait|cancel|stop|unless|if|without|except|what happens|should i|would it|how do i|how can i)\\b.*")
            || s.matches("(?s).*[;\\r\\n].*");
    }

    static boolean finalSpeech(String text) {
        return text!=null && !text.trim().isEmpty();
    }

    static boolean systemPrompt(String target) {
        return target.startsWith("com.android.permissioncontroller / ") ||
            target.startsWith("com.google.android.permissioncontroller / ") ||
            target.startsWith("com.android.packageinstaller / ") ||
            target.startsWith("com.google.android.packageinstaller / ");
    }

    static boolean manual(String label) {
        return label.trim().toLowerCase(Locale.ROOT).matches(
            "(?s)(send|pay|buy|purchase|transfer|place order|delete|erase|remove account|allow|grant|install|uninstall|subscribe|confirm payment|factory reset|checkout|post|publish|accept|authorize|approve|submit|call|share|sign in|log in|sign out)\\b.*");
    }

    static boolean listControls(String text) {
        return text.trim().toLowerCase(Locale.ROOT).replaceFirst("[.?!]+$","")
            .matches("what can i tap( here)?|what (buttons|options|controls) (are there|are visible|do i have)|(?:show|list|name) (?:the |my |visible )?(buttons|options|controls)");
    }
    static boolean startTalk(String text) {
        return text!=null && text.trim().toLowerCase(Locale.ROOT)
            .matches("(?:please )?(?:keep listening|stay with me|start (?:a )?conversation|start voice follow[- ]?ups)[.!]?");
    }
    // Only a final utterance renews the idle deadline. An app handoff must match
    // the exact package launched by the current command.
    static final class Conversation {
        static final long MAX_MS=90_000L;
        private String target="";
        private long expires;
        private int left;
        boolean active(){return left>0;}
        boolean continuous(){return left==Integer.MAX_VALUE;}
        int turn(){return continuous()?0:4-left;}
        boolean start(String origin,boolean continuous,boolean locked,long now){
            clear();
            if(!canResume(origin,origin,1,locked))return false;
            target=origin;
            left=continuous?Integer.MAX_VALUE:3;
            expires=now+MAX_MS;
            return true;
        }
        boolean valid(String window,boolean locked,long now){
            return now<expires && canResume(target,window,left,locked);
        }
        boolean heard(String window,boolean locked,long now){
            if(!valid(window,locked,now))return false;
            if(continuous())expires=now+MAX_MS;
            return true;
        }
        boolean transfer(String pkg,String window,boolean locked,long now){
            if(!continuous() || now>=expires || locked || pkg==null || pkg.isEmpty() ||
                    window==null || !window.startsWith(pkg+" / ") || systemPrompt(window) ||
                    pkg.matches("(?i).*(bank|wallet|payment|password|authenticator|systemui|permissioncontroller|packageinstaller).*")){
                clear();return false;
            }
            target=window;return true;
        }
        boolean advance(String window,boolean locked,long now){
            if(!valid(window,locked,now)){clear();return false;}
            if(!continuous())left--;
            if(!active()){clear();return false;}
            return true;
        }
        void clear(){left=0;expires=0;target="";}
    }
    // An intent may arrive after cancellation or after another capture has begun.
    // Each launch has a distinct ticket, even within one continuous conversation.
    static final class Capture {
        private int ticket;
        private boolean playback,open;
        int launch(boolean playback){
            this.playback=playback;
            open=true;
            return ++ticket;
        }
        int ticket(){return ticket;}
        boolean accepts(int id,boolean playback,boolean blocked){
            return open && id==ticket && this.playback==playback && !blocked;
        }
        void cancel(){open=false;ticket++;}
    }

    static boolean canResume(String original,String current,int turnsLeft,boolean locked) {
        return !locked && turnsLeft>0 && original!=null && !original.isEmpty()
            && original.equals(current) && !systemPrompt(original);
    }
    static boolean endTalk(String text) {
        return text!=null && text.trim().toLowerCase(Locale.ROOT).matches(
            "(?:please )?(?:stop|cancel|stop listening|end (?:the )?conversation|pause listening|that's all|that’s all)(?: please)?[.!]?");
    }

    static String pointLabel(String text) {
        String s=text.trim().replaceFirst("[?!.]+$","").trim();
        java.util.regex.Matcher m=java.util.regex.Pattern.compile(
            "(?i)^(?:where is|where’s|where's|point to|highlight) +(.+)$|^show me where +(.+) +is$").matcher(s);
        if (!m.matches()) return "";
        return (m.group(1)!=null?m.group(1):m.group(2)).trim().replaceFirst("(?i)^(?:the +)?(.+) +(button|option|tab)$","$1");
    }

    static boolean referent(String label) {
        return label.toLowerCase(Locale.ROOT).matches("it|that|that one|the same one|the other one|the other");
    }

    static String requestedLabel(String text) {
        String s=text.trim().replaceFirst("(?i)^please +","").replaceFirst("[.!]$","").replaceFirst("(?i) +please$","");
        String label=s.replaceFirst("(?i)^(?:tap|click|select|press|choose) +(?:on +)?","");
        if (label.equals(s)) return s.matches("(?i)open (it|that|that one|the other one)") ? s.substring(5) : "";
        return label.trim().replaceFirst("(?i)^(?:the +)?(.+) +(button|option|tab|theme)$","$1");
    }

    static String local(String text) {
        String s = text.trim().toLowerCase(Locale.US)
                .replaceFirst("[.!?]+$", "").trim()
                .replaceFirst("^please +", "").replaceFirst(" +please$", "")
                .replaceFirst("^(launch|start) +", "open ");
        if (s.equals("go home")) return "home";
        if (s.equals("go back")) return "back";
        if (s.equals("scroll up")) return "swipe down";
        if (s.equals("scroll down")) return "swipe up";
        if (s.matches("home|back|swipe (up|down)")) return s;
        if (s.matches("open (it|that|that one|the other one)")) return "";
        if (s.matches("open [\\p{L}0-9 ._-]{1,45}") &&
            !s.matches(".*\\b(and|then|to|with|for)\\b.*")) return s;
        return "";
    }

    static boolean allowed(String s, int nodes) {
        if (s.matches("click #[1-9][0-9]?"))
            return Integer.parseInt(s.substring(7)) <= nodes;
        return s.matches("home|back|swipe (up|down)|open [\\p{L}0-9 ._-]{1,45}|type [^\\p{C}]{1,120}");
    }
}
