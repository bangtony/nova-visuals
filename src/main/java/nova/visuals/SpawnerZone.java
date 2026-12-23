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
import net.minecraft.core.Direction;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Shows nearby mob spawner 9x3x9 spawn volumes, spawnable blocks, and blocked positions. */
final class SpawnerZone {
    static final String[] MODES={"Block","Outline"};
    static final String[] OPTIONS={"Zone","Spawnable","Blocked","Fill"};
    static final MenuIcon[] OPT_ICONS={MenuIcon.BLOCK,MenuIcon.SPAWNER,MenuIcon.CROSS,MenuIcon.SLIDERS};
    static final int[] COLOR_DEFAULTS={0x4DA6FF,0x4ADE80,0xF87171}; // blue, green, red
    static final String[] LABELS={"Range","Opacity"};
    static final int[] MIN={12,10};
    static final int[] MAX={48,80};
    static final int[] INIT={24,35};
    static final String[] UNITS={" m","%"};

    static final int HEIGHT=652, STAGE_H=180, MODE_Y=342, OPT_Y=430;
    static final int MODE=8600, OPT=8610, TRACK=8620, LESS=8630, MORE=8640;

    static volatile boolean enabled;
    static volatile int mode; // 0=Block, 1=Outline
    static final boolean[] options={true,true,true,true}; // Zone, Spawnable, Blocked, Fill
    static final int[] values=INIT.clone();

    private static final ZoneOverlay.Layer layer=new ZoneOverlay.Layer("Nova SpawnerZone");
    private static Future<ZoneOverlay.Mesh> job;
    private static volatile int generation;
    private static int builtGen=-1;
    private static long builtChange=-1;
    private static int builtX=Integer.MIN_VALUE, builtY=Integer.MIN_VALUE, builtZ=Integer.MIN_VALUE;
    private static long builtHash;
    private static long lastCheckNanos;
    private static ClientLevel builtLevel;

    private SpawnerZone() {}

    static int rowY(int i) { return 540+64*i; }
    static boolean isTrack(int id) { return id>=TRACK && id<TRACK+LABELS.length; }

    private static long settingsHash() {
        long h=mode;
        for (boolean b:options) h=(h<<1)|(b?1:0);
        h=h*31+values[0];
        h=h*31+values[1];
        return h;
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
        long change=chunkRevision(px,pz,values[0]);
        boolean moved=Math.abs(px-builtX)>2 || Math.abs(py-builtY)>2 || Math.abs(pz-builtZ)>2;
        boolean dirty=level!=builtLevel || hash!=builtHash || change!=builtChange || moved;
        if (job==null && dirty && (now-lastCheckNanos>180_000_000L || hash!=builtHash || level!=builtLevel)) {
            lastCheckNanos=now;
            builtLevel=level;
            builtHash=hash;
            builtChange=change;
            builtX=px; builtY=py; builtZ=pz;
            builtGen=generation;
            Snapshot snap=new Snapshot(level,px,py,pz,values[0],values[1]*0.01f,mode,
                    options[0],options[1],options[2],options[3],builtGen);
            job=Workers.POOL.submit(()->build(snap));
        }
        layer.draw(state,target);
    }

    private record Snapshot(ClientLevel level,int px,int py,int pz,int range,float opacity,int mode,
                            boolean showZone,boolean showSpawn,boolean showBlocked,boolean fill,int gen) {}

    private static ZoneOverlay.Mesh build(Snapshot s) {
        if (s.gen!=generation) return null;
        for (int attempt=0;attempt<2;attempt++) {
            try {
                return scan(s);
            } catch (RuntimeException ignored) {
                // Chunk swapped while reading on background thread.
            }
        }
        return null;
    }

    private static ZoneOverlay.Mesh scan(Snapshot s) {
        ClientLevel level=s.level;
        int minCx=(s.px-s.range)>>4, maxCx=(s.px+s.range)>>4;
        int minCz=(s.pz-s.range)>>4, maxCz=(s.pz+s.range)>>4;
        double rangeSq=(double)s.range*s.range;
        var builder=new ZoneOverlay.Builder(128);
        var pos=new BlockPos.MutableBlockPos();
        var above=new BlockPos.MutableBlockPos();
        var below=new BlockPos.MutableBlockPos();
        boolean outlineOnly=s.mode==1 || !s.fill;
        float fillA=s.fill?s.opacity:0f;
        float edgeA=Math.min(0.95f,s.opacity+0.42f);
        int found=0;

        for (int cx=minCx;cx<=maxCx;cx++) {
            for (int cz=minCz;cz<=maxCz;cz++) {
                if (s.gen!=generation) return null;
                LevelChunk chunk=level.getChunkSource().getChunk(cx,cz,ChunkStatus.FULL,false);
                if (chunk==null) continue;
                for (BlockEntity be:chunk.getBlockEntities().values()) {
                    if (!(be instanceof SpawnerBlockEntity)) continue;
                    BlockPos bp=be.getBlockPos();
                    double dx=bp.getX()+0.5-s.px, dy=bp.getY()+0.5-s.py, dz=bp.getZ()+0.5-s.pz;
                    if (dx*dx+dy*dy+dz*dz>rangeSq) continue;
                    found++;
                    if (found>12) break;
                    emitSpawner(level,builder,bp,s,pos,above,below,fillA,edgeA,outlineOnly);
                }
            }
        }
        return builder.build(s.px,s.py,s.pz);
    }

