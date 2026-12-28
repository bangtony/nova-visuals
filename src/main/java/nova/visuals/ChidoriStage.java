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
import org.lwjgl.system.MemoryUtil;

/** Draws one Chidori: both fighters, the red eyes and the wave out of them, the lightning and its light, the dust and the stones. */
final class ChidoriStage {
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("nova_visuals",name); }
    private static RenderPipeline.Builder pipeline(String name,String vertex,String... pictures) {
        var layout=BindGroupLayout.builder().withUniform("Chidori",UniformType.UNIFORM_BUFFER);
        for (var picture:pictures) layout.withUniform(picture,UniformType.COMBINED_IMAGE_SAMPLER);
        return RenderPipeline.builder().withLocation(id("pipeline/"+name)).withVertexShader(id("core/"+vertex)).withFragmentShader(id("core/"+name))
                .withBindGroupLayout(layout.build()).withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withCull(false);
    }
    private static final DepthStencilState SOLID=new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true),SEEN=new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false);
    private static final ColorTargetState OVER=new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA);
    static final RenderPipeline PLAYERS=pipeline("chidori_body","chidori_body","Skin")
                .withVertexBinding(0,VertexFormat.builder(0).addAttribute("Position",GpuFormat.RGB32_FLOAT).addAttribute("Uv",GpuFormat.RG32_FLOAT).addAttribute("Turned",GpuFormat.RGBA32_FLOAT).build())
                .withDepthStencilState(SOLID).withColorTargetState(OVER).build(),
            STONES=pipeline("chidori_bits","chidori_bits").withDepthStencilState(SOLID).withColorTargetState(OVER).build(),
            NIGHT=pipeline("chidori_night","weather_screen").withColorTargetState(OVER).build(),
            LIGHT=pipeline("chidori_light","chidori_world","WorldDepth").withColorTargetState(new ColorTargetState(new BlendFunction(BlendFactor.DST_COLOR,BlendFactor.ONE))).build(),
            AIR=pipeline("chidori_air","chidori_air").withDepthStencilState(SEEN).withColorTargetState(OVER).build(),
            SCREEN=pipeline("chidori_screen","weather_screen","Picture").withColorTargetState(OVER).build();
    static final List<RenderPipeline> ALL=List.of(PLAYERS,NIGHT,LIGHT,AIR,STONES,SCREEN);
    /** As in the shaders. */
    private static final int SHADOWS=2,QUADS=SHADOWS+6+1+18*7+5*12+19+22*8+24*9+7*14+4+420+70,ROCKS=70,TRAIL=20;

    // ---- The model ----
    private static final int FLOATS=9,ARMOR=1,ARM=2,LEG=4;
    /** Everything that a worker makes before the first picture: two players with elbows and knees. */
    private static final class Model {
        private float[] data=new float[FLOATS*4*600];
        private int at,quads;
        /** The skin and four pieces of armor of each. */
        final int[] first=new int[5*ChidoriScene.ACTORS+1];
        private final float[] corner=new float[BodyBox.NUMBERS];

        Model(boolean slim,boolean slimFoe) {
            for (int who=0;who<ChidoriScene.ACTORS;who++) {
                boolean thin=who==ChidoriScene.FOE?slimFoe:slim;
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
    private static final int VECTORS=4+16+TRAIL+3*ChidoriScene.PARTS,BYTES=16*VECTORS,STEP=(BYTES+255)/256*256;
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
        /** Which camera the scene has, see ChidoriScene. */
        int mode;
        /** The camera belongs to the scene, it is in the eyes of the player, dust and stones fly, and the picture may flash. */
        boolean film,inside,dust=true,flashes=true;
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
    private GpuTexture copy;
    private GpuTextureView copied;
    private final Matrix4f[] parts=new Matrix4f[ChidoriScene.PARTS];
    private final Vector3f ball=new Vector3f(),at=new Vector3f(),face=new Vector3f();
    private boolean ready,bare,rocky,lit,night,screened;

    ChidoriStage(ExecutionStage.Dress self,ExecutionStage.Dress victim,long seed) {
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
    }
    /** Whether the worker is through. */
    boolean made() { return model!=null || making.isDone(); }

    /** Main thread, outside of a render pass. */
    void prepare(ChidoriScene scene,double t,View v) {
        ready=false;
        if (model==null) {
            if (!making.isDone()) return;
            model=PixelPatch.result(making);
            for (int i=0;i<10;i++) if (worn[i]!=null) names[i]=worn[i];
            var device=RenderSystem.getDevice();
            var bytes=MemoryUtil.memAlloc(4*model.data.length);
            try {
                bytes.asFloatBuffer().put(model.data);
                mesh=device.createBuffer(()->"Nova chidori",GpuBuffer.USAGE_VERTEX|GpuBuffer.USAGE_COPY_DST,bytes.remaining());
                device.createCommandEncoder().writeToBuffer(mesh.slice(),bytes);
            } finally { MemoryUtil.memFree(bytes); }
            model.data=null;
        }
        var textures=Minecraft.getInstance().getTextureManager();
        for (int i=0;i<names.length;i++) pictures[i]=names[i]==null?null:textures.getTexture(names[i]).getTextureView();
        EffectQuads.prepare(6*Math.max(Math.max(QUADS,6*ROCKS),model.quads));

        scene.bones(t,slimFoe,ball,parts);
        boolean over=t>=scene.end;
        var head=parts[RasenganPose.HEAD];
        head.transformDirection(face.set(0,0,1)).normalize();
        double awake=t-ChidoriScene.AWAKE,struck=t-scene.hit,blown=t-scene.burst;
        // The pupils race around and come to rest.
        double spin=awake<=0?0:8*Math.PI/3*(1-Math.exp(-awake*4.2));
        float open=awake<0?0:(float)Math.min(1,1-Math.exp(-awake*34)*Math.cos(awake*30)),red=awake<0?0:(float)(.85+2.4*Math.exp(-awake*5.5));
        red*=1-ChidoriScene.smooth(scene.end-.5,scene.end-.05,t);
        float radius=scene.ball(t),charge=scene.charge(t),glow=radius<=0?0:radius/scene.size*(.86f+.14f*(float)Math.sin(Math.floor(t*23)*3.1));
        if (blown>0) glow=(float)Math.max(glow,2.4*Math.exp(-blown*5));
        double sinceLeaves=t-scene.leaves;
        float gone=ChidoriScene.smooth(scene.end-1.05,scene.end-.04,t),dark=v.film?scene.dark(v.mode,t):0,white=v.film && v.flashes?scene.white(v.mode,t):0;
        float speed=v.film?ChidoriScene.smooth(scene.go,scene.go+.12,t)*(1-ChidoriScene.smooth(scene.hit-.02,scene.hit+.05,t)):0;
        // Out of the own eyes the lids are what one sees: they fall, and red light is behind them.
        float lids=v.inside?ChidoriScene.smooth(0,.09,t)*(1-ChidoriScene.smooth(ChidoriScene.AWAKE,ChidoriScene.AWAKE+.16,t)):0;
        boolean copied1=scene.keeps()?t>.05 && t<scene.end-.03:!over;
        bare=v.inside;
        if (v.inside) {
            for (int i:INSIDE) parts[i]=null;
            // The lightning sits right before the end of the arm. The left one has nothing to do.
            scene.hand(t,v.eye,ball,at);
            RasenganPose.own(parts,0,v.eye,v.right,v.up,at,.02f);
            parts[RasenganPose.UPPER_L]=parts[RasenganPose.FORE_L]=null;
        }
        float floor=scene.floor(t);
        float self=copied1?v.self:0;
        rocky=v.dust && struck>0 && blown<2.2;
        lit=glow>0;
        night=dark>.004f;
        screened=v.film && (white>.01f || speed>.01f || lids>.005f || awake>0 && awake<.95 || v.flashes && (struck>0 && struck<.13 || blown>0 && blown<.09));
        if (buffer==null) buffer=new MappableRingBuffer(()->"Nova chidori",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_MAP_WRITE,2*STEP);
        else buffer.rotate();
        // Nobody stands in full light in a dark world.
        float dim=1-.55f*dark;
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
                put(out,v.light.x*dim,v.light.y*dim,v.light.z*dim,struck);
                put(out,ball.x,ball.y,ball.z,radius);
                put(out,glow,charge,blown,t-scene.lit);
                put(out,scene.way.x,scene.way.y,scene.way.z,floor);
                put(out,self*v.here,sinceLeaves,over || v.film && scene.unseen(v.mode,t)?0:v.victim*v.here,v.here);
                if (v.sun==null) put(out,0,0,0,0);
                else put(out,v.place,v.sun.x*dim,v.sun.y*dim,v.sun.z*dim);
                scene.contact(at);
                put(out,at.x,at.y,at.z,number);
                put(out,v.ground.x,v.ground.y,v.ground.z,gone);
                put(out,awake,open,spin,red);
                put(out,dark,white,speed,lids);
                put(out,scene.under(t),v.inside?1:0,v.sun==null?0:1,t-scene.go);
                for (int s=-1;s<=1;s+=2) {
                    head.transformPosition(at.set(2*s,3.55f,4.2f));
                    double x=v.eye.x-at.x,y=v.eye.y-at.y,z=v.eye.z-at.z,turned=(x*face.x+y*face.y+z*face.z)/Math.max(1e-4,Math.sqrt(x*x+y*y+z*z));
                    put(out,at.x,at.y,at.z,v.inside || v.flashes && struck>0 && struck<.12?0:self*Math.clamp(turned*2.2-.25,0.,1.));
                }
                for (int i=0;i<TRAIL;i++) {
                    if (t>scene.go && struck<.12) scene.heart(Math.max(scene.lit,t-i*.0105),at);
                    else at.set(ball);
                    put(out,at.x,at.y,at.z,0);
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
        ready=true;
    }
    /** What the own eyes do not see of the own body. */
    private static final int[] INSIDE={RasenganPose.HEAD,RasenganPose.BODY,RasenganPose.THIGH_R,RasenganPose.THIGH_L,RasenganPose.SHIN_R,RasenganPose.SHIN_L};
    private static void put(ByteBuffer out,double a,double b,double c,double d) { out.putFloat((float)a).putFloat((float)b).putFloat((float)c).putFloat((float)d); }
    private static GpuSampler nearest() { return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST); }
    private void begin(RenderPass pass,RenderPipeline pipeline,int copy) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
        pass.setUniform("Chidori",buffer.currentBuffer().slice(copy*STEP,BYTES));
    }

    /** Into the world as it is. */
    void draw(GpuTextureView color,GpuTextureView depth) {
        if (!ready) return;
        var device=RenderSystem.getDevice();
        if (night || lit) try (var pass=device.createCommandEncoder().createRenderPass(()->"Nova chidori light",color,Optional.empty())) {
            if (lit) {
                begin(pass,LIGHT,MAIN);
                pass.setUniform("WorldDepth",depth,nearest());
                pass.draw(3,1,0,0);
            }
            if (night) {
                begin(pass,NIGHT,MAIN);
                pass.draw(3,1,0,0);
            }
        }
        try (var pass=device.createCommandEncoder().createRenderPass(()->"Nova chidori",color,Optional.empty(),depth,OptionalDouble.empty())) {
            // The shadows lie on the ground before anybody stands there.
            begin(pass,AIR,MAIN);
            EffectQuads.draw(pass,6*SHADOWS);
            players(pass,MAIN);
            if (rocky) {
                begin(pass,STONES,MAIN);
                EffectQuads.draw(pass,6*6*ROCKS);
            }
            begin(pass,AIR,MAIN);
            EffectQuads.draw(pass,SHADOWS,QUADS-SHADOWS);
        }
    }
    /** Over the finished picture of the film. */
    void cover(GpuTextureView color) {
        if (!ready || !screened) return;
        var device=RenderSystem.getDevice();
        var source=color.texture();
        int width=color.getWidth(0),height=color.getHeight(0);
        if (copy!=null && (copy.getWidth(0)!=width || copy.getHeight(0)!=height)) drop();
        if (copy==null) {
            copy=device.createTexture("Nova chidori picture",GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_TEXTURE_BINDING,source.getFormat(),width,height,1,1);
            copied=device.createTextureView(copy);
        }
        device.createCommandEncoder().copyTextureToTexture(source,copy,0,0,0,0,0,width,height);
        try (var pass=device.createCommandEncoder().createRenderPass(()->"Nova chidori wave",color,Optional.empty())) {
            begin(pass,SCREEN,MAIN);
            pass.setUniform("Picture",copied,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(3,1,0,0);
        }
    }
    private void drop() {
        if (copy==null) return;
        copied.close();
        copy.close();
        copy=null;
    }
    private void players(RenderPass pass,int copy) {
        begin(pass,PLAYERS,copy);
        pass.setVertexBuffer(0,mesh.slice());
        for (int i=0;i<5*ChidoriScene.ACTORS;i++) {
            int count=model.first[i+1]-model.first[i];
            // As in the game, the own arm has no armor on.
            if (pictures[i]==null || count==0 || bare && i>0 && i<5) continue;
            pass.setUniform("Skin",pictures[i],nearest());
            EffectQuads.draw(pass,model.first[i],count);
        }
    }
    /** The shadows of both, see SceneLight. */
    void cast(RenderPass pass) { if (ready) players(pass,SHADE); }
    void close() {
        drop();
        if (mesh!=null) mesh.close();
        if (buffer!=null) buffer.close();
        mesh=null;
        buffer=null;
        ready=false;
    }
}
