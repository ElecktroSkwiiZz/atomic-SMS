package com.jbatomic.sms;
import android.app.Activity;
import android.view.*;
import android.widget.*;
import android.text.*;
import java.util.*;
import java.io.*;
final class EmojiPanel {
    interface Insert {void add(String emoji);}
    static final String[] GROUPS={"Smileys & Emotion","People & Body","Animals & Nature","Food & Drink","Travel & Places","Activities","Objects","Symbols","Flags"};
    static final String[] FR={"Tous","Récents","Visages","Personnes","Nature","Aliments","Voyages","Activités","Objets","Symboles","Drapeaux"};
    static final String[] EN={"All","Recent","Faces","People","Nature","Food","Travel","Activities","Objects","Symbols","Flags"};
    static class Entry{final String group,emoji,name;Entry(String g,String e,String n){group=g;emoji=e;name=n;}}
    private static volatile List<Entry> all;
    private static List<Entry> load(Activity a)throws IOException{List<Entry> result=all;if(result!=null)return result;ArrayList<Entry> data=new ArrayList<>();try(BufferedReader r=new BufferedReader(new InputStreamReader(a.getAssets().open("emoji17.tsv"),java.nio.charset.StandardCharsets.UTF_8))){String l;while((l=r.readLine())!=null){if(l.startsWith("#"))continue;String[] p=l.split("\t",3);if(p.length==3)data.add(new Entry(p[0],p[1],p[2]));}}all=Collections.unmodifiableList(data);return all;}
    static void add(Activity a,LinearLayout root,Insert insert,Runnable keyboard){
        LinearLayout searchRow=Ui.row(a);root.addView(searchRow);
        EditText search=new EditText(a);search.setSingleLine(true);search.setTextSize(13);search.setTextColor(Ui.foreground(Ui.PANEL));search.setHintTextColor(Ui.MUTED);search.setHint(Ui.t("Recherche (nom anglais)","Search (English name)"));searchRow.addView(search,new LinearLayout.LayoutParams(0,Ui.dp(a,40),1));
        TextView kb=Ui.text(a,"⌨",22,Ui.BLUE,true);Ui.center(kb);searchRow.addView(kb,new LinearLayout.LayoutParams(Ui.dp(a,40),Ui.dp(a,40)));kb.setContentDescription(Ui.t("Clavier complet","Full keyboard"));kb.setOnClickListener(v->keyboard.run());
        HorizontalScrollView hs=new HorizontalScrollView(a);hs.setHorizontalScrollBarEnabled(false);LinearLayout tabs=Ui.row(a);hs.addView(tabs);root.addView(hs);
        GridView grid=new GridView(a);grid.setNumColumns(a.getResources().getConfiguration().screenWidthDp>=360?7:5);grid.setVerticalSpacing(Ui.dp(a,1));grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);root.addView(grid,new LinearLayout.LayoutParams(-1,Ui.dp(a,136)));grid.setNestedScrollingEnabled(true);
        ArrayList<Entry> visible=new ArrayList<>();BaseAdapter adapter=new BaseAdapter(){public int getCount(){return visible.size();}public Object getItem(int p){return visible.get(p);}public long getItemId(int p){return p;}public View getView(int p,View old,android.view.ViewGroup parent){TextView v=old instanceof TextView?(TextView)old:Ui.text(a,"",26,Ui.foreground(Ui.PANEL),false);v.setLayoutParams(new AbsListView.LayoutParams(-1,Ui.dp(a,44)));Ui.center(v);Entry e=visible.get(p);v.setText(e.emoji);v.setContentDescription(e.name);return v;}};grid.setAdapter(adapter);grid.setOnItemClickListener((p,v,pos,id)->insert.add(visible.get(pos).emoji));
        grid.setOnTouchListener((v,event)->{v.getParent().requestDisallowInterceptTouchEvent(event.getAction()!=MotionEvent.ACTION_UP&&event.getAction()!=MotionEvent.ACTION_CANCEL);return false;});
        final int[] selected={0};List<TextView> chips=new ArrayList<>();
        Runnable refresh=()->{visible.clear();String q=search.getText().toString().trim().toLowerCase(Locale.ROOT);List<Entry> source=all;if(source==null)return;if(q.isEmpty()&&selected[0]==1){String recent=a.getSharedPreferences("emoji_recent",0).getString("items","");for(String value:recent.split(" "))if(!value.isEmpty())visible.add(new Entry("",value,value));}else for(Entry item:source)if(q.isEmpty()?(selected[0]==0||item.group.equals(GROUPS[selected[0]-2])):(item.name.toLowerCase(Locale.ROOT).contains(q)||item.emoji.contains(q)))visible.add(item);adapter.notifyDataSetChanged();grid.setSelection(0);for(int i=0;i<chips.size();i++){int color=i==selected[0]?Ui.BLUE:Ui.BG;Ui.surface(a,chips.get(i),color,14);chips.get(i).setTextColor(Ui.foreground(color));}};
        for(int i=0;i<FR.length;i++){final int ix=i;TextView v=Ui.text(a,Ui.fr()?FR[i]:EN[i],12,Ui.TEXT,true);v.setPadding(Ui.dp(a,10),Ui.dp(a,7),Ui.dp(a,10),Ui.dp(a,7));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.rightMargin=Ui.dp(a,4);tabs.addView(v,lp);chips.add(v);v.setOnClickListener(w->{selected[0]=ix;search.setText("");refresh.run();});}
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){refresh.run();}public void afterTextChanged(Editable e){}});
        if(all!=null)refresh.run();else new Thread(()->{try{load(a);a.runOnUiThread(()->{if(!a.isDestroyed()&&root.isAttachedToWindow())refresh.run();});}catch(IOException e){a.runOnUiThread(()->Ui.toast(a,Ui.t("Catalogue indisponible","Emoji catalog unavailable")));}},"emoji-catalog").start();
    }
}
