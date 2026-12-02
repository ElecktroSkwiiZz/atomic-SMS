package com.jbatomic.sms;
final class MediaBounds {
    static boolean valid(int w,int h){return w>0&&h>0&&w<=16384&&h<=16384&&(long)w*h<=100_000_000L;}
    static int sample(int w,int h,int limit){if(!valid(w,h)||limit<1)throw new IllegalArgumentException("Invalid media size");int s=1;while((Math.max(w,h)+s-1)/s>limit)s*=2;return s;}
    static int[] fit(int w,int h,int limit){if(!valid(w,h)||limit<1)throw new IllegalArgumentException("Invalid media size");double scale=Math.min(1d,limit/(double)Math.max(w,h));return new int[]{Math.max(1,(int)Math.round(w*scale)),Math.max(1,(int)Math.round(h*scale))};}
}