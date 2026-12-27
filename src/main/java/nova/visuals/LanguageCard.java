package nova.visuals;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.*;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.font.FontRenderContext;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;

/**
 * The language of the mod on the page of the settings. Letters of all six alphabets drift over the card and make way for the cursor, a
 * greeting changes from language to language, and a drop of the accent color flows under the flag that is chosen. The box of the card
 * and its title are on the page itself. Everything here is one draw call.
 */
final class LanguageCard {
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/language");
    static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/language"))
            .withVertexShader(SHADER).withFragmentShader(SHADER)
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withVertexBinding(0,VertexFormat.builder(0)
                    .addAttribute("Position",GpuFormat.RGB32_FLOAT)
                    .addAttribute("Color",GpuFormat.RGBA8_UNORM)
                    .addAttribute("UV0",GpuFormat.RG32_FLOAT)
                    .addAttribute("UV1",GpuFormat.RG16_SINT)
                    .addAttribute("UV2",GpuFormat.RG16_SINT)
                    .addAttribute("UV3",GpuFormat.RG32_FLOAT)
                    .addAttribute("LineWidth",GpuFormat.R32_FLOAT).build())
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false).build();

    // ---- The layout. language.fsh knows the sizes. ----
    private static final int COUNT=Lang.NAMES.length;
    static final int X=Menu.cellX(Menu.LANGUAGE_CELL)+9,Y=Menu.cellY(Menu.LANGUAGE_CELL)+12,W=2*Menu.CELL_W-18,H=196;
    private static final int LEFT=25,TOP=88,WIDE=W-50,TALL=90,ROOM=30;
    private static final double STEP=WIDE/(double)COUNT;
    static int hit(double x,double y) {
        x-=X+LEFT;
        y-=Y+TOP;
        return x<0 || x>=WIDE || y<0 || y>=TALL?-1:(int)(x/STEP);
    }
    static double centerX(int language) { return X+LEFT+STEP*(language+.5); }
    static double centerY() { return Y+TOP+TALL*.5; }

    // ---- The letters, painted once in white. The flags are in flags.glsl. ----
    private static final String[] GREETINGS={"Hello!","Привіт!","Привет!","¡Hola!","Olá!","Cześć!"},
            ALPHABETS={"ABGQRW&","ЇЄҐІЖЩФ","ЫЭЁЮЯДЪ","Ñ¿¡ÁÜÉÚ","ÃÇÕÊÀÓÂ","ŁŻĄĘŚŹĆ"};
    private static final int SHEET_W=920,SHEET_H=264,NAME=0,GREETING=34,LOOSE=152;
    /** A piece of the sheet in its units: its corner and size. */
    private record Cell(float x,float y,float w,float h,float advance) {}
    private record Sheet(Cell[] names,Cell[][] greetings,float[] widths,Cell[] loose) {}
    private static volatile Sheet sheet;
    private PaintedTexture letters;

    private static int paint(Graphics2D g) {
        var names=new Cell[COUNT];
        var greetings=new Cell[COUNT][];
        var widths=new float[COUNT];
        var loose=new Cell[COUNT*5];
        float x=0,y=GREETING;
        for (int i=0;i<COUNT;i++) {
            names[i]=cell(g,Lang.NAMES[i],Menu.MEDIUM,20.5f,i*152,NAME,152,GREETING-NAME,true);
            greetings[i]=new Cell[GREETINGS[i].length()];
            for (int j=0;j<greetings[i].length;j++) {
                if (x+46>SHEET_W) {
                    x=0;
                    y+=58;
                }
                greetings[i][j]=cell(g,GREETINGS[i].substring(j,j+1),Menu.SEMIBOLD,37,x,y,46,58,false);
                widths[i]+=greetings[i][j].advance;
                x+=46;
            }
        }
        for (int i=0;i<loose.length;i++)
            loose[i]=cell(g,ALPHABETS[i%COUNT].substring(i/COUNT,i/COUNT+1),i%2==0?Menu.SEMIBOLD:Menu.MEDIUM,38,i%16*56,LOOSE+i/16*56,56,56,true);
        sheet=new Sheet(names,greetings,widths,loose);
        return 0;
    }
    private static Cell cell(Graphics2D g,String text,Font face,float size,float x,float y,float w,float h,boolean centered) {
        var font=face.deriveFont(size);
        FontRenderContext context=g.getFontRenderContext();
        float advance=(float)font.getStringBounds(text,context).getWidth();
        var metrics=font.getLineMetrics(text,context);
        g.setFont(font);
        g.setColor(Color.WHITE);
        g.drawString(text,x+(centered?(w-advance)*.5f:4),y+h*.5f+(metrics.getAscent()-metrics.getDescent())*.5f);
        return new Cell(x,y,w,h,advance);
    }

    // ---- What moves ----
    private static final double TURN=2.5,LETTER=.030,FLIP=.34;
    private long last;
    private double lead=Double.NaN,trail,leadSpeed,trailSpeed,px=-400,py=-400,near,charge,flash;
    private final double[] hover=new double[COUNT],active=new double[COUNT];
    private int said=-1,was=-1,over=-1;
    private double since;

    /** The pointer is in the units of the menu, or far away while it belongs to something else. */
    void advance(long now,double x,double y,double pull,double burst) {
        double dt=last==0?0:Math.clamp((now-last)*1e-9,0,.05);
        last=now;
        int language=HudSettings.language();
        over=hit(x,y);
        double goal=STEP*(language+.5);
        if (Double.isNaN(lead)) lead=trail=goal;
        // The front of the drop is quick, its rest follows.
        for (double left=dt;left>0;left-=.004) {
            double step=Math.min(.004,left);
            leadSpeed+=((goal-lead)*620-leadSpeed*40)*step;
            lead+=leadSpeed*step;
            trailSpeed+=((goal-trail)*190-trailSpeed*25)*step;
            trail+=trailSpeed*step;
        }
        boolean inside=x>=X && x<X+W && y>=Y && y<Y+H;
        if (inside) {
            double follow=near<.02?1:1-Math.exp(-dt*22);
            px+=(x-X-px)*follow;
            py+=(y-Y-py)*follow;
        }
        near+=((inside?1:0)-near)*(1-Math.exp(-dt*9));
        charge=pull;
        flash=burst;
        for (int i=0;i<COUNT;i++) {
            hover[i]+=((i==over?1:0)-hover[i])*(1-Math.exp(-dt*14));
            active[i]+=((i==language?1:0)-active[i])*(1-Math.exp(-dt*11));
        }
        since+=dt;
        int next=over>=0?over:pull>0 || burst>.02?language:said<0?language:since>TURN?(said+1)%COUNT:said;
        if (next!=said && since>(over>=0?.10:0)) {
            was=said;
            said=next;
            since=0;
        } else if (over>=0) since=Math.min(since,TURN*.6);
    }

    // ---- Drawing ----
    private static final int GLYPH=0,TROUGH=1,DROP=2,FLAG=3,SIZE=13,CODES=3;
    private float[] numbers=new float[128*SIZE];
    private int[] codes=new int[128*CODES];
    private int count;
    private boolean light;
    private double whole;

    private int color(int rgb,double opacity) { return (int)Math.round(255*Math.clamp(opacity*whole,0,1))<<24|rgb&0xffffff; }
    private static int eighths(double v) { return (int)Math.round(Math.clamp(v,-4000,4000)*8); }
    private void put(int kind,int color,double a,double b,double extra,double x0,double y0,double x1,double y1,double x2,double y2,double x3,double y3,
                     double u0,double v0,double u1,double v1) {
        if (color>>>24==0) return;
        if ((count+1)*SIZE>numbers.length) {
            numbers=Arrays.copyOf(numbers,2*numbers.length);
            codes=Arrays.copyOf(codes,2*codes.length);
        }
        int i=count*SIZE;
        numbers[i]=(float)x0; numbers[i+1]=(float)y0; numbers[i+2]=(float)x1; numbers[i+3]=(float)y1;
        numbers[i+4]=(float)x2; numbers[i+5]=(float)y2; numbers[i+6]=(float)x3; numbers[i+7]=(float)y3;
        numbers[i+8]=(float)u0; numbers[i+9]=(float)v0; numbers[i+10]=(float)u1; numbers[i+11]=(float)v1;
        numbers[i+12]=(float)extra;
        int j=count++*CODES;
        codes[j]=color;
        codes[j+1]=kind|(light?1<<4:0);
        codes[j+2]=eighths(a)<<16|eighths(b)&0xffff;
    }
    /** A cell of the sheet with its middle at x, y on the card. */
    private void glyph(Cell cell,double x,double y,double size,double flat,double angle,int color) {
        double c=Math.cos(angle)*size,s=Math.sin(angle)*size,w=cell.w*.5,h=cell.h*.5;
        put(GLYPH,color,0,0,0, x-c*w+s*h*flat,y-s*w-c*h*flat, x-c*w-s*h*flat,y-s*w+c*h*flat, x+c*w-s*h*flat,y+s*w+c*h*flat, x+c*w+s*h*flat,y+s*w-c*h*flat,
                cell.x/SHEET_W,cell.y/SHEET_H,(cell.x+cell.w)/SHEET_W,(cell.y+cell.h)/SHEET_H);
    }
    private void area(int kind,int color,double a,double b,double extra) {
        put(kind,color,a,b,extra,LEFT-ROOM,TOP-ROOM,LEFT-ROOM,TOP+TALL+ROOM,LEFT+WIDE+ROOM,TOP+TALL+ROOM,LEFT+WIDE+ROOM,TOP-ROOM,-ROOM,-ROOM,WIDE+ROOM,TALL+ROOM);
    }
    private static double smooth(double t) {
        t=Math.clamp(t,0,1);
        return t*t*(3-2*t);
    }
    private static double hash(double v) {
        v=Math.sin(v*127.1+3.7)*43758.5453;
        return v-Math.floor(v);
    }

    /** The card of one theme, or only what is inside the circle around the button of the theme. */
    void draw(Matrix3x2f menu,Appearance look,double drop,double opacity,double circle) {
        if (letters==null) letters=new PaintedTexture("languages",SHEET_W,SHEET_H);
        letters.request("languages",LanguageCard::paint);
        var art=sheet;
        if (opacity<=0 || art==null || !letters.ready()) return;
        light=look.light();
        whole=opacity;
        count=0;
        int accent=look.visibleAccent(),ink=light?0x202129:0xeeeeee,quiet=light?0x555764:0xa5a5a5,bright=light?accent:Wings.mix(accent,0xffffff,.25);
        double seconds=System.nanoTime()*1e-9%4096;
        int language=HudSettings.language(),shown=over>=0?over:language;

        for (int i=0;i<art.loose.length;i++) {
            // They drift together and come back on the other side, so they never meet.
            double b=(i%3+.5)/3,seed=hash(i),room=W-150,step=room/art.loose.length;
            double x=130+(i*step+(seed-.5)*step*.6+seconds*9)%room;
            // They stay between the title and the greeting.
            double free=smooth((x-235)/110)*smooth((W-200-x)/110);
            double y=12+b*62+5*Math.sin(seconds*(.45+.3*seed)+seed*40),angle=.35*Math.sin(seconds*(.25+.2*seed)+seed*20);
            double dx=x-px,dy=y-py,far=Math.sqrt(dx*dx+dy*dy),close=near*smooth(1-far/170);
            x+=dx/Math.max(far,1)*close*34;
            y+=dy/Math.max(far,1)*close*26;
            // They are drawn into the language together with the letters of the page.
            double in=charge*(.35+.65*seed)*.55,cx=LEFT+trail,cy=TOP+TALL*.5;
            x+=(cx-x)*in*.5;
            y+=(cy-y)*in*.4;
            boolean own=i%COUNT==shown;
            double strength=((light?.13:.105)+(own?.30:0)+.34*close+.25*flash)*free;
            glyph(art.loose[i],x,y,.52+.34*hash(i+31)+.10*close,1,angle+charge*2.2*seed,color(own || close>.01?Wings.mix(quiet,bright,Math.clamp((own?.55:0)+close,0,1)):quiet,strength));
        }
        area(TROUGH,color(accent,1),px-LEFT,py-TOP,near);
        area(DROP,color(accent,1),lead,trail,Math.round(charge*63)+64*Math.round(Math.clamp(flash,0,1)*63));
        for (int i=0;i<COUNT;i++) {
            double x=LEFT+STEP*(i+.5),on=active[i],warm=Math.max(on,hover[i]);
            double beat=i==language?charge*.05*Math.sin(seconds*26)+.22*flash:0;
            // The cloth of a flag needs room for its waves.
            double size=33*(.94+.08*warm+beat),y=TOP+33-2*hover[i]*(1-on),left=.30*size,high=.32*size;
            put(FLAG,color(0xffffff,1),warm,Math.clamp(charge+flash,0,1.5),i,x-.75*size-left,y-.5*size-high,x-.75*size-left,y+.5*size+high,
                    x+.75*size+left,y+.5*size+high,x+.75*size+left,y-.5*size-high,-.30,-.32,1.80,1.32);
            glyph(art.names[i],x,TOP+67,1,1,0,color(Wings.mix(quiet,ink,warm),.80+.20*warm));
        }
        say(art,said,since,true,bright);
        say(art,was,since,false,bright);
        var pose=new Matrix3x2f(menu).translate(X,(float)(Y+drop));
        Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addGuiElement(new Layer(letters.setup(),pose,
                new ScreenRectangle(0,0,W,H).transformMaxBounds(pose),Arrays.copyOf(numbers,count*SIZE),Arrays.copyOf(codes,count*CODES),
                (int)(System.nanoTime()/976_562L&0xffff),(float)circle,(float)drop));
    }
    /** The greeting stands on the right of the title. Its letters turn over one after the other. */
    private void say(Sheet art,int word,double time,boolean comes,int ink) {
        if (word<0) return;
        var cells=art.greetings[word];
        double x=LEFT+WIDE-6-art.widths[word];
        for (int i=0;i<cells.length;i++) {
            double t=Math.clamp((time-(comes?.07:0)-i*LETTER)/FLIP,0,1),e=comes?1-Math.pow(1-t,3):t*t,there=comes?e:1-e;
            double lift=comes?16*(1-e)-5*Math.sin(Math.PI*smooth(t))*(1-t):-16*e;
            if (there>.004) glyph(cells[i],x+cells[i].w*.5-4,56+lift,1,.35+.65*there,0,color(ink,there*there));
            x+=cells[i].advance;
        }
    }

    private record Layer(TextureSetup textureSetup,Matrix3x2f pose,ScreenRectangle bounds,float[] numbers,int[] codes,int phase,float circle,float drop)
            implements GuiElementRenderState {
        @Override public RenderPipeline pipeline() { return PIPELINE; }
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public void buildVertices(VertexConsumer out) {
            for (int i=0,j=0;i<numbers.length;i+=SIZE,j+=CODES) {
                vertex(out,i,j,0,8,9);
                vertex(out,i,j,2,8,11);
                vertex(out,i,j,4,10,11);
                vertex(out,i,j,6,10,9);
            }
        }
        private void vertex(VertexConsumer out,int i,int j,int corner,int u,int v) {
            float x=numbers[i+corner],y=numbers[i+corner+1];
            boolean glyph=(codes[j+1]&15)==GLYPH;
            // A letter is cut at the edge of the card, so it carries its place there.
            int a=glyph?Math.round(x*8):codes[j+2]>>16,b=glyph?Math.round(y*8):(short)codes[j+2];
            out.addVertexWith2DPose(pose,x,y).setColor(codes[j]).setUv(numbers[i+u],numbers[i+v]).setUv1(codes[j+1],(short)phase).setUv2(a,b);
            if (circle>0) out.setUv3((X+x-Menu.THEME_X)/circle,(Y+drop+y-Menu.THEME_Y)/circle);
            else out.setUv3(0,0);
            out.setLineWidth(numbers[i+12]);
        }
    }
    void close() {
        if (letters!=null) letters.release();
        letters=null;
    }
}
