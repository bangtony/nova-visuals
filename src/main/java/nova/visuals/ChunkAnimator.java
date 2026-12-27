package nova.visuals;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.resources.Identifier;

/**
 * New sections of the world come in with a motion. The graphics card moves them, see chunk_motion.vsh: all it needs is
 * packed into the number that the game sends along with every section. While nothing moves, the game draws with its own shader.
 */
final class ChunkAnimator extends Panel {
    static final int RISE=0,DROP=1,GLIDE=2,GROW=3;
    final Choice style=add(new Choice("style",names("Rise","Drop","Glide","Grow"),icons(MenuIcon.RISE,MenuIcon.DROP,MenuIcon.GLIDE,MenuIcon.EXPAND),RISE));
    /** In tenths of a second. */
    final Slider time=add(new Slider("time","Duration"," s",2,30,9,1) {
        @Override String display() { return value/10+"."+value%10+unit; }
    });
    final Slider from=add(only(()->style.value!=GROW,new Slider("from","Distance"," m",8,96,40,4)));

    ChunkAnimator() {
        super("chunk_animator","Chunk Animator",MenuIcon.CHUNKS,
                "Let new chunks rise, drop, glide or grow into their place.",
                "chunk load animation world terrain чанк анімація анимация чанков прогрузка завантаження");
    }

    // ---- The numbers of one section ----
    /** The part of the way that is left, from 1 to 0. Fast at first, very soft at the end. */
    static double left(double part) {
        double r=1-Math.clamp(part,0.,1.);
        return r*r*r*(1+.6*(1-r));
    }
    /** How much can be seen of it. */
    static double shown(double part) {
        double t=Math.clamp(part/.55,0.,1.);
        return t*t*(3-2*t);
    }
    /** The way in 1/1024 blocks, or the missing size, then 5 bits of the visibility and 2 bits of the style. 1 is at rest. */
    private static float pack(double part,int style,int from) {
        if (part>=1) return 1;
        double left=left(part);
        int way=Math.clamp((int)Math.round((style==GROW?left*127:left*from)*1024),1,(1<<17)-1);
        return (way<<7|(int)Math.round(31*shown(part))<<2|style)+0f;
    }

    // ---- The game. Main thread ----
    private static final long AFTER=150_000_000L;
    private static long moving;

    /** Instead of the slow appearing of the game. */
    static float visibility(SectionRenderDispatcher.RenderSection section,long now,long fade) {
        var on=Panels.CHUNK_ANIMATOR;
        if (!on.enabled) return section.getVisibility(now,fade);
        float part=section.getVisibility(now,on.time.value*100L);
        if (part>=1) return 1;
        moving=System.nanoTime()+AFTER;
        return pack(part,on.style.value,on.from.value);
    }
    /** Chests, animals and players wait until their section is almost there. */
    static float ready(SectionRenderDispatcher.RenderSection section,long now,long fade) {
        var on=Panels.CHUNK_ANIMATOR;
        return on.enabled?section.getVisibility(now,on.time.value*100L)*.45f:section.getVisibility(now,fade);
    }
    static RenderPipeline pipeline(RenderPipeline own) {
        if (moving==0) return own;
        if (System.nanoTime()-moving>0) {
            moving=0;
            return own;
        }
        var other=Pipelines.OURS.get(own);
        return other==null?own:other;
    }
    // ---- The game with Sodium, see chunk_motion_sodium.vsh ----
    /** A new section is there. Sodium itself keeps its time. */
    static void comes() { moving=System.nanoTime()+Panels.CHUNK_ANIMATOR.time.value*100_000_000L+AFTER; }
    private static final Int2LongOpenHashMap came=new Int2LongOpenHashMap();
    /** Whether the section is still on its way. The time is below zero when it only gets other blocks. */
    static boolean keeps(int section,int time) {
        long now=System.nanoTime();
        if (time>=0) {
            came.put(section,now);
            return false;
        }
        return came.containsKey(section) && now-came.get(section)<Panels.CHUNK_ANIMATOR.time.value*100_000_000L;
    }
    /** A pack brings its own shader for the ground. */
    static boolean moves() {
        if (moving==0 || !Panels.CHUNK_ANIMATOR.enabled) return false;
        if (System.nanoTime()-moving>0) {
            moving=0;
            came.clear();
        }
        return moving!=0 && !(WorldShader.present() && IrisBridge.runs());
    }
    /** Seconds, of which Sodium makes one through the thousandfold. What comes out of that is 2 bits of style, 5 bits of distance and the duration. */
    static double code() {
        var on=Panels.CHUNK_ANIMATOR;
        return 1/(1000.*(on.time.value<<7|on.from.value/4<<2|on.style.value));
    }
    static RenderPipeline sodium(RenderPipeline own) {
        // Sodium makes new ones when its settings change.
        if (Pipelines.SODIUM.size()>24) Pipelines.SODIUM.clear();
        return Pipelines.SODIUM.computeIfAbsent(own,p->Pipelines.copy(p,"core/chunk_motion_sodium","pipeline/motion_sodium_"));
    }
    @Override void closed() { moving=0; }

