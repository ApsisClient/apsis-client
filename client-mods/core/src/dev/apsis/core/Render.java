package dev.apsis.core;

/** Drawing primitives each platform (Fabric 1.21 / Forge 1.8.9) implements. Colors are ARGB. */
public interface Render {
    int width();
    int height();
    void rect(int x1, int y1, int x2, int y2, int argb);
    void gradient(int x1, int y1, int x2, int y2, int topArgb, int bottomArgb);
    void text(String s, int x, int y, int argb, boolean shadow);
    int textWidth(String s);
    int fontHeight();
    void push();
    void translate(float x, float y);
    void scale(float s);
    void pop();
    /** Draws a platform item stack (from {@link Game.Item#handle}) as a 16x16 icon. */
    void item(Object handle, int x, int y);
    /** Draws a status-effect icon (from {@link Game.Effect#handle}) at 18x18. */
    void effectIcon(Object handle, int x, int y);
    /** Draws a bundled image: "logo" or "background". */
    void image(String id, int x, int y, int w, int h);
    void scissor(int x1, int y1, int x2, int y2);
    /**
     * Draws a live icon: "server" (the server's favicon) or "pack" (the top resource pack's
     * pack.png). Returns false when there is none, so the caller can draw a fallback.
     */
    default boolean icon(String kind, int x, int y, int size) { return false; }
    void endScissor();

    /**
     * Draws formatted game text (a platform text component, or a String with section-sign
     * color codes on 1.8.9) in its own colors; plain white for anything else.
     */
    default void richText(Object handle, int x, int y, boolean shadow) {
        text(handle == null ? "" : handle.toString(), x, y, 0xFFFFFFFF, shadow);
    }
    default int richWidth(Object handle) { return textWidth(handle == null ? "" : handle.toString()); }
}
