package com.jbatomic.sms;
import java.io.*;
import java.util.*;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.*;
final class BackupCrypto {
    static final int LIMIT=16*1024*1024,ITERATIONS=600000;
    private static final byte[] MAGIC={65,83,77,83,1};
    private static final int HEADER=5+16+12;
    private static Cipher cipher(char[] password,byte[] header,int mode)throws GeneralSecurityException{
        byte[] salt=Arrays.copyOfRange(header,5,21),iv=Arrays.copyOfRange(header,21,33);
        PBEKeySpec spec=new PBEKeySpec(password,salt,ITERATIONS,256);byte[] key=null;
        try{key=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(mode,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,iv));c.updateAAD(header);return c;}finally{spec.clearPassword();if(key!=null)Arrays.fill(key,(byte)0);}
    }
    static byte[] seal(byte[] plaintext,char[] password)throws GeneralSecurityException,IOException{
        if(plaintext.length>LIMIT)throw new IOException("Backup too large");byte[] header=new byte[HEADER];new SecureRandom().nextBytes(header);System.arraycopy(MAGIC,0,header,0,MAGIC.length);byte[] encrypted=cipher(password,header,Cipher.ENCRYPT_MODE).doFinal(plaintext);byte[] result=Arrays.copyOf(header,header.length+encrypted.length);System.arraycopy(encrypted,0,result,header.length,encrypted.length);return result;
    }
    static byte[] open(byte[] data,char[] password)throws GeneralSecurityException,IOException{
        if(data.length<HEADER+16||data.length>LIMIT+HEADER+16||!Arrays.equals(MAGIC,Arrays.copyOf(data,5)))throw new IOException("Invalid backup");return cipher(password,Arrays.copyOf(data,HEADER),Cipher.DECRYPT_MODE).doFinal(data,HEADER,data.length-HEADER);
    }
}