    private static long chunkRevision(int px,int pz,int range) {
        int minCx=(px-range)>>4, maxCx=(px+range)>>4;
        int minCz=(pz-range)>>4, maxCz=(pz+range)>>4;
        long sum=0;
        for (int cx=minCx;cx<=maxCx;cx++)
            for (int cz=minCz;cz<=maxCz;cz++)
                sum+=TerrainChanges.revision(cx,cz);
        return sum;
    }

    private static void emitSpawner(ClientLevel level,ZoneOverlay.Builder out,BlockPos bp,Snapshot s,
                                    BlockPos.MutableBlockPos pos,BlockPos.MutableBlockPos above,BlockPos.MutableBlockPos below,
                                    float fillA,float edgeA,boolean outlineOnly) {
        int sx=bp.getX(), sy=bp.getY(), sz=bp.getZ();
        float ox=sx-s.px, oy=sy-s.py, oz=sz-s.pz;
        // Vanilla spawner 9x3x9 zone centered at the spawner block.
        if (s.showZone) {
            float x0=ox-4f+0.005f, y0=oy-1f+0.005f, z0=oz-4f+0.005f;
            float x1=ox+5f-0.005f, y1=oy+2f-0.005f, z1=oz+5f-0.005f;
            if (!outlineOnly && s.mode==0) out.filledBox(x0,y0,z0,x1,y1,z1,COLOR_DEFAULTS[0],fillA*0.32f);
            out.outlineBox(x0,y0,z0,x1,y1,z1,0.018f,COLOR_DEFAULTS[0],edgeA);
        }
        if (!s.showSpawn && !s.showBlocked) return;
        for (int dx=-4;dx<=4;dx++) {
            for (int dz=-4;dz<=4;dz++) {
                for (int dy=-1;dy<=1;dy++) {
                    if (dx==0 && dy==0 && dz==0) continue;
                    int wx=sx+dx, wy=sy+dy, wz=sz+dz;
                    pos.set(wx,wy,wz);
                    above.set(wx,wy+1,wz);
                    below.set(wx,wy-1,wz);
                    var state=level.getBlockState(pos);
                    var belowState=level.getBlockState(below);
                    var aboveState=level.getBlockState(above);
                    boolean solidFloor=belowState.isFaceSturdy(level,below,Direction.UP);
                    boolean feetClear=state.getCollisionShape(level,pos).isEmpty();
                    boolean headClear=aboveState.getCollisionShape(level,above).isEmpty();
                    if (!solidFloor) continue;
                    int blockLight=level.getBrightness(LightLayer.BLOCK,pos);
                    boolean canSpawn=feetClear && headClear && blockLight==0;
                    if (canSpawn && !s.showSpawn) continue;
                    if (!canSpawn && !s.showBlocked) continue;
                    int rgb=canSpawn?COLOR_DEFAULTS[1]:COLOR_DEFAULTS[2];
                    float x0=wx-s.px+0.06f, z0=wz-s.pz+0.06f, y0=wy-s.py+0.02f;
                    float x1=wx-s.px+0.94f, z1=wz-s.pz+0.94f, y1=wy-s.py+0.06f;
                    if (s.mode==0) {
                        if (s.fill) out.filledBox(x0,y0,z0,x1,y1,z1,rgb,fillA*0.72f);
                        out.outlineBox(x0,y0,z0,x1,y1,z1,0.010f,rgb,edgeA*0.85f);
                    } else {
                        out.outlineBox(x0,y0,z0,x1,y1,z1,0.012f,rgb,edgeA*0.9f);
                    }
                }
            }
        }
    }

