package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.Future;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

/** Draws one Domain Expansion: its sky and its water in the place of the world, both players, every cut and the blood. */
final class SukunaStage {
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("nova_visuals",name); }
    private static RenderPipeline.Builder pipeline(String name,String vertex,String... pictures) {
        var layout=BindGroupLayout.builder().withUniform("Sukuna",UniformType.UNIFORM_BUFFER);
        for (var picture:pictures) layout.withUniform(picture,UniformType.COMBINED_IMAGE_SAMPLER);
        return RenderPipeline.builder().withLocation(id("pipeline/"+name)).withVertexShader(id("core/"+vertex)).withFragmentShader(id("core/"+name))
                .withBindGroupLayout(layout.build()).withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withCull(false);
    }
    private static final DepthStencilState SOLID=new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true),SEEN=new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false);
    private static final ColorTargetState OVER=new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA);
    static final RenderPipeline WORLD=pipeline("sukuna_world","sukuna_world","WorldDepth","Sky").withColorTargetState(OVER).build(),
            SKY=pipeline("sukuna_sky","weather_screen").withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.RGBA16_FLOAT,ColorTargetState.WRITE_ALL)).build(),
            PLAYERS=pipeline("sukuna_body","sukuna_body","Skin")
                .withVertexBinding(0,VertexFormat.builder(0).addAttribute("Position",GpuFormat.RGB32_FLOAT).addAttribute("Uv",GpuFormat.RG32_FLOAT).addAttribute("Turned",GpuFormat.RGBA32_FLOAT).build())
                .withDepthStencilState(SOLID).withColorTargetState(OVER).build(),
            CUT=pipeline("sukuna_cut","sukuna_cut").withDepthStencilState(SEEN).withColorTargetState(OVER).build(),
            BLOOD=pipeline("sukuna_blood","sukuna_blood").withDepthStencilState(SEEN).withColorTargetState(OVER).build();
    private static final ColorTargetState WIDE=new ColorTargetState(Optional.empty(),GpuFormat.RGBA16_FLOAT,ColorTargetState.WRITE_ALL);
    /** The fire at the end: its turbulence, painted once, then the burning gas in half the size, and that into the picture. */
    static final RenderPipeline NOISE=pipeline("sukuna_noise","weather_screen").withColorTargetState(WIDE).build(),
            FUEL=pipeline("sukuna_fuel","weather_screen").withColorTargetState(WIDE).build(),
            FIRE=pipeline("sukuna_fire","sukuna_world","WorldDepth","Turbulence","Fuel").withColorTargetState(WIDE).build(),
            FLAME=pipeline("sukuna_flame","weather_screen","Flames").withColorTargetState(OVER).build();
    static final List<RenderPipeline> ALL=List.of(PLAYERS,SKY,WORLD,CUT,BLOOD,NOISE,FUEL,FIRE,FLAME);
    /** As in the shaders. */
    private static final int SKY_W=1536,SKY_H=512,NOISE_SIDE=528,FUEL_SIDE=96,DROPS=150+26+620;

    // ---- The model ----
    private static final int FLOATS=9,KILLER=0,ARMOR=2,BENDS=8;
    /** Everything that a worker makes before the first picture. */
    private static final class Model {
        final SukunaCut cut;
        private float[] data=new float[FLOATS*4*400];
        private int at,quads;
        /** The skin and four pieces of armor of the killer, and the same of the victim. */
        final int[] first=new int[11];
        final Identifier[] worn=new Identifier[10];
        private final float[] corner=new float[BodyBox.NUMBERS];

        Model(boolean slimKiller,boolean slimVictim,boolean[] armor,long seed) {
            for (int layer=0;layer<2;layer++) for (int part=0;part<6;part++) limb(part,layer==1,slimKiller,-1);
            for (int slot=0;slot<4;slot++) {
                first[slot+1]=quads;
                for (int part=0;part<6;part++) if (BodyBox.covers(slot,part)) limb(part,false,false,slot);
            }
            cut=new SukunaCut(slimVictim,armor,SukunaScene.OWN,seed);
            for (int i=0;i<6;i++) first[5+i]=quads+cut.first[i];
            data=Arrays.copyOf(data,at+cut.data.length);
            System.arraycopy(cut.data,0,data,at,cut.data.length);
            quads+=cut.quads;
        }
        private void limb(int part,boolean outer,boolean slim,int slot) {
            var box=BodyBox.limb(part,outer,slim,slot);
            int kind=KILLER+(slot>=0?ARMOR:0);
            if (part!=2 && part!=3) {
                var j=ExecutionScene.JOINTS[part];
                for (int face=0;face<BodyBox.FACES;face++) for (int c=0;c<4;c++) {
                    box.corner(face,c,0,1,corner);
                    corner[0]-=j[0];
                    corner[1]-=j[1];
                    put(part<2?part:part+SukunaScene.LEG_R-4,kind);
                }
                quads+=BodyBox.FACES;
                return;
            }
            // An arm bends in its elbow and is one piece. A sleeve of armor ends before the hand.
            float grow=slot>=0?1:outer?.25f:0;
            quads+=box.tube(2+grow,slot>=0?-10.7f:-12-grow,slot>=0?.85f:1,box.x(),corner,()->put(SukunaScene.UPPER_R+part-2,kind+BENDS));
        }
        private void put(int bone,int kind) {
            if (at+FLOATS>data.length) data=Arrays.copyOf(data,data.length*2);
            System.arraycopy(corner,0,data,at,BodyBox.NUMBERS);
            at+=BodyBox.NUMBERS;
            data[at++]=bone+64*kind;
        }
    }

    // ---- One scene on the graphics card ----
    private static final int VECTORS=4+10+4+9+3+SukunaCut.PIECES+3*SukunaScene.PARTS+3*SukunaStorm.MOST,BYTES=16*VECTORS,STEP=(BYTES+255)/256*256;
    /** The same numbers for four uses: the picture, its shadows on an arena, the picture in the water, and the shell after everything else. */
    private static final int MAIN=0,SHADE=1,WATER=2,LATE=3;
    /** What changes from picture to picture. */
    static final class View {
        final Matrix4f clip=new Matrix4f();
        final Vector3f eye=new Vector3f(),right=new Vector3f(),up=new Vector3f(),light=new Vector3f(1,1,1);
        float wide=1.78f;
        /** How much is there of the killer, of the victim and of everything, for a scene that ends too early. */
        float killer=1,victim=1,here=1;
        boolean marks=true,blood=true,inside;
        /** The blocks of the world stay. */
        boolean keeps;
        int mode;
        /** On the arena of the Studio, see ExecutionStage.View. */
        Matrix4f shade;
        Vector3f sun;
        int place=1;
    }
    private final Identifier[] names=new Identifier[10];
    private final GpuTextureView[] pictures=new GpuTextureView[10];
    private final Future<Model> making;
    private final long seed;
    private final float number;
    private Model model;
    private SukunaCut.Fall fall;
    private SukunaStorm storm;
    private GpuBuffer mesh;
    private MappableRingBuffer buffer;
    private GpuTexture sky,noise,fuel,own,fire;
    private GpuTextureView skyView,noiseView,fuelView,ownView,fireView;
    private final Vector4f[] pieces=new Vector4f[SukunaCut.PIECES];
    private final Matrix4f[] parts=new Matrix4f[SukunaScene.PARTS];
    /** Waves in the water: the middle, when it began and how strong it is. */
    private final float[][] rings=new float[4][];
    private int ring,blow,cuts;
    private boolean blasted;
    private boolean ready,painted,covered,keeps,burst,opened,burns;
    private float dim,grown;
    private double now;

    SukunaStage(ExecutionStage.Dress killer,ExecutionStage.Dress victim,long seed) {
        this.seed=seed;
        number=(seed&1023)/1024f;
        var resources=Minecraft.getInstance().getResourceManager();
        boolean a=killer.slim(),b=victim.slim();
        making=Workers.POOL.submit(()->{
            var armor=new boolean[4];
            var pictures=new Identifier[10];
            for (int i=0;i<8;i++) {
                int slot=i&3;
                String material=(i<4?killer:victim).armor()[slot];
                if (material==null) continue;
                var picture=ExecutionStage.picture(material,slot);
                if (resources.getResource(picture).isEmpty()) continue;
                pictures[i+(i<4?1:2)]=picture;
                if (i>3) armor[slot]=true;
            }
            var made=new Model(a,b,armor,seed);
            System.arraycopy(pictures,0,made.worn,0,10);
            return made;
        });
        names[0]=killer.skin().body().texturePath();
        names[5]=victim.skin().body().texturePath();
    }
    /** Whether the worker is through. The scene may not go further than its first words before that. */
    boolean made() { return model!=null || making.isDone(); }
    SukunaStorm storm() { return storm; }
    /** How hard a piece has just fallen, or 0. */
    float landed;

    /** Main thread, outside of a render pass. */
    void prepare(SukunaScene scene,double t,View v) {
        ready=false;
        landed=0;
        if (model==null) {
            if (!making.isDone()) return;
            model=PixelPatch.result(making);
            for (int i=0;i<10;i++) if (model.worn[i]!=null) names[i]=model.worn[i];
            var device=RenderSystem.getDevice();
            var bytes=MemoryUtil.memAlloc(4*model.data.length);
            try {
                bytes.asFloatBuffer().put(model.data);
                mesh=device.createBuffer(()->"Nova domain",GpuBuffer.USAGE_VERTEX|GpuBuffer.USAGE_COPY_DST,bytes.remaining());
                device.createCommandEncoder().writeToBuffer(mesh.slice(),bytes);
            } finally { MemoryUtil.memFree(bytes); }
            model.data=null;
            var stands=new Matrix4f();
            scene.victim(scene.calm,0,stands);
            storm=new SukunaStorm(scene,model.cut,stands,seed);
        }
        now=t;
        var textures=Minecraft.getInstance().getTextureManager();
        for (int i=0;i<names.length;i++) pictures[i]=names[i]==null?null:textures.getTexture(names[i]).getTextureView();
        EffectQuads.prepare(6*Math.max(DROPS,model.quads));

        keeps=v.keeps;
        burst=t>=scene.burst;
        opened=t>=SukunaScene.OPEN;
        float shaken=storm.shaken(t),floor=0;
        Arrays.fill(parts,0,SukunaScene.OWN,null);
        scene.killer(t,v.inside,parts);
        var whole=parts[SukunaScene.WHOLE]==null?parts[SukunaScene.WHOLE]=new Matrix4f():parts[SukunaScene.WHOLE];
        scene.victim(Math.min(t,scene.burst),shaken,whole);
        if (keeps) floor=whole.m31();
        if (burst) {
            if (fall==null) fall=model.cut.new Fall(whole,scene.apart-scene.burst,floor,seed);
            fall.at(t-scene.burst,parts,SukunaScene.OWN);
            for (var hit:fall.hits) {
                landed=Math.max(landed,hit[2]);
                wave(hit[0],hit[1],t,Math.min(1,.16f+hit[2]*.13f));
            }
            fall.hits.clear();
        } else for (int i=SukunaScene.OWN;i<SukunaScene.WHOLE;i++) (parts[i]==null?parts[i]=new Matrix4f():parts[i]).set(whole);
        // The bell and every heavy cut go through the water.
        var blows=storm.blows();
        if (opened && blow==0) {
            blow=1;
            wave(0,0,SukunaScene.OPEN+.25,1.5f);
        }
        if (!blasted && t>=scene.blast) {
            blasted=true;
            wave(0,0,scene.blast,1.5f);
        }
        while (blow>0 && blow<=blows.length && t>=blows[blow-1]) wave(whole.m30(),whole.m32(),blows[blow++-1],.55f);

        if (sky==null) {
            var device=RenderSystem.getDevice();
            sky=device.createTexture("Nova domain sky",GpuTexture.USAGE_TEXTURE_BINDING|GpuTexture.USAGE_RENDER_ATTACHMENT,GpuFormat.RGBA16_FLOAT,SKY_W,SKY_H,1,1);
            skyView=device.createTextureView(sky);
            noise=device.createTexture("Nova domain turbulence",GpuTexture.USAGE_TEXTURE_BINDING|GpuTexture.USAGE_RENDER_ATTACHMENT,GpuFormat.RGBA16_FLOAT,NOISE_SIDE,NOISE_SIDE,1,1);
            noiseView=device.createTextureView(noise);
            fuel=device.createTexture("Nova domain fuel",GpuTexture.USAGE_TEXTURE_BINDING|GpuTexture.USAGE_RENDER_ATTACHMENT,GpuFormat.RGBA16_FLOAT,FUEL_SIDE,FUEL_SIDE,1,1);
            fuelView=device.createTextureView(fuel);
            for (int i=0;i<pieces.length;i++) pieces[i]=new Vector4f();
        }
        if (buffer==null) buffer=new MappableRingBuffer(()->"Nova domain",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_MAP_WRITE,4*STEP);
        else buffer.rotate();
        var heart=new Vector3f();
        scene.heart(heart);
        float radius=SukunaScene.radius(t);
        covered=!keeps && radius>0 && v.eye.distance(heart)<radius;
        dim=SukunaScene.dim(t)*v.here*(1-SukunaScene.smooth(scene.end-.05,scene.end+.15,t));
        grown=radius;
        float deep=SukunaScene.deep(t)*(keeps?.85f:1),flash=keeps?0:storm.flash(t),open=(float)Math.clamp((t-scene.end)/SukunaScene.CUT_OPEN,0.,1.);
        float killer=v.killer*(t<scene.end?1:0),victim=v.victim*(t<scene.end?1:0);
        if (keeps) victim*=1-SukunaScene.smooth(scene.end-.5,scene.end,t);
        // The fire begins when the pieces lie there, and leaves nothing of them.
        float flame=(float)(t-scene.fire),out1=SukunaScene.smooth(scene.ash,scene.ash+SukunaScene.GOES_OUT,t),shine=SukunaScene.smooth(.05,.45,flame)*(1-out1);
        burns=flame>0 && out1<1;
        float around=1.6f;
        for (int i=0;i<pieces.length;i++) {
            var o=pieces[i];
            if (!burns || !fall.lies(i,o)) o.w=0;
            else around=Math.max(around,(float)Math.hypot(o.x-whole.m30(),o.z-whole.m32())+o.w+.45f);
        }
        around=Math.min(around,3.4f);
        float core=scene.core(v.mode,t),wild=scene.wild(t)*(.35f+.65f*shaken);
        // Drawn one after the other: first the long cuts, then the slanting ones.
        float lines=t<scene.lines?0:(float)Math.min(9,9.3*(t-scene.lines)/(scene.calm-scene.lines)),gape=burst?1:SukunaScene.smooth(scene.calm,scene.burst,t)*.55f;
        float glows=lines<=0?0:(.55f+.45f*(float)Math.sin(t*26))*(1-SukunaScene.smooth(scene.calm-.1,scene.calm+.25,t))+.9f*SukunaScene.smooth(scene.burst-.10,scene.burst,t)*(1-SukunaScene.smooth(scene.burst,scene.burst+.3,t));
        try (var mapped=buffer.currentBuffer().map(false,true)) {
            var out=mapped.data();
            for (int copy=0;copy<4;copy++) {
                if (copy==SHADE && v.shade==null) continue;
                out.position(copy*STEP);
                (copy==SHADE?v.shade:v.clip).get(out.position(),out);
                out.position(out.position()+64);
                put(out,v.eye.x,v.eye.y,v.eye.z,RenderSystem.getDevice().getDeviceInfo().isZZeroToOne()?1:2);
                put(out,v.right.x,v.right.y,v.right.z,t);
                put(out,v.up.x,v.up.y,v.up.z,v.wide);
                put(out,v.light.x,v.light.y,v.light.z,t-scene.burst);
                put(out,heart.x,heart.y,heart.z,copy==MAIN && !keeps?0:radius);
                put(out,copy==LATE?0:dim,deep,flash,v.here);
                put(out,keeps?1:0,open,number,copy==WATER?1:0);
                put(out,Math.sin(core),Math.cos(core),wild,floor);
                put(out,v.marks?SukunaScene.smooth(.18,1.05,t):0,killer*v.here,victim*v.here,v.blood?1:0);
                if (v.sun==null) put(out,0,0,0,0);
                else put(out,v.place,v.sun.x,v.sun.y,v.sun.z);
                for (var wave:rings) {
                    if (wave==null) put(out,0,0,0,0);
                    else put(out,wave[0],wave[1],t-wave[2],wave[3]);
                }
                for (int i=0;i<9;i++) put(out,model.cut.planes[4*i],model.cut.planes[4*i+1],model.cut.planes[4*i+2],model.cut.planes[4*i+3]);
                put(out,lines,gape,glows,v.inside?1:0);
                put(out,flame,out1,shine,around);
                put(out,whole.m30(),floor,whole.m32(),keeps?1.75:2.6);
                for (var o:pieces) put(out,o.x,o.y,o.z,o.w);
                for (var part:parts) {
                    if (part==null) for (int i=0;i<3;i++) put(out,0,0,0,0);
                    else {
                        put(out,part.m00(),part.m10(),part.m20(),part.m30());
                        put(out,part.m01(),part.m11(),part.m21(),part.m31());
                        put(out,part.m02(),part.m12(),part.m22(),part.m32());
                    }
                }
                cuts=storm.write(t,out);
            }
        }
        if (!painted) {
            // Its sky is painted once, long before anybody sees it.
            painted=true;
            try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova domain sky",skyView,Optional.of(NONE))) {
                begin(pass,SKY,MAIN);
                pass.draw(3,1,0,0);
            }
            try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova domain turbulence",noiseView,Optional.empty())) {
                begin(pass,NOISE,MAIN);
                pass.draw(3,1,0,0);
            }
        }
        ready=true;
    }
    private void wave(float x,float z,double born,float strong) {
        rings[ring]=new float[]{x,z,(float)born,strong};
        ring=(ring+1)%rings.length;
    }
    private static void put(ByteBuffer out,double a,double b,double c,double d) { out.putFloat((float)a).putFloat((float)b).putFloat((float)c).putFloat((float)d); }
    private static final Vector4f NONE=new Vector4f();
    private static GpuSampler nearest() { return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST); }
    private void begin(RenderPass pass,RenderPipeline pipeline,int copy) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
        pass.setUniform("Sukuna",buffer.currentBuffer().slice(copy*STEP,BYTES));
    }

    /** Whether nothing of the world is left in the picture. */
    boolean covers() { return ready && covered; }
    /** Into the world as it is: the dark around the hands, both players, and all of it when the blocks stay. */
    void draw(GpuTextureView color,GpuTextureView depth) {
        if (!ready || covered) return;
        if (dim>0 || keeps && grown>0) world(color,depth,MAIN);
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova domain",color,Optional.empty(),depth,OptionalDouble.empty())) { figures(pass,MAIN); }
        if (burns) burn(color,depth);
    }
    /** Lets the fire burn in this picture, around everything in this depth. Its sparks fly before it. */
    private void burn(GpuTextureView color,GpuTextureView depth) {
        var device=RenderSystem.getDevice();
        int width=Math.max(1,(color.getWidth(0)+1)/2),height=Math.max(1,(color.getHeight(0)+1)/2);
        if (fire!=null && (fire.getWidth(0)!=width || fire.getHeight(0)!=height)) quench();
        if (fire==null) {
            fire=device.createTexture("Nova domain fire",GpuTexture.USAGE_TEXTURE_BINDING|GpuTexture.USAGE_RENDER_ATTACHMENT,GpuFormat.RGBA16_FLOAT,width,height,1,1);
            fireView=device.createTextureView(fire);
        }
        try (var pass=device.createCommandEncoder().createRenderPass(()->"Nova domain fuel",fuelView,Optional.empty())) {
            begin(pass,FUEL,MAIN);
            pass.draw(3,1,0,0);
        }
        var linear=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        try (var pass=device.createCommandEncoder().createRenderPass(()->"Nova domain fire",fireView,Optional.empty())) {
            begin(pass,FIRE,MAIN);
            pass.setUniform("WorldDepth",depth,nearest());
            pass.setUniform("Turbulence",noiseView,linear);
            pass.setUniform("Fuel",fuelView,linear);
            pass.draw(3,1,0,0);
        }
        try (var pass=device.createCommandEncoder().createRenderPass(()->"Nova domain flames",color,Optional.empty())) {
            begin(pass,FLAME,MAIN);
            pass.setUniform("Flames",fireView,linear);
            pass.draw(3,1,0,0);
        }
        try (var pass=device.createCommandEncoder().createRenderPass(()->"Nova domain sparks",color,Optional.empty(),depth,OptionalDouble.empty())) { blood(pass); }
    }
    private void blood(RenderPass pass) {
        begin(pass,BLOOD,MAIN);
        EffectQuads.draw(pass,6*(burst?DROPS:150));
    }
    private void quench() {
        if (fire==null) return;
        fireView.close();
        fire.close();
        fire=null;
    }
    /** After everything else: the shell, and all that is inside of it. */
    void cover(GpuTextureView color,GpuTextureView depth,int width,int height) {
        if (!ready || keeps || grown<=0) return;
        world(color,depth,LATE);
        if (!covered) return;
        if (own!=null && (own.getWidth(0)!=width || own.getHeight(0)!=height)) drop();
        if (own==null) {
            var device=RenderSystem.getDevice();
            own=device.createTexture("Nova domain depth",GpuTexture.USAGE_RENDER_ATTACHMENT|GpuTexture.USAGE_TEXTURE_BINDING,GpuFormat.D32_FLOAT,width,height,1,1);
            ownView=device.createTextureView(own);
        }
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova domain",color,Optional.empty(),ownView,OptionalDouble.of(0.))) {
            // Their picture in the water comes first. It lies below the water, and they stand above it.
            figures(pass,WATER);
            figures(pass,MAIN);
        }
        if (burns) burn(color,ownView);
    }
    private void world(GpuTextureView color,GpuTextureView depth,int copy) {
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova domain world",color,Optional.empty())) {
            begin(pass,WORLD,copy);
            pass.setUniform("WorldDepth",depth,nearest());
            pass.setUniform("Sky",skyView,RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR));
            pass.draw(3,1,0,0);
        }
    }
    private void figures(RenderPass pass,int copy) {
        players(pass,copy);
        if (cuts>0) {
            begin(pass,CUT,copy);
            EffectQuads.draw(pass,6*cuts);
        }
        if (copy==MAIN && opened && !burns) blood(pass);
    }
    private void players(RenderPass pass,int copy) {
        begin(pass,PLAYERS,copy);
        pass.setVertexBuffer(0,mesh.slice());
        for (int i=0;i<10;i++) {
            int count=model.first[i+1]-model.first[i];
            if (pictures[i]==null || count==0) continue;
            pass.setUniform("Skin",pictures[i],nearest());
            EffectQuads.draw(pass,model.first[i],count);
        }
    }
    /** The shadows of both, see SceneLight. */
    void cast(RenderPass pass) { if (ready && !covered) players(pass,SHADE); }
    private void drop() {
        if (own==null) return;
        ownView.close();
        own.close();
        own=null;
    }
    void close() {
        drop();
        quench();
        if (mesh!=null) mesh.close();
        if (buffer!=null) buffer.close();
        if (sky!=null) {
            skyView.close();
            sky.close();
            noiseView.close();
            noise.close();
            fuelView.close();
            fuel.close();
        }
        mesh=null;
        buffer=null;
        sky=null;
        ready=false;
    }
}
