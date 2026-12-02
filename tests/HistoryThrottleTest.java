package com.jbatomic.sms;
public final class HistoryThrottleTest {
    private static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        HistoryThrottle t=new HistoryThrottle();check(t.snapshot(0));check(!t.snapshot(50));check(!t.heartbeat(999));check(t.heartbeat(1000));check(!t.heartbeat(1001));check(t.snapshot(1500));check(t.snapshot(3000));check(t.snapshot(4500));check(t.snapshot(6000));check(t.snapshot(7500));check(!t.snapshot(9000));check(t.heartbeat(9000));check(t.heartbeat(10000));
        HistoryThrottle noPartial=new HistoryThrottle();check(noPartial.heartbeat(0));check(!noPartial.heartbeat(50));check(noPartial.heartbeat(1000));
        System.out.println("History snapshot throttling tests passed");
    }
}