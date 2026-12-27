package nova.visuals;

import net.minecraft.world.phys.Vec3;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.client.renderer.SubmitNodeCollector;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.Future;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * A scene after a kill: a copy of the player runs up to the victim, puts a Desert Eagle to the temple and fires. Only a picture on this
 * screen. The real player stays where they are and can go on playing, and the server hears nothing of it.
 */
final class Execution extends Panel {
    private static final int BLOOD=0,HAT=1,SLOW=2,STOP=3;
    final Choice view=add(new Choice("view",names("Cinematic","First person","My camera"),icons(MenuIcon.VIDEO,MenuIcon.EYE,MenuIcon.PERSON),ExecutionScene.CINEMATIC));
    private static final int UP_CLOSE=0;
    final Choice pose=add(only(()->view.value==ExecutionScene.FIRST_PERSON,new Choice("pose",names("Face to face","From the side"),icons(MenuIcon.HANDS,MenuIcon.PISTOL),UP_CLOSE)));
    final Choice gun=add(new Choice("gun",names("Steel","Flames","Gold"),icons(MenuIcon.PISTOL,MenuIcon.FIRE,MenuIcon.COIN),0));
    final Options what=add(new Options("what",names("Blood","Helmet flies off","Slow motion","Stop when hit"),
            icons(MenuIcon.BLOOD,MenuIcon.ARMOR,MenuIcon.HOURGLASS,MenuIcon.SHATTER),true,true,true,true));
    final Slider speed=add(new Slider("speed","Scene speed","%",50,150,100,5)),stay=add(new Slider("stay","Traces stay for"," s",3,30,10,1)),
            sound=add(new Slider("sound","Sound","%",0,100,60,5));

    Execution() {
        super("execution","Execution",MenuIcon.PISTOL,
                "After a kill you run up to the player, put a Deagle to their temple and fire: with blood, smoke, sparks and a flying helmet. Only you see it.",
                "kill effect deagle desert eagle gun pistol shot blood head helmet finisher cinematic кілл ефект вбивство дігл пістолет постріл кров голова шолом добивання "
                        +"килл эффект убийство дигл пистолет выстрел кровь голова шлем добивание efecto muerte pistola sangre efeito morte zabójstwo pistolet krew");
    }

    @Override boolean folds() { return true; }
    /** Whether the player stands right before the face of the victim. */
    private boolean close() { return view.value==ExecutionScene.FIRST_PERSON && pose.value==UP_CLOSE; }

    // ---- Whom the player fights ----
    /** What they wore at the last hit. A server may take it away before it tells of the death. */
    private static final class Foe {
        final AbstractClientPlayer player;
        final CombatTarget life;
        String[] armor;
        long hit;
        double x,y,z;
        float turn;
        Foe(AbstractClientPlayer player) {
            this.player=player;
            life=CombatTarget.watch(player);
        }
        void see() {
            x=player.getX();
            y=player.getY();
            z=player.getZ();
            turn=player.yBodyRot;
        }
    }
    private final List<Foe> foes=new ArrayList<>();
    private static final long FORGET=20_000_000_000L;

