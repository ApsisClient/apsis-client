package dev.apsis.forge;

import dev.apsis.core.Apsis;
import dev.apsis.core.Extras;
import dev.apsis.core.Game;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ChatLine;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
//#if MC>=10800
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.util.BlockPos;
//#endif
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityTNTPrimed;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemMap;
import net.minecraft.item.ItemStack;
import net.minecraft.scoreboard.Score;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatStyle;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.storage.MapData;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.client.event.DrawBlockHighlightEvent;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * 1.8.9 side of the Extras modules: map tooltip, waypoints, TNT timer, block outline, item
 * physics, chat tweaks, scoreboard and boss bar. Events here; ASM hooks are the static methods.
 */
public final class ExtrasForge {
    private final Minecraft mc = Minecraft.getMinecraft();
    private final ForgeRender render = new ForgeRender();

    // ================================================================ ASM hooks

    /** GuiIngame.renderScoreboard: skipped while the Apsis scoreboard is on. */
    public static boolean hideSidebar() {
        Apsis a = Apsis.get();
        return a != null && a.scoreboard.enabled;
    }

    /** GuiNewChat.drawChat's drawRect calls: the black line background follows Chat Tweaks. */
    public static void chatRect(int l, int t, int r, int b, int color) {
        Apsis a = Apsis.get();
        if (a != null && (color & 0xFFFFFF) == 0) {
            float f = a.chatTweaks.backgroundFactor();
            if (f < 0.999f) {
                int alpha = Math.round(((color >>> 24) & 0xFF) * f);
                if (alpha <= 0) return;
                color = alpha << 24;
            }
        }
        Gui.drawRect(l, t, r, b, color);
    }

    /**
     * RenderEntityItem's transform step: with Item Physics on, positions the item flat on the
     * ground (or tumbling in the air) and returns how many copies to draw; -1 = vanilla.
     */
//#if MC>=10800
    public static int itemTransform(EntityItem item, double x, double y, double z, float partial, IBakedModel model) {
        Apsis a = Apsis.get();
        if (a == null || !a.itemPhysics.enabled) return -1;
        ItemStack stack = item.getEntityItem();
        if (stack == null || stack.getItem() == null) return 0;
        Extras.ItemPhysics ip = a.itemPhysics;
        boolean block = model.isGui3d();
        int n = stack.stackSize;
        int count = n > 48 ? 5 : n > 32 ? 4 : n > 16 ? 3 : n > 1 ? 2 : 1;
        float groundScale = model.getItemCameraTransforms().getTransform(ItemCameraTransforms.TransformType.GROUND).scale.y;
        GlStateManager.translate((float) x, (float) y, (float) z);
        if (item.onGround) {
            if (!block || ip.blocks.value) {
                GlStateManager.translate(0f, block ? 0.25f * groundScale : 0.02f, 0f);
                GlStateManager.rotate(Extras.ItemPhysics.restAngle(item.getEntityId()), 0f, 1f, 0f);
                GlStateManager.rotate(90f, 1f, 0f, 0f);
            } else {
                GlStateManager.translate(0f, 0.25f * groundScale, 0f);
                GlStateManager.rotate(Extras.ItemPhysics.restAngle(item.getEntityId()), 0f, 1f, 0f);
            }
        } else {
            float ang = ip.airAngle(item.getAge() + partial, item.getEntityId());
            GlStateManager.translate(0f, 0.25f, 0f);
            GlStateManager.rotate(ang, 0f, 1f, 0f);
            GlStateManager.rotate(ang * 0.8f, 1f, 0f, 0f);
        }
        if (!block) GlStateManager.translate(0f, 0f, -0.046875f * (count - 1) * 0.5f);
        GlStateManager.color(1f, 1f, 1f, 1f);
        return count;
    }
//#else
    public static boolean drawItem(EntityItem item, double x, double y, double z, float partial) {
        Apsis a = Apsis.get();
        if (a == null || !a.itemPhysics.enabled) return false;
        return dev.apsis.forge.compat.FlatItems.draw(a.itemPhysics, item, x, y, z, partial);
    }
//#endif

    // ================================================================ sidebar

