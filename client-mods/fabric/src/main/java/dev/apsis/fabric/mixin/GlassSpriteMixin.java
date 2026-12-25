package dev.apsis.fabric.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import dev.apsis.fabric.Hooks;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Clear Glass: edits the glass textures as the block atlas loads them. */
@Mixin(SpriteContents.class)
abstract class GlassSpriteMixin {
    @Shadow @Final Identifier name;
    @Shadow @Final private NativeImage originalImage;

    //#if MC>=12111
    @Inject(method = "<init>(Lnet/minecraft/resources/Identifier;Lnet/minecraft/client/resources/metadata/animation/FrameSize;Lcom/mojang/blaze3d/platform/NativeImage;Ljava/util/Optional;Ljava/util/List;Ljava/util/Optional;)V", at = @At("TAIL"))
    //#elseif MC>=12109
    @Inject(method = "<init>(Lnet/minecraft/resources/Identifier;Lnet/minecraft/client/resources/metadata/animation/FrameSize;Lcom/mojang/blaze3d/platform/NativeImage;Ljava/util/Optional;Ljava/util/List;)V", at = @At("TAIL"))
    //#else
    @Inject(method = "<init>", at = @At("TAIL"))
    //#endif
    private void apsis$glass(CallbackInfo ci) {
        Hooks.editGlass(name.getPath(), originalImage);
    }
}
