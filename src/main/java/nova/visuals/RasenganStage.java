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

/** Draws one Rasengan: both clones and the victim, the ball and its wind and light, the smoke, the dust and the stones. */
final class RasenganStage {
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("nova_visuals",name); }
    private static RenderPipeline.Builder pipeline(String name,String vertex,String... pictures) {
        var layout=BindGroupLayout.builder().withUniform("Rasengan",UniformType.UNIFORM_BUFFER);
        for (var picture:pictures) layout.withUniform(picture,UniformType.COMBINED_IMAGE_SAMPLER);
        return RenderPipeline.builder().withLocation(id("pipeline/"+name)).withVertexShader(id("core/"+vertex)).withFragmentShader(id("core/"+name))
                .withBindGroupLayout(layout.build()).withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withCull(false);
    }
    private static final DepthStencilState SOLID=new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true),SEEN=new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false);
    private static final ColorTargetState OVER=new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA),
            WIDE=new ColorTargetState(Optional.empty(),GpuFormat.RGBA16_FLOAT,ColorTargetState.WRITE_ALL);
    static final RenderPipeline PLAYERS=pipeline("rasengan_body","rasengan_body","Skin")
                .withVertexBinding(0,VertexFormat.builder(0).addAttribute("Position",GpuFormat.RGB32_FLOAT).addAttribute("Uv",GpuFormat.RG32_FLOAT).addAttribute("Turned",GpuFormat.RGBA32_FLOAT).build())
                .withDepthStencilState(SOLID).withColorTargetState(OVER).build(),
            STONES=pipeline("rasengan_bits","rasengan_bits").withDepthStencilState(SOLID).withColorTargetState(OVER).build(),
            LIGHT=pipeline("rasengan_light","rasengan_world","WorldDepth").withColorTargetState(new ColorTargetState(new BlendFunction(BlendFactor.DST_COLOR,BlendFactor.ONE))).build(),
            NOISE=pipeline("rasengan_noise","weather_screen").withColorTargetState(WIDE).build(),
            SMOKE=pipeline("rasengan_smoke","rasengan_world","WorldDepth","Turbulence").withColorTargetState(WIDE).build(),
            VEIL=pipeline("rasengan_veil","weather_screen","Smoke").withColorTargetState(OVER).build(),
            AIR=pipeline("rasengan_air","rasengan_air").withDepthStencilState(SEEN).withColorTargetState(OVER).build(),
            BALL=pipeline("rasengan_ball","rasengan_ball").withDepthStencilState(SEEN).withColorTargetState(OVER).build(),
            SCREEN=pipeline("rasengan_screen","weather_screen","WorldDepth").withColorTargetState(OVER).build();
    static final List<RenderPipeline> ALL=List.of(PLAYERS,NOISE,BALL,AIR,SMOKE,VEIL,LIGHT,STONES,SCREEN);
    /** As in the shaders. */
    private static final int NOISE_SIDE=528,SHADOWS=3,QUADS=SHADOWS+4+34*12+19+5*38+560,ROCKS=26+64,CLOUDS=6,TRAIL=20;

    // ---- The model ----
    private static final int FLOATS=9,ARMOR=1,ARM=2,LEG=4;
    /** Everything that a worker makes before the first picture: three players with elbows and knees. */
    private static final class Model {
        private float[] data=new float[FLOATS*4*900];
        private int at,quads;
        /** The skin and four pieces of armor of each. */
        final int[] first=new int[5*RasenganScene.ACTORS+1];
        private final float[] corner=new float[BodyBox.NUMBERS];

        Model(boolean slim,boolean slimFoe) {
            for (int who=0;who<RasenganScene.ACTORS;who++) {
                boolean thin=who==RasenganScene.FOE?slimFoe:slim;
                int bones=who*RasenganPose.BONES;
                first[5*who]=quads;
                for (int layer=0;layer<2;layer++) for (int part=0;part<6;part++) limb(bones,part,layer==1,thin,-1);
                for (int slot=0;slot<4;slot++) {
                    first[5*who+slot+1]=quads;
                    for (int part=0;part<6;part++) if (BodyBox.covers(slot,part)) limb(bones,part,false,false,slot);
                }
            }
            first[first.length-1]=quads;
            data=Arrays.copyOf(data,at);
        }
        private void limb(int bones,int part,boolean outer,boolean slim,int slot) {
            var box=BodyBox.limb(part,outer,slim,slot);
            int kind=slot>=0?ARMOR:0;
            if (part<2) {
                var j=ExecutionScene.JOINTS[part];
                for (int face=0;face<BodyBox.FACES;face++) for (int c=0;c<4;c++) {
                    box.corner(face,c,0,1,corner);
                    corner[0]-=j[0];
                    corner[1]-=j[1];
                    put(bones+part,kind);
                }
                quads+=BodyBox.FACES;
                return;
            }
            float grow=slot>=0?1:outer?.25f:0;
            // A sleeve of armor ends before the hand.
            if (part<4) quads+=box.tube(2+grow,slot>=0?-10.7f:-12-grow,slot>=0?.85f:1,box.x(),corner,()->put(bones+RasenganPose.UPPER_R+part-2,kind+ARM));
            else quads+=box.tube(box.y()+box.hy()-12,box.y()-box.hy()-12,1,ExecutionScene.JOINTS[part][0],corner,()->put(bones+RasenganPose.THIGH_R+part-4,kind+LEG));
        }
        private void put(int bone,int kind) {
            if (at+FLOATS>data.length) data=Arrays.copyOf(data,data.length*2);
            System.arraycopy(corner,0,data,at,BodyBox.NUMBERS);
            at+=BodyBox.NUMBERS;
            data[at++]=bone+64*kind;
        }
    }

    // ---- One scene on the graphics card ----
    private static final int VECTORS=4+13+2*CLOUDS+2*TRAIL+3*RasenganScene.PARTS,BYTES=16*VECTORS,STEP=(BYTES+255)/256*256;
    /** The same numbers for the picture and for its shadows on an arena. */
    private static final int MAIN=0,SHADE=1;
    /** What changes from picture to picture. */
    static final class View {
        final Matrix4f clip=new Matrix4f();
        final Vector3f eye=new Vector3f(),right=new Vector3f(),up=new Vector3f(),light=new Vector3f(1,1,1);
        /** The color of the ground at the victim. */
        final Vector3f ground=new Vector3f(.36f,.42f,.26f);
        float wide=1.78f;
        /** How much is there of the player of the scene, of the victim and of everything, for a scene that ends too early. */
        float self=1,victim=1,here=1;
        /** The camera belongs to the scene, it is in the eyes of the player, and dust and stones fly. */
        boolean film,inside,dust=true;
        /** On the arena of the Studio, see ExecutionStage.View. */
        Matrix4f shade;
        Vector3f sun;
        int place=1;
    }
    private final Identifier[] names=new Identifier[10];
    private final GpuTextureView[] pictures=new GpuTextureView[10];
    private final Identifier[] worn=new Identifier[10];
    private final Future<Model> making;
    private final boolean slimFoe;
    private final float number;
    private Model model;
    private GpuBuffer mesh;
    private MappableRingBuffer buffer;
    private GpuTexture noise,smoke;
    private GpuTextureView noiseView,smokeView;
    private final Matrix4f[] parts=new Matrix4f[RasenganScene.PARTS];
    private final Vector3f ball=new Vector3f(),at=new Vector3f();
    private final Vector4f[] clouds=new Vector4f[CLOUDS],ages=new Vector4f[CLOUDS];
    private boolean ready,bare,painted,smokes,airy,rocky,lit,holds,screened;

    RasenganStage(ExecutionStage.Dress self,ExecutionStage.Dress victim,long seed) {
        number=(seed&1023)/1024f;
        slimFoe=victim.slim();
        var resources=Minecraft.getInstance().getResourceManager();
        boolean a=self.slim(),b=slimFoe;
        making=Workers.POOL.submit(()->{
            for (int i=0;i<8;i++) {
                String material=(i<4?self:victim).armor()[i&3];
                if (material==null) continue;
                var picture=ExecutionStage.picture(material,i&3);
                if (resources.getResource(picture).isPresent()) worn[i+(i<4?1:2)]=picture;
            }
            return new Model(a,b);
        });
        names[0]=self.skin().body().texturePath();
        names[5]=victim.skin().body().texturePath();
        for (int i=0;i<CLOUDS;i++) {
            clouds[i]=new Vector4f();
            ages[i]=new Vector4f();
        }
    }
    /** Whether the worker is through. */
    boolean made() { return model!=null || making.isDone(); }

    /** The smoke of a clone, or dust on the ground. */
    private void cloud(int i,double t,double born,float x,float y,float z,float from,float to,double life,float thick,boolean dust) {
        double age=t-born;
        if (age<=0 || age>=life) {
            ages[i].set(0,0,0,0);
            return;
        }
        float k=(float)(1-Math.exp(-age*(dust?4.2:6.5)));
        clouds[i].set(x,y+(dust?0:.16f*(float)age),z,from+(to-from)*k);
        // It is eaten from outside, more than it gets thinner.
        ages[i].set((float)(age/life),thick*(float)Math.min(1,age/.04)*(1-RasenganScene.smooth(life*.75,life,age)),dust?1:0,number*7+i*1.7f);
        smokes=true;
    }

    /** Main thread, outside of a render pass. */
    void prepare(RasenganScene scene,double t,View v) {
        ready=false;
        if (model==null) {
            if (!making.isDone()) return;
            model=PixelPatch.result(making);
            for (int i=0;i<10;i++) if (worn[i]!=null) names[i]=worn[i];
            var device=RenderSystem.getDevice();
            var bytes=MemoryUtil.memAlloc(4*model.data.length);
            try {
                bytes.asFloatBuffer().put(model.data);
                mesh=device.createBuffer(()->"Nova rasengan",GpuBuffer.USAGE_VERTEX|GpuBuffer.USAGE_COPY_DST,bytes.remaining());
                device.createCommandEncoder().writeToBuffer(mesh.slice(),bytes);
            } finally { MemoryUtil.memFree(bytes); }
            model.data=null;
            noise=device.createTexture("Nova rasengan turbulence",GpuTexture.USAGE_TEXTURE_BINDING|GpuTexture.USAGE_RENDER_ATTACHMENT,GpuFormat.RGBA16_FLOAT,NOISE_SIDE,NOISE_SIDE,1,1);
            noiseView=device.createTextureView(noise);
        }
        var textures=Minecraft.getInstance().getTextureManager();
        for (int i=0;i<names.length;i++) pictures[i]=names[i]==null?null:textures.getTexture(names[i]).getTextureView();
        EffectQuads.prepare(6*Math.max(Math.max(QUADS,6*ROCKS),model.quads));

        scene.bones(t,slimFoe,ball,parts);
        boolean over=t>=scene.end;
        bare=v.inside;
        if (v.inside) {
            for (int i:INSIDE) parts[i]=null;
            float before=scene.hands(t,ball,at,clone);
            RasenganPose.own(parts,0,v.eye,v.right,v.up,at,before);
            RasenganPose.own(parts,1,v.eye,v.right,v.up,clone,0);
        }
        double struck=t-scene.hit,blown=t-scene.blast,formed=t-scene.form;
        float radius=scene.ball(t),deep=struck<0 || blown>0?0:(float)Math.pow(Math.clamp(struck/(scene.blast-scene.hit),0.,1.),.7);
        float jolt=formed<0?0:(float)Math.exp(-formed*7),glow=radius<=0?0:formed<0?.10f+.40f*RasenganScene.smooth(scene.swirl,scene.form,t):.85f+.9f*jolt+.55f*deep+(blown>0?1.6f:0);
        // The light of the burst is there a little longer than the ball.
        if (blown>0) glow=(float)Math.max(glow*(1-blown/.16),1.9*Math.exp(-blown*6.5));
        if (glow<.01f) glow=0;
        // The two clones, the kick of the feet, the blow and the fall.
        smokes=false;
        scene.helper(at);
        cloud(0,t,RasenganScene.POOF,at.x,at.y+.95f,at.z,.40f,1.02f,1.35,1,false);
        cloud(1,t,scene.away,at.x,at.y+.95f,at.z,.36f,.90f,.85,1,false);
        var start=scene.from;
        cloud(2,t,scene.keeps()?t<scene.offer+1?RasenganScene.POOF:scene.end-.10:1e9,start.x,start.y+.95f,start.z,.40f,1.02f,1.25,1,false);
        if (scene.keeps() && t>scene.offer+1) {
            scene.place(t,at);
            clouds[2].x=at.x;
            clouds[2].y=clouds[2].y-start.y+at.y;
            clouds[2].z=at.z;
        }
        double dust=v.dust?0:1e9;
        cloud(3,t,scene.go+dust,start.x,start.y,start.z,.25f,1.05f,.95,.55f,true);
        scene.contact(t,at);
        float floor=scene.floor(t);
        cloud(4,t,scene.blast+dust,at.x,floor,at.z,.5f,2.3f,1.5,.85f,true);
        scene.flown(Math.max(blown,scene.lands),at);
        cloud(5,t,scene.blast+scene.lands+dust,at.x,floor,at.z,.35f,1.35f,1.35,.75f,true);

        float gone=RasenganScene.smooth(scene.end-.95,scene.end-.02,t),gathers=RasenganScene.smooth(scene.swirl-.05,scene.swirl+.3,t)*(formed<0?1:0);
        float speed=RasenganScene.smooth(scene.go,scene.go+.10,t)*(1-RasenganScene.smooth(scene.hit,scene.hit+.08,t));
        float flash=v.film?(float)(formed>0?.34*Math.exp(-formed*13):0)+(float)(struck>0?.42*Math.exp(-struck*15):0)+(float)(blown>0?.85*Math.exp(-blown*11):0):0;
        double busy=t-scene.swirl;
        boolean copied=scene.keeps()?t>RasenganScene.POOF+.05 && t<scene.end-.03:!over;
        float self=copied?v.self:0;
        holds=radius>0;
        airy=t>scene.swirl-.05 || v.shade==null;
        rocky=v.dust && struck>0 && blown<2;
        lit=glow>0;
        screened=v.film && (speed>.01f || flash>.01f);
        if (buffer==null) buffer=new MappableRingBuffer(()->"Nova rasengan",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_MAP_WRITE,2*STEP);
        else buffer.rotate();
        var sun=v.sun!=null?v.sun:HIGH;
        try (var mapped=buffer.currentBuffer().map(false,true)) {
            var out=mapped.data();
            for (int copy=0;copy<2;copy++) {
                if (copy==SHADE && v.shade==null) continue;
                out.position(copy*STEP);
                (copy==SHADE?v.shade:v.clip).get(out.position(),out);
                out.position(out.position()+64);
                put(out,v.eye.x,v.eye.y,v.eye.z,RenderSystem.getDevice().getDeviceInfo().isZZeroToOne()?1:2);
                put(out,v.right.x,v.right.y,v.right.z,t);
                put(out,v.up.x,v.up.y,v.up.z,v.wide);
                put(out,v.light.x,v.light.y,v.light.z,struck);
                put(out,ball.x,ball.y,ball.z,radius);
                put(out,glow,deep,blown,formed);
                put(out,scene.way.x,scene.way.y,scene.way.z,floor);
                put(out,self*v.here,scene.clone(t)?v.here:0,over?0:v.victim*v.here,v.here);
                if (v.sun==null) put(out,0,0,0,0);
                else put(out,v.place,v.sun.x,v.sun.y,v.sun.z);
                scene.contact(t,at);
                scene.helper(clone);
                put(out,at.x,at.y,at.z,number);
                put(out,v.ground.x,v.ground.y,v.ground.z,gone);
                put(out,sun.x,sun.y,sun.z,speed);
                put(out,busy<0?0:9*busy+2.6*busy*busy,flash,gathers,v.sun==null?0:1);
                for (var c:clouds) put(out,c.x,c.y,c.z,c.w);
                for (var a:ages) put(out,a.x,a.y,a.z,a.w);
                for (int i=0;i<TRAIL;i++) {
                    if (speed>0) scene.heart(Math.max(scene.go-.05,t-i*.0085),at);
                    else at.set(ball);
                    put(out,at.x,at.y,at.z,i==0?scene.under(t):clone.y);
                }
                for (int i=0;i<TRAIL;i++) {
                    if (blown<=0) at.set(ball);
                    else scene.flown(Math.max(0,blown-i*.030),at);
                    // The own eyes do not see the own shoulders either.
                    put(out,at.x,at.y,at.z,v.inside?1:0);
                }
                for (var part:parts) {
                    if (part==null) for (int i=0;i<3;i++) put(out,0,0,0,0);
                    else {
                        put(out,part.m00(),part.m10(),part.m20(),part.m30());
                        put(out,part.m01(),part.m11(),part.m21(),part.m31());
                        put(out,part.m02(),part.m12(),part.m22(),part.m32());
                    }
                }
            }
        }
        if (!painted) {
            painted=true;
            try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova rasengan turbulence",noiseView,Optional.empty())) {
                begin(pass,NOISE,MAIN);
                pass.draw(3,1,0,0);
            }
        }
        ready=true;
    }
    private final Vector3f clone=new Vector3f();
    /** From above, a little from the side. */
    private static final Vector3f HIGH=new Vector3f(.35f,.88f,-.32f).normalize();
    /** What the own eyes do not see of the own body. */
    private static final int[] INSIDE={RasenganPose.HEAD,RasenganPose.BODY,RasenganPose.THIGH_R,RasenganPose.THIGH_L,RasenganPose.SHIN_R,RasenganPose.SHIN_L};
    private static void put(ByteBuffer out,double a,double b,double c,double d) { out.putFloat((float)a).putFloat((float)b).putFloat((float)c).putFloat((float)d); }
    private static GpuSampler nearest() { return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST); }
    private void begin(RenderPass pass,RenderPipeline pipeline,int copy) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
        pass.setUniform("Rasengan",buffer.currentBuffer().slice(copy*STEP,BYTES));
    }

    /** Into the world as it is. */
    void draw(GpuTextureView color,GpuTextureView depth) {
        if (!ready) return;
        var device=RenderSystem.getDevice();
        if (lit) try (var pass=device.createCommandEncoder().createRenderPass(()->"Nova rasengan light",color,Optional.empty())) {
            begin(pass,LIGHT,MAIN);
            pass.setUniform("WorldDepth",depth,nearest());
            pass.draw(3,1,0,0);
        }
        try (var pass=device.createCommandEncoder().createRenderPass(()->"Nova rasengan",color,Optional.empty(),depth,OptionalDouble.empty())) {
            // The shadows lie on the ground before anybody stands there.
            begin(pass,AIR,MAIN);
            EffectQuads.draw(pass,6*SHADOWS);
            players(pass,MAIN);
            if (rocky) {
                begin(pass,STONES,MAIN);
                EffectQuads.draw(pass,6*6*ROCKS);
            }
        }
        if (smokes) smoke(color,depth);
        if (!airy && !holds) return;
        try (var pass=device.createCommandEncoder().createRenderPass(()->"Nova rasengan air",color,Optional.empty(),depth,OptionalDouble.empty())) {
            begin(pass,AIR,MAIN);
            EffectQuads.draw(pass,SHADOWS,QUADS-SHADOWS);
            if (holds) {
                begin(pass,BALL,MAIN);
                EffectQuads.draw(pass,6);
            }
        }
    }
    private void smoke(GpuTextureView color,GpuTextureView depth) {
        var device=RenderSystem.getDevice();
        int width=Math.max(1,(color.getWidth(0)+1)/2),height=Math.max(1,(color.getHeight(0)+1)/2);
        if (smoke!=null && (smoke.getWidth(0)!=width || smoke.getHeight(0)!=height)) blow();
        if (smoke==null) {
            smoke=device.createTexture("Nova rasengan smoke",GpuTexture.USAGE_TEXTURE_BINDING|GpuTexture.USAGE_RENDER_ATTACHMENT,GpuFormat.RGBA16_FLOAT,width,height,1,1);
            smokeView=device.createTextureView(smoke);
        }
        var linear=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        try (var pass=device.createCommandEncoder().createRenderPass(()->"Nova rasengan smoke",smokeView,Optional.empty())) {
            begin(pass,SMOKE,MAIN);
            pass.setUniform("WorldDepth",depth,nearest());
            pass.setUniform("Turbulence",noiseView,linear);
            pass.draw(3,1,0,0);
        }
        try (var pass=device.createCommandEncoder().createRenderPass(()->"Nova rasengan veil",color,Optional.empty())) {
            begin(pass,VEIL,MAIN);
            pass.setUniform("Smoke",smokeView,linear);
            pass.draw(3,1,0,0);
        }
    }
    private void blow() {
        if (smoke==null) return;
        smokeView.close();
        smoke.close();
        smoke=null;
    }
    /** Over the finished picture of the film. */
    void cover(GpuTextureView color,GpuTextureView depth) {
        if (!ready || !screened) return;
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova rasengan speed",color,Optional.empty())) {
            begin(pass,SCREEN,MAIN);
            pass.setUniform("WorldDepth",depth,nearest());
            pass.draw(3,1,0,0);
        }
    }
    private void players(RenderPass pass,int copy) {
        begin(pass,PLAYERS,copy);
        pass.setVertexBuffer(0,mesh.slice());
        for (int i=0;i<5*RasenganScene.ACTORS;i++) {
            int picture=i<10?i%5:i-5,count=model.first[i+1]-model.first[i];
            // As in the game, the own arm has no armor on.
            if (pictures[picture]==null || count==0 || bare && i>0 && i<5) continue;
            pass.setUniform("Skin",pictures[picture],nearest());
            EffectQuads.draw(pass,model.first[i],count);
        }
    }
    /** The shadows of all of them, see SceneLight. */
    void cast(RenderPass pass) { if (ready) players(pass,SHADE); }
    void close() {
        blow();
        if (mesh!=null) mesh.close();
        if (buffer!=null) buffer.close();
        if (noise!=null) {
            noiseView.close();
            noise.close();
        }
        mesh=null;
        buffer=null;
        noise=null;
        ready=false;
    }
}
