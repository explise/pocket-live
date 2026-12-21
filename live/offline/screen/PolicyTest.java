package com.pocketharness.live;
import java.io.*;
public class PolicyTest {
    public static void main(String[] args)throws Exception{
        for(String name:new String[]{"clock","contacts","dialer","camera","settings","Demo Mail","Docs"}){
            ScreenGoal seq=ScreenGoal.parse("Turn on Wifi, then open the "+name+" app");
            assert seq!=null && seq.setting.on && seq.next.launchOnly && seq.next.app.equals(name) && seq.next.next==null;
        }
        ScreenGoal radio=ScreenGoal.parse("Turn off WiFi, then enable bluetooth");
        assert radio!=null && !radio.setting.on && radio.next.setting.on && !radio.next.setting.wifi();
        ScreenGoal triple=ScreenGoal.parse("Enable Bluetooth and switch Wi-Fi on then launch Maps");
        assert triple.next.next.app.equals("Maps");
        for(String bad:new String[]{"Turn wifi off then turn wifi on","Disable Wi-Fi then open it","Turn on WiFi then open Clock then send",
                "Do not enable WiFi and open Clock","Enable Bluetooth then tap allow","Turn off wifi then open Clock or Maps",
                "Enable WiFi then enable bluetooth then enable bluetooth","Turn off wifi then open Clock if ready"}){
            assert ScreenGoal.parse(bad)==null:bad;
        }
        ScreenGoal search=ScreenGoal.parse("Search Demo Mail for Lunch plans");
        assert search.app.equals("Demo Mail") && search.searchText.equals("Lunch plans");
        assert ScreenGoal.parse("Search for brightness in Settings").searchText.equals("brightness");
        for(String bad:new String[]{"Search Demo Mail for password","Search for pizza in Maps","Search YouTube for birds","Search Demo Mail for lunch then post","Do not search Demo Mail for lunch","Search Google for bulbs","Search for coffee"}){
            ScreenGoal parsed=ScreenGoal.parse(bad);
            assert parsed==null || parsed.searchText==null:bad;
        }
        assert !search.openResult;
        ScreenGoal single=ScreenGoal.parse("Search Demo Mail for train tickets and open the result");
        assert single.openResult && single.searchText.equals("train tickets");
        ScreenGoal reverse=ScreenGoal.parse("Search for Project in Demo Mail then open it");
        assert reverse.openResult && reverse.app.equals("Demo Mail") && reverse.searchText.equals("Project");
        assert ScreenGoal.parse("Search Demo Mail for train tickets then open it then send it")==null;
        StepModel fallback=new StepModel();
        assert fallback.predict(true,true,1,false,false,false,false,true).equals("press");
        assert fallback.predict(true,true,2,false,false,false,false,true).equals("choose");
        assert fallback.predict(true,true,1,false,false,true,false,true).equals("recover");
        assert fallback.predict(true,true,6,false,false,false,false,true).equals("recover");
        File asset=new File("apk-project/assets/steps.bin");
        checkPolicy(fallback);
        if(asset.isFile())checkPolicy(new StepModel(new FileInputStream(asset)));
        for(String s:new String[]{"Open Clock then tap Stopwatch","Pause the stopwatch.","Run the stopwatch.","Open Settings and go to Battery","Launch Clock then tap Timer then tap Five"})
            assert ScreenGoal.parse(s)!=null:s;
        for(String s:new String[]{"Open Clock then tap Delete","Open Clock then tap Buy now","Do not open Clock then tap Stopwatch","Open Settings then tap allow","Open Clock then type hello","Open Clock and send a message","Open Clock then tap it","Open Clock then tap Alarm then press Pay"})
            assert ScreenGoal.parse(s)==null:s;
        for(String s:new String[]{"Prepare a timer for 15 minutes","Set a timer for 15 minutes without starting it","Create a timer with 0 hours, 15 minutes, and 0 seconds. Do not start the timer."}){
            ScreenGoal g=ScreenGoal.parse(s);
            assert g!=null && g.draft() && g.digits(g.labels.length-1).equals("1500"):s;
        }
        for(String s:new String[]{"Do not prepare a timer for 15 minutes","Prepare a timer for 5 minutes and start it","Draft a timer for 70 minutes","Open Clock then tap Timer then tap 5","Prepare a timer for 2 minutes actually 5 minutes","Create a timer with 10 hours. Do not start the timer then start it."})
            assert ScreenGoal.parse(s)==null:s;
        assert ScreenGoal.parse("Find Bluetooth in Settings").query.equals("Bluetooth");
        assert ScreenGoal.parse("Open Settings then show options").query.isEmpty();
        assert ScreenGoal.parse("Look for notification history in Settings").app.equals("Settings");
        for(String s:new String[]{"Find factory reset in Settings","Find Allow in Settings","Find Bluetooth then tap confirm in Settings","Do not find hotspot in Settings","Find remove account in Settings","Find WiFi in Settings and erase data"})
            assert ScreenGoal.parse(s)==null:s;
        assert RowQuery.score("wifi","Network & internet","Mobile, Wi‑Fi, hotspot")>0;
        assert RowQuery.score("Bluetooth","Connected devices","Bluetooth, pairing")>0;
        assert RowQuery.score("Bluetooth","Bluetooth","")>RowQuery.score("Bluetooth","Connection preferences","Bluetooth");
        assert RowQuery.score("battery","Apps","Default apps")==0;
        assert RowQuery.score("app","Wallpaper","")==0;
        assert RowQuery.score("Bluetooth","Turn on Bluetooth","Bluetooth")==0;
        assert RowQuery.score("","Reset phone","")==0;
        assert RowQuery.score("","A\nB","")==0;
        for(String q:new String[]{"Turn bluetooth on.","Switch on Wi-Fi","Set WiFi to on","Please enable blue tooth","Can you turn Wi‑Fi on?"})
            assert ScreenGoal.parse(q).setting.on:q;
        for(String q:new String[]{"Turn WiFi off.","Switch off bluetooth","Disable wi-fi","Could you turn off blue tooth please?"})
            assert !ScreenGoal.parse(q).setting.on:q;
        for(String q:new String[]{"Never turn Bluetooth on","Turn wifi off and on","Turn off my Wi-Fi hotspot","Turn off WiFi unless home","Disable airplane mode","Should I turn Bluetooth on?","Do not turn wifi off.","Turn wifi on then pay"})
            assert ScreenGoal.parse(q)==null:q;
        ScreenGoal radios=ScreenGoal.parse("Turn off Wi-Fi, then turn on Bluetooth");
        assert radios.unavailable().contains("Bluetooth settings unavailable");
        radios.resolvedNext="com.android.settings";
        assert radios.unavailable().contains("Wi-Fi settings unavailable");
        assert ScreenGoal.parse("Turn on Wi-Fi, then open Clock").unavailable().contains("Clock");
        assert SwitchGoal.arrivalDeadline(4800,5500,false)==9300;
        assert SwitchGoal.arrivalDeadline(5400,5500,true)==5500;
        assert SwitchGoal.arrivalDeadline(5501,5500,false)==5500;
        SwitchGoal bluetooth=SwitchGoal.parse("turn bluetooth on");
        assert bluetooth.verifyMillis()>SwitchGoal.parse("turn wifi off").verifyMillis();
        assert bluetooth.verifyMillis()<=15000;
        assert bluetooth.link("Connection preferences","Bluetooth, Android Auto");
        assert bluetooth.link("Connected devices","");
        assert bluetooth.link("Connection preferences","");
        assert !bluetooth.link("Bluetooth scanning","");
        assert SwitchGoal.canContinue("com.android.settings","com.android.settings / 56");
        assert !SwitchGoal.canContinue("com.android.settings","example / 1");
        assert !SwitchGoal.canContinue("example","example / 1");
        assert !SwitchGoal.used(false,true,false,1);
        assert SwitchGoal.used(true,true,false,1);
        assert SwitchGoal.used(false,false,true,1);
        assert SwitchGoal.used(false,false,false,3);
        FlowProgress flow=new FlowProgress(bluetooth,"Clock");
        flow.launched();flow.observedApp();
        assert !flow.complete() && flow.summary().contains("pending");
        flow.observedSetting(true);
        flow.launched();
        assert flow.summary().contains("unverified") && flow.pause();
        assert flow.resume(true,true) && !flow.resume(true,true);
        flow.observedApp();assert !flow.complete();
        flow.observedSetting(true);flow.launched();flow.observedApp();
        assert flow.complete() && !flow.pause();
        for(int i=0;i<3;i++){
            FlowProgress interrupted=new FlowProgress(bluetooth,"Clock");
            assert interrupted.pause();
            if(i==0)interrupted.cancel();
            assert !interrupted.resume(i!=1,i!=2);
            assert !interrupted.resume(true,true);
        }
        assert !bluetooth.link("Pair new device","Bluetooth");
        assert bluetooth.target("Use Bluetooth") && !bluetooth.target("Bluetooth scanning");
        assert !ScreenGoal.parse(bluetooth.reverse()).setting.on;
        for(String q:new String[]{"Open the notification history in Settings","Take me to photos in Gallery","Go to downloads in Files","Navigate to Timer in Clock"})
            assert ScreenGoal.parse(q).navigate:q;
        for(String q:new String[]{"Do not open Timer in Clock","Open Delete in Photos","Open Billing then purchase in Store","Open Allow in Alerts","Open Storage in Settings and clear data"}){
            ScreenGoal plan=ScreenGoal.parse(q);
            assert plan==null || !plan.navigate:q;
        }
        assert !ScreenGoal.parse("Help me find notification history in Settings").navigate;
        System.out.println("384 policy states and goal constraints passed");
    }
    private static void checkPolicy(StepModel policy){
        for(int i=0;i<128;i++)for(int n=0;n<3;n++){
            boolean same=(i&1)>0,ready=(i&2)>0,reached=(i&4)>0,pressed=(i&8)>0,
                expired=(i&16)>0,more=(i&32)>0,first=(i&64)>0;
            String op=policy.predict(same,ready,n,reached,pressed,expired,more,first);
            if(op.equals("press"))assert same && ready && !pressed && !reached && n==1;
            if(op.equals("choose"))assert same && ready && n==2 && !reached && !pressed;
            if(op.equals("verified"))assert same && ready && !more && reached;
            if(same && ready && reached)assert op.equals(more?"advance":"verified");
            if(same && ready && pressed && !reached)assert op.equals(expired?"recover":"observe");
            if(!same && !first)assert op.equals("interrupted");
        }
    }
}
