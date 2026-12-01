package com.jbatomic.sms;
import android.app.Activity;
import android.content.*;
import android.net.Uri;
public final class SendStatus extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i){
        String row=i.getStringExtra("row");if(row==null||!row.matches("content://sms/[0-9]+"))return;
        SharedPreferences p=c.getSharedPreferences("pending",0);int left=p.getInt(row+":remaining",0);if(left<=0)return;
        boolean failed=p.getBoolean(row+":failed",false)||getResultCode()!=Activity.RESULT_OK;
        if(left==1){ContentValues v=new ContentValues();v.put("type",failed?5:2);c.getContentResolver().update(Uri.parse(row),v,null,null);SharedPreferences.Editor edit=p.edit().remove(row+":remaining").remove(row+":failed");if(failed)edit.remove(row+":delivery_remaining").remove(row+":delivery_failed");edit.apply();}
        else p.edit().putInt(row+":remaining",left-1).putBoolean(row+":failed",failed).apply();
    }
}
