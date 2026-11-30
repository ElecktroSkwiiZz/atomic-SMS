package com.jbatomic.sms;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.Telephony;
import android.telephony.*;
import android.os.Build;
import java.util.*;

final class Messages {
    static final Uri SMS=Telephony.Sms.CONTENT_URI, MMS=Telephony.Mms.CONTENT_URI;
    static final int ALL=-2, UNKNOWN=-1;
    static final class Item {
        long id,date; int sub,type; String address,body,name="",line=""; boolean mms,read;
        final List<Uri> parts=new ArrayList<>();
        Uri uri(){return ContentUris.withAppendedId(mms?MMS:SMS,id);}
        boolean outgoing(){return type!=1;}
        String key(){return normalized(address)+"|"+sub;}
    }
    static String normalized(String a){if(a==null)return "";if(!a.matches("[+0-9 ()-]+"))return a.trim().toLowerCase(Locale.ROOT);String n=PhoneNumberUtils.normalizeNumber(a);return n.isEmpty()?a.trim():n;}
    static boolean role(Context c){return c.getSystemService(android.app.role.RoleManager.class).isRoleHeld(android.app.role.RoleManager.ROLE_SMS);}
    static int sub(Intent i){return i.getIntExtra(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX,i.getIntExtra("subscription",-1));}
    static String str(Cursor c,String col){int i=c.getColumnIndex(col);return i<0||c.isNull(i)?"":c.getString(i);}
    static int integer(Cursor c,String col,int fallback){int i=c.getColumnIndex(col);return i<0||c.isNull(i)?fallback:c.getInt(i);}
    static long number(Cursor c,String col){int i=c.getColumnIndex(col);return i<0?0:c.getLong(i);}
    @android.annotation.SuppressLint("MissingPermission")
    static List<SubscriptionInfo> sims(Context c){
        if(c.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE)!=android.content.pm.PackageManager.PERMISSION_GRANTED)return Collections.emptyList();
        try{List<SubscriptionInfo> s=c.getSystemService(SubscriptionManager.class).getActiveSubscriptionInfoList();return s==null?Collections.emptyList():s;}catch(RuntimeException e){return Collections.emptyList();}
    }
    static String simLabel(Context c,int id){
        for(SubscriptionInfo s:sims(c))if(s.getSubscriptionId()==id)return "SIM "+(s.getSimSlotIndex()+1)+(s.isEmbedded()?" • eSIM":"")+" • "+s.getDisplayName();
        return id<0?Ui.t("SIM inconnue","Unknown SIM"):"SIM ID "+id;
    }
    static String address(Context c,long id,int box){
        List<String> numbers=new ArrayList<>();int wanted=box==1?137:151;
        try(Cursor a=c.getContentResolver().query(Uri.parse("content://mms/"+id+"/addr"),null,"type=?",new String[]{String.valueOf(wanted)},null)){
            if(a!=null)while(a.moveToNext()){String v=str(a,"address");if(!v.isEmpty()&&!v.equals("insert-address-token"))numbers.add(v);}
        }catch(RuntimeException e){}
        return numbers.isEmpty()?"?":String.join(", ",numbers);
    }
    static List<Item> load(Context c){
        List<Item> list=new ArrayList<>();
        try(Cursor x=queryHistory(c,SMS,new String[]{"_id","date","sub_id","type","address","body","read"},new String[]{"_id","date","type","address","body","read"})){
            if(x==null)throw new IllegalStateException("SMS query returned null");while(x.moveToNext()){Item m=new Item();m.id=number(x,"_id");m.date=number(x,"date");m.sub=integer(x,"sub_id",-1);m.type=integer(x,"type",1);m.address=str(x,"address");m.body=str(x,"body");m.read=integer(x,"read",1)!=0;list.add(m);}
        }
        try(Cursor x=queryHistory(c,MMS,new String[]{"_id","date","sub_id","msg_box","m_type","read","sub"},new String[]{"_id","date","msg_box","m_type","read","sub"})){
            if(x!=null)while(x.moveToNext()){
                int msg=integer(x,"m_type",0);if(msg!=128&&msg!=130&&msg!=132)continue;
                Item m=new Item();m.mms=true;m.id=number(x,"_id");m.date=number(x,"date")*1000;m.sub=integer(x,"sub_id",-1);m.type=integer(x,"msg_box",1);m.read=integer(x,"read",1)!=0;m.address=address(c,m.id,m.type);m.body=str(x,"sub");
                try(Cursor p=c.getContentResolver().query(Uri.parse("content://mms/"+m.id+"/part"),null,null,null,null)){
                    if(p!=null)while(p.moveToNext()){
                        String mime=str(p,"ct");Uri part=Uri.parse("content://mms/part/"+number(p,"_id"));
                        if("text/plain".equals(mime)){String t=str(p,"text");if(t.isEmpty()){try(java.io.InputStream in=c.getContentResolver().openInputStream(part)){if(in!=null)t=new String(BoundedInput.read(in,65536),java.nio.charset.StandardCharsets.UTF_8);}catch(Exception e){}}m.body+=(m.body.isEmpty()?"":"\n")+t;}
                        else if(!"application/smil".equals(mime))m.parts.add(part);
                    }
                }catch(RuntimeException e){}
                if(m.body.isEmpty())m.body=msg==130?Ui.t("MMS à télécharger","MMS pending download"):Ui.t("Pièce jointe MMS","MMS attachment");list.add(m);
            }
        }catch(RuntimeException e){}
        Map<String,String> names=new HashMap<>();Map<Integer,String> lines=new HashMap<>();for(Item item:list){item.name=names.computeIfAbsent(item.address,k->name(c,k));item.line=lines.computeIfAbsent(item.sub,k->simLabel(c,k));}list.sort((a,b)->Long.compare(b.date,a.date));return list;
    }
    private static Cursor queryHistory(Context c,Uri uri,String[] full,String[] fallback){
        try{return c.getContentResolver().query(uri,full,null,null,"date DESC");}catch(IllegalArgumentException e){return c.getContentResolver().query(uri,fallback,null,null,"date DESC");}
    }
    static String name(Context c,String address){
        if(address==null||address.isEmpty())return "?";
        try(Cursor x=c.getContentResolver().query(Uri.withAppendedPath(android.provider.ContactsContract.PhoneLookup.CONTENT_FILTER_URI,Uri.encode(address)),new String[]{android.provider.ContactsContract.PhoneLookup.DISPLAY_NAME},null,null,null)){
            if(x!=null&&x.moveToFirst())return x.getString(0);
        }catch(RuntimeException e){}return address;
    }
    static boolean muted(Context c,String a){return c.getSharedPreferences("mute",0).getBoolean(normalized(a),false);}
    static void mute(Context c,String a,boolean v){c.getSharedPreferences("mute",0).edit().putBoolean(normalized(a),v).apply();}
    @android.annotation.SuppressLint("MissingPermission")
    static void notifyIncoming(Context c,String a,String body,int sub){
        if(muted(c,a)||(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED))return;
        NotificationManager n=c.getSystemService(NotificationManager.class);
        n.createNotificationChannel(new NotificationChannel("messages",Ui.t("Messages entrants","Incoming messages"),NotificationManager.IMPORTANCE_HIGH));
        Intent i=new Intent(c,MainActivity.class).setAction("open.thread").setData(Uri.parse("atomic-sms://thread/"+Uri.encode(a)+"/"+sub)).putExtra("address",a).putExtra("sub",sub);
        PendingIntent p=PendingIntent.getActivity(c,0,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification publicNote=new Notification.Builder(c,"messages").setSmallIcon(R.drawable.ic_message_notification).setContentTitle("ATOMIC SMS").setContentText(Ui.t("Nouveau message","New message")).build();
        try{n.notify((normalized(a)+"|"+sub).hashCode(),new Notification.Builder(c,"messages").setSmallIcon(R.drawable.ic_message_notification).setContentTitle(name(c,a)).setContentText(body).setStyle(new Notification.BigTextStyle().bigText(body)).setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(publicNote).setContentIntent(p).setAutoCancel(true).build());}catch(SecurityException e){}
    }
    @android.annotation.SuppressLint("MissingPermission")
    static void send(Context c,String address,String body,int sub) throws Exception{
        if(!role(c)||c.checkSelfPermission(android.Manifest.permission.SEND_SMS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)throw new SecurityException("Default SMS role and SEND_SMS required");
        if(!SubscriptionManager.isValidSubscriptionId(sub))throw new IllegalArgumentException("Select a SIM");
        SmsManager mgr=c.getSystemService(SmsManager.class);
        mgr=Build.VERSION.SDK_INT>=31?mgr.createForSubscriptionId(sub):SmsManager.getSmsManagerForSubscriptionId(sub);
        ArrayList<String> parts=mgr.divideMessage(body);
        ContentValues v=new ContentValues();v.put("address",address);v.put("body",body);v.put("date",System.currentTimeMillis());v.put("type",4);v.put("read",1);v.put("sub_id",sub);
        Uri row=c.getContentResolver().insert(SMS,v);if(row==null)throw new IllegalStateException("SMS insert failed");
        android.content.SharedPreferences state=c.getSharedPreferences("pending",0);state.edit().putInt(row.toString()+":remaining",parts.size()).apply();
        ArrayList<PendingIntent> callbacks=new ArrayList<>();
        for(int p=0;p<parts.size();p++){
            Intent i=new Intent(c,SendStatus.class).setData(Uri.parse(row.toString()+"#"+p)).putExtra("row",row.toString()).putExtra("part",p);
            callbacks.add(PendingIntent.getBroadcast(c,0,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_ONE_SHOT));
        }
        try{mgr.sendMultipartTextMessage(address,null,parts,callbacks,null);}
        catch(Exception e){ContentValues fail=new ContentValues();fail.put("type",5);c.getContentResolver().update(row,fail,null,null);state.edit().remove(row.toString()+":remaining").apply();throw e;}
    }
    static void sendMms(Context c,String address,String body,int sub,Uri image)throws Exception{
        if(!role(c)||!SubscriptionManager.isValidSubscriptionId(sub))throw new IllegalStateException("Default app and SIM required");
        com.klinker.android.send_message.Settings s=new com.klinker.android.send_message.Settings();s.setUseSystemSending(true);s.setSubscriptionId(sub);
        com.klinker.android.send_message.Message message=new com.klinker.android.send_message.Message(body,address);
        if(image!=null){android.graphics.ImageDecoder.Source source=android.graphics.ImageDecoder.createSource(c.getContentResolver(),image);
            android.graphics.Bitmap b=android.graphics.ImageDecoder.decodeBitmap(source,(decoder,info,src)->{int w=info.getSize().getWidth(),h=info.getSize().getHeight();int sample=Math.max(1,(Math.max(w,h)+1023)/1024);decoder.setTargetSampleSize(sample);decoder.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);});message.setImage(b);}
        new com.klinker.android.send_message.Transaction(c,s).sendNewMessage(message);
    }
}
