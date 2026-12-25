package dev.apsis.forge.compat;

import dev.apsis.core.Extras;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;
import net.minecraftforge.client.IItemRenderer;
import net.minecraftforge.client.MinecraftForgeClient;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/** Item Physics on 1.7.10, which has no item models: draws the dropped item lying down itself. */
public final class FlatItems {
    private FlatItems() {}
    private static final RenderBlocks BLOCKS = new RenderBlocks();

    /** False leaves the item to the game (items other mods draw themselves). */
    public static boolean draw(Extras.ItemPhysics ip, EntityItem item, double x, double y, double z, float partial) {
        ItemStack st = item.getEntityItem();
        if (st == null || st.getItem() == null) return false;
        if (MinecraftForgeClient.getItemRenderer(st, IItemRenderer.ItemRenderType.ENTITY) != null) return false;
        Block b = st.getItem() instanceof ItemBlock ? Block.getBlockFromItem(st.getItem()) : null;
        boolean cube = b != null && st.getItemSpriteNumber() == 0 && RenderBlocks.renderItemIn3d(b.getRenderType());
        int n = st.stackSize, count = n > 48 ? 5 : n > 32 ? 4 : n > 16 ? 3 : n > 1 ? 2 : 1;

        GL11.glPushMatrix();
        GL11.glEnable(GL12.GL_RESCALE_NORMAL);
        GL11.glTranslated(x, y - item.yOffset, z);
        if (item.onGround) {
            GL11.glTranslatef(0f, cube ? 0.125f : 0.02f, 0f);
            GL11.glRotatef(Extras.ItemPhysics.restAngle(item.getEntityId()), 0f, 1f, 0f);
            if (!cube || ip.blocks.value) GL11.glRotatef(90f, 1f, 0f, 0f);
        } else {
            float ang = ip.airAngle(item.age + partial, item.getEntityId());
            GL11.glTranslatef(0f, 0.25f, 0f);
            GL11.glRotatef(ang, 0f, 1f, 0f);
            GL11.glRotatef(ang * 0.8f, 1f, 0f, 0f);
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (cube) {
            mc.getTextureManager().bindTexture(TextureMap.locationBlocksTexture);
            GL11.glScalef(0.25f, 0.25f, 0.25f);
            for (int i = 0; i < count; i++) {
                GL11.glPushMatrix();
                if (i > 0) GL11.glTranslatef(0.2f * (i % 2 == 0 ? 1 : -1), 0.12f * i, 0.15f * (i % 3 - 1));
                BLOCKS.renderBlockAsItem(b, st.getItemDamage(), 1f);
                GL11.glPopMatrix();
            }
        } else {
            mc.getTextureManager().bindTexture(st.getItemSpriteNumber() == 0 ? TextureMap.locationBlocksTexture : TextureMap.locationItemsTexture);
            GL11.glEnable(GL11.GL_ALPHA_TEST);
            GL11.glScalef(0.5f, 0.5f, 0.5f);
            GL11.glTranslatef(-0.5f, -0.5f, -0.0625f * (count - 1) * 0.5f);
            int passes = st.getItem().requiresMultipleRenderPasses() ? st.getItem().getRenderPasses(st.getItemDamage()) : 1;
            for (int i = 0; i < count; i++) {
                for (int p = 0; p < passes; p++) {
                    IIcon icon = st.getItem().getIcon(st, p);
                    if (icon == null) continue;
                    int c = st.getItem().getColorFromItemStack(st, p);
                    GL11.glColor4f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f, 1f);
                    ItemRenderer.renderItemIn2D(Tessellator.instance, icon.getMaxU(), icon.getMinV(), icon.getMinU(), icon.getMaxV(),
                        icon.getIconWidth(), icon.getIconHeight(), 0.0625f);
                }
                GL11.glTranslatef(0f, 0f, 0.0725f);
            }
        }
        GL11.glColor4f(1f, 1f, 1f, 1f);
        GL11.glDisable(GL12.GL_RESCALE_NORMAL);
        GL11.glPopMatrix();
        return true;
    }
}
