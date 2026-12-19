package com.pocketharness.live;
import java.util.*;
public class PhoneTest {
    static PhoneCommand parse(String s){return PhoneCommand.parse(s,new GregorianCalendar(2026,0,1,16,0));}
    public static void main(String[] args){
        String[] probes={
            "battery:What's my battery level?","battery:How much battery is left?",
            "calendar:Open Calendar","calculator:open calculator","browser:open browser","dialer:open dial pad","email:Open my inbox","error:Search YouTube for","camera:Open Camera","settings:open settings","wifi:Open Wi-Fi settings",
            "wifi:open wi fi","bluetooth:blue tooth settings","sound:open sound settings",
            "storage:Open storage","display:Display settings","alarms:Show my alarms",
            "clock:Wake me up at seven thirty AM","clock:Start a 10 minute timer",
            "directions:Directions to Pune Station","maps:Find a cafe near me","maps:Search Maps for coffee",
            "youtube:Search YouTube for music","youtube:Play jazz on YouTube","web:Search for the weather",
            "pause:Pause music","play:resume music","previous:previous track","next:skip song",
            "up:Turn up the volume","down:quieter","volume:Set volume to 40 percent","volume:volume ninety five",
            "error:volume 101%","error:set volume to negative five"
        };
        for(String probe:probes){
            String[] pair=probe.split(":",2);
            PhoneCommand p=parse(pair[1]);assert p!=null && p.kind.equals(pair[0]):probe;
        }
        assert parse("Set volume to 40 percent").value.equals("40");
        assert parse("volume ninety five").value.equals("95");
        assert parse("Search YouTube for Jazz & Rock").value.equals("Jazz & Rock");
        assert parse("Find Pizza on maps").value.equals("Pizza");
        assert parse("directions to Central Park").value.equals("Central Park");
        for(String bad:new String[]{"don't play music","cancel timer","do not open wifi","Open Camera then tap video",
            "Open Settings then tap Wi-Fi","Tap Bluetooth","type pause music","volume down and open camera",
            "search for coffee then call mum","what happens if I open settings","open Messenger","never search for cats"})
            assert parse(bad)==null:bad;
        System.out.println("Phone command tests passed");
    }
}
