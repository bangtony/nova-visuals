package nova.visuals;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.buffers.TransientMemory;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.backend.opengl.DirectStateAccess;
import com.mojang.renderpearl.backend.opengl.FrameBufferAttachment;
import com.mojang.renderpearl.backend.opengl.FrameBufferCache;
import com.mojang.renderpearl.backend.opengl.GlStateManager;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import org.joml.Matrix4f;
import org.joml.Vector4fc;
import org.lwjgl.opengl.ARBDirectStateAccess;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.opengl.GL;

/**
 * The game itself with less work for the same picture. Nothing here changes what is drawn, only how often the driver is asked.
 * With a shader pack of Iris the frame is not the one of the game, then everything stays as it was.
 */
final class Lean {
    /** The bench compares with and without. */
    static boolean allowed=true;
    static int parts=-1;
    private static final int DRAWS=1,CLEARS=2,ITEMS=4,JOINS=8,PLACES=16;
    static boolean joins() { return does(JOINS); }
    private static boolean on;
    private static boolean does(int part) { return on && (parts&part)!=0; }
    private Lean() {}

    private static final MethodHandle REORDER,CACHE,ACCESS,BUILDER,MAIN,TINT;
    static {
        MethodHandle reorder=null,cache=null,access=null,builder=null,main=null,tint=null;
        try {
            var lookup=MethodHandles.lookup();
            var group=Class.forName("net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer$Group",false,Lean.class.getClassLoader());
            reorder=MethodHandles.privateLookupIn(group,lookup).findGetter(group,"canReorder",boolean.class).asType(MethodType.methodType(boolean.class,Object.class));
            var encoder=Class.forName("com.mojang.renderpearl.backend.opengl.GlCommandEncoder",false,Lean.class.getClassLoader());
            var type=Class.forName("com.mojang.renderpearl.backend.opengl.GlDevice",false,Lean.class.getClassLoader());
            var inside=MethodHandles.privateLookupIn(type,lookup);
            var of=MethodHandles.privateLookupIn(encoder,lookup).findGetter(encoder,"device",type);
            cache=MethodHandles.filterReturnValue(of,inside.findVirtual(type,"frameBufferCache",MethodType.methodType(FrameBufferCache.class))).asType(MethodType.methodType(FrameBufferCache.class,Object.class));
            access=MethodHandles.filterReturnValue(of,inside.findVirtual(type,"directStateAccess",MethodType.methodType(DirectStateAccess.class))).asType(MethodType.methodType(DirectStateAccess.class,Object.class));
            builder=MethodHandles.privateLookupIn(RenderTypeFeatureRenderer.class,lookup).findVirtual(RenderTypeFeatureRenderer.class,"getVertexBuilder",MethodType.methodType(VertexConsumer.class,RenderType.class))
                    .asType(MethodType.methodType(VertexConsumer.class,ItemFeatureRenderer.class,RenderType.class));
            var items=MethodHandles.privateLookupIn(ItemFeatureRenderer.class,lookup);
            main=items.findVirtual(ItemFeatureRenderer.class,"prepareSubmit",MethodType.methodType(void.class,ItemFeatureRenderer.Submit.class));
            tint=items.findStatic(ItemFeatureRenderer.class,"getLayerColorSafe",MethodType.methodType(int.class,int[].class,BakedQuad.MaterialInfo.class));
        } catch(ReflectiveOperationException | RuntimeException e) { System.err.println("[Nova Visuals] The game keeps its own way of drawing: "+e); }
        REORDER=reorder;
        CACHE=cache;
        ACCESS=access;
        BUILDER=builder;
        MAIN=main;
        TINT=tint;
    }

    /** The start of the picture. */
    static void frame() {
        places=0;
        on=allowed && !(WorldShader.present() && IrisBridge.runs());
    }

