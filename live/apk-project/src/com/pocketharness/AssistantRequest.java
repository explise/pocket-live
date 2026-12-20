package com.pocketharness.live;

import java.util.Locale;
import java.util.regex.*;

/** Standalone requests do not need an accessibility tree or a named app. */
final class AssistantRequest {
    final String kind,recipient,body,query;
    AssistantRequest(String kind,String recipient,String body,String query){
        this.kind=kind;this.recipient=recipient;this.body=body;this.query=query;
    }
    private static final String CHANNEL="what[’']?s ?app|telegram|sms|messages";
    private static final Pattern SEARCH=Pattern.compile(
        "(?i)^(?:search(?: (?:on )?(?:the )?(?:web|internet|google|browser|online))?|google|look up|find(?: me)?|browse the web)(?: for)? +(.+)$");
    private static final Pattern MESSAGE=Pattern.compile(
        "(?i)^(?:(?:write|compose|draft|prepare|send)(?: me)?(?: (?:a|an|the))?(?: (?:short|quick|professional|polite|friendly|birthday|thank you|formal|casual))* +(?:(?:"+CHANNEL+") )?(?:text message|message|text|sms)|send (?:a )?(?:whats ?app|telegram)|text|message|whats ?app|telegram|sms)\\b(.*)$");
    private static final Pattern CONTENT=Pattern.compile(
        "(?i)(?:^|,? +)(saying|that says|which says|that|telling (?:him|her|them)|asking (?:him|her|them)|about|explaining|to say)\\s*:?\\s+|\\s*:\\s*");
    private static final Pattern TRAILING_CHANNEL=Pattern.compile("(?i)\\s+(?:on|via|using|through) (?:the )?("+CHANNEL+")(?: app)?[.!?]?$");
    static String channel(String raw){
        String s=raw.toLowerCase(Locale.ROOT).replace(" ","").replace("'","").replace("’","");
        return s.contains("whatsapp")?"whatsapp":s.contains("telegram")?"telegram":"sms";
    }
    static boolean number(String text){
        return text.matches("\\+?[0-9() .-]+") && text.replaceAll("\\D","").matches("[0-9]{5,15}");
    }
    static AssistantRequest parse(String raw){
        if(raw==null || raw.length()>1000 || raw.matches("(?s).*\\p{C}.*"))return null;
        String text=raw.trim().replaceFirst("(?i)^(?:(?:please|can you|could you|would you|ask deep ?seek(?: to)?)\\b[, ]+)+","");
        if(text.isEmpty())return null;
        text=text.replaceFirst("(?i)^(?:open|launch|start) (?:the )?(?:google(?: search| chrome)?|chrome|browser)(?: app)?[, ]+(?:(?:and|then|and then) +)?(?:search|look up|find) +(?:for +)?","search the web for ");
        if(text.matches("(?i)^(?:search|find|look up) .*\\b(?:this (?:screen|page|list)|on screen|on the page|my (?:messages|mail|contacts|notes)|in this app)\\b.*"))return null;
        if(text.matches("(?i)^(?:search|find|look up) .*\\b(?:my|this|these|here|visible|unlabeled|unlabelled|inbox|whatsapp|telegram|gmail|outlook|calendar app|gallery app|drive app|demo mail|contacts app)\\b.*")
            && !text.matches("(?i)^search (?:the web|google|online|the internet) .+"))return null;
        Matcher search=SEARCH.matcher(text);
        if(search.matches()){
            if(text.matches("(?i).*(?:;|\\b(?:cancel|never mind|do not search|don't search)\\b).*") || text.matches("(?i).*\\b(?:then|and (?:open|share|send|tell|tap|write|click|draft|summarize))\\b.*"))return null;
            String q=search.group(1).trim();
            if(q.matches("(?i).+ (?:on|in) (?:the )?(?:current |this )?(?:page|screen|list|app)[.!?]?"))return null;
            if(text.matches("(?i)^search (?!the web |the internet |google |web |online |for |the browser |on google |on the web ).{1,45} for .+") ||
               text.matches("(?i)^search for .+ in (?:the )?(?:settings|gmail|mail|demo mail|contacts|messages|.+ app)[.!?]?$") ||
               text.matches("(?i).*(?:\\b(?:on|in) (?:google )?(?:maps|you ?tube)|near me|nearby|on this (?:screen|page)|on my screen)[.!?]?$") ||
               text.matches("(?i)^find (?:my |the )?.+ (?:in|on) (?:settings|gmail|contacts|messages|this app|.+ app)[.!?]?$"))return null;
            q=q.replaceFirst("(?i) +(?:(?:on|using) (?:the )?(?:web|internet|google)|online)[.!?]?$","").trim();
            if(q.isEmpty() || q.matches("(?i)(for|the web|google|online|the internet)") || q.length()>450)return null;
            return new AssistantRequest("web","","",q);
        }
        Matcher suffix=TRAILING_CHANNEL.matcher(text);
        String target=null;
        if(suffix.find()){target=channel(suffix.group(1));text=text.substring(0,suffix.start());}
        Matcher request=MESSAGE.matcher(text);
        if(!request.matches())return null;
        if(text.matches("(?i).*\\b(?:and then|then (?:send|tap|delete|call|open))\\b.*") && !text.matches("(?i).*and then send it to .+"))return null;
        String head=text.substring(0,request.start(1));
        String rest=request.group(1).trim().replaceFirst("(?i)^(?:and (?:then )?send (?:it )?)?to +","");
        Matcher body=CONTENT.matcher(rest);
        String who=rest,words="",instruction="";
        if(body.find()){
            who=rest.substring(0,body.start()).trim();
            String content=rest.substring(body.end()).trim();
            if(body.group(1)!=null && body.group(1).matches("(?i)asking .*|telling .*|about|explaining") ||
               head.matches("(?i).*(?:professional|polite|friendly|formal|casual|birthday).*"))
                instruction=head+" "+rest.substring(body.start()).trim();
            else words=content;
        }else if(rest.matches("(?i).*(?:\\b(?:apologizing|wishing|asking|telling|inviting|congratulating|thanking|requesting|reminding|for)\\b).*")){
            String[] parts=rest.split("(?i)\\b(?=apologizing|wishing|asking|telling|inviting|congratulating|thanking|requesting|reminding|for )",2);
            who=parts[0].trim();instruction=head+" "+parts[parts.length-1];
        }else if(head.matches("(?i)text|message|whats ?app|telegram|sms") && rest.contains(" ")){
            int space=rest.indexOf(' ');
            if(!number(rest) && !rest.matches("(?i)(?:my |[A-Z][a-z]+ )[A-Za-z]+")){
                who=rest.substring(0,space);words=rest.substring(space+1).trim();
            }
        }
        Matcher via=TRAILING_CHANNEL.matcher(who);
        if(via.find()){target=channel(via.group(1));who=who.substring(0,via.start()).trim();}
        who=who.replaceFirst("[,.!?]$","").trim();
        if(who.matches("(?i)(?:someone|somebody|a friend|him|her|them)"))who="";
        if(!who.isEmpty() && !number(who) && (!who.matches("[\\p{L}][\\p{L} .’'-]{0,54}") ||
           LiveRules.cancelled(who) || who.matches("(?i).*\\b(?:then|and|or|send|delete|tap|open|click)\\b.*")))return null;
        if(words.isEmpty() && instruction.isEmpty() && head.matches("(?i).*\\b(?:birthday|thank you)\\b.*"))instruction=head;
        return new AssistantRequest(target==null?channel(head):target,who,words,instruction);
    }
}
