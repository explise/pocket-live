package com.pocketharness.live;

import java.util.regex.*;

final class MailDraft {
    final String to,subject,body,name;
    MailDraft(String address,String title,String message){
        this(address,title,message,"");
    }
    static MailDraft review(String name,String subject,String body){
        return new MailDraft("",subject==null?"":subject,body==null?"":body,name==null?"":name);
    }
    private MailDraft(String address,String title,String message,String recipient){
        to=address;subject=title;body=message;name=recipient;
    }
    private static final Pattern REQUEST=Pattern.compile(
        "(?is)^(?:please +)?(?:compose|draft|write) +(?:(?:an?|the) +)?(?:e-?mail|mail)(?: +to +(.+))?$");
    private static final Pattern DIRECT=Pattern.compile(
        "(?i)^(?:please +)?e-?mail +(?:to +)?(.+)$");
    private static final Pattern BODY=Pattern.compile(
        "(?i)(?:,? +)(?:and +)?(?:with +)?(?:the +)?(?:body|message|saying|that says|reading)\\b *:? *");
    private static final Pattern SUBJECT=Pattern.compile(
        "(?i)(?:,? +)(?:with +)?(?:the +)?(?:subject(?: line)?|titled)\\b *:? *");
    private static final String DOMAIN="[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?";
    static MailDraft parse(String raw){
        Matcher request=REQUEST.matcher(raw.trim());
        if(!request.matches()){
            request=DIRECT.matcher(raw.trim());
            if(!request.matches())return null;
        }
        String rest=request.group(1);
        if(rest==null)return new MailDraft("","","");
        if(rest.matches("(?s).*\\p{Cntrl}.*"))return null;
        String message="",title="";
        Matcher clause=Pattern.compile("(?i) +that +").matcher(rest);
        Matcher header=SUBJECT.matcher(rest);
        Matcher body=BODY.matcher(rest);
        // A plain "that" begins the message only before any explicit field.
        if(clause.find() && (!header.find() || header.start()>clause.start()) &&
            (!body.find() || body.start()>clause.start()))body=clause;
        body.reset();
        if(body.find()){
            message=rest.substring(body.end()).trim();
            rest=rest.substring(0,body.start()).trim();
            if(message.isEmpty())return null;
        }
        Matcher subject=SUBJECT.matcher(rest);
        if(subject.find()){
            title=rest.substring(subject.end()).trim();
            rest=rest.substring(0,subject.start()).trim();
            if(title.isEmpty())return null;
        }
        String address=address(rest);
        if(address!=null)return new MailDraft(address,title,message);
        if(message.isEmpty() && title.isEmpty())return null;
        if(!rest.matches("[A-Za-z][A-Za-z'’-]{0,29}(?: +[A-Za-z][A-Za-z'’-]{0,29}){0,2}") ||
           rest.matches("(?i).*\\b(?:and|or|to|then|at|dot|cancel|stop|me|my|the|a|an|from|with|no|not|all|everyone)\\b.*"))return null;
        return new MailDraft("",title,message,rest);
    }
    static String spokenRecipient(String text){
        String clean=text.trim().replaceFirst("[.!?]$","")
            .replaceFirst("(?i)^(?:(?:no|actually)[, ]+)?(?:change (?:it|the recipient) to|to|use|i meant) +","");
        return address(clean);
    }
    static boolean openReviewedDraft(String text){
        return text.trim().matches("(?i)^(?:please )?open (?:the )?draft[.!]?$");
    }
    private static final Pattern OPEN_IN=Pattern.compile(
        "(?i)^(?:please +)?open (?:the )?draft in +([a-z0-9][a-z0-9'’-]*(?: +[a-z0-9][a-z0-9'’-]*){0,4})[.!?]?$");
    static String openDraftApp(String words){
        Matcher match=OPEN_IN.matcher(words.trim());
        if(!match.matches())return null;
        String label=match.group(1).replaceAll(" +"," ");
        return label.matches("(?i).*\\b(?:and|or|then|send|now|cancel|delete|don't|not)\\b.*")?null:label;
    }
    static String address(String value){
        String address=value.trim().replaceAll("(?i) +at +","@").replaceAll("(?i) +dot +",".");
        if(address.length()>254 || address.indexOf('@')>64 ||
           !address.matches("(?i)[a-z0-9_+-]+(?:\\.[a-z0-9_+-]+)*@(?:"+DOMAIN+"\\.)+[a-z]{2,63}"))return null;
        return address;
    }
    MailDraft complete(String input,String title,String message){
        String address=address(input);
        if(address==null || title.matches("(?s).*\\p{Cntrl}.*"))return null;
        return new MailDraft(address,title,message);
    }
}
