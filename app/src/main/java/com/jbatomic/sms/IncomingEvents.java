package com.jbatomic.sms;
import android.net.Uri;
import java.util.concurrent.CopyOnWriteArrayList;
/** Process-local signal: no exported receiver or message content in broadcasts. */
final class IncomingEvents {
    interface Listener {void arrived(Uri row);}
    private static final CopyOnWriteArrayList<Listener> LISTENERS=new CopyOnWriteArrayList<>();
    static void add(Listener l){LISTENERS.addIfAbsent(l);}
    static void remove(Listener l){LISTENERS.remove(l);}
    static void publish(Uri row){for(Listener l:LISTENERS)try{l.arrived(row);}catch(RuntimeException ignored){}}
}