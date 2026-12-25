package dev.apsis.fabric;

/** Self-test: 1.21.11 reads characters through GLFW, which needs no text-input switch. */
final class TextInputProbe {
    private TextInputProbe() {}
    static String state() { return "n/a (GLFW)"; }
}
