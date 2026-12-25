package dev.apsis.fabric;

import dev.apsis.core.ConfigScreen;
import org.lwjgl.glfw.GLFW;

final class Keys {
    private Keys() {}
    static ConfigScreen.Key map(int key, boolean paste) {
        if (paste) return ConfigScreen.Key.PASTE;
        switch (key) {
            case GLFW.GLFW_KEY_ESCAPE: return ConfigScreen.Key.ESCAPE;
            case GLFW.GLFW_KEY_ENTER: case GLFW.GLFW_KEY_KP_ENTER: return ConfigScreen.Key.ENTER;
            case GLFW.GLFW_KEY_BACKSPACE: return ConfigScreen.Key.BACKSPACE;
            case GLFW.GLFW_KEY_DELETE: return ConfigScreen.Key.DELETE;
            case GLFW.GLFW_KEY_LEFT: return ConfigScreen.Key.LEFT;
            case GLFW.GLFW_KEY_RIGHT: return ConfigScreen.Key.RIGHT;
            case GLFW.GLFW_KEY_HOME: return ConfigScreen.Key.HOME;
            case GLFW.GLFW_KEY_END: return ConfigScreen.Key.END;
            default: return ConfigScreen.Key.OTHER;
        }
    }
}
