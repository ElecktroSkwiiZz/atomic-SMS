package com.jbatomic.sms;
import android.app.Service;
import android.content.Intent;
import android.os.IBinder;
import android.telephony.SubscriptionManager;
public final class ReplyService extends Service {
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i!=null&&i.getData()!=null&&android.telephony.TelephonyManager.ACTION_RESPOND_VIA_MESSAGE.equals(i.getAction())){
            String body=i.getStringExtra(Intent.EXTRA_TEXT);String address=i.getData().getSchemeSpecificPart();
            if(body!=null&&!body.isEmpty()&&address!=null&&address.matches("[+0-9]+"))try{Messages.send(this,address,body,SubscriptionManager.getDefaultSmsSubscriptionId());}catch(Exception e){android.widget.Toast.makeText(this,Ui.t("Échec de réponse","Reply failed"),android.widget.Toast.LENGTH_LONG).show();}
        }stopSelf(id);return START_NOT_STICKY;
    }
}
