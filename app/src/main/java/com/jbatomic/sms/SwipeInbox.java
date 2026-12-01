package com.jbatomic.sms;
import android.content.Context;
import android.view.*;
import android.widget.ListView;
final class SwipeInbox extends ListView {
    interface Action{void apply(int position,boolean right);}
    final Action action;final int slop;float x,y;int pos;long id;boolean tracking,swiping;
    SwipeInbox(Context c,Action a){super(c);action=a;slop=ViewConfiguration.get(c).getScaledTouchSlop();}
    @Override public boolean dispatchTouchEvent(MotionEvent e){int type=e.getActionMasked();if(type==MotionEvent.ACTION_DOWN){x=e.getX();y=e.getY();pos=pointToPosition((int)x,(int)y);tracking=pos!=INVALID_POSITION;id=tracking?getItemIdAtPosition(pos):-1;swiping=false;}
        if(type==MotionEvent.ACTION_POINTER_DOWN){tracking=false;if(swiping)return true;}
        if(type==MotionEvent.ACTION_MOVE&&tracking&&!swiping){float dx=Math.abs(e.getX()-x),dy=Math.abs(e.getY()-y);if(dy>slop&&dy>=dx)tracking=false;else if(dx>slop*2&&dx>dy*1.8f){swiping=true;MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);super.dispatchTouchEvent(cancel);cancel.recycle();getParent().requestDisallowInterceptTouchEvent(true);}}
        if(swiping){if(type==MotionEvent.ACTION_UP){boolean valid=tracking&&Math.abs(e.getX()-x)>Math.max(slop*4,getWidth()*.22f)&&Math.abs(e.getX()-x)>Math.abs(e.getY()-y)*1.5f;swiping=false;tracking=false;if(valid&&pos>=0&&pos<getCount()&&id==getItemIdAtPosition(pos))action.apply(pos,e.getX()>x);}else if(type==MotionEvent.ACTION_CANCEL){swiping=false;tracking=false;}return true;}return super.dispatchTouchEvent(e);}
}