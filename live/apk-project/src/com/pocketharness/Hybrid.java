package com.pocketharness.live;

import android.app.*;
import android.content.*;
import android.os.Build;
import android.view.View;
import android.widget.*;
import java.util.*;
import java.util.regex.Pattern;
import org.json.*;

final class Hybrid {
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("MainActivity",0);}
    static boolean enabled(Context c){return GoCredential.binding(prefs(c))!=null;}
    static String visualKey(boolean direct){return "visual_context_"+(direct?"direct":"go");}
    static String imageKey(boolean direct){return "visual_image_"+(direct?"direct":"go");}
    static boolean imagesAllowed(Context c){
        GoCredential.Binding b=GoCredential.binding(prefs(c));
        return Build.VERSION.SDK_INT>=34 && b!=null && AccessConsent.granted(c) &&
            screenOptIn(prefs(c),b.direct) && prefs(c).getBoolean(imageKey(b.direct),false);
    }
    static boolean visualAllowed(Context c){
        GoCredential.Binding binding=GoCredential.binding(prefs(c));
        return binding!=null && prefs(c).getBoolean(visualKey(binding.direct),false);
    }
    static boolean screenOptIn(SharedPreferences p,boolean direct){return p.getBoolean(visualKey(direct),false);}
    static String providerName(boolean direct){return direct?"DeepSeek API":"OpenCode Go";}
    static String label(Context c){
        GoCredential.Binding binding=GoCredential.binding(prefs(c));
        return binding==null?"DeepSeek  ·  Off":providerName(binding.direct)+"  ·  On";
    }
    /** Invalidate pending work and stop uploading. Saved keys stay encrypted in their slots. */
    static void turnOff(Context c,boolean stopLive){
        SharedPreferences p=prefs(c);
        p.edit().putBoolean("hybrid_enabled",false).putLong("provider_revision",GoCredential.nextRevision(p)).commit();
        if(stopLive)HarnessService.stopLive();
    }
    static void settings(Activity a,TextView button){
        SharedPreferences p=prefs(a);
        final EditText key=new EditText(a);
        key.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        key.setSingleLine(true);
        if(Build.VERSION.SDK_INT>=29)key.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO);
        key.setSaveEnabled(false);
        key.setHint("API key");
        if(Build.VERSION.SDK_INT>=26)key.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        int pad=(int)(22*a.getResources().getDisplayMetrics().density);
        LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(pad,0,pad,0);
        RadioGroup providers=new RadioGroup(a);
        RadioButton go=new RadioButton(a),direct=new RadioButton(a);
        go.setId(View.generateViewId());direct.setId(View.generateViewId());
        go.setText("OpenCode Go");direct.setText("DeepSeek API");
        providers.addView(go);providers.addView(direct);box.addView(providers);box.addView(key);
        CheckBox screen=new CheckBox(a);
        box.addView(screen);
        CheckBox image=new CheckBox(a);
        image.setVisibility(Build.VERSION.SDK_INT>=34?View.VISIBLE:View.GONE);
        box.addView(image);
        screen.setOnCheckedChangeListener((view,checked)->{
            image.setEnabled(checked);
            if(!checked)image.setChecked(false);
        });
        Button forget=new Button(a);
        forget.setText("Remove saved key");
        box.addView(forget);
        forget.setOnClickListener(v->{
            boolean d=direct.isChecked();
            SharedPreferences.Editor edit=p.edit().remove(GoCredential.slot(d)).remove(visualKey(d)).remove(imageKey(d))
                .putLong("provider_revision",GoCredential.nextRevision(p));
            if(GoCredential.direct(p)==d)edit.putBoolean("hybrid_enabled",false);
            HarnessService.stopLive();
            if(!edit.commit()){key.setError("Couldn’t remove saved key");return;}
            key.setText("");forget.setVisibility(View.GONE);
            key.setHint(providerName(d)+" API key");screen.setChecked(false);button.setText(label(a));
        });
        Runnable sync=()->{
            boolean d=direct.isChecked();
            String slot=GoCredential.slot(d);
            forget.setVisibility(p.contains(slot)?View.VISIBLE:View.GONE);
            key.setHint(GoCredential.saved(p,slot)?"Saved key · Leave blank to reuse":providerName(d)+" API key");
            screen.setChecked(p.getBoolean(visualKey(d),false));
            image.setEnabled(screen.isChecked());
            image.setChecked(screen.isChecked() && p.getBoolean(imageKey(d),false));
            image.setText("Include numbered app images for screen questions and new screens during tasks. Images can reveal private content.");
            screen.setText("Send visible screen text to "+providerName(d)+" for questions and app tasks");
        };
        providers.setOnCheckedChangeListener((group,id)->{
            // An unsaved key never follows a provider switch.
            key.setText("");key.setError(null);sync.run();
        });
        providers.check(GoCredential.direct(p)?direct.getId():go.getId());
        sync.run();
        ScrollView scroll=new ScrollView(a);scroll.addView(box);
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle("DeepSeek provider")
            .setMessage("Complex requests use the selected provider and its allowance. Each provider keeps its own encrypted key and screen-text choice. During questions and tasks the provider can receive visible text, recent steps and optionally numbered images as screens change. Keep both off on private screens.")
            .setView(scroll).setNegativeButton("Cancel",null)
            .setNeutralButton("Go offline",(d,i)->{
                turnOff(a,true);button.setText(label(a));
            }).setPositiveButton("Enable",null).create();
        dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnDismissListener(d->key.setText(""));
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            boolean d=direct.isChecked();
            byte[] bytes=key.getText().toString().trim().getBytes(java.nio.charset.StandardCharsets.UTF_8);
            try{
                if(bytes.length>0){
                    // Invalidate connections using the old slot before replacing its key.
                    turnOff(a,true);
                    button.setText(label(a));
                    GoCredential.save(p,bytes,d);
                }
                if(!GoCredential.saved(p,GoCredential.slot(d))){key.setError("Enter a key first");return;}
                HarnessService.stopLive();
                boolean saved=p.edit().putBoolean("direct_deepseek",d)
                    .putBoolean(visualKey(d),screen.isChecked())
                    .putBoolean(imageKey(d),Build.VERSION.SDK_INT>=34 && screen.isChecked() && image.isChecked())
                    .putBoolean("hybrid_enabled",true)
                    .putLong("provider_revision",GoCredential.nextRevision(p)).commit();
                if(!saved){key.setError("Couldn’t save provider settings");return;}
                button.setText(label(a));dialog.dismiss();
            }catch(IllegalArgumentException bad){key.setError("Key looks invalid");}
            catch(Exception e){key.setError("Couldn’t store the key securely");}
            finally{Arrays.fill(bytes,(byte)0);key.setText("");}
        });
    }
    static String strip(String raw){return raw.replaceFirst("(?i)^ask deep ?seek\\b[ ,:]*","").trim();}
    static boolean explicit(String raw){return !strip(raw).equals(raw.trim());}
    static boolean complex(String raw){
        return raw.matches("(?i).*\\b(search|look in|look up|check|find)\\b.*\\b(and|then)\\b.*\\b(write|compose|draft|summari[sz]e|explain|reply)\\b.*");
    }
    static boolean sensitive(String s){
        return s.matches("(?is).*\\b(password|passcode|otp|pin|token|secret|cvv|verification|security code|one.time|api key|bank|account number|credit card|recovery|\\d{6,})\\b.*")
            || s.matches("(?s).*\\p{Cf}.*");
    }
    // Diagram replies can only update a graph. Conditional language and
    // corrections are expected here. The action planner keeps its own gate.
    static boolean diagramAllowed(String s){
        return !s.trim().isEmpty() && s.length()<=600 && !Sketch.stopSharing(s) && !sensitive(s);
    }
    static boolean allowed(String s){return s.length()<=600 && !LiveRules.cancelled(s) && !sensitive(s);}
    static String excerpt(Collection<String> lines,String... headings){
        StringBuilder out=new StringBuilder();int count=0;
        for(String line:lines){
            if(sensitive(line))return "";
            if(Arrays.asList(headings).contains(line) || line.trim().isEmpty() || line.length()>400)continue;
            if(count++>=4 || out.length()+line.length()>600)break;
            if(out.length()>0)out.append('\n');
            out.append(line);
        }
        return out.toString();
    }
    private static String field(JSONObject o,String name,int limit)throws JSONException {
        Object val=o.get(name);
        if(!(val instanceof String))throw new JSONException(name);
        String text=((String)val).trim();
        if(text.isEmpty() || text.length()>limit || text.indexOf('\0')>=0)throw new JSONException(name);
        return text;
    }
    private static boolean literal(String request,String phrase){
        return Pattern.compile("(?i)(?<![\\w.])"+Pattern.quote(phrase)+"(?!\\w)").matcher(request).find();
    }
    // JSONObject(String) silently accepts duplicate keys, comments and trailing content on Android.
    private static JSONObject parse(String raw)throws JSONException {
        JSONObject parsed=new JSONObject();
        try(android.util.JsonReader r=new android.util.JsonReader(new java.io.StringReader(raw))){
            r.setLenient(false);
            r.beginObject();
            while(r.hasNext()){
                String key=r.nextName();
                if(parsed.has(key) || parsed.length()>=3 || r.peek()!=android.util.JsonToken.STRING)
                    throw new JSONException("invalid field");
                parsed.put(key,r.nextString());
            }
            r.endObject();
            if(r.peek()!=android.util.JsonToken.END_DOCUMENT)throw new JSONException("trailing");
            return parsed;
        }catch(java.io.IOException|IllegalStateException bad){throw new JSONException("invalid JSON");}
    }
    final String title,body;
    final ScreenGoal task;
    final boolean draft;
    Hybrid(String request,String json,boolean writing)throws JSONException {
        this(request,json,writing,false);
    }
    Hybrid(String request,String json,boolean writing,boolean answerOnly)throws JSONException {
        if(!allowed(request) && !(answerOnly && RecentTurns.correction(request)))throw new JSONException("request");
        JSONObject o=parse(json);
        String tool=field(o,"tool",12);
        draft=tool.equals("draft");
        if(o.length()!=(tool.equals("answer")?2:3))throw new JSONException("fields");
        if(tool.equals("answer")){
            task=null;title="DeepSeek";body=field(o,"text",1600);return;
        }
        if(answerOnly)throw new JSONException("answer required");
        if(draft && request.matches("(?i).*\\b(write|draft|compose|reply|email)\\b.*")){
            task=null;title=field(o,"subject",120);body=field(o,"body",1800);
            if(title.matches("(?s).*\\p{C}.*"))throw new JSONException("subject");
            return;
        }
        boolean lookup=tool.equals("lookup");
        if(writing || !(lookup || tool.equals("navigate")))throw new JSONException("tool");
        String app=field(o,"app",45),term=field(o,lookup?"query":"page",100);
        if(!literal(request,app) || !literal(request,term) || !request.matches(lookup?
            "(?i).*\\b(search|look in|look up|lookup|check|find|read|summari[sz]e)\\b.*":
            "(?i).*\\b(open|navigate|go to|take me to|show)\\b.*"))throw new JSONException("scope");
        task=ScreenGoal.parse(lookup?"Search "+app+" for "+term+" and open the result":"Open "+term+" in "+app);
        if(task==null || !app.equalsIgnoreCase(task.app) || !(lookup?task.openResult && term.equals(task.searchText):
            task.navigate && ("Open "+term).equals(task.objective)))throw new JSONException("route");
        title=body="";
    }
}
