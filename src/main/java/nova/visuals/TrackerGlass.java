package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.Optional;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import org.lwjgl.system.MemoryStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import org.joml.Matrix3x2f;

/** Shared region-based scene blur for HUD glass and the menu wallpaper. */
public final class TrackerGlass {
    private static Layer horizontal,vertical;
    private static GpuBuffer kernelX,kernelY;
    private static int strength=-1;
    // One pixel that carries the outline to the shader, and the blurred scene together with it.
    private static GpuTexture edge;
    private static GpuTextureView edgeView;
    private static float outline=-1;
    private static TextureSetup glass;

    private static void outline() {
        float now=HudSettings.rim();
        if (edge==null) {
            edge=RenderSystem.getDevice().createTexture("Nova widget outline",GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_TEXTURE_BINDING,
                    GpuFormat.RGBA32_FLOAT,1,1,1,1);
            edgeView=RenderSystem.getDevice().createTextureView(edge);
            outline=-1;
        }
        if (glass==null) glass=TextureSetup.doubleTexture(vertical.view,vertical.setup.sampler0(),edgeView,
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        if (outline==now) return;
        outline=now;
        try (var stack=MemoryStack.stackPush()) {
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(edge,stack.calloc(16).putFloat(0,now),0,0,0,0,1,1);
        }
    }
    // Track each card separately so widgets far apart don't blur the area between them.
    private record Region(int left,int bottom,int right,int top) {}
    private static final java.util.ArrayList<Region> regions=new java.util.ArrayList<>(2);

    private static final class Layer {
        final GpuTexture scene;
        final GpuTextureView view;
        final TextureSetup setup;

        Layer(int width,int height) {
            var device=RenderSystem.getDevice();
            scene=device.createTexture("Nova widget blur",GpuTexture.USAGE_RENDER_ATTACHMENT|GpuTexture.USAGE_TEXTURE_BINDING,
                    GpuFormat.RGBA16_FLOAT,width,height,1,1);
            view=device.createTextureView(scene);
            setup=TextureSetup.singleTexture(view,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        }

        void close() {
            view.close();
            scene.close();
        }
    }

    private TrackerGlass() {}

    // Precompute normalized, paired Gaussian samples only when the setting changes.
    // X samples the scene directly at the midpoint of two pixels. Y samples the
    // half-resolution intermediate at its exact texel centres.
    private static GpuBuffer kernel(boolean x,int amount) {
        double sigma=Math.max(.35,amount*.17)/(x?1:2);
        int count=Math.min(26,(int)Math.ceil(sigma*1.5));
        double first=x?.5:1,center=x?0:1,total=center;
        try (var stack=MemoryStack.stackPush()) {
            var bytes=stack.calloc(27*16);
            for (int i=0;i<count;i++) {
                double d=first+2*i;
                double a=Math.exp(-d*d/(2*sigma*sigma));
                double b=Math.exp(-(d+1)*(d+1)/(2*sigma*sigma));
                double weight=a+b;
                total+=2*weight;
                bytes.putFloat(16+i*16,(float)(d+b/weight));
                bytes.putFloat(20+i*16,(float)weight);
            }
            bytes.putFloat(0,x?1:0).putFloat(4,x?0:1).putFloat(8,(float)(center/total)).putFloat(12,count);
            for (int i=0;i<count;i++) {
                int index=20+i*16;
                bytes.putFloat(index,(float)(bytes.getFloat(index)/total));
            }
            return RenderSystem.getDevice().createBuffer(()->"Nova blur weights",GpuBuffer.USAGE_UNIFORM,bytes);
        }
    }

    /** What capture has blurred last. */
    static GpuTextureView scene() { return vertical==null?null:vertical.view; }

    /** The scene behind a group of widgets that flow together, and the picture with their shapes. */
    static TextureSetup merged(GpuTextureView shapes) {
        return TextureSetup.doubleTexture(vertical.view,vertical.setup.sampler0(),shapes,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
    }

    // Only flare an edge that actually touches the viewport. The settings previews use
    // the same painters as the HUD, and chat can lift a bottom pin above its input field.
    static int touching(HudPiece piece,Matrix3x2f pose,float w,float h,float tab) {
        if (piece==null) return 0;
        boolean stack=piece==HudPiece.ARMOR || piece.id.startsWith("potion");
        int pins=piece.pins;
        if (pins==0 && !stack) return 0;
        if (piece==HudPiece.MEDIA && !MediaHud.docked()) pins&=~HudPiece.TOP;
        var window=Minecraft.getInstance().getWindow();
        float tolerance=1.1f/window.getGuiScale();
        int edges=0;
        if (Math.abs(pose.m20())<=tolerance) edges|=HudPiece.LEFT;
        if (Math.abs(pose.m20()+w*pose.m00()-window.getGuiScaledWidth())<=tolerance) edges|=HudPiece.RIGHT;
        if (Math.abs(pose.m21()-tab*pose.m11())<=tolerance) edges|=HudPiece.TOP;
        if (Math.abs(pose.m21()+h*pose.m11()-window.getGuiScaledHeight())<=tolerance) edges|=HudPiece.BOTTOM;
        return edges&(stack?HudPiece.LEFT|HudPiece.RIGHT:pins);
    }

    static void draw(Matrix3x2f pose,double lock,double visibility,boolean alone) {
        alone|=TargetCard.anchored;
        var merged=alone?null:HudMerge.take(HudPiece.ENEMY,pose,EnemyHud.WIDTH,EnemyHud.HEIGHT,19,visibility);
        if (merged!=null) {
            merged.tab=(float)(EnemyHud.TAG*lock)*pose.m00();
            return;
        }
        draw(pose,lock,visibility,0,-3,-37,363,115,-1,alone?0:touching(HudPiece.ENEMY,pose,360,112,(float)(EnemyHud.TAG*lock)));
    }

    static void minimap(Matrix3x2f pose,float alpha) {
        var merged=HudMerge.take(HudPiece.MAP,pose,Minimap.W,Minimap.W,15,alpha);
        if (merged!=null) {
            merged.tail=(Minimap.H-Minimap.W)*pose.m00();
            return;
        }
        // A bottom pin includes the coordinates so the glass reaches the bezel.
        int pins=touching(HudPiece.MAP,pose,Minimap.W,Minimap.H,0);
        int height=(pins&HudPiece.BOTTOM)!=0?Minimap.H:Minimap.W;
        draw(pose,0,alpha,12|16,-3,-3,Minimap.W+3,height+3,-1,pins);
    }

    /** The GUI rounds its width up. Fit the glass to the framebuffer before the rounded edge is rasterized. */
    static void fitSidebar(Matrix3x2f glass,int width,int scale,int framebufferWidth) {
        float room=framebufferWidth/(float)scale-glass.m20();
        if (room>0 && room<width*glass.m00()) glass.m00=room/width;
    }

    /** Normalized UVs leave both dimensions free for the native sidebar, even with wide resource-pack fonts. */
    static void scoreboard(Matrix3x2f pose,int w,int h,int radius,double visibility) {
        // Native white glyphs have no shadow. Keep dark glass for contrast in both menu themes.
        sheet(pose,w,h,radius,visibility,false);
    }
    /** Glass of any size, in the pixels of the game. */
    static void sheet(Matrix3x2f pose,int w,int h,int radius,double visibility,boolean light) {
        var mc=Minecraft.getInstance();
        var window=mc.getWindow();
        var place=new Matrix3x2f(pose);
        fitSidebar(place,w,window.getGuiScale(),window.getWidth());
        int parity=prepare(place,0,0,w,h);
        if (parity<0) return;
        outline();
        int pixels=Math.clamp(Math.round(radius*pose.m00()*window.getGuiScale()),0,255);
        int tint=((int)Math.round(visibility*255)<<24)|(pixels<<16)|((12|32|parity|(light?128:0))<<8)|strength;
        mc.gameRenderer.gameRenderState().guiRenderState.addGuiElement(new BlitRenderState(
                // One step of room on each side, so that the soft edge is not cut off between two pixels.
                TrackerPipelines.glass,glass,place,-1,-1,w+1,h+1,-1f/w,1+1f/w,-1f/h,1+1f/h,tint,null));
    }

    /** A rounded tile on glass that has been drawn in this frame. A chosen one has an outline. */
    static void tile(Matrix3x2f pose,int x,int y,int w,int h,boolean chosen,int color) {
        if (vertical==null) return;
        // One step of room on each side, so that the soft edge is never cut off.
        float v=chosen?2:0,du=1f/w,dv=1f/h;
        Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addGuiElement(new BlitRenderState(
                TrackerPipelines.tile,vertical.setup,new Matrix3x2f(pose),x-1,y-1,x+w+1,y+h+1,-du,1+du,v-dv,v+1+dv,color,null));
    }

    static void inventory(Matrix3x2f pose) {
        var place=whole(pose,InventoryHud.W,InventoryHud.H);
        if (HudMerge.take(HudPiece.INVENTORY,place,InventoryHud.W,InventoryHud.H,14,1)==null)
            draw(place,0,1,12,-3,-3,InventoryHud.W+3,InventoryHud.H+3,-1,touching(HudPiece.INVENTORY,place,InventoryHud.W,InventoryHud.H,0));
    }

    /** A stack that flows together with other widgets. */
    private static boolean stack(HudPiece piece,Matrix3x2f pose,boolean top,double docked,int count) {
        var merged=HudMerge.take(piece,pose,ArmorHud.W,ArmorHud.height(count),16,1);
        if (merged==null) return false;
        merged.top=top;
        merged.dock=docked;
        return true;
    }

    static void armor(Matrix3x2f pose,boolean top,double docked,int count) {
        if (stack(HudPiece.ARMOR,pose,top,docked,count)) return;
        // Bits 4 and 5 carry the number of extra rows in the glass silhouette.
        int shape=(top?8:4)|((count-1)<<4);
        draw(pose,docked,1,shape,-20,-3,ArmorHud.W+20,ArmorHud.height(count)+3,-1,touching(HudPiece.ARMOR,pose,ArmorHud.W,ArmorHud.height(count),0));
    }

    static void potions(HudPiece piece,Matrix3x2f pose,boolean top,double docked,int count) {
        if (stack(piece,pose,top,docked,count)) return;
        // Bit 6 selects the variable-length stack. Blue carries its row count
        // and whether the background has been blurred.
        draw(pose,docked,1,64|(top?8:4),-20,-3,ArmorHud.W+20,ArmorHud.height(count)+3,-1,touching(piece,pose,ArmorHud.W,ArmorHud.height(count),0));
    }

    /** A free card of any width. The sizes are shared with tracker_glass.fsh. */
    enum Card {
        TAG(40,2), TOAST(NotificationsHud.CARD_H,2), BAR(WatermarkHud.H,4);
        final int height,step;
        Card(int height,int step) { this.height=height; this.step=step; }
        /** Red carries the width in whole steps. */
        int fit(int width) { return Math.clamp((width+step-1)/step*step,44,255*step); }
    }
    static void card(Matrix3x2f pose,Card card,int width,double visibility) { card(pose,card,card==Card.BAR?HudPiece.WATERMARK:card==Card.TOAST?HudPiece.TOASTS:null,width,visibility); }
    /** The piece can flow together with others. Null for a card that belongs to no widget. */
    static void card(Matrix3x2f pose,Card card,HudPiece piece,int width,double visibility) {
        // Bit 6 with shape 0 selects a free card. Bits 4 and 5 carry its kind.
        int w=card.fit(width);
        // A tag follows a moving player and a card on its way moves smoothly. What stands still has a sharp, even outline.
        var place=card==Card.TAG || visibility<1?pose:whole(pose,w,card.height);
        if (piece!=null && HudMerge.take(piece,place,w,card.height,15,visibility)!=null) return;
        draw(place,w/(255.0*card.step),visibility,64|card.ordinal()<<4,-3,-3,w+3,card.height+3,-1,touching(piece,place,w,card.height,0));
    }

    /** The card of the music, which changes its size. Blue carries the height above 40 and whether the scene is blurred. */
    static void media(Matrix3x2f pose,int width,int height,boolean notch,boolean still,double visibility) {
        int w=Math.clamp((width+1)/2*2,44,510),h=Math.clamp(height,40,167);
        var place=still?whole(pose,w,h):pose;
        var merged=HudMerge.take(HudPiece.MEDIA,place,w,h,(float)(15+6*Math.clamp((h-44)/72.,0,1)),visibility);
        if (merged!=null) {
            merged.top=notch;
            merged.dock=notch?1:0;
            return;
        }
        int pins=touching(HudPiece.MEDIA,place,w,h,0);
        if (notch) pins|=HudPiece.TOP;
        draw(place,w/510.,visibility,64|3<<4,-3,notch?0:-3,w+3,h+3,h-40+(HudSettings.blur()>0?128:0),pins);
    }

    /** Puts all four sides on whole pixels. Between two pixels one side would look thicker than the other. */
    private static Matrix3x2f whole(Matrix3x2f pose,float w,float h) {
        float unit=Minecraft.getInstance().getWindow().getGuiScale();
        float x=Math.round(pose.m20()*unit)/unit,y=Math.round(pose.m21()*unit)/unit;
        float right=Math.round((pose.m20()+w*pose.m00())*unit)/unit,bottom=Math.round((pose.m21()+h*pose.m11())*unit)/unit;
        return new Matrix3x2f((right-x)/w,0,0,(bottom-y)/h,x,y);
    }

    static TextureSetup menu(Matrix3x2f pose,TextureSetup shell) {
        // Only the wallpaper below the header needs a blurred scene.
        if (prepare(pose,Menu.SIDE,115,2135,1384)<0) return shell;
        return menuSetup(shell);
    }

    // A theme reveal reuses the same capture for both palettes.
    static TextureSetup menuSetup(TextureSetup shell) {
        if (vertical==null) return shell;
        return TextureSetup.doubleTexture(shell.texure0(),shell.sampler0(),vertical.view,vertical.setup.sampler0());
    }

    // Shell RGB is normally white. Carry the exact percentage in red and keep
    // alpha independent for the opening animation and theme reveal.
    static int menuColor(TextureSetup setup,int color) {
        return setup.texure1()==null?color:(color&0xff00ffff)|(HudSettings.menuOpacity()<<16);
    }

    static RenderPipeline menuPipeline(TextureSetup setup) {
        return setup.texure1()==null ? RenderPipelines.GUI_TEXTURED : TrackerPipelines.menuGlass;
    }

    static int prepare(Matrix3x2f pose,int x0,int y0,int x1,int y1) {
        var mc=Minecraft.getInstance();
        var renderer=mc.gameRenderer;
        var source=renderer.mainRenderTarget().getColorTexture();
        if (source==null || source.isClosed()) return -1;
        int w=source.getWidth(0),h=source.getHeight(0);
        int amount=HudSettings.blur();
        int width=amount==0?1:(w+1)/2,height=amount==0?1:(h+1)/2;
        if (vertical==null || vertical.scene.getWidth(0)!=width || vertical.scene.getHeight(0)!=height || strength!=amount) {
            release();
            strength=amount;
            vertical=new Layer(width,height);
            if (amount>0) {
                horizontal=new Layer(width,height);
                kernelX=kernel(true,amount);
                kernelY=kernel(false,amount);
            }
        }
        if (amount>0) {
            // Scissor in framebuffer coordinates. Include a small margin for bilinear sampling.
            double unit=mc.getWindow().getGuiScale()*.5;
            int l=Math.max(0,(int)Math.floor((pose.m20()+x0*pose.m00())*unit)-3);
            int r=Math.min(width,(int)Math.ceil((pose.m20()+x1*pose.m00())*unit)+3);
            int b=Math.max(0,height-(int)Math.ceil((pose.m21()+y1*pose.m11())*unit)-3);
            int t=Math.min(height,height-(int)Math.floor((pose.m21()+y0*pose.m11())*unit)+3);
            if (pose.m10()!=0 || pose.m01()!=0) {
                // A turned target card also needs the two corners outside the axis-aligned diagonal.
                float ax=pose.m00(),ay=pose.m01(),bx=pose.m10(),by=pose.m11();
                double cx=pose.m20()+((x0+x1)*ax+(y0+y1)*bx)*.5,cy=pose.m21()+((x0+x1)*ay+(y0+y1)*by)*.5;
                double rx=(Math.abs(ax)*(x1-x0)+Math.abs(bx)*(y1-y0))*.5,ry=(Math.abs(ay)*(x1-x0)+Math.abs(by)*(y1-y0))*.5;
                l=Math.max(0,(int)Math.floor((cx-rx)*unit)-3);
                r=Math.min(width,(int)Math.ceil((cx+rx)*unit)+3);
                b=Math.max(0,height-(int)Math.ceil((cy+ry)*unit)-3);
                t=Math.min(height,height-(int)Math.floor((cy-ry)*unit)+3);
            }
            if (r>l && t>b) regions.add(new Region(l,b,r,t));
        }
        return (w&1)+2*(h&1);
    }

    private static void draw(Matrix3x2f pose,double lock,double visibility,int shape,int x0,int y0,int x1,int y1,int extra,int pins) {
        // UVs are local coordinates. Shift their origin by one page per pinned axis
        // to carry the two edge directions without another texture or draw call.
        int baseHeight=y1-3;
        int u=(pins&HudPiece.LEFT)!=0?-4096:(pins&HudPiece.RIGHT)!=0?4096:0;
        // Potion stacks can reach 127 rows of 54 units.
        int v=(pins&HudPiece.TOP)!=0?-16384:(pins&HudPiece.BOTTOM)!=0?16384:0;
        if (v!=0) { x0-=22; x1+=22; }
        if (u!=0) { y0-=22; y1+=22; }
        int padding=prepare(pose,x0,y0,x1,y1);
        if (padding<0) return;
        outline();
        int amount=strength;
        var renderer=Minecraft.getInstance().gameRenderer;
        int blue=extra>=0?extra:(shape&64)==0 || (shape&12)==0?amount:Math.min(127,(baseHeight-2*ArmorHud.PADDING)/ArmorHud.ROW_HEIGHT)*2+(amount>0?1:0);
        int tint=((int)Math.round(visibility*255)<<24) | ((int)Math.round(lock*255)<<16)
                | ((shape+padding+(HudSettings.style().light()?128:0))<<8) | blue;
        renderer.gameRenderState().guiRenderState.addGuiElement(new BlitRenderState(
                TrackerPipelines.glass,glass,new Matrix3x2f(pose),x0,y0,x1,y1,x0+u,x1+u,y0+v,y1+v,tint,null));
    }

    // Render after the world and before the HUD so labels and equipment stay sharp.
    public static void capture() {
        if (regions.isEmpty()) return;
        try { blurRegions(); }
        finally { regions.clear(); }
    }

    private static void blurRegions() {
        var target=Minecraft.getInstance().gameRenderer.mainRenderTarget();
        var pipeline=RenderSystem.getCompiledPipelineNullable(TrackerPipelines.blur);
        var input=target.getColorTextureView();
        if (pipeline==null || input==null) return;
        var encoder=RenderSystem.getDevice().createCommandEncoder();
        for (int i=0;i<2;i++) {
            var output=i==0?horizontal.view:vertical.view;
            int margin=i==0?(int)Math.ceil(strength*.255)+4:0;
            try (var pass=encoder.createRenderPass(()->"Nova widget blur",output,Optional.empty())) {
                pass.setPipeline(pipeline);
                pass.setUniform("InSampler",input,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                pass.setUniform("NovaBlur",i==0?kernelX:kernelY);
                for (int n=0;n<regions.size();n++) {
                    Region region=regions.get(n);
                    int lo=Math.max(0,region.bottom-margin);
                    int hi=Math.min(output.getHeight(0),region.top+margin);
                    pass.enableScissor(region.left,lo,region.right-region.left,hi-lo);
                    pass.draw(3,1,0,0);
                }
            }
            input=output;
        }
    }

    public static void release() {
        regions.clear();
        if (horizontal!=null) horizontal.close();
        if (vertical!=null) vertical.close();
        if (kernelX!=null) kernelX.close();
        if (kernelY!=null) kernelY.close();
        if (edgeView!=null) edgeView.close();
        if (edge!=null) edge.close();
        edge=null;
        edgeView=null;
        glass=null;
        horizontal=vertical=null;
        kernelX=kernelY=null;
        strength=-1;
    }
}
