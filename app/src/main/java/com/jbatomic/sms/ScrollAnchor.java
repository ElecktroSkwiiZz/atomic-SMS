package com.jbatomic.sms;
import java.util.List;
final class ScrollAnchor {
    final String key;final int index,offset;
    ScrollAnchor(String key,int index,int offset){this.key=key;this.index=index;this.offset=offset;}
    int resolve(List<String> keys){int position=keys.indexOf(key);return position>=0?position:Math.max(0,Math.min(index,keys.size()-1));}
}