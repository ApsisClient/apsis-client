package dev.apsis.core;

/**
 * Keys Apsis listens to directly. Each carries the modern key name ("key.keyboard.j", which
 * 1.21+ and 26.x resolve with InputConstants.getKey) and the LWJGL 2 name used by 1.8.9.
 */
public enum Bind {
    RIGHT_SHIFT("Right Shift", "right.shift", "RSHIFT"),
    LEFT_ALT("Left Alt", "left.alt", "LMENU"),
    C("C"), V("V"), X("X"), Z("Z"), R("R"), G("G"), B("B"),
    F("F"), H("H"), J("J"), K("K"), L("L"), M("M"), N("N"), O("O"), P("P"), Q("Q"), T("T"), U("U"), Y("Y"), I("I"),
    EQUALS("=", "equal", "EQUALS"), MINUS("-", "minus", "MINUS"), GRAVE("`", "grave.accent", "GRAVE"),
    TAB("Tab", "tab", "TAB"), CAPS_LOCK("Caps Lock", "caps.lock", "CAPITAL"),
    LEFT_CONTROL("Left Ctrl", "left.control", "LCONTROL"), RIGHT_ALT("Right Alt", "right.alt", "RMENU"),
    MOUSE_4("Mouse 4", null, null), MOUSE_5("Mouse 5", null, null);

    public final String label;
    /** Suffix of the modern key name, e.g. "j" for key.keyboard.j; null for mouse buttons. */
    public final String modern;
    /** LWJGL 2 Keyboard key name for 1.8.9; null for mouse buttons. */
    public final String legacy;

    Bind(String letter) { this(letter, letter.toLowerCase(java.util.Locale.ROOT), letter); }
    Bind(String label, String modern, String legacy) { this.label = label; this.modern = modern; this.legacy = legacy; }

    public static Bind byName(String s, Bind def) {
        for (Bind b : values()) if (b.name().equals(s)) return b;
        return def;
    }
}
