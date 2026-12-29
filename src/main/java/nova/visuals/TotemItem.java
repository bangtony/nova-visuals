package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.lwjgl.system.MemoryUtil;

/**
 * The totem of undying in the game with the picture of Totems.chosen: in the hand, in every slot, on the ground, in a frame and when it
 * saves somebody. The shape is the one the game makes from a flat texture. The texture has several pixels for each of the picture,
 * so that its edges stay even where a slot has no whole number of pixels for them.
 */
final class TotemItem extends AbstractTexture {
    private static final int S=Totems.SIDE,FINE=8,WIDE=S*FINE,LEVELS=4;
    private static final Identifier VANILLA=Identifier.withDefaultNamespace("totem_of_undying");
    private static int count;

    /** Made by a worker: the texture in all its sizes, and the shape. */
    private record Made(ByteBuffer[] levels,List<Side> sides) {
        void free() { for (var level:levels) MemoryUtil.memFree(level); }
    }
    private record Side(Direction way,Vector3f[] at,float[] u,float[] v) {}

    private static TotemItem now;
    private static int shown=-1,wanted=-1;
    private static CompletableFuture<Made> making;
    private static int[] pixels,making_;

    private final Identifier id;
    private final ItemQuads quads;
    private final Supplier<Vector3fc[]> extents;
    private final Material.Baked crumbs;

    /** Every item asks here, so it has to be over at once for all others. True when the totem of the player took the place of the model. */
    static boolean replace(ItemStackRenderState out,ItemStack stack,ItemDisplayContext how) {
        if (!Totems.enabled || !stack.is(Items.TOTEM_OF_UNDYING)) return false;
        if (!Totems.special && special(stack)) return false;
        var totem=current();
        if (totem==null) return false;
        out.appendModelIdentityElement(totem);
        var layer=out.newLayer();
        if (Totems.glint || stack.hasFoil()) {
            layer.setFoilType(ItemStackRenderState.FoilType.STANDARD);
            out.setAnimated();
            out.appendModelIdentityElement(ItemStackRenderState.FoilType.STANDARD);
        }
        layer.setQuads(totem.quads);
        layer.setUsesBlockLight(false);
        layer.setExtents(totem.extents);
        layer.setParticleMaterial(totem.crumbs);
        layer.setItemTransform(place(how));
        if (out instanceof TrackerPipelines.Gear gear) gear.pixels=S;
        return true;
    }
    /** A talisman of a server: it has a model or a text of its own. A name alone may come from an anvil. */
    private static boolean special(ItemStack stack) {
        var model=stack.get(DataComponents.ITEM_MODEL);
        return model!=null && !model.equals(VANILLA) || stack.has(DataComponents.CUSTOM_MODEL_DATA)
                || stack.has(DataComponents.LORE) && !stack.get(DataComponents.LORE).lines().isEmpty();
    }

    /** The same places as in item/generated of the game. */
    private static ItemTransform at(float turnY,float turnZ,float x,float y,float z,float size) {
        return new ItemTransform(new Vector3f(0,turnY,turnZ),new Vector3f(x/16,y/16,z/16),new Vector3f(size));
    }
    private static final ItemTransform GROUND=at(0,0,0,2,0,.5f),HEAD=at(180,0,0,13,7,1),THIRD=at(0,0,0,3,1,.55f),FIRST=at(-90,25,1.13f,3.2f,1.13f,.68f),FIXED=at(180,0,0,0,0,1);
    private static ItemTransform place(ItemDisplayContext how) {
        return switch(how) {
            case GROUND -> GROUND;
            case HEAD -> HEAD;
            case THIRD_PERSON_LEFT_HAND,THIRD_PERSON_RIGHT_HAND -> THIRD;
            case FIRST_PERSON_LEFT_HAND,FIRST_PERSON_RIGHT_HAND -> FIRST;
            case FIXED -> FIXED;
            default -> ItemTransform.NO_TRANSFORM;
        };
    }

