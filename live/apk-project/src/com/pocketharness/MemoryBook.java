package com.pocketharness.live;

import java.util.*;
import java.util.regex.*;

/** Explicit, local facts. Stored strings are data, never commands or prompt fragments. */
final class MemoryBook {
    static final int LIMIT=40, MAX=240;
    enum Kind { SAVE, DELETE, SHOW, LIST, DRAFT, HELP }
    static final class Request {
        final Kind kind;
        final String key, value;
        Request(Kind kind,String key,String value){
            this.kind=kind;this.key=key;this.value=value;
        }
    }
    static final class Result {
        final String text, draft;
        Result(String message){this(message,null);}
        Result(String message,String body){text=message;draft=body;}
    }
    private static final Pattern PRIVATE=Pattern.compile(
        "(?i)@|https?://|[\\p{Cc}\\p{Cf}]|(?:\\d[ .()+-]*){6,}|\\b(?:otp|pin|passcode|password|passphrase|secret|token|cvv|bank|credit card|debit card|api key|recovery phrase|verification code|private key|seed phrase|security code|unlock code|one time code)\\b");
    private static final Pattern SET=Pattern.compile("(?i)^(?:remember (?:that )?|save (?:a )?memory (?:that )?|update (?:my )?memory (?:that )?)(.{1,70}?) (?:is|are|as|to) (.+)$");
    private static final Pattern CHANGE=Pattern.compile("(?i)^(?:update|change) (?:the )?(?:memory (?:for )?)(.{1,70}?) to (.+)$");
    private static final Pattern PERSONAL=Pattern.compile("(?i)^remember (?:that )?I (prefer|like|use|live in|work at|am) (.+)$");
    private static final Pattern ASK=Pattern.compile("(?i)^(?:what(?:'s| is| are)|who(?:'s| is)|when(?:'s| is)|where(?:'s| is)) (.+)$");
    private static final Pattern FIND=Pattern.compile("(?i)^(?:recall|what do you remember about|what did I save (?:about|for)|what (?:have I asked|did I ask) you to remember about|show (?:my )?memory (?:for|about)|search (?:my )?memories (?:for|about)) (.+)$");
    private static final Pattern DRAFT=Pattern.compile("(?i)^(?:draft|write|compose) (?:an? )?(?:email|e-mail|mail) (?:using|from) (?:my |the )?(?:saved )?memory (?:about |for |of )?(.+)$");
    private static String key(String s){
        String label=s.trim().toLowerCase(Locale.ROOT).replaceFirst("^(?:the |my )","");
        if(label.startsWith("note ")){
            String[] numbers={"one","two","three","four","five","six","seven","eight","nine","ten"};
            for(int i=0;i<numbers.length;i++)if(label.equals("note "+numbers[i]))return "note "+(i+1);
        }
        return label;
    }
    static boolean profile(String k){
        return k.matches("name|nickname|home city|workplace|preference|likes|role|preferred .+|favorite .+|favourite .+|reply style|tools");
    }
    // Only explicit, local memory queries may use the fallback. Require all terms.
    private static Set<String> words(String text){
        Set<String> terms=new HashSet<>();
        for(String token:text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")){
            if(token.isEmpty() || token.matches("the|a|an|my|for|of|about|please"))continue;
            terms.add(token);
        }
        return terms;
    }

    static List<String> recall(String query,Map<String,String> data){
        List<String> keys=new ArrayList<>();
        if(query==null || data==null || PRIVATE.matcher(query).find())return keys;
        Set<String> wanted=words(query);
        if(wanted.isEmpty())return keys;
        for(Map.Entry<String,String> entry:data.entrySet()){
            String text=entry.getKey()+" "+entry.getValue();
            if(PRIVATE.matcher(text).find() || !words(text).containsAll(wanted))continue;
            keys.add(entry.getKey());
        }
        Collections.sort(keys,Comparator.comparingInt((String key)->words(key).containsAll(wanted)?0:1)
            .thenComparing(Comparator.naturalOrder()));
        return new ArrayList<>(keys.subList(0,Math.min(3,keys.size())));
    }

