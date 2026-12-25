package dev.apsis.forge.asm;

import net.minecraftforge.fml.relauncher.IFMLLoadingPlugin;

import java.util.Map;

/** Registers the Hit Color and Apsis (culling, particles, styling) transformers. Sorting index > 1000 means classes arrive with SRG names. */
//#if MC>=10800
@IFMLLoadingPlugin.MCVersion("1.8.9")
//#else
@IFMLLoadingPlugin.MCVersion("1.7.10")
//#endif
@IFMLLoadingPlugin.SortingIndex(1001)
@IFMLLoadingPlugin.TransformerExclusions({"dev.apsis.forge.asm"})
public final class ApsisCorePlugin implements IFMLLoadingPlugin {
    public String[] getASMTransformerClass() { return new String[] {"dev.apsis.forge.asm.HitColorTransformer", "dev.apsis.forge.asm.ApsisTransformer"}; }
    public String getModContainerClass() { return null; }
    public String getSetupClass() { return null; }
    public void injectData(Map<String, Object> data) { }
    public String getAccessTransformerClass() { return null; }
}
