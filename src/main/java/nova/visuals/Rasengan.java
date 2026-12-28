package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuTextureView;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/**
 * A scene after a kill: a clone comes out of white smoke and helps the player to wind up a ball of pure power, and the player runs and drives it
 * into the body of the victim. Only a picture on this screen, and the server hears nothing of it.
 */
final class Rasengan extends Panel implements KillFilm {
    private static final int DUST=0,SHAKE=1,STOP=2,BRIEF=1;
    /** So far the victim flies at most, on the arena of the Studio not beyond its floor. */
    private static final float FAR=9,NEAR=2;
    final Choice view=add(new Choice("view",names("Cinematic","First person","My camera","From behind"),icons(MenuIcon.VIDEO,MenuIcon.EYE,MenuIcon.PERSON,MenuIcon.BEHIND),RasenganScene.CINEMATIC)),
            length=add(new Choice("length",names("Full scene","Short"),icons(MenuIcon.CLOCK,MenuIcon.SPEED),0));
    final Options what=add(new Options("what",names("Dust and stones","Camera shake","Stop when hit"),icons(MenuIcon.CUBE,MenuIcon.JITTER,MenuIcon.SHATTER),true,true,true));
    final Slider size=add(new Slider("size","Ball size","%",60,180,100,5)),sound=add(new Slider("sound","Sound","%",0,100,80,5));

    Rasengan() {
        super("rasengan","Rasengan",MenuIcon.RASENGAN,
                "After a kill a shadow clone helps you to form a Rasengan. You run and drive it into your enemy. Only you see it.",
                "rasengan naruto shadow clone kage bunshin chakra ball anime smoke kill effect finisher cinematic "
                        +"расенган наруто тіньовий клон чакра куля аніме дим кілл ефект вбивство добивання "
                        +"теневой клон шар аниме дым килл эффект убийство добивание clon de sombra bola muerte clone das sombras morte klon cienia kula zabójstwo");
    }
    @Override boolean folds() { return true; }
    private boolean brief() { return length.value==BRIEF; }
    private boolean keeps() { return view.value==RasenganScene.FREE; }
    private float large() { return (float)size.value*.01f; }

    private final KillWatch watch=new KillWatch();
    @Override void damaged(ClientboundDamageEventPacket packet) { watch.damaged(packet); }
    /** The player has hit somebody. */
    void struck(Player target) { if (enabled) watch.struck(target); }

    static final FirstPicture FIRST=new FirstPicture(RasenganStage.ALL);
    private static boolean warm;
    private static void warmUp() {
        if (warm) return;
        warm=true;
        Workers.POOL.submit(()->{
            // The whole way once, so that the classes are there and quick.
            KillWatch.room(null,0,0,0);
            var scene=new RasenganScene(ExecutionFlight.FLOOR,new Vector3f(3,0,1),0,false,false,false,1,FAR);
            var parts=new Matrix4f[RasenganScene.PARTS];
            var a=new Vector3f();
            var b=new Vector3f();
            for (double t=0;t<scene.end;t+=.02) {
                scene.bones(t,false,a,parts);
                scene.camera(RasenganScene.CINEMATIC,t,a,b);
                scene.contact(t,a);
                scene.floor(t);
            }
            Class.forName(Show.class.getName());
            return parts;
        });
    }

    // ---- The scene ----
    /** One scene with its own clock. */
    private static final class Show {
        final double x,y,z;
        final RasenganScene scene;
        final RasenganStage stage;
        final boolean brief,keeps;
        final float large;
        final Vector3f ground=new Vector3f(.36f,.42f,.26f);
        AbstractClientPlayer victim;
        double t;
        int said;
        /** When something has stopped it. Below 0 while nothing has. */
        double cut=-1;
        float light=-1;
        Show(double x,double y,double z,RasenganScene scene,RasenganStage stage,boolean brief,float large) {
            this.x=x;
            this.y=y;
            this.z=z;
            this.scene=scene;
            this.stage=stage;
            this.brief=brief;
            this.large=large;
            keeps=scene.keeps();
        }
        /** How much of it is left when it has been stopped. */
        float here() { return cut<0?1:(float)Math.max(0,1-cut/.18); }
    }
    private Show show;
    private ClientLevel level;
    private long last;
    boolean alive() { return enabled || show!=null; }
    /** The victim is still there. */
    boolean busy() { return show!=null && show.t<show.scene.end; }

