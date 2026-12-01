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
    interface HistoryProgress { void accept(List<Item> items, boolean finished, String warning); }
    static void loadHistory(Context c, android.os.CancellationSignal signal, HistoryProgress progress){
        List<Item> list=new ArrayList<>();
        Map<Integer,String> lines=new HashMap<>();
        Map<String,String> names=new HashMap<>();
        for(SubscriptionInfo s:sims(c))lines.put(s.getSubscriptionId(),"SIM "+(s.getSimSlotIndex()+1)+(s.isEmbedded()?" • eSIM":"")+" • "+s.getDisplayName());
        String warning="";
        try(Cursor x=queryHistory(c,SMS,new String[]{"_id","date","sub_id","type","address","body","read"},new String[]{"_id","date","type","address","body","read"},signal)){
            if(x==null)throw new IllegalStateException("SMS query unavailable");
            while(x.moveToNext()){
                signal.throwIfCanceled();Item m=new Item();m.id=number(x,"_id");m.date=number(x,"date");m.sub=integer(x,"sub_id",-1);m.type=integer(x,"type",1);m.address=str(x,"address");m.body=str(x,"body");m.read=integer(x,"read",1)!=0;decorate(m,lines,names);list.add(m);
                if(list.size()==100||list.size()%1000==0)publish(list,progress,false,"");
            }
        }
        publish(list,progress,false,"");
        // Resolve contacts in one query, never one provider lookup per historical message.
        if(c.checkSelfPermission(android.Manifest.permission.READ_CONTACTS)==android.content.pm.PackageManager.PERMISSION_GRANTED){
            try(Cursor x=c.getContentResolver().query(android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,new String[]{"data1","display_name"},null,null,null,signal)){
                if(x!=null)while(x.moveToNext()){signal.throwIfCanceled();String n=x.getString(0),label=x.getString(1);if(n!=null&&label!=null&&!label.isEmpty())names.put(normalized(n),label);}
            }catch(android.os.OperationCanceledException e){throw e;}catch(RuntimeException ignored){}
            // Clone before changing names: previous UI snapshots retain their own objects.
            List<Item> named=new ArrayList<>(list.size());for(Item item:list){Item copy=copyItem(item);decorate(copy,lines,names);named.add(copy);}list=named;
            publish(list,progress,false,"");
        }
        int count=0;
        try(Cursor x=queryHistory(c,MMS,new String[]{"_id","date","sub_id","msg_box","m_type","read","sub"},new String[]{"_id","date","msg_box","m_type","read","sub"},signal)){
            if(x==null)throw new IllegalStateException("MMS query unavailable");
            while(x.moveToNext()){
                signal.throwIfCanceled();int msg=integer(x,"m_type",0);if(msg!=128&&msg!=130&&msg!=132)continue;
                Item item=new Item();item.mms=true;item.id=number(x,"_id");item.date=number(x,"date")*1000;item.sub=integer(x,"sub_id",-1);item.type=integer(x,"msg_box",1);item.read=integer(x,"read",1)!=0;item.address=historyAddress(c,item.id,item.type,signal);item.body=str(x,"sub");
                try(Cursor p=c.getContentResolver().query(Uri.parse("content://mms/"+item.id+"/part"),new String[]{"_id","ct","text"},null,null,null,signal)){
                    if(p!=null)while(p.moveToNext()){signal.throwIfCanceled();String mime=str(p,"ct");Uri part=Uri.parse("content://mms/part/"+number(p,"_id"));if("text/plain".equals(mime)){String t=str(p,"text");if(!t.isEmpty())item.body+=(item.body.isEmpty()?"":"\n")+t;else item.parts.add(part);}else if(!"application/smil".equals(mime))item.parts.add(part);}
                }catch(android.os.OperationCanceledException e){throw e;}catch(RuntimeException e){warning=Ui.t("Certaines pièces jointes MMS sont indisponibles","Some MMS attachments are unavailable");}
                if(item.body.isEmpty())item.body=msg==130?Ui.t("MMS à télécharger","MMS pending download"):Ui.t("Pièce jointe MMS","MMS attachment");
                decorate(item,lines,names);list.add(item);if(++count%50==0)publish(list,progress,false,warning);
            }
        }catch(android.os.OperationCanceledException e){throw e;}catch(RuntimeException e){warning=Ui.t("SMS chargés ; lecture des MMS incomplète","SMS loaded; MMS reading incomplete");}
        signal.throwIfCanceled();publish(list,progress,true,warning);
    }
    private static Item copyItem(Item m){Item n=new Item();n.id=m.id;n.date=m.date;n.sub=m.sub;n.type=m.type;n.address=m.address;n.body=m.body;n.name=m.name;n.line=m.line;n.mms=m.mms;n.read=m.read;n.parts.addAll(m.parts);return n;}
    private static void decorate(Item m,Map<Integer,String> lines,Map<String,String> names){m.name=names.getOrDefault(normalized(m.address),m.address.isEmpty()?"?":m.address);m.line=lines.getOrDefault(m.sub,m.sub<0?Ui.t("SIM inconnue","Unknown SIM"):"SIM ID "+m.sub);}
    private static void publish(List<Item> list,HistoryProgress progress,boolean finished,String warning){List<Item> snapshot=new ArrayList<>(list.size());for(Item item:list)snapshot.add(copyItem(item));snapshot.sort((a,b)->Long.compare(b.date,a.date));progress.accept(snapshot,finished,warning);}
    private static String historyAddress(Context c,long id,int box,android.os.CancellationSignal signal){
        List<String> numbers=new ArrayList<>();int wanted=box==1?137:151;
        try(Cursor x=c.getContentResolver().query(Uri.parse("content://mms/"+id+"/addr"),new String[]{"address","type"},null,null,null,signal)){
            if(x!=null)while(x.moveToNext()){signal.throwIfCanceled();String a=str(x,"address");if(integer(x,"type",0)==wanted&&!a.isEmpty()&&!a.equals("insert-address-token"))numbers.add(a);}
        }catch(android.os.OperationCanceledException e){throw e;}catch(RuntimeException ignored){}
        return numbers.isEmpty()?"?":String.join(", ",numbers);
    }
    private static Cursor queryHistory(Context c,Uri uri,String[] full,String[] fallback,android.os.CancellationSignal signal){
        try{return c.getContentResolver().query(uri,full,null,null,"date DESC",signal);}catch(IllegalArgumentException e){return c.getContentResolver().query(uri,fallback,null,null,"date DESC",signal);}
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
    static void sendMms(Context c,String address,String body,int sub,Uri image,String subject)throws Exception{
        if(!role(c)||!SubscriptionManager.isValidSubscriptionId(sub))throw new IllegalStateException("Default app and SIM required");
        com.klinker.android.send_message.Settings s=new com.klinker.android.send_message.Settings();s.setUseSystemSending(true);s.setSubscriptionId(sub);
        com.klinker.android.send_message.Message message=new com.klinker.android.send_message.Message(body,address);
        if(subject!=null&&!subject.isEmpty())message.setSubject(subject);
        if(image!=null){String mime=c.getContentResolver().getType(image);if(mime!=null&&(mime.equals("image/gif")||mime.startsWith("audio/")||mime.startsWith("video/"))){try(java.io.InputStream in=c.getContentResolver().openInputStream(image)){if(in==null)throw new java.io.IOException("Attachment unavailable");byte[] bytes=BoundedInput.read(in,1024*1024+1);if(bytes.length>1024*1024)throw new java.io.IOException("Attachment exceeds 1 MB");message.setMedia(bytes,mime);}}else{android.graphics.ImageDecoder.Source source=android.graphics.ImageDecoder.createSource(c.getContentResolver(),image);
            android.graphics.Bitmap b=android.graphics.ImageDecoder.decodeBitmap(source,(decoder,info,src)->{int w=info.getSize().getWidth(),h=info.getSize().getHeight();int sample=Math.max(1,(Math.max(w,h)+1023)/1024);decoder.setTargetSampleSize(sample);decoder.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);});message.setImage(b);}}
        new com.klinker.android.send_message.Transaction(c,s).sendNewMessage(message);
    }
}
