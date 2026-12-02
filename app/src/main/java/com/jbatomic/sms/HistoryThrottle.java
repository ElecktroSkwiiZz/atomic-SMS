package com.jbatomic.sms;
/** Bound partial history copies while allowing cheap watchdog heartbeats. */
final class HistoryThrottle {
    private int copies;private long lastCopy,lastSignal;private boolean signaled;
    boolean snapshot(long now){if(copies>=6||copies>0&&now-lastCopy<1500)return false;copies++;lastCopy=now;lastSignal=now;signaled=true;return true;}
    boolean heartbeat(long now){if(signaled&&now-lastSignal<1000)return false;lastSignal=now;signaled=true;return true;}
}