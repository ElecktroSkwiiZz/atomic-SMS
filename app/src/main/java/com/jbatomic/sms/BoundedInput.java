package com.jbatomic.sms;
import java.io.*;
final class BoundedInput {
    private BoundedInput(){}
    static byte[] read(InputStream in,int max)throws IOException{
        if(max<0)throw new IllegalArgumentException("negative limit");
        ByteArrayOutputStream out=new ByteArrayOutputStream(Math.min(max,8192));
        byte[] buffer=new byte[8192];
        while(out.size()<max){int n=in.read(buffer,0,Math.min(buffer.length,max-out.size()));if(n<0)break;if(n==0){int b=in.read();if(b<0)break;out.write(b);}else out.write(buffer,0,n);}
        return out.toByteArray();
    }
}
