package com.jbatomic.sms;
import android.content.Context;
/** Only local presentation metadata: never writes to the telephony provider. */
final class ArchiveStore {
    private static String key(String number,int sub){return Messages.normalized(number)+"|"+sub;}
    static boolean contains(Context c,String number,int sub){return c.getSharedPreferences("archived_threads",0).getBoolean(key(number,sub),false);}
    static void set(Context c,String number,int sub,boolean archived){android.content.SharedPreferences.Editor e=c.getSharedPreferences("archived_threads",0).edit();if(archived)e.putBoolean(key(number,sub),true);else e.remove(key(number,sub));e.apply();}
}