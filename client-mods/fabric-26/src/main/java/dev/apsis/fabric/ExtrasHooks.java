package dev.apsis.fabric;

import dev.apsis.core.Apsis;
import dev.apsis.core.Extras;
import dev.apsis.core.Game;
import dev.apsis.fabric.mixin.ChatAccessor;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.numbers.NumberFormat;
import net.minecraft.network.chat.numbers.StyledFormat;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Fabric side of the Extras modules: tooltip previews, waypoint / TNT / block-outline gizmos,
 * chat tweaks and the scoreboard sidebar.
 */
public final class ExtrasHooks {
    private ExtrasHooks() {}

    private static Apsis a() { return Apsis.get(); }

    // ================================================================ tooltips

    /** Tooltip data for a shulker box: its 27 slots and the box color. */
    public record ShulkerTip(List<ItemStack> items, int tint) implements TooltipComponent {}
    public record MapTip(MapId id) implements TooltipComponent {}

    /** Called when an item's tooltip image is asked for: adds our previews. */
    public static Optional<TooltipComponent> tooltipImage(ItemStack stack, Optional<TooltipComponent> vanilla) {
        Apsis a = a();
        if (a == null || stack.isEmpty() || vanilla.isPresent()) return vanilla;
        Minecraft mc = Minecraft.getInstance();
        if (stack.getItem() instanceof BlockItem bi && bi.getBlock() instanceof ShulkerBoxBlock box) {
            if (!a.tooltips.showShulker(mc.hasShiftDown())) return vanilla;
            ItemContainerContents contents = stack.get(DataComponents.CONTAINER);
            if (contents == null) return vanilla;
            NonNullList<ItemStack> slots = NonNullList.withSize(27, ItemStack.EMPTY);
            contents.copyInto(slots);
            boolean any = false;
            for (ItemStack s : slots) if (!s.isEmpty()) { any = true; break; }
            if (!any) return vanilla;
            int tint = a.tooltips.tint.value && box.getColor() != null ? Extras.Tooltips.dye(box.getColor().getId()) : 0xFF8E6CA8;
            return Optional.of(new ShulkerTip(new ArrayList<>(slots), tint));
        }
        if (stack.getItem() instanceof MapItem && a.tooltips.showMap()) {
            MapId id = stack.get(DataComponents.MAP_ID);
            if (id != null) return Optional.of(new MapTip(id));
        }
        return vanilla;
    }

    /** True while the shulker preview replaces vanilla's "Stone x64 ..." lines. */
    public static boolean hideShulkerLines() {
        Apsis a = a();
        return a != null && a.tooltips.showShulker(Minecraft.getInstance().hasShiftDown());
    }

    /** "Hold Shift to preview" under a shulker's lines (in "Hold Shift" mode). */
    public static Component shulkerHint() {
        Apsis a = a();
        if (a == null || !a.tooltips.enabled || !a.tooltips.shulker.value || a.tooltips.shulkerMode.index != 0) return null;
        if (Minecraft.getInstance().hasShiftDown()) return null;
        return Component.literal("Hold Shift to preview").withStyle(ChatFormatting.DARK_GRAY);
    }

    public static ClientTooltipComponent clientTooltip(TooltipComponent c) {
        if (c instanceof ShulkerTip s) return new ClientShulker(s);
        if (c instanceof MapTip m) return new ClientMap(m);
        return null;
    }

    private static final FabricRender TIP_RENDER = new FabricRender();

    static final class ClientShulker implements ClientTooltipComponent {
        final List<Object> handles = new ArrayList<>();
        final List<Integer> counts = new ArrayList<>();
        final int tint;
        ClientShulker(ShulkerTip t) {
            for (ItemStack s : t.items()) { handles.add(s.isEmpty() ? null : s); counts.add(s.getCount()); }
            tint = t.tint();
        }
        public int getHeight(Font font) { return Extras.Tooltips.gridSize(handles.size())[1] + 2; }
        public int getWidth(Font font) { return Extras.Tooltips.gridSize(handles.size())[0]; }
        public void extractImage(Font font, int x, int y, int w, int h, GuiGraphicsExtractor g) {
            Extras.Tooltips.drawGrid(TIP_RENDER.with(g), handles, counts, x, y, tint);
        }
    }

