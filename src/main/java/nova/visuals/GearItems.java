package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.util.Arrays;
import java.util.HashSet;
import net.minecraft.client.gui.render.GuiItemAtlas;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.util.RandomSource;

/** Items of the HUD widgets in their own atlas, sharper than the one of the game. */
final class GearItems {
    // A 1024 atlas holds 64 independent 128px slots. The three widgets
    // together can show at most 36 inventory + 4 armor + 6 target items.
    private GuiItemAtlas items;
    private int idleFrames;
    private long lastItem;
    private final Object[] models=new Object[64];
    private final int[] grids=new int[64];
    private final RandomSource sample=RandomSource.create(0L);

    void clear() {
        if (items==null) return;
        items.close();
        Arrays.fill(models,null);
        items=null;
    }
    void endFrame() {
        if (items==null) return;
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
        gui.addBlitToCurrentLayer(new BlitRenderState(TrackerPipelines.gear,texture,item.pose(),
                item.x(),item.y(),item.x()+16,item.y()+16,slot.u0(),slot.u1(),slot.v0(),slot.v1(),
                gear.opacity<<24 | 128<<16 | grids[index]<<8,item.scissorArea(),null));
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
        return size==sprite.height() && (size==16 || size==32)?size:0;
    }
}
