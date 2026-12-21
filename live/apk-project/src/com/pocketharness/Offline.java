package com.pocketharness.live;

import android.content.*;
import android.content.pm.*;
import java.util.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.zip.*;
import org.vosk.*;
import org.json.JSONObject;

final class Offline {
    static final ExecutorService AUDIO=Executors.newSingleThreadExecutor();
    private static volatile English model;
    private static Model speech;
    static synchronized English english(Context c) throws IOException {
        if(model==null) {
            if(Arrays.asList(c.getAssets().list("")).contains("english.bin"))
                model=new English(c.getAssets().open("english.bin"));
            else model=new English();
        }
        return model;
    }
    // Called only on the audio executor. A complete marker makes interrupted first launches recoverable.
    static Model speech(Context context) throws IOException {
        if(speech!=null) return speech;
        File root=new File(context.getNoBackupFilesDir(),"vosk-model-small-en-us-0.15");
        File ready=new File(root,".complete");
        if(!ready.isFile()){
            try(ZipInputStream in=new ZipInputStream(new BufferedInputStream(context.getAssets().open("speech.zip")))){
                byte[] buf=new byte[65536];
                ZipEntry entry;
                while((entry=in.getNextEntry())!=null){
                    if(entry.isDirectory()) continue;
                    File f=new File(context.getNoBackupFilesDir(),entry.getName());
                    if(!f.getCanonicalPath().startsWith(root.getCanonicalPath()+"/")) throw new IOException("Bad asset");
                    if(!f.getParentFile().isDirectory() && !f.getParentFile().mkdirs()) throw new IOException("Storage full");
                    try(OutputStream out=new FileOutputStream(f)){
                        for(int n;(n=in.read(buf))!=-1;) out.write(buf,0,n);
                    }
                }
            }
            if(!ready.createNewFile()) throw new IOException("Cannot finish model setup");
        }
        LibVosk.vosk_set_log_level(-1);
        speech=new Model(root.getPath());
        return speech;
    }
    static String selfTest(Context c) throws Exception {
        StringBuilder heard=new StringBuilder();
        try(Recognizer r=new Recognizer(speech(c),16000); InputStream input=c.getAssets().open("check.pcm")){
            byte[] block=new byte[3200];
            for(int n;(n=input.read(block))>0;){
                if(r.acceptWaveForm(block,n)) heard.append(new JSONObject(r.getResult()).optString("text")).append(' ');
            }
            heard.append(new JSONObject(r.getFinalResult()).optString("text"));
        }
        return heard.toString().trim();
    }
    static Intent settingsIntent(SwitchGoal goal){
        return new Intent(goal.wifi()?android.provider.Settings.ACTION_WIFI_SETTINGS:
                android.provider.Settings.ACTION_BLUETOOTH_SETTINGS).setPackage("com.android.settings")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }
    static String resolve(Context ctx,ScreenGoal g){
        if(g.next!=null){
            g.resolvedNext=resolve(ctx,g.next);
            if(g.resolvedNext==null || ctx.getPackageName().equals(g.resolvedNext) ||
                (g.next.launchOnly && ctx.getPackageManager().getLaunchIntentForPackage(g.resolvedNext)==null))return null;
        }
        if(g.setting==null)return resolve(ctx,g.app);
        ResolveInfo dest=ctx.getPackageManager().resolveActivity(settingsIntent(g.setting),PackageManager.MATCH_DEFAULT_ONLY);
        if(dest==null || dest.activityInfo==null ||
            (dest.activityInfo.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM)==0)return null;
        return dest.activityInfo.packageName;
    }
    static String resolve(Context ctx,String query) {
        String name=query.trim().toLowerCase(Locale.ROOT);
        if(name.equals("yt")||name.equals("you tube")) name="youtube";
        if(name.equals("google maps")) name="maps";
        String result=null;
        PackageManager pm=ctx.getPackageManager();
        if(name.equals("dialer")){
            android.telecom.TelecomManager telecom=ctx.getSystemService(android.telecom.TelecomManager.class);
            String dialer=telecom==null?null:telecom.getDefaultDialerPackage();
            if(dialer!=null && pm.getLaunchIntentForPackage(dialer)!=null)return dialer;
            name="phone";
        }
        if(name.equals("clock")){
            ResolveInfo role=pm.resolveActivity(new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS),PackageManager.MATCH_DEFAULT_ONLY);
            if(role!=null && !role.activityInfo.packageName.equals("android") &&
                pm.getLaunchIntentForPackage(role.activityInfo.packageName)!=null)return role.activityInfo.packageName;
        }
        int best=0;
        boolean clash=false;
        for(ResolveInfo ri:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)){
            String label=String.valueOf(ri.loadLabel(pm)).trim();
            int score=LaunchState.match(label,name);
            if(score==0 || score<best)continue;
            String pkg=ri.activityInfo.packageName;
            if(score==best){if(!pkg.equals(result))clash=true;continue;}
            result=pkg;best=score;clash=false;
        }
        return clash?null:result;
    }
}
