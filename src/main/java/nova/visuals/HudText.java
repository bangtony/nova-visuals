package nova.visuals;

import java.awt.Color;
import java.awt.Graphics2D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.joml.Matrix3x2f;

/**
 * Short texts, thin bars and living icons for the widgets of the HUD. All signs are painted once into one picture and only
 * get their color while drawing, so a running number costs no painting. Everything is put into Quads by the main thread.
 */
final class HudText {
    private static final int W=768,H=288,ROW=36,REACH=17;
    private static final float SIZE=22;
    /** Latin and Cyrillic letters, so that names, commands and messages of any server can be read. */
    private static final String SIGNS=signs();
    private static final int COUNT=SIGNS.length(),BAR=COUNT;
    private static final char TOP=0x492;
    private static final short[] INDEX=index();
    private static String signs() {
        var all=new StringBuilder();
        for (char c=' ';c<='~';c++) all.append(c);
        all.append("\u00d7\u2192");
        for (char c='\u0410';c<='\u044f';c++) all.append(c);
        return all.append("\u0401\u0451\u0406\u0456\u0407\u0457\u0404\u0454\u0490\u0491")
                // Spanish, Portuguese and Polish.
                .append("\u00c1\u00c9\u00cd\u00d3\u00da\u00dc\u00d1\u00c0\u00c2\u00c3\u00ca\u00d4\u00d5\u00c7\u00e1\u00e9\u00ed\u00f3\u00fa\u00fc\u00f1\u00e0\u00e2\u00e3\u00ea\u00f4\u00f5\u00e7\u00bf\u00a1")
                .append("\u0104\u0106\u0118\u0141\u0143\u015a\u0179\u017b\u0105\u0107\u0119\u0142\u0144\u015b\u017a\u017c\u00b7\u2026\u2014").toString();
    }
    private static short[] index() {
        var index=new short[TOP];
        java.util.Arrays.fill(index,(short)('?'-' '));
        for (int i=0;i<SIGNS.length();i++) if (SIGNS.charAt(i)<TOP) index[SIGNS.charAt(i)]=(short)i;
        return index;
    }
    private static final long KEEP=20_000_000_000L;

    /** Where every sign stands. The artwork thread fills it in before the picture appears. */
    private static final class Sheet {
        final float[] left=new float[COUNT+1],top=new float[COUNT+1],room=new float[COUNT+1];
        int paint(Graphics2D g) {
            IconLayer.geometry();
            float x=3;
            int row=0;
            for (int i=0;i<COUNT;i++) {
                String sign=SIGNS.substring(i,i+1);
                var font=HudPaint.font(Menu.SEMIBOLD,SIZE,sign);
                float wide=HudPaint.width(g,font,sign);
                if (x+wide+6>W) {
                    x=3;
                    row++;
                }
                HudPaint.text(g,font,sign,0xffffff,x,row*ROW+ROW*.5);
                left[i]=x;
                top[i]=row*ROW;
                room[i]=wide;
                x=(float)Math.ceil(x+wide)+6;
            }
            // A bar is two halves of a dot with its middle between them.
            x+=2;
            g.setColor(Color.WHITE);
            g.fill(new java.awt.geom.Ellipse2D.Double(x,row*ROW+ROW*.5-6,12,12));
            left[BAR]=x;
            top[BAR]=row*ROW;
            room[BAR]=12;
            return 1;
        }
    }
    private static PaintedTexture texture;
    private static Sheet sheet;
    private static long used;

    private HudText() {}

    /** False until the signs are there. Everybody who draws with them asks this first. */
    static boolean ready() {
        used=System.nanoTime();
        if (texture==null) {
            texture=new PaintedTexture("hud_text",W,H);
            sheet=new Sheet();
            texture.request(sheet,sheet::paint);
        }
        return texture.ready();
    }
    /** Every frame: gives the picture back when nobody has needed it for a while. */
    static void rest() { if (texture!=null && System.nanoTime()-used>KEEP) release(); }
    static void release() {
        if (texture!=null) texture.release();
        texture=null;
        sheet=null;
    }

