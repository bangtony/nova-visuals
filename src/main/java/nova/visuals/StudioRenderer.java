package nova.visuals;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.joml.Vector4fc;

/**
 * The scene of the Studio page: your own model in a lit room, with every cosmetic drawn by the code that draws it
 * in the world. The scene is larger than the stage and is averaged down, that keeps the edges smooth.
 */
public final class StudioRenderer {
    public static final RenderPipeline ROOM=RenderPipeline.builder()
            .withLocation(id("pipeline/studio"))
            .withVertexShader("core/screenquad").withFragmentShader(id("core/studio"))
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("Mirror",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("Back",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            // It leaves the depth of the wall, the floor stays infinitely far.
            .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS,true))
            .withColorTargetState(new ColorTargetState(Optional.empty(),GpuFormat.RGBA8_UNORM,ColorTargetState.WRITE_ALL))
            .withCull(false).build();
    public static final RenderPipeline AVATAR=RenderPipeline.builder()
            .withLocation(id("pipeline/studio_avatar"))
            .withVertexShader(id("core/studio_avatar")).withFragmentShader(id("core/studio_avatar"))
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("Skin",UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false).build();
    public static final RenderPipeline STARS=RenderPipeline.builder()
            .withLocation(id("pipeline/studio_stars"))
            .withVertexShader(id("core/studio_stars")).withFragmentShader(id("core/studio_stars"))
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
            .withCull(false).build();
    /** Dims what is already in the picture. */
    public static final RenderPipeline FADE=RenderPipeline.builder()
            .withLocation(id("pipeline/studio_fade"))
            .withVertexShader("core/screenquad").withFragmentShader(id("core/studio_fade"))
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(new BlendFunction(BlendFactor.ZERO,BlendFactor.SRC_ALPHA)))
            .withCull(false).build();
    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("nova_visuals",path); }

    /** The limbs, in radians. Forwards and outwards are positive. */
    static final class Pose {
        float rightArm,rightOut,leftArm,leftOut,rightLeg,leftLeg,headYaw,headPitch,lean,height;
        /** How far the arms are turned around their own height after they were lifted. Only the emotes do that, see EmoteStage. */
        float rightTurn,leftTurn;
    }

    private static final int BODY=6*6*6*2,STAR_COUNT=180;
    /** The scene has at most this many pixels, however large the window is. */
    private static final double LIMIT=4_200_000;
    private static final long KEEP=8_000_000_000L;
    private static final float NEAR=.05f;
    private static final Optional<Vector4fc> TRANSPARENT=Optional.of(new Vector4f(0,0,0,0));

    private static final int FRONT=0,FLOOR=1,WALL=2,WALL_FLOOR=3;

    /** One look at the stage. A mirror shows it from an eye of its own, which stands behind the glass. */
    private static final class Look {
        final Matrix4f room=new Matrix4f(),player=new Matrix4f(),projection=new Matrix4f();
        final Vector3f eye=new Vector3f(),away=new Vector3f(),ground=new Vector3f(),feet=new Vector3f();
        void set(Matrix4f camera,Matrix4f reflection,float turn,float hop) {
            room.set(camera).mul(reflection);
            player.set(room).rotateY(turn);
            eye.negate(away);
            eye.rotateY(-turn,ground).negate();
            feet.set(ground).add(0,hop,0);
        }
    }
    private final Look[] looks={new Look(),new Look(),new Look(),new Look()};

    private static StudioRenderer scene;
    /** What was drawn last, or null. */
    static TextureSetup picture() { return scene==null?null:scene.texture; }
    private final int width,height;
    private final TextureTarget target,mirror,back;
    private final TextureSetup texture;
    private final Matrix4f camera=new Matrix4f(),lens=new Matrix4f(),reflection=new Matrix4f(),room=new Matrix4f(),limbs=new Matrix4f(),
            night=new Matrix4f(),blade=new Matrix4f(),hand=new Matrix4f(),identity=new Matrix4f(),flight=new Matrix4f();
    private final Vector4f accent=new Vector4f();
    private final Vector3f normal=new Vector3f(),zero=new Vector3f(),contact=new Vector3f();
    private int stars;
    private double seconds;
    /** The glow of the wings in front and in both mirrors. */
    private final WingHalo[] halos={new WingHalo(),new WingHalo(),new WingHalo()};
    private final Vector4f tone=new Vector4f(),dim=new Vector4f();
    private final PlayerAuras auras=new PlayerAuras();
    private final JumpPulseRenderer pulses=new JumpPulseRenderer();
    private PlayerTrails.Studio trail;
    private final Vector3f[] seen=new Vector3f[looks.length];
    private Studio studio;
    private long lastUse;

    private StudioRenderer(int width,int height) {
        this.width=width;
        this.height=height;
        target=new TextureTarget("Nova studio",width,height,GpuFormat.RGBA8_UNORM,GpuFormat.D32_FLOAT);
        mirror=new TextureTarget("Nova studio floor",width,height,GpuFormat.RGBA8_UNORM,GpuFormat.D32_FLOAT);
        back=new TextureTarget("Nova studio wall",width,height,GpuFormat.RGBA8_UNORM,GpuFormat.D32_FLOAT);
        texture=TextureSetup.singleTexture(target.getColorTextureView(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
    }

    /**
     * Puts the stage on the page. The scene itself is drawn before the GUI of this frame. The frame can be smaller than
     * the stage: it shows the part of the scene with its proportions. Above its top it goes on for "over" pixels,
     * the header of the page cuts that off.
     */
    static void submit(GuiGraphicsExtractor g,Studio studio,int alpha,PageMotion.Shell shell,
                       double x,double y,double width,double height,double radius,double over) {
        if(alpha<=0) return;
        var pose=new Matrix3x2f(g.pose());
        var window=Minecraft.getInstance().getWindow();
        double unit=window.getGuiScale();
        double w=Studio.W*pose.m00()*unit,h=Studio.H*pose.m11()*unit;
        double detail=Math.min(2,Math.sqrt(LIMIT/(w*h)));
        int tw=Math.max(16,(int)Math.round(w*detail)),th=Math.max(16,(int)Math.round(h*detail));
        if(scene!=null && (scene.width!=tw || scene.height!=th)) release();
        if(scene==null) scene=new StudioRenderer(tw,th);
        scene.studio=studio;
        show(g,scene.texture,alpha,shell,x,y,width,height,radius,over);
    }
    /** A finished scene in the frame of the stage. Both pages of the Studio use it. */
    static void show(GuiGraphicsExtractor g,TextureSetup texture,int alpha,PageMotion.Shell shell,
                     double x,double y,double width,double height,double radius,double over) {
        var pose=new Matrix3x2f(g.pose());
        var window=Minecraft.getInstance().getWindow();
        double unit=window.getGuiScale();
        // The first pixel below the line of the header, see menu_glass.fsh.
        double zoom=shell.zoom(),place=pose.m21()*unit,scale=pose.m11()*unit;
        double line=Math.max(1,window.getHeight()/1080);
        double header=(Math.floor((shell.y()+Studio.Y*zoom)*scale+place+.5127)+line-place)/scale;
        x=shell.x()+x*zoom;
        y=shell.y()+y*zoom;
        width*=zoom;
        height*=zoom;
        double start=y-over*zoom,top=Math.max(start,header),bottom=y+height;
        if(bottom<=top) return;
        // A flat frame shows the middle of the player, and a narrow one as well.
        double part=Math.min(1,height*Studio.W/(width*Studio.H)),from=(1-part)*.42,across=Math.min(1,width*Studio.H/(height*Studio.W));
        Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addGuiElement(new View(texture,
                new ScreenRectangle((int)Math.floor(x),(int)Math.floor(top),(int)Math.ceil(width)+1,(int)Math.ceil(bottom-top)+1).transformMaxBounds(pose),
                pose,alpha,(float)x,(float)(x+width),(float)top,(float)bottom,
                (float)(from+(top-y)/height*part),(float)(from+part),(float)across,
                (int)Math.round(255*(top-start)/(bottom-start)),Math.min(255,(int)(1020*radius*zoom/width))));
    }
    /** Red and green run across the frame, blue is its radius, see studio_view.fsh. */
    private record View(TextureSetup textureSetup,ScreenRectangle bounds,Matrix3x2f pose,int alpha,
                        float left,float right,float top,float bottom,float from,float to,float across,int cut,int curve) implements GuiElementRenderState {
        @Override public RenderPipeline pipeline() { return TrackerPipelines.studio; }
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public void buildVertices(VertexConsumer out) {
            vertex(out,0,0);
            vertex(out,0,1);
            vertex(out,1,1);
            vertex(out,1,0);
        }
        private void vertex(VertexConsumer out,int side,int down) {
            out.addVertexWith2DPose(pose,side==0?left:right,down==0?top:bottom).setUv(.5f+(side-.5f)*across,1-(down==0?from:to))
               .setColor(alpha<<24|side*255<<16|(down==0?cut:255)<<8|curve);
        }
    }

    static void renderPending() {
        if(scene==null) return;
        if(scene.studio==null) {
            if(System.nanoTime()-scene.lastUse>KEEP) release();
            return;
        }
        var studio=scene.studio;
        scene.studio=null;
        scene.lastUse=System.nanoTime();
        scene.render(studio);
    }
    static void release() {
        CapeRenderer.rest();
        if(scene==null) return;
        if(scene.trail!=null) scene.trail.close();
        scene.pulses.releasePreview();
        scene.target.destroyBuffers();
        scene.mirror.destroyBuffers();
        scene.back.destroyBuffers();
        for(var halo:scene.halos) halo.close();
        scene=null;
        WingRenderer.trim();
    }

    private static void rgb(Vector4f out,int color,float alpha) {
        out.set((color>>16&255)/255f,(color>>8&255)/255f,(color&255)/255f,alpha);
    }

    private void render(Studio s) {
        var mc=Minecraft.getInstance();
        PlayerSkin skin=Lobby.mine(mc);
        camera.rotationX((float)s.pitch());
        float turn=(float)s.turn(),hop=(float)s.hop();
        look(s,turn,hop);
        var pose=s.limbs;
        boolean slim=skin.model()==PlayerModelType.SLIM;

        rgb(accent,StudioPanel.swatch(1,s.time()),(float)s.light());
        rgb(tone,StudioPanel.swatch(0,s.time()),1);
        float inWall=StudioPanel.Param.WALL.part(),inFloor=StudioPanel.Param.FLOOR.part();
        stars=Math.round(STAR_COUNT*StudioPanel.Param.STARS.part());
        seconds=s.passed();
        boolean aura=s.shows(Studio.AURAS) && Auras.Param.OPACITY.value>0;
        float glow=aura?Auras.Param.LIGHT.value*.01f*Auras.Param.OPACITY.value*.01f:0;
        int first=Auras.light(Auras.style,0);
        limbs.set(pose.rightArm,pose.rightOut,pose.leftArm,pose.leftOut,
                  pose.rightLeg,pose.leftLeg,pose.headYaw,pose.headPitch,
                  pose.lean,slim?1:0,hop,0,
                  (first>>16&255)/255f,(first>>8&255)/255f,(first&255)/255f,glow*.55f);
        float center=(float)s.roomZ(),radius=(float)s.roomRadius(),side=(float)s.roomX(),yaw=(float)s.yaw(),share=(float)s.mirrorShare();
        double mirrored=s.mirrorTurn(),behind=-2*s.mirrorDistance();
        inWall*=share;
        lens.set(camera).m30(side).m31(yaw).m32(share);
        room.zero().m00((float)s.flow()).m01(hop).m02(turn).m03((float)(behind*Math.sin(mirrored)))
            .m10(center).m11(radius).m12((float)(behind*Math.cos(mirrored))).m13(StudioPanel.Param.BRIGHTNESS.part())
            .m20(tone.x).m21(tone.y).m22(tone.z).m23(StudioPanel.Param.CLOUDS.part())
            .m30(StudioPanel.Param.EDGE.part()).m31(StudioPanel.Param.WALL.part()).m32(inFloor);
        night.zero().m00((float)s.flow()).m01((float)s.roomSize()).m02(2f/Studio.W).m03(2f/Studio.H)
             .m10((float)s.travelX()).m11((float)s.travelZ()).m12(center).m13(radius)
             .m20(StudioPanel.Param.STAR_SIZE.part()).m21(tone.x).m22(tone.y).m23(tone.z)
             .m30(yaw).m31(side);

        boolean trails=s.shows(Studio.TRAILS) && Trails.Param.OPACITY.get()>0;
        // Around a standing player the trail flies by itself.
        flight.m30((float)((1-s.walking())*(1-s.free())));
        if(trails) {
            if(trail==null) trail=new PlayerTrails.Studio();
            for(int i=0;i<seen.length;i++) seen[i]=looks[i].ground;
            trail.prepare(s,seen);
        }
        boolean wings=s.shows(Studio.WINGS) && WingRenderer.preparePreview(),knife=s.shows(Studio.HANDS) && Hands.prepare(Hands.style==0),capes=s.shows(Studio.CAPES) && CapeRenderer.logoReady();
        if(capes) CapeRenderer.tick(seconds,turn,hop,s.ahead(),s.aside(),pose);
        if(wings) {
            WingRenderer.tick(seconds,Wings.style);
            for(int i=0;i<halos.length;i++)
                if(i==FRONT || (i==WALL?inWall:inFloor)>0) WingRenderer.previewHalo(halos[i],upper(blade,looks[i].player,looks[i].feet,pose),zero,Wings.style,true);
        }
        EffectQuads.prepare(6*2048);
        var skinView=mc.getTextureManager().getTexture(skin.body().texturePath()).getTextureView();
        var encoder=RenderSystem.getDevice().createCommandEncoder();
        boolean pulse=s.shows(Studio.JUMP_PULSE) && JumpPulse.Param.OPACITY.value>0;

        try(var pass=encoder.createRenderPass(()->"Nova studio floor",mirror.getColorTextureView(),TRANSPARENT,
                mirror.getDepthTextureView(),OptionalDouble.of(0.))) {
            if(inFloor>0) draw(pass,FLOOR,s,skinView,wings,false,false,trails,aura,capes);
        }
        try(var pass=encoder.createRenderPass(()->"Nova studio wall",back.getColorTextureView(),TRANSPARENT,
                back.getDepthTextureView(),OptionalDouble.of(0.))) {
            if(inWall>0) {
                standing(pass,WALL_FLOOR,s,skinView,wings,trails,aura,capes,inFloor);
                draw(pass,WALL,s,skinView,wings,false,pulse,trails,aura,capes);
            }
        }
        try(var pass=encoder.createRenderPass(()->"Nova studio",target.getColorTextureView(),Optional.empty(),
                target.getDepthTextureView(),OptionalDouble.of(0.))) {
            var uniforms=RenderSystem.getDynamicUniforms();
            var linear=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            pass.setUniform("Projection",uniforms.writeTransform(looks[FRONT].projection).slice(0,64));
            pass.setPipeline(RenderSystem.getCompiledPipeline(ROOM));
            pass.setUniform("DynamicTransforms",uniforms.writeTransform(lens,accent,looks[FRONT].eye,room));
            pass.setUniform("Mirror",mirror.getColorTextureView(),linear);
            pass.setUniform("Back",back.getColorTextureView(),linear);
            pass.draw(3,1,0,0);
            draw(pass,FRONT,s,skinView,wings,knife,pulse,trails,aura,capes);
        }
        if(trails) trail.finish();
    }

    /** The wall shows the floor as well, and in it once more the player who stands on it. */
    private void standing(RenderPass pass,int index,Studio s,com.mojang.renderpearl.api.textures.GpuTextureView skin,
                          boolean wings,boolean trails,boolean aura,boolean capes,float share) {
        if(share<=0) return;
        int count=stars;
        stars=0;
        draw(pass,index,s,skin,wings,false,false,trails,aura,capes);
        stars=count;
        pass.setPipeline(RenderSystem.getCompiledPipeline(FADE));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(identity,
                dim.set(0,0,0,share*(1-.12f*(float)s.light())),zero,identity));
        pass.draw(3,1,0,0);
    }

    /** Places the eye and its reflections. */
    private void look(Studio s,float turn,float hop) {
        float f=(float)Studio.LENS,wall=(float)(s.roomRadius()-s.roomZ());
        for(var each:looks) each.projection.zero().m00(f*Studio.H/Studio.W).m11(f)
                .m20(-(float)s.shiftX()).m21(-(float)s.shiftY()).m23(-1).m32(NEAR);
        var eye=looks[FRONT].eye.set((float)s.eyeX(),(float)s.eyeY(),(float)s.eyeZ());
        looks[FRONT].set(camera,reflection.identity(),turn,hop);

        // The depth of the floor picture ends at the wall, so nothing behind the wall gets into it.
        var floor=looks[FLOOR];
        floor.eye.set(eye.x,-eye.y,eye.z);
        floor.set(camera,reflection.identity().scale(1,-1,1),turn,hop);
        camera.transformDirection(normal.set(0,0,1));
        plane(floor.projection,normal,eye.z+wall,NEAR/(eye.z+wall),0);

        var look=looks[WALL];
        float x=(float)Math.sin(s.mirrorTurn()),z=(float)Math.cos(s.mirrorTurn()),away=eye.x*x+eye.z*z+(float)s.mirrorDistance();
        look.eye.set(eye.x-2*away*x,eye.y,eye.z-2*away*z);
        reflection.identity().m00(1-2*x*x).m20(-2*x*z).m02(-2*x*z).m22(1-2*z*z);
        look.set(camera,reflection,turn,hop);
        // What has come through the wall must not stand in front of the glass.
        camera.transformDirection(normal.set(x,0,z));
        plane(look.projection,normal,away,.6f,-1);
        var under=looks[WALL_FLOOR];
        under.projection.set(look.projection);
        under.eye.set(look.eye.x,-look.eye.y,look.eye.z);
        under.set(camera,reflection.scale(1,-1,1),turn,hop);
    }
    /** Depth that grows towards the viewer in front of a plane: 0 on it, or 1 when only the space behind it counts. */
    private static void plane(Matrix4f projection,Vector3f n,float away,float scale,float w) {
        projection.m02(scale*n.x).m12(scale*n.y).m22(scale*n.z+w).m32(scale*away);
    }

    private void draw(RenderPass pass,int index,Studio s,com.mojang.renderpearl.api.textures.GpuTextureView skin,
                      boolean wings,boolean knife,boolean pulse,boolean trails,boolean aura,boolean capes) {
        var look=looks[index];
        var uniforms=RenderSystem.getDynamicUniforms();
        pass.setUniform("Projection",uniforms.writeTransform(look.projection).slice(0,64));
        if(wings && index<halos.length) halos[index].draw(pass);
        avatar(pass,look.player,look.feet,skin);
        if(knife) knife(pass,look.player,look.feet,s.limbs,limbs.m21()>0);
        if(capes) CapeRenderer.preview(pass,upper(blade,look.player,look.feet,s.limbs),zero);
        if(wings) WingRenderer.preview(pass,upper(blade,look.player,look.feet,s.limbs),zero,Wings.style);
        if(stars>0) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(STARS));
            pass.setUniform("DynamicTransforms",uniforms.writeTransform(look.room,accent,look.away,night));
            EffectQuads.draw(pass,6*stars);
        }
        // A wave stays where it began.
        if(pulse) for(int i=0;i<Studio.JUMPS;i++)
            pulses.studio(pass,look.player,contact.set(look.ground).add((float)s.contactSide(i),0,(float)s.contactAhead(i)),s.sinceContact(i));
        if(trails) {
            pass.setUniform("DynamicTransforms",uniforms.writeTransform(look.player,accent,zero,flight));
            trail.draw(pass,index);
        }
        if(aura) auras.drawStyle(pass,Auras.style,(float)s.auraPhase(),look.player,look.feet);
    }
    private void avatar(RenderPass pass,Matrix4f view,Vector3f offset,com.mojang.renderpearl.api.textures.GpuTextureView skin) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(AVATAR));
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(view,accent,offset,limbs));
        pass.setUniform("Skin",skin,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        EffectQuads.draw(pass,BODY);
    }
    /** The upper body leans, and what is fastened to it as well. */
    static Matrix4f upper(Matrix4f out,Matrix4f view,Vector3f offset,Pose pose) {
        return out.set(view).translate(offset).translate(0,.75f,0).rotateX(pose.lean).translate(0,-.75f,0);
    }
    private void knife(RenderPass pass,Matrix4f view,Vector3f offset,Pose pose,boolean slim) {
        int i=Hands.style;
        upper(hand,view,offset,pose);
        // The right hand of the model is on the side of negative x.
        hand.translate(-(slim?5.5f:6f)/16,22/16f,0).rotateZ(-pose.rightOut).rotateX(-pose.rightArm)
            .translate(0,-8.8f/16,.6f/16);
        // The grip lies in the fist, the blade looks forwards. The karambit is a claw, it curves down.
        hand.rotateX(.34f).rotateY((float)Math.PI/2).rotateX(i==0?(float)Math.PI:0).scale(2.4f*HandsPanel.knifeScale())
            .rotateZ(KnifeGallery.spinAngle(i))
            .translate(i==0?-.025f:-.010f,0,0);
        Hands.draw(pass,hand,i,true);
    }
}
