package com.dedsec.fileexplorer;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Original two-tone artwork for storage and category destinations. */
final class ExplorerGlyph extends View {
    private static final int[] COLORS={0xff536c80,0xff435569,0xff109578,0xff348ed6,0xffdc515b,0xff815ac0,0xff3f82c2,0xff4aab72,0xffef9141,0xff389fd3,0xff5478bb,0xff2e928c,0xffef8041,0xffffbd44,0xffe6a123,0xff5982a0};
    private final int kind;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String filename;
    ExplorerGlyph(Context context,int kind){this(context,kind,null);}
    ExplorerGlyph(Context context,int kind,String filename){super(context);this.kind=kind;this.filename=filename;
        int[] colors=COLORS;
        int color=kind>=0&&kind<colors.length?colors[kind]:0xff727788;
        highlight=Color.WHITE;
        if(filename!=null||kind==0||kind==1){
            ink=color;paper=kind==13?0xffac6205:0xff304258;
        }else{paper=color;ink=Color.WHITE;}}
    private String badge(){
        if(filename==null)return "";
        String name=filename.toLowerCase(java.util.Locale.ROOT);
        if(kind!=13){int dot=name.lastIndexOf('.');return dot<0?"":name.substring(dot+1,Math.min(name.length(),dot+5)).toUpperCase(java.util.Locale.ROOT);}
        switch(name){case "music":case "audio":return "♫";case "download":case "downloads":return "↓";
        case "pictures":case "dcim":return "▧";case "movies":case "videos":return "▷";case "documents":return "≡";default:return "";}
    }
    private void badge(Canvas c){
        String tag=badge();if(tag.isEmpty())return;
        fill(highlight);c.drawRoundRect(13,20,39,35,2,2,p);fill(paper);p.setTextAlign(Paint.Align.CENTER);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(kind==13?14:9);c.drawText(tag,26,32,p);
    }
    private final int paper,ink,highlight;
    private void fill(int color){p.setColor(color);p.setStyle(Paint.Style.FILL);}
    private void stroke(){p.setColor(ink);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2.6f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);}
    private void path(Canvas c,float... coords){Path path=new Path();path.moveTo(coords[0],coords[1]);for(int i=2;i<coords.length;i+=2)path.lineTo(coords[i],coords[i+1]);c.drawPath(path,p);}
    @Override protected void onDraw(Canvas c){
        c.save();float scale=Math.min(getWidth(),getHeight())/48f;
        c.translate((getWidth()-scale*48)/2,(getHeight()-scale*48)/2);c.scale(scale,scale);
        if(kind==0){fill(ink);path(c,9,6,38,6,43,35,5,35,9,6);fill(paper);c.drawRoundRect(5,34,43,42,3,3,p);fill(highlight);c.drawCircle(12,38,1.7f,p);}
        else if(kind==1){fill(ink);path(c,12,4,36,4,40,9,40,42,9,42,9,13,12,10,12,4);fill(paper);for(int x=17;x<36;x+=5)c.drawRect(x,6,x+3,17,p);}
        else if(kind==13){fill(ink);path(c,2,14,2,9,16,9,21,13,44,13,44,37,2,37,2,14);fill(0xffffce62);c.drawRoundRect(2,16,46,39,2,2,p);}
        else if(filename!=null){
            fill(ink);path(c,9,3,31,3,41,13,41,44,9,44,9,3);fill(0xffb7d9ed);path(c,31,3,31,13,41,13,31,3);
        }else{
            fill(paper);c.drawRoundRect(4,3,44,44,8,8,p);stroke();
            switch(kind){
            case 14:fill(ink);path(c,15,11,33,11,33,36,24,30,15,36,15,11);break;
            case 15:c.drawCircle(24,20,9,p);path(c,16,24,24,36,32,24);fill(ink);c.drawCircle(24,20,3,p);break;
            case 20:c.drawCircle(17,18,6,p);path(c,21,22,34,35,37,32,34,29,31,32);break;
            case 2:c.drawLine(24,12,24,28,p);path(c,17,22,24,29,31,22);path(c,13,30,13,34,35,34,35,30);break;
            case 3:c.drawRoundRect(11,14,37,33,2,2,p);path(c,13,30,20,23,24,27,29,21,35,29);fill(ink);c.drawCircle(18,19,2,p);break;
            case 4:path(c,19,30,19,15,32,12,32,27);fill(ink);c.drawOval(12,27,20,34,p);c.drawOval(25,24,33,31,p);break;
            case 5:c.drawRoundRect(11,13,37,34,2,2,p);fill(ink);path(c,21,18,29,23,21,29,21,18);break;
            case 6:for(int y=15;y<=32;y+=5)c.drawLine(13,y,y==30?27:34,y,p);break;
            case 7:for(int x=13;x<33;x+=12)for(int y=13;y<33;y+=12)c.drawRoundRect(x,y,x+8,y+8,2,2,p);break;
            case 8:c.drawCircle(24,23,12,p);path(c,24,16,24,24,31,27);break;
            case 9:fill(ink);c.drawCircle(17,26,6,p);c.drawCircle(23,21,8,p);c.drawCircle(31,26,6,p);c.drawRect(17,24,32,32,p);break;
            case 10:c.drawRoundRect(10,12,38,30,2,2,p);c.drawLine(24,30,24,35,p);c.drawLine(17,35,31,35,p);break;
            case 11:c.drawRoundRect(9,13,28,28,2,2,p);c.drawLine(17,29,17,33,p);c.drawLine(13,33,21,33,p);c.drawRoundRect(30,21,39,36,2,2,p);break;
            case 12:c.drawArc(12,11,36,35,35,275,false,p);path(c,24,11,24,24,36,24);break;
            default:path(c,9,33,9,15,20,15,23,19,39,19,39,33,9,33);
            }
        }
        badge(c);c.restore();
    }
}
