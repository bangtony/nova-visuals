package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.textures.FilterMode;

import com.mojang.renderpearl.api.pipeline.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.joml.Matrix3x2f;
import static org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_J;

final class Graffiti extends Panel {
    final Choice favorite=add(new Choice("favorite",SprayArt.NAMES,null,0));
    final Key key=add(new Key("key","Graffiti wheel",SDL_SCANCODE_J));
    private final Options options=add(new Options("options",names("Share position","Show others","Audio"),
            icons(MenuIcon.WORLD,MenuIcon.PLAYERS,MenuIcon.SPEAKER),false,true,true));

    Graffiti() {
        super("graffiti","Graffiti",MenuIcon.BUCKET,"Hold to choose a spray or tap for your favorite.",
                "graffiti spray tag граффити спрей");
    }

    private PaintedTexture preview;
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        if (preview==null) preview=new PaintedTexture("spray_preview",MiniWorld.W,STAGE_H);
        int art=favorite.value;
        String signature=art==5 && Friends.get().known()?Friends.get().name():"Nova";
        preview.request(art==5?signature:Integer.valueOf(art),p->{
            p.setColor(new java.awt.Color(0x282933));
            p.fillRect(0,0,MiniWorld.W,STAGE_H);
            p.setColor(new java.awt.Color(0x373944));
            for (int row=0;row<5;row++) for (int x=-48*(row%2);x<MiniWorld.W;x+=96)
                p.fillRoundRect(x,row*42,93,39,5,5);
            SprayArt.paint(p,art,MiniWorld.W*.5,STAGE_H*.5,194);
            if (art==5) SprayArt.signature(p,signature,MiniWorld.W/2,STAGE_H/2,104);
            return art;
        });
        if (preview.ready()) WindowFrame.draw(preview.setup(),new Matrix3x2f(g.pose()).translate(32,Menu.STAGE_Y),
                0,MiniWorld.W,STAGE_H,MiniWorld.W,STAGE_H,22,(int)Math.round(255*opacity));
    }
    @Override void previewClosed() {
        if (preview!=null) preview.release();
        preview=null;
    }

    record Spray(String owner,int x,int y,int z,int face,int art,int seconds) {}
    private static final Direction[] SIDES=Direction.values();
    private static final long SECOND=1_000_000_000L;
    private static final class Decal {
        final Spray spray;
        final BlockPos pos;
        final Direction side;
        final long start,end;
        boolean visible;
        Decal(Spray s,long now) {
            spray=s;
            pos=new BlockPos(s.x,s.y,s.z);
            side=SIDES[s.face];
            start=now;
            end=now+s.seconds*SECOND;
        }
    }
    private final ArrayList<Decal> decals=new ArrayList<>();
    private ClientLevel level;
    private String room="";
    private Decal own;
    private Spray pending;
    private long next;
    private List<String> tags=List.of();

    private void update(Minecraft mc) {
        if (mc.level==level) return;
        closed();
        level=mc.level;
        var server=mc.getCurrentServer();
        if (level!=null && server!=null && mc.getSingleplayerServer()==null && !server.isRealm() && !server.isLan()) {
            String id="server:"+server.ip.strip().toLowerCase(Locale.ROOT)+"|"+level.dimension();
            room=UUID.nameUUIDFromBytes(id.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        }
    }
    private boolean surface(BlockPos pos,Direction face) {
        return level.getBlockState(pos).isFaceSturdy(level,pos,face) && !level.getBlockState(pos.relative(face)).isSolidRender();
    }
    void place(int art) {
        var mc=Minecraft.getInstance();
        update(mc);
        if (!effective() || mc.player==null || !mc.player.isAlive() || level==null) return;
        long now=System.nanoTime();
        if (now<next) { Helper.tell(title,"Spray cooling down"); return; }
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK
                || !surface(hit.getBlockPos(),hit.getDirection())) {
            Helper.tell(title,"Aim at a solid face");
            return;
        }
        var p=hit.getBlockPos();
        var friends=Friends.get();
        String owner=friends.known()?friends.name():mc.player.getGameProfile().name();
        var s=new Spray(owner,p.getX(),p.getY(),p.getZ(),hit.getDirection().ordinal(),art,30);
        decals.remove(own);
        own=new Decal(s,now);
        own.visible=true;
        decals.add(own);
        rebuildTags();
        next=now+5*SECOND;
        pending=null;
        if (options.on(2)) level.playLocalSound(p.getX()+.5,p.getY()+.5,p.getZ()+.5,
                SoundEvents.FIRE_EXTINGUISH,SoundSource.PLAYERS,.28f,1.7f,false);
        if (options.on(0) && !room.isEmpty()) {
            if (!friends.known() || "Invisible".equals(friends.status())) localOnly();
            else { pending=s; friends.refreshMarks(); }
        }
    }
    void localOnly() { Helper.tell(title,"Local spray only"); }
    void fields(Map<String,Object> fields) {
        if (!effective()) return;
        update(Minecraft.getInstance());
        if (room.isEmpty() || !options.on(1) && pending==null) return;
        fields.put("sprayRoom",room);
        if (pending!=null && options.on(0) && System.nanoTime()<next && !"Invisible".equals(Friends.get().status())) {
            var s=pending;
            fields.put("spray",Map.of("x",s.x,"y",s.y,"z",s.z,"face",s.face,"art",s.art));
        }
        pending=null;
    }
    void receive(Map<String,?> fields,List<Spray> sprays) {
        if (!effective()) return;
        update(Minecraft.getInstance());
        if (room.isEmpty() || !room.equals(fields.get("sprayRoom"))) return;
        long now=System.nanoTime();
        String me=Friends.get().name();
        boolean accepted=false;
        var fresh=new ArrayList<Decal>();
        if (sprays!=null) for (var s:sprays) {
            if (s==null || s.owner==null || s.owner.length()>20 || s.seconds<=0 || s.seconds>30
                    || s.face<0 || s.face>=SIDES.length || s.art<0 || s.art>=SprayArt.NAMES.length) continue;
            if (me.equals(s.owner)) {
                if (own!=null && own.pos.equals(new BlockPos(s.x,s.y,s.z)) && own.spray.art==s.art && own.spray.face==s.face)
                    accepted=true;
                continue;
            }
            if (!options.on(1) || fresh.size()>=32) continue;
            var d=new Decal(s,now);
            for (var old:decals) {
                if (old!=own && old.spray.owner.equals(s.owner) && old.pos.equals(d.pos) && old.side==d.side
                        && old.spray.art==s.art && Math.abs(old.end-d.end)<2*SECOND) { d=old; break; }
            }
            fresh.add(d);
        }
        if (fields.containsKey("spray") && !accepted) localOnly();
        decals.clear();
        decals.addAll(fresh);
        if (own!=null) decals.add(own);
        rebuildTags();
    }
    void clearNetwork() {
        pending=null;
        decals.removeIf(d->d!=own);
        rebuildTags();
    }
    @Override void changed() {
        if (!options.on(0)) pending=null;
        if (!options.on(1)) {
            decals.removeIf(d->d!=own);
            rebuildTags();
        }
    }
    @Override void switched() { if (!effective()) closed(); }
    @Override void closed() {
        level=null;
        room="";
        next=0;
        own=null;
        pending=null;
        decals.clear();
        tags=List.of();
        if (buffer!=null) buffer.close();
        buffer=null;
        if (atlas!=null) atlas.release();
        atlas=null;
    }
    @Override void tick(Minecraft mc) {
        update(mc);
        if (level==null || mc.player==null) return;
        long now=System.nanoTime();
        boolean changed=false;
        for (int i=decals.size()-1;i>=0;i--) {
            var d=decals.get(i);
            if (now>=d.end) {
                decals.remove(i);
                if (own==d) own=null;
                changed=true;
            } else d.visible=d.pos.distToCenterSqr(mc.player.position())<48*48 && surface(d.pos,d.side);
        }
        if (changed) rebuildTags();
    }
    private void rebuildTags() {
        var names=new ArrayList<String>();
        for (var d:decals) if (d.spray.art==5) names.add(d.spray.owner);
        tags=List.copyOf(names);
    }

    private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/graffiti");
    static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/graffiti"))
            .withVertexShader(SHADER).withFragmentShader(SHADER)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("Projection",UniformType.UNIFORM_BUFFER)
                    .withUniform("DynamicTransforms",UniformType.UNIFORM_BUFFER)
                    .withUniform("Art",UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("Sprays",UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
            .withCull(false).build();
    private static final int BYTES=1280; // 33 pairs of vec4, aligned to 256 bytes
    private MappableRingBuffer buffer;
    private PaintedTexture atlas;
    @Override void draw(LevelRenderState state,RenderTarget target) {
        if (decals.isEmpty() || level!=Minecraft.getInstance().level || target.getDepthTextureView()==null || target.getColorTextureView()==null) return;
        if (atlas==null) atlas=new PaintedTexture("graffiti",640,400);
        var names=tags;
        atlas.request(names,g->{
            for (int i=0;i<5;i++) SprayArt.paint(g,i,i*80+40,40,80);
            for (int i=0;i<names.size();i++) {
                int cell=5+i,x=cell%8*80+40,y=cell/8*80+40;
                SprayArt.paint(g,5,x,y,80);
                SprayArt.signature(g,names.get(i),x,y,44);
            }
            return 0;
        });
        if (!atlas.shows(names)) return;
        if (buffer==null) buffer=new MappableRingBuffer(()->"Nova graffiti",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_MAP_WRITE,BYTES);
        else buffer.rotate();
        var eye=state.cameraRenderState.pos;
        long now=System.nanoTime();
        int count=0,tag=5;
        try (var mapped=buffer.currentBuffer().map(false,true)) {
            var out=mapped.data();
            for (int i=0;i<decals.size();i++) {
                var d=decals.get(i);
                int cell=d.spray.art==5?tag++:d.spray.art;
                if (!d.visible || now>=d.end) continue;
                float x=(float)(d.pos.getX()+.5-eye.x),y=(float)(d.pos.getY()+.5-eye.y),z=(float)(d.pos.getZ()+.5-eye.z);
                int nx=d.side.getStepX(),ny=d.side.getStepY(),nz=d.side.getStepZ();
                if (x*nx+y*ny+z*nz>=-.5f) continue;
                out.putFloat(x).putFloat(y).putFloat(z).putFloat(cell);
                out.putFloat(nx).putFloat(ny).putFloat(nz).putFloat((d.end-now)<2*SECOND?-(d.end-now)*1e-9f:(now-d.start)*1e-9f);
                count++;
            }
        }
        if (count==0) return;
        EffectQuads.prepare(6*count);
        var projection=RenderSystem.getDynamicUniforms().writeTransform(ZoneOverlay.projection()).slice(0,64);
        try (var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"Nova graffiti",target.getColorTextureView(),Optional.empty(),
                target.getDepthTextureView(),OptionalDouble.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            pass.setUniform("Projection",projection);
            pass.setUniform("DynamicTransforms",RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy()));
            pass.setUniform("Sprays",buffer.currentBuffer().slice(0,BYTES));
            pass.setUniform("Art",atlas.setup().texure0(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            EffectQuads.draw(pass,6*count);
        }
    }
}
