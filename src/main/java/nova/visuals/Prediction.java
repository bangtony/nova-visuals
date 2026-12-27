package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.Future;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** The way of an arrow, a trident or a thrown item before it is shot, and the place that it hits. */
final class Prediction extends Panel {
    static final int MARKER=0,TARGET=1,DISTANCE=2;
    final Choice style=add(new Choice("style",names("Line","Dashes","Dots"),icons(MenuIcon.ARC,MenuIcon.TRAILS,MenuIcon.DOT),0));
    final Options what=add(new Options("what",names("Landing mark","Target box","Distance"),icons(MenuIcon.TARGET,MenuIcon.HITBOX,MenuIcon.PIN),true,true,true));
    final Slider width=add(new Slider("width","Width","%",40,250,100,10));
    final Slider opacity=add(new Slider("opacity","Opacity","%",20,100,90,5));
    final Tint tint=add(new Tint("color"));

    Prediction() {
        super("prediction","Prediction",MenuIcon.ARC,
                "Show the way of arrows, tridents, potions and thrown items, and the place they hit.",
                "trajectory projectile path arrow bow crossbow trident snowball potion aim landing траєкторія стріла лук траектория снаряд попадание");
        what.restrict(TARGET,DISTANCE);
    }

    // ---- The picture ----
    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/shot");
    private static RenderPipeline pipeline(String name,CompareOp depth,boolean hidden) {
        var builder=RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/"+name))
                .withVertexShader(SHADER).withFragmentShader(SHADER)
                .withBindGroupLayout(BindGroupLayout.builder()
                        .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                        .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                        .withUniform("Shot",UniformType.UNIFORM_BUFFER).build())
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withDepthStencilState(new DepthStencilState(depth,false))
                .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
                .withCull(false);
        if (hidden) builder.withShaderDefine("HIDDEN");
        return builder.build();
    }
    static final RenderPipeline SHOWN=pipeline("shot",CompareOp.GREATER_THAN_OR_EQUAL,false);
    /** What lies behind a wall, much dimmer. */
    static final RenderPipeline HIDDEN=pipeline("shot_hidden",CompareOp.LESS_THAN,true);

    // Repeated in shot.vsh: the pieces of the line, the mark, the edges of the box.
    private static final int POINTS=64,QUADS=POINTS-1+1+12,MOST=3,PART=1280;

    /** One way on the screen. */
    private static final class Shot {
        final ShotPath path=new ShotPath();
        final float[] points=new float[4*POINTS],normal={0,1,0},turn={1,0,0};
        ShotPath.Hit hit;
        Future<ShotPath.Hit> job;
        /** What was in the boxes when the search began, and when the last one did. */
        List<Entity> asked=List.of(),known=List.of();
        double x,y,z,end;
        /** How many dashes the line has. */
        float dashes;
        float shown,boxed;
        Entity target;
        AABB box;
        void forget() {
            hit=null;
            job=null;
            target=null;
            box=null;
            known=asked=List.of();
            shown=boxed=0;
        }

