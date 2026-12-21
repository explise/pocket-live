package com.pocketharness.live;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.drawable.ColorDrawable;
import android.os.*;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.UUID;

/** No contact list access. The system picker grants access to one chosen phone number. */
public final class MessageActivity extends Activity {
    private static final int PICK=41;
    private String channel,name;
    private TextView status,open;
    private EditText number,body;
    private LiveStyle style;
    private GoGateway writing;
    private Speech voice;
    private boolean spoken,opened,checking;
    private EditText field(String hint,String text,int type,int limit){
        EditText field=new EditText(this);
        field.setInputType(type);
        field.setHint(hint);
        field.setHintTextColor(LiveStyle.MUTED);
        field.setTextColor(-1);
        field.setTypeface(style.font(false));
        field.setTextSize(17);
        field.setPadding(style.dp(14),style.dp(14),style.dp(14),style.dp(14));
        field.setBackground(style.surface(0xff262d2f,16));
        field.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        field.setText(text);
        if(Build.VERSION.SDK_INT>=26)field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        return field;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window window=getWindow();
        window.setGravity(Gravity.BOTTOM);
        window.setBackgroundDrawable(new ColorDrawable(0));
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        style=new LiveStyle(this);
        Intent i=getIntent();
        channel=i.getStringExtra("channel");
        name=i.getStringExtra("recipient");
        if(name==null || channel==null || !channel.matches("sms|whatsapp|telegram")){finish();return;}
        boolean sms=channel.equals("sms");
        String app=sms?"Messages":channel.equals("whatsapp")?"WhatsApp":"Telegram";
        spoken=state==null && i.getBooleanExtra("spoken",false);
        int pad=style.dp(20);
        LinearLayout page=new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(pad,pad,pad,pad);
        ScrollView scroll=new ScrollView(this);
        scroll.setBackground(style.surface(0xff151c1d,28));scroll.addView(page);
        TextView title=style.label(name.isEmpty()?"New message":"Message for "+name,22,-1);
        title.setTypeface(style.font(true));page.addView(title);
        status=style.label(sms?"Choose a number here or in Messages.":"Choose the chat in "+app+". Nothing sent.",15,0xffabead6);
        status.setPadding(0,style.dp(8),0,pad);page.addView(status);
        if(i.hasExtra("source")){
            page.addView(style.label(i.getStringExtra("source"),16,-1));
            if(!AssistantRequest.number(name))
                status.setText(name.isEmpty()?"Choose one contact or enter a number.":"Which "+name+"? Choose one number in Contacts or enter it.");
        }
        if(sms){
            LinearLayout row=new LinearLayout(this);
            number=field("Phone number",AssistantRequest.number(name)?name:"",InputType.TYPE_CLASS_PHONE,32);
            number.setId(1);row.addView(number,new LinearLayout.LayoutParams(0,-2,1));
            TextView pick=style.label("Contacts",15,0xffabead6);
            pick.setPadding(pad,0,0,0);pick.setGravity(Gravity.CENTER);pick.setMinHeight(style.dp(50));
            pick.setOnClickListener(v->{
                stopVoice();
                try{startActivityForResult(new Intent(Intent.ACTION_PICK,Phone.CONTENT_URI),PICK);}
                catch(ActivityNotFoundException | SecurityException e){status.setText("Enter a phone number instead.");}
            });
            row.addView(pick);row.setPadding(0,0,0,style.dp(12));page.addView(row);
        }
        body=field("Write a message",i.getStringExtra("body"),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE,1800);
        body.setId(2);body.setMinLines(3);body.setGravity(Gravity.TOP|Gravity.START);page.addView(body);
        LinearLayout actions=new LinearLayout(this);
        actions.setPadding(0,pad,0,0);
        TextView cancel=style.label("Cancel",16,LiveStyle.MUTED);
        cancel.setGravity(Gravity.CENTER);cancel.setMinHeight(style.dp(48));cancel.setOnClickListener(v->finish());
        actions.addView(cancel,new LinearLayout.LayoutParams(0,-2,1));
        open=style.action("Open "+app);open.setOnClickListener(v->handoff());actions.addView(open);
        page.addView(actions);setContentView(scroll);
        window.setLayout(-1,-2);
        String task=i.getStringExtra("instruction");
        if(state==null && task!=null && !task.isEmpty())write(task);
        else if(spoken)body.post(this::listen);
    }
    private boolean locked(){return getSystemService(KeyguardManager.class).isKeyguardLocked();}
    private void write(String task){
        if(!Hybrid.enabled(this) || Hybrid.sensitive(task) || locked()){
            status.setText("Type a message or enable DeepSeek to write it.");return;
        }
        status.setText("Writing your draft…");
        GoGateway request=new GoGateway();writing=request;
        open.setEnabled(false);body.setEnabled(false);
        new Thread(()->{
            String text=null,error=null;
            try{text=request.message(this,UUID.randomUUID().toString(),task);}
            catch(Exception e){error=ProviderErrors.message(e);}
            String reply=text,failure=error;
            runOnUiThread(()->{
                if(writing!=request || isFinishing() || isDestroyed())return;
                writing=null;open.setEnabled(true);body.setEnabled(true);
                if(locked() || !Hybrid.enabled(this)){status.setText("Draft cancelled.");return;}
                if(reply==null){status.setText(failure);return;}
                body.setText(reply);status.setText("Review before opening. Nothing sent.");
                if(spoken)listen();
            });
        },"message-draft").start();
    }
    private boolean waitForFocus;
    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(focused && waitForFocus)listen();
    }
    private void listen(){
        waitForFocus=!hasWindowFocus();

        if(isFinishing() || isDestroyed() || !hasWindowFocus() || locked() ||
            checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=0)return;
        voice=new Speech(this,new Speech.Listener(){
            public void status(String ignored){MessageActivity.this.status.setText("Say “Open the draft” or “Cancel”.");}
            public void partial(String ignored){}
            public void failed(String reason){stopVoice();status.setText("Review your message. Nothing sent.");}
            public void done(String words){
                stopVoice();
                if(locked() || isFinishing())return;
                Decision.Reply reply=Decision.OPEN.parse(words);
                if(reply==Decision.Reply.CANCEL)finish();
                else if(reply==Decision.Reply.ACCEPT || MailDraft.openReviewedDraft(words))handoff();
                else if(body.getText().toString().trim().isEmpty())body.setText(words);
                else status.setText("Review before opening. Nothing sent.");
            }
        });
        voice.start();
    }
    private void stopVoice(){if(voice!=null){voice.cancel();voice=null;}}
    private void handoff(){
        stopVoice();
        if(locked() || writing!=null || opened || checking || isFinishing())return;
        String content=body.getText().toString().trim();
        if(content.isEmpty()){body.setError("Enter a message");return;}
        String phone=number==null?"":number.getText().toString().trim();
        if(!phone.isEmpty() && !AssistantRequest.number(phone)){number.setError("Check the number");return;}
        Intent request=getIntent();
        if(request.hasExtra("source") && phone.isEmpty()){
            number.setError("Choose one number before opening Messages.");return;
        }
        if(request.hasExtra("origin")){
            checking=true;open.setEnabled(false);
            HarnessService service=HarnessService.current();
            String origin=request.getStringExtra("origin");
            new Thread(()->{
                RowReader rows=service==null?null:RowReader.read(service,origin);
                VisibleValue value=rows==null?null:VisibleValue.find(new VisibleValue.Query(
                    request.getStringExtra("field"),request.getStringExtra("subject")),rows.rows);
                runOnUiThread(()->{
                    checking=false;open.setEnabled(true);
                    if(isFinishing() || isDestroyed() || locked() || !hasWindowFocus())return;
                    if(value==null || value.index<0 || !value.evidence.equals(request.getStringExtra("evidence"))
                            || SystemClock.elapsedRealtime()>=request.getLongExtra("until",0)
                            || service!=HarnessService.current()){
                        status.setText("Source changed or expired. Check it again. Nothing opened.");return;
                    }
                    if(content.equals(body.getText().toString().trim()) && phone.equals(number.getText().toString().trim()))
                        launch(phone,content);
                });
            }).start();
            return;
        }
        launch(phone,content);
    }
    private void launch(String phone,String content){
        if(opened || isFinishing())return;
        try{
            startActivity(AssistantActions.compose(channel,phone,content));
            opened=true;
            finish();
        }catch(ActivityNotFoundException | SecurityException e){status.setText("No compatible app found. Your draft is still here.");}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=PICK || result!=RESULT_OK || data==null || data.getData()==null || number==null)return;
        try(Cursor cursor=getContentResolver().query(data.getData(),new String[]{Phone.NUMBER},null,null,null)){
            if(cursor!=null && cursor.moveToFirst()){
                String value=cursor.getString(0);
                if(value!=null && AssistantRequest.number(value)){number.setText(value);status.setText("Check the selected number.");return;}
            }
        }catch(RuntimeException unavailable){}
        status.setText("Couldn’t read the selected number. Enter it manually.");
    }
    @Override protected void onPause(){
        waitForFocus=false;
        stopVoice();
        if(writing!=null){
            writing.cancel();writing=null;open.setEnabled(true);body.setEnabled(true);
            status.setText("Draft cancelled. You can write it here.");
        }
        super.onPause();
    }
}