    // Where each region of the ground is. The driver got these twenty bytes on their own before every draw, in each of the passes.
    // Now all of them go there together, once in a frame.
    private static final int PLACE=20;
    private static final MethodHandle FRONT,BACK,PUSHED,DIRTY,TOLD;
    static {
        MethodHandle front=null,back=null,pushed=null,dirty=null,told=null;
        try {
            var lookup=MethodHandles.lookup();
            var outer=Class.forName("com.mojang.renderpearl.frontend.FrontendRenderPass",false,Lean.class.getClassLoader());
            var inner=Class.forName("com.mojang.renderpearl.backend.opengl.GlRenderPass",false,Lean.class.getClassLoader());
            var encoder=Class.forName("com.mojang.renderpearl.backend.opengl.GlCommandEncoder",false,Lean.class.getClassLoader());
            var o=MethodHandles.privateLookupIn(outer,lookup);
            var i=MethodHandles.privateLookupIn(inner,lookup);
            told=o.findSetter(outer,"constantsPushed",boolean.class).asType(MethodType.methodType(void.class,RenderPass.class,boolean.class));
            back=o.findGetter(outer,"backend",com.mojang.renderpearl.backend.api.RenderPassBackend.class).asType(MethodType.methodType(Object.class,RenderPass.class));
            front=MethodHandles.filterReturnValue(i.findGetter(inner,"encoder",encoder),MethodHandles.privateLookupIn(encoder,lookup).findVirtual(encoder,"transientMemory",MethodType.methodType(TransientMemory.class)))
                    .asType(MethodType.methodType(TransientMemory.class,Object.class));
            pushed=i.findSetter(inner,"pushConstants",GpuBufferSlice.class).asType(MethodType.methodType(void.class,Object.class,GpuBufferSlice.class));
            dirty=i.findSetter(inner,"pushConstantsDirty",boolean.class).asType(MethodType.methodType(void.class,Object.class,boolean.class));
        } catch(ReflectiveOperationException | RuntimeException e) { System.err.println("[Nova Visuals] The ground keeps its own way of drawing: "+e); }
        FRONT=front;
        BACK=back;
        PUSHED=pushed;
        DIRTY=dirty;
        TOLD=told;
    }
    private static ByteBuffer place;
    private static int places,step;
    private static GpuBufferSlice sent;
    private static final Int2IntOpenHashMap known=new Int2IntOpenHashMap();
    /** Whether the places of this frame are still to come. */
    static boolean placing(RenderPass pass) {
        if(places!=0 || !does(PLACES) || DIRTY==null || !RenderSystem.getDevice().getDeviceInfo().backendName().equals("OpenGL")) return false;
        known.clear();
        step=(PLACE+RenderSystem.getDevice().getDeviceInfo().limits().minUniformOffsetAlignment()-1)/RenderSystem.getDevice().getDeviceInfo().limits().minUniformOffsetAlignment()
                *RenderSystem.getDevice().getDeviceInfo().limits().minUniformOffsetAlignment();
        return true;
    }
    static void place(int region,float x,float y,float z,int age) {
        int at=places*step;
        if(place==null || place.capacity()<at+step) {
            var larger=ByteBuffer.allocateDirect(Math.max(64*step,2*(at+step))).order(ByteOrder.nativeOrder());
            if(place!=null) larger.put(0,place,0,at);
            place=larger;
        }
        place.putFloat(at,x).putFloat(at+4,y).putFloat(at+8,z).putInt(at+12,age).putInt(at+16,region);
        known.put(region,++places);
    }
    static void placed(RenderPass pass) {
        if(places==0) return;
        if(pass instanceof SplitPass split) pass=split.current();
        try { sent=((TransientMemory)FRONT.invokeExact((Object)BACK.invokeExact(pass))).uploadGpu(place.limit(places*step).position(0),step,GpuBuffer.USAGE_UNIFORM); }
        catch(RuntimeException | Error e) { throw e; }
        catch(Throwable e) { throw new IllegalStateException(e); }
        place.clear();
    }
    /** @return false when the ground asks for a place that was not sent, such as one of another camera */
    static boolean place(RenderPass pass,ByteBuffer own) {
        if(places==0) return false;
        int at=(known.get(own.getInt(own.position()+16))-1)*step,from=own.position();
        if(at<0 || own.getInt(from)!=place.getInt(at) || own.getInt(from+4)!=place.getInt(at+4) || own.getInt(from+8)!=place.getInt(at+8)) return false;
        if(pass instanceof SplitPass split) pass=split.current();
        try {
            Object inner=(Object)BACK.invokeExact(pass);
            TOLD.invokeExact(pass,true);
            PUSHED.invokeExact(inner,sent.slice(at,PLACE));
            DIRTY.invokeExact(inner,true);
        } catch(Throwable e) { throw new IllegalStateException(e); }
        return true;
    }

    // One draw for all geometry of a kind. The game wants that as well, but it compares the place of the matrix in the buffer, and that is
    // a new one whenever another kind came between: each enchanted sword and each piece of armor was a draw of its own.
    private static final Reference2ObjectOpenHashMap<RenderType,Object> draws=new Reference2ObjectOpenHashMap<>();
    private static final Matrix4f view=new Matrix4f();
    private static Object group;
    private static RenderType asked;
    static Object draw(Object into,RenderType type) {
        asked=null;
        if(!does(DRAWS) || REORDER==null || !type.canConsolidateConsecutiveGeometry()) return null;
        var now=RenderSystem.getModelViewStack();
        if(into!=group || !view.equals(now)) {
            try { if(!(boolean)REORDER.invokeExact(into)) return null; }
            catch(Throwable e) { throw new IllegalStateException(e); }
            draws.clear();
            group=into;
            view.set(now);
        }
        var known=draws.get(type);
        if(known==null) asked=type;
        return known;
    }
    static void drawn(Object draw) {
        if(asked==null) return;
        draws.put(asked,draw);
        asked=null;
    }

