package dev.apsis.fabric.mixin;

import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;
import java.util.UUID;

/** Boss Bar module: how many bars are showing (for its size in the HUD editor). */
@Mixin(BossHealthOverlay.class)
public interface BossOverlayAccessor {
    @Accessor("events") Map<UUID, LerpingBossEvent> apsis$events();
}
