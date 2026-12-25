package dev.apsis.fabric.mixin;

import dev.apsis.fabric.Hooks;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Particle Limiter: skipped particles are never created. */
@Mixin(ParticleEngine.class)
abstract class PerfParticleMixin {
    @Inject(method = "createParticle", at = @At("HEAD"), cancellable = true)
    private void apsis$limit(ParticleOptions o, double x, double y, double z, double dx, double dy, double dz, CallbackInfoReturnable<Particle> cir) {
        if (Hooks.blockParticle(o)) cir.setReturnValue(null);
    }
}
