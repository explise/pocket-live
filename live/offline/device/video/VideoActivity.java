package com.pocketfixture.video;

import android.app.Activity;
import android.os.Bundle;
import android.widget.*;

/** Offline, synthetic controls. No media, accounts or network. */
public class VideoActivity extends Activity {
    private LinearLayout page;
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
    public void onCreate(Bundle state){
        super.onCreate(state);
        page=new LinearLayout(this);
        page.setPadding(40,240,40,40);page.setOrientation(LinearLayout.VERTICAL);setContentView(page);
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
