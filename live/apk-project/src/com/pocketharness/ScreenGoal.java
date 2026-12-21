package com.pocketharness.live;
import java.util.*;
import java.util.regex.*;
/** A goal contains app and label constraints. Screen content cannot add steps. */
final class ScreenGoal {
    String query,objective,searchText,plannerSession;
    boolean navigate,openResult;
    ScreenAnswer question;
    SwitchGoal setting;
    ScreenGoal next;
    boolean launchOnly,spoken;
    String resolvedNext;
    String verifiedPrefix="";
    String unavailable(){
        ScreenGoal last=this;
        while(last.next!=null)last=last.next;
        if(setting!=null){
            for(ScreenGoal part=this;part.next!=null;part=part.next)
                if(part.resolvedNext==null && part.next.setting!=null)
                    return part.next.setting.label+" settings unavailable. Nothing changed.";
            if(last.setting!=null || resolvedNext!=null)
                return setting.label+" settings unavailable. Nothing changed.";
        }
        return last.launchOnly?"Couldn’t find "+last.app+". Settings unchanged.":"Use the app’s full name.";
    }

    // Parse all clauses before acting. Only distinct explicit radio changes and a final launch.
    static ScreenGoal sequence(String request){
        String[] clauses=request.split("(?i)\\s*,?\\s+(?:and then|then|and)\\s+",-1);
        if(clauses.length<2 || clauses.length>3)return null;
        ScreenGoal first=null,last=null;
        Set<String> seen=new HashSet<>();
        for(int i=0;i<clauses.length;i++){
            SwitchGoal change=SwitchGoal.parse(clauses[i]);
            ScreenGoal part;
            if(change!=null){
                if(!seen.add(change.label))return null;
                part=new ScreenGoal("Settings","",change.label);
                part.setting=change;
            }else{
                if(i==0 || i!=clauses.length-1)return null;
                Matcher launch=Pattern.compile("(?i)^(?:launch|open|start) (?:the )?([a-z0-9][a-z0-9 ._-]{0,44}?)(?: app)?$").matcher(clauses[i]);
                if(!launch.matches())return null;
                String name=launch.group(1).trim();
                if(name.matches("(?i).*\\b(and|then|or|tap|click|press|open|turn|send|delete|grant|pay|confirm|buy|install)\\b.*")
                    || LiveRules.referent(name) || LiveRules.manual(name))return null;
                part=new ScreenGoal(name,"","Open");
                part.launchOnly=true;
            }
            if(first==null)first=part;
            else last.next=part;
            last=part;
        }
        return first;
    }
    final String app;
    final String[] labels;
    final String stopwatch;
    ScreenGoal(String app,String state,String... labels){
        this.app=app;this.stopwatch=state;this.labels=labels;
    }
    boolean draft(){return labels.length>1 && labels[0].equals("Timer") && labels[1].matches("[0-9]") && app.equals("Clock");}
    String digits(int count){
        StringBuilder value=new StringBuilder();
        for(int i=1;i<=count;i++)value.append(labels[i]);
        return value.toString();
    }
    static String display(String digits){
        String d="000000"+digits;
        d=d.substring(d.length()-6);
        return d.substring(0,2)+"h "+d.substring(2,4)+"m "+d.substring(4)+"s";
    }
    static ScreenGoal timer(String raw){
        Matcher m=Pattern.compile("(?i)^(?:please )?(?:(?:prepare|draft) (?:a )?timer (?:for |with )?(.+)|(?:create|set|prepare) (?:a )?timer (?:for |with )?(.+?)(?:[.,]? (?:do not|don't) start (?:the timer|it)| without starting (?:it|the timer)))[.!]?$").matcher(raw.trim());
        if(!m.matches())return null;
        String duration=(m.group(1)==null?m.group(2):m.group(1)).toLowerCase(Locale.US)
            .replaceFirst("[.!]$","").replaceAll(",? (?:and )?"," ");
        Matcher part=Pattern.compile("(\\d{1,2}|[a-z]+(?: [a-z]+)?) (hours?|minutes?|seconds?)\\b").matcher(duration);
        int[] fields=new int[3];int last=-1,at=0;
        while(at<duration.length()){
            part.region(at,duration.length());
            if(!part.lookingAt())return null;
            int value=ClockCommand.number(part.group(1));
            String unit=part.group(2);
            int pos=unit.startsWith("hour")?0:unit.startsWith("minute")?1:2;
            if(pos<=last || value<0 || value>(pos==0?23:59))return null;
            fields[pos]=value;last=pos;at=part.end();
            if(at<duration.length() && duration.charAt(at++)!=' ')return null;
        }
        String value=String.format(Locale.US,"%02d%02d%02d",fields[0],fields[1],fields[2]).replaceFirst("^0+","");
        if(value.isEmpty())return null;
        String[] labels=new String[value.length()+1];labels[0]="Timer";
        for(int j=0;j<value.length();j++)labels[j+1]=value.substring(j,j+1);
        return new ScreenGoal("Clock","",labels);
    }
    static ScreenGoal parse(String raw){
        if(raw.length()<=260 && !raw.matches("(?s).*[;\\r\\n].*")){
            ScreenGoal timer=timer(raw);
            if(timer!=null)return timer;
        }
        if(raw.length()>260 || LiveRules.cancelled(raw))return null;
        String s=raw.trim().replaceFirst("[.!?]$","").replaceAll("\\s+"," ")
            .replaceFirst("(?i)^(?:please |can you |could you )+","");
        ScreenAnswer question=null;
        Matcher ask=Pattern.compile("(?i)^(search .+?),? (?:and|then|and then) (?:tell me|show me|check) (.+)$").matcher(s);
        if(ask.matches()){
            question=ScreenAnswer.parse(ask.group(2));
            if(question==null)return null;
            s=ask.group(1);
        }
        String request=s.replaceFirst("(?i),? (?:and|then|and then) open (?:it|the (?:matching )?result|the match)$","");
        boolean openResult=!request.equals(s);
        Matcher search=Pattern.compile("(?i)^search (?:the )?([a-z0-9 ._-]{1,45}?)(?: app)? for (.{1,100})$").matcher(request);
        Matcher reverse=Pattern.compile("(?i)^search for (.{1,100}) in (?:the )?([a-z0-9 ._-]{1,45}?)(?: app)?$").matcher(request);
        if(reverse.matches() || search.matches()){
            String app=(reverse.matches()?reverse.group(2):search.group(1)).trim();
            String term=(reverse.matches()?reverse.group(1):search.group(2)).trim();
            if(app.matches("(?i)(?:google )?maps|you ?tube|google|web|internet|browser|online|for") ||
               !LiveRules.allowed("open "+app,0) || app.matches("(?i).*\\b(and|or|then|tap|open|click)\\b.*") ||
               term.matches("(?i).*\\b(then|password|passcode|otp|pin code)\\b.*|.*\\band (open|tap|delete|send|press|post|click)\\b.*") ||
               term.matches(".*\\p{C}.*") || clean(term).isEmpty())return null;
            ScreenGoal g=new ScreenGoal(app,"","Search");
            g.objective="Search for "+term;g.searchText=term;g.openResult=openResult || question!=null;g.question=question;
            return g;
        }
        Matcher route=Pattern.compile("(?i)^(?:open|take me to|go to|navigate to) (?:the )?([a-z0-9 &'-]{2,60}) in (?:the )?([a-z0-9 ._-]{1,45}?)(?: app)?$").matcher(s);
        if(route.matches()){
            String page=route.group(1).trim(),app=route.group(2).trim();
            if(!RowQuery.safe(page) || !LiveRules.allowed("open "+app,0) ||
                (page+" "+app).matches("(?i).*\\b(then|or|tap|click|press|type|navigate|open|also|toggle|launch|switch|start|enable|disable)\\b.*") ||
                app.matches("(?i).*\\band\\b.*") || page.matches("[0-9 ]+"))return null;
            ScreenGoal g=new ScreenGoal(app,"","Navigate");
            g.objective="Open "+page;g.navigate=true;
            return g;
        }
        Matcher guide=Pattern.compile("(?i)^(?:help me|guide me(?: to)?|show me how to) (.{2,145}) (?:in|using) (?:the )?([a-z0-9 ._-]{1,45}?)"+"(?: app)?$").matcher(s);
        if(guide.matches() && LiveRules.allowed("open "+guide.group(2),0)){
            ScreenGoal g=new ScreenGoal(guide.group(2),"","Guide");
            g.objective=guide.group(1);
            return g;
        }
        ScreenGoal sequence=sequence(s);
        if(sequence!=null)return sequence;
        SwitchGoal setting=SwitchGoal.parse(s);
        if(setting!=null){
            ScreenGoal goal=new ScreenGoal("Settings","",setting.label);
            goal.setting=setting;
            return goal;
        }
        ScreenGoal browse=RowQuery.parse(s);
        if(browse!=null)return browse;
        Matcher watch=Pattern.compile("(?i)^(run|start|resume|pause) (?:a |the |my )?stop ?watch$").matcher(s);
        if(watch.matches()){
            boolean pause=watch.group(1).equalsIgnoreCase("pause");
            return new ScreenGoal("Clock",pause?"Paused":"Running","Stopwatch",pause?"Pause":"Start");
        }
        String[] parts=s.split("(?i)\\s*,?\\s+(?:and then|then|and)\\s+(?=(?:go to|tap|press|click|choose|select|open|show) )",-1);
        if(parts.length<2 || parts.length>4 || !parts[0].matches("(?i)(open|launch|start) .+"))return null;
        String app=parts[0].replaceFirst("(?i)^(open|launch|start) (?:the )?","").replaceFirst("(?i) app$","");
        if(!LiveRules.allowed("open "+app,0) || app.matches("(?i).*\\b(then|and|or)\\b.*"))return null;
        String[] steps=new String[parts.length-1];
        for(int i=1;i<parts.length;i++){
            String term=parts[i].replaceFirst("(?i)^(go to|show|open) ","tap ");
            String label=LiveRules.requestedLabel(term);
            if(label.isEmpty() || label.length()>60 || LiveRules.manual(label) || LiveRules.referent(label) ||
                label.matches("(?i).*\\b(then|and|or|type|send|delete|install|pay|buy|confirm|allow|grant|reset|remove|erase)\\b.*"))return null;
            if(label.matches("[0-9]+"))return null;
            steps[i-1]=label;
        }
        return new ScreenGoal(app,"",steps);
    }
    static String clean(String s){return s.trim().toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").trim();}
    boolean matches(int step,String label){
        String target=clean(labels[step]),v=clean(label);
        return !target.isEmpty() && (target.equals(v) || v.equals(target+" tab") || v.equals(target+" button") || v.equals(target+" settings"));
    }
}
