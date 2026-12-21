package com.pocketharness.live;

import android.app.KeyguardManager;
import android.app.SearchManager;
import android.content.*;
import android.media.AudioManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.provider.*;
import android.view.KeyEvent;

final class PhoneActions {
    static Intent googleSearch(String query){
        return new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.google.com/search?q="+Uri.encode(query)));
    }
    private static String launch(Context c,Intent i,String label){
        if(label.startsWith("Opening "))return LaunchWatch.open(c,i,label.substring(8));
        c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        return label;
    }
    private static String mediaVolume(AudioManager audio,PhoneCommand p){
        int stream=AudioManager.STREAM_MUSIC,max=audio.getStreamMaxVolume(stream);
        if(max<=0)return "Media volume unavailable.";
        if(!p.kind.equals("level") && audio.isVolumeFixed())return "Media volume is fixed.";
        boolean mute=p.kind.equals("mute"), unmute=p.kind.equals("unmute");
        if(mute || unmute){
            // Android retains the last audible level for the active audio route.
            if(audio.isStreamMute(stream)!=mute)
                audio.adjustStreamVolume(stream,mute?AudioManager.ADJUST_MUTE:AudioManager.ADJUST_UNMUTE,AudioManager.FLAG_SHOW_UI);
            if(audio.isStreamMute(stream)!=mute)return "Couldn’t change media mute.";
        }else if(!p.kind.equals("level")){
            int current=audio.getStreamVolume(stream);
            int steps=p.value.isEmpty()?1:Math.round(Integer.parseInt(p.value)*max/100f);
            int target=p.kind.equals("volume")?steps:current+
                ((p.kind.equals("up") || p.kind.equals("increase"))?steps:-steps);
            target=Math.min(max,Math.max(0,target));
            if(current!=target)audio.setStreamVolume(stream,target,AudioManager.FLAG_SHOW_UI);
        }
        if(audio.isStreamMute(stream))return "Media muted";
        return "Media volume · "+Math.round(audio.getStreamVolume(stream)*100f/max)+"%";
    }
    static String run(Context c,PhoneCommand p){
        if(c.getSystemService(KeyguardManager.class).isKeyguardLocked())return "Unlock your phone first.";
        try {
            String action;
            switch(p.kind){
                case "error":return p.value;
                case "brightness":return BrightnessControl.start(c,Integer.parseInt(p.value));
                case "app":{
                    String pkg=Offline.resolve(c,p.value);
                    Intent app=pkg==null?null:c.getPackageManager().getLaunchIntentForPackage(pkg);
                    if(app==null)return "No compatible app found.";
                    return LaunchWatch.open(c,app,p.value);
                }
                case "clock":
                    if(p.clock.hour<0 && p.clock.seconds==0)return p.clock.message;
                    return launch(c,ClockIntent.build(p.clock),"Sent to Clock · "+p.clock.message);
                case "battery":
                    BatteryManager b=c.getSystemService(BatteryManager.class);
                    int level=b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
                    return level<0 || level>100?"Battery level unavailable":"Battery · "+level+"%"+(b.isCharging()?" · Charging":"");
                case "alarms":action=AlarmClock.ACTION_SHOW_ALARMS;break;
                case "dialer":return launch(c,new Intent(Intent.ACTION_DIAL),"Opening dial pad");
                case "calendar":case "calculator":case "browser":case "email":
                    String category=p.kind.equals("calendar")?Intent.CATEGORY_APP_CALENDAR:
                        p.kind.equals("calculator")?Intent.CATEGORY_APP_CALCULATOR:
                        p.kind.equals("browser")?Intent.CATEGORY_APP_BROWSER:Intent.CATEGORY_APP_EMAIL;
                    return launch(c,Intent.makeMainSelectorActivity(Intent.ACTION_MAIN,category),"Opening "+p.kind);
                case "camera":action=MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA;break;
                case "wifi":action=Settings.ACTION_WIFI_SETTINGS;break;
                case "bluetooth":action=Settings.ACTION_BLUETOOTH_SETTINGS;break;
                case "display":action=Settings.ACTION_DISPLAY_SETTINGS;break;
                case "settings":action=Settings.ACTION_SETTINGS;break;
                case "sound":action=Settings.ACTION_SOUND_SETTINGS;break;
                case "storage":action=Settings.ACTION_INTERNAL_STORAGE_SETTINGS;break;
                case "musicsearch":
                    return launch(c,new Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
                        .putExtra(SearchManager.QUERY,p.value),"Sent to media player · "+p.value);
                case "web":
                    try{
                        return launch(c,googleSearch(p.value),"Searching · "+p.value);
                    }catch(ActivityNotFoundException missing){
                        return launch(c,new Intent(Intent.ACTION_WEB_SEARCH)
                            .putExtra(SearchManager.QUERY,p.value),"Searching · "+p.value);
                    }
                case "directions":case "maps":case "youtube":
                    String q=Uri.encode(p.value);
                    String url=p.kind.equals("directions")?"https://www.google.com/maps/dir/?api=1&destination="+q:
                        p.kind.equals("maps")?"geo:0,0?q="+q:
                        "https://www.youtube.com/results?search_query="+q;
                    return launch(c,new Intent(Intent.ACTION_VIEW,Uri.parse(url)),"Searching · "+p.value);
                case "pause":case "play":case "next":case "previous":
                    int key=p.kind.equals("pause")?KeyEvent.KEYCODE_MEDIA_PAUSE:p.kind.equals("play")?KeyEvent.KEYCODE_MEDIA_PLAY:
                        p.kind.equals("next")?KeyEvent.KEYCODE_MEDIA_NEXT:KeyEvent.KEYCODE_MEDIA_PREVIOUS;
                    AudioManager audio=c.getSystemService(AudioManager.class);
                    if(!p.kind.equals("play")&&!audio.isMusicActive())return "No media is playing.";
                    audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,key));
                    audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key));
                    return "Sent to media player · "+p.kind;
                case "volume":case "up":case "down":case "increase":case "decrease":
                case "level":case "mute":case "unmute":
                    return mediaVolume(c.getSystemService(AudioManager.class),p);
                default:return "Try a different command.";
            }
            return launch(c,new Intent(action),"Opening "+(p.kind.equals("wifi")?"Wi-Fi":p.kind));
        }catch(ActivityNotFoundException e){
            if(p.kind.matches("wifi|sound|display|storage|bluetooth")){
                try{return launch(c,new Intent(Settings.ACTION_SETTINGS),"Choose "+p.kind+" in Settings.");}
                catch(ActivityNotFoundException | SecurityException ignored){}
            }
            return "No compatible app found.";
        }
        catch(SecurityException e){return "Android blocked this action.";}
    }
}
