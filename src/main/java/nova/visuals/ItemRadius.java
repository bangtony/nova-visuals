package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** A round field on the ground that shows how far the item in the hand works. */
final class ItemRadius extends Panel {
    private static final int HAND=0,OTHER=1;
    private final Options hands=add(new Options("hands",names("Main hand","Off hand"),icons(MenuIcon.HANDS,MenuIcon.SWAP),true,true));
    private final Slider own=add(new Slider("own","Other items"," m",0,48,0,1) {
        @Override String display() { return value==0?"Off":value+unit; }
    });
    private final Slider opacity=add(new Slider("opacity","Opacity","%",10,80,35,5));
    private final Tint tint=add(new Tint("color"));
    private final ZoneOverlay.Layer layer=new ZoneOverlay.Layer("Nova item radius");

    /** How far, and whether it works from the block one is looking at. */
    private record Reach(float metres,boolean block) {}
    private static final Reach NONE=new Reach(0,false);
    private ItemStack read;
    private int readOwn;
    private Reach reach=NONE;
    private float shown,radius;
    private double x,y,z;
    private long last;

    ItemRadius() {
        super("item_radius","Item Radius",MenuIcon.RADIUS,
                "Show how far the item in your hand works: explosives, sponges, potions and the special items of servers.",
                "radius range tnt crystal sponge trap радіус радиус трапка дезориентация динаміт динамит");
    }
    @Override void switched() { closed(); }
    @Override void changed() { read=null; }
    @Override void closed() {
        layer.close();
        read=null;
        reach=NONE;
        shown=0;
        last=0;
    }

    private Reach reach(ItemStack stack) {
        if (stack.isEmpty()) return NONE;
        // Servers give their special items a name.
        if (!ServerPolicy.limited(TrackerDialog.Widget.ITEM_RADIUS) && stack.has(DataComponents.CUSTOM_NAME)) {
            float metres=named(stack.getHoverName().getString().toLowerCase(Locale.ROOT));
            if (metres>0) return new Reach(metres,false);
        }
        if (stack.is(Items.TNT)) return new Reach(8,true);
        if (stack.is(Items.TNT_MINECART)) return new Reach(8,true);
        if (stack.is(Items.END_CRYSTAL)) return new Reach(12,true);
        if (stack.is(Items.RESPAWN_ANCHOR) || stack.is(ItemTags.BEDS)) return new Reach(10,true);
        if (stack.is(Items.SPONGE)) return new Reach(7,true);
        if (stack.is(Items.CONDUIT)) return new Reach(32,true);
        if (stack.is(Items.BELL)) return new Reach(32,true);
        if (stack.is(Items.JUKEBOX) || stack.is(Items.NOTE_BLOCK)) return new Reach(48,true);
        if (stack.is(Items.SPLASH_POTION)) return new Reach(4,true);
        if (stack.is(Items.LINGERING_POTION)) return new Reach(3,true);
        return own.value>0?new Reach(own.value,false):NONE;
    }
    /** The items of the popular servers, by a part of their names. */
    private static float named(String name) {
        if (name.contains("\u0434\u0435\u0437\u043e\u0440\u0438\u0435\u043d\u0442") || name.contains("disorient")) return 10;
        if (name.contains("\u044f\u0432\u043d\u0430\u044f \u043f\u044b\u043b\u044c")) return 10;
        if (name.contains("\u0441\u043c\u0435\u0440\u0447") || name.contains("tornado")) return 10;
        if (name.contains("\u0430\u0443\u0440\u0430") || name.contains("aura")) return 2;
        if (name.contains("\u0442\u0440\u0430\u043f\u043a\u0430") || name.equals("trap")) return 2;
        if (name.contains("\u0441\u043d\u0435\u0436\u043e\u043a") && name.contains("\u0437\u0430\u043c\u043e\u0440\u043e\u0437")) return 7;
        return 0;
    }
    private Reach find(LocalPlayer player) {
        var main=hands.on(HAND)?player.getMainHandItem():ItemStack.EMPTY;
        var stack=!main.isEmpty()?main:hands.on(OTHER)?player.getOffhandItem():ItemStack.EMPTY;
        if (stack!=read || readOwn!=own.value) {
            read=stack;
            readOwn=own.value;
            reach=reach(stack);
            if (reach.metres==0 && !main.isEmpty() && hands.on(OTHER)) reach=reach(player.getOffhandItem());
        }
        return reach;
    }

    private record Wanted(float radius,int rgb,int opacity) {}
    @Override void draw(LevelRenderState state,RenderTarget target) {
        var game=Minecraft.getInstance();
        var player=game.player;
        if (player==null) return;
        long now=System.nanoTime();
        double dt=last==0?0:Math.clamp((now-last)*1e-9,0.,.1);
        last=now;
        var reach=player.isAlive() && !player.isSpectator()?find(player):NONE;
        double tx,ty,tz;
        if (reach.block && game.hitResult instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK) {
            // An item that is placed or used works from the block in front of the one that is looked at.
            var at=hit.getBlockPos().relative(hit.getDirection());
            tx=at.getX()+.5;
            ty=at.getY()+.03;
            tz=at.getZ()+.5;
        } else {
            var at=player.getPosition(game.getDeltaTracker().getGameTimeDeltaPartialTick(false));
            tx=at.x;
            ty=at.y+.03;
            tz=at.z;
        }
        boolean on=reach.metres>0;
        // It appears at its place. After that it follows softly, but never trails behind a runner.
        double follow=shown==0 || Math.abs(tx-x)+Math.abs(ty-y)+Math.abs(tz-z)>12?1:reach.block?1-Math.exp(-18*dt):1;
        if (on) {
            x+=(tx-x)*follow;
            y+=(ty-y)*follow;
            z+=(tz-z)*follow;
            radius=reach.metres;
        }
        shown=HudText.toward(shown,on,dt,.20,.22);
        if (shown==0) return;
        var key=new Wanted(radius,tint.rgb(),opacity.value);
        layer.request(key,now,()->{
            var out=new ZoneOverlay.Builder();
            emit(out,key.radius,key.rgb,key.opacity);
            return out.build(0,0,0);
        });
        layer.draw(state,target,x,y,z,HudText.smooth(shown));
    }
    /** Around 0. The light goes up and down from the outline, so that it can be seen on a slope. */
    static void emit(ZoneOverlay.Builder out,float radius,int rgb,int opacity) {
        float strong=opacity*.01f;
        out.ring(0,radius,1.1f,Math.min(6,radius),rgb,new ZoneOverlay.Look(strong*.34f,Math.min(.95f,strong+.5f),.07f,.9f),
                new ZoneOverlay.Look(strong*.75f,Math.min(.95f,strong+.5f),.03f,.35f));
    }

    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.RADIUS; }
    int rgb() { return tint.rgb(); }
    int strength() { return opacity.value; }
}
