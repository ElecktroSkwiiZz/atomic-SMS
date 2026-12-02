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
        long id,date; int sub,type,delivery=-1; String address,body,name="",line=""; boolean mms,read,localPreview;
        final List<Uri> parts=new ArrayList<>();
        Uri uri(){return ContentUris.withAppendedId(mms?MMS:SMS,id);}
        boolean outgoing(){return type!=1;}
        private String identity;
        String identity(){if(identity==null)identity=normalized(address);return identity;}
        String key(){return identity()+"|"+sub;}
    }
    static String normalized(String a){
        String region=Locale.getDefault().getCountry();if(region.isEmpty()&&"fr".equals(Locale.getDefault().getLanguage()))region="FR";
        String n=AddressIdentity.basic(a,region);
        if(n.matches("[0-9]{7,15}")&&!region.isEmpty()){String e164=PhoneNumberUtils.formatNumberToE164(n,region);if(e164!=null)return e164;}
        return n;
    }
    // Preserve old archive, mute and chat-color metadata when formats become equivalent.
    static synchronized void migrateIdentityPreferences(Context c){
        if(c.getSharedPreferences("identity_version",0).getBoolean("e164_v1",false))return;
        for(String file:new String[]{"archived_threads","mute","chat_colors"}){
            SharedPreferences p=c.getSharedPreferences(file,0);Map<String,?> existing=p.getAll();SharedPreferences.Editor editor=p.edit();Map<String,Object> merged=new TreeMap<>();
            for(String old:new TreeSet<>(existing.keySet())){
                int split=file.equals("mute")?-1:old.lastIndexOf('|');if(!file.equals("mute")&&split<0)continue;
                String next=normalized(split<0?old:old.substring(0,split))+(split<0?"":old.substring(split));Object value=existing.get(old);
                if(value instanceof Boolean){merged.put(next,Boolean.TRUE.equals(merged.get(next))||Boolean.TRUE.equals(value));}
                else if(value instanceof Integer&&(!merged.containsKey(next)||old.equals(next)))merged.put(next,value);
                if(!old.equals(next))editor.remove(old);
            }
            for(Map.Entry<String,Object> e:merged.entrySet()){if(e.getValue() instanceof Boolean)editor.putBoolean(e.getKey(),(Boolean)e.getValue());else if(e.getValue() instanceof Integer)editor.putInt(e.getKey(),(Integer)e.getValue());}
            if(!editor.commit())return;
        }
        c.getSharedPreferences("identity_version",0).edit().putBoolean("e164_v1",true).apply();
    }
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
    // Read exactly the persisted incoming row, without scanning other conversations or MMS.
    static Item readIncoming(Context c,Uri row){
        boolean multimedia="mms".equals(row.getAuthority());
        if(!"content".equals(row.getScheme())||(!multimedia&&!"sms".equals(row.getAuthority()))||row.getPathSegments().size()!=1)return null;
        try(Cursor x=c.getContentResolver().query(row,null,null,null,null)){
            if(x==null||!x.moveToFirst())return null;Item item=new Item();item.id=number(x,"_id");item.mms=multimedia;item.sub=integer(x,"sub_id",-1);item.read=integer(x,"read",1)!=0;item.type=integer(x,multimedia?"msg_box":"type",1);if(item.type!=1)return null;
            item.date=number(x,"date")*(multimedia?1000:1);item.delivery=multimedia?-1:integer(x,"status",-1);
            if(multimedia){int type=integer(x,"m_type",0);if(type!=132&&type!=130)return null;item.address=address(c,item.id,1);item.body=str(x,"sub");
                try(Cursor parts=c.getContentResolver().query(Uri.parse("content://mms/"+item.id+"/part"),new String[]{"_id","ct","text"},null,null,null)){
                    if(parts!=null)while(parts.moveToNext()){String mime=str(parts,"ct");Uri part=Uri.parse("content://mms/part/"+number(parts,"_id"));if("text/plain".equals(mime)){String t=str(parts,"text");if(!t.isEmpty())item.body+=(item.body.isEmpty()?"":"\n")+t;else item.parts.add(part);}else if(!"application/smil".equals(mime))item.parts.add(part);}
                }
                if(item.body.isEmpty())item.body=type==130?Ui.t("MMS à télécharger","MMS pending download"):Ui.t("Pièce jointe MMS","MMS attachment");
            }else{item.address=str(x,"address");item.body=str(x,"body");}
            item.name=item.address;item.line=simLabel(c,item.sub);return item;
        }catch(RuntimeException e){return null;}
    }
    interface HistoryProgress { void accept(List<Item> items, boolean finished, String warning); }
    static void loadHistory(Context c, android.os.CancellationSignal signal, boolean partialSnapshots, HistoryProgress progress){
        HistoryPublisher publisher=new HistoryPublisher(progress,partialSnapshots);
        List<Item> list=new ArrayList<>();
        Map<Integer,String> lines=new HashMap<>();
        Map<String,String> names=new HashMap<>();
        for(SubscriptionInfo s:sims(c))lines.put(s.getSubscriptionId(),"SIM "+(s.getSimSlotIndex()+1)+(s.isEmbedded()?" • eSIM":"")+" • "+s.getDisplayName());
        String warning="";
        boolean contactAccess=c.checkSelfPermission(android.Manifest.permission.READ_CONTACTS)==android.content.pm.PackageManager.PERMISSION_GRANTED;
        if(contactAccess){
            try(Cursor x=c.getContentResolver().query(android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,new String[]{"data1","display_name","data4"},null,null,null,signal)){
                if(x!=null)while(x.moveToNext()){signal.throwIfCanceled();String n=x.getString(0),label=x.getString(1),e164=x.getString(2);if(n!=null&&label!=null&&!label.isEmpty()){names.put(normalized(n),label);if(e164!=null&&!e164.isEmpty())names.put(normalized(e164),label);}}
            }catch(android.os.OperationCanceledException e){throw e;}catch(RuntimeException ignored){}
        }
        try(Cursor x=queryHistory(c,SMS,new String[]{"_id","date","sub_id","type","address","body","read","status"},new String[]{"_id","date","type","address","body","read"},signal)){
            if(x==null)throw new IllegalStateException("SMS query unavailable");
            while(x.moveToNext()){
                signal.throwIfCanceled();Item m=new Item();m.id=number(x,"_id");m.date=number(x,"date");m.sub=integer(x,"sub_id",-1);m.type=integer(x,"type",1);m.delivery=integer(x,"status",-1);m.address=str(x,"address");m.body=str(x,"body");m.read=integer(x,"read",1)!=0;decorate(m,lines,names);list.add(m);
                if(list.size()==100||list.size()%500==0)publisher.publish(list,false,"");
            }
        }
        publisher.publish(list,false,"");
        // Use the same Android PhoneLookup fallback as the chat header, once per number.
        Set<String> lookedUp=new HashSet<>();
        resolveNames(c,list,lines,names,lookedUp,signal,publisher);
        int count=0;
        try(Cursor x=queryHistory(c,MMS,new String[]{"_id","date","sub_id","msg_box","m_type","read","sub"},new String[]{"_id","date","msg_box","m_type","read","sub"},signal)){
            if(x==null)throw new IllegalStateException("MMS query unavailable");
            while(x.moveToNext()){
                signal.throwIfCanceled();int msg=integer(x,"m_type",0);if(msg!=128&&msg!=130&&msg!=132)continue;
                Item item=new Item();item.mms=true;item.id=number(x,"_id");item.date=number(x,"date")*1000;item.sub=integer(x,"sub_id",-1);item.type=integer(x,"msg_box",1);item.read=integer(x,"read",1)!=0;item.address=historyAddress(c,item.id,(msg==130||msg==132)?1:item.type,signal);item.body=str(x,"sub");
                try(Cursor p=c.getContentResolver().query(Uri.parse("content://mms/"+item.id+"/part"),new String[]{"_id","ct","text"},null,null,null,signal)){
                    if(p!=null)while(p.moveToNext()){signal.throwIfCanceled();String mime=str(p,"ct");Uri part=Uri.parse("content://mms/part/"+number(p,"_id"));if("text/plain".equals(mime)){String t=str(p,"text");if(!t.isEmpty())item.body+=(item.body.isEmpty()?"":"\n")+t;else item.parts.add(part);}else if(!"application/smil".equals(mime))item.parts.add(part);}
                }catch(android.os.OperationCanceledException e){throw e;}catch(RuntimeException e){warning=Ui.t("Certaines pièces jointes MMS sont indisponibles","Some MMS attachments are unavailable");}
                if(item.body.isEmpty())item.body=msg==130?Ui.t("MMS à télécharger","MMS pending download"):Ui.t("Pièce jointe MMS","MMS attachment");
                decorate(item,lines,names);list.add(item);if(++count%10==0)publisher.publish(list,false,warning);
            }
        }catch(android.os.OperationCanceledException e){throw e;}catch(RuntimeException e){warning=Ui.t("SMS chargés ; lecture des MMS incomplète","SMS loaded; MMS reading incomplete");}
        signal.throwIfCanceled();resolveNames(c,list,lines,names,lookedUp,signal,publisher);publisher.publish(list,true,warning);
    }
    private static void resolveNames(Context c,List<Item> list,Map<Integer,String> lines,Map<String,String> names,Set<String> lookedUp,android.os.CancellationSignal signal,HistoryPublisher publisher){
        if(c.checkSelfPermission(android.Manifest.permission.READ_CONTACTS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)return;
        int completed=0;boolean changed=false;
        for(Item item:list){
            signal.throwIfCanceled();String key=item.identity();
            if(key.isEmpty()||names.containsKey(key)||!lookedUp.add(key)||!key.matches("\\+?[0-9]+"))continue;
            try(Cursor x=c.getContentResolver().query(Uri.withAppendedPath(android.provider.ContactsContract.PhoneLookup.CONTENT_FILTER_URI,Uri.encode(item.address)),new String[]{android.provider.ContactsContract.PhoneLookup.DISPLAY_NAME},null,null,null,signal)){
                if(x!=null&&x.moveToFirst()){String label=x.getString(0);if(label!=null&&!label.isEmpty()){names.put(key,label);changed=true;}}
            }catch(android.os.OperationCanceledException e){throw e;}catch(RuntimeException ignored){}
            if(++completed%10==0)publisher.heartbeat();
        }
        for(Item item:list)decorate(item,lines,names);
        if(changed)publisher.publish(list,false,"");
    }
    private static Item copyItem(Item m){Item n=new Item();n.id=m.id;n.date=m.date;n.sub=m.sub;n.type=m.type;n.delivery=m.delivery;n.address=m.address;n.body=m.body;n.name=m.name;n.line=m.line;n.mms=m.mms;n.read=m.read;n.identity=m.identity();n.parts.addAll(m.parts);return n;}
    private static void decorate(Item m,Map<Integer,String> lines,Map<String,String> names){m.name=names.getOrDefault(m.identity(),m.address.isEmpty()?"?":m.address);m.line=lines.getOrDefault(m.sub,m.sub<0?Ui.t("SIM inconnue","Unknown SIM"):"SIM ID "+m.sub);}
    private static final class HistoryPublisher {
        final HistoryProgress progress;final boolean partial;final HistoryThrottle throttle=new HistoryThrottle();
        HistoryPublisher(HistoryProgress progress,boolean partial){this.progress=progress;this.partial=partial;}
        void heartbeat(){if(throttle.heartbeat(android.os.SystemClock.elapsedRealtime()))progress.accept(Collections.emptyList(),false,"");}
        void publish(List<Item> list,boolean finished,String warning){
            long now=android.os.SystemClock.elapsedRealtime();
            if(!finished&&(!partial||list.isEmpty()||!throttle.snapshot(now))){heartbeat();return;}
            List<Item> snapshot=new ArrayList<>(list.size());for(Item item:list)snapshot.add(copyItem(item));snapshot.sort((a,b)->Long.compare(b.date,a.date));progress.accept(snapshot,finished,warning);
        }
    }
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
    static boolean muted(Context c,String a){migrateIdentityPreferences(c);return c.getSharedPreferences("mute",0).getBoolean(normalized(a),false);}
    static void mute(Context c,String a,boolean v){migrateIdentityPreferences(c);c.getSharedPreferences("mute",0).edit().putBoolean(normalized(a),v).apply();}
    static String contactChannel(String address,int sub){try{byte[] hash=java.security.MessageDigest.getInstance("SHA-256").digest((normalized(address)+"|"+sub).getBytes(java.nio.charset.StandardCharsets.UTF_8));return "contact_"+android.util.Base64.encodeToString(hash,android.util.Base64.NO_WRAP|android.util.Base64.URL_SAFE|android.util.Base64.NO_PADDING);}catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
    // Called only after the SMS or MMS has been stored, independently of notification permissions.
    static void received(Context c,Uri row,String address,String body,int sub){
        SpamStore.observe(c,address);if(SpamStore.state(c).blocked(address)){IncomingEvents.publish(row);return;}
        try{if(!ArchiveStore.onIncoming(c,address,sub))android.util.Log.w("AtomicSms","Could not persist incoming conversation unarchive");}
        catch(RuntimeException e){android.util.Log.w("AtomicSms","Incoming conversation unarchive failed");}
        IncomingEvents.publish(row);
        notifyIncoming(c,row,address,body,sub);
    }
    @android.annotation.SuppressLint("MissingPermission")
    private static void notifyIncoming(Context c,Uri row,String a,String body,int sub){
        if(muted(c,a)||(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED))return;
        NotificationManager n=c.getSystemService(NotificationManager.class);
        n.createNotificationChannel(new NotificationChannel("messages",Ui.t("Messages entrants","Incoming messages"),NotificationManager.IMPORTANCE_HIGH));String custom=contactChannel(a,sub);String channel=n.getNotificationChannel(custom)==null?"messages":custom;
        Intent i=new Intent(c,MainActivity.class).setAction("open.thread").setData(Uri.parse("atomic-sms://thread/"+Uri.encode(a)+"/"+sub)).putExtra("address",a).putExtra("sub",sub);
        PendingIntent p=PendingIntent.getActivity(c,0,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification publicNote=new Notification.Builder(c,channel).setSmallIcon(R.drawable.ic_message_notification).setContentTitle("ATOMIC SMS").setContentText(Ui.t("Nouveau message","New message")).build();
        int id=(normalized(a)+"|"+sub).hashCode();if(c.getSharedPreferences("privacy",0).getBoolean("hide_notification",false)||c.getSharedPreferences("privacy",0).getBoolean("app_lock",false)){n.notify(id,new Notification.Builder(c,channel).setSmallIcon(R.drawable.ic_message_notification).setContentTitle("ATOMIC SMS").setContentText(Ui.t("Nouveau message","New message")).setCategory(Notification.CATEGORY_MESSAGE).setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(publicNote).setContentIntent(p).setAutoCancel(true).build());return;}String title=name(c,a);
        android.graphics.Bitmap picture=null;if("mms".equals(row.getAuthority())){Item media=readIncoming(c,row);if(media!=null){body=media.body;picture=MmsPicture.notification(c,media.parts);}}
        try{
            android.app.Person self=new android.app.Person.Builder().setName(Ui.t("Vous","You")).setKey("self").build();
            android.graphics.Bitmap avatar=android.graphics.Bitmap.createBitmap(96,96,android.graphics.Bitmap.Config.ARGB_8888);android.graphics.Canvas canvas=new android.graphics.Canvas(avatar);android.graphics.Paint paint=new android.graphics.Paint(3);paint.setColor(0xff254563);canvas.drawCircle(48,48,48,paint);paint.setColor(0xffffffff);paint.setTextSize(42);paint.setTextAlign(android.graphics.Paint.Align.CENTER);paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);canvas.drawText(title==null||title.isEmpty()?"?":title.substring(0,title.offsetByCodePoints(0,1)).toUpperCase(Locale.ROOT),48,63,paint);
            android.app.Person sender=new android.app.Person.Builder().setName(title==null||title.isEmpty()?a:title).setKey(normalized(a)).setIcon(android.graphics.drawable.Icon.createWithBitmap(avatar)).build();
            Notification.MessagingStyle style=new Notification.MessagingStyle(self).setGroupConversation(false);
            for(android.service.notification.StatusBarNotification previous:n.getActiveNotifications()){if(previous.getId()!=id)continue;androidx.core.app.NotificationCompat.MessagingStyle old=androidx.core.app.NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(previous.getNotification());if(old!=null){List<androidx.core.app.NotificationCompat.MessagingStyle.Message> history=old.getMessages();for(int j=Math.max(0,history.size()-5);j<history.size();j++){androidx.core.app.NotificationCompat.MessagingStyle.Message msg=history.get(j);style.addMessage(msg.getText(),msg.getTimestamp(),sender);}}break;}
            style.addMessage(body,System.currentTimeMillis(),sender);
            Notification.Builder builder=new Notification.Builder(c,channel).setSmallIcon(R.drawable.ic_message_notification).setLargeIcon(avatar).setContentTitle(title).setContentText(body).setSubText(simLabel(c,sub)).setStyle(style).setCategory(Notification.CATEGORY_MESSAGE).setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(publicNote).setContentIntent(p).setAutoCancel(true);
            if(picture!=null)builder.setStyle(new Notification.BigPictureStyle().bigPicture(picture).setBigContentTitle(title).setSummaryText(body));
            if(a.matches("[+0-9 ()-]+")&&sims(c).stream().anyMatch(x->x.getSubscriptionId()==sub)){Intent reply=new Intent(c,QuickReply.class).setAction("reply").setData(new Uri.Builder().scheme("atomic-sms").authority("reply").appendPath(a).appendPath(String.valueOf(sub)).build());PendingIntent rp=PendingIntent.getBroadcast(c,0,reply,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_MUTABLE|PendingIntent.FLAG_ONE_SHOT);RemoteInput input=new RemoteInput.Builder("reply_text").setLabel(Ui.t("Répondre","Reply")).build();Notification.Action.Builder action=new Notification.Action.Builder(R.drawable.ic_message_notification,Ui.t("Répondre","Reply"),rp).addRemoteInput(input).setAllowGeneratedReplies(false);if(Build.VERSION.SDK_INT>=31)action.setAuthenticationRequired(true);builder.addAction(action.build());}
            n.notify(id,builder.build());
        }catch(RuntimeException e){try{n.notify(id,new Notification.Builder(c,channel).setSmallIcon(R.drawable.ic_message_notification).setContentTitle(title).setContentText(body).setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(publicNote).setContentIntent(p).setAutoCancel(true).build());}catch(RuntimeException ignored){}}

    }
    @android.annotation.SuppressLint("MissingPermission")
    static void send(Context c,String address,String body,int sub) throws Exception{send(c,address,body,sub,id->{});}
    static void send(Context c,String address,String body,int sub,java.util.function.LongConsumer stored) throws Exception{
        if(!role(c)||c.checkSelfPermission(android.Manifest.permission.SEND_SMS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)throw new SecurityException("Default SMS role and SEND_SMS required");
        if(!SubscriptionManager.isValidSubscriptionId(sub))throw new IllegalArgumentException("Select a SIM");
        SmsManager mgr=c.getSystemService(SmsManager.class);
        mgr=Build.VERSION.SDK_INT>=31?mgr.createForSubscriptionId(sub):SmsManager.getSmsManagerForSubscriptionId(sub);
        ArrayList<String> parts=mgr.divideMessage(body);
        ContentValues v=new ContentValues();v.put("address",address);v.put("body",body);v.put("date",System.currentTimeMillis());v.put("type",4);v.put("read",1);v.put("sub_id",sub);
        Uri row=c.getContentResolver().insert(SMS,v);if(row==null)throw new IllegalStateException("SMS insert failed");stored.accept(ContentUris.parseId(row));
        android.content.SharedPreferences state=c.getSharedPreferences("pending",0);state.edit().putInt(row.toString()+":remaining",parts.size()).apply();
        ArrayList<PendingIntent> callbacks=new ArrayList<>();
        for(int p=0;p<parts.size();p++){
            Intent i=new Intent(c,SendStatus.class).setData(Uri.parse(row.toString()+"#"+p)).putExtra("row",row.toString()).putExtra("part",p);
            callbacks.add(PendingIntent.getBroadcast(c,0,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_ONE_SHOT));
        }
        ArrayList<PendingIntent> receipts=null;if(c.getSharedPreferences("features",0).getBoolean("delivery",false)){receipts=new ArrayList<>();state.edit().putInt(row+":delivery_remaining",parts.size()).apply();for(int j=0;j<parts.size();j++){Intent report=new Intent(c,DeliveryStatus.class).setAction("delivery").setData(row.buildUpon().fragment("delivery"+j).build());receipts.add(PendingIntent.getBroadcast(c,0,report,PendingIntent.FLAG_MUTABLE|PendingIntent.FLAG_ONE_SHOT));}ContentValues pending=new ContentValues();pending.put("status",32);c.getContentResolver().update(row,pending,null,null);}
        try{mgr.sendMultipartTextMessage(address,null,parts,callbacks,receipts);}
        catch(Exception e){ContentValues fail=new ContentValues();fail.put("type",5);c.getContentResolver().update(row,fail,null,null);state.edit().remove(row.toString()+":remaining").remove(row+":delivery_remaining").apply();throw e;}
    }
    static int smsType(Context c,long id){try(Cursor x=c.getContentResolver().query(ContentUris.withAppendedId(SMS,id),new String[]{"type"},null,null,null)){return x!=null&&x.moveToFirst()?x.getInt(0):-1;}catch(RuntimeException e){return -1;}}
    static long latestMmsId(Context c){try(Cursor x=c.getContentResolver().query(MMS,new String[]{"_id"},null,null,"_id DESC")){return x==null?-1:x.moveToFirst()?x.getLong(0):0;}catch(RuntimeException e){return -1;}}
    static void sendMms(Context c,String address,String body,int sub,Uri image,String subject)throws Exception{
        if(!role(c)||!SubscriptionManager.isValidSubscriptionId(sub))throw new IllegalStateException("Default app and SIM required");
        com.klinker.android.send_message.Settings s=new com.klinker.android.send_message.Settings();s.setUseSystemSending(true);s.setSubscriptionId(sub);
        com.klinker.android.send_message.Message message=new com.klinker.android.send_message.Message(body,address);
        if(subject!=null&&!subject.isEmpty())message.setSubject(subject);
        if(image!=null){String mime=VoiceFormat.mime(c,image);if(mime!=null&&(mime.equals("image/gif")||mime.startsWith("audio/")||mime.startsWith("video/"))){try(java.io.InputStream in=c.getContentResolver().openInputStream(image)){if(in==null)throw new java.io.IOException("Attachment unavailable");byte[] bytes=BoundedInput.read(in,1024*1024+1);if(bytes.length>1024*1024)throw new java.io.IOException("Attachment exceeds 1 MB");if(VoiceFormat.isRecording(c,image)){VoiceFormat.validate(c,bytes,sub);message.addMedia(bytes,"audio/amr","voice.amr");}else message.setMedia(bytes,mime);}}else{android.graphics.ImageDecoder.Source source=android.graphics.ImageDecoder.createSource(c.getContentResolver(),image);
            android.graphics.Bitmap b=android.graphics.ImageDecoder.decodeBitmap(source,(decoder,info,src)->{int w=info.getSize().getWidth(),h=info.getSize().getHeight();int sample=Math.max(1,(Math.max(w,h)+1023)/1024);decoder.setTargetSampleSize(sample);decoder.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);});message.setImage(b);}}
        new com.klinker.android.send_message.Transaction(c,s).sendNewMessage(message);
    }
}