    // The target stays bound between passes: the next one is nearly always on the same.
    static void unbind(int target,int id) { if(!does(CLEARS)) GlStateManager._glBindFramebuffer(target,id); }
    private static GpuTexture passDepth;
    private static int passBuffer;
    static void pass(RenderPassDescriptor next) {
        var depth=next.depthAttachment();
        passDepth=depth==null || depth.textureView().baseMipLevel()!=0?null:depth.textureView().texture();
        passBuffer=0;
    }
    static void passes() { passBuffer=GlStateManager.getFrameBuffer(GL33C.GL_DRAW_FRAMEBUFFER); }

    private static final float[] value=new float[4];
    private static boolean direct() { return does(CLEARS) && CACHE!=null && GL.getCapabilities().GL_ARB_direct_state_access; }
    /** Clears without binding, and without taking the texture off a frame buffer and putting it on again. */
    static boolean clearDepth(Object encoder,GpuTexture depth,double to) {
        if(depth.getMipLevels()!=1 || !direct()) return false;
        // The pass before drew on it, and the next one will: then the driver has nothing to switch.
        boolean here=passDepth==depth && passBuffer!=0 && GlStateManager.getFrameBuffer(GL33C.GL_DRAW_FRAMEBUFFER)==passBuffer;
        int id=here?passBuffer:buffer(encoder,List.of(),depth);
        GlStateManager._disableScissorTest();
        GlStateManager._depthMask(true);
        value[0]=(float)to;
        if(here) GL33C.glClearBufferfv(GL33C.GL_DEPTH,0,value);
        else ARBDirectStateAccess.glClearNamedFramebufferfv(id,GL33C.GL_DEPTH,0,value);
        return true;
    }
    static boolean clear(Object encoder,GpuTexture color,Vector4fc to,GpuTexture depth,double far) {
        if(color.getMipLevels()!=1 || !direct()) return false;
        int id=buffer(encoder,List.of((FrameBufferAttachment)color),depth);
        GlStateManager._disableScissorTest();
        GlStateManager._depthMask(true);
        GlStateManager._colorMask(15);
        value[0]=to.x();
        value[1]=to.y();
        value[2]=to.z();
        value[3]=to.w();
        ARBDirectStateAccess.glClearNamedFramebufferfv(id,GL33C.GL_COLOR,0,value);
        value[0]=(float)far;
        ARBDirectStateAccess.glClearNamedFramebufferfv(id,GL33C.GL_DEPTH,0,value);
        return true;
    }
    private static int buffer(Object encoder,List<FrameBufferAttachment> color,GpuTexture depth) {
        try { return ((FrameBufferCache)CACHE.invokeExact(encoder)).getFbo((DirectStateAccess)ACCESS.invokeExact(encoder),color,(FrameBufferAttachment)depth); }
        catch(Throwable e) { throw new IllegalStateException(e); }
    }
    /** The world clears the same target again, before anything is drawn on it. */
    static void first(GameRenderer game,CommandEncoder encoder,GpuTexture color,Vector4fc to,GpuTexture depth,double far) {
        if(!does(CLEARS) || !game.gameRenderState().shouldRenderLevel) encoder.clearColorAndDepthTextures(color,to,depth,far);
    }

