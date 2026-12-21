package com.pocketharness.live;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import java.io.*;
import java.security.*;
import java.util.*;
import javax.crypto.*;

/** Serialized local operations. AndroidKeyStore and private credential-encrypted storage only. */
final class MemoryVault {
    private static final String LEGACY="pocket_local_memory_v1";
    private static final String ALIAS="pocket-live-local-memory-v2";
    private final Context context;
    private final File file;
    private final AtomicFile atomic;

    private final boolean checkpoint;
    private final String alias;

    MemoryVault(Context context) throws IOException {this(context,false);}
    static MemoryVault checkpoint(Context context)throws IOException{return new MemoryVault(context,true);}
    private MemoryVault(Context context,boolean checkpoint) throws IOException {
        this.context=context;
        this.checkpoint=checkpoint;
        alias=checkpoint?"pocket-live-paused-search-v1":ALIAS;
        File dir=context.getNoBackupFilesDir();
        if(dir==null || !dir.isDirectory())throw new IOException("No private storage");
        file=new File(dir,checkpoint?"paused-search-v1.bin":"memory-v2.bin");
        atomic=new AtomicFile(file);
    }

    static boolean needsMigration(Context context){
        return !context.getSharedPreferences(LEGACY,Context.MODE_PRIVATE).getAll().isEmpty();
    }

    private SecretKey key(boolean create) throws GeneralSecurityException,IOException {
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if(store.containsAlias(alias)) {
            Key existing=store.getKey(alias,null);
            if(existing instanceof SecretKey)return (SecretKey)existing;
            throw new KeyStoreException("Memory key unavailable");
        }
        if(!create)throw new KeyStoreException("Missing memory key");
        KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return gen.generateKey();
    }

    private boolean exists(){
        // Android 7–10 may retain an AtomicFile backup after an interrupted write.
        return file.exists() || new File(file.getPath()+".bak").exists();
    }

    private Map<String,String> decrypt(SecretKey key) throws IOException, GeneralSecurityException {
        try(FileInputStream in=atomic.openRead()){
            long size=in.getChannel().size();
            if(size<=0 || size>MemoryEnvelope.MAX_BYTES)throw new IOException("Invalid file size");
            byte[] blob=new byte[(int)size];
            new DataInputStream(in).readFully(blob);
            return MemoryEnvelope.open(key,blob);
        }
    }

    void save(Map<String,String> entries) throws IOException, GeneralSecurityException {
        if(DeviceMemory.locked(context))throw new IOException("Device locked");
        SecretKey key=key(!exists());
        byte[] blob=MemoryEnvelope.seal(key,entries);
        // Verify the generated key and record before replacing anything.
        if(!entries.equals(MemoryEnvelope.open(key,blob)))throw new IOException("Memory check failed");
        FileOutputStream stream=atomic.startWrite();
        try{
            stream.write(blob);
            stream.getFD().sync();
            atomic.finishWrite(stream);
        }catch(IOException|RuntimeException e){
            atomic.failWrite(stream);
            throw e;
        }
        if(!entries.equals(decrypt(key)))throw new IOException("Memory save incomplete");
    }

    void deleteCheckpoint()throws IOException{
        if(!checkpoint)throw new IllegalStateException();
        atomic.delete();
        if(exists())throw new IOException("Could not clear paused search");
    }

    Map<String,String> load() throws IOException, GeneralSecurityException {
        if(DeviceMemory.locked(context))throw new IOException("Device locked");
        if(checkpoint)return exists()?decrypt(key(false)):Collections.emptyMap();
        Map<String,?> legacy=context.getSharedPreferences(LEGACY,Context.MODE_PRIVATE).getAll();
        Map<String,String> entries;
        if(exists()){
            // A failed authentication or missing key never falls back to stale preferences.
            entries=decrypt(key(false));
        }else{
            entries=new TreeMap<>();
            if(legacy.isEmpty())return entries;
            for(Map.Entry<String,?> e:legacy.entrySet()){
                if(!(e.getValue() instanceof String))throw new IOException("Invalid legacy memory");
                entries.put(e.getKey(),(String)e.getValue());
            }
            save(entries);
        }
        // Both files can exist after interruption. Only the verified vault is authoritative.
        if(!legacy.isEmpty() && !context.deleteSharedPreferences(LEGACY))
            throw new IOException("Cannot finish memory migration");
        return entries;
    }
}
