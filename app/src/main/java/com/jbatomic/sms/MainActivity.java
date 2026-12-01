package com.jbatomic.sms;
import android.Manifest;
import android.app.*;
import android.app.role.RoleManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.*;
import android.provider.Telephony;
import android.telephony.*;
import android.view.*;
import android.widget.*;
import java.text.DateFormat;
import java.util.*;
import java.util.concurrent.*;
public final class MainActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final ExecutorService historyWorker=Executors.newSingleThreadExecutor();
    private CancellationSignal historySignal;private boolean reloadNeeded=false;private Runnable deadline;private TextView migrationStatus;private boolean setupActive=false;private int setupStep=0;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable reload=()->load();
    private final ContentObserver observer=new ContentObserver(handler){@Override public void onChange(boolean self){handler.removeCallbacks(reload);handler.postDelayed(reload,300);}};
    private AppUpdates updates;
    private List<Messages.Item> data=Collections.emptyList();
    private LinearLayout frame,content,list;EditText search;private EditText composer;private ScrollView chatScroll;
    private int filter=Messages.ALL,sub=Messages.UNKNOWN;private String address=null,page="home",draft="";
    private Uri image;private boolean observed=false;private int generation=0; private boolean loading=false, migrationRequested=false, permissionPending=false; private String failure=""; private TextView status; private ListView inbox; private InboxAdapter adapter; private boolean unreadOnly=false; private String searchText=""; private boolean archiveView=false, chatFromArchive=false; private ContactList contactsView;
    String t(String f,String e){return Ui.t(f,e);}
    @Override public void onCreate(Bundle b){super.onCreate(b);updates=new AppUpdates(this);if(b!=null){page=b.getString("page","home");address=b.getString("address");sub=b.getInt("sub",-1);filter=b.getInt("filter",Messages.ALL);archiveView=b.getBoolean("archiveView");chatFromArchive=b.getBoolean("chatFromArchive");draft=b.getString("draft","");migrationRequested=b.getBoolean("migration");setupActive=b.getBoolean("setupActive");setupStep=b.getInt("setupStep");permissionPending=b.getBoolean("permissionPending");image=b.getParcelable("image");}else handle(getIntent());show();if(!getSharedPreferences("onboarding",0).getBoolean("completed_v3",false)&&!setupActive){handler.post(this::beginSetup);}else if(setupActive&&!permissionPending){handler.post(this::nextSetup);}}
    @Override protected void onSaveInstanceState(Bundle b){saveDraft();b.putString("page",page);b.putString("address",address);b.putInt("sub",sub);b.putInt("filter",filter);b.putBoolean("archiveView",archiveView);b.putBoolean("chatFromArchive",chatFromArchive);b.putString("draft",draft);b.putBoolean("migration",migrationRequested);b.putBoolean("setupActive",setupActive);b.putInt("setupStep",setupStep);b.putBoolean("permissionPending",permissionPending);b.putParcelable("image",image);super.onSaveInstanceState(b);}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);handle(i);show();}
    private void handle(Intent i){
        if("open.thread".equals(i.getAction())){address=i.getStringExtra("address");if(address==null||address.isEmpty()){page="home";return;}sub=i.getIntExtra("sub",-1);page="chat";}
        else if(Intent.ACTION_SENDTO.equals(i.getAction())&&i.getData()!=null){address=i.getData().getSchemeSpecificPart();draft=i.getStringExtra("sms_body");if(draft==null)draft="";sub=SubscriptionManager.getDefaultSmsSubscriptionId();page="chat";}
    }
    @Override protected void onResume(){super.onResume();if(updates!=null)updates.resume();if(!permissionPending&&!setupActive)load();try{getContentResolver().registerContentObserver(Messages.SMS,true,observer);getContentResolver().registerContentObserver(Messages.MMS,true,observer);observed=true;}catch(RuntimeException e){}}
    @Override protected void onPause(){super.onPause();if(observed){getContentResolver().unregisterContentObserver(observer);observed=false;}updates.pause();}
    @Override protected void onDestroy(){handler.removeCallbacks(reload);if(deadline!=null)handler.removeCallbacks(deadline);if(historySignal!=null)historySignal.cancel();historyWorker.shutdownNow();worker.shutdownNow();updates.close();super.onDestroy();}
    @Override public void onBackPressed(){if("home".equals(page)&&archiveView){archiveView=false;show();return;}if(!"home".equals(page)){if(Arrays.asList("migration","appearance","notifications","advanced","updates").contains(page)){page="settings";}else{if("chat".equals(page))archiveView=chatFromArchive;page="home";address=null;draft="";image=null;}show();}else super.onBackPressed();}
    boolean permission(String p){return checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED;}
    private void load(){
        if(setupActive||permissionPending)return;
        if(!permission(Manifest.permission.READ_SMS)){generation++;if(historySignal!=null)historySignal.cancel();loading=false;failure=t("Accès SMS non autorisé","SMS access not granted");data=Collections.emptyList();render();return;}
        if(loading){reloadNeeded=true;return;}
        final int g=++generation;loading=true;failure="";reloadNeeded=false;render();
        final CancellationSignal signal=new CancellationSignal();historySignal=signal;
        armDeadline(g,signal);
        historyWorker.execute(()->{
            try{Messages.loadHistory(this,signal,(result,finished,warning)->runOnUiThread(()->{
                if(g!=generation||isDestroyed()||signal.isCanceled())return;
                data=result;failure=warning;
                if(finished){finishHistory(g,false);}else{armDeadline(g,signal);render();}
            }));}
            catch(RuntimeException e){runOnUiThread(()->{if(g!=generation||isDestroyed())return;failure=e instanceof SecurityException?t("Accès à l’historique refusé par Android","Android denied history access"):t("Lecture interrompue ; réessayez depuis Migration","Reading interrupted; retry from Migration");finishHistory(g,true);});}
        });
    }
    private void armDeadline(int g,CancellationSignal signal){
        if(deadline!=null)handler.removeCallbacks(deadline);
        deadline=()->{if(g!=generation||!loading||isDestroyed())return;generation++;new Thread(signal::cancel,"history-cancel").start();loading=false;reloadNeeded=false;failure=t("Lecture trop longue : résultats partiels conservés. Réessayez.","Reading timed out: partial results kept. Retry.");render();showMigrationResult(true);};
        handler.postDelayed(deadline,30000);
    }
    private void finishHistory(int g,boolean error){
        if(g!=generation)return;if(deadline!=null)handler.removeCallbacks(deadline);loading=false;historySignal=null;render();showMigrationResult(error||!failure.isEmpty());
        if(reloadNeeded){reloadNeeded=false;handler.removeCallbacks(reload);handler.postDelayed(reload,500);}
    }
    private void showMigrationResult(boolean partial){
        if(!migrationRequested||isFinishing()||isDestroyed())return;migrationRequested=false;
        int sms=0,mms=0;for(Messages.Item item:data){if(item.mms)mms++;else sms++;}
        String detail=partial?failure:data.isEmpty()?t("Android n’a renvoyé aucun SMS/MMS. Les messages RCS privés restent inaccessibles.","Android returned no SMS/MMS. Private RCS messages remain unavailable."):t("Historique Android disponible sans duplication ni suppression.","Android history available without duplication or deletion.");
        new AlertDialog.Builder(this).setTitle(partial?t("Récupération partielle","Partial recovery"):t("Historique synchronisé","History synchronized")).setMessage(sms+" SMS • "+mms+" MMS\n\n"+detail).setPositiveButton(t("Voir les conversations","View conversations"),(d,w)->{filter=Messages.ALL;unreadOnly=false;archiveView=false;searchText="";page="home";show();}).setNegativeButton(android.R.string.cancel,null).show();
    }
    private void beginSetup(){
        if(isFinishing()||isDestroyed())return;setupActive=true;setupStep=0;
        new AlertDialog.Builder(this).setTitle(t("Bienvenue dans ATOMIC SMS","Welcome to ATOMIC SMS")).setMessage(t("Configurez l’application SMS par défaut, l’accès aux messages, aux cartes SIM, aux contacts et les notifications. Vous pouvez refuser chaque autorisation. Gardez votre ancienne application disponible pour le RCS.","Set the default SMS app, message access, SIM cards, contacts and notifications. You may deny each permission. Keep the previous app available for RCS.")).setPositiveButton(t("Configurer","Set up"),(d,w)->nextSetup()).setNegativeButton(t("Plus tard","Later"),(d,w)->finishSetup()).setCancelable(false).show();
    }
    private void nextSetup(){
        if(!setupActive||permissionPending||isFinishing()||isDestroyed())return;
        if(setupStep==0){setupStep=1;if(!Messages.role(this)){RoleManager rm=getSystemService(RoleManager.class);if(rm.isRoleAvailable(RoleManager.ROLE_SMS)){try{permissionPending=true;startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_SMS),110);return;}catch(RuntimeException e){permissionPending=false;}}}}
        if(setupStep==1){setupStep=2;ArrayList<String> missing=new ArrayList<>();for(String p:new String[]{Manifest.permission.READ_PHONE_STATE,Manifest.permission.READ_CONTACTS})if(!permission(p))missing.add(p);if(Messages.role(this))for(String p:new String[]{Manifest.permission.READ_SMS,Manifest.permission.SEND_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.RECEIVE_MMS,Manifest.permission.RECEIVE_WAP_PUSH})if(!permission(p))missing.add(p);if(!missing.isEmpty()){permissionPending=true;requestPermissions(missing.toArray(new String[0]),111);return;}}
        if(setupStep==2){setupStep=3;if(Build.VERSION.SDK_INT>=33&&!permission(Manifest.permission.POST_NOTIFICATIONS)){permissionPending=true;requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},112);return;}}
        finishSetup();
    }
    private void finishSetup(){
        setupActive=false;permissionPending=false;getSharedPreferences("onboarding",0).edit().putBoolean("completed_v3",true).apply();
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("messages",t("Messages entrants","Incoming messages"),NotificationManager.IMPORTANCE_HIGH));
        show();load();
    }
    private void appInfo(){startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));}
    private void migrate(){migrationRequested=true;if(!Messages.role(this)){askRole();return;}if(!permission(Manifest.permission.READ_SMS)){permissions();return;}if(loading){render();return;}load();}
    private void askRole(){RoleManager r=getSystemService(RoleManager.class);if(!r.isRoleAvailable(RoleManager.ROLE_SMS)){Ui.toast(this,t("Rôle SMS indisponible","SMS role unavailable"));return;}
        if(Messages.role(this)){permissions();return;}new AlertDialog.Builder(this).setTitle(t("Version expérimentale","Experimental version")).setMessage(t("Les SMS et MMS doivent être testés sur votre appareil. Désactivez le RCS dans votre application précédente avant de changer. Gardez cette dernière disponible.","SMS and MMS need device testing. Disable RCS in your previous app before switching. Keep that app available.")).setNegativeButton(android.R.string.cancel,null).setPositiveButton(t("Continuer","Continue"),(d,w)->startActivityForResult(r.createRequestRoleIntent(RoleManager.ROLE_SMS),100)).show();}
    void permissions(){List<String> p=new ArrayList<>();for(String x:new String[]{Manifest.permission.READ_SMS,Manifest.permission.SEND_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.RECEIVE_MMS,Manifest.permission.RECEIVE_WAP_PUSH,Manifest.permission.READ_PHONE_STATE,Manifest.permission.READ_CONTACTS})if(!permission(x))p.add(x);if(Build.VERSION.SDK_INT>=33&&!permission(Manifest.permission.POST_NOTIFICATIONS))p.add(Manifest.permission.POST_NOTIFICATIONS);if(!p.isEmpty()){permissionPending=true;requestPermissions(p.toArray(new String[0]),101);}else if(migrationRequested)load();}
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);permissionPending=false;if(r==111||r==112){nextSetup();return;}show();if(migrationRequested&&!permission(Manifest.permission.READ_SMS)){migrationRequested=false;new AlertDialog.Builder(this).setMessage(t("Autorisez les SMS dans la fiche de l’application Android.","Allow SMS in Android app settings.")).setPositiveButton(t("Ouvrir les réglages","Open settings"),(d,w)->appInfo()).setNegativeButton(android.R.string.cancel,null).show();}load();}
    int dp(int n){return Ui.dp(this,n);}
    private void go(String next){saveDraft();if("home".equals(next))archiveView=false;page=next;show();if("home".equals(next)&&data.isEmpty()&&!loading)load();}
    private void header(String title,boolean back){
        LinearLayout h=Ui.row(this);h.setPadding(dp(16),dp(4),dp(16),dp(6));frame.addView(h);
        if(back){TextView b=Ui.text(this,"‹",32,Ui.TEXT,true);Ui.center(b);h.addView(b,new LinearLayout.LayoutParams(dp(42),dp(44)));b.setContentDescription(t("Retour","Back"));b.setOnClickListener(v->onBackPressed());}
        else{ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.ic_atomic_sms);h.addView(logo,new LinearLayout.LayoutParams(dp(30),dp(30)));}
        TextView heading=Ui.text(this,title,20,Ui.TEXT,true);heading.setPadding(dp(10),0,0,0);h.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        if("chat".equals(page)){TextView more=Ui.text(this,"⋮",26,Ui.TEXT,true);Ui.center(more);h.addView(more,new LinearLayout.LayoutParams(dp(44),dp(48)));more.setContentDescription(t("Options de conversation","Conversation options"));more.setOnClickListener(v->conversationOptions(address,sub,Messages.name(this,address)));}
        if("home".equals(page)&&!archiveView){View arc=Ui.navIcon(this,9,Ui.MUTED);LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(dp(26),dp(26));ap.setMargins(dp(10),0,dp(10),0);h.addView(arc,ap);arc.setContentDescription(t("Conversations archivées","Archived conversations"));arc.setOnClickListener(v->{archiveView=true;filter=Messages.ALL;unreadOnly=false;searchText="";show();});TextView plus=Ui.text(this,"+",30,Ui.BLUE,true);Ui.center(plus);h.addView(plus,new LinearLayout.LayoutParams(dp(48),dp(48)));plus.setContentDescription(t("Nouveau message","New message"));plus.setOnClickListener(v->newMessage());}
    }
    private void nav(int selected){
        LinearLayout nav=Ui.row(this);nav.setBackgroundColor(Ui.PANEL);nav.setPadding(dp(3),dp(5),dp(3),dp(5));frame.addView(nav);
        String[] names={t("Messages","Messages"),t("Contacts","Contacts"),t("Réglages","Settings")};int[] icons={5,2,4};
        for(int i=0;i<names.length;i++){final int index=i;LinearLayout item=Ui.column(this);item.setGravity(Gravity.CENTER);int bg=i==selected?Ui.mix(Ui.PANEL,Ui.BLUE):Ui.PANEL;int fg=i==selected?Ui.BLUE:Ui.foreground(bg);if(i==selected)item.setBackground(Ui.shape(this,bg,Ui.rounding));nav.addView(item,new LinearLayout.LayoutParams(0,dp(58),1));item.addView(Ui.navIcon(this,icons[i],fg),new LinearLayout.LayoutParams(dp(23),dp(23)));TextView label=Ui.text(this,names[i],10,fg,i==selected);Ui.center(label);item.addView(label);item.setContentDescription(names[i]);item.setFocusable(true);item.setOnClickListener(v->{if(index==0)go("home");else if(index==1)go("contacts");else go("settings");});}
    }
    TextView chip(LinearLayout row,String text,boolean active,Runnable action){int bg=active?Ui.BLUE:Ui.PANEL;TextView v=Ui.text(this,text,13,Ui.foreground(bg),active);Ui.center(v);v.setPadding(dp(13),dp(8),dp(13),dp(8));v.setMinHeight(dp(44));Ui.surface(this,v,bg,22);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMargins(0,0,dp(6),0);row.addView(v,lp);v.setOnClickListener(x->action.run());return v;}
    void searchBar(LinearLayout root,String hint,boolean restore,Runnable changed){
        LinearLayout bar=Ui.row(this);bar.setPadding(dp(12),0,dp(4),0);bar.setBackground(Ui.shape(this,Ui.PANEL,18));root.addView(bar,new LinearLayout.LayoutParams(-1,dp(50)));
        bar.addView(Ui.navIcon(this,7,Ui.MUTED),new LinearLayout.LayoutParams(dp(21),dp(21)));search=new EditText(this);search.setSingleLine(true);search.setTextSize(15*Ui.scale);search.setTextColor(Ui.foreground(Ui.PANEL));search.setHintTextColor(Ui.MUTED);search.setHint(hint);search.setBackground(null);search.setPadding(dp(10),0,0,0);if(restore)search.setText(searchText);bar.addView(search,new LinearLayout.LayoutParams(0,-1,1));
        TextView clear=Ui.text(this,"×",24,Ui.MUTED,false);Ui.center(clear);clear.setContentDescription(t("Effacer","Clear"));bar.addView(clear,new LinearLayout.LayoutParams(dp(44),-1));clear.setVisibility(search.length()==0?View.GONE:View.VISIBLE);clear.setOnClickListener(v->search.setText(""));
        search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int x,int c,int f){}public void onTextChanged(CharSequence s,int x,int b,int c){clear.setVisibility(s.length()==0?View.GONE:View.VISIBLE);if(restore)searchText=s.toString();changed.run();}public void afterTextChanged(android.text.Editable e){}});
    }
    private void show(){
        frame=Ui.frame(this);list=null;composer=null;inbox=null;adapter=null;status=null;migrationStatus=null;contactsView=null;
        if("chat".equals(page)){header(Messages.name(this,address),true);content=Ui.content(this,frame);chatScroll=(ScrollView)content.getParent();chat();return;}
        if(!"home".equals(page)&&!"contacts".equals(page)){header("settings".equals(page)?t("Réglages","Settings"):"migration".equals(page)?t("Sauvegarde et restauration","Backup and restore"):"appearance".equals(page)?t("Apparence","Appearance"):"notifications".equals(page)?t("Notifications","Notifications"):"updates".equals(page)?t("Mises à jour","Updates"):t("Fonctions avancées","Advanced features"),!"settings".equals(page));content=Ui.content(this,frame);settings();nav(2);return;}
        header("home".equals(page)?(archiveView?t("Archives","Archived"):"ATOMIC SMS"):t("Contacts","Contacts"),"home".equals(page)&&archiveView);
        content=Ui.column(this);content.setPadding(dp(12),dp(6),dp(12),0);content.setFocusableInTouchMode(true);content.requestFocus();frame.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        if("contacts".equals(page)){contacts();nav(1);return;}
        if(!Messages.role(this)||!permission(Manifest.permission.READ_SMS)){LinearLayout setup=Ui.card(this,content);Ui.caption(this,setup,t("Activez ATOMIC SMS et autorisez les SMS pour afficher votre historique.","Enable ATOMIC SMS and allow SMS to see your history."));Ui.action(this,setup,t("Configurer / récupérer les SMS","Set up / recover SMS"),Ui.BLUE,Ui.foreground(Ui.BLUE),this::migrate);}
        searchBar(content,t("Rechercher un message ou contact","Search messages or contacts"),true,this::render);
        HorizontalScrollView hs=new HorizontalScrollView(this);hs.setHorizontalScrollBarEnabled(false);LinearLayout chips=Ui.row(this);hs.addView(chips);LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.setMargins(0,dp(8),0,dp(4));content.addView(hs,hp);
        chip(chips,t("Tous","All"),filter==Messages.ALL&&!unreadOnly,()->{filter=Messages.ALL;unreadOnly=false;show();});
        chip(chips,t("Non lus","Unread"),unreadOnly,()->{unreadOnly=!unreadOnly;show();});
        for(SubscriptionInfo s:Messages.sims(this)){int id=s.getSubscriptionId();chip(chips,"SIM "+(s.getSimSlotIndex()+1)+(s.isEmbedded()?" • eSIM":""),filter==id,()->{filter=id;show();});}
        chip(chips,t("Filtres","Filters")+" ▾",false,this::chooseFilter);if(!archiveView)chip(chips,t("Archives","Archived"),false,()->{archiveView=true;filter=Messages.ALL;unreadOnly=false;searchText="";show();});
        status=Ui.text(this,"",13,Ui.MUTED,false);status.setPadding(dp(6),dp(8),dp(6),dp(8));content.addView(status);
        inbox=new ListView(this);inbox.setDivider(null);inbox.setCacheColorHint(android.graphics.Color.TRANSPARENT);inbox.setSelector(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));adapter=new InboxAdapter();inbox.setAdapter(adapter);content.addView(inbox,new LinearLayout.LayoutParams(-1,0,1));inbox.setOnItemClickListener((p,v,pos,id)->open(adapter.rows.get(pos).address,adapter.rows.get(pos).sub));inbox.setOnItemLongClickListener((p,v,pos,id)->{Messages.Item item=adapter.rows.get(pos);conversationOptions(item.address,item.sub,item.name);return true;});
        nav(0);render();
    }
    void open(String a,int s){chatFromArchive=archiveView&&"home".equals(page);address=a;sub=s;draft="";image=null;page="chat";show();}
    private void conversationOptions(String number,int line,String title){
        boolean archived=ArchiveStore.contains(this,number,line);
        new AlertDialog.Builder(this).setTitle(title).setItems(new String[]{archived?t("Désarchiver","Unarchive"):t("Archiver","Archive"),Messages.muted(this,number)?t("Réactiver les notifications","Unmute"):t("Mettre en sourdine","Mute")},(d,w)->{
            if(w==0){ArchiveStore.set(this,number,line,!archived);Ui.toast(this,archived?t("Conversation restaurée","Conversation restored"):t("Conversation archivée, aucun message supprimé","Conversation archived, no message deleted"));if("chat".equals(page)){saveDraft();show();}else render();}
            else{Messages.mute(this,number,!Messages.muted(this,number));if("chat".equals(page)){saveDraft();show();}else render();}
        }).show();
    }
    List<Messages.Item> history(){return data;}
    void contactOpen(String number,int line){if(line==Messages.ALL)line=SubscriptionManager.getDefaultSmsSubscriptionId();open(number,line);}
    private class InboxAdapter extends BaseAdapter {
        final ArrayList<Messages.Item> rows=new ArrayList<>();public int getCount(){return rows.size();}public Object getItem(int p){return rows.get(p);}public long getItemId(int p){return p;}
        public View getView(int p,View old,android.view.ViewGroup parent){
            Messages.Item m=rows.get(p);LinearLayout wrap=Ui.column(MainActivity.this);wrap.setPadding(0,dp(1),0,dp(1));LinearLayout r=Ui.row(MainActivity.this);r.setBackground(Ui.shape(MainActivity.this,Ui.BG,12));r.setPadding(dp(8),dp(8),dp(8),dp(8));wrap.addView(r,new LinearLayout.LayoutParams(-1,-2));
            TextView avatar=Ui.text(MainActivity.this,m.name.isEmpty()?"?":m.name.substring(0,1).toUpperCase(Locale.ROOT),20,Ui.foreground(Ui.mix(Ui.PANEL,Ui.BLUE)),true);Ui.center(avatar);avatar.setBackground(Ui.shape(MainActivity.this,Ui.mix(Ui.PANEL,Ui.BLUE),50));r.addView(avatar,new LinearLayout.LayoutParams(dp(42),dp(42)));
            LinearLayout col=Ui.column(MainActivity.this);col.setPadding(dp(12),0,0,0);r.addView(col,new LinearLayout.LayoutParams(0,-2,1));LinearLayout top=Ui.row(MainActivity.this);col.addView(top);
            TextView name=Ui.text(MainActivity.this,m.name,16,Ui.TEXT,!m.read);name.setSingleLine(true);name.setEllipsize(android.text.TextUtils.TruncateAt.END);top.addView(name,new LinearLayout.LayoutParams(0,-2,1));TextView time=Ui.text(MainActivity.this,android.text.format.DateFormat.is24HourFormat(MainActivity.this)?new java.text.SimpleDateFormat("dd/MM HH:mm",Locale.getDefault()).format(new Date(m.date)):DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(m.date)),11,Ui.MUTED,false);top.addView(time);
            TextView preview=Ui.text(MainActivity.this,(m.outgoing()?t("Vous : ","You: "):"")+(m.mms?"MMS · ":"")+m.body,13,Ui.MUTED,false);preview.setMaxLines(1);preview.setEllipsize(android.text.TextUtils.TruncateAt.END);col.addView(preview);TextView meta=Ui.text(MainActivity.this,m.line+(Messages.muted(MainActivity.this,m.address)?"  •  🔕":"")+(!m.read?"  •  ●":""),11,!m.read?Ui.BLUE:Ui.MUTED,false);col.addView(meta);return wrap;
        }
    }
    private void contacts(){contactsView=new ContactList(this,content);contactsView.refresh();}
    void pickContact(){try{startActivityForResult(new Intent(Intent.ACTION_PICK,android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI),105);}catch(RuntimeException e){newMessage();}}
    private void chooseFilter(){List<Integer> ids=new ArrayList<>();List<String> names=new ArrayList<>();ids.add(Messages.ALL);names.add(t("Toutes les cartes SIM","All SIM cards"));
        for(SubscriptionInfo s:Messages.sims(this)){ids.add(s.getSubscriptionId());names.add(Messages.simLabel(this,s.getSubscriptionId()));}
        Set<Integer> old=new TreeSet<>();for(Messages.Item m:data)if(!ids.contains(m.sub))old.add(m.sub);for(int id:old){ids.add(id);names.add(Messages.simLabel(this,id));}
        new AlertDialog.Builder(this).setTitle(t("Filtrer par SIM","Filter by SIM")).setItems(names.toArray(new String[0]),(d,w)->{filter=ids.get(w);show();}).show();}
    void newMessage(){EditText input=new EditText(this);input.setInputType(android.text.InputType.TYPE_CLASS_PHONE);input.setHint(t("Numéro du destinataire","Recipient number"));
        new AlertDialog.Builder(this).setTitle(t("Nouveau message","New message")).setView(input).setNegativeButton(android.R.string.cancel,null).setPositiveButton(t("Continuer","Continue"),(d,w)->{String a=input.getText().toString().trim();if(!a.matches("[+0-9 ()-]+")){Ui.toast(this,t("Numéro invalide","Invalid number"));return;}address=a;sub=filter>=0?filter:SubscriptionManager.getDefaultSmsSubscriptionId();draft="";image=null;page="chat";show();}).show();}
    private void render(){
        if(contactsView!=null)contactsView.update();
        if(migrationStatus!=null){int sms=0,mms=0;for(Messages.Item item:data){if(item.mms)mms++;else sms++;}migrationStatus.setText(sms+" SMS • "+mms+" MMS"+(loading?" · "+t("Lecture en cours…","Reading…"):failure.isEmpty()?"":" · "+failure));}
        if("home".equals(page)&&adapter!=null){
            String q=searchText.toLowerCase(Locale.ROOT);Set<String> seen=new HashSet<>();Set<String> unread=new HashSet<>();for(Messages.Item m:data)if(!m.read)unread.add(m.key());adapter.rows.clear();
            for(Messages.Item m:data){if(ArchiveStore.contains(this,m.address,m.sub)!=archiveView)continue;if(filter!=Messages.ALL&&m.sub!=filter)continue;if(unreadOnly&&!unread.contains(m.key()))continue;if(!q.isEmpty()&&!(m.name+" "+m.address+" "+m.body).toLowerCase(Locale.ROOT).contains(q))continue;if(seen.add(m.key()))adapter.rows.add(m);}
            adapter.notifyDataSetChanged();status.setText(loading?(seen.size()+" "+t("conversations · synchronisation…","conversations · synchronizing…")):!failure.isEmpty()?failure:seen.isEmpty()?(data.isEmpty()?t("Aucun SMS/MMS trouvé · utilisez Migration","No SMS/MMS found · use Migration"):(archiveView?t("Aucune conversation archivée","No archived conversations"):t("Aucun résultat","No results"))):seen.size()+" "+t("conversations","conversations"));return;
        }
        if(list==null)return;list.removeAllViews();
        if("chat".equals(page)){
            List<Messages.Item> thread=new ArrayList<>();for(Messages.Item m:data)if(Messages.normalized(m.address).equals(Messages.normalized(address))&&m.sub==sub)thread.add(m);Collections.reverse(thread);String previousDay="";
            for(Messages.Item m:thread){String day=DateFormat.getDateInstance(DateFormat.LONG).format(new Date(m.date));if(!day.equals(previousDay)){TextView date=Ui.text(this,day,12,Ui.MUTED,true);Ui.center(date);date.setPadding(0,dp(10),0,dp(5));list.addView(date);previousDay=day;}LinearLayout row=Ui.row(this);row.setGravity(m.outgoing()?Gravity.END:Gravity.START);list.addView(row,new LinearLayout.LayoutParams(-1,-2));LinearLayout bubble=Ui.column(this);bubble.setBackground(Ui.shape(this,m.outgoing()?Ui.mix(Ui.PANEL,Ui.BLUE):Ui.PANEL,20));bubble.setPadding(Ui.dp(this,12),Ui.dp(this,7),Ui.dp(this,12),Ui.dp(this,7));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMargins(0,Ui.dp(this,5),0,Ui.dp(this,5));row.addView(bubble,lp);TextView body=Ui.text(this,m.body,15,Ui.foreground(m.outgoing()?Ui.mix(Ui.PANEL,Ui.BLUE):Ui.PANEL),false);body.setMaxWidth(Math.round(getResources().getDisplayMetrics().widthPixels*.70f));body.setTextIsSelectable(true);bubble.addView(body);Ui.caption(this,bubble,android.text.format.DateFormat.getTimeFormat(this).format(new Date(m.date))+(m.type==5?" · "+t("Échec","Failed"):m.type==4?" · "+t("Envoi…","Sending…"):""));
                for(Uri part:m.parts)Ui.button(this,bubble,t("Ouvrir la pièce jointe","Open attachment"),()->{try{startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(part,getContentResolver().getType(part)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));}catch(RuntimeException e){Ui.toast(this,t("Aucun lecteur disponible","No viewer available"));}});
                if(!m.read&&Messages.role(this)){ContentValues v=new ContentValues();v.put("read",1);v.put("seen",1);try{getContentResolver().update(m.uri(),v,null,null);m.read=true;}catch(RuntimeException e){}}
            }
        }
    }
    private void chat(){
        Ui.caption(this,content,address==null?"":address);
        if(ArchiveStore.contains(this,address,sub))Ui.caption(this,content,t("Conversation archivée","Archived conversation"));
        list=Ui.column(this);content.addView(list);LinearLayout controls=Ui.column(this);frame.addView(controls);
        Ui.button(this,controls,Messages.simLabel(this,sub)+" ▾",()->{saveDraft();chooseSendSim();});
        composer=new EditText(this);composer.setTextColor(Ui.TEXT);composer.setHintTextColor(Ui.MUTED);composer.setHint(t("Écrire un SMS","Write a message"));composer.setMaxLines(5);composer.setText(draft);composer.setBackground(Ui.shape(this,Ui.PANEL,18));composer.setPadding(dp(14),dp(10),dp(14),dp(10));controls.setPadding(dp(8),dp(4),dp(8),dp(4));controls.addView(composer);
        LinearLayout row=Ui.row(this);controls.addView(row);Ui.weight(Ui.button(this,row,image==null?t("+ Photo MMS","+ MMS photo"):t("Photo sélectionnée","Photo selected"),()->{saveDraft();Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,104);}));
        if(image!=null)Ui.weight(Ui.button(this,row,t("Retirer","Remove"),()->{saveDraft();image=null;show();}));
        Ui.weight(Ui.action(this,row,t("Envoyer","Send"),Ui.BLUE,Ui.foreground(Ui.BLUE),this::send));render();if(chatScroll!=null)chatScroll.post(()->{if("chat".equals(page)&&chatScroll!=null)chatScroll.fullScroll(View.FOCUS_DOWN);});
    }
    private void saveDraft(){if(composer!=null)draft=composer.getText().toString();}
    private void chooseSendSim(){List<SubscriptionInfo> sims=Messages.sims(this);if(sims.isEmpty()){Ui.toast(this,t("Aucune SIM active accessible","No active SIM available"));permissions();return;}
        String[] names=new String[sims.size()];for(int j=0;j<sims.size();j++)names[j]=Messages.simLabel(this,sims.get(j).getSubscriptionId());
        new AlertDialog.Builder(this).setTitle(t("Carte SIM d’envoi","Sending SIM")).setItems(names,(d,w)->{sub=sims.get(w).getSubscriptionId();show();}).show();}
    private void send(){saveDraft();if(!Messages.role(this)){askRole();return;}if(address==null||!address.matches("[+0-9 ()-]+")){Ui.toast(this,t("Envoi individuel uniquement","Single-recipient sending only"));return;}if(draft.trim().isEmpty()&&image==null)return;
        if(!SubscriptionManager.isValidSubscriptionId(sub)||Messages.sims(this).stream().noneMatch(s->s.getSubscriptionId()==sub)){chooseSendSim();return;}
        final String a=address,b=draft;final int s=sub;final Uri photo=image;
        new AlertDialog.Builder(this).setTitle(photo==null?"SMS":"MMS").setMessage(a+"\n"+Messages.simLabel(this,s)).setNegativeButton(android.R.string.cancel,null).setPositiveButton(t("Envoyer","Send"),(d,w)->{draft="";image=null;show();worker.execute(()->{try{if(photo==null)Messages.send(this,a,b,s);else Messages.sendMms(this,a,b,s,photo);runOnUiThread(()->{Ui.toast(this,t("Envoi demandé","Send requested"));load();});}catch(Exception e){runOnUiThread(()->{if("chat".equals(page)&&a.equals(address)&&s==sub){draft=b;image=photo;show();}Ui.toast(this,t("Échec de l’envoi","Send failed"));});}});}).show();
    }
    private void settingRow(LinearLayout parent,int icon,String title,String desc,Runnable action){
        LinearLayout r=Ui.row(this);r.setPadding(dp(12),dp(12),dp(12),dp(12));Ui.surface(this,r,Ui.PANEL,Ui.rounding);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(8);parent.addView(r,lp);r.addView(Ui.navIcon(this,icon,Ui.BLUE),new LinearLayout.LayoutParams(dp(24),dp(24)));LinearLayout c=Ui.column(this);c.setPadding(dp(12),0,dp(8),0);r.addView(c,new LinearLayout.LayoutParams(0,-2,1));c.addView(Ui.text(this,title,16,Ui.foreground(Ui.PANEL),true));if(!desc.isEmpty())c.addView(Ui.text(this,desc,13,Ui.MUTED,false));TextView chevron=Ui.text(this,"›",24,Ui.MUTED,false);r.addView(chevron);r.setFocusable(true);r.setOnClickListener(v->action.run());
    }
    private void settings(){
        if("settings".equals(page)){
            Ui.caption(this,content,t("PERSONNALISATION","PERSONALIZATION"));
            settingRow(content,4,t("Apparence","Appearance"),t("Thème, taille du texte, couleurs","Theme, text size, colors"),()->go("appearance"));
            settingRow(content,8,t("Notifications","Notifications"),t("Autorisations et alertes","Permissions and alerts"),()->go("notifications"));
            Ui.caption(this,content,t("MESSAGERIE","MESSAGING"));
            settingRow(content,6,t("Sauvegarde et restauration","Backup and restore"),t("Récupération directe, export et import XML","Direct recovery, XML export and import"),()->go("migration"));
            settingRow(content,3,t("Fonctions avancées","Advanced features"),t("RCS et application SMS par défaut","RCS and default SMS app"),()->go("advanced"));
            Ui.caption(this,content,"JB ATOMIC INDUSTRIES");
            settingRow(content,6,t("Mises à jour","Updates"),updates.currentLabel(),()->go("updates"));
            settingRow(content,5,"jbatomic.com",t("Site officiel","Official website"),()->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://jbatomic.com/"))));return;
        }
        if("migration".equals(page)){
            LinearLayout b=Ui.card(this,content);Ui.label(this,b,t("Récupérer depuis Messages","Recover from Messages"),18);
            Ui.caption(this,b,t("Lit les SMS et MMS de Google Messages, Samsung Messages ou de toute application utilisant la base Android. Aucun fichier ni copie nécessaire. Les conversations RCS privées ne sont pas accessibles.","Reads SMS and MMS from Google Messages, Samsung Messages or any app using Android's shared database. No file or copy needed. Private RCS conversations are unavailable."));
            Ui.caption(this,b,(Messages.role(this)?t("Application SMS par défaut : oui","Default SMS app: yes"):t("Application SMS par défaut : non","Default SMS app: no"))+"\n"+(permission(Manifest.permission.READ_SMS)?t("Lecture SMS : autorisée","SMS read: allowed"):t("Lecture SMS : refusée","SMS read: denied")));
            migrationStatus=Ui.text(this,"",14,Ui.MUTED,true);b.addView(migrationStatus);render();Ui.action(this,b,t("Récupérer directement mes messages","Recover my messages directly"),Ui.BLUE,Ui.foreground(Ui.BLUE),this::migrate);
            Ui.button(this,b,t("Vérifier les autorisations Android","Check Android permissions"),this::appInfo);
            Ui.caption(this,content,t("FICHIERS DE SAUVEGARDE","BACKUP FILES"));
            settingRow(content,6,t("Exporter les SMS","Export SMS"),t("XML non chiffré, sans MMS","Unencrypted XML, without MMS"),()->{if(!permission(Manifest.permission.READ_SMS)){permissions();return;}Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/xml").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"atomic-sms-backup.xml");startActivityForResult(i,102);});
            settingRow(content,6,t("Importer des SMS (XML)","Import SMS (XML)"),t("Sans écrasement, sans MMS","No overwrite, without MMS"),()->{if(!Messages.role(this)){askRole();return;}new AlertDialog.Builder(this).setMessage(t("Les SMS importés seront enregistrés sans suppression. SIM inconnue pour les imports. Les MMS XML ne sont pas restaurés.","SMS imported without deletion. Imported SIM unknown. XML MMS not restored.")).setNegativeButton(android.R.string.cancel,null).setPositiveButton(t("Choisir le fichier","Choose file"),(d,w)->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),103)).show();});return;
        }
        if("appearance".equals(page)){
            LinearLayout p=Ui.card(this,content);Ui.label(this,p,t("Thème","Theme"),18);
            Ui.button(this,p,t("Bleu nuit ATOMIC","ATOMIC midnight blue"),()->{Ui.appearance(this).edit().putInt("bg",0xff0c1422).putInt("panel",0xff17263a).putInt("accent",0xff38bdf8).apply();show();});
            Ui.button(this,p,t("Noir AMOLED","AMOLED black"),()->{Ui.appearance(this).edit().putInt("bg",0xff000000).putInt("panel",0xff191919).putInt("accent",0xff38bdf8).apply();show();});
            Ui.button(this,p,t("Clair","Light"),()->{Ui.appearance(this).edit().putInt("bg",0xfff0f4f9).putInt("panel",0xffffffff).putInt("accent",0xff087db8).apply();show();});
            LinearLayout size=Ui.card(this,content);Ui.label(this,size,t("Taille du texte","Text size"),18);for(float s:new float[]{.9f,1f,1.15f,1.3f})Ui.button(this,size,Math.round(s*100)+" %"+(Math.abs(Ui.scale-s)<.01?" ✓":""),()->{Ui.appearance(this).edit().putFloat("scale",s).apply();show();});return;
        }
        if("notifications".equals(page)){settingRow(content,8,t("Réglages Android","Android settings"),t("Son, vibration, affichage","Sound, vibration, display"),()->startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName())));settingRow(content,3,t("Autorisations","Permissions"),t("SMS, contacts et notifications","SMS, contacts and notifications"),this::permissions);settingRow(content,3,t("Relancer la configuration initiale","Restart initial setup"),t("Vérifier toutes les autorisations","Check all permissions"),this::beginSetup);return;}
        if("advanced".equals(page)){LinearLayout r=Ui.card(this,content);Ui.label(this,r,"Chat RCS",18);Switch toggle=new Switch(this);toggle.setText(t("Indisponible sur cette version","Unavailable in this version"));toggle.setTextColor(Ui.MUTED);toggle.setEnabled(false);r.addView(toggle);Ui.caption(this,r,t("Android ne fournit pas un accès libre au RCS de Google Messages.","Android does not provide unrestricted access to Google Messages RCS."));settingRow(content,3,t("Application SMS par défaut","Default SMS app"),Messages.role(this)?t("ATOMIC SMS actif","ATOMIC SMS active"):t("Non configuré","Not configured"),this::askRole);return;}
        LinearLayout u=Ui.card(this,content);Ui.label(this,u,updates.currentLabel(),18);Switch automatic=new Switch(this);automatic.setText(t("Vérification automatique","Automatic checks"));automatic.setTextColor(Ui.TEXT);automatic.setChecked(updates.automatic());automatic.setOnCheckedChangeListener((v,checked)->updates.setAutomatic(checked));u.addView(automatic);Ui.action(this,u,t("Rechercher une mise à jour","Check for updates"),Ui.BLUE,Ui.foreground(Ui.BLUE),()->updates.check(true));
    }
    @Override protected void onActivityResult(int request,int result,Intent i){super.onActivityResult(request,result,i);if(request==110){permissionPending=false;nextSetup();return;}if(request==904){updates.returnFromPermission();return;}if(result!=RESULT_OK){if(request==100)migrationRequested=false;return;}
        if(request==100){show();permissions();if(!permissionPending)load();return;}if(i==null||i.getData()==null)return;Uri u=i.getData();if(request==105){try(android.database.Cursor c=getContentResolver().query(u,new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER},null,null,null)){if(c!=null&&c.moveToFirst())open(c.getString(0),SubscriptionManager.getDefaultSmsSubscriptionId());}catch(RuntimeException e){Ui.toast(this,t("Contact inaccessible","Contact inaccessible"));}return;}if(request==104){image=u;show();return;}
        if(request==102||request==103)worker.execute(()->{try{int n=request==102?Backup.exportSms(this,u):Backup.importSms(this,u);runOnUiThread(()->{Ui.toast(this,n+" SMS "+(request==102?t("exportés","exported"):t("importés","imported")));load();});}catch(Exception e){runOnUiThread(()->Ui.toast(this,t("Opération interrompue ; vérifier le fichier et les SMS déjà importés","Operation interrupted; check file and already imported SMS")));}});
    }
}
