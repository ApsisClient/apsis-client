package dev.apsis.fabric;

import dev.apsis.core.TitleMenu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * 26.x reads the keyboard through SDL3, which only sends typed characters while "text input" is on.
 * Vanilla edit boxes switch it on when focused; Apsis's own text fields do the same through this.
 */
final class TextInputSync {
    private TextInputSync() {}
    private static Screen owner;
    private static boolean on;

    static boolean isOn() { return on; }

    static void begin() { TitleMenu.beginTextFrame(); }

    static void end(Screen s) {
        boolean want = TitleMenu.textFocused();
        if (owner == s && on == want) return;
        Minecraft mc = Minecraft.getInstance();
        if (owner != null && owner != s && on) mc.onTextInputFocusChange(owner, false);
        mc.onTextInputFocusChange(s, want);
        owner = s;
        on = want;
    }

    static void off(Screen s) {
        if (owner == s && on) Minecraft.getInstance().onTextInputFocusChange(s, false);
        if (owner == s) { owner = null; on = false; }
    }
}
