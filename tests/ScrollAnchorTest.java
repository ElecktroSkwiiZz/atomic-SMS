package com.jbatomic.sms;
import java.util.*;
public final class ScrollAnchorTest{
    public static void main(String[] args){ScrollAnchor a=new ScrollAnchor("b",1,-12);if(a.resolve(Arrays.asList("new","a","b","c"))!=2)throw new AssertionError("insert");if(a.resolve(Arrays.asList("a","c"))!=1)throw new AssertionError("deleted");if(a.resolve(Collections.singletonList("a"))!=0)throw new AssertionError("clamp");if(a.offset!=-12)throw new AssertionError("offset");System.out.println("Scroll anchor tests passed");}
}