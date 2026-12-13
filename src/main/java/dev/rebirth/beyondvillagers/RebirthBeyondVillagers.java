package dev.rebirth.beyondvillagers;

import com.mojang.logging.LogUtils;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(RebirthBeyondVillagers.ID)
public final class RebirthBeyondVillagers {
    public static final String ID = "rebirth_beyond_villagers";
    private static final Logger LOG = LogUtils.getLogger();

    static final Fundamentals FKB = new Fundamentals();
    static ForgeConfigSpec.IntValue hearingRange;
    private final ForgeConfigSpec.BooleanValue diagnostics;

    public RebirthBeyondVillagers(FMLJavaModLoadingContext context) {
        var config = new ForgeConfigSpec.Builder();
        Observer.register();
        hearingRange=config.defineInRange("hearingRange",32,1,32);
        diagnostics = config.comment("Log the size of the active server knowledge catalog at startup.")
                .define("logCatalog", false);
        context.registerConfig(ModConfig.Type.SERVER,config.build());
        MinecraftForge.EVENT_BUS.addListener((AddReloadListenerEvent e) -> e.addListener(FKB));
        MinecraftForge.EVENT_BUS.addListener(this::started);
        MinecraftForge.EVENT_BUS.addListener(WorldClock::advance);
        MinecraftForge.EVENT_BUS.addListener(this::stopped);
    }

    private void started(ServerStartedEvent event) {
        var catalog = FKB.forResources(event.getServer().getResourceManager());
        if (diagnostics.get()) LOG.info("FKB revision {} with {} definitions",catalog.revision(),catalog.stackLimits().size());
        LOG.info("{} started on logical server", ID);
    }

    private void stopped(ServerStoppedEvent event) {
        LOG.info("{} stopped", ID);
    }
}
