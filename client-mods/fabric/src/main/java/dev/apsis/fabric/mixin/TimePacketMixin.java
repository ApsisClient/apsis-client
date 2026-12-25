package dev.apsis.fabric.mixin;

import dev.apsis.fabric.Hooks;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Server TPS: the server sends its clock once a second; how fast it advances is its tick rate. */
@Mixin(ClientPacketListener.class)
abstract class TimePacketMixin {
    @Inject(method = "handleSetTime", at = @At("HEAD"))
    private void apsis$tps(ClientboundSetTimePacket packet, CallbackInfo ci) {
        //#if MC>=12102
        Hooks.serverTime(packet.gameTime());
        //#else
        Hooks.serverTime(packet.getGameTime());
        //#endif
    }
}
