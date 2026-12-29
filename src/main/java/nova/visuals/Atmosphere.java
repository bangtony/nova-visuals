package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.Future;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FogType;
import org.joml.Matrix4f;
import org.joml.Vector4fc;

/**
 * Snow, a blizzard, a light rain or an autumn of our own, instead of the weather of the game. Snow settles on the ground and on leaves,
 * whoever walks leaves footprints in it, rain makes the ground wet, and in autumn trees turn and
 * leaves come down and lie for a while. Only a picture: the blocks stay as they are.
 */
final class Atmosphere extends Panel {
    static final int GROUND=0,LEAVES=1,STEPS=2,SKY=3;
    static final int WET=0,PUDDLES=1,TREES=0,GRASS=1,FALLEN=2;
    final Choice mode=add(new Choice("mode",names("Snowfall","Blizzard","Light rain","Autumn"),icons(MenuIcon.SNOWFLAKE,MenuIcon.WIND,MenuIcon.RAIN,MenuIcon.LEAF),WeatherAir.SNOW));
    final Options lies=add(only(this::snows,new Options("lies",names("Snow on blocks","Snow on leaves","Footprints","Cloudy sky"),
            icons(MenuIcon.BLOCK,MenuIcon.LEAF,MenuIcon.WALK,MenuIcon.WEATHER),true,true,true,true)));
    final Options wet=add(only(()->mode.value==WeatherAir.DRIZZLE,new Options("wet",names("Wet blocks","Puddles","Rainy sky"),
            icons(MenuIcon.BLOCK,MenuIcon.BUCKET,MenuIcon.WEATHER),true,true,true)));
    final Options autumn=add(only(this::autumnal,new Options("autumn",names("Colored trees","Dry grass","Leaves on blocks"),
            icons(MenuIcon.FIR,MenuIcon.BLOCK,MenuIcon.LEAF),true,true,true)));
    final Slider density=add(new Slider("density","Density","%",10,100,60,5)),size=add(only(this::snows,new Slider("size","Flake size","%",50,200,100,10))),
            leaf=add(only(this::autumnal,new Slider("leaf","Leaf size","%",50,200,100,10))),
            fall=add(new Slider("fall","Fall speed","%",25,200,100,5)),wind=add(new Slider("wind","Wind","%",0,100,35,5)),
            restless=add(new Slider("restless","Changing wind","%",0,100,60,5)),fog=add(new Slider("fog","Fog","%",0,100,50,5)),
            volume=add(new Slider("volume","Volume","%",0,100,65,5)),
            settle=add(only(this::snows,new Slider("settle","Snow covers the ground in"," s",10,300,90,10))),
            turn=add(only(this::autumnal,new Slider("turn","Trees change color in"," s",10,300,60,10))),
            stay=add(only(()->autumnal() && autumn.on(FALLEN),new Slider("stay","Leaves lie for"," s",10,300,60,10)));
    private boolean snows() { return mode.value<=WeatherAir.BLIZZARD; }
    private boolean autumnal() { return mode.value==WeatherAir.AUTUMN; }
    @Override boolean folds() { return true; }

    Atmosphere() {
        super("atmosphere","Atmosphere",MenuIcon.SNOWFLAKE,
                "Real snow, a blizzard, a light rain or a colorful autumn: with settling snow, footprints, puddles, falling leaves and a wind that turns.",
                "weather snow snowfall blizzard storm rain drizzle wet puddles footprints wind fog winter autumn fall leaves сніг снігопад завірюха хуртовина дощ мокро калюжі сліди вітер зима осінь листя листопад погода атмосфера "
                        +"снег метель вьюга дождь лужи следы ветер осень листья листопад otoño hojas outono folhas jesień liście nieve lluvia neve chuva śnieg deszcz");
    }

