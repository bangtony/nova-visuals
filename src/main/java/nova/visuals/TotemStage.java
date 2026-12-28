package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Vector3f;

/** Draws the page of TotemStudio: the pavilion of TotemGrove, the totems in it, and the canvas on its easel. */
final class TotemStage extends HallStage {
    private static final RenderPipeline PLATE=pixels(GROVE,"PLATE","plate",false,false,WRITES,PLAIN),MOTES=pixels(GROVE,"MOTES","motes",false,false,SEEN,LAID);
    static void register() {}
    private static final int DUST=40,PLUS=CELLS-1,CANVAS=CELLS-2;
    /** The way to the moon, a little higher than it stands in the sky. Repeated in voxel.fsh. */
    private static final Vector3f MOON=new Vector3f(.38f,.50f,-.78f).normalize(),DISC=new Vector3f(.1900f,.0800f,-.9785f).normalize(),NONE=new Vector3f();

    private static TotemStage scene;
    static net.minecraft.client.gui.render.TextureSetup picture() { return scene==null?null:scene.texture; }
    static boolean lit() { return scene!=null && scene.shown>.04; }
    private final int[] cell=new int[Totems.PIXELS];
    private TotemStudio studio;
    private TotemCanvas shownCanvas;
    private boolean plus;

    private TotemStage(int width,int height) { super("Nova totems",GROVE,TotemGrove.PLACE,width,height); }

    /** The scene itself is drawn before the GUI of this frame. The circle is in the units of the page, and 0 while no theme changes. */
    static void submit(GuiGraphicsExtractor g,TotemStudio studio,int alpha,PageMotion.Shell shell,double x,double y,double width,double height,double radius,double over,
                       boolean light,boolean next,double circleX,double circleY,double circleR) {
        if (alpha<=0) return;
        var size=size(g.pose());
        if (scene!=null && (scene.width!=size[0] || scene.height!=size[1])) release();
        if (scene==null) scene=new TotemStage(size[0],size[1]);
        scene.studio=studio;
        scene.circle(light,next,circleX,circleY,circleR);
        StudioRenderer.show(g,scene.texture,alpha,shell,x,y,width,height,radius,over);
    }
    static void renderPending() {
        if (scene==null) return;
        if (scene.studio==null) {
            if (System.nanoTime()-scene.lastUse>KEEP) release();
            return;
        }
        var studio=scene.studio;
        scene.studio=null;
        scene.render(studio);
    }
    static void release() {
        if (scene!=null) scene.close();
        scene=null;
    }

    private int cell(Totems.Totem t) {
        if (t!=null) return cell(t,CANVAS);
        if (!plus) {
            plus=true;
            for (int i=0;i<cell.length;i++) {
                int x=Math.min(i%32,31-i%32),y=Math.min(i/32,31-i/32);
                boolean in=x>=12 && y>=5 || y>=12 && x>=5,line=in && !(x>=13 && y>=6 || y>=13 && x>=6);
                cell[i]=!in?0:line?0xff6d6f7c:i/32<16?0xffd0d2dc:0xffb4b7c4;
            }
            put(PLUS,cell);
        }
        return PLUS;
    }
    private void canvas(TotemCanvas canvas) {
        if (canvas==shownCanvas && !canvas.moved) return;
        shownCanvas=canvas;
        canvas.moved=false;
        for (int i=0;i<cell.length;i++) cell[i]=canvas.shown(i);
        put(CANVAS,cell);
    }

