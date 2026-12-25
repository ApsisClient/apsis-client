package dev.apsis.fabric;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import dev.apsis.fabric.mixin.OverlayTextureAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.io.IOException;

/** Minecraft 26.3: CPU-side DynamicTexture, RenderPipelines. */
final class Compat {
    private Compat() {}

    static void blitSprite(GuiGraphicsExtractor g, Identifier sprite, int x, int y, int w, int h) {
        g.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, w, h);
    }

    static void blit(GuiGraphicsExtractor g, Identifier tex, int x, int y, int w, int h) {
        g.blit(RenderPipelines.GUI_TEXTURED, tex, x, y, 0f, 0f, w, h, w, h);
    }

    /** Registers a PNG with smooth (linear, clamped) sampling. */
    static void registerTexture(Identifier id, byte[] png) throws IOException {
        NativeImage img = NativeImage.read(png);
        DynamicTexture tex = new DynamicTexture(() -> "Apsis " + id, img) {
            {
                this.sampler = RenderSystem.getSamplerCache().getSampler(
                    AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR, false);
            }
        };
        Minecraft.getInstance().getTextureManager().register(id, tex);
    }

    /** Rewrites rows 0-7 (the hurt tint) of the entity overlay texture. */
    static void writeHitColor(Minecraft mc, int pixel) {
        DynamicTexture tex = ((OverlayTextureAccessor) mc.gameRenderer.overlayTexture()).apsis$texture();
        NativeImage img = tex.getPixels();
        if (img == null) return;
        for (int y = 0; y < 8; y++) for (int x = 0; x < 16; x++) img.setPixel(x, y, pixel);
        tex.upload();
    }

    /** Self-test: a key press as the input layer would deliver it. */
    static net.minecraft.client.input.KeyEvent keyEvent(int key) { return new net.minecraft.client.input.KeyEvent(key, 0, 0); }
}
