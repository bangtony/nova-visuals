package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerSkin;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/**
 * A scene after a kill: the player puts the hands together and opens the domain of the King of Curses. The world goes under in a red night, a storm
 * of cuts rages over the victim, and it falls apart. Only a picture on this screen, and the server hears nothing of it.
 */
final class Sukuna extends Panel implements KillFilm {
    private static final int BLOOD=0,MARKS=1,SLOW=2,STOP=3,BRIEF=1;
    final Choice view=add(new Choice("view",names("Cinematic","First person","My camera","From behind"),icons(MenuIcon.VIDEO,MenuIcon.EYE,MenuIcon.PERSON,MenuIcon.BEHIND),SukunaScene.CINEMATIC)),
            length=add(new Choice("length",names("Full scene","Short"),icons(MenuIcon.CLOCK,MenuIcon.SPEED),0));
    final Options what=add(new Options("what",names("Blood","Sukuna marks","Slow motion","Stop when hit"),
            icons(MenuIcon.BLOOD,MenuIcon.MASK,MenuIcon.HOURGLASS,MenuIcon.SHATTER),true,true,true,true));
    final Slider sound=add(new Slider("sound","Sound","%",0,100,80,5));

    Sukuna() {
        super("sukuna","Ryoiki Tenkai",MenuIcon.DOMAIN,
                "After a kill you fold your hands and open the domain of Sukuna: a red night, a storm of cuts, and your enemy falls apart. Only you see it.",
                "sukuna domain expansion malevolent jujutsu kaisen anime cleave dismantle slash cut kill effect finisher cinematic "
                        +"сукуна розширення території магічна битва аніме розріз кілл ефект вбивство добивання "
                        +"расширение территории магическая битва аниме разрез килл эффект убийство expansión de dominio corte muerte expansão de domínio rozszerzenie domeny cięcie");
    }
    @Override boolean folds() { return true; }
    private boolean brief() { return length.value==BRIEF; }
    private boolean keeps() { return view.value==SukunaScene.FREE; }

    private final KillWatch watch=new KillWatch();
    @Override void damaged(ClientboundDamageEventPacket packet) { watch.damaged(packet); }
    /** The player has hit somebody. */
    void struck(Player target) { if (enabled) watch.struck(target); }

    static final FirstPicture FIRST=new FirstPicture(SukunaStage.ALL);
    private static boolean warm;
    private static void warmUp() {
        if (warm) return;
        warm=true;
        Workers.POOL.submit(()->{
            // The whole way once, so that the classes are there and quick.
            KillWatch.room(null,0,0,0);
            var scene=new SukunaScene(ExecutionFlight.FLOOR,new Vector3f(2,0,1),0,false,false,false);
            var cut=new SukunaCut(false,new boolean[]{true,true,true,true},SukunaScene.OWN,1);
            var parts=new Matrix4f[SukunaScene.PARTS];
            scene.killer(1,false,parts);
            var feet=new Matrix4f();
            scene.victim(scene.calm,0,feet);
            var bytes=java.nio.ByteBuffer.allocate(48*SukunaStorm.MOST);
            new SukunaStorm(scene,cut,feet,1).write(scene.calm-1,bytes);
            var fall=cut.new Fall(feet,.6,0,1);
            for (double t=0;t<1.5;t+=.1) fall.at(t,parts,SukunaScene.OWN);
            Class.forName(Show.class.getName());
            return cut;
        });
    }

    // ---- The scene ----
    /** One scene with its own clock. */
    private static final class Show {
        final double x,y,z;
        final SukunaScene scene;
        final SukunaStage stage;
        final boolean brief,keeps;
        AbstractClientPlayer victim;
        double t;
        int said,fallen;
        /** When the last piece was heard. */
        double slapped;
        /** When something has stopped it. Below 0 while nothing has. */
        double cut=-1;
        float light=-1;
        Show(double x,double y,double z,SukunaScene scene,SukunaStage stage,boolean brief,boolean keeps) {
            this.x=x;
            this.y=y;
            this.z=z;
            this.scene=scene;
            this.stage=stage;
            this.brief=brief;
            this.keeps=keeps;
        }
        /** How much of it is left when it has been stopped. */
        float here() { return cut<0?1:(float)Math.max(0,1-cut/.18); }
    }
    private Show show;
    private ClientLevel level;
    private long last;
    boolean alive() { return enabled || show!=null; }
    /** The victim still lies there. */
    boolean busy() { return show!=null && show.t<show.scene.end; }

