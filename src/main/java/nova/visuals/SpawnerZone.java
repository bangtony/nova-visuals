package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** The room in which a spawner works, and the places on its floor where a mob can appear or cannot. */
final class SpawnerZone {
    static final String[] OPTIONS={"Zone","Spawnable","Blocked","Fill"};
    static final MenuIcon[] OPT_ICONS={MenuIcon.BLOCK,MenuIcon.SPAWNER,MenuIcon.BLOCKED,MenuIcon.BUCKET};
    static final String[] LABELS={"Range","Opacity"};
    static final int[] MIN={12,10};
    static final int[] MAX={48,80};
    static final int[] INIT={24,35};
    static final String[] UNITS={" m","%"};

    static final int STAGE_H=MiniWorld.H, OPT_Y=Menu.STAGE_Y+STAGE_H+66, HEIGHT=OPT_Y+230;
    static final int OPT=8610, TRACK=8620, LESS=8630, MORE=8640;
    private static final int ZONE=0,FREE=1,BLOCKED=2,FILL=3;
    private static final int GREEN=0x4ADE80,RED=0xF87171;
    /** Nobody needs more of them at once. */
    private static final int MOST=12;

    static volatile boolean enabled;
    static boolean effective() { return enabled && !ServerPolicy.current().blocks(TrackerDialog.Widget.SPAWNER_ZONE); }
    static final boolean[] options={true,true,true,true};
    static final int[] values=INIT.clone();

    private static final ZoneOverlay.Focus focus=new ZoneOverlay.Focus();
    private static final ZoneOverlay.Layer layer=new ZoneOverlay.Layer("Nova spawner zone");

    private SpawnerZone() {}

    static int rowY(int i) { return OPT_Y+110+64*i; }
    static boolean isTrack(int id) { return id>=TRACK && id<TRACK+LABELS.length; }

    /** All settings that change the picture. */
    static int settings() {
        int bits=0;
        for (int i=0;i<options.length;i++) if (options[i]) bits|=1<<i;
        return bits|values[0]<<8|values[1]<<16;
    }

    static void draw(LevelRenderState state,RenderTarget target) {
        if (!effective()) {
            close();
            return;
        }
        var game=Minecraft.getInstance();
        if (game.level==null || game.player==null) return;
        boolean limited=ServerPolicy.limited(TrackerDialog.Widget.SPAWNER_ZONE);
        var visible=focus.update(game,layer,net.minecraft.world.level.block.Blocks.SPAWNER,values[0],limited);
        long now=System.nanoTime();
        if (limited && visible==null) return;
        if (layer.due(now)) {
            var at=game.player.blockPosition();
            // Within a few steps the same spawners are near.
            var key=new ZoneOverlay.Key(game.level,at.getX()&~3,at.getY()&~3,at.getZ()&~3,
                    ZoneOverlay.revision(at.getX(),at.getZ(),values[0]),HudSettings.style().visibleAccent(),settings());
            layer.request(key,now,()->read(key,visible));
        }
        layer.draw(state,target);
    }
    static void close() { focus.clear(); layer.close(); }

    private static ZoneOverlay.Mesh read(ZoneOverlay.Key key,BlockPos visible) {
        var out=new ZoneOverlay.Builder();
        var cells=new byte[CELLS];
        if (visible!=null) {
            places(key.level(),visible,cells);
            emit(out,visible.getX()-key.x(),visible.getY()-key.y(),visible.getZ()-key.z(),cells,key.rgb(),key.settings());
            return out.build(key.x(),key.y(),key.z());
        }
        int range=key.settings()>>8&255,found=0;
        for (int cx=key.x()-range>>4;cx<=key.x()+range>>4;cx++) for (int cz=key.z()-range>>4;cz<=key.z()+range>>4;cz++) {
            var chunk=key.level().getChunkSource().getChunk(cx,cz,ChunkStatus.FULL,false);
            if (chunk==null) continue;
            for (var block:chunk.getBlockEntities().values()) {
                if (!(block instanceof SpawnerBlockEntity) || found==MOST) continue;
                var at=block.getBlockPos();
                if (at.distToCenterSqr(key.x()+2,key.y()+2,key.z()+2)>range*range) continue;
                found++;
                places(key.level(),at,cells);
                emit(out,at.getX()-key.x(),at.getY()-key.y(),at.getZ()-key.z(),cells,key.rgb(),key.settings());
            }
        }
        return out.build(key.x(),key.y(),key.z());
    }

