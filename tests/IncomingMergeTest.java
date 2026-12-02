package com.jbatomic.sms;
import java.util.*;
public final class IncomingMergeTest {
    record Row(long id,boolean mms,String body){}
    static long key(Row r){return r.id()*2+(r.mms()?1:0);}
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){Row old=new Row(1,false,"same"),first=new Row(2,false,"same"),second=new Row(3,false,"same"),mms=new Row(2,true,"same");
        check(IncomingMerge.missing(List.of(old),List.of(first,second,mms,first),IncomingMergeTest::key).equals(List.of(first,second,mms)));
        check(IncomingMerge.missing(List.of(old,first),List.of(first,second,mms),IncomingMergeTest::key).equals(List.of(second,mms)));
        check(IncomingMerge.missing(List.of(old,first,second,mms),List.of(first,second,mms),IncomingMergeTest::key).isEmpty());
        System.out.println("Incoming history merge tests passed");
    }
}