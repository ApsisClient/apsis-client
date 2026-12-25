package dev.apsis.fabric.mixin;

import dev.apsis.fabric.ExtrasHooks;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Chat Tweaks (timestamps, [x2] stacking, background opacity). */
@Mixin(ChatComponent.class)
abstract class ChatMixin {
    @ModifyVariable(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V",
        at = @At("HEAD"), argsOnly = true)
    private Component apsis$incoming(Component msg) {
        return ExtrasHooks.incoming((ChatComponent) (Object) this, msg);
    }

//#if MC>=12111
    @ModifyArg(method = "render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/gui/Font;IIIZZ)V",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/ChatComponent;render(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IIZ)V"),
        index = 0)
    private ChatComponent.ChatGraphicsAccess apsis$background(ChatComponent.ChatGraphicsAccess access) {
        return ExtrasHooks.chatAccess(access);
    }
    //#else
    /** The black line backgrounds, drawn with Chat Tweaks' opacity. */
    //#if MC>=12106
    // The lines are drawn in a lambda, which only has its intermediary name (1.21.6 - 1.21.10).
    @ModifyArg(method = "method_71992", remap = false, index = 4,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;fill(IIIII)V", remap = true))
    //#else
    @ModifyArg(method = "render", index = 4, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;fill(IIIII)V"))
    //#endif
    private int apsis$background(int color) { return ExtrasHooks.chatFill(color); }
    //#endif
}
