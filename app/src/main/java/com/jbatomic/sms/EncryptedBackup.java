package com.jbatomic.sms;
import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.util.Arrays;
final class EncryptedBackup {
    static int run(Context c,Uri uri,char[] password,boolean export)throws Exception{
        if(export){ByteArrayOutputStream bytes=new ByteArrayOutputStream();OutputStream bounded=new OutputStream(){public void write(int v)throws IOException{if(bytes.size()>=BackupCrypto.LIMIT)throw new IOException("Backup too large");bytes.write(v);}public void write(byte[] b,int off,int len)throws IOException{if(len>BackupCrypto.LIMIT-bytes.size())throw new IOException("Backup too large");bytes.write(b,off,len);}};int count=Backup.exportSms(c,bounded);byte[] plain=bytes.toByteArray();try{byte[] sealed=BackupCrypto.seal(plain,password);try(OutputStream out=c.getContentResolver().openOutputStream(uri,"wt")){if(out==null)throw new IOException();out.write(sealed);}return count;}finally{Arrays.fill(plain,(byte)0);bytes.reset();}}
        byte[] sealed;try(InputStream in=c.getContentResolver().openInputStream(uri)){if(in==null)throw new IOException();sealed=BoundedInput.read(in,BackupCrypto.LIMIT+50);}
        byte[] plain=BackupCrypto.open(sealed,password);try{return Backup.importSms(c,plain);}finally{Arrays.fill(plain,(byte)0);}
    }
}