    private WeatherAir.Wish wish(boolean on) {
        int m=mode.value;
        double speed=wind.value*.01,quick=fall.value*.01;
        return new WeatherAir.Wish(m,on,speed*(m==WeatherAir.BLIZZARD?15:m==WeatherAir.SNOW?5:m==WeatherAir.AUTUMN?4:4.5)+(m==WeatherAir.BLIZZARD?1.5:0),restless.value*.01,
                quick*(m==WeatherAir.BLIZZARD?2.1:m==WeatherAir.SNOW?1.25:m==WeatherAir.AUTUMN?1.3:9.5),m==WeatherAir.AUTUMN?turn.value:settle.value*(m==WeatherAir.BLIZZARD?.6:1),lies.on(GROUND),lies.on(LEAVES),wet.on(WET),autumn.on(TREES),autumn.on(GRASS));
    }
    /** The warm air of an autumn afternoon. */
    private static final float[] GOLD={.955f,.775f,.540f},ABOVE_GOLD={.560f,.650f,.780f};
    private static final float[][] AIR={{.755f,.795f,.855f},{.800f,.835f,.885f},{.575f,.620f,.675f}},ABOVE={{.560f,.620f,.710f},{.665f,.710f,.780f},{.400f,.445f,.515f}};
    /** The light and the thickness of the air. High is how high the sun stands, from -1 to 1. */
    private void look(WeatherStage.View v,WeatherAir air,float high) {
        float day=(float)MiniWorld.smooth((high+.27)/.42),dusk=(float)(1-MiniWorld.smooth(Math.abs(high-.02)/.30))*(float)MiniWorld.smooth((high+.24)/.2);
        double rain=air.rain,storm=air.storm*(1-rain);
        for (int k=0;k<3;k++) {
            double near=AIR[0][k]+(AIR[1][k]-AIR[0][k])*storm,top=ABOVE[0][k]+(ABOVE[1][k]-ABOVE[0][k])*storm;
            near+=(AIR[2][k]-near)*rain;
            top+=(ABOVE[2][k]-top)*rain;
            near+=(GOLD[k]-near)*air.leaf;
            top+=(ABOVE_GOLD[k]-top)*air.leaf;
            // A night with snow is never quite black.
            double night=k==0?.070:k==1?.084:.125,light=night+(1-night)*day,tint=1+dusk*(k==0?.03:k==1?-.09:-.16);
            v.air.setComponent(k,(float)(near*light*tint));
            v.above.setComponent(k,(float)(top*light*(1+dusk*(k==0?-.06:k==1?-.12:-.08))));
        }
        double thick=fog.value*.02;
        // Half of the light is gone after 95 blocks, in a blizzard after 34.
        double haze=(.0079+(.0150-.0079)*storm)*(1-rain)+.0092*rain,clumps=(.016+(.21-.016)*storm)*(1-rain)+.022*rain;
        v.haze=(float)(thick*(haze+(.0036-haze)*air.leaf));
        v.clumps=(float)(thick*(clumps+(.006-clumps)*air.leaf));
        boolean closed=mode.value==WeatherAir.DRIZZLE?wet.on(2):snows() && lies.on(SKY);
        v.overcast=closed?1:0;
        v.density=density.value*.01f*(float)(.62+.38*Math.max(storm,rain));
        v.size=(autumnal()?leaf:size).value*.01f;
        v.refill=(float)(settle.value*(1.5-.9*storm));
        v.pools=wet.on(PUDDLES)?1:0;
        v.stay=stay.value;
        v.lies=autumn.on(FALLEN);
    }

    // ---- The world ----
    private final WeatherSounds sounds=new WeatherSounds();
    private WeatherAir air=new WeatherAir();
    private WeatherStage stage;
    private Future<WeatherStage> making;
    private final WeatherStage.View view=new WeatherStage.View();
    private long last;
    private boolean ready,covered,splits;
    private float indoors;

    /** For a shader pack that does the seasons itself. Null when there is nothing to do. */
    WeatherStage running() { return splits?stage:null; }
    /** Whether the blocks themselves look different. Water only lies over the picture. */
    boolean dresses() { return splits && (air.snow>0 || air.leaves>0 || air.trees>0 || air.grass>0); }
    /** Something is still to be seen of it. A switched off one goes away softly. */
    boolean alive() { return enabled || stage!=null; }

