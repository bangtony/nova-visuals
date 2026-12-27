package nova.visuals;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Objects;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Player inventory indices, never menu indices. Unspecified slots are free space, not instructions to empty them. */
final class CollectorKit {
    static final int SIZE=41, BAG=36;
    final ItemStack[] wants=new ItemStack[SIZE];
    final Slot[] own=new Slot[SIZE];
    final ArrayList<Slot> storage=new ArrayList<>();
    final int[] need=new int[SIZE],missing=new int[SIZE];
    private final int[] spare=new int[SIZE];
    int durability;
    boolean variants,potions,legacy;
    Container bag;

    CollectorKit() { Arrays.fill(wants,ItemStack.EMPTY); }

    /** Keep identifying components only. In particular do not save container contents, books or arbitrary server tags. */
    static ItemStack sample(ItemStack source) {
        if (source.isEmpty()) return ItemStack.EMPTY;
        var item=new ItemStack(source.getItem(),source.getCount());
        item.set(DataComponents.CUSTOM_NAME,source.get(DataComponents.CUSTOM_NAME));
        item.set(DataComponents.POTION_CONTENTS,source.get(DataComponents.POTION_CONTENTS));
        item.set(DataComponents.ENCHANTMENTS,source.get(DataComponents.ENCHANTMENTS));
        item.set(DataComponents.STORED_ENCHANTMENTS,source.get(DataComponents.STORED_ENCHANTMENTS));
        // How far a rocket flies.
        item.set(DataComponents.FIREWORKS,source.get(DataComponents.FIREWORKS));
        return item;
    }

    static String encode(Container bag,HolderLookup.Provider registries) {
        var ops=registries.createSerializationContext(JsonOps.INSTANCE);
        var slots=new com.google.gson.JsonObject();
        for (int i=0;i<SIZE;i++) {
            var stack=bag.getItem(i);
            if (!stack.isEmpty()) slots.add(Integer.toString(i),ItemStack.CODEC.encodeStart(ops,sample(stack)).getOrThrow());
        }
        return slots.isEmpty()?"":slots.toString();
    }

