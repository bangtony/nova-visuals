package nova.visuals.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.util.HashSet;
import java.util.Arrays;
import net.minecraft.client.gui.render.GuiItemAtlas;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.util.RandomSource;
import org.apache.commons.lang3.mutable.MutableBoolean;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import nova.visuals.TrackerPipelines;
import nova.visuals.TrackerGlass;
import nova.visuals.EffectPreviews;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiRenderer.class)
abstract class TrackerGearMixin {
    @Shadow @Final private GuiRenderState renderState;
    @Shadow @Final private FeatureRenderDispatcher featureRenderDispatcher;
    // A 1024 atlas holds 64 independent 128px slots. The three widgets
    // together can show at most 36 inventory + 4 armor + 6 target items.
    @Unique private GuiItemAtlas novaVisuals$items;
    @Unique private int novaVisuals$idleFrames;
    @Unique private long novaVisuals$lastItem;
    @Unique private final Object[] novaVisuals$models=new Object[64];
    @Unique private final int[] novaVisuals$grid=new int[64];
    @Unique private final RandomSource novaVisuals$sample=RandomSource.create(0L);

    @Inject(method="render",at=@At("HEAD"))
    private void novaVisuals$beforeHud(CallbackInfo ci) {
        TrackerGlass.capture();
        nova.visuals.Minimap.renderPending();
        EffectPreviews.renderPending();
        nova.visuals.Hands.renderPending();
    }

    @Inject(method="close",at=@At("HEAD"))
    private void novaVisuals$dispose(CallbackInfo ci) { nova.visuals.Minimap.release(); TrackerGlass.release(); EffectPreviews.release(); nova.visuals.Hands.release(); }

    @Inject(method={"invalidateItemAtlas","close"},at=@At("HEAD"))
    private void novaVisuals$releaseItems(CallbackInfo ci) {
        novaVisuals$clearItems();
    }

    @Unique private void novaVisuals$clearItems() {
        if (novaVisuals$items==null) return;
        novaVisuals$items.close();
        Arrays.fill(novaVisuals$models,null);
        novaVisuals$items=null;
    }

    @Inject(method="endFrame",at=@At("HEAD"))
    private void novaVisuals$endItems(CallbackInfo ci) {
        if (novaVisuals$items==null) return;
        long now=System.nanoTime();
        if (++novaVisuals$idleFrames==1) {
            novaVisuals$lastItem=now;
            novaVisuals$items.endFrame();
        } else if (now-novaVisuals$lastItem>60_000_000_000L) novaVisuals$clearItems();
    }

    // Intercept before vanilla rasterizes the item at 16 * GUI scale.
    // Leave the player's normal HUD and other screens on their original atlas.
    @Inject(method="lambda$prepareItemElements$0",at=@At("HEAD"),cancellable=true)
    private void novaVisuals$filterGear(MutableBoolean oversized,GuiItemAtlas vanilla,GuiItemRenderState item,CallbackInfo ci) {
        if (!(item.itemStackRenderState() instanceof TrackerPipelines.Gear gear) || item.oversizedItemBounds()!=null) return;
        if (novaVisuals$items==null) novaVisuals$items=new GuiItemAtlas(featureRenderDispatcher,1024,128);
        novaVisuals$idleFrames=0;
        var slot=novaVisuals$items.getOrUpdate(gear);
        if (slot==null) {
            // Only walk the layers on cache exhaustion. Keep every slot
            // referenced by this frame, including already submitted blits.
            var visible=new HashSet<Object>();
            renderState.forEachItem(state->{
                if (state.itemStackRenderState() instanceof TrackerPipelines.Gear g) visible.add(g.getModelIdentity());
            });
            if (!novaVisuals$items.tryPrepareFor(visible)) return;
            slot=novaVisuals$items.getOrUpdate(gear);
            if (slot==null) return;
        }
        var texture=TextureSetup.singleTexture(slot.textureView(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        int index=Math.round(slot.u0()*8)+Math.round((1-slot.v0())*8)*8;
        if (!gear.getModelIdentity().equals(novaVisuals$models[index])) {
            novaVisuals$models[index]=gear.getModelIdentity();
            novaVisuals$grid[index]=novaVisuals$spriteGrid(gear);
        }
        int grid=novaVisuals$grid[index];
        renderState.addBlitToCurrentLayer(new BlitRenderState(TrackerPipelines.gear,texture,item.pose(),
                item.x(),item.y(),item.x()+16,item.y()+16,slot.u0(),slot.u1(),slot.v0(),slot.v1(),
                gear.opacity<<24 | 128<<16 | grid<<8,item.scissorArea(),null));
        ci.cancel();
    }

    @Unique private int novaVisuals$spriteGrid(TrackerPipelines.Gear gear) {
        // A flat front-lit item is one sprite texel deep. A shield, a
        // rotated block or a special model needs the full projected render.
        if (gear.usesBlockLight()) return 0;
        double depth=gear.getModelBoundingBox().getZsize();
        if (depth<=0 || depth>0.07) return 0;
        novaVisuals$sample.setSeed(0L);
        var material=gear.pickParticleMaterial(novaVisuals$sample);
        if (material==null) return 0;
        var sprite=material.sprite().contents();
        int size=sprite.width();
        return size==sprite.height() && (size==16 || size==32)?size:0;
    }
}
