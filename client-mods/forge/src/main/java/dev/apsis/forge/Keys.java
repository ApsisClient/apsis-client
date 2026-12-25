package dev.apsis.forge;

import dev.apsis.core.ConfigScreen;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;

final class Keys {
    private Keys() {}
    static ConfigScreen.Key map(int keyCode) {
        if (GuiScreen.isKeyComboCtrlV(keyCode)) return ConfigScreen.Key.PASTE;
        switch (keyCode) {
            case Keyboard.KEY_ESCAPE: return ConfigScreen.Key.ESCAPE;
            case Keyboard.KEY_RETURN: case Keyboard.KEY_NUMPADENTER: return ConfigScreen.Key.ENTER;
            case Keyboard.KEY_BACK: return ConfigScreen.Key.BACKSPACE;
            case Keyboard.KEY_DELETE: return ConfigScreen.Key.DELETE;
            case Keyboard.KEY_LEFT: return ConfigScreen.Key.LEFT;
            case Keyboard.KEY_RIGHT: return ConfigScreen.Key.RIGHT;
            case Keyboard.KEY_HOME: return ConfigScreen.Key.HOME;
            case Keyboard.KEY_END: return ConfigScreen.Key.END;
            default: return ConfigScreen.Key.OTHER;
        }
    }
}
