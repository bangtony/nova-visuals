package nova.visuals.mixin;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import nova.visuals.MenuKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
abstract class KeyboardMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void novaVisuals$menu(long window, int action, KeyEvent event, CallbackInfo ci) {
        if (MenuKey.handle(window,action,event) || nova.visuals.Hands.key(window,action,event)
                || nova.visuals.Minimap.key(window,action,event)) ci.cancel();
    }
}
