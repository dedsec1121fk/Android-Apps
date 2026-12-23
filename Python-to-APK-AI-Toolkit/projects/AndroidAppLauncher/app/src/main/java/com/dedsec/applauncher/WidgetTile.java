package com.dedsec.applauncher;

import android.content.Context;
import android.view.*;
import android.widget.FrameLayout;
import android.widget.Toast;

/** Keep RemoteViews taps and scrolling until the user holds or drags a handle. */
final class WidgetTile extends FrameLayout {
    private final int id,cols,rows,slop;
    private final Runnable refresh;
    private float downX,downY;
    private int x,y,w,h,oldX,oldY,oldW,oldH;
    private boolean active,resizing;
    private final Runnable hold=()->{
        if(!isAttachedToWindow()||locked())return;
        cancelChild();begin(false);
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    };
    WidgetTile(Context c,int id,int cols,int rows,Runnable refresh){
        super(c);this.id=id;this.cols=cols;this.rows=rows;this.refresh=refresh;
        slop=ViewConfiguration.get(c).getScaledTouchSlop();
        setClickable(true);
    }
    private boolean locked(){return getContext().getSharedPreferences("launcher",0).getBoolean("lock_layout",false);}
    private void down(MotionEvent e){downX=e.getRawX();downY=e.getRawY();}
    private boolean moved(MotionEvent e){return Math.hypot(e.getRawX()-downX,e.getRawY()-downY)>slop;}
    private void begin(boolean resize){
        active=true;resizing=resize;
        removeCallbacks(hold);
        getParent().requestDisallowInterceptTouchEvent(true);
        bringToFront();setAlpha(.82f);
        View area=(View)getParent();
        float cw=area.getWidth()/(2f*cols),ch=area.getHeight()/(2f*rows);
        x=oldX=Math.round(getLeft()/cw);y=oldY=Math.round(getTop()/ch);
        w=oldW=Math.max(1,Math.round(getWidth()/cw));h=oldH=Math.max(1,Math.round(getHeight()/ch));
    }
    private void drag(MotionEvent e){
        View area=(View)getParent();
        float cw=area.getWidth()/(2f*cols),ch=area.getHeight()/(2f*rows);
        if(cw<=0||ch<=0)return;
        int dx=Math.round((e.getRawX()-downX)/cw),dy=Math.round((e.getRawY()-downY)/ch);
        if(resizing){
            int min=Math.round(44*getResources().getDisplayMetrics().density);
            w=Math.min(2*cols-x,Math.max((int)Math.ceil(min/cw),oldW+dx));
            h=Math.min(2*rows-y,Math.max((int)Math.ceil(min/ch),oldH+dy));
        }else{
            x=Math.max(0,Math.min(2*cols-w,oldX+dx));
            y=Math.max(0,Math.min(2*rows-h,oldY+dy));
        }
        LayoutParams p=(LayoutParams)getLayoutParams();
        p.leftMargin=Math.round(x*cw);p.topMargin=Math.round(y*ch);
        p.width=Math.round((x+w)*cw)-p.leftMargin;p.height=Math.round((y+h)*ch)-p.topMargin;
        setLayoutParams(p);
    }
    private void end(boolean save){
        if(!active)return;
        active=false;setAlpha(1);
        getParent().requestDisallowInterceptTouchEvent(false);
        if(save&&!locked())LauncherWidgetGrid.set(getContext(),id,LauncherWidgetGrid.get(getContext(),id,"page",0),x,y,w,h,cols,rows);
        post(refresh);
    }
    void handle(View v,boolean size){
        v.setOnTouchListener((view,e)->{
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    if(locked()){Toast.makeText(getContext(),R.string.layout_locked_tip,Toast.LENGTH_SHORT).show();return true;}
                    down(e);getParent().requestDisallowInterceptTouchEvent(true);break;
                case MotionEvent.ACTION_MOVE:
                    if(!locked()&&!active&&moved(e))begin(size);
                    if(active)drag(e);break;
                case MotionEvent.ACTION_UP:
                    getParent().requestDisallowInterceptTouchEvent(false);
                    if(active)end(true);else if(!locked())view.performClick();break;
                case MotionEvent.ACTION_CANCEL:end(false);break;
            }
            return true;
        });
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            down(e);removeCallbacks(hold);
            boolean onHandle=false;
            for(int i=1;i<getChildCount();i++){
                View v=getChildAt(i);
                if(e.getX()>=v.getLeft()&&e.getX()<v.getRight()&&e.getY()>=v.getTop()&&e.getY()<v.getBottom())onHandle=true;
            }
            if(!onHandle&&!locked())postDelayed(hold,ViewConfiguration.getLongPressTimeout());
        }
        if(action!=MotionEvent.ACTION_DOWN&&(action!=MotionEvent.ACTION_MOVE||moved(e)))removeCallbacks(hold);
        if(active&&!resizing&&interceptBody){
            if(action==MotionEvent.ACTION_MOVE)drag(e);
            if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){interceptBody=false;end(action==MotionEvent.ACTION_UP);}
            return true;
        }
        return super.dispatchTouchEvent(e);
    }
    private boolean interceptBody;
    private void cancelChild(){
        interceptBody=true;
        long now=android.os.SystemClock.uptimeMillis();
        MotionEvent cancel=MotionEvent.obtain(now,now,MotionEvent.ACTION_CANCEL,0,0,0);
        super.dispatchTouchEvent(cancel);cancel.recycle();
    }
    @Override protected void onDetachedFromWindow(){removeCallbacks(hold);super.onDetachedFromWindow();}
}
