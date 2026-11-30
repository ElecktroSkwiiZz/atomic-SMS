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
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable reload=()->load();
    private final ContentObserver observer=new ContentObserver(handler){@Override public void onChange(boolean self){handler.removeCallbacks(reload);handler.postDelayed(reload,300);}};
    private AppUpdates updates;
    private List<Messages.Item> data=Collections.emptyList();
    private LinearLayout frame,content,list;private EditText search,composer;private ScrollView chatScroll;
    private int filter=Messages.ALL,sub=Messages.UNKNOWN;private String address=null,page="home",draft="";
    private Uri image;private boolean observed=false;private int generation=0;
    private String t(String f,String e){return Ui.t(f,e);}
    @Override public void onCreate(Bundle b){super.onCreate(b);updates=new AppUpdates(this);handle(getIntent());show();}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);handle(i);show();}
    private void handle(Intent i){
        if("open.thread".equals(i.getAction())){address=i.getStringExtra("address");if(address==null||address.isEmpty()){page="home";return;}sub=i.getIntExtra("sub",-1);page="chat";}
        else if(Intent.ACTION_SENDTO.equals(i.getAction())&&i.getData()!=null){address=i.getData().getSchemeSpecificPart();draft=i.getStringExtra("sms_body");if(draft==null)draft="";sub=SubscriptionManager.getDefaultSmsSubscriptionId();page="chat";}
    }
    @Override protected void onResume(){super.onResume();if(updates!=null)updates.resume();load();try{getContentResolver().registerContentObserver(Messages.SMS,true,observer);getContentResolver().registerContentObserver(Messages.MMS,true,observer);observed=true;}catch(RuntimeException e){}}
    @Override protected void onPause(){super.onPause();if(observed){getContentResolver().unregisterContentObserver(observer);observed=false;}updates.pause();}
    @Override protected void onDestroy(){handler.removeCallbacks(reload);worker.shutdownNow();updates.close();super.onDestroy();}
    @Override public void onBackPressed(){if(!"home".equals(page)){page="home";address=null;draft="";image=null;show();}else super.onBackPressed();}
    private boolean permission(String p){return checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED;}
    private void load(){if(!permission(Manifest.permission.READ_SMS)){generation++;data=Collections.emptyList();render();return;}int g=++generation;worker.execute(()->{try{List<Messages.Item> result=Messages.load(this);runOnUiThread(()->{if(g!=generation||isDestroyed())return;data=result;render();});}catch(RuntimeException e){runOnUiThread(()->Ui.toast(this,t("Lecture des messages impossible","Cannot read messages")));}});}
    private void askRole(){RoleManager r=getSystemService(RoleManager.class);if(!r.isRoleAvailable(RoleManager.ROLE_SMS)){Ui.toast(this,t("Rôle SMS indisponible","SMS role unavailable"));return;}
        new AlertDialog.Builder(this).setTitle(t("Version expérimentale","Experimental version")).setMessage(t("Les SMS et MMS doivent être testés sur votre appareil. Désactivez le RCS dans votre application précédente avant de changer. Gardez cette dernière disponible.","SMS and MMS need device testing. Disable RCS in your previous app before switching. Keep that app available.")).setNegativeButton(android.R.string.cancel,null).setPositiveButton(t("Continuer","Continue"),(d,w)->startActivityForResult(r.createRequestRoleIntent(RoleManager.ROLE_SMS),100)).show();}
    private void permissions(){List<String> p=new ArrayList<>();for(String x:new String[]{Manifest.permission.READ_SMS,Manifest.permission.SEND_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.RECEIVE_MMS,Manifest.permission.READ_PHONE_STATE,Manifest.permission.READ_CONTACTS})if(!permission(x))p.add(x);if(Build.VERSION.SDK_INT>=33&&!permission(Manifest.permission.POST_NOTIFICATIONS))p.add(Manifest.permission.POST_NOTIFICATIONS);if(!p.isEmpty())requestPermissions(p.toArray(new String[0]),101);}
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);show();load();}
    private void show(){
        frame=Ui.frame(this);content=Ui.content(this,frame);list=null;composer=null;
        if("chat".equals(page)){chat();return;}
        if("settings".equals(page)){settings();return;}
        Ui.caption(this,content,"JB ATOMIC INDUSTRIES");Ui.title(this,content,"ATOMIC SMS");
        if(!Messages.role(this)){Ui.caption(this,content,t("Application SMS non définie par défaut","Not the default SMS app"));Ui.action(this,content,t("Configurer ATOMIC SMS","Set up ATOMIC SMS"),Ui.BLUE,Ui.foreground(Ui.BLUE),this::askRole);}
        else if(!permission(Manifest.permission.READ_SMS)||!permission(Manifest.permission.READ_PHONE_STATE)||(Build.VERSION.SDK_INT>=33&&!permission(Manifest.permission.POST_NOTIFICATIONS)))Ui.button(this,content,t("Autoriser les accès nécessaires","Allow required permissions"),this::permissions);
        search=new EditText(this);search.setSingleLine(true);search.setHint(t("Rechercher un message ou contact","Search messages or contacts"));search.setTextColor(Ui.TEXT);search.setHintTextColor(Ui.MUTED);content.addView(search);
        search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){render();}public void afterTextChanged(android.text.Editable e){}});
        Ui.button(this,content,filter==Messages.ALL?t("Toutes les cartes SIM ▾","All SIM cards ▾"):Messages.simLabel(this,filter)+" ▾",this::chooseFilter);
        list=Ui.column(this);content.addView(list);LinearLayout nav=Ui.row(this);frame.addView(nav);
        Ui.weight(Ui.action(this,nav,t("+ Message","+ Message"),Ui.BLUE,Ui.foreground(Ui.BLUE),this::newMessage));
        Ui.weight(Ui.button(this,nav,t("Paramètres","Settings"),()->{page="settings";show();}));render();
    }
    private void chooseFilter(){List<Integer> ids=new ArrayList<>();List<String> names=new ArrayList<>();ids.add(Messages.ALL);names.add(t("Toutes les cartes SIM","All SIM cards"));
        for(SubscriptionInfo s:Messages.sims(this)){ids.add(s.getSubscriptionId());names.add(Messages.simLabel(this,s.getSubscriptionId()));}
        Set<Integer> old=new TreeSet<>();for(Messages.Item m:data)if(!ids.contains(m.sub))old.add(m.sub);for(int id:old){ids.add(id);names.add(Messages.simLabel(this,id));}
        new AlertDialog.Builder(this).setTitle(t("Filtrer par SIM","Filter by SIM")).setItems(names.toArray(new String[0]),(d,w)->{filter=ids.get(w);show();}).show();}
    private void newMessage(){EditText input=new EditText(this);input.setInputType(android.text.InputType.TYPE_CLASS_PHONE);input.setHint(t("Numéro du destinataire","Recipient number"));
        new AlertDialog.Builder(this).setTitle(t("Nouveau message","New message")).setView(input).setNegativeButton(android.R.string.cancel,null).setPositiveButton(t("Continuer","Continue"),(d,w)->{String a=input.getText().toString().trim();if(!a.matches("[+0-9 ()-]+")){Ui.toast(this,t("Numéro invalide","Invalid number"));return;}address=a;sub=filter>=0?filter:SubscriptionManager.getDefaultSmsSubscriptionId();draft="";image=null;page="chat";show();}).show();}
    private void render(){
        if(list==null)return;list.removeAllViews();
        if("home".equals(page)){
            String q=search==null?"":search.getText().toString().toLowerCase(Locale.ROOT);Set<String> seen=new HashSet<>();
            for(Messages.Item m:data){if(filter!=Messages.ALL&&m.sub!=filter)continue;String name=Messages.name(this,m.address);if(!q.isEmpty()&&!(name+" "+m.address+" "+m.body).toLowerCase(Locale.ROOT).contains(q))continue;if(!seen.add(m.key()))continue;
                LinearLayout card=Ui.card(this,list);Ui.label(this,card,(m.read?"":"● ")+name+(Messages.muted(this,m.address)?"  🔕":""),17);Ui.caption(this,card,Messages.simLabel(this,m.sub)+" · "+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(m.date)));
                TextView preview=Ui.label(this,card,(m.mms?"MMS · ":"")+m.body,14);preview.setMaxLines(2);card.setOnClickListener(v->{address=m.address;sub=m.sub;draft="";image=null;page="chat";show();});
            }
            if(seen.isEmpty())Ui.caption(this,list,t("Aucune conversation","No conversations"));
        }else if("chat".equals(page)){
            List<Messages.Item> thread=new ArrayList<>();for(Messages.Item m:data)if(Messages.normalized(m.address).equals(Messages.normalized(address))&&m.sub==sub)thread.add(m);Collections.reverse(thread);
            for(Messages.Item m:thread){LinearLayout row=Ui.row(this);row.setGravity(m.outgoing()?Gravity.END:Gravity.START);list.addView(row,new LinearLayout.LayoutParams(-1,-2));LinearLayout bubble=Ui.column(this);bubble.setBackground(Ui.shape(this,m.outgoing()?0xff154565:Ui.PANEL,18));bubble.setPadding(Ui.dp(this,12),Ui.dp(this,9),Ui.dp(this,12),Ui.dp(this,9));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(Math.round(getResources().getDisplayMetrics().widthPixels*.76f),-2);lp.setMargins(0,Ui.dp(this,5),0,Ui.dp(this,5));row.addView(bubble,lp);Ui.label(this,bubble,m.body,16);Ui.caption(this,bubble,DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(m.date))+(m.type==5?" · "+t("Échec","Failed"):m.type==4?" · "+t("Envoi…","Sending…"):""));
                for(Uri part:m.parts)Ui.button(this,bubble,t("Ouvrir la pièce jointe","Open attachment"),()->{try{startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(part,getContentResolver().getType(part)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));}catch(RuntimeException e){Ui.toast(this,t("Aucun lecteur disponible","No viewer available"));}});
                if(!m.read&&Messages.role(this)){ContentValues v=new ContentValues();v.put("read",1);v.put("seen",1);try{getContentResolver().update(m.uri(),v,null,null);m.read=true;}catch(RuntimeException e){}}
            }
        }
    }
    private void chat(){
        Ui.button(this,content,"‹ "+t("Conversations","Conversations"),this::onBackPressed);
        Ui.title(this,content,Messages.name(this,address));Ui.caption(this,content,address==null?"":address);
        Ui.button(this,content,Messages.muted(this,address)?t("🔕 Réactiver les notifications","🔕 Unmute"):t("Mettre en sourdine","Mute"),()->{saveDraft();Messages.mute(this,address,!Messages.muted(this,address));show();});
        list=Ui.column(this);content.addView(list);LinearLayout controls=Ui.column(this);frame.addView(controls);
        Ui.button(this,controls,Messages.simLabel(this,sub)+" ▾",()->{saveDraft();chooseSendSim();});
        composer=new EditText(this);composer.setTextColor(Ui.TEXT);composer.setHintTextColor(Ui.MUTED);composer.setHint(t("Écrire un SMS","Write a message"));composer.setMaxLines(5);composer.setText(draft);controls.addView(composer);
        LinearLayout row=Ui.row(this);controls.addView(row);Ui.weight(Ui.button(this,row,image==null?t("+ Photo MMS","+ MMS photo"):t("Photo sélectionnée","Photo selected"),()->{saveDraft();Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,104);}));
        if(image!=null)Ui.weight(Ui.button(this,row,t("Retirer","Remove"),()->{saveDraft();image=null;show();}));
        Ui.weight(Ui.action(this,row,t("Envoyer","Send"),Ui.BLUE,Ui.foreground(Ui.BLUE),this::send));render();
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
    private void settings(){
        Ui.button(this,content,"‹ "+t("Conversations","Conversations"),this::onBackPressed);Ui.title(this,content,t("Paramètres","Settings"));
        LinearLayout b=Ui.card(this,content);Ui.label(this,b,t("Sauvegarde et migration","Backup and migration"),18);
        Ui.caption(this,b,t("Historique SMS/MMS Android partagé automatiquement après autorisation. Export et import XML des SMS uniquement, sans écrasement. Les fichiers XML ne sont pas chiffrés.","Android SMS/MMS history is shared after permission. SMS-only XML export/import without overwriting. XML files are unencrypted."));
        Ui.button(this,b,t("Exporter les SMS","Export SMS"),()->{Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/xml").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"atomic-sms-backup.xml");startActivityForResult(i,102);});
        Ui.button(this,b,t("Importer des SMS (XML)","Import SMS (XML)"),()->{if(!Messages.role(this)){askRole();return;}new AlertDialog.Builder(this).setMessage(t("Import des SMS dans la base Android, sans suppression. Les SIM importées seront inconnues. Les MMS des fichiers XML ne sont pas restaurés.","Import SMS into Android without deletion. Imported SIMs are unknown. MMS in XML files are not restored.")).setNegativeButton(android.R.string.cancel,null).setPositiveButton(t("Choisir le fichier","Choose file"),(d,w)->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),103)).show();});
        LinearLayout r=Ui.card(this,content);Ui.label(this,r,"Chat RCS",18);Switch toggle=new Switch(this);toggle.setText(t("Indisponible sur cette version","Unavailable in this version"));toggle.setTextColor(Ui.MUTED);toggle.setEnabled(false);r.addView(toggle);Ui.caption(this,r,t("Android ne fournit pas un accès libre au RCS de Google Messages.","Android does not provide unrestricted access to Google Messages RCS."));
        LinearLayout n=Ui.card(this,content);Ui.label(this,n,t("Notifications","Notifications"),18);Ui.button(this,n,t("Réglages Android","Android settings"),()->startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName())));Ui.button(this,n,t("Autorisations","Permissions"),this::permissions);
        LinearLayout u=Ui.card(this,content);Ui.label(this,u,t("Mises à jour","Updates"),18);Ui.caption(this,u,updates.currentLabel());Switch automatic=new Switch(this);automatic.setText(t("Vérification automatique","Automatic checks"));automatic.setTextColor(Ui.TEXT);automatic.setChecked(updates.automatic());automatic.setOnCheckedChangeListener((v,checked)->updates.setAutomatic(checked));u.addView(automatic);Ui.button(this,u,t("Rechercher une mise à jour","Check for updates"),()->updates.check(true));Ui.button(this,u,"jbatomic.com",()->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://jbatomic.com/"))));
    }
    @Override protected void onActivityResult(int request,int result,Intent i){super.onActivityResult(request,result,i);if(request==904){updates.returnFromPermission();return;}if(result!=RESULT_OK)return;
        if(request==100){permissions();show();load();return;}if(i==null||i.getData()==null)return;Uri u=i.getData();if(request==104){image=u;show();return;}
        if(request==102||request==103)worker.execute(()->{try{int n=request==102?Backup.exportSms(this,u):Backup.importSms(this,u);runOnUiThread(()->{Ui.toast(this,n+" SMS "+(request==102?t("exportés","exported"):t("importés","imported")));load();});}catch(Exception e){runOnUiThread(()->Ui.toast(this,t("Opération interrompue ; vérifier le fichier et les SMS déjà importés","Operation interrupted; check file and already imported SMS")));}});
    }
}