    // The card throws away each side of an item that looks away from the eye. The same here, before the work with its corners.
    private static boolean world,strict;
    private static float eyeX,eyeY,eyeZ;
    private static final Matrix4f turn=new Matrix4f();
    private static final QuadInstance look=new QuadInstance();
    private static final ArrayList<RenderType> kinds=new ArrayList<>();
    private static final ArrayList<ArrayList<ItemFeatureRenderer.Submit>> piles=new ArrayList<>();
    /** Bobbing moves the eye by a tenth of a block, and that is not in the matrix. */
    private static final float ROOM_OF_EYE=.25f;
    static void world(boolean in) { world=in; }
    static void strict(boolean is) { strict=is; }
    private static RenderType kind(ItemFeatureRenderer.Submit one,BakedQuad quad) {
        var material=quad.materialInfo();
        return one.foilType()==ItemStackRenderState.FoilType.NONE?material.itemRenderType():one.foilType()==ItemStackRenderState.FoilType.STANDARD?material.itemGlintRenderType():material.itemGlintSpecialRenderType();
    }
    /** What goes into one draw comes one after another. The order inside of a kind stays. */
    static boolean items(ItemFeatureRenderer renderer,List<ItemFeatureRenderer.Submit> all) {
        if(!does(ITEMS) || strict || MAIN==null || all.size()<3) return false;
        kinds.clear();
        for(var one:all) {
            var kind=one.quads().isEmpty()?null:kind(one,one.quads().getFirst());
            int at=0;
            while(at<kinds.size() && kinds.get(at)!=kind) at++;
            if(at==kinds.size()) {
                kinds.add(kind);
                if(piles.size()==at) piles.add(new ArrayList<>());
            }
            piles.get(at).add(one);
        }
        try {
            for(int i=0;i<kinds.size();i++) for(var one:piles.get(i)) MAIN.invokeExact(renderer,one);
        } catch(RuntimeException | Error e) { throw e; }
        catch(Throwable e) { throw new IllegalStateException(e); }
        finally { for(int i=0;i<kinds.size();i++) piles.get(i).clear(); }
        return true;
    }
    static boolean item(ItemFeatureRenderer renderer,ItemFeatureRenderer.Submit one) {
        if(!does(ITEMS) || !world || TINT==null || one.foilType()==ItemStackRenderState.FoilType.SPECIAL || RenderSystem.getProjectionType()!=ProjectionType.PERSPECTIVE) return false;
        var now=RenderSystem.getModelViewStack();
        if(!turn.equals(now)) {
            turn.set(now);
            var back=new Matrix4f(now).invertAffine();
            eyeX=back.m30();
            eyeY=back.m31();
            eyeZ=back.m32();
        }
        var pose=one.pose();
        var m=pose.pose();
        look.setLightCoords(one.lightCoords());
        look.setOverlayCoords(one.overlayCoords());
        RenderType last=null;
        VertexConsumer into=null;
        var quads=one.quads();
        try {
            for(int i=0,all=quads.size();i<all;i++) {
                var quad=quads.get(i);
                if(away(m,quad)) continue;
                var kind=kind(one,quad);
                if(kind!=last || !kind.canConsolidateConsecutiveGeometry()) {
                    into=(VertexConsumer)BUILDER.invokeExact(renderer,kind);
                    last=kind;
                }
                look.setColor((int)TINT.invokeExact(one.tintLayers(),quad.materialInfo()));
                into.putBakedQuad(pose,quad,look);
            }
        } catch(RuntimeException | Error e) { throw e; }
        catch(Throwable e) { throw new IllegalStateException(e); }
        return true;
    }
    private static boolean away(Matrix4f m,BakedQuad quad) {
        var a=quad.position0();
        var b=quad.position1();
        var c=quad.position2();
        float bx=b.x()-a.x(),by=b.y()-a.y(),bz=b.z()-a.z(),cx=c.x()-a.x(),cy=c.y()-a.y(),cz=c.z()-a.z();
        float ux=m.m00()*bx+m.m10()*by+m.m20()*bz,uy=m.m01()*bx+m.m11()*by+m.m21()*bz,uz=m.m02()*bx+m.m12()*by+m.m22()*bz;
        float vx=m.m00()*cx+m.m10()*cy+m.m20()*cz,vy=m.m01()*cx+m.m11()*cy+m.m21()*cz,vz=m.m02()*cx+m.m12()*cy+m.m22()*cz;
        float nx=uy*vz-uz*vy,ny=uz*vx-ux*vz,nz=ux*vy-uy*vx;
        float ax=a.x(),ay=a.y(),az=a.z();
        float far=nx*(m.m00()*ax+m.m10()*ay+m.m20()*az+m.m30()-eyeX)+ny*(m.m01()*ax+m.m11()*ay+m.m21()*az+m.m31()-eyeY)+nz*(m.m02()*ax+m.m12()*ay+m.m22()*az+m.m32()-eyeZ);
        return far>0 && far*far>ROOM_OF_EYE*ROOM_OF_EYE*(nx*nx+ny*ny+nz*nz);
    }

    static void leave() {
        on=world=false;
        places=0;
        sent=null;
        passDepth=null;
        draws.clear();
        group=null;
        asked=null;
        if(RenderSystem.getDevice().getDeviceInfo().backendName().equals("Vulkan")) LeanVulkan.leave();
        // The next version, or the game alone, expects this.
        else GlStateManager._glBindFramebuffer(GL33C.GL_FRAMEBUFFER,0);
    }
}
