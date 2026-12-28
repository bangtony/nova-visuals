package nova.visuals;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.joml.Vector4fc;

/**
 * What the page of the totems and the first page of the Studio share: a place out of blocks with the light and the shadows of all block
 * scenes, and things out of pixels in it. Every pixel is a cube that the vertex shader puts where it belongs, so there is no mesh for them.
 * All their pictures lie side by side in one small texture. See TotemStage with TotemGrove, and HubStage with StudioLake.
 */
abstract class HallStage {
    static final int GROVE=0,LAKE=1;
    private static final String[] PLACES={"SHRINE","LAKE"};
    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("nova_visuals",path); }
    static final DepthStencilState WRITES=new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,true),SEEN=new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false);
    static final ColorTargetState PLAIN=new ColorTargetState(Optional.empty(),GpuFormat.RGBA8_UNORM,ColorTargetState.WRITE_ALL),
            LAID=new ColorTargetState(new BlendFunction(BlendFactor.ONE,BlendFactor.ONE_MINUS_SRC_ALPHA,BlendFactor.ZERO,BlendFactor.ONE)),
            LIGHT=new ColorTargetState(new BlendFunction(BlendFactor.ONE_MINUS_DST_COLOR,BlendFactor.ONE,BlendFactor.ZERO,BlendFactor.ONE));
    static final List<RenderPipeline> ALL=new ArrayList<>();
    private static RenderPipeline add(RenderPipeline.Builder pipeline) {
        var made=pipeline.build();
        ALL.add(made);
        return made;
    }
    private static String named(int place,String name) { return "hall_"+name+"_"+PLACES[place].toLowerCase(java.util.Locale.ROOT); }
    static RenderPipeline blocks(int place,String name,boolean light,boolean mirrored,DepthStencilState depth,ColorTargetState color) {
        var pipeline=KillStage.stones(named(place,name),false,light).withShaderDefine(PLACES[place]);
        if (mirrored) pipeline.withShaderDefine("MIRRORED");
        return add(pipeline.withDepthStencilState(depth).withColorTargetState(color));
    }
    /** Pixels, the canvas and what rises around them, see voxel.vsh. */
    static RenderPipeline pixels(int place,String part,String name,boolean cast,boolean mirrored,DepthStencilState depth,ColorTargetState color) {
        var layout=BindGroupLayout.builder().withUniform("Projection",UniformType.UNIFORM_BUFFER).withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                .withUniform("Stage",UniformType.UNIFORM_BUFFER).withUniform("Art",UniformType.COMBINED_IMAGE_SAMPLER).build();
        var pipeline=RenderPipeline.builder().withLocation(id("pipeline/"+named(place,name))).withShaderDefine(PLACES[place]).withShaderDefine(part)
                .withVertexShader(id("core/voxel")).withFragmentShader(id(cast?"core/scene_cast":"core/voxel")).withBindGroupLayout(layout)
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withDepthStencilState(depth).withColorTargetState(color).withCull(false);
        if (mirrored) pipeline.withShaderDefine("MIRRORED");
        return add(pipeline);
    }
    static RenderPipeline plain(String name,String vertex,String fragment,ColorTargetState color,DepthStencilState depth,String[] defines,String[] blocks,String... pictures) {
        var layout=BindGroupLayout.builder();
        for (var b:blocks) layout.withUniform(b,UniformType.UNIFORM_BUFFER);
        for (var p:pictures) layout.withUniform(p,UniformType.COMBINED_IMAGE_SAMPLER);
        var pipeline=RenderPipeline.builder().withLocation(id("pipeline/"+name)).withVertexShader(id("core/"+vertex)).withFragmentShader(id("core/"+fragment)).withBindGroupLayout(layout.build())
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withDepthStencilState(depth).withColorTargetState(color).withCull(false);
        for (var d:defines) pipeline.withShaderDefine(d);
        return add(pipeline);
    }
    private static final RenderPipeline[] CAST=new RenderPipeline[2],SOLID=new RenderPipeline[2],GLOW=new RenderPipeline[2],AIR=new RenderPipeline[2],VOXELS=new RenderPipeline[2],VOXEL_CAST=new RenderPipeline[2];
    static {
        for (int i=0;i<2;i++) {
            CAST[i]=blocks(i,"cast",false,false,WRITES,PLAIN);
            SOLID[i]=blocks(i,"solid",true,false,WRITES,PLAIN);
            GLOW[i]=blocks(i,"glow",true,false,SEEN,LIGHT);
            AIR[i]=plain(named(i,"air"),"arena_air","title_flakes",LAID,SEEN,new String[]{PLACES[i]},new String[]{"Projection","DynamicTransforms"});
            VOXELS[i]=pixels(i,"VOXELS","voxels",false,false,WRITES,PLAIN);
            VOXEL_CAST[i]=pixels(i,"VOXELS","voxel_cast",true,false,WRITES,PLAIN);
        }
    }

    static final int W=Studio.W,H=Studio.H,CUBES=Totems.PIXELS*6;
    /** The largest number in arena_air.vsh. */
    private static final int GRAINS=220;
    static final double LIMIT=17_000_000;
    static final long KEEP=8_000_000_000L;
    // As in voxel.glsl.
    private static final int COLS=8,ROWS=6;
    static final int CELLS=COLS*ROWS;

    final int width,height,place;
    final TextureTarget target;
    final TextureSetup texture;
    final SceneMesh mesh;
    private final int[] marks=new int[3];
    final SceneLight sun=new SceneLight();
    private final GpuTexture art;
    final GpuTextureView artView;
    private final Totems.Totem[] held=new Totems.Totem[CELLS];
    private final int[] revisions=new int[CELLS];
    // DynamicUniforms takes the same object for the same numbers, so every kind of number has its own.
    final Matrix4f numbers=new Matrix4f(),more=new Matrix4f(),turned=new Matrix4f(),lens=new Matrix4f(),full=new Matrix4f(),view=new Matrix4f(),back=new Matrix4f(),clip=new Matrix4f(),states=new Matrix4f();
    final Vector4f color=new Vector4f(),tone=new Vector4f();
    final Vector3f eye=new Vector3f(),offset=new Vector3f(),three=new Vector3f(),way=new Vector3f(),target_=new Vector3f();
    /** How much of the blocks is there. They come out of the dark. */
    double shown;
    long lastUse;
    /** The circle in which the theme changes, on the stage. */
    float circleX,circleY,circleR,outside,inside;
    GpuBufferSlice arena,stage,projection;

    HallStage(String name,int place,int arena,int width,int height) {
        this.place=place;
        this.width=width;
        this.height=height;
        mesh=KillArena.mesh(arena,marks);
        target=new TextureTarget(name,width,height,GpuFormat.RGBA8_UNORM,GpuFormat.D32_FLOAT);
        texture=TextureSetup.singleTexture(target.getColorTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        var device=RenderSystem.getDevice();
        art=device.createTexture(name+" pictures",GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_TEXTURE_BINDING,GpuFormat.RGBA8_UNORM,COLS*Totems.SIDE,ROWS*Totems.SIDE,1,1);
        artView=device.createTextureView(art);
    }
    /** How large the picture of a stage is that is drawn with this pose. */
    static int[] size(org.joml.Matrix3x2f pose) {
        double unit=Minecraft.getInstance().getWindow().getGuiScale(),w=W*pose.m00()*unit,h=H*pose.m11()*unit,detail=Math.min(2,Math.sqrt(LIMIT/(w*h)));
        return new int[]{Math.max(16,(int)Math.round(w*detail)),Math.max(16,(int)Math.round(h*detail))};
    }
    void circle(boolean light,boolean next,double x,double y,double r) {
        circleX=(float)(x-Studio.X);
        circleY=(float)(y-Studio.Y);
        circleR=(float)r;
        outside=light?1:0;
        inside=next?1:0;
    }
    void close() {
        target.destroyBuffers();
        artView.close();
        art.close();
        mesh.close();
        sun.free();
        SceneLight.drop();
    }

    // ---- The pictures ----
    void put(int at,int[] argb) {
        var bytes=PixelPatch.pack(argb,Totems.SIDE,0,0,Totems.SIDE,Totems.SIDE);
        new PixelPatch(bytes,at%COLS*Totems.SIDE,at/COLS*Totems.SIDE,Totems.SIDE,Totems.SIDE).upload(art);
    }
    /** Where the picture of a totem is. Only so many cells are for totems. */
    int cell(Totems.Totem t,int most) {
        int free=-1;
        for (int i=0;i<most;i++) {
            if (held[i]==t) {
                if (revisions[i]!=t.revision) {
                    revisions[i]=t.revision;
                    put(i,t.pixels());
                }
                return i;
            }
            if (free<0 && (held[i]==null || !Totems.all().contains(held[i]))) free=i;
        }
        // More of them than cells: the first one gives its place away.
        if (free<0) free=0;
        held[free]=t;
        revisions[free]=t.revision;
        put(free,t.pixels());
        return free;
    }

    // ---- Things out of pixels ----
    /** The game takes the same object for the same numbers, so every item needs its own. */
    static final class Item {
        final Matrix4f model=new Matrix4f(),rest=new Matrix4f();
        final Vector4f shape=new Vector4f();
        final Vector3f state=new Vector3f();
    }
    private final ArrayList<Item> items=new ArrayList<>();
    private int used;
    Item next() {
        if (used==items.size()) items.add(new Item());
        var item=items.get(used++);
        item.model.identity();
        item.rest.zero();
        item.shape.zero();
        item.state.zero();
        return item;
    }
    static GpuBufferSlice write(Item item) { return RenderSystem.getDynamicUniforms().writeTransform(item.model,item.shape,item.state,item.rest); }

    // ---- The frame ----
    /**
     * The camera looks at a place from so far away, turned around the height and tilted. The lens shows the middle at this height of the stage.
     * False until the blocks are there.
     */
    boolean begin(double lens_,double away,double tilt,double pan,Vector3f at,double center,double seconds,double pullX,double pullY) {
        long now=System.nanoTime();
        double dt=lastUse==0?0:Math.clamp((now-lastUse)*1e-9,0.,.05);
        lastUse=now;
        used=0;
        if (!mesh.next()) {
            RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova hall night",target.getColorTextureView(),DARK).close();
            return false;
        }
        shown=Math.min(1,shown+dt*2.4);
        double shift=1-2*center/H;
        lens.zero().m00((float)(lens_*H/W)).m11((float)lens_).m21(-(float)shift).m23(-1).m32(.05f);
        full.set(lens).rotateX((float)tilt);
        turned.rotationY((float)pan);
        turned.transformPosition(eye.set(at)).add(0,(float)(Math.sin(tilt)*away),(float)(Math.cos(tilt)*away));
        offset.set(eye).negate();
        view.translation(offset).mul(turned);
        numbers.zero().m00((float)(seconds%4096)).m01((float)Math.cos(pan)).m02((float)-Math.sin(pan));
        more.zero();
        sun.seconds=(float)(seconds%4096);
        sun.pullX=(float)pullX;
        sun.pullY=(float)pullY;
        sun.sky=1500;
        sun.flare=0;
        sun.sunX=sun.sunY=40;
        return true;
    }
    static final Optional<Vector4fc> DARK=Optional.of(new Vector4f(.012f,.011f,.016f,1));
    /** Where something in the sky is in the picture, for the light in the glass of the camera. */
    void bead(Vector3f sky,double tilt,float flare) {
        way.set(sky);
        turned.transformDirection(way);
        way.rotateX((float)tilt);
        if (way.z>=-.15f) return;
        sun.sunX=way.x/-way.z;
        sun.sunY=way.y/-way.z;
        sun.flare=flare;
    }
    /** Everything the shaders need. The numbers of the place are set before. */
    void write(Vector3f from,float x0,float y0,float z0,float x1,float y1,float z1) {
        turned.transformDirection(way.set(from));
        sun.turnX=numbers.m01();
        sun.turnY=numbers.m02();
        sun.turn(way,x0,y0,z0,x1,y1,z1,eye,lens,Math.max(16,width/2),Math.max(16,height/2));
        sun.rows(numbers);
        var uniforms=RenderSystem.getDynamicUniforms();
        arena=uniforms.writeTransform(numbers,color,offset,more);
        stage=uniforms.writeTransform(view,tone,three,states);
        projection=uniforms.writeTransform(full).slice(0,64);
        EffectQuads.prepare(6*Math.max(mesh.quads,CUBES));
    }
    void begin(RenderPass pass) {
        pass.setUniform("Projection",projection);
        pass.setUniform("Stage",stage);
    }
    void cast(RenderPass pass) { stones(pass,CAST[place],0,mesh.near); }
    void voxelCast(RenderPass pass,GpuBufferSlice item) { voxels(pass,VOXEL_CAST[place],item); }
    void solid(RenderPass pass) {
        turned.invert(back).transformPosition(way.set(eye));
        solid(pass,SOLID[place],full.mul(view,clip),way,-1e9f);
    }
    /** What this lens sees from this place in the scene, and nothing below the ground. */
    void solid(RenderPass pass,RenderPipeline how,Matrix4f clip,Vector3f from,float ground) {
        ready(pass,how);
        mesh.parts.draw(pass,0,mesh.solid,clip,from,ground);
    }
    void voxels(RenderPass pass,GpuBufferSlice item) { voxels(pass,VOXELS[place],item); }
    void voxels(RenderPass pass,RenderPipeline how,GpuBufferSlice item) {
        pixels(pass,how,item);
        EffectQuads.draw(pass,6*CUBES);
    }
    void pixels(RenderPass pass,RenderPipeline how,GpuBufferSlice item) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(how));
        pass.setUniform("Stage",stage);
        pass.setUniform("DynamicTransforms",item);
        pass.setUniform("Art",artView,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
    }
    /** Halos, and what flies in the air. */
    void lights(RenderPass pass) {
        stones(pass,GLOW[place],mesh.solid,marks[0]-mesh.solid);
        pass.setPipeline(RenderSystem.getCompiledPipeline(AIR[place]));
        pass.setUniform("DynamicTransforms",arena);
        pass.draw(6*GRAINS,1,0,0);
    }
    int glows() { return marks[0]-mesh.solid; }
    void stones(RenderPass pass,RenderPipeline how,int first,int count) {
        ready(pass,how);
        EffectQuads.draw(pass,first,count);
    }
    private void ready(RenderPass pass,RenderPipeline how) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(how));
        pass.setUniform("DynamicTransforms",arena);
        if (how!=CAST[place]) {
            var atlas=Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
            pass.setUniform("Blocks",atlas.getTextureView(),atlas.getSampler());
            SceneLight.bind(pass);
        }
        pass.setVertexBuffer(0,mesh.buffer().slice());
    }
    static RenderPass pass(String name,TextureTarget to,boolean fresh) {
        return RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->name,to.getColorTextureView(),fresh?DARK:Optional.empty(),to.getDepthTextureView(),fresh?OptionalDouble.of(0.):OptionalDouble.empty());
    }
}
