package dev.apsis.fabric;

import dev.apsis.core.Apsis;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;

public final class ApsisFabric implements ClientModInitializer {
    public static final FabricGame GAME = new FabricGame();
    /** Set by the "Classic menu" link; sticks until the game restarts. */
    public static boolean classicMenu;
    /** Set by "classic list" / "classic pause menu" links: the next such vanilla screen isn't replaced. */
    public static boolean classicOnce;

    @Override
    public void onInitializeClient() {
        Apsis.init(FabricLoader.getInstance().getGameDir().toFile(), "Fabric " + SharedConstants.getCurrentVersion().name());
    }
}
