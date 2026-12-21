package com.pocketharness.live;
import android.content.*;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.widget.*;
import java.util.*;
import java.util.regex.*;
import static com.pocketharness.live.RenameBatch.File;

public final class RenameActivity extends ReviewPage {
    private Uri folder;
    private RenameBatch batch;
    private volatile boolean halted;
    private boolean busy;
    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        if(locked()){finish();return;}
        if(saved!=null && saved.containsKey("batch")){
            folder=saved.getParcelable("folder");
            batch=(RenameBatch)saved.getSerializable("batch");
            review();return;
        }
        header("Rename files","Choose a folder, then select up to ten files. Access is temporary.");
        action("Choose folder",()->pick(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION),81));
        cancelButton();
    }
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);
        if(batch!=null){out.putParcelable("folder",folder);out.putSerializable("batch",batch);}
    }
    @Override protected void onPause(){halted=true;super.onPause();}
    @Override protected void onActivityResult(int id,int code,Intent data){
        super.onActivityResult(id,code,data);
        if(id!=81 || code!=RESULT_OK || data==null || data.getData()==null || !active())return;
        folder=data.getData();
        header("Checking folder","Reading names and modification dates…");
        new Thread(()->{
            try{
                List<File> files=read();
                runOnUiThread(()->{if(active())choose(files);});
            }catch(Exception e){runOnUiThread(()->{if(active()){
                status.setText("Choose a readable folder with at most 200 entries.");cancelButton();
            }});}
        },"CheckFolder").start();
    }
    private List<File> read(){
        Uri list=DocumentsContract.buildChildDocumentsUriUsingTree(folder,DocumentsContract.getTreeDocumentId(folder));
        String[] cols={Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_SIZE,Document.COLUMN_FLAGS,Document.COLUMN_MIME_TYPE};
        List<File> files=new ArrayList<>();
        int required=Document.FLAG_SUPPORTS_RENAME|Document.FLAG_SUPPORTS_WRITE;
        try(Cursor c=getContentResolver().query(list,cols,null,null,null)){
            if(c==null || c.getCount()>200 || c.getExtras().getBoolean(DocumentsContract.EXTRA_LOADING)
                || c.getExtras().containsKey(DocumentsContract.EXTRA_ERROR))throw new IllegalStateException();
            while(c.moveToNext()){
                if(c.isNull(0) || c.isNull(1) || c.getString(1).length()>255)throw new IllegalStateException();
                files.add(new File(c.getString(0),c.getString(1),c.getLong(2),c.getLong(3),
                    (c.getInt(4)&required)==required && !Document.MIME_TYPE_DIR.equals(c.getString(5))));
            }
        }
        return files;
    }
    private void choose(List<File> files){
        header("Select files","Choose the order below. Files with equal dates keep selection order.");
        List<File> picked=new ArrayList<>();
        Matcher m=Pattern.compile("(?i)starting with (.+?) 01[.!]?$").matcher(request);
        EditText prefix=field("Name prefix",m.find()?m.group(1):"");
        for(File f:files)if(f.writable){
            CheckBox box=new CheckBox(this);box.setText(f.name);box.setTextColor(Color.WHITE);
            box.setOnCheckedChangeListener((v,on)->{
                if(!on)picked.remove(f);
                else if(picked.size()<10)picked.add(f);
                else{box.setChecked(false);status.setText("Choose at most ten files.");}
            });
            add(box);
        }
        action("Preview in date order · oldest first",()->preview(prefix,picked,files,true));
        action("Preview in selection order",()->preview(prefix,picked,files,false));
        cancelButton();
    }
    private void preview(EditText prefix,List<File> picked,List<File> all,boolean byDate){
        try{batch=new RenameBatch(prefix.getText().toString().trim(),picked,all,byDate);review();}
        catch(IllegalArgumentException e){status.setText(e.getMessage());}
    }
    private void review(){
        header("Review names",batch.report());
        if(batch.next()!=null)action("Approve pending renames",this::apply);
        action("Close",this::finish);
    }
    private void apply(){
        if(busy || batch.next()==null)return;
        busy=true;halted=false;
        header("Renaming files",batch.report());
        action("Stop after current file",()->halted=true);
        new Thread(()->{
            String message="";
            try{
                List<File> current=read();
                for(RenameBatch.Step s:batch.steps)if(s.state.equals("Pending"))s.check(current);
                RenameBatch.Step s;
                while(!halted && (s=batch.next())!=null){
                    s.check(read());
                    Uri before=DocumentsContract.buildDocumentUriUsingTree(folder,s.source.id);
                    if(halted || !active())break;
                    s.state="Check in Files";
                    Uri after=DocumentsContract.renameDocument(getContentResolver(),before,s.target);
                    if(after==null)throw new IllegalStateException();
                    for(File f:read())if(f.id.equals(DocumentsContract.getDocumentId(after)) &&
                        f.name.equals(s.target) && f.size==s.source.size)s.state="Changed";
                    if(!s.state.equals("Changed"))throw new IllegalStateException();
                }
            }catch(Exception e){message="Stopped. Check folder access and names in Files.\n";}
            final String note=message;
            runOnUiThread(()->{busy=false;if(!isDestroyed() && !isFinishing()){review();status.setText(note+batch.report());}});
        },"RenameDocuments").start();
    }
}
