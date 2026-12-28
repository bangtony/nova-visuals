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

/** Draws one Hollow Purple: both of them, the three balls and the lightning, the space that bends around them, and the furrow they leave behind. */
final class HollowStage {
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("nova_visuals",name); }
    private static RenderPipeline.Builder pipeline(String name,String vertex,String... pictures) {
        var layout=BindGroupLayout.builder().withUniform("Hollow",UniformType.UNIFORM_BUFFER);
        for (var picture:pictures) layout.withUniform(picture,UniformType.COMBINED_IMAGE_SAMPLER);
        return RenderPipeline.builder().withLocation(id("pipeline/"+name)).withVertexShader(id("core/"+vertex)).withFragmentShader(id("core/"+name))
                .withBindGroupLayout(layout.build()).withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withCull(false);
    }
    private static final DepthStencilState SOLID=new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true),SEEN=new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false);
    private static final ColorTargetState OVER=new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA);
    static final RenderPipeline PLAYERS=pipeline("hollow_body","hollow_body","Skin")
                .withVertexBinding(0,VertexFormat.builder(0).addAttribute("Position",GpuFormat.RGB32_FLOAT).addAttribute("Uv",GpuFormat.RG32_FLOAT).addAttribute("Turned",GpuFormat.RGBA32_FLOAT).build())
                .withDepthStencilState(SOLID).withColorTargetState(OVER).build(),
            STONES=pipeline("hollow_bits","hollow_bits").withDepthStencilState(SOLID).withColorTargetState(OVER).build(),
            NIGHT=pipeline("hollow_night","weather_screen").withColorTargetState(OVER).build(),
            LIGHT=pipeline("hollow_light","hollow_world","WorldDepth").withColorTargetState(new ColorTargetState(new BlendFunction(BlendFactor.DST_COLOR,BlendFactor.ONE))).build(),
            SCAR=pipeline("hollow_scar","hollow_world","WorldDepth").withColorTargetState(OVER).build(),
            BALLS=pipeline("hollow_ball","hollow_ball","WorldDepth").withColorTargetState(OVER).build(),
            AIR=pipeline("hollow_air","hollow_air").withDepthStencilState(SEEN).withColorTargetState(OVER).build(),
            DROP=pipeline("hollow_drop","hollow_drop").withColorTargetState(OVER).build(),
            SCREEN=pipeline("hollow_screen","weather_screen","Picture","WorldDepth").withColorTargetState(OVER).build();
    static final List<RenderPipeline> ALL=List.of(PLAYERS,NIGHT,LIGHT,SCAR,BALLS,AIR,STONES,SCREEN,DROP);
    /** As in the shaders. */
    private static final int SHADOWS=2,EYES=2,STAR=2+4+18*7+150+60,QUADS=SHADOWS+EYES+STAR+24*9+4+260+230+34+3+12+44+120+1,ROCKS=104;

    // ---- The model ----
    private static final int FLOATS=9,ARMOR=1,ARM=2,LEG=4;
    /** Everything that a worker makes before the first picture: two players with elbows and knees. */
    private static final class Model {
        private float[] data=new float[FLOATS*4*600];
        private int at,quads;
        /** The skin and four pieces of armor of each. */
        final int[] first=new int[5*HollowScene.ACTORS+1];
        private final float[] corner=new float[BodyBox.NUMBERS];

        Model(boolean slim,boolean slimFoe) {
            for (int who=0;who<HollowScene.ACTORS;who++) {
                boolean thin=who==HollowScene.FOE?slimFoe:slim;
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
    private static final int VECTORS=4+22+3*HollowScene.PARTS,BYTES=16*VECTORS,STEP=(BYTES+255)/256*256;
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
        /** Which camera the scene has, see HollowScene. */
        int mode;
        /** How much the picture shakes, in degrees. */
        float shake;
        /** The camera belongs to the scene, it is in the eyes of the player, dust and stones fly, and the picture may flash. */
        boolean film,inside,dust=true,flashes=true,blood=true;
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
    private final Matrix4f[] parts=new Matrix4f[HollowScene.PARTS];
    private final Vector3f at=new Vector3f(),face=new Vector3f();
    private boolean sky,ready,bare,rocky,lit,night,smoky,burnt,screened;

    HollowStage(ExecutionStage.Dress self,ExecutionStage.Dress victim,long seed) {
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
    void prepare(HollowScene scene,double t,View v) {
        ready=false;
        if (model==null) {
            if (!making.isDone()) return;
            model=PixelPatch.result(making);
            for (int i=0;i<10;i++) if (worn[i]!=null) names[i]=worn[i];
            var device=RenderSystem.getDevice();
            var bytes=MemoryUtil.memAlloc(4*model.data.length);
            try {
                bytes.asFloatBuffer().put(model.data);
                mesh=device.createBuffer(()->"Nova hollow",GpuBuffer.USAGE_VERTEX|GpuBuffer.USAGE_COPY_DST,bytes.remaining());
                device.createCommandEncoder().writeToBuffer(mesh.slice(),bytes);
            } finally { MemoryUtil.memFree(bytes); }
            model.data=null;
        }
        var textures=Minecraft.getInstance().getTextureManager();
        for (int i=0;i<names.length;i++) pictures[i]=names[i]==null?null:textures.getTexture(names[i]).getTextureView();
        EffectQuads.prepare(6*Math.max(Math.max(QUADS,6*ROCKS),model.quads));

        scene.bones(t,slimFoe,parts);
        boolean over=t>=scene.end;
        var head=parts[RasenganPose.HEAD];
        head.transformDirection(face.set(0,0,1)).normalize();
        float gone=HollowScene.smooth(scene.end-1.1,scene.end-.05,t),dark=v.film?scene.dark(v.mode,t):0,white=v.film && v.flashes?scene.white(v.mode,t):0;
        // The eyes burn from the birth of the light to the end.
        float burning=(float)(HollowScene.smooth(scene.born-.05,scene.born+.25,t)*(.85+.9*Math.exp(-Math.max(0,t-scene.born)*4)+.8*Math.exp(-Math.abs(t-scene.shot)*6)))*(1-gone);
        boolean copied1=scene.keeps()?t>.05 && t<scene.end-.03:!over;
        bare=v.inside;
        if (v.inside) {
            for (int i=0;i<RasenganPose.BONES;i++) parts[i]=null;
            for (int i=0;i<2;i++) if (scene.hand(i,t,at)) RasenganPose.own(parts,i,v.eye,v.right,v.up,at,.02f);
        }
        double film=scene.clock(t),orbit=HollowScene.orbit(film);
        // The same for every film, wherever its camera stands after it.
        sky=v.film && film>=0;
        float floor=scene.floor(t),self=copied1 && !(v.film && scene.away(v.mode,t))?v.self:0;
        double shot=t-scene.shot,reach=t-scene.reach,blown=t-scene.blast;
        rocky=v.dust && t>scene.born && reach<2.6;
        lit=t<scene.blast+3.5;
        burnt=shot>0 && gone<1;
        night=dark>.004f;
        // A star waits in the hand of a film, and violet smoke hides the world behind it.
        smoky=v.film && !sky && t>=scene.born && shot<0;
        screened=t<scene.blast+.05 || v.film && white>.01f;
        if (buffer==null) buffer=new MappableRingBuffer(()->"Nova hollow",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_MAP_WRITE,2*STEP);
        else buffer.rotate();
        // Nobody stands in full light in a dark world.
        float dim=1-.50f*dark;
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
                put(out,v.light.x*dim,v.light.y*dim,v.light.z*dim,shot);
                put(out,at,scene.blue(t,at));
                put(out,at,scene.red(t,at));
                float radius=scene.core(t,at);
                put(out,at,radius);
                scene.ready(face);
                double flown=shot<=0?0:(at.x-face.x)*scene.way.x+(at.z-face.z)*scene.way.z;
                if (blown>0) flown=scene.range;
                scene.burst(at);
                put(out,at,blown);
                put(out,scene.charge(t),t-scene.touch,t-scene.born,scene.size);
                put(out,scene.way.x,scene.way.y,scene.way.z,floor);
                put(out,self*v.here,reach,over || v.film && scene.unseen(v.mode,t)?0:v.victim*v.here,v.here);
                if (v.sun==null) put(out,0,0,0,0);
                else put(out,v.place,v.sun.x*dim,v.sun.y*dim,v.sun.z*dim);
                put(out,face,number);
                put(out,scene.level,flown,shot<=0?0:1-gone,scene.size*Math.clamp(scene.range/7,1.8,4.2));
                put(out,v.ground.x,v.ground.y,v.ground.z,scene.gone(t));
                put(out,dark,white,v.film?1:0,v.flashes?1:0);
                put(out,scene.from.y,v.inside?1:0,v.sun==null?0:1,burning);
                scene.merge(at);
                put(out,at,scene.born-t);
                head.transformDirection(face.set(0,0,1)).normalize();
                for (int s=-1;s<=1;s+=2) {
                    head.transformPosition(at.set(2*s,3.55f,4.2f));
                    double x=v.eye.x-at.x,y=v.eye.y-at.y,z=v.eye.z-at.z,turned=(x*face.x+y*face.y+z*face.z)/Math.max(1e-4,Math.sqrt(x*x+y*y+z*z));
                    put(out,at,v.inside?0:self*Math.clamp(turned*2.2-.25,0.,1.));
                }
                put(out,film,Math.sin(orbit),Math.cos(orbit),HollowScene.border(film));
                put(out,scene.aside,scene.far,v.blood?1:0,v.shake);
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
    private static void put(ByteBuffer out,Vector3f p,double w) { put(out,p.x,p.y,p.z,w); }
    private static void put(ByteBuffer out,double a,double b,double c,double d) { out.putFloat((float)a).putFloat((float)b).putFloat((float)c).putFloat((float)d); }
    private static GpuSampler nearest() { return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST); }
    private void begin(RenderPass pass,RenderPipeline pipeline,int copy) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
        pass.setUniform("Hollow",buffer.currentBuffer().slice(copy*STEP,BYTES));
    }

    /** Into the world as it is. */
    void draw(GpuTextureView color,GpuTextureView depth) {
        if (!ready || sky) return;
        var device=RenderSystem.getDevice();
        if (night || lit || burnt) try (var pass=device.createCommandEncoder().createRenderPass(()->"Nova hollow light",color,Optional.empty())) {
            if (lit) {
                begin(pass,LIGHT,MAIN);
                pass.setUniform("WorldDepth",depth,nearest());
                pass.draw(3,1,0,0);
            }
            if (night) {
                begin(pass,NIGHT,MAIN);
                pass.draw(3,1,0,0);
            }
            if (burnt) {
                begin(pass,SCAR,MAIN);
                pass.setUniform("WorldDepth",depth,nearest());
                pass.draw(3,1,0,0);
            }
        }
        try (var pass=device.createCommandEncoder().createRenderPass(()->"Nova hollow",color,Optional.empty(),depth,OptionalDouble.empty())) {
            // The shadows lie on the ground before anybody stands there.
            begin(pass,AIR,MAIN);
            EffectQuads.draw(pass,6*SHADOWS);
            players(pass,MAIN);
            if (rocky) {
                begin(pass,STONES,MAIN);
                EffectQuads.draw(pass,6*6*ROCKS);
            }
        }
        // The balls ask for themselves what is before them.
        try (var pass=device.createCommandEncoder().createRenderPass(()->"Nova hollow balls",color,Optional.empty())) {
            begin(pass,BALLS,MAIN);
            pass.setUniform("WorldDepth",depth,nearest());
            EffectQuads.draw(pass,6*4);
        }
        try (var pass=device.createCommandEncoder().createRenderPass(()->"Nova hollow light",color,Optional.empty(),depth,OptionalDouble.empty())) {
            begin(pass,AIR,MAIN);
            // The star in the hand comes later, over the smoke.
            EffectQuads.draw(pass,SHADOWS,smoky?EYES:QUADS-SHADOWS);
        }
    }
    /** Over the finished picture. */
    void cover(GpuTextureView color,GpuTextureView depth) {
        if (!ready || !screened) return;
        var device=RenderSystem.getDevice();
        if (sky) {
            // Nothing of the world is left in it.
            try (var pass=device.createCommandEncoder().createRenderPass(()->"Nova hollow sky",color,Optional.empty())) {
                begin(pass,DROP,MAIN);
                pass.draw(3,1,0,0);
            }
            return;
        }
        var source=color.texture();
        int width=color.getWidth(0),height=color.getHeight(0);
        if (copy!=null && (copy.getWidth(0)!=width || copy.getHeight(0)!=height)) drop();
        if (copy==null) {
            copy=device.createTexture("Nova hollow picture",GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_TEXTURE_BINDING,source.getFormat(),width,height,1,1);
            copied=device.createTextureView(copy);
        }
        device.createCommandEncoder().copyTextureToTexture(source,copy,0,0,0,0,0,width,height);
        try (var pass=device.createCommandEncoder().createRenderPass(()->"Nova hollow space",color,Optional.empty())) {
            begin(pass,SCREEN,MAIN);
            pass.setUniform("Picture",copied,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("WorldDepth",depth,nearest());
            pass.draw(3,1,0,0);
        }
        if (smoky) try (var pass=device.createCommandEncoder().createRenderPass(()->"Nova hollow star",color,Optional.empty(),depth,OptionalDouble.empty())) {
            begin(pass,AIR,MAIN);
            EffectQuads.draw(pass,SHADOWS+EYES,STAR);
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
        for (int i=0;i<5*HollowScene.ACTORS;i++) {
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
