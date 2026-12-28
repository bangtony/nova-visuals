package nova.visuals;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.player.PlayerModelType;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Draws the first page of the Studio: the lake of StudioLake, which shows everything once more, and the four cards of StudioHub with what stands on them. */
final class HubStage extends HallStage {
    private static final String[] BOTH={"Projection","DynamicTransforms"},THREE={"Projection","DynamicTransforms","Stage"},NAMED={"LAKE"},BELOW={"LAKE","MIRRORED"};
    private static final RenderPipeline SOLID_BELOW=blocks(LAKE,"solid_below",true,true,WRITES,PLAIN),GLOW_BELOW=blocks(LAKE,"glow_below",true,true,SEEN,LIGHT),
            VOXELS_BELOW=pixels(LAKE,"VOXELS","voxels_below",false,true,WRITES,PLAIN),
            WATER=plain("hall_water","lake","lake",PLAIN,WRITES,NAMED,BOTH,"Mirror"),
            CARD=plain("hall_card","hall_card","hall_card",LAID,SEEN,new String[]{"LAKE","FROSTED"},THREE,"Frost"),CARD_BELOW=plain("hall_card_below","hall_card","hall_card",LAID,SEEN,BELOW,THREE),
            CARD_CAST=plain("hall_card_cast","hall_card","hall_card",PLAIN,WRITES,new String[]{"LAKE","CAST"},THREE),
            BODY=body("hall_body","studio_avatar",NAMED),BODY_BELOW=body("hall_body_below","studio_avatar",BELOW),
            BONE=body("hall_bone","studio_bone",NAMED),BONE_BELOW=body("hall_bone_below","studio_bone",BELOW),BONE_CAST=plain("hall_bone_cast","studio_bone","scene_cast",PLAIN,WRITES,new String[0],BOTH);
    private static RenderPipeline body(String name,String shape,String[] defines) {
        return plain(name,shape,"arena_avatar",PLAIN,WRITES,defines,new String[]{"Projection","DynamicTransforms","Arena"},"Shadow","Most","Least","Skin");
    }
    static void register() {}
    private static final int PARTS=6*6*6*2,EXTRAS=CELLS-HubArt.COUNT;
    /** The way to the sun, higher than it stands in the sky, and where it stands. */
    private static final Vector3f SUN=new Vector3f(-.24f,.42f,-.88f).normalize(),DISC=new Vector3f(-.1195f,.0697f,-.9904f).normalize();
    private static final int[] TONES={0x8aa4ff,0xff5a4c,0x5fdc92,0xffb63c};

    private static final Vector3f NOWHERE=new Vector3f();
    private static HubStage scene;
    private final TextureTarget mirror;
    private final CompletableFuture<int[][]> painting=CompletableFuture.supplyAsync(HubArt::make,Workers.ART);
    private boolean painted;
    private StudioHub hub;
    /** The player stands on two cards. */
    private static final class Figure {
        final Matrix4f stand=new Matrix4f(),view=new Matrix4f(),limbs=new Matrix4f();
        final Vector3f feet=new Vector3f();
        final Vector4f ink=new Vector4f();
        /** How much of it has fallen apart. */
        float gone;
    }
    private final Figure model=new Figure(),dancer=new Figure(),foe=new Figure();
    private final HubDance dance=new HubDance();
    /** One for each part: the game compares what it gets with the last one, so it may not be the same object. */
    private final Figure[] joints=new Figure[HubDance.PARTS];
    { for (int i=0;i<joints.length;i++) joints[i]=new Figure(); }
    private final GpuBufferSlice[] bones=new GpuBufferSlice[HubDance.PARTS];
    private double danced,stepped;
    /** The time of the fight. It begins when the enemy has just come. */
    private double fight=.80,fought;
    private final CompletableFuture<int[]> foePainting=CompletableFuture.supplyAsync(HubArt::zombie,Workers.ART);
    private GpuTexture foeSkin;
    private GpuTextureView foeView;
    /** The white wings of the Studio, as they are before anybody changes them. */
    private static final Outfit.Wing WINGS=new Outfit.Wing(Wings.FEATHERED,false,0xffffff,0xffffff,0,0,92,100,70,100,0);
    private final WingRenderer.Wearer wings=new WingRenderer.Wearer();
    private final Matrix4f back_=new Matrix4f(),under=new Matrix4f();
    private double flapped,frosted;