    @Override void damaged(ClientboundDamageEventPacket packet) {
        var mc=Minecraft.getInstance();
        if (mc.player==null || mc.level==null || packet.sourceCauseId()!=mc.player.getId() || packet.sourceType().is(DamageTypes.THORNS)) return;
        if (mc.level.getEntity(packet.entityId()) instanceof Player target) struck(target);
    }
    /** The player has hit somebody. */
    void struck(Player target) {
        var mc=Minecraft.getInstance();
        if (!enabled || target==mc.player || target.isInvisible() || !(target instanceof AbstractClientPlayer player)) return;
        Foe foe=null;
        for (var f:foes) if (f.player==player && !f.life.dead()) foe=f;
        if (foe==null) {
            if (foes.size()>=8) forget(foes.getFirst());
            foes.add(foe=new Foe(player));
        }
        foe.life.hit();
        foe.hit=System.nanoTime();
        foe.armor=ExecutionStage.armor(player);
        foe.see();
    }
    private void forget(Foe foe) {
        foe.life.release();
        foes.remove(foe);
    }
    static final FirstPicture FIRST=new FirstPicture(ExecutionStage.ALL);
    private static boolean warm;
    static void warmUp() {
        if (warm) return;
        warm=true;
        Workers.POOL.submit(()->{
            // The whole way once, so that the classes are there and quick.
            room(null,0,0,0);
            flying(null,0,0,0,null);
            var scene=new ExecutionScene(ExecutionFlight.FLOOR,0,new Vector3f(3,0,1),true,true,true,false);
            var stage=new ExecutionStage(new ExecutionStage.Dress(DefaultPlayerSkin.getDefaultSkin(),new String[4]),new ExecutionStage.Dress(DefaultPlayerSkin.getDefaultSkin(),new String[4]));
            Class.forName(Show.class.getName());
            Class.forName(ExecutionSounds.Kind.class.getName());
            org.lwjgl.system.MemoryUtil.memFree(new ExecutionFlight(ExecutionFlight.FLOOR,scene.start(1)).fly().pixels);
            return stage;
        });
    }

    // ---- The scenes ----
    /** One scene with its own clock. */
    private static final class Show {
        final double x,y,z;
        final ExecutionScene scene;
        final ExecutionStage stage;
        final Future<ExecutionFlight> job;
        AbstractClientPlayer victim;
        /** What the victim wore. */
        String[] armor;
        ExecutionFlight flight;
        double t;
        int said;
        /** Whether the camera was here when the shot fell, so that its glass is wet. */
        boolean wet;
        /** When something has stopped the camera. Below 0 while nothing has. */
        double cut=-1;
        float light=-1;
        Show(double x,double y,double z,ExecutionScene scene,ExecutionStage stage,Future<ExecutionFlight> job) {
            this.x=x;
            this.y=y;
            this.z=z;
            this.scene=scene;
            this.stage=stage;
            this.job=job;
        }
        boolean acts() { return t<ExecutionScene.END; }
        void close() {
            stage.close();
            // The job owns its numbers until they are on the graphics card.
            if (flight==null) Workers.POOL.submit(()->{ free(PixelPatch.result(job)); return null; });
            else free(flight);
        }
        private static void free(ExecutionFlight flight) {
            if (flight!=null && flight.pixels!=null) org.lwjgl.system.MemoryUtil.memFree(flight.pixels);
            if (flight!=null) flight.pixels=null;
        }
    }
    private final List<Show> shows=new ArrayList<>();
    private ClientLevel level;
    private long last;

    /** The body of the last victim still lies there. */
    boolean busy() {
        for (var show:shows) if (show.t<ExecutionScene.SHOT+Math.min(stay.value,7)) return true;
        return false;
    }
    boolean alive() { return enabled || !shows.isEmpty(); }

