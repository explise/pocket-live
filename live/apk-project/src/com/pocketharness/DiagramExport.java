package com.pocketharness.live;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore.Downloads;
import java.io.*;
import java.util.Arrays;

final class DiagramExport {
    static boolean requested(String line){
        return Sketch.words(line).matches("(?:please )?(?:export (?:this |the |my )?diagram(?: to downloads| as excalidraw)?|save (?:this |the |my )diagram to downloads|export as excalidraw)");
    }

    // Only called on API 29+. Publish a new file after checking its contents.
    static String save(ContentResolver resolver,String title,Sketch graph)throws Exception{
        byte[] data=ExcalidrawScene.bytes(graph);
        String name=title.replaceAll("[^a-zA-Z0-9 _-]"," ").replaceAll(" +"," ").trim();
        if(name.isEmpty())name="Pocket diagram";
        ContentValues values=new ContentValues();
        values.put(Downloads.DISPLAY_NAME,name.substring(0,Math.min(64,name.length()))+".excalidraw");
        values.put(Downloads.MIME_TYPE,"application/octet-stream");
        values.put(Downloads.IS_PENDING,1);
        Uri uri=resolver.insert(Downloads.EXTERNAL_CONTENT_URI,values);
        if(uri==null)throw new IOException("Downloads unavailable");
        try{
            try(OutputStream out=resolver.openOutputStream(uri)){out.write(data);}
            try(DataInputStream in=new DataInputStream(resolver.openInputStream(uri))){
                byte[] copy=new byte[data.length];in.readFully(copy);
                if(in.read()!=-1 || !Arrays.equals(copy,data))throw new IOException("Incomplete export");
            }
            try(Cursor c=resolver.query(uri,new String[]{Downloads.DISPLAY_NAME},null,null,null)){
                if(c==null || !c.moveToFirst())throw new IOException("Missing file");
                name=c.getString(0);
                if(!name.endsWith(".excalidraw"))throw new IOException("Unexpected extension");
            }
            values.clear();values.put(Downloads.IS_PENDING,0);
            if(resolver.update(uri,values,null,null)!=1)throw new IOException("Could not publish");
            return name;
        }catch(Exception failed){
            resolver.delete(uri,null,null);throw failed;
        }
    }
}
