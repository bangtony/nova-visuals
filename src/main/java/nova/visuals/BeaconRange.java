package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import java.awt.*;
import java.awt.geom.GeneralPath;
import java.util.Properties;
import java.util.concurrent.Future;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Draws the exact vanilla effect volume (20/30/40/50m) of active beacons and a hand preview. */
final class BeaconRange {
    static final String[] MODES={"Box","Outline"};
    static final String[] OPTIONS={"Fill","Hand preview"};
    static final MenuIcon[] OPT_ICONS={MenuIcon.SLIDERS,MenuIcon.BEACON};
    static final int HEIGHT=668, STAGE_H=180, MODE_Y=342, OPT_Y=430, COLOR_Y=520, OPACITY_Y=606;
    static final int MODE=8700, OPT=8710, TRACK=8720, LESS=8721, MORE=8722;

    static volatile boolean enabled;
    static volatile int mode; // 0=Box, 1=Outline
    static final boolean[] options={true,true}; // Fill, Hand preview
    static volatile int custom=-1; // -1=Accent, >=0=RGB
    static volatile int opacity=25; // 10..80%

    private static final ZoneOverlay.Layer layer=new ZoneOverlay.Layer("Nova BeaconRange");
    private static Future<ZoneOverlay.Mesh> job;
    private static volatile int generation;
    private static int builtGen=-1;
    private static long builtChange=-1;
    private static int builtX=Integer.MIN_VALUE, builtY=Integer.MIN_VALUE, builtZ=Integer.MIN_VALUE;
    private static int builtHandLevel;
    private static long builtHash;
    private static long lastCheckNanos;
    private static ClientLevel builtLevel;

    private BeaconRange() {}

    static int color() { return custom>=0?custom:HudSettings.style().visibleAccent(); }

    private static long settingsHash() {
        long h=mode;
        h=(h<<1)|(options[0]?1:0);
        h=(h<<1)|(options[1]?1:0);
        h=h*31+color();
        h=h*31+opacity;
        return h;
    }

    private static int handLevel(Minecraft mc) {
        if (!options[1] || mc.player==null) return 0;
        boolean main=mc.player.getMainHandItem().is(Items.BEACON);
        boolean off=mc.player.getOffhandItem().is(Items.BEACON);
        if (!main && !off) return 0;
        int slot=mc.player.getInventory().getSelectedSlot();
        return main && slot<4?slot+1:4;
    }

    static void draw(LevelRenderState state,RenderTarget target) {
        if (!enabled) {
            if (layer.hasGeometry() || job!=null) close();
            return;
        }
        var mc=Minecraft.getInstance();
        ClientLevel level=mc.level;
        if (level==null || mc.player==null) {
            close();
            return;
        }
        if (job!=null && job.isDone()) {
            try {
                ZoneOverlay.Mesh mesh=job.get();
                if (mesh!=null && builtGen==generation) layer.upload(mesh);
            } catch (Exception ignored) {}
            job=null;
        }
        long now=System.nanoTime();
        long hash=settingsHash();
        int px=mc.player.blockPosition().getX(), py=mc.player.blockPosition().getY(), pz=mc.player.blockPosition().getZ();
        long change=chunkRevision(px,pz);
        int handLv=handLevel(mc);
        boolean moved=Math.abs(px-builtX)>(handLv>0?0:6) || Math.abs(py-builtY)>(handLv>0?0:6) || Math.abs(pz-builtZ)>(handLv>0?0:6);
        boolean dirty=level!=builtLevel || hash!=builtHash || change!=builtChange || handLv!=builtHandLevel || moved;
        if (job==null && dirty && (now-lastCheckNanos>120_000_000L || hash!=builtHash || handLv!=builtHandLevel || level!=builtLevel)) {
            lastCheckNanos=now;
            builtLevel=level;
            builtHash=hash;
            builtChange=change;
            builtHandLevel=handLv;
            builtX=px; builtY=py; builtZ=pz;
            builtGen=generation;
            Snapshot snap=new Snapshot(level,px,py,pz,handLv,color(),opacity*0.01f,mode,options[0],builtGen);
            job=Workers.POOL.submit(()->build(snap));
        }
        layer.draw(state,target);
    }

    private record Snapshot(ClientLevel level,int px,int py,int pz,int handLevel,int rgb,float alpha,int mode,boolean fill,int gen) {}

    private static ZoneOverlay.Mesh build(Snapshot s) {
        if (s.gen!=generation) return null;
        for (int attempt=0;attempt<2;attempt++) {
            try {
                return scan(s);
            } catch (RuntimeException ignored) {}
        }
        return null;
    }

