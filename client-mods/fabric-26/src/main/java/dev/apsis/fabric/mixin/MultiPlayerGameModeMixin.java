package dev.apsis.fabric.mixin;

import dev.apsis.core.Apsis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin {
    /** Reach Display + Combo Counter. */
    @Inject(method = "attack", at = @At("HEAD"))
    private void apsis$attack(Player player, Entity target, CallbackInfo ci) {
        Apsis a = Apsis.get();
        if (a == null) return;
        HitResult hit = Minecraft.getInstance().hitResult;
        Vec3 eye = player.getEyePosition();
        double dist = hit instanceof EntityHitResult && ((EntityHitResult) hit).getEntity() == target
            ? eye.distanceTo(hit.getLocation()) : Math.sqrt(target.getBoundingBox().distanceToSqr(eye));
        boolean fresh = !(target instanceof LivingEntity) || ((LivingEntity) target).hurtTime == 0;
        a.onAttack(dist, fresh);
    }
}
