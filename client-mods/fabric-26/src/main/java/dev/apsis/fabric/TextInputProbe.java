package dev.apsis.fabric;

/** Self-test: whether Apsis asked SDL3 for text input (see {@link TextInputSync}). */
final class TextInputProbe {
    private TextInputProbe() {}
    static String state() { return TextInputSync.isOn() ? "on" : "off"; }
}
