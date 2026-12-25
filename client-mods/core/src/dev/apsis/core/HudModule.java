package dev.apsis.core;

import com.google.gson.JsonObject;

/**
 * A draggable HUD element. Position is stored as a fraction of the screen so layouts survive
 * window and GUI-scale changes; size comes from the last render.
 */
public abstract class HudModule extends Module {
    public float fx, fy;          // top-left as fraction of screen size
    public float scale = 1f;
    public int lastW = 40, lastH = 12; // unscaled size from the last render

    protected final Setting.Bool background;
    protected final Setting.Color textColor;

    protected HudModule(String id, String name, boolean on, float fx, float fy, String description) {
        this(id, name, Category.HUD, on, fx, fy, description);
    }

    protected HudModule(String id, String name, Category category, boolean on, float fx, float fy, String description) {
        super(id, name, category, on, description);
        this.fx = fx; this.fy = fy;
        background = add(new Setting.Bool("background", "Background", true));
        textColor = add(new Setting.Color("textColor", "Text color", 0xFFFFFFFF));
    }

    /** Draws at (0,0) in element space and returns {width, height}. */
    public abstract int[] draw(Render r, Game g, boolean editing);

    /** Whether there is anything to show (editing always shows a placeholder). */
    public boolean visible(Game g) { return true; }

    public int screenX(Render r) { return clamp(Math.round(fx * r.width()), 0, Math.max(0, r.width() - Math.round(lastW * scale))); }
    public int screenY(Render r) { return clamp(Math.round(fy * r.height()), 0, Math.max(0, r.height() - Math.round(lastH * scale))); }

    public void render(Render r, Game g, boolean editing) {
        if (!editing && !visible(g)) return;
        int x = screenX(r), y = screenY(r);
        r.push();
        r.translate(x, y);
        r.scale(scale);
        int[] size = draw(r, g, editing);
        lastW = size[0]; lastH = size[1];
        r.pop();
    }

    /** Standard "label: value" box used by the simple text modules. */
    protected int[] textBox(Render r, String text) {
        int w = r.textWidth(text) + 8, h = r.fontHeight() + 5;
        if (background.value) r.rect(0, 0, w, h, Ui.HUD_BG);
        r.text(text, 4, 3, textColor.get(), !background.value);
        return new int[] {w, h};
    }

    @Override
    public JsonObject save() {
        JsonObject o = super.save();
        o.addProperty("x", fx);
        o.addProperty("y", fy);
        o.addProperty("scale", scale);
        return o;
    }

    @Override
    public void load(JsonObject o) {
        super.load(o);
        if (o.has("x")) fx = o.get("x").getAsFloat();
        if (o.has("y")) fy = o.get("y").getAsFloat();
        if (o.has("scale")) scale = Math.max(0.5f, Math.min(2.5f, o.get("scale").getAsFloat()));
    }

    static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
