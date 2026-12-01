package com.jbatomic.sms;
import android.app.Activity;
import android.net.Uri;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.view.*;
import android.widget.*;
import android.util.LruCache;
import java.io.InputStream;
import java.util.concurrent.*;
/** Local, bounded thumbnails. Never fetch network content or decode full-size media. */
final class MediaPreview {
    private static final LruCache<String,Bitmap> CACHE=new LruCache<String,Bitmap>(8*1024*1024){@Override protected int sizeOf(String k,Bitmap b){return b.getAllocationByteCount();}};
    private static final ThreadPoolExecutor EXEC=new ThreadPoolExecutor(1,2,20,TimeUnit.SECONDS,new ArrayBlockingQueue<>(48),new ThreadPoolExecutor.DiscardPolicy());
    static void add(Activity a,LinearLayout parent,Uri uri,Runnable open){
        LinearLayout card=Ui.column(a);card.setPadding(Ui.dp(a,4),Ui.dp(a,4),Ui.dp(a,4),Ui.dp(a,4));card.setBackground(Ui.shape(a,Ui.PANEL,12));LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-2,-2);cp.topMargin=Ui.dp(a,4);parent.addView(card,cp);
        ImageView thumb=new ImageView(a);thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);thumb.setVisibility(View.GONE);card.addView(thumb,new LinearLayout.LayoutParams(Ui.dp(a,168),Ui.dp(a,104)));
        TextView label=Ui.text(a,Ui.t("Pièce jointe · ouvrir","Attachment · open"),12,Ui.foreground(Ui.PANEL),true);label.setPadding(Ui.dp(a,6),Ui.dp(a,6),Ui.dp(a,6),Ui.dp(a,6));card.addView(label);card.setOnClickListener(v->open.run());card.setFocusable(true);card.setContentDescription(Ui.t("Ouvrir la pièce jointe","Open attachment"));
        final String key=uri.toString();Bitmap existing=CACHE.get(key);if(existing!=null){thumb.setImageBitmap(existing);thumb.setVisibility(View.VISIBLE);label.setText(Ui.t("Aperçu · ouvrir","Preview · open"));return;}
        android.content.Context c=a.getApplicationContext();EXEC.execute(()->{
            Bitmap result=null;String kind=Ui.t("Pièce jointe · ouvrir","Attachment · open");
            try{String mime=c.getContentResolver().getType(uri);if(mime!=null&&mime.startsWith("image/")){kind=Ui.t("Image · ouvrir","Image · open");BitmapFactory.Options opt=new BitmapFactory.Options();opt.inJustDecodeBounds=true;try(InputStream in=c.getContentResolver().openInputStream(uri)){if(in!=null)BitmapFactory.decodeStream(in,null,opt);}if(opt.outWidth>0&&opt.outHeight>0){opt.inSampleSize=1;while(Math.max(opt.outWidth,opt.outHeight)/opt.inSampleSize>512)opt.inSampleSize*=2;opt.inJustDecodeBounds=false;try(InputStream in=c.getContentResolver().openInputStream(uri)){if(in!=null)result=BitmapFactory.decodeStream(in,null,opt);}}}
                else if(mime!=null&&mime.startsWith("video/")){kind=Ui.t("▶ Vidéo · ouvrir","▶ Video · open");try{result=c.getContentResolver().loadThumbnail(uri,new android.util.Size(320,180),null);}catch(Exception ignored){}}
                else if(mime!=null&&mime.startsWith("audio/"))kind=Ui.t("Audio · écouter","Audio · listen");
            }catch(Exception ignored){}
            if(result!=null)CACHE.put(key,result);final Bitmap b=result;final String text=kind;
            a.runOnUiThread(()->{if(a.isDestroyed()||!card.isAttachedToWindow())return;label.setText(text);if(b!=null){thumb.setImageBitmap(b);thumb.setVisibility(View.VISIBLE);}});
        });
    }
}