    private void begin(KillWatch.Foe foe) {
        var mc=Minecraft.getInstance();
        var self=mc.player;
        if (show!=null || self==null || !self.isAlive() || self.isSpectator()) return;
        double dx=foe.x-self.getX(),dz=foe.z-self.getZ(),far=Math.hypot(dx,dz);
        if (far>48) return;
        var world=mc.level;
        double x=self.getX(),z=self.getZ(),y=KillWatch.ground(world,x,self.getY(),z),floor=KillWatch.ground(world,foe.x,foe.y,foe.z);
        if (Double.isNaN(y)) y=self.getY();
        if (Double.isNaN(floor)) floor=foe.y;
        // Whoever was shot from far away is there at once.
        double near=far>6 && !keeps()?6/far:1;
        long seed=System.nanoTime();
        var mine=new ExecutionStage.Dress(Lobby.mine(mc),ExecutionStage.armor(self));
        var scene=new SukunaScene(KillWatch.room(world,x,y,z),new Vector3f((float)(dx*near),(float)Math.clamp(floor-y,-3.,3.),(float)(dz*near)),
                (float)-Math.toRadians(foe.turn),mine.slim(),brief(),keeps());
        show=new Show(x,y,z,scene,new SukunaStage(mine,new ExecutionStage.Dress(foe.player.getSkin(),foe.armor),seed),brief(),keeps());
        show.victim=foe.player;
        ShatterRenderer.leave(foe.player);
        last=0;
    }
    private void finish() {
        if (show==null) return;
        show.stage.close();
        show=null;
        ExecutionSounds.level(null,0);
        ExecutionSounds.tempo(1);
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
    private void step(Show show,double dt) {
        show.t+=dt*pace(show);
        // The body is cut on a worker, long before that.
        if (!show.stage.made()) show.t=Math.min(show.t,SukunaScene.VOICE-.02);
    }
    /** The body bursts in slow motion. */
    private double pace(Show show) {
        if (!what.on(SLOW)) return 1;
        double t=show.t-show.scene.burst;
        return 1-.62*MiniWorld.smooth((t+.03)/.06)*(1-MiniWorld.smooth((t-.22)/.30));
    }

    // ---- Sounds ----
    private void sounds(Show show,ClientLevel level) {
        if (sound.value==0) return;
        var scene=show.scene;
        ExecutionSounds.tempo(pace(show));
        // The short scene ends the recording in the middle.
        if (show.brief && show.said>=4 && show.t>scene.calm-.05 && show.t<scene.calm+.4) ExecutionSounds.level(ExecutionSounds.Kind.STORM,(float)(1-(show.t-scene.calm+.05)/.16));
        for (;;) {
            double when=switch (show.said) {
                case 0 -> SukunaScene.VOICE;
                case 1 -> SukunaScene.OPEN-.03;
                case 2 -> scene.words;
                case 3 -> scene.storm;
                case 4 -> scene.calm-.02;
                case 5 -> scene.burst;
                case 6 -> scene.apart;
                case 7 -> scene.apart+.74;
                case 8 -> scene.fire+.05;
                case 9 -> scene.fire+.30;
                default -> 1e9;
            };
            if (show.t<when) break;
            switch (show.said++) {
                case 0 -> say(show,ExecutionSounds.Kind.VOICE,.35f,1.6f,1,1);
                case 1 -> say(show,ExecutionSounds.Kind.BELL,.35f,1.2f,.95f,1);
                case 2 -> say(show,ExecutionSounds.Kind.WORDS,.35f,1.6f,1,1);
                case 3 -> say(show,ExecutionSounds.Kind.STORM,2.6f,1.2f,.95f,1);
                case 4 -> say(show,ExecutionSounds.Kind.ECHO,2.6f,1.2f,.95f,1);
                case 5 -> { if (what.on(BLOOD)) say(show,ExecutionSounds.Kind.TEAR,3.3f,1.0f,1,1); }
                case 6 -> { if (what.on(BLOOD)) say(show,ExecutionSounds.Kind.SPRAY,3.3f,.6f,1,1); }
                case 7 -> { if (what.on(BLOOD)) say(show,ExecutionSounds.Kind.DRIPS,3.3f,.1f,1,1); }
                case 8 -> roar(show,level,SoundEvents.FIRECHARGE_USE,.55f,.62f);
                default -> roar(show,level,SoundEvents.BLAZE_SHOOT,.60f,.50f);
            }
        }
        float hard=show.stage.landed;
        if (hard<1.2f || show.fallen>=6 || show.t<show.slapped+.06) return;
        // Every piece slaps on the ground when it really gets there, the first ones are the loudest.
        show.slapped=show.t;
        say(show,ExecutionSounds.Kind.SLAP,3.3f,.1f,Math.min(1,.55f+hard*.10f)*(1-.09f*show.fallen++),.92f+.18f*(float)Math.random());
    }
    /** The fire has the sounds of the game. */
    private void roar(Show show,ClientLevel level,net.minecraft.sounds.SoundEvent event,float loud,float high) {
        if (level==null) return;
        var at=place(show,3.3f,.8f);
        level.playLocalSound(at.x,at.y,at.z,event,SoundSource.PLAYERS,loud*sound.value*.01f,high,false);
    }
    private net.minecraft.world.phys.Vec3 place(Show show,float ahead,float up) {
        if (show==arena) {
            // Out of the picture of the Studio, right before the camera.
            var camera=Minecraft.getInstance().gameRenderer.mainCamera();
            return camera.position().add(net.minecraft.world.phys.Vec3.directionFromRotation(camera.xRot(),camera.yRot()).scale(1.5));
        }
        return new net.minecraft.world.phys.Vec3(show.x+show.scene.way.x*ahead,show.y+up,show.z+show.scene.way.z*ahead);
    }
    private void say(Show show,ExecutionSounds.Kind kind,float ahead,float up,float loud,float high) {
        var at=place(show,ahead,up);
        ExecutionSounds.play(kind,at.x,at.y,at.z,loud*sound.value*.01f,high);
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
        var storm=show.stage.storm();
        double t=show.t,opens=t-SukunaScene.OPEN,burst=t-show.scene.burst,fire=t-show.scene.fire-.12,blast=t-show.scene.blast;
        double all=opens>0 && opens<1.5?1.3*Math.exp(-opens*4):0;
        if (storm!=null) all+=.62*storm.shaken(t)+.10*show.scene.wild(t);
        if (blast>0) all+=1.2*Math.exp(-blast*4.5);
        if (burst>0) all+=1.1*Math.exp(-burst*6);
        if (fire>0) all+=.75*Math.exp(-fire*3.2);
        return all;
    }
    float fov(float value) { return !films()?value:angle<0?Math.min(value,78):angle; }

    // ---- The world ----
    private final SukunaStage.View look=new SukunaStage.View();
    /** The body of the victim is a part of the scene now. The own one is there as a copy. */
    boolean hides(Entity entity) {
        if (show==null) return false;
        var mc=Minecraft.getInstance();
        if (entity==mc.player) return films() || stays(mc);
        return show.victim==entity && (entity.isRemoved() || show.victim.isDeadOrDying() || show.victim.deathTime>0);
    }
    /** With the own camera behind the player the copy stands in their place, until they walk away. */
    private boolean stays(Minecraft mc) {
        return show.keeps && show.cut<0 && show.t<show.scene.end && mc.options.getCameraType()!=CameraType.FIRST_PERSON && mc.player!=null && mc.player.distanceToSqr(show.x,show.y,show.z)<.09;
    }
    private static final BlockPos.MutableBlockPos spot=new BlockPos.MutableBlockPos();
    /** The beginning of a frame, after the end of every life is known. */
    void frame(LevelRenderState state) {
        var mc=Minecraft.getInstance();
        if (enabled) {
            // Long before the first kill, so that its frame is as short as any other.
            warmUp();
            FIRST.next();
            if (sound.value>0) ExecutionSounds.frame(ExecutionSounds.DOMAIN);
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
        look.killer=films() || stays(mc)?1:0;
        look.victim=1;
        look.here=show.here();
        look.place=0;
        settings(show);
        show.stage.prepare(show.scene,show.t,look);
    }
    private void axes(Matrix4fc view) {
        look.right.set(view.m00(),view.m10(),view.m20());
        look.up.set(view.m01(),view.m11(),view.m21());
    }
    private void settings(Show show) {
        look.keeps=show.keeps;
        look.blood=what.on(BLOOD);
        look.marks=what.on(MARKS);
        look.mode=show.keeps?SukunaScene.FREE:view.value;
        look.inside=look.mode==SukunaScene.FIRST_PERSON && show.t<show.scene.end;
    }
    /** After everything that the world and the mod have drawn. */
    void paint(RenderTarget target) {
        if (show==null || target.getDepthTextureView()==null) return;
        show.stage.draw(target.getColorTextureView(),target.getDepthTextureView());
        show.stage.cover(target.getColorTextureView(),target.getDepthTextureView(),target.width,target.height);
    }
    @Override void switched() {
        if (enabled) {
            KillDuel.only(KillDuel.CUTS);
            return;
        }
        closed();
        ExecutionSounds.close(ExecutionSounds.DOMAIN);
    }
    @Override void closed() {
        watch.clear();
        finish();
        last=0;
        level=null;
    }

    // ---- The window ----
    private Show sample;
    private static Show made(Vector3f victim,float facing,PlayerSkin foe,String[] clothes,boolean brief,boolean keeps) {
        var mine=new ExecutionStage.Dress(Lobby.mine(Minecraft.getInstance()),clothes);
        var scene=new SukunaScene(ExecutionFlight.FLOOR,victim,facing,mine.slim(),brief,keeps);
        return new Show(0,0,0,scene,new SukunaStage(mine,new ExecutionStage.Dress(foe,new String[]{"diamond","diamond",null,null}),System.nanoTime()),brief,keeps);
    }
    /** The scene plays again and again on the stage, seen as the shown mode has it. */
    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.DOMAIN; }
    float stage(double dt,Vector3f from,Vector3f to) {
        if (sample!=null && (sample.t>sample.scene.over+.5 || sample.brief!=brief() || sample.keeps!=keeps())) {
            sample.stage.close();
            sample=null;
        }
        if (sample==null) sample=made(new Vector3f(1.6f,0,2.4f),2.6f,DefaultPlayerSkin.getDefaultSkin(),new String[4],brief(),keeps());
        step(sample,dt);
        if (sample.keeps || sample.t>=sample.scene.end) {
            from.set(-3.6f,1.9f,-1.2f);
            to.set(.7f,1.0f,1.2f);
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
        look.killer=look.victim=look.here=1;
        look.place=0;
        settings(sample);
        sample.stage.prepare(sample.scene,sample.t,look);
    }
    void stageDraw(RenderTarget target) {
        if (sample==null) return;
        sample.stage.draw(target.getColorTextureView(),target.getDepthTextureView());
        sample.stage.cover(target.getColorTextureView(),target.getDepthTextureView(),target.width,target.height);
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
    @Override public void arenaBegin(Vector3f from,float facing,PlayerSkin foe) {
        arenaClose();
        this.from.set(from);
        speaks=heard;
        heard=false;
        arena=made(new Vector3f(from).negate(),facing,foe,new String[4],brief(),keeps());
    }
    @Override public void arenaHeard() { heard=true; }
    @Override public void arenaAdvance(double dt,boolean runs) {
        if (sound.value>0) ExecutionSounds.frame(ExecutionSounds.DOMAIN);
        if (!runs) return;
        step(arena,dt);
        if (speaks) sounds(arena,Minecraft.getInstance().level);
    }
    @Override public double arenaTime() { return arena==null?0:arena.t; }
    @Override public double arenaAge() { return arena==null?-1:arena.t-arena.scene.burst; }
    @Override public boolean arenaOver() { return arena==null || arena.t>arena.scene.over+.25; }
    @Override public double arenaTaken() { return arena!=null && arena.t<arena.scene.end?1:0; }
    @Override public boolean arenaStale() { return arena!=null && arena.t==0 && (arena.brief!=brief() || arena.keeps!=keeps()); }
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
        look.light.set(.92f,.70f,.62f);
        look.wide=wide;
        look.killer=arena.t>0?1:0;
        look.victim=here;
        look.here=1;
        look.shade=new Matrix4f(shade).translate(from);
        look.sun=sun;
        look.place=place+1;
        settings(arena);
        look.inside&=taken>.85f;
        arena.stage.prepare(arena.scene,arena.t,look);
        look.shade=null;
        look.sun=null;
    }
    @Override public void arenaCast(RenderPass pass) { if (arena!=null) arena.stage.cast(pass); }
    @Override public void arenaDraw(GpuTextureView picture,GpuTextureView depth) { if (arena!=null) arena.stage.draw(picture,depth); }
    @Override public void arenaCover(GpuTextureView picture,GpuTextureView depth,int width,int height) { if (arena!=null) arena.stage.cover(picture,depth,width,height); }
    @Override public int arenaColor(int stop) { return stop==0?0xff2418:0xff7a5a; }
    @Override public void arenaClose() {
        if (arena==null) return;
        arena.stage.close();
        arena=null;
        if (speaks) ExecutionSounds.level(null,0);
        speaks=false;
    }
}
