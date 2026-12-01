package com.jbatomic.sms;
import android.content.*;
import java.util.*;
final class Drafts {
    static final class Entry{final String body,subject;Entry(String b,String s){body=b;subject=s;}}
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("local_drafts",0);}
    private static String key(String number,int sim){return Messages.normalized(number)+"|"+sim;}
    static Entry get(Context c,String number,int sim){String k=key(number,sim);return new Entry(prefs(c).getString(k+":body",""),prefs(c).getString(k+":subject",""));}
    static void save(Context c,String number,int sim,String body,String subject){if(number==null)return;String k=key(number,sim);SharedPreferences p=prefs(c);if(body.equals(p.getString(k+":body",""))&&subject.equals(p.getString(k+":subject","")))return;SharedPreferences.Editor e=p.edit();if(body.isEmpty()&&subject.isEmpty())e.remove(k+":body").remove(k+":subject");else e.putString(k+":body",body).putString(k+":subject",subject);e.apply();}
    static Map<String,String> previews(Context c){Map<String,String> out=new HashMap<>();for(Map.Entry<String,?> entry:prefs(c).getAll().entrySet())if(entry.getKey().endsWith(":body")&&entry.getValue() instanceof String&&!((String)entry.getValue()).isEmpty())out.put(entry.getKey().substring(0,entry.getKey().length()-5),(String)entry.getValue());return out;}
}