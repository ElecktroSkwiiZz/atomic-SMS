package com.jbatomic.sms;
import android.app.Activity;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.widget.*;
import android.view.View;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.concurrent.*;
final class GifPlayback {
    private static final ThreadPoolExecutor EXEC=new ThreadPoolExecutor(1,1,10,TimeUnit.SECONDS,new ArrayBlockingQueue<>(2),new ThreadPoolExecutor.DiscardOldestPolicy());
    private static java.lang.ref.WeakReference<AnimatedImageDrawable> active=new java.lang.ref.WeakReference<>(null);
    private static int generation;
    static void install(Activity a,ImageView image,TextView badge,Uri uri,Bitmap still){if(still==null)return;badge.setText("GIF ▶");badge.setContentDescription(Ui.t("Lire le GIF dans la conversation","Play GIF in conversation"));badge.setOnClickListener(v->{AnimatedImageDrawable old=active.get();if(old!=null)old.stop();int request=++generation;Context c=a.getApplicationContext();EXEC.execute(()->{try{byte[] bytes;try(InputStream in=c.getContentResolver().openInputStream(uri)){if(in==null)throw new IOException();bytes=BoundedInput.read(in,1024*1024+1);}if(bytes.length>1024*1024)throw new IOException("GIF too large");Drawable decoded=ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(bytes)),(decoder,info,source)->{int w=info.getSize().getWidth(),h=info.getSize().getHeight();if(w<=0||h<=0||w>4096||h>4096)throw new IllegalArgumentException("Invalid GIF dimensions");float factor=Math.min(1f,480f/Math.max(w,h));decoder.setTargetSize(Math.max(1,(int)(w*factor)),Math.max(1,(int)(h*factor)));});if(!(decoded instanceof AnimatedImageDrawable))throw new IOException("Not animated");AnimatedImageDrawable anim=(AnimatedImageDrawable)decoded;a.runOnUiThread(()->{if(request!=generation||a.isDestroyed()||!image.isAttachedToWindow()||!image.isShown())return;active=new java.lang.ref.WeakReference<>(anim);image.setImageDrawable(anim);anim.setRepeatCount(2);anim.start();badge.setText("GIF");image.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){public void onViewAttachedToWindow(View v){}public void onViewDetachedFromWindow(View v){anim.stop();image.removeOnAttachStateChangeListener(this);}});image.postDelayed(()->{anim.stop();if(image.getDrawable()==anim)image.setImageBitmap(still);badge.setText("GIF ▶");},15000);});}catch(Exception e){a.runOnUiThread(()->{if(!a.isDestroyed()&&image.isAttachedToWindow())Ui.toast(a,Ui.t("GIF non lisible en aperçu","GIF preview unavailable"));});}});});}
    static void stop(){generation++;AnimatedImageDrawable old=active.get();if(old!=null)old.stop();}
}