    private void render(TotemStudio s) {
        if (!begin(TotemStudio.LENS,TotemStudio.AWAY,s.tilt,s.pan,NONE,s.center(),s.time,s.pullX,s.pullY)) return;
        var places=s.places;
        var chosen=places.isEmpty()?null:places.get(s.middle());
        if (s.canvas!=null) canvas(s.canvas);
        else shownCanvas=null;

        float open=(float)TotemStudio.smooth(s.opened),free=(1-open)*(float)(1-s.walled());
        int rgb=s.tone,brush=TotemCanvas.tool==TotemCanvas.ERASER?0x9a9aa6:TotemCanvas.color();
        tone.set((rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,(float)(s.time%4096));
        three.set((float)s.ringAge,0,(float)s.opened);
        states.set(circleX,circleY,circleR,outside,
                inside,(float)s.walled(),0,0,
                (float)s.brushX,(float)s.brushY,TotemCanvas.tool==TotemCanvas.BUCKET || TotemCanvas.tool==TotemCanvas.DROPPER?1:TotemCanvas.SIZES[TotemCanvas.size],TotemCanvas.mirror && TotemCanvas.tool!=TotemCanvas.DROPPER?1:0,
                (brush>>16&255)/255f,(brush>>8&255)/255f,(brush&255)/255f,(float)s.brush);
        // The totem in the middle lights the room in its color, and more when it was just taken.
        color.set(tone.x,tone.y,tone.z,1);
        turned.transformPosition(way.set(0,-.15f,.55f));
        float flash=(float)(Math.exp(-s.ringAge*3)*TotemStudio.smooth(s.ringAge/.06));
        more.m00((float)(1-shown*(1-.42*s.walled()-.40*open))).m01((float)TotemStudio.smooth(s.opened*1.8-.8)).m02((float)Math.max(open,s.walled()))
                .m10(way.x).m11(way.y).m12(way.z).m13((.55f+1.5f*flash)*free+.5f*flash);
        // The colors of the canvas are the ones that are painted, without any light in front of them.
        float calm=1-open;
        sun.haze.set(.075f,.150f,.165f);
        sun.shade.set(.012f,.016f,.020f);
        sun.rgb=0xb4e4f0;
        sun.mist=.105f*calm;
        sun.rays=.30f*calm;
        sun.bounce=.60f*calm;
        sun.glow=.44f*calm;
        sun.from=.72f;
        bead(DISC,s.tilt,.30f*calm);
        write(MOON,-9.2f,-3.0f,-11.5f,9.2f,4.4f,7f);

        int n=places.size(),count=0;
        var cubes=new GpuBufferSlice[n+3];
        for (int i=0;i<n;i++) {
            var p=places.get(i);
            if (p.size<.012) continue;
            boolean painted=p==chosen && s.canvas!=null;
            cubes[count++]=place(p,painted?CANVAS:cell(p.totem),(float)p.burst,(float)p.shrink,painted?(float)s.opened:0,painted?1:0,(float)p.flash,(float)p.away);
        }
        int standing=count;
        if (chosen!=null && s.popped<.9 && s.canvas==null) {
            // The same one once more, flying apart.
            float t=(float)(s.popped/.9),out=1-(1-t)*(1-t)*(1-t);
            cubes[count++]=place(chosen,cell(chosen.totem),.02f+1.5f*out,t*t,0,0,(1-t)*.5f,0);
        }
        float still=(float)(1-s.walled());
        if (chosen!=null && open<1 && still>.01f) {
            // It is painted on the canvas beside them as well, but not while all of them stand in front of it.
            var item=next();
            item.model.translation(TotemGrove.EASEL_X,TotemGrove.FLOOR,TotemGrove.EASEL_Z).rotateY(TotemGrove.EASEL_TURN).translate(0,TotemGrove.EASEL_Y,0).rotateX(TotemGrove.EASEL_LEAN)
                    .translate(0,0,.004f).scale(TotemGrove.EASEL_HALF*.86f*still,TotemGrove.EASEL_HALF*.86f*still,.10f);
            item.shape.set(s.canvas!=null?CANVAS:cell(chosen.totem),0,0,0);
            item.state.set(0,0,(float)(.16+.42*s.walled()+.40*open));
            cubes[count++]=write(item);
        }
        GpuBufferSlice plate=null;
        if (s.canvas!=null && chosen!=null) {
            plate=place(chosen,CANVAS,0,0,0,0,0,0);
            // A small one that turns beside the canvas shows it from all sides.
            double small=s.shown(TotemStudio.COLORS),unit=TotemStudio.UNIT;
            if (small>.02) {
                var item=next();
                item.model.translation((float)((TotemStudio.SMALL_X-Studio.X-W*.5)/unit),(float)((Studio.Y+s.center()-TotemStudio.SMALL_Y)/unit),0)
                        .rotateX(.10f).rotateY((float)(.75*Math.sin(s.time*.8))).scale((float)(.50*small));
                item.shape.set(CANVAS,0,0,0);
                cubes[count++]=write(item);
            }
        }

        int all=count;
        sun.cast(pass->{
            cast(pass);
            if (s.opened<1) for (int i=0;i<standing;i++) voxelCast(pass,cubes[i]);
        });
        try (var pass=pass("Nova totems",target,true)) {
            begin(pass);
            if (plate!=null) {
                pixels(pass,PLATE,plate);
                EffectQuads.draw(pass,6*Totems.PIXELS);
            }
            for (int i=0;i<all;i++) voxels(pass,cubes[i]);
            solid(pass);
        }
        if (calm>0) sun.breathe(target);
        try (var pass=pass("Nova totem lights",target,false)) {
            begin(pass);
            lights(pass);
            if (free>0) {
                pixels(pass,MOTES,stage);
                EffectQuads.draw(pass,6*DUST);
            }
        }
        if (calm>0) sun.shine(target);
    }
    private GpuBufferSlice place(TotemStudio.Place at,int cell,float burst,float shrink,float gap,float brushed,float flash,float dark) {
        var item=next();
        item.model.translation((float)at.x,(float)at.y,(float)at.z).rotateY((float)at.yaw).scale((float)at.size);
        item.shape.set(cell,burst,shrink,gap);
        item.state.set(brushed,flash,dark);
        return write(item);
    }
}