    private static int sign(char c) { return c<TOP?INDEX[c]:c=='\u2192'?'~'-' '+2:'?'-' '; }
    static float width(String text,float size) {
        float sum=0;
        for (int i=0;i<text.length();i++) sum+=sheet.room[sign(text.charAt(i))];
        return sum*size/SIZE;
    }
    /** The capital letters stand around cy. Returns where the text ends. */
    static float put(Quads pen,String text,float x,float cy,float size,int color) {
        float zoom=size/SIZE;
        for (int i=0;i<text.length();i++) {
            int sign=sign(text.charAt(i));
            float wide=sheet.room[sign]*zoom;
            pen.add(x-2*zoom,cy-REACH*zoom,x+wide+2*zoom,cy+REACH*zoom,(sheet.left[sign]-2)/W,(sheet.top[sign]+ROW*.5f-REACH)/H,
                    (sheet.left[sign]+sheet.room[sign]+2)/W,(sheet.top[sign]+ROW*.5f+REACH)/H,color);
            x+=wide;
        }
        return x;
    }
    /** A line with round ends. */
    static void bar(Quads pen,float x0,float x1,float cy,float thick,int color) { bar(pen,x0,x1,cy,thick,color,color); }
    static void bar(Quads pen,float x0,float x1,float cy,float thick,int from,int to) {
        x1=Math.max(x1,x0+thick);
        float h=thick*.5f,edge=thick/12,l=sheet.left[BAR],t=(sheet.top[BAR]+ROW*.5f-6-1)/H,b=(sheet.top[BAR]+ROW*.5f+6+1)/H,middle=(l+6)/W;
        pen.add(x0-edge,cy-h-edge,x0+h,cy+h+edge,(l-1)/W,t,middle,b,from);
        if (x1-h>x0+h) pen.add(x0+h,cy-h-edge,x1-h,cy+h+edge,middle,t,middle,b,from,to);
        pen.add(x1-h,cy-h-edge,x1+edge,cy+h+edge,middle,t,(l+13)/W,b,to);
    }
    /** The same line upright. */
    static void column(Quads pen,float cx,float y0,float y1,float thick,int color) {
        y1=Math.max(y1,y0+thick);
        float h=thick*.5f,edge=thick/12,l=sheet.left[BAR],line=sheet.top[BAR]+ROW*.5f,u0=(l-1)/W,u1=(l+6)/W,u2=(l+13)/W,t=(line-7)/H,middle=line/H,b=(line+7)/H;
        for (int side=0;side<2;side++) {
            float x0=side==0?cx-h-edge:cx,x1=side==0?cx:cx+h+edge,from=side==0?u0:u1,to=side==0?u1:u2;
            pen.add(x0,y0-edge,x1,y0+h,from,t,to,middle,color);
            if (y1-h>y0+h) pen.add(x0,y0+h,x1,y1-h,from,middle,to,middle,color);
            pen.add(x0,y1-h,x1,y1+edge,from,middle,to,b,color);
        }
    }
    static void draw(GuiGraphicsExtractor g,Quads.Shape shape,int left,int top,int width,int height,double opacity) {
        Quads.draw(shape,texture.setup(),g.pose(),left,top,width,height,opacity);
    }

    /** An icon that never stops moving, in the units of the pose. */
    static IconLayer.Icon icon(MenuIcon symbol,float cx,float cy,float size,int rgb) {
        return new IconLayer.Icon(symbol,cx,cy,size/24,size/24,rgb&0xffffff,1,null,0,0,0,0);
    }
    /** The array may not change afterwards. */
    static void icons(GuiGraphicsExtractor g,IconLayer.Icon[] icons,int left,int top,int width,int height,double opacity) {
        if (icons.length==0 || opacity<=0) return;
        var state=new float[2*icons.length];
        double time=System.nanoTime()*1e-9;
        for (int i=0;i<icons.length;i++) {
            double round=time/IconMotion.seconds(icons[i].symbol())+i*.29;
            state[2*i]=(float)Math.min(round-Math.floor(round),.99999);
        }
        var matrix=new Matrix3x2f(g.pose());
        var bounds=new ScreenRectangle(left,top,width,height).transformMaxBounds(matrix);
        Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addGuiElement(new IconLayer.Layer(
                new IconLayer.Run[]{new IconLayer.Run(icons,state,left,top,left+width,top+height,left,top,1,(float)opacity,null)},
                matrix,bounds,0,0,IconLayer.setup()));
    }

    /** From 0 to 1 and back over time, for something that appears and goes. */
    static float toward(float now,boolean on,double dt,double in,double out) {
        return (float)Math.clamp(now+(on?dt/in:-dt/out),0.,1.);
    }
    static float smooth(float t) { return t*t*(3-2*t); }
}
