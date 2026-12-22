package nova.visuals.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import nova.boot.Boot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatComponent.class)
abstract class SmoothChatMixin {
    @Inject(method="addMessageToDisplayQueue",at=@At("HEAD"))
    private void novaVisuals$onChat(GuiMessage message,CallbackInfo ci) {
        Boot.mod.chatMessage();
    }

    @Inject(method="extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;IIILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V",
            at=@At(value="INVOKE",target="Lorg/joml/Matrix3x2fStack;pushMatrix()Lorg/joml/Matrix3x2fStack;",shift=At.Shift.AFTER))
    private void novaVisuals$slideChat(GuiGraphicsExtractor graphics,Font font,int tick,int mx,int my,
                                       ChatComponent.DisplayMode mode,boolean focused,CallbackInfo ci) {
        float offset=Boot.mod.chatOffsetY();
        if (offset>0f) graphics.pose().translate(0f,offset);
    }
}
