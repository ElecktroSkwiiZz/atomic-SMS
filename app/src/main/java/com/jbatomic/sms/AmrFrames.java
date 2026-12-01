package com.jbatomic.sms;
/** AMR-NB storage header and complete frame boundary validation (RFC 4867). */
final class AmrFrames {
    private static final byte[] HEADER={35,33,65,77,82,10};
    private static final int[] SIZES={13,14,16,18,20,21,27,32,6,0,0,0,0,0,0,1};
    static boolean valid(byte[] b){if(b==null||b.length<=HEADER.length||b.length>128*1024)return false;for(int i=0;i<HEADER.length;i++)if(b[i]!=HEADER[i])return false;int count=0,speech=0,p=HEADER.length;while(p<b.length){int header=b[p]&255;if((header&0x83)!=0)return false;int ft=(header>>3)&15,n=SIZES[ft];if(n==0||n>b.length-p)return false;if(ft<=7)speech++;p+=n;count++;}return count>=10&&speech>0&&p==b.length;}
}