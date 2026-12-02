package com.jbatomic.sms;
import android.content.*;
import java.util.*;
public final class ArchiveIncomingTest {
    private static final class Memory extends Context implements SharedPreferences {
        final Map<String,Boolean> values=new HashMap<>();
        boolean fail=false;int writes=0;
        public SharedPreferences getSharedPreferences(String name,int mode){if(!"archived_threads".equals(name))throw new AssertionError("Unexpected store");return this;}
        public boolean getBoolean(String key,boolean fallback){return values.getOrDefault(key,fallback);}
        public Editor edit(){return new Editor(){final Map<String,Boolean> changes=new HashMap<>();public Editor putBoolean(String key,boolean value){changes.put(key,value);return this;}public Editor remove(String key){changes.put(key,null);return this;}public boolean commit(){writes++;if(fail)return false;for(Map.Entry<String,Boolean> e:changes.entrySet()){if(e.getValue()==null)values.remove(e.getKey());else values.put(e.getKey(),e.getValue());}return true;}public void apply(){commit();}};}
    }
    static void check(boolean value,String reason){if(!value)throw new AssertionError(reason);}
    public static void main(String[] args){
        Memory c=new Memory();String a="06 00 00 00 01",b="06 00 00 00 02";
        ArchiveStore.set(c,a,1,true);ArchiveStore.set(c,a,2,true);ArchiveStore.set(c,b,1,true);
        check(ArchiveStore.onIncoming(c,"+33600000001",1),"incoming persists");
        check(!ArchiveStore.contains(c,a,1),"incoming unarchives equivalent address");
        check(ArchiveStore.contains(c,a,2),"other SIM preserved");
        check(ArchiveStore.contains(c,b,1),"other contact preserved");
        int writes=c.writes;check(ArchiveStore.onIncoming(c,a,1)&&writes==c.writes,"already visible is a no-op");
        check(ArchiveStore.onIncoming(c,a,-1)&&ArchiveStore.contains(c,a,2),"unknown SIM cannot wake a known SIM");
        ArchiveStore.set(c,a,-1,true);check(ArchiveStore.onIncoming(c,a,-1)&&!ArchiveStore.contains(c,a,-1),"exact unknown SIM entry");
        ArchiveStore.set(c,a,1,true);check(ArchiveStore.contains(c,a,1),"manual rearchive persists without new arrival");
        c.fail=true;check(!ArchiveStore.onIncoming(c,a,1)&&ArchiveStore.contains(c,a,1),"write failure reported");
        c.fail=false;check(ArchiveStore.onIncoming(c,a,1)&&!ArchiveStore.contains(c,a,1),"later incoming wakes again");
        ArchiveStore.set(c,"?",1,true);check(ArchiveStore.onIncoming(c,"?",1)&&ArchiveStore.contains(c,"?",1),"unidentified sender not guessed");
        System.out.println("Archive incoming regression tests passed");
    }
}