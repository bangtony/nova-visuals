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
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;

/**
 * A summer on an island in the Caribbean on the title screen: waves that run up the sand to the feet of the player and leave it wet,
 * palms whose shadows move on it, a forest on the cape, boats, dolphins and parrots. By day, in the evening or
 * at night. Everything is built once in the background, afterwards only the shaders move it, see beach.glsl. The player stands at
 * x=0, z=0 at the height 0, and the camera looks towards negative z, along the coast that goes to the left.
 */
final class BeachScene implements TitleStage.Scene {
    private static final Identifier SHADER=id("core/title_beach"),BREEZE=id("core/title_breeze");
    /** The beach of the title screen, and the bay of the lobby, whose shaders know another coast, see LobbyBay. */
    static final Pipes TITLE=new Pipes("title_beach",null),BAY=new Pipes("lobby_beach","BAY");
    static final class Pipes {
        /** Blocks, light, what is small in the air (spray, flames, dust in the sun and points of light), and the blocks as the sun sees them. */
        final RenderPipeline solid,glow,air,cast;
        Pipes(String name,String place) {
            solid=blocks(name,place,new ColorTargetState(Optional.empty(),GpuFormat.RGBA8_UNORM,ColorTargetState.WRITE_ALL),true);
            glow=blocks(name+"_glow",place,new ColorTargetState(new BlendFunction(BlendFactor.ONE_MINUS_DST_COLOR,BlendFactor.ONE,BlendFactor.ZERO,BlendFactor.ONE)),false);
            air=as(place,RenderPipeline.builder().withLocation(id("pipeline/"+name+"_air")))
                    .withVertexShader(BREEZE).withFragmentShader(id("core/title_flakes"))
                    .withBindGroupLayout(BindGroupLayout.builder()
                            .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                            .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER).build())
                    .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                    .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false))
                    .withColorTargetState(new ColorTargetState(new BlendFunction(BlendFactor.ONE,BlendFactor.ONE_MINUS_SRC_ALPHA,BlendFactor.ZERO,BlendFactor.ONE))).withCull(false).build();
            cast=as(place,RenderPipeline.builder().withLocation(id("pipeline/"+name+"_cast")))
                    .withVertexShader(SHADER).withFragmentShader(id("core/scene_cast"))
                    .withVertexBinding(0,corner())
                    .withBindGroupLayout(BindGroupLayout.builder()
                            .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                            .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER).build())
                    .withPrimitiveTopology(PrimitiveTopology.QUADS)
                    .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
                    .withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.RGBA8_UNORM,ColorTargetState.WRITE_ALL)).withCull(false).build();
        }
    }
    static RenderPipeline.Builder as(String place,RenderPipeline.Builder pipeline) { return place==null?pipeline:pipeline.withShaderDefine(place); }
    /** The clouds, see title_cumulus.fsh. */
    static final RenderPipeline CLOUDS=RenderPipeline.builder().withLocation(id("pipeline/title_cumulus"))
            .withVertexShader("core/screenquad").withFragmentShader(id("core/title_cumulus"))
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.RGBA16_FLOAT,ColorTargetState.WRITE_ALL)).withCull(false).build();
    /** Repeated in title_breeze.vsh. */
    private static final int GRAINS=854;
    private static final int SKY_W=3072,SKY_H=640,STRIPS=48;

    private static VertexFormat corner() {
        return VertexFormat.builder(0)
                .addAttribute("Position",GpuFormat.RGB32_FLOAT)
                .addAttribute("Sprite",GpuFormat.RG32_FLOAT)
                .addAttribute("Tint",GpuFormat.RGBA8_UNORM)
                .addAttribute("Light",GpuFormat.RGBA8_UNORM)
                .addAttribute("Motion",GpuFormat.RGBA8_UNORM).build();
    }
    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("nova_visuals",path); }
    private static RenderPipeline blocks(String name,String place,ColorTargetState color,boolean depth) {
        return as(place,RenderPipeline.builder().withLocation(id("pipeline/"+name)))
                .withVertexShader(SHADER).withFragmentShader(SHADER)
                .withVertexBinding(0,corner())
                .withBindGroupLayout(BindGroupLayout.builder()
                        .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                        .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                        .withUniform("Blocks",UniformType.COMBINED_IMAGE_SAMPLER)
                        .withUniform("Mirror",UniformType.COMBINED_IMAGE_SAMPLER)
                        .withUniform("Shadow",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Most",UniformType.COMBINED_IMAGE_SAMPLER).withUniform("Least",UniformType.COMBINED_IMAGE_SAMPLER)
                        .withUniform("Clouds",UniformType.COMBINED_IMAGE_SAMPLER).build())
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,depth))
                .withColorTargetState(color).withCull(false).build();
    }

    private final SceneMesh mesh;
    private final Pipes pipes;
    private TextureTarget clouds;
    private int painted;
    private boolean closed;

    BeachScene() { this(false); }
    BeachScene(boolean lobby) {
        pipes=lobby?BAY:TITLE;
        var atlas=Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        var sprites=new TextureAtlasSprite[Sprite.values().length];
        for (var sprite:Sprite.values()) sprites[sprite.ordinal()]=atlas.getSprite(Identifier.withDefaultNamespace("block/"+sprite.name().toLowerCase(Locale.ROOT)));
        mesh=new SceneMesh(lobby?"Nova bay":"Nova beach",()->{
            var done=(lobby?new LobbyBay(sprites):new Builder(sprites)).build();
            return SceneMesh.Built.of(done.data,done.at,done.solid,done.near,0,1<<Builder.SKY|1<<Builder.SHORE,1<<Builder.PALM|1<<Builder.BUSH|1<<Builder.HANG|1<<Builder.CLOTH,2);
        });
    }
    @Override public boolean prepare() {
        if (closed) return false;
        paint();
        if (!mesh.next()) return false;
        EffectQuads.prepare(6*mesh.quads);
        return painted==STRIPS;
    }
    /** One strip of the clouds for each frame, so that none of them takes long. */
    private void paint() {
        if (painted==STRIPS) return;
        if (clouds==null) clouds=new TextureTarget("Nova beach clouds",SKY_W,SKY_H,GpuFormat.RGBA16_FLOAT,null);
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova beach clouds",clouds.getColorTextureView(),Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(CLOUDS));
            pass.enableScissor(painted*(SKY_W/STRIPS),0,SKY_W/STRIPS,SKY_H);
            pass.draw(3,1,0,0);
        }
        painted++;
    }
    /** Only what is close enough to throw a shadow that one sees. */
    @Override public void cast(RenderPass pass,WinterScene.Look look) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipes.cast));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(look.more,look.color,look.offset,look.numbers));
        pass.setVertexBuffer(0,mesh.buffer().slice());
        EffectQuads.draw(pass,0,mesh.near);
    }
    @Override public void draw(RenderPass pass,WinterScene.Look look,GpuTextureView mirror) {
        bind(pass,pipes.solid,look,mirror);
        look.blocks(pass,mesh.parts,mesh.solid,-.11f);
    }
    @Override public void light(RenderPass pass,WinterScene.Look look,boolean all) {
        bind(pass,pipes.glow,look,null);
        EffectQuads.draw(pass,mesh.solid,mesh.quads-mesh.solid);
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipes.air));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(look.more,look.color,look.offset,look.numbers));
        pass.draw(6*GRAINS,1,0,0);
    }
    private void bind(RenderPass pass,RenderPipeline pipeline,WinterScene.Look look,GpuTextureView mirror) {
        var atlas=Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
        pass.setUniform("Blocks",atlas.getTextureView(),atlas.getSampler());
        pass.setUniform("Mirror",mirror==null?atlas.getTextureView():mirror,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        SceneLight.bind(pass);
        pass.setUniform("Clouds",clouds.getColorTextureView(),RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(look.more,look.color,look.offset,look.numbers));
        pass.setVertexBuffer(0,mesh.buffer().slice());
    }
    @Override public void close() {
        closed=true;
        mesh.close();
        if (clouds!=null) clouds.destroyBuffers();
        clouds=null;
    }

    enum Sprite {
        STONE, MOSS_BLOCK, JUNGLE_LEAVES, OAK_LEAVES, OAK_PLANKS, BAMBOO_PLANKS, HAY_BLOCK_SIDE, WHITE_WOOL, WHITE_CONCRETE,
        SANDSTONE_TOP, GLOWSTONE, SPRUCE_PLANKS, STRIPPED_OAK_LOG, OAK_LOG, SPRUCE_LOG
    }
    /** Builds everything. Worker thread. */
    static class Builder {
        static final int VERTEX=8;
        /** What the shader does with a face, see title_beach.fsh. */
        static final int PLAIN=0,LAMP=1,LEAF=2,WOODS=3,SKY=4,SHORE=5,SAIL=6,HALO=7,HILL=8;
        /** How it moves, see title_beach.vsh. */
        static final int STILL=0,PALM=1,BUSH=2,GULL=3,PARROT=4,DOLPHIN=5,BOAT=6,FLOAT=7,CRAB=8,TURTLE=9,HANG=10,BALLOON=11,BALL=12,CLOTH=13;
        static final int PURE=0xffffff;
        static final float AWAY=6.5f;

        record Lamp(float x,float y,float z,float power,float reach) {}
        record Halo(float x,float y,float z,float size,int rgb,float strength,int motion) {}

        final TextureAtlasSprite[] sprites;
        final ArrayList<Lamp> lamps=new ArrayList<>();
        final ArrayList<Halo> halos=new ArrayList<>();
        /** Shadows on the sand: x, z, how wide, how deep, strength. */
        final ArrayList<float[]> shadows=new ArrayList<>();
        int[] data=new int[110000*4*VERTEX];
        int at,solid,near;

        Builder(TextureAtlasSprite[] sprites) { this.sprites=sprites; }
        static float chance(int x,int y,int z) {
            int h=x*374761393+y*668265263+z*1274126177;
            h=(h^h>>>13)*1103515245;
            return ((h^h>>>16)&0xffff)/65536f;
        }
        static double smooth(double t) {
            t=Math.clamp(t,0.,1.);
            return t*t*(3-2*t);
        }
        static float mix(float a,float b,float t) { return a+(b-a)*t; }

        Builder build() {
            // Lamps and shadows first: everything after them needs them.
            lights();
            // What is near comes first, so that nothing behind it has to be computed.
            things();
            animals();
            palms();
            boats();
            rocks();
            forest();
            islands();
            Layers.part(data,at/(4*VERTEX),VERTEX);
            coast();
            sky();
            solid=at/(4*VERTEX);
            for (var h:halos) halo(h);
            return this;
        }

        // ---- The coast, as in beach.glsl ----
        double coast(double z) { return 1.9+.62*z+21*Math.exp(-Math.pow((z+43)/8.5,2))-70*smooth((-z-51)/12); }
        double shore(double x,double z) {
            double s=(x-coast(z))*.85,r=Math.hypot((x-9.6)*.72,z+10.5)-2.1,k=Math.clamp(.5+.5*(r-s)/2.4,0.,1.);
            return r*(1-k)+s*k-2.4*k*(1-k);
        }
        float sand(double x,double z) {
            double s=shore(x,z),up=Math.max(0,-s-3),islet=Math.hypot((x-9.6)*.72,z+10.5);
            return (float)(s>0?-.088-.075*s-.0035*s*s:-.088+.055*Math.min(-s,3)+1.5*(1-Math.exp(-up*.075))+.36*Math.exp(-islet*islet*.55));
        }

        // ---- Light ----
        /** Torches in the sand, repeated in title_breeze.vsh: x, z. */
        static final float[][] TORCHES={{-2.55f,-3.9f},{-5.2f,.2f},{7.7f,-9.3f}};
        void lights() {
            for (var t:TORCHES) {
                float y=sand(t[0],t[1]);
                lamps.add(new Lamp(t[0],y+1.55f,t[1],1.05f,2.1f));
                shadows.add(new float[]{t[0]+.35f,t[1]-.30f,.42f,.07f,.35f});
            }
        }
        float lamp(float x,float y,float z,float nx,float ny,float nz) {
            float sum=0;
            for (var l:lamps) {
                float dx=l.x-x,dy=l.y-y,dz=l.z-z,far=dx*dx+dy*dy+dz*dz;
                if (far>l.reach*l.reach*9) continue;
                float d=(float)Math.sqrt(far)+1e-3f,q=d/l.reach;
                sum+=l.power*Math.max(0,.30f+.70f*(dx*nx+dy*ny+dz*nz)/d)/(1+3*q*q)*(1-Math.min(1,q/3));
            }
            return Math.min(1,sum);
        }
        float free(float x,float z) {
            float open=1;
            for (var s:shadows) {
                float q=(float)Math.hypot((x-s[0])/s[2],(z-s[1])/s[3]);
                if (q<1 && s[1]<-18) open-=s[4]*(1-q*q)*(1-q*q);
            }
            return Math.max(.25f,open);
        }

        // ---- Faces ----
        static final int[][] FACES={{0,1,0},{0,-1,0},{0,0,1},{1,0,0},{-1,0,0},{0,0,-1}};
        static final int[][][] CORNERS={
                {{0,1,0},{0,1,1},{1,1,1},{1,1,0}},{{0,0,1},{0,0,0},{1,0,0},{1,0,1}},{{0,1,1},{0,0,1},{1,0,1},{1,1,1}},
                {{1,1,1},{1,0,1},{1,0,0},{1,1,0}},{{0,1,0},{0,0,0},{0,0,1},{0,1,1}},{{1,1,0},{1,0,0},{0,0,0},{0,1,0}}};
        static final int[][] PICTURE={{0,0},{0,1},{1,1},{1,0}};
        int moves,first,second,third;
        void move(int how,int a,int b,int c) {
            moves=how;
            first=a;
            second=b;
            third=c;
        }
        void still() { move(STILL,0,0,0); }
        static int motion(int how,int a,int b,int c) { return a&255|(b&255)<<8|(c&255)<<16|how<<24; }
        int motion() { return motion(moves,first,second,third); }
        static int part(float v) { return Math.round(255*Math.clamp(v,0f,1f)); }
        void vertex(float x,float y,float z,float u,float v,int rgb,float free,float sun,float lamp,int kind,int motion) {
            if (at+VERTEX>data.length) data=Arrays.copyOf(data,data.length*3/2);
            data[at++]=Float.floatToRawIntBits(x);
            data[at++]=Float.floatToRawIntBits(y);
            data[at++]=Float.floatToRawIntBits(z);
            data[at++]=Float.floatToRawIntBits(u);
            data[at++]=Float.floatToRawIntBits(v);
            data[at++]=rgb>>16&255|rgb&0xff00|(rgb&255)<<16|255<<24;
            data[at++]=part(free)|part(sun)<<8|part(lamp)<<16|kind<<24;
            data[at++]=motion;
        }
        static int shaded(int rgb,double k) {
            return (int)Math.min(255,(rgb>>16&255)*k)<<16|(int)Math.min(255,(rgb>>8&255)*k)<<8|(int)Math.min(255,(rgb&255)*k);
        }
        static int blend(int a,int b,double t) {
            int c=0;
            for (int s=0;s<24;s+=8) c|=(int)Math.round((a>>s&255)*(1-t)+(b>>s&255)*t)<<s;
            return c;
        }
        boolean beside(float x,float z) { return Math.abs(x)>(AWAY-z)*1.02f+2.5f; }

        // ---- Parts ----
        void box(float x0,float y0,float z0,float x1,float y1,float z1,Sprite sprite,int rgb,int kind,float open,float sun) {
            var picture=sprites[sprite.ordinal()];
            boolean travels=moves!=STILL && moves!=CLOTH && moves!=BUSH;
            float w=Math.min(1,x1-x0),h=Math.min(1,y1-y0),d=Math.min(1,z1-z0);
            for (int face=0;face<6;face++) {
                if (!travels && (face==5 || face==3 && x1>1.4f || face==4 && x0<-1.4f || face==1 && y0<1)) continue;
                var n=FACES[face];
                float wide=face==3 || face==4?d:w,high=face<2?d:h;
                for (int i=0;i<4;i++) {
                    var c=CORNERS[face][i];
                    float x=c[0]==0?x0:x1,y=c[1]==0?y0:y1,z=c[2]==0?z0:z1;
                    vertex(x,y,z,picture.getU(PICTURE[i][0]*wide),picture.getV(PICTURE[i][1]*high),rgb,open*(face==1?.62f:face>1 && c[1]==0?.80f:1),sun,
                            travels?0:lamp(x,y,z,n[0],n[1],n[2]),kind,motion());
                }
            }
        }
        /** The same around its middle. */
        void cube(float x,float y,float z,float w,float h,float d,Sprite sprite,int rgb,int kind) { box(x-w*.5f,y-h*.5f,z-d*.5f,x+w*.5f,y+h*.5f,z+d*.5f,sprite,rgb,kind,1,1); }
        void cube(float x,float y,float z,float w,float h,float d,int rgb) { cube(x,y,z,w,h,d,Sprite.WHITE_CONCRETE,rgb,PLAIN); }
        /** Any four corners. */
        void quad(float[] a,float[] b,float[] c,float[] d,Sprite sprite,int rgb,int kind,float open) {
            var picture=sprites[sprite.ordinal()];
            float[][] all={a,b,c,d};
            for (int i=0;i<4;i++) vertex(all[i][0],all[i][1],all[i][2],picture.getU(PICTURE[i][0]*.8f),picture.getV(PICTURE[i][1]*.8f),rgb,open,1,0,kind,motion());
        }
        void glow(float x,float y,float z,float size,int rgb,float strength) { halos.add(new Halo(x,y,z,size,rgb,strength,motion())); }

        // ---- The palms ----
        /** Near palms: the foot, the crown, how long the leaves are, where the first one points. */
        static final float[][] PALMS={{-6.0f,-1.7f,-4.5f,3.75f,-2.6f,2.7f,.4f},{-7.9f,-6.1f,-4.7f,5.0f,-7.4f,3.0f,1.9f},{8.8f,-9.7f,6.4f,4.7f,-9.2f,2.9f,3.1f},{-9.0f,-2.6f,-8.4f,5.6f,-3.8f,2.9f,4.4f}};
        void palms() {
            for (int i=0;i<PALMS.length;i++) {
                var p=PALMS[i];
                palm(p[0],p[1],p[2],p[3],p[4],p[5],p[6],i*50,2);
            }
            // The second one of the islet, and the ones that lean over the beach further away.
            palm(10.9f,-11.4f,12.2f,6.1f,-11.9f,3.0f,1.2f,77,1);
            for (int i=0;i<9;i++) {
                float z=-11.5f-i*3.1f-1.2f*chance(i,1,1),x=(float)coast(z)-3.0f-2.8f*chance(i,2,1);
                palm(x,z,x+(1.0f+2.2f*chance(i,3,1)),3.8f+2.4f*chance(i,4,1),z-.8f+1.6f*chance(i,5,1),2.6f+.5f*chance(i,6,1),i*1.7f,i*31,z>-24?1:0);
            }
            // On the cape they stand above the forest.
            for (int i=0;i<12;i++) {
                float z=-35-10*chance(i,7,1),x=-8-26*chance(i,8,1);
                if (shore(x,z)>-4) continue;
                float y=canopy(x,z);
                palm(x,z,x+1.4f*(chance(i,9,1)-.35f),y+1.8f+1.6f*chance(i,10,1),z,2.5f,i*2.3f,i*43,0);
            }
        }
        void palm(float bx,float bz,float cx,float cy,float cz,float size,float start,int phase,int detail) {
            float by=sand(bx,bz)-.1f,tall=cy-by;
            // The stem: it leaves the ground at an angle and becomes upright.
            int parts=Math.round(tall/(detail==2?.085f:detail==1?.14f:.34f));
            float mx=bx+(cx-bx)*.62f,my=by+tall*.42f,mz=bz+(cz-bz)*.62f;
            move(PALM,0,0,0);
            for (int i=0;i<parts;i++) {
                float t=i/(float)parts,u=(i+1f)/parts,k=(t+u)*.5f;
                float x=curve(bx,mx,cx,k),z=curve(bz,mz,cz,k),y0=curve(by,my,cy,t),y1=curve(by,my,cy,u),w=.115f+.05f*(1-k)+.13f*(float)Math.exp(-k*tall*2.6f);
                boolean ring=i%3==0;
                w*=ring?1.10f:1;
                int rgb=blend(0xe2cfae,0xbfa988,chance(i,phase,3));
                box(x-w,y0-.004f,z-w*.72f,x+w,y1,z+w*.72f,Sprite.STRIPPED_OAK_LOG,shaded(rgb,ring?.76:1.0),PLAIN,1,k>.86f?.55f:1);
                if (detail>0) box(x-w*.72f,y0-.004f,z-w,x+w*.72f,y1,z+w,Sprite.STRIPPED_OAK_LOG,shaded(rgb,ring?.72:.95),PLAIN,1,k>.86f?.55f:1);
            }
            if (detail>0) for (int i=0;i<6;i++) {
                // Coconuts.
                double a=i*1.05+start;
                float r=.20f,s=.21f,x=cx+r*(float)Math.cos(a),y=cy-.14f-.05f*(i%2),z=cz+r*(float)Math.sin(a);
                int rgb=i%3==0?0x8fae4a:0x7a5432;
                cube(x,y,z,s,s*.8f,s*.8f,Sprite.WHITE_WOOL,rgb,PLAIN);
                cube(x,y,z,s*.8f,s,s*.8f,Sprite.WHITE_WOOL,rgb,PLAIN);
                cube(x,y,z,s*.8f,s*.8f,s,Sprite.WHITE_WOOL,rgb,PLAIN);
            }
            for (int i=0;i<15;i++) leaf(cx,cy,cz,start+i*2.39996f,mix(1.05f,-.42f,i/14f),size,i*37+phase,i,detail);
            still();
        }
        static float curve(float a,float m,float b,float t) { return (1-t)*(1-t)*a+2*t*(1-t)*m+t*t*b; }
        /** One leaf: a rib that hangs over, and blades on both sides. */
        void leaf(float cx,float cy,float cz,float around,float up,float size,int phase,int number,int detail) {
            float hx=(float)Math.cos(around),hz=(float)Math.sin(around),cu=(float)Math.cos(up),su=(float)Math.sin(up),drop=.62f;
            int ribs=detail==2?12:detail==1?7:5,blades=detail==2?34:detail==1?20:9;
            // Young leaves in the middle are fresh, the lowest ones are old.
            int young=0x8fd24a,old=number>12?0xb7a24a:0x3f9a3a;
            int green=blend(young,old,Math.min(1,number/11.));
            float[] before=null;
            for (int i=0;i<=ribs;i++) {
                float u=i/(float)ribs;
                var p=rib(cx,cy,cz,hx,hz,cu,su,drop,size,u);
                if (before!=null) {
                    float w=.036f*size*.4f*(1.2f-u),v=(i-1f)/ribs;
                    int from=motion(PALM,phase,Math.round(255*v),0),to=motion(PALM,phase,Math.round(255*u),0),rgb=blend(0xb8b04e,green,.35);
                    float ox=-hz*w,oz=hx*w;
                    strip(before[0]-ox,before[1]+.012f,before[2]-oz,before[0]+ox,before[1]+.012f,before[2]+oz,p[0]+ox,p[1]+.012f,p[2]+oz,p[0]-ox,p[1]+.012f,p[2]-oz,rgb,from,to);
                }
                before=p;
            }
            for (int i=0;i<blades;i++) {
                float u=.09f+.90f*(i+.5f)/blades;
                var p=rib(cx,cy,cz,hx,hz,cu,su,drop,size,u);
                var q=rib(cx,cy,cz,hx,hz,cu,su,drop,size,u+.02f);
                float tx=q[0]-p[0],ty=q[1]-p[1],tz=q[2]-p[2],l=(float)Math.sqrt(tx*tx+ty*ty+tz*tz);
                tx/=l;
                ty/=l;
                tz/=l;
                float len=.40f*size*(float)Math.pow(Math.sin(Math.PI*Math.min(1,u*.88+.10)),.75),wide=size*(detail==2?.0098f:detail==1?.0165f:.050f);
                for (int side=-1;side<=1;side+=2) {
                    float own=chance(phase+i*3,number,side+5),long_=len*(.90f+.20f*own),hang=.30f+.42f*u+.18f*own+(number>10?.35f:0);
                    float dx=-hz*side*.80f+tx*.62f,dy=ty*.62f+.16f,dz=hx*side*.80f+tz*.62f;
                    int rgb=shaded(blend(green,own<.5f?0x74c040:0x2f8a3c,.30),.86+.28*own);
                    float ax=p[0],ay=p[1],az=p[2],bx=ax+dx*long_*.5f,by=ay+dy*long_*.5f-hang*long_*.13f,bz=az+dz*long_*.5f,ex=ax+dx*long_*.94f,ey=ay+dy*long_*.86f-hang*long_*.62f,ez=az+dz*long_*.94f;
                    int m0=motion(PALM,phase,Math.round(255*u),0),m1=motion(PALM,phase,Math.round(255*u),110),m2=motion(PALM,phase,Math.round(255*u),255);
                    float wx=tx*wide,wy=ty*wide,wz=tz*wide;
                    if (detail>0) {
                        strip(ax-wx*.6f,ay-wy*.6f,az-wz*.6f,ax+wx*.6f,ay+wy*.6f,az+wz*.6f,bx+wx,by+wy,bz+wz,bx-wx,by-wy,bz-wz,shaded(rgb,.84),m0,m1);
                        strip(bx-wx,by-wy,bz-wz,bx+wx,by+wy,bz+wz,ex+wx*.16f,ey+wy*.16f,ez+wz*.16f,ex-wx*.16f,ey-wy*.16f,ez-wz*.16f,blend(rgb,0xd9d060,u>.9f?.40:.14),m1,m2);
                    } else strip(ax-wx,ay-wy,az-wz,ax+wx,ay+wy,az+wz,ex+wx*.2f,ey+wy*.2f,ez+wz*.2f,ex-wx*.2f,ey-wy*.2f,ez-wz*.2f,rgb,m0,m2);
                }
            }
        }
        static float[] rib(float cx,float cy,float cz,float hx,float hz,float cu,float su,float drop,float size,float u) {
            return new float[]{cx+hx*cu*size*u,cy+size*(su*u-drop*u*u),cz+hz*cu*size*u};
        }
        /** The first two corners move in one way, the others in another. */
        void strip(float ax,float ay,float az,float bx,float by,float bz,float cx,float cy,float cz,float dx,float dy,float dz,int rgb,int from,int to) {
            var picture=sprites[Sprite.WHITE_WOOL.ordinal()];
            vertex(ax,ay,az,picture.getU(.1f),picture.getV(.1f),rgb,.72f,.80f,0,LEAF,from);
            vertex(bx,by,bz,picture.getU(.3f),picture.getV(.1f),rgb,.72f,.80f,0,LEAF,from);
            vertex(cx,cy,cz,picture.getU(.3f),picture.getV(.9f),rgb,1,1,0,LEAF,to);
            vertex(dx,dy,dz,picture.getU(.1f),picture.getV(.9f),rgb,1,1,0,LEAF,to);
        }

        // ---- The forest ----
        /** How high the forest is, from far below 0 where none is. Round crowns of trees next to each other. */
        float canopy(float x,float z) {
            double s=shore(x,z),in=-s-mix(6.4f,2.2f,(float)smooth(-z/18.))+.8*Math.sin(x*.9+z*.4)+.5*Math.sin(z*1.7);
            if (in<=0 || z>3 || x>0) return -9;
            double best=0;
            int cx=(int)Math.floor(x/2.5),cz=(int)Math.floor(z/2.5);
            for (int j=-1;j<=1;j++) for (int i=-1;i<=1;i++) {
                double px=(cx+i+.2+.6*chance(cx+i,cz+j,1))*2.5,pz=(cz+j+.2+.6*chance(cx+i,cz+j,2))*2.5,r=1.25+.7*chance(cx+i,cz+j,3),d=1-(Math.pow(x-px,2)+Math.pow(z-pz,2))/(r*r);
                if (d>0) best=Math.max(best,Math.sqrt(d)*r*.95+.9*chance(cx+i,cz+j,4));
            }
            double hill=9.0*Math.exp(-Math.pow((x+19)/10.,2)-Math.pow((z+42)/9.,2))+4.5*Math.exp(-Math.pow((x+44)/12.,2)-Math.pow((z+30)/14.,2))+2.4*Math.exp(-Math.pow((x+9)/5.,2)-Math.pow((z+43)/5.,2));
            return (float)(sand(x,z)+Math.min(1,.35+in/2.6)*(.9+best)+hill*smooth(in/7));
        }
        void forest() {
            field(-26,0,-26,3,.25f);
            near=at/(4*VERTEX);
            field(-34,0,-34,-26,.5f);
            field(-62,-4,-60,-34,.5f);
            field(-62,-34,-34,-14,.5f);
        }
        void field(int x0,int x1,int z0,int z1,float c) {
            for (float z=z1-c;z>=z0;z-=c) for (float x=x0;x<x1;x+=c) {
                if (beside(x,z)) continue;
                float y=step(canopy(x+c/2,z+c/2),c);
                if (y<-5) continue;
                int cx=Math.round(x/c),cz=Math.round(z/c);
                int tree=(int)(97*chance((int)Math.floor(x/2.5),(int)Math.floor(z/2.5),6));
                int tint=blend(tree%3==0?0x5fae3c:tree%3==1?0x3c8f45:0x82b83e,0x2f7a3e,.35*chance(cx,cz,7));
                float round=canopy(x+c/2-.6f,z+c/2)+canopy(x+c/2+.6f,z+c/2)+canopy(x+c/2,z+c/2+.6f),open=Math.clamp(.86f+(y-Math.max(round/3,-1))*.30f,.42f,1);
                side(x,y,z,x+c,y,z+c,0,c,tint,open,1,WOODS);
                for (int face=2;face<5;face++) {
                    var n=FACES[face];
                    float other=step(canopy(x+c/2+n[0]*c,z+c/2+n[2]*c),c),low=Math.max(other,sand(x,z)-.2f);
                    for (float top=y;top>low+.01f;top-=c) {
                        float foot=Math.max(low,top-c),deep=Math.clamp(1-(y-top)*.20f,.34f,1f);
                        int own=shaded(tint,.90+.22*chance(cx,Math.round(top/c),cz));
                        side(x,foot,z,x+c,top,z+c,face,c,own,open*deep,deep>.8f?1:.6f,WOODS);
                    }
                }
                // Flowers here and there.
                if (z>-26 && chance(cx,cz,11)>.985f) cube(x+c/2,y+.05f,z+c/2,.16f,.10f,.16f,Sprite.WHITE_WOOL,chance(cx,cz,12)<.5f?0xff5a9a:0xffb03a,PLAIN);
            }
            still();
        }
        static float step(float y,float c) { return y<-5?-9:Math.round(y/c)*c; }
        void side(float x0,float y0,float z0,float x1,float y1,float z1,int face,float c,int rgb,float open,float sun,int kind) {
            var picture=sprites[(kind==HILL?Sprite.MOSS_BLOCK:kind==PLAIN?Sprite.SANDSTONE_TOP:Sprite.JUNGLE_LEAVES).ordinal()];
            float own=c<.5f?.5f:1,shift=c<.5f && chance(Math.round(x0*4),Math.round(y1*4),Math.round(z0*4))<.5f?.5f:0;
            var n=FACES[face];
            for (int i=0;i<4;i++) {
                var q=CORNERS[face][i];
                float x=q[0]==0?x0:x1,y=q[1]==0?y0:y1,z=q[2]==0?z0:z1;
                vertex(x,y,z,picture.getU(shift+PICTURE[i][0]*own),picture.getV(shift+PICTURE[i][1]*own),rgb,open*(face>1 && q[1]==0?.82f:1),sun,lamp(x,y,z,n[0],n[1],n[2]),kind,motion(kind==WOODS && z0>-26?BUSH:STILL,0,0,0));
            }
        }
        // ---- What is far away ----
        /** x, z, how wide, how deep, how high. */
        static final float[][] ISLANDS={{30,-104,12,6,7.5f},{63,-114,19,8,10},{8,-124,8,4,4},{-24,-128,10,4,5}};
        float[][] isles() { return ISLANDS; }
        void islands() {
            still();
            final float c=1;
            for (var o:isles()) for (float z=o[1]+o[3];z>=o[1]-o[3];z-=c) for (float x=o[0]-o[2];x<o[0]+o[2];x+=c) {
                float y=island(o,x,z);
                if (y<0) continue;
                int cx=(int)x,cz=(int)z;
                for (int face=0;face<5;face++) {
                    if (face==1) continue;
                    var n=FACES[face];
                    float low=face==0?y:Math.max(-1,island(o,x+n[0]*c,z+n[2]*c));
                    if (face>0 && low>=y) continue;
                    for (float top=y;face==0?top>=Math.min(y,.35f) && top>y-.7f:top>low+.01f;top-=c) {
                        boolean sandy=top<=1;
                        if (top>.35f && y<=1) top=.35f;
                        int rgb=sandy?0xf0dcae:shaded(chance(cx,(int)top,cz)<.4f?0x6dae52:0x559a4c,.85+.25*chance(cz,cx,(int)top));
                        side(x,face==0?top:Math.max(low,top-c),z,x+c,top,z+c,face,c,rgb,1,1,sandy?PLAIN:HILL);
                    }
                }
            }
        }
        static float island(float[] o,float x,float z) {
            double r=1-Math.pow((x-o[0])/o[2],2)-Math.pow((z-o[1])/o[3],2);
            if (r<=0) return -1;
            double bumps=.62+.30*Math.sin(x*.21+o[0])+.22*Math.sin(x*.47+z*.3)+.12*Math.sin(x*1.1+z*.7);
            return Math.max(1,Math.round(Math.pow(r,.8)*bumps*o[4]));
        }

        // ---- Rocks ----
        void rocks() {
            still();
            // Next to the player, below the first palm, on the islet, and many at the end of the cape.
            rock(-3.15f,1.30f,.52f,.40f,.44f,.0625f,1);
            rock(-2.45f,1.72f,.26f,.18f,.22f,.0625f,2);
            rock(-6.6f,-3.4f,.80f,.62f,.70f,.125f,3);
            rock(8.3f,-7.9f,.62f,.44f,.50f,.125f,4);
            rock(11.4f,-8.7f,.90f,.60f,.70f,.125f,5);
            rock(12.3f,-9.7f,.60f,.95f,.60f,.125f,6);
            for (int i=0;i<34;i++) {
                float z=-29.5f-.52f*i,out=.8f+2.4f*chance(i,1,21),x=(float)coast(z)+out-1.4f,r=.7f+1.3f*chance(i,2,21);
                rock(x,z,r*1.25f,r*.85f,r,.25f,10+i);
            }
        }
        void rock(float x,float z,float rx,float ry,float rz,float c,int seed) {
            float y=Math.max(-.35f,sand(x,z))-.12f;
            shadows.add(new float[]{x+rx*.35f,z-rz*.30f,rx*1.55f,rz*1.45f,.62f});
            int nx=(int)Math.ceil(rx/c)+1,nz=(int)Math.ceil(rz/c)+1;
            for (int j=nz;j>=-nz;j--) for (int i=-nx;i<=nx;i++) {
                float h=stone(i,j,c,rx,ry,rz,seed);
                if (h<0) continue;
                float x0=x+(i-.5f)*c,z0=z+(j-.5f)*c;
                for (int face=0;face<5;face++) {
                    if (face==1) continue;
                    var n=FACES[face];
                    float low=face==0?h:Math.max(0,stone(i+n[0],j+n[2],c,rx,ry,rz,seed));
                    if (face>0 && low>=h) continue;
                    float tone=.80f+.30f*chance(i+seed*7,Math.round(h/c),j);
                    int rgb=shaded(blend(0xffe6c4,0xd9ccb6,chance(seed,3,3)),tone);
                    // Moss grows where it is shady.
                    if (seed>=10 && h>ry*.8f && chance(i,j,seed)<.4f) rgb=blend(rgb,0x7f9a4e,.55);
                    var picture=sprites[Sprite.STONE.ordinal()];
                    for (int k=0;k<4;k++) {
                        var q=CORNERS[face][k];
                        float vx=x0+q[0]*c,vy=y+(face==0?h:q[1]==0?low:h),vz=z0+q[2]*c,deep=Math.min(1,.55f+.6f*(vy-y)/ry);
                        vertex(vx,vy,vz,picture.getU(((i&3)+q[0])*.25f),picture.getV(((j&3)+(face==0?q[2]:q[1]))*.25f),rgb,deep,1,lamp(vx,vy,vz,n[0],n[1],n[2]),PLAIN,0);
                    }
                }
            }
        }
        static float stone(int i,int j,float c,float rx,float ry,float rz,int seed) {
            double x=i*c/rx,z=j*c/rz,a=Math.atan2(z,x),r=1-(x*x+z*z)*(1+.16*Math.sin(a*3+seed)+.10*Math.sin(a*5+seed*2.3));
            return r<=0?-1:Math.max(c,Math.round((Math.pow(r,.55)*ry*1.5*(.90+.12*Math.sin(x*3.1+seed)*Math.sin(z*2.7+seed*1.3))+.12)/c)*c);
        }

        // ---- What somebody has brought ----
        void things() {
            still();
            int coral=0xff5b55,cream=0xfff4e0;
            // The umbrella: eight stripes, higher in the middle.
            float ux=-3.75f,uz=-3.55f,uy=sand(ux,uz);
            shadows.add(new float[]{ux+1.10f,uz-1.0f,1.25f,.80f,.72f});
            box(ux-.03f,uy-.1f,uz-.03f,ux+.03f,uy+2.10f,uz+.03f,Sprite.STRIPPED_OAK_LOG,0xf0dcb8,PLAIN,1,.7f);
            for (int ring=0;ring<7;ring++) {
                float out=1.26f-ring*.18f,in=out-.18f,high=uy+1.62f+.44f*(1-(float)Math.pow(ring==0?1:(out-.02f)/1.26f,1.7)),next=uy+1.62f+.44f*(1-(float)Math.pow(Math.max(0,in-.02f)/1.26f,1.7));
                for (int i=0;i<16;i++) {
                    double a=Math.TAU*i/16,b=Math.TAU*(i+1)/16;
                    move(CLOTH,i*13,Math.max(0,60-ring*20),0);
                    float[] p={ux+out*(float)Math.cos(a),high,uz+out*(float)Math.sin(a)},q={ux+out*(float)Math.cos(b),high,uz+out*(float)Math.sin(b)},
                            r={ux+in*(float)Math.cos(b),next,uz+in*(float)Math.sin(b)},s={ux+in*(float)Math.cos(a),next,uz+in*(float)Math.sin(a)};
                    int rgb=i/2%2==0?coral:cream;
                    quad(p,q,r,s,Sprite.WHITE_WOOL,rgb,SAIL,1);
                    if (ring==0) quad(new float[]{p[0],p[1]-.13f,p[2]},new float[]{q[0],q[1]-.13f,q[2]},q,p,Sprite.WHITE_WOOL,shaded(rgb,.94),SAIL,1);
                }
            }
            still();
            cube(ux,uy+2.13f,uz,.09f,.12f,.09f,0xffd35a);
            // A deck chair with a towel, and a box with a drink.
            float dx=-3.05f,dz=-3.05f,dy=sand(dx,dz);
            shadows.add(new float[]{dx+.12f,dz-.1f,.95f,.45f,.55f});
            for (int i=0;i<13;i++) {
                // The back is made of short pieces that lean against each other.
                float x=i<7?dx-.60f+i*.055f:dx-.62f+(i-4)*.135f,high=i<7?.28f+(7-i)*.075f:.28f;
                if (i<7) {
                    box(x,dy+high-.03f,dz-.26f,x+.06f,dy+high+.05f,dz+.26f,Sprite.OAK_PLANKS,0xffe9c4,PLAIN,1,1);
                    box(x+.012f,dy+high-.01f,dz-.19f,x+.072f,dy+high+.072f,dz+.19f,Sprite.WHITE_WOOL,i/2%2==0?0x35c3c1:cream,PLAIN,1,1);
                    continue;
                }
                box(x,dy+high,dz-.26f,x+.115f,dy+high+.05f,dz+.26f,Sprite.OAK_PLANKS,0xffe9c4,PLAIN,1,1);
                box(x,dy+high+.05f,dz-.19f,x+.13f,dy+high+.075f,dz+.19f,Sprite.WHITE_WOOL,i%2==0?0x35c3c1:cream,PLAIN,1,1);
            }
            for (int i=0;i<4;i++) box(dx+(i%2==0?-.30f:.44f),dy-.05f,dz+(i<2?-.24f:.19f),dx+(i%2==0?-.25f:.49f),dy+.30f,dz+(i<2?-.19f:.24f),Sprite.OAK_PLANKS,0xe0bd8c,PLAIN,.8f,.8f);
            float cx=-2.18f,cz=-3.05f,cy=sand(cx,cz);
            shadows.add(new float[]{cx+.1f,cz-.08f,.34f,.26f,.55f});
            box(cx-.17f,cy-.02f,cz-.13f,cx+.17f,cy+.24f,cz+.13f,Sprite.WHITE_CONCRETE,0x3aa0e8,PLAIN,1,1);
            box(cx-.18f,cy+.24f,cz-.14f,cx+.18f,cy+.30f,cz+.14f,Sprite.WHITE_CONCRETE,cream,PLAIN,1,1);
            // Half a coconut with a straw.
            cube(cx,cy+.36f,cz,.13f,.12f,.13f,Sprite.WHITE_WOOL,0x7a5432,PLAIN);
            cube(cx,cy+.425f,cz,.10f,.012f,.10f,cream);
            cube(cx+.03f,cy+.50f,cz,.014f,.17f,.014f,coral);
            // Two boards for the waves stand in the sand.
            board(-5.25f,-2.75f,1.95f,.045f,0x2fc4c8,0xffffff,0xff7a4a);
            board(-4.80f,-3.05f,1.72f,-.03f,0xffc940,0xff5f7a,0xffffff);
            // A castle with a flag and a red bucket.
            float sx=-1.50f,sz=1.05f,sy=sand(sx,sz);
            int wet=0xe4bd84;
            shadows.add(new float[]{sx+.12f,sz-.1f,.50f,.36f,.55f});
            box(sx-.25f,sy-.03f,sz-.19f,sx+.25f,sy+.11f,sz+.19f,Sprite.SANDSTONE_TOP,wet,PLAIN,1,1);
            for (int i=0;i<4;i++) tower(sx+(i%2==0?-.23f:.23f),sy,sz+(i<2?-.17f:.17f),.075f,.21f,wet);
            tower(sx,sy,sz-.02f,.105f,.34f,wet);
            box(sx-.035f,sy,sz+.19f,sx+.035f,sy+.075f,sz+.197f,Sprite.SPRUCE_PLANKS,0x9a6a40,PLAIN,1,1);
            cube(sx,sy+.47f,sz-.02f,.012f,.24f,.012f,Sprite.STRIPPED_OAK_LOG,cream,PLAIN);
            for (int i=0;i<5;i++) {
                move(CLOTH,40,20+i*26,0);
                box(sx+.006f+i*.028f,sy+.50f+i*.004f,sz-.024f,sx+.036f+i*.028f,sy+.585f-i*.010f,sz-.016f,Sprite.WHITE_WOOL,coral,PLAIN,1,1);
            }
            still();
            float bx=-1.98f,bz=.72f,by=sand(bx,bz);
            shadows.add(new float[]{bx+.06f,bz-.05f,.17f,.13f,.5f});
            cube(bx,by+.07f,bz,.13f,.15f,.13f,coral);
            cube(bx,by+.145f,bz,.155f,.025f,.155f,shaded(coral,1.15));
            cube(bx,by+.147f,bz,.115f,.028f,.115f,Sprite.SANDSTONE_TOP,wet,PLAIN);
            // Starfish and shells.
            star(-.92f,1.62f,.15f,0xff8a3c,.3f);
            star(1.02f,1.92f,.12f,0xff6a5a,1.1f);
            star(-2.05f,-.55f,.13f,0xffa552,2.0f);
            for (int i=0;i<16;i++) {
                float x=-3.4f+5.0f*chance(i,1,31),z=-1.9f+4.4f*chance(i,2,31),y=sand(x,z);
                if (shore(x,z)>-1.5) continue;
                int rgb=new int[]{0xfff1e2,0xffc9b0,0xf6a6a0,0xe9dcc8}[i%4];
                float s=.030f+.022f*chance(i,3,31);
                cube(x,y+s*.35f,z,s*1.6f,s*.8f,s*1.2f,rgb);
                cube(x,y+s*.75f,z,s,s*.6f,s*.8f,shaded(rgb,.92));
            }
            // Coconuts below the palm.
            for (float[] p:new float[][]{{-4.35f,-1.35f},{-4.75f,-.95f},{-5.3f,-4.3f}}) {
                float y=sand(p[0],p[1])+.09f;
                shadows.add(new float[]{p[0]+.05f,p[1]-.04f,.2f,.15f,.5f});
                cube(p[0],y,p[1],.22f,.17f,.17f,Sprite.WHITE_WOOL,0x7a5432,PLAIN);
                cube(p[0],y,p[1],.17f,.22f,.17f,Sprite.WHITE_WOOL,0x7a5432,PLAIN);
                cube(p[0],y,p[1],.17f,.17f,.22f,Sprite.WHITE_WOOL,0x7a5432,PLAIN);
            }
            // Torches of bamboo. Their flames are in title_breeze.vsh.
            for (var t:TORCHES) {
                float y=sand(t[0],t[1]);
                box(t[0]-.035f,y-.1f,t[1]-.035f,t[0]+.035f,y+1.25f,t[1]+.035f,Sprite.BAMBOO_PLANKS,0xffe2a0,PLAIN,1,1);
                for (int i=0;i<3;i++) cube(t[0],y+.35f+i*.33f,t[1],.085f,.03f,.085f,Sprite.BAMBOO_PLANKS,0xb98d4c,PLAIN);
                cube(t[0],y+1.30f,t[1],.15f,.17f,.15f,Sprite.SPRUCE_PLANKS,0xb98552,PLAIN);
                cube(t[0],y+1.40f,t[1],.18f,.04f,.18f,Sprite.SPRUCE_PLANKS,0x9a6a40,PLAIN);
                cube(t[0],y+1.43f,t[1],.11f,.05f,.11f,Sprite.GLOWSTONE,0xffa050,LAMP);
                glow(t[0],y+1.60f,t[1]+.1f,2.7f,0xff9a40,.80f);
            }
            // The ball of the wind: red, white and blue.
            move(BALL,0,0,0);
            shadows.add(new float[]{-2.62f,-.66f,.34f,.24f,.55f});
            final float r=.21f,p=.042f;
            for (int k=-5;k<=5;k++) for (int j=-5;j<=5;j++) for (int i=-5;i<=5;i++) {
                double d=Math.sqrt(i*i+j*j+k*k)*p;
                if (d>r || d<r-.062f) continue;
                int part=(int)Math.floor((Math.atan2(j,i)/Math.TAU+1)*6)%6;
                cube(i*p,j*p,k*p,p,p,p,Math.abs(k)>4?0xffffff:new int[]{0xff4f58,0xffffff,0x2f9fee,0xffffff,0xffcf3a,0xffffff}[part]);
            }
            still();
            swing();
        }
        void tower(float x,float y,float z,float r,float high,int rgb) {
            box(x-r,y,z-r*.7f,x+r,y+high,z+r*.7f,Sprite.SANDSTONE_TOP,rgb,PLAIN,1,1);
            box(x-r*.7f,y,z-r,x+r*.7f,y+high,z+r,Sprite.SANDSTONE_TOP,shaded(rgb,.97),PLAIN,1,1);
            for (int i=0;i<4;i++) cube(x+(i%2==0?-r*.62f:r*.62f),y+high+.018f,z+(i<2?-r*.62f:r*.62f),r*.52f,.04f,r*.52f,Sprite.SANDSTONE_TOP,shaded(rgb,1.05),PLAIN);
        }
        void board(float x,float z,float tall,float leans,int rgb,int stripe,int tip) {
            float y=sand(x,z)-.15f,c=.0625f;
            shadows.add(new float[]{x+.35f,z-.35f,.62f,.22f,.5f});
            for (int i=0;i<tall/c;i++) {
                float t=(i+.5f)*c/tall,w=.235f*(float)Math.pow(Math.sin(Math.PI*Math.min(1,.16+t*.84)),.62),high=y+i*c,at=x+leans*i*.13f,back=z-i*c*.10f;
                box(at-w,high,back-.03f,at+w,high+c+.002f,back+.03f,Sprite.WHITE_CONCRETE,t>.86f?tip:t>.30f && t<.36f || t>.40f && t<.43f?stripe:rgb,PLAIN,1,1);
                if (w>.06f) box(at-.03f,high,back-.03f,at+.03f,high+c+.002f,back+.038f,Sprite.WHITE_CONCRETE,stripe,PLAIN,1,1);
            }
        }
        void star(float x,float z,float r,int rgb,float turn) {
            float y=sand(x,z),c=.022f;
            int n=(int)Math.ceil(r/c);
            shadows.add(new float[]{x+.02f,z-.02f,r*1.2f,r*1.1f,.35f});
            for (int j=-n;j<=n;j++) for (int i=-n;i<=n;i++) {
                double a=Math.atan2(j,i)+turn,d=Math.hypot(i,j)*c,k=Math.abs(a/(Math.TAU/5)-Math.round(a/(Math.TAU/5)))*2,edge=r*(.30+.70*Math.pow(1-k,1.7));
                if (d>edge) continue;
                float high=.018f+.030f*(float)(1-d/r)*(k<.30?1.25f:.8f);
                box(x+(i-.5f)*c,y,z+(j-.5f)*c,x+(i+.5f)*c,y+high,z+(j+.5f)*c,Sprite.WHITE_WOOL,shaded(rgb,k<.14 && (i+j)%2==0?1.25:.98),PLAIN,1,1);
            }
        }
        /** Two ropes and a board below the second palm. */
        void swing() {
            float x=-5.55f,z=-7.05f,top=4.25f,low=.80f;
            shadows.add(new float[]{x+.4f,z-.35f,.55f,.18f,.45f});
            final int n=16;
            for (int side=-1;side<=1;side+=2) for (int i=0;i<n;i++) {
                float a=i/(float)n,y=top-(top-low)*a;
                move(HANG,0,Math.round(255*(a+.5f/n)),0);
                cube(x+side*.30f,y-(top-low)/n/2,z,.035f,(top-low)/n+.01f,.035f,Sprite.WHITE_WOOL,i%2==0?0xd9bd8a:0xc9aa74,PLAIN);
            }
            move(HANG,0,255,0);
            cube(x,low,z,.78f,.055f,.26f,Sprite.OAK_PLANKS,0xf2cf98,PLAIN);
            still();
        }

        // ---- What swims ----
        void boats() {
            // A small boat with two boards to sit on.
            move(FLOAT,0,0,0);
            for (int i=0;i<15;i++) {
                float t=(i+.5f)/15*2-1,x=t*1.35f,w=.52f*(float)Math.sqrt(1-Math.pow(Math.abs(t),2.6)*.93),up=.13f*t*t,l=2.7f/15;
                cube(x,.02f+up*.5f,0,l+.005f,.12f,w*1.5f,Sprite.OAK_PLANKS,0xd9a566,PLAIN);
                for (int side=-1;side<=1;side+=2) {
                    cube(x,.17f+up,side*w*.86f,l+.005f,.22f,.07f,Sprite.WHITE_CONCRETE,0x2fb3bd,PLAIN);
                    cube(x,.31f+up,side*w*.92f,l+.005f,.07f,.09f,Sprite.WHITE_CONCRETE,0xfff4e0,PLAIN);
                }
            }
            for (float x:new float[]{-.5f,.35f}) cube(x,.24f,0,.24f,.05f,.92f,Sprite.OAK_PLANKS,0xf0c88c,PLAIN);
            cube(-.05f,.36f,.30f,1.7f,.035f,.045f,Sprite.STRIPPED_OAK_LOG,0xffe0b0,PLAIN);
            cube(.88f,.36f,.30f,.34f,.03f,.14f,Sprite.STRIPPED_OAK_LOG,0xffe0b0,PLAIN);
            // Buoys.
            for (int i=1;i<3;i++) {
                move(FLOAT,i,0,0);
                cube(0,.10f,0,.52f,.26f,.52f,0xff5348);
                cube(0,.30f,0,.40f,.16f,.40f,0xfff4e6);
                cube(0,.48f,0,.28f,.22f,.28f,0xff5348);
                cube(0,.70f,0,.07f,.24f,.07f,0x4a4f60);
                cube(0,.86f,0,.13f,.12f,.13f,Sprite.GLOWSTONE,0xff7a50,LAMP);
                glow(0,.86f,.1f,1.8f,0xff6a40,.7f);
            }
            // The sailing boat: hull, mast and two sails that the wind fills.
            move(BOAT,0,0,0);
            for (int i=0;i<13;i++) {
                float t=(i+.5f)/13*2-1,x=t*1.9f,w=.52f*(float)Math.sqrt(1-Math.pow(Math.max(0,t),2.2)*.96)*(t<-.8f?.8f:1),l=3.8f/13;
                cube(x,.10f+.05f*t,0,l+.01f,.42f,w*2,Sprite.WHITE_CONCRETE,0xffffff,PLAIN);
                cube(x,.24f+.06f*t,0,l+.01f,.09f,w*2.06f,Sprite.WHITE_CONCRETE,0xff5f5a,PLAIN);
            }
            cube(-.25f,.46f,0,1.1f,.26f,.56f,0xf4e6d0);
            cube(.12f,2.35f,0,.07f,4.1f,.07f,Sprite.STRIPPED_OAK_LOG,0xe6c596,PLAIN);
            cube(-.75f,.80f,0,1.7f,.05f,.05f,Sprite.STRIPPED_OAK_LOG,0xe6c596,PLAIN);
            for (int i=0;i<22;i++) {
                float t=i/22f,y=.88f+t*3.4f,w=1.62f*(1-t),bow=.24f*(float)Math.sin(Math.PI*Math.min(1,t+.12f));
                int rgb=i>15 && i<19?0xff6f5e:0xfffaf0;
                for (int k=0;k<5;k++) cube(.05f-w*(k+.5f)/5,y+.08f,bow*(float)Math.sin(Math.PI*(k+.5)/5),w/5+.004f,.165f,.03f,Sprite.WHITE_WOOL,rgb,SAIL);
                float f=1.38f*(1-t*1.12f);
                if (f>0) for (int k=0;k<4;k++) cube(.24f+f*(k+.5f)/4,y-.18f+.08f+.05f*t,bow*.9f*(float)Math.sin(Math.PI*(k+.5)/4),f/4+.004f,.165f,.03f,Sprite.WHITE_WOOL,i<3?0x46c5cc:0xfffaf0,SAIL);
            }
            cube(-.05f,4.52f,0,.32f,.15f,.02f,0xff5f5a);
            // The balloon of the show, in broad stripes.
            move(BALLOON,0,0,0);
            final float c=.14f;
            for (int k=0;k<24;k++) {
                double t=k/23.,r=1.22*Math.pow(Math.sin(Math.PI*Math.min(1,.17+t*.80)),.72)*(t<.35?.62+.38*t/.35:1);
                int n=(int)Math.ceil(r/c);
                for (int j=-n;j<=n;j++) for (int i=-n;i<=n;i++) {
                    double d=Math.hypot(i,j)*c;
                    if (d>r || d<r-c*1.5 && k>1 && k<21) continue;
                    int part=(int)Math.floor((Math.atan2(j,i)/Math.TAU+1)*12)%12;
                    int rgb=k>10 && k<13?0xfff4e0:new int[]{0xff5d5a,0xffb13d,0xfff0d8,0x36b9c4}[part%4];
                    cube(i*c,.55f+k*c*.86f,j*c,c,c*.88f,c,Sprite.WHITE_WOOL,rgb,SAIL);
                }
            }
            cube(0,-.06f,0,.42f,.30f,.42f,Sprite.HAY_BLOCK_SIDE,0xc9975a,PLAIN);
            for (int i=0;i<4;i++) cube(i%2==0?-.18f:.18f,.32f,i<2?-.18f:.18f,.02f,.50f,.02f,0x6a4a30);
            still();
        }

        // ---- What lives here ----
        void animals() {
            // Gulls. The wings have two parts, the shader lets them beat.
            for (int i=0;i<5;i++) {
                int white=0xffffff,grey=0xb9c4d4;
                move(GULL,i,0,0);
                cube(0,0,0,.46f,.13f,.15f,white);
                cube(.05f,-.01f,0,.32f,.17f,.13f,white);
                cube(.27f,.06f,0,.15f,.13f,.12f,white);
                cube(.38f,.045f,0,.10f,.04f,.04f,0xffa63a);
                cube(-.30f,.02f,0,.18f,.03f,.16f,white);
                for (int side=-1;side<=1;side+=2) {
                    cube(.29f,.085f,side*.062f,.025f,.025f,.01f,0x20232c);
                    move(GULL,i,1,0);
                    cube(.03f,.04f,side*.15f,.20f,.03f,.22f,grey);
                    move(GULL,i,2,0);
                    for (int k=0;k<4;k++) cube(.02f-k*.030f,.04f,side*(.30f+k*.10f),.18f-k*.030f,.025f,.105f,k==3?0x343a48:grey);
                    move(GULL,i,0,0);
                }
            }
            // Two parrots, one red and one blue.
            for (int i=0;i<3;i++) {
                int body=i==0?0xf0303c:i==1?0x1f7fe0:0x2fb552,wing=i==0?0xffc72e:i==1?0xffb52a:0xf04a3a,tip=i==0?0x2468d8:i==1?0x1a5fc0:0x2468d8;
                move(PARROT,i,0,0);
                cube(0,0,0,.36f,.17f,.17f,body);
                cube(.02f,-.015f,0,.26f,.21f,.14f,i==1?0xffb52a:body);
                cube(.22f,.08f,0,.17f,.17f,.15f,body);
                cube(.27f,.08f,0,.09f,.10f,.156f,0xfff4e6);
                cube(.34f,.075f,0,.09f,.07f,.06f,0x2b2b30);
                cube(.365f,.03f,0,.04f,.06f,.05f,0x2b2b30);
                for (int k=0;k<4;k++) cube(-.24f-k*.13f,.0f-k*.012f,0,.14f,.04f,.12f-k*.022f,k<2?body:tip);
                for (int side=-1;side<=1;side+=2) {
                    cube(.25f,.10f,side*.079f,.03f,.03f,.01f,0x15161c);
                    move(PARROT,i,1,0);
                    cube(.03f,.05f,side*.16f,.22f,.03f,.22f,body);
                    move(PARROT,i,2,0);
                    for (int k=0;k<3;k++) cube(-k*.035f,.05f,side*(.29f+k*.10f),.21f-k*.035f,.025f,.105f,k==0?wing:tip);
                    move(PARROT,i,0,0);
                }
            }
            // Dolphins, round and smooth, out of slices.
            for (int i=0;i<3;i++) {
                move(DOLPHIN,i,0,0);
                float small=i==2?.72f:1;
                for (int k=0;k<17;k++) {
                    float t=(k+.5f)/17,x=(.95f-t*1.9f)*small,r=.235f*(float)Math.pow(Math.sin(Math.PI*Math.min(1,.10+t*.86)),.80)*small,l=1.9f*small/17+.006f;
                    cube(x,0,0,l,r*2,r*1.35f,0x6f93b8);
                    cube(x,0,0,l,r*1.4f,r*1.85f,0x6f93b8);
                    if (t<.72f) cube(x,-r*.42f,0,l,r*1.25f,r*1.40f,0xe9f2f8);
                }
                cube(1.05f*small,-.05f*small,0,.28f*small,.085f*small,.11f*small,0x6f93b8);
                cube(1.05f*small,-.085f*small,0,.26f*small,.04f*small,.10f*small,0xe9f2f8);
                for (int k=0;k<5;k++) cube((.02f-k*.055f)*small,(.22f+k*.055f)*small,0,(.26f-k*.045f)*small,.06f*small,.05f*small,0x5a7da3);
                for (int side=-1;side<=1;side+=2) {
                    cube(.62f*small,.055f*small,side*.150f*small,.04f*small,.04f*small,.012f,0x10141c);
                    for (int k=0;k<4;k++) cube((.38f-k*.06f)*small,(-.14f-k*.03f)*small,side*(.17f+k*.06f)*small,(.19f-k*.025f)*small,.04f*small,.065f*small,0x5a7da3);
                    for (int k=0;k<4;k++) cube((-.96f-k*.05f)*small,.0f,side*(.05f+k*.075f)*small,(.19f-k*.03f)*small,.045f*small,.08f*small,0x5a7da3);
                }
            }
            // Crabs.
            for (int i=0;i<3;i++) {
                int red=i==1?0xff8a3c:0xf2543f;
                move(CRAB,i,0,0);
                cube(0,.075f,0,.17f,.055f,.115f,red);
                cube(0,.085f,0,.14f,.065f,.095f,shaded(red,1.08));
                cube(0,.060f,.02f,.13f,.030f,.10f,0xffc79a);
                for (int side=-1;side<=1;side+=2) {
                    cube(side*.035f,.135f,.045f,.014f,.05f,.014f,red);
                    cube(side*.035f,.165f,.047f,.026f,.026f,.024f,0x15161c);
                    for (int k=0;k<3;k++) {
                        move(CRAB,i,1+k*2+(side>0?1:0),0);
                        cube(side*(.115f+.004f*k),.055f,(k-1)*.040f,.070f,.018f,.018f,red);
                        cube(side*(.152f+.004f*k),.026f,(k-1)*.052f,.018f,.055f,.018f,shaded(red,.86));
                    }
                    move(CRAB,i,side>0?9:10,0);
                    cube(side*.115f,.085f,.075f,.055f,.024f,.024f,red);
                    cube(side*.145f,.105f,.095f,.050f,.060f,.036f,shaded(red,1.06));
                    cube(side*.133f,.145f,.095f,.016f,.035f,.030f,shaded(red,1.12));
                    cube(side*.163f,.142f,.095f,.014f,.030f,.030f,shaded(red,1.12));
                    move(CRAB,i,0,0);
                }
            }
            // The turtle.
            move(TURTLE,0,0,0);
            for (int j=-6;j<=6;j++) for (int i=-7;i<=7;i++) {
                float d=1-(i*i/49f+j*j/33f),c=.052f;
                if (d<=0) continue;
                float h=.05f+.20f*(float)Math.sqrt(d);
                boolean line=(i+20)%4==0 || (j+20)%4==0 || d<.16f;
                box((i-.5f)*c,-.06f,(j-.5f)*c,(i+.5f)*c,h,(j+.5f)*c,Sprite.WHITE_CONCRETE,line?0x4c5a2c:chance(i,j,5)<.5f?0x8a8f3e:0x7a7434,PLAIN,1,1);
            }
            cube(.47f,.06f,0,.22f,.13f,.15f,0x9fae5c);
            cube(.55f,.07f,0,.09f,.10f,.12f,0xb6c274);
            for (int side=-1;side<=1;side+=2) {
                cube(.55f,.095f,side*.066f,.03f,.03f,.01f,0x15161c);
                move(TURTLE,0,1,0);
                for (int k=0;k<4;k++) cube(.24f-k*.055f,.03f,side*(.28f+k*.085f),.17f-k*.022f,.035f,.09f,k%2==0?0x9fae5c:0x86964a);
                move(TURTLE,0,2,0);
                cube(-.36f,.02f,side*.24f,.15f,.03f,.13f,0x9fae5c);
                move(TURTLE,0,0,0);
            }
            still();
        }

        // ---- Sand, sea and sky ----
        /** One net from the feet of the camera to the horizon. The shader gives it its height, see surface() in beach.glsl. */
        void coast() {
            final int rows=250,across=210;
            float[] deep=new float[rows+1];
            for (int j=0;j<=rows;j++) deep[j]=(float)(1.5*Math.pow(620/1.5,Math.pow(j/(double)rows,1.12)));
            float[][] free=new float[rows+1][across+1],lamp=new float[rows+1][across+1];
            for (int j=0;j<=rows;j++) for (int i=0;i<=across;i++) {
                float x=wide(i,across,deep[j]),z=AWAY-deep[j];
                free[j][i]=deep[j]<40?free(x,z):1;
                lamp[j][i]=deep[j]<40?lamp(x,sand(x,z),z,0,1,0):0;
            }
            for (int j=0;j<rows;j++) for (int i=0;i<across;i++) for (int k=0;k<4;k++) {
                int r=j+(k==1 || k==2?0:1),c=i+(k>1?1:0);
                vertex(wide(c,across,deep[r]),0,AWAY-deep[r],0,0,PURE,1,free[r][c],lamp[r][c],SHORE,0);
            }
        }
        static float wide(int i,int across,float deep) { return (i/(float)across*2-1)*(1.04f*deep+1.6f); }
        void sky() {
            for (int k=0;k<4;k++) vertex((PICTURE[k][0]*2-1)*900,PICTURE[k][1]==0?600:-60,-640,PICTURE[k][0],PICTURE[k][1],PURE,1,1,0,SKY,0);
        }
        void halo(Halo h) {
            float r=h.size*.5f,own=chance((int)(h.x*97),(int)(h.y*89),(int)(h.z*83));
            int rgb=shaded(h.rgb,h.strength);
            for (int k=0;k<4;k++) vertex(h.x,h.y,h.z,(PICTURE[k][0]*2-1)*r,(1-2*PICTURE[k][1])*r,rgb,own,0,0,HALO,h.motion);
        }
    }
}