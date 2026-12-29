package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.util.Arrays;
import java.util.HashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.GuiItemAtlas;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.util.RandomSource;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

/**
 * Items of the HUD widgets in their own atlas, larger than the one of the game. An item that stands still is on whole pixels of
 * the screen, and where its size allows it every pixel of the picture is a whole number of them, like in the inventory of the game.
 */
final class GearItems {
    // A 1024 atlas holds 64 independent 128px slots. The three widgets
    // together can show at most 36 inventory + 4 armor + 6 target items.
    private GuiItemAtlas items;
    private int idleFrames;
    private long lastItem;
    private final Object[] models=new Object[64];
    private final int[] grids=new int[64];
    private final RandomSource sample=RandomSource.create(0L);

    // Where the items of the last frame and of this one are, in pixels of the screen: x, y, size.
    private static final int MOST=256;
    private static final long SETTLE=160_000_000L;
    private float[] before=new float[MOST*3],now=new float[MOST*3];
    private long[] stoodBefore=new long[MOST],stood=new long[MOST];
    private int hadBefore,had;

    /** From 0 for an item on its way to 1 for one that has come to rest. A new one between the others rests at once. */
    private float rest(float x,float y,float size) {
        if (had==MOST) return 1;
        long time=System.nanoTime(),since=time-SETTLE;
        for (int k=0;k<hadBefore;k++) {
            // Mostly it is the same one as in the last frame.
            int i=(had+k)%hadBefore;
            float dx=Math.abs(before[i*3]-x),dy=Math.abs(before[i*3+1]-y),grown=Math.abs(before[i*3+2]-size);
            if (dx<.01f && dy<.01f && grown<.01f) {
                since=stoodBefore[i];
                break;
            }
            if (dx<size*.5f && dy<size*.5f) since=time;
        }
        now[had*3]=x;
        now[had*3+1]=y;
        now[had*3+2]=size;
        stood[had++]=since;
        float t=Math.clamp((time-since)/(float)SETTLE,0,1);
        return t*t*(3-2*t);
    }
    private void turn() {
        var places=before;
        before=now;
        now=places;
        var times=stoodBefore;
        stoodBefore=stood;
        stood=times;
        hadBefore=had;
        had=0;
    }
    /** What rest said of the item that settle has placed last. */
    private float resting;
    /** The place of an item on whole pixels. */
    private Matrix3x2fc settle(Matrix3x2fc pose,int left,int top) {
        resting=0;
        // Turned or squeezed ones are in motion.
        if (pose.m01()!=0 || pose.m10()!=0 || pose.m00()<=0 || Math.abs(pose.m00()-pose.m11())>1e-4f) return pose;
        float unit=Minecraft.getInstance().getWindow().getGuiScale(),size=pose.m00()*16*unit;
        float x=(pose.m00()*left+pose.m20())*unit,y=(pose.m11()*top+pose.m21())*unit;
        float rest=rest(x,y,size);
        resting=rest;
        if (rest==0) return pose;
        // A little larger or smaller, when that gives every pixel of the picture the same size.
        int whole=Math.max(1,Math.round(size/16))*16;
        if (whole>size*1.1f || whole<size*.82f) whole=Math.round(size);
        float toX=Math.round(x+(size-whole)*.5f),toY=Math.round(y+(size-whole)*.5f);
        float scale=(size+(whole-size)*rest)/(16*unit);
        return new Matrix3x2f(scale,0,0,scale,(x+(toX-x)*rest)/unit-scale*left,(y+(toY-y)*rest)/unit-scale*top);
    }

    void clear() {
        hadBefore=had=0;
        if (items==null) return;
        items.close();
        Arrays.fill(models,null);
        items=null;
    }
    void endFrame() {
        if (items==null) return;
        turn();
        long now=System.nanoTime();
        if (++idleFrames==1) {
            lastItem=now;
            items.endFrame();
        } else if (now-lastItem>60_000_000_000L) clear();
    }
    // Called before vanilla rasterizes the item at 16 * GUI scale.
    // Leave the player's normal HUD and other screens on their original atlas.
    boolean draw(GuiRenderState gui,FeatureRenderDispatcher features,GuiItemRenderState item) {
        if (!(item.itemStackRenderState() instanceof TrackerPipelines.Gear gear) || item.oversizedItemBounds()!=null) return false;
        if (items==null) items=new GuiItemAtlas(features,1024,128);
        idleFrames=0;
        var slot=items.getOrUpdate(gear);
        if (slot==null) {
            // Only walk the layers on cache exhaustion. Keep every slot
            // referenced by this frame, including already submitted blits.
            var visible=new HashSet<Object>();
            gui.forEachItem(state->{
                if (state.itemStackRenderState() instanceof TrackerPipelines.Gear g) visible.add(g.getModelIdentity());
            });
            if (!items.tryPrepareFor(visible)) return false;
            slot=items.getOrUpdate(gear);
            if (slot==null) return false;
        }
        var texture=TextureSetup.singleTexture(slot.textureView(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        int index=Math.round(slot.u0()*8)+Math.round((1-slot.v0())*8)*8;
        if (!gear.getModelIdentity().equals(models[index])) {
            models[index]=gear.getModelIdentity();
            grids[index]=spriteGrid(gear);
        }
        var place=settle(item.pose(),item.x(),item.y());
        gui.addBlitToCurrentLayer(new BlitRenderState(TrackerPipelines.gear,texture,place,
                item.x(),item.y(),item.x()+16,item.y()+16,slot.u0(),slot.u1(),slot.v0(),slot.v1(),
                gear.opacity<<24 | 128<<16 | grids[index]<<8 | Math.round(resting*255),item.scissorArea(),null));
        return true;
    }
    private int spriteGrid(TrackerPipelines.Gear gear) {
        // A flat front-lit item is one sprite texel deep. A shield, a
        // rotated block or a special model needs the full projected render.
        if (gear.usesBlockLight()) return 0;
        double depth=gear.getModelBoundingBox().getZsize();
        if (depth<=0 || depth>0.07) return 0;
        if (gear.pixels>0) return gear.pixels;
        sample.setSeed(0L);
        var material=gear.pickParticleMaterial(sample);
        if (material==null) return 0;
        var sprite=material.sprite().contents();
        int size=sprite.width();
        return size==sprite.height() && (size==16 || size==32 || size==64)?size:0;
    }
}
