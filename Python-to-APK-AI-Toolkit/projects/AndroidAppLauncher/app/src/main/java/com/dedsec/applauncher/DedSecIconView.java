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

/** Distinct original scalable icons for every source-integrated module. */
final class DedSecIconView extends View {
    private static final int[] COLORS={0xff1664D9,0xff7650E3,0xff078C92,0xffCC304D,0xff315396,0xff10886D,0xff7040A0,0xff286CC9,0xff6042B9,0xff268154,0xff4F55B4,0xff00879D,0xff803ABB,0xff056B9B,0xff45516C,0xff233956,0xffB24B25,0xff6B4ED5,0xff415A86,0xffDE5071,0xffC04C13,0xff0E6774,0xff118756,0xffBF7414,0xff3C78B4,0xff303F79,0xff008E83,0xff8345B8,0xffF16A43,0xff7943DF,0xff1879CA,0xff138068,0xff246FDC,0xff7354CA,0xff34435B,0xff34435B,0xff34435B,0xff34435B,0xff34435B,0xff078258,0xff3C5197,0xff098964,0xff244CC9,0xff1966CC,0xffD05121,0xff386394,0xff603397};
    private boolean fullColor;
    private LinearGradient surface;
    private final int iconId, accent;
    private final boolean hardware,light,borders,plateVisible;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    DedSecIconView(Context context, int id, int color) {this(context,id,color,false,false);fullColor=true;}
    DedSecIconView(Context context, int id, int color,boolean hardware,boolean light) {
        this(context,id,color,hardware,light,true);
    }
    DedSecIconView(Context context,int id,int color,boolean hardware,boolean light,boolean borders){
        this(context,id,color,hardware,light,borders,true);
    }
    DedSecIconView(Context context,int id,int color,boolean hardware,boolean light,boolean borders,boolean plateVisible){
        super(context);
        iconId=id; accent=color;this.hardware=hardware;this.light=false;this.borders=borders;this.plateVisible=plateVisible;
        for(DedSecCatalog.Item app:DedSecCatalog.APPS)if(app.iconId==id){setContentDescription(app.name);break;}
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int save = canvas.save();
        float side=Math.min(getWidth(),getHeight());
        canvas.translate((getWidth()-side)/2f,(getHeight()-side)/2f);
        canvas.scale(side/100f,side/100f);
        p.setStyle(Paint.Style.FILL);
        if(fullColor){
            int base=COLORS[iconId];
            if(surface==null)surface=new LinearGradient(16,0,85,100,
                android.graphics.Color.rgb((Color.red(base)*2+255)/3,(Color.green(base)*2+255)/3,(Color.blue(base)*2+255)/3),
                base,Shader.TileMode.CLAMP);
            p.setShader(surface);
            canvas.drawRoundRect(1,1,99,99,24,24,p);
            p.setShader(null);
            p.setColor(0x20FFFFFF);
            canvas.drawCircle(32,32,28,p);
            canvas.scale(.88f,.88f,50,50);
        }else if(plateVisible&&hardware){
            p.setShader(null);p.setColor(0xFF000000);
            Path plate=new Path();plate.moveTo(13,3);plate.lineTo(97,3);plate.lineTo(97,87);plate.lineTo(87,97);plate.lineTo(3,97);plate.lineTo(3,13);plate.close();
            canvas.drawPath(plate,p);if(borders){p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);p.setColor(accent);canvas.drawPath(plate,p);}
        }else if(plateVisible){
            p.setShader(null);p.setColor(0xFF000000);
            canvas.drawRoundRect(new RectF(3,3,97,97),21,21,p);p.setShader(null);
        }
        p.setColor(fullColor?Color.WHITE:accent);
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
            case 1: // ButSystem: hosted phone and messaging services
                canvas.drawRoundRect(new RectF(23,15,69,84),8,8,p);
                canvas.drawLine(40,75,52,75,p);
                canvas.drawRoundRect(new RectF(36,29,83,58),8,8,p);
                canvas.drawLine(44,39,74,39,p);
                canvas.drawLine(44,48,64,48,p);
                Path message=new Path();
                message.moveTo(46,58);message.lineTo(46,67);
                message.lineTo(56,58);canvas.drawPath(message,p);
                break;
            case 2: // Connections: topology graph
                canvas.drawLine(30,34,71,30,p);
                canvas.drawLine(30,34,42,73,p);
                canvas.drawLine(71,30,75,70,p);
                canvas.drawLine(42,73,75,70,p);
                for(float[] xy:new float[][]{{30,34},{71,30},{42,73},{75,70}}){
                    p.setStyle(Paint.Style.FILL);canvas.drawCircle(xy[0],xy[1],7,p);
                }break;
            case 3: // Dead Man's Switch: emergency check-in timer
                canvas.drawCircle(50,52,28,p);
                canvas.drawLine(50,52,50,33,p);
                canvas.drawLine(50,52,63,61,p);
                canvas.drawLine(41,15,59,15,p);
                canvas.drawLine(50,17,50,24,p);
                p.setStyle(Paint.Style.FILL);
                canvas.drawCircle(50,52,3,p);
                break;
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
            case 8: // Offline DedSec website: browser with butterfly-inspired center
                canvas.drawRoundRect(new RectF(15,22,85,77),7,7,p);
                canvas.drawLine(15,35,85,35,p);
                canvas.drawArc(new RectF(31,42,53,62),210,290,false,p);
                canvas.drawArc(new RectF(47,42,69,62),40,290,false,p);
                canvas.drawLine(50,48,50,73,p);
                break;
            case 9: // Survival knowledge: open reference book and plus symbol
                Path book=new Path();
                book.moveTo(50,30);book.quadTo(36,21,18,27);
                book.lineTo(18,74);book.quadTo(35,66,50,79);
                book.quadTo(65,66,82,74);book.lineTo(82,27);
                book.quadTo(65,21,50,30);canvas.drawPath(book,p);
                canvas.drawLine(50,30,50,79,p);
                canvas.drawLine(33,45,33,61,p);
                canvas.drawLine(25,53,41,53,p);
                break;
            case 10: // Ghost-Mode: ghost silhouette and privacy eyes
                Path ghost=new Path();
                ghost.moveTo(24,76);ghost.lineTo(24,45);
                ghost.cubicTo(24,6,76,6,76,45);
                ghost.lineTo(76,76);ghost.lineTo(64,68);
                ghost.lineTo(50,77);ghost.lineTo(37,68);ghost.close();
                canvas.drawPath(ghost,p);
                p.setStyle(Paint.Style.FILL);
                canvas.drawCircle(41,47,5,p);
                canvas.drawCircle(60,47,5,p);
                break;
            case 11: // Phone Specs: CPU chip and clocked memory trace
                canvas.drawRoundRect(new RectF(27,28,73,73),7,7,p);
                canvas.drawRoundRect(new RectF(39,40,61,61),3,3,p);
                for(int z=34;z<=68;z+=12){
                    canvas.drawLine(z,21,z,28,p);
                    canvas.drawLine(z,73,z,80,p);
                    canvas.drawLine(20,z,27,z,p);
                    canvas.drawLine(73,z,80,z,p);
                }
                break;
            case 12: // FK: personal assistant, orbital voice symbol
                canvas.drawCircle(50,50,29,p);
                canvas.drawArc(new RectF(35,27,65,59),0,180,false,p);
                canvas.drawLine(50,59,50,72,p);
                canvas.drawLine(38,72,62,72,p);
                p.setTextAlign(Paint.Align.CENTER);
                p.setStyle(Paint.Style.FILL);
                p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                p.setTextSize(21);
                canvas.drawText("FK",50,54,p);
                break;
            case 13: // Transfer: two devices exchanging files
                canvas.drawRoundRect(new RectF(13,24,41,73),5,5,p);
                canvas.drawRoundRect(new RectF(60,24,88,73),5,5,p);
                canvas.drawLine(39,39,68,39,p);
                canvas.drawLine(60,31,68,39,p);
                canvas.drawLine(60,47,68,39,p);
                canvas.drawLine(62,60,33,60,p);
                canvas.drawLine(41,52,33,60,p);
                canvas.drawLine(41,68,33,60,p);
                break;
            case 14:
                canvas.drawRoundRect(new RectF(14,20,86,73),7,7,p);
                canvas.drawLine(14,32,86,32,p);
                canvas.drawLine(50,73,50,83,p);canvas.drawLine(34,83,66,83,p);
                canvas.drawRect(new RectF(22,40,44,63),p);canvas.drawRect(new RectF(52,40,78,63),p);
                break;
            case 15:
                canvas.drawRoundRect(new RectF(13,20,87,80),6,6,p);
                canvas.drawLine(13,34,87,34,p);canvas.drawLine(25,44,39,55,p);canvas.drawLine(39,55,25,66,p);canvas.drawLine(47,66,73,66,p);break;
            case 16:
                canvas.drawRoundRect(new RectF(20,15,80,85),5,5,p);canvas.drawLine(20,32,80,32,p);canvas.drawLine(50,32,50,69,p);canvas.drawLine(42,43,58,43,p);canvas.drawLine(42,55,58,55,p);canvas.drawRoundRect(new RectF(43,68,57,77),3,3,p);break;
            case 17: // CTF flag
                canvas.drawLine(27,18,27,83,p);canvas.drawLine(17,83,40,83,p);
                Path flag=new Path();flag.moveTo(27,23);flag.lineTo(77,23);flag.lineTo(63,39);flag.lineTo(77,55);flag.lineTo(27,55);canvas.drawPath(flag,p);break;
            case 18: // magnifying glass
                canvas.drawCircle(43,42,24,p);canvas.drawLine(61,60,82,81,p);canvas.drawLine(32,42,54,42,p);break;
            case 19: // virtual pet
                canvas.drawOval(new RectF(22,13,78,87),p);canvas.drawRoundRect(new RectF(32,32,68,61),5,5,p);
                p.setStyle(Paint.Style.FILL);canvas.drawCircle(42,45,3,p);canvas.drawCircle(58,45,3,p);canvas.drawCircle(50,74,4,p);break;
            case 20: // quiz buzzer
                canvas.drawOval(new RectF(16,50,84,80),p);canvas.drawRoundRect(new RectF(29,26,71,62),15,15,p);
                canvas.drawLine(50,14,50,5,p);canvas.drawLine(20,21,12,13,p);canvas.drawLine(80,21,88,13,p);break;
            case 21: // QR motif
                for(int[] xy:new int[][]{{19,19},{59,19},{19,59}}){
                    canvas.drawRect(xy[0],xy[1],xy[0]+22,xy[1]+22,p);
                    p.setStyle(Paint.Style.FILL);canvas.drawRect(xy[0]+8,xy[1]+8,xy[0]+14,xy[1]+14,p);p.setStyle(Paint.Style.STROKE);
                }canvas.drawLine(57,58,80,58,p);canvas.drawLine(58,58,58,80,p);canvas.drawLine(68,80,81,80,p);canvas.drawLine(80,69,80,81,p);break;
            case 22: // link safety shield
                Path shield=new Path();shield.moveTo(50,15);shield.lineTo(80,27);shield.lineTo(77,56);shield.quadTo(68,76,50,85);shield.quadTo(32,76,23,56);shield.lineTo(20,27);shield.close();canvas.drawPath(shield,p);
                canvas.drawLine(35,49,45,59,p);canvas.drawLine(45,59,65,39,p);break;
            case 23: // directory tree
                canvas.drawRoundRect(new RectF(19,15,49,34),3,3,p);canvas.drawLine(33,34,33,75,p);
                for(int y:new int[]{44,63,80}){canvas.drawLine(33,y,49,y,p);canvas.drawRoundRect(new RectF(49,y-7,80,y+7),3,3,p);}break;
            case 24: // inspected file
                Path page=new Path();page.moveTo(23,16);page.lineTo(57,16);page.lineTo(73,32);page.lineTo(73,84);page.lineTo(23,84);page.close();canvas.drawPath(page,p);
                canvas.drawLine(57,16,57,32,p);canvas.drawLine(57,32,73,32,p);canvas.drawCircle(47,52,13,p);canvas.drawLine(57,62,66,71,p);break;
            case 25: // password key
                canvas.drawCircle(35,36,16,p);canvas.drawLine(46,47,79,80,p);canvas.drawLine(64,65,77,52,p);canvas.drawLine(72,73,83,62,p);break;
            case 26: // notes notebook
                canvas.drawRoundRect(new RectF(24,15,76,85),6,6,p);
                for(int y:new int[]{29,47,65}){canvas.drawLine(17,y,32,y,p);canvas.drawLine(40,y,65,y,p);}
                break;
            case 27: // file conversion arrows
                canvas.drawRoundRect(new RectF(14,18,48,60),4,4,p);
                canvas.drawRoundRect(new RectF(52,40,86,82),4,4,p);
                canvas.drawLine(54,24,79,24,p);canvas.drawLine(72,17,79,24,p);canvas.drawLine(72,31,79,24,p);
                canvas.drawLine(46,76,21,76,p);canvas.drawLine(28,69,21,76,p);canvas.drawLine(28,83,21,76,p);break;
            case 28: // pet paw
                canvas.drawOval(new RectF(30,48,70,81),p);
                canvas.drawOval(new RectF(17,28,35,49),p);canvas.drawOval(new RectF(36,15,49,37),p);canvas.drawOval(new RectF(51,15,64,37),p);canvas.drawOval(new RectF(65,28,83,49),p);break;
            case 29: // arcade joystick
                canvas.drawRoundRect(new RectF(13,58,87,84),6,6,p);
                canvas.drawLine(47,60,47,34,p);canvas.drawCircle(47,24,10,p);
                canvas.drawCircle(69,70,5,p);canvas.drawLine(22,70,33,70,p);break;
            case 30: // terminal loading indicator
                canvas.drawRoundRect(new RectF(15,18,85,82),6,6,p);
                canvas.drawLine(15,35,85,35,p);canvas.drawLine(26,46,38,56,p);canvas.drawLine(38,56,26,66,p);
                canvas.drawLine(45,68,73,68,p);canvas.drawLine(45,58,63,58,p);break;
            case 32:
                Path folder=new Path();folder.moveTo(12,75);folder.lineTo(12,26);folder.lineTo(40,26);folder.lineTo(48,35);folder.lineTo(86,35);folder.lineTo(86,75);folder.close();canvas.drawPath(folder,p);
                canvas.drawLine(18,46,80,46,p);break;
            case 31: // App Monitor: process graph and stop control
                canvas.drawRoundRect(new RectF(12,19,88,74),5,5,p);
                Path trace=new Path();trace.moveTo(19,49);trace.lineTo(32,49);trace.lineTo(40,33);trace.lineTo(50,62);trace.lineTo(60,45);trace.lineTo(79,45);canvas.drawPath(trace,p);
                canvas.drawLine(38,84,62,84,p);canvas.drawLine(50,74,50,84,p);break;
            case 34: case 35: case 36: case 37: case 38: case 39: case 40:
                String[] marks={">_", "API", "Aa", "W", "[]", "FD", "{ }"};
                canvas.drawRoundRect(new RectF(10,18,90,82),7,7,p);
                p.setStyle(Paint.Style.FILL);
                p.setTypeface(android.graphics.Typeface.MONOSPACE);
                p.setTextAlign(Paint.Align.CENTER);p.setTextSize(28);
                canvas.drawText(marks[iconId-34],50,60,p);
                break;
            case 44:
                canvas.drawCircle(50,50,33,p);canvas.drawOval(35,17,65,83,p);
                canvas.drawLine(18,50,82,50,p);canvas.drawLine(28,30,72,30,p);canvas.drawLine(28,70,72,70,p);break;
            case 46:
                canvas.drawRoundRect(10,18,90,82,9,9,p);
                canvas.drawLine(25,36,39,50,p);canvas.drawLine(39,50,25,64,p);
                canvas.drawLine(50,64,74,64,p);break;
            case 45:
                canvas.drawRoundRect(10,24,90,76,6,6,p);
                for(int row=0;row<2;row++)for(int col=0;col<5;col++)canvas.drawPoint(24+13*col,37+13*row,p);
                canvas.drawLine(33,63,67,63,p);break;
            case 43:
                canvas.drawRoundRect(14,24,86,76,8,8,p);
                canvas.drawLine(18,30,50,55,p);canvas.drawLine(50,55,82,30,p);break;
            case 42: // Wallet with a clasp.
                canvas.drawRoundRect(new RectF(13,25,87,77),8,8,p);
                canvas.drawLine(18,34,80,34,p);
                canvas.drawRoundRect(new RectF(63,47,90,64),5,5,p);
                canvas.drawCircle(72,55,2,p);
                break;
            case 41: // Anti-Virus securityShield with review check mark
                Path securityShield=new Path();securityShield.moveTo(50,10);securityShield.lineTo(82,23);securityShield.lineTo(79,53);securityShield.quadTo(74,76,50,91);securityShield.quadTo(26,76,21,53);securityShield.lineTo(18,23);securityShield.close();canvas.drawPath(securityShield,p);
                canvas.drawLine(33,50,46,63,p);canvas.drawLine(46,63,68,37,p);break;
            case 33: // Android Savior: backup archive with upward transfer arrow
                canvas.drawRoundRect(new RectF(15,48,85,83),5,5,p);
                canvas.drawLine(15,61,85,61,p);canvas.drawLine(39,73,61,73,p);
                canvas.drawLine(50,48,50,16,p);
                canvas.drawLine(35,31,50,16,p);canvas.drawLine(50,16,65,31,p);break;
            default: canvas.drawCircle(50,50,25,p);
        }
        canvas.restoreToCount(save);
    }
}
