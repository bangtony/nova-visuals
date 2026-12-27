package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Future;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

/** Draws one scene: both players, the gun, the cubes of the head, the blood, the smoke, and the flash on the blocks around. */
final class ExecutionStage {
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("nova_visuals",name); }
    private static RenderPipeline.Builder pipeline(String name,String... pictures) {
        var layout=BindGroupLayout.builder().withUniform("Execution",UniformType.UNIFORM_BUFFER);
        for (var picture:pictures) layout.withUniform(picture,UniformType.COMBINED_IMAGE_SAMPLER);
        return RenderPipeline.builder().withLocation(id("pipeline/"+name)).withVertexShader(id("core/"+name)).withFragmentShader(id("core/"+name))
                .withBindGroupLayout(layout.build()).withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withCull(false);
    }
    private static final DepthStencilState SOLID=new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true),SEEN=new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false);
    private static final ColorTargetState OVER=new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA);
    static final RenderPipeline BODY=pipeline("execution_body","Skin")
                .withVertexBinding(0,VertexFormat.builder(0).addAttribute("Position",GpuFormat.RGB32_FLOAT).addAttribute("Uv",GpuFormat.RG32_FLOAT)
                        .addAttribute("Turned",GpuFormat.RGBA32_FLOAT).build())
                .withDepthStencilState(SOLID).withColorTargetState(ColorTargetState.DEFAULT).build(),
            GUN=pipeline("execution_gun","Color","Detail")
                .withVertexBinding(0,VertexFormat.builder(0).addAttribute("Position",GpuFormat.RGB32_FLOAT).addAttribute("Uv",GpuFormat.RG32_FLOAT)
                        .addAttribute("Turned",GpuFormat.RGBA32_FLOAT).build())
                .withDepthStencilState(SOLID).withColorTargetState(ColorTargetState.DEFAULT).build(),
            BITS=pipeline("execution_bits","Skin","Flight").withDepthStencilState(SOLID).withColorTargetState(ColorTargetState.DEFAULT).build(),
            BLOOD=pipeline("execution_blood","Flight").withDepthStencilState(SEEN).withColorTargetState(OVER).build(),
            AIR=pipeline("execution_air").withDepthStencilState(SEEN).withColorTargetState(OVER).build(),
            LIGHT=pipeline("execution_light","WorldDepth").withColorTargetState(new ColorTargetState(new BlendFunction(BlendFactor.DST_COLOR,BlendFactor.ONE))).build();
    /** Over everything, so it asks nobody for the depth. */
    static final RenderPipeline SCREEN=pipeline("execution_screen").withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS,false)).withColorTargetState(OVER).build();
    /** Under a shader pack: the blood on players that the pack has drawn, and what their skins tell about its light. */
    private static final VertexFormat CORNER=VertexFormat.builder(0).addAttribute("Position",GpuFormat.RGB32_FLOAT).addAttribute("Uv",GpuFormat.RG32_FLOAT).addAttribute("Turned",GpuFormat.RGBA32_FLOAT).build();
    static final RenderPipeline STAIN=pipeline("execution_body","Skin").withLocation(id("pipeline/execution_stain")).withShaderDefine("PACK").withVertexBinding(0,CORNER)
                .withDepthStencilState(SEEN).withColorTargetState(new ColorTargetState(new BlendFunction(BlendFactor.DST_COLOR,BlendFactor.SRC_COLOR))).build(),
            MEASURE=pipeline("execution_measure","Skin","Scene","WorldDepth").withVertexShader(id("core/execution_body")).withVertexBinding(0,CORNER)
                .withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.RGBA16_FLOAT,ColorTargetState.WRITE_ALL)).build(),
            LEVEL=pipeline("execution_level","Skin").withVertexShader(id("core/weather_screen")).withColorTargetState(new ColorTargetState(Optional.of(
                new BlendFunction(BlendFactor.SRC_ALPHA,BlendFactor.ONE_MINUS_SRC_ALPHA,BlendFactor.ZERO,BlendFactor.ONE)),GpuFormat.RGBA32_FLOAT,ColorTargetState.WRITE_ALL)).build();
    static final List<RenderPipeline> ALL=List.of(BODY,GUN,BITS,BLOOD,AIR,LIGHT,SCREEN,STAIN,MEASURE,LEVEL);

    // ---- What somebody wears ----
    static final EquipmentSlot[] WORN={EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};
    /** The skin and the materials of the armor, null where there is none. */
    record Dress(PlayerSkin skin,String[] armor) {
        boolean slim() { return skin.model()==PlayerModelType.SLIM; }
        boolean wears(int slot) { return armor[slot]!=null; }
    }
    static String[] armor(LivingEntity entity) {
        var out=new String[WORN.length];
        for (int i=0;i<out.length;i++) {
            var worn=entity.getItemBySlot(WORN[i]).get(DataComponents.EQUIPPABLE);
            if (worn!=null && worn.slot()==WORN[i] && worn.assetId().isPresent()) out[i]=worn.assetId().get().identifier().getPath();
        }
        return out;
    }
    private static Identifier picture(String material,int slot) {
        return Identifier.withDefaultNamespace("textures/entity/equipment/humanoid"+(slot==2?"_leggings/":"/")+material+".png");
    }

    // ---- The model ----
    /** Repeated in the shaders. */
    private static final int KILLER=0,VICTIM=1,ARMOR=2,LEATHER=5;
    /** The skin and four pieces of armor for each of both, and the holster. */
    private static final int SECTIONS=11,FLOATS=9;
    /** One part of a player: its size, its middle, its place in the picture of the skin. */
    private static final class Model {
        private float[] data=new float[4*FLOATS*400];
        private int at,quads;
        final int[] first=new int[SECTIONS+1];
        /** The pictures of the armor that really exist. */
        final Identifier[] worn=new Identifier[10];

        Model(boolean slimKiller,boolean slimVictim) {
            int section=0;
            for (int who=0;who<2;who++) {
                boolean slim=who==0?slimKiller:slimVictim;
                first[section++]=quads;
                for (int layer=0;layer<2;layer++) for (int part=0;part<6;part++) limb(who,part,layer==1,slim,-1);
                for (int slot=0;slot<4;slot++) {
                    first[section++]=quads;
                    for (int part=0;part<6;part++) if ((MASK[slot]>>part&1)!=0) limb(who,part,false,false,slot);
                }
            }
            first[section++]=quads;
            holster();
            first[section]=quads;
            data=java.util.Arrays.copyOf(data,at);
        }
        /** The parts that each piece of armor covers, in the order of ExecutionScene. */
        private static final int[] MASK={1,2|4|8,2|16|32,16|32};

        private void limb(int who,int part,boolean outer,boolean slim,int slot) {
            boolean armor=slot>=0;
            float w=part==0 || part==1?8:part<4 && slim?3:4,h=part==0?8:12,d=part==0?8:4,grow=armor?slot==2?.5f:1:outer?part==0?.5f:.25f:0;
            var joint=ExecutionScene.JOINTS[part];
            float cx=part<2?0:part==2?-(4+w*.5f):part==3?4+w*.5f:part==4?-2:2,cy=part==0?28:part==1 || part<4?18:6;
            int u,v;
            if (part==0) { u=outer?32:0; v=0; }
            else if (part==1) { u=16; v=outer?32:16; }
            else if (part==2 || armor && part==3) { u=40; v=outer?32:16; }
            else if (part==3) { u=outer?48:32; v=48; }
            else if (part==4 || armor) { u=0; v=outer?32:16; }
            else { u=outer?0:16; v=48; }
            boolean mirror=armor && (part==3 || part==5);
            int bone=who==1 && slot==0?ExecutionScene.HELMET:part+(who==0?0:ExecutionScene.VICTIM),kind=(armor?ARMOR:0)+who;
            box(cx-joint[0],cy-joint[1],0,w*.5f+grow,h*.5f+grow,d*.5f+grow,bone,kind,u,v,w,h,d,armor?32:64,mirror);
        }
        /** A cuboid with the pictures of its sides laid out as in every skin. Without a picture u is the stuff. */
        private void box(float cx,float cy,float cz,float hx,float hy,float hz,int bone,int kind,float u,float v,float w,float h,float d,float tall,boolean mirror) {
            for (int face=0;face<6;face++) {
                for (int c=0;c<4;c++) {
                    float s=c==1 || c==2?1:0,t=c>=2?1:0,x=2*s-1,y=2*t-1,px,py,pz,nx=0,ny=0,nz=0,au,av,su,sv;
                    if (face==0) { px=x; py=-y; pz=1; nz=1; au=d; av=d; su=w; sv=h; }
                    else if (face==1) { px=-1; py=-y; pz=x; nx=-1; au=0; av=d; su=d; sv=h; }
                    else if (face==2) { px=1; py=-y; pz=-x; nx=1; au=w+d; av=d; su=d; sv=h; }
                    else if (face==3) { px=-x; py=-y; pz=-1; nz=-1; au=w+2*d; av=d; su=w; sv=h; }
                    else { px=x; py=face==4?1:-1; pz=y; ny=py; au=face==4?d:w+d; av=0; su=w; sv=d; }
                    if (mirror) { px=-px; nx=-nx; }
                    if (at+FLOATS>data.length) data=java.util.Arrays.copyOf(data,data.length*2);
                    data[at++]=cx+px*hx;
                    data[at++]=cy+py*hy;
                    data[at++]=cz+pz*hz;
                    data[at++]=tall>0?(u+au+.015f+(su-.03f)*s)/64:u;
                    data[at++]=tall>0?(v+av+.015f+(sv-.03f)*t)/tall:0;
                    data[at++]=nx;
                    data[at++]=ny;
                    data[at++]=nz;
                    data[at++]=bone+32*kind;
                }
                quads++;
            }
        }
        private void holster() {
            // The holster on the right leg.
            box(-2.9f,-1.6f,0,.75f,2.6f,1.25f,ExecutionScene.LEG_R,LEATHER,0,0,0,0,0,0,false);
            box(.0f,.35f,0,2.3f,.45f,2.28f,ExecutionScene.LEG_R,LEATHER,0,0,0,0,0,0,false);
        }
    }

    // ---- One scene on the graphics card ----
    private static final int VECTORS=4+12+60+1,BYTES=16*VECTORS,STEP=(BYTES+255)/256*256;
    /** The squares of one torn piece, nine on each side. */
    private static final int PUFFS=308,PIECE=54;
    /** What changes from picture to picture. */
    static final class View {
        final Matrix4f clip=new Matrix4f();
        final Vector3f eye=new Vector3f(),right=new Vector3f(),up=new Vector3f(),light=new Vector3f(1,1,1);
        /** Actor is how much of the killer is there. */
        float smoke=1,left=1,body=1,actor=1;
        /** How much is left of the blood on the screen, how many drops there are, and how much wider than high it is. */
        float splash,wide=1.78f;
        int drops;
        int gun;
        boolean blood=true,inside;
        /** On the arena of the Studio: from the scene to the picture of the shadows, and where the light comes from. Null in the world. */
        Matrix4f shade;
        Vector3f sun;
        /** In the Studio: which of its places it is, from 1. */
        int place=1;
    }
    private final Dress killer,victim;
    private final Future<Model> making;
    private Model model;
    private GpuBuffer mesh;
    private MappableRingBuffer buffer;
    private GpuTexture flight;
    private GpuTextureView flightView;
    private final GpuTextureView[] pictures=new GpuTextureView[10];
    private final Identifier[] names=new Identifier[10];
    private final Matrix4f[] parts=new Matrix4f[ExecutionScene.PARTS];
    private float since,flash,splash,armed;
    private int drops;
    private final float number=(float)Math.random();
    private boolean ready,inside,both,blood;

    ExecutionStage(Dress killer,Dress victim) {
        this.killer=killer;
        this.victim=victim;
        boolean a=killer.slim(),b=victim.slim();
        var resources=Minecraft.getInstance().getResourceManager();
        // Looking into the files takes milliseconds, so it does not happen in the frame of the kill.
        making=Workers.POOL.submit(()->{
            var made=new Model(a,b);
            for (int i=0;i<8;i++) {
                int slot=i&3;
                String material=(i<4?killer:victim).armor[slot];
                if (material==null) continue;
                var picture=picture(material,slot);
                if (resources.getResource(picture).isPresent()) made.worn[i+(i<4?1:2)]=picture;
            }
            return made;
        });
        names[0]=killer.skin.body().texturePath();
        names[5]=victim.skin.body().texturePath();
    }

    /** Main thread, outside of a render pass. The flight is null until it is worked out. */
    void prepare(ExecutionScene scene,ExecutionFlight flown,double t,View v) {
        ready=false;
        Deagle.prepare(true);
        if (model==null) {
            if (!making.isDone()) return;
            model=PixelPatch.result(making);
            for (int i=0;i<10;i++) if (model.worn[i]!=null) names[i]=model.worn[i];
            var device=RenderSystem.getDevice();
            var bytes=MemoryUtil.memAlloc(4*model.data.length);
            try {
                bytes.asFloatBuffer().put(model.data);
                mesh=device.createBuffer(()->"Nova execution",GpuBuffer.USAGE_VERTEX|GpuBuffer.USAGE_COPY_DST,bytes.remaining());
                device.createCommandEncoder().writeToBuffer(mesh.slice(),bytes);
            } finally { MemoryUtil.memFree(bytes); }
        }
        if (flight==null && flown!=null && flown.pixels!=null) {
            var device=RenderSystem.getDevice();
            flight=device.createTexture("Nova execution flight",GpuTexture.USAGE_TEXTURE_BINDING|GpuTexture.USAGE_COPY_DST,GpuFormat.RGBA32_FLOAT,
                    ExecutionFlight.WIDE,ExecutionFlight.TALL,1,1);
            device.createCommandEncoder().writeToTexture(flight,flown.pixels,0,0,0,0,ExecutionFlight.WIDE,ExecutionFlight.TALL);
            MemoryUtil.memFree(flown.pixels);
            flown.pixels=null;
            flightView=device.createTextureView(flight);
        }
        EffectQuads.prepare(6*Math.max(PIECE*ExecutionFlight.VOXELS,Math.max(ExecutionFlight.DROPS+1,model.quads)));
        var textures=Minecraft.getInstance().getTextureManager();
        for (int i=0;i<names.length;i++) pictures[i]=names[i]==null?null:textures.getTexture(names[i]).getTextureView();

        scene.pose(t,flown,parts);
        since=(float)(t-ExecutionScene.SHOT);
        inside=v.inside;
        both=scene.close;
        splash=v.blood?v.splash:0;
        drops=v.drops;
        blood=v.blood;
        flash=since<0 || since>.16f?0:(float)Math.exp(-since*24)*Math.min(1,.35f+since*60);
        // Arms alone must be gone before the camera leaves them.
        float here=v.actor*ExecutionScene.smooth(0,.10,t)*(1-(v.inside?ExecutionScene.smooth(ExecutionScene.SHEATH-.06,ExecutionScene.BACK+.02,t):ExecutionScene.smooth(ExecutionScene.BACK,ExecutionScene.END,t)));
        float stain=v.blood && since>0?(float)(1-Math.exp(-since*1.5)):0;
        armed=v.actor*ExecutionScene.smooth(ExecutionScene.DRAW-.08,ExecutionScene.DRAW+.02,t)*(1-ExecutionScene.smooth(ExecutionScene.SHEATH-.03,ExecutionScene.SHEATH+.05,t));
        if (buffer==null) buffer=new MappableRingBuffer(()->"Nova execution",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_MAP_WRITE|GpuBuffer.USAGE_COPY_DST,STEP+BYTES);
        else buffer.rotate();
        var feet=new Vector3f();
        if (parts[ExecutionScene.BODY]!=null) parts[ExecutionScene.BODY].transformPosition(feet.set(0,-24,0));
        try (var mapped=buffer.currentBuffer().map(false,true)) {
            var out=mapped.data();
            long now=System.nanoTime();
            for (int copy=0;copy<(v.shade==null?1:2);copy++) {
                out.position(copy*STEP);
                (copy==0?v.clip:v.shade).get(out.position(),out);
                out.position(out.position()+64);
                put(out,v.eye.x,v.eye.y,v.eye.z,RenderSystem.getDevice().getDeviceInfo().isZZeroToOne()?1:2);
                put(out,v.right.x,v.right.y,v.right.z,flash);
                put(out,v.up.x,v.up.y,v.up.z,v.smoke);
                put(out,v.light.x,v.light.y,v.light.z,ExecutionFlight.GRAVITY);
                put(out,scene.muzzle.x,scene.muzzle.y,scene.muzzle.z,since);
                put(out,scene.aim.x,scene.aim.y,scene.aim.z,v.left);
                put(out,here,v.body,stain,armed);
                put(out,v.gun,v.blood?1:0,scene.facing,t-ExecutionScene.DASH*.72);
                float pool=v.blood && flown!=null && since>.7f?flown.pool*(float)(1-Math.exp(-(since-.7)*.62))*Math.min(1,v.left*2):0;
                put(out,scene.fall.x*scene.neckAt,flown==null?0:flown.poolY+.004,scene.fall.z*scene.neckAt,pool);
                put(out,feet.x,scene.stand.y+.012,feet.z,here*ExecutionScene.smooth(.10,ExecutionScene.DASH,t));
                float lies=ExecutionScene.smooth(.02,scene.lands,since);
                put(out,scene.fall.x*scene.middleAt*lies,.010,scene.fall.z*scene.middleAt*lies,v.body);
                put(out,scene.roll,number,splash,v.wide);
                for (var part:parts) {
                    if (part==null) for (int i=0;i<3;i++) put(out,0,0,0,0);
                    else {
                        put(out,part.m00(),part.m10(),part.m20(),part.m30());
                        put(out,part.m01(),part.m11(),part.m21(),part.m31());
                        put(out,part.m02(),part.m12(),part.m22(),part.m32());
                    }
                }
                // The shader has room for more parts than there are.
                out.position(copy*STEP+BYTES-16);
                if (v.sun==null) put(out,measures==0?1:-Math.expm1(-(now-last)*1e-9*6),0,0,0);
                else put(out,v.place,v.sun.x,v.sun.y,v.sun.z);
            }
            last=now;
        }
        light.set(v.light);
        killerHere=here;
        victimHere=v.body;
        given=false;
        ready=true;
    }
    private static void put(ByteBuffer out,double a,double b,double c,double d) { out.putFloat((float)a).putFloat((float)b).putFloat((float)c).putFloat((float)d); }

    // ---- Under a shader pack ----
    /** Whether the pack draws the players in this picture. Then it gives them its light, and they cast its shadows. */
    private boolean given;
    private float killerHere,victimHere;
    private int measures;
    private long last;
    private final Vector3f light=new Vector3f();
    private GpuTexture small,level;
    private GpuTextureView smallView,levelView;
    /** Gives both players to the pack like any others. The pose has its zero at the feet of the victim. */
    void give(PoseStack at,SubmitNodeCollector nodes,int bright,boolean shadow) {
        if (!ready) return;
        given|=!shadow;
        for (int i=0;i<10;i++) {
            if (names[i]==null || i<5 && parts[ExecutionScene.BODY]==null) continue;
            int section=i;
            nodes.submitCustomGeometry(at,RenderTypes.entityCutout(names[i]),(pose,out)->emit(pose,out,section,bright,shadow));
        }
        if (shadow && armed>.5f && names[5]!=null) nodes.submitCustomGeometry(at,RenderTypes.entityCutout(names[5]),(pose,out)->{
            block(pose,out,ExecutionScene.GUN,-2,7.4f,.1f,1.9f,.45f,bright);
            block(pose,out,ExecutionScene.GUN,-1.7f,.3f,-3.3f,.2f,.4f,bright);
        });
    }
    private final Vector3f corner=new Vector3f(),facing=new Vector3f();
    private void emit(PoseStack.Pose pose,VertexConsumer out,int section,int bright,boolean shadow) {
        var data=model.data;
        int from=model.first[section],to=model.first[section+1];
        for (int q=from;q<to;q++) {
            // From the own eyes only the arms are there, see draw. The shadow has everything.
            if (section<5 && inside && !shadow) {
                int part=section==0?(q-from)%36/6:section==2?2+(q-from)/6-1:0;
                if (part!=ExecutionScene.ARM_R && !(both && part==ExecutionScene.ARM_L)) continue;
            }
            int at=q*4*FLOATS,code=(int)(data[at+8]+.5f),bone=code%32;
            var part=parts[bone];
            if (part==null) continue;
            float shown=section<5?killerHere:victimHere;
            if (shown<=0) continue;
            part.transformDirection(facing.set(data[at+5],data[at+6],data[at+7])).normalize();
            if (shown>=.999f) {
                for (int c=0;c<4;c++) corner(pose,out,part,at,c==1 || c==2?1:0,c>=2?1:0,bright);
                continue;
            }
            // It comes and goes in squares of two pixels, the same ones as in execution_body.fsh.
            int tall=section%5==0?32:16;
            float u0=data[at+3]*32,u1=data[at+FLOATS+3]*32,v0=data[at+4]*tall,v1=data[at+3*FLOATS+4]*tall,high=.3f*Math.clamp(part.m31()*.5f,0,1);
            for (int y=(int)Math.floor(v0);y<v1;y++) for (int x=(int)Math.floor(u0);x<u1;x++) {
                if (hash(x,y,bone*17)*.7f+high>=shown) continue;
                float a=(Math.max(x,u0)-u0)/(u1-u0),b=(Math.min(x+1,u1)-u0)/(u1-u0),c=(Math.max(y,v0)-v0)/(v1-v0),d=(Math.min(y+1,v1)-v0)/(v1-v0);
                corner(pose,out,part,at,a,c,bright);
                corner(pose,out,part,at,b,c,bright);
                corner(pose,out,part,at,b,d,bright);
                corner(pose,out,part,at,a,d,bright);
            }
        }
    }
    /** A place on a face: s from its first corner to the second one, t to the last one. */
    private void corner(PoseStack.Pose pose,VertexConsumer out,Matrix4f part,int at,float s,float t,int bright) {
        var data=model.data;
        int b=at+FLOATS,d=at+3*FLOATS;
        part.transformPosition(corner.set(data[at]+(data[b]-data[at])*s+(data[d]-data[at])*t,data[at+1]+(data[b+1]-data[at+1])*s+(data[d+1]-data[at+1])*t,
                data[at+2]+(data[b+2]-data[at+2])*s+(data[d+2]-data[at+2])*t));
        out.addVertex(pose,corner).setColor(-1).setUv(data[at+3]+(data[b+3]-data[at+3])*s,data[at+4]+(data[d+4]-data[at+4])*t)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(bright).setNormal(pose,facing);
    }
    private void block(PoseStack.Pose pose,VertexConsumer out,int bone,float x0,float x1,float y0,float y1,float z,int bright) {
        var part=parts[bone];
        if (part==null) return;
        for (int face=0;face<6;face++) for (int c=0;c<4;c++) {
            float s=c==1 || c==2?1:-1,t=c>=2?1:-1,way=(face&1)==0?1:-1,x=face<2?way:s,y=face<2?s:face<4?way:t,w=face<4?t:way;
            part.transformPosition(corner.set((x0+x1)*.5f+x*(x1-x0)*.5f,(y0+y1)*.5f+y*(y1-y0)*.5f,w*z));
            part.transformDirection(facing.set(face<2?way:0,face>1 && face<4?way:0,face>3?way:0)).normalize();
            out.addVertex(pose,corner).setColor(-1).setUv(.14f,.14f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(bright).setNormal(pose,facing);
        }
    }
    private static float hash(float x,float y,float z) {
        x=part(x*.1031f);
        y=part(y*.1031f);
        z=part(z*.1031f);
        float d=x*(z+31.32f)+y*(y+31.32f)+z*(x+31.32f);
        return part((x+d+y+d)*(z+d));
    }
    private static float part(float v) { return v-(float)Math.floor(v); }
    /** The finished picture of the pack, before anything of ours is in it. The gun, the blood and the smoke get the light that the players have. */
    void measure(GpuTextureView color,GpuTextureView depth) {
        if (!given) return;
        var device=RenderSystem.getDevice();
        var encoder=device.createCommandEncoder();
        if (small==null) {
            int use=GpuTexture.USAGE_TEXTURE_BINDING|GpuTexture.USAGE_RENDER_ATTACHMENT|GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_COPY_SRC;
            small=device.createTexture("Nova execution measured",use,GpuFormat.RGBA16_FLOAT,64,36,1,1);
            level=device.createTexture("Nova execution light",use,GpuFormat.RGBA32_FLOAT,1,1,1,1);
            smallView=device.createTextureView(small);
            levelView=device.createTextureView(level);
            encoder.clearColorTexture(level,new Vector4f(light,ExecutionFlight.GRAVITY));
        }
        try (var pass=encoder.createRenderPass(()->"Nova execution measured",smallView,Optional.of(NONE))) {
            begin(pass,MEASURE);
            pass.setVertexBuffer(0,mesh.slice());
            pass.setUniform("Scene",color,nearest());
            pass.setUniform("WorldDepth",depth,nearest());
            players(pass);
        }
        try (var pass=encoder.createRenderPass(()->"Nova execution light",levelView,Optional.empty())) {
            begin(pass,LEVEL);
            pass.setUniform("Skin",smallView,nearest());
            pass.draw(3,1,0,0);
        }
        // Light, still on the graphics card.
        encoder.copyTextureToBuffer(level,buffer.currentBuffer(),64+3*16,NOTHING,0);
        measures++;
    }
    private static final Vector4f NONE=new Vector4f();
    private static final Runnable NOTHING=()->{};

    boolean flashes() { return ready && flash>.004f; }
    /** The flash on the blocks. The depth is read here, so it is not a part of the pass. */
    void light(RenderPass pass,GpuTextureView depth) {
        begin(pass,LIGHT);
        pass.setUniform("WorldDepth",depth,nearest());
        pass.draw(3,1,0,0);
    }
    private static com.mojang.renderpearl.api.textures.GpuSampler nearest() { return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST); }
    private void begin(RenderPass pass,RenderPipeline pipeline) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
        pass.setUniform("Execution",buffer.currentBuffer().slice(casting?STEP:0,BYTES));
    }
    private boolean casting;
    /** The shadows of both, of the gun and of the pieces, see SceneLight. */
    void cast(RenderPass pass) {
        if (!ready || inside) return;
        casting=true;
        begin(pass,BODY);
        pass.setVertexBuffer(0,mesh.slice());
        players(pass);
        if (Deagle.ready() && armed>0) {
            begin(pass,GUN);
            Deagle.draw(pass);
        }
        if (since>=0 && flightView!=null) {
            begin(pass,BITS);
            pass.setUniform("Skin",pictures[5],nearest());
            pass.setUniform("Flight",flightView,nearest());
            EffectQuads.draw(pass,6*PIECE*ExecutionFlight.VOXELS);
        }
        casting=false;
    }
    /** Everything that both wear. */
    private void players(RenderPass pass) {
        for (int i=0;i<10;i++) {
            boolean own=i<5;
            var picture=pictures[i];
            if (picture==null || own && parts[ExecutionScene.BODY]==null) continue;
            pass.setUniform("Skin",picture,nearest());
            int from=model.first[i],to=model.first[i+1];
            if (own && inside) {
                // From the own eyes only the arm with the gun is there, and face to face the other one, which comes right after it in both layers.
                int arms=both?12:6;
                if (i==0) {
                    EffectQuads.draw(pass,from+6*ExecutionScene.ARM_R,arms);
                    EffectQuads.draw(pass,from+36+6*ExecutionScene.ARM_R,arms);
                } else if (i==2) EffectQuads.draw(pass,from+6,arms);
                continue;
            }
            EffectQuads.draw(pass,from,to-from);
        }
    }
    void draw(RenderPass pass) {
        if (!ready) return;
        if (!given || blood && since>0) {
            begin(pass,given?STAIN:BODY);
            pass.setVertexBuffer(0,mesh.slice());
            players(pass);
        }
        if (!inside && parts[ExecutionScene.BODY]!=null && pictures[0]!=null) {
            if (given) {
                begin(pass,BODY);
                pass.setVertexBuffer(0,mesh.slice());
            }
            pass.setUniform("Skin",pictures[0],nearest());
            EffectQuads.draw(pass,model.first[10],model.first[11]-model.first[10]);
        }
        if (Deagle.ready() && (armed>0 || parts[ExecutionScene.BRASS]!=null)) {
            begin(pass,GUN);
            Deagle.draw(pass);
        }
        if (since>=0 && flightView!=null) {
            begin(pass,BITS);
            pass.setUniform("Skin",pictures[5],nearest());
            pass.setUniform("Flight",flightView,nearest());
            EffectQuads.draw(pass,6*PIECE*ExecutionFlight.VOXELS);
            if (blood) {
                begin(pass,BLOOD);
                pass.setUniform("Flight",flightView,nearest());
                EffectQuads.draw(pass,6*(ExecutionFlight.DROPS+1));
            }
        }
        begin(pass,AIR);
        EffectQuads.draw(pass,6*(since>=0?PUFFS:14));
    }
    /** The drops on the screen itself, after every scene. */
    void splash(RenderPass pass) {
        if (!ready || splash<=0 || since<=0 || since>3.7f) return;
        begin(pass,SCREEN);
        EffectQuads.draw(pass,6*drops);
    }
    void close() {
        if (mesh!=null) mesh.close();
        if (buffer!=null) buffer.close();
        if (flightView!=null) flightView.close();
        if (flight!=null) flight.close();
        if (small!=null) {
            smallView.close();
            levelView.close();
            small.close();
            level.close();
        }
        small=level=null;
        smallView=levelView=null;
        given=false;
        mesh=null;
        buffer=null;
        flightView=null;
        flight=null;
        ready=false;
    }
}
