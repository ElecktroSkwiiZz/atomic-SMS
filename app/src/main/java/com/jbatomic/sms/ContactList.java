package com.jbatomic.sms;
import android.Manifest;
import android.content.*;
import android.database.Cursor;
import android.provider.ContactsContract;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.telephony.SubscriptionInfo;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.text.Collator;

final class ContactList {
    final MainActivity a;final LinearLayout root;final ListView list;final TextView count,account,sim,favorite;final Adapter adapter;
    final ArrayList<Entry> entries=new ArrayList<>();final Map<String,String> accounts=new LinkedHashMap<>();
    String selected="";int line=Messages.ALL;boolean favorites=false,busy=false,recents=false;String error="";final boolean recipient;TextView recent;private List<Messages.Item> indexedHistory;private final Map<String,Long> recentDates=new HashMap<>();
    final SharedPreferences filters;
    private void saveFilters(){filters.edit().putString("account",selected).putInt("subscription",line).putBoolean("favorites",favorites).putBoolean("recents",recents).apply();}
    static final class Entry{String name,number,source,label;boolean starred;final String identity,searchKey;Entry(String n,String p,String s,String l,boolean f){name=n;number=p;source=s;label=l;starred=f;identity=Messages.normalized(p);searchKey=(n+" "+p).toLowerCase(Locale.ROOT);}}
    ContactList(MainActivity a,LinearLayout root){this(a,root,false);}
    ContactList(MainActivity a,LinearLayout root,boolean recipient){
        this.a=a;this.root=root;this.recipient=recipient;filters=a.getSharedPreferences(recipient?"recipient_filters":"contact_filters",Context.MODE_PRIVATE);selected=filters.getString("account","");line=filters.getInt("subscription",Messages.ALL);favorites=filters.getBoolean("favorites",false);recents=recipient&&filters.getBoolean("recents",false);a.searchBar(root,a.t("Rechercher un contact","Search contacts"),false,this::update);
        HorizontalScrollView scroll=new HorizontalScrollView(a);scroll.setHorizontalScrollBarEnabled(false);LinearLayout chips=Ui.row(a);scroll.addView(chips);LinearLayout.LayoutParams chipsLp=new LinearLayout.LayoutParams(-1,-2);chipsLp.bottomMargin=a.dp(6);root.addView(scroll,chipsLp);
        favorite=a.chip(chips,a.t("★ Favoris","★ Favorites"),false,()->{favorites=!favorites;saveFilters();update();});
        if(recipient)recent=a.chip(chips,a.t("Récents","Recent"),false,()->{recents=!recents;saveFilters();update();});
        account=a.chip(chips,a.t("Tous les comptes","All accounts")+" ▾",false,this::accountMenu);
        sim=a.chip(chips,a.t("Toutes les lignes","All lines")+" ▾",false,this::simMenu);
        count=Ui.text(a,"",12,Ui.MUTED,false);count.setPadding(a.dp(5),a.dp(8),a.dp(5),a.dp(8));root.addView(count);
        list=new ListView(a);list.setDivider(null);list.setItemsCanFocus(false);list.setSelector(new android.graphics.drawable.ColorDrawable(0x2038bdf8));list.setFastScrollEnabled(false);list.setCacheColorHint(android.graphics.Color.TRANSPARENT);adapter=new Adapter();list.setAdapter(adapter);root.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        list.setOnItemClickListener((p,v,pos,id)->{if(pos<0||pos>=adapter.rows.size())return;if(line!=Messages.ALL){boolean available=false;for(SubscriptionInfo s:Messages.sims(a))if(s.getSubscriptionId()==line){available=true;break;}if(!available){Ui.toast(a,a.t("Ligne sélectionnée indisponible : choisissez une SIM.","Selected line unavailable: choose a SIM."));simMenu();return;}}a.contactOpen(adapter.rows.get(pos).number,line);});
        if(!a.permission(Manifest.permission.READ_CONTACTS))Ui.button(a,root,a.t("Autoriser les contacts","Allow contacts"),a::permissions);
        Ui.button(a,root,a.t("Saisir un numéro","Enter number"),()->a.manualNumber(line,a.search==null?"":a.search.getText().toString()));
    }
    void refresh(){
        if(!a.permission(Manifest.permission.READ_CONTACTS)){error=a.t("Accès aux contacts non autorisé","Contacts permission not granted");update();return;}
        busy=true;update();new Thread(()->{
            ArrayList<Entry> found=new ArrayList<>();Map<Long,String[]> raw=new HashMap<>();Map<String,String> sources=new LinkedHashMap<>();String failure="";
            try{
                try(Cursor c=a.getContentResolver().query(ContactsContract.RawContacts.CONTENT_URI,new String[]{"_id","account_name","account_type"},null,null,null)){while(c!=null&&c.moveToNext())raw.put(c.getLong(0),new String[]{c.getString(1),c.getString(2)});}
                try(Cursor c=a.getContentResolver().query(Phone.CONTENT_URI,new String[]{Phone.DISPLAY_NAME,Phone.NUMBER,Phone.RAW_CONTACT_ID,Phone.STARRED},null,null,null)){
                    while(c!=null&&c.moveToNext()){
                        String n=c.getString(0),p=c.getString(1);if(p==null||p.trim().isEmpty())continue;
                        String[] src=raw.get(c.getLong(2));String accountName=src==null||src[0]==null?"":src[0];String type=src==null||src[1]==null?"":src[1];String key=type+"|"+accountName;String label=type.equals("com.google")?"Google":type.toLowerCase(Locale.ROOT).contains("sim")?"SIM":type.isEmpty()?a.t("Local / autre","Local / other"):type;if(!accountName.isEmpty())label+=" · "+accountName;sources.put(key,label);found.add(new Entry(n==null?p:n,p,key,label,c.getInt(3)!=0));
                    }
                }
            }catch(RuntimeException e){failure=a.t("Contacts indisponibles","Contacts unavailable");}
            final String result=failure;a.runOnUiThread(()->{if(a.isDestroyed()||!root.isAttachedToWindow())return;entries.clear();entries.addAll(found);accounts.clear();accounts.putAll(sources);error=result;busy=false;update();});
        },"atomic-contacts").start();
    }
    void accountMenu(){List<String> keys=new ArrayList<>();List<String> labels=new ArrayList<>();keys.add("");labels.add(a.t("Tous les comptes","All accounts"));for(Map.Entry<String,String> e:accounts.entrySet()){keys.add(e.getKey());labels.add(e.getValue());}Ui.dialog(a).setTitle(a.t("Compte source","Source account")).setSingleChoiceItems(labels.toArray(new String[0]),keys.indexOf(selected),(d,w)->{selected=keys.get(w);saveFilters();d.dismiss();update();}).setNegativeButton(android.R.string.cancel,null).show();}
    void simMenu(){List<Integer> ids=new ArrayList<>();List<String> labels=new ArrayList<>();ids.add(Messages.ALL);labels.add(a.t("Toutes les lignes","All lines"));for(SubscriptionInfo s:Messages.sims(a)){ids.add(s.getSubscriptionId());labels.add(Messages.simLabel(a,s.getSubscriptionId()));}Ui.dialog(a).setTitle(a.t("Contacts avec messages sur la ligne","Contacts with messages on line")).setSingleChoiceItems(labels.toArray(new String[0]),ids.indexOf(line),(d,w)->{line=ids.get(w);saveFilters();d.dismiss();update();}).setNegativeButton(android.R.string.cancel,null).show();}
    void historyChanged(){if(line!=Messages.ALL||recipient&&indexedHistory!=a.history())update();}
    void update(){
        account.setText((selected.isEmpty()?a.t("Tous les comptes","All accounts"):accounts.getOrDefault(selected,busy?a.t("Compte sélectionné…","Selected account…"):a.t("Compte indisponible","Account unavailable")))+" ▾");sim.setText((line==Messages.ALL?a.t("Toutes les lignes","All lines"):Messages.simLabel(a,line))+" ▾");
        int bg=favorites?Ui.BLUE:Ui.PANEL;Ui.surface(a,favorite,bg,22);favorite.setTextColor(Ui.foreground(bg));
        if(recent!=null){int color=recents?Ui.BLUE:Ui.PANEL;Ui.surface(a,recent,color,22);recent.setTextColor(Ui.foreground(color));}
        if(recipient&&indexedHistory!=a.history()){indexedHistory=a.history();recentDates.clear();for(Messages.Item m:indexedHistory)recentDates.merge(m.identity(),m.date,Math::max);}
        Set<String> numbers=new HashSet<>();if(line!=Messages.ALL)for(Messages.Item m:a.history())if(m.sub==line)numbers.add(m.identity());
        String q=a.search==null?"":a.search.getText().toString().trim().toLowerCase(Locale.ROOT);Map<String,Entry> unique=new LinkedHashMap<>();
        for(Entry e:entries){if(!selected.isEmpty()&&!selected.equals(e.source))continue;if(line!=Messages.ALL&&!numbers.contains(e.identity))continue;if(favorites&&!e.starred)continue;if(recents&&!recentDates.containsKey(e.identity))continue;if(!RecipientRules.matches(e.searchKey,e.number,q))continue;String k=e.identity;Entry old=unique.get(k);if(old==null||e.starred&&!old.starred)unique.put(k,e);}
        adapter.rows.clear();adapter.rows.addAll(unique.values());Collator col=Collator.getInstance();adapter.rows.sort((x,y)->{if(x.starred!=y.starred)return x.starred?-1:1;if(recipient){int order=Long.compare(recentDates.getOrDefault(y.identity,0L),recentDates.getOrDefault(x.identity,0L));if(order!=0)return order;}return col.compare(x.name,y.name);});adapter.notifyDataSetChanged();count.setText(busy?a.t("Chargement…","Loading…"):!error.isEmpty()?error:!selected.isEmpty()&&!accounts.containsKey(selected)?a.t("Compte sélectionné indisponible · choisissez un compte","Selected account unavailable · choose an account"):adapter.rows.size()+" "+a.t("contacts","contacts")+(line==Messages.ALL?"":" · "+a.t("selon l’historique SMS/MMS","from SMS/MMS history")));
    }
    class Adapter extends BaseAdapter{final ArrayList<Entry> rows=new ArrayList<>();public int getCount(){return rows.size();}public Object getItem(int i){return rows.get(i);}public long getItemId(int i){return i;}
        class Holder {final LinearLayout row;final TextView avatar,name,number,source;Holder(){row=Ui.row(a);row.setMinimumHeight(a.dp(68));row.setPadding(a.dp(8),a.dp(8),a.dp(8),a.dp(8));avatar=Ui.text(a,"",18,Ui.BLUE,true);Ui.center(avatar);avatar.setBackground(Ui.shape(a,Ui.PANEL,30));row.addView(avatar,new LinearLayout.LayoutParams(a.dp(44),a.dp(44)));LinearLayout col=Ui.column(a);col.setPadding(a.dp(12),0,0,0);row.addView(col,new LinearLayout.LayoutParams(0,-2,1));name=Ui.text(a,"",16,Ui.TEXT,true);number=Ui.text(a,"",14,Ui.MUTED,false);source=Ui.text(a,"",11,Ui.MUTED,false);source.setSingleLine(true);source.setEllipsize(android.text.TextUtils.TruncateAt.END);col.addView(name);col.addView(number);col.addView(source);row.addView(Ui.navIcon(a,5,Ui.BLUE),new LinearLayout.LayoutParams(a.dp(22),a.dp(22)));Ui.passiveRow(row);row.setTag(this);}}
        public View getView(int i,View old,ViewGroup p){Entry e=rows.get(i);Holder h=old==null?new Holder():(Holder)old.getTag();ContactPhotos.bind(a,h.avatar,e.number,e.name,Ui.PANEL,Ui.BLUE);h.name.setText((e.starred?"★ ":"")+e.name);h.number.setText(e.number);h.source.setText(e.label);return h.row;}
    }
}