    private void begin(KillWatch.Foe foe) {
        var mc=Minecraft.getInstance();
        var self=mc.player;
        // Only one film can have the camera.
        if (show!=null || self==null || !self.isAlive() || self.isSpectator() || Panels.SUKUNA.enabled) return;
        double dx=foe.x-self.getX(),dz=foe.z-self.getZ(),far=Math.hypot(dx,dz);
        if (far>48) return;
        var world=mc.level;
        double x=self.getX(),z=self.getZ(),y=KillWatch.ground(world,x,self.getY(),z),floor=KillWatch.ground(world,foe.x,foe.y,foe.z);
        if (Double.isNaN(y)) y=self.getY();
        if (Double.isNaN(floor)) floor=foe.y;
        // Whoever was shot from far away is there at once.
        double near=far>7?7/far:1;
        if (near<1) {
            floor=KillWatch.ground(world,x+dx*near,Math.min(self.getY()+1.5,Math.max(floor,self.getY())),z+dz*near);
            if (Double.isNaN(floor)) floor=y;
        }
        var mine=new ExecutionStage.Dress(Lobby.mine(mc),ExecutionStage.armor(self));
        var scene=new RasenganScene(KillWatch.room(world,x,y,z),new Vector3f((float)(dx*near),(float)Math.clamp(floor-y,-3.,3.),(float)(dz*near)),
                (float)-Math.toRadians(foe.turn),mine.slim(),brief(),keeps(),large(),FAR);
        show=new Show(x,y,z,scene,new RasenganStage(mine,new ExecutionStage.Dress(foe.player.getSkin(),foe.armor),System.nanoTime()),brief(),large());
        show.victim=foe.player;
        // Dust and stones have the color of the ground there.
        var below=spot.set(x+dx*near,y+floor-y-.3,z+dz*near);
        int rgb=world.getBlockState(below).getMapColor(world,below).col;
        if (rgb!=0) show.ground.set((rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f).mul(.80f);
        ShatterRenderer.leave(foe.player);
        last=0;
    }
    private void finish() {
        if (show==null) return;
        show.stage.close();
        show=null;
        ExecutionSounds.level(null,0);
    }

    /** Moves the clock. The first one who needs the time of this frame does it. */
    private void advance() {
        long now=System.nanoTime();
        var mc=Minecraft.getInstance();
        double dt=last==0 || mc.isPaused()?0:Math.clamp((now-last)*1e-9,0.,.1);
        last=now;
        ExecutionSounds.hold(mc.isPaused());
        step(show,dt);
        if (show.cut>=0) {
            show.cut+=dt;
            ExecutionSounds.level(null,(float)Math.max(0,1-show.cut/.25));
            if (show.cut>.25) {
                finish();
                return;
            }
        } else {
            boolean hit=mc.player!=null && what.on(STOP) && mc.player.hurtTime>0 && mc.player.hurtTime==mc.player.hurtDuration && show.t>.12;
            if (mc.player==null || !mc.player.isAlive() || hit) show.cut=0;
            sounds(show,mc.level);
        }
        if (show.t>show.scene.over) finish();
    }
    private static void step(Show show,double dt) {
        show.t+=dt;
        // The bodies are made on a worker, long before that.
        if (!show.stage.made()) show.t=Math.min(show.t,.10);
    }

    // ---- Sounds ----
    private void sounds(Show show,ClientLevel level) {
        if (sound.value==0) return;
        var scene=show.scene;
        ExecutionSounds.tempo(1);
        // With the ball its sound goes away as well, but not at once.
        if (show.t>scene.blast) ExecutionSounds.level(ExecutionSounds.Kind.BALL,(float)Math.pow(Math.max(0,1-(show.t-scene.blast)/1.1),1.5));
        for (;;) {
            double when=switch (show.said) {
                case 0 -> RasenganScene.POOF-.02;
                case 1 -> scene.form-RasenganScene.JUMP;
                case 2 -> scene.away-.03;
                case 3 -> scene.go;
                case 4 -> scene.hit-.01;
                case 5 -> scene.blast-.02;
                case 6 -> scene.blast+scene.lands;
                case 7 -> scene.keeps()?scene.end-.13:1e9;
                default -> 1e9;
            };
            if (show.t<when) break;
            switch (show.said++) {
                case 0 -> say(show,ExecutionSounds.Kind.POOF,1);
                // Its loud moment is the one in which the ball is ready, whenever this frame comes.
                case 1 -> say(show,ExecutionSounds.Kind.BALL,1);
                case 2,7 -> say(show,ExecutionSounds.Kind.GONE,1);
                case 3 -> noise(place(show),level,SoundEvents.PLAYER_ATTACK_SWEEP,.55f,.62f);
                case 4 -> say(show,ExecutionSounds.Kind.BLOW,1);
                case 5 -> {
                    high=1;
                    heardAt=show.t;
                    say(show,ExecutionSounds.Kind.BLAST,1);
                    say(show,ExecutionSounds.Kind.FLY,1);
                }
                case 6 -> noise(body(show),level,SoundEvents.PLAYER_BIG_FALL,.9f,.80f);
            }
        }
        if (show.said>5 && show.t<scene.end) flight(show);
    }
    private final Vector3f loud=new Vector3f(),before=new Vector3f();
    private float high=1;
    private double heardAt;
    /** The blast and the wind fly with the victim: from where it is, quieter far away, deeper while it goes away, and gone when it lies still. */
    private void flight(Show show) {
        var scene=show.scene;
        double s=show.t-scene.blast;
        var at=body(show);
        float far=loud.length();
        scene.flown(Math.max(0,s-.02),before);
        scene.flown(s+.02,loud);
        loud.sub(before).div(.04f);
        float speed=loud.length(),fast=Math.min(1,speed/13);
        // Seen from the eye, which itself does not move here: a cut of the film is no motion.
        scene.chest(show.t,before);
        before.sub(look.eye);
        float away=loud.dot(before)/Math.max(before.length(),.5f);
        high+=(Math.clamp(34/(34+away),.74f,1.22f)-high)*(float)(1-Math.exp(-14*Math.max(0,show.t-heardAt)));
        heardAt=show.t;
        float near=1.25f/(1+.13f*far),master=(float)sound.value*.01f;
        ExecutionSounds.move(ExecutionSounds.Kind.BLAST,at.x,at.y,at.z,Math.min(1,near)*master,(float)Math.sqrt(high));
        ExecutionSounds.move(ExecutionSounds.Kind.FLY,at.x,at.y,at.z,Math.min(1,near*fast*(s<scene.lands?1:.6f))*master,high*(.72f+.34f*fast));
    }
    /** Where the victim is heard. On the arena, whose camera is not the one of the game, in the same direction as in the picture. Leaves the way there in "loud". */
    private Vec3 body(Show show) {
        show.scene.chest(show.t,loud);
        loud.sub(look.eye);
        if (show!=arena) return new Vec3(show.x+look.eye.x+loud.x,show.y+look.eye.y+loud.y,show.z+look.eye.z+loud.z);
        var camera=Minecraft.getInstance().gameRenderer.mainCamera();
        var ahead=Vec3.directionFromRotation(camera.xRot(),camera.yRot());
        var up=Vec3.directionFromRotation(camera.xRot()-90,camera.yRot());
        float x=loud.dot(look.right),y=loud.dot(look.up);
        double z=loud.dot(before.set(look.up).cross(look.right));
        return camera.position().add(ahead.scale(z)).add(up.scale(y)).add(ahead.cross(up).scale(x));
    }
    private Vec3 place(Show show) {
        if (show==arena) {
            // Out of the picture of the Studio, right before the camera.
            var camera=Minecraft.getInstance().gameRenderer.mainCamera();
            return camera.position().add(Vec3.directionFromRotation(camera.xRot(),camera.yRot()).scale(1.5));
        }
        show.scene.heart(show.t,loud);
        return new Vec3(show.x+loud.x,show.y+loud.y,show.z+loud.z);
    }
    /** The dash and the fall have the sounds of the game. */
    private void noise(Vec3 at,ClientLevel level,SoundEvent event,float loud,float high) {
        if (level==null) return;
        level.playLocalSound(at.x,at.y,at.z,event,SoundSource.PLAYERS,loud*(float)sound.value*.01f,high,false);
    }
    private void say(Show show,ExecutionSounds.Kind kind,float loud) {
        var at=place(show);
        ExecutionSounds.play(kind,at.x,at.y,at.z,loud*(float)sound.value*.01f,1);
    }

    // ---- The camera ----
    private final Vector3f eye=new Vector3f(),goal=new Vector3f();
    /** Whether the player looks out of the scene now, so their own hands and crosshair have to go. */
    boolean films() { return enabled && show!=null && show.cut<0 && !show.keeps && show.t<show.scene.end; }
    /** After the game has placed the camera. As in a film one picture simply follows the other. */
    void view(Camera camera) {
        if (show==null) return;
        advance();
        if (!films()) return;
        angle=show.scene.camera(view.value,show.t,eye,goal);
        double dx=goal.x-eye.x,dy=goal.y-eye.y,dz=goal.z-eye.z,yaw=Math.toDegrees(Math.atan2(-dx,dz)),pitch=Math.toDegrees(-Math.atan2(dy,Math.hypot(dx,dz)));
        double shake=shake(show);
        yaw+=shake*Math.sin(show.t*67);
        pitch+=shake*Math.sin(show.t*59+1.1);
        Patches.place(camera,show.x+eye.x,show.y+eye.y,show.z+eye.z,(float)yaw,(float)Math.clamp(pitch,-90,90));
    }
    private float angle=-1;
    /** In degrees. */
    private double shake(Show show) {
        if (!what.on(SHAKE)) return 0;
        var scene=show.scene;
        double t=show.t,formed=t-scene.form,hit=t-scene.hit,blast=t-scene.blast,all=0;
        if (formed>0) all+=.9*Math.exp(-formed*7);
        if (hit>0 && blast<0) all+=1.5*Math.exp(-hit*9)+.22+.38*hit/(scene.blast-scene.hit);
        if (blast>0) all+=2.1*Math.exp(-blast*5);
        return all;
    }
    float fov(float value) { return !films()?value:angle<0?Math.clamp(value,60,84):angle; }

    // ---- The world ----
    private final RasenganStage.View look=new RasenganStage.View();
    /** The body of the victim is a part of the scene now. The own one is there as a copy. */
    boolean hides(Entity entity) {
        if (show==null) return false;
        if (entity==Minecraft.getInstance().player) return films();
        return show.victim==entity && (entity.isRemoved() || show.victim.isDeadOrDying() || show.victim.deathTime>0);
    }
    private static final BlockPos.MutableBlockPos spot=new BlockPos.MutableBlockPos();
    /** The beginning of a frame, after the end of every life is known. */
    void frame(LevelRenderState state) {
        var mc=Minecraft.getInstance();
        if (enabled) {
            // Long before the first kill, so that its frame is as short as any other.
            warmUp();
            FIRST.next();
            if (sound.value>0) ExecutionSounds.frame(ExecutionSounds.CHAKRA);
        }
        if (level!=mc.level || !enabled) {
            closed();
            level=mc.level;
        }
        if (level==null || !enabled) return;
        watch.frame(level,this::begin);
        if (show==null) return;
        var camera=state.cameraRenderState;
        look.eye.set((float)(camera.pos.x-show.x),(float)(camera.pos.y-show.y),(float)(camera.pos.z-show.z));
        look.clip.set(ZoneOverlay.projection()).mul(camera.viewRotationMatrix).translate(-look.eye.x,-look.eye.y,-look.eye.z);
        axes(camera.viewRotationMatrix);
        float bright=ConstellationRenderer.brightness(level,spot.set(show.x,show.y+1.2,show.z),state);
        show.light=show.light<0?bright:show.light+(bright-show.light)*.05f;
        // Night is blue and never quite black.
        float b=.16f+.84f*show.light;
        look.light.set(b*(.86f+.14f*show.light),b*(.91f+.09f*show.light),b);
        var window=mc.getWindow();
        look.wide=window.getWidth()/(float)Math.max(1,window.getHeight());
        look.self=look.victim=1;
        look.here=show.here();
        look.film=films();
        settings(show);
        show.stage.prepare(show.scene,show.t,look);
    }
    private void axes(Matrix4fc view) {
        look.right.set(view.m00(),view.m10(),view.m20());
        look.up.set(view.m01(),view.m11(),view.m21());
    }
    private void settings(Show show) {
        look.dust=what.on(DUST);
        look.ground.set(show.ground);
        look.inside=!show.keeps && view.value==RasenganScene.FIRST_PERSON && show.t<show.scene.end;
        show.scene.eyes=look.inside;
    }
    /** After everything that the world and the mod have drawn. */
    void paint(RenderTarget target) {
        if (show==null || target.getDepthTextureView()==null) return;
        show.stage.draw(target.getColorTextureView(),target.getDepthTextureView());
        show.stage.cover(target.getColorTextureView(),target.getDepthTextureView());
    }
    @Override void switched() {
        if (enabled) {
            KillDuel.only(KillDuel.BALL);
            return;
        }
        closed();
        ExecutionSounds.close(ExecutionSounds.CHAKRA);
    }
    @Override void closed() {
        watch.clear();
        finish();
        last=0;
        level=null;
    }

    // ---- The window ----
    private Show sample;
    private Show made(Vector3f victim,float facing,PlayerSkin foe,float reach) {
        var mine=new ExecutionStage.Dress(Lobby.mine(Minecraft.getInstance()),new String[4]);
        var scene=new RasenganScene(ExecutionFlight.FLOOR,victim,facing,mine.slim(),brief(),keeps(),large(),reach);
        return new Show(0,0,0,scene,new RasenganStage(mine,new ExecutionStage.Dress(foe,new String[4]),System.nanoTime()),brief(),large());
    }
    private boolean stale(Show show) { return show.brief!=brief() || show.keeps!=keeps() || show.large!=large(); }
    /** The scene plays again and again on the stage, seen as the shown mode has it. */
    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.CLONES; }
    float stage(double dt,Vector3f from,Vector3f to) {
        if (sample!=null && (sample.t>sample.scene.over || stale(sample))) {
            sample.stage.close();
            sample=null;
        }
        if (sample==null) sample=made(new Vector3f(1.7f,0,2.6f),2.6f,DefaultPlayerSkin.getDefaultSkin(),4.5f);
        step(sample,dt);
        if (sample.keeps || sample.t>=sample.scene.end) {
            from.set(-4.2f,2.0f,-.8f);
            to.set(1.0f,.9f,1.5f);
            return 40;
        }
        float wide=sample.scene.camera(view.value,sample.t,from,to);
        return wide<0?64:wide*.86f;
    }
    void stagePrepare(Matrix4f clip,Matrix4fc view,Vector3f eye,float lit,float wide) {
        look.eye.set(eye);
        look.clip.set(clip).translate(-eye.x,-eye.y,-eye.z);
        axes(view);
        look.light.set(lit,lit,Math.min(1,lit*1.05f));
        look.wide=wide;
        look.self=look.victim=look.here=1;
        look.film=!sample.keeps;
        settings(sample);
        sample.stage.prepare(sample.scene,sample.t,look);
    }
    void stageDraw(RenderTarget target) {
        if (sample==null) return;
        sample.stage.draw(target.getColorTextureView(),target.getDepthTextureView());
        sample.stage.cover(target.getColorTextureView(),target.getDepthTextureView());
    }
    @Override void previewClosed() {
        if (sample!=null) sample.stage.close();
        sample=null;
    }

