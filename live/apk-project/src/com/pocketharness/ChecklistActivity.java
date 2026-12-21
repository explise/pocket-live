package com.pocketharness.live;
import android.content.Intent;
import android.os.Bundle;
import android.widget.EditText;
import java.util.*;

public final class ChecklistActivity extends VoiceReview {
    private final ArrayList<String> items=new ArrayList<>();
    private final ArrayList<EditText> fields=new ArrayList<>();
    private boolean approved;
    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        if(locked()){finish();return;}
        header("Review checklist","Edit a line, or say “Change item one to …” or “Remove item two”.");
        items.add(null);fields.add(null);
        for(Map.Entry<String,String> e:ListEdit.commitments(getIntent().getStringArrayListExtra("lines")).entrySet()){
            int n=items.size();
            String value=saved==null?e.getKey():saved.getString("item"+n);
            items.add(value);
            add(style.label(n+"  ·  "+e.getValue(),15,LiveStyle.MUTED));
            EditText field=field("Removed",value);
            fields.add(field);
        }
        if(items.size()==1){status.setText("Select a TODO or a line with an explicit commitment.");cancelButton();return;}
        controls("Remove item two");
        action("Save new checklist",this::save);
        cancelButton();
    }
    private void sync(){
        for(int i=1;i<items.size();i++){
            String s=fields.get(i).getText().toString().trim();
            items.set(i,s.isEmpty()?null:s);
        }
    }
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);sync();
        for(int i=1;i<items.size();i++)out.putString("item"+i,items.get(i));
    }
    void command(String text){
        sync();
        int n=ListEdit.apply(items,text,false);
        if(n<0){status.setText("Which item? Try “Remove item two”.");return;}
        fields.get(n).setText(items.get(n));
        status.setText("Item "+n+(items.get(n)==null?" removed":" updated"));
    }
    private void save(){
        if(approved)return;
        stop();sync();
        ArrayList<String> keep=new ArrayList<>();
        for(String s:items)if(s!=null)keep.add(s);
        if(keep.isEmpty()){status.setText("Add at least one item.");return;}
        approved=true;
        startActivity(new Intent(this,BoardActivity.class)
            .putExtra("mode",BoardNotes.Request.NEW_LIST.name()).putStringArrayListExtra("reviewedItems",keep)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT|Intent.FLAG_ACTIVITY_MULTIPLE_TASK|Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS));
        finish();
    }
}
