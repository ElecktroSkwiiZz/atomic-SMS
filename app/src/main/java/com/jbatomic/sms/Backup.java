package com.jbatomic.sms;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.util.Xml;
import org.xmlpull.v1.*;
import java.io.*;
import java.util.*;
final class Backup {
    private static final int MAX_BYTES=64*1024*1024, MAX_ROWS=200000;
    static int exportSms(Context c,Uri u)throws Exception{
        try(OutputStream out=c.getContentResolver().openOutputStream(u,"wt")){if(out==null)throw new IOException("Storage unavailable");return exportSms(c,out);}}
    static int exportSms(Context c,OutputStream out)throws Exception{
        int n=0;try(Cursor x=c.getContentResolver().query(Messages.SMS,null,null,null,"date ASC")){
            if(out==null||x==null)throw new IOException("Storage unavailable");
            XmlSerializer s=Xml.newSerializer();s.setOutput(out,"UTF-8");s.startDocument("UTF-8",true);s.startTag(null,"smses");s.attribute(null,"count",String.valueOf(x.getCount()));
            while(x.moveToNext()){s.startTag(null,"sms");for(String col:new String[]{"address","body","date","date_sent","type","read","status","sub_id"})s.attribute(null,col,Messages.str(x,col));s.endTag(null,"sms");n++;}
            s.endTag(null,"smses");s.endDocument();s.flush();
        }return n;
    }
    static String key(String a,String b,String d,String t){return a.length()+":"+a+b.length()+":"+b+d.length()+":"+d+t;}
    static int importSms(Context c,Uri u)throws Exception{
        if(!Messages.role(c))throw new SecurityException("Default SMS role required");
        byte[] raw;try(InputStream in=c.getContentResolver().openInputStream(u)){if(in==null)throw new IOException();raw=BoundedInput.read(in,MAX_BYTES+1);}
        return importSms(c,raw);}
    static int importSms(Context c,byte[] raw)throws Exception{
        if(!Messages.role(c))throw new SecurityException("Default SMS role required");if(raw.length>MAX_BYTES)throw new IOException("Backup too large");
        parse(raw,null);
        Set<String> seen=new HashSet<>();try(Cursor x=c.getContentResolver().query(Messages.SMS,new String[]{"address","body","date","type"},null,null,null)){
            if(x==null)throw new IOException("Cannot read SMS");
            while(x.moveToNext()){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();seen.add(key(Messages.str(x,"address"),Messages.str(x,"body"),Messages.str(x,"date"),Messages.str(x,"type")));}
        }
        final int[] count={0};
        parse(raw,v->{String k=key(v.getAsString("address"),v.getAsString("body"),v.getAsString("date"),v.getAsString("type"));if(!seen.contains(k)){if(!Messages.role(c))throw new SecurityException("Default SMS role required");if(c.getContentResolver().insert(Messages.SMS,v)!=null){seen.add(k);count[0]++;}}});
        return count[0];
    }
    private interface RowSink {void accept(ContentValues row)throws Exception;}
    private static void parse(byte[] raw,RowSink sink)throws Exception{
        XmlPullParser p=Xml.newPullParser();p.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL,false);p.setInput(new ByteArrayInputStream(raw),"UTF-8");
        int count=0;boolean root=false;
        for(int event=p.getEventType();event!=XmlPullParser.END_DOCUMENT;event=p.nextToken()){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            if(event==XmlPullParser.DOCDECL)throw new IOException("DOCTYPE not permitted");
            if(event!=XmlPullParser.START_TAG)continue;
            if(p.getDepth()==1){if(!"smses".equals(p.getName()))throw new IOException("Unsupported backup");root=true;}
            if(p.getDepth()!=2||!"sms".equals(p.getName()))continue;
            if(++count>MAX_ROWS)throw new IOException("Too many messages");
            String a=p.getAttributeValue(null,"address"),b=p.getAttributeValue(null,"body"),d=p.getAttributeValue(null,"date"),t=p.getAttributeValue(null,"type");
            if(a==null||b==null||d==null||t==null)throw new IOException("Invalid SMS");
            long date=Long.parseLong(d);int type=Integer.parseInt(t);if(date<0||type<1||type>6)throw new IOException("Invalid SMS type/date");
            if(sink==null)continue;
            ContentValues v=new ContentValues();v.put("address",a);v.put("body",b);v.put("date",date);v.put("type",type);v.put("read","0".equals(p.getAttributeValue(null,"read"))?0:1);v.put("seen",1);
            // Subscription IDs are device-local. Never silently assign a restored message to another SIM.
            v.put("sub_id",-1);sink.accept(v);
        }if(!root)throw new IOException("Invalid XML");
    }
}
