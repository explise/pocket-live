package com.pocketharness.live;

import java.util.*;
import java.util.regex.*;

/** Parse a single unsaved contact. Unsupported fields invalidate the request. */
final class ContactDraft {
    final String name,phone,label,email;
    private ContactDraft(String name,String phone,String label,String email){
        this.name=name;this.phone=phone;this.label=label;this.email=email;
    }
    private static final Pattern START=Pattern.compile(
        "(?i)^(?:please +)?(?:(?:open|go to|show|prepare|draft|make|add|create|start) +(?:(?:the|a) +)?(?:new +)?contact(?: +(?:screen|form|card|draft))?|new contact)\\b(.*)$");
    private static final Pattern FIELD=Pattern.compile(
        "(?i)^(first name|given name|last name|family name|name|phone label|phone type|phone number|phone|number|home|work|mobile|email) *: *(.+)$");
    private static final Pattern SIMPLE=Pattern.compile(
        "(?i)^(.+?) +(?:(?:at|with|on) +)?(?:(home|work|mobile) +)?(?:(?:phone|number|phone number) +)?([+0-9(][0-9() .-]*[0-9])(?: +(home|work|mobile))?$");
    static boolean structuredRequest(String text){
        return START.matcher(text.trim().replaceAll("[\\p{Zs}\\s]+"," ")).matches() &&
            text.matches("(?is).*(?:[:：@]|[0-9]).*");
    }
    static ContactDraft parse(String text){
        if(text.length()>1000 || text.matches("(?s).*\\p{Cntrl}.*"))return null;
        text=text.replaceAll("\\p{Zs}+"," ").replace('：',':').replace('，',',').replace('；',';');
        Matcher start=START.matcher(text.trim());
        if(!start.matches())return null;
        String rest=start.group(1).trim().replaceFirst("(?i)[., ]*(?:do not|don['’]t|without) +(?:hit |press |tap )?(?:save|saving)(?: it)?[.!]?$","")
            .replaceFirst("[.]$","").replaceFirst("(?i)^(?:and +)?(?:(?:enter|fill in|use) +)?(?:(?:the +)?(?:following +)?(?:details|information|fields))? *: *","")
            .replaceFirst("(?i)^(?:for|called|named) +","").trim();
        if(rest.isEmpty())return null;
        Map<String,String> fields=new HashMap<>();
        if(rest.contains(":")){
            for(String piece:rest.split(" *[,;] *",-1)){
                Matcher m=FIELD.matcher(piece.trim());
                if(!m.matches())return null;
                String key=m.group(1).toLowerCase(Locale.ROOT),value=m.group(2).trim();
                if(key.matches("phone label|phone type"))key="label";
                if(key.matches("phone number|number"))key="phone";
                if(key.equals("given name"))key="first name";
                if(key.equals("family name"))key="last name";
                if(key.matches("home|work|mobile")){
                    if(fields.put("label",key)!=null)return null;
                    key="phone";
                }
                if(fields.put(key,value)!=null)return null;
            }
        }else{
            Matcher m=SIMPLE.matcher(rest.replaceAll(", +"," "));
            if(!m.matches() || m.group(2)!=null && m.group(4)!=null)return null;
            fields.put("name",m.group(1));fields.put("phone",m.group(3));
            if(m.group(2)!=null || m.group(4)!=null)fields.put("label",m.group(2)!=null?m.group(2):m.group(4));
        }
        if(fields.containsKey("name") && (fields.containsKey("first name") || fields.containsKey("last name")))return null;
        String name=fields.getOrDefault("name",fields.getOrDefault("first name","")+" "+fields.getOrDefault("last name","")).trim();
        if(!name.matches("[\\p{L}][\\p{L}'’-]*(?: +[\\p{L}][\\p{L}'’-]*){0,4}") ||
           name.matches("(?i).*\\b(then|and|or|ignore|cancel|send|delete|save|call|not|with|at|number|phone)\\b.*"))return null;
        String phone=fields.getOrDefault("phone",""),label=fields.getOrDefault("label","mobile").toLowerCase(Locale.ROOT);
        phone=phone.replace('‑','-').replace('–','-').replace('‐','-');
        String email=fields.containsKey("email")?MailDraft.address(fields.get("email")):"";
        if(email==null || !label.matches("home|work|mobile"))return null;
        if(phone.isEmpty()){
            if(email.isEmpty() || fields.containsKey("label"))return null;
        }else if(!phone.matches("\\+?[0-9() .-]+") || !phone.replaceAll("[^0-9]","").matches("[0-9]{5,15}"))return null;
        return new ContactDraft(name,phone,label,email);
    }
}
