package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;
import org.lwjgl.system.MemoryUtil;

/**
 * Attached widgets flow together into one piece of glass, see HudLinks. Every widget of such a group only says where its
 * card is. When all have been drawn, the outline of the whole group is put together: the cards, the necks between them and
 * round corners where one card is wider than the other or where only their corners meet. merged_glass.fsh draws it at once.
 */
final class HudMerge {
    private HudMerge() {}

    /** The card of one widget in this frame, in pixels of the GUI. */
    static final class Body {
        private final HudPiece piece;
        private Group group;
        private int wanted=-1,drawn=-1;
        // Left, top, right, bottom.
        private final float[] card=new float[4];
        // Round corners: top left, top right, bottom right, bottom left.
        private final float[] corners=new float[4];
        private float radius,zoom;
        private int pins;
        private double seen;
        /** Below the card of the map stand its coordinates, above the card of the enemy its tab. */
        float tail,tab;
        /** How much a stack sticks to the upper or lower edge of the screen. */
        double dock;
        boolean top;
        private double covered,raised;
        /** How much of the room below the card is glass now. */
        double covered() { return covered; }

        Body(HudPiece piece) { this.piece=piece; }
        /** Whether it is a part of a larger piece of glass now. */
        boolean joined() { return wanted==frame; }

        private void put(float l,float t,float r,float b,float corner,float scale,double opacity) {
            card[0]=l; card[1]=t; card[2]=r; card[3]=b;
            radius=corner;
            zoom=scale;
            seen=opacity;
            tail=tab=0;
            dock=0;
            pins=0;
        }
    }

    /** Two cards side by side. The first one is above or on the left. */
    private record Joint(Body first,Body second,boolean upright,double amount) {}

    // Every group has a row of the picture with its shapes.
    private static final int WIDTH=256,ROWS=8,TEXELS=3,MOST=WIDTH/TEXELS-1;

    private static final class Group {
        final int row;
        final ArrayList<Body> bodies=new ArrayList<>();
        final ArrayList<Joint> joints=new ArrayList<>();
        Glass glass;
        int parity;
        private float[] shapes=new float[WIDTH*4],uploaded=new float[WIDTH*4];
        private int count;
        private float l,t,r,b;

        Group(int row) { this.row=row; }

        void clear() {
            bodies.clear();
            joints.clear();
            glass=null;
        }
        private void begin() {
            count=0;
            l=t=Float.MAX_VALUE;
            r=b=-Float.MAX_VALUE;
        }
        private void add(float kind,double weight,float a,float b,float c,float d,float e,float f,float g,float h) {
            if (count==MOST) return;
            int at=(++count*TEXELS)*4;
            shapes[at]=a; shapes[at+1]=b; shapes[at+2]=c; shapes[at+3]=d;
            shapes[at+4]=e; shapes[at+5]=f; shapes[at+6]=g; shapes[at+7]=h;
            shapes[at+8]=kind; shapes[at+9]=(float)weight; shapes[at+10]=shapes[at+11]=0;
        }
        private void box(double weight,float left,float top,float right,float bottom,float unit,float tl,float tr,float br,float bl) {
            l=Math.min(l,left); t=Math.min(t,top); r=Math.max(r,right); b=Math.max(b,bottom);
            add(0,weight,left/unit,top/unit,right/unit,bottom/unit,tl/unit,tr/unit,br/unit,bl/unit);
        }
        /** Fills the corner between two edges of the same card. */
        private void fillet(double weight,float x,float y,double sx,double sy,double size,float unit) {
            fillet(weight,x,y,sx,sy,size,7*unit,7*unit,10*unit,unit);
        }
        /**
         * Fills the corner between two edges with a round one. The two sizes also give the direction. So that no line stays,
         * it reaches a little over both edges, and as far as the last number over the corner itself.
         */
        private void fillet(double weight,float x,float y,double sx,double sy,double size,double reachX,double reachY,double deep,float unit) {
            if (size<.05*unit) return;
            l=Math.min(l,x-(float)size); t=Math.min(t,y-(float)size); r=Math.max(r,x+(float)size); b=Math.max(b,y+(float)size);
            add(1,weight,x/unit,y/unit,(float)(sx*size/unit),(float)(sy*size/unit),
                    (float)(reachX/unit),(float)(reachY/unit),(float)(deep/unit),0);
        }

