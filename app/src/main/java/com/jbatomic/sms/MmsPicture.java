package com.jbatomic.sms;
import android.content.Context;
import android.graphics.*;
import android.net.Uri;
import java.io.InputStream;
import java.util.List;
/** Small bitmap only; no external file grants or full-resolution notification payload. */
final class MmsPicture {
    static Bitmap notification(Context c,List<Uri> parts){
        int attempts=0;for(Uri u:parts){if(++attempts>8)break;try{String mime=c.getContentResolver().getType(u);if(mime==null||!mime.startsWith("image/"))continue;
            BitmapFactory.Options opt=new BitmapFactory.Options();opt.inJustDecodeBounds=true;try(InputStream in=c.getContentResolver().openInputStream(u)){if(in!=null)BitmapFactory.decodeStream(in,null,opt);}
            if(!MediaBounds.valid(opt.outWidth,opt.outHeight))continue;opt.inSampleSize=MediaBounds.sample(opt.outWidth,opt.outHeight,640);opt.inJustDecodeBounds=false;
            try(InputStream in=c.getContentResolver().openInputStream(u)){Bitmap b=in==null?null:BitmapFactory.decodeStream(in,null,opt);if(b!=null)return b;}
        }catch(Exception ignored){}}
        return null;
    }
}