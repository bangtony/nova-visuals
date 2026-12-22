package nova.visuals;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Resolved item models of one widget. A plain model depends only on the stack,
 * so keep it for one game tick. Models with conditions (compass, clock, bundle,
 * bow and so on) can change with every camera move and are resolved every frame. */
final class HudItems {
    private static final long TICK=50_000_000L;
    private final TrackerPipelines.Gear[] gear;
    private final ItemStack[] stacks;
    private final ItemModel[] models;
    private final Object[] owners;
    private final long[] resolved;

    HudItems(int slots) {
        gear=new TrackerPipelines.Gear[slots];
        stacks=new ItemStack[slots];
        models=new ItemModel[slots];
        owners=new Object[slots];
        resolved=new long[slots];
    }

    TrackerPipelines.Gear get(int slot,ItemStack stack,LivingEntity owner,int opacity) {
        var mc=Minecraft.getInstance();
        var id=stack.get(DataComponents.ITEM_MODEL);
        var model=id==null?null:mc.getModelManager().getItemModel(id);
        boolean plain=model instanceof CuboidItemModelWrapper;
        long now=System.nanoTime();
        var old=gear[slot];
        if (plain && old!=null && stacks[slot]==stack && models[slot]==model && owners[slot]==owner
                && old.opacity==opacity && now-resolved[slot]<TICK) return old;
        // Submitted GUI states may still hold the previous object. Never reuse it.
        var next=new TrackerPipelines.Gear(opacity);
        mc.getItemModelResolver().updateForTopItem(next,stack,ItemDisplayContext.GUI,mc.level,owner,slot);
        gear[slot]=plain?next:null;
        stacks[slot]=stack;
        models[slot]=model;
        owners[slot]=owner;
        resolved[slot]=now;
        return next;
    }

    void clear() {
        java.util.Arrays.fill(gear,null);
        java.util.Arrays.fill(stacks,null);
        java.util.Arrays.fill(models,null);
        java.util.Arrays.fill(owners,null);
    }
}
