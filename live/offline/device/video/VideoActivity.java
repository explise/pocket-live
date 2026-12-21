package com.pocketfixture.video;

import android.app.Activity;
import android.content.*;
import android.os.Build;
import android.os.Bundle;
import android.widget.*;
import java.util.*;

/** Offline, synthetic controls. No media, accounts or network. */
public class VideoActivity extends Activity {
    private LinearLayout page;
    private boolean duplicate,handoff,reverse,handoffStale,handoffShowingResults,receiverOn;
    private String handoffQuery="";
    private final BroadcastReceiver handoffControl=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){
            String action=intent.getStringExtra("action");
            if(action==null)action="";
            switch(action){
                case "stale":
                    handoffStale=true;
                    if(handoffShowingResults)showHandoffResults(handoffQuery);
                    else buildHandoffBrowse();
                    break;
                case "duplicate":
                    duplicate=true;
                    if(handoffShowingResults)showHandoffResults(handoffQuery);
                    break;
                case "reverse":
                    reverse=!reverse;
                    if(handoffShowingResults)showHandoffResults(handoffQuery);
                    else buildHandoffBrowse();
                    break;
                case "reset":
                    handoffStale=false;handoffShowingResults=false;handoffQuery="";
                    buildHandoffBrowse();
                    break;
                default:break;
            }
        }
    };
    private void button(String text,Runnable click){
        Button button=new Button(this);
        button.setAllCaps(false);
        button.setText(text);
        button.setOnClickListener(v->click.run());
        page.addView(button);
    }
    private void title(String text){
        page.removeAllViews();
        TextView title=new TextView(this);
        title.setText(text);title.setTextSize(23);page.addView(title);
        android.util.Log.i("FixtureVideo",text);
    }
    private void heading(String text){
        TextView title=new TextView(this);
        title.setText(text);title.setTextSize(23);page.addView(title);
    }
    private List<String> handoffRecords(String query){
        List<String> records=new ArrayList<>();
        if(query.equalsIgnoreCase("harbor")){
            records.add("Harbor forecast");records.add("Harbor timetable");
        }else if(query.equalsIgnoreCase("orchard")){
            records.add("Orchard forecast");records.add("Orchard schedule");
        }
        return records;
    }
    private void buildHandoffBrowse(){
        handoffShowingResults=false;handoffQuery="";
        page.removeAllViews();
        heading("Browse");
        android.util.Log.i("FixtureVideo","Handoff Browse");
        button("Sky atlas",()->buildHandoffCatalog());
        button("Library",()->android.util.Log.i("FixtureVideo","Handoff Library"));
    }
    private void buildHandoffCatalog(){
        handoffShowingResults=false;
        page.removeAllViews();
        heading("Catalog");
        heading("Sky atlas");
        android.util.Log.i("FixtureVideo","Handoff Catalog");
        EditText input=new EditText(this);
        input.setHint("Search");
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        page.addView(input);
        input.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(android.text.Editable text){
                String query=text.toString().trim();
                if(!query.isEmpty())input.post(()->showHandoffResults(query));
            }
        });
    }
    private void showHandoffResults(String raw){
        handoffQuery=raw.trim();handoffShowingResults=true;
        page.removeAllViews();
        heading("Results for "+handoffQuery);
        android.util.Log.i("FixtureVideo","Handoff Results "+handoffQuery);
        if(handoffStale){
            TextView changed=new TextView(this);
            changed.setText("Results updated");changed.setTextSize(15);page.addView(changed);
        }
        List<String> records=handoffRecords(handoffQuery);
        if(reverse)Collections.reverse(records);
        if(duplicate && !records.isEmpty())records.add(records.get(records.size()-1));
        for(String record:records){
            TextView row=new TextView(this);
            android.util.Log.i("FixtureVideo","Visible result: "+record);
            row.setText(record);row.setTextSize(21);row.setPadding(20,28,20,28);page.addView(row);
        }
        if(records.isEmpty()){
            TextView empty=new TextView(this);
            empty.setText("No matching records");empty.setTextSize(18);page.addView(empty);
        }
    }
    @Override protected void onResume(){
        super.onResume();
        if(handoff){
            IntentFilter filter=new IntentFilter("com.pocketfixture.video.HANDOFF");
            if(Build.VERSION.SDK_INT>=33)registerReceiver(handoffControl,filter,Context.RECEIVER_EXPORTED);
            else registerReceiver(handoffControl,filter);
            receiverOn=true;
        }
    }
    @Override protected void onPause(){
        if(receiverOn){
            try{unregisterReceiver(handoffControl);}catch(RuntimeException ignored){}
            receiverOn=false;
        }
        super.onPause();
    }
    private void catalog(String parent){
        title(parent);
        Set<String> choices=new LinkedHashSet<>();
        try(java.io.BufferedReader reader=new java.io.BufferedReader(
                new java.io.InputStreamReader(getAssets().open("catalog.txt"),"UTF-8"))){
            String row;
            while((row=reader.readLine())!=null){
                String[] names=row.split("[|]");
                if(parent.equals("Directory"))choices.add(names[0]);
                else if(parent.equals(names[0]))choices.add(names[1]);
                else if(parent.equals(names[1]))
                    for(int i=2;i<names.length;i++)choices.add(names[i]);
            }
        }catch(java.io.IOException missing){throw new IllegalStateException(missing);}
        if(choices.isEmpty()){
            android.util.Log.i("FixtureVideo","Destination "+parent);
            return;
        }
        List<String> labels=new ArrayList<>(choices);
        Collections.shuffle(labels,new Random(getIntent().getIntExtra("seed",0)+parent.hashCode()));
        for(String next:labels)button(next,()->startActivity(new android.content.Intent(this,VideoActivity.class)
            .putExtra("catalog",next).putExtra("seed",getIntent().getIntExtra("seed",0))));
    }
    public void onCreate(Bundle state){
        super.onCreate(state);
        page=new LinearLayout(this);
        page.setPadding(40,240,40,40);page.setOrientation(LinearLayout.VERTICAL);setContentView(page);
        if(getIntent().hasExtra("catalog")){
            catalog(getIntent().getStringExtra("catalog"));return;
        }
        if(getIntent().getBooleanExtra("handoff",false)){
            handoff=true;reverse=getIntent().getBooleanExtra("reverse",false);
            buildHandoffBrowse();return;
        }
        if(getIntent().getBooleanExtra("chat",false)){
            title("Lucía Martín");
            TextView selected=new TextView(this);
            selected.setText("¿Te viene bien a las siete en el café de siempre?");
            selected.setTextSize(18);
            selected.setPadding(20,30,20,30);
            selected.setSelected(true);
            page.addView(selected);
            EditText draft=new EditText(this);
            draft.setId(android.R.id.message);
            draft.setHint("Message");
            draft.setText("Hola");
            page.addView(new android.view.View(this),new LinearLayout.LayoutParams(-1,0,1));
            page.addView(draft);
            draft.addTextChangedListener(new android.text.TextWatcher(){
                public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                public void afterTextChanged(android.text.Editable text){
                    android.util.Log.i("FixtureVideo","Hola ¿Podemos quedar a las siete y media mejor?".equals(text.toString())
                        ?"Draft preserved":"FAIL draft");
                }
                public void onTextChanged(CharSequence s,int start,int before,int count){}
            });
            return;
        }
        if(getIntent().getBooleanExtra("pictures",false)){
            title("Picture results");
            button("Images",()->title("FAIL tab"));
            button("Image of 7 Reasons You Should Adopt a Cat",()->title("First photo"));
            button("Image of Domestic cat",()->title("Second photo"));
            ImageView image=new ImageView(this);
            image.setContentDescription("Ocean sunset");
            image.setImageResource(android.R.drawable.ic_menu_gallery);
            image.setOnClickListener(v->title("Native photo"));
            page.addView(image, getResources().getDisplayMetrics().widthPixels/3,getResources().getDisplayMetrics().widthPixels/3);
            return;
        }
        if(getIntent().getBooleanExtra("deadEnd",false)){title("No sky data");return;}
        boolean results=getIntent().getData()!=null;
        title(results?"Results for "+getIntent().getData().getQueryParameter("search_query"):"Browse");
        button("Ocean trailer sponsored 3 minutes",()->title("FAIL sponsored"));
        button("Subscribe",()->title("FAIL subscribe"));
        if(results)button("Ocean waves 8 minutes 200 views",()->{
            title("Ocean waves");
            button("Play",()->{title("Playing ocean waves");button("Pause",()->title("FAIL double tap"));});
        });
        button("Wrong path",()->startActivity(new android.content.Intent(this,VideoActivity.class).putExtra("deadEnd",true)));
        button("Sky atlas",()->{
            title("Catalog");
            EditText input=new EditText(this);
            input.setHint("Search");
            input.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
            page.addView(input);
            input.addTextChangedListener(new android.text.TextWatcher(){
                public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                public void onTextChanged(CharSequence s,int start,int before,int count){}
                public void afterTextChanged(android.text.Editable text){
                    input.post(()->title("Aurora".equalsIgnoreCase(text.toString())?"Aurora forecast":"FAIL query"));
                }
            });
        });
        button("Library",()->{title("Library");button("History",()->title("History"));});
    }
}