        /** Puts the outline together. The unit is the size of one step on a card. */
        void solve(float unit) {
            begin();
            for (int i=0;i<bodies.size();i++) {
                var one=bodies.get(i);
                Arrays.fill(one.corners,one.radius);
                one.covered=one.raised=0;
            }
            for (int i=0;i<joints.size();i++) {
                var joint=joints.get(i);
                if (!present(joint)) continue;
                double grows=smooth(joint.amount/.5)*near(joint,unit);
                joint.first.covered=Math.max(joint.first.covered,grows);
                joint.second.covered=Math.max(joint.second.covered,grows);
                if (joint.upright) joint.second.raised=Math.max(joint.second.raised,grows);
                else {
                    raise(joint.first,joint.second,grows);
                    raise(joint.second,joint.first,grows);
                }
            }
            for (int i=0;i<bodies.size();i++) {
                var one=bodies.get(i);
                if (one.drawn!=frame) continue;
                if ((one.pins&HudPiece.BOTTOM)!=0) one.covered=1;
                if ((one.pins&HudPiece.TOP)!=0) one.raised=1;
                one.card[3]+=one.tail*(float)one.covered;
                one.card[1]-=one.tab*(float)one.raised;
            }
            for (int i=0;i<joints.size();i++) if (present(joints.get(i))) join(joints.get(i),unit);
            for (int i=0;i<bodies.size();i++) if (bodies.get(i).drawn==frame) card(bodies.get(i),unit);
        }
        /** Beside a card that is higher, the tab would stand in a narrow slot. */
        private static void raise(Body body,Body beside,double grows) {
            if (body.tab>0) body.raised=Math.max(body.raised,grows*smooth((body.card[1]-beside.card[1])/body.tab));
        }
        private boolean present(Joint joint) { return joint.first.drawn==frame && joint.second.drawn==frame; }
        private double gap(Joint joint) {
            return joint.upright?joint.second.card[1]-joint.second.tab-joint.first.card[3]-joint.first.tail:joint.second.card[0]-joint.first.card[2];
        }
        /** Cards that come closer reach for each other, and lose each other when they are apart. */
        private double near(Joint joint,float unit) { return near(gap(joint)/unit); }
        /** A card that is pulled over the other one, to its opposite side, has no seam there any more. */
        private static double near(double gap) { return gap<0?1-smooth((-gap-2)/7):1-smooth((gap-5)/24); }

