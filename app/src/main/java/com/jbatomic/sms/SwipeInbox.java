package com.jbatomic.sms;
import android.content.Context;
import android.view.*;
import android.widget.ListView;
import java.util.function.BooleanSupplier;
final class SwipeInbox extends ListView {
    interface Action{void apply(int position,boolean right);}
    final Action action;final int slop;final BooleanSupplier selecting,allowSwipe;final Runnable settled;
    float x,y;int pos;long id;boolean tracking,swiping,selectionDown,tap,held;
    private final Runnable release=this::releaseTouch;
    private void releaseTouch(){held=false;settled.run();}
    SwipeInbox(Context c,BooleanSupplier selecting,BooleanSupplier allowSwipe,Runnable settled,Action a){super(c);this.selecting=selecting;this.allowSwipe=allowSwipe;this.settled=settled;action=a;slop=ViewConfiguration.get(c).getScaledTouchSlop();}
    boolean touchPending(){return held;}
    private void finishTouch(){removeCallbacks(release);postDelayed(release,ViewConfiguration.getPressedStateDuration()+100L);}
    private void cancelNative(MotionEvent e){MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);super.dispatchTouchEvent(cancel);cancel.recycle();}
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        int type=e.getActionMasked();
        if(type==MotionEvent.ACTION_DOWN){
            removeCallbacks(release);held=true;x=e.getX();y=e.getY();pos=pointToPosition((int)x,(int)y);id=pos==INVALID_POSITION?-1:getItemIdAtPosition(pos);
            selectionDown=selecting.getAsBoolean();tap=selectionDown&&pos!=INVALID_POSITION;tracking=allowSwipe.getAsBoolean()&&pos!=INVALID_POSITION;swiping=false;
        }
        if(type==MotionEvent.ACTION_POINTER_DOWN){tracking=false;tap=false;if(swiping)return true;}
        if(type==MotionEvent.ACTION_MOVE){
            float dx=Math.abs(e.getX()-x),dy=Math.abs(e.getY()-y);
            if(tap&&!SelectionTap.withinSlop(dx,dy,slop))tap=false;
            if(tracking&&!swiping&&allowSwipe.getAsBoolean()){if(dy>slop&&dy>=dx)tracking=false;else if(dx>slop*2&&dx>dy*1.8f){swiping=true;cancelNative(e);if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);}}
        }
        if(swiping){
            if(type==MotionEvent.ACTION_UP){boolean valid=tracking&&allowSwipe.getAsBoolean()&&Math.abs(e.getX()-x)>Math.max(slop*4,getWidth()*.22f)&&Math.abs(e.getX()-x)>Math.abs(e.getY()-y)*1.5f;swiping=false;tracking=false;if(valid&&pos>=0&&pos<getCount()&&id==getItemIdAtPosition(pos))action.apply(pos,e.getX()>x);}
            else if(type==MotionEvent.ACTION_CANCEL){swiping=false;tracking=false;}
            if(type==MotionEvent.ACTION_UP||type==MotionEvent.ACTION_CANCEL){if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);finishTouch();}return true;
        }
        if(type==MotionEvent.ACTION_UP&&selectionDown&&selecting.getAsBoolean()){
            int end=pointToPosition((int)e.getX(),(int)e.getY());long endId=end==INVALID_POSITION?-1:getItemIdAtPosition(end);
            boolean click=tap&&SelectionTap.withinSlop(e.getX()-x,e.getY()-y,slop)&&SelectionTap.sameRow(pos,end,id,endId);
            tap=false;tracking=false;
            if(click){View child=getChildAt(end-getFirstVisiblePosition());cancelNative(e);if(child!=null&&end<getCount()&&getItemIdAtPosition(end)==endId)performItemClick(child,end,endId);finishTouch();return true;}
        }
        boolean consumed=super.dispatchTouchEvent(e);
        if(type==MotionEvent.ACTION_UP||type==MotionEvent.ACTION_CANCEL){tracking=false;tap=false;finishTouch();}
        return consumed;
    }
    @Override protected void onDetachedFromWindow(){removeCallbacks(release);held=false;super.onDetachedFromWindow();}
}