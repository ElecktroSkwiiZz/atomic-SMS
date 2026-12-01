package com.jbatomic.sms;
import android.Manifest;
import android.app.*;
import android.content.pm.PackageManager;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.*;
import java.io.*;
final class VoiceRecorder {
    interface Result{void ready(Uri uri);}
    private final Activity a;private final Result result;private MediaRecorder recorder;private File file;private AlertDialog dialog;private final Handler timer=new Handler(Looper.getMainLooper());private boolean done=false;
    VoiceRecorder(Activity a,Result result){this.a=a;this.result=result;}
    @android.annotation.SuppressLint("MissingPermission")
    void start(){if(a.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)return;try{File dir=new File(a.getCacheDir(),"attachments");if(!dir.exists()&&!dir.mkdirs())throw new IOException();file=File.createTempFile("voice-",".m4a",dir);recorder=Build.VERSION.SDK_INT>=31?new MediaRecorder(a):new MediaRecorder();recorder.setAudioSource(MediaRecorder.AudioSource.MIC);recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);recorder.setAudioEncodingBitRate(64000);recorder.setAudioSamplingRate(22050);recorder.setAudioChannels(1);recorder.setOutputFile(file.getAbsolutePath());recorder.setMaxFileSize(800000);recorder.setMaxDuration(65000);recorder.setOnErrorListener((r,w,e)->{cancel();Ui.toast(a,Ui.t("Enregistrement interrompu","Recording interrupted"));});recorder.setOnInfoListener((r,w,e)->{if(w==MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED||w==MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED)finish(true);});recorder.prepare();recorder.start();
        dialog=new AlertDialog.Builder(a).setTitle(Ui.t("🔴 Enregistrement vocal","🔴 Voice recording")).setMessage(Ui.t("60 secondes maximum · le message ne sera pas envoyé sans votre action.","60 seconds maximum · the message will not be sent without your action.")).setNegativeButton(android.R.string.cancel,(d,w)->cancel()).setPositiveButton(Ui.t("Terminer","Finish"),(d,w)->finish(true)).setCancelable(false).create();dialog.setOnDismissListener(d->{if(!done)cancel();});dialog.show();timer.postDelayed(()->finish(true),60000);
    }catch(Exception e){cancel();Ui.toast(a,Ui.t("Impossible de démarrer le microphone","Cannot start microphone"));}}
    void cancel(){finish(false);}
    private void finish(boolean keep){if(done)return;done=true;timer.removeCallbacksAndMessages(null);boolean valid=false;if(recorder!=null){try{recorder.stop();valid=true;}catch(RuntimeException ignored){}try{recorder.release();}catch(RuntimeException ignored){}recorder=null;}if(dialog!=null){dialog.dismiss();dialog=null;}if(keep&&valid&&file!=null&&file.length()>0&&file.length()<=1024*1024&&!a.isFinishing()&&!a.isDestroyed()){try{Uri uri=androidx.core.content.FileProvider.getUriForFile(a,a.getPackageName()+".updates",file);result.ready(uri);return;}catch(RuntimeException ignored){}}if(file!=null)file.delete();if(keep&&!a.isFinishing())Ui.toast(a,Ui.t("Enregistrement trop court ou indisponible","Recording too short or unavailable"));}
}