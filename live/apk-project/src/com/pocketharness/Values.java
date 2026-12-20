package com.pocketharness.live;
import java.util.*;
import java.util.regex.*;

final class Values {
    private static final Map<String,String> numbers=new HashMap<>();
    private static final Pattern word=Pattern.compile("\\b[a-z]+\\b");
    static {
        String[] small="zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen".split(" ");
        String[] tens="twenty thirty forty fifty sixty seventy eighty ninety".split(" ");
        for(int i=0;i<small.length;i++)numbers.put(small[i],""+i);
        for(int i=0;i<tens.length;i++)numbers.put(tens[i],""+(i+2)*10);
        numbers.put("oh","0");
        numbers.put("fourty","40");
    }
    static String digits(String value) {
        String s=value.toLowerCase(Locale.ROOT).replace('’','\'').replace('-',' ').trim();
        StringBuffer out=new StringBuffer();
        Matcher m=word.matcher(s);
        while(m.find())m.appendReplacement(out,numbers.getOrDefault(m.group(),m.group()));
        return m.appendTail(out).toString().replaceAll("\\b([2-9])0 ([1-9])\\b","$1$2");
    }
    static String clock(String raw) {
        String s=digits(raw).replace("a.m","am").replace("p.m","pm").replace("o'clock","")
            .replaceAll("(\\d) 0 (\\d)","$1:0$2");
        if(s.contains("noon")&&!s.contains("afternoon"))return "12:00";
        if(s.contains("midnight"))return "00:00";
        Matcher m=Pattern.compile("(?<!\\d)(?:(?:a )?(quarter|half|\\d{1,2}) (past|after|to|before) )?(\\d{1,2})(?:[:. ](\\d\\d))?(?!\\d)").matcher(s);
        if(!m.find()){
            m=Pattern.compile("()()([01]?\\d|2[0-3])([0-5]\\d)\\b").matcher(s);
            if(!m.find())return null;
        }
        String delta=m.group(1);
        int h=Integer.parseInt(m.group(3)), mins=m.group(4)==null?0:Integer.parseInt(m.group(4));
        if(h>23||mins>59)return null;
        if(delta!=null&&!delta.isEmpty()){
            mins=delta.equals("quarter")?15:delta.equals("half")?30:Integer.parseInt(delta);
            if(mins>59)return null;
            if(m.group(2).matches("to|before"))mins=-mins;
        }
        if(h<=12){
            if(s.matches(".*(?:pm\\b|evening|night|afternoon|dinner).*"))h=h%12+12;
            else if(s.matches(".*(?:am\\b|morning).*"))h%=12;
        }
        int minutes=(h*60+mins+1440)%1440;
        return String.format(Locale.ROOT,"%02d:%02d",minutes/60,minutes%60);
    }
    static Integer duration(String raw,int unit) {
        String s=digits(raw).replace("half an hour","30 minutes").replace("half hour","30 minutes")
            .replace("quarter of an hour","15 minutes").replace("half a minute","30 seconds")
            .replaceAll("\\ban? (?=hour|minute|second)","1 ")
            .replaceAll("(\\d+) and a half ","$1.5 ")
            .replaceAll("(\\d+) hours? and a half","$1 hours 30 minutes")
            .replaceAll("(\\d+) minutes? and a half","$1 minutes 30 seconds")
            .replaceAll("(minutes?|mins?) (\\d+)$","$1 $2 seconds");
        Matcher m=Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(hour|hr|h|minute|min|m|second|sec|s)s?\\b").matcher(s);
        double seconds=0;
        boolean found=false;
        while(m.find()){
            found=true;
            char kind=m.group(2).charAt(0);
            seconds+=Double.parseDouble(m.group(1))*(kind=='h'?3600:kind=='m'?60:1);
        }
        if(!found){
            m=Pattern.compile("\\b(\\d+)\\b").matcher(s);
            if(!m.find())return null;
            seconds=Double.parseDouble(m.group(1))*60;
        }
        return seconds/unit>Integer.MAX_VALUE?null:(int)Math.rint(seconds/unit);
    }
    static Object convert(String key,String text) {
        switch(key){
            case "time":return clock(text);
            case "date":return text.toLowerCase(Locale.ROOT);
            case "duration_seconds":return duration(text,1);
            case "delay_minutes":case "duration_minutes":return duration(text,60);
            case "level":
                String s=digits(text);
                if(s.matches(".*(full|max|all the way up|highest|hundred).*"))return 100;
                if(s.contains("half"))return 50;
                if(s.matches(".*(lowest|all the way down|minim).*"))return 0;
                Matcher m=Pattern.compile("\\d+").matcher(s);
                return m.find()&&m.group().length()<=3?Integer.valueOf(m.group()):null;
            default:return text;
        }
    }
}
