package com.jbatomic.sms;
import android.app.job.*;
import android.content.*;
import android.telephony.SubscriptionInfo;
import org.json.JSONObject;
import java.util.*;

final class ScheduledStore {
    private static final String P="scheduled_sms";
    static final class Entry {
        final int id,sub;final String address,body,state;final long when;
        Entry(int id,int sub,String address,String body,long when,String state){this.id=id;this.sub=sub;this.address=address;this.body=body;this.when=when;this.state=state;}
        Entry with(String state){return new Entry(id,sub,address,body,when,state);}
    }
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences(P,0);}
    private static String key(int id){return "sms_"+id;}
    private static Entry get(Context c,int id){try{String raw=prefs(c).getString(key(id),null);if(raw==null)return null;JSONObject j=new JSONObject(raw);return new Entry(id,j.getInt("sub"),j.getString("address"),j.getString("body"),j.getLong("when"),j.getString("state"));}catch(Exception e){return null;}}
    private static boolean save(Context c,Entry e){try{JSONObject j=new JSONObject();j.put("sub",e.sub);j.put("address",e.address);j.put("body",e.body);j.put("when",e.when);j.put("state",e.state);return prefs(c).edit().putString(key(e.id),j.toString()).commit();}catch(Exception ex){return false;}}
    static synchronized List<Entry> entries(Context c){List<Entry> list=new ArrayList<>();for(String k:prefs(c).getAll().keySet())if(k.startsWith("sms_"))try{Entry e=get(c,Integer.parseInt(k.substring(4)));if(e!=null)list.add(e);}catch(RuntimeException ignored){}list.sort(Comparator.comparingLong(e->e.when));return list;}
    static synchronized void add(Context c,String address,String body,int sub,long when)throws Exception{
        if(when<=System.currentTimeMillis()||body.trim().isEmpty()||!address.matches("[+0-9 ()-]+"))throw new IllegalArgumentException();
        JobScheduler jobs=c.getSystemService(JobScheduler.class);if(jobs==null)throw new IllegalStateException();
        List<Entry> items=entries(c);int pending=0;for(Entry e:items)if(e.state.equals("pending")||e.state.equals("sending"))pending++;if(pending>=40||items.size()>=200)throw new IllegalStateException("Scheduled list full");
        int id=prefs(c).getInt("next",8000);while(get(c,id)!=null||jobs.getPendingJob(id)!=null){id++;if(id<8000)throw new IllegalStateException();}
        Entry entry=new Entry(id,sub,address,body,when,"pending");if(!save(c,entry))throw new IllegalStateException("Cannot save");
        prefs(c).edit().putInt("next",id+1).apply();
        try{if(jobs.schedule(job(c,entry))!=JobScheduler.RESULT_SUCCESS)throw new IllegalStateException("Cannot schedule");}
        catch(RuntimeException e){prefs(c).edit().remove(key(id)).commit();throw e;}
    }
    private static JobInfo job(Context c,Entry e){long delay=Math.max(0,e.when-System.currentTimeMillis());return new JobInfo.Builder(e.id,new ComponentName(c,ScheduledSmsJob.class)).setMinimumLatency(delay).setPersisted(true).build();}
    static synchronized void edit(Context c,int id,String body,long when)throws Exception{Entry old=get(c,id);if(old==null||!"pending".equals(old.state)||body.trim().isEmpty()||when<=System.currentTimeMillis())throw new IllegalArgumentException();JobScheduler jobs=c.getSystemService(JobScheduler.class);if(jobs==null)throw new IllegalStateException();Entry next=new Entry(id,old.sub,old.address,body,when,"pending");if(!save(c,next))throw new IllegalStateException();try{if(jobs.schedule(job(c,next))!=JobScheduler.RESULT_SUCCESS)throw new IllegalStateException();}catch(RuntimeException e){save(c,old);throw e;}}
    static synchronized boolean cancel(Context c,int id){Entry e=get(c,id);if(e==null||!e.state.equals("pending"))return false;if(!prefs(c).edit().remove(key(id)).commit())return false;JobScheduler jobs=c.getSystemService(JobScheduler.class);if(jobs!=null)jobs.cancel(id);return true;}
    static synchronized void removeFinished(Context c,int id){Entry e=get(c,id);if(e!=null&&!e.state.equals("pending")&&!e.state.equals("sending"))prefs(c).edit().remove(key(id)).apply();}
    static synchronized Entry claim(Context c,int id){Entry e=get(c,id);if(e==null||!e.state.equals("pending")||System.currentTimeMillis()<e.when)return null;return save(c,e.with("sending"))?e:null;}
    static synchronized boolean pending(Context c,int id){Entry e=get(c,id);return e!=null&&"pending".equals(e.state);}
    static synchronized void finish(Context c,int id,String state){Entry e=get(c,id);if(e!=null&&e.state.equals("sending"))save(c,e.with(state));}
    static String label(String state){switch(state){case "pending":return Ui.t("En attente","Pending");case "sending":return Ui.t("Envoi commencé · vérifier l’historique","Sending started · check history");case "requested":return Ui.t("Transmis au système · vérifier les SMS envoyés","Submitted to system · check sent SMS");default:return Ui.t("Échec · non renvoyé automatiquement","Failed · not automatically retried");}}
}