    /** The pipelines of the game with another vertex shader. */
    static final class Pipelines {
        static final Map<RenderPipeline,RenderPipeline> OURS=new HashMap<>();
        private static final Map<RenderPipeline,RenderPipeline> SODIUM=new HashMap<>();
        static {
            for (var own:new RenderPipeline[]{RenderPipelines.SOLID_TERRAIN,RenderPipelines.SOLID_TERRAIN_MULTIDRAW,RenderPipelines.CUTOUT_TERRAIN,
                    RenderPipelines.CUTOUT_TERRAIN_MULTIDRAW,RenderPipelines.TRANSLUCENT_TERRAIN,RenderPipelines.TRANSLUCENT_TERRAIN_MULTIDRAW})
                OURS.put(own,copy(own));
            for (var stage:net.minecraft.client.renderer.oit.OitStage.values())
                for (var set:new net.minecraft.client.renderer.oit.OitPipelineSet[]{RenderPipelines.OIT_TERRAIN,RenderPipelines.OIT_TERRAIN_MULTIDRAW}) {
                    var own=set.getPipeline(stage);
                    if (own!=null) OURS.computeIfAbsent(own,Pipelines::copy);
                }
        }
        private static RenderPipeline copy(RenderPipeline own) { return copy(own,"core/chunk_motion","pipeline/motion_"); }
        private static RenderPipeline copy(RenderPipeline own,String shader,String name) {
            var blank=RenderPipeline.builder().buildSnippet();
            var shaders=new HashMap<>(own.getShaders());
            shaders.put(ShaderType.VERTEX,Identifier.fromNamespaceAndPath("nova_visuals",shader));
            var builder=RenderPipeline.builder(new RenderPipeline.Snippet(shaders,Optional.of(own.getShaderDefines()),Optional.of(own.getBindGroupLayouts()),
                    blank.colorTargetStates(),0,Optional.ofNullable(own.getDepthStencilState()),Optional.of(own.getPolygonMode()),Optional.of(own.isCull()),
                    blank.vertexFormatPerBuffer(),Optional.of(own.getPrimitiveTopology()),own.pushConstantSize()));
            var targets=own.getColorTargetStates();
            for (int i=0;i<targets.size();i++) if (targets.get(i)==null) builder.withUnusedColorTargetState(i); else builder.withColorTargetState(i,targets.get(i));
            var formats=own.getVertexFormatBindings();
            for (int i=0;i<formats.size();i++) if (formats.get(i)!=null) builder.withVertexBinding(i,formats.get(i));
            return builder.withLocation(Identifier.fromNamespaceAndPath("nova_visuals",name+own.getLocation().getPath().replace('/','_'))).build();
        }
    }

    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.CHUNKS; }
}
