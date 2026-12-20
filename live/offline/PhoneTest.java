package com.pocketharness.live;
import java.util.*;
public class PhoneTest {
    static PhoneCommand parse(String s){return PhoneCommand.parse(s,new GregorianCalendar(2026,0,1,16,0));}
    public static void main(String[] args){
        assert parse("Turn brightness to the max value.").value.equals("100");
        assert parse("Turn brightness to the min value.").value.equals("0");
        assert parse("Set my screen brightness to thirty-five percent").value.equals("35");
        assert parse("brightness 72%").value.equals("72");
        assert parse("Set brightness to 101 percent").kind.equals("error");
        assert parse("Launch the Maps app.").value.equals("Maps");
        assert parse("Open the settings app. Clear any pop-ups that may appear by granting all permissions that are required.").kind.equals("settings");
        for(String bad:new String[]{"Don't turn brightness to max","Set brightness to 100 then open maps","open the phone app. Call Joe","open settings app. Grant permissions and send messages"})
            assert parse(bad)==null:bad;
        String[] probes={
            "settings:Launch the System Settings app","brightness:minimum display brightness","app:Open the clock app",
            "battery:What's my battery level?","battery:How much battery is left?",
            "calendar:Open Calendar","calculator:open calculator","browser:open browser","dialer:open dial pad","email:Open my inbox","error:Search YouTube for","camera:Open Camera","settings:open settings","wifi:Open Wi-Fi settings",
            "wifi:open wi fi","bluetooth:blue tooth settings","sound:open sound settings",
            "storage:Open storage","display:Display settings","alarms:Show my alarms",
            "clock:Wake me up at seven thirty AM","clock:Start a 10 minute timer",
            "directions:Directions to Pune Station","maps:Find a cafe near me","maps:Search Maps for coffee",
            "youtube:Search YouTube for music","youtube:Play jazz on YouTube","web:Search for the weather",
            "youtubeplay:press play in YouTube","youtubepause:pause YouTube","play:play",
            "youtubeplay:Open YouTube and press the play button","youtubeplay:play the video on You Tube",
            "youtubeplay:Ask DeepSeek to press play in YouTube","youtubeplay:In YouTube, hit play",
            "youtubepause:Can you pause the video in YouTube?","play:press play","pause:tap pause",
            "pause:Pause music","play:resume music","previous:previous track","next:skip song",
            "mute:mute the speakers","mute:turn off sound","mute:set media volume to mute",
            "up:turn the volume up a little","down:lower the speaker volume","error:mute for fifteen minutes",
            "up:increase the volume of the music","down:lower the music volume slightly",
            "mute:mute","mute:Mute my music","unmute:un mute the media volume",
            "level:What's my media volume?","up:raise the volume","down:turn the music down",
            "down:make it softer","increase:Increase the volume by twenty-five percent","decrease:Reduce the sound by 15%",
            "volume:Turn up the volume to 70 percent","volume:Volume down to thirty",
            "up:Turn up the volume","down:quieter","volume:Set volume to 40 percent","volume:volume ninety five",
            "error:volume 101%","error:set volume to negative five"
        };
        for(String probe:probes){
            String[] pair=probe.split(":",2);
            PhoneCommand p=parse(pair[1]);assert p!=null && p.kind.equals(pair[0]):probe;
        }
        assert parse("Set volume to 40 percent").value.equals("40");
        assert parse("Volume down to thirty").value.equals("30");
        assert parse("Raise the volume by twenty-five percent").value.equals("25");
        for(String s:new String[]{"mute calls","mute for a minute","mute all notifications","mute then play music","mute my mic","turn down the alarm volume","don't unmute","unmute if I ask","mute and open settings","raise volume by 500 percent","volume up by -10%","set volume to -5%","type mute","set volume to ten or twenty"}){
            PhoneCommand p=parse(s);assert p==null || p.kind.equals("error"):s;
        }
        assert parse("volume ninety five").value.equals("95");
        assert parse("Search YouTube for Jazz & Rock").value.equals("Jazz & Rock");
        assert parse("Play jazz on YouTube").value.equals("jazz");
        for(String bad:new String[]{"don't press play in YouTube","pause YouTube and delete it",
            "how do I press play in YouTube","play jazz on YouTube","press play in YouTube Music",
            "play in YouTube then send it","search YouTube for play","what is a play button"})
            assert PhoneCommand.playback(bad)==null:bad;
        assert parse("Find Pizza on maps").value.equals("Pizza");
        assert parse("directions to Central Park").value.equals("Central Park");
        for(String bad:new String[]{"don't play music","cancel timer","do not open wifi","Open Camera then tap video",
            "Open Settings then tap Wi-Fi","Tap Bluetooth","type pause music","volume down and open camera",
            "search for coffee then call mum","what happens if I open settings","open Messenger","never search for cats"})
            assert parse(bad)==null:bad;
        String reduced="please reduced speakerphone";
        assert AudioEvidence.resolve(reduced,"please reduce speaker volume",.92).equals("please reduce speaker volume");
        assert AudioEvidence.resolve(reduced,"please raise speaker volume",1).equals(reduced);
        assert AudioEvidence.resolve(reduced,"please reduce speaker volume",.5).equals(reduced);
        assert AudioEvidence.resolve("volume down","volume up",.91).isEmpty();
        assert AudioEvidence.resolve("turn off sound","turn up sound",.65).equals("turn off sound");
        for(String raw:new String[]{"do not mute sound","type turn volume up","mute sound for five minutes","send music up","I like music up","speaker volume up by 50 percent","mute my microphone","increase the volume then call Sam","open volume settings","read volume down","silence alarm"}){
            assert AudioEvidence.resolve(raw,"turn volume up",1).equals(raw):raw;
            assert AudioEvidence.resolve(raw,"mute sound",1).equals(raw):raw;
        }
        System.out.println("Phone command tests passed");
    }
}
