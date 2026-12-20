package com.pocketharness.live;

import java.util.*;
import java.util.regex.*;

/** Goal and bounded action menu shared by the Android runner and deterministic replays. */
final class AppGoal {
    static final String YOUTUBE="com.google.android.youtube";
    final String request, app, topic;
    final boolean media;
    final List<String> history=new ArrayList<>();
    final Set<String> tried=new HashSet<>();
    boolean searched, selected;
    int scrolls;
    private AppGoal(String request,String app,String topic,boolean media){
        this.request=request;this.app=app;this.topic=topic;this.media=media;
    }
    private static final String YT="(?:the )?(?:you ?tube|yt)(?: app)?";
    private static final String VERB="(?:play|put on|watch|start playing|pick|choose|find and play)";
    static AppGoal parse(String raw){
        if(raw==null || raw.length()>300 || raw.matches("(?s).*[\\p{C};].*"))return null;
        String s=raw.trim().replaceAll(" +"," ").replaceFirst("[.!?]+$","")
            .replaceFirst("(?i)^(?:(?:please|can you|could you|would you|ask deep ?seek(?: to)?) +)+","");
        if(PhoneCommand.playback(s)!=null)return null;
        if(LiveRules.cancelled(s) || s.matches("(?i).*\\b(?:pay|buy|delete|subscribe|send|download|install|post|share|password|otp|sign in|log in|allow|grant|approve)\\b.*"))return null;
        Matcher prefix=Pattern.compile("(?i)^(?:(?:open|launch|go to|start|in|on) )?"+YT+"[, ]+(?:(?:and then|and|then|to) )?"+VERB+" (.+)$").matcher(s);
        Matcher suffix=Pattern.compile("(?i)^"+VERB+" (.+?) (?:on|in|using) "+YT+"$").matcher(s);
        String topic=prefix.matches()?prefix.group(1):suffix.matches()?suffix.group(1):null;
        if(topic!=null){
            topic=topic.replaceFirst("(?i)^(?:me |us )","").replaceFirst("(?i)^(?:a |some |any )?(?:video|videos) (?:about|on|of) ","").trim();
            if(topic.matches("(?i)(?:this|the|current|my) video|it|playback|the play button"))return null;
            if(topic.matches("(?i)(?:something|anything|whatever|any video|a video|any song|a song|a random video|something random|any random video)"))topic="";
            if(topic.length()>105 || topic.matches("(?i).*\\b(?:then|and (open|tap|click|press|go|type))\\b.*"))return null;
            return new AppGoal(s,"YouTube",topic,true);
        }
        Matcher route=Pattern.compile("(?i)^(?:open|launch|go to) (?:the )?([\\p{L}0-9 ._-]{1,40}?)(?: app)?[, ]+(?:and then|and|then) (?:go to|navigate to|take me to|show me|open|browse to) (?:the )?(.{2,65})$").matcher(s);
        if(!route.matches())return null;
        String target=route.group(2).replaceFirst("(?i) (?:tab|page|section|screen)$","");
        if(!navigation(target))return null;
        return new AppGoal(s,route.group(1),target,false);
    }

    static boolean navigation(String label){
        return label.matches("(?i)home|library|history|settings|profile|explore|more options|menu|downloads|subscriptions|you|playlists|favorites|favourites|recent|recents|trending|search|inbox|discover|watch later|saved|collections|bookmarks|albums|videos|music|podcasts|shorts|account|your videos|your library|notifications|navigation drawer|open navigation drawer");
    }

    static boolean video(ScreenBinding.Anchor a){
        String text=a.targetLabel;
        return a.clickable && !a.itemRole.equals("switch") && a.targetLabel.length()>=5
            && !text.matches("(?is).*\\b(?:ad|ads|advertisement|sponsored|promoted|subscribe|join|buy|rent|trial|premium|pay|order|shop|install|open link|visit site|delete|share|save|download|more actions|options|menu|playlist|channel settings|send|allow|sign in|confirm|dismiss)\\b.*")
            && text.matches("(?is).*\\b(?:\\d[\\d,.]*\\s*[kmb]? views?|\\d+ (?:seconds?|minutes?|hours?)|\\d{1,2}:\\d\\d|video thumbnail|play video|play short)\\b.*");
    }
    private boolean related(String label){
        if(topic.isEmpty())return true;
        String text=label.toLowerCase(Locale.ROOT);
        for(String word:topic.toLowerCase(Locale.ROOT).split("[^\\p{L}\\d]+"))
            if(word.length()>1 && !word.matches("the|for|with|video|videos|something|some|about|play|and|any") && text.contains(word))return true;
        return false;
    }

    Map<String,String> choices(ScreenBinding screen){
        Map<String,String> actions=new LinkedHashMap<>();
        if(media && !searched && !topic.isEmpty())actions.put("search","Search YouTube for "+topic);
        for(ScreenBinding.Anchor a:screen.anchors){
            if(!a.clickable || a.itemRole.equals("switch") || tried.contains(a.targetLabel))continue;
            if(media && video(a) && related(a.targetLabel))
                actions.put(a.id,"Play video");
            else if(!media && navigation(a.targetLabel) && a.itemLabel.equalsIgnoreCase(a.targetLabel))
                actions.put(a.id,"Open section");
        }
        if(media && !searched && topic.isEmpty())actions.put("search","Search for popular videos");
        if(!actions.containsKey("search") && scrolls<2 && !tried.contains("scroll:"+screen.digest))actions.put("scroll","Scroll down");
        return actions;
    }
    String local(Map<String,String> choices,ScreenBinding screen){
        if(media)for(String id:choices.keySet()){
            ScreenBinding.Anchor a=screen.anchor(id);
            if(a!=null && !a.targetLabel.matches("(?is).*\\b(shorts?|play short)\\b.*"))return id;
        }
        for(String id:choices.keySet()){
            ScreenBinding.Anchor a=screen.anchor(id);
            if(a!=null && (media || a.targetLabel.equalsIgnoreCase(topic)))return id;
        }
        if(choices.containsKey("search"))return "search";
        return choices.containsKey("scroll")?"scroll":"stop";
    }
    static String decision(String reply,Map<String,String> allowed) throws VisualJson.Error {
        Object parsed=VisualJson.parse(reply,256,3);
        if(!(parsed instanceof Map))return null;
        Map<?,?> data=(Map<?,?>)parsed;
        Object choice=data.get("action");
        return data.size()==1 && choice instanceof String && ("stop".equals(choice)||allowed.containsKey(choice))?(String)choice:null;
    }
    void record(String id,ScreenBinding screen,boolean dispatched){
        String step;
        if(id.equals("search")){searched=true;step="search";}
        else if(id.equals("scroll")){scrolls++;tried.add("scroll:"+screen.digest);step="scroll";}
        else{
            ScreenBinding.Anchor a=screen.anchor(id);
            tried.add(a.targetLabel);
            selected=media && dispatched;
            step="open "+a.itemLabel;
        }
        history.add(step+(dispatched?" requested":" unavailable"));
    }
}
