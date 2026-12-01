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
    // UI-only outbox previews. Never insert synthetic MMS into the Telephony provider.
    private final List<PendingMms> pendingMms=new ArrayList<>();
    private long nextPreviewId=-1;
    private static final class PendingMms {
        final Messages.Item item;final String expectedBody;long floor=-1,started;boolean submitted=false,uncertain=false;
        PendingMms(Messages.Item item,String expectedBody){this.item=item;this.expectedBody=expectedBody;this.started=item.date;}
    }
    private static List<Messages.Item> mergePartialHistory(List<Messages.Item> previous,List<Messages.Item> partial){
        Map<Long,Messages.Item> merged=new HashMap<>();for(Messages.Item m:previous)merged.put(m.id*2+(m.mms?1:0),m);for(Messages.Item m:partial)merged.put(m.id*2+(m.mms?1:0),m);
        ArrayList<Messages.Item> result=new ArrayList<>(merged.values());result.sort((x,y)->Long.compare(y.date,x.date));return result;
    }
    private void reconcilePreviews(){
        if(pendingMms.isEmpty())return;
        Set<Long> claimed=new HashSet<>();Iterator<PendingMms> iterator=pendingMms.iterator();
        while(iterator.hasNext()){PendingMms p=iterator.next();if(p.floor<0)continue;Messages.Item candidate=null;int count=0;
            for(Messages.Item real:byAddress.getOrDefault(p.item.identity(),Collections.emptyList())){
                if(!real.mms||!real.outgoing()||claimed.contains(real.id))continue;
                if(!MmsPreviewMatch.matches(p.floor,p.started,p.item.identity(),p.item.sub,p.expectedBody,!p.item.parts.isEmpty(),real.id,real.date,real.identity(),real.sub,real.body,!real.parts.isEmpty()))continue;
                candidate=real;count++;
            }
            if(count==1){claimed.add(candidate.id);iterator.remove();}
        }
    }
    private String previewStatus(Messages.Item m){for(PendingMms p:pendingMms)if(p.item==m)return p.uncertain?t("Envoi à vérifier","Check sending"):p.submitted?t("Transmis · synchronisation…","Submitted · syncing…"):t("Envoi en cours…","Sending…");return t("Envoi en cours…","Sending…");}
    private void previewActions(Messages.Item m){for(PendingMms p:pendingMms)if(p.item==m){AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle(previewStatus(m)).setMessage(t("Cet aperçu est temporaire. Vérifiez l’historique avant de renvoyer le MMS.","This preview is temporary. Check your history before resending the MMS.")).setPositiveButton(t("Actualiser","Refresh"),(d,w)->load()).setNegativeButton(android.R.string.cancel,null);if(p.uncertain)dialog.setNeutralButton(t("Masquer l’aperçu","Hide preview"),(d,w)->{pendingMms.remove(p);render();});dialog.show();return;}}
    private Map<String,List<Messages.Item>> byAddress=Collections.emptyMap();
    private final Map<String,ScrollAnchor> inboxPositions=new HashMap<>();
    private String visibleInboxScope="",activeAddress="";private boolean inboxMoving=false,chatMoving=false,inboxDirty=false,chatDirty=false;
    private final Set<String> readPending=new HashSet<>();
    private String cachedChatName="";private boolean followLatest=true,forceLatestOnShow=false,chatUserScroll=false,bottomQueued=false;private String chatViewScope="";private ScrollAnchor savedChatAnchor;private final Map<String,String> scheduledByThread=new HashMap<>();
    private static Map<String,List<Messages.Item>> index(List<Messages.Item> items){Map<String,List<Messages.Item>> result=new HashMap<>();for(Messages.Item item:items)result.computeIfAbsent(item.identity(),k->new ArrayList<>()).add(item);return result;}
    private String inboxScope(){return (trashView?"trash":archiveView?"archive":"inbox")+"|"+filter+"|"+unreadOnly+"|"+searchText;}
    private void saveInboxPosition(){if(inbox==null||adapter==null||adapter.rows.isEmpty()||inbox.getChildCount()==0)return;int p=inbox.getFirstVisiblePosition();if(p>=0&&p<adapter.rows.size())inboxPositions.put(visibleInboxScope,new ScrollAnchor(adapter.rows.get(p).key(),p,inbox.getChildAt(0).getTop()-inbox.getPaddingTop()));}
    private void restoreInboxPosition(){ScrollAnchor pos=inboxPositions.get(visibleInboxScope);if(pos==null||adapter.rows.isEmpty())return;List<String> keys=new ArrayList<>(adapter.rows.size());for(Messages.Item item:adapter.rows)keys.add(item.key());inbox.setSelectionFromTop(pos.resolve(keys),pos.offset);}
    private List<Messages.Item> chatItems(){return byAddress.getOrDefault(activeAddress,Collections.emptyList());}
    private void setChatAddress(String number){activeAddress=Messages.normalized(number);cachedChatName=number==null?"":number;for(Messages.Item item:chatItems()){if(!item.name.isEmpty()&&!item.name.equals(item.address)){cachedChatName=item.name;break;}}}
    private String chatName(){return cachedChatName.isEmpty()?(address==null?"":address):cachedChatName;}
    private LinearLayout frame,content;EditText search;private EditText composer;private ListView chatList;private ChatAdapter chatAdapter;private View jumpLatest;private LinearLayout mediaPanel;private int mediaTab=-1;private Uri cameraOutput;private LinearLayout scheduledPanel;private List<ScheduledStore.Entry> scheduledEntries=Collections.emptyList();private final SharedPreferences.OnSharedPreferenceChangeListener scheduledListener=(p,k)->handler.post(this::onScheduledChanged);
    private int filter=Messages.ALL,sub=Messages.UNKNOWN;private String address=null,page="home",draft="";
    private Uri image;private boolean observed=false;private int generation=0; private boolean loading=false, migrationRequested=false, permissionPending=false; private String failure=""; private TextView status; private ListView inbox; private InboxAdapter adapter; private boolean unreadOnly=false; private String searchText=""; private boolean archiveView=false, chatFromArchive=false; private ContactList contactsView; private int historySub=Messages.UNKNOWN;private boolean allHistory=false;private TextView chatHeading; private boolean trashView=false, chatFromTrash=false, selecting=false; private final Set<String> selected=new LinkedHashSet<>(); private LinearLayout selectionBar; private boolean submitting=false; private String subject=""; private boolean subjectVisible=false; private EditText subjectField;
    String t(String f,String e){return Ui.t(f,e);}
    @Override public void onCreate(Bundle b){super.onCreate(b);updates=new AppUpdates(this);Messages.migrateIdentityPreferences(this);TrashStore.schedule(this);refreshScheduled();getSharedPreferences("scheduled_sms",0).registerOnSharedPreferenceChangeListener(scheduledListener);if(b!=null){page=b.getString("page","home");address=b.getString("address");sub=b.getInt("sub",-1);historySub=b.getInt("historySub",sub);allHistory=b.getBoolean("allHistory",false);filter=b.getInt("filter",Messages.ALL);archiveView=b.getBoolean("archiveView");trashView=b.getBoolean("trashView");chatFromTrash=b.getBoolean("chatFromTrash");subject=b.getString("subject","");subjectVisible=b.getBoolean("subjectVisible");chatFromArchive=b.getBoolean("chatFromArchive");draft=b.getString("draft","");migrationRequested=b.getBoolean("migration");setupActive=b.getBoolean("setupActive");setupStep=b.getInt("setupStep");permissionPending=b.getBoolean("permissionPending");image=b.getParcelable("image");cameraOutput=b.getParcelable("cameraOutput");String scope=b.getString("inboxScope");String key=b.getString("inboxKey");if(scope!=null&&key!=null)inboxPositions.put(scope,new ScrollAnchor(key,b.getInt("inboxIndex"),b.getInt("inboxOffset")));searchText=b.getString("searchText","");unreadOnly=b.getBoolean("unreadOnly");}else handle(getIntent());setChatAddress(address);show();if(!getSharedPreferences("onboarding",0).getBoolean("completed_v3",false)&&!setupActive){handler.post(this::beginSetup);}else if(setupActive&&!permissionPending){handler.post(this::nextSetup);}}
    @Override protected void onSaveInstanceState(Bundle b){saveDraft();saveInboxPosition();String scope=inboxScope();ScrollAnchor anchor=inboxPositions.get(scope);if(anchor!=null){b.putString("inboxScope",scope);b.putString("inboxKey",anchor.key);b.putInt("inboxIndex",anchor.index);b.putInt("inboxOffset",anchor.offset);}b.putString("searchText",searchText);b.putBoolean("unreadOnly",unreadOnly);b.putString("page",page);b.putString("address",address);b.putInt("sub",sub);b.putInt("historySub",historySub);b.putBoolean("allHistory",allHistory);b.putInt("filter",filter);b.putBoolean("archiveView",archiveView);b.putBoolean("trashView",trashView);b.putBoolean("chatFromTrash",chatFromTrash);b.putString("subject",subject);b.putBoolean("subjectVisible",subjectVisible);b.putBoolean("chatFromArchive",chatFromArchive);b.putString("draft",draft);b.putBoolean("migration",migrationRequested);b.putBoolean("setupActive",setupActive);b.putInt("setupStep",setupStep);b.putBoolean("permissionPending",permissionPending);b.putParcelable("image",image);b.putParcelable("cameraOutput",cameraOutput);super.onSaveInstanceState(b);}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);saveInboxPosition();handle(i);setChatAddress(address);forceLatestOnShow=true;show();}
    private void handle(Intent i){
        if("open.thread".equals(i.getAction())||Intent.ACTION_SENDTO.equals(i.getAction())){chatFromTrash=false;chatFromArchive=false;archiveView=false;trashView=false;allHistory=true;draft="";image=null;subject="";subjectVisible=false;}
        if("open.thread".equals(i.getAction())){address=i.getStringExtra("address");if(address==null||address.isEmpty()){page="home";return;}sub=i.getIntExtra("sub",-1);historySub=sub;page="chat";}
        else if(Intent.ACTION_SENDTO.equals(i.getAction())&&i.getData()!=null){address=i.getData().getSchemeSpecificPart();draft=i.getStringExtra("sms_body");if(draft==null)draft="";sub=SubscriptionManager.getDefaultSmsSubscriptionId();historySub=sub;page="chat";}
    }
    @Override protected void onResume(){super.onResume();refreshScheduled();renderScheduledPanel();if(adapter!=null)adapter.notifyDataSetChanged();if(updates!=null)updates.resume();if(!permissionPending&&!setupActive)load();try{getContentResolver().registerContentObserver(Messages.SMS,true,observer);getContentResolver().registerContentObserver(Messages.MMS,true,observer);if(permission(Manifest.permission.READ_CONTACTS))getContentResolver().registerContentObserver(android.provider.ContactsContract.Contacts.CONTENT_URI,true,observer);observed=true;}catch(RuntimeException e){}}
    @Override protected void onPause(){super.onPause();if(observed){getContentResolver().unregisterContentObserver(observer);observed=false;}updates.pause();}
    @Override protected void onDestroy(){getSharedPreferences("scheduled_sms",0).unregisterOnSharedPreferenceChangeListener(scheduledListener);handler.removeCallbacks(reload);if(deadline!=null)handler.removeCallbacks(deadline);if(historySignal!=null)historySignal.cancel();historyWorker.shutdownNow();worker.shutdownNow();updates.close();super.onDestroy();}
    @Override public void onBackPressed(){if(mediaPanel!=null&&mediaTab>=0){closeMediaPanel();return;}if(selecting){selecting=false;selected.clear();show();return;}if("home".equals(page)&&(archiveView||trashView)){archiveView=false;trashView=false;show();return;}if(!"home".equals(page)){if(Arrays.asList("migration","appearance","notifications","advanced","updates","privacy").contains(page)){page="settings";}else{if("chat".equals(page)){archiveView=chatFromArchive;trashView=chatFromTrash;}page="home";address=null;draft="";image=null;}show();}else super.onBackPressed();}
    boolean permission(String p){return checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED;}
    private void load(){
        if(setupActive||permissionPending)return;
        if(!permission(Manifest.permission.READ_SMS)){generation++;if(historySignal!=null)historySignal.cancel();loading=false;failure=t("Accès SMS non autorisé","SMS access not granted");data=Collections.emptyList();byAddress=Collections.emptyMap();render();return;}
        if(loading){reloadNeeded=true;return;}
        final int g=++generation;loading=true;failure="";reloadNeeded=false;render();
        final CancellationSignal signal=new CancellationSignal();historySignal=signal;final List<Messages.Item> prior=new ArrayList<>(data);
        armDeadline(g,signal);
        historyWorker.execute(()->{
            try{Messages.loadHistory(this,signal,(result,finished,warning)->{if(!finished&&!prior.isEmpty()){runOnUiThread(()->{if(g==generation&&!isDestroyed()&&!signal.isCanceled())armDeadline(g,signal);});return;}List<Messages.Item> visible=finished&&warning.isEmpty()?result:mergePartialHistory(prior,result);Map<String,List<Messages.Item>> indexed=index(visible);runOnUiThread(()->{
                if(g!=generation||isDestroyed()||signal.isCanceled())return;
                data=visible;byAddress=indexed;failure=warning;reconcilePreviews();
                if(finished){finishHistory(g,false);}else{armDeadline(g,signal);render();}
            });});}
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
        new AlertDialog.Builder(this).setTitle(partial?t("Récupération partielle","Partial recovery"):t("Historique synchronisé","History synchronized")).setMessage(sms+" SMS • "+mms+" MMS\n\n"+detail).setPositiveButton(t("Voir les conversations","View conversations"),(d,w)->{filter=Messages.ALL;unreadOnly=false;archiveView=false;trashView=false;searchText="";page="home";show();}).setNegativeButton(android.R.string.cancel,null).show();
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
    private void appInfo(){
        saveDraft();
        try{startActivityForResult(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.fromParts("package",getPackageName(),null)),113);}
        catch(ActivityNotFoundException e){try{startActivityForResult(new Intent(android.provider.Settings.ACTION_APPLICATION_SETTINGS),113);}catch(ActivityNotFoundException unavailable){Ui.toast(this,t("Ouvrez Paramètres Android > Applications > ATOMIC SMS","Open Android Settings > Apps > ATOMIC SMS"));}}
    }
    private void migrate(){migrationRequested=true;if(!Messages.role(this)){askRole();return;}if(!permission(Manifest.permission.READ_SMS)){permissions();return;}if(loading){render();return;}load();}
    private void askRole(){RoleManager r=getSystemService(RoleManager.class);if(!r.isRoleAvailable(RoleManager.ROLE_SMS)){Ui.toast(this,t("Rôle SMS indisponible","SMS role unavailable"));return;}
        if(Messages.role(this)){permissions();return;}new AlertDialog.Builder(this).setTitle(t("Version expérimentale","Experimental version")).setMessage(t("Les SMS et MMS doivent être testés sur votre appareil. Désactivez le RCS dans votre application précédente avant de changer. Gardez cette dernière disponible.","SMS and MMS need device testing. Disable RCS in your previous app before switching. Keep that app available.")).setNegativeButton(android.R.string.cancel,null).setPositiveButton(t("Continuer","Continue"),(d,w)->startActivityForResult(r.createRequestRoleIntent(RoleManager.ROLE_SMS),100)).show();}
    void permissions(){List<String> p=new ArrayList<>();for(String x:new String[]{Manifest.permission.READ_SMS,Manifest.permission.SEND_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.RECEIVE_MMS,Manifest.permission.RECEIVE_WAP_PUSH,Manifest.permission.READ_PHONE_STATE,Manifest.permission.READ_CONTACTS})if(!permission(x))p.add(x);if(Build.VERSION.SDK_INT>=33&&!permission(Manifest.permission.POST_NOTIFICATIONS))p.add(Manifest.permission.POST_NOTIFICATIONS);if(!p.isEmpty()){permissionPending=true;requestPermissions(p.toArray(new String[0]),101);}else if(migrationRequested)load();}
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);permissionPending=false;if(r==111||r==112){nextSetup();return;}show();if(migrationRequested&&!permission(Manifest.permission.READ_SMS)){migrationRequested=false;new AlertDialog.Builder(this).setMessage(t("Autorisez les SMS dans la fiche de l’application Android.","Allow SMS in Android app settings.")).setPositiveButton(t("Ouvrir les réglages","Open settings"),(d,w)->appInfo()).setNegativeButton(android.R.string.cancel,null).show();}load();}
    int dp(int n){return Ui.dp(this,n);}
    private void go(String next){saveDraft();selecting=false;selected.clear();if("home".equals(next)){archiveView=false;trashView=false;}page=next;show();if("home".equals(next)&&data.isEmpty()&&!loading)load();}
    private void header(String title,boolean back){
        LinearLayout h=Ui.row(this);h.setPadding(dp(16),dp(4),dp(16),dp(6));frame.addView(h);
        if(back){TextView b=Ui.text(this,"‹",32,Ui.TEXT,true);Ui.center(b);h.addView(b,new LinearLayout.LayoutParams(dp(42),dp(44)));b.setContentDescription(t("Retour","Back"));b.setOnClickListener(v->onBackPressed());}
        else{ImageView logo=new ImageView(this);logo.setImageResource(LauncherIcons.resource(this));h.addView(logo,new LinearLayout.LayoutParams(dp(30),dp(30)));}
        TextView heading=Ui.text(this,title,20,Ui.TEXT,true);heading.setPadding(dp(10),0,0,0);h.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        if("chat".equals(page)){chatHeading=heading;if(!chatFromTrash&&address!=null&&address.matches("[+0-9 ()-]+"))iconButton(h,15,t("Appeler","Call"),Ui.MUTED,()->startActivity(new Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",address,null))));TextView more=Ui.text(this,"⋮",26,Ui.TEXT,true);Ui.center(more);h.addView(more,new LinearLayout.LayoutParams(dp(44),dp(48)));more.setContentDescription(t("Options de conversation","Conversation options"));more.setOnClickListener(v->chatOptions());}
        if("home".equals(page)&&!archiveView&&!trashView){View arc=Ui.navIcon(this,9,Ui.MUTED);LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(dp(26),dp(26));ap.setMargins(dp(10),0,dp(10),0);h.addView(arc,ap);arc.setContentDescription(t("Conversations archivées","Archived conversations"));arc.setOnClickListener(v->{archiveView=true;trashView=false;filter=Messages.ALL;unreadOnly=false;searchText="";show();});TextView plus=Ui.text(this,"+",30,Ui.BLUE,true);Ui.center(plus);h.addView(plus,new LinearLayout.LayoutParams(dp(48),dp(48)));plus.setContentDescription(t("Nouveau message","New message"));plus.setOnClickListener(v->newMessage());iconButton(h,14,t("Autres options","More options"),Ui.MUTED,()->{new AlertDialog.Builder(this).setItems(new String[]{t("Sélectionner des conversations","Select conversations"),t("Corbeille","Trash"),t("Messages programmés","Scheduled messages")},(d,w)->{if(w==0){selecting=true;selected.clear();show();}else if(w==1)showTrash();else showScheduled();}).show();});}
    }
    private void nav(int selected){
        LinearLayout nav=Ui.row(this);nav.setBackgroundColor(Ui.PANEL);nav.setPadding(dp(3),dp(5),dp(3),dp(5));frame.addView(nav);
        String[] names={t("Messages","Messages"),t("Contacts","Contacts"),t("Réglages","Settings")};int[] icons={5,2,4};
        for(int i=0;i<names.length;i++){final int index=i;LinearLayout item=Ui.column(this);item.setGravity(Gravity.CENTER);int bg=i==selected?Ui.mix(Ui.PANEL,Ui.BLUE):Ui.PANEL;int fg=i==selected?Ui.BLUE:Ui.foreground(bg);if(i==selected)item.setBackground(Ui.shape(this,bg,Ui.rounding));nav.addView(item,new LinearLayout.LayoutParams(0,dp(58),1));item.addView(Ui.navIcon(this,icons[i],fg),new LinearLayout.LayoutParams(dp(23),dp(23)));TextView label=Ui.text(this,names[i],10,fg,i==selected);Ui.center(label);item.addView(label);item.setContentDescription(names[i]);item.setFocusable(true);item.setOnClickListener(v->{if(index==0)go("home");else if(index==1)go("contacts");else go("settings");});}
    }
    TextView chip(LinearLayout row,String text,boolean active,Runnable action){int bg=active?Ui.BLUE:Ui.PANEL;TextView v=Ui.text(this,text,13,Ui.foreground(bg),active);Ui.center(v);v.setPadding(dp(13),dp(8),dp(13),dp(8));v.setMinHeight(dp(44));v.setSingleLine(true);v.setMaxWidth(Math.max(dp(120),getResources().getDisplayMetrics().widthPixels*55/100));v.setEllipsize(android.text.TextUtils.TruncateAt.END);Ui.surface(this,v,bg,22);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMargins(0,0,dp(6),0);row.addView(v,lp);v.setOnClickListener(x->action.run());return v;}
    void searchBar(LinearLayout root,String hint,boolean restore,Runnable changed){
        LinearLayout bar=Ui.row(this);bar.setPadding(dp(12),0,dp(4),0);bar.setBackground(Ui.shape(this,Ui.PANEL,18));LinearLayout.LayoutParams searchLp=new LinearLayout.LayoutParams(-1,dp(50));searchLp.bottomMargin=dp(10);root.addView(bar,searchLp);
        bar.addView(Ui.navIcon(this,7,Ui.MUTED),new LinearLayout.LayoutParams(dp(21),dp(21)));search=new EditText(this);search.setSingleLine(true);search.setTextSize(15*Ui.scale);search.setTextColor(Ui.foreground(Ui.PANEL));search.setHintTextColor(Ui.MUTED);search.setHint(hint);search.setBackground(null);search.setPadding(dp(10),0,0,0);if(restore)search.setText(searchText);bar.addView(search,new LinearLayout.LayoutParams(0,-1,1));
        TextView clear=Ui.text(this,"×",24,Ui.MUTED,false);Ui.center(clear);clear.setContentDescription(t("Effacer","Clear"));bar.addView(clear,new LinearLayout.LayoutParams(dp(44),-1));clear.setVisibility(search.length()==0?View.GONE:View.VISIBLE);clear.setOnClickListener(v->search.setText(""));
        search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int x,int c,int f){}public void onTextChanged(CharSequence s,int x,int b,int c){clear.setVisibility(s.length()==0?View.GONE:View.VISIBLE);if(restore){saveInboxPosition();searchText=s.toString();visibleInboxScope=inboxScope();}changed.run();}public void afterTextChanged(android.text.Editable e){}});
    }
    private void applyPrivacy(){if(Build.VERSION.SDK_INT>=33)setRecentsScreenshotEnabled(false);if(getSharedPreferences("privacy",0).getBoolean("secure_screen",false))getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);}
    void refreshAppearance(){show();}
    private void show(){
        String scope="chat".equals(page)?activeAddress+"|"+historySub+"|"+allHistory+"|"+chatFromTrash:"";boolean same=!scope.isEmpty()&&scope.equals(chatViewScope)&&chatList!=null;if(same&&!forceLatestOnShow&&!followLatest)savedChatAnchor=captureChatAnchor();else savedChatAnchor=null;if(!same||forceLatestOnShow)followLatest=true;forceLatestOnShow=false;chatViewScope=scope;chatUserScroll=false;bottomQueued=false;
        applyPrivacy();saveInboxPosition();inboxMoving=false;chatMoving=false;inboxDirty=false;chatDirty=false;frame=Ui.frame(this);chatList=null;chatAdapter=null;jumpLatest=null;scheduledPanel=null;mediaPanel=null;mediaTab=-1;composer=null;inbox=null;adapter=null;status=null;migrationStatus=null;contactsView=null;selectionBar=null;subjectField=null;
        if("chat".equals(page)){header(chatName(),true);content=Ui.column(this);content.setPadding(dp(10),dp(2),dp(10),dp(2));frame.addView(content,new LinearLayout.LayoutParams(-1,0,1));chat();return;}
        if(!"home".equals(page)&&!"contacts".equals(page)){header("settings".equals(page)?t("Réglages","Settings"):"migration".equals(page)?t("Sauvegarde et restauration","Backup and restore"):"appearance".equals(page)?t("Apparence","Appearance"):"notifications".equals(page)?t("Notifications","Notifications"):"updates".equals(page)?t("Mises à jour","Updates"):"privacy".equals(page)?t("Sécurité et confidentialité","Security and privacy"):t("Fonctions avancées","Advanced features"),!"settings".equals(page));content=Ui.content(this,frame);settings();nav(2);return;}
        header("home".equals(page)?(trashView?t("Corbeille","Trash"):archiveView?t("Archives","Archived"):"ATOMIC SMS"):t("Contacts","Contacts"),"home".equals(page)&&(archiveView||trashView));
        content=Ui.column(this);content.setPadding(dp(12),dp(6),dp(12),0);content.setFocusableInTouchMode(true);content.requestFocus();frame.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        if("contacts".equals(page)){contacts();nav(1);return;}
        if(!Messages.role(this)||!permission(Manifest.permission.READ_SMS)){LinearLayout setup=Ui.card(this,content);Ui.caption(this,setup,t("Activez ATOMIC SMS et autorisez les SMS pour afficher votre historique.","Enable ATOMIC SMS and allow SMS to see your history."));Ui.action(this,setup,t("Configurer / récupérer les SMS","Set up / recover SMS"),Ui.BLUE,Ui.foreground(Ui.BLUE),this::migrate);
            Ui.button(this,setup,t("Ouvrir les informations de l’application","Open app info"),this::appInfo);
            Ui.caption(this,setup,t("Si Android refuse le rôle SMS, consultez la fiche système et ses options de sécurité. Seul Android peut autoriser ces accès.","If Android denies the SMS role, check the system app info and its security options. Only Android can grant access."));}
        searchBar(content,t("Rechercher un message ou contact","Search messages or contacts"),true,this::render);
        HorizontalScrollView hs=new HorizontalScrollView(this);hs.setHorizontalScrollBarEnabled(false);LinearLayout chips=Ui.row(this);hs.addView(chips);LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.setMargins(0,0,0,dp(6));content.addView(hs,hp);
        chip(chips,t("Tous","All"),filter==Messages.ALL&&!unreadOnly,()->{filter=Messages.ALL;unreadOnly=false;show();});
        chip(chips,t("Non lus","Unread"),unreadOnly,()->{unreadOnly=!unreadOnly;show();});
        for(SubscriptionInfo s:Messages.sims(this)){int id=s.getSubscriptionId();chip(chips,"SIM "+(s.getSimSlotIndex()+1)+(s.isEmbedded()?" • eSIM":""),filter==id,()->{filter=id;show();});}
        chip(chips,t("Filtres","Filters")+" ▾",false,this::chooseFilter);
        status=Ui.text(this,"",13,Ui.MUTED,false);status.setPadding(dp(6),dp(8),dp(6),dp(8));content.addView(status);
        visibleInboxScope=inboxScope();inbox=new ListView(this);inbox.setDivider(null);inbox.setCacheColorHint(android.graphics.Color.TRANSPARENT);inbox.setSelector(new android.graphics.drawable.ColorDrawable(0x2038bdf8));inbox.setItemsCanFocus(false);adapter=new InboxAdapter();inbox.setAdapter(adapter);content.addView(inbox,new LinearLayout.LayoutParams(-1,0,1));inbox.setOnItemClickListener((p,v,pos,id)->{Messages.Item item=adapter.rows.get(pos);if(selecting)toggleSelection(item);else open(item.address,item.sub);});inbox.setOnItemLongClickListener((p,v,pos,id)->{selecting=true;toggleSelection(adapter.rows.get(pos));return true;});selectionBar=Ui.column(this);content.addView(selectionBar);inbox.setOnScrollListener(new AbsListView.OnScrollListener(){public void onScroll(AbsListView v,int first,int visible,int total){}public void onScrollStateChanged(AbsListView v,int state){inboxMoving=state!=SCROLL_STATE_IDLE;if(!inboxMoving){saveInboxPosition();if(inboxDirty){inboxDirty=false;render();}}}});
        nav(0);render();
    }
    void open(String a,int s){saveInboxPosition();chatFromArchive=archiveView&&"home".equals(page);chatFromTrash=trashView&&"home".equals(page);historySub=s;allHistory=!chatFromArchive&&!chatFromTrash&&filter==Messages.ALL;subject="";subjectVisible=false;address=a;setChatAddress(a);forceLatestOnShow=true;sub=s;draft="";image=null;page="chat";show();}
    private void iconButton(LinearLayout row,int icon,String label,int color,Runnable action){
        android.widget.FrameLayout touch=new android.widget.FrameLayout(this);View glyph=Ui.navIcon(this,icon,color);android.widget.FrameLayout.LayoutParams gp=new android.widget.FrameLayout.LayoutParams(dp(23),dp(23),Gravity.CENTER);touch.addView(glyph,gp);row.addView(touch,new LinearLayout.LayoutParams(dp(44),dp(44)));touch.setContentDescription(label);touch.setFocusable(true);touch.setOnClickListener(v->action.run());
    }
    private void showTrash(){saveDraft();page="home";archiveView=false;trashView=true;selecting=false;selected.clear();filter=Messages.ALL;unreadOnly=false;searchText="";show();}
    private void toggleSelection(Messages.Item item){if(!selected.add(item.key()))selected.remove(item.key());if(adapter!=null)adapter.notifyDataSetChanged();renderSelection();}
    private void renderSelection(){
        if(selectionBar==null)return;selectionBar.removeAllViews();selectionBar.setVisibility(selecting?View.VISIBLE:View.GONE);if(!selecting)return;
        LinearLayout row=Ui.row(this);selectionBar.addView(row);TextView count=Ui.text(this,selected.size()+" "+t("sélectionnées","selected"),14,Ui.TEXT,true);row.addView(count,new LinearLayout.LayoutParams(0,-2,1));
        CheckBox all=new CheckBox(this);all.setText(t("Tout sélectionner","Select all"));all.setTextColor(Ui.TEXT);all.setButtonTintList(android.content.res.ColorStateList.valueOf(Ui.BLUE));boolean complete=!loading&&failure.isEmpty();boolean checked=!adapter.rows.isEmpty();for(Messages.Item item:adapter.rows)if(!selected.contains(item.key())){checked=false;break;}all.setChecked(checked);all.setEnabled(complete&&!adapter.rows.isEmpty());all.setContentDescription(t("Sélectionner toutes les conversations du filtre, y compris hors écran","Select all conversations in filter, including off-screen"));row.addView(all);all.setOnCheckedChangeListener((v,on)->{for(Messages.Item item:adapter.rows){if(on)selected.add(item.key());else selected.remove(item.key());}adapter.notifyDataSetChanged();renderSelection();});iconButton(row,17,t("Annuler la sélection","Cancel selection"),Ui.MUTED,()->{selected.clear();selecting=false;render();});
        if(!complete)Ui.caption(this,selectionBar,t("Sélection globale disponible après synchronisation complète.","Select all available after full synchronization."));LinearLayout actions=Ui.row(this);selectionBar.addView(actions);
        if(trashView){Ui.weight(Ui.button(this,actions,t("Restaurer","Restore"),()->bulk("restore")));Ui.weight(Ui.action(this,actions,t("Supprimer définitivement","Delete permanently"),Ui.RED,Ui.foreground(Ui.RED),()->bulk("purge")));}
        else{Ui.weight(Ui.button(this,actions,archiveView?t("Désarchiver","Unarchive"):t("Archiver","Archive"),()->bulk(archiveView?"unarchive":"archive")));Ui.weight(Ui.button(this,actions,t("Sourdine","Mute"),()->bulk("mute")));Ui.weight(Ui.button(this,actions,t("Corbeille","Trash"),()->bulk("trash")));}
    }
    private void bulk(String action){
        if(selected.isEmpty())return;Set<String> keys=new HashSet<>(selected);
        if(action.equals("trash")||action.equals("purge")){
            if(loading){Ui.toast(this,t("Attendez la fin de la synchronisation pour cette action.","Wait for synchronization before this action."));return;}
            new AlertDialog.Builder(this).setTitle(action.equals("trash")?t("Déplacer vers la corbeille","Move to trash"):t("Suppression définitive","Permanent deletion")).setMessage(keys.size()+" "+t("conversation(s). ","conversation(s). ")+(action.equals("trash")?t("Seuls les messages actuellement chargés seront placés dans la corbeille. Vous pourrez les restaurer.","Only currently loaded messages will move to trash. You can restore them."):t("Les SMS/MMS sélectionnés dans la corbeille seront supprimés définitivement de la base Android.","Selected trashed SMS/MMS will be permanently deleted from Android."))).setNegativeButton(android.R.string.cancel,null).setPositiveButton(t("Confirmer","Confirm"),(d,w)->applyBulk(keys,action)).show();
        }else applyBulk(keys,action);
    }
    private void applyBulk(Set<String> keys,String action){
        List<Messages.Item> target=new ArrayList<>();Set<String> handled=new HashSet<>();
        if(action.equals("archive")||action.equals("unarchive")){if(!ArchiveStore.setKeys(this,keys,action.equals("archive"))){Ui.toast(this,t("Enregistrement des archives impossible","Cannot save archives"));return;}}
        for(Messages.Item item:data){if(!keys.contains(item.key()))continue;if(action.equals("trash")&&!TrashStore.contains(this,item))target.add(item);else if((action.equals("restore")||action.equals("purge"))&&TrashStore.contains(this,item))target.add(item);
            else if(handled.add(item.key())){if(action.equals("mute"))Messages.mute(this,item.address,true);else if(action.equals("unmute"))Messages.mute(this,item.address,false);}}
        if(action.equals("archive")||action.equals("unarchive"))Ui.toast(this,keys.size()+" "+(action.equals("archive")?t("conversations archivées","conversations archived"):t("conversations désarchivées","conversations unarchived")));if(action.equals("trash"))TrashStore.move(this,target);if(action.equals("restore"))TrashStore.restore(this,target);
        if(action.equals("purge")){worker.execute(()->{int n=TrashStore.purgeSelected(this,target);runOnUiThread(()->{if(!isDestroyed()){Ui.toast(this,n+" "+t("messages supprimés","messages deleted"));load();}});});}
        selecting=false;selected.clear();if("chat".equals(page)&&(action.equals("trash")||action.equals("restore")||action.equals("purge")||action.equals("archive"))){page="home";trashView=chatFromTrash;archiveView=chatFromArchive;draft="";image=null;show();}else render();
    }
    private void chatOptions(){
        saveDraft();String key=Messages.normalized(address)+"|"+historySub;
        if(chatFromTrash){new AlertDialog.Builder(this).setItems(new String[]{t("Restaurer la conversation","Restore conversation"),t("Supprimer définitivement","Delete permanently")},(d,w)->{selected.clear();selected.add(key);bulk(w==0?"restore":"purge");}).show();return;}
        boolean archived=ArchiveStore.contains(this,address,historySub),muted=Messages.muted(this,address);
        new AlertDialog.Builder(this).setItems(new String[]{t("Informations","Information"),t("Rechercher dans la conversation","Search conversation"),t("Thème du chat","Chat theme"),archived?t("Désarchiver","Unarchive"):t("Archiver","Archive"),muted?t("Réactiver les notifications","Unmute"):t("Mettre en sourdine","Mute"),t("Déplacer vers la corbeille","Move to trash"),subjectVisible?t("Masquer l’objet","Hide subject"):t("Afficher le champ objet","Show subject"),t("Messages favoris","Starred messages"),t("Épingler / désépingler","Pin / unpin"),t("Médias échangés","Shared media")},(d,w)->{
            if(w==0)new AlertDialog.Builder(this).setTitle(Messages.name(this,address)).setMessage(address+"\n"+Messages.simLabel(this,sub)).setPositiveButton("OK",null).show();
            if(w==1){EditText q=new EditText(this);q.setSingleLine(true);new AlertDialog.Builder(this).setTitle(t("Rechercher","Search")).setView(q).setPositiveButton(t("Rechercher","Search"),(dd,ww)->{String term=q.getText().toString().toLowerCase(Locale.ROOT);if(term.isEmpty())return;ArrayList<Messages.Item> matches=new ArrayList<>();for(Messages.Item i:data)if(matchesChat(i)&&i.body.toLowerCase(Locale.ROOT).contains(term))matches.add(i);String[] results=new String[matches.size()];for(int j=0;j<results.length;j++)results[j]=DateFormat.getDateInstance().format(new Date(matches.get(j).date))+" · "+matches.get(j).body;new AlertDialog.Builder(this).setTitle(results.length+" "+t("résultats","results")).setItems(results,(x,y)->new AlertDialog.Builder(this).setMessage(matches.get(y).body).setPositiveButton("OK",null).show()).setNegativeButton(android.R.string.cancel,null).show();}).setNegativeButton(android.R.string.cancel,null).show();}
            if(w==2)chooseChatColor();if(w==3||w==4||w==5){if(allHistory&&(w==3||w==5)){Ui.toast(this,t("Choisissez la ligne concernée avant cette action.","Choose the relevant line before this action."));chooseHistorySim();return;}selected.clear();selected.add(key);bulk(w==3?(archived?"unarchive":"archive"):w==4?(muted?"unmute":"mute"):"trash");}if(w==6){subjectVisible=!subjectVisible;if(!subjectVisible)subject="";show();}if(w==7)showStarred();if(w==8){SharedPreferences p=getSharedPreferences("pinned_threads",0);boolean pinned=!p.getBoolean(key,false);p.edit().putBoolean(key,pinned).apply();Ui.toast(this,pinned?t("Conversation épinglée","Conversation pinned"):t("Conversation désépinglée","Conversation unpinned"));}if(w==9)showSharedMedia();
        }).show();
    }
    private void showSharedMedia(){
        ArrayList<Uri> parts=new ArrayList<>();for(Messages.Item item:chatItems())if(matchesChat(item))parts.addAll(item.parts);
        if(parts.isEmpty()){Ui.toast(this,t("Aucun média","No media"));return;}
        ListView grid=new ListView(this);grid.setAdapter(new BaseAdapter(){public int getCount(){return parts.size();}public Object getItem(int i){return parts.get(i);}public long getItemId(int i){return i;}public View getView(int i,View old,android.view.ViewGroup parent){LinearLayout cell=Ui.column(MainActivity.this);Uri u=parts.get(i);MediaPreview.add(MainActivity.this,cell,u,true,()->openMedia(u));return cell;}});new AlertDialog.Builder(this).setTitle(t("Médias échangés","Shared media")).setView(grid).setNegativeButton(android.R.string.cancel,null).show();
    }
    private int chatColor(){return getSharedPreferences("chat_colors",0).getInt(Messages.normalized(address)+"|"+historySub,Ui.BLUE);}
    private void chooseChatColor(){String[] names={"ATOMIC","Rose","Violet","Vert","Orange","Bleu"};int[] colors={Ui.BLUE,0xffe6a8c9,0xffb5a1f2,0xff75d7b2,0xffffba79,0xff82b6ff};new AlertDialog.Builder(this).setTitle(t("Couleur des messages envoyés","Outgoing message color")).setItems(names,(d,w)->{getSharedPreferences("chat_colors",0).edit().putInt(Messages.normalized(address)+"|"+historySub,colors[w]).apply();saveDraft();show();}).show();}
    List<Messages.Item> history(){return data;}
    void contactOpen(String number,int line){if(line==Messages.ALL)line=SubscriptionManager.getDefaultSmsSubscriptionId();open(number,line);}
    private class InboxAdapter extends BaseAdapter {
        final ArrayList<Messages.Item> rows=new ArrayList<>();
        final Set<String> muted=new HashSet<>(),unread=new HashSet<>(),pinned=new HashSet<>();
        final Map<String,Long> stableIds=new HashMap<>();long nextId=1;
        final DateFormat dateFormat=android.text.format.DateFormat.is24HourFormat(MainActivity.this)?new java.text.SimpleDateFormat("dd/MM HH:mm",Locale.getDefault()):DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT);
        public int getCount(){return rows.size();}public Object getItem(int p){return rows.get(p);}
        public boolean hasStableIds(){return true;}public long getItemId(int p){String key=rows.get(p).key();Long id=stableIds.get(key);if(id==null){id=nextId++;stableIds.put(key,id);}return id;}
        class Holder {
            LinearLayout wrap,row;TextView check,avatar,name,time,preview,meta;
            Holder(){
                wrap=Ui.column(MainActivity.this);wrap.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);wrap.setMinimumHeight(dp(68));wrap.setPadding(0,dp(1),0,dp(1));row=Ui.row(MainActivity.this);row.setPadding(dp(8),dp(8),dp(8),dp(8));wrap.addView(row,new LinearLayout.LayoutParams(-1,-2));
                check=Ui.text(MainActivity.this,"",24,Ui.BLUE,true);Ui.center(check);row.addView(check,new LinearLayout.LayoutParams(dp(34),dp(44)));
                avatar=Ui.text(MainActivity.this,"",20,Ui.foreground(Ui.mix(Ui.PANEL,Ui.BLUE)),true);Ui.center(avatar);avatar.setBackground(Ui.shape(MainActivity.this,Ui.mix(Ui.PANEL,Ui.BLUE),50));row.addView(avatar,new LinearLayout.LayoutParams(dp(42),dp(42)));
                LinearLayout col=Ui.column(MainActivity.this);col.setPadding(dp(12),0,0,0);row.addView(col,new LinearLayout.LayoutParams(0,-2,1));LinearLayout top=Ui.row(MainActivity.this);col.addView(top);
                name=Ui.text(MainActivity.this,"",16,Ui.TEXT,false);name.setSingleLine(true);name.setEllipsize(android.text.TextUtils.TruncateAt.END);top.addView(name,new LinearLayout.LayoutParams(0,-2,1));
                time=Ui.text(MainActivity.this,"",11,Ui.MUTED,false);top.addView(time);
                preview=Ui.text(MainActivity.this,"",13,Ui.MUTED,false);preview.setMaxLines(1);preview.setEllipsize(android.text.TextUtils.TruncateAt.END);col.addView(preview);
                meta=Ui.text(MainActivity.this,"",11,Ui.MUTED,false);col.addView(meta);Ui.passiveRow(wrap);wrap.setTag(this);
            }
        }
        public View getView(int p,View old,android.view.ViewGroup parent){
            Holder h=old==null?new Holder():(Holder)old.getTag();Messages.Item m=rows.get(p);boolean checked=selected.contains(m.key()),isUnread=unread.contains(m.key());
            h.check.setVisibility(selecting?View.VISIBLE:View.GONE);h.check.setText(checked?"☑":"☐");h.check.setTextColor(checked?Ui.BLUE:Ui.MUTED);
            h.avatar.setText(m.name.isEmpty()?"?":m.name.substring(0,1).toUpperCase(Locale.ROOT));h.name.setText((pinned.contains(m.key())?"★  ":"")+m.name);h.name.setTypeface(null,isUnread?android.graphics.Typeface.BOLD:android.graphics.Typeface.NORMAL);
            h.time.setText(dateFormat.format(new Date(m.date)));h.preview.setText((m.outgoing()?t("Vous : ","You: "):"")+(m.mms?"MMS · ":"")+m.body);
            boolean scheduled=scheduledByThread.containsKey(m.key());h.meta.setText(m.line+(muted.contains(m.identity())?"  •  🔕":"")+(isUnread?"  •  ●":"")+(scheduled?"  •  ⏰ "+t("Programmé","Scheduled"):""));h.meta.setTextColor(isUnread?Ui.BLUE:Ui.MUTED);return h.wrap;
        }
    }
    private void contacts(){contactsView=new ContactList(this,content);contactsView.refresh();}
    void pickContact(){try{startActivityForResult(new Intent(Intent.ACTION_PICK,android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI),105);}catch(RuntimeException e){newMessage();}}
    private void chooseFilter(){List<Integer> ids=new ArrayList<>();List<String> names=new ArrayList<>();ids.add(Messages.ALL);names.add(t("Toutes les cartes SIM","All SIM cards"));
        for(SubscriptionInfo s:Messages.sims(this)){ids.add(s.getSubscriptionId());names.add(Messages.simLabel(this,s.getSubscriptionId()));}
        Set<Integer> old=new TreeSet<>();for(Messages.Item m:data)if(!ids.contains(m.sub))old.add(m.sub);for(int id:old){ids.add(id);names.add(Messages.simLabel(this,id));}
        new AlertDialog.Builder(this).setTitle(t("Filtrer par SIM","Filter by SIM")).setItems(names.toArray(new String[0]),(d,w)->{filter=ids.get(w);show();}).show();}
    void newMessage(){chatFromTrash=false;chatFromArchive=false;subject="";subjectVisible=false;EditText input=new EditText(this);input.setInputType(android.text.InputType.TYPE_CLASS_PHONE);input.setHint(t("Numéro du destinataire","Recipient number"));
        new AlertDialog.Builder(this).setTitle(t("Nouveau message","New message")).setView(input).setNegativeButton(android.R.string.cancel,null).setPositiveButton(t("Continuer","Continue"),(d,w)->{String a=input.getText().toString().trim();if(!a.matches("[+0-9 ()-]+")){Ui.toast(this,t("Numéro invalide","Invalid number"));return;}open(a,filter>=0?filter:SubscriptionManager.getDefaultSmsSubscriptionId());}).show();}
    private void render(){
        if(contactsView!=null)contactsView.historyChanged();
        if(migrationStatus!=null){int sms=0,mms=0;for(Messages.Item item:data){if(item.mms)mms++;else sms++;}migrationStatus.setText(sms+" SMS • "+mms+" MMS"+(loading?" · "+t("Lecture en cours…","Reading…"):failure.isEmpty()?"":" · "+failure));}
        if("home".equals(page)&&adapter!=null){
            if(inboxMoving&&!selecting){inboxDirty=true;return;}saveInboxPosition();visibleInboxScope=inboxScope();
            String q=searchText.toLowerCase(Locale.ROOT);Set<String> seen=new HashSet<>();Set<String> unread=adapter.unread;unread.clear();adapter.muted.clear();for(Map.Entry<String,?> entry:getSharedPreferences("mute",0).getAll().entrySet())if(Boolean.TRUE.equals(entry.getValue()))adapter.muted.add(entry.getKey());for(Messages.Item m:data)if(!m.read)unread.add(m.key());adapter.rows.clear();adapter.pinned.clear();for(Map.Entry<String,?> entry:getSharedPreferences("pinned_threads",0).getAll().entrySet())if(Boolean.TRUE.equals(entry.getValue()))adapter.pinned.add(entry.getKey());
            for(Messages.Item m:data){if(TrashStore.contains(this,m)!=trashView)continue;if(!trashView&&ArchiveStore.contains(this,m.address,m.sub)!=archiveView)continue;if(filter!=Messages.ALL&&m.sub!=filter)continue;if(unreadOnly&&!unread.contains(m.key()))continue;if(!q.isEmpty()&&!(m.name+" "+m.address+" "+m.body).toLowerCase(Locale.ROOT).contains(q))continue;if(seen.add(m.key()))adapter.rows.add(m);}
            if(!trashView&&!archiveView)adapter.rows.sort((x,y)->Boolean.compare(adapter.pinned.contains(y.key()),adapter.pinned.contains(x.key())));
            adapter.notifyDataSetChanged();restoreInboxPosition();renderSelection();status.setText(loading?(seen.size()+" "+t("conversations · synchronisation…","conversations · synchronizing…")):!failure.isEmpty()?failure:seen.isEmpty()?(data.isEmpty()?t("Aucun SMS/MMS trouvé · utilisez Migration","No SMS/MMS found · use Migration"):(trashView?t("Corbeille vide","Trash empty"):archiveView?t("Aucune conversation archivée","No archived conversations"):t("Aucun résultat","No results"))):seen.size()+" "+t("conversations","conversations"));return;
        }
        if(!"chat".equals(page)||chatAdapter==null)return;
        if(chatMoving){chatDirty=true;return;}
        List<Messages.Item> thread=new ArrayList<>();for(Messages.Item m:chatItems())if(matchesChat(m))thread.add(m);
        if(chatHeading!=null){for(Messages.Item m:thread){if(!m.name.isEmpty()&&!m.name.equals(m.address)){cachedChatName=m.name;chatHeading.setText(m.name);break;}}}
        Collections.reverse(thread);if(!chatFromTrash){for(PendingMms p:pendingMms)if(matchesChat(p.item))thread.add(p.item);thread.sort(Comparator.comparingLong(x->x.date));}
        ScrollAnchor anchor=savedChatAnchor!=null?savedChatAnchor:captureChatAnchor();savedChatAnchor=null;
        chatAdapter.rows.clear();chatAdapter.rows.addAll(thread);chatAdapter.notifyDataSetChanged();
        if(!thread.isEmpty()){if(followLatest){chatList.setSelection(thread.size()-1);queueBottom();}else if(anchor!=null){ArrayList<String> keys=new ArrayList<>(thread.size());for(Messages.Item row:thread)keys.add(row.uri().toString());chatList.setSelectionFromTop(anchor.resolve(keys),anchor.offset);}}
        if(!chatFromTrash)markThreadRead(thread);final ListView current=chatList;current.post(()->{if(chatList==current)updateJumpLatest();});
    }
    private ScrollAnchor captureChatAnchor(){if(chatList==null||chatAdapter==null||chatList.getChildCount()==0)return null;int first=chatList.getFirstVisiblePosition();if(first<0||first>=chatAdapter.rows.size())return null;return new ScrollAnchor(chatAdapter.rows.get(first).uri().toString(),first,chatList.getChildAt(0).getTop()-chatList.getPaddingTop());}
    private void queueBottom(){if(!followLatest||chatMoving||chatList==null||chatAdapter==null||chatAdapter.rows.isEmpty()||bottomQueued)return;ListView current=chatList;bottomQueued=true;current.post(()->{if(chatList!=current)return;bottomQueued=false;if(!followLatest||chatMoving||chatAdapter==null||chatAdapter.rows.isEmpty())return;int last=chatAdapter.rows.size()-1;if(!current.canScrollVertically(1))return;if(current.getLastVisiblePosition()==last&&current.getChildCount()>0){View child=current.getChildAt(current.getChildCount()-1);int end=current.getHeight()-current.getPaddingBottom();if(child.getBottom()>end)current.setSelectionFromTop(last,end-child.getHeight()-current.getPaddingTop());}else current.setSelection(last);updateJumpLatest();});}
    private void updateJumpLatest(){if(jumpLatest==null||chatList==null)return;boolean visible=chatAdapter!=null&&!chatAdapter.rows.isEmpty()&&chatList.canScrollVertically(1);int state=visible?View.VISIBLE:View.GONE;if(jumpLatest.getVisibility()!=state)jumpLatest.setVisibility(state);}
    private void jumpToLatest(){if(chatList==null||chatAdapter==null)return;followLatest=true;chatUserScroll=false;chatList.smoothScrollBy(0,0);chatMoving=false;if(chatDirty){chatDirty=false;render();}if(!chatAdapter.rows.isEmpty()){chatList.setSelection(chatAdapter.rows.size()-1);queueBottom();ListView current=chatList;current.post(()->{if(chatList==current)updateJumpLatest();});}}
    private void onScheduledChanged(){if(isDestroyed())return;refreshScheduled();renderScheduledPanel();if(adapter!=null){if(inboxMoving)inboxDirty=true;else adapter.notifyDataSetChanged();}}
    private void refreshScheduled(){scheduledEntries=ScheduledStore.entries(this);scheduledByThread.clear();for(ScheduledStore.Entry e:scheduledEntries)if("pending".equals(e.state))scheduledByThread.put(Messages.normalized(e.address)+"|"+e.sub,"1");}
    private boolean scheduledMatches(ScheduledStore.Entry e,String identity,int line){return Messages.normalized(e.address).equals(identity)&&(line==Messages.ALL||e.sub==line);}
    private void renderScheduledPanel(){
        if(scheduledPanel==null)return;scheduledPanel.removeAllViews();int count=0;ScheduledStore.Entry first=null;for(ScheduledStore.Entry e:scheduledEntries){if(("pending".equals(e.state)||"sending".equals(e.state)||"failed".equals(e.state))&&scheduledMatches(e,activeAddress,allHistory?Messages.ALL:historySub)){if(first==null)first=e;count++;}}
        scheduledPanel.setVisibility(count==0?View.GONE:View.VISIBLE);if(first==null)return;
        final ScheduledStore.Entry entry=first;LinearLayout row=Ui.row(this);row.setPadding(dp(10),dp(8),dp(10),dp(8));row.setBackground(Ui.shape(this,Ui.PANEL,16));scheduledPanel.addView(row,new LinearLayout.LayoutParams(-1,-2));row.addView(Ui.navIcon(this,19,Ui.BLUE),new LinearLayout.LayoutParams(dp(24),dp(24)));LinearLayout col=Ui.column(this);col.setPadding(dp(10),0,dp(4),0);row.addView(col,new LinearLayout.LayoutParams(0,-2,1));String label="pending".equals(entry.state)?t("SMS programmé","Scheduled SMS")+" · "+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(entry.when)):ScheduledStore.label(entry.state);col.addView(Ui.text(this,label+(count>1?" · +"+(count-1):""),12,Ui.BLUE,true));TextView body=Ui.text(this,entry.body,14,Ui.foreground(Ui.PANEL),false);body.setMaxLines(2);body.setEllipsize(android.text.TextUtils.TruncateAt.END);col.addView(body);row.setContentDescription(label);row.setOnClickListener(v->showScheduled());row.setFocusable(true);
    }
    private boolean matchesChat(Messages.Item m){return m.identity().equals(activeAddress)&&(allHistory||m.sub==historySub)&&TrashStore.contains(this,m)==chatFromTrash;}
    private void markThreadRead(List<Messages.Item> thread){
        if(!Messages.role(this))return;
        ArrayList<Messages.Item> pending=new ArrayList<>();
        for(Messages.Item m:thread){if(!m.localPreview&&!m.read&&readPending.add(m.uri().toString()))pending.add(m);}
        if(pending.isEmpty())return;
        worker.execute(()->{
            Set<String> success=new HashSet<>();
            for(Messages.Item m:pending){if(Thread.currentThread().isInterrupted())break;try{ContentValues values=new ContentValues();values.put("read",1);values.put("seen",1);if(getContentResolver().update(m.uri(),values,null,null)>0)success.add(m.uri().toString());}catch(RuntimeException ignored){}}
            runOnUiThread(()->{if(isDestroyed())return;for(Messages.Item m:pending){readPending.remove(m.uri().toString());if(success.contains(m.uri().toString()))m.read=true;}for(Messages.Item m:data)if(!m.read&&success.contains(m.uri().toString()))m.read=true;if("home".equals(page))render();});
        });
    }
    private class ChatAdapter extends BaseAdapter {
        final ArrayList<Messages.Item> rows=new ArrayList<>();
        final DateFormat dayFormat=DateFormat.getDateInstance(DateFormat.LONG),clock=android.text.format.DateFormat.getTimeFormat(MainActivity.this);
        final int sentColor=chatColor();
        public int getCount(){return rows.size();}public Object getItem(int p){return rows.get(p);}public long getItemId(int p){Messages.Item m=rows.get(p);return m.id*2+(m.mms?1:0);}public boolean hasStableIds(){return true;}
        class Holder {
            LinearLayout root,row,bubble,attachments;TextView date,body,stamp;
            Holder(){root=Ui.column(MainActivity.this);date=Ui.text(MainActivity.this,"",12,Ui.MUTED,true);Ui.center(date);date.setPadding(0,dp(10),0,dp(5));root.addView(date);row=Ui.row(MainActivity.this);root.addView(row,new LinearLayout.LayoutParams(-1,-2));bubble=Ui.column(MainActivity.this);bubble.setPadding(dp(12),dp(7),dp(12),dp(7));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMargins(0,dp(5),0,dp(5));row.addView(bubble,lp);body=Ui.text(MainActivity.this,"",15,Ui.TEXT,false);body.setMaxWidth(Math.round(getResources().getDisplayMetrics().widthPixels*.70f));body.setTextIsSelectable(false);bubble.addView(body);stamp=Ui.text(MainActivity.this,"",10,Ui.MUTED,false);stamp.setGravity(Gravity.END);attachments=Ui.column(MainActivity.this);bubble.addView(attachments);bubble.addView(stamp);root.setTag(this);}
        }
        public View getView(int p,View old,android.view.ViewGroup parent){Holder h=old==null?new Holder():(Holder)old.getTag();Messages.Item m=rows.get(p);String day=dayFormat.format(new Date(m.date));h.date.setText(day);h.date.setVisibility(p==0||!day.equals(dayFormat.format(new Date(rows.get(p-1).date)))?View.VISIBLE:View.GONE);
            int color=m.outgoing()?sentColor:Ui.PANEL;h.row.setGravity(m.outgoing()?Gravity.END:Gravity.START);h.bubble.setBackground(Ui.shape(MainActivity.this,color,Ui.rounding));h.bubble.setPadding(dp(m.parts.isEmpty()?12:6),dp(m.parts.isEmpty()?7:6),dp(m.parts.isEmpty()?12:6),dp(6));h.body.setPadding(dp(m.parts.isEmpty()?0:6),0,dp(m.parts.isEmpty()?0:6),0);h.body.setTextColor(Ui.foreground(color));h.body.setText(m.body);h.bubble.setOnLongClickListener(v->{if(m.localPreview)previewActions(m);else messageActions(m);return true;});h.body.setOnLongClickListener(v->{if(m.localPreview)previewActions(m);else messageActions(m);return true;});h.body.setVisibility(m.body.isEmpty()||(!m.parts.isEmpty()&&(m.body.equals("Pièce jointe MMS")||m.body.equals("MMS attachment")))?View.GONE:View.VISIBLE);h.stamp.setTextColor(Ui.foreground(color));h.stamp.setText(m.localPreview?"◷ "+previewStatus(m):(getSharedPreferences("starred_messages",0).getBoolean(starKey(m),false)?"★  ":"")+clock.format(new Date(m.date))+(allHistory?" · "+m.line:"")+(m.type==5?" · "+t("Échec","Failed"):m.type==4?" · "+t("Envoi…","Sending…"):""));
            h.attachments.removeAllViews();h.attachments.setVisibility(m.parts.isEmpty()?View.GONE:View.VISIBLE);
            for(Uri part:m.parts)MediaPreview.add(MainActivity.this,h.attachments,part,false,()->openMedia(part));return h.root;
        }
    }
    private void messageActions(Messages.Item item){
        if(chatFromTrash)return;
        String[] actions={t("Copier le texte","Copy text"),t("Répondre avec citation","Reply with quote"),t("Partager le texte","Share text"),t("Informations","Information"),t("Mettre en favori / retirer","Star / unstar")};
        new AlertDialog.Builder(this).setTitle(t("Options du message","Message options")).setItems(actions,(d,w)->{
            if(w==0){getSystemService(android.content.ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("SMS",item.body));Ui.toast(this,t("Texte copié","Text copied"));}
            else if(w==1&&composer!=null){closeMediaPanel();String quote=item.body.replace("\n"," ");if(quote.length()>240)quote=quote.substring(0,240)+"…";composer.getText().insert(0,"> "+quote+"\n\n");composer.setSelection(composer.length());saveDraft();composer.requestFocus();android.view.inputmethod.InputMethodManager keyboard=getSystemService(android.view.inputmethod.InputMethodManager.class);if(keyboard!=null)keyboard.showSoftInput(composer,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);}
            else if(w==2)startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,item.body),t("Partager","Share")));
            else if(w==3)new AlertDialog.Builder(this).setTitle(item.mms?"MMS":"SMS").setMessage(DateFormat.getDateTimeInstance().format(new Date(item.date))+"\n"+item.line+"\n"+(item.outgoing()?t("Envoyé / sortant","Outgoing"):t("Reçu","Incoming"))).setPositiveButton("OK",null).show();
            else if(w==4){SharedPreferences p=getSharedPreferences("starred_messages",0);String key=starKey(item);boolean star=!p.getBoolean(key,false);p.edit().putBoolean(key,star).apply();if(chatAdapter!=null)chatAdapter.notifyDataSetChanged();Ui.toast(this,star?t("Message ajouté aux favoris","Message starred"):t("Message retiré des favoris","Message unstarred"));}
        }).show();
    }
    private String starKey(Messages.Item m){return (m.mms?"m":"s")+":"+m.id+":"+m.date;}
    private void showStarred(){ArrayList<Messages.Item> found=new ArrayList<>();SharedPreferences p=getSharedPreferences("starred_messages",0);for(Messages.Item m:chatItems())if(matchesChat(m)&&p.getBoolean(starKey(m),false))found.add(m);if(found.isEmpty()){Ui.toast(this,t("Aucun message favori","No starred messages"));return;}String[] labels=new String[found.size()];for(int i=0;i<found.size();i++)labels[i]=DateFormat.getDateInstance().format(new Date(found.get(i).date))+" · "+found.get(i).body;new AlertDialog.Builder(this).setTitle(t("Messages favoris","Starred messages")).setItems(labels,(d,w)->{if(chatAdapter!=null)for(int j=0;j<chatAdapter.rows.size();j++)if(starKey(chatAdapter.rows.get(j)).equals(starKey(found.get(w)))){followLatest=false;chatList.setSelection(j);break;}}).setNegativeButton(android.R.string.cancel,null).show();}
    private void chooseHistorySim(){saveDraft();List<Integer> ids=new ArrayList<>();List<String> labels=new ArrayList<>();if(!chatFromTrash&&!chatFromArchive){ids.add(Messages.ALL);labels.add(t("Toutes les SIM, anciennes et inconnues","All SIMs, previous and unknown"));}Set<Integer> found=new TreeSet<>();found.add(historySub);for(Messages.Item m:chatItems())if(TrashStore.contains(this,m)==chatFromTrash)found.add(m.sub);for(int id:found){ids.add(id);labels.add(Messages.simLabel(this,id));}new AlertDialog.Builder(this).setTitle(t("Historique de la conversation","Conversation history")).setItems(labels.toArray(new String[0]),(d,w)->{int id=ids.get(w);allHistory=id==Messages.ALL;if(!allHistory)historySub=id;show();}).show();}
    private void chat(){
        Ui.caption(this,content,address==null?"":address);
        if(!chatFromTrash&&!chatFromArchive){TextView scope=Ui.text(this,(allHistory?t("Historique : toutes les SIM","History: all SIMs"):t("Historique : ","History: ")+Messages.simLabel(this,historySub))+" ▾",12,Ui.BLUE,true);scope.setPadding(0,dp(6),0,dp(8));content.addView(scope);scope.setOnClickListener(v->chooseHistorySim());}
        if(chatFromTrash)Ui.caption(this,content,t("Conversation dans la corbeille · restaurez-la pour répondre","Trashed conversation · restore to reply"));
        else if(ArchiveStore.contains(this,address,historySub))Ui.caption(this,content,t("Conversation archivée","Archived conversation"));
        chatList=new ListView(this);chatList.setDivider(null);chatList.setCacheColorHint(android.graphics.Color.TRANSPARENT);chatList.setSelector(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));chatList.setStackFromBottom(true);chatAdapter=new ChatAdapter();chatList.setAdapter(chatAdapter);FrameLayout viewport=new FrameLayout(this);content.addView(viewport,new LinearLayout.LayoutParams(-1,0,1));viewport.addView(chatList,new FrameLayout.LayoutParams(-1,-1));
        FrameLayout latest=new FrameLayout(this);Ui.surface(this,latest,Ui.PANEL,26);latest.setElevation(dp(5));latest.addView(Ui.navIcon(this,18,Ui.foreground(Ui.PANEL)),new FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER));FrameLayout.LayoutParams jp=new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.BOTTOM|Gravity.END);jp.setMargins(0,0,dp(8),dp(8));viewport.addView(latest,jp);latest.setVisibility(View.GONE);latest.setContentDescription(t("Revenir aux derniers messages","Jump to latest messages"));latest.setFocusable(true);latest.setOnClickListener(v->jumpToLatest());jumpLatest=latest;
        chatList.setOnScrollListener(new AbsListView.OnScrollListener(){public void onScroll(AbsListView v,int first,int visible,int total){updateJumpLatest();}public void onScrollStateChanged(AbsListView v,int state){if(state==SCROLL_STATE_TOUCH_SCROLL){chatUserScroll=true;followLatest=false;}chatMoving=state!=SCROLL_STATE_IDLE;if(!chatMoving){if(chatUserScroll){followLatest=!v.canScrollVertically(1);chatUserScroll=false;}if(chatDirty){chatDirty=false;render();}queueBottom();}updateJumpLatest();}});final ListView observedList=chatList;observedList.getViewTreeObserver().addOnGlobalLayoutListener(()->{if(chatList==observedList&&followLatest&&!chatMoving&&observedList.canScrollVertically(1))queueBottom();});if(chatFromTrash){render();return;}
        LinearLayout controls=Ui.column(this);controls.setPadding(dp(8),dp(3),dp(8),dp(6));frame.addView(controls);scheduledPanel=Ui.column(this);controls.addView(scheduledPanel);renderScheduledPanel();
        LinearLayout top=Ui.row(this);controls.addView(top);TextView sim=Ui.text(this,t("Envoi : ","Send via: ")+Messages.simLabel(this,sub)+" ▾",12,Ui.MUTED,true);top.addView(sim,new LinearLayout.LayoutParams(0,dp(32),1));sim.setGravity(Gravity.CENTER_VERTICAL);sim.setOnClickListener(v->{saveDraft();chooseSendSim();});
        TextView mode=Ui.text(this,image!=null||subjectVisible?"MMS":"SMS",11,Ui.MUTED,false);top.addView(mode);
        if(subjectVisible){subjectField=new EditText(this);subjectField.setSingleLine(true);subjectField.setTextColor(Ui.TEXT);subjectField.setHintTextColor(Ui.MUTED);subjectField.setHint(t("Objet du MMS","MMS subject"));subjectField.setText(subject);controls.addView(subjectField);}
        if(image!=null){LinearLayout draftCard=Ui.column(this);draftCard.setPadding(dp(8),dp(4),dp(8),dp(4));draftCard.setBackground(Ui.shape(this,Ui.PANEL,Ui.rounding));controls.addView(draftCard);LinearLayout att=Ui.row(this);draftCard.addView(att);TextView title=Ui.text(this,t("Pièce jointe · MMS","Attachment · MMS"),12,Ui.foreground(Ui.PANEL),true);att.addView(title,new LinearLayout.LayoutParams(0,-2,1));iconButton(att,20,t("Remplacer la pièce jointe","Replace attachment"),Ui.MUTED,()->pickMedia("image/*",null,true));iconButton(att,17,t("Retirer la pièce jointe","Remove attachment"),Ui.MUTED,()->{saveDraft();image=null;show();});LinearLayout preview=Ui.column(this);preview.setGravity(Gravity.CENTER_HORIZONTAL);draftCard.addView(preview,new LinearLayout.LayoutParams(-1,-2));final Uri selectedImage=image;MediaPreview.add(this,preview,selectedImage,true,()->openMedia(selectedImage));}
        LinearLayout row=Ui.row(this);controls.addView(row);LinearLayout pill=Ui.row(this);pill.setBackground(Ui.shape(this,Ui.PANEL,28));row.addView(pill,new LinearLayout.LayoutParams(0,-2,1));
        iconButton(pill,10,t("Ajouter une pièce jointe","Add attachment"),Ui.foreground(Ui.PANEL),this::attachmentMenu);
        composer=new RichComposer(this,this::receiveKeyboardMedia);composer.setTextColor(Ui.foreground(Ui.PANEL));composer.setHintTextColor(Ui.MUTED);composer.setHint(t("Message","Message"));composer.setMaxLines(5);composer.setMinHeight(dp(48));composer.setTextSize(15*Ui.scale);composer.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);composer.setText(draft);composer.setBackground(null);composer.setPadding(dp(3),dp(8),dp(3),dp(8));pill.addView(composer,new LinearLayout.LayoutParams(0,-2,1));
        iconButton(pill,11,t("Émojis","Emoji"),Ui.foreground(Ui.PANEL),this::emojiMenu);if(getResources().getConfiguration().screenWidthDp>=360)iconButton(pill,20,t("Galerie","Gallery"),Ui.foreground(Ui.PANEL),()->pickMedia("image/*",null,true));composer.setOnClickListener(v->closeMediaPanel());
        android.widget.FrameLayout send=new android.widget.FrameLayout(this);Ui.surface(this,send,chatColor(),30);View glyph=Ui.navIcon(this,12,Ui.foreground(chatColor()));send.addView(glyph,new android.widget.FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER));LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(dp(48),dp(48));sp.leftMargin=dp(6);row.addView(send,sp);send.setFilterTouchesWhenObscured(true);send.setContentDescription(t("Envoyer · appui long pour programmer","Send · long press to schedule"));send.setOnClickListener(v->send());send.setOnLongClickListener(v->{closeMediaPanel();scheduleMessage();return true;});
        mediaPanel=Ui.column(this);mediaPanel.setVisibility(View.GONE);controls.addView(mediaPanel,new LinearLayout.LayoutParams(-1,-2));
        content.setFocusableInTouchMode(true);content.requestFocus();render();
    }
    private void openMedia(Uri part){try{startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(part,getContentResolver().getType(part)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));}catch(RuntimeException e){Ui.toast(this,t("Aucun lecteur disponible","No viewer available"));}}
    private void attachmentMenu(){toggleMediaPanel(0);}
    private void emojiMenu(){toggleMediaPanel(1);}
    private void closeMediaPanel(){mediaTab=-1;if(mediaPanel!=null){mediaPanel.setVisibility(View.GONE);mediaPanel.removeAllViews();}}
    private void toggleMediaPanel(int tab){
        if(mediaPanel==null)return;if(mediaTab==tab){closeMediaPanel();return;}saveDraft();
        boolean bottom=followLatest;
        android.view.inputmethod.InputMethodManager keyboard=getSystemService(android.view.inputmethod.InputMethodManager.class);
        if(keyboard!=null&&composer!=null)keyboard.hideSoftInputFromWindow(composer.getWindowToken(),0);
        if(composer!=null)composer.clearFocus();content.requestFocus();
        mediaTab=tab;mediaPanel.removeAllViews();mediaPanel.setPadding(dp(8),dp(7),dp(8),dp(4));mediaPanel.setBackground(Ui.shape(this,Ui.PANEL,24));mediaPanel.setVisibility(View.VISIBLE);
        View handle=new View(this);handle.setBackground(Ui.shape(this,Ui.MUTED,3));LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(dp(36),dp(4));hp.gravity=Gravity.CENTER_HORIZONTAL;mediaPanel.addView(handle,hp);
        LinearLayout heading=Ui.row(this);mediaPanel.addView(heading);TextView title=Ui.text(this,t("Ajouter au message","Add to message"),15,Ui.foreground(Ui.PANEL),true);heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));iconButton(heading,17,t("Fermer","Close"),Ui.MUTED,this::closeMediaPanel);
        LinearLayout tabs=Ui.row(this);mediaPanel.addView(tabs);String[] labels={t("Médias","Media"),"Emoji"};for(int i=0;i<labels.length;i++){final int ix=i;int bg=i==tab?Ui.BLUE:Ui.BG;TextView v=Ui.text(this,labels[i],12,Ui.foreground(bg),i==tab);Ui.center(v);Ui.surface(this,v,bg,16);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(36),1);lp.setMargins(dp(2),0,dp(2),dp(3));tabs.addView(v,lp);v.setOnClickListener(x->{if(ix!=mediaTab)toggleMediaPanel(ix);});}
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);int screen=getResources().getConfiguration().screenHeightDp;mediaPanel.addView(scroll,new LinearLayout.LayoutParams(-1,dp(Math.max(100,Math.min(218,screen/3)))));LinearLayout area=Ui.column(this);scroll.addView(area);
        if(tab==0){
            String[] names={t("Galerie","Gallery"),t("Appareil photo","Camera"),t("Fichiers média","Media files"),t("Audio","Audio"),t("Vidéo","Video"),t("Contact","Contact"),t("Programmer","Schedule")};
            int[] icons={20,21,24,25,26,2,19};
            Runnable[] actions={()->pickMedia("image/*",null,true),this::capturePhoto,()->pickMedia("*/*",new String[]{"image/*","audio/*","video/*"},false),()->pickMedia("audio/*",null,false),()->pickMedia("video/*",null,true),this::attachContact,()->{closeMediaPanel();scheduleMessage();}};
            addMediaGrid(area,names,icons,actions);
        }else{
            EmojiPanel.add(this,area,this::insertEmoji,this::openRichKeyboard);
        }
        mediaPanel.setAlpha(0f);mediaPanel.setTranslationY(dp(12));mediaPanel.animate().alpha(1f).translationY(0f).setDuration(150).start();
        if(bottom)queueBottom();
    }
    private void addMediaGrid(LinearLayout area,String[] names,int[] icons,Runnable[] actions){
        int cols=getResources().getConfiguration().screenWidthDp>=360?4:3;
        for(int i=0;i<names.length;i+=cols){LinearLayout line=Ui.row(this);line.setGravity(Gravity.TOP);area.addView(line);for(int j=0;j<cols;j++){int at=i+j;LinearLayout cell=Ui.column(this);cell.setGravity(Gravity.CENTER_HORIZONTAL);cell.setPadding(dp(2),dp(5),dp(2),dp(5));line.addView(cell,new LinearLayout.LayoutParams(0,-2,1));if(at>=names.length)continue;
            FrameLayout circle=new FrameLayout(this);circle.setBackground(Ui.shape(this,Ui.BG,30));circle.addView(Ui.navIcon(this,icons[at],Ui.BLUE),new FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER));cell.addView(circle,new LinearLayout.LayoutParams(dp(50),dp(50)));
            TextView label=Ui.text(this,names[at],11,Ui.foreground(Ui.PANEL),true);label.setGravity(Gravity.CENTER);label.setPadding(0,dp(4),0,0);label.setMaxLines(2);cell.addView(label,new LinearLayout.LayoutParams(-1,-2));cell.setFocusable(true);cell.setContentDescription(names[at]);cell.setOnClickListener(v->actions[at].run());
        }}
    }
    private void insertEmoji(String emoji){if(composer==null)return;int pos=Math.max(0,composer.getSelectionStart());if(composer.getSelectionStart()<0)pos=composer.length();composer.getText().insert(pos,emoji);composer.setSelection(Math.min(pos+emoji.length(),composer.length()));saveDraft();LinkedHashSet<String> recent=new LinkedHashSet<>();recent.add(emoji);recent.addAll(Arrays.asList(getSharedPreferences("emoji_recent",0).getString("items","").split(" ")));ArrayList<String> kept=new ArrayList<>();for(String item:recent){if(!item.isEmpty())kept.add(item);if(kept.size()>=12)break;}getSharedPreferences("emoji_recent",0).edit().putString("items",String.join(" ",kept)).apply();}
    private void openRichKeyboard(){closeMediaPanel();if(composer==null)return;composer.requestFocus();composer.post(()->{if(composer!=null){android.view.inputmethod.InputMethodManager keyboard=getSystemService(android.view.inputmethod.InputMethodManager.class);if(keyboard!=null)keyboard.showSoftInput(composer,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);}});}
    private boolean receiveKeyboardMedia(android.view.inputmethod.InputContentInfo info,int flags){
        if(info==null||info.getDescription()==null||info.getContentUri()==null||!"content".equals(info.getContentUri().getScheme())||!"chat".equals(page)||chatFromTrash||composer==null||image!=null||submitting)return false;
        String mime=null;for(String type:new String[]{"image/gif","image/png","image/webp","image/jpeg"})if(info.getDescription().hasMimeType(type)){mime=type;break;}if(mime==null)return false;
        boolean granted=(flags&android.view.inputmethod.InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION)!=0;
        try{if(granted)info.requestPermission();}catch(RuntimeException e){return false;}
        final String type=mime,target=address;final int line=sub;final Uri uri=info.getContentUri();final EditText editor=composer;
        Ui.toast(this,t("Préparation du média…","Preparing media…"));
        worker.execute(()->{
            java.io.File file=null;Uri result=null;
            try{
                if(!"content".equals(uri.getScheme()))throw new java.io.IOException();
                java.io.File dir=new java.io.File(getCacheDir(),"attachments");if(!dir.exists()&&!dir.mkdirs())throw new java.io.IOException();
                String ext=type.equals("image/gif")?".gif":type.equals("image/webp")?".webp":type.equals("image/png")?".png":".jpg";
                file=java.io.File.createTempFile("keyboard-",ext,dir);int limit=type.equals("image/gif")?1024*1024:8*1024*1024;
                try(java.io.InputStream in=getContentResolver().openInputStream(uri);java.io.FileOutputStream out=new java.io.FileOutputStream(file)){if(in==null)throw new java.io.IOException();byte[] buffer=new byte[8192];int n,total=0;while((n=in.read(buffer))!=-1){total+=n;if(total>limit)throw new java.io.IOException("Media too large");out.write(buffer,0,n);}if(total==0)throw new java.io.IOException();}
                try(java.io.InputStream verify=new java.io.FileInputStream(file)){byte[] prefix=new byte[12];int n=verify.read(prefix);if(!MediaSignature.matches(type,prefix,n))throw new java.io.IOException("Invalid image signature");}
                result=androidx.core.content.FileProvider.getUriForFile(this,getPackageName()+".updates",file);
            }catch(Exception e){if(file!=null)file.delete();}finally{if(granted)try{info.releasePermission();}catch(RuntimeException ignored){}}
            final Uri attachment=result;final java.io.File temp=file;
            runOnUiThread(()->{if(isDestroyed()||!"chat".equals(page)||composer!=editor||!Objects.equals(target,address)||line!=sub||image!=null){if(temp!=null)temp.delete();return;}if(attachment==null){Ui.toast(this,t("Média inaccessible ou trop volumineux (GIF : 1 Mo maximum)","Media inaccessible or too large (GIF: 1 MB maximum)"));return;}saveDraft();image=attachment;show();});
        });return true;
    }
    private void pickMedia(String mime,String[] allowed,boolean photoPicker){
        saveDraft();closeMediaPanel();if(photoPicker&&Build.VERSION.SDK_INT>=33){try{startActivityForResult(new Intent(android.provider.MediaStore.ACTION_PICK_IMAGES).setType(mime),104);return;}catch(ActivityNotFoundException|IllegalArgumentException ignored){}}
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType(mime).addCategory(Intent.CATEGORY_OPENABLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);if(allowed!=null)i.putExtra(Intent.EXTRA_MIME_TYPES,allowed);
        try{startActivityForResult(i,104);}catch(ActivityNotFoundException e){Ui.toast(this,t("Sélecteur de fichiers indisponible","File picker unavailable"));}
    }
    private void attachContact(){saveDraft();closeMediaPanel();try{startActivityForResult(new Intent(Intent.ACTION_PICK,android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI),107);}catch(RuntimeException e){Ui.toast(this,t("Contacts indisponibles","Contacts unavailable"));}}
    private void capturePhoto(){
        saveDraft();closeMediaPanel();try{java.io.File dir=new java.io.File(getCacheDir(),"attachments");if(!dir.exists()&&!dir.mkdirs())throw new java.io.IOException();java.io.File file=java.io.File.createTempFile("photo-",".jpg",dir);cameraOutput=androidx.core.content.FileProvider.getUriForFile(this,getPackageName()+".updates",file);Intent i=new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);i.putExtra(android.provider.MediaStore.EXTRA_OUTPUT,cameraOutput);i.setClipData(ClipData.newRawUri("photo",cameraOutput));i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);startActivityForResult(i,106);}catch(Exception e){cameraOutput=null;Ui.toast(this,t("Appareil photo indisponible","Camera unavailable"));}
    }
    private void finishPhoto(Intent i,boolean success){
        Uri captured=cameraOutput;cameraOutput=null;if(captured!=null)revokeUriPermission(captured,Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);if(!success)return;
        try{if(captured!=null){try(android.content.res.AssetFileDescriptor fd=getContentResolver().openAssetFileDescriptor(captured,"r")){if(fd!=null&&fd.getLength()>0){image=captured;show();return;}}}
            android.graphics.Bitmap pic=i==null||i.getExtras()==null?null:(android.graphics.Bitmap)i.getExtras().get("data");if(pic!=null){java.io.File dir=new java.io.File(getCacheDir(),"attachments");if(!dir.exists()&&!dir.mkdirs())throw new java.io.IOException();java.io.File file=java.io.File.createTempFile("photo-",".jpg",dir);try(java.io.FileOutputStream out=new java.io.FileOutputStream(file)){pic.compress(android.graphics.Bitmap.CompressFormat.JPEG,90,out);}image=androidx.core.content.FileProvider.getUriForFile(this,getPackageName()+".updates",file);show();return;}
        }catch(Exception ignored){}Ui.toast(this,t("Photo indisponible","Photo unavailable"));
    }
    private void saveDraft(){if(composer!=null)draft=composer.getText().toString();if(subjectField!=null)subject=subjectField.getText().toString();}
    private void chooseSendSim(){List<SubscriptionInfo> sims=Messages.sims(this);if(sims.isEmpty()){Ui.toast(this,t("Aucune SIM active accessible","No active SIM available"));permissions();return;}
        String[] names=new String[sims.size()];for(int j=0;j<sims.size();j++)names[j]=Messages.simLabel(this,sims.get(j).getSubscriptionId());
        new AlertDialog.Builder(this).setTitle(t("Carte SIM d’envoi","Sending SIM")).setItems(names,(d,w)->{sub=sims.get(w).getSubscriptionId();show();}).show();}
    private boolean readyToSend(){
        saveDraft();if(submitting||chatFromTrash)return false;if(!Messages.role(this)){askRole();return false;}
        if(!permission(Manifest.permission.SEND_SMS)){permissions();return false;}
        if(address==null||!address.matches("[+0-9 ()-]+")){Ui.toast(this,t("Envoi individuel uniquement","Single-recipient sending only"));return false;}
        if(draft.trim().isEmpty()&&image==null&&subject.trim().isEmpty())return false;
        if(!SubscriptionManager.isValidSubscriptionId(sub)||Messages.sims(this).stream().noneMatch(s->s.getSubscriptionId()==sub)){chooseSendSim();return false;}
        return true;
    }
    private void clearComposer(){draft="";image=null;subject="";forceLatestOnShow=true;show();}
    private void send(){
        if(!readyToSend())return;
        final String recipient=address,body=draft,obj=subject;final int line=sub;final Uri photo=image;final boolean mms=photo!=null||!obj.isEmpty();
        submitting=true;if(mms){sendMmsWithPreview(recipient,body,line,photo,obj);return;}clearComposer();
        worker.execute(()->{try{
            Messages.send(this,recipient,body,line);
            runOnUiThread(()->{submitting=false;if(!isDestroyed())load();});
        }catch(Exception e){runOnUiThread(()->{submitting=false;if(isDestroyed())return;saveDraft();if("chat".equals(page)&&recipient.equals(address)&&line==sub&&draft.isEmpty()&&image==null&&subject.isEmpty()){draft=body;image=photo;subject=obj;show();}else new AlertDialog.Builder(this).setTitle(t("Échec de l’envoi","Send failed")).setMessage(body).setPositiveButton(t("Copier le texte","Copy text"),(d,w)->getSystemService(android.content.ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("SMS",body))).setNegativeButton(android.R.string.cancel,null).show();Ui.toast(this,t("Échec de l’envoi","Send failed"));});}});
    }
    private void sendMmsWithPreview(String recipient,String body,int line,Uri photo,String obj){
        Messages.Item item=new Messages.Item();item.localPreview=true;item.mms=true;item.read=true;item.id=nextPreviewId--;item.type=4;item.date=System.currentTimeMillis();item.sub=line;item.address=recipient;item.name=chatName();item.line=Messages.simLabel(this,line);item.body=body;if(photo!=null)item.parts.add(photo);
        String expected=obj.isEmpty()?body:body.isEmpty()?obj:obj+"\n"+body;PendingMms pending=new PendingMms(item,expected);pendingMms.add(pending);
        if(!allHistory&&historySub!=line)historySub=line;
        clearComposer();jumpToLatest();
        worker.execute(()->{
            long floor=Messages.latestMmsId(this);long started=System.currentTimeMillis();
            runOnUiThread(()->{if(!isDestroyed()){pending.floor=floor;pending.started=started;}});
            boolean submitted=false;try{Messages.sendMms(this,recipient,body,line,photo,obj);submitted=true;}catch(Exception ignored){}
            final boolean ok=submitted;
            runOnUiThread(()->{submitting=false;if(isDestroyed())return;pending.submitted=ok;pending.uncertain=!ok;reconcilePreviews();if(!ok)Ui.toast(this,t("Envoi MMS à vérifier : aucun renvoi automatique","Check MMS sending: no automatic retry"));render();load();
                if(ok)handler.postDelayed(()->{if(!isDestroyed()&&pendingMms.contains(pending)){pending.uncertain=true;render();load();}},30000);
            });
        });
    }
    private void scheduleMessage(){
        if(!readyToSend())return;
        if(image!=null||!subject.isEmpty()){Ui.toast(this,t("La programmation est disponible pour les SMS texte uniquement.","Scheduling currently supports text SMS only."));return;}
        final String recipient=address,body=draft;final int line=sub;
        Calendar initial=Calendar.getInstance();initial.add(Calendar.MINUTE,5);
        DatePickerDialog date=new DatePickerDialog(this,(v,y,month,day)->{
            new TimePickerDialog(this,(tv,h,min)->{
                Calendar at=Calendar.getInstance();at.clear();at.set(y,month,day,h,min,0);long when=at.getTimeInMillis();
                if(when<=System.currentTimeMillis()){Ui.toast(this,t("Choisissez une date et heure futures","Choose a future date and time"));return;}
                new AlertDialog.Builder(this).setTitle(t("Programmer le SMS","Schedule SMS")).setMessage(DateFormat.getDateTimeInstance().format(new Date(when))+"\n"+recipient+" · "+Messages.simLabel(this,line)+"\n\n"+t("Android peut différer l’envoi selon la batterie et les restrictions système.","Android may delay sending due to battery or system restrictions.")).setNegativeButton(android.R.string.cancel,null).setPositiveButton(t("Programmer","Schedule"),(d,w)->{
                    try{ScheduledStore.add(this,recipient,body,line,when);saveDraft();if("chat".equals(page)&&recipient.equals(address)&&line==sub&&body.equals(draft))clearComposer();Ui.toast(this,t("SMS programmé","SMS scheduled"));}
                    catch(Exception e){Ui.toast(this,t("Programmation impossible ; le brouillon est conservé","Cannot schedule; draft kept"));}
                }).show();
            },initial.get(Calendar.HOUR_OF_DAY),initial.get(Calendar.MINUTE),android.text.format.DateFormat.is24HourFormat(this)).show();
        },initial.get(Calendar.YEAR),initial.get(Calendar.MONTH),initial.get(Calendar.DAY_OF_MONTH));date.getDatePicker().setMinDate(System.currentTimeMillis());date.show();
    }
    private void showScheduled(){
        List<ScheduledStore.Entry> entries=ScheduledStore.entries(this);if(entries.isEmpty()){new AlertDialog.Builder(this).setTitle(t("Messages programmés","Scheduled messages")).setMessage(t("Aucun SMS programmé.","No scheduled SMS.")).setPositiveButton("OK",null).show();return;}
        String[] labels=new String[entries.size()];for(int i=0;i<entries.size();i++){ScheduledStore.Entry e=entries.get(i);labels[i]=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(e.when))+" · "+e.address+"\n"+ScheduledStore.label(e.state)+" · "+e.body;}
        new AlertDialog.Builder(this).setTitle(t("Messages programmés","Scheduled messages")).setItems(labels,(d,w)->{ScheduledStore.Entry e=entries.get(w);AlertDialog.Builder info=new AlertDialog.Builder(this).setTitle(e.address).setMessage(labels[w]).setNegativeButton(android.R.string.cancel,null);if("pending".equals(e.state))info.setPositiveButton(t("Annuler l’envoi","Cancel sending"),(x,y)->{if(!ScheduledStore.cancel(this,e.id))Ui.toast(this,t("Envoi déjà commencé ou annulation impossible","Sending already started or cancellation failed"));showScheduled();});else if(!"sending".equals(e.state))info.setPositiveButton(t("Retirer de la liste","Remove from list"),(x,y)->{ScheduledStore.removeFinished(this,e.id);showScheduled();});info.show();}).setNegativeButton(android.R.string.cancel,null).show();
    }
    private void settingRow(LinearLayout parent,int icon,String title,String desc,Runnable action){
        LinearLayout r=Ui.row(this);r.setPadding(dp(12),dp(12),dp(12),dp(12));Ui.surface(this,r,Ui.PANEL,Ui.rounding);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(8);parent.addView(r,lp);r.addView(Ui.navIcon(this,icon,Ui.BLUE),new LinearLayout.LayoutParams(dp(24),dp(24)));LinearLayout c=Ui.column(this);c.setPadding(dp(12),0,dp(8),0);r.addView(c,new LinearLayout.LayoutParams(0,-2,1));c.addView(Ui.text(this,title,16,Ui.foreground(Ui.PANEL),true));if(!desc.isEmpty())c.addView(Ui.text(this,desc,13,Ui.MUTED,false));TextView chevron=Ui.text(this,"›",24,Ui.MUTED,false);r.addView(chevron);r.setFocusable(true);r.setOnClickListener(v->action.run());
    }
    private void trashSettings(){String[] labels={t("Ouvrir la corbeille","Open trash"),t("Suppression automatique : ","Automatic deletion: ")+TrashStore.retentionLabel(this)};new AlertDialog.Builder(this).setTitle(t("Corbeille","Trash")).setItems(labels,(d,w)->{if(w==0)showTrash();else{String[] opts={t("Jamais","Never"),t("7 jours","7 days"),t("15 jours","15 days"),t("30 jours","30 days"),t("60 jours","60 days"),t("90 jours","90 days")};int[] days={0,7,15,30,60,90};new AlertDialog.Builder(this).setTitle(t("Suppression automatique","Automatic deletion")).setItems(opts,(dd,ww)->{if(days[ww]==0){TrashStore.setDays(this,0);return;}new AlertDialog.Builder(this).setMessage(t("Les messages placés dans la corbeille depuis plus longtemps que cette durée seront supprimés définitivement, y compris les anciens éléments déjà présents. Confirmer ?","Messages older than this retention period in trash will be permanently deleted, including existing trash items. Confirm?")).setNegativeButton(android.R.string.cancel,null).setPositiveButton(t("Activer","Enable"),(x,y)->TrashStore.setDays(this,days[ww])).show();}).show();}}).show();}
    private void settings(){
        if("settings".equals(page)){
            Ui.caption(this,content,t("PERSONNALISATION","PERSONALIZATION"));
            settingRow(content,4,t("Apparence","Appearance"),t("Thème, taille du texte, couleurs","Theme, text size, colors"),()->go("appearance"));
            settingRow(content,8,t("Notifications","Notifications"),t("Autorisations et alertes","Permissions and alerts"),()->go("notifications"));
            settingRow(content,3,t("Sécurité et confidentialité","Security and privacy"),t("Captures, aperçus et protection des messages","Screenshots, previews and message protection"),()->go("privacy"));
            Ui.caption(this,content,t("MESSAGERIE","MESSAGING"));
            settingRow(content,6,t("Messages programmés","Scheduled messages"),t("Consulter ou annuler un envoi futur","Review or cancel a future message"),this::showScheduled);settingRow(content,13,t("Corbeille","Trash"),t("Restaurer les messages et régler la conservation","Restore messages and configure retention"),this::trashSettings);settingRow(content,6,t("Sauvegarde et restauration","Backup and restore"),t("Récupération directe, export et import XML","Direct recovery, XML export and import"),()->go("migration"));
            settingRow(content,3,t("Informations de l’application","App info"),t("Autorisations et réglages système Android","Android permissions and system settings"),this::appInfo);
            settingRow(content,3,t("Fonctions avancées","Advanced features"),t("RCS et application SMS par défaut","RCS and default SMS app"),()->go("advanced"));
            Ui.caption(this,content,"JB ATOMIC INDUSTRIES");
            settingRow(content,6,t("Mises à jour","Updates"),updates.currentLabel(),()->go("updates"));
            Ui.gap(this,content,12);LinearLayout brand=Ui.column(this);brand.setGravity(Gravity.CENTER_HORIZONTAL);brand.setPadding(0,dp(10),0,dp(14));content.addView(brand,new LinearLayout.LayoutParams(-1,-2));TextView signature=Ui.text(this,"JB ATOMIC INDUSTRIES",12,Ui.MUTED,true);Ui.center(signature);brand.addView(signature);TextView website=Ui.text(this,t("Site officiel ↗","Official website ↗"),13,Ui.BLUE,false);Ui.center(website);website.setMinHeight(dp(48));brand.addView(website,new LinearLayout.LayoutParams(-1,dp(48)));website.setOnClickListener(v->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://jbatomic.com/")));}catch(ActivityNotFoundException ignored){}});return;
        }
        if("privacy".equals(page)){LinearLayout p=Ui.card(this,content);Ui.label(this,p,t("Protection de l’écran","Screen protection"),18);Switch secure=new Switch(this);secure.setText(t("Bloquer les captures et l’enregistrement d’écran","Block screenshots and screen recording"));secure.setTextColor(Ui.TEXT);secure.setChecked(getSharedPreferences("privacy",0).getBoolean("secure_screen",false));p.addView(secure);secure.setOnCheckedChangeListener((v,on)->{getSharedPreferences("privacy",0).edit().putBoolean("secure_screen",on).apply();applyPrivacy();});Ui.caption(this,p,t("Les aperçus dans les applications récentes sont masqués sur Android 13 et ultérieur.","Recent-app previews are hidden on Android 13 and later."));LinearLayout n=Ui.card(this,content);Switch hidden=new Switch(this);hidden.setText(t("Masquer le contenu des notifications","Hide notification content"));hidden.setTextColor(Ui.TEXT);hidden.setChecked(getSharedPreferences("privacy",0).getBoolean("hide_notification",false));n.addView(hidden);hidden.setOnCheckedChangeListener((v,on)->{getSharedPreferences("privacy",0).edit().putBoolean("hide_notification",on).apply();if(on){NotificationManager nm=getSystemService(NotificationManager.class);for(android.service.notification.StatusBarNotification note:nm.getActiveNotifications())if("messages".equals(note.getNotification().getChannelId()))nm.cancel(note.getTag(),note.getId());}});Ui.caption(this,n,t("Les nouveaux SMS et MMS restent accessibles dans l’application. Les sauvegardes XML ne sont pas chiffrées.","New SMS and MMS remain available in the app. XML backups are not encrypted."));return;}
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
            LauncherIcons.addSettings(this,content);
            LinearLayout p=Ui.card(this,content);Ui.label(this,p,t("Thème","Theme"),18);
            Ui.button(this,p,t("Bleu nuit ATOMIC","ATOMIC midnight blue"),()->{Ui.appearance(this).edit().putInt("bg",0xff0c1422).putInt("panel",0xff17263a).putInt("accent",0xff38bdf8).apply();show();});
            Ui.button(this,p,t("Noir AMOLED","AMOLED black"),()->{Ui.appearance(this).edit().putInt("bg",0xff000000).putInt("panel",0xff191919).putInt("accent",0xff38bdf8).apply();show();});
            Ui.button(this,p,t("Clair","Light"),()->{Ui.appearance(this).edit().putInt("bg",0xfff0f4f9).putInt("panel",0xffffffff).putInt("accent",0xff087db8).apply();show();});
            LinearLayout accent=Ui.card(this,content);Ui.label(this,accent,t("Couleur d’accent","Accent color"),18);String[] names={"ATOMIC","Rose","Violet","Vert","Orange"};int[] colors={0xff38bdf8,0xffe6a8c9,0xffb5a1f2,0xff75d7b2,0xffffba79};for(int j=0;j<colors.length;j++){final int c=colors[j];Ui.action(this,accent,names[j],c,Ui.foreground(c),()->{Ui.appearance(this).edit().putInt("accent",c).apply();show();});}LinearLayout corners=Ui.card(this,content);Ui.label(this,corners,t("Arrondi des éléments","Corner radius"),18);for(int r:new int[]{8,16,24,32})Ui.button(this,corners,r+" dp",()->{Ui.appearance(this).edit().putInt("round",r).apply();show();});LinearLayout size=Ui.card(this,content);Ui.label(this,size,t("Taille du texte","Text size"),18);for(float s:new float[]{.9f,1f,1.15f,1.3f})Ui.button(this,size,Math.round(s*100)+" %"+(Math.abs(Ui.scale-s)<.01?" ✓":""),()->{Ui.appearance(this).edit().putFloat("scale",s).apply();show();});return;
        }
        if("notifications".equals(page)){settingRow(content,8,t("Réglages Android","Android settings"),t("Son, vibration, affichage","Sound, vibration, display"),()->startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName())));settingRow(content,3,t("Autorisations","Permissions"),t("SMS, contacts et notifications","SMS, contacts and notifications"),this::permissions);settingRow(content,3,t("Relancer la configuration initiale","Restart initial setup"),t("Vérifier toutes les autorisations","Check all permissions"),this::beginSetup);return;}
        if("advanced".equals(page)){LinearLayout r=Ui.card(this,content);Ui.label(this,r,"Chat RCS",18);Switch toggle=new Switch(this);toggle.setText(t("Indisponible sur cette version","Unavailable in this version"));toggle.setTextColor(Ui.MUTED);toggle.setEnabled(false);r.addView(toggle);Ui.caption(this,r,t("Android ne fournit pas un accès libre au RCS de Google Messages.","Android does not provide unrestricted access to Google Messages RCS."));settingRow(content,3,t("Application SMS par défaut","Default SMS app"),Messages.role(this)?t("ATOMIC SMS actif","ATOMIC SMS active"):t("Non configuré","Not configured"),this::askRole);return;}
        LinearLayout u=Ui.card(this,content);Ui.label(this,u,updates.currentLabel(),18);Switch automatic=new Switch(this);automatic.setText(t("Vérification automatique","Automatic checks"));automatic.setTextColor(Ui.TEXT);automatic.setChecked(updates.automatic());automatic.setOnCheckedChangeListener((v,checked)->updates.setAutomatic(checked));u.addView(automatic);Ui.action(this,u,t("Rechercher une mise à jour","Check for updates"),Ui.BLUE,Ui.foreground(Ui.BLUE),()->updates.check(true));
    }
    @Override protected void onActivityResult(int request,int result,Intent i){super.onActivityResult(request,result,i);if(request==113){show();load();return;}if(request==110){permissionPending=false;nextSetup();return;}if(request==904){updates.returnFromPermission();return;}if(request==106){finishPhoto(i,result==RESULT_OK);return;}if(result!=RESULT_OK){if(request==100){migrationRequested=false;saveDraft();show();}return;}
        if(request==100){show();permissions();if(!permissionPending)load();return;}if(i==null||i.getData()==null)return;Uri u=i.getData();if(request==107){try(android.database.Cursor c=getContentResolver().query(u,new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER},null,null,null)){if(c!=null&&c.moveToFirst()){draft+=(draft.isEmpty()?"":"\n")+c.getString(0)+" : "+c.getString(1);show();}}catch(RuntimeException e){Ui.toast(this,t("Contact inaccessible","Contact inaccessible"));}return;}if(request==105){try(android.database.Cursor c=getContentResolver().query(u,new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER},null,null,null)){if(c!=null&&c.moveToFirst())open(c.getString(0),SubscriptionManager.getDefaultSmsSubscriptionId());}catch(RuntimeException e){Ui.toast(this,t("Contact inaccessible","Contact inaccessible"));}return;}if(request==104){if(!"content".equals(u.getScheme())){Ui.toast(this,t("Source de fichier non autorisée","Unsupported file source"));return;}String type;try{type=getContentResolver().getType(u);}catch(RuntimeException invalid){return;}if(type==null||!(type.startsWith("image/")||type.startsWith("audio/")||type.startsWith("video/"))){Ui.toast(this,t("Format MMS non pris en charge","Unsupported MMS format"));return;}try{getContentResolver().takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(RuntimeException ignored){}image=u;show();return;}
        if((request==102||request==103)&&"content".equals(u.getScheme()))worker.execute(()->{try{int n=request==102?Backup.exportSms(this,u):Backup.importSms(this,u);runOnUiThread(()->{Ui.toast(this,n+" SMS "+(request==102?t("exportés","exported"):t("importés","imported")));load();});}catch(Exception e){runOnUiThread(()->Ui.toast(this,t("Opération interrompue ; vérifier le fichier et les SMS déjà importés","Operation interrupted; check file and already imported SMS")));}});
    }
}