        /**
         * The points of the line around the eye. The hand is relative to the start, null lets the line start there. With the view
         * of the first person the line is an arc.
         */
        void line(double ex,double ey,double ez,Vector3f hand,Matrix4f view,float blend) {
            float k=hand==null?0:hand.length(),first=0,length=0,lastX=0,lastY=0,lastZ=0;
            for (int i=0;i<POINTS;i++) {
                float t=i/(POINTS-1f);
                double tick=end*(view==null?t:t*t);
                float px=(float)(path.at(tick,0)-ex),py=(float)(path.at(tick,1)-ey),pz=(float)(path.at(tick,2)-ez),scale=1;
                if (hand!=null && view==null) {
                    float b=1-Math.min(1,(float)tick/blend);
                    b*=b*b;
                    px+=hand.x*b;
                    py+=hand.y*b;
                    pz+=hand.z*b;
                } else if (hand!=null) {
                    // The real way lies in one plane with the eye. On the screen it would run to the crosshair and drop from there
                    // at a right angle, so the line comes from the hand in one round arc and joins it at the end. See pearl.vsh.
                    float far=Mth.length(px,py,pz);
                    if (i==0) first=far;
                    float b=1-Math.min(1,(float)tick/blend);
                    b*=b*b;
                    float q=1-t,q5=q*q*q*q*q,wide=(far+k*b)/(first+k);
                    float ahead=(hand.x*view.m02()+hand.y*view.m12()+hand.z*view.m22())*b;
                    float right=(hand.x*view.m00()+hand.y*view.m10()+hand.z*view.m20())*q*wide,up=(hand.x*view.m01()+hand.y*view.m11()+hand.z*view.m21())*q5*wide;
                    px+=ahead*view.m02()+right*view.m00()+up*view.m01();
                    py+=ahead*view.m12()+right*view.m10()+up*view.m11();
                    pz+=ahead*view.m22()+right*view.m20()+up*view.m21();
                    // Beside the real way a wall may stand. The same picture closer to the eye does not run into it.
                    float beside=(float)Math.hypot(right,up);
                    scale=1-Math.min(.95f,1-Math.min(1,.7f/Math.max(beside,1e-4f)));
                }
                if (i>0) length+=Mth.length(px-lastX,py-lastY,pz-lastZ);
                lastX=px;
                lastY=py;
                lastZ=pz;
                float far=Math.max(1e-3f,Mth.length(px,py,pz));
                // The next block no longer cuts the end of the line.
                scale=Math.min(scale,1-Math.min(.3f,.5f*(float)Math.clamp((tick-end+4)/3,0.,1.)/far));
                points[4*i]=px;
                points[4*i+1]=py;
                points[4*i+2]=pz;
                points[4*i+3]=scale;
            }
            dashes=view!=null?Math.clamp(5+3.2f*(float)Math.sqrt(end),6f,30f):Math.clamp(length/.55f,4f,60f);
        }
        /** Turns the mark to the surface, together with its pattern. */
        void lean(float k) {
            blend(normal,(float)hit.nx(),(float)hit.ny(),(float)hit.nz(),k);
            float along=turn[0]*normal[0]+turn[1]*normal[1]+turn[2]*normal[2];
            for (int i=0;i<3;i++) turn[i]-=along*normal[i];
            float l=Mth.length(turn[0],turn[1],turn[2]);
            if (l<.05f) {
                boolean flat=Math.abs(normal[1])>.9f;
                turn[0]=flat?1:-normal[2];
                turn[1]=0;
                turn[2]=flat?0:normal[0];
                l=Mth.length(turn[0],turn[1],turn[2]);
            }
            for (int i=0;i<3;i++) turn[i]/=l;
        }
        private static void blend(float[] normal,float x,float y,float z,float k) {
            normal[0]+=(x-normal[0])*k;
            normal[1]+=(y-normal[1])*k;
            normal[2]+=(z-normal[2])*k;
            float l=Mth.length(normal[0],normal[1],normal[2]);
            if (l<.05f) {
                normal[0]=x;
                normal[1]=y;
                normal[2]=z;
            } else for (int i=0;i<3;i++) normal[i]/=l;
        }
    }

