package com.dedsec.applauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** Eight individually drawn, original, scalable icons; independent of APK installation. */
final class DedSecIconView extends View {
    private final int iconId, accent;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    DedSecIconView(Context context, int id, int color) {
        super(context);
        iconId=id; accent=color;
        setContentDescription("DedSec app icon");
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int save = canvas.save();
        float side=Math.min(getWidth(),getHeight());
        canvas.translate((getWidth()-side)/2f,(getHeight()-side)/2f);
        canvas.scale(side/100f,side/100f);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(8,10,94,95,
            new int[]{0xFF271C38, 0xFF0C0E19}, null, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(new RectF(3,3,97,97),21,21,p);
        p.setShader(null);
        p.setColor(accent);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(5);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeCap(Paint.Cap.ROUND);
        switch(iconId) {
            case 0: // Network: globe/connected nodes
                canvas.drawCircle(50,50,29,p);
                canvas.drawOval(new RectF(39,21,61,79),p);
                canvas.drawLine(21,50,79,50,p);
                canvas.drawLine(30,33,70,33,p);
                canvas.drawLine(30,67,70,67,p);
                break;
            case 1: // ButSystem: shield and check
                Path shield=new Path();
                shield.moveTo(50,16); shield.lineTo(79,28); shield.lineTo(75,62);
                shield.quadTo(65,79,50,85);shield.quadTo(35,79,25,62);
                shield.lineTo(21,28);shield.close();canvas.drawPath(shield,p);
                canvas.drawLine(37,51,46,62,p);canvas.drawLine(46,62,66,39,p);
                break;
            case 2: // Connections: topology graph
                canvas.drawLine(30,34,71,30,p);
                canvas.drawLine(30,34,42,73,p);
                canvas.drawLine(71,30,75,70,p);
                canvas.drawLine(42,73,75,70,p);
                for(float[] xy:new float[][]{{30,34},{71,30},{42,73},{75,70}}){
                    p.setStyle(Paint.Style.FILL);canvas.drawCircle(xy[0],xy[1],7,p);
                }break;
            case 3: // Dead Man's Switch: timer
                canvas.drawCircle(50,53,28,p);canvas.drawLine(50,53,50,33,p);
                canvas.drawLine(50,53,65,61,p);canvas.drawLine(41,15,60,15,p);
                canvas.drawLine(50,17,50,25,p);break;
            case 4: // Server racks
                canvas.drawRoundRect(new RectF(23,19,77,81),7,7,p);
                canvas.drawLine(23,41,77,41,p);canvas.drawLine(23,61,77,61,p);
                for(int y:new int[]{31,51,71}){p.setStyle(Paint.Style.FILL);canvas.drawCircle(33,y,3.5f,p);canvas.drawCircle(42,y,3.5f,p);}
                break;
            case 5: // Device radar
                canvas.drawCircle(50,50,29,p);canvas.drawCircle(50,50,18,p);
                canvas.drawLine(50,50,76,29,p);
                p.setStyle(Paint.Style.FILL);canvas.drawCircle(76,29,6,p);break;
            case 6: // Digital footprint: fingerprint arcs
                canvas.drawArc(new RectF(18,19,82,81),195,245,false,p);
                canvas.drawArc(new RectF(29,30,71,75),200,250,false,p);
                canvas.drawArc(new RectF(40,41,60,68),205,230,false,p);
                canvas.drawLine(50,50,51,79,p);
                break;
            case 7: // Websites: browser and </> geometry
                canvas.drawRoundRect(new RectF(16,23,84,77),8,8,p);
                canvas.drawLine(16,36,84,36,p);
                canvas.drawLine(40,47,31,56,p);canvas.drawLine(31,56,40,65,p);
                canvas.drawLine(60,47,69,56,p);canvas.drawLine(69,56,60,65,p);
                canvas.drawLine(55,44,46,68,p);
                break;
            default: canvas.drawCircle(50,50,25,p);
        }
        canvas.restoreToCount(save);
    }
}