        private void join(Joint joint,float unit) {
            Body a=joint.first,b=joint.second;
            boolean up=joint.upright;
            // Along the common side, and from one card to the other.
            int along=up?0:1,across=1-along;
            float edgeA=a.card[across+2],edgeB=b.card[across],gap=Math.max(0,edgeB-edgeA);
            double grown=smooth((joint.amount-.2)/.8)*near((edgeB-edgeA)/unit),weight=Math.min(a.seen,b.seen);
            if (grown<=0) return;
            float lo=Math.max(a.card[along],b.card[along]),hi=Math.min(a.card[along+2],b.card[along+2]),overlap=hi-lo;
            if (overlap<-2*unit) return;
            // Two corners reach for each other only when they almost touch: a bridge between them would be a crooked thread.
            grown*=1-smooth((gap/unit-.3)/1.7)*(1-Math.clamp(overlap/(26*unit),0,1));
            if (grown<=0) return;
            if (overlap<0) lo=hi=(lo+hi)*.5f;
            float middle=(lo+hi)*.5f,half=(hi-lo)*.5f*(float)grown;
            float thickA=a.card[across+2]-a.card[across],thickB=b.card[across+2]-b.card[across];
            if (half>.25f) {
                // It reaches into both cards, so that no line stays between them.
                float from=edgeA-Math.min(9*unit,thickA*.4f),to=Math.max(edgeA,edgeB)+Math.min(9*unit,thickB*.4f);
                if (up) box(weight,middle-half,from,middle+half,to,unit,0,0,0,0);
                else box(weight,from,middle-half,to,middle+half,unit,0,0,0,0);
            }
            // Where only the corners meet, the round ones are larger, or the glass between them would be too thin.
            double round=(17+13*(1-Math.clamp(overlap/(70*unit),0,1)))*unit;
            for (int i=0;i<2;i++) {
                int end=i*2-1;
                float limit=i==0?lo:hi;
                double overA=i==0?limit-a.card[along]:a.card[along+2]-limit,overB=i==0?limit-b.card[along]:b.card[along+2]-limit;
                corner(a,true,up,end,overA,round,grown);
                corner(b,false,up,end,overB,round,grown);
                double cut=(hi-lo)*.5-half;
                freeA[i]=Math.max(0,overA)+cut;
                freeB[i]=Math.max(0,overB)+cut;
                sizeA[i]=size(a,freeA[i],round,grown,gap,freeB[i],thickB);
                sizeB[i]=size(b,freeB[i],round,grown,gap,freeA[i],thickA);
            }
            for (int i=0;i<2;i++) {
                int end=i*2-1;
                float place=middle+end*half;
                // Behind a fillet lie the neck and the other card. Where only the corners meet, there is just the opposite fillet.
                double sideA=Math.min(7*unit,2*half+.3*sizeB[1-i]),sideB=Math.min(7*unit,2*half+.3*sizeA[1-i]);
                double deepA=Math.min(10*unit,1.4*half+.7*freeA[1-i]+.25*sizeB[1-i]),deepB=Math.min(10*unit,1.4*half+.7*freeB[1-i]+.25*sizeA[1-i]);
                double over=7*unit;
                if (up) {
                    fillet(weight,place,edgeA,end,1,sizeA[i],sideA,over,deepA,unit);
                    fillet(weight,place,edgeB,end,-1,sizeB[i],sideB,over,deepB,unit);
                } else {
                    fillet(weight,edgeA,place,1,end,sizeA[i],over,sideA,deepA,unit);
                    fillet(weight,edgeB,place,-1,end,sizeB[i],over,sideB,deepB,unit);
                }
            }
        }
        // Of both ends of the seam that is being closed.
        private final double[] freeA=new double[2],freeB=new double[2],sizeA=new double[2],sizeB=new double[2];

        /** A step between two edges is shared: one half bends outwards, the other one inwards. */
        private static double size(Body body,double free,double round,double grown,double gap,double other,double thick) {
            double size=Math.min(Math.min(round,free*round/(body.radius+round)),thick*.46)*grown;
            // While both edges go on, the round corners share the room between them.
            return other>.5 && gap>.5?Math.min(size,gap*.5+(size-gap*.5)*grown):size;
        }
        private static void corner(Body body,boolean first,boolean up,int end,double over,double round,double grown) {
            int i=up?first?end<0?3:2:end<0?0:1:first?end<0?1:2:end<0?0:3;
            double left=Math.min(body.radius,over*body.radius/(body.radius+round));
            body.corners[i]=(float)Math.min(body.corners[i],body.radius+(left-body.radius)*grown);
        }