    static final class ClientMap implements ClientTooltipComponent {
        final MapId id;
        ClientMap(MapTip t) { id = t.id(); }
        int size() { return a() == null ? 64 : a().tooltips.mapSize(); }
        public int getHeight(Font font) { return size() + 6; }
        public int getWidth(Font font) { return size() + 4; }
        public void extractImage(Font font, int x, int y, int w, int h, GuiGraphicsExtractor g) {
            Minecraft mc = Minecraft.getInstance();
            int size = size();
            Extras.Tooltips.mapFrame(TIP_RENDER.with(g), x + 2, y + 2, size);
            MapItemSavedData data = mc.level == null ? null : MapItem.getSavedData(id, mc.level);
            if (data == null) {
                g.text(font, "Map not loaded", x + 4, y + 4 + size / 2 - 4, 0xFFAAAAAA, false);
                return;
            }
            Identifier tex = mc.getMapTextureManager().prepareMapTexture(id, data);
            Compat.blit(g, tex, x + 2, y + 2, size, size);
        }
    }

    // ======================================================= world: gizmos

    /** Waypoints, TNT timers and the block outline, emitted with the debug gizmos each frame. */
    public static void emit(float partial) {
        Apsis a = a();
        Minecraft mc = Minecraft.getInstance();
        if (a == null || mc.level == null || mc.player == null) return;
        try {
            Camera cam = mc.gameRenderer.mainCamera();
            Vec3 eye = cam.position();
            if (a.waypoints.enabled) waypoints(a, eye);
            if (a.tntTimer.enabled) tnt(a, mc, partial);
            if (a.blockOutline.enabled && !mc.gui.hud.isHidden()) outline(a, mc);
        } catch (RuntimeException e) {
            System.err.println("[Apsis] World gizmos: " + e);
        }
    }

    private static void waypoints(Apsis a, Vec3 eye) {
        Extras.Waypoints wp = a.waypoints;
        for (Extras.Waypoint w : wp.visible(ApsisFabric.GAME)) {
            Vec3 at = new Vec3(w.x + 0.5, w.y + 0.5, w.z + 0.5);
            double dist = at.distanceTo(eye);
            int color = 0xFF000000 | w.color;
            if (wp.beam.value) {
                double bx = w.x + 0.5, bz = w.z + 0.5;
                // Beam from the block up to the build limit, drawn near the camera when far away.
                Vec3 flat = new Vec3(bx - eye.x, 0, bz - eye.z);
                double fd = flat.length();
                if (fd > 96) { bx = eye.x + flat.x / fd * 96; bz = eye.z + flat.z / fd * 96; }
                Gizmos.cuboid(new AABB(bx - 0.12, w.y, bz - 0.12, bx + 0.12, 320, bz + 0.12),
                    GizmoStyle.fill((color & 0xFFFFFF) | 0x60000000));
                Gizmos.line(new Vec3(bx, w.y, bz), new Vec3(bx, 320, bz), color, 2f);
            }
            // Label: at the waypoint when close, otherwise along the line of sight (always readable).
            Vec3 dir = at.subtract(eye);
            double shown = Math.min(dist, 48);
            Vec3 pos = dist < 0.01 ? at : eye.add(dir.scale(shown / dist)).add(0, 0.6 * shown / 48 + 0.4, 0);
            float scale = (float) (TextGizmo.Style.DEFAULT_SCALE * wp.labelScale.value * Math.max(1.0, shown / 10.0));
            var p = Gizmos.billboardText(wp.label(w, dist), pos, TextGizmo.Style.forColorAndCentered(color).withScale(scale));
            if (wp.throughWalls.value) p.setAlwaysOnTop();
        }
    }