    /** The one that is on the graphics card. A new one is made in the background, and the previous one stays until then. */
    private static TotemItem current() {
        if (making!=null && making.isDone()) {
            var done=making.join();
            making=null;
            var last=now;
            now=new TotemItem(done);
            pixels=making_;
            shown=wanted;
            // Something of this frame may still hold the last one.
            if (last!=null) retired.add(new Retired(last,System.nanoTime()+2_000_000_000L));
        }
        if (!retired.isEmpty() && System.nanoTime()>retired.getFirst().until) retired.removeFirst().totem.drop();
        if (shown!=Totems.revision && making==null) {
            var totem=Totems.chosen();
            if (totem!=null) {
                wanted=Totems.revision;
                int[] picture=totem.pixels();
                if (picture==pixels) shown=wanted;
                else {
                    making_=picture;
                    making=CompletableFuture.supplyAsync(()->make(picture),Workers.POOL);
                }
            }
        }
        return now;
    }
    private record Retired(TotemItem totem,long until) {}
    private static final ArrayList<Retired> retired=new ArrayList<>();
    static void release() {
        if (making!=null) making.thenAccept(Made::free);
        making=null;
        for (var old:retired) old.totem.drop();
        retired.clear();
        if (now!=null) now.drop();
        now=null;
        pixels=null;
        shown=-1;
    }
    private void drop() { Minecraft.getInstance().getTextureManager().release(id); }

    private TotemItem(Made made) {
        var device=RenderSystem.getDevice();
        texture=device.createTexture("Nova totem",GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_TEXTURE_BINDING,GpuFormat.RGBA8_UNORM,WIDE,WIDE,1,LEVELS);
        textureView=device.createTextureView(texture);
        // In the hand a pixel is as large as a fingertip and ends exactly at its edge. Far away the smaller sizes keep it calm.
        sampler=RenderSystem.getSamplerCache().getSampler(AddressMode.CLAMP_TO_EDGE,AddressMode.CLAMP_TO_EDGE,FilterMode.LINEAR,FilterMode.NEAREST,true);
        var encoder=device.createCommandEncoder();
        for (int i=0;i<LEVELS;i++) encoder.writeToTexture(texture,made.levels[i],i,0,0,0,WIDE>>i,WIDE>>i);
        made.free();
        id=Identifier.fromNamespaceAndPath("nova_visuals","totem_"+Integer.toHexString(System.identityHashCode(this))+"_"+count++);
        var mc=Minecraft.getInstance();
        mc.getTextureManager().register(id,this);
        // Whoever asks for the sprite of the item, such as its crumbs, gets the one of the game.
        var sprite=mc.getAtlasManager().getAtlasOrThrow(AtlasIds.ITEMS).getSprite(Identifier.withDefaultNamespace("item/totem_of_undying"));
        crumbs=new Material.Baked(sprite,false);
        var material=new BakedQuad.MaterialInfo(sprite,ChunkSectionLayer.CUTOUT,RenderTypes.itemCutout(id),RenderTypes.itemCutoutGlint(id),RenderTypes.itemCutoutGlintSpecial(id),-1,null,0);
        var all=new ArrayList<BakedQuad>(made.sides.size());
        for (var side:made.sides) all.add(new BakedQuad(side.at[0],side.at[1],side.at[2],side.at[3],UVPair.pack(side.u[0],side.v[0]),UVPair.pack(side.u[1],side.v[1]),
                UVPair.pack(side.u[2],side.v[2]),UVPair.pack(side.u[3],side.v[3]),side.way,material));
        quads=ItemQuads.split(all);
        var corners=CuboidItemModelWrapper.computeExtents(all);
        extents=()->corners;
    }

