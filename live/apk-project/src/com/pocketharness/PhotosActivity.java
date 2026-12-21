package com.pocketharness.live;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.widget.*;
import java.io.*;
import java.util.*;

public final class PhotosActivity extends VoiceReview {
    private ArrayList<String> photos;
    private volatile int generation;
    private int shown;
    private static final java.util.concurrent.ExecutorService PREVIEWS=
        java.util.concurrent.Executors.newSingleThreadExecutor();
    private boolean foreground,checking;
    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        if(locked()){finish();return;}
        if(saved!=null)photos=saved.getStringArrayList("selection");
        if(photos==null)choose("Pick two to five pictures. Check the numbered preview before sharing.");
        else render();
    }
    private void choose(String hint){
        header("Share photos",hint);
        action("Choose photos",()->{
            Intent picker=Build.VERSION.SDK_INT>=33
                ?new Intent(MediaStore.ACTION_PICK_IMAGES).putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX,5)
                :new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
            pick(picker.setType("image/*"),37);
        });
        cancelButton();
    }
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);out.putStringArrayList("selection",photos);
    }
    @Override protected void onPause(){foreground=false;super.onPause();}
    @Override protected void onDestroy(){generation++;super.onDestroy();}
    @Override protected void onResume(){super.onResume();foreground=true;}
    @Override protected void onActivityResult(int id,int result,Intent data){
        super.onActivityResult(id,result,data);
        if(id==38){finish();return;}
        if(id!=37 || result!=RESULT_OK || data==null || !active())return;
        ArrayList<String> picked=new ArrayList<>();
        ClipData clip=data.getClipData();
        if(clip!=null && clip.getItemCount()<=5)for(int i=0;i<clip.getItemCount();i++){
            Uri u=clip.getItemAt(i).getUri();
            if(u==null || !"content".equals(u.getScheme())){picked.clear();break;}
            picked.add(u.toString());
        }
        photos=PickedPhotos.select(request,picked);
        if(photos==null)choose("Check the photo numbers. Pick two to five distinct images or start again with “Share photos”.");
        else render();
    }
    private void render(){
        int token=++generation;
        shown=0;
        int count=PickedPhotos.remaining(photos).size();
        header("Review photos",count+" selected · Numbers follow picker order");
        for(int i=1;i<photos.size();i++)if(photos.get(i)!=null){
            int n=i;
            Uri uri=Uri.parse(photos.get(i));
            ImageView image=new ImageView(this);image.setContentDescription("Photo "+n);
            image.setAdjustViewBounds(true);image.setMaxHeight(style.dp(110));
            add(style.label("Photo "+n,16,Color.WHITE));add(image);
            PREVIEWS.execute(()->{
                if(token!=generation || isDestroyed())return;
                try{
                    Bitmap preview=thumbnail(uri);
                    if(preview==null)throw new IOException();
                    runOnUiThread(()->{
                        if(active() && token==generation){
                            image.setImageBitmap(preview);
                            shown++;
                            if(shown==count)share.setEnabled(true);
                        }
                    });
                }catch(Exception bad){runOnUiThread(()->{if(token==generation)missing(n);});}
            });
        }
        controls("Remove photo two");
        share=action("Open share sheet · "+count,this::check);
        share.setEnabled(false);
        cancelButton();
    }
    private TextView share;
    private Bitmap thumbnail(Uri uri)throws IOException{
        BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;
        try(InputStream stream=getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(stream,null,opts);}
        if(opts.outWidth<=0 || opts.outHeight<=0)throw new IOException();
        opts.inJustDecodeBounds=false;opts.inSampleSize=1;
        while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>480)opts.inSampleSize*=2;
        try(InputStream stream=getContentResolver().openInputStream(uri)){return BitmapFactory.decodeStream(stream,null,opts);}
    }
    void command(String text){
        if(checking)return;
        if(PickedPhotos.remaining(photos).size()<2){status.setText("Keep at least one photo or cancel.");return;}
        if(ListEdit.apply(photos,text,true)<0){status.setText("Say “Remove photo” and its number.");return;}
        render();
    }
    private void missing(int n){status.setText("Photo "+n+" is unavailable. Remove it or choose again.");}
    private void check(){
        if(checking || shown!=PickedPhotos.remaining(photos).size())return;
        stop();checking=true;
        int token=generation;
        ArrayList<String> reviewed=new ArrayList<>(photos);
        new Thread(()->{
            ArrayList<Uri> send=new ArrayList<>();
            for(int i=1;i<reviewed.size();i++)if(reviewed.get(i)!=null){
                Uri uri=Uri.parse(reviewed.get(i));
                try{
                    if(thumbnail(uri)==null)throw new IOException();
                    send.add(uri);
                }catch(Exception bad){
                    int n=i;runOnUiThread(()->{checking=false;missing(n);});return;
                }
            }
            runOnUiThread(()->{
                if(!active() || !foreground || generation!=token || send.isEmpty()){checking=false;return;}
                ClipData clip=ClipData.newRawUri("Photos",send.get(0));
                for(int i=1;i<send.size();i++)clip.addItem(new ClipData.Item(send.get(i)));
                Intent target=new Intent(send.size()==1?Intent.ACTION_SEND:Intent.ACTION_SEND_MULTIPLE).setType("image/*")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                target.setClipData(clip);
                if(send.size()==1)target.putExtra(Intent.EXTRA_STREAM,send.get(0));
                else target.putParcelableArrayListExtra(Intent.EXTRA_STREAM,send);
                // Picker access belongs to this activity until Android grants the recipient access.
                try{startActivityForResult(Intent.createChooser(target,"Share photos"),38);}
                catch(RuntimeException denied){checking=false;status.setText("Android couldn’t open the share sheet.");}
            });
        },"CheckPhotos").start();
    }
}
