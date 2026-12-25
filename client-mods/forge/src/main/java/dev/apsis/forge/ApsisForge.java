package dev.apsis.forge;

import dev.apsis.core.Apsis;
import net.minecraft.client.Minecraft;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;

//#if MC>=10800
@Mod(modid = "apsis", name = "Apsis Client", version = Apsis.VERSION, clientSideOnly = true, acceptedMinecraftVersions = "[1.8.9]")
//#else
@Mod(modid = "apsis", name = "Apsis Client", version = Apsis.VERSION, acceptedMinecraftVersions = "[1.7.10]", acceptableRemoteVersions = "*")
//#endif
public final class ApsisForge {
    public static final ForgeGame GAME = new ForgeGame();
    /** Set by the "Classic menu" link; sticks until the game restarts. */
    public static boolean classicMenu;
    /** Set by "classic list" / "classic pause menu" links: the next such vanilla screen isn't replaced. */
    public static boolean classicOnce;

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        Apsis.init(Minecraft.getMinecraft().mcDataDir, "Forge " + net.minecraftforge.common.MinecraftForge.MC_VERSION);
        Events events = new Events();
        MinecraftForge.EVENT_BUS.register(events);
        FMLCommonHandler.instance().bus().register(events);
        ExtrasForge extras = new ExtrasForge();
        MinecraftForge.EVENT_BUS.register(extras);
        //#if MC<10800
        FMLCommonHandler.instance().bus().register(extras);
        if (SelfTest.ON) FMLCommonHandler.instance().bus().register(new SelfTest.ServerJobs());
        //#endif
    }
}
