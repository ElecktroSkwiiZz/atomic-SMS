package com.jbatomic.sms;
import android.app.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.util.concurrent.*;
/** Internal local media viewer; external applications are never launched implicitly. */
final class MediaViewer {
    private static final ExecutorService EXEC=Executors.newSingleThreadExecutor();
    private final Activity a;private final Uri uri;private Dialog dialog;private VideoView video;private AnimatedImageDrawable animation;private volatile boolean closed;private Future<?> task;
    MediaViewer(Activity a,Uri uri){this.a=a;this.uri=uri;}
    void show(){
        dialog=new Dialog(a,android.R.style.Theme_Material_NoActionBar);dialog.setOnDismissListener(d->release());
        LinearLayout root=new LinearLayout(a);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(0xff080c12);root.setFitsSystemWindows(true);
        LinearLayout bar=new LinearLayout(a);bar.setGravity(Gravity.CENTER_VERTICAL);bar.setPadding(Ui.dp(a,12),Ui.dp(a,8),Ui.dp(a,12),Ui.dp(a,8));root.addView(bar,new LinearLayout.LayoutParams(-1,-2));
        TextView back=Ui.text(a,"‹",30,0xffffffff,true);back.setGravity(Gravity.CENTER);back.setContentDescription(Ui.t("Fermer","Close"));bar.addView(back,new LinearLayout.LayoutParams(Ui.dp(a,48),Ui.dp(a,48)));back.setOnClickListener(v->dismiss());
        TextView title=Ui.text(a,Ui.t("Pièce jointe MMS","MMS attachment"),18,0xffffffff,true);bar.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        FrameLayout content=new FrameLayout(a);root.addView(content,new LinearLayout.LayoutParams(-1,0,1));TextView status=Ui.text(a,Ui.t("Chargement…","Loading…"),15,0xffd5e0eb,false);status.setGravity(Gravity.CENTER);content.addView(status,new FrameLayout.LayoutParams(-1,-1));
        dialog.setContentView(root);dialog.show();Window w=dialog.getWindow();if(w!=null){w.setLayout(-1,-1);w.setStatusBarColor(0xff080c12);w.setNavigationBarColor(0xff080c12);w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);}
        task=EXEC.submit(()->{try{
            String mime=VoiceFormat.mime(a.getApplicationContext(),uri);
            if(mime!=null&&mime.startsWith("image/")){
                Drawable drawable=ImageDecoder.decodeDrawable(ImageDecoder.createSource(a.getContentResolver(),uri),(decoder,info,source)->{int width=info.getSize().getWidth(),height=info.getSize().getHeight();int[] size=MediaBounds.fit(width,height,"image/gif".equals(mime)?720:2048);decoder.setTargetSize(size[0],size[1]);});
                a.runOnUiThread(()->{if(!live())return;content.removeAllViews();ZoomImage image=new ZoomImage(a);content.addView(image,new FrameLayout.LayoutParams(-1,-1));image.setImageDrawable(drawable);image.setContentDescription(Ui.t("Photo MMS · pincer pour zoomer","MMS photo · pinch to zoom"));if(drawable instanceof AnimatedImageDrawable){animation=(AnimatedImageDrawable)drawable;animation.start();}});
            }else if(mime!=null&&mime.startsWith("video/"))a.runOnUiThread(()->{if(!live())return;content.removeAllViews();video=new VideoView(a);content.addView(video,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));MediaController controls=new MediaController(a);controls.setAnchorView(video);video.setMediaController(controls);video.setOnErrorListener((p,what,extra)->{if(live())Ui.toast(a,Ui.t("Vidéo non lisible","Video cannot be played"));return true;});video.setVideoURI(uri);video.start();});
            else if(mime!=null&&mime.startsWith("audio/"))a.runOnUiThread(()->{if(!live())return;content.removeAllViews();content.addView(VoicePlayer.view(a,uri,Math.min(Ui.dp(a,360),a.getResources().getDisplayMetrics().widthPixels-Ui.dp(a,24))),new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));});
            else a.runOnUiThread(()->{if(live())status.setText(Ui.t("Format non pris en charge par la visionneuse interne","Format not supported by the internal viewer"));});
        }catch(Exception e){a.runOnUiThread(()->{if(live())status.setText(Ui.t("Impossible de lire cette pièce jointe","Unable to read this attachment"));});}});
    }
    private boolean live(){return !closed&&!a.isDestroyed()&&dialog!=null&&dialog.isShowing();}
    void dismiss(){if(dialog!=null)dialog.dismiss();release();}
    private void release(){if(closed)return;closed=true;if(task!=null)task.cancel(true);if(animation!=null)animation.stop();if(video!=null)video.stopPlayback();VoicePlayer.stop();}
    private static final class ZoomImage extends ImageView {
        private float zoom=1,lastX,lastY;private final ScaleGestureDetector pinch;private final GestureDetector taps;
        ZoomImage(Activity a){super(a);setScaleType(ScaleType.FIT_CENTER);pinch=new ScaleGestureDetector(a,new ScaleGestureDetector.SimpleOnScaleGestureListener(){@Override public boolean onScale(ScaleGestureDetector d){setZoom(zoom*d.getScaleFactor());return true;}});taps=new GestureDetector(a,new GestureDetector.SimpleOnGestureListener(){@Override public boolean onDown(android.view.MotionEvent e){return true;}@Override public boolean onDoubleTap(android.view.MotionEvent e){setZoom(zoom>1?1:2.5f);return true;}});}
        private void setZoom(float z){zoom=Math.max(1,Math.min(4,z));setScaleX(zoom);setScaleY(zoom);clamp(getTranslationX(),getTranslationY());}
        private void clamp(float x,float y){float mx=getWidth()*(zoom-1)/2f,my=getHeight()*(zoom-1)/2f;setTranslationX(Math.max(-mx,Math.min(mx,x)));setTranslationY(Math.max(-my,Math.min(my,y)));}
        @Override public boolean onTouchEvent(android.view.MotionEvent e){pinch.onTouchEvent(e);taps.onTouchEvent(e);float x=e.getRawX(),y=e.getRawY();if(e.getActionMasked()==MotionEvent.ACTION_MOVE&&e.getPointerCount()==1&&!pinch.isInProgress()&&zoom>1)clamp(getTranslationX()+x-lastX,getTranslationY()+y-lastY);lastX=x;lastY=y;if(e.getActionMasked()==MotionEvent.ACTION_UP)performClick();return true;}
        @Override public boolean performClick(){super.performClick();return true;}
    }
}