    /** The game tries places up to four blocks to the sides and one up or down. */
    private static final int SIDE=9;
    static final int CELLS=SIDE*SIDE*3;
    static int cell(int dx,int dy,int dz) { return ((dy+1)*SIDE+dz+4)*SIDE+dx+4; }
    private static void places(ClientLevel level,BlockPos spawner,byte[] cells) {
        var feet=new BlockPos.MutableBlockPos();
        var near=new BlockPos.MutableBlockPos();
        for (int dy=-1;dy<=1;dy++) for (int dz=-4;dz<=4;dz++) for (int dx=-4;dx<=4;dx++) {
            feet.setWithOffset(spawner,dx,dy,dz);
            byte kind=0;
            var state=level.getBlockState(feet);
            near.setWithOffset(feet,Direction.DOWN);
            // A mark inside of a whole block would never be seen.
            if (!(dx==0 && dy==0 && dz==0) && !state.isSolidRender() && level.getBlockState(near).isFaceSturdy(level,near,Direction.UP)) {
                near.setWithOffset(feet,Direction.UP);
                kind=state.getCollisionShape(level,feet).isEmpty() && level.getBlockState(near).getCollisionShape(level,near).isEmpty()
                        && level.getBrightness(LightLayer.BLOCK,feet)==0?(byte)1:2;
            }
            cells[cell(dx,dy,dz)]=kind;
        }
    }
    /** The faces of one spawner, in the world and on the stage of the window. */
    static void emit(ZoneOverlay.Builder out,float x,float y,float z,byte[] cells,int accent,int settings) {
        float opacity=(settings>>16&255)*.01f,edge=Math.min(.95f,opacity+.42f);
        boolean fill=(settings>>FILL&1)!=0;
        if ((settings>>ZONE&1)!=0) out.box(x-3.995f,y-.995f,z-3.995f,x+4.995f,y+1.995f,z+4.995f,accent,
                new ZoneOverlay.Look(fill?opacity*.36f:0,edge,.05f,.8f));
        var tile=new ZoneOverlay.Look(fill?opacity*.8f:0,edge*.9f,.05f,.6f);
        for (int dy=-1;dy<=1;dy++) for (int dz=-4;dz<=4;dz++) for (int dx=-4;dx<=4;dx++) {
            int kind=cells[cell(dx,dy,dz)];
            if (kind==0 || (settings>>kind&1)==0) continue;
            float left=x+dx,floor=y+dy+.02f,back=z+dz;
            out.floor(left+.07f,floor,back+.07f,left+.93f,back+.93f,kind==FREE?GREEN:RED,tile);
        }
    }

    static int hit(double x,double y) {
        int option=Menu.optionAt(x,y,OPT_Y,OPTIONS.length);
        if (option>=0) return OPT+option;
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
        for (int i=0;i<options.length;i++) options[i]=true;
        System.arraycopy(INIT,0,values,0,INIT.length);
    }

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("spawnerZone","false"));
        for (int i=0;i<options.length;i++) options[i]=Boolean.parseBoolean(p.getProperty("spawnerZone.o"+i,"true"));
        // The first version had a choice that did the same as the fill.
        if (read(p,"spawnerZone.mode",0,0,1)==1) options[FILL]=false;
        for (int i=0;i<LABELS.length;i++) values[i]=read(p,"spawnerZone.p"+i,INIT[i],MIN[i],MAX[i]);
    }

    static void save(Properties p) {
        p.setProperty("spawnerZone",Boolean.toString(enabled));
        p.remove("spawnerZone.mode");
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