    private void begin(Foe foe) {
        var mc=Minecraft.getInstance();
        var self=mc.player;
        if (self==null || !self.isAlive() || self.isSpectator()) return;
        for (var show:shows) if (show.acts()) return;
        double dx=self.getX()-foe.x,dz=self.getZ()-foe.z,far=Math.hypot(dx,dz);
        if (far>48) return;
        // Whoever dies in a jump is met on the ground.
        double floor=ground(mc.level,foe.x,foe.y,foe.z);
        if (Double.isNaN(floor)) return;
        if (shows.size()>=3) shows.removeFirst().close();
        double x=foe.x,z=foe.z,near=far>7?7/far:1;
        var world=mc.level;
        var scene=new ExecutionScene(room(world,x,floor,z),(float)-Math.toRadians(foe.turn),new Vector3f((float)(dx*near),(float)Math.clamp(self.getY()-floor,-2.,2.5),(float)(dz*near)),
                foe.armor[0]!=null,what.on(HAT),foe.armor[1]!=null,close());
        var victim=new ExecutionStage.Dress(foe.player.getSkin(),foe.armor);
        var stage=new ExecutionStage(new ExecutionStage.Dress(Lobby.mine(mc),ExecutionStage.armor(self)),victim);
        var start=scene.start(System.nanoTime());
        var show=new Show(x,floor,z,scene,stage,Workers.POOL.submit(flying(world,x,floor,z,start)));
        show.victim=foe.player;
        show.armor=foe.armor;
        shows.add(show);
        ShatterRenderer.leave(foe.player);
        last=0;
    }
    private static ExecutionFlight.Room room(ClientLevel world,double x,double floor,double z) { return (px,py,pz)->solid(world,x+px,floor+py,z+pz); }
    private static java.util.concurrent.Callable<ExecutionFlight> flying(ClientLevel world,double x,double floor,double z,ExecutionFlight.Start start) {
        return ()->new ExecutionFlight(ExecutionFlight.room(world,x,floor,z),start).fly();
    }
    private static final BlockPos.MutableBlockPos spot=new BlockPos.MutableBlockPos();
    private static boolean solid(ClientLevel level,double x,double y,double z) {
        var shape=level.getBlockState(spot.set((int)Math.floor(x),(int)Math.floor(y),(int)Math.floor(z))).getCollisionShape(level,spot,CollisionContext.empty());
        if (shape.isEmpty()) return false;
        double u=x-spot.getX(),v=y-spot.getY(),w=z-spot.getZ();
        for (var box:shape.toAabbs()) if (u>=box.minX && u<=box.maxX && v>=box.minY && v<=box.maxY && w>=box.minZ && w<=box.maxZ) return true;
        return false;
    }
    private static double ground(ClientLevel level,double x,double y,double z) {
        for (double at=y+.55;at>y-7;at-=.0625) if (solid(level,x,at-.0625,z)) return Math.ceil(at*16-1)/16.;
        return Double.NaN;
    }

    /** Moves the clocks. The first one who needs the time of this frame does it. */
    private void advance() {
        long now=System.nanoTime();
        var mc=Minecraft.getInstance();
        double dt=last==0 || mc.isPaused()?0:Math.clamp((now-last)*1e-9,0.,.1);
        last=now;
        for (int i=shows.size()-1;i>=0;i--) {
            var show=shows.get(i);
            if (show.flight==null && show.job.isDone()) show.flight=PixelPatch.result(show.job);
            show.t+=dt*pace(show);
            // The last scene is the one that is heard.
            if (i==shows.size()-1) ExecutionSounds.tempo(slowly(show));
            // The shot waits for the way of the pieces. It is there long before.
            if (show.flight==null) show.t=Math.min(show.t,ExecutionScene.SHOT-.01);
            if (show.cut>=0) {
                show.cut+=dt;
                // Nobody waits for the shot of somebody who is busy.
                if (show.cut>.10 && show.flight!=null && view.value==ExecutionScene.FIRST_PERSON) show.t=Math.max(show.t,ExecutionScene.SHOT-.005);
            }
            else if (show.acts() && (mc.player==null || !mc.player.isAlive() || what.on(STOP) && mc.player.hurtTime>0 && mc.player.hurtTime==mc.player.hurtDuration && show.t>.12)) show.cut=0;
            sounds(show,mc.level);
            if (show.t>ExecutionScene.SHOT+stay.value+1.2) shows.remove(i).close();
        }
    }
    /** The moment of the shot lasts longer. */
    private double pace(Show show) { return speed.value*.01*slowly(show); }
    private double slowly(Show show) {
        double t=show.t,s=t-ExecutionScene.SHOT,slow=what.on(SLOW)?(show.scene.close?.60:.74)*MiniWorld.smooth((s-.005)/.03)*(1-MiniWorld.smooth((s-.13)/.22)):0;
        // Both hands need a moment to get there.
        if (show.scene.close && what.on(SLOW)) slow+=.42*MiniWorld.smooth((t-ExecutionScene.DASH*.7)/.1)*(1-MiniWorld.smooth((s+.06)/.05));
        return 1-slow;
    }