    void decode(String json,HolderLookup.Provider registries) {
        Arrays.fill(wants,ItemStack.EMPTY);
        legacy=!json.startsWith("{");
        if (json.isEmpty()) return;
        if (legacy) {
            // Kits saved by 0.5.1 have no data about names or enchantments.
            for (var entry:json.split(";")) {
                var parts=entry.split("~",-1);
                if (parts.length!=4) continue;
                try {
                    int i=Integer.parseInt(parts[0]);
                    if (i<0 || i>=SIZE) continue;
                    var item=net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(parts[1]));
                    var stack=new ItemStack(item,Math.clamp(Integer.parseInt(parts[2]),1,99));
                    if (!parts[3].isEmpty()) {
                        var potion=net.minecraft.core.registries.BuiltInRegistries.POTION.get(net.minecraft.resources.Identifier.parse(parts[3]));
                        if (potion.isEmpty()) continue;
                        stack.set(DataComponents.POTION_CONTENTS,new net.minecraft.world.item.alchemy.PotionContents(potion.get()));
                    }
                    wants[i]=stack;
                } catch (RuntimeException ignored) {}
            }
            return;
        }
        var ops=registries.createSerializationContext(JsonOps.INSTANCE);
        var slots=JsonParser.parseString(json).getAsJsonObject();
        for (int i=0;i<SIZE;i++) {
            var entry=slots.get(Integer.toString(i));
            if (entry!=null) wants[i]=ItemStack.CODEC.parse(ops,entry).getOrThrow();
        }
    }

    boolean bind(AbstractContainerMenu menu,Inventory bag) {
        this.bag=bag;
        Arrays.fill(own,null);
        storage.clear();
        for (var slot:menu.slots) {
            int n=slot.getContainerSlot();
            if (slot.container==bag) {
                if (n>=0 && n<SIZE) own[n]=slot;
            } else if (menu instanceof net.minecraft.world.inventory.ChestMenu || menu instanceof net.minecraft.world.inventory.ShulkerBoxMenu)
                storage.add(slot);
        }
        for (int i=0;i<BAG;i++) if (own[i]==null) return false;
        return true;
    }

    boolean accepts(ItemStack wanted,ItemStack item) {
        if (wanted.isEmpty() || item.isEmpty() || !ItemStack.isSameItem(wanted,item)) return false;
        if (item.isDamageableItem() && (item.getMaxDamage()-item.getDamageValue())*100L<durability*(long)item.getMaxDamage()) return false;
        if (potions && !Objects.equals(wanted.get(DataComponents.POTION_CONTENTS),item.get(DataComponents.POTION_CONTENTS))) return false;
        return legacy || !variants || Objects.equals(wanted.get(DataComponents.CUSTOM_NAME),item.get(DataComponents.CUSTOM_NAME))
                && Objects.equals(wanted.get(DataComponents.ENCHANTMENTS),item.get(DataComponents.ENCHANTMENTS))
                && Objects.equals(wanted.get(DataComponents.STORED_ENCHANTMENTS),item.get(DataComponents.STORED_ENCHANTMENTS))
                && Objects.equals(wanted.get(DataComponents.FIREWORKS),item.get(DataComponents.FIREWORKS));
    }
    /** Something in the opened thing is still needed. */
    boolean offered() {
        for (int k=0;k<storage.size();k++) {
            var stack=storage.get(k).getItem();
            if (!stack.isEmpty()) for (int i=0;i<SIZE;i++) if (missing[i]>0 && accepts(wants[i],stack)) return true;
        }
        return false;
    }
    /** How much of the kit is there, from 0 to 1. */
    float full() {
        int all=0,rest=0;
        for (int i=0;i<SIZE;i++) {
            all+=wants[i].getCount();
            rest+=missing[i];
        }
        return all==0?0:1-rest/(float)all;
    }

    /** Count a stack only once even if two rows of the kit need the same item. */
    void count() {
        for (int i=0;i<SIZE;i++) {
            var stack=bag.getItem(i);
            int keep=accepts(wants[i],stack)?Math.min(wants[i].getCount(),stack.getCount()):0;
            need[i]=missing[i]=wants[i].getCount()-keep;
            spare[i]=stack.getCount()-keep;
        }
        for (int i=0;i<SIZE;i++) {
            for (int j=0;j<SIZE && missing[i]>0;j++) {
                if (spare[j]==0 || !accepts(wants[i],bag.getItem(j))) continue;
                int take=Math.min(missing[i],spare[j]);
                missing[i]-=take;
                spare[j]-=take;
            }
        }
    }

    record Move(Slot from,Slot to,int amount) {}

    /** Prefer the player's own items. Never swap a player's item into storage. */
    Move next() {
        for (int i=0;i<SIZE;i++) {
            if (need[i]==0 || own[i]==null) continue;
            for (int j=0;j<SIZE;j++) {
                if (j==i || own[j]==null || j>=BAG && wants[j].isEmpty()) continue;
                var source=bag.getItem(j);
                int free=source.getCount()-(accepts(wants[j],source)?wants[j].getCount():0);
                if (free<=0) continue;
                Move move=plan(i,own[j],free,true);
                if (move!=null) return move;
            }
        }
        for (int i=0;i<SIZE;i++) if (missing[i]>0) {
            for (var slot:storage) {
                int free=Math.min(missing[i],slot.getItem().getCount());
                if (own[i]==null) {
                    // Armor and off-hand slots are absent from a chest menu. Stage only missing items.
                    if (!accepts(wants[i],slot.getItem())) continue;
                    var space=empty();
                    if (space!=null) return new Move(slot,space,free);
                    continue;
                }
                Move move=plan(i,slot,free,false);
                if (move!=null) return move;
            }
        }
        return null;
    }

    private Slot empty() {
        for (int i=0;i<BAG;i++) if (!own[i].hasItem() && wants[i].isEmpty()) return own[i];
        for (int i=0;i<BAG;i++) if (!own[i].hasItem()) return own[i];
        return null;
    }

    private Move plan(int i,Slot from,int free,boolean player) {
        var source=from.getItem();
        if (!accepts(wants[i],source)) return null;
        var target=own[i];
        if (!target.mayPlace(source)) return null;
        var there=target.getItem();
        int amount=Math.min(free,need[i]);
        if (there.isEmpty() || ItemStack.isSameItemSameComponents(source,there)) {
            amount=Math.min(amount,target.getMaxStackSize(source)-there.getCount());
            if (amount<=0) return null;
            return new Move(from,target,amount);
        }
        // Two non-stackable variants cannot be added together. Leave a matching partial stack in place.
        if (accepts(wants[i],there)) return null;
        if (player && from.mayPlace(there) && free==source.getCount() && source.getCount()==amount
                && !source.has(DataComponents.BUNDLE_CONTENTS) && !there.has(DataComponents.BUNDLE_CONTENTS))
            return new Move(from,target,amount);
        var space=empty();
        return space==null?null:new Move(target,space,there.getCount());
    }
}
