package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.Future;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

/**
 * The winter clearing behind the players of the lobby, made of the blocks of the game: a lit cabin, the tree, presents, banners
 * and hills in the mist. It is built once in the background and stays on the graphics card, only its shader moves. The ground of the
 * players is at the height 0, the first of them stand at z=0, and the camera looks towards negative z.
 */
final class LobbyScene {
    /** The camera: how far from the players, how high, and how many units of the card a block at their place has. */
    static final float AWAY=6,EYE=1.32f,BLOCK=270;
    /** The furthest place of the camera, when many players have come. What only it can see belongs to the clearing too. */
    private static final float FAR=13.5f;
    private static final Identifier SHADER=id("core/lobby_scene"),FLAKES=id("core/lobby_flakes");
    static final RenderPipeline SOLID=scene("lobby_scene",new ColorTargetState(Optional.empty(),GpuFormat.RGBA8_UNORM,ColorTargetState.WRITE_ALL),true),
            GLOW=scene("lobby_glow",new ColorTargetState(new BlendFunction(BlendFactor.ONE_MINUS_DST_COLOR,BlendFactor.ONE,BlendFactor.ZERO,BlendFactor.ONE)),false);
    static final RenderPipeline SNOW=RenderPipeline.builder().withLocation(id("pipeline/lobby_flakes"))
            .withVertexShader(FLAKES).withFragmentShader(FLAKES)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT)).withCull(false).build();
    private static final int COUNT=1100;

    /** The same things as the moon sees them. */
    static final RenderPipeline CAST=RenderPipeline.builder().withLocation(id("pipeline/lobby_cast"))
            .withVertexShader(SHADER).withFragmentShader(id("core/scene_cast"))
            .withVertexBinding(0,corner())
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
            .withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.RGBA8_UNORM,ColorTargetState.WRITE_ALL)).withCull(false).build();

    private static VertexFormat corner() {
        return VertexFormat.builder(0)
                .addAttribute("Position",GpuFormat.RGB32_FLOAT)
                .addAttribute("Sprite",GpuFormat.RG32_FLOAT)
                .addAttribute("Tint",GpuFormat.RGBA8_UNORM)
                .addAttribute("Light",GpuFormat.RGBA8_UNORM).build();
    }
    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("nova_visuals",path); }
    private static RenderPipeline scene(String name,ColorTargetState color,boolean depth) {
        return RenderPipeline.builder().withLocation(id("pipeline/"+name))
                .withVertexShader(SHADER).withFragmentShader(SHADER)
                .withVertexBinding(0,corner())
                .withBindGroupLayout(BindGroupLayout.builder()
                        .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                        .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                        .withUniform("Blocks",UniformType.COMBINED_IMAGE_SAMPLER)
                        .withUniform("Shadow",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Most",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Least",UniformType.COMBINED_IMAGE_SAMPLER)
                        .withUniform("Sun",UniformType.UNIFORM_BUFFER).build())
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,depth))
                .withColorTargetState(color).withCull(false).build();
    }

    private final Future<Builder> job;
    private GpuBuffer buffer;
    /** The first quads are blocks, the ones after them are light. */
    private int solid,quads;
    private boolean closed;

    LobbyScene() {
        var atlas=Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        var sprites=new TextureAtlasSprite[Sprite.values().length];
        for (var sprite:Sprite.values()) sprites[sprite.ordinal()]=atlas.getSprite(Identifier.withDefaultNamespace("block/"+sprite.name().toLowerCase(Locale.ROOT)));
        job=Workers.POOL.submit(()->new Builder(sprites).build());
    }
    /** Main thread, outside of a pass. False as long as the blocks are on their way. */
    boolean prepare() {
        if (buffer!=null) {
            EffectQuads.prepare(6*Math.max(quads,COUNT));
            return true;
        }
        if (closed || !job.isDone()) return false;
        Builder done;
        try { done=job.get(); }
        catch (Exception failed) {
            closed=true;
            return false;
        }
        var device=RenderSystem.getDevice();
        buffer=device.createBuffer(()->"Nova lobby blocks",GpuBuffer.USAGE_VERTEX|GpuBuffer.USAGE_COPY_DST,4L*done.at);
        ByteBuffer bytes=MemoryUtil.memAlloc(4*done.at);
        try {
            bytes.asIntBuffer().put(done.data,0,done.at);
            device.createCommandEncoder().writeToBuffer(buffer.slice(),bytes);
        } finally { MemoryUtil.memFree(bytes); }
        solid=done.solid;
        quads=done.at/(4*Builder.VERTEX);
        EffectQuads.prepare(6*Math.max(quads,COUNT));
        return true;
    }
    // DynamicUniforms compares with the objects that it has got last, so these belong to the scene alone.
    private final Matrix4f view=new Matrix4f(),numbers=new Matrix4f();
    private final Vector4f color=new Vector4f();
    private final Vector3f offset=new Vector3f();
    private final Vector4f row=new Vector4f();

    /** Begins a frame. The camera has gone back by so many blocks, and the presents have made room for more players, from 0 to 1. */
    void begin(Vector3f eye,Vector4f accent,float seconds,float way,float back,float room) {
        color.set(accent.x,accent.y,accent.z,way);
        offset.set(-eye.x,-eye.y,-eye.z);
        numbers.zero().m00(seconds).m13(room).m33(back);
        view.zero();
    }
    /** A place on the snow. You are 0, the friend whose lobby it is 1, and up to five others follow. The light is the one of an arrival. */
    void stand(int i,float x,float z,float there,float real,float light) {
        if (i==0) numbers.m02(light).m10(x).m30(z).m32(1);
        else if (i==1) numbers.m03(light).m11(x).m31(z).m01(real).m12(there).m32(2);
        else {
            row.set(x,z,there*(.35f+.65f*real),light);
            if (i<6) view.setColumn(i-2,row);
            else numbers.setColumn(2,row);
            numbers.m32(i+1);
        }
    }
    void cast(RenderPass pass) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(CAST));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(view,color,offset,numbers));
        pass.setVertexBuffer(0,buffer.slice());
        // The last quad of the solid ones is the sky.
        EffectQuads.draw(pass,0,solid-1);
    }
    /** The blocks. The projection is already set. */
    void draw(RenderPass pass,SceneLight light) {
        var game=Minecraft.getInstance();
        pass.setPipeline(RenderSystem.getCompiledPipeline(SOLID));
        light.tell(pass);
        var atlas=game.getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        pass.setUniform("Blocks",atlas.getTextureView(),atlas.getSampler());
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(view,color,offset,numbers));
        pass.setVertexBuffer(0,buffer.slice());
        EffectQuads.draw(pass,0,solid);
    }
    /** The light around lamps and the snow, after the players. */
    void light(RenderPass pass,SceneLight light) {
        var written=RenderSystem.getDynamicUniforms().writeTransform(view,color,offset,numbers);
        var atlas=Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        pass.setPipeline(RenderSystem.getCompiledPipeline(GLOW));
        light.tell(pass);
        pass.setUniform("Blocks",atlas.getTextureView(),atlas.getSampler());
        pass.setUniform("DynamicTransforms",written);
        pass.setVertexBuffer(0,buffer.slice());
        EffectQuads.draw(pass,solid,quads-solid);
        pass.setPipeline(RenderSystem.getCompiledPipeline(SNOW));
        pass.setUniform("DynamicTransforms",written);
        pass.draw(6*COUNT,1,0,0);
    }
    void close() {
        closed=true;
        job.cancel(false);
        if (buffer!=null) buffer.close();
        buffer=null;
    }

    private enum Sprite {
        SNOW, STONE, COBBLESTONE, GRAVEL, SPRUCE_LOG, SPRUCE_LOG_TOP, STRIPPED_SPRUCE_LOG, SPRUCE_LEAVES, SPRUCE_PLANKS, DARK_OAK_PLANKS,
        SPRUCE_DOOR_BOTTOM, SPRUCE_DOOR_TOP, BRICKS, LANTERN, WHITE_WOOL, WHITE_CONCRETE, CARVED_PUMPKIN, PUMPKIN_SIDE, PUMPKIN_TOP, GLOWSTONE, GOLD_BLOCK
    }

    /** Builds the blocks, their light and their faces. Worker thread. */
    private static final class Builder {
        private static final int VERTEX=7;
        /** What the shader does with a face, see lobby_scene.vsh. */
        private static final int PLAIN=0,LIT=1,BLINK=2,CLOTH=3,SIGN=4,FLYER=5,GROUND=6,SKY=7,HALO=8,SPARK=9,FIRE=10,GIFT=11;
        private static final int X0=-36,X1=46,Z0=-50,Z1=10,Y0=-4,Y1=24,W=X1-X0,D=Z1-Z0,T=Y1-Y0;
        private static final byte AIR=0,WHITE=1,ROCK=2,LOG=3,LEAVES=4,PLANKS=5,ROOF=6,BRICK=7,PATH=8,COBBLE=9;
        private static final int NEEDLES=0x6f9f72,PURE=0xffffff;
        /** Warm yellow, and the colors of the small lamps. */
        private static final int WARM=0xffb257;
        private static final int[] BULBS={0xff4d5e,0x5dffa0,0x58b7ff,0xffd257,0xff6fe0};

        private record Lamp(float x,float y,float z,float r,float g,float b,float reach) {}
        private record Halo(float x,float y,float z,float size,int rgb,int kind,float strength) {}

        private final TextureAtlasSprite[] sprites;
        private final byte[] cells=new byte[W*D*T];
        private final ArrayList<Lamp> lamps=new ArrayList<>();
        private final ArrayList<Halo> halos=new ArrayList<>();
        /** Round shadows of small things on the snow: x, z, radius, strength. */
        private final ArrayList<float[]> shadows=new ArrayList<>();
        private int[] data=new int[52000*4*VERTEX];
        private int at,solid;

        Builder(TextureAtlasSprite[] sprites) { this.sprites=sprites; }

        private static boolean inside(int x,int y,int z) { return x>=X0 && x<X1 && y>=Y0 && y<Y1 && z>=Z0 && z<Z1; }
        private static int index(int x,int y,int z) { return ((y-Y0)*D+z-Z0)*W+x-X0; }
        private byte get(int x,int y,int z) { return inside(x,y,z)?cells[index(x,y,z)]:AIR; }
        private void set(int x,int y,int z,byte what) { if (inside(x,y,z)) cells[index(x,y,z)]=what; }
        private static float chance(int x,int y,int z) {
            int h=x*374761393+y*668265263+z*1274126177;
            h=(h^h>>>13)*1103515245;
            return ((h^h>>>16)&0xffff)/65536f;
        }
        private static double smooth(double t) {
            t=Math.clamp(t,0.,1.);
            return t*t*(3-2*t);
        }

        Builder build() {
            land();
            cabin();
            hut(10,-19,6,5);
            hut(-20,-25,6,5);
            forest();
            // Lamps first: everything after them is lit by them.
            posts();
            // What is near comes first, so that nothing behind it has to be computed.
            presents();
            tree(TREE_X,TREE_Z);
            details();
            flyer();
            ground();
            banners();
            blocks();
            sky();
            solid=at/(4*VERTEX);
            Layers.part(data,solid,VERTEX);
            for (var h:halos) halo(h);
            return this;
        }

        // ---- The land ----
        /** The height of the snow. In front it is flat, at the sides it rises, and far away there are hills. */
        private static int height(int x,int z) {
            double side=smooth((Math.abs(x+.5)-8.5)/9)*3.2,back=smooth((-z-15)/9.)*1.3;
            double far=smooth((-z-25)/15.),ridge=6.2+3.4*Math.sin(x*.21+1.9)+1.9*Math.sin(x*.47+.4)+1.2*Math.sin(x*.93+z*.31);
            // The valley in the middle leaves the sky free.
            ridge*=.42+.58*smooth((Math.abs(x+1)-3)/13.);
            double wave=.55*Math.sin(x*.62+z*.41)+.45*Math.sin(x*.33-z*.57+2);
            double near=side+back+wave*smooth((Math.hypot(x*.9,Math.min(z,2)+2)-7)/6);
            return (int)Math.round(near+far*ridge*.9);
        }
        private void land() {
            for (int z=Z0;z<Z1;z++) for (int x=X0;x<X1;x++) {
                int top=height(x,z)-1;
                for (int y=Y0;y<=top;y++) set(x,y,z,y>top-2 && !(top>7 && chance(x,y,z)<.22f)?WHITE:ROCK);
            }
        }
        private int top(int x,int z) {
            int y=Y1-1;
            while (y>=Y0 && get(x,y,z)==AIR) y--;
            return y+1;
        }
        private void spruce(int x,int z,int tall) {
            int from=top(x,z);
            for (int y=0;y<tall;y++) set(x,from+y,z,LOG);
            for (int y=2;y<=tall+1;y++) {
                int left=tall+1-y,wide=left==0?0:Math.min(3,left%2==0?1+left/3:left/3);
                for (int dz=-wide;dz<=wide;dz++) for (int dx=-wide;dx<=wide;dx++) {
                    if (wide>0 && Math.abs(dx)+Math.abs(dz)>wide+(wide>1?1:0) || get(x+dx,from+y,z+dz)!=AIR) continue;
                    set(x+dx,from+y,z+dz,LEAVES);
                }
            }
        }
        private void forest() {
            int[][] at={{14,-10,8},{18,-18,10},{16,-22,9},{-13,-13,9},{-3,-26,4},{-12,-25,9},{-15,-19,10},{3,-27,4},{8,-27,4},{-17,-27,9},
                    {-16,-11,8},{20,-16,10},{-20,-16,10},{23,-22,9},{-27,-21,10},{27,-28,10},{-30,-30,9},{31,-23,9},{35,-30,10},{-33,-26,9}};
            for (var t:at) spruce(t[0],t[1],t[2]);
            for (int i=0;i<34;i++) {
                int x=(int)(-27+54*chance(i,1,3)),z=(int)(-31-15*chance(i,2,7));
                // The moon stands there.
                double way=x/(double)(AWAY-z);
                if (way<.16 || way>.42) spruce(x,z,4+(int)(3*chance(i,3,5)));
            }
            // Behind them, only seen when the camera goes back.
            for (int i=0;i<22;i++) {
                int side=i%3==0?-1:1,x=side*(int)(26+(side<0?8:17)*chance(i,4,9)),z=(int)(-24-22*chance(i,6,1));
                double way=x/(double)(AWAY-z);
                if (way<.10 || way>.52) spruce(x,z,4+(int)(4*chance(i,8,3)));
            }
        }

        // ---- The cabin ----
        private static final int CABIN_X=-10,CABIN_Z=-20,CABIN_W=7,CABIN_D=5;
        private void cabin() {
            int x0=CABIN_X,x1=x0+CABIN_W-1,z0=CABIN_Z,z1=z0+CABIN_D-1;
            for (int z=z0-1;z<=z1+11;z++) for (int x=x0-1;x<=x1+1;x++) for (int y=Y0;y<Y1;y++) set(x,y,z,y<0?WHITE:AIR);
            for (int z=z0;z<=z1;z++) for (int x=x0;x<=x1;x++) {
                boolean wall=x==x0 || x==x1 || z==z0 || z==z1,corner=(x==x0 || x==x1) && (z==z0 || z==z1);
                if (wall) for (int y=0;y<3;y++) set(x,y,z,corner?LOG:y==0?COBBLE:PLANKS);
            }
            // The gable looks towards the players.
            int middle=x0+CABIN_W/2;
            for (int k=0;k<4;k++) for (int z=z0-1;z<=z1+1;z++) {
                set(middle-4+k,3+k-1,z,ROOF);
                set(middle+4-k,3+k-1,z,ROOF);
                if (k>0) for (int x=middle-4+k+1;x<=middle+3-k;x++) if (z==z0 || z==z1) set(x,2+k,z,PLANKS);
            }
            for (int z=z0-1;z<=z1+1;z++) set(middle,6,z,ROOF);
            for (int y=3;y<8;y++) set(middle+2,y,z0+1,BRICK);
            for (int z=z1+1;z<=-4;z++) for (int i=0;i<2;i++) set(path(z)+i,-1,z,PATH);
        }
        private record Hut(float x,float y,float z,int w) {}
        private final ArrayList<Hut> huts=new ArrayList<>();
        /** A smaller cabin further away on the hill. */
        private void hut(int x0,int z0,int w,int d) {
            int x1=x0+w-1,z1=z0+d-1,y0=height(x0+w/2,z1);
            for (int z=z0-1;z<=z1+3;z++) for (int x=x0-1;x<=x1+1;x++) for (int y=Y0;y<Y1;y++) if (y<y0+7) set(x,y,z,y<y0?WHITE:AIR);
            for (int z=z0;z<=z1;z++) for (int x=x0;x<=x1;x++) {
                boolean corner=(x==x0 || x==x1) && (z==z0 || z==z1);
                if (x==x0 || x==x1 || z==z0 || z==z1) for (int y=0;y<3;y++) set(x,y0+y,z,corner?LOG:y==0?COBBLE:PLANKS);
            }
            for (int k=0;k<=w/2;k++) for (int z=z0-1;z<=z1+1;z++) {
                set(x0-1+k,y0+2+k,z,ROOF);
                set(x1+1-k,y0+2+k,z,ROOF);
                if (z==z0 || z==z1) for (int x=x0+k;x<=x1-k;x++) set(x,y0+2+k,z,PLANKS);
            }
            for (int y=3;y<7;y++) set(x1-1,y0+y,z0+1,BRICK);
            huts.add(new Hut(x0,y0,z1+1,w));
            lamp(x0+w*.5f,y0+1.5f,z1+1.8f,WARM,1.6f,2.6f);
        }
        /** Where the path from the door is at this depth. */
        private static int path(int z) { return CABIN_X+CABIN_W/2+Math.round((z-CABIN_Z-CABIN_D)*.36f); }

        // ---- Light ----
        private void lamp(float x,float y,float z,int rgb,float power,float reach) {
            lamps.add(new Lamp(x,y,z,(rgb>>16&255)/255f*power,(rgb>>8&255)/255f*power,(rgb&255)/255f*power,reach));
        }
        private final float[] lit=new float[3];
        /** The evening sky from above, a weak moon from the right, and all lamps. */
        private void shine(float x,float y,float z,float nx,float ny,float nz,float open) {
            float up=.5f+.5f*ny,moon=Math.max(0,.46f*nx+.62f*ny+.64f*nz);
            float sky=(.30f+.42f*up)*open;
            lit[0]=sky*.70f+moon*.30f*open;
            lit[1]=sky*.78f+moon*.33f*open;
            lit[2]=sky*1.20f+moon*.42f*open;
            for (var l:lamps) {
                float dx=l.x-x,dy=l.y-y,dz=l.z-z,far=dx*dx+dy*dy+dz*dz;
                if (far>l.reach*l.reach*9) continue;
                float d=(float)Math.sqrt(far)+1e-3f,facing=Math.max(0,.28f+.72f*(dx*nx+dy*ny+dz*nz)/d),q=d/l.reach,fall=facing/(1+4*q*q)*(1-Math.min(1,q/3))*(.45f+.55f*open);
                lit[0]+=l.r*fall;
                lit[1]+=l.g*fall;
                lit[2]+=l.b*fall;
            }
        }

        // ---- Faces ----
        private static final int[][] FACES={{0,1,0},{0,-1,0},{0,0,1},{1,0,0},{-1,0,0}};
        private static final int[][][] CORNERS={
                {{0,1,0},{0,1,1},{1,1,1},{1,1,0}},{{0,0,1},{0,0,0},{1,0,0},{1,0,1}},{{0,1,1},{0,0,1},{1,0,1},{1,1,1}},
                {{1,1,1},{1,0,1},{1,0,0},{1,1,0}},{{0,1,0},{0,0,0},{0,0,1},{0,1,1}}};
        private static final int[][] PICTURE={{0,0},{0,1},{1,1},{1,0}};

        private void vertex(float x,float y,float z,float u,float v,int rgb,float opacity,float r,float g,float b,int kind) {
            if (at+VERTEX>data.length) data=Arrays.copyOf(data,2*data.length);
            data[at++]=Float.floatToRawIntBits(x);
            data[at++]=Float.floatToRawIntBits(y);
            data[at++]=Float.floatToRawIntBits(z);
            data[at++]=Float.floatToRawIntBits(u);
            data[at++]=Float.floatToRawIntBits(v);
            data[at++]=rgb>>16&255|rgb&0xff00|(rgb&255)<<16|Math.round(255*Math.clamp(opacity,0f,1f))<<24;
            // Light may be brighter than one, so the shader doubles it.
            data[at++]=half(r)|half(g)<<8|half(b)<<16|kind<<24;
        }
        private static int half(float v) { return Math.round(255*Math.clamp(v*.5f,0f,1f)); }

        /** Nobody ever sees these sides: the camera stays near the middle and looks away from the front. */
        private static boolean hidden(int face,float x) { return face==3 && x>1.6f || face==4 && x<-1.6f; }
        private void blocks() {
            for (int z=Z1-1;z>=Z0;z--) for (int y=Y0;y<Y1;y++) for (int x=X0;x<X1;x++) {
                byte what=get(x,y,z);
                if (what==AIR) continue;
                // Only what can be on the card.
                float away=FAR-z;
                if (away<=0 || beside(x,z) || y>EYE+1+away*.36f+3) continue;
                if (what==WHITE && y==-1 && flat(x,z)) continue;
                for (int face=0;face<5;face++) {
                    if (hidden(face,face==3?x+1:x) || face==1 && y<2) continue;
                    // ground() draws it. Two surfaces at one height would take turns with every move of the camera.
                    if (face==0 && y==-1 && flat(x,z)) continue;
                    byte next=get(x+FACES[face][0],y+FACES[face][1],z+FACES[face][2]);
                    if (next!=AIR && (next!=LEAVES || what==LEAVES)) continue;
                    face(x,y,z,face,what);
                }
                if (what==LEAVES && get(x,y+1,z)==AIR && chance(x,y,z)<.86f) cap(x,y+1,z,.13f+.06f*chance(z,y,x));
                if ((what==ROOF || what==BRICK) && get(x,y+1,z)==AIR) cap(x,y+1,z,.25f);
            }
        }
        /** Never on the card, wherever the camera is. It looks further to the right, when the players make room for a panel. */
        private static boolean beside(int x,int z) {
            float away=FAR-z;
            return x+.5f>Math.max(away*.70f,(AWAY-z)*.74f)+2.2f || -x-.5f>Math.max(away*.54f,(AWAY-z)*.74f)+2.2f;
        }
        private Sprite sprite(byte what,int face) {
            return switch(what) {
                case ROCK -> Sprite.STONE;
                case LOG -> face<2?Sprite.SPRUCE_LOG_TOP:Sprite.SPRUCE_LOG;
                case LEAVES -> Sprite.SPRUCE_LEAVES;
                case PLANKS -> Sprite.SPRUCE_PLANKS;
                case ROOF -> Sprite.DARK_OAK_PLANKS;
                case BRICK -> Sprite.BRICKS;
                case PATH -> Sprite.GRAVEL;
                case COBBLE -> Sprite.COBBLESTONE;
                default -> Sprite.SNOW;
            };
        }
        private void face(int x,int y,int z,int face,byte what) {
            var picture=sprites[sprite(what,face).ordinal()];
            var n=FACES[face];
            float[] open=new float[4];
            for (int i=0;i<4;i++) open[i]=open(x,y,z,face,CORNERS[face][i]);
            int first=open[0]+open[2]>=open[1]+open[3]?0:1,tint=what==LEAVES?NEEDLES:PURE;
            for (int k=0;k<4;k++) {
                int i=(k+first)%4;
                var c=CORNERS[face][i];
                shine(x+c[0],y+c[1],z+c[2],n[0],n[1],n[2],open[i]);
                vertex(x+c[0],y+c[1],z+c[2],picture.getU(PICTURE[i][0]),picture.getV(PICTURE[i][1]),tint,1,lit[0],lit[1],lit[2],PLAIN);
            }
        }
        /** How free a corner is, from the four cells that touch it. */
        private float open(int x,int y,int z,int face,int[] corner) {
            var n=FACES[face];
            int closed=0,a=n[0]!=0?1:0,b=n[2]!=0?1:2;
            for (int i=0;i<4;i++) {
                int[] p={x+n[0],y+n[1],z+n[2]};
                if ((i&1)!=0) p[a]+=corner[a]*2-1;
                if ((i&2)!=0) p[b]+=corner[b]*2-1;
                byte c=get(p[0],p[1],p[2]);
                if (c!=AIR) closed+=c==LEAVES?1:2;
            }
            return 1-.085f*Math.min(6,closed);
        }
        /** Snow that lies on something. */
        private void cap(float x,float y,float z,float high) { box(x-.02f,y,z-.02f,x+1.02f,y+high,z+1.02f,Sprite.SNOW,PURE,PLAIN,1); }

        /** The snow around the players in small pieces, so that shadows and the light of lamps are soft on it. */
        private static boolean flat(int x,int z) { return x>=-10 && x<10 && z>=-11 && height(x,z)==0; }
        private void ground() {
            final int n=4;
            var snow=sprites[Sprite.SNOW.ordinal()];
            var gravel=sprites[Sprite.GRAVEL.ordinal()];
            for (int z=-11;z<Z1;z++) for (int x=-10;x<10;x++) {
                if (!flat(x,z) || get(x,0,z)!=AIR) continue;
                if (beside(x,z)) continue;
                boolean path=get(x,-1,z)==PATH;
                var picture=path?gravel:snow;
                for (int j=0;j<n;j++) for (int i=0;i<n;i++) for (int k=0;k<4;k++) {
                    var c=CORNERS[0][k];
                    float u=(i+c[0])/(float)n,v=(j+c[2])/(float)n,px=x+u,pz=z+v,open=1;
                    for (var s:shadows) {
                        float q=(float)Math.hypot(px-s[0],pz-s[1])/s[2];
                        if (q<1) open-=s[3]*(1-q*q)*(1-q*q);
                    }
                    if (get((int)Math.floor(px-.5f),0,(int)Math.floor(pz-.5f))!=AIR || get((int)Math.floor(px+.5f),0,(int)Math.floor(pz-.5f))!=AIR) open-=.22f;
                    // The shadows of the presents, which can be in two places: how much light is left beside them in each.
                    int home=255,aside=255;
                    for (int g=0;g<LOOSE;g++) {
                        home=Math.min(home,shade(px,pz,GIFTS[g],0));
                        aside=Math.min(aside,shade(px,pz,GIFTS[g],Math.copySign(ROOM,GIFTS[g][0])));
                    }
                    shine(px,0,pz,0,1,0,Math.max(.25f,open));
                    float r=path?.847f:1,g=path?.863f:1,b=path?.941f:1;
                    vertex(px,0,pz,picture.getU(u),picture.getV(v),home<<16|aside<<8,1,lit[0]*r,lit[1]*g,lit[2]*b,GROUND);
                }
            }
        }
        private static int shade(float x,float z,float[] gift,float moved) {
            float q=(float)Math.hypot(x-gift[0]-moved,z-gift[1])/(gift[2]*1.15f),k=Math.max(0,1-q*q);
            return Math.round(255*(1-.50f*k*k));
        }
        private void sky() {
            for (int k=0;k<4;k++) vertex((PICTURE[k][0]*2-1)*120,PICTURE[k][1]==0?90:-30,-95,PICTURE[k][0],PICTURE[k][1],PURE,1,1,1,1,SKY);
        }

        // ---- Small things ----
        /** Parts of a block, in blocks. The picture keeps the size of its pixels. */
        private void box(float x0,float y0,float z0,float x1,float y1,float z1,Sprite sprite,int rgb,int kind,float open) {
            var picture=sprites[sprite.ordinal()];
            float w=Math.min(1,x1-x0),h=Math.min(1,y1-y0),d=Math.min(1,z1-z0);
            float[][] ends={{x0,y0,z0},{x1,y1,z1}};
            for (int face=0;face<5;face++) {
                if (kind!=FLYER && hidden(face,face==3?x1:x0) || face==1 && y0<EYE && kind!=FLYER) continue;
                var n=FACES[face];
                float wide=face>2?d:w,high=face<2?d:h;
                for (int i=0;i<4;i++) {
                    var c=CORNERS[face][i];
                    float x=ends[c[0]][0],y=ends[c[1]][1],z=ends[c[2]][2];
                    if (kind==LIT || kind==BLINK || kind==SIGN || kind==FIRE) lit[0]=lit[1]=lit[2]=1;
                    else shine(x,y,z,n[0],n[1],n[2],open*(face>1 && c[1]==0?.80f:1));
                    vertex(x,y,z,picture.getU(PICTURE[i][0]*wide),picture.getV(PICTURE[i][1]*high),rgb,1,lit[0],lit[1],lit[2],kind);
                }
            }
        }
        private void block(float x,float y,float z,float size,Sprite front,Sprite side,Sprite top,float open) {
            float h=size*.5f;
            for (int face=0;face<5;face++) {
                if (face==1 || hidden(face,x)) continue;
                var picture=sprites[(face==0?top:face==2?front:side).ordinal()];
                var n=FACES[face];
                for (int i=0;i<4;i++) {
                    var c=CORNERS[face][i];
                    float px=x+(c[0]*2-1)*h,py=y+c[1]*size,pz=z+(c[2]*2-1)*h;
                    shine(px,py,pz,n[0],n[1],n[2],open*(face>1 && c[1]==0?.78f:1));
                    vertex(px,py,pz,picture.getU(PICTURE[i][0]),picture.getV(PICTURE[i][1]),PURE,1,lit[0],lit[1],lit[2],PLAIN);
                }
            }
        }
        private void bulb(float x,float y,float z,float size,int rgb,float halo) {
            float h=size*.5f;
            box(x-h,y-h,z-h,x+h,y+h,z+h,Sprite.WHITE_CONCRETE,rgb,BLINK,1);
            halos.add(new Halo(x,y,z+h+.01f,halo,rgb,SPARK,.75f));
        }
        private void lantern(float x,float y,float z,float size) {
            float a=.19f*size,b=.125f*size;
            box(x-a,y,z-a,x+a,y+.44f*size,z+a,Sprite.GLOWSTONE,0xffe0a8,LIT,1);
            box(x-a-.02f,y-.04f,z-a-.02f,x+a+.02f,y+.02f,z+a+.02f,Sprite.DARK_OAK_PLANKS,0x8a8fa8,PLAIN,1);
            box(x-a-.02f,y+.42f*size,z-a-.02f,x+a+.02f,y+.5f*size,z+a+.02f,Sprite.DARK_OAK_PLANKS,0x8a8fa8,PLAIN,1);
            box(x-b,y+.5f*size,z-b,x+b,y+.62f*size,z+b,Sprite.DARK_OAK_PLANKS,0x8a8fa8,PLAIN,1);
            halos.add(new Halo(x,y+.22f*size,z+a+.05f,1.5f*size,WARM,HALO,.70f));
        }
        /** Small lamps on a wire that hangs between two places. */
        private void string(float x0,float y0,float z0,float x1,float y1,float z1,float hang,int count,int seed,float size) {
            int parts=count*2;
            float ox=x0,oy=y0,oz=z0;
            for (int i=1;i<=parts;i++) {
                float t=i/(float)parts,x=x0+(x1-x0)*t,y=y0+(y1-y0)*t-hang*4*t*(1-t),z=z0+(z1-z0)*t,h=.018f;
                box(Math.min(ox,x),Math.min(oy,y)-h,Math.min(oz,z)-h,Math.max(ox,x),Math.max(oy,y)+h,Math.max(oz,z)+h,Sprite.DARK_OAK_PLANKS,0x565b78,PLAIN,1);
                if (i%2==1) {
                    int rgb=BULBS[(i/2+seed)%BULBS.length];
                    bulb(x,y-.085f,z,size,rgb,.42f);
                    if (i%6==1) lamp(x,y-.1f,z+.1f,rgb,.35f,1.1f);
                }
                ox=x;
                oy=y;
                oz=z;
            }
        }

        private static final float TREE_X=4.9f,TREE_Z=-7.6f;
        private static final float[][] POSTS={{-7.4f,-8.2f},{-4.0f,-9.0f},{-.88f,-8.2f},{.88f,-8.2f},{6.9f,-9.6f},{9.8f,-8.0f},{-9.8f,-7.0f}};
        /** The post before each one, from which the lamps hang. */
        private static final int[] BEFORE={-1,0,1,2,3,4,0};
        private void posts() {
            for (var p:POSTS) {
                lamp(p[0],2.35f,p[1]+.5f,WARM,1.55f,2.6f);
                shadows.add(new float[]{p[0],p[1],.5f,.35f});
            }
            // The windows and the door of the cabin.
            float front=CABIN_Z+CABIN_D;
            lamp(CABIN_X+2,1.5f,front+.8f,WARM,1.7f,2.6f);
            lamp(CABIN_X+5,1.5f,front+.8f,WARM,1.7f,2.6f);
            lamp(CABIN_X+3.5f,3.4f,front+1.2f,WARM,.9f,2.4f);
            // A glow under the tree.
            lamp(TREE_X-.2f,.9f,TREE_Z+1.5f,0xffc070,.85f,1.7f);
            shadows.add(new float[]{TREE_X,TREE_Z,1.5f,.55f});
            shadows.add(new float[]{MAN_X,MAN_Z,.85f,.5f});
            // The fire on the left and the stall on the right, for whoever comes with more friends.
            lamp(FIRE_X,.7f,FIRE_Z+.2f,0xff9a45,2.1f,1.7f);
            shadows.add(new float[]{FIRE_X,FIRE_Z,.9f,.35f});
            lamp(STALL_X,1.7f,STALL_Z+.9f,WARM,1.5f,2.2f);
            for (int i=LOOSE;i<GIFTS.length;i++) {
                var g=GIFTS[i];
                shadows.add(new float[]{g[0],g[1],g[2]*1.15f,.55f});
            }
        }
        private void details() {
            for (int i=0;i<POSTS.length;i++) {
                float x=POSTS[i][0],z=POSTS[i][1];
                box(x-.13f,0,z-.13f,x+.13f,2.9f,z+.13f,Sprite.STRIPPED_SPRUCE_LOG,0xc9b59a,PLAIN,1);
                box(x-.17f,2.9f,z-.17f,x+.17f,3.02f,z+.17f,Sprite.SNOW,PURE,PLAIN,1);
                box(x-.08f,2.62f,z,x+.08f,2.76f,z+.55f,Sprite.STRIPPED_SPRUCE_LOG,0xc9b59a,PLAIN,1);
                lantern(x,2.02f,z+.46f,.95f);
                if (i==0) continue;
                float px=POSTS[BEFORE[i]][0],pz=POSTS[BEFORE[i]][1];
                string(px,2.88f,pz+.05f,x,2.88f,z+.05f,.12f+.07f*Math.abs(x-px),Math.max(4,Math.round(Math.abs(x-px)*2.4f)),i*2,.085f);
            }
            float front=CABIN_Z+CABIN_D,middle=CABIN_X+3.5f;
            // The door, a wreath, two windows with their frames and the lamps along the roof.
            face(middle-.5f,0,front+.02f,1,1,Sprite.SPRUCE_DOOR_BOTTOM,PURE,PLAIN);
            face(middle-.5f,1,front+.02f,1,1,Sprite.SPRUCE_DOOR_TOP,PURE,PLAIN);
            for (int i=0;i<12;i++) {
                double a=Math.TAU*i/12;
                float x=middle+.25f*(float)Math.cos(a),y=1.52f+.25f*(float)Math.sin(a);
                box(x-.075f,y-.075f,front+.03f,x+.075f,y+.075f,front+.15f,Sprite.SPRUCE_LEAVES,i%4==1?0xff5060:0x8fd08c,PLAIN,1);
            }
            for (float x:new float[]{CABIN_X+1.15f,CABIN_X+4.85f}) {
                face(x,1.02f,front+.03f,1,.92f,Sprite.GLOWSTONE,0xffc46a,FIRE);
                box(x-.08f,.94f,front,x+1.08f,1.02f,front+.12f,Sprite.DARK_OAK_PLANKS,PURE,PLAIN,1);
                box(x-.08f,1.94f,front,x+1.08f,2.02f,front+.12f,Sprite.DARK_OAK_PLANKS,PURE,PLAIN,1);
                box(x+.46f,1.02f,front,x+.54f,1.94f,front+.10f,Sprite.DARK_OAK_PLANKS,PURE,PLAIN,1);
                box(x,1.44f,front,x+1,1.52f,front+.10f,Sprite.DARK_OAK_PLANKS,PURE,PLAIN,1);
                box(x-.08f,1.02f,front+.12f,x+1.08f,1.09f,front+.24f,Sprite.SNOW,PURE,PLAIN,1);
                halos.add(new Halo(x+.5f,1.48f,front+.3f,2.4f,WARM,HALO,.55f));
            }
            for (int side=-1;side<=1;side+=2) for (int i=0;i<10;i++) {
                float t=(i+.5f)/10,x=middle+side*(4.4f-4.1f*t),y=2.0f+4.1f*t;
                bulb(x,y,front+1.12f,.13f,BULBS[(i+(side>0?2:0))%BULBS.length],.60f);
            }
            for (int i=0;i<4;i++) {
                int z=-7-2*i;
                cane(path(z)+2.15f,z+.5f,.62f);
                cane(path(z)-.40f,z+.5f,.62f);
            }
            snowman();
            fire();
            stall();
            for (var h:huts) {
                float x=h.x+h.w*.5f;
                face(x-.5f,h.y,h.z+.02f,1,1,Sprite.SPRUCE_DOOR_BOTTOM,PURE,PLAIN);
                face(x-.5f,h.y+1,h.z+.02f,1,1,Sprite.SPRUCE_DOOR_TOP,PURE,PLAIN);
                for (int side=-1;side<=1;side+=2) {
                    float wx=x+side*1.55f-.4f;
                    face(wx,h.y+1.05f,h.z+.03f,.8f,.8f,Sprite.GLOWSTONE,0xffc46a,FIRE);
                    box(wx+.36f,h.y+1.05f,h.z,wx+.44f,h.y+1.85f,h.z+.1f,Sprite.DARK_OAK_PLANKS,PURE,PLAIN,1);
                    box(wx-.06f,h.y+.97f,h.z,wx+.86f,h.y+1.05f,h.z+.14f,Sprite.DARK_OAK_PLANKS,PURE,PLAIN,1);
                    halos.add(new Halo(wx+.4f,h.y+1.45f,h.z+.3f,2.2f,WARM,HALO,.55f));
                }
                for (int side=-1;side<=1;side+=2) for (int i=0;i<7;i++) {
                    float t=(i+.5f)/7;
                    bulb(x+side*(h.w*.5f+.9f)*(1-t),h.y+2.1f+(h.w*.5f+.7f)*t,h.z+1.12f,.13f,BULBS[(i+(side>0?2:0))%BULBS.length],.60f);
                }
            }
        }

        private static final float FIRE_X=-5.9f,FIRE_Z=-4.6f,STALL_X=8.2f,STALL_Z=-6.2f;
        /** A camp fire with logs to sit on. */
        private void fire() {
            float x=FIRE_X,z=FIRE_Z;
            box(x-.45f,0,z-.14f,x+.45f,.20f,z+.14f,Sprite.SPRUCE_LOG,PURE,PLAIN,1);
            box(x-.14f,.10f,z-.45f,x+.14f,.30f,z+.45f,Sprite.SPRUCE_LOG,PURE,PLAIN,1);
            for (int i=0;i<8;i++) {
                double a=Math.TAU*i/8;
                float sx=x+.66f*(float)Math.cos(a),sz=z+.66f*(float)Math.sin(a);
                box(sx-.12f,0,sz-.12f,sx+.12f,.16f+.06f*chance(i,1,1),sz+.12f,Sprite.COBBLESTONE,PURE,PLAIN,1);
            }
            float[][] flames={{0,0,.24f,.55f},{-.16f,.05f,.14f,.40f},{.17f,-.03f,.13f,.46f},{.02f,.16f,.13f,.32f}};
            for (int i=0;i<flames.length;i++) {
                var f=flames[i];
                box(x+f[0]-f[2]*.5f,.22f,z+f[1]-f[2]*.5f,x+f[0]+f[2]*.5f,.22f+f[3],z+f[1]+f[2]*.5f,Sprite.GLOWSTONE,i%2==0?0xffa040:0xffd060,FIRE,1);
            }
            halos.add(new Halo(x,.6f,z+.5f,2.6f,0xff9540,HALO,.85f));
            box(x-1.65f,0,z-.75f,x-1.25f,.38f,z+.75f,Sprite.STRIPPED_SPRUCE_LOG,0xc9b59a,PLAIN,1);
            box(x-1.66f,.38f,z-.76f,x-1.24f,.44f,z+.76f,Sprite.SNOW,PURE,PLAIN,1);
            box(x-.8f,0,z-1.55f,x+.8f,.38f,z-1.15f,Sprite.STRIPPED_SPRUCE_LOG,0xc9b59a,PLAIN,1);
            box(x-.81f,.38f,z-1.56f,x+.81f,.44f,z-1.14f,Sprite.SNOW,PURE,PLAIN,1);
        }
        /** A stall with a striped roof, lanterns and small presents. */
        private void stall() {
            float x=STALL_X,z=STALL_Z;
            box(x-1.2f,0,z-.3f,x+1.2f,.92f,z+.3f,Sprite.SPRUCE_PLANKS,PURE,PLAIN,1);
            box(x-1.3f,.92f,z-.38f,x+1.3f,1.02f,z+.38f,Sprite.DARK_OAK_PLANKS,PURE,PLAIN,1);
            for (int side=-1;side<=1;side+=2) for (int back=0;back<2;back++) {
                float px=x+side*1.22f,pz=z+(back==0?.34f:-.9f);
                box(px-.08f,0,pz-.08f,px+.08f,2.35f,pz+.08f,Sprite.STRIPPED_SPRUCE_LOG,0xc9b59a,PLAIN,1);
            }
            for (int i=0;i<8;i++) {
                float left=x-1.44f+i*.36f;
                int rgb=i%2==0?0xe0384c:0xf4f2fb;
                box(left,2.35f,z-1.0f,left+.36f,2.47f,z+.62f,Sprite.WHITE_WOOL,rgb,PLAIN,1.1f);
                box(left,2.14f,z+.56f,left+.36f,2.40f,z+.64f,Sprite.WHITE_WOOL,rgb,PLAIN,1.1f);
            }
            box(x-1.46f,2.47f,z-1.02f,x+1.46f,2.60f,z+.50f,Sprite.SNOW,PURE,PLAIN,1);
            lantern(x-.75f,1.62f,z+.42f,.7f);
            lantern(x+.75f,1.62f,z+.42f,.7f);
            present(x-.62f,1.02f,z,.34f,.30f,PAPER[1],RIBBON[3],PLAIN);
            present(x-.05f,1.02f,z+.04f,.28f,.38f,PAPER[3],RIBBON[0],PLAIN);
            present(x+.58f,1.02f,z-.02f,.40f,.26f,PAPER[4],RIBBON[2],PLAIN);
        }
        private void face(float x,float y,float z,float w,float h,Sprite sprite,int rgb,int kind) {
            var picture=sprites[sprite.ordinal()];
            for (int i=0;i<4;i++) {
                float px=x+PICTURE[i][0]*w,py=y+(1-PICTURE[i][1])*h;
                if (kind==PLAIN) shine(px,py,z,0,0,1,1);
                else lit[0]=lit[1]=lit[2]=1;
                vertex(px,py,z,picture.getU(PICTURE[i][0]),picture.getV(PICTURE[i][1]),rgb,1,lit[0],lit[1],lit[2],kind);
            }
        }
        private void cane(float x,float z,float tall) {
            float s=.10f;
            int parts=Math.round(tall/s);
            for (int i=0;i<parts+4;i++) {
                float px=x+(i<parts?0:i-parts<2?(i-parts)*s:2*s),py=i<parts?i*s:i-parts<2?parts*s:(parts-(i-parts-1))*s;
                if (i==parts+1) px=x+s;
                box(px,py,z,px+s,py+s,z+s,Sprite.WHITE_CONCRETE,i%2==0?0xf4f6ff:0xe8374c,PLAIN,1);
            }
        }

        private static final float MAN_X=-4.3f,MAN_Z=-3.6f;
        private void snowman() {
            float x=MAN_X,z=MAN_Z;
            block(x,0,z,.86f,Sprite.SNOW,Sprite.SNOW,Sprite.SNOW,1);
            block(x,.80f,z,.66f,Sprite.SNOW,Sprite.SNOW,Sprite.SNOW,1);
            block(x,1.40f,z,.54f,Sprite.CARVED_PUMPKIN,Sprite.PUMPKIN_SIDE,Sprite.PUMPKIN_TOP,1);
            // The hat, the scarf, buttons and arms.
            box(x-.30f,1.94f,z-.30f,x+.30f,2.03f,z+.30f,Sprite.WHITE_WOOL,PURE,PLAIN,1);
            box(x-.24f,2.03f,z-.24f,x+.24f,2.18f,z+.24f,Sprite.WHITE_WOOL,0xe0384c,PLAIN,1);
            box(x-.16f,2.18f,z-.16f,x+.16f,2.32f,z+.16f,Sprite.WHITE_WOOL,0xe0384c,PLAIN,1);
            box(x-.02f,2.32f,z-.10f,x+.18f,2.42f,z+.10f,Sprite.WHITE_WOOL,0xe0384c,PLAIN,1);
            box(x+.14f,2.24f,z-.07f,x+.28f,2.38f,z+.07f,Sprite.WHITE_WOOL,PURE,PLAIN,1);
            box(x-.35f,1.33f,z-.35f,x+.35f,1.45f,z+.35f,Sprite.WHITE_WOOL,0x3fae6d,PLAIN,1);
            box(x+.10f,1.02f,z+.33f,x+.24f,1.35f,z+.40f,Sprite.WHITE_WOOL,0x3fae6d,PLAIN,1);
            for (int i=0;i<2;i++) box(x-.045f,.90f+.18f*i,z+.32f,x+.045f,.99f+.18f*i,z+.37f,Sprite.WHITE_CONCRETE,0x2b2d3a,PLAIN,1);
            box(x-.72f,1.10f,z-.04f,x-.32f,1.18f,z+.04f,Sprite.SPRUCE_LOG,PURE,PLAIN,1);
            box(x+.32f,1.10f,z-.04f,x+.66f,1.18f,z+.04f,Sprite.SPRUCE_LOG,PURE,PLAIN,1);
            box(x+.60f,1.18f,z-.04f,x+.68f,1.42f,z+.04f,Sprite.SPRUCE_LOG,PURE,PLAIN,1);
        }

        /** The tree is made of smaller blocks than the others, with lamps, balls and a star. */
        private void tree(float cx,float cz) {
            final float s=.26f;
            int[] wide={4,4,3,4,3,3,2,3,2,1,2,1,1,0};
            lamp(cx,4.4f,cz+.6f,0xffd76a,1.1f,2.2f);
            for (int i=0;i<9;i++) {
                double a=-1.4+i*.35;
                float y=.8f+(i*5%9)*.32f,r=1.10f-y*.22f;
                lamp(cx+r*(float)Math.sin(a),y,cz+r*(float)Math.cos(a)+.15f,BULBS[i%BULBS.length],.55f,.75f);
            }
            box(cx-.16f,0,cz-.16f,cx+.16f,.62f,cz+.16f,Sprite.SPRUCE_LOG,PURE,PLAIN,1);
            for (int k=0;k<wide.length;k++) {
                float y=.52f+k*s;
                int w=wide[k],next=k+1<wide.length?wide[k+1]:-1;
                for (int j=w;j>=-w;j--) for (int i=-w;i<=w;i++) {
                    double r=Math.hypot(i,j);
                    if (r>w+.35) continue;
                    // Only the shell can be seen.
                    boolean edge=r>w-1.1 || w<2,above=Math.hypot(i,j)>next+.35;
                    if (!edge && !above) continue;
                    float x=cx+(i-.5f)*s,z=cz+(j-.5f)*s,inner=.62f+.38f*(float)(r/(w+.01));
                    box(x,y,z,x+s,y+s,z+s,Sprite.SPRUCE_LEAVES,0x86c885,PLAIN,Math.min(1,inner));
                    // Behind the needles it is dark, not empty.
                    box(x+.03f,y+.03f,z+.03f,x+s-.03f,y+s-.03f,z+s-.03f,Sprite.WHITE_WOOL,0x2a5540,PLAIN,.8f);
                    if (above && chance(i+7*k,k,j)<.62f) box(x-.01f,y+s,z-.01f,x+s+.01f,y+s+.06f,z+s+.01f,Sprite.SNOW,PURE,PLAIN,1);
                    if (j<0 || r<w-.4) continue;
                    float c=chance(i*3+11,k*5,j*7+3);
                    if (c<.42f) {
                        float px=x+s*.5f+(Math.abs(i)==w?Math.signum(i)*s*.55f:0),pz=z+s+.02f;
                        bulb(px,y+.12f,pz,.085f,BULBS[(int)(c*1000)%BULBS.length],.36f);
                    } else if (c<.55f) {
                        float px=x+s*.5f,pz=z+s+.06f;
                        box(px-.075f,y-.03f,pz-.075f,px+.075f,y+.12f,pz+.075f,Sprite.GOLD_BLOCK,c<.48f?0xffe9a8:0xff9aa8,PLAIN,1.2f);
                    }
                }
            }
            // The star: a cross of small blocks.
            float y=.52f+wide.length*s+.16f;
            for (int j=-2;j<=2;j++) for (int i=-2;i<=2;i++) {
                if (Math.abs(i)+Math.abs(j)>2) continue;
                box(cx+(i-.5f)*.13f,y+(j-.5f)*.13f+.12f,cz-.06f,cx+(i+.5f)*.13f,y+(j+.5f)*.13f+.12f,cz+.07f,Sprite.GOLD_BLOCK,0xfff0a0,LIT,1);
            }
            halos.add(new Halo(cx,y+.12f,cz+.12f,2.3f,0xffd66b,SPARK,.80f));
        }

        /** Presents: x, z, width, height, and the numbers of the paper and of the ribbon. The first of them go aside when more players come. */
        private static final int LOOSE=8;
        /** How far. It is the same in lobby_scene.vsh. */
        private static final float ROOM=2.4f;
        private static final float[][] GIFTS={
                {-2.62f,1.02f,.62f,.56f,0,0},{-3.12f,.18f,.80f,.74f,1,1},{-2.30f,.02f,.40f,.34f,2,2},{-2.02f,1.52f,.40f,.30f,3,4},
                {2.70f,1.10f,.66f,.50f,0,1},{3.18f,.12f,.74f,.84f,3,3},{2.32f,.22f,.42f,.42f,4,2},{2.12f,1.62f,.36f,.30f,1,3},
                {3.85f,-6.35f,.62f,.50f,2,1},{5.75f,-6.15f,.70f,.60f,0,2},{4.75f,-5.95f,.52f,.70f,4,3},{3.35f,-7.1f,.46f,.36f,3,3},{-3.50f,-4.3f,.55f,.46f,3,3}};
        private static final int[] PAPER={0xf3f1fb,0x8f5be0,0xf0c25a,0xd93a50,0x3a9d74},RIBBON={0x7be35c,0xff4fc3,0xe5344c,0xfff3dc,0x4fc3ff};
        private void presents() {
            for (int i=0;i<GIFTS.length;i++) {
                var g=GIFTS[i];
                present(g[0],0,g[1],g[2],g[3],PAPER[(int)g[4]],RIBBON[(int)g[5]],i<LOOSE?GIFT:PLAIN);
            }
        }
        private void present(float x,float y,float z,float w,float h,int paper,int ribbon,int kind) {
            float r=w*.5f,s=w*.09f,out=.012f;
            box(x-r,y,z-r,x+r,y+h*.78f,z+r,Sprite.WHITE_WOOL,paper,kind,1);
            // The lid is a little wider.
            float l=r+w*.035f;
            box(x-l,y+h*.76f,z-l,x+l,y+h,z+l,Sprite.WHITE_WOOL,paper,kind,1.1f);
            box(x-s,y,z-l-out,x+s,y+h+out,z+l+out,Sprite.WHITE_CONCRETE,ribbon,kind,1);
            box(x-l-out,y,z-s,x+l+out,y+h+out,z+s,Sprite.WHITE_CONCRETE,ribbon,kind,1);
            // The bow.
            float b=w*.15f;
            for (int side=-1;side<=1;side+=2) {
                float px=x+side*b*1.25f;
                box(px-b*.85f,y+h+out,z-b*.55f,px+b*.85f,y+h+b*1.35f,z+b*.55f,Sprite.WHITE_CONCRETE,ribbon,kind,1.1f);
                float qx=x+side*b*2.05f;
                box(qx-b*.42f,y+h+b*.95f,z-b*.45f,qx+b*.42f,y+h+b*1.95f,z+b*.45f,Sprite.WHITE_CONCRETE,ribbon,kind,1.1f);
            }
            box(x-b*.5f,y+h+out,z-b*.7f,x+b*.5f,y+h+b*1.05f,z+b*.7f,Sprite.WHITE_CONCRETE,ribbon,kind,.8f);
        }

        // ---- The banners ----
        private static final float BANNER_Z=-9.6f;
        private void banners() {
            banner(-1.75f,14,.25f,1.0f,true);
            banner(-3.86f,9,.21f,1.75f,false);
            banner(1.97f,9,.21f,1.75f,false);
        }
        /** Large cloth that hangs from above the picture. The size is the one of its pixels. */
        private void banner(float x0,int wide,float size,float low,boolean large) {
            var wool=sprites[Sprite.WHITE_WOOL.ordinal()];
            int tall=(int)Math.ceil((11.4f-low)/size);
            double middle=(wide-1)*.5,sign=((large?4.25f:4.1f)-low)/size;
            for (int j=0;j<tall;j++) for (int i=0;i<wide;i++) {
                double dx=i-middle,dy=j-sign;
                // The lower end has two points.
                int cut=large?(int)Math.max(0,3.4-Math.abs(dx)*.75):(int)Math.max(0,3-Math.abs(dx)*.9);
                if (j<cut) continue;
                boolean border=i==0 || i==wide-1 || j==cut || j<cut+1;
                int rgb=(i+j)%7==0?0x2c2548:0x271f41,kind=CLOTH;
                double fold=.86+.14*Math.sin(i*1.35+(large?0:1.2));
                if (border) {
                    rgb=PURE;
                    kind=SIGN;
                } else if (large?planet(dx,dy)>0:flake(dx,dy)) {
                    rgb=large && planet(dx,dy)==1?0x8c8c9c:PURE;
                    kind=SIGN;
                }
                float x=x0+i*size,y=low+j*size;
                int shaded=(int)((rgb>>16&255)*fold)<<16|(int)((rgb>>8&255)*fold)<<8|(int)((rgb&255)*fold);
                for (int k=0;k<4;k++) {
                    float px=x+PICTURE[k][0]*size,py=y+(1-PICTURE[k][1])*size;
                    shine(px,py,BANNER_Z,0,.2f,.98f,.9f);
                    vertex(px,py,BANNER_Z,wool.getU((i%4+PICTURE[k][0])/4f),wool.getV((3-j%4+PICTURE[k][1])/4f),shaded,1,lit[0],lit[1],lit[2],kind);
                }
            }
        }
        /** The planet of Nova: 1 is its ball, 2 the ring that runs in front of it. */
        private static int planet(double x,double y) {
            double c=Math.cos(.40),s=Math.sin(.40),a=c*x+s*y,b=c*y-s*x,ring=Math.hypot(a/5.9,b/1.7);
            boolean ball=Math.hypot(x,y)<3.1;
            if (ring>.80 && ring<1.16 && (b<0 || !ball)) return 2;
            return ball && !(b<0 && ring<1.75 && ring>.45)?1:0;
        }
        private static boolean flake(double x,double y) {
            double a=Math.abs(x),b=Math.abs(y);
            return Math.max(a,b)<3.6 && (a<.5 || b<.5 || Math.abs(a-b)<.5 && a<2.6) && !(a<.5 && b<.5);
        }

        // ---- A small ghast that brings one more present ----
        static final float FLY_X=0,FLY_Y=3.75f,FLY_Z=-7f;
        private void flyer() {
            float x=FLY_X,y=FLY_Y,z=FLY_Z,h=.34f;
            box(x-h,y,z-h,x+h,y+2*h,z+h,Sprite.WHITE_WOOL,0xf6f4ff,FLYER,1.15f);
            // Eyes, cheeks and mouth.
            for (int side=-1;side<=1;side+=2) {
                box(x+side*.15f-.055f,y+.30f,z+h,x+side*.15f+.055f,y+.40f,z+h+.012f,Sprite.WHITE_CONCRETE,0x2d2b44,FLYER,1);
                box(x+side*.23f-.05f,y+.19f,z+h,x+side*.23f+.05f,y+.25f,z+h+.012f,Sprite.WHITE_CONCRETE,0xffa0b4,FLYER,1);
            }
            box(x-.06f,y+.17f,z+h,x+.06f,y+.21f,z+h+.012f,Sprite.WHITE_CONCRETE,0x2d2b44,FLYER,1);
            for (int j=0;j<3;j++) for (int i=0;i<3;i++) {
                float px=x+(i-1)*.22f,pz=z+(j-1)*.22f,down=.14f+.16f*chance(i,5,j);
                box(px-.045f,y-down,pz-.045f,px+.045f,y,pz+.045f,Sprite.WHITE_WOOL,0xe4e0f4,FLYER,.9f);
            }
            box(x-.27f,y+2*h,z-.27f,x+.27f,y+2*h+.09f,z+.27f,Sprite.WHITE_WOOL,PURE,FLYER,1.2f);
            box(x-.20f,y+2*h+.09f,z-.20f,x+.20f,y+2*h+.23f,z+.20f,Sprite.WHITE_WOOL,0xe0384c,FLYER,1.2f);
            box(x-.12f,y+2*h+.23f,z-.12f,x+.14f,y+2*h+.36f,z+.12f,Sprite.WHITE_WOOL,0xe0384c,FLYER,1.2f);
            box(x+.10f,y+2*h+.27f,z-.07f,x+.24f,y+2*h+.41f,z+.07f,Sprite.WHITE_WOOL,PURE,FLYER,1.2f);
            box(x-.012f,y-.52f,z-.012f,x+.012f,y,z+.012f,Sprite.WHITE_CONCRETE,0xe5344c,FLYER,1);
            present(x,y-1.04f,z,.46f,.42f,PAPER[0],RIBBON[2],FLYER);
        }

        private void halo(Halo h) {
            float r=h.size*.5f;
            for (int k=0;k<4;k++) vertex(h.x+(PICTURE[k][0]*2-1)*r,h.y+(1-2*PICTURE[k][1])*r,h.z,PICTURE[k][0]*2-1,PICTURE[k][1]*2-1,h.rgb,h.strength,
                    2*chance((int)(h.x*97),(int)(h.y*89),(int)(h.z*83)),0,0,h.kind);
        }
    }
}