    // ---- Sounds ----
    private void sounds(Show show,ClientLevel level) {
        if (level==null) return;
        for (;;) {
            double s=show.t-ExecutionScene.SHOT;
            float helmet=show.scene.flies && show.flight!=null?show.flight.helmet.touch:-1,brass=show.flight==null?-1:show.flight.brass.touch;
            double when=switch (show.said) {
                case 0 -> -1;
                case 1 -> ExecutionScene.DRAW-ExecutionScene.SHOT;
                case 2 -> show.scene.ready+.11-ExecutionScene.SHOT;
                case 3 -> 0;
                case 4 -> brass<0?0:brass+.03;
                case 5 -> show.scene.lands;
                case 6 -> helmet<0?.7:Math.max(.7,helmet);
                case 7 -> ExecutionScene.SHEATH-.08-ExecutionScene.SHOT;
                default -> 1e9;
            };
            if (s<when) return;
            switch (show.said++) {
                case 0 -> say(show,level,spot(show,0),SoundEvents.PLAYER_ATTACK_SWEEP,.45f,1.35f);
                case 1 -> say(show,ExecutionSounds.Kind.DRAW,spot(show,1),.55f,1);
                case 2 -> say(show,ExecutionSounds.Kind.COCK,spot(show,1),.60f,1);
                case 3 -> {
                    say(show,ExecutionSounds.Kind.SHOT,spot(show,1),1,1);
                    if (what.on(BLOOD)) say(show,ExecutionSounds.Kind.GORE,spot(show,2),.75f,.94f+.12f*(float)Math.random());
                }
                case 4 -> { if (brass>=0) say(show,ExecutionSounds.Kind.CASING,spot(show,3),.35f,1); }
                case 5 -> {
                    say(show,ExecutionSounds.Kind.BODY,spot(show,4),.80f,1);
                    if (show.armor[1]!=null) say(show,level,spot(show,4),clank(show.armor[1]),1.1f,.80f);
                }
                case 6 -> { if (helmet>=0) say(show,level,spot(show,5),clank(show.armor[0]),1.2f,.95f+.15f*(float)Math.random()); }
                case 7 -> say(show,ExecutionSounds.Kind.SHEATH,spot(show,0),.45f,1);
                default -> {}
            }
        }
    }
    private void say(Show show,ExecutionSounds.Kind kind,Vector3f at,float loud,float high) {
        if (sound.value>0) ExecutionSounds.play(kind,show.x+at.x,show.y+at.y,show.z+at.z,loud*sound.value*.01f,high);
    }
    private void say(Show show,ClientLevel level,Vector3f at,SoundEvent what,float loud,float high) {
        if (sound.value>0) level.playLocalSound(show.x+at.x,show.y+at.y,show.z+at.z,what,SoundSource.PLAYERS,loud*sound.value*.01f,high,false);
    }
    private final Vector3f heard=new Vector3f();
    /** Where a sound comes from: 0 the killer, 1 the gun, 2 the head, 3 the case, 4 the body on the ground, 5 the helmet. */
    private Vector3f spot(Show show,int what) {
        var scene=show.scene;
        float s=(float)Math.max(0,show.t-ExecutionScene.SHOT);
        return switch (what) {
            case 0 -> heard.set(scene.stand).add(0,1,0);
            case 1 -> heard.set(scene.muzzle);
            case 2 -> heard.set(scene.temple);
            case 3 -> { show.flight.brass.at(s,heard,new org.joml.Quaternionf()); yield heard; }
            case 5 -> { show.flight.helmet.at(s,heard,new org.joml.Quaternionf()); yield heard; }
            default -> heard.set(scene.fall).mul(scene.middleAt).add(0,.2f,0);
        };
    }
    /** The sound of the game for a piece of armor of this material. */
    private static SoundEvent clank(String material) {
        return (switch (material) {
            case "leather" -> SoundEvents.ARMOR_EQUIP_LEATHER;
            case "chainmail" -> SoundEvents.ARMOR_EQUIP_CHAIN;
            case "gold" -> SoundEvents.ARMOR_EQUIP_GOLD;
            case "diamond" -> SoundEvents.ARMOR_EQUIP_DIAMOND;
            case "netherite" -> SoundEvents.ARMOR_EQUIP_NETHERITE;
            case "turtle_scute" -> SoundEvents.ARMOR_EQUIP_TURTLE;
            case "copper" -> SoundEvents.ARMOR_EQUIP_COPPER;
            default -> SoundEvents.ARMOR_EQUIP_IRON;
        }).value();
    }