        private void card(Body one,float unit) {
            float[] c=one.card,k=one.corners;
            if ((one.pins&(HudPiece.TOP|HudPiece.BOTTOM))!=0) {
                one.top=(one.pins&HudPiece.TOP)!=0;
                one.dock=1;
            }
            float round=one.radius*(float)one.dock;
            if (one.dock>0) {
                // The end at the edge of the screen flares out.
                float edge=one.top?c[1]:c[3];
                for (int i=one.top?0:2;i<(one.top?2:4);i++) k[i]=Math.min(k[i],one.radius-round);
                fillet(one.seen,c[0],edge,-1,one.top?1:-1,round,unit);
                fillet(one.seen,c[2],edge,1,one.top?1:-1,round,unit);
            }
            if ((one.pins&(HudPiece.LEFT|HudPiece.RIGHT))!=0) {
                boolean left=(one.pins&HudPiece.LEFT)!=0;
                float edge=left?c[0]:c[2];
                k[left?0:1]=k[left?3:2]=0;
                fillet(one.seen,edge,c[1],left?1:-1,-1,one.radius,unit);
                fillet(one.seen,edge,c[3],left?1:-1,1,one.radius,unit);
            }
            // Keep the outside rim offscreen, including at a corner pin.
            float bleed=3*unit;
            box(one.seen,c[0]-((one.pins&HudPiece.LEFT)!=0?bleed:0),c[1]-((one.pins&HudPiece.TOP)!=0?bleed:0),
                    c[2]+((one.pins&HudPiece.RIGHT)!=0?bleed:0),c[3]+((one.pins&HudPiece.BOTTOM)!=0?bleed:0),
                    unit,k[0],k[1],k[2],k[3]);
            float tab=one.tab*(1-(float)one.raised);
            if (tab<=.05f) return;
            // As in tracker_glass.fsh.
            float left=c[0]+12*one.zoom,right=c[0]+122*one.zoom,round2=10*one.zoom;
            box(one.seen,left,c[1]-tab,right,c[1]+20*one.zoom,unit,round2,round2,0,0);
            double small=Math.min(6*one.zoom,tab*.5);
            fillet(one.seen,left,c[1],-1,-1,small,unit);
            fillet(one.seen,right,c[1],1,-1,small,unit);
        }

