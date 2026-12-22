package nova.visuals.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import nova.visuals.TrackerLayout;
import nova.visuals.ArmorLayout;
import nova.visuals.PotionLayout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChatScreen.class)
abstract class TrackerChatMixin extends Screen {
    @Unique private final TrackerLayout novaVisuals$map=TrackerLayout.minimap();
    @Unique private final TrackerLayout novaVisuals$inventory=new TrackerLayout(true,true);
    @Unique private final PotionLayout novaVisuals$potions=new PotionLayout();
    @Unique private final ArmorLayout novaVisuals$armor=new ArmorLayout();
    @Unique private final TrackerLayout novaVisuals$layout=new TrackerLayout(true);
    protected TrackerChatMixin(Component title) { super(title); }

    @Inject(method="extractRenderState",at=@At("TAIL"))
    private void novaVisuals$card(GuiGraphicsExtractor g,int x,int y,float tick,CallbackInfo ci) {
        novaVisuals$layout.draw(g,x,y);
        novaVisuals$inventory.draw(g,x,y);
        novaVisuals$armor.draw(g,x,y);
        novaVisuals$potions.draw(g,x,y);
        novaVisuals$map.draw(g,x,y);
    }
    @Inject(method="mouseClicked",at=@At("HEAD"),cancellable=true)
    private void novaVisuals$grab(MouseButtonEvent event,boolean twice,CallbackInfoReturnable<Boolean> ci) {
        if (novaVisuals$map.click(event) || novaVisuals$potions.click(event) || novaVisuals$armor.click(event) || novaVisuals$inventory.click(event) || novaVisuals$layout.click(event)) ci.setReturnValue(true);
    }
    @Inject(method="mouseScrolled",at=@At("HEAD"),cancellable=true)
    private void novaVisuals$resize(double x,double y,double horizontal,double vertical,CallbackInfoReturnable<Boolean> ci) {
        if (novaVisuals$map.scroll(x,y,vertical) || novaVisuals$potions.scroll(x,y,vertical) || novaVisuals$armor.scroll(x,y,vertical) || novaVisuals$inventory.scroll(x,y,vertical) || novaVisuals$layout.scroll(x,y,vertical)) ci.setReturnValue(true);
    }
    @Override public boolean mouseDragged(MouseButtonEvent e,double dx,double dy) {
        return novaVisuals$map.drag(e) || novaVisuals$potions.drag(e) || novaVisuals$armor.drag(e) || novaVisuals$inventory.drag(e) || novaVisuals$layout.drag(e) || super.mouseDragged(e,dx,dy);
    }
    @Override public boolean mouseReleased(MouseButtonEvent e) {
        return novaVisuals$map.release(e) || novaVisuals$potions.release(e) || novaVisuals$armor.release(e) || novaVisuals$inventory.release(e) || novaVisuals$layout.release(e) || super.mouseReleased(e);
    }
    @Inject(method="removed",at=@At("HEAD"))
    private void novaVisuals$save(CallbackInfo ci) { novaVisuals$map.finish(); novaVisuals$potions.finish(); novaVisuals$armor.finish(); novaVisuals$inventory.finish(); novaVisuals$layout.finish(); }
}
