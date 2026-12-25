package dev.apsis.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import dev.apsis.core.ConfigScreen;
import net.minecraft.client.input.KeyEvent;

/** 26.x input: SDL3 scancodes and mouse buttons (1 = left, 2 = middle, 3 = right, 4/5 = side). */
public final class Keys {
    private Keys() {}
    static ConfigScreen.Key map(KeyEvent e) {
        if (e.isPaste()) return ConfigScreen.Key.PASTE;
        switch (e.key()) {
            case InputConstants.KEY_ESCAPE: return ConfigScreen.Key.ESCAPE;
            case InputConstants.KEY_RETURN: case InputConstants.KEY_NUMPADENTER: return ConfigScreen.Key.ENTER;
            case InputConstants.KEY_BACKSPACE: return ConfigScreen.Key.BACKSPACE;
            case InputConstants.KEY_DELETE: return ConfigScreen.Key.DELETE;
            case InputConstants.KEY_LEFT: return ConfigScreen.Key.LEFT;
            case InputConstants.KEY_RIGHT: return ConfigScreen.Key.RIGHT;
            case InputConstants.KEY_HOME: return ConfigScreen.Key.HOME;
            case InputConstants.KEY_END: return ConfigScreen.Key.END;
            default: return ConfigScreen.Key.OTHER;
        }
    }

    /** SDL button id -> the core's numbering (0 = left, 1 = right, 2 = middle, 3/4 = side). */
    public static int button(int sdl) {
        switch (sdl) {
            case InputConstants.MOUSE_BUTTON_LEFT: return 0;
            case InputConstants.MOUSE_BUTTON_RIGHT: return 1;
            case InputConstants.MOUSE_BUTTON_MIDDLE: return 2;
            //#if MC>=260300
            default: return sdl - 1;
            //#else
            default: return sdl;
            //#endif
        }
    }
}