    static Game.Sidebar sidebar(Minecraft mc) {
        if (mc.theWorld == null || mc.thePlayer == null) return null;
        Scoreboard sb = mc.theWorld.getScoreboard();
        ScoreObjective obj = null;
        ScorePlayerTeam team = sb.getPlayersTeam(mc.thePlayer.getName());
        //#if MC>=10800
        if (team != null) {
            int c = team.getChatFormat().getColorIndex();
            if (c >= 0) obj = sb.getObjectiveInDisplaySlot(3 + c);
        }
        //#endif
        if (obj == null) obj = sb.getObjectiveInDisplaySlot(1);
        if (obj == null) return null;
        List<Score> list = new ArrayList<Score>();
        Collection<Score> all = sb.getSortedScores(obj);
        for (Score s : all) if (s.getPlayerName() != null && !s.getPlayerName().startsWith("#")) list.add(s);
        if (list.size() > 15) list = list.subList(list.size() - 15, list.size());
        List<Object> names = new ArrayList<Object>(), scores = new ArrayList<Object>();
        for (int i = list.size() - 1; i >= 0; i--) {
            Score s = list.get(i);
            names.add(ScorePlayerTeam.formatPlayerName(sb.getPlayersTeam(s.getPlayerName()), s.getPlayerName()));
            scores.add(EnumChatFormatting.RED + "" + s.getScorePoints());
        }
        return new Game.Sidebar(obj.getDisplayName(), names, scores);
    }

    // ================================================================== events

    @SubscribeEvent
    public void onWorldRender(RenderWorldLastEvent e) {
        Apsis a = Apsis.get();
        if (a == null || mc.theWorld == null || mc.thePlayer == null) return;
        try {
            if (a.waypoints.enabled) waypoints(a, e.partialTicks);
            if (a.tntTimer.enabled) tnt(a, e.partialTicks);
        } catch (RuntimeException ex) {
            System.err.println("[Apsis] World render: " + ex);
        }
    }

    private void waypoints(Apsis a, float partial) {
        Extras.Waypoints wp = a.waypoints;
        RenderManager rm = mc.getRenderManager();
        double vx = rm.viewerPosX, vy = rm.viewerPosY, vz = rm.viewerPosZ;
        Entity view = ForgeGame.view(mc);
        double ex = vx, ey = vy + (view == null ? 1.62 : view.getEyeHeight()), ez = vz;
        for (Extras.Waypoint w : wp.visible(ApsisForge.GAME)) {
            double cx = w.x + 0.5, cy = w.y + 0.5, cz = w.z + 0.5;
            double dx = cx - ex, dy = cy - ey, dz = cz - ez;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            int color = 0xFF000000 | w.color;
            if (wp.beam.value) {
                double bx = cx, bz = cz;
                double fd = Math.sqrt((bx - ex) * (bx - ex) + (bz - ez) * (bz - ez));
                if (fd > 96) { bx = ex + (bx - ex) / fd * 96; bz = ez + (bz - ez) / fd * 96; }
                beam(bx - vx, w.y - vy, 256 - vy, bz - vz, color);
            }
            double shown = Math.min(dist, 48);
            double lx, ly, lz;
            if (dist < 0.01) { lx = cx; ly = cy; lz = cz; }
            else { lx = ex + dx * shown / dist; ly = ey + dy * shown / dist + 0.6 * shown / 48 + 0.4; lz = ez + dz * shown / dist; }
            float scale = (float) (wp.labelScale.value * Math.max(1.0, shown / 10.0));
            label(wp.label(w, dist), lx - vx, ly - vy, lz - vz, color, scale, wp.throughWalls.value);
        }
    }

    private void tnt(Apsis a, float partial) {
        RenderManager rm = mc.getRenderManager();
        for (Entity e : new ArrayList<Entity>(mc.theWorld.loadedEntityList)) {
            if (!(e instanceof EntityTNTPrimed)) continue;
            double secs = (((EntityTNTPrimed) e).fuse - partial) / 20.0;
            if (secs < -0.05) continue;
            double x = e.lastTickPosX + (e.posX - e.lastTickPosX) * partial - rm.viewerPosX;
            double y = e.lastTickPosY + (e.posY - e.lastTickPosY) * partial - rm.viewerPosY + e.height + 0.5;
            double z = e.lastTickPosZ + (e.posZ - e.lastTickPosZ) * partial - rm.viewerPosZ;
            label(a.tntTimer.text(secs), x, y, z, 0xFF000000 | Extras.TntTimer.color(secs), (float) (1.4 * a.tntTimer.scale.value),
                a.tntTimer.throughWalls.value);
        }
    }

