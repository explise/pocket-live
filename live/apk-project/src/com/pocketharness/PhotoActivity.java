package com.pocketharness.live;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.widget.*;
import java.io.*;

/** A selected image is previewed before the single explicit provider request. */
public final class PhotoActivity extends ReviewPage {
    private String label;
    private volatile VisualGateway.PhotoTransport transport;
    private boolean readingPhoto;
    private volatile int revision;
    private volatile boolean foreground;
    protected void onCreate(Bundle saved){
        super.onCreate(saved);
        label=PhotoField.requested(request);
        if(label==null){finish();return;}
        header("Read "+label,"Only the photo you pick will be previewed.");
        if(Build.VERSION.SDK_INT<34)status.setText("Photo reading needs Android 14 or newer.");
        else action("Choose photo",()->pick(new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*"),2));
        cancelButton();
    }
    protected void onResume(){super.onResume();foreground=true;}
    protected void onPause(){
        foreground=false;
        if(readingPhoto){readingPhoto=false;revision++;if(transport!=null)transport.cancel();transport=null;status.setText("Reading cancelled.");}
        super.onPause();
    }
    protected void onActivityResult(int code,int result,Intent i){
        super.onActivityResult(code,result,i);
        if(code!=2 || result!=RESULT_OK || i==null || i.getData()==null || Build.VERSION.SDK_INT<34)return;
        Uri uri=i.getData();int token=++revision;
        new Thread(()->{
            try{
                Bitmap photo=ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(),uri),(decoder,info,src)->{
                    int w=info.getSize().getWidth(),h=info.getSize().getHeight();
                    double scale=Math.min(1,1400.0/Math.max(w,h));
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    decoder.setTargetSize(Math.max(1,(int)(w*scale)),Math.max(1,(int)(h*scale)));
                });
                runOnUiThread(()->{if(active() && token==revision)preview(photo);});
            }catch(Exception bad){runOnUiThread(()->status.setText("Can’t open that image."));}
        }).start();
    }
    private ImageView image(Bitmap b){
        ImageView view=new ImageView(this);view.setAdjustViewBounds(true);
        view.setContentDescription("Selected photo");view.setImageBitmap(b);add(view);return view;
    }
    private void preview(Bitmap photo){
        GoCredential.Binding target=GoCredential.binding(Hybrid.prefs(this));
        header("Read "+label,"Image sharing is off. You can enter the value yourself.");
        image(photo);
        if(target!=null && Hybrid.imagesAllowed(this)){
            String name=Hybrid.providerName(target.direct);
            status.setText("Send this resized photo to "+name+" for one reading?");
            action("Read with "+name,()->{
                if(readingPhoto || !Hybrid.imagesAllowed(this) || !GoCredential.current(Hybrid.prefs(this),target))return;
                readingPhoto=true;status.setText("Reading "+label+"…");
                final int token=++revision;
                new Thread(()->{
                    PhotoField.Reading reading=null;
                    try{
                        ByteArrayOutputStream jpeg=new ByteArrayOutputStream();
                        if(!photo.compress(Bitmap.CompressFormat.JPEG,86,jpeg))throw new IOException();
                        VisualGateway.PhotoTransport call=new VisualGateway.PhotoTransport(this,target,jpeg.toByteArray(),
                            ()->token==revision && foreground && !locked());
                        if(token!=revision || !foreground)return;
                        transport=call;
                        reading=call.complete(label);
                    }catch(Exception failed){}
                    PhotoField.Reading answer=reading;
                    runOnUiThread(()->{
                        if(!active() || !foreground || token!=revision)return;
                        readingPhoto=false;transport=null;
                        if(!Hybrid.imagesAllowed(this) || !GoCredential.current(Hybrid.prefs(this),target)){
                            status.setText("Sharing changed. Result discarded.");return;
                        }
                        show(photo,answer);
                    });
                }).start();
            });
        }else field("Enter "+label,"");
        cancelButton();
    }
    private void show(Bitmap photo,PhotoField.Reading r){
        header(label,r==null?"No clear reading. Check the photo or type a correction.":"Check the marked area. Correct the reading below.");
        if(r!=null){
            int[] b=r.bounds;
            photo=photo.copy(Bitmap.Config.ARGB_8888,true);
            Canvas canvas=new Canvas(photo);
            Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);paint.setStyle(Paint.Style.STROKE);
            paint.setColor(0xff00866a);paint.setStrokeWidth(Math.max(3,photo.getWidth()/200f));
            canvas.drawRect(b[0]*photo.getWidth()/1000f,b[1]*photo.getHeight()/1000f,
                b[2]*photo.getWidth()/1000f,b[3]*photo.getHeight()/1000f,paint);
        }
        image(photo);
        EditText value=field("Printed value",r==null?"":r.value);
        action("Use correction",()->status.setText("Corrected locally · "+value.getText()));
        cancelButton();
    }
}
