package com.pocketharness.live;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** One authenticated record hides both labels and values. The key never enters the file. */
final class MemoryEnvelope {
    private MemoryEnvelope() {}
    private static final byte[] PURPOSE="com.pocketharness.live/local-memory/v2".getBytes(StandardCharsets.US_ASCII);
    private static final int IV_BYTES=12, TAG_BITS=128;
    static final int MAX_BYTES=64*1024;

    private static void check(String label,String value) throws IOException {
        if(label==null || label.isEmpty() || label.length()>48 || value==null ||
                value.isEmpty() || value.length()>MemoryBook.MAX) throw new IOException("Invalid entry");
    }

    static byte[] seal(SecretKey key, Map<String,String> entries) throws IOException, GeneralSecurityException {
        if(entries.size()>MemoryBook.LIMIT) throw new IOException("Too many entries");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,key);
        cipher.updateAAD(PURPOSE);
        byte[] iv=cipher.getIV();
        if(iv==null || iv.length!=IV_BYTES)throw new GeneralSecurityException("Invalid IV");
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(DataOutputStream out=new DataOutputStream(bytes)){
            out.writeInt(entries.size());
            for(Map.Entry<String,String> e:entries.entrySet()){
                check(e.getKey(),e.getValue());
                out.writeUTF(e.getKey());
                out.writeUTF(e.getValue());
            }
        }
        byte[] plain=bytes.toByteArray();
        try {
            byte[] ciphertext=cipher.doFinal(plain);
            byte[] result=Arrays.copyOf(iv,IV_BYTES+ciphertext.length);
            System.arraycopy(ciphertext,0,result,IV_BYTES,ciphertext.length);
            return result;
        } finally { Arrays.fill(plain,(byte)0); }
    }

    static Map<String,String> open(SecretKey key,byte[] envelope) throws IOException, GeneralSecurityException {
        if(envelope.length<IV_BYTES+TAG_BITS/8+4 || envelope.length>MAX_BYTES)
            throw new IOException("Invalid memory file");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(TAG_BITS,envelope,0,IV_BYTES));
        cipher.updateAAD(PURPOSE);
        byte[] plain=cipher.doFinal(envelope,IV_BYTES,envelope.length-IV_BYTES);
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(plain))){
            int count=in.readInt();
            if(count<0 || count>MemoryBook.LIMIT)throw new IOException("Invalid entry count");
            Map<String,String> result=new TreeMap<>();
            for(int i=0;i<count;i++){
                String label=in.readUTF(), value=in.readUTF();
                check(label,value);
                if(result.put(label,value)!=null)throw new IOException("Duplicate entry");
            }
            if(in.read()!=-1)throw new IOException("Unexpected memory data");
            return result;
        } finally { Arrays.fill(plain,(byte)0); }
    }
}
