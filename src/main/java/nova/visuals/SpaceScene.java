package nova.visuals;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A planet that is so small that one sees how round it is, on the title screen. A fox sits on it, a rose stands below glass, and a
 * telescope looks at the galaxy that turns above. Around it are a world with a ring of stones, a moon, asteroids, comets and now and
 * then a whale. Everything is built once in the background, afterwards only the shaders move it, see space.glsl. The player stands at
 * x=0, z=0 at the height 0, and the camera looks towards negative z.
 */
final class SpaceScene implements TitleStage.Scene {
    private static final Identifier SHADER=id("core/title_space");
    /** The planet of the title screen, and in the lobby a camp on another one (LobbyCamp) and a mirror below a galaxy (LobbyMirage). */
    static final Pipes TITLE=new Pipes("title_space",null),CAMP=new Pipes("lobby_camp","CAMP"),MIRAGE=new Pipes("lobby_mirage","MIRAGE");
    static final class Pipes {
        final boolean mirrors;
        /**
         * Blocks, light, everything small in the air (lights, blossoms and falling stars), the blocks of the galaxy, so far away that they
         * are only light (title_galaxy.vsh), the picture of the galaxy and of the clouds (title_deep.fsh), and the blocks as the sun sees them.
         */
        final RenderPipeline solid,glow,air,galaxy,deep,cast;
        Pipes(String name,String place) {
            mirrors="MIRAGE".equals(place);
            solid=blocks(name,place,mirrors,new ColorTargetState(Optional.empty(),GpuFormat.RGBA8_UNORM,ColorTargetState.WRITE_ALL),true);
            glow=blocks(name+"_glow",place,mirrors,new ColorTargetState(new BlendFunction(BlendFactor.ONE_MINUS_DST_COLOR,BlendFactor.ONE,BlendFactor.ZERO,BlendFactor.ONE)),false);
            air=BeachScene.as(place,RenderPipeline.builder().withLocation(id("pipeline/"+name+"_air")))
                    .withVertexShader(id("core/title_space_air")).withFragmentShader(id("core/title_flakes"))
                    .withBindGroupLayout(plain())
                    .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                    .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false))
                    .withColorTargetState(new ColorTargetState(new BlendFunction(BlendFactor.ONE,BlendFactor.ONE_MINUS_SRC_ALPHA,BlendFactor.ZERO,BlendFactor.ONE))).withCull(false).build();
            galaxy=BeachScene.as(place,RenderPipeline.builder().withLocation(id("pipeline/"+name+"_galaxy")))
                    .withVertexShader(id("core/title_galaxy")).withFragmentShader(id("core/title_galaxy"))
                    .withBindGroupLayout(plain())
                    .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                    .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false))
                    .withColorTargetState(new ColorTargetState(new BlendFunction(BlendFactor.ONE_MINUS_DST_COLOR,BlendFactor.ONE,BlendFactor.ZERO,BlendFactor.ONE))).withCull(false).build();
            deep=BeachScene.as(place,RenderPipeline.builder().withLocation(id("pipeline/"+name+"_deep")))
                    .withVertexShader("core/screenquad").withFragmentShader(id("core/title_deep"))
                    .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                    .withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.RGBA16_FLOAT,ColorTargetState.WRITE_ALL)).withCull(false).build();
            cast=BeachScene.as(place,RenderPipeline.builder().withLocation(id("pipeline/"+name+"_cast")))
                    .withVertexShader(SHADER).withFragmentShader(id("core/scene_cast"))
                    .withVertexBinding(0,corner())
                    .withBindGroupLayout(plain())
                    .withPrimitiveTopology(PrimitiveTopology.QUADS)
                    .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
                    .withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.RGBA8_UNORM,ColorTargetState.WRITE_ALL)).withCull(false).build();
        }
    }
    private static BindGroupLayout plain() {
        return BindGroupLayout.builder().withUniform("Projection",UniformType.UNIFORM_BUFFER).withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER).build();
    }
    /** The last number of title_space_air.vsh. */
    private static final int GRAINS=90+26+2,
            /** The last numbers of title_galaxy.vsh. */
            STARS=92000+3*3200;
    private static final int DEEP_W=3072,DEEP_H=2048,STRIPS=64;

    static VertexFormat corner() {
        return VertexFormat.builder(0)
                .addAttribute("Position",GpuFormat.RGB32_FLOAT)
                .addAttribute("Sprite",GpuFormat.RG32_FLOAT)
                .addAttribute("Tint",GpuFormat.RGBA8_UNORM)
                .addAttribute("Light",GpuFormat.RGBA8_UNORM)
                .addAttribute("Motion",GpuFormat.RGBA8_UNORM).build();
    }
    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("nova_visuals",path); }
    private static RenderPipeline blocks(String name,String place,boolean mirrors,ColorTargetState color,boolean depth) {
        var layout=BindGroupLayout.builder()
                .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                .withUniform("Blocks",UniformType.COMBINED_IMAGE_SAMPLER)
                .withUniform("Shadow",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Most",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Least",UniformType.COMBINED_IMAGE_SAMPLER)
                .withUniform("Deep",UniformType.COMBINED_IMAGE_SAMPLER);
        if (mirrors) layout.withUniform("Mirror",UniformType.COMBINED_IMAGE_SAMPLER);
        return BeachScene.as(place,RenderPipeline.builder().withLocation(id("pipeline/"+name)))
                .withVertexShader(SHADER).withFragmentShader(SHADER)
                .withVertexBinding(0,corner())
                .withBindGroupLayout(layout.build())
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,depth))
                .withColorTargetState(color).withCull(false).build();
    }

    private final SceneMesh mesh;
    private final Pipes pipes;
    private TextureTarget deep;
    private int painted;
    private boolean closed;

    SpaceScene() { this(TITLE); }
    SpaceScene(Pipes pipes) {
        this.pipes=pipes;
        var atlas=Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        var sprites=new TextureAtlasSprite[Sprite.values().length];
        for (var sprite:Sprite.values()) sprites[sprite.ordinal()]=atlas.getSprite(Identifier.withDefaultNamespace("block/"+sprite.name().toLowerCase(Locale.ROOT)));
        mesh=new SceneMesh(pipes==TITLE?"Nova planet":pipes==CAMP?"Nova camp":"Nova mirage",()->{
            var done=(pipes==TITLE?new Builder(sprites):pipes==CAMP?new LobbyCamp(sprites):new LobbyMirage(sprites)).build();
            return SceneMesh.Built.of(done.data,done.at,done.solid,done.near,0,1<<Builder.SKY|1<<Builder.WORLD,1<<Builder.CROWN|1<<Builder.GRASS,.12f);
        });
    }
    /** Only one of them has a ground that shows everything once more. */
    @Override public boolean mirrors() { return pipes.mirrors; }
    @Override public boolean prepare() {
        if (closed) return false;
        paint();
        if (!mesh.next()) return false;
        EffectQuads.prepare(6*mesh.quads);
        return painted==STRIPS;
    }
    /** One strip of the galaxy for each frame, so that none of them takes long. */
    private void paint() {
        if (painted==STRIPS) return;
        if (deep==null) deep=new TextureTarget("Nova galaxy",DEEP_W,DEEP_H,GpuFormat.RGBA16_FLOAT,null);
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova galaxy",deep.getColorTextureView(),Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(pipes.deep));
            pass.enableScissor(painted*(DEEP_W/STRIPS),0,DEEP_W/STRIPS,DEEP_H);
            pass.draw(3,1,0,0);
        }
        painted++;
    }
    @Override public void cast(RenderPass pass,WinterScene.Look look) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipes.cast));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(look.more,look.color,look.offset,look.numbers));
        pass.setVertexBuffer(0,mesh.buffer().slice());
        EffectQuads.draw(pass,0,mesh.near);
    }
    @Override public void draw(RenderPass pass,WinterScene.Look look,GpuTextureView mirror) {
        bind(pass,pipes.solid,look,mirror);
        look.blocks(pass,mesh.parts,mesh.solid,-1e9f);
    }
    @Override public void light(RenderPass pass,WinterScene.Look look,boolean all) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipes.galaxy));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(look.more,look.color,look.offset,look.numbers));
        pass.draw(6*STARS,1,0,0);
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipes.air));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(look.more,look.color,look.offset,look.numbers));
        pass.draw(6*GRAINS,1,0,0);
        bind(pass,pipes.glow,look,null);
        EffectQuads.draw(pass,mesh.solid,mesh.quads-mesh.solid);
    }
    private void bind(RenderPass pass,RenderPipeline pipeline,WinterScene.Look look,GpuTextureView mirror) {
        var atlas=Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
        pass.setUniform("Blocks",atlas.getTextureView(),atlas.getSampler());
        SceneLight.bind(pass);
        if (pipes.mirrors) pass.setUniform("Mirror",mirror==null?atlas.getTextureView():mirror,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        pass.setUniform("Deep",deep.getColorTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(look.more,look.color,look.offset,look.numbers));
        pass.setVertexBuffer(0,mesh.buffer().slice());
    }
    @Override public void close() {
        closed=true;
        mesh.close();
        if (deep!=null) deep.destroyBuffers();
        deep=null;
    }

    enum Sprite { CALCITE, TUFF, WHITE_CONCRETE, WHITE_WOOL, AMETHYST_BLOCK, OAK_LEAVES, STRIPPED_BIRCH_LOG, SPRUCE_PLANKS, GOLD_BLOCK, WHITE_CONCRETE_POWDER, TERRACOTTA, IRON_BLOCK, OBSIDIAN, CRYING_OBSIDIAN, QUARTZ_BLOCK_TOP,
        BLACKSTONE, BLACKSTONE_TOP, POLISHED_BLACKSTONE, POLISHED_BLACKSTONE_BRICKS, CRACKED_POLISHED_BLACKSTONE_BRICKS, CHISELED_POLISHED_BLACKSTONE, GILDED_BLACKSTONE,
        BASALT_SIDE, SMOOTH_BASALT, POLISHED_BASALT_SIDE, NETHERITE_BLOCK, MAGMA, SOUL_FIRE_0, SOUL_FIRE_1,
        STRIPPED_SPRUCE_LOG, SPRUCE_LOG, SPRUCE_LEAVES, DARK_OAK_PLANKS, STRIPPED_MANGROVE_LOG, STRIPPED_BAMBOO_BLOCK, CHERRY_LOG, CHERRY_LEAVES, STONE, MOSS_BLOCK, DEEPSLATE_TILES,
        OAK_PLANKS, DARK_OAK_LOG, REDSTONE_LAMP_ON, NOTE_BLOCK, JUKEBOX_SIDE, JUKEBOX_TOP, BOOKSHELF,
        BAMBOO_BLOCK, BAMBOO_LARGE_LEAVES, BAMBOO_PLANKS, BARREL_SIDE, BARREL_TOP, MOSSY_COBBLESTONE, GRASS_BLOCK_TOP, RED_WOOL, CUT_COPPER, LILY_PAD }
    /** Builds everything. Worker thread. */
    static class Builder {
        static final int VERTEX=8;
        /** What the shader does with a face, see title_space.fsh. */
        static final int PLAIN=0,SKY=1,HALO=2,WORLD=3,STONE=4,LEAF=5,GLASS=6,FLESH=7,DUST=8;
        /** How it moves, see title_space.vsh. */
        static final int STILL=0,CROWN=1,FOX=2,BALL=3,RING=4,MOON=5,ROCK=6,WHALE=7,GRASS=8;
        /** The planet, repeated in space.glsl. */
        static final float ROUND=16;
        record Lamp(float x,float y,float z,int rgb,float power,float reach) {}
        /** With an own number it moves and pulses with the blossom that has the same one, else it is -1. */
        record Halo(float x,float y,float z,float size,int rgb,float strength,int own,int sway) {
            Halo(float x,float y,float z,float size,int rgb,float strength) { this(x,y,z,size,rgb,strength,-1,0); }
        }

        final TextureAtlasSprite[] sprites;
        final ArrayList<Lamp> lamps=new ArrayList<>();
        final ArrayList<Halo> halos=new ArrayList<>();
        int[] data=new int[70000*4*VERTEX];
        int at,solid,near;
        /** Where the thing stands that is built now. Null for the middle of the scene. */
        Matrix4f pose;
        final Vector3f spot=new Vector3f(),out=new Vector3f();
        int moves,first,second,third;
        float glow;

        Builder(TextureAtlasSprite[] sprites) { this.sprites=sprites; }
        Builder build() {
            // Lamps first: everything after them is lit by them.
            shine(ROSE_X,.42f,ROSE_Z,0xff4a5e,.85f,.62f);
            shine(SCOPE_X-.72f,.14f,SCOPE_Z+.60f,0xffb45a,1.15f,.85f);
            shine(4.55f,.40f,.95f,0xa070ff,1.0f,1.0f);
            shine(-6.3f,.35f,1.7f,0x5fd8ff,.9f,.9f);
            shine(-4.3f,1.9f,-1.1f,0x7fc8f0,.62f,1.7f);
            shine(1.95f,.30f,-2.1f,0xc890ff,.8f,.7f);
            fox();
            rose();
            telescope();
            tree();
            crystals();
            moss();
            ground();
            near=at/(4*VERTEX);
            giant();
            moon();
            rocks();
            whale();
            sky();
            Layers.part(data,at/(4*VERTEX),VERTEX);
            solid=at/(4*VERTEX);
            glass();
            dust();
            for (var h:halos) halo(h);
            return this;
        }

        // ---- Small things ----
        static float chance(int x,int y,int z) {
            int h=x*374761393+y*668265263+z*1274126177;
            h=(h^h>>>13)*1103515245;
            return ((h^h>>>16)&0xffff)/65536f;
        }
        static double smooth(double from,double to,double v) {
            double t=Math.clamp((v-from)/(to-from),0.,1.);
            return t*t*(3-2*t);
        }
        static int shaded(int rgb,double k) {
            return (int)Math.min(255,(rgb>>16&255)*k)<<16|(int)Math.min(255,(rgb>>8&255)*k)<<8|(int)Math.min(255,(rgb&255)*k);
        }
        static int blend(int a,int b,double t) {
            t=Math.clamp(t,0.,1.);
            int c=0;
            for (int s=0;s<24;s+=8) c|=(int)Math.round((a>>s&255)*(1-t)+(b>>s&255)*t)<<s;
            return c;
        }
        static int part(float v) { return Math.round(255*Math.clamp(v,0f,1f)); }
        /** The height is counted from the round ground. */
        void shine(float x,float over,float z,int rgb,float power,float reach) { lamps.add(new Lamp(x,height(x,z)+over,z,rgb,power,reach)); }
        void move(int how,int a,int b,int c) {
            moves=how;
            first=a;
            second=b;
            third=c;
        }
        /** Everything stands upright on the round ground, so further away it leans outwards. */
        void stand(float x,float z,float turned) {
            var up=new Vector3f(x,(float)Math.sqrt(ROUND*ROUND-x*x-z*z),z).normalize();
            pose=new Matrix4f().translate(x,height(x,z),z).rotate(new Quaternionf().rotationTo(new Vector3f(0,1,0),up)).rotateY(turned);
        }
        int lit(Vector3f p,Vector3f n) {
            float r=0,g=0,b=0;
            for (var l:lamps) {
                float dx=l.x-p.x,dy=l.y-p.y,dz=l.z-p.z,d=(float)Math.sqrt(dx*dx+dy*dy+dz*dz)+1e-3f,q=d/l.reach;
                if (q>3) continue;
                float k=l.power*Math.max(0,.30f+.70f*(dx*n.x+dy*n.y+dz*n.z)/d)/(1+3*q*q)*(1-q/3);
                r+=k*(l.rgb>>16&255)/255f;
                g+=k*(l.rgb>>8&255)/255f;
                b+=k*(l.rgb&255)/255f;
            }
            return part(r)|part(g)<<8|part(b)<<16;
        }
        void vertex(float x,float y,float z,float nx,float ny,float nz,float u,float v,int rgb,float free,int kind) {
            if (at+VERTEX>data.length) data=Arrays.copyOf(data,data.length*3/2);
            spot.set(x,y,z);
            out.set(nx,ny,nz);
            if (pose!=null) {
                pose.transformPosition(spot);
                pose.transformDirection(out);
            }
            data[at++]=Float.floatToRawIntBits(spot.x);
            data[at++]=Float.floatToRawIntBits(spot.y);
            data[at++]=Float.floatToRawIntBits(spot.z);
            data[at++]=Float.floatToRawIntBits(u);
            data[at++]=Float.floatToRawIntBits(v);
            data[at++]=rgb>>16&255|rgb&0xff00|(rgb&255)<<16|255<<24;
            data[at++]=part(free)|255<<8|part(glow)<<16|kind<<24;
            // The light of the leaves goes down the stem without a step: every corner has its own, by its height.
            if (moves==CROWN && kind==PLAIN) third=(int)Math.round(255*Math.pow(smooth(-.25,2.0,y),2.3)*(.80+.20*nz+.12*nx-(ny<0?.22:0)));
            data[at++]=moves==STILL?lit(spot,out):first&255|(second&255)<<8|(third&255)<<16|moves<<24;
        }
        static final int[][] FACES={{0,1,0},{0,-1,0},{0,0,1},{1,0,0},{-1,0,0},{0,0,-1}};
        static final int[][][] CORNERS={
                {{0,1,0},{0,1,1},{1,1,1},{1,1,0}},{{0,0,1},{0,0,0},{1,0,0},{1,0,1}},{{0,1,1},{0,0,1},{1,0,1},{1,1,1}},
                {{1,1,1},{1,0,1},{1,0,0},{1,1,0}},{{0,1,0},{0,0,0},{0,0,1},{0,1,1}},{{1,1,0},{1,0,0},{0,0,0},{0,1,0}}};
        static final int[][] PICTURE={{0,0},{0,1},{1,1},{1,0}};
        void face(int face,float x0,float y0,float z0,float x1,float y1,float z1,Sprite sprite,int rgb,int kind,float open,float grain) {
            var picture=sprites[sprite.ordinal()];
            var n=FACES[face];
            float w=Math.min(1,(x1-x0)*grain),h=Math.min(1,(y1-y0)*grain),d=Math.min(1,(z1-z0)*grain),wide=face==3 || face==4?d:w,high=face<2?d:h;
            // Not every face begins at the same corner of the picture.
            float u0=(1-wide)*chance(Math.round(x0*41),Math.round(y0*41),face),v0=(1-high)*chance(Math.round(z0*41),Math.round(y0*41),face+7);
            for (int i=0;i<4;i++) {
                var c=CORNERS[face][i];
                vertex(c[0]==0?x0:x1,c[1]==0?y0:y1,c[2]==0?z0:z1,n[0],n[1],n[2],picture.getU(u0+PICTURE[i][0]*wide),picture.getV(v0+PICTURE[i][1]*high),rgb,
                        open*(face==1?.62f:face>1 && c[1]==0?.82f:1),kind);
            }
        }
        void box(float x0,float y0,float z0,float x1,float y1,float z1,Sprite sprite,int rgb,int kind) {
            for (int f=0;f<6;f++) face(f,x0,y0,z0,x1,y1,z1,sprite,rgb,kind,1,1);
        }
        /** The same around its middle. */
        void cube(float x,float y,float z,float w,float h,float d,Sprite sprite,int rgb,int kind) { box(x-w*.5f,y-h*.5f,z-d*.5f,x+w*.5f,y+h*.5f,z+d*.5f,sprite,rgb,kind); }
        void halo(Halo h) {
            var picture=PICTURE;
            float r=h.size*.5f;
            int rgb=shaded(h.rgb,h.strength);
            pose=null;
            move(h.own<0?STILL:CROWN,Math.max(h.own,0),h.sway,0);
            glow=0;
            for (int k=0;k<4;k++) vertex(h.x,h.y,h.z,0,1,0,(picture[k][0]*2-1)*r,(1-2*picture[k][1])*r,rgb,chance((int)(h.x*97),(int)(h.y*89),(int)(h.z*83)),HALO);
        }

        // ---- The ground ----
        /** Craters: where, how wide, how deep. */
        static final float[][] CRATERS={{-2.75f,2.35f,1.05f,.30f},{3.15f,2.55f,1.45f,.40f},{5.4f,-.6f,1.1f,.30f},{-5.9f,3.4f,1.35f,.34f},{.95f,3.75f,.55f,.16f},{-1.0f,4.55f,.42f,.13f},{1.55f,-1.25f,.55f,.15f},{-3.1f,-1.9f,.6f,.16f},{7.6f,2.2f,1.2f,.3f},{-8.0f,.4f,1.0f,.26f}};
        /** Where moss grows, see title_space_air.vsh. */
        static final float[][] MOSS={{-3.7f,.5f,1.35f},{2.5f,-1.4f,1.0f},{-.8f,2.9f,.85f},{6.4f,1.6f,.8f}};
        float height(float x,float z) {
            double r=Math.hypot(x,z),y=Math.sqrt(Math.max(1,ROUND*ROUND-r*r))-ROUND,calm=smooth(.9,2.3,r);
            double bumps=.13*Math.sin(x*1.3+z*.7)+.10*Math.sin(z*1.9-x*.6+1)+.06*Math.sin(x*3.1+z*2.7);
            for (var c:CRATERS) {
                double q=Math.hypot(x-c[0],z-c[1])/c[2];
                if (q<1.45) y+=q<1?-c[3]*(1-q*q*q*1.35):c[3]*.35*(1-smooth(1,1.45,q));
            }
            return (float)(y+bumps*calm);
        }
        float step(float x,float z) { return Math.round(height(x,z)*8)/8f; }
        double moss(float x,float z) {
            double best=0;
            for (var m:MOSS) best=Math.max(best,1.15-Math.hypot(x-m[0],z-m[1])/m[2]);
            return best+.35*(chance(Math.round(x*4),3,Math.round(z*4))-.5);
        }
        void ground() {
            final float c=.25f;
            pose=null;
            move(STILL,0,0,0);
            for (float z=6.5f;z>-7;z-=c) for (float x=-11.5f;x<11.5f;x+=c) {
                float mx=x+c/2,mz=z+c/2;
                if (mx*mx+mz*mz>132) continue;
                float y=step(mx,mz);
                int i=Math.round(x/c),k=Math.round(z/c);
                double patch=.5+.5*Math.sin(mx*.9+1.3*Math.sin(mz*.7))*Math.cos(mz*1.1+.8*Math.sin(mx*.5)),deep=0;
                for (var o:CRATERS) deep=Math.max(deep,1-Math.hypot(mx-o[0],mz-o[1])/o[2]);
                int rgb=blend(0xa7a2cf,0x7f86bd,patch);
                rgb=blend(rgb,0x5d5c98,smooth(0,.6,deep)*.75);
                rgb=shaded(rgb,.88+.20*chance(i,1,k));
                boolean grown=moss(mx,mz)>.18;
                if (grown) rgb=shaded(blend(0x3fa8a0,0x62d6b8,chance(i,2,k)),.80+.20*chance(k,4,i));
                float around=step(mx+c,mz)+step(mx-c,mz)+step(mx,mz+c)+step(mx,mz-c),open=Math.clamp(1+(y-around/4)*1.4f,.62f,1f);
                glow=grown?.10f:0;
                face(0,x,y-c,z,x+c,y,z+c,grown?Sprite.WHITE_WOOL:Sprite.CALCITE,rgb,PLAIN,open,1);
                glow=0;
                for (int f=2;f<6;f++) {
                    var n=FACES[f];
                    float low=step(mx+n[0]*c,mz+n[2]*c);
                    if (low<y) face(f,x,low,z,x+c,y,z+c,Sprite.CALCITE,shaded(blend(rgb,0x5a5a94,grown?.75:.25),.92),PLAIN,.95f,1);
                }
            }
            // Loose stones, larger and smaller ones, nowhere in a row.
            for (int i=0;i<46;i++) {
                float a=chance(i,31,5)*6.2832f,r=1.5f+7.5f*(float)Math.sqrt(chance(i,37,9)),x=r*(float)Math.cos(a),z=r*(float)Math.sin(a)*.62f+.6f,s=.06f+.22f*(float)Math.pow(chance(i,41,2),3);
                if (Math.hypot(x+1.50,z-.45)<.8 || Math.hypot(x-ROSE_X,z-ROSE_Z)<.6 || Math.hypot(x-SCOPE_X,z-SCOPE_Z)<.9) continue;
                stand(x,z,chance(i,43,3)*3);
                int rgb=shaded(blend(0x8d8bbd,0x6a6fa6,chance(i,47,1)),.85+.25*chance(i,53,1));
                cube(0,s*.36f,0,s*1.3f,s*.9f,s,Sprite.TUFF,rgb,PLAIN);
                if (s>.12f) {
                    cube(s*.35f,s*.30f,s*.30f,s*.9f,s*.7f,s*.8f,Sprite.TUFF,shaded(rgb,.92),PLAIN);
                    cube(-s*.20f,s*.80f,-s*.06f,s*.7f,s*.5f,s*.6f,Sprite.TUFF,shaded(rgb,1.08),PLAIN);
                }
            }
            pose=null;
        }
        /** Thin blades that shine a little at their tips, and small flowers between them. */
        void moss() {
            pose=null;
            for (int m=0;m<MOSS.length;m++) for (int i=0;i<(m==0?120:70);i++) {
                float a=chance(i,m,61)*6.2832f,r=MOSS[m][2]*1.05f*(float)Math.sqrt(chance(i,m,67)),x=MOSS[m][0]+r*(float)Math.cos(a),z=MOSS[m][1]+r*(float)Math.sin(a);
                if (moss(x,z)<.2) continue;
                float y=step(x,z)-.02f,h=.07f+.13f*chance(i,m,71),w=.011f;
                int own=(int)(255*chance(i,m,73)),rgb=blend(0x3fb5a6,0x8ff0d0,chance(i,m,79));
                boolean flower=i%9==0;
                if (flower) h+=.06f;
                for (int k=0;k<3;k++) {
                    move(GRASS,own,Math.round(255*(k+1)/3f),0);
                    glow=.10f+.16f*k;
                    float o=.012f*k*(chance(i,k,83)-.5f)*2;
                    box(x-w+o,y+h*k/3,z-w,x+w+o,y+h*(k+1)/3,z+w,Sprite.WHITE_CONCRETE,shaded(rgb,.65+.18*k),PLAIN);
                }
                if (flower) {
                    int petal=i%18==0?0xbfa2ff:0x9fe4ff;
                    glow=.62f;
                    cube(x,y+h+.02f,z,.075f,.030f,.030f,Sprite.WHITE_CONCRETE,petal,PLAIN);
                    cube(x,y+h+.02f,z,.030f,.030f,.075f,Sprite.WHITE_CONCRETE,petal,PLAIN);
                    glow=.85f;
                    cube(x,y+h+.034f,z,.030f,.026f,.030f,Sprite.WHITE_CONCRETE,0xfff0b8,PLAIN);
                }
            }
            glow=0;
        }

        // ---- What stands on it ----
        /** Crystals grow out of the ground in groups. */
        void crystals() {
            float[][] groups={{4.55f,.95f,1.0f,0},{-6.3f,1.7f,.95f,1},{1.95f,-2.1f,.62f,2},{-7.4f,-1.2f,.8f,0},{7.3f,-.6f,.9f,1}};
            int[][] colors={{0x9d6bff,0xc79bff},{0x4fc4f2,0xa4ecff},{0xb884ff,0xeab6ff}};
            for (int g=0;g<groups.length;g++) {
                var o=groups[g];
                var tone=colors[(int)o[3]];
                for (int i=0;i<8;i++) {
                    float a=i*2.4f+g,r=i==0?0:(.16f+.24f*chance(i,g,91))*o[2],tall=(i==0?1.25f:.40f+.52f*chance(i,g,97))*o[2],w=(i==0?.105f:.060f+.035f*chance(i,g,101))*o[2];
                    stand(o[0],o[1],.4f*g);
                    pose.translate(r*(float)Math.cos(a),-.06f,r*(float)Math.sin(a)).rotateZ(-(float)Math.cos(a)*r*1.35f/o[2]).rotateX((float)Math.sin(a)*r*1.35f/o[2]).rotateY(a);
                    move(STILL,0,0,0);
                    int steps=6;
                    for (int k=0;k<steps;k++) {
                        float u=k/(float)steps,v=(k+1f)/steps,wide=w*(k<4?1-.05f*k:k==4?.58f:.26f);
                        glow=.16f+.34f*u;
                        box(-wide,tall*u,-wide*.88f,wide,tall*v,wide*.88f,Sprite.AMETHYST_BLOCK,blend(tone[0],tone[1],u),PLAIN);
                    }
                }
                halos.add(new Halo(o[0],height(o[0],o[1])+.40f*o[2],o[1]+.05f,2.1f*o[2],tone[0],.20f));
            }
            glow=0;
            pose=null;
        }
        /** Where the leaves of the tree are: middle and how large. */
        static final float[][] CLOUDS={{0,2.35f,0,.78f},{-.75f,2.02f,.18f,.58f},{.72f,1.92f,.10f,.60f},{.10f,2.85f,-.10f,.52f},{-.35f,1.85f,-.55f,.50f},{.28f,1.98f,.58f,.46f}};
        /** A tree with leaves that shine in the dark. */
        void tree() {
            final float x=-4.3f,z=-1.1f,c=.105f;
            stand(x,z,.3f);
            // The stem bends to the light.
            for (int i=0;i<26;i++) {
                float u=i/26f,w=.125f*(1-.55f*u)+.10f*(float)Math.exp(-u*9),px=.24f*(float)Math.sin(u*3.4f)*(1-.3f*u),pz=.10f*(float)Math.sin(u*4.1f+1);
                move(CROWN,20,Math.round(255*u*u*.8f),0);
                box(px-w,u*2.05f-.08f,pz-w*.9f,px+w,(i+1.12f)/26*2.05f-.08f,pz+w*.9f,Sprite.STRIPPED_BIRCH_LOG,shaded(0xb7a9dc,.97+.06*chance(i,3,3)),PLAIN);
            }
            // Arms that carry the leaves.
            for (int b=1;b<CLOUDS.length;b++) for (int i=0;i<9;i++) {
                float u=i/9f,from=1.10f+.12f*b,w=.052f*(1-.5f*u),sx=.24f*(float)Math.sin(from/2.05f*3.4f)*.8f;
                float px=sx+(CLOUDS[b][0]-sx)*u,py=from+(CLOUDS[b][1]-.15f-from)*u*u*.5f+(CLOUDS[b][1]-.15f-from)*u*.5f,pz=CLOUDS[b][2]*u;
                move(CROWN,20,Math.round(255*(.3f+.4f*u)),0);
                cube(px,py,pz,w*2.6f,w*2.6f,w*2.6f,Sprite.STRIPPED_BIRCH_LOG,0xab9cce,PLAIN);
            }
            // The leaves: small cubes in round heaps, only the outer ones.
            var cells=new HashMap<Integer,Integer>();
            int n=17;
            for (int j=0;j<30;j++) for (int k=-n;k<=n;k++) for (int i=-n;i<=n;i++) {
                float px=i*c,py=1.15f+j*c,pz=k*c;
                for (int b=0;b<CLOUDS.length;b++) {
                    var o=CLOUDS[b];
                    double q=Math.sqrt(Math.pow(px-o[0],2)+Math.pow((py-o[1])*1.25,2)+Math.pow(pz-o[2],2))/o[3];
                    if (q+.34*(chance(i,j,k)-.5)<.92) cells.put(cell(i,j,k),b);
                }
            }
            for (int j=0;j<30;j++) for (int k=-n;k<=n;k++) for (int i=-n;i<=n;i++) {
                var b=cells.get(cell(i,j,k));
                if (b==null) continue;
                float px=i*c,py=1.15f+j*c,pz=k*c,up=(py-1.3f)/1.9f;
                boolean blossom=chance(i,j+50,k)>.88;
                int rgb=blend(blend(0x3f9fc6,0x86d8ea,up+.3*(chance(k,j,i)-.5)),0xa394f2,Math.max(0,.75*chance(b,7,7)*(.3+up)));
                if (blossom) rgb=chance(k,i,j)<.5?0xe2c4ff:0xc9f4ff;
                int free=0;
                for (int dj=-1;dj<=1;dj++) for (int dk=-1;dk<=1;dk++) for (int di=-1;di<=1;di++) if (!cells.containsKey(cell(i+di,j+dj,k+dk))) free++;
                // Between the heaps it is darker, and at their tops lighter.
                float air=Math.clamp(.42f+free/19f,.45f,1.12f);
                rgb=shaded(rgb,air);
                glow=blossom?.70f:.10f+.20f*Math.clamp(up,0,1)*air;
                int own=(int)(255*chance(i,j,k+9)),sway=Math.round(255*Math.clamp(.5f+.5f*up,0,1));
                move(CROWN,own,sway,255);
                // Only the ones that one can see from the front.
                if (blossom && !cells.containsKey(cell(i,j,k+1))) {
                    var o=pose.transformPosition(new Vector3f(px,py,pz+c*.9f));
                    halos.add(new Halo(o.x,o.y,o.z,.62f,chance(k,i,j)<.5?0xc88cff:0x7fdcff,.50f,own,sway));
                }
                for (int f=0;f<6;f++) {
                    var d=FACES[f];
                    if (cells.containsKey(cell(i+d[0],j+d[1],k+d[2]))) continue;
                    face(f,px-c/2,py-c/2,pz-c/2,px+c/2,py+c/2,pz+c/2,Sprite.OAK_LEAVES,rgb,LEAF,j<8?.80f:1,3.5f);
                }
            }
            glow=0;
            pose=null;
            move(STILL,0,0,0);
            halos.add(new Halo(x-.2f,height(x,z)+2.3f,z+.2f,3.6f,0x6fc0f0,.13f));
        }
        static int cell(int i,int j,int k) { return i+64|j+4<<8|k+64<<16; }
        static final float ROSE_X=1.42f,ROSE_Z=.85f;
        /** The rose: a foot of wood, a stem with leaves and red petals around each other. The glass comes last. */
        void rose() {
            stand(ROSE_X,ROSE_Z,.35f);
            move(STILL,0,0,0);
            for (int i=0;i<3;i++) {
                float w=.27f-.035f*i;
                box(-w,.045f*i-.03f,-w*.72f,w,.045f*(i+1)-.03f,w*.72f,Sprite.SPRUCE_PLANKS,i==1?0xd8b070:0xb48a5c,PLAIN);
                box(-w*.72f,.045f*i-.03f,-w,w*.72f,.045f*(i+1)-.032f,w,Sprite.SPRUCE_PLANKS,i==1?0xd2aa6c:0xae8558,PLAIN);
            }
            for (int i=0;i<9;i++) cube(.018f*(float)Math.sin(i*.7f),.115f+i*.030f,.012f*(float)Math.sin(i*.9f+1),.020f,.032f,.020f,Sprite.WHITE_CONCRETE,i%2==0?0x3f8f4c:0x4aa157,PLAIN);
            for (int i=0;i<3;i++) {
                float side=i%2==0?1:-1,y=.17f+.055f*i;
                cube(side*.050f,y,0,.075f,.014f,.040f,Sprite.WHITE_CONCRETE,0x4fae5c,PLAIN);
                cube(side*.090f,y+.012f,0,.040f,.014f,.026f,Sprite.WHITE_CONCRETE,0x5cc06a,PLAIN);
            }
            glow=.34f;
            float y=.42f;
            cube(0,y,0,.070f,.080f,.070f,Sprite.WHITE_WOOL,0xb81a34,PLAIN);
            for (int ring=0;ring<2;ring++) for (int i=0;i<4+ring;i++) {
                double a=i*6.2832/(4+ring)+ring*.5;
                float r=.042f+.030f*ring;
                cube(r*(float)Math.cos(a),y-.004f-.020f*ring,r*(float)Math.sin(a),.052f,.066f-.012f*ring,.052f,Sprite.WHITE_WOOL,ring==0?0xd62642:0xf04a5e,PLAIN);
            }
            cube(0,y+.040f,0,.036f,.022f,.036f,Sprite.WHITE_WOOL,0xff7282,PLAIN);
            glow=0;
            // One petal has fallen.
            cube(.13f,.112f,.07f,.036f,.010f,.028f,Sprite.WHITE_WOOL,0xe23a50,PLAIN);
            pose=null;
            halos.add(new Halo(ROSE_X,height(ROSE_X,ROSE_Z)+.42f,ROSE_Z,.95f,0xff4a62,.32f));
        }
        void glass() {
            stand(ROSE_X,ROSE_Z,.35f);
            move(STILL,0,0,0);
            glow=0;
            // A tube that closes in a dome: how high and how wide.
            float[][] shape={{.105f,.200f},{.420f,.205f},{.510f,.188f},{.575f,.148f},{.615f,.085f},{.630f,.001f}};
            int sides=20;
            for (int k=0;k+1<shape.length;k++) for (int i=0;i<sides;i++) {
                double a=i*6.2832/sides,b=(i+1)*6.2832/sides;
                float[][] c={{shape[k+1][1],shape[k+1][0],0},{shape[k][1],shape[k][0],0},{shape[k][1],shape[k][0],1},{shape[k+1][1],shape[k+1][0],1}};
                for (var p:c) {
                    double w=p[2]==0?a:b;
                    vertex(p[0]*(float)Math.cos(w),p[1],p[0]*(float)Math.sin(w),0,1,0,(float)(w/6.2832),(p[1]-.105f)/.525f,0xffffff,1,GLASS);
                }
            }
            pose=null;
        }
        static final float SCOPE_X=2.95f,SCOPE_Z=-.55f;
        /** A telescope on three legs that looks at the heart of the galaxy, and a lantern beside it. */
        void telescope() {
            move(STILL,0,0,0);
            for (int leg=0;leg<3;leg++) {
                double a=leg*2.0944+.6;
                stand(SCOPE_X,SCOPE_Z,0);
                pose.translate(.36f*(float)Math.cos(a),-.05f,.36f*(float)Math.sin(a)).rotateZ((float)(.36*Math.cos(a))).rotateX((float)(-.36*Math.sin(a)));
                box(-.026f,0,-.026f,.026f,.98f,.026f,Sprite.SPRUCE_PLANKS,0xa8794e,PLAIN);
                box(-.036f,.40f,-.036f,.036f,.46f,.036f,Sprite.GOLD_BLOCK,0xf2cf86,PLAIN);
            }
            stand(SCOPE_X,SCOPE_Z,0);
            pose.translate(0,.98f,0);
            cube(0,0,0,.13f,.10f,.13f,Sprite.GOLD_BLOCK,0xe8c47c,PLAIN);
            pose.translate(0,.13f,0).rotateY(.42f).rotateX(.52f);
            // Along its own z, the large glass looks to negative z.
            box(-.085f,-.085f,-.70f,.085f,.085f,.10f,Sprite.WHITE_CONCRETE,0xe9e4f2,PLAIN);
            box(-.064f,-.064f,.10f,.064f,.064f,.42f,Sprite.WHITE_CONCRETE,0xcfc8e2,PLAIN);
            box(-.040f,-.040f,.42f,.040f,.040f,.56f,Sprite.WHITE_CONCRETE,0x3a3650,PLAIN);
            for (float z:new float[]{-.74f,-.30f,.08f,.40f}) {
                float w=z<.09f?.100f:.076f;
                box(-w,-w,z,w,w,z+.055f,Sprite.GOLD_BLOCK,0xf6d48c,PLAIN);
            }
            box(-.060f,.105f,-.22f,-.020f,.145f,.16f,Sprite.WHITE_CONCRETE,0x3a3650,PLAIN);
            // The lantern.
            float x=SCOPE_X-.72f,z=SCOPE_Z+.60f;
            stand(x,z,.5f);
            pose.translate(0,.04f,0);
            box(-.070f,0,-.070f,.070f,.022f,.070f,Sprite.WHITE_CONCRETE,0x34304a,PLAIN);
            box(-.070f,.150f,-.070f,.070f,.176f,.070f,Sprite.WHITE_CONCRETE,0x34304a,PLAIN);
            box(-.034f,.176f,-.034f,.034f,.200f,.034f,Sprite.WHITE_CONCRETE,0x34304a,PLAIN);
            for (int i=0;i<4;i++) cube((i&1)==0?-.058f:.058f,.086f,(i&2)==0?-.058f:.058f,.016f,.128f,.016f,Sprite.WHITE_CONCRETE,0x34304a,PLAIN);
            glow=1;
            cube(0,.080f,0,.072f,.104f,.072f,Sprite.WHITE_CONCRETE,0xffcf82,PLAIN);
            glow=0;
            pose=null;
            halos.add(new Halo(x,height(x,z)+.09f,z,1.15f,0xffa648,.46f));
        }
        /** It sits next to the player with its tail around its feet, and looks at everything up there. */
        void fox() {
            // The same places are in title_space.vsh.
            final float x=-1.50f,y=-.02f,z=.45f;
            int fur=0xf08a34,dark=0xcf6c26,white=0xfff6ea,black=0x33262c;
            var at=new Matrix4f().translate(x,y,z).rotateY(.42f);
            pose=at;
            move(FOX,0,0,0);
            // From the haunches up to the neck.
            for (int side=-1;side<=1;side+=2) {
                cube(side*.105f,.115f,-.075f,.120f,.230f,.250f,Sprite.WHITE_WOOL,shaded(fur,.95),PLAIN);
                cube(side*.105f,.032f,.085f,.080f,.064f,.150f,Sprite.WHITE_WOOL,black,PLAIN);
                cube(side*.060f,.180f,.095f,.074f,.200f,.074f,Sprite.WHITE_WOOL,dark,PLAIN);
                cube(side*.060f,.060f,.100f,.076f,.120f,.080f,Sprite.WHITE_WOOL,black,PLAIN);
            }
            for (int i=0;i<8;i++) {
                float u=i/7f,w=.250f-.055f*u;
                cube(0,.10f+.045f*i,-.095f+.125f*u,w,.052f,.250f-.075f*u,Sprite.WHITE_WOOL,shaded(fur,i%2==0?1:.965),PLAIN);
            }
            for (int i=0;i<5;i++) cube(0,.225f+.045f*i,.098f+.010f*i-.004f*i*i,.125f-.012f*Math.abs(i-2),.047f,.052f,Sprite.WHITE_WOOL,i%2==0?white:shaded(white,.95),PLAIN);
            // The head.
            move(FOX,1,0,0);
            pose=new Matrix4f(at).translate(0,.530f,.070f);
            cube(0,0,0,.290f,.225f,.225f,Sprite.WHITE_WOOL,fur,PLAIN);
            cube(0,-.060f,.155f,.118f,.088f,.125f,Sprite.WHITE_WOOL,white,PLAIN);
            cube(0,-.004f,.145f,.080f,.034f,.110f,Sprite.WHITE_WOOL,fur,PLAIN);
            cube(0,-.024f,.219f,.044f,.036f,.018f,Sprite.WHITE_CONCRETE,black,PLAIN);
            for (int side=-1;side<=1;side+=2) {
                cube(side*.120f,-.066f,.086f,.072f,.096f,.072f,Sprite.WHITE_WOOL,white,PLAIN);
                cube(side*.088f,.022f,.114f,.040f,.062f,.008f,Sprite.WHITE_CONCRETE,0x1d1418,PLAIN);
                glow=.9f;
                cube(side*.080f,.038f,.119f,.015f,.020f,.006f,Sprite.WHITE_CONCRETE,0xffffff,PLAIN);
                glow=0;
                move(FOX,3,side*40+80,60);
                cube(side*.100f,.140f,-.020f,.090f,.060f,.050f,Sprite.WHITE_WOOL,fur,PLAIN);
                cube(side*.100f,.140f,.008f,.050f,.056f,.012f,Sprite.WHITE_WOOL,0xf8ddca,PLAIN);
                move(FOX,3,side*40+80,150);
                cube(side*.106f,.192f,-.022f,.062f,.046f,.044f,Sprite.WHITE_WOOL,black,PLAIN);
                move(FOX,3,side*40+80,255);
                cube(side*.110f,.232f,-.024f,.032f,.036f,.034f,Sprite.WHITE_WOOL,black,PLAIN);
                move(FOX,1,0,0);
            }
            // The tail comes from behind to the side, its tip is white.
            pose=at;
            for (int i=0;i<12;i++) {
                float t=i/11f,w=.075f+.095f*(float)Math.sin(Math.PI*Math.min(1,t*.84+.10)),a=2.1f+2.0f*t,r=.255f+.075f*t;
                move(FOX,2,Math.round(255*t),0);
                cube(r*(float)Math.sin(a)*-1.05f*(t<.12f?.75f:1),w*.5f+.012f+.035f*(1-t),r*(float)Math.cos(a)*.95f,w,w,w,Sprite.WHITE_WOOL,t>.74f?(i%2==0?white:shaded(white,.96)):i%2==0?fur:shaded(fur,.955),PLAIN);
            }
            pose=null;
            move(STILL,0,0,0);
        }
        // ---- What is around it ----
        /** A ball of blocks, only its outer faces. The colors come from the bands. */
        void ball(float size,int cells,boolean moon) {
            float c=size/cells;
            for (int j=-cells;j<=cells;j++) for (int k=-cells;k<=cells;k++) for (int i=-cells;i<=cells;i++) {
                if (!inside(i,j,k,cells)) continue;
                int rgb=0;
                boolean known=false;
                for (int f=0;f<6;f++) {
                    var n=FACES[f];
                    if (inside(i+n[0],j+n[1],k+n[2],cells)) continue;
                    if (!known) {
                        rgb=moon?crust(i/(double)cells,j/(double)cells,k/(double)cells,chance(i,j,k)):bands(i/(double)cells,j/(double)cells,k/(double)cells,chance(i,j,k));
                        known=true;
                    }
                    face(f,(i-.5f)*c,(j-.5f)*c,(k-.5f)*c,(i+.5f)*c,(j+.5f)*c,(k+.5f)*c,moon?Sprite.CALCITE:Sprite.WHITE_CONCRETE_POWDER,rgb,WORLD,1,1/c);
                }
            }
        }
        static boolean inside(int i,int j,int k,int cells) { return i*i+j*j+k*k<=(cells+.35)*(cells+.35); }
        /** Clouds in space, from 0 to 1. */
        static double noise(double x,double y,double z) {
            int i=(int)Math.floor(x),j=(int)Math.floor(y),k=(int)Math.floor(z);
            double a=smooth(0,1,x-i),b=smooth(0,1,y-j),c=smooth(0,1,z-k),sum=0;
            for (int n=0;n<8;n++) sum+=chance(i+(n&1),j+(n>>1&1),k+(n>>2))*((n&1)==0?1-a:a)*((n>>1&1)==0?1-b:b)*((n>>2)==0?1-c:c);
            return sum;
        }
        static double clouds(double x,double y,double z) { return .52*noise(x,y,z)+.27*noise(x*2.03+7,y*2.03+3,z*2.03+5)+.14*noise(x*4.1+1,y*4.1+9,z*4.1+2)+.07*noise(x*8.3+4,y*8.3+6,z*8.3+8); }
        /** Storms that turn: where they are around the world and in height, how large, how far they wind up, and the color of the middle. */
        static final double[][] STORMS={{1.15,-.27,.40,5.2,0xffe3cf},{2.55,.33,.20,-4.2,0xf4fbf6},{-.35,.12,.15,3.6,0xdff4f6},{-1.9,-.44,.24,4.4,0xffd9c2},{3.0,-.06,.13,-3.4,0xeaf8f4},{-2.75,.46,.18,3.8,0xe6f4f6},{.35,.55,.13,-3.0,0xf6fbf4},{.45,-.60,.15,3.2,0xcfeaf0}};
        static final int[] BANDS={0x24407e,0x2d5a9c,0x3f7dbb,0x79b9d9,0xc9e6e6,0xf3efe0,0xd9d9d4,0x7fb6d2,0x3a74b2,0x2b5596,0x3f86bf,0x8accdc,0xe9f2e6,0xf6e6cf,0xe8c9ae,0x9fc6d2,0x4a90c4,0x2f63a6,0x4b94c6,0xa6d8df,0xf0efdf,0x9ccbd8,0x4f95c4,0x2e5c9e,0x26447f};
        /** Clouds that go around the world in bands, with threads and whirls where two of them meet. */
        static int bands(double x,double y,double z,double grain) {
            double r=Math.sqrt(x*x+y*y+z*z),a=Math.atan2(z,x);
            y/=r;
            double heart=0;
            int core=0;
            for (var s:STORMS) {
                double dx=Math.atan2(Math.sin(a-s[0]),Math.cos(a-s[0]))*Math.sqrt(1-y*y)*.62,dy=y-s[1],d=Math.hypot(dx,dy)/s[2];
                if (d>=1) continue;
                double w=s[3]*(1-d)*(1-d),c=Math.cos(w),q=Math.sin(w);
                a=s[0]+(dx*c-dy*q)/.62/Math.sqrt(1-y*y);
                y=s[1]+dx*q+dy*c;
                heart=1-smooth(.10,.42,d);
                core=(int)s[4];
            }
            double round=Math.sqrt(Math.max(0,1-y*y)),px=Math.cos(a)*round,pz=Math.sin(a)*round;
            double wide=clouds(px*2.1+5,y*5.5,pz*2.1+5)-.5,fine=clouds(px*5.2+20,y*15,pz*5.2+20)-.5,thread=clouds(px*4.0+40,y*46,pz*4.0+40)-.5;
            double v=y+.120*wide+.055*fine,p=Math.clamp((v+1)*.5*(BANDS.length-1),0.,BANDS.length-1.001);
            int i=(int)p,rgb=blend(BANDS[i],BANDS[i+1],smooth(.22,.78,p-i));
            rgb=shaded(rgb,1+.62*thread+.34*fine);
            // Small white clouds stand in rows above the others.
            double high=clouds(px*9+60,y*24,pz*9+60);
            rgb=blend(rgb,0xfbfaf2,smooth(.60,.74,high)*.75);
            if (heart>0) rgb=blend(rgb,core,heart*.85);
            // The poles are darker.
            return shaded(blend(rgb,0x22386f,smooth(.80,.98,Math.abs(y))*.75),.97+.06*grain);
        }
        static final float[][] HOLES=new float[34][];
        static {
            for (int i=0;i<HOLES.length;i++) {
                double h=2*chance(i,71,3)-1,a=6.2832*chance(i,73,5),r=Math.sqrt(1-h*h);
                HOLES[i]=new float[]{(float)(r*Math.cos(a)),(float)h,(float)(r*Math.sin(a)),.07f+.30f*(float)Math.pow(chance(i,79,7),2.4)};
            }
        }
        /** The moon: pale land, dark plains and craters with a bright edge. */
        static int crust(double x,double y,double z,double grain) {
            double r=Math.sqrt(x*x+y*y+z*z);
            x/=r;
            y/=r;
            z/=r;
            int rgb=blend(0xddd5cc,0x8d8998,smooth(.46,.60,clouds(x*1.7+3,y*1.7+3,z*1.7+3)));
            rgb=shaded(rgb,.80+.42*clouds(x*7+9,y*7+9,z*7+9));
            for (var h:HOLES) {
                double d=Math.acos(Math.clamp(x*h[0]+y*h[1]+z*h[2],-1.,1.))/h[3];
                if (d<.80) rgb=shaded(rgb,.76+.16*d);
                else if (d<1.12) rgb=blend(rgb,0xf6f1ea,.55*(1-Math.abs(d-.96)/.16));
                else if (d<2.3 && h[3]>.17) rgb=blend(rgb,0xf0ebe4,.22*(2.3-d)/1.2*chance((int)(Math.atan2(y-h[1],x-h[0])*9),5,3));
            }
            return shaded(rgb,.95+.09*grain);
        }
        /** The same as in space.glsl. */
        static double ringed(double k) {
            double wide=smooth(0,.05,k)*(1-smooth(.96,1,k))*smooth(0,.012,Math.abs(k-.605)-.040)*(1-.75*(1-smooth(0,.006,Math.abs(k-.860)-.008)));
            return wide*(k<.60?.55+.45*smooth(.05,.40,k):.62)*(.72+.28*Math.sin(k*41+2*Math.sin(k*17)));
        }
        void giant() {
            move(BALL,0,0,0);
            ball(12,54,false);
            // Its ring: thousands of stones, each on its own way, close together in some tracks and with gaps between others.
            for (int i=0;i<21000;i++) {
                double k=chance(i,3,11);
                if (chance(i,5,13)>ringed(k)) continue;
                int a=(int)(65535*(double)chance(i,7,17)),own=(int)(255*k);
                move(RING,a&255,a>>8,own);
                float s=.070f+.17f*(float)Math.pow(chance(i,9,19),4);
                int rgb=shaded(blend(blend(0xf0d9b4,0xb9a08c,.8*chance(i,15,31)),0xa9b0cc,smooth(.35,.95,k+.3*(chance(i,11,23)-.5))),.80+.34*chance(i,13,29));
                box(-s*.6f,-s*.4f,-s*.5f,s*.6f,s*.4f,s*.5f,Sprite.WHITE_CONCRETE,rgb,STONE);
            }
        }
        /** The dust between the stones, a flat ring. Its shader needs only how far outside a place is. */
        void dust() {
            pose=null;
            glow=0;
            move(BALL,0,0,0);
            int parts=128;
            for (int i=0;i<parts;i++) {
                double a=i*2*Math.PI/parts,b=(i+1)*2*Math.PI/parts;
                float in=12*1.36f,far=12*2.34f;
                float[][] c={{in,0,0},{far,0,1},{far,1,1},{in,1,0}};
                for (var p:c) {
                    double w=p[1]==0?a:b;
                    vertex(p[0]*(float)Math.cos(w),0,p[0]*(float)Math.sin(w),0,1,0,p[2],p[1],0xffffff,1,DUST);
                }
            }
            move(STILL,0,0,0);
        }
        void moon() {
            move(MOON,0,0,0);
            ball(4.6f,30,true);
        }
        /** Stones between the worlds, each of some blocks. */
        void rocks() {
            for (int i=0;i<30;i++) {
                move(ROCK,i,0,0);
                int rgb=blend(0x8a86a8,0x6d6a92,chance(i,1,71));
                for (int k=0;k<6;k++) {
                    float x=k==0?0:chance(i,k,73)*1.1f-.55f,y=k==0?0:chance(i,k,79)*.9f-.45f,z=k==0?0:chance(i,k,83)*.9f-.45f,s=k==0?1:.40f+.40f*chance(i,k,89);
                    cube(x,y,z,s*1.15f,s*.9f,s,Sprite.CALCITE,shaded(rgb,.70+.25*chance(i,k,97)),STONE);
                }
            }
        }
        /** A whale out of the dark: a round body of rings, two fins, a wide tail, and lights at its sides like stars. */
        void whale() {
            int parts=30;
            for (int i=0;i<parts;i++) {
                float u=(i+.5f)/parts,x=3.4f-7.4f*u,half=7.4f/parts*.5f;
                // From the head to the tail.
                float h=(float)(u<.10?.55+3.6*u:u<.42?.91+.10*Math.sin((u-.10)/.32*Math.PI):.91*Math.pow(1-(u-.42)/.60,1.25)+.07),w=h*(u<.45?.96f:.96f-.55f*(u-.45f));
                float mid=.10f*(float)Math.sin(u*3)+(u>.6f?.25f*(u-.6f):0);
                move(WHALE,0,0,0);
                int back=blend(0x2f4f96,0x24387a,u),side=blend(0x3f66b4,0x2f4a92,u),belly=blend(0xb4cdee,0x7d9bd2,u);
                box(x-half,mid-h*.18f,-w*.62f,x+half,mid+h*.58f,w*.62f,Sprite.WHITE_WOOL,back,FLESH);
                box(x-half,mid-h*.34f,-w*.70f,x+half,mid+h*.30f,w*.70f,Sprite.WHITE_WOOL,side,FLESH);
                box(x-half,mid-h*.52f,-w*.52f,x+half,mid-h*.17f,w*.52f,Sprite.WHITE_WOOL,i%2==0?belly:shaded(belly,.88),FLESH);
                glow=.95f;
                for (int k=0;k<3;k++) if (u>.08f && u<.88f && chance(i,k,111)<.62f) {
                    float s=.045f+.045f*chance(i,k,113),yy=mid+h*(.24f-.46f*chance(i,k,117));
                    cube(x,yy,w*.70f,s,s,.03f,Sprite.WHITE_CONCRETE,chance(i,k,119)<.7f?0x86ecff:0xc8b4ff,FLESH);
                    cube(x,yy,-w*.70f,s,s,.03f,Sprite.WHITE_CONCRETE,0x86ecff,FLESH);
                }
                glow=0;
            }
            // Its eyes, its fins and its tail.
            for (int side=-1;side<=1;side+=2) {
                cube(2.55f,.02f,side*.70f,.10f,.11f,.05f,Sprite.WHITE_CONCRETE,0x0d1428,FLESH);
                glow=1;
                cube(2.58f,.05f,side*.73f,.03f,.03f,.02f,Sprite.WHITE_CONCRETE,0xe6f6ff,FLESH);
                glow=0;
                move(WHALE,1,0,0);
                for (int k=0;k<7;k++) {
                    float wide=.78f-.09f*k;
                    box(1.45f-wide*.5f,-.30f,side>0?.5f+k*.22f:-.72f-k*.22f,1.45f+wide*.5f,-.21f,side>0?.72f+k*.22f:-.5f-k*.22f,Sprite.WHITE_WOOL,blend(0x35559f,0x5d86cc,k/7.),FLESH);
                }
                move(WHALE,0,0,0);
                for (int k=0;k<6;k++) {
                    float wide=.62f-.07f*k;
                    box(-4.05f-.13f*k-wide*.5f,.19f,side>0?.02f+k*.19f:-.21f-k*.19f,-4.05f-.13f*k+wide*.5f,.27f,side>0?.21f+k*.19f:-.02f-k*.19f,Sprite.WHITE_WOOL,blend(0x2a4186,0x5a80c8,k/6.),FLESH);
                }
            }
            for (int k=0;k<4;k++) cube(-1.25f-.14f*k,.52f+.07f*(k<2?k:3-k),0,.18f,.20f,.09f,Sprite.WHITE_WOOL,0x243a7c,FLESH);
        }
        void sky() {
            pose=null;
            move(STILL,0,0,0);
            for (int k=0;k<4;k++) vertex((PICTURE[k][0]*2-1)*7500,PICTURE[k][1]==0?5000:-3500,-5300,0,0,1,PICTURE[k][0],PICTURE[k][1],0xffffff,1,SKY);
        }
    }
}