    private static ZoneOverlay.Mesh scan(Snapshot s) {
        ClientLevel level=s.level;
        int radiusChunks=6; // 96 blocks covers max level-4 radius (50m) cleanly
        int pcx=s.px>>4, pcz=s.pz>>4;
        int maxY=level.getMaxY()+1;
        var builder=new ZoneOverlay.Builder(64);
        var pos=new BlockPos.MutableBlockPos();
        float fillA=s.fill && s.mode==0?s.alpha*0.35f:0f;
        float edgeA=Math.min(0.95f,s.alpha+0.48f);

        for (int cx=pcx-radiusChunks;cx<=pcx+radiusChunks;cx++) {
            for (int cz=pcz-radiusChunks;cz<=pcz+radiusChunks;cz++) {
                if (s.gen!=generation) return null;
                LevelChunk chunk=level.getChunkSource().getChunk(cx,cz,ChunkStatus.FULL,false);
                if (chunk==null) continue;
                for (BlockEntity be:chunk.getBlockEntities().values()) {
                    if (!(be instanceof BeaconBlockEntity)) continue;
                    BlockPos bp=be.getBlockPos();
                    int lv=pyramidLevel(level,bp.getX(),bp.getY(),bp.getZ(),pos);
                    if (lv<=0) continue;
                    emitVolume(builder,bp.getX()-s.px,bp.getY()-s.py,bp.getZ()-s.pz,maxY-s.py,lv,s.rgb,fillA,edgeA);
                }
            }
        }
        if (s.handLevel>0) {
            emitVolume(builder,0,0,0,maxY-s.py,s.handLevel,s.rgb,fillA*0.75f,edgeA*0.9f);
        }
        return builder.build(s.px,s.py,s.pz);
    }

    private static long chunkRevision(int px,int pz) {
        int pcx=px>>4, pcz=pz>>4;
        long sum=0;
        for (int cx=pcx-6;cx<=pcx+6;cx++)
            for (int cz=pcz-6;cz<=pcz+6;cz++)
                sum+=TerrainChanges.revision(cx,cz);
        return sum;
    }

    private static void emitVolume(ZoneOverlay.Builder out,float ox,float oy,float oz,float maxY,
                                   int level,int rgb,float fillA,float edgeA) {
        float r=10f+10f*level;
        float x0=ox-r, y0=oy-r, z0=oz-r;
        float x1=ox+r+1f, y1=Math.max(oy+r,Math.min(maxY,oy+64f)), z1=oz+r+1f;
        if (fillA>0.004f) out.filledBox(x0,y0,z0,x1,y1,z1,rgb,fillA);
        out.outlineBox(x0,y0,z0,x1,y1,z1,0.06f,rgb,edgeA);
    }

    private static int pyramidLevel(ClientLevel level,int bx,int by,int bz,BlockPos.MutableBlockPos pos) {
        int levels=0;
        for (int layer=1;layer<=4;layer++) {
            int y=by-layer;
            if (y<level.getMinY()) break;
            boolean ok=true;
            for (int x=bx-layer;x<=bx+layer && ok;x++) {
                for (int z=bz-layer;z<=bz+layer;z++) {
                    pos.set(x,y,z);
                    if (!level.getBlockState(pos).is(BlockTags.BEACON_BASE_BLOCKS)) {
                        ok=false;
                        break;
                    }
                }
            }
            if (!ok) break;
            levels=layer;
        }
        return levels;
    }