    /** Name-tag style text facing the camera, like the game's own nametags. */
    private void label(String text, double x, double y, double z, int color, float scale, boolean throughWalls) {
        RenderManager rm = mc.getRenderManager();
        FontRenderer font = mc.fontRendererObj;
        float s = 0.016666668f * 1.6f * scale;
        GlStateManager.pushMatrix();
        GlStateManager.translate((float) x, (float) y, (float) z);
        GL11.glNormal3f(0f, 1f, 0f);
        GlStateManager.rotate(-rm.playerViewY, 0f, 1f, 0f);
        GlStateManager.rotate(rm.playerViewX * (mc.gameSettings.thirdPersonView == 2 ? -1 : 1), 1f, 0f, 0f);
        GlStateManager.scale(-s, -s, s);
        GlStateManager.disableLighting();
        GlStateManager.depthMask(false);
        if (throughWalls) GlStateManager.disableDepth();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        int w = font.getStringWidth(text) / 2;
        GlStateManager.disableTexture2D();
        Tessellator t = Tessellator.getInstance();
        WorldRenderer wr = t.getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        wr.pos(-w - 2, -2, 0).color(0f, 0f, 0f, 0.35f).endVertex();
        wr.pos(-w - 2, 9, 0).color(0f, 0f, 0f, 0.35f).endVertex();
        wr.pos(w + 2, 9, 0).color(0f, 0f, 0f, 0.35f).endVertex();
        wr.pos(w + 2, -2, 0).color(0f, 0f, 0f, 0.35f).endVertex();
        t.draw();
        GlStateManager.enableTexture2D();
        font.drawString(text, -w, 0, color);
        GlStateManager.enableDepth();
        GlStateManager.depthMask(true);
        GlStateManager.enableLighting();
        GlStateManager.disableBlend();
        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.popMatrix();
    }

    /** A thin see-through column with a bright core line. */
    private void beam(double x, double y1, double y2, double z, int color) {
        float r = ((color >> 16) & 255) / 255f, g = ((color >> 8) & 255) / 255f, b = (color & 255) / 255f;
        double h = 0.12;
        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();
        GlStateManager.disableCull();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.depthMask(false);
        Tessellator t = Tessellator.getInstance();
        WorldRenderer wr = t.getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        double[][] faces = {{-h, -h, h, -h}, {h, -h, h, h}, {h, h, -h, h}, {-h, h, -h, -h}};
        for (double[] f : faces) {
            wr.pos(x + f[0], y1, z + f[1]).color(r, g, b, 0.38f).endVertex();
            wr.pos(x + f[2], y1, z + f[3]).color(r, g, b, 0.38f).endVertex();
            wr.pos(x + f[2], y2, z + f[3]).color(r, g, b, 0.38f).endVertex();
            wr.pos(x + f[0], y2, z + f[1]).color(r, g, b, 0.38f).endVertex();
        }
        t.draw();
        GL11.glLineWidth(2f);
        wr.begin(GL11.GL_LINES, DefaultVertexFormats.POSITION_COLOR);
        wr.pos(x, y1, z).color(r, g, b, 1f).endVertex();
        wr.pos(x, y2, z).color(r, g, b, 1f).endVertex();
        t.draw();
        GL11.glLineWidth(1f);
        GlStateManager.depthMask(true);
        GlStateManager.enableCull();
        GlStateManager.enableTexture2D();
        GlStateManager.disableBlend();
    }