        void upload(float unit) {
            var window=Minecraft.getInstance().getWindow();
            shapes[0]=t/unit;
            shapes[1]=(b-t)/unit;
            shapes[2]=1/(unit*window.getGuiScale());
            shapes[3]=HudSettings.rim();
            int used=(count+1)*TEXELS*4;
            if (Arrays.equals(shapes,0,used,uploaded,0,used)) return;
            System.arraycopy(shapes,0,uploaded,0,used);
            bytes.clear();
            bytes.asFloatBuffer().put(shapes);
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture,bytes,0,0,0,row,WIDTH,1);
        }
    }

    private static double smooth(double t) {
        t=Math.clamp(t,0,1);
        return t*t*(3-2*t);
    }

    private static final Group[] groups=new Group[ROWS];
    private static int used,frame,width,height;
    private static GpuTexture texture;
    private static GpuTextureView view;
    private static ByteBuffer bytes;

    /** Before the widgets of a frame are drawn, when they have their places. */
    static void begin(int w,int h) {
        frame++;
        for (int i=0;i<used;i++) groups[i].clear();
        used=0;
        width=w;
        height=h;
        if (!HudLinks.merging()) return;
        // There a widget stands alone.
        var screen=Minecraft.getInstance().gui.screen();
        if (screen instanceof NovaScreen || screen instanceof EnemyEditor) return;
        HudLinks.merge(HudMerge::connect);
    }
    private static void connect(HudLinks.Link link) {
        var parent=HudPiece.shown(link.parent);
        var child=parent==null?null:HudPiece.shown(link.child);
        if (child==null) return;
        Body a=parent.glass,b=child.glass;
        Group one=a.wanted==frame?a.group:null,two=b.wanted==frame?b.group:null;
        if (one==null && two==null) {
            if (used==ROWS) return;
            one=open();
        } else if (one==null) one=two;
        else if (two!=null && one!=two) {
            // The link closes the ring between two groups. The first one takes over everything.
            for (var body:two.bodies) {
                body.group=one;
                one.bodies.add(body);
            }
            one.joints.addAll(two.joints);
            two.bodies.clear();
            two.joints.clear();
        }
        enter(a,one);
        enter(b,one);
        boolean before=link.now==HudLinks.Side.ABOVE || link.now==HudLinks.Side.LEFT;
        one.joints.add(new Joint(before?b:a,before?a:b,link.now.upright(),link.merged));
    }
    private static Group open() {
        if (groups[used]==null) groups[used]=new Group(used);
        return groups[used++];
    }
    private static void enter(Body body,Group group) {
        if (body.wanted==frame) return;
        body.wanted=frame;
        body.group=group;
        group.bodies.add(body);
    }

    /** A widget of a group leaves its glass to the group and gets its card back. Everyone else gets null. */
    static Body take(HudPiece piece,Matrix3x2f pose,float w,float h,float radius,double seen) {
        var body=piece.glass;
        if (body.wanted!=frame) return null;
        float zoom=pose.m00();
        body.put(pose.m20(),pose.m21(),pose.m20()+w*zoom,pose.m21()+h*pose.m11(),radius*zoom,zoom,seen);
        body.pins=TrackerGlass.touching(piece,pose,w,piece==HudPiece.MAP?Minimap.H:h,piece==HudPiece.ENEMY?EnemyHud.tab():0);
        body.drawn=frame;
        // Its own blurred part of the scene, with the room for the necks.
        int parity=TrackerGlass.prepare(pose,-28,-46,(int)w+28,(int)h+46);
        var group=body.group;
        if (group.glass!=null || parity<0) return body;
        group.parity=parity;
        float l=Float.MAX_VALUE,t=l,r=-l,b=-l;
        for (int i=0;i<group.bodies.size();i++) {
            var one=group.bodies.get(i).piece;
            float x=one.x(width,height),y=one.y(width,height),halfW=one.wide(width,height)*.5f+30,halfH=one.high(width,height)*.5f+30;
            l=Math.min(l,x-halfW); r=Math.max(r,x+halfW); t=Math.min(t,y-halfH); b=Math.max(b,y+halfH);
        }
        show(group,l,t,r,b);
        return body;
    }
    /** Under everything that the widgets draw from now on. Its shapes come later in the same frame, see finish. */
    private static void show(Group group,float l,float t,float r,float b) {
        if (texture==null) create();
        group.glass=new Glass(TrackerGlass.merged(view),new ScreenRectangle((int)l,(int)t,(int)Math.ceil(r-l),(int)Math.ceil(b-t)));
        Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addGuiElement(group.glass);
    }
    private static void create() {
        var device=RenderSystem.getDevice();
        texture=device.createTexture("Nova merged widgets",GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_TEXTURE_BINDING,
                GpuFormat.RGBA32_FLOAT,WIDTH,ROWS,1,1);
        view=device.createTextureView(texture);
        bytes=MemoryUtil.memAlloc(WIDTH*16);
        for (var group:groups) if (group!=null) Arrays.fill(group.uploaded,Float.NaN);
    }

    /** Everything has been extracted and nothing has been drawn yet. */
    static void finish() {
        for (int i=0;i<used;i++) if (groups[i].glass!=null) finish(groups[i],EnemyHud.unit(width,height),HudSettings.style().light(),1);
        if (demo.group.glass!=null) {
            finish(demo.group,demo.unit,demo.light,demo.opacity);
            demo.group.clear();
        }
    }
    private static void finish(Group group,float unit,boolean light,double opacity) {
        group.solve(unit);
        group.upload(unit);
        group.glass.put(group,unit,light,opacity);
        group.glass=null;
    }

    static void release() {
        for (int i=0;i<used;i++) groups[i].clear();
        used=0;
        demo.group.clear();
        demo.group.uploaded[0]=Float.NaN;
        if (view!=null) view.close();
        if (texture!=null) texture.close();
        if (bytes!=null) MemoryUtil.memFree(bytes);
        view=null;
        texture=null;
        bytes=null;
    }

    /** The outline of a group. It is put in while the frame is still being made. */
    private static final class Glass implements GuiElementRenderState {
        private final TextureSetup setup;
        private final ScreenRectangle bounds;
        private float l,t,r,b,unit;
        private int color;

        Glass(TextureSetup setup,ScreenRectangle bounds) {
            this.setup=setup;
            this.bounds=bounds;
        }
        void put(Group group,float unit,boolean light,double opacity) {
            this.unit=unit;
            l=group.l-1; t=group.t-1; r=group.r+1; b=group.b+1;
            color=group.count==0?0:(int)Math.round(255*opacity)<<24|group.row<<16|group.count<<8|group.parity+(light?4:0)+(HudSettings.blur()>0?8:0);
        }
        @Override public RenderPipeline pipeline() { return TrackerPipelines.merged; }
        @Override public TextureSetup textureSetup() { return setup; }
        @Override public ScreenRectangle bounds() { return bounds; }
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public void buildVertices(VertexConsumer out) {
            if (color>>>24==0) return;
            vertex(out,l,t);
            vertex(out,l,b);
            vertex(out,r,b);
            vertex(out,r,t);
        }
        private void vertex(VertexConsumer out,float x,float y) {
            out.addVertexWith2DPose(STILL,x,y).setUv(x/unit,y/unit).setColor(color);
        }
    }
    private static final Matrix3x2f STILL=new Matrix3x2f();

    // Three small cards show what the settings of the widgets do, in their window.

    private static final class Demo {
        // The menu is drawn instead of the HUD, so this row is free.
        final Group group=new Group(ROWS-1);
        final Body[] cards={new Body(null),new Body(null),new Body(null)};
        float unit;
        boolean light;
        double opacity;
        Demo() { group.uploaded[0]=Float.NaN; }
    }
    private static final Demo demo=new Demo();
    /** The places of the three cards in units of the menu: left, top, width, height. Together they have no gaps. */
    private static final float[][] CARDS={{0,0,124,124},{124,0,300,72},{124,72,176,52}};
    static final int DEMO_W=448,DEMO_H=136;

    /** Where a card of the example stands when this much of the gaps is closed. */
    static float demoX(int i,double close) { return CARDS[i][0]+(i==0?0:(float)(12*(1-close))); }
    static float demoY(int i,double close) { return CARDS[i][1]+(i<2?0:(float)(12*(1-close))); }
    static float demoW(int i) { return CARDS[i][2]; }
    static float demoH(int i) { return CARDS[i][3]; }

    /** The pose begins at the corner of the first card. */
    static void demo(Matrix3x2f pose,double amount,double opacity,boolean light) {
        if (opacity<=0) return;
        int parity=TrackerGlass.prepare(pose,-6,-6,DEMO_W,DEMO_H);
        if (parity<0) return;
        var group=demo.group;
        group.clear();
        group.parity=parity;
        float unit=demo.unit=pose.m00();
        demo.light=light;
        demo.opacity=opacity;
        double close=HudLinks.closes(amount);
        for (int i=0;i<demo.cards.length;i++) {
            var body=demo.cards[i];
            float x=pose.m20()+demoX(i,close)*unit,y=pose.m21()+demoY(i,close)*unit;
            body.put(x,y,x+demoW(i)*unit,y+demoH(i)*unit,17*unit,unit,1);
            body.drawn=frame;
            group.bodies.add(body);
        }
        group.joints.add(new Joint(demo.cards[0],demo.cards[1],false,amount));
        group.joints.add(new Joint(demo.cards[1],demo.cards[2],true,amount));
        group.joints.add(new Joint(demo.cards[0],demo.cards[2],false,amount));
        show(group,pose.m20()-4,pose.m21()-4,pose.m20()+DEMO_W*unit+4,pose.m21()+DEMO_H*unit+4);
    }
}