    static void preview(Graphics2D g,int stageY,Appearance style) {
        boolean light=style.light();
        int x=32,w=696,h=STAGE_H,rgb=custom>=0?custom:style.visibleAccent();
        g.setColor(new Color(light?0x667085:0x1b1b1b));
        g.fillRoundRect(x,stageY,w,h,22,22);
        var clip=g.getClip();
        g.clipRect(x+4,stageY+4,w-8,h-8);
        double cx=x+w*0.5, cy=stageY+h*0.72;
        // Beacon beam
        g.setColor(new Color(0x90000000|rgb,true));
        g.fillRect((int)(cx-7),stageY+10,14,(int)(cy-stageY-14));
        g.setColor(new Color(0xe6ffffff,true));
        g.fillRect((int)(cx-2.5),stageY+10,5,(int)(cy-stageY-14));
        // Range box wireframe/fill kept fully inside the 180px stage
        double bw=145, bh=34, tall=72;
        var bot=isoQuad(cx,cy,bw,bh);
        var top=isoQuad(cx,cy-tall,bw,bh);
        if (options[0] && mode==0) {
            g.setColor(new Color(Math.round(opacity*0.01f*0.35f*255)<<24|rgb,true));
            g.fill(bot);
            g.fill(top);
        }
        g.setColor(new Color(0xe6000000|rgb,true));
        g.setStroke(new BasicStroke(2.2f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.draw(bot);
        g.draw(top);
        double[][] pts={{0,-bh},{bw,0},{0,bh},{-bw,0}};
        for (double[] p:pts) g.drawLine((int)(cx+p[0]),(int)(cy+p[1]),(int)(cx+p[0]),(int)(cy-tall+p[1]));
        // Small beacon pyramid icon at center
        var base=isoQuad(cx,cy+6,32,10);
        g.setColor(new Color(0xffcbd5e1,true));
        g.fill(base);
        g.setColor(new Color(0xff475569,true));
        g.setStroke(new BasicStroke(1.4f));
        g.draw(base);
        g.setColor(new Color(0xff7dd3fc,true));
        g.fillRoundRect((int)(cx-9),(int)(cy-11),18,15,4,4);
        g.setClip(clip);
    }

    private static GeneralPath isoQuad(double cx,double cy,double hw,double hh) {
        var p=new GeneralPath();
        p.moveTo(cx,cy-hh);
        p.lineTo(cx+hw,cy);
        p.lineTo(cx,cy+hh);
        p.lineTo(cx-hw,cy);
        p.closePath();
        return p;
    }

    static void close() {
        generation++;
        if (job!=null) { job.cancel(false); job=null; }
        layer.close();
        builtLevel=null;
        builtX=builtY=builtZ=Integer.MIN_VALUE;
    }

    static int hit(double x,double y) {
        if (Math.abs(y-MODE_Y)<=30) {
            for (int i=0;i<MODES.length;i++) if (Math.abs(x-(206+348*i))<170) return MODE+i;
        }
        if (Math.abs(y-OPT_Y)<=42) {
            for (int i=0;i<OPTIONS.length;i++) {
                double ox=Menu.optionX(i,OPTIONS.length);
                if (Math.abs(x-ox)<=164) return OPT+i;
            }
        }
        if (Math.abs(y-COLOR_Y)<=32) {
            if (x>=32 && x<=372) return TrackerDialog.ACCENT;
            if (x>=388 && x<=728) return TrackerDialog.COLOR;
        }
        if (Math.abs(y-OPACITY_Y)<=27) {
            if (Math.abs(x-AuroraPanel.MINUS)<=20) return LESS;
            if (Math.abs(x-AuroraPanel.PLUS)<=20) return MORE;
            if (x>=AuroraPanel.START-18 && x<=AuroraPanel.END+18) return TRACK;
        }
        return -1;
    }

    static boolean setOpacity(int next) {
        next=Math.clamp(next,10,80);
        if (opacity==next) return false;
        opacity=next;
        return true;
    }

    static boolean drag(double x) {
        double t=Math.clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0.,1.);
        return setOpacity(10+(int)Math.round(t*70));
    }

    static boolean adjust(int delta) { return setOpacity(opacity+delta*5); }

    static void reset() {
        mode=0;
        options[0]=true;
        options[1]=true;
        custom=-1;
        opacity=25;
    }

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("beaconRange","false"));
        mode=read(p,"beaconRange.mode",0,0,MODES.length-1);
        options[0]=Boolean.parseBoolean(p.getProperty("beaconRange.fill","true"));
        options[1]=Boolean.parseBoolean(p.getProperty("beaconRange.hand","true"));
        custom=read(p,"beaconRange.custom",-1,-1,0xffffff);
        opacity=read(p,"beaconRange.opacity",25,10,80);
    }

    static void save(Properties p) {
        p.setProperty("beaconRange",Boolean.toString(enabled));
        p.setProperty("beaconRange.mode",Integer.toString(mode));
        p.setProperty("beaconRange.fill",Boolean.toString(options[0]));
        p.setProperty("beaconRange.hand",Boolean.toString(options[1]));
        p.setProperty("beaconRange.custom",Integer.toString(custom));
        p.setProperty("beaconRange.opacity",Integer.toString(opacity));
    }

    private static int read(Properties p,String key,int fallback,int min,int max) {
        String s=p.getProperty(key);
        if (s==null) return fallback;
        try { return Math.clamp(Integer.parseInt(s),min,max); }
        catch (NumberFormatException e) { return fallback; }
    }
}
