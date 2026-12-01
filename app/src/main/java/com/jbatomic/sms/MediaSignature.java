package com.jbatomic.sms;
final class MediaSignature {
    private MediaSignature(){}
    private static boolean bytes(byte[] b,int n,int off,int... values){if(b==null||n<off+values.length||b.length<off+values.length)return false;for(int i=0;i<values.length;i++)if((b[off+i]&255)!=values[i])return false;return true;}
    static boolean matches(String mime,byte[] b,int n){
        if("image/gif".equals(mime))return bytes(b,n,0,71,73,70,56,55,97)||bytes(b,n,0,71,73,70,56,57,97);
        if("image/png".equals(mime))return bytes(b,n,0,137,80,78,71,13,10,26,10);
        if("image/jpeg".equals(mime))return bytes(b,n,0,255,216,255);
        if("image/webp".equals(mime))return bytes(b,n,0,82,73,70,70)&&bytes(b,n,8,87,69,66,80);
        return false;
    }
}