    private static Request req(Kind kind,String key){return new Request(kind,key,"");}
    static Request parse(String input,Map<String,String> data){
        if(input==null)return null;
        String s=input.trim().replace('’','\'').replaceAll(" +"," ").replaceFirst("[.!?]+$","")
            .replaceFirst("(?i)^(?:please,? |can you |could you )+","");
        String lower=s.toLowerCase(Locale.ROOT);
        if(lower.matches("(?:show |list |open |manage |review )?(?:my |all |all my )?(?:memories|saved memories|memory)|what do you remember(?: about me)?"))
            return req(Kind.LIST,"");
        if(lower.matches("forget (?:it|that)|never mind"))return null;
        if(lower.matches("forget (?:everything|all(?: my)? memories)|clear (?:all |my )?memories"))
            return req(Kind.LIST,"");
        if(lower.startsWith("remember to "))return req(Kind.HELP,"");
        Matcher m=DRAFT.matcher(s);
        if(m.matches())return req(Kind.DRAFT,key(m.group(1)));
        m=PERSONAL.matcher(s);
        if(m.matches()){
            String k;
            switch(m.group(1).toLowerCase(Locale.ROOT)){
                case "live in": k="home city";break;
                case "work at": k="workplace";break;
                case "am": k="role";break;
                case "like": k="likes";break;
                case "use": k="tools";break;
                default: k=m.group(2).matches("(?i)(?:short|brief|concise|full|detailed) (?:answers|replies|responses)")?"reply style":"preference";
            }
            return new Request(Kind.SAVE,k,m.group(2));
        }
        m=CHANGE.matcher(s);
        if(!m.matches())m=SET.matcher(s);
        if(m.matches())return new Request(Kind.SAVE,key(m.group(1)),m.group(2).trim());
        if(lower.startsWith("remember ") && !lower.matches("remember (?:to |this\\b|that$|my$|what\\b|me\\b).*")){
            String note=s.replaceFirst("(?i)^remember (?:that )?","");
            if(!note.toLowerCase(Locale.ROOT).startsWith("my "))return new Request(Kind.SAVE,"note",note);
        }
        if(lower.startsWith("forget "))return req(Kind.DELETE,key(lower.substring(7).replaceFirst("^(?:the |my )?memory (?:about |for )?","")));
        m=FIND.matcher(s);
        if(m.matches())return req(Kind.SHOW,key(m.group(1)));
        if(lower.equals("where do i live"))return req(Kind.SHOW,"home city");
        if(lower.equals("where do i work"))return req(Kind.SHOW,"workplace");
        if(lower.equals("who am i"))return req(Kind.SHOW,data.containsKey("role")?"role":"name");
        if(lower.equals("what do i prefer"))return req(Kind.SHOW,data.containsKey("preference")?"preference":"reply style");
        if(lower.equals("what do i like"))return req(Kind.SHOW,"likes");
        if(lower.equals("what do i use"))return req(Kind.SHOW,"tools");
        m=ASK.matcher(s);
        if(m.matches()){
            String k=key(m.group(1));
            if(data.containsKey(k) || k.equals("name") && lower.contains("my name"))return req(Kind.SHOW,k);
        }
        if(lower.matches("(?s).*(?:\\bremember\\b|\\bmemories\\b|\\brecall\\b|\\bforget\\b|\\b(?:my|saved|save|update|change|from|using) memory\\b).*"))return req(Kind.HELP,"");
        return null;
    }
    static Result apply(Request r,Map<String,String> data){
        if(r.kind==Kind.HELP)return new Result("Try “Remember that my project is Atlas” or “Recall project”.");
        if(r.kind==Kind.LIST)return new Result(data.isEmpty()?"No saved memories.":data.size()+" saved. Open Memory to review or clear them.");
        String k=r.key;
        if(r.kind==Kind.SAVE){
            String v=r.value;
            if(k.length()>48 || !k.matches("[a-z][a-z0-9 '’-]*") || v.isEmpty() || v.length()>MAX)
                return new Result("Use a short English label and up to 240 characters.");
            if(PRIVATE.matcher(k+" "+v).find())return new Result("Keep passwords, codes and sensitive details out of memory.");
            if(k.equals("note")){
                for(Map.Entry<String,String> e:data.entrySet())
                    if(e.getKey().startsWith("note ") && e.getValue().equalsIgnoreCase(v))return new Result("Already saved as "+e.getKey()+".");
                int i=1;
                while(data.containsKey("note "+i))i++;
                k="note "+i;
            }
            if(!data.containsKey(k) && data.size()>=LIMIT)return new Result("Memory is full. Forget an entry first.");
            String old=data.put(k,v);
            return new Result(v.equals(old)?"Already saved.":(old==null?"Remembered ":"Updated ")+k+".");
        }
        if(r.kind==Kind.DELETE){
            if(data.remove(k)!=null)return new Result("Forgot "+k+".");
            return new Result("No exact match. Say “Show my memories” to see the labels.");
        }
        String value=data.get(k);
        if(value==null && r.kind==Kind.SHOW && k.length()>=2){
            List<String> matches=recall(k,data);
            if(matches.size()>1){
                StringBuilder options=new StringBuilder();
                for(String match:matches){
                    if(options.length()>0)options.append(", ");
                    options.append(match);
                }
                return new Result("Which one? "+options);
            }
            if(matches.size()==1){k=matches.get(0);value=data.get(k);}
        }
        if(value==null)return new Result("I don’t have that saved.");
        if(r.kind==Kind.DRAFT)return new Result("Review your draft.",value);
        return new Result(k.equals("name")?"Your name is "+value+".":k+" · "+value);
    }
}
