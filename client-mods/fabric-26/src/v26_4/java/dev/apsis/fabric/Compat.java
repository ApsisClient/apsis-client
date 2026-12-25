package dev.apsis.fabric;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.apsis.fabric.mixin.OverlayTextureAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.texture.MipmapStrategy;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.TextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.client.resources.metadata.texture.TextureMetadataSection;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.ARGB;

import java.io.IOException;
import java.nio.file.Path;

/** Minecraft 26.4.x: texture providers, GuiPipeline, GPU-only overlay texture. */
final class Compat {
    private Compat() {}

    static void blitSprite(GuiGraphicsExtractor g, Identifier sprite, int x, int y, int w, int h) {
        g.blitSprite(GuiPipeline.TEXTURED, sprite, x, y, w, h);
    }

    static void blit(GuiGraphicsExtractor g, Identifier tex, int x, int y, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, tex, x, y, 0f, 0f, w, h, w, h);
    }

    static void registerTexture(Identifier id, byte[] png) {
        Minecraft.getInstance().getTextureManager().registerProvider(id, new PngProvider(png));
    }

    /** A PNG from our jar, sampled smoothly (plain Fabric Loader doesn't expose mod assets). */
    private static final class PngProvider implements TextureProvider<TextureContents, TextureResources> {
        private final byte[] png;
        PngProvider(byte[] png) { this.png = png; }

        public TextureContents prepareState(ResourceManager rm, Identifier id) throws IOException {
            return new TextureContents(NativeImage.read(png), new TextureMetadataSection(true, true, MipmapStrategy.AUTO, 0f));
        }
        public TextureContents missingState() { return TextureContents.createMissing(); }
        public TextureResources createTexture(TextureContents state, Identifier id) {
            GpuSampler sampler = RenderSystem.getSamplerCache().getSampler(
                AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR, false);
            return TextureResources.from2dImage(id::toString, state.image(), sampler);
        }
        public void dumpContents(Identifier id, Path dir, TextureResources texture) { texture.dumpContents(id, dir); }
        public void releaseTexture(TextureResources texture) { texture.close(); }
    }

    private static GpuTexture hitTexture;

    /**
     * Writes the entity overlay texture with our hurt tint in rows 0-7 (rows 8-15 as vanilla).
     * Vanilla closes its own copy after upload, so the first call swaps in a texture we keep open.
     */
    static void writeHitColor(Minecraft mc, int pixel) {
        GpuDevice device = RenderSystem.getDevice();
        OverlayTextureAccessor overlay = (OverlayTextureAccessor) mc.gameRenderer.overlayTexture();
        if (hitTexture == null || hitTexture.isClosed()) {
            hitTexture = device.createTexture(() -> "Apsis Entity Color Overlay",
                GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, 16, 16, 1, 1);
            GpuTextureView old = overlay.apsis$textureView();
            overlay.apsis$setTextureView(device.createTextureView(hitTexture));
            old.close();
        }
        try (NativeImage img = new NativeImage(16, 16, false)) {
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    img.setPixel(x, y, y < 8 ? pixel : ARGB.white((int) ((1.0F - x / 15.0F * 0.75F) * 255.0F)));
                }
            }
            img.writeToGpuTexture(device.createCommandEncoder(), hitTexture);
        }
    }

    /** Self-test: a key press as the input layer would deliver it. */
    static net.minecraft.client.input.KeyEvent keyEvent(int key) { return new net.minecraft.client.input.KeyEvent(key, 0, 0, false); }
}
