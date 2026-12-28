package nova.visuals;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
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
 * The night before the new year on the title screen: a frozen lake between the mountains, and on its island a tree as high as a house.
 * Garlands run from its star over the whole sky, a toy train drives around it, Santa circles it, penguins skate, and lanterns rise into
 * the northern light. All of it is made of the blocks of the game and built once in the background. Afterwards only the shaders move
 * it, see winter.glsl. The player stands at x=0, z=0 on the ice at the height 0, and the camera looks towards negative z.
 */
final class WinterScene implements TitleStage.Scene {
    private static final Identifier SHADER=id("core/title_winter"),FLAKES=id("core/title_flakes"),FRAME_SHADER=id("core/title_frame");
    private static final ColorTargetState PLAIN_COLOR=new ColorTargetState(Optional.empty(),GpuFormat.RGBA8_UNORM,ColorTargetState.WRITE_ALL);
    static final RenderPipeline SOLID=blocks("title_winter",PLAIN_COLOR,true),
            GLOW=blocks("title_winter_glow",new ColorTargetState(new BlendFunction(BlendFactor.ONE_MINUS_DST_COLOR,BlendFactor.ONE,BlendFactor.ZERO,BlendFactor.ONE)),false);
    /** Snow, smoke and sparks. Its shader decides for every one of them how much it hides of what is behind it. */
    static final RenderPipeline AIR=RenderPipeline.builder().withLocation(id("pipeline/title_flakes"))
            .withVertexShader(FLAKES).withFragmentShader(FLAKES)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false))
            .withColorTargetState(new ColorTargetState(new BlendFunction(BlendFactor.ONE,BlendFactor.ONE_MINUS_SRC_ALPHA,BlendFactor.ZERO,BlendFactor.ONE))).withCull(false).build();
    /** The cracks of the lake, see title_ice.fsh. */
    static final RenderPipeline CRACKS=RenderPipeline.builder().withLocation(id("pipeline/title_ice"))
            .withVertexShader("core/screenquad").withFragmentShader(id("core/title_ice"))
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.RGBA16_FLOAT,ColorTargetState.WRITE_ALL)).withCull(false).build();
    /** Brings the finished picture to the screen, with smooth edges. */
    static final RenderPipeline FRAME=RenderPipeline.builder().withLocation(id("pipeline/title_frame"))
            .withVertexShader("core/screenquad").withFragmentShader(FRAME_SHADER)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("Scene",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withColorTargetState(PLAIN_COLOR).withCull(false).build();
    /** Repeated in title_flakes.vsh: what is also seen in the ice, and after it the snow. */
    private static final int SPARKS=830,SNOW=1700;

    /** The same things as the moon sees them. */
    static final RenderPipeline CAST=RenderPipeline.builder().withLocation(id("pipeline/title_winter_cast"))
            .withVertexShader(SHADER).withFragmentShader(id("core/scene_cast"))
            .withVertexBinding(0,corner())
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
            .withColorTargetState(PLAIN_COLOR).withCull(false).build();

    private static VertexFormat corner() {
        return VertexFormat.builder(0)
                .addAttribute("Position",GpuFormat.RGB32_FLOAT)
                .addAttribute("Sprite",GpuFormat.RG32_FLOAT)
                .addAttribute("Tint",GpuFormat.RGBA8_UNORM)
                .addAttribute("Light",GpuFormat.RGBA8_UNORM)
                .addAttribute("Motion",GpuFormat.RGBA8_UNORM).build();
    }
    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("nova_visuals",path); }
    private static RenderPipeline blocks(String name,ColorTargetState color,boolean depth) {
        return RenderPipeline.builder().withLocation(id("pipeline/"+name))
                .withVertexShader(SHADER).withFragmentShader(SHADER)
                .withVertexBinding(0,corner())
                .withBindGroupLayout(BindGroupLayout.builder()
                        .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                        .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                        .withUniform("Blocks",UniformType.COMBINED_IMAGE_SAMPLER)
                        .withUniform("Mirror",UniformType.COMBINED_IMAGE_SAMPLER)
                        .withUniform("Ice",UniformType.COMBINED_IMAGE_SAMPLER)
                        .withUniform("Fishes",UniformType.COMBINED_IMAGE_SAMPLER)
                        .withUniform("Shadow",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Most",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Least",UniformType.COMBINED_IMAGE_SAMPLER)
                        .withUniform("Sun",UniformType.UNIFORM_BUFFER).build())
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,depth))
                .withColorTargetState(color).withCull(false).build();
    }

    /** What the shaders get for one picture. DynamicUniforms compares with the last objects it has got, so each picture needs its own. */
    static final class Look {
        final Matrix4f more=new Matrix4f(),numbers=new Matrix4f();
        final Vector4f color=new Vector4f();
        final Vector3f offset=new Vector3f();
        SceneLight light;
        /** The projection with which it is drawn, and where the camera stands. */
        private final Matrix4f clip=new Matrix4f();
        private final Vector3f eye=new Vector3f();
        void lens(Matrix4f projection) { clip.set(projection); }
        /** The solid blocks of a scene that are in this picture. A mirror does not show what is below its ground. */
        void blocks(RenderPass pass,SceneParts parts,int solid,float ground) {
            parts.draw(pass,0,solid,whole.set(clip).translate(offset),offset.negate(eye),numbers.m01()>.5f?ground:-1e9f);
        }
        private final Matrix4f whole=new Matrix4f();
        /** The bay of the lobby, see LobbyBay. */
        boolean bay;
    }

    private final Future<Builder> job;
    private GpuBuffer buffer;
    private TextureTarget ice,fishes;
    /** The first quads are blocks, the ones after them are light. */
    private int solid,quads,near;
    private SceneParts parts;
    private boolean closed;

    WinterScene() {
        var atlas=Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        var sprites=new TextureAtlasSprite[Sprite.values().length];
        for (var sprite:Sprite.values()) sprites[sprite.ordinal()]=atlas.getSprite(Identifier.withDefaultNamespace("block/"+sprite.name().toLowerCase(Locale.ROOT)));
        job=Workers.POOL.submit(()->new Builder(sprites).build());
    }
    /** Main thread, outside of a pass. False as long as the blocks are on their way. */
    @Override public boolean prepare() {
        if (buffer!=null) {
            EffectQuads.prepare(6*quads);
            return true;
        }
        if (closed || !job.isDone()) return false;
        Builder done;
        try { done=job.get(); }
        catch (Exception failed) {
            System.err.println("[Nova Visuals] Cannot build the winter of the title screen: "+failed);
            closed=true;
            return false;
        }
        var device=RenderSystem.getDevice();
        buffer=device.createBuffer(()->"Nova winter blocks",GpuBuffer.USAGE_VERTEX|GpuBuffer.USAGE_COPY_DST,4L*done.at);
        ByteBuffer bytes=MemoryUtil.memAlloc(4*done.at);
        try {
            bytes.asIntBuffer().put(done.data,0,done.at);
            device.createCommandEncoder().writeToBuffer(buffer.slice(),bytes);
        } finally { MemoryUtil.memFree(bytes); }
        ice=new TextureTarget("Nova winter ice",2048,2048,GpuFormat.RGBA16_FLOAT,null);
        try (var pass=device.createCommandEncoder().createRenderPass(()->"Nova winter ice",ice.getColorTextureView(),Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(CRACKS));
            pass.draw(3,1,0,0);
        }
        fishes=new TextureTarget("Nova winter fishes",FishArt.KINDS*FishArt.W,FishArt.H,GpuFormat.RGBA8_UNORM,null);
        ByteBuffer pixels=MemoryUtil.memAlloc(4*done.fish.length);
        try {
            // Red comes first in the memory.
            for (int i=0;i<done.fish.length;i++) pixels.putInt(4*i,done.fish[i]&0xff00ff00|done.fish[i]>>16&255|(done.fish[i]&255)<<16);
            device.createCommandEncoder().writeToTexture(fishes.getColorTexture(),pixels,0,0,0,0,FishArt.KINDS*FishArt.W,FishArt.H);
        } finally { MemoryUtil.memFree(pixels); }
        solid=done.solid;
        near=done.near;
        parts=done.parts;
        quads=done.at/(4*Builder.VERTEX);
        EffectQuads.prepare(6*quads);
        return true;
    }
    @Override public void cast(RenderPass pass,Look look) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(CAST));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(look.more,look.color,look.offset,look.numbers));
        pass.setVertexBuffer(0,buffer.slice());
        EffectQuads.draw(pass,0,near);
    }
    /** The blocks. The projection is already set. Without a mirror this is the picture that the ice will show. */
    @Override public void draw(RenderPass pass,Look look,GpuTextureView mirror) {
        bind(pass,SOLID,look,mirror);
        look.blocks(pass,parts,solid,0);
    }
    /** The light around the lamps, sparks, smoke and the snow, after the player. */
    @Override public void light(RenderPass pass,Look look,boolean snow) {
        bind(pass,GLOW,look,null);
        EffectQuads.draw(pass,solid,quads-solid);
        pass.setPipeline(RenderSystem.getCompiledPipeline(AIR));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(look.more,look.color,look.offset,look.numbers));
        pass.draw(6*(snow?SPARKS+SNOW:SPARKS),1,0,0);
    }
    private void bind(RenderPass pass,RenderPipeline pipeline,Look look,GpuTextureView mirror) {
        var atlas=Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
        pass.setUniform("Blocks",atlas.getTextureView(),atlas.getSampler());
        pass.setUniform("Mirror",mirror==null?atlas.getTextureView():mirror,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        pass.setUniform("Ice",ice.getColorTextureView(),RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR));
        look.light.tell(pass);
        pass.setUniform("Fishes",fishes.getColorTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(look.more,look.color,look.offset,look.numbers));
        pass.setVertexBuffer(0,buffer.slice());
    }
    @Override public void close() {
        closed=true;
        job.cancel(false);
        if (buffer!=null) buffer.close();
        if (ice!=null) ice.destroyBuffers();
        if (fishes!=null) fishes.destroyBuffers();
        if (parts!=null) parts.close();
        buffer=null;
        parts=null;
        ice=fishes=null;
    }

    private enum Sprite {
        SNOW, STONE, PACKED_ICE, BLUE_ICE, SPRUCE_LOG, SPRUCE_LOG_TOP, STRIPPED_SPRUCE_LOG, SPRUCE_LEAVES, DARK_OAK_PLANKS, WHITE_WOOL, WHITE_CONCRETE,
        GLOWSTONE, GOLD_BLOCK, IRON_BLOCK, COAL_BLOCK
    }
    /** Builds the blocks, their light and their faces. Worker thread. */
    private static final class Builder {
        private static final int VERTEX=8;
        /** What the shader does with a face, see title_winter.fsh. */
        private static final int PLAIN=0,LIT=1,BULB=2,CRYSTAL=3,NEEDLE=4,SKY=5,SNOWY=6,ICE=7,HALO=8,SPARK=9,BALL=10,RAYS=11;
        /** How it moves, see winter.glsl. */
        private static final int STILL=0,SWAY=1,TREE=2,TRAIN=3,SLEIGH=4,STAR=5,SKATER=6,WOOD=7;
        /** Which program the lamps have, see winter.glsl. */
        private static final int STRINGS=0,GARLAND=1;
        private static final int X0=-58,X1=58,Z0=-60,Z1=6,Y0=-1,Y1=30,W=X1-X0,D=Z1-Z0,T=Y1-Y0;
        private static final byte AIR=0,WHITE=1,ROCK=2,LOG=3,LEAVES=4;        private static final int PURE=0xffffff,WARM=0xffb257;
        /** Where the camera is at most. */
        private static final float AWAY=6.5f,EYE=.62f;

        private record Lamp(float x,float y,float z,float r,float g,float b,float reach) {}
        private record Halo(float x,float y,float z,float size,int rgb,int kind,float strength,int motion) {}

        private final TextureAtlasSprite[] sprites;
        private final byte[] cells=new byte[W*D*T];
        private final ArrayList<Lamp> lamps=new ArrayList<>();
        private final ArrayList<Halo> halos=new ArrayList<>();
        /** Round shadows of small things on the snow: x, z, radius, strength. */
        private final ArrayList<float[]> shadows=new ArrayList<>();
        private int[] data=new int[60000*4*VERTEX];
        private int at,solid,near;
        private SceneParts parts;
        private int[] fish;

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
            forest();
            // Lamps first: everything after them is lit by them.
            lights();
            // What is near comes first, so that nothing behind it has to be computed.
            crystals();
            penguins();
            train();
            presents();
            tree();
            track();
            garlands();
            santa();
            near=at/(4*VERTEX);
            ground();
            blocks();
            sky();
            solid=at/(4*VERTEX);
            Layers.part(data,solid,VERTEX);
            parts=new SceneParts(data,new int[]{0,near,solid},1<<SKY,1<<SWAY|1<<TREE|1<<WOOD,.36f);
            for (var h:halos) halo(h);
            fish=FishArt.paint();
            return this;
        }
        // ---- The land ----
        /** Where the lake ends and the mountains begin. */
        private static final int SHORE=-30;
        /** The height of the mountains in blocks. */
        private static int height(int x,int z) {
            double from=SHORE+2*Math.sin(x*.21)+1.3*Math.sin(x*.47+1),far=smooth((from-z)/19.);
            if (z>=from) return 0;
            // One of them stands high on the left, one on the right, and between them the sky is free.
            double ridge=2.6+9.5*Math.exp(-Math.pow((x+29)/9.,2))+7*Math.exp(-Math.pow((x+46)/8.,2))+11*Math.exp(-Math.pow((x-36)/10.,2))+2.2*Math.exp(-Math.pow((x+6)/7.,2));
            ridge+=1.5*Math.sin(x*.42+.4)+1.1*Math.sin(x*.87+z*.31)+.8*Math.sin(x*1.7-z*.6);
            return Math.max(1,(int)Math.round(far*ridge*1.12));
        }        private void land() {
            for (int z=Z0;z<Z1;z++) for (int x=X0;x<X1;x++) {
                int top=height(x,z)-1;
                for (int y=Y0;y<=top;y++) set(x,y,z,y>top-2 && !(top>9 && chance(x,y,z)<.20f)?WHITE:ROCK);
            }
        }
        private int top(int x,int z) {
            int y=Y1-1;
            while (y>=Y0 && get(x,y,z)==AIR) y--;
            return Math.max(0,y+1);
        }
        private void spruce(int x,int z,int tall) {
            int from=top(x,z);
            set(x,from,z,LOG);
            // A cone: every row is as wide as the one above it, or one block wider.
            for (int y=1;y<=tall;y++) {
                int wide=Math.min(2,(tall-y+1)/2);
                for (int dz=-wide;dz<=wide;dz++) for (int dx=-wide;dx<=wide;dx++) {
                    if (Math.abs(dx)+Math.abs(dz)>wide || get(x+dx,from+y,z+dz)!=AIR) continue;
                    set(x+dx,from+y,z+dz,LEAVES);
                }
            }
        }
        /** Only at the foot of the mountains. */
        private void forest() {
            for (int i=0;i<46;i++) {
                int x=(int)(-52+104*chance(i,1,3)),z=(int)(SHORE-2-9*chance(i,2,7));
                int high=height(x,z);
                if (high>0 && high<5) spruce(x,z,3+(int)(2.6*chance(i,3,5)));
            }
        }
        // ---- Light ----
        private void lamp(float x,float y,float z,int rgb,float power,float reach) {
            lamps.add(new Lamp(x,y,z,(rgb>>16&255)/255f*power,(rgb>>8&255)/255f*power,(rgb&255)/255f*power,reach));
        }
        private void lights() {
            // The star, and what comes from the lower branches.
            lamp(TREE_X,TALL+.5f,TREE_Z+1.2f,0xffd76a,1.6f,2.6f);
            for (int i=0;i<7;i++) {
                double a=.25+i*.44;
                lamp(TREE_X+(TRACK-.7f)*(float)Math.cos(a),1.3f,TREE_Z+(TRACK-.7f)*(float)Math.sin(a),0xffc484,.55f,1.7f);
            }
            shadows.add(new float[]{TREE_X,TREE_Z,5,.55f});
            for (var c:CRYSTALS) {
                lamp(c[0],.5f*c[2],c[1]+.7f*c[2]*.5f,(int)c[3],.75f,.75f*c[2]);
                shadows.add(new float[]{c[0],c[1],.75f*c[2],.25f});
            }
        }        private final float[] lit=new float[3];
        /** Things that travel are built around 0. This is where their light is taken from. */
        private float px,py,pz;
        /** The night sky from above, the moon from the left, and all lamps. */
        private void shine(float x,float y,float z,float nx,float ny,float nz,float open) {
            x+=px;
            y+=py;
            z+=pz;
            float up=.5f+.5f*ny,moon=Math.max(0,-.40f*nx+.62f*ny+.60f*nz),sky=(.25f+.36f*up)*open;
            lit[0]=sky*.62f+moon*.34f*open;
            lit[1]=sky*.74f+moon*.39f*open;
            lit[2]=sky*1.16f+moon*.50f*open;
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
        private static final int[][] FACES={{0,1,0},{0,-1,0},{0,0,1},{1,0,0},{-1,0,0},{0,0,-1}};
        private static final int[][][] CORNERS={
                {{0,1,0},{0,1,1},{1,1,1},{1,1,0}},{{0,0,1},{0,0,0},{1,0,0},{1,0,1}},{{0,1,1},{0,0,1},{1,0,1},{1,1,1}},
                {{1,1,1},{1,0,1},{1,0,0},{1,1,0}},{{0,1,0},{0,0,0},{0,0,1},{0,1,1}},{{1,1,0},{1,0,0},{0,0,0},{0,1,0}}};
        private static final int[][] PICTURE={{0,0},{0,1},{1,1},{1,0}};

        /** The numbers of the motion for everything that follows. */
        private int moves,first,second,third;
        private void move(int how,int a,int b,int c) {
            moves=how;
            first=a;
            second=b;
            third=c;
        }
        private void still() { move(STILL,0,0,0); }
        private int motion() { return first&255|(second&255)<<8|(third&255)<<16|moves<<24; }

        private void vertex(float x,float y,float z,float u,float v,int rgb,float opacity,float r,float g,float b,int kind) { vertex(x,y,z,u,v,rgb,opacity,r,g,b,kind,motion()); }
        private void vertex(float x,float y,float z,float u,float v,int rgb,float opacity,float r,float g,float b,int kind,int motion) {
            if (at+VERTEX>data.length) data=Arrays.copyOf(data,data.length*3/2);
            data[at++]=Float.floatToRawIntBits(x);
            data[at++]=Float.floatToRawIntBits(y);
            data[at++]=Float.floatToRawIntBits(z);
            data[at++]=Float.floatToRawIntBits(u);
            data[at++]=Float.floatToRawIntBits(v);
            data[at++]=rgb>>16&255|rgb&0xff00|(rgb&255)<<16|Math.round(255*Math.clamp(opacity,0f,1f))<<24;
            // Light may be brighter than one, so the shader doubles it.
            data[at++]=half(r)|half(g)<<8|half(b)<<16|kind<<24;
            data[at++]=motion;
        }
        private static int half(float v) { return Math.round(255*Math.clamp(v*.5f,0f,1f)); }
        private static int shaded(int rgb,double k) {
            return (int)Math.min(255,(rgb>>16&255)*k)<<16|(int)Math.min(255,(rgb>>8&255)*k)<<8|(int)Math.min(255,(rgb&255)*k);
        }

        /** Nobody ever sees these sides: the camera stays near the middle. */
        private static boolean hidden(int face,float x) { return face==3 && x>1.4f || face==4 && x<-1.4f; }
        /** Never on the screen, not even on a very wide one. */
        private static final int GROUND0=-40,GROUND1=40;
        private static boolean beside(float x,float z) { return Math.abs(x)>(AWAY-z)*.96f+2.5f; }
        private void blocks() {
            still();
            for (int z=Z1-1;z>=Z0;z--) for (int y=Y0;y<Y1;y++) for (int x=X0;x<X1;x++) {
                byte what=get(x,y,z);
                if (what==AIR || beside(x+.5f,z) || y>EYE+(AWAY-z)*.46f+2) continue;
                for (int face=0;face<5;face++) {
                    if (hidden(face,face==3?x+1:x) || face==1 && y<2) continue;
                    int ny=y+FACES[face][1];
                    byte next=get(x+FACES[face][0],ny,z+FACES[face][2]);
                    if (next!=AIR && (next!=LEAVES || what==LEAVES) || ny<0) continue;
                    // There the ground lies in smaller pieces.
                    if (face==0 && y<0 && z>=SHORE-4 && x>=GROUND0 && x<GROUND1) continue;
                    face(x,y,z,face,what);
                }
                if (what==LEAVES && get(x,y+1,z)==AIR && chance(x,y,z)<.88f) cap(x,y+1,z,.13f+.07f*chance(z,y,x),y);
            }
            still();
        }
        private static Sprite sprite(byte what,int face) {
            return switch(what) {
                case ROCK -> Sprite.STONE;
                case LOG -> face<2?Sprite.SPRUCE_LOG_TOP:Sprite.SPRUCE_LOG;
                case LEAVES -> Sprite.SPRUCE_LEAVES;
                default -> Sprite.SNOW;
            };
        }
        private void face(int x,int y,int z,int face,byte what) {
            var picture=sprites[sprite(what,face).ordinal()];
            var n=FACES[face];
            float[] open=new float[4];
            for (int i=0;i<4;i++) open[i]=open(x,y,z,face,CORNERS[face][i]);
            int from=open[0]+open[2]>=open[1]+open[3]?0:1,tint=what==LEAVES?0x9fe0b4:PURE;
            for (int k=0;k<4;k++) {
                int i=(k+from)%4;
                var c=CORNERS[face][i];
                shine(x+c[0],y+c[1],z+c[2],n[0],n[1],n[2],open[i]);
                move(what==LEAVES?WOOD:STILL,0,0,0);
                vertex(x+c[0],y+c[1],z+c[2],picture.getU(PICTURE[i][0]),picture.getV(PICTURE[i][1]),tint,1,lit[0],lit[1],lit[2],what==LEAVES?NEEDLE:what==WHITE && face==0?SNOWY:PLAIN);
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
        /** Snow that lies on something. On a tree it moves with it. */
        private void cap(float x,float y,float z,float high,int wood) {
            move(wood>0?WOOD:STILL,0,0,0);
            box(x-.02f,y,z-.02f,x+1.02f,y+high,z+1.02f,Sprite.SNOW,PURE,PLAIN,1);
        }

        // ---- The lake ----
        private static final float CELL=.25f;
        /** Snow that the wind has left on the ice: x, z, how wide and how deep. The first one is the island of the tree. */
        private static final float[][] DRIFTS={{5.5f,-11,6.5f,6.3f},{-7.4f,-7.6f,3.1f,1.5f},{-5.0f,-1.35f,1.55f,.75f},{4.75f,-.85f,1.35f,.65f},{-13.5f,-16,4.4f,2.2f},{-3.2f,-18.5f,3.4f,1.5f},{15.5f,-8,3.6f,2.2f},{17,-19,4.5f,2.4f}};
        /** How high the snow lies, in thin layers as in the game. Below 0 for the ice. */
        private static float snow(float x,float z) {
            double best=-1;
            int which=0;
            double wobble=.07*Math.sin(x*1.9+z*.8)+.06*Math.sin(z*2.6-x*.7+1);
            for (int i=0;i<DRIFTS.length;i++) {
                var d=DRIFTS[i];
                double in=1-Math.hypot((x-d[0])/d[2],(z-d[1])/d[3])+(i==0?.4*wobble:wobble);
                if (in>best) {
                    best=in;
                    which=i;
                }
            }
            double shore=(SHORE+4+1.6*Math.sin(x*.33)+wobble*8-z)*.16;
            if (shore>best) {
                best=shore;
                which=-1;
            }
            if (best<=0) return -1;
            // The island is even, for the rails.
            return which==0?best<.09?.125f:.25f:.125f*(1+Math.min(3,(int)(best*4.2)));
        }
        private static float floor(float x,float z) { return Math.max(0,snow((float)Math.floor(x/CELL)*CELL+CELL/2,(float)Math.floor(z/CELL)*CELL+CELL/2)); }
        private void ground() {
            still();
            final float c=CELL;
            for (int z=4;z>=SHORE-4;z--) for (int x=GROUND0;x<GROUND1;x++) {
                if (beside(x+.5f,z) || height(x,z)>0) continue;
                boolean frozen=true;
                for (int j=0;j<4 && frozen;j++) for (int i=0;i<4;i++) if (snow(x+(i+.5f)*c,z+(j+.5f)*c)>=0) {
                    frozen=false;
                    break;
                }
                // Where only ice is, larger pieces look the same.
                if (frozen) {
                    cell(x,z,1);
                    continue;
                }
                for (int j=3;j>=0;j--) for (int i=0;i<4;i++) cell(x+i*c,z+j*c,c);
            }
        }
        private void cell(float x,float z,float c) {
            float mx=x+c/2,mz=z+c/2,h=snow(mx,mz);
            boolean frozen=h<0;
            h=Math.max(0,h);
            var picture=sprites[(frozen?Sprite.PACKED_ICE:Sprite.SNOW).ordinal()];
            float u0=x-(float)Math.floor(x),v0=z-(float)Math.floor(z);
            for (int k=0;k<4;k++) {
                var q=CORNERS[0][k];
                float vx=x+q[0]*c,vz=z+q[2]*c;
                shine(vx,h,vz,0,1,0,shadow(vx,vz,h));
                vertex(vx,h,vz,picture.getU(u0+q[0]*c),picture.getV(v0+q[2]*c),PURE,1,lit[0],lit[1],lit[2],frozen?ICE:SNOWY);
            }
            if (frozen) return;
            for (int face=2;face<5;face++) {
                var n=FACES[face];
                if (hidden(face,x)) continue;
                float other=Math.max(0,snow(mx+n[0]*c,mz+n[2]*c));
                if (other>=h) continue;
                for (int k=0;k<4;k++) {
                    var q=CORNERS[face][k];
                    float vx=x+q[0]*c,vy=q[1]==1?h:other,vz=z+q[2]*c;
                    shine(vx,vy,vz,n[0],n[1],n[2],q[1]==1?.95f:.72f);
                    vertex(vx,vy,vz,picture.getU(PICTURE[k][0]*c),picture.getV(PICTURE[k][1]*(h-other)),PURE,1,lit[0],lit[1],lit[2],PLAIN);
                }
            }
        }        private float shadow(float x,float z,float h) {
            float open=1;
            for (var s:shadows) {
                float q=(float)Math.hypot(x-s[0],z-s[1])/s[2];
                if (q<1) open-=s[3]*(1-q*q)*(1-q*q);
            }
            // Next to a higher layer or a wall.
            for (int i=0;i<4;i++) {
                float nx=x+(i%2==0?-.12f:.12f),nz=z+(i<2?-.12f:.12f);
                if (snow(nx,nz)>h+.01f) open-=.07f;
            }
            return Math.max(.22f,open);
        }
        private void sky() {
            still();
            for (int k=0;k<4;k++) vertex((PICTURE[k][0]*2-1)*170,PICTURE[k][1]==0?110:-30,-100,PICTURE[k][0],PICTURE[k][1],PURE,1,1,1,1,SKY);
        }

        // ---- Parts ----
        /** Parts of a block, in blocks. The picture keeps the size of its pixels. */
        private void box(float x0,float y0,float z0,float x1,float y1,float z1,Sprite sprite,int rgb,int kind,float open) {
            var picture=sprites[sprite.ordinal()];
            boolean travels=moves==TRAIN || moves==SLEIGH || moves==STAR || moves==SKATER,shines=kind==LIT || kind==BULB;
            float w=Math.min(1,x1-x0),h=Math.min(1,y1-y0),d=Math.min(1,z1-z0);
            for (int face=0;face<6;face++) {
                if (!travels && (face==5 || hidden(face,face==3?x1:x0) || face==1 && y0<EYE)) continue;
                var n=FACES[face];
                float wide=face==3 || face==4?d:w,high=face<2?d:h;
                for (int i=0;i<4;i++) {
                    var c=CORNERS[face][i];
                    float x=c[0]==0?x0:x1,y=c[1]==0?y0:y1,z=c[2]==0?z0:z1;
                    if (shines) lit[0]=lit[1]=lit[2]=1;
                    else shine(x,y,z,n[0],n[1],n[2],open*(face>1 && c[1]==0?.80f:1));
                    vertex(x,y,z,picture.getU(PICTURE[i][0]*wide),picture.getV(PICTURE[i][1]*high),rgb,1,lit[0],lit[1],lit[2],kind);
                }
            }
        }
        /** The same around its middle. */
        private void cube(float x,float y,float z,float w,float h,float d,Sprite sprite,int rgb,int kind) { box(x-w*.5f,y-h*.5f,z-d*.5f,x+w*.5f,y+h*.5f,z+d*.5f,sprite,rgb,kind,1); }
        /** A small lamp with a number in its program. It keeps the motion that is set. */
        private void bulb(float x,float y,float z,float size,int number,int program,float halo) {
            first=number&255;
            third=program;
            cube(x,y,z,size,size,size,Sprite.WHITE_CONCRETE,PURE,BULB);
            halos.add(new Halo(x,y,z+size*.5f+.01f,halo,PURE,SPARK,.8f,motion()));
        }
        private void glow(float x,float y,float z,float size,int rgb,float strength) { halos.add(new Halo(x,y,z,size,rgb,HALO,strength,motion())); }
        private int strings;
        /** Lamps on a wire that hangs between two places and swings in the wind, most of all in its middle. */
        private void string(float x0,float y0,float z0,float x1,float y1,float z1,float hang,float size) {
            float way=(float)Math.sqrt((x1-x0)*(x1-x0)+(y1-y0)*(y1-y0)+(z1-z0)*(z1-z0));
            int count=Math.max(3,Math.round(way/.36f)),parts=count*2,number=strings++*37;
            float ox=x0,oy=y0,oz=z0;
            for (int i=1;i<=parts;i++) {
                float t=i/(float)parts,x=x0+(x1-x0)*t,y=y0+(y1-y0)*t-hang*4*t*(1-t),z=z0+(z1-z0)*t,h=.016f,middle=(i-.5f)/parts;
                move(SWAY,0,Math.round(255*4*middle*(1-middle)*Math.min(1,hang*1.6f)),0);
                wire(ox,oy,oz,x,y,z,h);
                if (i%2==1) {
                    second=Math.round(255*4*t*(1-t)*Math.min(1,hang*1.6f));
                    cube(x,y-.045f,z,size*.55f,.05f,size*.55f,Sprite.DARK_OAK_PLANKS,0x4a5068,PLAIN);
                    bulb(x,y-.07f-size*.5f,z,size,number+i/2,STRINGS,size*5.2f);
                }
                ox=x;
                oy=y;
                oz=z;
            }
            still();
        }
        private void wire(float x0,float y0,float z0,float x1,float y1,float z1,float h) {
            // A flat ribbon that follows the wire, so it has no steps.
            var picture=sprites[Sprite.COAL_BLOCK.ordinal()];
            float[][] corners={{x0,y0+h,z0},{x0,y0-h,z0},{x1,y1-h,z1},{x1,y1+h,z1}};
            for (int i=0;i<4;i++) vertex(corners[i][0],corners[i][1],corners[i][2],picture.getU(PICTURE[i][0]*.2f),picture.getV(PICTURE[i][1]*.2f),0x9098c0,1,.6f,.65f,.9f,PLAIN);
        }

        // ---- The tree ----
        /** Repeated in winter.glsl, like the numbers of the train. */
        private static final float TREE_X=5.5f,TREE_Z=-11,TALL=7.4f,FOOT=.95f,WIDE=4.0f,TRACK=5.0f;
        /** How wide the tree is at this height, without its branches. */
        private static float cone(float y) { return .07f+WIDE*(float)Math.pow(Math.clamp((TALL-y)/(TALL-FOOT),0f,1f),.92); }        /** Seven rows of branches, each of them widest at its lower end. */
        private static float branch(float y) {
            float row=(y-FOOT)/(TALL-FOOT)*7;
            return cone(y)*(1.07f-.42f*(float)Math.pow(row-Math.floor(row),.8));
        }
        private void tree() {
            final float s=.25f;
            final int n=19,layers=Math.round((TALL-FOOT)/s);
            var there=new boolean[2*n+1][layers+1][2*n+1];
            for (int k=0;k<=layers;k++) {
                float y=FOOT+(k+.5f)*s,r=branch(y);
                int row=(int)((y-FOOT)/(TALL-FOOT)*7);
                for (int j=-n;j<=n;j++) for (int i=-n;i<=n;i++) {
                    double d=Math.hypot(i,j)*s,a=Math.atan2(j,i),edge=r*(1+.075*Math.sin(a*(11-row)+row*2.1))+(chance(i,k,j)-.5)*.22;
                    there[i+n][k][j+n]=d<edge || i==0 && j==0;
                }
            }
            // The garland first: the needles next to a lamp are lit by it.
            var near=new ArrayList<float[]>();
            float along=0,step=.004f,next=.1f;
            int number=0;
            for (float u=0;u<1;u+=step/7) {
                float y=FOOT+.16f+u*(TALL-FOOT-.5f),r=cone(y)*1.045f+.07f;
                double a=u*Math.TAU*7.4+1;
                along+=(float)(r*Math.TAU*7.4*step/7);
                if (along<next) continue;
                next+=.285f;
                float x=TREE_X+r*(float)Math.cos(a),z=TREE_Z+r*(float)Math.sin(a);
                y-=.05f*(float)Math.sin(number*.9);
                near.add(new float[]{x,y,z,number});
                move(TREE,0,0,0);
                if (Math.sin(a)>-.35) bulb(x,y,z,.125f,number,GARLAND,.72f);
                number++;
            }
            move(TREE,0,0,0);
            box(TREE_X-.45f,0,TREE_Z-.45f,TREE_X+.45f,FOOT+.1f,TREE_Z+.45f,Sprite.SPRUCE_LOG,PURE,PLAIN,1);
            for (int k=0;k<=layers;k++) for (int j=n;j>=-n;j--) for (int i=-n;i<=n;i++) {
                if (!there[i+n][k][j+n]) continue;
                float y=FOOT+k*s,x=TREE_X+(i-.5f)*s,z=TREE_Z+(j-.5f)*s,d=(float)Math.hypot(i,j)*s,rim=Math.clamp(d/branch(y+.5f*s),0f,1.1f);
                boolean above=k<layers && there[i+n][k+1][j+n];
                float best=9;
                int lamp=0;
                for (var l:near) {
                    float dx=l[0]-x-.5f*s,dy=l[1]-y-.5f*s,dz=l[2]-z-.5f*s,q=dx*dx+dy*dy+dz*dz;
                    if (q<best) {
                        best=q;
                        lamp=(int)l[3];
                    }
                }
                float close=(float)Math.pow(Math.max(0,1-Math.sqrt(best)/.85),1.3);
                move(TREE,lamp,Math.round(255*close),GARLAND);
                for (int face=0;face<5;face++) {
                    var f=FACES[face];
                    int a=i+f[0]+n,b=k+f[1],c=j+f[2]+n;
                    if (a>=0 && a<=2*n && b>=0 && b<=layers && c>=0 && c<=2*n && there[a][b][c]) continue;
                    var picture=sprites[Sprite.SPRUCE_LEAVES.ordinal()];
                    float turn=chance(i,k*3,j+face);
                    int tint=shaded(turn<.5f?0x6fbf7c:0x5aa873,.55+.62*rim);
                    for (int q=0;q<4;q++) {
                        var v=CORNERS[face][q];
                        float open=(.34f+.66f*rim*rim)*(face==1?.55f:v[1]==0 && face>1?.74f:1);
                        shine(x+v[0]*s,y+v[1]*s,z+v[2]*s,f[0],f[1],f[2],open);
                        float half=turn<.5f?0:.5f;
                        vertex(x+v[0]*s,y+v[1]*s,z+v[2]*s,picture.getU(half+PICTURE[q][0]*.5f),picture.getV(half+PICTURE[q][1]*.5f),tint,1,lit[0],lit[1],lit[2],NEEDLE);
                    }
                }
                // Snow on the ends of the branches.
                if (!above && rim>.52f && chance(i+7*k,k,j)<.50f) box(x-.012f,y+s,z-.012f,x+s+.012f,y+s+.06f+.05f*chance(k,i,j),z+s+.012f,Sprite.SNOW,PURE,NEEDLE,1);
            }
            beads();
            balls();
            // The star turns above everything.
            move(STAR,0,0,0);
            px=TREE_X;
            py=TALL+.55f;
            pz=TREE_Z;
            final float p=.085f;
            for (int j=-8;j<=8;j++) for (int i=-8;i<=8;i++) {
                float in=star(i*p,j*p);
                if (in<=0) continue;
                // Thicker towards its middle, like cut glass.
                cube(i*p,j*p,0,p,p,.07f+.34f*Math.min(1,in*1.6f),Sprite.GOLD_BLOCK,in>.45f?0xfffbe4:in>.2f?0xfff0b0:0xffdd70,LIT);
            }
            px=py=pz=0;
            still();
            halos.add(new Halo(TREE_X,TALL+.55f,TREE_Z+.5f,6.4f,0xffd66b,RAYS,1,0));
        }
        /** How far inside of a star with five points something is, from 0 at its edge to 1. */
        private static float star(float x,float y) {
            double turn=Math.TAU/5,a=Math.atan2(x,y),k=Math.abs(a-turn*Math.round(a/turn))/(turn*.5),r=Math.hypot(x,y);
            // The edge is a straight line between a point and a corner next to it.
            double ox=.70,cx=.31*Math.cos(turn*.5),cy=.31*Math.sin(turn*.5),b=k*turn*.5,edge=ox*cy/(cy*Math.cos(b)+(ox-cx)*Math.sin(b));
            return (float)(1-r/edge);
        }        /** A golden chain that runs the other way round. */
        private void beads() {
            float along=0,next=0;
            int i=0;
            for (float u=0;u<1;u+=.0004f) {
                float y=FOOT+.42f+u*(TALL-FOOT-1.1f),r=cone(y)*1.03f+.05f;
                double a=-u*Math.TAU*6.1+2.4;
                along+=(float)(r*Math.TAU*6.1*.0004);
                if (along<next) continue;
                next+=.15f;
                i++;
                if (Math.sin(a)<-.25) continue;
                move(TREE,i*23,40,0);
                cube(TREE_X+r*(float)Math.cos(a),y-.05f*(float)Math.abs(Math.sin(i*.35)),TREE_Z+r*(float)Math.sin(a),.092f,.092f,.092f,Sprite.GOLD_BLOCK,i%4==0?0xffffff:0xffe08a,BALL);
            }
        }
        private static final int[] GLASS={0xff4256,0xffcf4a,0xdfe8ff,0xa86bff,0x4aa8ff,0xff5fb8};
        private void balls() {
            for (int i=0;i<130;i++) {
                float u=(i+.5f)/130,y=FOOT+.12f+(1-(float)Math.sqrt(1-u*.985f))*(TALL-FOOT-.5f)*1.02f;
                double a=i*2.39996+.4;
                if (Math.sin(a)<-.2) continue;
                float r=cone(y)*1.06f+.05f,size=.32f-.13f*(y-FOOT)/(TALL-FOOT),x=TREE_X+r*(float)Math.cos(a),z=TREE_Z+r*(float)Math.sin(a);
                int rgb=GLASS[i%GLASS.length];
                move(TREE,i*41,255,0);
                // Three boxes through each other look round.
                cube(x,y,z,size,size*.68f,size*.68f,Sprite.WHITE_CONCRETE,rgb,BALL);
                cube(x,y,z,size*.68f,size,size*.68f,Sprite.WHITE_CONCRETE,rgb,BALL);
                cube(x,y,z,size*.68f,size*.68f,size,Sprite.WHITE_CONCRETE,rgb,BALL);
                cube(x,y+size*.56f,z,size*.26f,size*.2f,size*.26f,Sprite.GOLD_BLOCK,PURE,BALL);
            }
            // Sweets between them.
            for (int i=0;i<15;i++) {
                float y=FOOT+.35f+i*.36f;
                double a=1.571+1.15*Math.sin(i*2.3+.5);
                float r=cone(y)*1.07f+.04f;
                move(TREE,0,0,0);
                cane(TREE_X+r*(float)Math.cos(a),y-.12f,TREE_Z+r*(float)Math.sin(a),.46f,.065f);
            }
        }
        private void cane(float x,float y,float z,float tall,float s) {
            int parts=Math.round(tall/s);
            for (int i=0;i<parts+4;i++) {
                float vx=x+(i<parts?0:i-parts<2?(i-parts)*s:2*s),vy=i<parts?i*s:i-parts<2?parts*s:(parts-(i-parts-1))*s;
                if (i==parts+1) vx=x+s;
                box(vx,y+vy,z,vx+s,y+vy+s,z+s,Sprite.WHITE_CONCRETE,i/2%2==0?0xffffff:0xf0384c,PLAIN,1.1f);
            }
        }

        // ---- Presents ----
        private static final int[] PAPER={0xf3f1fb,0x8f5be0,0xf0c25a,0xd93a50,0x3a9d74,0x3f7be0},RIBBON={0x7be35c,0xff4fc3,0xe5344c,0xfff3dc,0x4fc3ff,0xffd24a};
        private void presents() {
            still();
            // All around the tree, inside of the rails.
            for (int i=0;i<17;i++) {
                double a=.10+i*.184;
                float r=TRACK-1.15f-.75f*chance(i,4,4),x=TREE_X+r*(float)Math.cos(a),z=TREE_Z+r*(float)Math.sin(a),w=.62f+.50f*chance(i,6,2),h=.50f+.62f*chance(i,9,7);
                int paper=(i*5+2)%6;
                shadows.add(new float[]{x,z,w,.4f});
                present(x,.25f,z,w,h,PAPER[paper],RIBBON[(i*7+(paper==i%6?1:3))%6]);
            }
            float[][] loose={{-5.75f,-1.25f,.60f,.50f,3,5},{-5.15f,-.75f,.40f,.34f,5,3},{5.35f,-.75f,.52f,.44f,1,5},{-8.4f,-6.9f,.70f,.62f,4,3},{-7.6f,-6.75f,.50f,.40f,2,2}};
            for (var g:loose) {
                shadows.add(new float[]{g[0],g[1],g[2],.5f});
                present(g[0],floor(g[0],g[1]),g[1],g[2],g[3],PAPER[(int)g[4]],RIBBON[(int)g[5]]);
            }
        }        private void present(float x,float y,float z,float w,float h,int paper,int ribbon) {
            float r=w*.5f,s=w*.09f,out=.012f,l=r+w*.035f,b=w*.15f;
            box(x-r,y,z-r,x+r,y+h*.78f,z+r,Sprite.WHITE_WOOL,paper,PLAIN,1);
            box(x-l,y+h*.76f,z-l,x+l,y+h,z+l,Sprite.WHITE_WOOL,paper,PLAIN,1.1f);
            box(x-s,y,z-l-out,x+s,y+h+out,z+l+out,Sprite.WHITE_CONCRETE,ribbon,PLAIN,1);
            box(x-l-out,y,z-s,x+l+out,y+h+out,z+s,Sprite.WHITE_CONCRETE,ribbon,PLAIN,1);
            for (int side=-1;side<=1;side+=2) {
                cube(x+side*b*1.25f,y+h+out+b*.67f,z,b*1.7f,b*1.35f,b*1.1f,Sprite.WHITE_CONCRETE,ribbon,PLAIN);
                cube(x+side*b*2.05f,y+h+b*1.45f,z,b*.84f,b,b*.9f,Sprite.WHITE_CONCRETE,ribbon,PLAIN);
            }
            cube(x,y+h+b*.55f,z,b,b*1.05f,b*1.4f,Sprite.WHITE_CONCRETE,shaded(ribbon,.8),PLAIN);
        }

        // ---- The train ----
        private void track() {
            still();
            for (int i=0;i<76;i++) {
                double a=Math.TAU*i/76;
                float x=TREE_X+TRACK*(float)Math.cos(a),z=TREE_Z+TRACK*(float)Math.sin(a);
                turned(x,.275f,z,a,.78f,.05f,.14f,Sprite.STRIPPED_SPRUCE_LOG,0xb79a78);
            }
            for (int side=-1;side<=1;side+=2) for (int i=0;i<152;i++) {
                double a=Math.TAU*(i+.5)/152;
                float r=TRACK+side*.215f;
                turned(TREE_X+r*(float)Math.cos(a),.325f,TREE_Z+r*(float)Math.sin(a),a,.05f,.06f,(float)(Math.TAU*r/152)+.01f,Sprite.IRON_BLOCK,0xd8def0);
            }
        }
        /** A box that looks along the rails: how deep it is away from the tree, how high, how long. */
        private void turned(float x,float y,float z,double a,float deep,float high,float along,Sprite sprite,int rgb) {
            var picture=sprites[sprite.ordinal()];
            float c=(float)Math.cos(a),s=(float)Math.sin(a);
            for (int face=0;face<6;face++) {
                if (face==1) continue;
                var f=FACES[face];
                float nx=f[0]*c-f[2]*s,nz=f[0]*s+f[2]*c;
                if (nz<-.3f) continue;
                for (int i=0;i<4;i++) {
                    var v=CORNERS[face][i];
                    float dx=(v[0]-.5f)*deep,dz=(v[2]-.5f)*along,vx=x+dx*c-dz*s,vy=y+(v[1]-.5f)*high,vz=z+dx*s+dz*c;
                    shine(vx,vy,vz,nx,f[1],nz,1);
                    vertex(vx,vy,vz,picture.getU(PICTURE[i][0]*.4f),picture.getV(PICTURE[i][1]*.2f),rgb,1,lit[0],lit[1],lit[2],PLAIN);
                }
            }
        }
        /** The engine and its cars. Each one is built around 0 and drives to the right, winter.glsl puts it on the rails. */
        private void train() {
            px=TREE_X;
            py=.2f;
            pz=TREE_Z+TRACK+.3f;
            Sprite plain=Sprite.WHITE_CONCRETE;
            int red=0xe0344a,dark=0x2f3348,gold=0xffcf5a;
            move(TRAIN,0,0,0);
            cube(-.02f,.17f,0,.66f,.07f,.30f,plain,dark,PLAIN);
            cube(.08f,.33f,0,.44f,.25f,.25f,plain,red,PLAIN);
            cube(.08f,.33f,0,.44f,.17f,.31f,plain,red,PLAIN);
            for (float x:new float[]{-.06f,.10f,.26f}) cube(x,.33f,0,.035f,.27f,.33f,Sprite.GOLD_BLOCK,PURE,BALL);
            cube(.32f,.33f,0,.04f,.20f,.20f,plain,dark,PLAIN);
            cube(.20f,.53f,0,.10f,.18f,.10f,plain,dark,PLAIN);
            cube(.20f,.64f,0,.16f,.07f,.16f,Sprite.GOLD_BLOCK,PURE,BALL);
            cube(0,.50f,0,.10f,.10f,.10f,Sprite.GOLD_BLOCK,PURE,BALL);
            cube(-.24f,.40f,0,.24f,.40f,.32f,plain,0x2f8a5f,PLAIN);
            cube(-.24f,.48f,0,.13f,.14f,.335f,Sprite.GLOWSTONE,0xffd890,LIT);
            cube(-.24f,.63f,0,.32f,.06f,.40f,plain,gold,PLAIN);
            cube(-.24f,.675f,0,.30f,.04f,.38f,Sprite.SNOW,PURE,PLAIN);
            cube(.37f,.15f,0,.09f,.10f,.30f,plain,gold,PLAIN);
            cube(.36f,.42f,0,.05f,.08f,.08f,Sprite.GLOWSTONE,0xfff0c0,LIT);
            glow(.42f,.42f,0,1.5f,0xffe0a0,.95f);
            wheels(.62f,.07f);
            for (int i=1;i<10;i++) {
                move(TRAIN,i,0,0);
                int body=new int[]{0x2f8a5f,0x3f6fd8,0xe0344a,0x8f5be0,0xf0b23a}[(i-1)%5];
                cube(-.36f,.14f,0,.14f,.03f,.05f,plain,dark,PLAIN);
                cube(0,.17f,0,.58f,.06f,.30f,plain,dark,PLAIN);
                wheels(.48f,.055f);
                if (i==1) {
                    cube(0,.29f,0,.50f,.20f,.32f,plain,red,PLAIN);
                    cube(0,.40f,0,.42f,.06f,.24f,Sprite.COAL_BLOCK,0xc8cce0,PLAIN);
                    cube(0,.33f,0,.52f,.03f,.335f,Sprite.GOLD_BLOCK,PURE,BALL);
                    continue;
                }
                cube(0,.27f,0,.54f,.16f,.32f,plain,body,PLAIN);
                cube(0,.35f,0,.56f,.03f,.34f,Sprite.GOLD_BLOCK,PURE,BALL);
                // A small tree, presents, a snowman, and more presents.
                if (i%4==3) for (int k=0;k<4;k++) {
                    cube(0,.41f+.10f*k,0,.28f-.065f*k,.10f,.28f-.065f*k,Sprite.SPRUCE_LEAVES,0x86d890,NEEDLE);
                    cube(0,.46f+.10f*k,0,.24f-.06f*k,.02f,.24f-.06f*k,Sprite.SNOW,PURE,PLAIN);
                } else if (i==4 || i==8) {
                    cube(0,.45f,0,.22f,.20f,.22f,Sprite.SNOW,PURE,PLAIN);
                    cube(0,.62f,0,.16f,.15f,.16f,Sprite.SNOW,PURE,PLAIN);
                    cube(0,.55f,0,.18f,.035f,.18f,Sprite.WHITE_WOOL,0xe0384c,PLAIN);
                    cube(0,.72f,0,.20f,.03f,.20f,plain,dark,PLAIN);
                    cube(0,.78f,0,.12f,.10f,.12f,plain,dark,PLAIN);
                    cube(0,.62f,.09f,.04f,.03f,.05f,plain,0xff8a2a,PLAIN);
                } else {
                    present(-.13f,.35f,0,.23f,.20f,PAPER[i%6],RIBBON[(i+3)%6]);
                    present(.13f,.35f,.02f,.20f,.27f,PAPER[(i+2)%6],RIBBON[i%6]);
                }
            }
            px=py=pz=0;
            still();
        }
        private void wheels(float wide,float r) {
            for (int side=-1;side<=1;side+=2) for (int k=-1;k<=1;k+=wide>.5f?1:2) {
                cube(k*wide*.36f,r+.04f,side*.16f,2*r,2*r*.7f,.035f,Sprite.WHITE_CONCRETE,0x3a3f58,PLAIN);
                cube(k*wide*.36f,r+.04f,side*.16f,2*r*.7f,2*r,.035f,Sprite.WHITE_CONCRETE,0x3a3f58,PLAIN);
                cube(k*wide*.36f,r+.04f,side*.18f,r*.6f,r*.6f,.02f,Sprite.GOLD_BLOCK,PURE,PLAIN);
            }
        }

        // ---- The garlands of the sky ----
        /** They run from the star in all directions and end outside of the picture. */
        private void garlands() {
            float x=TREE_X,y=TALL+.05f,z=TREE_Z;
            float[][] ends={{-8.5f,4.7f,.5f,1.5f},{-16.5f,3.8f,-6.5f,2.1f},{-23,5.2f,-15,2.0f},{-30,8.4f,-25,2.2f},{12.5f,4.4f,.5f,1.2f},{19,4.6f,-8,1.5f},{24,6.8f,-18,1.4f}};
            for (var e:ends) string(x,y,z,e[0],e[1],e[2],e[3],.15f);
        }

        // ---- The ice ----
        /** Crystals on the drifts: x, z, height, color. */
        private static final float[][] CRYSTALS={{-6.9f,-8.0f,3.1f,0x6fc8ff},{-4.55f,-1.6f,1.05f,0x8fb4ff},{4.65f,-1.0f,.85f,0x7fe0ff},{-13.4f,-16.4f,4.6f,0x9a8cff},{-3.1f,-18.8f,2.4f,0x74e4ff},
                {15.4f,-8.4f,3.4f,0x8fa4ff},{17,-19.4f,5,0x6fd4ff}};
        private void crystals() {
            int seed=0;
            for (var c:CRYSTALS) {
                float x=c[0],z=c[1],tall=c[2];
                int rgb=(int)c[3];
                // A tall one in the middle, smaller ones lean away from it.
                spike(x,z,0,0,tall,seed++,rgb);
                for (int i=0;i<6;i++) {
                    double a=i*1.05+chance(seed,i,1)*.5;
                    float lean=.34f+.30f*chance(seed,i,2),high=tall*(.30f+.36f*chance(seed,i,3)),off=.17f*tall;
                    spike(x+off*(float)Math.cos(a),z+.6f*off*(float)Math.sin(a),lean*(float)Math.cos(a),.6f*lean*(float)Math.sin(a),high,seed*7+i,rgb);
                }
                move(STILL,seed*37,0,0);
                glow(x,tall*.42f,z+tall*.25f,tall*1.9f,rgb,.34f);
                still();
            }
        }
        private void spike(float x,float z,float leanX,float leanZ,float tall,int seed,int rgb) {
            float wide=.15f*tall+.09f,step=Math.max(.09f,tall/13),y=floor(x,z)-.05f;
            int parts=Math.round(tall/step);
            move(STILL,seed*37,0,0);
            for (int i=0;i<parts;i++) {
                float t=i/(float)parts,w=wide*(t<.62f?1-.22f*t:(1-t)/.38f*.86f+.05f),high=y+i*step;
                // Two boxes through each other cut the corners off. The number of the light is how high it is in the crystal.
                move(STILL,seed*37,Math.round(255*t),0);
                box(x+leanX*(i*step)-w*.5f,high,z+leanZ*(i*step)-w*.33f,x+leanX*(i*step)+w*.5f,high+step+.004f,z+leanZ*(i*step)+w*.33f,Sprite.BLUE_ICE,shaded(rgb,.86+.3*chance(seed,i,4)),CRYSTAL,1);
                box(x+leanX*(i*step)-w*.33f,high,z+leanZ*(i*step)-w*.5f,x+leanX*(i*step)+w*.33f,high+step+.006f,z+leanZ*(i*step)+w*.5f,Sprite.BLUE_ICE,shaded(rgb,.95+.3*chance(seed,i,5)),CRYSTAL,1);
            }
            still();
        }

        // ---- The penguins ----
        /** Each is built around 0 and looks along x. winter.glsl lets them skate. */
        private void penguins() {
            int[] scarfs={0xe0384c,0x3fae6d,0x4f8fe8,0xf0b23a,0xc65bff};
            var plain=Sprite.WHITE_CONCRETE;
            int dark=0x46548c,orange=0xff9a34;
            for (int i=0;i<5;i++) {
                px=-3;
                pz=-6;
                move(SKATER,i,0,0);
                cube(0,.36f,0,.34f,.50f,.38f,plain,dark,PLAIN);
                cube(-.01f,.36f,0,.40f,.38f,.32f,plain,dark,PLAIN);
                cube(.08f,.34f,0,.27f,.42f,.33f,Sprite.SNOW,PURE,PLAIN);
                cube(.05f,.33f,0,.18f,.34f,.395f,Sprite.SNOW,PURE,PLAIN);
                cube(.02f,.74f,0,.30f,.28f,.32f,plain,dark,PLAIN);
                cube(.12f,.71f,0,.13f,.18f,.335f,Sprite.SNOW,PURE,PLAIN);
                cube(.24f,.71f,0,.14f,.06f,.10f,plain,orange,PLAIN);
                for (int side=-1;side<=1;side+=2) {
                    cube(.185f,.785f,side*.085f,.03f,.055f,.045f,plain,0x10131f,PLAIN);
                    cube(.12f,.765f,side*.172f,.06f,.07f,.01f,plain,0x10131f,PLAIN);
                    cube(.05f,.07f,side*.10f,.26f,.07f,.13f,plain,orange,PLAIN);
                    cube(.05f,.02f,side*.10f,.32f,.035f,.03f,Sprite.IRON_BLOCK,PURE,PLAIN);
                    // The wings are spread and beat a little.
                    move(SKATER,i,side>0?2:1,0);
                    cube(-.01f,.46f,side*.27f,.17f,.07f,.20f,plain,dark,PLAIN);
                    cube(-.01f,.43f,side*.36f,.13f,.05f,.10f,plain,dark,PLAIN);
                    move(SKATER,i,0,0);
                }
                cube(.02f,.605f,0,.37f,.09f,.38f,Sprite.WHITE_WOOL,scarfs[i],PLAIN);
                cube(-.23f,.57f,.08f,.20f,.07f,.09f,Sprite.WHITE_WOOL,scarfs[i],PLAIN);
                // Every second one has a hat.
                if (i%2==0) {
                    cube(.01f,.89f,0,.34f,.07f,.35f,Sprite.WHITE_WOOL,PURE,PLAIN);
                    cube(-.02f,.96f,0,.25f,.10f,.25f,Sprite.WHITE_WOOL,0xe0384c,PLAIN);
                    cube(-.08f,1.03f,0,.15f,.08f,.15f,Sprite.WHITE_WOOL,0xe0384c,PLAIN);
                    cube(-.17f,1.03f,0,.10f,.10f,.10f,Sprite.WHITE_WOOL,PURE,PLAIN);
                }
            }
            px=pz=0;
            still();
        }
        // ---- Santa ----
        /** The sleigh and six reindeer in a row. They fly to the right along x, winter.glsl leads them over the sky. */
        private void santa() {
            py=9;
            pz=-14;
            var plain=Sprite.WHITE_CONCRETE;
            var wool=Sprite.WHITE_WOOL;
            int red=0xe0344a,white=0xf8f6ff,gold=0xffcf5a,brown=0xd69a68,dark=0x9a6a4c;
            move(SLEIGH,0,0,0);
            float x=-3.4f;
            cube(x,.42f,0,1.30f,.36f,.72f,wool,red,PLAIN);
            cube(x-.52f,.78f,0,.26f,.52f,.72f,wool,red,PLAIN);
            cube(x+.62f,.62f,0,.12f,.44f,.68f,wool,red,PLAIN);
            cube(x,.60f,0,1.34f,.05f,.76f,Sprite.GOLD_BLOCK,PURE,BALL);
            cube(x-.52f,1.05f,0,.30f,.05f,.76f,Sprite.GOLD_BLOCK,PURE,BALL);
            for (int side=-1;side<=1;side+=2) {
                cube(x+.05f,.06f,side*.30f,1.72f,.06f,.07f,Sprite.GOLD_BLOCK,PURE,BALL);
                cube(x+.94f,.16f,side*.30f,.07f,.22f,.07f,Sprite.GOLD_BLOCK,PURE,BALL);
                cube(x-.4f,.16f,side*.30f,.06f,.18f,.05f,Sprite.GOLD_BLOCK,PURE,PLAIN);
                cube(x+.4f,.16f,side*.30f,.06f,.18f,.05f,Sprite.GOLD_BLOCK,PURE,PLAIN);
            }
            // He himself, with the sack behind him.
            cube(x+.12f,.86f,0,.42f,.52f,.46f,wool,red,PLAIN);
            cube(x+.12f,.76f,0,.44f,.08f,.48f,plain,0x2b2d3a,PLAIN);
            cube(x+.14f,1.26f,0,.32f,.30f,.32f,plain,0xf0b890,PLAIN);
            cube(x+.24f,1.16f,0,.20f,.24f,.36f,wool,white,PLAIN);
            cube(x+.12f,1.43f,0,.38f,.08f,.38f,wool,white,PLAIN);
            cube(x+.08f,1.54f,0,.30f,.16f,.30f,wool,red,PLAIN);
            cube(x-.02f,1.67f,0,.22f,.12f,.20f,wool,red,PLAIN);
            cube(x-.16f,1.66f,0,.12f,.12f,.12f,wool,white,PLAIN);
            for (int side=-1;side<=1;side+=2) cube(x+.38f,.98f,side*.24f,.36f,.13f,.13f,wool,red,PLAIN);
            cube(x-.24f,1.02f,0,.42f,.62f,.60f,wool,0xb8834e,PLAIN);
            cube(x-.24f,1.38f,0,.24f,.14f,.30f,wool,0xb8834e,PLAIN);
            present(x-.26f,1.40f,.16f,.22f,.18f,PAPER[1],RIBBON[5]);
            move(SLEIGH,0,0,0);
            cube(x+1.02f,.62f,0,.10f,.12f,.12f,Sprite.GLOWSTONE,0xffe0a8,LIT);
            glow(x+1.02f,.62f,.1f,1.7f,WARM,.8f);
            glow(x-.1f,.7f,.4f,3.6f,0xffb860,.28f);
            for (int pair=0;pair<3;pair++) for (int side=-1;side<=1;side+=2) {
                float d=-1.0f+pair*1.45f,z=side*.30f;
                int phase=pair*70+(side>0?35:0);
                move(SLEIGH,1,0,phase);
                cube(d,.62f,z,.74f,.32f,.28f,wool,brown,PLAIN);
                cube(d+.40f,.84f,z,.18f,.34f,.18f,wool,brown,PLAIN);
                cube(d+.52f,1.04f,z,.34f,.20f,.20f,wool,brown,PLAIN);
                cube(d-.40f,.72f,z,.10f,.12f,.12f,wool,white,PLAIN);
                cube(d+.24f,.62f,z,.07f,.34f,.30f,wool,red,PLAIN);
                for (int e=-1;e<=1;e+=2) {
                    cube(d+.42f,1.28f,z+e*.08f,.05f,.32f,.05f,plain,0xd8b88a,PLAIN);
                    cube(d+.50f,1.36f,z+e*.12f,.18f,.05f,.05f,plain,0xd8b88a,PLAIN);
                    cube(d+.34f,1.44f,z+e*.13f,.16f,.05f,.05f,plain,0xd8b88a,PLAIN);
                }
                boolean first_=pair==2 && side>0;
                cube(d+.71f,1.03f,z,.08f,.08f,.08f,plain,first_?0xff3040:0x2b2430,first_?LIT:PLAIN);
                if (first_) glow(d+.75f,1.03f,z+.1f,1.5f,0xff3040,.95f);
                // The legs run. How far a hoof goes depends on how low it is.
                for (int leg=0;leg<4;leg++) {
                    move(SLEIGH,2,leg<2?0:255,phase+(leg%2)*110);
                    cube(d+(leg<2?-.28f:.28f),.27f,z+(leg%2==0?-.08f:.08f),.09f,.42f,.09f,wool,dark,PLAIN);
                }
                move(SLEIGH,1,0,phase);
                if (pair<2) cube(d+1.1f,.74f,z,.80f,.025f,.025f,plain,gold,PLAIN);
            }
            move(SLEIGH,0,0,0);
            for (int side=-1;side<=1;side+=2) cube(x+1.45f,.74f,side*.30f,1.55f,.025f,.025f,plain,gold,PLAIN);
            py=pz=0;
            still();
        }

        private void halo(Halo h) {
            float r=h.size*.5f,own=2*chance((int)(h.x*97),(int)(h.y*89),(int)(h.z*83));
            // The shader puts the corners around the place after it has moved it.
            for (int k=0;k<4;k++) vertex(h.x,h.y,h.z,(PICTURE[k][0]*2-1)*r,(1-2*PICTURE[k][1])*r,h.rgb,h.strength,own,0,0,h.kind,h.motion);
        }
    }
}
