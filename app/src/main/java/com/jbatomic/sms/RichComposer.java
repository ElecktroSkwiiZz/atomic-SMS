package com.jbatomic.sms;
import android.content.Context;
import android.os.Bundle;
import android.view.inputmethod.*;
import android.widget.EditText;
final class RichComposer extends EditText {
    interface Receiver {boolean receive(InputContentInfo info,int flags);}
    private final Receiver receiver;
    RichComposer(Context c,Receiver receiver){super(c);this.receiver=receiver;}
    @Override public InputConnection onCreateInputConnection(EditorInfo info){
        InputConnection original=super.onCreateInputConnection(info);if(original==null)return null;
        info.contentMimeTypes=new String[]{"image/gif","image/png","image/webp","image/jpeg"};
        return new InputConnectionWrapper(original,false){@Override public boolean commitContent(InputContentInfo content,int flags,Bundle options){return content!=null&&receiver.receive(content,flags);}};
    }
}