    // ---- The camera ----
    private final Vector3f eye=new Vector3f(),goal=new Vector3f();
    /** How much the camera belongs to the scene, from 0 to 1. */
    private float taken;
    private Show filmed() {
        if (view.value==ExecutionScene.FREE || shows.isEmpty()) return null;
        var show=shows.getLast();
        return show.acts() && show.cut<.16?show:null;
    }
    /** Whether the player looks out of the scene now, so their own hands and crosshair have to go. */
    boolean films() { return enabled && filmed()!=null; }
    /** After the game has placed the camera. The new one is what the rest of the frame sees. */
    void view(Camera camera) {
        if (shows.isEmpty()) return;
        advance();
        var show=filmed();
        taken=0;
        if (show==null) return;
        double t=show.t,s=t-ExecutionScene.SHOT;
        double in=Math.clamp(t/ExecutionScene.DASH,0.,1.);
        in=in*in*(3-2*in);
        taken=(float)in*(1-ExecutionScene.smooth(ExecutionScene.BACK,ExecutionScene.END,t))*(float)(1-MiniWorld.smooth(show.cut/.16));
        show.scene.camera(view.value,t,eye,goal);
        var from=camera.position();
        double fx=from.x-show.x,fy=from.y-show.y,fz=from.z-show.z;
        double dx=goal.x-eye.x,dy=goal.y-eye.y,dz=goal.z-eye.z;
        double yaw=Math.toDegrees(Math.atan2(-dx,dz)),pitch=Math.toDegrees(-Math.atan2(dy,Math.hypot(dx,dz)));
        if (s>0) {
            // The blow of the shot.
            double shake=Math.exp(-s*8)*(view.value==ExecutionScene.FIRST_PERSON?1.3:1);
            yaw+=shake*1.5*Math.sin(s*83);
            pitch+=shake*(1.3*Math.sin(s*71+.8)-.9);
        }
        double turned=camera.yRot()+Math.IEEEremainder(yaw-camera.yRot(),360)*taken,tilted=camera.xRot()+(pitch-camera.xRot())*taken;
        Patches.place(camera,show.x+fx+(eye.x-fx)*taken,show.y+fy+(eye.y-fy)*taken,show.z+fz+(eye.z-fz)*taken,(float)turned,(float)Math.clamp(tilted,-90,90));
    }
    /** Wider on the way there, closer while it is quiet, and a jerk with the shot. */
    float fov(float value) {
        var show=filmed();
        if (show==null) return value;
        double t=show.t,s=t-ExecutionScene.SHOT,rush=Math.sin(Math.PI*Math.clamp(t/(ExecutionScene.DASH*1.15),0.,1.));
        double quiet=ExecutionScene.smooth(ExecutionScene.DASH,ExecutionScene.SHOT,t)*(1-ExecutionScene.smooth(0,.5,s));
        double most=Math.min(value,view.value==ExecutionScene.FIRST_PERSON?78:70);
        return (float)Math.clamp(value+(most-value)*taken+value*(.20*rush-.12*quiet*taken+(s>0?.07*Math.exp(-s*9):0)),1,170);
    }