    @SubscribeEvent
    public void onBlockHighlight(DrawBlockHighlightEvent e) {
        Apsis a = Apsis.get();
        if (a == null || !a.blockOutline.enabled || e.target == null || e.target.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return;
        e.setCanceled(true);
//#if MC>=10800
        BlockPos pos = e.target.getBlockPos();
        Block block = mc.theWorld.getBlockState(pos).getBlock();
        if (block.getMaterial() == Material.air || !mc.theWorld.getWorldBorder().contains(pos)) return;
        block.setBlockBoundsBasedOnState(mc.theWorld, pos);
//#else
        int bx = e.target.blockX, by = e.target.blockY, bz = e.target.blockZ;
        Block block = mc.theWorld.getBlock(bx, by, bz);
        if (block.getMaterial() == Material.air) return;
        block.setBlockBoundsBasedOnState(mc.theWorld, bx, by, bz);
//#endif
        EntityPlayer p = e.player;
        float pt = e.partialTicks;
        double px = p.lastTickPosX + (p.posX - p.lastTickPosX) * pt;
        double py = p.lastTickPosY + (p.posY - p.lastTickPosY) * pt;
        double pz = p.lastTickPosZ + (p.posZ - p.lastTickPosZ) * pt;
//#if MC>=10800
        AxisAlignedBB bb = block.getSelectedBoundingBox(mc.theWorld, pos)
//#else
        AxisAlignedBB bb = block.getSelectedBoundingBoxFromPool(mc.theWorld, bx, by, bz)
//#endif
            .expand(0.002, 0.002, 0.002).offset(-px, -py, -pz);
        Extras.BlockOutline o = a.blockOutline;
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.disableTexture2D();
        GlStateManager.depthMask(false);
        if (o.fill.value) {
            int c = o.fillArgb();
            fillBox(bb, ((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f, ((c >>> 24) & 255) / 255f);
        }
        GL11.glLineWidth((float) o.thickness.value);
        int c = o.lineArgb();
        RenderGlobal.drawOutlinedBoundingBox(bb, (c >> 16) & 255, (c >> 8) & 255, c & 255, (c >>> 24) & 255);
        GL11.glLineWidth(1f);
        GlStateManager.depthMask(true);
        GlStateManager.enableTexture2D();
        GlStateManager.disableBlend();
    }

    private static void fillBox(AxisAlignedBB b, float r, float g, float bl, float al) {
        Tessellator t = Tessellator.getInstance();
        WorldRenderer wr = t.getWorldRenderer();
        GlStateManager.disableCull();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        double[][] q = {
            {b.minX, b.minY, b.minZ, b.maxX, b.minY, b.minZ, b.maxX, b.minY, b.maxZ, b.minX, b.minY, b.maxZ},
            {b.minX, b.maxY, b.minZ, b.minX, b.maxY, b.maxZ, b.maxX, b.maxY, b.maxZ, b.maxX, b.maxY, b.minZ},
            {b.minX, b.minY, b.minZ, b.minX, b.maxY, b.minZ, b.maxX, b.maxY, b.minZ, b.maxX, b.minY, b.minZ},
            {b.minX, b.minY, b.maxZ, b.maxX, b.minY, b.maxZ, b.maxX, b.maxY, b.maxZ, b.minX, b.maxY, b.maxZ},
            {b.minX, b.minY, b.minZ, b.minX, b.minY, b.maxZ, b.minX, b.maxY, b.maxZ, b.minX, b.maxY, b.minZ},
            {b.maxX, b.minY, b.minZ, b.maxX, b.maxY, b.minZ, b.maxX, b.maxY, b.maxZ, b.maxX, b.minY, b.maxZ},
        };
        for (double[] f : q) for (int i = 0; i < 12; i += 3) wr.pos(f[i], f[i + 1], f[i + 2]).color(r, g, bl, al).endVertex();
        t.draw();
        GlStateManager.enableCull();
    }

    // ===================================================================== chat

    private int stackId = 0x41500000;
    private int lastStackId;

    /** Messages for the line above the hotbar aren't chat (1.7.10 doesn't have them). */
    private static boolean overlay(ClientChatReceivedEvent e) {
        //#if MC>=10800
        return e.type == 2;
        //#else
        return false;
        //#endif
    }
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onChat(ClientChatReceivedEvent e) {
        Apsis a = Apsis.get();
        if (a == null || e.message == null || overlay(e)) return;
        String plain = e.message.getUnformattedText();
        Extras.ChatTweaks ct = a.chatTweaks;
        if (!ct.enabled || mc.ingameGUI == null) return;
        int count = ct.stackCount(plain);
        String ts = ct.timestamp();
        if (!ct.stack.value && ts.isEmpty()) return;
        IChatComponent out = new ChatComponentText("");
        if (!ts.isEmpty()) out.appendSibling(new ChatComponentText(ts).setChatStyle(new ChatStyle().setColor(EnumChatFormatting.GRAY)));
        out.appendSibling(e.message);
        if (count > 1) out.appendSibling(new ChatComponentText(Extras.ChatTweaks.suffix(count)).setChatStyle(new ChatStyle().setColor(EnumChatFormatting.GRAY)));
        int id;
        if (count > 1 && lastStackId != 0) id = lastStackId; // replaces the previous copy
        else { id = ++stackId; lastStackId = id; }
        e.setCanceled(true);
        mc.ingameGUI.getChatGUI().printChatMessageWithOptionalDeletion(out, id);
    }

//#if MC>=10800
    @SubscribeEvent
    public void onGuiMouse(GuiScreenEvent.MouseInputEvent.Pre e) {
        Apsis a = Apsis.get();
        if (a == null || !(e.gui instanceof GuiChat) || !a.chatTweaks.enabled || !a.chatTweaks.copy.value) return;
        if (Mouse.getEventButton() != 1 || !Mouse.getEventButtonState()) return;
        String text = lineAt(Mouse.getX(), Mouse.getY());
        if (text == null) return;
        GuiScreen.setClipboardString(text);
        mc.ingameGUI.setRecordPlaying(EnumChatFormatting.GREEN + "Copied to clipboard", false);
        e.setCanceled(true);
    }
//#else
    // 1.7.10 has no GUI mouse event: watch the right button while the chat is open.
    private boolean rightDown;
    @SubscribeEvent
    public void onRenderTick(net.minecraftforge.fml.common.gameevent.TickEvent.RenderTickEvent e) {
        boolean down = Mouse.isButtonDown(1), pressed = down && !rightDown;
        rightDown = down;
        Apsis a = Apsis.get();
        if (!pressed || a == null || !(mc.currentScreen instanceof GuiChat) || !a.chatTweaks.enabled || !a.chatTweaks.copy.value) return;
        String text = lineAt(Mouse.getX(), Mouse.getY());
        if (text == null) return;
        GuiScreen.setClipboardString(text);
        mc.ingameGUI.setRecordPlaying(EnumChatFormatting.GREEN + "Copied to clipboard", false);
    }
//#endif

    private static Field chatLines, drawnChatLines, scrollPos, theSlot;

    private static Field field(Class<?> c, String mcp, String srg) {
        for (String n : new String[] {mcp, srg}) {
            try { Field f = c.getDeclaredField(n); f.setAccessible(true); return f; } catch (Exception ignored) { }
        }
        return null;
    }

    /** The whole chat message under the mouse (raw LWJGL coordinates), as GuiNewChat finds it. */
    @SuppressWarnings("unchecked")
    String lineAt(int mouseX, int mouseY) {
        GuiNewChat chat = mc.ingameGUI.getChatGUI();
        if (drawnChatLines == null) {
            chatLines = field(GuiNewChat.class, "chatLines", "field_146252_h");
            drawnChatLines = field(GuiNewChat.class, "drawnChatLines", "field_146253_i");
            scrollPos = field(GuiNewChat.class, "scrollPos", "field_146250_j");
        }
        if (drawnChatLines == null || chatLines == null || scrollPos == null) return null;
        try {
            ScaledResolution sr = new ScaledResolution(mc);
            int i = sr.getScaleFactor();
            float f = chat.getChatScale();
            int j = MathHelper.floor_float((mouseX / i - 3) / f);
            int k = MathHelper.floor_float((mouseY / i - 27) / f);
            if (j < 0 || k < 0) return null;
            List<ChatLine> drawn = (List<ChatLine>) drawnChatLines.get(chat);
            int fh = mc.fontRendererObj.FONT_HEIGHT;
            int l = Math.min(chat.getLineCount(), drawn.size());
            if (j > MathHelper.floor_float(chat.getChatWidth() / f) || k >= fh * l + l) return null;
            int m = k / fh + scrollPos.getInt(chat);
            if (m < 0 || m >= drawn.size()) return null;
            ChatLine line = drawn.get(m);
            for (ChatLine full : (List<ChatLine>) chatLines.get(chat)) {
                if (full.getUpdatedCounter() == line.getUpdatedCounter() && full.getChatLineID() == line.getChatLineID()) {
                    return Extras.ChatTweaks.forCopy(full.getChatComponent().getUnformattedText());
                }
            }
            return Extras.ChatTweaks.forCopy(line.getChatComponent().getUnformattedText());
        } catch (Exception ex) {
            return null;
        }
    }

    // ================================================================ boss bar

    @SubscribeEvent
    public void onOverlayPre(RenderGameOverlayEvent.Pre e) {
        Apsis a = Apsis.get();
        if (a == null || e.type != RenderGameOverlayEvent.ElementType.BOSSHEALTH || !a.bossBar.enabled) return;
        if (a.bossBar.hide.value) { e.setCanceled(true); return; }
        a.bossBar.begin(render.frame(), e.resolution.getScaledWidth() / 2 - 91, 2);
    }

    @SubscribeEvent
    public void onOverlayPost(RenderGameOverlayEvent.Post e) {
        Apsis a = Apsis.get();
        if (a == null || e.type != RenderGameOverlayEvent.ElementType.BOSSHEALTH) return;
        a.bossBar.end(render.frame());
    }

    // ============================================================= map tooltip

    @SubscribeEvent
    public void onDrawScreen(GuiScreenEvent.DrawScreenEvent.Post e) {
        Apsis a = Apsis.get();
        if (a == null || !(e.gui instanceof GuiContainer) || !a.tooltips.showMap() || mc.thePlayer == null) return;
        if (testStack != null) { drawTest(a, e.gui); return; }
        if (mc.thePlayer.inventory.getItemStack() != null) return; // carrying something: no tooltip
        if (theSlot == null) theSlot = field(GuiContainer.class, "theSlot", "field_147006_u");
        if (theSlot == null) return;
        try {
            Slot slot = (Slot) theSlot.get(e.gui);
            if (slot == null || !slot.getHasStack()) return;
            ItemStack stack = slot.getStack();
            if (!(stack.getItem() instanceof ItemMap)) return;
            MapData data = Items.filled_map.getMapData(stack, mc.theWorld);
            drawMap(a, stack, data, e.mouseX, e.mouseY, e.gui.width, e.gui.height);
        } catch (Exception ex) {
            // not hovering anything we can read
        }
    }

    /** Under the tooltip (or above it near the bottom of the screen). */
    void drawMap(Apsis a, ItemStack stack, MapData data, int mouseX, int mouseY, int sw, int sh) {
        List<String> tip = stack.getTooltip(mc.thePlayer, mc.gameSettings.advancedItemTooltips);
        int lines = tip.size();
        int th = 8 + (lines > 1 ? 2 + (lines - 1) * 10 : 0);
        int size = a.tooltips.mapSize();
        int x = Math.min(mouseX + 12, sw - size - 6);
        int y = mouseY - 12 + th + 8;
        if (y + size + 4 > sh) y = Math.max(4, mouseY - 12 - size - 10);
        GlStateManager.pushMatrix();
        GlStateManager.translate(0f, 0f, 400f);
        GlStateManager.disableDepth();
        GlStateManager.disableLighting();
        Extras.Tooltips.mapFrame(render.frame(), x, y, size);
        if (data == null) {
            mc.fontRendererObj.drawStringWithShadow("Map not loaded", x + 2, y + size / 2 - 4, 0xFFAAAAAA);
        } else {
            GlStateManager.enableTexture2D();
            GlStateManager.color(1f, 1f, 1f, 1f);
            GlStateManager.translate(x, y, 1f);
            GlStateManager.scale(size / 128f, size / 128f, 1f);
            mc.entityRenderer.getMapItemRenderer().renderMap(data, true);
        }
        GlStateManager.enableDepth();
        GlStateManager.popMatrix();
    }

    /** Self-test: the tooltip (vanilla, then the map preview) as if this stack were hovered at testX/testY. */
    static ItemStack testStack;
    static int testX, testY;
    private static java.lang.reflect.Method renderToolTip;

    private void drawTest(Apsis a, net.minecraft.client.gui.GuiScreen gui) {
        try {
            if (renderToolTip == null) {
                for (String n : new String[]{"renderToolTip", "func_146285_a"}) {
                    try { renderToolTip = net.minecraft.client.gui.GuiScreen.class.getDeclaredMethod(n, ItemStack.class, int.class, int.class); break; } catch (NoSuchMethodException ignored) { }
                }
                renderToolTip.setAccessible(true);
            }
            renderToolTip.invoke(gui, testStack, testX, testY);
        } catch (Exception ex) {
            System.out.println("[Apsis selftest] tooltip draw failed: " + ex);
        }
        drawMap(a, testStack, Items.filled_map.getMapData(testStack, mc.theWorld), testX, testY, gui.width, gui.height);
    }

    static ExtrasForge instance;
    ExtrasForge() { instance = this; }
}
