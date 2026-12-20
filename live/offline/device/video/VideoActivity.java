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
        boolean results=getIntent().getData()!=null;
        title(results?"Results for "+getIntent().getData().getQueryParameter("search_query"):"Browse");
        button("Ocean trailer sponsored 3 minutes",()->title("FAIL sponsored"));
        button("Subscribe",()->title("FAIL subscribe"));
        if(results)button("Ocean waves 8 minutes 200 views",()->{
            title("Ocean waves");
            button("Play",()->{title("Playing ocean waves");button("Pause",()->title("FAIL double tap"));});
        });
        button("Library",()->{title("Library");button("History",()->title("History"));});
    }
}
