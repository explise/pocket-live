package com.pocketharness.live;

import java.io.*;
import java.util.*;

/** English grammar with an optional locally supplied classifier and target ranker. */
final class English {
    private final Map<String,byte[]> weights=new HashMap<>();
    private final String[] names;
    private final float[] bias,scale,rank=new float[10];

    English() {
        names=new String[0];
        bias=scale=new float[0];
    }
    English(InputStream input) throws IOException {
        try (DataInputStream in=new DataInputStream(new BufferedInputStream(input))) {
            if (in.readInt()!=0x504c3137) throw new IOException("Model version");
            int n=in.readInt(),features=in.readInt();
            names=new String[n]; bias=new float[n]; scale=new float[n];
            for(int i=0;i<n;i++){ names[i]=in.readUTF(); bias[i]=in.readFloat(); scale[i]=in.readFloat(); }
            for(int i=0;i<features;i++){
                String s=in.readUTF(); byte[] w=new byte[n]; in.readFully(w); weights.put(s,w);
            }
            for(int i=0;i<rank.length;i++) rank[i]=in.readFloat();
        }
    }
    String classify(String text) {
        if(names.length==0) {
            String s=text.toLowerCase(Locale.ROOT);
            if(s.matches("(bring up|switch to|run|pull up|take me to|go into|load) .+"))return "open";
            if(s.matches("(pick|go with|hit|push|touch) .+"))return "tap";
            if(s.matches("(where can i find|locate|point out|mark|show me the) .+"))return "point";
            return "reject";
        }
        int[] sums=new int[names.length];
        Set<String> seen=new HashSet<>();
        int count=0;
        for(String word:text.toLowerCase(Locale.ROOT).split("\\s+")) {
            String padded=" "+word+" ";
            for(int n=2;n<=4;n++) for(int i=0;i+n<=padded.length();i++) {
                String key=padded.substring(i,i+n);
                byte[] w=weights.get(key);
                if(w==null || !seen.add(key)) continue;
                count++;
                for(int j=0;j<w.length;j++) sums[j]+=w[j];
            }
        }
        if(count==0) return "reject";
        double best=-1e9,second=best;
        String winner="reject";
        for(int j=0;j<sums.length;j++){
            double score=bias[j]+scale[j]*sums[j]/Math.sqrt(count);
            if(score>best){second=best; best=score; winner=names[j];}
            else second=Math.max(second,score);
        }
        return best>-.15 && best-second>.28 ? winner : "reject";
    }
    private static String clean(String value) {
        return value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+"," ").trim();
    }
    private double score(String a,String b) {
        Set<String> q=new HashSet<>(Arrays.asList(a.split(" ")));
        Set<String> l=new HashSet<>(Arrays.asList(b.split(" ")));
        int x=q.size(),y=l.size();
        q.retainAll(l);
        int k=q.size();
        double[] f={1,k==x && k==y?1:0,(double)k/x,(double)k/y,(double)k/(x+y-k),
            b.startsWith(a+" ")?1:0,b.endsWith(" "+a)?1:0,b.contains(a)?1:0,y-k,x-k};
        double s=0;
        for(int i=0;i<f.length;i++) s+=rank[i]*f[i];
        return 1/(1+Math.exp(-s));
    }
    // Return -2 on ambiguity and -1 on low confidence. Only harmless label expansions can auto-tap.
    int select(String query,List<String> labels,boolean point) {
        String a=clean(query);
        if(a.isEmpty()) return -1;
        double best=0,second=0;
        int index=-1;
        for(int i=0;i<labels.size();i++) {
            String b=clean(labels.get(i));
            if(b.isEmpty()) continue;
            boolean exact=labels.get(i).equalsIgnoreCase(query);
            if(!exact && !point && !b.equals(a+" settings") && !b.equals(a+" button") && !b.equals("my "+a)) continue;
            double p=exact?2:names.length==0 ? (b.equals(a+" settings") || b.equals(a+" button") || b.equals("my "+a) ? 1 : 0) : score(a,b);
            if(p>best){second=best;best=p;index=i;}
            else second=Math.max(second,p);
        }
        if(best<(point?.72:.9)) return -1;
        return best-second<.18?-2:index;
    }

