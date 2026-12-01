package com.jbatomic.sms;
import android.app.Activity;
import android.content.ComponentName;
import android.content.pm.PackageManager;
import android.os.Build;
import android.view.*;
import android.widget.*;
import java.util.*;
/** Only launcher aliases are switched; the SMS role activity remains enabled. */
final class LauncherIcons {
    private static final String[] ALIASES={"Atomic","Cyan","Rose","Violet","Vert","Noir"};
    private static final String[] FR={"ATOMIC","Cyan","Rose","Violet","Vert","Noir"};
    private static final String[] EN={"ATOMIC","Cyan","Pink","Purple","Green","Black"};
    private static final int[] ICONS={R.drawable.ic_launcher_atomic,R.drawable.ic_launcher_cyan,R.drawable.ic_launcher_rose,R.drawable.ic_launcher_violet,R.drawable.ic_launcher_green,R.drawable.ic_launcher_black};
    private static ComponentName component(Activity a,int i){return new ComponentName(a.getPackageName(),a.getPackageName()+".Launcher"+ALIASES[i]);}
    static int selected(Activity a){PackageManager pm=a.getPackageManager();for(int i=0;i<ALIASES.length;i++){int state=pm.getComponentEnabledSetting(component(a,i));if(state==PackageManager.COMPONENT_ENABLED_STATE_ENABLED||(i==0&&state==PackageManager.COMPONENT_ENABLED_STATE_DEFAULT))return i;}return 0;}
    static int resource(Activity a){return ICONS[selected(a)];}
    private static void change(Activity a,int chosen){
        PackageManager pm=a.getPackageManager();int flag=PackageManager.DONT_KILL_APP;
        if(Build.VERSION.SDK_INT>=33){ArrayList<PackageManager.ComponentEnabledSetting> settings=new ArrayList<>();for(int i=0;i<ALIASES.length;i++)settings.add(new PackageManager.ComponentEnabledSetting(component(a,i),i==chosen?PackageManager.COMPONENT_ENABLED_STATE_ENABLED:PackageManager.COMPONENT_ENABLED_STATE_DISABLED,flag));pm.setComponentEnabledSettings(settings);}
        else{pm.setComponentEnabledSetting(component(a,chosen),PackageManager.COMPONENT_ENABLED_STATE_ENABLED,flag);for(int i=0;i<ALIASES.length;i++)if(i!=chosen)pm.setComponentEnabledSetting(component(a,i),PackageManager.COMPONENT_ENABLED_STATE_DISABLED,flag);}
    }
    static void addSettings(Activity a,LinearLayout root){
        LinearLayout card=Ui.card(a,root);Ui.label(a,card,Ui.t("Icône de l’application","App icon"),18);Ui.caption(a,card,Ui.t("Choisis une icône adaptative pour l’écran d’accueil. Le lanceur peut mettre un instant à l’actualiser.","Choose an adaptive home screen icon. Your launcher may take a moment to refresh."));
        int current=selected(a);for(int row=0;row<2;row++){LinearLayout line=Ui.row(a);card.addView(line);for(int j=0;j<3;j++){final int i=row*3+j;LinearLayout cell=Ui.column(a);cell.setGravity(Gravity.CENTER);cell.setPadding(Ui.dp(a,2),Ui.dp(a,6),Ui.dp(a,2),Ui.dp(a,6));line.addView(cell,new LinearLayout.LayoutParams(0,-2,1));ImageView image=new ImageView(a);image.setImageResource(ICONS[i]);cell.addView(image,new LinearLayout.LayoutParams(Ui.dp(a,52),Ui.dp(a,52)));TextView name=Ui.text(a,(Ui.fr()?FR[i]:EN[i])+(i==current?" ✓":""),12,i==current?Ui.BLUE:Ui.foreground(Ui.PANEL),true);Ui.center(name);cell.addView(name);cell.setFocusable(true);cell.setContentDescription(name.getText());cell.setOnClickListener(v->{if(i==selected(a))return;try{change(a,i);Ui.toast(a,Ui.t("Icône modifiée · actualisation par le lanceur","Icon changed · launcher refresh"));if(a instanceof MainActivity)((MainActivity)a).refreshAppearance();}catch(RuntimeException e){Ui.toast(a,Ui.t("Le lanceur n’a pas accepté le changement","Launcher icon change unavailable"));}});}}
    }
}