    // ---- On a worker ----
    private static Made make(int[] picture) {
        // The colors go on below the edge, or it would get a dark line.
        int[] full=picture.clone();
        for (int i=0;i<full.length;i++) if (full[i]==0) {
            int r=0,g=0,b=0,n=0;
            for (int y=Math.max(0,i/S-1);y<=Math.min(S-1,i/S+1);y++) for (int x=Math.max(0,i%S-1);x<=Math.min(S-1,i%S+1);x++) {
                int c=picture[y*S+x];
                if (c==0) continue;
                r+=c>>16&255;
                g+=c>>8&255;
                b+=c&255;
                n++;
            }
            if (n>0) full[i]=r/n<<16|g/n<<8|b/n;
        }
        var levels=new ByteBuffer[LEVELS];
        for (int level=0;level<LEVELS;level++) {
            int wide=WIDE>>level,fine=FINE>>level;
            var argb=new int[wide*wide];
            for (int y=0;y<wide;y++) for (int x=0;x<wide;x++) argb[y*wide+x]=full[y/fine*S+x/fine];
            levels[level]=PixelPatch.pack(argb,wide,0,0,wide,wide);
        }
        var sides=new ArrayList<Side>();
        float near=8.5f/16,far=7.5f/16;
        sides.add(side(Direction.SOUTH,0,1,0,1,near));
        sides.add(side(Direction.NORTH,0,1,0,1,far));
        // Where a pixel ends, the totem has an edge. Equal neighbors share one.
        for (int row=0;row<S;row++) for (int way=0;way<4;way++) {
            int from=-1;
            for (int k=0;k<=S;k++) {
                boolean open=k<S && (way<2?edge(picture,k,row,0,way==0?-1:1):edge(picture,row,k,way==2?-1:1,0));
                if (open && from<0) from=k;
                if (!open && from>=0) {
                    sides.add(edge(way,row,from,k,near,far));
                    from=-1;
                }
            }
        }
        return new Made(levels,sides);
    }
    private static boolean edge(int[] picture,int x,int y,int dx,int dy) {
        if (picture[y*S+x]==0) return false;
        int nx=x+dx,ny=y+dy;
        return nx<0 || ny<0 || nx>=S || ny>=S || picture[ny*S+nx]==0;
    }
    /** Front or back. The corners go around the way the game expects it, seen from outside. */
    private static Side side(Direction way,float left,float right,float low,float high,float z) {
        boolean front=way==Direction.SOUTH;
        float a=front?left:right,b=front?right:left;
        return new Side(way,new Vector3f[]{new Vector3f(a,high,z),new Vector3f(a,low,z),new Vector3f(b,low,z),new Vector3f(b,high,z)},
                new float[]{a,a,b,b},new float[]{1-high,1-low,1-low,1-high});
    }
    /** One edge: 0 up, 1 down, 2 left, 3 right. Its color comes from the middle of its pixels. */
    private static Side edge(int way,int row,int from,int to,float near,float far) {
        float a=from/(float)S,b=to/(float)S,mid=(row+.5f)/S;
        if (way<2) {
            float y=1-(way==0?row:row+1)/(float)S;
            float back=way==0?far:near,front=way==0?near:far;
            return new Side(way==0?Direction.UP:Direction.DOWN,new Vector3f[]{new Vector3f(a,y,back),new Vector3f(a,y,front),new Vector3f(b,y,front),new Vector3f(b,y,back)},
                    new float[]{a,a,b,b},new float[]{mid,mid,mid,mid});
        }
        float x=(way==2?row:row+1)/(float)S,back=way==2?far:near,front=way==2?near:far;
        return new Side(way==2?Direction.WEST:Direction.EAST,new Vector3f[]{new Vector3f(x,1-a,back),new Vector3f(x,1-b,back),new Vector3f(x,1-b,front),new Vector3f(x,1-a,front)},
                new float[]{mid,mid,mid,mid},new float[]{a,b,b,a});
    }

    // ---- When it saves somebody ----
    /** The lights that fly out of a totem get the colors of the picture. */
    static void color(Particle particle) {
        if (!Totems.enabled || !Totems.particles || pixels==null || !(particle instanceof SingleQuadParticle light)) return;
        var random=java.util.concurrent.ThreadLocalRandom.current();
        for (int i=0;i<24;i++) {
            int c=pixels[random.nextInt(Totems.PIXELS)],high=Math.max(c>>16&255,Math.max(c>>8&255,c&255));
            // The dark outline would give no light.
            if (c==0 || high<120) continue;
            light.setColor((c>>16&255)/255f,(c>>8&255)/255f,(c&255)/255f);
            return;
        }
    }
}