    static final class Step {
        final String kind,arg;
        Step(String k,String a){kind=k;arg=a;}
        public String toString(){return kind+" "+arg;}
    }
    private static Step target(String kind,String text,String prefix) {
        String arg=text.replaceFirst("(?i)^(?:"+prefix+") +","");
        if(arg.equals(text) || arg.isEmpty() || arg.length()>120) return null;
        return new Step(kind,arg);
    }
    private Step parse(String raw) {
        String s=raw.trim().replaceFirst("(?i)^(?:can you |could you |would you )?(?:please )?","").trim();
        if(s.isEmpty()) return null;
        if(s.matches("(?i)scroll (down )?until (you (see|find) )?.+"))
            return target("seek",s,"scroll (?:down )?until you (?:see|find)|scroll (?:down )?until");
        if(s.matches("(?i)(which|what)( [a-z]+){0,2} (is|are) (currently )?(chosen|selected|checked)[?.!]?"))
            return new Step("selected","");
        if(s.matches("(?i)^(type|enter|write|input|fill in) .+"))
            return target("type",s,"type in|type|enter|write|input|fill in");
        s=s.replaceFirst("[.!?]+$","").replaceFirst("(?i) +(please|now)$","").trim();
        String lower=s.toLowerCase(Locale.ROOT);
        if(LiveRules.endTalk(s)) return null;
        if(new LiveContext().recall(s)!=null) return new Step("recall",s);
        String point=LiveRules.pointLabel(s);
        if(!point.isEmpty()) return new Step("point",point);
        if(LiveRules.listControls(s)) return new Step("list","");
        if(lower.matches("which (buttons|controls) can i (tap|press)|what choices do i have( here)?")) return new Step("list","");
        if(lower.matches("what('s| is) (on )?(my |this |the )?screen|read (this|the) screen")) return new Step("read","");
        String label=LiveRules.requestedLabel(s);
        if(!label.isEmpty()) return new Step("tap",label);
        if(lower.startsWith("open up ")) return target("open",s,"open up");
        String direct=LiveRules.local(s);
        if(!direct.isEmpty()) return direct.startsWith("open ")?new Step("open",direct.substring(5)):new Step("nav",direct);
        String kind=classify(s);
        switch(kind) {
            case "open": return target(kind,s.replaceFirst("(?i)^bring up the ","bring up ").replaceFirst("(?i) for me$",""),"bring up|switch to|run|pull up|take me to|open up|go into|load");
            case "tap": return target(kind,s,"pick|go with|hit|push|touch");
            case "point": return target(kind,s,"where can i find|locate|point out|mark|show me the");
            case "read": case "list": return new Step(kind,"");
            case "up": case "down":
                if(!lower.matches("(scroll|go|move|page|swipe) (the page )?(further |back |towards the |to the )?(up|down|top|bottom)( a little| a bit| slightly| some more)?")) return null;
                boolean upward=lower.contains("up")||lower.contains("top");
                if(lower.startsWith("swipe ")) upward=!upward;
                if(upward!=kind.equals("up")) return null;
                return new Step("nav",kind.equals("up")?"swipe down":"swipe up");
            case "home": case "back":
                if(!lower.matches("(go |take me |bring me |return |navigate |show |back |previous |home ).*") ||
                   !lower.matches("(?:(?:go|take|me|bring|return|navigate|show|back|previous|home|to|my|the|screen|page|launcher|last|once|one) *)+")) return null;
                boolean home=lower.contains("home")||lower.contains("launcher");
                boolean back=lower.contains("back")||lower.contains("previous")||lower.contains("last");
                if(home==back || home!=kind.equals("home")) return null;
                return new Step("nav",kind);
            default:return null;
        }
    }
    List<Step> plan(String command) {
        List<Step> plan=new ArrayList<>();
        if(command.length()>480 || LiveRules.cancelled(command)) return plan;
        String[] parts=command.trim().split("(?i)\\s*,?\\s+and then\\s+|\\s*,?\\s+then\\s+|\\s+and\\s+(?=tap |select |press |click |scroll |open |type |choose |go |point |highlight |read |list )",-1);
        if(parts.length>4) return plan;
        for(int i=0;i<parts.length;i++) {
            Step step=parse(parts[i]);
            if(step==null || (step.kind.equals("open") && !LiveRules.allowed("open "+step.arg,0)) ||
                (step.kind.equals("type") && !LiveRules.allowed("type "+step.arg,0)) || (i>0 && step.kind.equals("open")) ||
                (i+1<parts.length && !step.kind.matches("open|nav|tap|point")) ||
                (step.kind.equals("tap") && LiveRules.manual(step.arg))) return Collections.emptyList();
            plan.add(step);
        }
        return plan;
    }
}