    private HubStage(int width,int height) {
        super("Nova studio",LAKE,StudioLake.PLACE,width,height);
        // What the water shows is moved by its waves, so half of the points are enough.
        mirror=new TextureTarget("Nova studio mirror",Math.max(16,width/2),Math.max(16,height/2),GpuFormat.RGBA8_UNORM,GpuFormat.D32_FLOAT);
    }
    static void submit(GuiGraphicsExtractor g,StudioHub hub,int alpha,PageMotion.Shell shell,double x,double y,double width,double height,double radius,double over,
                       boolean light,boolean next,double circleX,double circleY,double circleR) {
        if (alpha<=0) return;
        var size=size(g.pose());
        if (scene!=null && (scene.width!=size[0] || scene.height!=size[1])) release();
        if (scene==null) scene=new HubStage(size[0],size[1]);
        scene.hub=hub;
        // As wide as the glass of the widgets has it, in points of this picture.
        scene.frosted=HudSettings.blur()*.17*size[0]/Math.max(1,Studio.W*g.pose().m00()*Minecraft.getInstance().getWindow().getGuiScale());
        scene.circle(light,next,circleX,circleY,circleR);
        StudioRenderer.show(g,scene.texture,alpha,shell,x,y,width,height,radius,over);
    }
    /** Whether the cards may come. */
    static boolean ready() { return scene!=null && scene.shown>.02; }
    static void renderPending() {
        if (scene==null) return;
        if (scene.hub==null) {
            if (System.nanoTime()-scene.lastUse>KEEP) release();
            return;
        }
        var hub=scene.hub;
        scene.hub=null;
        scene.render(hub);
    }
    static void release() {
        if (scene!=null) scene.close();
        scene=null;
    }
    @Override void close() {
        super.close();
        mirror.destroyBuffers();
        if (foeView==null) return;
        foeView.close();
        foeSkin.close();
    }

    private static float red(int rgb) { return (rgb>>16&255)/255f; }
    private static float green(int rgb) { return (rgb>>8&255)/255f; }
    private static float blue(int rgb) { return (rgb&255)/255f; }

