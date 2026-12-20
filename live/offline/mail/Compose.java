package dev.pocket.demomail;
import android.app.Activity;
import android.content.Intent;
import android.net.MailTo;
import android.os.Bundle;
import android.widget.*;
import android.graphics.Typeface;

/** Offline Android intent receiver. No accounts, persistence, network or sending. */
public final class Compose extends Activity {
    private LinearLayout page;
    private int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private void label(String text,int size,int color){
        TextView v=new TextView(this);
        v.setText(text);v.setTextSize(size);v.setTextColor(color);
        v.setTypeface(Typeface.create("sans-serif-medium",0));
        v.setPadding(0,dp(20),0,dp(8));page.addView(v);
    }
    private void field(String name,String value){
        label(name,14,0xff32665c);
        EditText v=new EditText(this);
        v.setHint(name);v.setContentDescription(name);v.setText(value);v.setTextSize(19);
        v.setTextColor(0xff182d29);v.setPadding(0,dp(4),0,dp(14));
        v.setSingleLine(!name.equals("Message"));v.setMinimumHeight(dp(52));
        page.addView(v);
    }
    public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().setStatusBarColor(0xff20463f);
        ScrollView scroll=new ScrollView(this);
        scroll.setBackgroundColor(0xfff7faf7);
        page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(26),dp(16),dp(26),dp(36));
        scroll.addView(page);setContentView(scroll);
        label("Demo Mail",17,0xff32665c);
        Intent i=getIntent();
        if(!Intent.ACTION_SENDTO.equals(i.getAction())){label("Inbox",32,0xff182d29);field("Search","");
            EditText search=(EditText)page.getChildAt(page.getChildCount()-1);
            page.setFocusableInTouchMode(true);page.requestFocus();
            TextView status=new TextView(this);status.setTextSize(16);page.addView(status);
            ListView results=new ListView(this);
            page.addView(results,new LinearLayout.LayoutParams(-1,dp(230)));
            String[] messages={"Alex · Lunch plans for Friday","Jo · Project notes","Sam · Train tickets","Lee · Project schedule"};
            String[] bodies={"Can we meet at noon on Friday?","The notes from Tuesday are ready.","Your train leaves at 8 AM from platform 3.","The next review is on Wednesday."};
            java.util.List<String> visible=new java.util.ArrayList<>();
            ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,visible);
            results.setAdapter(adapter);
            results.setOnItemClickListener((parent,v,pos,id)->{
                String name=visible.get(pos);
                page.removeAllViews();
                label("Demo Mail",17,0xff32665c);
                label(name,24,0xff182d29);
                if(android.os.Build.VERSION.SDK_INT>=28)page.getChildAt(1).setAccessibilityHeading(true);
                label(bodies[java.util.Arrays.asList(messages).indexOf(name)],18,0xff35443e);
                Button back=new Button(this);back.setText("Inbox");
                back.setOnClickListener(view->recreate());page.addView(back);
            });
            search.addTextChangedListener(new android.text.TextWatcher(){
                public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                public void onTextChanged(CharSequence s,int start,int before,int count){
                    String q=s.toString().trim().toLowerCase(java.util.Locale.ROOT);
                    visible.clear();
                    for(String m:messages)if(!q.isEmpty() && m.toLowerCase(java.util.Locale.ROOT).contains(q))visible.add(m);
                    adapter.notifyDataSetChanged();
                    status.setText(q.isEmpty()?"Inbox · 4 messages":visible.isEmpty()?"No results":"");
                }
                public void afterTextChanged(android.text.Editable s){}
            });
            status.setText("Inbox · 4 messages");
            return;}
        MailTo mail=MailTo.parse(i.getDataString());
        label("New message",32,0xff182d29);
        field("To",mail.getTo());
        field("Subject",mail.getSubject());
        field("Message",mail.getBody());
        label("Offline draft · Sending unavailable",14,0xff546760);
    }
}