    // ---- The world ----
    private final ExecutionStage.View look=new ExecutionStage.View();
    /** The body of the victim is a part of the scene now. The own one is there as a copy. */
    boolean hides(Entity entity) {
        if (shows.isEmpty()) return false;
        if (entity==Minecraft.getInstance().player) return films();
        for (var show:shows) if (show.victim==entity && (entity.isRemoved() || show.victim.isDeadOrDying() || show.victim.deathTime>0)) return true;
        return false;
    }
    /** The beginning of a frame, after the end of every life is known. */
    void frame(LevelRenderState state) {
        var mc=Minecraft.getInstance();
        if (enabled) {
            // Long before the first kill, so that its frame is as short as any other.
            warmUp();
            Deagle.prepare(false);
            FIRST.next();
            if (sound.value>0) ExecutionSounds.frame();
        }
        if (level!=mc.level || !enabled) {
            closed();
            level=mc.level;
        }
        if (level==null || !enabled) return;
        long now=System.nanoTime();
        for (int i=foes.size()-1;i>=0;i--) {
            var foe=foes.get(i);
            if (foe.life.dead()) {
                begin(foe);
                forget(foe);
            } else if (now-foe.hit>FORGET || foe.player.level()!=level) forget(foe);
            else if (!foe.player.isRemoved()) foe.see();
        }
        if (shows.isEmpty()) return;
        var camera=state.cameraRenderState;
        var clip=new Matrix4f(ZoneOverlay.projection()).mul(camera.viewRotationMatrix);
        for (var show:shows) {
            look.eye.set((float)(camera.pos.x-show.x),(float)(camera.pos.y-show.y),(float)(camera.pos.z-show.z));
            look.clip.set(clip).translate(-look.eye.x,-look.eye.y,-look.eye.z);
            axes(camera.viewRotationMatrix);
            float bright=ConstellationRenderer.brightness(level,spot.set(show.x,show.y+1.2,show.z),state);
            show.light=show.light<0?bright:show.light+(bright-show.light)*.05f;
            // Night is blue and never quite black.
            float b=.16f+.84f*show.light;
            look.light.set(b*(.86f+.14f*show.light),b*(.91f+.09f*show.light),b);
            look.inside=show.acts() && view.value==ExecutionScene.FIRST_PERSON && show==shows.getLast();
            look.actor=look.inside && show.cut>=0?(float)Math.max(0,1-show.cut/.10):1;
            if (show.t<ExecutionScene.SHOT) show.wet=taken>.5f && show==shows.getLast();
            look.splash=!show.wet?0:show.cut>=0?(float)Math.max(0,1-show.cut/.35):1;
            var window=mc.getWindow();
            look.wide=window.getWidth()/(float)Math.max(1,window.getHeight());
            settings(show.t);
            show.stage.prepare(show.scene,show.flight,show.t,look);
        }
    }
    private void axes(org.joml.Matrix4fc view) {
        look.right.set(view.m00(),view.m10(),view.m20());
        look.up.set(view.m01(),view.m11(),view.m21());
    }
    private void settings(double t) {
        double s=t-ExecutionScene.SHOT;
        look.gun=gun.value;
        // Beside the victim one gets much less of it.
        look.drops=view.value==ExecutionScene.FIRST_PERSON?30:13;
        look.blood=what.on(BLOOD);
        look.left=(float)Math.clamp((stay.value+1.2-s)/1.4,0.,1.);
        double body=Math.min(stay.value,7);
        look.body=1-ExecutionScene.smooth(body-.7,body+.2,s);
    }
    /** A shader pack gets the players of every scene like all others, once for its picture and once for its shadows. */
    void give(PoseStack at,Vec3 eye,SubmitNodeCollector nodes,boolean shadow) {
        for (var show:shows) {
            at.pushPose();
            at.translate(show.x-eye.x,show.y-eye.y,show.z-eye.z);
            show.stage.give(at,nodes,LightCoordsUtil.getLightCoords(level,spot.set(show.x,show.y+1.2,show.z)),shadow);
            at.popPose();
        }
    }
    void measure(RenderTarget target) {
        if (target.getDepthTextureView()!=null) for (var show:shows) show.stage.measure(target.getColorTextureView(),target.getDepthTextureView());
    }
    @Override void draw(LevelRenderState state,RenderTarget target) {
        if (shows.isEmpty() || target.getDepthTextureView()==null) return;
        var encoder=RenderSystem.getDevice().createCommandEncoder();
        for (var show:shows) if (show.stage.flashes()) {
            try (var pass=encoder.createRenderPass(()->"Nova execution flash",target.getColorTextureView(),Optional.empty())) { show.stage.light(pass,target.getDepthTextureView()); }
        }
        try (var pass=encoder.createRenderPass(()->"Nova execution",target.getColorTextureView(),Optional.empty(),target.getDepthTextureView(),OptionalDouble.empty())) {
            for (var show:shows) show.stage.draw(pass);
            for (var show:shows) show.stage.splash(pass);
        }
    }
    @Override void switched() {
        if (enabled) return;
        closed();
        ExecutionSounds.close();
        if (sample==null && arena==null) Deagle.close();
    }
    @Override void closed() {
        while (!foes.isEmpty()) forget(foes.getLast());
        while (!shows.isEmpty()) shows.removeLast().close();
        taken=0;
        last=0;
        level=null;
    }

