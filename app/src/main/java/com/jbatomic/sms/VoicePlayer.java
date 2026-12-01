package com.jbatomic.sms;
import android.app.Activity;
import android.content.Context;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.content.res.ColorStateList;
import java.util.*;
/** One shared player; recycled conversation rows reconnect to the current URI. */
final class VoicePlayer {
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static final Set<Card> cards=Collections.newSetFromMap(new WeakHashMap<>());
    private static MediaPlayer player;private static Uri current;private static boolean ready=false,wanted=false;private static int duration=0;
    private static AudioManager manager;private static AudioFocusRequest focus;
    private static final android.util.LruCache<String,Integer> DURATIONS=new android.util.LruCache<>(256);
    private static final java.util.concurrent.ThreadPoolExecutor META=new java.util.concurrent.ThreadPoolExecutor(1,1,10,java.util.concurrent.TimeUnit.SECONDS,new java.util.concurrent.ArrayBlockingQueue<>(32),new java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy());
    static View view(Activity a,Uri uri,int width){return new Card(a,uri,width);}
    static void stop(){MAIN.removeCallbacks(tick);if(player!=null){try{player.release();}catch(RuntimeException ignored){}player=null;}current=null;ready=false;wanted=false;duration=0;if(manager!=null&&focus!=null)manager.abandonAudioFocusRequest(focus);manager=null;focus=null;update();}
    private static void fail(Activity a){stop();if(!a.isDestroyed())Ui.toast(a,Ui.t("Lecture audio impossible","Unable to play audio"));}
    private static void play(Activity a,Uri uri){if(current!=null&&current.equals(uri)&&player!=null){if(!ready){stop();return;}try{if(player.isPlaying()){player.pause();wanted=false;}else{if(!requestFocus(a)){fail(a);return;}player.start();wanted=true;}update();MAIN.removeCallbacks(tick);if(wanted)MAIN.post(tick);}catch(RuntimeException e){fail(a);}return;}
        stop();if(!requestFocus(a)){fail(a);return;}try{MediaPlayer p=new MediaPlayer();player=p;current=uri;wanted=true;p.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());p.setDataSource(a,uri);p.setOnPreparedListener(x->{if(player!=x)return;ready=true;duration=x.getDuration();DURATIONS.put(uri.toString(),duration);if(wanted)try{x.start();}catch(RuntimeException e){fail(a);return;}update();MAIN.post(tick);});p.setOnCompletionListener(x->{if(player==x)stop();});p.setOnErrorListener((x,w,e)->{if(player==x)fail(a);return true;});p.prepareAsync();update();}catch(Exception e){fail(a);}
    }
    private static boolean requestFocus(Activity a){if(manager!=null&&focus!=null)return true;manager=a.getSystemService(AudioManager.class);if(manager==null)return false;focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).setOnAudioFocusChangeListener(change->{if(change==AudioManager.AUDIOFOCUS_LOSS||change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)stop();},MAIN).build();return manager.requestAudioFocus(focus)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;}
    private static int position(){try{return player!=null&&ready?player.getCurrentPosition():0;}catch(RuntimeException e){return 0;}}
    private static final Runnable tick=new Runnable(){public void run(){update();if(player!=null&&wanted)MAIN.postDelayed(this,200);}};
    private static void update(){for(Card c:new ArrayList<>(cards))if(c!=null)c.refresh();}
    private static String time(int ms){int s=Math.max(0,ms/1000);return String.format(Locale.ROOT,"%d:%02d",s/60,s%60);}
    private static final class Card extends LinearLayout{
        final Activity a;final Uri uri;final TextView play,stamp;final SeekBar seek;boolean dragging=false;
        Card(Activity a,Uri u,int width){super(a);this.a=a;uri=u;setOrientation(VERTICAL);setPadding(Ui.dp(a,8),Ui.dp(a,6),Ui.dp(a,8),Ui.dp(a,6));setBackground(Ui.shape(a,Ui.PANEL,18));LinearLayout row=Ui.row(a);addView(row,new LayoutParams(-1,-2));play=Ui.text(a,"▶",22,Ui.foreground(Ui.BLUE),true);Ui.center(play);Ui.surface(a,play,Ui.BLUE,24);row.addView(play,new LayoutParams(Ui.dp(a,44),Ui.dp(a,44)));play.setFocusable(true);play.setOnClickListener(v->VoicePlayer.play(a,uri));LinearLayout info=Ui.column(a);info.setPadding(Ui.dp(a,8),0,0,0);row.addView(info,new LayoutParams(0,-2,1));TextView title=Ui.text(a,Ui.t("Message vocal","Voice message"),13,Ui.foreground(Ui.PANEL),true);info.addView(title);seek=new SeekBar(a);seek.setMax(1000);seek.setProgressTintList(ColorStateList.valueOf(Ui.BLUE));seek.setThumbTintList(ColorStateList.valueOf(Ui.BLUE));seek.setContentDescription(Ui.t("Position de lecture","Playback position"));info.addView(seek,new LayoutParams(-1,Ui.dp(a,32)));stamp=Ui.text(a,"0:00",11,Ui.MUTED,false);info.addView(stamp);seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar s){dragging=true;}public void onProgressChanged(SeekBar s,int progress,boolean user){if(user&&ready&&uri.equals(current)&&duration>0)stamp.setText(time((int)((long)duration*progress/1000))+" / "+time(duration));}public void onStopTrackingTouch(SeekBar s){if(ready&&uri.equals(current)&&player!=null)try{player.seekTo((int)((long)duration*s.getProgress()/1000));}catch(RuntimeException ignored){}dragging=false;refresh();}});refresh();if(DURATIONS.get(uri.toString())==null){Context c=a.getApplicationContext();META.execute(()->{try(MediaMetadataRetriever r=new MediaMetadataRetriever()){r.setDataSource(c,uri);String d=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);if(d!=null)DURATIONS.put(uri.toString(),Integer.parseInt(d));}catch(Exception ignored){}MAIN.post(()->{if(!a.isDestroyed()&&isAttachedToWindow())refresh();});});}}
        @Override protected void onAttachedToWindow(){super.onAttachedToWindow();cards.add(this);refresh();}
        @Override protected void onDetachedFromWindow(){cards.remove(this);super.onDetachedFromWindow();}
        void refresh(){boolean active=uri.equals(current)&&player!=null,playing=active&&ready&&wanted;play.setText(active&&!ready?"…":playing?"Ⅱ":"▶");play.setContentDescription(playing?Ui.t("Pause","Pause"):Ui.t("Écouter le vocal","Play voice message"));seek.setEnabled(active&&ready);Integer known=DURATIONS.get(uri.toString());int total=active&&ready?duration:known==null?0:known;int pos=active&&ready?position():0;if(!dragging){seek.setProgress(total>0?(int)Math.min(1000,(long)pos*1000/total):0);stamp.setText(active&&!ready?Ui.t("Chargement…","Loading…"):time(pos)+(total>0?" / "+time(total):""));}}
    }
}