package com.pocketharness.live;

import android.app.Activity;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.provider.ContactsContract.CommonDataKinds.Email;
import android.content.*;
import android.graphics.drawable.ColorDrawable;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;

public final class DraftActivity extends Activity {
    private static final int PICK_EMAIL=42, PICK_DOCUMENT=43;
    private Uri chosen;
    private FileLabel attachment;
    private TextView fileStatus,replace,remove;
    private int lookup,editorGeneration;
    private boolean checking,opened;
    private int revision;
    private LiveStyle style;
    private LinearLayout sheet;
    private EditText to,subject,body;
    private MailDraft source;
    private Speech reviewVoice;
    private TextView voiceHint;
    private int turnsLeft;
    private boolean startVoice;
    private String reviewedAddress;
    private MailComposer.Editors choices;
    static void launch(Context context,String request){
        Intent i=new Intent(context,DraftActivity.class).putExtra("request",request);
        startReview(context,i);
    }
    /** Review-only draft from a verified visual session. Never sends. */
    static void launchReview(Context context,String name,String subject,String body){
        launchReview(context,name,subject,body,false);
    }
    static void launchReview(Context context,String name,String subject,String body,boolean spoken){
        Intent i=new Intent(context,DraftActivity.class)
            .putExtra("voice_review",spoken)
            .putExtra("draft_name",name==null?"":name)
            .putExtra("draft_subject",subject==null?"":subject)
            .putExtra("draft_body",body==null?"":body);
        startReview(context,i);
    }
    private static void startReview(Context context,Intent intent){
        // DraftActivity has its own task affinity. Replacing its root cannot clear the board.
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        context.startActivity(intent);
    }
    private EditText field(int id,String hint,String value,int type,int limit){
        EditText v=new EditText(this);
        v.setId(id);v.setInputType(InputType.TYPE_CLASS_TEXT|type);
        v.setHint(hint);v.setText(value);v.setTextSize(17);v.setTypeface(style.font(false));
        v.setHintTextColor(0xffa2b4b1);v.setTextColor(-1);
        v.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_ACTION_NEXT);
        if(Build.VERSION.SDK_INT>=26)v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        v.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        v.setMinHeight(style.dp(54));v.setPadding(style.dp(12),style.dp(12),style.dp(12),style.dp(12));
        v.setBackground(style.surface(0xff252f30,15));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.bottomMargin=style.dp(8);sheet.addView(v,lp);
        return v;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        String raw=getIntent().getStringExtra("request");
        boolean review=getIntent().hasExtra("draft_name");
        startVoice=review && state==null && getIntent().getBooleanExtra("voice_review",false)
            && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED;
        if(review){
            source=MailDraft.review(getIntent().getStringExtra("draft_name"),
                getIntent().getStringExtra("draft_subject"),getIntent().getStringExtra("draft_body"));
        }else{
            source=raw==null?null:MailDraft.parse(raw);
            if(source==null || source.name.isEmpty()){finish();return;}
        }
        style=new LiveStyle(this);
        Window window=getWindow();
        window.setGravity(Gravity.BOTTOM);
        window.setBackgroundDrawable(new ColorDrawable(0));
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|
                                (startVoice?WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN:WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE));
        ScrollView scroll=new ScrollView(this);
        sheet=new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        int pad=style.dp(20);
        sheet.setPadding(pad,pad,pad,pad);
        scroll.setBackground(style.surface(0xff151c1d,28));
        scroll.addView(sheet);
        TextView title=style.label(source.name.isEmpty()?"New draft":"What’s "+source.name+"’s email?",22,-1);
        title.setContentDescription(source.name.isEmpty()?"Draft":"Draft for "+source.name);
        title.setTypeface(style.font(true));title.setPadding(0,0,0,review?style.dp(4):pad);
        sheet.addView(title);
        if(review){
            TextView status=style.label("Not sent · Review before opening",13,0xff297868);
            status.setPadding(0,0,0,style.dp(10));sheet.addView(status);
        }
        to=field(1,"Email address","",InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,320);
        LinearLayout recipient=new LinearLayout(this);
        sheet.removeView(to);
        recipient.addView(to,new LinearLayout.LayoutParams(0,-2,1));
        TextView pick=style.label("Contacts",15,0xffa6efdd);
        pick.setContentDescription("Choose email from contacts");
        pick.setGravity(Gravity.CENTER);pick.setMinHeight(style.dp(54));
        pick.setPadding(style.dp(12),0,style.dp(8),0);
        pick.setOnClickListener(v->pickEmail());
        recipient.addView(pick);
        recipient.setPadding(0,0,0,style.dp(8));
        sheet.addView(recipient);
        to.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){revision++;}
            public void afterTextChanged(Editable s){}
        });
        subject=field(2,"Subject (optional)",source.subject,InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,1000);
        body=field(3,"Message",source.body,InputType.TYPE_TEXT_FLAG_MULTI_LINE,2000);
        body.setMaxLines(5);body.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        if(startVoice){
            voiceHint=style.label("Say the recipient’s email address",15,0xffa6efdd);
            voiceHint.setPadding(0,style.dp(8),0,style.dp(8));
            sheet.addView(voiceHint);
        }
        fileStatus=style.label("",14,LiveStyle.MUTED);
        sheet.addView(fileStatus);
        LinearLayout files=new LinearLayout(this);
        replace=style.label("Attach document",15,LiveStyle.MINT);
        remove=style.label("Remove",15,LiveStyle.CORAL);
        for(TextView b:new TextView[]{replace,remove}){
            b.setMinHeight(style.dp(48));b.setGravity(Gravity.CENTER_VERTICAL);
            files.addView(b,new LinearLayout.LayoutParams(0,-2,1));
        }
        replace.setOnClickListener(v->{
            stopReview();
            try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),PICK_DOCUMENT);}
            catch(RuntimeException unavailable){fileStatus.setVisibility(View.VISIBLE);fileStatus.setText("Document picker unavailable.");}
        });
        remove.setOnClickListener(v->{lookup++;chosen=null;checking=false;attachment=null;showFile();});
        sheet.addView(files);
        showFile();
        if(state!=null && state.containsKey("chosen"))select(Uri.parse(state.getString("chosen")));
        LinearLayout buttons=new LinearLayout(this);buttons.setGravity(Gravity.CENTER_VERTICAL);
        buttons.setPadding(0,style.dp(8),0,0);
        TextView cancel=style.label("Cancel",16,LiveStyle.MUTED);
        cancel.setGravity(Gravity.CENTER);cancel.setMinHeight(style.dp(48));
        cancel.setOnClickListener(v->finish());
        buttons.addView(cancel,new LinearLayout.LayoutParams(0,-2,1));
        TextView open=style.action("Open draft");
        open.setOnClickListener(v->openDraft());
        buttons.addView(open,new LinearLayout.LayoutParams(0,-2,1.6f));
        sheet.addView(buttons);
        setContentView(scroll);
        window.setLayout(Math.min(style.dp(440),getResources().getDisplayMetrics().widthPixels-style.dp(20)),-2);
        if(state==null)to.requestFocus();
    }
    @Override protected void onResume(){
        super.onResume();
        if(startVoice){startVoice=false;turnsLeft=5;listenForReview();}
    }
    @Override protected void onPause(){editorGeneration++;stopReview();super.onPause();}
    private void stopReview(){
        if(reviewVoice!=null)reviewVoice.cancel();
        reviewVoice=null;
        if(voiceHint!=null)voiceHint.setText("Microphone off · Review before opening");
    }
    private void listenForReview(){
        if(turnsLeft--<=0 || isFinishing() || getSystemService(android.app.KeyguardManager.class).isKeyguardLocked()){
            stopReview();return;
        }
        reviewVoice=new Speech(this,new Speech.Listener(){
            public void partial(String words){}
            public void status(String s){
                voiceHint.setText(choices!=null?choices.choices():reviewedAddress==null?"Listening · Say an email address":
                    "Say “Open draft in” and the app name, “Open draft”, or a new address");
            }
            public void failed(String reason){stopReview();voiceHint.setText(reason);}
            public void done(String words){
                stopReview();
                if(isFinishing() || getSystemService(android.app.KeyguardManager.class).isKeyguardLocked())return;
                if(VisualPlanner.offlineCommand(words)){
                    Hybrid.turnOff(DraftActivity.this,true);voiceHint.setText("Offline mode · Microphone off");return;
                }
                if(LiveRules.endTalk(words)){
                    if(words.matches("(?i)cancel[.!]?"))finish();
                    return;
                }
                // Never combine recipient dictation and handoff in one utterance.
                String app=MailDraft.openDraftApp(words);
                if(reviewedAddress!=null && reviewedAddress.equals(to.getText().toString())){
                    if(app!=null || MailDraft.openReviewedDraft(words)){
                        MailComposer.Editors editors=new MailComposer.Editors(DraftActivity.this);
                        String pkg=app==null?editors.preferred:editors.named(app);
                        if(pkg!=null){openDraft(pkg);return;}
                        if(editors.labels.isEmpty()){voiceHint.setText("No email app available");return;}
                        choices=editors;
                        listenForReview();
                        return;
                    }
                    if(choices!=null && MailDraft.spokenRecipient(words)==null){
                        String pkg=choices.pick(words);
                        if(pkg!=null && MailComposer.supports(DraftActivity.this,pkg)){openDraft(pkg);return;}
                        listenForReview();
                        return;
                    }
                }
                choices=null;
                reviewedAddress=MailDraft.spokenRecipient(words);
                if(reviewedAddress!=null)to.setText(reviewedAddress);
                listenForReview();
            }
        });
        reviewVoice.start();
    }
    private void pickEmail(){
        stopReview();revision++;
        try{
            startActivityForResult(new Intent(Intent.ACTION_PICK).setType(Email.CONTENT_TYPE),PICK_EMAIL);
        }catch(ActivityNotFoundException|SecurityException missing){
            Toast.makeText(this,"No contact picker available. Type an address instead.",Toast.LENGTH_LONG).show();
        }
    }
    private String readEmail(Uri uri){
        if(uri==null || !"content".equals(uri.getScheme()) ||
                !ContactsContract.AUTHORITY.equals(uri.getAuthority()))return null;
        try(Cursor c=getContentResolver().query(uri,new String[]{Email.ADDRESS,Email.MIMETYPE},null,null,null)){
            if(c==null || !c.moveToFirst() || c.isNull(0) ||
                    !Email.CONTENT_ITEM_TYPE.equals(c.getString(1)))return null;
            String address=c.getString(0);
            if(c.moveToNext() || address.indexOf('@')<1 || address.contains(" "))return null;
            return MailDraft.address(address);
        }catch(RuntimeException unavailable){return null;}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==PICK_DOCUMENT){
            if(result==RESULT_OK && data!=null && data.getData()!=null)select(data.getData());
            return;
        }
        if(request!=PICK_EMAIL || result!=RESULT_OK || data==null)return;
        int current=++revision;
        Uri uri=data.getData();
        new Thread(()->{
            String address=readEmail(uri);
            runOnUiThread(()->{
                if(isFinishing() || isDestroyed() || current!=revision)return;
                if(address==null){to.setError("Couldn’t read that address. Enter it here.");return;}
                to.setText(address);to.setError(null);to.setSelection(address.length());
            });
        },"SelectedEmail").start();
    }
    private void openDraft(){openDraft(null);}
    private void openDraft(String pkg){
        stopReview();
        MailDraft completed=source.complete(to.getText().toString(),subject.getText().toString(),body.getText().toString());
        if(completed==null){to.requestFocus();to.setError("Enter one email address");return;}
        if(checking || opened || isFinishing())return;
        if(chosen!=null){
            if(attachment==null){fileStatus.setText("Replace or remove the unavailable attachment.");return;}
            chooseEditor(completed,pkg);return;
        }
        if(MailComposer.open(this,completed,pkg)){opened=true;finish();}
        else Toast.makeText(this,"No email app available",Toast.LENGTH_LONG).show();
    }
    protected void onSaveInstanceState(Bundle state){
        if(chosen!=null)state.putString("chosen",chosen.toString());
        super.onSaveInstanceState(state);
    }
    private void showFile(){
        replace.setText(chosen==null?"Attach document":"Replace");
        remove.setVisibility(chosen==null?View.GONE:View.VISIBLE);
        fileStatus.setVisibility(chosen==null?View.GONE:View.VISIBLE);
        if(chosen!=null)fileStatus.setText(checking?"Checking document…":attachment==null?
            "Can’t read this file. Replace or remove it.":attachment.name+" · "+attachment.size+" bytes");
    }
    private FileLabel inspect(Uri uri){
        if(!"content".equals(uri.getScheme()))return null;
        ContentResolver resolver=getContentResolver();
        try(Cursor c=resolver.query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME,
                android.provider.OpenableColumns.SIZE},null,null,null);
            java.io.InputStream in=resolver.openInputStream(uri)){
            if(c==null || in==null || !c.moveToFirst() || c.isNull(1) || c.getLong(1)>0 && in.read()<0)return null;
            return new FileLabel(c.getString(0),resolver.getType(uri),c.getLong(1));
        }catch(Exception denied){return null;}
    }
    private void select(Uri uri){
        int ticket=++lookup;
        chosen=uri;attachment=null;checking=true;showFile();
        new Thread(()->{
            FileLabel file=inspect(uri);
            runOnUiThread(()->{
                if(isDestroyed() || isFinishing() || ticket!=lookup)return;
                checking=false;attachment=file;showFile();
            });
        }).start();
    }
    private void chooseEditor(MailDraft draft,String pkg){
        MailComposer.Editors editors=new MailComposer.Editors(this);
        java.util.List<String> packages=new java.util.ArrayList<>();
        java.util.List<String> labels=new java.util.ArrayList<>();
        for(String id:editors.labels.keySet()){
            if((pkg==null || pkg.equals(id)) && MailComposer.supportsAttachment(this,id,attachment.mime)){
                packages.add(id);labels.add(editors.labels.get(id)+" · "+id);
            }
        }
        if(labels.isEmpty()){fileStatus.setText("No email editor can attach this file. Your draft is still here.");return;}
        new android.app.AlertDialog.Builder(this).setTitle("Open with "+attachment.name+"?")
            .setItems(labels.toArray(new String[0]),(d,index)->handoffFile(draft,packages.get(index)))
            .setNegativeButton("Cancel",null).show();
    }
    private void handoffFile(MailDraft draft,String pkg){
        if(checking || opened || isFinishing())return;
        int ticket=++lookup;checking=true;
        awaitEditorFocus(draft,pkg,ticket,editorGeneration,SystemClock.elapsedRealtime()+2500);
    }
    private void awaitEditorFocus(MailDraft draft,String pkg,int ticket,int generation,long until){
        if(ticket!=lookup || isFinishing() || isDestroyed())return;
        if(generation!=editorGeneration || SystemClock.elapsedRealtime()>=until ||
                getSystemService(android.app.KeyguardManager.class).isKeyguardLocked()){
            checking=false;fileStatus.setText("Return to the draft and review again.");return;
        }
        if(!hasWindowFocus()){
            // The chooser callback precedes dismissal. Keep its approval bound to this resumed draft.
            sheet.postDelayed(()->awaitEditorFocus(draft,pkg,ticket,generation,until),80);
            return;
        }
        Uri file=chosen;
        new Thread(()->{
            FileLabel fresh=inspect(file);
            runOnUiThread(()->{
                if(isDestroyed() || isFinishing() || ticket!=lookup)return;
                checking=false;
                if(generation!=editorGeneration || !hasWindowFocus() || getSystemService(android.app.KeyguardManager.class).isKeyguardLocked()){
                    fileStatus.setText("Return to the draft and review again.");return;
                }
                if(!attachment.same(fresh)){attachment=null;showFile();return;}
                MailDraft now=source.complete(to.getText().toString(),subject.getText().toString(),body.getText().toString());
                if(now==null || !draft.to.equals(now.to) || !draft.subject.equals(now.subject) || !draft.body.equals(now.body)){
                    fileStatus.setText("Draft changed. Review it again.");return;
                }
                if(MailComposer.openWithAttachment(this,draft,attachment,file,pkg)){opened=true;finish();}
                else fileStatus.setText("Couldn’t open this file in the mail app. Draft retained.");
            });
        }).start();
    }
}
