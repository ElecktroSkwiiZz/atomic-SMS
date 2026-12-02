package com.jbatomic.sms;
import android.content.Context;
import android.net.Uri;
import android.database.Cursor;
public final class MmsIncoming extends com.klinker.android.send_message.MmsReceivedReceiver {
    @Override public void onMessageReceived(Context c,Uri u){
        try(Cursor x=c.getContentResolver().query(u,null,null,null,null)){
            if(x!=null&&x.moveToFirst()){String a=Messages.address(c,Messages.number(x,"_id"),1);Messages.received(c,android.content.ContentUris.withAppendedId(Messages.MMS,Messages.number(x,"_id")),a,Ui.t("Nouveau MMS","New MMS"),Messages.integer(x,"sub_id",-1));}
        }catch(RuntimeException e){}
    }
    @Override public void onError(Context c,String error){android.util.Log.w("AtomicSms","MMS download failed");}
}
