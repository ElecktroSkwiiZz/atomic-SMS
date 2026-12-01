package com.jbatomic.sms;
import android.app.Activity;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.provider.ContactsContract;
import android.util.LruCache;
import android.widget.TextView;
import java.util.Locale;
import java.util.concurrent.*;
final class ContactPhotos {
    private static final LruCache<String,Bitmap> CACHE=new LruCache<String,Bitmap>(2*1024*1024){protected int sizeOf(String k,Bitmap b){return b.getAllocationByteCount();}};
    private static final LruCache<String,Boolean> MISSING=new LruCache<>(512);
    private static final ThreadPoolExecutor EXEC=new ThreadPoolExecutor(1,1,10,TimeUnit.SECONDS,new ArrayBlockingQueue<>(64),new ThreadPoolExecutor.DiscardOldestPolicy());
    static void clear(){CACHE.evictAll();MISSING.evictAll();}
    static void bind(Activity a,TextView view,String number,String name,int bg,int fg){
        String key=Messages.normalized(number);view.setTag(key);view.setTextColor(fg);view.setBackground(Ui.shape(a,bg,50));view.setText(name==null||name.isEmpty()?"?":name.substring(0,name.offsetByCodePoints(0,1)).toUpperCase(Locale.ROOT));
        if(a.checkSelfPermission(android.Manifest.permission.READ_CONTACTS)!=android.content.pm.PackageManager.PERMISSION_GRANTED||key.isEmpty())return;
        Bitmap cached=CACHE.get(key);if(cached!=null){paint(a,view,cached);return;}if(MISSING.get(key)!=null)return;
        Context c=a.getApplicationContext();EXEC.execute(()->{Bitmap result=null;try(Cursor x=c.getContentResolver().query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI,Uri.encode(number)),new String[]{ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI},null,null,null)){if(x!=null&&x.moveToFirst()&&!x.isNull(0)){Uri uri=Uri.parse(x.getString(0));Bitmap raw=c.getContentResolver().loadThumbnail(uri,new android.util.Size(96,96),null);if(raw!=null){result=Bitmap.createBitmap(96,96,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(result);Paint p=new Paint(3);BitmapShader shader=new BitmapShader(raw,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);float scale=Math.max(96f/raw.getWidth(),96f/raw.getHeight());Matrix matrix=new Matrix();matrix.setScale(scale,scale);matrix.postTranslate((96-raw.getWidth()*scale)/2,(96-raw.getHeight()*scale)/2);shader.setLocalMatrix(matrix);p.setShader(shader);canvas.drawCircle(48,48,48,p);}}}catch(Exception ignored){}
            if(result==null){MISSING.put(key,true);return;}CACHE.put(key,result);Bitmap image=result;a.runOnUiThread(()->{if(!a.isDestroyed()&&key.equals(view.getTag())&&view.isAttachedToWindow()&&a.checkSelfPermission(android.Manifest.permission.READ_CONTACTS)==android.content.pm.PackageManager.PERMISSION_GRANTED)paint(a,view,image);});});
    }
    private static void paint(Activity a,TextView view,Bitmap image){view.setText("");view.setBackground(new BitmapDrawable(a.getResources(),image));}
}