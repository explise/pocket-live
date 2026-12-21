package com.pocketharness.live;
import android.widget.EditText;
import android.Manifest;
import android.content.pm.PackageManager;

abstract class VoiceReview extends ReviewPage {
    private Speech speech;
    abstract void command(String text);
    void controls(String example){
        EditText input=field(example,"");
        action("Apply edit",()->{stop();command(input.getText().toString());input.setText("");});
        action("Edit by voice",()->{
            if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},71);return;
            }
            listen();
        });
    }
    @Override public void onRequestPermissionsResult(int id,String[] permissions,int[] results){
        super.onRequestPermissionsResult(id,permissions,results);
        if(id==71 && active() && results.length>0 && results[0]==PackageManager.PERMISSION_GRANTED)listen();
    }
    private void listen(){
        stop();
        speech=new Speech(this,new Speech.Listener(){
            final int turn=++generation;
            boolean current(){return turn==generation && active();}
            public void status(String s){if(current())status.setText(s);}
            public void partial(String s){status(s);}
            public void done(String s){if(current()){stop();command(s);}}
            public void failed(String s){if(current()){stop();status.setText(s);}}
        });
        speech.start();
    }
    private int generation;
    void stop(){generation++;if(speech!=null)speech.cancel();speech=null;}
    @Override protected void onPause(){stop();super.onPause();}
}
