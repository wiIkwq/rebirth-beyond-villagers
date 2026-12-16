package dev.rebirth.beyondvillagers;

import com.mojang.logging.LogUtils;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import net.minecraftforge.common.ForgeConfigSpec;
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
        Stride.register();
        hearingRange=config.defineInRange("hearingRange",32,1,32);
        diagnostics = config.comment("Log the size of the active server knowledge catalog at startup.")
                .define("logCatalog", false);
        context.registerConfig(ModConfig.Type.SERVER,config.build());
        MinecraftForge.EVENT_BUS.addListener(FKB::register);
        MinecraftForge.EVENT_BUS.addListener(this::started);
        MinecraftForge.EVENT_BUS.addListener(this::synced);
        MinecraftForge.EVENT_BUS.addListener(WorldClock::advance);
        MinecraftForge.EVENT_BUS.addListener(this::stopped);
    }

    private void started(ServerStartedEvent event) {
        var catalog = FKB.active(event.getServer());
        if (diagnostics.get()) LOG.info("FKB revision {} with {} definitions",catalog.revision(),catalog.stackLimits().size());
        LOG.info("{} started on logical server", ID);
    }

    private void synced(net.minecraftforge.event.OnDatapackSyncEvent event) {
        if (!diagnostics.get()) return;
        var catalog=FKB.active(event.getPlayerList().getServer());
        LOG.info("FKB {} revision {} with {} definitions",event.getPlayer()==null?"reload":"join",
                catalog.revision(),catalog.stackLimits().size());
    }

    private void stopped(ServerStoppedEvent event) {
        FKB.stopped(event.getServer());
        LOG.info("{} stopped", ID);
    }
}
