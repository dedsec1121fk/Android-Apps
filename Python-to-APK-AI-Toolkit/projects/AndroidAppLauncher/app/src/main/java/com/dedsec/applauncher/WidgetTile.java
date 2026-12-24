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
    private boolean active,resizing,editing,changed;
    private static final int LEFT=1,RIGHT=2,TOP=4,BOTTOM=8;
    private int edge,minWidth,minHeight,maxWidth,maxHeight;
    private final Runnable dismiss=this::finishEditing;
    private void finishEditing(){
        if(active)return;
        editing=false;
        for(int i=1;i<getChildCount();i++)getChildAt(i).setVisibility(GONE);
        setForeground(null);
        if(changed){changed=false;refresh.run();}
    }
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    void configure(android.appwidget.AppWidgetProviderInfo info,Runnable menu){
        if(locked())return;
        minWidth=info.minResizeWidth;minHeight=info.minResizeHeight;
        if(android.os.Build.VERSION.SDK_INT>=31){
            maxWidth=info.maxResizeWidth;maxHeight=info.maxResizeHeight;
        }
        boolean horizontal=(info.resizeMode&1)!=0,vertical=(info.resizeMode&2)!=0;
        if(horizontal){
            knob(LEFT,Gravity.LEFT|Gravity.CENTER_VERTICAL,menu);
            knob(RIGHT,Gravity.RIGHT|Gravity.CENTER_VERTICAL,menu);
        }
        if(vertical){
            knob(TOP,Gravity.TOP|Gravity.CENTER_HORIZONTAL,menu);
            knob(BOTTOM,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL,menu);
        }
        android.widget.TextView more=new android.widget.TextView(getContext());
        more.setText("⋮");more.setTextSize(23);more.setGravity(Gravity.CENTER);
        more.setTextColor(0xffffffff);more.setBackgroundColor(0xdd47375d);
        more.setContentDescription(getContext().getString(R.string.widget_move));
        more.setVisibility(GONE);more.setOnClickListener(v->menu.run());
        addView(more,new LayoutParams(dp(32),dp(32),Gravity.RIGHT|Gravity.TOP));
    }
    private void knob(int side,int gravity,Runnable menu){
        View grip=new View(getContext());
        android.graphics.drawable.GradientDrawable dot=new android.graphics.drawable.GradientDrawable();
        dot.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        dot.setColor(0xffdbbdff);dot.setStroke(dp(2),0xff443458);
        grip.setBackground(new android.graphics.drawable.InsetDrawable(dot,dp(13)));
        grip.setVisibility(GONE);
        grip.setContentDescription(getContext().getString(R.string.resize_widget));
        grip.setOnClickListener(v->menu.run());
        bind(grip,side);
        addView(grip,new LayoutParams(dp(42),dp(42),gravity));
    }
    private void select(){
        removeCallbacks(dismiss);
        if(editing)return;
        editing=true;
        android.graphics.drawable.GradientDrawable border=new android.graphics.drawable.GradientDrawable();
        border.setStroke(dp(2),0xffdbbdff);border.setCornerRadius(dp(10));
        setForeground(border);
        for(int i=1;i<getChildCount();i++)getChildAt(i).setVisibility(VISIBLE);
    }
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
        active=true;resizing=resize;select();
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
            if((edge&(LEFT|RIGHT))!=0){
                int limit=(edge&LEFT)!=0?oldX+oldW:2*cols-oldX;
                int low=Math.min(oldW,(int)Math.ceil(Math.max(dp(44),minWidth)/cw));
                if(maxWidth>0)limit=Math.min(limit,Math.max(oldW,(int)(maxWidth/cw)));
                w=Math.min(limit,Math.max(low,oldW+((edge&LEFT)!=0?-dx:dx)));
                if((edge&LEFT)!=0)x=oldX+oldW-w;
            }
            if((edge&(TOP|BOTTOM))!=0){
                int limit=(edge&TOP)!=0?oldY+oldH:2*rows-oldY;
                int low=Math.min(oldH,(int)Math.ceil(Math.max(dp(44),minHeight)/ch));
                if(maxHeight>0)limit=Math.min(limit,Math.max(oldH,(int)(maxHeight/ch)));
                h=Math.min(limit,Math.max(low,oldH+((edge&TOP)!=0?-dy:dy)));
                if((edge&TOP)!=0)y=oldY+oldH-h;
            }
        }else{
            x=Math.max(0,Math.min(2*cols-w,oldX+dx));
            y=Math.max(0,Math.min(2*rows-h,oldY+dy));
        }
        position(cw,ch);
    }
    private void position(float cw,float ch){
        LayoutParams p=(LayoutParams)getLayoutParams();
        p.leftMargin=Math.round(x*cw);p.topMargin=Math.round(y*ch);
        p.width=Math.round((x+w)*cw)-p.leftMargin;p.height=Math.round((y+h)*ch)-p.topMargin;
        setLayoutParams(p);
    }
    private void end(boolean save){
        if(!active)return;
        active=false;setAlpha(1);
        getParent().requestDisallowInterceptTouchEvent(false);
        if(save&&!locked()){
            if(x!=oldX||y!=oldY||w!=oldW||h!=oldH){
                LauncherWidgetGrid.set(getContext(),id,LauncherWidgetGrid.get(getContext(),id,"page",0),x,y,w,h,cols,rows);
                changed=true;
                if(resizing&&getChildAt(0) instanceof android.appwidget.AppWidgetHostView){
                    LayoutParams p=(LayoutParams)getLayoutParams();
                    float density=getResources().getDisplayMetrics().density;
                    int width=Math.round(p.width/density),height=Math.round(p.height/density);
                    ((android.appwidget.AppWidgetHostView)getChildAt(0)).updateAppWidgetSize(null,width,height,width,height);
                }
            }
        }else{
            x=oldX;y=oldY;w=oldW;h=oldH;
            View area=(View)getParent();
            position(area.getWidth()/(2f*cols),area.getHeight()/(2f*rows));
        }
        postDelayed(dismiss,5000);
    }
    void bind(View v,int side){
        v.setOnTouchListener((view,e)->{
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    if(locked()){Toast.makeText(getContext(),R.string.layout_locked_tip,Toast.LENGTH_SHORT).show();return true;}
                    removeCallbacks(dismiss);edge=side;down(e);getParent().requestDisallowInterceptTouchEvent(true);break;
                case MotionEvent.ACTION_MOVE:
                    if(e.getPointerCount()==1&&!locked()&&!active&&moved(e))begin(true);
                    if(active)drag(e);break;
                case MotionEvent.ACTION_UP:
                    getParent().requestDisallowInterceptTouchEvent(false);
                    if(active)end(true);else if(!locked()){postDelayed(dismiss,5000);view.performClick();}break;
                case MotionEvent.ACTION_CANCEL:getParent().requestDisallowInterceptTouchEvent(false);end(false);postDelayed(dismiss,5000);break;
            }
            return true;
        });
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            if(editing){removeCallbacks(dismiss);postDelayed(dismiss,5000);}
            down(e);removeCallbacks(hold);
            boolean onHandle=false;
            for(int i=1;i<getChildCount();i++){
                View v=getChildAt(i);
                if(v.getVisibility()==VISIBLE&&e.getX()>=v.getLeft()&&e.getX()<v.getRight()&&e.getY()>=v.getTop()&&e.getY()<v.getBottom())onHandle=true;
            }
            if(editing&&!onHandle&&!locked()){
                cancelChild();begin(false);return true;
            }
            if(!onHandle&&!locked())postDelayed(hold,ViewConfiguration.getLongPressTimeout());
        }
        if(action==MotionEvent.ACTION_POINTER_DOWN){
            removeCallbacks(hold);
            if(active){interceptBody=false;end(false);}
        }
        if(action!=MotionEvent.ACTION_DOWN&&(action!=MotionEvent.ACTION_MOVE||moved(e)))removeCallbacks(hold);
        if(active&&!resizing&&interceptBody){
            if(action==MotionEvent.ACTION_MOVE&&moved(e))drag(e);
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
    @Override protected void onDetachedFromWindow(){removeCallbacks(hold);removeCallbacks(dismiss);super.onDetachedFromWindow();}
}
