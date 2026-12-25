package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Items;

/** Shows safe landing tiles and the ±8 block teleport region for a Chorus Fruit in Nova glass style. */
final class ChorusPreview extends Panel {
    private static final int RANGE=8;
    private static final int MAIN=0,OFF=1,ALWAYS=2;
    private static final int FLOOR=0,BOX=1;

    private final Options when=add(new Options("when",names("Main hand","Off hand","Always"),
            icons(MenuIcon.HANDS,MenuIcon.SWAP,MenuIcon.EYE),true,true,false));
    private final Options shape=add(new Options("shape",names("Safe floor","Volume box"),
            icons(MenuIcon.BLOCK,MenuIcon.CUBE),true,true));
    private final Slider opacity=add(new Slider("opacity","Opacity","%",10,80,38,5));
    private final Tint tint=add(new Tint("color"));
    private final ZoneOverlay.Layer layer=new ZoneOverlay.Layer("Nova chorus preview");

    private float shown;
    private long last;

    ChorusPreview() {
        super("chorus_preview","Chorus Preview",MenuIcon.CUBE,
                "Highlight the ±8 block Chorus Fruit teleport zone and safe landing surfaces in widget glass.",
                "chorus fruit preview teleport tp range хорус предпросмотр телепорт радиус");
    }

    @Override void switched() { closed(); }
    @Override void closed() {
        layer.close();
        shown=0;
        last=0;
    }

    private boolean holding(Minecraft game) {
        if (when.on(ALWAYS)) return true;
        var p=game.player;
        if (p==null) return false;
        return when.on(MAIN) && p.getMainHandItem().is(Items.CHORUS_FRUIT)
                || when.on(OFF) && p.getOffhandItem().is(Items.CHORUS_FRUIT);
    }

    @Override void draw(LevelRenderState state,RenderTarget target) {
        var game=Minecraft.getInstance();
        var player=game.player;
        ClientLevel level=game.level;
        if (player==null || level==null) return;
        long now=System.nanoTime();
        double dt=last==0?0:Math.clamp((now-last)*1e-9,0.,.1);
        last=now;
        boolean on=player.isAlive() && !player.isSpectator() && holding(game);
        shown=HudText.toward(shown,on,dt,.18,.20);
        if (shown==0) return;

        int bx=player.getBlockX(),by=player.getBlockY(),bz=player.getBlockZ();
        int rgb=tint.rgb();
        int settings=opacity.value|(shape.on(FLOOR)?1<<8:0)|(shape.on(BOX)?1<<9:0);
        long rev=ZoneOverlay.revision(bx,bz,RANGE+1);
        var key=new ZoneOverlay.Key(level,bx,by,bz,rev,rgb,settings);
        int op=opacity.value;
        boolean drawFloor=shape.on(FLOOR),drawBox=shape.on(BOX);
        layer.request(key,now,()->build(level,bx,by,bz,rgb,op,drawFloor,drawBox));
        layer.draw(state,target,bx,by,bz,HudText.smooth(shown));
    }

    private static ZoneOverlay.Mesh build(ClientLevel level,int bx,int by,int bz,int rgb,int opacity,boolean drawFloor,boolean drawBox) {
        var out=new ZoneOverlay.Builder();
        float strong=opacity*.01f;
        if (drawBox) {
            var boxLook=new ZoneOverlay.Look(strong*.06f,Math.min(.65f,strong+.18f),.018f,.25f);
            out.box(-RANGE,-RANGE,-RANGE,RANGE+1,RANGE+1,RANGE+1,rgb,boxLook);
        }
        if (drawFloor) {
            var pos=new BlockPos.MutableBlockPos();
            int minY=Math.max(level.getMinY()+1,by-RANGE);
            int maxY=Math.min(level.getMaxY()-2,by+RANGE);
            for (int dx=-RANGE;dx<=RANGE;dx++) {
                for (int dz=-RANGE;dz<=RANGE;dz++) {
                    float dist=(float)Math.hypot(dx,dz)/(RANGE*1.4142f);
                    float falloff=Math.clamp(1f-dist*.48f,.35f,1f);
                    var tile=new ZoneOverlay.Look(strong*.30f*falloff,Math.min(.88f,(strong+.26f)*falloff),.045f,.35f*falloff);
                    // Emit top-most safe landing surface near player height in this column (limit 2 per column to stay light).
                    int count=0;
                    for (int y=maxY;y>=minY && count<2;y--) {
                        pos.set(bx+dx,y,bz+dz);
                        var feet=level.getBlockState(pos);
                        if (feet.isSolid() || !feet.getFluidState().isEmpty()) continue;
                        pos.set(bx+dx,y+1,bz+dz);
                        var head=level.getBlockState(pos);
                        if (head.isSolid() || !head.getFluidState().isEmpty()) continue;
                        pos.set(bx+dx,y-1,bz+dz);
                        var floor=level.getBlockState(pos);
                        if (!floor.isSolid() || !floor.getFluidState().isEmpty()) continue;
                        out.floor(dx+.04f,y-by+.025f,dz+.04f,dx+.96f,dz+.96f,rgb,tile);
                        count++;
                        // Skip down a bit so adjacent stacked platforms don't blur together.
                        y-=2;
                    }
                }
            }
        }
        return out.build(bx,by,bz);
    }

    @Override void preview(GuiGraphicsExtractor g,double op,Appearance style) {
        int rgb=tint.rgb()&0xffffff;
        int alpha=(int)Math.round(Math.clamp(op*opacity.value*.01*255,16,255));
        int cells=7,cell=15,gap=2,total=cells*cell+(cells-1)*gap;
        int ox=(TrackerDialog.W-total)/2,oy=Menu.STAGE_Y+(STAGE_H-total)/2;
        if (shape.on(BOX)) {
            int pad=5;
            var pose=g.pose();
            pose.pushMatrix();
            pose.translate(ox-pad,oy-pad);
            TrackerGlass.scoreboard(pose,total+pad*2,total+pad*2,8,op);
            pose.popMatrix();
            g.nextStratum();
        }
        if (shape.on(FLOOR)) {
            int mid=cells/2;
            for (int gx=0;gx<cells;gx++) for (int gz=0;gz<cells;gz++) {
                float d=(float)Math.hypot(gx-mid,gz-mid)/(mid*1.4142f);
                float falloff=Math.clamp(1f-d*.5f,.30f,1f);
                int a=Math.round(alpha*falloff);
                int x=ox+gx*(cell+gap),y=oy+gz*(cell+gap);
                g.fill(x,y,x+cell,y+cell,(a<<24)|rgb);
                int edge=Math.min(255,Math.round(a*1.45f));
                if (gx==mid && gz==mid) g.fill(x+4,y+4,x+cell-4,y+cell-4,(edge<<24)|0xffffff);
            }
        }
    }
}
