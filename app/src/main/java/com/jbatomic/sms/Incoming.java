package com.jbatomic.sms;
import android.content.*;
import android.telephony.SmsMessage;
import android.provider.Telephony;
public final class Incoming extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i){
        if(!Telephony.Sms.Intents.SMS_DELIVER_ACTION.equals(i.getAction())||!Messages.role(c))return;
        SmsMessage[] parts=Telephony.Sms.Intents.getMessagesFromIntent(i);if(parts==null||parts.length==0)return;
        String a=parts[0].getDisplayOriginatingAddress();if(a==null)a="?";StringBuilder body=new StringBuilder();for(SmsMessage p:parts)body.append(p.getDisplayMessageBody());
        int sub=Messages.sub(i);ContentValues v=new ContentValues();v.put("address",a);v.put("body",body.toString());v.put("date",System.currentTimeMillis());v.put("date_sent",parts[0].getTimestampMillis());v.put("type",1);v.put("read",0);v.put("seen",0);v.put("sub_id",sub);
        android.net.Uri row=c.getContentResolver().insert(Messages.SMS,v);if(row!=null)Messages.received(c,row,a,body.toString(),sub);
    }
}
