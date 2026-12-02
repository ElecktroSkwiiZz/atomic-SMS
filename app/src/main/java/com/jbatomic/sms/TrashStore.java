package com.jbatomic.sms;
import android.content.*;
import android.app.job.*;
import android.database.Cursor;
import android.net.Uri;
import java.util.*;
final class TrashStore {
    private static final int JOB=7021;
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("trash_items",0);}
    private static String key(Messages.Item m){return (m.mms?"m":"s")+":"+m.id+":"+(m.mms?m.date/1000:m.date);}
    static boolean contains(Context c,Messages.Item m){return prefs(c).contains(key(m));}
    static Set<String> snapshot(Context c){return new HashSet<>(prefs(c).getAll().keySet());}
    static boolean contains(Set<String> keys,Messages.Item m){return keys.contains(key(m));}
    static synchronized void move(Context c,List<Messages.Item> items){SharedPreferences p=prefs(c);SharedPreferences.Editor e=p.edit();long now=System.currentTimeMillis();for(Messages.Item m:items)if(!p.contains(key(m)))e.putLong(key(m),now);e.apply();}
    static synchronized void restore(Context c,List<Messages.Item> items){SharedPreferences.Editor e=prefs(c).edit();for(Messages.Item m:items)e.remove(key(m));e.apply();}
    static int days(Context c){return c.getSharedPreferences("trash_settings",0).getInt("days",0);}
    static String retentionLabel(Context c){int n=days(c);return n==0?Ui.t("Jamais","Never"):n+" "+Ui.t("jours","days");}
    static synchronized void setDays(Context c,int days){if(days!=0&&days!=7&&days!=15&&days!=30&&days!=60&&days!=90)return;c.getSharedPreferences("trash_settings",0).edit().putInt("days",days).apply();schedule(c);}
    static void schedule(Context c){JobScheduler j=c.getSystemService(JobScheduler.class);if(j==null)return;if(days(c)==0){j.cancel(JOB);return;}if(j.getPendingJob(JOB)==null)j.schedule(new JobInfo.Builder(JOB,new ComponentName(c,TrashJob.class)).setPeriodic(24L*60*60*1000).setPersisted(true).build());}
    static int purgeSelected(Context c,List<Messages.Item> items){Set<String> keys=new HashSet<>();for(Messages.Item item:items)keys.add(key(item));return purge(c,keys,false);}
    static int purgeExpired(Context c){return purge(c,Collections.emptySet(),true);}
    private static int purge(Context c,Set<String> keys,boolean expired){
        if(!Messages.role(c))return 0;int n=0;
        for(String k:prefs(c).getAll().keySet()){
            if(Thread.currentThread().isInterrupted())break;
            synchronized(TrashStore.class){
                if(!Messages.role(c))break;long moved=prefs(c).getLong(k,0);if(moved<=0)continue;
                int retention=days(c);if(expired?(retention==0||System.currentTimeMillis()-moved<retention*86400000L):!keys.contains(k))continue;
                String[] bits=k.split(":");if(bits.length!=3||(!bits[0].equals("s")&&!bits[0].equals("m")))continue;
                try{long id=Long.parseLong(bits[1]),date=Long.parseLong(bits[2]);if(id<0||date<0)continue;Uri uri=ContentUris.withAppendedId(bits[0].equals("m")?Messages.MMS:Messages.SMS,id);
                    try(Cursor x=c.getContentResolver().query(uri,new String[]{"date"},null,null,null)){if(x==null)continue;if(!x.moveToFirst()||x.getLong(0)!=date){prefs(c).edit().remove(k).apply();continue;}}
                    int deleted=c.getContentResolver().delete(uri,"date=?",new String[]{Long.toString(date)});if(deleted>0){n+=deleted;prefs(c).edit().remove(k).apply();}
                }catch(RuntimeException ignored){}
            }
        }return n;
    }
}