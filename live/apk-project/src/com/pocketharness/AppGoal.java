package com.pocketharness.live;

import java.util.*;
import java.util.regex.*;

/** Goal and bounded action menu shared by the Android runner and deterministic replays. */
final class AppGoal {
    static final String YOUTUBE="com.google.android.youtube";
    private static final Pattern DRAFT_DESTINATION=Pattern.compile(
        "(?i)^(.+?)\\s*(?:,\\s*|\\s+)(?:and\\s+)?(?:then\\s+)?(?:draft|write|compose)\\s+(?:an?\\s+)?(?:e-?mail|mail)\\s+"
        +"(?:about|regarding|on)\\s+(?:it|(?:(?:the|that|this|its|my)\\s+)?"
        +"(?:(?:confirmed|public|visible|found|selected)\\s+)*(?:result|finding|title|answer|selection))[.!]?$");
    final String request, app, topic;
    final boolean media;
    final ImageRequest image;
    enum Destination {
        NONE("",""),
        MAIL("Prepare draft","Preview an email with this title. Nothing will be sent."),
        BOARD("Create board","Start a new whiteboard with this title as a note."),
        LIST("Create checklist","Start a new checklist with this title as its first item.");
        final String action,effect;
        Destination(String action,String effect){this.action=action;this.effect=effect;}
        boolean explains(String words){
            return this!=NONE && words!=null && words.matches(
                "help|repeat|say (?:it|that) again|what happens(?: next)?|what will happen|what are my options|where will it go");
        }
        boolean accepts(String words){
            if(this==MAIL)return words.matches("^(?:please )?prepare (?:the )?draft$");
            return this!=NONE && words.replaceFirst("^please ","").replaceFirst("^create (?:a |the )?(?:new )?","create ")
                .equalsIgnoreCase(action);
        }
    }
    // The user chooses the destination. The provider sees only the browse clause.
    private static final String RESULT="(?:it|that|this|(?:(?:the|that|this) )?(?:result|title|selection))";
    private static final String NEW_BOARD="(?:a )?new (whiteboard|board|checklist)";
    private static final Pattern LOCAL_DESTINATION=Pattern.compile(
        "(?i)^(.+?),? (?:and then |and |then )?(?:"
        +"(?:put|save|add|copy|write) "+RESULT+" (?:on|in|to|into|onto) "+NEW_BOARD
        +"|(?:create|make) "+NEW_BOARD+" (?:with|from|using) "+RESULT
        +"|use "+RESULT+" to (?:create|make) "+NEW_BOARD+")$");
    private static final Pattern LOCAL_INTENT=Pattern.compile(
        "(?i).*\\b(?:and|then) (?:create|make|put|save|write|add|copy|use) .+?\\b(?:whiteboard|board|checklist)\\b.*");
    final Destination destination;
    final boolean draftResult;
    final Clarifications clarifications=new Clarifications();
    final List<String> history=new ArrayList<>();
    final Set<String> tried=new HashSet<>();
    boolean searched, selected;
    int scrolls;
    private AppGoal(String request,String app,String topic,boolean media){
        this(request,app,topic,media,null,Destination.NONE);
    }
    private AppGoal(String request,String app,String topic,boolean media,ImageRequest image){
        this(request,app,topic,media,image,Destination.NONE);
    }
    private AppGoal(String request,String app,String topic,boolean media,ImageRequest image,Destination destination){
        this.image=image;
        this.destination=destination;
        this.draftResult=destination!=Destination.NONE;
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
        ImageRequest image=ImageRequest.parse(s);
        if(image!=null)return new AppGoal(s,"this screen","",false,image);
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

    /** A narrow browsing-plus-draft goal: the browsing clause is parsed without the draft destination. */
    private static AppGoal compoundGoal(String raw){
        if(raw==null || raw.length()>400 || LiveRules.cancelled(raw) || raw.matches("(?s).*\\p{C}.*")
                || raw.matches("(?s).*[;\\r\\n].*"))return null;
        String s=raw.trim().replaceAll(" +"," ").replaceFirst("[.!?]+$","")
            .replaceFirst("(?i)^(?:(?:please|can you|could you|would you|ask deep ?seek(?: to)?) +)+","");
        Matcher destination=DRAFT_DESTINATION.matcher(s);
        Destination kind=Destination.MAIL;
        if(!destination.matches()){
            destination=LOCAL_DESTINATION.matcher(s);
            if(!destination.matches())return null;
            if(s.matches("(?i).*\\b(?:not|never|don['’]t|without|instead of|or)\\b.*"))return null;
            String type=destination.group(2);
            if(type==null)type=destination.group(3);
            if(type==null)type=destination.group(4);
            kind=type.equalsIgnoreCase("checklist")?Destination.LIST:Destination.BOARD;
        }
        String browse=destination.group(1).trim();
        if(LOCAL_DESTINATION.matcher(browse).matches() || LOCAL_INTENT.matcher(browse).matches())return null;
        if(browse.length()<2 || s.matches("(?is).*@.*|.*https?://.*|.*www\\..*|.*\\p{Cf}.*"))return null;
        if(browse.matches("(?i).*\\b(?:draft|email|e-mail|compose|send|reply|forward|post|publish|share|submit|delete|remove|"
                +"erase|discard|buy|purchase|pay|order|book|reserve|transfer|donate|subscribe|unsubscribe|install|uninstall|"
                +"download|upload|grant|allow|approve|authorize|password|passcode|otp|pin|token|secret|cvv|verification|"
                +"security code|api key|bank|account number|credit card|sign in|log in|login|call|dial)\\b.*"))return null;
        AppGoal base=routeSingle(browse,true);
        if(base==null || base.media || base.image!=null || base.topic==null || base.topic.trim().isEmpty())return null;
        if(base.app==null || base.app.trim().isEmpty() || base.app.equalsIgnoreCase("this screen")
                || base.app.matches("(?i).*\\b(?:and|then|or|draft|email|e-mail|send|delete|open|find|search|tap|click|compose)\\b.*")
                || base.app.matches(".*[,;].*"))return null;
        String topic=base.topic.trim();
        if(topic.matches("(?i).*\\b(?:and|then)\\s+(?:open|launch|start|tap|click|press|search|find|locate|look|show|browse|"
                +"play|watch|type|scroll|delete|send|share|post|save|edit|create|call|message|buy|pay|book|transfer|allow|"
                +"grant|confirm|approve|authorize|enable|disable|toggle|install|uninstall|download|upload|reset|remove|clear)\\b.*"))return null;
        if(topic.matches("(?i).*\\b(?:send|reply|forward|post|publish|share|submit|delete|remove|erase|discard|buy|purchase|"
                +"pay|order|book|reserve|transfer|donate|subscribe|unsubscribe|install|uninstall|download|upload|grant|allow|"
                +"accept|confirm|approve|authorize|password|passcode|otp|pin|token|secret|sign in|log in|login|call|dial)\\b.*"))return null;
        return new AppGoal(base.request,base.app,topic,false,null,kind);
    }

    // General route is enabled only when the provider may observe the target app.
    // Local shortcuts keep their existing dispatch and work without sharing.
    static AppGoal foreground(String raw,boolean allowModel){
        if(!allowModel)return null;
        String target=PlannerRoute.target(raw);
        return target.isEmpty()?null:new AppGoal(raw,"this app",target,false);
    }

    static AppGoal route(String raw,boolean allowModel){
        if(allowModel && raw!=null && raw.length()<=400){
            String normalized=raw.trim().replaceAll(" +"," ").replaceFirst("[.!?]+$","")
                .replaceFirst("(?i)^(?:(?:please|can you|could you|would you|ask deep ?seek(?: to)?) +)+","");
            if(LOCAL_DESTINATION.matcher(normalized).matches())return compoundGoal(raw);
            if(LOCAL_INTENT.matcher(normalized).matches())return null;
            if(normalized.matches("(?i).*\\b(?:draft|write|compose)\\s+(?:an?\\s+)?(?:e-?mail|mail)\\b.*"))
                return compoundGoal(raw);
        }
        return routeSingle(raw,allowModel);
    }

    private static AppGoal routeSingle(String raw,boolean allowModel){
        AppGoal simple=parse(raw);
        if(simple!=null || !allowModel || raw==null || raw.length()>400 || LiveRules.cancelled(raw)
                || raw.matches("(?s).*\\p{C}.*"))return simple;
        String s=raw.trim().replaceAll(" +"," ").replaceFirst("[.!?]+$","")
            .replaceFirst("(?i)^(?:(?:please|can you|could you|would you|ask deep ?seek(?: to)?) +)+","");
        String name="([\\p{L}0-9 ._-]{1,45}?)";
        Matcher launch=Pattern.compile("(?i)^(?:open|launch|go to|start|use) (?:the )?"+name+"(?: app)?(?:, | (?:and then|and|then|to) )(.{2,})$").matcher(s);
        Matcher inside=Pattern.compile("(?i)^(?:in|using|on) (?:the )?"+name+"(?: app)?[, ]+((?:look|find|show|browse|navigate|go|search|locate|open|check|choose|pick|play) .+)$").matcher(s);
        Matcher suffix=Pattern.compile("(?i)^((?:find|show|browse|navigate|locate|search|look up|check) .+) (?:in|on|using) (?:the )?"+name+"(?: app)?$").matcher(s);
        String app,objective;
        if(launch.matches()){app=launch.group(1);objective=launch.group(2);}
        else if(inside.matches()){app=inside.group(1);objective=inside.group(2);}
        else if(suffix.matches()){app=suffix.group(2);objective=suffix.group(1);}
        else return null;
        if(s.matches("(?i)^search for .+ in .+") && !app.matches("(?i).+ app|settings|gmail|mail|contacts|messages|whatsapp|telegram|youtube|you tube"))return null;
        if(app.matches("(?i)(?:google|google chrome|web|internet|the web|chrome|browser|maps|google maps|this screen|this page|this app|screen|my phone|the page)") ||
                objective.matches("(?i).*\\b(?:send|post|publish|purchase|pay|delete|grant|install|uninstall|password|transfer|message|draft|email|alarm|timer)\\b.*"))return null;
        if(app.matches("(?i)you ?tube|yt") && objective.matches("(?i).*\\b(?:play|watch)\\b.*"))
            return new AppGoal(s,"YouTube",objective,true);
        return new AppGoal(s,app,objective,false);
    }

    private String lookupTarget(){
        if(media || draftResult || image!=null || !clarifications.context().isEmpty())return "";
        // Foreground topics have already lost their verb. Never infer a lookup
        // from the label of a control the user explicitly asked to tap.
        String objective="this app".equals(app)?request.trim():topic;
        if(!objective.matches("(?i)(?:please )?(?:find|locate|look for|look up|search for) .+"))return "";
        return PlannerRoute.target(objective.replaceFirst("(?i)^(please )?look up ","$1look for "));
    }

    boolean exactLookup(String label){
        String target=lookupTarget();
        return !target.isEmpty() && target.equalsIgnoreCase(label) && !AgentStep.risky(label);
    }

    // A unique, noninteractive text result can satisfy a lookup without any tap.
    // The runner still rechecks the frame and validates finish against the fresh menu.
    AgentStep visibleLookup(ScreenBinding screen){
        if(screen==null || screen.hasEditor)return null;
        String target=lookupTarget();
        if(target.isEmpty())return null;
        for(ScreenBinding.Anchor a:screen.anchors){
            if(!a.itemLabel.equalsIgnoreCase(target))continue;
            if(!"text".equals(a.itemRole) || screen.uniqueDraftSource(a.itemLabel)!=a
                    || a.targetRole.matches("(?i).*(EditText|AutoComplete|Button|Switch|Toggle|CheckBox|SeekBar).*")
                    || !AgentStep.evidence(this,screen,a))return null;
            return new AgentStep("finish",a.id,"");
        }
        return null;
    }

    boolean matchesEvidence(String label){
        String title=label.toLowerCase(Locale.ROOT);
        for(String word:(topic+clarifications.terms()).toLowerCase(Locale.ROOT).split("[^\\p{L}\\d]+")){
            if(word.length()>2 && !word.matches("the|for|and|then|open|navigate|show|find|check|page|screen|search|look|see|from|section|with|this|that")
                    && Pattern.compile("(?iu)\\b"+Pattern.quote(word)+"\\b").matcher(title).find())return true;
        }
        return title.equalsIgnoreCase(topic);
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
