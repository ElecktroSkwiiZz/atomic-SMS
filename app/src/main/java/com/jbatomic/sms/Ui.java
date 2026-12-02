package com.jbatomic.sms;
import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.*;
import android.widget.*;
final class Ui {
    static int BG=0xff0c1422,PANEL=0xff17263a,BLUE=0xff38bdf8,TEXT=0xfff5faff,MUTED=0xffa6b8cf,GREEN=0xff22c88b; static final int RED=0xffea5262; static int rounding=20,keyHeight=56; static float scale=1f; static boolean letters=true,haptic=false;
    static android.content.SharedPreferences appearance(Activity a){return a.getSharedPreferences("appearance",0);}
    static int foreground(int color){return android.graphics.Color.luminance(color)>0.42?0xff101820:0xffffffff;}
    static void load(Activity a){
        android.content.SharedPreferences p=appearance(a);
        BG=p.getInt("bg",0xff0c1422);PANEL=p.getInt("panel",0xff17263a);BLUE=p.getInt("accent",0xff38bdf8);GREEN=p.getInt("call",0xff22c88b);
        TEXT=foreground(BG);MUTED=TEXT==0xffffffff?0xffa6b8cf:0xff43536a;
        rounding=p.getInt("round",20);keyHeight=p.getInt("keyHeight",56);scale=p.getFloat("scale",1f);letters=p.getBoolean("letters",true);haptic=p.getBoolean("haptic",false);
        a.getWindow().setStatusBarColor(BG);a.getWindow().setNavigationBarColor(BG);
        int flags=TEXT==0xffffffff?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;a.getWindow().getDecorView().setSystemUiVisibility(flags);
    }
    static int mix(int a,int b){return android.graphics.Color.rgb((android.graphics.Color.red(a)*3+android.graphics.Color.red(b))/4,(android.graphics.Color.green(a)*3+android.graphics.Color.green(b))/4,(android.graphics.Color.blue(a)*3+android.graphics.Color.blue(b))/4);}
    static boolean fr(){return java.util.Locale.getDefault().getLanguage().equals("fr");}
    static String t(String f,String e){return fr()?f:e;}
    static int dp(Activity a,int n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
    static void passiveRow(View v){v.setClickable(false);v.setLongClickable(false);v.setFocusable(false);if(v instanceof ViewGroup){ViewGroup group=(ViewGroup)v;group.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);for(int i=0;i<group.getChildCount();i++)passiveRow(group.getChildAt(i));}}
    // Native dialog semantics, with a single app-owned visual theme.
    static int dialogTheme(Activity a){int panel=appearance(a).getInt("panel",0xff17263a);return foreground(panel)==0xffffffff?R.style.AtomicDialogDark:R.style.AtomicDialogLight;}
    static android.app.AlertDialog.Builder dialog(Activity a){return new android.app.AlertDialog.Builder(a,dialogTheme(a)){
        @Override public android.app.AlertDialog show(){android.app.AlertDialog d=super.show();styleDialog(a,d);return d;}
    };}
    static void styleDialog(Activity a,android.app.AlertDialog d){
        if(d.getWindow()==null)return;
        int panel=appearance(a).getInt("panel",0xff17263a);
        int accent=appearance(a).getInt("accent",0xff38bdf8);
        int fg=foreground(panel);
        if(Math.abs(android.graphics.Color.luminance(panel)-android.graphics.Color.luminance(accent))<0.24f)accent=fg;
        android.graphics.drawable.InsetDrawable inset=new android.graphics.drawable.InsetDrawable(shape(a,panel,Math.max(16,Math.min(rounding,28))),dp(a,16),dp(a,8),dp(a,16),dp(a,8));
        d.getWindow().setBackgroundDrawable(inset);d.getWindow().setDimAmount(0.52f);
        for(int which:new int[]{android.app.AlertDialog.BUTTON_POSITIVE,android.app.AlertDialog.BUTTON_NEGATIVE,android.app.AlertDialog.BUTTON_NEUTRAL}){Button button=d.getButton(which);if(button!=null){button.setAllCaps(false);button.setTextColor(accent);button.setMinHeight(dp(a,48));}}
        ListView list=d.getListView();if(list!=null){list.setDivider(null);list.setSelector(new RippleDrawable(ColorStateList.valueOf(0x3038bdf8),null,shape(a,0xffffffff,12)));}
    }
    static EditText dialogInput(Activity a){
        EditText e=new EditText(new android.view.ContextThemeWrapper(a,dialogTheme(a)));int panel=appearance(a).getInt("panel",0xff17263a),fg=foreground(panel);
        e.setTextColor(fg);e.setHintTextColor(fg==0xffffffff?0xffa6b8cf:0xff43536a);e.setBackgroundTintList(ColorStateList.valueOf(appearance(a).getInt("accent",0xff38bdf8)));e.setPadding(dp(a,12),dp(a,10),dp(a,12),dp(a,10));e.setMinHeight(dp(a,48));return e;
    }
    static LinearLayout column(Activity a){LinearLayout l=new LinearLayout(a);l.setOrientation(LinearLayout.VERTICAL);return l;}
    static LinearLayout row(Activity a){LinearLayout l=new LinearLayout(a);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    static GradientDrawable shape(Activity a,int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(a,radius));return d;}
    static void surface(Activity a,View v,int color,int radius){v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x30ffffff),shape(a,color,radius),null));}
    static LinearLayout frame(Activity a){
        load(a);LinearLayout l=column(a);l.setBackgroundColor(BG);
        l.setOnApplyWindowInsetsListener((v,i)->{
            if(android.os.Build.VERSION.SDK_INT>=30){android.graphics.Insets b=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());v.setPadding(b.left,b.top,b.right,b.bottom);}
            else v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
            return i;
        });
        a.setContentView(l);l.requestApplyInsets();return l;
    }
    static LinearLayout content(Activity a,LinearLayout frame){
        ScrollView scroll=new ScrollView(a);scroll.setFillViewport(true);
        frame.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout l=column(a);int p=dp(a,16);l.setPadding(p,dp(a,8),p,p);scroll.addView(l,new ScrollView.LayoutParams(-1,-2));return l;
    }
    static LinearLayout root(Activity a){return content(a,frame(a));}
    static TextView text(Activity a,String s,int size,int color,boolean bold){TextView v=new TextView(a);v.setText(s);v.setTextSize(size*scale);v.setTextColor(color);if(bold)v.setTypeface(null,Typeface.BOLD);return v;}
    static TextView label(Activity a,LinearLayout p,String s,int size){TextView v=text(a,s,size,TEXT,false);v.setPadding(0,dp(a,5),0,dp(a,5));p.addView(v);return v;}
    static void caption(Activity a,LinearLayout p,String s){TextView v=label(a,p,s,13);v.setTextColor(MUTED);}
    static void title(Activity a,LinearLayout p,String s){TextView v=text(a,s,25,TEXT,true);v.setPadding(0,dp(a,6),0,dp(a,10));p.addView(v);}
    static void center(TextView v){v.setGravity(Gravity.CENTER);}
    static void gap(Activity a,LinearLayout p,int h){View v=new View(a);p.addView(v,new LinearLayout.LayoutParams(1,dp(a,h)));}
    static LinearLayout card(Activity a,LinearLayout p){LinearLayout l=column(a);l.setBackground(shape(a,PANEL,rounding));int d=dp(a,14);l.setPadding(d,d,d,d);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(a,10);p.addView(l,lp);return l;}
    static Button button(Activity a,LinearLayout p,String s,Runnable f){return action(a,p,s,PANEL,foreground(PANEL),f);}
    static Button action(Activity a,LinearLayout p,String s,int bg,int fg,Runnable f){Button b=new Button(a);b.setText(s);b.setTextSize(14*scale);b.setAllCaps(false);b.setTextColor(fg);b.setMinHeight(dp(a,48));b.setMinimumHeight(dp(a,48));b.setPadding(dp(a,8),dp(a,7),dp(a,8),dp(a,7));b.setStateListAnimator(null);surface(a,b,bg,rounding);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(dp(a,3),dp(a,4),dp(a,3),dp(a,4));p.addView(b,lp);b.setOnClickListener(v->f.run());return b;}
    static void weight(Button b){LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)b.getLayoutParams();lp.width=0;lp.weight=1;b.setLayoutParams(lp);}
    static LinearLayout key(Activity a,LinearLayout p,String digit,String letters,Runnable f){LinearLayout box=column(a);box.setGravity(Gravity.CENTER);surface(a,box,PANEL,rounding);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(a,keyHeight),1);lp.setMargins(dp(a,5),dp(a,4),dp(a,5),dp(a,4));p.addView(box,lp);TextView n=text(a,digit,26,foreground(PANEL),true);center(n);box.addView(n);if(Ui.letters){TextView small=text(a,letters.isEmpty()?" ":letters,10,foreground(PANEL),false);center(small);box.addView(small);}box.setContentDescription(digit);box.setFocusable(true);box.setOnClickListener(v->{if(haptic)v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);f.run();});return box;}
    static View navIcon(Activity a,int index,int color){
        return new View(a){
            final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas c){
                super.onDraw(c);c.save();c.scale(getWidth()/24f,getHeight()/24f);
                paint.setColor(color);paint.setStrokeWidth(1.8f);paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);paint.setStrokeJoin(android.graphics.Paint.Join.ROUND);paint.setStyle(android.graphics.Paint.Style.STROKE);
                if(index==0){paint.setStyle(android.graphics.Paint.Style.FILL);for(int y=0;y<3;y++)for(int x=0;x<3;x++)c.drawCircle(6+x*6,6+y*6,1.7f,paint);}
                else if(index==1){c.drawCircle(12,12,9,paint);c.drawLine(12,7,12,12,paint);c.drawLine(12,12,16,14,paint);}
                else if(index==2){c.drawCircle(12,7,3.5f,paint);c.drawRoundRect(4,13,20,21,4,4,paint);}
                else if(index==3){android.graphics.Path q=new android.graphics.Path();q.moveTo(12,2);q.lineTo(21,6);q.lineTo(20,13);q.quadTo(18,19,12,22);q.quadTo(6,19,4,13);q.lineTo(3,6);q.close();c.drawPath(q,paint);c.drawLine(8,12,11,15,paint);c.drawLine(11,15,16,9,paint);}
                else if(index==5){c.drawRoundRect(3,3,21,17,4,4,paint);c.drawLine(7,17,5,21,paint);c.drawLine(5,21,11,17,paint);c.drawLine(7,8,17,8,paint);c.drawLine(7,12,14,12,paint);}
                else if(index==6){c.drawRoundRect(3,14,21,21,2,2,paint);c.drawLine(12,2,12,13,paint);c.drawLine(7,8,12,13,paint);c.drawLine(17,8,12,13,paint);}
                else if(index==7){c.drawCircle(10,10,6,paint);c.drawLine(15,15,21,21,paint);}
                else if(index==9){c.drawRoundRect(4,8,20,21,2,2,paint);c.drawRoundRect(3,3,21,8,1,1,paint);c.drawLine(9,12,15,12,paint);}
                else if(index==10){c.drawCircle(12,12,9,paint);c.drawLine(7,12,17,12,paint);c.drawLine(12,7,12,17,paint);}
                else if(index==11){c.drawCircle(12,12,9,paint);c.drawCircle(9,9,0.8f,paint);c.drawCircle(15,9,0.8f,paint);c.drawArc(7,10,17,17,0,180,false,paint);}
                else if(index==12){c.drawLine(3,3,21,12,paint);c.drawLine(21,12,3,21,paint);c.drawLine(3,21,7,12,paint);c.drawLine(7,12,3,3,paint);c.drawLine(7,12,21,12,paint);}
                else if(index==13){c.drawRoundRect(5,6,19,21,2,2,paint);c.drawLine(3,6,21,6,paint);c.drawLine(9,3,15,3,paint);c.drawLine(10,10,10,17,paint);c.drawLine(14,10,14,17,paint);}
                else if(index==14){for(int y=5;y<=19;y+=7)c.drawCircle(12,y,1,paint);}
                else if(index==15){c.drawArc(4,3,22,21,90,90,false,paint);c.drawRoundRect(3,3,8,10,1,1,paint);c.drawRoundRect(14,16,21,21,1,1,paint);}
                else if(index==16){c.drawRoundRect(3,3,21,21,3,3,paint);c.drawLine(7,12,11,16,paint);c.drawLine(11,16,18,8,paint);}
                else if(index==18){c.drawLine(12,4,12,20,paint);c.drawLine(6,14,12,20,paint);c.drawLine(18,14,12,20,paint);}
                else if(index==19){c.drawCircle(12,12,9,paint);c.drawLine(12,6,12,12,paint);c.drawLine(12,12,16,14,paint);}
                else if(index==20){c.drawRoundRect(3,3,21,21,3,3,paint);c.drawCircle(8,8,2,paint);c.drawLine(4,17,10,11,paint);c.drawLine(10,11,14,15,paint);c.drawLine(14,15,17,12,paint);c.drawLine(17,12,21,16,paint);}
                else if(index==21){c.drawRoundRect(3,6,21,20,3,3,paint);c.drawLine(8,6,10,3,paint);c.drawLine(10,3,14,3,paint);c.drawLine(14,3,16,6,paint);c.drawCircle(12,13,4,paint);}
                else if(index==22){c.drawRoundRect(2,4,22,20,3,3,paint);paint.setStyle(android.graphics.Paint.Style.FILL);paint.setTextSize(8);paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);paint.setTextAlign(android.graphics.Paint.Align.CENTER);c.drawText("GIF",12,15,paint);}
                else if(index==23){c.drawRoundRect(3,3,21,21,5,5,paint);c.drawCircle(9,9,0.8f,paint);c.drawCircle(15,9,0.8f,paint);c.drawArc(7,10,17,17,0,180,false,paint);}
                else if(index==24){c.drawRoundRect(5,3,19,21,2,2,paint);c.drawLine(8,9,16,9,paint);c.drawLine(8,13,16,13,paint);c.drawLine(8,17,14,17,paint);}
                else if(index==25){c.drawRoundRect(9,3,15,15,3,3,paint);c.drawArc(5,7,19,19,0,180,false,paint);c.drawLine(12,19,12,22,paint);c.drawLine(8,22,16,22,paint);}
                else if(index==26){c.drawRoundRect(3,5,16,19,3,3,paint);c.drawLine(16,10,21,6,paint);c.drawLine(21,6,21,18,paint);c.drawLine(21,18,16,14,paint);}
                else if(index==17){c.drawLine(5,5,19,19,paint);c.drawLine(19,5,5,19,paint);}
                else if(index==8){c.drawRoundRect(6,5,18,17,5,5,paint);c.drawLine(4,17,20,17,paint);c.drawArc(9,17,15,22,0,180,false,paint);}
                else{c.drawCircle(12,12,6,paint);c.drawCircle(12,12,2,paint);for(int i=0;i<8;i++){double v=i*Math.PI/4;c.drawLine(12+(float)Math.cos(v)*6.5f,12+(float)Math.sin(v)*6.5f,12+(float)Math.cos(v)*9.5f,12+(float)Math.sin(v)*9.5f,paint);}}
                c.restore();
            }
        };
    }
    static void toast(Activity a,String s){Toast.makeText(a,s,Toast.LENGTH_LONG).show();}
}