    // ---- The arena of the Studio ----
    private Show arena;
    /** The player stands here on the arena, and the scene is counted from there. */
    private final Vector3f from=new Vector3f();
    /** The next round, and the one that plays now, may be heard: only after a click, not again and again. */
    private boolean heard,speaks;
    private static final int[] GROUNDS={0x3a3238,0x9a9aa2,0x6a5a4a};
    @Override public void arenaBegin(Vector3f from,float facing,PlayerSkin foe) {
        arenaClose();
        this.from.set(from);
        speaks=heard;
        heard=false;
        arena=made(new Vector3f(from).negate(),facing,foe,NEAR);
        int rgb=GROUNDS[KillStudio.scene];
        arena.ground.set((rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f);
    }
    @Override public void arenaHeard() { heard=true; }
    @Override public void arenaAdvance(double dt,boolean runs) {
        if (sound.value>0) ExecutionSounds.frame(ExecutionSounds.CHAKRA);
        if (!runs) return;
        step(arena,dt);
        if (speaks) sounds(arena,Minecraft.getInstance().level);
    }
    @Override public double arenaTime() { return arena==null?0:arena.t; }
    @Override public double arenaAge() { return arena==null?-1:arena.t-arena.scene.blast; }
    @Override public boolean arenaOver() { return arena==null || arena.t>arena.scene.over; }
    @Override public double arenaTaken() { return arena!=null && !arena.keeps && arena.t<arena.scene.end?1:0; }
    @Override public boolean arenaStale() { return arena!=null && arena.t==0 && stale(arena); }
    @Override public float arenaCamera(Vector3f from,Vector3f to) {
        if (arena==null || arena.t==0 || arena.keeps || arena.t>=arena.scene.end) return 0;
        angle=arena.scene.camera(view.value,arena.t,from,to);
        from.add(this.from);
        to.add(this.from);
        float shake=(float)Math.toRadians(shake(arena))*from.distance(to);
        to.add(shake*(float)Math.sin(arena.t*67),shake*(float)Math.sin(arena.t*59+1.1),0);
        return 1;
    }
    @Override public float arenaFov() { return angle<0?66:angle; }
    @Override public void arenaPrepare(Matrix4f clip,Matrix4fc camera,Vector3f eye,Matrix4f shade,Vector3f sun,int place,float taken,float here,float wide) {
        look.eye.set(eye).sub(from);
        look.clip.set(clip).translate(from);
        axes(camera);
        look.light.set(place==1?1:.62f,place==1?1:.60f,place==1?1:.70f);
        look.wide=wide;
        look.self=arena.t>0?1:0;
        look.victim=here;
        look.here=1;
        look.shade=new Matrix4f(shade).translate(from);
        look.sun=sun;
        look.place=place+1;
        look.film=taken>.5f;
        settings(arena);
        look.inside&=taken>.85f;
        arena.stage.prepare(arena.scene,arena.t,look);
        look.shade=null;
        look.sun=null;
    }
    @Override public void arenaCast(RenderPass pass) { if (arena!=null) arena.stage.cast(pass); }
    @Override public void arenaDraw(GpuTextureView picture,GpuTextureView depth) { if (arena!=null) arena.stage.draw(picture,depth); }
    @Override public void arenaCover(GpuTextureView picture,GpuTextureView depth,int width,int height) { if (arena!=null) arena.stage.cover(picture,depth); }
    @Override public int arenaColor(int stop) { return stop==0?0x3f9dff:0xa8e6ff; }
    @Override public void arenaClose() {
        if (arena==null) return;
        arena.stage.close();
        arena=null;
        if (speaks) ExecutionSounds.level(null,0);
        speaks=false;
    }
}
