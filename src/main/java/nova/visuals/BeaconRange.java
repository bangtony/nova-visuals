package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** How far the effects of a beacon reach: 20 to 50 blocks to the sides and down, and up to the sky. */
final class BeaconRange {
    static final String[] OPTIONS={"Fill","Hand preview"};
    static final MenuIcon[] OPT_ICONS={MenuIcon.BUCKET,MenuIcon.HANDS};
    static final int STAGE_H=MiniWorld.H, OPT_Y=Menu.STAGE_Y+STAGE_H+66, COLOR_Y=OPT_Y+98, OPACITY_Y=COLOR_Y+90, HEIGHT=OPACITY_Y+56;
    static final int OPT=8710, TRACK=8720, LESS=8721, MORE=8722;
    private static final int FILL=0,HAND=1;
    /** From here the largest beacon still reaches the player. */
    private static final int NEAR=96;

    static volatile boolean enabled;
    static boolean effective() { return enabled && !ServerPolicy.current().blocks(TrackerDialog.Widget.BEACON_RANGE); }
    static final boolean[] options={true,true};
    static volatile int custom=-1; // -1=Accent, >=0=RGB
    static volatile int opacity=25; // 10..80%

    private static final ZoneOverlay.Focus focus=new ZoneOverlay.Focus();
    private static final ZoneOverlay.Layer layer=new ZoneOverlay.Layer("Nova beacon range");

    private BeaconRange() {}

    static int color() { return (custom>=0?custom:HudSettings.style().visibleAccent())&0xffffff; }

    static void draw(LevelRenderState state,RenderTarget target) {
        if (!effective()) {
            close();
            return;
        }
        var game=Minecraft.getInstance();
        if (game.level==null || game.player==null) return;
        boolean limited=ServerPolicy.limited(TrackerDialog.Widget.BEACON_RANGE);
        var visible=focus.update(game,layer,net.minecraft.world.level.block.Blocks.BEACON,NEAR,limited);
        long now=System.nanoTime();
        if (layer.due(now)) {
            var at=game.player.blockPosition();
            var place=place(game);
            var key=new Wanted(new ZoneOverlay.Key(game.level,at.getX()&~7,at.getY()&~7,at.getZ()&~7,
                    ZoneOverlay.revision(at.getX(),at.getZ(),NEAR),color(),(options[FILL]?1:0)|opacity<<8),place,limited,visible);
            layer.request(key,now,()->read(key));
        }
        layer.draw(state,target);
    }
    static void close() { focus.clear(); layer.close(); }