    // ---- The window ----
    private Show sample;
    private long round;
    /** The scene plays again and again on the stage. The camera stands where the shown mode has it. */
    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.EXECUTION; }
    void stage(double dt,Vector3f from,Vector3f to) {
        var mc=Minecraft.getInstance();
        if (sample!=null && (sample.t>ExecutionScene.SHOT+3.4 || sample.scene.close!=close())) {
            sample.close();
            sample=null;
        }
        if (sample==null) {
            var scene=new ExecutionScene(ExecutionFlight.FLOOR,.10f,new Vector3f(-4.2f,0,1.1f),true,what.on(HAT),true,close());
            var self=Lobby.mine(mc);
            var clothes=mc.player==null?new String[4]:ExecutionStage.armor(mc.player);
            var stage=new ExecutionStage(new ExecutionStage.Dress(self,clothes),
                    new ExecutionStage.Dress(DefaultPlayerSkin.getDefaultSkin(),new String[]{"diamond","diamond",null,null}));
            var start=scene.start(++round*7919);
            sample=new Show(0,0,0,scene,stage,Workers.POOL.submit(()->new ExecutionFlight(ExecutionFlight.FLOOR,start).fly()));
        }
        if (sample.flight==null && sample.job.isDone()) sample.flight=PixelPatch.result(sample.job);
        sample.t+=dt*pace(sample);
        if (sample.flight==null) sample.t=Math.min(sample.t,ExecutionScene.SHOT-.01);
        if (view.value==ExecutionScene.FREE) {
            from.set(-1.9f,1.62f,3.6f);
            to.set(-.5f,1.0f,0);
            return;
        }
        sample.scene.camera(view.value,sample.t,from,to);
        // The stage is wide and low, so its camera stands a little further away.
        if (view.value==ExecutionScene.CINEMATIC) from.sub(to).mul(1.32f).add(to);
    }
    /** Outside of a render pass. The eye is counted from the feet of the victim. */
    void stagePrepare(Matrix4f clip,org.joml.Matrix4fc view,Vector3f eye,float lit,float wide) {
        look.eye.set(eye);
        look.clip.set(clip).translate(-eye.x,-eye.y,-eye.z);
        axes(view);
        look.light.set(lit,lit,Math.min(1,lit*1.05f));
        look.inside=this.view.value==ExecutionScene.FIRST_PERSON;
        look.actor=1;
        look.splash=view1()?1:0;
        // The picture of the menu is upside down.
        look.wide=-wide;
        settings(sample.t);
        double s=sample.t-ExecutionScene.SHOT;
        look.left=look.body=1-ExecutionScene.smooth(2.7,3.3,s);
        sample.stage.prepare(sample.scene,sample.flight,sample.t,look);
    }
    void stageDraw(RenderPass pass) { if (sample!=null) {
            sample.stage.draw(pass);
            sample.stage.splash(pass);
        }
    }
    private boolean view1() { return view.value!=ExecutionScene.FREE; }
    float stageFov() { return view.value==ExecutionScene.FIRST_PERSON?52:view.value==ExecutionScene.FREE?34:40; }
    @Override void changed() { if (sample!=null && sample.t>ExecutionScene.SHOT+1.2) sample.t=1e3; }
    @Override void previewClosed() {
        if (sample!=null) sample.close();
        sample=null;
        if (!enabled && arena==null) Deagle.close();
    }

    // ---- The arena of the Studio ----
    private Show arena;
    /** Somebody new stands at the zero of the arena and waits. The player will come from there. */
    void arenaBegin(Vector3f from,float facing,PlayerSkin foe) {
        arenaClose();
        var mc=Minecraft.getInstance();
        var scene=new ExecutionScene(ExecutionFlight.FLOOR,facing,from,true,what.on(HAT),true,close());
        var stage=new ExecutionStage(new ExecutionStage.Dress(Lobby.mine(mc),new String[4]),new ExecutionStage.Dress(foe,new String[]{"diamond","diamond",null,null}));
        var start=scene.start(System.nanoTime());
        arena=new Show(0,0,0,scene,stage,Workers.POOL.submit(()->new ExecutionFlight(ExecutionFlight.FLOOR,start).fly()));
    }
    /** The clock runs only while somebody dies. */
    void arenaAdvance(double dt,boolean runs) {
        if (arena.flight==null && arena.job.isDone()) arena.flight=PixelPatch.result(arena.job);
        if (!runs) return;
        arena.t+=dt*pace(arena);
        if (arena.flight==null) arena.t=Math.min(arena.t,ExecutionScene.SHOT-.01);
    }
    double arenaTime() { return arena==null?0:arena.t; }
    /** Whether the window has changed something that belongs to the whole scene. */
    boolean arenaStale() { return arena!=null && arena.t==0 && (arena.scene.close!=close() || arena.scene.flies!=what.on(HAT)); }
    /** Where the film looks from and to, and how much of the picture belongs to it. */
    float arenaCamera(Vector3f from,Vector3f to) {
        if (arena==null || arena.t==0 || view.value==ExecutionScene.FREE) return 0;
        double t=arena.t,s=t-ExecutionScene.SHOT;
        arena.scene.camera(view.value,t,from,to);
        if (s>0) {
            // The blow of the shot.
            float shake=.035f*(float)Math.exp(-s*8);
            to.add(shake*(float)Math.sin(s*83),shake*(float)Math.sin(s*71+.8),0);
        }
        return ExecutionScene.smooth(0,ExecutionScene.DASH,t)*(1-ExecutionScene.smooth(ExecutionScene.BACK,ExecutionScene.END,t));
    }
    boolean arenaFirst() { return view.value==ExecutionScene.FIRST_PERSON; }
    /** Outside of a render pass. The clip leads from the arena to the picture and the shade to its shadows, here is how much of the victim is there. */
    void arenaPrepare(Matrix4f clip,org.joml.Matrix4fc camera,Vector3f eye,Matrix4f shade,Vector3f sun,int place,float taken,float here,float wide) {
        look.eye.set(eye);
        look.clip.set(clip);
        axes(camera);
        look.light.set(.92f,.70f,.62f);
        look.inside=arenaFirst() && taken>.85f;
        look.actor=1;
        look.splash=taken>.5f && view1()?1:0;
        look.wide=wide;
        settings(arena.t);
        double s=arena.t-ExecutionScene.SHOT;
        look.left=1-ExecutionScene.smooth(3.0,3.6,s);
        look.body=here*look.left;
        look.shade=shade;
        look.sun=sun;
        look.place=place+1;
        arena.stage.prepare(arena.scene,arena.flight,arena.t,look);
        look.shade=null;
        look.sun=null;
    }
    boolean arenaFlashes() { return arena!=null && arena.stage.flashes(); }
    void arenaFlash(RenderPass pass,com.mojang.renderpearl.api.textures.GpuTextureView depth) { arena.stage.light(pass,depth); }
    void arenaCast(RenderPass pass) { if (arena!=null) arena.stage.cast(pass); }
    void arenaDraw(RenderPass pass) {
        if (arena!=null) arena.stage.draw(pass);
    }
    void arenaSplash(RenderPass pass) { if (arena!=null) arena.stage.splash(pass); }
    /** The end of the barrel, for the light of the shot. */
    Vector3f arenaMuzzle() { return arena.scene.muzzle; }
    void arenaClose() {
        if (arena==null) return;
        arena.close();
        arena=null;
        if (!enabled && sample==null) Deagle.close();
    }
}