    static void preview(Graphics2D g,int stageY,Appearance style) {
        boolean light=style.light();
        int x=32,w=696,h=STAGE_H;
        g.setColor(new Color(light?0x667085:0x1b1b1b));
        g.fillRoundRect(x,stageY,w,h,22,22);
        var clip=g.getClip();
        g.clipRect(x+4,stageY+4,w-8,h-8);
        double cx=x+w*0.5, cy=stageY+h*0.62;
        float alpha=values[1]*0.01f;
        boolean showZone=options[0], showSpawn=options[1], showBlocked=options[2], fill=options[3];
        // Isometric 3x3 floor grid representing spawnable/blocked blocks inside the spawner zone.
        double sx=35, sy=14.5;
        int[] grid={1,1,0, 1,2,1, 0,1,1}; // 1=spawnable, 0=blocked, 2=spawner
        for (int rz=-1;rz<=1;rz++) {
            for (int rx=-1;rx<=1;rx++) {
                int kind=grid[(rz+1)*3+(rx+1)];
                double px=cx+(rx-rz)*sx, py=cy+(rx+rz)*sy+18;
                var tile=isoQuad(px,py,sx*0.88,sy*0.88);
                if (kind==2) {
                    g.setColor(new Color(0x882e3b4e,true));
                    g.fill(tile);
                    g.setColor(new Color(0xff9bb3c9,true));
                    g.setStroke(new BasicStroke(2f));
                    g.draw(tile);
                    g.drawRect((int)(px-9),(int)(py-14),18,18);
                } else if ((kind==1 && showSpawn) || (kind==0 && showBlocked)) {
                    int rgb=kind==1?COLOR_DEFAULTS[1]:COLOR_DEFAULTS[2];
                    if (fill && mode==0) {
                        g.setColor(new Color(Math.round(Math.min(0.85f,alpha)*255)<<24|rgb,true));
                        g.fill(tile);
                    }
                    g.setColor(new Color(0xcc000000|rgb,true));
                    g.setStroke(new BasicStroke(1.8f));
                    g.draw(tile);
                }
            }
        }
        if (showZone) {
            double bw=sx*3.2, bh=sy*3.2, tall=56;
            var bot=isoQuad(cx,cy+18,bw,bh);
            var top=isoQuad(cx,cy+18-tall,bw,bh);
            if (fill && mode==0) {
                g.setColor(new Color(Math.round(alpha*0.26f*255)<<24|COLOR_DEFAULTS[0],true));
                g.fill(bot);
            }
            g.setColor(new Color(0xd0000000|COLOR_DEFAULTS[0],true));
            g.setStroke(new BasicStroke(2.2f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            g.draw(bot);
            g.draw(top);
            double[][] pts={{0,-bh},{bw,0},{0,bh},{-bw,0}};
            for (double[] p:pts) g.drawLine((int)(cx+p[0]),(int)(cy+18+p[1]),(int)(cx+p[0]),(int)(cy+18-tall+p[1]));
        }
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
                if (Math.abs(x-ox)<=82) return OPT+i;
            }
        }
        for (int i=0;i<LABELS.length;i++) {
            if (Math.abs(y-rowY(i))>27) continue;
            if (Math.abs(x-AuroraPanel.MINUS)<=20) return LESS+i;
            if (Math.abs(x-AuroraPanel.PLUS)<=20) return MORE+i;
            if (x>=AuroraPanel.START-18 && x<=AuroraPanel.END+18) return TRACK+i;
        }
        return -1;
    }

    static boolean set(int i,int next) {
        next=Math.clamp(next,MIN[i],MAX[i]);
        if (values[i]==next) return false;
        values[i]=next;
        return true;
    }

    static boolean drag(int id,double x) {
        int i=id-TRACK;
        if (i<0 || i>=LABELS.length) return false;
        double t=Math.clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0.,1.);
        return set(i,MIN[i]+(int)Math.round(t*(MAX[i]-MIN[i])));
    }

    static boolean adjust(int id,int delta) {
        int i=id>=MORE?id-MORE:id>=LESS?id-LESS:id-TRACK;
        if (i<0 || i>=LABELS.length) return false;
        int step=i==0?4:5;
        return set(i,values[i]+delta*step);
    }

    static void reset() {
        mode=0;
        for (int i=0;i<options.length;i++) options[i]=true;
        System.arraycopy(INIT,0,values,0,INIT.length);
    }

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("spawnerZone","false"));
        mode=read(p,"spawnerZone.mode",0,0,MODES.length-1);
        for (int i=0;i<options.length;i++) options[i]=Boolean.parseBoolean(p.getProperty("spawnerZone.o"+i,"true"));
        for (int i=0;i<LABELS.length;i++) values[i]=read(p,"spawnerZone.p"+i,INIT[i],MIN[i],MAX[i]);
    }

    static void save(Properties p) {
        p.setProperty("spawnerZone",Boolean.toString(enabled));
        p.setProperty("spawnerZone.mode",Integer.toString(mode));
        for (int i=0;i<options.length;i++) p.setProperty("spawnerZone.o"+i,Boolean.toString(options[i]));
        for (int i=0;i<LABELS.length;i++) p.setProperty("spawnerZone.p"+i,Integer.toString(values[i]));
    }

    private static int read(Properties p,String key,int fallback,int min,int max) {
        String s=p.getProperty(key);
        if (s==null) return fallback;
        try { return Math.clamp(Integer.parseInt(s),min,max); }
        catch (NumberFormatException e) { return fallback; }
    }
}