    /** Where the beacon in the hand would stand. Null without one. */
    private record Wanted(ZoneOverlay.Key key,BlockPos place,boolean limited,BlockPos visible) {}
    private static BlockPos place(Minecraft game) {
        if (!options[HAND] || !game.player.getMainHandItem().is(Items.BEACON) && !game.player.getOffhandItem().is(Items.BEACON)) return null;
        if (!(game.hitResult instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK) return game.player.blockPosition();
        return game.level.getBlockState(hit.getBlockPos()).canBeReplaced()?hit.getBlockPos():hit.getBlockPos().relative(hit.getDirection());
    }

    private static ZoneOverlay.Mesh read(Wanted wanted) {
        var key=wanted.key;
        var out=new ZoneOverlay.Builder();
        int cx=key.x()>>4,cz=key.z()>>4,reach=NEAR>>4;
        if (wanted.visible!=null && key.level().getBlockEntity(wanted.visible) instanceof BeaconBlockEntity beacon
                && !beacon.getBeamSections().isEmpty())
            add(out,key,wanted.visible,levels(key.level(),wanted.visible),1);
        if (!wanted.limited) for (int x=cx-reach;x<=cx+reach;x++) for (int z=cz-reach;z<=cz+reach;z++) {
            var chunk=key.level().getChunkSource().getChunk(x,z,ChunkStatus.FULL,false);
            if (chunk==null) continue;
            // Without a free way to the sky there is no beam, and without a beam a beacon does nothing.
            for (var block:chunk.getBlockEntities().values())
                if (block instanceof BeaconBlockEntity beacon && !beacon.getBeamSections().isEmpty())
                    add(out,key,beacon.getBlockPos(),levels(key.level(),beacon.getBlockPos()),1);
        }
        // Without a pyramid below it the preview shows what a whole one would reach.
        if (wanted.place!=null) {
            int levels=levels(key.level(),wanted.place);
            add(out,key,wanted.place,levels==0?4:levels,levels==0?.6f:1);
        }
        return out.build(key.x(),key.y(),key.z());
    }
    private static void add(ZoneOverlay.Builder out,ZoneOverlay.Key key,BlockPos at,int levels,float strength) {
        if (levels==0) return;
        emit(out,at.getX()-key.x(),at.getY()-key.y(),at.getZ()-key.z(),10+10*levels,16,key.rgb(),key.settings()>>8,(key.settings()&1)!=0,strength);
    }
    /** The volume around a beacon, in the world and on the stage of the window. Its walls fade out above the range. */
    static void emit(ZoneOverlay.Builder out,float x,float y,float z,float range,float fade,int rgb,int opacity,boolean fill,float strength) {
        float x0=x-range,y0=y-range,z0=z-range,x1=x+range+1,z1=z+range+1,middle=y+range*.3f,top=middle+fade;
        float edge=Math.min(.95f,opacity*.01f+.48f)*strength,width=range*.006f;
        var look=new ZoneOverlay.Look(fill?opacity*.006f*strength:0,edge,width,.9f);
        out.floor(x0,y0,z0,x1,z1,rgb,look);
        for (int part=0;part<2;part++) {
            float low=part==0?y0:middle,high=part==0?middle:top;
            float above=1-part;
            wall(out,x0,z0,x1,z0,low,high,y0,rgb,look,above);
            wall(out,x0,z1,x1,z1,low,high,y0,rgb,look,above);
            wall(out,x0,z0,x0,z1,low,high,y0,rgb,look,above);
            wall(out,x1,z0,x1,z1,low,high,y0,rgb,look,above);
        }
    }
    private static void wall(ZoneOverlay.Builder out,float x0,float z0,float x1,float z1,float low,float high,float ground,int rgb,
                             ZoneOverlay.Look look,float above) {
        out.wall(x0,z0,x1,z1,low,high,ground,rgb,look,1,above,true);
    }

    /** How many complete layers of the pyramid stand below this place. */
    private static int levels(ClientLevel level,BlockPos at) {
        var pos=new BlockPos.MutableBlockPos();
        for (int layer=1;layer<=4;layer++) {
            if (at.getY()-layer<level.getMinY()) return layer-1;
            for (int dx=-layer;dx<=layer;dx++) for (int dz=-layer;dz<=layer;dz++)
                if (!level.getBlockState(pos.setWithOffset(at,dx,-layer,dz)).is(BlockTags.BEACON_BASE_BLOCKS)) return layer-1;
        }
        return 4;
    }

    static int hit(double x,double y) {
        int option=Menu.optionAt(x,y,OPT_Y,OPTIONS.length);
        if (option>=0) return OPT+option;
        if (Math.abs(y-COLOR_Y)<=32) {
            int choice=Menu.choiceAt(x,2);
            return choice<0?-1:choice==0?TrackerDialog.ACCENT:TrackerDialog.COLOR;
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
        options[0]=true;
        options[1]=true;
        custom=-1;
        opacity=25;
    }

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("beaconRange","false"));
        // The first version had a choice that did the same as the fill.
        options[0]=Boolean.parseBoolean(p.getProperty("beaconRange.fill","true")) && read(p,"beaconRange.mode",0,0,1)==0;
        options[1]=Boolean.parseBoolean(p.getProperty("beaconRange.hand","true"));
        custom=read(p,"beaconRange.custom",-1,-1,0xffffff);
        opacity=read(p,"beaconRange.opacity",25,10,80);
    }

    static void save(Properties p) {
        p.setProperty("beaconRange",Boolean.toString(enabled));
        p.remove("beaconRange.mode");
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
