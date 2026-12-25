package dev.apsis.fabric.mixin;

import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** Chat Tweaks: the message lists (stacking repeats, click-to-copy) and the scroll position. */
@Mixin(ChatComponent.class)
public interface ChatAccessor {
    @Accessor("allMessages") List<GuiMessage> apsis$allMessages();
    @Accessor("trimmedMessages") List<GuiMessage.Line> apsis$trimmedMessages();
    @Accessor("chatScrollbarPos") int apsis$scroll();
}