    private static void tnt(Apsis a, Minecraft mc, float partial) {
        Extras.TntTimer t = a.tntTimer;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof PrimedTnt tnt)) continue;
            double secs = (tnt.getFuse() - partial) / 20.0;
            if (secs < -0.05) continue;
            Vec3 pos = e.getPosition(partial).add(0, e.getBbHeight() + 0.45, 0);
            var p = Gizmos.billboardText(t.text(secs), pos,
                TextGizmo.Style.forColorAndCentered(0xFF000000 | Extras.TntTimer.color(secs)).withScale((float) (0.45 * t.scale.value)));
            if (t.throughWalls.value) p.setAlwaysOnTop();
        }
    }

    /** True when Apsis draws the block outline (vanilla's is skipped). */
    public static boolean customOutline() {
        Apsis a = a();
        return a != null && a.blockOutline.enabled;
    }

    private static void outline(Apsis a, Minecraft mc) {
        HitResult hit = mc.hitResult;
        if (!(hit instanceof BlockHitResult bh) || hit.getType() != HitResult.Type.BLOCK) return;
        BlockPos pos = bh.getBlockPos();
        if (!mc.level.getWorldBorder().isWithinBounds(pos)) return;
        BlockState state = mc.level.getBlockState(pos);
        if (state.isAir()) return;
        Entity cam = mc.getCameraEntity();
        VoxelShape shape = state.getShape(mc.level, pos, cam == null ? CollisionContext.empty() : CollisionContext.of(cam));
        if (shape.isEmpty()) return;
        Extras.BlockOutline o = a.blockOutline;
        int line = o.lineArgb();
        float width = (float) o.thickness.value;
        double ox = pos.getX(), oy = pos.getY(), oz = pos.getZ();
        double g = 0.002;
        if (o.fill.value) {
            int fill = o.fillArgb();
            for (AABB box : shape.toAabbs()) Gizmos.cuboid(box.move(ox, oy, oz).inflate(g), GizmoStyle.fill(fill));
        }
        shape.forAllEdges((x1, y1, z1, x2, y2, z2) -> Gizmos.line(
            new Vec3(ox + x1 + (x1 <= 0.5 ? -g : g), oy + y1 + (y1 <= 0.5 ? -g : g), oz + z1 + (z1 <= 0.5 ? -g : g)),
            new Vec3(ox + x2 + (x2 <= 0.5 ? -g : g), oy + y2 + (y2 <= 0.5 ? -g : g), oz + z2 + (z2 <= 0.5 ? -g : g)),
            line, width));
    }

    // ===================================================================== chat

    /**
     * Each chat message on its way in: adds the timestamp and stacks a repeat of
     * the previous line into "[x2]" (removing the earlier copy).
     */
    public static Component incoming(ChatComponent chat, Component msg) {
        Apsis a = a();
        if (a == null || msg == null) return msg;
        String plain = msg.getString();
        Extras.ChatTweaks ct = a.chatTweaks;
        if (!ct.enabled) return msg;
        int count = ct.stackCount(plain);
        if (count > 1) {
            List<GuiMessage> all = ((ChatAccessor) chat).apsis$allMessages();
            List<GuiMessage.Line> lines = ((ChatAccessor) chat).apsis$trimmedMessages();
            if (!all.isEmpty() && strip(all.get(0).content().getString()).equals(plain)) {
                GuiMessage prev = all.remove(0);
                // Its wrapped lines are the newest ones, at the front.
                while (!lines.isEmpty() && lines.get(0).parent() == prev) lines.remove(0);
            } else {
                // The earlier copy isn't the newest line any more: start a new stack.
                ct.breakStack();
                count = ct.stackCount(plain);
            }
        }
        String ts = ct.timestamp();
        if (ts.isEmpty() && count <= 1) return msg;
        MutableComponent out = Component.empty();
        if (!ts.isEmpty()) out.append(Component.literal(ts).withStyle(ChatFormatting.GRAY));
        out.append(msg);
        if (count > 1) out.append(Component.literal(Extras.ChatTweaks.suffix(count)).withStyle(ChatFormatting.GRAY));
        return out;
    }

    /** Message text without our timestamp and [xN]. */
    private static String strip(String s) { return Extras.ChatTweaks.forCopy(s); }

    /**
     * Right-click in the chat screen: copies the clicked message. Returns true when handled.
     * Mouse coordinates are in GUI pixels.
     */
    public static boolean copyAt(double mouseX, double mouseY) {
        Apsis a = a();
        if (a == null || !a.chatTweaks.enabled || !a.chatTweaks.copy.value) return false;
        String text = lineAt(mouseX, mouseY);
        if (text == null) return false;
        Minecraft mc = Minecraft.getInstance();
        mc.keyboardHandler.setClipboard(text);
        mc.gui.hud.setOverlayMessage(Component.literal("Copied to clipboard").withStyle(ChatFormatting.GREEN), false);
        return true;
    }

    /** The whole message under the mouse in the open chat (same layout math as ChatComponent). */
    public static String lineAt(double mouseX, double mouseY) {
        Minecraft mc = Minecraft.getInstance();
        ChatComponent chat = mc.gui.hud.getChat();
        ChatAccessor acc = (ChatAccessor) chat;
        List<GuiMessage.Line> lines = acc.apsis$trimmedMessages();
        if (lines.isEmpty()) return null;
        double f = mc.options.chatScale().get();
        double spacing = mc.options.chatLineSpacing().get();
        int p = (int) (9 * (spacing + 1.0));
        int m = (int) Math.floor((mc.getWindow().getGuiScaledHeight() - 40) / f);
        double ys = mouseY / f, xs = mouseX / f - 4;
        int width = (int) Math.ceil(ChatComponent.getWidth(mc.options.chatWidth().get()) / f);
        if (xs < -4 || xs > width + 8 || ys > m) return null;
        int k = (int) Math.floor((m - ys) / p);
        int scroll = acc.apsis$scroll();
        int shown = Math.min(lines.size() - scroll, chat.getLinesPerPage());
        if (k < 0 || k >= shown) return null;
        GuiMessage.Line line = lines.get(k + scroll);
        return strip(line.parent().content().getString());
    }

    /** Wraps the chat's drawing so its black background follows Chat Tweaks' opacity. */
    public static int chatWraps;

    public static ChatComponent.ChatGraphicsAccess chatAccess(ChatComponent.ChatGraphicsAccess access) {
        chatWraps++;
        Apsis a = a();
        if (a == null || access == null) return access;
        float factor = a.chatTweaks.backgroundFactor();
        return factor >= 0.999f ? access : new FadedChat(access, factor);
    }

    /** Delegates everything; black fills (the line backgrounds) get their alpha scaled. */
    private static final class FadedChat implements ChatComponent.ChatGraphicsAccess {
        private final ChatComponent.ChatGraphicsAccess d;
        private final float factor;
        FadedChat(ChatComponent.ChatGraphicsAccess d, float factor) { this.d = d; this.factor = factor; }
        @Override public void updatePose(java.util.function.Consumer<org.joml.Matrix3x2f> c) { d.updatePose(c); }
        @Override public void fill(int x1, int y1, int x2, int y2, int col) {
            if ((col & 0xFFFFFF) == 0) {
                int alpha = Math.round(((col >>> 24) & 0xFF) * factor);
                if (alpha <= 0) return;
                col = alpha << 24;
            }
            d.fill(x1, y1, x2, y2, col);
        }
        @Override public boolean handleMessage(int y, float alpha, net.minecraft.util.FormattedCharSequence text) { return d.handleMessage(y, alpha, text); }
        @Override public void handleTag(int a, int b, int c, int e, float f, net.minecraft.client.multiplayer.chat.GuiMessageTag t) { d.handleTag(a, b, c, e, f, t); }
        @Override public void handleTagIcon(int a, int b, boolean c, net.minecraft.client.multiplayer.chat.GuiMessageTag t, net.minecraft.client.multiplayer.chat.GuiMessageTag.Icon icon) { d.handleTagIcon(a, b, c, t, icon); }
    }

    // ================================================================ sidebar

    private static final Comparator<PlayerScoreEntry> ORDER = Comparator.comparing(PlayerScoreEntry::value).reversed()
        .thenComparing(PlayerScoreEntry::owner, String.CASE_INSENSITIVE_ORDER);

    /** The sidebar objective the player sees (team-colored slot first), or null. */
    public static Objective sidebarObjective() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return null;
        Scoreboard sb = mc.level.getScoreboard();
        Objective obj = null;
        PlayerTeam team = sb.getPlayersTeam(mc.player.getScoreboardName());
        if (team != null) {
            //#if MC>=260200
            obj = team.getColor().map(c -> sb.getDisplayObjective(c.displaySlot())).orElse(null);
            //#else
            net.minecraft.world.scores.DisplaySlot slot = net.minecraft.world.scores.DisplaySlot.teamColorToSlot(team.getColor());
            if (slot != null) obj = sb.getDisplayObjective(slot);
            //#endif
        }
        return obj != null ? obj : sb.getDisplayObjective(DisplaySlot.SIDEBAR);
    }

    public static Game.Sidebar sidebar() {
        Objective obj = sidebarObjective();
        if (obj == null) return null;
        Scoreboard sb = obj.getScoreboard();
        NumberFormat fmt = obj.numberFormatOrDefault(StyledFormat.SIDEBAR_DEFAULT);
        List<Object> names = new ArrayList<>(), scores = new ArrayList<>();
        sb.listPlayerScores(obj).stream().filter(e -> !e.isHidden()).sorted(ORDER).limit(15).forEach(e -> {
            names.add(PlayerTeam.formatNameForTeam(sb.getPlayersTeam(e.owner()), e.ownerName()));
            scores.add(e.formatValue(fmt));
        });
        return new Game.Sidebar(obj.getDisplayName(), names, scores);
    }

    /** True when the Apsis scoreboard replaces vanilla's sidebar. */
    public static boolean customSidebar() {
        Apsis a = a();
        return a != null && a.scoreboard.enabled;
    }
}
