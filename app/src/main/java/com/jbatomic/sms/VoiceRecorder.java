package com.jbatomic.sms;
import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.Locale;
/** Foreground-only recording, explicit stop/cancel and no automatic send. */
final class VoiceRecorder {
    interface Result{void ready(Uri uri);}
    private final Activity a;private final LinearLayout host;private final Result result;private MediaRecorder recorder;private File file;private boolean done=false;private long started;private final Handler timer=new Handler(Looper.getMainLooper());private TextView elapsed;private Wave wave;
    VoiceRecorder(Activity a,LinearLayout host,Result result){this.a=a;this.host=host;this.result=result;}
    @android.annotation.SuppressLint("MissingPermission")
    void start(){if(a.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){finish(false);return;}try{
        File dir=new File(a.getCacheDir(),"attachments");if(!dir.exists()&&!dir.mkdirs())throw new IOException();file=File.createTempFile("voice-",".amr",dir);
        recorder=Build.VERSION.SDK_INT>=31?new MediaRecorder(a):new MediaRecorder();recorder.setAudioSource(MediaRecorder.AudioSource.MIC);recorder.setOutputFormat(MediaRecorder.OutputFormat.AMR_NB);recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AMR_NB);recorder.setAudioEncodingBitRate(12200);recorder.setAudioSamplingRate(8000);recorder.setAudioChannels(1);recorder.setOutputFile(file.getAbsolutePath());recorder.setMaxDuration(61000);recorder.setMaxFileSize(120*1024);
        recorder.setOnErrorListener((r,w,e)->{finish(false);Ui.toast(a,Ui.t("Enregistrement interrompu","Recording interrupted"));});recorder.setOnInfoListener((r,w,e)->{if(w==MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED||w==MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED)finish(true);});recorder.prepare();recorder.start();started=SystemClock.elapsedRealtime();
        host.removeAllViews();host.setVisibility(View.VISIBLE);LinearLayout card=Ui.column(a);card.setPadding(Ui.dp(a,12),Ui.dp(a,8),Ui.dp(a,12),Ui.dp(a,8));card.setBackground(Ui.shape(a,Ui.PANEL,24));host.addView(card,new LinearLayout.LayoutParams(-1,-2));LinearLayout row=Ui.row(a);card.addView(row);TextView dot=Ui.text(a,"●",16,Ui.RED,true);row.addView(dot);elapsed=Ui.text(a,"  0:00",15,Ui.foreground(Ui.PANEL),true);row.addView(elapsed);wave=new Wave(a);row.addView(wave,new LinearLayout.LayoutParams(0,Ui.dp(a,32),1));TextView limit=Ui.text(a,"1:00",12,Ui.MUTED,false);row.addView(limit);
        LinearLayout actions=Ui.row(a);card.addView(actions);Ui.weight(Ui.button(a,actions,Ui.t("Annuler","Cancel"),this::cancel));Ui.weight(Ui.action(a,actions,Ui.t("Terminer ■","Finish ■"),Ui.BLUE,Ui.foreground(Ui.BLUE),()->finish(true)));timer.post(tick);
    }catch(Exception e){finish(false);Ui.toast(a,Ui.t("Impossible de démarrer le microphone","Cannot start microphone"));}}
    private final Runnable tick=new Runnable(){public void run(){if(done||recorder==null)return;long ms=SystemClock.elapsedRealtime()-started;if(ms>=60000){finish(true);return;}elapsed.setText(String.format(Locale.ROOT,"  %d:%02d",ms/60000,(ms/1000)%60));try{wave.add(recorder.getMaxAmplitude());}catch(RuntimeException ignored){}timer.postDelayed(this,80);}};
    void cancel(){finish(false);}
    private void finish(boolean keep){if(done)return;done=true;timer.removeCallbacksAndMessages(null);boolean valid=false;if(recorder!=null){try{recorder.stop();valid=true;}catch(RuntimeException ignored){}try{recorder.release();}catch(RuntimeException ignored){}recorder=null;}host.removeAllViews();host.setVisibility(View.GONE);if(keep&&valid&&file!=null&&file.length()>0&&file.length()<=128*1024&&!a.isFinishing()&&!a.isDestroyed()){try{byte[] bytes;try(InputStream in=new FileInputStream(file)){bytes=BoundedInput.read(in,128*1024+1);}if(!AmrFrames.valid(bytes))throw new IOException();Uri uri=androidx.core.content.FileProvider.getUriForFile(a,a.getPackageName()+".updates",file);result.ready(uri);return;}catch(Exception ignored){}}if(file!=null)file.delete();if(keep&&!a.isFinishing())Ui.toast(a,Ui.t("Enregistrement trop court ou indisponible","Recording too short or unavailable"));result.ready(null);}
    private static final class Wave extends View{final Paint paint=new Paint(3);final float[] values=new float[35];Wave(Activity a){super(a);}void add(int amp){System.arraycopy(values,1,values,0,values.length-1);values[values.length-1]=(float)Math.sqrt(Math.min(1,Math.max(0,amp)/32767f));invalidate();}@Override protected void onDraw(Canvas c){paint.setColor(Ui.BLUE);paint.setStrokeCap(Paint.Cap.ROUND);float step=getWidth()/(float)values.length;paint.setStrokeWidth(Math.max(1,step*.42f));float mid=getHeight()/2f;for(int i=0;i<values.length;i++){float h=Math.max(2,values[i]*mid*.9f);float x=step*(i+.5f);c.drawLine(x,mid-h,x,mid+h,paint);}}}
}