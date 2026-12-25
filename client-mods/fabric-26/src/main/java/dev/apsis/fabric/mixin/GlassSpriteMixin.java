package dev.apsis.fabric.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import dev.apsis.fabric.Hooks;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Optional;

/** Clear Glass: edits the glass textures as the block atlas loads them. */
@Mixin(SpriteContents.class)
abstract class GlassSpriteMixin {
    @Inject(method = "<init>(Lnet/minecraft/resources/Identifier;Lnet/minecraft/client/resources/metadata/animation/FrameSize;Lcom/mojang/blaze3d/platform/NativeImage;Ljava/util/Optional;Ljava/util/List;Ljava/util/Optional;)V", at = @At("TAIL"))
    private void apsis$glass(Identifier name, FrameSize size, NativeImage image, Optional<?> anim, List<?> meta, Optional<?> texture, CallbackInfo ci) {
        Hooks.editGlass(name.getPath(), image);
    }
}
