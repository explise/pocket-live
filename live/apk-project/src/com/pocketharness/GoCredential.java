package com.pocketharness.live;

import android.content.SharedPreferences;
import android.security.keystore.*;
import android.util.Base64;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Provider-scoped encrypted credentials. Each saved key is AES-GCM sealed with
 * an AndroidKeyStore key and bound by AAD to its provider slot, so ciphertext
 * from one slot cannot be decrypted for the other provider. Only the encrypted
 * blob goes into private preferences. No key material is ever logged.
 */
final class GoCredential {
    static final String BASE="https://opencode.ai/inference/go/v1";
    static final String MODEL="deepseek-v4.1-flash-fast";
    static final String SLOT="opencode_go_encrypted";
    static final String DIRECT_SLOT="deepseek_encrypted";
    static final String DIRECT_BASE="https://api.deepseek.com";
    static final String DIRECT_MODEL="deepseek-flash";
    private static final String ALIAS="pocket-live-go-v1";
    private static final String V2="v2.";

    private GoCredential() {}

    static boolean direct(SharedPreferences prefs){return prefs.getBoolean("direct_deepseek",false);}
    static String slot(boolean direct){return direct?DIRECT_SLOT:SLOT;}
    static String model(boolean direct){return direct?DIRECT_MODEL:MODEL;}
    static String base(boolean direct){return direct?DIRECT_BASE:BASE;}

    /** Immutable provider selection captured when a request begins. */
    static final class Binding {
        final boolean direct;
        final String provider, model, base, slot, endpoint;
        final long consentRevision;

        Binding(boolean direct, long consentRevision) {
            this.direct=direct;
            this.provider=direct?"direct":"go";
            this.model=model(direct);
            this.base=base(direct);
            this.slot=slot(direct);
            this.endpoint=base+"/chat/completions";
            this.consentRevision=consentRevision;
        }
    }

    static long revision(SharedPreferences prefs){return prefs.getLong("provider_revision",0L);}
    static long nextRevision(SharedPreferences prefs){return revision(prefs)+1;}

    /** Returns a binding only when the selected provider is enabled and has a stored key. */
    static Binding binding(SharedPreferences prefs){
        if(!prefs.getBoolean("hybrid_enabled",false))return null;
        boolean d=direct(prefs);
        if(!prefs.contains(slot(d)))return null;
        return new Binding(d,revision(prefs));
    }

    /** Rechecked before connecting, before writing and after the response returns. */
    static boolean current(SharedPreferences prefs,Binding binding){
        return binding!=null && prefs.getBoolean("hybrid_enabled",false)
            && direct(prefs)==binding.direct && revision(prefs)==binding.consentRevision
            && prefs.contains(binding.slot) && binding.slot.equals(slot(binding.direct));
    }

    private static KeyStore store() throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        return ks;
    }

    private static SecretKey key(KeyStore ks) throws Exception {
        if (!ks.containsAlias(ALIAS)) {
            KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
            gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
            gen.generateKey();
        }
        return (SecretKey)ks.getKey(ALIAS,null);
    }

    private static boolean plausible(byte[] value){
        if(value==null || value.length<8 || value.length>512)return false;
        for(byte b:value)if(b<0x21 || b>0x7e)return false;
        return true;
    }

    private static String seal(SecretKey key,String slot,byte[] value) throws Exception {
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE,key);
        c.updateAAD(slot.getBytes(StandardCharsets.US_ASCII));
        byte[] ciphertext=c.doFinal(value);
        return V2+Base64.encodeToString(c.getIV(),Base64.NO_WRAP)+"."+
            Base64.encodeToString(ciphertext,Base64.NO_WRAP);
    }

    static void save(SharedPreferences prefs,byte[] value) throws Exception {
        save(prefs,value,direct(prefs));
    }

    static void save(SharedPreferences prefs,byte[] value,boolean direct) throws Exception {
        if(!plausible(value))throw new IllegalArgumentException("Key format");
        String target=slot(direct);
        String blob=seal(key(store()),target,value);
        if (!prefs.edit().putString(target,blob).remove("ai_key").commit())
            throw new IOException("Could not save provider settings");
    }

    /** Rejects v2 ciphertext sealed for a different provider slot through GCM AAD. */
    private static byte[] open(SharedPreferences prefs,String target,String blob) throws Exception {
        KeyStore ks=store();
        if(!ks.containsAlias(ALIAS))throw new SecurityException("No credential key");
        SecretKey key=key(ks);
        if(blob==null || blob.isEmpty() || blob.length()>4096)throw new SecurityException("Missing key");
        if(blob.startsWith(V2)){
            String[] fields=blob.split("\\.",-1);
            if(fields.length!=3 || !fields[0].equals("v2"))throw new SecurityException("Key format");
            byte[] iv=Base64.decode(fields[1],Base64.NO_WRAP);
            byte[] seal=Base64.decode(fields[2],Base64.NO_WRAP);
            if(iv.length!=12 || seal.length<17)throw new SecurityException("Key format");
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,iv));
            c.updateAAD(target.getBytes(StandardCharsets.US_ASCII));
            try{return c.doFinal(seal);}catch(AEADBadTagException wrongSlot){throw new SecurityException("Key slot mismatch");}
        }
        // Legacy blobs saved before v2 carried no AAD. They are only accepted from
        // their own slot and are immediately migrated in place; the key is kept.
        String[] fields=blob.split("\\.",-1);
        if(fields.length!=2)throw new SecurityException("Key format");
        byte[] iv=Base64.decode(fields[0],Base64.NO_WRAP);
        byte[] seal=Base64.decode(fields[1],Base64.NO_WRAP);
        if(iv.length!=12 || seal.length<17)throw new SecurityException("Key format");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,iv));
        byte[] plain=c.doFinal(seal);
        if(!plausible(plain)){Arrays.fill(plain,(byte)0);throw new SecurityException("Key format");}
        if(!prefs.edit().putString(target,seal(key,target,plain)).commit()){
            Arrays.fill(plain,(byte)0);throw new IOException("Could not migrate provider settings");
        }
        return plain;
    }

    static void authorize(java.net.HttpURLConnection conn,SharedPreferences prefs) throws Exception {
        Binding binding=binding(prefs);
        if(binding==null)throw new SecurityException("Provider disabled");
        authorize(conn,prefs,binding);
    }

    static void authorize(java.net.HttpURLConnection conn,SharedPreferences prefs,Binding binding) throws Exception {
        conn.setInstanceFollowRedirects(false);
        if(binding==null || !current(prefs,binding) || conn.getURL()==null
            || !"https".equals(conn.getURL().getProtocol())
            || !conn.getURL().toExternalForm().equals(binding.endpoint))
            throw new SecurityException("Provider binding changed");
        String blob=prefs.getString(binding.slot,"");
        byte[] value=open(prefs,binding.slot,blob);
        try{
            if(!plausible(value))throw new SecurityException("Key format");
            conn.setRequestProperty("Authorization","Bearer "+new String(value,StandardCharsets.US_ASCII));
        }finally{Arrays.fill(value,(byte)0);}
        if(!current(prefs,binding))throw new SecurityException("Provider binding changed");
    }
}