    private static float smooth(float t) { return t*t*(3-2*t); }
    private void write(ByteBuffer out,int at,Shot shot,double ex,double ey,double ez,float alpha,float thick,float far,float size,boolean preview,float time) {
        out.position(at);
        for (float f:shot.points) out.putFloat(f);
        int rgb=tint.rgb();
        four(out,(rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,alpha*opacity.value*.01f);
        four(out,thick*width.value*.01f,far*width.value*.01f,style.value,time);
        four(out,(float)(shot.x-ex),(float)(shot.y-ey),(float)(shot.z-ez),size);
        four(out,shot.normal[0],shot.normal[1],shot.normal[2],what.on(MARKER) && shot.hit!=null && shot.hit.surface()?smooth(shot.shown):0);
        four(out,shot.turn[0],shot.turn[1],shot.turn[2],preview?1:0);
        var box=shot.box;
        float boxed=what.on(TARGET) && box!=null?smooth(shot.boxed):0;
        float dashes=shot.dashes*(style.value==2?1.7f:1);
        if (boxed==0) {
            four(out,0,0,0,0);
            four(out,0,0,0,dashes);
        } else {
            // It closes around the target.
            double grow=.06+.35*(1-boxed);
            four(out,(float)(box.minX-ex-grow),(float)(box.minY-ey-grow),(float)(box.minZ-ez-grow),boxed);
            four(out,(float)(box.maxX-ex+grow),(float)(box.maxY-ey+grow),(float)(box.maxZ-ez+grow),dashes);
        }
    }
    private static void four(ByteBuffer out,float a,float b,float c,float d) { out.putFloat(a).putFloat(b).putFloat(c).putFloat(d); }

    // ---- What would be shot ----
    private ShotPath.Kind kind=ShotPath.Kind.ARROW;
    private double speed;
    private float tilt,fan;
    private boolean moves;
    private int count;
    private ItemStack charged;
    private int arrows;
    private boolean ready(ShotPath.Kind kind,double speed,float tilt,boolean moves,int count) {
        this.kind=kind;
        this.speed=speed;
        this.tilt=tilt;
        this.moves=moves;
        this.count=count;
        return true;
    }
    /** Reads the item. False when it would shoot nothing now. */
    private boolean reads(LocalPlayer player,ItemStack stack,boolean using,float partial) {
        if (stack.isEmpty()) return false;
        if (stack.is(Items.BOW)) {
            if (!using) return false;
            float t=(player.getTicksUsingItem()+partial)/20,power=Math.min(1,(t*t+2*t)/3);
            return power>=.1f && ready(ShotPath.Kind.ARROW,3*power,0,true,1);
        }
        if (stack.is(Items.CROSSBOW)) {
            if (stack!=charged) {
                charged=stack;
                var loaded=stack.get(DataComponents.CHARGED_PROJECTILES);
                // A rocket flies straight on and has its own fire.
                arrows=loaded==null || loaded.isEmpty() || loaded.contains(Items.FIREWORK_ROCKET)?0:Math.min(MOST,loaded.size());
            }
            return arrows>0 && ready(ShotPath.Kind.ARROW,3.15,0,false,arrows);
        }
        if (stack.is(Items.TRIDENT))
            return using && player.getTicksUsingItem()>=3 && EnchantmentHelper.getTridentSpinAttackStrength(stack,player)<=0 && ready(ShotPath.Kind.TRIDENT,2.5,0,true,1);
        if (stack.is(Items.SPLASH_POTION) || stack.is(Items.LINGERING_POTION)) return ready(ShotPath.Kind.POTION,.5,-20,true,1);
        if (stack.is(Items.EXPERIENCE_BOTTLE)) return ready(ShotPath.Kind.BOTTLE,.7,-20,true,1);
        if (stack.is(Items.WIND_CHARGE)) return ready(ShotPath.Kind.WIND,1.5,0,true,1);
        // Pearl Helper has its own way for the pearls.
        if (stack.is(Items.SNOWBALL) || stack.is(Items.EGG) || stack.is(Items.BLUE_EGG) || stack.is(Items.BROWN_EGG)
                || stack.is(Items.ENDER_PEARL) && !PearlHelper.effective()) return ready(ShotPath.Kind.THROWN,1.5,0,true,1);
        return false;
    }

    // ---- The game. Main thread ----
    private static final double[] NOBODY=new double[0];
    private final Shot[] shots={new Shot(),new Shot(),new Shot()};
    private MappableRingBuffer buffer;
    private ClientLevel level;
    private float fade;
    private long last;
    private double clock,eyes=Double.NaN,lift;
    private int tick;
    private double beforeX,beforeY,beforeZ,afterX,afterY,afterZ;
    private boolean right=true;
    private double[] bodies=NOBODY;
    private List<Entity> around=List.of();
    private final Vector3f hand=new Vector3f(),axis=new Vector3f(),way=new Vector3f();
    private final double[] from=new double[3];

    @Override void switched() { closed(); }
    @Override void closed() {
        for (var shot:shots) shot.forget();
        if (buffer!=null) buffer.close();
        buffer=null;
        level=null;
        charged=null;
        around=List.of();
        bodies=NOBODY;
        fade=0;
        last=0;
        eyes=Double.NaN;
        tag.rest();
    }

    @Override void draw(LevelRenderState state,RenderTarget target) {
        var game=Minecraft.getInstance();
        var player=game.player;
        if (player==null || game.level==null) return;
        if (level!=game.level) {
            closed();
            level=game.level;
        }
        float partial=game.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        boolean using=player.isUsingItem();
        ItemStack main=player.getMainHandItem(),other=player.getOffhandItem();
        boolean aims=player.isAlive() && !player.isSpectator() && game.getCameraEntity()==player && !Freelook.active();
        if (aims) {
            boolean first=reads(player,main,using && player.getUsedItemHand()==net.minecraft.world.InteractionHand.MAIN_HAND,partial);
            aims=first || reads(player,other,using && player.getUsedItemHand()==net.minecraft.world.InteractionHand.OFF_HAND,partial);
            if (aims) right=player.getMainArm()==HumanoidArm.RIGHT==first;
        }
        if (!aims && fade==0) {
            last=0;
            return;
        }
        long now=System.nanoTime();
        float dt=last==0 || game.isPaused()?0:(float)Math.clamp((now-last)*1e-9,0.,.1);
        last=now;
        clock=(clock+dt)%4096;
        if (aims) {
            if (shots[0].hit!=null) fade=Math.min(1,fade+dt/.14f);
        } else fade=Math.max(0,fade-dt/.16f);
        if (fade==0 && !aims) {
            for (var shot:shots) shot.forget();
            eyes=Double.NaN;
            return;
        }
        boolean step=player.tickCount!=tick;
        if (step) {
            tick=player.tickCount;
            beforeX=afterX;
            beforeY=afterY;
            beforeZ=afterZ;
            afterX=player.getX()-player.xo;
            afterY=player.getY()-player.yo;
            afterZ=player.getZ()-player.zo;
            // A teleport is not a run-up.
            if (afterX*afterX+afterY*afterY+afterZ*afterZ>25) afterX=afterY=afterZ=0;
        }
        // The server adds the movement of the player and starts the shot a little below the eyes.
        double height=player.getEyeHeight(),up=moves && !player.onGround()?Mth.lerp(partial,beforeY,afterY):0;
        if (Double.isNaN(eyes)) {
            eyes=height;
            lift=up;
        }
        eyes+=(height-eyes)*(1-Math.exp(-dt*18));
        lift+=(up-lift)*(1-Math.exp(-dt*20));
        double mx=moves?Mth.lerp(partial,beforeX,afterX):0,mz=moves?Mth.lerp(partial,beforeZ,afterZ):0;
        from[0]=Mth.lerp(partial,player.xo,player.getX());
        from[1]=Mth.lerp(partial,player.yo,player.getY())+eyes-(kind==ShotPath.Kind.WIND?0:.1);
        from[2]=Mth.lerp(partial,player.zo,player.getZ());
        double pitch=Math.toRadians(player.getViewXRot(partial)),yaw=Math.toRadians(player.getViewYRot(partial));
        // A thrown bottle goes up a little. The direction gets its length only after that.
        way.set((float)(-Math.sin(yaw)*Math.cos(pitch)),(float)-Math.sin(pitch+Math.toRadians(tilt)),(float)(Math.cos(yaw)*Math.cos(pitch))).normalize();
        axis.set((float)(-Math.sin(yaw)*Math.sin(pitch)),(float)Math.cos(pitch),(float)(Math.cos(yaw)*Math.sin(pitch)));
        if (step) around(player);
        PearlRenderer.hand(game,state,right,partial,from[0],from[1],from[2],eyes,hand);
        var eye=state.cameraRenderState.pos;
        var view=state.cameraRenderState.viewRotationMatrix;
        boolean near=state.cameraRenderState.isFirstPerson;
        int drawn=0;
        for (int i=0;i<count;i++) {
            var shot=shots[i];
            // The arrows of a multishot leave to both sides.
            var ahead=i==0?way:new Vector3f(way).rotateAxis((float)Math.toRadians(i==1?-10:10),axis.x,axis.y,axis.z);
            double vx=ahead.x*speed+mx,vy=ahead.y*speed+lift,vz=ahead.z*speed+mz;
            aim(shot,vx,vy,vz,aims,partial,dt);
            if (shot.hit==null) continue;
            shot.line(eye.x,eye.y,eye.z,near || i==0?hand:null,near?view:null,near?5:1.5f);
            drawn++;
        }
        for (int i=count;i<MOST;i++) shots[i].forget();
        if (drawn==0 || fade==0 || target.getColorTextureView()==null || target.getDepthTextureView()==null) return;
        if (buffer==null) buffer=new MappableRingBuffer(()->"Nova shots",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_MAP_WRITE,PART*MOST);
        else buffer.rotate();
        try (var mapped=buffer.currentBuffer().map(false,true)) {
            for (int i=0;i<count;i++) {
                var shot=shots[i];
                if (shot.hit==null) continue;
                float away=(float)Math.sqrt(eye.distanceToSqr(shot.x,shot.y,shot.z));
                write(mapped.data(),PART*i,shot,eye.x,eye.y,eye.z,smooth(fade),.0105f,.0014f,.24f+.0125f*away,false,(float)clock);
            }
        }
        EffectQuads.prepare(6*QUADS);
        var projection=RenderSystem.getDynamicUniforms().writeTransform(ZoneOverlay.projection()).slice(0,64);
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova shots",target.getColorTextureView(),Optional.empty(),
                target.getDepthTextureView(),OptionalDouble.empty())) {
            var turned=RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy());
            for (int hidden=ServerPolicy.limited(TrackerDialog.Widget.PREDICTION)?0:1;hidden>=0;hidden--) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(hidden==1?HIDDEN:SHOWN));
                pass.setUniform("Projection",projection);
                pass.setUniform("DynamicTransforms",turned);
                for (int i=0;i<count;i++) if (shots[i].hit!=null) {
                    pass.setUniform("Shot",buffer.currentBuffer().slice(PART*i,PART));
                    EffectQuads.draw(pass,6*QUADS);
                }
            }
        }
    }

    private void aim(Shot shot,double vx,double vy,double vz,boolean search,float partial,float dt) {
        if (shot.job!=null && shot.job.isDone()) {
            try {
                var next=shot.job.get();
                var old=shot.hit;
                shot.hit=next;
                shot.known=shot.asked;
                // Another surface far away: the mark opens there anew.
                if (old!=null && (old.nx()!=next.nx() || old.ny()!=next.ny() || Math.abs(old.ticks()-next.ticks())>1.5)
                        && square(old.x()-next.x(),old.y()-next.y(),old.z()-next.z())>9) shot.shown=Math.min(shot.shown,.25f);
            } catch (Exception replaced) {
                // A chunk was replaced while it was being read. The next search comes with the next frame.
            }
            shot.job=null;
        }
        if (search && shot.job==null) {
            var world=level;
            var kind=this.kind;
            var bodies=this.bodies;
            double x=from[0],y=from[1],z=from[2];
            shot.asked=around;
            shot.job=Workers.POOL.submit(()->ShotPath.trace(world,kind,x,y,z,vx,vy,vz,bodies));
        }
        var hit=shot.hit;
        if (hit==null) return;
        shot.end=Math.max(.02,shot.path.fly(kind,from[0],from[1],from[2],vx,vy,vz,hit));
        boolean fresh=shot.shown==0;
        shot.shown=Math.min(1,shot.shown+dt/.18f);
        shot.x=shot.path.at(shot.end,0);
        shot.y=shot.path.at(shot.end,1);
        shot.z=shot.path.at(shot.end,2);
        shot.lean(fresh?1:1-(float)Math.exp(-dt*18));
        var target=hit.body()>=0 && hit.body()<shot.known.size()?shot.known.get(hit.body()):null;
        if (target!=null && target.isRemoved()) target=null;
        if (target!=null && target!=shot.target) shot.boxed=0;
        if (target!=null) shot.target=target;
        shot.boxed=target==null?Math.max(0,shot.boxed-dt/.14f):Math.min(1,shot.boxed+dt/.16f);
        if (shot.target==null) return;
        if (shot.boxed==0) {
            shot.target=null;
            shot.box=null;
            return;
        }
        var at=shot.target.getPosition(partial);
        shot.box=shot.target.getBoundingBox().move(at.x-shot.target.getX(),at.y-shot.target.getY(),at.z-shot.target.getZ());
    }
    private static double square(double x,double y,double z) { return x*x+y*y+z*z; }

    /** Everything alive near the ways that can stop a shot. Once per tick. */
    private void around(LocalPlayer player) {
        var area=new AABB(from[0],from[1],from[2],from[0],from[1],from[2]).inflate(5);
        boolean known=false;
        for (int i=0;i<count;i++) {
            var shot=shots[i];
            if (shot.hit==null) continue;
            known=true;
            double top=shot.path.at(shot.end*.5,1);
            area=area.minmax(new AABB(shot.x,Math.max(shot.y,top),shot.z,shot.x,shot.y,shot.z).inflate(4));
        }
        if (!known) area=area.inflate(40);
        boolean restricted=ServerPolicy.limited(TrackerDialog.Widget.PREDICTION);
        around=level.getEntities(player,area,e->e.canBeHitByProjectile() && !e.isPassengerOfSameVehicle(player)
                && (!restricted || !e.isInvisibleTo(player) && player.hasLineOfSight(e)));
        if (around.isEmpty()) {
            bodies=NOBODY;
            return;
        }
        var out=new double[6*around.size()];
        for (int i=0;i<around.size();i++) {
            var box=around.get(i).getBoundingBox();
            out[6*i]=box.minX;
            out[6*i+1]=box.minY;
            out[6*i+2]=box.minZ;
            out[6*i+3]=box.maxX;
            out[6*i+4]=box.maxY;
            out[6*i+5]=box.maxZ;
        }
        bodies=out;
    }

    // ---- The card at the place that is hit ----
    private final HudTag tag=new HudTag(),sampleTag=new HudTag();
    private final HudSpace.Spot spot=new HudSpace.Spot();
    private int metres=-1,tenths=-1;
    private String distance="",time="";
    @Override void render(GuiGraphicsExtractor g,DeltaTracker delta) {
        if (fade==0 && !tag.follow(false)) return;
        var game=Minecraft.getInstance();
        if (game.player==null || game.gameRenderer.gameRenderState().guiRenderState.isHudHidden || game.gui.screen() instanceof NovaScreen) return;
        var shot=shots[0];
        var hit=shot.hit;
        if (!tag.follow(what.on(DISTANCE) && fade>.5f && hit!=null && hit.surface())) return;
        int w=g.guiWidth(),h=g.guiHeight();
        if (!HudSpace.begin(w,h)) return;
        boolean boxed=what.on(TARGET) && shot.box!=null;
        double y=boxed?shot.box.maxY+.35:shot.y+.45;
        if (!HudSpace.at(shot.x,y,shot.z,1,spot)) return;
        float s=EnemyHud.unit(w,h)*(float)Math.clamp(16/Math.max(spot.far,1),.78,1.);
        label(g,tag,Math.sqrt(square(shot.x-from[0],shot.y-from[1],shot.z-from[2])),shot.end/20,spot.x,spot.y-HudTag.H*s-6*s,s,1);
    }
    private void label(GuiGraphicsExtractor g,HudTag tag,double far,double seconds,float x,float y,float s,double opacity) {
        int m=(int)Math.round(far),t=(int)Math.round(seconds*10);
        if (m!=metres) distance=(metres=m)+(Lang.cyrillic()?" м":" m");
        if (t!=tenths) {
            tenths=t;
            time=t/10+"."+t%10+(Lang.cyrillic()?" с":" s");
        }
        var style=HudSettings.style();
        tag.draw(g,kind.icon,distance,time,HudTag.accent(style,tint.rgb()),HudPaint.ink(style.light()),x,y,s,opacity,0);
    }

    // ---- The preview: a half drawn bow in the small world ----
    private Shot sample;
    private MappableRingBuffer sampleBuffer;
    static final float BOW_X=20.6f,BOW_Z=24.2f,GOAL_X=21.6f,GOAL_Z=16.3f;
    /** Where the archer of the scene looks: the turn of the body and the pitch. */
    static float pitch(double time) { return (float)Math.toRadians(-24-11*Math.sin(time*.62)-3*Math.sin(time*1.37)); }
    private static float turn(double time) { return .127f+.10f*(float)Math.sin(time*.43); }
    static float bodyTurn(double time) { return (float)Math.PI-turn(time); }
    /** Where the arrow points, and the middle of the bow. */
    static Vector3f ahead(double time) {
        double p=pitch(time),a=turn(time);
        return new Vector3f((float)(Math.sin(a)*Math.cos(p)),(float)-Math.sin(p),(float)(-Math.cos(a)*Math.cos(p)));
    }
    static Vector3f bow(double time) {
        double a=turn(time);
        return ahead(time).mul(.60f).add(BOW_X+.14f*(float)Math.cos(a),MiniWorld.GROUND+1.33f,BOW_Z+.14f*(float)Math.sin(a));
    }
    /** Before the pass of the scene. */
    void stage(double time,double ex,double ey,double ez) {
        final float ground=MiniWorld.GROUND;
        if (sample==null) sample=new Shot();
        var shot=sample;
        kind=ShotPath.Kind.ARROW;
        var ahead=ahead(time);
        final double v=.72;
        double x=BOW_X,y=ground+1.52,z=BOW_Z,vx=ahead.x*v,vy=ahead.y*v,vz=ahead.z*v;
        var goal=new double[]{GOAL_X-.3,ground,GOAL_Z-.3,GOAL_X+.3,ground+1.8,GOAL_Z+.3};
        var hit=shot.path.trace(kind,x,y,z,vx,vy,vz,goal,ground-20,(px,py,pz)->false,(fx,fy,fz,sx,sy,sz,face)->{
            // The ground, then the front of the house.
            if (sy<0 && fy+sy<ground) {
                face[0]=(ground-fy)/sy;
                face[1]=face[3]=0;
                face[2]=1;
            }
            double wall=14;
            if (sz<0 && fz>wall && fz+sz<wall && (wall-fz)/sz<face[0]) {
                face[0]=(wall-fz)/sz;
                face[1]=face[2]=0;
                face[3]=1;
            }
        });
        boolean before=shot.hit!=null && shot.hit.body()>=0,now=hit.body()>=0;
        shot.hit=hit;
        shot.end=shot.path.fly(kind,x,y,z,vx,vy,vz,hit);
        shot.x=hit.x();
        shot.y=hit.y();
        shot.z=hit.z();
        shot.shown=1;
        shot.lean(.12f);
        shot.boxed=Math.clamp(shot.boxed+(now?.06f:-.08f),0f,1f);
        if (now || before) shot.box=new AABB(goal[0],goal[1],goal[2],goal[3],goal[4],goal[5]);
        shot.line(ex,ey,ez,bow(time).add(ahead.mul(.42f)).sub((float)x,(float)y,(float)z),null,5);
        if (sampleBuffer==null) sampleBuffer=new MappableRingBuffer(()->"Nova shot preview",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_MAP_WRITE,PART);
        else sampleBuffer.rotate();
        try (var mapped=sampleBuffer.currentBuffer().map(false,true)) {
            write(mapped.data(),0,shot,ex,ey,ez,1,.030f,.0012f,.42f,true,(float)(time%4096));
        }
        EffectQuads.prepare(6*QUADS);
    }
    void stage(RenderPass pass,GpuBufferSlice projection,Matrix4f view) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(SHOWN));
        pass.setUniform("Projection",projection);
        pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(view));
        pass.setUniform("Shot",sampleBuffer.currentBuffer().slice(0,PART));
        EffectQuads.draw(pass,6*QUADS);
    }
    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.SHOT; }
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        var shot=sample;
        if (shot==null || shot.hit==null || !sampleTag.follow(what.on(DISTANCE))) return;
        boolean boxed=what.on(TARGET) && shot.boxed>.5f;
        if (!MiniWorld.place(shot.x,boxed?shot.box.maxY+.45:shot.y+.95,shot.z,1.1f,spot)) return;
        label(g,sampleTag,Math.sqrt(square(shot.x-BOW_X,shot.y-MiniWorld.GROUND-1.52,shot.z-BOW_Z)),shot.end/20,spot.x,Math.max(Menu.STAGE_Y+6,spot.y-HudTag.H*.95f),.95f,opacity);
    }
    @Override void previewClosed() {
        sample=null;
        sampleTag.rest();
        if (sampleBuffer!=null) sampleBuffer.close();
        sampleBuffer=null;
    }
}
