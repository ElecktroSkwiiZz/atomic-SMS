package com.jbatomic.sms;
import java.util.Arrays;
public final class MediaBoundsTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){check(MediaBounds.sample(4000,3000,640)==8);check(MediaBounds.sample(640,320,640)==1);check(Arrays.equals(MediaBounds.fit(4000,2000,2048),new int[]{2048,1024}));check(Arrays.equals(MediaBounds.fit(20,40,2048),new int[]{20,40}));check(!MediaBounds.valid(0,4));check(!MediaBounds.valid(16384,16384));System.out.println("Media bounds tests passed");}
}