    /** The beginning of a frame. The projection is already the one of this frame. */
    void frame(LevelRenderState state) {
        ready=covered=false;
        if (!alive()) return;
        var game=Minecraft.getInstance();
        var level=game.level;
        long now=System.nanoTime();
        double dt=last==0?0:Math.clamp((now-last)*1e-9,0.,.1);
        last=now;
        var sky=state.skyRenderState;
        if (level==null || sky.skybox!=DimensionType.Skybox.OVERWORLD || !enabled && air.gone()) {
            release();
            return;
        }
        if (stage==null) {
            // The classes and the maps come from a worker, and so the frame of the click stays as short as any other.
            if (making==null) making=Workers.POOL.submit(()->{
                for (var c:WeatherGround.CLASSES) Class.forName(c.getName());
                split(null,null,null,null);
                return new WeatherStage(true);
            });
            if (!making.isDone()) return;
            stage=PixelPatch.result(making);
            making=null;
        }
        if (!WorldShader.paints()) stage.dropMeasure();
        air.step(dt,wish(enabled));
        var camera=state.cameraRenderState;
        var eye=camera.pos;
        stage.ground.update(level,eye.x,eye.z,game.options.getEffectiveRenderDistance(),this::fresh);
        look(view,air,(float)Math.cos(sky.sunAngle));
        // The sky of the player's own choice stays.
        if (HudSettings.active(WorldEffect.SKY)) view.overcast=0;
        if (view.overcast*air.shown>.5) state.cloudColor=0;
        else if (air.leaf*air.shown>0) state.cloudColor=orange(state.cloudColor,(float)(air.leaf*air.shown));
        int bx=(int)Math.floor(eye.x),bz=(int)Math.floor(eye.z);
        boolean under=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,bx,bz)>eye.y;
        indoors+=((under?1:0)-indoors)*(float)-Math.expm1(-dt*4);
        view.indoors=indoors<.004f?0:indoors;
        view.x=eye.x;
        view.y=eye.y-level.getMinY();
        view.z=eye.z;
        view.steps=lies.on(STEPS) && lies.on(GROUND);
        var target=game.gameRenderer.mainRenderTarget();
        view.width=target.width;
        view.height=target.height;
        view.clip.set(ZoneOverlay.projection()).mul(camera.viewRotationMatrix);
        ready=stage.prepare(air,view,dt);
        splits=ready && (air.snow>0 || air.leaves>0 || air.wet>0 || air.trees>0 || air.grass>0);
    }
    /** Clouds in the light orange of autumn, as bright as the time of the day makes them. */
    private static int orange(int color,float share) {
        int bright=Math.max(color>>16&255,Math.max(color>>8&255,color&255));
        return color&0xff000000|mixed(color>>16&255,bright,share)<<16|mixed(color>>8&255,bright*.79f,share)<<8|mixed(color&255,bright*.54f,share);
    }
    private static int mixed(int from,float to,float share) { return Math.round(from+(to-from)*share); }
    private void fresh(long at) { if (stage!=null && air.snow>.2) stage.bare((int)(at>>32),(int)at); }

    /** The pass of the world, see Patches. It has to stop after the ground when there is something to lie on it. */
    RenderPass pass(CommandEncoder encoder,Supplier<String> name,GpuTextureView color,Optional<Vector4fc> clear,GpuTextureView depth,OptionalDouble far) {
        var own=encoder.createRenderPass(name,color,clear,depth,far);
        if (!splits || WorldShader.paints()) return own;
        return split(own,name,color,depth);
    }
    private static SplitPass split(RenderPass own,Supplier<String> name,GpuTextureView color,GpuTextureView depth) {
        return new SplitPass(own,()->{
            var next=RenderSystem.getDevice().createCommandEncoder().createRenderPass(name,color,Optional.empty(),depth,OptionalDouble.empty());
            RenderSystem.bindDefaultUniforms(next);
            return next;
        });
    }
    private final Runnable ground=()->cover(Minecraft.getInstance().gameRenderer.mainRenderTarget());
    /** Only the ground is there, nobody stands on it yet. */
    void ground(RenderPass pass) {
        if (splits && !covered && pass instanceof SplitPass split) split.between(ground);
    }
    /** At the latest when the world is done, for example over the picture of a pack. */
    void cover(RenderTarget target) {
        if (!splits || covered || !fits(target)) return;
        covered=true;
        stage.cover(air,target.getColorTexture(),target.getColorTextureView(),target.getDepthTextureView(),Seasons.seen);
    }
    private boolean fits(RenderTarget target) { return ready && target.width==view.width && target.height==view.height && target.getDepthTextureView()!=null; }
    private boolean clear(LevelRenderState state) {
        var camera=state.cameraRenderState;
        return camera.fogType==FogType.NONE && !camera.entityRenderState.doesMobEffectBlockSky;
    }
    /** The finished picture of a shader pack, before anything of ours is in it. */
    void measure(RenderTarget target) { if (ready && fits(target)) stage.measure(view,target.getColorTexture(),target.getColorTextureView(),target.getDepthTextureView(),air.litter>0); }
    void air(LevelRenderState state,RenderTarget target) {
        if (!ready) return;
        cover(target);
        if (fits(target) && clear(state)) stage.air(air,view,target.getColorTextureView(),target.getDepthTextureView());
    }
    void falling(LevelRenderState state,RenderTarget target) {
        if (ready && fits(target) && clear(state)) stage.fall(air,target.getColorTextureView(),target.getDepthTextureView());
    }

    // ---- What the game itself would show and play ----
    boolean hidesWeather(ClientLevel level) { return enabled && level.dimensionType().skybox()==DimensionType.Skybox.OVERWORLD; }
    /** The splashes of its own rain, and its green leaves in autumn. */
    boolean hides(ParticleOptions particle) {
        return particle.getType()==ParticleTypes.RAIN || mode.value==WeatherAir.AUTUMN && particle.getType()==ParticleTypes.TINTED_LEAVES;
    }
    boolean hides(SoundInstance sound) {
        // Our rain has its own event id. Suppress duplicate vanilla rain even in drizzle mode.
        var id=sound.getIdentifier();
        if (id.equals(SoundEvents.WEATHER_RAIN.location()) || id.equals(SoundEvents.WEATHER_RAIN_ABOVE.location())) return true;
        // Follow actual step events, including remote players. Footprint rendering is an independent option.
        if (stage==null || air.snow<.08 || volume.value==0 || !lies.on(GROUND) || !effective()
                || sound.getSource()!=SoundSource.PLAYERS || sound.isRelative() || sound.isLooping()
                || !id.getNamespace().equals("minecraft") || !id.getPath().startsWith("block.") || !id.getPath().endsWith(".step")
                || id.equals(SoundEvents.SNOW_STEP.location()) || id.equals(SoundEvents.POWDER_SNOW_STEP.location())) return false;
        var game=Minecraft.getInstance();
        if (!game.isSameThread() || game.level==null || !hidesWeather(game.level)) return false;
        double x=sound.getX(), y=sound.getY(), z=sound.getZ();
        int top=surface(game.level,x,y,z);
        if (top==Integer.MIN_VALUE) return false;
        var floor=game.level.getBlockState(spot.set(x,top-1,z));
        if (floor.isAir() || !floor.getFluidState().isEmpty() || floor.getLightEmission()>=12) return false;
        float cover=(float)MiniWorld.smooth(Math.min(1,air.snow*2));
        float strength=volume.value*.01f;
        float pitch=(float)(1.08-.18*cover+.14*(chance()-.5));
        var snow=new SimpleSoundInstance(SoundEvents.SNOW_STEP,SoundSource.PLAYERS,
                (.09f+.25f*cover)*strength,pitch,SoundInstance.createUnseededRandom(),x,y,z);
        // Keep the underlying step audible through thin snow. Never swallow a step if playback failed.
        var played=game.getSoundManager().play(snow);
        return played==SoundEngine.PlayResult.STARTED && cover>.55f && strength>=.25f;
    }

    private int surface(ClientLevel level,double x,double y,double z) {
        int top=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,(int)Math.floor(x),(int)Math.floor(z));
        return Math.abs(y-top)<=1.05 && level.getBrightness(LightLayer.BLOCK,spot.set(x,y,z))<13?top:Integer.MIN_VALUE;
    }

    // ---- Footprints ----
    private static final class Walker {
        double x,z;
        float turn;
        int side=1,seen;
        boolean flew;
    }
    private final Int2ObjectOpenHashMap<Walker> walkers=new Int2ObjectOpenHashMap<>();
    private int ticks;
    private final BlockPos.MutableBlockPos spot=new BlockPos.MutableBlockPos();

    @Override void tick(Minecraft game) {
        var level=game.level;
        if (level!=null && stage!=null) sounds.tick(game,air,density.value,volume.value,indoors);
        else sounds.close();
        if (level==null || stage==null || air.snow<.08 || !lies.on(STEPS) || !lies.on(GROUND)) {
            if (!walkers.isEmpty()) walkers.clear();
            return;
        }
        ticks++;
        var eye=game.gameRenderer.mainCamera().position();
        for (var entity:level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity) || entity.distanceToSqr(eye)>29*29 || entity.isSpectator() || entity.isPassenger()) continue;
            walk(level,entity);
        }
        if (ticks%40==0) walkers.values().removeIf(w->w.seen<ticks-40);
    }
    private void walk(ClientLevel level,Entity entity) {
        var w=walkers.get(entity.getId());
        double x=entity.getX(),z=entity.getZ();
        if (w==null) {
            walkers.put(entity.getId(),w=new Walker());
            w.x=x;
            w.z=z;
            w.turn=(float)Math.toRadians(entity.getYRot()+90);
        }
        w.seen=ticks;
        double dx=x-w.x,dz=z-w.z,way=Math.hypot(dx,dz);
        boolean stands=entity.onGround() && !entity.isInWater();
        if (!stands || way>4) {
            w.flew|=!stands;
            w.x=x;
            w.z=z;
            return;
        }
        float big=Math.clamp(entity.getBbWidth()/.6f,.35f,2.4f);
        boolean fast=entity.isSprinting(),careful=entity.isCrouching();
        if (w.flew) {
            // Whoever lands comes down with both feet.
            w.flew=false;
            float turn=(float)Math.toRadians(entity.getYRot()+90);
            for (int side=-1;side<=1;side+=2) print(level,entity,x,z,turn,side,big,1.12f,.75f,.02f);
            w.x=x;
            w.z=z;
            return;
        }
        // The steps are not equally long either.
        double stride=(fast?1.02:careful?.46:.70)*Math.sqrt(big)*(.92+.16*chance());
        if (way<stride) return;
        w.turn=(float)Math.atan2(dz,dx);
        int count=Math.min(4,(int)(way/stride));
        for (int i=1;i<=count;i++) {
            w.side=-w.side;
            print(level,entity,w.x+dx/way*stride*i,w.z+dz/way*stride*i,w.turn,w.side,big,careful?.72f:fast?1.08f:.94f,fast?.85f:.45f,fast?.10f:.045f);
        }
        w.x+=dx/way*stride*count;
        w.z+=dz/way*stride*count;
    }
    private static double chance() { return Math.random(); }
    private void print(ClientLevel level,Entity entity,double x,double z,float turn,int side,float big,float deep,float rim,float smear) {
        // Only where snow can lie: under the open sky and on the ground, not in a cave below it.
        double y=entity.getY();
        if (surface(level,x,y,z)==Integer.MIN_VALUE) return;
        step(stage,x,z,turn,side,big,deep*(float)Math.min(1,.35+air.snow),rim,smear);
    }
    /** One foot. Every one of them is a little different from all others. */
    private static void step(WeatherStage stage,double x,double z,float turn,int side,float big,float deep,float rim,float smear) {
        double apart=.135*big*(.80+.45*chance())*side,ahead=.05*(chance()-.5)*big;
        double px=x-Math.sin(turn)*apart+Math.cos(turn)*ahead,pz=z+Math.cos(turn)*apart+Math.sin(turn)*ahead;
        float outward=side*(float)(.05+.16*chance())+(float)(.14*(chance()-.5));
        stage.print(px,pz,turn+outward,.37f*big*(float)(.92+.17*chance()),.265f*big*(float)(.90+.22*chance()),
                Math.min(1,deep*(float)(.80+.28*chance())),rim*(float)(.45+.8*chance()),smear*(float)(.2+1.5*chance()*chance()));
    }

    @Override void switched() {
        if (!effective()) sounds.close();
    }

    private void release() {
        sounds.close();
        if (stage!=null) stage.close();
        stage=null;
        ready=splits=false;
        last=0;
        indoors=0;
        walkers.clear();
    }
    @Override void closed() {
        release();
        air=new WeatherAir();
        previewClosed();
    }

    // ---- The window ----
    private WeatherStage sample;
    private WeatherAir sampleAir;
    private final WeatherStage.View sampleView=new WeatherStage.View();
    private Object land;
    private double stepped;
    private int foot=1;
    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.WEATHER; }

    /** The same weather over the land of the window. There snow settles in seconds. False while something is still on its way. */
    boolean stage(Object land,java.nio.ByteBuffer ground,int side,double dt,Matrix4f clip,double x,double y,double z,int width,int height,float high,float[] lamp) {
        if (sample==null) {
            sample=new WeatherStage(false);
            sampleAir=new WeatherAir();
            sampleAir.shown=1;
            // Here some leaves lie from the beginning.
            sampleAir.litter=mode.value==WeatherAir.AUTUMN?1:0;
            sampleAir.season=40;
            this.land=null;
        }
        if (this.land!=land) {
            sample.ground.land(ground,side);
            this.land=land;
        }
        var w=wish(true);
        sampleAir.step(dt,new WeatherAir.Wish(w.mode(),true,w.wind(),w.restless(),w.fall(),7,w.ground(),w.leaves(),w.wet(),w.trees(),w.grass()));
        var v=sampleView;
        look(v,sampleAir,high);
        // The land is smaller than the world, so its air is thicker.
        v.haze*=2.2f;
        v.clumps*=1.8f;
        v.refill=9;
        v.stay=Math.min(v.stay,40);
        v.x=x;
        v.y=y;
        v.z=z;
        v.width=width;
        v.height=height;
        v.lamp.set(lamp[0],lamp[1],lamp[2]);
        v.steps=lies.on(STEPS) && lies.on(GROUND);
        v.clip.set(clip);
        return sample.prepare(sampleAir,v,dt);
    }
    /** The runner of the window has come this far on the way. */
    void sampleStep(double walked,double x,double z,float turn) {
        if (sample==null || sampleAir.snow<.15 || walked-stepped>-.001 && walked-stepped<.86) return;
        stepped=walked;
        foot=-foot;
        step(sample,x,z,turn,foot,1,1,.6f,.06f);
    }
    void sampleGround(RenderTarget t) { sample.cover(sampleAir,t.getColorTexture(),t.getColorTextureView(),t.getDepthTextureView(),false); }
    void sampleAir(RenderTarget t) {
        sample.air(sampleAir,sampleView,t.getColorTextureView(),t.getDepthTextureView());
        sample.fall(sampleAir,t.getColorTextureView(),t.getDepthTextureView());
    }
    @Override void previewClosed() {
        if (sample!=null) sample.close();
        sample=null;
        sampleAir=null;
        land=null;
    }
}