    private void render(StudioHub s) {
        if (!painted && painting.isDone()) {
            painted=true;
            var all=painting.join();
            for (int i=0;i<all.length;i++) put(EXTRAS+i,all[i]);
        }
        if (foeView==null && foePainting.isDone()) {
            var device=RenderSystem.getDevice();
            foeSkin=device.createTexture("Nova enemy",GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_TEXTURE_BINDING,GpuFormat.RGBA8_UNORM,64,64,1,1);
            foeView=device.createTextureView(foeSkin);
            new PixelPatch(PixelPatch.pack(foePainting.join(),64,0,0,64,64),0,0,64,64).upload(foeSkin);
        }
        if (!begin(StudioHub.LENS,s.away,s.tilt,s.pan,s.at,s.center(),s.time,s.pullX,s.pullY)) return;
        float seconds=(float)(s.time%4096);
        int lead=0;
        for (int i=1;i<StudioHub.CARDS;i++) if (s.cards[i].hot>s.cards[lead].hot) lead=i;
        var first=s.cards[lead];
        // The card under the pointer lights the landing in its color.
        color.set(red(TONES[lead]),green(TONES[lead]),blue(TONES[lead]),1);
        first.model.transformPosition(way.set(0,-1.2f,1.1f));
        turned.transformPosition(way);
        more.m00((float)(1-shown)).m10(way.x).m11(way.y).m12(way.z).m13((float)((1.55+.3*Math.sin(seconds*1.9))*first.hot));
        tone.set(color.x,color.y,color.z,seconds);
        three.zero();
        states.zero();
        states.set(circleX,circleY,circleR,outside,inside,0,0,0,-1,-1,0,0,0,0,0,0);
        sun.haze.set(.62f,.270f,.215f);
        sun.shade.set(.040f,.022f,.046f);
        sun.rgb=0xffb070;
        sun.mist=.090f;
        sun.rays=.26f;
        sun.bounce=.60f;
        sun.glow=.46f;
        sun.from=.74f;
        bead(DISC,s.tilt,1.05f);
        write(SUN,-13.5f,-3.2f,-9.5f,9f,5f,5f);

        // ---- What stands on the cards ----
        var things=new ArrayList<GpuBufferSlice>();
        var panes=new GpuBufferSlice[StudioHub.CARDS];
        for (int i=0;i<panes.length;i++) {
            var c=s.cards[i];
            var item=next();
            item.model.set(c.model).scale((float)(StudioHub.HALF_W*c.wide),(float)StudioHub.HALF_H,1);
            item.shape.set(red(TONES[i]),green(TONES[i]),blue(TONES[i]),(float)c.hot);
            item.state.set((float)(StudioHub.CARD_W*.5*c.wide),StudioHub.CARD_H*.5f,1);
            item.rest.m03((float)Math.abs(c.aside)).m10((float)c.tailX).m11((float)-c.tailY).m12((float)c.came).m20((float)c.cameX).m21((float)-c.cameY).m22(HudSettings.blur()==0?0:1).m00((float)c.spotX).m01((float)-c.spotY).m02((float)StudioHub.smooth(c.there*3));
            panes[i]=write(item);
        }
        var mc=Minecraft.getInstance();
        var skin=Lobby.mine(mc);
        boolean slim=skin.model()==PlayerModelType.SLIM;
        var c=s.cards[StudioHub.COSMETICS];
        float wave=(float)StudioHub.smooth(c.hot*1.2-.1),breath=(float)Math.sin(seconds*1.7);
        float yaw=(float)Math.clamp(c.leanX*.55,-.6,.6),pitch=(float)Math.clamp(-c.leanY*.35,-.4,.4);
        stand(c,seconds,model.stand);
        // The free hand waves as long as the pointer is there.
        model.limbs.set(.10f*breath*(1-wave),.07f+.03f*breath+wave*(2.55f+.28f*(float)Math.sin(seconds*7)),-.10f*breath,.07f+.03f*breath,.05f,-.05f,yaw,pitch,
                0,slim?1:0,0,0,0,0,0,0);
        dance(s.cards[StudioHub.EMOTES],s.time,slim);
        if (painted) {
            player(s,things,seconds);
            enemy(s,things,seconds);
            emotes(s,things,seconds);
            totems(s,things,seconds);
        }
        var skinView=mc.getTextureManager().getTexture(skin.body().texturePath()).getTextureView();
        var skins=new GpuTextureView[]{skinView,foeView};
        var bodies=new GpuBufferSlice[]{figure(model),painted && foeView!=null?figure(foe):null};

        // They beat faster when somebody comes.
        boolean winged=WingRenderer.preparePreview(Wings.FEATHERED);
        wings.tick(Math.clamp(s.time-flapped,0.,.05)*(1+.9*c.hot),WINGS);
        flapped=s.time;
        back_.translation(-eye.x,-eye.y,-eye.z).mul(turned);
        under.set(back_).translate(0,2*StudioLake.WATER,0).scale(1,-1,1).mul(model.stand);
        back_.mul(model.stand);

        sun.cast(pass->{
            cast(pass);
            if (winged) wings.show(pass,WINGS,back_,NOWHERE);
            for (var t:things) voxelCast(pass,t);
            for (var p:panes) pane(pass,CARD_CAST,p);
            pass.setPipeline(RenderSystem.getCompiledPipeline(LobbyStage.BODY));
            for (int i=0;i<bodies.length;i++) {
                if (bodies[i]==null) continue;
                pass.setUniform("Skin",skins[i],RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                pass.setUniform("DynamicTransforms",bodies[i]);
                EffectQuads.draw(pass,PARTS);
            }
            pass.setPipeline(RenderSystem.getCompiledPipeline(BONE_CAST));
            for (var b:bones) {
                pass.setUniform("DynamicTransforms",b);
                EffectQuads.draw(pass,6*6);
            }
        });
        try (var pass=pass("Nova studio mirror",mirror,true)) {
            begin(pass);
            // The same as a camera below the water that looks up.
            turned.invert(back).transformPosition(way.set(eye));
            way.y=2*StudioLake.WATER-way.y;
            solid(pass,SOLID_BELOW,full.mul(view,clip).translate(0,2*StudioLake.WATER,0).scale(1,-1,1),way,StudioLake.WATER);
            body(pass,BODY_BELOW,bodies,skins);
            bones(pass,BONE_BELOW,skinView);
            for (var t:things) voxels(pass,VOXELS_BELOW,t);
            stones(pass,GLOW_BELOW,mesh.solid,glows());
            for (var p:panes) pane(pass,CARD_BELOW,p);
            if (winged) wings.show(pass,WINGS,under,NOWHERE);
        }
        try (var pass=pass("Nova studio",target,true)) {
            begin(pass);
            body(pass,BODY,bodies,skins);
            bones(pass,BONE,skinView);
            for (var t:things) voxels(pass,t);
            // The sky covers everything that is empty, so the water comes before it.
            pass.setPipeline(RenderSystem.getCompiledPipeline(WATER));
            pass.setUniform("DynamicTransforms",arena);
            pass.setUniform("Mirror",mirror.getColorTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            EffectQuads.draw(pass,6);
            solid(pass);
        }
        sun.breathe(target);
        try (var pass=pass("Nova studio lights",target,false)) {
            begin(pass);
            lights(pass);
        }
        // The things stand before the glass, so they are nearer than it.
        var frost=frosted>0?sun.frost(target,(float)s.away-.3f,frosted):mirror.getColorTextureView();
        try (var pass=pass("Nova studio cards",target,false)) {
            begin(pass);
            // The one that opens covers everything else, also the wings. These reach far behind their glass, which would hide them.
            for (int i=0;i<panes.length;i++) if (i!=s.into) card(pass,panes[i],frost);
            if (winged && s.into!=StudioHub.COSMETICS) wings.show(pass,WINGS,back_,NOWHERE);
            if (s.into>=0) card(pass,panes[s.into],frost);
            if (winged && s.into==StudioHub.COSMETICS) wings.show(pass,WINGS,back_,NOWHERE);
        }
        sun.shine(target);
    }
    private void card(RenderPass pass,GpuBufferSlice item,GpuTextureView frost) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(CARD));
        pass.setUniform("Frost",frost,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        pane(pass,CARD,item);
    }
    private void pane(RenderPass pass,RenderPipeline how,GpuBufferSlice item) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(how));
        pass.setUniform("Stage",stage);
        pass.setUniform("DynamicTransforms",item);
        EffectQuads.draw(pass,6);
    }
    private void bones(RenderPass pass,RenderPipeline how,GpuTextureView skin) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(how));
        pass.setUniform("Arena",arena);
        SceneLight.bind(pass);
        pass.setUniform("Skin",skin,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        for (var b:bones) {
            pass.setUniform("DynamicTransforms",b);
            EffectQuads.draw(pass,2*6*6);
        }
    }
    private void body(RenderPass pass,RenderPipeline how,GpuBufferSlice[] bodies,GpuTextureView[] skins) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(how));
        pass.setUniform("Arena",arena);
        SceneLight.bind(pass);
        for (int i=0;i<bodies.length;i++) {
            if (bodies[i]==null) continue;
            pass.setUniform("Skin",skins[i],RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("DynamicTransforms",bodies[i]);
            EffectQuads.draw(pass,PARTS);
        }
    }

    private GpuBufferSlice figure(Figure who) {
        turned.mul(who.stand,who.view);
        turned.transformPosition(who.stand.getTranslation(who.feet)).sub(eye);
        who.view.setTranslation(0,0,0);
        new Matrix4f(who.view).invert().transformDirection(who.feet);
        // The height at which the lake turns it upside down.
        who.limbs.m32(2*StudioLake.WATER-2*eye.y);
        if (who==foe) who.ink.w=who.gone;
        else who.ink.set(color.x,color.y,color.z,0);
        return RenderSystem.getDynamicUniforms().writeTransform(who.view,who.ink,who.feet,who.limbs);
    }

    /** The two rings on the floor of a card, as in hall_card.fsh, a little in front of the glass. */
    private static final float FLOOR=-.235f*(float)StudioHub.HALF_H,BEFORE=.62f,TALL=1.20f;
    private static final float[] OFF=new float[StudioHub.CARDS];
    static { for (int i=0;i<OFF.length;i++) OFF[i]=(float)StudioHub.toMiddle(i,BEFORE); }
    /** The things grow out of the rings while the card comes. */
    private static float grown(StudioHub.Card c) { return (float)Math.max(.001,StudioHub.smooth(c.there*1.7-.35)); }
    /** From the player, with the feet at 0, to the scene. */
    private static Matrix4f stand(StudioHub.Card c,float seconds,Matrix4f to) {
        return to.set(c.model).translate(OFF[StudioHub.COSMETICS],FLOOR,WINGED).rotateY(turned(c,seconds)).scale(TALL*grown(c));
    }
    /** The one with the wings stands a little further away from the glass. */
    private static final float WINGED=BEFORE+.14f;
    private static float turned(StudioHub.Card c,float seconds) { return (float)(.24*Math.sin(seconds*.5)*(1-c.hot)+.25*c.leanX*c.hot-.10); }
    private Item thing(ArrayList<Item> all,int cell) {
        var item=next();
        item.shape.set(cell,0,0,0);
        all.add(item);
        return item;
    }
    private void player(StudioHub s,ArrayList<GpuBufferSlice> things,float seconds) {
        var c=s.cards[StudioHub.COSMETICS];
        var all=new ArrayList<Item>();
        var base=stand(c,seconds,new Matrix4f());
        var ring=thing(all,EXTRAS+HubArt.RING);
        ring.model.set(base).translate(0,2.16f+.03f*(float)Math.sin(seconds*1.9),0).rotateX(-1.38f).rotateZ(seconds*.6f).scale(.31f,.31f,.32f);
        ring.rest.m00(1);
        for (var item:all) things.add(write(item));
    }
    private void dance(StudioHub.Card c,double time,boolean slim) {
        danced+=Math.clamp(time-stepped,0.,.05);
        stepped=time;
        dance.pose(danced,slim);
        dancer.stand.set(c.model).translate(OFF[StudioHub.EMOTES],FLOOR,BEFORE).rotateY((float)(.20*c.leanX*c.hot)).scale(TALL*grown(c));
        for (int i=0;i<bones.length;i++) bones[i]=bone(i,slim);
    }
    /** One part of the dancer, see studio_bone.vsh. */
    private GpuBufferSlice bone(int i,boolean slim) {
        var part=dance.parts[i];
        var bone=joints[i];
        bone.stand.set(dancer.stand).mul(part);
        bone.limbs.set(i,dance.wide[i],dance.deep[i],dance.high[i],part.m01(),part.m11(),part.m21(),part.m31(),0,slim?1:0,0,0,0,0,0,0);
        return figure(bone);
    }
    private void emotes(StudioHub s,ArrayList<GpuBufferSlice> things,float seconds) {
        var c=s.cards[StudioHub.EMOTES];
        var all=new ArrayList<Item>();
        var base=new Matrix4f(c.model).translate(OFF[StudioHub.EMOTES],FLOOR,BEFORE).scale(grown(c));
        // Notes and hearts rise around the dance.
        int count=5;
        for (int i=0;i<count;i++) {
            float age=(seconds*.36f+i/(float)count)%1,x=(i%2==0?-1:1)*(.62f+.10f*(i%3)),fade=(float)(StudioHub.smooth(age*6)*StudioHub.smooth((1-age)*4));
            var sign=thing(all,EXTRAS+(i%2==0?HubArt.NOTE:HubArt.HEART));
            sign.model.set(base).translate(x+.07f*(float)Math.sin(seconds*1.6+i*2),.55f+2.25f*age,-.15f+.25f*(i%3-1)).rotateY(.5f*(float)Math.sin(seconds*1.3+i)).rotateZ(.16f*(float)Math.sin(seconds*1.9+i*1.3)).scale(.25f*fade+.001f);
            sign.rest.m00(.55f);
        }
        for (var item:all) things.add(write(item));
    }
    /** What hits the enemy, one after the other, with the color in which it falls apart: Rasengan, the cuts of Ryoiki Tenkai, Chidori and Hollow Purple. */
    private static final int RASENGAN=0,CUTS=1,CHIDORI=2,HOLLOW=3,BLOWS=4;
    private static final float ROUND=3.0f,HIT=1.80f;
    private static final int[] EDGES={0x3aa8ff,0xff3044,0x9fe4ff,0xb050ff};
    private static float part(float t,float from,float to) { return (float)StudioHub.smooth((t-from)/(to-from)); }
    /** The enemy on the card of the kill effects. Something new hits it every time, it falls apart into its pixels, and they come together again. */
    private void enemy(StudioHub s,ArrayList<GpuBufferSlice> things,float seconds) {
        var c=s.cards[StudioHub.KILLS];
        fight+=Math.clamp(s.time-fought,0.,.05)*(1+.25*c.hot);
        fought=s.time;
        int round=(int)(fight/ROUND),kind=round%BLOWS;
        float t=(float)(fight-round*(double)ROUND),grown=grown(c),hit=t-HIT;
        // It comes back out of the pixels of the blow before.
        boolean back=t<.80f;
        int edge=EDGES[back?(kind+BLOWS-1)%BLOWS:kind];
        foe.gone=back?1-part(t,-.25f,.80f):hit<0?0:part(hit,.05f,.85f);
        foe.ink.set(red(edge),green(edge),blue(edge),0);
        float hurt=hit<0?0:(float)Math.exp(-hit*5),pushed=hit<0?0:1-(float)Math.exp(-hit*6),fear=part(t,1.3f,HIT)*(hit<0?1:0);
        float sway=(float)Math.sin(seconds*1.5),turn=.46f+.10f*(float)Math.sin(seconds*.6)+(float)(.22*c.leanX*c.hot);
        foe.stand.set(c.model).translate(OFF[StudioHub.KILLS],FLOOR,BEFORE).rotateY(turn).translate(0,.05f*pushed,-.16f*pushed).scale(TALL*grown*(foe.gone>.995f?.001f:1));
        foe.limbs.set(1.42f+.07f*sway+.5f*pushed-.25f*fear,.04f+.30f*pushed,1.42f-.07f*sway+.7f*pushed-.25f*fear,.04f+.36f*pushed,.12f*sway-.35f*pushed,-.12f*sway-.10f*pushed,
                -.22f+.12f*(float)Math.sin(seconds*.9),.06f-.40f*pushed+.10f*fear,.05f-.30f*pushed,0,0,0,hurt,hurt*1.6f+.5f*fear*fear,0,0);

        var all=new ArrayList<Item>();
        // The middle of its body, and its own directions: to the right and towards the eye.
        var chest=new Matrix4f(c.model).translate(OFF[StudioHub.KILLS],FLOOR+1.30f*TALL*grown,BEFORE).scale(grown);
        float flash=hit<0?0:(float)Math.exp(-hit*9);
        if (kind==RASENGAN) {
            float come=part(t,1.05f,HIT),size=.10f+.23f*part(t,1.05f,1.6f)+(hit>0?.62f*part(hit,0,.40f):0);
            if (t>1.05f && hit<.55f) ball(all,chest,-.62f*(1-come),-.34f*(1-come)+.12f*(float)Math.sin(come*Math.PI),1.02f-.16f*come,size,HubArt.BLUE,HubArt.BLUE_HOOP,seconds,part(hit,.15f,.55f));
        } else if (kind==CUTS) {
            for (int i=0;i<4;i++) {
                float age=(t-HIT+.30f-.13f*i)/.42f;
                if (age<=0 || age>=1) continue;
                var cut=thing(all,EXTRAS+HubArt.ARC);
                float tilt=new float[]{.5f,2.5f,-.5f,3.7f}[i];
                cut.model.set(chest).translate(0,.05f*(i%2*2-1),.42f+.05f*i).rotateZ(tilt).rotateY(.35f-.7f*age).translate(-.55f+1.1f*(float)StudioHub.smooth(Math.min(1,age*1.4)),0,0).scale(1.06f,.80f,.5f);
                cut.shape.set(EXTRAS+HubArt.ARC,.5f*age*age*age,(float)Math.pow(age,2.4)*.95f,0);
                cut.rest.m00(1);
            }
        } else if (kind==CHIDORI) {
            float come=(float)Math.pow(Math.clamp((t-1.25f)/(HIT-1.25f),0,1),2.2),size=.42f+(hit>0?.66f*part(hit,0,.22f):0);
            if (t>1.05f && hit<.42f) for (int i=0;i<3;i++) {
                // Lightning never stands still: it jumps to another place many times in a second.
                int jump=(int)(seconds*17)+i*5;
                var bolt=thing(all,EXTRAS+HubArt.BOLTS);
                float appear=part(t,1.05f,1.25f);
                bolt.model.set(chest).translate(.66f*(1-come),-.22f*(1-come),.92f+.05f*i).rotateY((i-1)*.9f).rotateX(i==1?.8f:0).rotateZ(jump*2.399f).scale(size*appear*(.80f+.35f*((jump*7)%5)/4f));
                bolt.shape.set(EXTRAS+HubArt.BOLTS,0,part(hit,.12f,.42f)*.9f,0);
                bolt.rest.m00(1);
            }
        } else {
            // Blue and red run around each other and become one.
            float meet=part(t,1.0f,1.55f),angle=t*7;
            if (t>.95f && meet<1) for (int i=0;i<2;i++) {
                float a=angle+i*(float)Math.PI,far=.44f*(1-meet);
                ball(all,chest,far*(float)Math.cos(a),.28f+.45f*far*(float)Math.sin(a),.98f+.25f*far*(float)Math.sin(a),.18f*part(t,.95f,1.2f),i==0?HubArt.BLUE:HubArt.RED,-1,seconds,0);
            }
            float size=.24f*part(t,1.45f,1.75f)+(hit>0?.74f*part(hit,0,.60f):0);
            if (t>1.45f && hit<.80f) ball(all,chest,0,.28f*(1-part(t,1.7f,HIT)),.98f-.12f*part(t,1.7f,HIT),size,HubArt.PURPLE,HubArt.PURPLE_HOOP,seconds,part(hit,.35f,.80f));
        }
        // What is left flies up in the color of the blow.
        if (hit>.05f) for (int i=0;i<2;i++) {
            float age=(hit-.05f-.10f*i)/1.02f;
            if (age<=0 || age>=1) continue;
            int art=EXTRAS+new int[]{HubArt.BLUE,HubArt.RED,HubArt.BOLTS,HubArt.PURPLE}[kind];
            var shards=thing(all,art);
            float open=1-(1-age)*(1-age);
            shards.model.set(chest).translate(0,-.10f+.55f*age,0).rotateY(seconds*.5f+i*1.9f).rotateZ(i*2.2f).scale(.50f,.62f,.50f);
            shards.shape.set(art,.35f+.95f*open,.25f+.62f*age*age,0);
            shards.rest.m00(.9f);
        }
        if (flash>.02f) for (var item:all) item.state.y=Math.max(item.state.y,flash);
        for (var item:all) things.add(write(item));
    }
    /** A ball of energy that always shows its face, with two rings that turn around it. */
    private void ball(ArrayList<Item> all,Matrix4f base,float x,float y,float z,float size,int art,int hoop,float seconds,float gone) {
        if (size<.004f || gone>=1) return;
        var ball=thing(all,EXTRAS+art);
        ball.model.set(base).translate(x,y,z).rotateZ(-seconds*9).scale(size,size,size*.8f);
        ball.shape.set(EXTRAS+art,.5f*gone*gone,gone*.95f,0);
        ball.rest.m00(1);
        for (int i=0;i<2 && hoop>=0;i++) {
            var ring=thing(all,EXTRAS+hoop);
            ring.model.set(base).translate(x,y,z).rotateZ(i*1.7f+.4f).rotateX(1.15f+.25f*(float)Math.sin(seconds*2.2+i*2)).rotateZ(seconds*(i==0?6.5f:-5.2f)).scale(size*1.38f,size*1.38f,size*.7f);
            ring.shape.set(EXTRAS+hoop,.6f*gone,gone*.95f,0);
            ring.rest.m00(1);
        }
    }
    private void totems(StudioHub s,ArrayList<GpuBufferSlice> things,float seconds) {
        var list=Totems.all();
        if (list==null || list.isEmpty()) return;
        var c=s.cards[StudioHub.TOTEMS];
        var all=new ArrayList<Item>();
        var own=Totems.chosen();
        int at=Math.max(0,list.indexOf(own));
        float grown=grown(c),hot=(float)c.hot;
        var base=new Matrix4f(c.model).translate(OFF[StudioHub.TOTEMS],FLOOR,BEFORE).scale(grown);
        // The chosen one jumps and turns when the pointer comes, and comes apart for a moment.
        double age=c.near>.5?c.since:9,jump=age<.9?Math.sin(Math.PI*age/.9):0,spin=age<1.1?2*Math.PI*StudioHub.smooth(age/1.1):0;
        var main=thing(all,cell(list.get(at),EXTRAS));
        main.model.set(base).translate(0,1.24f+.05f*(float)Math.sin(seconds*1.4)+.20f*(float)jump,0).rotateY((float)(.55*Math.sin(seconds*.8)+spin)).scale(.90f);
        main.shape.set(main.shape.x,.10f*(float)(jump*jump),0,0);
        // Others go around it.
        int others=6;
        for (int i=0;i<others;i++) {
            var t=list.get((at+1+i*3)%list.size());
            if (t==list.get(at)) continue;
            double a=i*2*Math.PI/others+seconds*(.38);
            float far=.84f+.08f*hot;
            var small=thing(all,cell(t,EXTRAS));
            small.model.set(base).translate((float)Math.sin(a)*far,.40f+.10f*(float)Math.sin(seconds*1.2+i*1.7)+.12f*hot,(float)Math.cos(a)*far*.52f).rotateY((float)(.7*Math.sin(a))).scale(.215f+.03f*hot);
            small.state.set(0,0,(float)(.16*(1-Math.cos(a))));
        }
        for (var item:all) things.add(write(item));
    }
}
