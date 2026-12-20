package com.pocketharness.live;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.*;

/** JVM coverage uses ephemeral provider-generated keys. Android uses its Keystore provider. */
public final class MemoryEnvelopeTest {
    private static void reject(SecretKey key,byte[] bytes)throws Exception{
        try{
            MemoryEnvelope.open(key,bytes);
            throw new AssertionError("Invalid envelope accepted");
        }catch(IOException|GeneralSecurityException expected){}
    }

    public static void main(String[] args)throws Exception{
        KeyGenerator generator=KeyGenerator.getInstance("AES");
        generator.init(256);
        SecretKey key=generator.generateKey();
        Map<String,String> entries=new TreeMap<>();
        entries.put("synthetic project","Northstar example");
        entries.put("note 1","Launch at 08:15 · café · 東京 🏡");
        byte[] first=MemoryEnvelope.seal(key,entries);
        byte[] second=MemoryEnvelope.seal(key,entries);
        assert !Arrays.equals(first,second);
        String disk=new String(first,StandardCharsets.ISO_8859_1);
        assert !disk.contains("synthetic project") && !disk.contains("Northstar example");
        assert entries.equals(MemoryEnvelope.open(key,first));
        assert entries.equals(MemoryEnvelope.open(key,second));
        reject(generator.generateKey(),first);
        reject(key,Arrays.copyOf(first,first.length-1));
        reject(key,new byte[MemoryEnvelope.MAX_BYTES+1]);
        for(int i:new int[]{0,12,first.length-1}){
            byte[] changed=first.clone();changed[i]^=1;
            reject(key,changed);
        }
        assert MemoryEnvelope.open(key,MemoryEnvelope.seal(key,Collections.emptyMap())).isEmpty();
        entries.clear();
        char[] full=new char[MemoryBook.MAX];Arrays.fill(full,'語');
        for(int i=0;i<MemoryBook.LIMIT;i++)entries.put("note "+(i+1),new String(full));
        assert entries.equals(MemoryEnvelope.open(key,MemoryEnvelope.seal(key,entries)));
        entries.put("extra","value");
        try{MemoryEnvelope.seal(key,entries);throw new AssertionError("Over-capacity memory accepted");}
        catch(IOException expected){}
        System.out.println("Encrypted memory round-trip, limits and failure handling passed");
    }
}
