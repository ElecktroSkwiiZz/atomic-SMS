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
/** Bounded, local-only thumbnails. No network requests or full-size decoding. */
final class MediaPreview {
    private static final class Result {final Bitmap bitmap;final String kind;Result(Bitmap b,String k){bitmap=b;kind=k;}}
    private static final LruCache<String,Result> CACHE=new LruCache<String,Result>(12*1024*1024){@Override protected int sizeOf(String k,Result r){return r.bitmap==null?256:r.bitmap.getAllocationByteCount()+256;}};
    private static final ThreadPoolExecutor EXEC=new ThreadPoolExecutor(1,2,20,TimeUnit.SECONDS,new ArrayBlockingQueue<>(48),new ThreadPoolExecutor.DiscardOldestPolicy());
    static void add(Activity a,LinearLayout parent,Uri uri,boolean draft,Runnable open){add(a,parent,uri,draft,open,null);}
    static void add(Activity a,LinearLayout parent,Uri uri,boolean draft,Runnable open,Runnable longPress){
        FrameLayout card=new FrameLayout(a);card.setBackground(Ui.shape(a,Ui.PANEL,Math.max(12,Ui.rounding)));card.setClipToOutline(true);LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-2,-2);cp.setMargins(0,Ui.dp(a,3),0,Ui.dp(a,3));parent.addView(card,cp);
        int width=Math.min(Ui.dp(a,draft?250:340),Math.round(a.getResources().getDisplayMetrics().widthPixels*(draft?.65f:.71f)));int maxH=Ui.dp(a,draft?Math.max(85,Math.min(164,a.getResources().getConfiguration().screenHeightDp/4)):320);
        ImageView thumb=new ImageView(a);thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);thumb.setVisibility(View.GONE);card.addView(thumb,new FrameLayout.LayoutParams(width,Math.min(maxH,width),Gravity.CENTER));
        TextView label=Ui.text(a,Ui.t("Pièce jointe · ouvrir","Attachment · open"),13,Ui.foreground(Ui.PANEL),true);label.setPadding(Ui.dp(a,12),Ui.dp(a,12),Ui.dp(a,12),Ui.dp(a,12));card.addView(label,new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));card.setOnClickListener(v->open.run());card.setFocusable(true);card.setContentDescription(Ui.t("Ouvrir la pièce jointe","Open attachment"));if(longPress!=null){View.OnLongClickListener action=v->{longPress.run();return true;};card.setOnLongClickListener(action);thumb.setOnLongClickListener(action);thumb.setOnClickListener(v->open.run());label.setOnLongClickListener(action);label.setOnClickListener(v->open.run());}
        if(VoiceFormat.isRecording(a,uri)){installAudio(a,card,thumb,label,uri,width);return;}
        String key=uri.toString();Result existing=CACHE.get(key);if(existing!=null){if("audio".equals(existing.kind)){installAudio(a,card,thumb,label,uri,width);return;}bind(a,card,thumb,label,existing,width,maxH);if("gif".equals(existing.kind))GifPlayback.install(a,thumb,label,uri,existing.bitmap);return;}
        android.content.Context c=a.getApplicationContext();EXEC.execute(()->{
            Bitmap bitmap=null;String kind="file";
            try{String mime=VoiceFormat.mime(c,uri);if(mime!=null&&mime.startsWith("image/")){kind=mime.equals("image/gif")?"gif":"image";BitmapFactory.Options opt=new BitmapFactory.Options();opt.inJustDecodeBounds=true;try(InputStream in=c.getContentResolver().openInputStream(uri)){if(in!=null)BitmapFactory.decodeStream(in,null,opt);}if(opt.outWidth>0&&opt.outHeight>0){opt.inSampleSize=1;while(Math.max(opt.outWidth,opt.outHeight)/opt.inSampleSize>768)opt.inSampleSize*=2;opt.inJustDecodeBounds=false;try(InputStream in=c.getContentResolver().openInputStream(uri)){if(in!=null)bitmap=BitmapFactory.decodeStream(in,null,opt);}}}
                else if(mime!=null&&mime.startsWith("video/")){kind="video";try{bitmap=c.getContentResolver().loadThumbnail(uri,new android.util.Size(480,360),null);}catch(Exception ignored){}}
                else if(mime!=null&&mime.startsWith("audio/"))kind="audio";
            }catch(Exception ignored){}
            Result result=new Result(bitmap,kind);if(bitmap!=null||kind.equals("audio"))CACHE.put(key,result);
            a.runOnUiThread(()->{if(!a.isDestroyed()){if("audio".equals(result.kind)){installAudio(a,card,thumb,label,uri,width);return;}bind(a,card,thumb,label,result,width,maxH);if("gif".equals(result.kind))GifPlayback.install(a,thumb,label,uri,result.bitmap);}});
        });
    }
    private static void installAudio(Activity a,FrameLayout card,ImageView thumb,TextView label,Uri uri,int width){card.removeAllViews();card.setOnClickListener(null);card.setFocusable(false);card.setContentDescription(null);card.addView(VoicePlayer.view(a,uri,width),new FrameLayout.LayoutParams(width,-2));}
    private static void bind(Activity a,FrameLayout card,ImageView thumb,TextView label,Result result,int width,int maxH){
        Bitmap b=result.bitmap;if(b!=null){float scale=Math.min((float)width/b.getWidth(),(float)maxH/b.getHeight());int w=Math.max(1,Math.round(b.getWidth()*scale)),h=Math.max(1,Math.round(b.getHeight()*scale));thumb.setLayoutParams(new FrameLayout.LayoutParams(w,h,Gravity.CENTER));thumb.setImageBitmap(b);thumb.setVisibility(View.VISIBLE);if(result.kind.equals("video")||result.kind.equals("gif")){label.setText(result.kind.equals("video")?"▶":"GIF");label.setTextColor(0xffffffff);label.setBackground(Ui.shape(a,0xc0202020,16));FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,result.kind.equals("video")?Gravity.CENTER:Gravity.BOTTOM|Gravity.END);lp.setMargins(0,0,Ui.dp(a,6),Ui.dp(a,6));label.setLayoutParams(lp);}else label.setVisibility(View.GONE);}
        else{label.setText(result.kind.equals("audio")?Ui.t("♫  Audio · écouter","♫  Audio · listen"):result.kind.equals("video")?Ui.t("▶  Vidéo · ouvrir","▶  Video · open"):Ui.t("Pièce jointe · ouvrir","Attachment · open"));}
    }
}
