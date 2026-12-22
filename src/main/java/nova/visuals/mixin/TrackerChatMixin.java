package nova.visuals.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import nova.boot.Boot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChatScreen.class)
abstract class TrackerChatMixin extends Screen {
    protected TrackerChatMixin(Component title) { super(title); }

    @Inject(method="extractRenderState",at=@At("TAIL"))
    private void novaVisuals$draw(GuiGraphicsExtractor g,int x,int y,float tick,CallbackInfo ci) { Boot.mod.chat(this,g,x,y); }

    @Inject(method="mouseClicked",at=@At("HEAD"),cancellable=true)
    private void novaVisuals$grab(MouseButtonEvent event,boolean twice,CallbackInfoReturnable<Boolean> ci) {
        if (Boot.mod.chatClick(this,event)) ci.setReturnValue(true);
    }
    @Inject(method="mouseScrolled",at=@At("HEAD"),cancellable=true)
    private void novaVisuals$resize(double x,double y,double horizontal,double vertical,CallbackInfoReturnable<Boolean> ci) {
        if (Boot.mod.chatScroll(this,x,y,vertical)) ci.setReturnValue(true);
    }
    @Override public boolean mouseDragged(MouseButtonEvent e,double dx,double dy) {
        return Boot.mod.chatDrag(this,e) || super.mouseDragged(e,dx,dy);
    }
    @Override public boolean mouseReleased(MouseButtonEvent e) {
        return Boot.mod.chatRelease(this,e) || super.mouseReleased(e);
    }
    @Inject(method="removed",at=@At("HEAD"))
    private void novaVisuals$save(CallbackInfo ci) { Boot.mod.chatClosed(this); }
}
