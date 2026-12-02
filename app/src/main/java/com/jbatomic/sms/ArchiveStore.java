package com.jbatomic.sms;
import android.content.Context;
/** Only local presentation metadata: never writes to the telephony provider. */
final class ArchiveStore {
    private static String key(String number,int sub){return Messages.normalized(number)+"|"+sub;}
    static boolean contains(Context c,String number,int sub){return c.getSharedPreferences("archived_threads",0).getBoolean(key(number,sub),false);}
    static synchronized boolean setKeys(Context c,java.util.Set<String> keys,boolean archived){android.content.SharedPreferences.Editor e=c.getSharedPreferences("archived_threads",0).edit();for(String key:keys){if(archived)e.putBoolean(key,true);else e.remove(key);}return e.commit();}
    /** A newly persisted incoming message wakes only its own address/subscription.
     * Never infer a different SIM, never scan old unread messages, never change the provider. */
    static boolean onIncoming(Context c,String number,int sub){
        String identity=Messages.normalized(number);
        if(identity.isEmpty()||"?".equals(identity)||sub< -1)return true;
        Messages.migrateIdentityPreferences(c);
        synchronized(ArchiveStore.class){
            android.content.SharedPreferences p=c.getSharedPreferences("archived_threads",0);
            String key=identity+"|"+sub;
            if(!p.getBoolean(key,false))return true;
            return p.edit().remove(key).commit();
        }
    }
    static synchronized void set(Context c,String number,int sub,boolean archived){android.content.SharedPreferences.Editor e=c.getSharedPreferences("archived_threads",0).edit();if(archived)e.putBoolean(key(number,sub),true);else e.remove(key(number,sub));e.apply();}
}