package com.jbatomic.sms;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.telephony.SmsManager;
import android.os.Build;
final class VoiceFormat {
    static boolean isRecording(Context c,Uri uri){return uri!=null&&"content".equals(uri.getScheme())&&(c.getPackageName()+".updates").equals(uri.getAuthority())&&uri.getPath()!=null&&uri.getPath().matches("/message_attachments/voice-[A-Za-z0-9._-]+\\.amr");}
    static String mime(Context c,Uri uri){return isRecording(c,uri)?"audio/amr":c.getContentResolver().getType(uri);}
    static final class InvalidAudio extends java.io.IOException{InvalidAudio(String message){super(message);}}
    @android.annotation.SuppressLint("MissingPermission")
    static void validate(Context c,byte[] bytes,int sub)throws InvalidAudio{
        if(!AmrFrames.valid(bytes))throw new InvalidAudio(Ui.t("Enregistrement vocal invalide ou trop court","Invalid or too short voice recording"));
        int limit=300*1024;try{SmsManager base=c.getSystemService(SmsManager.class);SmsManager sim=Build.VERSION.SDK_INT>=31?base.createForSubscriptionId(sub):SmsManager.getSmsManagerForSubscriptionId(sub);Bundle config=sim.getCarrierConfigValues();if(config!=null&&config.getInt(SmsManager.MMS_CONFIG_MAX_MESSAGE_SIZE)>0)limit=config.getInt(SmsManager.MMS_CONFIG_MAX_MESSAGE_SIZE);}catch(RuntimeException ignored){}
        if(bytes.length+8192>limit)throw new InvalidAudio(Ui.t("Vocal trop volumineux pour la limite MMS de cette SIM","Voice message exceeds this SIM's MMS limit"));
    }
}